package com.daltoncycles.interkom

import android.content.Context
import android.util.Log
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONArray
import org.json.JSONObject

/** Google Places (New): yazarken oneriler, secilen yerin konumu, yakindaki benzinlik/kafe/yemek. Arka planda cagrilmali. */
object GoogleYer {
    data class Oneri(val placeId: String, val ad: String, val adres: String, val metre: Int?)

    private fun istek(ctx: Context, adres: String, govde: JSONObject?, alanlar: String?): JSONObject? {
        val k = Navigasyon.anahtar(ctx) ?: return null
        return try {
            val c = URL(adres).openConnection() as HttpURLConnection
            c.connectTimeout = 8000; c.readTimeout = 10000
            c.setRequestProperty("X-Goog-Api-Key", k)
            c.setRequestProperty("X-Android-Package", ctx.packageName)
            alanlar?.let { c.setRequestProperty("X-Goog-FieldMask", it) }
            if (govde != null) {
                c.requestMethod = "POST"; c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json")
                c.outputStream.use { it.write(govde.toString().toByteArray()) }
            }
            val kod = c.responseCode
            val m = (if (kod in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty()
            c.disconnect()
            if (kod !in 200..299) { Log.w("Daltoncycles", "places $kod: ${m.take(300)}"); null } else JSONObject(m)
        } catch (e: Exception) {
            Log.w("Daltoncycles", "places hata: $e"); null
        }
    }

    private fun daire(ben: Nokta, yaricap: Double) = JSONObject().put("circle", JSONObject()
        .put("center", JSONObject().put("latitude", ben.lat).put("longitude", ben.lon)).put("radius", yaricap))

    /** null: Google'a ulasilamadi (yedege gec). */
    fun oneriler(ctx: Context, q: String, ben: Nokta?, oturum: String): List<Oneri>? {
        val g = JSONObject().put("input", q).put("languageCode", "tr").put("regionCode", "tr")
            .put("includedRegionCodes", JSONArray().put("tr")).put("sessionToken", oturum)
        if (ben != null) {
            g.put("locationBias", daire(ben, 50000.0))
            g.put("origin", JSONObject().put("latitude", ben.lat).put("longitude", ben.lon))
        }
        val j = istek(ctx, "https://places.googleapis.com/v1/places:autocomplete", g, null) ?: return null
        val l = j.optJSONArray("suggestions") ?: return emptyList()
        return (0 until l.length()).mapNotNull { l.getJSONObject(it).optJSONObject("placePrediction") }.map { p ->
            val sf = p.optJSONObject("structuredFormat")
            Oneri(
                p.optString("placeId"),
                sf?.optJSONObject("mainText")?.optString("text") ?: p.optJSONObject("text")?.optString("text").orEmpty(),
                sf?.optJSONObject("secondaryText")?.optString("text").orEmpty(),
                if (p.has("distanceMeters")) p.optInt("distanceMeters") else null,
            )
        }.filter { it.placeId.isNotEmpty() }
    }

    fun konum(ctx: Context, o: Oneri, oturum: String): Yol.Yer2? {
        val j = istek(ctx, "https://places.googleapis.com/v1/places/${o.placeId}?languageCode=tr&sessionToken=$oturum", null, "location,formattedAddress") ?: return null
        val l = j.optJSONObject("location") ?: return null
        return Yol.Yer2(o.ad, j.optString("formattedAddress").ifBlank { o.adres }, Nokta(l.getDouble("latitude"), l.getDouble("longitude")))
    }

    /** tip: gas_station, cafe, restaurant */
    fun yakinda(ctx: Context, tip: String, ben: Nokta): List<Yol.Yer2>? {
        val g = JSONObject().put("includedTypes", JSONArray().put(tip)).put("maxResultCount", 12)
            .put("rankPreference", "DISTANCE").put("languageCode", "tr")
            .put("locationRestriction", daire(ben, 10000.0))
        val j = istek(ctx, "https://places.googleapis.com/v1/places:searchNearby", g, "places.displayName,places.formattedAddress,places.location") ?: return null
        val l = j.optJSONArray("places") ?: return emptyList()
        return (0 until l.length()).map { l.getJSONObject(it) }.mapNotNull { p ->
            val loc = p.optJSONObject("location") ?: return@mapNotNull null
            Yol.Yer2(p.optJSONObject("displayName")?.optString("text").orEmpty(), p.optString("formattedAddress").split(",").take(2).joinToString(","),
                Nokta(loc.getDouble("latitude"), loc.getDouble("longitude")))
        }
    }
}
