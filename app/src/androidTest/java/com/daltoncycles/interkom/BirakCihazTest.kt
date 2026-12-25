package com.daltoncycles.interkom

import android.Manifest
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import io.livekit.android.LiveKit
import io.livekit.android.room.track.Track
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Baska uygulama mikrofonu / sesi isteyince ya da telefon calinca interkom tamamen birakiyor ve geri aliyor mu? */
@RunWith(AndroidJUnit4::class)
class BirakCihazTest {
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
    private val ses get() = ctx.getSystemService(AudioManager::class.java)
    private fun durum() = "${SesServisi.durum.value.aramada} mod=${ses.mode} kayit=${ses.activeRecordingConfigurations.map { it.clientAudioSource }}"
    private fun bekle(ne: String, saniye: Int = 20, kosul: () -> Boolean) {
        val son = System.currentTimeMillis() + saniye * 1000L
        while (System.currentTimeMillis() < son) { if (kosul()) return; Thread.sleep(200) }
        assertTrue("$ne olmadi: ${durum()}", false)
    }

    @Test fun birakVeGeriAl() {
        Adres.otomatikAyarla(ctx, false); YoneticiGiris.ayarla(ctx, true)
        val k = ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE)
        k.edit().remove("davet").putString("sunucu", SUNUCU).putString("anahtar", "devkey").putString("gizli", "secret").putString("ad", "Emre").putBoolean("ilk_izinler", true).commit()
        Odalar.gec(ctx, "rota-br-${System.currentTimeMillis() % 1_000_000}")
        val ali = LiveKit.create(ctx.applicationContext, overrides = io.livekit.android.LiveKitOverrides(
            audioOptions = io.livekit.android.AudioOptions(audioHandler = io.livekit.android.audio.NoAudioHandler(), disableCommunicationModeWorkaround = true),
        ))
        runBlocking { ali.connect(SUNUCU, Jeton.uret("devkey", "secret", "u-ali", "Ali", System.currentTimeMillis() / 1000)) }
        ContextCompat.startForegroundService(ctx, Intent(ctx, SesServisi::class.java).setAction(SesServisi.BAGLAN)
            .putExtra("kod", Giris.Yonetici(Ayarlar(SUNUCU, "devkey", "secret")).ayar.kod()).putExtra("ad", "Emre"))
        bekle("baglanma", 40) { SesServisi.durum.value.bagli }
        fun emreMik() = ali.remoteParticipants.values.firstOrNull { it.name == "Emre" }?.getTrackPublication(Track.Source.MICROPHONE)?.let { !it.muted } == true
        fun acikMi(ne: String) = bekle("$ne: mikrofon acik", 25) { !SesServisi.durum.value.aramada && emreMik() && ses.activeRecordingConfigurations.isNotEmpty() }

        ActivityScenario.launch(MainActivity::class.java).use {
            acikMi("ilk"); Thread.sleep(4000)

            // 1) Baska uygulama mikrofonu kullaniyor (WhatsApp sesli mesaj / arama)
            val boy = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val baska = AudioRecord(MediaRecorder.AudioSource.MIC, 16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, boy)
            baska.startRecording()
            bekle("kayit: beklemeye gecis") { SesServisi.durum.value.aramada }
            bekle("kayit: bizim mikrofon birakildi") { !emreMik() && ses.activeRecordingConfigurations.size == 1 }
            Thread.sleep(3000)
            assertTrue("beklemede kalmali: ${durum()}", SesServisi.durum.value.aramada && ses.activeRecordingConfigurations.size == 1)
            ins.uiAutomation.executeShellCommand("screencap -p /data/local/tmp/br-1-beklemede.png").use { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes() }
            baska.stop(); baska.release()
            acikMi("kayit bitti")
            Thread.sleep(5000)

            // 2) Baska uygulama ses odagi istiyor
            val odak = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
                .setOnAudioFocusChangeListener { }.build()
            ses.requestAudioFocus(odak)
            bekle("odak: beklemeye gecis") { SesServisi.durum.value.aramada }
            bekle("odak: ses kanali birakildi") { !emreMik() && ses.activeRecordingConfigurations.isEmpty() && ses.mode == AudioManager.MODE_NORMAL }
            ses.abandonAudioFocusRequest(odak)
            acikMi("odak bitti")
            Thread.sleep(5000)

            // 3) Telefon aramasi (derleme makinesi "adb emu gsm call" ile arar)
            android.util.Log.i("Daltoncycles", "ARAMA_HAZIR")
            bekle("telefon: beklemeye gecis", 40) { SesServisi.durum.value.aramada }
            bekle("telefon: mikrofon birakildi") { !emreMik() && ses.activeRecordingConfigurations.isEmpty() }
            bekle("telefon: bitince donus", 60) { !SesServisi.durum.value.aramada }
            acikMi("telefon bitti")
        }
        ali.disconnect()
        ctx.startService(Intent(ctx, SesServisi::class.java).setAction(SesServisi.AYRIL))
        bekle("ayrilma") { !SesServisi.durum.value.acik }
        Odalar.gec(ctx, Jeton.ANA_ODA)
        android.util.Log.i("Daltoncycles", "BIRAK_TAMAM")
    }
}
