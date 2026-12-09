package com.daltoncycles.interkom

import android.content.Context
import android.util.Log
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject

/**
 * Aile takip linki: istenince acilir, en fazla 12 saat surer, sadece bu telefonun konumunu gosterir.
 * Sunucudaki kucuk sayfa (sunucu/aile/aile.py) davet jetonunu dogrular.
 */
object AileLink {
    data class Acik(val link: String, val bitis: Long)

    private const val KOD = "aile_kod"
    private const val YAZ = "aile_yaz"
    private const val BITIS = "aile_bitis"
    private const val TABAN = "aile_taban"
    const val SAAT = 12

    /** Acik link (yoksa null). Ekran bunu izler. */
    val durum = MutableStateFlow<Acik?>(null)

    private fun kayit(ctx: Context) = ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE)

    fun yukle(ctx: Context) {
        val k = kayit(ctx)
        val kod = k.getString(KOD, null)
        val taban = k.getString(TABAN, null)
        val bitis = k.getLong(BITIS, 0)
        durum.value = if (kod != null && taban != null && bitis > System.currentTimeMillis()) Acik(Aile.link(taban, kod), bitis) else null
    }

    private fun post(adres: String, govde: JSONObject): Pair<Int, JSONObject?> {
        val c = URL(adres).openConnection() as HttpURLConnection
        return try {
            c.connectTimeout = 6000
            c.readTimeout = 6000
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(govde.toString().toByteArray()) }
            val kod = c.responseCode
            val s = (if (kod < 400) c.inputStream else c.errorStream)?.bufferedReader()?.readText()
            kod to s?.let { try { JSONObject(it) } catch (e: Exception) { null } }
        } finally {
            c.disconnect()
        }
    }

    private fun jeton(ctx: Context): Pair<String, String>? {
        val g = Giris.kayitli(ctx) ?: return null
        val ad = kayit(ctx).getString("ad", "").orEmpty().ifEmpty { "Yönetici" }
        val j = when (g) {
            is Giris.Yonetici -> g.jeton(ad, "y-aile")
            is Giris.Uye -> g.jeton
        }
        return Adres.etkin(ctx, g.sunucu) to j
    }

    /** IO is parcaciginda. Basarida null, yoksa hata metni. */
    fun ac(ctx: Context): String? {
        val (sunucu, j) = jeton(ctx) ?: return "Önce daveti yapıştır"
        val taban = tabanAdres ?: Aile.taban(sunucu) ?: return "Sunucu adresi anlaşılamadı"
        return try {
            val (kod, c) = post("$taban/ac", JSONObject().put("jeton", j).put("saat", SAAT))
            if (kod != 200 || c == null) return if (kod == 403) "Sunucu davetini tanımadı" else "Sunucu cevap vermedi ($kod)"
            val bitis = System.currentTimeMillis() + c.optInt("saat", SAAT) * 3600_000L
            kayit(ctx).edit().putString(KOD, c.getString("kod")).putString(YAZ, c.getString("yaz"))
                .putLong(BITIS, bitis).putString(TABAN, taban).apply()
            durum.value = Acik(Aile.link(taban, c.getString("kod")), bitis)
            Log.i("Daltoncycles", "aile linki açıldı")
            null
        } catch (e: Exception) {
            Log.w("Daltoncycles", "aile linki açılamadı: $e")
            "Aile sayfasına ulaşılamadı. Sunucuda aile sayfası kurulu mu?"
        }
    }

    /** IO is parcaciginda. */
    fun kapat(ctx: Context) {
        val k = kayit(ctx)
        val kod = k.getString(KOD, null)
        val taban = k.getString(TABAN, null)
        val yaz = k.getString(YAZ, null)
        k.edit().remove(KOD).remove(YAZ).remove(BITIS).apply()
        durum.value = null
        if (kod != null && taban != null && yaz != null) {
            try { post("$taban/kapat/$kod", JSONObject().put("yaz", yaz)) } catch (e: Exception) { }
        }
        Log.i("Daltoncycles", "aile linki kapatıldı")
    }

    /** IO is parcaciginda; konumu sayfaya yazar. Link bittiyse kapatir. */
    fun gonder(ctx: Context, n: Nokta, hiz: Float) {
        val k = kayit(ctx)
        val kod = k.getString(KOD, null) ?: return
        val taban = k.getString(TABAN, null) ?: return
        if (k.getLong(BITIS, 0) < System.currentTimeMillis()) { kapat(ctx); return }
        try {
            val (s, _) = post("$taban/k/$kod", JSONObject().put("yaz", k.getString(YAZ, "")).put("a", n.lat).put("o", n.lon).put("h", hiz.toDouble()))
            if (s == 404) {
                // Sunucu yeniden basladi ya da link baska yerden kapatildi
                k.edit().remove(KOD).remove(YAZ).remove(BITIS).apply()
                durum.value = null
                Log.i("Daltoncycles", "aile linki sunucuda bitmiş")
            }
        } catch (e: Exception) {
            Log.w("Daltoncycles", "aile konumu gönderilemedi: $e")
        }
    }

    /** Sohbetten cikinca: sayfada "duraklatildi" yazsin (IO is parcaciginda). */
    fun duraklat(ctx: Context, n: Nokta?) {
        val k = kayit(ctx)
        val kod = k.getString(KOD, null) ?: return
        val taban = k.getString(TABAN, null) ?: return
        try {
            val j = JSONObject().put("yaz", k.getString(YAZ, "")).put("durdu", 1)
            if (n != null) j.put("a", n.lat).put("o", n.lon)
            post("$taban/k/$kod", j)
            Log.i("Daltoncycles", "aile linki duraklatıldı")
        } catch (e: Exception) { }
    }

    /** Testler icin sunucu adresi (orn. http://10.0.2.2:8090). */
    @Volatile var tabanAdres: String? = null
}
