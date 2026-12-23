#!/usr/bin/env bash
# which part of the chat's GIF tray stops the test phone when animations are on (23 Dec 2026, work branch only)
APK="$1"; OUT="$2"; PKG=app.truefind.android
T() { timeout "$@"; }
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}"
RESTARTS=0
alive() { [ "$(T 10 adb get-state 2>/dev/null | tr -d '\r')" = device ]; }
anims() { for k in animator_duration_scale transition_animation_scale window_animation_scale; do T 15 adb shell settings put global $k "$1"; done; }
restart() {
  RESTARTS=$((RESTARTS+1)); echo "   starting the phone again (#$RESTARTS) $(date +%T)" >> "$OUT/result.txt"
  pkill -9 -f qemu-system 2>/dev/null; pkill -9 -f "emulator/emulator" 2>/dev/null; sleep 3
  T 20 adb kill-server > /dev/null 2>&1; T 20 adb start-server > /dev/null 2>&1
  nohup "$SDK/emulator/emulator" -port 5554 -avd test -no-window -gpu swiftshader_indirect -noaudio -no-boot-anim -camera-back none -no-snapshot > "$OUT/emulator-$RESTARTS.log" 2>&1 &
  T 240 adb wait-for-device || return 1
  local t=0
  while [ $t -lt 300 ]; do [ "$(T 10 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 3; t=$((t+3)); done
  sleep 5; T 15 adb shell input keyevent 82; T 15 adb shell settings put system screen_off_timeout 600000; T 15 adb shell settings put global hide_error_dialogs 1
  T 240 adb install -r "$APK" > /dev/null || return 1
}
one() {
  local name="$1"; shift
  alive || restart || return 0
  anims 1
  T 30 adb shell am force-stop $PKG; T 30 adb shell pm clear $PKG > /dev/null; sleep 1; T 15 adb logcat -c
  T 200 adb logcat -v threadtime > "$OUT/$name.live.txt" 2>&1 &
  local lc=$!
  T 90 adb shell am start -W -n $PKG/.MainActivity --es tf_preview chatroom --ez tf_premium true --es tf_chat m2 "$@" > /dev/null 2>&1
  local t=0
  while [ $t -lt 22 ]; do sleep 2; t=$((t+2)); alive || { echo "$name: the phone STOPPED after $t s" >> "$OUT/result.txt"; ls -la /tmp/android-runner/emu-crash*/ >> "$OUT/result.txt" 2>&1; break; }; done
  if alive; then T 60 adb exec-out screencap -p > "$OUT/$name.png"; echo "$name: fine" >> "$OUT/result.txt"; fi
  kill $lc 2>/dev/null; wait $lc 2>/dev/null
}
one a-chat
one b-sweet --es tf_open gif
one c-noticket --es tf_open gp-noticket
one d-noshine --es tf_open gp-noshine
one e-noemoji --es tf_open gp-noemoji
one f-noslide --es tf_open gp-noslide
one g-full --es tf_open gifpremium
one h-full-again --es tf_open gifpremium
cat "$OUT/result.txt"
