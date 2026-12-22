package app.truefind.android

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject

/**
 * Live updates — the same as the web SDK's entities.X.subscribe(), on Supabase Realtime: one websocket to Supabase
 * ({URL}/realtime/v1/websocket, the Phoenix protocol), with the member's sign-in as access_token. Every INSERT /
 * UPDATE / DELETE of a row arrives as an [Event] "create" / "update" / "delete" with the row, as Base44's
 * "update_model" did. One connection for the whole app; it closes itself half a minute after the last screen stops
 * listening.
 *
 * Since 8 Dec 2026 (scale: "1 lakh online at once"): the member's OWN channel. The server sends every change that
 * belongs to a member (their calls, messages, chats, typing, wallet, wallet lines) into one private channel,
 * "u:<their id>" (Realtime Broadcast from the database, supabase/migrations/20261208100000_scale_lakh.sql), and the
 * phone joins only that one channel, whatever screens listen. Before, the phone joined one channel per table and
 * Realtime checked EVERY change of that table against EVERY phone online (a lakh phones × every change a second):
 * that would have stopped calls ringing long before a lakh people. The screens are told exactly as before.
 * If the server turns the own channel down (an older server), the phone falls back to the per-table channels
 * (postgres_changes) and tries its own channel again 10 minutes later.
 * Reconnects and re-joins wait a random part of their time (jitter): a lakh phones that lost the connection
 * together (a network blip, a server restart) must not all knock again in the same second.
 */
object Realtime {
    class Event(val type: String, val data: JSONObject?, val id: String)

    private const val HEARTBEAT_MS = 25_000L
    private const val LEGACY_RETRY_MS = 10 * 60_000L

    private val main = Handler(Looper.getMainLooper())
    /** the sign-in is renewed here (off the main thread) before a channel is joined with it */
    private val io = java.util.concurrent.Executors.newSingleThreadExecutor()
    /** listeners per table */
    private val rooms = LinkedHashMap<String, MutableList<(Event) -> Unit>>()
    /** tables whose channel the server has joined (the older per-table way) */
    private val joinedRooms = HashSet<String>()
    /** the join request sent per table (its ref), to match the server's answer */
    private val joinRefs = HashMap<String, String>()
    private var ws: WebSocket? = null
    private var open = false            // the websocket is up
    private var joined = false          // live updates are flowing (a channel joined)
    private var tries = 0
    private var usedToken = ""
    private var ref = 0
    private var pendingBeat = ""        // the heartbeat not answered yet

    // ── the member's own channel ──
    /** "realtime:u:<id>" of the account this socket joined (or is joining) for; "" = none */
    private var userTopic = ""
    private var userJoinRef = ""        // "" = not asked; "…" = asked (its ref)
    private var userJoined = false
    /** the server turned the own channel down: per-table channels until then (elapsedRealtime) */
    private var legacyUntil = 0L
    private var userFails = 0

    // ── Open Chat's table (22 Dec 2026): one more private channel, only while its page is on screen ──
    private class Table(val topic: String, val onEvent: (JSONObject) -> Unit, val onState: (Boolean) -> Unit)
    private var table: Table? = null
    private var tableRef = ""          // "" = not asked; "…" / its ref = asked
    private var tableJoined = false
    private var tableFails = 0
    private fun wanted(): Boolean = rooms.isNotEmpty() || table != null

    /** joins the private channel [topic] ("oc:12"); [onEvent] gets each message's words, [onState] up / down. Returns "leave". */
    fun table(topic: String, onEvent: (JSONObject) -> Unit, onState: (Boolean) -> Unit): () -> Unit {
        val t = Table(topic, onEvent, onState)
        leaveTable()
        table = t; tableFails = 0
        main.removeCallbacks(closeIdle)
        if (ws == null) connect() else joinTable()
        return { if (table === t) { leaveTable(); if (!wanted()) { main.removeCallbacks(closeIdle); main.postDelayed(closeIdle, 30_000) } } }
    }
    private fun leaveTable() {
        val t = table ?: return
        if (open && (tableJoined || tableRef.isNotEmpty())) send("realtime:${t.topic}", "phx_leave", JSONObject())
        table = null; tableRef = ""; tableJoined = false
    }
    private fun joinTable() {
        val t = table ?: return
        if (!open || tableJoined || tableRef.isNotEmpty()) return
        tableRef = "…"
        io.execute {
            val tok = try { Auth.fresh() } catch (e: Throwable) { Api.token }
            main.post {
                if (table !== t || !open || tableRef != "…") return@post
                val config = JSONObject().put("broadcast", JSONObject().put("ack", false).put("self", false))
                    .put("presence", JSONObject().put("key", "")).put("postgres_changes", org.json.JSONArray()).put("private", true)
                tableRef = send("realtime:${t.topic}", "phx_join", JSONObject().put("config", config).put("access_token", tok), joinRef = true)
            }
        }
    }
    private fun tableDown(again: Boolean) {
        val was = tableJoined
        tableJoined = false; tableRef = ""
        val t = table ?: return
        if (was) t.onState(false)
        if (!again) return
        tableFails++
        main.postDelayed({ if (table === t) joinTable() }, spread(minOf(60_000L, 3000L shl minOf(tableFails - 1, 5))))
    }
    private fun tableMessage(t: Table, event: String, m: JSONObject, payload: JSONObject) {
        when (event) {
            "phx_reply" -> {
                if (tableRef != m.optString("ref")) return
                if (payload.optString("status") == "ok") { tableJoined = true; tableRef = ""; tableFails = 0; android.util.Log.i("TFDBG", "live: joined open chat"); t.onState(true) }
                else { android.util.Log.w("TFLive", "open chat: ${payload.optJSONObject("response")?.toString().orEmpty().take(160)}"); tableDown(true) }
            }
            "broadcast" -> if (payload.optString("event") == "oc") payload.optJSONObject("payload")?.let { t.onEvent(it) }
            "phx_error", "phx_close" -> tableDown(true)
            "system" -> if (payload.optString("status") == "error") tableDown(true)
        }
    }

    /** Listen to one entity (Message, Match …). Returns the "stop listening" function. */
    fun subscribe(entity: String, cb: (Event) -> Unit): () -> Unit {
        if (Demo.on) return {}
        val list = rooms.getOrPut(entity) { mutableListOf() }
        list.add(cb)
        main.removeCallbacks(closeIdle)
        if (ws == null) connect()
        else if (open && list.size == 1 && !userMode()) join(entity)
        var off = false
        return {
            if (!off) {
                off = true
                val l = rooms[entity]
                l?.remove(cb)
                if (l != null && l.isEmpty()) { rooms.remove(entity); leave(entity) }
                if (!wanted()) { main.removeCallbacks(closeIdle); main.postDelayed(closeIdle, 30_000) }
            }
        }
    }

    /** live updates are flowing (joined) */
    val connected: Boolean get() = joined

    /** told when the live connection comes up or goes down (the chat's "Connecting…" bar); returns "stop telling me" */
    private val stateCbs = mutableListOf<(Boolean) -> Unit>()
    fun onState(cb: (Boolean) -> Unit): () -> Unit { stateCbs.add(cb); return { stateCbs.remove(cb) } }
    private fun setJoined(v: Boolean) {
        if (joined == v) return
        joined = v
        for (cb in stateCbs.toList()) try { cb(v) } catch (e: Exception) { }
    }

    /** the signed-in member's id (the server's user id: "u:<id>" is their channel) */
    private fun myId(): String = Auth.userId.ifEmpty { subOf(Api.token) }
    private fun subOf(token: String): String = try {
        val p = token.split(".").getOrNull(1) ?: ""
        JSONObject(String(android.util.Base64.decode(p, android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING or android.util.Base64.NO_WRAP))).optString("sub")
    } catch (e: Throwable) { "" }
    /** this socket uses the member's own channel (not the per-table ones) */
    private fun userMode(): Boolean = userTopic.isNotEmpty()
    private fun wantUser(): Boolean = SystemClock.elapsedRealtime() >= legacyUntil && myId().isNotEmpty()

    /**
     * The sign-in changed (another account, or the hourly renewal): the channels get the new one. A new
     * account connects again; a renewed token is handed to the joined channels (no reconnect needed).
     */
    fun tokenChanged() {
        val t = Api.token
        if (ws == null || t == usedToken) return
        // another account: its own channel is another one — a fresh connection
        val otherAccount = userMode() && userTopic != "realtime:u:${myId()}"
        if (t.isEmpty() || !open || otherAccount) { close(); if (wanted() && t.isNotEmpty()) connect(); return }
        usedToken = t
        if (userJoined) send(userTopic, "access_token", JSONObject().put("access_token", t))
        if (tableJoined) table?.let { send("realtime:${it.topic}", "access_token", JSONObject().put("access_token", t)) }
        for (entity in joinedRooms.toList()) send(topic(entity), "access_token", JSONObject().put("access_token", t))
    }

    private val closeIdle = Runnable { if (!wanted()) close() }
    private val reopen = Runnable { if (ws == null && wanted()) connect() }

    private fun connect() {
        if (Api.token.isEmpty()) { later(); return }
        val base = Supa.URL.replaceFirst("https://", "wss://")
        val url = "$base/realtime/v1/websocket?apikey=${enc(Supa.KEY)}&vsn=1.0.0"
        usedToken = Api.token
        open = false; joinedRooms.clear(); joinRefs.clear(); pendingBeat = ""
        userTopic = ""; userJoinRef = ""; userJoined = false
        setJoined(false)
        ws = Api.http.newWebSocket(Request.Builder().url(url).build(), listener)
    }

    private fun close() {
        main.removeCallbacks(reopen); main.removeCallbacks(beat)
        val w = ws; ws = null; open = false; joinedRooms.clear(); joinRefs.clear()
        userTopic = ""; userJoinRef = ""; userJoined = false
        tableDown(false)
        setJoined(false)
        try { w?.close(1000, null) } catch (e: Exception) { /* gone */ }
    }

    /** a wait with jitter: [base] ± half of it, never under 300 ms (a lakh phones must not knock in the same second) */
    private fun spread(base: Long): Long = maxOf(300L, (base * (0.5 + Math.random())).toLong())

    private fun later() {
        main.removeCallbacks(reopen)
        val wait = spread(minOf(30_000L, 1000L shl minOf(tries, 5)))
        tries++
        main.postDelayed(reopen, wait)
    }

    private val listener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) { main.post { if (webSocket === ws) opened() } }
        override fun onMessage(webSocket: WebSocket, text: String) { main.post { if (webSocket === ws) message(text) } }
        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { main.post { if (webSocket === ws) { lost(); later() } } }
        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) { main.post { if (webSocket === ws) { lost(); later() } } }
    }

    private fun lost() {
        ws = null; open = false; joinedRooms.clear(); joinRefs.clear()
        userTopic = ""; userJoinRef = ""; userJoined = false
        main.removeCallbacks(beat); tableDown(false); setJoined(false)
    }

    private fun opened() {
        open = true
        // a sign-in renewed while the socket was connecting is used from the start
        usedToken = Api.token
        if (wantUser()) joinUser() else for (entity in rooms.keys.toList()) join(entity)
        joinTable()
        main.removeCallbacks(beat); main.postDelayed(beat, HEARTBEAT_MS)
    }

    /** Phoenix heartbeat: an unanswered one means the line is dead — connect again */
    private val beat = object : Runnable {
        override fun run() {
            if (ws == null || !open) return
            if (pendingBeat.isNotEmpty()) { android.util.Log.w("TFLive", "no heartbeat answer: connecting again"); close(); later(); return }
            pendingBeat = send("phoenix", "heartbeat", JSONObject())
            main.postDelayed(this, HEARTBEAT_MS)
        }
    }

    private fun topic(entity: String) = "realtime:tf-$entity"

    // ═════════════════ the member's own channel ═════════════════
    private fun joinUser() {
        val id = myId()
        if (!open || id.isEmpty() || (userTopic.isNotEmpty() && (userJoined || userJoinRef.isNotEmpty()))) return
        userTopic = "realtime:u:$id"
        userJoinRef = "…"
        io.execute {
            val tok = try { Auth.fresh() } catch (e: Throwable) { Api.token }
            main.post {
                if (!open || userJoinRef != "…" || userTopic != "realtime:u:$id") return@post
                val config = JSONObject()
                    .put("broadcast", JSONObject().put("ack", false).put("self", false))
                    .put("presence", JSONObject().put("key", ""))
                    .put("postgres_changes", org.json.JSONArray())
                    .put("private", true)
                if (tok.isNotEmpty()) usedToken = tok
                userJoinRef = send(userTopic, "phx_join", JSONObject().put("config", config).put("access_token", tok), joinRef = true)
            }
        }
    }

    /** the server turned the own channel down: the per-table channels for now (asked again in 10 minutes) */
    private fun toLegacy(why: String) {
        android.util.Log.w("TFLive", "own channel refused ($why): per-table channels for now")
        legacyUntil = SystemClock.elapsedRealtime() + LEGACY_RETRY_MS
        userTopic = ""; userJoinRef = ""; userJoined = false
        for (entity in rooms.keys.toList()) join(entity)
    }

    private fun rejoinUserLater() {
        userJoined = false; userJoinRef = ""
        userFails++
        val wait = spread(minOf(60_000L, 3000L shl minOf(userFails - 1, 5)))
        main.postDelayed({ if (open && rooms.isNotEmpty() && userMode() && !userJoined && userJoinRef.isEmpty()) { val t = userTopic; userTopic = ""; if (t.isNotEmpty()) joinUser() } }, wait)
    }

    // ═════════════════ the older per-table channels (fallback) ═════════════════
    /** joins [entity]'s channel with a fresh sign-in (renewed first when its hour is nearly up) */
    private fun join(entity: String) {
        if (!open || joinRefs.containsKey(entity) || joinedRooms.contains(entity)) return
        joinRefs[entity] = ""   // (on its way: asked once)
        io.execute {
            val tok = try { Auth.fresh() } catch (e: Throwable) { Api.token }
            main.post {
                if (!open || userMode() || !rooms.containsKey(entity) || joinedRooms.contains(entity) || joinRefs[entity] != "") { if (joinRefs[entity] == "") joinRefs.remove(entity); return@post }
                sendJoin(entity, tok)
            }
        }
    }

    private fun sendJoin(entity: String, token: String) {
        val changes = org.json.JSONArray().put(JSONObject().put("event", "*").put("schema", "public").put("table", entity))
        val config = JSONObject()
            .put("broadcast", JSONObject().put("ack", false).put("self", false))
            .put("presence", JSONObject().put("key", ""))
            .put("postgres_changes", changes)
            .put("private", false)
        if (token != usedToken && token.isNotEmpty()) usedToken = token
        val r = send(topic(entity), "phx_join", JSONObject().put("config", config).put("access_token", token), joinRef = true)
        joinRefs[entity] = r
    }

    private fun leave(entity: String) {
        joinRefs.remove(entity)
        if (joinedRooms.remove(entity) && open) send(topic(entity), "phx_leave", JSONObject())
        if (joinedRooms.isEmpty() && !userJoined) setJoined(false)
    }

    /** sends one Phoenix message; returns its ref */
    private fun send(topic: String, event: String, payload: JSONObject, joinRef: Boolean = false): String {
        val r = (++ref).toString()
        val m = JSONObject().put("topic", topic).put("event", event).put("payload", payload).put("ref", r)
        if (joinRef) m.put("join_ref", r)
        ws?.send(m.toString())
        return r
    }

    private fun message(text: String) {
        val m = try { JSONObject(text) } catch (e: Exception) { return }
        val topic = m.optString("topic")
        val event = m.optString("event")
        val payload = m.optJSONObject("payload") ?: JSONObject()
        if (topic == "phoenix") { if (event == "phx_reply" && m.optString("ref") == pendingBeat) pendingBeat = ""; return }
        if (userTopic.isNotEmpty() && topic == userTopic) { userMessage(event, m, payload); return }
        table?.let { t -> if (topic == "realtime:${t.topic}") { tableMessage(t, event, m, payload); return } }
        val entity = topic.removePrefix("realtime:tf-").takeIf { topic.startsWith("realtime:tf-") } ?: return
        when (event) {
            "phx_reply" -> {
                if (joinRefs[entity] != m.optString("ref")) return
                if (payload.optString("status") == "ok") {
                    joinedRooms.add(entity); tries = 0; fails.remove(entity)
                    android.util.Log.i("TFDBG", "live: joined $entity")
                    setJoined(true)
                } else {
                    android.util.Log.w("TFLive", "join $entity refused: ${payload.optJSONObject("response")}")
                    joinRefs.remove(entity)
                    rejoinLater(entity)
                }
            }
            "postgres_changes" -> deliver(entity, payload.optJSONObject("data") ?: return)
            "phx_error", "phx_close" -> { joinedRooms.remove(entity); joinRefs.remove(entity); if (joinedRooms.isEmpty() && !userJoined) setJoined(false); rejoinLater(entity) }
            "system" -> {
                // e.g. the token ran out before the renewal reached the channel: the channel is joined again
                if (payload.optString("status") == "error") {
                    android.util.Log.w("TFLive", "channel $entity: ${payload.optString("message").take(160)}")
                    joinedRooms.remove(entity); joinRefs.remove(entity); if (joinedRooms.isEmpty() && !userJoined) setJoined(false); rejoinLater(entity)
                }
            }
        }
    }

    /** a message on the member's own channel */
    private fun userMessage(event: String, m: JSONObject, payload: JSONObject) {
        when (event) {
            "phx_reply" -> {
                if (userJoinRef != m.optString("ref")) return
                if (payload.optString("status") == "ok") {
                    userJoined = true; userJoinRef = ""; tries = 0; userFails = 0
                    android.util.Log.i("TFDBG", "live: joined own channel")
                    setJoined(true)
                } else {
                    // refused: not allowed (an older server without the rule) → the per-table way; anything else → again later
                    val why = payload.optJSONObject("response")?.toString().orEmpty()
                    if (Regex("unauthori|permission|not allowed|denied|private", RegexOption.IGNORE_CASE).containsMatchIn(why)) toLegacy(why.take(120))
                    else { android.util.Log.w("TFLive", "own channel: ${why.take(160)}"); rejoinUserLater() }
                }
            }
            // a change that belongs to me: { event: "<Table>", payload: { type, table, record, old_record } }
            "broadcast" -> {
                val entity = payload.optString("event")
                val d = payload.optJSONObject("payload") ?: return
                if (entity.isNotEmpty()) deliver(entity, d)
            }
            "phx_error", "phx_close" -> { userJoined = false; if (joinedRooms.isEmpty()) setJoined(false); rejoinUserLater() }
            "system" -> {
                if (payload.optString("status") == "error") {
                    android.util.Log.w("TFLive", "own channel: ${payload.optString("message").take(160)}")
                    userJoined = false; if (joinedRooms.isEmpty()) setJoined(false); rejoinUserLater()
                }
            }
        }
    }

    /** a channel the server turned away or closed is joined again: 3 s, then longer each time (1 min at most), with jitter */
    private val fails = HashMap<String, Int>()
    private fun rejoinLater(entity: String) {
        val n = (fails[entity] ?: 0) + 1
        fails[entity] = n
        main.postDelayed({ if (open && rooms.containsKey(entity) && !userMode()) join(entity) }, spread(minOf(60_000L, 3000L shl minOf(n - 1, 5))))
    }

    /** a row change → "create" / "update" / "delete" with the row, to every listener of that table */
    private fun deliver(entity: String, d: JSONObject) {
        val type = when (d.optString("type").uppercase()) { "INSERT" -> "create"; "UPDATE" -> "update"; "DELETE" -> "delete"; else -> return }
        val row = if (type == "delete") d.optJSONObject("old_record") else d.optJSONObject("record")
        val ev = Event(type, row, row?.optString("id").orEmpty())
        // (one line per change, no data: the test phone's check that live updates arrive)
        android.util.Log.i("TFDBG", "live: $entity $type")
        for (cb in rooms[entity]?.toList() ?: return) try { cb(ev) } catch (e: Exception) { /* one screen's error */ }
    }

    private fun enc(s: String) = java.net.URLEncoder.encode(s, "UTF-8")
}
