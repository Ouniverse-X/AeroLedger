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
        private val categoryNames = campusCategories.associate { it.code to it.name }
        private val genericWeChatLabels = setOf("商品", "商品消费", "消费", "支付", "付款", "收款", "转账", "扫码付款", "二维码收款", "微信支付", "商户消费", "购物")
        private val weChatTime = Regex("\\d{2}:\\d{2}(?::\\d{2})?")

        fun memoryTitle(entries: List<LabEntry>, category: String): String =
            entries.sortedByDescending { it.amountCents }.firstNotNullOfOrNull(::memorySubject)
                ?.take(16) ?: categoryNames.getValue(category)

        private fun memorySubject(entry: LabEntry): String? {
            val fields = entry.note.split(" · ").map(String::trim)
            if (fields.firstOrNull() != "微信" || !weChatTime.matches(fields.getOrNull(1).orEmpty())) {
                return entry.note.lineSequence().firstOrNull { it.isNotBlank() }?.trim()
            }
            val kind = fields.getOrNull(2).orEmpty()
            if (kind == "分分捐") return "分分捐"
            if (!kind.contains("商户") && kind != "扫二维码付款") return null
            return fields.drop(5).firstOrNull { it.isNotBlank() && it !in genericWeChatLabels && it != "/" }
                ?: fields.getOrNull(4)?.takeIf { it.isNotBlank() && it !in genericWeChatLabels && it != "/" }
        }

        fun from(entries: List<LabEntry>, today: LocalDate, now: Long): DemoLabRecords {
            val eligible = entries.filter { it.date <= today }
                .sortedWith(compareByDescending<LabEntry> { it.date }.thenBy { it.id })
            val expenses = eligible.filter { it.type == "expense" }
            val memories = eligible.groupBy { YearMonth.from(it.date) }.values.flatMap { monthEntries ->
                monthEntries.groupBy { it.category }.values.sortedByDescending { it.size }.take(4).map { group ->
                    val newest = group.first()
                    LabMemory(dataset = LAB_PERSONAL, date = newest.date.toString(), category = newest.category,
                        title = memoryTitle(group, newest.category),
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
