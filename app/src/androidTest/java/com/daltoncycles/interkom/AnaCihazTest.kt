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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Sade ana ekran, Kapat onayi, park sorusu, "Motorum Nerede" ekrani. */
@RunWith(AndroidJUnit4::class)
class AnaCihazTest {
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
    private val SUNUCU = "ws://10.0.2.2:7880"
    private val ins get() = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = ins.targetContext
    private fun bekle(ne: String, saniye: Int = 20, kosul: () -> Boolean) {
        val son = System.currentTimeMillis() + saniye * 1000L
        while (System.currentTimeMillis() < son) { if (kosul()) return; Thread.sleep(200) }
        assertTrue("$ne olmadi: ${SesServisi.durum.value} anons=${SesServisi.anonsKaydi.toList()}", false)
    }
    private fun cek(ad: String) = ins.uiAutomation.executeShellCommand("screencap -p /data/local/tmp/an-$ad.png").use {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()
    }
    private fun dokun(yazi: String) = bekle("'$yazi' dugmesi", 10) {
        ins.uiAutomation.rootInActiveWindow?.findAccessibilityNodeInfosByText(yazi)
            ?.firstOrNull { it.text?.toString().equals(yazi, ignoreCase = true) }
            ?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) == true
    }
    private fun yaziVar(y: String) = ins.uiAutomation.rootInActiveWindow?.findAccessibilityNodeInfosByText(y)?.isNotEmpty() == true

    @Test fun anaEkran() {
        val k = ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE)
        Adres.otomatikAyarla(ctx, false); YoneticiGiris.ayarla(ctx, true)
        k.edit().remove("davet").putString("sunucu", SUNUCU).putString("anahtar", "devkey").putString("gizli", "secret").putString("ad", "Emre")
            .putBoolean("ilk_izinler", true).putBoolean("konum_soruldu", true).remove("park").commit()
        Odalar.gec(ctx, Jeton.ANA_ODA)
        ins.uiAutomation.executeShellCommand("logcat -c").close()
        // Eski bir park yeri: odaya baglaninca silinmeli
        Motorum.parkKaydet(ctx, Nokta(41.002, 29.002))

        ActivityScenario.launch(MainActivity::class.java).use { e ->
            Thread.sleep(9000)
            fun gorunur(etiket: String): Boolean {
                var g = false
                e.onActivity { g = it.window.decorView.findViewWithTag<View>(etiket)?.isShown == true }
                return g
            }
            fun bas(etiket: String) = e.onActivity { it.window.decorView.findViewWithTag<View>(etiket).performClick() }
            fun hal() = listOf("secimPerde", "altPanel", "acilYardim", "cikis", "menu-grup").joinToString { "$it=${gorunur(it)}" } + " " + SesServisi.durum.value
            cek("1-secim")
            assertTrue("secim ekrani: ${hal()}", gorunur("secimPerde") && gorunur("secInterkom") && gorunur("secMotorum"))
            bas("secMotorum"); Thread.sleep(20000); cek("2-motorum")
            assertTrue("park ekrani", yaziVar("Git  (yürüyerek)"))
            dokun("Geri"); Thread.sleep(2000)
            bas("secInterkom"); Thread.sleep(8000); cek("3-interkom")
            assertTrue("interkom ekrani: ${hal()}", !gorunur("secimPerde") && gorunur("altPanel") && gorunur("cikis"))
            assertTrue("odaya kendiliginden girmedi", !SesServisi.durum.value.acik)
            bas("baglan")
            bekle("baglanma", 40) { SesServisi.durum.value.bagli }
            bekle("park silindi", 25) { Motorum.park(ctx) == null }
            Thread.sleep(8000); cek("4-odada")
            val odada = hal()
            bas("cikis"); Thread.sleep(3000); cek("5-onay")
            assertTrue("onay yazisi", yaziVar("Odadan ve programdan çıkılacaktır."))
            dokun("Tamam"); Thread.sleep(3000); cek("6-park")
            assertTrue("park sorusu", yaziVar("park konumu"))
            dokun("Evet")
            bekle("cikis") { !SesServisi.durum.value.acik }
            // Odadaki tuslar en sonda denetlenir: biri eksikse diger adimlar yine denenmis olur
            assertTrue("odada: $odada", odada.startsWith("secimPerde=false, altPanel=true, acilYardim=true, cikis=true"))
        }
        assertTrue("park kaydedildi", Motorum.park(ctx) != null)
        Motorum.parkSil(ctx)
        assertNull(Motorum.park(ctx))
        assertEquals(Jeton.ANA_ODA, Jeton.ODA)
    }
}
