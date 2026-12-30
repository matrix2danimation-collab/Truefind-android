package app.truefind.android

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject

/**
 * One call on the native call screen: the logic of the web's pages/CallScreen.jsx, step for step, on the
 * same Base44 server functions and Call records (startCall / respondCall / endCall / callToken / callDate /
 * callFeedback / getWallet), so a call between the app and the website works both ways.
 *
 *  - ringing (my outgoing call): the call is checked every 2.5 s (the live update can get lost), the
 *    microphone (+ camera) is asked for before anyone is billed, and it gives up after 45 s ("no_answer")
 *  - active: sound / video join (CallMedia), a keep-alive "tick" every 15 s tells how many seconds the
 *    caller can still afford (counted down in between), the wallet every 20 s, the duration every second,
 *    who is talking every 150 ms
 *  - over (ended / declined / missed): the bill is shown, the stars sheet once for a call that was
 *    picked up, and the screen leaves for Recent (or stays for "Add coins" when the coins ran out)
 *
 * Modes: REAL (a /call/:id address), PRACTICE (/demo-call: Explore's demo profiles — nothing connects,
 * nothing is billed, as DemoCall.jsx) and PREVIEW (test pictures on the emulator: made-up data, no server).
 */
class CallSession(
    private val ctx: Context,
    val callId: String,
    val mode: Mode,
    private val hint: JSONObject?,
    private val routeSearch: String,
    private val knownMeId: String,
    private val host: Host,
) {
    enum class Mode { REAL, PRACTICE, PREVIEW }
    interface Host {
        fun changed()
        /** close the call screen, then open [to] (null: stay on the page under it) */
        fun leave(to: String?)
        fun askPerms(video: Boolean, done: (Boolean) -> Unit)
        /** this call is over (the pill, the incoming screen and the notification forget it) */
        fun finished(id: String)
        /**
         * A Reconnect call whose phone never rang (True Find not open or in her Recents — owner, 2 Dec 2026): the
         * call screen closes and Random Match puts the caller through to another girl who is online ([type]: voice /
         * video, [insteadOf]: her user id — she is not tried again).
         */
        fun randomInstead(type: String, insteadOf: String) {}
    }
    data class Settled(val status: String, val charged: Long, val seconds: Long)

    companion object {
        val DONE = setOf("ended", "declined", "missed", "settling", "settle_failed")
        private const val RING_GIVE_UP_MS = 45000L
        /** a Reconnect call (need_ack) whose phone has not said "ringing" by then is unreachable (owner, 2 Dec 2026) */
        private const val ACK_WAIT_MS = 10000L
        /** "Riya is away · Connecting you to someone online…" shows this long before Random Match takes over */
        private const val AWAY_SHOW_MS = 1600L
        private const val HOLD = 450L
        fun utcMs(v: String?): Long = Tf.ms(v, plainUtc = true)
    }

    private val main = Handler(Looper.getMainLooper())
    private var disposed = false
    private var unsub: (() -> Unit)? = null
    var media: CallMedia? = null; private set
    val practice get() = mode == Mode.PRACTICE || (mode == Mode.PREVIEW && !previewAsReal)

    // ───────── state (the same names as CallScreen.jsx) ─────────
    var call: JSONObject? = null; private set
    var role = ""; private set
    var otherName = ""; private set
    var otherPhoto = ""; private set
    var meName = ""; private set
    var mePhoto = ""; private set
    var profilesReady = false; private set
    var loadError = ""; private set
    var error = ""; private set
    var errorDetail = ""; private set
    var mediaState = "idle"; private set
    var peerConnected = false; private set
    var muted = false; private set
    var camOff = false; private set
    var elapsed = 0L; private set
    var settled: Settled? = null; private set
    private var remaining: Long? = null
    private var tickAt = 0L
    var ranOut = false; private set
    var peerVideoOn = false; private set
    /** the other person has their microphone off (both phones show a small notice, like WhatsApp) */
    var peerMuted = false; private set
    var netState = ""; private set
    var rateAsk = false; private set
    private var rateAskRef = false
    var ratingAsked = false
    var meSpeaking = false; private set
    var peerSpeaking = false; private set
    var speakerOn = false; private set
    var coins: Long? = null; private set
    var everConnected = false; private set
    /** a Reconnect call that could not reach her phone: the screen says so, then Random Match takes over */
    var goingRandom = false; private set
    private var ending = false
    private var meAt = 0L
    private var peerAt = 0L
    private var lastStatus = ""
    private var zeroAsked = false
    // practice (DemoCall.jsx): the short "Calling…" moment, the made-up talking, the heart she gives back
    var practiceRinging = false; private set
    var practiceEnded = false; private set
    private var practiceSec = 0L
    private var practiceEndedAt = -1L
    var practiceReply = ""
    var practiceLiked = false; private set
    var practiceTheyLiked = false; private set
    /** test pictures: a fixed number of seconds left (low balance pill) */
    private var previewSecsLeft: Long? = null

    // ───────── what the screen reads ─────────
    val status: String get() = Tf.s(call, "status")
    // before the call's record has come, the type the caller's screen already knew (the hint): the screen says
    // "Video call" from the first moment instead of "Voice call" that turns into "Video call" (owner, 19 Nov)
    val type: String get() = if ((call?.let { Tf.s(it, "type") } ?: hint?.optString("type").orEmpty()) == "video") "video" else "voice"
    val video: Boolean get() = type == "video"
    val isVoice: Boolean get() = !video
    val isCaller: Boolean get() = role == "caller"
    /**
     * I pay for this call: the caller — but a girl's call to a boy is paid by him (owner, 2 Dec 2026: "पैसे male user
     * के ही कटेंगे"; the call's payer_id). The coins left, "Add coins" and the video price are for the one who pays.
     */
    val isPayer: Boolean get() = Tf.s(call, "payer_id").let { p -> if (p.isEmpty()) isCaller else p == myId }
    val rate: Int get() = Tf.n(call, "rate_coins").toInt()
    val callApp: String get() = if (Tf.s(call, "app") == "secret") "secret" else "truefind"
    val isRandom: Boolean get() = routeSearch.contains("random=1")
    val demoCallee: Boolean get() = Tf.s(call, "callee_id").lowercase().startsWith("demo-user")
    val screenState: String get() = when {
        practice -> if (practiceRinging) "ringing" else if (practiceEnded) "ended" else "connected"
        call == null -> "connecting"
        status == "ringing" -> "ringing"
        status == "active" -> if (peerConnected) "connected" else "connecting"
        else -> "ended"
    }
    val endedAfterTalk: Boolean get() = if (practice) practiceEnded else settled != null && everConnected
    /** the connected screen (DateCallScreen) — before that, and for calls that never connected: the stage screen */
    val showConnected: Boolean get() = if (practice) !practiceRinging else profilesReady && ((screenState == "connected" && settled == null) || endedAfterTalk)
    val ended: Boolean get() = endedAfterTalk
    /** a call that was picked up and is not rated yet: its ticket has the stars */
    val starsWait: Boolean get() = rateAskRef || rateAsk
    /** where the other person lives, when the page this call was started from knew it */
    val otherCity: String get() = hint?.optJSONObject("peer")?.let { it.optString("city").ifEmpty { it.optString("state") } }.orEmpty()
    val seconds: Long get() = if (practice) (if (practiceEndedAt >= 0) practiceEndedAt else practiceSec) else elapsed
    val secsLeft: Long?
        get() {
            // the demo call: what the coins would last at this call's rate, counting down as it goes (nothing is billed);
            // no coins → no countdown (the duration shows instead)
            if (practice) { previewSecsLeft?.let { return it }; val c = coins ?: return null; val r = if (video) 45 else 15; val all = (c / r) * 60; return if (all <= 0) null else maxOf(0L, all - seconds) }
            val rem = remaining ?: return null
            return maxOf(0L, rem - (SystemClock.elapsedRealtime() - tickAt) / 1000)
        }
    val showLeft: Boolean get() = practice || isPayer
    val iLiked: Boolean get() = if (practice) practiceLiked else call?.optBoolean(if (isCaller) "caller_date_liked" else "callee_date_liked") == true
    val theyLiked: Boolean get() = if (practice) practiceTheyLiked else call?.optBoolean(if (isCaller) "callee_date_liked" else "caller_date_liked") == true
    /** the in-call Report button: a real call that is going on */
    val live: Boolean get() = !practice && status == "active" && !demoCallee
    val endedLabel: String get() {
        if (practice) return "Duration ${CallKit.fmt(seconds)}"
        val s = settled
        return when {
            s != null && s.seconds > 0 -> "Duration ${CallKit.fmt(s.seconds)}"
            s?.status == "declined" -> "Call declined"
            s?.status == "missed" -> "No answer"
            else -> "Call ended"
        }
    }
    val settledText: String get() = when (settled?.status) { "declined" -> "Call declined"; "missed" -> "No answer"; else -> "Call ended" }

    // ═════════════════ start ═════════════════
    fun start() {
        when (mode) {
            Mode.REAL -> loadReal()
            Mode.PRACTICE, Mode.PREVIEW -> startPractice()
        }
    }

    private fun emit() {
        if (disposed) return
        if (screenState == "connected") everConnected = true
        host.changed()
    }

    private fun loadReal() {
        unsub = Realtime.subscribe("Call") { ev -> onEvent(ev) }
        fun withMe(myId: String, me: JSONObject) {
            Api.get("Call", callId) { cr ->
                if (disposed) return@get
                val c = if (cr.ok) cr.data else null
                if (c == null || Tf.s(c, "id").isEmpty() || (Tf.s(c, "caller_id") != myId && Tf.s(c, "callee_id") != myId)) {
                    loadError = if (cr.status == 0 && cr.error != null) (cr.error ?: "Could not load the call.") else "Call not found."
                    emit(); return@get
                }
                role = if (Tf.s(c, "caller_id") == myId) "caller" else "callee"
                // show the call screen (and its hang-up button) right away; names and photos fill in when they arrive
                val h = if (role == "caller") hint?.optJSONObject("peer") else null
                otherName = Tf.s(h, "name").ifEmpty { if (role == "callee") Tf.s(c, "caller_name") else "" }
                meName = Tf.s(me, "full_name")
                profilesReady = true
                setCall(c)
                val otherId = if (role == "caller") Tf.s(c, "callee_id") else Tf.s(c, "caller_id")
                var other: Pair<String, String>? = null; var mine: Pair<String, String>? = null
                fun both() {
                    val o = other ?: return; val m = mine ?: return
                    if (disposed) return
                    meName = m.first.ifEmpty { Tf.s(me, "full_name") }
                    mePhoto = m.second
                    fun apply(p: Pair<String, String>?) {
                        if (disposed) return
                        if (p != null && p.first.isNotEmpty()) otherName = p.first
                        val photo = p?.second.orEmpty().ifEmpty { Tf.s(h, "photo") }.ifEmpty { if (role == "callee") Tf.s(c, "caller_photo") else "" }
                        MemberPortraits.ofCall(photo, otherId, girl = !GoOnlineMode.isGirl(ctx)).let { if (it.isNotEmpty()) otherPhoto = it }
                        emit()
                    }
                    if (o.first.isNotEmpty()) apply(o) else peerFromRecent(otherId) { apply(it) }
                }
                loadProfile(otherId) { other = it; both() }
                loadProfile(myId) { mine = it; both() }
            }
        }
        if (knownMeId.isNotEmpty()) {
            Api.me { r -> if (!disposed) withMe(knownMeId, if (r.ok) r.data else JSONObject()) }
        } else Api.me { r ->
            if (disposed) return@me
            val id = Tf.s(r.data, "id")
            if (!r.ok || id.isEmpty()) { loadError = r.error ?: "Could not load the call."; emit(); return@me }
            withMe(id, r.data)
        }
    }

    /** name + photo of any user (their own profile record; other people's are usually private) */
    private fun loadProfile(uid: String, done: (Pair<String, String>) -> Unit) {
        if (uid.isEmpty()) { done("" to ""); return }
        val q = JSONObject().put("\$or", JSONArray().put(JSONObject().put("created_by_id", uid)).put(JSONObject().put("demo_user_id", uid)))
        Api.filter("UserProfile", q, limit = 1) { r ->
            val p = if (r.ok) Tf.list(r).firstOrNull() else null
            val photo = MemberPortraits.chosen(Tf.s(p, "card_avatar")) ?: Tf.s(p, "profile_picture")
            // (my own record, no avatar chosen: the face my card shows; other people's records are private and come back empty)
            done(Tf.s(p, "full_name") to if (p == null) photo else MemberPortraits.ofCall(photo, uid, girl = Tf.s(p, "gender") == "female"))
        }
    }

    /** the other person's name and photo from the recent-calls list (other people's profiles are private) */
    private fun peerFromRecent(uid: String, done: (Pair<String, String>?) -> Unit) {
        Api.invoke("getRecentActivity") { r ->
            val e = Tf.arr(r.data.optJSONArray("entries")).firstOrNull { Tf.s(it, "user_id") == uid }
            if (e == null) { done(null); return@invoke }
            val n = Tf.s(e, "name")
            done((if (n.isNotEmpty() && n != "Member") n else "") to Tf.s(e, "photo"))
        }
    }

    private fun onEvent(ev: Realtime.Event) {
        val d = ev.data ?: return
        // before the call is loaded (whose call, my side) the first read gives the fresh record anyway
        if (Tf.s(d, "id") != callId || role.isEmpty()) return
        // a late "ringing" / "active" update must never bring back a call that is already over
        if (DONE.contains(status) && !DONE.contains(Tf.s(d, "status"))) return
        setCall(d)
    }

    private fun setCall(c: JSONObject) {
        if (disposed) return
        // a late "ringing" / "active" record (a slow first read, an old answer) never brings back a call that is over
        if (DONE.contains(status) && !DONE.contains(Tf.s(c, "status"))) return
        // her phone said True Find is closed (not in her Recents): no "No answer" — another girl instead
        if (isCallerOf(c) && Tf.s(c, "status") == "missed" && Tf.s(c, "ended_by") == "unreachable") { call = c; awayThenRandom(); return }
        // an older copy of a call that is already video (a slow read) never turns it back into voice
        val prev = call
        val wasVideo = prev != null && Tf.s(prev, "type") == "video"
        if (wasVideo && Tf.s(c, "type") != "video") c.put("type", "video")
        if (prev != null) videoAnswerSeen(prev, c) else answerSeenAt = Tf.s(c, "video_ask_answer_at")
        call = c
        if (prev != null && !wasVideo && Tf.s(c, "type") == "video" && lastStatus == "active") onSwitchedToVideo()
        onStatus()
    }

    private fun isCallerOf(c: JSONObject): Boolean = role == "caller" || (role.isEmpty() && knownMeId.isNotEmpty() && Tf.s(c, "caller_id") == knownMeId)

    /**
     * A Reconnect call that cannot reach her (owner, 2 Dec 2026: True Find removed from her Recents — "कॉल नहीं
     * मिलेगी… वो और रैंडम कॉल में आ जाएगी फिर"): "Riya is away · Connecting you to someone online…", then the call
     * screen closes and Random Match puts him through to a girl who is online. The call stays in her chat as missed.
     */
    private fun awayThenRandom() {
        if (goingRandom || disposed) return
        goingRandom = true
        lastStatus = "missed"
        main.removeCallbacks(ringPoll); main.removeCallbacks(giveUp); main.removeCallbacks(ackWait)
        host.finished(callId)
        settled = Settled("missed", 0, 0)
        stopMedia()
        emit()
        val c = call
        val to = Tf.s(c, "callee_id")
        val t = type
        main.postDelayed({ if (!disposed) host.randomInstead(t, to) }, AWAY_SHOW_MS)
    }

    /** a Reconnect call: her phone should have said "ringing" by now — if not, she can't be reached */
    private val ackWait = Runnable {
        if (disposed || status != "ringing" || !isCaller || goingRandom) return@Runnable
        if (Tf.s(call, "ring_ack_at").isNotEmpty()) return@Runnable
        Api.get("Call", callId) { r ->
            if (disposed || status != "ringing" || goingRandom) return@get
            val fresh = if (r.ok) r.data else null
            if (fresh != null && Tf.s(fresh, "status").let { it.isNotEmpty() && it != "ringing" }) { setCall(fresh); return@get }
            if (fresh != null && Tf.s(fresh, "ring_ack_at").isNotEmpty()) { call = fresh; return@get }
            Api.invoke("endCall", JSONObject().put("call_id", callId).put("reason", "unreachable")) { er ->
                if (disposed) return@invoke
                val c = er.data.optJSONObject("call")
                when {
                    er.ok && er.data.optBoolean("unreachable") -> { if (c != null) call = c; awayThenRandom() }
                    c != null && Tf.s(c, "status") != status -> setCall(c)
                    // lost / the server busy: ended for sure later (CallEnder), and the caller still goes on
                    !er.ok -> { if (CallRules.endRetry(er.status)) CallEnder.end(callId, "unreachable"); awayThenRandom() }
                }
            }
        }
    }

    // ═════════════════ what each status starts and stops ═════════════════
    private var endSounded = false // unchanged Random Match feedback
    private val directEndCue = CallEndCue()
    private var endCueOnExplicitExit = false
    private fun onStatus() {
        val st = status
        if (st == lastStatus) { emit(); return }
        val previousStatus = lastStatus
        lastStatus = st
        main.removeCallbacks(ringPoll); main.removeCallbacks(giveUp); main.removeCallbacks(ackWait)
        if (st != "active") { main.removeCallbacks(tickRun); main.removeCallbacks(walletRun); main.removeCallbacks(second); main.removeCallbacks(talk) }
        // the caller hears "trring-trring" while it rings; a short chime when it connects / ends (Sounds.kt, 15 Dec 2026)
        if (!practice) {
            Sounds.ringback(st == "ringing" && isCaller)
            if (st == "active") Sounds.play(Sounds.CONNECT)
            if (isRandom && DONE.contains(st) && !endSounded) { endSounded = true; Sounds.play(Sounds.END, 0.55f) }
        }
        when {
            st == "ringing" && isCaller -> {
                main.postDelayed(ringPoll, 2500)
                main.postDelayed(giveUp, RING_GIVE_UP_MS)
                // a Reconnect call: her phone says "ringing" within 10 s, or she can't be reached
                if (call?.optBoolean("need_ack") == true && Tf.s(call, "ring_ack_at").isEmpty()) {
                    val age = utcMs(Tf.s(call, "created_date")).let { if (it > 0) System.currentTimeMillis() - it else 0L }
                    main.postDelayed(ackWait, (ACK_WAIT_MS - age).coerceIn(2500L, ACK_WAIT_MS))
                }
                askPermsWhileRinging()
            }
            st == "active" -> {
                startMedia()
                main.post(tickRun)
                main.post(walletRun)
                main.post(second)
            }
            DONE.contains(st) -> onDone(previousStatus)
        }
        emit()
    }

    // ── ringing ──
    /** while it rings, check the call every 2.5 s too: the live "picked up" can get lost on a weak network */
    private val ringPoll = object : Runnable {
        override fun run() {
            if (disposed || status != "ringing" || !isCaller) return
            Api.get("Call", callId) { r ->
                if (!disposed && r.ok && status == "ringing" && Tf.s(r.data, "status").let { it.isNotEmpty() && it != "ringing" }) setCall(r.data)
            }
            main.postDelayed(this, 2500)
        }
    }

    /**
     * 45 s without an answer: ask once more (a missed live update must not end a call that was picked up),
     * then end it as "no_answer" (if they picked up at that very moment, the server keeps the call going).
     */
    private val giveUp = Runnable {
        if (disposed || status != "ringing" || !isCaller) return@Runnable
        Api.get("Call", callId) { r ->
            if (disposed || status != "ringing") return@get
            val fresh = if (r.ok) r.data else null
            if (fresh != null && Tf.s(fresh, "status").let { it.isNotEmpty() && it != "ringing" }) { setCall(fresh); return@get }
            Api.invoke("endCall", JSONObject().put("call_id", callId).put("reason", "no_answer")) { er ->
                // lost / the server busy: sent again by itself until the server has it (23 Nov: a ring left behind
                // kept both people "busy")
                if (!er.ok && CallRules.endRetry(er.status)) CallEnder.end(callId, "no_answer")
                if (disposed) return@invoke
                er.data.optJSONObject("call")?.let { c -> if (Tf.s(c, "status") != status) setCall(c) }
            }
        }
    }

    /** the caller's microphone (and camera) is asked for while it rings, before anyone is billed */
    private var permAsked = false
    private fun askPermsWhileRinging() {
        if (permAsked) return
        permAsked = true
        host.askPerms(video) { ok ->
            // allowed: the phone's "call in progress" service from now on, so leaving True Find while it rings is safe
            if (ok) keep()
            if (disposed || ok || status != "ringing") return@askPerms
            error = "Allow ${if (video) "microphone and camera" else "microphone"} access for True Find, then call again."
            ending = true
            emit()
            CallEnder.end(callId) { r ->
                if (disposed) return@end
                val c = r.data.optJSONObject("call")
                if (r.ok && c != null) setCall(c) else if (!CallRules.endRetry(r.status)) ending = false
            }
        }
    }

    // ── active ──
    private fun startMedia() {
        if (mediaState != "idle" || role.isEmpty() || practice) return
        mediaState = "preparing"
        val m = CallMedia(ctx, callId, video, mediaListener)
        media = m
        if (muted) m.setMuted(true)
        if (camOff) m.setCamOff(true)
        if (speakerOn) m.setLoud(true)
        m.start()
        keep()
    }

    private val mediaListener = object : CallMedia.Listener {
        override fun onMediaState(state: String) {
            if (disposed) return
            mediaState = state
            if (state == "ready") { main.removeCallbacks(talk); main.post(talk) }
            emit()
        }
        override fun onMediaError(msg: String, detail: String) { if (!disposed) { error = msg; errorDetail = detail; emit() } }
        override fun onPeerJoined() { if (!disposed && !peerConnected) { peerConnected = true; emit() } }
        override fun onPeerLeft() { if (!disposed) hangUp() }
        override fun onPeerVideo(on: Boolean) { if (!disposed && peerVideoOn != on) { peerVideoOn = on; emit() } }
        override fun onPeerMuted(muted: Boolean) { if (!disposed && peerMuted != muted) { peerMuted = muted; if (muted) peerSpeaking = false; emit() } }
        override fun onNet(state: String) { if (!disposed && netState != state) { netState = state; emit() } }
        override fun onLevels(me: Boolean?, peer: Boolean?) {
            val now = SystemClock.elapsedRealtime()
            if (me == true) meAt = now
            if (peer == true) { peerAt = now; if (!peerConnected) { peerConnected = true; emit() } }
        }
    }

    /** keep-alive + how long the caller can still talk; when coins run out the server ends the call */
    private val tickRun = object : Runnable {
        override fun run() {
            if (disposed || status != "active") return
            tick()
            main.postDelayed(this, 15000)
        }
    }

    private var tickSent = 0L
    private var tickApplied = 0L
    var billingDelayed = false
        private set
    private val tickAgain = Runnable { if (!disposed && status == "active") tick(again = true) }
    private fun tick(again: Boolean = false) {
        val serial = ++tickSent
        Api.invoke("endCall", JSONObject().put("call_id", callId).put("action", "tick")) { r ->
            if (disposed || status != "active") return@invoke
            // a keep-alive lost to a busy server is sent again soon, not 15 s later (24 Nov: missed keep-alives for
            // 90 s let a running call count as over)
            if (serial < tickApplied) return@invoke
            if (!r.ok) {
                if (isPayer) { billingDelayed = true; emit() }
                if (!again && (r.status >= 500 || CallRules.retryStart(r.status))) {
                    main.removeCallbacks(tickAgain)
                    main.postDelayed(tickAgain, 2000)
                }
                return@invoke
            }
            tickApplied = serial
            billingDelayed = false
            main.removeCallbacks(tickAgain)
            val d = r.data
            if (d.has("coins") && !d.isNull("coins")) {
                coins = d.optLong("coins")
                coinsAt = SystemClock.elapsedRealtime()
            }
            // A tick just before a server minute boundary must not wait another 15s.
            val serverSeconds = d.optInt("seconds", -1)
            if (serverSeconds >= 0 && isPayer && !d.optBoolean("ended")) {
                val until = (15 - serverSeconds % 60 + 60) % 60
                if (until in 1..14) {
                    main.removeCallbacks(tickRun)
                    main.postDelayed(tickRun, until * 1000L + 100L)
                }
            }
            if (d.optBoolean("ended")) {
                if (d.optBoolean("ran_out")) ranOut = true
                val c = d.optJSONObject("call")
                if (c != null) setCall(c) else emit()
                return@invoke
            }
            // (8 Dec 2026, scale) the payer's coins come with the keep-alive: the wallet is not asked every 20 s too

            if (d.has("remaining_seconds") && !d.isNull("remaining_seconds")) {
                tickAt = SystemClock.elapsedRealtime()
                remaining = d.optLong("remaining_seconds")
                zeroAsked = false
                emit()
            }
        }
    }

    /**
     * the coin balance on the call screen (the wallet of this call's app), kept fresh while talking. (8 Dec 2026,
     * scale) the payer's coins come with the keep-alive every 15 s ([tick]): the wallet is asked only when no
     * keep-alive brought them in the last 40 s; the other side's coins don't change during a call: once a minute.
     */
    private var coinsAt = 0L
    private val walletRun = object : Runnable {
        override fun run() {
            if (disposed || status != "active") return
            val fromTick = isPayer && coinsAt > 0L && SystemClock.elapsedRealtime() - coinsAt < 40_000L
            val previousReceipt = tickApplied
            if (!fromTick) Api.invoke("getWallet", JSONObject().put("app", callApp)) { r ->
                val v = r.data.optJSONObject("wallet")?.opt("coins")
                if (!disposed && v is Number && previousReceipt == tickApplied) { coins = v.toLong(); emit() }
            }
            main.postDelayed(this, if (isPayer) 20000L else 60000L)
        }
    }

    /** the duration and the seconds left, every second; at 0 left the server is asked at once (it ends the call) */
    private val second = object : Runnable {
        override fun run() {
            if (disposed || status != "active") return
            val started = utcMs(Tf.s(call, "started_at"))
            if (started > 0) elapsed = maxOf(0L, (System.currentTimeMillis() - started) / 1000)
            if (keeping && keptSince == 0L && started > 0) keep() // the notification's clock, once the start time is known
            val left = secsLeft
            if (left == 0L && !zeroAsked) {
                zeroAsked = true
                Api.invoke("endCall", JSONObject().put("call_id", callId).put("action", "tick")) { r ->
                    if (disposed) return@invoke
                    val d = r.data
                    if (d.optBoolean("ended")) { if (d.optBoolean("ran_out")) ranOut = true; d.optJSONObject("call")?.let { setCall(it) } ?: emit() }
                }
            }
            emit()
            main.postDelayed(this, 1000)
        }
    }

    /** who is talking: the bars stay a moment after they stop, so they don't flicker between words */
    private val talk = object : Runnable {
        override fun run() {
            if (disposed || status != "active" || mediaState != "ready") { meSpeaking = false; peerSpeaking = false; return }
            val now = SystemClock.elapsedRealtime()
            val m = !muted && now - meAt < HOLD
            val p = now - peerAt < HOLD
            if (m != meSpeaking || p != peerSpeaking) { meSpeaking = m; peerSpeaking = p; emit() }
            main.postDelayed(this, 150)
        }
    }

    // ── over ──
    private val autoLeave = Runnable { if (!disposed) host.leave("/chats") }

    private fun onDone(previousStatus: String) {
        val c = call ?: return
        if (goingRandom) return
        host.finished(Tf.s(c, "id"))
        settled = Settled(status, Tf.n(c, "charged_coins").toLong(), Tf.n(c, "duration_seconds").toLong())
        val talked = Tf.s(c, "started_at").isNotEmpty() || Tf.n(c, "duration_seconds") > 0 || everConnected
        val playEnd = directEndCue.take(isRealDirectCall, previousStatus, status, talked)
        stopMedia(silenceUplink = playEnd)
        if (playEnd) Sounds.playEndAfterCall()
        meSpeaking = false; peerSpeaking = false
        // a call that was picked up: the stars first (the sheet leaves the screen itself when done)
        if (talked && !ratingAsked && !demoCallee) {
            ratingAsked = true
            rateAskRef = true
            // voice: the soft "Call ended" card shows for a moment before the stars sheet slides up
            if (isVoice) main.postDelayed({ if (!disposed) { rateAsk = true; emit() } }, 1600) else rateAsk = true
            return
        }
        if (rateAskRef) return
        if (ranOut && isPayer) return // stay so they can tap "Add coins"
        if (talked && isRealDirectCall) return // keep Reconnect available on the ended card
        if (isCaller && !talked && !isRandom) {
            main.post(autoLeave)
            return
        }
        // Keep the ended card for other cases.
        main.postDelayed(autoLeave, if (isVoice) 4500 else 3000)
    }

    /** the stars sheet closed: leave like before (a caller whose coins ran out stays to tap "Add coins") */
    fun afterRating() {
        rateAskRef = false
        rateAsk = false
        if ((ranOut && isPayer) || isRealDirectCall) { emit(); return }
        host.leave("/chats")
    }

    /** "Close" on a call that never connected: Random Match starts a new search, other calls go to Recent */
    fun onCallEnded() {
        if (practice) { host.leave(null); return }
        host.leave(if (isRandom) "/home?random=$type" else "/chats")
    }

    // ═════════════════ actions ═════════════════
    private val isRealDirectCall: Boolean get() = mode == Mode.REAL && !isRandom
    /** the other person's id ("" before the call is known) */
    val peerId: String get() = Tf.s(call, "caller_id").let { c -> if (c.isNotEmpty() && c == myId) Tf.s(call, "callee_id") else c }

    fun hangUp() = hangUpInternal(true)

    private fun hangUpInternal(closeRinging: Boolean) {
        if (ending) return
        ending = true
        if (practice) { practiceEnd(); return }
        // A staged ringing scene has a fabricated call ID and must never call the backend.
        if (mode == Mode.PREVIEW) { host.leave(null); return }
        // closeCall disposes this session and queues CallEnder even while still ringing.
        if (closeRinging && mode == Mode.REAL && isCaller && !isRandom &&
            status == "ringing" && !everConnected) {
            endCueOnExplicitExit = true
            host.leave("/chats")
            return
        }
        // Sent for sure (owner, 23 Nov: a hang-up lost on the way left the call "ringing" / "on" on the server, and
        // both people showed "busy"): when this answer is lost or the server is busy for a moment, CallEnder sends
        // it again by itself — the screen then learns the end from the live update / its own checks.
        CallEnder.end(callId) { r ->
            if (disposed) return@end
            if (r.ok) r.data.optJSONObject("call")?.let { setCall(it) }
            else if (CallRules.endRetry(r.status)) {
                // on its way again: if the screen still hasn't heard of the end in 20 s, it says so
                main.postDelayed({ if (!disposed && ending && !DONE.contains(status)) { error = r.error ?: "Could not end the call."; ending = false; emit() } }, 20000)
            }
            else { error = r.error ?: "Could not end the call."; ending = false; emit() }
        }
    }

    /** End and open the Wallet (the low-balance pill, the add-coins sheet, Go Premium) */
    fun endAndGo(to: String) {
        if (!practice) {
            endCueOnExplicitExit = true
            hangUpInternal(false)
        }
        host.leave(to)
    }

    fun toggleMute() { muted = !muted; media?.setMuted(muted); if (muted) meSpeaking = false; emit() }
    fun toggleCam() { camOff = !camOff; media?.setCamOff(camOff); emit() }

    /** my camera is the back one (Flip) */
    var backCam = false; private set
    /** Flip: front ↔ back camera on a video call with my camera on (owner, 23 Nov). The practice call's camera is
     *  flipped by its screen (CallView). */
    fun flipCam() {
        if (!video || camOff) return
        if (practice) { backCam = !backCam; emit(); return }
        val m = media ?: return
        if (m.switchCamera()) { backCam = m.usingBackCamera; emit() }
    }
    fun toggleSpeaker() { speakerOn = !speakerOn; media?.setLoud(speakerOn); emit() }

    // ═════════════════ voice → video (callSwitch, owner 20 Nov) ═════════════════
    private var videoAsking = false
    /** a short note for the screen ("Riya said not now" …), shown once */
    var videoNote: String? = null
    private var answerSeenAt = ""
    private var practiceVideoAsk = false
    private val myId: String get() = if (isCaller) Tf.s(call, "caller_id") else Tf.s(call, "callee_id")
    private val videoAskOpen: Boolean get() {
        if (practice) return practiceVideoAsk
        val by = Tf.s(call, "video_ask_by"); if (by.isEmpty() || status != "active") return false
        val at = utcMs(Tf.s(call, "video_ask_at"))
        return at > 0 && System.currentTimeMillis() - at < 30000
    }
    /** I asked to switch to video and wait for their answer */
    val videoAskMine: Boolean get() = isVoice && (videoAsking || (videoAskOpen && (practice || Tf.s(call, "video_ask_by") == myId)))
    /** they asked: the Accept / Not now sheet */
    val videoAskTheirs: Boolean get() = isVoice && !practice && videoAskOpen && Tf.s(call, "video_ask_by").let { it.isNotEmpty() && it != myId }
    val videoAskRate: Int get() = Tf.n(call, "video_ask_rate").toInt()
    /** the Switch to Video button: a voice call that is on, with someone on the other side */
    val canSwitchVideo: Boolean get() = isVoice && !ended && settled == null && (practice || (status == "active" && !demoCallee))

    private fun takeNote(n: String) { videoNote = n; emit() }

    /** "Video" on a voice call: my camera permission first, then the other person is asked */
    fun askVideo() {
        if (!canSwitchVideo || videoAskMine) return
        host.askPerms(true) { ok ->
            if (disposed) return@askPerms
            if (!ok) { takeNote("Allow camera access for True Find to switch to video."); return@askPerms }
            if (practice) {
                // the demo: she says yes after a moment (nothing billed)
                practiceVideoAsk = true; emit()
                main.postDelayed({
                    if (disposed || !practiceVideoAsk) return@postDelayed
                    practiceVideoAsk = false
                    call?.put("type", "video")
                    takeNote("${CallKit.firstName(otherName).ifEmpty { "They" }} accepted · video call on")
                }, 2500)
                return@askPerms
            }
            videoAsking = true; emit()
            Api.invoke("callSwitch", JSONObject().put("call_id", callId).put("action", "ask")) { r ->
                if (disposed) return@invoke
                videoAsking = false
                r.data.optJSONObject("call")?.let { if (Tf.s(it, "id") == callId) setCall(it) }
                if (!r.ok) takeNote(Tf.s(r.data, "message", "error").ifEmpty { r.error ?: "Could not switch to video. Try again." })
                else if (!video) takeNote("Asked ${CallKit.firstName(otherName).ifEmpty { "them" }} to switch to video")
                emit()
            }
        }
    }

    /** I take my request back (tap the button again while it waits) */
    fun cancelVideoAsk() {
        if (practice) { practiceVideoAsk = false; emit(); return }
        if (!videoAskOpen) return
        Api.invoke("callSwitch", JSONObject().put("call_id", callId).put("action", "cancel")) { r ->
            if (!disposed) r.data.optJSONObject("call")?.let { if (Tf.s(it, "id") == callId) setCall(it) }
        }
    }

    /** their request: Accept (my camera permission first) or Not now */
    fun answerVideo(accept: Boolean) {
        fun send(yes: Boolean) {
            Api.invoke("callSwitch", JSONObject().put("call_id", callId).put("action", "answer").put("accept", yes)) { r ->
                if (disposed) return@invoke
                r.data.optJSONObject("call")?.let { if (Tf.s(it, "id") == callId) setCall(it) }
                if (!r.ok && yes) takeNote(Tf.s(r.data, "message", "error").ifEmpty { r.error ?: "Could not switch to video." })
            }
        }
        if (!accept) { send(false); return }
        host.askPerms(true) { ok ->
            if (disposed) return@askPerms
            if (!ok) { takeNote("Allow camera access for True Find to switch to video."); send(false); return@askPerms }
            send(true)
        }
    }

    /** the call has just become a video call: the camera joins, and the time left is counted at the new price */
    private fun onSwitchedToVideo() {
        videoAsking = false
        main.post {
            if (disposed) return@post
            host.askPerms(true) { ok ->
                if (disposed) return@askPerms
                if (!ok) camOff = true
                media?.toVideo(camOff)
                keep()
                emit()
            }
            tick()
        }
    }

    /** the answer to MY request (declined / no coins / accepted), once */
    private fun videoAnswerSeen(prev: JSONObject, c: JSONObject) {
        val at = Tf.s(c, "video_ask_answer_at")
        if (at.isEmpty() || at == answerSeenAt) return
        answerSeenAt = at
        val askedByMe = Tf.s(prev, "video_ask_by").let { it.isEmpty() || it == myId } // (cleared by the answer)
        val who = CallKit.firstName(otherName).ifEmpty { "They" }
        when (Tf.s(c, "video_ask_answer")) {
            "declined" -> if (askedByMe && Tf.s(c, "type") != "video") videoNote = "$who said not now · still a voice call"
            "no_coins" -> videoNote = if (isPayer) "Not enough coins for video · add coins to switch" else "$who doesn't have enough coins for video"
            "accepted" -> videoNote = "Video call on"
        }
    }

    /** "Reconnect": the pink heart (the server marks the call, both phones see it live). done(error or null) */
    fun like(done: (String?) -> Unit) {
        if (practice) {
            practiceLiked = true; emit(); done(null)
            // she likes you back a few seconds after your heart (practice only)
            main.postDelayed({ if (!disposed && !practiceTheyLiked) { practiceTheyLiked = true; emit() } }, 6000)
            return
        }
        Api.invoke("callDate", JSONObject().put("call_id", callId).put("action", "like")) { r ->
            if (disposed) return@invoke
            if (r.ok) Api.get("Call", callId) { cr -> if (!disposed && cr.ok && Tf.s(cr.data, "id") == callId) setCall(cr.data) }
            done(if (r.ok) null else Tf.s(r.data, "message", "error").ifEmpty { "Could not send the heart. Try again." })
        }
    }

    // ═════════════════ practice (/demo-call) and test pictures ═════════════════
    private val practiceTick = object : Runnable {
        override fun run() {
            if (disposed || practiceEnded) return
            practiceSec += 1
            // the demo's coins would be used up now: it ends the way a real call does at 0 left
            if (mode == Mode.PRACTICE && secsLeft == 0L) { practiceEnd(); return }
            // made-up talking, 3 s each: her, you, both together, her again
            val phase = (practiceSec / 3) % 4
            peerSpeaking = phase == 0L || phase == 2L || phase == 3L
            meSpeaking = (phase == 1L || phase == 2L) && !muted
            emit()
            main.postDelayed(this, 1000)
        }
    }

    private fun startPractice() {
        val p = hint?.optJSONObject("peer") ?: JSONObject().put("name", "Riya")
        otherName = Tf.s(p, "name"); otherPhoto = Tf.s(p, "photo")
        val v = Tf.s(hint, "type") == "video"
        call = JSONObject().put("id", "demo").put("status", "active").put("type", if (v) "video" else "voice")
            .put("rate_coins", if (v) 45 else 15).put("caller_id", "me").put("callee_id", "demo-user").put("app", "truefind")
        role = "caller"
        profilesReady = true
        practiceRinging = hint?.optBoolean("skipRing") != true
        if (mode == Mode.PREVIEW) { practiceRinging = false; return }
        if (mode == Mode.PRACTICE) {
            Api.me { r ->
                if (disposed) return@me
                val id = Tf.s(r.data, "id")
                meName = Tf.s(r.data, "full_name")
                if (id.isNotEmpty()) loadProfile(id) { (n, ph) -> if (!disposed) { if (n.isNotEmpty()) meName = n; mePhoto = ph; emit() } }
            }
            Api.invoke("getWallet", JSONObject().put("app", "truefind")) { r ->
                val c = r.data.optJSONObject("wallet")?.opt("coins")
                if (!disposed && c is Number) { coins = c.toLong(); emit() }
            }
        }
        // a short "Calling…" moment first (like a real call ringing), then the call screen fades in
        if (practiceRinging) main.postDelayed({ if (!disposed) { practiceRinging = false; practiceSec = 0; emit(); main.postDelayed(practiceTick, 1000) } }, 1800)
        else main.postDelayed(practiceTick, 1000)
        emit()
    }

    private fun practiceEnd() {
        if (practiceRinging) { host.leave(null); return }
        if (practiceEnded) return
        practiceEnded = true
        practiceEndedAt = practiceSec
        meSpeaking = false; peerSpeaking = false
        emit()
        // End: the soft "Call ended" card shows first, then back to the page you came from
        main.postDelayed({ if (!disposed) host.leave(null) }, 1800)
    }

    /**
     * Test pictures only (emulator, made-up data, no server): put the screen into one state.
     * Stage screens of a real call: ringing · connecting · declined · missed · error.
     * Connected screens (talk/ended variants): words in [scene] switch parts on — talkp (she talks), talkm (I talk),
     * talkmp (both), muted, speaker, liked, theyliked, camoff, low (balance running low), ended, ranout, long.
     */
    fun preview(scene: String, me: String, meFace: String, peer: String, peerFace: String) {
        meName = me; mePhoto = meFace; otherName = peer; otherPhoto = peerFace
        coins = if (scene.contains("rich")) 164088 else 1250
        main.removeCallbacks(practiceTick)
        practiceRinging = false
        val base = call ?: JSONObject()
        fun asReal(st: String, r: String) {
            previewAsReal = true
            role = r
            profilesReady = true
            call = JSONObject(base.toString()).put("status", st).put("callee_id", "u2").put("caller_id", "u1")
            lastStatus = st
        }
        when (scene) {
            "ringing" -> asReal("ringing", "caller")
            "dialing" -> { previewAsReal = true; role = "caller"; profilesReady = true; call = null }
            "connecting" -> asReal("active", "callee")
            "declined" -> { asReal("declined", "caller"); settled = Settled("declined", 0, 0) }
            "missed" -> { asReal("missed", "caller"); settled = Settled("missed", 0, 0) }
            // a Reconnect call that could not reach her (True Find not in her Recents): "Riya is away · Connecting…"
            "away" -> { asReal("missed", "caller"); settled = Settled("missed", 0, 0); goingRandom = true }
            "error" -> {
                asReal("active", "caller")
                error = "Could not connect the call. Check your internet and try again."; errorDetail = "JOIN_TIMEOUT"
            }
            else -> {
                previewAsReal = false   // (test "pickup": it rang before)
                practiceSec = if (scene.contains("long")) 754 else 83
                previewStore = scene.contains("store")
                val talk = Regex("talk([mp]+)").find(scene)?.groupValues?.get(1).orEmpty()
                peerSpeaking = talk.contains("p")
                meSpeaking = talk.contains("m")
                if (scene.contains("muted")) { muted = true; meSpeaking = false }
                if (scene.contains("peermute")) { peerMuted = true; peerSpeaking = false }
                if (scene.contains("speaker")) speakerOn = true
                if (scene.contains("liked")) practiceLiked = true
                if (scene.contains("theyliked")) practiceTheyLiked = true
                if (scene.contains("camoff")) camOff = true
                if (scene.contains("peeroff")) peerVideoOn = false else peerVideoOn = true
                // made-up numbers that agree with each other (10 coins/min voice, 40 video, as the practice call)
                if (scene.contains("low")) { previewSecsLeft = 24; coins = if (video) 16 else 4 } // 24 s of talk left
                if (scene.contains("reconnect")) netState = "RECONNECTING"
                if (scene.contains("ended")) { practiceEnded = true; practiceEndedAt = 312; meSpeaking = false; peerSpeaking = false }
                if (scene.contains("ranout")) { ranOut = true; coins = 0 }
                if (scene.contains("charged")) previewCharge = Math.round((if (video) 45 else 15) * 312 / 60.0) // 5:12 talked, as the server bills
            }
        }
        emit()
    }
    /** test pictures: the page of a call that can't be opened ("Call not found.") */
    fun previewLoadError() { previewAsReal = true; call = null; loadError = "Call not found."; emit() }

    /** test pictures: a real call's stage screen is drawn (not the practice call) */
    private var previewAsReal = false
    /** the Play Store pictures: the page as a real call shows it ("Connected", the balance), not as the practice call */
    var previewStore = false; private set
    /** test pictures: the coins charged on the "Call ended" card */
    var previewCharge = 0L; private set
    /** test pictures: the low-balance pill and the seconds left */
    val previewLow: Boolean get() = previewSecsLeft != null

    // ═════════════════ "call in progress" while True Find is away (CallService) ═════════════════
    /** the service is held for this call (from the ringing, once the microphone is allowed, until the end) */
    private var keeping = false
    /** when the call started (the notification's clock counts from it); 0 = not known yet */
    private var keptSince = 0L

    /**
     * The call keeps its microphone (and on a video call the camera) when True Find leaves the screen — the Home
     * button, another app, the screen locked — through CallService, a foreground service with one quiet "call in
     * progress" notification. Called when my call rings and the microphone is allowed, when the sound starts and
     * when the call becomes a video call. Real calls only (not the practice call, not the test pictures).
     */
    private fun keep() {
        if (disposed || mode != Mode.REAL) return
        val st = status
        if (st != "ringing" && st != "active") return
        keeping = true
        keptSince = if (st == "active") maxOf(0L, utcMs(Tf.s(call, "started_at"))) else 0L
        val title = when { st == "ringing" -> "Calling…"; video -> "Video call in progress"; else -> "Voice call in progress" }
        CallService.hold(ctx, "call:$callId", title, "Tap to return to your call", "/call/" + android.net.Uri.encode(callId), video, keptSince)
    }

    /** the call is over or its screen closed: the service and its notification go */
    private fun unkeep() {
        if (!keeping) return
        keeping = false
        CallService.release(ctx, "call:$callId")
    }

    // ═════════════════ leaving ═════════════════
    private fun stopMedia(silenceUplink: Boolean = false) {
        unkeep()
        media?.stop(silenceUplink)
        media = null
        if (mediaState != "failed") mediaState = "idle"
    }

    /** The screen closes: a call that is still ringing or running ends (nobody keeps paying for a call with no sound). */
    fun dispose() {
        if (disposed) return
        val st = status
        // A call still ringing or running ends — also one whose record had not even come yet (a quick Cancel: before
        // 23 Nov that one was left ringing on the server, and both people counted as busy). Sent for sure (CallEnder).
        if (mode == Mode.REAL && !practice && !DONE.contains(st) && (st.isNotEmpty() || call == null)) {
            ending = true
            host.finished(callId)
            CallEnder.end(callId)
        }
        disposed = true
        main.removeCallbacksAndMessages(null)
        unsub?.invoke(); unsub = null
        Sounds.ringback(false)
        val playEnd = endCueOnExplicitExit && directEndCue.take(isRealDirectCall, st, "", false, explicitExit = true)
        stopMedia(silenceUplink = playEnd)
        if (playEnd) Sounds.playEndAfterCall()
    }

    /** the app came back on screen: a ringing call is checked at once */
    fun onAppVisible() { if (!disposed && status == "ringing" && isCaller) { main.removeCallbacks(ringPoll); main.post(ringPoll) } }
}
