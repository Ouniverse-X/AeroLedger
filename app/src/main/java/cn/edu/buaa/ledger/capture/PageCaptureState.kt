package cn.edu.buaa.ledger.capture

/** Connection, actual reads and recognition are separate facts, never inferred from a timer. */
enum class PageCapturePhase { DISCONNECTED, PAUSED, WAITING, READING, UNREADABLE, NOT_BILL, INCOMPLETE, OCR, SAVING, RECOGNIZED, DUPLICATE, ERROR }

data class PageCaptureStatus(
    val phase: PageCapturePhase = PageCapturePhase.DISCONNECTED,
    val message: String = "页面识别尚未连接",
    val packageName: String = "",
    val lastEventAt: Long = 0,
    val lastEventType: String = "",
    val lastPollAt: Long = 0,
    val lastPageChangeAt: Long = 0,
    val lastPageChangeSource: String = "",
    val lastReadAt: Long = 0,
    val characters: Int = 0
)

data class PageCaptureOutcome(val input: PaymentInput, val candidate: CaptureCandidate?, val created: Boolean)

/** Ignores visual refresh noise while retaining explicit transaction identifiers and times. */
fun ParsedPayment.pageIdentity(packageName: String): String = fingerprint(listOf(packageName, amountCents,
    type, kind, merchant, tradeId, if (exactTime) occurredAt else "").joinToString("|"))
