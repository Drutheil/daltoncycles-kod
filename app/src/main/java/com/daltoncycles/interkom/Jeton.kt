package com.daltoncycles.interkom

import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** LiveKit giris jetonu (HS256 JWT). */
object Jeton {
    const val ANA_ODA = "daltoncycles"
    /** Su an kullanilan oda: yonetici sectigi oda, uye ise jetonundaki oda. */
    @Volatile var ODA = ANA_ODA
    const val YONETICI = "yonetici"
    const val YETKILI = "yetkili"

    private fun b64(b: ByteArray) = Base64.getUrlEncoder().withoutPadding().encodeToString(b)

    private fun json(s: String) = buildString {
        append('"')
        for (c in s) when {
            c == '"' || c == '\\' -> append('\\').append(c)
            c < ' ' -> append("\\u%04x".format(c.code))
            else -> append(c)
        }
        append('"')
    }

    fun uret(
        anahtar: String,
        gizli: String,
        kimlik: String,
        ad: String,
        simdi: Long,
        sure: Long = 86400,
        rol: String = "",
        davet: Boolean = false,
        oda: String = ODA,
    ): String {
        val bas = """{"alg":"HS256","typ":"JWT"}"""
        val yetki = when (rol) {
            YONETICI -> ""","roomAdmin":true,"roomCreate":true,"roomList":true"""
            "" -> ""
            else -> ""","roomAdmin":true"""
        }
        val ek = if (rol.isNotEmpty()) ""","metadata":${json(rol)}""" else ""
        // Davet jetonu odaya giremez (roomJoin=false); sadece sunucuda bir kez kalici jetonla degistirilir.
        val govde = """{"iss":${json(anahtar)},"sub":${json(kimlik)},"name":${json(ad)}$ek,""" +
            """"nbf":${simdi - 600},"exp":${simdi + sure},""" + (if (davet) """"davet":1,""" else "") +
            """"video":{"roomJoin":${!davet},"room":"$oda","canPublish":true,"canSubscribe":true,"canPublishData":true$yetki}}"""
        val veri = b64(bas.toByteArray()) + "." + b64(govde.toByteArray())
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(gizli.toByteArray(), "HmacSHA256")) }
        return veri + "." + b64(mac.doFinal(veri.toByteArray()))
    }

    /** Henuz kullanilmamis (tek kullanimlik) davet jetonu mu? */
    fun davetMi(jeton: String): Boolean = try {
        String(Base64.getUrlDecoder().decode(jeton.split(".")[1])).contains("\"davet\":1")
    } catch (e: Exception) {
        false
    }

    /** Jetonun bitis zamani (saniye). */
    fun bitis(jeton: String): Long = try {
        Regex("\"exp\"\\s*:\\s*(\\d+)").find(String(Base64.getUrlDecoder().decode(jeton.split(".")[1])))!!.groupValues[1].toLong()
    } catch (e: Exception) {
        0L
    }

    /** Jetonun icindeki bir metin alanini okur (imza kontrol etmez). */
    fun alan(jeton: String, ad: String): String? = try {
        val govde = String(Base64.getUrlDecoder().decode(jeton.split(".")[1]))
        Regex("\"" + ad + "\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(govde)?.groupValues?.get(1)
            ?.replace("\\\"", "\"")?.replace("\\\\", "\\")
    } catch (e: Exception) {
        null
    }
}
