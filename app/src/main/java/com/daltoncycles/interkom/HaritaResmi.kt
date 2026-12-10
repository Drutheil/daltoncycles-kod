package com.daltoncycles.interkom

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.Typeface
import android.util.Log
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.Style
import org.maplibre.android.snapshotter.MapSnapshot
import org.maplibre.android.snapshotter.MapSnapshotter

/**
 * Haritanin fotografini ceker: rota, duraklar, kisiler ve sen.
 * Android Auto muzik ekraninda kapak resmi olarak gosterilir.
 */
class HaritaResmi(private val ctx: Context) {
    private var cekici: MapSnapshotter? = null
    private var bolgeModu = false
    private var boyut = 0 to 0
    private val cizim = HaritaCizim(ctx)

    /** Gosterilecek bir sey var mi (rota ya da baskalarinin konumu). */
    fun gerekli() = SesServisi.rota.value != null || SesServisi.konumlar.value.isNotEmpty()

    /** Ana is parcaciginda cagrilmali. Sonuc ana is parcaciginda gelir. */
    fun cek(kenar: Int, sonuc: (Bitmap?) -> Unit) = cek(kenar, kenar, 13.0, sonuc)

    /** Dikdortgen resim; yakinlik konum varken kullanilir. */
    fun cek(gen: Int, yuk: Int, yakin: Double, sonuc: (Bitmap?) -> Unit) = cek(gen, yuk, yakin, null, sonuc)

    /** merkez verilirse kamera oraya bakar (orn. rota denemesindeki motorlar). */
    fun cek(gen: Int, yuk: Int, yakin: Double, merkez: Nokta?, sonuc: (Bitmap?) -> Unit) {
        MapLibre.getInstance(ctx)
        val ben = merkez ?: KonumTakip.benim.value
        val cerceve = cizim.cerceve()
        val kamera: CameraPosition? = when {
            ben != null -> CameraPosition.Builder().target(LatLng(ben.lat, ben.lon)).zoom(yakin).build()
            cerceve != null -> null
            else -> {
                val k = SesServisi.konumlar.value.values.firstOrNull()?.nokta ?: return sonuc(null)
                CameraPosition.Builder().target(LatLng(k.lat, k.lon)).zoom(13.0).build()
            }
        }
        // Cekici bir kez kurulur (harita stili her seferinde yeniden inmesin), sonra sadece kamera degisir.
        val bolge = kamera == null
        if (cekici != null && (bolgeModu != bolge || boyut != gen to yuk)) birak()
        val c = cekici ?: MapSnapshotter(
            ctx,
            MapSnapshotter.Options(gen, yuk).withPixelRatio(1f).withLogo(false)
                .withStyleBuilder(Style.Builder().fromUri(HaritaActivity.STIL)).apply {
                    if (kamera != null) withCameraPosition(kamera) else withRegion(genislet(cerceve!!))
                },
        ).also { cekici = it; bolgeModu = bolge; boyut = gen to yuk }
        if (kamera != null) c.setCameraPosition(kamera) else c.setRegion(genislet(cerceve!!))
        c.start({ foto -> sonuc(isle(foto, gen, yuk)) }, { hata ->
            Log.w("Daltoncycles", "harita resmi alinamadi: $hata")
            sonuc(null)
        })
    }

    fun birak() {
        cekici?.cancel()
        cekici = null
    }

    private fun genislet(b: LatLngBounds): LatLngBounds {
        val dLat = (b.latitudeSpan * 0.12).coerceAtLeast(0.003)
        val dLon = (b.longitudeSpan * 0.12).coerceAtLeast(0.003)
        return LatLngBounds.from(b.latitudeNorth + dLat, b.longitudeEast + dLon, b.latitudeSouth - dLat, b.longitudeWest - dLon)
    }

    private fun isle(foto: MapSnapshot, gen: Int, yuk: Int): Bitmap {
        val sonuc = Bitmap.createBitmap(gen, yuk, Bitmap.Config.RGB_565)
        val c = Canvas(sonuc)
        c.drawBitmap(foto.bitmap, 0f, 0f, null)
        val o = minOf(gen, yuk) / 384f
        fun nokta(n: Nokta): PointF = foto.pixelForLatLng(LatLng(n.lat, n.lon))
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val r = SesServisi.rota.value
        if (r != null && r.cizgi.size >= 2) {
            val yol = Path()
            r.cizgi.forEachIndexed { i, n -> val q = nokta(n); if (i == 0) yol.moveTo(q.x, q.y) else yol.lineTo(q.x, q.y) }
            p.style = Paint.Style.STROKE
            p.strokeCap = Paint.Cap.ROUND
            p.strokeJoin = Paint.Join.ROUND
            p.color = Color.parseColor("#0E0F14"); p.strokeWidth = 9 * o; c.drawPath(yol, p)
            p.color = Color.parseColor("#FFC93C"); p.strokeWidth = 5.5f * o; c.drawPath(yol, p)
            p.style = Paint.Style.FILL
            r.duraklar.forEachIndexed { i, n ->
                val q = nokta(n)
                val yazi = if (i == 0) "B" else if (i == r.duraklar.size - 1) "V" else "$i"
                p.color = Color.parseColor("#FFC93C"); c.drawCircle(q.x, q.y, 11 * o, p)
                p.color = Color.parseColor("#0E0F14"); c.drawCircle(q.x, q.y, 8.5f * o, p)
                yaziYaz(c, yazi, q.x, q.y, 10 * o, Color.parseColor("#FFC93C"))
            }
        }
        // Radar kameralari (kirmizi) ve IBB duyurulari (turuncu): sadece resmin icindekiler
        fun isaret(n: Nokta, renk: Int, yazi: String) {
            val q = nokta(n)
            if (q.x < -20 || q.y < -20 || q.x > gen + 20 || q.y > yuk + 20) return
            p.style = Paint.Style.FILL
            p.color = Color.parseColor("#0E0F14"); c.drawCircle(q.x, q.y, 10 * o, p)
            p.color = renk; c.drawCircle(q.x, q.y, 8 * o, p)
            yaziYaz(c, yazi, q.x, q.y, 9 * o, Color.WHITE)
        }
        val merkez = KonumTakip.benim.value
        fun yakin(n: Nokta) = merkez == null || (kotlin.math.abs(n.lat - merkez.lat) < 0.15 && kotlin.math.abs(n.lon - merkez.lon) < 0.2)
        YolIzleyici.ibbDuyurulari.filter { yakin(it.nokta) }.take(80).forEach { isaret(it.nokta, Color.parseColor("#F08A24"), "!") }
        YolIzleyici.radarlar.filter { yakin(it.nokta) }.take(120).forEach { isaret(it.nokta, Color.parseColor("#E5322D"), "R") }
        for ((ad, n, renk) in cizim.kisiOzellikleri()) {
            val q = nokta(n)
            p.style = Paint.Style.FILL
            p.color = Color.parseColor("#0E0F14"); c.drawCircle(q.x, q.y, 15 * o, p)
            p.color = Color.parseColor(renk); c.drawCircle(q.x, q.y, 12.5f * o, p)
            val basAd = if (ad == "Sen") ctx.getSharedPreferences(Giris.KAYIT, android.content.Context.MODE_PRIVATE).getString("ad", "").orEmpty().ifEmpty { ad } else ad
            val tum = cizim.kisiOzellikleri().map { (a, _, _) -> if (a == "Sen") ctx.getSharedPreferences(Giris.KAYIT, android.content.Context.MODE_PRIVATE).getString("ad", "").orEmpty().ifEmpty { a } else a.removePrefix("🏍").trim() }
            yaziYaz(c, Kisaltma.yap(basAd.removePrefix("🏍").trim(), tum), q.x, q.y, 13 * o, Color.parseColor("#0E0F14"))
            // ad etiketi
            val yp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12 * o; typeface = Typeface.create("sans-serif-medium", Typeface.BOLD) }
            val g = yp.measureText(ad) + 10 * o
            val ust = q.y + 17 * o
            p.color = Color.parseColor("#0E0F14")
            c.drawRoundRect(q.x - g / 2, ust, q.x + g / 2, ust + 17 * o, 8 * o, 8 * o, p)
            yaziYaz(c, ad, q.x, ust + 8.5f * o, 12 * o, Color.WHITE)
        }
        return sonuc
    }

    private fun yaziYaz(c: Canvas, yazi: String, x: Float, y: Float, boy: Float, renk: Int) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = renk; textSize = boy; textAlign = Paint.Align.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
        c.drawText(yazi, x, y - (p.descent() + p.ascent()) / 2, p)
    }
}
