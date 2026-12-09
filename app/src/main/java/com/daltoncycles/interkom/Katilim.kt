package com.daltoncycles.interkom

/** Odaya kim girdi, kim cikti: eski ve yeni listeyi (kimlik -> ad) karsilastirir. */
object Katilim {
    data class Fark(val girenler: List<String>, val cikanlar: List<String>)

    fun fark(onceki: Map<String, String>, simdi: Map<String, String>) = Fark(
        girenler = simdi.filterKeys { it !in onceki }.values.toList(),
        cikanlar = onceki.filterKeys { it !in simdi }.values.toList(),
    )
}
