package com.daltoncycles.interkom

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BirimTest {
    @Test fun kodGidipGelir() {
        val a = Ayarlar("ws://1.2.3.4:7880", "anahtar", "gizli")
        assertEquals(a, Ayarlar.coz("Selam, kod:\n${a.kod()}\n"))
        assertNull(Ayarlar.coz("DC1|eksik"))
    }

    @Test fun jetonUcParca() {
        assertEquals(3, Jeton.uret("k", "g", "id", "Ad \"x\"", 1000).split(".").size)
    }
}
