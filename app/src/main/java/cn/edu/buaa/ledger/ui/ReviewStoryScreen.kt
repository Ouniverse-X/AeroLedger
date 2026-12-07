package cn.edu.buaa.ledger.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.edu.buaa.ledger.domain.LedgerData
import cn.edu.buaa.ledger.domain.ReviewDraft
import cn.edu.buaa.ledger.domain.ReviewEcho
import cn.edu.buaa.ledger.domain.ReviewMemory
import cn.edu.buaa.ledger.domain.ReviewMetrics
import cn.edu.buaa.ledger.domain.money
import cn.edu.buaa.ledger.domain.reviewDraftFor
import cn.edu.buaa.ledger.domain.reviewMetrics
import cn.edu.buaa.ledger.ui.components.categoryName
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private val reviewMuted = Color(0xFFB7BFC5)
private val reviewTrace = Color(0xFFB0BEC7)
private val reviewRail = Color(0xFF30363B)
private val reviewBar = Color(0xFF879BA4)
private enum class ReviewChapter { COVER, BALANCE, EXPENSE, WEEKDAY, TIME, BUDGET, CAMPUS, NOTE }

@Composable
internal fun ReviewStoryScreen(
    period: YearMonth,
    annual: Boolean,
    data: LedgerData,
    today: LocalDate,
    onClose: () -> Unit
) = ReviewStoryScreen(period, annual, data, today, onClose, memories = emptyList())

@Composable
internal fun ReviewStoryScreen(
    period: YearMonth,
    annual: Boolean,
    data: LedgerData,
    today: LocalDate,
    onClose: () -> Unit,
    memories: List<ReviewMemory>,
    echoes: List<ReviewEcho> = emptyList(),
    demo: Boolean = false,
    savedReviewBody: String? = null,
    onSaveReview: (suspend (body: String, statisticsSnapshot: String) -> Unit)? = null
) {
    val metrics = remember(period, annual, data.entries, data.budgets, today, memories, echoes) {
        reviewMetrics(period, annual, data, today, memories, echoes)
    }
    val canSaveReview = onSaveReview != null
    val chapters = remember(metrics, canSaveReview) {
        buildList {
            add(ReviewChapter.COVER)
            if (metrics.totals.count > 0) {
                add(ReviewChapter.BALANCE)
                add(ReviewChapter.EXPENSE)
                add(ReviewChapter.WEEKDAY)
                add(ReviewChapter.TIME)
            }
            if (metrics.totals.count > 0 || metrics.budget != null) add(ReviewChapter.BUDGET)
            if (metrics.memories.isNotEmpty() || metrics.echoes.isNotEmpty()) add(ReviewChapter.CAMPUS)
            if (canSaveReview) add(ReviewChapter.NOTE)
        }
    }
    key(period, annual, demo) {
        ReviewPager(chapters, metrics, annual, demo, onClose, savedReviewBody, onSaveReview)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReviewPager(
    chapters: List<ReviewChapter>,
    metrics: ReviewMetrics,
    annual: Boolean,
    demo: Boolean,
    onClose: () -> Unit,
    savedReviewBody: String?,
    onSaveReview: (suspend (body: String, statisticsSnapshot: String) -> Unit)?
) {
    val pager = rememberPagerState { chapters.size }
    val scope = rememberCoroutineScope()
    val pageScroll = remember(pager) {
        val defaultPageScroll = PagerDefaults.pageNestedScrollConnection(pager, Orientation.Vertical)
        object : NestedScrollConnection by defaultPageScroll {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset = if (source == NestedScrollSource.Fling) Offset(0f, available.y) else Offset.Zero

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                // Settle the pager when the drag has moved it beyond the text's scroll boundary.
                return if (pager.currentPageOffsetFraction == 0f) Velocity(0f, available.y) else Velocity.Zero
            }
        }
    }
    val scrollStates = remember { ReviewChapter.entries.associateWith { ScrollState(0) } }
    val current = pager.currentPage.coerceIn(chapters.indices)
    val contentOverflows = scrollStates.getValue(chapters[current]).maxValue in 1 until Int.MAX_VALUE
    val reviewName = if (annual) "年度回顾" else "月度回顾"
    val periodName = if (annual) "${metrics.start.year} 年"
        else "${metrics.start.year} 年 ${metrics.start.monthValue} 月"

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        ReviewCircuit(Modifier.matchParentSize())
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ReviewCaption(
                    "$reviewName  ·  $periodName",
                    Modifier.weight(1f),
                    align = TextAlign.Start
                )
                IconButton(onClick = onClose) {
                    Icon(Icons.Outlined.Close, contentDescription = "关闭回顾", tint = Color.White)
                }
            }
            VerticalPager(
                state = pager,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                userScrollEnabled = chapters.size > 1,
                pageNestedScrollConnection = pageScroll,
                key = { chapters[it] }
            ) { index ->
                val chapter = chapters[index]
                ReviewPage(scrollStates.getValue(chapter)) {
                    when (chapter) {
                        ReviewChapter.COVER -> ReviewCover(metrics, periodName)
                        ReviewChapter.BALANCE -> BalanceChapter(metrics)
                        ReviewChapter.EXPENSE -> ExpenseChapter(metrics)
                        ReviewChapter.WEEKDAY -> WeekdayChapter(metrics)
                        ReviewChapter.TIME -> TimeChapter(metrics)
                        ReviewChapter.BUDGET -> BudgetChapter(metrics, annual)
                        ReviewChapter.CAMPUS -> CampusChapter(metrics)
                        ReviewChapter.NOTE -> onSaveReview?.let { save ->
                            val draft = remember(metrics) { reviewDraftFor(metrics) }
                            ReviewNoteChapter(draft, savedReviewBody, save)
                        }
                    }
                }
            }
            if (chapters.size > 1) {
                ReviewCaption(
                    when {
                        contentOverflows && current < chapters.lastIndex -> "滑至页末后上滑翻页"
                        contentOverflows -> "滑至页首后下滑返回"
                        current < chapters.lastIndex -> "↑  上滑翻页  ↑"
                        else -> "↓  下滑返回  ↓"
                    },
                    Modifier.fillMaxWidth()
                )
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    enabled = current > 0,
                    onClick = { scope.launch { pager.animateScrollToPage((current - 1).coerceAtLeast(0)) } },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("上一页", color = if (current > 0) Color.White else Color(0xFF777777))
                }
                ReviewCaption("${current + 1} / ${chapters.size}", Modifier.weight(1f))
                TextButton(
                    onClick = {
                        if (current == chapters.lastIndex) onClose()
                        else scope.launch { pager.animateScrollToPage((current + 1).coerceAtMost(chapters.lastIndex)) }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(if (current == chapters.lastIndex) "完成" else "下一页", color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun ReviewPage(scrollState: ScrollState, content: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val viewportHeight = maxHeight
        val canScroll = scrollState.maxValue in 1 until Int.MAX_VALUE
        Box(
            Modifier.fillMaxSize().verticalScroll(scrollState, enabled = canScroll),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                Modifier.widthIn(max = 560.dp).fillMaxWidth().heightIn(min = viewportHeight)
                    .padding(horizontal = 28.dp, vertical = 28.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
                content = content
            )
        }
    }
}

@Composable
private fun ReviewCover(metrics: ReviewMetrics, periodName: String) {
    ReviewBody("同学 你好")
    when {
        metrics.through == null -> {
            ReviewTitle("回顾还未开始")
            ReviewCaption("$periodName 尚未到来")
        }
        metrics.totals.count == 0 -> {
            ReviewTitle("这一页 还是空白")
            ReviewBody("这段时间没有账目")
            ReviewCaption("${metrics.start} 至 ${metrics.through}")
        }
        else -> {
            ReviewTitle("这是你的\n校园账本回顾")
            ReviewNumber("${metrics.totals.count} 笔")
            ReviewBody("这段日子 有 ${metrics.activeDays} 天留下了记录")
            ReviewCaption("${metrics.start} 至 ${metrics.through}")
        }
    }
}

@Composable
private fun BalanceChapter(metrics: ReviewMetrics) {
    ReviewTitle("有进 也有出")
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        MoneyLine("收入 · ${metrics.incomeCount} 笔", metrics.totals.income)
        MoneyLine("支出 · ${metrics.expenseCount} 笔", metrics.totals.expense)
        MoneyLine("结余", metrics.totals.balance)
    }
}

@Composable
private fun MoneyLine(label: String, cents: Long) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ReviewCaption(label)
        ReviewNumber(yuan(cents), size = 34)
    }
}

@Composable
private fun ExpenseChapter(metrics: ReviewMetrics) {
    val top = metrics.categories.firstOrNull()
    if (top == null) {
        ReviewTitle("这些记录里\n只有收入")
        ReviewBody("这段时间没有支出账目")
        return
    }

    ReviewTitle("钱花在了哪里")
    val topCategoryName = if (top.code == "other") "其他（含自填类别）" else categoryName(top.code)
    ReviewBody("支出最多的是 $topCategoryName")
    ReviewNumber(yuan(top.cents))
    ReviewCaption("${top.count} 笔支出 · 共 ${metrics.categories.size} 个支出类别")
    metrics.largestExpense?.let { entry ->
        val date = LocalDate.ofEpochDay(entry.dateEpochDay)
        val category = entry.customCategory.ifBlank { categoryName(entry.categoryCode) }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ReviewCaption("金额最大的一笔")
            ReviewNumber(yuan(entry.amountCents), size = 30)
            ReviewBody("${monthDay(date)} · $category")
            if (entry.note.isNotBlank()) ReviewCaption(entry.note)
        }
    }
}

@Composable
private fun WeekdayChapter(metrics: ReviewMetrics) {
    val labels = listOf("一", "二", "三", "四", "五", "六", "日")
    val busiestCount = metrics.weekdayCounts.max()
    val busiest = labels.filterIndexed { index, _ -> metrics.weekdayCounts[index] == busiestCount }
    ReviewTitle("一周里的记账节奏")
    ReviewCaption("周一至周日的账目笔数")
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        metrics.weekdayCounts.forEachIndexed { index, count ->
            Column(
                Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ReviewCaption(count.toString(), color = Color.White)
                Box(
                    Modifier.height((2 + 94f * count / busiestCount).dp).widthIn(max = 22.dp)
                        .fillMaxWidth().background(if (count == busiestCount) Color.White else reviewBar)
                )
                ReviewCaption(labels[index])
            }
        }
    }
    when (busiest.size) {
        1 -> ReviewBody("周${busiest.single()}的账目最多 共 $busiestCount 笔")
        labels.size -> ReviewBody("每天的账目笔数相同 各 $busiestCount 笔")
        else -> ReviewBody("${busiest.joinToString("、") { "周$it" }}并列最多 各 $busiestCount 笔")
    }
}

@Composable
private fun TimeChapter(metrics: ReviewMetrics) {
    val known = metrics.timeCounts.sum()
    ReviewTitle("账目的时间分布")
    if (known == 0) {
        ReviewNumber("${metrics.unknownTimeCount} 笔")
        ReviewBody("这些账目没有有效的交易时间")
        return
    }

    ReviewCaption("每 3 小时为一段 · $known 笔有明确交易时间")
    val highest = metrics.timeCounts.max()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        metrics.timeCounts.forEachIndexed { index, count ->
            val start = (index * 3).toString().padStart(2, '0')
            val end = ((index + 1) * 3).toString().padStart(2, '0')
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ReviewCaption("$start–$end 时", align = TextAlign.Start)
                Box(Modifier.weight(1f).height(3.dp).background(reviewRail)) {
                    if (count > 0) {
                        Spacer(
                            Modifier.fillMaxHeight().fillMaxWidth(count.toFloat() / highest)
                                .background(if (count == highest) Color.White else reviewBar)
                        )
                    }
                }
                ReviewCaption(count.toString(), color = Color.White)
            }
        }
    }
    if (metrics.unknownTimeCount > 0) {
        ReviewCaption("另有 ${metrics.unknownTimeCount} 笔缺少有效交易时间 未计入上图")
    }
}

@Composable
private fun BudgetChapter(metrics: ReviewMetrics, annual: Boolean) {
    ReviewTitle(if (annual) "这一年的预算" else "这个月的预算")
    val budget = metrics.budget
    if (budget == null) {
        ReviewBody(if (annual) "这段时间没有设置月度预算" else "这个月还没有设置预算")
    } else {
        val remaining = budget.remainingCents
        ReviewBody(
            when {
                remaining < 0L -> "支出超出预算"
                remaining == 0L -> "刚好用完预算"
                else -> "预算还剩"
            }
        )
        ReviewNumber(yuan(kotlin.math.abs(remaining)))
        if (annual) ReviewCaption("只比较设有预算的 ${budget.configuredMonths} 个月")
        ReviewCaption("预算 ${yuan(budget.limitCents)} · 支出 ${yuan(budget.expenseCents)}")
    }
    if (annual) metrics.peakExpenseMonth?.let { (month, cents) ->
        ReviewCaption("本次回顾中 支出最高的是 ${month.monthValue} 月 共 ${yuan(cents)}")
    }
}

@Composable
private fun CampusChapter(metrics: ReviewMetrics) {
    ReviewTitle("账目之外的校园记录")
    if (metrics.memories.isNotEmpty()) {
        ReviewBody("记忆星图 · ${metrics.memories.size} 件事")
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            metrics.memories.take(3).forEach { memory ->
                val date = LocalDate.ofEpochDay(memory.dateEpochDay)
                ReviewCaption("${monthDay(date)} · ${memory.title} · 关联本期 ${memory.entryIds.size} 笔")
            }
            if (metrics.memories.size > 3) {
                ReviewCaption("另有 ${metrics.memories.size - 3} 件事可在校园记忆星图查看")
            }
        }
    }
    if (metrics.echoes.isNotEmpty()) {
        ReviewBody("消费回声 · ${metrics.echoes.size} 笔已回应")
        val responses = metrics.echoes.groupingBy { it.answer }.eachCount().toSortedMap()
        ReviewCaption(responses.entries.joinToString("  ·  ") { (answer, count) -> "$answer $count 笔" })
    }
}

@Composable
private fun ReviewNoteChapter(
    draft: ReviewDraft,
    savedReviewBody: String?,
    onSaveReview: suspend (body: String, statisticsSnapshot: String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var savedBody by rememberSaveable(savedReviewBody) { mutableStateOf(savedReviewBody) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var editBody by rememberSaveable { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var saveFailed by remember { mutableStateOf(false) }

    ReviewTitle("回顾手记")
    ReviewCaption(if (savedBody == null) "账本生成的草稿" else "保存时的用户手记")
    ReviewBody(savedBody ?: draft.statistics)
    draft.suggestion?.let { suggestion ->
        ReviewCaption(if (savedBody == null) "预算调整建议" else "当前账本建议 · 随账目更新")
        ReviewCaption(suggestion)
    }
    if (savedBody != null) ReviewCaption("前页统计随账目更新")
    TextButton(onClick = {
        editBody = savedBody ?: draft.body
        saveFailed = false
        editing = true
    }) {
        Text("编辑手记", color = Color.White)
    }
    if (!editing) return

    AlertDialog(
        onDismissRequest = { if (!saving) editing = false },
        containerColor = Color(0xFF171A1D),
        title = { Text("编辑回顾手记", color = Color.White) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = editBody,
                    onValueChange = { value ->
                        if (value.length <= 2_000 || value.length < editBody.length) editBody = value
                    },
                    label = { Text("手记正文") },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !saving,
                    minLines = 3,
                    maxLines = 8,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        disabledTextColor = reviewMuted,
                        focusedLabelColor = Color.White,
                        unfocusedLabelColor = reviewMuted,
                        cursorColor = Color.White,
                        focusedBorderColor = reviewMuted,
                        unfocusedBorderColor = reviewBar
                    )
                )
                ReviewCaption("${editBody.length} / 2000", align = TextAlign.Start)
                if (saveFailed) ReviewCaption("保存失败 请重试", align = TextAlign.Start, color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = { editing = false }, enabled = !saving) {
                Text("取消", color = reviewMuted)
            }
        },
        confirmButton = {
            val canSave = !saving && editBody.isNotBlank() && editBody.length <= 2_000
            TextButton(onClick = {
                val body = editBody.trim()
                saving = true
                saveFailed = false
                scope.launch {
                    try {
                        onSaveReview(body, draft.statistics)
                        savedBody = body
                        editing = false
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        saveFailed = true
                    } finally {
                        saving = false
                    }
                }
            }, enabled = canSave) {
                Text(if (saving) "保存中" else "保存手记", color = if (canSave) Color.White else reviewMuted)
            }
        }
    )
}

@Composable
private fun ReviewTitle(text: String) {
    Text(
        text,
        color = Color.White,
        style = TextStyle(textAlign = TextAlign.Center, fontSize = 30.sp, lineHeight = 44.sp, letterSpacing = 2.8.sp)
    )
}

@Composable
private fun ReviewBody(text: String) {
    Text(
        text,
        color = Color.White,
        style = TextStyle(textAlign = TextAlign.Center, fontSize = 19.sp, lineHeight = 30.sp, letterSpacing = 1.4.sp)
    )
}

@Composable
private fun ReviewNumber(text: String, size: Int = 44) {
    Text(
        text,
        color = Color.White,
        style = TextStyle(
            textAlign = TextAlign.Center, fontWeight = FontWeight.Medium, fontSize = size.sp, lineHeight = (size + 9).sp
        )
    )
}

@Composable
private fun ReviewCaption(
    text: String,
    modifier: Modifier = Modifier,
    align: TextAlign = TextAlign.Center,
    color: Color = reviewMuted
) {
    Text(
        text,
        modifier,
        color = color,
        style = TextStyle(textAlign = align, fontSize = 13.sp, lineHeight = 20.sp, letterSpacing = 0.5.sp)
    )
}

@Composable
private fun ReviewCircuit(modifier: Modifier) {
    Canvas(modifier) {
        val width = size.width
        val height = size.height
        val ink = Brush.horizontalGradient(
            0.37f to Color.Transparent,
            0.61f to reviewTrace.copy(alpha = 0.065f),
            1f to reviewTrace.copy(alpha = 0.19f),
            endX = width
        )
        val hairline = Stroke(width = 0.9.dp.toPx(), cap = StrokeCap.Round)
        fun trace(vararg points: Pair<Float, Float>, terminal: Boolean = false) {
            val path = Path().apply {
                moveTo(points.first().first * width, points.first().second * height)
                points.drop(1).forEach { (x, y) -> lineTo(x * width, y * height) }
            }
            drawPath(path, brush = ink, style = hairline)
            if (terminal) {
                val (x, y) = points.last()
                drawCircle(
                    reviewTrace.copy(alpha = ((x - 0.44f) * 0.28f).coerceIn(0.02f, 0.18f)),
                    radius = 2.3.dp.toPx(),
                    center = Offset(x * width, y * height),
                    style = hairline
                )
            }
        }

        repeat(6) { lane ->
            val x = lane * .026f
            val y = lane * .016f
            trace(0.64f + x to -0.01f, 0.72f + x to 0.15f, 0.81f + x to 0.21f, 1.03f to 0.21f - y)
            trace(
                1.02f to 0.27f + y, 0.79f - x to 0.35f + y, 0.71f - x to 0.40f + y,
                0.78f - x to 0.56f + y, 0.73f - x to 0.59f + y, 0.44f to 0.66f + y
            )
            trace(
                1.03f to 0.62f + y, 0.93f + x to 0.65f + y, 0.78f + x to 0.77f + y,
                0.63f + x to 0.81f + y, 0.54f + x to 0.90f + y, 0.43f + x to 0.93f + y,
                terminal = lane % 2 == 1
            )
        }

        trace(1f to 0.070f, 0.90f to 0.088f, 0.85f to 0.12f, terminal = true)
        trace(1f to 0.101f, 0.94f to 0.111f, 0.88f to 0.148f, terminal = true)
        trace(0.67f to 0.056f, 0.73f to 0.162f, 0.69f to 0.194f, terminal = true)
        trace(0.83f to 0.026f, 0.88f to 0.082f, 0.87f to 0.099f, terminal = true)
        trace(1f to 0.259f, 0.85f to 0.283f, 0.81f to 0.267f, 0.73f to 0.284f, terminal = true)
        trace(0.98f to 0.36f, 0.85f to 0.395f, 0.80f to 0.433f, terminal = true)
        trace(1f to 0.47f, 0.89f to 0.49f, 0.84f to 0.534f, terminal = true)
        trace(1.02f to 0.57f, 0.91f to 0.590f, 0.87f to 0.615f, 0.79f to 0.632f, terminal = true)
        trace(0.57f to 0.787f, 0.63f to 0.754f, 0.71f to 0.735f, terminal = true)
        trace(1.02f to 0.863f, 0.91f to 0.885f, 0.84f to 0.933f, terminal = true)
        trace(1.02f to 0.902f, 0.97f to 0.916f, 0.89f to 0.975f, 0.79f to 1.01f)
    }
}

private fun monthDay(date: LocalDate) = "${date.monthValue} 月 ${date.dayOfMonth} 日"

private fun yuan(amount: Long) = "¥${amount.money()}"
