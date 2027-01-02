package app.truefind.android

import org.junit.Assert.assertEquals
import org.junit.Test

class HeatPaceTest {
    @Test fun aHotPhoneDrawsTheMovingThingsLessOften() {
        assertEquals(1, Heat.every(60f, false))
        assertEquals(2, Heat.every(60f, true))
        assertEquals(2, Heat.every(90f, false))
        assertEquals(3, Heat.every(90f, true))
        assertEquals(3, Heat.every(120f, false))
        assertEquals(4, Heat.every(120f, true))
    }
}
