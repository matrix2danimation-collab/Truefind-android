#!/usr/bin/env python3
"""Real-Cloudflare test (owner, 8 Dec 2026): two test people on the REAL server and a Video Lounge on Cloudflare.

  setup: makes (or refreshes) "TF Test Host" (an approved creator) and "TF Test Viewer", signs them in, the host goes
         live with rtc "cf"; writes CF_API, CF_ROOM, CF_HOST_JWT, CF_VIEWER_JWT to $GITHUB_ENV (all masked)
  end:   the test live ends

Needs SUPABASE_ACCESS_TOKEN (the deploy token): it reads the project's keys from Supabase's own API. Nothing secret is
ever printed (every key, password and sign-in is masked first).
"""
import json
import os
import secrets
import sys
import time
import urllib.error
import urllib.request

REF = "ltffzgmnhjeqoguquovf"
URL = f"https://{REF}.supabase.co"
API = f"{URL}/functions/v1/api/apps/truefind/functions"
PEOPLE = {
    "host": {"email": "tf-cf-test-host@truefindapp.com", "phone": "919999007701", "name": "TF Test Host", "female": True},
    "viewer": {"email": "tf-cf-test-viewer@truefindapp.com", "phone": "919999007702", "name": "TF Test Viewer", "female": False},
}


def mask(v: str):
    if v:
        print(f"::add-mask::{v}", flush=True)


def req(method, url, body=None, headers=None):
    data = json.dumps(body).encode() if body is not None else None
    r = urllib.request.Request(url, data=data, method=method, headers={"Content-Type": "application/json", **(headers or {})})
    for attempt in range(3):
        try:
            with urllib.request.urlopen(r, timeout=40) as resp:
                raw = resp.read()
                return resp.status, (json.loads(raw) if raw else None)
        except urllib.error.HTTPError as e:
            raw = e.read()
            try:
                return e.code, json.loads(raw)
            except Exception:
                return e.code, {"raw": raw[:200].decode(errors="replace")}
        except Exception as e:  # network blip
            if attempt == 2:
                return 0, {"error": str(e)}
            time.sleep(3)


def keys():
    st, ks = req("GET", f"https://api.supabase.com/v1/projects/{REF}/api-keys?reveal=true",
                 headers={"Authorization": f"Bearer {os.environ['SUPABASE_ACCESS_TOKEN']}"})
    if st != 200 or not isinstance(ks, list):
        sys.exit(f"could not read the project keys ({st})")
    by = {k.get("name"): k.get("api_key") for k in ks}
    service, anon = by.get("service_role"), by.get("anon")
    if not service or not anon:
        sys.exit("service_role / anon key missing")
    mask(service)
    mask(anon)
    return service, anon


def person(p, service, anon):
    H = {"apikey": service, "Authorization": f"Bearer {service}"}
    pw = secrets.token_urlsafe(24)
    mask(pw)
    st, b = req("POST", f"{URL}/auth/v1/admin/users", {"email": p["email"], "password": pw, "email_confirm": True}, H)
    if st in (200, 201) and b and b.get("id"):
        uid = b["id"]
    else:
        st2, rows = req("GET", f"{URL}/rest/v1/User?email=eq.{p['email']}&select=id", None, H)
        if st2 != 200 or not rows:
            sys.exit(f"test person {p['name']}: not made ({st}) and not found ({st2})")
        uid = rows[0]["id"]
        st3, _ = req("PUT", f"{URL}/auth/v1/admin/users/{uid}", {"password": pw}, H)
        if st3 not in (200, 201):
            sys.exit(f"test person {p['name']}: password not set ({st3})")
    st, s = req("POST", f"{URL}/auth/v1/token?grant_type=password", {"email": p["email"], "password": pw}, {"apikey": anon})
    jwt = (s or {}).get("access_token", "")
    if not jwt:
        sys.exit(f"test person {p['name']}: sign-in failed ({st})")
    mask(jwt)
    when = "2026-12-01T00:00:00Z"
    prof = {
        "id": f"p-cftest-{p['phone'][-2:]}", "created_by_id": uid, "phone": p["phone"], "full_name": p["name"],
        "state": "Haryana", "city": "Rohtak", "gender": "female" if p["female"] else "male", "age": 26,
        "date_of_birth": "2000-01-01", "profile_complete": True, "phone_verified": True, "apps": ["truefind"],
        "call_status": "free", "online_status": False, "profile_picture": "",
    }
    if p["female"]:
        prof.update({"creator_submitted_at": when, "creator_reviewed_for": when, "creator_status": "approved", "account_type": "creator"})
    st, b = req("POST", f"{URL}/rest/v1/UserProfile?on_conflict=id", prof,
                {**H, "Prefer": "resolution=merge-duplicates,return=minimal"})
    if st not in (200, 201, 204):
        sys.exit(f"test person {p['name']}: profile not saved ({st} {json.dumps(b)[:200]})")
    return uid, jwt


def fn(name, body, jwt):
    return req("POST", f"{API}/{name}", body, {"Authorization": f"Bearer {jwt}", "X-App-Id": "truefind"})


def setup():
    service, anon = keys()
    _, host_jwt = person(PEOPLE["host"], service, anon)
    _, viewer_jwt = person(PEOPLE["viewer"], service, anon)
    st, r = fn("liveRoom", {"action": "go_live", "mode": "video", "rtc": "cf", "name": "TF Cloudflare test",
                            "category": "Chat", "language": "Hindi"}, host_jwt)
    room = ((r or {}).get("room") or {}).get("id", "")
    if st != 200 or not room:
        sys.exit(f"the test live didn't start ({st} {json.dumps(r)[:300]})")
    st, s = fn("liveRoom", {"action": "state", "room_id": room}, host_jwt)
    engine = ((s or {}).get("rtc") or {}).get("engine")
    print(f"test live {room}: engine {engine}", flush=True)
    if engine != "cf":
        sys.exit("the test live is not on Cloudflare (keys missing on the server, or LIVE_ENGINE=agora?)")
    with open(os.environ["GITHUB_ENV"], "a") as f:
        f.write(f"CF_API={API}\nCF_ROOM={room}\nCF_HOST_JWT={host_jwt}\nCF_VIEWER_JWT={viewer_jwt}\n")


def end():
    room, jwt = os.environ.get("CF_ROOM", ""), os.environ.get("CF_HOST_JWT", "")
    if room and jwt:
        st, _ = fn("liveRoom", {"action": "end", "room_id": room}, jwt)
        print(f"test live ended: {st}", flush=True)


if __name__ == "__main__":
    (end if len(sys.argv) > 1 and sys.argv[1] == "end" else setup)()
