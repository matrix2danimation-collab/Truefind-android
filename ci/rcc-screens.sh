#!/usr/bin/env bash
# Runs inside the Android emulator job (test mode, made-up data, nobody is called or charged): Reconnect paid with True
# Find coins (owner, 7 Dec 2026) — the Wallet's Reconnect side priced in coins (one tap; "Add coins" when the bought coins
# are not enough), the plan card from a locked chat and from Reconnect, the Coins side's free-coins line, Home's #New Chat
# ("36/day") and its chat with the Hi, the 3-free-chats-a-day card, and the Reconnect card during a call.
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
  timeout 15 adb shell pm grant $PKG android.permission.RECORD_AUDIO 2>/dev/null || true
  timeout 15 adb shell pm grant $PKG android.permission.CAMERA 2>/dev/null || true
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
  { echo "== $name"; timeout 20 adb logcat -d -s TFDBG:I TFWALLET:I | tail -12; } >> "$OUT/debug.txt"
}
# ── the Wallet ──
shot w01-wallet-coins-free-line 12 --es tf_wallet tf-free
shot w02-wallet-reconnect-plans 14 --es tf_wallet secret
shot w03-wallet-reconnect-week 15 --es tf_wallet secret --es tf_open plan
shot w04-wallet-reconnect-month 15 --es tf_wallet secret --es tf_open pickelite
shot w05-wallet-reconnect-not-enough 15 --es tf_wallet secret-low --es tf_open plan
shot w06-wallet-reconnect-bought 18 --es tf_wallet secret --es tf_open planpay
shot w07-wallet-reconnect-first-time 15 --es tf_wallet secret --es tf_open pickfirst
# ── the plan card ──
R="--es tf_preview recent"
C="--es tf_preview chatroom"
shot r01-plans-card 12 $R --es tf_open plans
shot r02-chat-locked-plan-card 14 $C --es tf_chat m5 --es tf_open unlock
shot r03-plan-card-not-enough 14 $C --es tf_chat m5 --es tf_open unlock --ei tf_coins 20 --ei tf_free 40
shot r04-chat-locked 12 $C --es tf_chat m5
shot r05-call-reconnect-card 16 --es tf_call voice-liked --es tf_open premium
# today's 3 free chats used up: the locked chat says why
shot r06-chat-free-limit 12 $C --es tf_chat m5 --ez tf_freelimit true
# ── Home ──
H="--es tf_preview home"
shot h01-home-new-row 12 $H --es tf_open newrow
# Chat on #New: the chat opens with the Hi already sent (here: she was offline, so it went to a girl who is online)
shot h03-chat-hi-sent 14 $C --es tf_chat m6 --ez tf_homechat true --es tf_open homehi
shot h04-home-chat-no-free-left 16 $H --es tf_open newchat --ez tf_freelimit true
# ── a girl's Go Online: the Reconnect Bonus start medal and her History (no green bolt — owner, 7 Dec 2026) ──
shot g01-go-online-bonus 14 --es tf_preview goonline --es tf_open off
shot g02-go-online-history 14 --es tf_preview goonline --es tf_open history
adb logcat -d > "$OUT/logcat-last.txt"
ls -la "$OUT"
