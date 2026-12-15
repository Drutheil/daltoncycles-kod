package com.daltoncycles.interkom

import android.content.Context
import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONObject

/**
 * Yonetici girisi. Sifrenin kendisi uygulamada yok, sadece PBKDF2 ozeti var.
 * Giris yapilan telefon "cikis yap" denene kadar yonetici kalir.
 */
object YoneticiGiris {
    const val KULLANICI = "Emre"
    private const val TUZ = "2466b04ac5fb4f941d80c662dd91f21e"
    private const val OZET = "2ed1ea5763cb52ee5a942c01cb7efac75af99887f1b9f069cf52b1b575fcd241"
    private const val TUR = 120_000
    private const val ANAHTAR = "yonetici_oturum"

    /**
     * Sunucu adresi, anahtar ve gizli anahtar; yonetici sifresiyle kilitli (AES-GCM).
     * Sifreyi bilmeyen uygulama dosyasini acsa bile bunlari okuyamaz.
     */
    private const val KASA = "b8GkKZVWmnsaf8DqL7IwYjVyQuCGNCwwFSQLdUjEFFrm+W2VzlN2dbAwXHowjrb7fflPUxx78xgyupNwZAVras6Iod4ibPJjmQKdGc5n4zm7VA34+qMMjeTJrMYZHToCJa1oU7hXwvUjAY63tSR7Vm4fBW91CIIj7CsoE3Hqzz3HxEaJZMCDK07KKC2sBNJLzSrlg4nHYbL8gfPxO27QIRGI6HXEtTnzZKQIFGDwNCSC"

    /** Kilitli sunucu bilgisini acar. Sifre yanlissa null. Arka planda cagrilmali (yavas). */
    fun kasaAc(sifre: String, kasa: String = KASA): Ayarlar? = try {
        val r = Base64.getDecoder().decode(kasa)
        val anahtar = hesapla(sifre, r.copyOfRange(0, 16), TUR)
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(anahtar, "AES"), GCMParameterSpec(128, r.copyOfRange(16, 28)))
        val j = JSONObject(String(c.doFinal(r.copyOfRange(28, r.size))))
        Ayarlar(j.getString("sunucu"), j.getString("anahtar"), j.getString("gizli"))
    } catch (e: Exception) {
        null
    }

    fun hesapla(sifre: String, tuz: ByteArray, tur: Int): ByteArray {
        val spec = PBEKeySpec(sifre.toCharArray(), tuz, tur, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    /** Kullanici adi buyuk/kucuk harf fark etmez, sifre birebir. Arka planda cagrilmali (yavas). */
    fun dogrula(kullanici: String, sifre: String): Boolean {
        if (!kullanici.trim().equals(KULLANICI, ignoreCase = true)) return false
        return MessageDigest.isEqual(hesapla(sifre, hex(TUZ), TUR), hex(OZET))
    }

    fun acikMi(ctx: Context) =
        ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).getBoolean(ANAHTAR, false)

    fun ayarla(ctx: Context, acik: Boolean) {
        ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).edit().putBoolean(ANAHTAR, acik).apply()
    }
}
