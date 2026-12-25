package com.daltoncycles.interkom

import android.app.Notification
import android.app.NotificationChannel
import androidx.core.content.ContextCompat
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.core.app.ServiceCompat
import io.livekit.android.LiveKit
import io.livekit.android.events.DisconnectReason
import io.livekit.android.events.RoomEvent
import io.livekit.android.events.collect
import io.livekit.android.room.Room
import io.livekit.android.room.participant.Participant
import io.livekit.android.room.participant.ParticipantTrackPermission
import io.livekit.android.room.track.RemoteAudioTrack
import io.livekit.android.room.track.DataPublishReliability
import io.livekit.android.room.track.Track
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import livekit.org.webrtc.RTCStatsReport

data class Kisi(
    val ad: String,
    val konusuyor: Boolean,
    val ben: Boolean,
    val kimlik: String = "",
    val yonetici: Boolean = false,
    val sesKapali: Boolean = false,
    val yetkili: Boolean = false,
)

/** Haritada gorunen bir kisinin son konumu. */
data class Konum(val ad: String, val nokta: Nokta, val hiz: Float, val zaman: Long)

/** Kendi kaza geri sayimim. gonderildi=true ise gruba haber gitti. */
data class KazaDurumu(val kalan: Int, val gonderildi: Boolean, val prova: Boolean = false, val yardim: Boolean = false)

/** Gruptan birinin kaza uyarisi. */
data class AcilDurum(val ad: String, val nokta: Nokta?, val zaman: Long, val prova: Boolean = false, val yardim: Boolean = false,
    val kart: String = "", val yakinTel: String = "")

data class GelenMesaj(val ad: String, val metin: String, val zaman: Long)

data class BaslaMesaji(val rota: String, val kimden: String, val zaman: Long)

data class Durum(
    val acik: Boolean = false,
    val bagli: Boolean = false,
    val mesaj: String = "Bağlı değil",
    val sessiz: Boolean = false,
    val aramada: Boolean = false,
    val kisiler: List<Kisi> = emptyList(),
    val yonetici: Boolean = false,
    /** Yoneticinin susturma/cikarma yetkisi verdigi uye. */
    val yetkili: Boolean = false,
    /** Ornek: "UDP · 45 ms". Bos ise henuz olculmedi. */
    val baglanti: String = "",
    /** Yonetici isleminin sonucu gibi kisa bilgi. */
    val bilgi: String = "",
) {
    val yonetebilir get() = yonetici || yetkili
}

/** Ekran kapaliyken de konusma surer. Baglanti koparsa yeniden dener. */
class SesServisi : Service() {
    // Yakalanmayan bir ses hatasi uygulamayi cokertmesin, kayda dussun.
    private val kapsam = CoroutineScope(
        SupervisorJob() + Dispatchers.Main +
            CoroutineExceptionHandler { _, e -> Log.e("Daltoncycles", "ses hatasi", e) },
    )
    private var mikrofonIsi: Job? = null
    private var is_: Job? = null
    private var bildirimIsi: Job? = null
    private var oda: Room? = null
    private var sesIsleyiciOdasi: Room? = null
    private val sesIstendi = mutableMapOf<String, Long>()
    /** Su an inmekte olan sesler (olay:ozet) ve gonderilmekte olanlar (kime:olay). */
    private val sesGeliyor = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val sesGidiyor = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private var giris: Giris? = null
    private var benimAdim = ""
    private var sunucuAdresi = ""
    private var kilit: PowerManager.WakeLock? = null
    private var konusma: TextToSpeech? = null
    private var konusmaHazir = false
    private var bilinen: Map<String, String>? = null

    override fun onCreate() {
        super.onCreate()
        LiveKit.loggingLevel = io.livekit.android.util.LoggingLevel.INFO
        konusma = TextToSpeech(this) { durumu ->
            val k = konusma
            if (durumu == TextToSpeech.SUCCESS && k != null) {
                k.language = Locale("tr", "TR")
                // Arama sesi gibi calsin: interkom kulakligindan duyulur.
                k.setAudioAttributes(
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
                )
                konusmaHazir = true
                Log.i("Daltoncycles", "anons sesi hazir")
            } else {
                Log.i("Daltoncycles", "anons sesi yok")
            }
        }
    }

    // ---------- Olay sesleri: kullanicinin dosyasi ya da sesli okuma ----------

    private sealed class Calinacak {
        class Dosya(val yol: String, val olay: String) : Calinacak()
        class Soz(val metin: String) : Calinacak()
    }

    private val calmaSirasi = kotlinx.coroutines.channels.Channel<Calinacak>(16)
    private var calici: Job? = null

    private fun cal(olay: Sesler.Olay, metin: String, isim: String? = null) {
        if (durum.value.aramada) return
        val f = Sesler.calinacak(this, olay, Sesler.etkin(this, odaBilgisi.value), isim)
        if (f == null) return anons(metin)
        if (calici?.isActive != true) calici = kapsam.launch { for (c in calmaSirasi) oynat(c) }
        calmaSirasi.trySend(Calinacak.Dosya(f.path, olay.name))
        if (isim != null) calmaSirasi.trySend(Calinacak.Soz(isim))
    }

    private suspend fun oynat(c: Calinacak) {
        when (c) {
            is Calinacak.Soz -> {
                anons(c.metin)
                delay(600L + 70L * c.metin.length)
            }
            is Calinacak.Dosya -> {
                val m = android.media.MediaPlayer()
                try {
                    m.setAudioAttributes(
                        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
                    )
                    m.setDataSource(c.yol)
                    m.prepare()
                    val bitti = kotlinx.coroutines.CompletableDeferred<Unit>()
                    m.setOnCompletionListener { bitti.complete(Unit) }
                    m.start()
                    Log.i("Daltoncycles", "ses çaldı: ${c.olay}")
                    // Uzun dosyalar 15 saniyede kesilir.
                    withTimeoutOrNull(15_000) { bitti.await() }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e("Daltoncycles", "ses çalınamadı: ${c.olay}", e)
                } finally {
                    try { m.release() } catch (e: Exception) { }
                }
            }
        }
    }

    private fun anons(metin: String) {
        Log.i("Daltoncycles", "anons: $metin")
        synchronized(anonsKaydi) { anonsKaydi.add(metin); if (anonsKaydi.size > 50) anonsKaydi.removeAt(0) }
        if (konusmaHazir && !durum.value.aramada) konusma?.speak(metin, TextToSpeech.QUEUE_ADD, null, "k")
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            BAGLAN -> {
                onPlanaAl()
                baslat(intent.getStringExtra("kod").orEmpty(), intent.getStringExtra("ad").orEmpty())
            }
            SESSIZ -> sessizDegistir()
            ROL_DEGISTI -> rolGuncelle()
            ODA_DEGIS -> odaDegis(intent.getStringExtra("oda").orEmpty())
            KAZA_IPTAL -> kazaIptal()
            KAZA_PROVA -> kazaBasla("prova", prova = true)
            ACIL_YARDIM -> yardimIste()
            ROTA_BASLA -> rotaBaslat()
            MOLA -> molaIste()
            ODA_SES_PAYLAS -> intent.getStringExtra("olay")?.let { a ->
                val o = try { Sesler.Olay.valueOf(a) } catch (e: Exception) { null }
                if (o != null && o in Sesler.paylasilan) kapsam.launch { odaSesleriniEsitle(zorla = o) }
            }
            ODA_SES_SIL -> intent.getStringExtra("olay")?.let { a ->
                try { odaSesiniSil(Sesler.Olay.valueOf(a)) } catch (e: Exception) { }
            }
            ACIL_ONAY_SOR -> anons("Acil yardım için düğmeye tekrar bas")
            CIKIS -> { parkEt(); cikis.value = System.currentTimeMillis(); bitir(); rotayiUnut() }
            AYRIL -> {
                val gecis = intent.getBooleanExtra("gecis", false)
                if (!gecis) parkEt()
                bitir(); rotayiUnut(gecis = gecis)
            }
            HIZLI -> hizliGonder(intent.getIntExtra("i", -1))
            HIZLI_SEC -> hizliSec()
            HIZLI_GONDER -> hizliGonder(seciliMesaj)
            YONET -> yonet(intent.getStringExtra("islem").orEmpty(), intent.getStringExtra("kimlik").orEmpty())
            FISILDA -> fisildaBasla(intent.getStringExtra("kimlik").orEmpty())
            FISILTI_BITIR -> fisildaBitir(duyur = true)
            else -> bitir()
        }
        return START_NOT_STICKY
    }

    // ---------- Bildirim (kilit ekraninda da gorunur) ----------

    private fun pi(eylem: String, no: Int) = PendingIntent.getService(
        this, no, Intent(this, SesServisi::class.java).setAction(eylem),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun bildirimMetni(d: Durum): Pair<String, String> {
        val baslik = if (d.bagli) "Daltoncycles · ${d.kisiler.size} kişi" else "Daltoncycles"
        val konusan = d.kisiler.firstOrNull { it.konusuyor && !it.ben }
        val metin = when {
            !d.bagli -> d.mesaj
            d.aramada -> "Arama / başka uygulama: interkom beklemede"
            konusan != null -> "${konusan.ad} konuşuyor"
            d.sessiz -> "Mikrofonun kapalı, sadece dinliyorsun"
            else -> "Mikrofonun açık"
        }
        return baslik to metin
    }

    private val logo by lazy {
        androidx.core.content.ContextCompat.getDrawable(this, R.drawable.ikon)!!.let {
            val b = android.graphics.Bitmap.createBitmap(128, 128, android.graphics.Bitmap.Config.ARGB_8888)
            val c = android.graphics.Canvas(b)
            it.setBounds(0, 0, 128, 128)
            it.draw(c)
            b
        }
    }

    private fun bildirim(d: Durum): Notification {
        val (baslik, metin) = bildirimMetni(d)
        val ac = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val b = Notification.Builder(this, "ses")
            .setSmallIcon(R.drawable.i_bildirim)
            .setLargeIcon(logo)
            .setContentTitle(baslik)
            .setContentText(metin)
            .setContentIntent(ac)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setColor(0xFFFFC93C.toInt())
        if (d.acik) {
            b.addAction(Notification.Action.Builder(null, if (d.sessiz) "Mikrofonu aç" else "Mikrofonu kapat", pi(SESSIZ, 1)).build())
            b.addAction(Notification.Action.Builder(null, "Ayrıl", pi(AYRIL, 2)).build())
        }
        return b.build()
    }

    private var sonTur = 0

    /** Konum izni varsa servis konum turunu hep tasir: rol degisince servisi yeniden kurmak gerekmez. */
    private fun servisTuru(): Int {
        if (Build.VERSION.SDK_INT < 30) return 0
        val mik = ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        return if (KonumTakip.izinVar(this)) mik or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else mik
    }

    /** Odadayken konum izni yeni verildiyse servis turunu gunceller. Oda ve ses baglantisina dokunmaz. */
    private fun rolGuncelle() {
        val d = durum.value
        if (!d.acik) return
        val tur = servisTuru()
        if (tur == sonTur) return
        try {
            ServiceCompat.startForeground(this, 1, bildirim(d), tur)
            sonTur = tur
        } catch (e: Exception) {
            Log.w("Daltoncycles", "servis türü güncellenemedi: $e")
        }
    }

    private fun onPlanaAl() {
        val yonetici = getSystemService(NotificationManager::class.java)
        yonetici.createNotificationChannel(
            NotificationChannel("ses", "Sohbet", NotificationManager.IMPORTANCE_LOW).apply {
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            },
        )
        val tur = servisTuru()
        sonTur = tur
        ServiceCompat.startForeground(this, 1, bildirim(durum.value.copy(acik = true, mesaj = "Bağlanıyor…")), tur)
        if (kilit == null) {
            kilit = (getSystemService(Context.POWER_SERVICE) as PowerManager)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "daltoncycles:ses").apply { acquire(12 * 60 * 60 * 1000L) }
        }
        if (bildirimIsi?.isActive != true) {
            bildirimIsi = kapsam.launch {
                var son: Triple<String, String, Boolean>? = null
                while (true) {
                    val d = durum.value
                    val (b, m) = bildirimMetni(d)
                    val yeni = Triple(b, m, d.sessiz)
                    if (d.acik && yeni != son) {
                        son = yeni
                        yonetici.notify(1, bildirim(d))
                    }
                    delay(700)
                }
            }
        }
    }

    // ---------- Baglanti ----------

    private fun baslat(kod: String, ad: String) {
        if (is_?.isActive == true) return
        val g = Giris.coz(kod) ?: return bitir()
        giris = g
        Odalar.uygula(this, g)
        benimAdim = if (g is Giris.Uye) g.ad else ad
        val kimlik = if (g is Giris.Yonetici) "y-" + UUID.randomUUID().toString().take(8) else ""
        durum.value = Durum(
            acik = true, mesaj = "Bağlanıyor…",
            yonetici = g is Giris.Yonetici, yetkili = g is Giris.Uye && g.yetkili,
        )
        yasaklandi = false
        kazaIsi?.cancel()
        kazaIsi = kapsam.launch { kazaIzle() }
        yolIsleri.forEach { it.cancel() }
        yolIsleri = listOf(
            kapsam.launch { YolIzleyici(applicationContext, ::anons) { durum.value.bagli }.calis() },
            kapsam.launch { aileIzle() },
            // Mikrofon acilirken baska servis baslatmak WebRTC kayit is parcacigini dusurebiliyor
            kapsam.launch { delay(7000); medyaOturumu() },
        )
        tetikle = { kazaBasla("test") }
        testVeri = { k, a, m -> veriIsle(k, a, m.toByteArray(), ACIL_KONUSU) }
        testHizli = { k, a, m -> veriIsle(k, a, m.toByteArray(), HIZLI_KONUSU) }
        testCekmedi = { cekmedi(); cekmeyenPaylas() }
        is_ = kapsam.launch {
            // Yeni davet kodu (12 saat, tek kullanimlik): ilk girişte sunucuda kisiye ozel kalici jetonla degistirilir.
            var takasli: String? = null
            if (g is Giris.Uye && Jeton.davetMi(g.jeton)) {
                durum.value = durum.value.copy(mesaj = "Davet kodu doğrulanıyor…")
                val taban = Aile.taban(Adres.etkin(applicationContext, g.sunucu))
                val s = withContext(Dispatchers.IO) { DavetTakas.takas(taban, g.jeton) }
                if (s.jeton == null) {
                    Log.w("Daltoncycles", "davet reddedildi: ${s.hata}")
                    bitir()
                    durum.value = Durum(bilgi = s.hata ?: "Davet kodu doğrulanamadı")
                    return@launch
                }
                takasli = s.jeton
                val yeniKod = Giris.Uye(g.sunucu, s.jeton).kod()
                getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).edit().putString("davet", yeniKod).apply()
                Odalar.uyeKaydet(applicationContext, Jeton.alan(s.jeton, "room")?.takeIf { it.isNotEmpty() } ?: Jeton.ANA_ODA, yeniKod)
                giris = Giris.Uye(g.sunucu, s.jeton)
                Log.i("Daltoncycles", "davet kodu kullanıldı, kalıcı giriş alındı")
            }
            while (true) {
                // Onceki oturumun kapanisi bitsin; onun "koptu" olayi yeni oturuma karismasin.
                kapanis?.join()
                val yeni = tekOda ?: odaKur().also {
                    // Sunucuya istatistik gonderimi kapali: kapanirken kapanmis veri
                    // kanalina yazmaya calisip WebRTC icinde cokmeye yol aciyordu.
                    it.enableMetrics = false
                    tekOda = it
                }
                oda = yeni
                if (sesIsleyiciOdasi !== yeni) {
                    sesIsleyiciOdasi = yeni
                    try {
                        // Oda nesnesi uygulama boyunca tek, servis ise her giriste yeni: eski servisin alicisi kalirsa
                        // gelen sesler kapanmis servise gidip kaybolur
                        yeni.unregisterByteStreamHandler(ODA_SES_KONUSU)
                        yeni.registerByteStreamHandler(ODA_SES_KONUSU) { okuyucu, _ ->
                            kapsam.launch {
                                val gelen = okuyucu.info.attributes.let { "${it["olay"]}:${it["ozet"]}" }
                                sesGeliyor += gelen
                                try {
                                    val a = okuyucu.info.attributes
                                    val o = Sesler.Olay.valueOf(a["olay"].orEmpty())
                                    val b = okuyucu.readAll().fold(ByteArray(0)) { t, p -> t + p }
                                    val tamam = Sesler.odaKaydet(this@SesServisi, o, b, a["ozet"].orEmpty())
                                    Log.i("Daltoncycles", "oda sesi geldi: ${o.name} ${if (tamam) "kaydedildi" else "reddedildi"}")
                                } catch (e: CancellationException) { throw e } catch (e: Exception) {
                                    Log.w("Daltoncycles", "oda sesi alınamadı: $e")
                                } finally { sesGeliyor -= gelen }
                            }
                        }
                    } catch (e: Exception) { Log.w("Daltoncycles", "ses işleyici: $e") }
                }
                val bitti = MutableStateFlow(false)
                var atildi: String? = null
                var odaKapandi = false
                val dinleyici = launch {
                    yeni.events.collect { olay ->
                        if (olay is RoomEvent.Disconnected) {
                            Log.i("Daltoncycles", "koptu: ${olay.reason}")
                            val sohbette = Odalar.sohbetteMi()
                            if (sohbette && olay.reason == DisconnectReason.ROOM_DELETED) odaKapandi = true
                            else atildi = if (yasaklandi) "Yönetici seni gruptan yasakladı" else when (olay.reason) {
                                DisconnectReason.PARTICIPANT_REMOVED -> "Yönetici seni odadan çıkardı"
                                DisconnectReason.DUPLICATE_IDENTITY -> "Bu davetle başka bir telefondan girildi"
                                DisconnectReason.ROOM_DELETED -> "Yönetici odayı sıfırladı"
                                else -> null
                            }
                            // Cikarildigi sohbet odasina kendiliginden geri girmesin
                            if (sohbette && (yasaklandi || odaKapandi || olay.reason == DisconnectReason.PARTICIPANT_REMOVED)) {
                                Odalar.gec(applicationContext, Jeton.ANA_ODA); rota.value = null
                            }
                            bitti.value = true
                        }
                        if (olay is RoomEvent.RoomMetadataChanged) rotaAl(olay.newMetadata)
                        if (olay is RoomEvent.DataReceived && olay.topic in listOf(KONUM_KONUSU, ACIL_KONUSU, HIZLI_KONUSU)) {
                            val kim = olay.participantIdentity.ifEmpty { olay.participant?.identity?.value.orEmpty() }
                            // Odadan cikmis birinin gec gelen konumu haritada hayalet isaret birakmasin
                            if (olay.topic != KONUM_KONUSU || yeni.remoteParticipants.values.any { it.identity?.value == kim })
                                veriIsle(kim, olay.participant?.name ?: "Biri", olay.data, olay.topic)
                        }
                        if (olay is RoomEvent.Reconnecting) {
                            durum.value = durum.value.copy(bagli = false, mesaj = "Çekim zayıf, yeniden bağlanıyor…")
                            cal(Sesler.Olay.KOPTU, "Bağlantı zayıf")
                            cekmedi()
                        }
                        if (olay is RoomEvent.Reconnected) {
                            durum.value = durum.value.copy(bagli = true, mesaj = "Bağlandı")
                            cal(Sesler.Olay.GERI_GELDI, "Bağlantı geri geldi")
                            fisiltiUygula(yeni)
                            cekmeyenPaylas()
                        }
                        yenile(yeni)
                    }
                }
                var yan: List<Job> = emptyList()
                gurultuAyarla(applicationContext)
                // Sunucu tasindiysa yeni adresi depodan ogren.
                withContext(Dispatchers.IO) { Adres.yenile(applicationContext) }
                val adres = Adres.etkin(applicationContext, g.sunucu)
                sunucuAdresi = adres
                try {
                    val jeton = when (g) {
                        is Giris.Yonetici -> {
                            if (Odalar.sohbetteMi()) sohbetJetonu(g, "")
                            g.jeton(ad, kimlik)
                        }
                        is Giris.Uye -> {
                            val temel = takasli ?: g.jeton
                            if (Odalar.sohbetteMi()) sohbetJetonu(g, temel) ?: geyikJetonu(adres, temel)
                            else if ((Jeton.alan(temel, "room") ?: "") == Jeton.ODA) temel
                            else {
                                // Baska odaya (rota odasi ya da Geyik) gecis: sunucudan ayni kisi icin o odanin jetonu
                                val taban = Aile.taban(adres)
                                withContext(Dispatchers.IO) { DavetTakas.odaJetonu(taban, temel, Jeton.ODA) } ?: run {
                                    Log.w("Daltoncycles", "oda jetonu alinamadi: ${Jeton.ODA}")
                                    if (Jeton.ODA != Jeton.ANA_ODA) {
                                        Odalar.gec(applicationContext, Jeton.ANA_ODA)
                                        durum.value = durum.value.copy(mesaj = "Rota odasına girilemedi, Geyik odasına bağlanılıyor")
                                        geyikJetonu(adres, temel)
                                    } else temel
                                }
                            }
                        }
                    }
                    odaJetonu = jeton
                    // Sohbet odasini kuran, sadece o odada yetkilidir
                    if (g is Giris.Uye) durum.value = durum.value.copy(yetkili = Jeton.alan(jeton, "metadata") == Jeton.YETKILI)
                    // Takilan baglanti denemesi sonsuza kadar beklemesin.
                    withTimeoutOrNull(20_000) { yeni.connect(adres, jeton, baglantiAyari()); true } ?: throw Exception("baglanti zaman asimi")
                    baglandi = System.currentTimeMillis()
                    sesIstendi.clear(); sesGeliyor.clear(); sesGidiyor.clear()
                    uygulanan = null
                    mikUygula(yeni, !durum.value.sessiz)
                    durum.value = durum.value.copy(bagli = true, mesaj = "Bağlandı")
                    yenile(yeni)
                    val digerleri = yeni.remoteParticipants.size
                    kapsam.launch { delay(4000); odaSesleriniEsitle() }
                    cal(Sesler.Olay.BAGLANDIN, if (digerleri == 0) "Odaya bağlandın, odada senden başka kimse yok" else "Odaya bağlandın, odada ${digerleri + 1} kişi var")
                    rotaAl(yeni.metadata)
                    if (durum.value.yonetebilir) odaGeriYukle()
                    yan = listOf(launch { seviyeIzle(yeni) }, launch { baglantiOlc(yeni) }, launch { konumIzle(yeni) }, launch { yasakBekcisi(yeni) }, launch { liderBekcisi() }, launch { sesBekcisi() }, launch { sesDengele(yeni) })
                    cekmeyenPaylas()
                    aramaIzle(yeni, bitti)
                    if (atildi == null && !odaKapandi && !odaDegisiyor) cekmedi()
                    if (odaKapandi) anons("Sohbet odası kapatıldı, Geyik odasına geçiliyor")
                    fisildaBitir(duyur = false)
                    durum.value = durum.value.copy(
                        bagli = false, mesaj = if (odaDegisiyor) "Odaya geçiliyor…" else "Bağlantı koptu, tekrar deneniyor…", kisiler = emptyList(), baglanti = "",
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e("Daltoncycles", "baglanti hatasi", e)
                    if (System.currentTimeMillis() - baglandi < 15 * 60_000L) cekmedi()
                    val reddedildi = e.toString().contains("401") || e.toString().contains("unauthorized", true)
                    durum.value = durum.value.copy(
                        bagli = false,
                        mesaj = if (reddedildi) "Davet kodu geçersiz, yöneticiden yenisini iste"
                        else "Sunucuya ulaşılamıyor, tekrar deneniyor…",
                        kisiler = emptyList(),
                        baglanti = "",
                    )
                }
                yan.forEach { it.cancel() }
                seviye.value = 0f
                dinleyici.cancel()
                kapat()
                // Cikarildiysa ya da ayni davet baska telefonda acildiysa tekrar girme.
                val neden = atildi
                if (neden != null) {
                    durum.value = Durum(bilgi = neden)
                    bildirimIsi?.cancel()
                    stopSelf()
                    return@launch
                }
                delay(if (odaDegisiyor) 300 else 3000)
                odaDegisiyor = false
            }
        }
    }

    private var odaDegisiyor = false

    /**
     * Servisi kapatmadan baska odaya gecer (arac ekranindan). Kapatip acmak arka planda
     * mikrofon iznini kaybettirebilir; baglanti dongusu zaten Jeton.ODA'ya baglanir.
     */
    private fun odaDegis(yeni: String) {
        if (!durum.value.acik || yeni.isEmpty() || yeni == Jeton.ODA) return
        val sohbettendi = Odalar.sohbetteMi()
        rotayiUnut(gecis = true) // rota odasindan cikiliyorsa rota pesinden gelmesin
        Odalar.gec(applicationContext, yeni)
        if (sohbettendi || Odalar.sohbetteMi()) rota.value = null
        odaDegisiyor = true
        kapsam.launch { try { oda?.disconnect() } catch (e: Exception) { Log.w("Daltoncycles", "oda değiştirme: $e") } }
    }

    /** Sohbet odasina giris. Yoneticide bos metin (jetonunu kendi uretir). null: oda yok, Geyik'e donuldu. */
    private suspend fun sohbetJetonu(g: Giris, temel: String): String? {
        val gd = if (g is Giris.Uye) Giris.Uye(g.sunucu, temel) else g
        val c = withContext(Dispatchers.IO) { SohbetOdalari.gir(applicationContext, gd, Jeton.ODA) }
        if (c.kod == 0 || c.kod >= 500) throw Exception("sohbet odasi: sunucuya ulasilamadi")
        if (c.tamam) {
            Odalar.sohbetAdiKoy(applicationContext, Jeton.ODA, c.j.optString("ad"))
            return c.j.optString("jeton")
        }
        Log.w("Daltoncycles", "sohbet odasina girilemedi: ${c.kod} ${c.hata}")
        Odalar.gec(applicationContext, Jeton.ANA_ODA)
        rota.value = null
        durum.value = durum.value.copy(bilgi = "${SohbetOdalari.hataMetni(c)}. Geyik odasına geçtin")
        return null
    }

    private suspend fun geyikJetonu(adres: String, temel: String): String =
        if ((Jeton.alan(temel, "room") ?: "") == Jeton.ANA_ODA) temel
        else withContext(Dispatchers.IO) { DavetTakas.odaJetonu(Aile.taban(adres), temel, Jeton.ANA_ODA) } ?: temel

    /**
     * Oda bir kez kurulur. Guclu filtre aciksa telefonun kendi gurultu engelleyicisi yerine
     * WebRTC'ninki kullanilir (bu ayar uygulama yeniden acilinca gecerli olur).
     */
    private fun odaKur(): Room {
        gurultuAyarla(applicationContext)
        val guclu = applicationContext.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).getBoolean(GUCLU_FILTRE, true)
        val yeniOda = LiveKit.create(
            applicationContext,
            // Ses kalitesi: 48 kbps Opus (varsayilandan yuksek), RED: kayip pakette yedek gonderim (cizirti azalir),
            // DTX: susarken neredeyse veri harcamaz
            options = io.livekit.android.RoomOptions(
                audioTrackPublishDefaults = io.livekit.android.room.participant.AudioTrackPublishDefaults(
                    audioBitrate = 48_000, dtx = true, red = true,
                ),
            ),
            overrides = io.livekit.android.LiveKitOverrides(
                audioOptions = io.livekit.android.AudioOptions(
                    // Mikrofon ve ses kanali baska uygulamaya (arama, WhatsApp) tam birakilabilsin:
                    // on isitma ve sessiz ses calma numarasi kapali
                    disableAudioPrewarming = true,
                    disableCommunicationModeWorkaround = true,
                    javaAudioDeviceModuleCustomizer = { b ->
                        if (guclu) b.setUseHardwareNoiseSuppressor(false)
                        // Dusuk gecikmeli ses cikisi (destekleyen telefonlarda)
                        b.setUseLowLatency(true)
                    },
                    audioProcessorOptions = if (isleyiciKapali) null else io.livekit.android.audio.AudioProcessorOptions(capturePostProcessor = gurultu),
                ),
            ),
        )
        (yeniOda.audioHandler as? io.livekit.android.audio.AudioSwitchHandler)?.registerOnAudioFocusChangeListener { odak ->
            // Kisa sureli tam odak isteyen: arama, sesli mesaj. Navigasyon (kisik calma) sayilmaz.
            if (odak == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) odakKaybi = true
            if (odak == AudioManager.AUDIOFOCUS_GAIN) odakKaybi = false
        }
        return yeniOda
    }

    @Volatile private var odakKaybi = false

    /**
     * Gelen ses tamponu en fazla ~0,5 sn birikebilsin (varsayilan 4 sn'ye kadar buyuyebiliyor),
     * biriktiginde de hizlica erisin: ag dalgalaninca gecikme kalici olarak artmasin.
     */
    private fun baglantiAyari() = io.livekit.android.ConnectOptions(
        rtcConfig = livekit.org.webrtc.PeerConnection.RTCConfiguration(emptyList()).apply {
            audioJitterBufferMaxPackets = 25
            audioJitterBufferFastAccelerate = true
        },
    )

    /** Konusanin ses seviyesi (gosterge ignesi icin). */
    private suspend fun seviyeIzle(o: Room) {
        while (true) {
            val hepsi = listOf(o.localParticipant) + o.remoteParticipants.values
            val en = hepsi.filter { it.isSpeaking }.maxOfOrNull { it.audioLevel } ?: 0f
            seviye.value = en.coerceIn(0f, 1f)
            delay(100)
        }
    }

    private suspend fun rapor(o: Room, abone: Boolean): RTCStatsReport? = withTimeoutOrNull(3000) {
        suspendCancellableCoroutine { s ->
            val cb = livekit.org.webrtc.RTCStatsCollectorCallback { r -> if (s.isActive) s.resumeWith(Result.success(r)) }
            if (abone) o.getSubscriberRTCStats(cb) else o.getPublisherRTCStats(cb)
        }
    }

    /** Sesin hangi yoldan (UDP / TCP / aktarma) gittigini ve gidip gelme suresini olcer. */
    private suspend fun baglantiOlc(o: Room) {
        delay(1500)
        while (true) {
            val sonuc = withContext(Dispatchers.IO) {
                try {
                    val raporlar = listOf(false, true).map { r -> rapor(o, r)?.statsMap?.mapValues { (_, s) -> s.type to s.members } }
                    val yol = raporlar.firstNotNullOfOrNull { it?.let { m -> Istatistik.ozet(m) } }
                    val tampon = raporlar[1]?.let { Istatistik.tampon(it) }
                    if (yol != null && tampon != null) "$yol · tampon $tampon ms" else yol
                } catch (e: Exception) {
                    null
                }
            }
            if (sonuc != null && sonuc != durum.value.baglanti) {
                durum.value = durum.value.copy(baglanti = sonuc)
                Log.i("Daltoncycles", "baglanti: $sonuc")
            }
            delay(3000)
        }
    }

    // ---------- Harita: rota ve konumlar ----------

    private fun rotaAl(bilgi: String?) {
        val o = OdaBilgisi.coz(bilgi)
        val sesDegisti = o.sesler != odaBilgisi.value.sesler
        Sesler.hatirla(this, o)
        odaBilgisi.value = o
        if (sesDegisti) kapsam.launch { delay(1500); eksikSesleriIste() }
        // Rota odasinda oda bilgisi henuz bossa elimizdeki rotayi koru
        val r = o.rota ?: if (Odalar.rotadaMi() && !o.yasakVar) rota.value else null
        val onceki = rota.value
        rota.value = r
        liderDegistiMi(onceki, r)
        val k = getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE)
        if (r != null && !Odalar.rotadaMi() && r.zaman != onceki?.zaman && r.zaman > 0 &&
            k.getLong("rotaBildirildi", 0L) != r.zaman && r.liderAd != benimAdim &&
            System.currentTimeMillis() - r.zaman < 12 * 3600_000L
        ) {
            k.edit().putLong("rotaBildirildi", r.zaman).apply()
            rotaBildir(r)
        }
        if (r == null && o.yasakVar) {
            // Rota bilerek bitirildi: oda bosalinca geri yuklenmesin
            k.edit().remove(Odalar.sonRotaAnahtari()).apply()
        }
        if (r != null) {
            k.edit().putString(Odalar.sonRotaAnahtari(), Rota.jsonla(r)).apply()
            RotaDefteri.degistir(applicationContext) { it.ekle(r, r.zaman.takeIf { z -> z > 0 } ?: System.currentTimeMillis()) }
            Log.i("Daltoncycles", "rota alındı: ${r.ad} ${r.duraklar.size} durak ${r.cizgi.size} nokta")
        }
        if (o.yasakVar && durum.value.yonetebilir && !Odalar.sohbetteMi()) {
            k.edit().putString(SON_YASAK, org.json.JSONObject(o.yasak).toString()).apply()
        }
        yasakKontrol(o)
    }

    private var liderOdasi = ""

    /** Ayni rotanin lideri degisti (kendiliginden ya da elle): herkes duyar. */
    private fun liderDegistiMi(onceki: RotaBilgisi?, r: RotaBilgisi?) {
        val ayniOda = liderOdasi == Jeton.ODA
        liderOdasi = Jeton.ODA
        if (!ayniOda || onceki == null || r == null || r.zaman != onceki.zaman || r.liderAd == onceki.liderAd) return
        liderOnceki = null
        liderYon = null
        Log.i("Daltoncycles", "lider değişti: ${onceki.liderAd} -> ${r.liderAd}")
        mesajEkle(GelenMesaj("Rota", "Yeni lider: ${r.liderAd}", System.currentTimeMillis()))
        anons(if (r.liderAd == benimAdim) "Rota lideri artık sensin" else "Yeni rota lideri: ${r.liderAd}")
    }

    /**
     * Rota lideri cikip donmezse liderligi yetkili bir surucuye gecirir. Rota ve sohbet odalarinda:
     * Geyik'te rotayi paylasan lider zaten rota odasina gecmek icin ayrilir.
     */
    private suspend fun liderBekcisi() {
        val devir = LiderDevri(liderSureMs)
        while (true) {
            delay(2000)
            val d = durum.value
            val r = odaBilgisi.value.rota
            if (!d.yonetebilir || r == null || !Odalar.rotaKurali()) continue
            val sira = LiderDevri.yetkililer(d.kisiler).indexOfFirst { it.ben }.coerceAtLeast(0)
            if (!devir.bak("${r.zaman}", d.bagli, LiderDevri.liderVar(d.kisiler, r), sira, System.currentTimeMillis())) continue
            val yeni = LiderDevri.aday(d.kisiler) { if (it.ben) Rol.yolcuMu(this) else roller.value[it.kimlik] } ?: continue
            val hata = withContext(Dispatchers.IO) {
                OdaYazici.yaz(applicationContext) { o ->
                    // Bu arada baskasi devrettiyse dokunma
                    if (o.rota?.zaman != r.zaman || o.rota.liderAd != r.liderAd) o
                    else o.copy(rota = o.rota.copy(lider = yeni.kimlik, liderAd = yeni.ad))
                }
            }
            Log.i("Daltoncycles", "lider ${r.liderAd} dönmedi, ${yeni.ad} lider yapılıyor: ${hata ?: "tamam"}")
        }
    }

    /** Geyik odasindayken yeni rota paylasildi: herkese "Surucu/Yolcu olarak katil" bildirimi. */
    private fun rotaBildir(r: RotaBilgisi) {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel("rota") == null) {
            nm.createNotificationChannel(NotificationChannel("rota", "Rota davetleri", NotificationManager.IMPORTANCE_HIGH))
        }
        val oda = if (Odalar.sohbetteMi()) Jeton.ODA else Odalar.rotaOdasi(r)
        fun niyet(yolcu: Boolean, no: Int) = PendingIntent.getActivity(
            this, no,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra("rotaOdasi", oda).putExtra("rotaYolcu", yolcu),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        fun eylem(m: String, pi: PendingIntent) = Notification.Action.Builder(null as android.graphics.drawable.Icon?, m, pi).build()
        val n = Notification.Builder(this, "rota")
            .setSmallIcon(R.drawable.ikon)
            .setContentTitle("${r.liderAd.ifBlank { "Yönetici" }} rota paylaştı: ${r.ad}")
            .setContentText(listOfNotNull(
                r.ayar.saat.takeIf { it > 0 }?.let { java.text.SimpleDateFormat("d MMM EEE HH:mm", java.util.Locale("tr")).format(java.util.Date(it)) },
                Rota.mesafeMetni(r.uzunluk), r.ayar.aciklama.ifBlank { null },
            ).joinToString(" · "))
            .setAutoCancel(true)
            .setContentIntent(niyet(false, 61))
            .addAction(eylem("🏍 Sürücü olarak katıl", niyet(false, 62)))
            .addAction(eylem("👤 Yolcu olarak katıl", niyet(true, 63)))
            .build()
        try { nm.notify(60, n) } catch (e: SecurityException) { }
    }

    /** Yonetici/yetkili telefonu: odada yasakli biri varsa cikarir (en fazla 3 sn'de bir dener). */
    private fun yasakliCikar(kimlikler: Collection<String>) {
        if (!durum.value.yonetebilir) return
        val yasak = odaBilgisi.value.yasak
        val zaman = System.currentTimeMillis()
        for (kimlik in kimlikler.filter { it in yasak }) {
            if (zaman - (yasakCikarilan[kimlik] ?: 0L) < 3000) continue
            yasakCikarilan[kimlik] = zaman
            Log.i("Daltoncycles", "yasaklı odada, çıkarılıyor: $kimlik")
            yonet(CIKAR, kimlik, sessizce = true)
        }
    }

    private suspend fun yasakBekcisi(o: Room) {
        while (true) {
            delay(3000)
            yasakliCikar(o.remoteParticipants.values.mapNotNull { it.identity?.value })
        }
    }

    @Volatile private var yasaklandi = false
    private val yasakCikarilan = HashMap<String, Long>()

    /** Yasakliysam odadan kendim cikarim; yonetici telefonu da yasakliyi gorunce cikarir (yenile). */
    private fun yasakKontrol(o: OdaBilgisi) {
        val ben = oda?.localParticipant?.identity?.value.orEmpty()
        if (ben.isEmpty() || giris is Giris.Yonetici) return
        val k = getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE)
        val kayitli = k.getString(YASAKLI, null) == ben
        // Sohbet odasinin yasagi sadece o odada gecerli, grubun yasagini da silmez
        val yasakli = ben in o.yasak || (!o.yasakVar && kayitli && !Odalar.sohbetteMi())
        if (yasakli) {
            Log.i("Daltoncycles", "yasaklı: odadan çıkılıyor")
            if (!Odalar.sohbetteMi()) k.edit().putString(YASAKLI, ben).apply()
            yasaklandi = true
            kapsam.launch { try { oda?.disconnect() } catch (e: Exception) { } }
        } else if (kayitli && o.yasakVar && !Odalar.sohbetteMi()) {
            k.edit().remove(YASAKLI).apply()
            Log.i("Daltoncycles", "yasak kaldırılmış")
        }
    }

    /**
     * Oda bos acilinca (herkes cikinca bilgi silinir) yonetici telefonu son bildiklerini geri yazar:
     * liderin 24 saatten yeni rotasi ve yasak listesi.
     */
    private fun odaGeriYukle() {
        val k = getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE)
        val simdiki = odaBilgisi.value
        var yeni = simdiki
        val son = Rota.jsondan(k.getString(Odalar.sonRotaAnahtari(), null))
        if (simdiki.rota == null && son != null && son.liderAd == benimAdim && System.currentTimeMillis() - son.zaman < 24 * 3600_000L) {
            yeni = yeni.copy(rota = son)
        }
        val yasak = k.getString(SON_YASAK, null)?.let { s ->
            try { org.json.JSONObject(s).let { j -> j.keys().asSequence().associateWith { j.optString(it) } } } catch (e: Exception) { null }
        }
        if (!simdiki.yasakVar && yasak != null) yeni = yeni.copy(yasak = yasak, yasakVar = true)
        if (yeni == simdiki) return
        kapsam.launch {
            val hata = withContext(Dispatchers.IO) { OdaYazici.yaz(applicationContext) { yeni } }
            Log.i("Daltoncycles", "oda bilgisi geri yüklendi: ${hata ?: "tamam"}")
        }
    }

    private val rolDefteri = RolDefteri()

    private fun veriIsle(kimlik: String, ad: String, veri: ByteArray, konu: String? = KONUM_KONUSU) {
        if (kimlik.isEmpty()) return
        try {
            val j = org.json.JSONObject(String(veri))
            if (konu == ACIL_KONUSU) return acilIsle(kimlik, j)
            if (konu == HIZLI_KONUSU && j.optString("t") == "ses-iste") return sesIstegi(kimlik, j.optString("o"))
            if (konu == HIZLI_KONUSU) return hizliIsle(ad, j)
            when (j.optString("t")) {
                "k" -> if (rolDefteri.konumKabul(kimlik, j.optLong("s"), System.currentTimeMillis())) {
                    konumlar.value = konumlar.value + (kimlik to Konum(
                        ad, Nokta(j.getDouble("a"), j.getDouble("o")), j.optDouble("h", 0.0).toFloat(), System.currentTimeMillis(),
                    ))
                }
                "g" -> if (rolDefteri.gizle(kimlik, j.optBoolean("yolcu", true), j.optLong("s"), System.currentTimeMillis())) {
                    konumlar.value = konumlar.value - kimlik
                }
                "r" -> rolDefteri.surucu(kimlik, j.optLong("s"), System.currentTimeMillis())
            }
            roller.value = rolDefteri.roller()
        } catch (e: Exception) {
            Log.w("Daltoncycles", "bozuk konum mesajı")
        }
    }

    // ---------- Hizli mesajlar ve geride kalma ----------

    private var seciliMesaj = -1

    private fun hizliSec() {
        val ilk = seciliMesaj < 0
        seciliMesaj = (seciliMesaj + 1) % HizliMesaj.liste.size
        anons(HizliMesaj.liste[seciliMesaj] + if (ilk) ". Göndermek için geri tuşuna bas" else "")
    }

    private fun yayinla(veri: String, guvenilir: Boolean = true): Boolean {
        val o = oda ?: return false
        if (!durum.value.bagli) return false
        kapsam.launch {
            try {
                o.localParticipant.publishData(
                    veri.toByteArray(), if (guvenilir) DataPublishReliability.RELIABLE else DataPublishReliability.LOSSY, HIZLI_KONUSU,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Daltoncycles", "mesaj gönderilemedi: $e")
            }
        }
        return true
    }

    // ---------- Odanin sesleri (yoneticinin ekledigi giris/cikis sesleri herkeste calar) ----------

    /**
     * Yonetici: telefondaki sesleri odaya yayar (odada yoksa ya da zorla). Herkes: eksikleri ister.
     * Sadece yonetici yayar: yetkilinin telefonunda kalmis eski sesler yoneticininkilerin yerine gecmesin.
     */
    private suspend fun odaSesleriniEsitle(zorla: Sesler.Olay? = null) {
        if (!durum.value.bagli) return
        if (durum.value.yonetici) {
            val yeni = LinkedHashMap<Sesler.Olay, String>()
            for (o in Sesler.paylasilan) {
                if (zorla != null && o != zorla) continue
                val f = Sesler.dosya(this, o) ?: continue
                val b = withContext(Dispatchers.IO) { f.readBytes() }
                val h = Sesler.ozet(b)
                if (zorla == null && odaBilgisi.value.sesler[o.name] == h && odaBilgisi.value.sesSahibi == benimAdim) continue
                withContext(Dispatchers.IO) { Sesler.odaKaydet(this@SesServisi, o, b, h) }
                yeni[o] = h
            }
            if (yeni.isNotEmpty()) {
                val hata = withContext(Dispatchers.IO) {
                    OdaYazici.yaz(this@SesServisi) { it.copy(sesler = it.sesler + yeni.map { (o, h) -> o.name to h }, sesSahibi = benimAdim) }
                }
                // Telefonlar listeyi gorunce eksigini kendisi ister (sesIstegi): dosya sadece gerekene gider
                Log.i("Daltoncycles", "oda sesleri: ${yeni.keys.joinToString { it.name }} ${hata ?: "paylaşıldı"}")
            }
        }
        eksikSesleriIste()
    }

    /** Eksik ses gelene kadar arada bir yeniden istenir (sahibi sonradan girebilir, aktarim yarida kalabilir). */
    private suspend fun sesBekcisi() {
        while (true) { delay(15_000); eksikSesleriIste() }
    }

    private fun eksikSesleriIste() {
        if (!durum.value.bagli) return
        val simdi = System.currentTimeMillis()
        for ((ad, h) in Sesler.etkin(this, odaBilgisi.value).sesler) {
            val o = try { Sesler.Olay.valueOf(ad) } catch (e: Exception) { continue }
            if (Sesler.odaOzet(this, o) == h) continue
            // Yeni girenin baglantisi tam acilmadan giden dosya kaybolabiliyor: inmeye baslamadiysa yine iste
            if ("$ad:$h" in sesGeliyor || simdi - (sesIstendi["$ad:$h"] ?: 0L) < 14_000) continue
            sesIstendi["$ad:$h"] = simdi
            yayinla(org.json.JSONObject().put("t", "ses-iste").put("o", ad).toString())
        }
    }

    /** Biri eksik sesi istedi: yonetici (ya da sesi olan yetkili) ona gonderir. */
    private fun sesIstegi(kimden: String, ad: String) {
        if (!durum.value.yonetebilir) return
        val o = try { Sesler.Olay.valueOf(ad) } catch (e: Exception) { return }
        val h = Sesler.etkin(this, odaBilgisi.value).sesler[ad] ?: return
        if (Sesler.odaOzet(this, o) != h) return
        val is1 = "$kimden:$ad"
        if (!sesGidiyor.add(is1)) return // ayni ses ona zaten gidiyor
        kapsam.launch { try { sesGonder(o, h, listOf(kimden)) } finally { sesGidiyor -= is1 } }
    }

    private suspend fun sesGonder(o: Sesler.Olay, h: String, kime: List<String>) {
        val r = oda ?: return
        try {
            val sonuc = r.localParticipant.sendFile(
                Sesler.odaDosya(this, o),
                io.livekit.android.room.datastream.StreamBytesOptions(
                    topic = ODA_SES_KONUSU,
                    attributes = mapOf("olay" to o.name, "ozet" to h),
                    destinationIdentities = kime.map { Participant.Identity(it) },
                ),
            )
            Log.i("Daltoncycles", "oda sesi gönderimi ${o.name}: ${sonuc.exceptionOrNull() ?: "tamam"}")
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            Log.w("Daltoncycles", "oda sesi gönderilemedi: $e")
        }
    }

    /** Yonetici sesi sildi: odadan da kalksin, herkes kendi sesine/sozlu anonsa doner. */
    private fun odaSesiniSil(o: Sesler.Olay) {
        if (!durum.value.yonetebilir || !odaBilgisi.value.sesler.containsKey(o.name)) return
        kapsam.launch(Dispatchers.IO) { OdaYazici.yaz(this@SesServisi) { it.copy(sesler = it.sesler - o.name) } }
    }

    // ---------- Mola ----------
    private var molaIsi: Job? = null

    /** "Mola verelim": herkese gider; her telefon 30 sn durunca "mola verildi" der. */
    private fun molaIste() {
        if (!yayinla(org.json.JSONObject().put("t", "mola").toString())) return anons("Sohbete bağlı değilsin")
        Log.i("Daltoncycles", "mola istendi")
        mesajEkle(GelenMesaj("Sen", "Mola verelim ☕", System.currentTimeMillis()))
        anons("Mola isteği gönderildi")
        UyariActivity.ac(this, "mola", benimAdim.ifEmpty { "Sen" })
        molaTakibi()
    }

    private fun molaTakibi() {
        molaIsi?.cancel()
        val t = MolaTakip(System.currentTimeMillis())
        molaDurumu.value = "istendi"
        molaIsi = kapsam.launch {
            var konum = false
            try {
                if (KonumTakip.izinVar(this@SesServisi)) konum = KonumTakip.baslat(applicationContext)
                while (true) {
                    kotlinx.coroutines.delay(1000)
                    val hiz = KonumTakip.hizKmh?.takeIf { System.currentTimeMillis() - KonumTakip.hizZamani < 8000 }
                        ?: if (KonumTakip.benim.value != null) 0f else null
                    when (t.guncelle(hiz, System.currentTimeMillis())) {
                        MolaTakip.Olay.VERILDI -> {
                            molaDurumu.value = "molada"
                            Log.i("Daltoncycles", "mola verildi")
                            anons("Mola verildi. İyi dinlenmeler")
                            mesajEkle(GelenMesaj("Mola", "Mola verildi ☕", System.currentTimeMillis()))
                        }
                        MolaTakip.Olay.BITTI -> {
                            val s = t.sureMetni(System.currentTimeMillis())
                            Log.i("Daltoncycles", "mola bitti: $s")
                            anons("Mola bitti, $s sürdü. Kazasız sürüşler")
                            molaDurumu.value = null
                            break
                        }
                        MolaTakip.Olay.DUSTU -> { molaDurumu.value = null; break }
                        null -> {}
                    }
                }
            } finally {
                if (konum) KonumTakip.birak()
            }
        }
    }

    /** Lider "Rotaya başla"ya bastı: herkese "Kazasız sürüşler" gider. */
    private fun rotaBaslat() {
        val r = rota.value ?: return anons("Önce bir rota gönder")
        if (!yayinla(org.json.JSONObject().put("t", "basla").put("r", r.ad).put("z", r.zaman).toString())) return anons("Sohbete bağlı değilsin")
        Log.i("Daltoncycles", "rota başladı: ${r.ad}")
        baslaGoster(r.ad, r.zaman, benimAdim)
    }

    private fun baslaGoster(rotaAdi: String, zaman: Long, kimden: String) {
        rotaBasladi.value = zaman
        baslaMesaji.value = BaslaMesaji(rotaAdi, kimden, System.currentTimeMillis())
        titret()
        anons("Kazasız sürüşler! $rotaAdi rotası başladı")
        saatBildirim("Kazasız sürüşler!", "$rotaAdi rotası başladı")
    }

    private fun hizliGonder(i: Int) {
        val metin = HizliMesaj.liste.getOrNull(i) ?: return anons("Önce ileri tuşuyla bir mesaj seç")
        if (!yayinla(HizliMesaj.json(i))) return anons("Sohbete bağlı değilsin")
        Log.i("Daltoncycles", "hızlı mesaj gönderildi: $metin")
        anons("Gönderildi: $metin")
    }

    /** Sohbetten cikilirken motorun durdugu yer (konum biliniyorsa). */
    private fun parkEt() {
        if (!durum.value.acik || Rol.yolcuMu(this)) return
        KonumTakip.benim.value?.let { Motorum.parkKaydet(this, it) }
    }

    // ---------- Benzin ve sarj ----------

    /** Gruba gidecek benzin haberi; baglanti zayifken kaybolmasin diye gidene kadar bekler. */
    private var bekleyenBenzin: Int? = null

    private suspend fun benzinBak(o: Room) {
        val seviye = Benzin.yeniUyari(this)
        if (seviye != 0) {
            val km = Benzin.kalanKm(this)
            anons(if (seviye == 2) "Benzin bitmek üzere, hemen benzin al" else "Benzin azalıyor, yaklaşık $km kilometre kaldı")
            titret()
            if (getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).getBoolean(Benzin.GRUBA, false)) bekleyenBenzin = km
        }
        val km = bekleyenBenzin ?: return
        // Bu arada depo doldurulduysa haber iptal
        if (Benzin.kalanKm(this) > km) { bekleyenBenzin = null; return }
        if (gruba(o, org.json.JSONObject().put("t", "benzin").put("km", km).toString())) bekleyenBenzin = null
    }

    /** Yalnizca baglanti saglamken ve odada biri varken gonderir; gittiyse true. */
    private suspend fun gruba(o: Room, veri: String): Boolean {
        if (!durum.value.bagli || o.state != Room.State.CONNECTED || o.remoteParticipants.isEmpty()) return false
        return try {
            o.localParticipant.publishData(veri.toByteArray(), DataPublishReliability.RELIABLE, HIZLI_KONUSU)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Daltoncycles", "mesaj gönderilemedi: $e")
            false
        }
    }

    private var pilUyarildi = false
    private var pilZamani = 0L

    /** Sarj %15'in altina inince bir kez gruba haber verilir; sarja takilinca ya da %20'yi gecince sifirlanir. */
    private suspend fun pilBak(o: Room) {
        val simdi = System.currentTimeMillis()
        if (testPil == null && simdi - pilZamani < 30_000) return
        pilZamani = simdi
        val (yuzde, sarjda) = testPil?.let { it to false } ?: run {
            val i = registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
            val ust = i.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100)
            val y = i.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1)
            if (y < 0 || ust <= 0) return
            y * 100 / ust to (i.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) != 0)
        }
        if (sarjda || yuzde >= 20) { pilUyarildi = false; return }
        if (yuzde >= 15 || pilUyarildi) return
        if (!getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).getBoolean(PIL_GRUBA, true)) return
        // Gidemediyse (kimse yok, baglanti zayif) bayrak kalkmaz: sonra yeniden denenir
        if (!gruba(o, org.json.JSONObject().put("t", "pil").put("y", yuzde).toString())) return
        pilUyarildi = true
        anons("Telefonunun şarjı yüzde $yuzde, gruba haber verildi")
    }

    private fun benLider(): Boolean {
        val r = rota.value
        return if (r != null) r.liderAd == benimAdim else giris is Giris.Yonetici
    }

    private var liderOnceki: Nokta? = null
    private var liderYon: Pair<Double, Double>? = null
    private val onKontrol = GerideKontrol(esik = 150.0, geriDonus = 75.0, sureMs = 15_000)

    private fun gerideBak(o: Room, n: Nokta, gk: GerideKontrol) {
        if (benLider()) return
        // Liderin belirledigi mesafe (oda bilgisinde herkese gelir), aninda gecerli
        val ra = rotaAyari()
        if (ra != null && ra.geride <= 0) return
        val e = (ra?.geride ?: odaBilgisi.value.geride).coerceIn(100, 3000).toDouble()
        gk.esik = e; gk.geriDonus = e * 0.5
        onKontrol.esik = e; onKontrol.geriDonus = e * 0.5
        val r = rota.value
        val lider = durum.value.kisiler.firstOrNull { !it.ben && if (r != null) it.ad == r.liderAd else it.yonetici } ?: return
        val lk = konumlar.value[lider.kimlik]?.takeIf { System.currentTimeMillis() - it.zaman < 60_000 } ?: return
        val k = 111_320.0
        // Liderin gidis yonu: son 15 m'den fazla ilerlemesinden
        val once = liderOnceki
        if (once == null) liderOnceki = lk.nokta
        else if (Rota.mesafe(once, lk.nokta) >= 15) {
            val dx = (lk.nokta.lon - once.lon) * Math.cos(Math.toRadians(once.lat)) * k
            val dy = (lk.nokta.lat - once.lat) * k
            val u = Math.hypot(dx, dy)
            liderYon = dx / u to dy / u
            liderOnceki = lk.nokta
        }
        val mx = (n.lon - lk.nokta.lon) * Math.cos(Math.toRadians(n.lat)) * k
        val my = (n.lat - lk.nokta.lat) * k
        val yon = liderYon
        val ileri = if (yon != null) mx * yon.first + my * yon.second else 0.0   // artı: liderin onundeyim
        val onde = yon != null && ileri > 0
        val toplam = Rota.mesafe(n, lk.nokta)
        // Grubun onune gectiysem geride kalmis sayilmam; geride kaldiysam liderle aramdaki mesafe
        val geriMesafe = if (onde) 0.0 else toplam
        val onMesafe = if (onde) ileri else 0.0
        when (onKontrol.guncelle(onMesafe, System.currentTimeMillis())) {
            GerideKontrol.Olay.GERIDE -> {
                Log.i("Daltoncycles", "grubun önüne geçtim: ${onMesafe.toInt()} m")
                anons("Lütfen yavaşla, gruptan ${Rota.mesafeMetni(onMesafe)} önüne geçtin")
                UyariActivity.ac(this, "yavasla_ben", "")
                titret()
            }
            else -> {}
        }
        when (gk.guncelle(geriMesafe, System.currentTimeMillis())) {
            GerideKontrol.Olay.GERIDE -> {
                Log.i("Daltoncycles", "geride kaldım: ${geriMesafe.toInt()} m")
                anons("Gruptan ${Rota.mesafeMetni(geriMesafe)} geride kaldın, yetişmeye çalış")
                yayinla(org.json.JSONObject().put("t", "geride").put("m", geriMesafe).toString())
            }
            GerideKontrol.Olay.YETISTI -> {
                anons("Gruba yetiştin")
                yayinla(org.json.JSONObject().put("t", "yetisti").toString())
            }
            null -> {}
        }
    }

    private fun hizliIsle(ad: String, j: org.json.JSONObject) {
        when (j.optString("t")) {
            "m" -> HizliMesaj.liste.getOrNull(j.optInt("i", -1))?.let {
                mesajEkle(GelenMesaj(ad, it, System.currentTimeMillis()))
                titret()
                anons("$ad: $it")
                saatBildirim(ad, it)
            }
            "geride" -> {
                anons("Lütfen yavaşlayın, $ad geride kaldı")
                UyariActivity.ac(this, "yavasla", ad)
                titret()
                saatBildirim("$ad geride kaldı", "Lütfen yavaşlayın")
            }
            "cz" -> CekmeyenYerler.mesajdan(j).forEach { YolIzleyici.cekmeyenEkle(applicationContext, it) }
            "fis" -> if (j.optInt("a") == 1) {
                fisildayan.value = ad
                anons("$ad sana fısıldıyor, sadece sen duyuyorsun")
            } else if (fisildayan.value == ad) {
                fisildayan.value = null
            }
            "yetisti" -> if (benLider()) anons("$ad gruba yetişti")
            "benzin" -> {
                val km = j.optInt("km").coerceIn(0, 999)
                mesajEkle(GelenMesaj(ad, "⛽ Benzini azaldı (yaklaşık $km km)", System.currentTimeMillis()))
                titret()
                anons("$ad benzini azalıyor, yaklaşık $km kilometre kaldı")
                saatBildirim(ad, "Benzini azaldı")
            }
            "pil" -> {
                val y = j.optInt("y").coerceIn(0, 100)
                mesajEkle(GelenMesaj(ad, "🔋 Telefonunun şarjı %$y", System.currentTimeMillis()))
                titret()
                anons("$ad telefonunun şarjı azaldı, yüzde $y. Haritadan kaybolabilir")
                saatBildirim(ad, "Şarjı azaldı")
            }
            "mola" -> {
                mesajEkle(GelenMesaj(ad, "Mola verelim ☕", System.currentTimeMillis()))
                titret()
                anons("$ad mola vermek istiyor")
                UyariActivity.ac(this, "mola", ad)
                saatBildirim(ad, "Mola verelim")
                molaTakibi()
            }
            "basla" -> baslaGoster(j.optString("r").ifEmpty { rota.value?.ad ?: "Rota" }, j.optLong("z", rota.value?.zaman ?: 0L), ad)
        }
    }

    // ---------- Yol: cekmeyen yerler, aile linki, akilli saat ----------

    private var yolIsleri: List<Job> = emptyList()
    /** Koptugum ve henuz gruba bildirmedigim yerler. */
    private val bekleyenCekmeyen = ArrayList<Nokta>()

    /** Baglanti koptu: bulundugum yeri cekmeyen yer olarak kaydet. */
    private fun cekmedi() {
        if (!KonumTakip.izinVar(this)) return
        val n = KonumTakip.benim.value ?: return
        val hiz = KonumTakip.hizKmh?.takeIf { System.currentTimeMillis() - KonumTakip.hizZamani < 10_000 }
        // Dururken kopma (evde, kafede) yol bilgisi degil
        if (hiz != null && hiz < 10f && cekmeyenTestHiz == null) return
        if (YolIzleyici.cekmeyenEkle(applicationContext, n)) {
            Log.i("Daltoncycles", "çekmeyen yer kaydedildi: %.4f,%.4f".format(java.util.Locale.US, n.lat, n.lon))
            synchronized(bekleyenCekmeyen) { bekleyenCekmeyen.add(n) }
        }
    }

    /** Baglanti gelince koptugum yerleri gruba bildir; herkes kendi listesine ekler. */
    private fun cekmeyenPaylas() {
        val l = synchronized(bekleyenCekmeyen) { bekleyenCekmeyen.toList().also { bekleyenCekmeyen.clear() } }
        if (l.isEmpty()) return
        if (!yayinla(CekmeyenYerler.mesaj(l.takeLast(20)))) synchronized(bekleyenCekmeyen) { bekleyenCekmeyen.addAll(0, l) }
        else Log.i("Daltoncycles", "çekmeyen yerler gruba bildirildi: ${l.size}")
    }

    /** Aile linki aciksa konumu 5 sn'de bir aile sayfasina yazar. */
    private suspend fun aileIzle() {
        AileLink.yukle(applicationContext)
        delay(6000)
        var konum = false
        try {
            while (true) {
                if (AileLink.durum.value != null) {
                    if (!konum && KonumTakip.izinVar(this)) konum = KonumTakip.baslat(applicationContext)
                    val n = KonumTakip.benim.value
                    if (n != null) {
                        val hiz = KonumTakip.hizKmh?.takeIf { System.currentTimeMillis() - KonumTakip.hizZamani < 10_000 } ?: 0f
                        withContext(Dispatchers.IO) { AileLink.gonder(applicationContext, n, hiz) }
                    }
                } else if (konum) {
                    KonumTakip.birak()
                    konum = false
                }
                delay(5000)
            }
        } finally {
            if (konum) KonumTakip.birak()
        }
    }

    /**
     * Akilli saatte gorunsun diye kisa, kaydirilabilir bildirim (saat titrer).
     * Telefonda ses cikarmaz; 1 dakika sonra kendiliginden kalkar.
     */
    /**
     * Kaza icin saate ayri, tek seferlik bildirim. Huawei/Samsung saat uygulamalari "alarm" turundeki
     * ve her saniye guncellenen bildirimleri cogu zaman saate aktarmaz; bu normal mesaj gibi gider.
     */
    private fun saatKaza(baslik: String, metin: String, iyiyim: Boolean, no: Int = SAAT_BILDIRIM_NO + 1) {
        if (!getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).getBoolean(SAAT_BILDIRIM, false) || true) return // saat bildirimi kaldirildi
        val y = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        saatKanali(y)
        val b = androidx.core.app.NotificationCompat.Builder(this, "uyari")
            .setSmallIcon(R.drawable.i_bildirim)
            .setContentTitle(baslik)
            .setContentText(metin)
            .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(metin))
            .setAutoCancel(true)
            .setTimeoutAfter(10 * 60_000)
            .setColor(0xFFFF3B30.toInt())
            .setCategory(androidx.core.app.NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(PendingIntent.getActivity(this, 44, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
        if (iyiyim) b.addAction(0, "İyiyim", pi(KAZA_IPTAL, 45))
        try {
            y.notify(no, b.build())
            Log.i("Daltoncycles", "saat bildirimi: $baslik")
        } catch (e: SecurityException) { }
    }

    private fun saatKanali(y: NotificationManager) {
        y.createNotificationChannel(
            NotificationChannel("uyari", "Grup uyarıları (akıllı saat)", NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null, null)
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 300, 150, 300)
            },
        )
    }

    private fun saatBildirim(baslik: String, metin: String) {
        if (!getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).getBoolean(SAAT_BILDIRIM, false) || true) return // saat bildirimi kaldirildi
        val y = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        y.createNotificationChannel(
            NotificationChannel("uyari", "Grup uyarıları (akıllı saat)", NotificationManager.IMPORTANCE_DEFAULT).apply {
                setSound(null, null)
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 300, 150, 300)
            },
        )
        val b = androidx.core.app.NotificationCompat.Builder(this, "uyari")
            .setSmallIcon(R.drawable.i_bildirim)
            .setContentTitle(baslik)
            .setContentText(metin)
            .setAutoCancel(true)
            .setTimeoutAfter(60_000)
            .setColor(0xFFFFC93C.toInt())
            .setCategory(androidx.core.app.NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE))
            .addAction(0, if (durum.value.sessiz) "Mikrofonu aç" else "Mikrofonu kapat", pi(SESSIZ, 1))
        try {
            y.notify(SAAT_BILDIRIM_NO, b.build())
        } catch (e: SecurityException) { }
    }

    /**
     * Medya oturumu sohbet boyunca acik kalsin: akilli saatin muzik kontrolu (oynat/duraklat = mikrofon,
     * ileri/geri = hizli mesaj sec/gonder) ve kulaklik dugmeleri Android Auto olmadan da calisir.
     */
    private fun medyaOturumu() {
        try {
            startService(Intent(this, MedyaServisi::class.java))
        } catch (e: Exception) {
            Log.w("Daltoncycles", "medya oturumu açılamadı: $e")
        }
    }

    // ---------- Fisilti ----------

    private fun fisildaBasla(kimlik: String) {
        val o = oda ?: return
        if (!durum.value.bagli) return anons("Sohbete bağlı değilsin")
        val k = durum.value.kisiler.firstOrNull { it.kimlik == kimlik && !it.ben } ?: return
        fisilti.value = k
        fisiltiUygula(o)
        kapsam.launch {
            try {
                o.localParticipant.publishData(Fisilti.mesaj(true).toByteArray(), DataPublishReliability.RELIABLE, HIZLI_KONUSU, listOf(Participant.Identity(kimlik)))
            } catch (e: CancellationException) { throw e } catch (e: Exception) { }
        }
        Log.i("Daltoncycles", "fısıltı başladı: ${k.ad}")
        anons("Sadece ${k.ad} duyuyor")
        if (durum.value.sessiz) sessizDegistir()
    }

    /** Fisilti aciksa mikrofonu sadece hedef dinleyebilir; degilse herkes. */
    private fun fisiltiUygula(o: Room) {
        val k = fisilti.value
        try {
            if (k == null) o.localParticipant.setTrackSubscriptionPermissions(true)
            else {
                // SDK kimlik ve sid'in ikisini de bekliyor (biri bos kalirsa cokuyor)
                val sid = o.remoteParticipants.values.firstOrNull { it.identity?.value == k.kimlik }?.sid?.value ?: return fisildaBitir(duyur = true)
                o.localParticipant.setTrackSubscriptionPermissions(
                    false, listOf(ParticipantTrackPermission(participantIdentity = k.kimlik, participantSid = sid, allTracksAllowed = true)),
                )
            }
        } catch (e: Exception) {
            Log.w("Daltoncycles", "fısıltı izni ayarlanamadı: $e")
        }
    }

    private fun fisildaBitir(duyur: Boolean) {
        val k = fisilti.value ?: return
        fisilti.value = null
        val o = oda
        if (o != null && durum.value.bagli) {
            fisiltiUygula(o)
            kapsam.launch {
                try {
                    o.localParticipant.publishData(Fisilti.mesaj(false).toByteArray(), DataPublishReliability.RELIABLE, HIZLI_KONUSU, listOf(Participant.Identity(k.kimlik)))
                } catch (e: CancellationException) { throw e } catch (e: Exception) { }
            }
        }
        Log.i("Daltoncycles", "fısıltı bitti")
        if (duyur) anons("Fısıltı bitti, herkes duyuyor")
    }

    // ---------- Ses esitleme ve hiza gore ses ----------

    private val sesDengesi = SesDengesi()
    /** kimlik -> (iz, uygulanan kazanc) */
    private val sesUygulanan = HashMap<String, Pair<Int, Float>>()

    private suspend fun sesDengele(o: Room) {
        sesUygulanan.clear()
        val k = getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE)
        while (true) {
            val esitle = k.getBoolean(SES_ESITLE, true)
            val hizAcik = k.getBoolean(HIZ_SES, true)
            val hiz = KonumTakip.hizKmh?.takeIf { System.currentTimeMillis() - KonumTakip.hizZamani < 6000 }
            val hk = if (hizAcik) SesDengesi.hizKazanci(hiz, k.getInt(HIZ_SES_EN, 20) / 10f) else 1f
            val yeni = HashMap<String, Float>()
            for (p in o.remoteParticipants.values) {
                val kimlik = p.identity?.value ?: continue
                if (p.isSpeaking) sesDengesi.olc(kimlik, p.audioLevel)
                val iz = p.audioTrackPublications.firstNotNullOfOrNull { it.second as? RemoteAudioTrack } ?: continue
                val hedef = ((if (esitle) sesDengesi.kazanc(kimlik) else 1f) * hk).coerceIn(0.3f, 6f)
                val onceki = sesUygulanan[kimlik]
                val izNo = System.identityHashCode(iz)
                if (onceki == null || onceki.first != izNo || kotlin.math.abs(onceki.second - hedef) > 0.05f) {
                    try {
                        iz.setVolume(hedef.toDouble())
                        sesUygulanan[kimlik] = izNo to hedef
                    } catch (e: Exception) { }
                }
                yeni[kimlik] = sesUygulanan[kimlik]?.second ?: 1f
            }
            if (yeni != sesKazanclari.value) sesKazanclari.value = yeni
            delay(250)
        }
    }

    // ---------- Kaza uyarisi ----------

    private var kazaIsi: Job? = null
    private var geriSayim: Job? = null
    private var smsGitti = false
    private var prova = false
    private var yardim = false

    private fun kazaAcik() = rotaAyari()?.kaza ?: getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).getBoolean(KAZA_ACIK, true)

    /** Ivme olcer + GPS hizi ile kaza izler. Servis acik kaldikca (baglanti kopsa da) calisir. */
    private suspend fun kazaIzle() {
        // Mikrofon ve ses kanali otursun (ayni anda baslatmak WebRTC'yi zorluyor)
        delay(8000)
        val sm = getSystemService(android.hardware.SensorManager::class.java) ?: return
        val algilayici = sm.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER) ?: return
        val d = KazaDedektoru()
        val kayit = getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE)
        val dinleyici = object : android.hardware.SensorEventListener {
            override fun onSensorChanged(e: android.hardware.SensorEvent) {
                val v = e.values
                val g = kotlin.math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]) / 9.81f
                if (d.ivme(g, System.currentTimeMillis())) Log.i("Daltoncycles", "kaza şüphesi: %.1f g".format(g))
            }
            override fun onAccuracyChanged(s: android.hardware.Sensor?, a: Int) {}
        }
        var izliyor = false
        var konum = false
        try {
            while (true) {
                val acik = kazaAcik() && KonumTakip.izinVar(this)
                if (acik && !izliyor) {
                    konum = KonumTakip.baslat(applicationContext)
                    sm.registerListener(dinleyici, algilayici, android.hardware.SensorManager.SENSOR_DELAY_GAME)
                    izliyor = true
                    Log.i("Daltoncycles", "kaza izleme açık")
                } else if (!acik && izliyor) {
                    sm.unregisterListener(dinleyici)
                    if (konum) KonumTakip.birak()
                    konum = false
                    izliyor = false
                }
                d.minHiz = kayit.getInt(KAZA_HIZ, 40).toFloat()
                val simdi = System.currentTimeMillis()
                val h = KonumTakip.hizKmh
                if (h != null && simdi - KonumTakip.hizZamani < 3000) d.hiz(h, simdi)
                if (izliyor && d.kontrol(simdi)) kazaBasla("%.1f g".format(d.darbeG))
                delay(1000)
            }
        } finally {
            sm.unregisterListener(dinleyici)
            if (konum) KonumTakip.birak()
        }
    }

    private fun titret() {
        try {
            val v = getSystemService(android.os.Vibrator::class.java)
            v?.vibrate(android.os.VibrationEffect.createWaveform(longArrayOf(0, 600, 300, 600), -1))
        } catch (e: Exception) { }
    }

    private fun kazaBasla(neden: String, prova: Boolean = false) {
        if (kaza.value != null) return
        Log.i("Daltoncycles", "kaza algılandı: $neden")
        smsGitti = false
        this.prova = prova
        this.yardim = false
        val on = if (prova) "Prova. " else ""
        sesTusuDinle()
        geriSayim = kapsam.launch {
            val toplam = ((if (prova) provaSureMs else kazaSureMs) / 1000).toInt()
            saatKaza(
                (if (prova) "PROVA: " else "") + "Kaza algılandı!",
                if (prova) "Prova: kimseye mesaj gitmez. İptal için interkomda sesi aç ya da kıs."
                else "$toplam sn içinde iptal etmezsen gruba ve acil kişilere haber verilecek. İyiysen interkomda sesi aç ya da kıs.",
                iyiyim = true,
            )
            for (kalan in toplam downTo 1) {
                kaza.value = KazaDurumu(kalan, false, prova)
                acilBildirim(
                    (if (prova) "PROVA: " else "") + "Kaza algılandı! $kalan sn",
                    "İyiysen İyiyim'e dokun ya da interkomda sesi aç veya kıs. Yoksa gruba haber verilecek.",
                    iptal = true,
                )
                if (kalan == toplam || kalan % 10 == 0) {
                    titret()
                    anons("${on}Kaza algılandı. İyiysen interkomda sesi aç ya da kıs. $kalan saniye sonra gruba haber verilecek.")
                }
                delay(1000)
            }
            sesTusuBirak()
            kazaGonder()
        }
    }

    private suspend fun kazaGonder() {
        val n = KonumTakip.benim.value
        val prova = this.prova
        kaza.value = KazaDurumu(0, true, prova)
        if (prova) {
            // Prova: kimseye SMS, arama, grup mesaji gitmez; sadece ne olacagi anlatilir.
            Log.i("Daltoncycles", "kaza provası tamam: mesaj gönderilmedi")
            acilBildirim("PROVA bitti", "Gerçek kazada şimdi gruba ve acil kişilere haber gider. İyiyim'e dokun.", iptal = true)
            anons("Prova bitti. Gerçek kazada şimdi gruba ve acil kişilere haber gider, ilk numara aranır. Kimseye mesaj gönderilmedi.")
            saatKaza("PROVA bitti", "Kimseye mesaj gönderilmedi.", iyiyim = true)
            return
        }
        acilBildirim("Gruba kaza uyarısı gönderildi", "Yanlış alarmsa İyiyim'e dokun", iptal = true)
        anons("Gruba haber verildi")
        saatKaza("Haber verildi", "Gruba ve acil kişilere haber verildi. Yanlış alarmsa İyiyim'e dokun.", iyiyim = true)
        // Mikrofon acilsin: grup sesini duysun, 15 sn kayit alinsin
        if (durum.value.sessiz && durum.value.bagli) sessizDegistir()
        val taban = giris?.let { Aile.taban(Adres.etkin(applicationContext, it.sunucu)) }
        val kayitId = KazaKaydi.kimlik()
        val kayitLink = taban?.let { KazaKaydi.link(it, kayitId) }
        val ad = benimAdim.ifEmpty { "Grup üyesi" }
        // Acil kisilere SMS (internet olmasa da gider)
        val teller = acilTelefonlar()
        smsGitti = teller.map { smsGonder(it, KazaMesaji.sms(ad, n, kayitLink)) }.any { it }
        if (taban != null) kapsam.launch { kazaKaydiAl(taban, kayitId) }
        // Ilk acil kisiyi ara (SMS'ler gitsin diye birkac saniye sonra)
        val aransin = false // kaza aramasi kaldirildi (Play surumunde SMS yok)
        if (teller.isNotEmpty() && aransin) {
            kapsam.launch {
                delay(aramaGecikmeMs)
                if (kaza.value?.gonderildi == true) ara(teller[0])
            }
        }
        // Gruba: baglanti varsa hemen, yoksa 10 dakika boyunca denemeye devam
        val mesaj = Motorum.kartEkle(this, KazaMesaji.json(benimAdim, n, kayitLink)).toByteArray()
        acilYayinla(mesaj, "kaza bildirildi")
    }

    /** Acil yardim dugmesi: gruba hemen "acil durum var" + konum (SMS/arama yok). */
    private fun yardimIste() {
        if (kaza.value != null) return
        if (!durum.value.bagli) {
            anons("Kanala bağlı değilsin, acil mesaj gönderilemedi")
            return
        }
        prova = false
        yardim = true
        smsGitti = false
        kaza.value = KazaDurumu(0, true, yardim = true)
        acilBildirim("Gruba acil yardım mesajı gitti", "Sorun çözülünce 'Sorun çözüldü'ye dokun", iptal = true,
            tamEkran = Intent(this, UyariActivity::class.java).putExtra("tur", "acil_ben").putExtra("ad", benimAdim))
        UyariActivity.ac(this, "acil_ben", benimAdim)
        anons("Gruba acil yardım mesajı gitti")
        if (durum.value.sessiz) sessizDegistir()
        val mesaj = Motorum.kartEkle(this, KazaMesaji.yardim(benimAdim, KonumTakip.benim.value)).toByteArray()
        kapsam.launch { acilYayinla(mesaj, "acil yardım bildirildi") }
    }

    private suspend fun acilYayinla(mesaj: ByteArray, gunluk: String) {
        val son = System.currentTimeMillis() + 10 * 60_000
        while (System.currentTimeMillis() < son && kaza.value?.gonderildi == true) {
            val o = oda
            if (o != null && durum.value.bagli) {
                try {
                    o.localParticipant.publishData(mesaj, DataPublishReliability.RELIABLE, ACIL_KONUSU)
                    Log.i("Daltoncycles", gunluk)
                    return
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("Daltoncycles", "kaza uyarısı gönderilemedi: $e")
                }
            }
            delay(3000)
        }
    }

    private fun acilTelefonlar(): List<String> {
        val k = getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE)
        return listOf(ACIL_TELEFON, ACIL_TELEFON2, ACIL_TELEFON3).mapNotNull { KazaMesaji.numara(k.getString(it, null)) }.distinct()
    }

    /** 15 sn kayit al, aile sayfasina yukle (internet yoksa 10 dk denemeye devam). */
    private suspend fun kazaKaydiAl(taban: String, id: String) {
        val pcm = KazaKaydi.kaydet(oda, kayitSn)
        if (pcm.isEmpty()) return
        val wav = KazaKaydi.wav(pcm)
        val son = System.currentTimeMillis() + 10 * 60_000
        while (System.currentTimeMillis() < son) {
            if (withContext(Dispatchers.IO) { KazaKaydi.yukle(applicationContext, taban, id, wav) }) return
            delay(10_000)
        }
    }

    @android.annotation.SuppressLint("MissingPermission")
    private fun ara(tel: String) {
        aramaYapici?.let { it(tel); return }
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.CALL_PHONE) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            Log.w("Daltoncycles", "arama izni yok")
            return
        }
        try {
            getSystemService(android.telecom.TelecomManager::class.java)
                .placeCall(android.net.Uri.fromParts("tel", tel, null), android.os.Bundle())
            Log.i("Daltoncycles", "acil kişi aranıyor")
        } catch (e: Exception) {
            Log.e("Daltoncycles", "arama yapılamadı", e)
        }
    }

    private fun smsGonder(tel: String, metin: String): Boolean {
        smsGonderici?.let { it(tel, metin); return true }
        if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.SEND_SMS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            Log.w("Daltoncycles", "SMS izni yok")
            return false
        }
        return try {
            val sm = if (Build.VERSION.SDK_INT >= 31) getSystemService(android.telephony.SmsManager::class.java)
            else @Suppress("DEPRECATION") android.telephony.SmsManager.getDefault()
            sm.sendMultipartTextMessage(tel, null, sm.divideMessage(metin), null, null)
            Log.i("Daltoncycles", "acil SMS gönderildi")
            true
        } catch (e: Exception) {
            Log.e("Daltoncycles", "SMS gönderilemedi", e)
            false
        }
    }

    /** Geri sayimda interkomun ses ac/kis tusu (telefon sesini degistirir) uyariyi iptal eder. */
    private var sesTusu: android.content.BroadcastReceiver? = null

    private fun sesTusuDinle() {
        sesTusuBirak()
        val r = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) {
                val yeni = i?.getIntExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", -1) ?: -1
                val eski = i?.getIntExtra("android.media.EXTRA_PREV_VOLUME_STREAM_VALUE", -1) ?: -1
                if (yeni != eski && kaza.value?.gonderildi == false) {
                    Log.i("Daltoncycles", "kaza: ses tuşu ile iptal")
                    kazaIptal()
                }
            }
        }
        ContextCompat.registerReceiver(this, r, android.content.IntentFilter("android.media.VOLUME_CHANGED_ACTION"), ContextCompat.RECEIVER_EXPORTED)
        sesTusu = r
    }

    private fun sesTusuBirak() {
        sesTusu?.let { try { unregisterReceiver(it) } catch (e: Exception) { } }
        sesTusu = null
    }

    private fun kazaIptal() {
        val k = kaza.value ?: return
        sesTusuBirak()
        val prova = this.prova
        val yardim = this.yardim
        geriSayim?.cancel()
        kaza.value = null
        acilBildirimKapat()
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).cancel(SAAT_BILDIRIM_NO + 1)
        if (k.gonderildi && prova) {
            Log.i("Daltoncycles", "kaza provası bitti")
            anons("Prova bitti")
        } else if (k.gonderildi) {
            Log.i("Daltoncycles", "kaza: iyiyim gönderiliyor")
            kapsam.launch {
                try {
                    oda?.localParticipant?.publishData(KazaMesaji.iyi(benimAdim).toByteArray(), DataPublishReliability.RELIABLE, ACIL_KONUSU)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) { }
            }
            if (smsGitti) acilTelefonlar().forEach { smsGonder(it, KazaMesaji.iyiSms(benimAdim.ifEmpty { "Grup üyesi" })) }
            anons(if (yardim) "Gruba sorunun çözüldüğü bildirildi" else "Gruba iyi olduğun bildirildi")
        } else {
            Log.i("Daltoncycles", "kaza uyarısı iptal edildi")
            anons(if (prova) "Prova iptal edildi" else "Kaza uyarısı iptal edildi")
        }
        this.prova = false
        this.yardim = false
    }

    private fun acilIsle(kimlik: String, j: org.json.JSONObject) {
        val ad = j.optString("ad").ifEmpty { "Biri" }
        when (j.optString("t")) {
            "kaza", "yardim" -> {
                val n = if (j.has("a")) Nokta(j.getDouble("a"), j.getDouble("o")) else null
                val p = j.optInt("p") == 1
                val y = j.optString("t") == "yardim"
                val kan = j.optString("kan").take(40)
                val yakin = j.optString("yn").take(40)
                val tel = j.optString("yt").filter { it.isDigit() || it == '+' }.take(20)
                val kart = listOfNotNull(
                    kan.takeIf { it.isNotEmpty() }?.let { "Kan grubu: $it" },
                    (yakin + " " + tel).trim().takeIf { it.isNotEmpty() }?.let { "Yakını: $it" },
                ).joinToString("\n")
                acil.value = acil.value + (kimlik to AcilDurum(ad, n, System.currentTimeMillis(), p, y, kart, tel))
                titret()
                if (!p) UyariActivity.ac(this, if (y) "acil" else "kaza", ad, kart, tel)
                val baslik = when {
                    p -> "PROVA: $ad kaza provası yapıyor"
                    y -> "🆘 $ad acil yardım istiyor"
                    else -> "⚠ $ad kaza yapmış olabilir"
                }
                when {
                    p -> anons("Prova. $ad kaza provası yapıyor, gerçek değil.")
                    y -> anons("Dikkat! $ad acil yardım istiyor. Konumu haritada.")
                    else -> anons("Dikkat! $ad kaza yapmış olabilir. Konumu haritada.")
                }
                saatKaza(baslik, if (n != null) "Konumu telefonda haritada." else "Konumu bilinmiyor.", iyiyim = false, no = SAAT_BILDIRIM_NO + 2)
                acilBildirim(
                    baslik,
                    (if (n != null) "Konumunu görmek için dokun." else "Konumu bilinmiyor.") +
                        (if (j.has("k")) " Ses kaydı birkaç saniye içinde hazır olur." else "") +
                        (if (kart.isNotEmpty()) "\n$kart" else ""),
                    iptal = false, kimlik = kimlik, nokta = n, kayit = j.optString("k").ifEmpty { null },
                    tamEkran = if (p) null else Intent(this, UyariActivity::class.java).putExtra("tur", if (y) "acil" else "kaza").putExtra("ad", ad)
                        .putExtra("kart", kart).putExtra("tel", tel),
                )
            }
            "iyi" -> {
                if (acil.value.containsKey(kimlik)) {
                    val eski = acil.value[kimlik]
                    acil.value = acil.value - kimlik
                    anons(if (eski?.prova == true || j.optInt("p") == 1) "$ad provayı bitirdi" else if (eski?.yardim == true) "$ad sorunun çözüldüğünü bildirdi" else "$ad iyi olduğunu bildirdi")
                    if (eski?.prova != true && j.optInt("p") != 1) UyariActivity.ac(this, "cozuldu", ad)
                    (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).cancel(kimlik.hashCode())
                }
            }
        }
    }

    private fun acilBildirim(baslik: String, metin: String, iptal: Boolean, kimlik: String? = null, nokta: Nokta? = null, kayit: String? = null, tamEkran: Intent? = null) {
        val y = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        y.createNotificationChannel(NotificationChannel("acil", "Kaza uyarısı", NotificationManager.IMPORTANCE_HIGH))
        val ac = if (nokta != null) PendingIntent.getActivity(
            this, 40, Intent(Intent.ACTION_VIEW, android.net.Uri.parse(KazaMesaji.harita(nokta.lat, nokta.lon))),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        ) else PendingIntent.getActivity(
            this, 41, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val b = androidx.core.app.NotificationCompat.Builder(this, "acil")
            .setSmallIcon(R.drawable.i_bildirim)
            .setContentTitle(baslik)
            .setContentText(metin)
            .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(metin))
            .setPriority(androidx.core.app.NotificationCompat.PRIORITY_MAX)
            .setCategory(androidx.core.app.NotificationCompat.CATEGORY_ALARM)
            .setColor(0xFFFF3B30.toInt())
            .setOnlyAlertOnce(true)
            .setContentIntent(ac)
            .setVisibility(androidx.core.app.NotificationCompat.VISIBILITY_PUBLIC)
        // Surekli (ongoing) bildirimler akilli saate aktarilmaz; bu yuzden kaydirilabilir birakildi.
        // Uygulama arka plandayken / ekran kapaliyken de kirmizi ekran one gelsin
        if (tamEkran != null) b.setFullScreenIntent(
            PendingIntent.getActivity(this, 44, tamEkran.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT), true,
        )
        if (iptal) b.addAction(0, "İyiyim", pi(KAZA_IPTAL, 42))
        if (kayit != null) b.addAction(
            0, "Ses kaydını dinle",
            PendingIntent.getActivity(this, 43, Intent(Intent.ACTION_VIEW, android.net.Uri.parse(kayit)), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
        )
        try {
            y.notify(kimlik?.hashCode() ?: KAZA_BILDIRIM, b.build())
        } catch (e: SecurityException) { }
    }

    private fun acilBildirimKapat() {
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).cancel(KAZA_BILDIRIM)
    }

    // Rotada konum takibi kapaliysa herkes yolcu gibi: konum gitmez
    private fun yolcuMu() = rotaAyari()?.konum == false || Rol.yolcuMu(this)

    /**
     * Surucuyken konumu 2,5 saniyede bir odaya gonderir; yolcuyken HIC konum gondermez.
     * Rol degisimi burada, oda baglantisina ve sese dokunmadan islenir: tek yer, tek olay.
     */
    private suspend fun konumIzle(o: Room) {
        var basladi = false
        var sonGonderim = 0L
        var sonGeride = 0L
        var surum = 0L
        var sonHal: Pair<Boolean, Boolean>? = null
        var rolZamani = 0L
        var uyeler = emptySet<String>()
        val gerideEsik = (rotaAyari()?.geride?.takeIf { it > 0 } ?: odaBilgisi.value.geride).coerceIn(100, 3000).toDouble()
        val gk = GerideKontrol(esik = gerideEsik, geriDonus = gerideEsik * 0.5, sureMs = gerideSureMs)
        try {
            // Mikrofon ve ses kanali oturana kadar bekle (ayni anda baslatmak WebRTC'yi zorluyor).
            delay(5000)
            while (true) {
                val yolcu = Rol.yolcuMu(this)
                val paylas = !yolcuMu() && KonumTakip.izinVar(this)
                if (paylas && !basladi) basladi = KonumTakip.baslat(applicationContext)
                else if (!paylas && basladi) { KonumTakip.birak(); basladi = false }
                konumPaylasiliyor.value = basladi
                val simdi = System.currentTimeMillis()

                // Rolumu odaya bildir: degisince hemen, odaya biri girince 3 sn sonra, yoksa dakikada bir
                val hal = yolcu to basladi
                if (hal != sonHal) {
                    sonHal = hal
                    surum = maxOf(surum + 1, simdi)
                    rolZamani = simdi
                    sonGonderim = 0L
                    Log.i("Daltoncycles", "rol: ${if (yolcu) "yolcu" else "sürücü"}, konum paylaşımı: $basladi")
                }
                val simdikiler = o.remoteParticipants.values.mapNotNull { it.identity?.value }.toSet()
                if ((simdikiler - uyeler).isNotEmpty()) rolZamani = minOf(rolZamani, simdi + 3000)
                uyeler = simdikiler
                if (durum.value.bagli && uyeler.isNotEmpty() && simdi >= rolZamani) {
                    rolZamani = simdi + 60_000
                    try {
                        val m = if (basladi) Rota.surucuMesaji(surum) else Rota.gizleMesaji(yolcu, surum)
                        o.localParticipant.publishData(m, DataPublishReliability.RELIABLE, KONUM_KONUSU)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        rolZamani = simdi + 2000
                        Log.w("Daltoncycles", "rol gönderilemedi: $e")
                    }
                }

                val n = KonumTakip.benim.value
                if (basladi && n != null && durum.value.bagli && simdi - sonGonderim >= 2500) {
                    sonGonderim = simdi
                    try {
                        o.localParticipant.publishData(Rota.konumMesaji(n.lat, n.lon, 0f, 0f, surum), DataPublishReliability.LOSSY, KONUM_KONUSU)
                        konumGonderildi = simdi
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("Daltoncycles", "konum gönderilemedi: $e")
                    }
                }
                Motorum.bakimUyarisi(this)?.let { anons(it) }
                benzinBak(o)
                pilBak(o)
                if (basladi && n != null && durum.value.bagli && simdi - sonGeride >= 2000) {
                    sonGeride = simdi
                    gerideBak(o, n, gk)
                }
                delay(500)
            }
        } finally {
            if (basladi) KonumTakip.birak()
            konumPaylasiliyor.value = false
        }
    }

    /**
     * Telefon aramasi, WhatsApp aramasi / sesli mesaji gibi durumlarda mikrofonu ve ses kanalini
     * tamamen birakir (yalnizca susturmak yetmiyor: diger uygulama ses alamiyordu), bitince geri alir.
     */
    private suspend fun aramaIzle(o: Room, bitti: MutableStateFlow<Boolean>) {
        val ses = getSystemService(AudioManager::class.java)
        var beklemede = false
        var cagri = false
        var bosBaslangic = 0L
        var baskaKayit = 0
        var donusZamani = 0L
        odakKaybi = false
        if (durum.value.aramada) durum.value = durum.value.copy(aramada = false)
        while (!bitti.value) {
            val simdi = System.currentTimeMillis()
            val mod = ses.mode
            val telefon = mod == AudioManager.MODE_IN_CALL || mod == AudioManager.MODE_RINGTONE
            // Kayit yapan mikrofonlar; beklemede degilken biri bizim
            val kayit = ses.activeRecordingConfigurations.count { it.clientAudioSource in KAYIT_KAYNAKLARI }
            if (!beklemede) {
                baskaKayit = if (kayit >= 2 && simdi - donusZamani > 3000) baskaKayit + 1 else 0
                if (telefon || odakKaybi || baskaKayit >= 2) {
                    beklemede = true
                    cagri = telefon
                    bosBaslangic = 0L
                    Log.i("Daltoncycles", "arama basladi (mod=$mod odak=$odakKaybi kayit=$kayit)")
                    durum.value = durum.value.copy(aramada = true, mesaj = "Arama / başka uygulama: interkom beklemede")
                    mikrofonIsi?.join()
                    sesiBirak(o)
                }
            } else {
                // Beklerken odaya yeni gelenin sesi de acilmasin
                sesiBirak(o)
                if (mod != AudioManager.MODE_NORMAL) cagri = true
                val bos = mod == AudioManager.MODE_NORMAL && kayit == 0
                if (!bos) bosBaslangic = 0L else if (bosBaslangic == 0L) bosBaslangic = simdi
                val gecen = if (bosBaslangic == 0L) 0L else simdi - bosBaslangic
                // Sesli mesaj dinlenirken geri alma (mesaj kesilirdi); muzik calmaya devam ederse en fazla 1 dk bekle
                if (gecen >= 2500 && (cagri || !ses.isMusicActive || gecen >= 60_000)) {
                    beklemede = false
                    odakKaybi = false
                    baskaKayit = 0
                    Log.i("Daltoncycles", "arama bitti")
                    o.audioHandler.start()
                    for (p in o.remoteParticipants.values) sesAbonelik(p, true)
                    durum.value = durum.value.copy(aramada = false, mesaj = "Bağlandı")
                    mikrofonIsi?.join()
                    uygulanan = null
                    mikUygula(o, !durum.value.sessiz)
                    donusZamani = System.currentTimeMillis()
                    Log.i("Daltoncycles", "mikrofon yenilendi")
                }
            }
            delay(500)
        }
    }

    /** Mikrofon yayinini kaldirir (kayit durur), gelen sesleri ve ses kanalini kapatir. */
    private fun sesiBirak(o: Room) {
        (o.localParticipant.getTrackPublication(Track.Source.MICROPHONE)?.track as? io.livekit.android.room.track.LocalAudioTrack)
            ?.let { o.localParticipant.unpublishTrack(it) }
        uygulanan = false
        for (p in o.remoteParticipants.values) sesAbonelik(p, false)
        o.audioHandler.stop()
    }

    private fun sesAbonelik(p: Participant, ac: Boolean) {
        for ((yayin, _) in p.audioTrackPublications) {
            val uzak = yayin as? io.livekit.android.room.track.RemoteTrackPublication ?: continue
            if (uzak.subscribed != ac) uzak.setSubscribed(ac)
        }
    }

    private fun yenile(o: Room) {
        val simdi = o.remoteParticipants.values.associate { it.identity?.value.orEmpty() to (it.name ?: "Biri") }
        bilinen?.let { onceki ->
            val gidenler = onceki.keys - simdi.keys
            if (gidenler.isNotEmpty()) {
                konumlar.value = konumlar.value - gidenler
                rolDefteri.sil(gidenler)
                roller.value = rolDefteri.roller()
            }
            val f = Katilim.fark(onceki, simdi)
            // Seslerin sahibi geldi: eksikler hemen yeniden istenebilsin
            if ((simdi.keys - onceki.keys).any { k -> o.remoteParticipants.values.any { it.identity?.value == k && it.metadata == Jeton.YONETICI } }) sesIstendi.clear()
            f.girenler.forEach { cal(Sesler.Olay.BIRI_GELDI, "$it odaya katıldı", isim = it) }
            f.cikanlar.forEach { cal(Sesler.Olay.BIRI_GITTI, "$it ayrıldı", isim = it) }
        }
        bilinen = simdi
        fisilti.value?.let { f -> if (f.kimlik !in simdi.keys) fisildaBitir(duyur = true) }
        if (fisildayan.value != null && fisildayan.value !in simdi.values) fisildayan.value = null
        yasakliCikar(simdi.keys)
        sesDengesi.let { d -> (sesUygulanan.keys - simdi.keys).forEach { d.unut(it) } }
        val konusan = o.activeSpeakers.map { it.sid }.toSet()
        val hepsi = listOf(o.localParticipant) + o.remoteParticipants.values
        durum.value = durum.value.copy(
            kisiler = hepsi.map { p ->
                val ben = p === o.localParticipant
                Kisi(
                    ad = p.name ?: "?",
                    konusuyor = p.sid in konusan,
                    ben = ben,
                    kimlik = p.identity?.value.orEmpty(),
                    yonetici = p.metadata == Jeton.YONETICI,
                    yetkili = p.metadata == Jeton.YETKILI,
                    sesKapali = if (ben) durum.value.sessiz
                    else p.audioTrackPublications.let { l -> l.isEmpty() || l.all { it.first.muted } },
                )
            },
        )
    }

    // ---------- Yonetici islemleri ----------

    private fun yonet(islem: String, kimlik: String, sessizce: Boolean = false) {
        val g = giris ?: return
        if (!durum.value.yonetebilir) return
        val o = oda ?: return
        val hedef = o.remoteParticipants.values.firstOrNull { it.identity?.value == kimlik }
        val ad = hedef?.name ?: "Kişi"
        if (g is Giris.Uye && hedef?.metadata == Jeton.YONETICI) {
            durum.value = durum.value.copy(bilgi = "Yöneticiye bu işlemi yapamazsın")
            return
        }
        kapsam.launch {
            val jeton = when (g) {
                is Giris.Yonetici -> g.jeton(benimAdim, "y-islem")
                is Giris.Uye -> odaJetonu ?: g.jeton // yetki oda oda verilir
            }
            val hata = withContext(Dispatchers.IO) {
                when (islem) {
                    CIKAR -> Yonetim.cikar(sunucuAdresi, jeton, kimlik)
                    YASAKLA -> OdaYazici.yaz(applicationContext) { it.copy(yasak = it.yasak + (kimlik to ad)) }
                        ?: Yonetim.cikar(sunucuAdresi, jeton, kimlik)?.takeUnless { it.contains("not_found") || it.contains("does not exist") }
                    SUSTUR -> {
                        val izler = hedef?.trackPublications?.values?.filter { it.kind == Track.Kind.AUDIO }?.map { it.sid }.orEmpty()
                        if (izler.isEmpty()) "mikrofonu zaten kapalı"
                        else izler.firstNotNullOfOrNull { Yonetim.sustur(sunucuAdresi, jeton, kimlik, it) }
                    }
                    else -> "bilinmeyen işlem"
                }
            }
            Log.i("Daltoncycles", "yonetim $islem $kimlik: ${hata ?: "tamam"}")
            if (!durum.value.acik || sessizce) return@launch
            durum.value = durum.value.copy(
                bilgi = when {
                    hata == null && islem == CIKAR -> "$ad odadan çıkarıldı"
                    hata == null && islem == YASAKLA -> "$ad kalıcı olarak yasaklandı"
                    hata == null -> "$ad susturuldu"
                    else -> "Olmadı: $hata"
                },
            )
        }
    }

    private var uygulanan: Boolean? = null

    /**
     * Mikrofonu acar/kapatir. Iki degisiklik arasinda en az 600 ms birakir:
     * cok hizli ac-kapa WebRTC ses kaydi icinde cokmeye yol aciyordu.
     */
    private suspend fun mikUygula(o: Room, acik: Boolean) {
        if (uygulanan == acik) return
        val bekle = sonUygulama + 600 - System.currentTimeMillis()
        if (bekle > 0) delay(bekle)
        o.localParticipant.setMicrophoneEnabled(acik)
        uygulanan = acik
        sonUygulama = System.currentTimeMillis()
    }

    private fun sessizDegistir() {
        val sessiz = !durum.value.sessiz
        durum.value = durum.value.copy(sessiz = sessiz)
        val o = oda ?: return
        if (!durum.value.bagli || durum.value.aramada) return
        // Art arda basislarda tek is calisir ve en son istenen durumu uygular.
        if (mikrofonIsi?.isActive == true) return
        mikrofonIsi = kapsam.launch {
            delay(200)
            while (true) {
                val hedef = !durum.value.sessiz && !durum.value.aramada
                if (uygulanan == hedef) break
                mikUygula(o, hedef)
            }
            yenile(o)
        }
    }

    private fun kapat() {
        bilinen = null
        konumlar.value = emptyMap()
        rolDefteri.temizle()
        roller.value = emptyMap()
        mikrofonIsi?.cancel()
        mikrofonIsi = null
        val o = oda ?: return
        oda = null
        // Baglanti kurulurken (ICE adaylari gelirken) hemen kapatmak WebRTC icinde
        // kapanmis baglantiya aday eklemeye yol acip uygulamayi cokertebiliyor.
        // Bu yuzden kurulumun oturmasini bekleyip oyle kapatiyoruz.
        val bekle = (baglandi + 3000 - System.currentTimeMillis()).coerceIn(0, 3000)
        val onceki = kapanis
        kapanis = kalici.launch {
            onceki?.join()
            if (bekle > 0) {
                // Beklerken kimse seni duymasin.
                delay((sonUygulama + 600 - System.currentTimeMillis()).coerceAtLeast(0))
                try { o.localParticipant.setMicrophoneEnabled(false) } catch (e: Exception) { }
                sonUygulama = System.currentTimeMillis()
                delay((baglandi + 3000 - System.currentTimeMillis()).coerceAtLeast(0))
            }
            o.disconnect()
            // disconnect arka planda temizlik yapar; bitmeden ayni odayla yeniden
            // baglanmak yeni baglantiyi iptal ediyordu. Bitmesini bekle.
            withTimeoutOrNull(5000) { while (o.state != Room.State.DISCONNECTED) delay(100) }
            delay(1000)
        }
    }

    /**
     * Bilerek cikildi: bu telefondaki rota kopyasi silinir. Odada kalan varsa rota oda bilgisinde durur ve
     * geri girince yine gelir; kimse kalmadiysa sunucu odayi kapatir, geri yukleyecek kopya da kalmaz.
     * Baglanti kopmasinda CAGRILMAZ. Geyik'ten rota odasina geciste (gecis) rota tasinir, silinmez.
     */
    private fun rotayiUnut(gecis: Boolean = false) {
        val eski = odaJetonu?.let { Jeton.alan(it, "room") } ?: Jeton.ODA
        if (gecis && !eski.startsWith("rota-")) return
        val anahtar = if (eski.startsWith("sohbet-")) "${SON_ROTA}_$eski" else SON_ROTA
        getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).edit().remove(anahtar).apply()
        rota.value = null
        odaBilgisi.value = OdaBilgisi()
    }

    private fun bitir() {
        if (AileLink.durum.value != null) {
            val n = KonumTakip.benim.value
            Thread { AileLink.duraklat(applicationContext, n) }.start()
        }
        is_?.cancel()
        yolIsleri.forEach { it.cancel() }
        fisilti.value = null
        fisildayan.value = null
        kazaIsi?.cancel()
        geriSayim?.cancel()
        kaza.value = null
        acilBildirimKapat()
        bildirimIsi?.cancel()
        kapat()
        seviye.value = 0f
        durum.value = Durum()
        stopSelf()
    }

    override fun onDestroy() {
        is_?.cancel()
        yolIsleri.forEach { it.cancel() }
        fisilti.value = null
        fisildayan.value = null
        kaza.value = null
        tetikle = null
        testVeri = null
        kapat()
        kapsam.cancel()
        konusma?.shutdown()
        kilit?.let { if (it.isHeld) it.release() }
        seviye.value = 0f
        // Cikarilma mesaji ekranda kalsin
        durum.value = Durum(bilgi = if (!durum.value.acik) durum.value.bilgi else "")
        super.onDestroy()
    }

    companion object {
        // Oda bir kez kurulur ve release edilmez: her seferinde yenisini kurup silmek
        // WebRTC NetworkMonitor icinde silinmis bellege erisip uygulamayi cokertiyordu.
        private var tekOda: Room? = null
        private var baglandi = 0L
        private var sonUygulama = 0L
        private var kapanis: Job? = null
        // Servis kapansa da bekleyen kapatma islemi tamamlansin.
        private val kalici = CoroutineScope(SupervisorJob() + Dispatchers.Main)

        const val BAGLAN = "baglan"
        const val SESSIZ = "sessiz"
        const val AYRIL = "ayril"
        const val YONET = "yonet"
        const val CIKAR = "cikar"
        const val SUSTUR = "sustur"
        val durum = MutableStateFlow(Durum())
        /** Liderin paylastigi rota (oda bilgisinden). */
        val rota = MutableStateFlow<RotaBilgisi?>(null)
        /** Baslatilan rotanin zamani (RotaBilgisi.zaman); "Rotaya başla" dugmesi bununla gizlenir. */
        val rotaBasladi = MutableStateFlow(0L)
        /** Ekranlarda "Kazasız sürüşler" perdesi icin. */
        val baslaMesaji = MutableStateFlow<BaslaMesaji?>(null)
        /** Son gelen hizli mesaj: ekranlarda ust seritte gosterilir. */
        val gelenMesaj = MutableStateFlow<GelenMesaj?>(null)
        /** Son hizli mesajlar (en eski basta, en fazla 10). */
        val mesajlar = MutableStateFlow<List<GelenMesaj>>(emptyList())
        fun mesajEkle(m: GelenMesaj) {
            gelenMesaj.value = m
            mesajlar.value = (mesajlar.value + m).takeLast(10)
        }
        /** null, "istendi" ya da "molada". */
        val molaDurumu = MutableStateFlow<String?>(null)
        /** Odadaki diger kisilerin son konumlari (kimlik -> konum). */
        val konumlar = MutableStateFlow<Map<String, Konum>>(emptyMap())
        val konumPaylasiliyor = MutableStateFlow(false)
        /** Odadaki diger kisilerin rolu (kimlik -> yolcu mu). Listede yoksa henuz bilinmiyor. */
        val roller = MutableStateFlow<Map<String, Boolean>>(emptyMap())
        const val ODA_DEGIS = "com.daltoncycles.interkom.ODA_DEGIS"
        const val ROL_DEGISTI = "com.daltoncycles.interkom.ROL_DEGISTI"
        @Volatile var konumGonderildi = 0L
        const val KONUM_KONUSU = "konum"
        const val HIZLI_KONUSU = "hizli"
        const val ODA_SES_KONUSU = "oda-ses"
        const val ODA_SES_PAYLAS = "oda_ses_paylas"
        const val ODA_SES_SIL = "oda_ses_sil"
        const val YASAKLA = "yasakla"
        const val YASAKLI = "yasakli_kimlik"
        const val SON_YASAK = "son_yasak"
        const val HIZLI = "hizli"
        const val HIZLI_SEC = "hizli_sec"
        const val HIZLI_GONDER = "hizli_gonder"
        val odaBilgisi = MutableStateFlow(OdaBilgisi())
        /** Lider bu kadar sure donmezse liderlik gecer (testler kisaltir). */
        @Volatile var liderSureMs = 120_000L
        @Volatile var gerideSureMs = 30_000L
        const val ACIL_KONUSU = "acil"
        const val KAZA_IPTAL = "kaza_iptal"
        const val KAZA_PROVA = "kaza_prova"
        const val ACIL_YARDIM = "acil_yardim"
        const val ROTA_BASLA = "rota_basla"
        const val MOLA = "mola"
        const val GERIDE_MESAFE = "geride_mesafe"
        const val ACIL_ONAY_SOR = "acil_onay_sor"
        /** Coku arastirmasi icin: mikrofon sonrasi ses isleyicisini (gurultu filtresi) devre disi birak. */
        @Volatile var isleyiciKapali = false
        const val CIKIS = "cikis"
        /** Cikis istendiginde zaman damgasi: acik ekranlar kendini kapatir. */
        val cikis = MutableStateFlow(0L)
        const val KAZA_ACIK = "kaza_acik"
        const val ACIL_TELEFON = "acil_telefon"
        const val ACIL_TELEFON2 = "acil_telefon2"
        const val ACIL_TELEFON3 = "acil_telefon3"
        const val KAZA_HIZ = "kaza_hiz"
        const val KAZA_ARA = "kaza_ara"
        /** Testler icin */
        @Volatile var aramaYapici: ((String) -> Unit)? = null
        @Volatile var aramaGecikmeMs = 5000L
        @Volatile var kayitSn = 15
        const val KAZA_BILDIRIM = 77
        const val SAAT_BILDIRIM_NO = 78
        /** Testler icin: hiz bilinmese/dusuk olsa da cekmeyen yeri kaydet. */
        @Volatile var cekmeyenTestHiz: Float? = null
        @Volatile var testCekmedi: (() -> Unit)? = null
        val kaza = MutableStateFlow<KazaDurumu?>(null)
        val acil = MutableStateFlow<Map<String, AcilDurum>>(emptyMap())
        @Volatile var kazaSureMs = 30_000L
        @Volatile var provaSureMs = 10_000L
        /** Testler icin: SMS yerine cagrilir. */
        @Volatile var smsGonderici: ((String, String) -> Unit)? = null
        /** Testler icin: kaza algilanmis gibi davran / gelen mesaj taklidi. */
        @Volatile var tetikle: (() -> Unit)? = null
        @Volatile var testVeri: ((String, String, String) -> Unit)? = null
        @Volatile var testHizli: ((String, String, String) -> Unit)? = null
        const val YOLCU = "yolcu"

        /** Rota odasindaysak rotayi acanin belirledigi ayarlar, degilse null (kisisel ayarlar gecerli). */
        fun rotaAyari(): RotaAyar? = if (Odalar.rotaKurali()) rota.value?.ayar else null
        /** Bagli olunan odanin jetonu: yetkili islemleri (rota, sustur, cikar) bununla yapilir. */
        @Volatile var odaJetonu: String? = null
        const val SON_ROTA = "son_rota"
        const val GUCLU_FILTRE = "guclu_filtre"
        const val KONUSUNCA_ILET = "konusunca_ilet"
        const val HASSASIYET = "hassasiyet"
        const val FISILDA = "fisilda"
        const val FISILTI_BITIR = "fisilti_bitir"
        const val SES_ESITLE = "ses_esitle"
        const val PIL_GRUBA = "pilGruba"
        /** Cihaz testi icin sahte sarj yuzdesi. */
        @Volatile var testPil: Int? = null
        private val KAYIT_KAYNAKLARI = setOf(
            android.media.MediaRecorder.AudioSource.DEFAULT, android.media.MediaRecorder.AudioSource.MIC,
            android.media.MediaRecorder.AudioSource.CAMCORDER, android.media.MediaRecorder.AudioSource.VOICE_COMMUNICATION,
        )
        const val HIZ_SES = "hiz_ses"
        const val HIZ_SES_EN = "hiz_ses_en"
        const val SAAT_BILDIRIM = "saat_bildirim"
        /** Kime fisildiyorum (null: herkes duyuyor). */
        val fisilti = MutableStateFlow<Kisi?>(null)
        /** Bana fisildayanin adi. */
        val fisildayan = MutableStateFlow<String?>(null)
        /** Kisi kimligi -> uygulanan ses kazanci (esitleme x hiz). */
        val sesKazanclari = MutableStateFlow<Map<String, Float>>(emptyMap())
        /** Testler icin: son okunan anonslar. */
        val anonsKaydi = ArrayList<String>()

        /** Mikrofon sesini gondermeden once isleyen filtre (tek ornek, ayarlari canli degisir). */
        val gurultu = GurultuIsleyici()

        fun gurultuAyarla(ctx: Context) {
            val k = ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE)
            gurultu.filtre = k.getBoolean(GUCLU_FILTRE, true)
            gurultu.konusuncaIlet = k.getBoolean(KONUSUNCA_ILET, false)
            gurultu.esikDb = GurultuIsleyici.esik(k.getInt(HASSASIYET, 50))
        }
        val seviye = MutableStateFlow(0f)
    }
}
