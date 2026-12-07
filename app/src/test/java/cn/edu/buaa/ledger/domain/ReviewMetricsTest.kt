package cn.edu.buaa.ledger.domain

import cn.edu.buaa.ledger.data.BudgetEntity
import cn.edu.buaa.ledger.data.TransactionEntity
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewMetricsTest {
    @Test
    fun currentMonthIncludesFirstDayAndTodayButExcludesAdjacentAndFutureEntries() {
        val data = LedgerData(entries = listOf(
            entry("before", "2026-11-30", 9_999),
            entry("start", "2026-12-01", 1_350, category = "food"),
            entry("sameDay", "2026-12-01", 1_200, category = "food"),
            entry("largest", "2026-12-06", 2_400, category = "study"),
            entry("income", "2026-12-07", 8_000, type = "income", category = "allowance"),
            entry("future", "2026-12-08", 8_888)
        ), budgets = listOf(BudgetEntity("2026-12", 6_000)))

        val metrics = reviewMetrics(YearMonth.of(2026, 12), false, data, LocalDate.of(2026, 12, 7))

        assertEquals(LocalDate.of(2026, 12, 1), metrics.start)
        assertEquals(LocalDate.of(2026, 12, 7), metrics.through)
        assertEquals(3, metrics.activeDays)
        assertEquals(Totals(expense = 4_950, income = 8_000, count = 4), metrics.totals)
        assertEquals(3_050L, metrics.totals.balance)
        assertEquals("food", metrics.categories.first().code)
        assertEquals(2_550L, metrics.categories.first().cents)
        assertEquals("largest", metrics.largestExpense?.id)
        assertEquals(ReviewBudget(1, 6_000, 4_950), metrics.budget)
        assertEquals(listOf(1, 2, 0, 0, 0, 0, 1), metrics.weekdayCounts)
    }

    @Test
    fun threeHourBinsUseExplicitValidTransactionTimesIncludingMidnightAndIncome() {
        val data = LedgerData(entries = listOf(
            entry("midnight", "2026-12-01", 100, time = "00:00"),
            entry("beforeBoundary", "2026-12-02", 100, time = "02:59"),
            entry("onBoundary", "2026-12-03", 100, type = "income", time = "03:00"),
            entry("late", "2026-12-04", 100, time = "23:59"),
            entry("untimed", "2026-12-05", 100),
            entry("malformed", "2026-12-06", 100, time = "24:00")
        ))

        val metrics = reviewMetrics(YearMonth.of(2026, 12), false, data, LocalDate.of(2026, 12, 7))

        assertEquals(listOf(2, 1, 0, 0, 0, 0, 0, 1), metrics.timeCounts)
        assertEquals(2, metrics.unknownTimeCount)
        assertEquals(6, metrics.weekdayCounts.sum())
    }

    @Test
    fun annualReviewClipsAtTodayAndComparesBudgetOnlyAgainstConfiguredMonths() {
        val data = LedgerData(entries = listOf(
            entry("lastYear", "2025-12-31", 999_999),
            entry("start", "2026-01-01", 100),
            entry("peak", "2026-02-26", 777),
            entry("sameMonth", "2026-02-28", 111),
            entry("income", "2026-03-01", 8_000, type = "income"),
            entry("today", "2026-03-05", 222),
            entry("tomorrow", "2026-03-06", 9_000),
            entry("futureMonth", "2026-04-01", 9_000)
        ), budgets = listOf(
            BudgetEntity("2025-12", 99_999),
            BudgetEntity("2026-01", 1_000),
            BudgetEntity("2026-03", 500),
            BudgetEntity("2026-04", 99_999)
        ))

        val metrics = reviewMetrics(YearMonth.of(2026, 7), true, data, LocalDate.of(2026, 3, 5))

        assertEquals(LocalDate.of(2026, 1, 1), metrics.start)
        assertEquals(LocalDate.of(2026, 3, 5), metrics.through)
        assertEquals(Totals(expense = 1_210, income = 8_000, count = 5), metrics.totals)
        assertEquals(YearMonth.of(2026, 2) to 888L, metrics.peakExpenseMonth)
        assertEquals(ReviewBudget(2, 1_500, 322), metrics.budget)
    }

    @Test
    fun historicalAnnualReviewEndsOnDecember31AndJanuary1BelongsToFollowingYear() {
        val data = LedgerData(entries = listOf(
            entry("end", "2025-12-31", 123),
            entry("nextYear", "2026-01-01", 456)
        ))

        val metrics = reviewMetrics(YearMonth.of(2025, 2), true, data, LocalDate.of(2026, 12, 7))

        assertEquals(LocalDate.of(2025, 12, 31), metrics.through)
        assertEquals(123L, metrics.totals.expense)
        assertEquals(1, metrics.activeDays)
    }

    @Test
    fun futureReviewHasNoDateThroughOrBudgetEvenWithFutureRecords() {
        val data = LedgerData(
            entries = listOf(entry("planned", "2027-01-01", 200)),
            budgets = listOf(BudgetEntity("2027-01", 1_000))
        )

        val metrics = reviewMetrics(YearMonth.of(2027, 1), false, data, LocalDate.of(2026, 12, 7))

        assertNull(metrics.through)
        assertEquals(Totals(0, 0, 0), metrics.totals)
        assertNull(metrics.budget)
        assertNull(metrics.largestExpense)
        assertNull(metrics.peakExpenseMonth)
    }

    @Test
    fun incomeOnlyReviewHasNoExpenseCategoriesOrLargestExpense() {
        val data = LedgerData(entries = listOf(entry("stipend", "2026-12-05", 10_000, type = "income")))

        val metrics = reviewMetrics(YearMonth.of(2026, 12), false, data, LocalDate.of(2026, 12, 7))

        assertEquals(Totals(expense = 0, income = 10_000, count = 1), metrics.totals)
        assertEquals(emptyList<ReviewCategory>(), metrics.categories)
        assertNull(metrics.largestExpense)
    }

    @Test
    fun memoryAndEchoEvidenceUseOnlyPeriodLinksAndExistingAnsweredExpenses() {
        val data = LedgerData(entries = listOf(
            entry("prior", "2026-11-30", 300),
            entry("lunch", "2026-12-03", 550),
            entry("stipend", "2026-12-03", 2_000, type = "income")
        ))
        val memories = listOf(
            ReviewMemory("小聚", day("2026-12-03"), setOf("prior", "lunch", "missing")),
            ReviewMemory("旧事", day("2026-11-29"), setOf("prior")),
            ReviewMemory("计划", day("2026-12-08"), setOf("lunch"))
        )
        val echoes = listOf(
            ReviewEcho("lunch", "愿意", day("2026-12-06")),
            ReviewEcho("prior", "一般", day("2026-12-06")),
            ReviewEcho("stipend", "愿意", day("2026-12-06")),
            ReviewEcho("lunch", "一般", day("2026-12-08")),
            ReviewEcho("missing", "愿意", day("2026-12-06"))
        )

        val metrics = reviewMetrics(YearMonth.of(2026, 12), false, data, LocalDate.of(2026, 12, 7), memories, echoes)

        assertEquals(listOf("小聚"), metrics.memories.map { it.title })
        assertEquals(setOf("lunch"), metrics.memories.single().entryIds)
        assertEquals(listOf(echoes.first()), metrics.echoes)
    }

    @Test
    fun reviewDraftIncludesActualDateRangeTotalsAndOverBudgetAmount() {
        val month = YearMonth.of(2026, 12)
        val data = LedgerData(
            entries = listOf(
                entry("meal", "2026-12-03", 5_500),
                entry("stipend", "2026-12-03", 8_000, type = "income"),
                entry("later", "2026-12-08", 5_000)
            ),
            budgets = listOf(BudgetEntity("2026-12", 4_000))
        )

        val draft = reviewDraftFor(reviewMetrics(month, false, data, LocalDate.of(2026, 12, 7)))

        assertTrue(draft.statistics.contains("2026-12-01 至 2026-12-07"))
        assertTrue(draft.statistics.contains("2 笔"))
        assertTrue(draft.statistics.contains("收入 ¥80.00"))
        assertTrue(draft.statistics.contains("支出 ¥55.00"))
        assertTrue(draft.statistics.contains("结余 ¥25.00"))
        assertTrue(draft.suggestion.orEmpty().contains("超出预算 ¥15.00"))
        assertTrue(draft.body.contains(draft.suggestion.orEmpty()))
    }

    @Test
    fun reviewDraftOffersRecordedExpensesAsStartingPointWhenBudgetIsMissing() {
        val month = YearMonth.of(2026, 12)
        val data = LedgerData(entries = listOf(entry("meal", "2026-12-03", 1_820)))

        val draft = reviewDraftFor(reviewMetrics(month, false, data, LocalDate.of(2026, 12, 7)))

        assertTrue(draft.suggestion.orEmpty().contains("已记支出 ¥18.20"))
        assertTrue(draft.suggestion.orEmpty().contains("未入账"))
    }

    @Test
    fun annualDraftUsesMonthlySpendingNotAnnualTotalToGuideMonthlyBudget() {
        val month = YearMonth.of(2026, 12)
        val data = LedgerData(entries = listOf(
            entry("january", "2026-01-03", 1_820),
            entry("december", "2026-12-03", 3_500)
        ))

        val draft = reviewDraftFor(reviewMetrics(month, true, data, LocalDate.of(2026, 12, 7)))

        assertTrue(draft.statistics.contains("支出 ¥53.20"))
        assertTrue(draft.suggestion.orEmpty().contains("逐月查看支出"))
        assertTrue(draft.suggestion.orEmpty().contains("经常性开支"))
        assertTrue(draft.suggestion.orEmpty().contains("年度累计支出 ¥53.20"))
    }

    @Test
    fun reviewDraftDoesNotSuggestBudgetChangesWithoutRecordedExpenses() {
        val month = YearMonth.of(2026, 12)
        val today = LocalDate.of(2026, 12, 7)
        val data = LedgerData(budgets = listOf(BudgetEntity("2026-12", 4_000)))
        val incomeOnly = data.copy(entries = listOf(entry("stipend", "2026-12-03", 8_000, type = "income")))

        val emptyDraft = reviewDraftFor(reviewMetrics(month, false, data, today))
        val incomeDraft = reviewDraftFor(reviewMetrics(month, false, incomeOnly, today))

        assertNull(emptyDraft.suggestion)
        assertTrue(emptyDraft.statistics.contains("暂无账目"))
        assertNull(incomeDraft.suggestion)
        assertTrue(incomeDraft.statistics.contains("收入 ¥80.00"))
    }

    private fun entry(
        id: String,
        date: String,
        cents: Long,
        type: String = "expense",
        category: String = "food",
        time: String = ""
    ) = TransactionEntity(id, type, cents, day(date), category, "", transactionTime = time)

    private fun day(date: String): Long = LocalDate.parse(date).toEpochDay()
}
