package com.daltoncycles.interkom

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RadarlamaTest {
    private val ben = Nokta(41.0, 29.0)

    @Test fun ondeVeGeride() {
        // Kuzeye gidiyoruz: kuzeydeki onde, guneydeki geride, dogudaki sagda
        val l = Radarlama.yerlestir(ben, 0.0, listOf(
            Triple("a", "Ahmet", Nokta(41.01, 29.0)),
            Triple("v", "Veli", Nokta(40.99, 29.0)),
            Triple("m", "Murat", Nokta(41.0, 29.02)),
        ))
        assertTrue(l[0].onde); assertEquals(0.0, l[0].aci, 1.0)
        assertFalse(l[1].onde); assertEquals(180.0, kotlin.math.abs(l[1].aci), 1.0)
        assertEquals(90.0, l[2].aci, 1.0)
        assertEquals(1112.0, l[0].mesafe, 15.0)
        // Guneye donunce yerler degisir
        val g = Radarlama.yerlestir(ben, 180.0, listOf(Triple("a", "Ahmet", Nokta(41.01, 29.0)), Triple("m", "Murat", Nokta(41.0, 29.02))))
        assertFalse(g[0].onde)
        assertEquals(-90.0, g[1].aci, 1.0)
    }

    @Test fun olcek() {
        assertEquals(500.0, Radarlama.olcek(300.0), 0.1)
        assertEquals(2000.0, Radarlama.olcek(1200.0), 0.1)
        assertEquals(5000.0, Radarlama.olcek(3400.0), 0.1)
    }
}
