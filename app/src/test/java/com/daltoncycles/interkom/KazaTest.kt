package com.daltoncycles.interkom

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class KazaTest {
    /** Saniye saniye senaryo: hizlar (km/s) ve darbe ani. */
    private fun calistir(hizlar: List<Float?>, darbeSn: Int, g: Float = 6f): Boolean {
        val k = KazaDedektoru()
        var kaza = false
        for ((sn, h) in hizlar.withIndex()) {
            val t = sn * 1000L
            if (h != null) k.hiz(h, t)
            // telefonun normal titremesi
            k.ivme(1.3f, t + 100)
            if (sn == darbeSn) k.ivme(g, t + 500)
            if (k.kontrol(t + 900)) kaza = true
        }
        return kaza
    }

    @Test fun hizliGiderkenDarbeVeDurmaKazadir() {
        val h = List(10) { 60f } + List(30) { 0f }
        assertTrue(calistir(h, 10))
    }

    @Test fun darbedenSonraGpsSusarsaYineKazadir() {
        val h: List<Float?> = List(10) { 60f } + List(30) { null }
        assertTrue(calistir(h, 10))
    }

    @Test fun cukurAmaYolaDevamKazaDegildir() {
        val h = List(40) { 55f }
        assertFalse(calistir(h, 10))
    }

    @Test fun darbedenSonraYavaslayipDevamKazaDegildir() {
        val h = List(10) { 60f } + List(5) { 10f } + List(25) { 40f }
        assertFalse(calistir(h, 10))
    }

    @Test fun durukenTelefonDuserseKazaDegildir() {
        val h = List(40) { 0f }
        assertFalse(calistir(h, 10))
    }

    @Test fun hafifSarsintiKazaDegildir() {
        val h = List(10) { 60f } + List(30) { 0f }
        assertFalse(calistir(h, 10, g = 3f))
    }

    @Test fun trafikteDurmakKazaDegildir() {
        val h = List(10) { 60f } + List(30) { 0f }
        assertFalse(calistir(h, -1))
    }

    @Test fun mesajlar() {
        val s = KazaMesaji.sms("Emre", Nokta(41.0123456, 29.0))
        assertTrue(s, s.contains("Emre") && s.contains("https://maps.google.com/?q=41.012346,29.000000"))
        assertTrue(KazaMesaji.json("Emre", null).contains("\"t\":\"kaza\""))
    }

    @Test fun yavasGiderkenDarbeKazaDegildir() {
        // 25 km/s: motorda dusuk hiz, varsayilan esik 40
        val h = List(10) { 25f } + List(30) { 0f }
        assertFalse(calistir(h, 10))
    }

    @Test fun numaraVeMesaj() {
        org.junit.Assert.assertEquals("05321234567", KazaMesaji.numara(" 0532 123 45 67 "))
        org.junit.Assert.assertEquals("+905321234567", KazaMesaji.numara("+90 (532) 123-45-67"))
        org.junit.Assert.assertEquals(null, KazaMesaji.numara(""))
        org.junit.Assert.assertEquals(null, KazaMesaji.numara("12"))
        val m = KazaMesaji.sms("Emre", Nokta(41.0, 29.0), "http://x/kayit/abc")
        assertTrue(m.contains("Emre") && m.contains("maps.google.com/?q=41.000000,29.000000") && m.contains("http://x/kayit/abc"))
        assertTrue(KazaMesaji.sms("Emre", null).contains("Konum alınamadı"))
        assertTrue(KazaMesaji.sms("Emre", null, null, true).startsWith("PROVA"))
        assertTrue(!m.startsWith("PROVA"))
        assertTrue(KazaMesaji.json("Emre", null, null, true).contains("\"p\":1"))
        assertTrue(!KazaMesaji.json("Emre", null).contains("\"p\""))
        val w = KazaKaydi.wav(ShortArray(16000))
        org.junit.Assert.assertEquals(44 + 32000, w.size)
        org.junit.Assert.assertEquals("RIFF", String(w, 0, 4))
    }
}
