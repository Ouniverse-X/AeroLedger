package cn.edu.buaa.ledger.capture

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class PaymentParserTest {
    private val now = 1_800_000_000_000L
    private fun input(text: String, pkg: String = "com.tencent.mm", source: String = "accessibility") =
        PaymentInput(pkg, source, "event-1", text, now)
    private fun parse(text: String) = PaymentParser.parse(input(text))

    @Test fun paymentAmountMerchantAndFood() {
        val result = requireNotNull(parse("支付成功\n付款金额：32.00元\n商户：麦当劳"))
        assertEquals(3200L, result.amountCents)
        assertEquals("麦当劳", result.merchant)
        assertEquals("expense", result.type)
        assertEquals("food", result.category)
    }
    @Test fun alipayIncome() {
        val result = requireNotNull(PaymentParser.parse(input("收款成功\n到账金额：￥100.50", "com.eg.android.AlipayGphone")))
        assertEquals("income", result.type)
        assertEquals(10050L, result.amountCents)
    }
    @Test fun refundRequiresReview() {
        val result = requireNotNull(parse("退款成功\n退款金额：12.50元"))
        assertEquals("refund", result.kind)
        assertEquals("income", result.type)
        assertTrue(result.warnings.contains("原支出"))
    }
    @Test fun refundDoesNotUseOriginalSaleIdForDedup() {
        assertEquals("", parse("退款成功\n退款金额：12元\n交易单号：1234567890123456")?.tradeId)
        assertEquals("1234567890123456", parse("退款成功\n退款金额：12元\n退款单号：1234567890123456")?.tradeId)
    }
    @Test fun transferRequiresReview() {
        val result = requireNotNull(parse("收款成功\n转账金额：10.00元"))
        assertEquals("transfer", result.kind)
    }
    @Test fun ordinaryWechatChatRejected() {
        assertNull(PaymentParser.parse(input("支付成功\n32.00元\n发送消息")))
    }
    @Test fun unsupportedPackageRejected() {
        assertNull(PaymentParser.parse(input("支付成功 32.00元", pkg = "com.example.chat")))
    }
    @Test fun marketingWithoutCompletionRejected() { assertNull(parse("优惠券32.00元，快来领取")) }
    @Test fun marketingMentioningSuccessIsRejectedWithoutPaymentEvidence() {
        assertNull(parse("支付成功，点击领取优惠券32.00元"))
    }
    @Test fun allFailedOrPendingStatesRejected() {
        listOf("支付失败", "待支付", "交易关闭", "交易失败", "已取消", "退款中", "等待对方收款", "转账中", "预计到账").forEach {
            assertNull(it, parse("$it\n付款金额：32.00元"))
        }
    }
    @Test fun successDoesNotOverrideFailure() { assertNull(parse("支付成功\n交易已取消\n32.00元")) }
    @Test fun ambiguousAmountsRejected() { assertNull(parse("支付成功\n12.00元\n18.00元")) }
    @Test fun repeatedSingleAmountAccepted() { assertEquals(1200L, parse("支付成功\n付款金额：12.00元\n实付款：12.00元")?.amountCents) }
    @Test fun discountAndBalanceNotAmounts() {
        assertEquals(1200L, parse("支付成功\n付款金额：12.00元\n优惠：2.00元\n余额：100.00元")?.amountCents)
    }
    @Test fun missingAmountRejected() { assertNull(parse("支付成功，感谢使用")) }
    @Test fun zeroNegativeAndTooLargeRejected() {
        assertNull(parse("支付成功\n付款金额：0元"))
        assertNull(parse("支付成功\n付款金额：-1元"))
        assertNull(parse("支付成功\n付款金额：1000000元"))
    }
    @Test fun foreignCurrencyRejected() { assertNull(parse("支付成功\nUSD 12.00\n12.00元")) }
    @Test fun oversizeTextRejected() { assertNull(parse("支付成功12.00元" + "a".repeat(12000))) }
    @Test fun explicitTimeAndTradeIdentifier() {
        val result = requireNotNull(parse("支付成功\n付款金额：12.00元\n交易单号：2026120500001234\n支付时间：2026-12-05 12:30:25"))
        assertEquals("2026120500001234", result.tradeId)
        assertTrue(result.exactTime)
        assertEquals(LocalDateTime.of(2026,12,5,12,30,25).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), result.occurredAt)
    }
    @Test fun transactionTimeAfterSeparateAccessibilityRowsWinsOverStatusClock() {
        val text = "21:35\n支付成功\n付款金额：17.98元\n支付时间\n账单详情\n2026年12月5日\n11:24:49"
        val result = requireNotNull(PaymentParser.parse(input(text, source = "accessibility")))
        assertTrue(result.exactTime)
        assertEquals(LocalDateTime.of(2026,12,5,11,24,49).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), result.occurredAt)
    }
    @Test fun chineseAndSlashDatesAreAcceptedAndInvalidDatesFallBack() {
        listOf("2026年12月5日12:30:25", "2026/12/5 12:30:25").forEach { time ->
            val result = requireNotNull(parse("支付成功\n12元\n支付时间：$time"))
            assertTrue(result.exactTime)
            assertEquals(LocalDateTime.of(2026,12,5,12,30,25).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), result.occurredAt)
        }
        assertFalse(requireNotNull(parse("支付成功\n12元\n支付时间：2026年2月30日12:30:25")).exactTime)
    }
    @Test fun missingTimeUsesCaptureWithWarning() {
        val result = requireNotNull(parse("支付成功\n12.00元"))
        assertFalse(result.exactTime)
        assertEquals(now, result.occurredAt)
        assertTrue(result.warnings.contains("交易时间"))
    }
    @Test fun thousandsSeparatorAccepted() { assertEquals(123456L, parse("支付成功\n付款金额：1,234.56元")?.amountCents) }
    @Test fun pageCompletionWithStandaloneAmount() {
        val result = PaymentParser.parse(input("支付成功\n32.00", source = "accessibility"))
        assertEquals(3200L, result?.amountCents)
    }
    @Test fun signedBillDetails() {
        assertEquals("expense", PaymentParser.parse(input("账单详情\n交易成功\n-32.00", source = "accessibility"))?.type)
        assertEquals("income", PaymentParser.parse(input("账单详情\n交易成功\n+32.00", source = "accessibility"))?.type)
    }
    @Test fun chatPageAndListRejected() {
        assertFalse(PaymentParser.possiblePage("com.tencent.mm", "支付成功32元\n发送消息"))
        assertFalse(PaymentParser.possiblePage("com.tencent.mm", "账单列表\n支付成功32元"))
        assertNull(parse("支付成功\n共2笔\n32.00元"))
    }
    @Test fun incomeExpenseConflictRejected() { assertNull(parse("支付成功\n收款成功\n32.00元")) }
    @Test fun paymentNotificationsAndBankPagesAreNotRead() {
        assertNull(PaymentParser.parse(input("消费人民币15.00元", pkg = "com.icbc", source = "notification")))
        assertFalse(PaymentParser.possiblePage("com.icbc", "支付成功\n15.00元"))
    }
    @Test fun notificationOnlyPaymentTextIsNotRead() {
        assertNull(PaymentParser.parse(input("您尾号1234的账户消费人民币15.00元，余额100.00元", pkg = "com.icbc", source = "notification")))
    }
    @Test fun conflictingSignedDirectionsAreRejected() {
        assertNull(PaymentParser.parse(input("交易成功\n+32.00\n-32.00", source = "accessibility")))
        assertNull(PaymentParser.parse(input("支付成功\n+32.00", source = "accessibility")))
    }
    @Test fun fingerprintsStableAndDistinct() {
        assertEquals(fingerprint("a"), fingerprint("a"))
        assertNotEquals(fingerprint("a"), fingerprint("b"))
    }

    private val wechatDetail = """
        全部账单
        淘宝平台商户
        -17.98
        当前状态
        支付成功
        支付时间
        2026年12月5日11:24:49
        商户简称
        淘宝平台商户
        收单机构
        支付机构（测试）
        支付方式
        零钱
        交易单号
        202612050000000000000000000001
        商户单号
        202612050000000000000000000002
        账单服务
        对订单有疑惑
    """.trimIndent()
    @Test fun existingWechatDetailFromReportedLayoutIsRecognized() {
        val result = requireNotNull(PaymentParser.parse(input(wechatDetail, source = "accessibility")))
        assertEquals(1798L, result.amountCents)
        assertEquals("淘宝平台商户", result.merchant)
        assertEquals("expense", result.type)
        assertEquals("shopping", result.category)
        assertTrue(result.exactTime)
        assertEquals(LocalDateTime.of(2026,12,5,11,24,49).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), result.occurredAt)
        assertEquals("202612050000000000000000000001", result.tradeId)
    }
    @Test fun alternateMinusAndLineLabelsWork() {
        listOf("−", "－", "–").forEach { minus ->
            assertEquals(1798L, PaymentParser.parse(input(wechatDetail.replace("-17.98", "${minus}17.98"), source = "accessibility"))?.amountCents)
        }
    }
    @Test fun unpaidPaymentScoreCardIsNeverACompletedBill() {
        val text = "微信支付\n拼多多\n「支付分先用后付」订单已生成\n下单时间\n12月5日01:40:51\n预计扣费金额\n25.88元\n预计扣费时间\n12月15日自动确认收货后扣款"
        assertFalse(PaymentParser.possiblePage("com.tencent.mm", text))
        assertNull(PaymentParser.parse(input(text, source = "accessibility")))
    }
    @Test fun visualRefreshNoiseDoesNotChangeBillIdentity() {
        val first = requireNotNull(PaymentParser.parse(input(wechatDetail, source = "accessibility")))
        val second = requireNotNull(PaymentParser.parse(input("12:26\n28%\n" + wechatDetail + "\n账单服务", source = "accessibility")))
        assertEquals(first.pageIdentity("com.tencent.mm"), second.pageIdentity("com.tencent.mm"))
        assertNotEquals(first.pageIdentity("com.tencent.mm"), first.copy(tradeId = "202612050000000000000000000003").pageIdentity("com.tencent.mm"))
    }

    @Test fun merchantOrderNumberIsNotAMerchantField() {
        val result = requireNotNull(PaymentParser.parse(input("支付成功\n-17.98\n商户单号\n202612050000000000000000000002", source = "accessibility")))
        assertEquals("", result.merchant)
    }
}
