package app.truefind.android

import androidx.core.graphics.createBitmap
import androidx.core.graphics.get

import android.graphics.Bitmap
import org.json.JSONArray
import org.json.JSONObject

/**
 * Test mode only (emulator screenshots on GitHub, never in the real app):
 * the native screens get made-up answers instead of the Base44 backend,
 * so every screen can be opened and photographed without logging in.
 */
object Demo {
    /** test pictures only: every answer comes very late, so the loading outlines can be seen */
    @Volatile var slow = false

    @Volatile var on = false
    /** test walk "homeidle" (10 Dec 2026): Home's Live box with people live, as on the owner's phone */
    @Volatile var liveHome = false
    @Volatile var liveCrowd = false
    fun liveHomeData(): JSONObject {
        val names = listOf("Aarohi Jain", "Aman Verma", "Rohan Gupta", "Pooja Mehta", "Arjun Malik", "Neha Arora", "Kabir Singh", "Simran Kaur", "Varun Rao")
        val rooms = org.json.JSONArray()
        names.forEachIndexed { i, n ->
            rooms.put(JSONObject().put("id", "lv$i").put("name", "Late Night Talks").put("mode", "video").put("live", true).put("viewers", 40 - i)
                .put("level", 1).put("language", "Hindi").put("category", "Chat").put("demo", true)
                .put("host", JSONObject().put("name", n).put("user_id", "u$i").put("photo", "")))
        }
        // (speed test "homeidle": a full house — 24 rooms of each kind)
        if (liveCrowd) return JSONObject().put("can_host", true).put("rooms", org.json.JSONArray().apply {
            for (k in 0 until 48) put(JSONObject().put("id", "lv$k").put("name", if (k % 2 == 0) "Late Night Talks" else "Sing with me").put("mode", "video").put("live", true)
                .put("viewers", 60 - k).put("level", 1).put("category", if (k % 2 == 0) "Chat" else "Music").put("host", JSONObject().put("name", names[k % names.size]).put("user_id", "u$k").put("photo", "")))
        })
        for (i in 5 until names.size) rooms.getJSONObject(i).put("name", "Sing with me").put("category", "Music")
        // (the faces the server's answer gets in Api.call: without this the test pictures showed grey figures)
        return JSONObject().put("rooms", rooms).put("can_host", true).also { MemberPortraits.resolve("liveRoom", it) }
    }
    /** … and three dances (the Live Dance card) */
    fun danceHomeData(): JSONObject {
        val rooms = org.json.JSONArray()
        (if (liveCrowd) (0 until 24).map { "Dancer $it" } else listOf("Tanvi Shah", "Meher Gill", "Ishita Roy", "Karan Dev", "Riya Sen", "Nikhil Jha")).forEachIndexed { i, n ->
            rooms.put(JSONObject().put("id", "dn$i").put("mode", "solo").put("title", "Dance").put("live", true).put("viewers", 20 - i)
                .put("host", JSONObject().put("name", n).put("user_id", "d$i").put("photo", "")))
        }
        return JSONObject().put("rooms", rooms).also { MemberPortraits.resolve("liveDance", it) }
    }
    var premium = false          // the made-up user has a Reconnect plan
    var girl = false              // the made-up user is a girl (sees boys)
    var admin = false             // test runs only: the made-up user is an admin (his Settings, 14 Dec 2026)
    var noBlur = false            // test runs only: compare speed without the side-card blur
    var noChats = false           // test runs only: no chats yet (the empty Chats page)
    var notJoined = false         // test runs only: not a member of Reconnect yet (the Join card)
    var tfChat = false            // test runs only: the chats are True Find's own (they keep the pink look)
    // test runs only (owner, 7 Dec 2026: Reconnect is paid with True Find coins; free coins work only on voice calls)
    var coinsPaid = 200           // the made-up user's bought coins
    var coinsFree = 10            // … and free coins
    var freeLimit = false         // today's 3 free chats are used up (Chat on Home → the plan card)
    /** test pictures: Riya's chat started from Home's Chat (no call before it) */
    var homeChat = false

    private val girls = listOf("Anvi" to "Rohtak", "Simran" to "Delhi", "Kavya" to "Jaipur", "Riya" to "Hisar", "Meher" to "Chandigarh", "Ishita" to "Noida", "Pooja" to "Panipat")
    private val boys = listOf("Aarav" to "Rohtak", "Rohan" to "Delhi", "Kabir" to "Jaipur", "Arjun" to "Hisar", "Karan" to "Chandigarh")
    private val stateOf = mapOf("Rohtak" to "Haryana", "Delhi" to "Delhi", "Jaipur" to "Rajasthan", "Hisar" to "Haryana", "Chandigarh" to "Chandigarh", "Noida" to "Uttar Pradesh", "Panipat" to "Haryana")

    private fun iso(minAgo: Long) = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US)
        .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date(System.currentTimeMillis() - minAgo * 60000))

    private fun person(i: Int, g: Boolean): JSONObject {
        val (n, c) = (if (g) girls else boys)[i % (if (g) girls else boys).size]
        return JSONObject().put("id", "demo-${if (g) "g" else "b"}$i").put("user_id", "demo-u$i").put("name", "$n Sharma").put("age", 20 + (i * 3) % 8)
            .put("gender", if (g) "female" else "male").put("city", c).put("state", stateOf[c]).put("online", i % 5 != 4).put("verified", true)
            .put("last_active", iso((i * 7).toLong())).put("bio", "Love long drives, chai and good music. Here for good conversations.")
            .put("interests", JSONArray(listOf("Music", "Travel", "Movies"))).put("profession", "Teacher").put("height", "5'4\"")
    }
    private fun people(): JSONArray { val a = JSONArray(); for (i in 0 until if (girl) 5 else 7) a.put(person(i, !girl)); return a }

    /** Reconnect's own demo profiles (SdDemo, "demo-sd-…") show their 3D faces, also in test mode */
    private fun own(id: String) = !id.startsWith("demo") || id.startsWith("demo-sd-")

    fun face(p: JSONObject?): Bitmap? {
        val id = p?.optString("id").orEmpty()
        if (!on || own(id)) return null
        return AvatarArt.forKey(id, isGirl(p, id), Ui.dpi(360f), round = false)
    }

    /** a demo "photo" shaped like the place it is shown in (portrait cards, stories): the face in the middle, its background around it */
    private val portraits = HashMap<String, Bitmap>()
    fun portrait(key: String, girl: Boolean, w: Int, h: Int): Bitmap = portraits.getOrPut("$key|$girl|$w|$h") {
        val sq = AvatarArt.forKey(key, girl, w, round = false)
        val out = createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(out)
        c.drawColor(sq[2, 2])
        c.drawBitmap(sq, 0f, (h - w) * 0.55f, null)
        out
    }
    fun cover(p: JSONObject?, w: Int, h: Int): Bitmap? {
        val id = p?.optString("id").orEmpty()
        if (!on || own(id) || w <= 0 || h <= 0) return null
        return portrait(id, isGirl(p, id), w, h)
    }

    /** a demo face, already round, at the size it is shown (cached) */
    fun round(p: JSONObject?, sizePx: Int): Bitmap? {
        val id = p?.optString("id").orEmpty().ifEmpty { p?.optString("profile_id").orEmpty() }
        if (!on || own(id)) return null
        return AvatarArt.forKey(id, isGirl(p, id), sizePx.coerceAtLeast(48), round = true)
    }

    private fun isGirl(p: JSONObject?, id: String): Boolean { val g = SdRules.sexOf(p); return if (g.isNotEmpty()) g != "m" else !id.startsWith("demo-b") }

    // ── more people, all over India (the Online Map) ──
    private val farGirls = listOf("Aditi", "Sneha", "Priya", "Nisha", "Tanvi", "Ananya", "Diya", "Sara", "Zoya", "Aisha", "Pallavi", "Shruti")
    private val farBoys = listOf("Vivaan", "Aditya", "Ishaan", "Reyansh", "Dev", "Yash", "Rahul", "Nikhil", "Sahil", "Varun", "Manav", "Harsh")
    private val farCities = listOf("Mumbai" to "Maharashtra", "Bengaluru" to "Karnataka", "Kolkata" to "West Bengal", "Chennai" to "Tamil Nadu", "Hyderabad" to "Telangana",
        "Pune" to "Maharashtra", "Ahmedabad" to "Gujarat", "Lucknow" to "Uttar Pradesh", "Patna" to "Bihar", "Bhopal" to "Madhya Pradesh", "Guwahati" to "Assam", "Kochi" to "Kerala")
    private fun far(i: Int, g: Boolean): JSONObject {
        val (c, st) = farCities[i % farCities.size]
        val on = i % 3 != 2
        return JSONObject().put("id", "demo-${if (g) "g" else "b"}${20 + i}").put("user_id", "demo-u${20 + i}")
            .put("name", "${(if (g) farGirls else farBoys)[i % 12]} ${listOf("Patel", "Reddy", "Das", "Nair", "Iyer", "Khan")[i % 6]}").put("age", 21 + (i * 5) % 9)
            .put("gender", if (g) "female" else "male").put("city", c).put("state", st).put("online", on).put("verified", true)
            .put("last_active", iso(if (on) 1L else (95 + i * 41).toLong())).put("bio", "Coffee, books and weekend trips. Say hi!")
            .put("interests", JSONArray(listOf("Travel", "Food", "Dance"))).put("profession", "Designer").put("height", "5'5\"")
    }
    private fun mapPeople(): JSONArray {
        val a = people()
        for (i in 0 until 12) a.put(far(i, !girl))
        // the people you're chatting with show a little chat bubble on their pin
        for (k in 0 until a.length()) a.optJSONObject(k)?.let { p -> if (p.optString("id").endsWith("1") || p.optString("id").endsWith("20")) p.put("chatting", true) }
        return a
    }
    private fun byId(id: String): JSONObject? {
        for (g in listOf(true, false)) { for (i in 0 until 7) person(i, g).let { if (it.optString("id") == id) return it }; for (i in 0 until 12) far(i, g).let { if (it.optString("id") == id) return it } }
        return null
    }

    // ── chats ──
    /** [mineR] / [theirR]: my / their reaction on it; [edited]; [reply]: the index of the line it answers (1 Dec) */
    /** test only (set chatfx): chat m1 is a long chat */
    @Volatile var bigChat = false
    private class Line(val minAgo: Long, val mine: Boolean, val text: String = "", val gif: String = "", val mineR: String = "", val theirR: String = "",
                       val edited: Boolean = false, val reply: Int = -1)
    private fun chatOther(id: String): JSONObject? = when (id) {
        "m1" -> person(1, !girl); "m2" -> far(0, !girl); "m3" -> person(2, !girl); "m4" -> far(4, !girl); "m5" -> person(4, !girl); "m6" -> person(3, !girl); "m7" -> person(0, !girl); "m8" -> person(5, !girl); else -> null
    }
    private fun lines(id: String, first: String): List<Line> = when (id) {
        // (1 Dec, like Instagram: big emojis without a bubble — up to 5; more than 5 in a bubble; reactions; a reply; an edit)
        "m1" -> listOf(Line(1560, false, "Hi! 👋"), Line(1555, true, "Hey $first! Kaise ho?"), Line(1550, false, "Main theek hoon. Aap kahan se ho?"),
            Line(1546, true, "Rohtak se. Weekend pe Delhi aata hoon 🙂"), Line(1540, true, gif = "rose"), Line(1538, false, "Aww, thank you 🌻"),
            Line(50, false, "Aaj ka din kaisa tha?"), Line(45, true, "Achha tha! Office ke baad gym gaya", theirR = "👍"), Line(44, false, gif = "hug"),
            Line(9, true, "😂😂"), Line(8, false, "❤️"), Line(7, false, "🌸🌸🌸🌸🌸🌸🌸"),
            Line(6, false, "Kal coffee pe milte hain? ☕", mineR = "❤️"), Line(2, true, "Haan, pakka! 😊 5 baje?", edited = true, reply = 12))
        "m3" -> listOf(Line(200, true, "Hi $first"), Line(185, false, "Good night 🌙"))
        else -> if (id in rcStarted) listOf(Line(0, true, "Hi 👋")) else emptyList()
    }
    private fun messages(id: String): JSONArray {
        val o = chatOther(id) ?: return JSONArray()
        val ou = o.optString("user_id"); val first = o.optString("name").substringBefore(" ")
        // (test set chatfx: a long chat, 100 older messages more, as a real chat that has gone on for days;
        //  all inside the 3 days a chat keeps — ChatKeep — so the speed test still opens all 100)
        val all = lines(id, first) + (if (bigChat && id == "m1") (0 until 100).map { k -> Line(1600L + k * 25, k % 3 == 0, if (k % 7 == 0) "😂😂" else "Purani baat ${k + 1} — kal kya kiya?") } else emptyList())
        val a = JSONArray()
        for ((k, l) in all.withIndex()) a.put(JSONObject().put("id", "msg-$id-$k").put("match_id", id).put("from_user_id", if (l.mine) "demo-me" else ou).put("to_user_id", if (l.mine) ou else "demo-me")
            .put("kind", if (l.gif.isNotEmpty()) "gif" else "text").put("text", l.text).put("gif_id", l.gif).put("created_date", iso(l.minAgo)).put("read", !l.mine || k < all.size - 1)
            .put("sender_reaction", if (l.mine) l.mineR else l.theirR).put("receiver_reaction", if (l.mine) l.theirR else l.mineR)
            .apply {
                // (like the server: a message never edited has edited_at = null)
                put("edited_at", if (l.edited) iso(l.minAgo - 1) else JSONObject.NULL)
                all.getOrNull(l.reply)?.let { q -> put("reply_to", JSONObject().put("id", "msg-$id-${l.reply}").put("from_user_id", if (q.mine) "demo-me" else ou)
                    .put("kind", if (q.gif.isNotEmpty()) "gif" else "text").put("text", q.text.take(140)).put("gif_id", q.gif)) }
            })
        return a
    }
    // ── Reconnect (owner, 30 Nov): the people you talked to on calls — open chats, locked ones, and one you only called ──
    private class RcCall(val minAgo: Long, val type: String, val status: String, val sec: Int, val mine: Boolean)
    private fun rcCalls(id: String): List<RcCall> = when (id) {
        // (newest first) every way a call can end, for the chat's call bubbles (owner, 30 Nov): talked — green;
        // no answer, declined — red; their call not picked up — amber
        "m1" -> listOf(RcCall(4, "voice", "ended", 125, true), RcCall(12, "voice", "ended", 36, false), RcCall(26, "video", "missed", 0, false),
            RcCall(33, "voice", "declined", 0, true), RcCall(38, "voice", "missed", 0, true), RcCall(180, "voice", "ended", 720, true), RcCall(1530, "video", "ended", 310, false))
        "m6" -> if (homeChat) emptyList() else listOf(RcCall(1, "voice", "ended", 720, true), RcCall(2900, "video", "ended", 190, false))
        "m2" -> listOf(RcCall(120, "voice", "missed", 0, false))
        "m3" -> listOf(RcCall(1500, "video", "ended", 240, false))
        "m4" -> listOf(RcCall(1450, "video", "missed", 0, true))
        "m5" -> listOf(RcCall(4300, "voice", "ended", 260, true))
        // (two more people nobody reconnected with: their requests wait with Riya's — owner, 24 Dec 2026)
        "m7" -> listOf(RcCall(95, "video", "ended", 340, false))
        "m8" -> listOf(RcCall(1500, "voice", "ended", 65, true))
        else -> emptyList()
    }
    private fun rcCallJson(id: String, c: RcCall, k: Int) = JSONObject().put("id", "call-$id-$k").put("type", c.type).put("status", c.status).put("seconds", c.sec)
        .put("at", iso(c.minAgo)).put("started_at", if (c.sec > 0) iso(c.minAgo + c.sec / 60) else "").put("mine", c.mine)
    /** test runs only: the chats opened (reconnected) here, the ones deleted from the list, and whether Riya's chat was made yet */
    private val rcOpened = HashSet<String>()
    private val rcHidden = HashSet<String>()
    @Volatile private var rcMade = false
    /** the requests reconnected here ("Hi 👋" sent), and the calls nobody reconnected after (the requests) */
    private val rcStarted = HashSet<String>()
    private val rcAsks = listOf("m6", "m7", "m8")
    // (a girl: Reconnect is free — every chat of hers is open; owner, 2 Dec 2026)
    private fun rcOpen(id: String) = girl || id in rcOpened || id == "m1" || id == "m3"
    /** a boy's free messages left in a chat he hasn't reconnected (2: none sent yet) */
    private fun rcFree(id: String) = if (rcOpen(id)) 0 else maxOf(0, 2 - rcFreeSent.count { it == id })
    private val rcFreeSent = ArrayList<String>()
    /** today's 3 free chats used up (owner, 7 Dec 2026), and none of them was this one */
    private fun noFreeHere(id: String) = freeLimit && !premium && !rcOpen(id) && rcFreeSent.none { it == id }
    private fun chat(id: String): JSONObject? {
        val o = chatOther(id) ?: return null
        val m = messages(id); val last = m.optJSONObject(m.length() - 1)
        val unread = when (id) { "m1" -> 0; "m3" -> 1; else -> 0 }
        val call = rcCalls(id).firstOrNull()?.let { rcCallJson(id, it, 0) }
        val msgAt = last?.optString("created_date").orEmpty()
        val at = listOfNotNull(msgAt.takeIf { it.isNotEmpty() }, call?.optString("at")).maxOrNull() ?: iso(5000)
        return JSONObject().put("match_id", id).put("app", if (tfChat) "truefind" else "secret")
            .put("other", JSONObject().put("name", o.optString("name")).put("photo", "").put("photo_thumb", "").put("profile_id", o.optString("id")).put("user_id", o.optString("user_id"))
                .put("verified", true).put("online", o.optBoolean("online")).put("last_active", o.optString("last_active")).put("age", o.optInt("age")).put("gender", o.optString("gender")))
            .put("last_message", last).put("last_message_at", at).put("unread_count", unread).put("unread", unread)
            .put("last", if (last == null) JSONObject.NULL else JSONObject().put("text", if (last.optString("kind") == "gif") "🎁 Gift" else last.optString("text"))
                .put("mine", last.optString("from_user_id") == "demo-me").put("at", msgAt).put("read", last.optBoolean("read")))
            .put("open", rcOpen(id)).put("free_left", if (noFreeHere(id)) 0 else rcFree(id)).put("free_limit", noFreeHere(id))
            .put("opened_by", when { id == "m3" -> "them"; rcOpen(id) -> "me"; else -> "" })
            .put("last_call", call ?: JSONObject.NULL).put("pinned", false).put("typing", false)
    }
    /** Reconnect's own answers (getChats with our calls, reconnect, the plan) — also while the Home test answers are on */
    fun reconnectAnswer(name: String, payload: JSONObject): Api.Result? {
        fun ok(d: JSONObject) = Api.Result(200, d, null)
        return when (name) {
            "getChats" -> {
                val only = payload.optString("match_id")
                val ids = if (noChats) emptyList() else (if (homeChat) listOf("m6") else rcAsks).plus(listOf("m1", "m2", "m3", "m4", "m5")).filter { it !in rcHidden }
                val rows = ids.filter { only.isEmpty() || it == only }.mapNotNull { id ->
                    val c = chat(id) ?: return@mapNotNull null
                    // Riya: only our call so far — no chat yet (until it is opened)
                    if (id in rcAsks && id !in rcStarted && !(id == "m6" && rcMade) && !homeChat) {
                        if (only.isNotEmpty() || !payload.optBoolean("with_calls")) null else c.put("match_id", "").put("ask", rcCallJson(id, rcCalls(id).first(), 0))
                    } else c
                }.sortedByDescending { it.optString("last_message_at") }
                ok(JSONObject().put("chats", JSONArray(rows)))
            }
            "getRequestCredits" -> {
                val left = if (premium) maxOf(0, 5 - rcOpened.size) else 0
                ok(JSONObject().put("credits", JSONObject().put("available_request_credits", left))
                    .put("plan", if (premium) JSONObject().put("active", true).put("key", "week").put("name", "Weekly").put("until", iso(-5 * 24 * 60)) else JSONObject().put("active", false))
                    .put("member", JSONObject().put("verified", true).put("free", false).put("gender", if (girl) "f" else "m")).put("intro", JSONObject().put("available", !premium).put("coins", 5).put("credits", 1))
                    // the plans in coins and the coins to pay with (owner, 7 Dec 2026)
                    .put("plans", JSONArray(WData.PLANS.map { pl -> JSONObject().put("key", pl.key).put("name", pl.name).put("coins", pl.coins).put("credits", pl.credits).put("days_text", pl.days).apply { pl.tag?.let { put("tag", it) } } }))
                    .put("coins", JSONObject().put("total", coinsPaid + coinsFree).put("paid", coinsPaid).put("free", coinsFree)))
            }
            // a plan with coins in one tap (owner, 7 Dec 2026): bought coins only
            "buyReconnectPlan" -> {
                val pl = WData.PLANS.firstOrNull { it.key == payload.optString("plan") }
                when {
                    pl == null -> Api.Result(400, JSONObject().put("error", "unknown_plan"), "unknown_plan")
                    coinsPaid < pl.coins -> Api.Result(402, JSONObject().put("error", "insufficient_coins").put("need", pl.coins).put("coins", coinsPaid + coinsFree).put("paid_coins", coinsPaid).put("free_coins", coinsFree)
                        .put("message", "You need ${pl.coins} coins for the ${pl.name} plan. Add coins in your Wallet."), "insufficient_coins")
                    else -> {
                        coinsPaid -= pl.coins; premium = true
                        ok(JSONObject().put("ok", true).put("plan", pl.key).put("name", pl.name).put("coins", pl.coins).put("credits_added", pl.credits).put("credits", pl.credits)
                            .put("wallet", JSONObject().put("coins", coinsPaid + coinsFree).put("free_coins", coinsFree).put("paid_coins", coinsPaid)))
                    }
                }
            }
            "reconnect" -> {
                val action = payload.optString("action")
                val id = payload.optString("match_id").ifEmpty { rcAsks.firstOrNull { chatOther(it)?.optString("user_id") == payload.optString("other_user_id") } ?: "" }
                when (action) {
                    "open" -> { if (id == "m6") rcMade = true; ok(JSONObject().put("ok", true).put("match_id", id).put("open", rcOpen(id)).put("credits", if (premium) maxOf(0, 5 - rcOpened.size) else 0).put("free_left", rcFree(id))) }
                    "unlock" -> when {
                        rcOpen(id) -> ok(JSONObject().put("ok", true).put("match_id", id).put("open", true).put("already", true))
                        !premium -> Api.Result(402, JSONObject().put("error", "plan_required").put("message", "Take a Reconnect plan to reconnect.").put("match_id", id), "plan_required")
                        else -> { rcOpened.add(id); if (id == "m6") rcMade = true; ok(JSONObject().put("ok", true).put("match_id", id).put("open", true).put("credits", maxOf(0, 5 - rcOpened.size))) }
                    }
                    "reject" -> { rcHidden.add(id); ok(JSONObject().put("ok", true)) }
                    "hide" -> { rcHidden.add(id.ifEmpty { "m6" }); ok(JSONObject().put("ok", true)) }
                    // Chat on Home (owner, 7 Dec 2026): the chat opens and "Hi 👋" goes by itself; a girl who is offline → one
                    // who is online (redirected). The made-up answer: Riya's chat (m6), with the Hi sent
                    "start" -> {
                        // (the made-up people are all online: the chat is with the girl tapped — the server sends the
                        // card only when it moved the chat to someone else)
                        val to = id.ifEmpty { "m6" }
                        if (to == "m6") rcMade = true
                        if (freeLimit && !premium) ok(JSONObject().put("ok", true).put("match_id", to).put("open", false).put("credits", 0).put("free_left", 0).put("free_limit", true)
                            .put("hi", false).put("redirected", false))
                        else {
                            if (!rcOpen(to)) rcFreeSent.add(to)
                            if (!homeChat) rcStarted.add(to)
                            ok(JSONObject().put("ok", true).put("match_id", to).put("open", rcOpen(to)).put("credits", if (premium) maxOf(0, 5 - rcOpened.size) else 0)
                                .put("free_left", rcFree(to)).put("hi", true).put("redirected", false))
                        }
                    }
                    "calls" -> ok(JSONObject().put("calls", JSONArray(rcCalls(id).mapIndexed { k, c -> rcCallJson(id, c, k) })))
                    else -> null
                }
            }
            else -> null
        }
    }

    fun me(): Api.Result = DemoHome.me() ?: Api.Result(200, JSONObject().put("id", "demo-me").put("full_name", if (girl) "Neha Verma" else "Aman Verma").put("gender", if (girl) "female" else "male"), null)

    private val myProfile get() = JSONObject().put("id", "demo-myprofile").put("full_name", if (girl) "Neha Verma" else "Aman Verma").put("gender", if (girl) "female" else "male")
        .put("date_of_birth", "1999-04-12").put("state", "Haryana").put("city", "Rohtak").put("bio", "Simple person, family first.")

    fun filter(entity: String, q: JSONObject): Api.Result = DemoHome.filter(entity, q) ?: q.optJSONObject("id")?.optJSONArray("\$in")?.takeIf { entity == "Call" }?.let { Api.Result(200, GoOnlineDemo.calls(it), null) } ?: when (entity) {
        "UserProfile" -> Api.Result(200, JSONObject().put("items", JSONArray().put(if (q.has("id")) byId(q.optString("id")) ?: myProfile else myProfile)), null)
        // newest first, the way the chat asks ("-created_date")
        "Message" -> Api.Result(200, JSONObject().put("items", messages(q.optString("match_id")).let { a -> JSONArray().also { r -> for (i in a.length() - 1 downTo 0) r.put(a.get(i)) } }), null)
        "PremiumAccess" -> Api.Result(200, JSONObject().put("items", if (premium) JSONArray().put(JSONObject().put("until", iso(-3 * 24 * 60))) else JSONArray()), null)
        else -> Api.Result(200, JSONObject().put("items", JSONArray()), null)
    }

    fun core(endpoint: String, payload: JSONObject) = DemoHome.core(endpoint, payload) ?: Api.Result(200, JSONObject().put("signed_url", ""), null)

    fun function(name: String, payload: JSONObject): Api.Result {
        DemoCrowd.answer(name, payload, girl)?.let { return it }   // test set "scale": the full lists of a big crowd
        GoOnlineDemo.function(name, payload)?.let { return it }
        EtDemo.function(name, payload)?.let { return it }
        OpenChatDemo.function(name, payload)?.let { return it }
        reconnectAnswer(name, payload)?.let { return it }
        DemoHome.function(name, payload)?.let { return it }
        if (name == "follow" && payload.optString("action") == "profile") return Api.Result(200, JSONObject().put("profile", DemoHome.memberProfile(payload.optString("user_id"))), null)
        val d = when (name) {
            "getOnlineNow" -> JSONObject().put("me", JSONObject().put("gender", if (girl) "female" else "male").put("city", "Rohtak").put("state", "Haryana")).put("profiles", JSONArray()).put("online", 0).put("poll_ms", 15000)
            "getWallet" -> JSONObject().put("wallet", JSONObject().put("coins", 120))
            "getAppConfig" -> JSONObject().put("config", JSONObject().put("rates", JSONObject().put("voice", 15).put("video", 45)))
            "getDiscoverProfiles" -> if (notJoined) JSONObject().put("needs_membership", "secret").put("profiles", org.json.JSONArray()) else JSONObject().put("profiles", people())
            "getMapProfiles" -> JSONObject().put("profiles", mapPeople()).put("premium", premium).put("premium_until", if (premium) iso(-3 * 24 * 60) else "")
                .put("me", JSONObject().put("gender", if (girl) "female" else "male").put("city", "Rohtak").put("state", "Haryana"))
            "getRequestCredits" -> JSONObject().put("credits", JSONObject().put("available_request_credits", if (premium) 5 else 0))
                .put("member", JSONObject().put("verified", true).put("free", false).put("gender", if (girl) "f" else "m")).put("intro", JSONObject().put("available", true))
            "getSecretActivity" -> {
                val items = JSONArray()
                val kinds = listOf("message", "view", "message", "view", "view")
                for (i in 0 until 5) {
                    val p = person(i + 1, !girl)
                    items.put(JSONObject().put("id", "a$i").put("kind", kinds[i]).put("fresh", i < 2).put("at", iso((i * 40 + 3).toLong())).put("g", if (girl) "m" else "f")
                        .put("count", if (kinds[i] == "message") 2 else 1).put("unread", if (kinds[i] == "message") 2 else 0)
                        .put("person", if (premium) p else JSONObject.NULL).put("match_id", if (kinds[i] == "message") "m1" else JSONObject.NULL))
                }
                JSONObject().put("can_see", premium).put("counts", JSONObject().put("total", 2)).put("items", items)
            }
            "getChats" -> {
                val ids = if (noChats) emptyList() else listOf("m1", "m2", "m3", "m4", "m5")
                val only = payload.optString("match_id")
                JSONObject().put("chats", JSONArray(ids.filter { only.isEmpty() || it == only }.mapNotNull { chat(it) }))
            }
            "sendMessage" -> {
                val mid = payload.optString("match_id"); val o = chatOther(mid)
                val gif = gifOf(payload.optString("gif_id"))
                // a free message (not reconnected yet): one less
                val free = if (rcOpen(mid)) -1 else { rcFreeSent.add(mid); rcFree(mid) }
                JSONObject().put("ok", true).put("wallet", JSONObject().put("coins", 120 - (gif?.price ?: 0))).apply { if (free >= 0) put("free_left", free) }
                    .put("message", JSONObject().put("id", "msg-$mid-new-${System.currentTimeMillis()}").put("match_id", mid).put("from_user_id", "demo-me").put("to_user_id", o?.optString("user_id"))
                        .put("kind", payload.optString("kind", "text")).put("text", payload.optString("text")).put("gif_id", payload.optString("gif_id")).put("created_date", iso(0)).put("read", false)
                        .put("sender_reaction", "").put("receiver_reaction", "").put("edited_at", JSONObject.NULL)
                        .apply { val rid = payload.optString("reply_to_id"); val ms = messages(mid); (0 until ms.length()).map { ms.getJSONObject(it) }.firstOrNull { it.optString("id") == rid }?.let { q -> put("reply_to", ChatExtras.snapshot(q)) } })
            }
            "sendInvitation" -> JSONObject().put("ok", true).put("credits_left", 4)
            "messageAction" -> JSONObject().put("ok", true).put("message", JSONObject().put("id", payload.optString("message_id")).put("text", payload.optString("text")).put("edited_at", iso(0)))
            "updateMyProfile" -> JSONObject().put("ok", true).put("profile", myProfile.also { m -> payload.optJSONObject("updates")?.let { u -> u.keys().forEach { k -> m.put(k, u.get(k)) } } })
            else -> JSONObject().put("ok", true)
        }
        return Api.Result(200, d, null)
    }
}
