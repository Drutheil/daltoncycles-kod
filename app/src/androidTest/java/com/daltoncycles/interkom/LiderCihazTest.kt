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

/** Rota lideri odadan cikinca liderlik kendiliginden geciyor mu? (gercek sunucu, sure 6 sn'ye indirilir) */
@RunWith(AndroidJUnit4::class)
class LiderCihazTest {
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

    @Test fun liderCikincaGecer() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val oda = "rota-lider-${System.currentTimeMillis() % 100_000}"
        SesServisi.liderSureMs = 6000
        Adres.otomatikAyarla(ctx, false)
        YoneticiGiris.ayarla(ctx, true)
        ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).edit()
            .putString("sunucu", SUNUCU).putString("anahtar", "devkey").putString("gizli", "secret").putString("ad", "Emre")
            .putBoolean(SesServisi.YOLCU, false).putBoolean("ilk_izinler", true)
            .remove(SesServisi.SON_ROTA).remove(SesServisi.SON_YASAK).remove(SesServisi.YASAKLI).apply()
        Odalar.gec(ctx, oda)
        val simdi = System.currentTimeMillis() / 1000
        val aliJeton = Jeton.uret("devkey", "secret", "u-ali", "Ali", simdi, rol = Jeton.YETKILI)
        fun ali(): Room = LiveKit.create(ctx.applicationContext).also { runBlocking { it.connect(SUNUCU, aliJeton) } }
        var a = ali()
        val r = RotaBilgisi("Sile", listOf(Nokta(41.0, 29.0), Nokta(41.1, 29.5)), listOf("A", "B"), listOf(Nokta(41.0, 29.0), Nokta(41.1, 29.5)), "u-ali", "Ali", System.currentTimeMillis())
        assertNull(Yonetim.odaBilgisi(SUNUCU, aliJeton, OdaBilgisi(rota = r).yaz()))
        ContextCompat.startForegroundService(ctx, Intent(ctx, SesServisi::class.java).setAction(SesServisi.BAGLAN)
            .putExtra("kod", Giris.Yonetici(Ayarlar(SUNUCU, "devkey", "secret")).ayar.kod()).putExtra("ad", "Emre"))
        bekle("baglanma", 40) { SesServisi.durum.value.bagli && kisi() == 2 && lider() == "Ali" }

        // 1) Kisa kopma: 3 sn sonra donuyor, liderlik degismez
        a.disconnect(); bekle("Ali cikti") { kisi() == 1 }
        Thread.sleep(2500)
        a = ali(); bekle("Ali dondu") { kisi() == 2 }
        Thread.sleep(10_000)
        assertEquals("kisa kopmada degisti", "Ali", lider())

        // 2) Yolcu lider olamaz
        Rol.ayarla(ctx, true)
        a.disconnect(); bekle("Ali cikti") { kisi() == 1 }
        Thread.sleep(11_000)
        assertEquals("yolcu lider oldu", "Ali", lider())

        // 3) Surucu olunca liderlik gecer, baglanti kopmaz
        SesServisi.anonsKaydi.clear()
        Rol.ayarla(ctx, false)
        bekle("liderlik gecti", 10) { lider() == "Emre" }
        bekle("anons", 5) { SesServisi.anonsKaydi.any { it.contains("Rota lideri artık sensin") } }
        assertTrue(SesServisi.durum.value.bagli)
        assertEquals(r.zaman, SesServisi.rota.value?.zaman)

        // 4) Eski lider donunce geri almaz
        a = ali(); bekle("Ali dondu") { kisi() == 2 }
        Thread.sleep(4000)
        assertEquals("Emre", lider())
        assertEquals("Emre", OdaBilgisi.coz(a.metadata).rota?.liderAd)

        a.disconnect()
        ctx.startService(Intent(ctx, SesServisi::class.java).setAction(SesServisi.AYRIL))
        bekle("ayrilma") { !SesServisi.durum.value.acik }
        Odalar.gec(ctx, Jeton.ANA_ODA)
        SesServisi.liderSureMs = 120_000
        Thread.sleep(4500)
        android.util.Log.i("Daltoncycles", "LIDER_TESTI_TAMAM")
    }
}
