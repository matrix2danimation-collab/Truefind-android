#!/usr/bin/env bash
# One member signs out and another signs in while the app stays open (23 Dec 2026): every page still held the first
# one's name, coins and chats. The app must close and open again by itself, signed in as the second one.
# No server is asked: the test phone's internet is off and both sign-ins are made up.
APK="$1"; OUT="$2"; PKG=app.truefind.android
mkdir -p "$OUT"
ADB="$(command -v adb)"; adb() { timeout 120 "$ADB" "$@"; }
timeout 240 "$ADB" install -r "$APK" > /dev/null || exit 1
adb shell settings put global hide_error_dialogs 1
adb shell settings put system screen_off_timeout 600000
adb shell pm clear $PKG > /dev/null
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS > /dev/null 2>&1
adb shell svc wifi disable; adb shell svc data disable; sleep 4
adb logcat -c
adb shell am start -W -n $PKG/.MainActivity --es tf_preview fx --ez tf_fx_switch true > "$OUT/start.txt" 2>&1
sleep 2
before=$(adb shell pidof $PKG | tr -d '\r')
adb exec-out screencap -p > "$OUT/switch-before.png"
# the sign-in page the first one's log-out ends on
for i in $(seq 1 40); do adb logcat -d -s TFDBG:I | grep -q "mode: sign-in page shown" && { sleep 1; adb exec-out screencap -p > "$OUT/switch-signin.png"; break; }; sleep 0.5; done
seen=""
for i in $(seq 1 60); do
  adb logcat -d -s TFDBG:I | grep -q "another account: the app opens afresh" && { seen=1; break; }
  sleep 1
done
sleep 14
after=$(adb shell pidof $PKG | tr -d '\r')
adb logcat -d -s TFDBG:I | grep -aE "switch|mode:" > "$OUT/switch-log.txt"
adb logcat -d -b crash > "$OUT/crash-log.txt"
adb shell dumpsys activity activities | grep -E "topResumedActivity|mResumedActivity" > "$OUT/top.txt"
adb exec-out screencap -p > "$OUT/switch-after.png"
adb shell run-as $PKG cat shared_prefs/tf_session.xml | tr -d '\r' | grep -o 'name="uid">[^<]*' >> "$OUT/switch-log.txt"
echo "process before=$before after=$after" >> "$OUT/switch-log.txt"
cat "$OUT/switch-log.txt"
[ -n "$seen" ] || echo "the app never noticed that another member signed in" >> "$OUT/problems.txt"
{ [ -n "$after" ] && [ "$before" != "$after" ]; } || echo "the app did not open again by itself (before=$before after=$after)" >> "$OUT/problems.txt"
grep -q "$PKG" "$OUT/top.txt" || echo "the app is not on the screen after opening again" >> "$OUT/problems.txt"
grep -q 'name="uid">member-b' "$OUT/switch-log.txt" || echo "the second member's sign-in is not on the phone" >> "$OUT/problems.txt"
[ "$(grep -c "mode: start: sign-in kept" "$OUT/switch-log.txt")" -le 1 ] || echo "the app started more than once" >> "$OUT/problems.txt"
adb shell svc wifi enable; adb shell svc data enable
[ ! -s "$OUT/problems.txt" ]
