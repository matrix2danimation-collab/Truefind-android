package app.truefind.android

import app.truefind.android.SessionCheckEpoch.Decision
import org.junit.Assert.assertEquals
import org.junit.Test

class SessionCheckEpochTest {
    @Test fun delayedFailureAndUnauthorizedCannotOverwriteNewerRecovery() {
        val checks = SessionCheckEpoch()
        val old = checks.begin()
        val recovered = checks.begin()

        assertEquals(Decision.ACCEPT, checks.evaluate(recovered, "fixture-a", "fixture-a"))
        // Either failure or a 401 on the previous check is ignored after a fresh success.
        assertEquals(Decision.IGNORE, checks.evaluate(old, "fixture-a", "fixture-a"))
    }

    @Test fun queuedRetryIsInertAfterManualRetryButNewestRetriesCanFinish() {
        val checks = SessionCheckEpoch()
        val old = checks.begin()
        val manual = checks.begin()
        repeat(4) {
            assertEquals(Decision.IGNORE, checks.evaluate(old, "fixture-a", "fixture-a"))
            assertEquals(Decision.ACCEPT, checks.evaluate(manual, "fixture-a", "fixture-a"))
        }
    }

    @Test fun tokenRotationRechecksOnlyTheCurrentOperationOnce() {
        val checks = SessionCheckEpoch()
        val older = checks.begin()
        val rotating = checks.begin()
        assertEquals(Decision.IGNORE, checks.evaluate(older, "fixture-a", "fixture-b"))
        assertEquals(Decision.RESTART, checks.evaluate(rotating, "fixture-a", "fixture-b"))

        val fresh = checks.begin()
        assertEquals(Decision.IGNORE, checks.evaluate(rotating, "fixture-a", "fixture-b"))
        repeat(4) { assertEquals(Decision.ACCEPT, checks.evaluate(fresh, "fixture-b", "fixture-b")) }
    }

    @Test fun signingOutAndAccountStopMakeDelayedRequestsInert() {
        val checks = SessionCheckEpoch()
        val old = checks.begin()
        assertEquals(Decision.IGNORE, checks.evaluate(old, "fixture-a", ""))
        checks.invalidate()
        assertEquals(Decision.IGNORE, checks.evaluate(old, "fixture-a", "fixture-b"))
        val latest = checks.begin()
        assertEquals(Decision.ACCEPT, checks.evaluate(latest, "fixture-b", "fixture-b"))
    }
}
