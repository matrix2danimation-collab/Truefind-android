package app.truefind.android

import org.junit.Assert.*
import org.junit.Test

class DanceTeamsTest {
    @Test fun captainsAndStableGuestPositions() {
        val a=(0..4).map { DanceTeams.position(0,it) }
        val b=(0..4).map { DanceTeams.position(1,it) }
        assertEquals(listOf(0,2,4,6,8),a)
        assertEquals(listOf(1,3,5,7,9),b)
        assertEquals((0..9).toList(),(a+b).sorted())
        assertTrue(a.all { DanceTeams.team(it)=="Team A" })
        assertTrue(b.all { DanceTeams.team(it)=="Team B" })
        assertTrue((1..9).all { DanceTeams.valid(it) })
        assertFalse(DanceTeams.valid(0))
        assertFalse(DanceTeams.valid(10))
    }
}
