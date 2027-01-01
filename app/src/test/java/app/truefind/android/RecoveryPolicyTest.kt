package app.truefind.android

import org.junit.Assert.*
import org.junit.Test

class RecoveryPolicyTest {
    @Test fun shortResumeAndBackgroundAreNotRestarts() {
        for (delay in listOf(506L, 1250L, 3499L)) assertFalse(RecoveryPolicy.restartDue(delay, delay, 2, true))
        assertFalse(RecoveryPolicy.restartDue(4200, 900, 2, false))
        assertFalse(RecoveryPolicy.restartDue(4200, 900, 1, true))
        assertFalse(RecoveryPolicy.restartDue(4200, 699, 2, true))
        assertTrue(RecoveryPolicy.restartDue(3500, 700, 2, true))
    }

    @Test fun signalGoneOnlyWhenDrawnByHandAgainAndAgain() {
        assertFalse(RecoveryPolicy.signalGone(listOf(1000L, 3000L)))
        assertTrue(RecoveryPolicy.signalGone(listOf(1000L, 3000L, 21_000L)))
        assertFalse(RecoveryPolicy.signalGone(listOf(1000L, 3000L, 21_001L)))
        assertTrue(RecoveryPolicy.signalGone(listOf(1000L, 90_000L, 92_000L, 95_000L)))
    }

    @Test fun refreshLinksBeforeTheyExpireAndBackOffOnlyMissingFiles() {
        var now = 0L
        val cache = PhotoLinkCache { now }
        cache.record("a", "ok", 200, now)
        cache.record("b", "", 404, now)
        cache.record("c", "", 503, now)
        assertNull(cache["c"])
        assertEquals("", cache["b"])
        now = 30_000L
        assertNull(cache["b"])
        assertEquals("ok", cache["a"])
        now = 3_300_000L
        assertNull(cache["a"])
        repeat(513) { cache.record(it.toString(), "link", 200, now) }
        assertNull(cache["0"])
        assertEquals("link", cache["512"])
        cache.clear()
        assertNull(cache["512"])
    }
}
