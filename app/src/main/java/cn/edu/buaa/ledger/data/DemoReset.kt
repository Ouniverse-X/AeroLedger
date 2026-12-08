package cn.edu.buaa.ledger.data

import android.content.Context
import androidx.room.withTransaction
import cn.edu.buaa.ledger.CsvCodec
import cn.edu.buaa.ledger.lab.DemoLabRecords
import cn.edu.buaa.ledger.lab.LabDigest
import cn.edu.buaa.ledger.lab.LabRepository
import cn.edu.buaa.ledger.lab.labEntry
import cn.edu.buaa.ledger.reminder.PaymentReminders
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId

internal class DemoReset(
    private val ledger: LedgerRepository,
    private val lab: LabRepository,
    private val context: Context
) {
    suspend fun replace(entries: List<TransactionEntity>) = withContext(NonCancellable + Dispatchers.IO) {
        require(entries.isNotEmpty())
        ledger.paymentMutex.withLock {
            finishPendingLocked()
            ledger.database.withTransaction {
                val plans = ledger.dao.plans().map { it.id }
                val db = ledger.database.openHelper.writableDatabase
                for (table in listOf("transactions", "monthly_budgets", "payment_plans", "monthly_reviews",
                    "import_rows", "capture_receipts", "capture_candidates")) {
                    db.execSQL("DELETE FROM $table")
                }
                ledger.dao.deleteMeta("demo_loaded")
                ledger.dao.insertTransactions(entries)
                ledger.dao.setMeta(MetaEntity(PENDING, (listOf(System.currentTimeMillis()) + plans).joinToString(",")))
            }
            finishPendingLocked()
        }
    }

    suspend fun finishPending() = withContext(Dispatchers.IO) {
        ledger.paymentMutex.withLock { finishPendingLocked() }
    }

    // The marker is written with the new ledger so an interrupted reset can finish on restart.
    private suspend fun finishPendingLocked() {
        val marker = ledger.dao.meta(PENDING) ?: return
        val parts = marker.value.split(",").map(String::toLong)
        val now = parts.first()
        val today = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
        val seed = DemoLabRecords.from(ledger.dao.transactions().map { it.labEntry() }, today, now)
        lab.replaceDemoRecords(seed)
        ManualDraftStore(context).clearForReset()
        LabDigest.dismissNotification(context)
        parts.drop(1).forEach { PaymentReminders.cancel(context, it) }
        ledger.dao.deleteMeta(PENDING)
    }

    companion object {
        private const val PENDING = "demo_reset_pending"

        fun parse(csv: String): List<TransactionEntity> {
            val rows = CsvCodec.parse(csv)
            require(rows.size > 1) { "CSV 没有可导入的账目。" }
            val ids = mutableSetOf<String>()
            return rows.drop(1).mapIndexed { index, row ->
                try {
                    require(row.size == rows.first().size) { "列数与表头不一致" }
                    val entry = CsvCodec.decodeRow(row)
                    require(ids.add(entry.id)) { "账目 ID 重复" }
                    entry.toEntity()
                } catch (error: IllegalArgumentException) {
                    throw IllegalArgumentException("第 ${index + 1} 笔账目：${error.message}")
                }
            }
        }
    }
}
