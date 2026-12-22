package com.daltoncycles.interkom

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LiderDevriTest {
    private fun kisi(ad: String, yonetici: Boolean = false, yetkili: Boolean = false) =
        Kisi(ad, false, false, "k-$ad", yonetici = yonetici, yetkili = yetkili)

    @Test fun ikiDakikaDolmadanGecmez() {
        val d = LiderDevri(120_000)
        assertFalse(d.bak("r", true, false, 0, 1_000))
        assertFalse(d.bak("r", true, false, 0, 120_000))
        assertTrue(d.bak("r", true, false, 0, 121_000))
    }

    @Test fun donenLiderSayaciSifirlar() {
        val d = LiderDevri(120_000)
        d.bak("r", true, false, 0, 1_000)
        d.bak("r", true, true, 0, 100_000)
        assertFalse(d.bak("r", true, false, 0, 122_000))
        assertFalse(d.bak("r", true, false, 0, 200_000))
        assertTrue(d.bak("r", true, false, 0, 242_000))
    }

    @Test fun benKopuncaSayacSifirlanir() {
        val d = LiderDevri(120_000)
        d.bak("r", true, false, 0, 1_000)
        d.bak("r", false, false, 0, 60_000)
        assertFalse(d.bak("r", true, false, 0, 125_000))
        assertFalse(d.bak("r2", true, false, 0, 300_000))
    }

    @Test fun ikinciYetkiliDahaUzunBekler() {
        val d = LiderDevri(120_000)
        d.bak("r", true, false, 1, 1_000)
        assertFalse(d.bak("r", true, false, 1, 125_000))
        assertTrue(d.bak("r", true, false, 1, 131_000))
    }

    @Test fun adayYetkiliSurucudur() {
        val l = listOf(kisi("Uye"), kisi("Can", yetkili = true), kisi("Emre", yonetici = true))
        assertEquals("Emre", LiderDevri.aday(l) { false }?.ad)
        assertEquals("Can", LiderDevri.aday(l) { it.ad == "Emre" }?.ad)
        assertNull(LiderDevri.aday(l) { true })
        assertNull(LiderDevri.aday(l) { null })
        assertNull(LiderDevri.aday(listOf(kisi("Uye"))) { false })
    }
}
