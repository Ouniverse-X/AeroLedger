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
import cn.edu.buaa.ledger.data.AppearanceStore
import cn.edu.buaa.ledger.data.TransactionEntity
import cn.edu.buaa.ledger.recognition.ChineseOcrEngine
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
    private var lastOcr = -30_000L
    private var processing = false
    private var scheduled = false
    private var scheduledAt = 0L
    private var scheduledForceOcr = false
    private var lastPageEventAt = 0L
    private var lastObservedPageSignature = ""
    private var lastVisualSignature = ""
    private var lastVisualProbeAt = 0L
    private var screenshotRetryAfter = 0L
    private var visualProbeInFlight = false
    private var pendingVisualFrame: Bitmap? = null
    private var pendingVisualSnapshot: Snapshot? = null
    private var forceOcrPending = false
    private var candidatePageSignature = ""
    private var candidatePagePackage = ""
    private var candidatePagePayment: ParsedPayment? = null
    private val shownCandidateIds = linkedSetOf<String>()
    private val shownCandidateKeys = linkedSetOf<String>()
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
                val forceOcr = scheduledForceOcr
                scheduledForceOcr = false
                processPage(forceOcr = forceOcr)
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
            lastVisualSignature = ""
            forceOcrPending = false
            clearPendingVisualFrame()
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
        }
    }
    /** Event-driven reads are backed by a 300 ms tree poll and a 600 ms visual fallback. */
    private val pageMonitor = object : Runnable {
        override fun run() {
            if (destroyed) return
            if (!runtime.preferences.enabled || !runtime.preferences.pages) {
                lastObservedPageSignature = ""
                lastVisualSignature = ""
                return
            }
            if (getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
                lastObservedPageSignature = ""
                lastVisualSignature = ""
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
                    schedule(100L, forceOcr = true)
                } else if (currentPackage.isNotBlank()) {
                    deferPackageExit()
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
                if (!accessibilityPageChanged) probeVisualPage(visible)
                if (forceOcrPending && !processing && SystemClock.elapsedRealtime() - lastOcr >= AUTO_OCR_INTERVAL_MS) {
                    forceOcrPending = false
                    schedule(1L, forceOcr = true)
                }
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
        override fun onClicked(controller: AccessibilityButtonController) {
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
        if (processing) {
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
        overlay = CaptureOverlay(this, { processPage(manual = true) }, ::confirmCandidate)
        CaptureRuntime.pageConnection(true)
        runtime.preferences.listen(preferenceListener)
        accessibilityButtonController.registerAccessibilityButtonCallback(shortcut, handler)
        scope.launch { AppearanceStore(this@PaymentAccessibilityService).settings.collect(overlay::setAppearance) }
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            runtime.pageResults.collect { result ->
                if (!runtime.allows(result.input.packageName, result.input.source)) return@collect
                val item = result.candidate
                if (item == null) {
                    runtime.reportPage(PageCapturePhase.ERROR, "未能保存识别结果，请在航小账检查账本。")
                    return@collect
                }
                // Do not pop an old result over another app or another page.
                val snapshot = snapshot()
                if (result.input.sessionKey != session || snapshot?.pkg != result.input.packageName) return@collect
                val current = PaymentParser.parse(result.input.copy(text = snapshot.text))
                val recognized = PaymentParser.parse(result.input)
                val sameBill = if (current != null && recognized != null)
                    sameRecognizedPage(current, recognized)
                else stablePageHash(snapshot.text) == result.input.originPageHash
                if (!sameBill) return@collect
                if (item.status == "pending") {
                    val displayKey = candidateDisplayKey(item, recognized, result.input.originPageHash)
                    if (overlay.candidateId != item.id &&
                        (item.id in shownCandidateIds || displayKey in shownCandidateKeys)) return@collect
                    runtime.reportPage(PageCapturePhase.RECOGNIZED, "已识别到账单，等待你核对后入账。", item.packageName)
                    cancelPackageExit()
                    cancelCandidatePageExit()
                    candidatePagePackage = item.packageName
                    candidatePagePayment = recognized
                    candidatePageSignature = pageSignature(snapshot)
                    shownCandidateIds += item.id
                    shownCandidateKeys += displayKey
                    if (shownCandidateIds.size > 32) shownCandidateIds.remove(shownCandidateIds.first())
                    if (shownCandidateKeys.size > 32) shownCandidateKeys.remove(shownCandidateKeys.first())
                    if (overlay.candidateId != item.id) {
                        overlay.showCandidate(item)
                    }
                } else {
                    val message = when (item.status) {
                        "confirmed" -> "这笔账单已经入账，不会重复添加。"
                        "ignored" -> "这笔账单已忽略，不会重复添加。"
                        else -> "这笔账单已在待确认列表，不会重复添加。"
                    }
                    runtime.reportPage(PageCapturePhase.DUPLICATE, message, item.packageName)
                    overlay.showTip(message)
                }
            }
        }
        applySwitch(showFeedback = true)
        if (!runtime.preferences.enabled || !runtime.preferences.pages) overlay.showTip("无障碍服务已连接 · 请在航小账开启页面识别，或双击悬浮图标开启", force = true)
    }

    private fun applySwitch(showFeedback: Boolean) {
        if (destroyed || !::overlay.isInitialized) return
        overlay.clear(); resetPage(); retry = 0
        clearPendingVisualFrame(); lastVisualSignature = ""; lastVisualProbeAt = 0L; forceOcrPending = false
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
            scheduledForceOcr = false; forceOcrPending = false; visualProbeInFlight = false
            lastObservedPageSignature = ""
            lastVisualSignature = ""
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
        schedule(120, forceOcr = true)
    }
    private fun schedule(delay: Long, forceOcr: Boolean = false) {
        if (destroyed) return
        scheduledForceOcr = scheduledForceOcr || forceOcr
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
            snapshot.pkg, "accessibility", "", "", snapshot.text, System.currentTimeMillis(), session, stablePageHash(snapshot.text)
        ))
        return current?.let { sameRecognizedPage(it, expected) } ?: (currentSignature == candidatePageSignature)
    }

    private fun candidateDisplayKey(candidate: CaptureCandidate, parsed: ParsedPayment?, pageHash: String): String {
        val trade = candidate.tradeKey ?: parsed?.tradeId?.takeIf(String::isNotBlank)
        if (trade != null) return candidate.packageName + "|" + trade
        val merchant = parsed?.merchant?.ifBlank { candidate.merchant } ?: candidate.merchant
        val time = if (candidate.exactTime) candidate.occurredAt.toString() else pageHash
        return fingerprint(listOf(candidate.packageName, candidate.amountCents, candidate.type, candidate.kind, merchant, time)
            .joinToString("|"))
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
    private fun processPage(manual: Boolean = false, forceOcr: Boolean = false) {
        if (processing) {
            if (forceOcr && !manual) forceOcrPending = true
            return
        }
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
            if (currentPackage.isNotBlank()) clearPendingVisualFrame()
            dismissActiveCandidate()
            currentPackage = pkg; resetPage()
        }
        if (!manual && overlay.candidateId != null && pageSignature(snapshot) == candidatePageSignature) {
            return
        }
        var visualFrame = if (forceOcr) takePendingVisualFrame(snapshot) else null
        val name = PaymentApps.names.getValue(pkg)
        runtime.pageRead(pkg, snapshot.text.length)
        val input = PaymentInput(pkg, "accessibility", "", "", snapshot.text, System.currentTimeMillis(), session, stablePageHash(snapshot.text))
        val parsed = PaymentParser.parse(input)
        if (parsed != null) {
            val identity = parsed.pageIdentity(pkg)
            if (identity == lastIdentity && !manual) { visualFrame?.recycle(); return }
            lastIdentity = identity
            runtime.reportPage(PageCapturePhase.SAVING, "已读取$name 账单，正在保存待确认结果。", pkg)
            val pageInput = input.copy(eventKey = "page:$session:$identity")
            runtime.submit(pageInput)
            if (!parsed.exactTime || parsed.merchant.isBlank()) {
                val frame = visualFrame; visualFrame = null
                startOcr(snapshot, pageInput, pkg, name, manual, visualFrame = frame)
            }
            visualFrame?.recycle()
            return
        }
        val possible = PaymentParser.possiblePage(pkg, snapshot.text)
        if (snapshot.text.isBlank()) {
            if (lastIdentity.isNotBlank() && overlay.candidateId == null && !candidateSaving()) resetPage()
            val message = "已连接$name，等待当前页面内容加载。"
            runtime.reportPage(if (manual) PageCapturePhase.UNREADABLE else PageCapturePhase.WAITING, message, pkg)
            if (manual) overlay.showTip("此页暂未提供可读文字；若这是账单详情，可尝试本机截图识别。", readAction = true)
            if (!manual && retry++ < 1) schedule(500)
            if (manual || forceOcr) {
                val frame = visualFrame; visualFrame = null
                startOcr(snapshot, input, pkg, name, manual, forceOcr, frame)
            }
        } else if (!possible) {
            if (lastIdentity.isNotBlank() && overlay.candidateId == null && !candidateSaving()) resetPage()
            runtime.reportPage(PageCapturePhase.NOT_BILL, "已读取$name 页面，等待打开已完成的单笔账单。", pkg)
            if (manual) overlay.showTip("当前是普通页面，请打开已完成的单笔账单详情。")
        } else {
            if (lastIdentity.isNotBlank() && overlay.candidateId == null && !candidateSaving()) resetPage()
            runtime.reportPage(PageCapturePhase.INCOMPLETE, "已读取$name 账单页面，但交易信息尚不完整。", pkg)
            if (manual) overlay.showTip("账单信息尚不完整，可开启截图识别或稍后重试。", readAction = true)
        }
        if (!manual && !possible && !forceOcr) { visualFrame?.recycle(); return }
        if (snapshot.text.isNotBlank()) {
            val frame = visualFrame; visualFrame = null
            startOcr(snapshot, input, pkg, name, manual, forceOcr, frame)
        }
        visualFrame?.recycle()
    }

    private fun startOcr(
        snapshot: Snapshot,
        input: PaymentInput,
        pkg: String,
        name: String,
        manual: Boolean,
        forceOcr: Boolean = false,
        visualFrame: Bitmap? = null
    ) {
        if (!runtime.allows(pkg, "ocr")) {
            visualFrame?.recycle()
            if (manual) overlay.showTip("请先在自动记账设置中开启离线截图补充", force = true)
            return
        }
        if (Build.VERSION.SDK_INT < 30) { visualFrame?.recycle(); return }
        if (!manual && forceOcr && visualFrame == null && visualProbeInFlight) {
            forceOcrPending = true
            return
        }
        if (SystemClock.elapsedRealtime() - lastOcr < if (manual) 1000L else AUTO_OCR_INTERVAL_MS) {
            visualFrame?.recycle()
            if (!manual && forceOcr) forceOcrPending = true
            return
        }
        forceOcrPending = false
        lastOcr = SystemClock.elapsedRealtime()
        val pageSession = session
        val eventAtStart = lastPageEventAt
        processing = true
        runtime.reportPage(PageCapturePhase.OCR, "正在本机识别$name 账单图片。", pkg)
        scope.launch {
            var bitmap: Bitmap? = visualFrame
            try {
                if (bitmap == null) {
                    overlay.hiddenForScreenshot(true)
                    val retryDelay = (screenshotRetryAfter - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                    if (retryDelay > 0L) delay(retryDelay)
                    val sinceLastProbe = SystemClock.elapsedRealtime() - lastVisualProbeAt
                    if (sinceLastProbe < VISUAL_POLL_INTERVAL_MS) delay(VISUAL_POLL_INTERVAL_MS - sinceLastProbe)
                    delay(120)
                    bitmap = screenshot(snapshot)
                }
                val image = bitmap ?: run {
                    if (runtime.pageStatus.value.phase == PageCapturePhase.OCR)
                        runtime.reportPage(PageCapturePhase.INCOMPLETE, "页面已变化或截图未完成，请重新打开账单详情。", pkg)
                    return@launch
                }
                val capturedVisualSignature = visualFingerprint(image)
                val lines = withContext(Dispatchers.Default) { ChineseOcrEngine().use { it.recognizeReceipt(image) } }
                if (!samePage(snapshot) || session != pageSession || !runtime.allows(pkg, "ocr")) return@launch
                if (snapshot.text.isBlank() || !PaymentParser.possiblePage(pkg, snapshot.text)) {
                    val currentFrame = screenshot(snapshot, silent = true)
                    if (currentFrame != null) {
                        val currentVisualSignature = visualFingerprint(currentFrame)
                        currentFrame.recycle()
                        lastVisualSignature = currentVisualSignature
                        if (visualDistance(capturedVisualSignature, currentVisualSignature) >= VISUAL_CHANGE_THRESHOLD) return@launch
                    }
                }
                val text = lines.sortedWith(compareBy({ it.top }, { it.left })).joinToString("\n") { it.text }.take(12001)
                val ocrInput = input.copy(source = "ocr", text = text)
                val recognized = PaymentParser.parse(ocrInput)
                if (recognized != null) {
                    val identity = recognized.pageIdentity(pkg)
                    val eventKey = input.eventKey.ifBlank { "page:$pageSession:$identity" }
                    if (input.eventKey.isBlank()) lastIdentity = identity
                    runtime.reportPage(PageCapturePhase.SAVING, "图片识别完成，正在保存待确认结果。", pkg)
                    runtime.submit(ocrInput.copy(eventKey = eventKey))
                } else {
                    runtime.reportPage(PageCapturePhase.INCOMPLETE, "图片未识别到唯一的已完成交易，请打开单笔账单详情。", pkg)
                    if (manual) overlay.showTip("未识别到完整账单 · 请打开单笔交易详情", force = true)
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                runtime.reportPage(PageCapturePhase.ERROR, "页面识图失败或受系统保护，可改用相册选图。", pkg)
                if (manual) overlay.showTip("当前页面无法识图，可使用相册选图", force = true)
            } finally {
                bitmap?.recycle(); processing = false; overlay.hiddenForScreenshot(false)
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
                withContext(Dispatchers.IO) { runtime.repository.confirm(candidate.id, entry) }
                dismissActiveCandidate()
                runtime.reportPage(PageCapturePhase.RECOGNIZED, "账单已确认入账。", candidate.packageName)
                overlay.showTip("确认成功 · 账单已入账", force = true)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { overlay.setBusy(false); overlay.showTip("保存未完成，请返回航小账核对", force = true) }
        }
    }
    @OptIn(ExperimentalCoroutinesApi::class)
    @androidx.annotation.RequiresApi(30)
    private suspend fun screenshot(expected: Snapshot, silent: Boolean = false): Bitmap? = withTimeoutOrNull(5000) {
        suspendCancellableCoroutine { continuation ->
            val callback = object : TakeScreenshotCallback {
                override fun onSuccess(result: ScreenshotResult) {
                    screenshotRetryAfter = 0L
                    val buffer = result.hardwareBuffer
                    var image: Bitmap? = null
                    try {
                        if (samePage(expected) && runtime.allows(expected.pkg, "ocr")) {
                            val hardware = Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                            try { image = hardware?.copy(Bitmap.Config.ARGB_8888, false) } finally { hardware?.recycle() }
                        }
                    } catch (_: RuntimeException) { image?.recycle(); image = null }
                    finally { buffer.close() }
                    val captured = image
                    if (continuation.isActive) continuation.resume(captured) { captured?.recycle() } else captured?.recycle()
                }
                override fun onFailure(errorCode: Int) {
                    if (errorCode == AccessibilityService.ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT)
                        screenshotRetryAfter = SystemClock.elapsedRealtime() + SCREENSHOT_RETRY_DELAY_MS
                    if (!silent) {
                        runtime.reportPage(PageCapturePhase.ERROR, "系统未允许当前页面截图（$errorCode）。", expected.pkg)
                        overlay.showTip("系统未允许此页截图（$errorCode）", force = true)
                    }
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

    private fun probeVisualPage(expected: Snapshot) {
        if (Build.VERSION.SDK_INT < 30 || !runtime.allows(expected.pkg, "ocr") || processing || visualProbeInFlight ||
            scheduledForceOcr || overlay.candidateId != null) return
        val now = SystemClock.elapsedRealtime()
        if (now < screenshotRetryAfter || now - lastVisualProbeAt < VISUAL_POLL_INTERVAL_MS) return
        lastVisualProbeAt = now
        visualProbeInFlight = true
        scope.launch {
            var frame: Bitmap? = null
            try {
                frame = screenshot(expected, silent = true)
                val image = frame ?: return@launch
                val signature = visualFingerprint(image)
                val previous = lastVisualSignature
                val changed = previous.isBlank() || visualDistance(previous, signature) >= VISUAL_CHANGE_THRESHOLD
                if (!runtime.preferences.enabled || !runtime.preferences.pages || !runtime.allows(expected.pkg, "ocr")) return@launch
                if (changed) {
                    lastVisualSignature = signature
                    clearPendingVisualFrame()
                    pendingVisualFrame = image
                    pendingVisualSnapshot = expected
                    frame = null
                    runtime.pagePoll(expected.pkg, pageChanged = true, source = "屏幕画面变化")
                    lastPageEventAt = SystemClock.uptimeMillis()
                    schedule(100L, forceOcr = true)
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                // Accessibility text and events remain active if visual probing is unavailable.
            } finally {
                frame?.recycle()
                visualProbeInFlight = false
            }
        }
    }

    private fun visualFingerprint(bitmap: Bitmap): String {
        val grid = VISUAL_GRID_SIZE
        val top = (bitmap.height * 0.08f).toInt()
        val bottom = (bitmap.height * 0.92f).toInt().coerceAtLeast(top + 1)
        val signature = StringBuilder(grid * grid)
        for (row in 0 until grid) {
            val y = (top + (bottom - top) * (row + 0.5f) / grid).toInt().coerceIn(0, bitmap.height - 1)
            for (column in 0 until grid) {
                val x = ((column + 0.5f) * bitmap.width / grid).toInt().coerceIn(0, bitmap.width - 1)
                val color = bitmap.getPixel(x, y)
                val red = (android.graphics.Color.red(color) shr 5) and 0x07
                val green = (android.graphics.Color.green(color) shr 5) and 0x07
                val blue = (android.graphics.Color.blue(color) shr 5) and 0x07
                signature.append(((red shl 6) or (green shl 3) or blue).toChar())
            }
        }
        return signature.toString()
    }

    private fun visualDistance(first: String, second: String): Int {
        if (first.length != second.length) return Int.MAX_VALUE
        return first.indices.count { first[it] != second[it] }
    }

    private fun takePendingVisualFrame(expected: Snapshot): Bitmap? {
        val frame = pendingVisualFrame ?: return null
        val origin = pendingVisualSnapshot
        pendingVisualFrame = null
        pendingVisualSnapshot = null
        if (origin == null || origin.pkg != expected.pkg || origin.window != expected.window ||
            origin.structure != expected.structure || stablePageHash(origin.text) != stablePageHash(expected.text)) {
            frame.recycle()
            return null
        }
        return frame
    }

    private fun clearPendingVisualFrame() {
        pendingVisualFrame?.recycle()
        pendingVisualFrame = null
        pendingVisualSnapshot = null
    }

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
        clearPendingVisualFrame()
        runtime.preferences.unlisten(preferenceListener)
        runCatching { accessibilityButtonController.unregisterAccessibilityButtonCallback(shortcut) }
        handler.removeCallbacksAndMessages(null); scheduled = false; scheduledAt = 0L; scheduledForceOcr = false; shortcutTapPending = false

        if (::overlay.isInitialized) overlay.clear()
        scope.cancel(); CaptureRuntime.pageConnection(false)
        runtime.reportPage(PageCapturePhase.DISCONNECTED, "页面识别已断开，请使用悬浮快捷图标或系统设置重新开启。", "")
        runtime.refreshStatusNotification()
        super.onDestroy()
    }

    private companion object {
        const val PAGE_POLL_INTERVAL_MS = 300L
        const val VISUAL_POLL_INTERVAL_MS = 600L
        const val AUTO_OCR_INTERVAL_MS = 600L
        const val SCREENSHOT_RETRY_DELAY_MS = 500L
        const val STABLE_PAGE_EXIT_MS = 600L
        const val CANDIDATE_PAGE_EXIT_MS = 400L
        const val VISUAL_GRID_SIZE = 12
        const val VISUAL_CHANGE_THRESHOLD = 10
    }
}
