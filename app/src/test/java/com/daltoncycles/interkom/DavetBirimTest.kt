package com.daltoncycles.interkom

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DavetBirimTest {
    private val yon = Giris.Yonetici(Ayarlar("ws://1.2.3.4:7880", "anahtar", "COKGIZLI"))

    @Test fun davetGidipGelir() {
        val kod = yon.davetUret("Ali \"Deli\" Can", simdi = 1000)
        assertFalse(kod.contains("COKGIZLI"))
        val u = Giris.coz("Selam!\n$kod\n") as Giris.Uye
        assertEquals("Ali \"Deli\" Can", u.ad)
        assertEquals("ws://1.2.3.4:7880", u.sunucu)
    }

    @Test fun uyeYoneticiDegil() {
        val u = Giris.coz(yon.davetUret("Ali", simdi = 1000)) as Giris.Uye
        val govde = String(java.util.Base64.getUrlDecoder().decode(u.jeton.split(".")[1]))
        assertFalse(govde.contains("roomAdmin"))
        assertTrue(govde.contains("\"exp\":${1000 + Giris.DAVET_GECERLILIK}"))
        assertTrue(govde.contains("\"roomJoin\":false"))
        assertTrue(Jeton.davetMi(u.jeton))
        assertFalse(Jeton.davetMi(yon.jeton("Emre", "y-1", 1000)))
        assertEquals(1000 + Giris.DAVET_GECERLILIK, Jeton.bitis(u.jeton))
        val y = String(java.util.Base64.getUrlDecoder().decode(yon.jeton("Emre", "y-1", 1000).split(".")[1]))
        assertTrue(y.contains("\"roomAdmin\":true"))
        assertTrue(y.contains("\"roomCreate\":true"))
        val yt = Giris.coz(yon.davetUret("Veli", yetkili = true, simdi = 1000)) as Giris.Uye
        assertTrue(yt.yetkili)
        assertFalse(u.yetkili)
        assertTrue(y.contains("\"metadata\":\"yonetici\""))
    }

    @Test fun yoneticiKoduTaninir() {
        assertTrue(Giris.coz(yon.ayar.kod()) is Giris.Yonetici)
        assertNull(Giris.coz("DC2|ws://x|bozuk"))
        assertNull(Giris.coz("merhaba"))
    }

    @Test fun httpAdresi() {
        assertEquals("http://1.2.3.4:7880", Yonetim.httpAdres("ws://1.2.3.4:7880/"))
        assertEquals("https://a.b", Yonetim.httpAdres("wss://a.b"))
    }

    @Test fun sifreOzetiPythonIleAyni() {
        val t = YoneticiGiris.hex("00112233445566778899aabbccddeeff")
        val o = YoneticiGiris.hesapla("deneme", t, 1000).joinToString("") { "%02x".format(it) }
        assertEquals("4982fd133fdb945d2a99c7a856c2c80b14c64150ca07e81acba2384b16049432", o)
        assertFalse(YoneticiGiris.dogrula("Emre", "yanlis"))
        assertFalse(YoneticiGiris.dogrula("Baskasi", "yanlis"))
    }

    @Test fun kasaSifreyleAcilir() {
        // Python ile "deneme" sifresiyle kilitlenmis ornek
        val kasa = "wSsza5bUny7QyAzPc1Ae09dDQozW8iczwx6fA1DMqoAGgGJf3/UwEPXnh9HfWmuS6NIymjPgjpDW+jRfcJIIWTekinlQ25TaAILi8dADXkNui8P4rSXiSZ4dqs6gIGn9fB4zQA=="
        assertEquals(Ayarlar("ws://1.2.3.4:7880", "k", "g"), YoneticiGiris.kasaAc("deneme", kasa))
        assertNull(YoneticiGiris.kasaAc("yanlis", kasa))
        assertNull(YoneticiGiris.kasaAc("yanlis"))
    }

    @Test fun adresDosyasiOkunur() {
        assertEquals("ws://5.6.7.8:7880", Adres.ayristir("""{"adres":" ws://5.6.7.8:7880 "}"""))
        assertNull(Adres.ayristir("""{"adres":"http://kotu"}"""))
        assertNull(Adres.ayristir("bozuk"))
        assertNull(Adres.ayristir("{}"))
    }

    @Test fun kisiSayaci() {
        assertEquals(2, Yonetim.sayac("""{"participants":[{"sid":"a","identity":"x"},{"sid":"b","identity" : "y"}]}"""))
        assertEquals(0, Yonetim.sayac("{}"))
    }

    @Test fun istatistikOzeti() {
        val r = mapOf(
            "T" to ("transport" to mapOf<String, Any?>("selectedCandidatePairId" to "P")),
            "P" to ("candidate-pair" to mapOf<String, Any?>("localCandidateId" to "L", "currentRoundTripTime" to 0.0456)),
            "L" to ("local-candidate" to mapOf<String, Any?>("protocol" to "udp", "candidateType" to "srflx")),
        )
        assertEquals("UDP · 46 ms", Istatistik.ozet(r))
        val tcp = r + ("L" to ("local-candidate" to mapOf<String, Any?>("protocol" to "tcp", "candidateType" to "host")))
        assertEquals("TCP · 46 ms", Istatistik.ozet(tcp))
        assertNull(Istatistik.ozet(emptyMap()))
    }
}
