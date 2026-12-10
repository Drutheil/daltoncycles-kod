#!/bin/bash
# Test asilir ya da duserse uygulamanin ana is parcaciginin yiginini ve calisan testi yazar
P=$(adb shell pidof com.daltoncycles.interkom | tr -d '\r')
echo "=== YIGIN pid=$P"
if [ -n "$P" ]; then
  adb root >/dev/null 2>&1; sleep 3
  P=$(adb shell pidof com.daltoncycles.interkom | tr -d '\r')
  adb shell kill -3 "$P"; sleep 4
  adb shell 'ls -t /data/anr/ | head -3'
  adb shell 'cat /data/anr/$(ls -t /data/anr/ | head -1)' > /tmp/yigin.txt 2>&1
  grep -A50 -E '^"main"' /tmp/yigin.txt | head -60
  grep -A30 -E '^"Instr' /tmp/yigin.txt | head -35
  echo "--- RenderThread ve GL"
  grep -A14 -E '^"RenderThread' /tmp/yigin.txt | head -16
  echo "--- Calisan/kilitli is parcaciklari"
  awk '/^"/{h=$0} /state=R|Blocked|waiting to lock/{print h; print $0}' /tmp/yigin.txt | head -40
  wc -l /tmp/yigin.txt
fi
echo "=== CALISAN TEST"
adb logcat -d -s TestRunner | tail -4
