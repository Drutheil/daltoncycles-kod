package com.daltoncycles.interkom

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GurultuTest {
    private val N = 160 // 10 ms, 16 kHz

    private fun parca(isleyici: GurultuIsleyici, uret: (Int) -> Float, adet: Int): FloatArray {
        val tampon = ByteBuffer.allocateDirect(N * 4).order(ByteOrder.nativeOrder())
        var son = FloatArray(N)
        for (p in 0 until adet) {
            val f = tampon.asFloatBuffer()
            for (i in 0 until N) f.put(i, uret(p * N + i))
            isleyici.processAudio(1, N, tampon)
            val g = tampon.asFloatBuffer()
            son = FloatArray(N) { g.get(it) }
        }
        return son
    }

    private fun ton(hz: Double, genlik: Double) = { i: Int -> (genlik * Math.sin(2 * Math.PI * hz * i / 16000)).toFloat() }
    private fun tepe(a: FloatArray) = a.maxOf { kotlin.math.abs(it) }

    @Test fun kapaliykenSeseDokunmaz() {
        val g = GurultuIsleyici().apply { filtre = false; konusuncaIlet = false }
        val cikis = parca(g, ton(440.0, 5000.0), 20)
        assertEquals(5000f, tepe(cikis), 60f)
        assertEquals("float", g.bicim)
    }

    @Test fun alcakFrekansKesilirKonusmaKalir() {
        val motor = parca(GurultuIsleyici().apply { filtre = true }, ton(50.0, 10000.0), 100)
        val ses = parca(GurultuIsleyici().apply { filtre = true }, ton(1000.0, 10000.0), 100)
        assertTrue("50 Hz yeterince kesilmedi: ${tepe(motor)}", tepe(motor) < 1500f)
        assertTrue("1 kHz zarar gordu: ${tepe(ses)}", tepe(ses) > 9500f)
    }

    @Test fun konusuncaIletKapatirVeAcar() {
        val g = GurultuIsleyici().apply { filtre = false; konusuncaIlet = true; esikDb = -40f }
        val konusma = parca(g, ton(500.0, 10000.0), 10)
        assertTrue(g.iletiyor)
        assertTrue(tepe(konusma) > 9000f)
        // Hafif ugultu: 500 ms bekleme + 100 ms kapanistan sonra sessiz olmali
        val ugultu = parca(g, ton(500.0, 50.0), 70)
        assertTrue(!g.iletiyor)
        assertTrue("kapanmadi: ${tepe(ugultu)}", tepe(ugultu) < 1f)
        // Yeniden konusunca hemen acilir
        parca(g, ton(500.0, 10000.0), 1)
        val tekrar = parca(g, ton(500.0, 10000.0), 1)
        assertTrue(g.iletiyor)
        assertTrue(tepe(tekrar) > 9000f)
    }

    @Test fun hassasiyetEsigi() {
        assertEquals(-20f, GurultuIsleyici.esik(0), 0.01f)
        assertEquals(-55f, GurultuIsleyici.esik(100), 0.01f)
    }
}
