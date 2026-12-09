package com.daltoncycles.interkom

import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Yol uzerinde uyarilacak bir nokta (radar, IBB duyurusu, cekmeyen yer). */
data class YolNoktasi(val id: String, val nokta: Nokta, val metin: String = "")

/** Hareket yonu: son ~25 m'lik yer degistirmeden hesaplanir. */
class YonTakip(private val enAz: Double = 25.0) {
    private var onceki: Nokta? = null
    /** Derece (0 = kuzey, 90 = dogu). Henuz bilinmiyorsa null. */
    var yon: Double? = null
        private set

    fun guncelle(n: Nokta) {
        val o = onceki
        if (o == null) { onceki = n; return }
        if (Rota.mesafe(o, n) >= enAz) {
            yon = Yolda.yonAci(o, n)
            onceki = n
        }
    }
}

/**
 * Onumuzdeki noktalari bir kez uyarir. Nokta menzil x 2'den uzaga dusunce tekrar uyarilabilir
 * (ayni yoldan geri donuste ya da ertesi gun).
 */
class OnUyari(private val menzil: Double, private val aci: Double = 50.0) {
    private val uyarilan = HashSet<String>()

    /** Onde ve menzil icindeki, henuz uyarilmamis en yakin nokta ve uzakligi. */
    fun bak(ben: Nokta, yon: Double?, noktalar: List<YolNoktasi>): Pair<YolNoktasi, Double>? {
        var en: Pair<YolNoktasi, Double>? = null
        for (p in noktalar) {
            // Hizli eleme: ~0,1 derece (yaklasik 10 km) disini hic hesaplama
            if (abs(p.nokta.lat - ben.lat) > 0.1 || abs(p.nokta.lon - ben.lon) > 0.13) {
                uyarilan.remove(p.id)
                continue
            }
            val m = Rota.mesafe(ben, p.nokta)
            if (m > menzil * 2) { uyarilan.remove(p.id); continue }
            if (m > menzil || p.id in uyarilan) continue
            // Cok yakindaysa (50 m) yon onemsiz; uzaktaysa onumuzde olmali
            if (m > 50) {
                if (yon == null) continue
                if (Yolda.aciFarki(yon, Yolda.yonAci(ben, p.nokta)) > aci) continue
            }
            if (en == null || m < en.second) en = p to m
        }
        en?.let { uyarilan.add(it.first.id) }
        return en
    }
}

object Yolda {
    fun yonAci(a: Nokta, b: Nokta): Double {
        val f1 = Math.toRadians(a.lat)
        val f2 = Math.toRadians(b.lat)
        val dl = Math.toRadians(b.lon - a.lon)
        val y = sin(dl) * cos(f2)
        val x = cos(f1) * sin(f2) - sin(f1) * cos(f2) * cos(dl)
        return (Math.toDegrees(atan2(y, x)) + 360) % 360
    }

    fun aciFarki(a: Double, b: Double): Double {
        val d = abs(a - b) % 360
        return if (d > 180) 360 - d else d
    }

    /** "300 metre" gibi okunacak yuvarlak uzaklik. */
    fun okunur(m: Double): String = when {
        m < 100 -> "Hemen ileride"
        m < 1000 -> "${(Math.round(m / 100) * 100)} metre ileride"
        else -> String.format(java.util.Locale("tr"), "%.1f kilometre ileride", m / 1000).replace(",0 ", " ")
    }

    fun turkiyede(n: Nokta) = n.lat in 35.5..42.5 && n.lon in 25.5..45.0

    fun istanbulda(n: Nokta) = n.lat in 40.75..41.6 && n.lon in 27.9..29.95
}

/** EGM'nin yayimladigi elektronik denetleme (EDS / radar) noktalari. */
object Radar {
    const val KAYNAK = "https://onlineislemler.egm.gov.tr/trafik/sayfalar/edsharita.aspx"
    private val NOKTA = Regex(""""Aciklama"\s*:\s*'([^']*)'\s*,\s*"lat"\s*:\s*'(-?[\d.]+)'\s*,\s*"lng"\s*:\s*'(-?[\d.]+)'""")

    /** Sayfanin icindeki "var markers = [...]" listesini ayiklar. */
    fun ayristir(html: String): List<YolNoktasi> {
        val sonuc = ArrayList<YolNoktasi>()
        val gorulen = HashSet<String>()
        for (m in NOKTA.findAll(html)) {
            val lat = m.groupValues[2].toDoubleOrNull() ?: continue
            val lon = m.groupValues[3].toDoubleOrNull() ?: continue
            val n = Nokta(lat, lon)
            if (!Yolda.turkiyede(n)) continue
            val id = "r%.5f,%.5f".format(java.util.Locale.US, lat, lon)
            if (!gorulen.add(id)) continue
            sonuc += YolNoktasi(id, n, m.groupValues[1].trim())
        }
        return sonuc
    }

    fun jsonla(l: List<YolNoktasi>): String = JSONArray().apply {
        l.forEach { put(JSONArray().put(it.nokta.lat).put(it.nokta.lon).put(it.metin)) }
    }.toString()

    fun jsondan(s: String?): List<YolNoktasi> = try {
        val a = JSONArray(s ?: "[]")
        (0 until a.length()).map { i ->
            val p = a.getJSONArray(i)
            val n = Nokta(p.getDouble(0), p.getDouble(1))
            YolNoktasi("r%.5f,%.5f".format(java.util.Locale.US, n.lat, n.lon), n, p.optString(2))
        }
    } catch (e: Exception) {
        emptyList()
    }
}

/** IBB Trafik Kontrol Merkezi'nin herkese acik duyurulari (kaza, yol calismasi, kapali serit). */
object Ibb {
    const val DUYURU = "https://tkmservices.ibb.gov.tr/web/api/IntensityMap/v1/CurrentAnnouncement"
    const val INDEKS = "https://tkmservices.ibb.gov.tr/web/api/TrafficData/v1/TrafficIndex_Sc1_Cont"

    fun duyurular(json: String): List<YolNoktasi> = try {
        val a = JSONArray(json)
        (0 until a.length()).mapNotNull { i ->
            val j = a.getJSONObject(i)
            val k = j.optString("Koordinat").split(",")
            val lat = k.getOrNull(0)?.trim()?.toDoubleOrNull() ?: j.optString("yKoordinat").toDoubleOrNull()
            val lon = k.getOrNull(1)?.trim()?.toDoubleOrNull() ?: j.optString("xKoordinat").toDoubleOrNull()
            if (lat == null || lon == null) return@mapNotNull null
            val metin = kisalt(j.optString("Metin").ifEmpty { j.optString("Baslik") })
            if (metin.isEmpty()) null else YolNoktasi("i" + j.optString("Id", "$lat,$lon"), Nokta(lat, lon), metin)
        }
    } catch (e: Exception) {
        emptyList()
    }

    /** Kaskta okunacak kadar kisa: ilk iki cumle, en fazla ~160 harf. */
    fun kisalt(m: String): String {
        val temiz = m.replace(Regex("\\s+"), " ").trim()
        val cumleler = temiz.split(Regex("(?<=\\.)\\s")).filter { it.isNotBlank() }
        var s = cumleler.firstOrNull() ?: return ""
        if (cumleler.size > 1 && s.length + cumleler[1].length < 160) s += " " + cumleler[1]
        if (s.length > 170) s = s.take(167).substringBeforeLast(' ') + "…"
        return s
    }

    /** {"TI":45,"TI_An":50,"TI_Av":41} -> "İstanbul trafiği %45 (Anadolu %50 · Avrupa %41)" */
    fun indeks(json: String): String? = try {
        val j = JSONObject(json)
        if (!j.has("TI")) null else "İstanbul trafiği %${j.getInt("TI")} · Anadolu %${j.optInt("TI_An")} · Avrupa %${j.optInt("TI_Av")}"
    } catch (e: Exception) {
        // Sunucu bazen XML doner
        val ti = Regex("<TI>(\\d+)</TI>").find(json)?.groupValues?.get(1)
        val an = Regex("<TI_An>(\\d+)</TI_An>").find(json)?.groupValues?.get(1)
        val av = Regex("<TI_Av>(\\d+)</TI_Av>").find(json)?.groupValues?.get(1)
        if (ti == null) null else "İstanbul trafiği %$ti · Anadolu %${an ?: "?"} · Avrupa %${av ?: "?"}"
    }
}

/**
 * Baglantinin koptugu yerler. ~300 m'lik kareler halinde saklanir; gruptan gelenler de eklenir.
 * En fazla 500 kare tutulur (en eskiler silinir).
 */
class CekmeyenYerler(baslangic: String? = null) {
    // kare anahtari -> (nokta, son gorulme zamani)
    private val kareler = LinkedHashMap<String, Pair<Nokta, Long>>()

    init {
        try {
            val a = JSONArray(baslangic ?: "[]")
            for (i in 0 until a.length()) {
                val p = a.getJSONArray(i)
                ekle(Nokta(p.getDouble(0), p.getDouble(1)), p.optLong(2, 0))
            }
        } catch (e: Exception) { }
    }

    fun kare(n: Nokta) = "${Math.round(n.lat / 0.003)}:${Math.round(n.lon / 0.004)}"

    /** Yeni bir kare eklendiyse true. */
    fun ekle(n: Nokta, zaman: Long): Boolean {
        if (!Yolda.turkiyede(n)) return false
        val k = kare(n)
        val yeni = k !in kareler
        kareler.remove(k)
        kareler[k] = n to zaman
        while (kareler.size > 500) kareler.remove(kareler.keys.first())
        return yeni
    }

    val boyut get() = kareler.size

    fun noktalar(): List<YolNoktasi> = kareler.map { (k, v) -> YolNoktasi("c$k", v.first) }

    fun jsonla(): String = JSONArray().apply {
        kareler.values.forEach { (n, t) -> put(JSONArray().put(n.lat).put(n.lon).put(t)) }
    }.toString()

    companion object {
        /** Gruba gonderilen mesaj: {"t":"cz","n":[[lat,lon],...]} */
        fun mesaj(l: List<Nokta>): String = JSONObject().put("t", "cz").put(
            "n", JSONArray().apply { l.forEach { put(JSONArray().put(it.lat).put(it.lon)) } },
        ).toString()

        fun mesajdan(j: JSONObject): List<Nokta> = try {
            val a = j.getJSONArray("n")
            (0 until a.length()).map { val p = a.getJSONArray(it); Nokta(p.getDouble(0), p.getDouble(1)) }
        } catch (e: Exception) {
            emptyList()
        }
    }
}

/**
 * Herkesin sesi ayni seviyede duyulsun: konusurken gelen ses seviyesinin yavas ortalamasi
 * tutulur, hedef seviyeye cekecek kazanc hesaplanir. Hiza gore ek kazanc ile carpilir.
 */
class SesDengesi(private val hedef: Float = 0.18f) {
    private val ortalama = HashMap<String, Float>()

    /** seviye: sunucunun bildirdigi 0..1 ses seviyesi (konusurken). */
    fun olc(kimlik: String, seviye: Float) {
        if (seviye < 0.02f) return
        val o = ortalama[kimlik]
        ortalama[kimlik] = if (o == null) seviye else o * 0.95f + seviye * 0.05f
    }

    fun unut(kimlik: String) { ortalama.remove(kimlik) }

    /** 0,5 ile 3 arasi kazanc. Hic olcum yoksa 1. */
    fun kazanc(kimlik: String): Float {
        val o = ortalama[kimlik] ?: return 1f
        return (hedef / o).coerceIn(0.5f, 3f)
    }

    companion object {
        /** 30 km/s altinda 1; 120 km/s'de en (orn. 2); arasi dogrusal. */
        fun hizKazanci(kmh: Float?, en: Float): Float {
            if (kmh == null || kmh <= 30f) return 1f
            val t = ((kmh - 30f) / 90f).coerceIn(0f, 1f)
            return 1f + (en - 1f) * t
        }
    }
}

/** Fisilti mesajlari: {"t":"fis","a":1} basladi, {"t":"fis","a":0} bitti. */
object Fisilti {
    fun mesaj(basladi: Boolean): String = JSONObject().put("t", "fis").put("a", if (basladi) 1 else 0).toString()
}

/** Aile takip linki: sunucudaki kucuk sayfa (aile-kur.sh ile kurulur). */
object Aile {
    const val PORT = 8090
    const val GUVENLI_PORT = 8443

    /** ws://45.87.120.55:7880 -> http://45-87-120-55.sslip.io:8090 */
    /** Testler icin (orn. http://10.0.2.2:8090). */
    @Volatile var testTaban: String? = null

    fun taban(sunucu: String): String? {
        testTaban?.let { return it }
        val m = Regex("""^wss?://([^/:]+)""").find(sunucu.trim()) ?: return null
        val h = m.groupValues[1]
        // WhatsApp sadece rakamli (IP) adresleri link yapmiyor; sslip.io ayni IP'ye isimle cikar
        val ad = if (Regex("""^\d{1,3}(\.\d{1,3}){3}$""").matches(h)) h.replace('.', '-') + ".sslip.io" else h
        // Sifreli ses sunucusu (wss) varsa aile sayfasi da sertifikali 8443'ten
        return if (sunucu.trim().startsWith("wss://")) "https://$ad:$GUVENLI_PORT" else "http://$ad:$PORT"
    }

    fun link(taban: String, kod: String) = "$taban/$kod"

    fun mesaj(ad: String, link: String, saat: Int) =
        "$ad motorla yolda. Canlı konumunu buradan izleyebilirsin ($saat saat geçerli): $link"
}
