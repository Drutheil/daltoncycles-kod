#!/bin/bash
# Daltoncycles: aile (davet) ve asistan servislerindeki anahtar kopyalarini ses sunucusunun
# guncel anahtariyla esitler, servisleri yeniden baslatir ve bir deneme davetiyle dogrular.
# Sunucuda root olarak:  curl -fsSL https://raw.githubusercontent.com/Drutheil/daltoncycles-kod/main/sunucu/guvenlik/anahtar-esitle.sh | bash
set -uo pipefail
[ "$(id -u)" = "0" ] || { echo "root olarak calistir"; exit 1; }
ADAY=$( ((systemctl show -p ExecStart livekit 2>/dev/null | grep -oE -- "--config[= ][^ ;]+" | sed -E "s/--config[= ]//") || true; ls /etc/livekit/*.yaml /etc/livekit.yaml 2>/dev/null; true) | sort -u)
ADAY=$(for f in $ADAY; do [ -f "$f" ] && grep -q '^keys:' "$f" && echo "$f"; done)
[ -n "$ADAY" ] || { echo "LiveKit anahtar dosyasi bulunamadi"; exit 1; }

esitle() { # dizin kullanici servis
  local dz=$1 kul=$2 srv=$3 n=0
  [ -d "$dz" ] || { echo "[ATLANDI] $srv kurulu degil"; return; }
  for f in $ADAY; do n=$((n+1)); install -m 600 -o "$kul" -g "$kul" "$f" "$dz/anahtar$n.yaml"; done
  systemctl restart "$srv" && echo "[TAMAM] $srv yeni anahtarla yeniden basladi" || echo "[HATA] $srv baslamadi"
}
esitle /etc/daltoncycles-aile dcaile daltoncycles-aile
esitle /etc/daltoncycles-asistan dcasistan daltoncycles-asistan
sleep 3

# Deneme: yeni anahtarla imzali sahte bir davet uret, aile servisine kabul ettir
python3 - $ADAY <<'PY'
import base64, hashlib, hmac, json, re, sys, time, urllib.request, secrets
def b64(b): return base64.urlsafe_b64encode(b).rstrip(b"=").decode()
anahtar = gizli = None
for yol in sys.argv[1:]:
    ic = False
    for s in open(yol, encoding="utf-8", errors="replace").read().splitlines():
        if re.match(r"^keys:\s*(#.*)?$", s): ic = True; continue
        if ic:
            m = re.match(r"""^\s+(["']?)([^"':#\s]+)\1\s*:\s*(["']?)(.*?)\3\s*(#.*)?$""", s)
            if m and m.group(4): anahtar, gizli = m.group(2), m.group(4); break
    if anahtar: break
if not anahtar: sys.exit("anahtar okunamadi")
simdi = int(time.time())
g = {"iss": anahtar, "sub": "deneme-" + secrets.token_hex(4), "name": "Deneme", "nbf": simdi - 60, "exp": simdi + 600,
     "davet": 1, "video": {"room": "daltoncycles", "roomJoin": True}}
bas = b64(json.dumps({"alg": "HS256", "typ": "JWT"}, separators=(",", ":")).encode())
gv = b64(json.dumps(g, separators=(",", ":")).encode())
j = f"{bas}.{gv}." + b64(hmac.new(gizli.encode(), f"{bas}.{gv}".encode(), hashlib.sha256).digest())
try:
    r = urllib.request.urlopen(urllib.request.Request("http://127.0.0.1:8090/davet", json.dumps({"jeton": j}).encode(),
        {"Content-Type": "application/json"}), timeout=10)
    ok = r.status == 200 and json.loads(r.read()).get("jeton")
except Exception as e:
    ok = False; print("hata:", e)
print("\n\033[1;32mDAVET TESTI GECTI: yeni davet kodlari artik calisir.\033[0m" if ok else "\n\033[1;31mDAVET TESTI GECMEDI\033[0m")
PY
