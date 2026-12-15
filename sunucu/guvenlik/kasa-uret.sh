#!/bin/bash
# Daltoncycles: uygulamanin icindeki sifreli yonetici kasasini YENI anahtarla uretir.
# Yonetici sifreni sadece bu ekranda yazarsin (ekranda gorunmez). Cikan uzun yazi sifreli, sohbete yazilabilir.
DOSYA=/etc/livekit/ayar.yaml
[ -f "$DOSYA" ] || { echo "$DOSYA bulunamadi"; exit 1; }
python3 -c "import cryptography" 2>/dev/null || pip3 install -q --break-system-packages cryptography 2>/dev/null || apt-get install -y -q python3-cryptography >/dev/null 2>&1
read -r -s -p "Yonetici sifreni yaz (gorunmez): " SIFRE < /dev/tty; echo
SIFRE="$SIFRE" python3 - "$DOSYA" <<'PY'
import os, sys, json, base64, re
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
from cryptography.hazmat.primitives.kdf.pbkdf2 import PBKDF2HMAC
from cryptography.hazmat.primitives import hashes
satirlar = open(sys.argv[1]).read().split("\n")
a = g = None
for i, s in enumerate(satirlar):
    if s.rstrip() == "keys:":
        for j in range(i + 1, len(satirlar)):
            m = re.match(r"^\s+([^\s:#]+)\s*:\s*(.+)$", satirlar[j])
            if m: a, g = m.group(1), m.group(2).strip().strip("\"'"); break
        break
if not a: sys.exit("anahtar okunamadi")
sifre = os.environ["SIFRE"]
tuz, nonce = os.urandom(16), os.urandom(12)
anahtar = PBKDF2HMAC(hashes.SHA256(), 32, tuz, 120000).derive(sifre.encode())
veri = json.dumps({"sunucu": "wss://45-87-120-55.sslip.io", "anahtar": a, "gizli": g}).encode()
print()
print("KASA=" + base64.b64encode(tuz + nonce + AESGCM(anahtar).encrypt(nonce, veri, None)).decode())
print()
PY
