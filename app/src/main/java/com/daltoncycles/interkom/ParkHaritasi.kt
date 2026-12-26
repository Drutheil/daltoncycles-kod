package com.daltoncycles.interkom

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.launch
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.GoogleMapOptions
import com.google.android.gms.maps.MapView
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.MapStyleOptions
import com.google.android.gms.maps.model.MarkerOptions

/** Park yeri icin motosiklet isareti. */
object ParkSimge {
    fun secenek(ctx: Context, yer: LatLng): MarkerOptions {
        val boy = (48 * ctx.resources.displayMetrics.density).toInt()
        val b = Bitmap.createBitmap(boy, boy, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = Color.parseColor("#FFC93C"); c.drawCircle(boy / 2f, boy / 2f, boy / 2f, p)
        p.color = Color.parseColor("#0E0F14"); c.drawCircle(boy / 2f, boy / 2f, boy * 0.42f, p)
        p.textSize = boy * 0.5f; p.textAlign = Paint.Align.CENTER
        c.drawText("🏍", boy / 2f, boy / 2f - (p.ascent() + p.descent()) / 2f, p)
        return MarkerOptions().position(yer).icon(BitmapDescriptorFactory.fromBitmap(b)).anchor(0.5f, 0.5f).title("Motorum").zIndex(7f)
    }
}

/** "Motorum Nerede": tam ekran haritada yalniz sen ve park ettigin motor; "Git" yaya tarifini acar. */
class ParkActivity : ComponentActivity() {
    private var harita: MapView? = null

    @SuppressLint("MissingPermission")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val park = Motorum.park(this)
        window.statusBarColor = Color.parseColor("#0E0F14")
        window.navigationBarColor = Color.parseColor("#0E0F14")
        val kok = FrameLayout(this).apply { tag = "parkEkrani"; setBackgroundColor(Color.parseColor("#1d2026")) }

        if (BuildConfig.GOOGLE_HARITA) {
            val v = MapView(this, GoogleMapOptions().mapToolbarEnabled(false))
            v.onCreate(null)
            harita = v
            kok.addView(v, FrameLayout.LayoutParams(-1, -1))
            v.getMapAsync { g -> hazirla(g, park?.first) }
        }

        val bilgi = yazi(
            when {
                park == null -> "Kayıtlı park yeri yok"
                else -> "🏍 Park: " + java.text.SimpleDateFormat("d MMMM HH:mm", java.util.Locale("tr")).format(java.util.Date(park.second))
            },
            15f, Color.WHITE,
        ).apply { tag = "parkBilgi"; background = kutu("#F2141417"); setPadding(dp(18), dp(10), dp(18), dp(10)) }
        kok.addView(bilgi, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = dp(14) })

        val alt = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (park != null) {
            val mesafe = yazi("Mesafe hesaplanıyor…", 17f, Color.WHITE).apply { tag = "parkMesafe"; background = kutu("#F2141417") }
            alt.addView(mesafe, LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(8) })
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.STARTED) {
                    KonumTakip.benim.collect { ben -> if (ben != null) mesafe.text = mesafeYazisi(ben, park.first) }
                }
            }
            val not = yazi("", 15f, Color.WHITE).apply { tag = "parkNotu"; background = kutu("#F2141417") }
            fun notYaz() {
                val m = Motorum.parkNotu(this@ParkActivity)
                not.text = if (m.isEmpty()) "✏️  Park notu ekle" else "📝  $m"
            }
            notYaz()
            not.setOnClickListener {
                val kutucuk = EditText(this).apply { hint = "Örn. Otopark B2, mavi kolon"; setText(Motorum.parkNotu(this@ParkActivity)) }
                android.app.AlertDialog.Builder(this)
                    .setTitle("Park notu")
                    .setView(FrameLayout(this).apply { setPadding(dp(20), 0, dp(20), 0); addView(kutucuk) })
                    .setPositiveButton("Kaydet") { _, _ -> Motorum.parkNotuYaz(this, kutucuk.text.toString()); notYaz() }
                    .setNegativeButton("Vazgeç", null)
                    .show()
            }
            alt.addView(not, LinearLayout.LayoutParams(-1, dp(46)).apply { bottomMargin = dp(8) })
        }
        val dugme = yazi(if (park == null) "Buraya park ettim" else "Git  (yürüyerek)", 20f, Color.parseColor("#0E0F14")).apply {
            tag = if (park == null) "parkBuraya" else "parkGit"
            background = kutu("#FFC93C")
            setOnClickListener {
                if (park != null) git(park.first)
                else {
                    val n = KonumTakip.benim.value
                    if (n == null) Toast.makeText(this@ParkActivity, "Konum henüz alınamadı", Toast.LENGTH_SHORT).show()
                    else { Motorum.parkKaydet(this@ParkActivity, n); recreate() }
                }
            }
        }
        alt.addView(dugme, LinearLayout.LayoutParams(-1, dp(60)))
        alt.addView(yazi("Geri", 15f, Color.WHITE).apply { tag = "parkGeri"; background = kutu("#F2141417"); setOnClickListener { finish() } },
            LinearLayout.LayoutParams(-1, dp(44)).apply { topMargin = dp(8) })
        kok.addView(alt, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(dp(16), 0, dp(16), dp(16)) })
        setContentView(kok)
        kok.sistemBosluguVer()
    }

    @SuppressLint("MissingPermission")
    private fun hazirla(g: GoogleMap, park: Nokta?) {
        try { g.setMapStyle(MapStyleOptions.loadRawResourceStyle(this, R.raw.harita_koyu)) } catch (e: Throwable) {}
        g.setPadding(0, dp(60), 0, dp(240))
        g.uiSettings.isMapToolbarEnabled = false
        if (KonumTakip.izinVar(this)) g.isMyLocationEnabled = true // canli mavi nokta
        val ben = KonumTakip.benim.value?.let { LatLng(it.lat, it.lon) }
        val motor = park?.let { LatLng(it.lat, it.lon) }
        motor?.let { g.addMarker(ParkSimge.secenek(this, it)) }
        if (ben != null && motor != null) {
            val alan = LatLngBounds.Builder().include(ben).include(motor).build()
            harita?.post {
                try {
                    val olculer = FloatArray(1)
                    android.location.Location.distanceBetween(ben.latitude, ben.longitude, motor.latitude, motor.longitude, olculer)
                    if (olculer[0] < 80f) g.moveCamera(CameraUpdateFactory.newLatLngZoom(motor, 17f))
                    else g.moveCamera(CameraUpdateFactory.newLatLngBounds(alan, dp(60)))
                } catch (e: Exception) { g.moveCamera(CameraUpdateFactory.newLatLngZoom(motor, 16f)) }
            }
        } else (motor ?: ben)?.let { g.moveCamera(CameraUpdateFactory.newLatLngZoom(it, 17f)) }
    }

    /** Google Haritalar yaya tarifi (oradan Live View acilabilir); telefonda yoksa indirmesini hatirlatir. */
    private fun git(n: Nokta) {
        val yer = String.format(java.util.Locale.US, "%.6f,%.6f", n.lat, n.lon)
        val harita = "com.google.android.apps.maps"
        if (ac(Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$yer&mode=w")).setPackage(harita))) return
        android.app.AlertDialog.Builder(this)
            .setTitle("Google Haritalar gerekli")
            .setMessage("Telefonunda Google Haritalar yok ya da kapalı. Lütfen buradan indir; yürüme tarifi ve Live View onunla çalışır.")
            .setPositiveButton("İndir") { _, _ ->
                if (!ac(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$harita"))) &&
                    !ac(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$harita")))
                ) Toast.makeText(this, "Play Store açılamadı", Toast.LENGTH_LONG).show()
            }
            .setNeutralButton("Tarayıcıda aç") { _, _ ->
                if (!ac(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/maps/dir/?api=1&destination=$yer&travelmode=walking"))) &&
                    !ac(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$yer?q=$yer(Motorum)")))
                ) Toast.makeText(this, "Harita uygulaması bulunamadı", Toast.LENGTH_LONG).show()
            }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    private fun ac(i: Intent): Boolean = try { startActivity(i); true } catch (e: Exception) { false }

    /** Kus ucusu mesafe; yurume suresi yaklasik (dakikada 75 m). */
    private fun mesafeYazisi(ben: Nokta, motor: Nokta): String {
        val s = FloatArray(1)
        android.location.Location.distanceBetween(ben.lat, ben.lon, motor.lat, motor.lon, s)
        val m = s[0]
        if (m < 30f) return "Motorunun yanındasın"
        val uzak = if (m < 1000f) "${(m / 10).toInt() * 10} m" else "%.1f km".format(java.util.Locale("tr"), m / 1000f)
        return "Motorun $uzak uzakta · yürüyerek ${kotlin.math.ceil(m / 75f).toInt()} dk"
    }

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun kutu(renk: String) = GradientDrawable().apply { setColor(Color.parseColor(renk)); cornerRadius = dp(99).toFloat() }
    private fun yazi(m: String, boy: Float, renk: Int) = TextView(this).apply {
        text = m; textSize = boy; setTextColor(renk); gravity = Gravity.CENTER
        setTypeface(typeface, android.graphics.Typeface.BOLD)
    }

    override fun onStart() { super.onStart(); harita?.onStart(); konum = KonumTakip.baslat(this) }
    override fun onResume() { super.onResume(); harita?.onResume() }
    override fun onPause() { harita?.onPause(); super.onPause() }
    override fun onStop() { harita?.onStop(); if (konum) KonumTakip.birak(); konum = false; super.onStop() }
    override fun onDestroy() { harita?.onDestroy(); super.onDestroy() }
    private var konum = false
}
