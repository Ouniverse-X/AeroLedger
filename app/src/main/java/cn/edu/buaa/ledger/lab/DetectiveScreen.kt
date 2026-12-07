package cn.edu.buaa.ledger.lab

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.edu.buaa.ledger.ui.components.categoryName
import java.time.YearMonth

@Composable fun DetectiveScreen(state: LabSnapshot, actions: LabActions) {
    var monthText by rememberSaveable { mutableStateOf(YearMonth.from(state.today).toString()) }
    var showHandled by rememberSaveable { mutableStateOf(false) }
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
        LabHero("LEDGER DETECTIVE · 账单侦探", "每条线索都有依据", "沿着账目找答案\n给每一次消费补上生活的注脚", LabTeal) {
            Text("${clues.count { c -> state.resolutions.none { it.clueKey == c.key && it.status != "open" } }} 条线索 等你来看看")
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
        LabCard("侦探的两条规则", "每条均可追溯到账目 不自动删除、合并或修改", LabTeal) {
            Text("01  同一天、同金额的多笔支出 邀请一起核对", style = MaterialTheme.typography.bodySmall)
            Text("02  类别支出达到此前2～3个有记录月份均值的2倍 且增加至少50元\n历史不足时不下判断", style = MaterialTheme.typography.bodySmall)
        }
        val visible = clues.filter { clue ->
            val handled = state.resolutions.any { it.clueKey == clue.key && it.status != "open" }
            handled == showHandled
        }
        if (visible.isEmpty()) LabEmpty("本月没有${if(showHandled) "已整理" else "待核对"}线索", "这不是对消费的评分\n继续记录 合计和明细依然可以随时核对")
        visible.forEach { clue ->
            val resolution = state.resolutions.firstOrNull { it.clueKey == clue.key }
            LabCard(clue.title, accent = LabTeal) {
                LabPill(if(clue.kind == "duplicate") "同日同额 · 待核对" else "${categoryName(clue.category)} · 历史对比", LabTeal)
                Text(clue.evidence)
                LabLinkedEntries(clue.entryIds, state.entries, actions.openEntry)
                if (resolution?.note?.isNotBlank() == true) Text("我的解释：${resolution.note}")
                if (showHandled) {
                    Text(if(resolution?.status == "normal") "已标记正常消费" else "已忽略这条线索", color = LabTeal)
                    TextButton({ actions.resolve(clue, "open", resolution?.note ?: "") }) { Text("重新核对") }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton({ selected = clue }) { Text("正常消费 / 补充解释") }
                        TextButton({ actions.resolve(clue, "ignored", resolution?.note ?: "") }) { Text("忽略") }
                    }
                    Text("如需修正账目 请打开上方原始记录 核对后修改", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
