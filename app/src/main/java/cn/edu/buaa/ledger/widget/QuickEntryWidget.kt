package cn.edu.buaa.ledger.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import cn.edu.buaa.ledger.MainActivity
import cn.edu.buaa.ledger.R
import cn.edu.buaa.ledger.domain.QuickEntry

/** Static shortcuts: no database access, background polling or private amounts on the launcher. */
class QuickEntryWidget:AppWidgetProvider() {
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
}
