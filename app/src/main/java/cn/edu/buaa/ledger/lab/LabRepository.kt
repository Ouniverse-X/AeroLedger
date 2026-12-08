package cn.edu.buaa.ledger.lab

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import cn.edu.buaa.ledger.data.*
import cn.edu.buaa.ledger.LedgerRules
import kotlinx.coroutines.flow.*
import java.time.*

class LabRepository(val database: LabDatabase, private val ledger: LedgerRepository) {
    val dao = database.lab()
    suspend fun ensureDemo(today: LocalDate = LocalDate.now(), now: Long = System.currentTimeMillis()) = database.withTransaction {
        // The first CSV reset removed the examples but left both seed markers behind.
        if (dao.setting("imported_demo")?.value == "1") {
            dao.deleteSetting("demo_seed_v1")
            dao.deleteSetting("demo_memory_seed_v2")
            renameImportedMemories()
            dao.setting(LabSetting("imported_demo", "2"))
        }
        if (dao.setting("demo_seed_v1") == null) {
            val seed = LabFixtures.create(today, now)
            seed.entries.forEach { dao.demoEntry(it) }
            seed.scenarios.forEach { dao.scenario(it) }
            seed.memories.forEach { dao.memory(it) }
            seed.echoes.forEach { dao.echo(it) }
            seed.wishes.forEach { dao.wish(it) }
            dao.setting(LabSetting("demo_seed_v1", "1"))
        }
        if (dao.setting("demo_memory_seed_v2") == null) {
            LabFixtures.extraMemories().forEach { memory ->
                val entry = dao.demoEntry(memory.entryIds)
                if (entry != null && dao.memory(memory.id) == null) {
                    dao.memory(memory.copy(date = entry.date))
                }
            }
            dao.setting(LabSetting("demo_memory_seed_v2", "1"))
        }
    }

    private suspend fun renameImportedMemories() {
        val categories = campusCategories.associate { it.code to it.name }
        val entries = ledger.dao.transactions().associateBy { it.id }
        for (memory in dao.memories(LAB_PERSONAL).first()) {
            val category = categories[memory.category] ?: continue
            val month = LocalDate.parse(memory.date).monthValue
            if (memory.title != "$month 月${category}账目" || memory.note.isNotBlank()) continue
            val linked = LabRules.ids(memory.entryIds).mapNotNull { entries[it]?.labEntry() }
            if (linked.isNotEmpty()) dao.memory(memory.copy(title = DemoLabRecords.memoryTitle(linked, memory.category)))
        }
    }

    internal suspend fun replaceDemoRecords(seed: DemoLabRecords) = database.withTransaction {
        ensureDemo()
        val db = database.openHelper.writableDatabase
        for (table in listOf("lab_scenarios", "lab_memories", "lab_echoes", "lab_wishes", "lab_resolutions")) {
            db.execSQL("DELETE FROM $table WHERE dataset = ?", arrayOf(LAB_PERSONAL))
        }
        dao.deleteSetting("digest:last_week")
        dao.setting(LabSetting("imported_demo", "2"))
        seed.scenarios.forEach { dao.scenario(it) }
        seed.memories.forEach { dao.memory(it) }
        seed.echoes.forEach { dao.echo(it) }
    }

    fun observe(dataset: String): Flow<LabSnapshot> {
        requireDataset(dataset)
        val main = combine(dao.scenarios(dataset), dao.memories(dataset), dao.echoes(dataset), dao.wishes(dataset), dao.resolutions(dataset)) { s, m, e, w, r ->
            LabSnapshot(dataset, scenarios = s, memories = m, echoes = e, wishes = w, resolutions = r)
        }
        val entries: Flow<List<LabEntry>> = if (dataset == LAB_DEMO) dao.demoEntries().map { it.map(LabDemoEntry::entry) }
            else ledger.data.map { it.entries.map { row -> row.labEntry() } }
        return combine(main, entries, dao.settings()) { snapshot, rows, settings ->
            snapshot.copy(entries = rows, paused = settings.any { it.key == "$dataset:paused" && it.value == "true" },
                digestEnabled = settings.any { it.key == "personal:digest" && it.value == "true" }, ready = true, today = LocalDate.now())
        }
    }
    suspend fun saveScenario(item: LabScenario) = database.withTransaction {
        requireDataset(item.dataset); require(item.title.isNotBlank() && item.title.length <= 40) { "方案名称需为 1～40 字" }
        require(dao.scenario(item.id)?.dataset.let { it == null || it == item.dataset }) { "方案不属于当前账本" }
        require(item.note.length <= 400) { "假设说明最多 400 字" }
        val month = YearMonth.parse(item.month)
        require(month.year in 1900..2100)
        LabRules.validateSimulation(item.aFrequency, item.aDeltaCents, item.bFrequency, item.bDeltaCents, item.weeks)
        dao.scenario(item)
    }
    suspend fun deleteScenario(item: LabScenario) { requireDataset(item.dataset); dao.deleteScenario(item.id, item.dataset) }
    suspend fun saveMemory(item: LabMemory, @Suppress("UNUSED_PARAMETER") entries: List<LabEntry>) = database.withTransaction {
        requireDataset(item.dataset)
        val old = dao.memory(item.id)
        require(old == null || old.dataset == item.dataset) { "记忆不属于当前账本" }
        require(item.title.isNotBlank() && item.title.length <= 40) { "事件名称需为 1～40 字" }
        require(item.note.length <= 300) { "记忆留言最多 300 字" }
        val date = LocalDate.parse(item.date); require(date.year in 1900..2100)
        val ids = LabRules.ids(item.entryIds)
        require(ids.isNotEmpty()) { "请至少关联一笔账目" }
        val priorIds = old?.let { LabRules.ids(it.entryIds) }.orEmpty()
        require(ids.all { id -> id in priorIds || ownedEntry(item.dataset, id) != null }) { "部分账目不属于当前账本 请重新选择" }
        dao.memory(item.copy(entryIds = ids.joinToString("|")))
    }
    suspend fun deleteMemory(item: LabMemory) { requireDataset(item.dataset); dao.deleteMemory(item.id, item.dataset) }
    suspend fun markEcho(dataset: String, entry: LabEntry, days: Int = 3, now: Long = System.currentTimeMillis()) = database.withTransaction {
        requireDataset(dataset)
        val actual = ownedEntry(dataset, entry.id) ?: error("这笔账目已删除或不属于当前账本")
        require(actual.type == "expense") { "消费回声只回访主动选择的支出" }; require(days in 1..30)
        if (dao.echo(dataset, actual.id) == null) dao.echo(LabEcho(dataset = dataset, entryId = actual.id,
            title = actual.note.ifBlank { "一笔校园消费" }.take(200), amountCents = actual.amountCents, date = actual.date.toString(),
            requestedAt = now, dueAt = now + days * 86400000L))
    }
    suspend fun answerEcho(item: LabEcho, rating: String, reason: String, now: Long = System.currentTimeMillis()) = database.withTransaction {
        requireDataset(item.dataset)
        val old = dao.echo(item.id) ?: error("回声不存在")
        require(old.dataset == item.dataset) { "回声不属于当前账本" }
        require(LabRules.ready(old.dueAt, now)) { "回声尚未到期 先让感受沉淀一下" }
        require(rating in listOf("willing", "neutral", "unwilling")); require(reason.length <= 300)
        dao.echo(old.copy(rating = rating, reason = reason, answeredAt = now))
    }
    suspend fun saveWish(item: LabWish) = database.withTransaction {
        requireDataset(item.dataset); require(item.title.isNotBlank() && item.title.length <= 40) { "愿望名称需为 1～40 字" }
        require(item.amountCents in 1..LedgerRules.MAX_CENTS) { "请输入有效价格" }; require(item.reason.length <= 300)
        val old = dao.wish(item.id)
        if (old == null) dao.wish(item.copy(status = "waiting", unlockAt = item.createdAt + 48 * 3600000L, transactionId = ""))
        else {
            require(old.dataset == item.dataset && old.status != "purchased") { "已购买愿望不再修改" }
            dao.wish(old.copy(title = item.title, amountCents = item.amountCents, reason = item.reason))
        }
    }
    suspend fun decideWish(item: LabWish, status: String, now: Long = System.currentTimeMillis()) = database.withTransaction {
        val old = dao.wish(item.id) ?: error("愿望不存在")
        require(old.dataset == item.dataset && old.status != "purchased")
        require(LabRules.ready(old.unlockAt, now)) { "48 小时冷静期还没有结束" }
        require(status in listOf("kept", "changed", "waiting"))
        dao.wish(old.copy(status = status))
    }
    /** Stable transaction id makes retry safe even if process stops between the two databases. */
    suspend fun confirmPurchase(item: LabWish, entry: TransactionEntity, now: Long = System.currentTimeMillis()): String = database.withTransaction {
        requireDataset(item.dataset)
        val old = dao.wish(item.id) ?: error("愿望不存在")
        require(old.dataset == item.dataset && LabRules.ready(old.unlockAt, now)) { "请等待冷静期结束" }
        require(old.status != "changed") { "请先选择依然想要 再确认购买" }
        val id = "wish-${old.id}"
        if (old.status == "purchased") return@withTransaction old.transactionId
        val marker = "future-locker:${old.id}"
        val safe = entry.copy(id = id, sourceType = "wish", sourceText = marker)
        require(safe.type == "expense") { "购买只能记录支出" }; LedgerRules.validate(safe.toEntry())
        if (old.dataset == LAB_DEMO) dao.insertDemoEntry(LabDemoEntry(id, safe.type, safe.amountCents,
            LocalDate.ofEpochDay(safe.dateEpochDay).toString(), safe.categoryCode, safe.note, safe.transactionTime))
        else {
            val inserted = ledger.dao.insertTransaction(safe)
            if (inserted == -1L) {
                val existing = ledger.dao.transaction(id) ?: error("购买记录保存失败 请重试")
                require(existing.sourceType == "wish" && existing.sourceText == marker) { "记录编号冲突 请保留现有账目并联系维护者" }
            }
        }
        dao.wish(old.copy(status = "purchased", transactionId = id))
        id
    }
    suspend fun resolve(dataset: String, clue: LabClue, status: String, note: String) {
        requireDataset(dataset); require(status in listOf("normal", "ignored", "open")); require(note.length <= 300)
        dao.resolution(LabResolution(dataset, clue.key, status, note))
    }
    suspend fun setPaused(dataset: String, paused: Boolean) { requireDataset(dataset); dao.setting(LabSetting("$dataset:paused", paused.toString())) }
    suspend fun setDigest(enabled: Boolean) { dao.setting(LabSetting("personal:digest", enabled.toString())) }
    private suspend fun ownedEntry(dataset: String, id: String): LabEntry? =
        if (dataset == LAB_DEMO) dao.demoEntry(id)?.entry() else ledger.dao.transaction(id)?.labEntry()
    private fun requireDataset(value: String) { require(value in listOf(LAB_DEMO, LAB_PERSONAL)) }
    companion object {
        fun create(context: Context, ledger: LedgerRepository) = LabRepository(
            Room.databaseBuilder(context.applicationContext, LabDatabase::class.java, "campus-lab.db").build(), ledger)
    }
}
fun TransactionEntity.labEntry() = LabEntry(id, type, amountCents, LocalDate.ofEpochDay(dateEpochDay), categoryCode, note, transactionTime)
