package cn.edu.buaa.ledger.capture

import android.Manifest
import android.app.Application
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import cn.edu.buaa.ledger.LedgerApp
import cn.edu.buaa.ledger.LedgerRules
import cn.edu.buaa.ledger.data.TransactionEntity
import cn.edu.buaa.ledger.ui.EntryEditor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun CaptureSettingsScreen(onInbox: () -> Unit) {
    val context = LocalContext.current
    val runtime = (context.applicationContext as LedgerApp).capture
    val prefs = runtime.preferences
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var revision by remember { mutableIntStateOf(0) }
    var consent by rememberSaveable { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val connected by CaptureRuntime.notificationConnected.collectAsStateWithLifecycle()
    val pagesConnected by CaptureRuntime.pageConnected.collectAsStateWithLifecycle()
    val foreground by CaptureRuntime.foregroundRunning.collectAsStateWithLifecycle()
    val pageState by runtime.pageStatus.collectAsStateWithLifecycle()
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) { revision++; delay(3000) }
        }
    }
    fun refresh() { revision++ }
    fun open(intent: Intent) {
        runCatching { context.startActivity(intent) }.onFailure { error = "无法打开此系统设置，请在手机设置中手动授权。" }
    }
    fun startKeepAlive() {
        prefs.keepAlive = true
        if (!CaptureKeepAliveService.start(context)) prefs.keepAlive = false
        refresh()
    }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) startKeepAlive() else error = "常驻运行需要可见通知，请允许通知后重试。"
    }
    // Read current system grants again when returning from Settings; grants and connections differ.
    val granted = remember(revision) { CaptureRuntime.notificationAccess(context) }
    val pageGranted = remember(revision) { CaptureRuntime.accessibilityAccess(context) }
    val diagnostic = remember(revision) { prefs.diagnostic }
    val enabled = remember(revision) { prefs.enabled }
    val packages = remember(revision) { prefs.packages }
    if (consent != null) AlertDialog(
        onDismissRequest = { consent = null },
        title = { Text(when (consent) { "enabled" -> "开启自动记账？"; "pages" -> "开启账单页面识别？"; else -> "开启离线截图识别？" }) },
        text = { Text(when (consent) {
            "enabled" -> "本机读取所选支付应用的账单，识别后由你核对入账。还需开启页面识别和无障碍权限。"
            "pages" -> "只读取所选支付应用的账单页面，不会操作支付。悬浮图标单击读取当前页，双击开关页面识别。"
            else -> "页面文字不足时，使用本机 OCR 临时识别截图；不保存、不上传。"
        }) },
        confirmButton = { TextButton({
            when (consent) { "enabled" -> { prefs.enabled = true; runtime.requestReconnect() }; "pages" -> prefs.pages = true; else -> prefs.ocr = true }
            consent = null; refresh()
        }) { Text("开启") } },
        dismissButton = { TextButton({ consent = null }) { Text("取消") } }
    )
    var showAdvanced by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("自动记账", style = MaterialTheme.typography.titleLarge)
        Text("识别已完成的支付账单，核对后再入账。")
        CaptureToggle("自动记账", enabled) { value ->
            if (value) consent = "enabled" else {
                prefs.enabled = false; prefs.keepAlive = false
                context.stopService(Intent(context, CaptureKeepAliveService::class.java)); refresh()
            }
        }
        FilledTonalButton(onClick = onInbox, modifier = Modifier.fillMaxWidth()) { Text("查看待确认账单") }
        HorizontalDivider()
        CaptureToggle("账单页面识别", prefs.pages, enabled) { value ->
            if (value) consent = "pages" else { prefs.pages = false; refresh() }
        }
        Text(
            when {
                enabled && prefs.pages && !pageGranted -> "无障碍服务未授权"
                enabled && prefs.pages && !pagesConnected -> "无障碍服务未连接"
                !enabled -> "自动记账已关闭"
                !prefs.pages -> "账单页面识别已关闭"
                else -> pageState.message
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.secondary
        )
        if (pageState.lastReadAt > 0) Text("最近读取：${displayTime(pageState.lastReadAt)}", style = MaterialTheme.typography.bodySmall)
        OutlinedButton({ open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) { Text("无障碍设置") }
        TextButton(onClick = { showAdvanced = !showAdvanced }) { Text(if (showAdvanced) "收起更多设置" else "更多设置") }
        if (showAdvanced) {
            HorizontalDivider()
            Text("识别选项", style = MaterialTheme.typography.titleMedium)
            if (Build.VERSION.SDK_INT >= 30) {
                CaptureToggle("文字不足时使用本机 OCR", prefs.ocr, enabled && prefs.pages) { value ->
                    if (value) consent = "ocr" else { prefs.ocr = false; refresh() }
                }
            }
            Text("识别应用", style = MaterialTheme.typography.titleMedium)
            PaymentApps.names.forEach { (pkg, label) ->
                CaptureToggle(label, pkg in packages, enabled) { checked ->
                    prefs.packages = if (checked) packages + pkg else packages - pkg; refresh()
                }
            }
            Text("银行仅识别明确的人民币收支通知。", style = MaterialTheme.typography.bodySmall)
            HorizontalDivider()
            Text("付款通知（可选）", style = MaterialTheme.typography.titleMedium)
            CaptureToggle("读取付款通知", prefs.notifications, enabled) { value ->
                prefs.notifications = value
                if (value) runtime.requestReconnect()
                refresh()
            }
            Text("权限：${if (granted) "已授权" else "未授权"} · 服务：${if (connected) "已连接" else "未连接"}", style = MaterialTheme.typography.bodySmall)
            if (!granted) OutlinedButton({ open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) { Text("授权通知读取") }
            else if (!connected) OutlinedButton({ runtime.requestReconnect(); refresh() }, enabled = enabled) { Text("恢复通知读取") }
            HorizontalDivider()
            Text("后台运行", style = MaterialTheme.typography.titleMedium)
            val canNotify = remember(revision) { androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled() }
            CaptureToggle("显示常驻运行通知", prefs.keepAlive, enabled) { value ->
                if (value) {
                    if (Build.VERSION.SDK_INT >= 33 && !canNotify) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                    else startKeepAlive()
                } else {
                    prefs.keepAlive = false; context.stopService(Intent(context, CaptureKeepAliveService::class.java)); refresh()
                }
            }
            Text("常驻服务：${if (foreground) "运行中" else "未运行"} · 通知：${if (canNotify) "已允许" else "未允许"}", style = MaterialTheme.typography.bodySmall)
            if (!canNotify) OutlinedButton({
                open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            }) { Text("允许发送运行通知") }
            val battery = remember(revision) { context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName) }
            if (!battery) {
                Text("后台活动可能受电池优化限制。", style = MaterialTheme.typography.bodySmall)
                OutlinedButton({ open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }) { Text("电池优化设置") }
            }
            OutlinedButton({ open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:${context.packageName}"))) }) { Text("应用后台设置") }
            HorizontalDivider()
            Text("最近状态", style = MaterialTheme.typography.titleMedium)
            Text(diagnostic)
            if (prefs.lastCapture > 0) Text("最近识别：${displayTime(prefs.lastCapture)}")
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

@Composable private fun CaptureToggle(label: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

class CaptureViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as LedgerApp
    private val repository get() = app.capture.repository
    val candidates = MutableStateFlow<List<CaptureCandidate>>(emptyList())
    val ready = MutableStateFlow(false)
    val busy = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
    init { viewModelScope.launch {
        try { app.ensureInitialized(); repository.dao.observePending().collect { candidates.value = it; ready.value = true } }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { error.value = "待确认账单暂时无法读取，请重新打开应用。" }
    } }
    fun confirm(id: String, entry: TransactionEntity, done: () -> Unit) = task {
        repository.confirm(id, entry); done()
    }
    fun ignore(id: String) = task { repository.ignore(id) }
    private fun task(work: suspend () -> Unit) {
        if (busy.value) return
        busy.value = true
        error.value = null
        viewModelScope.launch {
            try { work() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { error.value = "操作未完成，请重试；确认状态由本机数据库校验。" }
            finally { busy.value = false }
        }
    }
}

@Composable
fun CaptureInboxScreen(onSettings: () -> Unit, model: CaptureViewModel = viewModel(), requestedId: String? = null, onRequestHandled: () -> Unit = {}) {
    val candidates by model.candidates.collectAsStateWithLifecycle()
    val busy by model.busy.collectAsStateWithLifecycle()
    val ready by model.ready.collectAsStateWithLifecycle()
    val error by model.error.collectAsStateWithLifecycle()
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(requestedId, ready) {
        if (requestedId != null && ready) { selectedId = requestedId; onRequestHandled() }
    }
    val selected = candidates.firstOrNull { it.id == selectedId }
    BackHandler(selectedId != null) { if (!busy) selectedId = null }
    Column(Modifier.fillMaxSize()) {
        error?.let { Text(it, Modifier.padding(20.dp), color = MaterialTheme.colorScheme.error) }
        if (selected != null) {
            val draft = remember(selected.id) { selected.draft() }
            EntryEditor(null, LocalDate.now(), busy,
                { entry, done -> model.confirm(selected.id, entry) { done(); selectedId = null } },
                { selectedId = null }, {}, draft = draft, page = true)
        } else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Text("待确认 ${candidates.size} 笔", style = MaterialTheme.typography.titleLarge)
                Text("确认前不计入统计和预算。退款及账户间转账请核对原账目。")
                TextButton(onSettings) { Text("自动记账设置") }
                if (!ready && error == null) CircularProgressIndicator()
                else if (candidates.isEmpty()) Text("暂无待确认账单。授权并开启后，识别到的交易会出现在这里。")
            }
            items(candidates, key = { it.id }) { candidate ->
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("${candidate.platform} · ${if (candidate.type == "income") "收入" else "支出"}")
                        Text("¥${LedgerRules.money(candidate.amountCents)}", style = MaterialTheme.typography.headlineSmall)
                        Text(candidate.merchant.ifEmpty { "商户待补充" })
                        Text(displayTime(candidate.occurredAt))
                        Text(when (candidate.source) { "notification" -> "支付通知"; "ocr" -> "离线页面识图"; else -> "支付页面文字" })
                        if (candidate.duplicateOf != null) Text("疑似重复：请与相邻账单核对，同一笔可忽略。", color = MaterialTheme.colorScheme.error)
                        if (candidate.kind != "payment") Text(if (candidate.kind == "refund") "退款，请核对原支出" else "转账／红包／还款等，请核对是否实际收支")
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button({ selectedId = candidate.id }, enabled = !busy) { Text("核对并入账") }
                            TextButton({ model.ignore(candidate.id) }, enabled = !busy) { Text("忽略") }
                        }
                    }
                }
            }
        }
    }
}

private fun displayTime(time: Long): String = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault())
    .format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
