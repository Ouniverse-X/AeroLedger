package cn.edu.buaa.ledger.ui

import android.Manifest
import android.content.pm.PackageManager

import android.app.AlarmManager
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import cn.edu.buaa.ledger.capture.CaptureSettingsScreen
import cn.edu.buaa.ledger.recognition.ImageEntry
import cn.edu.buaa.ledger.recognition.RecognitionViewModel
import cn.edu.buaa.ledger.*
import cn.edu.buaa.ledger.BuildConfig
import cn.edu.buaa.ledger.data.*
import cn.edu.buaa.ledger.domain.*
import cn.edu.buaa.ledger.lab.*
import cn.edu.buaa.ledger.reminder.PaymentReminders
import cn.edu.buaa.ledger.ui.components.*
import cn.edu.buaa.ledger.ui.theme.LedgerTheme
import kotlinx.coroutines.*
import java.nio.charset.StandardCharsets
import java.time.*

private enum class Destination(val title: String, val icon: androidx.compose.ui.graphics.vector.ImageVector) {
    HOME("首页", Icons.Outlined.Home),
    BILLS("账单", Icons.Outlined.ReceiptLong),
    STATISTICS("统计", Icons.Outlined.DonutLarge),
    PLANS("计划", Icons.Outlined.EventNote),
    SETTINGS("我的", Icons.Outlined.PersonOutline)
}

private const val RECORD_PAGE = "记账"
private const val TEXT_REVIEW_PAGE = "核对账目"
private const val BUDGET_PAGE = "月度预算"
private const val REVIEW_PAGE = "月度回顾"
private const val ANNUAL_REVIEW_PAGE = "年度回顾"
private const val MONTH_REVIEW_CONTENT = "review:month"
private const val YEAR_REVIEW_CONTENT = "review:year"
private const val BILL_DETAILS_PAGE = "账单明细"
private const val IMPORT_RESULT_PAGE = "导入结果"
private const val EDIT_ENTRY_PREFIX = "edit-entry:"

private const val ADD_PAYMENT_PLAN = "添加缴费计划"
private const val PLAN_DETAILS_PREFIX = "plan:"
private const val PLAN_NOTIFICATIONS_ENABLED = "缴费计划通知已开启"

@Composable private fun LedgerBottomBar(selected: Destination, onSelect: (Destination)->Unit) {
    NavigationBar(
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        windowInsets = WindowInsets.navigationBars
    ) {
        Destination.entries.forEach { destination ->
            NavigationBarItem(
                selected = selected == destination,
                onClick = { onSelect(destination) },
                modifier = Modifier.testTag("nav-" + destination.name),
                alwaysShowLabel = true,
                icon = { Icon(destination.icon, null) },
                label = { Text(destination.title) },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable fun LedgerRoot(vm:LedgerViewModel,openedPlan:Long?,clearPlan:()->Unit,quickRequest:Pair<String, Long>?,clearQuick:()->Unit,startupOverlayVisible:Boolean,onSystemBars:(Boolean, Boolean)->Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    val appearance by vm.appearanceSettings.collectAsStateWithLifecycle()
    val settings = appearance ?: return
    val theme = settings.mode
    val themeColor = settings.color
    var settingsPage by rememberSaveable { mutableStateOf<String?>(null) }
    var labRoute by rememberSaveable { mutableStateOf("hub") }
    var labEntryId by rememberSaveable { mutableStateOf<String?>(null) }
    var labDataset by rememberSaveable { mutableStateOf<String?>(null) }
    var labSession by rememberSaveable { mutableIntStateOf(0) }
    var labImmersive by remember { mutableStateOf(false) }
    val personalLab by remember(vm) { vm.app.lab.observe(LAB_PERSONAL) }.collectAsState(initial = LabSnapshot(dataset = LAB_PERSONAL))
    val pageStateHolder = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    var detailFilter by rememberSaveable { mutableStateOf<FilterSpec?>(null) }
    var detailOrigin by rememberSaveable { mutableStateOf<String?>(null) }
    var editFromDetails by rememberSaveable { mutableStateOf(false) }
    fun openBillDetails(filter: FilterSpec?) {
        detailOrigin = settingsPage
        detailFilter = filter
        settingsPage = BILL_DETAILS_PAGE
    }
    fun openEntry(entry: TransactionEntity) {
        editFromDetails = settingsPage == BILL_DETAILS_PAGE
        settingsPage = "$EDIT_ENTRY_PREFIX${entry.id}"
    }
    var selectedReviewMonth by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedReviewYear by rememberSaveable { mutableStateOf<String?>(null) }
    val busy by vm.busy.collectAsStateWithLifecycle()
    fun closePlanPage() {
        settingsPage?.let(pageStateHolder::removeState)
        settingsPage = null
    }
    val recognition: RecognitionViewModel = viewModel()
    fun closeLedgerPage() {
        if (settingsPage == RECORD_PAGE || settingsPage == TEXT_REVIEW_PAGE) recognition.clear()
        settingsPage?.let(pageStateHolder::removeState)
        if (settingsPage == TEXT_REVIEW_PAGE) pageStateHolder.removeState(RECORD_PAGE)
        settingsPage = if (settingsPage?.startsWith(EDIT_ENTRY_PREFIX) == true && editFromDetails) {
            BILL_DETAILS_PAGE
        } else null
    }
    fun backPage() {
        if (settingsPage in listOf(MONTH_REVIEW_CONTENT, YEAR_REVIEW_CONTENT)) {
            if (!busy) {
                val page = settingsPage
                pageStateHolder.removeState(page!!)
                settingsPage = if (page == MONTH_REVIEW_CONTENT) REVIEW_PAGE else ANNUAL_REVIEW_PAGE
            }
            return
        }
        if (settingsPage == BILL_DETAILS_PAGE) {
            pageStateHolder.removeState(BILL_DETAILS_PAGE)
            settingsPage = detailOrigin
            return
        }
        if (settingsPage == TEXT_REVIEW_PAGE) {
            if (!busy) {
                pageStateHolder.removeState(TEXT_REVIEW_PAGE)
                settingsPage = RECORD_PAGE
            }
            return
        }
        if (settingsPage in listOf(RECORD_PAGE, BUDGET_PAGE, REVIEW_PAGE, ANNUAL_REVIEW_PAGE) ||
            settingsPage?.startsWith(EDIT_ENTRY_PREFIX) == true) {
            if (!busy) closeLedgerPage()
            return
        }
        if (settingsPage == ADD_PAYMENT_PLAN || settingsPage?.startsWith(PLAN_DETAILS_PREFIX) == true) {
            if (!busy) closePlanPage()
            return
        }
        settingsPage = when (settingsPage) {
            "导出账目", "导入账目", "导入结果" -> "数据导入与导出"
            "无法导入的账目", "跳过的账目" -> "导入账目"
            "预览账目" -> "导出账目"
            "数据与隐私", "使用帮助", "校园示例" -> "关于"
            else -> null
        }
    }
    val captureRequest by vm.openCapture.collectAsStateWithLifecycle()
    val labRequest by vm.openLab.collectAsStateWithLifecycle()
    LaunchedEffect(labRequest) {
        labRequest?.let {
            labDataset = if (it.startsWith("personal:")) LAB_PERSONAL else null
            labRoute = it.removePrefix("personal:"); labEntryId = null; labSession++
            settingsPage = "校园实验室"; vm.openLab.value = null
        }
    }
    LaunchedEffect(captureRequest) {
        if (captureRequest) { settingsPage = "自动记账"; vm.openCapture.value = false }
    }
    BackHandler(settingsPage != null) { backPage() }
    val startupError by vm.startupError.collectAsStateWithLifecycle()
    val preview by vm.importPreview.collectAsStateWithLifecycle()
    val importOutcome by vm.importOutcome.collectAsStateWithLifecycle()
    val dark=theme=="dark"||theme=="system"&&isSystemInDarkTheme()
    val showingReviewStory = settingsPage == MONTH_REVIEW_CONTENT || settingsPage == YEAR_REVIEW_CONTENT ||
        settingsPage == "校园实验室" && labImmersive
    LaunchedEffect(dark, showingReviewStory, startupOverlayVisible) {
        if (startupOverlayVisible) onSystemBars(false, false)
        else if (showingReviewStory) onSystemBars(false, false)
        else onSystemBars(dark, !dark)
    }
    var tab by rememberSaveable {
        mutableStateOf(if (BuildConfig.PRIVATE_STARTUP_LEDGER) Destination.BILLS else Destination.HOME)
    }
    var filter by remember { mutableStateOf(vm.billsFilter.copy(day = null)) }
    var statisticsFilter by remember { mutableStateOf(FilterSpec(vm.statisticsFilter.month)) }
    fun change(next: FilterSpec) { filter = next.copy(day = null); vm.billsFilter = filter }
    fun changeStatistics(next: FilterSpec) { statisticsFilter = FilterSpec(next.month); vm.statisticsFilter = statisticsFilter }
    val today = rememberDeviceDate()
    var startupMonthSelected by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(data.ready, today) {
        if (BuildConfig.PRIVATE_STARTUP_LEDGER && data.ready && !startupMonthSelected) {
            val latestDate = data.entries.maxOfOrNull { it.dateEpochDay }?.let(LocalDate::ofEpochDay)
            if (latestDate != null && tab == Destination.BILLS && settingsPage == null) {
                change(FilterSpec(minOf(YearMonth.from(latestDate), YearMonth.from(today))))
            }
            startupMonthSelected = true
        }
    }
    var lastToday by remember { mutableStateOf(today) }
    LaunchedEffect(today) {
        fun updated(current: FilterSpec): FilterSpec {
            val currentMonth = YearMonth.from(today)
            return if (current.month > currentMonth ||
                (today != lastToday && current.day == null && current.month == YearMonth.from(lastToday))) {
                current.copy(month = currentMonth, day = null)
            } else current
        }
        change(updated(filter))
        changeStatistics(updated(statisticsFilter))
        lastToday = today
    }
    var rawText by rememberSaveable { mutableStateOf("") }
    var quickCategory by rememberSaveable { mutableStateOf<String?>(null) }
    fun openRecord(category: String? = null) {
        quickCategory = category
        rawText = ""
        settingsPage = RECORD_PAGE
    }
    fun saveNewEntry(entry: TransactionEntity, done: () -> Unit) {
        vm.saveEntry(entry, false) {
            val date = LocalDate.ofEpochDay(entry.dateEpochDay)
            change(FilterSpec(YearMonth.from(date), day = if (filter.day != null) date else null))
            done()
        }
    }
    LaunchedEffect(quickRequest, data.ready, busy) {
        val request = quickRequest
        if (request != null && data.ready && !busy) {
            if (settingsPage == null) {
                openRecord(request.first.takeUnless { it == "new" })
            } else {
                vm.messages.tryEmit("请先完成当前操作，再使用快捷记账")
            }
            clearQuick()
        }
    }
    val snack=remember{SnackbarHostState()}
    val context=LocalContext.current
    val config=LocalConfiguration.current
    val landscape=config.screenWidthDp>config.screenHeightDp && config.screenHeightDp<500
    val keyboard=LocalSoftwareKeyboardController.current
    var notifications by remember {mutableStateOf(PaymentReminders.allowed(context))}
    var showQuickWidgetPlacement by rememberSaveable { mutableStateOf(false) }
    if (showQuickWidgetPlacement) QuickEntryWidgetPlacement { showQuickWidgetPlacement = false }
    var showPlanNotificationPrompt by rememberSaveable { mutableStateOf(false) }
    val planNotificationSettings = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        notifications = PaymentReminders.allowed(context)
        if (notifications) {
            vm.restoreReminders()
            vm.messages.tryEmit(PLAN_NOTIFICATIONS_ENABLED)
        }
    }
    fun enablePlanNotifications() {
        showPlanNotificationPrompt = false
        if (PaymentReminders.allowed(context)) {
            notifications = true
            vm.restoreReminders()
            vm.messages.tryEmit(PLAN_NOTIFICATIONS_ENABLED)
            return
        }
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        val intent = if (manager.areNotificationsEnabled()) {
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_CHANNEL_ID, PaymentReminders.CHANNEL)
        } else Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        intent.putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        runCatching { planNotificationSettings.launch(intent) }
            .onFailure { vm.messages.tryEmit("请在系统设置中开启缴费计划通知") }
    }
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer=LifecycleEventObserver {_,event->if(event==Lifecycle.Event.ON_RESUME){
            val current=PaymentReminders.allowed(context)
            notifications=current
        }}
        lifecycle.addObserver(observer);onDispose{lifecycle.removeObserver(observer)}
    }
    LaunchedEffect(Unit) {vm.messages.collect{snack.showSnackbar(it)}}
    LaunchedEffect(openedPlan,data.ready) {
        if (openedPlan != null && data.ready) {
            tab = Destination.PLANS
            if (data.plans.any { it.id == openedPlan }) {
                settingsPage = "$PLAN_DETAILS_PREFIX$openedPlan"
            }
            clearPlan()
        }
    }
    fun applyPlanAction(plan: PaymentPlan, action: PlanAction) {
        val status = action.status
        if (status == null) vm.deletePlan(plan.id)
        else vm.savePlan(plan.copy(status = status), showSaved = false)
    }
    val firstNotificationRequest=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notifications=PaymentReminders.allowed(context)
        if(notifications) vm.restoreReminders()
    }
    LaunchedEffect(Unit) {
        val preferences=context.getSharedPreferences("permissions",0)
        if(!preferences.getBoolean("asked",false)) {
            preferences.edit().putBoolean("asked",true).apply()
            if(Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED)
                firstNotificationRequest.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    fun notifyPermission() {
        runCatching {
            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
        }.onFailure { vm.messages.tryEmit("请在系统设置中允许航小账通知") }
    }
    val importFile=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {uri->if(uri!=null) vm.task {
        val result=withContext(Dispatchers.IO) {
            val name=context.contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use{if(it.moveToFirst())it.getString(0) else "账目文件.csv"}?:"账目文件.csv"
            vm.repository.previewCsv(readLedgerCsv(context, uri), name)
        }
        vm.importPreview.value=result;settingsPage="导入账目"
    }}
    val exportFile=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) {uri->if(uri!=null)vm.task {
        val content=vm.pendingExport ?: error("请重新选择导出范围")
        withContext(Dispatchers.IO){context.contentResolver.openOutputStream(uri,"wt")?.use{it.write(content.toByteArray(StandardCharsets.UTF_8))}?:error("无法写入所选位置")}
        vm.pendingExport=null
        vm.messages.emit("已导出账目")
    }}
    fun export(entries:List<TransactionEntity>) {
        vm.pendingExport=CsvCodec.encode(entries.map{it.toEntry()})
        exportFile.launch("航小账-账目.csv")
    }

    LedgerTheme(theme,themeColor) {
        Scaffold(containerColor=MaterialTheme.colorScheme.background,
            topBar={
                if (!showingReviewStory) {
                    Surface(color=MaterialTheme.colorScheme.primary,contentColor=MaterialTheme.colorScheme.onPrimary) {
                        Box(Modifier.fillMaxWidth().statusBarsPadding().height(if(landscape)44.dp else 56.dp),contentAlignment=Alignment.Center) {
                            if(settingsPage != null) IconButton({backPage()},Modifier.align(Alignment.CenterStart).testTag(if(settingsPage=="外观")"appearance-back" else "settings-back")) {
                                val planPage = settingsPage == ADD_PAYMENT_PLAN || settingsPage?.startsWith(PLAN_DETAILS_PREFIX) == true
                                val label = when {
                                    planPage -> "返回计划"
                                    settingsPage == TEXT_REVIEW_PAGE -> "返回记账"
                                    tab == Destination.SETTINGS && settingsPage !in listOf(RECORD_PAGE, TEXT_REVIEW_PAGE, BILL_DETAILS_PAGE) &&
                                        settingsPage?.startsWith(EDIT_ENTRY_PREFIX) != true -> "返回设置"
                                    else -> "返回"
                                }
                                Icon(Icons.Outlined.ArrowBack, label)
                            }
                            else if (settingsPage == null) {
                                androidx.compose.foundation.Image(
                                    painter = androidx.compose.ui.res.painterResource(cn.edu.buaa.ledger.R.drawable.aeroledger_paper_plane),
                                    contentDescription = "航小账",
                                    modifier = Modifier.align(Alignment.CenterStart).padding(start = 16.dp).size(24.dp),
                                    contentScale = androidx.compose.ui.layout.ContentScale.Fit
                                )
                            }
                            val title = when {
                                settingsPage?.startsWith(PLAN_DETAILS_PREFIX) == true -> "计划详情"
                                settingsPage?.startsWith(EDIT_ENTRY_PREFIX) == true -> "编辑账目"
                                else -> settingsPage ?: tab.title
                            }
                            if (settingsPage == null && tab == Destination.HOME) {
                                Row(Modifier.align(Alignment.CenterStart).padding(start = 48.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Text("航小账", style = MaterialTheme.typography.titleLarge)
                                    Spacer(Modifier.width(6.dp))
                                    Text("AeroLedger", style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = .86f))
                                }
                            } else Text(title,style=MaterialTheme.typography.titleLarge)
                        }
                    }
                }
            },
            bottomBar={if(!landscape&&settingsPage==null)LedgerBottomBar(tab,{tab=it})},
            snackbarHost = {
                SnackbarHost(snack) { data ->
                    if (data.visuals.message == PLAN_NOTIFICATIONS_ENABLED) {
                        Snackbar(data, containerColor = Color.Black, contentColor = Color.White)
                    } else Snackbar(data)
                }
            }
        ) {padding->
            val contentBottom = padding.calculateBottomPadding()
            Row(Modifier.padding(start=padding.calculateStartPadding(LocalLayoutDirection.current),
                end=padding.calculateEndPadding(LocalLayoutDirection.current),
                top=if (showingReviewStory) 0.dp else padding.calculateTopPadding(),
                bottom=if (showingReviewStory) 0.dp else contentBottom)
                .fillMaxSize().then(if (settingsPage != null && !showingReviewStory) Modifier.navigationBarsPadding() else Modifier)) {
                if(landscape&&settingsPage==null)NavigationRail(containerColor=MaterialTheme.colorScheme.surface,windowInsets=WindowInsets(0,0,0,0)) {
                    FilledIconButton(onClick={ openRecord() },enabled=data.ready,
                        modifier=Modifier.size(48.dp).testTag("primary-add").semantics {contentDescription="记账"}) {Icon(Icons.Outlined.Add,null)}
                    Destination.entries.forEach { destination ->
                        NavigationRailItem(selected=tab==destination,onClick={tab=destination},
                            modifier=Modifier.testTag("nav-${destination.name}"),
                            icon={Icon(destination.icon,null)},label={Text(destination.title)},
                            colors=NavigationRailItemDefaults.colors(indicatorColor=MaterialTheme.colorScheme.primaryContainer))
                    }
                }
              Box(Modifier.weight(1f).fillMaxHeight()) {
                AnimatedContent(
                    targetState=settingsPage,
                    modifier=Modifier.fillMaxSize(),
                    transitionSpec={
                        fun depth(page:String?): Int = when {
                            page?.startsWith(EDIT_ENTRY_PREFIX) == true -> if (editFromDetails) 4 else 1
                            page == BILL_DETAILS_PAGE -> if (detailOrigin == IMPORT_RESULT_PAGE) 3 else 2
                            else -> when (page) {
                                "无法导入的账目", "跳过的账目", "预览账目" -> 3
                                null -> 0
                                "导出账目", "导入账目", IMPORT_RESULT_PAGE, "数据与隐私", TEXT_REVIEW_PAGE -> 2
                                else -> 1
                            }
                        }
                        val direction=if(depth(targetState)<depth(initialState))-1 else 1
                        (slideInHorizontally(tween(280)) { direction * it / 8 } + fadeIn(tween(220))) togetherWith
                            (slideOutHorizontally(tween(280)) { -direction * it / 8 } + fadeOut(tween(160))) using
                            SizeTransform(clip=false)
                    },
                    label="settings-navigation"
                ) { page ->
                pageStateHolder.SaveableStateProvider(page ?: "root") {
                when {
                    startupError!=null->Column(Modifier.padding(20.dp)){EmptyState("暂时无法打开账本",startupError!!,"重试",vm::load,Icons.Outlined.ErrorOutline)}
                    page=="外观"->AppearanceScreen(theme,themeColor,vm::changeTheme,vm::changeThemeColor)
                    page=="管理权限"->PermissionsScreen(::notifyPermission) { settingsPage = "自动记账" }
                    page=="自动记账"->CaptureSettingsScreen()
                    page=="校园实验室"->key(labSession) { LabHost(initialPage = labRoute, initialEntryId = labEntryId,
                        initialDataset = labDataset, onEntry = ::openEntry, onImmersive = { labImmersive = it }) }
                    page=="关于"->AboutScreen(
                        onPrivacy = { settingsPage = "数据与隐私" },
                        onHelp = { settingsPage = "使用帮助" },
                        onDemo = { settingsPage = "校园示例" },
                        vm = vm,
                        onReset = { importedMonth ->
                            recognition.clear()
                            change(FilterSpec(importedMonth))
                            changeStatistics(FilterSpec(importedMonth))
                            settingsPage = null
                            tab = Destination.BILLS
                        }
                    )
                    page=="使用帮助"->LocalHelpScreen()
                    page=="校园示例"->CampusSampleScreen(today)
                    page=="数据与隐私"->DataPrivacyScreen()
                    page == ADD_PAYMENT_PLAN -> PaymentEditor(null, busy) { plan ->
                        vm.savePlan(plan) {
                            closePlanPage()
                            notifications = PaymentReminders.allowed(context)
                            showPlanNotificationPrompt = plan.reminderEnabled && !notifications
                        }
                    }
                    page?.startsWith(PLAN_DETAILS_PREFIX) == true && data.ready -> {
                        val plan = data.plans.firstOrNull { it.id.toString() == page.removePrefix(PLAN_DETAILS_PREFIX) }
                        if (plan == null) {
                            EmptyState("找不到此缴费计划", "", "返回计划", ::closePlanPage)
                        } else PaymentEditor(
                            plan, busy,
                            onReminderChange = { enabled -> vm.savePlan(plan.copy(reminderEnabled = enabled), showSaved = false) }
                        ) { vm.savePlan(it, done = ::closePlanPage) }
                    }
                    page=="数据导入与导出"->DataTransferScreen(busy||!data.ready,{vm.importPreview.value=null;settingsPage="导入账目"},{settingsPage="导出账目"})
                    page=="导出账目"->ExportSelectionScreen(data.entries,busy||!data.ready,{vm.exportPreview=it;settingsPage="预览账目"},::export)
                    page=="预览账目"->ExportPreviewScreen(vm.exportPreview)
                    page=="导入账目"->ImportFileScreen(preview,busy,{
                        importFile.launch(arrayOf("*/*"))
                    },{
                        vm.task {
                            val csv=withContext(Dispatchers.IO) {
                                context.assets.open("demo-ledger.csv").bufferedReader(StandardCharsets.UTF_8).use { it.readText() }
                            }
                            val sample=withContext(Dispatchers.IO) {
                                vm.repository.previewCsv(csv,"测试样例账单_2026-09-01至2026-12-05.csv")
                            }
                            vm.importPreview.value=sample
                        }
                    },{settingsPage="无法导入的账目"},{settingsPage="跳过的账目"}) {
                        preview?.let { selected -> vm.task {
                            val outcome=vm.repository.commitImport(selected)
                            if(outcome.added>0) {
                                vm.importOutcome.value=outcome
                                settingsPage = IMPORT_RESULT_PAGE
                            } else vm.importPreview.value=selected.copy(rows=selected.rows.map {
                                if(it.state=="valid")it.copy(state="duplicate") else it
                            })
                        } }
                    }
                    page in listOf("无法导入的账目","跳过的账目")->preview?.let { ImportReasonsScreen(it,page=="跳过的账目") }
                    page == IMPORT_RESULT_PAGE -> ImportResultScreen(importOutcome, {
                        vm.importPreview.value = null
                        settingsPage = "导入账目"
                    }) { openBillDetails(null) }
                    page==null && tab==Destination.SETTINGS->SettingsScreen({settingsPage="外观"},{settingsPage="管理权限"},{settingsPage="数据导入与导出"},{settingsPage="关于"},{settingsPage="自动记账"}) {
                        showQuickWidgetPlacement = true
                    }
                    !data.ready->Column(Modifier.fillMaxSize(),verticalArrangement=Arrangement.Center,horizontalAlignment=Alignment.CenterHorizontally){CircularProgressIndicator();Spacer(Modifier.height(16.dp));Subtitle("正在加载…")}
                    page==null && tab==Destination.HOME->pageStateHolder.SaveableStateProvider(Destination.HOME.name) {
                        HomeScreen(data, ::openRecord, { tab = Destination.BILLS }, { tab = Destination.STATISTICS },
                            { tab = Destination.PLANS }, {
                                change(FilterSpec(YearMonth.from(today)))
                                settingsPage = BUDGET_PAGE
                            }, ::openEntry,
                            onLab = { labRoute = "hub"; labEntryId = null; labDataset = null; labSession++; settingsPage = "校园实验室" })
                    }
                    page == RECORD_PAGE -> RecordPage(rawText, { rawText = it }, busy,
                        EntryDates.defaultDate(filter, today), ::saveNewEntry, ::closeLedgerPage, recognition, quickCategory) {
                        keyboard?.hide()
                        settingsPage = TEXT_REVIEW_PAGE
                    }
                    page == TEXT_REVIEW_PAGE -> {
                        val parsed = remember(rawText, today) { CampusParser.parse(rawText, today) }
                        EntryEditor(null, today, busy, ::saveNewEntry, ::closeLedgerPage, {},
                            raw = rawText, parsed = parsed, page = true)
                    }
                    page == BILL_DETAILS_PAGE -> {
                        val scope = detailFilter
                        val ids = importOutcome?.addedIds
                        if (scope == null && ids == null) {
                            EmptyState("导入结果已失效", "", "返回", ::backPage)
                        } else {
                            val entries = if (scope != null) scope.select(data.entries)
                                else data.entries.filter { it.id in ids.orEmpty() }
                            BillDetailsScreen(entries, scope, ::openEntry, allowDayFilter = detailOrigin == null && tab == Destination.BILLS, dao = vm.repository.dao)
                        }
                    }
                    page?.startsWith(EDIT_ENTRY_PREFIX) == true -> {
                        val entry = data.entries.firstOrNull { it.id == page.removePrefix(EDIT_ENTRY_PREFIX) }
                        if (entry == null) {
                            EmptyState("找不到此账目", "", "返回", ::closeLedgerPage)
                        } else {
                            EntryEditor(entry, today, busy, { item, done -> vm.saveEntry(item, true, done) },
                                ::closeLedgerPage, vm::deleteEntry, page = true,
                                onEcho = { vm.task {
                                    vm.app.lab.markEcho(LAB_PERSONAL, entry.labEntry(), 3)
                                    vm.messages.emit("已放入消费回声，三天后在个人回访箱回应")
                                } }, onMemory = {
                                    labRoute = "memory"; labEntryId = entry.id; labDataset = LAB_PERSONAL; labSession++; settingsPage = "校园实验室"
                                })
                        }
                    }
                    page == BUDGET_PAGE -> BudgetEditor(
                        filter.month, data.budget(filter.month), busy,
                        expense = data.monthEntries(filter.month).totals().expense
                    ) { vm.setBudget(filter.month, it, ::closeLedgerPage) }
                    page == REVIEW_PAGE -> ReviewPeriodScreen(false,
                        selectedReviewMonth?.let(YearMonth::parse), today,
                        { selectedReviewMonth = it.toString() }, { settingsPage = MONTH_REVIEW_CONTENT })
                    page == ANNUAL_REVIEW_PAGE -> ReviewPeriodScreen(true,
                        selectedReviewYear?.let(YearMonth::parse), today,
                        { selectedReviewYear = it.toString() }, { settingsPage = YEAR_REVIEW_CONTENT })
                    page == MONTH_REVIEW_CONTENT || page == YEAR_REVIEW_CONTENT -> {
                        val annual = page == YEAR_REVIEW_CONTENT
                        val selection = if (annual) selectedReviewYear else selectedReviewMonth
                        val period = selection?.let(YearMonth::parse) ?: YearMonth.from(today)
                        val reviewKey = if (annual) "year:${period.year}" else period.toString()
                        ReviewStoryScreen(period, annual, data, today, ::backPage,
                            personalLab.memories.map { ReviewMemory(it.title, LocalDate.parse(it.date).toEpochDay(), LabRules.ids(it.entryIds).toSet()) },
                            personalLab.echoes.filter { it.rating.isNotBlank() }.map { ReviewEcho(it.entryId,
                                when(it.rating) { "willing" -> "愿意"; "neutral" -> "一般"; else -> "不愿意" },
                                Instant.ofEpochMilli(it.answeredAt).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()) },
                            savedReviewBody = data.reviews.firstOrNull { it.month == reviewKey }?.body,
                            onSaveReview = { body, snapshot -> vm.app.repository.dao.saveReview(
                                ReviewEntity(reviewKey, body, snapshot, System.currentTimeMillis())) })
                    }
                    page==null && tab==Destination.BILLS->pageStateHolder.SaveableStateProvider(Destination.BILLS.name) {
                        BillsScreen(data, filter, ::change, ::openEntry,
                            { settingsPage = BUDGET_PAGE }, ::openBillDetails, onFirstEntry = { openRecord() })
                    }
                    page==null && tab==Destination.STATISTICS->pageStateHolder.SaveableStateProvider(Destination.STATISTICS.name) {
                        StatisticsScreen(data, statisticsFilter, ::changeStatistics,
                            ::openBillDetails, { settingsPage = REVIEW_PAGE }, { settingsPage = ANNUAL_REVIEW_PAGE })
                    }
                    page==null && tab==Destination.PLANS->PaymentsScreen(data, busy,
                        { settingsPage = "$PLAN_DETAILS_PREFIX${it.id}" },
                        { plan, action -> applyPlanAction(plan, action) },
                        { settingsPage = ADD_PAYMENT_PLAN })
                }
                }
                }
                if(busy)LinearProgressIndicator(Modifier.fillMaxWidth().align(Alignment.TopCenter))
              }
            }
        }
        if (showPlanNotificationPrompt && !notifications) {
            AlertDialog(
                onDismissRequest = { showPlanNotificationPrompt = false },
                title = { Text("开启缴费计划通知") },
                text = { Text("您暂未开启对应的通知权限，届时您可能无法正常收到到期提醒") },
                confirmButton = {
                    TextButton(onClick = ::enablePlanNotifications) { Text("开启通知", fontWeight = FontWeight.Bold) }
                },
                dismissButton = {
                    TextButton(onClick = { showPlanNotificationPrompt = false }) { Text("稍后") }
                }
            )
        }
    }
}

@Composable
private fun RecordPage(
    raw: String,
    onRawChange: (String) -> Unit,
    busy: Boolean,
    defaultDate: LocalDate,
    onSave: (TransactionEntity, () -> Unit) -> Unit,
    onClose: () -> Unit,
    recognition: RecognitionViewModel,
    quickCategory: String?,
    onParse: () -> Unit
) {
    var mode by rememberSaveable { mutableIntStateOf(0) }
    val recognizing by recognition.busy.collectAsStateWithLifecycle()
    val drafts = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    Column(Modifier.fillMaxSize()) {
        LedgerModeTabs(
            selectedIndex = mode,
            options = listOf(
                "手动记账" to Icons.Outlined.Edit,
                "文本记账" to Icons.Outlined.Notes,
                "图片记账" to Icons.Outlined.Image
            ),
            onSelect = { mode = it },
            enabled = !busy && !recognizing
        )
        Box(Modifier.weight(1f)) {
            if (mode == 2) {
                ImageEntry(recognition, defaultDate, busy, onSave, onClose)
            } else if (mode == 1) {
                EditorFrame("", "", busy, "提取并核对账目", onParse, fullPage = true,
                    actionEnabled = raw.isNotBlank()) {
                    OutlinedTextField(raw, { onRawChange(it.take(2000)) }, Modifier.fillMaxWidth(),
                        label = { Text("粘贴或输入消费记录") },
                        minLines = 6, shape = RoundedCornerShape(14.dp),
                        supportingText = { Text("${raw.length}/2000") })
                }
            } else {
                drafts.SaveableStateProvider("manual") {
                    EntryEditor(null, defaultDate, busy, onSave, onClose, {}, page = true, rememberManual = true, quickCategory = quickCategory)
                }
            }
        }
    }
}

@Composable private fun SettingsScreen(onAppearance:()->Unit,onPermissions:()->Unit,onCsv:()->Unit,onAbout:()->Unit,onCapture:()->Unit,onWidget:()->Unit) {
    Column(Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        Surface(shape=RoundedCornerShape(22.dp),color=MaterialTheme.colorScheme.primaryContainer) {
            Row(Modifier.fillMaxWidth().heightIn(min=112.dp).padding(start=18.dp,end=10.dp,top=14.dp,bottom=14.dp),
                verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                    Text("航小账",style=MaterialTheme.typography.headlineMedium,color=MaterialTheme.colorScheme.primary)
                    Text("AeroLedger",style=MaterialTheme.typography.titleMedium,color=MaterialTheme.colorScheme.primary)
                    Text("让每一笔收支都清晰可见",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)
                }
                androidx.compose.foundation.Image(
                    androidx.compose.ui.res.painterResource(cn.edu.buaa.ledger.R.drawable.aeroledger_home_plane),
                    contentDescription=null,
                    modifier=Modifier.size(width=124.dp,height=86.dp),
                    contentScale=androidx.compose.ui.layout.ContentScale.Fit
                )
            }
        }
        Panel {
            SettingsAction(Icons.Outlined.Palette,"外观",onAppearance)
            HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant.copy(alpha=.55f))
            SettingsAction(Icons.Outlined.ReceiptLong,"自动记账",onCapture)
            HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant.copy(alpha=.55f))
            SettingsAction(Icons.Outlined.AdminPanelSettings,"管理权限",onPermissions)
        }
        Panel {
            SettingsAction(Icons.Outlined.ImportExport,"数据导入与导出",onCsv)
            HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant.copy(alpha=.55f))
            SettingsAction(Icons.Outlined.Widgets,"添加桌面快捷记账",onWidget)
            HorizontalDivider(color=MaterialTheme.colorScheme.outlineVariant.copy(alpha=.55f))
            SettingsAction(Icons.Outlined.Info,"关于",onAbout)
        }
    }
}

@Composable private fun PermissionsScreen(onNotify:()->Unit,onCapture:()->Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(18.dp)) {
        Panel {
            SettingsAction(Icons.Outlined.NotificationsNone,"发送通知权限",onNotify)
            SettingsAction(Icons.Outlined.ReceiptLong,"支付页面识别权限",onCapture)
        }

    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable private fun AboutScreen(onPrivacy:()->Unit, onHelp:()->Unit, onDemo:()->Unit,
    vm: LedgerViewModel, onReset: (YearMonth) -> Unit) {
    val beginReset = rememberDemoResetEntry(vm, onReset)
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(18.dp)) {
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                androidx.compose.foundation.Image(
                    androidx.compose.ui.res.painterResource(cn.edu.buaa.ledger.R.drawable.ic_ledger),
                    contentDescription = null, modifier = Modifier.size(44.dp)
                )
                Text("航小账 · AeroLedger",
                    Modifier.combinedClickable(onClick = {}, onLongClick = beginReset, onLongClickLabel = "重置演示数据"),
                    style = MaterialTheme.typography.titleMedium)
            }
            SettingsAction(Icons.Outlined.HelpOutline,"使用帮助",onHelp)
            SettingsAction(Icons.Outlined.School,"校园示例",onDemo)
            SettingsAction(Icons.Outlined.PrivacyTip,"数据与隐私",onPrivacy)
        }
    }
}

@Composable private fun DataPrivacyScreen() {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),verticalArrangement=Arrangement.spacedBy(18.dp)) {
        Panel {
            Row(horizontalArrangement=Arrangement.spacedBy(14.dp),verticalAlignment=Alignment.Top) {
                Icon(Icons.Outlined.PrivacyTip,null,tint=MaterialTheme.colorScheme.primary)
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(18.dp)) {
                    Text("账目、预算和缴费计划保存在本机，卸载应用会删除这些数据。月度和年度回顾根据本机账目即时生成。",style=MaterialTheme.typography.bodyLarge)
                    Text("请提前导出需要保存的账目，导出内容不包含预算和缴费计划。",style=MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

@Composable private fun SettingsAction(icon:androidx.compose.ui.graphics.vector.ImageVector,title:String,action:()->Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick=action).padding(vertical=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(38.dp).background(MaterialTheme.colorScheme.primaryContainer,RoundedCornerShape(12.dp)),contentAlignment=Alignment.Center) {
            Icon(icon,null,Modifier.size(20.dp),tint=MaterialTheme.colorScheme.primary)
        }
        Text(title,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
        Icon(Icons.Outlined.ChevronRight,null,tint=MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
