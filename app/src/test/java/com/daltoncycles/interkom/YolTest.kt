package com.daltoncycles.interkom

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YolTest {
    // EGM sayfasindaki gercek bicim (kisaltilmis)
    private val egm = """
        <script> var markers = [ { "Aciklama": '31019 / Laiklik Cad. Büyükkılıçlı SİLİVRİ Büyükkılıçlı-D100 istikameti', "lat": '41.16418', "lng": '28.189972' } ,
        { "Aciklama": '12017 / Kennedy Cad. Ahırkapı FATİH', "lat": '41.00399', "lng": '28.982493' } ,
        { "Aciklama": 'Aynı nokta tekrar', "lat": '41.00399', "lng": '28.982493' } ,
        { "Aciklama": 'Bozuk', "lat": '38732278', "lng": '35494545' } ,
        { "Aciklama": 'Fuar Caddesi DLH Kavşağı ile Gar Kavşağı Arası', "lat": '41.297242', "lng": '36.334702' } ];
        function x(){} </script>
    """

    @Test fun egmSayfasiAyristirilir() {
        val l = Radar.ayristir(egm)
        assertEquals(3, l.size)
        assertEquals(41.16418, l[0].nokta.lat, 1e-9)
        assertTrue(l[0].metin.contains("SİLİVRİ"))
        val geri = Radar.jsondan(Radar.jsonla(l))
        assertEquals(l.map { it.nokta }, geri.map { it.nokta })
        assertEquals(l.map { it.id }, geri.map { it.id })
        assertTrue(Radar.jsondan("bozuk").isEmpty())
    }

    @Test fun ibbDuyurulariAyristirilir() {
        val json = """[{"Id":1477845,"Metin":"TEM Çamlıca Gişeler-Dudullu Yönü, sağ şerit Karayolları Bölge Müdürlüğü Çalışması nedeni ile 2 şerit trafiğe kapalı. Bölgede yoğun trafik yaşanmaktadır.","Tipi":17,"Koordinat":"40.990519,29.183758","xKoordinat":"29.183758","yKoordinat":"40.990519"},
            {"Id":2,"Metin":"Koordinatsız","Koordinat":""},
            {"Id":3,"Metin":"","Baslik":"Sadece başlık var.","Koordinat":"41.0,29.0"}]"""
        val l = Ibb.duyurular(json)
        assertEquals(2, l.size)
        assertEquals("i1477845", l[0].id)
        assertEquals(40.990519, l[0].nokta.lat, 1e-9)
        assertTrue(l[0].metin.startsWith("TEM Çamlıca"))
        assertTrue(l[0].metin.endsWith("yaşanmaktadır."))
        assertEquals("Sadece başlık var.", l[1].metin)
        assertTrue(Ibb.duyurular("<xml/>").isEmpty())
        val uzun = "A".repeat(300) + ". İkinci."
        assertTrue(Ibb.kisalt(uzun).length <= 170)
    }

    @Test fun trafikIndeksi() {
        assertEquals("İstanbul trafiği %45 · Anadolu %50 · Avrupa %41", Ibb.indeks("""{"TI":45,"TI_An":50,"TI_Av":41}"""))
        val xml = """<ResponseTrafficIndex_Sc1_Cont xmlns="x"><TI>2</TI><TI_An>1</TI_An><TI_Av>4</TI_Av></ResponseTrafficIndex_Sc1_Cont>"""
        assertEquals("İstanbul trafiği %2 · Anadolu %1 · Avrupa %4", Ibb.indeks(xml))
        assertNull(Ibb.indeks("hata"))
    }

    @Test fun yonVeOnUyari() {
        // Kuzeye gidiyoruz
        val ben = Nokta(41.0, 29.0)
        assertEquals(0.0, Yolda.yonAci(ben, Nokta(41.01, 29.0)), 0.5)
        assertEquals(90.0, Yolda.yonAci(ben, Nokta(41.0, 29.01)), 0.5)
        assertEquals(20.0, Yolda.aciFarki(350.0, 10.0), 1e-9)
        val onde = YolNoktasi("a", Nokta(41.004, 29.0))      // ~445 m kuzey
        val arkada = YolNoktasi("b", Nokta(40.997, 29.0))    // ~330 m guney
        val uzak = YolNoktasi("c", Nokta(41.02, 29.0))       // ~2,2 km
        val u = OnUyari(600.0)
        val r = u.bak(ben, 0.0, listOf(arkada, onde, uzak))
        assertNotNull(r)
        assertEquals("a", r!!.first.id)
        assertEquals(445.0, r.second, 10.0)
        // Ikinci kez uyarmaz
        assertNull(u.bak(ben, 0.0, listOf(arkada, onde, uzak)))
        // Yon bilinmiyorsa uzaktaki noktayi uyarmaz
        assertNull(OnUyari(600.0).bak(ben, null, listOf(onde)))
        // Uzaklasinca (menzil x2) tekrar uyarabilir
        u.bak(Nokta(40.98, 29.0), 0.0, listOf(onde))
        assertNotNull(u.bak(ben, 0.0, listOf(onde)))
    }

    @Test fun yonTakip() {
        val y = YonTakip()
        y.guncelle(Nokta(41.0, 29.0))
        assertNull(y.yon)
        y.guncelle(Nokta(41.0001, 29.0)) // 11 m: yetmez
        assertNull(y.yon)
        y.guncelle(Nokta(41.0, 29.0005)) // ~42 m dogu
        assertEquals(90.0, y.yon!!, 1.0)
    }

    @Test fun okunurUzaklik() {
        assertEquals("600 metre ileride", Yolda.okunur(587.0))
        assertEquals("Hemen ileride", Yolda.okunur(60.0))
        assertEquals("2,5 kilometre ileride", Yolda.okunur(2480.0))
    }

    @Test fun cekmeyenYerler() {
        val c = CekmeyenYerler()
        assertTrue(c.ekle(Nokta(41.0, 29.0), 1))
        assertFalse(c.ekle(Nokta(41.0005, 29.0005), 2)) // ayni kare
        assertTrue(c.ekle(Nokta(41.1, 29.1), 3))
        assertFalse(c.ekle(Nokta(0.0, 0.0), 4)) // Turkiye disi
        assertEquals(2, c.boyut)
        val geri = CekmeyenYerler(c.jsonla())
        assertEquals(2, geri.boyut)
        val m = org.json.JSONObject(CekmeyenYerler.mesaj(listOf(Nokta(41.0, 29.0))))
        assertEquals("cz", m.getString("t"))
        assertEquals(listOf(Nokta(41.0, 29.0)), CekmeyenYerler.mesajdan(m))
        val dolu = CekmeyenYerler()
        for (i in 0 until 600) dolu.ekle(Nokta(37.0 + i * 0.01, 30.0), i.toLong())
        assertEquals(500, dolu.boyut)
    }

    @Test fun sesDengesi() {
        val d = SesDengesi(hedef = 0.2f)
        assertEquals(1f, d.kazanc("x"), 1e-6f)
        repeat(200) { d.olc("kisik", 0.05f); d.olc("yuksek", 0.6f) }
        assertEquals(3f, d.kazanc("kisik"), 0.05f)       // 0,2/0,05 = 4 -> en fazla 3
        assertEquals(0.5f, d.kazanc("yuksek"), 0.05f)     // 0,33 -> en az 0,5
        repeat(300) { d.olc("orta", 0.1f) }
        assertEquals(2f, d.kazanc("orta"), 0.05f)
        d.olc("sessiz", 0.001f)
        assertEquals(1f, d.kazanc("sessiz"), 1e-6f)
        assertEquals(1f, SesDengesi.hizKazanci(null, 2f), 1e-6f)
        assertEquals(1f, SesDengesi.hizKazanci(25f, 2f), 1e-6f)
        assertEquals(1.5f, SesDengesi.hizKazanci(75f, 2f), 1e-6f)
        assertEquals(2f, SesDengesi.hizKazanci(150f, 2f), 1e-6f)
    }

    @Test fun aileAdresi() {
        assertEquals("http://45-87-120-55.sslip.io:8090", Aile.taban("ws://45.87.120.55:7880"))
        assertEquals("https://ornek.com:8443", Aile.taban("wss://ornek.com/rtc"))
        assertEquals("https://45-87-120-55.sslip.io:8443", Aile.taban("wss://45-87-120-55.sslip.io"))
        assertEquals("https://45-87-120-55.sslip.io:8444", Asistan.taban("wss://45-87-120-55.sslip.io"))
        assertEquals("http://45.87.120.55:8091", Asistan.taban("ws://45.87.120.55:7880"))
        assertNull(Aile.taban("http://x"))
        assertTrue(Aile.mesaj("Emre", "http://a/b", 12).contains("http://a/b"))
    }

    @Test fun fisiltiMesaji() {
        assertEquals(1, org.json.JSONObject(Fisilti.mesaj(true)).getInt("a"))
        assertEquals("fis", org.json.JSONObject(Fisilti.mesaj(false)).getString("t"))
    }
}
