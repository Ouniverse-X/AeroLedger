package cn.edu.buaa.ledger.lab

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import cn.edu.buaa.ledger.ui.components.categoryName
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

val LabNavy = Color(0xFF101D35)
val LabBlue = Color(0xFF3F6CDA)
val LabTeal = Color(0xFF11837F)
val LabGold = Color(0xFF9B732F)
val LabRose = Color(0xFFB14F73)

@Composable fun labChipColors() = FilterChipDefaults.filterChipColors(
    containerColor = Color.Transparent,
    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
    selectedContainerColor = LabBlue.copy(alpha = .16f),
    selectedLabelColor = MaterialTheme.colorScheme.onSurface)

@Composable fun labNow(): Long {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) { now = System.currentTimeMillis(); delay(15000) }
        }
    }
    return now
}

@Composable fun LabPage(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp), content = content)
}
@Composable fun LabHero(kicker: String, title: String, subtitle: String, accent: Color = LabBlue,
    content: @Composable ColumnScope.() -> Unit = {}) {
    Surface(shape = RoundedCornerShape(26.dp), color = LabNavy, contentColor = Color.White) {
        Column(Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(LabNavy, accent.copy(alpha = .26f))))
            .padding(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(kicker, color = Color(0xFFBDD2FA), style = MaterialTheme.typography.labelMedium, letterSpacing = 2.sp)
            Text(title, fontSize = 27.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold)
            Text(subtitle, color = Color(0xFFD4DDED), fontSize = 13.sp, lineHeight = 21.sp)
            content()
        }
    }
}
@Composable fun LabCard(title: String = "", subtitle: String = "", accent: Color = LabBlue,
    modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit = {}) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(21.dp),
        color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, accent.copy(alpha = .13f))) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (title.isNotBlank()) Text(title, style = MaterialTheme.typography.titleMedium)
            if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            content()
        }
    }
}
@Composable fun LabPill(text: String, accent: Color = LabBlue) {
    val foreground = LocalContentColor.current
    Surface(color = accent.copy(alpha = .12f), shape = RoundedCornerShape(30.dp)) {
        Text(text, Modifier.padding(horizontal = 10.dp, vertical = 5.dp), color = foreground,
            style = MaterialTheme.typography.labelSmall)
    }
}
@Composable fun LabMoney(cents: Long, color: Color = MaterialTheme.colorScheme.primary, size: Int = 27) {
    Text("¥ ${LabRules.money(cents)}", color = color, fontSize = size.sp, fontWeight = FontWeight.Bold)
}
@Composable fun LabSection(title: String, trailing: String = "") {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        if (trailing.isNotBlank()) Text(trailing, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
@Composable fun LabEmpty(title: String, detail: String) { LabCard(title, detail) }
@Composable fun LabInput(value: String, onChange: (String) -> Unit, label: String, lines: Int = 1) {
    OutlinedTextField(value, onChange, Modifier.fillMaxWidth(), label = { Text(label) },
        singleLine = lines == 1, minLines = lines, shape = RoundedCornerShape(15.dp))
}
fun labTime(value: Long): String = DateTimeFormatter.ofPattern("MM 月 dd 日 HH:mm")
    .format(Instant.ofEpochMilli(value).atZone(ZoneId.systemDefault()))

@Composable fun LabEntryPicker(entries: List<LabEntry>, selected: Set<String> = emptySet(), single: Boolean = false,
    onConfirm: (Set<String>) -> Unit, onDismiss: () -> Unit) {
    var picked by rememberSaveable(stateSaver = androidx.compose.runtime.saveable.Saver<Set<String>, ArrayList<String>>(
        save = { ArrayList(it) }, restore = { it.toSet() })) { mutableStateOf(selected) }
    var search by rememberSaveable { mutableStateOf("") }
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (single) "选择一笔支出" else "关联校园账目") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LabInput(search, { search = it.take(80) }, "搜索备注或类别")
            val visible = entries.filter { search.isBlank() || it.note.contains(search) || categoryName(it.category).contains(search) }
            if (visible.isEmpty()) Text("没有可选账目 先记下校园日常")
            LazyColumn(Modifier.heightIn(max = 360.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items(visible, key = { it.id }) { e ->
                    Row(Modifier.fillMaxWidth().clickable {
                        picked = if (single) setOf(e.id) else if (e.id in picked) picked - e.id else picked + e.id
                    }.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(e.id in picked, null)
                        Column(Modifier.weight(1f)) {
                            Text(e.note.ifBlank { categoryName(e.category) }, style = MaterialTheme.typography.bodyMedium, maxLines = 2)
                            Text("${e.date} · ${if(e.type == "income") "+" else "−"}¥${LabRules.money(e.amountCents)}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        } }, confirmButton = { TextButton({ onConfirm(picked) }, enabled = picked.isNotEmpty()) { Text("确认选择（${picked.size}）") } },
        dismissButton = { TextButton(onDismiss) { Text("取消") } })
}
@Composable fun LabLinkedEntries(ids: List<String>, entries: List<LabEntry>, onOpen: (LabEntry) -> Unit) {
    ids.forEach { id ->
        val entry = entries.firstOrNull { it.id == id }
        if (entry == null) Text("原账目已删除（${id.take(10)}…）", style = MaterialTheme.typography.bodySmall)
        else TextButton({ onOpen(entry) }, Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(entry.note.ifBlank { categoryName(entry.category) }, style = MaterialTheme.typography.bodyMedium)
                    Text(entry.date.toString(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("${if (entry.type == "income") "+" else "−"}¥ ${LabRules.money(entry.amountCents)}",
                    style = MaterialTheme.typography.bodyMedium, color = if (entry.type == "income") LabTeal else LabRose)
            }
        }
    }
}
