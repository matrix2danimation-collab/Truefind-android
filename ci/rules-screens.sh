#!/usr/bin/env bash
# Emulator pictures of every place that tells the call price (test mode: made-up data, no login, nothing sent anywhere).
# usage: rules-screens.sh <apk> <out dir>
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

shot cr01-home-cards 10 $P home --es tf_open cards1
shot cr02-confirm 9 $P home --es tf_open confirm
shot cr03-person 9 $P home --es tf_open person
shot cr04-explore 12 $P explore
shot cr05-wallet 10 $P wallet
shot cr06-dialog 9 $P home
exit 0
