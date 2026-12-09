package com.daltoncycles.interkom

data class Ayarlar(val sunucu: String, val anahtar: String, val gizli: String) {
    /** Arkadaslara gonderilen tek satirlik kod. */
    fun kod() = "DC1|$sunucu|$anahtar|$gizli"

    companion object {
        /** Mesajin icinde baska yazi olsa da kodu bulur. */
        fun coz(metin: String): Ayarlar? {
            val kod = metin.split(Regex("\\s+")).firstOrNull { it.startsWith("DC1|") } ?: return null
            val p = kod.split("|")
            if (p.size != 4 || p.any { it.isEmpty() }) return null
            return Ayarlar(p[1], p[2], p[3])
        }
    }
}
