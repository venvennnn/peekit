#!/usr/bin/env bash
# Puts real files on the test phone, runs the whole app on it, and prints what happened.
set -uo pipefail
API=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
echo "Android API $API"
adb shell settings put global stay_on_while_plugged_in 7
# Storage can still be starting, and then the copy or the scan is lost. Repeat until every file is listed.
for try in $(seq 1 12); do
  adb shell mkdir -p /sdcard/DCIM/Camera
  adb push testfiles/. /sdcard/DCIM/Camera/ | tail -1
  adb shell content call --method scan_volume --uri content://media --arg external_primary > /dev/null 2>&1
  sleep 15
  [ "$(adb shell content query --uri content://media/external/images/media --projection _id | grep -c Row)" = 270 ] && break
done
sleep 5
echo "pictures: $(adb shell content query --uri content://media/external/images/media --projection _id | grep -c Row)"
echo "videos: $(adb shell content query --uri content://media/external/video/media --projection _id | grep -c Row)"
adb logcat -G 16M; adb logcat -c
./gradlew --no-daemon :app:connectedDebugAndroidTest; RESULT=$?
adb logcat -d > logcat.txt
echo "=== What the test saw"; grep "PeekitTest" logcat.txt | sed 's/.*PeekitTest: //'
echo "=== Crashes and freezes"; grep -A40 -E "FATAL EXCEPTION|ANR in com.orpheonquests.peekit|Fatal signal|JNI DETECTED ERROR" logcat.txt | head -150
echo "=== Peekit errors"; grep -E " E (Peekit|WM-|AndroidRuntime|chromium)" logcat.txt | head -60
echo "=== Skipped frames"; grep "Choreographer: Skipped" logcat.txt | tail -40
python3 - <<'P'
import glob,re
for f in glob.glob('app/build/outputs/androidTest-results/connected/**/*.xml',recursive=True):
    s=open(f).read()
    print('=== Result', re.findall(r'<testsuite [^>]*>',s)[:1])
    for m in re.findall(r'<failure[^>]*>(.*?)</failure>',s,re.S): print(m[:3000])
P
echo '=== End of phone test'
exit $RESULT
