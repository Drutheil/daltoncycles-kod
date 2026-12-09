package com.daltoncycles.interkom

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RotaDefteriTest {
    private fun rota(ad: String, lat: Double) = RotaBilgisi(
        ad, listOf(Nokta(lat, 29.0), Nokta(lat + 0.1, 29.1)), listOf("A", "B"),
        listOf(Nokta(lat, 29.0), Nokta(lat + 0.1, 29.1)), "u-1", "Emre", 1000,
    )

    @Test fun ekleFavoriSil() {
        val d = RotaDefteri()
        d.ekle(rota("Şile", 41.0), 1)
        d.ekle(rota("Kilyos", 41.2), 2)
        assertEquals(listOf("Kilyos", "Şile"), d.gecmis().map { it.rota.ad })
        // Ayni duraklar baska adla gelirse tek kayit kalir, basa gecer
        d.ekle(rota("Şile turu", 41.0), 3)
        assertEquals(listOf("Şile turu", "Kilyos"), d.gecmis().map { it.rota.ad })
        val k = d.gecmis()[1].anahtar
        d.favori(k, true)
        assertEquals(listOf("Kilyos"), d.favoriler().map { it.rota.ad })
        assertEquals(listOf("Şile turu"), d.gecmis().map { it.rota.ad })
        // Kayit ve geri okuma
        val g = RotaDefteri(d.jsonla())
        assertEquals(2, g.boyut)
        assertEquals("Kilyos", g.favoriler().single().rota.ad)
        assertEquals(2, g.favoriler().single().rota.duraklar.size)
        // Favori tekrar kullanilinca favori kalir
        g.ekle(rota("Kilyos", 41.2), 9)
        assertTrue(g.favoriler().single().son == 9L)
        g.sil(k)
        assertEquals(1, g.boyut)
        assertEquals(0, RotaDefteri("bozuk").boyut)
    }

    @Test fun gecmisOtuzlaSinirli() {
        val d = RotaDefteri()
        d.ekle(rota("Favori", 39.0), 0)
        d.favori(d.gecmis()[0].anahtar, true)
        for (i in 1..40) d.ekle(rota("R$i", 40.0 + i * 0.01), i.toLong())
        assertEquals(30, d.gecmis().size)
        assertEquals("R40", d.gecmis().first().rota.ad)
        assertEquals(1, d.favoriler().size)
    }
}
