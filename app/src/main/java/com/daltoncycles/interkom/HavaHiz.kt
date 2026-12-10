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

    /** Ana ekran icin kisa ozet. */
    fun ozet(d: Dilim): String {
        val ik = when {
            d.yagis >= 0.3 && d.sicaklik <= 1 -> "🌨"
            d.yagis >= 0.3 -> "🌧"
            (d.gorus ?: 10_000.0) < 1000 -> "🌫"
            else -> "🌤"
        }
        val r = d.ruzgar.roundToInt()
        return "$ik ${d.sicaklik.roundToInt()}° · rüzgâr $r km/s" + if (d.yagis >= 0.3) " · yağış" else ""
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

/** OpenWeatherMap One Call 3.0: anahtar girildiyse once bu kullanilir (dakikalik yagis + resmi uyarilar). */
object Owm {
    fun adres(n: Nokta, anahtar: String) = "https://api.openweathermap.org/data/3.0/onecall?lat=%.4f&lon=%.4f".format(java.util.Locale.US, n.lat, n.lon) +
        "&units=metric&lang=tr&exclude=daily&appid=" + java.net.URLEncoder.encode(anahtar.trim(), "UTF-8")

    /** Dakikalik (mm/s) ve saatlik veriyi Open-Meteo ile ayni 15 dk dilimlere cevirir. */
    fun ayristir(json: String, simdiMs: Long = System.currentTimeMillis()): List<Hava.Dilim> = try {
        val o = JSONObject(json)
        val c = o.getJSONObject("current")
        val saatlik = o.optJSONArray("hourly")
        val dakika = o.optJSONArray("minutely")
        fun saatIcin(t: Long): JSONObject? {
            if (saatlik == null) return null
            var en: JSONObject? = null
            for (i in 0 until saatlik.length()) { val h = saatlik.getJSONObject(i); if (h.getLong("dt") * 1000 <= t) en = h }
            return en ?: if (saatlik.length() > 0) saatlik.getJSONObject(0) else null
        }
        (0..60 step 15).map { dk ->
            val bas = simdiMs + dk * 60_000L
            var yagis = 0.0
            if (dakika != null) for (i in 0 until dakika.length()) {
                val m = dakika.getJSONObject(i); val t = m.getLong("dt") * 1000
                if (t >= bas - 60_000 && t < bas + 15 * 60_000) yagis = maxOf(yagis, m.optDouble("precipitation", 0.0))
            } else saatIcin(bas)?.optJSONObject("rain")?.let { yagis = it.optDouble("1h", 0.0) }
            val h = if (dk == 0) c else saatIcin(bas) ?: c
            val gust = maxOf(h.optDouble("wind_gust", 0.0), h.optDouble("wind_speed", 0.0)) * 3.6
            Hava.Dilim(dk, yagis / 4.0, gust, if (h.has("visibility")) h.optDouble("visibility") else null, h.optDouble("temp", 20.0))
        }
    } catch (e: Exception) {
        emptyList()
    }

    // --- 2.5 (One Call olmayan anahtarlar): anlik hava + 3 saatlik tahmin ---
    private fun ek(n: Nokta, anahtar: String) = "?lat=%.4f&lon=%.4f".format(java.util.Locale.US, n.lat, n.lon) +
        "&units=metric&lang=tr&appid=" + java.net.URLEncoder.encode(anahtar.trim(), "UTF-8")
    fun anlikAdres(n: Nokta, anahtar: String) = "https://api.openweathermap.org/data/2.5/weather" + ek(n, anahtar)
    fun tahminAdres(n: Nokta, anahtar: String) = "https://api.openweathermap.org/data/2.5/forecast" + ek(n, anahtar) + "&cnt=2"

    /** Anlik hava simdiyi, ilk 3 saatlik tahmin onumuzdeki saati verir. */
    fun ayristir25(anlik: String, tahmin: String?, simdiMs: Long = System.currentTimeMillis()): List<Hava.Dilim> = try {
        val a = JSONObject(anlik)
        if (!a.has("main")) emptyList() else {
            fun dilim(dk: Int, o: JSONObject, yagis: Double): Hava.Dilim {
                val r = o.optJSONObject("wind")
                val gust = maxOf(r?.optDouble("gust", 0.0) ?: 0.0, r?.optDouble("speed", 0.0) ?: 0.0) * 3.6
                return Hava.Dilim(dk, yagis, gust, if (o.has("visibility")) o.optDouble("visibility") else null,
                    o.optJSONObject("main")?.optDouble("temp", 20.0) ?: 20.0)
            }
            // mm/saat -> 15 dakikalik mm
            val simdiYagis = (a.optJSONObject("rain")?.optDouble("1h", 0.0) ?: 0.0) + (a.optJSONObject("snow")?.optDouble("1h", 0.0) ?: 0.0)
            val l = mutableListOf(dilim(0, a, simdiYagis / 4.0))
            val t = tahmin?.let { JSONObject(it).optJSONArray("list") }
            if (t != null && t.length() > 0) {
                val o = t.getJSONObject(0)
                val y3 = (o.optJSONObject("rain")?.optDouble("3h", 0.0) ?: 0.0) + (o.optJSONObject("snow")?.optDouble("3h", 0.0) ?: 0.0)
                val pop = o.optDouble("pop", 1.0)
                val dk = maxOf(15, minOf(60, ((o.optLong("dt") * 1000 - simdiMs) / 60_000).toInt()))
                if (pop >= 0.5) l += dilim(dk, o, y3 / 12.0) else l += dilim(dk, o, 0.0)
            }
            l
        }
    } catch (e: Exception) {
        emptyList()
    }

    /** Resmi kurum uyarilari (Turkiye'de MGM'nin turuncu/kirmizi uyarilari dahil). */
    fun resmiUyarilar(json: String, simdiMs: Long = System.currentTimeMillis()): List<Hava.Uyari> = try {
        val a = JSONObject(json).optJSONArray("alerts")
        if (a == null) emptyList() else (0 until a.length()).map { a.getJSONObject(it) }
            .filter { it.optLong("end", Long.MAX_VALUE / 1000) * 1000 > simdiMs }
            .map { val e = it.optString("event").trim().ifEmpty { "Hava uyarısı" }; Hava.Uyari("resmi:$e", "Resmi uyarı: $e", "⚠ $e") }
            .distinctBy { it.tur }.take(2)
    } catch (e: Exception) {
        emptyList()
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
