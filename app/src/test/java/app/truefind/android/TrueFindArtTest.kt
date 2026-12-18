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
            val image = javax.imageio.ImageIO.read(file)
            assertEquals(362, image.width)
            assertEquals(362, image.height)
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
