package com.daltoncycles.interkom

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KonvoyTest {
    private val ben = Nokta(41.0, 29.0)

    @Test fun ondekiSagda_arkadakiSolda() {
        val l = Konvoy.yerlestir(ben, 0.0, listOf(Triple("a", "Ali", Nokta(41.01, 29.0)), Triple("c", "Can", Nokta(40.995, 29.0))))
        assertEquals(listOf("Can", "Ali"), l.map { it.ad })
        assertTrue(l[0].yer < 0 && l[1].yer > 0)
        // Guneye gidince yer degistirirler
        assertEquals(listOf("Ali", "Can"), Konvoy.yerlestir(ben, 180.0, listOf(Triple("a", "Ali", Nokta(41.01, 29.0)), Triple("c", "Can", Nokta(40.995, 29.0)))).map { it.ad })
    }

    @Test fun dairelerUstUsteBinmez() {
        val a = Konvoy.arala(listOf(-0.02f, 0.01f, 0.02f, 0.99f, 1f), 0.15f)
        assertEquals(5, a.size)
        for (i in 1 until a.size) assertTrue("$a", a[i] - a[i - 1] >= 0.149f)
        assertTrue(a.all { it in -1f..1f })
        assertTrue(a[1] >= 0.149f)
    }
}
