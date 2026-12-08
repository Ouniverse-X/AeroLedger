package cn.edu.buaa.ledger.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import cn.edu.buaa.ledger.widget.QuickEntryWidget

@Composable
internal fun QuickEntryWidgetPlacement(onClose: () -> Unit) {
    val context = LocalContext.current
    val manager = remember(context) { AppWidgetManager.getInstance(context) }
    val provider = remember(context) { ComponentName(context, QuickEntryWidget::class.java) }
    var state by rememberSaveable { mutableStateOf(PlacementState.Checking) }
    var settingsUnavailable by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        QuickEntryWidget.pinned.collect { onClose() }
    }
    LaunchedEffect(state) {
        if (state == PlacementState.Checking) {
            val requested = runCatching {
                manager.isRequestPinAppWidgetSupported &&
                    manager.requestPinAppWidget(provider, null, QuickEntryWidget.pinConfirmation(context))
            }.getOrDefault(false)
            state = if (requested) PlacementState.Requested else PlacementState.Manual
        }
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("添加桌面快捷记账") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(when (state) {
                    PlacementState.Checking -> "正在检查桌面添加能力。"
                    PlacementState.Requested -> "已向桌面发送请求，请在系统弹窗中确认。"
                    PlacementState.Manual -> "当前桌面未能一键添加。"
                })
                Text("如果没有弹窗，请在应用权限中允许添加桌面快捷方式（如有此项），或长按桌面空白处，从「小组件」添加航小账的快捷记账。")
                if (settingsUnavailable) Text("请在手机设置的应用管理中找到航小账。")
                TextButton(onClick = {
                    settingsUnavailable = runCatching {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.fromParts("package", context.packageName, null)))
                    }.isFailure
                }) { Text("应用设置") }
            }
        },
        confirmButton = {
            if (state != PlacementState.Checking) {
                TextButton(onClick = { state = PlacementState.Checking }) { Text("重试") }
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text("关闭") } }
    )
}

private enum class PlacementState { Checking, Requested, Manual }
