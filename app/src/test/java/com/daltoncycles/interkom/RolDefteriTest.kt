package com.daltoncycles.interkom

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RolDefteriTest {
    @Test fun gecGelenKonumHayaletBirakmaz() {
        val d = RolDefteri()
        assertTrue(d.konumKabul("a", 100, 0))
        assertTrue(d.gizle("a", yolcu = true, surum = 101, simdi = 10))
        assertFalse(d.konumKabul("a", 100, 20))
        assertFalse(d.konumKabul("a", 101, 20))
        assertEquals(mapOf("a" to true), d.roller())
    }

    @Test fun yolcudanSurucuyeDonunceGorunur() {
        val d = RolDefteri()
        d.gizle("a", true, 101, 0)
        assertTrue(d.konumKabul("a", 102, 1))
        // Eski "gizle" gec gelirse isareti kaldirmaz
        assertFalse(d.gizle("a", true, 101, 2))
        assertTrue(d.konumKabul("a", 102, 3))
        assertEquals(mapOf("a" to false), d.roller())
    }

    @Test fun konumuKapaliSurucuYolcuSayilmaz() {
        val d = RolDefteri()
        d.gizle("a", yolcu = false, surum = 5, simdi = 0)
        assertEquals(mapOf("a" to false), d.roller())
        assertFalse(d.konumKabul("a", 5, 1))
    }

    @Test fun eskiSurumUygulama() {
        val d = RolDefteri()
        assertTrue(d.konumKabul("a", 0, 0))
        d.gizle("a", true, 0, 1000)
        assertFalse(d.konumKabul("a", 0, 2000))
        assertTrue(d.konumKabul("a", 0, 7000))
    }

    @Test fun cikanUnutulur() {
        val d = RolDefteri()
        d.gizle("a", true, 500, 0)
        d.sil(listOf("a"))
        assertTrue(d.roller().isEmpty())
        assertTrue(d.konumKabul("a", 1, 1))
    }
}
