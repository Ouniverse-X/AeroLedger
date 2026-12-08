package cn.edu.buaa.ledger.capture

import androidx.room.*
import cn.edu.buaa.ledger.LedgerRules
import cn.edu.buaa.ledger.data.*
import cn.edu.buaa.ledger.domain.EntryDraft
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.UUID

@Entity(tableName = "capture_candidates", indices = [Index(value = ["tradeKey"], unique = true), Index("status"), Index("occurredAt")])
data class CaptureCandidate(
    @PrimaryKey val id: String, val platform: String, val packageName: String, val source: String,
    val amountCents: Long, val type: String, val kind: String, val merchant: String,
    val occurredAt: Long, val capturedAt: Long, val exactTime: Boolean, val category: String,
    val tradeKey: String?, val warnings: String, val duplicateOf: String?,
    val status: String = "pending", val transactionId: String? = null
) {
    @Ignore
    var recognizedDate: java.time.LocalDate? = null

    fun draft(): EntryDraft {
        val transactionDate = if (exactTime) Instant.ofEpochMilli(occurredAt).atZone(ZoneId.systemDefault()) else null
        return EntryDraft(id = id, amount = LedgerRules.money(amountCents),
            date = (transactionDate?.toLocalDate() ?: recognizedDate)?.toString().orEmpty(),
            type = type, category = category, note = merchant, source = "auto_$source",
            sourceText = "$platform · ${if (source == "ocr") "页面识图" else "页面文字"}",
            transactionTime = transactionDate?.toLocalTime()?.withSecond(0)?.withNano(0)?.toString().orEmpty(),
            transactionZone = transactionDate?.zone?.id.orEmpty(),
            prompts = warnings.lines() + if (duplicateOf != null) listOf("发现相似账目；仍可重复入账。") else emptyList())
    }
}

@Entity(tableName = "capture_receipts", indices = [Index("candidateId")])
data class CaptureReceipt(@PrimaryKey val eventKey: String, val candidateId: String)

@Dao
interface CaptureDao {
    @Query("SELECT * FROM capture_candidates WHERE status = 'pending' ORDER BY capturedAt DESC")
    fun observePending(): Flow<List<CaptureCandidate>>
    @Query("SELECT COUNT(*) FROM capture_candidates WHERE status = 'pending'") fun observeCount(): Flow<Int>
    @Query("SELECT * FROM capture_candidates WHERE id=:id") suspend fun candidate(id: String): CaptureCandidate?
    @Query("SELECT * FROM capture_candidates WHERE tradeKey=:key LIMIT 1") suspend fun byTrade(key: String): CaptureCandidate?
    @Query("SELECT * FROM capture_receipts WHERE eventKey=:key") suspend fun receipt(key: String): CaptureReceipt?
    @Query("SELECT * FROM capture_candidates WHERE type=:type AND amountCents=:cents AND occurredAt BETWEEN :start AND :end ORDER BY capturedAt DESC LIMIT 20")
    suspend fun nearby(type: String, cents: Long, start: Long, end: Long): List<CaptureCandidate>
    @Insert suspend fun insert(candidate: CaptureCandidate)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun receipt(receipt: CaptureReceipt): Long
    @Update suspend fun update(candidate: CaptureCandidate)
}

class CaptureRepository(private val ledger: LedgerRepository) {
    private val db = ledger.database
    val dao = db.capture()

    /** Builds an in-memory review item; page recognition does not create a pending database row. */
    suspend fun preview(input: PaymentInput): CaptureCandidate? {
        val parsed = PaymentParser.parse(input) ?: return null
        val tradeKey = parsed.tradeId.takeIf(String::isNotEmpty)?.let {
            fingerprint(input.packageName + ":" + parsed.kind + ":" + it)
        }
        val day = Instant.ofEpochMilli(parsed.occurredAt).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
        val minute = Instant.ofEpochMilli(parsed.occurredAt).truncatedTo(ChronoUnit.MINUTES)
        val saved = if (parsed.exactTime) ledger.dao.nearbySavedAmount(parsed.amountCents, day - 1, day + 1).firstOrNull { entry ->
            if (entry.transactionTime.isBlank()) return@firstOrNull false
            val savedTime = runCatching {
                java.time.LocalDate.ofEpochDay(entry.dateEpochDay).atTime(java.time.LocalTime.parse(entry.transactionTime))
                    .atZone(ZoneId.of(entry.transactionZone.ifBlank { ZoneId.systemDefault().id })).toInstant()
            }.getOrNull() ?: return@firstOrNull false
            savedTime.truncatedTo(ChronoUnit.MINUTES) == minute
        } else null
        // Every separate review can be confirmed as its own ledger entry, even when it
        // describes the same payment page as an earlier review.
        val id = "preview-${UUID.randomUUID()}"
        return CaptureCandidate(
            id, parsed.platform, input.packageName, input.source, parsed.amountCents, parsed.type, parsed.kind,
            parsed.merchant, parsed.occurredAt, input.capturedAt, parsed.exactTime, parsed.category, tradeKey,
            parsed.warnings,
            saved?.let { "transaction:${it.id}" }
        ).also { it.recognizedDate = parsed.transactionDate }
    }

    suspend fun confirmDirect(candidate: CaptureCandidate, entry: TransactionEntity): String = db.withTransaction {
        val transactionId = "capture-${candidate.id}"
        if (ledger.dao.transaction(transactionId) != null) return@withTransaction transactionId
        val next = entry.copy(id = transactionId, sourceType = "auto_${candidate.source}", sourceText = candidate.draft().sourceText)
        LedgerRules.validate(next.toEntry())
        check(ledger.dao.insertTransaction(next) != -1L) { "账目保存失败，请重试。" }
        transactionId
    }

    suspend fun collect(input: PaymentInput): Boolean {
        val parsed = PaymentParser.parse(input) ?: return false
        return db.withTransaction {
            val priorReceipt = dao.receipt(input.eventKey)
            if (priorReceipt != null) {
                val prior = dao.candidate(priorReceipt.candidateId)
                if (input.source == "ocr" && prior?.status == "pending" && prior.packageName == input.packageName &&
                    prior.amountCents == parsed.amountCents && prior.type == parsed.type) {
                    val merchant = prior.merchant.ifBlank { parsed.merchant }
                    val exact = prior.exactTime || parsed.exactTime
                    val proposedKey = parsed.tradeId.takeIf(String::isNotEmpty)?.let {
                        fingerprint(input.packageName + ":" + parsed.kind + ":" + it)
                    }
                    val tradeKey = prior.tradeKey ?: proposedKey?.takeIf { key ->
                        val owner = dao.byTrade(key)
                        owner == null || owner.id == prior.id
                    }
                    val warnings = prior.warnings.lines().filterNot {
                        merchant.isNotBlank() && it.startsWith("商户未识别") || exact && it.startsWith("未取得明确交易时间")
                    }.joinToString("\n")
                    val enriched = prior.copy(merchant = merchant,
                        occurredAt = if (!prior.exactTime && parsed.exactTime) parsed.occurredAt else prior.occurredAt,
                        exactTime = exact,
                        category = if (prior.category in listOf("other", "other_income")) parsed.category else prior.category,
                        tradeKey = tradeKey, warnings = warnings)
                    if (enriched != prior) dao.update(enriched)
                }
                return@withTransaction false
            }

            // Only a platform transaction identifier is strong enough for automatic merging.
            var tradeKey = parsed.tradeId.takeIf(String::isNotEmpty)?.let { fingerprint(input.packageName + ":" + parsed.kind + ":" + it) }
            val known = tradeKey?.let { dao.byTrade(it) }
            if (known != null && known.amountCents == parsed.amountCents && known.type == parsed.type) {
                if (known.status == "pending") {
                    val merchant = known.merchant.ifBlank { parsed.merchant }
                    val exact = known.exactTime || parsed.exactTime
                    dao.update(known.copy(merchant = merchant,
                        occurredAt = if (!known.exactTime && parsed.exactTime) parsed.occurredAt else known.occurredAt,
                        exactTime = exact,
                        category = if (known.category in listOf("other", "other_income")) parsed.category else known.category,
                        warnings = known.warnings.lines().filterNot {
                            merchant.isNotBlank() && it.startsWith("商户未识别") || exact && it.startsWith("未取得明确交易时间")
                        }.joinToString("\n")))
                }
                dao.receipt(CaptureReceipt(input.eventKey, known.id))
                return@withTransaction false
            }
            if (known != null) {
                // Preserve conflicting evidence for review rather than silently dropping it.
                tradeKey = fingerprint("$tradeKey:${parsed.amountCents}:${parsed.type}")
                val conflict = dao.byTrade(tradeKey)
                if (conflict != null) {
                    dao.receipt(CaptureReceipt(input.eventKey, conflict.id))
                    return@withTransaction false
                }
            }
            val similar = dao.nearby(parsed.type, parsed.amountCents,
                parsed.occurredAt - 120_000, parsed.occurredAt + 120_000).firstOrNull {
                // Distinct trade identifiers prove these are different transactions.
                (input.packageName != it.packageName || tradeKey == null || it.tradeKey == null || it.tradeKey == tradeKey) &&
                    (parsed.merchant.isBlank() || it.merchant.isBlank() || it.merchant == parsed.merchant)
            }
            val day = Instant.ofEpochMilli(parsed.occurredAt).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
            val saved = if (similar == null) ledger.dao.nearbySaved(parsed.type, parsed.amountCents, day - 1, day + 1).firstOrNull { entry ->
                val time = runCatching {
                    if (entry.transactionTime.isBlank()) entry.createdAt else
                        java.time.LocalDate.ofEpochDay(entry.dateEpochDay).atTime(java.time.LocalTime.parse(entry.transactionTime))
                            .atZone(ZoneId.of(entry.transactionZone.ifBlank { ZoneId.systemDefault().id })).toInstant().toEpochMilli()
                }.getOrDefault(entry.createdAt)
                (parsed.merchant.isBlank() || entry.note.isBlank() || entry.note.equals(parsed.merchant, ignoreCase = true)) &&
                    kotlin.math.abs(time - parsed.occurredAt) <= 120_000
            } else null
            val item = CaptureCandidate(UUID.randomUUID().toString(), parsed.platform, input.packageName, input.source,
                parsed.amountCents, parsed.type, parsed.kind, parsed.merchant, parsed.occurredAt, input.capturedAt,
                parsed.exactTime, parsed.category, tradeKey, parsed.warnings + if (known != null) "\n相同交易号的金额或方向不一致，请核对，避免重复入账。" else "", known?.id ?: similar?.id ?: saved?.let { "transaction:${it.id}" })
            dao.insert(item)
            dao.receipt(CaptureReceipt(input.eventKey, item.id))
            true
        }
    }

    suspend fun confirm(id: String, entry: TransactionEntity): String = db.withTransaction {
        val candidate = requireNotNull(dao.candidate(id)) { "候选账单不存在" }
        if (candidate.status == "confirmed") return@withTransaction requireNotNull(candidate.transactionId)
        require(candidate.status == "pending") { "此候选已忽略，请返回列表" }
        val transactionId = "capture-$id"
        val next = entry.copy(id = transactionId, sourceType = "auto_${candidate.source}", sourceText = candidate.draft().sourceText)
        LedgerRules.validate(next.toEntry())
        check(ledger.dao.insertTransaction(next) != -1L) { "账目编号冲突，请返回重试" }
        dao.update(candidate.copy(status = "confirmed", transactionId = transactionId))
        transactionId
    }

    suspend fun ignore(id: String) = db.withTransaction {
        val candidate = dao.candidate(id) ?: return@withTransaction
        if (candidate.status == "pending") dao.update(candidate.copy(status = "ignored"))
    }
}
