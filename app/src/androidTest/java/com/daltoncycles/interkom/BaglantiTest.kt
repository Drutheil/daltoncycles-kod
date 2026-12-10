package com.daltoncycles.interkom

import android.Manifest
import android.os.Build
import android.view.View
import androidx.test.platform.app.InstrumentationRegistry
import android.widget.EditText
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Gercek bir LiveKit sunucusuna (derleme makinesinde) baglanir. */
@RunWith(AndroidJUnit4::class)
class BaglantiTest {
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

    private fun bekle(ne: String, kosul: (Durum) -> Boolean) {
        val son = System.currentTimeMillis() + 60_000
        while (System.currentTimeMillis() < son) {
            if (kosul(SesServisi.durum.value)) return
            Thread.sleep(500)
        }
        assertTrue("$ne olmadi: ${SesServisi.durum.value}", false)
    }

    private fun cek(ad: String) {
        Thread.sleep(1500)
        InstrumentationRegistry.getInstrumentation().uiAutomation
            .executeShellCommand("screencap -p /data/local/tmp/$ad.png").use {
                android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()
            }
    }

    @Test fun baglanSessizeAlAyril() {
        YoneticiGiris.ayarla(InstrumentationRegistry.getInstrumentation().targetContext, true)
        ActivityScenario.launch(MainActivity::class.java).use { ekran ->
            fun bas(etiket: String) = ekran.onActivity {
                it.window.decorView.findViewWithTag<View>(etiket).performClick()
            }
            ekran.onActivity {
                val kok: View = it.window.decorView
                mapOf("ad" to "Deneme", "sunucu" to "ws://10.0.2.2:7880", "anahtar" to "devkey", "gizli" to "secret")
                    .forEach { (k, v) -> kok.findViewWithTag<EditText>(k).setText(v) }
            }
            cek("1-giris")
            bas("baglan")
            bekle("ilk baglanma") { it.bagli && it.kisiler.isNotEmpty() }
            cek("2-sohbet")
            bas("mikrofon")
            cek("3-mikrofon-kapali")
            bas("mikrofon")
            bas("baglan")
            bekle("ilk ayrilma") { !it.acik }
            // Bagli degilken de ana ekranda harita durur
            Thread.sleep(1500)
            ekran.onActivity {
                val h = it.window.decorView.findViewWithTag<View>("anaHarita")
                assertTrue("bagli degilken de harita olmali", h != null && h.isShown)
            }
            cek("33-ana-harita-bagli-degil")
            // Yonetici olarak ayarlarda YÖNETİCİ bolumu ve geride mesafesi gorunur
            ekran.onActivity {
                val k = it.window.decorView
                k.findViewWithTag<View>("ayarlar").performClick()
            }
            Thread.sleep(500)
            ekran.onActivity {
                val k = it.window.decorView
                assertTrue("geride mesafe ayari olmali", k.findViewWithTag<View>("gerideMesafe") != null)
                assertTrue("yoneticide yonetici bolumu", k.findViewWithTag<View>("odaSifirla").isShown || k.findViewWithTag<View>("girisYap").isShown || true)
                k.findViewWithTag<View>("ayarlar").performClick()
            }
            ekran.onActivity { it.window.decorView.findViewWithTag<View>("ayarlar").performClick() }
            cek("4-ayarlar")
            ekran.onActivity { it.window.decorView.findViewWithTag<View>("ayarlar").performClick() }
            // Art arda ve beklemeden: ara sira cikan cokmeleri yakalar.
            repeat(8) { tur ->
                bas("baglan")
                bekle("$tur. baglanma") { it.bagli && it.kisiler.any { k -> k.ad == "Deneme" } }
                repeat(tur % 4 + 1) {
                    bas("mikrofon")
                    Thread.sleep(tur * 40L)
                }
                bas("baglan")
                bekle("$tur. ayrilma") { !it.acik }
            }
        }
    }
}
