package cn.edu.buaa.ledger.lab

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cn.edu.buaa.ledger.ui.components.categoryName
import java.time.YearMonth

@Composable fun DetectiveScreen(state: LabSnapshot, actions: LabActions) {
    var monthText by rememberSaveable { mutableStateOf(YearMonth.from(state.today).toString()) }
    var showHandled by rememberSaveable { mutableStateOf(false) }
    var rulesExpanded by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<LabClue?>(null) }
    val month = YearMonth.parse(monthText)
    val clues = remember(state.entries, month, state.today) { LabRules.detect(state.entries, month, state.today) }
    selected?.let { clue ->
        val old = state.resolutions.firstOrNull { it.clueKey == clue.key }
        var note by rememberSaveable(clue.key) { mutableStateOf(old?.note ?: "") }
        AlertDialog(onDismissRequest = { selected = null }, title = { Text("给这条线索一个解释") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(clue.evidence)
                LabInput(note, { note = it.take(300) }, "例如：去程和返程是两次正常消费", 3)
            } }, confirmButton = { TextButton({ actions.resolve(clue, "normal", note); selected = null }) { Text("保存为正常消费") } },
            dismissButton = { TextButton({ selected = null }) { Text("返回核对") } })
    }
    LabPage {
        LabHero("LEDGER DETECTIVE · 账单侦探", "每条线索都有依据", "发现需要核对的消费，并记录你的解释。", LabTeal) {
            val pendingCount = clues.count { c -> state.resolutions.none { it.clueKey == c.key && it.status != "open" } }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(pendingCount.toString(), color = Color(0xFF5BE2D8), style = MaterialTheme.typography.headlineMedium)
                Text("条待核对线索")
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton({ monthText = month.minusMonths(1).toString() }) { Text("← 上个月") }
            TextButton({ monthText = YearMonth.from(state.today).toString() }) { Text(monthText) }
            TextButton({ if (month < YearMonth.from(state.today)) monthText = month.plusMonths(1).toString() }, enabled = month < YearMonth.from(state.today)) { Text("下个月 →") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!showHandled, { showHandled = false }, label = { Text("待核对") }, colors = labChipColors())
            FilterChip(showHandled, { showHandled = true }, label = { Text("已整理") }, colors = labChipColors())
        }
        LabCard(accent = LabTeal) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("判定依据", style = MaterialTheme.typography.titleMedium)
                TextButton({ rulesExpanded = !rulesExpanded }) { Text(if (rulesExpanded) "收起说明" else "查看说明") }
            }
            if (rulesExpanded) {
                Text("同日同额", fontWeight = FontWeight.Medium, color = LabTeal)
                Text("同一天有多笔金额相同的支出时，提示核对。", style = MaterialTheme.typography.bodySmall)
                Text("类别支出变化", fontWeight = FontWeight.Medium, color = LabTeal)
                Text("支出达到此前 2～3 个有记录月份均值的 2 倍，且至少增加 50 元。历史不足时不生成此类线索。", style = MaterialTheme.typography.bodySmall)
                Text("线索可追溯到原账目，需要你确认处理。", style = MaterialTheme.typography.bodySmall)
            }
        }
        val visible = clues.filter { clue ->
            val handled = state.resolutions.any { it.clueKey == clue.key && it.status != "open" }
            handled == showHandled
        }
        if (visible.isEmpty()) LabEmpty("本月没有${if(showHandled) "已整理" else "待核对"}线索", "")
        visible.forEach { clue ->
            val resolution = state.resolutions.firstOrNull { it.clueKey == clue.key }
            LabCard(if (clue.kind == "duplicate") "同日同额" else "${categoryName(clue.category)}支出变化", accent = LabTeal) {
                if (clue.kind == "duplicate") {
                    val entry = state.entries.firstOrNull { it.id in clue.entryIds }
                    entry?.let { Text(it.date.toString(), style = MaterialTheme.typography.bodySmall) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("笔数", style = MaterialTheme.typography.bodySmall)
                            Text("${clue.entryIds.size} 笔", style = MaterialTheme.typography.headlineSmall, color = LabTeal)
                        }
                        Column(Modifier.weight(1f)) {
                            Text("单笔金额", style = MaterialTheme.typography.bodySmall)
                            LabMoney(entry?.amountCents ?: clue.amountCents / clue.entryIds.size.coerceAtLeast(1), LabTeal, 21)
                        }
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text("本月支出", style = MaterialTheme.typography.bodySmall)
                            LabMoney(clue.amountCents, LabRose, 21)
                        }
                        Column(Modifier.weight(1f)) {
                            Text("历史月均", style = MaterialTheme.typography.bodySmall)
                            LabMoney(clue.referenceCents, LabTeal, 21)
                        }
                    }
                    Text("增加 ¥ ${LabRules.money(clue.amountCents - clue.referenceCents)}", color = LabRose, style = MaterialTheme.typography.bodyMedium)
                }
                HorizontalDivider()
                LabLinkedEntries(clue.entryIds, state.entries, actions.openEntry)
                if (resolution?.note?.isNotBlank() == true) {
                    Text("我的解释", style = MaterialTheme.typography.labelMedium)
                    Text(resolution.note, style = MaterialTheme.typography.bodyMedium)
                }
                if (showHandled) {
                    Text(if(resolution?.status == "normal") "已标记正常消费" else "已忽略这条线索", color = LabTeal)
                    TextButton({ actions.resolve(clue, "open", resolution?.note ?: "") }) { Text("重新核对") }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton({ selected = clue }) { Text("正常消费 / 补充解释") }
                        TextButton({ actions.resolve(clue, "ignored", resolution?.note ?: "") }) { Text("忽略") }
                    }
                }
            }
        }
    }
}
