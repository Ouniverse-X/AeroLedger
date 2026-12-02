package cn.edu.buaa.ledger.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import cn.edu.buaa.ledger.data.*
import cn.edu.buaa.ledger.domain.*
import cn.edu.buaa.ledger.ui.components.*
import cn.edu.buaa.ledger.ui.theme.LocalThemeColor
import java.time.*
import java.time.format.DateTimeFormatter

@Composable fun MonthPicker(filter: FilterSpec, change: (FilterSpec) -> Unit, latestDate: LocalDate? = null) {
    val context=LocalContext.current
    Surface(color=MaterialTheme.colorScheme.surface,shape=RoundedCornerShape(16.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal=4.dp),verticalAlignment=Alignment.CenterVertically) {
            IconButton({ if(filter.month.year>1900 || filter.month.monthValue>1) change(filter.copy(month=filter.month.minusMonths(1),day=null)) }) {
                Icon(Icons.Outlined.ChevronLeft,"上个月")
            }
            TextButton({
                DatePickerDialog(context,{_,y,m,_->change(filter.copy(month=minOf(YearMonth.of(y,m+1),latestDate?.let(YearMonth::from) ?: YearMonth.of(2100,12)),day=null))},filter.month.year,filter.month.monthValue-1,1)
                    .apply { setTitle("选择月份（忽略日）"); datePicker.minDate=LocalDate.of(1900,1,1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(); datePicker.maxDate=(latestDate ?: LocalDate.of(2100,12,31)).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() }.show()
            },modifier=Modifier.weight(1f)) {
                Icon(Icons.Outlined.CalendarMonth,null,Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                Text("${filter.month.year} 年 ${filter.month.monthValue} 月",style=MaterialTheme.typography.titleMedium)
                Icon(Icons.Outlined.ExpandMore,null,Modifier.size(18.dp))
            }
            IconButton({change(filter.copy(month=filter.month.plusMonths(1),day=null))}, enabled=filter.month < (latestDate?.let(YearMonth::from) ?: YearMonth.of(2100,12))) { Icon(Icons.Outlined.ChevronRight,"下个月") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun BudgetCard(budget: Long, expense: Long, edit: () -> Unit) {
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

@OptIn(ExperimentalLayoutApi::class)
@Composable fun Filters(filter: FilterSpec, change: (FilterSpec)->Unit, latestDate: LocalDate? = null) {
    MonthPicker(filter,change,latestDate)
    EntryFilters(filter,change)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable private fun EntryFilters(filter: FilterSpec, change: (FilterSpec)->Unit, latestDate: LocalDate? = null) {
    val context=LocalContext.current
    var expanded by remember { mutableStateOf(false) }
    FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
        LedgerChip(filter.day==null,{change(filter.copy(day=null))},label={Text("整月")},leadingIcon={Icon(Icons.Outlined.DateRange,null,Modifier.size(16.dp))})
        LedgerChip(filter.day!=null,{
            val day=filter.day ?: filter.month.atDay(1)
            DatePickerDialog(context,{_,y,m,d->val date=LocalDate.of(y,m+1,d);change(filter.copy(month=YearMonth.from(date),day=date))},day.year,day.monthValue-1,day.dayOfMonth).apply { latestDate?.let { datePicker.maxDate=it.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() } }.show()
        },label={Text(filter.day?.let{"${it.monthValue}月${it.dayOfMonth}日"}?:"按日")})
        Box {
            LedgerChip(filter.category!=null,{expanded=true},label={Text(filter.category?.let(::categoryName)?:"全部类别")},trailingIcon={Icon(Icons.Outlined.ExpandMore,null,Modifier.size(16.dp))})
            DropdownMenu(expanded,{expanded=false}) {
                DropdownMenuItem({Text("全部类别")},{change(filter.copy(category=null));expanded=false})
                campusCategories.filter { filter.type==null||filter.type==it.type }.forEach { c ->
                    DropdownMenuItem({Text("${if(c.type=="income")"收入" else "支出"} · ${c.name}")},{change(filter.copy(category=c.code));expanded=false},leadingIcon={Icon(categoryIcon(c.code),null)})
                }
            }
        }
    }
    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        listOf(null to "全部收支","expense" to "支出","income" to "收入").forEach { (type,name) ->
            LedgerChip(filter.type==type,{change(filter.copy(type=type,category=if(type!=null && campusCategories.firstOrNull{it.code==filter.category}?.type!=type) null else filter.category))},label={Text(name)})
        }
    }
}

@Composable fun BillsScreen(data: LedgerData,filter: FilterSpec,change:(FilterSpec)->Unit,onEntry:(TransactionEntity)->Unit,onCsv:()->Unit,onText:()->Unit,
    onBudget:()->Unit,onPlans:()->Unit) {
    val today=rememberDeviceDate()
    val accent=LocalThemeColor.current
    val monthTotal=data.monthEntries(filter.month).totals()
    val compact=LocalConfiguration.current.screenHeightDp<500
    val entries=filter.select(data.entries);val total=entries.totals()
    var limit by rememberSaveable(filter) { mutableIntStateOf(50) }
    LazyColumn(modifier=Modifier.testTag("bills-list"),contentPadding=PaddingValues(start=20.dp,end=20.dp,top=8.dp,bottom=110.dp),verticalArrangement=Arrangement.spacedBy(16.dp)) {
        item { MonthPicker(filter,change,latestDate=today) }
        item {
          Row(horizontalArrangement=Arrangement.spacedBy(16.dp)) {
            Surface(modifier=if(compact)Modifier.weight(1f) else Modifier.fillMaxWidth(),shape=RoundedCornerShape(24.dp),color=Color.Transparent) {
                Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(accent.start,accent.end))).padding(if(compact)16.dp else 24.dp),verticalArrangement=Arrangement.spacedBy(if(compact)8.dp else 14.dp)) {
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.SpaceBetween) {
                        Text("本月支出",color=Color.White.copy(alpha=.85f),style=MaterialTheme.typography.bodyLarge)
                        Icon(Icons.Outlined.FlightTakeoff,null,tint=Color.White.copy(alpha=.8f),modifier=Modifier.size(25.dp))
                    }
                    Money(monthTotal.expense,Modifier.fillMaxWidth(),size=if(compact)30 else 38,color=Color.White)
                    if(!compact)Spacer(Modifier.height(4.dp))
                    HorizontalDivider(color=Color.White.copy(alpha=.18f))
                    Row(horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                            Text("本月收入",color=Color.White.copy(alpha=.85f),style=MaterialTheme.typography.bodyMedium)
                            Money(monthTotal.income,Modifier.fillMaxWidth(),size=22,color=Color.White)
                        }
                        Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                            Text("收支结余",color=Color.White.copy(alpha=.85f),style=MaterialTheme.typography.bodyMedium)
                            Money(monthTotal.balance,Modifier.fillMaxWidth(),size=22,color=Color.White)
                        }
                    }
                }
            }
            if(compact)Box(Modifier.weight(1f)){BudgetCard(data.budget(filter.month),monthTotal.expense,onBudget)}
          }
        }
        if(!compact)item { BudgetCard(data.budget(filter.month),monthTotal.expense,onBudget) }
        val pending=data.plans.filter {it.status=="pending"}.sortedBy {it.dueAt}
        if(pending.isNotEmpty()) item {
            Panel(Modifier.clickable(onClick=onPlans)) {
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    Icon(Icons.Outlined.NotificationsNone,null,tint=MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f)) { Text("${pending.size} 项待缴计划",style=MaterialTheme.typography.titleMedium); Subtitle("${pending.first().name} · ${pending.first().dueDate} 到期") }
                    Icon(Icons.Outlined.ChevronRight,null,tint=MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        item { Text("账单明细",style=MaterialTheme.typography.titleMedium) }
        item { Column { EntryFilters(filter,change,latestDate=today) } }
        item { Panel {
            Row(horizontalArrangement=Arrangement.spacedBy(16.dp)) {
                Column(Modifier.weight(1f)) { Subtitle("筛选支出");Money(total.expense,Modifier.fillMaxWidth(),size=23) }
                Column(Modifier.weight(1f)) { Subtitle("筛选收入");Money(total.income,Modifier.fillMaxWidth(),size=23,color=MaterialTheme.colorScheme.secondary) }
            }
            HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant)
            Subtitle("${filter.label} · ${entries.size} 笔 · 结余 ¥${total.balance.money()}")
        } }
        item { Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            FilledTonalButton(onText,modifier=Modifier.weight(1f).heightIn(min=48.dp),shape=RoundedCornerShape(12.dp)) { Icon(Icons.Outlined.AutoAwesome,null,Modifier.size(18.dp));Spacer(Modifier.width(6.dp));Text("文本记账") }
            OutlinedButton(onCsv,modifier=Modifier.weight(1f).heightIn(min=48.dp),shape=RoundedCornerShape(12.dp)) { Icon(Icons.Outlined.ImportExport,null,Modifier.size(18.dp));Spacer(Modifier.width(6.dp));Text("导入导出") }
        } }
        if(entries.isEmpty()) item { EmptyState("暂无符合条件的账单","可调整筛选，或点击下方“记账”。") }
        entries.take(limit).groupBy { it.dateEpochDay }.forEach { (date,rows) ->
            item(key="date-$date") {
                val t=entries.filter {it.dateEpochDay==date}.totals()
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
                    Text(LocalDate.ofEpochDay(date).format(DateTimeFormatter.ofPattern("M 月 d 日")),style=MaterialTheme.typography.titleMedium)
                    Subtitle("支 ¥${t.expense.money()} · 收 ¥${t.income.money()}")
                }
            }
            item(key="list-$date") { Panel {
                rows.forEachIndexed { i,e -> if(i>0) HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant.copy(alpha=.55f));EntryRow(e) {onEntry(e)} }
            } }
        }
        if(entries.size>limit) item { OutlinedButton({limit+=50},Modifier.fillMaxWidth()) { Text("继续显示 · 共 ${entries.size} 笔") } }
    }
}

@Composable fun StatisticsScreen(data: LedgerData,filter: FilterSpec,change:(FilterSpec)->Unit,onDetails:(FilterSpec)->Unit,onReview:()->Unit) {
    val entries=filter.select(data.entries)
    LazyColumn(contentPadding=PaddingValues(start=20.dp,end=20.dp,top=8.dp,bottom=110.dp),verticalArrangement=Arrangement.spacedBy(18.dp)) {
        item { Column { Filters(filter,change) } }
        item { Subtitle("分类图范围：${filter.label} · ${filter.category?.let(::categoryName)?:"全部类别"}") }
        item { CategoryDonut(entries) {code->onDetails(filter.copy(category=code,type="expense"))} }
        item { MonthlyTrend(data,filter) {m->onDetails(filter.copy(month=m,day=null))} }
        item { Panel {
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp),verticalAlignment=Alignment.CenterVertically) {
                Surface(color=MaterialTheme.colorScheme.primaryContainer,shape=RoundedCornerShape(12.dp)) { Icon(Icons.Outlined.AutoStories,null,Modifier.padding(12.dp),tint=MaterialTheme.colorScheme.primary) }
                Column(Modifier.weight(1f)) { Text("月度回顾",style=MaterialTheme.typography.titleLarge);Subtitle("${filter.month} · 全月全部类别") }
            }
            PrimaryButton(if(data.reviews.any{it.month==filter.month.toString()}) "查看已保存回顾" else "生成本月回顾",onClick=onReview)
        } }
    }
}

enum class PlanAction(val label: String, val question: String, val status: String?) {
    COMPLETE("完成计划", "确认已经缴费？", "paid"),
    RESTORE("恢复计划", "恢复此缴费计划？", "pending"),
    CANCEL("取消计划", "取消此缴费计划？", "cancelled"),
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
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Text("待缴计划 · ${pending.size} 项", style = MaterialTheme.typography.titleMedium)
                TextButton(onAdd, enabled = !busy) {
                    Icon(Icons.Outlined.Add, null, Modifier.size(18.dp))
                    Text("添加计划")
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
                Subtitle(if (plan.status == "pending") "${plan.dueDate} 到期" else plan.dueDate.toString())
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
                        DropdownMenuItem(text = { Text("删除计划") }, colors = itemColors,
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
