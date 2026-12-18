package app.truefind.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class HomeProfileGeometryTest {
    @Test fun threeCardsKeepTheApprovedLargerPreviewProportions() {
        for (screen in listOf(320, 360, 390, 412, 480)) {
            val zoom = screen / 390f
            val inset = (TK.HOME_PROFILE_INSET * zoom).roundToInt()
            val gap = (TK.HOME_PROFILE_GAP * zoom).roundToInt()
            val row = screen - 2 * inset - 2 * gap
            val card = row / 3
            val height = (TK.HOME_PROFILE_HEIGHT * zoom).roundToInt()
            assertTrue(row - 3 * card in 0..2)
            assertEquals(112f / 360f, card.toFloat() / screen, .007f)
            assertEquals(163f / 112f, height.toFloat() / card, .035f)
        }
    }
}
