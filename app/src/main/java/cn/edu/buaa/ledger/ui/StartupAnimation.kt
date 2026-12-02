package cn.edu.buaa.ledger.ui

import android.media.AudioAttributes
import android.media.SoundPool
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import cn.edu.buaa.ledger.R
import kotlin.math.sin

private const val WritingStart = 360f
private const val StrokeDuration = 150f
private const val RowTransitionDuration = 50f
private const val RowDuration = StrokeDuration + RowTransitionDuration
private const val CampusFadeEnd = 2400
private const val HoldDuration = 3000
private const val ExitDuration = 850
private const val ExitStart = CampusFadeEnd + HoldDuration
private const val StartupDuration = ExitStart + ExitDuration
private const val WritingVolume = .32f
private val EntryWidths = listOf(43f, 36f, 29f)

@Composable
internal fun StartupAnimation(ready: Boolean, onFinished: () -> Unit) {
    val progress = remember { Animatable(0f) }
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(ready, lifecycle) {
        if (!ready) return@LaunchedEffect

        val sounds = SoundPool.Builder()
            .setMaxStreams(1)
            .setAudioAttributes(AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build())
            .build()
        var loaded = false
        var stream = 0
        val pauseObserver = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE && stream != 0) {
                sounds.stop(stream)
                stream = 0
            }
        }
        try {
            sounds.setOnLoadCompleteListener { _, _, status -> loaded = status == 0 }
            val stroke = sounds.load(context, R.raw.startup_pen_stroke, 1)
            lifecycle.addObserver(pauseObserver)
            var nextRow = 0
            progress.animateTo(StartupDuration.toFloat(), tween(StartupDuration, easing = LinearEasing)) {
                while (nextRow < EntryWidths.size && value >= strokeStart(nextRow)) {
                    if (value < strokeStart(nextRow) + StrokeDuration && loaded &&
                        lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                    ) {
                        stream = sounds.play(stroke, WritingVolume, WritingVolume, 1, 0, 1f)
                    }
                    nextRow++
                }
            }
        } finally {
            lifecycle.removeObserver(pauseObserver)
            sounds.release()
        }
        onFinished()
    }

    val colors = MaterialTheme.colorScheme
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { alpha = 1f - reveal(progress.value, ExitStart.toFloat(), StartupDuration.toFloat()) }
            .background(colors.background)
            .clickable(onClickLabel = "跳过启动动画", onClick = onFinished)
            .safeDrawingPadding(),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painterResource(R.drawable.startup_campus),
            contentDescription = null,
            modifier = Modifier.align(Alignment.BottomCenter).widthIn(max = 540.dp).fillMaxWidth()
                .aspectRatio(2f)
                .graphicsLayer { alpha = .45f * reveal(progress.value, 1650f, CampusFadeEnd.toFloat()) },
            colorFilter = ColorFilter.tint(colors.onPrimaryContainer)
        )
        Column(
            Modifier.padding(horizontal = 20.dp).offset(y = (-22).dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Canvas(Modifier.size(142.dp, 112.dp)) {
                val time = progress.value
                val book = reveal(time, 0f, 280f)
                val pen = reveal(time, 230f, WritingStart) * (1f - reveal(time, 940f, 1100f))
                val unit = size.width / 142f
                scale(unit, unit, pivot = Offset.Zero) {
                    drawRoundRect(colors.primary, Offset(25f, 9f), Size(82f, 94f),
                        CornerRadius(12f), alpha = book)
                    drawRoundRect(colors.surface, Offset(36f, 16f), Size(64f, 80f),
                        CornerRadius(7f), alpha = book)
                    drawLine(colors.onPrimary, Offset(30f, 28f), Offset(30f, 85f),
                        strokeWidth = 2f, cap = StrokeCap.Round, alpha = book * .65f)
                    for ((index, width) in EntryWidths.withIndex()) {
                        val rowStart = strokeStart(index)
                        val ink = ((time - rowStart) / StrokeDuration).coerceIn(0f, 1f)
                        val y = 38f + index * 17f
                        if (ink > 0f) {
                            drawLine(colors.primary, Offset(47f, y), Offset(47f + width * ink, y),
                                strokeWidth = 3f, cap = StrokeCap.Round)
                        }
                    }
                    if (pen > 0f) {
                        val writing = (time - WritingStart).coerceAtLeast(0f)
                        val row = (writing / RowDuration).toInt().coerceAtMost(EntryWidths.lastIndex)
                        val elapsed = writing - row * RowDuration
                        val ink = (elapsed / StrokeDuration).coerceIn(0f, 1f)
                        val lift = ((elapsed - StrokeDuration) / RowTransitionDuration).coerceIn(0f, 1f)
                        val nextRow = if (row < EntryWidths.lastIndex) lift else 0f
                        val x = 47f + EntryWidths[row] * ink * (1f - nextRow)
                        val y = 38f + row * 17f + 17f * nextRow -
                            6f * sin(lift * Math.PI).toFloat()
                        val tip = Offset(x, y)
                        rotate(37f, pivot = tip) {
                            drawLine(colors.onSurface, tip, tip - Offset(0f, 36f),
                                strokeWidth = 7f, cap = StrokeCap.Round, alpha = pen)
                            drawLine(colors.primary, tip, tip - Offset(0f, 6f),
                                strokeWidth = 3f, cap = StrokeCap.Round, alpha = pen)
                        }
                    }
                }
            }
            Text("航小账", Modifier.graphicsLayer { alpha = reveal(progress.value, 1030f, 1510f) },
                color = colors.onBackground, fontSize = 30.sp, style = MaterialTheme.typography.displayLarge)
            Text("Every cent make sense.", Modifier.graphicsLayer { alpha = reveal(progress.value, 1330f, 1880f) },
                color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center)
        }
    }
}

private fun strokeStart(index: Int): Float = WritingStart + index * RowDuration

private fun reveal(time: Float, start: Float, end: Float): Float =
    FastOutSlowInEasing.transform(((time - start) / (end - start)).coerceIn(0f, 1f))
