package com.daltoncycles.interkom

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KatilimGuncellemeTest {
    @Test fun girenVeCikanlar() {
        val f = Katilim.fark(mapOf("a" to "Ali", "b" to "Veli"), mapOf("b" to "Veli", "c" to "Can"))
        assertEquals(listOf("Can"), f.girenler)
        assertEquals(listOf("Ali"), f.cikanlar)
    }

    @Test fun degisiklikYoksa() {
        val f = Katilim.fark(mapOf("a" to "Ali"), mapOf("a" to "Ali"))
        assertEquals(emptyList<String>(), f.girenler)
        assertEquals(emptyList<String>(), f.cikanlar)
    }

    @Test fun surumAciklamasiniOkur() {
        val json = """{"tag_name":"v1.6","body":"Yeni ozellikler\nkod=7","assets":[
            {"name":"baska.png","browser_download_url":"https://x/baska.png"},
            {"name":"daltoncycles.apk","browser_download_url":"https://x/daltoncycles.apk"}]}"""
        val y = Guncelleme.ayristir(json)!!
        assertEquals(7, y.kod)
        assertEquals("1.6", y.surum)
        assertEquals("https://x/daltoncycles.apk", y.apk)
    }

    @Test fun eksikVeyaBozukVeriyiAtlar() {
        assertNull(Guncelleme.ayristir("""{"tag_name":"v1","body":"","assets":[]}"""))
        assertNull(Guncelleme.ayristir("bozuk"))
    }
}
