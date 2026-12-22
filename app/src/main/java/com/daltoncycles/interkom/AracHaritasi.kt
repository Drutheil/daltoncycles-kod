package com.daltoncycles.interkom

import android.app.Presentation
import android.content.Context
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Surface
import android.widget.FrameLayout
import com.google.android.gms.maps.CameraUpdateFactory as GKamera
import com.google.android.gms.maps.model.CameraPosition as GKonum
import com.google.android.gms.maps.model.LatLng as GNokta
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

/**
 * Arac ekranindaki yuzeye haritayi cizer: yuzey bir sanal ekrana baglanir, harita o ekranda gosterilir.
 * Haritanin ustunde AracKatmani durur (konvoy seridi, hiz, gelen mesaj, konusan nabzi, acilis).
 */
class AracHaritasi(private val ctx: Context) {
    private var ekran: VirtualDisplay? = null
    private var sunum: Presentation? = null
    private var gorunum: MapView? = null
    private var mh: MapLibreMap? = null
    private var stil: Style? = null
    // Isaretler arac ekraninin yogunluguna gore cizilir (telefonunki 3 kat buyuk kaliyordu)
    private var cizim = HaritaCizim(ctx)
    private var gCizim = GoogleCizim(ctx, cizim)
    private var gV: com.google.android.gms.maps.MapView? = null
    private var gm: com.google.android.gms.maps.GoogleMap? = null
    private var katman: AracKatmani? = null
    private val el = Handler(Looper.getMainLooper())
    private var konumAcik = false
    private var takip = true
    private var takipDonus = 0L
    private var ilk = true
    /** false: surus yonu hep ustte. true: kuzey ustte, rota kuzeye gore takip edilir. */
    var kuzeyModu = false
        private set
    private var yakinlikFarki = 0.0
    private val yonTakip = YonTakip(12.0)
    private var en = 0
    private var boy = 0

    /** Ekranda dugme ve kartlarin kapatmadigi alan. */
    var gorunenAlan: Rect? = null
        set(v) { field = v; katman?.alan = v; bosluguAyarla() }

    private val dongu = object : Runnable {
        override fun run() {
            ciz()
            el.postDelayed(this, 1000)
        }
    }

    fun baslat(yuzey: Surface, en: Int, boy: Int, dpi: Int) {
        kapat()
        Log.i("Daltoncycles", "arac haritasi: ${en}x$boy dpi=$dpi")
        this.en = en; this.boy = boy
        val dm = ctx.getSystemService(DisplayManager::class.java)
        val vd = dm.createVirtualDisplay("daltoncycles-harita", en, boy, dpi, yuzey, DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY)
        ekran = vd
        val p = Presentation(ctx, vd.display)
        cizim = HaritaCizim(p.context)
        gCizim = GoogleCizim(p.context, cizim, okla = true)
        val kok = FrameLayout(p.context)
        val k = AracKatmani(p.context).also { it.alan = gorunenAlan; it.konumlar = ::ekranKonumlari }
        katman = k
        konumAcik = KonumTakip.baslat(ctx.applicationContext)
        ilk = true
        if (BuildConfig.GOOGLE_HARITA) googleKur(p, kok) else mapLibreKur(p, kok)
        kok.addView(k, FrameLayout.LayoutParams(-1, -1))
        p.setContentView(kok)
        p.show()
        sunum = p
        el.postDelayed({ if (katman === k) k.acilisBitti() }, 6000) // internet yoksa da acilis kapansin
    }

    private fun mapLibreKur(p: Presentation, kok: FrameLayout) {
        MapLibre.getInstance(ctx)
        val m = MapView(p.context)
        kok.addView(m, FrameLayout.LayoutParams(-1, -1))
        m.onCreate(null); m.onStart(); m.onResume()
        gorunum = m
        m.getMapAsync { harita ->
            if (gorunum !== m) return@getMapAsync
            mh = harita
            harita.uiSettings.isLogoEnabled = false
            harita.uiSettings.isAttributionEnabled = false
            harita.uiSettings.isCompassEnabled = false
            harita.cameraPosition = org.maplibre.android.camera.CameraPosition.Builder().target(LatLng(41.01, 28.98)).zoom(10.0).build()
            harita.setStyle(Style.Builder().fromUri(HaritaActivity.STIL)) { s ->
                stil = s
                cizim.kur(s)
                hazir()
            }
        }
    }

    private fun googleKur(p: Presentation, kok: FrameLayout) {
        val g = com.google.android.gms.maps.MapView(p.context, com.google.android.gms.maps.GoogleMapOptions()
            .backgroundColor(android.graphics.Color.parseColor("#14161D")).compassEnabled(false).mapToolbarEnabled(false))
        kok.addView(g, FrameLayout.LayoutParams(-1, -1))
        g.onCreate(null); g.onStart(); g.onResume()
        gV = g
        g.getMapAsync { harita ->
            if (gV !== g) return@getMapAsync
            gm = harita
            harita.uiSettings.setAllGesturesEnabled(false)
            harita.uiSettings.isZoomControlsEnabled = false
            harita.isBuildingsEnabled = false
            try { harita.setMapStyle(com.google.android.gms.maps.model.MapStyleOptions.loadRawResourceStyle(ctx, R.raw.harita_koyu)) } catch (e: Throwable) { }
            harita.moveCamera(GKamera.newLatLngZoom(GNokta(41.01, 28.98), 10f))
            gCizim.temizle()
            bosluguAyarla()
            harita.setOnMapLoadedCallback { katman?.acilisBitti() }
            hazir()
        }
    }

    private fun hazir() {
        if (gm == null) katman?.acilisBitti()
        el.removeCallbacks(dongu)
        el.post(dongu)
    }

    /** Motorun ekranin alt ortasinda dursun: onundeki yol daha uzun gorunur. */
    private fun bosluguAyarla() {
        val g = gm ?: return
        val a = gorunenAlan ?: Rect(0, 0, en, boy)
        if (en == 0) return
        val ust = if (takip) a.top + (a.height() * 0.38f).toInt() else a.top
        val alt = (boy - a.bottom).coerceAtLeast(0) + (katman?.seritBoyu() ?: 0) // Google yazisi serit altinda kalmasin
        try { g.setPadding(a.left.coerceAtLeast(0), ust.coerceAtLeast(0), (en - a.right).coerceAtLeast(0), alt) } catch (e: Exception) { }
    }

    private fun yon(): Float? {
        val simdi = System.currentTimeMillis()
        return KonumTakip.yon?.takeIf { simdi - KonumTakip.yonZamani < 60_000 } ?: yonTakip.yon?.toFloat()
    }

    /** Harita donusu: kuzey modunda 0, ileri modunda surus yonu. */
    private fun kameraYonu(): Float = if (kuzeyModu) 0f else (yon() ?: 0f)

    /** Tusa basilinca kuzey / ileri modu arasinda gecer ve haritayi hemen takibe alir. */
    fun yonModuDegistir() {
        kuzeyModu = !kuzeyModu
        takip = true; takipDonus = 0L
        ciz()
    }

    /** Hizlandikca harita uzaklasir, yavaslayinca yaklasir. */
    private fun yakinlik(): Float {
        val hiz = KonumTakip.hizKmh?.takeIf { System.currentTimeMillis() - KonumTakip.hizZamani < 8000 } ?: 0f
        val temel = when { hiz > 100 -> 15.0; hiz > 70 -> 15.6; hiz > 40 -> 16.2; else -> 16.8 }
        return (temel + yakinlikFarki).coerceIn(5.0, 19.0).toFloat()
    }

    private fun ciz() {
        val ben = KonumTakip.benim.value
        if (ben != null) yonTakip.guncelle(ben)
        katman?.ben = ben
        katman?.yon = yon()?.toDouble()
        if (!takip && takipDonus > 0 && System.currentTimeMillis() > takipDonus) beniTakipEt(sifirla = false)
        val g = gm
        if (g != null) googleCiz(g, ben) else mapLibreCiz(ben)
        katman?.yenile()
    }

    private fun googleCiz(g: com.google.android.gms.maps.GoogleMap, ben: Nokta?) {
        gCizim.yon = yon() ?: 0f
        if (gCizim.guncelle(g)) ilk = true
        // Surerken trafik renkleri sari rotayi bastiriyor: rota varken trafik sadece "rotanin tamami" gorunumunde
        val trafik = SesServisi.rota.value == null || !takip
        if (g.isTrafficEnabled != trafik) g.isTrafficEnabled = trafik
        when {
            takip && ben != null -> {
                bosluguAyarla()
                val k = GKonum.Builder().target(GNokta(ben.lat, ben.lon)).zoom(yakinlik()).tilt(45f).bearing(kameraYonu()).build()
                if (ilk) g.moveCamera(GKamera.newCameraPosition(k)) else g.animateCamera(GKamera.newCameraPosition(k), 950, null)
                ilk = false
            }
            ilk -> cizim.cerceve()?.let { c ->
                bosluguAyarla()
                // Sinirlar once kuzey yukari sigdirilir (dondurulmus kamerada rota kenardan kayiyordu), sonra yone dondurulur
                g.moveCamera(GKamera.newCameraPosition(GKonum.Builder(g.cameraPosition).tilt(0f).bearing(0f).build()))
                val b = com.google.android.gms.maps.model.LatLngBounds.Builder()
                    .include(GNokta(c.latitudeNorth, c.longitudeEast)).include(GNokta(c.latitudeSouth, c.longitudeWest))
                try { g.moveCamera(GKamera.newLatLngBounds(b.build(), 40)) } catch (e: Exception) { }
                val yon = kameraYonu()
                if (yon != 0f) g.moveCamera(GKamera.newCameraPosition(GKonum.Builder(g.cameraPosition).bearing(yon).build()))
                ilk = false
            }
        }
    }

    private fun mapLibreCiz(ben: Nokta?) {
        val s = stil ?: return
        if (cizim.guncelle(s)) ilk = true
        val m = mh ?: return
        when {
            takip && ben != null -> {
                m.easeCamera(CameraUpdateFactory.newCameraPosition(
                    org.maplibre.android.camera.CameraPosition.Builder().target(LatLng(ben.lat, ben.lon)).zoom(yakinlik() - 1.0)
                        .tilt(40.0).bearing(kameraYonu().toDouble()).build()), 900)
                ilk = false
            }
            ilk -> cizim.cerceve()?.let { c ->
                val a = gorunenAlan ?: Rect(0, 0, en, boy)
                m.moveCamera(CameraUpdateFactory.newLatLngBounds(c, 0.0, 0.0, a.left + 30, a.top + 30, maxOf(30, en - a.right + 30), maxOf(30, boy - a.bottom + 30)))
                ilk = false
            }
        }
    }

    /** Konusanlarin ekrandaki yeri (nabiz halkasi icin). */
    private fun ekranKonumlari(kimlikler: Set<String>): List<Pair<Float, Float>> {
        val noktalar = SesServisi.konumlar.value.filterKeys { it in kimlikler }.values.map { it.nokta }
        val g = gm
        val m = mh
        return try {
            noktalar.map { n ->
                if (g != null) g.projection.toScreenLocation(GNokta(n.lat, n.lon)).let { it.x.toFloat() to it.y.toFloat() }
                else m!!.projection.toScreenLocation(LatLng(n.lat, n.lon)).let { it.x to it.y }
            }
        } catch (e: Exception) { emptyList() }
    }

    fun yakinlas(fark: Double) {
        if (takip) {
            yakinlikFarki = (yakinlikFarki + fark).coerceIn(-6.0, 3.0)
            ciz()
        } else {
            takipDonus = System.currentTimeMillis() + 20_000
            gm?.animateCamera(GKamera.zoomBy(fark.toFloat()), 300, null)
            mh?.easeCamera(CameraUpdateFactory.zoomBy(fark), 300)
        }
    }

    fun beniTakipEt(sifirla: Boolean = true) {
        takip = true; takipDonus = 0L
        if (sifirla) yakinlikFarki = 0.0
        ciz()
    }

    /** Rotanin tamami; 20 sn sonra kendiliginden sana doner. */
    fun rotayiGoster() {
        takip = false; takipDonus = System.currentTimeMillis() + 20_000
        ilk = true
        ciz()
    }

    /** Gruptan birini goster; 15 sn sonra kendiliginden sana doner. */
    fun kisiyiGoster(n: Nokta) {
        takip = false; takipDonus = System.currentTimeMillis() + 15_000; ilk = false
        bosluguAyarla()
        gm?.animateCamera(GKamera.newCameraPosition(GKonum.Builder().target(GNokta(n.lat, n.lon)).zoom(15.5f).build()), 900, null)
        mh?.easeCamera(CameraUpdateFactory.newLatLngZoom(LatLng(n.lat, n.lon), 14.5), 900)
    }

    fun kapat() {
        el.removeCallbacksAndMessages(null)
        gorunum?.let { try { it.onPause(); it.onStop(); it.onDestroy() } catch (e: Exception) { } }
        gV?.let { try { it.onPause(); it.onStop(); it.onDestroy() } catch (e: Exception) { } }
        gV = null; gm = null; gCizim.temizle()
        try { sunum?.dismiss() } catch (e: Exception) { }
        ekran?.release()
        if (konumAcik) KonumTakip.birak()
        konumAcik = false
        gorunum = null; sunum = null; ekran = null; mh = null; stil = null; katman = null
    }
}
