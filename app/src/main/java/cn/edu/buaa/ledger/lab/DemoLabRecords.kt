package cn.edu.buaa.ledger.lab

import cn.edu.buaa.ledger.data.campusCategories
import java.time.LocalDate
import java.time.YearMonth

internal data class DemoLabRecords(
    val scenarios: List<LabScenario>,
    val memories: List<LabMemory>,
    val echoes: List<LabEcho>
) {
    companion object {
        fun from(entries: List<LabEntry>, today: LocalDate, now: Long): DemoLabRecords {
            val eligible = entries.filter { it.date <= today }
                .sortedWith(compareByDescending<LabEntry> { it.date }.thenBy { it.id })
            val expenses = eligible.filter { it.type == "expense" }
            val categoryNames = campusCategories.associate { it.code to it.name }
            val memories = eligible.groupBy { YearMonth.from(it.date) }.values.flatMap { monthEntries ->
                monthEntries.groupBy { it.category }.values.sortedByDescending { it.size }.take(4).map { group ->
                    val newest = group.first()
                    LabMemory(dataset = LAB_PERSONAL, date = newest.date.toString(), category = newest.category,
                        title = "${newest.date.monthValue} 月${categoryNames.getValue(newest.category)}账目",
                        entryIds = group.joinToString("|") { it.id })
                }
            }
            val scenarios = expenses.groupBy { YearMonth.from(it.date) }.map { (month, rows) ->
                val category = rows.groupBy { it.category }.maxBy { (_, group) -> group.sumOf { it.amountCents } }.key
                LabScenario(dataset = LAB_PERSONAL, month = month.toString(), category = category,
                    title = "$month 支出对比", aFrequency = 0, aDeltaCents = 0,
                    bFrequency = 0, bDeltaCents = 0, note = "基准来自导入账目，可自行设置两种假设。")
            }
            val echoes = expenses.groupBy { it.category }.values.map { it.first() }.map { entry ->
                LabEcho(dataset = LAB_PERSONAL, entryId = entry.id, title = entry.note.ifBlank { categoryNames.getValue(entry.category) },
                    amountCents = entry.amountCents, date = entry.date.toString(), requestedAt = now, dueAt = now)
            }
            return DemoLabRecords(scenarios, memories, echoes)
        }
    }
}
