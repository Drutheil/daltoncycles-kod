package com.daltoncycles.interkom

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/**
 * Acilis animasyonu: D simgesi yaylanarak gelir, teker doner, dama kareleri yanar,
 * DALTONCYCLES harf harf kayar. Altta imza hep gorunur. Dokununca gecer.
 */
object Acilis {
    private const val SURE = 3200L

    fun goster(a: Activity) {
        val v = AcilisGorunumu(a)
        (a.window.decorView as ViewGroup).addView(v, ViewGroup.LayoutParams(-1, -1))
        var kapandi = false
        val kapat = {
            if (!kapandi) {
                kapandi = true
                v.animate().alpha(0f).setDuration(380).withEndAction { (v.parent as? ViewGroup)?.removeView(v) }.start()
            }
        }
        v.setOnClickListener { kapat() }
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = SURE; interpolator = LinearInterpolator()
            addUpdateListener { v.t = it.animatedValue as Float; v.invalidate() }
            start()
        }
        v.postDelayed({ kapat() }, SURE + 250)
    }
}

private class AcilisGorunumu(ctx: Context) : View(ctx) {
    var t = 0f
    private val SARI = Color.parseColor("#FFC82E")
    private val SIYAH = Color.parseColor("#0B0B0D")
    private val d = resources.displayMetrics.density
    private val boya = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cizgi = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val baslik = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = SARI; typeface = Typeface.create("sans-serif-black", Typeface.BOLD); textAlign = Paint.Align.CENTER; letterSpacing = 0.08f
    }
    private val imza = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#B8B9C0"); textAlign = Paint.Align.CENTER; textSize = 13 * resources.displayMetrics.scaledDensity
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); letterSpacing = 0.04f
    }
    private val imzaAd = Paint(imza).apply { color = SARI; typeface = Typeface.create("sans-serif", Typeface.BOLD) }
    private val dYol = Path().apply {
        moveTo(28f, 26f); lineTo(55f, 26f)
        arcTo(RectF(27f, 26f, 83f, 82f), -90f, 180f, false)
        lineTo(28f, 82f); close()
    }

    init { isClickable = true; setBackgroundColor(SIYAH); elevation = 40 * d }

    private fun ara(bas: Float, son: Float) = ((t - bas) / (son - bas)).coerceIn(0f, 1f)
    private fun yay(x: Float): Float { // hafif tasan (overshoot) yumusak giris
        val c = 1.9f; val y = x - 1f
        return 1f + (c + 1f) * y.pow(3) + c * y.pow(2)
    }
    private fun yavasla(x: Float) = 1f - (1f - x).pow(3)

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        // Arka planda hafif sari isik halkasi
        val halka = ara(0.05f, 0.6f)
        boya.color = SARI; boya.alpha = (28 * halka).toInt()
        c.drawCircle(w / 2, h * 0.42f, min(w, h) * (0.25f + 0.25f * halka), boya)
        boya.alpha = 255

        // Simge: 108 birimlik cizim, ekranin ~%42'si
        val giris = ara(0f, 0.32f)
        val olcek = min(w, h) * 0.42f / 108f * (0.55f + 0.45f * yay(giris))
        c.save()
        c.translate(w / 2, h * 0.42f)
        c.scale(olcek, olcek)
        c.translate(-54f, -54f)
        boya.color = SIYAH
        // D: sari kenarli siyah govde
        boya.color = SARI; boya.alpha = (255 * min(1f, giris * 2f)).toInt()
        c.save(); c.translate(54f, 54f); c.scale(1.08f, 1.08f); c.translate(-54f, -54f); c.drawPath(dYol, boya); c.restore()
        boya.color = SIYAH; boya.alpha = 255
        if (giris > 0f) c.drawPath(dYol, boya)
        // Dama kareleri tek tek
        boya.color = SARI
        for (r in 0 until 8) {
            val k = ara(0.2f + r * 0.035f, 0.26f + r * 0.035f)
            if (k <= 0f) continue
            val x = 30f + 6f * (r % 2); val y = 30f + 6f * r
            val s = 6f * k
            c.drawRect(x + (6f - s) / 2, y + (6f - s) / 2, x + (6f + s) / 2, y + (6f + s) / 2, boya)
        }
        // Teker: hizli doner, yavaslar
        val tk = ara(0.08f, 0.85f)
        val aci = 900f * yavasla(tk)
        val tekerGiris = yavasla(ara(0.1f, 0.35f))
        c.save(); c.translate(55f, 54f); c.scale(tekerGiris, tekerGiris); c.rotate(aci)
        boya.color = SARI; c.drawCircle(0f, 0f, 16f, boya)
        boya.color = SIYAH; c.drawCircle(0f, 0f, 12.5f, boya)
        boya.color = SARI; c.drawCircle(0f, 0f, 11f, boya)
        cizgi.color = SIYAH; cizgi.strokeWidth = 1.6f
        for (i in 0 until 8) {
            val a = (i * Math.PI / 4).toFloat()
            c.drawLine(3f * cos(a), 3f * sin(a), 11f * cos(a), 11f * sin(a), cizgi)
        }
        boya.color = SIYAH; c.drawCircle(0f, 0f, 3.4f, boya)
        c.restore()
        c.restore()

        // DALTONCYCLES harf harf
        val yazi = "DALTONCYCLES"
        baslik.textSize = min(w * 0.095f, 40 * d)
        val ty = h * 0.42f + min(w, h) * 0.30f
        val genislik = baslik.measureText(yazi)
        var x = w / 2 - genislik / 2
        for ((i, ch) in yazi.withIndex()) {
            val s = ch.toString()
            val cw = baslik.measureText(s) + baslik.letterSpacing * baslik.textSize
            val k = yavasla(ara(0.42f + i * 0.025f, 0.56f + i * 0.025f))
            if (k > 0f) {
                baslik.alpha = (255 * k).toInt()
                c.drawText(s, x + cw / 2, ty + (1f - k) * 22 * d, baslik)
            }
            x += cw
        }
        baslik.alpha = 255
        // Altinda acilan sari cizgi + parlama
        val ck = yavasla(ara(0.72f, 0.9f))
        if (ck > 0f) {
            cizgi.color = SARI; cizgi.strokeWidth = 3 * d
            val yarim = genislik / 2 * ck
            c.drawLine(w / 2 - yarim, ty + 14 * d, w / 2 + yarim, ty + 14 * d, cizgi)
        }
        val alt = yavasla(ara(0.78f, 0.95f))
        if (alt > 0f) {
            imza.alpha = (200 * alt).toInt()
            c.drawText("GRUP İNTERKOM · CANLI KONVOY", w / 2, ty + 36 * d, imza)
            imza.alpha = 255
        }

        // Imza: bastan sona sabit
        val iy = h - 84 * d
        c.drawText("Developed by", w / 2, iy, imza)
        c.drawText("Mustafa Emre KARTAL", w / 2, iy + 20 * d, imzaAd)
    }
}
