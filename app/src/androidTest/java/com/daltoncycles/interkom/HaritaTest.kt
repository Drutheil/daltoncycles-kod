package com.daltoncycles.interkom

import android.Manifest
import android.content.Context
import android.content.Intent
import android.location.Criteria
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.SystemClock
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Rota yukleme (gercek OSRM), oda bilgisinden rota alma, sahte GPS ile konum paylasma, harita ekrani ve yolcu modu. */
@RunWith(AndroidJUnit4::class)
class HaritaTest {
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
    private val YANDEX = "https://yandex.com.tr/navi?rtext=41.008015%2C28.941152~41.025921%2C29.013796~41.042681%2C29.040028~41.045647%2C29.034278~41.105070%2C29.073805~41.162187%2C29.084804&rtt=auto"

    private fun bekle(ne: String, saniye: Int = 60, kosul: () -> Boolean) {
        val son = System.currentTimeMillis() + saniye * 1000L
        while (System.currentTimeMillis() < son) {
            if (kosul()) return
            Thread.sleep(300)
        }
        assertTrue("$ne olmadi: ${SesServisi.durum.value}", false)
    }

    private fun kabuk(k: String) = ins.uiAutomation.executeShellCommand(k).use {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()
    }

    @Volatile private var gpsCalisiyor = true

    @Suppress("DEPRECATION")
    private fun sahteGps(ctx: Context, lat: Double, lon: Double) {
        kabuk("appops set ${ctx.packageName} android:mock_location allow")
        val lm = ctx.getSystemService(LocationManager::class.java)
        try { lm.removeTestProvider(LocationManager.GPS_PROVIDER) } catch (e: Exception) { }
        lm.addTestProvider(LocationManager.GPS_PROVIDER, false, false, false, false, true, true, true, Criteria.POWER_LOW, Criteria.ACCURACY_FINE)
        lm.setTestProviderEnabled(LocationManager.GPS_PROVIDER, true)
        Thread {
            while (gpsCalisiyor) {
                val l = Location(LocationManager.GPS_PROVIDER).apply {
                    latitude = lat; longitude = lon; accuracy = 5f; altitude = 50.0
                    time = System.currentTimeMillis(); elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
                }
                try { lm.setTestProviderLocation(LocationManager.GPS_PROVIDER, l) } catch (e: Exception) { }
                Thread.sleep(1000)
            }
        }.start()
    }

    @Test fun rotaKonumVeHarita() {
        val ctx = ins.targetContext
        Adres.otomatikAyarla(ctx, false)
        YoneticiGiris.ayarla(ctx, true)
        ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).edit()
            .putString("sunucu", "ws://10.0.2.2:7880").putString("anahtar", "devkey").putString("gizli", "secret")
            .putString("ad", "Emre").putBoolean(SesServisi.YOLCU, false).remove("davet").remove(SesServisi.SON_ROTA).apply()
        SesServisi.rota.value = null
        sahteGps(ctx, 41.0203, 28.9902) // ilk durak ile ikinci arasi

        // 1) Rota hazirla (Yandex linki, gercek OSRM ile yola oturtma)
        val sonuc = Yol.hazirla(YANDEX, "y-test", "Emre")
        val r = sonuc.rota
        assertNotNull("rota hazirlanamadi: ${sonuc.hata}", r)
        android.util.Log.i("Daltoncycles", "TEST rota: yola oturdu=${sonuc.yolaOturdu} ${r!!.cizgi.size} nokta ${Rota.mesafeMetni(r.uzunluk)}")
        assertTrue(r.duraklar.size == 6)

        // 2) Baglan, rotayi oda bilgisine yaz, herkes (biz) oda bilgisinden almali
        val g = Giris.Yonetici(Ayarlar("ws://10.0.2.2:7880", "devkey", "secret"))
        ContextCompat.startForegroundService(
            ctx, Intent(ctx, SesServisi::class.java).setAction(SesServisi.BAGLAN).putExtra("kod", g.ayar.kod()).putExtra("ad", "Emre"),
        )
        bekle("baglanma") { SesServisi.durum.value.bagli }
        val hata = Yonetim.odaBilgisi("ws://10.0.2.2:7880", g.jeton("Emre", "y-rota"), Rota.jsonla(r))
        assertTrue("oda bilgisi yazilamadi: $hata", hata == null)
        bekle("rotanin odadan gelmesi", 20) { SesServisi.rota.value?.duraklar?.size == 6 }

        // 3) Konum paylasimi (sahte GPS)
        bekle("konum paylasimi", 30) { SesServisi.konumPaylasiliyor.value && SesServisi.konumGonderildi > 0 }
        // Odadaki baska biri gibi: sahte bir arkadas konumu
        SesServisi.konumlar.value = mapOf("u-ahmet" to Konum("Ahmet", Nokta(41.0262, 29.0141), 0f, System.currentTimeMillis()))

        // 4) Harita ekrani
        ActivityScenario.launch(HaritaActivity::class.java).use { ekran ->
            Thread.sleep(12000) // karolar insin
            var alt = ""
            ekran.onActivity { alt = it.window.decorView.findViewWithTag<TextView>("haritaAlt").text.toString() }
            assertTrue("sonraki durak yok: $alt", alt.startsWith("Sonraki"))
            kabuk("screencap -p /data/local/tmp/11-harita.png")
        }

        // 5) Yolcu: paylasim durur
        ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).edit().putBoolean(SesServisi.YOLCU, true).apply()
        bekle("yolcu olunca paylasimin durmasi", 10) { !SesServisi.konumPaylasiliyor.value }
        ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).edit().putBoolean(SesServisi.YOLCU, false).apply()

        gpsCalisiyor = false
        ctx.startService(Intent(ctx, SesServisi::class.java).setAction(SesServisi.AYRIL))
        bekle("ayrilma") { !SesServisi.durum.value.acik }
    }
}
