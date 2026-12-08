package cn.edu.buaa.ledger.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.edu.buaa.ledger.data.DemoReset
import cn.edu.buaa.ledger.data.TransactionEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.time.YearMonth

internal fun readLedgerCsv(context: Context, uri: Uri): String {
    val bytes = context.contentResolver.openInputStream(uri)?.use { input ->
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            require(output.size() + count <= 2_000_000) { "文件超过 2 MB" }
            output.write(buffer, 0, count)
        }
        output.toByteArray()
    } ?: error("无法读取所选文件")
    return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
}

@Composable
internal fun rememberDemoResetEntry(vm: LedgerViewModel, onComplete: (YearMonth) -> Unit): () -> Unit {
    var choosing by rememberSaveable { mutableStateOf(false) }
    var resetting by remember { mutableStateOf(false) }
    var entries by remember { mutableStateOf<List<TransactionEntity>?>(null) }
    val busy by vm.busy.collectAsStateWithLifecycle()
    val data by vm.data.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.task {
            entries = withContext(Dispatchers.IO) { DemoReset.parse(readLedgerCsv(vm.app, uri)) }
        }
    }
    if (choosing) {
        AlertDialog(
            onDismissRequest = { choosing = false },
            title = { Text("重置演示数据") },
            text = { Text("选择航小账 CSV 文件。校验通过后，你可以确认是否替换当前业务数据。") },
            confirmButton = {
                TextButton(onClick = {
                    choosing = false
                    picker.launch(arrayOf("*/*"))
                }, enabled = !busy) { Text("选择 CSV") }
            },
            dismissButton = { TextButton({ choosing = false }) { Text("取消") } }
        )
    }
    entries?.let { preview ->
        AlertDialog(
            onDismissRequest = { if (!resetting) entries = null },
            title = { Text("清空并导入演示数据？") },
            text = {
                Text("已校验 ${preview.size} 笔账目。确认后将清空个人账目、预算、计划、草稿、回顾和「我的账本」里的实验室记录，撤销旧提醒，再导入新账目。此操作无法撤销。「校园故事」、主题、设置和权限会保留。")
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.task {
                        resetting = true
                        try {
                            vm.app.demoReset.replace(preview)
                            vm.importPreview.value = null
                            vm.importOutcome.value = null
                            vm.exportPreview = emptyList()
                            vm.pendingExport = null
                            val latest = LocalDate.ofEpochDay(preview.maxOf { it.dateEpochDay })
                            onComplete(YearMonth.from(minOf(latest, LocalDate.now())))
                            entries = null
                            vm.messages.emit("已导入 ${preview.size} 笔账目，实验室记录位于「我的账本」。")
                        } finally {
                            resetting = false
                        }
                    }
                }, enabled = !busy) { Text(if (resetting) "正在导入…" else "确认清空并导入", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton({ entries = null }, enabled = !resetting) { Text("取消") } }
        )
    }
    return { if (!busy && data.ready) choosing = true }
}
