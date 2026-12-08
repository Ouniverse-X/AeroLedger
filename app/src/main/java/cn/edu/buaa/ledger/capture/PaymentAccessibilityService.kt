package cn.edu.buaa.ledger.capture

import android.accessibilityservice.AccessibilityButtonController
import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import android.widget.Toast
import cn.edu.buaa.ledger.LedgerApp
import cn.edu.buaa.ledger.MainActivity
import cn.edu.buaa.ledger.R
import cn.edu.buaa.ledger.data.AppearanceStore
import cn.edu.buaa.ledger.data.TransactionEntity
import cn.edu.buaa.ledger.recognition.ChineseOcrEngine
import cn.edu.buaa.ledger.recognition.ReceiptLayout
import cn.edu.buaa.ledger.recognition.recognizeReceipt
import kotlinx.coroutines.*
import java.time.LocalDate
import java.util.UUID
import kotlin.coroutines.resume

class PaymentAccessibilityService : AccessibilityService() {
    private val runtime get() = (application as LedgerApp).capture
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var overlay: CaptureOverlay
    private var session = UUID.randomUUID().toString()
    private var currentPackage = ""
    private var lastIdentity = ""
    private var processing = false
    private var ocrWorker: Job? = null
    private var scheduled = false
    private var scheduledAt = 0L
    private var lastPageEventAt = 0L
    private var lastObservedPageSignature = ""
    private var candidatePageSignature = ""
    private var candidatePagePackage = ""
    private var candidatePagePayment: ParsedPayment? = null
    private var pendingPackageExit = ""
    private var candidatePageExitScheduled = false
    private var retry = 0
    private var destroyed = false
    private val checkPage = object : Runnable {
        override fun run() {
            scheduled = false
            val now = SystemClock.uptimeMillis()
            val elapsed = now - scheduledAt
            val quiet = now - lastPageEventAt
            if (lastPageEventAt >= scheduledAt && quiet < 110L && elapsed < 450L) {
                scheduled = true
                handler.postDelayed(this, minOf(110L - quiet, 450L - elapsed).coerceAtLeast(1L))
            } else {
                scheduledAt = 0L
                processPage()
            }
        }
    }
    private val dismissCandidateIfAppStayedAway = object : Runnable {
        override fun run() {
            val expected = pendingPackageExit
            pendingPackageExit = ""
            if (expected.isBlank() || currentPackage != expected || !::overlay.isInitialized) return
            val visible = runCatching { snapshot() }.getOrNull()
            if (visible?.pkg == expected && runtime.allows(expected, "accessibility") &&
                (overlay.candidateId == null || candidateStillOnPage(visible))) return
            currentPackage = ""
            resetPage()
            retry = 0
            lastObservedPageSignature = ""
            dismissActiveCandidate()
        }
    }
    private val dismissCandidateIfPageStayedAway = object : Runnable {
        override fun run() {
            candidatePageExitScheduled = false
            if (overlay.candidateId == null) return
            val visible = runCatching { snapshot() }.getOrNull()
            if (visible != null && candidateStillOnPage(visible)) {
                candidatePageSignature = pageSignature(visible)
                return
            }
            dismissActiveCandidate()
            resetPage()
            retry = 0
        }
    }
    /** Event-driven text reads are backed by a 300 ms accessibility tree poll. */
    private val pageMonitor = object : Runnable {
        override fun run() {
            if (destroyed) return
            if (!runtime.preferences.enabled || !runtime.preferences.pages) {
                lastObservedPageSignature = ""
                return
            }
            if (getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
                lastObservedPageSignature = ""
                handler.postDelayed(this, 850L)
                return
            }
            val visible = runCatching { snapshot() }.getOrNull()
            if (visible == null) {
                handler.postDelayed(this, PAGE_POLL_INTERVAL_MS)
                return
            }
            val pkg = visible.pkg
            val selected = pkg in PaymentApps.pagePackages && runtime.allows(pkg, "accessibility")
            val signature = if (selected) "$pkg|${visible.window}|${stablePageHash(visible.text)}|${visible.structure}" else ""
            val accessibilityPageChanged = signature != lastObservedPageSignature
            if (accessibilityPageChanged) {
                lastObservedPageSignature = signature
                if (selected) {
                    retry = 0
                    runtime.pagePoll(pkg, pageChanged = true, source = if (visible.text.isNotBlank()) "无障碍页面内容" else "无障碍页面结构")
                    lastPageEventAt = SystemClock.uptimeMillis()
                    schedule(100L)
                } else if (currentPackage.isNotBlank()) {
                    deferPackageExit()
                    if (overlay.candidateId == null && !candidateSaving()) {
                        resetPage()
                        retry = 0
                    }
                }
            }
            if (selected) {
                cancelPackageExit()
                if (overlay.candidateId != null) {
                    if (candidateStillOnPage(visible)) {
                        candidatePageSignature = pageSignature(visible)
                        cancelCandidatePageExit()
                    } else {
                        deferCandidatePageExit()
                    }
                }
                runtime.pagePoll(pkg)
            } else if (overlay.candidateId != null) {
                deferCandidatePageExit()
            }
            handler.postDelayed(this, PAGE_POLL_INTERVAL_MS)
        }
    }
    private val preferenceListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key in setOf("enabled", "pages", "packages", "ocr")) handler.post { applySwitch(showFeedback = key == "enabled" || key == "pages") }
    }
    private var shortcutTapPending = false
    private val shortcutSingleTap = Runnable {
        shortcutTapPending = false
        readCurrentPageFromShortcut()
    }
    private val shortcut = object : AccessibilityButtonController.AccessibilityButtonCallback() {
        override fun onClicked(controller: AccessibilityButtonController) = handleShortcutTap()
    }
    private fun handleShortcutTap() {
        if (!runtime.preferences.enabled) {
            overlay.showTip("请先在航小账开启自动记账，再使用快捷图标", force = true)
            return
        }
        if (shortcutTapPending) {
            handler.removeCallbacks(shortcutSingleTap)
            shortcutTapPending = false
            runtime.preferences.pages = !runtime.preferences.pages
        } else {
            shortcutTapPending = true
            handler.postDelayed(shortcutSingleTap, 300L)
        }
    }

    private fun readCurrentPageFromShortcut() {
        if (!runtime.preferences.enabled) {
            overlay.showTip("请先在航小账开启自动记账", force = true)
            return
        }
        if (!runtime.preferences.pages) {
            overlay.showTip("页面识别已关闭 · 双击悬浮图标开启", force = true)
            return
        }
        if (processing || ocrWorker?.isCompleted == false) {
            overlay.showTip("正在识别当前账单，请稍候", force = true)
            return
        }
        if (getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
            val message = "请先解锁手机，再读取当前账单页面。"
            runtime.reportPage(PageCapturePhase.WAITING, message)
            overlay.showTip(message, force = true)
            return
        }
        runtime.reportPage(PageCapturePhase.READING, "单击快捷图标，正在读取当前页面。")
        processPage(manual = true)
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        destroyed = false
        overlay = CaptureOverlay(this, ::readCurrentPageFromShortcut, ::confirmCandidate)
        CaptureRuntime.pageConnection(true)
        runtime.preferences.listen(preferenceListener)
        accessibilityButtonController.registerAccessibilityButtonCallback(shortcut, handler)
        scope.launch { AppearanceStore(this@PaymentAccessibilityService).settings.collect(overlay::setAppearance) }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            runtime.pageResults.collect { result ->
                if (!runtime.allows(result.input.packageName, result.input.source)) return@collect
                val item = result.candidate
                if (item == null) {
                    runtime.reportPage(PageCapturePhase.NOT_BILL, "未识别到完整交易信息，没有创建账单记录。", result.input.packageName)
                    return@collect
                }
                // Do not pop an old result over another app or another page.
                val snapshot = snapshot()
                if (result.input.sessionKey != session || snapshot?.pkg != result.input.packageName) return@collect
                val current = PaymentParser.parse(result.input.copy(source = "accessibility", text = snapshot.text))
                val recognized = PaymentParser.parse(result.input)
                val sameSnapshot = stablePageHash(snapshot.text) == result.input.originPageHash
                val sameBill = when {
                    result.input.source == "ocr" -> sameSnapshot && recognized != null &&
                        (current == null || current.amountCents == recognized.amountCents && current.type == recognized.type)
                    current != null && recognized != null -> sameRecognizedPage(current, recognized)
                    else -> sameSnapshot
                }
                if (!sameBill) return@collect
                runtime.reportPage(PageCapturePhase.RECOGNIZED,
                    if (item.duplicateOf != null) "发现相似账目；仍可重复入账。" else "已识别到账单，核对后直接入账。",
                    item.packageName)
                cancelPackageExit()
                cancelCandidatePageExit()
                candidatePagePackage = item.packageName
                candidatePagePayment = recognized
                candidatePageSignature = pageSignature(snapshot)
                if (overlay.candidateId != item.id) {
                    overlay.showCandidate(item)
                }
            }
        }
        applySwitch(showFeedback = true)
        if (!runtime.preferences.enabled || !runtime.preferences.pages) overlay.showTip("无障碍服务已连接 · 请在航小账开启页面识别，或双击悬浮图标开启", force = true)
    }

    private fun applySwitch(showFeedback: Boolean) {
        if (destroyed || !::overlay.isInitialized) return
        overlay.clear(); resetPage(); retry = 0
        candidatePageSignature = ""; candidatePagePackage = ""; candidatePagePayment = null
        pendingPackageExit = ""
        handler.removeCallbacks(dismissCandidateIfAppStayedAway)
        cancelCandidatePageExit()
        handler.removeCallbacks(pageMonitor)
        if (runtime.preferences.enabled && runtime.preferences.pages) {
            runtime.reportPage(PageCapturePhase.WAITING, "页面识别已开启 · 服务已连接，等待账单详情。", "")
            if (showFeedback) overlay.showTip("页面识别开启成功 · 无障碍服务已连接", force = true)
            schedule(300)
            handler.postDelayed(pageMonitor, 200L)
        } else {
            handler.removeCallbacks(checkPage); scheduled = false; scheduledAt = 0L
            lastObservedPageSignature = ""
            runtime.reportPage(PageCapturePhase.PAUSED, "页面识别已关闭，双击悬浮快捷图标可重新开启。", "")
            if (showFeedback) overlay.showTip("页面识别已关闭", force = true)
        }
    }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        if (destroyed || !::overlay.isInitialized) return
        if (event.eventType !in setOf(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED,
                AccessibilityEvent.TYPE_WINDOWS_CHANGED, AccessibilityEvent.TYPE_VIEW_SCROLLED,
                AccessibilityEvent.TYPE_VIEW_CLICKED, AccessibilityEvent.TYPE_VIEW_SELECTED, AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED)) return
        val pkg = event.packageName?.toString().orEmpty()
        if (pkg == packageName) {
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && event.className?.toString() == MainActivity::class.java.name) {
                overlay.clear(); currentPackage = ""; resetPage(); retry = 0
                candidatePageSignature = ""; candidatePagePackage = ""; candidatePagePayment = null
                cancelPackageExit(); cancelCandidatePageExit()
            }
            return // Feedback overlays must not cancel or trigger page reads.
        }
        if (!runtime.preferences.enabled || !runtime.preferences.pages) return
        val selectedPage = pkg in runtime.preferences.packages && pkg in PaymentApps.pagePackages
        if (!selectedPage) {
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                if (currentPackage.isNotBlank()) deferPackageExit()
                if (overlay.candidateId != null) deferCandidatePageExit()
            }
            return // Do not inspect or report ordinary apps, launchers, or system windows.
        }
        cancelPackageExit()
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || pkg != currentPackage) retry = 0
        runtime.pageEvent(pkg, when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> "窗口切换"
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> "页面内容更新"
            AccessibilityEvent.TYPE_WINDOWS_CHANGED -> "窗口变化"
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> "页面滚动"
            else -> "事件 ${event.eventType}"
        })
        lastPageEventAt = SystemClock.uptimeMillis()
        schedule(120)
    }
    private fun schedule(delay: Long) {
        if (destroyed) return
        val now = SystemClock.uptimeMillis()
        if (!scheduled) { scheduled = true; scheduledAt = now }
        handler.removeCallbacks(checkPage)
        val hasRecentEvent = lastPageEventAt >= scheduledAt
        val due = if (hasRecentEvent) minOf(lastPageEventAt + 110L, scheduledAt + 450L) else now + delay
        handler.postAtTime(checkPage, due.coerceAtLeast(now))
    }

    private fun resetPage() { lastIdentity = ""; session = UUID.randomUUID().toString() }

    private fun candidateSaving(): Boolean =
        runtime.pageStatus.value.phase == PageCapturePhase.SAVING || runtime.pageStatus.value.phase == PageCapturePhase.OCR

    private fun pageSignature(snapshot: Snapshot): String =
        "${snapshot.pkg}|${snapshot.window}|${stablePageHash(snapshot.text)}|${snapshot.structure}"

    private fun candidateStillOnPage(snapshot: Snapshot): Boolean {
        if (snapshot.pkg != candidatePagePackage) return false
        val currentSignature = pageSignature(snapshot)
        val expected = candidatePagePayment
        if (expected == null) return currentSignature == candidatePageSignature
        val current = PaymentParser.parse(PaymentInput(
            snapshot.pkg, "accessibility", "", snapshot.text, System.currentTimeMillis(), session, stablePageHash(snapshot.text)
        ))
        return current?.let { sameRecognizedPage(it, expected) } ?: (currentSignature == candidatePageSignature)
    }

    private fun dismissActiveCandidate() {
        cancelCandidatePageExit()
        candidatePageSignature = ""
        candidatePagePackage = ""
        candidatePagePayment = null
        if (::overlay.isInitialized) overlay.dismissResult()
    }

    private fun cancelCandidatePageExit() {
        candidatePageExitScheduled = false
        handler.removeCallbacks(dismissCandidateIfPageStayedAway)
    }

    private fun deferCandidatePageExit() {
        if (candidatePageExitScheduled) return
        candidatePageExitScheduled = true
        handler.postDelayed(dismissCandidateIfPageStayedAway, CANDIDATE_PAGE_EXIT_MS)
    }

    private fun deferPackageExit() {
        if (currentPackage.isBlank()) return
        pendingPackageExit = currentPackage
        handler.removeCallbacks(dismissCandidateIfAppStayedAway)
        handler.postDelayed(dismissCandidateIfAppStayedAway, STABLE_PAGE_EXIT_MS)
    }

    private fun cancelPackageExit() {
        pendingPackageExit = ""
        handler.removeCallbacks(dismissCandidateIfAppStayedAway)
    }

    private data class Snapshot(val pkg: String, val window: Int, val text: String, val structure: String)
    private fun snapshot(): Snapshot? {
        if (Build.VERSION.SDK_INT >= 33) clearCache()
        val appWindows = windows.filter { it.type == AccessibilityWindowInfo.TYPE_APPLICATION }
        val appWindow = appWindows.firstOrNull { it.isFocused } ?: appWindows.firstOrNull { it.isActive } ?: appWindows.firstOrNull()
        val root = appWindow?.root ?: rootInActiveWindow ?: return null
        try {
            val pkg = root.packageName?.toString().orEmpty()
            // Inspect only the package of other apps; never walk their contents.
            if (pkg !in PaymentApps.pagePackages || !runtime.allows(pkg, "accessibility")) return Snapshot(pkg, root.windowId, "", "")
            val page = readVisible(root)
            return Snapshot(pkg, root.windowId, page.first, page.second)
        } finally { recycle(root) }
    }
    private fun processPage(manual: Boolean = false) {
        if (processing) return
        if (!runtime.preferences.enabled || !runtime.preferences.pages ||
            getSystemService(KeyguardManager::class.java).isKeyguardLocked) return
        val snapshot = try { snapshot() } catch (_: RuntimeException) { null }
        if (snapshot == null) {
            val message = if (manual) "当前没有可读取的账单窗口，请返回已选支付应用后重试。" else "正在等待已选支付应用的页面稳定。"
            runtime.reportPage(if (manual) PageCapturePhase.UNREADABLE else PageCapturePhase.WAITING, message)
            if (manual) overlay.showTip(message, readAction = true)
            if (!manual && retry++ < 1) schedule(500)
            return
        }
        val pkg = snapshot.pkg
        if (!runtime.allows(pkg, "accessibility")) {
            val message = when {
                pkg !in PaymentApps.names -> "当前页面不是已选支付应用，未读取页面内容。"
                pkg !in PaymentApps.pagePackages -> "${PaymentApps.names.getValue(pkg)}暂不支持页面文字读取。"
                pkg !in runtime.preferences.packages -> "${PaymentApps.names.getValue(pkg)}未在自动记账设置中启用。"
                else -> "请在航小账开启页面识别。"
            }
            if (currentPackage.isNotBlank()) deferPackageExit()
            runtime.reportPage(if (manual) PageCapturePhase.UNREADABLE else PageCapturePhase.WAITING, message, pkg)
            if (manual) overlay.showTip(message)
            return
        }
        cancelPackageExit()
        if (pkg != currentPackage) {
            dismissActiveCandidate()
            currentPackage = pkg; resetPage()
        }
        if (PaymentParser.isTransactionListPage(snapshot.text)) {
            dismissActiveCandidate()
            resetPage()
            runtime.pageRead(pkg, snapshot.text.length)
            runtime.reportPage(PageCapturePhase.NOT_BILL, "当前是账单消息列表，打开单笔账单详情后再识别。", pkg)
            if (manual) overlay.showTip("当前是账单消息列表，请打开单笔账单详情后识别。")
            return
        }
        if (!manual && overlay.candidateId != null && pageSignature(snapshot) == candidatePageSignature) {
            return
        }
        val name = PaymentApps.names.getValue(pkg)
        runtime.pageRead(pkg, snapshot.text.length)
        val input = PaymentInput(pkg, "accessibility", "", snapshot.text, System.currentTimeMillis(), session, stablePageHash(snapshot.text))
        val parsed = PaymentParser.parse(input)
        if (manual && Build.VERSION.SDK_INT >= 30 && runtime.allows(pkg, "ocr")) {
            val fallback = parsed?.let { input.copy(eventKey = "page:$session:${it.pageIdentity(pkg)}") }
            startOcr(snapshot, fallback ?: input, name, fallback)
            return
        }
        if (parsed != null) {
            val identity = parsed.pageIdentity(pkg)
            if (identity == lastIdentity && !manual) return
            lastIdentity = identity
            val pageInput = input.copy(eventKey = "page:$session:$identity")
            runtime.reportPage(PageCapturePhase.SAVING, "已读取$name 账单，正在整理识别结果。", pkg)
            runtime.submit(pageInput)
            return
        }
        val possible = PaymentParser.possiblePage(pkg, snapshot.text)
        if (snapshot.text.isBlank()) {
            if (lastIdentity.isNotBlank() && overlay.candidateId == null && !candidateSaving()) resetPage()
            val message = "已连接$name，等待当前页面内容加载。"
            runtime.reportPage(if (manual) PageCapturePhase.UNREADABLE else PageCapturePhase.WAITING, message, pkg)
            if (manual) overlay.showTip("此页没有可读文字，可在自动记账设置中开启手动截图识别。")
            if (!manual && retry++ < 1) schedule(500)
        } else if (!possible) {
            if (lastIdentity.isNotBlank() && overlay.candidateId == null && !candidateSaving()) resetPage()
            runtime.reportPage(PageCapturePhase.NOT_BILL, "已读取$name 页面，等待打开已完成的单笔账单。", pkg)
            if (manual) overlay.showTip("当前是普通页面，请打开已完成的单笔账单详情。")
        } else {
            if (lastIdentity.isNotBlank() && overlay.candidateId == null && !candidateSaving()) resetPage()
            runtime.reportPage(PageCapturePhase.INCOMPLETE, "已读取$name 账单页面，但交易信息尚不完整。", pkg)
            if (manual) overlay.showTip("账单文字尚不完整，可在自动记账设置中开启手动截图识别。")
        }
    }

    @androidx.annotation.RequiresApi(30)
    private fun startOcr(
        snapshot: Snapshot,
        input: PaymentInput,
        name: String,
        fallbackInput: PaymentInput? = null
    ) {
        val pkg = snapshot.pkg
        val pageSession = session
        val eventAtStart = lastPageEventAt
        processing = true
        runtime.reportPage(PageCapturePhase.OCR, "正在本机识别$name 账单图片。", pkg)
        scope.launch {
            fun canContinue() = !destroyed && session == pageSession &&
                !getSystemService(KeyguardManager::class.java).isKeyguardLocked &&
                runtime.allows(pkg, "ocr") && samePage(snapshot)
            try {
                overlay.hiddenForScreenshot(true)
                val result = retryManualOcr(canContinue = ::canContinue) {
                    delay(120L)
                    if (!canContinue()) return@retryManualOcr null
                    val image = try {
                        screenshot(snapshot)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: RuntimeException) {
                        null
                    } ?: return@retryManualOcr null
                    // ML Kit may still hold the bitmap after the session deadline.
                    val worker = scope.async(start = CoroutineStart.UNDISPATCHED) {
                        try {
                            withContext(Dispatchers.Default) {
                                ChineseOcrEngine().use { it.recognizeReceipt(image) }
                            }
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            null
                        } finally {
                            image.recycle()
                        }
                    }
                    ocrWorker = worker
                    try {
                        val lines = worker.await() ?: return@retryManualOcr null
                        val text = ReceiptLayout().singlePaymentText(lines) ?: return@retryManualOcr null
                        val ocrInput = input.copy(source = "ocr", text = text)
                        val recognized = PaymentParser.parse(ocrInput) ?: return@retryManualOcr null
                        val identity = recognized.pageIdentity(pkg)
                        ocrInput.copy(eventKey = input.eventKey.ifBlank { "page:$pageSession:$identity" }) to identity
                    } finally {
                        worker.cancel()
                    }
                }
                when (result) {
                    is ManualOcrResult.Recognized -> {
                        val (ocrInput, identity) = result.value
                        if (input.eventKey.isBlank()) lastIdentity = identity
                        runtime.reportPage(PageCapturePhase.SAVING, "图片识别完成，正在整理识别结果。", pkg)
                        runtime.submit(ocrInput)
                    }
                    ManualOcrResult.TimedOut -> if (canContinue()) {
                        if (fallbackInput != null) {
                            runtime.reportPage(PageCapturePhase.SAVING, "截图识别超时，正在整理已读取的账单文字。", pkg)
                            runtime.submit(fallbackInput)
                        } else {
                            runtime.reportPage(PageCapturePhase.INCOMPLETE, "截图识别超时，请确认是单笔账单详情后重新点击。", pkg)
                        }
                        overlay.showTip("截图识别超时，可重新点击或改用相册选图", force = true)
                    }
                    ManualOcrResult.Stopped -> if (session == pageSession && runtime.allows(pkg, "ocr")) {
                        runtime.reportPage(PageCapturePhase.INCOMPLETE, "已离开原账单页面，识别已停止。", pkg)
                    }
                }
            } finally {
                processing = false
                overlay.hiddenForScreenshot(false)
                if (!destroyed && lastPageEventAt > eventAtStart && runtime.preferences.enabled && runtime.preferences.pages)
                    schedule(120)
            }
        }
    }

    private fun confirmCandidate(candidate: CaptureCandidate) {
        scope.launch {
            try {
                val draft = candidate.draft()
                val entry = TransactionEntity(candidate.id, candidate.type, candidate.amountCents, LocalDate.parse(draft.date).toEpochDay(),
                    candidate.category, candidate.merchant, transactionTime = draft.transactionTime, transactionZone = draft.transactionZone)
                withContext(Dispatchers.IO) { runtime.repository.confirmDirect(candidate, entry) }
                dismissActiveCandidate()
                runtime.reportPage(PageCapturePhase.RECOGNIZED, "账单已确认入账。", candidate.packageName)
                overlay.showTip("确认成功 · 账单已入账", force = true)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { overlay.setBusy(false); overlay.showTip("保存未完成，请返回航小账核对", force = true) }
        }
    }
    @OptIn(ExperimentalCoroutinesApi::class)
    @androidx.annotation.RequiresApi(30)
    private suspend fun screenshot(expected: Snapshot): Bitmap? = withTimeoutOrNull(1_200L) {
        suspendCancellableCoroutine { continuation ->
            val callback = object : TakeScreenshotCallback {
                override fun onSuccess(result: ScreenshotResult) {
                    val buffer = result.hardwareBuffer
                    var image: Bitmap? = null
                    try {
                        if (continuation.isActive && samePage(expected) && runtime.allows(expected.pkg, "ocr")) {
                            val hardware = Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                            try { image = hardware?.copy(Bitmap.Config.ARGB_8888, false) } finally { hardware?.recycle() }
                        }
                    } catch (_: RuntimeException) { image?.recycle(); image = null }
                    finally { buffer.close() }
                    val captured = image
                    if (continuation.isActive) continuation.resume(captured) { captured?.recycle() } else captured?.recycle()
                }
                override fun onFailure(errorCode: Int) {
                    if (continuation.isActive) continuation.resume(null)
                }
            }
            if (!samePage(expected)) { continuation.resume(null); return@suspendCancellableCoroutine }
            if (Build.VERSION.SDK_INT >= 34) takeScreenshotOfWindow(expected.window, mainExecutor, callback)
            else takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, callback)
        }
    }
    private fun samePage(expected: Snapshot): Boolean = snapshot()?.let {
        it.pkg == expected.pkg && it.window == expected.window && stablePageHash(it.text) == stablePageHash(expected.text) && it.structure == expected.structure
    } == true

    private fun stablePageHash(text: String): String = fingerprint(text.lineSequence().map { it.trim() }
        .filter { it.isNotEmpty() && !Regex("^(?:[0-2]?\\d:[0-5]\\d(?::[0-5]\\d)?|\\d{1,3}%)$").matches(it) }
        .joinToString("\n"))

    private fun sameRecognizedPage(current: ParsedPayment, recognized: ParsedPayment): Boolean {
        if (current.amountCents != recognized.amountCents || current.type != recognized.type || current.kind != recognized.kind) return false
        if (current.tradeId.isNotBlank() && recognized.tradeId.isNotBlank() && current.tradeId != recognized.tradeId) return false
        if (current.merchant.isNotBlank() && recognized.merchant.isNotBlank() && !current.merchant.equals(recognized.merchant, ignoreCase = true)) return false
        return !current.exactTime || !recognized.exactTime || kotlin.math.abs(current.occurredAt - recognized.occurredAt) <= 60_000
    }

    private fun readVisible(root: AccessibilityNodeInfo): Pair<String, String> {
        val result = StringBuilder()
        val structure = StringBuilder()
        var visited = 0
        fun visit(node: AccessibilityNodeInfo, depth: Int) {
            if (++visited > 700 || depth > 40 || result.length > 12000 || node.isPassword) return
            if (structure.length < 6000) {
                val className = node.className?.toString()?.substringAfterLast('.') ?: "?"
                val id = node.viewIdResourceName?.substringAfterLast('/')?.take(48).orEmpty()
                structure.append(className).append('#').append(id).append(':').append(node.childCount).append('|')
            }
            // Invisible containers can have visible WebView descendants; do not prune their children.
            if (node.isVisibleToUser) {
                if (node.isEditable) { result.append("发送消息\n"); return }
                listOfNotNull(node.text, node.contentDescription).map(CharSequence::toString).distinct().forEach {
                    if (it.isNotBlank()) result.append(it.take(1000)).append('\n')
                }
            }
            for (i in 0 until minOf(node.childCount, 100)) {
                if (visited >= 700 || result.length > 12000) break
                val child = node.getChild(i) ?: continue
                try { visit(child, depth + 1) } finally { recycle(child) }
            }
        }
        visit(root, 0)
        return result.toString().take(12001) to fingerprint(structure.toString())
    }
    @Suppress("DEPRECATION") private fun recycle(node: AccessibilityNodeInfo) { node.recycle() }
    override fun onInterrupt() { if (::overlay.isInitialized) overlay.clear(); schedule(400) }
    override fun onUnbind(intent: Intent?): Boolean {
        if (::overlay.isInitialized) overlay.clear()
        Toast.makeText(this, "航小账：页面识别已关闭，服务已断开", Toast.LENGTH_SHORT).show()
        return super.onUnbind(intent)
    }
    override fun onDestroy() {
        destroyed = true
        runtime.preferences.unlisten(preferenceListener)
        runCatching { accessibilityButtonController.unregisterAccessibilityButtonCallback(shortcut) }
        handler.removeCallbacksAndMessages(null); scheduled = false; scheduledAt = 0L; shortcutTapPending = false

        if (::overlay.isInitialized) overlay.clear()
        scope.cancel(); CaptureRuntime.pageConnection(false)
        runtime.reportPage(PageCapturePhase.DISCONNECTED, "页面识别已断开，请使用悬浮快捷图标或系统设置重新开启。", "")
        runtime.refreshStatusNotification()
        super.onDestroy()
    }

    private companion object {
        const val PAGE_POLL_INTERVAL_MS = 300L
        const val STABLE_PAGE_EXIT_MS = 600L
        const val CANDIDATE_PAGE_EXIT_MS = 400L
    }
}
