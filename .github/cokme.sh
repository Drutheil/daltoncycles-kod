#!/bin/bash
# Ag kopmasinda (ucak modu) AudioRecordJava cokmesini sayar: isleyici acik (1) ve kapali (0).
gradle --no-daemon installDebug installDebugAndroidTest > kur.log 2>&1 || { tail -30 kur.log; exit 1; }
R=com.daltoncycles.interkom.test/androidx.test.runner.AndroidJUnitRunner
for v in 1 0; do
  c=0
  for i in 1 2 3 4 5 6 7 8; do
    adb logcat -c; adb logcat -b crash -c
    (adb shell am instrument -w -e class com.daltoncycles.interkom.StresTest#agKopupGeriGelir -e ag 1 -e isleyici $v $R > ag.log 2>&1) &
    for k in $(seq 1 60); do adb logcat -d | grep -q AG_HAZIR && break; sleep 2; done
    adb shell cmd connectivity airplane-mode enable; adb shell svc wifi disable; adb shell svc data disable
    sleep 12
    adb shell cmd connectivity airplane-mode disable; adb shell svc wifi enable; adb shell svc data enable
    for k in $(seq 1 60); do adb logcat -d | grep -qE "AG_GERI_GELDI" && break; adb logcat -d -b crash | grep -q AudioRecordJava && break; sleep 2; done
    if adb logcat -d -b crash | grep -q "AudioRecordJava"; then c=$((c+1)); echo "isleyici=$v tur $i: COKTU"; adb logcat -d -b crash | grep -m2 -E "Abort message|#01"; else echo "isleyici=$v tur $i: tamam"; fi
    adb shell am force-stop com.daltoncycles.interkom; wait; sleep 2
  done
  echo "SONUC isleyici=$v: 8 turda $c cokme"
done
