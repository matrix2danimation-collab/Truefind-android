package app.truefind.android

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Test phone only (owner, 23 Dec 2026: "लाइव हैंग हो रहा है … ये रिपोर्ट निकालनी है"): very busy Live rooms with made-up
 * people, answered inside the phone in the exact shape of the server's own "liveRoom" answers — no server is asked.
 * [ROOM] and its neighbours: rooms I watch (five guests on their seats, 1,500 watching, 300 texts a minute, gifts, Super
 * Chats, likes). [MINE]: my own room as its host, asked every 2 s, with people asking for a seat. [DANCE]: a running dance
 * battle, asked every 2 s, its votes and gifts moving each time.
 * Started only by the test "liveroom" (MainActivity.startFxTest).
 */
internal object LiveDemo {
    const val ROOM = "demo-live-1"
    const val MINE = "demo-live-mine"
    /** my own live from the camera page: a Live Talk with three guests, three seats free */
    const val TALK = "demo-live-talk"
    const val DANCE = "demo-dance-1"
    private val people = listOf("Anvi" to true, "Rohan" to false, "Kavya" to true, "Kabir" to false, "Simran" to true, "Vivaan" to false,
        "Meher" to true, "Arjun" to false, "Zoya" to true, "Dev" to false, "Nisha" to true, "Imran" to false)
    private val lines = listOf("Hello everyone, kaise ho sab?", "Awaaz bilkul saaf aa rahi hai 👍", "😂😂😂", "Ek gaana ho jaye!",
        "Main Jaipur se hoon, aap log kahan se ho? Aaj yahan bahut thand hai", "Nice", "❤️❤️", "Kal bhi isi time live aana please",
        "Good evening ji", "Wah kya baat hai", "Next topic: movies 🎬", "Mujhe bhi seat chahiye")
    private val gifts = listOf("rose", "heart", "teddy", "crown", "fireworks", "car")
    private var n = 0
    private var likes = 0
    private var asked = 0
    private var talkFrom = 0L
    private val began = System.currentTimeMillis()
    /** how many texts the rooms have been given so far (the test writes it down) */
    var sent = 0; private set

    /** test: nobody is live (the "Coming soon" lists, 24 Dec 2026) */
    @Volatile var empty = false
    fun start() {
        LiveApi.fake = { name, body -> answer(name, body) }
        DanceApi.fake = { name, body -> danceAnswer(name, body) }
    }

    private fun iso(ms: Long): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(ms))
    private fun person(i: Int): JSONObject {
        val (name, girl) = people[Math.floorMod(i, people.size)]
        val id = "demo-$name"
        return JSONObject().put("user_id", id).put("profile_id", "p-$name").put("name", name).put("photo", "asset:" + TrueFindArt.face(girl, id)).put("gender", if (girl) "f" else "m")
    }
    private fun uid(i: Int) = 100_000 + Math.floorMod(i, people.size)

    private fun room(k: Int): JSONObject = JSONObject().put("id", "demo-live-$k").put("code", "TF-34855$k").put("category", "Chat").put("language", "Hindi")
        .put("name", listOf("Late Night Talks", "Music & Masti", "Dil Ki Baat", "Shayari Night", "Punjabi Adda", "Friends Forever")[Math.floorMod(k, 6)])
        .put("description", "").put("mode", "video").put("live", true).put("live_since", iso(began - 1_500_000L)).put("session_id", "s$k").put("viewers", 1500 - k * 37)
        .put("level", 3).put("created_date", iso(began - 1_500_000L)).put("total_visits", 5400).put("host", person(k * 2).put("verified", true))
        .put("demo", false).put("cap", 2000).put("seats_taken", 5).put("full", false).put("followed", k == 1)

    private fun message(kind: String, i: Int, text: String): JSONObject {
        n += 1; sent += 1
        val p = person(i)
        return JSONObject().put("id", "m$n").put("kind", kind).put("user_id", p.optString("user_id")).put("profile_id", p.optString("profile_id")).put("name", p.optString("name"))
            .put("photo", p.optString("photo")).put("text", text).put("gift_id", "").put("count", 1).put("to_name", "").put("to_user_id", "").put("coins", 0).put("at", iso(System.currentTimeMillis() + n % 900))
    }

    private fun state(id: String, count: Int): JSONObject {
        val mine = id == MINE || id == TALK
        val k = if (id == TALK) 0 else id.removePrefix("demo-live-").toIntOrNull() ?: 1
        val r = room(k).put("id", id)
        if (id == TALK) r.put("live_since", iso(talkFrom))
        val host = person(k * 2).put("verified", true).put("muted", false).put("cam_off", false).put("agora_uid", uid(k * 2)).put("online", true)
        val co = JSONArray()
        // (a singing room has 8 seats: 7 taken, one free)
        for (i in 1..(if (liveIsSinging(r)) 7 else if (id == TALK) 3 else 5)) co.put(person(k * 2 + i).put("muted", i == 4).put("host_muted", false).put("cam_off", i in 4..5).put("agora_uid", uid(k * 2 + i)).put("media", if (i in 4..5) "audio" else "video").put("paid", true))
        val ms = JSONArray()
        repeat(count) { ms.put(message(if (n % 9 == 4) "join" else "text", n, if (n % 9 == 4) "joined the room" else lines[n % lines.size])) }
        val now = System.currentTimeMillis()
        val pins = JSONArray()
        if (count > 0) {
            ms.put(message("gift", n, "sent a gift").put("gift_id", gifts[n % gifts.size]).put("count", 1 + n % 5).put("to_name", host.optString("name")).put("to_user_id", host.optString("user_id")).put("coins", 50))
            val sc = message("sc", n, "Ek gaana ho jaye!").put("coins", 100).put("until", iso(now + 60_000L))
            ms.put(sc)
            pins.put(JSONObject().put("id", sc.optString("id")).put("user_id", sc.optString("user_id")).put("name", sc.optString("name")).put("photo", sc.optString("photo")).put("amount", 100)
                .put("text", sc.optString("text")).put("at", sc.optString("at")).put("until", iso(now + 60_000L)).put("tier", 3))
        }
        likes += count
        val me = JSONObject().put("user_id", if (mine) host.optString("user_id") else "demo-me").put("role", if (mine) "host" else "viewer").put("in_room", true).put("muted", !mine)
            .put("host_muted", false).put("cam_off", !mine).put("agora_uid", if (mine) uid(k * 2) else 99).put("name", if (mine) host.optString("name") else "Aman").put("seat_media", "").put("seat_rate", 0)
            .put("paid_until", "").put("seat_end", "").put("wish", false).put("invited", false).put("wish_media", "")
        val wish = JSONArray()
        if (mine) for (i in 0..2) wish.put(person(8 + i).put("media", if (i == 1) "audio" else "video").put("at", iso(now)))
        return JSONObject().put("ok", true).put("now", iso(now)).put("ended", false).put("likes", likes).put("room", r.put("viewers", 1500 + (now / 4000 % 40).toInt())).put("host", host)
            .put("cohosts", co).put("me", me).put("messages", ms).put("fee", 90).put("seats_left", 1).put("wishlist", wish).put("spotlight", "").put("pins", pins).put("cap", 2000)
            .put("watching", if (id == TALK) 24 else 1490 + (now / 4000 % 40).toInt()).put("rates", JSONObject().put("video", 6).put("audio", 4)).put("free_seat", false)
            .put("super_chat", JSONObject().put("min", 10).put("max", 500))
            // (no "rtc": the test phone has no Cloudflare; the pictures of the seats stay the people's faces)
    }

    private fun answer(name: String, body: JSONObject): Api.Result {
        fun ok(d: JSONObject) = Api.Result(200, d.put("ok", true), null)
        if (name == "liveRtc") return Api.Result(503, JSONObject().put("error", "off"), "off")
        if (name != "liveRoom") return Demo.function(name, body)
        val id = body.optString("room_id").ifEmpty { ROOM }
        return when (body.optString("action")) {
            "home" -> ok(JSONObject().put("rooms", JSONArray().apply { if (!empty) for (k in 1..6) put(room(k)) }).put("can_host", true).put("need_face", false).put("my_room", JSONObject.NULL).put("is_admin", false)
                .put("categories", JSONArray(listOf("Chat", "Music", "Friends", "Advice", "Fun"))).put("languages", JSONArray(listOf("Hindi", "English", "Hinglish", "Punjabi")))
                .put("fee", JSONObject().put("video", 90).put("audio", 10)).put("me", JSONObject().put("user_id", "demo-me").put("name", "Aman").put("gender", "m").put("photo", "asset:" + TrueFindArt.face(false, "demo-me")))
                .put("seat_rates", JSONObject().put("video", 6).put("audio", 4)).put("viewer_cap", JSONObject().put("base", 0).put("video", 20).put("audio", 11))
                .put("super_chat", JSONObject().put("min", 10).put("max", 500)))
            "join" -> ok(state(id, 20).put("blocked", JSONArray()).put("followed", false))
            // someone watching asks every 8 s, the host every 2 s: 300 texts a minute either way
            "state" -> { asked += 1; ok(state(id, if (id == MINE || id == TALK) 10 else 40)) }
            "go_live" -> ok(JSONObject().put("room", room(0).put("id", TALK)).also { talkFrom = System.currentTimeMillis() })
            "end" -> ok(JSONObject().put("recap", JSONObject().put("seconds", 2538).put("watched", 1684).put("followers", 9).put("coins", 340).put("earned", 89.0)))
            "message" -> { sent += 1; ok(JSONObject().put("id", "mine-$sent")) }
            else -> ok(JSONObject())
        }
    }

    // ───────── Live Dance: a battle between two dancers ─────────
    /** 1 and 5 = a battle, 2 = solo, 3 = two dancers and a host, 4 = 5 v 5; 9 = not paid yet */
    private fun danceMode(k: Int) = when (k) { 2 -> "solo"; 3 -> "duo"; 4 -> "team"; else -> "battle" }
    private fun danceRoom(k: Int): JSONObject {
        fun side(i: Int) = person(i).let { p -> JSONObject().put("user_id", p.optString("user_id")).put("name", p.optString("name")).put("photo", p.optString("photo")) }
        val battle = JSONObject().put("id", "battle-$k").put("no", 1).put("status", "running").put("minutes", 15).put("started_at", iso(began)).put("ends_at", iso(began + 900_000L)).put("ended_at", JSONObject.NULL)
            .put("a", side(k * 2)).put("b", side(k * 2 + 2)).put("votes_a", 120 + asked * 3).put("votes_b", 110 + asked * 4).put("gifts_a", asked * 2).put("gifts_b", asked).put("winner", "")
        return JSONObject().put("id", "demo-dance-$k").put("code", "TD-36684$k").put("title", "Dance Battle Night").put("language", "Hindi").put("mode", danceMode(k)).put("live", true).put("live_since", iso(began - 900_000L))
            .put("viewers", 800 - k * 41).put("fee", 50).put("host", person(k * 2).put("verified", true)).put("battle", battle).put("top", JSONArray().put(person(5).put("coins", 900)).put(person(7).put("coins", 640)))
            .put("demo", false).put("demo_fill", false)
    }
    private fun danceState(id: String, count: Int): JSONObject {
        val k = id.removePrefix("demo-dance-").toIntOrNull() ?: 1
        val r = danceRoom(k).put("id", id)
        val ms = JSONArray()
        repeat(count) { ms.put(message(if (n % 9 == 4) "join" else "text", n, if (n % 9 == 4) "joined the room" else lines[n % lines.size])) }
        ms.put(message("gift", n, "sent a gift").put("gift_id", gifts[n % gifts.size]).put("count", 1 + n % 5).put("to_name", people[Math.floorMod(k * 2, people.size)].first).put("to_user_id", person(k * 2).optString("user_id")).put("coins", 50))
        val now = System.currentTimeMillis()
        fun seated(i: Int) = person(i).put("muted", false).put("host_muted", false).put("cam_off", false).put("agora_uid", uid(i))
        return JSONObject().put("ok", true).put("now", iso(now)).put("ended", false).put("fee", 50).put("room", r).put("host", seated(k * 2).put("verified", true).put("online", true))
            .put("dancers", JSONArray().apply { repeat(when (danceMode(k)) { "solo" -> 0; "duo" -> 2; "team" -> 7; else -> 1 }) { i -> put(seated(k * 2 + 2 + i).put("seat", i + 1).put("demo", false)) } })
            .put("seats", when (danceMode(k)) { "solo" -> 0; "duo" -> 2; "team" -> 9; else -> 1 }).put("need_pay", k == 9).put("likes", count).put("pending", JSONObject.NULL).put("balance", 1250).put("messages", ms)
            .put("me", JSONObject().put("user_id", "demo-me").put("role", "viewer").put("seat", 0).put("paid", true).put("in_room", true).put("muted", true).put("host_muted", false).put("cam_off", true)
                .put("agora_uid", 99).put("name", "Aman").put("vote", "").put("request", JSONObject.NULL))
    }
    private fun danceAnswer(name: String, body: JSONObject): Api.Result {
        fun ok(d: JSONObject) = Api.Result(200, d.put("ok", true), null)
        val id = body.optString("room_id").ifEmpty { DANCE }
        val songs = JSONArray(listOf("Bhojpuri", "Haryanvi", "Punjabi", "Hindi", "Bollywood"))
        val styles = JSONArray(listOf("Freestyle", "Bollywood Thumka", "Hip-Hop", "Bhangra"))
        return when (body.optString("action")) {
            "home" -> ok(JSONObject().put("rooms", JSONArray().apply { if (!empty) for (k in 1..5) put(danceRoom(k)) }).put("can_host", true).put("need_face", false).put("my_room", JSONObject.NULL).put("is_admin", false)
                .put("balance", 1250).put("fees", JSONObject().put("solo", 50).put("battle", 50).put("duo", 25).put("team", 50)).put("languages", JSONArray(listOf("Hindi", "English", "Punjabi")))
                .put("genres", songs).put("styles", styles).put("me", JSONObject().put("user_id", "demo-me").put("name", "Aman").put("gender", "m")))
            "join" -> ok(danceState(id, 20).put("blocked", JSONArray()).put("followed", false).put("genres", songs).put("styles", styles).put("minutes", JSONArray(listOf(3, 5, 10, 15))))
            "state" -> { asked += 1; ok(danceState(id, 10)) }
            "message" -> { sent += 1; ok(JSONObject().put("id", "mine-$sent")) }
            else -> ok(JSONObject())
        }
    }
}
