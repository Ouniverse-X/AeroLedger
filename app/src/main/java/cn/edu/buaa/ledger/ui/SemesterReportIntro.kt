package cn.edu.buaa.ledger.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import cn.edu.buaa.ledger.R
import cn.edu.buaa.ledger.domain.LedgerData
import cn.edu.buaa.ledger.domain.budget
import cn.edu.buaa.ledger.domain.money
import cn.edu.buaa.ledger.ui.components.categoryName
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.max

private val ReportInk = Color(0xFFF4FAFF)
private val ReportMuted = Color(0xFFB7D3EA)
private val ReportCyan = Color(0xFF29C8FF)
private val ReportBlue = Color(0xFF3E8BFF)
private val ReportGlass = Color(0xC20A2440)
private val CategoryColors = listOf(
    Color(0xFF28CBFF), Color(0xFF397BFF), Color(0xFF7AD5FF),
    Color(0xFF36D3B0), Color(0xFF9D86FF), Color(0xFFFFB65C)
)
private val ReportDateFormat = DateTimeFormatter.ofPattern("yyyy.MM.dd")
private val WeekLabels = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

private data class SemesterWindow(
    val title: String,
    val start: LocalDate,
    val end: LocalDate
) {
    val rangeLabel: String
        get() = start.format(ReportDateFormat) + " — " + end.format(ReportDateFormat)
}

private data class ReportTotals(
    val expense: Long,
    val income: Long,
    val count: Int
) {
    val balance: Long get() = income - expense
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun SemesterReportIntro(
    data: LedgerData,
    onFinished: () -> Unit
) {
    val today = rememberDeviceDate()
    val window = remember(today) { activeSemester(today) }
    val pager = rememberPagerState(pageCount = { 4 })
    val entries = remember(data.entries, window) {
        data.entries.filter { it.dateEpochDay in window.start.toEpochDay()..window.end.toEpochDay() }
    }
    val expenses = remember(entries) { entries.filter { it.type == "expense" } }
    val totals = remember(entries) {
        ReportTotals(
            expense = expenses.sumOf { it.amountCents },
            income = entries.filter { it.type == "income" }.sumOf { it.amountCents },
            count = entries.size
        )
    }
    val months = remember(window) {
        val start = YearMonth.from(window.start)
        val end = YearMonth.from(window.end)
        buildList {
            var month = start
            while (month <= end) {
                add(month)
                month = month.plusMonths(1)
            }
        }
    }
    val monthlySpend = remember(expenses, months) {
        months.map { month ->
            expenses.filter {
                YearMonth.from(LocalDate.ofEpochDay(it.dateEpochDay)) == month
            }.sumOf { it.amountCents }
        }
    }
    val budget = remember(data.budgets, months) { months.sumOf { data.budget(it) } }
    val weekdaySpend = remember(expenses) {
        (1..7).map { day ->
            expenses.filter {
                LocalDate.ofEpochDay(it.dateEpochDay).dayOfWeek.value == day
            }.sumOf { it.amountCents }
        }
    }
    val categorySpend = remember(expenses) {
        expenses.groupBy { it.categoryCode }
            .mapValues { (_, rows) -> rows.sumOf { it.amountCents } }
            .toList()
            .sortedByDescending { it.second }
    }
    val activeDays = remember(entries) { entries.map { it.dateEpochDay }.distinct().size }
    val elapsedDays = ChronoUnit.DAYS.between(window.start, window.end).toInt() + 1
    val budgetPercent = if (budget > 0L) totals.expense.toDouble() * 100.0 / budget else 0.0
    val weekendSpend = weekdaySpend[5] + weekdaySpend[6]
    val weekendPercent = if (totals.expense > 0L) weekendSpend.toDouble() * 100.0 / totals.expense else 0.0
    val topWeekday = weekdaySpend.indices.maxByOrNull { weekdaySpend[it] }
    BackHandler { onFinished() }
    VerticalPager(
        state = pager,
        modifier = Modifier.fillMaxSize(),
        userScrollEnabled = true,
        key = { it }
    ) { page ->
        Box(Modifier.fillMaxSize()) {
            ReportBackdrop(isCover = page == 0)
            when (page) {
                0 -> ReportCover(pager.currentPage, onFinished)
                1 -> if (data.ready) {
                    OverviewPage(window, elapsedDays, activeDays, totals, budget, budgetPercent, months, monthlySpend, pager.currentPage, onFinished)
                } else ReportLoading(window, pager.currentPage, onFinished)
                2 -> if (data.ready) {
                    RhythmPage(window, weekdaySpend, topWeekday, weekendPercent, monthlySpend, months, pager.currentPage, onFinished)
                } else ReportLoading(window, pager.currentPage, onFinished)
                else -> if (data.ready) {
                    ProfilePage(window, totals.expense, categorySpend, pager.currentPage, onFinished)
                } else ReportLoading(window, pager.currentPage, onFinished)
            }
        }
    }
}

private fun activeSemester(today: LocalDate): SemesterWindow {
    return if (today.monthValue in 2..8) {
        val start = LocalDate.of(today.year, 2, 1)
        SemesterWindow(today.year.toString() + " 春季学期", start, LocalDate.of(today.year, 7, 31))
    } else {
        val year = if (today.monthValue == 1) today.year - 1 else today.year
        val start = LocalDate.of(year, 9, 1)
        SemesterWindow(year.toString() + " 秋季学期", start, LocalDate.of(year + 1, 1, 31))
    }.let { term ->
        term.copy(end = minOf(term.end, today))
    }
}

@Composable
private fun ReportBackdrop(isCover: Boolean) {
    Image(
        painter = painterResource(
            if (isCover) R.drawable.semester_report_cover_balanced else R.drawable.semester_report_background
        ),
        contentDescription = null,
        modifier = Modifier.fillMaxSize(),
        contentScale = ContentScale.Crop
    )
    if (!isCover) {
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    0f to Color(0x33031020),
                    .34f to Color(0x22101F35),
                    .72f to Color(0x40101B2B),
                    1f to Color(0x78001020)
                )
            )
        )
    }
}

@Composable
private fun ReportCover(page: Int, onFinished: () -> Unit) {
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 22.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            SkipReportButton(onFinished)
        }
        Spacer(Modifier.weight(1f))
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Icon(Icons.Outlined.KeyboardArrowUp, null, Modifier.size(34.dp), tint = ReportCyan)
            Text("向上滑动查看报告", color = ReportInk, style = MaterialTheme.typography.titleMedium)
            PagerProgress(page, 4)
        }
    }
}

@Composable
private fun OverviewPage(
    window: SemesterWindow,
    elapsedDays: Int,
    activeDays: Int,
    totals: ReportTotals,
    budget: Long,
    budgetPercent: Double,
    months: List<YearMonth>,
    monthlySpend: List<Long>,
    page: Int,
    onFinished: () -> Unit
) {
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        ReportPageHeader("学期数据总览", window, page, onFinished)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ReportMetricCard("记账天数", activeDays.toString(), "天", Modifier.weight(1f), Icons.Outlined.CalendarMonth)
            ReportMetricCard("记录账单", totals.count.toString(), "笔", Modifier.weight(1f), Icons.Outlined.ReceiptLong)
        }
        ReportGlassCard {
            Text("本学期总支出", color = ReportMuted, style = MaterialTheme.typography.bodyMedium)
            GlowMoney(totals.expense, 34.sp)
            HorizontalDivider(color = ReportCyan.copy(alpha = .25f))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("总收入", color = ReportMuted, style = MaterialTheme.typography.labelMedium)
                    Text("¥" + totals.income.money(), color = ReportInk, fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Column(Modifier.weight(1f)) {
                    Text("收支结余", color = ReportMuted, style = MaterialTheme.typography.labelMedium)
                    Text("¥" + totals.balance.money(), color = ReportCyan, fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        ReportGlassCard {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("预算完成度", color = ReportInk, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(if (budget > 0L) "累计预算 ¥" + budget.money() else "本学期尚未设置预算",
                        color = ReportMuted, style = MaterialTheme.typography.labelMedium)
                }
                if (budget > 0L) {
                    GlowValue(String.format(Locale.CHINA, "%.1f%%", budgetPercent), 24.sp)
                    BudgetRing(budgetPercent, Modifier.size(78.dp))
                }
            }
            if (budget > 0L) {
                Text("已支出 ¥" + totals.expense.money() + " · " + elapsedDays + " 天",
                    color = ReportMuted, style = MaterialTheme.typography.labelMedium)
            } else {
                Text("设置月度预算后，这里会显示本学期预算使用情况。",
                    color = ReportMuted, style = MaterialTheme.typography.bodySmall)
            }
        }
        ReportGlassCard(Modifier.weight(1f, fill = false)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("月度支出", color = ReportInk, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("¥", color = ReportCyan, style = MaterialTheme.typography.labelMedium)
            }
            MonthSpendChart(months, monthlySpend, Modifier.fillMaxWidth().height(112.dp))
        }
        ReportFooter(page, 4)
    }
}

@Composable
private fun RhythmPage(
    window: SemesterWindow,
    weekdaySpend: List<Long>,
    topWeekday: Int?,
    weekendPercent: Double,
    monthlySpend: List<Long>,
    months: List<YearMonth>,
    page: Int,
    onFinished: () -> Unit
) {
    val maxWeekday = weekdaySpend.maxOrNull() ?: 0L
    val topLabel = topWeekday?.let { WeekLabels[it] } ?: "—"
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ReportPageHeader("消费节奏轨迹", window, page, onFinished)
        Text("从周一到周日，支出更偏向哪些时刻", color = ReportMuted,
            style = MaterialTheme.typography.bodyMedium)
        ReportGlassCard(Modifier.fillMaxWidth().weight(1f, fill = false)) {
            Text("按星期统计支出", color = ReportInk, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            WeekdaySpendChart(weekdaySpend, Modifier.fillMaxWidth().height(224.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                WeekLabels.forEach { Text(it, color = ReportMuted, style = MaterialTheme.typography.labelSmall) }
            }
            Text("最高的一天 · " + topLabel + " · ¥" + maxWeekday.money(),
                color = ReportCyan, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
        }
        ReportGlassCard {
            Text("这学期的消费节奏", color = ReportInk, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            ReportInsightRow(Icons.Outlined.EventAvailable, "周末支出占比",
                String.format(Locale.CHINA, "%.1f%%", weekendPercent))
            val peakMonth = months.indices.maxByOrNull { monthlySpend.getOrElse(it) { 0L } }
            val peakLabel = peakMonth?.let { months[it].monthValue.toString() + " 月" } ?: "—"
            val peakSpend = peakMonth?.let { monthlySpend.getOrElse(it) { 0L } } ?: 0L
            ReportInsightRow(Icons.Outlined.TrendingUp, "支出最高月份",
                peakLabel + " · ¥" + peakSpend.money())
            if (maxWeekday == 0L) Text("记录几笔支出后，这里的趋势会自动生成。",
                color = ReportMuted, style = MaterialTheme.typography.bodySmall)
        }
        ReportFooter(page, 4)
    }
}

@Composable
private fun ProfilePage(
    window: SemesterWindow,
    totalExpense: Long,
    categorySpend: List<Pair<String, Long>>,
    page: Int,
    onFinished: () -> Unit
) {
    val top = categorySpend.take(4)
    val lead = top.firstOrNull()
    val share = if (lead != null && totalExpense > 0L) lead.second.toDouble() * 100.0 / totalExpense else 0.0
    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        ReportPageHeader("学期消费画像", window, page, onFinished)
        Text("这一学期，你的消费重心与生活偏好", color = ReportMuted,
            style = MaterialTheme.typography.bodyMedium)
        ReportGlassCard(Modifier.fillMaxWidth().weight(1f, fill = false)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    CategoryDonutChart(categorySpend, Modifier.size(190.dp))
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("主要消费", color = ReportMuted, style = MaterialTheme.typography.labelMedium)
                        Text("构成", color = ReportInk, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                }
                Column(Modifier.weight(1.05f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    top.forEachIndexed { index, (category, amount) ->
                        val percent = if (totalExpense > 0L) amount.toDouble() * 100.0 / totalExpense else 0.0
                        CategoryLegendRow(category, amount, percent, CategoryColors[index % CategoryColors.size])
                    }
                    if (top.isEmpty()) Text("记录支出后，这里会显示分类占比。",
                        color = ReportMuted, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        if (lead != null) {
            ReportGlassCard {
                Text("本学期的主要消费", color = ReportMuted, style = MaterialTheme.typography.labelLarge)
                GlowTitle(categoryName(lead.first), 30.sp)
                Text(String.format(Locale.CHINA, "占总支出的 %.1f%% · ¥%s",
                    share, lead.second.money()), color = ReportInk, style = MaterialTheme.typography.bodyMedium)
            }
        } else {
            ReportGlassCard {
                Text("消费画像待生成", color = ReportInk, style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold)
                Text("有了本学期的支出记录后，分类图表会自动更新。",
                    color = ReportMuted, style = MaterialTheme.typography.bodyMedium)
            }
        }
        ReportFinishButton(onFinished)
        PagerProgress(page, 4)
    }
}

@Composable
private fun ReportLoading(window: SemesterWindow, page: Int, onFinished: () -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)) {
        ReportPageHeader("正在整理账单", window, page, onFinished)
        Spacer(Modifier.weight(1f))
        CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally), color = ReportCyan)
        Text("正在读取本地账本数据…", Modifier.align(Alignment.CenterHorizontally),
            color = ReportMuted, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun ReportPageHeader(title: String, window: SemesterWindow, page: Int, onFinished: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            GlowTitle(title, 27.sp)
            Text(window.title + " · " + window.rangeLabel, color = ReportMuted,
                style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        SkipReportButton(onFinished)
    }
    PagerProgress(page, 4)
}

@Composable
private fun SkipReportButton(onFinished: () -> Unit) {
    TextButton(onClick = onFinished,
        colors = ButtonDefaults.textButtonColors(contentColor = ReportInk),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 5.dp)) {
        Text("直接进入应用", style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
private fun ReportMetricCard(label: String, value: String, unit: String,
    modifier: Modifier = Modifier, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    ReportGlassCard(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(icon, null, Modifier.size(19.dp), tint = ReportCyan)
            Text(label, color = ReportMuted, style = MaterialTheme.typography.labelMedium)
        }
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            GlowValue(value, 34.sp, Modifier.weight(1f))
            Text(unit, color = ReportCyan, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
private fun ReportGlassCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = ReportGlass,
        shape = CutCornerShape(14.dp),
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            Brush.linearGradient(
                listOf(ReportCyan.copy(alpha = .92f), ReportBlue.copy(alpha = .42f), ReportCyan.copy(alpha = .76f))
            )
        ),
        shadowElevation = 10.dp
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp), content = content)
    }
}

@Composable
private fun GlowTitle(text: String, size: TextUnit) {
    val transition = rememberInfiniteTransition()
    val shift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 280f,
        animationSpec = infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart)
    )
    val brush = Brush.linearGradient(
        colors = listOf(ReportInk, Color(0xFF8DE4FF), ReportCyan, ReportInk),
        start = Offset(shift - 280f, 0f),
        end = Offset(shift, 80f)
    )
    Text(text, style = TextStyle(
        brush = brush,
        fontSize = size,
        lineHeight = (size.value * 1.28f).sp,
        fontWeight = FontWeight.Black,
        fontStyle = FontStyle.Italic,
        shadow = Shadow(Color(0xFF008FFF), Offset(0f, 0f), 24f)
    ), maxLines = 2, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun GlowMoney(amount: Long, size: TextUnit) {
    GlowValue("¥" + amount.money(), size)
}

@Composable
private fun GlowValue(text: String, size: TextUnit, modifier: Modifier = Modifier) {
    Text(
        text = text,
        modifier = modifier,
        style = TextStyle(
            brush = Brush.linearGradient(listOf(ReportInk, Color(0xFF8DE4FF), ReportCyan)),
            fontSize = size,
            lineHeight = (size.value * 1.22f).sp,
            fontWeight = FontWeight.Black,
            fontStyle = FontStyle.Italic,
            shadow = Shadow(Color(0xFF008FFF), Offset(0f, 1f), 15f)
        ),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun BudgetRing(valuePercent: Double, modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = 7.dp.toPx()
            val inset = stroke / 2f + 2.dp.toPx()
            val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
            val sweep = (valuePercent.coerceIn(0.0, 100.0) * 3.6).toFloat()
            drawArc(Color(0xFF183D5B), -90f, 360f, false, Offset(inset, inset), arcSize,
                style = Stroke(stroke, cap = StrokeCap.Round))
            drawArc(ReportCyan.copy(alpha = .22f), -90f, sweep, false, Offset(inset, inset), arcSize,
                style = Stroke(stroke * 2f, cap = StrokeCap.Round))
            drawArc(ReportCyan, -90f, sweep, false, Offset(inset, inset), arcSize,
                style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Icon(Icons.Outlined.FlightTakeoff, null, Modifier.size(28.dp), tint = ReportCyan)
    }
}

@Composable
private fun ReportInsightRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Icon(icon, null, Modifier.size(18.dp), tint = ReportCyan)
        Text(label, Modifier.weight(1f), color = ReportMuted, style = MaterialTheme.typography.bodySmall)
        Text(value, color = ReportInk, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun MonthSpendChart(months: List<YearMonth>, values: List<Long>, modifier: Modifier = Modifier) {
    val maxValue = (values.maxOrNull() ?: 0L).coerceAtLeast(1L)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Canvas(Modifier.fillMaxWidth().weight(1f)) {
            val top = 4.dp.toPx()
            val bottom = size.height - 4.dp.toPx()
            for (tick in 0..2) {
                val y = top + (bottom - top) * tick / 2
                drawLine(Color(0xFF65B9E8).copy(alpha = .18f), Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            }
            val cell = size.width / values.size.coerceAtLeast(1)
            val barWidth = cell * .46f
            values.forEachIndexed { index, amount ->
                val ratio = amount.toFloat() / maxValue
                val height = (bottom - top) * ratio
                drawRoundRect(
                    brush = Brush.verticalGradient(listOf(ReportCyan, ReportBlue.copy(alpha = .45f))),
                    topLeft = Offset(cell * index + (cell - barWidth) / 2f, bottom - height),
                    size = Size(barWidth, height.coerceAtLeast(3.dp.toPx())),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(barWidth / 2f)
                )
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            months.forEach { Text(it.monthValue.toString() + "月", color = ReportMuted, style = MaterialTheme.typography.labelSmall) }
        }
    }
}

@Composable
private fun WeekdaySpendChart(values: List<Long>, modifier: Modifier = Modifier) {
    val maxValue = (values.maxOrNull() ?: 0L).coerceAtLeast(1L)
    val grid = Color(0xFF73BCE8).copy(alpha = .18f)
    Canvas(modifier) {
        val left = 8.dp.toPx()
        val right = size.width - 8.dp.toPx()
        val top = 14.dp.toPx()
        val bottom = size.height - 14.dp.toPx()
        for (tick in 0..3) {
            val y = top + (bottom - top) * tick / 3
            drawLine(grid, Offset(left, y), Offset(right, y), 1.dp.toPx())
        }
        val step = (right - left) / (values.size - 1).coerceAtLeast(1)
        val points = values.mapIndexed { index, amount ->
            val ratio = amount.toFloat() / maxValue
            Offset(left + step * index, bottom - (bottom - top) * ratio)
        }
        if (points.isNotEmpty()) {
            val path = Path().apply {
                moveTo(points.first().x, points.first().y)
                points.drop(1).forEach { lineTo(it.x, it.y) }
            }
            drawPath(path, ReportCyan.copy(alpha = .22f), style = Stroke(11.dp.toPx(), cap = StrokeCap.Round))
            drawPath(path, ReportCyan, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
            points.forEachIndexed { index, point ->
                val radius = if (index == points.indices.maxByOrNull { values[it] }) 6.dp.toPx() else 4.dp.toPx()
                drawCircle(ReportCyan.copy(alpha = .25f), radius * 2.2f, point)
                drawCircle(ReportInk, radius, point)
                drawCircle(ReportBlue, radius * .45f, point)
            }
        }
    }
}

@Composable
private fun CategoryDonutChart(categories: List<Pair<String, Long>>, modifier: Modifier = Modifier) {
    val total = categories.sumOf { it.second }
    Canvas(modifier) {
        val stroke = 22.dp.toPx()
        val inset = stroke / 2f + 5.dp.toPx()
        val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
        drawArc(Color(0xFF183B58), -90f, 360f, false, Offset(inset, inset), arcSize,
            style = Stroke(stroke, cap = StrokeCap.Round))
        if (total > 0L) {
            var start = -90f
            categories.forEachIndexed { index, (_, amount) ->
                val sweep = amount.toFloat() / total * 360f
                drawArc(CategoryColors[index % CategoryColors.size], start, (sweep - 2f).coerceAtLeast(.2f),
                    false, Offset(inset, inset), arcSize, style = Stroke(stroke, cap = StrokeCap.Round))
                start += sweep
            }
        }
    }
}

@Composable
private fun CategoryLegendRow(category: String, amount: Long, percent: Double, color: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Box(Modifier.size(7.dp).background(color, RoundedCornerShape(50)))
            Text(categoryName(category), Modifier.weight(1f), color = ReportInk,
                style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        GlowValue(String.format(Locale.CHINA, "%.1f%%", percent), 16.sp)
        Text("¥" + amount.money(), color = ReportMuted, style = MaterialTheme.typography.labelSmall,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun ReportFooter(page: Int, count: Int) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
        Text(if (page < count - 1) "向上滑动翻页" else "报告已完成",
            color = ReportMuted, style = MaterialTheme.typography.labelMedium)
        PagerProgress(page, count, Modifier.width(104.dp))
    }
}

@Composable
private fun PagerProgress(page: Int, count: Int, modifier: Modifier = Modifier.width(170.dp)) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        repeat(count) { index ->
            Box(Modifier.weight(1f).height(4.dp)
                .background(if (index <= page) ReportCyan else Color(0xFF25425C), RoundedCornerShape(50)))
        }
    }
}

@Composable
private fun ReportFinishButton(onFinished: () -> Unit) {
    Button(
        onClick = onFinished,
        modifier = Modifier.fillMaxWidth().height(52.dp),
        shape = RoundedCornerShape(50),
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF13A8E8), contentColor = Color.White)
    ) {
        Text("完成报告 · 进入航小账", fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(6.dp))
        Icon(Icons.Outlined.ArrowForward, null, Modifier.size(18.dp))
    }
}
