"""Daltoncycles kurulum videosu (1080x1920, 30 fps, altyazili)."""
import json, math, os, subprocess, sys, wave
import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter

W, H, FPS = 1080, 1920, 30
KOK = os.path.dirname(os.path.abspath(__file__))
SS = os.path.join(KOK, "ss")
SES = os.path.join(KOK, "ses", "ses")
CIKTI = os.path.join(KOK, "cikti")
os.makedirs(CIKTI, exist_ok=True)

ZEMIN = (14, 15, 20)
YUZEY = (26, 28, 37)
YUZEY2 = (35, 38, 52)
SARI = (255, 201, 60)
BEYAZ = (245, 245, 247)
SOLUK = (138, 143, 163)
KIRMIZI = (255, 90, 95)
YESIL = (52, 199, 89)
MAVI = (83, 166, 255)

def font(kalin, boy):
    ad = {0: "Inter-Regular", 1: "Inter-SemiBold", 2: "Inter-Bold", 3: "Inter-ExtraBold", 4: "Inter-Black"}[kalin]
    return ImageFont.truetype(f"/usr/share/fonts/opentype/inter/{ad}.otf", boy)

METIN = json.load(open(os.path.join(KOK, "metin.json"), encoding="utf-8"))
try:
    _J = json.load(open(os.path.join(SES, "sureler.json")))
    SAHNE_SES = bool(_J.get("_sahne"))
    SURE = {k: v for k, v in _J.items() if not k.startswith("_")}
except OSError:
    SAHNE_SES = False
    SURE = {f"{k}-{i}": 0.4 + len(c) * 0.075 for k, v in METIN.items() for i, c in enumerate(v)}
ARA = 0.45  # cumleler arasi sessizlik
ALTYAZI = False  # kullanici altyazi istemedi

# ------------------------------------------------------------------ yardimcilar

def yuvarlak(d, kutu, r, renk, cizgi=None, kalinlik=0):
    d.rounded_rectangle(kutu, r, fill=renk, outline=cizgi, width=kalinlik)

def ortala(d, x, y, yazi, f, renk, anchor="mm"):
    d.text((x, y), yazi, font=f, fill=renk, anchor=anchor)

def sar(yazi, f, en):
    satirlar, s = [], ""
    for k in yazi.split():
        t = (s + " " + k).strip()
        if f.getlength(t) <= en:
            s = t
        else:
            satirlar.append(s); s = k
    if s:
        satirlar.append(s)
    return satirlar

def logo(boy):
    """ikon.xml'deki logo."""
    im = Image.new("RGBA", (boy, boy), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    k = boy / 108
    d.rounded_rectangle((6 * k, 6 * k, 102 * k, 102 * k), 22 * k, fill=SARI)
    d.rounded_rectangle((30 * k, 30 * k, 52 * k, 78 * k), 0, fill=(17, 17, 17))
    d.pieslice((20 * k, 30 * k, 80 * k, 78 * k), -90, 90, fill=(17, 17, 17))
    d.rectangle((30 * k, 30 * k, 50 * k, 78 * k), fill=(17, 17, 17))
    d.pieslice((31 * k, 41 * k, 67 * k, 67 * k), -90, 90, fill=SARI)
    d.rectangle((42 * k, 41 * k, 50 * k, 67 * k), fill=SARI)
    d.rectangle((22 * k, 84 * k, 86 * k, 89 * k), fill=(17, 17, 17))
    return im

# ------------------------------------------------------------------ telefon

TX, TY, TW, TH = 240, 380, 600, 1200     # ekran alani
CER = 18                                 # cerceve kalinligi

def ekran_sc(ad):
    """Gercek ekran goruntusu (1080x2400): yonetici rozeti silinir, eski surum yazisi duzeltilir,
    600x1200 telefon alanina ortalanir (540x1200, yanlar koyu)."""
    im = Image.open(os.path.join(SS, ad + ".png")).convert("RGB")
    d = ImageDraw.Draw(im)
    px = im.load()
    # Yonetici rozeti: baslik satirindaki kahverengi kutu (zeminle birlikte)
    xs, ys = [], []
    for y in range(180, 262, 2):
        for x in range(240, 690, 2):
            r, g, b = px[x, y]
            if r > 28 and r - b > 12 and r < 250:
                xs.append(x); ys.append(y)
    if len(xs) > 60:
        x0, x1, y0, y1 = min(xs), max(xs), min(ys), max(ys)
        renk = px[x0 - 12, y0 - 14]
        d.rectangle((x0 - 8, y0 - 8, x1 + 8, y1 + 8), fill=renk)
    # "Yeni surum 2.32 var" seridi: surum numarasiz yaz (sadece bu seridin oldugu ekranlar)
    if ad in ("21-aile", "31-ana-harita", "32-rotalar-menu", "19-fisilti", "29-alt-menu"):
        renk = px[60, 368]
        d.rectangle((90, 322, 990, 414), fill=renk)
        d.text((540, 368), "Yeni sürüm var · Güncelle", font=font(1, 40), fill=(17, 17, 17), anchor="mm")
    if ad == "1-giris":
        d.rectangle((200, 1600, 880, 1650), fill=px[100, 1625])
        d.text((540, 1624), "Ali olarak katılacaksın", font=font(0, 30), fill=SOLUK, anchor="mm")
    if ad == "17-hizli-mesaj":
        d.rectangle((200, 2080, 880, 2160), fill=px[100, 2120])
    if ad == "24-rota-bitir":
        d.rectangle((560, 2050, 1060, 2130), fill=px[1070, 2120])
    tuval = Image.new("RGB", (TW, TH), (14, 15, 20))
    tuval.paste(im.resize((540, 1200), Image.LANCZOS), (30, 0))
    return tuval

def bos_ekran(renk=ZEMIN):
    return Image.new("RGB", (TW, TH), renk)

def durum_cubugu(d, koyu=True):
    f = font(1, 26)
    renk = BEYAZ if koyu else (20, 20, 20)
    d.text((30, 22), "11:42", font=f, fill=renk)
    d.text((TW - 30, 22), "%87", font=f, fill=renk, anchor="ra")

# -- sohbet (mesajlasma) ekrani: genel tasarim, marka degil
SOHBET_ZEMIN = (11, 20, 26)
BALON = (32, 44, 51)

def sohbet_ekrani(vurgu=None, menu=False):
    im = bos_ekran(SOHBET_ZEMIN)
    d = ImageDraw.Draw(im)
    durum_cubugu(d)
    d.rectangle((0, 70, TW, 170), fill=(24, 34, 40))
    d.ellipse((30, 88, 94, 152), fill=SARI)
    ortala(d, 62, 120, "E", font(3, 34), (17, 17, 17))
    d.text((115, 98), "Emre", font=font(2, 34), fill=BEYAZ)
    d.text((115, 138), "çevrimiçi", font=font(0, 22), fill=SOLUK)
    balonlar = [
        ("Merhaba Ali! Daltoncycles programını indirmek için linke tıkla:", "github.com/Drutheil/daltoncycles-…", True),
        ("", "DC2|ws://45.87.120.55:7880|eyJhbGciOiJ…", False),
        ("VIDEO", "", False),
    ]
    y = 210
    konumlar = []
    for i, (bas, govde, link) in enumerate(balonlar):
        f1, f2 = font(1, 25), font(0, 24)
        if bas == "VIDEO":
            kutu = (30, y, 470, y + 300)
            yuvarlak(d, kutu, 22, (52, 70, 80) if vurgu == i else BALON)
            yuvarlak(d, (42, y + 12, 458, y + 240), 16, (20, 22, 28))
            lg = logo(90); im.paste(lg, (205, y + 40), lg)
            d.ellipse((222, y + 150, 278, y + 206), fill=(255, 255, 255))
            d.polygon([(242, y + 162), (242, y + 194), (268, y + 178)], fill=(20, 20, 20))
            d.text((52, y + 258), "Daltoncycles kurulumu ve kullanımı", font=f2, fill=BEYAZ)
            konumlar.append(kutu)
            y += 322
            continue
        satir = sar(bas, f1, 470) if bas else []
        for parca in govde.split("\n"):
            satir += [("\u0000" + s) for s in sar(parca, f2, 470)]
        yuk = 30 + len(satir) * 34 + 30
        kutu = (30, y, 540, y + yuk)
        renk = BALON
        if vurgu == i:
            renk = (52, 70, 80)
        yuvarlak(d, kutu, 22, renk)
        if vurgu == i:
            d.rounded_rectangle(kutu, 22, outline=SARI, width=5)
        yy = y + 22
        for s in satir:
            if s.startswith("\u0000"):
                d.text((52, yy), s[1:], font=f2, fill=MAVI if link else BEYAZ)
            else:
                d.text((52, yy), s, font=f1, fill=BEYAZ)
            yy += 34
        d.text((520, y + yuk - 14), "11:40", font=font(0, 18), fill=SOLUK, anchor="rb")
        konumlar.append(kutu)
        y += yuk + 22
    if menu:
        k = konumlar[1]
        mk = (200, k[1] - 100, 560, k[1] - 14)
        yuvarlak(d, mk, 20, (44, 52, 60))
        ortala(d, (mk[0] + mk[2]) // 2, (mk[1] + mk[3]) // 2, "Kopyala", font(2, 32), BEYAZ)
        konumlar.append(mk)
    d.rectangle((0, TH - 110, TW, TH), fill=(24, 34, 40))
    yuvarlak(d, (24, TH - 90, TW - 110, TH - 20), 35, (42, 56, 64))
    d.text((60, TH - 55), "Mesaj", font=font(0, 26), fill=SOLUK, anchor="lm")
    return im, konumlar

# -- android benzeri pencereler (genel)
def pencere(im, baslik, yazi, dugmeler, ikon=None, karart=True, alt=False):
    im = im.copy()
    if karart:
        im = Image.blend(im, Image.new("RGB", im.size, (0, 0, 0)), 0.55)
    d = ImageDraw.Draw(im)
    f = font(0, 27)
    satir = sar(yazi, f, 440)
    yuk = 120 + (90 if ikon else 0) + len(satir) * 38 + 110
    x0, y0 = 50, ((TH - yuk) // 2 if not alt else TH - yuk - 70)
    yuvarlak(d, (x0, y0, TW - 50, y0 + yuk), 36, (40, 43, 56))
    y = y0 + 40
    if ikon:
        im.paste(ikon, (TW // 2 - 40, y), ikon)
        y += 95
    ortala(d, TW // 2, y + 20, baslik, font(2, 32), BEYAZ)
    y += 70
    for s in satir:
        ortala(d, TW // 2, y, s, f, (200, 203, 215)); y += 38
    y += 30
    dk = []
    n = len(dugmeler)
    for i, (ad, ana) in enumerate(dugmeler):
        en = (TW - 100 - 60 - (n - 1) * 20) // n
        bx = x0 + 30 + i * (en + 20)
        kutu = (bx, y, bx + en, y + 70)
        yuvarlak(d, kutu, 35, SARI if ana else (58, 62, 78))
        ortala(d, bx + en // 2, y + 35, ad, font(2, 27), (17, 17, 17) if ana else BEYAZ)
        dk.append(kutu)
    return im, dk

def indirme_ekrani():
    im, k = sohbet_ekrani()
    im = Image.blend(im, Image.new("RGB", im.size, (0, 0, 0)), 0.35)
    d = ImageDraw.Draw(im)
    kutu = (24, 90, TW - 24, 300)
    yuvarlak(d, kutu, 30, (40, 43, 56))
    yuvarlak(d, (50, 120, 130, 200), 18, (60, 66, 84))
    d.polygon([(90, 182), (70, 158), (110, 158)], fill=SARI)
    d.rectangle((84, 132, 96, 160), fill=SARI)
    d.text((150, 125), "daltoncycles.apk", font=font(2, 30), fill=BEYAZ)
    d.text((150, 168), "İndirme tamamlandı · 50 MB", font=font(0, 23), fill=SOLUK)
    ac = (TW - 190, 222, TW - 50, 282)
    yuvarlak(d, ac, 30, SARI)
    ortala(d, (ac[0] + ac[2]) // 2, 252, "Aç", font(2, 28), (17, 17, 17))
    return im, ac

def ayar_ekrani(acik):
    im = bos_ekran((20, 21, 27))
    d = ImageDraw.Draw(im)
    durum_cubugu(d)
    d.text((40, 110), "‹", font=font(1, 54), fill=BEYAZ)
    d.text((40, 200), "Bilinmeyen uygulamaları", font=font(2, 38), fill=BEYAZ)
    d.text((40, 248), "yükle", font=font(2, 38), fill=BEYAZ)
    yuvarlak(d, (30, 340, TW - 30, 470), 28, YUZEY)
    d.text((60, 375), "Bu kaynaktan izin ver", font=font(1, 29), fill=BEYAZ)
    d.text((60, 418), "WhatsApp / Dosyalarım", font=font(0, 23), fill=SOLUK)
    t = (TW - 150, 380, TW - 60, 430)
    yuvarlak(d, t, 25, SARI if acik else (70, 74, 90))
    cx = t[2] - 25 if acik else t[0] + 25
    d.ellipse((cx - 19, 386, cx + 19, 424), fill=BEYAZ)
    return im, t

def samsung_ayar(acik):
    im = bos_ekran((20, 21, 27))
    d = ImageDraw.Draw(im)
    durum_cubugu(d)
    d.text((40, 110), "‹", font=font(1, 54), fill=BEYAZ)
    d.text((40, 190), "Güvenlik ve gizlilik", font=font(0, 26), fill=SOLUK)
    d.text((40, 228), "Otomatik Engelleyici", font=font(2, 40), fill=BEYAZ)
    yuvarlak(d, (30, 320, TW - 30, 430), 28, YUZEY)
    d.text((60, 375), "Açık" if acik else "Kapalı", font=font(1, 32), fill=BEYAZ, anchor="lm")
    t = (TW - 150, 350, TW - 60, 400)
    yuvarlak(d, t, 25, MAVI if acik else (70, 74, 90))
    cx = t[2] - 25 if acik else t[0] + 25
    d.ellipse((cx - 19, 356, cx + 19, 394), fill=BEYAZ)
    f = font(0, 24)
    y = 470
    for s_ in sar("Yetkisiz kaynaklardan uygulama yüklenmesini engeller. Daltoncycles'ı kurmak için kapat.", f, TW - 80):
        d.text((40, y), s_, font=f, fill=SOLUK); y += 34
    return im, t

def samsung_engel():
    arka, _ = indirme_ekrani()
    im = Image.blend(arka, Image.new("RGB", arka.size, (0, 0, 0)), 0.5)
    d = ImageDraw.Draw(im)
    f = font(0, 25)
    satir = sar("Telefonunu korumak için Otomatik Engelleyici bilinmeyen uygulamaların yüklenmesini engeller. Kaldırmak için Ayarlar > Güvenlik ve gizlilik > Otomatik Engelleyici.", f, TW - 120)
    yuk = 200 + len(satir) * 36 + 100
    y0 = TH - yuk - 20
    yuvarlak(d, (16, y0, TW - 16, TH - 20), 40, (36, 37, 42))
    d.ellipse((TW // 2 - 32, y0 + 30, TW // 2 + 32, y0 + 94), fill=(40, 100, 230))
    d.polygon([(TW // 2, y0 + 44), (TW // 2 + 18, y0 + 52), (TW // 2 + 14, y0 + 76), (TW // 2, y0 + 84), (TW // 2 - 14, y0 + 76), (TW // 2 - 18, y0 + 52)], fill=BEYAZ)
    d.text((50, y0 + 120), "Bilinmeyen uygulama engellendi", font=font(2, 30), fill=BEYAZ)
    y = y0 + 175
    for s_ in satir:
        d.text((50, y), s_, font=f, fill=(210, 212, 220)); y += 36
    tm = (TW // 2 - 90, TH - 110, TW // 2 + 90, TH - 50)
    ortala(d, TW // 2, TH - 80, "Tamam", font(2, 32), BEYAZ)
    return im, tm

def play_koruma():
    arka = kurulum_ekrani()
    im = Image.blend(arka, Image.new("RGB", arka.size, (0, 0, 0)), 0.55)
    d = ImageDraw.Draw(im)
    x0, y0 = 30, 150
    yuvarlak(d, (x0, y0, TW - 30, TH - 120), 44, (44, 45, 50))
    d.polygon([(TW // 2, y0 + 40), (TW // 2 + 30, y0 + 52), (TW // 2 + 26, y0 + 92), (TW // 2, y0 + 108), (TW // 2 - 26, y0 + 92), (TW // 2 - 30, y0 + 52)], fill=(138, 180, 248))
    ortala(d, TW // 2, y0 + 140, "Google Play Koruma", font(1, 26), (220, 222, 228))
    ortala(d, TW // 2, y0 + 200, "Uygulamanın taranması", font(0, 38), BEYAZ)
    ortala(d, TW // 2, y0 + 248, "öneriliyor", font(0, 38), BEYAZ)
    im.paste(logo(70), (70, y0 + 300), logo(70))
    d.text((160, y0 + 335), "Daltoncycles", font=font(1, 32), fill=BEYAZ, anchor="lm")
    f = font(0, 24)
    y = y0 + 410
    for s_ in sar("Play Koruma bu uygulamayı ilk kez görüyor. Taramak için Google'a gönderebilirsin.", f, TW - 140):
        ortala(d, TW // 2, y, s_, f, (210, 212, 220)); y += 34
    ty = TH - 400
    ortala(d, TW // 2, ty, "Taramadan yükle", font(1, 30), BEYAZ)
    tara = (70, TH - 330, TW - 70, TH - 260)
    yukleme = (70, TH - 240, TW - 70, TH - 170)
    for k, yazi in ((tara, "Uygulamayı tara"), (yukleme, "Uygulamayı yükleme")):
        yuvarlak(d, k, 35, (138, 180, 248))
        ortala(d, TW // 2, (k[1] + k[3]) // 2, yazi, font(1, 28), (20, 40, 90))
    return im, (TW // 2, ty)

def kurulum_ekrani():
    im = bos_ekran((20, 21, 27))
    d = ImageDraw.Draw(im)
    durum_cubugu(d)
    im.paste(logo(170), (TW // 2 - 85, 250), logo(170))
    ortala(d, TW // 2, 480, "Daltoncycles", font(2, 44), BEYAZ)
    return im

def ana_ekran():
    im = Image.new("RGB", (TW, TH), (30, 52, 78))
    arr = np.array(im).astype(np.float32)
    yy = np.linspace(0, 1, TH)[:, None]
    arr = arr * (1 - yy[..., None] * 0.5) + np.array([90, 40, 80]) * yy[..., None] * 0.5
    im = Image.fromarray(arr.clip(0, 255).astype(np.uint8))
    d = ImageDraw.Draw(im)
    durum_cubugu(d)
    ortala(d, TW // 2, 260, "11:42", font(0, 120), BEYAZ)
    renkler = [(80, 160, 230), (60, 190, 120), (235, 110, 80), (150, 120, 230), (240, 170, 60), (90, 200, 200), (220, 90, 150), (130, 130, 140)]
    hedef = None
    for i in range(12):
        r, c = divmod(i, 4)
        x = 55 + c * 128
        y = 620 + r * 170
        if i == 9:
            im.paste(logo(100), (x, y), logo(100))
            ortala(d, x + 50, y + 125, "Daltoncycles", font(0, 18), BEYAZ)
            hedef = (x + 50, y + 50)
        else:
            yuvarlak(d, (x + 4, y + 4, x + 96, y + 96), 26, renkler[i % 8])
    return im, hedef

def izin_ekrani(arka, ad, aciklama):
    ikon = Image.new("RGBA", (80, 80), (0, 0, 0, 0))
    di = ImageDraw.Draw(ikon)
    di.ellipse((0, 0, 80, 80), fill=SARI)
    di.text((40, 42), {"Mikrofon": "M", "Konum": "K", "SMS": "S"}[ad], font=font(3, 40), fill=(17, 17, 17), anchor="mm")
    return pencere(arka, f"{ad} izni", aciklama, [("İzin verme", False), ("İzin ver", True)], ikon=ikon)

def bluetooth_ekrani():
    im = bos_ekran((20, 21, 27))
    d = ImageDraw.Draw(im)
    durum_cubugu(d)
    d.text((40, 120), "Bluetooth", font=font(2, 44), fill=BEYAZ)
    yuvarlak(d, (30, 210, TW - 30, 310), 26, YUZEY)
    d.text((60, 260), "Açık", font=font(1, 30), fill=BEYAZ, anchor="lm")
    t = (TW - 150, 235, TW - 60, 285)
    yuvarlak(d, t, 25, SARI); d.ellipse((t[2] - 44, 241, t[2] - 6, 279), fill=BEYAZ)
    d.text((40, 370), "BAĞLI CİHAZLAR", font=font(1, 22), fill=SOLUK)
    yuvarlak(d, (30, 410, TW - 30, 530), 26, YUZEY)
    d.ellipse((60, 435, 130, 505), fill=SARI)
    ortala(d, 95, 470, "B", font(3, 36), (17, 17, 17))
    d.text((155, 440), "Kask interkomu", font=font(2, 30), fill=BEYAZ)
    d.text((155, 485), "Bağlı · ses ve mikrofon", font=font(0, 23), fill=YESIL)
    return im, (TW // 2, 470)

def guncelleme_ekrani():
    im = ekran_sc("2-sohbet")
    im, dk = pencere(im, "Yeni sürüm hazır", "Daltoncycles'ın yeni sürümü çıktı. Güncellemek için dokun.", [("Sonra", False), ("Güncelle", True)])
    return im, dk[1]

# ------------------------------------------------------------------ cerceve ve sahne

def zemin():
    arr = np.zeros((H, W, 3), np.float32) + np.array(ZEMIN, np.float32)
    yy, xx = np.mgrid[0:H, 0:W]
    p = np.exp(-(((xx - W / 2) / 700) ** 2 + ((yy + 100) / 650) ** 2))
    arr += p[..., None] * np.array([45, 33, 5], np.float32)
    return Image.fromarray(arr.clip(0, 255).astype(np.uint8))

ZEMIN_IM = zemin()

def ust(d, adim):
    im_logo = logo(76)
    return im_logo

def kare(ekran, baslik, adim, altyazi, ust_yazi=None):
    im = ZEMIN_IM.copy()
    d = ImageDraw.Draw(im)
    lg = logo(72)
    im.paste(lg, (60, 60), lg)
    d.text((150, 96), "Daltoncycles", font=font(2, 40), fill=BEYAZ, anchor="lm")
    if adim:
        t = f"ADIM {adim}/4"
        f = font(3, 30)
        en = int(f.getlength(t)) + 50
        yuvarlak(d, (W - 60 - en, 66, W - 60, 126), 30, SARI)
        ortala(d, W - 60 - en // 2, 96, t, f, (17, 17, 17))
    if baslik:
        ortala(d, W // 2, 250, baslik, font(3, 64), BEYAZ)
    if ekran is not None:
        # golge + cerceve
        g = Image.new("RGBA", (W, H), (0, 0, 0, 0))
        gd = ImageDraw.Draw(g)
        gd.rounded_rectangle((TX - CER - 10, TY - CER + 20, TX + TW + CER + 10, TY + TH + CER + 40), 80, fill=(0, 0, 0, 150))
        g = g.filter(ImageFilter.GaussianBlur(30))
        im.paste(g, (0, 0), g)
        d = ImageDraw.Draw(im)
        d.rounded_rectangle((TX - CER, TY - CER, TX + TW + CER, TY + TH + CER), 70, fill=(40, 43, 54))
        d.rounded_rectangle((TX - CER + 4, TY - CER + 4, TX + TW + CER - 4, TY + TH + CER - 4), 66, fill=(8, 8, 10))
        maske = Image.new("L", (TW, TH), 0)
        ImageDraw.Draw(maske).rounded_rectangle((0, 0, TW, TH), 52, fill=255)
        im.paste(ekran, (TX, TY), maske)
    if altyazi and ALTYAZI:
        f = font(2, 48)
        satir = sar(altyazi, f, W - 160)
        yuk = len(satir) * 62 + 50
        y0 = 1880 - yuk if ekran is not None else 1500
        if ekran is not None:
            y0 = min(y0, TY + TH + CER + 30)
            y0 = max(y0, H - 40 - yuk)
        kat = Image.new("RGBA", (W, H), (0, 0, 0, 0))
        ImageDraw.Draw(kat).rounded_rectangle((50, y0, W - 50, y0 + yuk), 34, fill=(0, 0, 0, 205))
        im.paste(kat, (0, 0), kat)
        d = ImageDraw.Draw(im)
        y = y0 + 25 + 31
        for s in satir:
            # anahtar kelimeler sari: 'tirnak' yok, sade beyaz
            ortala(d, W // 2, y, s, f, BEYAZ)
            y += 62
    if ust_yazi:
        ust_yazi(im)
    return im

def dokunus(im, nokta, t, uzun=False):
    """Telefon ekrani koordinatinda dokunma halkasi; t saniye."""
    if nokta is None or t < 0:
        return im
    x, y = TX + nokta[0], TY + nokta[1]
    im = im.copy()
    kat = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    d = ImageDraw.Draw(kat)
    p = (t % 1.3) / 1.3
    r = 30 + 60 * p
    a = int(255 * (1 - p))
    d.ellipse((x - r, y - r, x + r, y + r), outline=SARI + (a,), width=8)
    ic = 34 if not uzun else 34 + 6 * math.sin(t * 6)
    d.ellipse((x - ic, y - ic, x + ic, y + ic), fill=(255, 255, 255, 150), outline=SARI + (255,), width=5)
    im.paste(kat, (0, 0), kat)
    return im

# ------------------------------------------------------------------ sahneler
# Her sahne: cumle listesi -> (ekran, dokunma noktasi) ve baslik

def sc_konum(ad, x, y):
    return (int(x * TW / 320), int(y * TH / 640))

def sahne_tanimlari():
    S = {}
    sohbet0, kb = sohbet_ekrani()
    link = ((kb[0][0] + kb[0][2]) // 2, kb[0][3] - 70)
    sohbet_link, _ = sohbet_ekrani(vurgu=0)
    karsilama = ekran_sc("0-karsilama")
    giris = ekran_sc("1-giris")
    sohbet_ap = ekran_sc("2-sohbet")
    kapali = ekran_sc("3-mikrofon-kapali")

    def baslik_kart(im):
        d = ImageDraw.Draw(im)
        lg = logo(300)
        im.paste(lg, (W // 2 - 150, 430), lg)
        ortala(d, W // 2, 860, "Daltoncycles", font(4, 96), BEYAZ)
        ortala(d, W // 2, 960, "Kurulum ve kullanım", font(1, 50), SARI)
        ortala(d, W // 2, 1080, "4 adımda kur, sonra öğren", font(0, 42), SOLUK)

    def adim_kart(n, ad):
        def ciz(im):
            d = ImageDraw.Draw(im)
            d.ellipse((W // 2 - 190, 520, W // 2 + 190, 900), fill=SARI)
            ortala(d, W // 2, 712, str(n), font(4, 260), (17, 17, 17))
            ortala(d, W // 2, 1040, ad, font(3, 70), BEYAZ)
        return ciz

    S["baslik"] = dict(adim=None, baslik=None, durumlar=[dict(ekran=None, ust=baslik_kart)] * 2)
    S["mesajlar"] = dict(adim=None, baslik="Önce: WhatsApp", durumlar=[
        dict(ekran=sohbet0), dict(ekran=sohbet0)])
    # adim 1
    g1 = sohbet_ekrani(vurgu=0)[0]
    ind, ac = indirme_ekrani()
    uyar, ud = pencere(ind, "Yükleme engellendi", "Güvenlik için bu kaynaktan uygulama yüklenmesine izin verilmiyor.", [("İptal", False), ("Ayarlar", True)])
    ay0, t = ayar_ekrani(False)
    ay1, _ = ayar_ekrani(True)
    kur, kd = pencere(kurulum_ekrani(), "Daltoncycles", "Bu uygulamayı yüklemek istiyor musun?", [("İptal", False), ("Yükle", True)], karart=False, alt=True)
    mrk = lambda k: ((k[0] + k[2]) // 2, (k[1] + k[3]) // 2)
    sengel, stamam = samsung_engel()
    sa1, st = samsung_ayar(True)
    sa0, _ = samsung_ayar(False)
    pk, pkd = play_koruma()
    S["adim1"] = dict(adim=1, baslik="İndir ve kur", durumlar=[
        dict(ekran=None, ust=adim_kart(1, "İndir ve kur")),
        dict(ekran=g1, dokun=link),
        dict(ekran=ind, dokun=mrk(ac)),
        dict(ekran=sengel),
        dict(ekran=[(0, sengel), (0.25, sa1), (0.55, sa0)], dokun=None, adimli=[(0, mrk(stamam)), (0.25, mrk(st))]),
        dict(ekran=uyar),
        dict(ekran=[(0, ay0), (0.45, ay1)], dokun=mrk(t)),
        dict(ekran=kur, dokun=mrk(kd[1])),
        dict(ekran=pk),
        dict(ekran=pk, dokun=pkd),
    ])
    bitti, bd = pencere(kurulum_ekrani(), "Uygulama yüklendi", "Daltoncycles telefonuna yüklendi.", [("Bitti", False), ("Aç", True)], karart=False, alt=True)
    ana, hedef = ana_ekran()
    S["adim2"] = dict(adim=2, baslik="Uygulamayı aç", durumlar=[
        dict(ekran=None, ust=adim_kart(2, "Uygulamayı aç")),
        dict(ekran=bitti, dokun=mrk(bd[1])),
        dict(ekran=ana, dokun=hedef),
    ])
    s3, k3 = sohbet_ekrani(vurgu=1)
    s3m, k3m = sohbet_ekrani(vurgu=1, menu=True)
    S["adim3"] = dict(adim=3, baslik="Kodu kopyala", durumlar=[
        dict(ekran=None, ust=adim_kart(3, "Kodu kopyala")),
        dict(ekran=sohbet0),
        dict(ekran=s3, dokun=mrk(k3[1]), uzun=True),
        dict(ekran=s3m, dokun=mrk(k3m[3])),
    ])
    k = lambda x, y: (30 + x // 2, y // 2)   # 1080x2400 ekran koordinati -> telefon alani
    yapistir = k(540, 1161)
    baglan = k(540, 1770)
    mik, _ = izin_ekrani(giris, "Mikrofon", "Daltoncycles ses kaydetsin mi? Konuşabilmen için gerekli.")
    kon, _ = izin_ekrani(giris, "Konum", "Daltoncycles konumuna erişsin mi? Harita için gerekli.")
    sms, sd = izin_ekrani(giris, "SMS", "Daltoncycles SMS göndersin mi? Kaza olursa haber vermek için.")
    izin_ver = mrk(sd[1])

    def kullanim_kart(im):
        d = ImageDraw.Draw(im)
        d.ellipse((W // 2 - 190, 520, W // 2 + 190, 900), fill=SARI)
        ortala(d, W // 2, 712, "?", font(4, 240), (17, 17, 17))
        ortala(d, W // 2, 1040, "Nasıl kullanılır", font(3, 70), BEYAZ)
        ortala(d, W // 2, 1130, "Sohbetten Android Auto'ya", font(0, 42), SOLUK)

    kapak = Image.open(os.path.join(SS, "13-kapak-harita.png")).convert("RGB")

    def auto_kart(im):
        d = ImageDraw.Draw(im)
        ortala(d, W // 2, 250, "Android Auto", font(3, 64), BEYAZ)
        ortala(d, W // 2, 330, "Müzik bölümünde", font(1, 44), SARI)
        en = 640
        boy = int(en * kapak.height / kapak.width)
        a = kapak.resize((en, boy), Image.LANCZOS)
        x0, y0 = (W - en) // 2, 470
        d.rounded_rectangle((x0 - 20, y0 - 20, x0 + en + 20, y0 + boy + 20), 40, fill=(40, 43, 54))
        maske = Image.new("L", (en, boy), 0)
        ImageDraw.Draw(maske).rounded_rectangle((0, 0, en, boy), 26, fill=255)
        im.paste(a, (x0, y0), maske)
        y = y0 + boy + 110
        for satir in ("Sohbete bağlan · Mikrofon", "Hızlı mesaj · Mola · Acil yardım"):
            ortala(d, W // 2, y, satir, font(1, 44), BEYAZ); y += 70

    S["adim4"] = dict(adim=4, baslik="Davet ve bağlan", durumlar=[
        dict(ekran=None, ust=adim_kart(4, "Davet ve bağlan")),
        dict(ekran=karsilama),
        dict(ekran=karsilama, dokun=yapistir),
        dict(ekran=giris),
        dict(ekran=giris, dokun=baglan),
        dict(ekran=[(0, mik), (0.33, kon), (0.66, sms)], dokun=izin_ver),
        dict(ekran=[(0, mik), (0.33, kon), (0.66, sms)]),
    ])
    S["sohbet"] = dict(adim=None, baslik="Gruptasın!", durumlar=[
        dict(ekran=sohbet_ap),
        dict(ekran=None, ust=kullanim_kart),
    ])
    harita_panel = ekran_sc("37-harita-panel")
    harita = ekran_sc("11-harita")
    hizli = ekran_sc("17-hizli-mesaj")
    radar = ekran_sc("30-grup-radari")
    fis = ekran_sc("19-fisilti")
    rota = ekran_sc("21-aile")
    rotalar = ekran_sc("32-rotalar-menu")
    aile = ekran_sc("21-aile")
    aile_s = ekran_sc("22-aile-sayfasi")
    acil_diger = ekran_sc("38-acil-diger")
    acil_harita = ekran_sc("16-acil-harita")
    kaza = ekran_sc("14-kaza-geri-sayim")
    prova = ekran_sc("27-kaza-prova")
    ayar = ekran_sc("4-ayarlar")
    guncel = ekran_sc("31-ana-harita")
    acil_sor, asd = pencere(sohbet_ap, "Acil yardım", "Gruptaki herkese \"acil durum var\" mesajı ve konumun gidecek. Gönderilsin mi?", [("Vazgeç", False), ("Gönder", True)])
    MENU = {"sohbet": k(108, 2190), "harita": k(322, 2190), "grup": k(540, 2190), "rotalar": k(756, 2190), "ayarlar": k(972, 2190)}
    S["ana"] = dict(adim=None, baslik="Sohbet ekranı", durumlar=[
        dict(ekran=sohbet_ap, dokun=k(540, 1740)),
        dict(ekran=[(0, sohbet_ap), (0.25, kapali), (0.8, sohbet_ap)], dokun=k(540, 1740)),
        dict(ekran=sohbet_ap, adimli=[(0, k(312, 1740)), (0.5, k(762, 1740))]),
    ])
    S["menu"] = dict(adim=None, baslik="Alt menü", durumlar=[
        dict(ekran=sohbet_ap, adimli=[(0, MENU["sohbet"]), (0.5, MENU["ayarlar"])]),
        dict(ekran=[(0, sohbet_ap), (0.2, harita_panel), (0.4, radar), (0.6, rotalar), (0.8, ayar)],
             adimli=[(0, MENU["harita"]), (0.2, MENU["grup"]), (0.4, MENU["rotalar"]), (0.6, MENU["ayarlar"]), (0.8, None)]),
    ])
    S["harita"] = dict(adim=None, baslik="Harita", durumlar=[
        dict(ekran=sohbet_ap, dokun=MENU["harita"]),
        dict(ekran=harita_panel),
        dict(ekran=harita),
    ])
    S["hizli"] = dict(adim=None, baslik="Hızlı mesaj", durumlar=[
        dict(ekran=sohbet_ap, dokun=k(318, 1572)),
        dict(ekran=hizli, dokun=k(540, 1473)),
    ])
    S["grup"] = dict(adim=None, baslik="Grup", durumlar=[
        dict(ekran=sohbet_ap, dokun=MENU["grup"]),
        dict(ekran=radar),
    ])
    S["fisilti"] = dict(adim=None, baslik="Fısıltı", durumlar=[
        dict(ekran=radar),
        dict(ekran=fis, dokun=k(540, 1482)),
    ])
    S["rota"] = dict(adim=None, baslik="Rota", durumlar=[
        dict(ekran=rota, dokun=k(540, 1466)),
        dict(ekran=rota, dokun=k(840, 1216)),
        dict(ekran=rotalar, dokun=k(900, 1395)),
    ])
    S["aile"] = dict(adim=None, baslik="Aile linki", durumlar=[
        dict(ekran=sohbet_ap, dokun=k(816, 1572)),
        dict(ekran=aile_s),
        dict(ekran=aile, dokun=k(816, 1330)),
    ])
    S["acil"] = dict(adim=None, baslik="Acil yardım", durumlar=[
        dict(ekran=sohbet_ap, dokun=k(330, 1996)),
        dict(ekran=acil_sor, dokun=mrk(asd[1])),
        dict(ekran=[(0, acil_diger), (0.5, acil_harita)]),
    ])
    S["kaza"] = dict(adim=None, baslik="Kaza uyarısı", durumlar=[
        dict(ekran=kaza),
        dict(ekran=kaza, dokun=k(540, 1520)),
        dict(ekran=kaza),
        dict(ekran=[(0, sohbet_ap), (0.25, ayar), (0.6, prova)], adimli=[(0, MENU["ayarlar"]), (0.25, None)]),
    ])
    S["auto"] = dict(adim=None, baslik=None, durumlar=[
        dict(ekran=None, ust=auto_kart),
        dict(ekran=None, ust=auto_kart),
    ])
    S["cikis"] = dict(adim=None, baslik="Çıkış", durumlar=[
        dict(ekran=sohbet_ap, dokun=k(830, 1996)),
    ])
    bt, btn = bluetooth_ekrani()

    def ipucu_kart(im):
        d = ImageDraw.Draw(im)
        d.ellipse((W // 2 - 190, 520, W // 2 + 190, 900), fill=SARI)
        ortala(d, W // 2, 712, "!", font(4, 240), (17, 17, 17))
        ortala(d, W // 2, 1040, "İpuçları", font(3, 70), BEYAZ)

    S["ipucu"] = dict(adim=None, baslik="Son bir şey", durumlar=[
        dict(ekran=None, ust=ipucu_kart),
        dict(ekran=bt, dokun=btn),
        dict(ekran=guncel, dokun=k(540, 368)),
    ])

    def son_kart(im):
        d = ImageDraw.Draw(im)
        lg = logo(260)
        im.paste(lg, (W // 2 - 130, 480), lg)
        ortala(d, W // 2, 880, "İyi yolculuklar!", font(4, 90), SARI)
        ortala(d, W // 2, 990, "Yolda görüşürüz", font(1, 48), BEYAZ)
        ortala(d, W // 2, 1840, "Developed by Mustafa Emre KARTAL", font(0, 30), SOLUK)

    S["son"] = dict(adim=None, baslik=None, durumlar=[dict(ekran=None, ust=son_kart)])
    return S

# ------------------------------------------------------------------ cizim

def sahne_kareleri(ad, tanim):
    cumleler = METIN[ad]
    durumlar = tanim["durumlar"]
    assert len(durumlar) >= len(cumleler), (ad, len(durumlar), len(cumleler))
    parcalar = []
    for i, c in enumerate(cumleler):
        sure = cumle_suresi(ad, i, len(cumleler))
        parcalar.append((c, sure, durumlar[i]))
    return parcalar

def cumle_suresi(ad, i, n):
    if SAHNE_SES:  # sahne tek parca okunuyor: cumle aralari sesin icinde, sahne sonunda kisa nefes
        sure = SURE[f"{ad}-{i}"] + (0.6 if i == n - 1 else 0)
    else:
        sure = SURE[f"{ad}-{i}"] + ARA + (0.6 if ad == "baslik" and i == 0 else 0)
    if ad == "son" and i == n - 1:
        sure += 1.5
    return sure


def cizdir(ad, tanim, onizleme=None):
    parcalar = sahne_kareleri(ad, tanim)
    gecici = os.path.join(CIKTI, f"{ad}.tmp.mp4")
    son = os.path.join(CIKTI, f"{ad}.mp4")
    if onizleme is None:
        p = subprocess.Popen(["ffmpeg", "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", f"{W}x{H}", "-r", str(FPS), "-i", "-",
                              "-c:v", "libx264", "-preset", "veryfast", "-crf", "20", "-pix_fmt", "yuv420p", "-r", str(FPS), gecici], stdin=subprocess.PIPE)
    onceki = None
    toplam = 0
    for (c, sure, dur) in parcalar:
        n = int(round(sure * FPS))
        ekranlar = dur.get("ekran")
        if not isinstance(ekranlar, list):
            ekranlar = [(0, ekranlar)]
        temel = {}
        for oran, e in ekranlar:
            temel[oran] = kare(e, tanim["baslik"] if e is not None else None, tanim["adim"], c, dur.get("ust"))
        for k in range(n):
            t = k / FPS
            oran = max(o for o, _ in ekranlar if o * sure <= t + 1e-6)
            im = temel[oran]
            if dur.get("adimli"):
                bas, nk = max((b, n_) for b, n_ in dur["adimli"] if b * sure <= t + 1e-6)
                im = dokunus(im, nk, t - bas * sure - 0.3)
            elif dur.get("dokun") is not None:
                im = dokunus(im, dur["dokun"], t - 0.5, dur.get("uzun", False))
            # durum degisiminde 8 karelik yumusak gecis
            if onceki is not None and k < 8:
                im = Image.blend(onceki, im, (k + 1) / 8)
            if onizleme is not None:
                if toplam + k in onizleme:
                    im.save(os.path.join(CIKTI, f"onizleme-{ad}-{toplam + k}.jpg"), quality=88)
            else:
                p.stdin.write(im.tobytes())
            if k == n - 1:
                onceki = im
        toplam += n
    if onizleme is None:
        p.stdin.close()
        if p.wait() != 0:
            sys.exit("ffmpeg hata: " + ad)
        os.replace(gecici, son)
    return toplam

def oku(yol):
    with wave.open(yol) as w:
        hz = w.getframerate()
        x = np.frombuffer(w.readframes(w.getnframes()), np.int16).astype(np.float32)
    return np.interp(np.arange(int(len(x) * 48000 / hz)) * hz / 48000, np.arange(len(x)), x)


def ses_yap(sira):
    """Goruntuyle ayni kare zamanlamasiyla sesi birlestirir (48 kHz)."""
    parca = []
    for ad in sira:
        n = len(METIN[ad])
        kareler = [int(round(cumle_suresi(ad, i, n) * FPS)) for i in range(n)]
        if SAHNE_SES:
            x = oku(os.path.join(SES, f"{ad}.wav"))
            hedef = int(round(sum(kareler) / FPS * 48000))
            y = np.zeros(hedef, np.float32)
            y[:min(len(x), hedef)] = x[:hedef]
            parca.append(y)
        else:
            for i in range(n):
                x = oku(os.path.join(SES, f"{ad}-{i}.wav"))
                hedef = int(round(kareler[i] / FPS * 48000))
                y = np.zeros(hedef, np.float32)
                y[:min(len(x), hedef)] = x[:hedef]
                parca.append(y)
    s = np.concatenate(parca)
    s = s / max(1, np.abs(s).max()) * 30000
    with wave.open(os.path.join(CIKTI, "ses.wav"), "wb") as w:
        w.setnchannels(1); w.setsampwidth(2); w.setframerate(48000)
        w.writeframes(s.astype(np.int16).tobytes())


SIRA = ["baslik", "mesajlar", "adim1", "adim2", "adim3", "adim4", "sohbet", "ana", "menu", "harita", "hizli", "grup", "fisilti", "rota", "aile", "acil", "kaza", "auto", "cikis", "ipucu", "son"]

if __name__ == "__main__":
    S = sahne_tanimlari()
    if len(sys.argv) > 1 and sys.argv[1] == "onizle":
        for ad in sys.argv[2:]:
            parcalar = sahne_kareleri(ad, S[ad])
            secim, t = set(), 0
            for (c, sure, d) in parcalar:
                n = int(round(sure * FPS)); secim.add(t + int(n * 0.6)); t += n
            cizdir(ad, S[ad], onizleme=secim)
        sys.exit()
    for ad in SIRA:
        n = cizdir(ad, S[ad])
        print(ad, round(n / FPS, 1), "sn", flush=True)
    ses_yap(SIRA)
    with open(os.path.join(CIKTI, "liste.txt"), "w") as f:
        for ad in SIRA:
            f.write(f"file '{ad}.mp4'\n")
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "concat", "-safe", "0", "-i", os.path.join(CIKTI, "liste.txt"), "-c", "copy", os.path.join(CIKTI, "goruntu.mp4")], check=True)
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", os.path.join(CIKTI, "goruntu.mp4"), "-i", os.path.join(CIKTI, "ses.wav"),
                    "-map", "0:v", "-map", "1:a", "-c:v", "copy", "-c:a", "aac", "-b:a", "128k", "-shortest", "-movflags", "+faststart",
                    os.path.join(CIKTI, "Daltoncycles-kurulum.tmp.mp4")], check=True)
    os.replace(os.path.join(CIKTI, "Daltoncycles-kurulum.tmp.mp4"), os.path.join(CIKTI, "Daltoncycles-kurulum.mp4"))
    print("TAMAM")
