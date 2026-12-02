package cn.edu.buaa.ledger

import android.graphics.Bitmap
import androidx.test.platform.app.InstrumentationRegistry
import cn.edu.buaa.ledger.recognition.YoloReceiptDetector
import org.junit.Assert.assertEquals
import org.junit.Test

// The test APK asset has constant synthetic predictions and no trained weights.
class YoloReceiptDetectorTest {
    @Test fun loadsAssetAndSuppressesDuplicateBox() {
        val image = Bitmap.createBitmap(640, 320, Bitmap.Config.ARGB_8888)
        try {
            val boxes = YoloReceiptDetector.locate(InstrumentationRegistry.getInstrumentation().context, image)
            assertEquals(2, boxes.size)
            assertEquals(192f, boxes[0].centerX(), 0.01f)
            assertEquals(448f, boxes[1].centerX(), 0.01f)
            assertEquals(160f, boxes[0].centerY(), 0.01f)
        } finally {
            image.recycle()
        }
    }
}
