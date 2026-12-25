#!/usr/bin/env bash
# The opening screen (owner, 24 Dec 2026: "Voice wave" with the moving logo), filmed on a phone: opened by the icon with the app
# closed, again with the app still in memory, by a link (no opening screen) and with the phone's animations off.
# Kept: open-cold.mp4, open-warm.mp4, open-link.mp4, open-still.mp4 (frames are cut from them afterwards), open-end-*.png, open-log.txt
APK="$1"; OUT="$2"; PKG=app.truefind.android
mkdir -p "$OUT"
ADB="$(command -v adb)"; adb() { timeout 120 "$ADB" "$@"; }
timeout 240 "$ADB" install -r "$APK" > /dev/null || exit 1
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS > /dev/null 2>&1
adb shell settings put system screen_off_timeout 600000; adb shell settings put global hide_error_dialogs 1
adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard > /dev/null 2>&1
anim() { for s in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $s $1; done; }
film() { # name, command…
  local n="$1"; shift
  adb logcat -c
  adb shell screenrecord --size 540x1200 --time-limit 16 --bit-rate 6000000 /sdcard/$n.mp4 & local p=$!
  sleep 1.5; adb shell "$*" > /dev/null 2>&1; wait $p; sleep 1
  adb pull /sdcard/$n.mp4 "$OUT/$n.mp4" > /dev/null 2>&1
  adb exec-out screencap -p > "$OUT/$n-end.png"
  { echo "== $n"; adb logcat -d -s TFDBG:I | grep -E "boot|mode:|opening film"; adb logcat -d | grep -E "Displayed $PKG|Skipped [0-9]+ frames"; } >> "$OUT/open-log.txt"
}
START="am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $PKG/.MainActivity"
anim 1
# the first start after an install is slower than any other: not filmed
adb shell $START > /dev/null; sleep 15; adb shell am force-stop $PKG; adb shell input keyevent KEYCODE_HOME; sleep 3
film open-cold "$START"
adb shell input keyevent KEYCODE_BACK; sleep 1; adb shell input keyevent KEYCODE_BACK; sleep 1; adb shell input keyevent KEYCODE_HOME; sleep 3
film open-warm "$START"
adb shell am force-stop $PKG; sleep 2
film open-link "am start -a android.intent.action.VIEW -d https://truefindapp.com/wallet -n $PKG/.MainActivity"
# the pages holding the main thread up on purpose (25 Dec 2026): the opening must move on
adb shell am force-stop $PKG; sleep 2
film open-jam "$START --ez opening_jam true"
# opened again and again: closed with Back, and closed fully
adb logcat -c
for n in 1 2 3 4 5 6 7 8 9 10 11 12; do
  adb shell $START > /dev/null; sleep 7
  if [ $((n % 3)) = 0 ]; then adb shell am force-stop $PKG; else adb shell input keyevent KEYCODE_BACK; sleep 0.6; adb shell input keyevent KEYCODE_BACK; fi
  sleep 1.5
done
{ echo "== again and again"; adb logcat -d -s TFDBG:I | grep "opening film"; adb shell pidof $PKG; } >> "$OUT/open-log.txt"
adb shell am force-stop $PKG; anim 0; sleep 2
film open-still "$START"
anim 1; adb shell am force-stop $PKG; sleep 2

adb logcat -d -b crash > "$OUT/crash-log.txt" 2>&1
exit 0
