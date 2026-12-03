package cn.edu.buaa.ledger.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.edu.buaa.ledger.data.TransactionEntity
import cn.edu.buaa.ledger.domain.LedgerData
import cn.edu.buaa.ledger.domain.budget
import cn.edu.buaa.ledger.domain.money
import cn.edu.buaa.ledger.domain.totals
import cn.edu.buaa.ledger.ui.components.categoryName
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.launch

private data class ReviewSlide(
    val title: String,
    val highlight: String? = null,
    val detail: String? = null,
    val figures: List<Pair<String, String>> = emptyList()
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ReviewStoryScreen(
    period: YearMonth,
    annual: Boolean,
    data: LedgerData,
    today: LocalDate,
    onClose: () -> Unit
) {
    val label = if (annual) "${period.year} 年" else "${period.year} 年 ${period.monthValue} 月"
    val heading = if (annual) "年度回顾" else "月度回顾"
    val slides = remember(period, annual, data.entries, data.budgets, today) {
        reviewSlides(period, annual, data, today)
    }
    val pager = rememberPagerState { slides.size }
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.fillMaxSize()
            .background(Brush.linearGradient(listOf(colors.surface, colors.primaryContainer)))
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(heading, style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                Text(label, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
            }
            IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, "关闭回顾", tint = colors.onSurface) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            repeat(slides.size) { index ->
                val color = if (index <= pager.currentPage) colors.primary else colors.outlineVariant
                Spacer(Modifier.weight(1f).height(4.dp).background(color, RoundedCornerShape(50)))
            }
        }
        HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth()) { index ->
            ReviewStorySlide(slides[index])
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(
                enabled = pager.currentPage > 0,
                onClick = { scope.launch { pager.animateScrollToPage((pager.currentPage - 1).coerceAtLeast(0)) } }
            ) { Text("上一页") }
            Text("${pager.currentPage.coerceAtMost(slides.lastIndex) + 1} / ${slides.size}",
                style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
            TextButton(onClick = {
                if (pager.currentPage >= slides.lastIndex) onClose()
                else scope.launch { pager.animateScrollToPage((pager.currentPage + 1).coerceAtMost(slides.lastIndex)) }
            }) { Text(if (pager.currentPage >= slides.lastIndex) "完成" else "下一页") }
        }
    }
}

@Composable
private fun ReviewStorySlide(slide: ReviewSlide) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = 28.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Text(
                slide.title,
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontSize = 32.sp, lineHeight = 42.sp, fontWeight = FontWeight.Black
                ),
                color = colors.onSurface
            )
            slide.highlight?.let { highlight ->
                Box(contentAlignment = Alignment.Center) {
                    Canvas(Modifier.matchParentSize()) {
                        rotate(-5f) {
                            drawArc(colors.primary, 12f, 338f, useCenter = false,
                                topLeft = Offset(3.dp.toPx(), 4.dp.toPx()),
                                size = Size(size.width - 6.dp.toPx(), size.height - 8.dp.toPx()),
                                style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
                        }
                    }
                    Text(highlight, Modifier.padding(horizontal = 22.dp, vertical = 12.dp),
                        color = colors.primary,
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontSize = 40.sp, lineHeight = 48.sp,
                            fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic))
                }
            }
            slide.detail?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant) }
            if (slide.figures.isNotEmpty()) {
                Surface(shape = RoundedCornerShape(22.dp), color = colors.surface.copy(alpha = .88f)) {
                    Column(Modifier.fillMaxWidth().padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        slide.figures.forEach { (label, value) ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(label, Modifier.weight(1f), color = colors.onSurfaceVariant)
                                Text(value, color = colors.onSurface, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun reviewSlides(period: YearMonth, annual: Boolean, data: LedgerData, today: LocalDate): List<ReviewSlide> {
    val start = (if (annual) period.withMonth(1) else period).atDay(1)
    val end = (if (annual) period.withMonth(12) else period).atEndOfMonth()
    val through = minOf(end, today)
    val days = start.toEpochDay()..through.toEpochDay()
    val entries = data.entries.filter { it.dateEpochDay in days }
    if (entries.isEmpty()) return listOf(ReviewSlide("这段时间，账本还是空白", detail = "所选期间暂无账目。"))

    val totals = entries.totals()
    val expenses = entries.filter { it.type == "expense" }
    val activeDays = entries.map { it.dateEpochDay }.distinct().size
    val topCategory = expenses.groupingBy { it.categoryCode }.fold(0L) { total, entry -> total + entry.amountCents }
        .toSortedMap().maxByOrNull { it.value }
    val largest = expenses.maxWithOrNull(compareBy<TransactionEntity> { it.amountCents }
        .thenByDescending { it.dateEpochDay })
    return buildList {
        add(ReviewSlide("这段日子，你记下了", "${totals.count} 笔",
            if (through < end) "截至 ${through.monthValue} 月 ${through.dayOfMonth} 日，有 $activeDays 天留下了记录。"
            else "有 $activeDays 天留下了记录。"))
        add(ReviewSlide("有进，也有出", figures = listOf(
            "收入" to yuan(totals.income), "支出" to yuan(totals.expense), "结余" to yuan(totals.balance)
        )))
        topCategory?.let { (code, amount) ->
            add(ReviewSlide("支出最多的一类", categoryName(code), "这个类别共花了 ${yuan(amount)}。"))
        }
        if (annual) {
            val peakMonth = expenses.groupingBy { LocalDate.ofEpochDay(it.dateEpochDay).monthValue }
                .fold(0L) { total, entry -> total + entry.amountCents }.toSortedMap().maxByOrNull { it.value }
            peakMonth?.let { (month, amount) ->
                add(ReviewSlide("花得最多的月份", "$month 月", "这个月共支出 ${yuan(amount)}。"))
            }
        } else {
            val budget = data.budget(period)
            if (budget > 0) {
                val remaining = budget - totals.expense
                add(ReviewSlide(
                    when {
                        remaining < 0 -> "这个月超出了预算"
                        remaining == 0L -> "这个月刚好用完预算"
                        else -> "这个月的预算还剩"
                    },
                    yuan(kotlin.math.abs(remaining)),
                    figures = listOf("月度预算" to yuan(budget), "已支出" to yuan(totals.expense))
                ))
            }
        }
        largest?.let { entry ->
            val date = LocalDate.ofEpochDay(entry.dateEpochDay)
            add(ReviewSlide("金额最大的一笔支出", yuan(entry.amountCents),
                "${date.monthValue} 月 ${date.dayOfMonth} 日 · ${categoryName(entry.categoryCode)}"))
        }
        add(ReviewSlide("这一页，记好了。", detail = "下次翻开账本，再继续写。"))
    }
}

private fun yuan(amount: Long): String = "¥${amount.money()}"
