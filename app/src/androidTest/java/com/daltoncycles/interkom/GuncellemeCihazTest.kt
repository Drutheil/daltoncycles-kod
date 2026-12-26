package com.daltoncycles.interkom

import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.play.core.appupdate.testing.FakeAppUpdateManager
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Play'de yeni surum varsa "guncelleyin" penceresi; yoksa hicbir sey. */
@RunWith(AndroidJUnit4::class)
class GuncellemeCihazTest {
    private val ins get() = InstrumentationRegistry.getInstrumentation()
    private fun yaziVar(y: String) = ins.uiAutomation.rootInActiveWindow?.findAccessibilityNodeInfosByText(y)?.isNotEmpty() == true

    @Test fun guncellemeSorusu() {
        val ctx = ins.targetContext
        try {
            PlayGuncelleme.sahte = FakeAppUpdateManager(ctx)
            ActivityScenario.launch(MainActivity::class.java).use {
                Thread.sleep(9000)
                assertTrue("guncelleme yokken pencere cikmamali", !yaziVar("güncelleyin"))
            }
            PlayGuncelleme.sahte = FakeAppUpdateManager(ctx).apply { setUpdateAvailable(999) }
            ActivityScenario.launch(MainActivity::class.java).use {
                Thread.sleep(12000)
                assertTrue("pencere cikmali", yaziVar("güncelleyin"))
                ins.uiAutomation.executeShellCommand("screencap -p /data/local/tmp/an-1-guncelle.png").use { f ->
                    android.os.ParcelFileDescriptor.AutoCloseInputStream(f).readBytes()
                }
                ins.uiAutomation.rootInActiveWindow.findAccessibilityNodeInfosByText("Sonra")
                    .first().performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
                Thread.sleep(2000)
                assertTrue("Sonra: kapanmali", !yaziVar("güncelleyin"))
            }
        } finally { PlayGuncelleme.sahte = null }
    }
}
