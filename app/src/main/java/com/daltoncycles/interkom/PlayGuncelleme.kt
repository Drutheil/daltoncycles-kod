package com.daltoncycles.interkom

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import com.google.android.play.core.appupdate.AppUpdateManager
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.install.model.UpdateAvailability

/** Play surumu: yeni surum var mi diye Google Play'e sessizce sorar; varsa guncellemeyi ister. */
object PlayGuncelleme {
    /** Testte sahte yonetici konur; normalde null. */
    @Volatile var sahte: AppUpdateManager? = null

    fun bak(a: Activity, goster: () -> Boolean) {
        if (sahte == null && !a.resources.getBoolean(R.bool.play_surumu)) return
        try {
            (sahte ?: AppUpdateManagerFactory.create(a)).appUpdateInfo.addOnSuccessListener { bilgi ->
                if (bilgi.updateAvailability() != UpdateAvailability.UPDATE_AVAILABLE) return@addOnSuccessListener
                if (a.isFinishing || a.isDestroyed || !goster()) return@addOnSuccessListener
                AlertDialog.Builder(a)
                    .setTitle("Yeni sürüm var")
                    .setMessage("Lütfen uygulamayı güncelleyin.")
                    .setPositiveButton("Güncelle") { _, _ -> magaza(a) }
                    .setNegativeButton("Sonra", null)
                    .show()
            }
        } catch (e: Exception) {
            // Play yoksa ya da cevap vermiyorsa kullaniciya hicbir sey gosterme
        }
    }

    private fun magaza(a: Activity) {
        val paket = a.packageName
        try {
            a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$paket")).setPackage("com.android.vending"))
        } catch (e: Exception) {
            try { a.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$paket"))) } catch (e2: Exception) { }
        }
    }
}
