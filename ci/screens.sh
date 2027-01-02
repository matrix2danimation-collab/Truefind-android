#!/usr/bin/env bash
# Runs inside the Android emulator job: installs the test APK and photographs
# the native screens in test mode (made-up data, no login). Output: $2/*.png
# Also writes frame timings (gfxinfo) per screen. The emulator draws with a
# software GPU, so its timings are much slower than a real phone's.
APK="$1"; OUT="$2"; SET="${3:-all}"   # which screens: home (Explore + Secret Dating Home) · chat (Online Map + Chats + one chat) · all
PKG=app.truefind.android
mkdir -p "$OUT"
adb install -r "$APK" || exit 1
adb shell settings put system screen_off_timeout 600000
# the test phone shows no "… isn't responding" boxes over the pictures (they only cover the screen)
adb shell settings put global hide_error_dialogs 1

# words the app itself finds cut, shortened or on top of each other, on every page photographed (CutWords, 23 Dec 2026)
( while true; do timeout 900 adb logcat -v brief -s TFCUT:I 2>/dev/null; sleep 2; done >> "$OUT/cuts.txt" ) &
CUTS=$!
# how every page looks: sizes, letters, colours, buttons (LookScan, 30 Dec 2026)
( while true; do timeout 900 adb logcat -v raw -s TFLOOK:I 2>/dev/null; sleep 2; done >> "$OUT/look.txt" ) &
LOOK=$!
trap 'kill $CUTS $LOOK 2>/dev/null; sort -u "$OUT/cuts.txt" 2>/dev/null | grep -v "^-----" | sed -E "s/^I\/TFCUT *\( *[0-9]+\): //" | sort | uniq > "$OUT/cuts.tmp"; mv "$OUT/cuts.tmp" "$OUT/cuts.txt"' EXIT

# wait until a line with $1 is in the app's test log (max $2 s)
waitlog() {
  local t=0
  while [ $t -lt "$2" ]; do adb logcat -d -s TFDBG:I | grep -q "$1" && return 0; sleep 1; t=$((t+1)); done
  echo "  (no '$1' after $2 s)" >> "$OUT/start.txt"
}
# wait until the app has drawn everything it is going to: its frame count stays the same for 6 s (max $1 s)
settle() {
  local max=$1 t=0 same=0 lastN="" lastL=0 n l
  while [ $t -lt "$max" ]; do
    sleep 2; t=$((t+2))
    l=$(adb logcat -d -s TFDBG:I | grep -c "frames so far")
    n=$(adb logcat -d -s TFDBG:I | grep -o "frames so far [0-9]*" | tail -1)
    if [ "$l" -gt "$lastL" ] && [ -n "$n" ] && [ "$n" = "$lastN" ] && [ "${n##* }" -ge 2 ]; then same=$((same+1)); [ $same -ge 3 ] && return 0; else same=0; fi
    lastN="$n"; lastL=$l
  done
  echo "  (still drawing after $max s)" >> "$OUT/start.txt"
}
# phone animations on/off ("Remove animations"); the emulator starts with them off
anims() { for k in animator_duration_scale transition_animation_scale window_animation_scale; do adb shell settings put global $k "$1"; done; }
shot() {
  local name="$1"; local mode="$2"; shift 2
  adb shell am force-stop $PKG
  adb shell pm clear $PKG > /dev/null   # no plan / settings left over from the last screen
  case "$mode" in anim*) anims 1 ;; esac   # a few screens are photographed with animations on, as on most phones
  sleep 1
  adb logcat -c
  echo "== $name" >> "$OUT/start.txt"
  adb shell am start -W -n $PKG/.MainActivity "$@" >> "$OUT/start.txt" 2>&1
  # a slow emulator can show "System UI isn't responding" on top: close such system pop-ups first
  adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null 2>&1
  case "$mode" in
    open)  waitlog "preview open" 45; settle 60 ;;
    quick) waitlog "preview open" 45; sleep 1 ;;   # toasts and pop-ups go away after a few seconds
    story) waitlog "preview open" 45; sleep 3 ;;   # a story shows for 6 s
    anim)  sleep 14 ;;                             # moving screens never stop drawing: a fixed wait
    animopen) waitlog "preview open" 45; sleep 6 ;;
    *)     sleep 4; settle 60 ;;
  esac
  case "$mode" in quick|story) ;; *) adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null 2>&1; sleep 2 ;; esac
  # the app must be the screen on top; if it is not (it closed, or the phone showed something else), write down why and open it again
  if ! adb shell dumpsys activity activities | grep -E "topResumedActivity|mResumedActivity" | grep -q "$PKG"; then
    { echo "== $name: app not on top"; adb shell dumpsys activity activities | grep -E "topResumedActivity|mResumedActivity";
      adb logcat -d -b main,system,crash | grep -iE "truefind|FATAL|Fatal signal|ANR in|lowmemorykiller|Killing|has died|backtrace" | tail -60; } > "$OUT/$name.why.txt"
    adb shell am start -n $PKG/.MainActivity "$@" > /dev/null 2>&1
    case "$mode" in open|quick|story|animopen) waitlog "preview open" 45 ;; esac
    case "$mode" in anim*) sleep 10 ;; quick|story) sleep 1 ;; *) settle 60 ;; esac
  fi
  adb exec-out screencap -p > "$OUT/$name.png"
  adb logcat -d -s AndroidRuntime:E | grep -A40 "Process: $PKG" > "$OUT/$name.crash.txt"
  [ -s "$OUT/$name.crash.txt" ] || rm -f "$OUT/$name.crash.txt"
  { echo "== $name"; adb logcat -d -s TFDBG:I | grep TFDBG; } >> "$OUT/debug.txt"
  { echo "== $name"; adb shell dumpsys gfxinfo $PKG | grep -E "Total frames|Janky|percentile|Number "; } >> "$OUT/frames.txt"
  case "$mode" in anim*) anims 0 ;; esac
}
# the status screens (their own list; the Control Center's sets went with it on 14 Dec 2026)
if [ "$SET" = misc ]; then bash ci/misc-screens.sh "$APK" "$OUT" "$SET"; exit 0; fi
# the owner's five approved UI changes of 28 Dec 2026, on a usual and on small phones (ci/uiyes-screens.sh)
if [ "$SET" = uiyes ]; then bash ci/uiyes-screens.sh "$APK" "$OUT"; exit 0; fi
# his picks of that evening: profile card, scratch card, call pages, Go Online, My money (ci/ui28-screens.sh); ui28t: real fingers
# the loading sign (29 Dec 2026): filmed, its cost for the phone, on real pages while they wait, and with animations off
if [ "$SET" = scaleloader ]; then
  P=app.truefind.android; M="$P/.MainActivity"; R="$OUT/result.txt"; mkdir -p "$OUT"
  an() { for s in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $s $1; done; }
  adb shell pm grant $P android.permission.POST_NOTIFICATIONS > /dev/null 2>&1; adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard
  an 1; adb logcat -c
  adb shell am start -n $M --es tf_loaders 1 > /dev/null; sleep 14
  adb shell dumpsys gfxinfo $P reset > /dev/null
  adb shell screenrecord --size 540x1200 --time-limit 7 --bit-rate 6000000 /sdcard/l.mp4; adb pull /sdcard/l.mp4 "$OUT/loaders.mp4" > /dev/null
  adb shell dumpsys gfxinfo $P | grep -E "Total frames|Janky frames:|50th|90th|95th" > "$OUT/gfx.txt"
  two() { # name, extras…: two pictures a moment apart must differ (the sign moves) and the app must be alive
    local n="$1"; shift; adb shell am force-stop $P; sleep 1; adb shell am start -n $M "$@" > /dev/null; sleep 13
    adb exec-out screencap -p > "$OUT/$n-a.png"; sleep 0.7; adb exec-out screencap -p > "$OUT/$n-b.png"
    [ -n "$(adb shell pidof $P)" ] && echo "ALIVE $n" >> "$R" || echo "FAIL $n: the app is gone" >> "$R"
    cmp -s "$OUT/$n-a.png" "$OUT/$n-b.png" && echo "STILL $n" >> "$R" || echo "MOVES $n" >> "$R"
  }
  two chat --es tf_preview chatroom --es tf_chat m5 --ez tf_slow true
  two verify --es tf_preview verify --ez tf_slow true
  two builder --es tf_preview builder --ez tf_slow true
  two login --es tf_login welcome-boot
  # opening and closing pages with it, fast
  for k in 1 2 3 4 5 6 7 8; do adb shell am start -S -n $M --es tf_loaders 1 > /dev/null; sleep 2; done; [ -n "$(adb shell pidof $P)" ] && echo "ALIVE open-close" >> "$R"
  an 0; two off --es tf_loaders 1
  adb logcat -d -b crash > "$OUT/crash-log.txt"; adb logcat -d | grep -E "ANR in|FATAL|Exception" | grep -i truefind > "$OUT/errors.txt"; cat "$R" "$OUT/gfx.txt"; exit 0
fi
case "$SET" in login30|loginsmall|fingerback) bash ci/login-screens.sh "$APK" "$OUT" "$SET"; exit 0 ;; loginwalk|loginwalk30|scalelogin) bash ci/login-walk.sh "$APK" "$OUT" "$SET"; exit 0 ;; esac
case "$SET" in brand[1-9]|avatars|avopen|voicewait|ocstill) bash ci/brand-screens.sh "$APK" "$OUT" "$SET"; exit 0 ;; esac
case "$SET" in picks|picksfilm|pickst|picks30|talk|talk30|talkfilm) bash ci/picks-screens.sh "$APK" "$OUT" "$SET"; exit 0 ;; esac
case "$SET" in scaleloopc30) bash ci/open-loop.sh "$APK" "$OUT" control; exit 0 ;; scaleloop|scaleloop30) bash ci/open-loop.sh "$APK" "$OUT"; exit 0 ;; esac
case "$SET" in n28) bash ci/night28-screens.sh "$APK" "$OUT" "$SET"; exit 0 ;; n28t) bash ci/night28-screens.sh "$APK" "$OUT" "$SET"; exit $? ;; esac
case "$SET" in ui28|ui28s) bash ci/ui28-screens.sh "$APK" "$OUT" "$SET"; exit 0 ;; ui28t|scaleui28) bash ci/ui28-screens.sh "$APK" "$OUT" "$SET"; exit $? ;; esac
# the chat like Instagram (owner, 1 Dec): big emojis, reactions, reply, Edit · Copy — and real finger gestures
if [ "$SET" = msgx ]; then bash ci/msg-screens.sh "$APK" "$OUT"; exit 0; fi
# the new Reconnect (owner, 30 Nov): its tab, the purple chat, the plan card (ci/rc-screens.sh)
if [ "$SET" = rc ]; then bash ci/rc-screens.sh "$APK" "$OUT"; exit 0; fi
# … and a quick look at a few of them (the ones changed after the first look, and the rest of the set)
if [ "$SET" = rc2 ]; then bash ci/rc-screens.sh "$APK" "$OUT" "a05 b01 b02 b11 c0"; exit 0; fi
if [ "$SET" = rc3 ]; then bash ci/rc-screens.sh "$APK" "$OUT" "c0"; exit 0; fi
# the owner's 30 Nov evening list: the Reconnect chip, call bubbles, fast send, square call buttons, Wallet Coins | Reconnect
if [ "$SET" = rc4 ]; then bash ci/rc4-screens.sh "$APK" "$OUT"; exit 0; fi
if [ "$SET" = rc5 ]; then bash ci/rc5-screens.sh "$APK" "$OUT"; exit 0; fi
if [ "$SET" = rc6 ]; then bash ci/rc6-screens.sh "$APK" "$OUT"; exit 0; fi
if [ "$SET" = rc7 ]; then bash ci/rc7-screens.sh "$APK" "$OUT"; exit 0; fi
# Reconnect paid with True Find coins (owner, 7 Dec 2026): Wallet, plan card, Home #New Chat (ci/rcc-screens.sh)
if [ "$SET" = rcc ]; then bash ci/rcc-screens.sh "$APK" "$OUT"; exit 0; fi
# ── native Recent (/chats): the calls, a person's card and full profile, the messages ──
if [ "$SET" = recent ] || [ "$SET" = homepol ] || [ "$SET" = showq ] || [ "$SET" = ticketq ] || [ "$SET" = stretchq ] || [ "$SET" = homeq ] || [ "$SET" = profq ] || [ "$SET" = followq ] || [ "$SET" = ringq ] || [ "$SET" = ringhome ] || [ "$SET" = myring ] || [ "$SET" = ringall ] || [ "$SET" = firering ] || [ "$SET" = rmtop ] || [ "$SET" = rmvid ] || [ "$SET" = gamesfab ] || [ "$SET" = topq ] || [ "$SET" = sizes ] || [ "$SET" = playq ] || [ "$SET" = pullq ] || [ "$SET" = loaderq ] || [ "$SET" = walletq ] || [ "$SET" = avbox ] || [ "$SET" = reelq ] || [ "$SET" = livedeck ] || [ "$SET" = scalelive ] || [ "$SET" = eight ] || [ "$SET" = webadmin ] || [ "$SET" = asks ]; then
R="--es tf_preview recent"
T() { timeout "$@"; }   # every phone command has a time limit: one stuck command can't hold up the rest
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}"
RESTARTS=0
alive() { [ "$(T 10 adb get-state 2>/dev/null | tr -d '\r')" = device ]; }
host() { { echo "== $1 $(date +%T)"; free -m | head -2; ps -eo pid,rss,vsz,pcpu,comm --sort=-rss | head -4; } >> "$OUT/host.txt"; }
# the phone (emulator) stopped: write down what the computer saw, start the phone again and put the app back on it
restart() {
  RESTARTS=$((RESTARTS+1))
  { echo "== $1: the phone stopped ($(date +%T)) — starting it again (#$RESTARTS)"; free -m | head -2
    sudo dmesg 2>/dev/null | grep -iE "oom|killed process|out of memory|qemu|segfault|general protection|emulator" | tail -15; } >> "$OUT/problems.txt"
  [ $RESTARTS -gt 6 ] && { echo "too many stops: the rest is skipped" >> "$OUT/problems.txt"; return 1; }
  pkill -9 -f qemu-system 2>/dev/null; pkill -9 -f "emulator/emulator" 2>/dev/null; sleep 3
  T 20 adb kill-server > /dev/null 2>&1; T 20 adb start-server > /dev/null 2>&1
  nohup "$SDK/emulator/emulator" -port 5554 -avd test -no-window -gpu swiftshader_indirect -noaudio -no-boot-anim -camera-back none -no-snapshot > "$OUT/emulator-$RESTARTS.log" 2>&1 &
  T 240 adb wait-for-device || return 1
  local t=0
  while [ $t -lt 300 ]; do [ "$(T 10 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 3; t=$((t+3)); done
  sleep 5
  for k in window_animation_scale transition_animation_scale animator_duration_scale; do T 15 adb shell settings put global $k 0; done
  T 15 adb shell input keyevent 82
  T 15 adb shell settings put system screen_off_timeout 600000
  T 15 adb shell settings put global hide_error_dialogs 1
  T 240 adb install -r "$APK" > /dev/null || return 1
  echo "   phone back at $(date +%T)" >> "$OUT/problems.txt"
}
rwait() { local t=0; while [ $t -lt "$2" ]; do T 10 adb logcat -d -s TFDBG:I 2>/dev/null | grep -q "$1" && return 0; alive || return 1; sleep 1; t=$((t+1)); done; echo "  (no '$1' after $2 s)" >> "$OUT/start.txt"; }
rshot() {
  local name="$1"; local wait="$2"; shift 2
  [ $RESTARTS -gt 6 ] && return 0
  alive || restart "$name" || return 0
  host "$name"
  T 30 adb shell am force-stop $PKG
  T 30 adb shell pm clear $PKG > /dev/null
  sleep 1
  T 15 adb logcat -c
  # everything the phone writes while this screen opens (kept only if something goes wrong)
  T 300 adb logcat -v threadtime -b main,system,crash > "$OUT/$name.live.txt" 2>&1 &
  local lc=$!
  echo "== $name" >> "$OUT/start.txt"
  T 90 adb shell am start -W -n $PKG/.MainActivity $R "$@" >> "$OUT/start.txt" 2>&1
  case "$*" in
    *tf_open*) rwait "preview open" 60; sleep "$wait" ;;
    *) rwait "frames so far" 60; sleep "$wait" ;;
  esac
  # BACKS=n: the phone's Back n times first (each closes the top pop-up)
  for _ in $(seq 1 "${BACKS:-0}"); do T 15 adb shell input keyevent 4; sleep 1.5; done
  local bad=0
  if alive; then
    T 15 adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null 2>&1
    # DRAG="x0 x1 y": a real finger put down at x0,y and dragged to x1 — the picture is taken while it is still held
    if [ -n "${DRAG:-}" ]; then
      set -- $DRAG; dx0=$1; dx1=$2; dy=$3
      T 10 adb shell input motionevent DOWN $dx0 $dy
      for k in 1 2 3 4 5 6 7 8; do T 10 adb shell input motionevent MOVE $(( dx0 + (dx1 - dx0) * k / 8 )) $dy; done
      sleep 0.3
    fi
    # TAPTO="Live|Singing": tap each button with that text / description (uiautomator), 5 s after each
    if [ -n "${TAPTO:-}" ]; then
      IFS='|' read -ra tt <<< "$TAPTO"
      for w in "${tt[@]}"; do
        case "$w" in @*) T 10 adb shell input tap ${w#@}; sleep 6; continue ;; esac
        T 30 adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1; T 15 adb pull /sdcard/ui.xml "$OUT/ui.xml" > /dev/null 2>&1
        at=$(python3 ci/ui-find.py "$OUT/ui.xml" "$w" | grep -v EXPAND)
        if [ -n "$at" ]; then T 10 adb shell input tap $at; sleep 5; else echo "$name: no '$w' to tap" >> "$OUT/problems.txt"; fi
      done
    fi
    # PULL="x y0 y1 up": a finger pulls down from y0 to y1 and is held for the picture ("up": let go first, picture
    # 0.25 s later — the refresh turning)
    if [ -n "${PULL:-}" ]; then
      set -- $PULL; px=$1; py0=$2; py1=$3; pup=${4:-}
      T 10 adb shell input motionevent DOWN $px $py0
      for k in 1 2 3 4 5 6 7 8 9 10; do T 10 adb shell input motionevent MOVE $px $(( py0 + (py1 - py0) * k / 10 )); done
      sleep 0.3
      [ -n "$pup" ] && { T 10 adb shell input motionevent UP $px $py1; sleep 0.25; }
    fi
    T 60 adb exec-out screencap -p > "$OUT/$name.png" || { echo "$name: no picture" >> "$OUT/problems.txt"; bad=1; }
    [ -n "${DRAG:-}" ] && T 10 adb shell input motionevent UP $dx1 $dy
    [ -n "${PULL:-}" ] && [ -z "${pup:-}" ] && T 10 adb shell input motionevent UP $px $py1
    # the app must still be open (Back must never close it while a pop-up is open)
    T 20 adb shell dumpsys activity activities | grep -E "topResumedActivity|mResumedActivity" | grep -q "$PKG" || { echo "$name: app not on top" >> "$OUT/problems.txt"; bad=1; }
    T 20 adb logcat -d -s AndroidRuntime:E | grep -A40 "Process: $PKG" > "$OUT/$name.crash.txt"
    [ -s "$OUT/$name.crash.txt" ] && bad=1 || rm -f "$OUT/$name.crash.txt"
    { echo "== $name"; T 20 adb logcat -d -s TFDBG:I | grep TFDBG; } >> "$OUT/debug.txt"
    { echo "== $name"; T 20 adb shell dumpsys gfxinfo $PKG | grep -E "Total frames|Janky|percentile|Number "; } >> "$OUT/frames.txt"
  else
    echo "$name: the phone stopped while this screen was open" >> "$OUT/problems.txt"; bad=1
  fi
  sleep 1; kill $lc 2>/dev/null; wait $lc 2>/dev/null
  [ $bad = 1 ] || rm -f "$OUT/$name.live.txt"
  [ -s "$OUT/$name.png" ] || rm -f "$OUT/$name.png"
}
# homeq: a quick look at Home (+ Profile) with this careful picture taker — every phone command has a time limit,
# a phone that stops is started again, and the phone's log is kept for a picture that went wrong
# topq: Home → Weekly Top Creators → See all (owner, 1 Dec: like his "Final Scoreboard" picture) — the podium,
# the list scrolled, and the same page for a girl
# walletq (owner, 7 Dec 2026): the wallet "ticket" (design 7 of 8, the TF coin with its light) on every page that shows
# a wallet — Home, Explore, Expert Talk, Reconnect ("5 token left"), and Home again for a girl
# asks (owner, 24 Dec 2026): the requests on top of Reconnect ("Reconnect with Riya?", red Reject, green Reconnect) — a boy's
# and a girl's list, one rejected, one reconnected; the chat it opens; a gift with enough and with too few coins
if [ "$SET" = asks ]; then
  R="--es tf_preview recent"
  rshot a01-list 8
  rshot a02-rejected 6 --es tf_open reject
  rshot a03-reconnected 6 --es tf_open reconnect
  rshot a04-girl 8 --ez tf_girl true
  rshot a05-tokens 8 --ez tf_premium true
  R="--es tf_preview chatroom --ez tf_premium true"
  rshot a06-gifts 6 --es tf_open gif
  rshot a07-gift-sent 5 --es tf_open giftsend
  rshot a08-gift-low 5 --es tf_open giftlow
  R="--es tf_preview recent"
  TAPTO="Reconnect with Riya" rshot a09-tapped-chat 8
  # "Reconnect with Riya" after a call, delivered the way Google Play services does it: over the open app, and with the app away
  ask() { T 20 adb shell "am broadcast -n $PKG/com.google.firebase.iid.FirebaseInstanceIdReceiver -a com.google.android.c2dm.intent.RECEIVE -c $PKG --es from 923989420150 --es google.message_id m$RANDOM$RANDOM --es google.delivered_priority high --es google.original_priority high --es t ask --es title 'Reconnect with Riya' --es body 'You talked for 12 min. Tap to chat and call again.' --es tag ask-demo-u3 --es from_id demo-u3 --es url /chats --es name Riya" >> "$OUT/broadcasts.txt" 2>&1; }
  # (only a rooted phone may send what Play services sends)
  adb root > /dev/null 2>&1; sleep 4; T 60 adb wait-for-device
  R="--es tf_preview home"
  rshot a10-home 6
  T 15 adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS
  ask; sleep 1.5; T 60 adb exec-out screencap -p > "$OUT/a11-note-app-open.png"
  sleep 8; T 10 adb shell input keyevent KEYCODE_HOME; sleep 2
  ask; sleep 2; T 15 adb shell cmd statusbar expand-notifications; sleep 2; T 60 adb exec-out screencap -p > "$OUT/a12-note-app-away.png"
  T 20 adb logcat -d -s TFDBG:I | grep "push" > "$OUT/push-log.txt"
  alive && T 30 adb logcat -d > "$OUT/logcat-last.txt"
  exit 0
fi
if [ "$SET" = walletq ]; then
  R="--es tf_preview home"
  rshot w01-home 9
  R="--es tf_preview explore"
  rshot w02-explore 9
  R="--es tf_preview recent"
  rshot w04-reconnect 8 --ez tf_premium true
  R="--es tf_preview home"
  rshot w05-home-girl 9 --ez tf_girl true
  alive && T 30 adb logcat -d > "$OUT/logcat-last.txt"
  exit 0
fi
# playq (owner, 6 Dec 2026): "Hi, name" under the photo, the Leaderboard button after the wallet, the game box's
# neon-red Play — the Home top, the row slid to the game box, Play tapped (Games opens), Leaderboard tapped, a girl's Home
if [ "$SET" = playq ]; then
  R="--es tf_preview home"
  rshot p01-home 9
  rshot p02-game-box 10 --es tf_open lounge2
  rshot p03-play-opens-games 13 --es tf_open play
  rshot p04-leaderboard 12 --es tf_open board
  rshot p05-home-girl 9 --ez tf_girl true
  alive && T 30 adb logcat -d > "$OUT/logcat-last.txt"
  exit 0
fi
if [ "$SET" = topq ]; then
  R="--es tf_preview home"
  rshot t01-top 9 --es tf_open all
  rshot t02-top-list 10 --es tf_open all2
  rshot t03-top-girl 9 --es tf_open all --ez tf_girl true
  rshot t04-home 9
  # the chat (owner, 16 Dec 2026): not-sent messages from last night, then a message sent now — it shows at the end
  R="--es tf_preview chatroom --ez tf_premium true"
  rshot t05-chat-held-order 10 --es tf_open heldorder
  alive && T 30 adb logcat -d > "$OUT/logcat-last.txt"
  exit 0
fi
# gamesfab: the round Games button's opening (owner, 1 Dec, later: the white out of the button like the Claude app's switch,
# over the clock's strip too; the white pad stands still in the middle — no wiggle — then flies into the Top Games card):
# three still moments, then the whole opening one frame at a time for a film (each frame photographed at its own moment;
# the phone's own animations are off, so the Games page's floating pad and stars stand still between the pictures)
film() {
  alive || restart film || return 0
  T 30 adb shell am force-stop $PKG
  T 30 adb shell pm clear $PKG > /dev/null
  sleep 1
  T 15 adb logcat -c
  mkdir -p "$OUT/film"
  echo "== film $(date +%T)" >> "$OUT/start.txt"
  T 90 adb shell am start -W -n $PKG/.MainActivity --es tf_preview home --es tf_open games-intro-film >> "$OUT/start.txt" 2>&1
  local n=0 w
  while [ $n -lt 400 ]; do
    w=0
    until T 10 adb logcat -d -s TFDBG:I 2>/dev/null | grep -qE "film frame $n ready|film end"; do
      sleep 0.2; w=$((w+1))
      if [ $w -gt 200 ]; then echo "film: no frame $n ($(date +%T))" >> "$OUT/problems.txt"; alive || return 0; break 2; fi
    done
    T 10 adb logcat -d -s TFDBG:I 2>/dev/null | grep -q "film end" && break
    T 30 adb exec-out screencap -p > "$OUT/film/f$(printf %04d $n).png" || echo "film: no picture $n" >> "$OUT/problems.txt"
    T 15 adb shell am broadcast -a app.truefind.android.FILM_NEXT -p $PKG > /dev/null 2>&1
    n=$((n+1))
  done
  echo "film: $n frames ($(date +%T))" >> "$OUT/start.txt"
  T 20 adb logcat -d -s TFDBG:I | grep -E "film frame|film end|preview open" > "$OUT/film/times.txt"
}
if [ "$SET" = gamesfab ]; then
  for k in animator_duration_scale transition_animation_scale window_animation_scale; do T 15 adb shell settings put global $k 0; done
  R="--es tf_preview home"; rshot g01-intro-0250 10 --es tf_open games-intro-250
  R="--es tf_preview home"; rshot g02-intro-1000 10 --es tf_open games-intro-1000
  R="--es tf_preview home"; rshot g03-intro-2700 10 --es tf_open games-intro-2700
  film
  alive && T 30 adb logcat -d > "$OUT/logcat-last.txt"
  exit 0
fi
# sizes (1 Dec 2026, professional): the main pages on a small phone (360 × 640 dp), with the phone's big text
# (font size 130 %) and on a large phone — nothing may be cut off or overlap
if [ "$SET" = sizes ]; then
  for cfg in "small 720x1280 320 1.0" "bigtext 1080x2400 420 1.3" "large 1440x3200 480 1.0"; do
    set -- $cfg; nm=$1
    alive || restart "sizes $nm" || break
    T 15 adb shell wm size $2; T 15 adb shell wm density $3; T 15 adb shell settings put system font_scale $4
    sleep 2
    R="--es tf_preview home"; rshot s-$nm-1-home 9
    R="--es tf_preview home"; rshot s-$nm-2-home-down 10 --es tf_open scroll2
    R="--es tf_preview explore"; rshot s-$nm-3-explore 12
    R="--es tf_preview recent"; rshot s-$nm-4-reconnect 8
    R="--es tf_preview profile"; rshot s-$nm-6-profile 9
    R="--es tf_preview profile"; rshot s-$nm-7-settings 9 --es tf_open settings=1
  done
  T 15 adb shell wm size reset; T 15 adb shell wm density reset; T 15 adb shell settings put system font_scale 1.0
  alive && T 30 adb logcat -d > "$OUT/logcat-last.txt"
  exit 0
fi
# ticketq: the ticket cards (owner, 3 Dec 2026): Home's Online and #New with the showcase people (every card a different
# style, all 27 of his saved styles), the rows slid sideways three cards at a time, the made-up people without the showcase,
# and Profile → Templates (the 10 premium tickets at 49 coins), the Buy sheet and the one in use
# stretchq (owner, 4 Dec 2026, FRND's rows and buttons): Online and #New slid to the end (the See more card), the
# end pulled and held (the stretch), and the first Online card's button held down (the press)
if [ "$SET" = stretchq ]; then
  R="--es tf_preview home --ez tf_showcase true"
  rshot s01-home 9
  rshot s02-see-more 10 --es tf_open seemore
  rshot s03-stretch 10 --es tf_open stretch
  rshot s04-press 10 --es tf_open press
  # a real finger: Online slid to its end, then pulled on past it (left), held — and at the start, pulled right
  DRAG="900 250 510" rshot s06-finger-end 10 --es tf_open seemore
  DRAG="150 800 510" rshot s07-finger-start 10 --es tf_open rows
  R="--es tf_preview home"
  rshot s05-see-more-demo 10 --es tf_open seemore
  alive && T 30 adb logcat -d > "$OUT/logcat-last.txt"
  exit 0
fi
if [ "$SET" = ticketq ]; then
  R="--es tf_preview home --ez tf_showcase true"
  rshot k01-home 9
  rshot k02-cards1 10 --es tf_open cards1
  rshot k03-cards2 10 --es tf_open cards2
  rshot k04-cards3 10 --es tf_open cards3
  rshot k05-cards4 10 --es tf_open cards4
  rshot k06-cards5 10 --es tf_open cards5
  rshot k07-cards6 10 --es tf_open cards6
  rshot k08-cards7 10 --es tf_open cards7
  R="--es tf_preview home"
  rshot k09-demo-people 10 --es tf_open cards1
  rshot k10-demo-girl 10 --es tf_open cards1 --ez tf_girl true
  R="--es tf_preview profile"
  rshot k11-templates 10 --es tf_open templates
  rshot k12-templates-down 10 --es tf_open templates2
  rshot k13-buy 10 --es tf_open tbuy
  rshot k14-in-use 10 --es tf_open tinuse
  alive && T 30 adb logcat -d > "$OUT/logcat-last.txt"
  exit 0
fi
# avbox (owner, 7 Dec 2026): two boxes in Profile's Photos line — Avatar and Templates; a real tap on each opens its page
if [ "$SET" = avbox ]; then
  R="--es tf_preview profile"
  rshot a01-profile 9
  rshot a02-profile-photos 9 --es tf_open mid
  # (7 Dec 2026, later) every photo place one size, three across: 1 photo (like the owner's own), none, all five
  rshot a07-one-photo 9 --es tf_open mid --ei tf_photos 1
  rshot a08-no-photo 9 --es tf_open mid --ei tf_photos 0
  rshot a09-five-photos 9 --es tf_open mid --ei tf_photos 5
  rshot a10-photos-sheet 10 --es tf_open photos
  rshot a03-tap-avatar 10 --es tf_open box-avatar
  rshot a04-tap-templates 10 --es tf_open box-templates
  rshot a06-profile-girl 9 --ez tf_girl true --es tf_open mid
  alive && T 30 adb logcat -d > "$OUT/logcat-last.txt"
  exit 0
fi
# reelq (owner, 8 Dec 2026): Profile's photos and reels like his Instagram screenshot — New (Photo / Reel), the grid /
# reels tabs, three across in tall 3:4 places edge to edge, no empty "+" places, no admin review; a reel full screen;
# at the end when the member joined and "© 2026 True Find. All rights reserved." — his own profile and a member's
if [ "$SET" = reelq ]; then
  R="--es tf_preview profile"
  rshot p01-grid 9 --es tf_open grid
  rshot p02-new 10 --es tf_open new
  rshot p03-five-and-five 9 --es tf_open grid --ei tf_photos 5 --ei tf_reels 5
  rshot p04-reels-tab 9 --es tf_open reels-tab --ei tf_reels 3
  rshot p05-nothing-yet 9 --es tf_open grid --ei tf_photos 0 --ei tf_reels 0
  rshot p06-reel 10 --es tf_open reel
  rshot p07-reel-going-up 9 --es tf_open reel-busy
  rshot p08-photo 10 --es tf_open viewer
  rshot p09-end 9 --es tf_open scroll
  rshot p10-member-grid 12 --es tf_open member-grid
  rshot p11-member-end 12 --es tf_open member-end
  rshot p12-girl 9 --ez tf_girl true --es tf_open grid
  alive && T 30 adb logcat -d > "$OUT/logcat-last.txt"
  exit 0
fi
# ringq (owner, 8 Dec 2026): Premium Profile Templates = photo rings (Bronze free, Silver 5, Gold 15, Crystal Glow 49):
# Home with the demo people (Aarav in Crystal Glow first; a girl's Home too), Home's made-up people (no ring bought:
# Bronze), the Templates shop like a game's (and 12 tiles on one screen), Crystal Glow's Buy sheet, Silver in use
if [ "$SET" = ringq ]; then
  R="--es tf_preview home --ez tf_showcase true"
  rshot r01-home 10
  rshot r02-home-girl 10 --ez tf_girl true
  R="--es tf_preview home"
  rshot r03-home-no-ring 10
  R="--es tf_preview profile"
  rshot r04-templates 10 --es tf_open templates
  rshot r05-templates-12 10 --es tf_open templates --ez tf_shop12 true
  rshot r06-crystal-sheet 10 --es tf_open tcrystal
  rshot r07-silver-in-use 10 --es tf_open tsilver-in-use
  alive && T 30 adb logcat -d > "$OUT/logcat-last.txt"
  exit 0
fi
# rmvid (owner, 8 Dec 2026): a video of Random match moving, with the phone's animations on
if [ "$SET" = rmvid ]; then
  R="--es tf_preview home --ez tf_showcase true"
  alive || restart rmvid
  anims 1
  T 30 adb shell am force-stop $PKG
  T 30 adb shell pm clear $PKG > /dev/null
  T 15 adb logcat -c
  T 90 adb shell am start -W -n $PKG/.MainActivity $R --es tf_open scroll3 >> "$OUT/start.txt" 2>&1
  rwait "preview open" 60; sleep 12
  T 60 adb shell screenrecord --time-limit 30 --bit-rate 6000000 --size 720x1600 /sdcard/rm.mp4
  sleep 2
  T 60 adb pull /sdcard/rm.mp4 "$OUT/random-match.mp4"
  T 20 adb exec-out screencap -p > "$OUT/after-video.png"
  exit 0
fi
# rmtop (owner, 8 Dec 2026): the bottom of Home — Random match's top (soft white → purple, rings fading out under
# the title, the circle a little lower), three moments of the pop-ups
if [ "$SET" = rmtop ]; then
  R="--es tf_preview home --ez tf_showcase true"
  rshot m01-random-match 12 --es tf_open scroll3
  rshot m02-random-match 15 --es tf_open scroll3
  rshot m03-random-match-girl 12 --es tf_open scroll3 --ez tf_girl true
  alive && T 30 adb logcat -d > "$OUT/logcat-last.txt"
  exit 0
fi
# myring (owner, 8 Dec 2026): my own bought ring round Home's top-left photo — Crystal Glow, Gold, none
if [ "$SET" = myring ]; then
  R="--es tf_preview home --ez tf_showcase true"
  rshot m01-home-my-crystal 10 --es tf_myring pr_crystal
  rshot m02-home-my-gold 10 --es tf_myring pr_gold
  rshot m03-home-no-ring 10
  alive && T 30 adb logcat -d > "$OUT/logcat-last.txt"
  exit 0
fi
# firering (owner, 8 Dec 2026, afternoon): Crystal Glow is now his blue fire ring (option B) — Home's cards, my Home
# photo, my Profile, the Templates page and another member's profile
if [ "$SET" = firering ]; then
  R="--es tf_preview home --ez tf_showcase true"
  rshot f01-home-cards 10
  rshot f02-home-my-fire 10 --es tf_myring pr_crystal
  R="--es tf_preview profile"
  rshot f03-profile-my-fire 9 --es tf_myring pr_crystal
  rshot f04-templates 10 --es tf_open templates --es tf_myring pr_crystal
  rshot f05-member-fire 10 --es tf_open member --es tf_memberring pr_crystal
  alive && T 30 adb logcat -d > "$OUT/logcat-last.txt"
  exit 0
fi
# ringall (owner, 8 Dec 2026): the ring I use shows everywhere — Home's top-left photo, my Profile's photo, the
# Templates page ("In use") — and another member's profile shows the ring they use
if [ "$SET" = ringall ]; then
  R="--es tf_preview home --ez tf_showcase true"
  rshot a01-home-my-silver 10 --es tf_myring pr_silver
  R="--es tf_preview profile"
  rshot a02-profile-my-silver 9 --es tf_myring pr_silver
  rshot a03-templates-silver 10 --es tf_open templates --es tf_myring pr_silver
  rshot a04-profile-my-crystal 9 --es tf_myring pr_crystal
  rshot a05-profile-no-ring 9
  rshot a06-member-gold 10 --es tf_open member --es tf_memberring pr_gold
  rshot a07-member-crystal 10 --es tf_open member --es tf_memberring pr_crystal
  alive && T 30 adb logcat -d > "$OUT/logcat-last.txt"
  exit 0
fi
# ringhome (owner, 8 Dec 2026): only Home's pictures of ringq (Aarav in Crystal Glow first) — a boy's and a girl's Home
if [ "$SET" = ringhome ]; then
  R="--es tf_preview home --ez tf_showcase true"
  rshot r01-home 10
  rshot r02-home-girl 10 --ez tf_girl true
  alive && T 30 adb logcat -d > "$OUT/logcat-last.txt"
  exit 0
fi
# followq (owner, 7 Dec 2026): a tap on Followers / Following opens the list on every profile — his own, another
# member's (with my own Follow buttons; me marked "You"), and a profile opened from a chat
if [ "$SET" = followq ]; then
  R="--es tf_preview profile"
  rshot f01-my-profile 9
  rshot f02-my-followers 9 --es tf_open people=followers
  rshot f03-member 10 --es tf_open member
  rshot f04-member-followers 12 --es tf_open member-followers
  rshot f05-member-following 12 --es tf_open member-following
  R="--es tf_preview chatroom --ez tf_premium true"
  rshot f06-chat-profile 10 --es tf_open profile
  alive && T 30 adb logcat -d > "$OUT/logcat-last.txt"
  exit 0
fi
# profq: the Instagram-style Profile (owner, 4 Dec 2026): his own page top to bottom, the camera's Photo / Avatar
# sheet, Settings with the moved options, the Followers list and another member's profile
if [ "$SET" = profq ]; then
  R="--es tf_preview profile"
  rshot q01-profile 9
  rshot q02-profile-mid 9 --es tf_open mid
  rshot q03-profile-end 9 --es tf_open scroll
  rshot q04-camera 9 --es tf_open avatar
  rshot q05-settings 9 --es tf_open settings=1
  rshot q06-followers 9 --es tf_open people=followers
  rshot q07-member 10 --es tf_open member
  rshot q08-member-nophoto 10 --es tf_open member-nophoto
  rshot q08b-member-following 12 --es tf_open member-following
  rshot q09-girl-profile 9 --ez tf_girl true
  rshot q10-settings-after-fast-scroll 12 --es tf_open stickbug
  R="--es tf_preview chatroom --ez tf_premium true"
  rshot q11-chat-profile 10 --es tf_open profile
  alive && T 30 adb logcat -d > "$OUT/logcat-last.txt"
  exit 0
fi
# webadmin (14 Dec 2026): the Control Center left the app for the website (truefindapp.com/admin) — the owner's own
# Settings (an admin account) without it, and the maintenance pill that now opens the website
if [ "$SET" = webadmin ]; then
  R="--es tf_preview profile --ez tf_admin_role true"
  rshot w01-admin-settings 9 --es tf_open settings=1
  R="--es tf_preview profile"
  rshot w02-member-settings 9 --es tf_open settings=1
  alive && T 30 adb logcat -d > "$OUT/logcat-last.txt"
  exit 0
fi
# showq: the owner's showcase profiles (Showcase) on Home, Reconnect and Weekly Top
if [ "$SET" = showq ]; then
  R="--es tf_preview home --ez tf_showcase true"
  rshot s01-home 9
  rshot s02-home-scroll1 10 --es tf_open scroll1
  rshot s03-weekly 10 --es tf_open all
  rshot s04-weekly-down 10 --es tf_open all2
  R="--es tf_preview recent --ez tf_showcase true"
  rshot s05-reconnect 9
  rshot s06-reconnect-down 9 --es tf_open scroll
  alive && T 30 adb logcat -d > "$OUT/logcat-last.txt"
  exit 0
fi
# homepol (owner, 5 Dec 2026): the Home polish — gold coins pill + bell, lower Audio Lounges with the listeners pill,
# the slim Daily strip, the lavender cards (rate pill, purple → pink ring, pill buttons), Random match (radar, switch),
# the Games button sliding away while scrolled, and the bar (Go Online mic, the open tab's dot)
if [ "$SET" = homepol ]; then
  R="--es tf_preview home --ez tf_showcase true"
  rshot hp00-share 9 --ez tf_daily_taken true
  rshot hp01-home 9
  rshot hp02-cards 10 --es tf_open cards1
  rshot hp03-scroll2 10 --es tf_open scroll2
  rshot hp04-end 10 --es tf_open scroll3
  rshot hp05-press 10 --es tf_open press
  R="--es tf_preview home"
  rshot hp06-demo 9
  rshot hp07-girl 9 --ez tf_girl true
  rshot hp08-girl-cards 10 --es tf_open cards1 --ez tf_girl true
  alive && T 30 adb logcat -d > "$OUT/logcat-last.txt"
  exit 0
fi
# pullq (owner, 7 Dec 2026): the refresh copied from the Claude app — Home pulled a little (faint arrow), pulled far
# enough (full arrow), let go (the turning arc); Call Back and Profile pulled far enough
if [ "$SET" = loaderq ]; then
  R="--es tf_loaders 1"
  rshot l01-loaders 1
  rshot l02-loaders 2
  exit 0
fi
if [ "$SET" = pullq ]; then
  R="--es tf_preview home"
  PULL="540 700 900" rshot q01-home-pull-little 9
  PULL="540 700 1250" rshot q02-home-pull-ready 9
  PULL="540 700 1250 up" rshot q03-home-refreshing 9
  R="--es tf_preview recent"
  PULL="540 700 1250" rshot q04-recent-pull 8
  R="--es tf_preview profile"
  PULL="540 900 1450" rshot q05-profile-pull 9
  PULL="540 800 1350" rshot q06-settings-pull 9 --es tf_open settings=1
  R="--es tf_preview goonline"
  PULL="540 900 1450" rshot q07-go-online-pull 10 --es tf_open off
  PULL="540 900 1450" rshot q08-go-online-history-pull 10 --es tf_open history
  alive && T 30 adb logcat -d > "$OUT/logcat-last.txt"
  exit 0
fi
# eight (owner, 12 Dec 2026): his eight asks — Reconnect one box, Go Online green, Live filters, New without Reel,
# Templates ring + price only (the ticket's tap shade and the buttons' no-vibration can't be seen in a still picture)
if [ "$SET" = eight ]; then
  R="--es tf_preview goonline"
  rshot e10-pressed-green 6 --es tf_open pressed
  rshot e11-offline 6 --es tf_open off
  rshot e12-finding 8 --es tf_open on
  alive && T 30 adb logcat -d > "$OUT/logcat-last.txt"
  exit 0
fi
# livedeck (owner, 22 Dec 2026): Home's three black Live cards — Talk, Dance, Singing in front, no one live, the row below
# scalelive (owner, 22 Dec 2026: "हैंग ना हो"): 24 rooms of each kind live, animations on, the Live cards pushed by a finger —
# the app's own work in each frame (framestats) in scale-*.txt
if [ "$SET" = scalelive ]; then
  R="--es tf_preview home --ez tf_live_home true --ez tf_live_crowd true"
  for k in window_animation_scale transition_animation_scale animator_duration_scale; do T 15 adb shell settings put global $k 1; done
  for n in 1 2 3; do
    rshot scale-$n 10
    alive || continue
    # left alone: the cards go round and the faces drift by themselves
    T 20 adb shell dumpsys gfxinfo $PKG reset > /dev/null
    for k in 1 2 3 4 5 6; do sleep 1.5; T 20 adb shell dumpsys gfxinfo $PKG framestats >> "$OUT/scale-rest.txt"; done
    for k in 1 2 3 4 5 6 7 8; do T 10 adb shell input swipe 860 1000 260 1000 160; sleep 0.9; T 20 adb shell dumpsys gfxinfo $PKG framestats >> "$OUT/scale-swipe.txt"; done
    for k in 1 2 3 4; do T 10 adb shell input swipe 860 1480 260 1480 160; sleep 0.9; T 20 adb shell dumpsys gfxinfo $PKG framestats >> "$OUT/scale-faces.txt"; done
    T 60 adb exec-out screencap -p > "$OUT/scale-end-$n.png"
    T 20 adb shell dumpsys meminfo $PKG | grep -E "Views:|TOTAL PSS|Graphics:|Native Heap:" >> "$OUT/scale-mem.txt"
    T 20 adb logcat -d -s TFDBG:I | grep "slow task" >> "$OUT/scale-slow.txt"
  done
  exit 0
fi
if [ "$SET" = livedeck ]; then
  R="--es tf_preview home --ez tf_live_home true"
  rshot k01-talk 9
  TAPTO="@1066 1000" rshot k02-dance 9
  TAPTO="@1066 1000|@1066 1000" rshot k03-singing 9
  DRAG="800 480 1000" rshot k06-finger 9
  R="--es tf_preview home"
  rshot k04-none-live 9
  rshot k05-lower 10 --es tf_open scroll2
  alive && T 30 adb logcat -d > "$OUT/logcat-last.txt"
  exit 0
fi
if [ "$SET" = homeq ]; then
  R="--es tf_preview home"
  rshot h01-home 9
  rshot h02-home-girl 9 --ez tf_girl true
  rshot h03-home-scroll1 10 --es tf_open scroll1
  rshot h04-home-scroll2 10 --es tf_open scroll2
  R="--es tf_preview profile"
  rshot p01-profile 9
  alive && T 30 adb logcat -d > "$OUT/logcat-last.txt"
  exit 0
fi
rshot r01-recent 8
# the list alone (no card): scrolled, empty, couldn't load, loading
rshot r12-recent-end 3 --es tf_open scroll
rshot r13-recent-empty 8 --es tf_scene empty
rshot r14-recent-error 8 --es tf_scene error
rshot r15-recent-loading 6 --es tf_scene skeleton
# which part of the small card the test phone can't draw (each one alone first)
rshot d01-picked-row 3 --es tf_open picked
rshot d02-sheet-only 3 --es tf_open sheetonly
rshot d03-card-plain 3 --es tf_open cardplain
rshot d04-card-ready 3 --es tf_open cardready
rshot r02-recent-card 3 --es tf_open card
rshot r03-recent-card-busy 3 --es tf_open cardbusy
rshot r16-recent-card-error 3 --es tf_open card --es tf_scene proferror
rshot r04-recent-full 4 --es tf_open full
rshot r05-recent-full-end 5 --es tf_open fullscroll
rshot r06-recent-photo 5 --es tf_open viewer
rshot r07-recent-coins 3 --es tf_open coins
rshot r08-recent-busy 3 --es tf_open busy --es tf_scene busy
rshot r09-recent-unfollow 4 --es tf_open unfollow
rshot r10-recent-follow-toast 2 --es tf_open follow
# the phone's Back: full profile → card → list; a message closes first
# (r17–r20, Back out of the old profile card, went on 23 Dec 2026: a tap opens the chat now; Back is tested by set "backtest")
alive && T 30 adb logcat -d > "$OUT/logcat-last.txt"
exit 0
fi
# the native Wallet (its own list of screens, from the Wallet work)
if [ "$SET" = wallet ]; then bash ci/wallet-screens.sh "$APK" "$OUT"; exit 0; fi
# only the Google Play payment pictures of the Wallet (25 Nov)
if [ "$SET" = walletplay ]; then ONLY=g bash ci/wallet-screens.sh "$APK" "$OUT"; exit 0; fi
if [ "$SET" = walletbot ]; then ONLY=01 bash ci/wallet-screens.sh "$APK" "$OUT"; exit 0; fi
# the native calls (their own list of screens, from the calls work)
if [ "$SET" = calls ]; then bash ci/calls-screens.sh "$APK" "$OUT"; exit $?; fi
if [ "$SET" = calls-outgoing ]; then ONLY=c10 bash ci/calls-screens.sh "$APK" "$OUT"; exit $?; fi
if [ "$SET" = call-outgoing-controls-check ]; then exec bash ci/call-outgoing-controls-check.sh "$APK" "$OUT"; fi
if [ "$SET" = call-connected-video ]; then ONLY=c50 bash ci/calls-screens.sh "$APK" "$OUT"; exit $?; fi
# only the microphone-off pictures of the calls (owner, 25 Nov)
if [ "$SET" = callmute ]; then ONLY=c22 bash ci/calls-screens.sh "$APK" "$OUT"; exit 0; fi
# the native Expert Talk, My Dashboard and Secret Dating Earning (their own list, from the expert-dash work)
if [ "$SET" = rules ]; then bash ci/rules-screens.sh "$APK" "$OUT"; exit 0; fi
if [ "$SET" = oc ]; then bash ci/oc-screens.sh "$APK" "$OUT"; exit 0; fi
# Exercise these suites with the same ANGLE renderer as the large-list audit.
# Require evidence of completion: adb can disconnect while a shell script still exits 0.
# one member signs out, another signs in while the app stays open (23 Dec 2026)
if [ "$SET" = switchacc ]; then bash ci/switch-account.sh "$APK" "$OUT"; exit $?; fi
# the opening screen, filmed (24 Dec 2026); open30: on Android 11, which has no start picture of its own
case "$SET" in scalehome30) bash ci/open-home.sh "$APK" "$OUT"; exit $? ;; esac
case "$SET" in scaleleak30) bash ci/open-leak.sh "$APK" "$OUT"; exit $? ;; esac
case "$SET" in scaleopen|scaleopen30) bash ci/open-check.sh "$APK" "$OUT"; exit $? ;; esac
case "$SET" in open|open30) bash ci/open-test.sh "$APK" "$OUT"; exit $? ;; esac
# the app icon and the notification mark on a phone (final logo, 23 Dec 2026)
if [ "$SET" = icon ]; then bash ci/icon-test.sh "$APK" "$OUT"; exit $?; fi
# Home on a severely hot phone (28 Dec 2026)
if [ "$SET" = heat ]; then bash ci/heat-test.sh "$APK" "$OUT"; exit $?; fi
if [ "$SET" = audit-recent-resume ]; then
  bash ci/fx-test.sh "$APK" "$OUT" 1 1 awayrecent
  exit $?
fi
if [ "$SET" = audit-resume ] || [ "$SET" = audit-frames ]; then
  if [ "$SET" = audit-resume ]; then
    bash ci/fx-test.sh "$APK" "$OUT" 1 1 awayhome
    for k in 0 1-a 1-b 2-a 2-b 3-a 3-b 4-a 4-b 5-a 5-b; do
      [ -s "$OUT/fx-away-$k.png" ] || { echo "Missing resume screenshot $k"; exit 1; }
    done
  else
    bash ci/fx-test.sh "$APK" "$OUT" 1 6
    grep -q "fx step done 6" "$OUT/fx-log.txt" || { echo "Transition sequence incomplete"; exit 1; }
  fi
  [ ! -s "$OUT/fx.crash.txt" ] && [ ! -s "$OUT/problems.txt" ] || exit 1
  exit 0
fi
if [ "$SET" = fx ]; then bash ci/fx-test.sh "$APK" "$OUT" 1 6; exit 0; fi
if [ "$SET" = fx2 ]; then bash ci/fx-test.sh "$APK" "$OUT" 7 11; exit 0; fi
if [ "$SET" = fx3 ]; then bash ci/fx-test.sh "$APK" "$OUT" 1 0 live; exit 0; fi
# the page moves with the round Games button (12–15 of the fx list) — the plain fx way
if [ "$SET" = gamesfx ]; then bash ci/fx-test.sh "$APK" "$OUT" 12 15; exit 0; fi
if [ "$SET" = barfx ]; then bash ci/fx-test.sh "$APK" "$OUT" 16 19; exit 0; fi
# barfx2 (owner, 3 Dec 2026, "heavy"): the bar slide on the standard curve, Live and Expert Talk kept ready, both ways
if [ "$SET" = barfx2 ]; then bash ci/fx-test.sh "$APK" "$OUT" 16 23; exit 0; fi
# barstress (owner, 3 Dec 2026, "no frame may ever stop"): real taps on the bar both ways and Backs, free-running, with each move's numbers
if [ "$SET" = barstress ]; then bash ci/fx-test.sh "$APK" "$OUT" 1 1 bar; exit 0; fi
# chatfx (owner, 8 Dec 2026: the chat stopped half way in when opened a second time): Reconnect ⇄ a chat, eight times
if [ "$SET" = chatfx ]; then bash ci/fx-test.sh "$APK" "$OUT" 1 1 chat; exit 0; fi
# audit (owner, 8 Dec 2026: "check the whole app, nothing may hang"): every page and action, every slow task named
if [ "$SET" = auditwalk ]; then bash ci/fx-test.sh "$APK" "$OUT" 1 1 auditwalk; exit 0; fi
if [ "$SET" = audit ]; then bash ci/fx-test.sh "$APK" "$OUT" 1 1 audit; exit 0; fi
# very busy Live rooms with made-up people (owner, 23 Dec 2026: does Live hang?)
if [ "$SET" = liveroom ]; then bash ci/fx-test.sh "$APK" "$OUT" 1 1 liveroom; exit 0; fi
# homeidle (owner, 10 Dec 2026): Home with people live, left alone 20 s, then scrolled — draw asks a second, report
if [ "$SET" = appwalk ]; then bash ci/fx-test.sh "$APK" "$OUT" 1 1 appwalk; exit 0; fi
if [ "$SET" = stall ]; then bash ci/fx-test.sh "$APK" "$OUT" 1 1 stall; exit 0; fi
if [ "$SET" = awayhome ]; then bash ci/fx-test.sh "$APK" "$OUT" 1 1 awayhome; exit 0; fi
if [ "$SET" = homeidle ]; then bash ci/fx-test.sh "$APK" "$OUT" 1 1 homeidle; exit 0; fi
# scale (owner, 8 Dec 2026: "5,000 / 10,000 / 50,000 / 1 lakh online — when does the app hang?"): the full lists a big crowd brings
if [ "$SET" = scale ]; then bash ci/fx-test.sh "$APK" "$OUT" 1 1 scale; exit 0; fi
# signed out ⇄ signed in against the real server (no account): the sign-in page, the app's own pages, signing out
if [ "$SET" = session ]; then bash ci/session-test.sh "$APK" "$OUT"; exit 0; fi
# the native sign-in pages (their own list of screens, from the Login work)
if [ "$SET" = login ]; then bash ci/login-screens.sh "$APK" "$OUT"; exit 0; fi
# the phone's Back on every page (1 Dec 2026)
if [ "$SET" = backtest ]; then bash ci/back-test.sh "$APK" "$OUT"; exit 0; fi
# Secret Dating map smoothness: frame times while dragging at four zooms (ci/mapperf.sh)
if [ "$SET" = mapperf ]; then bash ci/mapperf.sh "$APK" "$OUT"; exit 0; fi
# what each map layer costs to draw (ci/mapcost.sh)
if [ "$SET" = mapcost ]; then bash ci/mapcost.sh "$APK" "$OUT"; exit 0; fi
if [ "$SET" = home ]; then
# ── native Home, bottom bar, Profile (+ its pages and Settings screens), Edit your profile, Verification ──
P="--es tf_preview"
nshot() {
  local name="$1"; local wait="$2"; shift 2
  adb shell am force-stop $PKG
  adb shell pm clear $PKG > /dev/null
  sleep 1
  adb logcat -c
  echo "== $name" >> "$OUT/start.txt"
  adb shell am start -W -n $PKG/.MainActivity "$@" >> "$OUT/start.txt" 2>&1
  case "$*" in
    *tf_open*) waitlog "preview open" 60; sleep "$wait" ;;
    *) waitlog "frames so far" 60; sleep "$wait" ;;
  esac
  adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null 2>&1
  adb exec-out screencap -p > "$OUT/$name.png"
  adb logcat -d -s AndroidRuntime:E | grep -A40 "Process: $PKG" > "$OUT/$name.crash.txt"
  [ -s "$OUT/$name.crash.txt" ] || rm -f "$OUT/$name.crash.txt"
  { echo "== $name"; adb logcat -d -s TFDBG:I | grep TFDBG; } >> "$OUT/debug.txt"
  { echo "== $name"; adb logcat -d | grep -E "ActivityManager.*(Kill|kill|died|ANR|crash)|Fatal signal|lowmemorykiller|am_kill|DEBUG   :" | tail -15; } >> "$OUT/why.txt"
  { echo "== $name"; adb shell dumpsys gfxinfo $PKG | grep -E "Total frames|Janky|percentile|Number "; } >> "$OUT/frames.txt"
}
nshot h01-home 9 $P home
nshot h02-home-girl 9 $P home --ez tf_girl true
nshot h03-home-scroll1 10 $P home --es tf_open scroll1
nshot h04-home-scroll2 10 $P home --es tf_open scroll2
nshot h05-home-scroll3 10 $P home --es tf_open scroll3
nshot h06-home-daily 11 $P home --es tf_open daily
nshot h08-home-person 10 $P home --es tf_open person
nshot h09-home-all 10 $P home --es tf_open all
nshot h10-home-match 10 $P home --es tf_open match
nshot h11-home-dialog 10 $P home --es tf_open dialog
nshot h12-home-toast 2 $P home --es tf_open toast
nshot n01-nav-explore 7 $P nav-explore
nshot n02-nav-recent 7 $P nav-recent
nshot p01-profile 9 $P profile
nshot p02-profile-girl 9 $P profile --ez tf_girl true
nshot p03-profile-scroll 10 $P profile --es tf_open scroll
nshot p04-edit 9 $P profile --es tf_open edit=1
nshot p05-edit-state 10 $P profile --es tf_open edit=1,state
nshot p06-followers 9 $P profile --es tf_open people=followers
nshot p07-following 9 $P profile --es tf_open people=following
nshot p08-unfollow 10 $P profile --es tf_open people=following,unfollow
nshot p09-settings 9 $P profile --es tf_open settings=1
nshot p09b-settings-search 10 $P profile --es tf_open settings=1,find:coins
nshot p09c-settings-search-none 10 $P profile --es tf_open settings=1,find:zzz
# Settings search with the phone's own keyboard: tap the box, type a word, then tap the setting it found
search_typed() {
  local name=p09d-settings-search-typed box sx sy sb t
  adb shell am force-stop $PKG; adb shell pm clear $PKG > /dev/null; sleep 1; adb logcat -c
  echo "== $name" >> "$OUT/start.txt"
  adb shell am start -W -n $PKG/.MainActivity $P profile --es tf_open settings=1 >> "$OUT/start.txt" 2>&1
  waitlog "preview open" 60; sleep 9
  # where the box is: from the screen's own description; if that cannot be read, where it is on this test phone
  box=$(adb exec-out uiautomator dump /dev/tty 2>/dev/null | tr '>' '\n' | grep 'class="android.widget.EditText"' | grep -o 'bounds="\[[0-9]*,[0-9]*\]\[[0-9]*,[0-9]*\]"' | head -1 | grep -o '[0-9]*' | tr '\n' ' ')
  set -- $box
  if [ $# -eq 4 ]; then sx=$(( ($1 + $3) / 2 )); sy=$(( ($2 + $4) / 2 )); sb=$4; echo "  search box at $box" >> "$OUT/start.txt"
  else sx=540; sy=559; sb=622; echo "  search box: not read from the screen ($box), using $sx,$sy" >> "$OUT/start.txt"; fi
  kbd() { adb shell dumpsys input_method | grep -o "mInputShown=[a-z]*" | head -1; }
  adb shell input tap $sx $sy
  t=0; while [ $t -lt 30 ] && [ "$(kbd)" != "mInputShown=true" ]; do sleep 1; t=$((t+1)); done
  echo "  after the tap on the box: $(kbd) (waited $t s)" >> "$OUT/start.txt"
  sleep 2
  adb shell input text block; sleep 3
  adb exec-out screencap -p > "$OUT/$name.png"
  # the setting it found is the first row under the box (16 dp gap + half of a 56 dp row = 115 px here)
  adb shell input tap $sx $(( sb + 115 )); sleep 5
  echo "  after the tap on the found row: $(kbd)" >> "$OUT/start.txt"
  adb exec-out screencap -p > "$OUT/p09e-settings-search-open.png"
  adb logcat -d -s AndroidRuntime:E | grep -A40 "Process: $PKG" > "$OUT/$name.crash.txt"
  [ -s "$OUT/$name.crash.txt" ] || rm -f "$OUT/$name.crash.txt"
  { echo "== $name"; adb logcat -d -s TFDBG:I | grep TFDBG; } >> "$OUT/debug.txt"
}
search_typed
nshot p10-notifications 9 $P profile --es tf_open settings=notifications
nshot p11-apply-host 9 $P profile --es tf_open settings=apply
nshot p12-apply-form 10 $P profile --es tf_open settings=apply,form
nshot p13-apply-creator 9 $P profile --ez tf_girl true --es tf_open settings=apply
nshot p14-verification 9 $P profile --es tf_open settings=verification
nshot p15-memberships 9 $P profile --es tf_open settings=memberships
nshot p16-privacy 9 $P profile --es tf_open settings=privacy
nshot p17-blocked 9 $P profile --es tf_open settings=blocked
nshot p18-security 9 $P profile --es tf_open settings=security
nshot p19-refer 9 $P profile --es tf_open settings=refer
nshot p20-help 9 $P profile --es tf_open settings=help
nshot p21-help-new 10 $P profile --es tf_open settings=help,new
nshot p22-help-thread 10 $P profile --es tf_open settings=help,thread
nshot p23-avatar 10 $P profile --es tf_open avatar
nshot p24-bio 10 $P profile --es tf_open bio
nshot p25-interests 10 $P profile --es tf_open interests
nshot p26-viewer 10 $P profile --es tf_open viewer
nshot p27-logout 10 $P profile --es tf_open logout
nshot p28-delete 10 $P profile --es tf_open delete
nshot p29-toast 2 $P profile --es tf_open toast
# hold a photo: it shows big over the page (owner, 21 Nov) — the main photo, then the profile photo at the top
nshot p30-photo-hold 4 $P profile --es tf_open peek
nshot p31-photo-hold-top 4 $P profile --es tf_open peek-avatar
nshot b01-builder 9 $P builder
nshot b02-builder-error 10 $P builder --es tf_open error
nshot b03-builder-uploading 10 $P builder --es tf_open uploading
nshot v01-verify-girl 9 $P verify --ez tf_girl true
nshot v02-verify-boy 9 $P verify
nshot v03-verify-pending 10 $P verify --ez tf_girl true --es tf_open pending
fi
# like "shot … home", then taps and swipes on the screen ("x y" = a tap, "x1 y1 x2 y2" = a swipe; ';' between them), then the photo:
# checks that the buttons really answer a finger (the 1080 × 2400 test phone's own points)
tshot() {
  local name="$1" acts="$2" a; shift 2
  adb shell am force-stop $PKG
  adb shell pm clear $PKG > /dev/null
  sleep 1
  adb logcat -c
  echo "== $name" >> "$OUT/start.txt"
  adb shell am start -W -n $PKG/.MainActivity "$@" >> "$OUT/start.txt" 2>&1
  adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null 2>&1
  sleep 4; settle 60
  while IFS= read -r -d ';' a; do
    a=$(echo $a)
    [ -z "$a" ] && continue
    case "$(echo "$a" | wc -w)" in
      1) sleep "${a#w}" ;;                          # "w3": wait 3 s more
      2) adb shell input tap $a < /dev/null ;;      # (adb must not read the list of taps this loop is reading)
      4) adb shell input swipe $a 250 < /dev/null ;;
    esac
    sleep 2
  done <<< "$acts;"
  adb exec-out screencap -p > "$OUT/$name.png"
  adb logcat -d -s AndroidRuntime:E | grep -A40 "Process: $PKG" > "$OUT/$name.crash.txt"
  [ -s "$OUT/$name.crash.txt" ] || rm -f "$OUT/$name.crash.txt"
  { echo "== $name"; adb logcat -d -s TFDBG:I | grep TFDBG; } >> "$OUT/debug.txt"
}
if [ "$SET" = explore ]; then
# Explore alone (30 Nov, colour plate 28 "Night Sky"): the page with the bottom bar under it
shot 01-explore home --es tf_preview explore
# (28 Dec 2026) a face under the finger, after a swipe, and on a short narrow phone
( adb shell input swipe 850 1010 850 1010 1500 & ) ; sleep 1; adb exec-out screencap -p > "$OUT/02-pressed.png"; sleep 2
shot 03-explore home --es tf_preview explore
adb shell input swipe 540 1700 540 700 300; sleep 3; adb exec-out screencap -p > "$OUT/03-scrolled.png"
adb shell wm size 1080x1700; adb shell wm density 480 < /dev/null; sleep 4
shot 04-explore-short home --es tf_preview explore
adb shell wm size reset; adb shell wm density reset; sleep 3
fi
# the bottom bar (owner, 28 Dec 2026, his pick "D"): on Home, a boy's Explore, a girl's Explore (online: green dot), Open Chat,
# Reconnect with a count — then on a narrow phone (360 wide)
if [ "$SET" = barlook ]; then
shot b01-home home --es tf_preview home
shot b02-explore home --es tf_preview explore
shot b03-girl-online home --es tf_preview goonline --es tf_open on
shot b04-openchat home --es tf_preview oc
shot b05-reconnect home --es tf_preview nav-recent
shot b06-live home --es tf_preview nav-live
adb shell wm density 480 < /dev/null; sleep 4
shot b07-home-360 home --es tf_preview home
shot b08-openchat-360 home --es tf_preview oc
adb shell wm density reset < /dev/null; sleep 3
fi
# a girl's Explore: the Go Online page (owner, 2 Dec 2026) — online, offline, the 1st of the month's celebration, a new month,
# put offline after 3 missed calls, the Withdraw sheet, Gold Star; then the same page on a narrow phone (360 wide)
if [ "$SET" = goonline ]; then
shot g01-online home --es tf_preview goonline --es tf_open on
shot g02-offline home --es tf_preview goonline --es tf_open off
shot g02b-collected home --es tf_preview goonline --es tf_open collect
shot g03-celebration home --es tf_preview goonline --es tf_open party
shot g04-new-month home --es tf_preview goonline --es tf_open new
shot g05-auto-offline home --es tf_preview goonline --es tf_open auto
shot g06-withdraw home --es tf_preview goonline --es tf_open withdraw
shot g07-gold home --es tf_preview goonline --es tf_open gold
# History (owner, 7 Dec 2026): her earnings (TF Gems) and her withdrawals
shot g11-history home --es tf_preview goonline --es tf_open history
shot g12-history-tx home --es tf_preview goonline --es tf_open history-tx
adb shell wm density 480 < /dev/null; sleep 4
shot g08-online-360 home --es tf_preview goonline --es tf_open on
shot g09-offline-360 home --es tf_preview goonline --es tf_open off
shot g13-history-360 home --es tf_preview goonline --es tf_open history
adb shell wm density reset < /dev/null; sleep 3
shot g10-boy-explore home --es tf_preview explore
fi
# Only a Creator goes online (owner, 8 Dec 2026): Go Online asks a girl who is not a Creator for her Voice Check
if [ "$SET" = voicegate ]; then
shot v01-voice-needed home --es tf_preview goonline --es tf_open voice-ask
shot v02-voice-check home --es tf_preview goonline --es tf_open voice
shot v03-voice-pass home --es tf_preview goonline --es tf_open voice-pass
fi
# Launch fixes (15 Dec 2026): a Creator by voice verifies her face before she earns; the other launch screens
if [ "$SET" = launch ]; then
shot l01-face-ask home --es tf_preview goonline --es tf_open face-ask
shot l02-face-pending home --es tf_preview goonline --es tf_open face-pending
shot l03-face-rejected home --es tf_preview goonline --es tf_open face-rejected
shot l04-update-needed open --es tf_misc update
shot l05-battery-step open --es tf_misc notify-bg-battery
shot l06-video-safety-tip anim --es tf_call video-talkp --es tf_open safetytip
shot l08-sounds-settings home --es tf_preview profile --es tf_open settings=notifications
shot l09-safety-tips home --es tf_preview profile --es tf_open settings=security
fi
# Night Highlights call theme (owner, 11 Dec 2026): Random Match's "Finding someone for you…" over Home, and a
# Reconnect call that can't reach her ("is away · Connecting you to someone online…")
if [ "$SET" = nightm ]; then
shot n01-random-finding home --es tf_preview home --es tf_open match
shot n02-call-away anim --es tf_call away
anims 0
fi
# Go Online, direct connect (owner, 2 Dec 2026 evening): "Finding match…" (calls connect by themselves), the page offline,
# put offline after 2 short calls / 2 calls not connected, the one-time battery tip, a narrow phone; a boy's chat with
# his 2 free messages (before / after the automatic "Hi"), the call screen when a Reconnect call can't reach her
if [ "$SET" = direct ]; then
shot d01-finding anim --es tf_preview goonline --es tf_open on
anims 0
shot d02-offline-page home --es tf_preview goonline --es tf_open off
shot d03-short-calls home --es tf_preview goonline --es tf_open short
shot d04-not-connected home --es tf_preview goonline --es tf_open auto
shot d05-battery-tip home --es tf_preview goonline --es tf_open battery
shot d06-chat-2-free home --es tf_preview chatroom --es tf_chat m5
shot d07-chat-after-hi home --es tf_preview chatroom --es tf_chat m5 --es tf_open hi
shot d08-call-away anim --es tf_call away
anims 0
adb shell wm density 480 < /dev/null; sleep 4
shot d09-finding-360 anim --es tf_preview goonline --es tf_open on
anims 0
adb shell wm density reset < /dev/null; sleep 3
fi
# the boy pays for a girl's call back (owner, 2 Dec 2026): his incoming screen shows the price; the Reconnect chat's
# "Say hi" in a clear white card (readable from afar)
if [ "$SET" = boypays ]; then
shot p01-incoming-he-pays anim --es tf_call incoming-pay
shot p02-chat-say-hi home --es tf_preview chatroom --es tf_chat m5
shot p03-chat-say-hi-girl home --es tf_preview chatroom --es tf_chat m5 --ez tf_girl true
fi
# the Home card's two sizes (owner's second picture, 23 Nov): exactly the picture's (the page scrolls; the one in the app) · as
# tall as the first screen allows
if [ "$SET" = card ]; then
shot c02-exact-scrolled open --es tf_preview secret --ez tf_premium true --ez tf_cardfit false --es tf_open card
shot c03-fit-first home --es tf_preview secret --ez tf_premium true --ez tf_cardfit true
shot c04-exact-free home --es tf_preview secret --ez tf_cardfit false
shot c05-fit-free home --es tf_preview secret --ez tf_cardfit true
shot c06-exact-favorite open --es tf_preview secret --ez tf_premium true --ez tf_cardfit false --es tf_open favorite
fi
# narrower phones than the test phone (411 wide): 360 and 393 wide — the header's whole "TrueFind", the chips, the card (owner, 23 Nov:
# the name was cut on his phone)
if [ "$SET" = narrow ]; then
adb shell wm density 480 < /dev/null; sleep 4
shot n01-360-home home --es tf_preview secret --ez tf_premium true
shot n02-360-home-free home --es tf_preview secret
shot n03-360-card open --es tf_preview secret --ez tf_premium true --es tf_open card
shot n04-360-chats home --es tf_preview secret-chat --ez tf_premium true
shot n05-360-room home --es tf_preview chatroom --ez tf_premium true
shot n06-360-map home --es tf_preview secret-map --ez tf_premium true
shot n07-360-activity open --es tf_preview secret --ez tf_premium true --es tf_open activity
shot n08-360-profile open --es tf_preview secret --ez tf_premium true --es tf_open profile
shot n09-360-join home --es tf_preview secret --ez tf_notjoined true
adb shell wm density 440 < /dev/null; sleep 4
shot n11-393-home home --es tf_preview secret --ez tf_premium true
shot n12-393-home-free home --es tf_preview secret
shot n13-393-chats home --es tf_preview secret-chat --ez tf_premium true
shot n14-393-card open --es tf_preview secret --ez tf_premium true --es tf_open card
adb shell wm density 540 < /dev/null; sleep 4
shot n21-320-home home --es tf_preview secret --ez tf_premium true
adb shell wm density reset < /dev/null; sleep 3
fi
# My Profile's Settings → True Find's Settings (23 Nov night)
if [ "$SET" = mysettings ]; then
tshot s01-my-profile "w1" --es tf_preview secret --ez tf_premium true --es tf_open my
tshot s02-my-settings "886 246; w4" --es tf_preview secret --ez tf_premium true --es tf_open my
fi
if [ "$SET" = rosetap ]; then
# (the Home card is a little longer than the second picture's since 23 Nov evening — 1.8 × its width: its ✕ ♥ come up with a small
#  scroll, so those taps start from "tf_open card", the page scrolled until the card's top shows)
tshot t01-tap-heart "672 1720" --es tf_preview secret --ez tf_premium true --es tf_open card
tshot t02-tap-skip "409 1720" --es tf_preview secret --ez tf_premium true --es tf_open card
tshot t03-swipe-left "850 1270 250 1270" --es tf_preview secret --ez tf_premium true
tshot t04-swipe-right "850 1270 250 1270; 250 1270 850 1270" --es tf_preview secret --ez tf_premium true
tshot t05-side-card-next "1012 1500" --es tf_preview secret --ez tf_premium true
tshot t06-tap-card "540 1150" --es tf_preview secret --ez tf_premium true
tshot t07-chip-nearby "540 746" --es tf_preview secret --ez tf_premium true
tshot t08-like-then-favorite "672 1720; 540 700 540 2000; 880 746" --es tf_preview secret --ez tf_premium true --es tf_open card
tshot t09-chats-unread-tab "600 457" --es tf_preview secret-chat --ez tf_premium true
tshot t10-chats-search-btn "982 212" --es tf_preview secret-chat --ez tf_premium true
tshot t11-room-emoji "823 2236; 102 2085; 322 2085" --es tf_preview chatroom --ez tf_premium true
tshot t12-room-gift "100 2236" --es tf_preview chatroom --ez tf_premium true
tshot t13-scroll-page "540 1900 540 900" --es tf_preview secret --ez tf_premium true
tshot t14-bar-over-card "701 2224" --es tf_preview secret --ez tf_premium true
tshot t15-free-heart "672 1720" --es tf_preview secret --es tf_open card
tshot t16-free-skip "409 1720" --es tf_preview secret --es tf_open card
tshot t17-small-scroll "540 1700 540 1450" --es tf_preview secret --ez tf_premium true
# 23 Nov evening: a chat row opens the chat wherever it is tapped (photo · name), a demo row a demo chat; "Your Story" adds a story; the bell
tshot t18-chat-photo-opens-chat "148 650" --es tf_preview secret-chat --ez tf_premium true
tshot t19-chat-name-opens-chat "580 880" --es tf_preview secret-chat --ez tf_premium true
tshot t20-demo-chat-photo "148 1804" --es tf_preview secret-chat --ez tf_premium true
tshot t21-demo-chat-name "480 2036" --es tf_preview secret-chat --ez tf_premium true
tshot t22-demo-chat-free "148 1998" --es tf_preview secret-chat
tshot t23-your-story-adds "137 499" --es tf_preview secret --ez tf_premium true
tshot t24-bell "670 216" --es tf_preview secret --ez tf_premium true
tshot t25-story-opens "325 499" --es tf_preview secret --ez tf_premium true
# stories as on Instagram (23 Nov evening): tap on → the next person, swipe left → the next person, swipe down → closed, the logo's heart
tshot t26-story-tap-next "325 499; 900 1300" --es tf_preview secret --ez tf_premium true
tshot t27-story-tap-back "325 499; 900 1300; 120 1300" --es tf_preview secret --ez tf_premium true
tshot t28-story-swipe-next "325 499; 950 1300 150 1300" --es tf_preview secret --ez tf_premium true
tshot t29-story-swipe-down "325 499; 540 800 540 1900" --es tf_preview secret --ez tf_premium true
tshot t30-side-card-back "68 1500" --es tf_preview secret --ez tf_premium true
# 23 Nov night: Settings from My Profile (True Find's own), the map page scrolled (no fade over its foot), the chat list scrolled
tshot t31-my-settings "886 246; w4" --es tf_preview secret --ez tf_premium true --es tf_open my
tshot t32-map-scrolled "540 1900 540 700" --es tf_preview secret-map --ez tf_premium true
tshot t33-chats-scrolled "540 1900 540 900" --es tf_preview secret-chat --ez tf_premium true
tshot t34-home-scrolled "540 1900 540 1300" --es tf_preview secret --ez tf_premium true
fi
# 24 Nov: all of India on the map — capitals (stars), every state, ~7,100 towns, district lines — at each zoom
if [ "$SET" = india ]; then
shot m01-page-india open --es tf_preview secret-map --ez tf_premium true --es tf_open india
shot m02-page-city open --es tf_preview secret-map --ez tf_premium true --es tf_open india-city
shot m03-full-india open --es tf_preview secret-map --ez tf_premium true --es tf_open full-india
shot m04-full-north open --es tf_preview secret-map --ez tf_premium true --es tf_open full-north
shot m05-full-up open --es tf_preview secret-map --ez tf_premium true --es tf_open full-up
shot m06-full-close open --es tf_preview secret-map --ez tf_premium true --es tf_open full-close
shot m07-full-ne open --es tf_preview secret-map --ez tf_premium true --es tf_open full-ne
shot m08-full-south open --es tf_preview secret-map --ez tf_premium true --es tf_open full-south
shot m10-map-default home --es tf_preview secret-map --ez tf_premium true
fi
if [ "$SET" = rose ]; then
shot r01-home home --es tf_preview secret --ez tf_premium true
shot r02-home-free home --es tf_preview secret
shot r03-home-end open --es tf_preview secret --ez tf_premium true --es tf_open scroll
shot r07-profile open --es tf_preview secret --ez tf_premium true --es tf_open profile
shot r08-my open --es tf_preview secret --ez tf_premium true --es tf_open my
shot r10-request open --es tf_preview secret --ez tf_premium true --es tf_open request
shot r11-premium open --es tf_preview secret --es tf_open premium
shot r12-chats home --es tf_preview secret-chat --ez tf_premium true
shot r13-chats-unread open --es tf_preview secret-chat --ez tf_premium true --es tf_open unread
shot r14-room home --es tf_preview chatroom --ez tf_premium true
shot r15-room-gifs open --es tf_preview chatroom --ez tf_premium true --es tf_open gif
shot r16-room-emoji open --es tf_preview chatroom --ez tf_premium true --es tf_open emoji
shot r17-room-menu open --es tf_preview chatroom --ez tf_premium true --es tf_open menu
shot r18-room-profile open --es tf_preview chatroom --ez tf_premium true --es tf_open profile
shot r19-map home --es tf_preview secret-map --ez tf_premium true
shot r20-join home --es tf_preview secret --ez tf_notjoined true
shot r21-room-truefind home --es tf_preview chatroom --ez tf_premium true --ez tf_tfchat true
shot r22-chats-search open --es tf_preview secret-chat --ez tf_premium true --es tf_open search
shot r23-chats-free home --es tf_preview secret-chat
# 23 Nov evening: demo people's stories and chats (testing only)
shot r24-demo-profile open --es tf_preview secret --ez tf_premium true --es tf_open demo-profile
shot r24b-demo-profile-new open --es tf_preview secret --ez tf_premium true --es tf_open demo-profile-new
shot r25-demo-request-chat open --es tf_preview secret --ez tf_premium true --es tf_open demo-request
shot r26-demo-request-new open --es tf_preview secret --ez tf_premium true --es tf_open demo-request-new
shot r27-demo-request-free open --es tf_preview secret --es tf_open demo-request-new
shot r28-demo-chat-said open --es tf_preview chatroom --ez tf_premium true --es tf_chat demo-chat-1 --es tf_open say
shot r29-demo-chat-gift quick --es tf_preview chatroom --ez tf_premium true --es tf_chat demo-chat-1 --es tf_open saygif
shot r30-demo-chat-profile open --es tf_preview chatroom --ez tf_premium true --es tf_chat demo-chat-2 --es tf_open profile
shot r33-demo-chat-list open --es tf_preview secret-chat --ez tf_premium true --es tf_open scroll
fi
if [ "$SET" = sd ]; then
shot 01-explore home --es tf_preview explore
shot 02-secret-free home --es tf_preview secret
shot 03-secret-premium home --es tf_preview secret --ez tf_premium true
shot 03b-secret-join home --es tf_preview secret --ez tf_notjoined true   # not a member yet: the Join card
shot 04-secret-scroll-mid open --es tf_preview secret --ez tf_premium true --es tf_open scrollmid
shot 05-secret-scroll-end open --es tf_preview secret --es tf_open scroll
shot 06-profile open --es tf_preview secret --ez tf_premium true --es tf_open profile
shot 07-profile-free open --es tf_preview secret --es tf_open profile
shot 08-request open --es tf_preview secret --ez tf_premium true --es tf_open request
shot 09-premium open --es tf_preview secret --es tf_open premium
shot 10-need open --es tf_preview secret --es tf_open need
shot 11-verify open --es tf_preview secret --ez tf_girl true --es tf_open verify
shot 13-my-profile open --es tf_preview secret --ez tf_premium true --es tf_open my
shot 14-my-edit open --es tf_preview secret --es tf_open myedit
shot 16-toast quick --es tf_preview secret --ez tf_premium true --es tf_open toast
shot 17-girl-home home --es tf_preview secret --ez tf_girl true
shot 18-pop quick --es tf_preview secret --ez tf_premium true --es tf_open pop
shot 21-profile-end open --es tf_preview secret --ez tf_premium true --es tf_open profileend
fi
# Reconnect (26 Nov: Secret Dating renamed; Discover, likes, Liked you / Matches, Favorite and Stories taken out):
# Home (Notifications · Private by Design), the Join card, a profile, the sheets, the map, the chats and one chat
if [ "$SET" = reconnect ]; then
shot rc01-home-free home --es tf_preview secret
shot rc02-home-premium home --es tf_preview secret --ez tf_premium true
shot rc03-home-end open --es tf_preview secret --ez tf_premium true --es tf_open scroll
shot rc04-join home --es tf_preview secret --ez tf_notjoined true
shot rc05-girl-home home --es tf_preview secret --ez tf_girl true
shot rc06-profile open --es tf_preview secret --ez tf_premium true --es tf_open profile
shot rc07-profile-end open --es tf_preview secret --ez tf_premium true --es tf_open profileend
shot rc08-request open --es tf_preview secret --ez tf_premium true --es tf_open request
shot rc09-premium open --es tf_preview secret --es tf_open premium
shot rc10-verify open --es tf_preview secret --ez tf_girl true --es tf_open verify
shot rc11-my-profile open --es tf_preview secret --ez tf_premium true --es tf_open my
shot rc12-pop quick --es tf_preview secret --ez tf_premium true --es tf_open pop
shot rc13-map home --es tf_preview secret-map --ez tf_premium true
shot rc14-chats home --es tf_preview secret-chat --ez tf_premium true
shot rc15-chats-free home --es tf_preview secret-chat
shot rc16-room home --es tf_preview chatroom --ez tf_premium true
shot rc17-room-menu open --es tf_preview chatroom --ez tf_premium true --es tf_open menu
shot rc18-room-profile open --es tf_preview chatroom --ez tf_premium true --es tf_open profile
fi
if [ "$SET" = chat ] || [ "$SET" = all ]; then
# Online Map (/dating)
shot 30-map home --es tf_preview secret-map --ez tf_premium true
shot 31-map-free home --es tf_preview secret-map
shot 32-map-full open --es tf_preview secret-map --ez tf_premium true --es tf_open full
shot 33-map-everyone open --es tf_preview secret-map --ez tf_premium true --es tf_open all
shot 34-map-online open --es tf_preview secret-map --ez tf_premium true --es tf_open online
shot 35-map-end open --es tf_preview secret-map --ez tf_premium true --es tf_open scroll
shot 38-map-near open --es tf_preview secret-map --ez tf_premium true --es tf_open near
# closer in (names never on top of each other or of a person; pins split up as you zoom)
shot 39a-map-zoom-north open --es tf_preview secret-map --ez tf_premium true --es tf_open zoom-north
shot 39b-map-zoom-haryana open --es tf_preview secret-map --ez tf_premium true --es tf_open zoom-haryana
shot 39c-map-zoom-delhi open --es tf_preview secret-map --ez tf_premium true --es tf_open zoom-delhi
shot 39d-map-zoom-south open --es tf_preview secret-map --ez tf_premium true --es tf_open zoom-south
shot 36-map-moving anim --es tf_preview secret-map --ez tf_premium true
shot 37-map-strong-phone anim --es tf_preview secret-map --ez tf_premium true --es tf_lite 0
# Chats (/secret-app?tab=chat)
shot 40-chats home --es tf_preview secret-chat --ez tf_premium true
shot 41-chats-free home --es tf_preview secret-chat
shot 42-chats-empty home --es tf_preview secret-chat --ez tf_premium true --ez tf_nochats true
shot 43-chat-row-opens-chat open --es tf_preview secret-chat --ez tf_premium true --es tf_open chatrow
# one chat (/chat/:id)
shot 50-room home --es tf_preview chatroom --ez tf_premium true
shot 51-room-gifs open --es tf_preview chatroom --ez tf_premium true --es tf_open gif
# the list rebuilt by a server answer: already at the end in the next frame (owner, 8 Dec 2026)
shot 59-room-rebuild open --es tf_preview chatroom --ez tf_premium true --es tf_open rebuild
shot 52-room-gifs-premium open --es tf_preview chatroom --ez tf_premium true --es tf_open gifpremium
shot 53-room-gift open --es tf_preview chatroom --ez tf_premium true --es tf_open gift
shot 54-room-gift-low open --es tf_preview chatroom --ez tf_premium true --es tf_open giftlow
shot 55-room-menu open --es tf_preview chatroom --ez tf_premium true --es tf_open menu
shot 56-room-report open --es tf_preview chatroom --ez tf_premium true --es tf_open report
shot 57-room-held open --es tf_preview chatroom --ez tf_premium true --es tf_open held
shot 58-room-profile open --es tf_preview chatroom --ez tf_premium true --es tf_open profile
shot 59-room-block open --es tf_preview chatroom --ez tf_premium true --es tf_open block
shot 60-room-blocked open --es tf_preview chatroom --ez tf_premium true --es tf_open blocked
shot 61-room-typing open --es tf_preview chatroom --ez tf_premium true --es tf_open typing
shot 62-room-short home --es tf_preview chatroom --ez tf_premium true --es tf_chat m5
shot 63-room-gift-sent animopen --es tf_preview chatroom --ez tf_premium true --es tf_chat m2 --es tf_open sendgif
# (64, the GIF tray with animations on, is out: the light that crosses the wallet ticket's coin stops the test phone's
# software GPU as its picture is taken — tried part by part, 23 Dec 2026; the same ticket is on every page of real phones)
shot 65-room-toast quick --es tf_preview chatroom --ez tf_premium true --es tf_open toast
shot 67-room-not-found open --es tf_preview chatroom --ez tf_premium true --es tf_chat zz --es tf_open error
fi
adb logcat -d > "$OUT/logcat-last.txt"
ls -la "$OUT"
