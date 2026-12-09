package com.daltoncycles.interkom

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RotaTest {
    // Kullanicinin gonderdigi gercek Yandex Navi linki
    private val YANDEX = "https://yandex.com.tr/navi?rtext=41.008015%2C28.941152~41.025921%2C29.013796~41.042681%2C29.040028~41.045647%2C29.034278~41.105070%2C29.073805~41.162187%2C29.084804&rtt=auto&ruri=~~~~~"

    @Test fun yandexLinki() {
        val y = Rota.linktenYerler(YANDEX)
        assertEquals(6, y.size)
        assertEquals(Nokta(41.008015, 28.941152), y[0].nokta)
        assertEquals(Nokta(41.162187, 29.084804), y[5].nokta)
    }

    @Test fun googleLinkleri() {
        val a = Rota.linktenYerler("https://www.google.com/maps/dir/41.0082,28.9784/41.0369,28.9850/41.1,29.05/@41.05,29.0,12z/data=!4m2!4m1!3e0")
        assertEquals(3, a.size)
        assertEquals(Nokta(41.1, 29.05), a[2].nokta)
        val b = Rota.linktenYerler("https://www.google.com/maps/dir/?api=1&origin=41.0,29.0&destination=41.2,29.1&waypoints=41.1,29.05|41.15,29.08")
        assertEquals(4, b.size)
        assertEquals(Nokta(41.2, 29.1), b[3].nokta)
        val c = Rota.linktenYerler("https://www.google.com/maps/dir/Kad%C4%B1k%C3%B6y/Be%C5%9Fikta%C5%9F/@41.0,29.0,12z")
        assertEquals(2, c.size)
        assertNull(c[0].nokta)
        assertEquals("Kadıköy", c[0].ad)
        assertTrue(Rota.linktenYerler("merhaba").isEmpty())
    }

    @Test fun polylineBilinenOrnek() {
        // Google'in belgelerindeki ornek
        val n = listOf(Nokta(38.5, -120.2), Nokta(40.7, -120.95), Nokta(43.252, -126.453))
        assertEquals("_p~iF~ps|U_ulLnnqC_mqNvxq`@", Rota.kodla(n))
        assertEquals(n, Rota.coz5("_p~iF~ps|U_ulLnnqC_mqNvxq`@"))
    }

    @Test fun sadelestirmeSekliKorur() {
        val duz = (0..100).map { Nokta(41.0 + it * 0.0001, 29.0) } // 1,1 km duz yol
        val s = Rota.sadelestir(duz)
        assertEquals(2, s.size)
        val kose = (0..50).map { Nokta(41.0 + it * 0.0001, 29.0) } + (1..50).map { Nokta(41.005, 29.0 + it * 0.0001) }
        assertEquals(3, Rota.sadelestir(kose).size)
    }

    @Test fun sonrakiDurakVeMesafe() {
        val cizgi = (0..200).map { Nokta(41.0 + it * 0.0001, 29.0) } // ~2,2 km kuzeye
        val r = RotaBilgisi("Deneme", listOf(cizgi[0], cizgi[100], cizgi[200]), listOf("", "Benzinlik", ""), cizgi, "x", "Emre", 1)
        val sd = Rota.sonrakiDurak(r, Nokta(41.0021, 29.0))!!
        assertEquals(1, sd.sira)
        assertEquals("Benzinlik", sd.ad)
        assertTrue(sd.rotadan)
        assertEquals(890.0, sd.metre, 40.0)
        val son = Rota.sonrakiDurak(r, Nokta(41.015, 29.0))!!
        assertEquals("Varış", son.ad)
        assertEquals("1,1 km", Rota.mesafeMetni(1120.0))
        assertEquals("350 m", Rota.mesafeMetni(347.0))
    }

    @Test fun odaBilgisiGidipGelir() {
        val cizgi = listOf(Nokta(41.0, 29.0), Nokta(41.01, 29.01), Nokta(41.02, 29.0))
        val r = RotaBilgisi("Şile", listOf(cizgi[0], cizgi[2]), listOf("", "Şile"), cizgi, "y-1", "Emre", 123)
        val j = Rota.jsonla(r)
        assertTrue("oda bilgisi cok buyuk", j.length < 60_000)
        assertEquals(r, Rota.jsondan(j))
        assertNull(Rota.jsondan(""))
        assertNull(Rota.jsondan("bozuk"))
        assertNotNull(Rota.jsondan(j))
    }
}
