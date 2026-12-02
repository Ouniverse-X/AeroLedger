package cn.edu.buaa.ledger.recognition

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import cn.edu.buaa.ledger.domain.EntryDraft
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.Serializable

data class RecognitionState(
    val draft: EntryDraft? = null,
    val message: String? = null,
    val sourceName: String? = null
) : Serializable

class RecognitionViewModel(private val application: Application, private val savedState: SavedStateHandle) : AndroidViewModel(application) {
    val state = savedState.getStateFlow("image-entry", RecognitionState())
    private val working = MutableStateFlow(false)
    val busy = working.asStateFlow()
    private val reader = ReceiptImageReader(application)
    private val parser = ReceiptParser()
    private var recognition: Job? = null

    init {
        reader.pruneSources(state.value.sourceName)
    }

    fun updateDraft(draft: EntryDraft) {
        if (state.value.draft?.id == draft.id) update(state.value.copy(draft = draft))
    }

    fun recognize(uri: Uri) {
        if (working.value) return
        val previous = state.value
        working.value = true
        update(previous.copy(message = null))
        recognition = viewModelScope.launch {
            var source: String? = null
            var accepted = false
            try {
                val draft = withContext(Dispatchers.Default) {
                    val image = reader.readForSession(uri)
                    source = image.sourceName
                    try {
                        val regions = YoloReceiptDetector.locate(application, image.bitmap)
                        require(regions.size <= 1) { MULTIPLE_RECEIPTS }
                        val lines = ChineseOcrEngine().use { it.recognizeReceipt(image.bitmap) }
                        require(lines.any { it.text.isNotBlank() }) { "未识别到文字，请重选清晰的账单图片" }
                        require(lines.sumOf { it.text.length } <= 12000) { "图片文字过多，请裁剪目标账单后重试" }
                        parser.singleDraft(lines)
                    } finally {
                        image.bitmap.recycle()
                    }
                }
                update(RecognitionState(draft, sourceName = source))
                accepted = true
                reader.deleteSource(previous.sourceName)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                update(previous.copy(message = failure.message ?: "图片识别失败，请重选"))
            } finally {
                if (!accepted) reader.deleteSource(source)
                working.value = false
            }
        }
    }

    fun clear() {
        recognition?.cancel()
        reader.deleteSource(state.value.sourceName)
        update(RecognitionState())
    }

    private fun update(next: RecognitionState) {
        savedState["image-entry"] = next
    }

    override fun onCleared() {
        reader.deleteSource(state.value.sourceName)
    }
}
