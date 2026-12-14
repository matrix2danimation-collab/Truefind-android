package app.truefind.android

import org.junit.Assert.*
import org.junit.Test

class HomeCardBindingTest {
    @Test fun bothRowsShareTimeAndYieldUntilTheFollowingFrame() {
        val budget = HomeCardBinding()
        assertTrue(budget.begin(0))
        assertFalse(budget.begin(3))
        assertFalse(budget.exhausted(3))
        assertTrue(budget.exhausted(4))
        budget.nextFrame()
        assertTrue(budget.begin(16))
        assertFalse(budget.exhausted(16))
    }

    @Test fun firstFrameAndFastFlingBindOnlyNearbySlots() {
        val window = HomeCardBinding()
        val ready = BooleanArray(20)
        fun next(x: Int) = window.next(ready, x, 300, 100)
        for (i in 0..3) { assertEquals(i, next(0)); ready[i] = true }
        assertEquals(-1, next(0))
        for (i in listOf(17, 18, 19, 16)) { assertEquals(i, next(1700)); ready[i] = true }
        assertEquals(-1, next(1700))
        assertEquals(8, ready.count { it })
        assertEquals(-1, next(-20))
        assertEquals(-1, next(2500))
        assertEquals(-1, window.next(BooleanArray(0), 0, 300, 100))
    }
}
