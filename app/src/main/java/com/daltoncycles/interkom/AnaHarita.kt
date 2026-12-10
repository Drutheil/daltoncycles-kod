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

    /** Haritanin altinda yan yana kisiler (ortak serit). */
    private val serit = KisiSeridi(ctx, boy = 30)
    init {
        serit.gorunum.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.TRANSPARENT, Color.parseColor("#E60E0F14")))
        kutu.addView(serit.gorunum, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
    }
    fun kisileriGoster(kisiler: List<Kisi>) = serit.goster(kisiler)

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
