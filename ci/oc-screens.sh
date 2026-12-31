#!/usr/bin/env bash
# Emulator pictures of Open Chat (test mode: made-up texts from OpenChatDemo, no login, nothing sent anywhere).
# usage: oc-screens.sh <apk> <out dir>
APK="$1"; OUT="$2"; SET="${3:-et}"
PKG=app.truefind.android
mkdir -p "$OUT"
adb install -r "$APK" || exit 1
adb shell settings put system screen_off_timeout 600000
adb shell settings put global hide_error_dialogs 1

waitlog() {
  local t=0
  while [ $t -lt "$2" ]; do adb logcat -d -s TFDBG:I | grep -q "$1" && return 0; sleep 1; t=$((t+1)); done
  echo "  (no '$1' after $2 s)" >> "$OUT/start.txt"
}
P="--es tf_preview"
shot() {
  local name="$1"; local wait="$2"; shift 2
  adb shell am force-stop $PKG
  adb shell pm clear $PKG > /dev/null
  sleep 1
  adb logcat -c
  echo "== $name" >> "$OUT/start.txt"
  adb shell am start -W -n $PKG/.MainActivity "$@" >> "$OUT/start.txt" 2>&1
  case "$*" in
    *tf_open*) waitlog "preview open" 60; sleep "$wait" ;;
    *) waitlog "frames so far" 60; sleep "$wait" ;;
  esac
  adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null 2>&1
  adb exec-out screencap -p > "$OUT/$name.png"
  adb logcat -d -s AndroidRuntime:E | grep -A40 "Process: $PKG" > "$OUT/$name.crash.txt"
  [ -s "$OUT/$name.crash.txt" ] || rm -f "$OUT/$name.crash.txt"
  { echo "== $name"; adb logcat -d -s TFDBG:I | grep TFDBG; } >> "$OUT/debug.txt"
  { echo "== $name"; adb shell dumpsys gfxinfo $PKG | grep -E "Total frames|Janky|percentile|Number "; } >> "$OUT/frames.txt"
}

# a first (cold) start on a fresh emulator is very slow: warm the app up once, no picture
adb shell am start -W -n $PKG/.MainActivity --es tf_preview oc > /dev/null 2>&1; sleep 15; adb shell am force-stop $PKG

shot oc01-boy 6 $P oc
shot oc02-girl 6 $P oc --ez tf_girl true
shot oc03-person 3 $P oc --es tf_open person
shot oc04-tools 3 $P oc --es tf_open tools
shot oc05-hold-mine 3 $P oc --es tf_open hold
shot oc06-hold-her 3 $P oc --es tf_open holdher
shot oc07-reply 3 $P oc --es tf_open reply
shot oc08-edit 3 $P oc --es tf_open edit
shot oc09-first 3 $P oc --es tf_open first
shot oc09b-first-sent 5 $P oc --es tf_open firstsent
shot oc09c-first-girl 5 $P oc --ez tf_girl true --es tf_open first
shot oc09d-girl-free-over 5 $P oc --ez tf_girl true --es tf_scene freeover
shot oc09e-girl-pays 5 $P oc --ez tf_girl true --es tf_scene freeover --es tf_open sent
shot oc09f-girl-low 3 $P oc --ez tf_girl true --es tf_scene freeover --es tf_open low
shot oc24-typing-me 4 $P oc --es tf_open typing
shot oc25-typing-someone 4 $P oc --es tf_open someone
shot oc26-typing-both 4 $P oc --es tf_open bothtype
shot oc27-my-own-echo 4 $P oc --es tf_open mykey
shot oc28-typing-sent 5 $P oc --es tf_open typesend
shot oc29-typing-stop 5 $P oc --es tf_open typestop
shot oc30-typing-empty 4 $P oc --es tf_scene empty --es tf_open typing
shot oc31-talk 16 $P oc --es tf_scene empty --es tf_open talk
shot oc10-low 3 $P oc --es tf_open low
shot oc11-number 3 $P oc --es tf_open number
shot oc12-abuse 4 $P oc --es tf_open abuse
shot oc13-sent 5 $P oc --es tf_open sent
shot oc14-long 3 $P oc --es tf_open long
shot oc15-emoji 3 $P oc --es tf_open emoji
shot oc16-keyboard 5 $P oc --es tf_open keyboard
shot oc17-report 3 $P oc --es tf_open report
shot oc18-same 3 $P oc --es tf_open same
shot oc19-empty 5 $P oc --es tf_scene empty
shot oc20-off 5 $P oc --es tf_scene off
shot oc21-home-bar 8 $P home
shot oc22-live-bar 6 $P nav-live
# a long list pushed up and down fast: its frame numbers are in frames.txt
adb shell am force-stop $PKG; adb logcat -c
adb shell am start -W -n $PKG/.MainActivity $P oc --es tf_scene speed > /dev/null 2>&1; sleep 9
adb shell dumpsys gfxinfo $PKG reset > /dev/null
for i in 1 2 3 4 5 6; do adb shell input swipe 500 700 500 1700 150; sleep 0.6; done
for i in 1 2 3 4 5 6; do adb shell input swipe 500 1700 500 700 150; sleep 0.6; done
{ echo "== oc speed (emulator)"; adb shell dumpsys gfxinfo $PKG | grep -E "Total frames|Janky|percentile"; } >> "$OUT/frames.txt"
adb exec-out screencap -p > "$OUT/oc23-speed.png"
adb logcat -d -s AndroidRuntime:E | grep -A40 "Process: $PKG" > "$OUT/oc23.crash.txt"; [ -s "$OUT/oc23.crash.txt" ] || rm -f "$OUT/oc23.crash.txt"
exit 0
