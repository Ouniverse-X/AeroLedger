package cn.edu.buaa.ledger.ui.components

import android.graphics.Paint
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import cn.edu.buaa.ledger.data.*
import cn.edu.buaa.ledger.domain.*
import java.time.YearMonth
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.*

@Composable fun CategoryDonut(entries: List<TransactionEntity>, type: String, onDetails: (String) -> Unit) {
    val label = if (type == "income") "收入" else "支出"
    val groups = entries.filter { it.type == type }.groupBy { it.categoryCode }
        .mapValues { (_,v) -> v.sumOf { it.amountCents } }.toList().sortedByDescending { it.second }
    val total = groups.sumOf { it.second }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(groups) { if(groups.none { it.first==selected }) selected=null }
    val motion = remember { Animatable(0f) }
    LaunchedEffect(groups) { motion.snapTo(0f); motion.animateTo(1f,tween(350)) }
    val track = MaterialTheme.colorScheme.outlineVariant
    Panel {
        Text("${label}构成", style = MaterialTheme.typography.titleLarge)
        Box(Modifier.fillMaxWidth().height(230.dp), contentAlignment=Alignment.Center) {
            Canvas(Modifier.size(225.dp).semantics {
                contentDescription="${label}分类图，合计 ${total.money()} 元。"+groups.joinToString { "${categoryName(it.first)} ${it.second.money()} 元" }
            }.pointerInput(groups) {
                detectTapGestures { point ->
                    val x=point.x-size.width/2f; val y=point.y-size.height/2f
                    val radius=sqrt(x*x+y*y)
                    if(radius<size.width*.29f || radius>size.width*.49f) { selected=null; return@detectTapGestures }
                    val angle=((atan2(y,x)*180/PI+450)%360).toFloat()
                    var cursor=0f
                    for((code,value) in groups) {
                        cursor += value*360f/total
                        if(angle<cursor) { selected=if(selected==code) null else code; break }
                    }
                }
            }) {
                val stroke=25.dp.toPx(); val inset=stroke/2+10.dp.toPx()
                val bounds=Size(size.width-inset*2,size.height-inset*2)
                drawArc(track,-90f,360f,false,Offset(inset,inset),bounds,style=Stroke(stroke))
                var start=-90f
                groups.forEach { (code,value) ->
                    val sweep=value*360f/total
                    val color=categoryColor(code).copy(alpha=if(selected==null || selected==code) 1f else .25f)
                    drawArc(color,start, maxOf(.1f,sweep-1.5f)*motion.value,false,Offset(inset,inset),bounds,
                        style=Stroke(if(selected==code) stroke+4.dp.toPx() else stroke))
                    start+=sweep
                }
            }
            Column(horizontalAlignment=Alignment.CenterHorizontally,modifier=Modifier.width(160.dp)) {
                Subtitle(selected?.let(::categoryName) ?: "${label}合计")
                Spacer(Modifier.height(7.dp))
                Money(groups.firstOrNull { it.first==selected }?.second ?: total, size=27)
                groups.firstOrNull { it.first == selected }?.let { (_, value) ->
                    Spacer(Modifier.height(4.dp))
                    Subtitle("%.1f%%".format(Locale.CHINA, value * 100.0 / total))
                }
            }
        }
        if (total == 0L) Subtitle("暂无$label")
        groups.forEach { (code,value) ->
            Surface(Modifier.fillMaxWidth().clickable { selected=if(selected==code) null else code },
                color=if(selected==code) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,shape=RoundedCornerShape(12.dp)) {
                Column(Modifier.padding(horizontal=10.dp,vertical=9.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        Canvas(Modifier.size(9.dp)) { drawCircle(categoryColor(code)) }
                        Text(categoryName(code),modifier=Modifier.weight(1f),style=MaterialTheme.typography.bodyLarge)
                        Text("¥${value.money()}",fontWeight=FontWeight.SemiBold,style=MaterialTheme.typography.bodyMedium)
                        Text("%.1f%%".format(Locale.CHINA,value*100.0/total),modifier=Modifier.width(52.dp),style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    LinearProgressIndicator(progress={value.toFloat()/total},modifier=Modifier.fillMaxWidth().height(4.dp),
                        color=categoryColor(code),trackColor=MaterialTheme.colorScheme.surfaceVariant)
                }
            }
        }
        selected?.let { code -> OutlinedButton({onDetails(code)},modifier=Modifier.fillMaxWidth()) { Text("查看${categoryName(code)}明细") } }
    }
}

@Composable
fun MonthlyTrend(
    entries: List<TransactionEntity>,
    start: YearMonth,
    end: YearMonth,
    type: String?,
    onDetails: (YearMonth) -> Unit
) {
    val months = remember(start, end) {
        List(ChronoUnit.MONTHS.between(start, end).toInt() + 1) { start.plusMonths(it.toLong()) }
    }
    val values = remember(entries, months) {
        val byMonth = entries.groupBy { YearMonth.from(LocalDate.ofEpochDay(it.dateEpochDay)) }
        months.map { byMonth[it].orEmpty().totals() }
    }
    fun value(totals: Totals) = if (type == "income") totals.income else totals.expense
    val maxValue = remember(values, type) {
        values.maxOf { if (type == null) maxOf(it.income, it.expense) else value(it) }.coerceAtLeast(100L)
    }
    val magnitude = 10.0.pow(floor(log10(maxValue.toDouble())))
    val ceiling = ceil(maxValue / magnitude) * magnitude
    var selected by rememberSaveable(start.toString(), end.toString()) { mutableIntStateOf(months.lastIndex) }
    val scroll = key(start, end) {
        rememberLazyListState(initialFirstVisibleItemIndex = (months.size - 5).coerceAtLeast(0))
    }
    val grid = MaterialTheme.colorScheme.outlineVariant
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    val expense = MaterialTheme.colorScheme.primary
    val income = MaterialTheme.colorScheme.secondary
    val highlight = MaterialTheme.colorScheme.primaryContainer
    val line = if (type == "income") income else expense
    Panel {
        Text("月度收支趋势", style = MaterialTheme.typography.titleLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            if (type != "income") ChartLegend("支出", expense)
            if (type != "expense") ChartLegend("收入", income)
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val axisWidth = 46.dp
            val cellWidth = ((maxWidth - axisWidth) / months.size).coerceAtLeast(56.dp)
            Row {
                Canvas(Modifier.width(axisWidth).height(184.dp)) {
                    val top = 12.dp.toPx()
                    val bottom = size.height - 12.dp.toPx()
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = ink.toArgb()
                        textSize = 10.sp.toPx()
                    }
                    for (tick in 0..3) {
                        val amount = ceiling * tick / 300
                        val label = when {
                            amount >= 10000 -> "%.1f 万".format(Locale.ROOT, amount / 10000)
                            amount >= 1000 -> "%.1f 千".format(Locale.ROOT, amount / 1000)
                            amount == floor(amount) -> amount.toLong().toString()
                            else -> "%.2f".format(Locale.ROOT, amount)
                        }
                        val y = bottom - (bottom - top) * tick / 3
                        drawContext.canvas.nativeCanvas.drawText(label, 0f, y + 3.dp.toPx(), paint)
                    }
                }
                LazyRow(state = scroll, modifier = Modifier.weight(1f)) {
                    itemsIndexed(months, key = { _, month -> month.toString() }) { index, month ->
                        val totals = values[index]
                        Column(
                            Modifier.width(cellWidth).selectable(
                                selected = index == selected,
                                onClick = { selected = index },
                                role = Role.Button
                            ).semantics {
                                contentDescription = when (type) {
                                    "income" -> "$month 收入 ${totals.income.money()} 元"
                                    "expense" -> "$month 支出 ${totals.expense.money()} 元"
                                    else -> "$month 支出 ${totals.expense.money()} 元，收入 ${totals.income.money()} 元"
                                }
                            },
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Canvas(Modifier.fillMaxWidth().height(184.dp)) {
                                val top = 12.dp.toPx()
                                val bottom = size.height - 12.dp.toPx()
                                fun y(amount: Long) = bottom - (amount / ceiling * (bottom - top)).toFloat()
                                if (index == selected) {
                                    drawRect(highlight.copy(alpha = .45f), Offset(0f, top),
                                        Size(size.width, bottom - top))
                                }
                                for (tick in 0..3) {
                                    val level = bottom - (bottom - top) * tick / 3
                                    drawLine(grid, Offset(0f, level), Offset(size.width, level))
                                }
                                val center = size.width / 2
                                if (type == null) {
                                    val width = size.width * .21f
                                    val expenseTop = y(totals.expense)
                                    drawRect(expense, Offset(center - width - 2.dp.toPx(), expenseTop), Size(width, bottom - expenseTop))
                                    val incomeTop = y(totals.income)
                                    drawRect(income, Offset(center + 2.dp.toPx(), incomeTop), Size(width, bottom - incomeTop))
                                } else {
                                    val point = Offset(center, y(value(totals)))
                                    values.getOrNull(index - 1)?.let { previous ->
                                        drawLine(line, Offset(0f, (point.y + y(value(previous))) / 2), point, 2.dp.toPx())
                                    }
                                    values.getOrNull(index + 1)?.let { next ->
                                        drawLine(line, point, Offset(size.width, (point.y + y(value(next))) / 2), 2.dp.toPx())
                                    }
                                    drawCircle(line, (if (index == selected) 4 else 3).dp.toPx(), point)
                                }
                            }
                            Text(month.toString().let { if (start.year != end.year) it.takeLast(5) else "${month.monthValue} 月" },
                                style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text("${months[selected].year} 年 ${months[selected].monthValue} 月",
                style = MaterialTheme.typography.titleMedium)
            TextButton({ onDetails(months[selected]) }) { Text("查看明细") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (type != "income") Column(Modifier.weight(1f)) {
                Subtitle("支出")
                Money(values[selected].expense, size = 20, color = expense)
            }
            if (type != "expense") Column(Modifier.weight(1f)) {
                Subtitle("收入")
                Money(values[selected].income, size = 20, color = income)
            }
        }
    }
}

@Composable private fun ChartLegend(label: String, color: Color) {
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.size(8.dp)) { drawCircle(color) }
        Text(label,style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
