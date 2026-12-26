package com.daltoncycles.interkom

import android.content.Context
import org.json.JSONObject
import java.util.Locale

/** Surus ozeti, park yeri ve acil bilgi karti. Hepsi telefonda tutulur. */
object Motorum {
    const val KAN = "acilKan"
    const val YAKIN_AD = "acilYakinAd"
    const val YAKIN_TEL = "acilYakinTel"

    /** Bu kadar durulursa sonraki hareket yeni surus sayilir. */
    const val YENI_SURUS_MS = 30 * 60_000L

    private fun k(ctx: Context) = ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE)

    // ---------- Surus ozeti ----------

    data class Surus(val metre: Float, val basla: Long, val son: Long, val enHizli: Float, val hareketMs: Long) {
        val km get() = metre / 1000f
        val dakika get() = ((son - basla) / 60_000L).toInt()
        val ortalama get() = if (hareketMs > 0) km / (hareketMs / 3_600_000f) else 0f
        fun metni(): String {
            val tr = Locale("tr")
            val sure = if (dakika >= 60) "${dakika / 60} sa ${dakika % 60} dk" else "$dakika dk"
            return String.format(tr, "%.1f km · %s\nOrtalama %.0f km/s · En yüksek %.0f km/s", km, sure, ortalama, enHizli)
        }
    }

    fun surus(ctx: Context): Surus? = k(ctx).run {
        val m = getFloat("surusM", 0f)
        if (m <= 0f) null
        else Surus(m, getLong("surusBasla", 0), getLong("surusSon", 0), getFloat("surusHiz", 0f), getLong("surusHareket", 0))
    }

    /** GPS'in gecerli saydigi her yol parcasi. hizKmh bilinmiyorsa 0. */
    fun yol(ctx: Context, metre: Float, ms: Long, hizKmh: Float, simdi: Long = System.currentTimeMillis()) {
        val k = k(ctx)
        val eski = surus(ctx)?.takeIf { simdi - it.son < YENI_SURUS_MS }
        k.edit()
            .putFloat("surusM", (eski?.metre ?: 0f) + metre)
            .putLong("surusBasla", eski?.basla ?: (simdi - ms))
            .putLong("surusSon", simdi)
            .putLong("surusHareket", (eski?.hareketMs ?: 0L) + ms)
            .putFloat("surusHiz", maxOf(eski?.enHizli ?: 0f, hizKmh.coerceAtMost(300f)))
            .apply()
    }

    // ---------- Park yeri ----------

    fun parkKaydet(ctx: Context, n: Nokta, simdi: Long = System.currentTimeMillis()) =
        k(ctx).edit().putString("park", "${n.lat},${n.lon},$simdi").remove("parkNotu").apply()

    fun parkSil(ctx: Context) = k(ctx).edit().remove("park").remove("parkNotu").apply()

    fun parkNotu(ctx: Context) = k(ctx).getString("parkNotu", "").orEmpty()
    fun parkNotuYaz(ctx: Context, n: String) = k(ctx).edit().putString("parkNotu", n.trim().take(80)).apply()

    fun park(ctx: Context): Pair<Nokta, Long>? = k(ctx).getString("park", null)?.split(",")?.let { p ->
        val lat = p.getOrNull(0)?.toDoubleOrNull() ?: return null
        val lon = p.getOrNull(1)?.toDoubleOrNull() ?: return null
        Nokta(lat, lon) to (p.getOrNull(2)?.toLongOrNull() ?: 0L)
    }

    // ---------- Acil bilgi karti ----------

    /** Karti acil mesajina ekler (yalniz kaza / acil yardim aninda gruba gider). */
    fun kartEkle(ctx: Context, mesaj: String): String {
        val k = k(ctx)
        val j = JSONObject(mesaj)
        for ((anahtar, alan) in listOf(KAN to "kan", YAKIN_AD to "yn", YAKIN_TEL to "yt")) {
            val d = k.getString(anahtar, "").orEmpty().trim().take(40)
            if (d.isNotEmpty()) j.put(alan, d)
        }
        return j.toString()
    }
}
