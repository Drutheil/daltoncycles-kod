package com.daltoncycles.interkom

import android.Manifest
import android.content.Context
import android.content.Intent
import android.view.View
import android.os.Build
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Telefon haritasi: ileri modunda gidis yonune doner, kuzey modunda donmez; ana ekran ve buyuk harita. */
@RunWith(AndroidJUnit4::class)
class YonCihazTest {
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
    private fun cek(ad: String) = ins.uiAutomation.executeShellCommand("screencap -p /data/local/tmp/yon-$ad.png").use {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()
    }
    private fun bekle(ne: String, oku: () -> Float?, hedef: Float) {
        val son = System.currentTimeMillis() + 25_000; var v: Float? = null
        while (System.currentTimeMillis() < son) {
            ins.runOnMainSync { KonumTakip.benim.value = Nokta(41.0780, 29.0120); KonumTakip.yon = 120f; v = oku() }
            val f = v; if (f != null && Math.abs(f - hedef) < 3f) return
            Thread.sleep(500)
        }
        assertTrue("$ne: beklenen $hedef, gelen $v", false)
    }

    @Test fun telefonHaritasiYonu() {
        val ctx = ins.targetContext
        Adres.otomatikAyarla(ctx, false); YoneticiGiris.ayarla(ctx, true)
        ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).edit().remove("telefonKuzey").putString("sunucu", "ws://10.0.2.2:7880")
            .putString("anahtar", "devkey").putString("gizli", "secret").putString("ad", "Emre").putBoolean("ilk_izinler", true).putBoolean(SesServisi.YOLCU, false).commit()
        SesServisi.rota.value = RotaBilgisi("Tur", listOf(Nokta(41.0900, 28.9850), Nokta(41.0650, 29.0420)), listOf("", ""), (0..20).map { Nokta(41.0900 - it * 0.00125, 28.9850 + it * 0.00285) }, "u", "Ali", 5)
        ActivityScenario.launch(MainActivity::class.java).use { e ->
            Thread.sleep(5000)
            fun oku(): Float? { return ana?.anaHarita?.kameraYonu }
            e.onActivity { ana = it }
            bekle("ana ekran ileri", ::oku, 120f); Thread.sleep(4000); cek("1-ana-ileri")
            e.onActivity { it.window.decorView.findViewWithTag<View>("haritaYon").performClick() }
            bekle("ana ekran kuzey", ::oku, 0f); Thread.sleep(4000); cek("2-ana-kuzey")
            // Buyuk harita ayni secimle acilir
            var b: HaritaActivity? = null
            val izle = ins.addMonitor(HaritaActivity::class.java.name, null, false)
            e.onActivity { it.startActivity(Intent(it, HaritaActivity::class.java)) }
            b = izle.waitForActivityWithTimeout(10_000) as HaritaActivity
            Thread.sleep(6000)
            ins.runOnMainSync { b!!.window.decorView.findViewWithTag<View>("haritaYon").performClick() }
            bekle("buyuk harita ileri", { b!!.kameraYonu }, 120f); Thread.sleep(3000); cek("3-buyuk-ileri")
            ins.runOnMainSync { b!!.window.decorView.findViewWithTag<View>("haritaYon").performClick() }
            bekle("buyuk harita kuzey", { b!!.kameraYonu }, 0f); Thread.sleep(3000); cek("4-buyuk-kuzey")
            ins.runOnMainSync { b!!.finish() }
        }
        ana = null; SesServisi.rota.value = null; KonumTakip.benim.value = null; KonumTakip.yon = null
        android.util.Log.i("Daltoncycles", "YON_TAMAM")
    }
    private var ana: MainActivity? = null
}
