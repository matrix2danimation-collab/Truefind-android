#!/usr/bin/env bash
set -euo pipefail
apk="$1"; out="$2"; pkg=app.truefind.android
mkdir -p "$out"
adb install -r "$apk"
adb shell settings put global hide_error_dialogs 1
adb shell settings put system screen_off_timeout 600000
adb shell pm grant "$pkg" android.permission.RECORD_AUDIO
adb shell pm grant "$pkg" android.permission.CAMERA
adb shell wm size 720x1600
adb shell wm density 360
trap 'adb shell wm size reset; adb shell wm density reset' EXIT
dump() {
  adb shell uiautomator dump /sdcard/tf-check.xml >/dev/null
  adb exec-out cat /sdcard/tf-check.xml > "$out/ui.xml"
}
query() {
  python3 - "$out/ui.xml" "$@" <<'PY'
import re,sys,xml.etree.ElementTree as ET
f,op,*args=sys.argv[1:]
nodes=[n for n in ET.parse(f).iter("node") if n.get("package")=="app.truefind.android"]
def get(label):
    return next((n for n in nodes if n.get("content-desc")==label),None)
def box(n):
    return [int(x) for x in re.findall(r"\d+",n.get("bounds"))]
if op=="tap":
    n=get(args[0])
    assert n is not None and n.get("enabled")=="true" and n.get("clickable")=="true", args
    x,y,X,Y=box(n)
    print((x+X)//2,(y+Y)//2)
elif op=="present":
    assert get(args[0]) is not None, args
elif op=="gone":
    assert get(args[0]) is None, args
elif op=="layout":
    width=max(box(n)[2] for n in nodes)
    height=max(box(n)[3] for n in nodes)
    assert width==720 and height>1300,(width,height)
    assert any(n.get("text")==args[0] for n in nodes),args[0]
    assert any(n.get("text")=="Ringing…" for n in nodes)
    prev=0
    for label in args[1:]:
        n=get(label)
        assert n is not None,label
        x,y,X,Y=box(n)
        assert 0<=prev<=x<X<=width and height*.75<y<Y<=height,(label,box(n))
        assert n.get("enabled")==("false" if label=="Video available after answer" else "true"),label
        prev=X
PY
}
tap() {
  local xy
  xy=$(query tap "$1")
  adb shell input tap $xy
  dump
}
for type in voice video; do
  for iteration in 1 2; do
    adb shell am force-stop "$pkg"
    adb shell am start -W -n "$pkg/.MainActivity" --es tf_call "ringing-$type" >/dev/null
    sleep 5
    dump
    if [ "$type" = video ]; then
      query layout "Video call" "Mute" "Turn camera off" "End Call" "Speaker"
    else
      query layout "Voice chat" "Mute" "Video available after answer" "End Call" "Speaker"
    fi
    tap "Mute"; query present "Unmute"
    tap "Speaker"; query present "Speaker on"
    if [ "$type" = video ]; then
      tap "Turn camera off"; query present "Turn camera on"
      adb exec-out screencap -p > "$out/narrow-outgoing-video-camera-off.png"
      tap "Turn camera on"; query present "Turn camera off"
    else
      adb exec-out screencap -p > "$out/narrow-outgoing-audio-mute-speaker.png"
    fi
    tap "Unmute"; query present "Mute"
    tap "Speaker on"; query present "Speaker"
    tap "End Call"; query gone "End Call"
    echo "PASS: $type iteration $iteration: narrow layout, toggles, local cancel"
  done
done
