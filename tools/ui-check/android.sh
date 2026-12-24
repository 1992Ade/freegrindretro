#!/bin/bash
# Every screen of the Android app with invented data.
set -x
mkdir -p shots; P=app.freegrindretro
adb root; sleep 3; adb wait-for-device
adb shell settings put global window_animation_scale 0; adb shell settings put global transition_animation_scale 0; adb shell settings put global animator_duration_scale 0
adb shell settings put system time_12_24 24
for i in 1 2 3 4 5 6; do sleep 8; adb install -r -g "$1" && break; done
adb shell am force-stop com.google.android.googlequicksearchbox
cat > prefs.xml <<X
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map><string name="fg.manual.geohash">u09tvw0f6szy</string><string name="fg.manual.name">Paris</string><int name="fg.tab" value="0"/></map>
X
shot() { sleep "${2:-2}"; adb exec-out screencap -p > "shots/$1.png"; }
go() { adb shell "am start -W -n $P/.$1 ${2:-}" | grep -i error; }
swipe() { for i in $(seq "$1"); do adb shell input swipe 560 1500 560 500 250; done; }
pull() { for i in $(seq "$1"); do adb shell input swipe 560 1500 560 1100 900; done; }
adb logcat -c
go HomeActivity; sleep 6
adb shell am force-stop $P
F=$(grep -o 'getSharedPreferences("[^"]*"' android/app/src/main/java/app/freegrindretro/*.kt | head -1 | sed 's/.*("//; s/"//')
echo "prefs file: $F"
U=$(adb shell stat -c %u /data/data/$P | tr -d '\r')
adb push prefs.xml /data/data/$P/shared_prefs/$F.xml; adb shell chown $U:$U /data/data/$P/shared_prefs/$F.xml; adb shell chmod 660 /data/data/$P/shared_prefs/$F.xml; adb shell restorecon -R /data/data/$P/shared_prefs
set -- $(adb shell wm size | tail -1 | grep -o '[0-9]*x[0-9]*' | tr x ' '); SW=$1; SH=$2; adb shell wm size; adb shell wm density
tab() { adb shell input tap $((SW*(2*$1+1)/10)) $((SH-SH/28)); }
tapText() { timeout 40 adb shell uiautomator dump /sdcard/w.xml >/dev/null; adb pull /sdcard/w.xml w.xml >/dev/null
 python3 - "$1" <<'Y' > xy
import re,sys
t=open('w.xml',encoding='utf8').read()
for m in re.finditer(r'<node [^>]*?>',t):
    n=m.group(0)
    if re.search(r'(text|content-desc)="(%s)"'%sys.argv[1],n):
        a=list(map(int,re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"',n).groups())); print((a[0]+a[2])//2,(a[1]+a[3])//2); break
Y
 [ -s xy ] && adb shell input tap $(cat xy) || echo "NOT FOUND $1"; }
sw() { adb shell input swipe "$1" "$2" "$3" "$4" "${5:-250}"; }
go HomeActivity; sleep 5; shot explorer 1
adb shell input tap $((SW*5/6)) $((SH*19/100)); shot nophoto 4; adb shell input keyevent 4; sleep 1
tab 1; sleep 3; tapText "Âge"; shot age1; sw $((SW*14/100)) $((SH*2875/10000)) $((SW/3)) $((SH*2875/10000)) 500; shot age2; tapText "Effacer"; shot age3; adb shell input tap $((SW/2)) $((SH*3/4)); sleep 2
tab 3; sleep 3; tapText "Sélectionner"; shot select; adb shell input tap $((SW/40)) $((SH*9/100)); shot selectdone
go "SettingsActivity" "--es menu notifications"; shot notif 3
go JournalActivity; shot journal
adb shell am force-stop $P; sleep 1; adb shell am start-foreground-service -n $P/.RealtimeService; sleep 5; adb shell dumpsys activity services $P | grep -i 'isForeground\|ServiceRecord' > shots/service.txt; adb shell dumpsys jobscheduler | grep -A12 "$P" | head -40 > shots/jobs.txt
adb logcat -d -s AndroidRuntime:E FGMOCK:I System.err:W > shots/log.txt
adb logcat -d | grep -A30 "FATAL EXCEPTION" > shots/crash.txt || true
