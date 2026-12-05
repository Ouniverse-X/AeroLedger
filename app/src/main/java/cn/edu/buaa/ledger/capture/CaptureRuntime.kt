package cn.edu.buaa.ledger.capture

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import cn.edu.buaa.ledger.LedgerApp
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class CapturePreferences(context: Context) {
    private val prefs = context.getSharedPreferences("auto_capture", Context.MODE_PRIVATE)
    init {
        if (!prefs.getBoolean("ocr_default_enabled_v1", false)) {
            prefs.edit().putBoolean("ocr", true).putBoolean("ocr_default_enabled_v1", true).apply()
        }
    }
    var enabled: Boolean
        get() = prefs.getBoolean("enabled", false)
        set(value) { prefs.edit().putBoolean("enabled", value).apply() }
    var pages: Boolean
        get() = prefs.getBoolean("pages", false)
        set(value) { prefs.edit().putBoolean("pages", value).apply() }
    fun listen(listener: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.registerOnSharedPreferenceChangeListener(listener)
    fun unlisten(listener: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.unregisterOnSharedPreferenceChangeListener(listener)
    var ocr: Boolean
        get() = prefs.getBoolean("ocr", true)
        set(value) { prefs.edit().putBoolean("ocr", value).apply() }
    var keepAlive: Boolean
        get() = prefs.getBoolean("keep_alive", false)
        set(value) { prefs.edit().putBoolean("keep_alive", value).apply() }
    var packages: Set<String>
        get() = prefs.getStringSet("packages", setOf("com.tencent.mm", "com.eg.android.AlipayGphone"))!!.toSet()
        set(value) { prefs.edit().putStringSet("packages", value.toSet()).apply() }
    var diagnostic: String
        get() = prefs.getString("diagnostic", "尚未读取账单；开启页面识别后，请打开微信或支付宝的单笔账单详情。").orEmpty()
        set(value) { prefs.edit().putString("diagnostic", value).apply() }
    var lastCapture: Long
        get() = prefs.getLong("last_capture", 0)
        set(value) { prefs.edit().putLong("last_capture", value).apply() }
}

class CaptureRuntime(private val app: LedgerApp) {
    val preferences = CapturePreferences(app)
    val repository by lazy { CaptureRepository(app.repository) }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = Channel<PaymentInput>(64)
    private val page = MutableStateFlow(PageCaptureStatus())
    val pageStatus = page.asStateFlow()
    private val results = MutableSharedFlow<PageCaptureOutcome>(extraBufferCapacity = 16)
    val pageResults = results.asSharedFlow()

    fun pageEvent(pkg: String, eventType: String) {
        page.update { it.copy(packageName = pkg, lastEventAt = System.currentTimeMillis(), lastEventType = eventType) }
    }
    fun pagePoll(pkg: String, pageChanged: Boolean = false, source: String = "无障碍文字指纹") {
        val now = System.currentTimeMillis()
        page.update {
            it.copy(packageName = pkg, lastPollAt = if (now - it.lastPollAt >= 2_000L || pageChanged) now else it.lastPollAt,
                lastPageChangeAt = if (pageChanged) now else it.lastPageChangeAt,
                lastPageChangeSource = if (pageChanged) source else it.lastPageChangeSource)
        }
    }
    fun pageRead(pkg: String, count: Int) {
        page.update { it.copy(packageName = pkg, lastReadAt = System.currentTimeMillis(), characters = count) }
    }
    fun reportPage(phase: PageCapturePhase, message: String, pkg: String = page.value.packageName) {
        val changed = page.value.phase != phase || page.value.message != message
        page.update { it.copy(phase = phase, message = message, packageName = pkg) }
        if (changed) { preferences.diagnostic = message; refreshStatusNotification() }
    }
    fun refreshStatusNotification() {
        CaptureStatusNotifications.refresh(app, page.value,
            preferences.enabled && preferences.pages && pageConnected.value || foregroundRunning.value)
    }

    init {
        scope.launch {
            for (input in queue) {
                if (!allows(input.packageName, input.source)) continue
                try {
                    app.ensureInitialized()
                    val candidate = repository.preview(input)
                    if (candidate != null) {
                        preferences.lastCapture = System.currentTimeMillis()
                        preferences.diagnostic = if (candidate.duplicateOf != null)
                            "识别到相似账目；仍可重复入账。" else "已识别到账单，请核对后入账。"
                    }
                    results.emit(PageCaptureOutcome(input, candidate, candidate != null))
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) {
                    preferences.diagnostic = "识别结果暂不可用，请手动核对账单。"
                    reportPage(PageCapturePhase.ERROR, preferences.diagnostic)
                }
            }
        }
    }

    fun allows(pkg: String, source: String): Boolean = preferences.enabled && preferences.pages &&
        pkg in PaymentApps.pagePackages && pkg in preferences.packages && source in setOf("accessibility", "ocr") &&
        (source != "ocr" || preferences.ocr)

    fun submit(input: PaymentInput) {
        if (!allows(input.packageName, input.source)) return
        if (queue.trySend(input).isFailure) preferences.diagnostic = "识别事件过多，部分交易可能遗漏，请手动核对账单。"
    }

    companion object {
        fun accessibilityAccess(context: Context): Boolean {
            val component = ComponentName(context, PaymentAccessibilityService::class.java)
            return Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                .orEmpty().split(':').any { ComponentName.unflattenFromString(it) == component }
        }
        private val pageState = MutableStateFlow(false)
        val pageConnected = pageState.asStateFlow()
        internal fun pageConnection(value: Boolean) { pageState.value = value }
        private val foregroundState = MutableStateFlow(false)
        val foregroundRunning = foregroundState.asStateFlow()
        internal fun foregroundConnection(value: Boolean) { foregroundState.value = value }
    }
}
