#!/usr/bin/env bash
# Real Android Overview, input and rendering for Home and Reconnect, with the existing fake-server fixtures.
set -euo pipefail
APK="$1"; OUT="$2"; PKG="app.truefind.android"; ADB="$(command -v adb)"
mkdir -p "$OUT"
adb() { timeout 35 "$ADB" "$@"; }
say() { printf '%s\n' "$*" | tee -a "$OUT/overview-resume.txt"; }
fail() { say "FAIL: $*"; exit 1; }
finish() {
  local rc=$?
  if [ "$rc" != 0 ]; then
    adb logcat -d -s TFDBG:I TFFX:W AndroidRuntime:E | grep -E 'fx step|frames stopped|FATAL EXCEPTION' | tail -60 > "$OUT/overview-failure.txt" || true
  fi
  adb shell svc wifi enable >/dev/null 2>&1 || true
  adb shell svc data enable >/dev/null 2>&1 || true
}
trap finish EXIT

timeout 240 "$ADB" install -r "$APK" >/dev/null
adb shell settings put global hide_error_dialogs 1
adb shell settings put system screen_off_timeout 1200000
adb shell am force-stop "$PKG"
adb shell pm clear "$PKG" >/dev/null
adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS >/dev/null 2>&1 || true
adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
adb logcat -c

# Host parser reads the ephemeral hierarchy but publishes no UI text, account data or system dumps.
dimension=$(adb shell wm size | tail -1 | sed -E 's/.* ([0-9]+)x([0-9]+).*/\1 \2/')
read -r W H <<< "$dimension"
[[ $W =~ ^[0-9]+$ && $H =~ ^[0-9]+$ ]] || fail "display dimensions unavailable"
DUMP=/data/local/tmp/tf-overview-ui.xml
ui() {
  local code="$1" tag="$2"
  adb shell rm -f "$DUMP" || return 1
  adb shell uiautomator dump "$DUMP" >/dev/null || return 1
  adb exec-out cat "$DUMP" | python3 ci/overview-ui.py "$code" "$tag"
}
expect() {
  local a
  for a in 1 2 3 4; do
    if ui "$1" "$2"; then return 0; fi
    sleep 1
  done
  fail "could not verify $1 on $2"
}
front() {
  adb shell dumpsys activity activities | grep -E 'mResumedActivity|topResumedActivity' | grep -F "$PKG/" >/dev/null
}
wait_front() {
  local i
  for i in $(seq 1 15); do front && return 0; sleep 1; done
  fail "True Find task did not come to the foreground"
}
pid() { adb shell pidof "$PKG" | tr -d '\r'; }
log_count() {
  local text="$1"
  adb logcat -d -s TFDBG:I | awk -v t="$text" 'index($0,t) {n++} END {print n+0}'
}
wait_frame() {
  local needle="$1" previous="$2" i
  for i in $(seq 1 15); do
    if (( $(log_count "$needle") > previous )); then return 0; fi
    sleep 1
  done
  fail "no new drawing callback at the returned screen"
}
overview_return() {
  # Use the system Overview, never monkey, a package launch or a navigation API. This fresh emulator has one task.
  adb shell input keyevent KEYCODE_APP_SWITCH
  sleep 2
  # A tap in the middle opens the centered card on the Pixel launcher.
  adb shell input tap "$((W/2))" "$((H/2))"
  wait_front
}
background() {
  adb shell input keyevent KEYCODE_HOME
  sleep 3
  if front; then fail "True Find never left the foreground"; fi
}
tap_label() {
  local xy
  xy=$(expect position "$1")
  # shellcheck disable=SC2086
  adb shell input tap $xy
}
home_swipe() {
  expect contains "My profile"
  adb shell input swipe "$((W/2))" "$((H*77/100))" "$((W/2))" "$((H*24/100))" 450
  expect absent "My profile"
  front || fail "Home swipe left the app rather than scrolling"
  adb shell input swipe "$((W/2))" "$((H*28/100))" "$((W/2))" "$((H*80/100))" 450
  expect contains "My profile"
}
tap_nav() {
  local b x y left top right bottom
  b=$(expect bounds "True Find")
  read -r left top right bottom <<< "$b"
  # NavBar draws the five tabs on one canvas; Home is first, Reconnect is last.
  if [ "$1" = "Home" ]; then x=$((left + (right-left)/10)); else x=$((right - (right-left)/10)); fi
  # The accessible canvas can include the area above the actual bar.
  y=$((bottom-(bottom-top)/6))
  adb shell input tap "$x" "$y"
}

adb shell am start -W -n "$PKG/.MainActivity" --es tf_preview fx --ez tf_fx_away true --es tf_fx_room / --ez tf_fx_overview_probe true >/dev/null
wait_front
expect contains "My profile"
home_swipe
tap_nav Recent
expect selected All
tap_label Unread
expect selected Unread
original=$(pid)
[ -n "$original" ] || fail "could not read initial process ID"
recent_frames=$(log_count "fx step back frame at /chats after")
say "Recent: selected Unread, backgrounding for 15 minutes"
background
sleep 900
overview_return
wait_frame "fx step back frame at /chats after" "$recent_frames"
[ "$(pid)" = "$original" ] || fail "Recent process unexpectedly restarted"
expect selected Unread
tap_label All
expect selected All
say "PASS: same Recent process, new frame, restored filter, and a real filter tap"

tap_nav Home
expect contains "My profile"
home_frames=$(log_count "fx step back frame at / after")
background
adb shell svc wifi disable
adb shell svc data disable
adb shell input keyevent KEYCODE_SLEEP
sleep 4
adb shell input keyevent KEYCODE_WAKEUP
adb shell wm dismiss-keyguard >/dev/null 2>&1 || true
overview_return
wait_frame "fx step back frame at / after" "$home_frames"
[ "$(pid)" = "$original" ] || fail "Home process unexpectedly restarted"
home_swipe
adb shell svc wifi enable
adb shell svc data enable
# A second independent app switch ensures resume isn't a one-time recovery.
home_frames=$(log_count "fx step back frame at / after")
background
overview_return
wait_frame "fx step back frame at / after" "$home_frames"
[ "$(pid)" = "$original" ] || fail "Home process unexpectedly restarted on second resume"
home_swipe
say "PASS: real Home scrolling after lock/unlock, radio toggles and repeated Overview returns (synthetic data)"

# Explicitly kill the background process while leaving its task in Overview. This checks UI recovery on a
# recreated process, not production auth/data retention (the same synthetic fixture starts again).
background
adb shell am kill "$PKG"
for i in $(seq 1 10); do
  [ -z "$(pid || true)" ] && break
  sleep 1
done
[ -z "$(pid || true)" ] || fail "Android did not kill the background test process"
overview_return
restored=$(pid)
[ -n "$restored" ] && [ "$restored" != "$original" ] || fail "new process did not appear"
expect contains "My profile"
home_swipe
tap_nav Recent
expect selected All
tap_label Unread
expect selected Unread
say "PASS: recreated process relaunches synthetic Home and responds to real navigation and Recent filter taps"
