package cn.edu.buaa.ledger.capture

import cn.edu.buaa.ledger.LedgerRules
import cn.edu.buaa.ledger.domain.CampusParser
import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object PaymentApps {
    val names = linkedMapOf(
        "com.tencent.mm" to "微信", "com.eg.android.AlipayGphone" to "支付宝",
        "com.unionpay" to "云闪付", "com.icbc" to "工商银行", "com.chinamworld.main" to "建设银行",
        "cmb.pb" to "招商银行", "com.chinamworld.bocmbci" to "中国银行", "com.android.bankabc" to "农业银行"
    )
    val pagePackages = setOf("com.tencent.mm", "com.eg.android.AlipayGphone", "com.unionpay")
}

data class PaymentInput(
    val packageName: String, val source: String, val eventKey: String,
    val text: String, val capturedAt: Long,
    val sessionKey: String = "", val originPageHash: String = ""
)

data class ParsedPayment(
    val platform: String, val amountCents: Long, val type: String, val kind: String,
    val merchant: String, val occurredAt: Long, val exactTime: Boolean,
    val tradeId: String, val category: String, val warnings: String,
    val transactionDate: LocalDate? = null
)

fun fingerprint(text: String): String = MessageDigest.getInstance("SHA-256")
    .digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

/** Pure local rules. A success signal is required before extracting any monetary values. */
object PaymentParser {
    private val failed = Regex("支付失败|付款失败|扣款失败|交易失败|未付款|未支付|待付款|待支付|交易关闭|已取消|已撤销|退款中|退款申请|等待收款|待收款|等待对方|待领取|领取红包|待确认收款|转账中|处理中|预计到账|预计扣费|预计扣款|订单已生成")
    private val completed = Regex("支付成功|付款成功|交易成功|扣款成功|收款成功|到账成功|退款成功|退款完成|已退款|成功支付|成功付款|成功扣款|成功收款|成功到账|转账成功|转账完成|成功转账|已转账|提现成功|充值成功|还款成功|向你付款|向您付款|你有一笔.{0,30}支出|您有一笔.{0,30}支出|收入人民币|支出人民币|消费人民币|扣款人民币|入账人民币")
    private const val number = "([0-9]+(?:,[0-9]{3})*(?:\\.[0-9]{1,2})?)(?![0-9.,])"
    private val labelled = Regex("(?:实际支付|实付金额|实付款|支付金额|付款金额|收款金额|到账金额|退款金额|消费金额|交易金额|扣款金额|转账金额|入账金额|支出人民币|收入人民币|消费人民币|扣款人民币|入账人民币)[：:\\s]*[¥￥]?\\s*" + number)
    private val currency = Regex("(?<![−-])[¥￥]\\s*" + number + "|(?<![0-9.,+−-])" + number + "\\s*元")
    private val timeLabel = Regex("支付时间|付款时间|交易时间|收款时间|退款时间|到账时间|转账时间")
    private const val datePattern = "(20\\d{2})[ \\t]*[年/.-][ \\t]*(\\d{1,2})[ \\t]*[月/.-][ \\t]*(\\d{1,2})(?!\\d)[ \\t]*日?"
    private val fullDateTime = Regex("$datePattern\\s*((?:[01]?\\d|2[0-3])[ \\t]*[:：][ \\t]*[0-5]\\d(?:[ \\t]*[:：][ \\t]*[0-5]\\d)?)")
    private val transactionListHeader = Regex("服务消息|支付消息|消息列表|账单列表|交易记录列表|支付记录列表")
    private val englishLabels = listOf(
        "Payment\\s+successful" to "支付成功", "Payment\\s+received" to "收款成功",
        "Payment\\s+failed" to "支付失败", "Payment\\s+pending|Pending\\s+payment|Unpaid" to "待支付",
        "Payment\\s+cancelled|Payment\\s+canceled" to "已取消",
        "Refund\\s+successful" to "退款成功", "Refund\\s+pending" to "退款中",
        "Payment[ \\t\\n]+Time" to "支付时间", "Transaction[ \\t\\n]+Time" to "交易时间",
        "Payment[ \\t]+Amount" to "支付金额", "Transaction[ \\t]+Amount" to "交易金额",
        "Transaction[ \\t]+Order[ \\t]+No\\.?" to "交易单号",
        "Merchant(?=[：: \\t\\n]|$)(?![ \\t]+(?:Mini|Order))" to "商户"
    ).map { (regex, replacement) -> Regex("\\b(?:$regex)", RegexOption.IGNORE_CASE) to replacement }

    private fun normalize(text: String): String {
        val cleaned = text.replace('\u00a0', ' ').replace('－', '-').replace('–', '-').replace('\r', '\n')
        return englishLabels.fold(cleaned) { value, (label, replacement) -> label.replace(value, replacement) }.trim()
    }

    fun isTransactionListPage(text: String): Boolean {
        if (transactionListHeader.containsMatchIn(text)) return true
        if (Regex("账单详情|交易详情|支付详情").containsMatchIn(text)) return false
        return completed.findAll(text).take(2).count() > 1 &&
            Regex("查看详情|付款方式").findAll(text).take(2).count() > 1
    }

    fun possiblePage(packageName: String, text: String): Boolean {
        return packageName in PaymentApps.pagePackages && text.length <= 12000 && possiblePayment(normalize(text))
    }

    private fun possiblePayment(text: String): Boolean {
        if (failed.containsMatchIn(text)) return false
        if (Regex("聊天信息|发送消息|按住说话|通讯录").containsMatchIn(text) || isTransactionListPage(text)) return false
        return completed.containsMatchIn(text) ||
            (Regex("账单详情|交易详情|支付详情").containsMatchIn(text) && Regex("交易完成|已完成").containsMatchIn(text))
    }

    fun parse(input: PaymentInput): ParsedPayment? {
        if (input.packageName !in PaymentApps.pagePackages || input.source !in setOf("accessibility", "ocr")) return null
        return parseReceipt(input.text, input.capturedAt, PaymentApps.names.getValue(input.packageName),
            singleCapturedBill = input.source == "ocr")
    }

    internal fun parseReceipt(raw: String, capturedAt: Long, platform: String = "", singleCapturedBill: Boolean = true): ParsedPayment? {
        if (raw.length > 12000) return null
        val text = normalize(raw)
        if (failed.containsMatchIn(text) || Regex("共\\s*[2-9][0-9]*\\s*笔").containsMatchIn(text) || isTransactionListPage(text)) return null
        if (!possiblePayment(text)) return null
        if (Regex("USD|HKD|EUR|美元|港币|欧元|[€$]", RegexOption.IGNORE_CASE).containsMatchIn(text)) return null
        if (Regex("领取优惠券|限时福利|优惠券到账|点击领券").containsMatchIn(text) && !labelled.containsMatchIn(text)) return null
        val refund = Regex("退款成功|退款完成|已退款").containsMatchIn(text)
        val receiving = Regex("收款成功|到账成功|已收款|已到账|成功收款|成功到账|向你付款|向您付款|收入人民币|入账人民币").containsMatchIn(text)
        val transferSuccess = Regex("转账成功|转账完成|成功转账|已转账|提现成功|充值成功|还款成功").containsMatchIn(text)
        val expense = Regex("支付成功|付款成功|扣款成功|成功支付|成功付款|成功扣款|支出人民币|消费人民币|扣款人民币|一笔.{0,30}支出|向.{1,60}付款").containsMatchIn(text) || transferSuccess
        val signed = Regex("(?m)^\\s*([+−-])\\s*" + number + "\\s*(?:元)?\\s*$").findAll(text).toList()
        if (singleCapturedBill && signed.size > 1) return null
        val signs = signed.map { if (it.groupValues[1] == "+") "income" else "expense" }.distinct()
        if (signs.size > 1 || !refund && (receiving && "expense" in signs || expense && "income" in signs)) return null
        val incoming = refund || receiving || signed.any { it.groupValues[1] == "+" }
        if (!incoming && !expense && signed.none { it.groupValues[1] in listOf("-", "−") }) return null
        if (receiving && expense && !refund) return null
        // Ignore balance and discount fields when extracting the amount from a bill page.
        val safeLines = text.replace(Regex("(?:可用余额|账户余额|余额|剩余|手续费|原价|立减|优惠金额|优惠|红包抵扣)[：:\\s]*(?:人民币)?[¥￥]?\\s*[0-9]+(?:,[0-9]{3})*(?:\\.[0-9]{1,2})?\\s*元?"), " ")
            .lines().filterNot { Regex("^\\s*(?:优惠券|积分|推荐|广告|领取优惠)").containsMatchIn(it) }.joinToString("\n")
        fun cents(value: String) = runCatching { LedgerRules.parseMoney(value.replace(",", "")) }.getOrNull()
        var values = labelled.findAll(safeLines).mapNotNull { cents(it.groupValues[1]) }.distinct().toList()
        if (values.isEmpty()) values = currency.findAll(safeLines).mapNotNull { m -> cents(m.groupValues[1].ifEmpty { m.groupValues[2] }) }.distinct().toList()
        if (values.isEmpty()) values = signed.mapNotNull { cents(it.groupValues[2]) }.distinct()
        if (values.isEmpty()) values = Regex("(?m)^\\s*([0-9]+\\.[0-9]{2})\\s*$")
            .findAll(safeLines).mapNotNull { cents(it.groupValues[1]) }.distinct().toList()
        if (values.size != 1) return null
        val merchant = merchant(text)
        // A refund may refer to the original sale number; only a refund-specific ID is unique.
        val idLabel = if (refund) "退款单号|退款编号" else "交易单号|转账单号|交易号|订单编号|订单号"
        val tradeId = Regex("(?:$idLabel)[：:\\s]*([A-Za-z0-9_-]{8,64})(?![A-Za-z0-9_-])").find(text)?.groupValues?.get(1).orEmpty()
        val dateTimes = fullDateTime.findAll(text).toList()
        val labelledDateTimes = dateTimes.filter { match ->
            val preceding = text.substring(0, match.range.first)
            val label = timeLabel.findAll(preceding).lastOrNull() ?: return@filter false
            match.range.first - label.range.last - 1 <= 1200
        }
        val timeMatch = when {
            labelledDateTimes.size == 1 -> labelledDateTimes.single()
            labelledDateTimes.isEmpty() && dateTimes.size == 1 -> dateTimes.single()
            else -> null
        }
        val explicitTime = timeMatch?.let { match -> runCatching {
            val clock = match.groupValues[4].replace('：', ':').replace(Regex("\\s+"), "")
            val normalizedClock = if (clock.substringBefore(':').length == 1) "0$clock" else clock
            val time = java.time.LocalTime.parse(normalizedClock, DateTimeFormatter.ISO_LOCAL_TIME)
            LocalDateTime.of(java.time.LocalDate.of(match.groupValues[1].toInt(), match.groupValues[2].toInt(),
                match.groupValues[3].toInt()), time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }.getOrNull() }
        val date = explicitTime?.let { java.time.Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() }
            ?: Regex("(?:$timeLabel)[：: \\t]*(?:\\n[ \\t]*)?$datePattern").findAll(text).mapNotNull {
                runCatching { LocalDate.of(it.groupValues[1].toInt(), it.groupValues[2].toInt(), it.groupValues[3].toInt()) }.getOrNull()
            }.distinct().toList().singleOrNull()
        val paymentContext = Regex("支付成功|付款成功|扣款成功|二维码付款|扫码付款|扫码支付|向.{1,60}付款").containsMatchIn(text)
        val kind = when {
            refund -> "refund"
            !paymentContext && (transferSuccess || Regex("转账|提现|充值|还款|红包").containsMatchIn(text)) -> "transfer"
            else -> "payment"
        }
        val type = if (incoming) "income" else "expense"
        val classified = CampusParser.parse(merchant.take(100), java.time.LocalDate.now())
        val category = when {
            type == "income" -> if (classified.type == type) classified.category else "other_income"
            Regex("麦当劳|肯德基|汉堡|美团|饿了么|餐饮|食堂|咖啡|奶茶").containsMatchIn(merchant) -> "food"
            Regex("滴滴|公交|地铁|12306|铁路").containsMatchIn(merchant) -> "transport"
            Regex("淘宝|京东|拼多多|购物|商城|超市").containsMatchIn(merchant) -> "shopping"
            classified.type == type -> classified.category
            else -> "other"
        }
        val warnings = listOfNotNull(
            "自动识别结果，请核对金额、商户和收支方向。",
            if (merchant.isEmpty()) "商户未识别，请补充。" else null,
            if (explicitTime == null) "未识别到交易时间，请补充后保存。" else null,
            if (kind == "refund") "退款：请核对原支出，避免同时冲减支出并记为收入。" else null,
            if (kind == "transfer") "转账、红包、充值或还款：请判断是否为实际收支，账户间转移可忽略。" else null
        ).joinToString("\n")
        return ParsedPayment(platform, values.single(), type, kind, merchant, explicitTime ?: capturedAt,
            explicitTime != null, tradeId, category, warnings, date)
    }

    private fun merchant(text: String): String {
        val labelled = Regex("(?m)^[ \\t]*(?:商户全称|商户名称|商户简称|商户|商家|收款方|付款方|商品说明)(?=[：: \\t\\n])[：: \\t]*(?:\\n[ \\t]*)?([^\\n]{1,60})").find(text)?.groupValues?.get(1)
        val directed = Regex("向\\s*(.{1,50}?)\\s*(?:付款|支付)").find(text)?.groupValues?.get(1)
        val qrPayee = Regex("(?:扫码|扫描)?(?:二维码)?(?:付款|支付)[：:\\s—-]*(?:给|向)\\s*([^\\n,，。；;]{2,60})").find(text)?.groupValues?.get(1)
        return (labelled ?: directed ?: qrPayee).orEmpty().trim().take(60)
            .takeUnless { Regex("^(?:订单|单号|交易号|交易单号|商户单号)$|\\d{11,}|https?://|你$|您$").containsMatchIn(it) }.orEmpty()
    }
}
