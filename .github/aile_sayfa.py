# Aile takip sayfasini gercek tarayicida acar: konum gelir, isaret ve yazi gorunur.
import base64, hashlib, hmac, json, time, urllib.request
from playwright.sync_api import sync_playwright

def b64(b): return base64.urlsafe_b64encode(b).rstrip(b"=").decode()
h = b64(json.dumps({"alg": "HS256", "typ": "JWT"}).encode())
g = b64(json.dumps({"iss": "devkey", "sub": "u-emre", "name": "Emre", "exp": int(time.time()) + 3600}).encode())
jwt = f"{h}.{g}." + b64(hmac.new(b"secret", f"{h}.{g}".encode(), hashlib.sha256).digest())

def post(yol, veri):
    r = urllib.request.Request("http://127.0.0.1:8090" + yol, json.dumps(veri).encode(), {"Content-Type": "application/json"})
    return json.loads(urllib.request.urlopen(r).read())

for _ in range(20):
    try:
        urllib.request.urlopen("http://127.0.0.1:8090/saglik"); break
    except Exception: time.sleep(0.5)
c = post("/ac", {"jeton": jwt, "saat": 12})
post("/k/" + c["kod"], {"yaz": c["yaz"], "a": 41.0422, "o": 29.0061, "h": 84})
with sync_playwright() as p:
    b = p.chromium.launch()
    s = b.new_page(viewport={"width": 412, "height": 860}, device_scale_factor=2)
    s.goto("http://127.0.0.1:8090/" + c["kod"])
    s.wait_for_function("document.getElementById('bilgi').textContent.includes('km/s')", timeout=20000)
    s.wait_for_selector(".isaret", timeout=20000)
    time.sleep(4)  # harita karolari
    s.mouse.wheel(0, 1500); time.sleep(1.5)
    z0 = s.evaluate("harita.getZoom()")
    s.click("#ortala"); time.sleep(3)
    z1 = s.evaluate("harita.getZoom()")
    mrk = s.evaluate("harita.getCenter().toArray()")
    print("zoom", z0, "->", z1, mrk)
    assert z1 > z0 + 1 and abs(mrk[0] - 29.0061) < 0.001 and abs(mrk[1] - 41.0422) < 0.001
    s.screenshot(path="22-aile-sayfasi.png")
    metin = s.inner_text("#kart")
    print(metin)
    assert "Emre" in metin and "84 km/s" in metin
    post("/kapat/" + c["kod"], {"yaz": c["yaz"]})
    s.wait_for_selector("#bitti", state="visible", timeout=10000)
    s.screenshot(path="23-aile-bitti.png")
    b.close()
print("AILE SAYFASI TAMAM")
