package com.daltoncycles.interkom

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/** Odadakiler yan yana: konusan yesil halkali; altinda ad ve durum/uzaklik. Ana ekran ve tam ekran haritada. */
class KisiSeridi(private val ctx: Context, private val boy: Int = 30) {
    private val d = ctx.resources.displayMetrics.density
    val gorunum = LinearLayout(ctx).apply {
        tag = "kisiSerit"
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        setPadding((4 * d).toInt(), (14 * d).toInt(), (4 * d).toInt(), (6 * d).toInt())
        visibility = View.GONE
    }
    private var sonOzet = ""
    private val renkler = listOf("#7FD1FF", "#B99BFF", "#FF9EB5", "#3DDC84", "#FFB15C", "#4FC3F7")

    fun goster(kisiler: List<Kisi>) {
        val ben = KonumTakip.benim.value
        val konumlar = SesServisi.konumlar.value
        val sirali = kisiler.sortedWith(compareByDescending<Kisi> { it.ben }.thenByDescending { it.konusuyor }).take(6)
        fun uzak(k: Kisi) = if (k.ben || ben == null) null else konumlar[k.kimlik]?.let { Rota.mesafe(ben, it.nokta) }
        val ozet = sirali.joinToString("|") { k -> "${k.ad}:${k.konusuyor}:${k.sesKapali}:${uzak(k)?.let { (it / 100).toInt() }}" }
        if (ozet == sonOzet) return
        sonOzet = ozet
        gorunum.removeAllViews()
        gorunum.visibility = if (sirali.isEmpty()) View.GONE else View.VISIBLE
        val benAdi = ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).getString("ad", "").orEmpty()
        val tumAdlar = sirali.map { k -> k.ad.removePrefix("🏍").trim().let { if (k.ben) benAdi.ifEmpty { it } else it } }
        sirali.forEachIndexed { i, k ->
            val m = uzak(k)
            val ad = k.ad.removePrefix("🏍").trim().let { if (k.ben) ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).getString("ad", "").orEmpty().ifEmpty { it } else it }
            val renk = Color.parseColor(if (k.ben) "#FFC93C" else renkler[i % renkler.size])
            val s = (boy * d).toInt()
            val hucre = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
            hucre.addView(TextView(ctx).apply {
                val kisa = Kisaltma.yap(ad, tumAdlar)
                text = kisa; gravity = Gravity.CENTER; textSize = boy * (if (kisa.length > 1) 0.34f else 0.42f)
                setTextColor(Color.parseColor("#07080B")); typeface = Typeface.DEFAULT_BOLD
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL; setColor(renk)
                    setStroke(((if (k.konusuyor) 3f else 1.5f) * d).toInt(), Color.parseColor(if (k.konusuyor) "#3DDC84" else "#2C3042"))
                }
            }, LinearLayout.LayoutParams(s, s))
            hucre.addView(TextView(ctx).apply {
                text = if (k.ben) "Sen" else ad; textSize = 11f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD
                maxLines = 1; gravity = Gravity.CENTER
            })
            hucre.addView(TextView(ctx).apply {
                text = when {
                    k.konusuyor -> "konuşuyor"
                    k.sesKapali -> "sessiz"
                    m != null -> Rota.mesafeMetni(m)
                    else -> " "
                }
                textSize = 9.5f; maxLines = 1; gravity = Gravity.CENTER
                setTextColor(Color.parseColor(if (k.konusuyor) "#3DDC84" else "#8A8FA3"))
            })
            gorunum.addView(hucre, LinearLayout.LayoutParams(0, -2, 1f))
        }
    }
}

/** Son hizli mesajlar listesi (en yeni ustte). */
class MesajListesi(private val ctx: Context, private val adet: Int = 3) {
    private val d = ctx.resources.displayMetrics.density
    val gorunum = LinearLayout(ctx).apply {
        tag = "mesajListesi"
        orientation = LinearLayout.VERTICAL
        setPadding((12 * d).toInt(), (8 * d).toInt(), (12 * d).toInt(), (8 * d).toInt())
        visibility = View.GONE
    }
    private var son = -1L

    fun goster(l: List<GelenMesaj>) {
        val yeni = l.takeLast(adet).reversed()
        val z = yeni.firstOrNull()?.zaman ?: 0L
        if (z == son && gorunum.childCount == yeni.size) return
        son = z
        gorunum.removeAllViews()
        gorunum.visibility = if (yeni.isEmpty()) View.GONE else View.VISIBLE
        val simdi = System.currentTimeMillis()
        yeni.forEachIndexed { i, m ->
            val dk = ((simdi - m.zaman) / 60_000).toInt()
            gorunum.addView(TextView(ctx).apply {
                text = "📢 ${m.ad.removePrefix("🏍").trim()}: ${m.metin}" + if (dk >= 1) "  · $dk dk" else ""
                textSize = if (i == 0) 14f else 12f
                setTextColor(Color.parseColor(if (i == 0) "#FFC93C" else "#B8BCCB"))
                typeface = if (i == 0) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            })
        }
    }
}
