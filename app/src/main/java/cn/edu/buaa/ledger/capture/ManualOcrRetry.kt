package cn.edu.buaa.ledger.capture

import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

internal sealed interface ManualOcrResult<out T> {
    data class Recognized<T>(val value: T) : ManualOcrResult<T>
    data object Stopped : ManualOcrResult<Nothing>
    data object TimedOut : ManualOcrResult<Nothing>
}

internal suspend fun <T : Any> retryManualOcr(
    timeoutMillis: Long = 5_000L,
    retryIntervalMillis: Long = 450L,
    canContinue: () -> Boolean,
    attempt: suspend () -> T?
): ManualOcrResult<T> = withTimeoutOrNull<ManualOcrResult<T>>(timeoutMillis) {
    while (canContinue()) {
        val value = attempt()
        if (!canContinue()) break
        if (value != null) return@withTimeoutOrNull ManualOcrResult.Recognized(value)
        delay(retryIntervalMillis)
    }
    ManualOcrResult.Stopped
} ?: ManualOcrResult.TimedOut
