package com.daltoncycles.interkom

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView

/** Uygulama acilirken kisa animasyon: DALTONCYCLES yazisi, altindan motorlar gecer, sonra kaybolur. */
object Acilis {
    fun goster(a: Activity) {
        val d = a.resources.displayMetrics
        val genislik = d.widthPixels.toFloat()
        val dp = d.density
        val kok = FrameLayout(a).apply {
            setBackgroundColor(Color.parseColor("#0E0F14")); isClickable = true; tag = "acilis"
        }
        val yazi = TextView(a).apply {
            text = "DALTONCYCLES"; textSize = 34f; typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            setTextColor(Color.parseColor("#FFC82E")); letterSpacing = 0.12f; gravity = Gravity.CENTER; alpha = 0f
        }
        kok.addView(yazi, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER).apply { bottomMargin = (40 * dp).toInt() })
        // Altindan gecen motorlar (farkli hiz ve boyut)
        val motorlar = listOf(Triple(46f, 0L, 1700L), Triple(34f, 350L, 1500L), Triple(40f, 700L, 1600L)).mapIndexed { i, (boyut, gecikme, sure) ->
            TextView(a).apply { text = "🏍"; textSize = boyut; scaleX = -1f; translationX = -120 * dp }.also {
                kok.addView(it, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER).apply { topMargin = ((70 + i * 6) * dp).toInt() })
                it.animate().translationX(genislik / 2 + 80 * dp).setStartDelay(gecikme + 300).setDuration(sure).start()
                it.translationX = -genislik / 2 - 80 * dp
            }
        }
        (a.window.decorView as ViewGroup).addView(kok, ViewGroup.LayoutParams(-1, -1))
        yazi.animate().alpha(1f).setDuration(600).start()
        kok.postDelayed({
            kok.animate().alpha(0f).setDuration(350).withEndAction { (kok.parent as? ViewGroup)?.removeView(kok) }.start()
        }, 2600)
        motorlar.size
    }
}
