package cn.edu.buaa.ledger.recognition

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.edu.buaa.ledger.data.TransactionEntity
import cn.edu.buaa.ledger.ui.EntryEditor
import cn.edu.buaa.ledger.ui.components.RecognitionNotice
import java.time.LocalDate

@Composable
fun ImageEntry(
    model: RecognitionViewModel,
    defaultDate: LocalDate,
    saving: Boolean,
    onSave: (TransactionEntity, () -> Unit) -> Unit,
    onClose: () -> Unit
) {
    val state by model.state.collectAsStateWithLifecycle()
    val recognizing by model.busy.collectAsStateWithLifecycle()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) model.recognize(uri)
    }
    var showOriginal by rememberSaveable { mutableStateOf(false) }
    var confirmReplacement by rememberSaveable { mutableStateOf(false) }
    val draft = state.draft
    val source = state.sourceName
    if (showOriginal && source != null) ReceiptOriginal(source) { showOriginal = false }
    if (confirmReplacement && draft != null) {
        AlertDialog(
            onDismissRequest = { confirmReplacement = false },
            title = { Text("识别并替换这笔账目？") },
            text = { Text("新图片识别成功后会替换当前草稿。") },
            confirmButton = {
                TextButton({
                    confirmReplacement = false
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) { Text("重新选图") }
            },
            dismissButton = { TextButton({ confirmReplacement = false }) { Text("继续核对") } }
        )
    }
    if (draft == null) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedCard(
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                enabled = !recognizing && !saving,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val accent = MaterialTheme.colorScheme.primary
                    Icon(Icons.Outlined.Image, null, Modifier.size(32.dp), tint = accent)
                    Text("从相册选图", color = accent)
                }
            }
            if (recognizing) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("正在离线识别…")
            }
            state.message?.let { RecognitionNotice(it) }
        }
    } else {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                if (source != null) TextButton({ showOriginal = true }, enabled = !saving && !recognizing) { Text("查看原图") }
                TextButton({ confirmReplacement = true }, enabled = !saving && !recognizing) { Text("重新选图") }
            }
            if (recognizing) LinearProgressIndicator(Modifier.fillMaxWidth())
            state.message?.let { RecognitionNotice(it) }
            Box(Modifier.weight(1f)) {
                key(draft.id) {
                    EntryEditor(null, defaultDate, saving || recognizing, onSave, onClose, {}, draft = draft,
                        onDraftChange = model::updateDraft, page = true)
                }
            }
        }
    }
}
