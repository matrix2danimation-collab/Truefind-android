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
  timeout 30 adb shell pm clear $PKG > /dev/null; grants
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
some() {
  local s="$1"
  shot r01-asks$s 12 --es tf_preview recent
  shot w01-wallet$s 9 --es tf_wallet tf
  shot w02-offer$s 9 --es tf_wallet tf-new
  shot w03-picked$s 10 --es tf_wallet tf --es tf_open pick
  shot v01-video$s 13 --es tf_call video-talkp
  shot o01-phone$s 7 --es tf_login welcome-phone
}
some ""
shot r02-asks-girl 12 --es tf_preview recent --ez tf_girl true
shot r03-rejected 10 --es tf_preview recent --es tf_open reject
shot r04-busy 5 --es tf_preview recent --es tf_open reconnect
shot w04-bottom 11 --es tf_wallet tf --es tf_open bottom
shot w05-offer-picked 10 --es tf_wallet tf-new --es tf_open pick
shot h01-host 11 --es tf_preview profile --es tf_open settings=apply
shot v02-video-both 14 --es tf_call video-theyliked-talkp --es tf_open liketoast
shot v03-video-liked 14 --es tf_call video-liked --es tf_open toast
shot v04-voice 13 --es tf_call voice-talkp
shot v05-ringing 12 --es tf_call ringing
shot o02-phone-filled 7 --es tf_login welcome-phone-filled
shot o03-verify 7 --es tf_login welcome-verify
shot o04-verify-typing 7 --es tf_login welcome-verify-typing
shot o05-verify-error 7 --es tf_login welcome-verify-error
adb shell wm density 480 < /dev/null; sleep 4
some -360
adb shell wm density 540 < /dev/null; sleep 4
shot r01-asks-320 12 --es tf_preview recent
shot w01-wallet-320 9 --es tf_wallet tf
shot v01-video-320 13 --es tf_call video-talkp
adb shell wm density reset < /dev/null
adb logcat -d > "$OUT/logcat-last.txt"
ls -la "$OUT"
