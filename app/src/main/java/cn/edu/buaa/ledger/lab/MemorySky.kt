package cn.edu.buaa.ledger.lab

import android.app.Activity
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas as NativeCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.Gravity
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlin.math.sin
import cn.edu.buaa.ledger.ui.components.categoryColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

private const val SkyWidth = 1600
private const val SkyHeight = 900
private data class SkyStar(val memory: LabMemory, val x: Float, val y: Float) {
    val tint = categoryColor(memory.category).toArgb()
    val halo = RadialGradient(0f, 0f, 28f, categoryColor(memory.category).copy(alpha = .65f).toArgb(),
        tint and 0x00ffffff, Shader.TileMode.CLAMP)
}
private data class SkyCamera(val scale: Float = 1f, val pan: Offset = Offset.Zero)

@Composable
internal fun MemorySky(memories: List<LabMemory>, periodLabel: String, openedId: String?, onOpen: (LabMemory) -> Unit) {
    val stars = remember(memories) { placeStars(memories) }
    var fullScreen by rememberSaveable { mutableStateOf(false) }
    val background = remember(stars.size, periodLabel) { renderBackground(stars.size, periodLabel, SkyWidth) }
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
    SkyViewport(stars, background, openedId, false,
        Modifier.fillMaxWidth().aspectRatio(16f / 9f), onOpen)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        TextButton(onClick = { fullScreen = true }, colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFBDD2FA))) {
            Text("查看全屏星图")
        }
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
    if (fullScreen) {
        val fullScreenBackground = remember { renderBackground(stars.size, periodLabel, SkyWidth, showHeading = false) }
        val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
        val activity = remember(context) {
            generateSequence(context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()
        }
        var previousOrientation by rememberSaveable { mutableStateOf(activity?.requestedOrientation) }
        DisposableEffect(activity) {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            onDispose {
                if (activity?.isChangingConfigurations == false) {
                    activity.requestedOrientation = previousOrientation ?: ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                }
            }
        }
        Dialog(onDismissRequest = { fullScreen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            val window = (LocalView.current.parent as DialogWindowProvider).window
            SideEffect {
                window.setGravity(Gravity.TOP or Gravity.LEFT)
                window.attributes = window.attributes.apply {
                    width = WindowManager.LayoutParams.MATCH_PARENT
                    height = WindowManager.LayoutParams.MATCH_PARENT
                    x = 0
                    y = 0
                    if (Build.VERSION.SDK_INT >= 30) fitInsetsTypes = 0
                    if (Build.VERSION.SDK_INT >= 28) {
                        layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                }
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    hide(WindowInsetsCompat.Type.systemBars())
                }
            }
            Surface(Modifier.fillMaxSize(), color = Color(0xFF0A142A), contentColor = Color.White) {
                Box(Modifier.fillMaxSize()) {
                    SkyViewport(stars, fullScreenBackground, openedId, true, Modifier.fillMaxSize(), onOpen)
                    Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.displayCutout)
                        .padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (!landscape) Text("请横屏查看", Modifier.weight(1f))
                        else Spacer(Modifier.weight(1f))
                        TextButton(onClick = { fullScreen = false },
                            colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFFBDD2FA))) { Text("关闭星图") }
                    }
                }
            }
        }
    }
}

@Composable
private fun SkyViewport(stars: List<SkyStar>, background: Bitmap, openedId: String?, interactive: Boolean,
    modifier: Modifier, onOpen: (LabMemory) -> Unit) {
    var pressedId by remember(stars) { mutableStateOf<String?>(null) }
    var camera by remember { mutableStateOf(SkyCamera()) }
    val openStar by rememberUpdatedState(onOpen)
    val phase = if (interactive) {
        rememberInfiniteTransition(label = "star drift").animateFloat(0f, 6.2831855f,
            infiniteRepeatable(tween(5200, easing = LinearEasing)), label = "star phase")
    } else remember { mutableFloatStateOf(0f) }
    val paint = remember { Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG) }
    val label = remember { TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 56f } }
    val fullScreenLabel = remember {
        TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 25f
            color = 0xFFEDF6FF.toInt()
            setShadowLayer(3f, 0f, 1f, 0xFF0A142A.toInt())
        }
    }
    val labelWidth = (1456f / LabRules.starColumns(stars.size) - 16f).coerceAtLeast(25f)
    val titles = remember(stars, labelWidth) {
        stars.map {
            StaticLayout.Builder.obtain(it.memory.title, 0, it.memory.title.length, fullScreenLabel, labelWidth.toInt())
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setIncludePad(false)
                .setMaxLines(2)
                .setEllipsize(TextUtils.TruncateAt.END)
                .build()
        }
    }
    fun position(index: Int): Offset {
        val star = stars[index]
        return Offset(star.x, star.y + if (interactive) sin(phase.value + index * 1.7f) * 9f else 0f)
    }
    fun fit(width: Int, height: Int) = minOf(width.toFloat() / SkyWidth, height.toFloat() / SkyHeight)
    fun center(width: Int, height: Int) = Offset(width / 2f, height / 2f)
    val skyCenter = Offset(SkyWidth / 2f, SkyHeight / 2f)
    Canvas(modifier.clipToBounds().semantics {
        contentDescription = "校园记忆星图，共 ${stars.size} 个事件。"
    }.pointerInput(stars, interactive) {
        awaitEachGesture {
            val first = awaitFirstDown()
            val viewportCenter = center(size.width, size.height)
            val fitScale = fit(size.width, size.height)
            val initialScale = fitScale * camera.scale
            val point = (first.position - viewportCenter - camera.pan) / initialScale + skyCenter
            val nearest = stars.indices.minByOrNull { (position(it) - point).getDistance() }
            val selected = nearest?.takeIf {
                (position(it) - point).getDistance() <= maxOf(25f, 18.dp.toPx() / initialScale)
            }?.let { stars[it].memory }
            pressedId = selected?.id
            var moved = false
            try {
                do {
                    val event = awaitPointerEvent()
                    val primary = event.changes.firstOrNull { it.id == first.id } ?: break
                    val multiTouch = event.changes.count { it.pressed } > 1
                    if (multiTouch || (primary.position - first.position).getDistance() > viewConfiguration.touchSlop) {
                        moved = true
                        pressedId = null
                    }
                    if (event.changes.any { it.isConsumed }) break
                    if (moved && interactive && event.changes.any { it.pressed }) {
                        val old = camera
                        val zoom = (old.scale * event.calculateZoom()).coerceIn(1f, 5f)
                        val anchor = event.calculateCentroid(useCurrent = false) - viewportCenter
                        val pan = old.pan + event.calculatePan() + (anchor - old.pan) * (1f - zoom / old.scale)
                        val maxX = ((SkyWidth * fitScale * zoom - size.width) / 2).coerceAtLeast(0f)
                        val maxY = ((SkyHeight * fitScale * zoom - size.height) / 2).coerceAtLeast(0f)
                        camera = SkyCamera(zoom, Offset(pan.x.coerceIn(-maxX, maxX), pan.y.coerceIn(-maxY, maxY)))
                        event.changes.forEach { it.consume() }
                    }
                    if (!primary.pressed && !moved && selected != null &&
                        primary.uptimeMillis - first.uptimeMillis < viewConfiguration.longPressTimeoutMillis) {
                        primary.consume()
                        openStar(selected)
                    }
                } while (event.changes.any { it.pressed })
            } finally {
                pressedId = null
            }
        }
    }) {
        val positions = stars.indices.map(::position)
        val scale = minOf(size.width / SkyWidth, size.height / SkyHeight) * camera.scale
        val native = drawContext.canvas.nativeCanvas
        paint.alpha = 255
        if (interactive) native.drawBitmap(background, null, RectF(0f, 0f, size.width, size.height), paint)
        native.save()
        native.translate(size.width / 2 + camera.pan.x, size.height / 2 + camera.pan.y)
        native.scale(scale, scale)
        native.translate(-skyCenter.x, -skyCenter.y)
        if (!interactive) native.drawBitmap(background, 0f, 0f, paint)
        drawStars(native, stars, positions, paint)
        val selected = stars.indexOfFirst { it.memory.id == (pressedId ?: openedId) }
        if (interactive) {
            positions.forEachIndexed { index, point ->
                if (index != selected) {
                    val title = titles[index]
                    val halfWidth = title.width / 2f
                    val x = point.x.coerceIn(halfWidth + 8f, SkyWidth - halfWidth - 8f)
                    native.save()
                    native.translate(x - halfWidth, point.y + 18f)
                    title.draw(native)
                    native.restore()
                }
            }
        }
        if (selected >= 0) drawStarName(native, stars[selected].memory.title, positions[selected], paint, label)
        native.restore()
    }
}

private fun placeStars(memories: List<LabMemory>) = memories.asReversed().mapIndexed { index, memory ->
    val (x, y) = LabRules.starPosition(memory.id, index, memories.size)
    SkyStar(memory, x * SkyWidth, y * SkyHeight)
}

private fun renderSky(stars: List<SkyStar>, periodLabel: String, pixelWidth: Int): Bitmap {
    val bitmap = renderBackground(stars.size, periodLabel, pixelWidth)
    val canvas = NativeCanvas(bitmap)
    val scale = pixelWidth.toFloat() / SkyWidth
    canvas.scale(scale, scale)
    drawStars(canvas, stars, stars.map { Offset(it.x, it.y) }, Paint(Paint.ANTI_ALIAS_FLAG))
    return bitmap
}

private fun renderBackground(count: Int, periodLabel: String, pixelWidth: Int, showHeading: Boolean = true): Bitmap {
    val bitmap = Bitmap.createBitmap(pixelWidth, pixelWidth * 9 / 16, Bitmap.Config.ARGB_8888)
    val canvas = NativeCanvas(bitmap)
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
    if (showHeading) {
        paint.color = 0xFFEDF6FF.toInt()
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 56f
        canvas.drawText("校园记忆星图", 72f, 93f, paint)
        paint.typeface = Typeface.DEFAULT
        paint.textSize = 29f
        paint.color = 0xFFBFD8EC.toInt()
        canvas.drawText("$periodLabel  ·  $count 颗记忆", 75f, 146f, paint)
    }

    return bitmap
}

private fun drawStars(canvas: NativeCanvas, stars: List<SkyStar>, positions: List<Offset>, paint: Paint) {
    paint.color = 0x6084BCD6
    paint.strokeWidth = 2.5f
    for (index in 1 until positions.size) {
        val first = positions[index - 1]
        val second = positions[index]
        canvas.drawLine(first.x, first.y, second.x, second.y, paint)
    }
    stars.forEachIndexed { index, star ->
        val (x, y) = positions[index]
        canvas.save()
        canvas.translate(x, y)
        paint.shader = star.halo
        canvas.drawCircle(0f, 0f, 28f, paint)
        paint.shader = null
        paint.color = star.tint
        canvas.drawLine(-13f, 0f, 13f, 0f, paint)
        canvas.drawLine(0f, -13f, 0f, 13f, paint)
        canvas.drawCircle(0f, 0f, 6.5f, paint)
        paint.color = AndroidColor.WHITE
        canvas.drawCircle(0f, 0f, 3.5f, paint)
        canvas.restore()
    }
}

private fun drawStarName(canvas: NativeCanvas, name: String, point: Offset, paint: Paint, label: TextPaint) {
    val text = TextUtils.ellipsize(name, label, 900f, TextUtils.TruncateAt.END).toString()
    val width = label.measureText(text) + 44f
    val left = (point.x - width / 2).coerceIn(12f, SkyWidth - width - 12f)
    val bottom = if (point.y > SkyHeight - 130) point.y - 23f else point.y + 106f
    paint.color = 0xF211223D.toInt()
    canvas.drawRoundRect(left, bottom - 82f, left + width, bottom, 15f, 15f, paint)
    label.color = AndroidColor.WHITE
    canvas.drawText(text, left + 22f, bottom - 41f - (label.ascent() + label.descent()) / 2f, label)
}
