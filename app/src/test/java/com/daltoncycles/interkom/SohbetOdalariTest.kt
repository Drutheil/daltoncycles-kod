package com.daltoncycles.interkom

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SohbetOdalariTest {
    @Test fun listeCozulur() {
        val l = SohbetOdalari.coz(JSONObject("""{"geyik":4,"odalar":[{"kod":"sohbet-a-1","ad":"Şile","sifreli":true,"kuran":"Ali","benim":false,"sor":true,"kisi":null}]}"""))
        assertEquals(4, l.geyik)
        val o = l.odalar.single()
        assertEquals("Şile", o.ad); assertTrue(o.sor); assertFalse(o.benim); assertNull(o.kisi)
        assertTrue(SohbetOdalari.coz(JSONObject("{}")).odalar.isEmpty())
    }

    @Test fun eskiSunucuAnlasilir() {
        assertTrue(SohbetOdalari.hataMetni(SohbetOdalari.Cevap(404, JSONObject("""{"hata":"yok"}"""))).contains("güncel değil"))
        assertEquals("Bu oda kapatılmış", SohbetOdalari.hataMetni(SohbetOdalari.Cevap(404, JSONObject("""{"hata":"oda yok"}"""))))
    }

    @Test fun sohbetOdasindaykenDavetYineGrubaUretilir() {
        try {
            Jeton.ODA = "sohbet-x-1"
            val u = Giris.coz(Giris.Yonetici(Ayarlar("ws://a:1", "k", "g")).davetUret("Can", simdi = 1000)) as Giris.Uye
            assertEquals(Jeton.ANA_ODA, Jeton.alan(u.jeton, "room"))
            assertFalse(Odalar.rotadaMi()); assertTrue(Odalar.rotaKurali())
        } finally { Jeton.ODA = Jeton.ANA_ODA }
    }
}
