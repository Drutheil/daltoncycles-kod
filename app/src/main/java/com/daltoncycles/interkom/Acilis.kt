package com.daltoncycles.interkom

import android.animation.ValueAnimator
import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import kotlin.math.sin

/** Uygulama acilirken kisa animasyon: resim yavasca yaklasir, motor titremesi, yazinin ustunden isik gecer, sonra kaybolur. */
object Acilis {
    private const val SURE = 3400L

    fun goster(a: Activity) {
        val d = a.resources.displayMetrics
        val w = d.widthPixels.toFloat()
        val h = d.heightPixels.toFloat()
        val kok = FrameLayout(a).apply { setBackgroundColor(Color.BLACK); isClickable = true; tag = "acilis" }
        val resim = ImageView(a).apply {
            setImageResource(R.drawable.acilis); scaleType = ImageView.ScaleType.CENTER_CROP
            scaleX = 1.0f; scaleY = 1.0f; alpha = 0f
        }
        kok.addView(resim, FrameLayout.LayoutParams(-1, -1))

        // Yazinin ustunden gecen parlak serit (egik)
        val serit = View(a).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.TRANSPARENT, Color.argb(120, 255, 255, 255), Color.TRANSPARENT),
            )
            rotation = 18f; alpha = 0f
        }
        kok.addView(serit, FrameLayout.LayoutParams((w * 0.35f).toInt(), (h * 1.4f).toInt()).apply { topMargin = (-h * 0.2f).toInt() })
        serit.translationX = -w * 0.6f

        (a.window.decorView as ViewGroup).addView(kok, ViewGroup.LayoutParams(-1, -1))

        val kapat = {
            kok.animate().cancel()
            kok.animate().alpha(0f).setDuration(350).withEndAction { (kok.parent as? ViewGroup)?.removeView(kok) }.start()
        }
        kok.setOnClickListener { kapat() }

        resim.animate().alpha(1f).setDuration(450).start()
        // Yavas yaklasma + motor titremesi
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = SURE; interpolator = DecelerateInterpolator(1.2f)
            addUpdateListener {
                val t = it.animatedValue as Float
                val s = 1f + 0.14f * t
                resim.scaleX = s; resim.scaleY = s
                val titre = (1f - t) * 3f * d.density
                resim.translationX = sin(t * 90f) * titre
                resim.translationY = sin(t * 71f + 1f) * titre
            }
            start()
        }
        // Isik seridi: yazi belirdikten sonra soldan saga
        serit.animate().alpha(1f).translationX(w * 1.1f).setStartDelay(900).setDuration(1100).start()

        kok.postDelayed({ if (kok.parent != null) kapat() }, SURE)
    }
}
