package app.truefind.android

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MemberPortraitsTest {
    private fun card(id: String) = JSONObject()
        .put("card_avatar", id).put("user_id", "member-1").put("id", "profile-2")
        .put("name", "Manual name").put("gender", "male")
        .put("photo", "real").put("photo_thumb", "small").put("profile_picture", "original")
        .put("photos", org.json.JSONArray().put(JSONObject().put("uri", "original")))

    @Test fun portraitsAreConsistentAcrossFeedsAndConversations() {
        for (id in TrueFindArt.people) {
            val asset = "asset:truefind/avatars/$id.jpg"
            assertTrue(MemberPortraits.bundled(asset))
            assertEquals(listOf(asset), Person.from(card(id)).photoUrls)
            assertEquals(asset, HomeRules.photoOf(card(id)))
            for (route in listOf("getOnlineNow", "getDiscoverProfiles", "getChats", "getRecentActivity",
                "getMapProfiles", "getDashboard", "getInvitations", "liveDance", "liveRoom", "weeklyTop", "follow", "reconnect")) {
                val host = card(id)
                val other = card(id)
                val data = JSONObject().put("host", host).put("messages", org.json.JSONArray().put(other))
                MemberPortraits.resolve(route, data)
                for (p in listOf(host, other)) {
                    assertEquals(asset, p.getString("photo"))
                    assertEquals(asset, p.getString("photo_thumb"))
                    assertEquals("Manual name", p.getString("name"))
                    assertEquals("original", p.getString("profile_picture"))
                    assertEquals("original", p.getJSONArray("photos").getJSONObject(0).getString("uri"))
                }
            }
        }
    }
    @Test fun switchingResetAndMalformedKeysLeavePhotosIntact() {
        for (id in listOf("Vivek", "Neha", "", "../bad", "null")) {
            val p = card(id)
            MemberPortraits.resolve("getChats", p)
            assertEquals(MemberPortraits.chosen(id) ?: "real", p.getString("photo"))
            assertEquals(MemberPortraits.chosen(id) ?: "small", p.getString("photo_thumb"))
        }
        val upload = card("Rohan")
        MemberPortraits.resolve("updateMyProfile", upload)
        assertEquals("real", upload.getString("photo"))
        assertFalse(MemberPortraits.bundled("asset:truefind/avatars/../Ankit.jpg"))
        assertTrue(MemberPortraits.bundled(MemberPortraits.artwork("asset:home/faces/b09.jpg")))
    }
    @Test fun oldRoomPlaceholdersAreReplacedLocally() {
        val p = card("").put("photo", "https://api.dicebear.com/9.x/lorelei/png?seed=Test")
        MemberPortraits.resolve("liveRoom", p)
        assertTrue(MemberPortraits.bundled(p.getString("photo")))
    }
}
