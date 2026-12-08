package cn.edu.buaa.ledger.lab

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import cn.edu.buaa.ledger.ui.components.categoryColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

private const val SkyWidth = 1600
private const val SkyHeight = 900
private data class SkyStar(val memory: LabMemory, val x: Float, val y: Float, val labelWidth: Float)

@Composable
internal fun MemorySky(memories: List<LabMemory>, periodLabel: String, onOpen: (LabMemory) -> Unit) {
    val stars = remember(memories) { placeStars(memories) }
    val preview = remember(stars, periodLabel) { renderSky(stars, periodLabel, 960).asImageBitmap() }
    val openStar by rememberUpdatedState(onOpen)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingMemories by rememberSaveable { mutableStateOf<ArrayList<LabMemory>?>(null) }
    var pendingPeriod by rememberSaveable { mutableStateOf("") }
    var exporting by remember { mutableStateOf(false) }
    val saveImage = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        val snapshot = pendingMemories
        val period = pendingPeriod
        pendingMemories = null
        if (uri != null && snapshot != null) {
            exporting = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        val bitmap = renderSky(placeStars(snapshot), period, 3840)
                        try {
                            checkNotNull(context.contentResolver.openOutputStream(uri)).use { stream ->
                                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream))
                            }
                        } finally {
                            bitmap.recycle()
                        }
                    }
                    Toast.makeText(context, "星图已保存", Toast.LENGTH_SHORT).show()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    Toast.makeText(context, "无法保存星图，请重试。", Toast.LENGTH_SHORT).show()
                } finally {
                    exporting = false
                }
            }
        }
    }
    Image(preview, "校园记忆星图，共 ${stars.size} 个事件。也可从下方列表打开事件。",
        Modifier.fillMaxWidth().aspectRatio(16f / 9f).pointerInput(stars) {
            detectTapGestures { touch ->
                val position = Offset(touch.x * SkyWidth / size.width, touch.y * SkyHeight / size.height)
                val nearest = stars.minByOrNull { (Offset(it.x, it.y) - position).getDistance() }
                if (nearest != null && (Offset(nearest.x, nearest.y) - position).getDistance() <= 80f) {
                    openStar(nearest.memory)
                }
            }
        })
    TextButton(
        onClick = {
            pendingMemories = ArrayList(memories)
            pendingPeriod = periodLabel
            saveImage.launch("AeroLedger-Memory-Sky.png")
        },
        enabled = !exporting,
        colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFBDD2FA))
    ) { Text(if (exporting) "正在导出…" else "导出高清星图") }
}

private fun placeStars(memories: List<LabMemory>): List<SkyStar> {
    val cellWidth = 1456f / LabRules.starColumns(memories.size)
    return memories.asReversed().mapIndexed { index, memory ->
        val (x, y) = LabRules.starPosition(memory.id, index, memories.size)
        SkyStar(memory, x * SkyWidth, y * SkyHeight, cellWidth * .87f)
    }
}

private fun renderSky(stars: List<SkyStar>, periodLabel: String, pixelWidth: Int): Bitmap {
    val pixelHeight = pixelWidth * 9 / 16
    val bitmap = Bitmap.createBitmap(pixelWidth, pixelHeight, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val scale = pixelWidth.toFloat() / SkyWidth
    canvas.scale(scale, scale)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.shader = RadialGradient(540f, 380f, 1150f,
        intArrayOf(0xFF225166.toInt(), 0xFF111F3A.toInt(), 0xFF0A142A.toInt()), null, Shader.TileMode.CLAMP)
    canvas.drawRect(0f, 0f, SkyWidth.toFloat(), SkyHeight.toFloat(), paint)
    paint.shader = null

    val dust = Random(56)
    repeat(240) { i ->
        paint.color = AndroidColor.argb(35 + i % 5 * 10, 184, 212, 237)
        canvas.drawCircle(dust.nextFloat() * SkyWidth, dust.nextFloat() * SkyHeight, if (i % 9 == 0) 2.5f else 1.2f, paint)
    }
    paint.color = 0xFFEDF6FF.toInt()
    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    paint.textSize = 56f
    canvas.drawText("校园记忆星图", 72f, 93f, paint)
    paint.typeface = Typeface.DEFAULT
    paint.textSize = 29f
    paint.color = 0xFFBFD8EC.toInt()
    canvas.drawText("$periodLabel  ·  ${stars.size} 颗记忆", 75f, 146f, paint)

    paint.color = 0x6084BCD6
    paint.strokeWidth = 2.5f
    stars.zipWithNext().forEach { (first, second) -> canvas.drawLine(first.x, first.y, second.x, second.y, paint) }
    val labels = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFE2F1FC.toInt()
        textSize = 27f
        textAlign = Paint.Align.CENTER
    }
    val selectedStoryTitles = mapOf(
        "demo-memory-0" to "第一次兼职",
        "demo-memory-1" to "周末逛北京",
        "demo-memory-6" to "开学补给",
        "demo-memory-extra-0" to "社团演出",
        "demo-memory-extra-1" to "北航的第一场雪",
        "demo-memory-extra-2" to "期末复习"
    )
    val highlighted = if (stars.size <= 6) stars.indices.toSet()
        else (0..5).map { it * stars.lastIndex / 5 }.toSet()
    val showStoryLabels = stars.size > 10 && stars.count { it.memory.id in selectedStoryTitles } == selectedStoryTitles.size
    stars.forEachIndexed { index, star ->
        val tint = categoryColor(star.memory.category)
        val highlightedStar = if (showStoryLabels) star.memory.id in selectedStoryTitles else index in highlighted
        val halo = if (highlightedStar) 33f else 21f
        paint.shader = RadialGradient(star.x, star.y, halo,
            tint.copy(alpha = .65f).toArgb(), tint.copy(alpha = 0f).toArgb(), Shader.TileMode.CLAMP)
        canvas.drawCircle(star.x, star.y, halo, paint)
        paint.shader = null
        paint.color = tint.toArgb()
        val ray = if (highlightedStar) 18f else 10f
        canvas.drawLine(star.x - ray, star.y, star.x + ray, star.y, paint)
        canvas.drawLine(star.x, star.y - ray, star.x, star.y + ray, paint)
        canvas.drawCircle(star.x, star.y, if (highlightedStar) 8f else 5.5f, paint)
        paint.color = AndroidColor.WHITE
        canvas.drawCircle(star.x, star.y, if (highlightedStar) 4f else 3f, paint)
        if (highlightedStar) {
            val shortTitle = selectedStoryTitles[star.memory.id]
            val title = TextUtils.ellipsize(shortTitle ?: star.memory.title, labels, star.labelWidth.coerceAtLeast(40f), TextUtils.TruncateAt.END)
            canvas.drawText(title.toString(), star.x, star.y + 53f, labels)
        }
    }
    return bitmap
}
