package cn.edu.buaa.ledger.capture

import cn.edu.buaa.ledger.recognition.OcrLine
import cn.edu.buaa.ledger.recognition.ReceiptLayout
import cn.edu.buaa.ledger.recognition.ReceiptParser
import org.junit.Assert.*
import org.junit.Test

class SharedReceiptParserTest {
    private fun lines(vararg rows: String) = rows.mapIndexed { index, row ->
        OcrLine(row, 0, index * 40, 280, index * 40 + 24)
    }

    private fun external(vararg rows: String, pkg: String = "com.tencent.mm"): ParsedPayment? {
        val text = ReceiptLayout().singlePaymentText(lines(*rows)) ?: return null
        return PaymentParser.parse(PaymentInput(pkg, "ocr", "test", text, 0L))
    }

    @Test fun bothEntrypointsReadTheSameEnglishPaymentFields() {
        val rows = arrayOf("All transactions", "−12.00", "Current Status Payment successful",
            "Payment 2026/12/6 19:56:41", "Time", "Merchant 示例商户", "Merchant Mini Program")
        val draft = ReceiptParser().singleDraft(lines(*rows))
        val payment = requireNotNull(external(*rows))
        assertEquals(1200L, payment.amountCents)
        assertEquals("12.00", draft.amount)
        assertEquals(payment.type, draft.type)
        assertEquals(payment.transactionDate.toString(), draft.date)
        assertEquals("示例商户", payment.merchant)
        assertEquals(payment.merchant, draft.note)
        assertEquals("19:56", draft.transactionTime)
    }

    @Test fun externalCanPreviewACompletedPaymentWithoutMerchantOrClock() {
        val payment = requireNotNull(external("-12.00", "Payment successful", "Payment Time 2026/12/6",
            pkg = "com.eg.android.AlipayGphone"))
        assertEquals("2026-12-06", payment.transactionDate.toString())
        assertFalse(payment.exactTime)
        assertEquals("", payment.merchant)
    }

    @Test fun externalRejectsPendingUnknownAndMultiplePayments() {
        assertNull(external("-12.00", "Payment pending"))
        assertNull(external("-12.00", "Transaction Details"))
        assertNull(external("-12.00", "Payment successful", "-12.00", "Payment successful"))
    }
}
