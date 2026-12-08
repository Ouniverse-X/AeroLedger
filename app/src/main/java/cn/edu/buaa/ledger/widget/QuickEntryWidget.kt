package cn.edu.buaa.ledger.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import android.widget.Toast
import cn.edu.buaa.ledger.MainActivity
import cn.edu.buaa.ledger.R
import cn.edu.buaa.ledger.domain.QuickEntry
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Static shortcuts: no database access, background polling or private amounts on the launcher. */
class QuickEntryWidget:AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_PINNED) {
            pins.tryEmit(Unit)
            Toast.makeText(context, "快捷记账已添加到桌面", Toast.LENGTH_LONG).show()
        } else {
            super.onReceive(context, intent)
        }
    }

    override fun onUpdate(context:Context,manager:AppWidgetManager,ids:IntArray) {
        ids.forEach { id ->
            val views=RemoteViews(context.packageName,R.layout.widget_quick_entry)
            listOf(R.id.widget_add to "new",R.id.widget_food to "food",R.id.widget_transport to "transport",R.id.widget_study to "study").forEachIndexed { index,(view,category) ->
                val intent=Intent(context,MainActivity::class.java).setAction("${context.packageName}.QUICK.$category")
                    .putExtra(QuickEntry.EXTRA,category)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                val pending=PendingIntent.getActivity(context,index,intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                views.setOnClickPendingIntent(view,pending)
            }
            manager.updateAppWidget(id,views)
        }
    }

    companion object {
        private const val ACTION_PINNED = "cn.edu.buaa.ledger.widget.QUICK_ENTRY_PINNED"
        private val pins = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        internal val pinned = pins.asSharedFlow()

        internal fun pinConfirmation(context: Context): PendingIntent = PendingIntent.getBroadcast(
            context, 0, Intent(context, QuickEntryWidget::class.java).setAction(ACTION_PINNED),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }
}
