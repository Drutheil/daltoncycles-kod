package com.daltoncycles.interkom

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Kendi rolum (Surucu / Yolcu). Rolu degistiren TEK yer burasi.
 * Rol degisince baglantiya dokunulmaz: sadece konum yayini durur ya da baslar (SesServisi.konumIzle).
 */
object Rol {
    /** Ekranlar icin: rol degisince haber verir. */
    val yolcu = MutableStateFlow(false)

    fun yolcuMu(ctx: Context): Boolean =
        ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).getBoolean(SesServisi.YOLCU, false)

    /** true: rol gercekten degisti. */
    fun ayarla(ctx: Context, yeni: Boolean): Boolean {
        val eski = yolcuMu(ctx)
        if (eski != yeni) ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).edit().putBoolean(SesServisi.YOLCU, yeni).apply()
        yolcu.value = yeni
        return eski != yeni
    }
}

/**
 * Odadaki DIGER kisilerin rolu ve haritada gorunup gorunmeyecegi.
 * Her rol degisiminde gonderen surum numarasini artirir. Konum paketleri sirasiz ve kayipli gittigi icin,
 * "gizle"den sonra gelen eski bir konum surumunden taninir ve atilir (haritada hayalet isaret kalmaz).
 * surum 0: rol bilgisi gondermeyen eski uygulama.
 */
class RolDefteri {
    data class Kayit(val yolcu: Boolean, val gizli: Boolean, val surum: Long, val zaman: Long)

    private val kayitlar = HashMap<String, Kayit>()

    /** Kisi haritadan kalkmak istiyor (yolcu oldu ya da konumu kapali). true: isaret kaldirilsin. */
    fun gizle(kimlik: String, yolcu: Boolean, surum: Long, simdi: Long): Boolean {
        val e = kayitlar[kimlik]
        if (e != null && surum < e.surum) return false
        kayitlar[kimlik] = Kayit(yolcu, true, surum, simdi)
        return true
    }

    /** Kisi surucu ve konumunu paylasiyor. */
    fun surucu(kimlik: String, surum: Long, simdi: Long): Boolean {
        val e = kayitlar[kimlik]
        if (e != null && surum < e.surum) return false
        kayitlar[kimlik] = Kayit(false, false, surum, simdi)
        return true
    }

    /** Gelen konum haritaya islensin mi? */
    fun konumKabul(kimlik: String, surum: Long, simdi: Long): Boolean {
        val e = kayitlar[kimlik]
        if (e != null && e.gizli) {
            if (surum == 0L && e.surum == 0L) { if (simdi - e.zaman < 5000) return false }
            else if (surum <= e.surum) return false
        } else if (e != null && surum < e.surum) return false
        if (e == null || e.gizli || surum > e.surum) kayitlar[kimlik] = Kayit(false, false, surum, simdi)
        return true
    }

    fun sil(kimlikler: Collection<String>) = kimlikler.forEach { kayitlar.remove(it) }
    fun temizle() = kayitlar.clear()

    /** kimlik -> yolcu mu */
    fun roller(): Map<String, Boolean> = kayitlar.mapValues { it.value.yolcu }
}
