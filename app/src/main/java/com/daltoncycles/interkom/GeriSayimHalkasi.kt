package com.daltoncycles.interkom

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import kotlin.math.min

/** Kaza ekranindaki buyuk geri sayim halkasi: ortada kalan saniye, cevresinde azalan yay. */
class GeriSayimHalkasi(ctx: Context) : View(ctx) {
    var kalan = 0
    var toplam = 30
    /** Sayi yerine gosterilecek yazi (gonderildiyse "!" gibi). */
    var orta: String? = null
    private val d = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val kutu = RectF()

    fun ayarla(kalan: Int, toplam: Int, orta: String?) {
        this.kalan = kalan; this.toplam = maxOf(1, toplam); this.orta = orta
        contentDescription = orta ?: "$kalan saniye"
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val r = min(width, height) / 2f - 10 * d
        val cx = width / 2f
        val cy = height / 2f
        kutu.set(cx - r, cy - r, cx + r, cy + r)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 12 * d
        p.strokeCap = Paint.Cap.ROUND
        p.color = 0x40FFFFFF
        c.drawCircle(cx, cy, r, p)
        p.color = 0xFFFFFFFF.toInt()
        val oran = if (orta != null) 1f else kalan.toFloat() / toplam
        c.drawArc(kutu, -90f, 360f * oran, false, p)
        p.style = Paint.Style.FILL
        p.textAlign = Paint.Align.CENTER
        p.typeface = Typeface.DEFAULT_BOLD
        val o = orta
        if (o != null) {
            p.textSize = r * 0.8f
            c.drawText(o, cx, cy + p.textSize * 0.35f, p)
        } else {
            p.textSize = r * 0.9f
            c.drawText(kalan.toString(), cx, cy + p.textSize * 0.25f, p)
            p.textSize = 15 * d
            p.alpha = 210
            c.drawText("saniye", cx, cy + r * 0.55f, p)
            p.alpha = 255
        }
    }
}
