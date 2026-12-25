package com.daltoncycles.interkom

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Her seyin onune gelen tam ekran uyari:
 *  acil_ben  kirmizi, "Sorun çözüldü"ye basana kadar kalir; basinca yesile doner (herkese "çözüldü" gider)
 *  acil/kaza kirmizi, "X acil yardım istiyor" 5 sn
 *  cozuldu   yesil, "X: sorun çözüldü" 5 sn
 *  mola      yesil, "X mola istiyor" 5 sn
 */
class UyariActivity : Activity() {
    private val el = Handler(Looper.getMainLooper())
    private lateinit var kok: LinearLayout
    private lateinit var ikon: TextView
    private lateinit var baslik: TextView
    private lateinit var alt: TextView
    private lateinit var dugme: TextView
    private lateinit var ara: TextView
    private var tur = ""
    private val izle = object : Runnable {
        override fun run() {
            // Sorun bildirimden ya da ana ekrandan cozulduyse yesile don
            if (tur == "acil_ben" && SesServisi.kaza.value == null) { cozulduGoster(); return }
            el.postDelayed(this, 500)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val d = resources.displayMetrics.density
        fun dp(n: Int) = (n * d).toInt()
        kok = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setPadding(dp(28), dp(28), dp(28), dp(28))
            tag = "uyariKok"
            setOnClickListener { if (tur != "acil_ben") finish() }
        }
        ikon = TextView(this).apply { textSize = 72f; gravity = Gravity.CENTER }
        baslik = TextView(this).apply { textSize = 34f; setTextColor(Color.WHITE); typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; tag = "uyariBaslik" }
        alt = TextView(this).apply { textSize = 18f; setTextColor(Color.parseColor("#F2FFFFFF")); gravity = Gravity.CENTER }
        dugme = TextView(this).apply {
            text = "SORUN ÇÖZÜLDÜ"; textSize = 26f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#C62828")); tag = "uyariCozuldu"
            background = GradientDrawable().apply { setColor(Color.parseColor("#F4F4F6")); cornerRadius = dp(60).toFloat() }
            setOnClickListener {
                startService(Intent(this@UyariActivity, SesServisi::class.java).setAction(SesServisi.KAZA_IPTAL))
                cozulduGoster()
            }
        }
        kok.addView(ikon)
        kok.addView(baslik, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) })
        kok.addView(alt, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
        kok.addView(dugme, LinearLayout.LayoutParams(-1, dp(96)).apply { topMargin = dp(36) })
        ara = TextView(this).apply {
            text = "📞 YAKININI ARA"; textSize = 20f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
            setTextColor(Color.parseColor("#C62828")); tag = "uyariAra"
            background = GradientDrawable().apply { setColor(Color.parseColor("#F4F4F6")); cornerRadius = dp(60).toFloat() }
        }
        kok.addView(ara, LinearLayout.LayoutParams(-1, dp(72)).apply { topMargin = dp(30) })
        setContentView(kok)
        kok.sistemBosluguVer()
        goster(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        goster(intent)
    }

    private fun zemin(ust: String, altRenk: String) {
        kok.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.parseColor(ust), Color.parseColor(altRenk)))
    }

    private fun goster(i: Intent) {
        el.removeCallbacksAndMessages(null)
        tur = i.getStringExtra("tur").orEmpty()
        val ad = i.getStringExtra("ad").orEmpty().ifEmpty { "Biri" }
        dugme.visibility = if (tur == "acil_ben") android.view.View.VISIBLE else android.view.View.GONE
        val kart = i.getStringExtra("kart").orEmpty()
        val tel = i.getStringExtra("tel").orEmpty()
        val acilMi = tur == "acil" || tur == "kaza"
        ara.visibility = if (acilMi && tel.isNotEmpty()) android.view.View.VISIBLE else android.view.View.GONE
        ara.setOnClickListener {
            try { startActivity(Intent(Intent.ACTION_DIAL, android.net.Uri.fromParts("tel", tel, null))) } catch (e: Exception) { }
        }
        when (tur) {
            "acil_ben" -> {
                zemin("#F0443E", "#B71F1B"); ikon.text = "🆘"
                baslik.text = "ACİL YARDIM"
                alt.text = "Gruba acil yardım mesajı ve konumun gitti.\nSorun çözülünce aşağıya dokun."
                el.postDelayed(izle, 500)
            }
            "acil", "kaza" -> {
                zemin("#F0443E", "#B71F1B"); ikon.text = if (tur == "kaza") "⚠" else "🆘"
                baslik.text = if (tur == "kaza") "$ad kaza yapmış olabilir" else "$ad acil yardım istiyor"
                alt.text = (if (kart.isNotEmpty()) "$kart\n\n" else "") + "Konumu haritada. Dokununca kapanır."
                // Acil bilgi karti varsa okunabilsin diye kendiliginden kapanmaz
                if (kart.isEmpty()) el.postDelayed({ finish() }, 5000)
            }
            "cozuldu" -> {
                zemin("#2E9E5B", "#1B5E20"); ikon.text = "✅"
                baslik.text = "Sorun çözüldü"
                alt.text = "$ad iyi olduğunu bildirdi"
                el.postDelayed({ finish() }, 5000)
            }
            "yavasla" -> {
                zemin("#F0443E", "#B71F1B"); ikon.text = "🐢"
                baslik.text = "LÜTFEN YAVAŞLAYIN"
                alt.text = "$ad geride kaldı"
                el.postDelayed({ finish() }, 6000)
            }
            "yavasla_ben" -> {
                zemin("#F0443E", "#B71F1B"); ikon.text = "🐢"
                baslik.text = "LÜTFEN YAVAŞLA"
                alt.text = "Gruptan ayrıldın, grubun önüne geçtin"
                el.postDelayed({ finish() }, 6000)
            }
            "mola" -> {
                zemin("#2E9E5B", "#1B5E20"); ikon.text = "☕"
                baslik.text = "$ad mola istiyor"
                alt.text = "30 saniye durunca mola başlar"
                el.postDelayed({ finish() }, 5000)
            }
            else -> finish()
        }
    }

    private fun cozulduGoster() {
        el.removeCallbacksAndMessages(null)
        tur = "cozuldu"
        dugme.visibility = android.view.View.GONE
        zemin("#2E9E5B", "#1B5E20"); ikon.text = "✅"
        baslik.text = "Sorun çözüldü"
        alt.text = "Gruba bildirildi"
        el.postDelayed({ finish() }, 4000)
    }

    override fun onDestroy() {
        el.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    companion object {
        /** Testler: kapanma suresi yerine hemen kontrol icin son acilan tur. */
        @Volatile var sonTur: String? = null

        fun ac(ctx: Context, tur: String, ad: String, kart: String = "", tel: String = "") {
            sonTur = tur
            val i = Intent(ctx, UyariActivity::class.java).putExtra("tur", tur).putExtra("ad", ad)
                .putExtra("kart", kart).putExtra("tel", tel)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            try { ctx.startActivity(i) } catch (e: Exception) { }
        }
    }
}
