package com.daltoncycles.interkom

import io.livekit.android.audio.AudioProcessorInterface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Mikrofon sesi gonderilmeden once (WebRTC gurultu engellemesinden sonra) calisir:
 *  - Alcak frekans kesici: motor ugultusu ve ruzgarin buyuk kismi 180 Hz altindadir.
 *  - Konusunca ilet: ses esigi gecince acar, konusma bitince yarim saniye bekleyip yumusakca kapatir.
 * Her 10 ms'lik parca icin cagrilir. Bicim tanınmazsa sese dokunmaz.
 */
class GurultuIsleyici : AudioProcessorInterface {
    @Volatile var filtre = true
    @Volatile var konusuncaIlet = false
    /** dBFS; daha kucuk (orn. -50) daha hassas demektir. */
    @Volatile var esikDb = -38f

    // Arayuz icin canli bilgi
    @Volatile var seviyeDb = -90f
        private set
    @Volatile var iletiyor = true
        private set
    @Volatile var cagri = 0L
        private set
    @Volatile var bicim = "bilinmiyor"
        private set

    private var bandOrani = 0
    private var b0 = 1.0; private var b1 = 0.0; private var b2 = 0.0; private var a1 = 0.0; private var a2 = 0.0
    private var x1 = 0.0; private var x2 = 0.0; private var y1 = 0.0; private var y2 = 0.0
    private var kazanc = 1f
    private var bekleme = 0
    private var enBuyukTepe = 0f
    private var bozuk = false
    private var dizi = FloatArray(0)

    override fun isEnabled() = true
    override fun getName() = "daltoncycles_gurultu"
    override fun initializeAudioProcessing(sampleRateHz: Int, numChannels: Int) = sifirla()
    override fun resetAudioProcessing(newRate: Int) = sifirla()

    private fun sifirla() {
        bandOrani = 0
        x1 = 0.0; x2 = 0.0; y1 = 0.0; y2 = 0.0
    }

    /** 2. derece Butterworth alcak frekans kesici katsayilari. */
    private fun katsayilar(oran: Int, kesim: Double) {
        val w = 2 * PI * kesim / oran
        val alfa = sin(w) / sqrt(2.0) // sin(w) / (2Q), Q = 0.7071
        val c = cos(w)
        val a0 = 1 + alfa
        b0 = (1 + c) / 2 / a0
        b1 = -(1 + c) / a0
        b2 = (1 + c) / 2 / a0
        a1 = -2 * c / a0
        a2 = (1 - alfa) / a0
        bandOrani = oran
    }

    override fun processAudio(numBands: Int, numFrames: Int, buffer: ByteBuffer) {
        cagri++
        if (bozuk || numFrames <= 0 || numBands <= 0) return
        val n = numBands * numFrames
        val fb = buffer.duplicate().order(ByteOrder.nativeOrder())
        if (fb.capacity() < n * 4) {
            bicim = "desteklenmiyor (${fb.capacity()} bayt)"
            bozuk = true
            return
        }
        bicim = "float"
        val f = fb.asFloatBuffer()
        if (dizi.size < n) dizi = FloatArray(n)
        f.position(0)
        f.get(dizi, 0, n)

        // Bicim denetimi: olmayacak degerler varsa sese dokunma.
        var tepe = 0f
        for (i in 0 until n) {
            val v = dizi[i]
            if (v.isNaN() || abs(v) > 1e6f) { bozuk = true; bicim = "tanınmadı"; return }
            tepe = max(tepe, abs(v))
        }
        enBuyukTepe = max(enBuyukTepe, tepe)

        // 1) Alcak frekans kesici (sadece en alt bant)
        val oran = numFrames * 100
        if (filtre) {
            if (oran != bandOrani) katsayilar(oran, KESIM_HZ)
            for (i in 0 until numFrames) {
                val x = dizi[i].toDouble()
                val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
                x2 = x1; x1 = x; y2 = y1; y1 = y
                dizi[i] = y.toFloat()
            }
        }

        // 2) Seviye (dBFS). WebRTC degerleri 16 bit olceginde tutar; ilk yuksek seste bunu ogreniriz.
        var kare = 0.0
        for (i in 0 until numFrames) kare += dizi[i].toDouble() * dizi[i]
        val rms = sqrt(kare / numFrames)
        val olcek = if (enBuyukTepe > 4f) 32768.0 else 1.0
        val db = if (rms <= 1e-9) -90f else (20 * log10(rms / olcek)).toFloat().coerceIn(-90f, 0f)
        seviyeDb = db

        // 3) Konusunca ilet
        val hedef: Float
        if (!konusuncaIlet) {
            hedef = 1f
            bekleme = 0
        } else if (db >= esikDb) {
            hedef = 1f
            bekleme = BEKLEME_PARCA
        } else if (bekleme > 0) {
            bekleme--
            hedef = 1f
        } else {
            hedef = KAPALI_KAZANC
        }
        iletiyor = hedef >= 1f
        // Acilis hemen (ilk hece kaybolmasin), kapanis ~100 ms'de yumusakca.
        val yeni = if (hedef > kazanc) hedef else max(hedef, kazanc - 0.1f)
        if (yeni != 1f || kazanc != 1f) {
            for (b in 0 until numBands) {
                for (i in 0 until numFrames) {
                    val k = kazanc + (yeni - kazanc) * (i + 1) / numFrames
                    dizi[b * numFrames + i] *= k
                }
            }
        }
        kazanc = yeni

        if (filtre || kazanc != 1f || yeni != 1f) {
            f.position(0)
            f.put(dizi, 0, n)
        }
    }

    companion object {
        const val KESIM_HZ = 180.0
        const val BEKLEME_PARCA = 50 // 500 ms
        const val KAPALI_KAZANC = 0f

        /** Hassasiyet 0..100 -> esik dBFS (0: az hassas -20 dB, 100: cok hassas -55 dB). */
        fun esik(hassasiyet: Int): Float = -20f - 35f * min(100, max(0, hassasiyet)) / 100f
    }
}
