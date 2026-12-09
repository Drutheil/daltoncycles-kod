package com.daltoncycles.interkom

import java.net.HttpURLConnection
import java.net.URL

/** Yonetici islemleri: LiveKit sunucusunun oda servisine (Twirp) istek atar. */
object Yonetim {
    fun httpAdres(sunucu: String) = sunucu.trim().trimEnd('/')
        .replaceFirst(Regex("^wss://"), "https://")
        .replaceFirst(Regex("^ws://"), "http://")

    private fun yazi(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    /** Basariliysa null, degilse hata metni. Arka planda cagrilmali. */
    private fun istek(sunucu: String, jeton: String, islem: String, govde: String): String? = try {
        val c = URL("${httpAdres(sunucu)}/twirp/livekit.RoomService/$islem").openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.connectTimeout = 8000
        c.readTimeout = 8000
        c.doOutput = true
        c.setRequestProperty("Authorization", "Bearer $jeton")
        c.setRequestProperty("Content-Type", "application/json")
        c.outputStream.use { it.write(govde.toByteArray()) }
        val kod = c.responseCode
        val cevap = (if (kod in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty()
        c.disconnect()
        if (kod in 200..299) null else "HTTP $kod $cevap"
    } catch (e: Exception) {
        e.toString()
    }

    /** Sunucu acik mi? LiveKit ana adresi "OK" doner. Arka planda cagrilmali. */
    fun ulasilabilir(sunucu: String): Boolean = try {
        val c = URL(httpAdres(sunucu) + "/").openConnection() as HttpURLConnection
        c.connectTimeout = 4000
        c.readTimeout = 4000
        val kod = c.responseCode
        c.disconnect()
        kod in 200..499
    } catch (e: Exception) {
        false
    }

    /** Odadaki kisi sayisi (yonetici jetonu gerekir). Olmazsa null. */
    fun kisiSayisi(sunucu: String, jeton: String): Int? = try {
        val c = URL("${httpAdres(sunucu)}/twirp/livekit.RoomService/ListParticipants").openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.connectTimeout = 4000
        c.readTimeout = 4000
        c.doOutput = true
        c.setRequestProperty("Authorization", "Bearer $jeton")
        c.setRequestProperty("Content-Type", "application/json")
        c.outputStream.use { it.write("""{"room":"${Jeton.ODA}"}""".toByteArray()) }
        val kod = c.responseCode
        val cevap = if (kod in 200..299) c.inputStream.bufferedReader().readText() else ""
        c.disconnect()
        when {
            kod in 200..299 -> sayac(cevap)
            kod == 404 -> 0
            else -> null
        }
    } catch (e: Exception) {
        null
    }

    fun sayac(json: String) = Regex("\"identity\"\\s*:").findAll(json).count()

    /** Odayi siler: herkes cikar, oda temiz baslar. */
    fun odayiSifirla(sunucu: String, jeton: String) =
        istek(sunucu, jeton, "DeleteRoom", """{"room":"${Jeton.ODA}"}""")

    /** Oda bilgisini yazar (rota burada durur, sonradan katilan da gorur). */
    fun odaBilgisi(sunucu: String, jeton: String, bilgi: String) = istek(
        sunucu, jeton, "UpdateRoomMetadata",
        org.json.JSONObject().put("room", Jeton.ODA).put("metadata", bilgi).toString(),
    )

    fun cikar(sunucu: String, jeton: String, kimlik: String) =
        istek(sunucu, jeton, "RemoveParticipant", """{"room":"${Jeton.ODA}","identity":${yazi(kimlik)}}""")

    fun sustur(sunucu: String, jeton: String, kimlik: String, izSid: String) = istek(
        sunucu, jeton, "MutePublishedTrack",
        """{"room":"${Jeton.ODA}","identity":${yazi(kimlik)},"track_sid":${yazi(izSid)},"muted":true}""",
    )
}
