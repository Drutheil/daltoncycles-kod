package com.daltoncycles.interkom

import android.Manifest
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Build
import android.view.View
import android.widget.EditText
import androidx.core.content.ContextCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import io.livekit.android.LiveKit
import io.livekit.android.events.collect
import io.livekit.android.room.track.DataPublishReliability
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Acil bilgi karti, bakim hatirlatma, park yeri, surus ozeti. */
@RunWith(AndroidJUnit4::class)
class MotorumCihazTest {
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
    private fun cek(ad: String) = ins.uiAutomation.executeShellCommand("screencap -p /data/local/tmp/mt-$ad.png").use {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()
    }
    private fun geri() { ins.uiAutomation.executeShellCommand("input keyevent 4").close(); Thread.sleep(1500) }

    @Test fun motorum() {
        val k = ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE)
        Adres.otomatikAyarla(ctx, false); YoneticiGiris.ayarla(ctx, true)
        k.edit().remove("davet").putString("sunucu", SUNUCU).putString("anahtar", "devkey").putString("gizli", "secret").putString("ad", "Emre")
            .putBoolean("ilk_izinler", true).putBoolean(Motorum.BAKIM, true)
            .remove("toplamM").remove("surusM").remove("park").remove("yapildi_ZINCIR").remove("yapildi_YAG").commit()
        Motorum.kalan(ctx, Motorum.Bakim.ZINCIR); Motorum.kalan(ctx, Motorum.Bakim.YAG)
        Odalar.gec(ctx, "rota-mt-${System.currentTimeMillis() % 1_000_000}")
        val gelen = java.util.Collections.synchronizedList(mutableListOf<String>())
        val ali = LiveKit.create(ctx.applicationContext, overrides = io.livekit.android.LiveKitOverrides(
            audioOptions = io.livekit.android.AudioOptions(audioHandler = io.livekit.android.audio.NoAudioHandler(), disableCommunicationModeWorkaround = true),
        ))
        Thread { runBlocking { try { ali.events.collect { o ->
            if (o is io.livekit.android.events.RoomEvent.DataReceived && o.topic == SesServisi.ACIL_KONUSU) gelen += String(o.data)
        } } catch (e: Exception) { } } }.apply { isDaemon = true }.start()
        runBlocking { ali.connect(SUNUCU, Jeton.uret("devkey", "secret", "u-ali", "Ali", System.currentTimeMillis() / 1000)) }
        ContextCompat.startForegroundService(ctx, Intent(ctx, SesServisi::class.java).setAction(SesServisi.BAGLAN)
            .putExtra("kod", Giris.Yonetici(Ayarlar(SUNUCU, "devkey", "secret")).ayar.kod()).putExtra("ad", "Emre"))
        bekle("baglanma", 40) { SesServisi.durum.value.bagli }

        ActivityScenario.launch(MainActivity::class.java).use { e ->
            Thread.sleep(6000)
            // Ayarlar: kart doldur
            e.onActivity { it.window.decorView.findViewWithTag<View>("menu-ayarlar").performClick() }
            Thread.sleep(1500)
            e.onActivity {
                val kok = it.window.decorView
                kok.findViewWithTag<EditText>(Motorum.KAN).setText("A Rh+")
                kok.findViewWithTag<EditText>(Motorum.YAKIN_AD).setText("Ayşe")
                val t = kok.findViewWithTag<EditText>(Motorum.YAKIN_TEL); t.setText("0532 000 00 00"); t.clearFocus()
                val v = kok.findViewWithTag<View>(Motorum.KAN)
                v.requestRectangleOnScreen(Rect(0, -150, v.width, 1900), true)
            }
            Thread.sleep(1500); cek("1-kart")
            e.onActivity {
                val v = it.window.decorView.findViewWithTag<View>(Motorum.BAKIM)
                v.requestRectangleOnScreen(Rect(0, -1100, v.width, 900), true)
            }
            Thread.sleep(1500); cek("2-motorum")
            // Bakim: 510 km yol -> zincir zamani
            Motorum.yol(ctx, 510_000f, 6 * 3_600_000L, 112f)
            bekle("zincir anonsu") { anonsVar("Zincir yağlama zamanı geldi") }
            assertTrue(Motorum.kalan(ctx, Motorum.Bakim.YAG) == 4490)
            // Ali'den acil: kartli uyari ekrani
            runBlocking { ali.localParticipant.publishData(
                """{"t":"yardim","ad":"Ali","a":41.0,"o":29.0,"kan":"0 Rh-","yn":"Fatma","yt":"0533 111 11 11"}""".toByteArray(),
                DataPublishReliability.RELIABLE, SesServisi.ACIL_KONUSU) }
            bekle("kartli acil") { SesServisi.acil.value.values.any { it.kart.contains("0 Rh-") && it.yakinTel == "05331111111" } }
            Thread.sleep(7000); cek("3-acil")
            geri()
            // Benim SOS'um karti tasiyor mu
            ctx.startService(Intent(ctx, SesServisi::class.java).setAction(SesServisi.ACIL_YARDIM))
            bekle("sos gitti") { gelen.any { it.contains("A Rh+") && it.contains("0532 000 00 00") } }
            Thread.sleep(2000); geri()
            ctx.startService(Intent(ctx, SesServisi::class.java).setAction(SesServisi.KAZA_IPTAL))
            Thread.sleep(5000)
            // Ayril: surus ozeti + park yeri
            e.onActivity { it.window.decorView.findViewWithTag<View>("baglan").performClick() }
            Thread.sleep(2500); cek("4-ozet")
            bekle("ayrilma") { !SesServisi.durum.value.acik }
            bekle("park kaydi") { Motorum.park(ctx) != null }
        }
        ali.disconnect()
        k.edit().putBoolean(Motorum.BAKIM, false).remove(Motorum.KAN).remove(Motorum.YAKIN_AD).remove(Motorum.YAKIN_TEL).commit()
        Odalar.gec(ctx, Jeton.ANA_ODA)
        android.util.Log.i("Daltoncycles", "MOTORUM_TAMAM")
    }
}
