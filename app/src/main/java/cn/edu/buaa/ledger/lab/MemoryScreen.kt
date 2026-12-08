package cn.edu.buaa.ledger.lab

import android.graphics.Paint
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.edu.buaa.ledger.ui.components.categoryColor
import cn.edu.buaa.ledger.ui.components.categoryName
import java.time.LocalDate
import java.time.YearMonth
import kotlin.random.Random

private data class DatedMemory(val memory: LabMemory, val date: LocalDate)
private data class MemoryStar(val memory: LabMemory, val position: Offset)

@Composable
fun MemoryScreen(state: LabSnapshot, actions: LabActions, initialEntryId: String? = null) {
    val events = remember(state.memories) {
        state.memories.mapNotNull { memory ->
            runCatching { DatedMemory(memory, LocalDate.parse(memory.date)) }.getOrNull()
        }.sortedWith(compareByDescending<DatedMemory> { it.date }.thenBy { it.memory.id })
    }
    val monthsByYear = remember(events) {
        events.map { YearMonth.from(it.date) }.distinct().groupBy { it.year }
    }
    val recentStart = YearMonth.from(state.today).minusMonths(5).atDay(1)
    var period by rememberSaveable(state.dataset) { mutableStateOf("") }
    var choosingPeriod by rememberSaveable(state.dataset) { mutableStateOf(false) }
    var openedId by rememberSaveable(state.dataset) { mutableStateOf<String?>(null) }
    var deletingId by rememberSaveable(state.dataset) { mutableStateOf<String?>(null) }
    var editing by rememberSaveable(state.dataset) { mutableStateOf<LabMemory?>(null) }
    var initialConsumed by rememberSaveable(state.dataset, initialEntryId) { mutableStateOf(false) }
    val initialEntry = state.entries.firstOrNull { it.id == initialEntryId }
    LaunchedEffect(state.dataset, initialEntryId, initialEntry) {
        if (!initialConsumed && initialEntry != null) {
            editing = LabMemory(dataset = state.dataset, date = initialEntry.date.toString(),
                title = "", category = initialEntry.category, entryIds = initialEntry.id)
            initialConsumed = true
        }
    }

    val selectedMonth = period.takeIf { it.length == 7 }?.let(YearMonth::parse)
    val selectedYear = period.toIntOrNull()
    val periodLabel = when {
        selectedMonth != null -> "${selectedMonth.year} 年 ${selectedMonth.monthValue} 月"
        selectedYear != null -> "${selectedYear} 年"
        else -> "最近 6 个月"
    }
    val visible = events.filter { event ->
        when {
            selectedMonth != null -> YearMonth.from(event.date) == selectedMonth
            selectedYear != null -> event.date.year == selectedYear
            else -> event.date in recentStart..state.today
        }
    }

    editing?.let { draft ->
        MemoryEditor(draft, state.entries, state.memories.any { it.id == draft.id }, onSave = { memory, date ->
            actions.saveMemory(memory)
            period = when {
                selectedMonth != null || date !in recentStart..state.today && selectedYear == null -> YearMonth.from(date).toString()
                selectedYear != null -> date.year.toString()
                else -> period
            }
            editing = null
        }, onDismiss = { editing = null })
    }
    state.memories.firstOrNull { it.id == openedId }?.let { memory ->
        MemoryDetail(memory, state.entries, state.echoes, onOpenEntry = {
            openedId = null
            actions.openEntry(it)
        }, onEcho = { actions.markEcho(it, 3) }, onEdit = {
            editing = memory
            openedId = null
        }, onDelete = { deletingId = memory.id }, onDismiss = { openedId = null })
    }
    state.memories.firstOrNull { it.id == deletingId }?.let { memory ->
        AlertDialog(
            onDismissRequest = { deletingId = null },
            title = { Text("删除这颗记忆？") },
            text = { Text("星图将移除「${memory.title}」 关联账目仍可在账本中查看") },
            confirmButton = {
                TextButton({
                    actions.deleteMemory(memory)
                    openedId = null
                    deletingId = null
                }) { Text("确认删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton({ deletingId = null }) { Text("取消") } }
        )
    }

    LabPage {
        LabHero("按日期收藏校园日常", "校园记忆星图", "把日常连成星座\n点亮那些想记住的瞬间", LabTeal) {
            if (visible.isEmpty()) {
                Text("这个时段还没有记忆", color = Color(0xFFCFE4EF), style = MaterialTheme.typography.bodySmall)
            } else {
                MemorySky(visible.map { it.memory }) { openedId = it.id }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(periodLabel, color = Color(0xFFCFE4EF),
                    style = MaterialTheme.typography.labelMedium)
                Text("${visible.size} 颗记忆", color = Color(0xFFCFE4EF), style = MaterialTheme.typography.labelMedium)
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button({
                editing = LabMemory(dataset = state.dataset, date = state.today.toString(), title = "")
            }, Modifier.weight(1f), enabled = state.entries.isNotEmpty()) { Text("添加记忆") }
            Box(Modifier.weight(1f)) {
                OutlinedButton({ choosingPeriod = true }, Modifier.fillMaxWidth()) {
                    Text("$periodLabel  ▾")
                }
                DropdownMenu(choosingPeriod, { choosingPeriod = false }, Modifier.heightIn(max = 300.dp)) {
                    DropdownMenuItem(text = { Text("最近 6 个月") }, onClick = {
                        period = ""
                        choosingPeriod = false
                    })
                    monthsByYear.forEach { (year, months) ->
                        HorizontalDivider()
                        DropdownMenuItem(text = { Text("${year} 年全年") }, onClick = {
                            period = year.toString()
                            choosingPeriod = false
                        })
                        months.forEach { month ->
                            DropdownMenuItem(text = { Text("${month.year} 年 ${month.monthValue} 月") }, onClick = {
                                period = month.toString()
                                choosingPeriod = false
                            })
                        }
                    }
                }
            }
        }

        if (visible.isEmpty()) {
            when {
                state.entries.isEmpty() -> LabEmpty("第一颗星 来自一笔日常", "记下一笔收支 再选择它来创建记忆")
                events.isEmpty() -> LabEmpty("还没有收藏的记忆", "起个名字 选择当天相关的账目 再留下一句想记住的话")
                else -> LabEmpty("没有这个时段的记忆", "切换月份或年份可以查看其他事件")
            }
        }

        visible.groupBy { YearMonth.from(it.date) }.forEach { (month, group) ->
            LabSection("${month.year} 年 ${month.monthValue} 月", "${group.size} 件")
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                group.forEach { event ->
                    MemoryEventRow(event) { openedId = event.memory.id }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
private fun MemorySky(memories: List<LabMemory>, onOpen: (LabMemory) -> Unit) {
    val stars = remember(memories) {
        memories.asReversed().mapIndexed { index, memory ->
            val (x, y) = LabRules.starPosition(memory.id, index, memories.size)
            MemoryStar(memory, Offset(x, y))
        }
    }
    val dust = remember {
        val random = Random(56)
        List(54) { Offset(random.nextFloat(), random.nextFloat()) }
    }
    val openStar by rememberUpdatedState(onOpen)
    val height = (160 + stars.size.coerceAtMost(10) * 22).coerceAtLeast(218)
    Canvas(Modifier.fillMaxWidth().height(height.dp).clip(RoundedCornerShape(16.dp))
        .semantics { contentDescription = "记忆星图 共 ${stars.size} 个事件\n也可从下方日期列表打开事件" }
        .pointerInput(stars) {
            detectTapGestures { touch ->
                val closest = stars.minByOrNull { star ->
                    val center = Offset(star.position.x * size.width, star.position.y * size.height)
                    (center - touch).getDistance()
                }
                if (closest != null) {
                    val center = Offset(closest.position.x * size.width, closest.position.y * size.height)
                    if ((center - touch).getDistance() <= 24.dp.toPx()) openStar(closest.memory)
                }
            }
        }) {
        drawRect(Brush.radialGradient(listOf(Color(0xFF194050), Color(0xFF101D35), Color(0xFF0C172D)),
            center = Offset(size.width * .30f, size.height * .38f), radius = size.width.coerceAtLeast(1f)))
        dust.forEachIndexed { index, position ->
            drawCircle(Color(0xFFA6C4E2).copy(alpha = .13f + .04f * (index % 5)),
                radius = if (index % 9 == 0) 1.2.dp.toPx() else .55.dp.toPx(),
                center = Offset(position.x * size.width, position.y * size.height))
        }
        val centers = stars.map { Offset(it.position.x * size.width, it.position.y * size.height) }
        centers.zipWithNext().forEach { (first, second) ->
            drawLine(Color(0xFF84BCD6).copy(alpha = .38f), first, second, strokeWidth = .8.dp.toPx())
        }
        val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.rgb(221, 237, 245)
            textSize = 11.sp.toPx()
        }
        val starRadius = if (stars.size > 16) 2.8.dp.toPx() else 3.6.dp.toPx()
        stars.forEachIndexed { index, star ->
            val center = centers[index]
            val tint = categoryColor(star.memory.category)
            val haloRadius = 15.dp.toPx()
            drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = .52f), tint.copy(alpha = 0f)),
                center, haloRadius), haloRadius, center)
            val ray = 8.dp.toPx()
            drawLine(tint.copy(alpha = .62f), center - Offset(ray, 0f), center + Offset(ray, 0f), .9.dp.toPx(), StrokeCap.Round)
            drawLine(tint.copy(alpha = .62f), center - Offset(0f, ray), center + Offset(0f, ray), .9.dp.toPx(), StrokeCap.Round)
            drawCircle(tint, starRadius, center)
            drawCircle(Color.White, starRadius / 2, center)
            if (stars.size <= 10) {
                val gutter = 12.dp.toPx()
                val toRight = center.x < size.width / 2
                val available = (if (toRight) size.width - center.x else center.x) - 2 * gutter
                val text = TextUtils.ellipsize(star.memory.title, labelPaint, available.coerceAtLeast(0f),
                    TextUtils.TruncateAt.END).toString()
                val x = if (toRight) center.x + gutter else center.x - gutter - labelPaint.measureText(text)
                val y = center.y - (labelPaint.ascent() + labelPaint.descent()) / 2f
                drawContext.canvas.nativeCanvas.drawText(text, x, y, labelPaint)
            }
        }
    }
}

@Composable
private fun MemoryEventRow(event: DatedMemory, onClick: () -> Unit) {
    val tint = categoryColor(event.memory.category)
    Surface(onClick, Modifier.fillMaxWidth(), shape = RoundedCornerShape(17.dp),
        color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, tint.copy(alpha = .20f))) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(shape = CircleShape, color = tint.copy(alpha = .16f), modifier = Modifier.size(34.dp)) {
                Box(contentAlignment = Alignment.Center) { Text("✦", color = tint, fontSize = 20.sp) }
            }
            Column(Modifier.weight(1f)) {
                Text(event.memory.title, style = MaterialTheme.typography.titleSmall,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text("${event.date.dayOfMonth} 日 · ${categoryName(event.memory.category)}",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("›", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun MemoryEditor(
    draft: LabMemory,
    entries: List<LabEntry>,
    isExisting: Boolean,
    onSave: (LabMemory, LocalDate) -> Unit,
    onDismiss: () -> Unit
) {
    var title by rememberSaveable(draft.id) { mutableStateOf(draft.title) }
    var dateText by rememberSaveable(draft.id) { mutableStateOf(draft.date) }
    var note by rememberSaveable(draft.id) { mutableStateOf(draft.note) }
    var encodedIds by rememberSaveable(draft.id) { mutableStateOf(draft.entryIds) }
    var picking by rememberSaveable(draft.id) { mutableStateOf(false) }
    var error by rememberSaveable(draft.id) { mutableStateOf<String?>(null) }
    val originalIds = LabRules.ids(draft.entryIds)
    val linkedIds = LabRules.ids(encodedIds)
    val byId = remember(entries) { entries.associateBy { it.id } }
    val linked = linkedIds.mapNotNull(byId::get)
    val missingIds = linkedIds.filterNot(byId::containsKey)
    val preservedMissingIds = if (isExisting) missingIds.filter { it in originalIds } else emptyList()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isExisting) "编辑记忆" else "添加一颗记忆") },
        text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LabInput(title, { title = it.take(40); error = null }, "事件名称")
                LabInput(dateText, { dateText = it.take(10); error = null }, "日期（YYYY-MM-DD）")
                LabInput(note, { note = it.take(300) }, "想记住的话（选填）", 2)
                OutlinedButton({ picking = true }, Modifier.fillMaxWidth(), enabled = entries.isNotEmpty()) {
                    Text(if (linked.isEmpty()) "选择关联账目" else "编辑关联账目（${linked.size} 笔）")
                }
                linked.forEach { entry ->
                    Text("${entry.date} · ${entry.note.ifBlank { categoryName(entry.category) }}",
                        style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                if (missingIds.isNotEmpty()) {
                    Text("有 ${missingIds.size} 笔关联账目已经删除", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error)
                    if (linked.isNotEmpty()) {
                        TextButton({
                            encodedIds = linked.joinToString("|") { it.id }
                            error = null
                        }) { Text("移除失效关联") }
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            }
        },
        confirmButton = {
            TextButton({
                val date = runCatching { LocalDate.parse(dateText.trim()) }.getOrNull()
                error = when {
                    title.isBlank() -> "请填写事件名称"
                    date == null || date.year !in 1900..2100 -> "请输入有效日期（1900～2100 年 YYYY-MM-DD）"
                    missingIds.size != preservedMissingIds.size -> "部分新关联的账目已经删除 请重新选择"
                    linkedIds.isEmpty() -> "请至少选择一笔相关账目"
                    else -> null
                }
                if (error == null && date != null) {
                    val category = if (linkedIds.toSet() == originalIds.toSet()) draft.category
                        else linked.firstOrNull()?.category ?: draft.category
                    onSave(draft.copy(title = title.trim(), date = date.toString(), note = note.trim(),
                        category = category, entryIds = linkedIds.joinToString("|")), date)
                }
            }) { Text("保存记忆") }
        },
        dismissButton = { TextButton(onDismiss) { Text("取消") } }
    )
    if (picking) {
        LabEntryPicker(entries, linked.map { it.id }.toSet(), onConfirm = {
            encodedIds = (it + preservedMissingIds).joinToString("|")
            error = null
            picking = false
        }, onDismiss = { picking = false })
    }
}

@Composable
private fun MemoryDetail(
    memory: LabMemory,
    entries: List<LabEntry>,
    echoes: List<LabEcho>,
    onOpenEntry: (LabEntry) -> Unit,
    onEcho: (LabEntry) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    val byId = remember(entries) { entries.associateBy { it.id } }
    val ids = LabRules.ids(memory.entryIds)
    val linked = ids.mapNotNull(byId::get)
    val expenses = linked.filter { it.type == "expense" }
    val incomes = linked.filter { it.type == "income" }
    val missing = ids.filterNot(byId::containsKey)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(memory.title) },
        text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${memory.date} · ${categoryName(memory.category)}", style = MaterialTheme.typography.labelMedium)
                if (memory.note.isNotBlank()) Text(memory.note, style = MaterialTheme.typography.bodyMedium)

                LabCard("支出合计", accent = LabBlue) {
                    LabMoney(expenses.sumOf { it.amountCents }, size = 22)
                    if (expenses.isEmpty()) Text("没有关联支出", style = MaterialTheme.typography.bodySmall)
                    expenses.forEach { entry ->
                        LabLinkedEntries(listOf(entry.id), listOf(entry), onOpenEntry)
                        if (echoes.any { it.entryId == entry.id }) {
                            LabPill("已标记消费回声", LabRose)
                        } else {
                            TextButton({ onEcho(entry) }) { Text("3 天后回访这笔支出") }
                        }
                    }
                }

                LabCard("收入合计", accent = LabTeal) {
                    LabMoney(incomes.sumOf { it.amountCents }, size = 22)
                    if (incomes.isEmpty()) Text("没有关联收入", style = MaterialTheme.typography.bodySmall)
                    LabLinkedEntries(incomes.map { it.id }, incomes, onOpenEntry)
                }

                if (missing.isNotEmpty()) {
                    LabCard("已删除的关联账目", "合计金额来自当前仍可查看的账目", LabRose) {
                        LabLinkedEntries(missing, emptyList(), onOpenEntry)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onEdit) { Text("编辑事件") }
                    TextButton(onDelete) { Text("删除事件", color = MaterialTheme.colorScheme.error) }
                }
            }
        },
        confirmButton = { TextButton(onDismiss) { Text("关闭") } }
    )
}
