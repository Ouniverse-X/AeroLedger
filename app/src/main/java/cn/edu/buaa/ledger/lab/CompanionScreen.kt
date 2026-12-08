package cn.edu.buaa.ledger.lab

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp

@Composable fun LittlePlane(paused: Boolean, state: Int = 1, modifier: Modifier = Modifier) {
    val offset = if (!paused && state != 2) {
        val motion = rememberInfiniteTransition(label = "little-plane-flight")
        val v by motion.animateFloat(-8f, 8f, infiniteRepeatable(tween(if(state == 1) 1600 else 2600), RepeatMode.Reverse), label = "little-plane-breathe")
        v
    } else 0f
    Canvas(modifier.fillMaxWidth().height(170.dp)) {
        val cx = size.width / 2f; val cy = size.height / 2f + offset.dp.toPx()
        for(i in 0..4) drawCircle(Color(0xFF6BA8F9).copy(alpha = .08f * (5 - i)), (24 + i * 14).dp.toPx(), Offset(cx, cy))
        val s = 66.dp.toPx()
        rotate(if(state == 2) 8f else -12f + offset / 4, Offset(cx, cy)) {
            val shape = Path().apply { moveTo(cx - s, cy + s * .3f); lineTo(cx + s, cy - s * .5f); lineTo(cx + s * .18f, cy + s * .66f); lineTo(cx - s * .1f, cy + s * .13f); close() }
            drawPath(shape, Color(0xFFD8EEFF))
            drawLine(Color(0xFF5285F6), Offset(cx - s * .1f, cy + s * .13f), Offset(cx + s, cy - s * .5f), 2.dp.toPx())
            drawLine(Color(0xFF5285F6), Offset(cx - s * .1f, cy + s * .13f), Offset(cx - s * .36f, cy + s * .55f), 2.dp.toPx())
        }
        if(state == 1 && !paused) {
            val trail = Path().apply { moveTo(cx - s * 1.8f, cy + s * .8f); cubicTo(cx - s * 2.4f, cy, cx - s * .7f, cy + s * 1.2f, cx - s, cy + s * .5f) }
            drawPath(trail, Color(0xFF85B8F8).copy(alpha = .5f), style = Stroke(1.dp.toPx()))
        }
    }
}

@Composable fun CompanionScreen(state: LabSnapshot, actions: LabActions) {
    val echoed = state.echoes.count { it.rating.isNotBlank() }
    val progress = listOf(
        Triple("选择的航线", "保存一条平行宇宙方案", state.scenarios.isNotEmpty()),
        Triple("记忆的航线", "为一次校园生活创建事件", state.memories.isNotEmpty()),
        Triple("回声的航线", "回应一张消费回声小票", echoed > 0)
    )
    val completed = progress.count { it.third }
    val flightState = if (state.paused) 2 else if (completed > 0) 1 else 0
    val routes = listOf("parallel", "memory", "echo")
    LabPage {
        LabHero("LITTLE HANG · 纸飞机搭子", "嗨 我是小航", "陪你记录选择\n也陪你收藏校园生活") {
            LittlePlane(state.paused, flightState)
            Text(listOf("待命中", "飞行中", "休憩中")[flightState], color = Color(0xFFD4DDED), style = MaterialTheme.typography.titleMedium)
        }
        LabCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("让小航休息一下", Modifier.weight(1f)); Switch(state.paused, actions.setPaused)
            }
            Text("暂停动画与邀请。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!state.paused) LabCard("今天的小邀请", accent = LabTeal) {
            val destination = if (state.memories.isEmpty()) "memory" else if (echoed == 0) "echo" else "parallel"
            TextButton({ actions.openPage(destination) }) {
                Text(when (destination) { "memory" -> "添加校园记忆"; "echo" -> "回访一笔消费"; else -> "探索平行宇宙账本" })
            }
        }
        LabCard {
            LabSection("我的校园航线", "$completed / ${progress.size} 已点亮")
            LinearProgressIndicator(progress = { completed.toFloat() / progress.size }, Modifier.fillMaxWidth(), color = LabTeal)
            progress.forEachIndexed { i, route ->
                if (i > 0) HorizontalDivider()
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(if (route.third) "✦" else "○", color = if (route.third) LabTeal else LabBlue, style = MaterialTheme.typography.titleLarge)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(route.first, style = MaterialTheme.typography.titleMedium)
                        Text(route.second, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton({ actions.openPage(routes[i]) }) { Text(if (route.third) "回看" else "收集") }
                }
            }
        }
        LabCard("每周生活摘要", accent = LabGold) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("每周汇总提醒", Modifier.weight(1f)); Switch(state.digestEnabled, actions.setDigest)
            }
            Text("周一 19:00", color = LabGold, style = MaterialTheme.typography.titleLarge)
            Text("提醒个人账本里到期的回声与愿望。系统省电设置可能延迟通知。", style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(actions.pinWidget, Modifier.fillMaxWidth()) { Text("把小航放到桌面") }
        Text("桌面显示小航状态和快捷入口。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
