package com.daltoncycles.interkom

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Rect
import android.util.Log
import androidx.car.app.AppManager
import androidx.car.app.CarAppService
import androidx.car.app.CarContext
import androidx.car.app.CarToast
import androidx.car.app.Screen
import androidx.car.app.Session
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import androidx.car.app.constraints.ConstraintManager
import androidx.car.app.model.Action
import androidx.car.app.model.ActionStrip
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.car.app.model.GridItem
import androidx.car.app.model.GridTemplate
import androidx.car.app.model.ItemList
import androidx.car.app.model.ListTemplate
import androidx.car.app.model.MessageTemplate
import androidx.car.app.model.Row
import androidx.car.app.model.Template
import androidx.car.app.navigation.model.MessageInfo
import androidx.car.app.navigation.model.NavigationTemplate
import androidx.car.app.validation.HostValidator
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.IconCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    val harita = AracHaritasi(ctx)
    private var son: Any? = null
    private var konusan: Kisi? = null
    private var konusanZaman = 0L
    private var bilgi = "" to ""
    private var bilgiZaman = 0L

    init {
        lifecycle.addObserver(this)
        // Kaza algilaninca harita yerine buyuk İyiyim ekrani
        lifecycleScope.launch {
            SesServisi.kaza.collect { k ->
                if (k != null && screenManager.top !is KazaEkrani) screenManager.push(KazaEkrani(carContext))
            }
        }
        // Yalniz gorunen bir sey degisince yenile (surekli yenilenince ekran titriyordu)
        lifecycleScope.launch {
            while (true) {
                val simdi = System.currentTimeMillis()
                if (simdi - bilgiZaman > 3000) { bilgiZaman = simdi; bilgi = HaritaCizim(carContext).bilgi() }
                val d = SesServisi.durum.value
                // Konusan kisi susunca adi 1,5 sn daha kalsin
                val k = d.kisiler.firstOrNull { it.konusuyor && !it.ben }
                if (k != null) { konusan = k; konusanZaman = simdi } else if (simdi - konusanZaman > 1500) konusan = null
                val yeni = listOf(d.acik, d.bagli, d.sessiz, d.mesaj, d.kisiler.size, konusan?.kimlik, bilgi, SesServisi.acil.value, SesServisi.fisildayan.value)
                if (yeni != son) { son = yeni; invalidate() }
                delay(500)
            }
        }
    }

    override fun onCreate(owner: LifecycleOwner) {
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(object : SurfaceCallback {
            override fun onSurfaceAvailable(c: SurfaceContainer) {
                val s = c.surface ?: return
                harita.baslat(s, c.width, c.height, c.dpi)
            }
            // Sabit alan: dugmeler gizlenip gorununce cizimlerimiz ziplamasin
            override fun onStableAreaChanged(alan: Rect) { harita.gorunenAlan = alan }
            override fun onVisibleAreaChanged(alan: Rect) { if (harita.gorunenAlan == null) harita.gorunenAlan = alan }
            override fun onSurfaceDestroyed(c: SurfaceContainer) { harita.kapat() }
        })
    }

    override fun onDestroy(owner: LifecycleOwner) { harita.kapat() }

    override fun onGetTemplate(): Template = sablon(
        carContext, SesServisi.durum.value, bilgi, carContext.carAppApiLevel, konusan, odaAdi(carContext),
        baglan = { baglan(carContext) },
        mikrofon = { komut(carContext, SesServisi.SESSIZ) },
        harita = harita,
        acil = SesServisi.acil.value,
        yardim = { yardimSor() },
        mesaj = { screenManager.push(MesajEkrani(carContext)) },
        menu = { screenManager.push(MenuEkrani(carContext, harita)) },
        kuzey = harita.kuzeyModu,
        yonDegistir = { harita.yonModuDegistir(); invalidate() },
    )

    private fun yardimSor() {
        if (!SesServisi.durum.value.bagli) return bildir(carContext, "Acil mesaj için önce odaya bağlan")
        screenManager.push(YardimOnayEkrani(carContext))
    }

    companion object {
        fun bildir(ctx: CarContext, m: String) = CarToast.makeText(ctx, m, CarToast.LENGTH_LONG).show()

        fun komut(ctx: Context, eylem: String, doldur: Intent.() -> Unit = {}) {
            try { ctx.startService(Intent(ctx, SesServisi::class.java).setAction(eylem).apply(doldur)) }
            catch (e: Exception) { Log.w("Daltoncycles", "araç komutu $eylem: $e") }
        }

        fun baglan(ctx: CarContext) {
            val g = Giris.kayitli(ctx)
            val ad = ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).getString("ad", "").orEmpty()
            if (g == null || (g is Giris.Yonetici && ad.isEmpty())) return bildir(ctx, "Önce telefonda uygulamayı aç, adını ve davet kodunu gir")
            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
                return bildir(ctx, "Önce telefonda uygulamayı aç ve mikrofon iznini ver")
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, SesServisi::class.java).setAction(SesServisi.BAGLAN)
                    .putExtra("kod", Giris.kod(g)).putExtra("ad", ad))
            } catch (e: Exception) {
                bildir(ctx, "Bağlanamadı, telefondan bağlan")
            }
        }

        fun odaAdi(ctx: Context): String {
            Odalar.uygula(ctx, null)
            return when {
                Odalar.sohbetteMi() -> Odalar.sohbetAdi(ctx)
                Odalar.rotadaMi() -> SesServisi.rota.value?.ad ?: "Rota odası"
                else -> "Geyik odası"
            }
        }

        fun ikon(ctx: Context, id: Int, renk: CarColor = CarColor.DEFAULT) =
            CarIcon.Builder(IconCompat.createWithResource(ctx, id)).setTint(renk).build()

        private val yuzler = HashMap<String, CarIcon>()

        /** Kisinin renkli dairesi ve bas harfi. */
        fun yuz(ad: String, renk: Int): CarIcon = yuzler.getOrPut("$ad|$renk") {
            val b = android.graphics.Bitmap.createBitmap(128, 128, android.graphics.Bitmap.Config.ARGB_8888)
            val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            val c = android.graphics.Canvas(b)
            p.color = renk; c.drawCircle(64f, 64f, 62f, p)
            p.color = android.graphics.Color.parseColor("#0E0F14"); p.textSize = 72f; p.textAlign = android.graphics.Paint.Align.CENTER
            p.typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
            c.drawText(ad.take(1).uppercase(java.util.Locale("tr")), 64f, 64f - (p.descent() + p.ascent()) / 2, p)
            CarIcon.Builder(IconCompat.createWithBitmap(b)).build()
        }

        const val YESIL = 0xFF3DDC84.toInt()

        /** Arac ana ekraninin sablonu (test edilebilsin diye ayri). */
        fun sablon(
            ctx: Context, d: Durum, bilgi: Pair<String, String>, apiSeviye: Int, konusan: Kisi?, odaAdi: String,
            baglan: () -> Unit, mikrofon: () -> Unit, harita: AracHaritasi?,
            acil: Map<String, AcilDurum> = emptyMap(),
            yardim: () -> Unit = {}, mesaj: () -> Unit = {}, menu: () -> Unit = {},
            kuzey: Boolean = false, yonDegistir: () -> Unit = {},
        ): Template {
            fun dugme(id: Int, renk: CarColor = CarColor.DEFAULT, t: () -> Unit) =
                Action.Builder().setIcon(ikon(ctx, id, renk)).setOnClickListener { t() }.build()
            val ust = ActionStrip.Builder()
            if (d.acik) {
                ust.addAction(dugme(if (d.sessiz) R.drawable.i_mik_kapali else R.drawable.i_mik, if (d.sessiz) CarColor.RED else CarColor.GREEN, mikrofon))
                ust.addAction(dugme(R.drawable.i_mesaj, t = mesaj))
                ust.addAction(dugme(R.drawable.i_acil, CarColor.RED, yardim))
            } else {
                ust.addAction(Action.Builder().setTitle("Bağlan").setOnClickListener { baglan() }.build())
            }
            ust.addAction(dugme(R.drawable.i_menu, t = menu))

            val kisi = if (d.bagli) "$odaAdi · ${d.kisiler.size} kişi" else odaAdi
            // Rota varsa siradaki durak, yoksa mikrofon durumu
            val yol = if (bilgi.first == "Rota yok") "" else bilgi.second
            val (baslik, alt) = when {
                acil.isNotEmpty() -> acilYazi(acil) to "Konumu haritada\n$kisi"
                !d.acik -> "Bağlı değil" to "$odaAdi\nBağlan'a dokun"
                !d.bagli -> d.mesaj to kisi
                konusan != null -> "${konusan.ad} konuşuyor" to listOf(kisi, yol).filter { it.isNotEmpty() }.joinToString("\n")
                else -> (if (d.sessiz) "Mikrofonun kapalı" else "Kimse konuşmuyor") to listOf(kisi, yol).filter { it.isNotEmpty() }.joinToString("\n")
            }
            val m = MessageInfo.Builder(baslik).setText(alt)
            if (acil.isEmpty() && d.bagli && konusan != null) m.setImage(yuz(konusan.ad, YESIL))
            val b = NavigationTemplate.Builder().setActionStrip(ust.build()).setNavigationInfo(m.build())
            if (apiSeviye >= 2) {
                b.setMapActionStrip(
                    ActionStrip.Builder()
                        .addAction(dugme(R.drawable.i_arti) { harita?.yakinlas(1.0) })
                        .addAction(dugme(R.drawable.i_eksi) { harita?.yakinlas(-1.0) })
                        .addAction(dugme(R.drawable.i_konum) { harita?.beniTakipEt() })
                        .addAction(dugme(if (kuzey) R.drawable.i_kuzey else R.drawable.i_ileri) { yonDegistir() })
                        .build(),
                )
            }
            return b.build()
        }

        data class Kutu(val ad: String, val ikon: Int, val renk: CarColor, val tikla: () -> Unit)

        fun izgara(ctx: Context, baslik: String, l: List<Kutu>): Template = GridTemplate.Builder()
            .setTitle(baslik).setHeaderAction(Action.BACK)
            .setSingleList(ItemList.Builder().apply {
                l.take(6).forEach { k ->
                    addItem(GridItem.Builder().setTitle(k.ad).setImage(ikon(ctx, k.ikon, k.renk), GridItem.IMAGE_TYPE_ICON).setOnClickListener { k.tikla() }.build())
                }
            }.build()).build()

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

        /**
         * Kaza ekrani: kocaman İyiyim dugmesi. Yazi saniyede bir DEGISMEZ: Android Auto 5 yazi
         * degisiminden sonra ekrani kapatiyor. Kalan sureyi kasktaki ses soyler.
         */
        fun kazaSablonu(ctx: Context, k: KazaDurumu, iyiyim: () -> Unit): Template {
            val on = if (k.prova) "PROVA · " else ""
            val metin = when {
                k.yardim -> "Gruba acil yardım mesajı ve konumun gitti.\nSorun çözülünce aşağıya bas."
                !k.gonderildi && k.prova -> "Prova: kimseye mesaj gitmeyecek.\nİptal için İyiyim'e bas ya da interkomda sesi aç/kıs."
                !k.gonderildi -> "30 saniye içinde İyiyim demezsen gruba haber verilecek.\nİyiysen İyiyim'e bas ya da interkomda sesi aç/kıs."
                k.prova -> "Prova bitti, kimseye mesaj gitmedi.\nGerçek kazada şimdi gruba ve acil kişilere haber giderdi."
                else -> "Gruba ve acil kişilere haber verildi.\nYanlış alarmsa İyiyim'e bas."
            }
            val baslik = when {
                k.yardim -> "🆘 Acil yardım istendi"
                k.gonderildi && k.prova -> "Prova bitti"
                k.gonderildi -> "Haber verildi"
                else -> "Kaza algılandı"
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
            var son: Any? = null
            SesServisi.kaza.collect { k ->
                if (k == null) return@collect finish()
                val yeni = Triple(k.gonderildi, k.prova, k.yardim)
                if (yeni != son) { son = yeni; invalidate() }
            }
        }
    }

    override fun onGetTemplate(): Template {
        val k = SesServisi.kaza.value ?: KazaDurumu(0, true)
        return AracEkrani.kazaSablonu(carContext, k) {
            carContext.startService(Intent(carContext, SesServisi::class.java).setAction(SesServisi.KAZA_IPTAL))
        }
    }
}

/** Hazir mesaj: bir dokunus, geri doner. */
class MesajEkrani(ctx: CarContext) : Screen(ctx) {
    override fun onGetTemplate(): Template = sablon(carContext) { i ->
        AracEkrani.komut(carContext, SesServisi.HIZLI) { putExtra("i", i) }
        AracEkrani.bildir(carContext, "Gönderildi: ${HizliMesaj.liste[i]}")
        finish()
    }

    companion object {
        private val ikonlar = listOf(
            R.drawable.i_benzin to CarColor.YELLOW, R.drawable.i_kahve to CarColor.YELLOW, R.drawable.i_tehlike to CarColor.RED,
            R.drawable.i_bekle to CarColor.YELLOW, R.drawable.i_yavas to CarColor.YELLOW, R.drawable.i_polis to CarColor.BLUE,
        )
        fun sablon(ctx: Context, sec: (Int) -> Unit): Template = AracEkrani.izgara(ctx, "Gruba söyle", HizliMesaj.liste.mapIndexed { i, m ->
            val (id, renk) = ikonlar.getOrElse(i) { R.drawable.i_mesaj to CarColor.YELLOW }
            AracEkrani.Companion.Kutu(m, id, renk) { sec(i) }
        })
    }
}

class MenuEkrani(ctx: CarContext, private val harita: AracHaritasi) : Screen(ctx) {
    override fun onGetTemplate(): Template {
        val d = SesServisi.durum.value
        val yolcu = Rol.yolcuMu(carContext)
        fun git(e: String, m: String) { AracEkrani.komut(carContext, e); AracEkrani.bildir(carContext, m); finish() }
        val l = ArrayList<AracEkrani.Companion.Kutu>()
        fun ekle(ad: String, ikon: Int, renk: CarColor = CarColor.YELLOW, t: () -> Unit) { l += AracEkrani.Companion.Kutu(ad, ikon, renk, t) }
        if (d.acik) ekle("Grup", R.drawable.i_grup) { screenManager.push(GrupEkrani(carContext, harita)) }
        else ekle("Bağlan", R.drawable.i_mik, CarColor.GREEN) { AracEkrani.baglan(carContext); finish() }
        ekle("Sohbet odaları", R.drawable.i_oda) { screenManager.push(OdalarEkrani(carContext)) }
        if (d.acik) ekle("Mola verelim", R.drawable.i_kahve) { git(SesServisi.MOLA, "Mola isteği gönderildi") }
        ekle(if (yolcu) "Sürücü ol" else "Yolcu ol", if (yolcu) R.drawable.i_konum else R.drawable.i_yolcu) {
            Rol.ayarla(carContext, !yolcu)
            if (SesServisi.durum.value.acik) AracEkrani.komut(carContext, SesServisi.ROL_DEGISTI)
            AracEkrani.bildir(carContext, if (yolcu) "Sürücüsün: haritada görünüyorsun" else "Yolcusun: seste kaldın, haritada görünmüyorsun")
            finish()
        }
        val r = SesServisi.rota.value
        if (r != null) ekle("Rotayı göster", R.drawable.i_rota) { harita.rotayiGoster(); finish() }
        if (d.bagli && d.yonetebilir && r != null && SesServisi.rotaBasladi.value != r.zaman)
            ekle("Rotaya başla", R.drawable.i_bayrak, CarColor.GREEN) { git(SesServisi.ROTA_BASLA, "Rota başladı") }
        if (d.acik) ekle("Odadan çık", R.drawable.i_cik, CarColor.RED) { git(SesServisi.AYRIL, "Odadan çıktın") }
        return AracEkrani.izgara(carContext, "Menü", l)
    }
}

/** Gruptakiler: uzaklik ve durum. Kisiye dokununca harita ona gider. */
class GrupEkrani(ctx: CarContext, private val harita: AracHaritasi) : Screen(ctx) {
    private var adlar: List<String>? = null
    private var degisim = 0

    init {
        lifecycleScope.launch {
            while (true) {
                delay(3000)
                // Android Auto satir adlari degisen listeyi en fazla birkac kez kabul eder
                val yeni = satirAdlari()
                if (yeni == adlar || ++degisim <= 2) invalidate()
            }
        }
    }

    private fun sirali(): List<Kisi> {
        val ben = KonumTakip.benim.value
        val k = SesServisi.konumlar.value
        return SesServisi.durum.value.kisiler.filter { !it.ben }
            .sortedBy { x -> k[x.kimlik]?.let { n -> ben?.let { Rota.mesafe(it, n.nokta) } } ?: Double.MAX_VALUE }
    }
    private fun ad(k: Kisi) = k.ad + if (SesServisi.rota.value?.liderAd == k.ad) " · Kaptan" else ""
    private fun satirAdlari() = sirali().map { ad(it) }

    override fun onGetTemplate(): Template {
        val sinir = try {
            carContext.getCarService(ConstraintManager::class.java).getContentLimit(ConstraintManager.CONTENT_LIMIT_TYPE_LIST)
        } catch (e: Exception) { 6 }
        // Sira ilk acilistaki gibi kalsin; satirlar surerken yer degistirmesin
        val hepsi = sirali().associateBy { ad(it) }
        val onceki = adlar
        val sira = if (onceki != null && onceki.toSet() == hepsi.keys) onceki else hepsi.keys.toList()
        adlar = sira
        return sablon(sira.mapNotNull { hepsi[it] }.take(sinir)) { k ->
            val n = SesServisi.konumlar.value[k.kimlik]?.nokta
            if (n == null) AracEkrani.bildir(carContext, "${k.ad} haritada görünmüyor")
            else { harita.kisiyiGoster(n); screenManager.popToRoot() }
        }
    }

    companion object {
        fun sablon(l: List<Kisi>, sec: (Kisi) -> Unit): Template {
            val ben = KonumTakip.benim.value
            val r = SesServisi.rota.value
            val liste = ItemList.Builder().setNoItemsMessage("Odada senden başka kimse yok")
            for (k in l) {
                val n = SesServisi.konumlar.value[k.kimlik]
                val durum = listOfNotNull(
                    if (k.konusuyor) "Konuşuyor" else if (k.sesKapali) "Mikrofonu kapalı" else null,
                    when {
                        n != null && ben != null -> Rota.mesafeMetni(Rota.mesafe(ben, n.nokta)) + " uzakta"
                        SesServisi.roller.value[k.kimlik] == true -> "Yolcu"
                        else -> "Konumu yok"
                    },
                ).joinToString(" · ")
                val renk = if (k.konusuyor) AracEkrani.YESIL else if (r?.liderAd == k.ad) 0xFFFFC93C.toInt() else 0xFF5BC0EB.toInt()
                liste.addItem(Row.Builder().setTitle(k.ad + if (r?.liderAd == k.ad) " · Kaptan" else "").addText(durum)
                    .setImage(AracEkrani.yuz(k.ad, renk), Row.IMAGE_TYPE_LARGE).setOnClickListener { sec(k) }.build())
            }
            return ListTemplate.Builder().setTitle("Grup").setHeaderAction(Action.BACK).setSingleList(liste.build()).build()
        }
    }
}

/** Sohbet odalari. Sifresi daha once girilmemis oda aractan acilamaz (surerken sifre yazdirmiyoruz). */
class OdalarEkrani(ctx: CarContext) : Screen(ctx) {
    private var liste: SohbetOdalari.Liste? = null
    private var hata: String? = null
    private var mesgul = false

    init {
        lifecycleScope.launch {
            val g = Giris.kayitli(carContext)
            if (g == null) hata = "Önce telefonda davet kodunu gir"
            else {
                val (l, h) = withContext(Dispatchers.IO) { SohbetOdalari.liste(carContext, g) }
                liste = l; hata = h
            }
            invalidate()
        }
    }

    private fun gec(kod: String, ad: String) {
        val g = Giris.kayitli(carContext) ?: return
        if (mesgul) return
        mesgul = true
        lifecycleScope.launch {
            if (kod != Jeton.ANA_ODA) {
                val c = withContext(Dispatchers.IO) { SohbetOdalari.gir(carContext, g, kod) }
                if (!c.tamam) { mesgul = false; return@launch AracEkrani.bildir(carContext, SohbetOdalari.hataMetni(c)) }
            }
            if (SesServisi.durum.value.acik) AracEkrani.komut(carContext, SesServisi.ODA_DEGIS) { putExtra("oda", kod) }
            else { Odalar.gec(carContext, kod); AracEkrani.baglan(carContext) }
            AracEkrani.bildir(carContext, "$ad odasına geçiliyor")
            screenManager.popToRoot()
        }
    }

    override fun onGetTemplate(): Template = sablon(carContext, liste, hata, SesServisi.durum.value.acik) { kod, ad, sor ->
        when {
            SesServisi.durum.value.acik && kod == Jeton.ODA -> AracEkrani.bildir(carContext, "Zaten bu odadasın")
            sor -> AracEkrani.bildir(carContext, "Bu oda şifreli. Şifreyi bir kez telefondan gir, sonra buradan da girersin")
            else -> gec(kod, ad)
        }
    }

    companion object {
        fun sablon(ctx: Context, l: SohbetOdalari.Liste?, hata: String?, acik: Boolean, sec: (String, String, Boolean) -> Unit): Template {
            val b = ListTemplate.Builder().setTitle("Sohbet odaları").setHeaderAction(Action.BACK)
            if (l == null && hata == null) return b.setLoading(true).build()
            val s = ItemList.Builder()
            if (l == null) return b.setSingleList(s.setNoItemsMessage(hata!!).build()).build()
            fun satir(kod: String, ad: String, kisi: Int?, ek: String?, ikon: Int, sor: Boolean) = s.addItem(
                Row.Builder().setTitle(ad).addText(listOfNotNull(
                    if (acik && Jeton.ODA == kod) "Buradasın" else null,
                    when (kisi) { null -> null; 0 -> "Boş"; else -> "$kisi kişi" }, ek,
                ).joinToString(" · ").ifEmpty { "Dokun ve gir" })
                    .setImage(AracEkrani.ikon(ctx, ikon, CarColor.YELLOW)).setOnClickListener { sec(kod, ad, sor) }.build())
            satir(Jeton.ANA_ODA, "Geyik odası", l.geyik, null, R.drawable.i_ev, false)
            // Dolu odalar once; Android Auto en az 6 satir gosterir
            l.odalar.sortedByDescending { (it.kisi ?: 0) + if (Jeton.ODA == it.kod) 1000 else 0 }.take(5).forEach { o ->
                satir(o.kod, o.ad, o.kisi, if (o.sor) "şifresini telefondan gir" else null, if (o.sifreli) R.drawable.i_kilit else R.drawable.i_oda, o.sor)
            }
            return b.setSingleList(s.build()).build()
        }
    }
}
