#!/usr/bin/env bash
# Launch check (15 Dec 2026): the Play Store build has R8 (shrinking) on, and a missing keep rule only shows up when
# the app runs. This starts that shrunk build on the emulator the way a person would (tap the icon, leave, come back,
# start it again from cold) and keeps a picture of each step and the crash log.
# The APK is signed with the CI computer's debug key, only for this check: it is never shipped.
# usage: bash ci/store-smoke.sh TrueFind-store-emu.apk shots
APK="$1"; OUT="${2:-shots}"; PKG=app.truefind.android
mkdir -p "$OUT"
start() { adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; }
alive() { adb shell pidof "$PKG" 2>/dev/null | tr -d '\r' | grep -q '[0-9]' && echo yes || echo no; }

adb uninstall "$PKG" >/dev/null 2>&1
if ! adb install -r "$APK" > "$OUT/store-install.txt" 2>&1; then
  echo "STORE APP: install failed" | tee "$OUT/store-smoke.txt"; cat "$OUT/store-install.txt"; exit 0
fi
adb logcat -c

start; sleep 15
adb exec-out screencap -p > "$OUT/store-1-first-start.png"
a1=$(alive)

adb shell input keyevent KEYCODE_HOME; sleep 2
start; sleep 6
adb exec-out screencap -p > "$OUT/store-2-back-again.png"
a2=$(alive)

adb shell am force-stop "$PKG"; sleep 1
start; sleep 12
adb exec-out screencap -p > "$OUT/store-3-cold-start.png"
a3=$(alive)

adb logcat -d -b crash > "$OUT/store-crash-log.txt" 2>&1
adb logcat -d 2>/dev/null | grep -E "AndroidRuntime|FATAL|ClassNotFound|NoSuchMethod|NoSuchField|NoClassDefFound|ExceptionInInitializer|ANR in $PKG" \
  | tail -80 > "$OUT/store-errors.txt"
n=$(grep -c "FATAL EXCEPTION" "$OUT/store-crash-log.txt" 2>/dev/null); n=${n:-0}
echo "STORE APP: running after first start=$a1, after coming back=$a2, after cold start=$a3, crashes=$n" | tee "$OUT/store-smoke.txt"
exit 0
