#!/usr/bin/env bash
# The opening screen checked in many ways (owner, 25 Dec 2026: "अलग अलग तरीके से कहीं हैंग तो नहीं हो रहा"). The test phone draws
# without a graphics chip: how often a picture reaches its screen says nothing about a real phone. What counts is "painting"
# (the film's own work for one picture; 16 ms are there for it) and that it never waits for the main thread. Every opening leaves one "opening film:" line; check-log.txt has them under each way.
APK="$1"; OUT="$2"; PKG=app.truefind.android; mkdir -p "$OUT"; L="$OUT/check-log.txt"
ADB="$(command -v adb)"; adb() { timeout 120 "$ADB" "$@"; }
timeout 240 "$ADB" install -r "$APK" > /dev/null || exit 1
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS > /dev/null 2>&1
adb shell settings put system screen_off_timeout 1800000; adb shell settings put global hide_error_dialogs 1
adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard > /dev/null 2>&1
for s in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $s 1; done
START="am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $PKG/.MainActivity"
FULL="$START --ez opening_show true --es tf_preview home --ez tf_live_home true --ez tf_live_crowd true --ez tf_showcase true"
stop() { adb shell am force-stop $PKG; sleep 1.5; }
back() { adb shell input keyevent KEYCODE_BACK; sleep 0.5; adb shell input keyevent KEYCODE_BACK; sleep 1.5; }
begin() { echo "== $1" >> "$L"; adb logcat -c; }
end() { adb logcat -d -s TFDBG:I | grep "opening film" | sed 's/.*opening film/opening film/' >> "$L"; adb logcat -d | grep -E "ANR in $PKG" >> "$L"; }
shot() { adb exec-out screencap -p > "$OUT/$1.png"; }
adb shell $START > /dev/null; sleep 20; stop
begin "1 app fully closed"; for n in 1 2 3 4 5 6; do adb shell $START > /dev/null; sleep 9; stop; done; end
begin "2 closed with Back, opened again"; adb shell $START > /dev/null; sleep 9; for n in 1 2 3 4 5 6; do back; adb shell $START > /dev/null; sleep 7; done; end; stop
begin "3 full Home (24 rooms of each kind)"; for n in 1 2 3 4 5 6; do adb shell "$FULL" > /dev/null; sleep 12; [ $n = 6 ] && shot full-home; stop; done; end
begin "4 slow phone: other work takes the processor, full Home"
adb shell 'for i in 1 2 3; do (timeout 75 sh -c "while :; do :; done" &) ; done' > /dev/null 2>&1
for n in 1 2 3 4; do adb shell "$FULL" > /dev/null; sleep 14; stop; done; end; sleep 15
begin "5 main thread held up on purpose"; for n in 1 2 3 4 5; do adb shell "$START --ez opening_jam true" > /dev/null; sleep 11; stop; done; end
begin "6 touched while it moves"; for n in 1 2 3 4 5; do adb shell "$START" > /dev/null; for k in 1 2 3 4 5 6; do adb shell input tap 540 400; done; sleep 7; [ $n = 5 ] && shot touched; stop; done; end
begin "7 Home button in the middle, then back into the app"
for n in 1 2 3 4 5; do adb shell $START > /dev/null; sleep 0.$((n * 2 - 1)); adb shell input keyevent KEYCODE_HOME; sleep 2; adb shell $START > /dev/null; sleep 4; shot home-button-$n; stop; done; end
begin "8 opened and closed fast, 15 times"; for n in $(seq 1 15); do adb shell $START > /dev/null; sleep 1.2; adb shell input keyevent KEYCODE_BACK; adb shell input keyevent KEYCODE_BACK; sleep 0.4; done
adb shell $START > /dev/null; sleep 12; end; shot after-fast
P=$(adb shell pidof $PKG | tr -d '\r'); echo "opening threads left: $(adb shell ps -T -p $P | grep -c tf-opening)" >> "$L"; adb shell dumpsys meminfo $PKG | grep -E "TOTAL PSS|Activities" >> "$L"
stop
adb shell screenrecord --time-limit 9 --bit-rate 6000000 /sdcard/f.mp4 & p=$!; sleep 1.5; adb shell "$FULL" > /dev/null; wait $p; sleep 1; adb pull /sdcard/f.mp4 "$OUT/full-home.mp4" > /dev/null 2>&1
adb logcat -d -b crash > "$OUT/crash-log.txt" 2>&1
exit 0
