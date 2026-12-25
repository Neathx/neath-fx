#!/bin/bash
# Installs the app on a running emulator, drives it and collects screenshots in ./shots.
cd "$(dirname "$0")/.."
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
run() { adb shell am instrument -w "$@" ca.neathx.fx.test/androidx.test.runner.AndroidJUnitRunner | tee -a shots/result.txt; }
mkdir -p shots; : > shots/result.txt
# A busy emulator can cover the app with "System UI isn't responding".
adb shell settings put global hide_error_dialogs 1
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS > /dev/null
sleep 15
adb logcat -c
run
# A small phone: 360 x 640 dp
adb shell wm size 720x1280; adb shell wm density 320; sleep 4
run -e prefix small- -e class 'ca.neathx.fx.Screens#a_firstOpen,ca.neathx.fx.Screens#d_light'
adb exec-out run-as ca.neathx.fx tar cf - files/shots | tar xf - --strip-components=2 -C shots
adb logcat -d -s AndroidRuntime:E ActivityManager:E AppWidgetHostView:* AppWidgetServiceImpl:* RemoteViews:* > shots/log.txt
! grep -qE "FAILURES|INSTRUMENTATION_FAILED|Process crashed" shots/result.txt
