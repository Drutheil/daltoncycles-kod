package com.daltoncycles.interkom

import org.json.JSONObject
import kotlin.math.roundToInt

/** Open-Meteo (ucretsiz, anahtarsiz) ile yoldaki hava: yagmur, kuvvetli ruzgar, sis, buzlanma. */
object Hava {
    data class Dilim(val dk: Int, val yagis: Double, val ruzgar: Double, val gorus: Double?, val sicaklik: Double)
    data class Uyari(val tur: String, val metin: String, val kisa: String)

    fun adres(n: Nokta) = "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f".format(java.util.Locale.US, n.lat, n.lon) +
        "&minutely_15=precipitation,wind_gusts_10m,visibility,temperature_2m&forecast_minutely_15=8&timezone=auto"

    /** 15 dakikalik dilimler; ilki simdiki ceyrek. */
    fun ayristir(json: String, simdiMs: Long = System.currentTimeMillis()): List<Dilim> = try {
        val m = JSONObject(json).getJSONObject("minutely_15")
        val zaman = m.getJSONArray("time")
        val yagis = m.getJSONArray("precipitation")
        val ruzgar = m.getJSONArray("wind_gusts_10m")
        val gorus = m.optJSONArray("visibility")
        val sic = m.getJSONArray("temperature_2m")
        val ofset = JSONObject(json).optLong("utc_offset_seconds", 0)
        val f = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
        (0 until zaman.length()).mapNotNull { i ->
            val t = f.parse(zaman.getString(i))!!.time - ofset * 1000
            val dk = ((t - simdiMs) / 60_000).toInt()
            if (dk < -15) null else Dilim(
                maxOf(dk, 0), yagis.optDouble(i, 0.0), ruzgar.optDouble(i, 0.0),
                gorus?.let { g -> if (g.isNull(i)) null else g.optDouble(i) }, sic.optDouble(i, 20.0),
            )
        }
    } catch (e: Exception) {
        emptyList()
    }

    /** Onumuzdeki bir saat icin motorcu uyarilari. yer: "" ya da " ileride". */
    fun uyarilar(d: List<Dilim>, yer: String = ""): List<Uyari> {
        if (d.isEmpty()) return emptyList()
        val saat = d.filter { it.dk <= 60 }
        val l = mutableListOf<Uyari>()
        val simdi = d.first()
        if (simdi.yagis >= 0.3) l += Uyari("yagmur$yer", "Yağmur var$yer, yol kaygan olabilir", "Yağmur$yer")
        else saat.firstOrNull { it.yagis >= 0.3 }?.let {
            val dk = maxOf(5, (it.dk / 5.0).roundToInt() * 5)
            l += Uyari("yagmur$yer", if (yer.isEmpty()) "Yaklaşık $dk dakika sonra yağmur bekleniyor" else "Rotanın ilerisinde yağmur var",
                if (yer.isEmpty()) "$dk dk sonra yağmur" else "İleride yağmur")
        }
        val gust = saat.maxOf { it.ruzgar }
        if (gust >= 50) l += Uyari("ruzgar$yer", "Kuvvetli rüzgar$yer, saatte ${gust.roundToInt()} kilometreye varan ani rüzgar", "Rüzgar ${gust.roundToInt()} km/s$yer")
        saat.mapNotNull { it.gorus }.minOrNull()?.takeIf { it < 1000 }?.let {
            val m = (it / 50).roundToInt() * 50
            l += Uyari("sis$yer", "Sis var$yer, görüş $m metre", "Sis · $m m$yer")
        }
        val soguk = saat.minOf { it.sicaklik }
        if (soguk <= 3) l += Uyari("buz$yer", "Hava ${soguk.roundToInt()} derece$yer, buzlanmaya dikkat", "${soguk.roundToInt()}° buzlanma$yer")
        return l
    }
}

/** OpenStreetMap (Overpass) ile bulunulan yolun hiz siniri ve asim uyarisi. */
object HizSiniri {
    private val YOLLAR = "motorway|trunk|primary|secondary|tertiary|unclassified|residential|motorway_link|trunk_link|primary_link|secondary_link|tertiary_link|living_street|service"

    fun adres(n: Nokta): String {
        val q = "[out:json][timeout:8];way(around:25,%.6f,%.6f)[highway~\"^($YOLLAR)$\"];out tags;".format(java.util.Locale.US, n.lat, n.lon)
        return "https://overpass-api.de/api/interpreter?data=" + java.net.URLEncoder.encode(q, "UTF-8")
    }

    /** "50", "50 mph", "TR:urban" gibi degerden km/s; bilinmiyorsa null. */
    fun deger(s: String?): Int? {
        val t = s?.trim()?.lowercase() ?: return null
        Regex("""^(\d{2,3})\s*(mph)?$""").find(t)?.let { m ->
            val v = m.groupValues[1].toInt()
            return if (m.groupValues[2] == "mph") (v * 1.609).roundToInt() else v
        }
        return when (t) {
            "tr:urban", "tr:living_street" -> 50
            else -> null
        }
    }

    /** Yakindaki yollarin sinirlari; birden fazla yol varsa (kavsak) en yuksegi: yanlis alarm vermesin. */
    fun ayristir(json: String): Int? = try {
        val e = JSONObject(json).getJSONArray("elements")
        (0 until e.length()).mapNotNull { deger(e.getJSONObject(it).optJSONObject("tags")?.optString("maxspeed")) }.maxOrNull()
    } catch (e: Exception) {
        null
    }

    /** Sinir %10 + 3 km/s asilinca 3 saniye sonra uyarir; asim surerse dakikada bir tekrarlar. */
    class Kontrol(private val bekleMs: Long = 3000, private val tekrarMs: Long = 60_000) {
        private var asimBasi: Long? = null
        private var sonUyari = 0L
        private var sonSinir: Int? = null

        fun bak(hiz: Float, sinir: Int?, simdi: Long): String? {
            if (sinir == null || hiz < sinir * 1.1f + 3) {
                asimBasi = null
                return null
            }
            val bas = asimBasi ?: simdi.also { asimBasi = it }
            if (simdi - bas < bekleMs) return null
            if (sinir == sonSinir && simdi - sonUyari < tekrarMs) return null
            sonUyari = simdi
            sonSinir = sinir
            return "Hız sınırı $sinir"
        }
    }
}
