package app.truefind.android

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** like Instagram (owner, 1 Dec): which messages are "only emojis" (big, no bubble up to 5), what a reply copies */
class ChatExtrasTest {
    @Test fun onlyEmojisAreCounted() {
        assertEquals(1, ChatExtras.emojiCount("❤️"))
        assertEquals(2, ChatExtras.emojiCount("😂😂"))
        assertEquals(3, ChatExtras.emojiCount("❤️❤️❤️"))
        assertEquals(3, ChatExtras.emojiCount(" 😂 ❤️  👍 "))
        assertEquals(5, ChatExtras.emojiCount("🌸🌸🌸🌸🌸"))
        assertEquals(7, ChatExtras.emojiCount("🌸🌸🌸🌸🌸🌸🌸"))
        assertEquals(1, ChatExtras.emojiCount("☕"))
        assertEquals(1, ChatExtras.emojiCount("✨"))
    }
    @Test fun joinedEmojisAreOne() {
        assertEquals(1, ChatExtras.emojiCount("👍🏽"))                 // skin tone
        assertEquals(1, ChatExtras.emojiCount("👨‍👩‍👧"))              // family (joined)
        assertEquals(1, ChatExtras.emojiCount("❤️‍🔥"))                // heart on fire
        assertEquals(1, ChatExtras.emojiCount("🇮🇳"))                 // a flag is two letters
        assertEquals(2, ChatExtras.emojiCount("🇮🇳🇮🇳"))
        assertEquals(1, ChatExtras.emojiCount("1️⃣"))                  // keycap
        assertEquals(2, ChatExtras.emojiCount("👍🏽👍🏽"))
    }
    @Test fun anythingElseIsNotOnlyEmojis() {
        assertEquals(0, ChatExtras.emojiCount(""))
        assertEquals(0, ChatExtras.emojiCount("   "))
        assertEquals(0, ChatExtras.emojiCount("Hi 👋"))
        assertEquals(0, ChatExtras.emojiCount("ok"))
        assertEquals(0, ChatExtras.emojiCount("1"))
        assertEquals(0, ChatExtras.emojiCount("123"))
        assertEquals(0, ChatExtras.emojiCount("😂!"))
        assertEquals(0, ChatExtras.emojiCount("❤"+ "a"))
        assertEquals(0, ChatExtras.emojiCount("🏽"))                   // a skin tone alone
        assertEquals(0, ChatExtras.emojiCount("नमस्ते"))
        assertEquals(0, ChatExtras.emojiCount(null))
    }
    @Test fun upToFiveShowBig() {
        val big = { s: String -> ChatExtras.emojiCount(s) in 1..ChatExtras.BIG_MAX }
        assertTrue(big("😂"))
        assertTrue(big("❤️❤️❤️❤️❤️"))
        assertTrue(!big("❤️❤️❤️❤️❤️❤️"))
        assertTrue(!big("hello"))
        assertTrue(ChatExtras.bigSize(1) > ChatExtras.bigSize(3))
    }
    @Test fun replyCopiesTheSameAsTheServer() {
        val m = JSONObject().put("id", "m1").put("from_user_id", "u1").put("kind", "text").put("text", "x".repeat(300))
        val s = ChatExtras.snapshot(m)
        assertEquals("m1", s.getString("id"))
        assertEquals("u1", s.getString("from_user_id"))
        assertEquals("text", s.getString("kind"))
        assertEquals(140, s.getString("text").length)
        val g = ChatExtras.snapshot(JSONObject().put("id", "m2").put("kind", "gif").put("gif_id", "rose").put("text", ""))
        assertEquals("gif", g.getString("kind")); assertEquals("rose", g.getString("gif_id")); assertEquals("", g.getString("text"))
    }
    @Test fun anEditOrAReactionIsAChange() {
        val a = JSONObject().put("id", "m1").put("text", "Hi").put("sender_reaction", "").put("receiver_reaction", "")
        val v0 = ChatExtras.version(a)
        assertEquals(v0, ChatExtras.version(JSONObject(a.toString())))
        assertNotEquals(v0, ChatExtras.version(JSONObject(a.toString()).put("receiver_reaction", "❤️")))
        assertNotEquals(v0, ChatExtras.version(JSONObject(a.toString()).put("text", "Hello").put("edited_at", "2026-12-01T00:00:00Z")))
        assertNotEquals(v0, ChatExtras.version(JSONObject(a.toString()).put("reply_to", JSONObject().put("id", "m0"))))
    }
    /** the server sends a message that was never edited with edited_at = null: that is not "Edited" (owner, 1 Dec) */
    @Test fun anEmptyFieldFromTheServerIsEmpty() {
        val m = JSONObject("""{"id":"m1","text":"Hi","edited_at":null,"sender_reaction":null,"receiver_reaction":""}""")
        assertEquals("", ChatExtras.str(m, "edited_at"))
        assertEquals("", ChatExtras.str(m, "sender_reaction"))
        assertEquals("", ChatExtras.str(m, "missing"))
        assertEquals("2026-12-01T00:00:00Z", ChatExtras.str(JSONObject().put("edited_at", "2026-12-01T00:00:00Z"), "edited_at"))
        // a message that was never edited and one with no field at all draw the same
        assertEquals(ChatExtras.version(JSONObject().put("text", "Hi")), ChatExtras.version(JSONObject().put("text", "Hi").put("edited_at", JSONObject.NULL)))
    }
    @Test fun shortTextOfEachKind() {
        assertEquals("Hi there", ChatExtras.shortText(JSONObject().put("kind", "text").put("text", "Hi\n  there")) { null })
        assertEquals("🎁 Gift · 🌻 For you", ChatExtras.shortText(JSONObject().put("kind", "gif").put("gif_id", "rose")) { "🌻 For you" })
        assertEquals("🎁 Gift", ChatExtras.shortText(JSONObject().put("kind", "gif").put("gif_id", "zz")) { null })
    }
}
