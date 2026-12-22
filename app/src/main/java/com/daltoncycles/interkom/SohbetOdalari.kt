package com.daltoncycles.interkom

import android.content.Context
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

/** Uyelerin kurdugu oda. sor: girerken sifre istenecek mi (yonetici, kuran ve daha once giren icin false). */
data class SohbetOda(
    val kod: String, val ad: String, val sifreli: Boolean, val kuran: String,
    val benim: Boolean, val sor: Boolean, val kisi: Int?,
)

/**
 * Sohbet odalari: liste, kurma, giris ve kapatma sunucuda (aile.py: /odalar, /oda-kur, /oda-gir, /oda-sil).
 * Sifreyi sunucu denetler. Butun cagrilar IO is parcaciginda yapilmali.
 */
object SohbetOdalari {
    data class Liste(val odalar: List<SohbetOda>, val geyik: Int?)

    /** kod: HTTP kodu, 0 = sunucuya ulasilamadi */
    class Cevap(val kod: Int, val j: JSONObject) {
        val hata: String get() = j.optString("hata")
        val tamam get() = kod == 200
    }

    private fun taban(ctx: Context, g: Giris) = Aile.taban(Adres.etkin(ctx, g.sunucu))

    fun jeton(ctx: Context, g: Giris): String = when (g) {
        is Giris.Yonetici -> g.jeton(
            ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).getString("ad", "").orEmpty().ifEmpty { "Yönetici" }, "y-odalar",
        )
        is Giris.Uye -> g.jeton
    }

    fun istek(taban: String?, yol: String, govde: JSONObject): Cevap {
        if (taban == null) return Cevap(0, JSONObject())
        return try {
            val c = URL("$taban/$yol").openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.connectTimeout = 8000; c.readTimeout = 10_000; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(govde.toString().toByteArray()) }
            val kod = c.responseCode
            val m = (if (kod in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty()
            c.disconnect()
            Cevap(kod, try { JSONObject(m) } catch (e: Exception) { JSONObject() })
        } catch (e: IOException) {
            Cevap(0, JSONObject())
        }
    }

    private fun cagir(ctx: Context, g: Giris, yol: String, doldur: JSONObject.() -> Unit = {}) =
        istek(taban(ctx, g), yol, JSONObject().put("jeton", jeton(ctx, g)).apply(doldur))

    fun liste(ctx: Context, g: Giris): Pair<Liste?, String?> {
        val c = cagir(ctx, g, "odalar")
        return if (c.tamam) coz(c.j) to null else null to hataMetni(c)
    }

    fun coz(j: JSONObject): Liste {
        fun sayi(o: JSONObject, ad: String) = if (o.has(ad) && !o.isNull(ad)) o.optInt(ad) else null
        val a = j.optJSONArray("odalar")
        return Liste((0 until (a?.length() ?: 0)).map {
            val o = a!!.getJSONObject(it)
            SohbetOda(o.getString("kod"), o.getString("ad"), o.optBoolean("sifreli"), o.optString("kuran"), o.optBoolean("benim"), o.optBoolean("sor"), sayi(o, "kisi"))
        }, sayi(j, "geyik"))
    }

    fun kur(ctx: Context, g: Giris, ad: String, sifre: String) = cagir(ctx, g, "oda-kur") { put("ad", ad); put("sifre", sifre) }

    fun gir(ctx: Context, g: Giris, kod: String, sifre: String = "") = cagir(ctx, g, "oda-gir") { put("kod", kod); put("sifre", sifre) }

    /** Yetkili uye icin davet: sunucu uretir (telefonda gizli anahtar yok). */
    fun davetUret(ctx: Context, g: Giris.Uye, ad: String) = cagir(ctx, g, "davet-uret") { put("ad", ad) }

    fun sil(ctx: Context, g: Giris, kod: String) = cagir(ctx, g, "oda-sil") { put("kod", kod) }

    fun hataMetni(c: Cevap): String = when {
        c.kod == 0 -> "Sunucuya ulaşılamadı, internetini kontrol et"
        c.hata == "davet jetonu" -> "Önce bir kez Katıl'a basıp gruba gir"
        c.hata == "oda yok" -> "Bu oda kapatılmış"
        c.hata == "oda adi" -> "Oda adı en az 2 harf olsun"
        c.hata == "bu ad var" -> "Bu adda bir oda zaten var"
        c.hata == "oda siniri" -> "En fazla 3 oda kurabilirsin. Önce birini kapat"
        c.hata == "sifre yanlis" -> "Şifre yanlış, tekrar dene"
        c.hata == "sifre gerekli" -> "Şifreyi yaz"
        c.hata == "cok deneme" -> "Çok fazla yanlış deneme. 5 dakika sonra tekrar dene"
        c.hata == "yetki yok" -> "Odayı sadece kuran ya da yönetici kapatabilir"
        c.hata == "davet siniri" -> "Bugünlük davet sınırına ulaştın, yarın tekrar dene"
        c.kod == 410 -> "Davetinin süresi dolmuş, yöneticiden yenisini iste"
        c.kod == 404 -> "Sunucu güncel değil. Yönetici sunucu güncellemesini çalıştırmalı"
        c.kod == 403 -> "Davetin geçersiz, yöneticiden yenisini iste"
        else -> "Olmadı (${c.kod})"
    }
}
