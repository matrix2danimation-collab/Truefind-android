#!/usr/bin/env bash
# Emulator job (test mode, made-up data): the Wallet's Reconnect side with the green bolts on their way from the
# bought plan to "Reconnects left" (owner, 1 Dec) — stopped along their path for the picture.
APK="$1"; OUT="${2:?}"
PKG=app.truefind.android
mkdir -p "$OUT"
adb install -r "$APK" || exit 1
adb shell settings put system screen_off_timeout 600000
adb shell settings put global hide_error_dialogs 1 || true
shot() {
  local name="$1" wait="$2"; shift 2
  timeout 30 adb shell am force-stop $PKG
  timeout 30 adb shell pm clear $PKG > /dev/null
  sleep 1
  timeout 15 adb logcat -c
  timeout 60 adb shell am start -W -n $PKG/.MainActivity "$@" >> "$OUT/start.txt" 2>&1
  sleep "$wait"
  timeout 60 adb exec-out screencap -p > "$OUT/$name.png"
  timeout 20 adb logcat -d -s AndroidRuntime:E | grep -A40 "Process: $PKG" > "$OUT/$name.crash.txt"
  [ -s "$OUT/$name.crash.txt" ] || rm -f "$OUT/$name.crash.txt"
}
shot e01-bolts-fly 18 --es tf_wallet secret --es tf_open boltfly
shot e02-wallet-reconnect 14 --es tf_wallet secret
ls -la "$OUT"
