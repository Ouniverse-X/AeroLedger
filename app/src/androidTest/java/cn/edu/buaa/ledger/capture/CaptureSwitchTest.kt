package cn.edu.buaa.ledger.capture

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.edu.buaa.ledger.LedgerApp
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CaptureSwitchTest {
    @Test fun pagePauseAndNotificationSupplementAreIndependent() {
        val runtime = (InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as LedgerApp).capture
        val prefs = runtime.preferences
        val enabled = prefs.enabled
        val pages = prefs.pages
        val notifications = prefs.notifications
        val packages = prefs.packages
        val ocr = prefs.ocr
        try {
            prefs.packages = setOf("com.tencent.mm")
            prefs.enabled = true; prefs.pages = true; prefs.notifications = false; prefs.ocr = false
            assertTrue(runtime.allows("com.tencent.mm", "accessibility"))
            assertFalse(runtime.allows("com.tencent.mm", "notification"))
            assertFalse(runtime.allows("com.tencent.mm", "ocr"))
            prefs.pages = false
            assertFalse(runtime.allows("com.tencent.mm", "accessibility"))
            prefs.notifications = true
            assertTrue(runtime.allows("com.tencent.mm", "notification"))
            assertFalse(runtime.allows("com.tencent.mm", "accessibility"))
            prefs.pages = true; prefs.ocr = true
            assertTrue(runtime.allows("com.tencent.mm", "ocr"))
            assertFalse(runtime.allows("com.example.chat", "accessibility"))
            prefs.enabled = false
            assertFalse(runtime.allows("com.tencent.mm", "notification"))
            assertFalse(runtime.allows("com.tencent.mm", "accessibility"))
        } finally {
            prefs.enabled = enabled; prefs.pages = pages; prefs.notifications = notifications
            prefs.packages = packages; prefs.ocr = ocr
        }
    }
}
