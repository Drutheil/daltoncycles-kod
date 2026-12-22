package com.daltoncycles.interkom

import android.content.Context
import java.util.UUID

/**
 * Odaya giris bilgisi.
 * Yonetici: sunucu sifresi telefonda (DC1 kodu). Davet uretir, kisileri susturur ya da cikarir.
 * Uye: yoneticinin urettigi kisiye ozel davet (DC2 kodu). Sunucu sifresi icermez.
 */
sealed class Giris {
    abstract val sunucu: String

    data class Yonetici(val ayar: Ayarlar) : Giris() {
        override val sunucu get() = ayar.sunucu

        /** Bir arkadas icin kisiye ozel davet kodu: 12 saat gecerli, tek kullanimlik. */
        fun davetUret(ad: String, yetkili: Boolean = false, sifreOzeti: String? = null, simdi: Long = System.currentTimeMillis() / 1000): String {
            val kimlik = "u-" + UUID.randomUUID().toString().take(8)
            val jeton = Jeton.uret(
                ayar.anahtar, ayar.gizli, kimlik, ad.trim(), simdi,
                sure = DAVET_GECERLILIK, rol = if (yetkili) Jeton.YETKILI else "", davet = true,
                oda = Jeton.ANA_ODA, // davet hep gruba; baska odalara gecisi sunucu verir
            )
            return "DC2|${ayar.sunucu}|$jeton" + (sifreOzeti?.let { "|$it" } ?: "")
        }

        fun jeton(ad: String, kimlik: String, simdi: Long = System.currentTimeMillis() / 1000) =
            Jeton.uret(ayar.anahtar, ayar.gizli, kimlik, ad, simdi, rol = Jeton.YONETICI)
    }

    data class Uye(override val sunucu: String, val jeton: String) : Giris() {
        val ad: String get() = Jeton.alan(jeton, "name").orEmpty()
        /** Yonetici bu kisiye susturma ve cikarma yetkisi verdi mi? */
        val yetkili: Boolean get() = Jeton.alan(jeton, "metadata") == Jeton.YETKILI
        fun kod() = "DC2|$sunucu|$jeton"
    }

    companion object {
        const val DAVET_SURESI = 2L * 365 * 86400
        /** Kullanilmamis davet kodu bu kadar gecerli. */
        const val DAVET_GECERLILIK = 12L * 3600

        private fun gecerliSunucu(s: String) = s.startsWith("ws://") || s.startsWith("wss://")

        /** Mesajin icinde baska yazi olsa da kodu bulur. */
        fun coz(metin: String): Giris? {
            Ayarlar.coz(metin)?.let { return if (gecerliSunucu(it.sunucu)) Yonetici(it) else null }
            val kod = metin.split(Regex("\\s+")).firstOrNull { it.startsWith("DC2|") } ?: return null
            val p = kod.split("|")
            if (p.size !in 3..4 || !gecerliSunucu(p[1]) || p[2].split(".").size != 3) return null
            val uye = Uye(p[1], p[2])
            return if (uye.ad.isNotEmpty()) uye else null
        }

        /** Telefonda kayitli giris (ayarlar ekrani ve arac ekrani ayni kaydi kullanir). */
        fun kayitli(ctx: Context): Giris? {
            val k = ctx.getSharedPreferences(KAYIT, Context.MODE_PRIVATE)
            val ayar = Ayarlar(
                k.getString("sunucu", "").orEmpty().trim(),
                k.getString("anahtar", "").orEmpty().trim(),
                k.getString("gizli", "").orEmpty().trim(),
            )
            if (YoneticiGiris.acikMi(ctx) && ayar.anahtar.isNotEmpty() && ayar.gizli.isNotEmpty()) {
                coz(ayar.kod())?.let { return it }
            }
            return coz(k.getString("davet", "").orEmpty())
        }

        fun kod(g: Giris) = when (g) {
            is Yonetici -> g.ayar.kod()
            is Uye -> g.kod()
        }

        const val KAYIT = "MainActivity"
    }
}
