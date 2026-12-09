package com.daltoncycles.interkom

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Grup radari: arkadaslar, senin gidis yonune gore (yukari = onun). */
object Radarlama {
    data class Nokta2(val kimlik: String, val ad: String, val mesafe: Double, val aci: Double) {
        /** Gidis yonune gore onde mi (±90 derece). */
        val onde get() = kotlin.math.abs(aci) <= 90.0
    }

    /** yon null ise kuzey yukari. aci: -180..180, 0 = tam onde. */
    fun yerlestir(ben: Nokta, yon: Double?, digerleri: List<Triple<String, String, Nokta>>): List<Nokta2> =
        digerleri.map { (k, ad, n) ->
            val m = Rota.mesafe(ben, n)
            val a = if (m < 1) 0.0 else ((Yolda.yonAci(ben, n) - (yon ?: 0.0) + 540.0) % 360.0) - 180.0
            Nokta2(k, ad, m, a)
        }

    /** Halkalarin olcegi: en uzaktakini icine alan yuvarlak mesafe (metre). */
    fun olcek(enUzak: Double): Double {
        val adimlar = listOf(500.0, 1000.0, 2000.0, 5000.0, 10_000.0, 20_000.0, 50_000.0, 100_000.0)
        return adimlar.firstOrNull { it >= enUzak * 1.1 } ?: (Math.ceil(enUzak / 100_000.0) * 100_000.0)
    }
}

class GrupRadari(ctx: Context) : View(ctx) {
    var ben: Nokta? = null
    var yon: Double? = null
    var kisiler: List<Triple<String, String, Nokta>> = emptyList()
    var konusanlar: Set<String> = emptySet()

    private val d = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val renkler = intArrayOf(0xFF7FD1FF.toInt(), 0xFFB99BFF.toInt(), 0xFFFF9EB5.toInt(), 0xFF8BE3A8.toInt(), 0xFFFFB15C.toInt(), 0xFF9FB4FF.toInt())

    init { contentDescription = "Grup radarı" }

    fun yenile() {
        val b = ben
        contentDescription = if (b == null) "Grup radarı: konum bekleniyor" else
            "Grup radarı: " + Radarlama.yerlestir(b, yon, kisiler).joinToString(", ") { "${it.ad} ${Rota.mesafeMetni(it.mesafe)} ${if (it.onde) "önde" else "geride"}" }
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) / 2f - 34 * d
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.5f * d
        p.color = Color.parseColor("#262A38")
        for (i in 1..3) c.drawCircle(cx, cy, r * i / 3f, p)
        p.color = Color.parseColor("#1C1F2A")
        c.drawLine(cx, cy - r, cx, cy + r, p)
        c.drawLine(cx - r, cy, cx + r, cy, p)
        p.style = Paint.Style.FILL
        p.typeface = Typeface.DEFAULT_BOLD
        p.textAlign = Paint.Align.CENTER
        p.textSize = 11 * d
        p.color = Color.parseColor("#5A6075")
        c.drawText(if (yon != null) "ÖN" else "K", cx, cy - r - 10 * d, p)
        val b = ben
        val liste = if (b != null) Radarlama.yerlestir(b, yon, kisiler) else emptyList()
        val olcek = Radarlama.olcek(liste.maxOfOrNull { it.mesafe } ?: 1000.0)
        p.textAlign = Paint.Align.LEFT
        p.textSize = 10 * d
        for (i in 1..3) c.drawText(Rota.mesafeMetni(olcek * i / 3), cx + 4 * d, cy - r * i / 3f + 12 * d, p)
        // ben
        p.color = 0x33FFC93C
        c.drawCircle(cx, cy, 12 * d, p)
        p.color = 0xFFFFC93C.toInt()
        c.drawCircle(cx, cy, 6 * d, p)
        if (b == null) {
            p.textAlign = Paint.Align.CENTER
            p.textSize = 13 * d
            p.color = Color.parseColor("#8A8FA3")
            c.drawText("Konum bekleniyor…", cx, cy + 40 * d, p)
            return
        }
        liste.forEachIndexed { i, n ->
            val oran = min(1.0, n.mesafe / olcek).toFloat()
            val a = Math.toRadians(n.aci)
            val x = cx + (r * oran * sin(a)).toFloat()
            val y = cy - (r * oran * cos(a)).toFloat()
            if (n.kimlik in konusanlar) {
                p.color = 0x553DDC84
                c.drawCircle(x, y, 22 * d, p)
            }
            p.color = renkler[i % renkler.size]
            c.drawCircle(x, y, 15 * d, p)
            p.color = Color.parseColor("#0E0F14")
            p.textAlign = Paint.Align.CENTER
            p.textSize = 14 * d
            c.drawText(n.ad.take(1).uppercase(), x, y + 5 * d, p)
            // Yazi merkezden uzaga dussun: ustteki isaretin yazisi ustte, alttakinin altta
            val yukari = y < cy
            val ad1 = if (yukari) y - 33 * d else y + 30 * d
            p.color = Color.parseColor("#F5F5F7")
            p.textSize = 11 * d
            c.drawText(n.ad.take(12), x, max(ad1, 11 * d), p)
            p.color = Color.parseColor("#8A8FA3")
            p.textSize = 10 * d
            c.drawText(Rota.mesafeMetni(n.mesafe) + if (yon != null) (if (n.onde) " önde" else " geride") else "", x, max(ad1, 11 * d) + 13 * d, p)
        }
    }
}
