package app.truefind.android

import org.junit.Assert.*
import org.junit.Test

class AvatarPresentationTest {
    @Test fun paletteAndFramingCoverEveryApprovedAvatar() {
        val names = listOf("Ankit", "Aarav", "Kabir", "Rohan", "Arjun", "Aman",
            "Sneha", "Priya", "Nisha", "Ishita", "Kavya", "Meera")
        assertEquals(12, names.map { AvatarPresentation.color(it) }.distinct().size)
        val white = 0xFFFEFEFE.toInt()
        val original = IntArray(362 * 362) { white }
        for (name in names) {
            val frame = AvatarPresentation.frame(name, original, 362, 362)
            assertEquals(297, frame.side)
            assertEquals(297 * 297, frame.pixels.size)
            assertTrue(frame.pixels.all { it == AvatarPresentation.color(name) })
        }
        assertTrue(original.all { it == white })
    }

    @Test fun onlyConnectedBackgroundChanges() {
        val white = 0xFFFEFEFE.toInt()
        val hair = 0xFF604232.toInt()
        val tint = AvatarPresentation.color("Sneha")
        val src = IntArray(9 * 9) { white }
        for (y in 2..6) for (x in 2..6) {
            if (x == 2 || x == 6 || y == 2 || y == 6) src[y * 9 + x] = hair
        }
        val out = AvatarPresentation.tintBackground(src, 9, 9, tint)
        assertEquals(tint, out[0])
        assertEquals(tint, out[8 * 9 + 4])
        assertEquals(hair, out[2 * 9 + 4])
        assertEquals(white, out[4 * 9 + 4])
        assertEquals(white, src[0])
    }
}
