package cn.edu.buaa.ledger.capture

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import cn.edu.buaa.ledger.LedgerApp
import cn.edu.buaa.ledger.MainActivity
import cn.edu.buaa.ledger.R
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
    var enabled: Boolean
        get() = prefs.getBoolean("enabled", false)
        set(value) { prefs.edit().putBoolean("enabled", value).apply() }
    var pages: Boolean
        get() = prefs.getBoolean("pages", false)
        set(value) { prefs.edit().putBoolean("pages", value).apply() }
    var notifications: Boolean
        get() = prefs.getBoolean("notification_capture", false)
        set(value) { prefs.edit().putBoolean("notification_capture", value).apply() }
    fun listen(listener: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.registerOnSharedPreferenceChangeListener(listener)
    fun unlisten(listener: SharedPreferences.OnSharedPreferenceChangeListener) = prefs.unregisterOnSharedPreferenceChangeListener(listener)
    var ocr: Boolean
        get() = prefs.getBoolean("ocr", false)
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
                    val created = repository.collect(input)
                    val receipt = repository.dao.receipt(input.eventKey)
                    val candidate = receipt?.let { repository.dao.candidate(it.candidateId) }
                    if (created) {
                        preferences.lastCapture = System.currentTimeMillis()
                        preferences.diagnostic = "已识别到账单，请核对后入账。"
                        notifyCandidate(candidate?.id)
                    }
                    if (input.source != "notification") results.emit(PageCaptureOutcome(input, candidate, created))
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) {
                    preferences.diagnostic = "候选账单保存失败，请打开应用检查本地账本；仍可手动记账。"
                    if (input.source != "notification") reportPage(PageCapturePhase.ERROR, preferences.diagnostic)
                }
            }
        }
    }

    fun allows(pkg: String, source: String): Boolean = preferences.enabled && pkg in PaymentApps.names &&
        pkg in preferences.packages && (source == "notification" && preferences.notifications || source != "notification" && preferences.pages &&
            pkg in PaymentApps.pagePackages && (source != "ocr" || preferences.ocr))

    fun submit(input: PaymentInput) {
        if (!allows(input.packageName, input.source)) return
        if (queue.trySend(input).isFailure) preferences.diagnostic = "识别事件过多，部分交易可能遗漏，请手动核对账单。"
    }

    fun requestReconnect() {
        if (!preferences.enabled || !preferences.notifications || !notificationAccess(app)) return
        runCatching { NotificationListenerService.requestRebind(ComponentName(app, PaymentNotificationService::class.java)) }
            .onFailure { preferences.diagnostic = "通知监听重连失败，请在系统通知使用权中关闭后重新开启。" }
    }

    private fun notifyCandidate(candidateId: String?) {
        if (!NotificationManagerCompat.from(app).areNotificationsEnabled()) return
        val manager = app.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CANDIDATE_CHANNEL, "待确认账单", NotificationManager.IMPORTANCE_DEFAULT))
        val intent = Intent(app, MainActivity::class.java).putExtra("open_capture", true).putExtra("capture_candidate", candidateId)
        val pending = PendingIntent.getActivity(app, 8101, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        try {
            // Keep financial details off the lock screen.
            manager.notify(8101, NotificationCompat.Builder(app, CANDIDATE_CHANNEL).setSmallIcon(R.drawable.ic_notification)
                .setContentTitle("有新的待确认账单").setContentText("点此打开航小账核对后入账")
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setContentIntent(pending).setAutoCancel(true).build())
        } catch (_: SecurityException) { /* Candidates remain accessible without notification permission. */ }
    }

    companion object {
        const val CANDIDATE_CHANNEL = "capture_candidates"
        fun notificationAccess(context: Context): Boolean = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
        fun accessibilityAccess(context: Context): Boolean {
            val component = ComponentName(context, PaymentAccessibilityService::class.java)
            return Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                .orEmpty().split(':').any { ComponentName.unflattenFromString(it) == component }
        }
        private val notificationState = MutableStateFlow(false)
        val notificationConnected = notificationState.asStateFlow()
        private val pageState = MutableStateFlow(false)
        val pageConnected = pageState.asStateFlow()
        internal fun notificationConnection(value: Boolean) { notificationState.value = value }
        internal fun pageConnection(value: Boolean) { pageState.value = value }
        private val foregroundState = MutableStateFlow(false)
        val foregroundRunning = foregroundState.asStateFlow()
        internal fun foregroundConnection(value: Boolean) { foregroundState.value = value }
    }
}
