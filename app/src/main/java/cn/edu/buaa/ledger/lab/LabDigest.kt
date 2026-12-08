package cn.edu.buaa.ledger.lab

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import cn.edu.buaa.ledger.LedgerApp
import cn.edu.buaa.ledger.MainActivity
import cn.edu.buaa.ledger.R
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.*
import java.time.temporal.WeekFields

object LabDigest {
    const val CHANNEL = "campus_lab_weekly"
    private const val NOTIFICATION = 9071
    private val deliveryMutex = Mutex()
    private fun pending(context: Context): PendingIntent = PendingIntent.getBroadcast(context, 9071,
        Intent(context, LabDigestReceiver::class.java).setAction("cn.edu.buaa.ledger.LAB_WEEKLY"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    fun channel(context: Context) {
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, "校园生活每周回声", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "每周汇总主动选择的个人回访和已到期愿望" })
    }
    private fun schedule(context: Context, enabled: Boolean) {
        val manager = context.getSystemService(AlarmManager::class.java)
        manager.cancel(pending(context))
        if (enabled) manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, LabRules.nextDigest(System.currentTimeMillis()), pending(context))
        else context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION)
    }
    suspend fun setEnabled(context: Context, enabled: Boolean) = deliveryMutex.withLock {
        val app = context.applicationContext as LedgerApp
        app.lab.setDigest(enabled)
        schedule(context, enabled)
    }
    internal fun dismissNotification(context: Context) {
        context.getSystemService(NotificationManager::class.java).cancel(NOTIFICATION)
    }

    suspend fun restore(context: Context) = deliveryMutex.withLock {
        val app = context.applicationContext as LedgerApp
        val enabled = app.lab.dao.setting("personal:digest")?.value == "true"
        schedule(context, enabled)
    }
    suspend fun deliver(context: Context) = deliveryMutex.withLock {
        val app = context.applicationContext as LedgerApp
        if (app.lab.dao.setting("personal:digest")?.value != "true") { schedule(context, false); return@withLock }
        try {
            app.ensureInitialized()
            val state = app.lab.observe(LAB_PERSONAL).first()
            val now = System.currentTimeMillis()
            val echoes = state.echoes.count { it.rating.isBlank() && LabRules.ready(it.dueAt, now) }
            val wishes = state.wishes.count { it.status == "waiting" && LabRules.ready(it.unlockAt, now) }
            val date = LocalDate.now()
            val week = "${date.get(WeekFields.ISO.weekBasedYear())}-${date.get(WeekFields.ISO.weekOfWeekBasedYear())}"
            val manager = context.getSystemService(NotificationManager::class.java)
            val allowed = (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
                manager.areNotificationsEnabled() && manager.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE
            if (allowed && echoes + wishes > 0 && app.lab.dao.setting("digest:last_week")?.value != week) {
                val intent = Intent(context, MainActivity::class.java).putExtra("open_lab", if(echoes > 0) "personal:echo" else "personal:wish")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                val open = PendingIntent.getActivity(context, 9071, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                channel(context)
                manager.notify(NOTIFICATION, Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_notification)
                    .setContentTitle("小航的每周来信")
                    .setContentText("$echoes 张消费回声、$wishes 个愿望柜门 等你慢慢看看")
                    .setContentIntent(open).setAutoCancel(true).build())
                app.lab.dao.setting(LabSetting("digest:last_week", week))
            }
        } finally {
            withContext(NonCancellable) {
                schedule(context, app.lab.dao.setting("personal:digest")?.value == "true")
            }
        }
    }
}
class LabDigestReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val result = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                withTimeout(8500) {
                    if (intent.action == "cn.edu.buaa.ledger.LAB_WEEKLY") LabDigest.deliver(context) else LabDigest.restore(context)
                }
            } catch (e: Exception) { android.util.Log.e("LabDigest", "每周汇总稍后恢复", e) }
            finally { result.finish() }
        }
    }
}
