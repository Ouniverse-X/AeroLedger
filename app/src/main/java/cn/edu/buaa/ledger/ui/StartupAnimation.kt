package cn.edu.buaa.ledger.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import cn.edu.buaa.ledger.R

@Composable
internal fun StartupAnimation(ready: Boolean, onFinished: () -> Unit) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(ready) {
        if (ready) {
            progress.animateTo(1f, tween(durationMillis = 700, easing = LinearEasing))
            onFinished()
        }
    }

    val colors = MaterialTheme.colorScheme
    val backdrop = if (ready) {
        Brush.radialGradient(listOf(colors.primaryContainer, colors.background))
    } else {
        SolidColor(colors.background)
    }
    Box(
        Modifier.fillMaxSize()
            .graphicsLayer { alpha = 1f - ((progress.value - .70f) / .30f).coerceIn(0f, 1f) }
            .background(backdrop)
            .clickable(onClickLabel = "跳过启动动画", onClick = onFinished)
            .safeDrawingPadding(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            Modifier.graphicsLayer {
                val reveal = FastOutSlowInEasing.transform((progress.value / .50f).coerceIn(0f, 1f))
                scaleX = .82f + .18f * reveal
                scaleY = scaleX
                alpha = .65f + .35f * reveal
                translationY = 12.dp.toPx() * (1f - reveal)
            },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Image(painterResource(R.drawable.ic_ledger), contentDescription = null, Modifier.size(80.dp))
            Text("航小账", color = colors.onBackground, style = MaterialTheme.typography.displayLarge)
        }
    }
}
