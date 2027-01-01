#!/usr/bin/env bash
# The page moves test (PageFx): the app plays a list of taps by itself (Home ⇄ Explore, Profile, Wallet,
# Recent, Secret Dating and Back) with made-up data.
#   fx / fx2: each move stops 45 % of the way so it can be photographed ("fx-NN-mid.png"), and the page after
#             the move is photographed too ("fx-NN-end.png").
#   fx3:      the moves run freely ("live"): a picture of the page each one ends on ("fx-live-N.png"), and
#             the log says for each which pages are shown / kept ready and one TFFX line per move.
# fx-log.txt: everything the app wrote, saved as it happens (so it is there even if the test phone stops).
# The emulator draws with a software GPU (about 1 frame a second here), so this checks WHAT moves where;
# how smooth it is can only be seen on a real phone.
APK="$1"; OUT="$2"; PKG=app.truefind.android
# steps FROM..TO of the app's list ("fx": 1–6, "fx2": 7–11); LIVE: the free moves instead
FROM="${3:-1}"; TO="${4:-11}"; LIVE="${5:-}"
X="--es tf_preview fx --ei tf_fx_from $FROM --ei tf_fx_to $TO"
# LIVE "bar" (set barstress): real finger taps on the bottom bar and Backs, quickly one after another
[ -n "$LIVE" ] && [ "$LIVE" != bar ] && [ "$LIVE" != chat ] && [ "$LIVE" != audit ] && [ "$LIVE" != scale ] && [ "$LIVE" != homeidle ] && [ "$LIVE" != awayhome ] && [ "$LIVE" != awayrecent ] && [ "$LIVE" != auditwalk ] && [ "$LIVE" != liveroom ] && [ "$LIVE" != stall ] && X="$X --ez tf_fx_live true"
# LIVE "awayhome" (owner, 10 Dec 2026: back from Recents the screen froze): Home put away and brought back again and again
[ "$LIVE" = awayhome ] && X="$X --ez tf_fx_away true --es tf_fx_room /"
[ "$LIVE" = awayrecent ] && X="$X --ez tf_fx_away true --es tf_fx_room /chats"
[ "$LIVE" = appwalk ] && X="$X --ez tf_fx_appwalk true"
[ "$LIVE" = auditwalk ] && X="$X --ez tf_fx_appwalk true"
# LIVE "homeidle" (owner, 10 Dec 2026): Home with people live, left alone, then scrolled — how often it draws
[ "$LIVE" = homeidle ] && X="$X --ez tf_fx_homeidle true"
# LIVE "chat" (set chatfx, owner 8 Dec 2026): Reconnect → a chat → Back, again and again, every main-thread task timed
[ "$LIVE" = chat ] && X="$X --ez tf_fx_chat true"
# LIVE "audit" (set audit, owner 8 Dec 2026): the whole app walked through, every slow task named
[ "$LIVE" = audit ] && X="$X --ez tf_fx_audit true"
[ "$LIVE" = auditwalk ] && X="$X --ez tf_fx_audit true"
# LIVE "scale" (set scale, owner 8 Dec 2026: "5,000 … 1 lakh online — when does it hang?"): Explore, Home and Reconnect
# with a small crowd and with the full lists the server sends from about a thousand online on; every answer's time logged
[ "$LIVE" = scale ] && X="$X --ez tf_fx_scale true"
[ "$LIVE" = bar ] && X="$X --ez tf_fx_bar true"
# LIVE "liveroom" (set liveroom, owner 23 Dec 2026): very busy Live rooms with made-up people, watched, swiped, hosted
[ "$LIVE" = liveroom ] && X="$X --ez tf_fx_live_room true"
# LIVE "stall" (1 Jan 2027): the screen's next frame is lost on purpose, four times — the app must go on by itself (FrameRescue)
[ "$LIVE" = stall ] && X="$X --ez tf_fx_stall true"
mkdir -p "$OUT"
# every phone command has a time limit (a stopped test phone must never hold the test up)
ADB="$(command -v adb)"
adb() { timeout 120 "$ADB" "$@"; }
alive() { [ "$(timeout 10 "$ADB" get-state 2>/dev/null | tr -d '\r')" = device ]; }
timeout 240 "$ADB" install -r "$APK" || exit 1
adb shell settings put system screen_off_timeout 600000
[ "$LIVE" != awayrecent ] || adb shell settings put system screen_off_timeout 1200000
adb shell settings put global hide_error_dialogs 1
# animations on, as on most phones (the emulator starts with them off)
for k in animator_duration_scale transition_animation_scale window_animation_scale; do adb shell settings put global $k 1; done
adb shell am force-stop $PKG; adb shell pm clear $PKG > /dev/null
# the long walks (audit, scale) stay on Home for a few seconds first: Android's own "Allow notifications?" box then came
# up over the app (pm clear resets the answer) and the test phone stopped logging (8 Dec 2026) — answered "Allow" here
# (the test phone's own "… isn't responding" box never stands over the pictures)
adb shell settings put global hide_error_dialogs 1
if [ "$LIVE" = liveroom ]; then for p in POST_NOTIFICATIONS CAMERA RECORD_AUDIO; do adb shell pm grant $PKG android.permission.$p > /dev/null 2>&1; done; fi
if [ "$LIVE" = audit ] || [ "$LIVE" = scale ] || [ "$LIVE" = homeidle ] || [ "$LIVE" = auditwalk ] || [ "$LIVE" = appwalk ] || [ "$LIVE" = awayhome ] || [ "$LIVE" = awayrecent ] || [ "$LIVE" = stall ]; then adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS > /dev/null 2>&1; fi
[ "$LIVE" = stall ] && adb shell settings put global hidden_api_policy 1   # (only so the test itself can lose a frame)
adb logcat -c
# what the app writes, as it happens
# (8 Dec 2026: on this emulator the phone's log line sometimes breaks off — every "adb logcat" ends at the same moment
# while the app goes on — so each stream starts again by itself, from the time of the last line it got)
follow() {  # follow FILE FILTER…
  local f="$1"; shift
  : > "$f"
  while true; do
    local last; last=$(tail -1 "$f" 2>/dev/null | grep -oE '^[0-9]{2}-[0-9]{2} [0-9:.]{12}')
    if [ -n "$last" ]; then "$ADB" logcat -v time -T "$last" "$@" >> "$f" 2>/dev/null
    else "$ADB" logcat -v time "$@" >> "$f" 2>/dev/null; fi
    sleep 1
  done
}
follow "$OUT/fx-stream.txt" -s TFDBG:I TFFX:I AndroidRuntime:E &
STREAM=$!
# every error of the phone and why a process ended (a native crash, low memory, Android closing the app)
follow "$OUT/fx-errors.txt" '*:E' ActivityManager:I lowmemorykiller:I lmkd:I libc:F DEBUG:F &
ERRS=$!
# waits until the app has written [1] ([2] seconds at most)
waitlog() {
  local t=0
  while [ $t -lt $(( $2 * 2 )) ]; do
    grep -q "$1" "$OUT/fx-stream.txt" && return 0
    [ $(( t % 10 )) = 9 ] && ! alive && break
    sleep 0.5; t=$((t+1))
  done
  echo "  (no '$1' after $2 s)" >> "$OUT/start.txt"; return 1
}
shot() { echo "$(date +%T.%N | cut -c1-12) $1" >> "$OUT/shots.txt"; timeout 40 "$ADB" exec-out screencap -p > "$OUT/$1.png"; [ -s "$OUT/$1.png" ] || rm -f "$OUT/$1.png"; }
timeout 90 "$ADB" shell am start -W -n $PKG/.MainActivity $X > "$OUT/start.txt" 2>&1
# the slow emulator sometimes puts its home screen on top (and Android then pauses the app):
# every 4 s, if the app is not the screen on top, bring it back (the same app, the test goes on)
KEEP=""
if [ "$LIVE" != awayrecent ]; then
( while alive; do
    sleep 4
    if ! adb shell dumpsys activity activities | grep -E "topResumedActivity|mResumedActivity" | grep -q "$PKG"; then
      echo "$(date +%T) app not on top: brought back" >> "$OUT/start.txt"
      adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null 2>&1
      # (if Android closed the app — on this emulator it does when Google Play services stops — the test starts again)
      adb shell am start -n $PKG/.MainActivity $X > /dev/null 2>&1
    fi
  done ) &
KEEP=$!
fi
trap 'kill $KEEP $STREAM $ERRS 2>/dev/null || true' EXIT
waitlog "fx step start" 90
sleep 3; shot fx-00-start
if [ "$LIVE" = stall ]; then
  before=$(adb shell pidof "$PKG" | tr -d '\r')
  waitlog "fx step stall end" 120; shot fx-stall-end
  { grep -E "stall|wake|rescue|hand" "$OUT/fx-stream.txt"; echo "process before $before after $(adb shell pidof "$PKG" | tr -d '\r')"; } > "$OUT/stall.txt"
elif [ "$LIVE" = appwalk ]; then
  for k in 1 2 3 4 5 6 7 8; do sleep 15; shot fx-walk-$k; done
  waitlog "fx step appwalk end" 120
elif [ "$LIVE" = awayrecent ]; then
  set -e
  waitlog "fx step away room open" 60
  shot fx-recent-before
  before=$(adb shell pidof "$PKG" | tr -d '\r')
  [ -n "$before" ]
  adb shell input keyevent KEYCODE_HOME
  sleep 3
  adb shell dumpsys activity activities > "$OUT/recent-background.txt"
  if grep -E "topResumedActivity|mResumedActivity" "$OUT/recent-background.txt" | grep -q "$PKG"; then
    echo "Recent activity never went to the background"; exit 1
  fi
  sleep 900
  adb shell monkey -p "$PKG" -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1
  waitlog "fx step back flowed at /chats after" 30
  waitlog "fx step back frame at /chats after" 30
  [ "$before" = "$(adb shell pidof "$PKG" | tr -d '\r')" ]
  shot fx-recent-after
  [ -s "$OUT/fx-recent-after.png" ]
  set +e
elif [ "$LIVE" = awayhome ]; then
  sleep 8; shot fx-away-0
  for k in 1 2 3 4 5; do
    adb shell input keyevent KEYCODE_HOME; sleep $(( 3 + k * 2 ))
    adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1; sleep 4
    shot fx-away-$k-a; sleep 1; shot fx-away-$k-b
  done
elif [ "$LIVE" = homeidle ]; then
  waitlog "fx step homeidle rest" 120 && { sleep 4; shot fx-homeidle-rest; }
  if waitlog "fx step homeidle scroll" 120; then
    for k in 1 2 3 4; do adb shell input swipe 540 1800 540 700 250; sleep 1.2; adb shell input swipe 540 700 540 1800 250; sleep 1.2; done
  fi
  waitlog "fx step homeidle end" 120
  # the Live cards pushed by a finger, eight times: the app's own work in every frame (framestats)
  adb shell input swipe 540 700 540 2000 200; sleep 2; shot fx-homeidle-cards
  adb shell dumpsys gfxinfo $PKG reset > /dev/null
  for k in 1 2 3 4 5 6 7 8; do adb shell input swipe 860 1000 260 1000 160; sleep 1.1; adb shell dumpsys gfxinfo $PKG framestats >> "$OUT/cards-frames.txt"; done
elif [ "$LIVE" = scale ]; then
  for k in 3 6 12 18 19 22 23 25 27 28 29 31; do waitlog "fx step scale $k " 150 && { sleep 2; shot fx-scale-$k; } || { alive || break; }; done
  waitlog "fx step scale end" 200
elif [ "$LIVE" = auditwalk ]; then
  waitlog "fx step audit end" 400
  waitlog "fx step appwalk start" 60
  for k in 1 2 3 4 5 6 7 8; do sleep 15; shot fx-walk-$k; done
  waitlog "fx step appwalk end" 120
elif [ "$LIVE" = audit ]; then
  for k in 2 5 10 14 17 19 21 24 25 27 28 29 33 35 38; do waitlog "fx step audit $k " 150 && { sleep 2; shot fx-audit-$k; } || { alive || break; }; done
  waitlog "fx step audit end" 200
elif [ "$LIVE" = liveroom ]; then
  waitlog "fx step liveroom 1 " 60 && { sleep 6; shot fx-lr-1-list; }
  waitlog "fx step liveroom 2 " 60 && { sleep 6; shot fx-lr-2-room; sleep 14; shot fx-lr-2-room-busy; adb shell settings put secure show_ime_with_hard_keyboard 1; adb shell input tap 300 2245; sleep 4; shot fx-lr-2-keyboard; adb shell input keyevent 4; }
  waitlog "fx step liveroom 3 " 60 && { sleep 4; shot fx-lr-3-gifts; }
  if waitlog "fx step liveroom 5 " 60; then
    for k in 1 2 3 4; do adb shell input swipe 540 1500 540 500 180; sleep 5; done; shot fx-lr-5-next
  fi
  waitlog "fx step liveroom 7 " 90 && { sleep 8; shot fx-lr-7-host; sleep 13; shot fx-lr-7-host-busy; adb shell wm size 1080x1700; sleep 4; shot fx-lr-7-short-phone; adb shell wm size reset; }
  waitlog "fx step liveroom 8 " 60 && { sleep 4; shot fx-lr-8-joinlist; }
  waitlog "fx step liveroom 14 " 60 && { sleep 5; shot fx-lr-14-camera; }
  waitlog "fx step liveroom 15 " 60 && { sleep 3; shot fx-lr-15-edit; }
  waitlog "fx step liveroom 19 " 60 && { sleep 2; shot fx-lr-19-dance-camera; }
  waitlog "fx step liveroom 20 " 60 && { sleep 3; shot fx-lr-20-dance-edit; }
  waitlog "fx step liveroom 16 " 60 && { sleep 2.4; shot fx-lr-16-count; }
  waitlog "fx step liveroom 17 " 60 && { sleep 3; shot fx-lr-17-started; }
  waitlog "fx step liveroom 18 " 60 && { sleep 3; shot fx-lr-18-finish; }
  waitlog "fx step liveroom 9 " 60 && { sleep 5; shot fx-lr-9-dance; }
  waitlog "fx step liveroom 10 " 60 && { sleep 7; shot fx-lr-10-battle; sleep 11; shot fx-lr-10-battle-busy; adb shell wm size 1080x1700; sleep 4; shot fx-lr-10-short-phone; adb shell wm size reset; }
  for k in 10b 10c 10d 10e 10f 10g; do waitlog "fx step liveroom $k " 60 && { sleep 5; shot fx-lr-$k; }; done
  for k in 11 12 13; do waitlog "fx step liveroom $k " 60 && { sleep 5; shot fx-lr-$k-empty; }; done
  waitlog "fx step liveroom end" 60
  adb shell dumpsys meminfo $PKG | grep -E "TOTAL PSS|Views:|Graphics:|Native Heap:" > "$OUT/mem.txt"
elif [ "$LIVE" = chat ]; then
  for k in 2 4 6 8; do waitlog "fx step chat open $k done" 120 && shot fx-chat-$k || { alive || break; }; done
  waitlog "fx step chat end" 150
elif [ "$LIVE" = bar ]; then
  for k in 6 12 18 23; do
    if waitlog "fx step bar done $k:" 120; then shot fx-bar-$k
    else alive || { echo "the test phone stopped before bar step $k" >> "$OUT/problems.txt"; break; }; fi
  done
  waitlog "fx step barstress end" 150
elif [ -n "$LIVE" ]; then
  for k in 1 2 3 4 5 6; do
    if waitlog "fx step live done $k:" 60; then sleep 2; shot fx-live-$k
    else alive || { echo "the test phone stopped before free move $k ended" >> "$OUT/problems.txt"; break; }; fi
  done
else
  for n in $(seq $FROM $TO); do
    N=$(printf %02d $n)
    if waitlog "fx step frozen $n\r\?\$" 90; then sleep 1; shot fx-$N-mid
    # the test phone stopped: the rest can't be photographed (no endless waiting)
    else alive || { echo "the test phone stopped before step $n" >> "$OUT/problems.txt"; break; }; fi
    if waitlog "fx step done $n\r\?\$" 90; then sleep 2; shot fx-$N-end; fi
  done
fi
sleep 1
kill $STREAM $ERRS 2>/dev/null; pkill -f "logcat -v time" 2>/dev/null
grep -E "Process app.truefind|truefind.*(died|crash|kill|ANR)|Fatal signal|FATAL|lowmemory|backtrace|Abort message|has died|Killing" "$OUT/fx-errors.txt" | head -60 > "$OUT/fx-why.txt" 2>/dev/null
grep -v "frames so far" "$OUT/fx-stream.txt" > "$OUT/fx-log.txt"; rm -f "$OUT/fx-stream.txt"
timeout 30 "$ADB" logcat -d -b crash > "$OUT/crash-log.txt" 2>/dev/null
grep -q "FATAL EXCEPTION" "$OUT/crash-log.txt" "$OUT/fx-log.txt" 2>/dev/null && { grep -h -A30 "FATAL EXCEPTION" "$OUT/crash-log.txt" "$OUT/fx-log.txt" > "$OUT/fx.crash.txt"; }
ls -la "$OUT"
