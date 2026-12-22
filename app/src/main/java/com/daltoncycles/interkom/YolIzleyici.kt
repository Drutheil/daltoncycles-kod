package com.daltoncycles.interkom

import android.content.Context
import android.util.Log
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Surerken onumuzdekileri kaskta soyler: EGM radar (EDS) noktalari, Istanbul'da IBB
 * duyurulari (kaza, yol calismasi, kapali serit) ve daha once baglantinin koptugu yerler.
 * Konum izni yoksa hicbir sey yapmaz.
 */
class YolIzleyici(private val ctx: Context, private val anons: (String) -> Unit, private val bagli: () -> Boolean) {
    private val kayit = ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE)
    private val yon = YonTakip()
    private val radarUyari = OnUyari(600.0)
    private val ibbUyari = OnUyari(3000.0, aci = 40.0)
    private val cekUyari = OnUyari(1500.0, aci = 40.0)
    private var sonRadarDeneme = 0L
    private var sonIbb = 0L
    private var sonIndeks = 0L
    private val hizKontrol = HizSiniri.Kontrol()
    private var sonHizSorgu = 0L
    private var hizSorguYeri: Nokta? = null
    private var sonHava = 0L
    private var havaYeri: Nokta? = null
    private val havaSoylendi = mutableMapOf<String, Long>()

    suspend fun calis() {
        // Ses ve konum servisleri otursun
        delay(9000)
        var konum = false
        radarlar = radarlar.ifEmpty { Radar.jsondan(dosyaOku(RADAR_DOSYA)) }
        try {
            while (true) {
                if (!konum && KonumTakip.izinVar(ctx)) konum = KonumTakip.baslat(ctx.applicationContext)
                indir()
                if (konum) bak()
                delay(1000)
            }
        } finally {
            if (konum) KonumTakip.birak()
        }
    }

    private fun bak() {
        val n = KonumTakip.benim.value ?: return
        yon.guncelle(n)
        val hiz = KonumTakip.hizKmh?.takeIf { System.currentTimeMillis() - KonumTakip.hizZamani < 6000 } ?: 0f
        if ((SesServisi.rotaAyari()?.radar ?: kayit.getBoolean(RADAR_ACIK, true)) && hiz >= 25f) {
            radarUyari.bak(n, yon.yon, radarlar)?.let { (p, m) ->
                Log.i("Daltoncycles", "radar: ${m.toInt()} m ${p.metin}")
                anons("${Yolda.okunur(m)} radar kamerası")
            }
        }
        if (kayit.getBoolean(IBB_ACIK, true) && hiz >= 15f && Yolda.istanbulda(n)) {
            ibbUyari.bak(n, yon.yon, ibbDuyurulari)?.let { (p, m) ->
                Log.i("Daltoncycles", "ibb: ${m.toInt()} m ${p.metin}")
                anons("${Yolda.okunur(m)}: ${p.metin}")
            }
        }
        if (!Rol.yolcuMu(ctx) && (SesServisi.rotaAyari()?.hiz ?: kayit.getBoolean(HIZ_ACIK, true)) && hiz >= 20f) {
            hizKontrol.bak(hiz, hizSiniri.value, System.currentTimeMillis())?.let {
                Log.i("Daltoncycles", "hız aşımı: ${hiz.toInt()} / ${hizSiniri.value}")
                anons(it)
            }
        }
        if (kayit.getBoolean(CEKMEYEN_ACIK, true) && hiz >= 20f && bagli()) {
            cekUyari.bak(n, yon.yon, cekmeyen(ctx).noktalar())?.let { (_, m) ->
                Log.i("Daltoncycles", "çekmeyen yer: ${m.toInt()} m")
                anons("${Yolda.okunur(m)} çekim zayıf, ses kesilebilir")
            }
        }
    }

    private suspend fun indir() {
        if (indirmeKapali) return
        val simdi = System.currentTimeMillis()
        val n = KonumTakip.benim.value
        // Radar listesi 3 gunde bir yenilenir; olmazsa 1 saat sonra tekrar denenir
        val sonRadar = kayit.getLong(RADAR_ZAMAN, 0)
        if ((SesServisi.rotaAyari()?.radar ?: kayit.getBoolean(RADAR_ACIK, true)) && simdi - sonRadar > 3 * 86400_000L && simdi - sonRadarDeneme > 3600_000L) {
            sonRadarDeneme = simdi
            val html = withContext(Dispatchers.IO) { getir(Radar.KAYNAK, 30_000) }
            val l = html?.let { Radar.ayristir(it) }.orEmpty()
            Log.i("Daltoncycles", "radar listesi: ${l.size} nokta")
            if (l.size > 100) {
                radarlar = l
                withContext(Dispatchers.IO) { dosyaYaz(RADAR_DOSYA, Radar.jsonla(l)) }
                kayit.edit().putLong(RADAR_ZAMAN, simdi).apply()
            }
        }
        // Hiz siniri: yer degistikce (250 m) ya da 90 sn'de bir, en sik 15 sn'de bir
        val hiz = KonumTakip.hizKmh?.takeIf { simdi - KonumTakip.hizZamani < 6000 } ?: 0f
        // Yolcu surmuyor: 15 sn'de bir yapilan hiz siniri sorgusu bosuna veri harcar
        if (n != null && !Rol.yolcuMu(ctx) && (SesServisi.rotaAyari()?.hiz ?: kayit.getBoolean(HIZ_ACIK, true)) && hiz >= 15f && simdi - sonHizSorgu > 15_000 &&
            (hizSorguYeri?.let { Rota.mesafe(it, n) >= 250 } != false || simdi - sonHizSorgu > 90_000)
        ) {
            sonHizSorgu = simdi
            hizSorguYeri = n
            val j = withContext(Dispatchers.IO) { getir(HizSiniri.adres(n), 10_000) }
            if (j != null) hizSiniri.value = HizSiniri.ayristir(j)
        } else if (hiz < 5f && simdi - sonHizSorgu > 300_000) {
            hizSiniri.value = null
        }
        // Hava: 5 dakikada bir ya da 4 km yol alinca (en sik 2 dakikada bir); bulunulan yer ve rotada ~20 km ileri
        val yolAldi = havaYeri?.let { Rota.mesafe(it, n ?: it) >= 4000 } ?: true
        if (n != null && (SesServisi.rotaAyari()?.hava ?: kayit.getBoolean(HAVA_ACIK, true)) && (simdi - sonHava > 300_000 || (yolAldi && simdi - sonHava > 120_000))) {
            sonHava = simdi
            havaYeri = n
            val owm = kayit.getString(OWM_ANAHTAR, null)?.takeIf { it.isNotBlank() }
            // Once One Call 3.0; anahtar ona acik degilse (401) 2.5 anlik + tahmin
            val owmJson = owm?.takeIf { kayit.getString(OWM_MOD, "3") == "3" }?.let { a -> withContext(Dispatchers.IO) { getir(Owm.adres(n, a), 10_000) } }
            var owmDilim = owmJson?.let { Owm.ayristir(it) }.orEmpty()
            if (owm != null && owmDilim.isEmpty()) {
                val anlik = withContext(Dispatchers.IO) { getir(Owm.anlikAdres(n, owm), 10_000) }
                val tahmin = anlik?.let { withContext(Dispatchers.IO) { getir(Owm.tahminAdres(n, owm), 10_000) } }
                owmDilim = anlik?.let { Owm.ayristir25(it, tahmin) }.orEmpty()
                if (owmDilim.isNotEmpty()) kayit.edit().putString(OWM_MOD, "25").apply()
            }
            val dilimler = if (owmDilim.isNotEmpty()) owmDilim
                else withContext(Dispatchers.IO) { getir(Hava.adres(n), 10_000) }?.let { Hava.ayristir(it) }.orEmpty()
            kaynak.value = if (owmDilim.isNotEmpty()) "OpenWeatherMap" else "Open-Meteo"
            dilimler.firstOrNull()?.let { havaSimdi.value = Hava.ozet(it) }
            val burasi = (owmJson?.let { Owm.resmiUyarilar(it) }.orEmpty()) + Hava.uyarilar(dilimler)
            val ileri = ileriNokta(n, 20_000.0)
            val oralar = if (ileri != null) withContext(Dispatchers.IO) { getir(Hava.adres(ileri), 10_000) }
                ?.let { Hava.uyarilar(Hava.ayristir(it), " ileride") }.orEmpty() else emptyList()
            val hepsi = burasi + oralar.filter { o -> burasi.none { it.tur == o.tur.removeSuffix(" ileride") } }
            hava.value = hepsi.joinToString(" · ") { it.kisa }.ifEmpty { null }
            for (u in hepsi) {
                if (simdi - (havaSoylendi[u.tur] ?: 0L) > 45 * 60_000L) {
                    havaSoylendi[u.tur] = simdi
                    Log.i("Daltoncycles", "hava: ${u.metin}")
                    anons(u.metin)
                }
            }
        }
        val istanbul = n != null && Yolda.istanbulda(n)
        if (istanbul && kayit.getBoolean(IBB_ACIK, true) && simdi - sonIbb > 180_000L) {
            sonIbb = simdi
            withContext(Dispatchers.IO) { getir(Ibb.DUYURU, 10_000) }?.let {
                ibbDuyurulari = Ibb.duyurular(it)
                Log.i("Daltoncycles", "ibb duyuruları: ${ibbDuyurulari.size}")
            }
        }
        if (istanbul && simdi - sonIndeks > 300_000L) {
            sonIndeks = simdi
            withContext(Dispatchers.IO) { getir(Ibb.INDEKS, 10_000) }?.let { Ibb.indeks(it) }?.let { trafik.value = it }
        } else if (!istanbul && n != null) {
            trafik.value = null
        }
    }

    /** Rotada, bulunulan yere en yakin noktadan mesafe kadar ilerideki nokta. */
    private fun ileriNokta(n: Nokta, mesafe: Double): Nokta? {
        val cizgi = SesServisi.rota.value?.cizgi?.takeIf { it.size > 1 } ?: return null
        var i = cizgi.indices.minByOrNull { Rota.mesafe(cizgi[it], n) } ?: return null
        var toplam = 0.0
        while (i < cizgi.size - 1 && toplam < mesafe) {
            toplam += Rota.mesafe(cizgi[i], cizgi[i + 1])
            i++
        }
        return if (toplam >= mesafe * 0.5) cizgi[i] else null
    }

    private fun getir(adres: String, zaman: Int): String? = try {
        val c = URL(adres).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = zaman
        c.setRequestProperty("Accept", "application/json, text/html;q=0.9, */*;q=0.5")
        c.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) Daltoncycles")
        val s = if (c.responseCode == 200) c.inputStream.bufferedReader().readText() else null
        c.disconnect()
        s
    } catch (e: Exception) {
        Log.w("Daltoncycles", "indirilemedi: ${adres.substringAfter("//").substringBefore('/')} $e")
        null
    }

    private fun dosyaOku(ad: String): String? = try { java.io.File(ctx.filesDir, ad).readText() } catch (e: Exception) { null }

    private fun dosyaYaz(ad: String, s: String) {
        try { java.io.File(ctx.filesDir, ad).writeText(s) } catch (e: Exception) { }
    }

    companion object {
        const val RADAR_ACIK = "radar_acik"
        const val IBB_ACIK = "ibb_acik"
        const val CEKMEYEN_ACIK = "cekmeyen_acik"
        const val HIZ_ACIK = "hiz_siniri_acik"
        const val HAVA_ACIK = "hava_acik"
        const val OWM_ANAHTAR = "owm_anahtar"
        const val OWM_MOD = "owm_mod"
        val kaynak = kotlinx.coroutines.flow.MutableStateFlow("Open-Meteo")
        /** Bulunulan yolun hiz siniri (OSM), bilinmiyorsa null. */
        val hizSiniri = kotlinx.coroutines.flow.MutableStateFlow<Int?>(null)
        /** "18 dk sonra yağmur · Rüzgar 55 km/s" ya da null. */
        val hava = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
        /** Simdiki hava, kisa: "☁ 14° · rüzgâr 22 km/s" (uyari olmasa da gosterilir). */
        val havaSimdi = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
        private const val RADAR_ZAMAN = "radar_zaman"
        private const val RADAR_DOSYA = "radar.json"
        private const val CEKMEYEN = "cekmeyen_yerler"

        @Volatile var radarlar: List<YolNoktasi> = emptyList()
        @Volatile var ibbDuyurulari: List<YolNoktasi> = emptyList()
        /** "İstanbul trafiği %45 · ..." ya da Istanbul disinda null. */
        val trafik = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
        /** Testler icin: internetten indirme yapma. */
        @Volatile var indirmeKapali = false

        private var cekmeyenYerler: CekmeyenYerler? = null

        @Synchronized
        fun cekmeyen(ctx: Context): CekmeyenYerler = cekmeyenYerler ?: CekmeyenYerler(
            ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).getString(CEKMEYEN, null),
        ).also { cekmeyenYerler = it }

        /** Baglantinin koptugu ya da gruptan bildirilen yer. Yeni bir kare ise true. */
        @Synchronized
        fun cekmeyenEkle(ctx: Context, n: Nokta): Boolean {
            val c = cekmeyen(ctx)
            val yeni = c.ekle(n, System.currentTimeMillis())
            ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).edit().putString(CEKMEYEN, c.jsonla()).apply()
            return yeni
        }
    }
}
