package com.daltoncycles.interkom

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Rota denemesi: SADECE bu telefonda, rota uzerinde sahte motorcular surer. Hizlari degisir, biri geride
 * kalir sonra yetisir, ara sira hizli mesaj atarlar. Gruba hicbir sey gonderilmez.
 */
object RotaDeneme {
    val calisiyor = MutableStateFlow(false)
    /** Kisi seridinde gosterilecek sahte kisiler. */
    val kisiler = MutableStateFlow<List<Kisi>>(emptyList())
    private var is_: Job? = null
    private const val ON_EK = "sim-"

    private class Surucu(val ad: String, var metre: Double, var hiz: Double, val huy: Double)

    /** Cizgi uzerinde bastan metre kadar ilerideki nokta. */
    fun noktaAt(cizgi: List<Nokta>, metre: Double): Nokta {
        if (cizgi.size < 2) return cizgi.firstOrNull() ?: Nokta(0.0, 0.0)
        var kalan = metre.coerceAtLeast(0.0)
        for (i in 0 until cizgi.size - 1) {
            val a = cizgi[i]; val b = cizgi[i + 1]
            val d = Rota.mesafe(a, b)
            if (kalan <= d && d > 0) {
                val t = kalan / d
                return Nokta(a.lat + (b.lat - a.lat) * t, a.lon + (b.lon - a.lon) * t)
            }
            kalan -= d
        }
        return cizgi.last()
    }

    /** Rota yoksa bulundugun yerin cevresinde ~8 km'lik bir dongu. */
    fun ornekRota(merkez: Nokta): List<Nokta> = (0..36).map { i ->
        val a = Math.toRadians(i * 10.0)
        val r = 0.012 + 0.004 * sin(3 * a)
        Nokta(merkez.lat + r * cos(a), merkez.lon + r * 1.3 * sin(a))
    }

    fun baslat(kapsam: CoroutineScope, sureDk: Int = 4) {
        dur()
        val r = SesServisi.rota.value
        val cizgi = r?.cizgi?.takeIf { it.size >= 2 } ?: ornekRota(KonumTakip.benim.value ?: Nokta(41.17, 29.05))
        val toplam = Rota.uzunluk(cizgi)
        val suruculer = listOf(
            Surucu("Ahmet", 600.0, 70.0, 1.0),
            Surucu("Murat", 350.0, 65.0, 0.8),
            Surucu("Veli", 150.0, 60.0, 0.55), // geride kalacak
            Surucu("Can", 0.0, 62.0, 0.9),
        )
        calisiyor.value = true
        SesServisi.gelenMesaj.value = GelenMesaj("Deneme", "Rota denemesi başladı (sadece sende)", System.currentTimeMillis())
        is_ = kapsam.launch {
            val bas = System.currentTimeMillis()
            var sonMesaj = bas
            var gerideSoylendi = false
            var konusan = -1
            try {
                while (System.currentTimeMillis() - bas < sureDk * 60_000L) {
                    val gecen = (System.currentTimeMillis() - bas) / 1000.0
                    for ((i, s) in suruculer.withIndex()) {
                        // Hiz: huya gore dalgali; Veli ikinci dakikada yavaslar, sonra yetisir
                        var hedef = 55 + 35 * s.huy + 12 * sin(gecen / (9.0 + i * 3))
                        if (s.ad == "Veli") hedef = if (gecen in 50.0..130.0) 25.0 else if (gecen > 130) 95.0 else hedef
                        s.hiz += (hedef - s.hiz) * 0.15 + Random.nextDouble(-2.0, 2.0)
                        s.metre = (s.metre + s.hiz / 3.6) % toplam
                    }
                    val simdi = System.currentTimeMillis()
                    val eski = SesServisi.konumlar.value.filterKeys { !it.startsWith(ON_EK) }
                    SesServisi.konumlar.value = eski + suruculer.associate { s ->
                        (ON_EK + s.ad) to Konum("🏍 " + s.ad, noktaAt(cizgi, s.metre), s.hiz.toFloat(), simdi)
                    }
                    if (Random.nextInt(6) == 0) konusan = if (Random.nextBoolean()) -1 else Random.nextInt(suruculer.size)
                    kisiler.value = suruculer.mapIndexed { i, s -> Kisi("🏍 " + s.ad, i == konusan, false, ON_EK + s.ad) }
                    val veli = suruculer[2]; val ahmet = suruculer[0]
                    val ara = (ahmet.metre - veli.metre + toplam) % toplam
                    if (!gerideSoylendi && ara > 1500) {
                        gerideSoylendi = true
                        SesServisi.gelenMesaj.value = GelenMesaj("🏍 Veli", "Liderden ${Rota.mesafeMetni(ara)} geride kaldı", simdi)
                    } else if (gerideSoylendi && ara < 500) {
                        gerideSoylendi = false
                        SesServisi.gelenMesaj.value = GelenMesaj("🏍 Veli", "Gruba yetişti", simdi)
                    }
                    if (simdi - sonMesaj > Random.nextLong(18_000, 35_000)) {
                        sonMesaj = simdi
                        val kim = suruculer.random()
                        SesServisi.gelenMesaj.value = GelenMesaj("🏍 " + kim.ad, HizliMesaj.liste.random(), simdi)
                    }
                    delay(1000)
                }
            } finally {
                temizle()
            }
        }
    }

    fun dur() {
        is_?.cancel(); is_ = null
        temizle()
    }

    private fun temizle() {
        if (!calisiyor.value && kisiler.value.isEmpty()) return
        SesServisi.konumlar.value = SesServisi.konumlar.value.filterKeys { !it.startsWith(ON_EK) }
        kisiler.value = emptyList()
        calisiyor.value = false
    }
}
