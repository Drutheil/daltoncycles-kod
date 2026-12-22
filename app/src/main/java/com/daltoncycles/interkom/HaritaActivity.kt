package com.daltoncycles.interkom

import android.content.ClipboardManager
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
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

/** Rota ve gruptakilerin konumu. */
class HaritaActivity : ComponentActivity() {
    private var harita: MapView? = null
    private var gHarita: com.google.android.gms.maps.MapView? = null
    private var gm: com.google.android.gms.maps.GoogleMap? = null
    private val google = BuildConfig.GOOGLE_HARITA
    private val gCizim by lazy { GoogleCizim(this, cizim, okla = true, kalin = false) }
    private var mlHarita: MapLibreMap? = null
    private var stil: Style? = null
    private lateinit var baslik: TextView
    private lateinit var altBaslik: TextView
    private lateinit var rotaDugme: TextView
    private lateinit var bitirDugme: TextView
    private lateinit var mikDugme: FrameLayout
    private lateinit var mikIkon: ImageView
    private var ilkKamera = false
    private val cizim by lazy { HaritaCizim(this) }
    private val kisiSerit by lazy { KisiSeridi(this, boy = 34) }

    private fun bagliMi(): Boolean {
        if (SesServisi.durum.value.bagli) return true
        android.widget.Toast.makeText(this, "Önce kanala bağlan", android.widget.Toast.LENGTH_SHORT).show()
        return false
    }

    private fun servis(eylem: String, i: Int = -1) {
        if (!bagliMi()) return
        startService(android.content.Intent(this, SesServisi::class.java).setAction(eylem).apply { if (i >= 0) putExtra("i", i) })
    }

    private fun acilSor() {
        if (!bagliMi()) return
        android.app.AlertDialog.Builder(this)
            .setTitle("🆘 Acil yardım")
            .setMessage("Gruptaki herkese \"acil durum var\" mesajı ve konumun gidecek. Gönderilsin mi?")
            .setPositiveButton("Gönder") { _, _ -> servis(SesServisi.ACIL_YARDIM) }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    /** Hazir mesajlardan birini sec, herkese gitsin. */
    private fun mesajSec() {
        if (!bagliMi()) return
        android.app.AlertDialog.Builder(this)
            .setTitle("📢 Hızlı mesaj")
            .setItems(HizliMesaj.liste.toTypedArray()) { _, i ->
                servis(SesServisi.HIZLI, i)
                SesServisi.mesajEkle(GelenMesaj("Sen", HizliMesaj.liste[i], System.currentTimeMillis()))
            }
            .setNegativeButton("Vazgeç", null)
            .show()
    }
    private val mesajListe by lazy { MesajListesi(this, adet = 3) }

    private val ALT_MENU = MainActivity.ALT_MENU
    private val SARI = Color.parseColor("#FFC93C")
    private val ZEMIN = Color.parseColor("#0E0F14")
    private val YUZEY = Color.parseColor("#1A1C25")
    private val BEYAZ = Color.parseColor("#F5F5F7")
    private val SOLUK = Color.parseColor("#8A8FA3")
    private val KIRMIZI = Color.parseColor("#FF5A5F")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MapLibre.getInstance(this)
        window.statusBarColor = ZEMIN
        window.navigationBarColor = ZEMIN

        val kok = FrameLayout(this).apply { setBackgroundColor(ZEMIN) }
        if (google) {
            val g = com.google.android.gms.maps.MapView(this).apply { tag = "harita" }
            g.onCreate(savedInstanceState)
            gHarita = g
            kok.addView(g, FrameLayout.LayoutParams(-1, -1))
        } else {
            val h = MapView(this).apply { tag = "harita" }
            h.onCreate(savedInstanceState)
            harita = h
            kok.addView(h, FrameLayout.LayoutParams(-1, -1))
        }

        // Ust kart: rota ve sonraki durak
        val kart = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(18), dp(12))
            background = kutu(ZEMIN, 18)
            elevation = dp(6).toFloat()
        }
        baslik = yazi("", 17f, BEYAZ, true).apply { tag = "haritaBaslik" }
        altBaslik = yazi("", 13f, SARI).apply { tag = "haritaAlt" }
        kart.addView(baslik)
        kart.addView(altBaslik)
        kok.addView(kart, FrameLayout.LayoutParams(-1, -2).apply { setMargins(dp(14), dp(14), dp(14), 0) })

        // Sag: ortalama dugmeleri
        val sag = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        sag.addView(yuvarlak("◎", "Beni göster") { beniGoster() }, LinearLayout.LayoutParams(dp(48), dp(48)))
        sag.addView(yuvarlak("⤢", "Herkesi göster") { herkesiGoster() }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { topMargin = dp(10) })
        // Kuzey ustte / gidilen yon ustte: basinca seni takip etmeye de baslar
        val yonIk = ImageView(this).apply { setImageResource(HaritaYonu.ikon(this@HaritaActivity)); imageTintList = ColorStateList.valueOf(BEYAZ) }
        sag.addView(FrameLayout(this).apply {
            tag = "haritaYon"; contentDescription = "Harita yönü: kuzey ya da ileri"; elevation = dp(6).toFloat()
            background = RippleDrawable(ColorStateList.valueOf(Color.parseColor("#33FFFFFF")), GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(ZEMIN) }, null)
            addView(yonIk, FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER))
            setOnClickListener {
                Toast.makeText(this@HaritaActivity, HaritaYonu.degistir(this@HaritaActivity), Toast.LENGTH_SHORT).show()
                yonIk.setImageResource(HaritaYonu.ikon(this@HaritaActivity)); beniGoster()
            }
        }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { topMargin = dp(10) })
        kok.addView(sag, FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.CENTER_VERTICAL).apply { marginEnd = dp(14) })

        // Alt: geri, mikrofon, rota
        val alt = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        alt.addView(yuvarlak("←", "Geri") { finish() }, LinearLayout.LayoutParams(dp(56), dp(56)))
        alt.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        mikDugme = FrameLayout(this).apply {
            tag = "haritaMik"
            setOnClickListener { startService(android.content.Intent(this@HaritaActivity, SesServisi::class.java).setAction(SesServisi.SESSIZ)) }
            elevation = dp(6).toFloat()
        }
        mikIkon = ImageView(this)
        mikDugme.addView(mikIkon, FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER))
        alt.addView(mikDugme, LinearLayout.LayoutParams(dp(72), dp(72)))
        alt.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        rotaDugme = yazi("Rota", 15f, ZEMIN, true).apply {
            tag = "rotaYukle"
            gravity = Gravity.CENTER
            setPadding(dp(18), 0, dp(18), 0)
            background = RippleDrawable(ColorStateList.valueOf(Color.parseColor("#33000000")), kutu(SARI, 99), null)
            elevation = dp(6).toFloat()
            setOnClickListener { rotaPenceresi() }
        }
        bitirDugme = yazi("Bitir", 15f, BEYAZ, true).apply {
            tag = "rotaBitirHarita"
            gravity = Gravity.CENTER
            setPadding(dp(16), 0, dp(16), 0)
            background = RippleDrawable(ColorStateList.valueOf(Color.parseColor("#33FFFFFF")), kutu(YUZEY, 99), null)
            elevation = dp(6).toFloat()
            setOnClickListener { RotaIsleri.bitirSor(this@HaritaActivity, lifecycleScope) }
        }
        alt.addView(bitirDugme, LinearLayout.LayoutParams(-2, dp(56)).apply { marginEnd = dp(8) })
        alt.addView(rotaDugme, LinearLayout.LayoutParams(-2, dp(56)))
        kok.addView(alt, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(dp(16), 0, dp(16), dp(ALT_MENU + 14)) })

        // Alt menu: ana ekrandakiyle ayni, burada da sabit (Harita secili)
        val menu = LinearLayout(this).apply {
            tag = "altMenu"; setBackgroundColor(Color.parseColor("#12131A")); gravity = Gravity.CENTER_VERTICAL; elevation = dp(8).toFloat()
        }
        fun oge(ad: String, etiket: String, ikon: Int) {
            val on = ad == "harita"
            val hucre = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; tag = "menu-$ad"; contentDescription = etiket
                setOnClickListener {
                    if (ad == "harita") return@setOnClickListener
                    startActivity(android.content.Intent(this@HaritaActivity, MainActivity::class.java).putExtra("sekme", ad)
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP))
                    finish()
                    overridePendingTransition(0, 0)
                }
            }
            val hap = FrameLayout(this).apply { if (on) background = kutu(Color.parseColor("#33FFC93C"), 99) }
            hap.addView(ImageView(this).apply { setImageResource(ikon); imageTintList = ColorStateList.valueOf(if (on) SARI else SOLUK) },
                FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
            hucre.addView(hap, LinearLayout.LayoutParams(dp(56), dp(30)).apply { gravity = Gravity.CENTER_HORIZONTAL })
            hucre.addView(yazi(etiket, 11f, if (on) SARI else SOLUK, true).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(2) })
            menu.addView(hucre, LinearLayout.LayoutParams(0, -1, 1f))
        }
        oge("sohbet", "Sohbet", R.drawable.i_mik)
        oge("harita", "Harita", R.drawable.i_harita)
        oge("grup", "Grup", R.drawable.i_grup)
        oge("rotalar", "Rotalar", R.drawable.i_rota)
        oge("ayarlar", "Ayarlar", R.drawable.i_daha)
        kok.addView(menu, FrameLayout.LayoutParams(-1, dp(ALT_MENU), Gravity.BOTTOM))

        // Alt panel: son hizli mesajlar ve odadakiler yan yana (yolda buradan takip)
        val panel = LinearLayout(this).apply {
            tag = "haritaPanel"
            orientation = LinearLayout.VERTICAL
            background = kutu(Color.parseColor("#E60E0F14"), 18)
            elevation = dp(6).toFloat()
        }
        // Haritadan da: acil yardim, mola, hazir mesajlar
        val islem = LinearLayout(this).apply { tag = "haritaIslem"; setPadding(dp(8), dp(8), dp(8), 0) }
        fun islemDugme(m: String, zemin: Int, etiket: String, tikla: () -> Unit) = yazi(m, 13f, BEYAZ, true).apply {
            tag = etiket; gravity = Gravity.CENTER; setPadding(0, dp(9), 0, dp(9))
            background = RippleDrawable(ColorStateList.valueOf(Color.parseColor("#33FFFFFF")), kutu(zemin, 99), null)
            setOnClickListener { tikla() }
        }
        islem.addView(islemDugme("🆘 Acil", Color.parseColor("#E5322D"), "haritaAcil") { acilSor() }, LinearLayout.LayoutParams(0, -2, 1f))
        islem.addView(islemDugme("☕ Mola", YUZEY, "haritaMola") { servis(SesServisi.MOLA) }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(6) })
        islem.addView(islemDugme("📢 Mesaj", YUZEY, "haritaMesaj") { mesajSec() }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(6) })
        panel.addView(islem)
        panel.addView(mesajListe.gorunum)
        panel.addView(kisiSerit.gorunum)
        kok.addView(panel, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(dp(12), 0, dp(12), dp(ALT_MENU + 84)) })
        setContentView(kok)
        kok.sistemBosluguVer()
        if (intent.getBooleanExtra("rotaEkle", false)) kok.post { rotaPenceresi() }

        gHarita?.getMapAsync { g ->
            gm = g
            g.uiSettings.isCompassEnabled = true
            g.uiSettings.isRotateGesturesEnabled = false
            g.uiSettings.isMapToolbarEnabled = false
            g.uiSettings.isZoomControlsEnabled = false
            g.isTrafficEnabled = getSharedPreferences(Giris.KAYIT, MODE_PRIVATE).getBoolean("googleTrafik", true)
            g.moveCamera(com.google.android.gms.maps.CameraUpdateFactory.newLatLngZoom(com.google.android.gms.maps.model.LatLng(41.01, 28.98), 10f))
            // Ust kart ve alt panel haritayi ortuyor: kamera gorunen alana gore ortalansin
            g.setPadding(0, dp(80), 0, dp(250))
            g.setOnCameraMoveStartedListener { n -> if (n == com.google.android.gms.maps.GoogleMap.OnCameraMoveStartedListener.REASON_GESTURE) takip = false }
            gCizim.temizle()
            ciz()
        }
        harita?.getMapAsync { m ->
            mlHarita = m
            m.uiSettings.isCompassEnabled = true
            m.uiSettings.isRotateGesturesEnabled = false
            m.addOnCameraMoveStartedListener { n -> if (n == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) takip = false }
            m.cameraPosition = org.maplibre.android.camera.CameraPosition.Builder().target(LatLng(41.01, 28.98)).zoom(10.0).build()
            m.setStyle(Style.Builder().fromUri(STIL)) { s ->
                stil = s
                cizim.kur(s)
                ciz()
            }
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                val basladi = KonumTakip.baslat(applicationContext)
                try {
                    while (true) {
                        ciz()
                        val d = SesServisi.durum.value
                        kisiSerit.goster((if (d.bagli) d.kisiler else emptyList()) + RotaDeneme.kisiler.value)
                        mesajListe.goster(SesServisi.mesajlar.value.filter { System.currentTimeMillis() - it.zaman < 30 * 60_000L })
                        delay(1000)
                    }
                } finally {
                    if (basladi) KonumTakip.birak()
                }
            }
        }
    }

    // ---------- Katmanlar ----------

    private fun ciz() {
        val s = stil
        val r = SesServisi.rota.value
        val d = SesServisi.durum.value
        val g = gm
        gCizim.yon = HaritaYonu.gidis()
        if (takip && KonumTakip.benim.value != null) takipEt()
        if (g != null) {
            if (gCizim.guncelle(g)) ilkKamera = false
            if (!ilkKamera) {
                ilkKamera = true
                if (r != null) rotayiGoster() else if (KonumTakip.benim.value != null) beniGoster() else ilkKamera = false
            }
        }
        if (s != null) {
            if (cizim.guncelle(s)) ilkKamera = false
            if (!ilkKamera) {
                ilkKamera = true
                if (r != null) rotayiGoster() else if (KonumTakip.benim.value != null) beniGoster() else ilkKamera = false
            }
        }

        val (b1, b2) = cizim.bilgi()
        baslik.text = b1
        altBaslik.text = b2
        rotaDugme.visibility = if (d.yonetebilir) View.VISIBLE else View.INVISIBLE
        bitirDugme.visibility = if (d.yonetebilir && d.bagli && r != null) View.VISIBLE else View.GONE
        mikDugme.visibility = if (d.acik) View.VISIBLE else View.INVISIBLE
        mikDugme.background = RippleDrawable(
            ColorStateList.valueOf(Color.parseColor("#33000000")),
            GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(if (d.sessiz) KIRMIZI else SARI) }, null,
        )
        mikIkon.setImageResource(if (d.sessiz) R.drawable.i_mik_kapali else R.drawable.i_mik)
        mikIkon.imageTintList = ColorStateList.valueOf(if (d.sessiz) BEYAZ else ZEMIN)
    }

    /** Seni ortalar ve saniyede bir izler; harita elle kaydirilinca durur, ◎ ile geri gelir. */
    private var takip = false

    private fun takipEt() {
        val ben = KonumTakip.benim.value ?: return
        gm?.let { g ->
            g.animateCamera(com.google.android.gms.maps.CameraUpdateFactory.newCameraPosition(
                com.google.android.gms.maps.model.CameraPosition.Builder().target(com.google.android.gms.maps.model.LatLng(ben.lat, ben.lon))
                    .zoom(g.cameraPosition.zoom.coerceAtLeast(15f)).bearing(HaritaYonu.kamera(this)).tilt(HaritaYonu.egim(this)).build()), 900, null)
            return
        }
        val m = mlHarita ?: return
        m.easeCamera(CameraUpdateFactory.newCameraPosition(org.maplibre.android.camera.CameraPosition.Builder().target(LatLng(ben.lat, ben.lon))
            .zoom(m.cameraPosition.zoom.coerceAtLeast(14.5)).bearing(HaritaYonu.kamera(this).toDouble()).tilt(HaritaYonu.egim(this).toDouble()).build()), 900)
    }

    /** Test icin. */
    internal val kameraYonu: Float? get() = gm?.cameraPosition?.bearing ?: mlHarita?.cameraPosition?.bearing?.toFloat()

    private fun rotayiGoster() {
        takip = false
        gm?.let { gCizim.rotayiGoster(it, dp(70)); return }
        val m = mlHarita ?: return
        val r = SesServisi.rota.value ?: return
        val b = LatLngBounds.Builder()
        r.cizgi.ifEmpty { r.duraklar }.forEach { b.include(LatLng(it.lat, it.lon)) }
        try { m.easeCamera(CameraUpdateFactory.newLatLngBounds(b.build(), dp(70))) } catch (e: Exception) { }
    }

    private fun beniGoster() {
        if (gm == null && mlHarita == null) return
        if (KonumTakip.benim.value == null) return Toast.makeText(this, "Konumun henüz bilinmiyor", Toast.LENGTH_SHORT).show()
        takip = true
        takipEt()
    }

    private fun herkesiGoster() {
        takip = false
        val hepsi = cizim.kisiOzellikleri().map { it.second } + SesServisi.rota.value?.duraklar.orEmpty()
        gm?.let { g ->
            when {
                hepsi.isEmpty() -> return
                hepsi.size == 1 -> g.animateCamera(com.google.android.gms.maps.CameraUpdateFactory.newLatLngZoom(com.google.android.gms.maps.model.LatLng(hepsi[0].lat, hepsi[0].lon), 14.5f))
                else -> gCizim.sinirlaGit(g, hepsi, dp(70))
            }
            return
        }
        val m = mlHarita ?: return
        when {
            hepsi.isEmpty() -> return
            hepsi.size == 1 -> m.easeCamera(CameraUpdateFactory.newLatLngZoom(LatLng(hepsi[0].lat, hepsi[0].lon), 14.0))
            else -> {
                val b = LatLngBounds.Builder()
                hepsi.forEach { b.include(LatLng(it.lat, it.lon)) }
                try { m.easeCamera(CameraUpdateFactory.newLatLngBounds(b.build(), dp(70))) } catch (e: Exception) { }
            }
        }
    }

    // ---------- Rota yukleme (yonetici ve yetkili) ----------

    private fun rotaPenceresi() {
        val d = SesServisi.durum.value
        if (!d.bagli) return Toast.makeText(this, "Rota yüklemek için önce sohbete bağlan", Toast.LENGTH_LONG).show()
        val alan = EditText(this).apply {
            tag = "rotaLinki"
            hint = "Yandex ya da Google Haritalar yol tarifi linki"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 3
            val pano = getSystemService(ClipboardManager::class.java).primaryClip
            pano?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()?.takeIf { it.contains("http") }?.let { setText(it) }
        }
        val kutu = LinearLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(alan) }
        android.app.AlertDialog.Builder(this)
            .setTitle("Rota yükle")
            .setMessage("Haritalar uygulamasında yol tarifi yap, Paylaş → Bağlantıyı kopyala de, buraya yapıştır.")
            .setView(kutu)
            .setPositiveButton("Herkese gönder") { _, _ -> rotaYukle(alan.text.toString()) }
            .setNeutralButton("Rotalarım") { _, _ -> RotaIsleri.listeGoster(this, lifecycleScope) }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    private fun rotaYukle(metin: String) {
        if (metin.isBlank()) return
        val d = SesServisi.durum.value
        val ben = d.kisiler.firstOrNull { it.ben }
        Toast.makeText(this, "Rota hazırlanıyor…", Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            val sonuc = withContext(Dispatchers.IO) { Yol.hazirla(metin, ben?.kimlik.orEmpty(), getSharedPreferences(Giris.KAYIT, MODE_PRIVATE).getString("ad", "").orEmpty()) }
            val r = sonuc.rota ?: return@launch Toast.makeText(this@HaritaActivity, sonuc.hata, Toast.LENGTH_LONG).show()
            val hata = withContext(Dispatchers.IO) { OdaYazici.yaz(this@HaritaActivity) { it.copy(rota = r) } }
            Toast.makeText(
                this@HaritaActivity,
                when {
                    hata != null -> "Olmadı: $hata"
                    sonuc.yolaOturdu -> "Rota yola oturtuldu ve herkese gönderildi"
                    else -> "Rota gönderildi (yol bulunamadı, duraklar düz çizgiyle birleşti)"
                },
                Toast.LENGTH_LONG,
            ).show()
        }
    }

    // ---------- Yardimcilar ----------

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun kutu(renk: Int, kose: Int) = GradientDrawable().apply { setColor(renk); cornerRadius = dp(kose).toFloat() }
    private fun yazi(m: String, boy: Float, renk: Int, kalin: Boolean = false) = TextView(this).apply {
        text = m
        textSize = boy
        setTextColor(renk)
        typeface = Typeface.create(if (kalin) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)
    }
    private fun yuvarlak(isaret: String, aciklama: String, tikla: () -> Unit) = TextView(this).apply {
        text = isaret
        contentDescription = aciklama
        textSize = 20f
        gravity = Gravity.CENTER
        setTextColor(BEYAZ)
        elevation = dp(6).toFloat()
        background = RippleDrawable(ColorStateList.valueOf(Color.parseColor("#33FFFFFF")),
            GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(ZEMIN) }, null)
        setOnClickListener { tikla() }
    }

    override fun onStart() { super.onStart(); harita?.onStart(); gHarita?.onStart() }
    override fun onResume() { super.onResume(); harita?.onResume(); gHarita?.onResume() }
    override fun onPause() { harita?.onPause(); gHarita?.onPause(); super.onPause() }
    override fun onStop() { harita?.onStop(); gHarita?.onStop(); super.onStop() }
    override fun onLowMemory() { super.onLowMemory(); harita?.onLowMemory(); gHarita?.onLowMemory() }
    override fun onDestroy() { harita?.onDestroy(); gHarita?.onDestroy(); super.onDestroy() }
    override fun onSaveInstanceState(outState: Bundle) { super.onSaveInstanceState(outState); harita?.onSaveInstanceState(outState); gHarita?.onSaveInstanceState(outState) }

    companion object {
        const val STIL = "https://tiles.openfreemap.org/styles/liberty"
        const val ESKI_MS = 60_000L
    }
}
