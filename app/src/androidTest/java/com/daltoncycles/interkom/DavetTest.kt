package com.daltoncycles.interkom

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import androidx.core.content.ContextCompat
import android.os.Build
import android.util.Log
import android.view.View
import android.widget.EditText
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Yonetici davet uretir, davetle uye girer; yonetici odadan cikarma islemini sunucuya yaptirir. */
@RunWith(AndroidJUnit4::class)
class DavetTest {
    @get:Rule
    val izin: GrantPermissionRule = GrantPermissionRule.grant(
        *buildList {
            add(Manifest.permission.RECORD_AUDIO)
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= 31) add(Manifest.permission.BLUETOOTH_CONNECT)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.toTypedArray(),
    )

    @org.junit.Before fun adresiSabitle() {
        // Testler derleme makinesindeki sunucuya baglanir; depodaki gercek adres kullanilmasin.
        Adres.otomatikAyarla(androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext, false)
    }
    private val ins get() = InstrumentationRegistry.getInstrumentation()

    private fun bekle(ne: String, saniye: Int = 60, kosul: (Durum) -> Boolean) {
        val son = System.currentTimeMillis() + saniye * 1000L
        while (System.currentTimeMillis() < son) {
            if (kosul(SesServisi.durum.value)) return
            Thread.sleep(250)
        }
        assertTrue("$ne olmadi: ${SesServisi.durum.value}", false)
    }

    private fun kabuk(k: String) = ins.uiAutomation.executeShellCommand(k).use {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()
    }

    private fun cek(ad: String) {
        Thread.sleep(1500)
        kabuk("screencap -p /data/local/tmp/$ad.png")
    }

    private fun sunucuBekle(ekran: ActivityScenario<MainActivity>, metin: String) {
        val son = System.currentTimeMillis() + 30_000
        var simdi = ""
        while (System.currentTimeMillis() < son) {
            ekran.onActivity {
                val v = it.window.decorView.findViewWithTag<android.widget.TextView>("sunucu-durum")
                simdi = if (v.visibility == View.VISIBLE) v.text.toString() else ""
            }
            if (simdi.contains(metin)) return
            Thread.sleep(500)
        }
        assertTrue("sunucu durumu '$metin' olmadi: '$simdi'", false)
    }

    /** 0,4 saniyelik bip (16 bit, 16 kHz WAV). */
    private fun bipSesi(): ByteArray {
        val oran = 16000
        val ornek = oran * 4 / 10
        val veri = java.nio.ByteBuffer.allocate(44 + ornek * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        veri.put("RIFF".toByteArray()).putInt(36 + ornek * 2).put("WAVE".toByteArray())
        veri.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(oran).putInt(oran * 2).putShort(2).putShort(16)
        veri.put("data".toByteArray()).putInt(ornek * 2)
        for (i in 0 until ornek) veri.putShort((Math.sin(2 * Math.PI * 880 * i / oran) * 8000).toInt().toShort())
        return veri.array()
    }

    @Test fun davetUyeVeYonetim() {
        MainActivity.lastDavet = null
        Aile.testTaban = "http://10.0.2.2:8090"
        val ctx0 = ins.targetContext
        YoneticiGiris.ayarla(ctx0, false)
        ctx0.getSharedPreferences(Giris.KAYIT, 0).edit().remove("davet").apply()
        // 0) Giris yapmadan sunucu ayarlari girilse de yonetici olunmaz; yanlis sifre reddedilir
        ActivityScenario.launch(MainActivity::class.java).use { ekran ->
            ekran.onActivity {
                val kok: View = it.window.decorView
                mapOf("sunucu" to "ws://10.0.2.2:7880", "anahtar" to "devkey", "gizli" to "secret", "ad" to "Emre")
                    .forEach { (k, v) -> kok.findViewWithTag<EditText>(k).setText(v) }
                assertEquals(View.GONE, kok.findViewWithTag<View>("rozet").visibility)
                assertEquals(View.GONE, kok.findViewWithTag<View>("yonetim").visibility)
                kok.findViewWithTag<View>("ayarlar").performClick()
                kok.findViewWithTag<EditText>("girisKullanici").setText("Emre")
                kok.findViewWithTag<EditText>("girisSifre").setText("yanlis-sifre")
                kok.findViewWithTag<View>("girisYap").performClick()
            }
            Thread.sleep(4000)
            cek("4b-yonetici-girisi")
            assertFalse(YoneticiGiris.acikMi(ctx0))
            ekran.onActivity { assertEquals(View.GONE, it.window.decorView.findViewWithTag<View>("rozet").visibility) }
        }
        assertFalse(YoneticiGiris.dogrula("Ali", "yanlis"))
        YoneticiGiris.ayarla(ctx0, true)

        // 0) Buyuk yazi boyutunda ust cubuktaki dugmeler ekrandan tasmamali
        val kabukK = { k: String -> InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(k).close() }
        kabukK("settings put system font_scale 1.3")
        Thread.sleep(1500)
        ActivityScenario.launch(MainActivity::class.java).use { ekran ->
            Thread.sleep(1500)
            ekran.onActivity {
                val kok: View = it.window.decorView
                val en = kok.width
                val b = kok.findViewWithTag<android.widget.TextView>("baslikYazi")
                assertTrue("baslik kesik gorunuyor", b.visibility != View.VISIBLE || (b.layout?.getEllipsisCount(0) ?: 0) == 0)
                for (t in listOf("haritaAc", "yonetim", "ayarlar")) {
                    val v = kok.findViewWithTag<View>(t)
                    if (t == "yonetim" && v.visibility != View.VISIBLE) continue
                    val yer = IntArray(2).also { a -> v.getLocationOnScreen(a) }
                    assertTrue("$t ekrandan tasiyor: ${yer[0]}+${v.width} > $en", yer[0] + v.width <= en && v.width > 0)
                }
            }
            cek("4f-buyuk-yazi")
        }
        kabukK("settings put system font_scale 1.0")
        Thread.sleep(1500)

        // 1) Yonetici: davet olustur
        ActivityScenario.launch(MainActivity::class.java).use { ekran ->
            ekran.onActivity {
                val kok: View = it.window.decorView
                mapOf("sunucu" to "ws://10.0.2.2:7880", "anahtar" to "devkey", "gizli" to "secret", "ad" to "Emre")
                    .forEach { (k, v) -> kok.findViewWithTag<EditText>(k).setText(v) }
                kok.findViewWithTag<EditText>("davetAd").setText("Ali")
                assertEquals(View.VISIBLE, kok.findViewWithTag<View>("rozet").visibility)
                assertEquals(View.VISIBLE, kok.findViewWithTag<View>("yonetim").visibility)
                kok.findViewWithTag<View>("ayarlar").performClick()
            }
            cek("4c-ayarlar-yonetici")
            ekran.onActivity {
                it.window.decorView.findViewWithTag<View>("tasimaAc").performClick()
                assertEquals("ws://10.0.2.2:7880", it.window.decorView.findViewWithTag<android.widget.TextView>("adresYazi").text.toString())
            }
            cek("4d-tasima")
            kabuk("input keyevent 4")
            Thread.sleep(500)
            sunucuBekle(ekran, "Sunucu açık · oda boş")
            cek("5a-sunucu-acik")
            // Kapali sunucu: yanlis port
            ekran.onActivity { it.window.decorView.findViewWithTag<EditText>("sunucu").setText("ws://10.0.2.2:7999") }
            sunucuBekle(ekran, "Sunucu kapalı")
            ekran.onActivity { it.window.decorView.findViewWithTag<EditText>("sunucu").setText("ws://10.0.2.2:7880") }
            sunucuBekle(ekran, "Sunucu açık")
            ekran.onActivity { it.window.decorView.findViewWithTag<View>("yonetim").performClick() }
            cek("5-yonetici")
            ekran.onActivity { it.window.decorView.findViewWithTag<View>("davetUret").performClick() }
            ekran.onActivity {
                val kok: View = it.window.decorView
                for (i in 1..3) assertEquals(View.VISIBLE, kok.findViewWithTag<View>("davetAdim$i").isShown.let { g -> if (g) View.VISIBLE else View.GONE })
            }
            cek("5b-davet-adimlari")
            ekran.onActivity { it.window.decorView.findViewWithTag<View>("davetAdim1").performClick() }
            Thread.sleep(2500)
            kabuk("input keyevent 4")
            Thread.sleep(1000)
            ekran.onActivity {
                val t = it.window.decorView.findViewWithTag<android.widget.TextView>("davetAdim1").text.toString()
                assertTrue("1. adim isaretlenmedi: $t", t.startsWith("✓"))
            }
            Thread.sleep(1000)
        }
        val mesaj = MainActivity.lastDavet ?: error("davet olusmadi")
        val uye = Giris.coz(mesaj) as Giris.Uye
        assertEquals("Ali", uye.ad)
        assertFalse(mesaj.contains("secret"))

        // 2) Uye: daveti yapistir ve baglan
        ActivityScenario.launch(MainActivity::class.java).use { ekran ->
            ekran.onActivity {
                val kok: View = it.window.decorView
                YoneticiGiris.ayarla(it, false)
                it.getSharedPreferences(Giris.KAYIT, 0).edit().remove("davet").apply()
                listOf("sunucu", "anahtar", "gizli", "ad").forEach { t -> kok.findViewWithTag<EditText>(t).setText("") }
            }
            cek("0-karsilama")
            ekran.onActivity {
                it.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("d", mesaj))
                it.window.decorView.findViewWithTag<View>("yapistir").performClick()
            }
            ekran.onActivity {
                val kok: View = it.window.decorView
                val ad = kok.findViewWithTag<EditText>("ad")
                assertEquals("Ali", ad.text.toString())
                assertFalse(ad.isEnabled)
                assertEquals(View.GONE, kok.findViewWithTag<View>("rozet").visibility)
            }
            sunucuBekle(ekran, "Sunucu açık")
            cek("6-uye-giris")
            ekran.onActivity { it.window.decorView.findViewWithTag<View>("baglan").performClick() }
            bekle("uye baglanma") { it.bagli && it.kisiler.any { k -> k.ben && k.ad == "Ali" } }
            assertFalse(SesServisi.durum.value.yonetici)
            // Yonetici odayi sifirlar: uye cikar ve kendiliginden geri girmez
            val yon = Giris.Yonetici(Ayarlar("ws://10.0.2.2:7880", "devkey", "secret"))
            val hata = Yonetim.odayiSifirla(yon.sunucu, yon.jeton("Emre", "y-test"))
            assertEquals(null, hata)
            bekle("sifirlaninca durma", 30) { !it.acik && it.bilgi == "Yönetici odayı sıfırladı" }
        }

        // 2b) Davet kodu tek kullanimlik: ilk giriste kalici girise donustu, ayni kod ikinci kez girmez
        val kayitli = ctx0.getSharedPreferences(Giris.KAYIT, 0).getString("davet", "").orEmpty()
        val kalici = Giris.coz(kayitli) as Giris.Uye
        assertFalse("davet kalici jetonla degismeli", Jeton.davetMi(kalici.jeton))
        assertTrue(Jeton.davetMi(uye.jeton))
        assertEquals("Ali", kalici.ad)
        ContextCompat.startForegroundService(
            ctx0, Intent(ctx0, SesServisi::class.java).setAction(SesServisi.BAGLAN).putExtra("kod", uye.kod()).putExtra("ad", "Ali"),
        )
        bekle("ikinci kullanim reddi", 30) { !it.acik && it.bilgi.contains("daha önce kullanılmış") }
        // Suresi dolmus davet de girmez
        val eski = Giris.Yonetici(Ayarlar("ws://10.0.2.2:7880", "devkey", "secret"))
            .davetUret("Eski", simdi = System.currentTimeMillis() / 1000 - 13 * 3600)
        ContextCompat.startForegroundService(
            ctx0, Intent(ctx0, SesServisi::class.java).setAction(SesServisi.BAGLAN).putExtra("kod", eski).putExtra("ad", "Eski"),
        )
        bekle("suresi dolmus reddi", 30) { !it.acik && it.bilgi.contains("süresi dolmuş") }

        // 3) Yonetici olarak baglan: kendi sesi, hat olcumu, bildirim, odadan cikarma
        YoneticiGiris.ayarla(ctx0, true)
        assertEquals(null, Sesler.kaydet(ctx0, Sesler.Olay.BAGLANDIN, java.io.ByteArrayInputStream(bipSesi()), "bip.wav"))
        ActivityScenario.launch(MainActivity::class.java).use { ekran ->
            ekran.onActivity {
                val kok: View = it.window.decorView
                mapOf("sunucu" to "ws://10.0.2.2:7880", "anahtar" to "devkey", "gizli" to "secret", "ad" to "Emre")
                    .forEach { (k, v) -> kok.findViewWithTag<EditText>(k).setText(v) }
                kok.findViewWithTag<View>("baglan").performClick()
            }
            bekle("yonetici baglanma") { it.bagli && it.yonetici && it.kisiler.any { k -> k.ben && k.yonetici } }
            bekle("hat olcumu", 30) { it.baglanti.isNotEmpty() }
            val kayit = String(kabuk("logcat -d -s Daltoncycles"))
            assertTrue("baglaninca kendi sesi calmadi", kayit.contains("ses çaldı: BAGLANDIN"))
            Sesler.sil(ctx0, Sesler.Olay.BAGLANDIN)
            // Gurultu isleyici gercek mikrofon sesine baglandi mi?
            Thread.sleep(1500)
            assertTrue("gurultu isleyici calismadi", SesServisi.gurultu.cagri > 50)
            assertEquals("float", SesServisi.gurultu.bicim)
            ekran.onActivity {
                val kok: View = it.window.decorView
                kok.findViewWithTag<View>("ayarlar").performClick()
                kok.findViewWithTag<android.widget.Switch>("konusunca").isChecked = true
            }
            Thread.sleep(800)
            cek("4e-gurultu")
            ekran.onActivity {
                val kok: View = it.window.decorView
                kok.findViewWithTag<android.widget.Switch>("konusunca").isChecked = false
                kok.findViewWithTag<View>("ayarlar").performClick()
            }
            Log.i("Daltoncycles", "TEST hat=${SesServisi.durum.value.baglanti}")
            cek("7-gosterge")
            ekran.onActivity {
                it.window.decorView.findViewWithTag<Yorunge>("yorunge").ornek = listOf(
                    Kisi("Emre", false, true, "a", true),
                    Kisi("Ahmet", true, false, "b"),
                    Kisi("Can", false, false, "c"),
                    Kisi("Burak", false, false, "d", sesKapali = true),
                    Kisi("Selin", false, false, "e"),
                    Kisi("Mert", false, false, "f"),
                )
            }
            cek("9-yorunge")
            ekran.onActivity { it.window.decorView.findViewWithTag<Yorunge>("yorunge").ornek = null }
            kabuk("cmd statusbar expand-notifications")
            cek("8-bildirim")
            kabuk("cmd statusbar collapse")
            val ben = SesServisi.durum.value.kisiler.first { it.ben }.kimlik
            val ctx = ins.targetContext
            ctx.startService(
                Intent(ctx, SesServisi::class.java).setAction(SesServisi.YONET)
                    .putExtra("islem", SesServisi.CIKAR).putExtra("kimlik", ben),
            )
            // Cikarilan kisi otomatik geri girmez
            bekle("cikarilinca durma", 30) { !it.acik && it.bilgi == "Yönetici seni odadan çıkardı" }
            Thread.sleep(8000)
            assertFalse("cikarilan geri girdi", SesServisi.durum.value.acik)
            cek("10-cikarildi")
        }

        // 4) Yetkili uye: susturma/cikarma yetkisi kendi davetinden gelir
        val yetkiliDavet = Giris.Yonetici(Ayarlar("ws://10.0.2.2:7880", "devkey", "secret")).davetUret("Veli", yetkili = true)
        YoneticiGiris.ayarla(ctx0, false)
        ctx0.getSharedPreferences(Giris.KAYIT, 0).edit().putString("davet", yetkiliDavet).apply()
        ActivityScenario.launch(MainActivity::class.java).use { ekran ->
            ekran.onActivity {
                val kok: View = it.window.decorView
                val r = kok.findViewWithTag<android.widget.TextView>("rozet")
                assertEquals(View.VISIBLE, r.visibility)
                assertEquals("YETKİLİ", r.text.toString())
                assertEquals(View.GONE, kok.findViewWithTag<View>("yonetim").visibility)
                kok.findViewWithTag<View>("baglan").performClick()
            }
            bekle("yetkili baglanma") { it.bagli && it.yetkili && !it.yonetici && it.kisiler.any { k -> k.ben && k.yetkili } }
            val ben = SesServisi.durum.value.kisiler.first { it.ben }.kimlik
            val ctx = ins.targetContext
            ctx.startService(
                Intent(ctx, SesServisi::class.java).setAction(SesServisi.YONET)
                    .putExtra("islem", SesServisi.CIKAR).putExtra("kimlik", ben),
            )
            bekle("yetkili cikarma", 30) { !it.acik && it.bilgi == "Yönetici seni odadan çıkardı" }
        }
        ctx0.getSharedPreferences(Giris.KAYIT, 0).edit().remove("davet").apply()
        Aile.testTaban = null
    }
}
