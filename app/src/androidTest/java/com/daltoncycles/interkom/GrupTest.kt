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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections

/**
 * Ikinci bir katilimci (Ali) ile: hizli mesajlar, geride kalma uyarisi, kalici yasak.
 */
@RunWith(AndroidJUnit4::class)
class GrupTest {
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
    private val yonetici = Giris.Yonetici(Ayarlar(SUNUCU, "devkey", "secret"))

    private fun bekle(ne: String, saniye: Int = 30, kosul: () -> Boolean) {
        val son = System.currentTimeMillis() + saniye * 1000L
        while (System.currentTimeMillis() < son) {
            if (kosul()) return
            Thread.sleep(250)
        }
        assertTrue("$ne olmadi: durum=${SesServisi.durum.value} oda=${SesServisi.odaBilgisi.value}", false)
    }

    private fun kabuk(k: String) = ins.uiAutomation.executeShellCommand(k).use {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes().toString(Charsets.UTF_8)
    }

    private fun gunluk() = kabuk("logcat -d -s Daltoncycles")

    // ---- sahte GPS ----
    @Volatile private var gps: Nokta = Nokta(41.04, 29.0)
    @Volatile private var gpsAcik = true

    @Suppress("DEPRECATION")
    private fun sahteGps(ctx: Context) {
        kabuk("appops set ${ctx.packageName} android:mock_location allow")
        val lm = ctx.getSystemService(LocationManager::class.java)
        try { lm.removeTestProvider(LocationManager.GPS_PROVIDER) } catch (e: Exception) { }
        lm.addTestProvider(LocationManager.GPS_PROVIDER, false, false, false, false, true, true, true, Criteria.POWER_LOW, Criteria.ACCURACY_FINE)
        lm.setTestProviderEnabled(LocationManager.GPS_PROVIDER, true)
        Thread {
            while (gpsAcik) {
                val n = gps
                val l = Location(LocationManager.GPS_PROVIDER).apply {
                    latitude = n.lat; longitude = n.lon; accuracy = 5f; altitude = 50.0
                    time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
                }
                try { lm.setTestProviderLocation(LocationManager.GPS_PROVIDER, l) } catch (e: Exception) { }
                Thread.sleep(1000)
            }
        }.start()
    }

    // ---- ikinci katilimci ----
    private val gelen = Collections.synchronizedList(mutableListOf<Pair<String, String>>())
    @Volatile private var aliKoptu: String? = null
    private val kapsam = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private fun aliBaglan(ali: Room, kimlik: String = "u-ali", ad: String = "Ali") {
        aliKoptu = null
        val jeton = Jeton.uret("devkey", "secret", kimlik, ad, System.currentTimeMillis() / 1000)
        runBlocking { ali.connect(SUNUCU, jeton) }
    }

    private fun aliGonder(ali: Room, veri: String, konu: String, guvenilir: Boolean = true) = runBlocking {
        ali.localParticipant.publishData(veri.toByteArray(), if (guvenilir) DataPublishReliability.RELIABLE else DataPublishReliability.LOSSY, konu)
    }

    private fun servisBaslat(ctx: Context, kod: String, ad: String) {
        ContextCompat.startForegroundService(
            ctx, Intent(ctx, SesServisi::class.java).setAction(SesServisi.BAGLAN).putExtra("kod", kod).putExtra("ad", ad),
        )
    }

    private fun ayril(ctx: Context) {
        ctx.startService(Intent(ctx, SesServisi::class.java).setAction(SesServisi.AYRIL))
        bekle("ayrilma") { !SesServisi.durum.value.acik }
        Thread.sleep(4500)
    }

    @Test fun grupOzellikleri() {
        val ctx = ins.targetContext
        Adres.otomatikAyarla(ctx, false)
        YoneticiGiris.ayarla(ctx, true)
        ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).edit()
            .putString("sunucu", SUNUCU).putString("anahtar", "devkey").putString("gizli", "secret")
            .putString("ad", "Emre").putBoolean(SesServisi.YOLCU, false)
            .remove(SesServisi.SON_ROTA).remove(SesServisi.SON_YASAK).remove(SesServisi.YASAKLI).apply()
        SesServisi.gerideSureMs = 3000
        kabuk("logcat -c")
        sahteGps(ctx)

        // Ali odaya girer ve gelenleri dinler
        val ali = LiveKit.create(ctx.applicationContext)
        kapsam.launch {
            ali.events.collect { o ->
                if (o is RoomEvent.DataReceived) gelen += (o.topic.orEmpty() to String(o.data))
                if (o is RoomEvent.Disconnected) aliKoptu = o.reason.toString()
            }
        }
        aliBaglan(ali)

        // Emre (yonetici) baglanir
        servisBaslat(ctx, yonetici.ayar.kod(), "Emre")
        bekle("baglanma") { SesServisi.durum.value.bagli && SesServisi.durum.value.kisiler.size == 2 }

        // 1) Hizli mesaj: Emre gonderir, Ali alir; Ali gonderir, Emre'nin kaskinda okunur
        ctx.startService(Intent(ctx, SesServisi::class.java).setAction(SesServisi.HIZLI).putExtra("i", 0))
        bekle("Ali'ye hizli mesaj", 10) { gelen.any { it.first == "hizli" && it.second.contains("\"i\":0") } }
        aliGonder(ali, HizliMesaj.json(2), "hizli")
        bekle("Emre'de okunma", 10) { gunluk().contains("anons: Ali: Yolda tehlike var") }
        // Interkom ileri (sec) + geri (gonder)
        ctx.startService(Intent(ctx, SesServisi::class.java).setAction(SesServisi.HIZLI_SEC))
        ctx.startService(Intent(ctx, SesServisi::class.java).setAction(SesServisi.HIZLI_SEC))
        ctx.startService(Intent(ctx, SesServisi::class.java).setAction(SesServisi.HIZLI_GONDER))
        bekle("interkomdan secilen mesaj", 10) { gelen.any { it.first == "hizli" && it.second.contains("\"i\":1") } }

        // Hizli mesaj ekrani
        ActivityScenario.launch(MainActivity::class.java).use { e ->
            Thread.sleep(1500)
            e.onActivity { it.window.decorView.findViewWithTag<View>("hizliAc").performClick() }
            Thread.sleep(800)
            kabuk("screencap -p /data/local/tmp/17-hizli-mesaj.png")
        }

        // 2) Geride kalma: lider Ali (rota), Emre 4 km uzakta
        val rota = RotaBilgisi("Deneme", listOf(Nokta(41.0, 29.0), Nokta(41.1, 29.0)), listOf("", ""),
            listOf(Nokta(41.0, 29.0), Nokta(41.1, 29.0)), "u-ali", "Ali", System.currentTimeMillis())
        val h1 = OdaYazici.yaz(ctx) { it.copy(rota = rota) }
        assertTrue("rota yazilamadi: $h1", h1 == null)
        bekle("rota", 10) { SesServisi.rota.value?.liderAd == "Ali" }
        val konumGonder = Thread {
            try {
                while (true) {
                    aliGonder(ali, String(Rota.konumMesaji(41.0, 29.0, 0f, 0f)), SesServisi.KONUM_KONUSU, guvenilir = false)
                    Thread.sleep(1000)
                }
            } catch (e: InterruptedException) { } catch (e: Exception) { }
        }.apply { start() }
        bekle("geride uyarisi (Ali'ye)", 40) { gelen.any { it.first == "hizli" && it.second.contains("geride") } }
        assertTrue(gunluk().contains("anons: Liderden"))
        gps = Nokta(41.001, 29.0)
        bekle("yetisti", 30) { gelen.any { it.first == "hizli" && it.second.contains("yetisti") } }
        konumGonder.interrupt()

        // Lider Emre iken (rota yok -> yonetici) Ali'nin geride mesaji Emre'ye okunur
        assertTrue(OdaYazici.yaz(ctx) { it.copy(rota = null) } == null)
        bekle("rota kalkti", 10) { SesServisi.rota.value == null }
        aliGonder(ali, org.json.JSONObject().put("t", "geride").put("m", 1600.0).toString(), "hizli")
        bekle("lidere geride anonsu", 10) { gunluk().contains("anons: Ali 1,6 km geride kaldı") }

        // 3) Kalici yasak
        ctx.startService(
            Intent(ctx, SesServisi::class.java).setAction(SesServisi.YONET)
                .putExtra("islem", SesServisi.YASAKLA).putExtra("kimlik", "u-ali"),
        )
        bekle("Ali cikarildi", 15) { aliKoptu != null }
        assertTrue(SesServisi.odaBilgisi.value.yasak.containsKey("u-ali"))
        // Yasaklilar listesi (ayarlar)
        ActivityScenario.launch(MainActivity::class.java).use { e ->
            Thread.sleep(1500)
            e.onActivity { it.window.decorView.findViewWithTag<View>("ayarlar").performClick() }
            Thread.sleep(800)
            e.onActivity {
                val y = it.window.decorView.findViewWithTag<View>("yasakListe")
                var v: View = y
                var ust = 0
                while (v.parent is View && v.parent !is android.widget.ScrollView) { ust += v.top; v = v.parent as View }
                ust += v.top
                (v.parent as? android.widget.ScrollView)?.scrollTo(0, ust - 300)
                assertTrue(it.window.decorView.findViewWithTag<View>("yasakKaldir-Ali") != null)
            }
            Thread.sleep(800)
            kabuk("screencap -p /data/local/tmp/18-yasaklilar.png")
        }
        // Ali davetiyle tekrar girmeye calisir: yonetici telefonu cikarir
        Thread.sleep(2000)
        aliBaglan(ali)
        bekle("yasakli tekrar cikarildi", 20) { aliKoptu != null }
        // Yasagi kaldir: artik kalabilir
        assertTrue(OdaYazici.yaz(ctx) { it.copy(yasak = it.yasak - "u-ali") } == null)
        aliBaglan(ali)
        Thread.sleep(12000)
        assertTrue("yasak kalkinca Ali kalabilmeli: $aliKoptu", aliKoptu == null)

        // 4) Yasakli kendi uygulamasinda: Veli'nin telefonu odaya girince kendini cikarir
        assertTrue(OdaYazici.yaz(ctx) { it.copy(yasak = it.yasak + ("u-veli" to "Veli")) } == null)
        ayril(ctx)
        val veli = Giris.Uye(SUNUCU, Jeton.uret("devkey", "secret", "u-veli", "Veli", System.currentTimeMillis() / 1000, 3600))
        servisBaslat(ctx, veli.kod(), "Veli")
        bekle("Veli yasakli cikar", 30) { !SesServisi.durum.value.acik && SesServisi.durum.value.bilgi.contains("yasakladı") }
        assertTrue(ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).getString(SesServisi.YASAKLI, null) == "u-veli")
        // Yasak kaldirilinca (yonetici bilgiyi yazar) Veli girebilir ve kaydi silinir
        val bilgi = OdaBilgisi.coz(ali.metadata).copy(yasak = emptyMap(), yasakVar = true)
        assertTrue(Yonetim.odaBilgisi(SUNUCU, yonetici.jeton("Test", "y-test"), bilgi.yaz()) == null)
        Thread.sleep(4500)
        servisBaslat(ctx, veli.kod(), "Veli")
        bekle("Veli girer", 30) { SesServisi.durum.value.bagli }
        bekle("yasak kaydi silinir", 10) {
            ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).getString(SesServisi.YASAKLI, null) == null
        }
        ayril(ctx)

        gpsAcik = false
        runBlocking { ali.disconnect() }
        ali.release()
        kapsam.cancel()
        SesServisi.gerideSureMs = 30_000
    }
}
