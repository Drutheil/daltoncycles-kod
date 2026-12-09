#!/bin/bash
# Sahte arama testi: arama gelince mikrofon beklemeye alinir, bitince geri doner.
adb logcat -c
(gradle --no-daemon connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.daltoncycles.interkom.AramaTest \
  -Pandroid.testInstrumentationRunnerArguments.arama=1 > arama-test.log 2>&1; echo $? > arama-kod) &
for i in $(seq 1 150); do adb logcat -d | grep -q "TEST_HAZIR" && break; sleep 2; done
adb emu gsm call 5551234
sleep 10
adb emu gsm cancel 5551234
wait
adb logcat -d | grep -E "Daltoncycles" | tail -20
tail -30 arama-test.log
adb logcat -d | grep -q "mikrofon yenilendi" || { echo "mikrofon yenilenmedi"; exit 1; }
[ "$(cat arama-kod)" = 0 ]
