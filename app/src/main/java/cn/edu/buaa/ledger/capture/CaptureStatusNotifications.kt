package cn.edu.buaa.ledger.capture

import android.app.*
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import cn.edu.buaa.ledger.MainActivity
import cn.edu.buaa.ledger.R

object CaptureStatusNotifications {
    const val ID = 8102
    private const val CHANNEL = "capture_runtime"
    fun build(context: Context, status: PageCaptureStatus): Notification {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "页面识别运行状态", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(context, ID, Intent(context, MainActivity::class.java)
            .putExtra("open_capture", true), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val title = when (status.phase) {
            PageCapturePhase.DISCONNECTED -> "页面识别未连接"
            PageCapturePhase.PAUSED -> "页面识别已暂停"
            PageCapturePhase.READING, PageCapturePhase.OCR, PageCapturePhase.SAVING -> "正在识别账单"
            PageCapturePhase.RECOGNIZED -> "账单已识别，待核对"
            PageCapturePhase.ERROR -> "页面识别需要检查"
            else -> "页面识别已开启 · 服务已连接"
        }
        // Only service status appears on the lock screen, never the merchant or amount.
        return NotificationCompat.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title).setContentText(status.message).setStyle(NotificationCompat.BigTextStyle().bigText(status.message))
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build()
    }
    fun refresh(context: Context, status: PageCaptureStatus, show: Boolean) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!show) { manager.cancel(ID); return }
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        try { manager.notify(ID, build(context, status)) } catch (_: SecurityException) { /* In-app state is still available. */ }
    }
}
