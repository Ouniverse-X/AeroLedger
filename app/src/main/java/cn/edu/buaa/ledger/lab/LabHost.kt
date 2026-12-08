package cn.edu.buaa.ledger.lab

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Build
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.room.withTransaction
import cn.edu.buaa.ledger.data.*
import cn.edu.buaa.ledger.domain.*
import cn.edu.buaa.ledger.ui.EntryEditor
import cn.edu.buaa.ledger.ui.ReviewStoryScreen
import cn.edu.buaa.ledger.ui.rememberDeviceDate
import java.time.*

@Composable fun LabHost(initialPage: String = "hub", initialEntryId: String? = null, initialDataset: String? = null, onEntry: (TransactionEntity) -> Unit,
    onImmersive: (Boolean) -> Unit = {}) {
    val model: LabViewModel = viewModel()
    val storedState by model.state.collectAsStateWithLifecycle()
    val state = storedState.copy(today = rememberDeviceDate())
    val ledgerData by model.app.repository.data.collectAsStateWithLifecycle(initialValue = LedgerData())
    val busy by model.busy.collectAsStateWithLifecycle()
    val error by model.error.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var page by rememberSaveable(initialPage) { mutableStateOf(initialPage) }
    var purchaseId by rememberSaveable { mutableStateOf<String?>(null) }
    var previewEntry by remember { mutableStateOf<LabEntry?>(null) }
    LaunchedEffect(initialEntryId) { if (initialEntryId != null) model.selectDataset(LAB_PERSONAL) }
    LaunchedEffect(initialDataset) { if (initialDataset != null) model.selectDataset(initialDataset) }
    val immersive = page == "month-review" || page == "year-review"
    DisposableEffect(immersive) { onImmersive(immersive); onDispose { onImmersive(false) } }
    BackHandler(page != "hub") { page = if(page == "purchase") "wish" else "hub" }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) model.act { LabDigest.setEnabled(context, true) }
        else model.error.value = "未允许通知\n回访仍保存在应用里 可随时查看"
    }
    val actions = LabActions(
        saveScenario = { model.act { model.repository.saveScenario(it.copy(dataset = state.dataset)) } },
        deleteScenario = { model.act { model.repository.deleteScenario(it) } },
        saveMemory = { model.act { model.repository.saveMemory(it.copy(dataset = state.dataset), state.entries) } },
        deleteMemory = { model.act { model.repository.deleteMemory(it) } },
        markEcho = { entry, days -> model.act { model.repository.markEcho(state.dataset, entry, days) } },
        answerEcho = { echo, rating, reason -> model.act { model.repository.answerEcho(echo, rating, reason) } },
        saveWish = { model.act { model.repository.saveWish(it.copy(dataset = state.dataset)) } },
        decideWish = { wish, status -> model.act { model.repository.decideWish(wish, status) } },
        purchase = { purchaseId = it.id; page = "purchase" },
        resolve = { clue, status, note -> model.act { model.repository.resolve(state.dataset, clue, status, note) } },
        setPaused = { model.act { model.repository.setPaused(state.dataset, it) } },
        setDigest = { enabled ->
            if (enabled && Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            else model.act { LabDigest.setEnabled(context, enabled) }
        },
        pinWidget = {
            val manager = AppWidgetManager.getInstance(context)
            val requested = runCatching { manager.isRequestPinAppWidgetSupported && manager.requestPinAppWidget(ComponentName(context, LabCompanionWidget::class.java), null, null) }.getOrDefault(false)
            if (!requested) model.error.value = "长按手机桌面 在小组件中添加“航小账 · 小航搭子”"
        },
        openEntry = { e ->
            if (state.demo) previewEntry = e else {
                model.act {
                    val row = model.app.repository.dao.transaction(e.id) ?: error("这笔账目已被删除")
                    onEntry(row)
                }
            }
        }, openPage = { page = it }
    )
    previewEntry?.let { e -> AlertDialog(onDismissRequest = { previewEntry = null }, title = { Text("账目详情") },
        text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(e.note); LabMoney(e.amountCents); Text("${e.date} ${e.time} · ${cn.edu.buaa.ledger.ui.components.categoryName(e.category)}")
        } }, confirmButton = { TextButton({ previewEntry = null }) { Text("知道了") } }) }
    if (!state.ready) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
            if (error == null) CircularProgressIndicator() else Text(error.orEmpty())
        }
        return
    }
    if (immersive) {
        val settings by remember(model) { model.repository.dao.settings() }.collectAsStateWithLifecycle(initialValue = emptyList())
        val reviewKey = if (page == "year-review") "year:${state.today.year}" else YearMonth.from(state.today).toString()
        val settingKey = "review:demo:$reviewKey"
        val entries = state.entries.map { e -> TransactionEntity(e.id, e.type, e.amountCents, e.date.toEpochDay(), e.category, e.note,
            transactionTime = e.time, transactionZone = if(e.time.isBlank()) "" else ZoneId.systemDefault().id) }
        val reviewData = if (state.demo) LedgerData(entries = entries, ready = true,
            budgets = entries.map { YearMonth.from(LocalDate.ofEpochDay(it.dateEpochDay)).toString() }.distinct().map { BudgetEntity(it, 160000) })
            else ledgerData.copy(entries = entries)
        ReviewStoryScreen(YearMonth.from(state.today), page == "year-review", reviewData, state.today, { page = "hub" },
            state.memories.map { ReviewMemory(it.title, LocalDate.parse(it.date).toEpochDay(), LabRules.ids(it.entryIds).toSet()) },
            state.echoes.filter { it.rating.isNotBlank() }.map { ReviewEcho(it.entryId, when(it.rating) { "willing" -> "愿意"; "neutral" -> "一般"; else -> "不愿意" },
                Instant.ofEpochMilli(it.answeredAt).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()) }, state.demo,
            savedReviewBody = if (state.demo) settings.firstOrNull { it.key == settingKey }?.value
                else ledgerData.reviews.firstOrNull { it.month == reviewKey }?.body,
            onSaveReview = { body, snapshot ->
                if (state.demo) {
                    model.repository.database.withTransaction {
                        model.repository.dao.setting(LabSetting(settingKey, body))
                        model.repository.dao.setting(LabSetting("$settingKey:statistics", snapshot))
                    }
                } else model.app.repository.dao.saveReview(ReviewEntity(reviewKey, body, snapshot, System.currentTimeMillis()))
            })
        return
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (page != "hub") IconButton({ page = if(page == "purchase") "wish" else "hub" }) { Icon(Icons.Outlined.ArrowBack, "返回校园实验室") }
            FilterChip(state.demo, { if(!busy) model.selectDataset(LAB_DEMO) }, label = { Text("校园故事") }, colors = labChipColors())
            Spacer(Modifier.width(8.dp))
            FilterChip(!state.demo, { if(!busy) model.selectDataset(LAB_PERSONAL) }, label = { Text("我的账本") }, colors = labChipColors())
            Spacer(Modifier.weight(1f))
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (error != null) Surface(color = MaterialTheme.colorScheme.errorContainer) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(error.orEmpty(), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                TextButton({ model.error.value = null }) { Text("关闭") }
            }
        }
        Box(Modifier.weight(1f)) {
            key(state.dataset, page) {
            when(page) {
                "parallel" -> ParallelScreen(state, actions)
                "memory" -> MemoryScreen(state, actions, initialEntryId)
                "echo" -> EchoScreen(state, actions)
                "wish" -> WishScreen(state, actions)
                "detective" -> DetectiveScreen(state, actions)
                "companion" -> CompanionScreen(state, actions)
                "purchase" -> {
                    val wish = state.wishes.firstOrNull { it.id == purchaseId }
                    if (wish == null) LabEmpty("找不到愿望", "请返回快递柜重新选择")
                    else EntryEditor(null, state.today, busy, { entry, done ->
                        model.act {
                            model.repository.confirmPurchase(wish, entry)
                            done(); page = "wish"
                        }
                    }, { page = "wish" }, {}, draft = EntryDraft(id = "wish-${wish.id}", amount = LabRules.money(wish.amountCents),
                        date = state.today.toString(), category = "shopping", note = wish.title,
                        prompts = listOf("核对后保存到当前账本")), page = true)
                }
                else -> LabHub(state, actions)
            }
            }
        }
    }
}

private data class LabDestination(val key: String, val number: String, val title: String, val subtitle: String, val color: Color)
@Composable private fun LabHub(state: LabSnapshot, actions: LabActions) {
    val destinations = listOf(
        LabDestination("parallel", "01", "平行宇宙账本", "探索另一种选择", LabBlue),
        LabDestination("memory", "02", "校园记忆星图", "把日常连成星座", LabTeal),
        LabDestination("echo", "03", "消费回声", "三天后的真实感受", LabRose),
        LabDestination("wish", "04", "未来快递柜", "寄给 48 小时后的你", LabGold),
        LabDestination("detective", "05", "账单侦探", "每条线索都有依据", LabTeal),
        LabDestination("companion", "06", "纸飞机搭子", "和小航收集校园航线", LabBlue)
    )
    LabPage {
        LabHero("CAMPUS LIFE LAB · 校园实验室", "生活不止一张账单", "探索另一种选择\n收藏属于校园的日常") {
            LittlePlane(state.paused, modifier = Modifier.height(118.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Text("${state.scenarios.size} 条选择"); Text("${state.memories.size} 颗记忆"); Text("${state.echoes.count { it.rating.isNotBlank() }} 次回声")
            }
        }
        Text("选择  感受  记忆\n把日常写成自己的校园航线",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        destinations.chunked(2).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            row.forEach { d -> Surface(onClick = { actions.openPage(d.key) }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(22.dp),
                color = d.color.copy(alpha = .1f), border = BorderStroke(1.dp, d.color.copy(alpha = .14f))) {
                Column(Modifier.padding(17.dp).heightIn(min = 100.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text("${d.number}  ↗", color = d.color, style = MaterialTheme.typography.labelLarge)
                    Text(d.title, style = MaterialTheme.typography.titleMedium)
                    Text(d.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        } } }
        LabCard("把故事写成回顾", "重逢这一年的选择与记忆") {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton({ actions.openPage("month-review") }, Modifier.weight(1f)) { Text("本月回顾") }
                OutlinedButton({ actions.openPage("year-review") }, Modifier.weight(1f)) { Text("年度回顾") }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}
