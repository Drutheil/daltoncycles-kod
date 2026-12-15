#!/bin/bash
# Daltoncycles: yonetici kodunu (DC1) ayar dosyasindan uretip ekrana yazar. Sunucuda calistir.
DOSYA=/etc/livekit/ayar.yaml
[ -f "$DOSYA" ] || { echo "$DOSYA bulunamadi"; exit 1; }
SATIR=$(awk '/^keys:/{f=1;next} f&&/:/{print;exit}' "$DOSYA" | sed 's/^[[:space:]]*//')
A=${SATIR%%:*}
G=$(echo "${SATIR#*:}" | sed 's/^[[:space:]]*//; s/["'"'"']//g')
[ -n "$A" ] && [ -n "$G" ] || { echo "anahtar okunamadi"; exit 1; }
echo
echo "Asagidaki satirin tamamini kopyala (DC1| ile baslar), kendine mesaj at, telefonda yonetici girisine yapistir:"
echo
echo "DC1|wss://45-87-120-55.sslip.io|$A|$G"
echo
