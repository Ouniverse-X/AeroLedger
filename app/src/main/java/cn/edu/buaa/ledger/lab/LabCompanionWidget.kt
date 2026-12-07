package cn.edu.buaa.ledger.lab

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import cn.edu.buaa.ledger.MainActivity
import cn.edu.buaa.ledger.R

class LabCompanionWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = update(context)
    companion object {
        fun saveSnapshot(context: Context, state: LabSnapshot) {
            val count = listOf(state.scenarios.isNotEmpty(), state.memories.isNotEmpty(), state.echoes.any { it.rating.isNotBlank() }).count { it }
            val status = if(state.paused) "小航休憩中" else if(count > 0) "小航正在收集校园航线" else "小航待命中"
            val detail = "$count / 3 条航线已点亮"
            val prefs = context.getSharedPreferences("lab_widget", 0)
            if (prefs.getString("status", "") != status || prefs.getString("detail", "") != detail) {
                prefs.edit().putString("status", status).putString("detail", detail).apply(); update(context)
            }
        }
        fun update(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, LabCompanionWidget::class.java))
            val prefs = context.getSharedPreferences("lab_widget", 0)
            ids.forEach { id ->
                val views = RemoteViews(context.packageName, R.layout.widget_lab_companion)
                views.setTextViewText(R.id.lab_widget_title, prefs.getString("status", "嗨 我是小航"))
                views.setTextViewText(R.id.lab_widget_detail, prefs.getString("detail", "一起记录校园生活"))
                listOf(R.id.lab_widget_open to "companion", R.id.lab_widget_echo to "echo", R.id.lab_widget_stars to "memory").forEachIndexed { index, (view, route) ->
                    val intent = Intent(context, MainActivity::class.java).setAction("${context.packageName}.LAB.$route")
                        .putExtra("open_lab", route).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    views.setOnClickPendingIntent(view, PendingIntent.getActivity(context, 9080 + index, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
                }
                manager.updateAppWidget(id, views)
            }
        }
    }
}
