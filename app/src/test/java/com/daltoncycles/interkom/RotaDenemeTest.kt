package com.daltoncycles.interkom

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RotaDenemeTest {
    @Test fun cizgiUzerindeNokta() {
        val c = listOf(Nokta(41.0, 29.0), Nokta(41.01, 29.0))
        val yari = RotaDeneme.noktaAt(c, Rota.mesafe(c[0], c[1]) / 2)
        assertEquals(41.005, yari.lat, 1e-4)
        assertEquals(c.last(), RotaDeneme.noktaAt(c, 1e9))
        assertEquals(c.first(), RotaDeneme.noktaAt(c, -5.0))
    }
    @Test fun ornekRotaDongu() {
        val r = RotaDeneme.ornekRota(Nokta(41.0, 29.0))
        assertTrue(Rota.uzunluk(r) in 5000.0..15000.0)
        assertTrue(Rota.mesafe(r.first(), r.last()) < 50)
    }
}
