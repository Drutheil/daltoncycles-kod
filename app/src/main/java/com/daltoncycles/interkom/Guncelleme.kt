package com.daltoncycles.interkom

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

/**
 * Uygulama ici guncelleme. Herkese acik bir GitHub deposundaki son surumu kontrol eder.
 * Surum aciklamasinda "kod=NUMARA" yazar, dosya adi daltoncycles.apk olur.
 */
object Guncelleme {
    const val ADRES = "https://api.github.com/repos/Drutheil/daltoncycles-surum/releases/latest"

    data class Yeni(val kod: Int, val surum: String, val apk: String)

    fun ayristir(json: String): Yeni? = try {
        val j = JSONObject(json)
        val kod = Regex("kod=(\\d+)").find(j.optString("body"))?.groupValues?.get(1)?.toInt()
        var apk: String? = null
        val dosyalar = j.optJSONArray("assets")
        for (i in 0 until (dosyalar?.length() ?: 0)) {
            val d = dosyalar!!.getJSONObject(i)
            if (d.optString("name") == "daltoncycles.apk") apk = d.optString("browser_download_url")
        }
        if (kod != null && apk != null) Yeni(kod, j.optString("tag_name").removePrefix("v"), apk) else null
    } catch (e: Exception) {
        null
    }

    /** Arka planda cagrilmali. Yeni surum varsa dondurur, yoksa ya da ag yoksa null. */
    fun kontrol(suankiKod: Int, adres: String = ADRES): Yeni? = try {
        val c = URL(adres).openConnection() as HttpURLConnection
        c.connectTimeout = 8000
        c.readTimeout = 8000
        c.setRequestProperty("Accept", "application/vnd.github+json")
        val yeni = if (c.responseCode == 200) ayristir(c.inputStream.bufferedReader().readText()) else null
        c.disconnect()
        yeni?.takeIf { it.kod > suankiKod }
    } catch (e: Exception) {
        null
    }

    fun indir(ctx: Context, yeni: Yeni, ilerleme: (Int) -> Unit): File {
        val klasor = File(ctx.cacheDir, "guncelleme").apply { mkdirs() }
        val dosya = File(klasor, "daltoncycles.apk")
        val c = URL(yeni.apk).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 30000
        c.instanceFollowRedirects = true
        val toplam = c.contentLength.toLong()
        c.inputStream.use { girdi ->
            dosya.outputStream().use { cikti ->
                val tampon = ByteArray(64 * 1024)
                var okunan = 0L
                while (true) {
                    val n = girdi.read(tampon)
                    if (n < 0) break
                    cikti.write(tampon, 0, n)
                    okunan += n
                    if (toplam > 0) ilerleme((okunan * 100 / toplam).toInt())
                }
            }
        }
        c.disconnect()
        return dosya
    }

    /** Kurulum ekranini acar. Izin yoksa once izin ekranini acar ve false dondurur. */
    fun kur(ctx: Context, dosya: File): Boolean {
        if (!ctx.packageManager.canRequestPackageInstalls()) {
            ctx.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            return false
        }
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.dosya", dosya)
        ctx.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        return true
    }
}
