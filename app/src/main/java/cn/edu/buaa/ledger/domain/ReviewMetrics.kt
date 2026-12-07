package cn.edu.buaa.ledger.domain

import cn.edu.buaa.ledger.data.TransactionEntity
import java.time.LocalDate
import java.time.YearMonth

internal data class ReviewMemory(val title: String, val dateEpochDay: Long, val entryIds: Set<String>)
internal data class ReviewEcho(val entryId: String, val answer: String, val answeredEpochDay: Long)
internal data class ReviewCategory(val code: String, val cents: Long, val count: Int)
internal data class ReviewBudget(val configuredMonths: Int, val limitCents: Long, val expenseCents: Long) {
    val remainingCents get() = limitCents - expenseCents
}

internal data class ReviewMetrics(
    val annual: Boolean,
    val start: LocalDate,
    val through: LocalDate?,
    val totals: Totals,
    val activeDays: Int,
    val incomeCount: Int,
    val expenseCount: Int,
    val categories: List<ReviewCategory>,
    val largestExpense: TransactionEntity?,
    val peakExpenseMonth: Pair<YearMonth, Long>?,
    val budget: ReviewBudget?,
    val weekdayCounts: List<Int>,
    val timeCounts: List<Int>,
    val unknownTimeCount: Int,
    val memories: List<ReviewMemory>,
    val echoes: List<ReviewEcho>
)

internal data class ReviewDraft(val statistics: String, val suggestion: String?) {
    val body: String
        get() = if (suggestion == null) statistics else "$statistics\n\n预算调整建议\n$suggestion"
}

internal fun reviewDraftFor(metrics: ReviewMetrics): ReviewDraft {
    val through = metrics.through ?: return ReviewDraft("所选期间尚未开始", null)
    val dateRange = "${metrics.start} 至 $through"
    val totals = metrics.totals
    if (totals.count == 0) return ReviewDraft("$dateRange\n暂无账目", null)

    val budget = metrics.budget
    val statistics = buildString {
        appendLine(dateRange)
        appendLine("共 ${totals.count} 笔 ${metrics.activeDays} 天有记录")
        append("收入 ¥${totals.income.money()} 支出 ¥${totals.expense.money()} 结余 ¥${totals.balance.money()}")
        if (budget != null) {
            append("\n预算覆盖 ${budget.configuredMonths} 个月 额度 ¥${budget.limitCents.money()}")
            append(" 这些月份已支出 ¥${budget.expenseCents.money()}")
        }
    }
    val suggestion = when {
        metrics.expenseCount == 0 -> null
        budget == null && metrics.annual ->
            "本次回顾的年度累计支出 ¥${totals.expense.money()}\n可逐月查看支出 按经常性开支设置月度预算 并为未入账开支预留额度"
        budget == null ->
            "可用本期已记支出 ¥${totals.expense.money()} 作为设置月度预算的参考 并为未入账的开支留出额度"
        budget.remainingCents < 0 ->
            "已超出预算 ¥${(-budget.remainingCents).money()}\n先核对一次性支出 再按经常性开支调整下期月度预算"
        budget.remainingCents == 0L ->
            "已用完预算\n设置下期月度预算时 可核对经常性开支并预留额度"
        else ->
            "预算还剩 ¥${budget.remainingCents.money()}\n可先为未入账的开支留出额度 再决定是否调整下期月度预算"
    }
    return ReviewDraft(statistics, suggestion)
}

private val transactionTimePattern = Regex("(?:[01][0-9]|2[0-3]):[0-5][0-9]")

internal fun reviewMetrics(
    period: YearMonth,
    annual: Boolean,
    data: LedgerData,
    today: LocalDate,
    memories: List<ReviewMemory> = emptyList(),
    echoes: List<ReviewEcho> = emptyList()
): ReviewMetrics {
    val firstMonth = if (annual) period.withMonth(1) else period
    val lastMonth = if (annual) period.withMonth(12) else period
    val start = firstMonth.atDay(1)
    val through = minOf(lastMonth.atEndOfMonth(), today).takeIf { it >= start }
    val dates = start.toEpochDay()..minOf(lastMonth.atEndOfMonth(), today).toEpochDay()
    val entries = data.entries.filter { it.dateEpochDay in dates }
    val expenses = entries.filter { it.type == "expense" }
    val expenseByMonth = expenses.groupBy { YearMonth.from(LocalDate.ofEpochDay(it.dateEpochDay)) }
        .mapValues { (_, rows) -> rows.sumOf { it.amountCents } }

    val weekdayCounts = MutableList(7) { 0 }
    val timeCounts = MutableList(8) { 0 }
    for (entry in entries) {
        val weekdayIndex = LocalDate.ofEpochDay(entry.dateEpochDay).dayOfWeek.value - 1
        weekdayCounts[weekdayIndex]++
        if (transactionTimePattern.matches(entry.transactionTime)) {
            val hour = entry.transactionTime.substring(0, 2).toInt()
            timeCounts[hour / 3]++
        }
    }

    val budgetMonths = through?.let { lastDate ->
        generateSequence(firstMonth) { month ->
            month.takeIf { it < YearMonth.from(lastDate) }?.plusMonths(1)
        }.associateWith(data::budget).filterValues { it > 0L }
    }.orEmpty()
    val budget = budgetMonths.takeIf { it.isNotEmpty() }?.let { months ->
        ReviewBudget(months.size, months.values.sum(), months.keys.sumOf { expenseByMonth[it] ?: 0L })
    }
    val entryIds = entries.mapTo(mutableSetOf()) { it.id }
    val expenseIds = expenses.mapTo(mutableSetOf()) { it.id }
    val linkedMemories = memories.filter { it.dateEpochDay in dates }
        .sortedByDescending { it.dateEpochDay }
        .map { it.copy(entryIds = it.entryIds intersect entryIds) }
    val linkedEchoes = echoes.filter {
        it.entryId in expenseIds && it.answeredEpochDay <= today.toEpochDay() && it.answer.isNotBlank()
    }.sortedByDescending { it.answeredEpochDay }.distinctBy { it.entryId }

    return ReviewMetrics(
        annual = annual,
        start = start,
        through = through,
        totals = entries.totals(),
        activeDays = entries.distinctBy { it.dateEpochDay }.size,
        incomeCount = entries.count { it.type == "income" },
        expenseCount = expenses.size,
        categories = expenses.groupBy { it.categoryCode }.map { (code, rows) ->
            ReviewCategory(code, rows.sumOf { it.amountCents }, rows.size)
        }.sortedWith(compareByDescending<ReviewCategory> { it.cents }.thenBy { it.code }),
        largestExpense = expenses.minWithOrNull(
            compareByDescending<TransactionEntity> { it.amountCents }.thenBy { it.dateEpochDay }.thenBy { it.id }
        ),
        peakExpenseMonth = expenseByMonth.entries.minWithOrNull(
            compareByDescending<Map.Entry<YearMonth, Long>> { it.value }.thenBy { it.key }
        )?.toPair(),
        budget = budget,
        weekdayCounts = weekdayCounts,
        timeCounts = timeCounts,
        unknownTimeCount = entries.size - timeCounts.sum(),
        memories = linkedMemories,
        echoes = linkedEchoes
    )
}
