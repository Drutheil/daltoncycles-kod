#!/bin/bash
# Daltoncycles: LiveKit anahtarini ve gizli sifresini yeniler. Sunucuda root olarak calistir.
set -e
[ "$(id -u)" = "0" ] || { echo "root olarak calistir (sudo bash anahtar-yenile.sh)"; exit 1; }
DOSYA=/etc/livekit/ayar.yaml
[ -f "$DOSYA" ] || { echo "$DOSYA bulunamadi"; exit 1; }
YEDEK="$DOSYA.eski-$(date +%Y%m%d-%H%M%S)"
cp -p "$DOSYA" "$YEDEK"
YENI_ANAHTAR="DC$(head -c 32 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c 14)"
YENI_GIZLI="$(head -c 64 /dev/urandom | base64 | tr -dc 'A-Za-z0-9' | head -c 48)"
# "keys:" satirindan sonraki ilk "anahtar: gizli" satirini degistir
python3 - "$DOSYA" "$YENI_ANAHTAR" "$YENI_GIZLI" <<'PY'
import re, sys
yol, a, g = sys.argv[1:4]
satirlar = open(yol).read().split("\n")
for i, s in enumerate(satirlar):
    if s.rstrip() == "keys:":
        for j in range(i + 1, len(satirlar)):
            m = re.match(r"^(\s+)([^\s:#]+)\s*:\s*(.+)$", satirlar[j])
            if m:
                satirlar[j] = f"{m.group(1)}{a}: {g}"
                open(yol, "w").write("\n".join(satirlar))
                sys.exit(0)
sys.exit("keys bolumu bulunamadi")
PY
for h in livekit daltoncycles-aile daltoncycles-asistan; do
  systemctl restart "$h" 2>/dev/null && echo "[TAMAM] $h yeniden basladi" || echo "[ATLANDI] $h yok ya da baslamadi"
done
# Davet ve asistan servisleri anahtarin kopyasini kullanir: onlari da esitle
curl -fsSL "https://raw.githubusercontent.com/Drutheil/daltoncycles-kod/main/sunucu/guvenlik/anahtar-esitle.sh?t=$(date +%s)" | bash || echo "[UYARI] anahtar-esitle calismadi"
echo
echo "Yeni anahtar : $YENI_ANAHTAR"
echo "Yeni gizli   : $YENI_GIZLI"
echo
echo "Bunlari uygulamada Ayarlar > Yonetici bolumune gir, sonra yeni davet kodlari uret."
echo "Bir sorun olursa eski ayar su dosyada: $YEDEK"
echo "(geri almak icin: cp $YEDEK $DOSYA && systemctl restart livekit)"
