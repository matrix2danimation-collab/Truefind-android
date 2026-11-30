#!/usr/bin/env bash
# Runs inside the Android emulator job (test mode, made-up data, nobody is called or charged): the owner's
# 30 Nov list — the Reconnect tab's "⚡ 2 left" chip and title mark, the chat's call bubbles (green / red / amber),
# a message on its way and one not sent, the notch's square call buttons, and the Wallet's Coins | Reconnect.
# Output: $2/*.png (+ crash logs if any)
APK="$1"; OUT="${2:?}"
PKG=app.truefind.android
mkdir -p "$OUT"
adb install -r "$APK" || exit 1
adb shell settings put system screen_off_timeout 600000
adb shell settings put global hide_error_dialogs 1 || true
# shot <name> <seconds to wait> <the app's test switches…>
shot() {
  local name="$1" wait="$2"; shift 2
  timeout 30 adb shell am force-stop $PKG
  timeout 30 adb shell pm clear $PKG > /dev/null
  sleep 1
  timeout 15 adb logcat -c
  echo "== $name $(date +%T)" >> "$OUT/start.txt"
  timeout 60 adb shell am start -W -n $PKG/.MainActivity "$@" >> "$OUT/start.txt" 2>&1
  sleep "$wait"
  timeout 15 adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null 2>&1 || true
  sleep 1
  timeout 60 adb exec-out screencap -p > "$OUT/$name.png"
  timeout 20 adb logcat -d -s AndroidRuntime:E | grep -A40 "Process: $PKG" > "$OUT/$name.crash.txt"
  [ -s "$OUT/$name.crash.txt" ] || rm -f "$OUT/$name.crash.txt"
}
R="--es tf_preview recent"
C="--es tf_preview chatroom"
shot d01-reconnect-chip 14 $R --ez tf_premium true
shot d02-reconnect-chip-no-plan 14 $R
shot d03-chat-calls 16 $C --ez tf_premium true
shot d04-chat-sending-failed 18 $C --ez tf_premium true --es tf_open outbox
shot d05-chat-sent 18 $C --ez tf_premium true --es tf_open say
shot d06-wallet-reconnect 14 --es tf_wallet secret
shot d06b-wallet-reconnect-starter-tapped 16 --es tf_wallet secret --es tf_open plan
shot d07-wallet-reconnect-elite 16 --es tf_wallet secret --es tf_open pickelite
shot d08-wallet-reconnect-plan 14 --es tf_wallet secret-plan
shot d09-wallet-reconnect-gives 16 --es tf_wallet secret --es tf_open gives
shot d10-wallet-reconnect-bottom 16 --es tf_wallet secret --es tf_open bottom
shot d11-wallet-coins 14 --es tf_wallet tf
adb logcat -d > "$OUT/logcat-last.txt"
ls -la "$OUT"
