package cn.edu.buaa.ledger.capture

import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class ManualOcrRetryTest {
    @Test fun retriesUntilTheFirstRecognizedBill() = runBlocking {
        var attempts = 0
        val result = retryManualOcr(timeoutMillis = 1_000, retryIntervalMillis = 1, canContinue = { true }) {
            if (++attempts == 3) "bill" else null
        }
        assertEquals(ManualOcrResult.Recognized("bill"), result)
        assertEquals(3, attempts)
    }

    @Test fun timesOutWhileWaitingForAnAttempt() = runBlocking {
        val result = retryManualOcr<String>(timeoutMillis = 100, canContinue = { true }) {
            awaitCancellation()
        }
        assertSame(ManualOcrResult.TimedOut, result)
    }

    @Test fun discardsAResultIfThePageChangedDuringRecognition() = runBlocking {
        var onOriginalPage = true
        val result = retryManualOcr(canContinue = { onOriginalPage }) {
            onOriginalPage = false
            "old page bill"
        }
        assertSame(ManualOcrResult.Stopped, result)
    }

    @Test fun neverStartsAnAttemptWhenTheSessionIsDisabled() = runBlocking {
        val result = retryManualOcr<String>(canContinue = { false }) {
            error("A disabled session must not take a screenshot")
        }
        assertSame(ManualOcrResult.Stopped, result)
    }
}
