package com.daltoncycles.interkom

import android.content.Context

/** Telefondaki haritalarin yonu: ileri modu (gidilen yon ustte) ya da kuzey modu. Ana ekran ve buyuk harita ortak. */
object HaritaYonu {
    private fun k(ctx: Context) = ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE)

    fun kuzeyMi(ctx: Context) = k(ctx).getBoolean("telefonKuzey", false)

    /** Modu degistirir, yeni modun kisa aciklamasini doner. */
    fun degistir(ctx: Context): String {
        val kuzey = !kuzeyMi(ctx)
        k(ctx).edit().putBoolean("telefonKuzey", kuzey).apply()
        return if (kuzey) "Kuzey hep üstte" else "Gittiğin yön hep üstte"
    }

    fun ikon(ctx: Context) = if (kuzeyMi(ctx)) R.drawable.i_kuzey else R.drawable.i_ileri

    /** Son gidis yonu; durunca degismez. Hic hareket edilmediyse kuzey. */
    fun gidis(): Float = KonumTakip.yon ?: 0f
    fun kamera(ctx: Context): Float = if (kuzeyMi(ctx)) 0f else gidis()
    fun egim(ctx: Context): Float = if (kuzeyMi(ctx)) 0f else 45f
}
