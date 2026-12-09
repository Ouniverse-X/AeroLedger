package cn.edu.buaa.ledger.data

import android.content.Context
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets

private const val STARTUP_ASSET = "private-startup-ledger.csv"
private const val INITIALIZED = "private_startup_ledger_initialized"

internal suspend fun seedPrivateStartupLedger(context: Context, repository: LedgerRepository) {
    withContext(Dispatchers.IO) {
        repository.database.withTransaction {
            val dao = repository.dao
            if (dao.meta(INITIALIZED) != null) return@withTransaction

            if (dao.transactions().isEmpty()) {
                val bytes = context.assets.open(STARTUP_ASSET).use { it.readBytes() }
                val csv = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()
                val entries = DemoReset.parse(csv)
                dao.insertTransactions(entries.map { it.copy(sourceType = "csv", sourceText = "") })
            }
            dao.setMeta(MetaEntity(INITIALIZED, "true"))
        }
    }
}
