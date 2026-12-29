#!/usr/bin/env bash
# Sign-up on the purple stage (owner, 29 Dec 2026) with real fingers and the real keyboard, made-up answers, nobody is signed
# in: Get started → number → code (wrong, then right) → girl → voice → profile (avatar page, state, city) and the boy's way.
# loginwalk / loginwalk30: checks with pictures · scalelogin: animations on, films and frame times. Output: $2
APK="$1"; OUT="${2:?}"; SET="${3:-loginwalk}"; PKG=app.truefind.android; mkdir -p "$OUT"
adb install -r "$APK" || exit 1
adb shell settings put system screen_off_timeout 1800000; adb shell settings put global hide_error_dialogs 1; adb shell settings put secure show_ime_with_hard_keyboard 1
A=0; [ "$SET" = scalelogin ] && A=1
for k in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $k $A; done
start() { adb shell am force-stop $PKG; adb shell pm clear $PKG > /dev/null; sleep 1; for p in POST_NOTIFICATIONS RECORD_AUDIO; do adb shell pm grant $PKG android.permission.$p 2>/dev/null; done; adb logcat -c; timeout 90 adb shell am start -W -n $PKG/.MainActivity "$@" > /dev/null; }
snap() { adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null 2>&1; sleep 1; timeout 60 adb exec-out screencap -p > "$OUT/$1.png"; }
dump() { for i in 1 2 3 4; do rm -f "$OUT/u.xml"; adb shell rm -f /sdcard/u.xml; adb shell uiautomator dump /sdcard/u.xml > /dev/null 2>&1; adb exec-out cat /sdcard/u.xml > "$OUT/u.xml" 2>/dev/null; grep -q "<hierarchy" "$OUT/u.xml" && return; sleep 2; done; }
tap() { dump; python3 - "$OUT/u.xml" "$1" "${2:-0}" > /tmp/at <<'PY'
import re,sys,xml.etree.ElementTree as E
hit=[n for n in E.parse(sys.argv[1]).iter('node') if sys.argv[2] in (n.get('content-desc'),(n.get('text') or '').lstrip('\ufffc '))]
if hit:
    a,b,c,d=map(int,re.findall(r'\d+',hit[int(sys.argv[3])].get('bounds'))); print((a+c)//2,(b+d)//2)
PY
  if [ -s /tmp/at ]; then adb shell input tap $(cat /tmp/at); else echo "  (nothing to tap: $1)" | tee -a "$OUT/result.txt"; fi; }
has() { dump; grep -q "$1" "$OUT/u.xml"; }
hasnt() { dump; ! grep -q "$1" "$OUT/u.xml"; }
kb() { adb shell dumpsys input_method | grep -q "mInputShown=true"; }
nokb() { ! kb; }
chk() { local n="$1"; shift; if "$@"; then echo "PASS $n"; else echo "FAIL $n"; cp "$OUT/u.xml" "$OUT/fail-${n// /-}.xml"; snap "fail-${n// /-}"; fi | tee -a "$OUT/result.txt"; }
frames() { echo "== $1"; adb shell dumpsys gfxinfo $PKG | grep -E "Total frames|Janky frames:|percentile"; adb logcat -d -s Choreographer:I | grep -i skipped | tail -5; }
adb shell am start -W -n $PKG/.MainActivity --es tf_login welcome-intro > /dev/null 2>&1; sleep 15
if [ "$SET" = scalelogin ]; then
  start --es tf_login welcome-phone-walk; sleep 10; adb shell dumpsys gfxinfo $PKG reset > /dev/null
  adb shell screenrecord --size 540x1200 --time-limit 60 --bit-rate 6000000 /sdcard/f.mp4 & p=$!; sleep 2
  tap "10-digit number"; sleep 2; adb shell input text 9876543210; sleep 1; tap "Send code"; sleep 4; adb shell input text 482913; sleep 3; adb shell input text 123456; sleep 5
  tap Female; sleep 2; tap Continue; sleep 4; tap "Start recording"; sleep 6; tap "Stop and check"; sleep 2; tap Continue; sleep 4; tap "Your name"; sleep 2; adb shell input text "Priya"; wait $p
  adb pull /sdcard/f.mp4 "$OUT/walk.mp4" > /dev/null 2>&1; frames walk > "$OUT/frames.txt" 2>&1
  for v in phone verify gender voice profile-female; do start --es tf_login welcome-$v; sleep 9; adb shell dumpsys gfxinfo $PKG reset > /dev/null; sleep 6; frames $v >> "$OUT/frames.txt" 2>&1; done
  adb shell dumpsys meminfo $PKG | grep -E "TOTAL|Graphics|Native Heap|Views" > "$OUT/mem.txt"
else
  for who in girl boy; do
    start --es tf_login welcome-intro-walk; sleep 14; [ $who = girl ] && { chk "get started" has "Get started"; snap $who-0; }
    tap "Get started"; sleep 4; chk "$who number page" has "Mobile number"
    adb shell input tap 540 1500; tap "10-digit number"; sleep 3; chk "$who keyboard up" kb; snap $who-1-keys
    tap "Send code"; sleep 2; chk "$who empty number is refused" has "valid 10-digit"
    adb shell input text 98765; sleep 1; tap "Send code"; sleep 2; chk "$who short number is refused" has "valid 10-digit"
    adb shell input text 43210; sleep 2; snap $who-2-number; tap "Send code"; sleep 4
    chk "$who code page" has "Code sent on WhatsApp"; chk "$who keyboard stays" kb; snap $who-3-code
    adb shell input text 482; sleep 2; snap $who-4-typing
    tap Edit; sleep 3; chk "$who edit opens the number" has "Send code"; chk "$who keyboard on edit" kb; snap $who-5-edit
    tap "Send code"; sleep 4; chk "$who code again" has "Code sent on WhatsApp"
    adb shell input text 111111; sleep 4; chk "$who wrong code said" has "Invalid or expired OTP"; chk "$who keyboard after a wrong code" kb; snap $who-6-wrong
    adb shell input text 123456; sleep 5; chk "$who gender page" has "Tap one"; chk "$who keyboard gone" nokb; snap $who-7-gender
    tap Continue; sleep 2; chk "$who needs a choice" has "Tap one"
    if [ $who = girl ]; then
      tap Female; sleep 1; tap Continue; sleep 4; chk "girl voice page" has "quick voice check"; snap girl-8-voice
      tap "Start recording"; sleep 1; snap girl-9-early; sleep 5; tap "Stop and check"; sleep 3; chk "girl voice passed" has "Voice verified"; snap girl-10-passed
      tap Continue; sleep 4
    else tap Male; sleep 1; tap Continue; sleep 4; chk "boy has no voice page" hasnt "quick voice check"; fi
    chk "$who profile page" has "Create profile"; snap $who-11-profile
    tap "Create profile"; sleep 2; chk "$who empty profile is refused" has "Please enter your name"; snap $who-12-refused
    tap "Your name"; sleep 3; adb shell input text "Asha%sVerma"; sleep 2; snap $who-13-name; adb shell input keyevent KEYCODE_ENTER; sleep 2
    adb shell input text 31022001; sleep 2; chk "$who false date" has "real date"; for i in 1 2 3 4 5 6 7 8; do adb shell input keyevent KEYCODE_DEL; done
    adb shell input text 14082002; sleep 2; snap $who-14-date; adb shell input keyevent BACK; sleep 2; snap $who-15-filled
    tap "My avatar"; sleep 5; chk "$who avatar page" has "Save"; snap $who-16-avatar; tap Save; sleep 4; chk "$who back on the profile" has "Create profile"; snap $who-17-face
    adb shell input keyevent BACK; sleep 4; [ $who = boy ] && chk "boy back to gender" has "Tap one"; [ $who = girl ] && chk "girl back" hasnt "Create profile"; snap $who-18-back
    tap Continue; sleep 4; [ $who = girl ] && { has "Create profile" || { tap Continue; sleep 4; }; }
    chk "$who name was kept" has "Asha Verma"
    tap "Create profile"; sleep 4; chk "$who state list" has "Select State"; tap Goa; sleep 4; chk "$who city list" has "Select City"; snap $who-19-city
    tap "North Goa"; sleep 5; snap $who-20-end; chk "$who saved without an error" hasnt "Could not"
    adb shell pidof $PKG > /dev/null && echo "PASS $who app alive" >> "$OUT/result.txt"
  done
fi
adb logcat -d -b crash > "$OUT/crash-log.txt"; cat "$OUT/result.txt" 2>/dev/null; exit 0
