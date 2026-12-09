"""Seslendirme: Microsoft Edge'in dogal Turkce sesi; her sahne tek parca okunur (akici),
cumle baslangiclari SentenceBoundary ile alinir. Olmazsa cumle cumle Piper."""
import asyncio, json, os, subprocess, sys, wave

SES = os.environ.get("SES", "tr-TR-AhmetNeural")
metin = json.load(open("metin.json", encoding="utf-8"))
os.makedirs("ses", exist_ok=True)


def wav_sure(yol):
    with wave.open(yol) as w:
        return w.getnframes() / w.getframerate()


async def sahne_oku(ad, cumleler):
    for deneme in range(4):
        try:
            veri, sinirlar = bytearray(), []
            async for p in edge_tts.Communicate(" ".join(cumleler), SES, rate="+2%", boundary="WordBoundary").stream():
                if p["type"] == "audio":
                    veri += p["data"]
                elif p["type"] in ("SentenceBoundary", "WordBoundary"):
                    sinirlar.append((p["offset"] / 1e7, p["text"]))
            break
        except Exception as e:
            print("tekrar:", e)
            await asyncio.sleep(3)
    open(f"ses/{ad}.mp3", "wb").write(veri)
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", f"ses/{ad}.mp3", "-ac", "1", "-ar", "24000", f"ses/{ad}.wav"], check=True)
    os.remove(f"ses/{ad}.mp3")
    toplam = wav_sure(f"ses/{ad}.wav")
    # Her cumlenin baslangici: kelime sayarak (Edge her kelime icin sinir verir)
    kelimeler = [len([k for k in c.split() if any(ch.isalnum() for ch in k)]) for c in cumleler]
    baslar, sayac = [0.0], 0
    for n in kelimeler[:-1]:
        sayac += n
        if sayac < len(sinirlar) and len(sinirlar) >= sum(kelimeler) - 2:
            baslar.append(max(sinirlar[sayac][0] - 0.08, baslar[-1] + 0.3))
        else:
            baslar.append(baslar[-1] + toplam * n / sum(kelimeler))
    print(ad, "kelime", sum(kelimeler), "sinir", len(sinirlar))
    return toplam, baslar


async def edge():
    sonuc = {}
    for ad, cumleler in metin.items():
        toplam, baslar = await sahne_oku(ad, cumleler)
        for i in range(len(cumleler)):
            son = baslar[i + 1] if i + 1 < len(baslar) else toplam
            sonuc[f"{ad}-{i}"] = round(son - baslar[i], 3)
        print(ad, round(toplam, 1), [round(b, 1) for b in baslar])
    return sonuc


try:
    import edge_tts
    sureler = asyncio.run(edge())
    sureler["_kaynak"] = SES
    sureler["_sahne"] = 1
except Exception as e:
    print("Edge sesi olmadi, Piper:", e)
    from piper import PiperVoice, SynthesisConfig
    v = PiperVoice.load(sys.argv[1])
    sureler = {}
    for ad, cumleler in metin.items():
        for i, c in enumerate(cumleler):
            with wave.open(f"ses/{ad}-{i}.wav", "wb") as w:
                v.synthesize_wav(c, w, syn_config=SynthesisConfig(length_scale=1.15))
            sureler[f"{ad}-{i}"] = wav_sure(f"ses/{ad}-{i}.wav")
    sureler["_kaynak"] = "piper"
json.dump(sureler, open("ses/sureler.json", "w"), indent=1)
