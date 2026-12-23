#!/usr/bin/env bash
# The app icon and the small notification mark on a phone (final logo, 23 Dec 2026): among the phone's apps, on the phone's
# start picture, on the app's page in Settings, and in the status bar and the notification list.
# Kept beside the other pictures: icon-apps.png, icon-start-1/2.png, icon-settings.png, icon-note.png
APK="$1"; OUT="$2"; PKG=app.truefind.android
mkdir -p "$OUT"
ADB="$(command -v adb)"; adb() { timeout 120 "$ADB" "$@"; }
adb root > /dev/null 2>&1; sleep 4; timeout 60 "$ADB" wait-for-device
timeout 240 "$ADB" install -r "$APK" > /dev/null || exit 1
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS > /dev/null 2>&1
adb shell settings put system screen_off_timeout 600000
shot() { adb exec-out screencap -p > "$OUT/$1.png"; }
adb shell input keyevent KEYCODE_WAKEUP; adb shell wm dismiss-keyguard > /dev/null 2>&1
# among the phone's apps
adb shell input keyevent KEYCODE_HOME; sleep 4
adb shell input swipe 540 2000 540 500 250; sleep 4; shot icon-apps
# the phone's own start picture (Android 12+ shows the icon on it)
adb shell input keyevent KEYCODE_HOME; sleep 2; adb shell am force-stop $PKG; sleep 1
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 > /dev/null 2>&1 &
sleep 0.5; shot icon-start-1; shot icon-start-2; wait; sleep 14; shot icon-first-page
# the app's page in Settings
adb shell am start -a android.settings.APPLICATION_DETAILS_SETTINGS -d package:$PKG > /dev/null 2>&1; sleep 6; shot icon-settings
# a message notification, handed over the way Google Play services does it (as in push-test.sh)
adb shell input keyevent KEYCODE_HOME; sleep 2
adb shell "am broadcast -n $PKG/com.google.firebase.iid.FirebaseInstanceIdReceiver -a com.google.android.c2dm.intent.RECEIVE -c $PKG --es from 923989420150 --es google.message_id m1$RANDOM --es google.delivered_priority high --es google.original_priority high --es t msg --es title 'New message' --es body 'Someone sent you a message' --es tag m-icon --es url /chats" > "$OUT/icon-broadcast.txt" 2>&1
sleep 9; shot icon-status-bar
adb shell cmd statusbar expand-notifications; sleep 3; shot icon-note
adb shell cmd statusbar collapse; adb logcat -d -b crash > "$OUT/crash-log.txt" 2>&1
exit 0
