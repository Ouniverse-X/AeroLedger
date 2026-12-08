package cn.edu.buaa.ledger.data

import androidx.room.*
import cn.edu.buaa.ledger.Entry
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

@Entity(tableName = "categories")
data class CategoryEntity(@PrimaryKey val code: String, val name: String, val type: String, val sortOrder: Int)

@Entity(tableName = "transactions", foreignKeys = [ForeignKey(entity = CategoryEntity::class,
    parentColumns = ["code"], childColumns = ["categoryCode"], onDelete = ForeignKey.RESTRICT)],
    indices = [Index("dateEpochDay"), Index("categoryCode")])
data class TransactionEntity(
    @PrimaryKey val id: String, val type: String, val amountCents: Long,
    val dateEpochDay: Long, val categoryCode: String, val note: String,
    val sourceType: String = "manual", val sourceText: String = "",
    val createdAt: Long = System.currentTimeMillis(), val updatedAt: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "''") val customCategory: String = "",
    @ColumnInfo(defaultValue = "''") val transactionTime: String = "",
    @ColumnInfo(defaultValue = "''") val transactionZone: String = ""
)

@Entity(tableName = "monthly_budgets")
data class BudgetEntity(@PrimaryKey val month: String, val amountCents: Long)

@Entity(tableName = "payment_plans")
data class PaymentPlan(
    @PrimaryKey(autoGenerate = true) val id: Long = 0, val name: String, val amountCents: Long,
    val dueAt: Long, val zoneId: String = java.time.ZoneId.systemDefault().id,
    val status: String = "pending", val reminderEnabled: Boolean = true,
    val revision: Long = 1, val notifiedRevision: Long = 0,
    val reminderAt: Long? = null
) {
    val needsReminder: Boolean get() = status == "pending" && reminderEnabled && notifiedRevision != revision
    val scheduledReminderAt: Long get() = reminderAt ?: dueAt
    val dueDate: LocalDate get() = java.time.Instant.ofEpochMilli(dueAt).atZone(java.time.ZoneId.of(zoneId)).toLocalDate()
}

@Entity(tableName = "monthly_reviews")
data class ReviewEntity(@PrimaryKey val month: String, val body: String, val statisticsSnapshot: String,
    val generatedAt: Long, val savedAt: Long = System.currentTimeMillis())

@Entity(tableName = "metadata")
data class MetaEntity(@PrimaryKey val key: String, val value: String)

@Entity(tableName = "import_rows", primaryKeys = ["fileHash", "ordinal"])
data class ImportReceipt(val fileHash: String, val ordinal: Int, val transactionId: String)

@Dao
interface LedgerDao {
    @Query("""
        SELECT * FROM transactions
        WHERE dateEpochDay BETWEEN :start AND :end
          AND (:type IS NULL OR type = :type)
          AND (:category IS NULL OR categoryCode = :category)
          AND instr(lower(note), lower(:query)) > 0
        ORDER BY dateEpochDay DESC, transactionTime DESC, createdAt DESC, id DESC
        LIMIT :limit
    """)
    fun observeBillPage(
        start: Long, end: Long, type: String?, category: String?, query: String, limit: Int
    ): Flow<List<TransactionEntity>>

    @Query("SELECT * FROM transactions ORDER BY dateEpochDay DESC, transactionTime DESC, createdAt DESC, id DESC")
    fun observeTransactions(): Flow<List<TransactionEntity>>
    @Query("SELECT * FROM monthly_budgets") fun observeBudgets(): Flow<List<BudgetEntity>>
    @Query("SELECT * FROM payment_plans ORDER BY dueAt") fun observePlans(): Flow<List<PaymentPlan>>
    @Query("SELECT * FROM monthly_reviews") fun observeReviews(): Flow<List<ReviewEntity>>
    @Query("SELECT * FROM transactions ORDER BY dateEpochDay DESC, transactionTime DESC, createdAt DESC") suspend fun transactions(): List<TransactionEntity>
    @Query("SELECT * FROM transactions WHERE type=:type AND amountCents=:cents AND dateEpochDay BETWEEN :start AND :end ORDER BY createdAt DESC LIMIT 30")
    suspend fun nearbySaved(type: String, cents: Long, start: Long, end: Long): List<TransactionEntity>
    @Query("SELECT * FROM transactions WHERE amountCents=:cents AND dateEpochDay BETWEEN :start AND :end ORDER BY createdAt DESC LIMIT 100")
    suspend fun nearbySavedAmount(cents: Long, start: Long, end: Long): List<TransactionEntity>
    @Query("SELECT * FROM transactions WHERE id=:id") suspend fun transaction(id: String): TransactionEntity?
    @Insert suspend fun insertTransactions(items: List<TransactionEntity>)
    @Query("DELETE FROM metadata WHERE `key` = :key") suspend fun deleteMeta(key: String)
    @Upsert suspend fun saveTransaction(item: TransactionEntity)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertTransaction(item: TransactionEntity): Long
    @Query("DELETE FROM transactions WHERE id=:id") suspend fun deleteTransaction(id: String)
    @Upsert suspend fun saveBudget(item: BudgetEntity)
    @Query("SELECT * FROM monthly_budgets WHERE month=:month") suspend fun budget(month: String): BudgetEntity?
    @Query("SELECT * FROM payment_plans") suspend fun plans(): List<PaymentPlan>
    @Query("SELECT * FROM payment_plans WHERE id=:id") suspend fun plan(id: Long): PaymentPlan?
    @Insert suspend fun insertPlan(item: PaymentPlan): Long
    @Update suspend fun updatePlan(item: PaymentPlan)
    @Query("DELETE FROM payment_plans WHERE id=:id") suspend fun deletePlan(id: Long)
    @Upsert suspend fun saveReview(item: ReviewEntity)
    @Query("SELECT * FROM metadata WHERE `key`=:key") suspend fun meta(key: String): MetaEntity?
    @Upsert suspend fun setMeta(item: MetaEntity)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun seedCategories(items: List<CategoryEntity>)
    @Update suspend fun updateCategories(items: List<CategoryEntity>)
    @Query("SELECT * FROM import_rows WHERE fileHash=:hash") suspend fun receipts(hash: String): List<ImportReceipt>
    @Insert suspend fun saveReceipt(item: ImportReceipt)
}

@Database(entities = [CategoryEntity::class, TransactionEntity::class, BudgetEntity::class, PaymentPlan::class,
    ReviewEntity::class, MetaEntity::class, ImportReceipt::class,
    cn.edu.buaa.ledger.capture.CaptureCandidate::class, cn.edu.buaa.ledger.capture.CaptureReceipt::class], version = 5, exportSchema = true)
abstract class LedgerDatabase : RoomDatabase() {
    abstract fun ledger(): LedgerDao
    abstract fun capture(): cn.edu.buaa.ledger.capture.CaptureDao
    companion object {
        val MIGRATION_4_5 = object : androidx.room.migration.Migration(4, 5) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("""CREATE TABLE IF NOT EXISTS capture_candidates (
                    id TEXT NOT NULL PRIMARY KEY, platform TEXT NOT NULL, packageName TEXT NOT NULL,
                    source TEXT NOT NULL, amountCents INTEGER NOT NULL, type TEXT NOT NULL, kind TEXT NOT NULL,
                    merchant TEXT NOT NULL, occurredAt INTEGER NOT NULL, capturedAt INTEGER NOT NULL,
                    exactTime INTEGER NOT NULL, category TEXT NOT NULL, tradeKey TEXT, warnings TEXT NOT NULL,
                    duplicateOf TEXT, status TEXT NOT NULL, transactionId TEXT)""")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_capture_candidates_tradeKey ON capture_candidates(tradeKey)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_capture_candidates_status ON capture_candidates(status)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_capture_candidates_occurredAt ON capture_candidates(occurredAt)")
                db.execSQL("CREATE TABLE IF NOT EXISTS capture_receipts (eventKey TEXT NOT NULL PRIMARY KEY, candidateId TEXT NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_capture_receipts_candidateId ON capture_receipts(candidateId)")
            }
        }
        val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE payment_plans ADD COLUMN reminderAt INTEGER")
            }
        }
        val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN transactionTime TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE transactions ADD COLUMN transactionZone TEXT NOT NULL DEFAULT ''")
            }
        }
        val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE transactions ADD COLUMN customCategory TEXT NOT NULL DEFAULT ''")
            }
        }
    }
}

val campusCategories = cn.edu.buaa.ledger.domain.CategoryCatalog.ALL.mapIndexed { index, category ->
    CategoryEntity(category.code, category.name, category.type, index)
}

fun TransactionEntity.toEntry(): Entry = Entry(id, type, amountCents, LocalDate.ofEpochDay(dateEpochDay).toString(),
    campusCategories.first { it.code == categoryCode }.name, note, customCategory, transactionTime, transactionZone)
fun Entry.toEntity(source: String = "csv", raw: String = ""): TransactionEntity = TransactionEntity(
    id, type, cents, LocalDate.parse(date).toEpochDay(), campusCategories.first { it.name == cn.edu.buaa.ledger.domain.CategoryCatalog.normalize(category, type) && it.type == type }.code,
    note, source, raw, customCategory = customCategory, transactionTime = transactionTime, transactionZone = transactionZone)
