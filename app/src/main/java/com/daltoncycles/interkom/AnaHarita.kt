package com.daltoncycles.interkom

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.widget.FrameLayout
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

/**
 * Ana ekrandaki surus haritasi: bagliyken yorunge yerine gorunur. Seni ortalar ve gidis yonune
 * cevirir; parmakla kaydirinca 20 sn serbest birakir. Dokununca tam ekran haritayi acar.
 */
class AnaHarita(private val ctx: Context, kayit: Bundle?) {
    val kutu = FrameLayout(ctx).apply {
        tag = "anaHarita"
        clipToOutline = true
        background = GradientDrawable().apply { setColor(Color.parseColor("#111319")); cornerRadius = 22 * ctx.resources.displayMetrics.density }
    }
    private val harita: MapView
    private var m: MapLibreMap? = null
    private var stil: Style? = null
    private val cizim = HaritaCizim(ctx)
    private val yon = YonTakip()
    private var elle = 0L
    @Volatile var hazir = false
        private set

    init {
        MapLibre.getInstance(ctx)
        // TextureView: yuvarlak kartin icinde ve ustteki perdelerin altinda duzgun cizilir
        harita = MapView(ctx, org.maplibre.android.maps.MapLibreMapOptions.createFromAttributes(ctx).textureMode(true))
        harita.onCreate(kayit)
        kutu.addView(harita, FrameLayout.LayoutParams(-1, -1))
        harita.getMapAsync { h ->
            m = h
            h.uiSettings.isCompassEnabled = false
            h.uiSettings.isAttributionEnabled = true
            h.uiSettings.isLogoEnabled = false
            h.cameraPosition = CameraPosition.Builder().target(LatLng(41.01, 28.98)).zoom(12.0).build()
            h.addOnCameraMoveStartedListener { neden ->
                if (neden == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) elle = System.currentTimeMillis()
            }
            h.addOnMapClickListener { ctx.startActivity(Intent(ctx, HaritaActivity::class.java)); true }
            h.setStyle(Style.Builder().fromUri(HaritaActivity.STIL)) { s ->
                stil = s
                cizim.kur(s)
                hazir = true
                guncelle()
            }
        }
    }

    /** Saniyede bir: kisiler, rota, uyarilar ve kamera. */
    fun guncelle() {
        if (evre < 1) return
        val s = stil ?: return
        val h = m ?: return
        try { cizim.guncelle(s) } catch (e: Exception) { }
        val ben = KonumTakip.benim.value ?: return
        yon.guncelle(ben)
        if (System.currentTimeMillis() - elle < 20_000) return
        val hiz = KonumTakip.hizKmh ?: 0f
        val yakin = when { hiz > 90 -> 13.0; hiz > 50 -> 14.0; else -> 15.0 }
        val k = CameraPosition.Builder().target(LatLng(ben.lat, ben.lon)).zoom(yakin)
            .bearing(if (hiz >= 10f) yon.yon ?: 0.0 else h.cameraPosition.bearing).tilt(if (hiz >= 10f) 35.0 else 0.0).build()
        h.easeCamera(CameraUpdateFactory.newCameraPosition(k), 900)
    }

    // Yasam dongusu: 0 olustu, 1 basladi, 2 on planda, -1 bitti. Cift cagrilar yok sayilir.
    private var evre = 0
    fun onStart() { if (evre == 0) { harita.onStart(); evre = 1 } }
    fun onResume() { onStart(); if (evre == 1) { harita.onResume(); evre = 2 } }
    fun onPause() { if (evre == 2) { harita.onPause(); evre = 1 } }
    fun onStop() { onPause(); if (evre == 1) { harita.onStop(); evre = 0 } }
    fun onLowMemory() { if (evre >= 0) harita.onLowMemory() }
    fun onDestroy() { onStop(); if (evre == 0) { hazir = false; stil = null; m = null; harita.onDestroy(); evre = -1 } }
    fun onSaveInstanceState(b: Bundle) { if (evre >= 0) harita.onSaveInstanceState(b) }
}
