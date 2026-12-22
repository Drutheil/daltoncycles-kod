package com.daltoncycles.interkom

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import io.livekit.android.LiveKit
import io.livekit.android.room.Room
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Odadan herkes cikinca rota iptal olur; odada biri kaldiysa ya da rota odasina geciliyorsa kalir. */
@RunWith(AndroidJUnit4::class)
class RotaBosCihazTest {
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

    private fun bekle(ne: String, saniye: Int = 20, kosul: () -> Boolean) {
        val son = System.currentTimeMillis() + saniye * 1000L
        while (System.currentTimeMillis() < son) { if (kosul()) return; Thread.sleep(200) }
        assertTrue("$ne olmadi: ${SesServisi.durum.value} rota=${SesServisi.rota.value?.liderAd}", false)
    }

    private fun lider() = SesServisi.rota.value?.liderAd
    private fun kisi() = SesServisi.durum.value.kisiler.size

    @Test fun herkesCikincaRotaBiter() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        Adres.otomatikAyarla(ctx, false); YoneticiGiris.ayarla(ctx, true)
        val k = ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE)
        k.edit().putString("sunucu", SUNUCU).putString("anahtar", "devkey").putString("gizli", "secret").putString("ad", "Emre")
            .putBoolean(SesServisi.YOLCU, false).putBoolean("ilk_izinler", true)
            .remove(SesServisi.SON_ROTA).remove(SesServisi.SON_YASAK).remove(SesServisi.YASAKLI).commit()
        val oda = "rota-bos-${System.currentTimeMillis() % 100_000}"
        Odalar.gec(ctx, oda)
        val aliJeton = Jeton.uret("devkey", "secret", "u-ali", "Ali", System.currentTimeMillis() / 1000)
        val r = RotaBilgisi("Sile", listOf(Nokta(41.0, 29.0), Nokta(41.1, 29.5)), listOf("A", "B"), listOf(Nokta(41.0, 29.0), Nokta(41.1, 29.5)), "y", "Emre", System.currentTimeMillis())
        fun gir() {
            ContextCompat.startForegroundService(ctx, Intent(ctx, SesServisi::class.java).setAction(SesServisi.BAGLAN)
                .putExtra("kod", Giris.Yonetici(Ayarlar(SUNUCU, "devkey", "secret")).ayar.kod()).putExtra("ad", "Emre"))
            bekle("baglanma", 40) { SesServisi.durum.value.bagli }
            Thread.sleep(3000)
        }
        fun cik(gecis: Boolean = false) {
            ctx.startService(Intent(ctx, SesServisi::class.java).setAction(SesServisi.AYRIL).putExtra("gecis", gecis))
            bekle("ayrilma") { !SesServisi.durum.value.acik }
            Thread.sleep(6000)
        }
        gir()
        val a = LiveKit.create(ctx.applicationContext).also { runBlocking { it.connect(SUNUCU, aliJeton) } }
        assertNull(OdaYazici.yaz(ctx) { it.copy(rota = r) })
        bekle("rota") { lider() == "Emre" && kisi() == 2 }

        // 1) Odada Ali kaldi: rota durur, geri girince gelir
        cik(); gir()
        assertEquals("odada biri varken rota silindi", "Emre", lider())

        // 2) Herkes cikti: sunucu odayi kapatir, lider geri girse de rota gelmez
        a.disconnect(); bekle("Ali cikti") { kisi() == 1 }
        cik()
        assertNull("rota ekranda kaldi", SesServisi.rota.value)
        Thread.sleep(25_000)
        gir()
        assertNull("bos odadan sonra rota geri geldi", SesServisi.rota.value)
        cik()

        // 3) Geyik'te rota paylasip rota odasina gecis: rota tasinir
        Odalar.gec(ctx, Jeton.ANA_ODA); gir()
        assertNull(OdaYazici.yaz(ctx) { it.copy(rota = r) })
        bekle("Geyik rotasi") { lider() == "Emre" }
        Odalar.gec(ctx, "$oda-2"); cik(gecis = true); gir()
        assertEquals("gecerken rota kayboldu", "Emre", lider())
        cik()
        Odalar.gec(ctx, Jeton.ANA_ODA)
        android.util.Log.i("Daltoncycles", "ROTA_BOS_TAMAM")
    }
}
