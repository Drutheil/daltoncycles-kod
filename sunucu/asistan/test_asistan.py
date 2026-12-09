"""Asistan uctan uca testi: gercek LiveKit sunucusu, sahte Groq.

  python3 test_asistan.py --sunucu ws://127.0.0.1:7880 --asistan http://127.0.0.1:8091 --groq-port 18099
Asistan ayrica --groq-adres http://127.0.0.1:18099 ile calistirilmis olmalidir.
"""
import argparse
import asyncio
import base64
import hashlib
import hmac
import json
import sys
import threading
import time
import urllib.request
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer


istekler = []
duyulacak = ["Bugün yollar çok güzel", "Dalton saat kaç?", "Merhaba arkadaşlar nasılsınız", "Dalton", "Ali nerede?", "Dalton çık"]


class SahteGroq(BaseHTTPRequestHandler):
    def log_message(self, *a):
        pass

    def do_GET(self):
        ok = self.headers.get("Authorization") == "Bearer test-anahtar"
        g = json.dumps({"data": [{"id": m} for m in ("whisper-large-v3", "openai/gpt-oss-120b", "meta-llama/llama-prompt-guard-2-22m")]}).encode()
        self.send_response(200 if ok else 401)
        self.send_header("Content-Length", str(len(g)))
        self.end_headers()
        self.wfile.write(g)

    def do_POST(self):
        govde = self.rfile.read(int(self.headers.get("Content-Length") or 0))
        if self.headers.get("Authorization") != "Bearer test-anahtar":
            self.send_response(401); self.end_headers(); return
        if self.path.endswith("/audio/transcriptions"):
            assert b"whisper-large-v3\r\n" in govde and b"RIFF" in govde and b"WAVE" in govde, govde[:300]
            metin = duyulacak.pop(0) if duyulacak else "bos"
            istekler.append(("stt", metin))
            cevap = {"text": metin}
        else:
            j = json.loads(govde)
            if j.get("model") != "openai/gpt-oss-120b" or j.get("reasoning_effort") != "low":
                self.send_response(404); self.end_headers(); return
            istekler.append(("llm", j))
            cevap = {"choices": [{"message": {"content": "Saat **tam** öğlen, Emre."}}]}
        g = json.dumps(cevap).encode()
        self.send_response(200)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(g)))
        self.end_headers()
        self.wfile.write(g)


def b64(b):
    return base64.urlsafe_b64encode(b).rstrip(b"=").decode()


def jeton(kimlik, ad, metadata=None):
    bas = b64(b'{"alg":"HS256","typ":"JWT"}')
    g = {"iss": "devkey", "sub": kimlik, "name": ad, "exp": int(time.time()) + 3600,
         "video": {"roomJoin": True, "room": "daltoncycles", "canPublish": True, "canSubscribe": True, "canPublishData": True}}
    if metadata:
        g["metadata"] = metadata
    govde = b64(json.dumps(g).encode())
    return f"{bas}.{govde}." + b64(hmac.new(b"secret", f"{bas}.{govde}".encode(), hashlib.sha256).digest())


def post(adres, veri):
    try:
        with urllib.request.urlopen(urllib.request.Request(adres, json.dumps(veri).encode(), {"Content-Type": "application/json"}), timeout=10) as c:
            return c.status
    except urllib.error.HTTPError as e:
        return e.code


async def bekle(ne, kosul, sure=30):
    son = time.time() + sure
    while time.time() < son:
        if kosul():
            return
        await asyncio.sleep(0.2)
    raise AssertionError(f"{ne} olmadi; istekler={[i[0] for i in istekler]}")


async def ana(x):
    global np, rtc
    import numpy as np
    from livekit import rtc
    srv = ThreadingHTTPServer(("127.0.0.1", x.groq_port), SahteGroq)
    threading.Thread(target=srv.serve_forever, daemon=True).start()

    yon = jeton("y-emre", "Emre", "yonetici")
    with urllib.request.urlopen(x.asistan + "/durum") as c:
        anahtar_var = json.loads(c.read())["anahtar"]
    if not anahtar_var:
        assert post(x.asistan + "/cagir", {"jeton": yon}) == 409, "anahtarsiz cagrilamamali"
    assert post(x.asistan + "/anahtar", {"jeton": jeton("u-ali", "Ali"), "anahtar": "test-anahtar"}) == 403
    assert post(x.asistan + "/anahtar", {"jeton": yon, "anahtar": "yanlis"}) == 400
    assert post(x.asistan + "/anahtar", {"jeton": yon, "anahtar": " test-anahtar \n"}) == 200
    with urllib.request.urlopen(x.asistan + "/durum") as c:
        assert json.loads(c.read())["anahtar"] is True
    assert post(x.asistan + "/cagir", {"jeton": jeton("u-ali", "Ali")}) == 403, "yonetici olmayan cagiramamali"
    assert post(x.asistan + "/cagir", {"jeton": jeton("u-ali", "Ali", "yetkili")}) == 403

    async def katil(kimlik, ad):
        oda = rtc.Room()
        await oda.connect(x.sunucu, jeton(kimlik, ad))
        kaynak = rtc.AudioSource(48000, 1)
        iz = rtc.LocalAudioTrack.create_audio_track("mik", kaynak)
        await oda.local_participant.publish_track(iz, rtc.TrackPublishOptions(source=rtc.TrackSource.SOURCE_MICROPHONE))
        return oda, kaynak

    emre, emre_ses = await katil("y-emre", "Emre")
    duyulan = {"enerji": 0.0}

    async def dinle(iz):
        async for o in rtc.AudioStream(iz, sample_rate=48000, num_channels=1):
            a = np.frombuffer(o.frame.data, dtype=np.int16).astype(np.float32)
            duyulan["enerji"] = max(duyulan["enerji"], float(np.sqrt(np.mean(a ** 2))) if len(a) else 0)

    @emre.on("track_subscribed")
    def _(iz, pub, kisi):
        if kisi.identity == "asistan":
            asyncio.ensure_future(dinle(iz))

    # Sessizlik akisi (asistan ses izi bos kalmasin)
    sus = {"devam": True, "konus": 0}

    async def mikrofon():
        t = 0
        while sus["devam"]:
            if sus["konus"] > 0:
                n = np.arange(t, t + 480)
                p = (np.sin(2 * np.pi * 220 * n / 48000) * 8000 + np.random.randn(480) * 2000).astype(np.int16)
                sus["konus"] -= 1
            else:
                p = (np.random.randn(480) * 30).astype(np.int16)
            t += 480
            await emre_ses.capture_frame(rtc.AudioFrame(p.tobytes(), 48000, 1, 480))

    mik = asyncio.ensure_future(mikrofon())
    konumcular = []

    async def konum_yolla(oda, a, o):
        while True:
            try:
                await oda.local_participant.publish_data(json.dumps({"t": "k", "a": a, "o": o, "h": 0, "y": 0}).encode(), reliable=False, topic="konum")
            except Exception:
                pass
            await asyncio.sleep(1)

    konumcular.append(asyncio.ensure_future(konum_yolla(emre, 41.0422, 29.0061)))

    assert post(x.asistan + "/cagir", {"jeton": jeton("y-emre", "Emre", "yonetici")}) == 200
    await bekle("asistan odaya girdi", lambda: "asistan" in [p.identity for p in emre.remote_participants.values()], 20)
    await bekle("karsilama sesi", lambda: duyulan["enerji"] > 1500, 20)
    print("karsilama duyuldu", flush=True)
    await asyncio.sleep(4)

    async def soyle(sn=1.5):
        sus["konus"] = int(sn * 100)
        await bekle("konusma bitti", lambda: sus["konus"] == 0, 10)

    # 0) Yalnizken bile "Dalton" denmezse cevap yok
    await soyle()
    await bekle("ilk yazi", lambda: len([i for i in istekler if i[0] == "stt"]) >= 1, 15)
    await asyncio.sleep(2)
    assert not any(i[0] == "llm" for i in istekler), "Dalton denmeden cevap vermemeli"

    # 1) Yalnizken "Dalton saat kac" -> cevap
    duyulan["enerji"] = 0
    await soyle()
    await bekle("cevap istegi", lambda: any(i[0] == "llm" for i in istekler), 20)
    llm = [i[1] for i in istekler if i[0] == "llm"][-1]
    sistem = llm["messages"][0]["content"]
    assert "Emre" in sistem and "Sohbetteki kişiler" in sistem, sistem
    assert llm["messages"][-1]["content"] == "Emre: saat kaç?", llm["messages"][-1]
    print("baglam:\n" + sistem.split("Şu anki durum:")[1], flush=True)
    await bekle("cevap sesi", lambda: duyulan["enerji"] > 1500, 15)
    await asyncio.sleep(5)

    # 2) Ali katilir: artik uyanma kelimesi olmadan cevap yok
    ali, ali_ses = await katil("u-ali", "Ali")
    konumcular.append(asyncio.ensure_future(konum_yolla(ali, 41.03, 29.0)))
    await asyncio.sleep(2)
    onceki = len([i for i in istekler if i[0] == "llm"])
    await soyle()
    await bekle("ikinci yazi", lambda: len([i for i in istekler if i[0] == "stt"]) >= 3, 15)
    await asyncio.sleep(2)
    assert len([i for i in istekler if i[0] == "llm"]) == onceki, "uyanma kelimesi yokken cevap vermemeli"

    # 3) Sadece "Dalton" -> "Efendim?", sonra soru uyanmasiz gelir
    duyulan["enerji"] = 0
    await soyle(1.0)
    await bekle("efendim", lambda: duyulan["enerji"] > 1500, 15)
    await asyncio.sleep(3)
    await soyle()
    await bekle("Ali sorusu cevaplandi", lambda: len([i for i in istekler if i[0] == "llm"]) == onceki + 1, 20)
    sistem = [i[1] for i in istekler if i[0] == "llm"][-1]["messages"][0]["content"]
    assert "Ali, Emre'a göre" in sistem and "güney" in sistem, sistem
    await asyncio.sleep(5)

    # 4) "Dalton cik" -> odadan cikar
    await soyle()
    await bekle("asistan cikti", lambda: "asistan" not in [p.identity for p in emre.remote_participants.values()], 25)
    with urllib.request.urlopen(x.asistan + "/durum") as c:
        assert json.loads(c.read())["odada"] is False

    # 5) Tekrar cagir, uygulamadaki "gonder" ile cikar
    assert post(x.asistan + "/cagir", {"jeton": jeton("y-emre", "Emre", "yonetici")}) == 200
    await bekle("tekrar girdi", lambda: "asistan" in [p.identity for p in emre.remote_participants.values()], 20)
    assert post(x.asistan + "/gonder", {"jeton": jeton("y-emre", "Emre", "yonetici")}) == 200
    await bekle("gonderilince cikti", lambda: "asistan" not in [p.identity for p in emre.remote_participants.values()], 25)

    sus["devam"] = False
    mik.cancel()
    for k in konumcular:
        k.cancel()
    await emre.disconnect()
    await ali.disconnect()
    print("ASISTAN TESTI TAMAM", flush=True)


if __name__ == "__main__":
    p = argparse.ArgumentParser()
    p.add_argument("--sunucu", default="ws://127.0.0.1:7880")
    p.add_argument("--asistan", default="http://127.0.0.1:8091")
    p.add_argument("--groq-port", type=int, default=18099)
    p.add_argument("--sadece-sahte", action="store_true", help="sadece sahte Groq'u calistir")
    x = p.parse_args()
    if x.sadece_sahte:
        ThreadingHTTPServer(("127.0.0.1", x.groq_port), SahteGroq).serve_forever()
    asyncio.run(ana(x))
    sys.exit(0)
