#!/usr/bin/env bash
# Emulator job (test mode, made-up data): the Wallet's Reconnect side without the lower parts, and Transactions
# with the Reconnect plans among the coins (owner, 1 Dec).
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
  timeout 15 adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null 2>&1 || true
  sleep 1
  timeout 15 adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null 2>&1 || true
  sleep 1
  timeout 60 adb exec-out screencap -p > "$OUT/$name.png"
  timeout 20 adb logcat -d -s AndroidRuntime:E | grep -A40 "Process: $PKG" > "$OUT/$name.crash.txt"
  [ -s "$OUT/$name.crash.txt" ] || rm -f "$OUT/$name.crash.txt"
}
shot f00-wallet-reconnect-top 16 --es tf_wallet secret
shot f00b-wallet-reconnect-weekly-tapped 16 --es tf_wallet secret --es tf_open plan
shot f01-wallet-reconnect-bottom 16 --es tf_wallet secret --es tf_open bottom
shot f02-history-with-plans 18 --es tf_wallet secret-plan --es tf_open alltx
shot f03-history-coins-side 18 --es tf_wallet tf --es tf_open alltx
shot f04-chat-plan-card 16 --es tf_preview recent --es tf_open plans
ls -la "$OUT"
