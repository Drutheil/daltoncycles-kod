package com.daltoncycles.interkom

import android.view.View
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Alt menu: her sekme dogru sayfayi acar, menu sayfalarin ustunde hep gorunur. */
@RunWith(AndroidJUnit4::class)
class MenuCihazTest {
    private val ins get() = InstrumentationRegistry.getInstrumentation()

    private fun kabuk(k: String) = ins.uiAutomation.executeShellCommand(k).close()

    @Test fun altMenu() {
        // Onceki testten kalan baglanti konumlari surekli ezmesin: once odadan cik
        val ctx = ins.targetContext
        if (SesServisi.durum.value.acik) {
            ctx.startService(android.content.Intent(ctx, SesServisi::class.java).setAction(SesServisi.AYRIL))
            val son = System.currentTimeMillis() + 15_000
            while (SesServisi.durum.value.acik && System.currentTimeMillis() < son) Thread.sleep(300)
        }
        ActivityScenario.launch(MainActivity::class.java).use { e ->
            Thread.sleep(800)
            e.onActivity {
                val k = it.window.decorView
                val menu = k.findViewWithTag<View>("altMenu")
                assertEquals(View.VISIBLE, menu.visibility)
                assertTrue("menu ekranin altinda olmali", menu.bottom >= k.findViewWithTag<View>("acilYardim").bottom)
                for (t in listOf("sohbet", "harita", "grup", "rotalar", "ayarlar")) assertTrue(t, k.findViewWithTag<View>("menu-$t") != null)
                k.findViewWithTag<View>("menu-ayarlar").performClick()
            }
            Thread.sleep(700)
            e.onActivity {
                val k = it.window.decorView
                assertTrue("ayarlar acilmali", k.findViewWithTag<View>("kazaAcik").isShown)
                // Sayfa acikken menu hala ustte ve tiklanabilir
                val menu = k.findViewWithTag<View>("altMenu")
                val r = android.graphics.Rect(); assertTrue(menu.getGlobalVisibleRect(r))
            }
            kabuk("screencap -p /data/local/tmp/29-alt-menu.png")
            e.onActivity { it.window.decorView.findViewWithTag<View>("menu-sohbet").performClick() }
            Thread.sleep(500)
            e.onActivity { assertTrue("ayarlar kapanmali", !it.window.decorView.findViewWithTag<View>("kazaAcik").isShown) }

            // Rotalar: pencere alt menunun USTUNDE acilir, menu gorunur ve dokunulabilir kalir
            val ui = androidx.test.uiautomator.UiDevice.getInstance(ins)
            var menuUst = 0
            e.onActivity {
                val m = it.window.decorView.findViewWithTag<View>("altMenu")
                val r = IntArray(2); m.getLocationOnScreen(r); menuUst = r[1]
                it.window.decorView.findViewWithTag<View>("menu-rotalar").performClick()
            }
            Thread.sleep(1200)
            val baslik = ui.findObject(androidx.test.uiautomator.By.text("Rotalarım"))
            assertTrue("rotalar penceresi acilmali", baslik != null)
            assertTrue("rota ekle secenegi", ui.findObject(androidx.test.uiautomator.By.textContains("Rota ekle")) != null)
            val kapat = ui.findObject(androidx.test.uiautomator.By.text(java.util.regex.Pattern.compile("(?i)kapat")))
            assertTrue("pencere menunun ustunde bitmeli: kapat=${kapat?.visibleBounds} menu=$menuUst", kapat != null && kapat.visibleBounds.bottom <= menuUst + 2)
            kabuk("screencap -p /data/local/tmp/32-rotalar-menu.png")
            // Menuden Sohbet'e dokun (gercek dokunus): pencere kapanmali
            val sohbet = ui.findObject(androidx.test.uiautomator.By.desc("Sohbet"))
            assertTrue("menu dokunulabilir olmali", sohbet != null)
            sohbet.click()
            Thread.sleep(800)
            assertTrue("sohbete basinca rotalar kapanmali", ui.findObject(androidx.test.uiautomator.By.text("Rotalarım")) == null)

            // Rota denemesi: haritada sahte motorlar, kisi seridinde gorunurler; gruba bir sey gitmez
            ins.runOnMainSync { RotaDeneme.baslat(kotlinx.coroutines.MainScope(), 1) }
            Thread.sleep(6000)
            assertTrue("sahte motorlar konumlarda olmali", SesServisi.konumlar.value.keys.count { it.startsWith("sim-") } == 4)
            e.onActivity { assertTrue("kisi seridi gorunmeli", it.window.decorView.findViewWithTag<View>("kisiSerit").isShown) }
            kabuk("screencap -p /data/local/tmp/36-rota-denemesi.png")
            // Tam ekran haritada da: altta odadakiler yan yana ve son hizli mesajlar
            SesServisi.mesajEkle(GelenMesaj("🏍 Ahmet", "Benzin alalım", System.currentTimeMillis()))
            // HaritaActivity'yi ana ekrandan ac (ActivityScenario gorevi temizleyip ana ekrani kapatiyordu)
            e.onActivity { it.startActivity(android.content.Intent(it, HaritaActivity::class.java)) }
            val hu = androidx.test.uiautomator.UiDevice.getInstance(ins)
            assertTrue("haritada acil", hu.wait(androidx.test.uiautomator.Until.hasObject(androidx.test.uiautomator.By.textContains("Acil")), 8000))
            for (t in listOf("Mola", "Mesaj", "Benzin alalım")) assertTrue(t, hu.hasObject(androidx.test.uiautomator.By.textContains(t)))
            assertTrue("haritada da alt menu", hu.hasObject(androidx.test.uiautomator.By.desc("Grup")) && hu.hasObject(androidx.test.uiautomator.By.desc("Ayarlar")))
            Thread.sleep(2500)
            kabuk("screencap -p /data/local/tmp/37-harita-panel.png")
            hu.pressBack()
            Thread.sleep(800)
            ins.runOnMainSync { RotaDeneme.dur() }
            assertTrue("deneme bitince temizlenmeli", SesServisi.konumlar.value.keys.none { it.startsWith("sim-") })

            // Grup radari: kim onde, kim geride
            val eskiBen = KonumTakip.benim.value
            val simdi = System.currentTimeMillis()
            fun konumlariKoy() {
                KonumTakip.benim.value = Nokta(41.0, 29.0)
                SesServisi.konumlar.value = mapOf(
                    "u-a" to Konum("Ahmet", Nokta(41.011, 29.004), 0f, simdi),
                    "u-m" to Konum("Murat", Nokta(41.03, 28.985), 0f, simdi),
                    "u-v" to Konum("Veli", Nokta(40.985, 28.995), 0f, simdi),
                )
            }
            konumlariKoy()
            e.onActivity { it.window.decorView.findViewWithTag<View>("menu-grup").performClick() }
            // Onceki testten kalan servis konumlari ezebilir: radar dolana kadar yeniden koy (en cok 8 sn)
            var dolu = false
            for (i in 0 until 16) {
                Thread.sleep(500)
                e.onActivity { dolu = it.window.decorView.findViewWithTag<View>("grupRadari").contentDescription?.toString()?.contains("Veli") == true }
                if (dolu) break
                konumlariKoy()
            }
            e.onActivity {
                val r = it.window.decorView.findViewWithTag<View>("grupRadari")
                assertTrue("radar gorunmeli", r.isShown)
                val t = r.contentDescription.toString()
                assertTrue(t, t.contains("Ahmet") && t.contains("Murat") && t.contains("Veli"))
            }
            kabuk("screencap -p /data/local/tmp/30-grup-radari.png")
            Thread.sleep(500)
            SesServisi.konumlar.value = emptyMap()
            KonumTakip.benim.value = eskiBen
            e.onActivity { it.window.decorView.findViewWithTag<View>("menu-sohbet").performClick() }
        }
    }
}
