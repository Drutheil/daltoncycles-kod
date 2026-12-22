package com.daltoncycles.interkom

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.roundToInt

/** Konvoy seridinin hesabi: kim onde, kim arkada. Ag ve cizim yok, test edilebilir. */
object Konvoy {
    /** yer: -1 (en arkada) .. 1 (en onde), 0 = sen */
    data class Kisi2(val kimlik: String, val ad: String, val metre: Double, val onde: Boolean, val yer: Float)

    fun yerlestir(ben: Nokta, yon: Double?, digerleri: List<Triple<String, String, Nokta>>): List<Kisi2> {
        val l = Radarlama.yerlestir(ben, yon, digerleri).sortedBy { it.mesafe }.take(6)
        val enUzak = max(500.0, l.maxOfOrNull { it.mesafe } ?: 0.0)
        return l.map {
            // Yakindakiler birbirinden ayrilsin diye logaritmik
            val o = (ln(1 + it.mesafe / 60) / ln(1 + enUzak / 60)).toFloat().coerceIn(0f, 1f)
            Kisi2(it.kimlik, it.ad, it.mesafe, it.onde, if (it.onde) o else -o)
        }.sortedBy { it.yer }
    }

    /** Daireler ust uste binmesin: merkeze (0) ve birbirine en az aralik kadar uzak dursun. */
    fun arala(yerler: List<Float>, aralik: Float): List<Float> {
        val sag = yerler.filter { it >= 0 }.toMutableList()
        val sol = yerler.filter { it < 0 }.map { -it }.reversed().toMutableList()
        fun it2(l: MutableList<Float>) {
            var en = 0f
            for (i in l.indices) { l[i] = max(l[i], en + aralik); en = l[i] }
            // Uca tasarsa geriye dogru sikistir
            var son = 1f
            for (i in l.indices.reversed()) { if (l[i] > son) l[i] = son; son = l[i] - aralik }
        }
        it2(sag); it2(sol)
        return sol.reversed().map { -it } + sag
    }
}

/** Haritanin ustundeki bizim cizimlerimiz. Dokunma almaz; sadece canlandirma varken sik cizilir. */
class AracKatmani(ctx: Context) : View(ctx) {
    var alan: Rect? = null
        set(v) { field = v; postInvalidate() }
    var ben: Nokta? = null
    var yon: Double? = null
    var konumlar: (Set<String>) -> List<Pair<Float, Float>> = { emptyList() }

    private val d = ctx.resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val kalin = Typeface.create("sans-serif-medium", Typeface.BOLD)
    private val SARI = Color.parseColor("#FFC93C")
    private val KOYU = Color.parseColor("#0E0F14")
    private val PANEL = Color.parseColor("#E60E0F14")
    private val YESIL = Color.parseColor("#3DDC84")
    private val KIRMIZI = Color.parseColor("#E5322D")
    private val SOLUK = Color.parseColor("#A2A7B8")
    private val renkler = intArrayOf(0xFF5BC0EB.toInt(), 0xFFB99BFF.toInt(), 0xFFFF9EB5.toInt(), 0xFF8BE3A8.toInt(), 0xFFFFB15C.toInt(), 0xFF9FB4FF.toInt())

    private val acilisBasi = System.currentTimeMillis()
    private var acilisSonu = 0L
    fun acilisBitti() {
        // Logo en az 1,6 sn gorunsun
        if (acilisSonu == 0L) { acilisSonu = max(System.currentTimeMillis(), acilisBasi + 1600); invalidate() }
    }

    private fun konvoy(): List<Konvoy.Kisi2> {
        val b = ben ?: return emptyList()
        val simdi = System.currentTimeMillis()
        return Konvoy.yerlestir(b, yon, SesServisi.konumlar.value.filter { simdi - it.value.zaman < 3 * 60_000 }
            .map { Triple(it.key, it.value.ad, it.value.nokta) })
    }

    fun seritBoyu(): Int = if (ben != null && SesServisi.konumlar.value.isNotEmpty()) (78 * d).toInt() else 0

    fun yenile() = invalidate()

    override fun onDraw(c: Canvas) {
        val t = System.currentTimeMillis()
        val a = RectF(alan?.takeIf { it.width() > 60 * d && it.height() > 60 * d } ?: Rect(0, 0, width, height)).apply { inset(10 * d, 10 * d) }
        var canli = nabiz(c, t)
        val serit = konvoyCiz(c, a)
        hizCiz(c, a, serit)
        canli = seritMesaj(c, a, t) || canli
        canli = acilis(c, t) || canli
        // Canlandirma varken saniyede ~20 kare, yoksa harita dongusu saniyede bir cizer
        if (canli) postInvalidateDelayed(50)
    }

    /** Konusanin isaretinden yayilan yesil halkalar. */
    private fun nabiz(c: Canvas, t: Long): Boolean {
        val kimler = SesServisi.durum.value.kisiler.filter { it.konusuyor && !it.ben }.map { it.kimlik }.toSet()
        if (kimler.isEmpty()) return false
        p.style = Paint.Style.STROKE; p.strokeWidth = 3 * d
        for ((x, y) in konumlar(kimler)) for (i in 0..1) {
            val f = ((t % 1400) / 1400f + i * 0.5f) % 1f
            p.color = YESIL; p.alpha = ((1 - f) * 230).toInt()
            c.drawCircle(x, y, (16 + 34 * f) * d, p)
        }
        p.style = Paint.Style.FILL; p.alpha = 255
        return true
    }

    /** Geride <- SEN -> onde. Donen deger: seridin ust kenari. */
    private fun konvoyCiz(c: Canvas, a: RectF): Float {
        val l = konvoy()
        if (l.isEmpty() || a.width() < 220 * d || a.height() < 150 * d) return a.bottom
        val boy = 66 * d
        val en = minOf(a.width(), 460 * d)
        val k = RectF(a.centerX() - en / 2, a.bottom - boy, a.centerX() + en / 2, a.bottom)
        p.color = PANEL; c.drawRoundRect(k, 18 * d, 18 * d, p)
        val r = 13 * d
        val y = k.top + 25 * d
        val yari = en / 2 - r - 26 * d
        p.color = Color.parseColor("#3A3F50"); p.strokeWidth = 3 * d
        c.drawLine(k.left + 14 * d, y, k.right - 14 * d, y, p)
        // Gidis yonu oku
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND
        val ox = k.right - 9 * d
        c.drawLine(ox - 6 * d, y - 6 * d, ox, y, p); c.drawLine(ox - 6 * d, y + 6 * d, ox, y, p)
        p.style = Paint.Style.FILL
        val kisiler = SesServisi.durum.value.kisiler
        val rota = SesServisi.rota.value
        val yerler = Konvoy.arala(l.map { it.yer }, (2 * r + 16 * d) / yari)
        p.textAlign = Paint.Align.CENTER; p.typeface = kalin
        l.forEachIndexed { i, o ->
            val x = k.centerX() + yerler[i] * yari
            val kaptan = rota != null && (o.kimlik == rota.lider || o.ad == rota.liderAd)
            val konusuyor = kisiler.any { it.kimlik == o.kimlik && it.konusuyor }
            p.color = if (SesServisi.acil.value.containsKey(o.kimlik)) KIRMIZI else if (konusuyor) YESIL else if (kaptan) SARI else renkler[abs(o.ad.hashCode()) % renkler.size]
            c.drawCircle(x, y, if (konusuyor) r * 1.18f else r, p)
            p.color = KOYU; p.textSize = 14 * d
            c.drawText(o.ad.take(1).uppercase(java.util.Locale("tr")), x, y + 5 * d, p)
            p.color = if (o.metre > 1500) Color.parseColor("#FFB15C") else SOLUK; p.textSize = 12 * d
            c.drawText(Rota.mesafeMetni(o.metre), x, y + r + 17 * d, p)
        }
        // Sen: beyaz ok
        val s = android.graphics.Path().apply { moveTo(k.centerX() + r, y); lineTo(k.centerX() - r * .8f, y - r * .8f); lineTo(k.centerX() - r * .35f, y); lineTo(k.centerX() - r * .8f, y + r * .8f); close() }
        p.color = Color.WHITE; c.drawPath(s, p)
        p.textSize = 12 * d; c.drawText("sen", k.centerX(), y + r + 17 * d, p)
        return k.top - 8 * d
    }

    /** Hizin ve yolun siniri; asinca kirmiziya doner. */
    private fun hizCiz(c: Canvas, a: RectF, alt: Float) {
        val h = KonumTakip.hizKmh?.takeIf { System.currentTimeMillis() - KonumTakip.hizZamani < 5000 } ?: return
        if (a.height() < 120 * d) return
        val sinir = YolIzleyici.hizSiniri.value
        val asti = sinir != null && h >= sinir * 1.1f + 3
        val y0 = alt - 24 * d // altinda Google yazisi var, kapatma
        val k = RectF(a.left, y0 - 62 * d, a.left + 70 * d, y0)
        p.color = if (asti) KIRMIZI else PANEL; c.drawRoundRect(k, 16 * d, 16 * d, p)
        p.color = Color.WHITE; p.typeface = kalin; p.textAlign = Paint.Align.CENTER; p.textSize = 29 * d
        c.drawText("${h.roundToInt()}", k.centerX(), k.top + 35 * d, p)
        p.textSize = 12 * d; p.color = if (asti) Color.WHITE else SOLUK
        c.drawText("km/s", k.centerX(), k.top + 52 * d, p)
        if (sinir != null) {
            val x = k.right + 32 * d
            p.color = Color.WHITE; c.drawCircle(x, k.centerY(), 25 * d, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 5 * d; p.color = KIRMIZI; c.drawCircle(x, k.centerY(), 22 * d, p)
            p.style = Paint.Style.FILL; p.color = KOYU; p.textSize = 19 * d
            c.drawText("$sinir", x, k.centerY() + 7 * d, p)
        }
    }

    /** Gelen hazir mesaj sari seritle, rota baslangici damali bayrakla ustten iner. */
    private fun seritMesaj(c: Canvas, a: RectF, t: Long): Boolean {
        val b = SesServisi.baslaMesaji.value?.takeIf { t - it.zaman < 8000 }
        val m = SesServisi.gelenMesaj.value?.takeIf { t - it.zaman < 7000 }
        val (baslik, metin, zaman) = when {
            b != null -> Triple("Kazasız sürüşler!", b.rota + " başladı", b.zaman)
            m != null -> Triple(m.ad, m.metin, m.zaman)
            else -> return false
        }
        val sure = if (b != null) 8000 else 7000
        val g = t - zaman
        val f = minOf(1f, g / 280f, (sure - g) / 280f).coerceAtLeast(0f)
        p.typeface = kalin; p.textAlign = Paint.Align.LEFT; p.textSize = 23 * d
        val damali = if (b != null) 44 * d else 0f
        val enCok = a.width() - 36 * d - damali
        var yazi = metin
        while (p.measureText(yazi) > enCok && yazi.length > 4) yazi = yazi.dropLast(2) + "…"
        val en = max(p.measureText(yazi), 120 * d) + 36 * d + damali
        val boy = 66 * d
        val ust = a.top - (boy + a.top) * (1 - f)
        val k = RectF(a.centerX() - en / 2, ust, a.centerX() + en / 2, ust + boy)
        p.color = SARI; c.drawRoundRect(k, 18 * d, 18 * d, p)
        if (b != null) {
            val kare = 11 * d
            c.save()
            c.clipPath(android.graphics.Path().apply { addRoundRect(k, 18 * d, 18 * d, android.graphics.Path.Direction.CW) })
            for (i in 0..3) for (j in 0..5) {
                p.color = if ((i + j) % 2 == 0) KOYU else Color.WHITE
                c.drawRect(k.left + i * kare, k.top + j * kare, k.left + (i + 1) * kare, k.top + (j + 1) * kare, p)
            }
            c.restore()
        }
        val x = k.left + 18 * d + damali
        p.color = Color.parseColor("#7A5A00"); p.textSize = 14 * d; c.drawText(baslik, x, k.top + 23 * d, p)
        p.color = KOYU; p.textSize = 23 * d; c.drawText(yazi, x, k.top + 50 * d, p)
        return true
    }

    /** Acilis: donen dama halkasi, D, isim ve imza. Harita yuklenince soluklasir. */
    private fun acilis(c: Canvas, t: Long): Boolean {
        val gor = if (acilisSonu == 0L || t < acilisSonu) 1f else 1f - (t - acilisSonu) / 450f
        if (gor <= 0f) return false
        val al = (gor * 255).toInt()
        val yer = alan?.let { RectF(it) } ?: RectF(0f, 0f, width.toFloat(), height.toFloat())
        val x = yer.centerX()
        val y = yer.centerY() - 26 * d
        p.color = KOYU; p.alpha = al; c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
        val g = (t - acilisBasi).coerceAtLeast(0)
        val yay = minOf(1f, g / 500f).let { 1 - (1 - it) * (1 - it) }
        val r = 44 * d * (0.7f + 0.3f * yay)
        val halka = RectF(x - r - 13 * d, y - r - 13 * d, x + r + 13 * d, y + r + 13 * d)
        p.style = Paint.Style.STROKE; p.strokeWidth = 8 * d; p.strokeCap = Paint.Cap.BUTT
        for (i in 0 until 16) {
            p.color = if (i % 2 == 0) Color.WHITE else Color.parseColor("#2C3042"); p.alpha = al
            c.drawArc(halka, (g * 0.14f) % 360 + i * 22.5f, 22.5f, false, p)
        }
        p.style = Paint.Style.FILL
        p.color = SARI; p.alpha = al; c.drawCircle(x, y, r, p)
        p.typeface = Typeface.create("sans-serif-black", Typeface.BOLD); p.textAlign = Paint.Align.CENTER
        p.color = KOYU; p.alpha = al; p.textSize = 54 * d; c.drawText("D", x, y + 19 * d, p)
        p.color = Color.WHITE; p.alpha = al; p.textSize = 23 * d; p.letterSpacing = 0.12f
        c.drawText("DALTONCYCLES", x, y + r + 48 * d, p)
        p.letterSpacing = 0f; p.typeface = kalin; p.color = SOLUK; p.alpha = al; p.textSize = 12 * d
        c.drawText("Developed by Mustafa Emre KARTAL", x, y + r + 68 * d, p)
        p.alpha = 255
        return true
    }
}
