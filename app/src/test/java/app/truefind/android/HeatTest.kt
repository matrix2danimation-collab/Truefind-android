package app.truefind.android

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeatTest {
    @Test fun restsOnlyOnAHotPhoneNobodyTouches() {
        assertFalse("a cool phone never rests", Heat.restDue(false, 100_000, 0, 0))
        assertFalse("just touched", Heat.restDue(true, 100_000, 95_000, 0))
        assertFalse("just opened", Heat.restDue(true, 100_000, 0, 93_000))
        assertTrue("hot and untouched for 8 s", Heat.restDue(true, 100_000, 92_000, 10_000))
    }
}

class SingingRoomTest {
    private fun room(name: String, category: String = "") = org.json.JSONObject().put("name", name).put("category", category)
    @Test fun onlyRealSingingWords() {
        for (n in listOf("Singing night", "Old songs", "Gaana Bajaana", "MUSIC lovers", "गाना गाओ", "Late-night song")) assertTrue(n, liveIsSinging(room(n)))
        for (n in listOf("Single girls", "Passing time", "Using Hindi only", "Blessings", "Organa")) assertFalse(n, liveIsSinging(room(n)))
        assertTrue(liveIsSinging(room("Any name", "Music")))
    }
}
