package com.daltoncycles.interkom

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow

/** Kaba ya da dururken oynayan noktalar haritadaki yerini ziplatmasin. */
class KonumSuzgeci {
    private var zaman = 0L
    private var dogruluk = Float.MAX_VALUE

    fun kabul(yeniDogruluk: Float?, hizMs: Float?, farkM: Float?, simdi: Long): Boolean {
        val d = yeniDogruluk ?: 50f
        // Ilk nokta ya da uzun suredir guncellenmedi: ne gelirse al, harita donup kalmasin
        if (farkM != null && zaman != 0L && simdi - zaman < 10_000) {
            if (d > 35f && d > dogruluk * 1.5f) return false
            // Dururken GPS'in kendi oynamasi
            if (hizMs != null && hizMs < 0.8f && farkM < d.coerceIn(3f, 12f) && d > dogruluk * 0.7f) {
                zaman = simdi
                return false
            }
        }
        zaman = simdi
        dogruluk = d
        return true
    }
}

/** Telefonun kendi konumu. Ses servisi ve harita ekrani birlikte kullanir. */
object KonumTakip {
    val benim = MutableStateFlow<Nokta?>(null)
    /** Son GPS hizi (km/s) ve zamani; kaza algilama kullanir. */
    @Volatile var hizKmh: Float? = null
    @Volatile var hizZamani = 0L
    /** GPS'in verdigi gidis yonu (derece, 0 = kuzey); dururken degismez. */
    @Volatile var yon: Float? = null
    @Volatile var yonZamani = 0L
    private var kullanan = 0
    private var yonetici: LocationManager? = null

    private var sonGps = 0L
    private var uygulama: Context? = null

    private val suzgec = KonumSuzgeci()

    private val dinleyici = LocationListener { l: Location ->
        // Hassas konum: GPS varken baz istasyonu / Wi-Fi konumu (kaba) kabul edilmez
        val simdi = System.currentTimeMillis()
        if (l.provider == LocationManager.GPS_PROVIDER) sonGps = simdi
        else if (simdi - sonGps < 15_000) return@LocationListener
        val onceki = benim.value
        val fark = if (onceki == null) null else FloatArray(1).also {
            Location.distanceBetween(onceki.lat, onceki.lon, l.latitude, l.longitude, it)
        }[0]
        if (suzgec.kabul(if (l.hasAccuracy()) l.accuracy else null, if (l.hasSpeed()) l.speed else null, fark, SystemClock.elapsedRealtime())) {
            benim.value = Nokta(l.latitude, l.longitude)
        }
        if (l.provider == LocationManager.GPS_PROVIDER) uygulama?.let { Benzin.konum(it, l) }
        if (l.hasSpeed()) {
            hizKmh = l.speed * 3.6f
            hizZamani = System.currentTimeMillis()
            if (l.hasBearing() && l.speed > 2f) { yon = l.bearing; yonZamani = hizZamani }
        }
    }

    fun izinVar(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** Konum dinlemeyi baslatir (birden fazla kullanan olabilir). Ana is parcaciginda cagrilmali. */
    @SuppressLint("MissingPermission")
    fun baslat(ctx: Context): Boolean {
        if (!izinVar(ctx)) return false
        kullanan++
        if (yonetici != null) return true
        val y = ctx.applicationContext.getSystemService(LocationManager::class.java) ?: return false
        yonetici = y
        uygulama = ctx.applicationContext
        for (kaynak in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            try {
                if (y.isProviderEnabled(kaynak)) {
                    y.getLastKnownLocation(kaynak)?.let { if (benim.value == null) benim.value = Nokta(it.latitude, it.longitude) }
                    y.requestLocationUpdates(kaynak, if (kaynak == LocationManager.GPS_PROVIDER) 1000L else 3000L, 0f, dinleyici, Looper.getMainLooper())
                }
            } catch (e: Exception) { }
        }
        return true
    }

    fun birak() {
        if (kullanan > 0) kullanan--
        if (kullanan == 0) {
            try { yonetici?.removeUpdates(dinleyici) } catch (e: Exception) { }
            yonetici = null
        }
    }
}
