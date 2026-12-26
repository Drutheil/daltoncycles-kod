package com.daltoncycles.interkom

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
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

    private fun adim(a: String) { android.util.Log.i("Daltoncycles", "ADIM $a") }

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
            // Motorum Nerede: mesafe ve park notu
            adim("motorum"); bas("secMotorum")
            bekle("mesafe", 60) { yaziVar("uzakta") }
            dokun("✏️  Park notu ekle")
            bekle("not penceresi", 15) { yaziVar("Park notu") }
            bekle("not yazildi", 15) {
                fun bul(n: android.view.accessibility.AccessibilityNodeInfo?): android.view.accessibility.AccessibilityNodeInfo? {
                    if (n == null) return null
                    if (n.isEditable) return n
                    for (i in 0 until n.childCount) bul(n.getChild(i))?.let { return it }
                    return null
                }
                val b = Bundle().apply { putCharSequence(android.view.accessibility.AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "Otopark B2, mavi kolon") }
                bul(ins.uiAutomation.rootInActiveWindow)?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SET_TEXT, b) == true
            }
            dokun("Kaydet")
            bekle("not gorunur", 15) { yaziVar("mavi kolon") }
            Thread.sleep(20000); cek("1-motorum")
            dokun("Geri"); Thread.sleep(3000)
            // Odadan ayril -> "park ettin mi" -> Hayir
            adim("ayril"); bas("secInterkom"); Thread.sleep(3000)
            bas("baglan")
            bekle("SOS gorunur", 120) { gorunur("acilYardim") }
            bas("baglan")
            bekle("ayrilinca soru", 20) { yaziVar("park ettin mi") }
            Thread.sleep(5000); cek("2-ayril")
            dokun("Hayır")
            bekle("ayrildi", 30) { !SesServisi.durum.value.acik }
            assertNull("Hayir: kaydetmemeli", Motorum.park(ctx))
            Thread.sleep(4000)
            // Tekrar baglan -> Kapat -> "Park ettim, kapat"
            adim("kapat"); bas("baglan")
            bekle("SOS gorunur 2", 120) { gorunur("acilYardim") }
            bekle("park silindi", 30) { Motorum.park(ctx) == null }
            bas("cikis")
            bekle("tek pencere", 20) { yaziVar("Sadece kapat") }
            Thread.sleep(5000); cek("3-kapat")
            dokun("Park ettim, kapat")
            bekle("cikis", 40) { !SesServisi.durum.value.acik }
            adim("cikti")
        }
        assertTrue("park kaydedildi", Motorum.park(ctx) != null)
        Motorum.parkSil(ctx)
        assertNull(Motorum.park(ctx))
        assertEquals(Jeton.ANA_ODA, Jeton.ODA)
    }
}
