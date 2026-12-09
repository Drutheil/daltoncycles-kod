package com.daltoncycles.interkom

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Gercek guncelleme deposundan surum bilgisini okur ve APK'yi indirir. */
@RunWith(AndroidJUnit4::class)
class GuncellemeTest {
    @Test fun gercekGuncellemeIndirilir() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("guncelleme") == "1")
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val yeni = Guncelleme.kontrol(1)
        assertNotNull("surum bilgisi okunamadi", yeni)
        val dosya = Guncelleme.indir(ctx, yeni!!) { }
        assertTrue("apk cok kucuk: ${dosya.length()}", dosya.length() > 5_000_000)
        val bilgi = ctx.packageManager.getPackageArchiveInfo(dosya.path, 0)
        assertNotNull("indirilen dosya gecerli apk degil", bilgi)
        assertTrue(bilgi!!.packageName == ctx.packageName)
        // Ayni surumdeyken guncelleme gosterilmez
        assertTrue(Guncelleme.kontrol(yeni.kod) == null)
        android.util.Log.i("Daltoncycles", "GUNCELLEME_TAMAM ${yeni.surum} kod=${yeni.kod} boyut=${dosya.length()}")
    }
}
