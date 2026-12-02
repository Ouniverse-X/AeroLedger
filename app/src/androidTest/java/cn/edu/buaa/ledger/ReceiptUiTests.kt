package cn.edu.buaa.ledger

import android.app.Activity
import android.app.Instrumentation
import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.ui.test.*
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.hamcrest.Matchers.anyOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import androidx.compose.ui.test.junit4.createAndroidComposeRule

@RunWith(AndroidJUnit4::class)
class ReceiptUiTests {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<LedgerApp>()

    private fun image(lines: List<String> = listOf("虚构测试账单", "食堂午餐", "实际支付 ￥12.50", "2026-11-12")): Uri {
        val resolver = app.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "AeroLedger-${UUID.randomUUID()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/AeroLedgerTests")
        })!!
        val bitmap = Bitmap.createBitmap(1000, maxOf(640, lines.size * 100 + 100), Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.WHITE)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 48f }
            lines.forEachIndexed { row, text -> canvas.drawText(text, 50f, 90f + row * 100, paint) }
            resolver.openOutputStream(uri)!!.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } finally { bitmap.recycle() }
        return uri
    }

    private fun choose(uri: Uri) {
        Intents.intending(anyOf(hasAction(MediaStore.ACTION_PICK_IMAGES), hasAction(Intent.ACTION_OPEN_DOCUMENT)))
            .respondWith(Instrumentation.ActivityResult(Activity.RESULT_OK, Intent().setData(uri)))
        compose.waitUntil(15000) {
            compose.onAllNodesWithTag("primary-add").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("primary-add").assertIsEnabled().performClick()
        compose.onNodeWithText("图片记账").performClick()
        compose.onNodeWithText("从相册选图").performClick()
    }

    @Test fun galleryResultUsesSameEditorAndSavesOnlyAfterConfirmation() {
        val uri = image()
        val note = "图片流程测试-${UUID.randomUUID()}"
        Intents.init()
        try {
            val before = runBlocking {
                app.ensureInitialized()
                app.repository.dao.transactions().map { it.id }.toSet()
            }
            choose(uri)
            compose.waitUntil(30000) { compose.onAllNodesWithText("金额（元）").fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("金额（元）").assertTextContains("12.50")
            assertEquals(before, runBlocking { app.repository.dao.transactions().map { it.id }.toSet() })
            compose.onNodeWithText("备注").performScrollTo().performTextReplacement(note)
            compose.onNodeWithText("保存账目").performClick()
            compose.waitUntil(10000) { compose.onAllNodesWithText("图片记账").fetchSemanticsNodes().isEmpty() }
            val entry = runBlocking { app.repository.dao.transactions().single { it.note == note } }
            assertEquals(1250L, entry.amountCents)
            assertEquals("image", entry.sourceType)
        } finally {
            Intents.release()
            app.contentResolver.delete(uri, null, null)
            runBlocking { app.repository.dao.transactions().filter { it.note == note }.forEach { app.repository.dao.deleteTransaction(it.id) } }
        }
    }

    @Test fun incompleteDraftShowsOneNoticeAndCanOpenOriginal() {
        val uri = image(listOf("虚构测试账单", "实际支付 ￥16.00"))
        Intents.init()
        try {
            choose(uri)
            val prompt = "您选择的图片无法准确识别，请裁剪或重选"
            compose.waitUntil(30000) { compose.onAllNodesWithText(prompt).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("请核对账单").assertIsDisplayed()
            compose.onAllNodesWithText(prompt).assertCountEquals(1)
            compose.onNodeWithText("查看原图").performClick()
            compose.waitUntil(10000) {
                compose.onAllNodesWithContentDescription("本次导入的账单原图").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNodeWithText("重置缩放").assertDoesNotExist()
            compose.onNodeWithText("关闭原图").assertIsDisplayed()
        } finally {
            Intents.release()
            app.contentResolver.delete(uri, null, null)
        }
    }

    @Test fun multipleOrdersAskForCropOrReselection() {
        val uri = image(listOf("订单 A", "实际支付 ￥12.50", "支付时间 2026-11-12",
            "订单 B", "实际支付 ￥20.00", "支付时间 2026-11-13"))
        Intents.init()
        try {
            choose(uri)
            val prompt = "您选择的图片可能包含多笔账单，请裁剪或重选"
            compose.waitUntil(30000) { compose.onAllNodesWithText(prompt).fetchSemanticsNodes().isNotEmpty() }
            compose.onNodeWithText("保存账目").assertDoesNotExist()
        } finally {
            Intents.release()
            app.contentResolver.delete(uri, null, null)
        }
    }
}
