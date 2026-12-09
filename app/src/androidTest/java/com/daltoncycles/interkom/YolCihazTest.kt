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
import io.livekit.android.room.track.Track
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
import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections

/**
 * 2.12: yol uyarilari (radar, IBB, cekmeyen yer), fisilti, aile linki, saat bildirimi.
 * Aile linki icin bilgisayarda aile.py 8090'da calisiyor olmali (CI calistirir).
 */
@RunWith(AndroidJUnit4::class)
class YolCihazTest {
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
        val anonslar = synchronized(SesServisi.anonsKaydi) { SesServisi.anonsKaydi.toList() }
        assertTrue("$ne olmadi: durum=${SesServisi.durum.value} anonslar=$anonslar gps=$gps", false)
    }

    private fun anonsVar(parca: String) = synchronized(SesServisi.anonsKaydi) { SesServisi.anonsKaydi.any { it.contains(parca) } }

    private fun kabuk(k: String) = ins.uiAutomation.executeShellCommand(k).use {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes().toString(Charsets.UTF_8)
    }

    // ---- sahte GPS: kuzeye 72 km/s ----
    @Volatile private var gps: Nokta = Nokta(41.0, 29.0)
    @Volatile private var hareket = 0.0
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
                gps = Nokta(gps.lat + hareket, gps.lon)
                val n = gps
                val l = Location(LocationManager.GPS_PROVIDER).apply {
                    latitude = n.lat; longitude = n.lon; accuracy = 5f; altitude = 50.0
                    speed = if (hareket > 0) 20f else 0f
                    time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
                }
                try { lm.setTestProviderLocation(LocationManager.GPS_PROVIDER, l) } catch (e: Exception) { }
                Thread.sleep(1000)
            }
        }.start()
    }

    private val kapsam = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val aliGelen = Collections.synchronizedList(mutableListOf<String>())

    private fun katilimci(ctx: Context, kimlik: String, ad: String): Room {
        val r = LiveKit.create(ctx.applicationContext)
        if (kimlik == "u-ali") kapsam.launch {
            r.events.collect { o -> if (o is RoomEvent.DataReceived) aliGelen += String(o.data) }
        }
        val jeton = Jeton.uret("devkey", "secret", kimlik, ad, System.currentTimeMillis() / 1000)
        runBlocking { r.connect(SUNUCU, jeton) }
        return r
    }

    /** Emre'nin ses izi bu katilimci icin izinli mi? (null: henuz yayin gorulmedi) */
    private fun izinli(r: Room): Boolean? = r.remoteParticipants.values.firstOrNull { it.name == "Emre" }
        ?.trackPublications?.values?.firstOrNull { it.kind == Track.Kind.AUDIO }
        ?.let { (it as io.livekit.android.room.track.RemoteTrackPublication).subscriptionAllowed }

    private fun http(adres: String): Pair<Int, String> {
        val c = URL(adres).openConnection() as HttpURLConnection
        c.connectTimeout = 5000
        c.readTimeout = 5000
        val k = c.responseCode
        val s = (if (k < 400) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty()
        c.disconnect()
        return k to s
    }

    @Test fun yolOzellikleri() {
        val ctx = ins.targetContext
        Adres.otomatikAyarla(ctx, false)
        YoneticiGiris.ayarla(ctx, true)
        ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).edit()
            .putString("sunucu", SUNUCU).putString("anahtar", "devkey").putString("gizli", "secret")
            .putString("ad", "Emre").putBoolean(SesServisi.YOLCU, false).putBoolean(SesServisi.KAZA_ACIK, false)
            .remove("cekmeyen_yerler").apply()
        synchronized(SesServisi.anonsKaydi) { SesServisi.anonsKaydi.clear() }
        sahteGps(ctx)

        // Onumuzde (kuzeyde): 2,2 km'de IBB duyurusu, 1,3 km'de cekmeyen yer, 1,5 km'de radar
        YolIzleyici.indirmeKapali = true
        YolIzleyici.ibbDuyurulari = listOf(YolNoktasi("i1", Nokta(41.02, 29.0), "Deneme yolunda sağ şerit kapalı."))
        YolIzleyici.radarlar = listOf(YolNoktasi("r1", Nokta(41.0135, 29.0), "Deneme radarı"), YolNoktasi("r2", Nokta(40.99, 29.0), "Arkadaki"))
        YolIzleyici.cekmeyenEkle(ctx, Nokta(41.012, 29.0))

        val ali = katilimci(ctx, "u-ali", "Ali")
        val can = katilimci(ctx, "u-can", "Can")

        ContextCompat.startForegroundService(
            ctx, Intent(ctx, SesServisi::class.java).setAction(SesServisi.BAGLAN).putExtra("kod", yonetici.ayar.kod()).putExtra("ad", "Emre"),
        )
        bekle("baglanma") { SesServisi.durum.value.bagli && SesServisi.durum.value.kisiler.size == 3 }

        // ---- Fisilti: sadece Ali duyar ----
        bekle("Emre'nin sesi Can'a gorunur", 20) { izinli(can) == true && izinli(ali) == true }
        ctx.startService(Intent(ctx, SesServisi::class.java).setAction(SesServisi.FISILDA).putExtra("kimlik", "u-ali"))
        bekle("Can'a izin kalkar", 15) { izinli(can) == false }
        assertTrue("Ali duymaya devam etmeli", izinli(ali) == true)
        bekle("Ali'ye fisilti haberi", 10) { aliGelen.any { it.contains("\"fis\"") && it.contains("\"a\":1") } }
        assertTrue(anonsVar("Sadece Ali duyuyor"))
        ActivityScenario.launch(MainActivity::class.java).use { e ->
            Thread.sleep(1500)
            e.onActivity {
                val s = it.window.decorView.findViewWithTag<android.widget.TextView>("fisiltiSerit")
                assertTrue("fisilti seridi gorunmeli", s.visibility == View.VISIBLE && s.text.contains("Ali"))
            }
            kabuk("screencap -p /data/local/tmp/19-fisilti.png")
            // Seride dokununca biter
            e.onActivity { it.window.decorView.findViewWithTag<View>("fisiltiSerit").performClick() }
            bekle("Can tekrar duyar", 15) { izinli(can) == true }
            bekle("fisilti bitti", 5) { SesServisi.fisilti.value == null }
        }
        // Ali Emre'ye fisildarsa Emre'nin ekraninda gorunur
        runBlocking { ali.localParticipant.publishData(Fisilti.mesaj(true).toByteArray(), topic = SesServisi.HIZLI_KONUSU) }
        bekle("Ali fisildiyor", 10) { SesServisi.fisildayan.value == "Ali" && anonsVar("Ali sana fısıldıyor") }
        runBlocking { ali.localParticipant.publishData(Fisilti.mesaj(false).toByteArray(), topic = SesServisi.HIZLI_KONUSU) }
        bekle("Ali fisiltisi bitti", 10) { SesServisi.fisildayan.value == null }

        // ---- Hizli mesaj saate de bildirim olarak gider ----
        runBlocking { ali.localParticipant.publishData(HizliMesaj.json(0).toByteArray(), topic = SesServisi.HIZLI_KONUSU) }
        bekle("saat bildirimi", 10) {
            val y = ctx.getSystemService(android.app.NotificationManager::class.java)
            y.activeNotifications.any { it.id == SesServisi.SAAT_BILDIRIM_NO && it.notification.extras.getCharSequence("android.text")?.toString() == HizliMesaj.liste[0] }
        }

        // ---- Yol uyarilari: kuzeye surmeye basla ----
        hareket = 0.00018 // ~20 m/s
        bekle("IBB duyurusu", 60) { anonsVar("Deneme yolunda sağ şerit kapalı") }
        bekle("cekmeyen yer uyarisi", 60) { anonsVar("çekim zayıf") }
        bekle("radar uyarisi", 90) { anonsVar("radar kamerası") }
        val radarlar = synchronized(SesServisi.anonsKaydi) { SesServisi.anonsKaydi.count { it.contains("radar kamerası") } }
        assertTrue("arkadaki radar uyarilmamali, tek uyari olmali: $radarlar", radarlar == 1)

        // ---- Cekmeyen yer: kopunca kaydedilir, gruba bildirilir ----
        val once = YolIzleyici.cekmeyen(ctx).boyut
        SesServisi.cekmeyenTestHiz = 50f
        // Baglanti koptu ve geri geldi gibi davran (gercek kopma diger testleri bozabiliyor)
        gps = Nokta(41.05, 29.0)
        Thread.sleep(2500)
        SesServisi.testCekmedi!!.invoke()
        assertTrue("cekmeyen yer kaydedilmeli", YolIzleyici.cekmeyen(ctx).boyut > once)
        bekle("gruba cekmeyen yer bildirimi", 20) { aliGelen.any { it.contains("\"cz\"") } }
        SesServisi.cekmeyenTestHiz = null
        hareket = 0.0

        // ---- Aile linki ----
        AileLink.tabanAdres = "http://10.0.2.2:8090"
        val hata = AileLink.ac(ctx)
        assertTrue("aile linki acilamadi: $hata", hata == null)
        val link = AileLink.durum.value!!.link
        assertTrue(link, link.startsWith("http://10.0.2.2:8090/"))
        val kod = link.substringAfterLast('/')
        bekle("aile sayfasinda konum", 20) {
            val (k, s) = http("http://10.0.2.2:8090/v/$kod")
            k == 200 && s.contains("\"a\": 41.") && s.contains("Emre")
        }
        assertTrue(http(link).second.contains("maplibre"))
        ActivityScenario.launch(MainActivity::class.java).use { e ->
            Thread.sleep(1500)
            e.onActivity {
                val d = it.window.decorView.findViewWithTag<android.widget.TextView>("aileDugme")
                assertTrue("aile dugmesi acik gorunmeli: ${d.text}", d.visibility == View.VISIBLE && d.text.contains("Aile izliyor"))
            }
            kabuk("screencap -p /data/local/tmp/21-aile.png")
            // Ayarlar: yeni bolumler
            e.onActivity { it.window.decorView.findViewWithTag<View>("ayarlar").performClick() }
            Thread.sleep(800)
            e.onActivity {
                val v0 = it.window.decorView.findViewWithTag<View>("sesEsitle")
                assertTrue(v0 != null && it.window.decorView.findViewWithTag<View>("radarAcik") != null)
                var v: View = v0
                var ust = 0
                while (v.parent is View && v.parent !is android.widget.ScrollView) { ust += v.top; v = v.parent as View }
                ust += v.top
                (v.parent as? android.widget.ScrollView)?.scrollTo(0, ust - 200)
            }
            Thread.sleep(800)
            kabuk("screencap -p /data/local/tmp/20-ayarlar-yol.png")
        }
        AileLink.kapat(ctx)
        assertTrue(AileLink.durum.value == null)
        assertTrue(http("http://10.0.2.2:8090/v/$kod").first == 404)

        // ---- Asistan: yonetici cagirir, odaya girer, gonderince cikar ----
        Asistan.tabanAdres = "http://10.0.2.2:8091"
        ActivityScenario.launch(MainActivity::class.java).use { e ->
            Thread.sleep(1000)
            e.onActivity { it.window.decorView.findViewWithTag<View>("ayarlar").performClick() }
            Thread.sleep(700)
            e.onActivity {
                val d = it.window.decorView.findViewWithTag<android.widget.TextView>("asistan")
                assertTrue("asistan dugmesi: ${d?.text}", d != null && d.text.contains("çağır"))
                var v: View = d
                var ust = 0
                while (v.parent is View && v.parent !is android.widget.ScrollView) { ust += v.top; v = v.parent as View }
                (v.parent as? android.widget.ScrollView)?.scrollTo(0, ust + v.top - 300)
                it.window.decorView.findViewWithTag<View>("groqAnahtar").performClick()
            }
            val cihaz2 = androidx.test.uiautomator.UiDevice.getInstance(ins)
            val alan = cihaz2.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.clazz("android.widget.EditText")), 5000)
            assertTrue("anahtar alani cikmadi", alan != null)
            alan.text = "test-anahtar"
            cihaz2.findObject(androidx.test.uiautomator.By.res("android:id/button1")).click()
            Thread.sleep(3000)
            e.onActivity { it.window.decorView.findViewWithTag<View>("asistan").performClick() }
            bekle("asistan odaya girdi", 30) { SesServisi.durum.value.kisiler.any { it.kimlik == "asistan" } }
            Thread.sleep(1500)
            e.onActivity { assertTrue(it.window.decorView.findViewWithTag<android.widget.TextView>("asistan").text.contains("gönder")) }
            kabuk("screencap -p /data/local/tmp/26-asistan.png")
            e.onActivity { it.window.decorView.findViewWithTag<View>("asistan").performClick() }
            bekle("asistan cikti", 30) { SesServisi.durum.value.kisiler.none { it.kimlik == "asistan" } }
        }
        Asistan.tabanAdres = null

        // ---- Rota: bitir, gecmis, favori, tekrar gonder ----
        val ornek = RotaBilgisi(
            "Kilyos turu", listOf(Nokta(41.06, 29.0), Nokta(41.24, 29.03)), listOf("Maslak", "Kilyos"),
            listOf(Nokta(41.06, 29.0), Nokta(41.15, 29.01), Nokta(41.24, 29.03)), "", "Emre", System.currentTimeMillis(),
        )
        assertTrue(OdaYazici.yaz(ctx) { it.copy(rota = ornek) } == null)
        bekle("rota geldi", 15) { SesServisi.rota.value?.ad == "Kilyos turu" }
        bekle("rota gecmise yazildi", 5) { RotaDefteri.oku(ctx).gecmis().any { it.rota.ad == "Kilyos turu" } }
        val k = ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE)
        assertTrue(k.getString(SesServisi.SON_ROTA, null) != null)
        val cihaz = androidx.test.uiautomator.UiDevice.getInstance(ins)
        ActivityScenario.launch(MainActivity::class.java).use { e ->
            Thread.sleep(1500)
            kabuk("screencap -p /data/local/tmp/24-rota-bitir.png")
            e.onActivity {
                val b = it.window.decorView.findViewWithTag<View>("rotaBitir")
                assertTrue("bitir dugmesi gorunmeli", b.visibility == View.VISIBLE && b.isShown)
                b.performClick()
            }
            val tamam = cihaz.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.res("android:id/button1")), 5000)
            assertTrue("bitir onayi cikmadi", tamam != null)
            tamam.click()
            bekle("rota bitti", 15) { SesServisi.rota.value == null }
            assertTrue("son rota silinmeli", k.getString(SesServisi.SON_ROTA, null) == null)
            Thread.sleep(800)
            e.onActivity { assertTrue(!it.window.decorView.findViewWithTag<View>("rotaBitir").isShown) }
            // Rotalarim
            RotaDefteri.degistir(ctx) { d -> d.ekle(ornek.copy(ad = "Şile sahil", duraklar = listOf(Nokta(41.17, 29.6)), cizgi = listOf(Nokta(41.0, 29.1), Nokta(41.17, 29.6))), 1) }
            RotaDefteri.degistir(ctx) { d -> d.favori(RotaDefteri.anahtar(ornek), true) }
            e.onActivity { it.window.decorView.findViewWithTag<View>("ayarlar").performClick() }
            Thread.sleep(700)
            e.onActivity { it.window.decorView.findViewWithTag<View>("rotalarim").performClick() }
            assertTrue("rota listesi acilmadi", cihaz.wait(androidx.test.uiautomator.Until.hasObject(androidx.test.uiautomator.By.text("Şile sahil")), 5000))
            assertTrue(cihaz.hasObject(androidx.test.uiautomator.By.text("Kilyos turu")))
            kabuk("screencap -p /data/local/tmp/25-rotalarim.png")
            cihaz.findObject(androidx.test.uiautomator.By.text("Kilyos turu")).click()
            val gonder = cihaz.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.res("android:id/button1")), 5000)
            assertTrue("gonder onayi cikmadi", gonder != null)
            gonder.click()
            bekle("favori rota tekrar gonderildi", 15) { SesServisi.rota.value?.ad == "Kilyos turu" }
            assertTrue(SesServisi.rota.value!!.liderAd == "Emre")
        }
        assertTrue(RotaIsleri.bitir(ctx) == null)
        bekle("rota tekrar bitti", 15) { SesServisi.rota.value == null }

        ctx.startService(Intent(ctx, SesServisi::class.java).setAction(SesServisi.AYRIL))
        bekle("ayrilma") { !SesServisi.durum.value.acik }
        Thread.sleep(4500)
        gpsAcik = false
        YolIzleyici.indirmeKapali = false
        YolIzleyici.radarlar = emptyList()
        YolIzleyici.ibbDuyurulari = emptyList()
        runBlocking { ali.disconnect(); can.disconnect() }
        ali.release()
        can.release()
        kapsam.cancel()
    }
}
