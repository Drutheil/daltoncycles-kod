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
import io.livekit.android.events.collect
import io.livekit.android.room.Room
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Yoneticinin ekledigi sesler diger telefonlara gidiyor ve caliyor mu? */
@RunWith(AndroidJUnit4::class)
class SesCihazTest {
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

    private val ctx: Context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val k get() = ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE)
    private val konu = SesServisi.ODA_SES_KONUSU

    /** Calinabilir wav, sonunda dolgu: gercek bir mp3 boyunda. */
    private fun ses(boy: Int): ByteArray {
        val v = java.nio.ByteBuffer.allocate(44 + boy).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        v.put("RIFF".toByteArray()).putInt(36 + boy).put("WAVE".toByteArray()).put("fmt ".toByteArray()).putInt(16)
            .putShort(1).putShort(1).putInt(16000).putInt(32000).putShort(2).putShort(16).put("data".toByteArray()).putInt(boy)
        val r = java.util.Random(boy.toLong()); while (v.remaining() >= 2) v.putShort((r.nextInt(4000) - 2000).toShort())
        return v.array()
    }

    private fun gunluk() = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("logcat -d -s Daltoncycles").use {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes().toString(Charsets.UTF_8)
    }
    private fun jeton(kim: String, ad: String, rol: String = "") = System.currentTimeMillis().let { t ->
        if (rol.isEmpty()) Jeton.uret("devkey", "secret", kim, ad, t / 1000) else Jeton.uret("devkey", "secret", kim, ad, t / 1000, rol = rol) }
    private fun baglan(kod: String, ad: String) {
        ContextCompat.startForegroundService(ctx, Intent(ctx, SesServisi::class.java).setAction(SesServisi.BAGLAN).putExtra("kod", kod).putExtra("ad", ad))
        bekle("baglanma", 40) { SesServisi.durum.value.bagli }
    }
    private fun ayril() {
        ctx.startService(Intent(ctx, SesServisi::class.java).setAction(SesServisi.AYRIL))
        bekle("ayrilma") { !SesServisi.durum.value.acik }; Thread.sleep(6000)
    }
    private fun temizle() {
        if (SesServisi.durum.value.acik) ayril()
        Adres.otomatikAyarla(ctx, false)
        for (o in Sesler.Olay.values()) { Sesler.sil(ctx, o); Sesler.odaDosya(ctx, o).delete() }
        k.edit().remove("sonSesler").remove(SesServisi.SON_ROTA).remove(SesServisi.SON_YASAK).remove(SesServisi.YASAKLI).putBoolean("ilk_izinler", true).commit()
        Odalar.gec(ctx, "rota-ses-${System.currentTimeMillis() % 1_000_000}")
    }

    /** Bu telefon yonetici: 2 MB ses, odada olana ve sonradan girene gider. */
    @Test fun yoneticininSesiGider() {
        temizle(); YoneticiGiris.ayarla(ctx, true)
        k.edit().remove("davet").putString("sunucu", SUNUCU).putString("anahtar", "devkey").putString("gizli", "secret").putString("ad", "Emre").commit()
        val b = ses(2_000_000)
        assertNull(Sesler.kaydet(ctx, Sesler.Olay.BAGLANDIN, b.inputStream(), "giris.wav"))
        fun uye(kim: String, gelen: MutableList<String>): Room = LiveKit.create(ctx.applicationContext).also { r ->
            r.registerByteStreamHandler(konu) { o, _ ->
                Thread { runBlocking { gelen += Sesler.ozet(o.readAll().fold(java.io.ByteArrayOutputStream()) { t, p -> t.write(p); t }.toByteArray()) } }.start()
            }
            runBlocking { r.connect(SUNUCU, jeton(kim, kim)) }
        }
        fun iste(r: Room) = runBlocking { r.localParticipant.publishData("""{"t":"ses-iste","o":"BAGLANDIN"}""".toByteArray(), io.livekit.android.room.track.DataPublishReliability.RELIABLE, SesServisi.HIZLI_KONUSU) }
        val a = java.util.Collections.synchronizedList(mutableListOf<String>()); val c = java.util.Collections.synchronizedList(mutableListOf<String>())
        val ali = uye("u-ali", a)
        baglan(Giris.Yonetici(Ayarlar(SUNUCU, "devkey", "secret")).ayar.kod(), "Emre")
        bekle("liste odaya yazildi") { SesServisi.odaBilgisi.value.sesler["BAGLANDIN"] == Sesler.ozet(b) }
        iste(ali); bekle("odadakine ses", 40) { Sesler.ozet(b) in a }
        // Uygulamanin yaptigi gibi: gelmediyse 15 sn'de bir yeniden ister
        val can = uye("u-can", c); var son = 0L
        bekle("sonradan girene ses", 60) { if (System.currentTimeMillis() - son > 15_000) { son = System.currentTimeMillis(); iste(can) }; Sesler.ozet(b) in c }
        ali.disconnect(); can.disconnect(); ayril(); temizle()
        android.util.Log.i("Daltoncycles", "SES_GIDER_TAMAM")
    }

    /** Bu telefon uye: sesi alir; oda bosalip yeniden acilinca yonetici girdigi an onun sesi calar. */
    @Test fun uyeYoneticininSesiniDuyar() {
        temizle(); YoneticiGiris.ayarla(ctx, false)
        val oda = Jeton.ODA
        val kod = "DC2|$SUNUCU|" + jeton("u-ali", "Ali")
        k.edit().putString("davet", kod).putString("ad", "Ali").commit()
        val b = ses(200_000); val h = Sesler.ozet(b)
        val dosya = java.io.File(ctx.cacheDir, "s").apply { writeBytes(b) }
        val yon = jeton("y-emre", "Emre", Jeton.YONETICI)
        var gonderimAcik = false
        fun emre(): Room = LiveKit.create(ctx.applicationContext).also { r ->
            Thread { runBlocking { try { r.events.collect { o ->
                if (gonderimAcik && o is io.livekit.android.events.RoomEvent.DataReceived && String(o.data).contains("ses-iste"))
                    r.localParticipant.sendFile(dosya, io.livekit.android.room.datastream.StreamBytesOptions(topic = konu, attributes = mapOf("olay" to "BAGLANDIN", "ozet" to h)))
            } } catch (e: Exception) { } } }.apply { isDaemon = true }.start()
            runBlocking { r.connect(SUNUCU, yon) }
        }
        var e = emre()
        assertNull(Yonetim.odaBilgisi(SUNUCU, yon, OdaBilgisi(sesler = mapOf("BAGLANDIN" to h), sesSahibi = "Emre").yaz()))
        baglan(kod, "Ali")
        // 1) Ilk istek cevapsiz kalir; sonradan yeniden istenip alinir
        Thread.sleep(8000); gonderimAcik = true
        bekle("ses yeniden istenip geldi", 90) { Sesler.odaOzet(ctx, Sesler.Olay.BAGLANDIN) == h }
        // 2) Herkes cikar, oda silinir; yeni odada yonetici girdigi an sesi calar
        e.disconnect(); ayril(); Thread.sleep(22_000)
        baglan(kod, "Ali"); Thread.sleep(3000)
        assertTrue("oda bilgisi bos olmali", SesServisi.odaBilgisi.value.sesler.isEmpty())
        val once = gunluk().split("ses çaldı: BIRI_GELDI").size
        e = emre()
        bekle("yoneticinin giris sesi", 15) { gunluk().split("ses çaldı: BIRI_GELDI").size > once }
        e.disconnect(); ayril(); temizle()
        k.edit().remove("davet").commit(); Odalar.gec(ctx, Jeton.ANA_ODA)
        android.util.Log.i("Daltoncycles", "SES_DUYAR_TAMAM $oda")
    }
}
