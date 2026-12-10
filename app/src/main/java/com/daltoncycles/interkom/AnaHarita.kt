package com.daltoncycles.interkom

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView

/**
 * Ana ekrandaki surus haritasi: bagliyken yorunge yerine gorunur. Seni ortalayan haritayi
 * birkac saniyede bir resim olarak ceker (pencerede canli GL yok: kilitlenmez, pil dostu).
 * Dokununca tam ekran canli haritayi acar.
 */
class AnaHarita(private val ctx: Context, @Suppress("UNUSED_PARAMETER") kayit: Bundle?) {
    private val yogunluk = ctx.resources.displayMetrics.density
    private val resim = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
    private val bekliyor = TextView(ctx).apply {
        text = "Harita hazırlanıyor…\nKonumun bekleniyor"
        setTextColor(Color.parseColor("#8A8F9C")); textSize = 13f; gravity = Gravity.CENTER
    }
    val kutu = FrameLayout(ctx).apply {
        tag = "anaHarita"
        clipToOutline = true
        background = GradientDrawable().apply { setColor(Color.parseColor("#111319")); cornerRadius = 22 * yogunluk }
        addView(bekliyor, FrameLayout.LayoutParams(-1, -1))
        addView(resim, FrameLayout.LayoutParams(-1, -1))
        addView(TextView(ctx).apply {
            text = "⤢ büyüt"; textSize = 11f; setTextColor(Color.WHITE)
            setPadding((10 * yogunluk).toInt(), (4 * yogunluk).toInt(), (10 * yogunluk).toInt(), (4 * yogunluk).toInt())
            background = GradientDrawable().apply { setColor(Color.parseColor("#B30E0F14")); cornerRadius = 99f }
        }, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply { setMargins(0, (10 * yogunluk).toInt(), (10 * yogunluk).toInt(), 0) })
        setOnClickListener { ctx.startActivity(Intent(ctx, HaritaActivity::class.java)) }
    }

    /** Haritanin altinda yan yana kisiler: konusan yesil halkali, altinda durum/uzaklik. */
    private val kisiSerit = android.widget.LinearLayout(ctx).apply {
        tag = "kisiSerit"
        orientation = android.widget.LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER
        setPadding((6 * yogunluk).toInt(), (18 * yogunluk).toInt(), (6 * yogunluk).toInt(), (8 * yogunluk).toInt())
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.TRANSPARENT, Color.parseColor("#E60E0F14")))
        visibility = android.view.View.GONE
    }
    init { kutu.addView(kisiSerit, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM)) }
    private var sonKisiOzet = ""
    private val renkler = listOf("#7FD1FF", "#B99BFF", "#FF9EB5", "#3DDC84", "#FFB15C", "#4FC3F7")

    fun kisileriGoster(kisiler: List<Kisi>) {
        val ben = KonumTakip.benim.value
        val konumlar = SesServisi.konumlar.value
        val sirali = kisiler.sortedWith(compareByDescending<Kisi> { it.ben }.thenByDescending { it.konusuyor }).take(5)
        val ozet = sirali.joinToString("|") { k ->
            val m = if (k.ben || ben == null) null else konumlar[k.kimlik]?.let { Rota.mesafe(ben, it.nokta) }
            "${k.ad}:${k.konusuyor}:${k.sesKapali}:${m?.let { (it / 100).toInt() }}"
        }
        if (ozet == sonKisiOzet) return
        sonKisiOzet = ozet
        kisiSerit.removeAllViews()
        kisiSerit.visibility = if (sirali.isEmpty()) android.view.View.GONE else android.view.View.VISIBLE
        sirali.forEachIndexed { i, k ->
            val m = if (k.ben || ben == null) null else konumlar[k.kimlik]?.let { Rota.mesafe(ben, it.nokta) }
            val renk = Color.parseColor(if (k.ben) "#FFC93C" else renkler[i % renkler.size])
            val s = (40 * yogunluk).toInt()
            val hucre = android.widget.LinearLayout(ctx).apply { orientation = android.widget.LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
            hucre.addView(TextView(ctx).apply {
                text = (k.ad.firstOrNull { it.isLetter() } ?: '?').uppercase(); gravity = Gravity.CENTER; textSize = 17f
                setTextColor(Color.parseColor("#07080B")); typeface = android.graphics.Typeface.DEFAULT_BOLD
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL; setColor(renk)
                    setStroke((if (k.konusuyor) 4 else 2) * yogunluk.toInt(), Color.parseColor(if (k.konusuyor) "#3DDC84" else "#2C3042"))
                }
            }, android.widget.LinearLayout.LayoutParams(s, s))
            hucre.addView(TextView(ctx).apply {
                text = if (k.ben) "Sen" else k.ad; textSize = 12f; setTextColor(Color.WHITE); typeface = android.graphics.Typeface.DEFAULT_BOLD
                maxLines = 1; gravity = Gravity.CENTER
            })
            hucre.addView(TextView(ctx).apply {
                text = when {
                    k.konusuyor -> "konuşuyor"
                    k.sesKapali -> "sessiz"
                    m != null -> Rota.mesafeMetni(m)
                    else -> " "
                }
                textSize = 10f; maxLines = 1; gravity = Gravity.CENTER
                setTextColor(Color.parseColor(if (k.konusuyor) "#3DDC84" else "#8A8FA3"))
            })
            kisiSerit.addView(hucre, android.widget.LinearLayout.LayoutParams(0, -2, 1f))
        }
    }
    private val cekici = HaritaResmi(ctx)
    private var calisiyor = false
    private var mesgul = false
    private var sonCekim = 0L
    @Volatile var hazir = false
        private set

    /** Saniyede bir cagrilir; hiza gore 2-4 sn'de bir yeni resim ceker. */
    fun guncelle() {
        if (!calisiyor || mesgul || kutu.width < 16 || kutu.height < 16) return
        val hiz = KonumTakip.hizKmh ?: 0f
        val simdi = System.currentTimeMillis()
        val deneme = RotaDeneme.calisiyor.value
        if (simdi - sonCekim < if (hiz > 20f || deneme) 2000 else 4000) return
        if (KonumTakip.benim.value == null && !cekici.gerekli()) return
        // Denemede kamera sahte motorlarin ortasina bakar
        val sim = if (deneme) SesServisi.konumlar.value.filterKeys { it.startsWith("sim-") }.values.map { it.nokta } else emptyList()
        val merkez = if (sim.isNotEmpty()) Nokta(sim.map { it.lat }.average(), sim.map { it.lon }.average()) else null
        sonCekim = simdi
        mesgul = true
        val olcek = minOf(1f, 720f / maxOf(kutu.width, kutu.height))
        val yakin = if (merkez != null) 14.0 else when { hiz > 90 -> 13.0; hiz > 50 -> 14.0; else -> 15.0 }
        try {
            cekici.cek((kutu.width * olcek).toInt(), (kutu.height * olcek).toInt(), yakin, merkez) { b ->
                mesgul = false
                if (b != null && calisiyor) { resim.setImageBitmap(b); bekliyor.visibility = android.view.View.GONE; hazir = true }
            }
        } catch (e: Throwable) {
            mesgul = false
            android.util.Log.w("Daltoncycles", "ana harita resmi: $e")
        }
    }

    fun onStart() { calisiyor = true }
    fun onResume() { calisiyor = true; sonCekim = 0 }
    fun onPause() {}
    fun onStop() { calisiyor = false; if (mesgul) { cekici.birak(); mesgul = false } }
    fun onLowMemory() {}
    fun onDestroy() { onStop(); cekici.birak() }
    fun onSaveInstanceState(b: Bundle) {}
}
