package cn.edu.buaa.ledger.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import cn.edu.buaa.ledger.ui.theme.LocalThemeColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.*
import cn.edu.buaa.ledger.LedgerRules
import cn.edu.buaa.ledger.data.*
import cn.edu.buaa.ledger.domain.*
import cn.edu.buaa.ledger.ui.components.*
import java.time.*
import java.util.UUID

@Composable fun EditorFrame(title: String,subtitle: String,busy: Boolean,action: String?,onAction:()->Unit,
    fullPage: Boolean = false, actionEnabled: Boolean = true, content:@Composable ColumnScope.()->Unit) {
    Column(Modifier.fillMaxWidth().fillMaxHeight(if (fullPage) 1f else .94f).imePadding().padding(horizontal=20.dp)) {
        if (title.isNotBlank()) Text(title,style=MaterialTheme.typography.headlineSmall)
        if(subtitle.isNotBlank()) { Spacer(Modifier.height(5.dp));Subtitle(subtitle) }
        Spacer(Modifier.height(12.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(16.dp),content=content)
        if (action != null) {
            Spacer(Modifier.height(12.dp))
            PrimaryButton(action,enabled=actionEnabled,busy=busy,onClick=onAction)
        }
        Spacer(Modifier.height(18.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable fun EntryEditor(original:TransactionEntity?,defaultDate:LocalDate,busy:Boolean,onSave:(TransactionEntity,()->Unit)->Unit,
    onClose:()->Unit,onDelete:(String)->Unit,raw:String="",parsed:CampusParser.Result?=null,prefill:PaymentPlan?=null,draft:EntryDraft?=null,onDraftChange:(EntryDraft)->Unit={},page:Boolean=false) {
    val initial = remember(original, defaultDate, raw, parsed, prefill, draft) {
        EntryDrafts.create(original, defaultDate, raw, parsed, prefill, draft)
    }
    // Saveable IDs survive recreation; a different imported candidate gets an isolated form.
    var entryId by rememberSaveable(draft?.id, original?.id) { mutableStateOf(initial.id) }
    var amount by rememberSaveable(draft?.id, original?.id) { mutableStateOf(initial.amount) }
    var date by rememberSaveable(draft?.id, original?.id) { mutableStateOf(initial.date) }
    var type by rememberSaveable(draft?.id, original?.id) { mutableStateOf(initial.type) }
    var category by rememberSaveable(draft?.id, original?.id) { mutableStateOf(initial.category) }
    var transactionTime by rememberSaveable(draft?.id, original?.id) { mutableStateOf(initial.transactionTime) }
    var transactionZone by rememberSaveable(draft?.id, original?.id) { mutableStateOf(initial.transactionZone) }
    var timeError by rememberSaveable { mutableStateOf<String?>(null) }
    var customCategory by rememberSaveable(draft?.id, original?.id) { mutableStateOf(initial.customCategory) }
    var note by rememberSaveable(draft?.id, original?.id) { mutableStateOf(initial.note) }
    LaunchedEffect(entryId, amount, date, type, category, note, customCategory, transactionTime, transactionZone) {
        if (draft != null) onDraftChange(draft.copy(amount=amount, date=date, type=type, category=category, note=note, customCategory=if(category in listOf("other", "other_income")) customCategory.trim() else "", transactionTime=transactionTime, transactionZone=transactionZone))
    }
    var amountError by rememberSaveable { mutableStateOf<String?>(null) }
    var dateError by rememberSaveable { mutableStateOf<String?>(null) }
    var keepAdding by rememberSaveable { mutableStateOf(false) }
    var deleteConfirm by remember { mutableStateOf(false) }
    val context=LocalContext.current
    if(deleteConfirm && original!=null) AlertDialog(onDismissRequest={deleteConfirm=false},title={Text("删除这笔账目？")},text={Text("删除后无法撤销。")},
        confirmButton={TextButton({onDelete(original.id);deleteConfirm=false;onClose()}){Text("删除账目",color=MaterialTheme.colorScheme.error)}},dismissButton={TextButton({deleteConfirm=false}){Text("保留")}})
    EditorFrame(if(page) "" else if(original!=null)"编辑账目" else if(parsed!=null || draft!=null)"核对账目" else "记账",
        "",busy,
        if(keepAdding&&original==null&&parsed==null&&draft==null)"保存并继续" else "保存账目",onAction={
            val cents=try {LedgerRules.parseMoney(amount)} catch(e:IllegalArgumentException){amountError=e.message;return@EditorFrame}
            val day=try {LocalDate.parse(date).also {require(it.year in 1900..2100)}} catch(e:Exception){dateError="请选择有效日期，范围为 1900～2100 年";return@EditorFrame}
            if(transactionTime.isNotEmpty() && !Regex("(?:[01][0-9]|2[0-3]):[0-5][0-9]").matches(transactionTime)) {
                timeError="请填写有效的 HH:mm 时间";return@EditorFrame
            }
            val entity=TransactionEntity(entryId,type,cents,day.toEpochDay(),category,note,
                initial.source,initial.sourceText,
                createdAt=original?.createdAt?:System.currentTimeMillis(),
                customCategory=if(category in listOf("other", "other_income")) customCategory.trim() else "",
                transactionTime=transactionTime,transactionZone=if(transactionTime.isEmpty()) "" else transactionZone)
            onSave(entity) {
                if (keepAdding && original == null && parsed == null && draft == null) {
                    entryId = UUID.randomUUID().toString()
                    amount = ""
                    note = ""
                    amountError = null
                    transactionTime = ""
                    transactionZone = ""
                    timeError = null
                } else onClose()
            }
        }, fullPage = page) {
        draft?.prompts?.forEach { FieldError(it) }
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            listOf("expense" to "支出","income" to "收入").forEach { (value,label) ->
                LedgerChip(type==value,{type=value;category=campusCategories.first{it.type==value}.code},label={Text(label)},
                    leadingIcon={Icon(if(value=="expense")Icons.Outlined.NorthEast else Icons.Outlined.SouthWest,null,Modifier.size(17.dp))})
            }
        }
        if(raw.isNotEmpty()) Surface(color=MaterialTheme.colorScheme.surfaceVariant,shape=RoundedCornerShape(14.dp)) {
            Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(7.dp)) { Subtitle("录入原文");Text(raw,style=MaterialTheme.typography.bodyMedium) }
        }
        if(parsed!=null && parsed.amounts.size>1) {
            Subtitle("选择交易金额")
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) { parsed.amounts.forEach { candidate -> LedgerChip(amount==candidate,{amount=candidate;amountError=null},label={Text("¥$candidate")}) } }
        }
        OutlinedTextField(amount,{amount=it.take(12);amountError=null},Modifier.fillMaxWidth(),label={Text("金额（元）")},
            prefix={Text("¥ ")},textStyle=MaterialTheme.typography.headlineMedium.copy(fontSize=28.sp,lineHeight=36.sp),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),
            singleLine=true,isError=amountError!=null,supportingText=amountError?.let { message -> { Text(message) } },shape=RoundedCornerShape(14.dp))
        Text("选择类别",style=MaterialTheme.typography.titleMedium)
        val categories=campusCategories.filter{it.type==type}
        Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            categories.chunked(3).forEach { row -> Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                row.forEach { c ->
                    Surface(Modifier.weight(1f).clickable {category=c.code},shape=RoundedCornerShape(14.dp),
                        color=if(category==c.code)MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        border=if(category==c.code) BorderStroke(1.dp,MaterialTheme.colorScheme.primary) else null) {
                        Column(Modifier.padding(vertical=12.dp),horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(6.dp)) {
                            CategoryAvatar(c.code,selected=category==c.code)
                            Text(c.name,style=MaterialTheme.typography.bodyMedium,fontWeight=if(category==c.code)FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
                repeat(3-row.size){Spacer(Modifier.weight(1f))}
            } }
        }
        if(category in listOf("other", "other_income")) OutlinedTextField(customCategory,{customCategory=it.take(20)},
            Modifier.fillMaxWidth(),label={Text("具体分类（可选）")},singleLine=true,shape=RoundedCornerShape(14.dp))
        Text("这笔账发生在",style=MaterialTheme.typography.titleMedium)
        OutlinedTextField(date,{date=it.take(10);dateError=null},Modifier.fillMaxWidth(),label={Text("日期 YYYY-MM-DD")},singleLine=true,
            isError=dateError!=null,
            supportingText={if(dateError!=null)Text(dateError!!)},shape=RoundedCornerShape(14.dp),trailingIcon={IconButton({
                val current=runCatching{LocalDate.parse(date)}.getOrDefault(defaultDate)
                DatePickerDialog(context,{_,y,m,d->date=LocalDate.of(y,m+1,d).toString();dateError=null},current.year,current.monthValue-1,current.dayOfMonth).show()
            }){Icon(Icons.Outlined.CalendarToday,"选择日期")}})
        if(transactionTime.isEmpty()) TextButton({
            transactionTime=LocalTime.now().withSecond(0).withNano(0).toString()
            transactionZone=ZoneId.systemDefault().id
        }) {Text("添加具体时间（可选）")}
        else {
            OutlinedTextField(transactionTime,{transactionTime=it.take(5);timeError=null},Modifier.fillMaxWidth(),
                label={Text("具体时间 HH:mm")},singleLine=true,isError=timeError!=null,
                supportingText=timeError?.let { message -> { Text(message) } },shape=RoundedCornerShape(14.dp),
                trailingIcon={IconButton({
                    val current=runCatching {LocalTime.parse(transactionTime)}.getOrDefault(LocalTime.now())
                    TimePickerDialog(context,{_,h,m->transactionTime=String.format(java.util.Locale.ROOT,"%02d:%02d",h,m);timeError=null},current.hour,current.minute,true).show()
                }) {Icon(Icons.Outlined.Schedule,"选择交易时间")}})
            TextButton({transactionTime="";transactionZone="";timeError=null}) {Text("仅记录日期")}
        }
        if(parsed!=null && parsed.dates.size>1) FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) { parsed.dates.forEach { candidate -> LedgerChip(date==candidate,{date=candidate;dateError=null},label={Text(candidate)}) } }
        OutlinedTextField(note,{note=it.take(200)},Modifier.fillMaxWidth(),label={Text("备注")},minLines=2,
            supportingText={Text("${note.length}/200")},shape=RoundedCornerShape(14.dp))
        if(original?.sourceText?.isNotBlank()==true && raw.isBlank()) Panel { Subtitle("录入来源 · ${original.sourceType}");Text(original.sourceText,style=MaterialTheme.typography.bodyMedium) }
        if(original==null && draft==null && parsed==null) Row(Modifier.fillMaxWidth().clickable {keepAdding=!keepAdding},verticalAlignment=Alignment.CenterVertically) { Checkbox(keepAdding,{keepAdding=it});Text("保存后继续记下一笔",style=MaterialTheme.typography.bodyMedium) }
        else if(original!=null) TextButton({deleteConfirm=true},enabled=!busy,modifier=Modifier.fillMaxWidth()) {Icon(Icons.Outlined.DeleteOutline,null,Modifier.size(18.dp),tint=MaterialTheme.colorScheme.error);Spacer(Modifier.width(8.dp));Text("删除这笔账目",color=MaterialTheme.colorScheme.error)}
    }
}

@Composable fun BudgetEditor(month:YearMonth,current:Long,busy:Boolean,expense:Long,onSave:(Long)->Unit) {
    var value by rememberSaveable {mutableStateOf(if(current==0L)"" else current.money())}
    var error by rememberSaveable {mutableStateOf<String?>(null)}
    EditorFrame("", "", busy, "保存预算", {
        try { onSave(LedgerRules.parseMoney(value)) }
        catch (e: IllegalArgumentException) { error = e.message }
    }, fullPage = true) {
        val accent = LocalThemeColor.current
        Surface(shape = RoundedCornerShape(20.dp), color = Color.Transparent) {
            Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(accent.start, accent.end)))
                .padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("${month.year} 年 ${month.monthValue} 月", color = Color.White,
                    style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("本月支出", color = Color.White)
                        Money(expense, Modifier.fillMaxWidth(), size = 23, color = Color.White)
                    }
                    Column(Modifier.weight(1f)) {
                        val remaining = current - expense
                        Text(when {
                            current == 0L -> "未设置预算"
                            remaining < 0L -> "已超支"
                            remaining == 0L -> "预算已用完"
                            else -> "预算剩余"
                        }, color = Color.White)
                        if (current > 0L) Money(kotlin.math.abs(remaining), Modifier.fillMaxWidth(),
                            size = 23, color = Color.White)
                    }
                }
                if (current > 0L) LinearProgressIndicator(
                    progress = { (expense.toFloat() / current).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(), color = Color.White,
                    trackColor = Color.White.copy(alpha = .25f)
                )
            }
        }
        OutlinedTextField(value,{value=it.take(12);error=null},Modifier.fillMaxWidth(),label={Text("预算（元）")},prefix={Text("¥ ")},
            singleLine=true,textStyle=MaterialTheme.typography.headlineMedium.copy(fontSize=28.sp,lineHeight=36.sp),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),
            shape=RoundedCornerShape(14.dp),isError=error!=null,supportingText=error?.let { message -> { Text(message) } })
    }
}

@Composable
fun PaymentEditor(
    plan: PaymentPlan?,
    busy: Boolean,
    onReminderChange: (Boolean) -> Unit = {},
    onAction: (PlanAction) -> Unit = {},
    onRecord: () -> Unit = {},
    onSave: (PaymentPlan) -> Unit
) {
    val zone = plan?.let { ZoneId.of(it.zoneId) } ?: ZoneId.systemDefault()
    val initialDue = plan?.dueDate ?: LocalDate.now(zone)
    val initialReminder = plan?.let { Instant.ofEpochMilli(it.scheduledReminderAt).atZone(zone) }
    val defaultTime = LocalTime.of(9, 0)
    var name by rememberSaveable { mutableStateOf(plan?.name.orEmpty()) }
    var amount by rememberSaveable { mutableStateOf(plan?.amountCents?.money().orEmpty()) }
    var dueDate by rememberSaveable { mutableStateOf(initialDue.toString()) }
    var reminderOverride by rememberSaveable {
        mutableStateOf(initialReminder?.toLocalDate()?.takeIf { it != initialDue }?.toString())
    }
    val reminderDate = reminderOverride ?: dueDate
    val initialTime = initialReminder?.toLocalTime()?.withSecond(0)?.withNano(0) ?: defaultTime
    var reminderTime by rememberSaveable { mutableStateOf(initialTime.toString()) }
    var newPlanReminder by rememberSaveable { mutableStateOf(true) }
    val enabled = plan?.reminderEnabled ?: newPlanReminder
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmation by rememberSaveable { mutableStateOf<PlanAction?>(null) }
    val context = LocalContext.current

    confirmation?.let { action ->
        PlanActionDialog(action, { confirmation = null }) {
            confirmation = null
            onAction(action)
        }
    }

    val savePlan: () -> Unit = {
        try {
            require(name.isNotBlank()) { "请填写缴费计划名称" }
            val cents = LedgerRules.parseMoney(amount)
            val due = parsePlanDate(dueDate, "到期日期")
            val reminderDay = if (enabled) parsePlanDate(reminderDate, "提醒日期")
                else runCatching { parsePlanDate(reminderDate, "提醒日期") }.getOrDefault(due)
            val time = runCatching { LocalTime.parse(reminderTime) }.getOrNull()
            require(!enabled || time != null) { "请填写有效的提醒时间（HH:mm）" }
            val reminderAt = if (initialReminder != null && initialReminder.toLocalDate() == reminderDay && initialTime == time) {
                initialReminder.toInstant().toEpochMilli()
            } else reminderDay.atTime(time ?: defaultTime).atZone(zone).toInstant().toEpochMilli()
            val dueAt = plan?.dueAt?.takeIf { due == initialDue }
                ?: due.atStartOfDay(zone).toInstant().toEpochMilli()
            val existing = plan ?: PaymentPlan(name = name, amountCents = cents, dueAt = dueAt, zoneId = zone.id)
            onSave(existing.copy(name = name, amountCents = cents, dueAt = dueAt,
                reminderEnabled = enabled, reminderAt = reminderAt))
        } catch (failure: IllegalArgumentException) {
            error = failure.message
        }
    }
    EditorFrame(
        title = "",
        subtitle = "",
        busy = busy,
        action = if (plan == null) "添加计划" else null,
        onAction = savePlan
    ) {
        OutlinedTextField(
            name, { name = it.take(40); error = null }, Modifier.fillMaxWidth(),
            label = { Text("缴费计划名称") }, singleLine = true
        )
        OutlinedTextField(
            amount, { amount = it.take(12); error = null }, Modifier.fillMaxWidth(),
            label = { Text("金额（元）") }, prefix = { Text("¥ ") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
        )
        PlanDateField("到期日期", dueDate, initialDue) { dueDate = it; error = null }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(if (plan == null) "开启到期提醒" else "到期提醒", style = MaterialTheme.typography.titleMedium)
                if (plan != null && !enabled) Subtitle("已关闭")
            }
            Switch(enabled, {
                if (plan == null) newPlanReminder = it else onReminderChange(it)
                error = null
            }, enabled = !busy, modifier = Modifier.semantics {
                contentDescription = "开启到期提醒"
            })
        }
        if (enabled) {
            PlanDateField("提醒日期", reminderDate, initialDue) { reminderOverride = it; error = null }
            OutlinedTextField(
                reminderTime, { reminderTime = it.take(5); error = null }, Modifier.fillMaxWidth(),
                label = { Text("提醒时间 HH:mm") }, singleLine = true,
                trailingIcon = {
                    IconButton({
                        val time = runCatching { LocalTime.parse(reminderTime) }.getOrDefault(defaultTime)
                        TimePickerDialog(context, { _, hour, minute ->
                            reminderTime = LocalTime.of(hour, minute).toString()
                            error = null
                        }, time.hour, time.minute, true).show()
                    }) { Icon(Icons.Outlined.Schedule, "选择提醒时间") }
                }
            )
        }
        if (plan?.status == "paid") TextButton(onRecord, enabled = !busy) { Text("另记一笔") }
        FieldError(error)
        if (plan != null) {
            PaymentPlanActions(plan, busy, savePlan) { confirmation = it }
        }
    }
}

@Composable
private fun PaymentPlanActions(
    plan: PaymentPlan, busy: Boolean, onSave: () -> Unit, onAction: (PlanAction) -> Unit
) {
    val stateAction = if (plan.status == "pending") PlanAction.COMPLETE else PlanAction.RESTORE
    val primaryColors = ButtonDefaults.buttonColors(contentColor = Color.White)
    val secondaryColors = ButtonDefaults.outlinedButtonColors(
        containerColor = Color.White, contentColor = MaterialTheme.colorScheme.primary
    )
    val shape = RoundedCornerShape(14.dp)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val button = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        Button(onSave, button, enabled = !busy,
            shape = shape, colors = primaryColors) { Text("保存计划") }
        OutlinedButton({ onAction(stateAction) }, button,
            enabled = !busy, shape = shape, colors = secondaryColors) { Text(stateAction.label) }
        if (plan.status != "cancelled") {
            OutlinedButton({ onAction(PlanAction.CANCEL) }, button,
                enabled = !busy, shape = shape, colors = secondaryColors) { Text(PlanAction.CANCEL.label) }
        }
        Button({ onAction(PlanAction.DELETE) }, button,
            enabled = !busy, shape = shape, colors = primaryColors) { Text(PlanAction.DELETE.label) }
    }
}

private fun parsePlanDate(value: String, label: String): LocalDate {
    val date = runCatching { LocalDate.parse(value) }.getOrNull()
    require(date != null && date.year in 1900..2100) { "请填写有效的${label}（1900～2100 年）" }
    return date
}

@Composable
private fun PlanDateField(label: String, value: String, fallback: LocalDate, onChange: (String) -> Unit) {
    val context = LocalContext.current
    OutlinedTextField(
        value, { onChange(it.take(10)) }, Modifier.fillMaxWidth(),
        label = { Text(label) }, singleLine = true,
        trailingIcon = {
            IconButton({
                val date = runCatching { LocalDate.parse(value) }.getOrDefault(fallback)
                DatePickerDialog(context, { _, year, month, day ->
                    onChange(LocalDate.of(year, month + 1, day).toString())
                }, date.year, date.monthValue - 1, date.dayOfMonth).show()
            }) { Icon(Icons.Outlined.CalendarToday, "选择${label}") }
        }
    )
}

@Composable fun ReviewEditor(month:YearMonth,data:LedgerData,busy:Boolean,onSave:(ReviewEntity)->Unit,onDetails:(String?)->Unit) {
    val entries=data.monthEntries(month);val budget=data.budget(month);val totals=entries.totals()
    val signature=reviewSignature(entries,budget)
    val saved=data.reviews.firstOrNull{it.month==month.toString()}
    fun generate()=LedgerRules.review(month.toString(),LedgerRules.summarize(entries.map{it.toEntry()}),budget)
    var body by rememberSaveable {mutableStateOf(saved?.body?:generate())}
    var basis by rememberSaveable {mutableStateOf(saved?.statisticsSnapshot?:signature)}
    var generatedAt by rememberSaveable {mutableLongStateOf(saved?.generatedAt?:System.currentTimeMillis())}
    var confirm by remember {mutableStateOf(false)}
    if(confirm) AlertDialog(onDismissRequest={confirm=false},title={Text("按最新账目重新生成？")},text={Text("将替换当前草稿。")},
        confirmButton={TextButton({body=generate();basis=signature;generatedAt=System.currentTimeMillis();confirm=false}){Text("重新生成")}},dismissButton={TextButton({confirm=false}){Text("保留编辑")}})
    EditorFrame("","$month · 全月",busy,"保存回顾",{onSave(ReviewEntity(month.toString(),body,basis,generatedAt))}, fullPage = true) {
        Panel {
            SectionHeader("当前统计依据","查看明细"){onDetails(null)}
            Text("${totals.count} 笔账目",style=MaterialTheme.typography.titleMedium)
            Subtitle("收入 ¥${totals.income.money()} · 支出 ¥${totals.expense.money()}")
            Subtitle(if(budget==0L)"尚未设置月度预算" else "预算 ¥${budget.money()} · 剩余额度 ¥${(budget-totals.expense).money()}")
            entries.filter{it.type=="expense"}.groupBy{it.categoryCode}.forEach{(code,list)->TextButton({onDetails(code)},contentPadding=PaddingValues(0.dp)) {Text("${categoryName(code)} ¥${list.sumOf{it.amountCents}.money()}");Icon(Icons.Outlined.ChevronRight,null,Modifier.size(16.dp))}}
        }
        if(basis!=signature) FieldError("账目或预算已更新")
        OutlinedTextField(body,{body=it.take(10000)},Modifier.fillMaxWidth(),label={Text("回顾")},minLines=12,shape=RoundedCornerShape(14.dp),supportingText={Text("${body.length}/10000")})
        OutlinedButton({confirm=true},Modifier.fillMaxWidth(),enabled=!busy){Icon(Icons.Outlined.Refresh,null,Modifier.size(18.dp));Spacer(Modifier.width(8.dp));Text("按当前账目重新生成")}
    }
}
