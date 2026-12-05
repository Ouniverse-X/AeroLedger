package cn.edu.buaa.ledger

import cn.edu.buaa.ledger.data.toEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.charset.StandardCharsets

class DemoLedgerCsvImportTest {
    @Test fun bundledSamplePassesCsvDecodeAndImportMapping() {
        val file = listOf(
            File("src/main/assets/demo-ledger.csv"),
            File("app/src/main/assets/demo-ledger.csv")
        ).firstOrNull { it.isFile } ?: error("demo-ledger.csv was not found")
        val rows = CsvCodec.parse(file.readText(StandardCharsets.UTF_8))

        assertEquals(CsvCodec.TIMED_HEADER, rows.first())
        val entries = rows.drop(1).map(CsvCodec::decodeRow)
        assertEquals(352, entries.size)
        entries.forEach(LedgerRules::validate)

        val mapped = entries.map { it.toEntity("csv", "test sample") }
        assertEquals(setOf("food", "shopping"), mapped.map { it.categoryCode }.toSet())
        assertTrue(mapped.all { it.transactionTime.isNotBlank() && it.transactionZone == "Asia/Shanghai" })
    }
}
