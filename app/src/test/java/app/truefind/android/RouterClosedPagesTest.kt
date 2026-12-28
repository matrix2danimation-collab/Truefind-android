package app.truefind.android

import org.junit.Assert.assertEquals
import org.junit.Test

/** Links to pages that are gone (an old notification, a saved address) never open the empty old page. */
class RouterClosedPagesTest {
    private fun opened(link: String): String = Router().apply { reset("/"); go(link) }.path
    private fun started(link: String): String = Router().apply { reset(link, under = "/") }.path

    @Test fun expertTalkOpensOpenChat() {
        for (l in listOf("/expert-talk", "/expert-talk?tab=mine", "/expert-talk/abc")) {
            assertEquals(l, "/open-chat", opened(l))
            assertEquals(l, "/open-chat", started(l))
        }
    }

    /** owner, 28 Dec 2026: no games in the app any more; old links open Home */
    @Test fun gamesOpenHome() {
        for (l in listOf("/games", "/games?x=1", "/games/heart-chase", "/games/mood-changer")) assertEquals(l, "/", opened(l))
    }

    /** the old photo editor asks for two photos nobody can add any more: its links open Edit profile (23 Dec 2026) */
    @Test fun oldPhotoEditorOpensEditProfile() {
        val r = Router().apply { reset("/"); go("/profile/edit") }
        assertEquals("/profile", r.path)
        assertEquals("?edit=1", r.search)
    }

    @Test fun otherPagesAreLeftAlone() {
        for (l in listOf("/open-chat", "/wallet", "/explore", "/live", "/profile")) assertEquals(l, opened(l))
    }
}
