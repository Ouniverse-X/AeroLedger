package cn.edu.buaa.ledger.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import cn.edu.buaa.ledger.R
import cn.edu.buaa.ledger.data.TransactionEntity
import cn.edu.buaa.ledger.domain.*
import cn.edu.buaa.ledger.ui.components.*
import cn.edu.buaa.ledger.ui.theme.LocalThemeColor
import java.time.LocalTime
import java.time.YearMonth

@Composable
fun HomeScreen(
    data: LedgerData,
    onRecord: () -> Unit,
    onBills: () -> Unit,
    onStatistics: () -> Unit,
    onPlans: () -> Unit,
    onBudget: () -> Unit,
    onEntry: (TransactionEntity) -> Unit,
    onLab: () -> Unit = {}
) {
    val month = YearMonth.from(rememberDeviceDate())
    val totals = data.monthEntries(month).totals()
    val budget = data.budget(month)
    val recent = data.entries.sortedWith(
        compareByDescending<TransactionEntity> { it.dateEpochDay }.thenByDescending { it.createdAt }
    ).take(3)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item { WelcomeBanner() }
        item { HomeTotalsCard(month.toString(), totals) }
        item { HomeBudgetCard(budget, totals.expense, onBudget) }
        item {
            Surface(onClick = onLab, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(23.dp),
                color = Color(0xFF142744), contentColor = Color.White) {
                Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(15.dp)) {
                    Icon(Icons.Outlined.AutoAwesome, null, Modifier.size(34.dp), tint = Color(0xFF90D5E4))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("校园实验室", style = MaterialTheme.typography.titleLarge)
                        Text("探索选择 · 听见回声 · 收藏记忆", color = Color(0xFFBECEE4), style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(Icons.Outlined.ChevronRight, "打开校园实验室")
                }
            }
        }
        item {
            Panel {
                Text("快捷入口", style = MaterialTheme.typography.titleMedium)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    HomeAction(Icons.Outlined.Add, "记一笔", onRecord)
                    HomeAction(Icons.Outlined.ReceiptLong, "账单明细", onBills)
                    HomeAction(Icons.Outlined.BarChart, "统计分析", onStatistics)
                    HomeAction(Icons.Outlined.EventNote, "缴费计划", onPlans)
                }
            }
        }
        item { SectionHeader("最近账单", if (data.entries.isNotEmpty()) "查看全部" else null, onBills) }
        if (recent.isEmpty()) {
            item {
                EmptyState("还没有账单", "记下第一笔校园日常，收支变化就会出现在这里。",
                    "记一笔", onRecord, Icons.Outlined.FlightTakeoff)
            }
        } else item {
            Panel {
                recent.forEachIndexed { index, entry ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .55f))
                    EntryRow(entry) { onEntry(entry) }
                }
            }
        }
    }
}

@Composable
private fun WelcomeBanner() {
    val accent = LocalThemeColor.current
    Box(
        Modifier.fillMaxWidth()
            .background(Brush.linearGradient(listOf(accent.container, Color.White)), RoundedCornerShape(24.dp))
            .heightIn(min = 132.dp)
            .clip(RoundedCornerShape(24.dp))
    ) {
        Column(
            Modifier.align(Alignment.CenterStart)
                .padding(start = 20.dp, top = 18.dp, end = 156.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            val hour = LocalTime.now().hour
            Text(when (hour) {
                in 5..10 -> "早上好！"
                in 11..13 -> "中午好！"
                in 14..18 -> "下午好！"
                else -> "晚上好！"
            }, style = MaterialTheme.typography.titleLarge, color = accent.end)
            Text("掌控收支，轻松起飞", style = MaterialTheme.typography.bodyLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium), color = accent.end)
            Text("AeroLedger · 航小账", style = MaterialTheme.typography.labelMedium, color = accent.start)
        }
        androidx.compose.foundation.Image(
            painter = painterResource(R.drawable.aeroledger_home_plane),
            contentDescription = null,
            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 10.dp).size(width = 144.dp, height = 104.dp),
            contentScale = ContentScale.Fit
        )
    }
}

@Composable
private fun HomeTotalsCard(month: String, totals: Totals) {
    Panel {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(month + " 支出（元）", style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Money(totals.expense, Modifier.fillMaxWidth(), size = 30)
            }
            Icon(Icons.Outlined.BarChart, null, Modifier.size(42.dp)
                .background(MaterialTheme.colorScheme.primaryContainer, RoundedCornerShape(13.dp))
                .padding(9.dp), tint = MaterialTheme.colorScheme.primary)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .55f))
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            HomeTotal("本月收入", totals.income, MaterialTheme.colorScheme.secondary)
            HomeTotal("收支结余", totals.balance, MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun RowScope.HomeTotal(label: String, amount: Long, color: Color) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Money(amount, Modifier.fillMaxWidth(), size = 18, color = color)
    }
}

@Composable
private fun HomeBudgetCard(budget: Long, expense: Long, onBudget: () -> Unit) {
    val progress = if (budget > 0L) (expense.toFloat() / budget).coerceIn(0f, 1f) else 0f
    val percent = if (budget > 0L) (expense.toDouble() / budget * 100).toInt() else 0
    Panel {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.FlightTakeoff, null, tint = MaterialTheme.colorScheme.primary)
            Text("本月预算", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton(onBudget) { Text(if (budget > 0) "调整" else "设置") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("预算 ¥" + budget.money(), style = MaterialTheme.typography.bodyMedium)
            Text("已用 " + percent + "%", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary)
        }
        LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(8.dp),
            color = MaterialTheme.colorScheme.primary, trackColor = MaterialTheme.colorScheme.primaryContainer)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(if (budget > 0) "本月支出 ¥" + expense.money() else "设置预算，掌握本月节奏",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (budget > 0) Text("剩余 ¥" + (budget - expense).coerceAtLeast(0).money(),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun RowScope.HomeAction(icon: ImageVector, title: String, onClick: () -> Unit) {
    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Surface(onClick = onClick, modifier = Modifier.size(48.dp),
            shape = RoundedCornerShape(15.dp), color = MaterialTheme.colorScheme.primaryContainer) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, title, tint = MaterialTheme.colorScheme.primary) }
        }
        Text(title, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}
