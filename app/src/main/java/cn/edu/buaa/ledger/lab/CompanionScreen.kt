package cn.edu.buaa.ledger.lab

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
    var preview by rememberSaveable { mutableIntStateOf(1) }
    val echoed = state.echoes.count { it.rating.isNotBlank() }
    val progress = listOf(
        Triple("选择的航线", "保存一条平行宇宙方案", state.scenarios.isNotEmpty()),
        Triple("记忆的航线", "为一次校园生活创建事件", state.memories.isNotEmpty()),
        Triple("回声的航线", "回应一张消费回声小票", echoed > 0)
    )
    LabPage {
        LabHero("LITTLE HANG · 纸飞机搭子", "嗨 我是小航", "陪你记录选择\n也陪你收藏校园生活") {
            LittlePlane(state.paused, if(state.paused) 2 else preview)
            Text(if(state.paused) "休憩中 · 你可以按自己的节奏回来" else listOf("待命中 · 听一听今天的生活", "飞行中 · 一起收集新的航线", "休憩中 · 把时间留给生活")[preview])
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("待命", "飞行", "休憩").forEachIndexed { i, label -> FilterChip(preview == i, { preview = i }, enabled = !state.paused, label = { Text(label) }, colors = labChipColors()) }
        }
        LabCard("按自己的节奏", "暂停会停止小航动画与邀请展示 不影响记账或已保存的故事") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("让小航休息一下", Modifier.weight(1f)); Switch(state.paused, actions.setPaused)
            }
        }
        if (!state.paused) LabCard("今天的小邀请", accent = LabTeal) {
            Text(when { state.memories.isEmpty() -> "给这个周末取个名字吧"; echoed == 0 -> "选一笔你还想再体验的消费"; else -> "看看另一种选择 会驶向哪里" })
            TextButton({ actions.openPage(if(state.memories.isEmpty()) "memory" else if(echoed == 0) "echo" else "parallel") }) { Text("和小航一起去") }
        }
        LabSection("我的校园航线", "${progress.count { it.third }} / ${progress.size} 已点亮")
        progress.forEachIndexed { i, route -> LabCard("${if(route.third) "✦" else "○"}  ${route.first}", route.second,
            if(route.third) LabTeal else LabBlue) {
            LinearProgressIndicator(progress = { if(route.third) 1f else 0f }, Modifier.fillMaxWidth(), color = if(route.third) LabTeal else LabBlue)
            TextButton({ actions.openPage(listOf("parallel", "memory", "echo")[i]) }) { Text(if(route.third) "回看这条航线" else "开始收集") }
        } }
        LabCard("每周一封生活摘要", "周一19:00\n收取个人账本里到期的回声与愿望", LabGold) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("每周汇总提醒", Modifier.weight(1f)); Switch(state.digestEnabled, actions.setDigest)
            }
            Text("提醒为系统弹性通知 可能受省电设置影响；可随时关闭", style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(actions.pinWidget, Modifier.fillMaxWidth()) { Text("把小航放到桌面") }
        Text("桌面显示状态快照和快捷入口 完整动画留在应用内", style = MaterialTheme.typography.bodySmall)
    }
}
