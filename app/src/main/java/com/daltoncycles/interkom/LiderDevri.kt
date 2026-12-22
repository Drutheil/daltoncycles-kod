package com.daltoncycles.interkom

/**
 * Rota lideri odadan cikip sureMs boyunca donmezse liderlik kendiliginden gecer (sadece rota odasinda).
 * Oda bilgisini sadece yonetici/yetkili telefonu yazabilir; birden cok telefon ayni anda yazmasin diye
 * her biri sirasina gore biraz daha bekler. Hesap saf: ag yok, test edilebilir.
 */
class LiderDevri(private val sureMs: Long) {
    private var yokBaslangic = 0L
    private var bakilan = ""

    /** true: lider yeterince uzun suredir yok, devret. bagli=false iken sayac sifirlanir (kopan benim, lider degil). */
    fun bak(rota: String, bagli: Boolean, liderVar: Boolean, sira: Int, t: Long): Boolean {
        if (!bagli || liderVar || rota != bakilan) {
            bakilan = rota
            yokBaslangic = if (bagli && !liderVar) t else 0L
            return false
        }
        if (yokBaslangic == 0L) yokBaslangic = t
        return t - yokBaslangic >= sureMs + sira * SIRA_MS
    }

    companion object {
        const val SIRA_MS = 10_000L

        fun liderVar(kisiler: List<Kisi>, r: RotaBilgisi) =
            kisiler.any { it.ad == r.liderAd || (r.lider.isNotEmpty() && it.kimlik == r.lider) }

        /** Oda bilgisini yazabilenler: once yonetici, sonra yetkililer. Her telefonda ayni sira cikar. */
        fun yetkililer(kisiler: List<Kisi>) =
            kisiler.filter { it.yonetici || it.yetkili }.sortedWith(compareBy({ !it.yonetici }, { it.kimlik }))

        /** Yeni lider: siradaki ilk yetkili SURUCU. Yolcu ya da rolu bilinmeyen lider olmaz. */
        fun aday(kisiler: List<Kisi>, yolcuMu: (Kisi) -> Boolean?): Kisi? =
            yetkililer(kisiler).firstOrNull { yolcuMu(it) == false }
    }
}
