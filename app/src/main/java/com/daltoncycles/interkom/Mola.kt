package com.daltoncycles.interkom

/**
 * "Mola verelim" sonrasi: 30 sn hareketsiz kalinca mola verildi; mola sonrasi 20 sn hareket edince mola bitti.
 * Istekten sonra 20 dk icinde durulmazsa istek duser.
 */
class MolaTakip(private val istekZamani: Long) {
    enum class Olay { VERILDI, BITTI, DUSTU }
    var moladaBas = 0L
        private set
    private var durmaBas = 0L
    private var hareketBas = 0L

    /** hiz: km/s (bilinmiyorsa null: hareketsiz sayilmaz). Olay donerse ekrana/kaska soylenir. */
    fun guncelle(hiz: Float?, simdi: Long): Olay? {
        if (moladaBas == 0L) {
            if (simdi - istekZamani > 20 * 60_000L) return Olay.DUSTU
            if (hiz != null && hiz < 3f) {
                if (durmaBas == 0L) durmaBas = simdi
                if (simdi - durmaBas >= 30_000L) { moladaBas = simdi; return Olay.VERILDI }
            } else durmaBas = 0L
        } else {
            if (hiz != null && hiz > 15f) {
                if (hareketBas == 0L) hareketBas = simdi
                if (simdi - hareketBas >= 20_000L) return Olay.BITTI
            } else hareketBas = 0L
        }
        return null
    }

    fun sureMetni(simdi: Long): String {
        val dk = ((simdi - moladaBas) / 60_000L).toInt()
        return if (dk < 1) "1 dakikadan kısa" else "$dk dakika"
    }
}
