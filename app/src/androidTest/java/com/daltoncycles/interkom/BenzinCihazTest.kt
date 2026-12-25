package com.daltoncycles.interkom

import android.Manifest
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.view.View
import androidx.core.content.ContextCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import io.livekit.android.LiveKit
import io.livekit.android.events.collect
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Benzin takibi ve sarj uyarisi: kaskta soyleniyor mu, gruba gidiyor mu, gelen gorunuyor mu. */
@RunWith(AndroidJUnit4::class)
class BenzinCihazTest {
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
    private fun anonsVar(p: String) = synchronized(SesServisi.anonsKaydi) { SesServisi.anonsKaydi.any { it.contains(p) } }
    private fun cek(ad: String) = ins.uiAutomation.executeShellCommand("screencap -p /data/local/tmp/bz-$ad.png").use {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()
    }

    @Test fun benzinVeSarj() {
        val k = ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE)
        Adres.otomatikAyarla(ctx, false); YoneticiGiris.ayarla(ctx, true)
        k.edit().remove("davet").putString("sunucu", SUNUCU).putString("anahtar", "devkey").putString("gizli", "secret").putString("ad", "Emre")
            .putBoolean("ilk_izinler", true).putBoolean(Benzin.ACIK, true).putBoolean(Benzin.GRUBA, true).putInt(Benzin.DEPO_KM, 200).commit()
        Benzin.dolduruldu(ctx)
        Odalar.gec(ctx, "rota-bz-${System.currentTimeMillis() % 1_000_000}")
        // Ikinci kisi: Ali
        val gelen = java.util.Collections.synchronizedList(mutableListOf<String>())
        val ali = LiveKit.create(ctx.applicationContext)
        Thread { runBlocking { try { ali.events.collect { o ->
            if (o is io.livekit.android.events.RoomEvent.DataReceived && o.topic == SesServisi.HIZLI_KONUSU) gelen += String(o.data)
        } } catch (e: Exception) { } } }.apply { isDaemon = true }.start()
        val t = System.currentTimeMillis() / 1000
        runBlocking { ali.connect(SUNUCU, Jeton.uret("devkey", "secret", "u-ali", "Ali", t)) }
        ContextCompat.startForegroundService(ctx, Intent(ctx, SesServisi::class.java).setAction(SesServisi.BAGLAN)
            .putExtra("kod", Giris.Yonetici(Ayarlar(SUNUCU, "devkey", "secret")).ayar.kod()).putExtra("ad", "Emre"))
        bekle("baglanma", 40) { SesServisi.durum.value.bagli }

        ActivityScenario.launch(MainActivity::class.java).use { e ->
            Thread.sleep(8000); cek("1-ana")
            Benzin.yolEkle(ctx, 172_000f) // 28 km kaldi
            bekle("benzin anonsu") { anonsVar("Benzin azalıyor, yaklaşık 28") }
            bekle("gruba benzin") { gelen.any { it.contains("\"benzin\"") } }
            Thread.sleep(1500); cek("2-ana-az")
            SesServisi.testPil = 12
            bekle("gruba pil") { gelen.any { it.contains("\"pil\"") && it.contains("12") } }
            Thread.sleep(2000)
            assertTrue("pil bir kez gitmeli: $gelen", gelen.count { it.contains("\"pil\"") } == 1)
            // Ali'den gelen
            runBlocking { ali.localParticipant.publishData("""{"t":"pil","y":9}""".toByteArray(), io.livekit.android.room.track.DataPublishReliability.RELIABLE, SesServisi.HIZLI_KONUSU) }
            bekle("gelen pil") { anonsVar("Ali telefonunun şarjı azaldı, yüzde 9") }
            Thread.sleep(1000); cek("3-gelen-sarj")
            e.onActivity { it.window.decorView.findViewWithTag<View>("benzinDugme").performClick() }
            Thread.sleep(1500); cek("4-soru")
            ins.uiAutomation.executeShellCommand("input keyevent 4").close(); Thread.sleep(1500)
            Thread.sleep(8000)
            e.onActivity { it.window.decorView.findViewWithTag<View>("menu-ayarlar").performClick() }
            Thread.sleep(1500)
            e.onActivity {
                val v = it.window.decorView.findViewWithTag<View>(SesServisi.PIL_GRUBA)
                v.requestRectangleOnScreen(Rect(0, -900, v.width, v.height + 200), true)
            }
            Thread.sleep(1500); cek("5-ayarlar")
            e.onActivity { it.window.decorView.findViewWithTag<View>("benzinAldim").performClick() }
            Thread.sleep(1000)
        }
        Benzin.dolduruldu(ctx)
        assertTrue(Benzin.kalanKm(ctx) == 200)
        SesServisi.testPil = null
        ali.disconnect()
        ctx.startService(Intent(ctx, SesServisi::class.java).setAction(SesServisi.AYRIL))
        bekle("ayrilma") { !SesServisi.durum.value.acik }
        k.edit().putBoolean(Benzin.ACIK, false).commit(); Odalar.gec(ctx, Jeton.ANA_ODA)
        android.util.Log.i("Daltoncycles", "BENZIN_TAMAM")
    }
}
