#!/usr/bin/env bash
# Runs inside the Android emulator job: the chat like Instagram (owner, 1 Dec) in test mode — made-up people, no login,
# nothing is sent anywhere. Big emojis without a bubble (up to 5; more in a bubble), reactions, a reply with the
# message it answers, "Edited"; a tap on my message (Edit · Copy), a long press (the emojis), swipe to reply, Edit.
# The "g…" pictures use real finger gestures on the emulator (tap, long press, swipe), found on screen by their words.
# Output: $2/*.png (+ crash logs if any)
APK="$1"; OUT="${2:?}"
PKG=app.truefind.android
mkdir -p "$OUT"
adb install -r "$APK" || exit 1
adb shell settings put system screen_off_timeout 600000
adb shell settings put global hide_error_dialogs 1 || true
on_top() { timeout 20 adb shell dumpsys activity activities | grep -E "mResumedActivity|topResumedActivity" | grep -q "$PKG"; }
waitlog() { local t=0; while [ $t -lt "$2" ]; do timeout 10 adb logcat -d -s TFDBG:I | grep -q "$1" && return 0; sleep 1; t=$((t+1)); done; echo "  (no '$1' after $2 s)" >> "$OUT/start.txt"; }
start() {
  timeout 30 adb shell am force-stop $PKG
  timeout 30 adb shell pm clear $PKG > /dev/null
  sleep 1
  timeout 15 adb logcat -c
  timeout 60 adb shell am start -W -n $PKG/.MainActivity "$@" >> "$OUT/start.txt" 2>&1
  timeout 15 adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null 2>&1 || true
}
snap() {
  timeout 60 adb exec-out screencap -p > "$OUT/$1.png"
  timeout 20 adb logcat -d -s AndroidRuntime:E | grep -A40 "Process: $PKG" > "$OUT/$1.crash.txt"
  [ -s "$OUT/$1.crash.txt" ] || rm -f "$OUT/$1.crash.txt"
  { echo "== $1"; timeout 20 adb logcat -d -s TFDBG:I | grep TFDBG | tail -12; } >> "$OUT/debug.txt"
}
# shot <name> <seconds after it opened> <how: open = wait for the test step | plain> <the app's test switches…>
shot() {
  local name="$1" wait="$2" how="$3"; shift 3
  echo "== $name $(date +%T)" >> "$OUT/start.txt"
  start "$@"
  if [ "$how" = open ]; then waitlog "preview open" 45; else waitlog "frames so far" 45; fi
  sleep "$wait"
  on_top || { echo "== $name: app not on top" >> "$OUT/start.txt"; }
  snap "$name"
}
# where a text is on the screen ("x y"), from the phone's own view of it
where() { adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1; adb shell cat /sdcard/ui.xml > "$OUT/ui.xml" 2> /dev/null; python3 ci/ui-find.py "$OUT/ui.xml" "$1"; }
# gesture <name> <text to find> <tap | long | swipe>: the chat opens, the finger does it on that message, a picture
gesture() {
  local name="$1" text="$2" how="$3"; shift 3
  echo "== $name $(date +%T)" >> "$OUT/start.txt"
  start --es tf_preview chatroom --ez tf_premium true
  waitlog "frames so far" 45; sleep 8
  local at; at=$(where "$text")
  if [ -z "$at" ]; then echo "  $name: '$text' not found on screen" >> "$OUT/start.txt"; snap "$name-NOTFOUND"; return; fi
  set -- $at
  case "$how" in
    tap)   adb shell input tap "$1" "$2" ;;
    long)  adb shell input swipe "$1" "$2" "$1" "$2" 900 ;;
    swipe) adb shell input swipe "$(( $1 - 120 ))" "$2" "$(( $1 + 330 ))" "$2" 320 ;;
  esac
  sleep 2
  snap "$name"
}
C="--es tf_preview chatroom"
# ── the chat (made-up messages): big emojis, more than 5 in a bubble, reactions, a reply, Edited ──
shot m01-chat 8 plain $C --ez tf_premium true
# ── the pieces, opened by the test switch ──
shot m02-tap-my-message-edit-copy 4 open $C --ez tf_premium true --es tf_open msgtap
shot m03-long-press-emojis 5 open $C --ez tf_premium true --es tf_open react
shot m04-swipe-reply-box 4 open $C --ez tf_premium true --es tf_open reply
shot m05-edit-message 4 open $C --ez tf_premium true --es tf_open editing
shot m06-reply-sent 6 open $C --ez tf_premium true --es tf_open sayreply
shot m07-chat-pink 8 plain $C --ez tf_premium true --ez tf_tfchat true
# ── the same with a real finger on the emulator ──
gesture g01-real-tap-my-message "Haan, pakka! 😊 5 baje?" tap
gesture g02-real-long-press "Kal coffee pe milte hain? ☕" long
gesture g03-real-swipe-right "Kal coffee pe milte hain? ☕" swipe
adb logcat -d > "$OUT/logcat-last.txt"
ls -la "$OUT"
