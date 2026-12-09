package com.daltoncycles.interkom

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HavaHizTest {
    private fun json(yagis: List<Double>, ruzgar: List<Double>, gorus: List<Double>, sic: List<Double>): String {
        val saatler = (0 until yagis.size).map { "\"2026-12-09T%02d:%02d\"".format(21 + (it * 15) / 60, (it * 15) % 60) }
        return """{"utc_offset_seconds":10800,"minutely_15":{"time":[${saatler.joinToString(",")}],
            "precipitation":[${yagis.joinToString(",")}],"wind_gusts_10m":[${ruzgar.joinToString(",")}],
            "visibility":[${gorus.joinToString(",")}],"temperature_2m":[${sic.joinToString(",")}]}}"""
    }

    // 2026-12-09 21:00 Istanbul = 18:00 UTC
    private val simdi = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply { set(2026, 11, 9, 18, 0, 0); set(java.util.Calendar.MILLISECOND, 0) }.timeInMillis

    @Test fun yagmurYaklasiyor() {
        val d = Hava.ayristir(json(listOf(0.0, 0.0, 0.5, 1.0, 0.0), List(5) { 20.0 }, List(5) { 20000.0 }, List(5) { 12.0 }), simdi)
        assertEquals(5, d.size)
        assertEquals(30, d[2].dk)
        val u = Hava.uyarilar(d)
        assertEquals(1, u.size)
        assertEquals("Yaklaşık 30 dakika sonra yağmur bekleniyor", u[0].metin)
    }

    @Test fun ruzgarSisBuz() {
        val d = Hava.ayristir(json(List(5) { 0.0 }, listOf(30.0, 62.4, 40.0, 30.0, 30.0), listOf(5000.0, 640.0, 3000.0, 9000.0, 9000.0), listOf(4.0, 2.4, 3.0, 5.0, 5.0)), simdi)
        val u = Hava.uyarilar(d).map { it.metin }
        assertTrue(u.toString(), u.contains("Kuvvetli rüzgar, saatte 62 kilometreye varan ani rüzgar"))
        assertTrue(u.toString(), u.contains("Sis var, görüş 650 metre"))
        assertTrue(u.toString(), u.contains("Hava 2 derece, buzlanmaya dikkat"))
        assertTrue(Hava.uyarilar(Hava.ayristir(json(List(5) { 0.0 }, List(5) { 10.0 }, List(5) { 20000.0 }, List(5) { 15.0 }), simdi)).isEmpty())
        assertTrue(Hava.uyarilar(Hava.ayristir("bozuk")).isEmpty())
    }

    @Test fun hizSiniri() {
        assertEquals(50, HizSiniri.deger("50"))
        assertEquals(48, HizSiniri.deger("30 mph"))
        assertEquals(50, HizSiniri.deger("TR:urban"))
        assertNull(HizSiniri.deger("none"))
        assertEquals(82, HizSiniri.ayristir("""{"elements":[{"tags":{"maxspeed":"50"}},{"tags":{"maxspeed":"82"}},{"tags":{"highway":"primary"}}]}"""))
        assertNull(HizSiniri.ayristir("""{"elements":[{"tags":{"highway":"primary"}}]}"""))
        assertTrue(HizSiniri.adres(Nokta(41.0, 29.0)).startsWith("https://overpass-api.de/api/interpreter?data="))
    }

    @Test fun hizAsimi() {
        val k = HizSiniri.Kontrol()
        assertNull(k.bak(56f, 50, 0))      // 50*1.1+3 = 58 altinda
        assertNull(k.bak(65f, 50, 1000))   // asim basladi
        assertNull(k.bak(65f, 50, 3000))
        assertEquals("Hız sınırı 50", k.bak(66f, 50, 4100))
        assertNull(k.bak(66f, 50, 30_000)) // dakika dolmadan tekrar yok
        assertEquals("Hız sınırı 50", k.bak(66f, 50, 65_000))
        assertNull(k.bak(40f, 50, 66_000))
        assertNull(k.bak(99f, null, 70_000))
    }
}
