#!/usr/bin/env bash
# Runs inside the Android emulator job: the new Reconnect (owner, 30 Nov) in test mode — made-up people, no login,
# nobody is called or charged. The Reconnect tab (people you talked to on calls, locked / open chats, the plan
# card, delete), one chat in the owner's purple design (open, locked, the plan card over it), the Home card,
# Get Started screen 2 and the chat during a call. Output: $2/*.png (+ crash logs if any)
APK="$1"; OUT="${2:?}"
# $3 (optional): only these pictures — the starts of their names, e.g. "a05 b01 c0"
PICK="${3:-}"
PKG=app.truefind.android
mkdir -p "$OUT"
adb install -r "$APK" || exit 1
adb shell settings put system screen_off_timeout 600000
adb shell settings put global hide_error_dialogs 1 || true
on_top() { timeout 20 adb shell dumpsys activity activities | grep -E "mResumedActivity|topResumedActivity" | grep -q "$PKG"; }
waitlog() { local t=0; while [ $t -lt "$2" ]; do timeout 10 adb logcat -d -s TFDBG:I | grep -q "$1" && return 0; sleep 1; t=$((t+1)); done; echo "  (no '$1' after $2 s)" >> "$OUT/start.txt"; }
# shot <name> <seconds after it opened> <how: open = wait for the test step | plain> <the app's test switches…>
shot() {
  local name="$1" wait="$2" how="$3"; shift 3
  if [ -n "$PICK" ]; then local hit=0 p; for p in $PICK; do [[ "$name" == $p* ]] && hit=1; done; [ $hit = 1 ] || return 0; fi
  # every phone command has a time limit (one stuck command must not hold up the rest)
  timeout 30 adb shell am force-stop $PKG
  timeout 30 adb shell pm clear $PKG > /dev/null
  # the call screens need the microphone and the camera (a cleared app has lost them)
  timeout 15 adb shell pm grant $PKG android.permission.RECORD_AUDIO 2>/dev/null || true
  timeout 15 adb shell pm grant $PKG android.permission.CAMERA 2>/dev/null || true
  sleep 1
  timeout 15 adb logcat -c
  echo "== $name $(date +%T)" >> "$OUT/start.txt"
  timeout 60 adb shell am start -W -n $PKG/.MainActivity "$@" >> "$OUT/start.txt" 2>&1
  timeout 15 adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null 2>&1 || true
  if [ "$how" = open ]; then waitlog "preview open" 45; else waitlog "frames so far" 45; fi
  sleep "$wait"
  if ! on_top; then
    { echo "== $name: app not on top"; adb logcat -d -b main,system,crash | grep -iE "truefind|FATAL|ANR in|has died" | tail -40; } > "$OUT/$name.why.txt"
    timeout 60 adb shell am start -W -n $PKG/.MainActivity "$@" > /dev/null 2>&1; sleep $((wait + 6))
  fi
  timeout 15 adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null 2>&1 || true
  timeout 60 adb exec-out screencap -p > "$OUT/$name.png"
  timeout 20 adb logcat -d -s AndroidRuntime:E | grep -A40 "Process: $PKG" > "$OUT/$name.crash.txt"
  [ -s "$OUT/$name.crash.txt" ] || rm -f "$OUT/$name.crash.txt"
  { echo "== $name"; timeout 20 adb logcat -d -s TFDBG:I | grep TFDBG | tail -12; } >> "$OUT/debug.txt"
}
R="--es tf_preview recent"
# ── the Reconnect tab ──
shot a01-reconnect-no-plan 6 open $R
shot a02-reconnect-with-plan 6 open $R --ez tf_premium true
shot a03-reconnect-unread 4 open $R --ez tf_premium true --es tf_open unread
shot a04-plans-card 5 open $R --es tf_open plans
shot a05-unlock-no-plan 5 open $R --es tf_open unlock
shot a06-unlock-with-plan 5 open $R --ez tf_premium true --es tf_open unlock
shot a07-delete-chat 3 open $R --ez tf_premium true --es tf_open delete
shot a08-reconnect-empty 6 open $R --ez tf_nochats true
shot a09-tap-locked-row 8 open $R --ez tf_premium true --es tf_open openlocked
shot a10-reconnect-scrolled 4 open $R --ez tf_premium true --es tf_open scroll
# ── one chat (the owner's purple picture) ──
C="--es tf_preview chatroom"
shot b01-chat-open 8 plain $C --ez tf_premium true
shot b02-chat-locked 8 plain $C --es tf_chat m5
shot b03-chat-locked-plans 6 open $C --es tf_chat m5 --es tf_open unlock
shot b04-chat-locked-with-plan 6 open $C --ez tf_premium true --es tf_chat m5 --es tf_open unlock
shot b05-chat-gifts 5 open $C --ez tf_premium true --es tf_open gif
shot b06-chat-emoji 4 open $C --ez tf_premium true --es tf_open emoji
shot b07-chat-typing 4 open $C --ez tf_premium true --es tf_open typing
shot b08-chat-menu 4 open $C --ez tf_premium true --es tf_open menu
shot b09-chat-profile 5 open $C --ez tf_premium true --es tf_open profile
shot b10-chat-calling 3 open $C --ez tf_premium true --es tf_open calling
shot b11-chat-short 8 plain $C --ez tf_premium true --es tf_chat m3
shot b12-chat-sent 6 open $C --ez tf_premium true --es tf_open say
# ── Home's Reconnect card, Get Started screen 2, the chat during a call ──
shot c02-intro-2 5 open --es tf_login welcome-intro-2-still
shot c03-call-go-to-chat 13 plain --es tf_call voice-liked --es tf_open peer
shot c04-call-chat-locked 13 plain --es tf_call voice-liked --es tf_open peerlocked
shot c05-call-reconnect-card 13 plain --es tf_call voice-liked --es tf_open premium
shot c06-home 8 open --es tf_preview home --es tf_open scroll1
adb logcat -d > "$OUT/logcat-last.txt"
ls -la "$OUT"
