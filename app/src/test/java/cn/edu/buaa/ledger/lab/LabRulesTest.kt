package cn.edu.buaa.ledger.lab

import org.junit.Assert.*
import org.junit.Test
import java.time.*

class LabRulesTest {
    private val today = LocalDate.of(2026, 12, 7)
    private fun entry(id: String, date: LocalDate, cents: Long, category: String = "food", type: String = "expense") =
        LabEntry(id, type, cents, date, category, "测试账目")

    @Test fun twoTwelveYuanChangesPerWeekSave192YuanAfterEightWeeks() {
        val p = LabRules.project(100000, 30, 2, -1200, 0, 0, 8)
        assertEquals(19200L, p.savedA)
        assertEquals(0L, p.savedB)
        assertEquals(p.baseline - 19200, p.routeA)
    }
    @Test fun projectedSpendingCannotBeNegative() {
        val p = LabRules.project(100, 30, 7, -10000, 0, 0, 1)
        assertEquals(0L, p.routeA)
        assertEquals(p.baseline, p.savedA)
        assertTrue(p.clampedA)
    }
    @Test fun travelCostRaisesSpendingAndDoesNotBecomeIncome() {
        val p = LabRules.project(30000, 30, 1, 20000, 0, 0, 2)
        assertEquals(-40000L, p.savedA)
        assertEquals(p.baseline + 40000, p.routeA)
    }
    @Test fun invalidAssumptionsAreRejected() {
        for (weeks in listOf(0, 9, 25)) assertTrue(runCatching { LabRules.project(30000, 30, 2, -1200, 0, 0, weeks) }.isFailure)
        assertTrue(runCatching { LabRules.project(30000, 30, -1, -1200, 0, 0, 8) }.isFailure)
    }
    @Test fun weeklyRoutesStartAtZeroAndAccumulateAgainstTheSameMonth() {
        val points = LabRules.projectByWeek(90000, 30, 2, -1200, 0, 0, 8)
        assertEquals((0..8).toList(), points.map { it.weeks })
        assertEquals((0..8).map { it * 18600L }, points.map { it.routeA })
        assertEquals((0..8).map { it * 21000L }, points.map { it.routeB })
        assertEquals(LabRules.project(90000, 30, 2, -1200, 0, 0, 8), points.last())
    }
    @Test fun fortyEightHourBoundaryIsInclusive() {
        val start = Instant.parse("2026-12-05T10:00:00Z").toEpochMilli()
        assertFalse(LabRules.ready(start + 48 * 3600000L, start + 48 * 3600000L - 1))
        assertTrue(LabRules.ready(start + 48 * 3600000L, start + 48 * 3600000L))
    }
    @Test fun duplicateClueKeepsSeparateSamePricePaymentsForReview() {
        val entries = listOf(entry("a", today, 600, "transport"), entry("b", today, 600, "transport"), entry("c", today, 600, "transport", "income"))
        val clues = LabRules.detect(entries, YearMonth.from(today))
        assertEquals(1, clues.size)
        assertEquals(setOf("a", "b"), clues.single().entryIds.toSet())
        assertEquals("duplicate", clues.single().kind)
    }
    @Test fun categoryChangeNeedsTwoHistoricalMonthsAndRealIncrease() {
        val entries = listOf(entry("a", today.minusMonths(1), 5000), entry("b", today.minusMonths(2), 5000), entry("c", today, 15000))
        val clue = LabRules.detect(entries, YearMonth.from(today)).single { it.kind == "change" }
        assertEquals(5000L, clue.referenceCents)
        assertEquals(15000L, clue.amountCents)
        assertEquals(listOf("c"), clue.entryIds)
        assertTrue(LabRules.detect(entries.filter { it.id != "b" }, YearMonth.from(today)).none { it.kind == "change" })
    }
    @Test fun futureAndIncomeEntriesDoNotCreateExpenseChangeClues() {
        val entries = listOf(entry("a", today.minusMonths(1), 1000), entry("b", today.minusMonths(2), 1000), entry("c", today.plusMonths(1), 50000), entry("d", today, 50000, type = "income"))
        assertTrue(LabRules.detect(entries, YearMonth.from(today)).isEmpty())
    }
    @Test fun detectiveThresholdUsesExactMeanInsteadOfRoundingDownOneCent() {
        val entries = listOf(entry("a", today.minusMonths(1), 5000), entry("b", today.minusMonths(2), 5001), entry("c", today, 10000))
        assertTrue(LabRules.detect(entries, YearMonth.from(today)).none { it.kind == "change" })
    }
    @Test fun weeklyDigestSchedulesNextMondayEvenAfterWeeklyTime() {
        val zone = ZoneId.of("Asia/Shanghai")
        val before = today.atTime(18, 0).atZone(zone).toInstant().toEpochMilli()
        val at = today.atTime(19, 0).atZone(zone).toInstant().toEpochMilli()
        assertEquals(at, LabRules.nextDigest(before, zone))
        assertEquals(today.plusWeeks(1).atTime(19, 0).atZone(zone).toInstant().toEpochMilli(), LabRules.nextDigest(at, zone))
    }
    @Test fun weeklyCardUsesOnlyAnsweredUserSelectedEchoes() {
        val echoes = listOf(
            LabEcho("a", "personal", "a", "电影", 3500, today.toString(), 0, 0, "willing", "值得", 100),
            LabEcho("b", "personal", "b", "购物", 7900, today.toString(), 0, 0, "unwilling", "闲置", 100),
            LabEcho("c", "personal", "c", "午餐", 1200, today.toString(), 0, 0)
        )
        val card = LabRules.echoSummary(echoes, 0)
        assertEquals(2, card.answered)
        assertEquals(1, card.willing)
        assertEquals(1, card.unwilling)
        assertEquals(3500L, card.willingCents)
    }
    @Test fun starPositionsAreDeterministicAndInsideVisibleCanvas() {
        val first = LabRules.starPosition("memory-a", 0, 8)
        assertEquals(first, LabRules.starPosition("memory-a", 0, 8))
        assertTrue(first.first in .1f.. .9f && first.second in .1f.. .9f)
        assertNotEquals(first, LabRules.starPosition("memory-b", 1, 8))
    }
    @Test fun sequentialDemoEventsDoNotCollapseOntoOneVerticalLine() {
        val xs = (0..7).map { LabRules.starPosition("demo-memory-$it", it, 8).first }
        assertTrue(xs.max() - xs.min() > .25f)
    }
}
