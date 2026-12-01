#!/usr/bin/env bash
# The phone's Back on every page (test set "backtest", 1 Dec 2026): the app (made-up data) opens each case's pages
# from Home and presses Back until it is on Home again, writing one TFBACK line per Back (back-log.txt).
# A Back that stays on the same page or lands on a page that was never open is marked PROBLEM (problems.txt).
APK="$1"; OUT="$2"; PKG=app.truefind.android
mkdir -p "$OUT"
ADB="$(command -v adb)"
adb() { timeout 120 "$ADB" "$@"; }
alive() { [ "$(timeout 10 "$ADB" get-state 2>/dev/null | tr -d '\r')" = device ]; }
timeout 240 "$ADB" install -r "$APK" || exit 1
adb shell settings put system screen_off_timeout 600000
adb shell settings put global hide_error_dialogs 1
for k in animator_duration_scale transition_animation_scale window_animation_scale; do adb shell settings put global $k 1; done
adb shell am force-stop $PKG; adb shell pm clear $PKG > /dev/null
adb logcat -c
"$ADB" logcat -v time -s TFBACK:I AndroidRuntime:E > "$OUT/back-stream.txt" 2>/dev/null &
STREAM=$!
X="--es tf_preview backtest"
timeout 90 "$ADB" shell am start -W -n $PKG/.MainActivity $X > "$OUT/start.txt" 2>&1
( while alive; do
    sleep 4
    if ! adb shell dumpsys activity activities | grep -E "topResumedActivity|mResumedActivity" | grep -q "$PKG"; then
      echo "$(date +%T) app not on top: brought back" >> "$OUT/start.txt"
      adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null 2>&1
      adb shell am start -n $PKG/.MainActivity $X > /dev/null 2>&1
    fi
  done ) &
KEEP=$!
trap 'kill $KEEP $STREAM 2>/dev/null' EXIT
# 16 cases × about 6 steps × 3.2 s: about 5–6 minutes
t=0
while [ $t -lt 900 ]; do
  grep -q "TFBACK.*: end" "$OUT/back-stream.txt" 2>/dev/null && break
  alive || { echo "the test phone stopped" >> "$OUT/problems.txt"; break; }
  sleep 5; t=$((t+5))
done
timeout 40 "$ADB" exec-out screencap -p > "$OUT/back-end.png"
kill $STREAM 2>/dev/null
grep "TFBACK" "$OUT/back-stream.txt" | sed 's/^.*TFBACK[^:]*: //' > "$OUT/back-log.txt"
grep "PROBLEM" "$OUT/back-log.txt" >> "$OUT/problems.txt"
timeout 30 "$ADB" logcat -d -b crash > "$OUT/crash-log.txt" 2>/dev/null
cat "$OUT/back-log.txt" | head -150
ls -la "$OUT"
