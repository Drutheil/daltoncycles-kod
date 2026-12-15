package com.daltoncycles.interkom

import android.os.Build
import android.view.View
import android.view.WindowInsets

/** Hedef surum 36'da ekran durum ve gezinme cubuklarinin altina uzanir; icerigi bu cubuklarin disina iter. */
fun View.sistemBosluguVer() {
    val a = paddingLeft; val u = paddingTop; val s = paddingRight; val b = paddingBottom
    setOnApplyWindowInsetsListener { v, i ->
        val l: Int; val t: Int; val r: Int; val d: Int
        if (Build.VERSION.SDK_INT >= 30) {
            val x = i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            l = x.left; t = x.top; r = x.right; d = x.bottom
        } else {
            @Suppress("DEPRECATION") run { l = i.systemWindowInsetLeft; t = i.systemWindowInsetTop; r = i.systemWindowInsetRight; d = i.systemWindowInsetBottom }
        }
        v.setPadding(a + l, u + t, s + r, b + d)
        i
    }
    requestApplyInsets()
}
