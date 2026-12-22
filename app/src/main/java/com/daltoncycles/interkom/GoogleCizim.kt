package com.daltoncycles.interkom

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.model.BitmapDescriptor
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.Circle
import com.google.android.gms.maps.model.CircleOptions
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.gms.maps.model.Polyline
import com.google.android.gms.maps.model.PolylineOptions
import com.google.android.gms.maps.model.RoundCap

/** Google haritasinin uzerine rota, duraklar, kisiler ve uyarilari cizer (MapLibre'deki HaritaCizim'in karsiligi). */
class GoogleCizim(private val ctx: Context, private val veri: HaritaCizim, private val okla: Boolean = false, private val kalin: Boolean = okla) {
    private val d = ctx.resources.displayMetrics.density
    private val SARI = Color.parseColor("#FFC93C")
    private val ZEMIN = Color.parseColor("#0E0F14")

    /** okla: kendi isaretin gidis yonunu gosteren oktur. */
    var yon = 0f

    private var kenar: Polyline? = null
    private var cizgi: Polyline? = null
    private var sonRotaZamani = -2L
    private val duraklar = ArrayList<Marker>()
    private val kisiler = HashMap<String, Marker>()
    private val kisiResim = HashMap<String, BitmapDescriptor>()
    private val durakResim = HashMap<String, BitmapDescriptor>()
    private val uyariDaireleri = ArrayList<Circle>()
    private var uyariImza = 0

    /** Her saniye cagrilir. Rota degistiyse true doner (kamera yeniden ayarlansin diye). */
    fun guncelle(g: GoogleMap): Boolean {
        var degisti = false
        val r = SesServisi.rota.value
        if (r?.zaman != sonRotaZamani) {
            sonRotaZamani = r?.zaman ?: -1L
            kenar?.remove(); cizgi?.remove(); duraklar.forEach { it.remove() }; duraklar.clear()
            kenar = null; cizgi = null
            if (r != null && r.cizgi.size >= 2) {
                val noktalar = r.cizgi.map { LatLng(it.lat, it.lon) }
                kenar = g.addPolyline(PolylineOptions().addAll(noktalar).color(ZEMIN).width((if (kalin) 17 else 10) * d).startCap(RoundCap()).endCap(RoundCap()).jointType(com.google.android.gms.maps.model.JointType.ROUND).zIndex(1f))
                cizgi = g.addPolyline(PolylineOptions().addAll(noktalar).color(SARI).width((if (kalin) 11 else 6) * d).startCap(RoundCap()).endCap(RoundCap()).jointType(com.google.android.gms.maps.model.JointType.ROUND).zIndex(2f))
            }
            r?.duraklar?.forEachIndexed { i, n ->
                val yazi = if (i == 0) "B" else if (i == r.duraklar.size - 1) "V" else "$i"
                g.addMarker(MarkerOptions().position(LatLng(n.lat, n.lon)).icon(durakIkonu(yazi)).anchor(0.5f, 0.5f).zIndex(3f))?.let { duraklar += it }
            }
            degisti = true
        }
        uyarilariCiz(g)
        kisileriCiz(g)
        return degisti
    }

    private fun uyarilariCiz(g: GoogleMap) {
        val liste = veri.yoldakiler()
        val imza = liste.fold(liste.size) { a, (n, renk) -> a * 31 + (n.lat * 1e4).toInt() * 7 + (n.lon * 1e4).toInt() + renk.hashCode() }
        if (imza == uyariImza) return
        uyariImza = imza
        uyariDaireleri.forEach { it.remove() }; uyariDaireleri.clear()
        liste.forEach { (n, renk) ->
            uyariDaireleri += g.addCircle(CircleOptions().center(LatLng(n.lat, n.lon)).radius(14.0)
                .fillColor(Color.parseColor(renk)).strokeColor(Color.WHITE).strokeWidth(2 * d).zIndex(2.5f))
        }
    }

    private fun kisileriCiz(g: GoogleMap) {
        val simdiki = veri.kisiOzellikleri()
        val canlilar = HashSet<String>()
        for ((ad, n, renk) in simdiki) {
            canlilar += ad
            val konum = LatLng(n.lat, n.lon)
            val m = kisiler[ad]
            if (okla && ad == "Sen") {
                if (m == null) g.addMarker(MarkerOptions().position(konum).icon(okIkonu()).anchor(0.5f, 0.5f).flat(true).rotation(yon).zIndex(6f))?.let { kisiler[ad] = it }
                else { m.position = konum; m.rotation = yon }
                continue
            }
            if (m == null) {
                g.addMarker(MarkerOptions().position(konum).icon(kisiIkonu(ad, renk)).anchor(0.5f, 0.32f).zIndex(5f))?.let { kisiler[ad] = it; it.tag = renk }
            } else {
                m.position = konum
                if (m.tag != renk) { m.setIcon(kisiIkonu(ad, renk)); m.tag = renk }
            }
        }
        val gidenler = kisiler.keys.filter { it !in canlilar }
        gidenler.forEach { kisiler.remove(it)?.remove() }
    }

    fun temizle() {
        kenar = null; cizgi = null; duraklar.clear(); kisiler.clear(); uyariDaireleri.clear()
        sonRotaZamani = -2L; uyariImza = 0
    }

    // ---------- Kamera ----------

    fun rotayiGoster(g: GoogleMap, pay: Int) {
        val r = SesServisi.rota.value ?: return
        sinirlaGit(g, r.cizgi.ifEmpty { r.duraklar }, pay)
    }

    fun sinirlaGit(g: GoogleMap, noktalar: List<Nokta>, pay: Int) {
        if (noktalar.isEmpty()) return
        val b = LatLngBounds.Builder()
        noktalar.forEach { b.include(LatLng(it.lat, it.lon)) }
        try { g.animateCamera(CameraUpdateFactory.newLatLngBounds(b.build(), pay)) } catch (e: Exception) { }
    }

    // ---------- Isaretler ----------

    private fun okIkonu(): BitmapDescriptor {
        val b = (52 * d).toInt()
        val bmp = Bitmap.createBitmap(b, b, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val o = b / 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Color.parseColor("#40FFC93C"); c.drawCircle(o, o, o, p)
        val y = android.graphics.Path().apply { moveTo(o, 8 * d); lineTo(o + 13 * d, 41 * d); lineTo(o, 34 * d); lineTo(o - 13 * d, 41 * d); close() }
        p.color = Color.WHITE; c.drawPath(y, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 2.5f * d; p.strokeJoin = Paint.Join.ROUND; p.color = ZEMIN; c.drawPath(y, p)
        return BitmapDescriptorFactory.fromBitmap(bmp)
    }

    private fun durakIkonu(yazi: String): BitmapDescriptor = durakResim.getOrPut(yazi) {
        val r = 12 * d
        val bmp = Bitmap.createBitmap((2 * r + 4 * d).toInt(), (2 * r + 4 * d).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val m = bmp.width / 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = ZEMIN; c.drawCircle(m, m, r, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 3 * d; p.color = SARI; c.drawCircle(m, m, r, p)
        p.style = Paint.Style.FILL; p.color = SARI; p.textAlign = Paint.Align.CENTER; p.textSize = 12 * d
        p.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        c.drawText(yazi, m, m - (p.descent() + p.ascent()) / 2, p)
        BitmapDescriptorFactory.fromBitmap(bmp)
    }

    /** Renkli daire, icinde bas harf, altinda ad etiketi. Daire merkezi isaretin ust kismina denk gelir. */
    private fun kisiIkonu(ad: String, renk: String): BitmapDescriptor = kisiResim.getOrPut("$ad|$renk") {
        val r = 15 * d
        val yp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 12 * d; textAlign = Paint.Align.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
        val temizAd = ad.removePrefix("🏍").trim()
        val genislik = yp.measureText(temizAd) + 12 * d
        val w = maxOf(2 * r + 6 * d, genislik).toInt()
        val h = (2 * r + 6 * d + 20 * d).toInt()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val mx = w / 2f
        val my = r + 3 * d
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = ZEMIN; c.drawCircle(mx, my, r, p)
        p.color = Color.parseColor(renk); c.drawCircle(mx, my, r - 3 * d, p)
        val bas = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ZEMIN; textSize = 13 * d; textAlign = Paint.Align.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
        val harf = (temizAd.ifEmpty { "?" }).take(2).uppercase()
        c.drawText(harf, mx, my - (bas.descent() + bas.ascent()) / 2, bas)
        p.color = ZEMIN
        c.drawRoundRect(mx - genislik / 2, 2 * r + 6 * d, mx + genislik / 2, h.toFloat(), 8 * d, 8 * d, p)
        yp.color = Color.WHITE
        c.drawText(temizAd, mx, 2 * r + 6 * d + 14 * d, yp)
        BitmapDescriptorFactory.fromBitmap(bmp)
    }
}
