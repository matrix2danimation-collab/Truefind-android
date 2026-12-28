#!/usr/bin/env bash
# Runs inside the Android emulator job (sets ui28 · ui28s · ui28t): the owner's picks of 28 Dec 2026, evening — the profile card
# (6A), the new member's scratch card (9B), empty pages, "Call ended" and the call pages (11B, 12C), Go Online (13A + 13C) and
# My money (14B). ui28: a usual phone; ui28s: the same on small ones (360 and 320 dp wide); ui28t: real fingers (slide, scratch,
# stars) with checks; scaleui28: the moving pages with the phone's animations on (still alive? how much work is a picture?).
# Made-up people and numbers, nobody is called or signed in.
APK="$1"; OUT="${2:?}"; SET="${3:-ui28}"
PKG=app.truefind.android
mkdir -p "$OUT"
adb install -r "$APK" || exit 1
adb shell settings put system screen_off_timeout 600000
adb shell settings put global hide_error_dialogs 1 || true
anims() { for k in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $k "$1"; done; }
anims 0
grants() { for p in RECORD_AUDIO CAMERA POST_NOTIFICATIONS; do adb shell pm grant $PKG android.permission.$p 2>/dev/null || true; done; }
start() {
  timeout 30 adb shell am force-stop $PKG
  timeout 30 adb shell pm clear $PKG > /dev/null; sleep 1; grants; sleep 1   # (the phone takes the permissions back a moment after "pm clear")
  adb logcat -c
  timeout 90 adb shell am start -W -n $PKG/.MainActivity "$@" > /dev/null
}
snap() {
  local name="${1:?}"
  adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null 2>&1 || true
  sleep 1
  timeout 60 adb exec-out screencap -p > "$OUT/$name.png"
  adb logcat -d -s AndroidRuntime:E | grep -A40 "Process: $PKG" > "$OUT/$name.crash.txt"
  [ -s "$OUT/$name.crash.txt" ] || rm -f "$OUT/$name.crash.txt"
  { echo "== $name"; adb logcat -d -s TFDBG:I | tail -4; } >> "$OUT/debug.txt"
}
shot() { local name="${1:?}"; local wait="$2"; shift 2; start "$@"; sleep "$wait"; snap "$name"; }
H="--es tf_preview home"; G="--es tf_preview goonline --es tf_open"; C="--es tf_call"

if [ "$SET" = scaleui28 ]; then
  # the moving pages with the phone's animations on: still there afterwards? the app's own work in each picture (framestats)
  # (the name starts with "scale": that emulator draws through ANGLE — the plain one stops by itself while pages move)
  HERE="$(cd "$(dirname "$0")" && pwd)"
  anims 1
  stats() { timeout 20 adb shell dumpsys gfxinfo $PKG framestats >> "$OUT/$1.txt"; }
  told() {
    snap "$1"
    if [ -n "$(timeout 20 adb shell pidof $PKG)" ]; then ok="PASS"; else ok="FAIL (the app is gone)"; fi
    echo "$ok $(python3 "$HERE/fstats.py" "$1" "$OUT/$1.txt" | tr '\n' ' ')" | tee -a "$OUT/result.txt"
  }
  moving() { local name="$1" wait="$2" i; shift 2; start "$@"; sleep "$wait"; timeout 20 adb shell dumpsys gfxinfo $PKG reset > /dev/null; for i in 1 2 3 4 5 6; do sleep 1.5; stats "$name"; done; told "$name"; }
  moving n1-online 18 $G on
  moving n2-ringing 14 $C ringing
  moving n3-voice 14 $C voice-talkp
  moving n4-video 14 $C video-talkp
  moving n5-finding 16 $H --es tf_open match
  moving n6-person 18 $H --es tf_open person
  moving n7-gift 18 $H --es tf_open daily
  # the finger scratches
  for i in 1 2 3; do timeout 10 adb shell input swipe 330 $((1250+i*70)) 760 $((1230+i*70)) 500; stats n8-scratch; done; told n8-scratch
  start $H --es tf_open gift-open; sleep 13; for i in 1 2 3; do sleep 1; stats n9-confetti; done; told n9-confetti
  start $G off; sleep 18; for i in 1 2 3 4; do timeout 10 adb shell input swipe 120 2060 420 2060 500; sleep .4; stats n10-slide; done; told n10-slide
  adb logcat -d > "$OUT/logcat-last.txt"; cat "$OUT/result.txt"; grep -q FAIL "$OUT/result.txt" && exit 1; exit 0
fi
if [ "$SET" = ui28t ]; then
  # (the phone's animations stay off: every step is seen at its end; the finger's path is the same)
  size=$(adb shell wm size | tail -1 | grep -o '[0-9]*x[0-9]*'); W=${size%x*}; HH=${size#*x}
  dump() {
    local i
    adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null 2>&1 || true   # (a system pop-up right after the start would be read instead)
    for i in 1 2 3 4; do
      timeout 20 adb shell rm -f /sdcard/u.xml; timeout 40 adb shell uiautomator dump /sdcard/u.xml > "$OUT/dump.txt" 2>&1
      timeout 20 adb exec-out cat /sdcard/u.xml > "$OUT/u.xml" 2>/dev/null; grep -q "<hierarchy" "$OUT/u.xml" && return 0
      sleep 2
    done
    echo "no page read: $(head -c 200 "$OUT/dump.txt")"; return 1
  }
  has() { dump; grep -q "$1" "$OUT/u.xml"; }
  at() { python3 - "$OUT/u.xml" "$1" <<'PY'
import re,sys,xml.etree.ElementTree as E
for n in E.parse(sys.argv[1]).iter('node'):
    if n.get('content-desc')==sys.argv[2] or n.get('text')==sys.argv[2]:
        print(*re.findall(r'\d+',n.get('bounds'))); break
PY
  }
  ok() { echo "PASS $1" | tee -a "$OUT/result.txt"; }; bad() { echo "FAIL $1" | tee -a "$OUT/result.txt"; cp "$OUT/u.xml" "$OUT/fail-$(echo "$1" | tr ' ' '-').xml"; }
  # slide to go online: half way it goes back; pulled across, the online page comes; slide back, offline
  start $G off; sleep 18; for i in 1 2 3 4 5; do has "Slide to go online" && break; sleep 2; done; has "Slide to go online" && ok "first page" || bad "first page"
  read -r x1 y1 x2 y2 <<< "$(at 'Slide to go online')"; my=$(((y1+y2)/2))
  adb shell input swipe $((x1+70)) $my $((x1+260)) $my 400; sleep 2; has "Slide to go online" && ok "half a slide goes back" || bad "half a slide goes back"
  snap t01-half
  adb shell input tap $(((x1+x2)/2)) $my; sleep 2; has "Slide to go online" && ok "a tap does not go online" || bad "a tap does not go online"
  adb shell input swipe $((x1+70)) $my $((x2-40)) $my 500; sleep 5; has "Finding a match" && ok "slide goes online" || bad "slide goes online"
  snap t02-online
  read -r x1 y1 x2 y2 <<< "$(at 'Slide to go offline')"; my=$(((y1+y2)/2))
  adb shell input swipe $((x2-70)) $my $((x1+40)) $my 500; sleep 5; has "Slide to go online" && ok "slide goes offline" || bad "slide goes offline"
  snap t03-offline
  # my money: the round button, Withdraw, a number, Back twice
  read -r x1 y1 x2 y2 <<< "$(at 'My money and history')"; adb shell input tap $(((x1+x2)/2)) $(((y1+y2)/2)); sleep 5; has "New earnings" && ok "my money opens" || bad "my money opens"
  read -r x1 y1 x2 y2 <<< "$(at 'Withdraw')"; adb shell input tap $(((x1+x2)/2)) $(((y1+y2)/2)); sleep 3; has "Your verified UPI" && ok "withdraw opens" || bad "withdraw opens"
  for k in 5 0 0; do read -r x1 y1 x2 y2 <<< "$(at $k)"; adb shell input tap $(((x1+x2)/2)) $(((y1+y2)/2)); sleep 1; done
  has "Send ₹500 to my UPI" && ok "the keys write 500" || bad "the keys write 500"
  snap t04-withdraw
  adb shell input keyevent BACK; sleep 2; has "New earnings" && ok "back to my money" || bad "back to my money"
  adb shell input keyevent BACK; sleep 2; has "Slide to go online" && ok "back to go online" || bad "back to go online"
  # the scratch card: a finger rubs it open; Collect puts the coins in
  start $H --es tf_open daily; sleep 20; has "Scratch card with your gift" && ok "scratch card" || bad "scratch card"
  b=$(python3 - "$OUT/u.xml" <<'PY'
import re,sys,xml.etree.ElementTree as E
for n in E.parse(sys.argv[1]).iter('node'):
    if (n.get('content-desc') or '').startswith('Scratch card'): print(*re.findall(r'\d+',n.get('bounds'))); break
PY
)
  read -r x1 y1 x2 y2 <<< "$b"; h=$((y2-y1))
  adb shell input swipe $((x1+60)) $((y1+h*2/10)) $((x2-60)) $((y1+h*3/10)) 350; sleep 1; snap t05-one-rub
  for i in 4 5 6 7 8; do adb shell input swipe $((x1+50)) $((y1+h*i/10)) $((x2-50)) $((y1+h*i/10)) 300; done; sleep 3
  has "You got" && ok "scratched open" || bad "scratched open"
  snap t06-open
  read -r x1 y1 x2 y2 <<< "$(at 'Collect')"; adb shell input tap $(((x1+x2)/2)) $(((y1+y2)/2)); sleep 5; has "added" && ok "collected" || bad "collected"
  snap t07-collected
  # after a call: a star on the ticket
  start $C voice-ended-charged --es tf_open rating; sleep 16; has "How was your call" && ok "ticket with stars" || bad "ticket with stars"
  read -r x1 y1 x2 y2 <<< "$(at '5 stars')"; adb shell input tap $(((x1+x2)/2)) $(((y1+y2)/2)); sleep 1; snap t08-star; sleep 3; has "Thanks for your feedback" && ok "the star is sent" || bad "the star is sent"
  # the profile card: the see-through part closes it
  start $H --es tf_open person; sleep 20; has "Voice call" && ok "profile card" || bad "profile card"
  adb shell input tap $((W/12)) $((HH*45/100)); sleep 2; has "Voice call" && bad "a tap over it closes it" || ok "a tap over it closes it"
  cat "$OUT/result.txt"; adb logcat -d > "$OUT/logcat-last.txt"
  grep -q FAIL "$OUT/result.txt" && exit 1; exit 0
fi

pages() {
  local s="$1"
  shot a1-person$s 20 $H --es tf_open person
  shot b1-gift$s 20 $H --es tf_open daily
  shot g1-off$s 17 $G off
  shot g2-on$s 17 $G on
  shot m1-money$s 18 $G money
  shot m2-withdraw$s 18 $G withdraw
  shot e1-steps$s 18 $G face-ask
}
calls() {
  local s="$1"
  shot c1-ringing$s 14 $C ringing
  shot c2-voice$s 15 $C voice-talkp
  shot c3-video$s 15 $C video-talkp
  shot c4-incoming$s 14 $C incoming-voice
  shot c5-ended$s 16 $C voice-ended-charged --es tf_open rating
  shot c6-finding$s 16 $H --es tf_open match
}
if [ "$SET" = ui28s ]; then
  adb shell wm density 480 < /dev/null; sleep 4; pages -360; calls -360
  adb shell wm density 540 < /dev/null; sleep 4; pages -320; calls -320
  adb shell wm density reset < /dev/null
  adb logcat -d > "$OUT/logcat-last.txt"; ls -la "$OUT"; exit 0
fi
pages ""
shot b2-gift-scratch 21 $H --es tf_open gift-scratch
shot b3-gift-open 21 $H --es tf_open gift-open
shot b4-gift-done 21 $H --es tf_open gift-done
shot b5-home 18 $H
shot c6-finding 16 $H --es tf_open match
shot c7-calling 16 $H --es tf_open calling
shot c8-own-voice 15 $C voice-talkp --ez tf_own true
shot c9-own-video 15 $C video-peeroff-talkp --ez tf_own true
shot c9b-own-ended 16 $C voice-ended-charged --es tf_open rating --ez tf_own true
shot c9c-own-incoming 14 $C incoming-video --ez tf_own true
shot b6-wallet-bottom 18 --es tf_wallet tf --es tf_open bottom
shot d1-reconnect-empty 18 --es tf_preview recent --ez tf_nochats true
shot d2-explore-empty 18 --es tf_preview explore --ez tf_nochats true
shot g3-pressed 17 $G pressed
shot g4-bonus 17 $G bonus
shot g5-auto 17 $G auto
shot m3-money-bottom 19 $G money-bottom
shot m4-money-help 19 $G money-help
shot m5-withdraw-typed 19 $G withdraw-typed
shot m6-withdraw-more 19 $G withdraw-more
shot m7-withdraw-done 19 $G withdraw-done
shot m8-history 19 $G history
shot m9-history-tx 19 $G history-tx
shot e2-voice-ask 18 $G voice-ask
shot e3-pending 18 $G face-pending
shot e4-rejected 18 $G face-rejected
shot e5-verify 18 --es tf_preview verify --ez tf_girl true
shot e6-form 19 --es tf_preview verify --es tf_open form --ez tf_girl true
shot f1-dashboard-girl 20 --es tf_preview dash-creator --ez tf_girl true
shot f2-dashboard-boy 18 --es tf_preview dash
adb logcat -d > "$OUT/logcat-last.txt"
ls -la "$OUT"
