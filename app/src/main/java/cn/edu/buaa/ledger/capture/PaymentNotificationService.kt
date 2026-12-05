package cn.edu.buaa.ledger.capture

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import cn.edu.buaa.ledger.LedgerApp

class PaymentNotificationService : NotificationListenerService() {
    private val runtime get() = (application as LedgerApp).capture
    override fun onListenerConnected() {
        super.onListenerConnected()
        CaptureRuntime.notificationConnection(true)
        // Historical notifications are intentionally not replayed on every reconnect.
    }
    override fun onListenerDisconnected() {
        CaptureRuntime.notificationConnection(false)
        runtime.requestReconnect()
    }
    override fun onDestroy() {
        CaptureRuntime.notificationConnection(false)
        super.onDestroy()
    }
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (!runtime.allows(sbn.packageName, "notification") || sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        val extras = sbn.notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().take(200)
        val text = listOfNotNull(extras.getCharSequence(Notification.EXTRA_TEXT)?.toString(),
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString(),
            extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.joinToString("\n"))
            .distinct().joinToString("\n").take(12001)
        if (text.length > 12000) return
        val eventKey = "notification:" + fingerprint("${sbn.packageName}:${sbn.key}:${sbn.postTime}:$title:$text")
        runtime.submit(PaymentInput(sbn.packageName, "notification", eventKey, title, text, sbn.postTime))
    }
}
