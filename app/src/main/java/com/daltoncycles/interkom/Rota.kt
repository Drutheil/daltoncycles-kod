package com.daltoncycles.interkom

import java.net.URLDecoder
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import org.json.JSONArray
import org.json.JSONObject

data class Nokta(val lat: Double, val lon: Double)

/** Linkteki bir durak: ya koordinat ya da aranacak yer adi. */
data class Yer(val nokta: Nokta?, val ad: String)

data class RotaBilgisi(
    val ad: String,
    val duraklar: List<Nokta>,
    val durakAdlari: List<String>,
    val cizgi: List<Nokta>,
    val lider: String,
    val liderAd: String,
    val zaman: Long,
    /** Metre */
    val uzunluk: Double = Rota.uzunluk(cizgi),
    /** Rotayi acanin herkes icin belirledigi kurallar */
    val ayar: RotaAyar = RotaAyar(),
)

/** Rotaya ozel ayarlar: rota odasindaki herkes icin gecerli. geride 0 = kapali, saat 0 = hemen. */
data class RotaAyar(
    val aciklama: String = "",
    val saat: Long = 0,
    val konum: Boolean = true,
    val geride: Int = 500,
    val radar: Boolean = true,
    val hiz: Boolean = true,
    val hava: Boolean = true,
    val kaza: Boolean = true,
) {
    fun json(): JSONObject = JSONObject().put("a", aciklama).put("s", saat).put("k", konum).put("g", geride)
        .put("r", radar).put("h", hiz).put("w", hava).put("z", kaza)

    companion object {
        fun coz(j: JSONObject?): RotaAyar = if (j == null) RotaAyar() else RotaAyar(
            j.optString("a"), j.optLong("s"), j.optBoolean("k", true), j.optInt("g", 500),
            j.optBoolean("r", true), j.optBoolean("h", true), j.optBoolean("w", true), j.optBoolean("z", true),
        )
    }
}

data class SonrakiDurak(val sira: Int, val ad: String, val metre: Double, val rotadan: Boolean)

/** Rota ile ilgili saf hesaplar (ag yok, test edilebilir). */
object Rota {
    // ---------- Linkten duraklar ----------

    private val KOORDINAT = Regex("""^\s*(-?\d{1,2}\.\d+)\s*,\s*(-?\d{1,3}\.\d+)\s*$""")

    private fun koordinat(s: String): Nokta? {
        val m = KOORDINAT.find(s) ?: return null
        val lat = m.groupValues[1].toDouble()
        val lon = m.groupValues[2].toDouble()
        return if (abs(lat) <= 90 && abs(lon) <= 180) Nokta(lat, lon) else null
    }

    private fun coz(s: String) = try { URLDecoder.decode(s, "UTF-8") } catch (e: Exception) { s }

    private fun parametreler(link: String): Map<String, String> {
        val soru = link.indexOf('?')
        if (soru < 0) return emptyMap()
        return link.substring(soru + 1).substringBefore('#').split('&').mapNotNull {
            val i = it.indexOf('=')
            if (i <= 0) null else it.substring(0, i) to coz(it.substring(i + 1))
        }.toMap()
    }

    /** Yandex Haritalar / Yandex Navi ve Google Haritalar paylasim linklerinden duraklari cikarir. */
    fun linktenYerler(metin: String): List<Yer> {
        val link = metin.split(Regex("\\s+")).firstOrNull { it.startsWith("http") } ?: metin.trim()
        val p = parametreler(link)
        // Yandex: rtext=lat,lon~lat,lon~...
        p["rtext"]?.let { rt ->
            val y = rt.split('~').filter { it.isNotBlank() }.map { s -> koordinat(s)?.let { Yer(it, "") } ?: Yer(null, s.trim()) }
            if (y.size >= 2) return y
        }
        // Google: origin / waypoints / destination
        if (p.containsKey("destination")) {
            val liste = mutableListOf<String>()
            p["origin"]?.let { liste += it }
            p["waypoints"]?.let { w -> liste += w.split('|').filter { it.isNotBlank() } }
            liste += p.getValue("destination")
            return liste.map { s -> koordinat(s)?.let { Yer(it, "") } ?: Yer(null, s) }
        }
        // Google: /maps/dir/A/B/C/@...
        val dir = link.indexOf("/dir/")
        if (dir >= 0) {
            val parcalar = link.substring(dir + 5).substringBefore('?').split('/')
                .takeWhile { !it.startsWith("@") && !it.startsWith("data=") && !it.startsWith("am=") }
                .map { coz(it.replace('+', ' ')) }.filter { it.isNotBlank() }
            val y = parcalar.map { s -> koordinat(s)?.let { Yer(it, "") } ?: Yer(null, s) }
            if (y.isNotEmpty()) return y
        }
        // Tek nokta: ?q=lat,lon ya da ll=
        (p["q"] ?: p["ll"] ?: p["query"])?.let { q -> koordinat(q)?.let { return listOf(Yer(it, "")) } }
        // Duz metin: satir satir "lat,lon"
        val satirlar = metin.lines().mapNotNull { koordinat(it) }
        if (satirlar.size >= 2) return satirlar.map { Yer(it, "") }
        return emptyList()
    }

    // ---------- Google polyline (hassasiyet 5) ----------

    fun kodla(noktalar: List<Nokta>): String {
        val sb = StringBuilder()
        var oLat = 0L
        var oLon = 0L
        fun yaz(d: Long) {
            var v = if (d < 0) (d shl 1).inv() else d shl 1
            while (v >= 0x20) {
                sb.append(((0x20 or (v and 0x1f).toInt()) + 63).toChar())
                v = v shr 5
            }
            sb.append((v + 63).toInt().toChar())
        }
        for (n in noktalar) {
            val lat = Math.round(n.lat * 1e5)
            val lon = Math.round(n.lon * 1e5)
            yaz(lat - oLat)
            yaz(lon - oLon)
            oLat = lat
            oLon = lon
        }
        return sb.toString()
    }

    fun coz5(s: String): List<Nokta> {
        val sonuc = ArrayList<Nokta>()
        var i = 0
        var lat = 0L
        var lon = 0L
        fun oku(): Long {
            var sonucD = 0L
            var kaydir = 0
            var b: Int
            do {
                b = s[i++].code - 63
                sonucD = sonucD or ((b and 0x1f).toLong() shl kaydir)
                kaydir += 5
            } while (b >= 0x20)
            return if (sonucD and 1L != 0L) (sonucD shr 1).inv() else sonucD shr 1
        }
        while (i < s.length) {
            lat += oku()
            lon += oku()
            sonuc += Nokta(lat / 1e5, lon / 1e5)
        }
        return sonuc
    }

    // ---------- Geometri ----------

    /** Iki nokta arasi metre (haversine). */
    fun mesafe(a: Nokta, b: Nokta): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val h = sin(dLat / 2) * sin(dLat / 2) + cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * r * asin(min(1.0, sqrt(h)))
    }

    fun uzunluk(c: List<Nokta>): Double {
        var t = 0.0
        for (i in 1 until c.size) t += mesafe(c[i - 1], c[i])
        return t
    }

    /** Noktadan dogru parcasina yaklasik uzaklik (kisa mesafelerde duz kabul). */
    private fun parcaUzakligi(p: Nokta, a: Nokta, b: Nokta): Double {
        val k = cos(Math.toRadians(p.lat))
        val ax = a.lon * k; val ay = a.lat; val bx = b.lon * k; val by = b.lat; val px = p.lon * k; val py = p.lat
        val dx = bx - ax; val dy = by - ay
        val t = if (dx == 0.0 && dy == 0.0) 0.0 else (((px - ax) * dx + (py - ay) * dy) / (dx * dx + dy * dy)).coerceIn(0.0, 1.0)
        val x = ax + t * dx; val y = ay + t * dy
        return sqrt((px - x) * (px - x) + (py - y) * (py - y)) * 111320.0
    }

    /** Douglas-Peucker sadelestirme: ayni yolu daha az noktayla anlatir. */
    fun sadelestir(c: List<Nokta>, toleransM: Double = 8.0): List<Nokta> {
        if (c.size < 3) return c
        val tut = BooleanArray(c.size)
        tut[0] = true; tut[c.size - 1] = true
        val yigin = ArrayDeque<Pair<Int, Int>>()
        yigin.addLast(0 to c.size - 1)
        while (yigin.isNotEmpty()) {
            val (bas, son) = yigin.removeLast()
            var enUzak = 0.0
            var indeks = -1
            for (i in bas + 1 until son) {
                val d = parcaUzakligi(c[i], c[bas], c[son])
                if (d > enUzak) { enUzak = d; indeks = i }
            }
            if (indeks >= 0 && enUzak > toleransM) {
                tut[indeks] = true
                yigin.addLast(bas to indeks)
                yigin.addLast(indeks to son)
            }
        }
        return c.filterIndexed { i, _ -> tut[i] }
    }

    fun enYakinIndeks(c: List<Nokta>, p: Nokta, baslangic: Int = 0): Pair<Int, Double> {
        var en = -1
        var d = Double.MAX_VALUE
        for (i in baslangic until c.size) {
            val m = mesafe(c[i], p)
            if (m < d) { d = m; en = i }
        }
        return en to d
    }

    /** Konuma gore siradaki durak ve rota uzerinden kalan mesafe. */
    fun sonrakiDurak(r: RotaBilgisi, ben: Nokta): SonrakiDurak? {
        if (r.duraklar.isEmpty()) return null
        if (r.cizgi.size < 2) {
            val (i, d) = r.duraklar.withIndex().map { it.index to mesafe(it.value, ben) }.minByOrNull { it.second }!!
            val sira = if (d < 150 && i + 1 < r.duraklar.size) i + 1 else i
            return SonrakiDurak(sira, durakAdi(r, sira), mesafe(r.duraklar[sira], ben), false)
        }
        val (benI, sapma) = enYakinIndeks(r.cizgi, ben)
        val durakI = r.duraklar.map { enYakinIndeks(r.cizgi, it).first }
        val sira = durakI.indexOfFirst { it > benI + 1 }.let { if (it < 0) r.duraklar.size - 1 else it }
        if (sapma > 500) return SonrakiDurak(sira, durakAdi(r, sira), mesafe(r.duraklar[sira], ben), false)
        var m = sapma
        for (i in benI + 1..min(durakI[sira], r.cizgi.size - 1)) m += mesafe(r.cizgi[i - 1], r.cizgi[i])
        return SonrakiDurak(sira, durakAdi(r, sira), m, true)
    }

    fun durakAdi(r: RotaBilgisi, i: Int): String {
        val ad = r.durakAdlari.getOrNull(i).orEmpty()
        val son = i == r.duraklar.size - 1
        return when {
            ad.isNotBlank() -> ad
            i == 0 -> "Başlangıç"
            son -> "Varış"
            else -> "$i. durak"
        }
    }

    fun mesafeMetni(m: Double): String = when {
        m < 1000 -> "${(Math.round(m / 10) * 10)} m"
        m < 10000 -> String.format(java.util.Locale("tr"), "%.1f km", m / 1000)
        else -> "${Math.round(m / 1000)} km"
    }

    // ---------- Oda bilgisine yazma ----------

    fun jsonla(r: RotaBilgisi): String = JSONObject()
        .put("v", 1)
        .put("ad", r.ad)
        .put("lider", r.lider)
        .put("liderAd", r.liderAd)
        .put("z", r.zaman)
        .put("d", kodla(r.duraklar))
        .put("n", JSONArray(r.durakAdlari))
        .put("c", kodla(r.cizgi))
        .put("ay", r.ayar.json())
        .toString()

    fun jsondan(s: String?): RotaBilgisi? = try {
        if (s.isNullOrBlank()) null else {
            val j = JSONObject(s)
            if (j.optInt("v") != 1) null else {
                val adlar = j.optJSONArray("n")
                RotaBilgisi(
                    ad = j.optString("ad"),
                    duraklar = coz5(j.getString("d")),
                    durakAdlari = (0 until (adlar?.length() ?: 0)).map { adlar!!.optString(it) },
                    cizgi = coz5(j.optString("c")),
                    lider = j.optString("lider"),
                    liderAd = j.optString("liderAd"),
                    zaman = j.optLong("z"),
                    ayar = RotaAyar.coz(j.optJSONObject("ay")),
                )
            }
        }
    } catch (e: Exception) {
        null
    }

    // ---------- Konum mesajlari ----------

    /** surum: gonderenin rol surumu (bkz. RolDefteri). */
    fun konumMesaji(lat: Double, lon: Double, hiz: Float, yon: Float, surum: Long = 0): ByteArray =
        JSONObject().put("t", "k").put("a", lat).put("o", lon).put("h", hiz.toDouble()).put("y", yon.toDouble()).put("s", surum).toString().toByteArray()

    /** "Beni haritadan kaldir": yolcuyum ya da surucuyum ama konumum kapali. */
    fun gizleMesaji(yolcu: Boolean = true, surum: Long = 0): ByteArray =
        JSONObject().put("t", "g").put("yolcu", yolcu).put("s", surum).toString().toByteArray()

    /** "Surucuyum, haritada gorunuyorum" */
    fun surucuMesaji(surum: Long): ByteArray = JSONObject().put("t", "r").put("s", surum).toString().toByteArray()
}
