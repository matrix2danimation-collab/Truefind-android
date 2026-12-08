package app.truefind.android

import org.junit.Assert.assertEquals
import org.junit.Test

/** Weekly Top Creators shows the week's earnings at ₹2 a minute (owner, 8 Dec 2026), Indian digit grouping */
class TopRankMoneyTest {
    @Test fun rupeesFromMinutes() {
        assertEquals("₹3,720", TopRank.moneyText(1860))     // 31 h
        assertEquals("₹3,440", TopRank.moneyText(1720))     // 28 h 40 min
        assertEquals("₹192", TopRank.moneyText(96))         // 1 h 36 min
        assertEquals("₹0", TopRank.moneyText(0))
        assertEquals("₹0", TopRank.moneyText(-5))
    }
    @Test fun indianGrouping() {
        assertEquals("999", TopRank.indian(999))
        assertEquals("1,000", TopRank.indian(1000))
        assertEquals("1,23,456", TopRank.indian(123456))
        assertEquals("1,23,45,678", TopRank.indian(12345678))
    }
}
