package app.truefind.android

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class TrueFindArtTest {
    @Test fun catalogueAndAssetsAreInSync() {
        val assets = File("src/main/assets")
        assertEquals(10, TrueFindArt.men.size)
        assertEquals(10, TrueFindArt.women.size)
        assertEquals(20, TrueFindArt.people.distinct().size)
        val hashes = mutableSetOf<Int>()
        TrueFindArt.people.forEach { name ->
            val file = File(assets, TrueFindArt.selected(name)!!)
            assertTrue(file.isFile)
            val bytes = file.readBytes()
            assertTrue(hashes.add(bytes.contentHashCode()))
            assertEquals(0xff, bytes[0].toInt() and 255)
            assertEquals(0xd8, bytes[1].toInt() and 255)
            assertEquals(0xd9, bytes.last().toInt() and 255)
        }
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
