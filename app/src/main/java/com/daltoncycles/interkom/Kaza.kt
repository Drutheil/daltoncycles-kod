package com.daltoncycles.interkom

/**
 * Kaza algilama: hizli giderken sert bir darbe, ardindan durma.
 * - Darbe: ivme >= esikG (yercekimi dahil toplam, g cinsinden)
 * - Darbeden once son 10 saniyede en az minHiz km/s gidilmis olmali (park halinde telefon dusmesi sayilmaz)
 * - Darbeden sonra durmaSn boyunca hiz durmaHizi'nin altinda kalmali ya da GPS hic hiz vermemeli
 *   (cukura girip devam etmek, telefonun titremesi sayilmaz)
 */
class KazaDedektoru(
    private val esikG: Float = 4.5f,
    /** Motorda 20 km/s cok dusuk (park, yuruyerek itme); varsayilan 40, ayarlardan degisir. */
    var minHiz: Float = 40f,
    private val durmaHizi: Float = 8f,
    private val durmaMs: Long = 20_000,
) {
    private var sonHizliZaman = Long.MIN_VALUE / 2
    private var darbe: Long? = null
    private var enYuksek = 0f

    /** Toplam ivme (g). Darbe supheli ise true. */
    fun ivme(g: Float, t: Long): Boolean {
        if (g < esikG) return false
        if (t - sonHizliZaman > 10_000) return false
        if (darbe == null) {
            darbe = t
            enYuksek = g
            return true
        }
        if (g > enYuksek) enYuksek = g
        return false
    }

    /** GPS hizi (km/s). */
    fun hiz(kmh: Float, t: Long) {
        if (kmh >= minHiz) sonHizliZaman = t
        val d = darbe ?: return
        // Darbeden 3 sn sonra hala gidiyorsa kaza degil (cukur, kasis, dusen telefon degil)
        if (t - d > 3000 && kmh > durmaHizi * 1.8f) darbe = null
    }

    /** Kaza kesinlesti mi? Kesinlesince sifirlanir. */
    fun kontrol(t: Long): Boolean {
        val d = darbe ?: return false
        if (t - d < durmaMs) return false
        darbe = null
        return true
    }

    val supheli get() = darbe != null
    val darbeG get() = enYuksek
}

object KazaMesaji {
    fun harita(lat: Double, lon: Double) = "https://maps.google.com/?q=%.6f,%.6f".format(java.util.Locale.US, lat, lon)

    const val PROVA_ON = "PROVA - GERÇEK DEĞİL, ENDİŞELENME. "

    fun sms(ad: String, n: Nokta?, kayit: String? = null, prova: Boolean = false) =
        (if (prova) PROVA_ON else "") + "DALTONCYCLES ACİL DURUM: $ad motorla kaza yapmış olabilir. Telefonu sert bir darbe ve ardından durma algıladı, 30 saniyede iptal edilmedi.\n" +
            (if (n != null) "Konum: ${harita(n.lat, n.lon)}\n" else "Konum alınamadı.\n") +
            (if (kayit != null) "Ses kaydı (15 sn): $kayit\n" else "") +
            "Lütfen hemen ara, ulaşamazsan 112'ye haber ver."

    fun deneme(ad: String) =
        "Daltoncycles deneme mesajı: $ad seni motor kazası uyarısı için acil kişi olarak ekledi. Kaza olursa konumu ve ses kaydıyla bu numaradan haber gelecek."

    fun iyiSms(ad: String, prova: Boolean = false) =
        if (prova) "Daltoncycles: $ad kaza provasını bitirdi. Her şey yolunda." else "Daltoncycles: $ad iyi olduğunu bildirdi, yanlış alarm."

    /** 0532 123 45 67 / +90 532 ... -> 05321234567 biciminde temiz numara (bossa null). */
    fun numara(s: String?): String? {
        val t = s?.trim().orEmpty()
        if (t.isEmpty()) return null
        val r = (if (t.startsWith("+")) "+" else "") + t.filter { it.isDigit() }
        return r.takeIf { it.count(Char::isDigit) >= 7 }
    }

    fun json(ad: String, n: Nokta?, kayit: String? = null, prova: Boolean = false) = org.json.JSONObject().put("t", "kaza").put("ad", ad).apply {
        if (n != null) { put("a", n.lat); put("o", n.lon) }
        if (kayit != null) put("k", kayit)
        if (prova) put("p", 1)
    }.toString()

    fun yardim(ad: String, n: Nokta?) = org.json.JSONObject().put("t", "yardim").put("ad", ad).apply {
        if (n != null) { put("a", n.lat); put("o", n.lon) }
    }.toString()

    fun iyi(ad: String, prova: Boolean = false) = org.json.JSONObject().put("t", "iyi").put("ad", ad).apply { if (prova) put("p", 1) }.toString()
}
