package com.daltoncycles.interkom

import android.content.Context
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject

/**
 * Sunucu tasinirsa telefonlar yeni adresi kendiliginden ogrensin:
 * guncel adres herkese acik depodaki sunucu.json dosyasinda durur.
 * Davetlerdeki eski adres yerine buradaki kullanilir.
 */
object Adres {
    const val KAYNAK = "https://raw.githubusercontent.com/Drutheil/daltoncycles-surum/main/sunucu.json"
    const val DUZENLE = "https://github.com/Drutheil/daltoncycles-surum/edit/main/sunucu.json"
    private const val ONBELLEK = "uzak_adres"
    private const val OTOMATIK = "adres_otomatik"

    fun gecerli(a: String?) = a != null && (a.startsWith("ws://") || a.startsWith("wss://")) && a.length > 8

    fun ayristir(json: String): String? = try {
        JSONObject(json).optString("adres").trim().takeIf { gecerli(it) }
    } catch (e: Exception) {
        null
    }

    private fun kayit(ctx: Context) = ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE)

    fun otomatikMi(ctx: Context) = kayit(ctx).getBoolean(OTOMATIK, true)

    fun otomatikAyarla(ctx: Context, acik: Boolean) = kayit(ctx).edit().putBoolean(OTOMATIK, acik).apply()

    fun onbellek(ctx: Context): String? = kayit(ctx).getString(ONBELLEK, null)?.takeIf { gecerli(it) }

    /** Baglanirken kullanilacak adres: otomatikse depodaki, yoksa davetteki. */
    fun etkin(ctx: Context, davettekiAdres: String): String =
        if (otomatikMi(ctx)) onbellek(ctx) ?: davettekiAdres else davettekiAdres

    /** Depodaki adresi indirir ve saklar. Arka planda cagrilmali. */
    fun yenile(ctx: Context): String? {
        if (!otomatikMi(ctx)) return null
        return try {
            val c = URL(KAYNAK + "?t=" + System.currentTimeMillis() / 60000).openConnection() as HttpURLConnection
            c.connectTimeout = 4000
            c.readTimeout = 4000
            val a = if (c.responseCode == 200) ayristir(c.inputStream.bufferedReader().readText()) else null
            c.disconnect()
            if (a != null) kayit(ctx).edit().putString(ONBELLEK, a).apply()
            a
        } catch (e: Exception) {
            null
        }
    }
}
