package com.daltoncycles.interkom

import android.content.Context
import android.util.Log
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

/** Sunucudaki sesli asistani (Dalton) odaya cagirir ya da gonderir. Sadece yonetici. */
object Asistan {
    const val KIMLIK = "asistan"
    const val PORT = 8091

    /** Testler icin (orn. http://10.0.2.2:8091). */
    @Volatile var tabanAdres: String? = null

    fun taban(sunucu: String): String? {
        tabanAdres?.let { return it }
        val m = Regex("""^wss?://([^/:]+)""").find(sunucu.trim()) ?: return null
        return if (sunucu.trim().startsWith("wss://")) "https://${m.groupValues[1]}:8444" else "http://${m.groupValues[1]}:$PORT"
    }

    fun odada(): Boolean = SesServisi.durum.value.kisiler.any { it.kimlik == KIMLIK }

    const val ANAHTAR_YOK = "anahtar yok"

    /** IO is parcaciginda. Basarida null, yoksa hata metni (anahtar yoksa ANAHTAR_YOK). */
    fun istek(ctx: Context, cagir: Boolean): String? = gonder(ctx, if (cagir) "cagir" else "gonder")

    /** IO is parcaciginda. Groq anahtarini sunucuya kaydeder; sunucu once dener. */
    fun anahtarKaydet(ctx: Context, anahtar: String): String? = gonder(ctx, "anahtar", anahtar.trim())

    private fun gonder(ctx: Context, yol: String, anahtar: String? = null): String? {
        val g = Giris.kayitli(ctx) as? Giris.Yonetici ?: return "Sadece yönetici çağırabilir"
        val ad = ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).getString("ad", "").orEmpty().ifEmpty { "Yönetici" }
        val sunucu = Adres.etkin(ctx, g.sunucu)
        val t = taban(sunucu) ?: return "Sunucu adresi anlaşılamadı"
        val kimlik = SesServisi.durum.value.kisiler.firstOrNull { it.ben }?.kimlik ?: "y-asistan"
        return try {
            val c = URL("$t/$yol").openConnection() as HttpURLConnection
            c.connectTimeout = 6000
            c.readTimeout = 20000
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            val govde = JSONObject().put("jeton", g.jeton(ad, kimlik))
            if (anahtar != null) govde.put("anahtar", anahtar)
            c.outputStream.use { it.write(govde.toString().toByteArray()) }
            val k = c.responseCode
            c.disconnect()
            when (k) {
                200 -> null
                400 -> "Groq anahtarı geçersiz. Tamamını kopyaladığından emin ol."
                409 -> ANAHTAR_YOK
                403 -> "Asistan yönetici girişini tanımadı"
                else -> "Asistan cevap vermedi ($k)"
            }
        } catch (e: Exception) {
            Log.w("Daltoncycles", "asistan: $e")
            "Asistana ulaşılamadı. Sunucuda asistan kurulu mu?"
        }
    }
}
