package com.daltoncycles.interkom

import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONObject

/** Ag islemleri: kisa link acma, yer adi arama, rotayi yola oturtma. Arka planda cagrilmali. */
object Yol {
    private const val AJAN = "Daltoncycles/2.6 (grup interkom)"

    private fun indir(adres: String, zaman: Int = 10000): String {
        val c = URL(adres).openConnection() as HttpURLConnection
        c.connectTimeout = zaman
        c.readTimeout = zaman
        c.setRequestProperty("User-Agent", AJAN)
        try {
            if (c.responseCode !in 200..299) throw Exception("HTTP ${c.responseCode}")
            return c.inputStream.bufferedReader().readText()
        } finally {
            c.disconnect()
        }
    }

    /** maps.app.goo.gl, goo.gl, yandex.com.tr/maps/-/ gibi kisa linkleri acar. */
    fun linkiAc(link: String): String {
        var adres = link.trim()
        repeat(6) {
            val c = URL(adres).openConnection() as HttpURLConnection
            c.instanceFollowRedirects = false
            c.connectTimeout = 8000
            c.readTimeout = 8000
            c.setRequestProperty("User-Agent", AJAN)
            val kod = c.responseCode
            val yeni = c.getHeaderField("Location")
            c.disconnect()
            if (kod !in 300..399 || yeni == null) return adres
            adres = URL(URL(adres), yeni).toString()
            // Google onay sayfasi asil linki continue= icinde tasir
            if (adres.contains("consent.google")) {
                Regex("[?&]continue=([^&]+)").find(adres)?.let {
                    adres = java.net.URLDecoder.decode(it.groupValues[1], "UTF-8")
                }
            }
        }
        return adres
    }

    /** Yer adini koordinata cevirir (OpenStreetMap Nominatim). */
    fun ara(ad: String): Nokta? = try {
        val j = JSONArray(indir("https://nominatim.openstreetmap.org/search?format=json&limit=1&q=" + URLEncoder.encode(ad, "UTF-8")))
        if (j.length() == 0) null else j.getJSONObject(0).let { Nokta(it.getString("lat").toDouble(), it.getString("lon").toDouble()) }
    } catch (e: Exception) {
        null
    }

    data class Yer2(val ad: String, val adres: String, val nokta: Nokta)

    /** Yer arama: birden cok sonuc, konuma yakin olanlar once. sinirli=true ise sadece cevrede arar. */
    fun yerAra(q: String, yakin: Nokta?, sinirli: Boolean = false, adet: Int = 8): List<Yer2> = try {
        var adres = "https://nominatim.openstreetmap.org/search?format=json&accept-language=tr&countrycodes=tr&limit=$adet&q=" + URLEncoder.encode(q, "UTF-8")
        if (yakin != null) {
            val d = if (sinirli) 0.06 else 0.6
            adres += "&viewbox=${yakin.lon - d},${yakin.lat + d},${yakin.lon + d},${yakin.lat - d}" + if (sinirli) "&bounded=1" else ""
        }
        val j = JSONArray(indir(adres))
        (0 until j.length()).map { j.getJSONObject(it) }.map { o ->
            val tam = o.optString("display_name")
            val ad = o.optString("name").ifBlank { tam.substringBefore(",") }
            Yer2(ad, tam.split(",").drop(1).take(3).joinToString(",").trim(), Nokta(o.getString("lat").toDouble(), o.getString("lon").toDouble()))
        }.let { l -> if (yakin != null) l.sortedBy { Rota.mesafe(it.nokta, yakin) } else l }
    } catch (e: Exception) {
        emptyList()
    }

    /** Duraklari yola oturtur (OSRM). Olmazsa null; o zaman duraklar duz cizgiyle birlestirilir. */
    fun yolCiz(duraklar: List<Nokta>): List<Nokta>? = try {
        val noktalar = duraklar.joinToString(";") { "${it.lon},${it.lat}" }
        val j = JSONObject(indir("https://router.project-osrm.org/route/v1/driving/$noktalar?overview=full&geometries=polyline", 20000))
        if (j.optString("code") != "Ok") null
        else Rota.coz5(j.getJSONArray("routes").getJSONObject(0).getString("geometry")).takeIf { it.size >= 2 }
    } catch (e: Exception) {
        null
    }

    data class Sonuc(val rota: RotaBilgisi?, val hata: String?, val yolaOturdu: Boolean = false)

    /** Paylasim linkinden tam rota hazirlar. */
    fun hazirla(metin: String, lider: String, liderAd: String): Sonuc {
        var link = metin.split(Regex("\\s+")).firstOrNull { it.startsWith("http") } ?: metin
        var yerler = Rota.linktenYerler(link)
        if (yerler.isEmpty() && link.startsWith("http")) {
            link = try { linkiAc(link) } catch (e: Exception) { link }
            yerler = Rota.linktenYerler(link)
        }
        if (yerler.isEmpty()) return Sonuc(null, "Linkte rota bulunamadı. Yandex ya da Google Haritalar'dan yol tarifi linki paylaş.")
        val duraklar = ArrayList<Nokta>()
        val adlar = ArrayList<String>()
        for (y in yerler) {
            val n = y.nokta ?: ara(y.ad)?.also { Thread.sleep(1100) } // Nominatim: saniyede 1 istek
            if (n == null) return Sonuc(null, "\"${y.ad}\" bulunamadı. Linkte koordinat olan bir yol tarifi dene.")
            duraklar += n
            adlar += y.ad
        }
        if (duraklar.size < 2) return Sonuc(null, "Rota için en az 2 durak gerekli")
        val yol = if (duraklar.size <= 25) yolCiz(duraklar) else null
        val cizgi = Rota.sadelestir(yol ?: duraklar)
        val ad = adlar.lastOrNull { it.isNotBlank() } ?: "Rota"
        return Sonuc(
            RotaBilgisi(ad, duraklar, adlar, cizgi, lider, liderAd, System.currentTimeMillis()),
            null,
            yolaOturdu = yol != null,
        )
    }
}
