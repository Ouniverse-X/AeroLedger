package cn.edu.buaa.ledger.lab

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import cn.edu.buaa.ledger.data.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.junit.*
import org.junit.Assert.*
import java.time.LocalDate

class LabRepositoryTest {
    private lateinit var labDb: LabDatabase
    private lateinit var ledgerDb: LedgerDatabase
    private lateinit var repository: LabRepository
    private lateinit var ledger: LedgerRepository
    @Before fun setup() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        labDb = Room.inMemoryDatabaseBuilder(context, LabDatabase::class.java).build()
        ledgerDb = Room.inMemoryDatabaseBuilder(context, LedgerDatabase::class.java).build()
        ledger = LedgerRepository(context, ledgerDb)
        ledgerDb.ledger().seedCategories(campusCategories)
        repository = LabRepository(labDb, ledger)
    }
    @After fun close() { labDb.close(); ledgerDb.close() }
    @Test fun resetReplacesBusinessRecordsAndGeneratesOnlyLedgerBackedItems() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val isolated = object : android.content.ContextWrapper(context) {
            override fun getSharedPreferences(name: String, mode: Int) =
                super.getSharedPreferences("demo_reset_test_$name", mode)
        }
        val draftStore = ManualDraftStore(isolated)
        val reset = DemoReset(ledger, repository, isolated)
        val date = LocalDate.now()
        val month = java.time.YearMonth.from(date).toString()
        val old = TransactionEntity("old", "expense", 100, date.toEpochDay(), "food", "")
        ledger.dao.saveTransaction(old)
        ledger.dao.saveBudget(BudgetEntity(month, 5000))
        ledger.dao.saveReview(ReviewEntity(month, "old review", "", 0))
        ledger.dao.saveReceipt(ImportReceipt("old-file", 1, old.id))
        repository.ensureDemo()
        val originalDemo = repository.observe(LAB_DEMO).first()
        val editedDemoScenario = originalDemo.scenarios.first().copy(title = "演示方案修改")
        repository.saveScenario(editedDemoScenario)
        repository.saveWish(LabWish("old-wish", LAB_PERSONAL, "旧愿望", 200))
        repository.dao.setting(LabSetting("personal:digest", "true"))
        val expectedDemo = repository.observe(LAB_DEMO).first()
        draftStore.save(cn.edu.buaa.ledger.domain.EntryDraft(id = "draft-test"))

        val header = "id,type,amount,date,category,note"
        val first = "first,expense,12.50,$date,餐饮,微信 · 12:10:30 · 商户消费 · 支付成功 · 校园食堂 · 牛肉面"
        val second = "second,income,20,$date,生活费,转入"
        for (csv in listOf(header, "$header\n$first\n$first", "$header\n$first\nsecond,income,-20,$date,生活费,转入")) {
            assertTrue(runCatching { DemoReset.parse(csv) }.isFailure)
        }
        assertEquals(listOf("old"), ledger.dao.transactions().map { it.id })
        assertNotNull(draftStore.read())

        val entries = DemoReset.parse("$header\n$first\n$second")
        assertTrue(runCatching { reset.replace(entries + entries.first()) }.isFailure)
        assertEquals(listOf("old"), ledger.dao.transactions().map { it.id })
        assertEquals(5000L, ledger.dao.budget(month)!!.amountCents)
        assertNotNull(draftStore.read())

        repeat(2) { reset.replace(entries) }
        repository.ensureDemo()
        val personal = repository.observe(LAB_PERSONAL).first()
        val ids = personal.entries.map { it.id }.toSet()
        assertEquals(setOf("first", "second"), ids)
        assertEquals(1, personal.scenarios.size)
        assertEquals(2, personal.memories.size)
        assertEquals(setOf("牛肉面", "转入"), personal.memories.map { it.title }.toSet())
        assertTrue(personal.memories.all { memory -> LabRules.ids(memory.entryIds).all(ids::contains) })
        assertEquals("first", personal.echoes.single().entryId)
        assertTrue(personal.echoes.all { it.rating.isBlank() && it.reason.isBlank() })
        assertTrue(personal.wishes.isEmpty())
        assertTrue(personal.digestEnabled)
        assertEquals(expectedDemo, repository.observe(LAB_DEMO).first())
        assertNull(draftStore.read())
        assertNull(ledger.dao.budget(month))
        assertTrue(ledger.dao.observeReviews().first().isEmpty())
        assertTrue(ledger.dao.receipts("old-file").isEmpty())

        repository.markEcho(LAB_PERSONAL, personal.entries.first { it.id == "first" })
        assertEquals(1, repository.observe(LAB_PERSONAL).first().echoes.size)
    }

    @Test fun previousCsvResetRecoversBuiltInExamplesOnce() = runBlocking {
        val date = LocalDate.now()
        val now = System.currentTimeMillis()
        repository.ensureDemo(date, now)
        val original = repository.observe(LAB_DEMO).first()
        val db = labDb.openHelper.writableDatabase
        for (table in listOf("lab_scenarios", "lab_memories", "lab_echoes", "lab_wishes", "lab_demo_entries")) {
            db.execSQL("DELETE FROM $table")
        }
        repository.dao.setting(LabSetting("imported_demo", "1"))
        val imported = TransactionEntity("first-import", "expense", 600, date.toEpochDay(), "food",
            "微信 · 12:10 · 商户消费 · 支付成功 · 校园食堂 · 商品")
        ledger.dao.saveTransaction(imported)
        repository.saveWish(LabWish("personal-after-import", LAB_PERSONAL, "旧版导入后新建的愿望", 200))
        val legacyMemory = LabMemory(id = "old-import-star", title = "${date.monthValue} 月餐饮账目",
            date = date.toString(), entryIds = imported.id)
        repository.dao.memory(legacyMemory)
        repository.dao.memory(legacyMemory.copy(id = "renamed-star", title = "我的午餐记忆"))
        val personal = repository.observe(LAB_PERSONAL).first()

        repository.ensureDemo(date, now)
        assertEquals(original, repository.observe(LAB_DEMO).first())
        assertEquals(personal.copy(memories = personal.memories.map {
            if (it.id == legacyMemory.id) it.copy(title = "校园食堂") else it
        }), repository.observe(LAB_PERSONAL).first())
        val edited = original.scenarios.first().copy(title = "恢复后编辑的方案")
        repository.saveScenario(edited)
        repository.ensureDemo(date, now)
        assertEquals(edited, repository.dao.scenario(edited.id))
    }

    @Test fun demoSeedingIsIdempotentAndDoesNotCreatePersonalTransactions() = runBlocking {
        repository.ensureDemo()
        val before = repository.observe(LAB_DEMO).first()
        assertTrue(before.memories.size >= 8 && before.scenarios.size >= 3)
        val edited = before.scenarios.first().copy(title = "我的演示修改")
        repository.saveScenario(edited)
        repository.ensureDemo()
        val after = repository.observe(LAB_DEMO).first()
        assertEquals(before.entries.size, after.entries.size)
        assertEquals(before.scenarios.size, after.scenarios.size)
        assertEquals("我的演示修改", after.scenarios.first { it.id == edited.id }.title)
        assertTrue(ledger.dao.transactions().isEmpty())
        assertTrue(repository.observe(LAB_PERSONAL).first().scenarios.isEmpty())
    }
    @Test fun purchaseRetryCreatesOneExpenseAndLinksTheWishOnlyAfterConfirmation() = runBlocking {
        val wish = LabWish("test-wish", LAB_PERSONAL, "一本书", 6800, "想读", createdAt = 0)
        repository.saveWish(wish)
        assertTrue(ledger.dao.transactions().isEmpty())
        val entry = TransactionEntity("ignored", "expense", 6800, LocalDate.now().toEpochDay(), "study", "读书")
        val a = repository.confirmPurchase(wish, entry)
        val b = repository.confirmPurchase(wish, entry)
        assertEquals(a, b)
        assertEquals(1, ledger.dao.transactions().size)
        assertEquals(6800L, ledger.dao.transactions().single().amountCents)
        assertEquals(a, repository.dao.wish(wish.id)!!.transactionId)
    }
    @Test fun demoPurchaseCannotWriteIntoPersonalLedger() = runBlocking {
        val wish = LabWish("demo-buy", LAB_DEMO, "练习购买", 1800, "仅展示", createdAt = 0)
        repository.saveWish(wish)
        val entry = TransactionEntity("ignored", "expense", 1800, LocalDate.now().toEpochDay(), "food", "演示")
        repository.confirmPurchase(wish, entry)
        assertTrue(ledger.dao.transactions().isEmpty())
        assertEquals(1, repository.observe(LAB_DEMO).first().entries.size)
    }
    @Test fun earlyEchoAndWishActionsAreRejectedAndAnswersPersist() = runBlocking {
        val entry = LabEntry("a", "expense", 1200, LocalDate.now(), "food", "午餐")
        ledger.dao.saveTransaction(TransactionEntity("a", "expense", 1200, entry.date.toEpochDay(), "food", "午餐"))
        repository.markEcho(LAB_PERSONAL, entry, 3, 1000)
        repository.markEcho(LAB_PERSONAL, entry, 3, 1000)
        val echo = repository.observe(LAB_PERSONAL).first().echoes.single()
        assertTrue(runCatching { repository.answerEcho(echo, "willing", "值得", 1001) }.isFailure)
        repository.answerEcho(echo, "willing", "愿意再体验", echo.dueAt)
        assertEquals("愿意再体验", repository.observe(LAB_PERSONAL).first().echoes.single().reason)
        val wish = LabWish("wait", LAB_PERSONAL, "等待", 100, createdAt = 1000)
        repository.saveWish(wish)
        assertTrue(runCatching { repository.decideWish(wish, "changed", 1001) }.isFailure)
    }
    @Test fun featureDatabaseReopensWithoutLosingMemoryLinksOrOriginalBudget() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "lab-persistence-${java.util.UUID.randomUUID()}.db"
        val fileDb = Room.databaseBuilder(context, LabDatabase::class.java, name).build()
        val local = LabRepository(fileDb, ledger)
        try {
            val entry = LabEntry("a", "expense", 100, LocalDate.now(), "study", "打印")
            ledger.dao.saveTransaction(TransactionEntity("a", "expense", 100, entry.date.toEpochDay(), "study", "打印"))
            local.saveMemory(LabMemory("memory", LAB_PERSONAL, "复习周", entry.date.toString(), "一起努力", "study", "a"), listOf(entry))
            ledger.dao.saveBudget(BudgetEntity("2026-12", 150000))
            fileDb.close()
            val reopened = Room.databaseBuilder(context, LabDatabase::class.java, name).build()
            try { assertEquals("a", reopened.lab().memories(LAB_PERSONAL).first().single().entryIds) } finally { reopened.close() }
            assertEquals(150000L, ledger.dao.budget("2026-12")!!.amountCents)
        } finally { if (fileDb.isOpen) fileDb.close(); context.deleteDatabase(name) }
    }
    @Test fun aStaleObjectCannotMoveToTheOtherDataset() = runBlocking {
        val scenario = LabScenario(id = "owned", dataset = LAB_PERSONAL)
        repository.saveScenario(scenario)
        assertTrue(runCatching { repository.saveScenario(scenario.copy(dataset = LAB_DEMO)) }.isFailure)
        assertEquals(1, repository.observe(LAB_PERSONAL).first().scenarios.size)
        assertTrue(repository.observe(LAB_DEMO).first().scenarios.isEmpty())
    }
    @Test fun purchaseRecoveryLinksExistingOwnedExpenseWithoutOverwritingItsAmount() = runBlocking {
        val wish = LabWish("recovery", LAB_PERSONAL, "一本书", 6800, createdAt = 0)
        repository.saveWish(wish)
        ledger.dao.saveTransaction(TransactionEntity("wish-recovery", "expense", 6000, LocalDate.now().toEpochDay(), "study", "第一次确认的金额",
            sourceType = "wish", sourceText = "future-locker:recovery"))
        repository.confirmPurchase(wish, TransactionEntity("new", "expense", 9900, LocalDate.now().toEpochDay(), "study", "重试金额"))
        assertEquals(6000L, ledger.dao.transaction("wish-recovery")!!.amountCents)
        assertEquals("purchased", repository.dao.wish(wish.id)!!.status)
    }
    @Test fun echoCannotCopyARecordFromTheOtherNamespace() = runBlocking {
        repository.ensureDemo()
        val fakePersonal = repository.observe(LAB_DEMO).first().entries.first { it.type == "expense" }
        assertTrue(runCatching { repository.markEcho(LAB_PERSONAL, fakePersonal) }.isFailure)
        assertTrue(repository.observe(LAB_PERSONAL).first().echoes.isEmpty())
    }
    @Test fun editingDuringPurchaseCannotResurrectAWaitingWish() = runBlocking {
        val wish = LabWish("concurrent", LAB_PERSONAL, "书", 1000, createdAt = 0)
        repository.saveWish(wish)
        coroutineScope {
            val purchase = async { repository.confirmPurchase(wish, TransactionEntity("ignored", "expense", 1000,
                LocalDate.now().toEpochDay(), "study", "已确认")) }
            val edit = async { runCatching { repository.saveWish(wish.copy(reason = "补充理由")) } }
            purchase.await(); edit.await()
        }
        assertEquals("purchased", repository.dao.wish(wish.id)!!.status)
        assertEquals(1, ledger.dao.transactions().size)
    }
    @Test fun purchaseCollisionLeavesUnrelatedTransactionIntact() = runBlocking {
        val wish = LabWish("collision", LAB_PERSONAL, "书", 1000, createdAt = 0)
        repository.saveWish(wish)
        val original = TransactionEntity("wish-collision", "expense", 1234, LocalDate.now().toEpochDay(), "food", "已有账目")
        ledger.dao.saveTransaction(original)
        assertTrue(runCatching { repository.confirmPurchase(wish, original) }.isFailure)
        assertEquals(original, ledger.dao.transaction(original.id))
        assertEquals("waiting", repository.dao.wish(wish.id)!!.status)
    }
    @Test fun missingMemoryLinksAreRetainedWhileEditingItsStory() = runBlocking {
        val entry = TransactionEntity("link", "expense", 100, LocalDate.now().toEpochDay(), "study", "打印")
        ledger.dao.saveTransaction(entry)
        val memory = LabMemory("lost", LAB_PERSONAL, "复习周", LocalDate.now().toString(), entryIds = entry.id)
        repository.saveMemory(memory, listOf(entry.labEntry()))
        ledger.dao.deleteTransaction(entry.id)
        repository.saveMemory(memory.copy(note = "账目删除，故事还在"), emptyList())
        assertEquals("账目删除，故事还在", repository.dao.memory(memory.id)!!.note)
        assertEquals(entry.id, repository.dao.memory(memory.id)!!.entryIds)
    }
}
