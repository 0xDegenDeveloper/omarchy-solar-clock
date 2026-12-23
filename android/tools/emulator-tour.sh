#!/usr/bin/env bash
# Installs the app and its tour (app/src/androidTest) on the running emulator,
# takes the tour, photographs the loading screen, and collects the pictures.
#   emulator-tour.sh FOLDER      FOLDER gets the pictures, spoken.txt and the log
set -euo pipefail
out=$1
here=$(cd "$(dirname "$0")/.." && pwd)
app=io.novemberfork.hippiewidgets
mkdir -p "$out"

# It wipes the app's settings.
case $(adb shell getprop ro.kernel.qemu)$(adb shell getprop ro.boot.qemu) in *1*) ;; *) echo "Not an emulator."; exit 1 ;; esac

adb install -r -g "$here/app/build/outputs/apk/debug/app-debug.apk"
adb install -r "$here/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
for scale in window_animation_scale transition_animation_scale animator_duration_scale; do adb shell settings put global $scale 0; done
# Slow emulators complain about themselves, over the app. The log still tells.
adb shell settings put global hide_error_dialogs 1
adb logcat -c || true

result=0
timeout 900 adb shell am instrument -w $app.test/$app.Tour | tee "$out/tour.txt"
grep -q "TOUR OK" "$out/tour.txt" || result=1

# Before the app runs, the system draws the loading screen, so it is caught
# from out here: several pictures while the app starts from nothing.
# Going root restarts the connection, which can take a few tries.
for _ in 1 2 3 4 5 6; do
  timeout 10 adb shell id 2>/dev/null | grep -q "uid=0" && break
  timeout 10 adb root >/dev/null 2>&1 || true
  sleep 3; timeout 30 adb wait-for-device || true
done
sdk=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
adb pull "/data/data/$app/files/tour/." "$out" >/dev/null
for dress in DAY NIGHT; do
  adb shell am force-stop $app
  # As the app itself, or the file stops being the app's.
  adb shell "run-as $app sed -i 's/name=\"dayNight\">[A-Z]*/name=\"dayNight\">$dress/' /data/data/$app/shared_prefs/hippie-widgets.xml"
  # The choice is told to the system by a run of the app, for the next one.
  adb shell am start -W -n $app/.MainActivity >/dev/null; sleep 2
  adb shell am force-stop $app; adb shell input keyevent HOME; sleep 2
  adb shell "am start -n $app/.MainActivity >/dev/null 2>&1 & for i in 1 2 3 4 5 6; do screencap -p /data/local/tmp/loading-\$i.png; done; wait"
  for i in 1 2 3 4 5 6; do adb pull "/data/local/tmp/loading-$i.png" "$out/loading-$dress-$i.png" >/dev/null; done
  sleep 2
done

# The release build leaves out what it thinks is unused, so see that it runs.
adb install -r -g "$here/app/build/outputs/apk/release/app-release.apk"
adb shell am force-stop $app
adb shell am start -W -n $app/.MainActivity > "$out/release-start.txt"; sleep 6
adb shell screencap -p /data/local/tmp/release.png; adb pull /data/local/tmp/release.png "$out/release.png" >/dev/null
adb shell uiautomator dump /data/local/tmp/release.xml >/dev/null; adb pull /data/local/tmp/release.xml "$out/release.xml" >/dev/null
# The preview says what it drew; a broken engine would have it apologize.
grep -qE "Solar noon|No sunrise|Sun up" "$out/release.xml" || { echo "The release build drew no sky."; result=1; }

adb logcat -d > "$out/logcat.txt"
adb logcat -d -b crash > "$out/crashes.txt" || true
if grep -q "$app" "$out/crashes.txt"; then echo "The app crashed:"; cat "$out/crashes.txt"; result=1; fi
echo "Android $sdk: $(ls "$out"/*.png | wc -l) pictures"
exit $result
