package com.daltoncycles.interkom

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow

/** Telefonun kendi konumu. Ses servisi ve harita ekrani birlikte kullanir. */
object KonumTakip {
    val benim = MutableStateFlow<Nokta?>(null)
    /** Son GPS hizi (km/s) ve zamani; kaza algilama kullanir. */
    @Volatile var hizKmh: Float? = null
    @Volatile var hizZamani = 0L
    private var kullanan = 0
    private var yonetici: LocationManager? = null

    private val dinleyici = LocationListener { l: Location ->
        benim.value = Nokta(l.latitude, l.longitude)
        if (l.hasSpeed()) {
            hizKmh = l.speed * 3.6f
            hizZamani = System.currentTimeMillis()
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
        for (kaynak in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            try {
                if (y.isProviderEnabled(kaynak)) {
                    y.getLastKnownLocation(kaynak)?.let { if (benim.value == null) benim.value = Nokta(it.latitude, it.longitude) }
                    y.requestLocationUpdates(kaynak, 2000L, 3f, dinleyici, Looper.getMainLooper())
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
