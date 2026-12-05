package cn.edu.buaa.ledger.capture

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import cn.edu.buaa.ledger.LedgerApp
import cn.edu.buaa.ledger.MainActivity
import cn.edu.buaa.ledger.R

/** Optional and user-visible. No wake lock, repeated alarms, or promise of permanent uptime. */
class CaptureKeepAliveService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val runtime = (application as LedgerApp).capture
        if (intent?.action == "stop" || !runtime.preferences.enabled || !runtime.preferences.keepAlive) {
            runtime.preferences.keepAlive = false
            stopSelf()
            return START_NOT_STICKY
        }
        val notification = CaptureStatusNotifications.build(this, runtime.pageStatus.value)
        try {
            ServiceCompat.startForeground(this, CaptureStatusNotifications.ID, notification,
                if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
            CaptureRuntime.foregroundConnection(true)
            runtime.requestReconnect()
        } catch (_: RuntimeException) {
            runtime.preferences.diagnostic = "系统暂未允许常驻服务，请打开自动记账页面重新开启。"
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }
    override fun onDestroy() {
        CaptureRuntime.foregroundConnection(false)
        (application as LedgerApp).capture.refreshStatusNotification()
        super.onDestroy()
    }
    companion object {
        fun start(context: Context): Boolean = runCatching {
            ContextCompat.startForegroundService(context, Intent(context, CaptureKeepAliveService::class.java))
            true
        }.getOrElse {
            (context.applicationContext as LedgerApp).capture.preferences.diagnostic = "后台启动受系统限制，请打开自动记账页面恢复。"
            false
        }
    }
}

class CaptureRestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in setOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED)) return
        val runtime = (context.applicationContext as LedgerApp).capture
        if (!runtime.preferences.enabled) return
        runtime.requestReconnect()
        if (runtime.preferences.keepAlive) CaptureKeepAliveService.start(context)
    }
}
