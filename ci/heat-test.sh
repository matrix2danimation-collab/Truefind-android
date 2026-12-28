#!/usr/bin/env bash
# Home on a hot phone nobody touches (28 Dec 2026, Heat.kt): frames drawn in 10 s, cool / severely hot / hot and just touched
APK="$1"; OUT="$2"; PKG=app.truefind.android
mkdir -p "$OUT"
ADB="$(command -v adb)"; adb() { timeout 120 "$ADB" "$@"; }
adb root > /dev/null 2>&1; sleep 4; timeout 60 "$ADB" wait-for-device
timeout 240 "$ADB" install -r "$APK" > /dev/null || exit 1
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS > /dev/null 2>&1
for a in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $a 1; done
adb shell settings put global hide_error_dialogs 1
adb shell settings put system screen_off_timeout 600000
adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard > /dev/null 2>&1
adb shell cmd thermalservice override-status 0
adb shell am start -W -n $PKG/.MainActivity --es tf_preview home > "$OUT/start.txt" 2>&1
sleep 30; adb exec-out screencap -p > "$OUT/heat-home.png"
count() { adb shell dumpsys gfxinfo $PKG reset > /dev/null; sleep 10; echo "$1: $(adb shell dumpsys gfxinfo $PKG | grep -m1 'Total frames rendered')" | tee -a "$OUT/heat.txt"; }
count "cool, untouched 10 s"
adb shell cmd thermalservice override-status 3; sleep 12; count "severely hot, untouched 10 s"
adb exec-out screencap -p > "$OUT/heat-rest.png"
adb shell input swipe 540 1500 540 1300 200; adb shell dumpsys gfxinfo $PKG reset > /dev/null; sleep 5; echo "hot, just touched, 5 s: $(adb shell dumpsys gfxinfo $PKG | grep -m1 'Total frames rendered')" | tee -a "$OUT/heat.txt"
adb shell cmd thermalservice override-status 0; sleep 2; count "cool again, 10 s"
adb logcat -d -b crash > "$OUT/crash-log.txt" 2>&1; cat "$OUT/crash-log.txt" | head -20
exit 0
