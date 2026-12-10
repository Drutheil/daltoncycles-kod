package com.daltoncycles.interkom

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Bundle
import android.support.v4.media.MediaBrowserCompat
import android.support.v4.media.MediaDescriptionCompat
import android.support.v4.media.MediaMetadataCompat
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.media.MediaBrowserServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Android Auto (ve interkom medya dugmeleri) icin medya oturumu.
 * Oynat = mikrofonu ac, Duraklat = mikrofonu kapat, Durdur = ayril.
 * Android Auto "bilinmeyen kaynaklar" ayari medya uygulamalarinda gecerli oldugu icin bu yol secildi.
 */
class MedyaServisi : MediaBrowserServiceCompat() {
    private lateinit var oturum: MediaSessionCompat
    private val kapsam = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val logo by lazy {
        ContextCompat.getDrawable(this, R.drawable.ikon)!!.let {
            val b = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
            it.setBounds(0, 0, 256, 256)
            it.draw(Canvas(b))
            b
        }
    }

    private val haritaResmi by lazy { HaritaResmi(this) }
    /** Son cekilen harita resmi; rota ya da konum yoksa logo gosterilir. */
    private var kapak: Bitmap? = null
    private var konumAcik = false

    override fun onCreate() {
        super.onCreate()
        oturum = MediaSessionCompat(this, "Daltoncycles").apply {
            setCallback(geriCagri)
            isActive = true
        }
        sessionToken = oturum.sessionToken
        kapsam.launch { haritaDongusu() }
        kapsam.launch {
            var sonListe: List<String>? = null
            SesServisi.durum.collectLatest { d ->
                guncelle(d)
                val liste = listOf(d.acik.toString(), d.sessiz.toString(), d.bagli.toString()) + d.kisiler.map { it.ad + it.konusuyor }
                if (liste != sonListe) {
                    sonListe = liste
                    notifyChildrenChanged(KOK)
                }
            }
        }
    }

    /** Haritayi birkac saniyede bir fotograflayip kapak resmi yapar. */
    private suspend fun haritaDongusu() {
        var sonOzet = ""
        var sonCekim = 0L
        while (true) {
            if (!konumAcik) konumAcik = KonumTakip.baslat(applicationContext)
            // Degisen bir sey yoksa (yaklasik 10 m hareket, rota, kisiler) yeni resim cekme
            val ben = KonumTakip.benim.value
            val ozet = listOf(
                ben?.let { "%.4f,%.4f".format(java.util.Locale.US, it.lat, it.lon) },
                SesServisi.rota.value?.zaman,
                SesServisi.konumlar.value.entries.joinToString { (k, v) -> "$k:%.4f,%.4f".format(java.util.Locale.US, v.nokta.lat, v.nokta.lon) },
                SesServisi.acil.value.keys.joinToString(),
                SesServisi.durum.value.kisiler.count { it.konusuyor },
            ).joinToString("|")
            val simdi = System.currentTimeMillis()
            if (haritaResmi.gerekli() && (ozet != sonOzet || simdi - sonCekim > 15_000)) {
                sonOzet = ozet
                sonCekim = simdi
                val b = kotlinx.coroutines.suspendCancellableCoroutine<Bitmap?> { dv ->
                    haritaResmi.cek(KENAR) { if (dv.isActive) dv.resume(it) {} }
                    dv.invokeOnCancellation { haritaResmi.birak() }
                }
                if (b != null) {
                    kapak = b
                    guncelle(SesServisi.durum.value)
                    Log.i("Daltoncycles", "medya: harita resmi yenilendi (${System.currentTimeMillis() - simdi} ms)")
                }
            } else if (!haritaResmi.gerekli() && kapak != null) {
                kapak = null
                guncelle(SesServisi.durum.value)
            }
            kotlinx.coroutines.delay(1000)
        }
    }

    override fun onDestroy() {
        haritaResmi.birak()
        if (konumAcik) KonumTakip.birak()
        kapsam.cancel()
        oturum.release()
        super.onDestroy()
    }

    override fun onGetRoot(clientPackageName: String, clientUid: Int, rootHints: Bundle?) = BrowserRoot(KOK, null)

    override fun onLoadChildren(parentId: String, result: Result<MutableList<MediaBrowserCompat.MediaItem>>) {
        if (parentId != KOK) return result.sendResult(mutableListOf())
        val d = SesServisi.durum.value
        val ogeler = mutableListOf<MediaBrowserCompat.MediaItem>()
        fun oge(id: String, baslik: String, alt: String?) = MediaBrowserCompat.MediaItem(
            MediaDescriptionCompat.Builder().setMediaId(id).setTitle(baslik).setSubtitle(alt).setIconBitmap(logo).build(),
            MediaBrowserCompat.MediaItem.FLAG_PLAYABLE,
        )
        ogeler += oge(BAGLAN, if (d.acik) "Sohbetten ayrıl" else "Sohbete bağlan", d.mesaj)
        if (d.acik) ogeler += oge(MIKROFON, if (d.sessiz) "Mikrofonu aç" else "Mikrofonu kapat", if (d.sessiz) "Şu an kapalı" else "Şu an açık")
        if (d.bagli) HizliMesaj.liste.forEachIndexed { i, m -> ogeler += oge(HIZLI + i, "📢 $m", "Herkese gönder") }
        d.kisiler.forEach { k ->
            ogeler += oge(
                KISI + k.kimlik,
                (if (k.konusuyor) "● " else "") + k.ad + if (k.ben) " (sen)" else "",
                listOfNotNull(if (k.yonetici) "yönetici" else null, if (k.konusuyor) "konuşuyor" else if (k.sesKapali) "mikrofon kapalı" else null)
                    .joinToString(" · ").ifEmpty { null },
            )
        }
        result.sendResult(ogeler)
    }

    private fun guncelle(d: Durum) {
        val konusan = d.kisiler.firstOrNull { it.konusuyor && !it.ben }
        val baslik = when {
            !d.acik -> "Daltoncycles"
            !d.bagli -> d.mesaj
            d.aramada -> "Telefon araması"
            konusan != null -> "${konusan.ad} konuşuyor"
            else -> "Oda sessiz"
        }
        val sohbet = when {
            !d.acik -> if (d.bilgi.isNotEmpty()) d.bilgi else "Bağlanmak için oynat'a bas"
            d.sessiz -> "${d.kisiler.size} kişi · mikrofonun kapalı"
            else -> "${d.kisiler.size} kişi · mikrofonun açık"
        }
        // Rota varsa sonraki durak da yazilir
        val r = SesServisi.rota.value
        val ben = KonumTakip.benim.value
        val sd = if (r != null && ben != null) Rota.sonrakiDurak(r, ben) else null
        val alt = if (sd != null) "${sd.ad} · ${Rota.mesafeMetni(sd.metre)} · $sohbet" else sohbet
        oturum.setMetadata(
            MediaMetadataCompat.Builder()
                .putString(MediaMetadataCompat.METADATA_KEY_TITLE, baslik)
                .putString(MediaMetadataCompat.METADATA_KEY_ARTIST, alt)
                .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_TITLE, baslik)
                .putString(MediaMetadataCompat.METADATA_KEY_DISPLAY_SUBTITLE, alt)
                .putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, kapak ?: logo)
                .putBitmap(MediaMetadataCompat.METADATA_KEY_DISPLAY_ICON, logo)
                .build(),
        )
        val hal = when {
            !d.acik -> PlaybackStateCompat.STATE_STOPPED
            !d.bagli -> PlaybackStateCompat.STATE_CONNECTING
            d.sessiz -> PlaybackStateCompat.STATE_PAUSED
            else -> PlaybackStateCompat.STATE_PLAYING
        }
        val durumYapici = PlaybackStateCompat.Builder()
            .setActions(
                PlaybackStateCompat.ACTION_PLAY or PlaybackStateCompat.ACTION_PAUSE or PlaybackStateCompat.ACTION_PLAY_PAUSE or
                    PlaybackStateCompat.ACTION_STOP or PlaybackStateCompat.ACTION_PLAY_FROM_MEDIA_ID or
                    PlaybackStateCompat.ACTION_SKIP_TO_NEXT or PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS,
            )
            .setState(hal, PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN, 1f)
        if (d.acik) {
            // Muzik ekraninda da: acil yardim (kaza aninda yanlislikla gitmesin diye iki kez basilir) ve mola
            durumYapici.addCustomAction(
                PlaybackStateCompat.CustomAction.Builder(ACIL, "Acil yardım (iki kez bas)", R.drawable.i_acil).build(),
            )
            durumYapici.addCustomAction(
                PlaybackStateCompat.CustomAction.Builder(MOLA, "Mola verelim", R.drawable.i_mola).build(),
            )
            durumYapici.addCustomAction(
                PlaybackStateCompat.CustomAction.Builder(AYRIL, "Ayrıl", R.drawable.i_ayril).build(),
            )
        }
        oturum.setPlaybackState(durumYapici.build())
    }

    private var acilIlkBasis = 0L

    private val geriCagri = object : MediaSessionCompat.Callback() {
        override fun onPlay() {
            val d = SesServisi.durum.value
            if (SesServisi.kaza.value != null) { komut(SesServisi.KAZA_IPTAL); return }
            Log.i("Daltoncycles", "medya: oynat")
            if (!d.acik) baglan() else if (d.sessiz) komut(SesServisi.SESSIZ)
        }

        override fun onPause() {
            val d = SesServisi.durum.value
            if (SesServisi.kaza.value != null) { komut(SesServisi.KAZA_IPTAL); return }
            Log.i("Daltoncycles", "medya: duraklat")
            if (d.acik && !d.sessiz) komut(SesServisi.SESSIZ)
        }

        override fun onStop() {
            Log.i("Daltoncycles", "medya: durdur")
            if (SesServisi.durum.value.acik) komut(SesServisi.AYRIL)
        }

        override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) {
            val d = SesServisi.durum.value
            when (mediaId) {
                BAGLAN -> if (d.acik) komut(SesServisi.AYRIL) else baglan()
                MIKROFON -> if (d.acik) komut(SesServisi.SESSIZ)
                else -> if (mediaId?.startsWith(HIZLI) == true) {
                    startService(Intent(this@MedyaServisi, SesServisi::class.java).setAction(SesServisi.HIZLI).putExtra("i", mediaId.removePrefix(HIZLI).toIntOrNull() ?: -1))
                }
            }
        }

        // Interkomun ileri tusu hizli mesaj secer, geri tusu gonderir.
        override fun onSkipToNext() {
            if (SesServisi.kaza.value != null) { komut(SesServisi.KAZA_IPTAL); return }
            Log.i("Daltoncycles", "medya: ileri")
            komut(SesServisi.HIZLI_SEC)
        }

        override fun onSkipToPrevious() {
            if (SesServisi.kaza.value != null) { komut(SesServisi.KAZA_IPTAL); return }
            Log.i("Daltoncycles", "medya: geri")
            komut(SesServisi.HIZLI_GONDER)
        }

        override fun onCustomAction(action: String?, extras: Bundle?) {
            if (!SesServisi.durum.value.acik) return
            when (action) {
                AYRIL -> komut(SesServisi.AYRIL)
                MOLA -> komut(SesServisi.MOLA)
                ACIL -> {
                    val simdi = System.currentTimeMillis()
                    if (simdi - acilIlkBasis < 4000) {
                        acilIlkBasis = 0L
                        komut(SesServisi.ACIL_YARDIM)
                    } else {
                        acilIlkBasis = simdi
                        SesServisi.mesajEkle(GelenMesaj("Acil", "Göndermek için 4 saniye içinde tekrar bas", simdi))
                        komut(SesServisi.ACIL_ONAY_SOR)
                    }
                }
            }
        }
    }

    private fun komut(eylem: String) {
        try {
            startService(Intent(this, SesServisi::class.java).setAction(eylem))
        } catch (e: Exception) {
            Log.e("Daltoncycles", "medya komutu", e)
        }
    }

    private fun baglan() {
        val g = Giris.kayitli(this)
        val ad = getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).getString("ad", "").orEmpty()
        val sorun = when {
            g == null || (g is Giris.Yonetici && ad.isEmpty()) -> "Önce telefonda uygulamayı aç, daveti yapıştır"
            ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED ->
                "Önce telefonda uygulamayı aç, mikrofon izni ver"
            else -> null
        }
        if (sorun != null) {
            SesServisi.durum.value = Durum(bilgi = sorun)
            return
        }
        try {
            ContextCompat.startForegroundService(
                this,
                Intent(this, SesServisi::class.java).setAction(SesServisi.BAGLAN)
                    .putExtra("kod", Giris.kod(g!!)).putExtra("ad", ad),
            )
        } catch (e: Exception) {
            Log.e("Daltoncycles", "medyadan baglanamadi", e)
            SesServisi.durum.value = Durum(bilgi = "Buradan bağlanılamadı, telefondan bağlan")
        }
    }

    companion object {
        const val KOK = "kok"
        const val BAGLAN = "baglan"
        const val MIKROFON = "mikrofon"
        const val KISI = "kisi:"
        const val HIZLI = "hizli:"
        const val AYRIL = "ayril"
        const val ACIL = "acil"
        const val MOLA = "mola"
        const val KENAR = 384
    }
}
