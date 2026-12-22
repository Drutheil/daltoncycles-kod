package com.daltoncycles.interkom

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import io.livekit.android.LiveKit
import io.livekit.android.room.Room
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Sohbet odalari: kurma, sifre, rota, kapatma. Bir de yetkili uyenin rota odasindaki yetkisi. (gercek sunucular) */
@RunWith(AndroidJUnit4::class)
class OdaCihazTest {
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

    private fun kisi() = SesServisi.durum.value.kisiler.size
    private fun bagli(oda: (String) -> Boolean) = SesServisi.durum.value.bagli && oda(Jeton.ODA) &&
        Jeton.alan(SesServisi.odaJetonu.orEmpty(), "room") == Jeton.ODA
    private fun ekran(ad: String) = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("screencap -p /data/local/tmp/oda-$ad.png").use {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()
    }
    private val taban = "http://10.0.2.2:8090"
    private fun sor(yol: String, jeton: String, vararg p: Pair<String, String>) =
        SohbetOdalari.istek(taban, yol, JSONObject().put("jeton", jeton).apply { p.forEach { put(it.first, it.second) } })

    @Test fun sohbetOdalari() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val ek = (System.currentTimeMillis() % 100_000).toString()
        val simdi = System.currentTimeMillis() / 1000
        val k = ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE)
        Adres.otomatikAyarla(ctx, false)
        YoneticiGiris.ayarla(ctx, false)
        Odalar.gec(ctx, Jeton.ANA_ODA)
        val ali = Jeton.uret("devkey", "secret", "u-ali$ek", "Ali", simdi)
        val can = Jeton.uret("devkey", "secret", "u-can$ek", "Can", simdi)
        k.edit().putString("davet", "DC2|$SUNUCU|$ali").putString("ad", "Ali").putBoolean(SesServisi.YOLCU, false)
            .putBoolean("ilk_izinler", true).putBoolean("konum_soruldu", true)
            .remove(SesServisi.SON_ROTA).remove(SesServisi.SON_YASAK).remove(SesServisi.YASAKLI).commit()

        ActivityScenario.launch(MainActivity::class.java).use { e ->
            fun bas(etiket: String) = e.onActivity { it.window.decorView.findViewWithTag<View>(etiket).performClick() }
            fun varMi(etiket: String): Boolean { var v = false; e.onActivity { v = it.window.decorView.findViewWithTag<View>(etiket) != null }; return v }
            fun pencere(vararg yaz: Pair<String, String>) = e.onActivity { a ->
                val p = a.odaPencere!!
                yaz.forEach { p.window!!.decorView.findViewWithTag<EditText>(it.first).setText(it.second) }
                p.window!!.decorView.findViewWithTag<View>("odaTamam").performClick()
            }
            fun hata(): String { var h = ""; e.onActivity { h = it.odaPencere!!.window!!.decorView.findViewWithTag<TextView>("odaHata").text.toString() }; return h }
            Thread.sleep(4500)
            ContextCompat.startForegroundService(ctx, Intent(ctx, SesServisi::class.java).setAction(SesServisi.BAGLAN).putExtra("kod", "DC2|$SUNUCU|$ali").putExtra("ad", "Ali"))
            bekle("Geyik", 40) { bagli { it == Jeton.ANA_ODA } }

            // Can'in sifreli odasi listede; yanlis sifre odadan cikarmaz, dogru sifre girer
            val canOda = sor("oda-kur", can, "ad" to "Şile gezisi $ek", "sifre" to "1234").j.getString("kod")
            bas("menu-odalar")
            bekle("liste") { varMi("odaGir-$canOda") }
            Thread.sleep(600); ekran("1-liste")
            bas("odaGir-$canOda")
            Thread.sleep(800)
            pencere("odaSifresi" to "yanlis")
            bekle("yanlis sifre yazisi") { hata().contains("yanlış") }
            ekran("2-sifre")
            assertTrue(bagli { it == Jeton.ANA_ODA })
            pencere("odaSifresi" to "1234")
            bekle("sifreli odaya giris", 30) { bagli { it == canOda } }
            assertEquals("sade uye yetki almaz", false, SesServisi.durum.value.yetkili)
            assertTrue(OdaYazici.yaz(ctx) { it }!!.contains("yetkin yok"))

            // Oda disaridan kapatilinca Geyik'e doner
            assertEquals(200, sor("oda-sil", can, "kod" to canOda).kod)
            bekle("Geyik'e donus", 40) { bagli { it == Jeton.ANA_ODA } }

            // Kendi odasini kurar: yetkili olur, rota ekler, herkes ayni odada gorur
            bas("menu-odalar"); Thread.sleep(800); bas("odaKur"); Thread.sleep(800)
            e.onActivity { it.odaPencere!!.window!!.decorView.findViewWithTag<EditText>("odaAdi").setText("Ağva turu $ek") }
            ekran("3-kur")
            pencere("odaAdi" to "Ağva turu $ek", "odaSifresi" to "55")
            bekle("kendi odasi", 40) { bagli { it.startsWith("sohbet-agva") } && SesServisi.durum.value.yetkili }
            val kod = Jeton.ODA
            assertEquals(401, sor("oda-gir", can, "kod" to kod).kod)
            val cj = sor("oda-gir", can, "kod" to kod, "sifre" to "55").j.getString("jeton")
            val c: Room = LiveKit.create(ctx.applicationContext).also { runBlocking { it.connect(SUNUCU, cj) } }
            bekle("Can geldi") { kisi() == 2 }
            Thread.sleep(1500); ekran("4-odada")
            val r = RotaBilgisi("Agva", listOf(Nokta(41.0, 29.0), Nokta(41.1, 29.5)), listOf("A", "B"), listOf(Nokta(41.0, 29.0), Nokta(41.1, 29.5)), "u-ali$ek", "Ali", System.currentTimeMillis())
            assertNull(OdaYazici.yaz(ctx) { it.copy(rota = r) })
            bekle("rota Can'da") { OdaBilgisi.coz(c.metadata).rota?.ad == "Agva" && SesServisi.rota.value?.ad == "Agva" }
            assertEquals("rota eklenince oda degismez", kod, Jeton.ODA)
            assertNull("Geyik'in son rotasina yazmaz", k.getString(SesServisi.SON_ROTA, null))
            c.disconnect()

            // Geyik'e donus: yetki ve rota orada kalir
            Thread.sleep(500); bas("odaCip")
            bekle("Geyik'e dondu", 40) { bagli { it == Jeton.ANA_ODA } }
            assertEquals(false, SesServisi.durum.value.yetkili)
            assertNull(SesServisi.rota.value)
            sor("oda-sil", ali, "kod" to kod)
        }
        ctx.startService(Intent(ctx, SesServisi::class.java).setAction(SesServisi.AYRIL))
        bekle("ayrilma") { !SesServisi.durum.value.acik }
        Thread.sleep(4500)

        // Yetkili UYE rota odasinda oda bilgisini yazabiliyor ve liderligi devralabiliyor mu? (2.65'te olmuyordu)
        SesServisi.liderSureMs = 5000
        val veli = Jeton.uret("devkey", "secret", "u-veli$ek", "Veli", simdi, rol = Jeton.YETKILI, oda = Jeton.ANA_ODA)
        k.edit().putString("davet", "DC2|$SUNUCU|$veli").putString("ad", "Veli").commit()
        Odalar.gec(ctx, "rota-yetki-$ek")
        ContextCompat.startForegroundService(ctx, Intent(ctx, SesServisi::class.java).setAction(SesServisi.BAGLAN).putExtra("kod", "DC2|$SUNUCU|$veli").putExtra("ad", "Veli"))
        bekle("rota odasi", 40) { bagli { it == "rota-yetki-$ek" } }
        val r = RotaBilgisi("Sile", listOf(Nokta(41.0, 29.0), Nokta(41.1, 29.5)), listOf("A", "B"), listOf(Nokta(41.0, 29.0), Nokta(41.1, 29.5)), "u-yok", "Yok", System.currentTimeMillis())
        assertNull(OdaYazici.yaz(ctx) { it.copy(rota = r) })
        bekle("yetkili uye lider oldu", 20) { SesServisi.rota.value?.liderAd == "Veli" }

        // Yetkili uye davet uretir: sunucu verir, duz uyedir, tek kullanimliktir
        ActivityScenario.launch(MainActivity::class.java).use { e ->
            Thread.sleep(4500)
            e.onActivity { a ->
                val v = a.window.decorView
                assertEquals("yetkili baskasini yetkili yapamaz", View.GONE, v.findViewWithTag<View>("yetkiliSatir").visibility)
                a.davetAlani.setText("Yeni Arkadas")
                v.findViewWithTag<View>("davetUret").performClick()
            }
            var kod: String? = null
            bekle("davet kodu", 15) { e.onActivity { kod = it.sonDavet }; kod != null }
            ekran("5-davet")
            val u = Giris.coz(kod!!) as Giris.Uye
            assertEquals("Yeni Arkadas", u.ad); assertEquals(false, u.yetkili); assertTrue(Jeton.davetMi(u.jeton))
            val kalici = DavetTakas.takas(taban, u.jeton).jeton!!
            assertNull(DavetTakas.takas(taban, u.jeton).jeton)
            assertEquals("duz uye davet uretemez", 403, sor("davet-uret", kalici, "ad" to "X").kod)
        }

        ctx.startService(Intent(ctx, SesServisi::class.java).setAction(SesServisi.AYRIL))
        bekle("ayrilma") { !SesServisi.durum.value.acik }
        SesServisi.liderSureMs = 120_000
        k.edit().remove("davet").commit()
        Odalar.gec(ctx, Jeton.ANA_ODA)
        Thread.sleep(4500)
        android.util.Log.i("Daltoncycles", "ODA_TESTI_TAMAM")
    }
}
