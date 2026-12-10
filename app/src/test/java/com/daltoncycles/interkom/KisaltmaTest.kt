package com.daltoncycles.interkom

import org.junit.Assert.assertEquals
import org.junit.Test

class KisaltmaTest {
    @Test fun tekBasHarf() = assertEquals("A", Kisaltma.yap("Ahmet", listOf("Ahmet", "Emre", "Veli")))
    @Test fun ayniBasHarf() {
        val l = listOf("Emre", "Erol", "Erkan")
        assertEquals("EM", Kisaltma.yap("Emre", l))
        assertEquals("E1", Kisaltma.yap("Erol", l))
        assertEquals("E2", Kisaltma.yap("Erkan", l))
    }
    @Test fun ayniAd() {
        val l = listOf("Emre", "Emre", "Ali")
        assertEquals("E1", Kisaltma.yap("Emre", l))
    }
    @Test fun ikiHarfYeter() {
        val l = listOf("Emre", "Erol")
        assertEquals("EM", Kisaltma.yap("Emre", l)); assertEquals("ER", Kisaltma.yap("Erol", l))
    }
}
