package com.daltoncycles.interkom

import android.Manifest
import android.app.Presentation
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Surface
import androidx.car.app.AppManager
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.MessageInfo
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.validation.HostValidator
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

/** Android Auto / Carpuride: navigasyon uygulamasi olarak harita + sohbet dugmeleri. */
class AracServisi : CarAppService() {
    // Dagitilan surumde sadece Google'in gercek Android Auto uygulamalari baglanabilir
    // (telefondaki baska bir uygulama araç ekranı gibi davranıp acil mesaj gönderemesin).
    override fun createHostValidator(): HostValidator =
        if (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) HostValidator.ALLOW_ALL_HOSTS_VALIDATOR
        else HostValidator.Builder(applicationContext).addAllowedHosts(androidx.car.app.R.array.hosts_allowlist_sample).build()

    override fun onCreateSession(): Session = object : Session() {
        override fun onCreateScreen(intent: Intent): Screen = AracEkrani(carContext)
    }
}

class AracEkrani(ctx: CarContext) : Screen(ctx), DefaultLifecycleObserver {
    private val harita = AracHaritasi(ctx)
    private var sonYenileme = 0L

    init {
        lifecycle.addObserver(this)
        lifecycleScope.launch { SesServisi.durum.collect { invalidate() } }
        lifecycleScope.launch { SesServisi.acil.collect { invalidate() } }
        // Kaza algilaninca harita yerine buyuk geri sayim + İyiyim ekrani
        lifecycleScope.launch {
            SesServisi.kaza.collect { k ->
                val sm = carContext.getCarService(androidx.car.app.ScreenManager::class.java)
                if (k != null && sm.top !is KazaEkrani) sm.push(KazaEkrani(carContext))
            }
        }
        // Sonraki durak yazisi konuma gore degisir: birkac saniyede bir yenile.
        lifecycleScope.launch {
            while (true) {
                delay(3000)
                invalidate()
            }
        }
    }

    override fun onCreate(owner: LifecycleOwner) {
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(object : SurfaceCallback {
            override fun onSurfaceAvailable(c: SurfaceContainer) {
                val s = c.surface ?: return
                harita.baslat(s, c.width, c.height, c.dpi)
            }
            override fun onVisibleAreaChanged(alan: Rect) { harita.gorunenAlan = alan }
            override fun onStableAreaChanged(alan: Rect) { harita.gorunenAlan = alan }
            override fun onSurfaceDestroyed(c: SurfaceContainer) { harita.kapat() }
        })
    }

    override fun onDestroy(owner: LifecycleOwner) { harita.kapat() }

    private fun baglan() {
        val g = Giris.kayitli(carContext)
        val ad = carContext.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).getString("ad", "").orEmpty()
        if (g == null || (g is Giris.Yonetici && ad.isEmpty())) {
            return CarToast.makeText(carContext, "Önce telefonda uygulamayı aç, adını ve davet kodunu gir", CarToast.LENGTH_LONG).show()
        }
        val izin = ContextCompat.checkSelfPermission(carContext, Manifest.permission.RECORD_AUDIO)
        if (izin != PackageManager.PERMISSION_GRANTED) {
            return CarToast.makeText(carContext, "Önce telefonda uygulamayı aç ve mikrofon iznini ver", CarToast.LENGTH_LONG).show()
        }
        try {
            ContextCompat.startForegroundService(
                carContext,
                Intent(carContext, SesServisi::class.java).setAction(SesServisi.BAGLAN)
                    .putExtra("kod", Giris.kod(g)).putExtra("ad", ad),
            )
        } catch (e: Exception) {
            CarToast.makeText(carContext, "Bağlanamadı, telefondan bağlan", CarToast.LENGTH_LONG).show()
        }
    }

    private fun komut(eylem: String) {
        carContext.startService(Intent(carContext, SesServisi::class.java).setAction(eylem))
    }

    override fun onGetTemplate(): Template {
        sonYenileme = System.currentTimeMillis()
        return sablon(
            carContext, SesServisi.durum.value, HaritaCizim(carContext).bilgi(), carContext.carAppApiLevel,
            baglan = { baglan() },
            ayril = { komut(SesServisi.CIKIS) },
            mikrofon = { komut(SesServisi.SESSIZ) },
            harita = harita,
            acil = SesServisi.acil.value,
            yardim = { yardimSor() },
            mola = {
                ContextCompat.startForegroundService(carContext, Intent(carContext, SesServisi::class.java).setAction(SesServisi.MOLA))
                CarToast.makeText(carContext, "Mola isteği gönderildi", CarToast.LENGTH_SHORT).show()
            },
        )
    }

    private fun yardimSor() {
        if (!SesServisi.durum.value.bagli) {
            return CarToast.makeText(carContext, "Acil mesaj için önce kanala bağlan", CarToast.LENGTH_LONG).show()
        }
        screenManager.push(YardimOnayEkrani(carContext))
    }

    companion object {
        private fun ikon(ctx: Context, id: Int, renk: CarColor = CarColor.DEFAULT) =
            CarIcon.Builder(IconCompat.createWithResource(ctx, id)).setTint(renk).build()

        /** Arac ekraninin sablonu (test edilebilsin diye ayri). */
        fun sablon(
            ctx: Context, d: Durum, bilgi: Pair<String, String>, apiSeviye: Int,
            baglan: () -> Unit, ayril: () -> Unit, mikrofon: () -> Unit, harita: AracHaritasi?,
            acil: Map<String, AcilDurum> = emptyMap(),
            yardim: () -> Unit = {},
            mola: () -> Unit = {},
        ): Template {
            val ust = ActionStrip.Builder()
            if (d.acik) {
                ust.addAction(
                    Action.Builder()
                        .setIcon(ikon(ctx, if (d.sessiz) R.drawable.i_mik_kapali else R.drawable.i_mik, if (d.sessiz) CarColor.RED else CarColor.GREEN))
                        .setOnClickListener { mikrofon() }.build(),
                )
                ust.addAction(Action.Builder().setIcon(ikon(ctx, R.drawable.i_acil, CarColor.RED)).setOnClickListener { yardim() }.build())
                ust.addAction(Action.Builder().setIcon(ikon(ctx, R.drawable.i_mola, CarColor.YELLOW)).setOnClickListener { mola() }.build())
                ust.addAction(Action.Builder().setTitle("Çıkış").setOnClickListener { ayril() }.build())
            } else {
                ust.addAction(Action.Builder().setTitle("Bağlan").setOnClickListener { baglan() }.build())
            }
            val durumYazi = when {
                !d.acik -> "Sohbete bağlı değil"
                !d.bagli -> d.mesaj
                else -> "${d.kisiler.size} kişi" + if (d.sessiz) " · mikrofon kapalı" else ""
            }
            val b = NavigationTemplate.Builder()
                .setActionStrip(ust.build())
                .setNavigationInfo(
                    if (acil.isEmpty()) MessageInfo.Builder(bilgi.first).setText(bilgi.second + "\n" + durumYazi).build()
                    else MessageInfo.Builder(acilYazi(acil)).setText("Konumu haritada\n" + durumYazi).build(),
                )
            if (apiSeviye >= 2) {
                b.setMapActionStrip(
                    ActionStrip.Builder()
                        .addAction(Action.Builder().setIcon(ikon(ctx, R.drawable.i_arti)).setOnClickListener { harita?.yakinlas(1.0) }.build())
                        .addAction(Action.Builder().setIcon(ikon(ctx, R.drawable.i_eksi)).setOnClickListener { harita?.yakinlas(-1.0) }.build())
                        .addAction(Action.Builder().setIcon(ikon(ctx, R.drawable.i_konum)).setOnClickListener { harita?.beniTakipEt() }.build())
                        .addAction(Action.Builder().setIcon(ikon(ctx, R.drawable.i_rota)).setOnClickListener { harita?.rotayiGoster() }.build())
                        .build(),
                )
            }
            return b.build()
        }

        fun acilYazi(acil: Map<String, AcilDurum>): String {
            val yardim = acil.values.filter { it.yardim && !it.prova }
            val kaza = acil.values.filter { !it.yardim && !it.prova }
            val parca = mutableListOf<String>()
            if (yardim.isNotEmpty()) parca += "🆘 " + yardim.joinToString(", ") { it.ad } + " acil yardım istiyor"
            if (kaza.isNotEmpty()) parca += "⚠ " + kaza.joinToString(", ") { it.ad } + " kaza yapmış olabilir"
            if (parca.isEmpty()) parca += "PROVA: " + acil.values.joinToString(", ") { it.ad } + " kaza provası yapıyor"
            return parca.joinToString(" · ")
        }

        /** Acil yardim onay ekrani (yanlislikla basilmasin). */
        fun yardimOnaySablonu(gonder: () -> Unit, vazgec: () -> Unit): Template =
            MessageTemplate.Builder("Gruptaki herkese \"acil durum var\" mesajı ve konumun gidecek.")
                .setTitle("🆘 Acil yardım gönderilsin mi?")
                .addAction(Action.Builder().setTitle("Gönder").setBackgroundColor(CarColor.RED).setOnClickListener { gonder() }.build())
                .addAction(Action.Builder().setTitle("Vazgeç").setOnClickListener { vazgec() }.build())
                .build()

        /** Kaza geri sayim ekrani: kocaman İyiyim dugmesi. */
        fun kazaSablonu(ctx: Context, k: KazaDurumu, iyiyim: () -> Unit): Template {
            val on = if (k.prova) "PROVA · " else ""
            val metin = when {
                k.yardim -> "Gruba acil yardım mesajı ve konumun gitti.\nSorun çözülünce aşağıya bas."
                !k.gonderildi && k.prova -> "${k.kalan} saniye. Prova: kimseye mesaj gitmeyecek.\nİptal için İyiyim'e bas ya da interkomda sesi aç/kıs."
                !k.gonderildi -> "${k.kalan} saniye sonra gruba ve acil kişilere haber verilecek.\nİyiysen İyiyim'e bas ya da interkomda sesi aç/kıs."
                k.prova -> "Prova bitti, kimseye mesaj gitmedi.\nGerçek kazada şimdi gruba ve acil kişilere haber giderdi."
                else -> "Gruba ve acil kişilere haber verildi.\nYanlış alarmsa İyiyim'e bas."
            }
            val baslik = when {
                k.yardim -> "🆘 Acil yardım istendi"
                k.gonderildi && k.prova -> "Prova bitti"
                k.gonderildi -> "Haber verildi"
                else -> "Kaza algılandı · ${k.kalan} sn"
            }
            val dugme = when {
                k.yardim -> "Sorun çözüldü"
                k.prova && k.gonderildi -> "Tamam"
                else -> "İyiyim"
            }
            return MessageTemplate.Builder(metin)
                .setTitle(on + baslik)
                .addAction(
                    Action.Builder().setTitle(dugme).setBackgroundColor(CarColor.GREEN)
                        .setOnClickListener { iyiyim() }.build(),
                )
                .build()
        }
    }
}

class YardimOnayEkrani(ctx: CarContext) : Screen(ctx) {
    override fun onGetTemplate(): Template = AracEkrani.yardimOnaySablonu(
        gonder = {
            finish()
            carContext.startService(Intent(carContext, SesServisi::class.java).setAction(SesServisi.ACIL_YARDIM))
        },
        vazgec = { finish() },
    )
}

class KazaEkrani(ctx: CarContext) : Screen(ctx) {
    init {
        lifecycleScope.launch {
            SesServisi.kaza.collect { k -> if (k == null) finish() else invalidate() }
        }
    }

    override fun onGetTemplate(): Template {
        val k = SesServisi.kaza.value ?: KazaDurumu(0, true)
        return AracEkrani.kazaSablonu(carContext, k) {
            carContext.startService(Intent(carContext, SesServisi::class.java).setAction(SesServisi.KAZA_IPTAL))
        }
    }
}

/**
 * Arac ekranindaki yuzeye MapLibre haritasini cizer.
 * Yuzey bir sanal ekrana baglanir, harita o ekranda gosterilir.
 */
class AracHaritasi(private val ctx: Context) {
    private var ekran: VirtualDisplay? = null
    private var sunum: Presentation? = null
    private var gorunum: MapView? = null
    private var mh: MapLibreMap? = null
    private var stil: Style? = null
    private val cizim = HaritaCizim(ctx)
    private var gV: com.google.android.gms.maps.MapView? = null
    private var gm: com.google.android.gms.maps.GoogleMap? = null
    private val gCizim by lazy { GoogleCizim(ctx, cizim) }
    private val el = Handler(Looper.getMainLooper())
    private var konumAcik = false
    private var takip = true
    private var ilk = true
    private var yakinlik = 14.5
    var gorunenAlan: Rect? = null

    private val dongu = object : Runnable {
        override fun run() {
            ciz()
            el.postDelayed(this, 1000)
        }
    }

    fun baslat(yuzey: Surface, en: Int, boy: Int, dpi: Int) {
        kapat()
        Log.i("Daltoncycles", "arac haritasi: ${en}x$boy dpi=$dpi")
        MapLibre.getInstance(ctx)
        val dm = ctx.getSystemService(DisplayManager::class.java)
        val vd = dm.createVirtualDisplay("daltoncycles-harita", en, boy, dpi, yuzey, DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY)
        ekran = vd
        val p = Presentation(ctx, vd.display)
        if (BuildConfig.GOOGLE_HARITA) { googleBaslat(p); return }
        val m = MapView(p.context)
        p.setContentView(m)
        m.onCreate(null)
        m.onStart()
        m.onResume()
        p.show()
        sunum = p
        gorunum = m
        konumAcik = KonumTakip.baslat(ctx.applicationContext)
        ilk = true
        m.getMapAsync { harita ->
            mh = harita
            harita.uiSettings.isLogoEnabled = false
            harita.uiSettings.isAttributionEnabled = false
            harita.uiSettings.isCompassEnabled = false
            harita.cameraPosition = org.maplibre.android.camera.CameraPosition.Builder().target(LatLng(41.01, 28.98)).zoom(10.0).build()
            harita.setStyle(Style.Builder().fromUri(HaritaActivity.STIL)) { s ->
                stil = s
                cizim.kur(s)
                el.removeCallbacks(dongu)
                el.post(dongu)
            }
        }
    }

    private fun googleBaslat(p: Presentation) {
        val g = com.google.android.gms.maps.MapView(p.context, com.google.android.gms.maps.GoogleMapOptions().textureMode(true))
        p.setContentView(g)
        g.onCreate(null)
        g.onStart()
        g.onResume()
        p.show()
        sunum = p
        gV = g
        konumAcik = KonumTakip.baslat(ctx.applicationContext)
        ilk = true
        g.getMapAsync { harita ->
            gm = harita
            harita.uiSettings.setAllGesturesEnabled(false)
            harita.uiSettings.isMapToolbarEnabled = false
            harita.uiSettings.isCompassEnabled = false
            harita.uiSettings.isZoomControlsEnabled = false
            harita.isTrafficEnabled = true
            harita.moveCamera(com.google.android.gms.maps.CameraUpdateFactory.newLatLngZoom(com.google.android.gms.maps.model.LatLng(41.01, 28.98), 10f))
            gCizim.temizle()
            el.removeCallbacks(dongu)
            el.post(dongu)
        }
    }

    private fun googleCiz(g: com.google.android.gms.maps.GoogleMap) {
        if (gCizim.guncelle(g)) ilk = true
        val ben = KonumTakip.benim.value
        when {
            takip && ben != null -> {
                g.animateCamera(com.google.android.gms.maps.CameraUpdateFactory.newLatLngZoom(com.google.android.gms.maps.model.LatLng(ben.lat, ben.lon), yakinlik.toFloat()), 800, null)
                ilk = false
            }
            ilk -> {
                val c = cizim.cerceve()
                if (c != null) {
                    val b = com.google.android.gms.maps.model.LatLngBounds.Builder()
                    b.include(com.google.android.gms.maps.model.LatLng(c.latitudeNorth, c.longitudeEast))
                    b.include(com.google.android.gms.maps.model.LatLng(c.latitudeSouth, c.longitudeWest))
                    try { g.moveCamera(com.google.android.gms.maps.CameraUpdateFactory.newLatLngBounds(b.build(), 60)) } catch (e: Exception) { }
                    ilk = false
                }
            }
        }
    }

    private fun bosluk(): IntArray {
        val a = gorunenAlan
        val v = gorunum
        if (a == null || v == null || v.width == 0) return intArrayOf(40, 40, 40, 40)
        return intArrayOf(a.left + 30, a.top + 30, maxOf(30, v.width - a.right + 30), maxOf(30, v.height - a.bottom + 30))
    }

    private fun ciz() {
        gm?.let { googleCiz(it); return }
        val s = stil ?: return
        val degisti = cizim.guncelle(s)
        if (degisti) ilk = true
        val m = mh ?: return
        val ben = KonumTakip.benim.value
        when {
            takip && ben != null -> {
                m.easeCamera(CameraUpdateFactory.newLatLngZoom(LatLng(ben.lat, ben.lon), yakinlik), 800)
                ilk = false
            }
            ilk -> {
                val c = cizim.cerceve()
                if (c != null) {
                    val p = bosluk()
                    m.moveCamera(CameraUpdateFactory.newLatLngBounds(c, p[0], p[1], p[2], p[3]))
                    ilk = false
                }
            }
        }
    }

    fun yakinlas(fark: Double) {
        gm?.let { g ->
            yakinlik = (g.cameraPosition.zoom + fark).coerceIn(5.0, 18.0)
            if (!takip) g.animateCamera(com.google.android.gms.maps.CameraUpdateFactory.zoomTo(yakinlik.toFloat()), 300, null)
            return
        }
        val m = mh ?: return
        yakinlik = (m.cameraPosition.zoom + fark).coerceIn(5.0, 18.0)
        if (!takip) m.easeCamera(CameraUpdateFactory.zoomTo(yakinlik), 300)
    }

    fun beniTakipEt() {
        takip = true
        ciz()
    }

    fun rotayiGoster() {
        takip = false
        ilk = true
        ciz()
    }

    fun kapat() {
        el.removeCallbacks(dongu)
        gorunum?.let {
            try { it.onPause(); it.onStop(); it.onDestroy() } catch (e: Exception) { }
        }
        gV?.let { try { it.onPause(); it.onStop(); it.onDestroy() } catch (e: Exception) { } }
        gV = null; gm = null; gCizim.temizle()
        try { sunum?.dismiss() } catch (e: Exception) { }
        ekran?.release()
        if (konumAcik) KonumTakip.birak()
        konumAcik = false
        gorunum = null; sunum = null; ekran = null; mh = null; stil = null
    }
}
