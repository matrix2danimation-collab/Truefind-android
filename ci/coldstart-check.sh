#!/usr/bin/env bash
# Runs inside the Android emulator job (set coldstart): the app is started from nothing many times, to find a start that
# stays on the logo (28 Dec 2026: 5 of 40 starts of the "uiyes" pictures did). A = exactly as that set did it (emptied, its
# permissions given back at once, started at once) · B = the same with a wait after emptying · C = a new person's first
# opening by the icon · D = an ordinary opening by the icon. A start not done in 30 s is written down with what the phone says.
APK="$1"; OUT="${2:?}"
PKG=app.truefind.android
mkdir -p "$OUT"
adb root > /dev/null 2>&1; sleep 3; adb wait-for-device
adb install -r "$APK" || exit 1
adb shell settings put system screen_off_timeout 600000
adb shell settings put global hide_error_dialogs 1 || true
grants() { for p in RECORD_AUDIO CAMERA POST_NOTIFICATIONS; do adb shell pm grant $PKG android.permission.$p 2>/dev/null || true; done; }
one() {
  local kind="$1" n="$2" t0 t1 r
  timeout 30 adb shell am force-stop $PKG
  case "$kind" in
    A) timeout 30 adb shell pm clear $PKG > /dev/null; grants ;;
    B) timeout 30 adb shell pm clear $PKG > /dev/null; sleep 1; grants; sleep 1 ;;
    C) timeout 30 adb shell pm clear $PKG > /dev/null; sleep 2 ;;
    D) sleep 1 ;;
  esac
  adb logcat -b all -c
  t0=$(date +%s%3N)
  if [ "$kind" = A ] || [ "$kind" = B ]; then r=$(timeout 30 adb shell am start -W -n $PKG/.MainActivity --es tf_wallet tf-new 2>&1)
  else r=$(timeout 30 adb shell am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $PKG/.MainActivity 2>&1); fi
  t1=$(date +%s%3N)
  if echo "$r" | grep -q "Status: ok"; then echo "$kind $n ok $((t1-t0)) ms  $(echo "$r" | grep TotalTime)" >> "$OUT/starts.txt"
  else
    echo "$kind $n STUCK after $((t1-t0)) ms: $(echo "$r" | tr '\n' ' ')" >> "$OUT/starts.txt"
    local f="$OUT/stuck-$kind$n.txt" pid
    pid=$(adb shell pidof $PKG | tr -d '\r')
    { echo "pid: $pid"; adb shell ps -A | grep -i truefind
      echo "-- activities"; adb shell dumpsys activity activities | grep -iE "truefind|state=|Resumed" | head -40
      echo "-- what the phone says"; adb logcat -b all -d | grep -iE "truefind|permissions revoked|am_kill|am_proc|am_anr|Killing|TFDBG|has died|$pid" | tail -160
      [ -n "$pid" ] && { echo "-- threads"; adb shell debuggerd -b "$pid" 2>&1 | head -1500; } } > "$f" 2>&1
    adb exec-out screencap -p > "$OUT/stuck-$kind$n.png"
  fi
  sleep 3
}
for n in $(seq 1 14); do one A $n; done
for n in $(seq 1 10); do one B $n; done
for n in $(seq 1 10); do one C $n; done
for n in $(seq 1 10); do one D $n; done
echo "ok: $(grep -c ' ok ' "$OUT/starts.txt")  stuck: $(grep -c STUCK "$OUT/starts.txt")" >> "$OUT/starts.txt"
cat "$OUT/starts.txt"
