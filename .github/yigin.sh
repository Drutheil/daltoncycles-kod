#!/bin/bash
# Test asilir ya da duserse uygulamanin ana is parcaciginin yiginini ve calisan testi yazar
P=$(adb shell pidof com.daltoncycles.interkom | tr -d '\r')
echo "=== YIGIN pid=$P"
if [ -n "$P" ]; then
  adb shell debuggerd -j "$P" > /tmp/yigin.txt 2>&1
  grep -A45 -E '^"main"' /tmp/yigin.txt | head -60
  grep -A30 -E '^"Instr' /tmp/yigin.txt | head -40
fi
echo "=== CALISAN TEST"
adb logcat -d -s TestRunner | tail -8
