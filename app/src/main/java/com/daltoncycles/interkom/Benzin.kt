package com.daltoncycles.interkom

import android.content.Context
import android.location.Location
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Benzin takibi: "benzin aldım" dendiginden beri GPS ile gidilen yolu sayar.
 * Kalan = deponun kac km gittigi (kullanici yazar) - gidilen.
 */
object Benzin {
    const val ACIK = "benzinAcik"
    const val DEPO_KM = "benzinDepoKm"
    const val GRUBA = "benzinGruba"
    private const val GIDILEN = "benzinGidilenM"
    private const val UYARI = "benzinUyari"

    /** Ekran yenilensin diye: her degisiklikte artar. */
    val degisti = MutableStateFlow(0L)
    private var onceki: Location? = null

    private fun k(ctx: Context) = ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE)
    fun acik(ctx: Context) = k(ctx).getBoolean(ACIK, false)
    fun depoKm(ctx: Context) = k(ctx).getInt(DEPO_KM, 200)
    fun kalanKm(ctx: Context) = (depoKm(ctx) - k(ctx).getFloat(GIDILEN, 0f) / 1000f).toInt().coerceAtLeast(0)

    fun dolduruldu(ctx: Context) {
        k(ctx).edit().putFloat(GIDILEN, 0f).putInt(UYARI, 0).apply()
        degisti.value++
    }

    /** Her GPS konumunda. Dururken oynayan konum ve uzun kopukluklar sayilmaz. */
    fun konum(ctx: Context, l: Location) {
        if (l.hasAccuracy() && l.accuracy > 40f) return
        val o = onceki
        if (o == null) { onceki = l; return }
        val m = o.distanceTo(l)
        val sn = (l.elapsedRealtimeNanos - o.elapsedRealtimeNanos) / 1e9
        if (m < 15f) return
        onceki = l
        if (Rol.yolcuMu(ctx)) return
        // 2 dakikadan uzun bosluk ya da imkansiz hiz: sayma
        if (sn <= 0 || sn > 120 || m / sn > 70) return
        val hiz = if (l.hasSpeed() && l.speed < 70f) l.speed * 3.6f else (m / sn * 3.6).toFloat()
        Motorum.yol(ctx, m, (sn * 1000).toLong(), hiz)
        if (acik(ctx)) yolEkle(ctx, m)
    }

    fun yolEkle(ctx: Context, metre: Float) {
        k(ctx).edit().putFloat(GIDILEN, k(ctx).getFloat(GIDILEN, 0f) + metre).apply()
        degisti.value++
    }

    /** "Azaliyor" siniri: deponun %15'i, en az 30 km. */
    fun sinirKm(depo: Int) = maxOf(30, depo * 15 / 100)

    /** Yeni bir uyari gerekiyorsa seviyesi: 1 = azaliyor, 2 = bitmek uzere. Her seviye bir kez. */
    fun yeniUyari(ctx: Context): Int {
        if (!acik(ctx) || Rol.yolcuMu(ctx)) return 0
        val kalan = kalanKm(ctx)
        val seviye = if (kalan <= 10) 2 else if (kalan <= sinirKm(depoKm(ctx))) 1 else 0
        if (seviye <= k(ctx).getInt(UYARI, 0)) return 0
        k(ctx).edit().putInt(UYARI, seviye).apply()
        return seviye
    }
}
