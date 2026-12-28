#!/usr/bin/env bash
# The Home button pressed while the app is still opening, then back into it (25 Dec 2026: one picture was black). The screen is
# photographed 3, 6 and 11 s after coming back; which windows are up at that moment is written down.
APK="$1"; OUT="$2"; PKG=app.truefind.android; mkdir -p "$OUT"; L="$OUT/home-log.txt"
ADB="$(command -v adb)"; adb() { timeout 120 "$ADB" "$@"; }
timeout 240 "$ADB" install -r "$APK" > /dev/null || exit 1
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS > /dev/null 2>&1
adb shell settings put system screen_off_timeout 1800000; adb shell settings put global hide_error_dialogs 1
adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard > /dev/null 2>&1
for a in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $a 1; done
START="am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $PKG/.MainActivity"
LINK="am start -a android.intent.action.VIEW -d https://truefindapp.com/ -n $PKG/.MainActivity"
adb shell $START > /dev/null; sleep 15
one() { # name, start command, wait
  adb shell am force-stop $PKG; sleep 2; adb logcat -c
  adb shell "$2" > /dev/null; sleep $3; adb shell input keyevent KEYCODE_HOME; sleep 2; adb shell "$2" > /dev/null
  echo "== $1 after $3 s" >> "$L"
  for w in 2 3 6; do sleep $w; t=$((${t:-0} + w)); adb exec-out screencap -p > "$OUT/$1-$3-$t.png"; adb shell dumpsys window windows | grep -E "Window #.*(truefind|Snapshot|Splash|Starting)|mDrawState=.*" | grep -A1 -E "truefind|Snapshot|Splash|Starting" | tr -d '\r' >> "$L"; done; t=0
  adb logcat -d | grep -E "Displayed $PKG|opening film" >> "$L"
}
for s in 0.1 0.2 0.3 0.4 0.5 0.7 0.9 1.2 1.6 2.2; do one icon "$START" $s; done
for s in 0.30 0.31 0.32 0.33; do one icon "$START" $s; done
for s in 0.2 0.3 0.4 0.5 0.7; do one link "$LINK" $s; done
adb logcat -d -b crash > "$OUT/crash-log.txt" 2>&1
exit 0
