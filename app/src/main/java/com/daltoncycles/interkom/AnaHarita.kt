package com.daltoncycles.interkom

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView

/**
 * Ana ekrandaki surus haritasi: bagliyken yorunge yerine gorunur. Seni ortalayan haritayi
 * birkac saniyede bir resim olarak ceker (pencerede canli GL yok: kilitlenmez, pil dostu).
 * Dokununca tam ekran canli haritayi acar.
 */
class AnaHarita(private val ctx: Context, @Suppress("UNUSED_PARAMETER") kayit: Bundle?) {
    private val yogunluk = ctx.resources.displayMetrics.density
    private val resim = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
    private val bekliyor = TextView(ctx).apply {
        text = "Harita hazırlanıyor…\nKonumun bekleniyor"
        setTextColor(Color.parseColor("#8A8F9C")); textSize = 13f; gravity = Gravity.CENTER
    }
    val kutu = FrameLayout(ctx).apply {
        tag = "anaHarita"
        setBackgroundColor(Color.parseColor("#1d2026"))
        addView(bekliyor, FrameLayout.LayoutParams(-1, -1))
        addView(resim, FrameLayout.LayoutParams(-1, -1))
        // Google yoksa (resim modu) dokununca tam harita acilir
        if (!BuildConfig.GOOGLE_HARITA) setOnClickListener { ctx.startActivity(Intent(ctx, HaritaActivity::class.java)) }
    }

    // Google anahtari varsa: resim yerine hafif (lite) canli Google haritasi
    private val google = BuildConfig.GOOGLE_HARITA
    private var gView: com.google.android.gms.maps.MapView? = null
    private var gm: com.google.android.gms.maps.GoogleMap? = null
    private val gVeri by lazy { HaritaCizim(ctx) }
    private val gCizim by lazy { GoogleCizim(ctx, gVeri, okla = true, kalin = false) }
    private var gBasladi = false
    init {
        if (google) {
            try {
                val v = com.google.android.gms.maps.MapView(ctx, com.google.android.gms.maps.GoogleMapOptions().compassEnabled(false).mapToolbarEnabled(false))
                v.onCreate(null)
                gView = v
                kutu.addView(v, 1, FrameLayout.LayoutParams(-1, -1))
                v.getMapAsync { g ->
                    gm = g
                    g.uiSettings.isMapToolbarEnabled = false
                    g.uiSettings.isZoomControlsEnabled = false
                    g.uiSettings.isMyLocationButtonEnabled = false
                    g.uiSettings.isTiltGesturesEnabled = false
                    try { g.setMapStyle(com.google.android.gms.maps.model.MapStyleOptions.loadRawResourceStyle(ctx, R.raw.harita_koyu)) } catch (e: Throwable) {}
                    // Ust arama ve alt panel haritanin ustunde: kamera merkezi gorunen alana gelsin
                    bosluk(g)
                    // Kullanici haritayi kaydirirsa takip 20 sn duraklar
                    g.setOnCameraMoveStartedListener { neden ->
                        if (neden == com.google.android.gms.maps.GoogleMap.OnCameraMoveStartedListener.REASON_GESTURE) elleOynandi = System.currentTimeMillis()
                    }
                    gSon = 0
                    googleGuncelle()
                }
            } catch (e: Throwable) {
                android.util.Log.w("Daltoncycles", "google ana harita: $e")
                gView = null
            }
        }
    }

    /** Haritanin altinda yan yana kisiler (ortak serit). */
    private val serit = KisiSeridi(ctx, boy = 30)
    init {
        serit.gorunum.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.TRANSPARENT, Color.parseColor("#E60E0F14")))
        // Kisiler artik alt panelde ve haritada isaretli; serit eklenmiyor
    }
    fun kisileriGoster(kisiler: List<Kisi>) = serit.goster(kisiler)

    private val cekici = HaritaResmi(ctx)
    private var calisiyor = false
    private var mesgul = false
    private var sonCekim = 0L
    @Volatile var hazir = false
        private set

    /** Saniyede bir cagrilir; hiza gore 2-4 sn'de bir yeni resim ceker. */
    fun guncelle() {
        val gv = gView
        if (gv != null) { googleGuncelle(); return }
        if (!calisiyor || mesgul || kutu.width < 16 || kutu.height < 16) return
        val hiz = KonumTakip.hizKmh ?: 0f
        val simdi = System.currentTimeMillis()
        val deneme = RotaDeneme.calisiyor.value
        if (simdi - sonCekim < if (hiz > 20f || deneme) 2000 else 4000) return
        if (KonumTakip.benim.value == null && !cekici.gerekli()) return
        // Denemede kamera sahte motorlarin ortasina bakar
        val sim = if (deneme) SesServisi.konumlar.value.filterKeys { it.startsWith("sim-") }.values.map { it.nokta } else emptyList()
        val merkez = if (sim.isNotEmpty()) Nokta(sim.map { it.lat }.average(), sim.map { it.lon }.average()) else null
        sonCekim = simdi
        mesgul = true
        val olcek = minOf(1f, 720f / maxOf(kutu.width, kutu.height))
        val yakin = if (merkez != null) 14.0 else when { hiz > 90 -> 13.0; hiz > 50 -> 14.0; else -> 15.0 }
        try {
            cekici.cek((kutu.width * olcek).toInt(), (kutu.height * olcek).toInt(), yakin, merkez) { b ->
                mesgul = false
                if (b != null && calisiyor) { resim.setImageBitmap(b); bekliyor.visibility = android.view.View.GONE; hazir = true }
            }
        } catch (e: Throwable) {
            mesgul = false
            android.util.Log.w("Daltoncycles", "ana harita resmi: $e")
        }
    }

    private var gSon = 0L
    private var elleOynandi = 0L
    private var ilkKamera = true

    /** Ileri modunda isaretin ekranin altina yakin durur: onundeki yol daha uzun gorunur. */
    private fun bosluk(g: com.google.android.gms.maps.GoogleMap) {
        val ust = (130 * yogunluk).toInt(); val alt = (230 * yogunluk).toInt()
        val kalan = (kutu.height - ust - alt).coerceAtLeast(0)
        g.setPadding(0, ust + if (HaritaYonu.kuzeyMi(ctx)) 0 else (kalan * 0.4f).toInt(), 0, alt)
    }

    /** Kuzey / ileri tusuna basildi: takibi hemen yeni yonle acar. */
    fun yonDegisti() { elleOynandi = 0L; gSon = 0L; googleGuncelle() }

    /** Test icin: haritanin o anki donusu. */
    val kameraYonu: Float? get() = gm?.cameraPosition?.bearing

    /** Konumuma don dugmesi: takibi hemen geri acar. */
    fun konumumaDon() {
        elleOynandi = 0L; ilkKamera = true; gSon = 0L
        if (gView != null) googleGuncelle() else ctx.startActivity(Intent(ctx, HaritaActivity::class.java))
    }

    /** Herkesi ekrana sigdirir; 10 sn sonra takip geri gelir. */
    fun grubuGoster() {
        val g = gm ?: return
        val l = SesServisi.konumlar.value.values.map { it.nokta } + listOfNotNull(KonumTakip.benim.value)
        if (l.isEmpty()) return
        elleOynandi = System.currentTimeMillis() - 10_000
        g.animateCamera(com.google.android.gms.maps.CameraUpdateFactory.newCameraPosition(
            com.google.android.gms.maps.model.CameraPosition.Builder(g.cameraPosition).tilt(0f).bearing(0f).build()))
        gCizim.sinirlaGit(g, l, (60 * yogunluk).toInt())
    }

    private var parkIsareti: com.google.android.gms.maps.model.Marker? = null

    /** Kayitli park yeri motosiklet isaretiyle. */
    private fun parkCiz(g: com.google.android.gms.maps.GoogleMap) {
        val n = Motorum.park(ctx)?.first
        if (n == null) { parkIsareti?.remove(); parkIsareti = null; return }
        val yer = com.google.android.gms.maps.model.LatLng(n.lat, n.lon)
        val m = parkIsareti
        if (m == null) parkIsareti = g.addMarker(ParkSimge.secenek(ctx, yer)) else m.position = yer
    }

    private var navCizgi: com.google.android.gms.maps.model.Polyline? = null
    private var navCizgiPlan: Navigasyon.Plan? = null

    /** Navigasyon: sari kalin rota, kamera yonune doner ve yatar. true donerse kamera ayarlandi. */
    private fun navCiz(g: com.google.android.gms.maps.GoogleMap, simdi: Long): Boolean {
        val nd = Navigasyon.durum.value
        if (nd == null) {
            if (navCizgi != null) { navCizgi?.remove(); navCizgi = null; navCizgiPlan = null; ilkKamera = true }
            return false
        }
        if (navCizgiPlan !== nd.plan) {
            navCizgi?.remove()
            navCizgi = g.addPolyline(com.google.android.gms.maps.model.PolylineOptions()
                .addAll(nd.plan.cizgi.map { com.google.android.gms.maps.model.LatLng(it.lat, it.lon) })
                .color(Color.parseColor("#FFC82E")).width(14 * yogunluk).zIndex(5f)
                .startCap(com.google.android.gms.maps.model.RoundCap()).endCap(com.google.android.gms.maps.model.RoundCap())
                .jointType(com.google.android.gms.maps.model.JointType.ROUND))
            navCizgiPlan = nd.plan
        }
        if (simdi - elleOynandi < 20_000) return true
        val ben = KonumTakip.benim.value ?: return true
        val hiz = KonumTakip.hizKmh ?: 0f
        val yakin = when { hiz > 90 -> 15.5f; hiz > 50 -> 16.5f; else -> 17.5f }
        g.animateCamera(com.google.android.gms.maps.CameraUpdateFactory.newCameraPosition(
            com.google.android.gms.maps.model.CameraPosition.Builder()
                .target(com.google.android.gms.maps.model.LatLng(ben.lat, ben.lon))
                .zoom(yakin).tilt(55f).bearing(nd.yon).build()), 900, null)
        return true
    }

    private fun googleGuncelle() {
        val g = gm ?: return
        if (!calisiyor) return
        val simdi = System.currentTimeMillis()
        if (simdi - gSon < if (Navigasyon.aktif() || !HaritaYonu.kuzeyMi(ctx)) 1000 else if (Rol.yolcuMu(ctx)) 5000 else 2500) return
        gSon = simdi
        gCizim.yon = HaritaYonu.gidis()
        gCizim.guncelle(g)
        parkCiz(g)
        if (navCiz(g, simdi)) return
        if (simdi - elleOynandi < 20_000) return
        val deneme = RotaDeneme.calisiyor.value
        val sim = if (deneme) SesServisi.konumlar.value.filterKeys { it.startsWith("sim-") }.values.map { it.nokta } else emptyList()
        val ben = if (sim.isNotEmpty()) Nokta(sim.map { it.lat }.average(), sim.map { it.lon }.average()) else KonumTakip.benim.value
        val hiz = KonumTakip.hizKmh ?: 0f
        val yakin = if (sim.isNotEmpty()) 14f else when { hiz > 90 -> 13f; hiz > 50 -> 14f; else -> 15f }
        if (ben != null) {
            bosluk(g)
            val hedef = com.google.android.gms.maps.CameraUpdateFactory.newCameraPosition(
                com.google.android.gms.maps.model.CameraPosition.Builder().target(com.google.android.gms.maps.model.LatLng(ben.lat, ben.lon))
                    .zoom(if (ilkKamera) yakin else g.cameraPosition.zoom.coerceAtLeast(12f))
                    .bearing(if (sim.isNotEmpty()) 0f else HaritaYonu.kamera(ctx)).tilt(if (sim.isNotEmpty()) 0f else HaritaYonu.egim(ctx)).build())
            if (ilkKamera) g.moveCamera(hedef) else g.animateCamera(hedef, 900, null)
            ilkKamera = false
            hazir = true; bekliyor.visibility = android.view.View.GONE
        } else if (gVeri.cerceve() != null) {
            gCizim.rotayiGoster(g, (24 * yogunluk).toInt()); hazir = true; bekliyor.visibility = android.view.View.GONE
        }
    }

    fun onStart() { calisiyor = true; if (!gBasladi) { gView?.onStart(); gBasladi = true } }
    fun onResume() { calisiyor = true; sonCekim = 0; if (!gBasladi) { gView?.onStart(); gBasladi = true }; gView?.onResume() }
    fun onPause() { gView?.onPause() }
    fun onStop() { calisiyor = false; if (mesgul) { cekici.birak(); mesgul = false }; if (gBasladi) { gView?.onStop(); gBasladi = false } }
    fun onLowMemory() { gView?.onLowMemory() }
    fun onDestroy() { onStop(); cekici.birak(); gView?.onDestroy() }
    fun onSaveInstanceState(b: Bundle) {}
}
