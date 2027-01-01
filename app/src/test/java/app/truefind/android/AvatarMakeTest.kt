package app.truefind.android

import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** The own avatars (30 Dec 2026): the letters come back as they went, and every piece a look can ask for is in the app. */
class AvatarMakeTest {
    @Test fun everyPieceIsThere() {
        val dir = File("src/main/assets/truefind/parts")
        val listed = File(dir, "parts.txt").readLines().filter { it.isNotBlank() }.map { it.split(' ')[0] }.toSet()
        val need = buildList {
            for (s in listOf("b", "g")) for (c in 'a'..'f') {
                for (k in listOf("face", "hair", "hairback", "body", "bodyfix")) add("${s}_${k}_$c")
                for (t in 'a'..'f') add("${s}_neck_$c$t")   // (a neck for every face in every piece of clothing)
            }
            add("mous_b")
            for (k in 'b'..'e') add("ear_$k")
            addAll(listOf("glass_round", "glass_big", "phones", "phonesback", "bindi", "g_hairfix_b", "b_bodyback_a", "g_bodyback_b"))
        }
        for (n in need) { assertTrue(n, n in listed); assertTrue(n, File(dir, "$n.webp").isFile) }
    }

    @Test fun theLetters() {
        val rule = Regex("^av-[a-z]{11}[bg]$")   // (the server's, shopCatalog.ts)
        for (code in listOf("av-abcdaebcaafb", "av-fedaacbhdblg")) {
            assertTrue(AvatarMake.ok(code)); assertTrue(rule.matches(code))
        }
        for (bad in listOf("me-abcdaebcb", "av-abc", "av-abcdaebcaafb.png", "AV-abcdaebcaafb", "", null)) assertFalse(AvatarMake.ok(bad))
        assertEquals("av-abcdaebcaafb", AvatarMake.codeOf("truefind/avatars/av-abcdaebcaafb.jpg"))
        assertNull(AvatarMake.codeOf("truefind/avatars/Ankit.jpg"))
    }
}
