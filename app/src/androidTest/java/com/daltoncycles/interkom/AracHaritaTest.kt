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

    @Test fun sablonlarKurulur() {
        val ctx = ins.targetContext
        val bilgi = "Şile · 48 km" to "Sonraki: Benzinlik · 2,4 km"
        for (api in 1..7) {
            for (d in listOf(Durum(), Durum(acik = true, bagli = true, mesaj = "Bağlı"), Durum(acik = true, bagli = true, sessiz = true))) {
                val t = AracEkrani.sablon(ctx, d, bilgi, api, {}, {}, {}, null)
                assertTrue(t is NavigationTemplate)
            }
        }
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
            if (!k.gonderildi) assertTrue(baslik, baslik.contains("${k.kalan} sn"))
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
        // Bagliyken ust seritte mikrofon, acil ve cikis var
        for (api in 1..7) {
            val tb = AracEkrani.sablon(ctx, Durum(acik = true, bagli = true), "a" to "b", api, {}, {}, {}, null) as NavigationTemplate
            assertEquals(3, tb.actionStrip!!.actions.size)
            assertEquals("Çıkış", tb.actionStrip!!.actions[2].title.toString())
        }
        val ty = AracEkrani.sablon(ctx, Durum(), "a" to "b", 5, {}, {}, {}, null, mapOf("u-c" to AcilDurum("Can", null, 0L, yardim = true))) as NavigationTemplate
        assertTrue((ty.navigationInfo as MessageInfo).title.toString().contains("Can acil yardım istiyor"))
        // Gruptan uyari gelince harita ekraninda yazar
        val bilgi = "Şile · 48 km" to "Sonraki: Benzinlik"
        val acil = mapOf("u-a" to AcilDurum("Ahmet", null, 0L))
        val t = AracEkrani.sablon(ctx, Durum(), bilgi, 5, {}, {}, {}, null, acil) as NavigationTemplate
        val bas = (t.navigationInfo as MessageInfo).title.toString()
        assertTrue(bas, bas.contains("Ahmet kaza yapmış olabilir"))
        val tp = AracEkrani.sablon(ctx, Durum(), bilgi, 5, {}, {}, {}, null, mapOf("u-a" to AcilDurum("Ali", null, 0L, true))) as NavigationTemplate
        assertTrue((tp.navigationInfo as MessageInfo).title.toString().startsWith("PROVA"))
    }

    @Test fun haritaAracYuzeyineCizilir() {
        val ctx = ins.targetContext
        // Bir rota ve bir arkadas
        val cizgi = listOf(Nokta(41.008, 28.941), Nokta(41.02, 28.99), Nokta(41.026, 29.014), Nokta(41.043, 29.04))
        SesServisi.rota.value = RotaBilgisi("Deneme", listOf(cizgi[0], cizgi[3]), listOf("", ""), cizgi, "x", "Ahmet", 5)
        SesServisi.konumlar.value = mapOf("u-ahmet" to Konum("Ahmet", Nokta(41.026, 29.014), 0f, System.currentTimeMillis()))
        val en = 800
        val boy = 480
        val okuyucu = ImageReader.newInstance(en, boy, PixelFormat.RGBA_8888, 3)
        val harita = AracHaritasi(ctx)
        ins.runOnMainSync {
            harita.baslat(okuyucu.surface, en, boy, 160)
            harita.rotayiGoster()
        }
        Thread.sleep(15000)
        var bmp: Bitmap? = null
        for (i in 0 until 20) {
            val img = okuyucu.acquireLatestImage()
            if (img != null) {
                val pl = img.planes[0]
                val b = Bitmap.createBitmap(pl.rowStride / pl.pixelStride, boy, Bitmap.Config.ARGB_8888)
                b.copyPixelsFromBuffer(pl.buffer)
                img.close()
                bmp = Bitmap.createBitmap(b, 0, 0, en, boy)
                break
            }
            Thread.sleep(500)
        }
        ins.runOnMainSync { harita.kapat() }
        // Harita GL is parcacigi yuzeyi birakana kadar bekle; yuzey erken kapanirsa emulatorde
        // tum GL (ekran cizimi dahil) dakikalarca takiliyordu.
        Thread.sleep(3000)
        okuyucu.close()
        val b = bmp
        assertTrue("arac yuzeyine hic kare gelmedi", b != null)
        // Ekran goruntusu: kabuk uzerinden /data/local/tmp'ye yaz (CI cekip yayinlar)
        val baytlar = java.io.ByteArrayOutputStream().also { b!!.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val (cikis, giris) = ins.uiAutomation.executeShellCommandRw("dd of=/data/local/tmp/12-arac-harita.png")
        android.os.ParcelFileDescriptor.AutoCloseOutputStream(giris).use { it.write(baytlar) }
        android.os.ParcelFileDescriptor.AutoCloseInputStream(cikis).use { it.readBytes() }
        // Harita cizildiyse cok sayida farkli renk olur; sari rota rengi de bulunmali.
        val renkler = HashSet<Int>()
        var sari = 0
        for (y in 0 until boy step 4) for (x in 0 until en step 4) {
            val p = b!!.getPixel(x, y)
            renkler += p
            val r = (p shr 16) and 255; val g = (p shr 8) and 255; val bl = p and 255
            if (r > 230 && g in 180..220 && bl < 100) sari++
        }
        android.util.Log.i("Daltoncycles", "TEST arac haritasi: ${renkler.size} renk, $sari sari nokta")
        assertTrue("harita cizilmedi (${renkler.size} renk)", renkler.size > 50)
        assertTrue("rota cizilmedi", sari > 10)
        SesServisi.rota.value = null
        SesServisi.konumlar.value = emptyMap()
    }
}
