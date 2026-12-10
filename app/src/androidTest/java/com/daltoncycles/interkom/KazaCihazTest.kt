package com.daltoncycles.interkom

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.View
import androidx.core.content.ContextCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections

/** Kaza uyarisi: geri sayim, iptal, gruba ve SMS'e bildirim, baskasinin uyarisini alma. */
@RunWith(AndroidJUnit4::class)
class KazaCihazTest {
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
    private val ins get() = InstrumentationRegistry.getInstrumentation()

    private fun bekle(ne: String, saniye: Int = 30, kosul: () -> Boolean) {
        val son = System.currentTimeMillis() + saniye * 1000L
        while (System.currentTimeMillis() < son) {
            if (kosul()) return
            Thread.sleep(200)
        }
        assertTrue("$ne olmadi: kaza=${SesServisi.kaza.value} durum=${SesServisi.durum.value}", false)
    }

    private fun kabuk(k: String) = ins.uiAutomation.executeShellCommand(k).use {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes().toString(Charsets.UTF_8)
    }

    private fun gunluk() = kabuk("logcat -d -s Daltoncycles")

    @Test fun kazaUyarisi() {
        val ctx = ins.targetContext
        Adres.otomatikAyarla(ctx, false)
        YoneticiGiris.ayarla(ctx, true)
        ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).edit()
            .putString("sunucu", "ws://10.0.2.2:7880").putString("anahtar", "devkey").putString("gizli", "secret")
            .putString("ad", "Emre").putString(SesServisi.ACIL_TELEFON, "05321234567")
            .putString(SesServisi.ACIL_TELEFON2, "05331112233").putString(SesServisi.ACIL_TELEFON3, "+905449998877")
            .putBoolean(SesServisi.KAZA_ARA, true).apply()
        val aramalar = Collections.synchronizedList(mutableListOf<String>())
        SesServisi.aramaYapici = { aramalar += it }
        SesServisi.aramaGecikmeMs = 500
        SesServisi.kayitSn = 4
        Aile.testTaban = "http://10.0.2.2:8090"
        val smsler = Collections.synchronizedList(mutableListOf<Pair<String, String>>())
        SesServisi.smsGonderici = { t, m -> smsler += t to m }
        SesServisi.kazaSureMs = 5000
        SesServisi.acil.value = emptyMap()
        kabuk("logcat -c")

        val g = Giris.Yonetici(Ayarlar("ws://10.0.2.2:7880", "devkey", "secret"))
        ContextCompat.startForegroundService(
            ctx, Intent(ctx, SesServisi::class.java).setAction(SesServisi.BAGLAN).putExtra("kod", g.ayar.kod()).putExtra("ad", "Emre"),
        )
        bekle("baglanma") { SesServisi.durum.value.bagli }

        ActivityScenario.launch(MainActivity::class.java).use { ekran ->
            // 0) Bagliyken ana ekranda surus haritasi
            Thread.sleep(4000)
            ekran.onActivity {
                val h = it.window.decorView.findViewWithTag<View>("anaHarita")
                val d = SesServisi.durum.value
                assertTrue("ana ekranda harita olmali: var=${h != null} shown=${h?.isShown} vis=${h?.visibility} h=${h?.height} acik=${d.acik} bagli=${d.bagli}",
                    h != null && h.isShown && h.height > 20)
                assertEquals(View.INVISIBLE, it.window.decorView.findViewWithTag<View>("yorunge").visibility)
                // Harita varken acil yardim, cikis ve hizli mesaj dugmeleri yerinde ve gorunur kalir
                assertTrue("kisiler haritada yan yana", it.window.decorView.findViewWithTag<View>("kisiSerit").isShown)
                for (t in listOf("acilYardim", "cikis", "hizliAc", "molaDugme")) {
                    val v = it.window.decorView.findViewWithTag<View>(t)
                    assertTrue("$t gorunmeli", v != null && v.isShown && v.height > 0)
                }
            }
            // Haritanin resmi gelsin (emulator konumu yoksa test konumu ver)
            val eskiKonum = KonumTakip.benim.value
            if (eskiKonum == null) KonumTakip.benim.value = Nokta(41.0082, 28.9784)
            bekle("ana harita resmi", 30) {
                var var_ = false
                ekran.onActivity { a ->
                    val k = a.window.decorView.findViewWithTag<android.widget.FrameLayout>("anaHarita")
                    var_ = k != null && (0 until k.childCount).any { i -> (k.getChildAt(i) as? android.widget.ImageView)?.drawable != null }
                }
                var_
            }
            kabuk("screencap -p /data/local/tmp/31-ana-harita.png")
            KonumTakip.benim.value = eskiKonum

            // Rota gonderildi -> lidere "Rotaya başla" -> herkese "Kazasız sürüşler" perdesi
            val cz = listOf(Nokta(41.008, 28.941), Nokta(41.043, 29.04))
            SesServisi.rotaBasladi.value = 0L
            SesServisi.rota.value = RotaBilgisi("Kilyos turu", cz, listOf("", ""), cz, "x", "Emre", 12345L)
            Thread.sleep(800)
            ekran.onActivity {
                val b = it.window.decorView.findViewWithTag<View>("rotaBasla")
                assertTrue("rotaya basla dugmesi gorunmeli", b.isShown)
                b.performClick()
            }
            bekle("kazasiz suruşler perdesi", 5) { SesServisi.rotaBasladi.value == 12345L }
            Thread.sleep(600)
            ekran.onActivity {
                assertTrue("perde gorunmeli", it.window.decorView.findViewWithTag<View>("baslaPerde").isShown)
                assertTrue("dugme gizlenmeli", !it.window.decorView.findViewWithTag<View>("rotaBasla").isShown)
            }
            kabuk("screencap -p /data/local/tmp/34-kazasiz-suruslar.png")
            ekran.onActivity { it.window.decorView.findViewWithTag<View>("baslaPerde").performClick() }
            SesServisi.rota.value = null

            // Gelen hizli mesaj: Grup sayfasindayken de ustte gorunur, Ayarlar'da gorunmez
            ekran.onActivity { it.window.decorView.findViewWithTag<View>("menu-grup").performClick() }
            Thread.sleep(500)
            SesServisi.gelenMesaj.value = GelenMesaj("Ahmet", "Benzin alalım", System.currentTimeMillis())
            Thread.sleep(600)
            ekran.onActivity { assertTrue("mesaj serit gorunmeli", it.window.decorView.findViewWithTag<View>("mesajSerit").isShown) }
            kabuk("screencap -p /data/local/tmp/35-hizli-mesaj-serit.png")
            ekran.onActivity { it.window.decorView.findViewWithTag<View>("menu-ayarlar").performClick() }
            Thread.sleep(500)
            ekran.onActivity { assertTrue("ayarlarda mesaj serit gizli", !it.window.decorView.findViewWithTag<View>("mesajSerit").isShown) }
            ekran.onActivity { it.window.decorView.findViewWithTag<View>("menu-sohbet").performClick() }
            Thread.sleep(300)
            // 1) Kaza algilandi -> geri sayim -> İyiyim ile iptal
            ins.runOnMainSync { SesServisi.tetikle!!() }
            bekle("geri sayim", 5) { SesServisi.kaza.value?.gonderildi == false }
            Thread.sleep(800)
            ekran.onActivity {
                assertEquals(View.VISIBLE, it.window.decorView.findViewWithTag<View>("kazaPerde").visibility)
            }
            kabuk("screencap -p /data/local/tmp/14-kaza-geri-sayim.png")
            ekran.onActivity { it.window.decorView.findViewWithTag<View>("kazaIptal").performClick() }
            bekle("iptal", 5) { SesServisi.kaza.value == null }
            Thread.sleep(6000)
            assertTrue("iptal edilen uyari SMS gondermemeli", smsler.isEmpty())
            assertTrue(gunluk().contains("kaza uyarısı iptal edildi"))
            ekran.onActivity { assertEquals(View.GONE, it.window.decorView.findViewWithTag<View>("kazaPerde").visibility) }

            // 1b) Interkomun ses tusu (telefon sesi degisir) iptal eder
            val am = ctx.getSystemService(android.media.AudioManager::class.java)
            val akis = android.media.AudioManager.STREAM_MUSIC
            am.setStreamVolume(akis, am.getStreamMaxVolume(akis) / 2, 0)
            Thread.sleep(500)
            ins.runOnMainSync { SesServisi.tetikle!!() }
            bekle("geri sayim 2", 5) { SesServisi.kaza.value?.gonderildi == false }
            Thread.sleep(1500)
            am.adjustStreamVolume(akis, android.media.AudioManager.ADJUST_LOWER, 0)
            bekle("ses tusu ile iptal", 5) { SesServisi.kaza.value == null }
            assertTrue(gunluk().contains("kaza: ses tuşu ile iptal"))
            Thread.sleep(6000)
            assertTrue("ses tusuyla iptal SMS gondermemeli", smsler.isEmpty())

            // 2) Iptal edilmezse gruba ve SMS'e gider
            ins.runOnMainSync { SesServisi.tetikle!!() }
            bekle("gonderilme", 12) { SesServisi.kaza.value?.gonderildi == true }
            bekle("grup mesaji", 10) { gunluk().contains("kaza bildirildi") }
            bekle("SMS", 5) { smsler.size >= 3 }
            assertEquals(listOf("05321234567", "05331112233", "+905449998877"), smsler.take(3).map { it.first })
            assertTrue(smsler[0].second, smsler[0].second.contains("Emre") && smsler[0].second.contains("kaza") && smsler[0].second.contains("/kayit/"))
            bekle("arama", 5) { aramalar.isNotEmpty() }
            assertEquals("05321234567", aramalar[0])
            // Ses kaydi aile sayfasina yuklenir
            val link = Regex("http://\\S+/kayit/\\S+").find(smsler[0].second)!!.value
            bekle("ses kaydi yuklendi", 25) {
                try {
                    val c = java.net.URL("$link.wav").openConnection() as java.net.HttpURLConnection
                    val ok = c.responseCode == 200 && c.inputStream.readBytes().size > 16000
                    c.disconnect(); ok
                } catch (e: Exception) { false }
            }
            // Yanlis alarm: iyiyim
            ctx.startService(Intent(ctx, SesServisi::class.java).setAction(SesServisi.KAZA_IPTAL))
            bekle("iyiyim", 5) { SesServisi.kaza.value == null }
            bekle("iyiyim SMS", 5) { smsler.size == 6 }
            assertTrue(smsler[3].second.contains("iyi olduğunu"))

            // 2b) Kaza provasi: kimseye SMS, arama, grup mesaji gitmez
            smsler.clear(); aramalar.clear()
            kabuk("logcat -c")
            SesServisi.provaSureMs = 3000
            ctx.startService(Intent(ctx, SesServisi::class.java).setAction(SesServisi.KAZA_PROVA))
            bekle("prova geri sayim", 5) { SesServisi.kaza.value?.prova == true }
            Thread.sleep(800)
            ekran.onActivity {
                assertTrue(it.window.decorView.findViewWithTag<android.widget.TextView>("kazaYazi").text.contains("PROVA"))
                val k = it.window.decorView
                assertTrue("kaza ekrani alt menunun ustunde olmali", k.findViewWithTag<View>("kazaPerde").elevation > k.findViewWithTag<View>("altMenu").elevation)
            }
            kabuk("screencap -p /data/local/tmp/27-kaza-prova.png")
            bekle("prova bitti", 10) { SesServisi.kaza.value?.gonderildi == true }
            bekle("prova gunlugu", 5) { gunluk().contains("kaza provası tamam: mesaj gönderilmedi") }
            Thread.sleep(2000)
            assertTrue("provada SMS gitmemeli: $smsler", smsler.isEmpty())
            assertTrue("provada arama olmamali", aramalar.isEmpty())
            assertTrue("provada gruba mesaj gitmemeli", !gunluk().contains("kaza bildirildi"))
            assertTrue(gunluk().contains("anons: Prova. Kaza algılandı"))
            assertTrue(gunluk().contains("saat bildirimi: PROVA: Kaza algılandı"))
            ekran.onActivity {
                assertTrue(it.window.decorView.findViewWithTag<android.widget.TextView>("kazaYazi").text.contains("kimseye mesaj gitmedi"))
                assertEquals("TAMAM", it.window.decorView.findViewWithTag<android.widget.TextView>("kazaIptal").text.toString())
            }
            ctx.startService(Intent(ctx, SesServisi::class.java).setAction(SesServisi.KAZA_IPTAL))
            bekle("prova kapandi", 5) { SesServisi.kaza.value == null }
            Thread.sleep(1500)
            assertTrue("prova bitince de SMS gitmemeli", smsler.isEmpty())
            // Ayarlarda prova dugmesi var
            ekran.onActivity { it.window.decorView.findViewWithTag<View>("ayarlar").performClick() }
            Thread.sleep(500)
            ekran.onActivity { assertTrue(it.window.decorView.findViewWithTag<View>("kazaProva") != null) }
            ekran.onActivity { it.window.decorView.findViewWithTag<View>("ayarlar").performClick() }
            Thread.sleep(500)

            // 2c) Acil yardim dugmesi: gruba mesaj gider, SMS gitmez
            ekran.onActivity { assertTrue(it.window.decorView.findViewWithTag<View>("acilYardim") != null) }
            ctx.startService(Intent(ctx, SesServisi::class.java).setAction(SesServisi.ACIL_YARDIM))
            bekle("acil yardim", 5) { SesServisi.kaza.value?.yardim == true }
            bekle("acil yardim gruba", 10) { gunluk().contains("acil yardım bildirildi") }
            Thread.sleep(800)
            ekran.onActivity {
                assertEquals("SORUN ÇÖZÜLDÜ", it.window.decorView.findViewWithTag<android.widget.TextView>("kazaIptal").text.toString())
            }
            // Kirmizi ekran her seyin onunde; "Sorun çözüldü"ye basinca yesile doner
            val ui = androidx.test.uiautomator.UiDevice.getInstance(ins)
            val cozBtn = ui.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.text("SORUN ÇÖZÜLDÜ")), 5000)
            assertTrue("kirmizi tam ekran acilmali", cozBtn != null && ui.hasObject(androidx.test.uiautomator.By.textContains("acil yardım mesajı")))
            kabuk("screencap -p /data/local/tmp/28-acil-yardim.png")
            cozBtn.click()
            bekle("acil yardim bitti", 5) { SesServisi.kaza.value == null }
            assertTrue("yesil cozuldu ekrani", ui.wait(androidx.test.uiautomator.Until.hasObject(androidx.test.uiautomator.By.text("Sorun çözüldü")), 3000))
            ui.wait(androidx.test.uiautomator.Until.gone(androidx.test.uiautomator.By.text("Sorun çözüldü")), 6000)
            Thread.sleep(1500)
            assertTrue("acil yardimda SMS gitmemeli", smsler.isEmpty())
            assertTrue(gunluk().contains("anons: Gruba sorunun çözüldüğü bildirildi"))
            // Baskasinin acil yardim istegi
            ins.runOnMainSync { SesServisi.testVeri!!("u-can", "Can", KazaMesaji.yardim("Can", Nokta(41.0, 29.0))) }
            bekle("yardim uyarisi", 5) { SesServisi.acil.value["u-can"]?.yardim == true }
            assertTrue(gunluk().contains("anons: Dikkat! Can acil yardım istiyor"))
            assertTrue("digerlerinde kirmizi ekran", ui.wait(androidx.test.uiautomator.Until.hasObject(androidx.test.uiautomator.By.text("Can acil yardım istiyor")), 5000))
            kabuk("screencap -p /data/local/tmp/38-acil-diger.png")
            Thread.sleep(800)
            ekran.onActivity {
                assertTrue(it.window.decorView.findViewWithTag<android.widget.TextView>("acilSerit").text.contains("Can acil yardım istiyor"))
            }
            ins.runOnMainSync { SesServisi.testVeri!!("u-can", "Can", KazaMesaji.iyi("Can")) }
            bekle("yardim kalkti", 5) { SesServisi.acil.value.isEmpty() }
            assertTrue(gunluk().contains("anons: Can sorunun çözüldüğünü bildirdi"))
            assertTrue("digerlerinde yesil cozuldu", ui.wait(androidx.test.uiautomator.Until.hasObject(androidx.test.uiautomator.By.text("Sorun çözüldü")), 5000))
            ui.wait(androidx.test.uiautomator.Until.gone(androidx.test.uiautomator.By.text("Sorun çözüldü")), 7000)

            // Baskasinin provasi PROVA olarak gorunur
            ins.runOnMainSync { SesServisi.testVeri!!("u-ali", "Ali", KazaMesaji.json("Ali", null, null, true)) }
            bekle("prova uyarisi", 5) { SesServisi.acil.value["u-ali"]?.prova == true }
            assertTrue(gunluk().contains("anons: Prova. Ali kaza provası yapıyor"))
            ins.runOnMainSync { SesServisi.testVeri!!("u-ali", "Ali", KazaMesaji.iyi("Ali", true)) }
            bekle("prova uyarisi kalkti", 5) { SesServisi.acil.value.isEmpty() }

            // 3) Gruptan birinin uyarisi gelir
            ins.runOnMainSync { SesServisi.testVeri!!("u-ahmet", "Ahmet", KazaMesaji.json("Ahmet", Nokta(41.0262, 29.0141))) }
            bekle("acil uyari", 5) { SesServisi.acil.value.containsKey("u-ahmet") }
            assertTrue(gunluk().contains("anons: Dikkat! Ahmet kaza yapmış olabilir"))
            Thread.sleep(800)
            ekran.onActivity {
                val s = it.window.decorView.findViewWithTag<android.widget.TextView>("acilSerit")
                assertEquals(View.VISIBLE, s.visibility)
                assertTrue(s.text.contains("Ahmet"))
            }
            kabuk("screencap -p /data/local/tmp/15-acil-uyari.png")
        }
        ActivityScenario.launch(HaritaActivity::class.java).use {
            Thread.sleep(10000)
            kabuk("screencap -p /data/local/tmp/16-acil-harita.png")
        }
        ins.runOnMainSync { SesServisi.testVeri!!("u-ahmet", "Ahmet", KazaMesaji.iyi("Ahmet")) }
        bekle("iyi mesaji", 5) { SesServisi.acil.value.isEmpty() }

        SesServisi.smsGonderici = null
        SesServisi.kazaSureMs = 30_000
        SesServisi.provaSureMs = 10_000
        SesServisi.aramaYapici = null
        SesServisi.aramaGecikmeMs = 5000
        SesServisi.kayitSn = 15
        Aile.testTaban = null
        // Cikis dugmesi: hem kanaldan hem programdan cikar
        ActivityScenario.launch(MainActivity::class.java).use { ekran ->
            Thread.sleep(800)
            ekran.onActivity { it.window.decorView.findViewWithTag<View>("cikis").performClick() }
            bekle("cikis", 10) { !SesServisi.durum.value.acik }
            Thread.sleep(1500)
            assertEquals(androidx.lifecycle.Lifecycle.State.DESTROYED, ekran.state)
        }
    }
}
