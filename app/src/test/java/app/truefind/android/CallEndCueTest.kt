package app.truefind.android

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallEndCueTest {
    @Test fun terminalUpdatesPlayOnceOnEachPhone() {
        repeat(2) { // Both caller and recipient use the same policy.
            val cue = CallEndCue()
            assertTrue(cue.take(true, "active", "settling", true))
            assertFalse(cue.take(true, "settling", "ended", true))
            assertFalse(cue.take(true, "active", "", true, explicitExit = true))
        }
    }

    @Test fun intentionalCancellationCanLeaveBeforeAResponse() {
        val cue = CallEndCue()
        assertTrue(cue.take(true, "ringing", "", false, explicitExit = true))
        assertFalse(cue.take(true, "ringing", "ended", false))
    }

    @Test fun noCueForErrorsPracticeRandomOrStaleUnconnectedCalls() {
        val cue = CallEndCue()
        assertFalse(cue.take(true, "active", "reconnecting", true))
        assertFalse(cue.take(true, "ringing", "missed", false))
        assertFalse(cue.take(true, "ringing", "declined", false))
        assertFalse(cue.take(true, "", "ended", false))
        assertFalse(cue.take(false, "active", "ended", true))
        assertFalse(cue.take(false, "active", "", true, explicitExit = true))
        assertTrue(cue.take(true, "active", "ended", true))
    }
}
