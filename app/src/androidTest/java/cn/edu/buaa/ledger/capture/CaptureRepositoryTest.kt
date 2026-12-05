package cn.edu.buaa.ledger.capture

import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.edu.buaa.ledger.data.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class CaptureRepositoryTest {
    @get:Rule val migration = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(),
        LedgerDatabase::class.java.canonicalName!!, FrameworkSQLiteOpenHelperFactory())
    private lateinit var db: LedgerDatabase
    private lateinit var captures: CaptureRepository
    private val now = System.currentTimeMillis()
    @Before fun setup() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, LedgerDatabase::class.java).build()
        db.ledger().seedCategories(campusCategories)
        captures = CaptureRepository(LedgerRepository(context, db))
    }
    @After fun close() { db.close() }
    private fun input(key: String, trade: String = "", source: String = "accessibility") = PaymentInput(
        "com.tencent.mm", source, key, "支付成功\n付款金额：32.00元\n商户：麦当劳" +
            if (trade.isEmpty()) "" else "\n交易单号：$trade", now)
    private fun entry(id: String) = TransactionEntity(id, "expense", 3200, LocalDate.now().toEpochDay(), "food", "麦当劳")

    @Test fun repeatedEventIsPersistentlyDeduplicated() = runBlocking {
        assertTrue(captures.collect(input("same")))
        val reopened = CaptureRepository(LedgerRepository(InstrumentationRegistry.getInstrumentation().targetContext, db))
        assertFalse(reopened.collect(input("same")))
        assertEquals(1, db.capture().observePending().first().size)
    }
    @Test fun twoSamePricePaymentsAreKept() = runBlocking {
        captures.collect(input("first")); captures.collect(input("second"))
        val list = db.capture().observePending().first()
        assertEquals(2, list.size)
        assertNotNull(list.firstOrNull { it.duplicateOf != null })
    }
    @Test fun candidateSurvivesDatabaseConnectionReopen() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "capture-persistence-${java.util.UUID.randomUUID()}"
        db.close()
        db = Room.databaseBuilder(context, LedgerDatabase::class.java, name).build()
        db.ledger().seedCategories(campusCategories)
        captures = CaptureRepository(LedgerRepository(context, db))
        captures.collect(input("persisted"))
        val id = db.capture().observePending().first().single().id
        db.close()
        db = Room.databaseBuilder(context, LedgerDatabase::class.java, name).build()
        captures = CaptureRepository(LedgerRepository(context, db))
        assertEquals(id, db.capture().observePending().first().single().id)
        assertFalse(captures.collect(input("persisted")))
    }
    @Test fun possibleCrossPlatformPaymentIsFlaggedAndKept() = runBlocking {
        captures.collect(input("wechat"))
        captures.collect(input("alipay").copy(packageName = "com.eg.android.AlipayGphone"))
        val list = db.capture().observePending().first()
        assertEquals(2, list.size)
        assertNotNull(list.firstOrNull { it.duplicateOf != null })
    }
    @Test fun manualEntryCanBeFlaggedWithoutBeingChanged() = runBlocking {
        db.ledger().saveTransaction(entry("manual"))
        captures.collect(input("event"))
        assertEquals("transaction:manual", db.capture().observePending().first().single().duplicateOf)
        assertEquals("manual", db.ledger().transactions().single().sourceType)
    }
    @Test fun sameTradeAcrossPageTextAndOcrIsMerged() = runBlocking {
        captures.collect(input("page", "1234567890123456", "accessibility"))
        assertFalse(captures.collect(input("ocr", "1234567890123456", "ocr")))
        assertEquals(1, db.capture().observePending().first().size)
    }
    @Test fun sameTradeCanEnrichPendingMerchantAndTime() = runBlocking {
        captures.collect(input("first", "1234567890123456").copy(text = "支付成功\n付款金额：32元\n交易单号：1234567890123456"))
        captures.collect(input("second", "1234567890123456", "accessibility").copy(text =
            "支付成功\n付款金额：32元\n商户：麦当劳\n交易单号：1234567890123456\n支付时间：2026-12-05 12:30:25"))
        val candidate = db.capture().observePending().first().single()
        assertEquals("麦当劳", candidate.merchant)
        assertTrue(candidate.exactTime)
        assertFalse(candidate.warnings.contains("采集时间"))
    }
    @Test fun conflictingAmountsForSameTradeAreNotDropped() = runBlocking {
        captures.collect(input("first", "1234567890123456"))
        val second = input("second", "1234567890123456").let { it.copy(text = it.text.replace("32.00", "33.00")) }
        captures.collect(second)
        assertFalse(captures.collect(second.copy(eventKey = "third")))
        assertEquals(2, db.capture().observePending().first().size)
    }
    @Test fun distinctTradeIdsAreNotFlaggedAsDuplicates() = runBlocking {
        captures.collect(input("first", "1234567890123456")); captures.collect(input("second", "1234567890123457"))
        assertTrue(db.capture().observePending().first().all { it.duplicateOf == null })
    }
    @Test fun concurrentConfirmOnlyWritesOneTransaction() = runBlocking {
        captures.collect(input("event"))
        val candidate = db.capture().observePending().first().single()
        val ids = coroutineScope { (1..8).map { async(Dispatchers.IO) { captures.confirm(candidate.id, entry(candidate.id)) } }.awaitAll() }
        assertEquals(1, ids.distinct().size)
        assertEquals(1, db.ledger().transactions().size)
        assertEquals(0, db.capture().observePending().first().size)
    }
    @Test fun invalidConfirmationRollsBack() = runBlocking {
        captures.collect(input("event"))
        val candidate = db.capture().observePending().first().single()
        assertTrue(runCatching { captures.confirm(candidate.id, entry(candidate.id).copy(amountCents = 0)) }.isFailure)
        assertEquals("pending", db.capture().candidate(candidate.id)?.status)
        assertTrue(db.ledger().transactions().isEmpty())
    }
    @Test fun ignoringPreservesStrongDedupWithoutAffectingLedger() = runBlocking {
        captures.collect(input("event", "1234567890123456"))
        val candidate = db.capture().observePending().first().single()
        captures.ignore(candidate.id)
        assertFalse(captures.collect(input("new-event", "1234567890123456")))
        assertTrue(db.ledger().transactions().isEmpty())
        assertTrue(runCatching { captures.confirm(candidate.id, entry(candidate.id)) }.isFailure)
    }
    @Test fun migrationPreservesExistingLedgerAndCreatesValidatedTables() {
        // A new per-run database avoids deleting any existing test database.
        val name = "capture-migration-${java.util.UUID.randomUUID()}"
        migration.createDatabase(name, 4).apply {
            execSQL("INSERT INTO categories VALUES ('food', '餐饮', 'expense', 0)")
            execSQL("INSERT INTO transactions (id,type,amountCents,dateEpochDay,categoryCode,note,sourceType,sourceText,createdAt,updatedAt) VALUES ('old','expense',3200,20000,'food','旧账','manual','',1,1)")
            close()
        }
        migration.runMigrationsAndValidate(name, 5, true, LedgerDatabase.MIGRATION_4_5).use { migrated ->
            migrated.query("SELECT amountCents, note FROM transactions WHERE id='old'").use {
                assertTrue(it.moveToFirst()); assertEquals(3200L, it.getLong(0)); assertEquals("旧账", it.getString(1))
            }
        }
    }
}
