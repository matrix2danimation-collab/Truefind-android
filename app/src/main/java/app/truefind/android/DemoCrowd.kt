package app.truefind.android

import org.json.JSONArray
import org.json.JSONObject

/**
 * Test runs only (set "scale", owner 8 Dec 2026: "5,000 … 10,000 … 50,000 … 1 lakh online — when does the app hang?"):
 * the lists as the server sends them when that many people are online. The server never sends more than a fixed
 * number, however many are online — Explore 500 (getOnlineNow LIMIT), Home 200 (getDiscoverProfiles FEED_LIMIT),
 * Reconnect 200 chats (getChats MATCH_LIMIT) — so from about a thousand online on, the phone gets the same full
 * lists as at a lakh. [crowd] = how many are online; 0 = off (the usual made-up answers).
 *
 * Each answer is the same JSON text the server would send, read into objects again for every call on the answer's
 * own thread (as a real answer is), so the main thread does exactly the work it does with a real one. Photos are
 * the app's own face pictures ("asset:" — no download; read off the main thread like a downloaded photo on Explore and
 * Home). The chats carry no photo: a Reconnect row reads an "asset:" picture on the main thread (a test-only shortcut
 * that a real photo never takes), which would have counted test work as the app's.
 */
object DemoCrowd {
    @Volatile var crowd = 0

    private const val EXPLORE_MAX = 500
    private const val HOME_MAX = 200
    private const val CHATS_MAX = 200
    private val texts = HashMap<String, String>()

    private val cities = listOf("Rohtak" to "Haryana", "Hisar" to "Haryana", "Delhi" to "Delhi", "Jaipur" to "Rajasthan", "Karnal" to "Haryana",
        "Panipat" to "Haryana", "Chandigarh" to "Chandigarh", "Noida" to "Uttar Pradesh", "Lucknow" to "Uttar Pradesh", "Ludhiana" to "Punjab")
    private val girlNames = listOf("Anvi", "Simran", "Kavya", "Riya", "Meher", "Ishita", "Pooja", "Neha", "Sana", "Tanvi", "Aditi", "Komal")
    private val boyNames = listOf("Aarav", "Rohit", "Vikas", "Aman", "Karan", "Deepak", "Sahil", "Nikhil", "Rahul", "Ankit", "Varun", "Mohit")
    private val hobbies = listOf("Music", "Travel", "Movies", "Cooking", "Cricket", "Dance", "Reading", "Gym")

    private fun iso(msAgo: Long): String = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US)
        .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date(System.currentTimeMillis() - msAgo))

    /** one profile card, as shared/profileCard.ts toProfileCard makes it */
    private fun card(i: Int, girl: Boolean): JSONObject {
        val (city, state) = cities[i % cities.size]
        val face = "asset:home/faces/${if (girl) "g" else "b"}${"%02d".format(java.util.Locale.US, i % 20)}.jpg"
        return JSONObject().put("id", "crowd-p$i").put("user_id", "crowd-u$i")
            .put("name", "${(if (girl) girlNames else boyNames)[i % 12]} ${"ABCDEFGHJKLMNPRSTV"[i % 18]}.")
            .put("age", 19 + i % 14).put("gender", if (girl) "female" else "male").put("city", city).put("state", state)
            .put("photo", face).put("photo_thumb", face)
            .put("bio", "Hello! I like music, chai and talking to new people. Let's be friends.")
            .put("occupation", "").put("height", "")
            .put("hobbies", JSONArray(listOf(hobbies[i % 8], hobbies[(i + 3) % 8], hobbies[(i + 5) % 8])))
            .put("looking_for", "friendship").put("account_type", "user").put("verified", i % 3 == 0)
            .put("online", true).put("busy", i % 7 == 0).put("star", "").put("demo", false)
            .put("last_active", iso((i % 120) * 1000L)).put("created_date", iso(i * 3_600_000L))
    }

    private fun text(key: String, make: () -> JSONObject): String = synchronized(texts) { texts.getOrPut(key) { make().toString() } }

    /** the answer when [crowd] is on (null: not one of the lists) */
    fun answer(name: String, payload: JSONObject, girlMe: Boolean): Api.Result? {
        val n = crowd
        if (n <= 0) return null
        val other = !girlMe
        val t = when (name) {
            "getOnlineNow" -> text("explore|$n|$other") {
                val a = JSONArray(); for (i in 0 until minOf(n, EXPLORE_MAX)) a.put(card(i, other))
                JSONObject().put("me", JSONObject().put("gender", if (girlMe) "female" else "male").put("city", "Rohtak").put("state", "Haryana"))
                    .put("profiles", a).put("online", n).put("busy", a.length() / 7)
                    .put("view", if (other) "girls" else "boys").put("poll_ms", if (n < 1000) 15000 else if (n < 10000) 20000 else 30000)
                    .put("now", iso(0))
            }
            "getDiscoverProfiles" -> text("home|$n|$other") {
                val a = JSONArray(); for (i in 0 until minOf(n, HOME_MAX)) a.put(card(i, other).put("week_minutes", (HOME_MAX - i) * 3))
                JSONObject().put("profiles", a)
            }
            "getChats" -> {
                if (payload.optString("match_id").isNotEmpty() || payload.optBoolean("count")) return null
                text("chats|$n|$other") {
                    val a = JSONArray()
                    for (i in 0 until minOf(n, CHATS_MAX)) {
                        val c = card(i, other)
                        val at = iso(i * 7 * 60_000L)
                        val mine = i % 2 == 0
                        val last = JSONObject().put("text", if (i % 5 == 0) "🎁 Rose" else "Kal baat karte hain, abhi busy hoon 😊").put("mine", mine).put("at", at).put("read", i % 3 != 0)
                        a.put(JSONObject().put("match_id", "crowd-m$i").put("app", "secret")
                            .put("other", JSONObject().put("user_id", c.optString("user_id")).put("profile_id", c.optString("id")).put("name", c.optString("name"))
                                .put("age", c.optInt("age")).put("city", c.optString("city")).put("photo", "").put("photo_thumb", "")
                                .put("verified", i % 3 == 0).put("premium", false).put("online", i % 4 == 0).put("last_active", iso(i * 600_000L))
                                .put("account_type", "user").put("chat_rate_coins", 0))
                            .put("last", last)
                            .put("last_message", JSONObject().put("text", last.optString("text")).put("created_date", at).put("from_user_id", if (mine) "demo-me" else c.optString("user_id")).put("read", i % 3 != 0))
                            .put("last_message_at", at).put("unread", if (mine) 0 else i % 4).put("open", i % 2 == 0).put("typing", false).put("pinned", false)
                            .put("last_call", JSONObject().put("id", "crowd-c$i").put("type", if (i % 2 == 0) "voice" else "video").put("status", "ended")
                                .put("seconds", 60 + i % 600).put("at", iso(i * 9 * 60_000L)).put("mine", mine))
                            .put("opened_by", if (i % 2 == 0) "me" else "")
                            // (24 of them are requests nobody answered yet, on top of the chats — owner, 24 Dec 2026)
                            .apply { if (i % 8 == 3 && n >= 100) put("ask", JSONObject().put("id", "crowd-c$i").put("type", "voice").put("seconds", 60 + i % 600).put("at", iso(i * 9 * 60_000L)).put("mine", mine)) })
                    }
                    JSONObject().put("chats", a)
                }
            }
            else -> return null
        }
        return Api.Result(200, JSONObject(t), null)
    }
}
