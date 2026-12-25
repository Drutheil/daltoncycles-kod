package com.daltoncycles.interkom

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Konum suzgeci: kaba / oynayan noktalar atiliyor, gercek hareket geciyor. */
@RunWith(AndroidJUnit4::class)
class KonumCihazTest {
    @Test
    fun suzgec() {
        val s = KonumSuzgeci()
        assertTrue("ilk nokta", s.kabul(5f, 0f, null, 1_000))
        assertFalse("kaba nokta", s.kabul(80f, 10f, 100f, 2_000))
        assertTrue("surerken", s.kabul(6f, 20f, 20f, 3_000))
        assertFalse("dururken oynama", s.kabul(6f, 0f, 4f, 4_000))
        assertTrue("yuruyerek uzaklasma", s.kabul(6f, 0.3f, 15f, 5_000))
        assertTrue("uzun sure nokta yoksa kaba da olsa al", s.kabul(80f, null, 500f, 40_000))
        assertTrue("iyi nokta geri geldi", s.kabul(5f, 0f, 2f, 41_000))
    }
}
