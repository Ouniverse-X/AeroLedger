package cn.edu.buaa.ledger.lab

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cn.edu.buaa.ledger.LedgerRules
import cn.edu.buaa.ledger.data.campusCategories
import cn.edu.buaa.ledger.ui.components.categoryName
import java.time.YearMonth
import kotlin.math.roundToInt

private val RouteABlue = Color(0xFF91B8FF)
private val RouteBCyan = Color(0xFF5BE2D8)
private val BaselineGray = Color(0xFFC2CEE2)

@Composable
fun ParallelScreen(state: LabSnapshot, actions: LabActions) {
    val months = remember(state.entries) {
        state.entries.map { YearMonth.from(it.date) }.distinct().sortedDescending()
    }
    val expenses = remember(state.entries) {
        state.entries.filter { it.type == "expense" }.groupBy { YearMonth.from(it.date) }
            .mapValues { (_, entries) -> entries.sumOf { it.amountCents } }
    }
    val defaultMonth = months.firstOrNull { it in expenses } ?: months.firstOrNull()
    val demoScenario = state.scenarios.firstOrNull { it.id == "demo-scenario-tea" }
    val defaultScenario = remember(state.dataset, demoScenario, defaultMonth) {
        demoScenario ?: LabScenario(dataset = state.dataset, month = defaultMonth?.toString().orEmpty())
    }
    var openedId by rememberSaveable(state.dataset) { mutableStateOf(defaultScenario.id) }
    var title by rememberSaveable(state.dataset) { mutableStateOf(defaultScenario.title) }
    var monthText by rememberSaveable(state.dataset) { mutableStateOf(defaultScenario.month) }
    var category by rememberSaveable(state.dataset) { mutableStateOf(defaultScenario.category) }
    var aFrequency by rememberSaveable(state.dataset) { mutableIntStateOf(defaultScenario.aFrequency) }
    var bFrequency by rememberSaveable(state.dataset) { mutableIntStateOf(defaultScenario.bFrequency) }
    var aAmount by rememberSaveable(state.dataset) { mutableStateOf(LabRules.money(defaultScenario.aDeltaCents)) }
    var bAmount by rememberSaveable(state.dataset) { mutableStateOf(LabRules.money(defaultScenario.bDeltaCents)) }
    var weeks by rememberSaveable(state.dataset) { mutableIntStateOf(defaultScenario.weeks) }
    var note by rememberSaveable(state.dataset) { mutableStateOf(defaultScenario.note) }
    var savedOpen by rememberSaveable(state.dataset) { mutableStateOf(false) }
    var calculationExpanded by rememberSaveable(state.dataset) { mutableStateOf(false) }
    var deletingId by rememberSaveable(state.dataset) { mutableStateOf<String?>(null) }
    var saveError by rememberSaveable(state.dataset) { mutableStateOf<String?>(null) }
    var waitingForDemo by rememberSaveable(state.dataset) { mutableStateOf(state.demo && demoScenario == null) }

    fun edit(change: () -> Unit) {
        waitingForDemo = false
        saveError = null
        change()
    }

    fun load(scenario: LabScenario) = edit {
        openedId = scenario.id
        title = scenario.title
        monthText = scenario.month
        category = scenario.category
        aFrequency = scenario.aFrequency
        aAmount = LabRules.money(scenario.aDeltaCents)
        bFrequency = scenario.bFrequency
        bAmount = LabRules.money(scenario.bDeltaCents)
        weeks = scenario.weeks
        note = scenario.note
    }

    LaunchedEffect(demoScenario, defaultMonth) {
        if (waitingForDemo && demoScenario != null) load(demoScenario)
        else if (monthText.isBlank() && defaultMonth != null) monthText = defaultMonth.toString()
    }

    val month = months.firstOrNull { it.toString() == monthText }
    val monthExpense = month?.let(expenses::get) ?: 0L
    val aCents = remember(aAmount) { parseParallelAdjustment(aAmount) }
    val bCents = remember(bAmount) { parseParallelAdjustment(bAmount) }
    val projection = remember(month, monthExpense, aFrequency, aCents, bFrequency, bCents, weeks) {
        if (month == null || aCents == null || bCents == null) null
        else runCatching {
            LabRules.project(monthExpense, month.lengthOfMonth(), aFrequency, aCents, bFrequency, bCents, weeks)
        }.getOrNull()
    }
    val saved = state.scenarios.firstOrNull { it.id == openedId }

    if (savedOpen) {
        AlertDialog(
            onDismissRequest = { savedOpen = false },
            title = { Text("已保存的方案") },
            text = {
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    if (state.scenarios.isEmpty()) Text("保存当前的设置后 就能从这里重新打开")
                    state.scenarios.forEach { scenario ->
                        LabCard(scenario.title, "${scenario.month} · ${categoryName(scenario.category)} · ${scenario.weeks} 周") {
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton({ load(scenario); savedOpen = false }) { Text("打开方案") }
                                TextButton({ deletingId = scenario.id }) { Text("删除") }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            },
            confirmButton = { TextButton({ savedOpen = false }) { Text("关闭") } }
        )
    }
    state.scenarios.firstOrNull { it.id == deletingId }?.let { scenario ->
        AlertDialog(
            onDismissRequest = { deletingId = null },
            title = { Text("删除这个方案？") },
            text = { Text("「${scenario.title}」将从已保存的方案中移除") },
            confirmButton = {
                TextButton({
                    actions.deleteScenario(scenario)
                    if (openedId == scenario.id) openedId = labId()
                    deletingId = null
                }) { Text("确认删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton({ deletingId = null }) { Text("取消") } }
        )
    }

    LabPage {
        LabHero("两种选择 同一份账本", "平行宇宙账本", "从这个月出发\n看看另一种选择会怎样") {
            if (projection != null) {
                ParallelFlightChart(projection)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("第 0 周", style = MaterialTheme.typography.labelSmall, color = BaselineGray)
                    Text("第 $weeks 周", style = MaterialTheme.typography.labelSmall, color = BaselineGray)
                }
                ParallelResult("基准", projection.baseline, BaselineGray)
                ParallelResult("航线 A", projection.routeA, RouteABlue, projection.savedA)
                ParallelResult("航线 B", projection.routeB, RouteBCyan, projection.savedB)
                if (projection.clampedA || projection.clampedB) {
                    val clampedRoutes = listOfNotNull(
                        "航线 A".takeIf { projection.clampedA },
                        "航线 B".takeIf { projection.clampedB }
                    ).joinToString("、")
                    Text("$clampedRoutes 的调整后支出低于 ¥0.00 已按 ¥0.00 计算",
                        color = Color(0xFFFFD59B), style = MaterialTheme.typography.bodySmall)
                }
            } else {
                Text(
                    when {
                        months.isEmpty() -> "记下一笔收支后 就可以选择参考月份"
                        month == null -> "选择有账目的参考月份 即可查看预测"
                        aCents == null || bCents == null -> "填写有效的单次调整额 即可更新预测"
                        else -> "暂时无法计算这份预测 请检查参考月份和模拟参数"
                    },
                    color = BaselineGray,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("模拟周期", color = BaselineGray, style = MaterialTheme.typography.labelMedium)
                Text("$weeks 周", color = Color.White, style = MaterialTheme.typography.labelMedium)
            }
            Slider(weeks.coerceIn(1, 24).toFloat(), { edit { weeks = it.roundToInt() } },
                Modifier.semantics { contentDescription = "模拟周期" }, valueRange = 1f..24f, steps = 22,
                colors = SliderDefaults.colors(thumbColor = RouteABlue, activeTrackColor = RouteABlue,
                    inactiveTrackColor = Color.White.copy(alpha = .18f)))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("1 周", color = BaselineGray, style = MaterialTheme.typography.labelSmall)
                Text("24 周", color = BaselineGray, style = MaterialTheme.typography.labelSmall)
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ savedOpen = true }, Modifier.weight(1f)) {
                Text("已保存（${state.scenarios.size}）")
            }
            OutlinedButton({
                load(LabScenario(dataset = state.dataset, month = defaultMonth?.toString().orEmpty()))
            }, Modifier.weight(1f)) { Text("新建方案") }
        }

        LabCard {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("参考账目", style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { calculationExpanded = !calculationExpanded }) {
                    Text(if (calculationExpanded) "收起说明" else "计算说明")
                }
            }
            if (calculationExpanded) {
                Text("调整类别用于标记你想调整的消费，基准按参考月份的全部支出计算。",
                    style = MaterialTheme.typography.bodySmall)
                val baselineFormula = if (month != null) {
                    "基准支出 = 当月总支出 ÷ ${month.lengthOfMonth()} 天 × ${weeks * 7} 天（$weeks 周）"
                } else {
                    "基准支出 = 参考月份总支出 ÷ 当月天数 × 模拟天数"
                }
                Text(baselineFormula, style = MaterialTheme.typography.bodySmall)
                Text("航线支出 = 基准支出 + 每周次数 × 单次调整额 × 周数",
                    style = MaterialTheme.typography.bodySmall)
                HorizontalDivider()
            }
            ParallelOption("参考月份", monthText.ifBlank { "请选择" }, months.map { it.toString() }) { edit { monthText = it } }
            val categories = campusCategories.filter { it.type == "expense" }.map { it.code }
            ParallelOption("调整类别", category, categories, ::categoryName) { edit { category = it } }
            if (month != null) {
                LabSection("当月总支出", "¥ ${LabRules.money(monthExpense)}")
            }
        }
        ParallelRouteInput("航线 A", LabBlue, aFrequency, { edit { aFrequency = it } },
            aAmount, { edit { aAmount = it } }, aCents)
        ParallelRouteInput("航线 B", LabTeal, bFrequency, { edit { bFrequency = it } },
            bAmount, { edit { bAmount = it } }, bCents)

        LabCard("保存方案", "保存参考月份、航线设置和你的假设说明") {
            LabInput(title, { edit { title = it.take(40) } }, "方案名称")
            LabInput(note, { edit { note = it.take(400) } }, "假设说明（选填）", 2)
            saveError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            val candidate = if (month != null && aCents != null && bCents != null && projection != null) {
                LabScenario(openedId, state.dataset, title.trim(), month.toString(), category,
                    aFrequency, aCents, bFrequency, bCents, weeks, note.trim())
            } else null
            val alreadySaved = candidate != null && candidate == saved
            Button({
                saveError = when {
                    title.isBlank() -> "请填写方案名称"
                    month == null -> "请选择有账目的参考月份"
                    aCents == null || bCents == null -> "请检查航线的单次调整额"
                    candidate == null -> "请先检查模拟参数"
                    else -> null
                }
                if (saveError == null && candidate != null) {
                    waitingForDemo = false
                    actions.saveScenario(candidate)
                }
            }, Modifier.fillMaxWidth(), enabled = !alreadySaved) {
                Text(if (alreadySaved) "已保存" else if (saved != null) "保存修改" else "保存方案")
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

private fun parseParallelAdjustment(input: String): Long? {
    val value = input.trim().replace('−', '-')
    val absolute = if (value.startsWith("-") || value.startsWith("+")) value.drop(1) else value
    if (absolute.matches(Regex("0(?:\\.0{1,2})?"))) return 0
    val cents = runCatching { LedgerRules.parseMoney(absolute) }.getOrNull() ?: return null
    return if (value.startsWith("-")) -cents else cents
}

@Composable
private fun ParallelOption(
    label: String,
    current: String,
    options: List<String>,
    display: (String) -> String = { it },
    onSelect: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Box {
            OutlinedButton({ expanded = true }, enabled = options.isNotEmpty()) { Text("${display(current)}  ▾") }
            DropdownMenu(expanded, { expanded = false }, Modifier.heightIn(max = 300.dp)) {
                options.forEach { option ->
                    DropdownMenuItem(text = { Text(display(option)) }, onClick = {
                        expanded = false
                        onSelect(option)
                    })
                }
            }
        }
    }
}

@Composable
private fun ParallelRouteInput(
    title: String,
    accent: Color,
    frequency: Int,
    onFrequency: (Int) -> Unit,
    amount: String,
    onAmount: (String) -> Unit,
    cents: Long?
) {
    LabCard(title, accent = accent) {
        LabSection("每周调整次数", "$frequency 次")
        Slider(frequency.coerceIn(0, 30).toFloat(), onValueChange = { onFrequency(it.roundToInt()) },
            valueRange = 0f..30f, steps = 29, colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent))
        OutlinedTextField(amount, { onAmount(it.take(16)) }, Modifier.fillMaxWidth(),
            label = { Text("单次调整额（元）") }, singleLine = true, isError = cents == null,
            supportingText = {
                Text(if (cents == null) "金额限 ±999999.99 元 最多两位小数" else "例如 −12 表示少花 12 元 12 表示多花 12 元")
            }, shape = RoundedCornerShape(15.dp))
    }
}

@Composable
private fun ParallelResult(label: String, cents: Long, color: Color, difference: Long? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, color = color, style = MaterialTheme.typography.labelMedium)
        LabMoney(cents, Color.White, size = 16)
        Spacer(Modifier.weight(1f))
        if (difference != null) {
            val change = when {
                difference > 0 -> "少花 ¥${LabRules.money(difference)}"
                difference < 0 -> "多花 ¥${LabRules.money(-difference)}"
                else -> "与基准相同"
            }
            Text(change, color = color, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ParallelFlightChart(projection: LabProjection) {
    val maxAmount = maxOf(projection.baseline, projection.routeA, projection.routeB, 1L).toDouble()
    Canvas(Modifier.fillMaxWidth().height(142.dp).background(
        Brush.verticalGradient(listOf(Color(0xFF203552), Color(0xFF13233C))), RoundedCornerShape(13.dp)
    )) {
        val start = Offset(14.dp.toPx(), size.height - 16.dp.toPx())
        val endX = size.width - 16.dp.toPx()
        val graphHeight = (start.y - 16.dp.toPx()).coerceAtLeast(0f)
        fun endpoint(amount: Long) = Offset(endX, start.y - graphHeight * (amount / maxAmount).toFloat())

        repeat(5) { i ->
            val x = start.x + (endX - start.x) * i / 4f
            drawLine(Color.White.copy(alpha = .12f), Offset(x, start.y - graphHeight), Offset(x, start.y), 1.dp.toPx())
            val y = start.y - graphHeight * i / 4f
            drawLine(Color.White.copy(alpha = .08f), Offset(start.x, y), Offset(endX, y), 1.dp.toPx())
        }
        val aEnd = endpoint(projection.routeA)
        val bEnd = endpoint(projection.routeB)
        val baseEnd = endpoint(projection.baseline)
        val betweenRoutes = Path().apply {
            moveTo(start.x, start.y)
            lineTo(aEnd.x, aEnd.y)
            lineTo(bEnd.x, bEnd.y)
            close()
        }
        drawPath(betweenRoutes, Brush.horizontalGradient(listOf(RouteABlue.copy(alpha = .02f), RouteBCyan.copy(alpha = .22f))))
        drawLine(RouteBCyan, start, bEnd, 2.dp.toPx(), cap = StrokeCap.Round)
        drawLine(RouteABlue, start, aEnd, 1.5.dp.toPx(), cap = StrokeCap.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(9.dp.toPx(), 4.dp.toPx())))
        drawLine(BaselineGray, start, baseEnd, 1.dp.toPx(), cap = StrokeCap.Round,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 5.dp.toPx())))
        drawCircle(BaselineGray, 3.dp.toPx(), start)
        listOf(baseEnd to BaselineGray, bEnd to RouteBCyan, aEnd to RouteABlue).forEach { (end, color) ->
            drawCircle(color.copy(alpha = .18f), 7.dp.toPx(), end)
            drawCircle(color, 2.5.dp.toPx(), end)
        }
    }
}
