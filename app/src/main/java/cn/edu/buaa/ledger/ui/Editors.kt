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
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
    onClose:()->Unit,onDelete:(String)->Unit,raw:String="",parsed:CampusParser.Result?=null,prefill:PaymentPlan?=null,draft:EntryDraft?=null,onDraftChange:(EntryDraft)->Unit={},page:Boolean=false,
    rememberManual:Boolean=false, quickCategory:String?=null, onEcho:(()->Unit)?=null, onMemory:(()->Unit)?=null) {
    val context = LocalContext.current
    val store = remember(context, rememberManual) { if (rememberManual) ManualDraftStore(context) else null }
    val initial = remember(original, defaultDate, raw, parsed, prefill, draft, quickCategory) {
        val base = EntryDrafts.create(original, defaultDate, raw, parsed, prefill, draft)
        store?.read() ?: (if (quickCategory != null) base.copy(category = quickCategory) else base)
    }
    var clearedId by rememberSaveable { mutableStateOf<String?>(null) }
    var baseline by rememberSaveable { mutableStateOf(initial) }
    var restored by rememberSaveable { mutableStateOf(store?.read() != null) }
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
    val form = initial.copy(
        id = entryId, amount = amount, date = date, type = type, category = category, note = note,
        customCategory = if (category in listOf("other", "other_income")) customCategory else "",
        transactionTime = transactionTime, transactionZone = transactionZone
    )
    SideEffect {
        if (store != null && clearedId != entryId) {
            if (restored || form.copy(id = baseline.id) != baseline) store.save(form) else store.clear()
        }
    }
    LaunchedEffect(form) {
        if (draft != null) onDraftChange(form.copy(customCategory = form.customCategory.trim()))
    }
    val amountFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var focusNextAmount by remember { mutableStateOf(false) }
    var templatesOpen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(focusNextAmount, busy) {
        if (focusNextAmount && !busy) {
            amountFocus.requestFocus()
            keyboard?.show()
            focusNextAmount = false
        }
    }
    var amountError by rememberSaveable { mutableStateOf<String?>(null) }
    var dateError by rememberSaveable { mutableStateOf<String?>(null) }
    var keepAdding by rememberSaveable { mutableStateOf(false) }
    var deleteConfirm by remember { mutableStateOf(false) }
    if(deleteConfirm && original!=null) AlertDialog(onDismissRequest={deleteConfirm=false},title={Text("删除这笔账目？")},text={Text("删除后无法撤销。")},
        confirmButton={TextButton({onDelete(original.id);deleteConfirm=false;onClose()}){Text("删除账目",color=MaterialTheme.colorScheme.error)}},dismissButton={TextButton({deleteConfirm=false}){Text("保留")}})
    EditorFrame(if(page) "" else if(original!=null)"编辑账目" else if(parsed!=null || draft!=null)"核对账目" else "记账",
        "",busy,
        if(keepAdding&&original==null&&parsed==null&&draft==null)"保存并继续" else "保存账目",onAction={
            val cents=try {LedgerRules.parseMoney(amount)} catch(e:IllegalArgumentException){amountError=e.message;focusNextAmount=true;return@EditorFrame}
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
                clearedId = entryId
                store?.clear()
                restored = false
                if (keepAdding && original == null && parsed == null && draft == null) {
                    entryId = UUID.randomUUID().toString()
                    amount = ""
                    note = ""
                    amountError = null
                    transactionTime = ""
                    transactionZone = ""
                    timeError = null
                    customCategory = ""
                    baseline = form.copy(id = entryId, amount = "", note = "", customCategory = "",
                        transactionTime = "", transactionZone = "")
                    focusNextAmount = true
                } else {
                    keyboard?.hide()
                    onClose()
                }
            }
        }, fullPage = page) {
        if (store != null && (restored || form.copy(id = baseline.id) != baseline)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Subtitle("未保存的账目会保留为草稿", Modifier.weight(1f))
                TextButton({
                    store.clear()
                    restored = false
                    clearedId = null
                    val empty = EntryDrafts.create(null, defaultDate)
                    entryId = empty.id
                    amount = empty.amount
                    date = empty.date
                    type = empty.type
                    category = quickCategory ?: empty.category
                    note = ""
                    customCategory = ""
                    transactionTime = ""
                    transactionZone = ""
                    amountError = null
                    dateError = null
                    timeError = null
                    baseline = empty.copy(category = category)
                }, enabled = !busy) { Text("放弃草稿") }
            }
        }
        if (draft != null) {
            RecognitionNotice(
                if (draft.source.startsWith("auto_")) "请核对自动采集账单" else "请核对账单",
                detail = if (draft.source.startsWith("auto_")) draft.prompts.joinToString("\n")
                    else "您选择的图片无法准确识别，请裁剪或重选".takeIf { draft.prompts.isNotEmpty() }
            )
        }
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
        OutlinedTextField(amount,{amount=it.take(12);amountError=null},Modifier.fillMaxWidth().focusRequester(amountFocus),label={Text("金额（元）")},
            prefix={Text("¥ ")},textStyle=MaterialTheme.typography.headlineMedium.copy(fontSize=28.sp,lineHeight=36.sp),keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Decimal),
            singleLine=true,isError=amountError!=null,supportingText=amountError?.let { message -> { Text(message) } },shape=RoundedCornerShape(14.dp))
        if (rememberManual && type == "expense") {
            TextButton({ templatesOpen = !templatesOpen }, enabled = !busy) {
                Text(if (templatesOpen) "收起常用模板" else "常用模板")
            }
            if (templatesOpen) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("食堂用餐" to "food", "地铁通勤" to "transport", "资料打印" to "study").forEach { (label, code) ->
                    AssistChip(
                        onClick = { category = code; if (note.isBlank()) note = label },
                        label = { Text(label) }, enabled = !busy
                    )
                }
            }
        }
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
        else if(original!=null) {
            if (original.type == "expense" && onEcho != null) OutlinedButton(onEcho, Modifier.fillMaxWidth(), enabled = !busy) { Text("过几天再问我 · 消费回声") }
            if (onMemory != null) OutlinedButton(onMemory, Modifier.fillMaxWidth(), enabled = !busy) { Text("收进校园记忆星图") }
            TextButton({deleteConfirm=true},enabled=!busy,modifier=Modifier.fillMaxWidth()) {Icon(Icons.Outlined.DeleteOutline,null,Modifier.size(18.dp),tint=MaterialTheme.colorScheme.error);Spacer(Modifier.width(8.dp));Text("删除这笔账目",color=MaterialTheme.colorScheme.error)}
        }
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
        val today = rememberDeviceDate()
        budgetPace(month, current, expense, today)?.let { pace ->
            Panel {
                Text("未来 ${pace.horizonDays} 天预算参考", style = MaterialTheme.typography.titleMedium)
                Money(pace.horizonCents, Modifier.fillMaxWidth(), size = 24)
                Subtitle("剩余预算按本月剩余 ${pace.remainingDays} 天均分（含今天）")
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
    val context = LocalContext.current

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
        action = if (plan == null) "添加计划" else "保存计划",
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
        FieldError(error)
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
