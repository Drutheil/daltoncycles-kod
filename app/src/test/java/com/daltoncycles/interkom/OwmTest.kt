package com.daltoncycles.interkom

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OwmTest {
    private val t0 = 1_765_000_000L
    private fun json(yagmurDk: Int?, gust: Double = 5.0, uyari: Boolean = false): String {
        val dk = (0 until 60).joinToString(",") { i -> """{"dt":${t0 + i * 60},"precipitation":${if (yagmurDk != null && i >= yagmurDk) 3.0 else 0.0}}""" }
        val saat = (0 until 3).joinToString(",") { i -> """{"dt":${t0 + i * 3600},"temp":14,"visibility":10000,"wind_speed":4,"wind_gust":$gust}""" }
        val al = if (uyari) ""","alerts":[{"sender_name":"MGM","event":"Kuvvetli yağış","start":$t0,"end":${t0 + 7200}}]""" else ""
        return """{"current":{"dt":$t0,"temp":15,"visibility":10000,"wind_speed":3,"wind_gust":4},"minutely":[$dk],"hourly":[$saat]$al}"""
    }

    @Test fun kuruHavadaUyariYok() {
        val d = Owm.ayristir(json(null), t0 * 1000)
        assertEquals(5, d.size)
        assertTrue(Hava.uyarilar(d).isEmpty())
    }

    @Test fun yaklasanYagmur() {
        val u = Hava.uyarilar(Owm.ayristir(json(20), t0 * 1000))
        assertTrue(u.toString(), u.any { it.kisa.contains("dk sonra yağmur") })
    }

    @Test fun simdiYagmurVeRuzgar() {
        val u = Hava.uyarilar(Owm.ayristir(json(0, gust = 16.0), t0 * 1000))
        assertTrue(u.any { it.kisa == "Yağmur" })
        assertTrue(u.toString(), u.any { it.tur == "ruzgar" })
    }

    @Test fun resmiUyari() {
        val u = Owm.resmiUyarilar(json(null, uyari = true), t0 * 1000)
        assertEquals("⚠ Kuvvetli yağış", u.single().kisa)
        assertTrue(Owm.resmiUyarilar(json(null, uyari = true), (t0 + 9000) * 1000).isEmpty())
    }

    @Test fun bozukVeri() {
        assertTrue(Owm.ayristir("{\"cod\":401}").isEmpty())
    }
}

class Owm25Test {
    private val t0 = 1_765_000_000L
    @Test fun anlikVeTahmin() {
        val anlik = """{"main":{"temp":2},"visibility":800,"wind":{"speed":5,"gust":16},"rain":{"1h":2.0},"dt":$t0}"""
        val tahmin = """{"list":[{"dt":${t0 + 3600},"main":{"temp":1},"wind":{"speed":3},"pop":0.9,"rain":{"3h":6.0}}]}"""
        val d = Owm.ayristir25(anlik, tahmin, t0 * 1000)
        org.junit.Assert.assertEquals(2, d.size)
        val u = Hava.uyarilar(d).map { it.tur }
        org.junit.Assert.assertTrue(u.toString(), u.containsAll(listOf("yagmur", "ruzgar", "sis", "buz")))
    }
    @Test fun kuruHava() {
        val anlik = """{"main":{"temp":15},"visibility":10000,"wind":{"speed":3}}"""
        org.junit.Assert.assertTrue(Hava.uyarilar(Owm.ayristir25(anlik, null)).isEmpty())
    }
    @Test fun hata() { org.junit.Assert.assertTrue(Owm.ayristir25("""{"cod":401}""", null).isEmpty()) }
}

class HavaOzetTest {
    @Test fun ozet() {
        org.junit.Assert.assertEquals("🌤 14° · rüzgâr 22 km/s", Hava.ozet(Hava.Dilim(0, 0.0, 22.2, 10000.0, 14.2)))
        org.junit.Assert.assertEquals("🌧 9° · rüzgâr 10 km/s · yağış", Hava.ozet(Hava.Dilim(0, 0.5, 10.0, null, 9.0)))
    }
}
