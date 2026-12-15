package app.truefind.android

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import javax.imageio.ImageIO

class TrueFindArtTest {
    @Test fun catalogueAndAssetsAreInSync() {
        val assets = File("src/main/assets")
        assertEquals(18, TrueFindArt.people.distinct().size)
        val hashes = mutableSetOf<Int>()
        TrueFindArt.people.forEach { name ->
            val file = File(assets, TrueFindArt.selected(name)!!)
            assertTrue(file.isFile)
            assertTrue(hashes.add(file.readBytes().contentHashCode()))
            val picture = ImageIO.read(file)
            assertEquals(384, picture.width)
            assertEquals(picture.width, picture.height)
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
