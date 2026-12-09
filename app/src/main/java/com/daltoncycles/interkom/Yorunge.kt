package com.daltoncycles.interkom

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Yorunge: sen ortadasin, arkadaslarin etrafinda yavasca doner.
 * Konusan buyur ve sari olur, etrafinda ses seviyesine gore halka acilir.
 */
class Yorunge(ctx: Context) : View(ctx) {
    var kisiler: List<Kisi> = emptyList()
    var bagli = false
    var seviye = 0f
    /** Sadece ekran goruntusu testi icin ornek kalabalik. */
    var ornek: List<Kisi>? = null

    private val d = resources.displayMetrics.density
    private val SARI = Color.parseColor("#FFC93C")
    private val YUZEY = Color.parseColor("#232634")
    private val HALKA = Color.parseColor("#2C3042")
    private val SOLUK = Color.parseColor("#8A8FA3")
    private val KIRMIZI = Color.parseColor("#FF5A5F")
    private val ZEMIN = Color.parseColor("#0E0F14")

    private val cizgi = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = HALKA
    }
    private val dolgu = Paint(Paint.ANTI_ALIAS_FLAG)
    private val harf = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val etiket = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER; color = SOLUK
    }
    private val buyume = HashMap<String, Float>()
    private var gorunenSeviye = 0f
    private val baslangic = System.currentTimeMillis()

    override fun onDraw(c: Canvas) {
        val t = (System.currentTimeMillis() - baslangic) / 1000f
        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) / 2f - 40 * d
        val ic = r * 0.55f
        gorunenSeviye += (seviye - gorunenSeviye) * 0.25f

        cizgi.strokeWidth = 1 * d
        cizgi.pathEffect = DashPathEffect(floatArrayOf(4 * d, 6 * d), t * 6 * d)
        cizgi.alpha = if (bagli) 255 else 120
        c.drawCircle(cx, cy, r, cizgi)
        c.drawCircle(cx, cy, ic, cizgi)

        val liste = ornek ?: kisiler
        val ben = liste.firstOrNull { it.ben }
        val digerleri = liste.filter { !it.ben }

        // Merkez: sen (bagli degilken marka)
        val benBuyu = buyut("ben", ben?.konusuyor == true)
        val merkezR = 36 * d
        if (ben != null && bagli) {
            if (ben.konusuyor) halka(c, cx, cy, merkezR, benBuyu)
            dolgu.color = if (ben.konusuyor) SARI else Color.parseColor("#F5F5F7")
            c.drawCircle(cx, cy, merkezR * (1 + 0.08f * benBuyu), dolgu)
            harf.color = ZEMIN; harf.textSize = 26 * d
            c.drawText(bas(ben.ad), cx, cy + 9 * d, harf)
            if (ben.sesKapali) rozet(c, cx + merkezR * 0.72f, cy + merkezR * 0.72f)
        } else {
            val nefes = 1f + 0.04f * sin(t * 2f)
            dolgu.color = SARI; dolgu.alpha = if (bagli) 255 else 150
            c.drawCircle(cx, cy, merkezR * nefes, dolgu)
            dolgu.alpha = 255
            harf.color = ZEMIN; harf.textSize = 30 * d
            c.drawText("D", cx, cy + 10 * d, harf)
        }

        // Etraftakiler: ilk 6 dis halkada, kalanlar ic halkada
        val donus = t * (360f / 60f)
        digerleri.forEachIndexed { i, k ->
            val dis = i < 6
            val grup = if (dis) min(digerleri.size, 6) else digerleri.size - 6
            val sira = if (dis) i else i - 6
            val yaricap = if (dis) r else ic
            val aci = Math.toRadians((-90f + sira * 360f / grup + if (dis) donus else -donus * 1.4f + 30f).toDouble())
            val x = cx + yaricap * cos(aci).toFloat()
            val y = cy + yaricap * sin(aci).toFloat()
            val b = buyut(k.kimlik.ifEmpty { k.ad }, k.konusuyor)
            val kr = (22 + 8 * b) * d
            if (k.konusuyor) halka(c, x, y, kr, b)
            dolgu.color = if (k.konusuyor) SARI else YUZEY
            c.drawCircle(x, y, kr, dolgu)
            harf.color = if (k.konusuyor) ZEMIN else Color.parseColor("#F5F5F7")
            harf.textSize = (16 + 4 * b) * d
            c.drawText(bas(k.ad), x, y + harf.textSize * 0.36f, harf)
            etiket.textSize = 11 * d
            etiket.color = if (k.konusuyor) SARI else SOLUK
            c.drawText(k.ad.take(10), x, y + kr + 15 * d, etiket)
            if (k.sesKapali && !k.konusuyor) rozet(c, x + kr * 0.72f, y + kr * 0.72f)
            if (k.yonetici) {
                dolgu.color = SARI
                c.drawCircle(x - kr * 0.72f, y - kr * 0.72f, 4 * d, dolgu)
            }
        }
        if (isShown) postInvalidateOnAnimation()
    }

    private fun bas(ad: String) = ad.trim().take(1).uppercase().ifEmpty { "?" }

    private fun buyut(anahtar: String, konusuyor: Boolean): Float {
        val su = buyume[anahtar] ?: 0f
        val yeni = su + ((if (konusuyor) 1f else 0f) - su) * 0.18f
        buyume[anahtar] = yeni
        return yeni
    }

    private fun halka(c: Canvas, x: Float, y: Float, r: Float, b: Float) {
        val acik = (8 + 22 * gorunenSeviye.coerceIn(0f, 1f)) * d * b
        dolgu.color = SARI
        dolgu.alpha = 40
        c.drawCircle(x, y, r + acik, dolgu)
        dolgu.alpha = 70
        c.drawCircle(x, y, r + acik * 0.5f, dolgu)
        dolgu.alpha = 255
    }

    private fun rozet(c: Canvas, x: Float, y: Float) {
        dolgu.color = ZEMIN
        c.drawCircle(x, y, 8 * d, dolgu)
        dolgu.color = KIRMIZI
        c.drawCircle(x, y, 6 * d, dolgu)
    }
}
