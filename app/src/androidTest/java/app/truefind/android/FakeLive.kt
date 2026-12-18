package app.truefind.android

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * A pretend "liveRoom" server for the automatic screen checks: the same answers (fields and shapes) as
 * base44/functions/liveRoom/entry.ts, plus liveRoomToken, getWallet, moderateUser and the screenshot upload.
 * Owner, 7 Dec 2026: the Live page shows only Video Lounges (the host + 6 guest seats since 8 Dec — 3 before — on video or
 * audio only).
 *   v1 … v10  Video Lounges — v1: Rahul on video, Ananya on audio only, one empty seat, 2 join requests,
 *             2 pinned Super Chats · v2: all 6 seats taken · v7: full (the viewer cap is reached) · v10: 12,100 watching
 *   a1        an old audio room (the Live page must not list it)
 *   h1        my own room (I am the host) — goes live with "go_live" (a Video Lounge); Priya and Sahil ask for seats
 *   ended1    the live has ended · gone1  the room does not exist
 *   voice1    a video room whose pass is real (Agora is loaded with a made-up App ID, nothing is joined for real)
 * The test plays the host of a room with acceptMe(): the next answer has me on the seat I asked for.
 */
class FakeLive {
    private val calls = ArrayList<String>()
    private val bodies = ArrayList<String>()
    private val t0 = System.currentTimeMillis()
    @Volatile var balance = 1240L
    private var msgSeq = 0
    private var demoSeeded = false

    companion object {
        const val VIDEO_RATE = 6
        const val AUDIO_RATE = 4
        const val SEATS = 6
        fun pic(seed: String) = "https://api.dicebear.com/9.x/lorelei/png?seed=${java.net.URLEncoder.encode(seed, "UTF-8")}&size=256&backgroundColor=e9d5ff,fbcfe8,c7d2fe,fde68a"
        fun uid(id: String): Int { var h = 2166136261L.toInt(); for (c in id) { h = h xor c.code; h *= 16777619 }; return ((h.toLong() and 0xffffffffL) % 2_000_000_000L + 1000).toInt() }
        fun iso(t: Long): String = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(t))
        fun tierOf(a: Int) = if (a >= 100) Triple(3, 600, 200) else if (a >= 50) Triple(2, 120, 100) else Triple(1, 60, 50)
    }

    private class Room(
        val id: String, val code: String, val name: String, val hostId: String, val hostName: String,
        val category: String, val language: String, val level: Int, var viewers: Long, val mode: String = "video",
    ) {
        var live = true
        val cohosts = ArrayList<JSONObject>()
        val wish = ArrayList<JSONObject>()
        val msgs = ArrayList<JSONObject>()
        var hostMuted = false
        var hostCamOff = false
        var audioOnly = false
        var myRole = "viewer"
        var myWish = false
        var myWishMedia = ""
        var myMuted = true
        var myCamOff = true
        var myHostMuted = false
        var mySeatMedia = ""
        var mySeatRate = 0
        var myPaidUntil = 0L
        var followed = false
        var likesNext = 0
        var description = ""
        var kicked = HashSet<String>()
        var spotlight = ""
        var full = false
        var joinTries = 0
        /** moved out while watching: the Live fund could not pay for more free watchers (the next poll says so) */
        var movedOut = false
    }

    private val rooms = LinkedHashMap<String, Room>()

    private fun guest(n: String, media: String = "video", muted: Boolean = false, gender: String = "") = JSONObject().put("user_id", "u_$n").put("profile_id", "p_$n").put("name", n)
        .put("photo", pic(n)).put("gender", gender).put("muted", muted).put("host_muted", false).put("cam_off", media == "audio").put("agora_uid", uid("u_$n"))
        .put("media", media).put("paid", gender != "f")
    private fun wishOf(n: String, minAgo: Int, media: String = "video", gender: String = "") = JSONObject().put("user_id", "u_$n").put("profile_id", "p_$n").put("name", n).put("photo", pic(n))
        .put("at", iso(System.currentTimeMillis() - minAgo * 60_000L)).put("invited", false).put("media", media).put("gender", gender)
    private fun msg(r: Room, kind: String, userId: String, name: String, text: String, at: Long): JSONObject =
        JSONObject().put("id", "m${++msgSeq}_${r.id}").put("kind", kind).put("user_id", userId).put("profile_id", if (userId == "me") "p_me" else "p_$name").put("name", name)
            .put("photo", pic(name)).put("text", text).put("gift_id", "").put("count", 1).put("to_name", "").put("coins", 0).put("at", iso(at))
    private fun sc(r: Room, name: String, amount: Int, text: String, at: Long, userId: String = "u_$name"): JSONObject =
        msg(r, "sc", userId, name, text, at).put("coins", amount).put("until", iso(at + tierOf(amount).second * 1000L))

    init {
        fun add(r: Room) { rooms[r.id] = r }
        add(Room("v1", "TF-482913", "Chill Talk Room", "host_riya", "Riya Sharma", "Chat", "Hindi", 15, 186).apply {
            cohosts.add(guest("Rahul")); cohosts.add(guest("Ananya", "audio", gender = "f"))
            wish.add(wishOf("Ishaan", 3)); wish.add(wishOf("Sara", 2, "audio", "f"))
            description = "Chill baatein, nayi dosti 💜 Join a seat on video or audio."
        })
        add(Room("v2", "TF-551208", "Fun & Friends 🎉", "host_pooja", "Pooja Mehta", "Fun", "Hinglish", 10, 132).apply {
            cohosts.add(guest("Dev")); cohosts.add(guest("Tara", gender = "f")); cohosts.add(guest("Kabir", "audio"))
            cohosts.add(guest("Arjun")); cohosts.add(guest("Nisha", "audio", gender = "f")); cohosts.add(guest("Rohan"))
        })
        add(Room("v3", "TF-310877", "Late Night Talk 🌙", "host_neha", "Neha Singh", "Advice", "Hindi", 18, 246))
        add(Room("v4", "TF-907344", "Punjabi Masti", "host_simran", "Simran Kaur", "Fun", "Punjabi", 6, 64).apply { cohosts.add(guest("Gurpreet")) })
        add(Room("v5", "TF-120005", "Sing With Me 🎤", "host_aarohi", "Aarohi Jain", "Music", "Hindi", 12, 98).apply { cohosts.add(guest("Meera", "audio", gender = "f")) })
        add(Room("v6", "TF-662013", "Good Morning Chat ☀️", "host_ishita", "Ishita Roy", "Chat", "Bengali", 8, 52))
        add(Room("v7", "TF-731150", "Gaming Talk 🎮", "host_arjun", "Arjun Malik", "Fun", "Hinglish", 9, 41).apply { full = true })
        add(Room("v8", "TF-118822", "Dance Practice 💃", "host_meera", "Meera Nair", "Fun", "Malayalam", 5, 29))
        add(Room("v9", "TF-440021", "Music Vibes 🎵", "host_aman", "Aman Verma", "Music", "Hindi", 12, 76).apply { cohosts.add(guest("Riya", gender = "f")) })
        add(Room("v10", "TF-990077", "Antakshari Night 🎶", "host_sneha", "Sneha Kapoor", "Music", "Hindi", 16, 12100))
        add(Room("a1", "TF-204401", "Old Audio Room", "host_vikram", "Vikram Rao", "Chat", "English", 9, 430, mode = "audio"))
        add(Room("h1", "TF-204466", "Vikas ki Mehfil", "me", "Vikas", "Chat", "Hindi", 3, 0).apply {
            live = false
            wish.add(wishOf("Priya", 4, "video", "f")); wish.add(wishOf("Sahil", 2, "audio"))
        })
        add(Room("ended1", "TF-440099", "Truth or Dare", "host_kabir", "Kabir Khan", "Fun", "Hinglish", 7, 0).apply { live = false })
        add(Room("voice1", "TF-990011", "Morning Gup-Shup", "host_tanya", "Tanya Arora", "Chat", "Hinglish", 8, 52))
        // chat lines and Super Chats already in the rooms
        rooms.values.forEach { r ->
            if (r.id == "h1" || r.id == "ended1") return@forEach
            val t = System.currentTimeMillis()
            r.msgs.add(msg(r, "system", r.hostId, r.hostName, "${r.hostName} started a video live", t - 600_000))
            r.msgs.add(msg(r, "join", "u_Arjun", "Arjun", "joined the room", t - 300_000))
            r.msgs.add(msg(r, "text", "u_Mira", "Mira", "Aap bahut acchi lag rahi ho 😍", t - 240_000).put("coins", 2))
            r.msgs.add(msg(r, "gift", "u_Dev", "Dev", "sent Rose", t - 200_000).put("gift_id", "rose").put("count", 5).put("to_name", r.hostName))
            r.msgs.add(msg(r, "wish", "u_Ishaan", "Ishaan", "wants a seat (video)", t - 150_000))
            r.msgs.add(msg(r, "cohost", "u_Rahul", "Rahul", "joined on video", t - 120_000))
            r.msgs.add(msg(r, "text", r.hostId, r.hostName, "Welcome everyone! Seat pe aao, baat karte hain 🎤", t - 90_000).put("coins", 0))
            r.msgs.add(msg(r, "text", "u_Yash", "Yash", "Mumbai se hello 🙏", t - 30_000).put("coins", 2))
        }
        rooms["v1"]!!.apply {
            val t = System.currentTimeMillis()
            msgs.add(sc(this, "Karan", 100, "Riya ji aapki smile 😍 sabse best! Ek gaana ho jaye 🎶", t - 70_000))
            msgs.add(sc(this, "Mira", 25, "Hello from Delhi 💜", t - 20_000))
        }
    }

    fun log(): List<String> = synchronized(calls) { calls.toList() }
    fun bodiesOf(action: String): List<String> = synchronized(calls) { bodies.filter { it.startsWith("$action ") } }
    fun count(action: String) = log().count { it == action }
    /** the host's round moves me out of [id] (the Live fund ran low) — or lets me back in */
    fun moveOut(id: String, on: Boolean) { rooms[id]?.movedOut = on }
    /** someone else in the room sends a Super Chat (owner, 9 Dec 2026: it flies to the host; the dearest pin stays first) */
    fun otherSc(roomId: String, name: String, amount: Int, text: String) = synchronized(this) { rooms[roomId]?.let { r -> r.msgs.add(sc(r, name, amount, text, System.currentTimeMillis())) } }
    /** someone else sends a gift to [toUserId] (the host or a guest on a seat) */
    fun otherGift(roomId: String, name: String, giftId: String, count: Int, toUserId: String, toName: String) = synchronized(this) {
        rooms[roomId]?.let { r -> r.msgs.add(msg(r, "gift", "u_$name", name, "sent", System.currentTimeMillis()).put("gift_id", giftId).put("count", count).put("to_user_id", toUserId).put("to_name", toName)) }
    }

    /** the host of [roomId] puts me on the seat I asked for (video or audio only): the first minute is paid */
    fun acceptMe(roomId: String) = synchronized(this) {
        val r = rooms[roomId] ?: return@synchronized
        if (!r.myWish) return@synchronized
        val media = r.myWishMedia.ifEmpty { "video" }
        val rate = if (media == "audio") AUDIO_RATE else VIDEO_RATE
        balance -= rate
        seatMe(r, media, rate)
    }
    private fun seatMe(r: Room, media: String, rate: Int) {
        val now = System.currentTimeMillis()
        r.myRole = "cohost"; r.myWish = false; r.mySeatMedia = media; r.mySeatRate = rate; r.myPaidUntil = now + 60_000
        r.myMuted = false; r.myCamOff = media == "audio"
        r.wish.removeAll { it.optString("user_id") == "me" }
        r.cohosts.add(JSONObject().put("user_id", "me").put("profile_id", "p_me").put("name", "Vikas").put("photo", pic("Vikas")).put("gender", "m")
            .put("muted", false).put("host_muted", false).put("cam_off", media == "audio").put("agora_uid", uid("me")).put("media", media).put("paid", rate > 0))
        r.msgs.add(msg(r, "cohost", "me", "Vikas", if (media == "audio") "joined on audio" else "joined on video", now))
    }

    // the viewer cap (owner, 7 Dec 2026 — the Live fund): 27 per paid video seat + 11 per paid audio seat + up to 30 from the fund
    private fun capOf(r: Room) = 30 + r.cohosts.sumOf { c -> if (c.optBoolean("paid")) (if (c.optString("media") == "audio") 11 else 20).toInt() else 0 }
    private fun showRoom(r: Room): JSONObject {
        val o = JSONObject().put("id", r.id).put("code", r.code).put("name", r.name).put("category", r.category).put("language", r.language)
            .put("description", r.description).put("mode", r.mode).put("audio_only", r.audioOnly).put("live", r.live).put("live_since", iso(t0 - 25 * 60_000)).put("session_id", "s_${r.id}")
            .put("viewers", if (r.live) r.viewers else 0).put("level", r.level).put("created_date", "2026-08-14T10:00:00.000Z").put("total_visits", 18420)
            .put("host", JSONObject().put("user_id", r.hostId).put("profile_id", "p_${r.hostId}").put("name", r.hostName).put("photo", pic(r.hostName)).put("gender", "").put("verified", true))
            .put("demo", r.id == "v10" && demoSeeded)
        if (r.mode != "audio") o.put("cap", capOf(r)).put("seats_taken", r.cohosts.size).put("full", r.live && r.full)
        return o
    }

    private fun ok(o: JSONObject = JSONObject()) = Api.Result(200, o.put("ok", true), null)
    private fun fail(status: Int, error: String, extra: JSONObject = JSONObject()) = Api.Result(status, extra.put("error", error), error)

    fun handle(name: String, p: JSONObject): Api.Result {
        val action = p.optString("action")
        synchronized(calls) {
            calls.add(if (name == "liveRoom") action else name)
            bodies.add("${if (name == "liveRoom") action else name} $p")
        }
        Thread.sleep(110) // a little network time
        return synchronized(this) { answer(name, action, p) }
    }

    private fun answer(name: String, action: String, p: JSONObject): Api.Result {
        val now = System.currentTimeMillis()
        when (name) {
            "liveRoomToken" -> {
                val r = rooms[p.optString("room_id")]
                if (r?.id == "voice1") return Api.Result(200, JSONObject().put("ok", true).put("enabled", true).put("app_id", "0123456789abcdef0123456789abcdef")
                    .put("token", JSONObject.NULL).put("channel", "tf_voice1").put("uid", uid("me")).put("role", if (r.myRole == "cohost") "host" else "audience"), null)
                return Api.Result(200, JSONObject().put("ok", true).put("enabled", false), null)
            }
            // (Cloudflare: a pretend room sends no real video — the phone stops trying quietly)
            "liveRtc" -> return if (action == "fail") ok() else fail(403, "pretend room: no live video")
            "getWallet" -> return ok(JSONObject().put("wallet", JSONObject().put("coins", balance).put("earned_coins", 0)))
            "moderateUser" -> return ok()
            // a member's profile (the host's profile in Live: Followers · Following · photos)
            "follow" -> return if (p.optString("action") == "profile") ok(JSONObject().put("profile", JSONObject().put("user_id", p.optString("user_id")).put("name", "Riya Sharma")
                .put("followers", 1287).put("following", 312).put("photo", pic("Riya Sharma"))
                .put("photos", JSONArray().put(JSONObject().put("uri", pic("Riya photo 1"))).put(JSONObject().put("uri", pic("Riya photo 2"))).put(JSONObject().put("uri", pic("Riya photo 3"))))))
                else ok()
            "reconnect" -> return ok(JSONObject().put("match_id", "mt_${p.optString("other_user_id")}").put("open", true))
            "upload" -> return Api.Result(200, JSONObject().put("file_uri", "private/report_${now}.png"), null)
        }
        if (name != "liveRoom") return fail(404, "unknown function")
        when (action) {
            "home" -> {
                val list = JSONArray()
                rooms.values.filter { it.live && it.id !in setOf("voice1") }.forEach { list.put(showRoom(it).put("followed", it.followed)) }
                val h1 = rooms["h1"]!!
                return ok(JSONObject().put("rooms", list).put("thumbnail_upload", true).put("audio_only_live", true).put("can_host", true).put("my_room", showRoom(h1)).put("is_admin", true)
                    .put("categories", JSONArray(listOf("Chat", "Music", "Friends", "Advice", "Fun")))
                    .put("languages", JSONArray(listOf("Hindi", "English", "Hinglish", "Punjabi", "Bengali")))
                    .put("fee", JSONObject().put("video", 90).put("audio", 10))
                    .put("me", JSONObject().put("user_id", "me").put("name", "Vikas").put("photo", pic("Vikas")).put("gender", "m"))
                    .put("seat_rates", JSONObject().put("video", VIDEO_RATE).put("audio", AUDIO_RATE))
                    .put("viewer_cap", JSONObject().put("base", 10).put("video", 30).put("audio", 12))
                    .put("super_chat", JSONObject().put("min", 10).put("max", 500)))
            }
            "demo_seed" -> { val was = demoSeeded; demoSeeded = true; return ok(if (was) JSONObject().put("already", 16) else JSONObject().put("created", 16)) }
            "demo_coins" -> { balance += 5000; return ok(JSONObject().put("balance", balance)) }
            "demo_host", "demo_clear" -> return ok(JSONObject().put("removed", 16))
            "go_live" -> {
                val h1 = rooms["h1"]!!
                h1.live = true; h1.myRole = "host"; h1.viewers = 1
                h1.audioOnly = p.optBoolean("audio_only"); h1.hostCamOff = h1.audioOnly
                h1.msgs.clear()
                h1.msgs.add(msg(h1, "system", "me", "Vikas", "Vikas started a ${if (p.optString("mode") == "audio") "voice" else "video"} live", now))
                h1.msgs.add(msg(h1, "wish", "u_Priya", "Priya", "wants a seat (video)", now))
                h1.msgs.add(msg(h1, "wish", "u_Sahil", "Sahil", "wants a seat (audio only)", now))
                return ok(JSONObject().put("room", showRoom(h1)))
            }
            "leaderboard" -> {
                val names = listOf("Sneha Kapoor", "Neha Singh", "Riya Sharma", "Aman Verma", "Tanya Arora", "Pooja Mehta", "Rohan Gupta", "Aarohi Jain", "Vikram Rao", "Simran Kaur", "Kavya Iyer", "Ishita Roy")
                val top = JSONArray()
                names.forEachIndexed { i, n ->
                    top.put(JSONObject().put("rank", i + 1).put("value", 48210 - i * 3650).put("room_id", if (i == 0) "v10" else "v1").put("room_name", "$n's Room").put("level", 18 - i)
                        .put("live", i < 3).put("user_id", "host_$i").put("profile_id", "").put("name", n).put("photo", pic(n)).put("verified", true))
                }
                val me = JSONObject().put("rank", 24).put("value", 1530).put("room_id", "h1").put("room_name", "Vikas ki Mehfil").put("level", 3).put("live", false)
                    .put("user_id", "me").put("profile_id", "").put("name", "Vikas").put("photo", pic("Vikas")).put("verified", true)
                return ok(JSONObject().put("period", p.optString("period", "week")).put("top", top).put("me", me))
            }
        }
        val r = rooms[p.optString("room_id")] ?: return fail(404, "This room doesn't exist any more.")
        val isHost = r.hostId == "me"
        when (action) {
            "join", "state" -> {
                if (r.kicked.contains("me")) return fail(403, "The host removed you from this live.")
                // the viewer cap is reached: nobody new comes in (watching stays free for those inside)
                if (action == "join" && r.live && r.full && !isHost) {
                    r.joinTries++
                    return fail(409, "room_full", JSONObject().put("reason", "This live is full right now (${capOf(r)} watching). Try again in a little while.").put("cap", capOf(r)).put("watching", capOf(r)))
                }
                // moved out by the host's round: the Live fund could not pay for more free watchers
                if (action == "state" && r.live && r.movedOut && !isHost)
                    return fail(403, "room_full", JSONObject().put("reason", "This live is full right now. Try again in a little while.").put("full", true))
                // a busy room: someone else writes, sends a gift or a like now and then
                if (action == "state" && r.live && r.id == "v1") {
                    val n = (now / 2000) % 6
                    if (n == 0L) r.msgs.add(msg(r, "text", "u_Priya", "Priya", "Kya baat hai 🔥", now).put("coins", 2))
                    if (n == 2L) r.msgs.add(msg(r, "gift", "u_Sahil", "Sahil", "sent Kiss", now).put("gift_id", "kiss").put("count", 1).put("to_name", r.hostName))
                    if (n == 3L) r.likesNext += 2
                }
                return state(r, action, p, now)
            }
            "leave" -> { if (isHost && r.live) r.live = false else if (r.myRole == "cohost") unseatMe(r); return ok() }
            "end" -> { r.live = false; return ok() }
            "users" -> {
                val list = JSONArray()
                list.put(JSONObject().put("user_id", r.hostId).put("profile_id", "p_${r.hostId}").put("name", r.hostName).put("photo", pic(r.hostName)).put("gender", "").put("role", "host")
                    .put("online", true).put("on_mic", !r.hostMuted).put("host_muted", false).put("media", "video"))
                r.cohosts.forEach { c -> list.put(JSONObject().put("user_id", c.optString("user_id")).put("profile_id", c.optString("profile_id")).put("name", c.optString("name")).put("photo", c.optString("photo"))
                    .put("gender", "").put("role", "cohost").put("online", true).put("on_mic", !c.optBoolean("muted")).put("host_muted", c.optBoolean("host_muted")).put("media", c.optString("media"))) }
                listOf("Arjun", "Mira", "Dev", "Zoya", "Ishaan", "Sara", "Priya").forEachIndexed { i, n ->
                    list.put(JSONObject().put("user_id", "u_$n").put("profile_id", "p_$n").put("name", n).put("photo", pic(n)).put("gender", "").put("role", "viewer")
                        .put("online", i % 4 != 3).put("on_mic", false).put("host_muted", false).put("media", ""))
                }
                if (!isHost && r.myRole != "cohost") list.put(JSONObject().put("user_id", "me").put("profile_id", "p_me").put("name", "Vikas").put("photo", pic("Vikas")).put("role", "viewer").put("online", true).put("on_mic", false))
                val online = (0 until list.length()).count { list.getJSONObject(it).optBoolean("online") }
                return ok(JSONObject().put("users", list).put("total", list.length()).put("online", online).put("hosts", 1 + r.cohosts.size))
            }
            "stats" -> {
                val week = p.optString("period") == "week"
                val chart = JSONArray()
                if (week) listOf("Thu", "Fri", "Sat", "Sun", "Mon", "Tue", "Wed").forEachIndexed { i, d -> chart.put(JSONObject().put("label", d).put("value", 320 + i * 41 + (i % 2) * 90)) }
                else for (h in 0 until 24) chart.put(JSONObject().put("label", h).put("value", if (h < 9) 0 else (40 + 380 * Math.max(0.0, Math.sin(((h - 6) / 24.0) * Math.PI * 2))).toInt()))
                return ok(JSONObject().put("period", if (week) "week" else "day").put("online", r.viewers).put("visits", if (week) 6120 else 914).put("total_visits", 18420)
                    .put("peak", if (week) 1380 else 812).put("avg_session_sec", 437).put("gifts", if (week) 2210 else 318).put("gift_coins", if (week) 64300 else 9120)
                    .put("live_minutes", if (week) 0 else 186).put("chart", chart))
            }
            "level" -> return ok(JSONObject().put("level", r.level).put("xp", 52450).put("level_xp", 50000).put("next_xp", 65000).put("max", false)
                .put("reward", "Gold Badge").put("next_reward", "Elite Badge").put("live_minutes", 6120).put("live_hours", 102).put("unique_visitors", 1730)
                .put("active_days", 24).put("week_days", 5).put("gift_total", 214500).put("respectful", true)
                .put("need", JSONObject().put("xp", 65000).put("days", 28).put("hours", 180).put("minutes", 10800).put("visitors", 2000)))
            "host_profile" -> return ok(JSONObject().put("room", showRoom(r)).put("level", r.level).put("bio", r.description.ifEmpty { "Fun talks, new friends and good music 💜" })
                .put("stats", JSONObject().put("online", r.viewers).put("total_visits", 18420).put("gifts", 2214).put("rating", 96).put("ratings", 311).put("followers", 1287))
                .put("followed", r.followed).put("hosting_since", "2026-08-14T10:00:00.000Z").put("mine", isHost))
            "follow" -> { r.followed = if (p.has("on")) p.optBoolean("on") else !r.followed; return ok(JSONObject().put("followed", r.followed)) }
            "rate" -> return if (isHost) fail(422, "You can't rate your own room.") else ok()
            "report" -> {
                if (p.optString("reason").isEmpty()) return fail(422, "Choose a reason.")
                if (p.optString("details").length < 10) return fail(422, "Please write what happened (at least 10 letters).")
                return ok()
            }
        }
        // actions that need you inside a live room
        if (!r.live) return fail(410, "This live has ended.")
        val video = r.mode != "audio"
        when (action) {
            "message" -> {
                val text = p.optString("text").trim()
                if (text.isEmpty()) return fail(422, "Type a message.")
                if (Regex("\\d{7,}").containsMatchIn(text)) return fail(422, "Phone numbers are not allowed.")
                // chat is free for everyone (owner, 7 Dec 2026)
                val m = msg(r, "text", "me", "Vikas", text, now).put("coins", 0)
                r.msgs.add(m)
                return ok(JSONObject().put("id", m.getString("id")).put("balance", balance))
            }
            "like" -> return ok()
            "gift" -> {
                val g = LK.gift(p.optString("gift_id")) ?: return fail(422, "Unknown gift.")
                val count = p.optInt("count", 1)
                val total = g.price.toLong() * count
                if (balance < total) return fail(402, "insufficient_coins", JSONObject().put("need", total).put("balance", balance))
                balance -= total
                val to = p.optString("to_user_id")
                val toName = if (to == r.hostId || to.isEmpty()) r.hostName else r.cohosts.firstOrNull { it.optString("user_id") == to }?.optString("name") ?: return fail(422, "Gifts can go to the host or a guest on a seat.")
                r.msgs.add(msg(r, "gift", "me", "Vikas", "sent ${g.name}", now).put("gift_id", g.id).put("count", count).put("to_name", toName))
                return ok(JSONObject().put("balance", balance))
            }
            "super_chat" -> {
                if (!video) return fail(422, "Super Chat is for video lives.")
                if (isHost) return fail(422, "You are the host.")
                val amount = p.optInt("amount")
                if (amount < 10 || amount > 500) return fail(422, "A Super Chat is 10 to 500 coins.")
                val text = p.optString("text").trim()
                val t = tierOf(amount)
                if (text.isEmpty()) return fail(422, "Write your message.")
                if (text.length > t.third) return fail(422, "Up to ${t.third} letters for $amount coins.")
                if (balance < amount) return fail(402, "insufficient_coins", JSONObject().put("need", amount).put("balance", balance))
                balance -= amount
                val m = sc(r, "Vikas", amount, text, now, "me")
                r.msgs.add(m)
                return ok(JSONObject().put("id", m.getString("id")).put("balance", balance).put("pin_until", m.getString("until")).put("tier", t.first))
            }
            "wish" -> {
                if (isHost) return fail(422, "You are the host.")
                if (p.optBoolean("on", true)) {
                    if (r.myRole == "cohost") return fail(422, "You are already on a seat.")
                    if (video && r.cohosts.size >= SEATS) return fail(409, "All $SEATS seats are taken. Try again when one is free.")
                    val media = if (video && p.optString("media") == "audio") "audio" else "video"
                    val rate = if (media == "audio") AUDIO_RATE else VIDEO_RATE
                    if (video && balance < rate) return fail(402, "insufficient_coins", JSONObject().put("need", rate).put("balance", balance))
                    r.myWish = true; r.myWishMedia = media
                    r.wish.removeAll { it.optString("user_id") == "me" }
                    r.wish.add(wishOf("Vikas", 0, media, "m").put("user_id", "me"))
                    r.msgs.add(msg(r, "wish", "me", "Vikas", if (media == "audio") "wants a seat (audio only)" else "wants a seat (video)", now))
                    return ok(JSONObject().put("wish", true))
                }
                r.myWish = false; r.myWishMedia = ""
                r.wish.removeAll { it.optString("user_id") == "me" }
                return ok(JSONObject().put("wish", false))
            }
            "seat_accept" -> {
                if (!isHost) return fail(403, "Only the host can add people to the seats.")
                if (r.cohosts.size >= SEATS) return fail(409, "All $SEATS seats are taken.")
                val w = r.wish.firstOrNull { it.optString("user_id") == p.optString("user_id") } ?: return fail(404, "This person is not asking for a seat any more.")
                r.wish.remove(w)
                val media = w.optString("media", "video")
                val n = w.optString("name")
                r.cohosts.add(guest(n, media, gender = w.optString("gender")))
                r.msgs.add(msg(r, "cohost", w.optString("user_id"), n, if (media == "audio") "joined on audio" else "joined on video", now))
                return ok(JSONObject().put("seated", true).put("media", media).put("rate", if (w.optString("gender") == "f") 0 else if (media == "audio") AUDIO_RATE else VIDEO_RATE))
            }
            "seat_reject" -> {
                if (!isHost) return fail(403, "Only the host can do this.")
                r.wish.removeAll { it.optString("user_id") == p.optString("user_id") }
                return ok()
            }
            "spotlight" -> {
                if (!isHost) return fail(403, "Only the host can do this.")
                val id = p.optString("user_id")
                if (id.isEmpty()) { r.spotlight = ""; return ok() }
                val c = r.cohosts.firstOrNull { it.optString("user_id") == id } ?: return fail(404, "This person is not on a seat.")
                if (c.optString("media") == "audio") return fail(422, "Audio-only guests stay in their small box.")
                r.spotlight = id
                return ok()
            }
            "camera" -> {
                val off = p.optBoolean("off")
                if (isHost) { r.hostCamOff = off; return ok() }
                if (r.myRole != "cohost") return fail(422, "You are not on a seat.")
                if (r.mySeatMedia == "audio" && !off) return fail(422, "You joined on audio only.")
                r.myCamOff = off
                r.cohosts.firstOrNull { it.optString("user_id") == "me" }?.put("cam_off", off)
                return ok()
            }
            "cohost_leave" -> {
                if (r.myRole == "cohost") unseatMe(r)
                r.msgs.add(msg(r, "system", "me", "Vikas", "Vikas left the seat", now))
                return ok()
            }
            "cohost_remove", "kick" -> {
                if (!isHost) return fail(403, "Only the host can do this.")
                val t = p.optString("user_id")
                val c = r.cohosts.firstOrNull { it.optString("user_id") == t }
                r.cohosts.removeAll { it.optString("user_id") == t }
                if (r.spotlight == t) r.spotlight = ""
                r.msgs.add(msg(r, "system", "me", "Vikas", if (action == "kick") "${c?.optString("name") ?: "Someone"} was removed by the host" else "${c?.optString("name") ?: "Someone"} was moved off the seat", now))
                return ok()
            }
            "mute" -> {
                val target = p.optString("user_id", "me").ifEmpty { "me" }
                val muted = p.optBoolean("muted")
                if (target == "me") {
                    if (r.myHostMuted && !muted) return fail(403, "The host muted you.")
                    if (isHost) r.hostMuted = muted else { r.myMuted = muted; r.cohosts.firstOrNull { it.optString("user_id") == "me" }?.put("muted", muted) }
                } else {
                    if (!isHost) return fail(403, "Only the host can mute others.")
                    val c = r.cohosts.firstOrNull { it.optString("user_id") == target } ?: return fail(404, "This person isn't on a seat.")
                    c.put("host_muted", muted).put("muted", muted || c.optBoolean("muted"))
                }
                return ok()
            }
        }
        return fail(400, "Unknown action.")
    }

    private fun unseatMe(r: Room) {
        r.myRole = "viewer"; r.myMuted = true; r.myCamOff = true; r.mySeatMedia = ""; r.mySeatRate = 0; r.myPaidUntil = 0L
        r.cohosts.removeAll { it.optString("user_id") == "me" }
        if (r.spotlight == "me") r.spotlight = ""
    }

    private fun state(r: Room, action: String, p: JSONObject, now: Long): Api.Result {
        val isHost = r.hostId == "me"
        val live = r.live
        val video = r.mode != "audio"
        val since = DK.ms(p.optString("since"))
        val msgs = JSONArray()
        if (live) {
            val list = if (since > 0) r.msgs.filter { DK.ms(it.optString("at")) > since } else r.msgs.takeLast(30)
            list.forEach { msgs.put(it) }
        }
        val likes = if (live && since > 0) r.likesNext else 0
        val hostO = JSONObject().put("user_id", r.hostId).put("profile_id", "p_${r.hostId}").put("name", r.hostName).put("photo", pic(r.hostName)).put("gender", "").put("verified", true)
            .put("muted", r.hostMuted).put("cam_off", !video || r.hostCamOff).put("agora_uid", uid(r.hostId)).put("online", live)
        val co = JSONArray(); if (live) r.cohosts.take(if (video) SEATS else 5).forEach { co.put(it) }
        val wish = JSONArray(); if (live) r.wish.forEach { wish.put(it) }
        val seated = r.myRole == "cohost"
        val me = JSONObject().put("user_id", "me").put("role", if (isHost) "host" else r.myRole).put("in_room", true).put("muted", if (isHost) r.hostMuted else r.myMuted)
            .put("host_muted", r.myHostMuted).put("cam_off", if (isHost) r.hostCamOff else r.myCamOff).put("agora_uid", uid("me")).put("name", "Vikas").put("photo", pic("Vikas"))
            .put("seat_media", if (seated) r.mySeatMedia else "").put("seat_rate", if (seated) r.mySeatRate else 0)
            .put("paid_until", if (seated) iso(r.myPaidUntil) else "").put("seat_end", "")
        if (live) me.put("wish", r.myWish && r.myRole == "viewer").put("invited", false).put("wish_media", if (r.myWish && r.myRole == "viewer") r.myWishMedia else "")
        val out = JSONObject().put("ok", true).put("now", iso(now)).put("ended", !live).put("likes", likes)
            .put("room", showRoom(r)).put("host", hostO).put("cohosts", co).put("me", me).put("messages", msgs)
            .put("fee", if (video) 90 else 10).put("seats_left", if (live) Math.max(0, (if (video) 3 else 5) - r.cohosts.size) else 0)
            .put("wishlist", wish)
        if (live && video) {
            val pins = JSONArray()
            r.msgs.filter { it.optString("kind") == "sc" && DK.ms(it.optString("until")) > now }.takeLast(6).reversed().forEach { m ->
                pins.put(JSONObject().put("id", m.getString("id")).put("user_id", m.optString("user_id")).put("name", m.optString("name")).put("photo", m.optString("photo"))
                    .put("amount", m.optInt("coins")).put("text", m.optString("text")).put("at", m.optString("at")).put("until", m.optString("until")).put("tier", tierOf(m.optInt("coins")).first))
            }
            out.put("spotlight", if (r.cohosts.any { it.optString("user_id") == r.spotlight }) r.spotlight else "")
                .put("pins", pins).put("cap", capOf(r)).put("watching", Math.max(0L, r.viewers - 1 - r.cohosts.size))
                .put("rates", JSONObject().put("video", VIDEO_RATE).put("audio", AUDIO_RATE)).put("free_seat", false)
                .put("super_chat", JSONObject().put("min", 10).put("max", 500))
        }
        if (action == "join") out.put("blocked", JSONArray()).put("followed", r.followed)
        return Api.Result(200, out, null)
    }
}
