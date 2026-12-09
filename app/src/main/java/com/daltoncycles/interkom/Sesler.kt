package com.daltoncycles.interkom

import android.content.Context
import java.io.File
import java.io.InputStream

/** Olaylarda calinacak kullanicinin kendi ses dosyalari. Dosya yoksa sesli okuma yapilir. */
object Sesler {
    enum class Olay(val baslik: String) {
        BAGLANDIN("Sen bağlanınca"),
        BIRI_GELDI("Biri gelince"),
        BIRI_GITTI("Biri gidince"),
        KOPTU("Bağlantı kopunca"),
        GERI_GELDI("Bağlantı geri gelince"),
    }

    const val EN_FAZLA = 5L * 1024 * 1024

    private fun klasor(ctx: Context) = File(ctx.filesDir, "sesler").apply { mkdirs() }

    fun dosya(ctx: Context, o: Olay) = File(klasor(ctx), o.name.lowercase()).takeIf { it.exists() && it.length() > 0 }

    fun ad(ctx: Context, o: Olay): String? =
        if (dosya(ctx, o) == null) null
        else ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).getString("ses_" + o.name, "ses dosyası")

    /** Basariliysa null, degilse hata metni. */
    fun kaydet(ctx: Context, o: Olay, girdi: InputStream, ad: String): String? {
        val hedef = File(klasor(ctx), o.name.lowercase())
        val gecici = File(klasor(ctx), o.name.lowercase() + ".tmp")
        var toplam = 0L
        girdi.use { g ->
            gecici.outputStream().use { c ->
                val tampon = ByteArray(32 * 1024)
                while (true) {
                    val n = g.read(tampon)
                    if (n < 0) break
                    toplam += n
                    if (toplam > EN_FAZLA) {
                        c.close()
                        gecici.delete()
                        return "Dosya çok büyük (en fazla 5 MB)"
                    }
                    c.write(tampon, 0, n)
                }
            }
        }
        if (toplam == 0L) {
            gecici.delete()
            return "Dosya boş"
        }
        hedef.delete()
        gecici.renameTo(hedef)
        ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).edit().putString("ses_" + o.name, ad).apply()
        return null
    }

    fun sil(ctx: Context, o: Olay) {
        File(klasor(ctx), o.name.lowercase()).delete()
    }
}
