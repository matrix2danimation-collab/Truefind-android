package app.truefind.android

import org.junit.Assert.assertEquals
import org.junit.Test

/** Money as it is written in the app: Indian grouping, and paise always in two figures (23 Dec 2026: "₹2,388.4"). */
class RupeeWordsTest {
    @Test fun paiseAreTwoFiguresOrNone() {
        assertEquals("2,388.40", wRupees(2388.4))
        assertEquals("163.40", wRupees(163.4))
        assertEquals("0.05", wRupees(0.05))
        assertEquals("-12.50", wRupees(-12.5))
        assertEquals("2,225", wRupees(2225.0))
        assertEquals("1,23,456", wRupees(123456.0))
        assertEquals("0", wRupees(0.0))
    }
}
