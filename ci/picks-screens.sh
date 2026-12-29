#!/usr/bin/env bash
# The owner's picks of 29 Dec 2026: wallet sign F, the wallet's foot B, Home's golden Share box, the Open Chat row under the
# live cards, the Live tab with a face, Open Chat's floating texts, My avatar (C), the outlines, black Get started.
# picks: pictures · picksfilm: films (animations on) · pickst: real taps with checks · picks30: pictures on Android 11.
APK="$1"; OUT="${2:?}"; SET="${3:-picks}"; PKG=app.truefind.android; mkdir -p "$OUT"
adb install -r "$APK" || exit 1
adb shell settings put system screen_off_timeout 1800000; adb shell settings put global hide_error_dialogs 1
anims() { for k in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $k "$1"; done; }
A=0; case "$SET" in picksfilm|talkfilm) A=1 ;; esac; anims $A
start() { adb shell am force-stop $PKG; adb shell pm clear $PKG > /dev/null; sleep 1; adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS 2>/dev/null; adb logcat -c; timeout 90 adb shell am start -W -n $PKG/.MainActivity "$@" > /dev/null; }
snap() { adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null 2>&1; sleep 1; timeout 60 adb exec-out screencap -p > "$OUT/$1.png"; adb logcat -d -s AndroidRuntime:E | grep -A40 "Process: $PKG" > "$OUT/$1.crash.txt"; [ -s "$OUT/$1.crash.txt" ] || rm -f "$OUT/$1.crash.txt"; }
shot() { local n="$1" w="$2"; shift 2; start "$@"; sleep "$w"; snap "$n"; }
film() { local n="$1" w="$2" s="$3"; shift 3; start "$@"; sleep "$w"; adb shell screenrecord --size 540x1200 --time-limit "$s" --bit-rate 6000000 /sdcard/f.mp4; adb pull /sdcard/f.mp4 "$OUT/$n.mp4" > /dev/null 2>&1; snap "$n"; }
H="--es tf_preview home --ez tf_live_home true --ez tf_live_crowd true --ez tf_showcase true"; P="--es tf_preview profile"; O="--es tf_preview oc"
adb shell am start -W -n $PKG/.MainActivity --es tf_preview home > /dev/null 2>&1; sleep 18
case "$SET" in
talkfilm)
  adb shell am force-stop $PKG; adb shell pm clear $PKG > /dev/null; sleep 1; adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS 2>/dev/null
  adb shell screenrecord --size 540x1200 --time-limit 34 --bit-rate 6000000 /sdcard/f.mp4 & p=$!; sleep 1; adb shell am start -n $PKG/.MainActivity $O --es tf_scene empty --es tf_open talk > /dev/null; wait $p; adb pull /sdcard/f.mp4 "$OUT/f1-talk.mp4" > /dev/null 2>&1; snap f1-talk
  adb shell am force-stop $PKG; sleep 1; adb shell pm grant $PKG android.permission.RECORD_AUDIO 2>/dev/null
  adb shell screenrecord --size 540x1200 --time-limit 20 --bit-rate 6000000 /sdcard/g.mp4 & p=$!; sleep 1; adb shell am start -n $PKG/.MainActivity --es tf_call voice-talkpm > /dev/null; wait $p; adb pull /sdcard/g.mp4 "$OUT/f2-call.mp4" > /dev/null 2>&1; snap f2-call
  adb shell dumpsys gfxinfo $PKG reset > /dev/null; sleep 6; adb shell dumpsys gfxinfo $PKG | grep -E "Total frames|percentile" > "$OUT/frames.txt" ;;
talk|talk30)
  shot k01-empty 12 $O --es tf_scene empty
  shot k02-talk 28 $O --es tf_scene empty --es tf_open talk
  shot k03-chat 12 $O
  shot c01-voice-her 12 --es tf_call voice-talkp
  shot c02-voice-me 12 --es tf_call voice-talkm-rich-long
  shot c03-voice-quiet 12 --es tf_call voice
  shot c04-voice-muted 12 --es tf_call voice-muted
  shot c05-voice-low 12 --es tf_call voice-low
  shot c06-voice-girl 12 --es tf_call voice-talkpm --ez tf_girl true
  shot c07-ended 12 --es tf_call voice-ended
  shot c08-video 12 --es tf_call video
  shot c09-video-off 12 --es tf_call video-peeroff
  shot c10-switch 14 --es tf_call voice --es tf_open switch
  adb shell wm density 540; sleep 3
  shot s1-talk-small 28 $O --es tf_scene empty --es tf_open talk; shot s2-voice-small 12 --es tf_call voice-talkp; shot s3-voice-low-small 12 --es tf_call voice-low
  adb shell wm density reset; adb shell wm size 720x1280; adb shell wm density 320; sleep 3
  shot s4-voice-short 12 --es tf_call voice-talkp
  adb shell wm size reset; adb shell wm density reset ;;
picksfilm)
  film f1-home 14 12 $H
  # Open Chat from its very start
  adb shell am force-stop $PKG; adb shell pm clear $PKG > /dev/null; sleep 1
  adb shell screenrecord --size 540x1200 --time-limit 22 --bit-rate 6000000 /sdcard/f.mp4 & p=$!; sleep 1; adb shell am start -n $PKG/.MainActivity $O > /dev/null; wait $p; adb pull /sdcard/f.mp4 "$OUT/f2-openchat.mp4" > /dev/null 2>&1; snap f2-openchat
  film f3-openchat-send 9 9 $O --es tf_open sent
  film f4-avatar 12 6 $P --es tf_open avatar-beard
  for n in home oc; do start --es tf_preview $n; sleep 14; adb shell dumpsys gfxinfo $PKG reset > /dev/null; sleep 8; echo "== $n"; adb shell dumpsys gfxinfo $PKG | grep -E "Total frames|Janky frames:|percentile"; adb shell pidof $PKG > /dev/null && echo alive; done > "$OUT/frames.txt" 2>&1 ;;
pickst)
  dump() { for i in 1 2 3 4; do adb shell uiautomator dump /sdcard/u.xml > /dev/null 2>&1; adb exec-out cat /sdcard/u.xml > "$OUT/u.xml"; grep -q "<hierarchy" "$OUT/u.xml" && return; sleep 2; done; }
  tap() { dump; python3 - "$OUT/u.xml" "$1" "${2:-0}" > /tmp/at <<'PY'
import re,sys,xml.etree.ElementTree as E
hit=[n for n in E.parse(sys.argv[1]).iter('node') if sys.argv[2] in (n.get('content-desc'),(n.get('text') or '').lstrip('\ufffc '))]
if hit:
    a,b,c,d=map(int,re.findall(r'\d+',hit[int(sys.argv[3])].get('bounds'))); print((a+c)//2,(b+d)//2)
PY
    [ -s /tmp/at ] && adb shell input tap $(cat /tmp/at); }
  has() { dump; grep -q "$1" "$OUT/u.xml"; }
  chk() { if "${@:2}"; then echo "PASS $1"; else echo "FAIL $1"; cp "$OUT/u.xml" "$OUT/fail-$(echo $1 | tr ' ' '-').xml"; snap "fail-$(echo $1 | tr ' ' '-')"; fi | tee -a "$OUT/result.txt"; }
  start $P; sleep 16; tap Avatar; sleep 4; chk "avatar page opens" has "My avatar"; tap Curly; sleep 2; tap Glasses; sleep 2; tap Round; sleep 2; tap Colours; sleep 2; tap "Colour 3"; sleep 2; snap t1-made
  tap Save; sleep 4; dump; chk "avatar page gone" sh -c "! grep -q 'My avatar' '$OUT/u.xml'"; snap t2-profile-after
  tap Avatar; sleep 4; snap t3-again; tap Close; sleep 2; dump; chk "close works" sh -c "! grep -q 'My avatar' '$OUT/u.xml'"
  # the app's own pages behind the taps (made-up answers, no sign-in)
  start --es tf_preview fx --ei tf_fx_from 99 --ei tf_fx_to 99; sleep 26; snap t4-0-home; tap "Open Chat"; sleep 6; chk "home face opens Open Chat" has "Say something to everyone"; snap t4-openchat
  adb shell input keyevent BACK; sleep 3; adb shell input tap 540 2272; sleep 5; snap t4-live
  adb shell input keyevent BACK; sleep 3; adb shell input tap 972 244; sleep 6; snap t4-wallet
  for i in 1 2 3 4 5; do adb shell input swipe 540 1900 540 500 250; sleep 1; done; snap t4-wallet-foot; tap "Help & support"; sleep 6; dump; chk "help is there" sh -c "! grep -q 'Bring a friend' '$OUT/u.xml'"; snap t4-help
  start $O; sleep 12; adb shell input tap 540 1290; sleep 3; snap t5-tools
  start --es tf_wallet tf --es tf_open bottom; sleep 18; chk "wallet foot" has "Bring a friend"; tap "Help & support"; sleep 6; dump; snap t6-help
  adb logcat -d -b crash > "$OUT/crash-log.txt" ;;
*)
  shot p01-home 14 $H
  shot p02-home-end 16 $H --es tf_open bottom
  shot p03-explore 14 --es tf_preview explore
  shot p04-openchat 12 $O
  shot p05-openchat-girl 12 $O --ez tf_girl true
  shot p06-openchat-reply 10 $O --es tf_open reply
  shot p07-openchat-tools 10 $O --es tf_open tools
  shot p08-openchat-sent 12 $O --es tf_open sent
  shot p09-openchat-long 10 $O --es tf_open long
  shot p10-wallet 16 --es tf_wallet tf
  shot p11-wallet-foot 18 --es tf_wallet tf --es tf_open bottom
  shot p12-avatar 14 $P --es tf_open avatar
  shot p13-avatar-beard 14 $P --es tf_open avatar-beard
  shot p14-avatar-colour 14 $P --es tf_open avatar-colour
  shot p15-avatar-clothes 14 $P --es tf_open avatar-top
  shot p16-avatar-girl 14 $P --ez tf_girl true --es tf_open avatar-beard
  shot p17-call-voice 14 --es tf_call voice-talkp
  shot p18-reconnect 14 --es tf_preview recent
  shot p19-welcome 14 --es tf_login welcome-intro
  shot p20-live 14 --es tf_preview live
  shot p21-loading-oc 5 $O --es tf_scene slow
  adb shell wm density 540; sleep 3
  shot q01-home-small 14 $H; shot q02-oc-small 12 $O; shot q03-wallet-foot-small 18 --es tf_wallet tf --es tf_open bottom; shot q04-avatar-small 14 $P --es tf_open avatar-beard; shot q05-home-end-small 16 $H --es tf_open bottom; shot q06-call-small 14 --es tf_call voice-talkp
  adb shell wm density reset ;;
esac
adb logcat -d -b crash > "$OUT/crash-log.txt"; exit 0
