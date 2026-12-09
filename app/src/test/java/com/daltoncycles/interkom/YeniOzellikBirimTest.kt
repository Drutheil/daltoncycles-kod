package com.daltoncycles.interkom

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YeniOzellikBirimTest {
    private val rota = RotaBilgisi("Şile", listOf(Nokta(41.0, 29.0), Nokta(41.1, 29.2)), listOf("", "Şile"),
        listOf(Nokta(41.0, 29.0), Nokta(41.05, 29.1), Nokta(41.1, 29.2)), "y-1", "Emre", 99)

    @Test fun odaBilgisiGidipGelir() {
        val o = OdaBilgisi(rota, mapOf("u-ali" to "Ali", "u-veli" to "Veli"), true)
        val geri = OdaBilgisi.coz(o.yaz())
        assertEquals(o, geri)
        val bos = OdaBilgisi.coz(OdaBilgisi(null, emptyMap(), true).yaz())
        assertNull(bos.rota)
        assertTrue(bos.yasakVar)
        assertTrue(bos.yasak.isEmpty())
    }

    @Test fun eskiRotaBilgisiOkunur() {
        val o = OdaBilgisi.coz(Rota.jsonla(rota))
        assertEquals(rota, o.rota)
        assertFalse(o.yasakVar)
        assertEquals(OdaBilgisi(), OdaBilgisi.coz(""))
        assertEquals(OdaBilgisi(), OdaBilgisi.coz("bozuk"))
    }

    @Test fun gerideKalma() {
        val g = GerideKontrol()
        assertNull(g.guncelle(500.0, 0))
        assertNull(g.guncelle(2000.0, 1000))       // uzaklasti ama sure dolmadi
        assertNull(g.guncelle(1000.0, 10_000))     // tekrar yaklasti: sayac sifirlanir
        assertNull(g.guncelle(2000.0, 20_000))
        assertNull(g.guncelle(null, 40_000))       // sinyal yok: degisiklik yok
        assertEquals(GerideKontrol.Olay.GERIDE, g.guncelle(2100.0, 50_001))
        assertNull(g.guncelle(2500.0, 60_000))     // bir kez soylenir
        assertNull(g.guncelle(1000.0, 70_000))     // 800'un altina inmeden yetismis sayilmaz
        assertEquals(GerideKontrol.Olay.YETISTI, g.guncelle(600.0, 80_000))
        assertFalse(g.geride)
    }

    @Test fun hizliMesajlar() {
        assertEquals(6, HizliMesaj.liste.size)
        assertTrue(HizliMesaj.json(2).contains("\"i\":2"))
    }

    @Test fun sesTamponu() {
        val r = mapOf(
            "a" to ("inbound-rtp" to mapOf<String, Any?>("kind" to "audio", "jitterBufferDelay" to 12000.0, "jitterBufferEmittedCount" to 150000L)),
            "b" to ("inbound-rtp" to mapOf<String, Any?>("kind" to "video", "jitterBufferDelay" to 99.0, "jitterBufferEmittedCount" to 10L)),
        )
        assertEquals(80, Istatistik.tampon(r))
        assertNull(Istatistik.tampon(emptyMap()))
    }
}
