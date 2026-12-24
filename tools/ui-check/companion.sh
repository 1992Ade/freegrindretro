#!/bin/bash
# The FCM companion with the app: does it start on this Android, does Google give it an address?
set -x
mkdir -p shots; P=app.freegrindretro; C=$P.fcm; API=$(adb shell getprop ro.build.version.sdk | tr -d '\r'); O=shots/fcm-$API.txt
adb root; sleep 3; adb wait-for-device
for a in fcm.apk app.apk; do for i in 1 2 3 4 5; do adb install -r $a && break; sleep 8; done; done
for x in POST_NOTIFICATIONS ACCESS_FINE_LOCATION ACCESS_COARSE_LOCATION; do adb shell pm grant $P android.permission.$x; done
adb shell am start -W -n $P/.HomeActivity; sleep 8; adb shell am force-stop $P
F=/data/data/$P/shared_prefs/fg.xml
U=$(adb shell ls -l /data/data/$P | grep shared_prefs | grep -o 'u0_a[0-9]*' | head -1)
echo "<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name=\"fg.notify.method\">fcm</string><string name=\"fg.manual.geohash\">u09tvw0f6szy</string></map>" > fg.xml
adb push fg.xml $F; adb shell chown $U:$U $F; adb shell chmod 660 $F; adb shell restorecon -R /data/data/$P/shared_prefs
adb logcat -c
adb shell am start -W -n $P/.HomeActivity
for i in $(seq 12); do sleep 5; adb shell cat $F > now.xml; grep -q 'fcm.state">\(ready\|error\)' now.xml && break; done
{ echo "API $API"; grep -o 'fg.fcm.state">[^<]*' now.xml; grep -q 'fg.fcm.token"' now.xml && echo "address received"; adb shell dumpsys package com.google.android.gms | grep -m1 versionName; adb logcat -d | grep -i "OpenGrindFcm\|FirebaseMessaging\|FirebaseInst\|FirebaseApp\|FATAL\|AndroidRuntime" | head -40; } > $O
adb exec-out screencap -p > shots/fcm-$API.png; cat $O
true
