package com.daltoncycles.interkom

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/** Rota, duraklar ve kisiler katmanlari. Telefondaki harita ve arac ekrani birlikte kullanir. */
class HaritaCizim(private val ctx: Context) {
    private val resources = ctx.resources
    private val SARI = Color.parseColor("#FFC93C")
    private val ZEMIN = Color.parseColor("#0E0F14")
    private val BEYAZ = Color.parseColor("#F5F5F7")
    private var sonRotaZamani = -2L

    fun kur(s: Style) {
        sonRotaZamani = -2L
        katmanlariKur(s)
    }

    /** Kaynaklari gunceller. Rota degistiyse true doner (kamera yeniden ayarlansin diye). */
    fun guncelle(s: Style): Boolean {
        val r = SesServisi.rota.value
        var degisti = false
        if (r?.zaman != sonRotaZamani) {
            sonRotaZamani = r?.zaman ?: -1L
            (s.getSource("rota") as? GeoJsonSource)?.setGeoJson(
                if (r == null) FeatureCollection.fromFeatures(arrayOf())
                else FeatureCollection.fromFeature(Feature.fromGeometry(LineString.fromLngLats(r.cizgi.map { nokta(it) }))),
            )
            (s.getSource("duraklar") as? GeoJsonSource)?.setGeoJson(
                FeatureCollection.fromFeatures(
                    r?.duraklar?.mapIndexed { i, n ->
                        Feature.fromGeometry(nokta(n)).apply {
                            addStringProperty("ikon", durakResmi(s, if (i == 0) "B" else if (i == r.duraklar.size - 1) "V" else "$i"))
                        }
                    }.orEmpty(),
                ),
            )
            degisti = true
        }
        (s.getSource("uyarilar") as? GeoJsonSource)?.setGeoJson(
            FeatureCollection.fromFeatures(
                yoldakiler().map { (n, renk) -> Feature.fromGeometry(nokta(n)).apply { addStringProperty("renk", renk) } },
            ),
        )
        val kisiler = kisiOzellikleri()
        (s.getSource("kisiler") as? GeoJsonSource)?.setGeoJson(
            FeatureCollection.fromFeatures(
                kisiler.map { (ad, n, renk) ->
                    Feature.fromGeometry(nokta(n)).apply {
                        addStringProperty("ikon", kisiResmi(s, ad, renk))
                        addStringProperty("renk", renk)
                    }
                },
            ),
        )
        return degisti
    }

    /** Rota (yoksa kisiler) cercevesi. */
    fun cerceve(): LatLngBounds? {
        val noktalar = SesServisi.rota.value?.let { it.cizgi.ifEmpty { it.duraklar } } ?: kisiOzellikleri().map { it.second }
        if (noktalar.size < 2) return null
        val b = LatLngBounds.Builder()
        noktalar.forEach { b.include(LatLng(it.lat, it.lon)) }
        return try { b.build() } catch (e: Exception) { null }
    }

    /** Ust yazi: baslik ve alt satir. */
    fun bilgi(): Pair<String, String> {
        val r = SesServisi.rota.value
        val d = SesServisi.durum.value
        val ben = KonumTakip.benim.value
        if (r == null) {
            return "Rota yok" to (if (d.yonetebilir) "Sağ alttaki Rota düğmesiyle rota yükle" else "Lider rota yükleyince burada görünür")
        }
        val sd = if (ben != null) Rota.sonrakiDurak(r, ben) else null
        return (r.ad + " · " + Rota.mesafeMetni(r.uzunluk)) to when {
            sd != null -> "Sonraki: ${sd.ad} · ${Rota.mesafeMetni(sd.metre)}" + if (sd.rotadan) "" else " (kuş uçuşu)"
            else -> "Lider: ${r.liderAd} · ${r.duraklar.size} durak"
        }
    }

    private fun katmanlariKur(s: Style) {
        s.addSource(GeoJsonSource("rota"))
        s.addSource(GeoJsonSource("duraklar"))
        s.addSource(GeoJsonSource("kisiler"))
        s.addSource(GeoJsonSource("uyarilar"))
        s.addLayer(LineLayer("rota-kenar", "rota").withProperties(
            PropertyFactory.lineColor("#0E0F14"), PropertyFactory.lineWidth(10f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        ))
        s.addLayer(LineLayer("rota-cizgi", "rota").withProperties(
            PropertyFactory.lineColor("#FFC93C"), PropertyFactory.lineWidth(6f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        ))
        // Radar (kirmizi), IBB duyurusu (turuncu), cekmeyen yer (gri)
        s.addLayer(CircleLayer("uyari-daire", "uyarilar").withProperties(
            PropertyFactory.circleRadius(6f), PropertyFactory.circleColor(Expression.toColor(Expression.get("renk"))),
            PropertyFactory.circleStrokeColor("#FFFFFF"), PropertyFactory.circleStrokeWidth(2f),
        ))
        // Alttaki daireler her cihazda cizilir; ustteki resimler (numara, harf, ad) onlari kaplar.
        s.addLayer(CircleLayer("durak-daire", "duraklar").withProperties(
            PropertyFactory.circleRadius(11f), PropertyFactory.circleColor("#0E0F14"),
            PropertyFactory.circleStrokeColor("#FFC93C"), PropertyFactory.circleStrokeWidth(3f),
        ))
        s.addLayer(CircleLayer("kisi-daire", "kisiler").withProperties(
            PropertyFactory.circleRadius(15f), PropertyFactory.circleColor(Expression.toColor(Expression.get("renk"))),
            PropertyFactory.circleStrokeColor("#0E0F14"), PropertyFactory.circleStrokeWidth(3f),
        ))
        // Isaretler yazi tipine bagli kalmasin diye resim olarak cizilir (internet yavas olsa da gorunur).
        s.addLayer(SymbolLayer("durak", "duraklar").withProperties(
            PropertyFactory.iconImage(Expression.get("ikon")),
            PropertyFactory.iconAllowOverlap(true), PropertyFactory.iconIgnorePlacement(true),
        ))
        s.addLayer(SymbolLayer("kisi", "kisiler").withProperties(
            PropertyFactory.iconImage(Expression.get("ikon")),
            PropertyFactory.iconAnchor(Property.ICON_ANCHOR_TOP), PropertyFactory.iconOffset(arrayOf(0f, -18f)),
            PropertyFactory.iconAllowOverlap(true), PropertyFactory.iconIgnorePlacement(true),
        ))
    }

    private fun nokta(n: Nokta) = Point.fromLngLat(n.lon, n.lat)

    /** Durak isareti: sari halkali koyu daire, icinde B / numara / V. */
    private fun durakResmi(s: Style, yazi: String): String {
        val id = "durak-$yazi"
        if (s.getImage(id) != null) return id
        val d = resources.displayMetrics.density
        val r = 12 * d
        val bmp = Bitmap.createBitmap((2 * r + 4 * d).toInt(), (2 * r + 4 * d).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val m = bmp.width / 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = ZEMIN; c.drawCircle(m, m, r, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = 3 * d; p.color = SARI; c.drawCircle(m, m, r, p)
        p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER; p.textSize = 12 * d
        p.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        c.drawText(yazi, m, m - (p.descent() + p.ascent()) / 2, p)
        s.addImage(id, bmp)
        return id
    }

    /** Kisi isareti: renkli daire, bas harfi ve altinda adi. */
    private fun kisiResmi(s: Style, ad: String, renk: String): String {
        val id = "kisi-$ad-$renk"
        if (s.getImage(id) != null) return id
        val d = resources.displayMetrics.density
        val r = 15 * d
        val yp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 12 * d; textAlign = Paint.Align.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
        val adGenislik = yp.measureText(ad) + 12 * d
        val w = maxOf(2 * r + 6 * d, adGenislik).toInt()
        val h = (2 * r + 6 * d + 20 * d).toInt()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val m = w / 2f
        val cy = r + 3 * d
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = ZEMIN; c.drawCircle(m, cy, r + 3 * d, p)
        p.color = Color.parseColor(renk); c.drawCircle(m, cy, r, p)
        p.color = ZEMIN; p.textAlign = Paint.Align.CENTER; p.textSize = 15 * d
        p.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        val basAd = if (ad == "Sen") benimAdim().ifEmpty { ad } else ad
        val tum = kisiOzellikleri().map { (a, _, _) -> if (a == "Sen") benimAdim().ifEmpty { a } else a.removePrefix("🏍").trim() }
        val kisa = Kisaltma.yap(basAd.removePrefix("🏍").trim(), tum)
        if (kisa.length > 1) p.textSize = 12 * d
        c.drawText(kisa, m, cy - (p.descent() + p.ascent()) / 2, p)
        // ad etiketi
        val ust = 2 * r + 8 * d
        p.color = ZEMIN
        c.drawRoundRect(m - adGenislik / 2, ust, m + adGenislik / 2, ust + 18 * d, 9 * d, 9 * d, p)
        yp.color = BEYAZ
        c.drawText(ad, m, ust + 9 * d - (yp.descent() + yp.ascent()) / 2, yp)
        s.addImage(id, bmp)
        return id
    }

    /** Kim haritada nasil gorunur. Yolcular hic konum gondermedigi icin listede yoktur. */
    fun kisiOzellikleri(): List<Triple<String, Nokta, String>> {
        val r = SesServisi.rota.value
        val simdi = System.currentTimeMillis()
        val liste = ArrayList<Triple<String, Nokta, String>>()
        val d = SesServisi.durum.value
        for ((kimlik, k) in SesServisi.konumlar.value) {
            val kisi = d.kisiler.firstOrNull { it.kimlik == kimlik }
            val renk = when {
                simdi - k.zaman > HaritaActivity.ESKI_MS -> "#8A8FA3"
                r != null && (kimlik == r.lider || k.ad == r.liderAd) -> "#FFC93C"
                kisi?.konusuyor == true -> "#3DDC84"
                else -> "#4FC3F7"
            }
            liste += Triple(k.ad, k.nokta, if (SesServisi.acil.value.containsKey(kimlik)) "#FF3B30" else renk)
        }
        for ((kimlik, a) in SesServisi.acil.value) {
            if (a.nokta != null && !SesServisi.konumlar.value.containsKey(kimlik)) liste += Triple("⚠ " + a.ad, a.nokta, "#FF3B30")
        }
        val ben = KonumTakip.benim.value
        // Asistan odadaysa (kendi konumu yok) haritada senin hemen arkanda bir motor gibi gorunur
        if (ben != null && d.kisiler.any { it.ad.startsWith("Asistan") } && SesServisi.konumlar.value.values.none { it.ad.startsWith("Asistan") }) {
            liste += Triple("🏍 Asistan", Nokta(ben.lat - 0.00035, ben.lon - 0.00025), "#B99BFF")
        }
        val yolcu = ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).getBoolean(SesServisi.YOLCU, false)
        if (ben != null && !yolcu) liste += Triple("Sen", ben, if (r != null && benimAdim() == r.liderAd) "#FFC93C" else "#FFFFFF")
        return liste
    }

    /** Yakindaki (yaklasik 40 km) radar, IBB duyurusu ve cekmeyen yerler. */
    fun yoldakiler(): List<Pair<Nokta, String>> {
        val ben = KonumTakip.benim.value ?: return emptyList()
        fun yakin(n: Nokta) = kotlin.math.abs(n.lat - ben.lat) < 0.35 && kotlin.math.abs(n.lon - ben.lon) < 0.45
        val k = ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE)
        val l = ArrayList<Pair<Nokta, String>>()
        if (k.getBoolean(YolIzleyici.CEKMEYEN_ACIK, true)) YolIzleyici.cekmeyen(ctx).noktalar().forEach { if (yakin(it.nokta)) l += it.nokta to "#8A8FA3" }
        if (k.getBoolean(YolIzleyici.IBB_ACIK, true)) YolIzleyici.ibbDuyurulari.forEach { if (yakin(it.nokta)) l += it.nokta to "#FF9500" }
        if (k.getBoolean(YolIzleyici.RADAR_ACIK, true)) YolIzleyici.radarlar.forEach { if (yakin(it.nokta)) l += it.nokta to "#FF3B30" }
        return l.take(400)
    }

    private fun benimAdim() = ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).getString("ad", "").orEmpty()
}
