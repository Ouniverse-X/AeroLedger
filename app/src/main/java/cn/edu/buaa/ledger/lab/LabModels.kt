package cn.edu.buaa.ledger.lab

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.*
import java.time.temporal.TemporalAdjusters
import java.util.UUID
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.sqrt
import kotlin.random.Random

const val MAX_SIMULATION_WEEKS = 8
const val DEFAULT_SIMULATION_WEEKS = 4

const val LAB_DEMO = "demo"
const val LAB_PERSONAL = "personal"
fun labId() = UUID.randomUUID().toString()

data class LabEntry(val id: String, val type: String, val amountCents: Long, val date: LocalDate,
    val category: String, val note: String, val time: String = "")

@Entity(tableName = "lab_scenarios")
data class LabScenario(@PrimaryKey val id: String = labId(), val dataset: String = LAB_PERSONAL,
    val title: String = "我的另一条航线", val month: String = YearMonth.now().toString(),
    val category: String = "food", val aFrequency: Int = 2, val aDeltaCents: Long = -1200,
    val bFrequency: Int = 0, val bDeltaCents: Long = 0, val weeks: Int = DEFAULT_SIMULATION_WEEKS, val note: String = "")

@Entity(tableName = "lab_memories")
data class LabMemory(@PrimaryKey val id: String = labId(), val dataset: String = LAB_PERSONAL,
    val title: String = "校园里的一天", val date: String = LocalDate.now().toString(),
    val note: String = "", val category: String = "food", val entryIds: String = "") : java.io.Serializable

@Entity(tableName = "lab_echoes")
data class LabEcho(@PrimaryKey val id: String = labId(), val dataset: String = LAB_PERSONAL,
    val entryId: String, val title: String, val amountCents: Long, val date: String,
    val requestedAt: Long, val dueAt: Long, val rating: String = "", val reason: String = "",
    val answeredAt: Long = 0) : java.io.Serializable

@Entity(tableName = "lab_wishes")
data class LabWish(@PrimaryKey val id: String = labId(), val dataset: String = LAB_PERSONAL,
    val title: String = "寄给未来的自己", val amountCents: Long = 0, val reason: String = "",
    val createdAt: Long = System.currentTimeMillis(), val unlockAt: Long = createdAt + 48 * 3600000L,
    val status: String = "waiting", val transactionId: String = "") : java.io.Serializable

@Entity(tableName = "lab_resolutions", primaryKeys = ["dataset", "clueKey"])
data class LabResolution(val dataset: String, val clueKey: String, val status: String,
    val note: String = "", val updatedAt: Long = System.currentTimeMillis())

@Entity(tableName = "lab_settings")
data class LabSetting(@PrimaryKey val key: String, val value: String)

@Entity(tableName = "lab_demo_entries")
data class LabDemoEntry(@PrimaryKey val id: String, val type: String, val amountCents: Long,
    val date: String, val category: String, val note: String, val time: String = "") {
    fun entry() = LabEntry(id, type, amountCents, LocalDate.parse(date), category, note, time)
}

data class LabSnapshot(val dataset: String = LAB_DEMO, val entries: List<LabEntry> = emptyList(),
    val scenarios: List<LabScenario> = emptyList(), val memories: List<LabMemory> = emptyList(),
    val echoes: List<LabEcho> = emptyList(), val wishes: List<LabWish> = emptyList(),
    val resolutions: List<LabResolution> = emptyList(), val paused: Boolean = false,
    val digestEnabled: Boolean = false, val ready: Boolean = false, val today: LocalDate = LocalDate.now()) {
    val demo get() = dataset == LAB_DEMO
}

data class LabProjection(val weeks: Int, val baseline: Long, val routeA: Long, val routeB: Long,
    val clampedA: Boolean, val clampedB: Boolean) {
    val savedA get() = baseline - routeA
    val savedB get() = baseline - routeB
}
data class LabClue(val key: String, val kind: String, val title: String, val evidence: String,
    val entryIds: List<String>, val amountCents: Long, val referenceCents: Long = 0, val category: String = "") : java.io.Serializable
data class EchoSummary(val answered: Int, val willing: Int, val neutral: Int, val unwilling: Int, val willingCents: Long)

object LabRules {
    fun dailySpending(entries: List<LabEntry>, month: YearMonth, today: LocalDate): List<Long> {
        val first = month.atDay(1)
        val last = minOf(today, month.atEndOfMonth())
        val totals = entries.asSequence()
            .filter { it.type == "expense" && it.date in first..last }
            .groupingBy { it.date.dayOfMonth }
            .fold(0L) { total, entry -> total + entry.amountCents }
        return (1..if (last < first) 0 else last.dayOfMonth).map { totals[it] ?: 0L }
    }

    fun validateSimulation(aFrequency: Int, aDeltaCents: Long, bFrequency: Int, bDeltaCents: Long, weeks: Int) {
        require(weeks in 1..MAX_SIMULATION_WEEKS) { "请选择 1～8 周" }
        require(aFrequency in 0..30 && bFrequency in 0..30 &&
            aDeltaCents in -99999999L..99999999L && bDeltaCents in -99999999L..99999999L) {
            "每周次数需为 0～30 次，单次调整不超过 999999.99 元"
        }
    }

    fun projectByWeek(dailyExpenses: List<Long>, aFrequency: Int, aDeltaCents: Long,
        bFrequency: Int, bDeltaCents: Long, weeks: Int): List<LabProjection> {
        validateSimulation(aFrequency, aDeltaCents, bFrequency, bDeltaCents, weeks)
        require(dailyExpenses.size in 1..31 && dailyExpenses.all { it >= 0 })
        val totalActual = dailyExpenses.sum()
        val averageNumerator = BigDecimal.valueOf(totalActual)
        val knownDays = BigDecimal.valueOf(dailyExpenses.size.toLong())
        var point = LabProjection(0, 0, 0, 0, false, false)
        return buildList {
            add(point)
            for (week in 1..weeks) {
                val days = week * 7
                val baseline = if (days <= dailyExpenses.size) {
                    dailyExpenses.take(days).sum()
                } else {
                    // Round the cumulative estimate to cents before taking the weekly difference.
                    totalActual + averageNumerator.multiply(BigDecimal.valueOf((days - dailyExpenses.size).toLong()))
                        .divide(knownDays, 0, RoundingMode.HALF_UP).longValueExact()
                }
                val weekBase = baseline - point.baseline
                val a = weekBase + aFrequency * aDeltaCents
                val b = weekBase + bFrequency * bDeltaCents
                point = LabProjection(week, baseline, point.routeA + a.coerceAtLeast(0),
                    point.routeB + b.coerceAtLeast(0), point.clampedA || a < 0, point.clampedB || b < 0)
                add(point)
            }
        }
    }
    fun ready(dueAt: Long, now: Long = System.currentTimeMillis()) = now >= dueAt
    fun ids(encoded: String) = encoded.split('|').filter(String::isNotBlank).distinct()
    fun echoSummary(echoes: List<LabEcho>, since: Long): EchoSummary {
        val answered = echoes.filter { it.rating in listOf("willing", "neutral", "unwilling") && it.answeredAt >= since }
        return EchoSummary(answered.size, answered.count { it.rating == "willing" }, answered.count { it.rating == "neutral" },
            answered.count { it.rating == "unwilling" }, answered.filter { it.rating == "willing" }.sumOf { it.amountCents })
    }
    fun nextDigest(now: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
        val local = Instant.ofEpochMilli(now).atZone(zone)
        var next = local.toLocalDate().with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY)).atTime(19, 0).atZone(zone)
        if (!next.isAfter(local)) next = next.plusWeeks(1)
        return next.toInstant().toEpochMilli()
    }
    internal fun starColumns(count: Int): Int = when (count) {
        in 1..4 -> 2
        in 5..9 -> 3
        in 10..24 -> 6
        else -> ceil(sqrt(count * 1.8)).toInt().coerceAtLeast(1)
    }

    fun starPosition(id: String, index: Int, count: Int): Pair<Float, Float> {
        require(index in 0 until count)
        val columns = starColumns(count)
        val rows = (count + columns - 1) / columns
        val row = index / columns
        val column = if (row % 2 == 0) index % columns else columns - 1 - index % columns
        val random = Random(id.hashCode())
        val x = .045f + .91f * (column + .35f + random.nextFloat() * .30f) / columns
        val y = (190f + 650f * (row + .24f + random.nextFloat() * .30f) / rows) / 900f
        return x to y
    }
    fun detect(entries: List<LabEntry>, month: YearMonth, today: LocalDate = month.atEndOfMonth()): List<LabClue> {
        val expenses = entries.filter { it.type == "expense" && !it.date.isAfter(today) }
        val current = expenses.filter { YearMonth.from(it.date) == month }
        val duplicates = current.groupBy { "${it.date}:${it.amountCents}" }.filterValues { it.size > 1 }.map { (key, group) ->
            LabClue("duplicate:$key:${group.map { it.id }.sorted().joinToString(":")}", "duplicate", "同日同额 值得一起核对",
                "${group.first().date} 有 ${group.size} 笔支出 单笔 ¥${money(group.first().amountCents)}\n金额相同也可能是正常消费 不会自动删账",
                group.map { it.id }, group.sumOf { it.amountCents })
        }
        val historyMonths = expenses.map { YearMonth.from(it.date) }.filter { it < month }.distinct().sortedDescending().take(3)
        if (historyMonths.size < 2) return duplicates
        val changes = current.groupBy { it.category }.mapNotNull { (category, rows) ->
            val previous = expenses.filter { YearMonth.from(it.date) in historyMonths && it.category == category }.sumOf { it.amountCents }
            val count = historyMonths.size.toLong()
            val average = BigDecimal.valueOf(previous).divide(BigDecimal.valueOf(count), 0, RoundingMode.HALF_UP).longValueExact()
            val amount = rows.sumOf { it.amountCents }
            if (previous <= 0 || amount * count < previous * 2 || amount * count - previous < 5000 * count) null
            else LabClue("change:$month:$category", "change", "这类消费 和往常有些不同",
                "本月 ¥${money(amount)}；此前 ${historyMonths.size} 个有记录月份（${historyMonths.last()} 至 ${historyMonths.first()}）月均 ¥${money(average)}\n达到 2 倍且增加至少 50 元 仅供核对原因",
                rows.map { it.id }, amount, average, category)
        }
        return (duplicates + changes).take(40)
    }
    fun money(cents: Long) = cn.edu.buaa.ledger.LedgerRules.money(cents)
}

/** All callbacks are wired by LabHost; screens never write the original ledger implicitly. */
class LabActions(val saveScenario: (LabScenario) -> Unit, val deleteScenario: (LabScenario) -> Unit,
    val saveMemory: (LabMemory) -> Unit, val deleteMemory: (LabMemory) -> Unit,
    val markEcho: (LabEntry, Int) -> Unit, val answerEcho: (LabEcho, String, String) -> Unit,
    val saveWish: (LabWish) -> Unit, val decideWish: (LabWish, String) -> Unit,
    val purchase: (LabWish) -> Unit, val resolve: (LabClue, String, String) -> Unit,
    val setPaused: (Boolean) -> Unit, val setDigest: (Boolean) -> Unit,
    val pinWidget: () -> Unit, val openEntry: (LabEntry) -> Unit, val openPage: (String) -> Unit)
