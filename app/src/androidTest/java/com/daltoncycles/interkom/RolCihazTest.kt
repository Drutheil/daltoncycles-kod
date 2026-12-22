package com.daltoncycles.interkom

import android.Manifest
import android.content.Context
import android.content.Intent
import android.location.Criteria
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import io.livekit.android.LiveKit
import io.livekit.android.events.RoomEvent
import io.livekit.android.events.collect
import io.livekit.android.room.Room
import io.livekit.android.room.track.DataPublishReliability
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections

/** Surucu <-> Yolcu gecisi: odadan dusmeden, sesi kesmeden, konum yayinini ve isareti dogru yonetiyor mu? */
@RunWith(AndroidJUnit4::class)
class RolCihazTest {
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
    private val SUNUCU = "ws://10.0.2.2:7880"
    private val kapsam = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val konum = Collections.synchronizedList(mutableListOf<Pair<Long, JSONObject>>())
    private val kopmalar = Collections.synchronizedList(mutableListOf<String>())
    @Volatile private var gpsAcik = true

    private fun bekle(ne: String, saniye: Int = 20, kosul: () -> Boolean) {
        val son = System.currentTimeMillis() + saniye * 1000L
        while (System.currentTimeMillis() < son) { if (kosul()) return; Thread.sleep(200) }
        assertTrue("$ne olmadi: ${SesServisi.durum.value} kopmalar=$kopmalar son=${konum.takeLast(4)}", false)
    }

    private fun kabuk(k: String) = ins.uiAutomation.executeShellCommand(k).use {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes().toString(Charsets.UTF_8)
    }

    @Suppress("DEPRECATION")
    private fun sahteGps(ctx: Context) {
        kabuk("appops set ${ctx.packageName} android:mock_location allow")
        val lm = ctx.getSystemService(LocationManager::class.java)
        try { lm.removeTestProvider(LocationManager.GPS_PROVIDER) } catch (e: Exception) { }
        lm.addTestProvider(LocationManager.GPS_PROVIDER, false, false, false, false, true, true, true, Criteria.POWER_LOW, Criteria.ACCURACY_FINE)
        lm.setTestProviderEnabled(LocationManager.GPS_PROVIDER, true)
        Thread {
            while (gpsAcik) {
                val l = Location(LocationManager.GPS_PROVIDER).apply {
                    latitude = 41.04; longitude = 29.0; accuracy = 5f
                    time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
                }
                try { lm.setTestProviderLocation(LocationManager.GPS_PROVIDER, l) } catch (e: Exception) { }
                Thread.sleep(1000)
            }
        }.start()
    }

    private fun gonder(r: Room, veri: ByteArray) = runBlocking {
        r.localParticipant.publishData(veri, DataPublishReliability.RELIABLE, SesServisi.KONUM_KONUSU)
    }

    private fun benHaritada(ctx: Context) = HaritaCizim(ctx).kisiOzellikleri().any { it.first == "Sen" }

    private fun tur(t: String) = synchronized(konum) { konum.filter { it.second.optString("t") == t } }

    @Test fun rolGecisi() {
        val ctx = ins.targetContext
        Adres.otomatikAyarla(ctx, false)
        YoneticiGiris.ayarla(ctx, true)
        ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).edit()
            .putString("sunucu", SUNUCU).putString("anahtar", "devkey").putString("gizli", "secret")
            .putString("ad", "Emre").putBoolean(SesServisi.YOLCU, false).putBoolean("ilk_izinler", true)
            .remove(SesServisi.SON_ROTA).remove(SesServisi.SON_YASAK).remove(SesServisi.YASAKLI).apply()
        Odalar.gec(ctx, Jeton.ANA_ODA)
        sahteGps(ctx)

        val ali = LiveKit.create(ctx.applicationContext)
        kapsam.launch {
            ali.events.collect { o ->
                when (o) {
                    is RoomEvent.DataReceived -> if (o.topic == SesServisi.KONUM_KONUSU) konum += System.currentTimeMillis() to JSONObject(String(o.data))
                    is RoomEvent.ParticipantDisconnected -> kopmalar += "ayrildi"
                    is RoomEvent.TrackUnpublished -> kopmalar += "ses yayini kalkti"
                    is RoomEvent.TrackUnsubscribed -> kopmalar += "ses aboneligi koptu"
                    is RoomEvent.TrackMuted -> kopmalar += "ses kapandi"
                    else -> {}
                }
            }
        }
        val simdi = System.currentTimeMillis() / 1000
        runBlocking { ali.connect(SUNUCU, Jeton.uret("devkey", "secret", "u-ali", "Ali", simdi)) }
        ContextCompat.startForegroundService(ctx, Intent(ctx, SesServisi::class.java).setAction(SesServisi.BAGLAN)
            .putExtra("kod", Giris.Yonetici(Ayarlar(SUNUCU, "devkey", "secret")).ayar.kod()).putExtra("ad", "Emre"))
        bekle("baglanma", 40) { SesServisi.durum.value.bagli && SesServisi.durum.value.kisiler.size == 2 }

        fun emre() = ali.remoteParticipants.values.first { it.name == "Emre" }
        bekle("Ali, Emre'yi goruyor", 20) { ali.remoteParticipants.values.any { it.name == "Emre" } }
        bekle("Emre'nin sesi", 20) { emre().audioTrackPublications.any { it.second != null && !it.first.muted } }
        val sid = emre().sid
        val sesSid = emre().audioTrackPublications.first().first.sid
        fun kesintisiz(asama: String) {
            assertTrue("$asama: kopma var $kopmalar", kopmalar.isEmpty())
            assertTrue("$asama: baglanti", SesServisi.durum.value.bagli)
            assertEquals("$asama: ayni uyelik", sid, emre().sid)
            assertEquals("$asama: ayni ses yayini", sesSid, emre().audioTrackPublications.first().first.sid)
            assertEquals("$asama: katilimci sayisi", 2, SesServisi.durum.value.kisiler.size)
        }

        // 1) Surucu: konumu odaya gidiyor
        bekle("surucu konumu", 30) { tur("k").isNotEmpty() }

        // 2) Gercek dugmeyle Surucu -> Yolcu
        ActivityScenario.launch(MainActivity::class.java).use { e ->
            Thread.sleep(4500)
            kabuk("screencap -p /data/local/tmp/rol-1-surucu.png")
            e.onActivity { it.window.decorView.findViewWithTag<View>("rolCip").performClick() }
            bekle("gizle mesaji", 8) { tur("g").isNotEmpty() }
            assertTrue(Rol.yolcuMu(ctx))
            val g = tur("g").last()
            assertTrue(g.second.getBoolean("yolcu"))
            Thread.sleep(12_000)
            val sonra = tur("k").filter { it.first > g.first + 1500 }
            assertTrue("yolcuyken konum gitti: ${sonra.size}", sonra.isEmpty())
            kesintisiz("yolcu")
            assertFalse("yolcu kendi haritasinda isaretli", benHaritada(ctx))
            e.onActivity { assertTrue(it.window.decorView.findViewWithTag<TextView>("rolCip").text.contains("Yolcu")) }
            kabuk("screencap -p /data/local/tmp/rol-2-yolcu.png")

            // 3) Yolcu -> Surucu
            val once = System.currentTimeMillis()
            e.onActivity { it.window.decorView.findViewWithTag<View>("rolCip").performClick() }
            bekle("yeniden konum", 10) { tur("k").any { it.first > once && it.second.getLong("s") > g.second.getLong("s") } }
            kesintisiz("yeniden surucu")
            assertTrue("surucu kendi haritasinda yok", benHaritada(ctx))

            // 4) Hizli art arda 11 degisim: son durum yolcu
            repeat(11) { e.onActivity { a -> a.window.decorView.findViewWithTag<View>("rolCip").performClick() }; Thread.sleep(150) }
            val hizli = System.currentTimeMillis()
            Thread.sleep(8000)
            assertTrue(Rol.yolcuMu(ctx))
            assertTrue("hizli gecisten sonra konum gitti", tur("k").none { it.first > hizli + 2000 })
            kesintisiz("hizli gecis")
        }

        // 5) Baskasinin rolu: isaret kalkar, gec gelen eski konum hayalet birakmaz
        gonder(ali, Rota.konumMesaji(41.05, 29.0, 0f, 0f, 100))
        bekle("Ali haritada", 5) { "u-ali" in SesServisi.konumlar.value }
        gonder(ali, Rota.gizleMesaji(true, 101))
        bekle("Ali kalkti", 5) { "u-ali" !in SesServisi.konumlar.value && SesServisi.roller.value["u-ali"] == true }
        gonder(ali, Rota.konumMesaji(41.05, 29.0, 0f, 0f, 100))
        Thread.sleep(2000)
        assertFalse("hayalet isaret", "u-ali" in SesServisi.konumlar.value)
        gonder(ali, Rota.konumMesaji(41.05, 29.0, 0f, 0f, 102))
        bekle("Ali geri geldi", 5) { "u-ali" in SesServisi.konumlar.value && SesServisi.roller.value["u-ali"] == false }

        // 6) Baska odadaki surucu gorunmez
        val veli = LiveKit.create(ctx.applicationContext)
        Jeton.ODA = "rota-baska-1"
        val veliJeton = Jeton.uret("devkey", "secret", "u-veli", "Veli", simdi)
        Jeton.ODA = Jeton.ANA_ODA
        runBlocking { veli.connect(SUNUCU, veliJeton) }
        repeat(3) { gonder(veli, Rota.konumMesaji(41.06, 29.0, 0f, 0f, 1)); Thread.sleep(700) }
        assertFalse("baska odadaki surucu gorundu", "u-veli" in SesServisi.konumlar.value)
        veli.disconnect()

        // 7) Ali cikinca isareti kalir mi?
        kesintisiz("son")
        ali.disconnect()
        bekle("cikanin isareti kalkar", 20) { "u-ali" !in SesServisi.konumlar.value }

        gpsAcik = false
        Rol.ayarla(ctx, false)
        ctx.startService(Intent(ctx, SesServisi::class.java).setAction(SesServisi.AYRIL))
        bekle("ayrilma") { !SesServisi.durum.value.acik }
        Thread.sleep(4500)
        kapsam.cancel()
        android.util.Log.i("Daltoncycles", "ROL_TESTI_TAMAM")
    }
}
