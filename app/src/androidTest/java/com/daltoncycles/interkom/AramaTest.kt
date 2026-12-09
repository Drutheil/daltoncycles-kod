package com.daltoncycles.interkom

import android.Manifest
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Sahte telefon aramasi (adb emu gsm call) geldiginde mikrofon bekler, arama bitince geri doner. */
@RunWith(AndroidJUnit4::class)
class AramaTest {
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

    private fun bekle(ne: String, saniye: Int = 120, kosul: (Durum) -> Boolean) {
        val son = System.currentTimeMillis() + saniye * 1000L
        while (System.currentTimeMillis() < son) {
            if (kosul(SesServisi.durum.value)) return
            Thread.sleep(300)
        }
        assertTrue("$ne olmadi: ${SesServisi.durum.value}", false)
    }

    @Test fun aramaGelinceBeklerBitinceDoner() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("arama") == "1")
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val kod = Ayarlar("ws://10.0.2.2:7880", "devkey", "secret").kod()
        ContextCompat.startForegroundService(
            ctx,
            Intent(ctx, SesServisi::class.java).setAction(SesServisi.BAGLAN)
                .putExtra("kod", kod).putExtra("ad", "Arama"),
        )
        bekle("baglanma") { it.bagli }
        Log.i("Daltoncycles", "TEST_HAZIR")
        bekle("arama baslamasi") { it.aramada }
        bekle("arama bitmesi") { !it.aramada }
        bekle("yeniden baglanti") { it.bagli && !it.sessiz }
        Thread.sleep(3000) // mikrofon kapat-ac adiminin bitmesi icin
        ctx.startService(Intent(ctx, SesServisi::class.java).setAction(SesServisi.AYRIL))
        bekle("ayrilma") { !it.acik }
    }
}
