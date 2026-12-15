package com.daltoncycles.interkom

import android.content.Context
import android.content.pm.PackageManager
import android.speech.tts.TextToSpeech
import android.util.Log
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Adim adim navigasyon. Rota: Google Routes API (canli trafik), olmazsa OSRM.
 * Konuma gore siradaki donus, kalan mesafe/sure, rotadan cikinca yeniden hesap, istege bagli sesli yonlendirme.
 */
object Navigasyon {
    const val SESLI = "sesliNavigasyon"

    /** manevra: sol, sag, hafifsol, hafifsag, keskinsol, keskinsag, duz, donel, uturn, varis */
    data class Adim(val manevra: String, val talimat: String, val basIndeks: Int)
    data class Plan(
        val hedefAd: String,
        val hedef: Nokta,
        val araNoktalar: List<Nokta>,
        val cizgi: List<Nokta>,
        val adimlar: List<Adim>,
        val toplamSn: Int,
        val toplamM: Double,
        val kaynak: String,
    )
    data class Durum(
        val plan: Plan,
        val adim: Adim?,
        val sonraki: Adim?,
        val donuseM: Double,
        val kalanM: Double,
        val kalanSn: Int,
        val yon: Float,
        val rotadan: Boolean,
        val hesaplaniyor: Boolean = false,
    )

    val durum = MutableStateFlow<Durum?>(null)
    val hata = MutableStateFlow<String?>(null)

    private val kapsam = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var konumIsi: Job? = null
    private var app: Context? = null
    private var konumTutuyor = false
    private var tts: TextToSpeech? = null
    private var ttsHazir = false
    private val soylenen = HashSet<String>()
    private var disarida = 0
    private var sonYeniden = 0L
    private var benIndeks = 0

    fun aktif() = durum.value != null

    fun baslat(ctx: Context, hedef: Nokta, ad: String, araNoktalar: List<Nokta> = emptyList()) {
        app = ctx.applicationContext
        if (!konumTutuyor) konumTutuyor = KonumTakip.baslat(app!!)
        val ben = KonumTakip.benim.value
        if (ben == null) { hata.value = "Konumun bulunamadı. GPS açık mı?"; return }
        hata.value = null
        soylenen.clear(); disarida = 0; benIndeks = 0
        hesapla(ben, hedef, ad, araNoktalar, ilk = true)
        if (konumIsi == null) konumIsi = kapsam.launch { KonumTakip.benim.collect { it?.let { k -> ilerle(k) } } }
    }

    fun bitir() {
        durum.value = null
        konumIsi?.cancel(); konumIsi = null
        if (konumTutuyor) { KonumTakip.birak(); konumTutuyor = false }
        tts?.stop()
    }

    fun sesliMi(ctx: Context) = ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).getBoolean(SESLI, false)
    fun sesliAyarla(ctx: Context, acik: Boolean) {
        ctx.getSharedPreferences(Giris.KAYIT, Context.MODE_PRIVATE).edit().putBoolean(SESLI, acik).apply()
        if (!acik) tts?.stop() else soyle(ctx, "Sesli yönlendirme açık")
    }

    private fun hesapla(ben: Nokta, hedef: Nokta, ad: String, ara: List<Nokta>, ilk: Boolean) {
        val c = app ?: return
        durum.value = durum.value?.copy(hesaplaniyor = true)
        kapsam.launch {
            val p = withContext(Dispatchers.IO) { google(c, ben, hedef, ad, ara) ?: osrm(ben, hedef, ad, ara) }
            if (p == null) {
                if (ilk) hata.value = "Rota hesaplanamadı, internetini kontrol et"
                durum.value = durum.value?.copy(hesaplaniyor = false)
                return@launch
            }
            if (!ilk && durum.value == null) return@launch // bu arada bitirildi
            benIndeks = 0; soylenen.clear()
            durum.value = Durum(p, p.adimlar.firstOrNull(), p.adimlar.getOrNull(1), 0.0, p.toplamM, p.toplamSn, 0f, true)
            ilerle(KonumTakip.benim.value ?: ben)
            if (ilk) soyle(c, "Navigasyon başladı. ${ad}. ${Rota.mesafeMetni(p.toplamM)}")
            else soyle(c, "Rota yeniden hesaplandı")
        }
    }

    // ---------- Konuma gore ilerleme ----------

    private fun ilerle(ben: Nokta) {
        val d = durum.value ?: return
        val p = d.plan
        if (p.cizgi.size < 2) return
        // Geri gitmeden, onumuzdeki 400 noktada en yakin parcayi ara
        val (idx, sapma) = yakinParca(p.cizgi, ben, benIndeks, minOf(p.cizgi.size, benIndeks + 400))
        if (sapma > 60) {
            disarida++
            // Rotadan cikti: 3 ardisik konumda uzaksa ve 20 sn'de bir
            if (disarida >= 3 && System.currentTimeMillis() - sonYeniden > 20_000 && !d.hesaplaniyor) {
                sonYeniden = System.currentTimeMillis()
                // Gecilmis ara noktalari at
                val kalanAra = p.araNoktalar.filter { Rota.mesafe(it, ben) > 150 }
                hesapla(ben, p.hedef, p.hedefAd, kalanAra, ilk = false)
            }
            durum.value = d.copy(rotadan = false)
            return
        }
        disarida = 0
        benIndeks = idx
        // Kalan mesafe
        var kalan = Rota.mesafe(ben, p.cizgi[minOf(idx + 1, p.cizgi.size - 1)])
        for (k in idx + 1 until p.cizgi.size - 1) kalan += Rota.mesafe(p.cizgi[k], p.cizgi[k + 1])
        val adimI = p.adimlar.indexOfFirst { it.basIndeks > idx }.let { if (it < 0) p.adimlar.size - 1 else it }
        val adim = p.adimlar.getOrNull(adimI)
        var donuse = Rota.mesafe(ben, p.cizgi[minOf(idx + 1, p.cizgi.size - 1)])
        val son = adim?.basIndeks ?: (p.cizgi.size - 1)
        for (k in idx + 1 until minOf(son, p.cizgi.size - 1)) donuse += Rota.mesafe(p.cizgi[k], p.cizgi[k + 1])
        val kalanSn = if (p.toplamM > 0) (p.toplamSn * (kalan / p.toplamM)).toInt() else 0
        val ileri = p.cizgi[minOf(idx + 3, p.cizgi.size - 1)]
        val yon = if (Rota.mesafe(ben, ileri) > 5) aci(ben, ileri) else d.yon
        durum.value = Durum(p, adim, p.adimlar.getOrNull(adimI + 1), donuse, kalan, kalanSn, yon, true)
        // Sesli
        val c = app ?: return
        if (adim != null) {
            val anahtar = "$adimI"
            when {
                adim.manevra == "varis" && kalan < 40 -> { if (soylenen.add("varis")) soyle(c, "Hedefe vardınız"); bitirGecikmeli() }
                donuse in 250.0..600.0 && soylenen.add("$anahtar-uzak") -> soyle(c, "${yuvarla(donuse)} metre sonra ${adim.talimat}")
                donuse < 80 && soylenen.add("$anahtar-yakin") -> soyle(c, adim.talimat)
            }
        }
    }

    /** Konuma en yakin cizgi PARCASI (bas..son arasi): parcanin bas indeksi ve metre uzaklik. */
    private fun yakinParca(c: List<Nokta>, p: Nokta, bas: Int, son: Int): Pair<Int, Double> {
        var en = bas; var d = Double.MAX_VALUE
        val kx = 111320.0 * Math.cos(Math.toRadians(p.lat)); val ky = 110540.0
        for (i in bas until son - 1) {
            val ax = (c[i].lon - p.lon) * kx; val ay = (c[i].lat - p.lat) * ky
            val bx = (c[i + 1].lon - p.lon) * kx; val by = (c[i + 1].lat - p.lat) * ky
            val dx = bx - ax; val dy = by - ay
            val l2 = dx * dx + dy * dy
            val t = if (l2 == 0.0) 0.0 else (-(ax * dx + ay * dy) / l2).coerceIn(0.0, 1.0)
            val x = ax + t * dx; val y = ay + t * dy
            val m = Math.sqrt(x * x + y * y)
            if (m < d) { d = m; en = i }
        }
        if (d == Double.MAX_VALUE) d = Rota.mesafe(c[bas], p)
        return en to d
    }

    private var bitiriliyor = false
    private fun bitirGecikmeli() {
        if (bitiriliyor) return
        bitiriliyor = true
        kapsam.launch { kotlinx.coroutines.delay(8000); bitiriliyor = false; bitir() }
    }

    private fun yuvarla(m: Double) = if (m > 300) (Math.round(m / 100) * 100).toInt() else (Math.round(m / 50) * 50).toInt()

    private fun aci(a: Nokta, b: Nokta): Float {
        val f1 = Math.toRadians(a.lat); val f2 = Math.toRadians(b.lat); val dl = Math.toRadians(b.lon - a.lon)
        val y = Math.sin(dl) * Math.cos(f2)
        val x = Math.cos(f1) * Math.sin(f2) - Math.sin(f1) * Math.cos(f2) * Math.cos(dl)
        return ((Math.toDegrees(Math.atan2(y, x)) + 360) % 360).toFloat()
    }

    // ---------- Sesli ----------

    private fun soyle(ctx: Context, metin: String) {
        if (!sesliMi(ctx)) return
        val t = tts
        if (t == null) {
            tts = TextToSpeech(ctx.applicationContext) { s ->
                ttsHazir = s == TextToSpeech.SUCCESS
                if (ttsHazir) { tts?.language = Locale("tr", "TR"); tts?.speak(metin, TextToSpeech.QUEUE_FLUSH, null, "nav") }
            }
            return
        }
        if (ttsHazir) t.speak(metin, TextToSpeech.QUEUE_FLUSH, null, "nav")
    }

    // ---------- Google Routes API ----------

    private fun anahtar(ctx: Context): String? = try {
        ctx.packageManager.getApplicationInfo(ctx.packageName, PackageManager.GET_META_DATA)
            .metaData?.getString("com.google.android.geo.API_KEY")?.takeIf { it.length > 20 && !it.startsWith("\${") }
    } catch (e: Exception) { null }

    private fun imzaSha1(ctx: Context): String? = try {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
        val s = pi.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
        s?.let { java.security.MessageDigest.getInstance("SHA-1").digest(it).joinToString("") { b -> "%02X".format(b) } }
    } catch (e: Exception) { null }

    private fun ll(n: Nokta) = JSONObject().put("location", JSONObject().put("latLng", JSONObject().put("latitude", n.lat).put("longitude", n.lon)))

    private fun google(ctx: Context, ben: Nokta, hedef: Nokta, ad: String, ara: List<Nokta>): Plan? {
        val k = anahtar(ctx) ?: return null
        return try {
            val govde = JSONObject()
                .put("origin", ll(ben))
                .put("destination", ll(hedef))
                .put("travelMode", "DRIVE")
                .put("routingPreference", "TRAFFIC_AWARE")
                .put("languageCode", "tr-TR")
                .put("units", "METRIC")
            if (ara.isNotEmpty()) govde.put("intermediates", JSONArray().apply { ara.take(20).forEach { put(ll(it)) } })
            val c = URL("https://routes.googleapis.com/directions/v2:computeRoutes").openConnection() as HttpURLConnection
            c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 10_000; c.readTimeout = 15_000
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("X-Goog-Api-Key", k)
            c.setRequestProperty("X-Android-Package", ctx.packageName)
            imzaSha1(ctx)?.let { c.setRequestProperty("X-Android-Cert", it) }
            c.setRequestProperty("X-Goog-FieldMask",
                "routes.duration,routes.distanceMeters,routes.polyline.encodedPolyline,routes.legs.steps.navigationInstruction,routes.legs.steps.polyline.encodedPolyline")
            c.outputStream.use { it.write(govde.toString().toByteArray()) }
            val kod = c.responseCode
            val metin = (if (kod in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty()
            c.disconnect()
            if (kod !in 200..299) { Log.w("Daltoncycles", "google rota $kod: ${metin.take(300)}"); return null }
            val r = JSONObject(metin).optJSONArray("routes")?.optJSONObject(0) ?: return null
            val cizgi = Rota.coz5(r.getJSONObject("polyline").getString("encodedPolyline"))
            if (cizgi.size < 2) return null
            val adimlar = ArrayList<Adim>()
            var ara0 = 0
            val legs = r.optJSONArray("legs") ?: JSONArray()
            for (li in 0 until legs.length()) {
                val st = legs.getJSONObject(li).optJSONArray("steps") ?: continue
                for (si in 0 until st.length()) {
                    val s = st.getJSONObject(si)
                    val ni = s.optJSONObject("navigationInstruction") ?: continue
                    val bas = Rota.coz5(s.optJSONObject("polyline")?.optString("encodedPolyline").orEmpty()).firstOrNull() ?: continue
                    val (i, _) = Rota.enYakinIndeks(cizgi.subList(ara0, cizgi.size), bas)
                    ara0 += i
                    if (si == 0 && li == 0) continue // "kuzeye ilerle" gibi ilk adim gosterilmez
                    adimlar += Adim(googleManevra(ni.optString("maneuver")), ni.optString("instructions").replace("\n", " ").ifBlank { "Devam edin" }, ara0)
                }
            }
            adimlar += Adim("varis", "Hedefe vardınız: $ad", cizgi.size - 1)
            val sn = r.optString("duration").removeSuffix("s").toDoubleOrNull()?.toInt() ?: 0
            Plan(ad, hedef, ara, cizgi, adimlar, sn, r.optDouble("distanceMeters", Rota.uzunluk(cizgi)), "google")
        } catch (e: Exception) {
            Log.w("Daltoncycles", "google rota hatasi: $e"); null
        }
    }

    private fun googleManevra(m: String) = when (m) {
        "TURN_LEFT" -> "sol"; "TURN_RIGHT" -> "sag"
        "TURN_SLIGHT_LEFT", "FORK_LEFT", "RAMP_LEFT", "MERGE" -> "hafifsol"
        "TURN_SLIGHT_RIGHT", "FORK_RIGHT", "RAMP_RIGHT" -> "hafifsag"
        "TURN_SHARP_LEFT" -> "keskinsol"; "TURN_SHARP_RIGHT" -> "keskinsag"
        "UTURN_LEFT", "UTURN_RIGHT" -> "uturn"
        "ROUNDABOUT_LEFT", "ROUNDABOUT_RIGHT" -> "donel"
        else -> "duz"
    }

    // ---------- OSRM (yedek, ucretsiz) ----------

    private fun osrm(ben: Nokta, hedef: Nokta, ad: String, ara: List<Nokta>): Plan? = try {
        val noktalar = (listOf(ben) + ara + hedef).joinToString(";") { "${it.lon},${it.lat}" }
        val c = URL("https://router.project-osrm.org/route/v1/driving/$noktalar?overview=full&geometries=polyline&steps=true").openConnection() as HttpURLConnection
        c.connectTimeout = 10_000; c.readTimeout = 20_000
        c.setRequestProperty("User-Agent", "Daltoncycles/2.5")
        val j = JSONObject(c.inputStream.bufferedReader().readText()); c.disconnect()
        val r = j.getJSONArray("routes").getJSONObject(0)
        val cizgi = Rota.coz5(r.getString("geometry"))
        val adimlar = ArrayList<Adim>()
        var ara0 = 0
        val legs = r.getJSONArray("legs")
        for (li in 0 until legs.length()) {
            val st = legs.getJSONObject(li).getJSONArray("steps")
            for (si in 0 until st.length()) {
                val s = st.getJSONObject(si)
                val m = s.getJSONObject("maneuver")
                val tip = m.optString("type"); val yon = m.optString("modifier")
                if (tip == "depart" || tip == "arrive") continue
                val loc = m.getJSONArray("location")
                val (i, _) = Rota.enYakinIndeks(cizgi.subList(ara0, cizgi.size), Nokta(loc.getDouble(1), loc.getDouble(0)))
                ara0 += i
                val man = when {
                    tip.contains("roundabout") || tip == "rotary" -> "donel"
                    yon == "left" -> "sol"; yon == "right" -> "sag"
                    yon == "slight left" -> "hafifsol"; yon == "slight right" -> "hafifsag"
                    yon == "sharp left" -> "keskinsol"; yon == "sharp right" -> "keskinsag"
                    yon == "uturn" -> "uturn"
                    else -> "duz"
                }
                val yol = s.optString("name").ifBlank { s.optString("ref") }
                val eylem = when (man) {
                    "sol" -> "sola dönün"; "sag" -> "sağa dönün"; "hafifsol" -> "hafif sola dönün"; "hafifsag" -> "hafif sağa dönün"
                    "keskinsol" -> "keskin sola dönün"; "keskinsag" -> "keskin sağa dönün"; "uturn" -> "U dönüşü yapın"
                    "donel" -> "döner kavşaktan ${m.optInt("exit", 1)}. çıkışı kullanın"
                    else -> "düz devam edin"
                }
                adimlar += Adim(man, (if (yol.isNotBlank()) "$yol yönüne " else "") + eylem, ara0)
            }
        }
        adimlar += Adim("varis", "Hedefe vardınız: $ad", cizgi.size - 1)
        Plan(ad, hedef, ara, cizgi, adimlar, r.optDouble("duration").toInt(), r.optDouble("distance"), "osrm")
    } catch (e: Exception) {
        Log.w("Daltoncycles", "osrm rota hatasi: $e"); null
    }

    /** Manevra icin ok isareti */
    fun ok(m: String?) = when (m) {
        "sol" -> "⬅"; "sag" -> "➡"; "hafifsol" -> "↖"; "hafifsag" -> "↗"; "keskinsol" -> "↙"; "keskinsag" -> "↘"
        "uturn" -> "↩"; "donel" -> "⟳"; "varis" -> "🏁"; else -> "⬆"
    }
}
