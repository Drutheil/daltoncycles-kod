#!/bin/bash
# Daltoncycles aile servisini (davet, oda gecisi, aile takibi) son surume gunceller.
# Sunucuda root olarak:  curl -fsSL https://raw.githubusercontent.com/Drutheil/daltoncycles-kod/main/sunucu/aile/aile-guncelle.sh | bash
set -uo pipefail
D=/opt/daltoncycles-aile
[ -d "$D" ] || D=$(dirname "$(systemctl show -p ExecStart daltoncycles-aile | grep -oE '/[^ ;]*aile\.py' | head -1)")
[ -f "$D/aile.py" ] || { echo "aile.py bulunamadi"; exit 1; }
cp "$D/aile.py" "$D/aile.py.yedek"
curl -fsSL "https://raw.githubusercontent.com/Drutheil/daltoncycles-kod/main/sunucu/aile/aile.py?t=$(date +%s)" -o "$D/aile.py.yeni" && python3 -m py_compile "$D/aile.py.yeni" || { echo "[HATA] indirilemedi"; exit 1; }
mv "$D/aile.py.yeni" "$D/aile.py"
chown --reference="$D/aile.py.yedek" "$D/aile.py" 2>/dev/null
systemctl restart daltoncycles-aile; sleep 2
if curl -fsS http://127.0.0.1:8090/saglik >/dev/null && [ "$(curl -s -o /dev/null -w '%{http_code}' -X POST -d '{"jeton":"x","oda":"rota-deneme"}' http://127.0.0.1:8090/oda)" = "403" ] && [ "$(curl -s -o /dev/null -w '%{http_code}' -X POST -d '{"jeton":"x"}' http://127.0.0.1:8090/odalar)" = "403" ]; then
  echo -e "\n\033[1;32mGUNCELLEME TAMAM: sohbet odalari, rota odalari ve yetkili daveti calisir.\033[0m"
else
  cp "$D/aile.py.yedek" "$D/aile.py"; systemctl restart daltoncycles-aile
  echo -e "\n\033[1;31mGUNCELLEME OLMADI, eski surume donuldu.\033[0m"
fi
