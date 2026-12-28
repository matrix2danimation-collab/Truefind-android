#!/usr/bin/env bash
# Runs inside the Android emulator job (set uiyes): the owner's five approved UI changes of 28 Dec 2026 — Reconnect's short
# request rows, the Wallet (small packs first), Become a Host's ticks, the video call's Reconnect button, the OTP page — on
# a usual phone and on small ones (360 and 320 dp wide). Made-up people and numbers, nobody is called or signed in.
APK="$1"; OUT="${2:?}"
PKG=app.truefind.android
mkdir -p "$OUT"
adb install -r "$APK" || exit 1
adb shell settings put system screen_off_timeout 600000
adb shell settings put global hide_error_dialogs 1 || true
for k in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $k 0; done
grants() { for p in RECORD_AUDIO CAMERA POST_NOTIFICATIONS; do adb shell pm grant $PKG android.permission.$p 2>/dev/null || true; done; }
shot() {
  local name="${1:?}"; local wait="$2"; shift 2
  timeout 30 adb shell am force-stop $PKG
  timeout 30 adb shell pm clear $PKG > /dev/null; sleep 1; grants; sleep 1   # (the phone takes the permissions back a moment after "pm clear")
  adb logcat -c
  timeout 90 adb shell am start -W -n $PKG/.MainActivity "$@" > /dev/null
  sleep "$wait"
  adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null 2>&1 || true
  sleep 1
  timeout 60 adb exec-out screencap -p > "$OUT/$name.png"
  adb logcat -d -s AndroidRuntime:E | grep -A40 "Process: $PKG" > "$OUT/$name.crash.txt"
  [ -s "$OUT/$name.crash.txt" ] || rm -f "$OUT/$name.crash.txt"
  { echo "== $name"; adb logcat -d -s TFDBG:I | tail -4; } >> "$OUT/debug.txt"
}
# (after "pm clear" the first start is a cold one: the opening logo can still be up after 12 s on this slow phone)
some() {
  local s="$1"
  shot r01-asks$s 20 --es tf_preview recent
  shot w01-wallet$s 18 --es tf_wallet tf
}
some ""
shot w02-offer 18 --es tf_wallet tf-new
shot w03-picked 18 --es tf_wallet tf --es tf_open pick
shot w04-bottom 19 --es tf_wallet tf --es tf_open bottom
shot h01-host 20 --es tf_preview profile --es tf_open settings=apply
shot v01-video 21 --es tf_call video-talkp
shot v04-voice 21 --es tf_call voice-talkp
shot o01-phone 16 --es tf_login welcome-phone
shot o03-verify 16 --es tf_login welcome-verify
adb shell wm density 480 < /dev/null; sleep 4
some -360
adb shell wm density 540 < /dev/null; sleep 4
some -320
adb shell wm density reset < /dev/null
adb logcat -d > "$OUT/logcat-last.txt"
ls -la "$OUT"
