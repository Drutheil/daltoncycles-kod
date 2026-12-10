package com.daltoncycles.interkom

/**
 * Yuvarlakta gosterilecek kisa ad. Bas harfi ayni olanlar iki harfle ayrilir (Emre "EM", Erol "ER");
 * o da ayniysa siraya gore numara eklenir (Emre "E1", Emre "E2").
 */
object Kisaltma {
    private fun temiz(ad: String) = ad.filter { it.isLetter() }.uppercase()

    fun yap(ad: String, tumAdlar: Collection<String>): String {
        val t = temiz(ad)
        if (t.isEmpty()) return "?"
        val ayniBas = tumAdlar.map { temiz(it) }.filter { it.isNotEmpty() && it[0] == t[0] }
        if (ayniBas.size <= 1) return t.take(1)
        val iki = t.take(2)
        val ayniIki = ayniBas.filter { it.take(2) == iki }
        if (ayniIki.size <= 1) return iki
        val sira = tumAdlar.filter { temiz(it).take(2) == iki }.indexOf(ad).coerceAtLeast(0) + 1
        return t.take(1) + sira
    }
}
