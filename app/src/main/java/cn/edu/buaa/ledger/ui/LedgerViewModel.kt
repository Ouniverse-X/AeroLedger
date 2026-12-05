package cn.edu.buaa.ledger.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import cn.edu.buaa.ledger.*
import cn.edu.buaa.ledger.data.*
import cn.edu.buaa.ledger.domain.*
import cn.edu.buaa.ledger.reminder.PaymentReminders
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.time.YearMonth

class LedgerViewModel(application: Application, private val saved: SavedStateHandle) : AndroidViewModel(application) {
    val app = application as LedgerApp
    val repository = app.repository
    val appearance = AppearanceStore(application)
    // Wait for persisted mode and color together; never render a default-colored frame on restart.
    val appearanceSettings = appearance.settings
        .map<AppearanceSettings, AppearanceSettings?> { it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val data = MutableStateFlow(LedgerData())
    val startupError = MutableStateFlow<String?>(null)
    val busy = MutableStateFlow(false)
    val openCapture = MutableStateFlow(false)
    val captureCandidateId = MutableStateFlow<String?>(null)
    val captureCount = MutableStateFlow(0)
    val messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    var exportPreview: List<TransactionEntity> = emptyList()
    var pendingExport: String? = null
    val importOutcome = MutableStateFlow<ImportOutcome?>(null)
    val importPreview = MutableStateFlow<ImportPreview?>(null)
    var billsFilter: FilterSpec
        get() = readFilter("")
        set(value) = writeFilter("", value)
    var statisticsFilter: FilterSpec
        get() = readFilter("statistics.")
        set(value) = writeFilter("statistics.", value)

    private fun readFilter(prefix: String) = FilterSpec(
        saved.get<String>(prefix + "month")?.let(YearMonth::parse) ?: YearMonth.now(),
        saved.get<String>(prefix + "day")?.let(java.time.LocalDate::parse),
        saved[prefix + "type"],
        saved[prefix + "category"]
    )

    private fun writeFilter(prefix: String, filter: FilterSpec) {
        saved[prefix + "month"] = filter.month.toString()
        saved[prefix + "day"] = filter.day?.toString()
        saved[prefix + "type"] = filter.type
        saved[prefix + "category"] = filter.category
    }
    private var loader: Job? = null
    init { load() }
    fun load() {
        loader?.cancel(); startupError.value = null
        loader = viewModelScope.launch {
            try {
                app.ensureInitialized()
                restoreReminders()
                combine(repository.data, repository.database.capture().observeCount()) { ledger, count ->
                    captureCount.value = count
                    ledger
                }.collect { data.value = it }
            }
            catch (e: Exception) { if(e is CancellationException) throw e; startupError.value = "本地数据暂时无法读取：${e.message}" }
        }
    }
    fun task(action: suspend () -> Unit) {
        if (busy.value) return
        viewModelScope.launch {
            busy.value = true
            try { action() }
            catch (e: Exception) { if(e is CancellationException) throw e; messages.emit(e.message ?: "操作失败，请重试") }
            finally { busy.value = false }
        }
    }
    fun changeThemeColor(value: String) { viewModelScope.launch { appearance.setThemeColor(value) } }
    fun changeTheme(value: String) { viewModelScope.launch { appearance.setTheme(value) } }
    fun saveEntry(item: TransactionEntity, editing: Boolean, done: () -> Unit) = task {
        if(editing) repository.saveEntry(item) else repository.createEntry(item)
        messages.emit("账目已保存"); done()
    }
    fun deleteEntry(id: String) = task { repository.dao.deleteTransaction(id); messages.emit("账目已删除，统计已更新") }
    fun setBudget(month: YearMonth, cents: Long, done: () -> Unit) = task { repository.setBudget(month, cents); messages.emit("预算已更新"); done() }
    fun savePlan(plan: PaymentPlan, showSaved: Boolean = true, done: () -> Unit = {}) = task {
        repository.savePlan(plan)
        done()
        if (showSaved) messages.emit(
            if (plan.id == 0L) "已添加待缴计划" else "缴费计划已保存"
        )
    }
    fun deletePlan(id: Long, done: () -> Unit = {}) = task {
        repository.deletePlan(id)
        done()
    }
    fun restoreReminders() { viewModelScope.launch { try { PaymentReminders.restore(app) } catch(e: Exception) { messages.emit("提醒恢复失败，请重新打开应用重试") } } }
}
