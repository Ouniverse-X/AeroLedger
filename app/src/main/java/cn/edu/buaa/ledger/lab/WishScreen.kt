package cn.edu.buaa.ledger.lab

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.edu.buaa.ledger.LedgerRules

@Composable fun WishScreen(state: LabSnapshot, actions: LabActions) {
    var editing by rememberSaveable { mutableStateOf<LabWish?>(null) }
    var showEditor by rememberSaveable { mutableStateOf(false) }
    val now = labNow()
    if (showEditor) {
        var title by rememberSaveable(editing?.id) { mutableStateOf(editing?.title ?: "") }
        var amount by rememberSaveable(editing?.id) { mutableStateOf(editing?.amountCents?.let(LabRules::money) ?: "") }
        var reason by rememberSaveable(editing?.id) { mutableStateOf(editing?.reason ?: "") }
        var error by remember { mutableStateOf<String?>(null) }
        AlertDialog(onDismissRequest = { showEditor = false }, title = { Text(if(editing == null) "寄给48小时后的自己" else "修改愿望便签") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LabInput(title, { title = it.take(40) }, "想要什么")
                LabInput(amount, { amount = it.take(12) }, "预计价格（元）")
                LabInput(reason, { reason = it.take(300) }, "此刻想买的理由", 3)
                Text("从创建时刻起等待48小时\n修改便签不缩短冷静期", style = MaterialTheme.typography.bodySmall)
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            } }, confirmButton = { TextButton({
                runCatching {
                    require(title.isNotBlank()) { "请写一个愿望名称" }
                    val cents = LedgerRules.parseMoney(amount)
                    actions.saveWish(editing?.copy(title = title, amountCents = cents, reason = reason)
                        ?: LabWish(dataset = state.dataset, title = title, amountCents = cents, reason = reason))
                    showEditor = false
                }.onFailure { error = it.message }
            }) { Text("放进快递柜") } }, dismissButton = { TextButton({ showEditor = false }) { Text("取消") } })
    }
    LabPage {
        LabHero("FUTURE LOCKER · 未来快递柜", "把想要寄给未来", "等48小时再打开便签\n给此刻的心动一点时间", LabGold) {
            Text("${state.wishes.count { it.status == "waiting" && LabRules.ready(it.unlockAt, now) }} 个柜门 已经可以打开")
        }
        Button({ editing = null; showEditor = true }, Modifier.fillMaxWidth()) { Text("存入一个新愿望") }
        val cancelled = state.wishes.filter { it.status == "changed" }.sumOf { it.amountCents }
        LabCard("留给生活的另一种可能", "取消的计划金额 · 不计入收入或实际结余", LabGold) { LabMoney(cancelled, LabGold) }
        if (state.wishes.isEmpty()) LabEmpty("快递柜还空着", "先写下一个想买的东西 以及你此刻想要它的原因")
        state.wishes.forEachIndexed { index, wish ->
            val ready = LabRules.ready(wish.unlockAt, now)
            LabCard("${(index + 1).toString().padStart(2, '0')}  ${wish.title}", "${labTime(wish.createdAt)} 寄出", LabGold) {
                LabPill(when(wish.status) { "changed" -> "愿望改变了"; "purchased" -> "已购买并关联"; "kept" -> "依然想要"; else -> if(ready) "柜门已开启" else "冷静期中" }, LabGold)
                LabMoney(wish.amountCents, LabGold)
                Text("“${wish.reason.ifBlank { "写给未来的自己" }}”")
                if (!ready) {
                    val hours = ((wish.unlockAt - now + 3599999) / 3600000).coerceAtLeast(1)
                    Text("还需约 $hours 小时 · ${labTime(wish.unlockAt)} 开启", style = MaterialTheme.typography.bodySmall)
                    LinearProgressIndicator(progress = { ((now - wish.createdAt).toFloat() / (48 * 3600000L)).coerceIn(0f, 1f) }, Modifier.fillMaxWidth(), color = LabGold)
                } else if (wish.status != "purchased") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton({ actions.decideWish(wish, "kept") }) { Text("依然想要") }
                        TextButton({ actions.decideWish(wish, "changed") }) { Text("愿望改变了") }
                    }
                    if (wish.status != "changed") Button({ actions.purchase(wish) }) { Text("已经购买 · 核对后记账") }
                }
                if (wish.status != "purchased") TextButton({ editing = wish; showEditor = true }) { Text("修改便签") }
                if (wish.status == "purchased") state.entries.firstOrNull { it.id == wish.transactionId }?.let { e -> TextButton({ actions.openEntry(e) }) { Text("查看关联账目") } }
            }
        }
    }
}
