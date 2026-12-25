package com.daltoncycles.interkom

import android.content.Context
import org.json.JSONObject
import java.util.Locale

/** Surus ozeti, bakim hatirlatma, park yeri ve acil bilgi karti. Hepsi telefonda tutulur. */
object Motorum {
    const val BAKIM = "bakimAcik"
    const val ZINCIR_KM = "bakimZincirKm"
    const val YAG_KM = "bakimYagKm"
    const val KAN = "acilKan"
    const val YAKIN_AD = "acilYakinAd"
    const val YAKIN_TEL = "acilYakinTel"

    /** Bu kadar durulursa sonraki hareket yeni surus sayilir. */
    const val YENI_SURUS_MS = 30 * 60_000L

    private fun k(ctx: Context) = ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE)

    // ---------- Surus ozeti ve toplam km ----------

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
            .putFloat("toplamM", k.getFloat("toplamM", 0f) + metre)
            .putFloat("surusM", (eski?.metre ?: 0f) + metre)
            .putLong("surusBasla", eski?.basla ?: (simdi - ms))
            .putLong("surusSon", simdi)
            .putLong("surusHareket", (eski?.hareketMs ?: 0L) + ms)
            .putFloat("surusHiz", maxOf(eski?.enHizli ?: 0f, hizKmh.coerceAtMost(300f)))
            .apply()
    }

    // ---------- Bakim ----------

    enum class Bakim(val ad: String, val anahtar: String, val varsayilan: Int, val onUyari: Int) {
        ZINCIR("Zincir yağlama", ZINCIR_KM, 500, 0),
        YAG("Yağ değişimi", YAG_KM, 5000, 500),
    }

    fun bakimAcik(ctx: Context) = k(ctx).getBoolean(BAKIM, false)
    fun aralik(ctx: Context, b: Bakim) = k(ctx).getInt(b.anahtar, b.varsayilan)
    private fun toplamKm(ctx: Context) = k(ctx).getFloat("toplamM", 0f) / 1000f

    /** Bakima kalan km (gectiyse eksi). Ilk bakista geri sayim o andan baslar. */
    fun kalan(ctx: Context, b: Bakim): Int {
        val k = k(ctx)
        if (!k.contains("yapildi_${b.name}")) yapildi(ctx, b)
        return Math.round(aralik(ctx, b) - (toplamKm(ctx) - k.getFloat("yapildi_${b.name}", 0f)))
    }

    fun yapildi(ctx: Context, b: Bakim) =
        k(ctx).edit().putFloat("yapildi_${b.name}", toplamKm(ctx)).putBoolean("soylendi_${b.name}", false).apply()

    /** Vakti gelen ve daha soylenmemis bakim uyarisi; her turda bir kez. */
    fun bakimUyarisi(ctx: Context): String? {
        if (!bakimAcik(ctx) || Rol.yolcuMu(ctx)) return null
        for (b in Bakim.values()) {
            val kalan = kalan(ctx, b)
            if (kalan > b.onUyari || k(ctx).getBoolean("soylendi_${b.name}", false)) continue
            k(ctx).edit().putBoolean("soylendi_${b.name}", true).apply()
            return if (kalan > 0) "${b.ad} için $kalan kilometre kaldı" else "${b.ad} zamanı geldi"
        }
        return null
    }

    // ---------- Park yeri ----------

    fun parkKaydet(ctx: Context, n: Nokta, simdi: Long = System.currentTimeMillis()) =
        k(ctx).edit().putString("park", "${n.lat},${n.lon},$simdi").apply()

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
