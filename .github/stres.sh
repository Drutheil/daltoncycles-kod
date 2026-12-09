#!/bin/bash
# 1) Yogun art arda deneme
gradle --no-daemon connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.daltoncycles.interkom.StresTest#yogunDeneme \
  -Pandroid.testInstrumentationRunnerArguments.stres=1 > stres-test.log 2>&1 || { tail -40 stres-test.log; adb logcat -d -b crash | tail -40; exit 1; }
adb logcat -d | grep -q STRES_BITTI || { echo "stres bitmedi"; exit 1; }
# 2) Ag kopmasi: Wi-Fi ve veri kapanir, 20 sn sonra acilir
adb logcat -c
(gradle --no-daemon connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.daltoncycles.interkom.StresTest#agKopupGeriGelir \
  -Pandroid.testInstrumentationRunnerArguments.ag=1 > ag-test.log 2>&1; echo $? > ag-kod) &
for i in $(seq 1 150); do adb logcat -d | grep -q AG_HAZIR && break; sleep 2; done
adb shell svc wifi disable; adb shell svc data disable
adb shell cmd connectivity airplane-mode enable 2>/dev/null
sleep 25
adb shell cmd connectivity airplane-mode disable 2>/dev/null
adb shell svc wifi enable; adb shell svc data enable
wait
adb logcat -d | grep -E "Daltoncycles: AG_" 
tail -25 ag-test.log
[ "$(cat ag-kod)" = 0 ]
