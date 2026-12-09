package com.daltoncycles.interkom

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.session.MediaControllerCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Android Auto'nun kullandigi medya oturumu: oynat/duraklat mikrofonu acip kapatir, durdur ayrilir. */
@RunWith(AndroidJUnit4::class)
class MedyaTest {
    @get:Rule
    val izin: GrantPermissionRule = GrantPermissionRule.grant(
        *buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 31) add(Manifest.permission.BLUETOOTH_CONNECT)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.toTypedArray(),
    )
    private val ins get() = InstrumentationRegistry.getInstrumentation()

    private fun bekle(ne: String, saniye: Int = 60, kosul: () -> Boolean) {
        val son = System.currentTimeMillis() + saniye * 1000L
        while (System.currentTimeMillis() < son) {
            if (kosul()) return
            Thread.sleep(250)
        }
        assertTrue("$ne olmadi: ${SesServisi.durum.value}", false)
    }

    @Test fun medyaDugmeleriMikrofonuYonetir() {
        val ctx = ins.targetContext
        Adres.otomatikAyarla(ctx, false)
        YoneticiGiris.ayarla(ctx, true)
        ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).edit()
            .putString("sunucu", "ws://10.0.2.2:7880").putString("anahtar", "devkey")
            .putString("gizli", "secret").putString("ad", "Medya").remove("davet").apply()

        var tarayici: MediaBrowserCompat? = null
        var bagli = false
        ins.runOnMainSync {
            tarayici = MediaBrowserCompat(
                ctx, ComponentName(ctx, MedyaServisi::class.java),
                object : MediaBrowserCompat.ConnectionCallback() {
                    override fun onConnected() { bagli = true }
                },
                null,
            ).also { it.connect() }
        }
        bekle("medya baglantisi", 20) { bagli }
        var kumanda: MediaControllerCompat? = null
        ins.runOnMainSync { kumanda = MediaControllerCompat(ctx, tarayici!!.sessionToken) }
        val k = kumanda!!.transportControls

        k.play()
        bekle("oynat ile baglanma") { SesServisi.durum.value.bagli && !SesServisi.durum.value.sessiz }
        bekle("baslik", 10) { kumanda!!.metadata?.description?.title?.isNotEmpty() == true }
        // Rota olunca kapak resmi haritaya donmeli
        val cizgi = listOf(Nokta(41.008, 28.941), Nokta(41.02, 28.99), Nokta(41.043, 29.04))
        SesServisi.rota.value = RotaBilgisi("Deneme", listOf(cizgi[0], cizgi[2]), listOf("", ""), cizgi, "x", "Ahmet", 7)
        var son = -1
        bekle("harita kapak resmi", 40) {
            son = kumanda!!.metadata?.getBitmap(android.support.v4.media.MediaMetadataCompat.METADATA_KEY_ALBUM_ART)?.width ?: -1
            android.util.Log.i("Daltoncycles", "TEST kapak genisligi: $son")
            son > 0 && son != 256 // 256 = logo
        }
        val kapak = kumanda!!.metadata!!.getBitmap(android.support.v4.media.MediaMetadataCompat.METADATA_KEY_ALBUM_ART)!!
        val baytlar = java.io.ByteArrayOutputStream().also { kapak.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        val (cikis, giris) = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommandRw("dd of=/data/local/tmp/13-kapak-harita.png")
        android.os.ParcelFileDescriptor.AutoCloseOutputStream(giris).use { it.write(baytlar) }
        android.os.ParcelFileDescriptor.AutoCloseInputStream(cikis).use { it.readBytes() }
        // Konum degisince resim 1-2 saniyede yenilenmeli
        KonumTakip.benim.value = Nokta(41.0203, 28.9902)
        Thread.sleep(3000)
        val once = kumanda!!.metadata!!.getBitmap(android.support.v4.media.MediaMetadataCompat.METADATA_KEY_ALBUM_ART)!!
        KonumTakip.benim.value = Nokta(41.0303, 29.0102)
        val t0 = System.currentTimeMillis()
        bekle("konumla resim yenilenmesi", 4) {
            val b = kumanda!!.metadata?.getBitmap(android.support.v4.media.MediaMetadataCompat.METADATA_KEY_ALBUM_ART)
            b != null && !b.sameAs(once)
        }
        android.util.Log.i("Daltoncycles", "TEST resim yenilenme suresi: ${System.currentTimeMillis() - t0} ms")
        SesServisi.rota.value = null

        var cocuk = 0
        ins.runOnMainSync {
            tarayici!!.subscribe(MedyaServisi.KOK, object : MediaBrowserCompat.SubscriptionCallback() {
                override fun onChildrenLoaded(parentId: String, children: MutableList<MediaBrowserCompat.MediaItem>) {
                    cocuk = children.size
                }
            })
        }
        bekle("liste", 10) { cocuk >= 3 } // bagla/ayril + mikrofon + sen

        k.pause()
        bekle("duraklat ile mikrofon kapanmasi", 15) { SesServisi.durum.value.sessiz }
        k.play()
        bekle("oynat ile mikrofon acilmasi", 15) { !SesServisi.durum.value.sessiz }
        Thread.sleep(1500)
        k.stop()
        bekle("durdur ile ayrilma", 20) { !SesServisi.durum.value.acik }
        ins.runOnMainSync { tarayici!!.disconnect() }
    }
}
