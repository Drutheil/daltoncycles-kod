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

/** Ag kopmasi ve yogun art arda baglanma/mikrofon denemeleri. Sadece ozel argumanla calisir. */
@RunWith(AndroidJUnit4::class)
class StresTest {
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
        SesServisi.isleyiciKapali = InstrumentationRegistry.getArguments().getString("isleyici") == "0"
    }
    private val ctx get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val kod = Ayarlar("ws://10.0.2.2:7880", "devkey", "secret").kod()

    private fun bekle(ne: String, saniye: Int = 90, kosul: (Durum) -> Boolean) {
        val son = System.currentTimeMillis() + saniye * 1000L
        while (System.currentTimeMillis() < son) {
            if (kosul(SesServisi.durum.value)) return
            Thread.sleep(250)
        }
        assertTrue("$ne olmadi: ${SesServisi.durum.value}", false)
    }

    private fun baglan() = ContextCompat.startForegroundService(
        ctx,
        Intent(ctx, SesServisi::class.java).setAction(SesServisi.BAGLAN).putExtra("kod", kod).putExtra("ad", "Stres"),
    )

    private fun komut(e: String) { ctx.startService(Intent(ctx, SesServisi::class.java).setAction(e)) }

    @Test fun yogunDeneme() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("stres") == "1")
        repeat(25) { tur ->
            baglan()
            bekle("$tur. baglanma") { it.bagli }
            repeat(1 + tur % 5) { komut(SesServisi.SESSIZ); Thread.sleep(30L * (tur % 7)) }
            komut(SesServisi.AYRIL)
            bekle("$tur. ayrilma") { !it.acik }
        }
        Log.i("Daltoncycles", "STRES_BITTI")
    }

    @Test fun agKopupGeriGelir() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("ag") == "1")
        baglan()
        bekle("ilk baglanma") { it.bagli }
        Log.i("Daltoncycles", "AG_HAZIR")
        bekle("kopma", 120) { !it.bagli }
        Log.i("Daltoncycles", "AG_KOPTU")
        bekle("geri baglanma", 180) { it.bagli && it.kisiler.isNotEmpty() }
        Log.i("Daltoncycles", "AG_GERI_GELDI")
        komut(SesServisi.AYRIL)
        bekle("ayrilma") { !it.acik }
    }
}
