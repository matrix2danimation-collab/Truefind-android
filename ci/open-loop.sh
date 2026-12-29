#!/usr/bin/env bash
# The Home button pressed while the opening moves, then back into the app — again and again (29 Dec 2026: once the purple page
# stayed). After each return the screen is looked at; where it is still purple, everything about its windows is written down.
APK="$1"; OUT="$2"; KIND="${3:-}"; PKG=app.truefind.android; mkdir -p "$OUT"; L="$OUT/loop-log.txt"
ADB="$(command -v adb)"; adb() { timeout 120 "$ADB" "$@"; }
timeout 240 "$ADB" install -r "$APK" > /dev/null; adb root > /dev/null 2>&1; sleep 4; adb wait-for-device
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS > /dev/null 2>&1
adb shell settings put system screen_off_timeout 1800000; adb shell settings put global hide_error_dialogs 1
adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard > /dev/null 2>&1
for a in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $a 1; done
START="am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n $PKG/.MainActivity"
# control: the very same without any opening (a test word in the start switches it off)
[ "$KIND" = control ] && START="$START --es tf_none 1"
adb shell $START > /dev/null; sleep 15
purple() { python3 - "$1" <<'P'
import sys
d=open(sys.argv[1],'rb').read(); w=int.from_bytes(d[0:4],'little'); h=int.from_bytes(d[4:8],'little'); o=len(d)-w*h*4+(int(h*.75)*w+6)*4
r,g,b=d[o:o+3]; sys.exit(0 if (max(r,g,b)<40 or (b>180 and g<120)) else 1)
P
}
bad=0
for n in $(seq 1 40); do
  W=$(python3 -c "print([.25,.35,.45,.5,.55,.65,.45,.5,.8,1.3,2.2][$n%11])")
  adb shell am force-stop $PKG; sleep 1; adb logcat -c
  adb shell "$START; sleep $W; input keyevent KEYCODE_HOME" > /dev/null; sleep $(python3 -c "print([1.5,.2,.2,.2,.5][$n%5])"); adb shell "$START" > /dev/null; sleep 4
  # not over it yet: what does the app wait for?
  if ! adb logcat -d -s TFDBG:I | grep -q "made anew"; then P=$(adb shell pidof $PKG | tr -d '\r'); echo "-- $n: waiting, pid $P" >> "$L"; adb shell "debuggerd -b $P" > /tmp/bt.txt 2>&1
    python3 - /tmp/bt.txt >> "$L" <<'P'
import sys,re
t=open(sys.argv[1],errors='replace').read()
for b in re.split(r'\n(?=")',t):
    h=b.split('\n')[0]
    if re.match(r'"(d\.android|app\.truefind|\.truefind|RenderThread|tf-opening|hwuiTask|main)',h) or 'sysTid=' in h and 'truefind' in h: print('\n'.join(l[:170] for l in b.split('\n')[:34]))
P
  fi; sleep 5
  adb exec-out screencap > /tmp/s.raw
  if purple /tmp/s.raw; then sleep 5; adb exec-out screencap > /tmp/s.raw; fi
  if purple /tmp/s.raw; then bad=$((bad+1)); echo "== $n after $W s, round $((n%5)): STUCK" >> "$L"; adb exec-out screencap -p > "$OUT/stuck-$n.png"
    for q in 10 25; do sleep $q; adb exec-out screencap > /tmp/s2.raw; if purple /tmp/s2.raw; then echo "   after another $q s: still" >> "$L"; else echo "   after another $q s: the page is there" >> "$L"; break; fi; done
    adb logcat -d | grep -E "TFDBG|SurfaceView|ViewRoot|ActivityThread|ActivityTaskManager|WindowManager" | grep -v "boot page" | tail -70 >> "$L"; adb shell dumpsys activity top | grep -E "OpeningView|SurfaceView|mResumed|DecorView" >> "$L"; adb shell dumpsys SurfaceFlinger --list | grep -i -E "truefind|surfaceview" >> "$L"
  else echo "== $n after $W s: fine | $(adb logcat -d -s TFDBG:I | grep -oE "opening[: ].*" | cut -c1-60 | tr '\n' ';')" >> "$L"; fi
done
echo "stuck: $bad of 40" | tee -a "$L"; adb logcat -d -b crash > "$OUT/crash-log.txt" 2>&1
