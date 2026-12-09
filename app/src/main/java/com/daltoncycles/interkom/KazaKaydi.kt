package com.daltoncycles.interkom

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import io.livekit.android.room.Room
import io.livekit.android.room.track.LocalAudioTrack
import io.livekit.android.room.track.Track
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import livekit.org.webrtc.AudioTrackSink

/** Kaza aninda interkom mikrofonundan 15 sn ses kaydi; aile sayfasina yuklenir, linki SMS'e girer. */
object KazaKaydi {
    const val HZ = 16000

    fun kimlik(): String {
        val a = "abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        val r = java.security.SecureRandom()
        return (1..12).map { a[r.nextInt(a.length)] }.joinToString("")
    }

    fun link(taban: String, id: String) = "$taban/kayit/$id"

    /** 16 bit mono PCM -> WAV */
    fun wav(pcm: ShortArray, hz: Int = HZ): ByteArray {
        val veri = pcm.size * 2
        val b = ByteBuffer.allocate(44 + veri).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + veri).put("WAVE".toByteArray())
        b.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(hz).putInt(hz * 2).putShort(2).putShort(16)
        b.put("data".toByteArray()).putInt(veri)
        pcm.forEach { b.putShort(it) }
        return b.array()
    }

    /** Gelen sesi 16 kHz monoya indirip biriktirir. */
    class Toplayici(private val enFazla: Int = HZ * 16) : AudioTrackSink {
        private val tampon = ShortArray(enFazla)
        @Volatile var adet = 0
            private set

        override fun onData(veri: ByteBuffer, bit: Int, hz: Int, kanal: Int, kare: Int, zaman: Long) {
            if (bit != 16 || hz <= 0) return
            val sb = veri.duplicate().order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
            val n = sb.remaining() / kanal
            val adim = hz.toDouble() / HZ
            var i = 0.0
            synchronized(this) {
                while (i < n && adet < enFazla) {
                    tampon[adet++] = sb.get(i.toInt() * kanal)
                    i += adim
                }
            }
        }

        @Synchronized fun pcm(): ShortArray = tampon.copyOf(adet)
    }

    /** Sohbetteki mikrofon izinden kaydeder; olmazsa mikrofonu dogrudan acar. */
    suspend fun kaydet(oda: Room?, sn: Int = 15): ShortArray {
        val iz = oda?.localParticipant?.getTrackPublication(Track.Source.MICROPHONE)?.track as? LocalAudioTrack
        if (iz != null) {
            val t = Toplayici()
            iz.addSink(t)
            try {
                delay(sn * 1000L)
            } finally {
                iz.removeSink(t)
            }
            Log.i("Daltoncycles", "kaza kaydı (sohbetten): ${t.adet / HZ} sn")
            if (t.adet > HZ * 2) return t.pcm()
        }
        return withContext(Dispatchers.IO) { dogrudan(sn) }
    }

    @SuppressLint("MissingPermission")
    private fun dogrudan(sn: Int): ShortArray {
        return try {
            val boy = maxOf(AudioRecord.getMinBufferSize(HZ, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT), HZ)
            val r = AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, HZ, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, boy)
            val hepsi = ShortArray(HZ * sn)
            var n = 0
            r.startRecording()
            val parca = ShortArray(HZ / 10)
            while (n < hepsi.size) {
                val k = r.read(parca, 0, minOf(parca.size, hepsi.size - n))
                if (k <= 0) break
                System.arraycopy(parca, 0, hepsi, n, k)
                n += k
            }
            r.stop()
            r.release()
            Log.i("Daltoncycles", "kaza kaydı (mikrofon): ${n / HZ} sn")
            hepsi.copyOf(n)
        } catch (e: Exception) {
            Log.w("Daltoncycles", "kaza kaydı alınamadı: $e")
            ShortArray(0)
        }
    }

    /** IO is parcaciginda. */
    fun yukle(ctx: Context, taban: String, id: String, wav: ByteArray): Boolean {
        val jeton = when (val g = Giris.kayitli(ctx)) {
            is Giris.Yonetici -> g.jeton(ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).getString("ad", "").orEmpty().ifEmpty { "Yönetici" }, "y-kayit")
            is Giris.Uye -> g.jeton
            null -> return false
        }
        return try {
            val c = URL("$taban/kayit/$id").openConnection() as HttpURLConnection
            c.connectTimeout = 8000
            c.readTimeout = 20000
            c.requestMethod = "POST"
            c.doOutput = true
            c.setFixedLengthStreamingMode(wav.size)
            c.setRequestProperty("Content-Type", "audio/wav")
            c.setRequestProperty("Authorization", "Bearer $jeton")
            c.outputStream.use { it.write(wav) }
            val k = c.responseCode
            c.disconnect()
            Log.i("Daltoncycles", "kaza kaydı yüklendi: $k")
            k == 200
        } catch (e: Exception) {
            Log.w("Daltoncycles", "kaza kaydı yüklenemedi: $e")
            false
        }
    }
}
