#!/usr/bin/env bash
# Runs inside the Android emulator job (sets n28 · n28t): the owner's points of 28 Dec 2026, 22:52 — the sign-in pages as they
# are, the code boxes under a finger, Transactions with a long history, no games on Home, the coins at the top of a call.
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
H="--es tf_preview home"; C="--es tf_call"; L="--es tf_login"; WA="--es tf_wallet"
tapat() { read -r x1 y1 x2 y2 <<< "$(at "$1")"; adb shell input tap $(((x1+x2)/2)) $(((y1+y2)/2)); }
if [ "$SET" = n28t ]; then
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
  # the code boxes: a tap before the number is typed asks for the number; with a number it sends; then the digits go in
  start $L welcome-phone; sleep 16; has "Login with Mobile" && ok "login page" || bad "login page"
  read -r x1 y1 x2 y2 <<< "$(at 'A 6-digit code will be sent on WhatsApp')"; bx=$((W/4)); by=$((y1-110))
  adb shell input tap $bx $by; sleep 2; has "Enter your mobile number first" && ok "boxes ask for the number" || bad "boxes ask for the number"
  adb shell input text 9876543210; sleep 2; snap t01-number
  has "Login with Mobile"; read -r x1 y1 x2 y2 <<< "$(at 'A 6-digit code will be sent on WhatsApp')"; adb shell input tap $bx $((y1-110)); sleep 3
  has "Code sent on WhatsApp" && ok "boxes send the code" || bad "boxes send the code"; snap t02-sent
  adb shell input text 482; sleep 1; snap t03-three
  # another tap on the boxes, then the other three: the code is checked by itself
  has "Code sent"; read -r x1 y1 x2 y2 <<< "$(at '✓  Code sent on WhatsApp')"; adb shell input tap $((W/2)) $((y1-110)); sleep 1
  adb shell input text 913; sleep 3; has "Invalid or expired OTP" && ok "six digits are checked by themselves" || bad "six digits are checked by themselves"; snap t04-wrong
  # Transactions with 118 rows: there at once, more rows come with the finger
  start $WA tf-many; sleep 14; has "Transaction history" && ok "wallet" || bad "wallet"
  adb logcat -c; tapat "Transaction history"; sleep 1; snap t05-history; has "Debits" && ok "history opens" || bad "history opens"
  adb logcat -d -s TFDBG:I | grep "transactions open" | tee -a "$OUT/result.txt"
  for i in $(seq 1 26); do adb shell input swipe $((W/2)) $((HH*85/100)) $((W/2)) $((HH*15/100)) 120; done; sleep 2; snap t06-history-down
  has "November 2026" && ok "older rows come" || bad "older rows come"
  adb shell input keyevent BACK; sleep 2; has "Transaction history" && ok "back to the wallet" || bad "back to the wallet"
  # Home's end: only Share
  start $H; sleep 16; for i in 1 2 3 4 5 6; do adb shell input swipe $((W/2)) $((HH*80/100)) $((W/2)) $((HH*20/100)) 200; done; sleep 2; snap t07-home-end
  has "Top Games" && bad "no games on Home" || ok "no games on Home"; grep -q "Share True Find" "$OUT/u.xml" && ok "Share is there" || bad "Share is there"
  cat "$OUT/result.txt"; adb logcat -d > "$OUT/logcat-last.txt"
  grep -q FAIL "$OUT/result.txt" && exit 1; exit 0
fi
shot l1-intro 14 $L welcome-intro-still
shot l2-phone 13 $L welcome-phone
shot l3-code 13 $L welcome-verify-typing
shot l4-gender 13 $L welcome-gender
shot l5-voice 13 $L welcome-voice
shot l6-profile 13 $L welcome-profile
shot l7-gender-girl 13 $L welcome-gender-female
shot e1-explore 17 --es tf_preview explore
shot c1-rich 15 $C voice-talkp-rich
shot c2-rich-video 15 $C video-talkp-rich
shot w1-wallet-end 14 $WA tf --es tf_open bottom
shot w2-wallet 14 $WA tf
shot o1-openchat 17 --es tf_preview oc
shot h1-home 17 $H
shot s1-explore 10 --es tf_preview explore --ez tf_slow true
shot s2-openchat 12 --es tf_preview oc --ez tf_slow true
shot s3-wallet 9 $WA tf-hangall
shot s4-money 12 --es tf_preview goonline --es tf_open money --ez tf_slow true
shot s5-home 10 $H --ez tf_slow true
adb shell wm density 480 < /dev/null; sleep 4
shot c1-rich-360 15 $C voice-talkp-rich
shot c2-rich-video-360 15 $C video-talkp-rich
adb shell wm density reset < /dev/null
adb logcat -d > "$OUT/logcat-last.txt"; ls -la "$OUT"
