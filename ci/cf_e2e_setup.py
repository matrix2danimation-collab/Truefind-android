#!/usr/bin/env python3
"""Real-Cloudflare test (owner, 8 Dec 2026): two test people on the REAL server and a Video Lounge on Cloudflare.

  setup: makes (or refreshes) "TF Test Host" (an approved creator) and "TF Test Viewer", signs them in, the host goes
         live with rtc "cf"; writes CF_API, CF_ROOM, CF_HOST_JWT, CF_VIEWER_JWT to $GITHUB_ENV (all masked)
  end:   the test live ends

The sign-ins come from the server's e2eSession, which gives them only to True Find's own GitHub runs (GitHub's signed
OIDC token — no stored key or password). Nothing secret is ever printed (every token is masked first).
"""
import json
import os
import sys
import time
import urllib.error
import urllib.request

REF = "ltffzgmnhjeqoguquovf"
URL = f"https://{REF}.supabase.co"
API = f"{URL}/functions/v1/api/apps/truefind/functions"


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


def github_token():
    """GitHub's signed token for this run (needs permissions: id-token: write) — proves the run is True Find's"""
    url, bearer = os.environ.get("ACTIONS_ID_TOKEN_REQUEST_URL", ""), os.environ.get("ACTIONS_ID_TOKEN_REQUEST_TOKEN", "")
    if not url or not bearer:
        sys.exit("no GitHub OIDC token (the workflow needs permissions: id-token: write)")
    st, b = req("GET", f"{url}&audience=truefind-cf-e2e", None, {"Authorization": f"bearer {bearer}"})
    tok = (b or {}).get("value", "")
    if st != 200 or not tok:
        sys.exit(f"GitHub OIDC token not given ({st})")
    mask(tok)
    return tok


def fn(name, body, jwt):
    return req("POST", f"{API}/{name}", body, {"Authorization": f"Bearer {jwt}", "X-App-Id": "truefind"})


def setup():
    st, r = req("POST", f"{API}/e2eSession", {}, {"x-github-oidc": github_token(), "X-App-Id": "truefind"})
    if st != 200:
        sys.exit(f"test sign-ins refused ({st} {json.dumps(r)[:200]})")
    host_jwt, viewer_jwt = r["host"]["token"], r["viewer"]["token"]
    mask(host_jwt)
    mask(viewer_jwt)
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
