package cn.edu.buaa.ledger.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.lerp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import cn.edu.buaa.ledger.data.*
import cn.edu.buaa.ledger.domain.*
import cn.edu.buaa.ledger.ui.components.*
import cn.edu.buaa.ledger.ui.theme.LocalThemeColor
import java.time.*
import java.time.format.DateTimeFormatter

@Composable
fun MonthPicker(
    filter: FilterSpec,
    change: (FilterSpec) -> Unit,
    latestDate: LocalDate? = null
) {
    val latest = latestDate?.let(YearMonth::from) ?: YearMonth.of(2100, 12)
    var open by rememberSaveable { mutableStateOf(false) }
    if (open) MonthSelectionDialog(filter.month, latest, { open = false }) { month ->
        change(filter.copy(month = month, day = null))
        open = false
    }
    Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ change(filter.copy(month = filter.month.minusMonths(1), day = null)) },
                enabled = filter.month > YearMonth.of(1900, 1)) {
                Icon(Icons.Outlined.ChevronLeft, "上个月")
            }
            TextButton({ open = true }, Modifier.weight(1f)) {
                Icon(Icons.Outlined.CalendarMonth, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("${filter.month.year} 年 ${filter.month.monthValue} 月",
                    style = MaterialTheme.typography.titleMedium)
                Icon(Icons.Outlined.ExpandMore, null, Modifier.size(18.dp))
            }
            IconButton({ change(filter.copy(month = filter.month.plusMonths(1), day = null)) },
                enabled = filter.month < latest) {
                Icon(Icons.Outlined.ChevronRight, "下个月")
            }
        }
    }
}

@Composable
fun MonthSelectionDialog(
    initial: YearMonth,
    latest: YearMonth,
    onDismiss: () -> Unit,
    onApply: (YearMonth) -> Unit
) {
    var year by rememberSaveable { mutableIntStateOf(initial.year) }
    var month by rememberSaveable { mutableIntStateOf(initial.monthValue) }
    var selectingYear by rememberSaveable { mutableStateOf(false) }
    val selected = YearMonth.of(year, month)
    fun selectYear(value: Int) {
        year = value
        if (year == latest.year) month = minOf(month, latest.monthValue)
        selectingYear = false
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择月份") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ selectYear(year - 1) }, enabled = year > 1900) {
                        Icon(Icons.Outlined.ChevronLeft, "上一年")
                    }
                    TextButton({ selectingYear = !selectingYear }, Modifier.weight(1f)) {
                        Text("$year 年")
                        Icon(Icons.Outlined.ExpandMore, null)
                    }
                    IconButton({ selectYear(year + 1) }, enabled = year < latest.year) {
                        Icon(Icons.Outlined.ChevronRight, "下一年")
                    }
                }
                if (selectingYear) {
                    val years = (1900..latest.year).toList()
                    LazyColumn(Modifier.height(220.dp),
                        state = rememberLazyListState((year - 1900 - 2).coerceAtLeast(0))) {
                        items(years) { item ->
                            TextButton({ selectYear(item) }, Modifier.fillMaxWidth()) { Text("$item 年") }
                        }
                    }
                } else {
                    (1..12).chunked(3).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            row.forEach { value ->
                                val enabled = YearMonth.of(year, value) <= latest
                                val active = month == value
                                Surface(
                                    modifier = Modifier.weight(1f).height(48.dp).selectable(
                                        selected = active, enabled = enabled, role = Role.Button,
                                        onClick = { month = value }),
                                    color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text("${value} 月", color = if (enabled) MaterialTheme.colorScheme.onSurface
                                            else MaterialTheme.colorScheme.onSurface.copy(alpha = .38f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } },
        confirmButton = { TextButton({ onApply(selected) }, enabled = selected <= latest) { Text("确定") } }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun BudgetCard(budget: Long, expense: Long, edit: () -> Unit) {
    val remaining=budget-expense
    Panel {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.AccountBalanceWallet,null,tint=MaterialTheme.colorScheme.primary,modifier=Modifier.size(22.dp))
                Text("月度预算",style=MaterialTheme.typography.titleMedium)
            }
            TextButton(edit) { Text(if(budget==0L) "设置预算" else "调整") }
        }
        if(budget==0L) {
            Subtitle("尚未设置预算")
        } else {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Tag(when { remaining<0->"已超支";remaining==0L->"预算已用完";else->"剩余额度" },if(remaining<0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
                Money(kotlin.math.abs(remaining),Modifier.weight(1f),size=26,color=if(remaining<0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
            }
            LinearProgressIndicator(progress={(expense.toFloat()/budget).coerceIn(0f,1f)},modifier=Modifier.fillMaxWidth().height(8.dp),
                color=if(remaining<0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,trackColor=MaterialTheme.colorScheme.surfaceVariant)
            FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Subtitle("预算 ¥${budget.money()}")
                Subtitle("已用 %.1f%%".format(java.util.Locale.CHINA,expense*100.0/budget))
            }
        }
    }
}

@Composable
private fun FilterButton(filter: FilterSpec, today: LocalDate, onClick: () -> Unit) {
    val active = filter != FilterSpec(YearMonth.from(today))
    IconButton(onClick) {
        Icon(
            Icons.Outlined.FilterAlt,
            if (active) "筛选（已应用）" else "筛选",
            tint = MaterialTheme.colorScheme.primary
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LedgerFilterDialog(
    applied: FilterSpec,
    onDismiss: () -> Unit,
    onApply: (FilterSpec) -> Unit
) {
    var type by rememberSaveable { mutableStateOf(applied.type) }
    var category by rememberSaveable { mutableStateOf(applied.category) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.FilterAlt, null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("分类筛选") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("收支类型", style = MaterialTheme.typography.titleSmall)
                Row(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(16.dp))
                    .padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(null to "全部收支", "expense" to "支出", "income" to "收入").forEach { (value, label) ->
                        Surface(onClick = {
                            type = value
                            if (value != null && campusCategories.none { it.code == category && it.type == value }) {
                                category = null
                            }
                        }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(13.dp),
                            color = if (type == value) MaterialTheme.colorScheme.primary else Color.Transparent) {
                            Box(Modifier.padding(vertical = 10.dp), contentAlignment = Alignment.Center) {
                                Text(label, color = if (type == value) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                    }
                }
                Text("类别", style = MaterialTheme.typography.titleSmall)
                Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .55f),
                    shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterCategoryTile(null, "全部", category == null, { category = null }, Modifier.weight(1f))
                            FilterCategoryTile("expense", "支出", type == "expense" && category == null, {
                                type = "expense"; category = null
                            }, Modifier.weight(1f))
                            FilterCategoryTile("income", "收入", type == "income" && category == null, {
                                type = "income"; category = null
                            }, Modifier.weight(1f))
                        }
                        val categories = campusCategories.filter { type == null || type == it.type }
                        categories.chunked(3).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { item ->
                                    FilterCategoryTile(item.code, item.name, category == item.code,
                                        { category = item.code; type = item.type }, Modifier.weight(1f))
                                }
                                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
        },
        dismissButton = { TextButton({ type = null; category = null }) { Text("重置") } },
        confirmButton = { TextButton({ onApply(applied.copy(type = type, category = category)) }) { Text("应用") } }
    )
}

@Composable
private fun FilterCategoryTile(code: String?, label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier) {
    Surface(onClick = onClick, modifier = modifier.heightIn(min = 82.dp),
        shape = RoundedCornerShape(14.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null) {
        Column(Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (code == null) {
                Icon(Icons.Outlined.Layers, null, Modifier.size(25.dp), tint = MaterialTheme.colorScheme.primary)
            } else if (code == "expense") {
                Icon(Icons.Outlined.NorthEast, null, Modifier.size(25.dp), tint = MaterialTheme.colorScheme.error)
            } else if (code == "income") {
                Icon(Icons.Outlined.SouthWest, null, Modifier.size(25.dp), tint = MaterialTheme.colorScheme.secondary)
            } else {
                CategoryAvatar(code, Modifier.size(34.dp), selected)
            }
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

private fun filterCategoryLabel(code: String): String = when (code) {
    "other" -> "其他支出"
    "other_income" -> "其他收入"
    else -> categoryName(code)
}

@Composable fun BillsScreen(data: LedgerData,filter: FilterSpec,change:(FilterSpec)->Unit,onEntry:(TransactionEntity)->Unit,
    onBudget:()->Unit,onAll: (FilterSpec) -> Unit, onFirstEntry: (() -> Unit)? = null) {
    val today=rememberDeviceDate()
    val currentMonth = YearMonth.from(today)
    val monthTotal = data.monthEntries(filter.month).totals()
    val budget = data.budget(filter.month)
    val entries = filter.select(data.entries)
    var showFilter by rememberSaveable { mutableStateOf(false) }
    if (showFilter) LedgerFilterDialog(filter, { showFilter = false }) {
        change(it)
        showFilter = false
    }
    LazyColumn(modifier=Modifier.testTag("bills-list"),contentPadding=PaddingValues(start=16.dp,end=16.dp,top=12.dp,bottom=16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        if (data.entries.isEmpty() && onFirstEntry != null) item {
            Panel {
                Text("从第一笔开始", style = MaterialTheme.typography.titleMedium)
                Subtitle("记下一笔校园日常，即可在此查看收支与预算。")
                TextButton(onFirstEntry) { Text("记第一笔") }
            }
        }
        item { MonthPicker(filter, change, today) }
        if (filter.month != currentMonth) item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton({ change(FilterSpec(currentMonth)) }) { Text("回到本月") }
            }
        }
        item { MonthlyTotalsCard(entries.totals()) }
        item { BudgetCard(budget, monthTotal.expense, onBudget) }
        item {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("账单明细", style = MaterialTheme.typography.titleMedium)
                FilterButton(filter, today) { showFilter = true }
            }
        }
        billRows(entries, 5, onEntry)
        item {
            OutlinedButton({ onAll(filter) }, Modifier.fillMaxWidth()) { Text("查看全部账单") }
        }
    }
}

@Composable
fun BillDetailsScreen(
    entries: List<TransactionEntity>,
    filter: FilterSpec?,
    onEntry: (TransactionEntity) -> Unit,
    allowDayFilter: Boolean = false,
    dao: LedgerDao? = null
) {
    val today = rememberDeviceDate()
    var selectedDay by rememberSaveable { mutableStateOf(filter?.day?.toString()) }
    val day = selectedDay?.let(LocalDate::parse)
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var search by rememberSaveable { mutableStateOf("") }
    val query = search.trim()
    val visibleEntries = remember(entries, day, query) {
        entries.filter { (day == null || it.dateEpochDay == day.toEpochDay()) && it.note.asciiFold().contains(query.asciiFold()) }
    }
    val context = LocalContext.current
    var limit by rememberSaveable { mutableIntStateOf(50) }
    val pageFlow = remember(dao, filter, day, query, limit) {
        if (dao != null && filter != null) dao.observeBillPage(
            (day ?: filter.month.atDay(1)).toEpochDay(),
            (day ?: filter.month.atEndOfMonth()).toEpochDay(),
            filter.type, filter.category, query, limit
        ) else null
    }
    val rows = if (pageFlow == null) visibleEntries.take(limit) else {
        key(pageFlow) {
            val page by pageFlow.collectAsState(initial = null)
            page ?: visibleEntries.take(limit)
        }
    }
    val totals = visibleEntries.totals()
    val range = if (filter == null) "本次导入" else listOfNotNull(
        day?.toString() ?: filter.label,
        filter.type?.let { if (it == "income") "收入" else "支出" },
        filter.category?.let(::filterCategoryLabel)
    ).joinToString(" · ")
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("bill-details-list"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            TextButton({
                searchOpen = !searchOpen
                if (!searchOpen) { search = ""; limit = 50 }
            }) {
                Icon(Icons.Outlined.Search, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(if (searchOpen) "收起搜索" else "搜索备注")
            }
            if (searchOpen) OutlinedTextField(
                search, { search = it.take(200); limit = 50 },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("搜索备注") }, singleLine = true
            )
        }
        if (allowDayFilter && filter != null) item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                LedgerChip(day == null, { selectedDay = null; limit = 50 }, label = { Text("整月") })
                LedgerChip(day != null, {
                    val selected = day ?: filter.month.atDay(1)
                    DatePickerDialog(context, { _, year, month, date ->
                        selectedDay = LocalDate.of(year, month + 1, date).toString()
                        limit = 50
                    }, selected.year, selected.monthValue - 1, selected.dayOfMonth).apply {
                        val zone = ZoneId.systemDefault()
                        datePicker.minDate = filter.month.atDay(1).atStartOfDay(zone).toInstant().toEpochMilli()
                        datePicker.maxDate = minOf(filter.month.atEndOfMonth(), today).atStartOfDay(zone).toInstant().toEpochMilli()
                    }.show()
                }, label = { Text(day?.toString() ?: "按日") })
            }
        }
        item {
            Panel {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(range + " · " + visibleEntries.size + " 笔", style = MaterialTheme.typography.titleMedium)
                    Icon(Icons.Outlined.ReceiptLong, null, tint = MaterialTheme.colorScheme.primary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    listOf("支出" to totals.expense, "收入" to totals.income).forEach { (label, amount) ->
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Subtitle(label)
                            Money(amount, Modifier.fillMaxWidth(), size = 24,
                                color = if (label == "收入") MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
        billRows(visibleEntries, limit, onEntry, page = rows, onMore = { limit += 50 })
    }
}

private fun LazyListScope.billRows(
    entries: List<TransactionEntity>,
    limit: Int,
    onEntry: (TransactionEntity) -> Unit,
    page: List<TransactionEntity>? = null,
    onMore: (() -> Unit)? = null
) {
    if (entries.isEmpty()) item { EmptyState("暂无账单", "") }
    val groups = entries.groupBy { it.dateEpochDay }
    val dateFormat = DateTimeFormatter.ofPattern(
        if (groups.keys.map { LocalDate.ofEpochDay(it).year }.distinct().size > 1) "yyyy 年 M 月 d 日" else "M 月 d 日"
    )
    (page ?: entries.take(limit)).groupBy { it.dateEpochDay }.forEach { (date, rows) ->
        item(key = "date-$date") {
            val totals = groups[date].orEmpty().totals()
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Text(LocalDate.ofEpochDay(date).format(dateFormat), style = MaterialTheme.typography.titleMedium)
                Subtitle("支 ¥${totals.expense.money()} · 收 ¥${totals.income.money()}")
            }
        }
        item(key = "list-$date") {
            Panel {
                rows.forEachIndexed { index, entry ->
                    if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .55f))
                    EntryRow(entry) { onEntry(entry) }
                }
            }
        }
    }
    if (entries.size > limit && onMore != null) item {
        OutlinedButton(onMore, Modifier.fillMaxWidth()) { Text("继续显示 · 共 ${entries.size} 笔") }
    }
}

@Composable
private fun MonthlyTotalsCard(totals: Totals) {
    Panel {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text("本月支出（元）", style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Icon(Icons.Outlined.BarChart, null, tint = MaterialTheme.colorScheme.primary)
        }
        Money(totals.expense, Modifier.fillMaxWidth(), size = 32)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = .55f))
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            for ((label, amount) in listOf("本月收入" to totals.income, "收支结余" to totals.balance)) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Subtitle(label)
                    Money(amount, Modifier.fillMaxWidth(), size = 19,
                        color = if (label == "本月收入") MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
fun StatisticsScreen(
    data: LedgerData,
    filter: FilterSpec,
    change: (FilterSpec) -> Unit,
    onDetails: (FilterSpec) -> Unit,
    onReview: () -> Unit,
    onAnnualReview: () -> Unit
) {
    val today = rememberDeviceDate()
    var section by rememberSaveable { mutableIntStateOf(0) }
    val trend = section == 1
    var compositionType by rememberSaveable { mutableStateOf("expense") }
    var showRange by rememberSaveable { mutableStateOf(false) }
    var selectedStart by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedEnd by rememberSaveable { mutableStateOf<String?>(null) }
    var trendType by rememberSaveable { mutableStateOf<String?>(null) }
    val currentMonth = YearMonth.from(today)
    val end = selectedEnd?.let(YearMonth::parse)?.coerceAtMost(currentMonth) ?: currentMonth
    val start = (selectedStart?.let(YearMonth::parse) ?: currentMonth.withMonth(1)).coerceAtMost(end)
    if (showRange) TrendRangeDialog(start, end, today, { showRange = false }) { first, last ->
        selectedStart = first?.toString()
        selectedEnd = last?.toString()
        showRange = false
    }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            LedgerModeTabs(
                selectedIndex = section,
                options = listOf(
                    "构成" to Icons.Outlined.DonutLarge,
                    "趋势" to Icons.Outlined.ShowChart,
                    "回顾" to Icons.Outlined.AutoStories
                ),
                onSelect = { section = it }
            )
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (section == 2) {
                item { ReviewNavigationCard("月度回顾", Icons.Outlined.EventNote, false, onReview) }
                item { ReviewNavigationCard("年度回顾", Icons.Outlined.Assessment, true, onAnnualReview) }
            } else item {
                if (trend) {
                    OutlinedButton({ showRange = true }, Modifier.fillMaxWidth()) {
                        Icon(Icons.Outlined.CalendarMonth, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("$start 至 $end")
                    }
                } else {
                    MonthPicker(FilterSpec(filter.month), change, today)
                }
            }
            if (trend) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(null to "全部收支", "expense" to "支出", "income" to "收入").forEach { (type, label) ->
                            LedgerChip(trendType == type, { trendType = type }, label = { Text(label) })
                        }
                    }
                }
                item {
                    MonthlyTrend(data.entries, start, end, trendType) { month ->
                        onDetails(FilterSpec(month, type = trendType))
                    }
                }
            } else if (section == 0) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("expense" to "支出", "income" to "收入").forEach { (type, label) ->
                            LedgerChip(compositionType == type, { compositionType = type }, label = { Text(label) })
                        }
                    }
                }
                item {
                    val composition = FilterSpec(filter.month, type = compositionType)
                    key(compositionType) {
                        CategoryDonut(composition.select(data.entries), compositionType) { code ->
                            onDetails(composition.copy(category = code))
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ReviewPeriodScreen(
    annual: Boolean,
    selected: YearMonth?,
    today: LocalDate,
    onSelect: (YearMonth) -> Unit,
    onStart: () -> Unit
) {
    var picking by rememberSaveable { mutableStateOf(false) }
    val current = YearMonth.from(today)
    val initial = selected ?: current
    val period = selected?.let { if (annual) "${it.year} 年" else "${it.year} 年 ${it.monthValue} 月" }
    if (picking) {
        if (annual) {
            AlertDialog(
                onDismissRequest = { picking = false },
                title = { Text("选择年份") },
                text = {
                    LazyColumn(Modifier.heightIn(max = 300.dp),
                        state = rememberLazyListState((today.year - initial.year).coerceAtLeast(0))) {
                        items((today.year downTo 1900).toList()) { year ->
                            TextButton({
                                onSelect(YearMonth.of(year, 1))
                                picking = false
                            }, Modifier.fillMaxWidth()) { Text("$year 年") }
                        }
                    }
                },
                confirmButton = { TextButton({ picking = false }) { Text("取消") } }
            )
        } else MonthSelectionDialog(initial, current, { picking = false }) {
            onSelect(it)
            picking = false
        }
    }
    Column(Modifier.fillMaxSize().padding(20.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (period == null) {
            PrimaryButton(if (annual) "选择年份" else "选择月份") { picking = true }
        } else {
            val accent = LocalThemeColor.current
            Surface(shape = RoundedCornerShape(20.dp), color = Color.Transparent) {
                Column(Modifier.fillMaxWidth()
                    .background(Brush.linearGradient(listOf(accent.start, accent.end))).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(if (annual) Icons.Outlined.Assessment else Icons.Outlined.EventNote,
                        null, Modifier.size(32.dp), tint = Color.White)
                    Text(period, style = MaterialTheme.typography.headlineLarge, color = Color.White)
                }
            }
            PrimaryButton(if (annual) "开始年度回顾" else "开始月度回顾", onClick = onStart)
            OutlinedButton({ picking = true }, Modifier.fillMaxWidth()) { Text("重新选择") }
        }
    }
}

@Composable
private fun ReviewNavigationCard(
    title: String,
    icon: ImageVector,
    annual: Boolean,
    onClick: () -> Unit
) {
    val accent = LocalThemeColor.current
    val colors = if (annual) listOf(lerp(accent.end, Color.Black, .16f), accent.start)
        else listOf(accent.start, accent.end)
    Surface(onClick = onClick, shape = RoundedCornerShape(20.dp), color = Color.Transparent) {
        Row(
            Modifier.fillMaxWidth().background(Brush.linearGradient(colors)).height(116.dp).padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Icon(icon, null, Modifier.size(36.dp), tint = Color.White)
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium, color = Color.White)
            Icon(Icons.Outlined.ChevronRight, null, tint = Color.White)
        }
    }
}

@Composable
private fun TrendRangeDialog(
    start: YearMonth,
    end: YearMonth,
    today: LocalDate,
    onDismiss: () -> Unit,
    onApply: (YearMonth?, YearMonth?) -> Unit
) {
    var first by rememberSaveable { mutableStateOf(start.toString()) }
    var last by rememberSaveable { mutableStateOf(end.toString()) }
    var useDefault by rememberSaveable { mutableStateOf(false) }
    val firstMonth = YearMonth.parse(first)
    val lastMonth = YearMonth.parse(last)
    val valid = firstMonth <= lastMonth
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("月份区间") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("开始月份", style = MaterialTheme.typography.titleSmall)
                MonthPicker(FilterSpec(firstMonth), { first = it.month.toString(); useDefault = false }, today)
                Text("结束月份", style = MaterialTheme.typography.titleSmall)
                MonthPicker(FilterSpec(lastMonth), { last = it.month.toString(); useDefault = false }, today)
                if (!valid) FieldError("开始月份须早于或等于结束月份")
            }
        },
        dismissButton = {
            TextButton({
                val current = YearMonth.from(today)
                first = current.withMonth(1).toString()
                last = current.toString()
                useDefault = true
            }) { Text("重置") }
        },
        confirmButton = {
            TextButton({
                if (useDefault) onApply(null, null) else onApply(firstMonth, lastMonth)
            }, enabled = valid) { Text("应用") }
        }
    )
}

enum class PlanAction(val label: String, val question: String, val status: String?) {
    COMPLETE("完成计划", "确认已经缴费？", "paid"),
    RESTORE("恢复计划", "恢复此缴费计划？", "pending"),
    DELETE("删除计划", "永久删除此缴费计划？", null)
}

@Composable
fun PlanActionDialog(action: PlanAction, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(action.question) },
        confirmButton = { TextButton(onConfirm) { Text(action.label) } },
        dismissButton = { TextButton(onDismiss) { Text("返回") } }
    )
}

@Composable
fun PaymentsScreen(
    data: LedgerData,
    busy: Boolean,
    onDetails: (PaymentPlan) -> Unit,
    onAction: (PaymentPlan, PlanAction) -> Unit,
    onAdd: () -> Unit
) {
    var showHistory by rememberSaveable { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<Pair<PaymentPlan, PlanAction>?>(null) }
    val pending = data.plans.filter { it.status == "pending" }.sortedBy { it.dueAt }
    val history = data.plans.filter { it.status != "pending" }.sortedByDescending { it.dueAt }
    confirm?.let { (plan, action) ->
        PlanActionDialog(action, { confirm = null }) {
            confirm = null
            onAction(plan, action)
        }
    }
    LazyColumn(
        modifier = Modifier.testTag("plans-list"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Panel {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(42.dp).background(MaterialTheme.colorScheme.primaryContainer,
                        RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Outlined.EventNote, null, tint = MaterialTheme.colorScheme.primary)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("缴费计划", style = MaterialTheme.typography.titleMedium)
                        Subtitle("待缴 · " + pending.size + " 项")
                    }
                    FilledTonalButton(onAdd, enabled = !busy, shape = RoundedCornerShape(13.dp)) {
                        Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("新增")
                    }
                }
            }
        }
        if (pending.isEmpty()) item {
            EmptyState("暂时没有待缴计划", "点击“添加计划”新建缴费计划。", icon = Icons.Outlined.EventAvailable)
        }
        items(pending, key = { it.id }) { plan ->
            PaymentCard(plan, busy, { onDetails(plan) }) { confirm = plan to it }
        }
        if (history.isNotEmpty()) {
            item {
                SectionHeader("历史计划 · ${history.size} 项", if (showHistory) "收起" else "展开") {
                    showHistory = !showHistory
                }
            }
            if (showHistory) items(history, key = { it.id }) { plan ->
                PaymentCard(plan, busy, { onDetails(plan) }) { confirm = plan to it }
            }
        }
    }
}

@Composable
private fun PaymentCard(
    plan: PaymentPlan, busy: Boolean, onDetails: () -> Unit, onConfirm: (PlanAction) -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Panel(Modifier.testTag("payment-plan-${plan.id}")) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    plan.name,
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold
                    )
                )
                Money(plan.amountCents, size = 28)
                Subtitle(if (plan.status == "pending") plan.dueDate.toString() + " 到期" else plan.dueDate.toString())
                Tag(if (plan.status == "pending") "待缴" else "已完成",
                    if (plan.status == "pending") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary)
                if (plan.status == "pending" && plan.reminderEnabled) {
                    val reminderTime = Instant.ofEpochMilli(plan.scheduledReminderAt)
                        .atZone(ZoneId.of(plan.zoneId)).format(PlanReminderDateTime)
                    val accent = MaterialTheme.colorScheme.primary
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Notifications, null, Modifier.size(16.dp), tint = accent)
                        Text("提醒时间 · $reminderTime",
                            style = MaterialTheme.typography.bodyMedium, color = accent)
                    }
                }
            }
            Box {
                IconButton({ menu = true }, enabled = !busy) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopEnd) {
                        Icon(
                            Icons.Outlined.MoreHoriz, "计划选项",
                            modifier = Modifier.offset(y = (-4).dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                val colors = MaterialTheme.colorScheme
                MaterialTheme(colorScheme = colors.copy(surface = Color.White, surfaceTint = Color.Transparent)) {
                    val itemColors = MenuDefaults.itemColors(textColor = colors.primary)
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("查看计划详情") }, colors = itemColors,
                            onClick = { menu = false; onDetails() })
                        if (plan.status != "pending") {
                            DropdownMenuItem(text = { Text(PlanAction.RESTORE.label) }, colors = itemColors,
                                onClick = { menu = false; onConfirm(PlanAction.RESTORE) })
                        }
                        DropdownMenuItem(text = { Text(PlanAction.DELETE.label) }, colors = itemColors,
                            onClick = { menu = false; onConfirm(PlanAction.DELETE) })
                    }
                }
            }
        }
        if (plan.status == "pending") {
            PrimaryButton("完成计划", enabled = !busy) { onConfirm(PlanAction.COMPLETE) }
        }
    }
}

private val PlanReminderDateTime = DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm")

private fun String.asciiFold(): String = map { if (it in 'A'..'Z') it.lowercaseChar() else it }.joinToString("")
