package app.truefind.android

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class TrueFindArtTest {
    @Test fun catalogueAndAssetsAreInSync() {
        val assets = File("src/main/assets")
        assertEquals(6, TrueFindArt.men.size)
        assertEquals(6, TrueFindArt.women.size)
        assertEquals(12, TrueFindArt.people.distinct().size)
        val hashes = mutableSetOf<Int>()
        TrueFindArt.people.forEach { name ->
            val file = File(assets, TrueFindArt.sourcePath(TrueFindArt.selected(name)!!))
            assertTrue(file.isFile)
            val bytes = file.readBytes()
            assertTrue(hashes.add(bytes.contentHashCode()))
            assertEquals("PNG", String(bytes, 1, 3, Charsets.US_ASCII))
            // PNG IHDR records the exact width and height as big-endian 32-bit values.
            // Avoid desktop-only java.awt/javax.imageio APIs in Android unit-test compilation.
            assertTrue(bytes.size >= 33)
            assertEquals("IHDR", String(bytes, 12, 4, Charsets.US_ASCII))
            val header = java.nio.ByteBuffer.wrap(bytes)
            assertEquals(362, header.getInt(16))
            assertEquals(362, header.getInt(20))
        }
        assertEquals(TrueFindArt.men, TrueFindArt.forGender("male"))
        assertEquals(TrueFindArt.women, TrueFindArt.forGender("female"))
        assertTrue(TrueFindArt.forGender("").isEmpty())
        assertEquals(TrueFindArt.selected("Rohan"), TrueFindArt.selected("Dev"))
        assertEquals(TrueFindArt.selected("Nisha"), TrueFindArt.selected("Simran"))
        assertEquals(12, File(assets, "truefind/avatars").listFiles()!!.size)
        assertNull(TrueFindArt.selected("../unknown"))
        assertNull(TrueFindArt.selected(""))
        assertNull(TrueFindArt.selected(null))
        assertEquals(11, TrueFindArt.ringIds.distinct().size)
        TrueFindArt.ringIds.forEachIndexed { index, id ->
            assertTrue(PRing.isRing(id))
            assertEquals(index, PRing.tierOf(id))
            val bytes = File(assets, TrueFindArt.ring(index)).readBytes()
            assertEquals("WEBP", String(bytes, 8, 4, Charsets.US_ASCII))
        }
        assertEquals(PRing.BRONZE, PRing.tierOf("pr_future"))
        assertEquals(PRing.BRONZE, PRing.tierOf(null))
        assertFalse(PRing.isRing("pr_fake"))
    }
}
