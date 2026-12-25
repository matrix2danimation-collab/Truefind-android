#!/usr/bin/env bash
# Does a page that was closed with Back stay in memory? (25 Dec 2026.) Opened and closed 8 times by the icon, then by a link (no
# opening screen); after a clean-up of the memory the pages still held are counted and what holds them is written down.
APK="$1"; OUT="$2"; PKG=app.truefind.android; mkdir -p "$OUT"; L="$OUT/leak-log.txt"
ADB="$(command -v adb)"; adb() { timeout 200 "$ADB" "$@"; }
adb root > /dev/null 2>&1; sleep 3; adb wait-for-device
timeout 240 "$ADB" install -r "$APK" > /dev/null || exit 1
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS > /dev/null 2>&1
adb shell settings put system screen_off_timeout 1800000; adb shell settings put global hide_error_dialogs 1
adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard > /dev/null 2>&1; adb shell wm size 432x960; adb shell wm density 168
curl -sL -o /tmp/shark.zip https://github.com/square/leakcanary/releases/download/v2.14/shark-cli-2.14.zip; mkdir -p /tmp/shark; unzip -q -o /tmp/shark.zip -d /tmp/shark; S=$(find /tmp/shark -name shark-cli -path '*bin*' | head -1); chmod +x "$S"
round() { # name, start command
  adb shell am force-stop $PKG; sleep 2
  for n in 1 2 3 4 5 6 7 8; do adb shell "$2" > /dev/null; sleep 6; adb shell input keyevent KEYCODE_BACK; sleep 0.5; adb shell input keyevent KEYCODE_BACK; sleep 1.5; done
  adb shell "$2" > /dev/null; sleep 9
  local p; p=$(adb shell pidof $PKG | tr -d '\r')
  echo "== $1" >> "$L"; adb shell dumpsys meminfo $PKG | grep -E "TOTAL PSS|TOTAL:|Activities" >> "$L"
  for k in 1 2 3; do adb shell kill -10 $p; sleep 3; done
  echo "after a clean-up:" >> "$L"; adb shell dumpsys meminfo $PKG | grep -E "TOTAL PSS|TOTAL:|Activities" >> "$L"
  adb shell am dumpheap $PKG /data/local/tmp/h.hprof > /dev/null; sleep 25; adb pull /data/local/tmp/h.hprof /tmp/h.hprof > /dev/null
  timeout 500 "$S" --hprof /tmp/h.hprof analyze > "$OUT/shark-$1.txt" 2>&1
}
round icon "am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $PKG/.MainActivity"
[ -n "$BOTH" ] && round link "am start -a android.intent.action.VIEW -d https://truefindapp.com/ -n $PKG/.MainActivity"
exit 0
