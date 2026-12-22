package com.daltoncycles.interkom

import org.json.JSONObject

/**
 * Odanin bilgisi (LiveKit oda metadata'si): liderin rotasi ve kalici yasak listesi.
 * Eski surumler sadece rotayi (v=1) yaziyordu; o da okunur.
 */
data class OdaBilgisi(
    val rota: RotaBilgisi? = null,
    /** kimlik -> ad */
    val yasak: Map<String, String> = emptyMap(),
    /** Yasak listesi bu bilgide var mi (yonetici yonetiyor mu). Bossa yasakli telefon kendi kaydina guvenir. */
    val yasakVar: Boolean = false,
    /** Liderin belirledigi geride kalma mesafesi (metre, 100-1000). */
    val geride: Int = 150,
    /** Yoneticinin herkese caldirdigi sesler: olay adi -> dosya ozeti. */
    val sesler: Map<String, String> = emptyMap(),
    /** Seslerin sahibi (yoneticinin adi): o girince/cikinca odadakiler onun sesini duyar. */
    val sesSahibi: String = "",
) {
    fun yaz(): String = JSONObject()
        .put("v", 2)
        .put("rota", rota?.let { JSONObject(Rota.jsonla(it)) } ?: JSONObject.NULL)
        .put("yasak", JSONObject().apply { yasak.forEach { (k, a) -> put(k, a) } })
        .put("geride", geride)
        .put("sesler", JSONObject().apply { sesler.forEach { (k, v) -> put(k, v) } })
        .put("sesSahibi", sesSahibi)
        .toString()

    companion object {
        fun coz(s: String?): OdaBilgisi {
            if (s.isNullOrBlank()) return OdaBilgisi()
            return try {
                val j = JSONObject(s)
                when (j.optInt("v")) {
                    1 -> OdaBilgisi(rota = Rota.jsondan(s))
                    2 -> {
                        val y = j.optJSONObject("yasak")
                        OdaBilgisi(
                            rota = j.optJSONObject("rota")?.let { Rota.jsondan(it.toString()) },
                            yasak = y?.keys()?.asSequence()?.associateWith { y.optString(it) }.orEmpty(),
                            yasakVar = y != null,
                            geride = j.optInt("geride", 150).coerceIn(100, 1000),
                            sesler = j.optJSONObject("sesler")?.let { s -> s.keys().asSequence().associateWith { s.optString(it) } }.orEmpty(),
                            sesSahibi = j.optString("sesSahibi"),
                        )
                    }
                    else -> OdaBilgisi()
                }
            } catch (e: Exception) {
                OdaBilgisi()
            }
        }
    }
}

/** Interkomdan ya da ekrandan tek dokunusla gonderilen hazir mesajlar. */
object HizliMesaj {
    val liste = listOf(
        "Benzin lazım",
        "Mola verelim",
        "Yolda tehlike var",
        "Beni bekleyin",
        "Yavaşlayın",
        "Polis var",
    )

    fun json(i: Int) = JSONObject().put("t", "m").put("i", i).toString()
}

/**
 * Geride kalma: liderden esik metreden fazla uzakta sure kadar kalinca GERIDE,
 * sonra geriDonus metrenin altina inince YETISTI. Sinyal yoksa (mesafe null) durum degismez.
 */
class GerideKontrol(
    var esik: Double = 1500.0,
    var geriDonus: Double = 800.0,
    private val sureMs: Long = 30_000,
) {
    enum class Olay { GERIDE, YETISTI }

    private var uzakBaslangic: Long? = null
    var geride = false
        private set

    fun guncelle(mesafe: Double?, t: Long): Olay? {
        if (mesafe == null) return null
        if (!geride) {
            if (mesafe > esik) {
                val b = uzakBaslangic ?: t.also { uzakBaslangic = it }
                if (t - b >= sureMs) {
                    geride = true
                    return Olay.GERIDE
                }
            } else {
                uzakBaslangic = null
            }
        } else if (mesafe < geriDonus) {
            geride = false
            uzakBaslangic = null
            return Olay.YETISTI
        }
        return null
    }
}

/** Oda bilgisini (rota + yasak listesi) birlikte yazar; biri degisirken digeri kaybolmaz. */
object OdaYazici {
    /** IO is parcaciginda cagrilmali. Hata metni ya da basariyla null doner. */
    fun yaz(ctx: android.content.Context, baglantiGerekli: Boolean = true, degistir: (OdaBilgisi) -> OdaBilgisi): String? {
        if (baglantiGerekli && !SesServisi.durum.value.bagli) return "önce sohbete bağlan"
        val g = Giris.kayitli(ctx) ?: return "giriş yok"
        val ad = ctx.getSharedPreferences(Giris.KAYIT, android.content.Context.MODE_PRIVATE).getString("ad", "").orEmpty()
        val jeton = when (g) {
            is Giris.Yonetici -> g.jeton(ad, "y-oda")
            is Giris.Uye -> {
                // Sunucu yetkiyi oda oda verir: o an bagli olunan odanin jetonu gerekir
                val j = SesServisi.odaJetonu ?: g.jeton
                if (Jeton.alan(j, "metadata") == Jeton.YETKILI) j else return "bu işlem için yetkin yok"
            }
        }
        val yeni = degistir(SesServisi.odaBilgisi.value).copy(yasakVar = true)
        val hata = Yonetim.odaBilgisi(Adres.etkin(ctx, g.sunucu), jeton, yeni.yaz())
        if (hata == null) SesServisi.odaBilgisi.value = yeni
        return hata
    }
}
