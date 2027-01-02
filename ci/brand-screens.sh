#!/usr/bin/env bash
# The whole app, page by page and pop-up by pop-up, for one look everywhere (owner, 30 Dec 2026). brand1 … brand7: a part each
# (Live's rooms: the set "liveroom"). Pictures, and look.txt (sizes, letters, colours, buttons: LookScan). Output: $2
APK="$1"; OUT="${2:?}"; SET="${3:-brand1}"; PKG=app.truefind.android
adb install -r "$APK" || exit 1
adb shell settings put system screen_off_timeout 1800000; adb shell settings put global hide_error_dialogs 1
for k in animator_duration_scale transition_animation_scale window_animation_scale; do adb shell settings put global $k 0; done
H="--es tf_preview home"; R="--es tf_preview chatroom"; P="--es tf_preview profile"; G="--es tf_preview goonline"
C="--es tf_call"; W="--es tf_wallet"; M="--es tf_misc"; L="--es tf_login"; O="--es tf_preview oc"; X="--es tf_open"
shot() {
  local n="$1"; shift
  adb shell am force-stop $PKG; adb shell pm clear $PKG > /dev/null; sleep 1; adb logcat -c
  adb shell am start -W -n $PKG/.MainActivity "$@" > /dev/null 2>&1
  adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null 2>&1; sleep 15
  timeout 60 adb exec-out screencap -p > "$OUT/$n.png"
  local crash; crash=$(adb logcat -d -s AndroidRuntime:E | grep -A40 "Process: $PKG")
  if [ -n "$crash" ]; then echo "$crash" > "$OUT/$n.crash.txt"; fi
}
case "$SET" in
brand1)
  shot welcome $L welcome-intro-still
  shot phone $L welcome-phone-filled
  shot code $L welcome-verify-typing
  shot gender $L welcome-gender-female
  shot voice $L welcome-voice
  shot voice-rec $L welcome-voice-rec
  shot signup-profile $L welcome-profile-female-filled
  shot home $H
  shot home-girl $H --ez tf_girl true
  shot home-new $H $X newrow
  shot home-end $H $X bottom
  shot home-live $H --ez tf_live_home true
  shot home-person $H $X person
  shot home-gift $H $X gift-scratch
  shot home-gift-done $H $X gift-done
  shot home-dialog $H $X dialog
  shot home-match $H $X match
  shot home-calling $H $X calling
  shot explore --es tf_preview explore
  shot explore-empty --es tf_preview explore --ez tf_nochats true
  ;;
brand2)
  shot oc $O
  shot oc-girl $O --ez tf_girl true
  shot oc-person $O $X person
  shot oc-tools $O $X tools
  shot oc-hold $O $X hold
  shot oc-holdher $O $X holdher
  shot oc-reply $O $X reply
  shot oc-report $O $X report
  shot oc-low $O $X low
  shot oc-empty $O --es tf_scene empty
  shot rc --es tf_preview recent
  shot rc-premium --es tf_preview recent --ez tf_premium true
  shot rc-plans --es tf_preview recent $X plans
  shot rc-plans-girl --es tf_preview recent $X plans --ez tf_girl true
  shot rc-unlock --es tf_preview recent $X unlock
  shot rc-delete --es tf_preview recent --ez tf_premium true $X delete
  shot rc-empty --es tf_preview recent --ez tf_nochats true
  shot chat $R --ez tf_premium true
  shot chat-locked $R --es tf_chat m5
  shot chat-gift $R --ez tf_premium true $X gif
  shot chat-menu $R --ez tf_premium true $X menu
  shot chat-report $R --ez tf_premium true $X report
  shot chat-block $R --ez tf_premium true $X block
  shot chat-profile $R --ez tf_premium true $X profile
  shot chat-react $R --ez tf_premium true $X react
  ;;
brand3)
  shot wallet $W tf
  shot wallet-offer $W tf-new
  shot wallet-picked $W tf $X pick
  shot wallet-foot $W tf $X bottom
  shot wallet-method $W tf-admin $X method
  shot wallet-processing $W tf $X gprocessing
  shot wallet-success $W tf $X gdone
  shot wallet-pending $W tf $X gpending
  shot wallet-failed $W tf $X gfailed
  shot wallet-tx $W tf $X tx
  shot wallet-alltx $W tf $X alltx
  shot wallet-help $W tf $X help
  shot wallet-rc $W secret
  shot wallet-rc-girl $W secret --ez tf_girl true
  shot wallet-girl $W tf --ez tf_girl true
  shot wallet-rc-plan $W secret-plan $X plan
  shot wallet-soon $W tf $X soon
  shot maint $M maint
  shot announcement $M announcement
  shot banned $M banned
  shot crash $M crash
  shot offline $M offline
  shot update $M update
  shot notify $M notify
  shot notify-battery $M notify-bg-battery
  shot rules $M rules
  ;;
brand4)
  shot call-incoming $C incoming-voice
  shot call-incoming-video $C incoming-video
  shot call-incoming-girl $C incoming-voice --ez tf_girl true
  shot call-ringing $C ringing
  shot call-connecting $C connecting
  shot call-declined $C declined
  shot call-noanswer $C missed
  shot call-voice $C voice-talkp
  shot call-voice-low $C voice-low-talkp
  shot call-voice-reconnecting $C voice-reconnect
  shot call-ended $C voice-ended-charged $X rating
  shot call-ended-low $C voice-ended-charged $X rating2
  shot call-ended-out $C voice-ended-ranout-charged
  shot call-end-ask $C voice-talkp $X exitask
  shot call-switch $C voice-talkp $X switch
  shot call-report $C voice-talkp $X report
  shot call-addcoins $C voice-talkp $X addcoins
  shot call-rc $C voice-liked $X premium
  shot call-video $C video-talkp
  shot call-video-off $C video-peeroff-talkp
  shot call-video-tip $C video-talkp $X safetytip
  shot call-pill $C pill
  ;;
brand5)
  shot go-off $G $X off
  shot go-on $G $X on
  shot go-auto $G $X auto
  shot go-gold $G $X gold
  shot go-party $G $X party
  shot go-battery $G $X battery
  shot go-bonus $G $X bonus
  shot money $G $X money
  shot money-foot $G $X money-bottom
  shot money-help $G $X money-help
  shot withdraw $G $X withdraw
  shot withdraw-typed $G $X withdraw-typed
  shot withdraw-more $G $X withdraw-more
  shot withdraw-done $G $X withdraw-done
  shot steps $G $X face-ask
  shot steps-pending $G $X face-pending
  shot steps-rejected $G $X face-rejected
  shot voice-ask $G $X voice-ask
  shot verify --es tf_preview verify --ez tf_girl true
  shot verify-form --es tf_preview verify $X form --ez tf_girl true
  shot verify-pending --es tf_preview verify $X pending --ez tf_girl true
  shot dash-girl --es tf_preview dash-creator --ez tf_girl true
  shot dash-boy --es tf_preview dash
  ;;
brand6)
  shot profile $P
  shot profile-girl $P --ez tf_girl true
  shot profile-scroll $P $X scroll
  shot edit $P $X edit=1
  shot edit-state $P $X edit=1,state
  shot followers $P $X people=followers
  shot following $P $X people=following
  shot unfollow $P $X people=following,unfollow
  shot avatar $P $X avatar
  shot bio $P $X bio
  shot interests $P $X interests
  shot viewer $P $X viewer
  shot logout $P $X logout
  shot delete $P $X delete
  shot builder --es tf_preview builder
  shot settings $P $X settings=1
  shot settings-search $P $X settings=1,find:coins
  shot delete-page $L delete
  ;;
brand7)
  shot set-notifications $P $X settings=notifications
  shot set-apply $P $X settings=apply
  shot set-apply-form $P $X settings=apply,form
  shot set-apply-creator $P --ez tf_girl true $X settings=apply
  shot set-verification $P $X settings=verification
  shot set-memberships $P $X settings=memberships
  shot set-privacy $P $X settings=privacy
  shot set-blocked $P $X settings=blocked
  shot set-security $P $X settings=security
  shot set-refer $P $X settings=refer
  shot set-help $P $X settings=help
  shot set-help-end $P $X settings=help,end
  shot set-help-new $P $X settings=help,write
  shot set-help-thread $P $X settings=help,thread
  ;;
voicewait)
  shot vw-ringing $C ringing
  shot vw-connecting $C connecting
  shot vw-connected $C voice-talkp
  shot vw-declined $C declined
  shot vw-noanswer $C missed
  shot vw-away $C away
  shot vw-error $C stage-error
  shot vw-incoming $C incoming-voice
  shot vw-incoming-pay $C incoming-voice-pay
  shot vw-incoming-busy $C incoming-voice-busy
  shot vw-incoming-girl $C incoming-voice --ez tf_girl true
  shot vw-own $C ringing --ez tf_own true
  shot vw-find $H $X match-voice
  shot vw-pickup $C ringing $X pickup
  shot vw-calling $H $X calling
  shot vw-video-ringing $C ringing-video
  shot vw-video-incoming $C incoming-video
  adb shell wm size 720x1280; adb shell wm density 320; sleep 3
  shot vw-small-ringing $C ringing
  shot vw-small-incoming $C incoming-voice
  shot vw-small-error $C stage-error
  adb shell wm size reset; adb shell wm density reset
  ;;
ocstill)
  shot oc-a $O
  for i in 1 2 3 4 5; do sleep 1; adb exec-out screencap -p > "$OUT/oc-still-$i.png"; done
  shot oc-sent $O $X sent
  sleep 3; adb exec-out screencap -p > "$OUT/oc-sent-after.png"
  ;;
avopen)
  # My avatar opens every time (31 Dec 2026): real taps on Profile's box and on the big face, closed by X and by Back, 6 rounds
  dump() { for i in 1 2 3 4; do adb shell rm -f /sdcard/u.xml; adb shell uiautomator dump /sdcard/u.xml > /dev/null 2>&1; adb pull /sdcard/u.xml "$OUT/u.xml" > /dev/null 2>&1 && [ -s "$OUT/u.xml" ] && return; sleep 1; done; }
  tap() { dump; python3 - "$OUT/u.xml" "$1" > /tmp/at <<'PY'
import re,sys
import xml.etree.ElementTree as E
for n in E.parse(sys.argv[1]).iter('node'):
    if sys.argv[2] in (n.get('content-desc'), n.get('text')):
        a,b,c,d=map(int,re.findall(r'\d+',n.get('bounds'))); print((a+c)//2,(b+d)//2); break
PY
    [ -s /tmp/at ] && adb shell input tap $(cat /tmp/at) || echo "nothing to tap: $1" | tee -a "$OUT/result.txt"; }
  is() { dump; grep -q 'text="Customise your avatar"' "$OUT/u.xml"; }
  chk() { if "${@:2}"; then echo "PASS $1"; else echo "FAIL $1"; adb exec-out screencap -p > "$OUT/fail-$(echo $1 | tr ' ' '-').png"; fi | tee -a "$OUT/result.txt"; }
  no() { ! "$@"; }
  shot ao-again $P $X avatar-again; adb logcat -d -s TFDBG:I | grep avatar-again | tee "$OUT/ao-again.txt"
  chk "opens again after it was cleared away" is
  shot ao-profile $P
  for k in animator_duration_scale transition_animation_scale window_animation_scale; do adb shell settings put global $k 1; done
  adb shell am force-stop $PKG; adb logcat -c; adb shell am start -W -n $PKG/.MainActivity $P > /dev/null; sleep 15
  for i in 1 2 3 4 5 6; do
    tap "Customise avatar"; sleep 3; chk "box opens $i" is; [ $i = 1 ] && adb exec-out screencap -p > "$OUT/ao-box.png"
    tap Hair; sleep 1; tap Background; sleep 1; tap Close; sleep 2; chk "X closes $i" no is
    tap "Profile photo"; sleep 3; chk "face opens $i" is
    adb shell input keyevent BACK; sleep 2; chk "Back closes $i" no is
  done
  tap "Customise avatar"; sleep 2; tap Hair; sleep 1; tap Curly; sleep 2; adb exec-out screencap -p > "$OUT/ao-hair.png"
  tap Save; sleep 5; adb exec-out screencap -p > "$OUT/ao-saved.png"; chk "closed after Save" no is
  tap "Customise avatar"; sleep 3; chk "opens after Save" is
  adb logcat -d -s AndroidRuntime:E | grep -A40 "Process: $PKG" > "$OUT/ao-crash.txt"; chk "no crash" test ! -s "$OUT/ao-crash.txt"
  ;;
avatars)
  shot av-first $P $X avatar
  shot av-again $P $X avatar-again; adb logcat -d -s TFDBG:I | grep avatar-again | tee "$OUT/av-again.txt"
  for t in Hair Moustache Glasses Clothes Headphones Background; do shot av-b-$t $P $X avatar-tab-$t; done
  for t in Hair Earrings Bindi Glasses Clothes; do shot av-g-$t $P --ez tf_girl true $X avatar-tab-$t; done
  shot av-mix $P $X avatar-mix
  shot av-g-mix $P --ez tf_girl true $X avatar-mix
  shot av-keep $P $X avatar-mix-keep
  sleep 5; adb exec-out screencap -p > "$OUT/av-keep-after.png"
  shot av-g-keep $P --ez tf_girl true $X avatar-mix-keep
  sleep 5; adb exec-out screencap -p > "$OUT/av-g-keep-after.png"
  T="--ez tf_mixed true"
  shot av-x-home $H $T; shot av-x-homeend $H $T $X bottom; shot av-x-person $H $T $X person
  shot av-x-explore --es tf_preview explore $T; shot av-x-oc $O $T; shot av-x-chats --es tf_preview recent $T
  shot av-x-call $C voice-talkp $T; shot av-x-ring $C ringing $T; shot av-x-in $C incoming-voice $T
  shot av-signup $L welcome-profile-female-filled
  adb shell wm size 720x1280; adb shell wm density 320; sleep 3
  shot av-small $P $X avatar-mix
  shot av-small-back $P $X avatar-tab-Background
  adb shell wm size reset; adb shell wm density reset
  ;;
esac
ls "$OUT"
