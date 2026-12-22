package com.daltoncycles.interkom

import java.net.HttpURLConnection
import java.net.URL

/**
 * Tek kullanimlik davet kodunu sunucuda (aile servisi, /davet) kisiye ozel kalici jetonla degistirir.
 * Sunucu kodu bir kez kabul eder; ikinci kullanimda 409 doner.
 */
object DavetTakas {
    data class Sonuc(val jeton: String?, val hata: String?)

    fun takas(taban: String?, davet: String): Sonuc {
        if (taban == null) return Sonuc(null, "Sunucu adresi okunamadı")
        if (Jeton.bitis(davet) in 1 until System.currentTimeMillis() / 1000) {
            return Sonuc(null, "Davet kodunun süresi dolmuş (12 saat). Yöneticiden yeni kod iste.")
        }
        return try {
            val c = URL("$taban/davet").openConnection() as HttpURLConnection
            c.requestMethod = "POST"
            c.connectTimeout = 10_000
            c.readTimeout = 10_000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(org.json.JSONObject().put("jeton", davet).toString().toByteArray()) }
            val kod = c.responseCode
            val govde = (if (kod in 200..299) c.inputStream else c.errorStream)?.readBytes()?.toString(Charsets.UTF_8).orEmpty()
            c.disconnect()
            when (kod) {
                200 -> Sonuc(org.json.JSONObject(govde).optString("jeton").ifEmpty { null }, "Sunucu cevabı bozuk")
                409 -> Sonuc(null, "Bu davet kodu daha önce kullanılmış. Yöneticiden yeni kod iste.")
                410 -> Sonuc(null, "Davet kodunun süresi dolmuş (12 saat). Yöneticiden yeni kod iste.")
                404 -> Sonuc(null, "Sunucu güncel değil. Yönetici Sunucu.bat'ta 2'yi çalıştırmalı.")
                else -> Sonuc(null, "Davet kodu geçersiz")
            }
        } catch (e: Exception) {
            Sonuc(null, "Sunucuya ulaşılamadı, internetini kontrol et")
        }
    }

    /** Kalici uye jetonunu ayni kisi icin baska odanin jetonuyla degistirir (sunucu /oda). null: sunucu vermedi. Internet yoksa hata atar (tekrar denensin). */
    @Throws(java.io.IOException::class)
    fun odaJetonu(taban: String?, jeton: String, oda: String): String? {
        if (taban == null) return null
        return try {
            val c = URL("$taban/oda").openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.connectTimeout = 10_000; c.readTimeout = 10_000; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(org.json.JSONObject().put("jeton", jeton).put("oda", oda).toString().toByteArray()) }
            val kod = c.responseCode
            val m = (if (kod in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty()
            c.disconnect()
            if (kod >= 500) throw java.io.IOException("sunucu $kod")
            if (kod in 200..299) org.json.JSONObject(m).optString("jeton").ifEmpty { null } else null
        } catch (e: java.io.IOException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }
}
