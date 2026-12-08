package cn.edu.buaa.ledger.lab

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cn.edu.buaa.ledger.LedgerApp
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

@OptIn(ExperimentalCoroutinesApi::class)
class LabViewModel(application: Application) : AndroidViewModel(application) {
    val app = application as LedgerApp
    val repository = app.lab
    private val prefs = app.getSharedPreferences("lab_ui", 0)
    private val dataset = MutableStateFlow(prefs.getString("dataset", LAB_DEMO).let { if (it == LAB_PERSONAL) LAB_PERSONAL else LAB_DEMO })
    val state = MutableStateFlow(LabSnapshot())
    val busy = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
    init {
        viewModelScope.launch {
            try {
                app.ensureInitialized(); repository.ensureDemo()
                if (repository.dao.setting("imported_demo") != null && dataset.value == LAB_DEMO) {
                    dataset.value = LAB_PERSONAL
                }
                dataset.flatMapLatest(repository::observe).collect {
                    if (it.dataset == dataset.value) {
                        state.value = it
                        LabCompanionWidget.saveSnapshot(app, it)
                    }
                }
            } catch(e: Exception) {
                if (e is CancellationException) throw e
                error.value = "实验室数据读取失败：${e.message}"
            }
        }
    }
    fun selectDataset(value: String) {
        if (busy.value || value !in listOf(LAB_DEMO, LAB_PERSONAL) || value == dataset.value) return
        state.value = LabSnapshot(dataset = value)
        prefs.edit().putString("dataset", value).apply(); dataset.value = value
    }
    fun act(work: suspend () -> Unit) {
        if (busy.value) return
        busy.value = true; error.value = null
        viewModelScope.launch {
            try { work() }
            catch(e: Exception) { if (e is CancellationException) throw e; error.value = e.message ?: "操作失败 请重试" }
            finally { busy.value = false }
        }
    }
}
