package com.daltoncycles.interkom

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MolaTest {
    @Test fun otuzSaniyeDurunca() {
        val t = MolaTakip(0)
        var z = 0L
        for (i in 0 until 29) { assertNull(t.guncelle(0f, z)); z += 1000 }
        assertEquals(MolaTakip.Olay.VERILDI, t.guncelle(1f, z + 1000))
    }
    @Test fun hareketSifirlar() {
        val t = MolaTakip(0)
        assertNull(t.guncelle(0f, 0)); assertNull(t.guncelle(40f, 20_000)); assertNull(t.guncelle(0f, 25_000))
        assertNull(t.guncelle(0f, 50_000))
        assertEquals(MolaTakip.Olay.VERILDI, t.guncelle(0f, 55_000))
    }
    @Test fun molaBiter() {
        val t = MolaTakip(0)
        t.guncelle(0f, 0); t.guncelle(0f, 30_000)
        assertNull(t.guncelle(50f, 600_000))
        assertEquals(MolaTakip.Olay.BITTI, t.guncelle(50f, 620_000))
        assertEquals("10 dakika", t.sureMetni(630_000))
    }
    @Test fun istekDuser() {
        val t = MolaTakip(0)
        assertEquals(MolaTakip.Olay.DUSTU, t.guncelle(60f, 21 * 60_000L))
    }
}

class OdaGerideTest {
    @Test fun gerideYazilipOkunur() {
        val o = OdaBilgisi(geride = 300)
        assertEquals(300, OdaBilgisi.coz(o.yaz()).geride)
        assertEquals(500, OdaBilgisi.coz("""{"v":2,"rota":null,"yasak":{}}""").geride)
        assertEquals(1000, OdaBilgisi.coz("""{"v":2,"rota":null,"yasak":{},"geride":5000}""").geride)
    }
}
