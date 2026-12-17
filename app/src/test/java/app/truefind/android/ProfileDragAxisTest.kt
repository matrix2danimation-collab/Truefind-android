package app.truefind.android

import org.junit.Assert.assertEquals
import org.junit.Test

class ProfileDragAxisTest {
    @Test fun smallJitterPreservesTap() {
        assertEquals(ProfileDragAxis.PENDING, ProfileDragAxis.PENDING.update(4f, -5f, 8f))
    }
    @Test fun swipeUpOrDownOnProfileBelongsToPage() {
        for (dy in listOf(-28f, 28f)) {
            assertEquals(ProfileDragAxis.VERTICAL, ProfileDragAxis.PENDING.update(12f, dy, 8f))
        }
    }
    @Test fun deliberateSidewaysSwipeBelongsToRow() {
        for (dx in listOf(-28f, 28f)) {
            assertEquals(ProfileDragAxis.HORIZONTAL, ProfileDragAxis.PENDING.update(dx, 5f, 8f))
        }
    }
    @Test fun diagonalTiePrefersPageAndLocksDirection() {
        assertEquals(ProfileDragAxis.VERTICAL, ProfileDragAxis.PENDING.update(15f, 15f, 8f))
        assertEquals(ProfileDragAxis.VERTICAL, ProfileDragAxis.VERTICAL.update(60f, 10f, 8f))
        assertEquals(ProfileDragAxis.HORIZONTAL, ProfileDragAxis.HORIZONTAL.update(10f, 60f, 8f))
    }
}
