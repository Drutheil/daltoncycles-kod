package com.daltoncycles.interkom

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "Nereye gidiyorsun?" araması: ev/is, son gidilenler, kategoriler, yer arama ve rota olusturma. */
object AramaPenceresi {
    private val SARI = Color.parseColor("#FFC82E")
    private val ZEMIN = Color.parseColor("#141417")
    private val YUZEY = Color.parseColor("#1F2027")
    private val BEYAZ = Color.parseColor("#F5F5F7")
    private val SOLUK = Color.parseColor("#8A8FA3")
    private val KOYU = Color.parseColor("#0B0B0D")

    // ---- Kayitli yerler ----
    private fun k(c: Context) = c.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE)
    private fun yaz(y: Yol.Yer2) = "${y.ad.replace("|", " ")}|${y.adres.replace("|", " ")}|${y.nokta.lat}|${y.nokta.lon}"
    private fun oku(s: String?): Yol.Yer2? = s?.split("|")?.takeIf { it.size == 4 }?.let {
        try { Yol.Yer2(it[0], it[1], Nokta(it[2].toDouble(), it[3].toDouble())) } catch (e: Exception) { null }
    }
    fun ev(c: Context) = oku(k(c).getString("yer_ev", null))
    fun is_(c: Context) = oku(k(c).getString("yer_is", null))
    fun sonlar(c: Context): List<Yol.Yer2> = k(c).getString("yer_son", "").orEmpty().split("\n").mapNotNull { oku(it) }
    private fun sonaEkle(c: Context, y: Yol.Yer2) {
        val l = (listOf(y) + sonlar(c).filter { Rota.mesafe(it.nokta, y.nokta) > 50 }).take(6)
        k(c).edit().putString("yer_son", l.joinToString("\n") { yaz(it) }).apply()
    }

    private fun dp(c: Context, n: Int) = (n * c.resources.displayMetrics.density).toInt()
    private fun kutu(renk: Int, r: Float) = GradientDrawable().apply { setColor(renk); cornerRadius = r }
    private fun yazi(c: Context, m: String, boy: Float, renk: Int, kalin: Boolean = false) = TextView(c).apply {
        text = m; textSize = boy; setTextColor(renk)
        if (kalin) typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
    }

    /** kayit: "ev" ya da "is" verilirse secilen yer oraya kaydedilir. */
    fun ac(a: Activity, kapsam: CoroutineScope, kayit: String? = null, bitti: () -> Unit) {
        val d = a.resources.displayMetrics.density
        fun sistem(ad: String) = a.resources.getIdentifier(ad, "dimen", "android").let { if (it > 0) a.resources.getDimensionPixelSize(it) else 0 }
        val kok = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(a, 14), sistem("status_bar_height") + dp(a, 12), dp(a, 14), sistem("navigation_bar_height") + dp(a, 8))
        }
        val oturum = java.util.UUID.randomUUID().toString()
        val ust = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL }
        val alan = EditText(a).apply {
            tag = "aramaAlani"
            hint = when (kayit) { "ev" -> "Ev adresini ara"; "is" -> "İş adresini ara"; else -> "Nereye gidiyorsun?" }
            setHintTextColor(SOLUK); setTextColor(BEYAZ); textSize = 16f; isSingleLine = true
            background = kutu(YUZEY, 99 * d); setPadding(dp(a, 16), 0, dp(a, 16), 0)
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
        }
        ust.addView(alan, LinearLayout.LayoutParams(0, dp(a, 50), 1f))
        var pencere: AlertDialog? = null
        ust.addView(yazi(a, "Vazgeç", 14f, SARI, true).apply {
            setPadding(dp(a, 12), dp(a, 8), dp(a, 4), dp(a, 8)); setOnClickListener { pencere?.dismiss() }
        })
        kok.addView(ust)
        val liste = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        kok.addView(ScrollView(a).apply { addView(liste); isVerticalScrollBarEnabled = false },
            LinearLayout.LayoutParams(-1, (a.resources.displayMetrics.heightPixels * 0.62f).toInt()).apply { topMargin = dp(a, 10) })

        fun baslik(m: String) = liste.addView(yazi(a, m, 11f, SOLUK, true).apply { letterSpacing = 0.12f; setPadding(dp(a, 4), dp(a, 14), 0, dp(a, 6)) })
        fun satir(ikon: String, ad: String, alt: String, tikla: () -> Unit) {
            val s = LinearLayout(a).apply {
                gravity = Gravity.CENTER_VERTICAL; setPadding(dp(a, 12), dp(a, 10), dp(a, 12), dp(a, 10))
                background = kutu(YUZEY, 14 * d); setOnClickListener { tikla() }
            }
            s.addView(yazi(a, ikon, 18f, SARI), LinearLayout.LayoutParams(dp(a, 32), -2))
            val y = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
            y.addView(yazi(a, ad, 15f, BEYAZ, true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            if (alt.isNotBlank()) y.addView(yazi(a, alt, 12f, SOLUK).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            s.addView(y, LinearLayout.LayoutParams(0, -2, 1f))
            liste.addView(s, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(a, 6) })
        }
        fun uzak(n: Nokta): String = KonumTakip.benim.value?.let { Rota.mesafeMetni(Rota.mesafe(it, n)) } ?: ""

        fun secildi(y: Yol.Yer2) {
            if (kayit != null) {
                k(a).edit().putString("yer_$kayit", yaz(y)).apply()
                Toast.makeText(a, if (kayit == "ev") "Ev kaydedildi" else "İş kaydedildi", Toast.LENGTH_SHORT).show()
                pencere?.dismiss(); bitti(); return
            }
            pencere?.dismiss()
            hedefSecildi(a, kapsam, y, bitti)
        }

        var arama: Job? = null
        fun bosHal() {
            liste.removeAllViews()
            if (kayit == null) {
                val e = ev(a); val i = is_(a)
                satir("🏠", if (e != null) "Ev" else "Ev ekle", e?.ad ?: "Bir kez kaydet, tek dokunuşla git") { if (e != null) secildi(e) else { pencere?.dismiss(); ac(a, kapsam, "ev", bitti) } }
                satir("💼", if (i != null) "İş" else "İş ekle", i?.ad ?: "Bir kez kaydet, tek dokunuşla git") { if (i != null) secildi(i) else { pencere?.dismiss(); ac(a, kapsam, "is", bitti) } }
                val s = sonlar(a)
                if (s.isNotEmpty()) { baslik("SON GİDİLENLER"); s.forEach { y -> satir("🕘", y.ad, listOf(y.adres, uzak(y.nokta)).filter { it.isNotBlank() }.joinToString(" · ")) { secildi(y) } } }
                baslik("YAKINDA ARA")
                val sat = LinearLayout(a)
                for ((ikon, ad, q) in listOf(Triple("⛽", "Benzinlik", "gas_station"), Triple("☕", "Kafe", "cafe"), Triple("🍴", "Yemek", "restaurant"))) {
                    sat.addView(yazi(a, "$ikon  $ad", 14f, BEYAZ, true).apply {
                        tag = "kat-$ad"
                        gravity = Gravity.CENTER; setPadding(dp(a, 14), dp(a, 10), dp(a, 14), dp(a, 10)); background = kutu(YUZEY, 99 * d)
                        setOnClickListener { alan.setText(""); kategori(q, ad) }
                    }, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = dp(a, 8) })
                }
                liste.addView(sat)
            }
        }
        fun goster(l: List<Yol.Yer2>, sorgu: String) {
            liste.removeAllViews()
            if (l.isEmpty()) { liste.addView(yazi(a, "\"$sorgu\" için sonuç yok", 14f, SOLUK).apply { setPadding(dp(a, 6), dp(a, 16), 0, 0) }); return }
            l.forEach { y -> satir("📍", y.ad, listOf(uzak(y.nokta), y.adres).filter { it.isNotBlank() }.joinToString(" · ")) { secildi(y) } }
        }
        fun bekle() { liste.removeAllViews(); liste.addView(yazi(a, "Aranıyor…", 14f, SOLUK).apply { setPadding(dp(a, 6), dp(a, 16), 0, 0) }) }
        ara = { q, _ ->
            arama?.cancel()
            bekle()
            arama = kapsam.launch {
                val ben = KonumTakip.benim.value
                val g = withContext(Dispatchers.IO) { GoogleYer.oneriler(a, q, ben, oturum) }
                if (pencere?.isShowing != true) return@launch
                if (g != null && g.isNotEmpty()) {
                    liste.removeAllViews()
                    if (g.isEmpty()) { liste.addView(yazi(a, "\"$q\" için sonuç yok", 14f, SOLUK).apply { setPadding(dp(a, 6), dp(a, 16), 0, 0) }); return@launch }
                    g.forEach { o ->
                        val uz = o.metre?.let { Rota.mesafeMetni(it.toDouble()) }.orEmpty()
                        satir("📍", o.ad, listOf(uz, o.adres).filter { it.isNotBlank() }.joinToString(" · ")) {
                            kapsam.launch {
                                val y = withContext(Dispatchers.IO) { GoogleYer.konum(a, o, oturum) }
                                if (y == null) Toast.makeText(a, "Konum alınamadı, tekrar dene", Toast.LENGTH_SHORT).show() else secildi(y)
                            }
                        }
                    }
                } else {
                    val l = withContext(Dispatchers.IO) { Yol.yerAra(q, ben) }
                    if (pencere?.isShowing == true) goster(l, q)
                }
            }
        }
        kategori = { tip, ad ->
            arama?.cancel()
            val ben = KonumTakip.benim.value
            if (ben == null) Toast.makeText(a, "Konumun bulunamadı", Toast.LENGTH_SHORT).show()
            else {
                bekle()
                arama = kapsam.launch {
                    val l = withContext(Dispatchers.IO) { GoogleYer.yakinda(a, tip, ben) ?: Yol.yerAra(ad, ben, sinirli = true) }
                    if (pencere?.isShowing == true) goster(l, ad)
                }
            }
        }
        alan.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a1: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a1: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val q = s.toString().trim()
                arama?.cancel()
                if (q.length < 2) { bosHal(); return }
                arama = kapsam.launch { delay(350); ara(q, false) }
            }
        })
        alan.setOnEditorActionListener { _, _, _ ->
            val q = alan.text.toString().trim()
            if (q.isNotEmpty()) ara(q, false)
            true
        }
        bosHal()
        pencere = AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_NoActionBar).setView(kok).create()
        pencere.setOnShowListener {
            pencere?.window?.let { w ->
                w.setBackgroundDrawable(kutu(ZEMIN, 0f))
                w.setLayout(-1, -1)
                w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            }
            alan.requestFocus()
        }
        pencere.show()
    }

    private var ara: (String, Boolean) -> Unit = { _, _ -> }
    private var kategori: (String, String) -> Unit = { _, _ -> }

    /** Hedef secildi: buyuk BASLA dugmesi + gruba gonder / Google Haritalar / kaydet. */
    fun hedefSecildi(a: Activity, kapsam: CoroutineScope, y: Yol.Yer2, bitti: () -> Unit) {
        sonaEkle(a, y)
        val d = SesServisi.durum.value
        val ben = KonumTakip.benim.value
        val dd = a.resources.displayMetrics.density
        val kok = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(a, 20), dp(a, 20), dp(a, 20), dp(a, 16)) }
        kok.addView(yazi(a, y.ad, 22f, BEYAZ, true))
        val alt = listOfNotNull(ben?.let { Rota.mesafeMetni(Rota.mesafe(it, y.nokta)) + " uzakta" }, y.adres.ifBlank { null }).joinToString("\n")
        if (alt.isNotBlank()) kok.addView(yazi(a, alt, 13f, SOLUK).apply { setPadding(0, dp(a, 4), 0, 0) })
        var pencere: AlertDialog? = null
        fun dugme(m: String, zemin: Int, renk: Int, etiket: String, buyuk: Boolean = false, tikla: () -> Unit) {
            kok.addView(yazi(a, m, if (buyuk) 20f else 15f, renk, true).apply {
                tag = etiket
                gravity = Gravity.CENTER
                setPadding(dp(a, 12), dp(a, if (buyuk) 18 else 13), dp(a, 12), dp(a, if (buyuk) 18 else 13))
                background = kutu(zemin, 16 * dd)
                setOnClickListener { pencere?.dismiss(); tikla() }
            }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(a, if (buyuk) 18 else 8) })
        }
        dugme("▶  BAŞLA", SARI, KOYU, "navBasla", buyuk = true) {
            Toast.makeText(a, "Rota hesaplanıyor…", Toast.LENGTH_SHORT).show()
            Navigasyon.baslat(a, y.nokta, y.ad)
        }
        if (d.bagli && d.yonetebilir) dugme("🗺  Gruba rota olarak gönder", YUZEY, BEYAZ, "grubaGonder") {
            if (ben == null) Toast.makeText(a, "Konumun henüz bulunamadı, biraz bekle", Toast.LENGTH_LONG).show()
            else kapsam.launch {
                Toast.makeText(a, "Rota hazırlanıyor…", Toast.LENGTH_SHORT).show()
                val h = withContext(Dispatchers.IO) {
                    val duraklar = listOf(ben, y.nokta)
                    val yol = Yol.yolCiz(duraklar)
                    RotaIsleri.gonder(a, RotaBilgisi(y.ad, duraklar, listOf("Konumum", y.ad), Rota.sadelestir(yol ?: duraklar), "", "", System.currentTimeMillis()))
                }
                Toast.makeText(a, if (h == null) "Rota herkese gönderildi" else "Olmadı: $h", Toast.LENGTH_LONG).show()
                bitti()
            }
        }
        dugme("🧭  Google Haritalar ile aç", YUZEY, BEYAZ, "googleAc") {
            try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${y.nokta.lat},${y.nokta.lon}&mode=d"))) }
            catch (e: Exception) { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:${y.nokta.lat},${y.nokta.lon}?q=${y.nokta.lat},${y.nokta.lon}"))) }
        }
        val satir = LinearLayout(a)
        fun kucuk(m: String, anahtar: String) = yazi(a, m, 14f, BEYAZ, true).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(a, 12), 0, dp(a, 12)); background = kutu(YUZEY, 16 * dd)
            setOnClickListener {
                k(a).edit().putString("yer_$anahtar", yaz(y)).apply()
                Toast.makeText(a, if (anahtar == "ev") "Ev kaydedildi" else "İş kaydedildi", Toast.LENGTH_SHORT).show()
                pencere?.dismiss()
            }
        }
        satir.addView(kucuk("🏠  Ev yap", "ev"), LinearLayout.LayoutParams(0, -2, 1f))
        satir.addView(kucuk("💼  İş yap", "is"), LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(a, 8) })
        kok.addView(satir, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(a, 8) })
        pencere = AlertDialog.Builder(a).setView(kok).create()
        pencere.setOnShowListener { pencere?.window?.setBackgroundDrawable(kutu(ZEMIN, 24 * dd)) }
        pencere.setOnDismissListener { bitti() }
        pencere.show()
    }
}
