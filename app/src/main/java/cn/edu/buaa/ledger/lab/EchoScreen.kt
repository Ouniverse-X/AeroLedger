package cn.edu.buaa.ledger.lab

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable fun EchoScreen(state: LabSnapshot, actions: LabActions) {
    var picker by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<LabEcho?>(null) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val now = labNow()
    val weekly = LabRules.echoSummary(state.echoes, now - 7 * 86400000L)
    if (picker) LabEntryPicker(state.entries.filter { it.type == "expense" }, single = true,
        onConfirm = { ids -> state.entries.firstOrNull { it.id in ids }?.let { actions.markEcho(it, 3) }; picker = false }, onDismiss = { picker = false })
    selected?.let { echo ->
        var rating by rememberSaveable(echo.id) { mutableStateOf(echo.rating) }
        var reason by rememberSaveable(echo.id) { mutableStateOf(echo.reason) }
        AlertDialog(onDismissRequest = { selected = null }, title = { Text("现在 还愿意再买一次吗？") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(echo.title); LabMoney(echo.amountCents, LabRose)
                listOf("willing" to "愿意", "neutral" to "一般", "unwilling" to "不愿意").forEach { (key, label) ->
                    FilterChip(rating == key, { rating = key }, label = { Text(label) }, colors = labChipColors())
                }
                LabInput(reason, { reason = it.take(300) }, "留给自己的原因（可选）", 3)
            } }, confirmButton = { TextButton({ actions.answerEcho(echo, rating, reason); selected = null }, enabled = rating.isNotEmpty()) { Text("保存回声") } },
            dismissButton = { TextButton({ selected = null }) { Text("稍后再想") } })
    }
    LabPage {
        LabHero("SPENDING ECHO · 消费回声", "让感受晚一点抵达", "选一笔消费\n三天后再听听自己的答案", LabRose) {
            Text("${state.echoes.count { it.rating.isBlank() && LabRules.ready(it.dueAt, now) }} 封回声 等待回应")
        }
        Button({ picker = true }, Modifier.fillMaxWidth()) { Text("选择一笔消费 · 三天后问我") }
        LabCard("这一周的真实感受", "最近 7 天 · ${weekly.answered} 次回应", LabRose) {
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Text("愿意 ${weekly.willing}"); Text("一般 ${weekly.neutral}"); Text("不愿意 ${weekly.unwilling}")
            }
            if (weekly.answered > 0) Text("愿意再体验的消费金额 ¥${LabRules.money(weekly.willingCents)}\n这不是节省额 也不改变账目", style = MaterialTheme.typography.bodySmall)
            else Text("还没有评价\n先选一笔想再想一想的消费")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("回访箱", "已回应", "等待沉淀").forEachIndexed { i, label -> FilterChip(tab == i, { tab = i }, label = { Text(label) }, colors = labChipColors()) }
        }
        val rows = state.echoes.filter { when(tab) { 0 -> it.rating.isBlank() && LabRules.ready(it.dueAt, now); 1 -> it.rating.isNotBlank(); else -> it.rating.isBlank() && !LabRules.ready(it.dueAt, now) } }
        if (rows.isEmpty()) LabEmpty("这一页安静着", "只问你选择过的消费 不替你判断值不值得")
        rows.forEach { echo -> LabCard(echo.title, "${echo.date} · 原始支出", LabRose) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LabMoney(echo.amountCents, LabRose, 24)
                LabPill(when(echo.rating) { "willing" -> "愿意再买"; "neutral" -> "一般"; "unwilling" -> "不愿意"; else -> if (LabRules.ready(echo.dueAt, now)) "回声已到" else "${labTime(echo.dueAt)} 开启" }, LabRose)
            }
            if (echo.reason.isNotBlank()) Text(echo.reason)
            if (LabRules.ready(echo.dueAt, now)) OutlinedButton({ selected = echo }) { Text(if(echo.rating.isBlank()) "回应这张小票" else "修改我的评价") }
            state.entries.firstOrNull { it.id == echo.entryId }?.let { e -> TextButton({ actions.openEntry(e) }) { Text("核对原始账目") } }
                ?: Text("原账目已删除；回访快照仍保留", style = MaterialTheme.typography.bodySmall)
        } }
    }
}
