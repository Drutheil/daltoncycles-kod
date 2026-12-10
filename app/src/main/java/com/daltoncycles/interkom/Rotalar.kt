package com.daltoncycles.interkom

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Kayitli bir rota: gecmiste kullanildi, favori olabilir. */
data class KayitliRota(val rota: RotaBilgisi, val favori: Boolean, val son: Long) {
    val anahtar get() = RotaDefteri.anahtar(rota)
}

/** Gecmis ve favori rotalar (telefonda saklanir). Favoriler silinmedikce kalir; gecmiste en fazla 30 rota. */
class RotaDefteri(json: String? = null) {
    private val liste = ArrayList<KayitliRota>()

    init {
        try {
            val a = JSONArray(json ?: "[]")
            for (i in 0 until a.length()) {
                val j = a.getJSONObject(i)
                val r = Rota.jsondan(j.getJSONObject("r").toString()) ?: continue
                liste += KayitliRota(r, j.optBoolean("f"), j.optLong("s"))
            }
        } catch (e: Exception) { }
    }

    /** Rota kullanildi: basa alinir (favoriligi korunur). */
    fun ekle(r: RotaBilgisi, zaman: Long) {
        val k = anahtar(r)
        val eski = liste.firstOrNull { it.anahtar == k }
        liste.removeAll { it.anahtar == k }
        liste.add(0, KayitliRota(r, eski?.favori ?: false, zaman))
        kirp()
    }

    fun favori(anahtar: String, f: Boolean) {
        val i = liste.indexOfFirst { it.anahtar == anahtar }
        if (i >= 0) liste[i] = liste[i].copy(favori = f)
    }

    fun sil(anahtar: String) { liste.removeAll { it.anahtar == anahtar } }

    fun favoriler() = liste.filter { it.favori }
    fun gecmis() = liste.filter { !it.favori }
    val boyut get() = liste.size

    private fun kirp() {
        var digerleri = 0
        liste.retainAll { it.favori || ++digerleri <= 30 }
    }

    fun jsonla(): String = JSONArray().apply {
        liste.forEach { put(JSONObject().put("r", JSONObject(Rota.jsonla(it.rota))).put("f", it.favori).put("s", it.son)) }
    }.toString()

    companion object {
        /** Ayni duraklar = ayni rota (ad ve lider farkli olsa da). */
        fun anahtar(r: RotaBilgisi) = r.duraklar.joinToString(";") { "%.3f,%.3f".format(java.util.Locale.US, it.lat, it.lon) }

        private const val KAYIT = "rota_defteri"

        fun oku(ctx: Context) = RotaDefteri(ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).getString(KAYIT, null))

        @Synchronized
        fun degistir(ctx: Context, f: (RotaDefteri) -> Unit) {
            val d = oku(ctx)
            f(d)
            ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).edit().putString(KAYIT, d.jsonla()).apply()
        }
    }
}

/** Rotayi bitirme ve kayitli rotayi gonderme (yonetici ve yetkili). */
object RotaIsleri {
    /** IO is parcaciginda. Hata metni ya da null. */
    fun bitir(ctx: Context): String? {
        val hata = OdaYazici.yaz(ctx) { it.copy(rota = null) }
        if (hata == null) ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).edit().remove(SesServisi.SON_ROTA).apply()
        return hata
    }

    /** IO is parcaciginda. Kayitli rotayi yeni lider (ben) adina herkese gonderir. */
    fun gonder(ctx: Context, r: RotaBilgisi): String? {
        val d = SesServisi.durum.value
        val ben = d.kisiler.firstOrNull { it.ben }
        val ad = ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).getString("ad", "").orEmpty().ifEmpty { ben?.ad.orEmpty() }
        val yeni = r.copy(lider = ben?.kimlik.orEmpty(), liderAd = ad, zaman = System.currentTimeMillis())
        return OdaYazici.yaz(ctx) { it.copy(rota = yeni) }
    }

    fun bitirSor(a: Activity, kapsam: CoroutineScope) {
        AlertDialog.Builder(a)
            .setTitle("Rotayı bitir")
            .setMessage("Rota herkesin ekranından ve haritasından kalkar. Rota geçmişte kalır, istersen sonra tekrar gönderebilirsin.")
            .setPositiveButton("Bitir") { _, _ ->
                kapsam.launch {
                    val h = withContext(Dispatchers.IO) { bitir(a) }
                    Toast.makeText(a, if (h == null) "Rota bitirildi" else "Olmadı: $h", Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton("Vazgeç", null)
            .show()
    }

    // ---------- Liste penceresi ----------

    private val SARI = Color.parseColor("#FFC93C")
    private val YUZEY = Color.parseColor("#232634")
    private val BEYAZ = Color.parseColor("#F5F5F7")
    private val SOLUK = Color.parseColor("#8A8FA3")

    fun listeGoster(a: Activity, kapsam: CoroutineScope): AlertDialog {
        fun dp(n: Int) = (n * a.resources.displayMetrics.density).toInt()
        val yonetebilir = SesServisi.durum.value.yonetebilir && SesServisi.durum.value.bagli
        val kok = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(8)) }
        val kaydir = ScrollView(a).apply { addView(kok) }
        lateinit var pencere: AlertDialog

        fun yazi(m: String, boy: Float, renk: Int, kalin: Boolean = false) = TextView(a).apply {
            text = m; setTextColor(renk); setTextSize(TypedValue.COMPLEX_UNIT_SP, boy)
            if (kalin) typeface = Typeface.DEFAULT_BOLD
        }

        fun islem(m: String, renk: Int, zemin: Int, etiket: String, tikla: () -> Unit) = yazi(m, 15f, renk, true).apply {
            tag = etiket; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(12), dp(14), dp(12))
            background = android.graphics.drawable.GradientDrawable().apply { setColor(zemin); cornerRadius = dp(14).toFloat() }
            setOnClickListener { tikla() }
        }

        fun doldur() {
            kok.removeAllViews()
            // Rota islemleri
            val sd = SesServisi.durum.value
            val r = SesServisi.rota.value
            kok.addView(yazi(if (r != null) "Şu anki rota: ${r.ad} · Lider: ${r.liderAd}" else "Şu an paylaşılan rota yok", 13f, SOLUK).apply { setPadding(0, dp(6), 0, dp(6)) })
            val koyu = Color.parseColor("#1A1C25")
            fun ekle(v: View) = kok.addView(v, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(6) })
            ekle(islem("➕  Rota ekle", Color.WHITE, koyu, "rotaEkle") {
                pencere.dismiss()
                a.startActivity(android.content.Intent(a, HaritaActivity::class.java).putExtra("rotaEkle", true))
            })
            if (r != null) {
                ekle(islem("👑  Lideri değiştir", Color.WHITE, koyu, "liderDegistir") {
                    if (!yonetebilir) { Toast.makeText(a, "Lideri yönetici ya da yetkili değiştirebilir", Toast.LENGTH_LONG).show(); return@islem }
                    val adaylar = sd.kisiler.filter { !it.ad.startsWith("Asistan") && it.kimlik != r.lider && it.ad != r.liderAd }
                    if (adaylar.isEmpty()) { Toast.makeText(a, "Odada liderliği verecek başka kimse yok", Toast.LENGTH_LONG).show(); return@islem }
                    AlertDialog.Builder(a).setTitle("Liderliği kime verelim?")
                        .setItems(adaylar.map { if (it.ben) "${it.ad} (sen)" else it.ad }.toTypedArray()) { _, i ->
                            val k = adaylar[i]
                            kapsam.launch {
                                val h = withContext(Dispatchers.IO) { OdaYazici.yaz(a) { o -> o.copy(rota = o.rota?.copy(lider = k.kimlik, liderAd = k.ad)) } }
                                Toast.makeText(a, if (h == null) "Lider artık ${k.ad}" else "Olmadı: $h", Toast.LENGTH_LONG).show()
                                if (h == null) { SesServisi.mesajEkle(GelenMesaj("Rota", "Yeni lider: ${k.ad}", System.currentTimeMillis())); doldur() }
                            }
                        }.setNegativeButton("Vazgeç", null).show()
                })
                if (SesServisi.rotaBasladi.value != r.zaman && yonetebilir) ekle(islem("🏁  Rotaya başla", Color.parseColor("#0E0F14"), Color.parseColor("#3DDC84"), "rotaBaslaMenu") {
                    pencere.dismiss()
                    a.startService(android.content.Intent(a, SesServisi::class.java).setAction(SesServisi.ROTA_BASLA))
                })
                if (yonetebilir) ekle(islem("✕  Rotayı bitir", Color.parseColor("#FF5A5F"), Color.parseColor("#2A1214"), "rotaBitirMenu") {
                    pencere.dismiss(); bitirSor(a, kapsam)
                })
            }
            val d = RotaDefteri.oku(a)
            val bolumler = listOf("★ FAVORİLER" to d.favoriler(), "GEÇMİŞ" to d.gecmis())
            if (d.boyut == 0) {
                kok.addView(yazi("Henüz rota yok. Yüklenen her rota buraya kaydedilir; beğendiklerini yıldızla favorilere al.", 14f, SOLUK).apply {
                    setPadding(0, dp(12), 0, dp(12))
                })
            }
            for ((baslik, l) in bolumler) {
                if (l.isEmpty()) continue
                kok.addView(yazi(baslik, 12f, SOLUK, true).apply { letterSpacing = 0.1f; setPadding(0, dp(14), 0, dp(6)) })
                for (k in l) {
                    val satir = LinearLayout(a).apply {
                        tag = "rotaSatiri"
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(14), dp(10), dp(6), dp(10))
                        background = GradientDrawable().apply { setColor(YUZEY); cornerRadius = dp(14).toFloat() }
                    }
                    val bilgi = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
                    val durakSayisi = k.rota.duraklar.size
                    bilgi.addView(yazi(k.rota.ad, 15f, BEYAZ, true))
                    val tarih = android.text.format.DateFormat.format("d MMM", k.son)
                    bilgi.addView(yazi("${Rota.mesafeMetni(k.rota.uzunluk)} · $durakSayisi durak · $tarih", 12f, SOLUK))
                    satir.addView(bilgi, LinearLayout.LayoutParams(0, -2, 1f))
                    satir.addView(yazi(if (k.favori) "★" else "☆", 24f, SARI).apply {
                        tag = "yildiz"
                        gravity = Gravity.CENTER
                        setPadding(dp(12), dp(4), dp(12), dp(4))
                        contentDescription = if (k.favori) "Favorilerden çıkar" else "Favorilere ekle"
                        setOnClickListener { RotaDefteri.degistir(a) { it.favori(k.anahtar, !k.favori) }; doldur() }
                    })
                    satir.setOnClickListener {
                        if (!yonetebilir) {
                            Toast.makeText(a, "Rotayı sadece yönetici ya da yetkili gönderebilir", Toast.LENGTH_LONG).show()
                            return@setOnClickListener
                        }
                        AlertDialog.Builder(a)
                            .setTitle(k.rota.ad)
                            .setMessage("Bu rota şimdi herkese gönderilsin mi? Lider sen olursun.")
                            .setPositiveButton("Herkese gönder") { _, _ ->
                                kapsam.launch {
                                    val h = withContext(Dispatchers.IO) { gonder(a, k.rota) }
                                    Toast.makeText(a, if (h == null) "Rota gönderildi" else "Olmadı: $h", Toast.LENGTH_LONG).show()
                                    if (h == null) pencere.dismiss()
                                }
                            }
                            .setNegativeButton("Vazgeç", null)
                            .show()
                    }
                    satir.setOnLongClickListener {
                        AlertDialog.Builder(a)
                            .setTitle("Silinsin mi?")
                            .setMessage(k.rota.ad)
                            .setPositiveButton("Sil") { _, _ -> RotaDefteri.degistir(a) { it.sil(k.anahtar) }; doldur() }
                            .setNegativeButton("Vazgeç", null)
                            .show()
                        true
                    }
                    kok.addView(satir, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
                }
            }
            kok.addView(yazi("Dokun: herkese gönder · ☆: favori · Basılı tut: sil", 11f, SOLUK).apply {
                gravity = Gravity.CENTER; setPadding(0, dp(8), 0, 0)
            })
        }
        doldur()
        pencere = AlertDialog.Builder(a)
            .setTitle("Rotalarım")
            .setView(kaydir)
            .setNegativeButton("Kapat", null)
            .apply { if (yonetebilir && SesServisi.rota.value != null) setNeutralButton("Rotayı bitir") { _, _ -> bitirSor(a, kapsam) } }
            .create()
        pencere.show()
        return pencere
    }
}
