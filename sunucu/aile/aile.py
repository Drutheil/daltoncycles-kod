#!/usr/bin/env python3
"""Daltoncycles aile takip sayfasi.

Uygulama, gruba girdigi davet jetonuyla (LiveKit JWT) bir takip kodu acar ve
konumunu birkac saniyede bir buraya yazar. Aile, http://SUNUCU:8090/KOD adresinden
sadece o kisinin konumunu haritada gorur. Kod en fazla 12 saat gecerlidir ve
uygulamadan kapatilabilir. Veri sadece bellekte tutulur (diske yazilmaz).

Calistirma:  python3 aile.py [--port 8090] [--ayar /etc/livekit/ayar.yaml] [--anahtar KEY:SECRET]
"""
import argparse
import base64
import os
import hashlib
import hmac
import json
import re
import secrets
import threading
import time
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

SURE = 12 * 3600  # saniye
KOD = re.compile(r"^[A-Za-z0-9_-]{6,32}$")

anahtarlar = {}  # api anahtari -> gizli
oturumlar = {}  # kod -> dict
kayitlar = {}  # kaza ses kaydi: kod -> (zaman, ad, wav)
KAYIT_SURE = 7 * 86400
kilit = threading.Lock()


def b64coz(s):
    return base64.urlsafe_b64decode(s + "=" * (-len(s) % 4))


def imza_coz(jeton):
    """Imzasi dogruysa (govde, iss, gizli) dondurur; sureye bakmaz."""
    try:
        bas, govde, imza = jeton.split(".")
        g = json.loads(b64coz(govde))
        iss = g.get("iss", "")
        adaylar = ([(iss, anahtarlar[iss])] if iss in anahtarlar else []) + [(k, v) for k, v in anahtarlar.items() if k != iss]
        imza_b = b64coz(imza)
        for ad, gizli in adaylar:
            beklenen = hmac.new(gizli.encode(), f"{bas}.{govde}".encode(), hashlib.sha256).digest()
            if hmac.compare_digest(beklenen, imza_b):
                return g, ad, gizli
    except Exception as e:
        print("jeton okunamadi:", e, flush=True)
    return None


def b64(b):
    return base64.urlsafe_b64encode(b).rstrip(b"=").decode()


def jeton_imzala(govde, gizli):
    bas = b64(json.dumps({"alg": "HS256", "typ": "JWT"}, separators=(",", ":")).encode())
    g = b64(json.dumps(govde, separators=(",", ":"), ensure_ascii=False).encode())
    imza = hmac.new(gizli.encode(), f"{bas}.{g}".encode(), hashlib.sha256).digest()
    return f"{bas}.{g}.{b64(imza)}"


KALICI = 2 * 365 * 86400
kullanilan = {}  # tek kullanimlik davetler: kimlik -> kullanilma zamani
kullanilan_dosya = None


def kullanilan_yukle(dizin):
    global kullanilan_dosya
    try:
        os.makedirs(dizin, exist_ok=True)
        kullanilan_dosya = os.path.join(dizin, "kullanilan-davetler.json")
        if os.path.exists(kullanilan_dosya):
            kullanilan.update(json.load(open(kullanilan_dosya)))
        open(kullanilan_dosya + ".tmp", "w").close()
        os.remove(kullanilan_dosya + ".tmp")
        print(f"kullanilan davetler: {kullanilan_dosya} ({len(kullanilan)})", flush=True)
    except Exception as e:
        kullanilan_dosya = None
        print("UYARI: kullanilan davet listesi diske yazilamiyor, sadece bellekte:", e, flush=True)


def kullanilan_kaydet():
    if not kullanilan_dosya:
        return
    tmp = kullanilan_dosya + ".tmp"
    with open(tmp, "w") as f:
        json.dump(kullanilan, f)
    os.replace(tmp, kullanilan_dosya)


def davet_takas(istek):
    """Tek kullanimlik davet jetonunu kisiye ozel kalici jetonla degistirir."""
    s = imza_coz(str(istek.get("jeton", "")))
    if not s:
        return 403, {"hata": "gecersiz"}
    g, _, gizli = s
    if g.get("davet") != 1:
        return 400, {"hata": "davet degil"}
    if g.get("exp", 0) < time.time():
        return 410, {"hata": "suresi dolmus"}
    kimlik = str(g.get("sub", ""))
    if not kimlik:
        return 400, {"hata": "kimlik yok"}
    with kilit:
        if kimlik in kullanilan:
            print(f"davet ikinci kez denendi: {kimlik}", flush=True)
            return 409, {"hata": "kullanilmis"}
        kullanilan[kimlik] = int(time.time())
        kullanilan_kaydet()
    simdi = int(time.time())
    yeni = {k: v for k, v in g.items() if k not in ("davet", "exp", "nbf")}
    yeni["nbf"] = simdi - 600
    yeni["exp"] = simdi + KALICI
    v = dict(g.get("video") or {})
    v["roomJoin"] = True
    yeni["video"] = v
    print(f"davet kullanildi: {kimlik}", flush=True)
    return 200, {"jeton": jeton_imzala(yeni, gizli)}


ODA_ADI = re.compile(r"^(daltoncycles|rota-[a-z0-9-]{1,40})$")


def oda_jetonu(istek):
    """Gecerli kalici jetonu, ayni kisi icin baska bir odanin (geyik ya da rota odasi) jetonuyla degistirir."""
    s = imza_coz(str(istek.get("jeton", "")))
    if not s:
        return 403, {"hata": "gecersiz"}
    g, _, gizli = s
    if g.get("davet") == 1:
        return 400, {"hata": "davet jetonu"}
    if g.get("sohbet"):
        return 403, {"hata": "sohbet odasi jetonu"}  # kuranin o odadaki yetkisi baska odaya tasinmasin
    if g.get("exp", 0) < time.time():
        return 410, {"hata": "suresi dolmus"}
    oda = str(istek.get("oda", ""))
    if not ODA_ADI.match(oda):
        return 400, {"hata": "oda adi"}
    simdi = int(time.time())
    yeni = dict(g)
    yeni["nbf"] = simdi - 600
    v = dict(g.get("video") or {})
    v["room"] = oda
    v["roomJoin"] = True
    yeni["video"] = v
    return 200, {"jeton": jeton_imzala(yeni, gizli)}


# ---------------------------------------------------------------- sohbet odalari
# Uyelerin kurdugu odalar: kod -> {ad, kuran, kuranAd, tuz, ozet, girenler, zaman, son}
# Sifre burada denetlenir; dogru giren bir daha sorulmaz. Yonetici ve kuran sifresiz girer.

sohbet_odalari = {}
sohbet_dosya = None
sohbet_deneme = {}  # (kimlik, kod) -> yanlis sifre zamanlari
livekit_adres = "http://127.0.0.1:7880"
SOHBET_KISI_SINIRI = 3
SOHBET_TOPLAM = 40
SOHBET_OMUR = 30 * 86400  # bu kadar suredir kimse girmediyse silinir


def sohbet_yukle(dizin):
    global sohbet_dosya
    sohbet_dosya = os.path.join(dizin, "sohbet-odalari.json")
    try:
        if os.path.exists(sohbet_dosya):
            with open(sohbet_dosya) as f:
                sohbet_odalari.update(json.load(f))
        print(f"sohbet odalari: {len(sohbet_odalari)}", flush=True)
    except Exception as e:
        print("UYARI: sohbet odalari okunamadi:", e, flush=True)


def sohbet_kaydet():
    if not sohbet_dosya:
        return
    try:
        with open(sohbet_dosya + ".tmp", "w") as f:
            json.dump(sohbet_odalari, f, ensure_ascii=False)
        os.replace(sohbet_dosya + ".tmp", sohbet_dosya)
    except OSError as e:
        print("UYARI: sohbet odalari kaydedilemedi:", e, flush=True)


def sifre_ozeti(sifre, tuz):
    return hashlib.pbkdf2_hmac("sha256", sifre.encode(), bytes.fromhex(tuz), 60000).hex()


def sohbet_kisi(istek):
    """(govde, iss, gizli, hata). Sadece kalici uye jetonu ya da yonetici jetonu kabul edilir."""
    s = imza_coz(str(istek.get("jeton", "")))
    if not s:
        return None, None, None, (403, {"hata": "gecersiz"})
    g, iss, gizli = s
    if g.get("davet") == 1:
        return None, None, None, (400, {"hata": "davet jetonu"})
    if g.get("sohbet") or not g.get("sub"):
        return None, None, None, (403, {"hata": "gecersiz"})
    if g.get("exp", 0) < time.time():
        return None, None, None, (410, {"hata": "suresi dolmus"})
    return g, iss, gizli, None


def livekit_istek(iss, gizli, islem, govde, oda=""):
    simdi = int(time.time())
    j = jeton_imzala({"iss": iss, "sub": "aile", "nbf": simdi - 60, "exp": simdi + 60,
                      "video": {"roomList": True, "roomCreate": True, "roomAdmin": True, "room": oda}}, gizli)
    r = urllib.request.Request(f"{livekit_adres}/twirp/livekit.RoomService/{islem}", json.dumps(govde).encode(),
                               {"Content-Type": "application/json", "Authorization": "Bearer " + j})
    with urllib.request.urlopen(r, timeout=3) as c:
        return json.loads(c.read() or b"{}")


def kisi_sayilari(iss, gizli):
    try:
        l = livekit_istek(iss, gizli, "ListRooms", {}).get("rooms", [])
        return {o.get("name"): int(o.get("num_participants", o.get("numParticipants", 0)) or 0) for o in l}
    except Exception as e:
        print("kisi sayilari alinamadi:", e, flush=True)
        return None


def odalar_listesi(istek):
    g, iss, gizli, hata = sohbet_kisi(istek)
    if hata:
        return hata
    sayi = kisi_sayilari(iss, gizli)
    simdi = time.time()
    yonetici = g.get("metadata") == "yonetici"
    with kilit:
        if sayi is not None:
            eski = [k for k, o in sohbet_odalari.items() if simdi - o["son"] > SOHBET_OMUR and not sayi.get(k)]
            for k in eski:
                del sohbet_odalari[k]
            if eski:
                sohbet_kaydet()
        l = [{
            "kod": k, "ad": o["ad"], "sifreli": bool(o["ozet"]), "kuran": o["kuranAd"],
            "benim": o["kuran"] == g["sub"],
            "sor": bool(o["ozet"]) and not yonetici and g["sub"] not in (o["kuran"], *o["girenler"]),
            "kisi": None if sayi is None else sayi.get(k, 0),
        } for k, o in sorted(sohbet_odalari.items(), key=lambda x: x[1]["zaman"])]
    return 200, {"odalar": l, "geyik": None if sayi is None else sayi.get("daltoncycles", 0)}


def oda_sade(ad):
    s = ad.lower().replace("i\u0307", "i").translate(str.maketrans("ığüşöç", "igusoc"))
    return re.sub(r"[^a-z0-9]+", "-", s).strip("-")


def oda_kur(istek):
    g, _, _, hata = sohbet_kisi(istek)
    if hata:
        return hata
    ad = re.sub(r"\s+", " ", re.sub(r"[\x00-\x1f<>]", " ", str(istek.get("ad", "")))).strip()[:30]
    if len(ad) < 2:
        return 400, {"hata": "oda adi"}
    sifre = str(istek.get("sifre") or "").strip()[:64]
    yonetici = g.get("metadata") == "yonetici"
    kuran = "yonetici" if yonetici else g["sub"]
    sade = oda_sade(ad)[:20].strip("-") or "oda"
    tuz = secrets.token_hex(16)
    ozet = sifre_ozeti(sifre, tuz) if sifre else ""
    with kilit:
        if any(o["ad"] == ad or (oda_sade(ad) and oda_sade(o["ad"]) == oda_sade(ad)) for o in sohbet_odalari.values()):
            return 409, {"hata": "bu ad var"}
        if len(sohbet_odalari) >= SOHBET_TOPLAM or (
                not yonetici and sum(o["kuran"] == kuran for o in sohbet_odalari.values()) >= SOHBET_KISI_SINIRI):
            return 429, {"hata": "oda siniri"}
        kod = f"sohbet-{sade}-{secrets.token_hex(3)}"
        sohbet_odalari[kod] = {"ad": ad, "kuran": kuran, "kuranAd": str(g.get("name") or "Biri")[:40], "tuz": tuz,
                               "ozet": ozet, "girenler": [], "zaman": time.time(), "son": time.time()}
        sohbet_kaydet()
    print(f"sohbet odasi kuruldu: {kod}", flush=True)
    return 200, {"kod": kod, "ad": ad}


def oda_gir(istek):
    """Sohbet odasina giris jetonu. Kuran, sadece bu odada yetkili olur."""
    g, _, gizli, hata = sohbet_kisi(istek)
    if hata:
        return hata
    kod = str(istek.get("kod", ""))
    kimlik = g["sub"]
    yonetici = g.get("metadata") == "yonetici"
    simdi = time.time()
    with kilit:
        o = sohbet_odalari.get(kod)
        if not o:
            return 404, {"hata": "oda yok"}
        o = dict(o)
    kuran = o["kuran"] == kimlik
    if o["ozet"] and not yonetici and not kuran and kimlik not in o["girenler"]:
        sifre = str(istek.get("sifre") or "").strip()[:64]
        if not sifre:
            return 401, {"hata": "sifre gerekli"}
        with kilit:
            d = [t for t in sohbet_deneme.get((kimlik, kod), []) if simdi - t < 300]
            if len(d) >= 5:
                return 429, {"hata": "cok deneme"}
            sohbet_deneme[(kimlik, kod)] = d + [simdi]
        if not hmac.compare_digest(sifre_ozeti(sifre, o["tuz"]), o["ozet"]):
            return 401, {"hata": "sifre yanlis"}
        sohbet_deneme.pop((kimlik, kod), None)
    with kilit:
        o = sohbet_odalari.get(kod)
        if not o:
            return 404, {"hata": "oda yok"}
        if o["ozet"] and not yonetici and not kuran and kimlik not in o["girenler"]:
            o["girenler"].append(kimlik)
        o["son"] = simdi
        sohbet_kaydet()
        ad = o["ad"]
    if yonetici:
        return 200, {"ad": ad}  # yonetici jetonunu kendi uretir
    yeni = dict(g)
    yeni["nbf"] = int(simdi) - 600
    yeni["exp"] = min(int(g["exp"]), int(simdi) + 30 * 86400)
    yeni["sohbet"] = 1
    v = dict(g.get("video") or {})
    v["room"] = kod
    v["roomJoin"] = True
    if kuran:
        v["roomAdmin"] = True
        yeni["metadata"] = "yetkili"
    yeni["video"] = v
    return 200, {"ad": ad, "jeton": jeton_imzala(yeni, gizli)}


YETKILI_DAVET_SINIRI = 20  # bir yetkilinin 24 saatte uretebilecegi davet
yetkili_davetleri = {}  # kimlik -> zamanlar


def davet_uret(istek):
    """Yetkili uye icin davet kodu: gizli anahtar telefona gitmez. Uretilen davet hep duz uyedir."""
    g, _, gizli, hata = sohbet_kisi(istek)
    if hata:
        return hata
    if g.get("metadata") not in ("yetkili", "yonetici"):
        return 403, {"hata": "yetki yok"}
    ad = re.sub(r"[\x00-\x1f<>|]", " ", str(istek.get("ad", ""))).strip()[:40]
    if not ad:
        return 400, {"hata": "ad yok"}
    simdi = int(time.time())
    with kilit:
        l = [t for t in yetkili_davetleri.get(g["sub"], []) if simdi - t < 86400]
        if len(l) >= YETKILI_DAVET_SINIRI:
            return 429, {"hata": "davet siniri"}
        yetkili_davetleri[g["sub"]] = l + [simdi]
    kimlik = "u-" + secrets.token_hex(4)
    j = jeton_imzala({"iss": g["iss"], "sub": kimlik, "name": ad, "nbf": simdi - 600, "exp": simdi + SURE, "davet": 1,
                      "video": {"roomJoin": False, "room": "daltoncycles", "canPublish": True, "canSubscribe": True,
                                "canPublishData": True}}, gizli)
    print(f"davet uretildi: {kimlik} ({g['sub']} tarafindan)", flush=True)
    return 200, {"jeton": j}


def oda_sil(istek):
    g, iss, gizli, hata = sohbet_kisi(istek)
    if hata:
        return hata
    kod = str(istek.get("kod", ""))
    with kilit:
        o = sohbet_odalari.get(kod)
        if not o:
            return 404, {"hata": "oda yok"}
        if g.get("metadata") != "yonetici" and o["kuran"] != g["sub"]:
            return 403, {"hata": "yetki yok"}
        del sohbet_odalari[kod]
        sohbet_kaydet()
    try:
        livekit_istek(iss, gizli, "DeleteRoom", {"room": kod}, kod)
    except Exception as e:
        print("oda bostu ya da kapatilamadi:", e, flush=True)
    print(f"sohbet odasi silindi: {kod}", flush=True)
    return 200, {"tamam": True}


def jeton_dogrula(jeton):
    """Gecerli bir LiveKit jetonuysa govdesini, degilse None dondurur."""
    try:
        bas, govde, imza = jeton.split(".")
        g = json.loads(b64coz(govde))
        iss = g.get("iss", "")
        # Once jetondaki anahtar adi, sonra (ad tutmasa da) bilinen tum gizliler denenir
        adaylar = ([anahtarlar[iss]] if iss in anahtarlar else []) + [v for k, v in anahtarlar.items() if k != iss]
        imza_b = b64coz(imza)
        for gizli in adaylar:
            beklenen = hmac.new(gizli.encode(), f"{bas}.{govde}".encode(), hashlib.sha256).digest()
            if hmac.compare_digest(beklenen, imza_b):
                if g.get("exp", 0) < time.time():
                    print("jeton suresi dolmus", flush=True)
                    return None
                return g
        print(f"jeton reddedildi: anahtar={iss!r} bilinen={list(anahtarlar)}", flush=True)
        return None
    except Exception as e:
        print("jeton okunamadi:", e, flush=True)
        return None


def temizle():
    simdi = time.time()
    for k in [k for k, o in oturumlar.items() if o["bitis"] < simdi]:
        del oturumlar[k]


def ac(istek):
    g = jeton_dogrula(istek.get("jeton", ""))
    if not g:
        return 403, {"hata": "jeton gecersiz"}
    saat = max(1, min(12, int(istek.get("saat", 12))))
    with kilit:
        temizle()
        # Ayni kisinin eski linkleri kapanir
        for k in [k for k, o in oturumlar.items() if o["kimlik"] == g.get("sub")]:
            del oturumlar[k]
        kod = secrets.token_urlsafe(9)
        yaz = secrets.token_urlsafe(18)
        oturumlar[kod] = {
            "kimlik": g.get("sub"), "ad": g.get("name") or "Motorcu", "yaz": yaz,
            "bitis": time.time() + saat * 3600, "konum": None,
        }
    return 200, {"kod": kod, "yaz": yaz, "saat": saat}


def konum(kod, istek):
    with kilit:
        o = oturumlar.get(kod)
        if not o or o["bitis"] < time.time():
            return 404, {"bitti": True}
        if not hmac.compare_digest(o["yaz"], str(istek.get("yaz", ""))):
            return 403, {"hata": "yetki yok"}
        durdu = bool(istek.get("durdu"))
        try:
            a, b = float(istek["a"]), float(istek["o"])
        except Exception:
            if not durdu:
                return 400, {"hata": "konum yok"}
            o["durdu"] = True
            return 200, {"tamam": True}
        o["konum"] = {"a": a, "o": b, "h": 0.0 if durdu else float(istek.get("h") or 0), "z": time.time()}
        o["durdu"] = durdu
    return 200, {"tamam": True}


def kapat(kod, istek):
    with kilit:
        o = oturumlar.get(kod)
        if o and hmac.compare_digest(o["yaz"], str(istek.get("yaz", ""))):
            del oturumlar[kod]
    return 200, {"tamam": True}


def oku(kod):
    with kilit:
        o = oturumlar.get(kod)
        if not o or o["bitis"] < time.time():
            return 404, {"bitti": True}
        k = o["konum"]
        cevap = {"ad": o["ad"], "kalan": int(o["bitis"] - time.time()), "durdu": bool(o.get("durdu"))}
        if k:
            cevap.update({"a": k["a"], "o": k["o"], "h": k["h"], "once": int(time.time() - k["z"])})
        return 200, cevap


def kayit_yukle(kod, jeton, veri):
    g = jeton_dogrula(jeton)
    if not g:
        return 403, {"hata": "jeton gecersiz"}
    if len(veri) < 44 or veri[:4] != b"RIFF" or veri[8:12] != b"WAVE":
        return 400, {"hata": "wav degil"}
    with kilit:
        simdi = time.time()
        for k in [k for k, v in kayitlar.items() if v[0] < simdi - KAYIT_SURE]:
            del kayitlar[k]
        while len(kayitlar) >= 40:
            del kayitlar[min(kayitlar, key=lambda k: kayitlar[k][0])]
        kayitlar[kod] = (simdi, g.get("name") or "Motorcu", veri)
    print(f"kaza kaydi alindi: {len(veri)} bayt", flush=True)
    return 200, {"tamam": True}


KAYIT_SAYFA = """<!DOCTYPE html><html lang="tr"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">%s
<title>Daltoncycles · Kaza ses kaydı</title>
<style>body{margin:0;background:#14161b;color:#fff;font-family:system-ui,-apple-system,Segoe UI,Roboto,sans-serif;display:flex;min-height:100vh;align-items:center;justify-content:center;text-align:center}
.k{background:#1f232b;border-radius:20px;padding:28px 24px;max-width:420px;width:88%%}h1{font-size:22px;margin:0 0 6px}p{color:#aab;margin:8px 0 18px}
audio{width:100%%}.u{color:#ff5a5f;font-weight:700;letter-spacing:.06em;font-size:13px}</style></head>
<body><div class="k"><div class="u">ACİL DURUM</div><h1>%s</h1><p>%s</p>%s</div></body></html>"""


def kayit_sayfa(kod):
    with kilit:
        v = kayitlar.get(kod)
    if not v:
        return KAYIT_SAYFA % ('<meta http-equiv="refresh" content="5">', "Ses kaydı hazırlanıyor",
                              "Kaza anından sonraki 15 saniye kaydediliyor. Bu sayfa kendini yeniliyor.", "")
    import datetime
    try:
        from zoneinfo import ZoneInfo
        tz = ZoneInfo("Europe/Istanbul")
    except Exception:
        tz = datetime.timezone(datetime.timedelta(hours=3))
    saat = datetime.datetime.fromtimestamp(v[0], tz).strftime("%d.%m.%Y %H:%M")
    return KAYIT_SAYFA % ("", f"{v[1]} · kaza ses kaydı", f"{saat} · interkom mikrofonundan 15 saniye",
                          f'<audio controls autoplay src="/kayit/{kod}.wav"></audio>')


SAYFA = """<!DOCTYPE html>
<html lang="tr"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1">
<title>Daltoncycles · Canlı konum</title>
<link rel="stylesheet" href="https://unpkg.com/maplibre-gl@4.7.1/dist/maplibre-gl.css">
<style>
html,body{margin:0;height:100%;background:#14161b;font-family:system-ui,-apple-system,Segoe UI,Roboto,sans-serif;color:#fff}
#harita{position:absolute;inset:0}
#kart{position:absolute;z-index:5;left:12px;right:12px;top:12px;background:#1f232bee;border-radius:16px;padding:14px 16px;box-shadow:0 4px 18px #0006}
#ad{font-size:20px;font-weight:700}
#bilgi{font-size:14px;color:#aab;margin-top:4px}
#bilgi.uyari{color:#ffc93c}
#bitti{display:none;position:absolute;inset:0;background:#14161b;align-items:center;justify-content:center;text-align:center;font-size:20px;padding:30px}
.vurgu{animation:vurgu 1.2s ease-out 2}
@keyframes vurgu{0%{box-shadow:0 0 0 6px #ffc93c88}100%{box-shadow:0 0 0 40px #ffc93c00}}
.isaret{width:22px;height:22px;border-radius:50%;background:#ffc93c;border:4px solid #fff;box-shadow:0 0 0 6px #ffc93c55}
#ortala{position:absolute;z-index:5;right:14px;bottom:48px;box-shadow:0 4px 14px #0007;background:#ffc93c;color:#14161b;border:0;border-radius:99px;padding:12px 18px;font-weight:700;font-size:15px}
</style></head><body>
<div id="harita"></div>
<div id="kart"><div id="ad">Yükleniyor…</div><div id="bilgi"></div></div>
<button id="ortala">Konuma git</button>
<div id="bitti"><div>🏍️<br><br>Konum paylaşımı bitti.<br><span style="font-size:14px;color:#aab">Yolcu linki kapattı ya da süresi doldu.</span></div></div>
<script src="https://unpkg.com/maplibre-gl@4.7.1/dist/maplibre-gl.js"></script>
<script>
const kod = location.pathname.split('/').filter(Boolean).pop();
let harita = null, isaret = null, takip = true, sonNokta = null;
try {
  harita = new maplibregl.Map({container:'harita', style:'https://tiles.openfreemap.org/styles/liberty', center:[29,41], zoom:9, attributionControl:{compact:true}});
  harita.on('dragstart', () => takip = false);
} catch (e) { document.getElementById('harita').innerHTML = '<p style="padding:90px 20px">Harita yüklenemedi.</p>'; }
document.getElementById('ortala').onclick = () => {
  takip = true;
  if (!sonNokta || !harita) { document.getElementById('bilgi').textContent = 'Henüz konum gelmedi, birazdan tekrar dene.'; return; }
  // Zaten oradaysa da hareket gorunsun: biraz uzaklas, sonra konuma yaklas
  const z = harita.getZoom() >= 16.5 ? 13 : 17;
  harita.flyTo({center: sonNokta, zoom: z, speed: 1.6});
  if (isaret) { const e = isaret.getElement(); e.classList.remove('vurgu'); void e.offsetWidth; e.classList.add('vurgu'); }
};
function sure(s){ if (s < 60) return s + ' sn'; if (s < 3600) return Math.round(s/60) + ' dk'; return Math.round(s/3600) + ' saat'; }
async function yenile(){
  try {
    const r = await fetch('/v/' + kod, {cache:'no-store'});
    const d = await r.json();
    if (d.bitti) { document.getElementById('bitti').style.display = 'flex'; return; }
    document.getElementById('ad').textContent = d.ad + ' · canlı konum';
    const b = document.getElementById('bilgi');
    if (d.a === undefined) { b.textContent = 'Konum bekleniyor…'; b.className = ''; }
    else {
      const eski = d.once > 120;
      b.className = (eski || d.durdu) ? 'uyari' : '';
      b.textContent = d.durdu ? (d.ad + ' sohbetten çıktı, paylaşım duraklatıldı · son konum ' + sure(d.once) + ' önce · tekrar bağlanınca devam eder')
        : (eski ? 'Bağlantı yok (çekmeyen bir yerde olabilir) · son konum ' + sure(d.once) + ' önce'
        : 'Son güncelleme ' + sure(d.once) + ' önce' + (d.h > 3 ? ' · ' + Math.round(d.h) + ' km/s' : ' · duruyor'))
        + ' · link ' + sure(d.kalan) + ' daha açık';
      sonNokta = [d.o, d.a];
      if (harita) {
        if (!isaret) { const e = document.createElement('div'); e.className = 'isaret'; isaret = new maplibregl.Marker({element:e}).setLngLat(sonNokta).addTo(harita); harita.jumpTo({center:sonNokta, zoom:14}); }
        else { isaret.setLngLat(sonNokta); if (takip) harita.easeTo({center: sonNokta, duration: 800}); }
      }
    }
  } catch (e) { document.getElementById('bilgi').textContent = 'Sunucuya ulaşılamıyor, tekrar deneniyor…'; }
  setTimeout(yenile, 3000);
}
yenile();
</script></body></html>"""


class Isleyici(BaseHTTPRequestHandler):
    server_version = "Daltoncycles"

    def log_message(self, *a):
        pass

    def gonder(self, kod, veri, tur="application/json; charset=utf-8"):
        govde = veri if isinstance(veri, bytes) else veri.encode() if isinstance(veri, str) else json.dumps(veri).encode()
        self.send_response(kod)
        self.send_header("Content-Type", tur)
        self.send_header("Cache-Control", "no-store")
        self.send_header("Content-Length", str(len(govde)))
        self.end_headers()
        self.wfile.write(govde)

    def govde(self):
        n = int(self.headers.get("Content-Length") or 0)
        if n > 10000:
            return {}
        try:
            return json.loads(self.rfile.read(n) or b"{}")
        except Exception:
            return {}

    def do_GET(self):
        p = self.path.split("?")[0].strip("/").split("/")
        if p == [""] or p == ["saglik"]:
            return self.gonder(200, {"daltoncycles": "aile", "tamam": True})
        if len(p) == 2 and p[0] == "v" and KOD.match(p[1]):
            return self.gonder(*oku(p[1]))
        if len(p) == 2 and p[0] == "kayit" and p[1].endswith(".wav") and KOD.match(p[1][:-4]):
            with kilit:
                v = kayitlar.get(p[1][:-4])
            if not v:
                return self.gonder(404, {"hata": "yok"})
            return self.gonder(200, v[2], "audio/wav")
        if len(p) == 2 and p[0] == "kayit" and KOD.match(p[1]):
            return self.gonder(200, kayit_sayfa(p[1]), "text/html; charset=utf-8")
        if len(p) == 1 and KOD.match(p[0]):
            return self.gonder(200, SAYFA, "text/html; charset=utf-8")
        self.gonder(404, {"hata": "yok"})

    def do_POST(self):
        p = self.path.split("?")[0].strip("/").split("/")
        if len(p) == 2 and p[0] == "kayit" and KOD.match(p[1]):
            n = int(self.headers.get("Content-Length") or 0)
            if n > 4_000_000:
                return self.gonder(413, {"hata": "cok buyuk"})
            veri = self.rfile.read(n)
            jeton = (self.headers.get("Authorization") or "").removeprefix("Bearer ").strip()
            return self.gonder(*kayit_yukle(p[1], jeton, veri))
        istek = self.govde()
        if p == ["davet"]:
            return self.gonder(*davet_takas(istek))
        if p == ["oda"]:
            return self.gonder(*oda_jetonu(istek))
        if p == ["davet-uret"]:
            return self.gonder(*davet_uret(istek))
        if p == ["odalar"]:
            return self.gonder(*odalar_listesi(istek))
        if p == ["oda-kur"]:
            return self.gonder(*oda_kur(istek))
        if p == ["oda-gir"]:
            return self.gonder(*oda_gir(istek))
        if p == ["oda-sil"]:
            return self.gonder(*oda_sil(istek))
        if p == ["ac"]:
            return self.gonder(*ac(istek))
        if len(p) == 2 and p[0] == "k" and KOD.match(p[1]):
            return self.gonder(*konum(p[1], istek))
        if len(p) == 2 and p[0] == "kapat" and KOD.match(p[1]):
            return self.gonder(*kapat(p[1], istek))
        self.gonder(404, {"hata": "yok"})


def ayar_oku(yol):
    """LiveKit ayar dosyasindaki 'keys:' bolumunu okur (tirnak, yorum, sekme payli)."""
    sonuc = {}
    try:
        satirlar = open(yol, encoding="utf-8", errors="replace").read().splitlines()
    except OSError:
        return sonuc
    icinde = False
    for s in satirlar:
        s = s.replace("\t", "    ").rstrip()
        if re.match(r"^keys:\s*(#.*)?$", s):
            icinde = True
            continue
        if icinde:
            if not s.strip() or s.strip().startswith("#"):
                continue
            if not s.startswith(" "):
                icinde = False
                continue
            m = re.match(r"""^\s+(["']?)([^"':#\s]+)\1\s*:\s*(["']?)(.*?)\3\s*(#.*)?$""", s)
            if m and m.group(4):
                sonuc[m.group(2)] = m.group(4)
    return sonuc


def main():
    a = argparse.ArgumentParser()
    a.add_argument("--port", type=int, default=8090)
    a.add_argument("--ayar", action="append", default=[], help="LiveKit ayar dosyasi (birden cok olabilir)")
    a.add_argument("--anahtar", action="append", default=[], help="KEY:SECRET (test icin)")
    a.add_argument("--durum", default=os.environ.get("STATE_DIRECTORY", "/var/lib/daltoncycles-aile"), help="kullanilan davet listesi klasoru")
    a.add_argument("--livekit", default="http://127.0.0.1:7880", help="LiveKit sunucusunun yerel adresi")
    x = a.parse_args()
    global livekit_adres
    livekit_adres = x.livekit.rstrip("/")
    kullanilan_yukle(x.durum)
    sohbet_yukle(x.durum)
    for y in x.ayar or ["/etc/livekit/ayar.yaml"]:
        anahtarlar.update(ayar_oku(y))
    for s in x.anahtar:
        k, _, v = s.partition(":")
        anahtarlar[k] = v
    if not anahtarlar:
        raise SystemExit("LiveKit anahtari bulunamadi: " + ", ".join(x.ayar))
    print(f"aile sayfasi :{x.port} anahtarlar={list(anahtarlar)}", flush=True)
    ThreadingHTTPServer(("0.0.0.0", x.port), Isleyici).serve_forever()


if __name__ == "__main__":
    main()
