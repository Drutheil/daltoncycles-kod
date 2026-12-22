package com.daltoncycles.interkom

import android.content.Context
import java.io.File
import java.io.InputStream

/** Olaylarda calinacak kullanicinin kendi ses dosyalari. Dosya yoksa sesli okuma yapilir. */
object Sesler {
    enum class Olay(val baslik: String) {
        BAGLANDIN("Yönetici girince"),
        BIRI_GELDI("Biri gelince"),
        BIRI_GITTI("Biri gidince"),
        KOPTU("Bağlantı kopunca"),
        GERI_GELDI("Bağlantı geri gelince"),
    }

    const val EN_FAZLA = 5L * 1024 * 1024

    // ---- Odanin sesleri: yoneticinin ekledigi, herkeste calan sesler ----
    fun odaDosya(ctx: Context, o: Olay) = File(File(ctx.filesDir, "oda-sesler").apply { mkdirs() }, o.name.lowercase())

    fun ozet(b: ByteArray): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(b).take(8).joinToString("") { "%02x".format(it) }

    fun odaOzet(ctx: Context, o: Olay): String? =
        ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).getString("odases_" + o.name, null)
            ?.takeIf { odaDosya(ctx, o).exists() }

    /** Gelen sesi ozeti dogruysa kaydeder. */
    fun odaKaydet(ctx: Context, o: Olay, b: ByteArray, ozet: String): Boolean {
        if (b.isEmpty() || b.size > EN_FAZLA || ozet(b) != ozet) return false
        val f = odaDosya(ctx, o)
        val g = File(f.path + ".tmp")
        g.writeBytes(b); f.delete(); g.renameTo(f)
        ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).edit().putString("odases_" + o.name, ozet).apply()
        return true
    }

    // Oda bosalinca sunucu oda bilgisini siler; sahibi yeni odaya girdigi an sesi calabilmek icin son liste telefonda durur
    fun hatirla(ctx: Context, b: OdaBilgisi) {
        if (b.sesSahibi.isEmpty()) return
        val y = OdaBilgisi(sesler = b.sesler, sesSahibi = b.sesSahibi).yaz()
        val k = ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE)
        if (k.getString("sonSesler", null) != y) k.edit().putString("sonSesler", y).apply()
    }

    /** Odanin ses listesi; oda daha yeni acildiysa (liste yoksa) en son bilinen liste. */
    fun etkin(ctx: Context, b: OdaBilgisi): OdaBilgisi =
        if (b.sesSahibi.isNotEmpty() || b.sesler.isNotEmpty()) b
        else OdaBilgisi.coz(ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).getString("sonSesler", null))

    /** Odaya paylasilan sesler: yoneticinin giris sesi ("Sen bağlanınca") ve cikis sesi ("Biri gidince"). */
    val paylasilan = Olay.values().toList()

    /**
     * Calinacak dosya. Gelen/giden yoneticiyse (seslerin sahibi) odadakiler onun giris/cikis sesini duyar;
     * diger her durumda telefonun kendi sesi (yeni giren kendi "Sen bağlanınca" sesini duyar).
     */
    fun calinacak(ctx: Context, o: Olay, oda: OdaBilgisi, kimIcin: String?): File? {
        val sahibinki = kimIcin != null && oda.sesSahibi.isNotEmpty() && kimIcin == oda.sesSahibi
        // Yonetici girince odadakiler yoneticinin giris sesini duyar; diger her olayda odanin (yoneticinin) o olay sesi
        val ortak = if (sahibinki && o == Olay.BIRI_GELDI && oda.sesler.containsKey(Olay.BAGLANDIN.name)) Olay.BAGLANDIN else o
        // Kendi baglandin sesi odanin sesi degil: sadece yoneticinin kendi telefonunda (yoksa sesli okuma) calar
        if (o == Olay.BAGLANDIN) return dosya(ctx, o)
        run {
            val h = oda.sesler[ortak.name]
            if (h != null && odaOzet(ctx, ortak) == h) return odaDosya(ctx, ortak)
        }
        return dosya(ctx, o)
    }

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
