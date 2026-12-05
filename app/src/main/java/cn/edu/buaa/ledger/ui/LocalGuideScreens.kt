package cn.edu.buaa.ledger.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cn.edu.buaa.ledger.domain.DemoLedger
import cn.edu.buaa.ledger.domain.money
import cn.edu.buaa.ledger.domain.monthEntries
import cn.edu.buaa.ledger.domain.totals
import cn.edu.buaa.ledger.ui.components.Panel
import cn.edu.buaa.ledger.ui.components.Subtitle
import cn.edu.buaa.ledger.ui.components.categoryName
import java.time.LocalDate
import java.time.YearMonth

@Composable
internal fun LocalHelpScreen() {
    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Panel { Text("快速记账"); Subtitle("手动输入、粘贴文本或从相册选图。核对后点击保存才会入账。") } }
        item { Panel { Text("桌面组件"); Subtitle("在设置添加快捷记账，也可以长按桌面空白处，从小组件列表添加航小账。") } }
        item { Panel { Text("缴费提醒"); Subtitle("在计划中选择提醒时间，在设置中检查系统通知权限。") } }
        item { Panel { Text("转移账目"); Subtitle("在设置中导出 CSV。文件只包含账目，预算和缴费计划需另行记录。") } }
    }
}

@Composable
internal fun CampusSampleScreen(today: LocalDate) {
    val sample = remember(today) { DemoLedger.create(today) }
    val entries = sample.monthEntries(YearMonth.from(today))
    val totals = entries.totals()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Panel {
                Text("独立校园示例", style = MaterialTheme.typography.titleMedium)
                Subtitle("仅供浏览，这些虚构记录不会写入个人账本。")
                Text("收入 ¥${totals.income.money()} · 支出 ¥${totals.expense.money()}")
            }
        }
        items(entries, key = { it.id }) { entry ->
            Panel {
                Text(categoryName(entry.categoryCode), style = MaterialTheme.typography.titleSmall)
                Subtitle("${entry.note} · ¥${entry.amountCents.money()}")
            }
        }
    }
}
