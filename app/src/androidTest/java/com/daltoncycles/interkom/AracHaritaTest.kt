package com.daltoncycles.interkom

import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.media.ImageReader
import androidx.car.app.navigation.model.MessageInfo
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Android Auto ekrani: sablon kurallara uyuyor mu, harita arac yuzeyine ciziliyor mu. */
@RunWith(AndroidJUnit4::class)
class AracHaritaTest {
    private val ins get() = InstrumentationRegistry.getInstrumentation()

    private fun sablon(d: Durum, api: Int, acil: Map<String, AcilDurum> = emptyMap(), konusan: Kisi? = null, bilgi: Pair<String, String> = "Şile · 48 km" to "Sonraki: Benzinlik · 2,4 km") =
        AracEkrani.sablon(ins.targetContext, d, bilgi, api, konusan, "Ağva turu", {}, {}, null, acil) as NavigationTemplate

    @Test fun sablonlarKurulur() {
        val ali = Kisi("Ali", true, false, "u-ali")
        for (api in 1..7) for (d in listOf(Durum(), Durum(acik = true, bagli = true), Durum(acik = true, bagli = true, sessiz = true), Durum(acik = true, mesaj = "Bağlanıyor…"))) {
            sablon(d, api)
            sablon(d, api, konusan = ali)
        }
        val t = sablon(Durum(acik = true, bagli = true, kisiler = listOf(ali)), 5, konusan = ali)
        val m = t.navigationInfo as MessageInfo
        assertEquals("Ali konuşuyor", m.title.toString())
        assertTrue(m.text.toString().contains("Ağva turu · 1 kişi") && m.text.toString().contains("Benzinlik"))
        assertEquals("mikrofon, mesaj, acil, menü", 4, t.actionStrip!!.actions.size)

        // Hazir mesajlar: dokunulan mesaj gider
        var secilen = -1
        val g = MesajEkrani.sablon(ins.targetContext) { secilen = it } as androidx.car.app.model.GridTemplate
        assertEquals(6, g.singleList!!.items.size)
        (g.singleList!!.items[4] as androidx.car.app.model.GridItem).onClickDelegate!!.sendClick(object : androidx.car.app.OnDoneCallback {})
        Thread.sleep(300)
        assertEquals("Yavaşlayın", HizliMesaj.liste[secilen])

        // Grup ve odalar
        GrupEkrani.sablon(emptyList()) {}
        val gr = GrupEkrani.sablon(listOf(ali, Kisi("Can", false, false, "u-can"))) {} as androidx.car.app.model.ListTemplate
        assertEquals(2, gr.singleList!!.items.size)
        assertTrue((OdalarEkrani.sablon(ins.targetContext, null, null, true) { _, _, _ -> } as androidx.car.app.model.ListTemplate).isLoading)
        OdalarEkrani.sablon(ins.targetContext, null, "Sunucuya ulaşılamadı", true) { _, _, _ -> }
        var sor = false
        val o = OdalarEkrani.sablon(ins.targetContext, SohbetOdalari.Liste((1..9).map { SohbetOda("sohbet-$it", "Oda $it", it == 9, "Can", false, it == 9, it) }, 4), null, true) { _, _, s -> sor = s } as androidx.car.app.model.ListTemplate
        assertEquals("en fazla 6 satır", 6, o.singleList!!.items.size)
        (o.singleList!!.items[1] as androidx.car.app.model.Row).onClickDelegate!!.sendClick(object : androidx.car.app.OnDoneCallback {})
        Thread.sleep(300)
        assertTrue("en dolu oda önce, şifresi sorulur", sor)
    }

    /** Aractan oda degistirme: servis hic kapanmadan (mikrofon izni kaybolmadan) gecer. */
    @Test fun aractanOdaDegisir() {
        val ctx = ins.targetContext
        val k = ctx.getSharedPreferences(Giris.KAYIT, android.content.Context.MODE_PRIVATE)
        ins.uiAutomation.grantRuntimePermission(ctx.packageName, android.Manifest.permission.RECORD_AUDIO)
        val s = "ws://10.0.2.2:7880"
        val j = Jeton.uret("devkey", "secret", "u-arac${System.currentTimeMillis() % 10000}", "Ali", System.currentTimeMillis() / 1000, oda = Jeton.ANA_ODA)
        Adres.otomatikAyarla(ctx, false); YoneticiGiris.ayarla(ctx, false); Odalar.gec(ctx, Jeton.ANA_ODA)
        k.edit().putString("davet", "DC2|$s|$j").putString("ad", "Ali").remove(SesServisi.YASAKLI).commit()
        fun bekle(ne: String, kosul: () -> Boolean) {
            val son = System.currentTimeMillis() + 30_000
            while (System.currentTimeMillis() < son) { if (kosul()) return; Thread.sleep(100) }
            assertTrue("$ne olmadi: ${SesServisi.durum.value} ${Jeton.ODA}", false)
        }
        fun oda() = Jeton.alan(SesServisi.odaJetonu.orEmpty(), "room")
        androidx.core.content.ContextCompat.startForegroundService(ctx, android.content.Intent(ctx, SesServisi::class.java).setAction(SesServisi.BAGLAN).putExtra("kod", "DC2|$s|$j").putExtra("ad", "Ali"))
        bekle("Geyik") { SesServisi.durum.value.bagli && oda() == Jeton.ANA_ODA }
        val g = Giris.kayitli(ctx)!!
        val kod = SohbetOdalari.kur(ctx, g, "Arac ${System.currentTimeMillis() % 10000}", "").j.getString("kod")
        var kapandi = false
        fun gec(o: String) {
            AracEkrani.komut(ctx, SesServisi.ODA_DEGIS) { putExtra("oda", o) }
            bekle(o) { if (!SesServisi.durum.value.acik) kapandi = true; SesServisi.durum.value.bagli && oda() == o }
        }
        gec(kod); Thread.sleep(1500); gec(Jeton.ANA_ODA)
        assertTrue("servis kapandi", !kapandi)
        SohbetOdalari.sil(ctx, g, kod)
        ctx.startService(android.content.Intent(ctx, SesServisi::class.java).setAction(SesServisi.AYRIL))
        bekle("ayrilma") { !SesServisi.durum.value.acik }
        k.edit().remove("davet").commit()
        Thread.sleep(4000)
    }

    @Test fun kazaEkraniKurulur() {
        val ctx = ins.targetContext
        for (k in listOf(KazaDurumu(25, false), KazaDurumu(0, true), KazaDurumu(7, false, true), KazaDurumu(0, true, true), KazaDurumu(0, true, yardim = true))) {
            var basildi = false
            val t = AracEkrani.kazaSablonu(ctx, k) { basildi = true }
            assertTrue(t is androidx.car.app.model.MessageTemplate)
            val m = t as androidx.car.app.model.MessageTemplate
            val baslik = m.title.toString()
            assertTrue(baslik, baslik.contains("PROVA") == k.prova)
            // Saniye yazilmaz: Android Auto surekli degisen yaziyi kabul etmiyor
            assertTrue(baslik, !baslik.contains("${k.kalan} sn"))
            val d = m.actions.first()
            val beklenen = if (k.yardim) "Sorun çözüldü" else if (k.prova && k.gonderildi) "Tamam" else "İyiyim"
            assertEquals(beklenen, d.title.toString())
            d.onClickDelegate!!.sendClick(object : androidx.car.app.OnDoneCallback {})
            Thread.sleep(300)
            assertTrue("İyiyim çalışmadı", basildi)
        }
        // Acil yardim onay ekrani
        var gitti = false
        val onay = AracEkrani.yardimOnaySablonu({ gitti = true }, {}) as androidx.car.app.model.MessageTemplate
        assertEquals("Gönder", onay.actions[0].title.toString())
        onay.actions[0].onClickDelegate!!.sendClick(object : androidx.car.app.OnDoneCallback {})
        Thread.sleep(300)
        assertTrue(gitti)
        // Gruptan uyari gelince harita ekraninda yazar
        fun baslik(a: AcilDurum) = (sablon(Durum(), 5, mapOf("u-a" to a)).navigationInfo as MessageInfo).title.toString()
        assertTrue(baslik(AcilDurum("Can", null, 0L, yardim = true)).contains("Can acil yardım istiyor"))
        assertTrue(baslik(AcilDurum("Ahmet", null, 0L)).contains("Ahmet kaza yapmış olabilir"))
        assertTrue(baslik(AcilDurum("Ali", null, 0L, true)).startsWith("PROVA"))
    }

    /** Harita ve ustundeki cizimler gercek arac yuzeyine cizilir; goruntuler /data/local/tmp/arac-*.png */
    @Test fun haritaAracYuzeyineCizilir() {
        val ctx = ins.targetContext
        // Gercek yol: Besiktas - Sariyer sahili. Internet yoksa duz cizgi.
        val hazir = try { Yol.hazirla("https://www.google.com/maps/dir/41.0430,29.0060/41.1085,29.0560/41.1660,29.0570", "u-ali", "Ali").rota } catch (e: Exception) { null }
        val r = hazir ?: RotaBilgisi("Sariyer", listOf(Nokta(41.043, 29.006), Nokta(41.166, 29.057)), listOf("", ""), (0..60).map { Nokta(41.043 + it * 0.002, 29.006 + it * 0.00085) }, "u-ali", "Ali", 5)
        val c = r.cizgi
        fun ileri(bas: Int, metre: Double): Int { var i = bas; var t = 0.0; while (i < c.size - 1 && t < metre) { t += Rota.mesafe(c[i], c[i + 1]); i++ }; return i }
        val benI = ileri(0, 5200.0)
        val aliI = ileri(benI, 420.0); val canI = ileri(benI, 1700.0); val geriI = ileri(0, 4300.0)
        SesServisi.rota.value = r.copy(ad = "Sarıyer turu", lider = "u-ali", liderAd = "Ali")
        SesServisi.durum.value = Durum(acik = true, bagli = true, kisiler = listOf(Kisi("Emre", false, true, "ben"), Kisi("Ali", true, false, "u-ali"), Kisi("Can", false, false, "u-can"), Kisi("Zeynep", false, false, "u-zey")))
        fun canli() {
            val t = System.currentTimeMillis()
            SesServisi.konumlar.value = mapOf("u-ali" to Konum("Ali", c[aliI], 0f, t), "u-can" to Konum("Can", c[canI], 0f, t), "u-zey" to Konum("Zeynep", c[geriI], 0f, t))
            KonumTakip.benim.value = c[benI]
            KonumTakip.yon = Yolda.yonAci(c[benI], c[minOf(benI + 2, c.size - 1)]).toFloat(); KonumTakip.yonZamani = t
            KonumTakip.hizKmh = 58f; KonumTakip.hizZamani = t
        }
        YolIzleyici.hizSiniri.value = 50
        val en = 1280; val boy = 720
        val okuyucu = ImageReader.newInstance(en, boy, PixelFormat.RGBA_8888, 3)
        val harita = AracHaritasi(ctx)
        harita.gorunenAlan = android.graphics.Rect(430, 100, 1270, 610)
        fun kare(ad: String): Bitmap? {
            // Kuyrukta bekleyen eski kareleri at
            repeat(6) { okuyucu.acquireLatestImage()?.close(); Thread.sleep(120) }
            for (i in 0 until 40) {
                val img = okuyucu.acquireLatestImage()
                if (img != null) {
                    val pl = img.planes[0]
                    val b = Bitmap.createBitmap(pl.rowStride / pl.pixelStride, boy, Bitmap.Config.ARGB_8888)
                    b.copyPixelsFromBuffer(pl.buffer); img.close()
                    val bmp = Bitmap.createBitmap(b, 0, 0, en, boy)
                    val baytlar = java.io.ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
                    val (cikis, giris) = ins.uiAutomation.executeShellCommandRw("dd of=/data/local/tmp/arac-$ad.png")
                    android.os.ParcelFileDescriptor.AutoCloseOutputStream(giris).use { it.write(baytlar) }
                    android.os.ParcelFileDescriptor.AutoCloseInputStream(cikis).use { it.readBytes() }
                    return bmp
                }
                Thread.sleep(250)
            }
            return null
        }
        fun bekle(sn: Int) = repeat(sn) { ins.runOnMainSync { canli() }; okuyucu.acquireLatestImage()?.close(); Thread.sleep(1000) }
        ins.runOnMainSync { canli(); harita.baslat(okuyucu.surface, en, boy, 240) }
        Thread.sleep(900)
        kare("1-acilis")
        bekle(18)
        val b = kare("2-surus")
        ins.runOnMainSync { canli(); SesServisi.mesajEkle(GelenMesaj("Can", "Benzin lazım", System.currentTimeMillis())) }
        Thread.sleep(1500)
        kare("3-mesaj")
        ins.runOnMainSync { SesServisi.gelenMesaj.value = null; SesServisi.baslaMesaji.value = BaslaMesaji("Sarıyer turu", "Ali", System.currentTimeMillis()) }
        Thread.sleep(1500)
        kare("4-basla")
        ins.runOnMainSync { SesServisi.baslaMesaji.value = null; canli(); harita.rotayiGoster() }
        bekle(7)
        kare("5-rota")
        ins.runOnMainSync { if (!harita.kuzeyModu) harita.yonModuDegistir() }
        bekle(5); kare("6-kuzey")
        ins.runOnMainSync { harita.yonModuDegistir() }
        assertTrue("ileri moda donmedi", !harita.kuzeyModu)
        ins.runOnMainSync { harita.kapat() }
        // Harita GL is parcacigi yuzeyi birakana kadar bekle; yuzey erken kapanirsa emulatorde GL takiliyordu
        Thread.sleep(3000)
        okuyucu.close()
        SesServisi.rota.value = null; SesServisi.konumlar.value = emptyMap(); SesServisi.durum.value = Durum()
        KonumTakip.benim.value = null; KonumTakip.hizKmh = null; YolIzleyici.hizSiniri.value = null
        assertTrue("arac yuzeyine hic kare gelmedi", b != null)
        val renkler = HashSet<Int>()
        var sari = 0
        for (y in 0 until boy step 4) for (x in 0 until en step 4) {
            val p = b!!.getPixel(x, y); renkler += p
            val kr = (p shr 16) and 255; val g = (p shr 8) and 255; val bl = p and 255
            if (kr > 230 && g in 180..220 && bl < 100) sari++
        }
        android.util.Log.i("Daltoncycles", "TEST arac haritasi: ${renkler.size} renk, $sari sari nokta, google=${BuildConfig.GOOGLE_HARITA} yol=${hazir != null}")
        assertTrue("harita cizilmedi (${renkler.size} renk)", renkler.size > 50)
        assertTrue("rota cizilmedi", sari > 10)
    }
}
