package com.daltoncycles.interkom

import android.Manifest
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlin.math.max
import kotlin.math.roundToInt
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val ZEMIN = Color.parseColor("#0E0F14")
private val YUZEY = Color.parseColor("#1A1C25")
private val YUZEY2 = Color.parseColor("#232634")
private val CIZGI = Color.parseColor("#2C3042")
private val SARI = Color.parseColor("#FFC93C")
private val SARI_SOLUK = Color.parseColor("#1FFFC93C")
private val KIRMIZI = Color.parseColor("#FF5A5F")
private val KIRMIZI_SOLUK = Color.parseColor("#24FF5A5F")
private val BEYAZ = Color.parseColor("#F5F5F7")
private val SOLUK = Color.parseColor("#8A8FA3")
private val YESIL = Color.parseColor("#3DDC84")
private val KOYU = Color.parseColor("#0E0F14")

class MainActivity : ComponentActivity() {
    // Ayarlar sayfasi
    private lateinit var ad: EditText
    private lateinit var sunucu: EditText
    private lateinit var anahtar: EditText
    private lateinit var gizli: EditText
    private lateinit var gelismis: LinearLayout
    private lateinit var gelismisAc: TextView
    private lateinit var girisKutusu: LinearLayout
    private lateinit var oturumKutusu: LinearLayout
    private lateinit var girisKullanici: EditText
    private lateinit var girisSifre: EditText
    private lateinit var yetkiliSec: android.widget.Switch
    private var yanlisDeneme = 0
    private var kilitBitis = 0L
    private lateinit var kodDurumu: TextView
    private lateinit var kodDugme: TextView
    // Ana ekran
    private lateinit var rozet: TextView
    private lateinit var davetUst: View
    private lateinit var yoneticiEtiket: View
    private lateinit var gerideKutu: LinearLayout
    private lateinit var gerideCubuk: android.widget.SeekBar
    private lateinit var guncelleme: TextView
    private lateinit var yorunge: Yorunge
    private lateinit var karsilama: LinearLayout
    private lateinit var secimPerde: LinearLayout
    private lateinit var kapatDugme: TextView
    private lateinit var buyukAd: TextView
    private lateinit var sunucuDurum: TextView
    private lateinit var durumYazi: TextView
    private lateinit var hat: TextView
    private lateinit var rotaSerit: TextView
    private lateinit var rotaSatiri: LinearLayout
    private lateinit var rotaBitir: TextView
    private lateinit var kisilerDugme: FrameLayout
    private lateinit var mikrofon: FrameLayout
    private lateinit var mikrofonIkon: ImageView
    private lateinit var mikrofonYazi: TextView
    private lateinit var baglan: FrameLayout
    private lateinit var baglanYazi: TextView
    private lateinit var baglanIkon: ImageView
    // Alt sayfalar
    private lateinit var perde: View
    private lateinit var ayarSayfa: LinearLayout
    private lateinit var davetSayfa: LinearLayout
    private lateinit var davetYetkiliSatir: View
    private lateinit var kisiSayfa: LinearLayout
    private lateinit var odalarSayfa: LinearLayout
    private lateinit var odalarListe: LinearLayout
    private lateinit var hizliSayfa: LinearLayout
    private lateinit var hizliDugme: TextView
    private lateinit var yasakListe: LinearLayout
    private lateinit var tasimaSayfa: LinearLayout
    private lateinit var sesListe: LinearLayout
    private lateinit var sesBolumu: LinearLayout
    private lateinit var uyeOdaDugme: View
    private lateinit var konusuncaSec: android.widget.Switch
    private lateinit var hassasiyetKutusu: LinearLayout
    private lateinit var hassasiyetCubuk: android.widget.SeekBar
    private lateinit var olcer: Olcer
    private lateinit var olcerYazi: TextView
    private lateinit var adresYazi: TextView
    private lateinit var adresOtomatik: android.widget.Switch
    private var secilenOlay: Sesler.Olay? = null
    private var sonAdresYenileme = 0L
    private var dinleyici: android.media.MediaPlayer? = null
    private val sesSec = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val o = secilenOlay
        if (uri != null && o != null) sesKaydet(o, uri)
    }
    private lateinit var davetAd: EditText
    private lateinit var davetForm: LinearLayout
    private lateinit var davetAdimlar: LinearLayout
    private lateinit var davetKimYazi: TextView
    private val davetAdimDugmeleri = mutableListOf<TextView>()
    private var davetMesajlari: List<String> = emptyList()
    private val davetGonderildi = BooleanArray(3)
    private lateinit var kisiBaslik: TextView
    private lateinit var kisiListe: LinearLayout
    private var acikSayfa: View? = null
    private lateinit var hizYazi: TextView
    private lateinit var aramaKutusu: LinearLayout
    private lateinit var kisayolSatiri: LinearLayout
    private lateinit var sagKatman: View
    private lateinit var altPanel: View
    private lateinit var sosDugme: TextView
    private lateinit var kisiCip: TextView
    private lateinit var rotaOlusturDugme: TextView
    private lateinit var odaCip: TextView
    private lateinit var rolCip: TextView
    private lateinit var navKart: LinearLayout
    private lateinit var navOk: TextView
    private lateinit var navMesafe: TextView
    private lateinit var navTalimat: TextView
    private lateinit var navSonraki: TextView
    private lateinit var navSes: TextView
    private lateinit var navAlt: TextView
    private lateinit var aramaSatiriV: View
    private lateinit var ortaAlan: FrameLayout
    internal var anaHarita: AnaHarita? = null
        private set
    private var benzinDugme: TextView? = null
    private var benzinKalan: TextView? = null
    private var yonDugme: FrameLayout? = null
    private fun yonIkonu() { (yonDugme?.getChildAt(0) as? ImageView)?.setImageResource(HaritaYonu.ikon(this)) }
    private var etkin = false
    private var sonHaritaGoster: Boolean? = null
    private var basladi = false
    private var rotaPencere: android.app.AlertDialog? = null
    private var konumBende = false
    private lateinit var kazaBaslik: TextView
    private lateinit var kazaHalka: GeriSayimHalkasi
    private lateinit var kazaIpucu: TextView
    private lateinit var radar: GrupRadari
    private val yonTakip = YonTakip()
    private val menuOgeleri = mutableListOf<Triple<String, ImageView, TextView>>()

    private var yeniSurum: Guncelleme.Yeni? = null
    private var indiriliyor = false
    private var sonKisiler: List<Kisi>? = null
    private var sonYonetici: Boolean? = null
    private var sonBilgi = ""
    private var hazir = false

    private val smsIzni = registerForActivityResult(ActivityResultContracts.RequestPermission()) { verildi ->
        uyar(if (verildi) "Kaza olursa bu numaraya SMS gidecek" else "SMS izni verilmedi, sadece gruba haber verilir")
    }
    private lateinit var kazaPerde: LinearLayout
    private lateinit var kazaYazi: TextView
    private lateinit var acilSerit: TextView
    private lateinit var rotaBaslaDugme: TextView
    private lateinit var molaDugme: TextView
    private lateinit var mesajSerit: TextView
    private lateinit var baslaPerde: LinearLayout
    private lateinit var fisiltiSerit: TextView
    private lateinit var trafikYazi: TextView
    private lateinit var aileDugme: TextView
    private lateinit var asistanDugme: TextView

    private val izinIste = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (izinVar(Manifest.permission.RECORD_AUDIO)) servisiBaslat()
        else uyar("Konuşmak için mikrofon izni gerekli")
    }

    private val acilis = System.currentTimeMillis()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Odalar.uygula(this, Giris.kayitli(this))
        Rol.yolcu.value = Rol.yolcuMu(this)
        window.decorView.post { rotaDaveti(intent) }
        window.statusBarColor = ZEMIN
        window.navigationBarColor = ZEMIN

        // ===== Yeni ana ekran: tam ekran harita + ustte arama + altta oda paneli =====
        val ana = FrameLayout(this)

        // Orta (arka plan): harita / yorunge / karsilama
        val orta = FrameLayout(this)
        ortaAlan = orta
        yorunge = Yorunge(this).apply { tag = "yorunge" }
        orta.addView(yorunge, FrameLayout.LayoutParams(DOLU, DOLU))
        karsilama = dikey().apply {
            gravity = Gravity.CENTER
            setPadding(dp(28), 0, dp(28), dp(120))
            visibility = View.GONE
        }
        karsilama.addView(View(this).apply { background = getDrawable(R.drawable.ikon) }, LinearLayout.LayoutParams(dp(84), dp(84)))
        karsilama.addView(yazi("Hoş geldin", 28f, BEYAZ, kalin = true).apply { gravity = Gravity.CENTER }, olcu(DOLU, SAR, ust = 24))
        karsilama.addView(
            yazi("WhatsApp'ta gelen davet mesajına uzun bas, kopyala, sonra aşağıdaki düğmeye dokun.", 15f, SOLUK)
                .apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.25f) },
            olcu(DOLU, SAR, ust = 10),
        )
        karsilama.addView(
            dugme("Daveti yapıştır", SARI, KOYU, 16f) { yapistir() }.apply { tag = "yapistir" },
            LinearLayout.LayoutParams(dp(220), dp(52)).apply { topMargin = dp(26) },
        )
        orta.addView(karsilama, FrameLayout.LayoutParams(DOLU, DOLU))
        ana.addView(orta, FrameLayout.LayoutParams(DOLU, DOLU))

        // ---- Ust katman: arama, kisayollar, rota karti, seritler ----
        val ust = dikey().apply { setPadding(dp(12), dp(10), dp(12), 0) }
        val aramaSatiri = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        aramaKutusu = LinearLayout(this).apply {
            tag = "arama"
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), 0, dp(10), 0)
            background = basilir(kutu(Color.parseColor("#F2141417"), 99))
            elevation = dp(4).toFloat()
            setOnClickListener { AramaPenceresi.ac(this@MainActivity, lifecycleScope) { aramaBitti() } }
        }
        aramaKutusu.addView(ImageView(this).apply { setImageResource(R.drawable.i_rota); imageTintList = ColorStateList.valueOf(SARI) }, LinearLayout.LayoutParams(dp(18), dp(18)))
        aramaKutusu.addView(yazi("Nereye gidiyorsun?", 15f, SOLUK).apply { setPadding(dp(10), 0, 0, 0) }, LinearLayout.LayoutParams(0, SAR, 1f))
        rozet = yazi("YÖNETİCİ", 9f, SARI, kalin = true).apply {
            tag = "rozet"; letterSpacing = 0.1f
            setPadding(dp(7), dp(3), dp(7), dp(3)); background = kutu(SARI_SOLUK, 99); visibility = View.GONE
        }
        aramaKutusu.addView(rozet, LinearLayout.LayoutParams(SAR, SAR))
        aramaSatiri.addView(aramaKutusu, LinearLayout.LayoutParams(0, dp(50), 1f))
        davetUst = ikonDugme(R.drawable.i_davet, BEYAZ, Color.parseColor("#F2141417"), 50) {
            davetForm.visibility = View.VISIBLE
            davetAdimlar.visibility = View.GONE
            sayfaAc(davetSayfa)
        }.apply { tag = "yonetim"; visibility = View.GONE; contentDescription = "Arkadaşını davet et"; elevation = dp(4).toFloat() }
        aramaSatiri.addView(davetUst, LinearLayout.LayoutParams(dp(50), dp(50)).apply { marginStart = dp(8) })
        ust.addView(aramaSatiri, olcu(DOLU, SAR))
        aramaSatiriV = aramaSatiri
        navKart = LinearLayout(this).apply {
            tag = "navKart"
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(10), dp(12))
            background = kutu(Color.parseColor("#F20B0B0D"), 22)
            elevation = dp(6).toFloat()
            visibility = View.GONE
        }
        navOk = yazi("⬆", 40f, SARI, kalin = true).apply { gravity = Gravity.CENTER }
        navKart.addView(navOk, LinearLayout.LayoutParams(dp(56), SAR))
        val navYazilar = dikey()
        navMesafe = yazi("", 26f, BEYAZ, kalin = true)
        navYazilar.addView(navMesafe)
        navTalimat = yazi("", 14f, BEYAZ).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END }
        navYazilar.addView(navTalimat)
        navSonraki = yazi("", 11f, SOLUK).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        navYazilar.addView(navSonraki, olcu(DOLU, SAR, ust = 3))
        navKart.addView(navYazilar, LinearLayout.LayoutParams(0, SAR, 1f).apply { marginStart = dp(6) })
        val navDugmeler = dikey().apply { gravity = Gravity.CENTER_HORIZONTAL }
        navSes = yazi("🔇", 18f, BEYAZ).apply {
            tag = "navSes"; gravity = Gravity.CENTER
            background = basilir(daire(YUZEY2))
            setOnClickListener {
                val yeni = !Navigasyon.sesliMi(this@MainActivity)
                Navigasyon.sesliAyarla(this@MainActivity, yeni)
                text = if (yeni) "🔊" else "🔇"
                uyar(if (yeni) "Sesli yönlendirme açık" else "Sesli yönlendirme kapalı")
            }
        }
        navDugmeler.addView(navSes, LinearLayout.LayoutParams(dp(40), dp(40)))
        navDugmeler.addView(yazi("✕", 18f, KIRMIZI, kalin = true).apply {
            tag = "navBitir"; gravity = Gravity.CENTER
            background = basilir(daire(KIRMIZI_SOLUK))
            setOnClickListener {
                android.app.AlertDialog.Builder(this@MainActivity).setTitle("Navigasyon bitsin mi?")
                    .setPositiveButton("Bitir") { _, _ -> Navigasyon.bitir() }.setNegativeButton("Devam", null).show()
            }
        }, LinearLayout.LayoutParams(dp(40), dp(40)).apply { topMargin = dp(8) })
        navKart.addView(navDugmeler, LinearLayout.LayoutParams(SAR, SAR))
        ust.addView(navKart, olcu(DOLU, SAR))

        kisayolSatiri = LinearLayout(this).apply { tag = "kisayollar" }
        ust.addView(android.widget.HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false; addView(kisayolSatiri)
        }, olcu(DOLU, SAR, ust = 8))
        kisayollariYaz()

        // Rota karti (sonraki durak + bitir)
        rotaSerit = yazi("", 15f, BEYAZ, kalin = true).apply {
            tag = "rotaSerit"
            setPadding(dp(14), dp(12), dp(14), dp(12))
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            setOnClickListener { startActivity(Intent(this@MainActivity, HaritaActivity::class.java)) }
        }
        rotaSatiri = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; visibility = View.GONE
            background = kutu(Color.parseColor("#F2141417"), 18); elevation = dp(4).toFloat()
        }
        rotaSatiri.addView(View(this).apply { background = kutu(SARI, 4) }, LinearLayout.LayoutParams(dp(5), dp(40)).apply { marginStart = dp(10) })
        rotaSatiri.addView(rotaSerit, LinearLayout.LayoutParams(0, SAR, 1f))
        rotaBitir = yazi("Bitir", 13f, KIRMIZI, kalin = true).apply {
            tag = "rotaBitir"
            setPadding(dp(14), dp(8), dp(14), dp(8))
            background = basilir(kutu(KIRMIZI_SOLUK, 99))
            setOnClickListener { RotaIsleri.bitirSor(this@MainActivity, lifecycleScope) }
        }
        rotaSatiri.addView(rotaBitir, LinearLayout.LayoutParams(SAR, SAR).apply { marginEnd = dp(10) })
        ust.addView(rotaSatiri, olcu(DOLU, SAR, ust = 8))

        guncelleme = dugme("", SARI, KOYU, 15f) { guncelleBasildi() }.apply { tag = "guncelle"; visibility = View.GONE }
        ust.addView(guncelleme, olcu(DOLU, dp(46), ust = 8))
        acilSerit = yazi("", 15f, BEYAZ, kalin = true).apply {
            tag = "acilSerit"
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = basilir(kutu(Color.parseColor("#E5322D"), 16))
            visibility = View.GONE
            setOnClickListener { startActivity(Intent(this@MainActivity, HaritaActivity::class.java)) }
        }
        ust.addView(acilSerit, olcu(DOLU, SAR, ust = 8))
        fisiltiSerit = yazi("", 14f, KOYU, kalin = true).apply {
            tag = "fisiltiSerit"
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(10), dp(16), dp(10))
            background = basilir(kutu(Color.parseColor("#B99BFF"), 99))
            visibility = View.GONE
            setOnClickListener { if (SesServisi.fisilti.value != null) komut(SesServisi.FISILTI_BITIR) }
        }
        ust.addView(fisiltiSerit, LinearLayout.LayoutParams(SAR, SAR).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(8) })
        sunucuDurum = yazi("", 12f, SOLUK, kalin = true).apply {
            tag = "sunucu-durum"
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(6), dp(12), dp(6))
            background = kutu(Color.parseColor("#F2141417"), 99)
            visibility = View.GONE
        }
        ust.addView(sunucuDurum, LinearLayout.LayoutParams(SAR, SAR).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(8) })
        ana.addView(ust, FrameLayout.LayoutParams(DOLU, SAR, Gravity.TOP))

        // ---- Sag: hiz ve konum dugmeleri ----
        val sag = dikey().apply { gravity = Gravity.END }
        hizYazi = yazi("", 13f, BEYAZ, kalin = true).apply {
            tag = "hizGosterge"
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = kutu(YUZEY2, 16)
            elevation = dp(4).toFloat()
            visibility = View.GONE
        }
        sag.addView(hizYazi, LinearLayout.LayoutParams(SAR, SAR))
        benzinDugme = yazi("", 13f, BEYAZ, kalin = true).apply {
            tag = "benzinDugme"
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(9), dp(12), dp(9))
            background = basilir(kutu(Color.parseColor("#F2141417"), 16))
            elevation = dp(4).toFloat()
            setOnClickListener { benzinSor() }
        }
        benzinYaz()
        sag.addView(benzinDugme, LinearLayout.LayoutParams(SAR, SAR).apply { topMargin = dp(10) })
        sag.addView(ikonDugme(R.drawable.i_konum, SARI, Color.parseColor("#F2141417"), 44) { anaHarita?.konumumaDon() }
            .apply { tag = "konumumaDon"; contentDescription = "Konumuma dön"; elevation = dp(4).toFloat() },
            LinearLayout.LayoutParams(dp(44), dp(44)).apply { topMargin = dp(10) })
        // Kuzey ustte / gidilen yon ustte
        if (BuildConfig.GOOGLE_HARITA) sag.addView(ikonDugme(HaritaYonu.ikon(this), BEYAZ, Color.parseColor("#F2141417"), 44) {
            val m = HaritaYonu.degistir(this); yonIkonu(); anaHarita?.yonDegisti(); uyar(m)
        }.apply { tag = "haritaYon"; contentDescription = "Harita yönü: kuzey ya da ileri"; elevation = dp(4).toFloat(); yonDugme = this },
            LinearLayout.LayoutParams(dp(44), dp(44)).apply { topMargin = dp(10) })
        sag.addView(ikonDugme(R.drawable.i_harita, BEYAZ, Color.parseColor("#F2141417"), 44) { startActivity(Intent(this, HaritaActivity::class.java)) }
            .apply { tag = "haritaAc"; contentDescription = "Büyük harita"; elevation = dp(4).toFloat() },
            LinearLayout.LayoutParams(dp(44), dp(44)).apply { topMargin = dp(10) })
        sag.addView(ikonDugme(R.drawable.i_grup, BEYAZ, Color.parseColor("#F2141417"), 44) { anaHarita?.grubuGoster() }
            .apply { tag = "grubuGoster"; contentDescription = "Grubu göster"; elevation = dp(4).toFloat() },
            LinearLayout.LayoutParams(dp(44), dp(44)).apply { topMargin = dp(10) })
        sagKatman = sag
        ana.addView(sag, FrameLayout.LayoutParams(SAR, SAR, Gravity.END or Gravity.TOP).apply { setMargins(0, dp(150), dp(12), 0) })

        // ---- Alt panel: oda, mikrofon, dugmeler ----
        val panel = dikey().apply {
            tag = "altPanel"
            setPadding(dp(16), dp(10), dp(16), dp(12))
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#141417"))
                cornerRadii = floatArrayOf(dp(24).toFloat(), dp(24).toFloat(), dp(24).toFloat(), dp(24).toFloat(), 0f, 0f, 0f, 0f)
            }
            elevation = dp(10).toFloat()
            isClickable = true
        }
        panel.addView(View(this).apply { background = kutu(CIZGI, 99) }, LinearLayout.LayoutParams(dp(36), dp(4)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(8) })
        navAlt = yazi("", 17f, SARI, kalin = true).apply { tag = "navAlt"; visibility = View.GONE }
        panel.addView(navAlt, olcu(DOLU, SAR).apply { bottomMargin = dp(8) })
        val odaSatir = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val odaYazilar = dikey()
        hat = yazi("", 10f, SARI, kalin = true).apply { tag = "hat"; letterSpacing = 0.14f }
        odaYazilar.addView(hat, olcu(DOLU, SAR))
        buyukAd = yazi("", 20f, BEYAZ, kalin = true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        odaYazilar.addView(buyukAd, olcu(DOLU, SAR))
        durumYazi = yazi("", 13f, SOLUK).apply { maxLines = 2 }
        odaYazilar.addView(durumYazi, olcu(DOLU, SAR, ust = 2))
        mikrofonYazi = yazi("", 11f, SOLUK)
        odaYazilar.addView(mikrofonYazi, olcu(DOLU, SAR, ust = 2))
        odaSatir.addView(odaYazilar, LinearLayout.LayoutParams(0, SAR, 1f))
        baglan = FrameLayout(this).apply {
            tag = "baglan"
            setOnClickListener { baglanBasildi() }
        }
        baglanYazi = yazi("Bağlan", 17f, KOYU, kalin = true).apply { gravity = Gravity.CENTER }
        baglanIkon = ImageView(this).apply { setImageResource(R.drawable.i_ayril) }
        baglan.addView(baglanYazi, FrameLayout.LayoutParams(DOLU, DOLU))
        baglan.addView(baglanIkon, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER))
        val sagDugmeler = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        sagDugmeler.addView(baglan, LinearLayout.LayoutParams(dp(130), dp(56)))
        mikrofon = FrameLayout(this).apply {
            tag = "mikrofon"
            setOnClickListener { komut(SesServisi.SESSIZ) }
        }
        mikrofonIkon = ImageView(this).apply { setImageResource(R.drawable.i_mik) }
        mikrofon.addView(mikrofonIkon, FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER))
        sagDugmeler.addView(mikrofon, LinearLayout.LayoutParams(dp(68), dp(68)).apply { marginStart = dp(10) })
        odaSatir.addView(sagDugmeler, LinearLayout.LayoutParams(SAR, SAR))
        panel.addView(odaSatir, olcu(DOLU, SAR))

        // Cipler
        fun cip(m: String, etiket: String, tikla: () -> Unit) = yazi(m, 13f, BEYAZ, kalin = true).apply {
            tag = etiket
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(9), dp(14), dp(9))
            background = basilir(kutu(YUZEY2, 99))
            setOnClickListener { tikla() }
        }
        val cipSatir = LinearLayout(this)
        hizliDugme = cip("📢  Hızlı mesaj", "hizliAc") { sayfaAc(hizliSayfa) }.apply { visibility = View.GONE }
        cipSatir.addView(hizliDugme)
        molaDugme = cip("☕  Mola", "molaDugme") { startService(Intent(this@MainActivity, SesServisi::class.java).setAction(SesServisi.MOLA)) }.apply { visibility = View.GONE }
        cipSatir.addView(molaDugme, LinearLayout.LayoutParams(SAR, SAR).apply { marginStart = dp(8) })
        kisilerDugme = FrameLayout(this).apply { visibility = View.GONE }
        kisiCip = cip("👥  Grup", "kisilerCip") { sayfaAc(kisiSayfa) }.apply { visibility = View.GONE }
        cipSatir.addView(kisiCip, LinearLayout.LayoutParams(SAR, SAR).apply { marginStart = dp(8) })
        aileDugme = cip("👪  Aile", "aileDugme") { aileBasildi() }
        cipSatir.addView(aileDugme, LinearLayout.LayoutParams(SAR, SAR).apply { marginStart = dp(8) })
        odaCip = cip("🎧  Rota odasına katıl", "odaCip") {
            val r = SesServisi.rota.value
            if (Odalar.rotaKurali()) odayaGec(Jeton.ANA_ODA, null) else if (r != null) odayaGec(Odalar.rotaOdasi(r), null)
        }.apply { visibility = View.GONE }
        cipSatir.addView(odaCip, 0, LinearLayout.LayoutParams(SAR, SAR).apply { marginEnd = dp(8) })
        rolCip = cip("", "rolCip") { rolUygula(!Rol.yolcuMu(this)) }.apply { visibility = View.GONE }
        cipSatir.addView(rolCip, 0, LinearLayout.LayoutParams(SAR, SAR).apply { marginEnd = dp(8) })
        cipSatir.addView(cip("🏍  Motorum Nerede", "motorumCip") { parkGoster() }, LinearLayout.LayoutParams(SAR, SAR).apply { marginStart = dp(8) })
        panel.addView(android.widget.HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(cipSatir) }, olcu(DOLU, SAR, ust = 12))

        rotaBaslaDugme = yazi("🏁  ROTAYA BAŞLA", 17f, KOYU, kalin = true).apply {
            tag = "rotaBasla"
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(14), dp(18), dp(14))
            background = basilir(kutu(YESIL, 99))
            visibility = View.GONE
            setOnClickListener { startService(Intent(this@MainActivity, SesServisi::class.java).setAction(SesServisi.ROTA_BASLA)) }
        }
        panel.addView(rotaBaslaDugme, olcu(DOLU, SAR, ust = 10))
        rotaOlusturDugme = yazi("🗺  Rota ekle · Google / Yandex linki", 15f, KOYU, kalin = true).apply {
            tag = "rotaOlustur"
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(13), dp(18), dp(13))
            background = basilir(kutu(SARI, 99))
            visibility = View.GONE
            setOnClickListener { rotaLinkPenceresi() }
        }
        panel.addView(rotaOlusturDugme, olcu(DOLU, SAR, ust = 10))
        trafikYazi = yazi("", 12f, BEYAZ, kalin = true).apply {
            tag = "trafik"; gravity = Gravity.CENTER; visibility = View.GONE
            setPadding(dp(12), dp(4), dp(12), dp(4)); background = kutu(YUZEY2, 12)
        }
        panel.addView(trafikYazi, olcu(DOLU, SAR, ust = 8))
        ana.addView(panel, FrameLayout.LayoutParams(DOLU, SAR, Gravity.BOTTOM).apply { bottomMargin = dp(ALT_MENU) })
        altPanel = panel

        // ---- SOS: sol altta, panelin ustunde ----
        sosDugme = yazi("SOS", 15f, BEYAZ, kalin = true).apply {
            tag = "acilYardim"
            gravity = Gravity.CENTER
            letterSpacing = 0.08f
            background = basilir(daire(Color.parseColor("#E5322D")))
            elevation = dp(8).toFloat()
            visibility = View.GONE
            setOnClickListener { acilYardimBasildi() }
        }
        ana.addView(sosDugme, FrameLayout.LayoutParams(dp(60), dp(60), Gravity.BOTTOM or Gravity.START).apply { leftMargin = dp(14) })
        // Kapat: SOS'un hemen altinda, her zaman ayni yerde
        kapatDugme = yazi("Kapat", 13f, BEYAZ, kalin = true).apply {
            tag = "cikis"
            gravity = Gravity.CENTER
            background = basilir(kutu(Color.parseColor("#F2141417"), 99, KIRMIZI))
            elevation = dp(8).toFloat()
            setOnClickListener { cikisBasildi() }
        }
        ana.addView(kapatDugme, FrameLayout.LayoutParams(dp(60), dp(42), Gravity.BOTTOM or Gravity.START).apply { leftMargin = dp(14) })
        panel.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> kapatYerlestir() }
        // Alt sayfalar
        perde = View(this).apply {
            setBackgroundColor(Color.parseColor("#99000000"))
            visibility = View.GONE
            setOnClickListener { sayfaKapat() }
        }
        ayarSayfa = ayarSayfasi().also { kartla(it) }
        davetSayfa = davetSayfasi()
        kisiSayfa = kisiSayfasi()
        odalarSayfa = odalarSayfasi()
        tasimaSayfa = tasimaSayfasi()
        hizliSayfa = hizliSayfasi()

        val kok = FrameLayout(this).apply { setBackgroundColor(ZEMIN) }
        kok.addView(ana, FrameLayout.LayoutParams(DOLU, DOLU))
        kok.addView(perde, FrameLayout.LayoutParams(DOLU, DOLU).apply { bottomMargin = dp(ALT_MENU) })
        for (s in listOf(ayarSayfa, davetSayfa, kisiSayfa, odalarSayfa, tasimaSayfa, hizliSayfa)) {
            // Uzun sayfalar kaydirilabilsin; ust kisimda biraz bosluk kalsin; alt menu hep gorunur.
            val kaydir = ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(s) }
            kok.addView(kaydir, FrameLayout.LayoutParams(DOLU, SAR, Gravity.BOTTOM).apply { topMargin = dp(56); bottomMargin = dp(ALT_MENU) })
        }
        kok.addView(altMenuKur(), FrameLayout.LayoutParams(DOLU, dp(ALT_MENU), Gravity.BOTTOM))
        // Acilis gorselinden sonraki secim: interkom ya da "Motorum nerede"
        secimPerde = dikey().apply {
            tag = "secimPerde"
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(28), dp(28), dp(28))
            setBackgroundColor(ZEMIN)
            isClickable = true
            elevation = dp(16).toFloat()
            visibility = View.GONE
        }
        secimPerde.addView(View(this).apply { background = getDrawable(R.drawable.ikon) }, LinearLayout.LayoutParams(dp(96), dp(96)))
        secimPerde.addView(yazi("Daltoncycles", 26f, BEYAZ, kalin = true).apply { gravity = Gravity.CENTER }, olcu(DOLU, SAR, ust = 16))
        fun secenek(m: String, etiket: String, zemin: Int, renk: Int, tikla: () -> Unit) = yazi(m, 20f, renk, kalin = true).apply {
            tag = etiket
            gravity = Gravity.CENTER
            background = basilir(kutu(zemin, 28))
            setOnClickListener { tikla() }
        }
        secimPerde.addView(secenek("🎧  Daltoncycle İnterkom", "secInterkom", SARI, KOYU) { secimPerde.visibility = View.GONE }, olcu(DOLU, dp(96), ust = 48))
        secimPerde.addView(secenek("🏍  Motorum Nerede", "secMotorum", YUZEY2, BEYAZ) { parkGoster() }, olcu(DOLU, dp(96), ust = 16))
        kok.addView(secimPerde, FrameLayout.LayoutParams(DOLU, DOLU))
        if (savedInstanceState == null && intent?.action == Intent.ACTION_MAIN && !intent.hasExtra("sekme") && !SesServisi.durum.value.acik) {
            secimPerde.visibility = View.VISIBLE
        }
        // Kaza geri sayimi: tam ekran kirmizi perde
        kazaPerde = LinearLayout(this).apply {
            tag = "kazaPerde"
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(28), dp(28), dp(28))
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#F0443E"), Color.parseColor("#B71F1B")),
            )
            visibility = View.GONE
            isClickable = true
            // Alt menunun (elevation 8) ustunde kalsin
            elevation = dp(24).toFloat()
        }
        kazaBaslik = yazi("", 14f, BEYAZ, kalin = true).apply { gravity = Gravity.CENTER; letterSpacing = 0.2f; alpha = 0.9f }
        kazaPerde.addView(kazaBaslik, olcu(DOLU, SAR))
        kazaHalka = GeriSayimHalkasi(this).apply { tag = "kazaHalka" }
        kazaPerde.addView(kazaHalka, LinearLayout.LayoutParams(dp(190), dp(190)).apply { topMargin = dp(12); gravity = Gravity.CENTER_HORIZONTAL })
        kazaYazi = yazi("", 17f, BEYAZ, kalin = true).apply { tag = "kazaYazi"; gravity = Gravity.CENTER; setLineSpacing(0f, 1.15f) }
        kazaPerde.addView(kazaYazi, LinearLayout.LayoutParams(DOLU, SAR).apply { topMargin = dp(14) })
        kazaPerde.addView(
            dugme("İYİYİM", BEYAZ, Color.parseColor("#B71F1B"), 28f) {
                startService(Intent(this, SesServisi::class.java).setAction(SesServisi.KAZA_IPTAL))
            }.apply { tag = "kazaIptal" },
            LinearLayout.LayoutParams(DOLU, dp(84)).apply { topMargin = dp(20) },
        )
        kazaIpucu = yazi("Ya da interkomda sesi aç / kıs", 14f, BEYAZ, kalin = true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = kutu(Color.parseColor("#33000000"), 16)
        }
        kazaPerde.addView(kazaIpucu, olcu(DOLU, SAR, ust = 12))
        kok.addView(kazaPerde, FrameLayout.LayoutParams(DOLU, DOLU))

        // Gelen hizli mesaj: ustte serit (Ayarlar disinda her sayfanin ustunde)
        mesajSerit = yazi("", 16f, Color.parseColor("#0E0F14"), kalin = true).apply {
            tag = "mesajSerit"
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = kutu(Color.parseColor("#FFC93C"), 18)
            elevation = dp(20).toFloat()
            visibility = View.GONE
            setOnClickListener { visibility = View.GONE }
        }
        kok.addView(mesajSerit, FrameLayout.LayoutParams(DOLU, SAR, Gravity.TOP).apply { setMargins(dp(12), dp(84), dp(12), 0) })

        // "Kazasız sürüşler" perdesi: rota baslayinca herkesin ekraninda 6 sn
        baslaPerde = dikey().apply {
            tag = "baslaPerde"
            gravity = Gravity.CENTER
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.parseColor("#F01B5E20"), Color.parseColor("#F00E0F14")))
            elevation = dp(22).toFloat()
            visibility = View.GONE
            isClickable = true
            setOnClickListener { visibility = View.GONE }
        }
        baslaPerde.addView(yazi("🏍", 64f, BEYAZ).apply { gravity = Gravity.CENTER }, olcu(DOLU, SAR))
        baslaPerde.addView(yazi("Kazasız sürüşler!", 32f, BEYAZ, kalin = true).apply { gravity = Gravity.CENTER; tag = "baslaBaslik" }, olcu(DOLU, SAR, ust = 12))
        baslaPerde.addView(yazi("", 16f, Color.parseColor("#C8E6C9")).apply { gravity = Gravity.CENTER; tag = "baslaAlt" }, olcu(DOLU, SAR, ust = 10))
        kok.addView(baslaPerde, FrameLayout.LayoutParams(DOLU, DOLU))

        // 2.0'da gomulu adres yanlisti: kayitli eski adresi dogrusuyla degistir.
        if (sunucu.deger() == "ws://31.223.58.163:7880") {
            sunucu.setText("ws://88.248.135.112:7880")
            kaydet()
        }
        setContentView(kok)
        kok.sistemBosluguVer()
        if (savedInstanceState == null && intent?.action == Intent.ACTION_MAIN && !intent.hasExtra("sekme")) Acilis.goster(this)
        hazir = true
        goster(SesServisi.durum.value)
        ilkIzinleriIste()
        guncellemeBak()
        // Surus sirasinda (odadayken) sorma
        PlayGuncelleme.bak(this) { !SesServisi.durum.value.acik }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (acikSayfa != null) sayfaKapat() else if (secimPerde.visibility != View.VISIBLE && !SesServisi.durum.value.acik) { secimPerde.visibility = View.VISIBLE } else { isEnabled = false; onBackPressedDispatcher.onBackPressed() }
            }
        })

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { SesServisi.durum.collect { goster(it) } }
                launch { SesServisi.kaza.collect { kazaGoster(it) } }
                launch { SesServisi.acil.collect { acilGoster(it) } }
                launch { SesServisi.cikis.collect { if (it > acilis) finishAndRemoveTask() } }
                launch {
                    while (true) {
                        if (basladi && !konumBende) konumBende = KonumTakip.baslat(this@MainActivity)
                        hizGoster(); benzinYaz(); radarGuncelle(); yolIzleyiciAyarla()
                        val dd = SesServisi.durum.value
                        anaHarita?.kisileriGoster((if (dd.bagli) dd.kisiler else emptyList()) + RotaDeneme.kisiler.value)
                        anaHarita?.guncelle()
                        kotlinx.coroutines.delay(1000)
                    }
                }
                launch { SesServisi.odaBilgisi.collect { yasaklariGoster(it); if (!gerideCubuk.isPressed) gerideCubuk.progress = (it.geride - 100) / 50 } }
                launch { SesServisi.fisilti.collect { fisiltiGoster() } }
                launch { kotlinx.coroutines.flow.combine(Rol.yolcu, SesServisi.roller) { a, b -> a to b }.collect { goster(SesServisi.durum.value) } }
                launch { Navigasyon.durum.collect { navGoster(it) } }
                launch { Navigasyon.hata.collect { h -> if (h != null) { uyar(h); Navigasyon.hata.value = null } } }
                launch { SesServisi.gelenMesaj.collect { m -> mesajGoster(m) } }
                launch { SesServisi.baslaMesaji.collect { b -> baslaGoster(b) } }
                launch {
                    kotlinx.coroutines.flow.combine(SesServisi.rota, SesServisi.rotaBasladi, SesServisi.durum) { r, z, d -> Triple(r, z, d) }.collect { (r, z, d) ->
                        val adim = getSharedPreferences(Giris.KAYIT, MODE_PRIVATE).getString("ad", "").orEmpty()
                        val lider = r != null && (r.liderAd == adim || d.yonetebilir)
                        rotaBaslaDugme.visibility = if (d.bagli && lider && z != r!!.zaman) View.VISIBLE else View.GONE
                    }
                }
                launch { SesServisi.fisildayan.collect { fisiltiGoster() } }
                launch {
                    kotlinx.coroutines.flow.combine(YolIzleyici.trafik, YolIzleyici.hava, YolIzleyici.havaSimdi) { t, h, s ->
                        listOfNotNull(listOfNotNull(s, h).joinToString(" · ").ifEmpty { null }, t).joinToString("\n")
                    }.collect { t ->
                        trafikYazi.text = t
                        trafikYazi.visibility = if (t.isNotEmpty()) View.VISIBLE else View.GONE
                    }
                }
                launch { AileLink.durum.collect { aileGoster() } }
                launch { SesServisi.seviye.collect { yorunge.seviye = (it * 1.8f).coerceAtMost(1f) } }
                launch {
                    while (true) {
                        if (acikSayfa == ayarSayfa && hassasiyetKutusu.visibility == View.VISIBLE) olceriYenile()
                        rotaSeridiYenile()
                        delay(100)
                    }
                }
                launch {
                    while (true) {
                        sunucuKontrol()
                        delay(4000)
                    }
                }
            }
        }
    }

    // ---------- Alt sayfalar ----------

    private fun benzinYaz() {
        val acik = Benzin.acik(this)
        val km = Benzin.kalanKm(this)
        val az = km <= Benzin.sinirKm(Benzin.depoKm(this))
        benzinDugme?.apply {
            visibility = if (acik) View.VISIBLE else View.GONE
            text = "⛽ $km km"
            setTextColor(if (az) KIRMIZI else BEYAZ)
        }
        benzinKalan?.text = "Kalan yaklaşık $km km"
    }

    private fun benzinSor() {
        android.app.AlertDialog.Builder(this)
            .setTitle("Depoyu doldurdun mu?")
            .setMessage("Kalan yaklaşık ${Benzin.kalanKm(this)} km. \"Evet\" dersen sayaç ${Benzin.depoKm(this)} km'den başlar.")
            .setPositiveButton("Evet, benzin aldım") { _, _ -> Benzin.dolduruldu(this); benzinYaz(); uyar("Sayaç sıfırlandı") }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    private fun surusGoster(s: Motorum.Surus) {
        android.app.AlertDialog.Builder(this)
            .setTitle("🏁 Sürüş özeti")
            .setMessage(s.metni())
            .setPositiveButton("Paylaş") { _, _ ->
                val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "🏍 Daltoncycles sürüşüm\n${s.metni()}")
                startActivity(Intent.createChooser(i, "Sürüşü paylaş"))
            }
            .setNegativeButton("Kapat", null)
            .show()
    }

    private fun parkGoster() { startActivity(Intent(this, ParkActivity::class.java)) }

    /** Ayarlardaki "Motorum" ve "Acil bilgi karti" bolumleri. */
    private fun motorumBolumu(govde: LinearLayout, k: android.content.SharedPreferences) = govde.run {
        fun alan(ipucu: String, anahtar: String, tur: Int) = android.widget.EditText(this@MainActivity).apply {
            tag = anahtar; hint = ipucu; setText(k.getString(anahtar, ""))
            inputType = tur
            setTextColor(BEYAZ); setHintTextColor(SOLUK); textSize = 16f
            background = kutu(YUZEY2, 14); setPadding(dp(14), dp(12), dp(14), dp(12))
            addTextChangedListener(object : android.text.TextWatcher {
                override fun afterTextChanged(t: android.text.Editable?) { k.edit().putString(anahtar, t.toString().trim()).apply() }
                override fun beforeTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        addView(etiket("ACİL BİLGİ KARTI"), olcu(DOLU, SAR, ust = 22))
        addView(yazi("Yalnız kaza uyarısında ya da SOS'a bastığında gruba gider.", 12f, SOLUK), olcu(DOLU, SAR, ust = 8))
        val metin = android.text.InputType.TYPE_CLASS_TEXT
        addView(alan("Kan grubun (örn. A Rh+)", Motorum.KAN, metin), olcu(DOLU, SAR, ust = 8))
        addView(alan("Aranacak yakının (adı)", Motorum.YAKIN_AD, metin or android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS), olcu(DOLU, SAR, ust = 8))
        addView(alan("Yakınının telefonu", Motorum.YAKIN_TEL, android.text.InputType.TYPE_CLASS_PHONE), olcu(DOLU, SAR, ust = 8))

        addView(etiket("MOTORUM"), olcu(DOLU, SAR, ust = 22))
        // Park yeri
        val parkYazi = yazi("", 12f, SOLUK)
        fun parkYaz() {
            parkYazi.text = Motorum.park(this@MainActivity)?.let {
                "Park yeri kayıtlı: " + java.text.SimpleDateFormat("d MMMM HH:mm", java.util.Locale("tr")).format(java.util.Date(it.second))
            } ?: "Park yeri yok. Kapat'a basınca sorulur."
        }
        parkYaz()
        addView(dugme("📍  Motorum nerede?", YUZEY2, BEYAZ, 15f) { parkGoster() }.apply { tag = "parkGoster" }, olcu(DOLU, dp(46), ust = 8))
        addView(dugme("Motoru buraya park ettim", YUZEY2, BEYAZ, 14f) {
            val n = KonumTakip.benim.value
            if (n == null) uyar("Konum henüz alınamadı") else { Motorum.parkKaydet(this@MainActivity, n); parkYaz(); uyar("Park yeri kaydedildi") }
        }.apply { tag = "parkKaydet" }, olcu(DOLU, dp(42), ust = 6))
        addView(parkYazi, olcu(DOLU, SAR, ust = 6))
        // Surus ozeti
        addView(dugme("🏁  Son sürüşümün özeti", YUZEY2, BEYAZ, 15f) {
            Motorum.surus(this@MainActivity)?.let { surusGoster(it) } ?: uyar("Henüz sürüş kaydı yok")
        }.apply { tag = "surusOzeti" }, olcu(DOLU, dp(46), ust = 12))
    }

    private fun hizliSayfasi() = sayfa("Hızlı mesaj").apply {
        addView(yazi("Seçtiğin mesaj gruptaki herkesin kaskında okunur. Sürerken interkomun ileri tuşu mesaj seçer, geri tuşu gönderir.", 13f, SOLUK), olcu(DOLU, SAR, ust = 6))
        HizliMesaj.liste.forEachIndexed { i, m ->
            addView(
                dugme(m, YUZEY2, BEYAZ, 17f) {
                    startService(Intent(this@MainActivity, SesServisi::class.java).setAction(SesServisi.HIZLI).putExtra("i", i))
                    sayfaKapat()
                    uyar("Gönderildi: $m")
                }.apply { tag = "hizli-$i" },
                olcu(DOLU, dp(52), ust = 10),
            )
        }
    }

    private fun sayfa(baslik: String): LinearLayout = dikey().apply {
        setPadding(dp(22), dp(10), dp(22), dp(26))
        background = GradientDrawable().apply {
            setColor(YUZEY)
            cornerRadii = floatArrayOf(dp(26).toFloat(), dp(26).toFloat(), dp(26).toFloat(), dp(26).toFloat(), 0f, 0f, 0f, 0f)
        }
        visibility = View.GONE
        isClickable = true
        addView(View(context).apply { background = kutu(CIZGI, 99) }, LinearLayout.LayoutParams(dp(38), dp(5)).apply {
            gravity = Gravity.CENTER_HORIZONTAL
        })
        addView(yazi(baslik, 22f, BEYAZ, kalin = true).apply { tag = "baslik" }, olcu(DOLU, SAR, ust = 16))
    }

    private fun ayarSayfasi() = sayfa("Ayarlar").apply {
        addView(etiket("ADIN"), olcu(DOLU, SAR, ust = 20))
        ad = alan("Grupta görünecek adın", "ad")
        addView(ad, olcu(DOLU, SAR, ust = 8))
        addView(etiket("DAVET"), olcu(DOLU, SAR, ust = 20))
        val satir = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        kodDurumu = yazi("", 15f, BEYAZ)
        satir.addView(kodDurumu, LinearLayout.LayoutParams(0, SAR, 1f))
        kodDugme = dugme("Değiştir", YUZEY2, BEYAZ, 14f) { yapistir() }.apply { tag = "kodDegistir"; setPadding(dp(16), 0, dp(16), 0) }
        satir.addView(kodDugme, LinearLayout.LayoutParams(SAR, dp(40)))
        addView(satir, olcu(DOLU, SAR, ust = 8))
        // Harita
        val k = getSharedPreferences(Giris.KAYIT, MODE_PRIVATE)
        addView(etiket("SÜRÜŞ VE HARİTA"), olcu(DOLU, SAR, ust = 22))
        addView(anahtarSatiri("Ana ekranda harita", "Bağlıyken ana ekranın ortasında seni ve grubu gösteren sürüş haritası",
            "anaHaritaAcik", k.getBoolean(ANA_HARITA, true)) { a -> k.edit().putBoolean(ANA_HARITA, a).apply(); goster(SesServisi.durum.value) }, olcu(DOLU, SAR, ust = 12))
        addView(dugme("🗺  Rotalarım (favoriler ve geçmiş)", YUZEY, BEYAZ, 14f) { RotaIsleri.listeGoster(this@MainActivity, lifecycleScope) }
            .apply { tag = "rotalarim" }, olcu(DOLU, dp(48), ust = 12))

        // Benzin ve sarj
        addView(etiket("BENZİN VE ŞARJ"), olcu(DOLU, SAR, ust = 22))
        val benzinKutu = dikey().apply { visibility = if (Benzin.acik(context)) View.VISIBLE else View.GONE }
        addView(anahtarSatiri("Benzin takibi", "Gittiğin yolu sayar, benzin azalınca kaskta söyler. Yalnız sohbete bağlıyken ya da harita açıkken sayar.",
            Benzin.ACIK, Benzin.acik(context)) { a ->
            k.edit().putBoolean(Benzin.ACIK, a).apply()
            benzinKutu.visibility = if (a) View.VISIBLE else View.GONE
            benzinYaz()
        }, olcu(DOLU, SAR, ust = 8))
        val depoYazi = yazi("", 13f, BEYAZ)
        fun depoYaz() { depoYazi.text = "Dolu depoyla yaklaşık ${Benzin.depoKm(this@MainActivity)} km gidiyorum" }
        depoYaz()
        benzinKutu.addView(depoYazi, olcu(DOLU, SAR, ust = 10))
        benzinKutu.addView(android.widget.SeekBar(context).apply {
            tag = "benzinDepo"
            max = 45 // 50..500, 10'ar
            progress = (Benzin.depoKm(context) - 50) / 10
            progressTintList = ColorStateList.valueOf(SARI)
            thumbTintList = ColorStateList.valueOf(SARI)
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(b: android.widget.SeekBar?, d: Int, kullanici: Boolean) {
                    k.edit().putInt(Benzin.DEPO_KM, 50 + d * 10).apply()
                    depoYaz(); benzinYaz()
                }
                override fun onStartTrackingTouch(b: android.widget.SeekBar?) {}
                override fun onStopTrackingTouch(b: android.widget.SeekBar?) {}
            })
        }, olcu(DOLU, SAR, ust = 4))
        benzinKalan = yazi("", 12f, SOLUK)
        benzinKutu.addView(benzinKalan, olcu(DOLU, SAR, ust = 4))
        benzinKutu.addView(dugme("⛽  Benzin aldım", YUZEY2, BEYAZ, 15f) { benzinSor() }.apply { tag = "benzinAldim" }, olcu(DOLU, dp(46), ust = 8))
        benzinKutu.addView(anahtarSatiri("Benzinim azalınca gruba da söyle", "Diğerlerinin kaskında adınla okunur",
            Benzin.GRUBA, k.getBoolean(Benzin.GRUBA, false)) { a -> k.edit().putBoolean(Benzin.GRUBA, a).apply() }, olcu(DOLU, SAR, ust = 12))
        addView(benzinKutu)
        benzinYaz()
        addView(anahtarSatiri("Şarjım azalınca gruba söyle", "Telefonun %15'in altına inince gruba haber verir; kaybolursan kaza sanmasınlar",
            SesServisi.PIL_GRUBA, k.getBoolean(SesServisi.PIL_GRUBA, true)) { a -> k.edit().putBoolean(SesServisi.PIL_GRUBA, a).apply() }, olcu(DOLU, SAR, ust = 12))

        motorumBolumu(this, k)

        // Ses
        addView(etiket("SES"), olcu(DOLU, SAR, ust = 22))
        addView(anahtarSatiri("Herkesin sesini eşitle", "Kısık gelen arkadaşın sesi açılır, bağıran kısılır. Herkes aynı seviyede duyulur.",
            "sesEsitle", k.getBoolean(SesServisi.SES_ESITLE, true)) { a -> k.edit().putBoolean(SesServisi.SES_ESITLE, a).apply() }, olcu(DOLU, SAR, ust = 8))
        val hizYazi = yazi("", 12f, SOLUK)
        fun hizYaz(v: Int) { hizYazi.text = "120 km/s'de ses ×%.1f (30 km/s altında değişmez)".format(java.util.Locale("tr"), v / 10f) }
        val hizKutu = dikey().apply { visibility = if (k.getBoolean(SesServisi.HIZ_SES, true)) View.VISIBLE else View.GONE }
        addView(anahtarSatiri("Hıza göre sesi aç", "Hızlandıkça rüzgâr artar, gelen ses de o kadar açılır",
            "hizSes", k.getBoolean(SesServisi.HIZ_SES, true)) { a ->
            k.edit().putBoolean(SesServisi.HIZ_SES, a).apply()
            hizKutu.visibility = if (a) View.VISIBLE else View.GONE
        }, olcu(DOLU, SAR, ust = 12))
        hizKutu.addView(android.widget.SeekBar(context).apply {
            tag = "hizSesEn"
            max = 20 // 1,0 .. 3,0
            progress = k.getInt(SesServisi.HIZ_SES_EN, 20) - 10
            progressTintList = ColorStateList.valueOf(SARI)
            thumbTintList = ColorStateList.valueOf(SARI)
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(b: android.widget.SeekBar?, d: Int, kullanici: Boolean) {
                    k.edit().putInt(SesServisi.HIZ_SES_EN, d + 10).apply()
                    hizYaz(d + 10)
                }
                override fun onStartTrackingTouch(b: android.widget.SeekBar?) {}
                override fun onStopTrackingTouch(b: android.widget.SeekBar?) {}
            })
        }, olcu(DOLU, SAR, ust = 6))
        hizYaz(k.getInt(SesServisi.HIZ_SES_EN, 20))
        hizKutu.addView(hizYazi, olcu(DOLU, SAR, ust = 2))
        addView(hizKutu)

        // Gurultu
        addView(etiket("GÜRÜLTÜ VE MİKROFON"), olcu(DOLU, SAR, ust = 22))
        addView(anahtarSatiri("Güçlü gürültü filtresi", "Motor uğultusunu ve rüzgarı keser. Açıp kapatınca uygulamayı yeniden aç.", "gucluFiltre",
            k.getBoolean(SesServisi.GUCLU_FILTRE, true)) { a ->
            k.edit().putBoolean(SesServisi.GUCLU_FILTRE, a).apply()
            SesServisi.gurultuAyarla(this@MainActivity)
        }, olcu(DOLU, SAR, ust = 8))
        konusuncaSec = anahtarSatiri("Konuşunca ilet", "Sen konuşmazken mikrofonun sesi kimseye gitmez", "konusunca",
            k.getBoolean(SesServisi.KONUSUNCA_ILET, false)) { a ->
            k.edit().putBoolean(SesServisi.KONUSUNCA_ILET, a).apply()
            SesServisi.gurultuAyarla(this@MainActivity)
            hassasiyetKutusu.visibility = if (a) View.VISIBLE else View.GONE
        }.let { satir -> addView(satir, olcu(DOLU, SAR, ust = 12)); satir.findViewWithTag("konusunca") }
        hassasiyetKutusu = dikey().apply { visibility = if (k.getBoolean(SesServisi.KONUSUNCA_ILET, false)) View.VISIBLE else View.GONE }
        val hs = LinearLayout(context)
        hs.addView(yazi("Gürültülü yol", 12f, SOLUK), LinearLayout.LayoutParams(0, SAR, 1f))
        hs.addView(yazi("Sessiz yol", 12f, SOLUK))
        hassasiyetKutusu.addView(hs, olcu(DOLU, SAR, ust = 10))
        hassasiyetCubuk = android.widget.SeekBar(context).apply {
            tag = "hassasiyet"
            max = 100
            progress = k.getInt(SesServisi.HASSASIYET, 50)
            progressTintList = ColorStateList.valueOf(SARI)
            thumbTintList = ColorStateList.valueOf(SARI)
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(b: android.widget.SeekBar?, d: Int, kullanici: Boolean) {
                    k.edit().putInt(SesServisi.HASSASIYET, d).apply()
                    SesServisi.gurultuAyarla(this@MainActivity)
                }
                override fun onStartTrackingTouch(b: android.widget.SeekBar?) {}
                override fun onStopTrackingTouch(b: android.widget.SeekBar?) {}
            })
        }
        hassasiyetKutusu.addView(hassasiyetCubuk, olcu(DOLU, SAR, ust = 2))
        olcer = Olcer(context)
        hassasiyetKutusu.addView(olcer, olcu(DOLU, dp(14), ust = 6))
        olcerYazi = yazi("Ayarlamak için bağlan ve normal sesle konuş", 12f, SOLUK).apply { tag = "olcerYazi" }
        hassasiyetKutusu.addView(olcerYazi, olcu(DOLU, SAR, ust = 6))
        addView(hassasiyetKutusu)

        // Yol uyarilari
        addView(etiket("YOL UYARILARI"), olcu(DOLU, SAR, ust = 22))
        // Geride kalma mesafesi: sadece lider (yonetici/yetkili) belirler, oda bilgisiyle herkese gider
        gerideKutu = dikey().apply { tag = "gerideKutu"; visibility = View.GONE }
        val gerideBaslik = yazi("", 15f, BEYAZ)
        fun gerideYaz(m: Int) { gerideBaslik.text = "Geride kalma uyarısı: $m m (herkes için)" }
        gerideYaz(SesServisi.odaBilgisi.value.geride)
        gerideKutu.addView(gerideBaslik, olcu(DOLU, SAR, ust = 8))
        gerideKutu.addView(yazi("Biri liderden bu kadar uzaklaşınca ona ve lidere haber verilir (100–1000 m). Bunu sadece lider belirler.", 12f, SOLUK), olcu(DOLU, SAR, ust = 2))
        gerideCubuk = android.widget.SeekBar(context).apply {
            tag = "gerideMesafe"
            max = 18 // 100..1000, 50 m adim
            progress = (SesServisi.odaBilgisi.value.geride - 100) / 50
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: android.widget.SeekBar, p: Int, kullanici: Boolean) { gerideYaz(100 + p * 50) }
                override fun onStartTrackingTouch(s: android.widget.SeekBar) {}
                override fun onStopTrackingTouch(s: android.widget.SeekBar) {
                    val m = 100 + s.progress * 50
                    lifecycleScope.launch {
                        val h = withContext(Dispatchers.IO) { OdaYazici.yaz(this@MainActivity) { it.copy(geride = m) } }
                        uyar(if (h == null) "Geride kalma mesafesi herkes için $m m" else "Olmadı: $h")
                        if (h != null) { s.progress = (SesServisi.odaBilgisi.value.geride - 100) / 50 }
                    }
                }
            })
        }
        gerideKutu.addView(gerideCubuk, olcu(DOLU, SAR, ust = 6))
        addView(gerideKutu)
        addView(anahtarSatiri("Radar uyarısı", "EGM'nin yayımladığı EDS ve radar noktalarına 600 m kala kaskta söyler (gezici radarlar listede yok)",
            "radarAcik", k.getBoolean(YolIzleyici.RADAR_ACIK, true)) { a -> k.edit().putBoolean(YolIzleyici.RADAR_ACIK, a).apply() }, olcu(DOLU, SAR, ust = 8))
        addView(anahtarSatiri("İstanbul trafik duyuruları", "İBB'nin kaza, yol çalışması ve kapalı şerit duyurularını 3 km kala söyler",
            "ibbAcik", k.getBoolean(YolIzleyici.IBB_ACIK, true)) { a -> k.edit().putBoolean(YolIzleyici.IBB_ACIK, a).apply() }, olcu(DOLU, SAR, ust = 12))
        addView(anahtarSatiri("Çekmeyen yer uyarısı", "Bağlantının koptuğu yerleri hatırlar, gruba da bildirir. Oraya yaklaşınca ses kesilebilir diye uyarır.",
            "cekmeyenAcik", k.getBoolean(YolIzleyici.CEKMEYEN_ACIK, true)) { a -> k.edit().putBoolean(YolIzleyici.CEKMEYEN_ACIK, a).apply() }, olcu(DOLU, SAR, ust = 12))
        addView(anahtarSatiri("Hız sınırı uyarısı", "Bulunduğun yolun hız sınırını (OpenStreetMap) üstte gösterir, aşınca kaskta \"Hız sınırı 50\" der. Sınırı bilinmeyen yollarda susar.",
            "hizSiniriAcik", k.getBoolean(YolIzleyici.HIZ_ACIK, true)) { a -> k.edit().putBoolean(YolIzleyici.HIZ_ACIK, a).apply() }, olcu(DOLU, SAR, ust = 12))
        addView(anahtarSatiri("Hava durumu uyarısı", "Bir saat içinde yağmur, kuvvetli rüzgar, sis ya da buzlanma varsa söyler; rota varsa 20 km ilerisine de bakar.",
            "havaAcik", k.getBoolean(YolIzleyici.HAVA_ACIK, true)) { a -> k.edit().putBoolean(YolIzleyici.HAVA_ACIK, a).apply() }, olcu(DOLU, SAR, ust = 12))
        lateinit var owmD: TextView
        owmD = dugme(owmYazi(), YUZEY, BEYAZ, 14f) { owmSor(owmD) }.apply { tag = "owmDugme" }
        addView(owmD, olcu(DOLU, SAR, ust = 8))


        // Kaza uyarisi
        addView(etiket("KAZA UYARISI"), olcu(DOLU, SAR, ust = 22))
        addView(anahtarSatiri("Kaza uyarısı", "Hızlı giderken sert darbe ve ardından durma olursa 30 sn geri sayar, iptal etmezsen gruba konumunla haber verir",
            "kazaAcik", k.getBoolean(SesServisi.KAZA_ACIK, true)) { a ->
            k.edit().putBoolean(SesServisi.KAZA_ACIK, a).apply()
        }, olcu(DOLU, SAR, ust = 8))
        val hizYazi2 = yazi("", 13f, BEYAZ)
        fun hizYaz2(v: Int) { hizYazi2.text = "Kaza uyarısı en az $v km/s hızdan sonra çalışsın" }
        addView(hizYazi2, olcu(DOLU, SAR, ust = 14))
        addView(android.widget.SeekBar(context).apply {
            tag = "kazaHiz"
            max = 12 // 30..90, 5'er
            progress = (k.getInt(SesServisi.KAZA_HIZ, 40) - 30) / 5
            progressTintList = ColorStateList.valueOf(SARI)
            thumbTintList = ColorStateList.valueOf(SARI)
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(b: android.widget.SeekBar?, d: Int, kullanici: Boolean) {
                    k.edit().putInt(SesServisi.KAZA_HIZ, 30 + d * 5).apply()
                    hizYaz2(30 + d * 5)
                }
                override fun onStartTrackingTouch(b: android.widget.SeekBar?) {}
                override fun onStopTrackingTouch(b: android.widget.SeekBar?) {}
            })
        }, olcu(DOLU, SAR, ust = 4))
        hizYaz2(k.getInt(SesServisi.KAZA_HIZ, 40))
        addView(yazi("Darbeden önceki 10 saniyede bu hıza çıkılmamışsa (park, itme, telefon düşmesi) uyarı çalışmaz.", 12f, SOLUK), olcu(DOLU, SAR, ust = 2))

        // Olay sesleri
        // Sesleri sadece yonetici ozellestirir; odadaki herkes onun seslerini duyar
        sesBolumu = dikey().apply { tag = "sesBolumu" }
        sesBolumu.addView(etiket("SESLER"), olcu(DOLU, SAR, ust = 22))
        sesBolumu.addView(yazi("Seçtiğin sesleri odadaki herkes duyar. Seçmezsen telefon sesli söyler.", 12f, SOLUK), olcu(DOLU, SAR, ust = 4))
        sesListe = dikey()
        sesBolumu.addView(sesListe)
        addView(sesBolumu)
        sesleriGoster()

        // Yonetici girisi (davetle katilan uyelerde hic gorunmez)
        yoneticiEtiket = etiket("YÖNETİCİ")
        addView(yoneticiEtiket, olcu(DOLU, SAR, ust = 22))
        girisKutusu = dikey()
        girisKullanici = alan("Kullanıcı adı", "girisKullanici", kaydet = false)
        girisSifre = alan("Şifre", "girisSifre", kaydet = false).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        }
        girisKutusu.addView(girisKullanici, olcu(DOLU, SAR, ust = 8))
        girisKutusu.addView(girisSifre, olcu(DOLU, SAR, ust = 8))
        girisKutusu.addView(dugme("Yönetici girişi yap", YUZEY2, BEYAZ, 15f) { yoneticiGir() }.apply { tag = "girisYap" }, olcu(DOLU, dp(46), ust = 10))
        addView(girisKutusu)
        oturumKutusu = dikey().apply { visibility = View.GONE }
        val oturumSatir = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        oturumSatir.addView(yazi("${YoneticiGiris.KULLANICI} olarak giriş yapıldı", 15f, SARI), LinearLayout.LayoutParams(0, SAR, 1f))
        oturumSatir.addView(dugme("Çıkış", YUZEY2, BEYAZ, 14f) { yoneticiCik() }.apply { tag = "cikisYap"; setPadding(dp(16), 0, dp(16), 0) }, LinearLayout.LayoutParams(SAR, dp(40)))
        oturumKutusu.addView(oturumSatir, olcu(DOLU, SAR, ust = 8))
        oturumKutusu.addView(
            dugme("Odayı sıfırla", KIRMIZI_SOLUK, KIRMIZI, 15f) { odaSifirlaSor() }.apply { tag = "odaSifirla" },
            olcu(DOLU, dp(46), ust = 12),
        )
        oturumKutusu.addView(yazi("Odadaki herkes çıkar, oda temiz başlar. Davetler geçerli kalır.", 12f, SOLUK), olcu(DOLU, SAR, ust = 6))
        asistanDugme = dugme("🤖  Asistanı çağır", SARI_SOLUK, SARI, 15f) { asistanBasildi() }.apply { tag = "asistan" }
        oturumKutusu.addView(asistanDugme, olcu(DOLU, dp(46), ust = 18))
        oturumKutusu.addView(
            dugme("🔑  Groq anahtarını gir", YUZEY2, BEYAZ, 14f) { anahtarSor() }.apply { tag = "groqAnahtar" },
            olcu(DOLU, dp(42), ust = 8),
        )
        oturumKutusu.addView(
            yazi("Test için. Sorunu \"Dalton\" diye başlayarak sor (\"Dalton, hava nasıl?\"). \"Dalton\" demezsen karışmaz. \"Dalton, çık\" dersen gider.", 12f, SOLUK),
            olcu(DOLU, SAR, ust = 6),
        )
        oturumKutusu.addView(yazi("Yasaklılar", 15f, BEYAZ, kalin = true), olcu(DOLU, SAR, ust = 18))
        yasakListe = dikey().apply { tag = "yasakListe" }
        oturumKutusu.addView(yasakListe, olcu(DOLU, SAR))
        oturumKutusu.addView(
            dugme("Sunucuyu taşıma ve adres", YUZEY2, BEYAZ, 15f) {
                sayfaKapat()
                adresGoster()
                sayfaAc(tasimaSayfa)
            }.apply { tag = "tasimaAc" },
            olcu(DOLU, dp(46), ust = 12),
        )
        addView(oturumKutusu)

        gelismis = dikey().apply { visibility = View.GONE }
        sunucu = alan("Sunucu adresi (ws://…)", "sunucu")
        anahtar = alan("Anahtar", "anahtar")
        gizli = alan("Gizli anahtar", "gizli").apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        }
        listOf(sunucu, anahtar, gizli).forEach { gelismis.addView(it, olcu(DOLU, SAR, ust = 8)) }
        gelismisAc = yazi("Sunucu ayarları  ›", 14f, SOLUK).apply {
            tag = "gelismisAc"
            setPadding(0, dp(20), 0, dp(4))
            setOnClickListener { gelismis.visibility = if (gelismis.visibility == View.GONE) View.VISIBLE else View.GONE }
        }
        oturumKutusu.addView(gelismisAc)
        oturumKutusu.addView(gelismis, olcu(DOLU, SAR))
        addView(dugme("💾  Değişiklikleri kaydet", SARI, KOYU, 16f) {
            kaydet()
            currentFocus?.let { v -> (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(v.windowToken, 0) }
            uyar("Ayarlar kaydedildi")
            sayfaKapat()
            goster(SesServisi.durum.value)
        }.apply { tag = "ayarKaydet" }, olcu(DOLU, dp(52), ust = 26))
        addView(yazi("Developed by Mustafa Emre KARTAL", 11f, SOLUK).apply { gravity = Gravity.CENTER; alpha = 0.7f }, olcu(DOLU, SAR, ust = 18))
    }

    private fun anahtarSatiri(baslik: String, alt: String, etiketi: String, acik: Boolean, degisti: (Boolean) -> Unit): LinearLayout {
        val satir = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val m = dikey()
        m.addView(yazi(baslik, 15f, BEYAZ))
        m.addView(yazi(alt, 12f, SOLUK))
        satir.addView(m, LinearLayout.LayoutParams(0, SAR, 1f))
        satir.addView(android.widget.Switch(this).apply {
            tag = etiketi
            isChecked = acik
            thumbTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(SARI, SOLUK))
            trackTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(SARI_SOLUK, CIZGI))
            setOnCheckedChangeListener { _, a -> degisti(a) }
        })
        return satir
    }

    /** Canli mikrofon seviyesi ve esik cizgisi. */
    inner class Olcer(ctx: android.content.Context) : View(ctx) {
        var seviye = -90f
        var esik = -38f
        var iletiyor = false
        private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        private fun x(db: Float) = width * ((db + 70f) / 70f).coerceIn(0f, 1f)
        override fun onDraw(c: android.graphics.Canvas) {
            val r = height / 2f
            p.color = YUZEY2
            c.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, p)
            p.color = if (iletiyor) Color.parseColor("#3DDC84") else SOLUK
            c.drawRoundRect(0f, 0f, max(height.toFloat(), x(seviye)), height.toFloat(), r, r, p)
            p.color = SARI
            c.drawRect(x(esik) - dp(1), 0f, x(esik) + dp(1), height.toFloat(), p)
        }
    }

    private fun kazaGoster(k: KazaDurumu?) {
        kazaPerde.visibility = if (k == null) View.GONE else View.VISIBLE
        if (k == null) return
        kazaBaslik.text = when {
            k.yardim -> "ACİL YARDIM"
            k.prova -> "PROVA · KAZA ALGILANDI"
            else -> "KAZA ALGILANDI"
        }
        val toplam = ((if (k.prova) SesServisi.provaSureMs else SesServisi.kazaSureMs) / 1000).toInt()
        kazaHalka.ayarla(k.kalan, toplam, if (k.gonderildi) (if (k.prova) "✓" else "!") else null)
        kazaIpucu.visibility = if (!k.gonderildi) View.VISIBLE else View.GONE
        val on = if (k.prova) "PROVA\n" else ""
        kazaYazi.text = on + when {
            k.yardim -> "Gruba acil yardım mesajı\nve konumun gitti.\nSorun çözülünce aşağıya dokun."
            !k.gonderildi && k.prova -> "Süre dolunca ne olacağı gösterilir.\nKimseye mesaj gitmeyecek."
            !k.gonderildi -> "Süre dolunca gruba konumun gider,\nacil kişilerine SMS atılır."
            k.prova -> "Prova bitti, kimseye mesaj gitmedi.\nGerçek kazada şimdi gruba ve\nacil kişilere haber giderdi."
            else -> "Gruba ve acil kişilerine\nhaber verildi.\nYanlış alarmsa İyiyim'e dokun."
        }
        (kazaPerde.findViewWithTag<View>("kazaIptal") as? TextView)?.text = when {
            k.yardim -> "SORUN ÇÖZÜLDÜ"
            k.prova && k.gonderildi -> "TAMAM"
            else -> "İYİYİM"
        }
    }

    private fun acilGoster(a: Map<String, AcilDurum>) {
        if (a.isEmpty()) { acilSerit.visibility = View.GONE; return }
        acilSerit.text = AracEkrani.acilYazi(a) + "\nHaritada gör ›"
        acilSerit.visibility = View.VISIBLE
    }

    private fun fisiltiGoster() {
        val f = SesServisi.fisilti.value
        val g = SesServisi.fisildayan.value
        fisiltiSerit.text = when {
            f != null -> "🤫 Sadece ${f.ad} duyuyor · Bitir"
            g != null -> "🤫 $g sana fısıldıyor"
            else -> ""
        }
        fisiltiSerit.visibility = if (f != null || g != null) View.VISIBLE else View.GONE
        sonKisiler = null
        if (hazir) goster(SesServisi.durum.value)
    }

    private fun asistanGoster() {
        if (!::asistanDugme.isInitialized) return
        asistanDugme.text = if (Asistan.odada()) "🤖  Asistanı gönder" else "🤖  Asistanı çağır"
    }

    private fun asistanBasildi() {
        if (!SesServisi.durum.value.bagli) return uyar("Önce sohbete bağlan")
        val cagir = !Asistan.odada()
        asistanDugme.isEnabled = false
        lifecycleScope.launch {
            val h = withContext(Dispatchers.IO) { Asistan.istek(this@MainActivity, cagir) }
            asistanDugme.isEnabled = true
            if (h == Asistan.ANAHTAR_YOK) anahtarSor() else uyar(h ?: if (cagir) "Asistan geliyor…" else "Asistan gidiyor")
        }
    }

    private fun anahtarSor() {
        val alan = android.widget.EditText(this).apply {
            tag = "groqAlan"
            hint = "gsk_…"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            isSingleLine = true
            val pano = getSystemService(android.content.ClipboardManager::class.java).primaryClip
            pano?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()?.trim()?.takeIf { it.startsWith("gsk_") }?.let { setText(it) }
        }
        val kutu = LinearLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(alan, LinearLayout.LayoutParams(DOLU, SAR)) }
        android.app.AlertDialog.Builder(this)
            .setTitle("Groq anahtarı")
            .setMessage("console.groq.com → API Keys → Create API Key. Anahtarı kopyala, buraya yapıştır. Anahtar telefonda tutulmaz, sadece sunucuya kaydedilir.")
            .setView(kutu)
            .setPositiveButton("Kaydet") { _, _ ->
                val a = alan.text.toString()
                if (a.isBlank()) return@setPositiveButton
                uyar("Anahtar deneniyor…")
                lifecycleScope.launch {
                    val h = withContext(Dispatchers.IO) { Asistan.anahtarKaydet(this@MainActivity, a) }
                    uyar(if (h == null) "Anahtar kaydedildi, asistan hazır" else if (h == Asistan.ANAHTAR_YOK) "Anahtar kaydedilemedi" else h)
                }
            }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    private fun telefonlar(): List<String> {
        val k = getSharedPreferences(Giris.KAYIT, MODE_PRIVATE)
        return listOf(SesServisi.ACIL_TELEFON, SesServisi.ACIL_TELEFON2, SesServisi.ACIL_TELEFON3).mapNotNull { KazaMesaji.numara(k.getString(it, null)) }.distinct()
    }

    private fun acilIzinleriIste() {
        val l = listOf(Manifest.permission.SEND_SMS, Manifest.permission.CALL_PHONE).filter { !izinVar(it) }
        if (l.isNotEmpty()) acilIzin.launch(l.toTypedArray())
    }

    private val acilIzin = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (!izinVar(Manifest.permission.SEND_SMS)) smsKilitli()
    }

    /** Dosyadan yuklenen uygulamalarda Android SMS iznini "kisitli ayar" olarak kilitler. */
    private fun smsKilitli() {
        android.app.AlertDialog.Builder(this)
            .setTitle("SMS izni kilitli")
            .setMessage("Uygulama Google Play'den gelmediği için Android SMS iznini kilitliyor. Kaza SMS'i için bir kez aç:\n\n" +
                "1) Aşağıdaki \"Ayarları aç\"a bas.\n2) Sağ üstteki ⋮ menüsüne bas → \"Kısıtlanmış ayarlara izin ver\".\n" +
                "3) İzinler → SMS → İzin ver.\n\nSonra buraya dön ve \"Deneme SMS'i\"ne bas.")
            .setPositiveButton("Ayarları aç") { _, _ ->
                try {
                    startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", packageName, null)))
                } catch (e: Exception) { }
            }
            .setNegativeButton("Sonra", null)
            .show()
    }

    private fun kazaProvasi() {
        if (!SesServisi.durum.value.bagli) return uyar("Prova için önce kanala bağlan")
        // Provada kimseye SMS, arama ya da grup mesaji gitmez.
        startService(Intent(this, SesServisi::class.java).setAction(SesServisi.KAZA_PROVA))
    }

    private fun acilYardimBasildi() {
        if (!SesServisi.durum.value.bagli) return uyar("Acil mesaj için önce kanala bağlan")
        android.app.AlertDialog.Builder(this)
            .setTitle("🆘 Acil yardım")
            .setMessage("Gruptaki herkese \"acil durum var\" mesajı ve konumun gidecek. Gönderilsin mi?")
            .setPositiveButton("Gönder") { _, _ -> startService(Intent(this, SesServisi::class.java).setAction(SesServisi.ACIL_YARDIM)) }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    /** Kapat alt panelin (varsa) hemen ustunde, SOS de Kapat'in ustunde durur. */
    private fun kapatYerlestir() {
        val alt = (if (altPanel.visibility == View.VISIBLE) altPanel.height else 0) + dp(ALT_MENU) + dp(12)
        for ((v, istenen) in listOf(kapatDugme to alt, sosDugme to alt + dp(52))) {
            val lp = v.layoutParams as FrameLayout.LayoutParams
            if (lp.bottomMargin != istenen) { lp.bottomMargin = istenen; v.post { v.layoutParams = lp } }
        }
    }

    /** Tek pencere: park yerini kaydetmek anlamliysa "Park ettim, kapat" / "Sadece kapat" / "Vazgec". */
    private fun cikisBasildi() {
        val n = KonumTakip.benim.value
        // Odada degilken kayitli bir park yeri varsa sorma: yuruyorken eski yerin ustune yazilmasin
        val sor = n != null && !Rol.yolcuMu(this) && (SesServisi.durum.value.acik || Motorum.park(this) == null)
        val p = android.app.AlertDialog.Builder(this)
            .setMessage("Odadan ve programdan çıkılacaktır.")
        if (sor) {
            p.setPositiveButton("Park ettim, kapat") { _, _ -> Motorum.parkKaydet(this, n!!); cik() }
                .setNegativeButton("Sadece kapat") { _, _ -> cik() }
                .setNeutralButton("Vazgeç", null)
        } else p.setPositiveButton("Tamam") { _, _ -> cik() }.setNegativeButton("Vazgeç", null)
        p.show()
    }

    /** Odadan ayrilinca: motoru park ettiyse unutmasin. Sonra (varsa) surus ozeti. */
    private fun ayrilincaSor(sorulsun: Boolean) {
        fun ozet() {
            Motorum.surus(this)?.takeIf { it.km >= 1f && System.currentTimeMillis() - it.son < Motorum.YENI_SURUS_MS }?.let { surusGoster(it) }
        }
        val n = KonumTakip.benim.value
        if (!sorulsun || n == null || Rol.yolcuMu(this)) return ozet()
        android.app.AlertDialog.Builder(this)
            .setTitle("🏍 Park yeri")
            .setMessage("Motoru park ettin mi? Yeri kaydedilsin.")
            .setPositiveButton("Evet, kaydet") { _, _ -> Motorum.parkKaydet(this, n); uyar("Park yeri kaydedildi") }
            .setNegativeButton("Hayır", null)
            .setOnDismissListener { ozet() }
            .show()
    }

    private fun cik() {
        try {
            startService(Intent(this, SesServisi::class.java).setAction(SesServisi.CIKIS))
        } catch (e: Exception) { }
        finishAndRemoveTask()
    }

    private fun denemeSms() {
        val l = telefonlar()
        if (l.isEmpty()) return uyar("Önce telefon yazıp Kaydet'e bas")
        if (!izinVar(Manifest.permission.SEND_SMS)) {
            acilIzinleriIste()
            return
        }
        val ad = (giris() as? Giris.Uye)?.ad ?: ad.deger().ifEmpty { "Bir arkadaşın" }
        try {
            val sm = if (Build.VERSION.SDK_INT >= 31) getSystemService(android.telephony.SmsManager::class.java)
            else @Suppress("DEPRECATION") android.telephony.SmsManager.getDefault()
            l.forEach { sm.sendMultipartTextMessage(it, null, sm.divideMessage(KazaMesaji.deneme(ad)), null, null) }
            uyar("${l.size} numaraya deneme SMS'i gönderildi")
        } catch (e: Exception) {
            uyar("SMS gönderilemedi: ${e.message}")
        }
    }

    /** Ilk acilista uygulamanin kullandigi butun izinler bir kerede istenir. */
    private val ilkIzin = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (!izinVar(Manifest.permission.SEND_SMS)) smsKilitli()
    }

    private fun ilkIzinleriIste() {
        val k = getSharedPreferences(Giris.KAYIT, MODE_PRIVATE)
        if (k.getBoolean("ilk_izinler", false) || testte) return
        k.edit().putBoolean("ilk_izinler", true).putBoolean("konum_soruldu", true).apply()
        val l = mutableListOf(
            Manifest.permission.RECORD_AUDIO, Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.SEND_SMS, Manifest.permission.CALL_PHONE,
        )
        if (Build.VERSION.SDK_INT >= 31) l += Manifest.permission.BLUETOOTH_CONNECT
        if (Build.VERSION.SDK_INT >= 33) l += Manifest.permission.POST_NOTIFICATIONS
        val eksik = l.filter { !izinVar(it) }
        if (eksik.isEmpty()) return
        android.app.AlertDialog.Builder(this)
            .setTitle("Gerekli izinler")
            .setMessage("Daltoncycles şu izinleri bir kerede soracak, hepsine izin ver:\n\n" +
                "• Mikrofon: konuşmak için\n• Konum: harita ve kaza konumu için\n• Bluetooth: interkom için\n" +
                "• Bildirim: uyarılar için\n• SMS ve telefon: kaza olursa acil kişilere haber ve arama için")
            .setPositiveButton("Tamam") { _, _ -> ilkIzin.launch(eksik.toTypedArray()) }
            .setCancelable(false)
            .show()
    }

    private val testte: Boolean by lazy {
        try { Class.forName("androidx.test.platform.app.InstrumentationRegistry"); true } catch (e: Throwable) { false }
    }

    private fun aileGoster() {
        if (!::aileDugme.isInitialized) return
        val a = AileLink.durum.value
        val d = SesServisi.durum.value
        aileDugme.visibility = if (a != null || d.acik) View.VISIBLE else View.GONE
        aileDugme.text = if (a != null) "👪  Aile izliyor" else "👪  Aile"
        aileDugme.setTextColor(if (a != null) KOYU else BEYAZ)
        aileDugme.background = basilir(kutu(if (a != null) SARI else YUZEY, 99))
    }

    private fun aileBasildi() {
        val a = AileLink.durum.value
        if (a != null) {
            android.app.AlertDialog.Builder(this)
                .setTitle("Aile linki açık")
                .setMessage("Linki tekrar paylaşabilir ya da kapatabilirsin. Kapatınca ailen artık konumunu göremez.")
                .setPositiveButton("Paylaş") { _, _ -> aileyePaylas(a.link) }
                .setNegativeButton("Kapat") { _, _ ->
                    lifecycleScope.launch { withContext(Dispatchers.IO) { AileLink.kapat(this@MainActivity) }; uyar("Aile linki kapatıldı") }
                }
                .setNeutralButton("Vazgeç", null)
                .show()
            return
        }
        if (!KonumTakip.izinVar(this)) return uyar("Önce konum iznini ver")
        android.app.AlertDialog.Builder(this)
            .setTitle("Ailene konumunu göster")
            .setMessage("Bir link oluşur. Linki açan kişi ${AileLink.SAAT} saat boyunca sadece senin konumunu haritada görür, grubu göremez. İstediğin an kapatabilirsin.")
            .setPositiveButton("Link oluştur") { _, _ ->
                aileDugme.isEnabled = false
                lifecycleScope.launch {
                    val hata = withContext(Dispatchers.IO) { AileLink.ac(this@MainActivity) }
                    aileDugme.isEnabled = true
                    if (hata != null) uyar(hata) else AileLink.durum.value?.let { aileyePaylas(it.link) }
                }
            }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    private fun aileyePaylas(link: String) {
        val ad = (giris() as? Giris.Uye)?.ad ?: ad.deger().ifEmpty { "Ben" }
        val metin = Aile.mesaj(ad, link, AileLink.SAAT)
        try {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, metin), "Linki gönder"))
        } catch (e: Exception) {
            uyar(link)
        }
    }

    private fun rotaSeridiYenile() {
        val r = SesServisi.rota.value
        if (r == null || Navigasyon.aktif()) { rotaSatiri.visibility = View.GONE; return }
        val d = SesServisi.durum.value
        rotaBitir.visibility = if (d.yonetebilir && d.bagli) View.VISIBLE else View.GONE
        rotaSatiri.visibility = View.VISIBLE
        val ben = KonumTakip.benim.value
        val sd = if (ben != null) Rota.sonrakiDurak(r, ben) else null
        rotaSerit.text = if (sd != null) "${Rota.mesafeMetni(sd.metre)} · ${sd.ad}\n${r.ad} · haritada gör ›" else "${r.ad} · ${Rota.mesafeMetni(r.uzunluk)}\nharitada gör ›"
        rotaSerit.visibility = View.VISIBLE
    }

    private fun olceriYenile() {
        val g = SesServisi.gurultu
        olcer.seviye = g.seviyeDb
        olcer.esik = g.esikDb
        olcer.iletiyor = g.iletiyor
        olcer.invalidate()
        olcerYazi.text = when {
            !SesServisi.durum.value.bagli -> "Ayarlamak için bağlan ve normal sesle konuş"
            SesServisi.durum.value.sessiz -> "Mikrofon kapalı"
            g.iletiyor -> "İletiliyor · sarı çizgiyi geçen ses gider"
            else -> "Susuyor · sarı çizgiyi geçen ses gider"
        }
    }

    // ---------- Olay sesleri ----------

    private fun sesleriGoster() {
        sesListe.removeAllViews()
        for (o in Sesler.Olay.values()) {
            val satir = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(8), 0, dp(4)) }
            val metin = dikey()
            metin.addView(yazi(o.baslik, 15f, BEYAZ))
            val ad = Sesler.ad(this, o)
            metin.addView(yazi(ad ?: "Sesli söyler", 12f, if (ad != null) SARI else SOLUK).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            satir.addView(metin, LinearLayout.LayoutParams(0, SAR, 1f))
            if (ad != null) {
                satir.addView(kucukDugme("Dinle", BEYAZ, YUZEY2) { sesDinle(o) }.apply { tag = "ses-dinle-${o.name}" }, LinearLayout.LayoutParams(SAR, dp(34)))
                satir.addView(
                    kucukDugme("Sil", KIRMIZI, KIRMIZI_SOLUK) {
                        Sesler.sil(this, o); sesleriGoster()
                        startService(Intent(this, SesServisi::class.java).setAction(SesServisi.ODA_SES_SIL).putExtra("olay", o.name))
                    }.apply { tag = "ses-sil-${o.name}" },
                    LinearLayout.LayoutParams(SAR, dp(34)).apply { marginStart = dp(6) },
                )
            }
            satir.addView(
                kucukDugme("Seç", KOYU, SARI) {
                    secilenOlay = o
                    try { sesSec.launch(arrayOf("audio/*")) } catch (e: Exception) { uyar("Dosya seçici açılamadı") }
                }.apply { tag = "ses-sec-${o.name}" },
                LinearLayout.LayoutParams(SAR, dp(34)).apply { marginStart = dp(6) },
            )
            sesListe.addView(satir, olcu(DOLU, SAR))
        }
    }

    private fun dosyaAdi(uri: android.net.Uri): String = try {
        contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        } ?: "ses dosyası"
    } catch (e: Exception) {
        "ses dosyası"
    }

    private fun sesKaydet(o: Sesler.Olay, uri: android.net.Uri) {
        lifecycleScope.launch {
            val ad = dosyaAdi(uri)
            val hata = withContext(Dispatchers.IO) {
                val g = try { contentResolver.openInputStream(uri) } catch (e: Exception) { null }
                    ?: return@withContext "Dosya açılamadı"
                Sesler.kaydet(this@MainActivity, o, g, ad) ?: run {
                    // Calinabilir mi? Degilse geri al.
                    val m = android.media.MediaPlayer()
                    try {
                        m.setDataSource(Sesler.dosya(this@MainActivity, o)!!.path)
                        m.prepare()
                        null
                    } catch (e: Exception) {
                        Sesler.sil(this@MainActivity, o)
                        "Bu dosya çalınamıyor, başka bir ses dosyası seç"
                    } finally {
                        m.release()
                    }
                }
            }
            sesleriGoster()
            if (hata == null && SesServisi.durum.value.bagli && SesServisi.durum.value.yonetebilir) {
                // Yoneticinin sesi odanin sesi olur: herkes duyar
                startService(Intent(this@MainActivity, SesServisi::class.java).setAction(SesServisi.ODA_SES_PAYLAS).putExtra("olay", o.name))
            }
            uyar(hata ?: if (SesServisi.durum.value.yonetebilir && o in Sesler.paylasilan)
                "${o.baslik}: $ad (sen girip çıkınca odadakiler de duyacak)" else "${o.baslik}: $ad")
        }
    }

    private fun sesDinle(o: Sesler.Olay) {
        val f = Sesler.dosya(this, o) ?: return
        dinleyici?.release()
        dinleyici = try {
            android.media.MediaPlayer().apply {
                setDataSource(f.path)
                prepare()
                start()
                setOnCompletionListener { it.release(); if (dinleyici === it) dinleyici = null }
            }
        } catch (e: Exception) {
            uyar("Çalınamadı"); null
        }
    }

    // ---------- Sunucu tasima ----------

    private fun tasimaSayfasi() = sayfa("Sunucuyu taşıma").apply {
        addView(etiket("TELEFONLARIN KULLANDIĞI ADRES"), olcu(DOLU, SAR, ust = 16))
        adresYazi = yazi("", 16f, SARI, kalin = true).apply { tag = "adresYazi"; setTextIsSelectable(true) }
        addView(adresYazi, olcu(DOLU, SAR, ust = 6))
        val satir = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        val m = dikey()
        m.addView(yazi("Adresi otomatik al", 15f, BEYAZ))
        m.addView(yazi("Kapatırsan bu telefon davetteki ya da elle yazdığın adresi kullanır", 12f, SOLUK))
        satir.addView(m, LinearLayout.LayoutParams(0, SAR, 1f))
        adresOtomatik = android.widget.Switch(context).apply {
            tag = "adresOtomatik"
            thumbTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(SARI, SOLUK))
            trackTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(SARI_SOLUK, CIZGI))
            setOnCheckedChangeListener { _, acik -> Adres.otomatikAyarla(context, acik); adresGoster() }
        }
        satir.addView(adresOtomatik)
        addView(satir, olcu(DOLU, SAR, ust = 14))
        addView(etiket("BAŞKA YERE KURMAK İÇİN"), olcu(DOLU, SAR, ust = 20))
        addView(
            yazi(
                "1) Daltoncycles-Sunucu klasörünü olduğu gibi yeni bilgisayara kopyala. ayar.yaml aynı kalmalı, yoksa davetler çalışmaz.\n" +
                    "2) Yeni yerin modeminde 7880 TCP, 7881 TCP ve 7882 UDP portlarını o bilgisayara yönlendir.\n" +
                    "3) DaltoncyclesSunucu.exe'yi aç, simgeye sağ tıkla. \"Telefon adresi\" satırında yeni adres yazar, tıklayınca kopyalanır.\n" +
                    "4) Aşağıdaki düğmeye bas. Açılan sayfada kalem simgesine dokun, adresi yenisiyle değiştir, \"Commit changes\" de.\n" +
                    "5) Birkaç dakika içinde bütün telefonlar yeni adrese bağlanır. Davetleri yeniden göndermen gerekmez.",
                13f, SOLUK,
            ).apply { setLineSpacing(0f, 1.25f) },
            olcu(DOLU, SAR, ust = 8),
        )
        addView(
            dugme("Adres dosyasını aç (GitHub)", SARI, KOYU, 15f) {
                try { startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(Adres.DUZENLE))) } catch (e: Exception) { uyar("Tarayıcı açılamadı") }
            }.apply { tag = "adresDuzenle" },
            olcu(DOLU, dp(50), ust = 14),
        )
    }

    private fun adresGoster() {
        val g = giris()
        val acik = Adres.otomatikMi(this)
        adresOtomatik.setOnCheckedChangeListener(null)
        adresOtomatik.isChecked = acik
        adresOtomatik.setOnCheckedChangeListener { _, a -> Adres.otomatikAyarla(this, a); adresGoster() }
        adresYazi.text = if (g == null) "Henüz davet yok" else Adres.etkin(this, g.sunucu)
    }

    private fun davetSayfasi() = sayfa("Arkadaşını davet et").apply {
        davetForm = dikey()
        davetForm.addView(
            yazi("Adını yaz, ona özel davet kodu oluşur, WhatsApp'tan gönderirsin.", 14f, SOLUK)
                .apply { setLineSpacing(0f, 1.2f) },
            olcu(DOLU, SAR, ust = 8),
        )
        davetAd = alan("Arkadaşının adı", "davetAd", kaydet = false)
        davetForm.addView(davetAd, olcu(DOLU, SAR, ust = 18))
        val ySatir = LinearLayout(context).apply { tag = "yetkiliSatir"; gravity = Gravity.CENTER_VERTICAL }
        davetYetkiliSatir = ySatir
        val yMetin = dikey()
        yMetin.addView(yazi("Yetkili yap", 15f, BEYAZ))
        yMetin.addView(yazi("Başkalarını susturup çıkarabilir, seni çıkaramaz", 12f, SOLUK))
        ySatir.addView(yMetin, LinearLayout.LayoutParams(0, SAR, 1f))
        yetkiliSec = android.widget.Switch(context).apply {
            tag = "yetkiliSec"
            thumbTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(SARI, SOLUK))
            trackTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(SARI_SOLUK, CIZGI))
        }
        ySatir.addView(yetkiliSec)
        davetForm.addView(ySatir, olcu(DOLU, SAR, ust = 14))
        davetForm.addView(dugme("Davet oluştur", SARI, KOYU, 16f) { davetOlustur() }.apply { tag = "davetUret" }, olcu(DOLU, dp(54), ust = 14))
        // Google Play linki: yazilirsa davet mesajina eklenir, bossa sadece kod gider
        val kp = getSharedPreferences(Giris.KAYIT, MODE_PRIVATE)
        davetForm.addView(etiket("GOOGLE PLAY LİNKİ"), olcu(DOLU, SAR, ust = 22))
        davetForm.addView(android.widget.EditText(context).apply {
            tag = "playLinki"
            hint = "Boş bırakırsan sadece davet kodu gider"
            setText(kp.getString(PLAY_LINKI, ""))
            setTextColor(BEYAZ); setHintTextColor(SOLUK); textSize = 14f
            background = kutu(YUZEY2, 14); setPadding(dp(14), dp(12), dp(14), dp(12))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
                override fun onTextChanged(a: CharSequence?, b: Int, c: Int, d: Int) {}
                override fun afterTextChanged(e: android.text.Editable?) { kp.edit().putString(PLAY_LINKI, e.toString().trim()).apply() }
            })
        }, olcu(DOLU, SAR, ust = 8))
        addView(davetForm)

        // Davet olusunca: 3 mesaji sirayla gonderme adimlari
        davetAdimlar = dikey().apply { visibility = View.GONE }
        davetKimYazi = yazi("", 14f, SOLUK).apply { setLineSpacing(0f, 1.2f) }
        davetAdimlar.addView(davetKimYazi, olcu(DOLU, SAR, ust = 8))
        davetAdimDugmeleri.clear()
        davetAdimlar.addView(
            dugme("📲  WhatsApp'ta gönder", SARI, KOYU, 17f) {
                davetSiradaki = -1
                whatsappaGonder(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, davetMesajlari.firstOrNull().orEmpty()))
            }.apply { tag = "davetWhatsapp" },
            olcu(DOLU, dp(58), ust = 16),
        )
        davetAdimlar.addView(
            dugme("📋  Kodu kopyala", YUZEY2, BEYAZ, 15f) {
                getSystemService(ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("davet", lastDavet.orEmpty()))
                uyar("Davet kodu kopyalandı")
            }.apply { tag = "davetKopyala" },
            olcu(DOLU, dp(48), ust = 8),
        )
        davetAdimlar.addView(dugme("Bitti", YUZEY, SOLUK, 15f) { sayfaKapat() }.apply { tag = "davetBitti" }, olcu(DOLU, dp(46), ust = 14))
        addView(davetAdimlar)
    }

    private fun kisiSayfasi() = sayfa("Grup").apply {
        kisiBaslik = getChildAt(1) as TextView
        radar = GrupRadari(context).apply { tag = "grupRadari"; visibility = View.GONE }
        addView(radar, LinearLayout.LayoutParams(DOLU, dp(1)))
        kisiListe = dikey()
        addView(kisiListe, LinearLayout.LayoutParams(DOLU, SAR).apply { topMargin = dp(4) })
    }

    // ---------- Sohbet odalari ----------

    private fun odalarSayfasi() = sayfa("Sohbet odaları").apply {
        tag = "odalarSayfa"
        addView(yazi("Bir odaya gir ya da kendi odanı kur", 13f, SOLUK), olcu(DOLU, SAR, ust = 2))
        addView(dugme("＋  Oda kur", SARI, KOYU, 16f) { odaKurPenceresi() }.apply { tag = "odaKur" }, olcu(DOLU, dp(52), ust = 14))
        odalarListe = dikey()
        addView(odalarListe, olcu(DOLU, SAR, ust = 4))
    }

    private var odalarIsi: kotlinx.coroutines.Job? = null

    /** Sayfa acik kaldikca liste 5 sn'de bir yenilenir. */
    private fun odalariIzle() {
        odalarIsi?.cancel()
        if (odalarListe.childCount == 0) odalarListe.addView(yazi("Odalar yükleniyor…", 14f, SOLUK), olcu(DOLU, SAR, ust = 16))
        odalarIsi = lifecycleScope.launch {
            while (acikSayfa == odalarSayfa) {
                if (basladi) odalariYenile()
                kotlinx.coroutines.delay(5000)
            }
        }
    }

    private suspend fun odalariYenile() {
        val g = Giris.kayitli(this)
        val (l, hata) = if (g == null) null to "Önce davet kodunu yapıştır"
        else withContext(Dispatchers.IO) { SohbetOdalari.liste(this@MainActivity, g) }
        odalarListe.removeAllViews()
        if (hata != null) odalarListe.addView(yazi(hata, 14f, SOLUK).apply { tag = "odalarHata" }, olcu(DOLU, SAR, ust = 16))
        if (l == null) return
        val acik = SesServisi.durum.value.acik
        fun kisi(n: Int?) = when (n) { null -> null; 0 -> "Boş"; else -> "$n kişi" }
        odaSatiri("🏠", "Geyik odası", listOfNotNull(kisi(l.geyik), "ana oda"), acik && Jeton.ODA == Jeton.ANA_ODA, Jeton.ANA_ODA, null) {
            sayfaKapat(); odayaGec(Jeton.ANA_ODA, null)
        }
        for (o in l.odalar) odaSatiri(
            if (o.sifreli) "🔒" else "💬", o.ad,
            listOfNotNull(kisi(o.kisi), "kuran " + if (o.benim) "sen" else o.kuran, if (o.sifreli) "şifreli" else null),
            acik && Jeton.ODA == o.kod, o.kod, if (o.benim || g is Giris.Yonetici) ({ odaKapatSor(o) }) else null,
        ) { if (o.sor) odaSifreSor(o) else odayaGir(o.kod, "") { uyar(it) } }
        if (l.odalar.isEmpty()) odalarListe.addView(
            yazi("Henüz başka oda yok. İlk odayı sen kur.", 14f, SOLUK).apply { gravity = Gravity.CENTER }, olcu(DOLU, SAR, ust = 18))
    }

    private fun odaSatiri(ikon: String, ad: String, alt: List<String>, burada: Boolean, kod: String, kapat: (() -> Unit)?, gir: () -> Unit) {
        val s = LinearLayout(this).apply {
            tag = "oda-$kod"
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(10), dp(10))
            background = kutu(YUZEY2, 18)
        }
        s.addView(yazi(ikon, 18f, SARI).apply { gravity = Gravity.CENTER; background = daire(SARI_SOLUK) }, LinearLayout.LayoutParams(dp(42), dp(42)))
        val orta = dikey().apply { setPadding(dp(12), 0, dp(6), 0) }
        orta.addView(yazi(ad, 16f, BEYAZ, kalin = true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        orta.addView(yazi(alt.joinToString(" · "), 12f, SOLUK).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, olcu(DOLU, SAR, ust = 2))
        s.addView(orta, LinearLayout.LayoutParams(0, SAR, 1f))
        if (kapat != null) s.addView(yazi("⋯", 22f, BEYAZ, kalin = true).apply {
            tag = "odaMenu-$kod"; contentDescription = "$ad odasını kapat"; gravity = Gravity.CENTER; setOnClickListener { kapat() }
        }, LinearLayout.LayoutParams(dp(40), dp(44)))
        s.addView(
            if (burada) yazi("● Buradasın", 12f, YESIL, kalin = true).apply { setPadding(dp(4), 0, dp(4), 0) }
            else yazi("Gir", 14f, KOYU, kalin = true).apply {
                tag = "odaGir-$kod"; gravity = Gravity.CENTER; setPadding(dp(18), dp(11), dp(18), dp(11))
                background = basilir(kutu(SARI, 99)); setOnClickListener { gir() }
            }, LinearLayout.LayoutParams(SAR, SAR))
        odalarListe.addView(s, olcu(DOLU, SAR, ust = 10))
    }

    private fun odaAlani(ipucu: String, etiketi: String, sifre: Boolean) = EditText(this).apply {
        tag = etiketi; hint = ipucu; maxLines = 1; textSize = 16f
        setTextColor(BEYAZ); setHintTextColor(SOLUK)
        background = kutu(ZEMIN, 14, CIZGI); setPadding(dp(14), dp(14), dp(14), dp(14))
        filters = arrayOf(android.text.InputFilter.LengthFilter(if (sifre) 40 else 30))
        inputType = android.text.InputType.TYPE_CLASS_TEXT or
            if (sifre) android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD else android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        typeface = android.graphics.Typeface.DEFAULT // sifre alani daktilo yazisina donmesin
    }

    /** Hata olursa pencere acik kalir, hata altta yazar. is_: (hatayi goster, kapat) */
    private fun odaPenceresi(baslik: String, aciklama: String, dugmeAdi: String, alanlar: List<EditText>, is_: ((String) -> Unit, () -> Unit) -> Unit) {
        val hata = yazi("", 13f, KIRMIZI).apply { tag = "odaHata"; visibility = View.GONE }
        val govde = dikey().apply { setPadding(dp(20), dp(20), dp(20), dp(12)) }
        govde.addView(yazi(baslik, 21f, BEYAZ, kalin = true))
        govde.addView(yazi(aciklama, 13f, SOLUK).apply { setLineSpacing(0f, 1.15f) }, olcu(DOLU, SAR, ust = 4))
        alanlar.forEach { govde.addView(it, olcu(DOLU, SAR, ust = 12)) }
        govde.addView(hata, olcu(DOLU, SAR, ust = 8))
        val p = android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar).setView(govde).create()
        val b = dugme(dugmeAdi, SARI, KOYU, 16f) {}.apply { tag = "odaTamam" }
        b.setOnClickListener {
            b.isEnabled = false; b.alpha = 0.5f; hata.visibility = View.GONE
            is_({ m -> b.isEnabled = true; b.alpha = 1f; hata.text = m; hata.visibility = View.VISIBLE }, { if (!isFinishing) p.dismiss() })
        }
        govde.addView(b, olcu(DOLU, dp(52), ust = 16))
        govde.addView(dugme("Vazgeç", Color.TRANSPARENT, SOLUK, 15f) { p.dismiss() }, olcu(DOLU, dp(46), ust = 4))
        p.setOnShowListener { p.window?.setBackgroundDrawable(kutu(YUZEY, 24)) }
        odaPencere = p
        p.show()
        p.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        alanlar.first().requestFocus()
    }

    /** Testler icin: son uretilen davet. */
    val sonDavet: String? get() = lastDavet
    val davetAlani: EditText get() = davetAd

    /** Testler icin: acik oda penceresi. */
    var odaPencere: android.app.AlertDialog? = null

    private fun odaKurPenceresi() {
        val g = Giris.kayitli(this) ?: return uyar("Önce davet kodunu yapıştır")
        val adAlan = odaAlani("Oda adı (örn. Ağva turu)", "odaAdi", false)
        val sifreAlan = odaAlani("Şifre (boş bırakırsan şifresiz)", "odaSifresi", true)
        odaPenceresi("Yeni oda", "Yöneticiye şifre sorulmaz. Doğru şifreyi giren kişiye bir daha sorulmaz.", "Kur ve gir", listOf(adAlan, sifreAlan)) { hata, kapat ->
            val a = adAlan.text.toString().trim()
            if (a.length < 2) return@odaPenceresi hata("Oda adı en az 2 harf olsun")
            lifecycleScope.launch {
                val c = withContext(Dispatchers.IO) { SohbetOdalari.kur(this@MainActivity, g, a, sifreAlan.text.toString()) }
                if (!c.tamam) return@launch hata(SohbetOdalari.hataMetni(c))
                kapat()
                odayaGir(c.j.getString("kod"), "") { uyar(it) }
            }
        }
    }

    private fun odaSifreSor(o: SohbetOda) {
        val alan = odaAlani("Oda şifresi", "odaSifresi", true)
        odaPenceresi("🔒 ${o.ad}", "Bu oda şifreli. Şifreyi odayı kuran ${o.kuran} biliyor.", "Gir", listOf(alan)) { hata, kapat ->
            odayaGir(o.kod, alan.text.toString(), kapat, hata)
        }
    }

    /** Once sunucuya sorar (oda duruyor mu, sifre dogru mu); olmazsa bulundugun odadan cikmazsin. */
    private fun odayaGir(kod: String, sifre: String, tamam: () -> Unit = {}, hata: (String) -> Unit) {
        val g = Giris.kayitli(this) ?: return hata("Önce davet kodunu yapıştır")
        lifecycleScope.launch {
            val c = withContext(Dispatchers.IO) { SohbetOdalari.gir(this@MainActivity, g, kod, sifre) }
            if (!c.tamam) return@launch hata(SohbetOdalari.hataMetni(c))
            Odalar.sohbetAdiKoy(this@MainActivity, kod, c.j.optString("ad"))
            tamam()
            sayfaKapat()
            odayaGec(kod, null)
        }
    }

    private fun odaKapatSor(o: SohbetOda) {
        val g = Giris.kayitli(this) ?: return
        android.app.AlertDialog.Builder(this).setTitle("${o.ad} kapatılsın mı?")
            .setMessage("Oda herkes için silinir. İçeridekiler Geyik odasına döner.")
            .setPositiveButton("Odayı kapat") { _, _ ->
                lifecycleScope.launch {
                    val c = withContext(Dispatchers.IO) { SohbetOdalari.sil(this@MainActivity, g, o.kod) }
                    uyar(if (c.tamam) "${o.ad} kapatıldı" else SohbetOdalari.hataMetni(c))
                    if (acikSayfa == odalarSayfa) odalariYenile()
                }
            }.setNegativeButton("Vazgeç", null).show()
    }

    // ---------- Alt menu ----------

    private fun altMenuKur(): View {
        val m = LinearLayout(this).apply {
            tag = "altMenu"
            setBackgroundColor(Color.parseColor("#0B0B0D"))
            gravity = Gravity.CENTER_VERTICAL
            elevation = dp(12).toFloat()
        }
        fun oge(ad: String, etiket: String, ikon: Int, tikla: () -> Unit) {
            val hucre = dikey().apply {
                tag = "menu-$ad"
                gravity = Gravity.CENTER
                contentDescription = etiket
                background = basilir(kutu(Color.TRANSPARENT, 16))
                setOnClickListener {
                    // Rotalar acikken baska sekmeye basilirsa (ya da tekrar Rotalar'a) pencere kapanir
                    val rotaAcikti = rotaPencere != null
                    rotaPencere?.dismiss(); rotaPencere = null
                    if (ad == "rotalar" && rotaAcikti) menuGuncelle() else tikla()
                }
            }
            val ik = ImageView(this).apply { setImageResource(ikon); imageTintList = ColorStateList.valueOf(SOLUK) }
            val hap = FrameLayout(this).apply { addView(ik, FrameLayout.LayoutParams(dp(22), dp(22), Gravity.CENTER)) }
            hucre.addView(hap, LinearLayout.LayoutParams(dp(56), dp(30)).apply { gravity = Gravity.CENTER_HORIZONTAL })
            val y = yazi(etiket, 11f, SOLUK, kalin = true).apply { gravity = Gravity.CENTER }
            hucre.addView(y, olcu(DOLU, SAR, ust = 2))
            menuOgeleri += Triple(ad, ik, y)
            m.addView(hucre, LinearLayout.LayoutParams(0, DOLU, 1f))
        }
        oge("sohbet", "Harita", R.drawable.i_harita) { sayfaKapat() }
        oge("rotalar", "Yolculuk", R.drawable.i_rota) { sayfaKapat(); rotalariAc() }
        oge("odalar", "Odalar", R.drawable.i_oda) { if (acikSayfa == odalarSayfa) sayfaKapat() else sayfaAc(odalarSayfa) }
        oge("grup", "Grup", R.drawable.i_grup) { if (acikSayfa == kisiSayfa) sayfaKapat() else sayfaAc(kisiSayfa) }
        oge("ayarlar", "Ayarlar", R.drawable.i_daha) { if (acikSayfa == ayarSayfa) sayfaKapat() else sayfaAc(ayarSayfa) }
        menuGuncelle()
        return m
    }

    /** Rotalar penceresi alt menunun ustunde acilir; menu gorunur ve dokunulabilir kalir. */
    private fun rotalariAc() {
        rotaPencere?.dismiss()
        val p = RotaIsleri.listeGoster(this, lifecycleScope)
        rotaPencere = p
        p.setOnDismissListener { if (rotaPencere === p) { rotaPencere = null; menuGuncelle() } }
        p.window?.let { w ->
            w.clearFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            w.addFlags(android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)
            val menu = window.decorView.findViewWithTag<View>("altMenu")
            val menuBoy = (menu?.height ?: 0).takeIf { it > 0 } ?: dp(ALT_MENU)
            val alt = window.decorView.height - (menu?.let { val r = IntArray(2); it.getLocationOnScreen(r); r[1] } ?: (window.decorView.height - menuBoy))
            w.attributes = w.attributes.apply {
                gravity = Gravity.BOTTOM
                y = alt + dp(6)
                width = WindowManager.LayoutParams.MATCH_PARENT
            }
            w.setLayout(window.decorView.width - dp(16), WindowManager.LayoutParams.WRAP_CONTENT)
            val ust = window.decorView.height - alt - dp(80)
            w.decorView.post { if (w.decorView.height > ust) w.setLayout(window.decorView.width - dp(16), ust) }
        }
        menuGuncelle()
    }

    private fun menuGuncelle() {
        val aktif = when {
            rotaPencere != null -> "rotalar"
            else -> when (acikSayfa) {
            null -> "sohbet"
            kisiSayfa -> "grup"
            odalarSayfa -> "odalar"
            ayarSayfa -> "ayarlar"
            else -> ""
            }
        }
        for ((ad, ik, y) in menuOgeleri) {
            val on = ad == aktif
            ik.imageTintList = ColorStateList.valueOf(if (on) SARI else SOLUK)
            y.setTextColor(if (on) SARI else SOLUK)
            (ik.parent as View).background = if (on) kutu(SARI_SOLUK, 99) else null
        }
    }

    /** Grup radarini konumlarla gunceller (sayfa aciksa). */
    private fun radarGuncelle() {
        val ben = KonumTakip.benim.value
        if (ben != null) yonTakip.guncelle(ben)
        if (acikSayfa != kisiSayfa) return
        radar.ben = ben
        radar.yon = yonTakip.yon
        val simdi = System.currentTimeMillis()
        radar.kisiler = SesServisi.konumlar.value.filter { simdi - it.value.zaman < 5 * 60_000 }.map { Triple(it.key, it.value.ad, it.value.nokta) }
        radar.konusanlar = SesServisi.durum.value.kisiler.filter { it.konusuyor }.map { it.kimlik }.toSet()
        radar.yenile()
    }

    private var mesajIsi: kotlinx.coroutines.Job? = null
    private fun mesajGoster(m: GelenMesaj?) {
        if (m == null || System.currentTimeMillis() - m.zaman > 10_000) return
        mesajIsi?.cancel()
        mesajSerit.text = "📢  ${m.ad}: ${m.metin}"
        mesajSerit.visibility = if (acikSayfa == ayarSayfa) View.GONE else View.VISIBLE
        mesajIsi = lifecycleScope.launch { kotlinx.coroutines.delay(8000); mesajSerit.visibility = View.GONE }
    }

    private var baslaIsi: kotlinx.coroutines.Job? = null
    private fun baslaGoster(b: BaslaMesaji?) {
        if (b == null || System.currentTimeMillis() - b.zaman > 15_000) return
        baslaIsi?.cancel()
        baslaPerde.findViewWithTag<TextView>("baslaAlt").text = "${b.rota} rotası başladı\n${b.kimden} iyi yolculuklar diliyor"
        baslaPerde.visibility = View.VISIBLE
        baslaIsi = lifecycleScope.launch { kotlinx.coroutines.delay(6000); baslaPerde.visibility = View.GONE }
    }

    /** Kanala bagli degilken de hava, hiz siniri ve radar bilgisi gelsin (sessiz; bagliyken servis yapar). */
    private var yolIsi: kotlinx.coroutines.Job? = null
    private fun yolIzleyiciAyarla() {
        val gerek = !SesServisi.durum.value.acik && KonumTakip.izinVar(this)
        if (gerek && yolIsi == null) {
            yolIsi = lifecycleScope.launch { YolIzleyici(applicationContext, { m -> android.util.Log.i("Daltoncycles", "yol (sessiz): $m") }) { false }.calis() }
        } else if (!gerek && yolIsi != null) {
            yolIsi?.cancel(); yolIsi = null
        }
    }

    /** Ust bardaki hiz gostergesi: konum aciksa ve hareket varsa. */
    private fun hizGoster() {
        val h = KonumTakip.hizKmh
        val taze = h != null && System.currentTimeMillis() - KonumTakip.hizZamani < 5000
        val sinir = YolIzleyici.hizSiniri.value
        // Hiz ya da yolun hiz siniri biliniyorsa (bagli olmasan da) ustte gosterilir
        hizYazi.visibility = if (taze || sinir != null) View.VISIBLE else View.GONE
        val asti = taze && sinir != null && h!! >= sinir * 1.1f + 3
        hizYazi.text = listOfNotNull(if (taze) "${h!!.roundToInt()} km/s" else null, sinir?.let { "sınır $it" }).joinToString(" · ")
        hizYazi.background = kutu(if (asti) Color.parseColor("#E5322D") else YUZEY2, 99)
    }

    private fun sayfaAc(s: View) {
        acikSayfa?.visibility = View.GONE
        acikSayfa = s
        if (s == ayarSayfa && ::mesajSerit.isInitialized) mesajSerit.visibility = View.GONE
        anaHarita?.onStop() // sayfa haritayi ortuyor: cizimi durdur (pil ve GPU)
        if (::hizYazi.isInitialized) menuGuncelle()
        if (s == odalarSayfa) odalariIzle()
        if (s == kisiSayfa && ::radar.isInitialized) radarGuncelle()
        perde.visibility = View.VISIBLE
        perde.alpha = 0f
        perde.animate().alpha(1f).setDuration(180).start()
        s.visibility = View.VISIBLE
        s.translationY = dp(300).toFloat()
        s.animate().translationY(0f).setDuration(240).start()
    }

    private fun sayfaKapat() {
        acikSayfa?.visibility = View.GONE
        acikSayfa = null
        anaHarita?.let { if (basladi) it.onStart(); if (etkin) it.onResume() }
        if (::hizYazi.isInitialized) menuGuncelle()
        perde.visibility = View.GONE
        currentFocus?.clearFocus()
    }

    // ---------- Ekran ----------

    private fun goster(d: Durum) {
        val g = giris()
        val yonetici = g is Giris.Yonetici
        val yetkili = (if (d.acik) d.yetkili else (g as? Giris.Uye)?.yetkili == true)
        rozet.visibility = if (yonetici || yetkili) View.VISIBLE else View.GONE
        rozet.text = if (yonetici) "YÖNETİCİ" else "YETKİLİ"
        val oturum = YoneticiGiris.acikMi(this)
        val uye = g is Giris.Uye
        girisKutusu.visibility = if (oturum || uye) View.GONE else View.VISIBLE
        yoneticiEtiket.visibility = if (uye && !oturum) View.GONE else View.VISIBLE
        oturumKutusu.visibility = if (oturum) View.VISIBLE else View.GONE
        davetUst.visibility = if (davetEdebilir()) View.VISIBLE else View.GONE
        davetYetkiliSatir.visibility = if (yonetici) View.VISIBLE else View.GONE // yetkiliyi sadece yonetici atar

        yorunge.kisiler = d.kisiler
        yorunge.bagli = d.bagli
        hizliDugme.visibility = if (d.bagli) View.VISIBLE else View.GONE
        molaDugme.visibility = if (d.bagli) View.VISIBLE else View.GONE
        gerideKutu.visibility = if (d.bagli && d.yonetebilir) View.VISIBLE else View.GONE
        sesBolumu.visibility = if (Giris.kayitli(this) is Giris.Uye) View.GONE else View.VISIBLE
        aileGoster()
        asistanGoster()
        val hosgeldin = g == null && !d.acik
        karsilama.visibility = if (hosgeldin) View.VISIBLE else View.GONE
        if (d.acik) secimPerde.visibility = View.GONE
        // Bagliyken ortada surus haritasi (ayarlardan kapatilabilir)
        val haritaGoster = !hosgeldin && getSharedPreferences(Giris.KAYIT, MODE_PRIVATE).getBoolean(ANA_HARITA, true)
        if (haritaGoster && anaHarita == null) {
            anaHarita = try {
                AnaHarita(this, null).also { h ->
                    ortaAlan.addView(h.kutu, 0, FrameLayout.LayoutParams(DOLU, DOLU))
                    if (basladi && acikSayfa == null) h.onStart()
                    if (etkin && acikSayfa == null) h.onResume()
                }
            } catch (e: Throwable) {
                android.util.Log.w("Daltoncycles", "ana harita açılamadı: $e")
                null
            }
        }
        // Gizlerken GONE yapma: calisan GL yuzeyi gizlenince cizim kilitlenebiliyor. Durdur, yok et, cikar.
        if (!haritaGoster) anaHarita?.let { h ->
            anaHarita = null
            try { h.onDestroy() } catch (e: Throwable) { android.util.Log.w("Daltoncycles", "ana harita kapatılamadı: $e") }
            ortaAlan.removeView(h.kutu)
        }
        if (haritaGoster != sonHaritaGoster) { sonHaritaGoster = haritaGoster; android.util.Log.i("Daltoncycles", "ana harita: ${if (haritaGoster) "açık" else "kapalı"} (acik=${d.acik}, hosgeldin=$hosgeldin)") }
        val haritada = haritaGoster && anaHarita != null
        yorunge.visibility = if (hosgeldin || haritada) View.INVISIBLE else View.VISIBLE
        // Surus gorunumu: bagliyken kisiler haritanin altinda yan yana; buyuk yazi kuculur, harita buyur
        anaHarita?.kisileriGoster((if (d.bagli) d.kisiler else emptyList()) + RotaDeneme.kisiler.value)
        val yolcu = Rol.yolcuMu(this)
        rolCip.visibility = if (d.acik) View.VISIBLE else View.GONE
        rolCip.text = if (yolcu) "👤  Yolcu  ⇄" else "🏍  Sürücü  ⇄"
        aramaKutusu.visibility = View.GONE // arama kaldirildi: rota Google/Yandex linkinden
        altPanel.visibility = if (hosgeldin) View.GONE else View.VISIBLE
        sagKatman.visibility = if (haritada && d.acik) View.VISIBLE else View.GONE
        // Ana ekranda alt menu sade: grup yalniz odadayken
        for ((ad, ik, y) in menuOgeleri) {
            if (ad == "grup") (ik.parent.parent as View).visibility = if (d.acik) View.VISIBLE else View.GONE
        }
        kapatDugme.post { kapatYerlestir() }
        sosDugme.visibility = if (d.bagli && !yolcu && !hosgeldin) View.VISIBLE else View.GONE
        kisiCip.visibility = if (d.acik) View.VISIBLE else View.GONE
        val rotaVar = SesServisi.rota.value != null
        odaCip.visibility = if (d.acik && (Odalar.rotaKurali() || rotaVar)) View.VISIBLE else View.GONE
        if (Odalar.rotaKurali()) { odaCip.text = "🏠  Geyik odasına dön"; odaCip.background = basilir(kutu(YUZEY2, 99)); odaCip.setTextColor(BEYAZ) }
        else { odaCip.text = "🎧  Rota odasına katıl"; odaCip.background = basilir(kutu(SARI, 99)); odaCip.setTextColor(KOYU) }
        rotaOlusturDugme.visibility = if (d.bagli && d.yonetebilir && SesServisi.rota.value == null) View.VISIBLE else View.GONE
        kisayolSatiri.visibility = View.GONE

        val konusan = d.kisiler.firstOrNull { it.konusuyor && !it.ben } ?: d.kisiler.firstOrNull { it.konusuyor }
        buyukAd.text = when {
            hosgeldin -> ""
            d.bagli && d.aramada -> "Beklemede"
            d.bagli && konusan != null -> konusan.ad
            d.bagli -> "${d.kisiler.size} kişi odada"
            d.acik -> "Bağlanıyor"
            d.bilgi.isNotEmpty() -> "Odadan çıktın"
            else -> "Hazırsın"
        }
        durumYazi.text = when {
            hosgeldin -> ""
            d.bagli && d.aramada -> "Arama ya da başka uygulama bitince kendiliğinden döner"
            d.bagli && konusan != null -> if (konusan.ben) "Seni herkes duyuyor" else "konuşuyor"
            d.bagli -> "Kimse konuşmuyor · konuşunca herkes duyar"
            d.acik -> d.mesaj
            d.bilgi.isNotEmpty() -> d.bilgi
            g is Giris.Yonetici && ad.deger().isEmpty() -> "Önce ayarlardan adını yaz"
            else -> "${(g as? Giris.Uye)?.ad ?: ad.deger()} olarak katılacaksın"
        }
        durumYazi.setTextColor(
            when {
                d.bagli && konusan != null && !konusan.ben -> SARI
                !d.acik && d.bilgi.isNotEmpty() -> KIRMIZI
                else -> SOLUK
            },
        )
        val odaAdi = if (Odalar.sohbetteMi()) "ODA · " + Odalar.sohbetAdi(this) else if (Odalar.rotadaMi()) "ROTA ODASI · " + (SesServisi.rota.value?.ad ?: "") else "GEYİK ODASI"
        hat.text = (odaAdi + (if (d.bagli) "  ● CANLI" else "") + (if (yolcu) "  · YOLCU" else "  · SÜRÜCÜ")).uppercase(java.util.Locale("tr"))
        hat.setTextColor(if (d.bagli) SARI else SOLUK)

        // Alt dugmeler
        kisilerDugme.visibility = if (d.acik) View.VISIBLE else View.GONE
        mikrofon.visibility = if (d.acik) View.VISIBLE else View.GONE
        mikrofon.background = basilir(daire(if (d.sessiz) KIRMIZI else SARI))
        mikrofonIkon.setImageResource(if (d.sessiz) R.drawable.i_mik_kapali else R.drawable.i_mik)
        mikrofonIkon.imageTintList = ColorStateList.valueOf(if (d.sessiz) BEYAZ else KOYU)
        mikrofonYazi.text = when {
            !d.acik -> ""
            d.sessiz -> "Mikrofon kapalı · dinliyorsun"
            else -> "Mikrofon açık"
        }
        baglan.visibility = if (hosgeldin) View.GONE else View.VISIBLE
        (baglan.layoutParams as LinearLayout.LayoutParams).width = if (d.acik) dp(52) else dp(130)
        (baglan.layoutParams as LinearLayout.LayoutParams).height = if (d.acik) dp(52) else dp(56)
        baglan.requestLayout()
        baglan.background = basilir(if (d.acik) daire(KIRMIZI_SOLUK) else kutu(SARI, 99))
        baglanYazi.visibility = if (d.acik) View.GONE else View.VISIBLE
        baglanIkon.visibility = if (d.acik) View.VISIBLE else View.GONE
        baglanIkon.imageTintList = ColorStateList.valueOf(KIRMIZI)
        baglan.contentDescription = if (d.acik) "Ayrıl" else "Bağlan"

        if (d.acik || hosgeldin) sunucuDurum.visibility = View.GONE
        kodGoster(g)
        if (d.kisiler != sonKisiler || d.yonetebilir != sonYonetici) {
            sonKisiler = d.kisiler
            sonYonetici = d.yonetebilir
            kisileriGoster(d.kisiler, d.yonetebilir, d.yonetici)
        }
        if (d.bilgi.isNotEmpty() && d.bilgi != sonBilgi) uyar(d.bilgi)
        sonBilgi = d.bilgi
        if (!d.acik && acikSayfa == kisiSayfa) sayfaKapat()
        if (d.acik) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun kodGoster(g: Giris?) {
        kodDurumu.text = when (g) {
            is Giris.Yonetici -> "Yönetici"
            is Giris.Uye -> "${g.ad} için davet"
            null -> "Davet yok"
        }
        kodDurumu.setTextColor(if (g != null) BEYAZ else SOLUK)
        kodDugme.text = if (g != null) "Değiştir" else "Yapıştır"
        // Davetle gelen kisinin adi davetten gelir, degistirilemez.
        val uye = g as? Giris.Uye
        if (uye != null && ad.deger() != uye.ad) ad.setText(uye.ad)
        ad.isEnabled = uye == null
        ad.alpha = if (uye == null) 1f else 0.55f
    }

    private fun kisileriGoster(kisiler: List<Kisi>, yonetebilir: Boolean, benYonetici: Boolean) {
        val r = SesServisi.rota.value
        val odaAd = if (Odalar.sohbetteMi()) Odalar.sohbetAdi(this) else if (Odalar.rotadaMi()) (r?.ad ?: "Rota odası") else "Geyik odası"
        kisiBaslik.text = "Grup"
        kisiListe.removeAllViews()
        val konumlar = SesServisi.konumlar.value
        val simdi = System.currentTimeMillis()
        val ben = KonumTakip.benim.value
        val yolcuyum = Rol.yolcuMu(this)
        val roller = SesServisi.roller.value
        fun konumu(k: Kisi) = konumlar[k.kimlik]?.takeIf { simdi - it.zaman < 5 * 60_000 }
        // Rolunu bildirmeyen eski surumlerde konumu gelen surucu sayilir
        fun surucu(k: Kisi) = if (k.ben) !yolcuyum else roller[k.kimlik]?.not() ?: (konumu(k) != null)

        // Ust ozet karti
        val ozet = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = kutu(YUZEY, 18)
        }
        val oy = dikey()
        oy.addView(yazi(odaAd, 18f, BEYAZ, kalin = true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
        val surucuSay = kisiler.count { surucu(it) }
        oy.addView(yazi("${kisiler.size} kişi bağlı · $surucuSay sürücü · ${kisiler.size - surucuSay} yolcu", 13f, SOLUK), olcu(DOLU, SAR, ust = 2))
        ozet.addView(oy, LinearLayout.LayoutParams(0, SAR, 1f))
        ozet.addView(yazi("● CANLI", 11f, if (kisiler.isNotEmpty()) YESIL else SOLUK, kalin = true))
        kisiListe.addView(ozet, olcu(DOLU, SAR, ust = 4))

        if (kisiler.isEmpty()) {
            kisiListe.addView(yazi("Kimse bağlı değil. Bağlanınca grup burada görünür.", 14f, SOLUK).apply { gravity = Gravity.CENTER },
                olcu(DOLU, SAR, ust = 30))
        }

        fun satirKur(k: Kisi): View {
            val kart = LinearLayout(this).apply {
                tag = "kisi-${k.ad}"
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(10), dp(8), dp(10))
            }
            // Avatar: konusan sari halkali
            val renkler = intArrayOf(SARI, YESIL, Color.parseColor("#5BC0EB"), Color.parseColor("#FF8C42"), Color.parseColor("#B99BFF"), Color.parseColor("#F5F5F7"))
            val renk = if (surucu(k)) renkler[Math.abs(k.ad.hashCode()) % renkler.size] else Color.parseColor("#5E6170")
            val avatar = yazi(k.ad.take(1).uppercase(java.util.Locale("tr")), 17f, KOYU, kalin = true).apply {
                gravity = Gravity.CENTER
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL; setColor(renk)
                    if (k.konusuyor) setStroke(dp(3), SARI)
                }
            }
            kart.addView(avatar, LinearLayout.LayoutParams(dp(44), dp(44)))
            val orta = dikey().apply { setPadding(dp(12), 0, dp(6), 0) }
            val adSatir = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            adSatir.addView(yazi(k.ad, 16f, BEYAZ, kalin = true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END },
                LinearLayout.LayoutParams(SAR, SAR, 0f))
            fun rozet(m: String, zemin: Int, yz: Int) = adSatir.addView(yazi(m, 10f, yz, kalin = true).apply {
                setPadding(dp(6), dp(2), dp(6), dp(2)); background = kutu(zemin, 6)
            }, LinearLayout.LayoutParams(SAR, SAR).apply { marginStart = dp(6) })
            if (k.ben) rozet("SEN", YUZEY2, BEYAZ)
            if (r != null && r.liderAd == k.ad) rozet("KAPTAN", SARI, KOYU)
            else if (k.yonetici) rozet("YÖNETİCİ", SARI_SOLUK, SARI)
            else if (k.yetkili) rozet("YETKİLİ", SARI_SOLUK, SARI)
            orta.addView(adSatir)
            val kn = konumu(k)
            val durum = when {
                k.konusuyor -> "🎙 konuşuyor"
                k.sesKapali -> "🔇 mikrofon kapalı"
                k.ben -> if (yolcuyum) "yolcu · haritada görünmüyorsun" else "sürücü"
                kn != null && ben != null -> "${Rota.mesafeMetni(Rota.mesafe(ben, kn.nokta))} uzakta" + if (kn.hiz >= 5f) " · ${kn.hiz.toInt()} km/s" else ""
                kn != null -> "haritada"
                surucu(k) -> "sürücü · konum bekleniyor"
                else -> "yolcu"
            }
            orta.addView(yazi(durum, 12f, if (k.konusuyor) SARI else SOLUK), olcu(DOLU, SAR, ust = 2))
            kart.addView(orta, LinearLayout.LayoutParams(0, SAR, 1f))
            if (!k.ben) {
                kart.addView(yazi("⋯", 22f, BEYAZ, kalin = true).apply {
                    tag = "kisiMenu-${k.ad}"
                    gravity = Gravity.CENTER
                    background = basilir(daire(YUZEY2))
                    setOnClickListener { kisiMenusu(k, yonetebilir, benYonetici) }
                }, LinearLayout.LayoutParams(dp(40), dp(40)))
            }
            return kart
        }

        fun bolum(baslik: String, l: List<Kisi>) {
            if (l.isEmpty()) return
            kisiListe.addView(etiket("$baslik · ${l.size}"), olcu(DOLU, SAR, ust = 18))
            val kutu = dikey().apply { background = kutu(YUZEY, 18) }
            l.forEachIndexed { i, k ->
                if (i > 0) kutu.addView(View(this).apply { setBackgroundColor(CIZGI) }, LinearLayout.LayoutParams(DOLU, 1).apply { marginStart = dp(68) })
                kutu.addView(satirKur(k), olcu(DOLU, SAR))
            }
            kisiListe.addView(kutu, olcu(DOLU, SAR, ust = 8))
        }
        val sirali = kisiler.sortedWith(compareByDescending<Kisi> { it.ben }.thenByDescending { it.konusuyor }.thenBy { k ->
            konumu(k)?.let { kn -> ben?.let { Rota.mesafe(it, kn.nokta) } } ?: Double.MAX_VALUE
        })
        bolum("SÜRÜCÜLER", sirali.filter { surucu(it) })
        bolum("YOLCULAR", sirali.filter { !surucu(it) })

        if (davetEdebilir()) {
            kisiListe.addView(dugme("＋  Arkadaşını davet et", SARI_SOLUK, SARI, 15f) {
                davetForm.visibility = View.VISIBLE
                davetAdimlar.visibility = View.GONE
                sayfaAc(davetSayfa)
            }.apply { tag = "grupDavet" }, olcu(DOLU, dp(50), ust = 18))
        }
    }

    /** Kisi satirindaki ⋯ : fisilda, haritada goster, sustur, cikar. */
    private fun kisiMenusu(k: Kisi, yonetebilir: Boolean, benYonetici: Boolean) {
        val secenekler = mutableListOf<Pair<String, () -> Unit>>()
        val fisildiyor = SesServisi.fisilti.value?.kimlik == k.kimlik
        secenekler += (if (fisildiyor) "🤫  Fısıltıyı bitir" else "🤫  Sadece ona fısılda") to {
            if (fisildiyor) komut(SesServisi.FISILTI_BITIR)
            else startService(Intent(this, SesServisi::class.java).setAction(SesServisi.FISILDA).putExtra("kimlik", k.kimlik))
            sayfaKapat()
        }
        if (SesServisi.konumlar.value[k.kimlik] != null) secenekler += "🗺  Haritada göster" to {
            sayfaKapat(); startActivity(Intent(this, HaritaActivity::class.java))
        }
        if (yonetebilir && (benYonetici || !k.yonetici)) {
            secenekler += "🔇  Mikrofonunu kapat" to { yonet(SesServisi.SUSTUR, k) }
            secenekler += "⛔  Gruptan çıkar" to { cikarSor(k) }
        }
        android.app.AlertDialog.Builder(this)
            .setTitle(k.ad)
            .setItems(secenekler.map { it.first }.toTypedArray()) { _, i -> secenekler[i].second() }
            .setNegativeButton("Kapat", null)
            .show()
    }

    // ---------- Yonetici girisi ----------

    private fun yoneticiGir() {
        val simdi = System.currentTimeMillis()
        if (simdi < kilitBitis) return uyar("Çok fazla yanlış deneme. ${(kilitBitis - simdi) / 1000 + 1} saniye bekle")
        val k = girisKullanici.deger()
        val s = girisSifre.text.toString()
        if (k.isEmpty() || s.isEmpty()) return uyar("Kullanıcı adı ve şifreyi yaz")
        lifecycleScope.launch {
            val kasa = withContext(Dispatchers.Default) {
                if (YoneticiGiris.dogrula(k, s)) YoneticiGiris.kasaAc(s) else null
            }
            girisSifre.setText("")
            if (kasa == null) {
                yanlisDeneme++
                if (yanlisDeneme >= 5) {
                    kilitBitis = System.currentTimeMillis() + 60_000
                    yanlisDeneme = 0
                }
                return@launch uyar("Kullanıcı adı ya da şifre yanlış")
            }
            yanlisDeneme = 0
            YoneticiGiris.ayarla(this@MainActivity, true)
            // Sunucu bilgileri sifreyle acildi: elle yazmaya gerek yok.
            sunucu.setText(kasa.sunucu)
            anahtar.setText(kasa.anahtar)
            gizli.setText(kasa.gizli)
            ad.setText(YoneticiGiris.KULLANICI)
            gelismis.visibility = View.GONE
            kaydet()
            uyar("Hoş geldin ${YoneticiGiris.KULLANICI}")
            goster(SesServisi.durum.value)
        }
    }

    private lateinit var odaYazisi: TextView

    private fun odaYazisiniYaz() {
        val a = Odalar.aktif(this)
        odaYazisi.text = "Seçili oda: " + if (a == Jeton.ANA_ODA) "Ana oda" else a
    }

    private fun yeniOdaSor() {
        giris() as? Giris.Yonetici ?: return uyar("Önce yönetici girişi yap")
        val alan = EditText(this).apply { hint = "Oda adı (örn. cumartesi-gezisi)"; inputType = android.text.InputType.TYPE_CLASS_TEXT }
        val sifreAlan = EditText(this).apply { hint = "Oda şifresi (boş bırakırsan şifresiz)"; inputType = android.text.InputType.TYPE_CLASS_TEXT }
        val kutu = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0); addView(alan, LinearLayout.LayoutParams(-1, -2)); addView(sifreAlan, LinearLayout.LayoutParams(-1, -2)) }
        android.app.AlertDialog.Builder(this)
            .setTitle("Yeni oda")
            .setMessage("Bu odaya sadece senin ürettiğin davet koduyla girilir. Oda seçili olunca davetler o odaya gider.")
            .setView(kutu)
            .setPositiveButton("Aç") { _, _ ->
                val ad = Odalar.ekle(this, alan.text.toString())
                if (ad == null) return@setPositiveButton uyar("Oda adı en az 2 harf olsun")
                val sf = sifreAlan.text.toString().trim()
                if (sf.isNotEmpty()) Odalar.sifreKoy(this, ad, Odalar.hash(ad, sf))
                Odalar.sec(this, ad)
                odaYazisiniYaz()
                uyar("Oda hazır: $ad. Şimdi Çıkış yapıp yeniden bağlan, sonra Davet bölümünden kod üret")
            }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    private fun uyeOdaSec() {
        val m = Odalar.uyeListe(this)
        if (m.size < 2) return uyar("Başka odan yok. Yeni oda için davet kodunu yapıştır")
        val adlar = m.keys.toList()
        android.app.AlertDialog.Builder(this)
            .setTitle("Hangi oda?")
            .setItems(adlar.map { if (it == Jeton.ANA_ODA) "Ana oda" else it }.toTypedArray()) { _, i ->
                val oda = adlar[i]
                val oz = Odalar.sifre(this, oda)
                val gec = {
                    getSharedPreferences(Giris.KAYIT, MODE_PRIVATE).edit().putString("davet", m[oda]).apply()
                    Odalar.uygula(this, Giris.kayitli(this))
                    uyar("$oda seçildi. Çıkış yapıp yeniden bağlan")
                }
                if (oz.isEmpty()) return@setItems gec()
                val alan = EditText(this).apply { hint = "Oda şifresi"; inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD }
                android.app.AlertDialog.Builder(this).setTitle("$oda odası şifresi").setView(alan)
                    .setPositiveButton("Gir") { _, _ -> if (Odalar.hash(oda, alan.text.toString()) == oz) gec() else uyar("Şifre yanlış") }
                    .setNegativeButton("Vazgeç", null).show()
            }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    private fun odaSec() {
        if (giris() is Giris.Uye) return uyeOdaSec()
        giris() as? Giris.Yonetici ?: return uyar("Önce yönetici girişi yap")
        val l = Odalar.liste(this)
        android.app.AlertDialog.Builder(this)
            .setTitle("Hangi oda?")
            .setItems(l.map { if (it == Jeton.ANA_ODA) "Ana oda" else it }.toTypedArray()) { _, i ->
                Odalar.sec(this, l[i])
                odaYazisiniYaz()
                uyar("Seçildi. Çıkış yapıp yeniden bağlan, davetler bu odaya gider")
            }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    private fun odaSifirlaSor() {
        val g = giris() as? Giris.Yonetici ?: return uyar("Önce yönetici girişi yap")
        android.app.AlertDialog.Builder(this)
            .setTitle("Oda sıfırlansın mı?")
            .setMessage("Odadaki herkes çıkarılır, sen de dahil. Davet kodları geçerli kalır, herkes yeniden bağlanabilir.")
            .setPositiveButton("Sıfırla") { _, _ -> odaSifirla(g) }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    private fun odaSifirla(g: Giris.Yonetici) {
        lifecycleScope.launch {
            val hata = withContext(Dispatchers.IO) { Yonetim.odayiSifirla(Adres.etkin(this@MainActivity, g.sunucu), g.jeton(ad.deger(), "y-sifirla")) }
            uyar(if (hata == null) "Oda sıfırlandı" else "Olmadı: $hata")
        }
    }

    private fun yoneticiCik() {
        YoneticiGiris.ayarla(this, false)
        gelismis.visibility = View.GONE
        uyar("Yönetici oturumu kapandı")
        goster(SesServisi.durum.value)
    }

    // ---------- Sunucu durumu ----------

    private suspend fun sunucuKontrol() {
        val g = giris()
        if (g == null || SesServisi.durum.value.acik) {
            sunucuDurum.visibility = View.GONE
            return
        }
        if (sunucuDurum.visibility != View.VISIBLE) {
            sunucuDurum.visibility = View.VISIBLE
            sunucuYaz("Sunucu kontrol ediliyor", SOLUK)
        }
        val yenile = System.currentTimeMillis() - sonAdresYenileme > 60_000
        if (yenile) sonAdresYenileme = System.currentTimeMillis()
        val (acik, sayi) = withContext(Dispatchers.IO) {
            if (yenile) Adres.yenile(this@MainActivity)
            val adres = Adres.etkin(this@MainActivity, g.sunucu)
            val ok = Yonetim.ulasilabilir(adres)
            val n = if (ok && g is Giris.Yonetici) Yonetim.kisiSayisi(adres, g.jeton("durum", "y-durum")) else null
            ok to n
        }
        if (SesServisi.durum.value.acik || giris() != g) return
        when {
            !acik -> sunucuYaz("Sunucu kapalı", KIRMIZI)
            sayi == null -> sunucuYaz("Sunucu açık", YESIL)
            sayi == 0 -> sunucuYaz("Sunucu açık · oda boş", YESIL)
            else -> sunucuYaz("Sunucu açık · odada $sayi kişi", YESIL)
        }
    }

    private fun sunucuYaz(m: String, renk: Int) {
        sunucuDurum.text = "●  $m"
        sunucuDurum.setTextColor(renk)
    }

    // ---------- Giris ve davet ----------

    /** Yonetici ayarlari doluysa yonetici, degilse kayitli davet. */
    private fun giris(): Giris? {
        val a = Ayarlar(sunucu.deger(), anahtar.deger(), gizli.deger())
        if (YoneticiGiris.acikMi(this) && a.anahtar.isNotEmpty() && a.gizli.isNotEmpty()) {
            Giris.coz(a.kod())?.let { return it }
        }
        return Giris.coz(getSharedPreferences(Giris.KAYIT, MODE_PRIVATE).getString("davet", "").orEmpty())
    }

    private fun yapistir() {
        val pano = getSystemService(ClipboardManager::class.java).primaryClip
        val metin = pano?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString().orEmpty()
        when (val g = Giris.coz(metin)) {
            is Giris.Yonetici -> {
                if (!YoneticiGiris.acikMi(this)) {
                    sayfaAc(ayarSayfa)
                    return uyar("Yönetici kodu için önce yönetici girişi yap")
                }
                sunucu.setText(g.ayar.sunucu)
                anahtar.setText(g.ayar.anahtar)
                gizli.setText(g.ayar.gizli)
                kaydet()
                uyar("Yönetici kodu alındı")
            }
            is Giris.Uye -> {
                metin.split(Regex("\\s+")).firstOrNull { it.startsWith("DC2|") }?.split("|")?.getOrNull(3)?.let {
                    Odalar.sifreKoy(this, Jeton.alan(g.jeton, "room")?.takeIf { r -> r.isNotEmpty() } ?: Jeton.ANA_ODA, it)
                }
                getSharedPreferences(Giris.KAYIT, MODE_PRIVATE).edit().putString("davet", g.kod()).apply()
                ad.setText(g.ad)
                kaydet()
                uyar("Hoş geldin ${g.ad}")
            }
            null -> return uyar("Önce WhatsApp'ta gelen davet mesajını kopyala")
        }
        goster(SesServisi.durum.value)
    }

    /** Yonetici ve grubun yetkilileri. Sadece kendi sohbet odasinda yetkili olan sayilmaz. */
    private fun davetEdebilir() = giris().let { it is Giris.Yonetici || (it as? Giris.Uye)?.yetkili == true }

    private var davetIstendi = false

    private fun davetOlustur() {
        if (!davetEdebilir()) return
        val kim = davetAd.deger()
        if (kim.isEmpty()) return uyar("Önce arkadaşının adını yaz")
        when (val g = giris()) {
            is Giris.Yonetici -> davetHazir(kim, g.davetUret(kim, yetkiliSec.isChecked, null))
            is Giris.Uye -> {
                if (davetIstendi) return
                davetIstendi = true
                lifecycleScope.launch {
                    val c = withContext(Dispatchers.IO) { SohbetOdalari.davetUret(this@MainActivity, g, kim) }
                    davetIstendi = false
                    val j = c.j.optString("jeton")
                    if (!c.tamam || j.isEmpty()) return@launch uyar(if (c.hata == "yetki yok") "Davet için yetkin yok" else SohbetOdalari.hataMetni(c))
                    davetHazir(kim, "DC2|${g.sunucu}|$j")
                }
            }
            null -> return
        }
    }

    private fun davetHazir(kim: String, kod: String) {
        val play = getSharedPreferences(Giris.KAYIT, MODE_PRIVATE).getString(PLAY_LINKI, "").orEmpty().trim()
        davetMesajlari = listOf(if (play.isNotEmpty()) "Daltoncycles'ı indir:\n$play\n\nDavet kodun:\n$kod" else kod)
        lastDavet = kod
        davetKisi = null
        davetAd.setText("")
        yetkiliSec.isChecked = false
        davetGonderildi.fill(false)
        davetKimYazi.text = "$kim için davet kodu hazır (12 saat geçerli, tek kullanımlık). WhatsApp'ta gönder'e bas, $kim'i seç."
        davetForm.visibility = View.GONE
        davetAdimlar.visibility = View.VISIBLE
        davetAdimlariGoster()
    }

    /** Rehberden kisi secilirse WhatsApp dogrudan o sohbeti acar (her mesajda kisi secmek gerekmez). */
    private var davetKisi: String? = null
    /** WhatsApp'tan donunce gonderilecek sonraki mesaj (-1: yok). */
    private var davetSiradaki = -1

    private val kisiSec = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        davetKisi = try {
            r.data?.data?.let { uri ->
                contentResolver.query(uri, arrayOf(android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER), null, null, null)?.use { c ->
                    if (c.moveToFirst()) whatsappNumarasi(c.getString(0)) else null
                }
            }
        } catch (e: Exception) {
            null
        }
        davetAdimGonder(0)
    }

    private fun davetHepsiniGonder() {
        try {
            kisiSec.launch(Intent(Intent.ACTION_PICK, android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI))
        } catch (e: Exception) {
            davetAdimGonder(0)
        }
    }

    private fun owmYazi(): String {
        val var_ = !getSharedPreferences(Giris.KAYIT, MODE_PRIVATE).getString(YolIzleyici.OWM_ANAHTAR, null).isNullOrBlank()
        return if (var_) "🌦  OpenWeatherMap anahtarı girili ✓" else "🌦  OpenWeatherMap anahtarı gir (isteğe bağlı)"
    }

    /** Anahtar telefonda saklanir, sohbete/sunucuya gitmez. Kaydetmeden once dener. */
    private fun owmSor(d: TextView) {
        val k = getSharedPreferences(Giris.KAYIT, MODE_PRIVATE)
        val kutu = EditText(this).apply {
            hint = "API anahtarı"; isSingleLine = true
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            setText(k.getString(YolIzleyici.OWM_ANAHTAR, ""))
        }
        android.app.AlertDialog.Builder(this).setTitle("OpenWeatherMap")
            .setMessage("Anahtar girersen hava uyarıları OpenWeatherMap'ten gelir: dakikalık yağmur ve Meteoroloji'nin resmi uyarıları. Boş bırakırsan ücretsiz Open-Meteo kullanılır.")
            .setView(kutu)
            .setPositiveButton("Kaydet") { _, _ ->
                val a = kutu.text.toString().trim()
                if (a.isEmpty()) { k.edit().remove(YolIzleyici.OWM_ANAHTAR).apply(); d.text = owmYazi(); uyar("Open-Meteo kullanılacak"); return@setPositiveButton }
                uyar("Anahtar deneniyor…")
                lifecycleScope.launch {
                    val yer = Nokta(41.01, 28.98)
                    fun dene(adres: String): Pair<Int, String?> = try {
                        val b = (java.net.URL(adres).openConnection() as java.net.HttpURLConnection).apply { connectTimeout = 8000; readTimeout = 8000 }
                        val kod = b.responseCode
                        kod to (if (kod == 200) b.inputStream.bufferedReader().readText() else null)
                    } catch (e: Exception) { -1 to null }
                    val sonuc = withContext(Dispatchers.IO) {
                        val (k3, g3) = dene(Owm.adres(yer, a))
                        if (k3 == 200 && g3 != null && Owm.ayristir(g3).isNotEmpty()) "3"
                        else {
                            val (k25, g25) = dene(Owm.anlikAdres(yer, a))
                            if (k25 == 200 && g25 != null && Owm.ayristir25(g25, null).isNotEmpty()) "25"
                            else if (k25 == -1) "bağlantı yok" else "kod $k25"
                        }
                    }
                    when (sonuc) {
                        "3", "25" -> {
                            k.edit().putString(YolIzleyici.OWM_ANAHTAR, a).putString(YolIzleyici.OWM_MOD, sonuc).apply(); d.text = owmYazi()
                            uyar(if (sonuc == "3") "Anahtar çalışıyor: dakikalık yağmur ve resmi uyarılar açık"
                                else "Anahtar çalışıyor: anlık hava ve 3 saatlik tahmin OpenWeatherMap'ten")
                        }
                        "kod 401" -> uyar("Anahtar kabul edilmedi (401). Yeni anahtarsa 1-2 saat içinde etkinleşir, sonra tekrar dene.")
                        else -> uyar("Anahtar denenemedi: $sonuc")
                    }
                }
            }
            .setNegativeButton("Vazgeç", null).show()
    }

    /** Haritadaki alt menuden gelince istenen sekmeyi ac. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        sekmeAc(intent.getStringExtra("sekme"))
        rotaDaveti(intent)
    }

    /** Bildirimden "Surucu/Yolcu olarak katil" geldiyse rota odasina gec. */
    private fun rotaDaveti(i: Intent?) {
        val oda = i?.getStringExtra("rotaOdasi") ?: return
        i.removeExtra("rotaOdasi")
        getSystemService(android.app.NotificationManager::class.java).cancel(60)
        odayaGec(oda, i.getBooleanExtra("rotaYolcu", false))
    }

    private var odaGeciste = false

    private val rolIzni = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (KonumTakip.izinVar(this)) komut(SesServisi.ROL_DEGISTI)
        else uyar("Konum izni yok: seste kalırsın ama haritada görünmezsin")
    }

    /** Odadayken Surucu <-> Yolcu. Oda ve ses baglantisi acik kalir, sadece konum yayini degisir. */
    private fun rolUygula(yolcu: Boolean) {
        if (!Rol.ayarla(this, yolcu)) return
        uyar(if (yolcu) "Yolcusun: seste kaldın, haritada görünmüyorsun" else "Sürücüsün: haritada görünüyorsun")
        if (!SesServisi.durum.value.acik) return
        if (!yolcu && !KonumTakip.izinVar(this))
            rolIzni.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        else komut(SesServisi.ROL_DEGISTI)
    }

    /** Geyik odasi ile rota odasi arasinda gecis. yolcu null ise surucu/yolcu sorulur. */
    private fun odayaGec(oda: String, yolcu: Boolean?) {
        // Zaten o odadaysak baglantiya dokunma, sadece rolu degistir
        if (oda == Jeton.ODA && SesServisi.durum.value.acik) { if (yolcu != null) rolUygula(yolcu); return }
        if (odaGeciste) return
        odaGeciste = true
        if (yolcu != null) Rol.ayarla(this, yolcu)
        val sohbettendi = Odalar.sohbetteMi()
        Odalar.gec(this, oda)
        if (Odalar.sohbetteMi() || sohbettendi) SesServisi.rota.value = null // onceki odanin rotasi ekranda kalmasin
        uyar(if (oda == Jeton.ANA_ODA) "Geyik odasına geçiliyor…" else if (Odalar.sohbetteMi()) "${Odalar.sohbetAdi(this)} odasına geçiliyor…" else "Rota odasına geçiliyor…")
        val bagliydi = SesServisi.durum.value.acik
        if (bagliydi) startService(Intent(this, SesServisi::class.java).setAction(SesServisi.AYRIL).putExtra("gecis", true))
        window.decorView.postDelayed({
            odaGeciste = false
            rolSecildi = yolcu != null || !Odalar.rotadaMi()
            // baglanBasildi bagliyken "ayril" demek: cift dokunusta odadan dusurmesin
            if (!SesServisi.durum.value.acik) baglanBasildi()
        }, if (bagliydi) 1800L else 0L)
    }

    private fun sekmeAc(s: String?) {
        when (s) {
            "sohbet" -> { rotaPencere?.dismiss(); sayfaKapat() }
            "grup" -> { rotaPencere?.dismiss(); sayfaAc(kisiSayfa) }
            "ayarlar" -> { rotaPencere?.dismiss(); sayfaAc(ayarSayfa) }
            "rotalar" -> { sayfaKapat(); rotalariAc() }
        }
    }

    override fun onStart() {
        super.onStart(); basladi = true
        if (acikSayfa == null) anaHarita?.onStart()
        // Bagli olmasan da ana ekran haritasi icin konum (ekran kapaninca birakilir)
        if (!konumBende) konumBende = KonumTakip.baslat(this)
    }
    override fun onPause() { etkin = false; anaHarita?.onPause(); super.onPause() }
    override fun onStop() {
        basladi = false; anaHarita?.onStop()
        yolIsi?.cancel(); yolIsi = null
        if (konumBende) { KonumTakip.birak(); konumBende = false }
        super.onStop()
    }
    override fun onLowMemory() { super.onLowMemory(); anaHarita?.onLowMemory() }
    override fun onDestroy() { anaHarita?.onDestroy(); super.onDestroy() }

    override fun onResume() {
        super.onResume()
        etkin = true
        yonIkonu()
        if (acikSayfa == null) anaHarita?.onResume()
        val n = davetSiradaki
        if (n >= 0) {
            davetSiradaki = -1
            window.decorView.postDelayed({ davetAdimGonder(n) }, 700)
        }
    }

    private fun davetAdimGonder(i: Int) {
        if (i >= davetMesajlari.size) return
        davetGonderildi[i] = true
        davetAdimlariGoster()
        val niyet = if (i == 2) videoNiyeti() ?: return else
            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, davetMesajlari[i])
        val whatsapp = whatsappaGonder(niyet)
        // WhatsApp'tan donunce siradaki mesaj kendiliginden acilir
        davetSiradaki = if (whatsapp && i < 2) i + 1 else -1
    }

    /** WhatsApp (ya da WhatsApp Business) dogrudan acilir; ikisi de yoksa paylasim menusu. */
    private fun whatsappaGonder(niyet: Intent): Boolean {
        for (paket in listOf("com.whatsapp", "com.whatsapp.w4b")) {
            try {
                val n = Intent(niyet).setPackage(paket)
                davetKisi?.let { n.putExtra("jid", "$it@s.whatsapp.net") }
                startActivity(n)
                return true
            } catch (e: android.content.ActivityNotFoundException) { }
        }
        startActivity(Intent.createChooser(niyet, "Gönder"))
        return false
    }

    /** 0532 123 45 67 / +90 532... -> 905321234567 */
    private fun whatsappNumarasi(n: String?): String? {
        var r = n?.filter { it.isDigit() } ?: return null
        if (r.startsWith("00")) r = r.drop(2)
        if (r.startsWith("0")) r = "90" + r.drop(1)
        if (r.length == 10 && r.startsWith("5")) r = "90$r"
        return r.takeIf { it.length >= 10 }
    }

    private fun videoNiyeti(): Intent? {
        return try {
            val klasor = java.io.File(cacheDir, "paylas").apply { mkdirs() }
            val dosya = java.io.File(klasor, "Daltoncycles-kurulum.mp4")
            // Uygulama guncellenince eski videonun kopyasi kalmasin: kopya guncellemeden eskiyse yenisi alinir.
            val guncellendi = packageManager.getPackageInfo(packageName, 0).lastUpdateTime
            if (!dosya.exists() || dosya.length() == 0L || dosya.lastModified() < guncellendi)
                assets.open("kurulum.mp4").use { g -> dosya.outputStream().use { g.copyTo(it) } }
            val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.dosya", dosya)
            Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, uri)
                .putExtra(Intent.EXTRA_TEXT, "Daltoncycles kurulum ve kullanım videosu 🎬")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: Exception) {
            uyar("Video hazırlanamadı")
            null
        }
    }

    private fun davetAdimlariGoster() {
        val sira = davetGonderildi.indexOfFirst { !it }
        davetAdimDugmeleri.forEachIndexed { i, d ->
            val metin = d.text.toString().removePrefix("✓ ")
            d.text = if (davetGonderildi[i]) "✓ $metin" else metin
            val sonraki = i == sira
            d.setTextColor(if (sonraki) KOYU else if (davetGonderildi[i]) SARI else BEYAZ)
            d.background = basilir(kutu(if (sonraki) SARI else YUZEY2, 99))
        }
    }

    private fun cikarSor(k: Kisi) {
        android.app.AlertDialog.Builder(this)
            .setTitle("${k.ad} çıkarılsın mı?")
            .setMessage("Sadece çıkarırsan davet koduyla tekrar girebilir. Yasaklarsan bir daha giremez (Ayarlar → Yönetici → Yasaklılar'dan kaldırabilirsin).")
            .setPositiveButton("Kalıcı yasakla") { _, _ -> yonet(SesServisi.YASAKLA, k) }
            .setNeutralButton("Sadece çıkar") { _, _ -> yonet(SesServisi.CIKAR, k) }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    private fun yasaklariGoster(o: OdaBilgisi) {
        if (!::yasakListe.isInitialized) return
        yasakListe.removeAllViews()
        val bagli = SesServisi.durum.value.bagli
        val yasak = if (bagli) o.yasak else getSharedPreferences(Giris.KAYIT, MODE_PRIVATE).getString(SesServisi.SON_YASAK, null)?.let { s ->
            try { org.json.JSONObject(s).let { j -> j.keys().asSequence().associateWith { j.optString(it) } } } catch (e: Exception) { null }
        }.orEmpty()
        if (yasak.isEmpty()) {
            yasakListe.addView(yazi("Yasaklı kimse yok", 13f, SOLUK), olcu(DOLU, SAR, ust = 6))
            return
        }
        for ((kimlik, ad) in yasak) {
            val satir = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            satir.addView(yazi(ad.ifEmpty { kimlik }, 15f, BEYAZ), LinearLayout.LayoutParams(0, SAR, 1f))
            satir.addView(
                kucukDugme("Kaldır", BEYAZ, YUZEY2) {
                    lifecycleScope.launch {
                        val hata = withContext(Dispatchers.IO) { OdaYazici.yaz(this@MainActivity) { it.copy(yasak = it.yasak - kimlik) } }
                        uyar(if (hata == null) "$ad artık girebilir" else "Olmadı: $hata")
                        yasaklariGoster(SesServisi.odaBilgisi.value)
                    }
                }.apply { tag = "yasakKaldir-$ad" },
                LinearLayout.LayoutParams(SAR, dp(36)),
            )
            yasakListe.addView(satir, olcu(DOLU, SAR, ust = 8))
        }
        if (!bagli) yasakListe.addView(yazi("Değiştirmek için sohbete bağlan", 12f, SOLUK), olcu(DOLU, SAR, ust = 6))
    }

    private fun yonet(islem: String, k: Kisi) {
        startService(
            Intent(this, SesServisi::class.java).setAction(SesServisi.YONET)
                .putExtra("islem", islem).putExtra("kimlik", k.kimlik),
        )
    }

    // ---------- Guncelleme ----------

    private fun surumKodu(): Int = packageManager.getPackageInfo(packageName, 0).longVersionCode.toInt()

    private fun guncellemeBak() {
        if (resources.getBoolean(R.bool.play_surumu)) return // Play surumu Google Play'den guncellenir
        lifecycleScope.launch {
            val yeni = withContext(Dispatchers.IO) { Guncelleme.kontrol(surumKodu()) }
            if (yeni != null) {
                yeniSurum = yeni
                guncelleme.text = "Yeni sürüm ${yeni.surum} var · Güncelle"
                guncelleme.visibility = View.VISIBLE
            }
        }
    }

    private fun guncelleBasildi() {
        val yeni = yeniSurum ?: return
        if (indiriliyor) return
        indiriliyor = true
        lifecycleScope.launch {
            try {
                val dosya = withContext(Dispatchers.IO) {
                    Guncelleme.indir(this@MainActivity, yeni) { y -> runOnUiThread { guncelleme.text = "İndiriliyor… %$y" } }
                }
                guncelleme.text = "Yeni sürüm ${yeni.surum} var · Güncelle"
                if (!Guncelleme.kur(this@MainActivity, dosya)) uyar("Bu uygulamaya kurulum izni ver, sonra tekrar Güncelle'ye bas")
            } catch (e: Exception) {
                guncelleme.text = "İndirilemedi, tekrar dene"
            } finally {
                indiriliyor = false
            }
        }
    }

    // ---------- Baglanti ----------

    private fun baglanBasildi() {
        if (SesServisi.durum.value.acik) {
            val bagliydi = SesServisi.durum.value.bagli
            komut(SesServisi.AYRIL)
            ayrilincaSor(bagliydi)
            return
        }
        val g = giris() ?: return uyar("Önce daveti yapıştır")
        if (g is Giris.Yonetici && ad.deger().isEmpty()) {
            sayfaAc(ayarSayfa)
            return uyar("Önce adını yaz")
        }
        kaydet()
        if (!rolSecildi && Odalar.rotadaMi()) return rolSor()
        rolSecildi = false
        val izinler = mutableListOf(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 31) izinler += Manifest.permission.BLUETOOTH_CONNECT
        if (Build.VERSION.SDK_INT >= 33) izinler += Manifest.permission.POST_NOTIFICATIONS
        // Yolcu degilse haritada gorunmek icin konum izni de bir kez sorulur (vermezse ses yine calisir).
        val k = getSharedPreferences(Giris.KAYIT, MODE_PRIVATE)
        val konumSor = !Rol.yolcuMu(this) && !k.getBoolean("konum_soruldu", false) &&
            !izinVar(Manifest.permission.ACCESS_FINE_LOCATION)
        // "Yaklasik konum" verilmisse haritadaki yer yuzlerce metre sasar: hassas konumu bir kez daha iste
        val yaklasik = !Rol.yolcuMu(this) && !izinVar(Manifest.permission.ACCESS_FINE_LOCATION) &&
            izinVar(Manifest.permission.ACCESS_COARSE_LOCATION) && !hassasSoruldu
        if (yaklasik) {
            hassasSoruldu = true
            Toast.makeText(this, "Haritada doğru görünmek için \"Hassas konum\"u seç", Toast.LENGTH_LONG).show()
        }
        if (konumSor || yaklasik) {
            k.edit().putBoolean("konum_soruldu", true).apply()
            izinler += Manifest.permission.ACCESS_FINE_LOCATION
            izinler += Manifest.permission.ACCESS_COARSE_LOCATION
        }
        if (izinler.all { izinVar(it) }) servisiBaslat() else izinIste.launch(izinler.toTypedArray())
    }

    private var hassasSoruldu = false

    /** Arama kutusunun altindaki Ev / Is / son gidilen kisayollari. */
    private fun kisayollariYaz() {
        kisayolSatiri.removeAllViews()
        fun cip(m: String, etiket: String, tikla: () -> Unit) {
            kisayolSatiri.addView(yazi(m, 13f, BEYAZ, kalin = true).apply {
                tag = etiket
                gravity = Gravity.CENTER
                setPadding(dp(14), dp(8), dp(14), dp(8))
                background = basilir(kutu(Color.parseColor("#F2141417"), 99))
                elevation = dp(3).toFloat()
                setOnClickListener { tikla() }
            }, LinearLayout.LayoutParams(SAR, SAR).apply { marginEnd = dp(8); bottomMargin = dp(4) })
        }
        val ev = AramaPenceresi.ev(this)
        val is_ = AramaPenceresi.is_(this)
        cip(if (ev != null) "🏠  Ev" else "🏠  Ev ekle", "kisayolEv") {
            if (ev != null) AramaPenceresi.hedefSecildi(this, lifecycleScope, ev) { aramaBitti() }
            else AramaPenceresi.ac(this, lifecycleScope, "ev") { aramaBitti() }
        }
        cip(if (is_ != null) "💼  İş" else "💼  İş ekle", "kisayolIs") {
            if (is_ != null) AramaPenceresi.hedefSecildi(this, lifecycleScope, is_) { aramaBitti() }
            else AramaPenceresi.ac(this, lifecycleScope, "is") { aramaBitti() }
        }
        AramaPenceresi.sonlar(this).firstOrNull()?.let { y ->
            cip("🕘  ${y.ad.take(18)}", "kisayolSon") { AramaPenceresi.hedefSecildi(this, lifecycleScope, y) { aramaBitti() } }
        }
    }

    /** Google Haritalar / Yandex yol tarifi linkinden rota yukleyip herkese gonderir. */
    private fun rotaLinkPenceresi() {
        if (!SesServisi.durum.value.bagli) return uyar("Rota eklemek için önce sohbete bağlan")
        val alan = EditText(this).apply {
            tag = "rotaLinki"
            hint = "Yol tarifi linkini buraya yapıştır"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 3
            val pano = getSystemService(ClipboardManager::class.java).primaryClip
            pano?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()?.takeIf { it.contains("http") }?.let { setText(it) }
        }
        val govde = LinearLayout(this).apply { setPadding(dp(20), dp(8), dp(20), 0); addView(alan, LinearLayout.LayoutParams(DOLU, SAR)) }
        android.app.AlertDialog.Builder(this)
            .setTitle("Rota ekle")
            .setMessage("Google Haritalar ya da Yandex'te yol tarifini yap (durak ekleyebilirsin), Paylaş → Bağlantıyı kopyala de, buraya yapıştır.")
            .setView(govde)
            .setPositiveButton("Herkese gönder") { _, _ -> rotaLinktenYukle(alan.text.toString()) }
            .setNeutralButton("Rotalarım") { _, _ -> rotalariAc() }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    private fun rotaLinktenYukle(metin: String) {
        if (metin.isBlank()) return
        val ben = SesServisi.durum.value.kisiler.firstOrNull { it.ben }
        uyar("Rota hazırlanıyor…")
        lifecycleScope.launch {
            val sonuc = withContext(Dispatchers.IO) { Yol.hazirla(metin, ben?.kimlik.orEmpty(), ad.deger()) }
            val r = sonuc.rota ?: return@launch uyar(sonuc.hata ?: "Linkte rota bulunamadı")
            if (!sonuc.yolaOturdu) uyar("Yol bulunamadı, duraklar düz çizgiyle birleşti")
            rotaAyarPenceresi(r)
        }
    }

    /** Rota linkinden sonra: rotaya ozel, herkes icin gecerli ayarlar. */
    private fun rotaAyarPenceresi(r: RotaBilgisi) {
        var ay = r.ayar
        val govde = dikey().apply { setPadding(dp(18), dp(18), dp(18), dp(18)) }
        govde.addView(yazi("Rota ayarları", 22f, BEYAZ, kalin = true))
        govde.addView(yazi("${Rota.mesafeMetni(r.uzunluk)} · ${r.duraklar.size} durak · bu ayarlar rotadaki herkes için geçerli", 13f, SOLUK), olcu(DOLU, SAR, ust = 4))
        fun girdi(ipucu: String, deger: String, etiketi: String) = android.widget.EditText(this).apply {
            tag = etiketi; hint = ipucu; setText(deger)
            setTextColor(BEYAZ); setHintTextColor(SOLUK); textSize = 16f
            background = kutu(YUZEY, 14); setPadding(dp(14), dp(14), dp(14), dp(14))
        }
        val adAlan = girdi("Rota adı", r.ad, "rotaAdi")
        govde.addView(adAlan, olcu(DOLU, SAR, ust = 16))
        val aciklamaAlan = girdi("Kısaca açıkla (buluşma yeri, mola…)", ay.aciklama, "rotaAciklama")
        govde.addView(aciklamaAlan, olcu(DOLU, SAR, ust = 8))

        // Anlik / Planli
        fun secmeli(secenekler: List<String>, secili: Int, etiketi: String, sec: (Int) -> Unit): LinearLayout {
            val sat = LinearLayout(this).apply { tag = etiketi; background = kutu(YUZEY, 14); setPadding(dp(4), dp(4), dp(4), dp(4)) }
            val gozler = secenekler.mapIndexed { i, m ->
                yazi(m, 14f, BEYAZ, kalin = true).apply { gravity = Gravity.CENTER; setPadding(0, dp(10), 0, dp(10)) }
                    .also { sat.addView(it, LinearLayout.LayoutParams(0, SAR, 1f)) }
            }
            fun boya(sec: Int) = gozler.forEachIndexed { i, t ->
                t.background = if (i == sec) kutu(SARI, 11) else null
                t.setTextColor(if (i == sec) KOYU else BEYAZ)
            }
            boya(secili)
            gozler.forEachIndexed { i, t -> t.setOnClickListener { boya(i); sec(i) } }
            return sat
        }
        val saatYazi = yazi("", 13f, SARI).apply { visibility = View.GONE }
        fun saatYaz() { saatYazi.text = if (ay.saat > 0) "Buluşma: " + java.text.SimpleDateFormat("d MMMM EEEE HH:mm", java.util.Locale("tr")).format(java.util.Date(ay.saat)) else "" }
        govde.addView(etiket("NE ZAMAN"), olcu(DOLU, SAR, ust = 18))
        govde.addView(secmeli(listOf("Şimdi", "Planlı"), if (ay.saat > 0) 1 else 0, "rotaZaman") { i ->
            if (i == 0) { ay = ay.copy(saat = 0); saatYazi.visibility = View.GONE }
            else {
                val c = java.util.Calendar.getInstance()
                android.app.DatePickerDialog(this, { _, y, m, g ->
                    android.app.TimePickerDialog(this, { _, sa, dk ->
                        c.set(y, m, g, sa, dk, 0)
                        ay = ay.copy(saat = c.timeInMillis); saatYaz(); saatYazi.visibility = View.VISIBLE
                    }, 9, 0, true).show()
                }, c.get(java.util.Calendar.YEAR), c.get(java.util.Calendar.MONTH), c.get(java.util.Calendar.DAY_OF_MONTH)).show()
            }
        }, olcu(DOLU, SAR, ust = 8))
        govde.addView(saatYazi, olcu(DOLU, SAR, ust = 6))

        // Kurallar
        govde.addView(etiket("ROTADA NELER OLSUN"), olcu(DOLU, SAR, ust = 18))
        val kurallar = dikey().apply { background = kutu(YUZEY, 18); setPadding(dp(14), dp(4), dp(14), dp(8)) }
        fun kural(baslik: String, alt: String, etiketi: String, acik: Boolean, deg: (Boolean) -> Unit) =
            kurallar.addView(anahtarSatiri(baslik, alt, etiketi, acik, deg), olcu(DOLU, SAR, ust = 10))
        kural("📍 Konum takibi", "Sürücüler haritada görünür. Kapalıysa kimsenin konumu paylaşılmaz.", "kuralKonum", ay.konum) { ay = ay.copy(konum = it) }
        kural("📷 Radar uyarısı", "Radar ve EDS noktalarına yaklaşınca söyler", "kuralRadar", ay.radar) { ay = ay.copy(radar = it) }
        kural("🚦 Hız sınırı uyarısı", "Yolun hız sınırını aşınca söyler", "kuralHiz", ay.hiz) { ay = ay.copy(hiz = it) }
        kural("🌧 Hava durumu uyarısı", "İleride yağmur, rüzgar, sis varsa söyler", "kuralHava", ay.hava) { ay = ay.copy(hava = it) }
        kural("💥 Kaza uyarısı", "Sert darbede gruba konumla haber verir", "kuralKaza", ay.kaza) { ay = ay.copy(kaza = it) }
        govde.addView(kurallar, olcu(DOLU, SAR, ust = 8))
        govde.addView(etiket("GERİDE KALMA UYARISI"), olcu(DOLU, SAR, ust = 18))
        val gerideler = listOf(0, 500, 1000, 3000)
        govde.addView(secmeli(listOf("Kapalı", "500 m", "1 km", "3 km"), gerideler.indexOf(ay.geride).coerceAtLeast(0), "kuralGeride") { i ->
            ay = ay.copy(geride = gerideler[i])
        }, olcu(DOLU, SAR, ust = 8))

        var pencere: android.app.AlertDialog? = null
        govde.addView(dugme("Oluştur ve herkese gönder", SARI, KOYU, 17f) {
            val son = r.copy(ad = adAlan.text.toString().trim().ifEmpty { r.ad }, ayar = ay.copy(aciklama = aciklamaAlan.text.toString().trim()))
            pencere?.dismiss()
            rotaGonder(son)
        }.apply { tag = "rotaOlusturGonder" }, olcu(DOLU, dp(54), ust = 22))
        govde.addView(dugme("Vazgeç", YUZEY, BEYAZ, 15f) { pencere?.dismiss() }.apply { tag = "rotaVazgec" }, olcu(DOLU, dp(46), ust = 8))

        pencere = android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_NoActionBar)
            .setView(android.widget.ScrollView(this).apply { addView(govde) })
            .create()
        pencere.setOnShowListener {
            pencere?.window?.let { w ->
                w.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(ZEMIN))
                w.setLayout(DOLU, DOLU)
                w.decorView.sistemBosluguVer()
            }
        }
        pencere.show()
    }

    private fun rotaGonder(r: RotaBilgisi) {
        lifecycleScope.launch {
            val hata = withContext(Dispatchers.IO) { OdaYazici.yaz(this@MainActivity) { it.copy(rota = r) } }
            if (hata != null) return@launch uyar("Olmadı: $hata")
            uyar("Rota herkese gönderildi")
            if (!Odalar.rotaKurali()) {
                android.app.AlertDialog.Builder(this@MainActivity)
                    .setTitle("Rota odasına geçelim mi?")
                    .setMessage("Gruba \"Katıl\" bildirimi gitti. Sen de rotanın ses odasına geç, katılanlarla orada konuş.")
                    .setPositiveButton("Geç") { _, _ -> odayaGec(Odalar.rotaOdasi(r), null) }
                    .setNegativeButton("Geyik'te kal", null)
                    .show()
            }
        }
    }

    /** Gruba gonderilmis rotanin son duragina, ara duraklardan gecerek navigasyon. */
    private fun grupRotasinaGit() {
        val r = SesServisi.rota.value ?: return
        if (Navigasyon.aktif()) return startActivity(Intent(this, HaritaActivity::class.java))
        val ben = KonumTakip.benim.value
        val ara = r.duraklar.drop(1).dropLast(1).filter { ben == null || Rota.mesafe(it, ben) > 150 }
        uyar("Rota hesaplanıyor…")
        Navigasyon.baslat(this, r.duraklar.last(), Rota.durakAdi(r, r.duraklar.size - 1), ara)
    }

    private fun navGoster(d: Navigasyon.Durum?) {
        val aktif = d != null
        navKart.visibility = if (aktif) View.VISIBLE else View.GONE
        aramaSatiriV.visibility = if (aktif) View.GONE else View.VISIBLE
        navAlt.visibility = if (aktif) View.VISIBLE else View.GONE
        if (aktif) { kisayolSatiri.visibility = View.GONE; rotaSatiri.visibility = View.GONE } else rotaSeridiYenile()
        if (d == null) return
        navSes.text = if (Navigasyon.sesliMi(this)) "🔊" else "🔇"
        if (d.hesaplaniyor) {
            navOk.text = "⟳"; navMesafe.text = "Hesaplanıyor"; navTalimat.text = "Rota yeniden hesaplanıyor…"; navSonraki.text = ""
        } else if (!d.rotadan) {
            navOk.text = "⚠"; navMesafe.text = "Rotadan çıktın"; navTalimat.text = "Yeni rota birkaç saniyede gelecek"; navSonraki.text = ""
        } else {
            navOk.text = Navigasyon.ok(d.adim?.manevra)
            navMesafe.text = Rota.mesafeMetni(d.donuseM)
            navTalimat.text = d.adim?.talimat.orEmpty()
            navSonraki.text = d.sonraki?.let { "Sonra: ${Navigasyon.ok(it.manevra)} ${it.talimat}" }.orEmpty()
        }
        val varis = java.text.SimpleDateFormat("HH:mm", java.util.Locale("tr")).format(java.util.Date(System.currentTimeMillis() + d.kalanSn * 1000L))
        val sa = d.kalanSn / 3600; val dk = (d.kalanSn % 3600) / 60
        val sure = if (sa > 0) "$sa sa $dk dk" else "$dk dk"
        navAlt.text = "$varis varış  ·  $sure  ·  ${Rota.mesafeMetni(d.kalanM)}"
    }

    private fun aramaBitti() {
        if (::kisayolSatiri.isInitialized) kisayollariYaz()
        goster(SesServisi.durum.value)
    }

    private var rolSecildi = false

    /** Baglanmadan once: surucu mu yolcu mu? */
    private fun rolSor() {
        val govde = dikey().apply { setPadding(dp(20), dp(8), dp(20), dp(8)) }
        var pencere: android.app.AlertDialog? = null
        fun sec(yolcu: Boolean) {
            Rol.ayarla(this, yolcu)
            pencere?.dismiss()
            rolSecildi = true
            baglanBasildi()
        }
        fun secenek(ikon: String, baslik: String, alt: String, renk: Int, yRenk: Int, yolcu: Boolean) = dikey().apply {
            tag = if (yolcu) "rolYolcu" else "rolSurucu"
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(18), dp(16), dp(18))
            background = basilir(kutu(renk, 20))
            addView(yazi(ikon, 34f, yRenk).apply { gravity = Gravity.CENTER }, olcu(DOLU, SAR))
            addView(yazi(baslik, 19f, yRenk, kalin = true).apply { gravity = Gravity.CENTER }, olcu(DOLU, SAR, ust = 4))
            addView(yazi(alt, 12f, yRenk).apply { gravity = Gravity.CENTER; alpha = 0.8f }, olcu(DOLU, SAR, ust = 2))
            setOnClickListener { sec(yolcu) }
        }
        govde.addView(secenek("🏍", "Sürücüyüm", "Haritada görünürsün, konvoya dahilsin", SARI, KOYU, false), olcu(DOLU, SAR))
        govde.addView(secenek("👤", "Yolcuyum", "Sese katılırsın, haritada görünmezsin", YUZEY2, BEYAZ, true), olcu(DOLU, SAR, ust = 12))
        pencere = android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_NoActionBar)
            .setView(govde)
            .create()
        pencere.setOnShowListener { pencere?.window?.setBackgroundDrawable(kutu(Color.parseColor("#141417"), 24)) }
        pencere.show()
    }

    private fun servisiBaslat() {
        val g = giris() ?: return
        ContextCompat.startForegroundService(
            this,
            Intent(this, SesServisi::class.java).setAction(SesServisi.BAGLAN)
                .putExtra("kod", Giris.kod(g)).putExtra("ad", ad.deger()),
        )
    }

    private fun komut(eylem: String) {
        startService(Intent(this, SesServisi::class.java).setAction(eylem))
    }

    private fun kaydet() {
        getSharedPreferences(Giris.KAYIT, MODE_PRIVATE).edit()
            .putString("ad", ad.deger()).putString("sunucu", sunucu.deger())
            .putString("anahtar", anahtar.deger()).putString("gizli", gizli.deger()).apply()
    }

    // ---------- Yardimcilar ----------

    private fun izinVar(izin: String) =
        ContextCompat.checkSelfPermission(this, izin) == PackageManager.PERMISSION_GRANTED

    private fun uyar(m: String) = Toast.makeText(this, m, Toast.LENGTH_LONG).show()
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private fun EditText.deger() = text.toString().trim()
    private fun dikey() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    private fun olcu(en: Int, boy: Int, ust: Int = 0) =
        LinearLayout.LayoutParams(en, boy).apply { topMargin = dp(ust) }

    private fun kutu(renk: Int, kose: Int, cerceve: Int? = null) = GradientDrawable().apply {
        setColor(renk)
        cornerRadius = dp(kose).toFloat()
        if (cerceve != null) setStroke(dp(1), cerceve)
    }

    private fun daire(renk: Int) = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(renk) }

    private fun basilir(zemin: Drawable) =
        RippleDrawable(ColorStateList.valueOf(Color.parseColor("#33FFFFFF")), zemin, null)

    private fun yazi(m: String, boy: Float, renk: Int, kalin: Boolean = false) = TextView(this).apply {
        text = m
        textSize = boy
        setTextColor(renk)
        typeface = Typeface.create(if (kalin) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)
    }

    private fun etiket(m: String) = yazi(m, 11f, SOLUK, kalin = true).apply { letterSpacing = 0.14f; tag = BOLUM }

    /** Icinde gorunen bir sey yoksa yer kaplamayan kart. */
    private class Kart(ctx: android.content.Context) : LinearLayout(ctx) {
        override fun onMeasure(w: Int, h: Int) {
            if ((0 until childCount).none { getChildAt(it).visibility != View.GONE }) setMeasuredDimension(0, 0) else super.onMeasure(w, h)
        }
    }

    /** Ayarlar sayfasindaki her bolumu (baslik + satirlari) yuvarlak bir karta toplar. */
    private fun kartla(s: LinearLayout) {
        val cocuklar = (0 until s.childCount).map { s.getChildAt(it) }
        val ilk = cocuklar.indexOfFirst { it.tag == BOLUM }
        if (ilk < 0) return
        var kart: Kart? = null
        var baslik: View = cocuklar[ilk]
        for (c in cocuklar.drop(ilk)) {
            if (c.tag == BOLUM) {
                kart = null
                baslik = c
                (c.layoutParams as? LinearLayout.LayoutParams)?.let { it.topMargin = dp(22); it.leftMargin = dp(6) }
                continue
            }
            s.removeView(c)
            val k = kart ?: Kart(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(12), dp(14), dp(14))
                background = kutu(Color.parseColor("#22242F"), 18)
            }.also { yeni ->
                kart = yeni
                s.addView(yeni, s.indexOfChild(baslik) + 1, LinearLayout.LayoutParams(DOLU, SAR).apply { topMargin = dp(8) })
            }
            val lp = (c.layoutParams as? LinearLayout.LayoutParams) ?: LinearLayout.LayoutParams(DOLU, SAR)
            if (k.childCount == 0) lp.topMargin = 0
            k.addView(c, lp)
        }
    }

    private fun alan(ipucu: String, kayit: String, kaydet: Boolean = true) = EditText(this).apply {
        hint = ipucu
        tag = kayit
        isSingleLine = true
        textSize = 16f
        setTextColor(BEYAZ)
        setHintTextColor(SOLUK)
        setPadding(dp(16), dp(14), dp(16), dp(14))
        background = kutu(YUZEY2, 14)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        if (kaydet) setText(getSharedPreferences(Giris.KAYIT, MODE_PRIVATE).getString(kayit, ""))
        doAfterTextChanged { if (hazir) goster(SesServisi.durum.value) }
    }

    private fun dugme(m: String, zemin: Int, renk: Int, boy: Float, tikla: () -> Unit) =
        yazi(m, boy, renk, kalin = true).apply {
            gravity = Gravity.CENTER
            background = basilir(kutu(zemin, 99))
            setOnClickListener { tikla() }
        }

    private fun ikonDugme(ikon: Int, renk: Int, zemin: Int, boyut: Int, tikla: () -> Unit) = FrameLayout(this).apply {
        background = basilir(daire(zemin))
        setOnClickListener { tikla() }
        addView(
            ImageView(context).apply { setImageResource(ikon); imageTintList = ColorStateList.valueOf(renk) },
            FrameLayout.LayoutParams(dp(boyut * 3 / 8), dp(boyut * 3 / 8), Gravity.CENTER),
        )
    }

    private fun kucukDugme(m: String, renk: Int, zemin: Int, tikla: () -> Unit) =
        yazi(m, 13f, renk, kalin = true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(14), 0, dp(14), 0)
            background = basilir(kutu(zemin, 99))
            setOnClickListener { tikla() }
        }

    companion object {
        const val ALT_MENU = 68
        const val BOLUM = "bolumBaslik"
        const val ANA_HARITA = "ana_harita"
        const val DOLU = LinearLayout.LayoutParams.MATCH_PARENT
        const val SAR = LinearLayout.LayoutParams.WRAP_CONTENT

        const val PLAY_LINKI = "playLinki"
        const val INDIRME = "https://github.com/Drutheil/daltoncycles-surum/releases/latest/download/daltoncycles.apk"

        /** Testler icin: son olusturulan davet mesaji. */
        @Volatile var lastDavet: String? = null
    }
}
