package com.daltoncycles.interkom

import android.content.Context

/** Yoneticinin actigi odalar ve secili oda. Uye, jetonundaki odaya girer. */
object Odalar {
    private const val LISTE = "odalar"
    private const val AKTIF = "aktifOda"

    private fun k(ctx: Context) = ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE)

    /** Oda adi: kucuk harf, rakam, tire. */
    fun temizle(ad: String): String =
        ad.trim().lowercase().replace(Regex("[^a-z0-9ığüşöç]+"), "-").trim('-')
            .replace('ı', 'i').replace('ğ', 'g').replace('ü', 'u').replace('ş', 's').replace('ö', 'o').replace('ç', 'c').take(30)

    fun liste(ctx: Context): List<String> =
        listOf(Jeton.ANA_ODA) + k(ctx).getString(LISTE, "").orEmpty().split(",").filter { it.isNotBlank() && it != Jeton.ANA_ODA }

    fun ekle(ctx: Context, ad: String): String? {
        val t = temizle(ad)
        if (t.length < 2) return null
        if (t !in liste(ctx)) k(ctx).edit().putString(LISTE, (liste(ctx).drop(1) + t).joinToString(",")).apply()
        return t
    }

    fun aktif(ctx: Context): String = k(ctx).getString(AKTIF, Jeton.ANA_ODA).orEmpty().ifEmpty { Jeton.ANA_ODA }

    fun sec(ctx: Context, ad: String) {
        k(ctx).edit().putString(AKTIF, ad).apply()
        Jeton.ODA = ad
    }

    /** Herkes icin: secili oda (Geyik odasi ya da bir rota odasi). */
    fun uygula(ctx: Context, g: Giris?) {
        val a = aktif(ctx)
        Jeton.ODA = if (a == Jeton.ANA_ODA || a.startsWith("rota-") || a.startsWith("sohbet-")) a else Jeton.ANA_ODA
    }

    fun rotadaMi() = Jeton.ODA.startsWith("rota-")
    fun sohbetteMi() = Jeton.ODA.startsWith("sohbet-")

    /** Rotaya ozel ayarlarin ve lider devrinin gecerli oldugu odalar (Geyik haric). */
    fun rotaKurali() = rotadaMi() || sohbetteMi()

    /** Liderin geri yukleyecegi son rota: her sohbet odasinin kendi rotasi var, Geyik'inkiyle karismaz. */
    fun sonRotaAnahtari() = if (sohbetteMi()) "${SesServisi.SON_ROTA}_${Jeton.ODA}" else SesServisi.SON_ROTA

    fun sohbetAdiKoy(ctx: Context, oda: String, ad: String) = k(ctx).edit().putString("sohbetAdi", "$oda\t$ad").apply()
    fun sohbetAdi(ctx: Context): String =
        k(ctx).getString("sohbetAdi", "").orEmpty().takeIf { it.startsWith(Jeton.ODA + "\t") }?.substringAfter("\t") ?: "Sohbet odası"

    /** Rotanin ses odasi adi: rota-<ad>-<zaman> (sunucu: ^rota-[a-z0-9-]{1,40}$) */
    fun rotaOdasi(r: RotaBilgisi): String {
        val ad = temizle(r.ad).take(20).trim('-').ifEmpty { "yol" }
        return "rota-$ad-${(r.zaman / 1000) % 1_000_000}"
    }

    fun gec(ctx: Context, oda: String) {
        k(ctx).edit().putString(AKTIF, oda).apply()
        Jeton.ODA = oda
    }

    // ---- Oda sifresi (telefonda kontrol edilir) ----
    fun hash(oda: String, sifre: String): String =
        java.security.MessageDigest.getInstance("SHA-256").digest("$oda:${sifre.trim()}".toByteArray())
            .joinToString("") { "%02x".format(it) }.take(20)

    fun sifreKoy(ctx: Context, oda: String, hash: String) = k(ctx).edit().putString("odaSifre_$oda", hash).apply()
    fun sifre(ctx: Context, oda: String): String = k(ctx).getString("odaSifre_$oda", "").orEmpty()

    // ---- Uyenin girdigi odalar: oda -> kalici kod ----
    fun uyeKaydet(ctx: Context, oda: String, kod: String) {
        val m = uyeListe(ctx).toMutableMap(); m[oda] = kod
        k(ctx).edit().putString("uyeOdalar", m.entries.joinToString("\n") { it.key + "\t" + it.value }).apply()
    }

    fun uyeListe(ctx: Context): Map<String, String> =
        k(ctx).getString("uyeOdalar", "").orEmpty().lines().filter { it.contains("\t") }
            .associate { it.substringBefore("\t") to it.substringAfter("\t") }
}
