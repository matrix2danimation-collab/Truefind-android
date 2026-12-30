package app.truefind.android

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject

/**
 * The native call screen (owner, 28 Dec 2026: his pick 12 C, the purple stage — [Stage] — for every call page, and 11 B, the
 * "Call ended" ticket with the stars in it — [EndedTicket]):
 *  - before pick-up and for calls that never connected: [StagePage] (Connecting… / Ringing… / Call declined / No answer), with
 *    Mute, Video, Speaker and the red End Call / Cancel / Close in the white sheet
 *  - the call itself, voice or video: [ConnPage] — the other person on the stage (video: their camera, mine in a small tile you
 *    can drag), Report, length and wallet on top; name, price, time left, Reconnect and the buttons in the sheet; the
 *    low-balance / reconnecting / error notes under the top line
 *  - after the call: the ticket (length, coins, "Add coins" when they ran out, the stars, Reconnect)
 *  - "Go to Chat": her Reconnect card with a small chat over the call (the call keeps going)
 */
@SuppressLint("ViewConstructor")
class CallView(
    ctx: Context,
    private val mgr: CallManager,
    callId: String,
    mode: CallSession.Mode,
    hint: JSONObject?,
    search: String,
    meId: String,
) : FrameLayout(ctx), CallSession.Host {
    // Match the call surface through the Android system bar.
    override fun onVisibilityAggregated(isVisible: Boolean) { super.onVisibilityAggregated(isVisible); CallKit.nightShown(this, isVisible, CallSurface.PAPER); SecureScreen.set(this, isVisible) }
    override fun onDetachedFromWindow() { CallKit.nightShown(this, false); SecureScreen.set(this, false); super.onDetachedFromWindow() }

    val session = CallSession(ctx, callId, mode, hint, search, meId, this)
    private val main = Handler(Looper.getMainLooper())
    val layer = TfLayer(this)
    private val stage = StagePage(ctx)
    private val conn = ConnPage(ctx)
    private var errorPage: View? = null
    private var shownConnected = false
    private var closing = false

    // web state of DateCallScreen
    private var hideUi = false
    private var landed = false
    private var flying = false
    private var likeErr = ""
    private var peerPage: PeerPage? = null
        set(v) { field = v; conn.strip() }   // (its page is white: the strip behind the clock is navy again)
    private var everVideo = false
    private var seenTheirs = false
    private var reportClose: (() -> Unit)? = null
    private var addCoinsClose: (() -> Unit)? = null
    private var endAskClose: (() -> Unit)? = null
    private var ratingOpen = false
    private var videoAskClose: (() -> Unit)? = null

    init {
        isClickable = true // nothing under the call can be tapped
        clipChildren = false
        setBackgroundColor(CallSurface.PAPER)
        addView(stage, LayoutParams(-1, -1))
        addView(conn, LayoutParams(-1, -1))
        conn.visibility = GONE
        stage.visibility = GONE
        // (a pop-up dims the page: the bright strip behind the clock goes with it)
        layer.onChange = { stage.covered = layer.open; conn.strip() }
    }

    fun start() { session.start(); changed() }

    // ═════════════════ CallSession.Host ═════════════════
    override fun changed() { if (!closing) render() }
    override fun leave(to: String?) { mgr.closeCall(this, to) }
    override fun randomInstead(type: String, insteadOf: String) { mgr.randomInstead(this, type, insteadOf) }
    override fun askPerms(video: Boolean, done: (Boolean) -> Unit) = mgr.askPerms(video, done)
    override fun finished(id: String) = mgr.markFinished(id)

    /** the screen goes away (the manager removes it) */
    fun dispose() {
        flushStars()
        closing = true
        main.removeCallbacksAndMessages(null)
        layer.closeAll()
        peerPage?.dispose()
        conn.practiceCam?.stop()
        session.dispose()
    }

    // ═════════════════ drawing (a re-render after every change) ═════════════════
    private fun render() {
        val s = session
        // the call ended while its screen was put aside (the coin Wallet is open): it closes there, the member stays
        if (mgr.minimized && mgr.view === this && s.screenState == "ended") { leave(null); return }
        if (s.loadError.isNotEmpty() && s.call == null) { showError(s.loadError); return }
        if (s.showConnected) {
            if (!shownConnected) {
                shownConnected = true
                stage.visibility = GONE
                conn.visibility = VISIBLE
                conn.enter()
                safetyTip(false)
            }
            conn.bind()
        } else {
            if (shownConnected) { shownConnected = false; conn.visibility = GONE }
            if (stage.visibility != VISIBLE) { stage.visibility = VISIBLE; stage.enter() }
            stage.bind()
        }
        // the stars are part of the "Call ended" ticket (his pick 11 B, 28 Dec 2026): once, for a call that was picked up
        if (s.rateAsk && shownConnected && !ratingOpen) { ratingOpen = true; askStars() }
        // voice → video: their request (Accept / Not now), my notes ("said not now" …)
        if (s.videoAskTheirs && videoAskClose == null && s.settled == null) {
            videoAskClose = CallSheets.videoAsk(this, s.otherName, s.isPayer, s.videoAskRate,
                onAccept = { videoAskClose = null; s.answerVideo(true) },
                onDecline = { videoAskClose = null; s.answerVideo(false) })
        } else if (!s.videoAskTheirs && videoAskClose != null) { videoAskClose?.invoke(); videoAskClose = null }
        s.videoNote?.let { n -> s.videoNote = null; if (shownConnected) toast(n, 3200, camera = true) }
        // the call is over: the in-call report sheet closes (as setReportOpen(false)), and so does "End this call?"
        if (s.settled != null || s.ended) { reportClose?.invoke(); reportClose = null; endAskClose?.invoke(); endAskClose = null }
    }

    private fun showError(msg: String) {
        if (errorPage != null) return
        stage.visibility = GONE; conn.visibility = GONE
        val ctx = context
        val page = FrameLayout(ctx).apply { setBackgroundColor(One.PAGE); isClickable = true }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(Ui.dpi(32f), 0, Ui.dpi(32f), 0) }
        col.addView(One.dialogIcon(ctx, CallKit.svg(CallKit.PHONE, 28f, One.PRI), size = 64f))
        col.addView(One.title(ctx, msg, 22f).apply { gravity = Gravity.CENTER; maxLines = 4 }, Tf.ll(Tf.M, Tf.W, t = 16f))
        col.addView(One.btn(ctx, "Go back", "second") { leave(null) }, Tf.ll(Ui.dpi(200f), Ui.dpi(One.BTN), t = 22f))
        page.addView(col, LayoutParams(-1, -1))
        errorPage = page
        addView(page, LayoutParams(-1, -1))
    }

    // ═════════════════ the phone's Back ═════════════════
    /**
     * Back: a sheet closes first, then Go to Chat goes back to the call; on the call itself it asks first —
     * "End this call?" (owner, 19 Nov: one Back, a swipe or the phone's back button, used to cut the call without
     * End being pressed). A second Back closes the question and the call goes on.
     */
    fun onBack(): Boolean {
        if (layer.back()) return true
        peerPage?.let { if (it.back()) return true; if (!session.ended) { closePeer(); return true } }
        val s = session
        if (errorPage != null) { leave(null); return true }
        val st = s.screenState
        if (st == "ended" || s.settled != null) { leave(null); return true }
        // ringing / connecting / talking (a practice call too): ask before ending it
        askEnd()
        return true
    }

    /** the red End button (a call that is on): "Exit" (it goes on, its screen put aside) or "End call" */
    private fun askExitOrEnd() {
        if (endAskClose != null) return
        endAskClose = CallSheets.exitOrEnd(this,
            onExit = { endAskClose = null; mgr.putAside() },
            onEnd = { endAskClose = null; session.hangUp() },
            onStay = { endAskClose = null })
    }

    private fun askEnd() {
        if (endAskClose != null) return
        val ringing = session.screenState == "ringing" || session.screenState == "connecting"
        endAskClose = CallSheets.endCall(this, ringing, onStay = { endAskClose = null }) {
            endAskClose = null
            session.hangUp()
        }
    }

    // ═════════════════ toasts and the heart ═════════════════
    private var toastView: View? = null
    private val hideToast = Runnable { toastView?.let { v -> v.animate().alpha(0f).setDuration(180).withEndAction { (v.parent as? ViewGroup)?.removeView(v); if (toastView === v) toastView = null }.start() } }
    fun toast(text: String, ms: Long, camera: Boolean = false) {
        main.removeCallbacks(hideToast)
        toastView?.let { (it.parent as? ViewGroup)?.removeView(it) }
        val ctx = context
        val v = Tf.row(ctx).apply {
            background = One.toastBg()
            setPadding(Ui.dpi(16f), Ui.dpi(10f), Ui.dpi(18f), Ui.dpi(10f))
            addView(ImageView(ctx).apply { setImageDrawable(if (camera) CallKit.svg(CallKit.CAMERA, 16f, Color.WHITE) else CallKit.heart(16f)) }, Tf.ll(Ui.dpi(16f), Ui.dpi(16f), r = 8f))
            addView(CallKit.t(ctx, text, 14f, Color.WHITE).apply { maxLines = 2; maxWidth = if (session.video) resources.displayMetrics.widthPixels - Ui.dpi(TILE_ROOM + 14f + 58f) else Ui.dpi(300f) })
        }
        val lp = LayoutParams(-2, -2, Gravity.TOP or if (session.video) Gravity.START else Gravity.CENTER_HORIZONTAL).apply { topMargin = Ui.dpi(74f); leftMargin = if (session.video) Ui.dpi(14f) else 0 }
        conn.addView(v, lp)
        v.alpha = 0f; v.translationY = -Ui.dp(14f)
        v.animate().alpha(1f).translationY(0f).setDuration(300).setInterpolator(CallKit.EASE_OUT).start()
        toastView = v
        main.postDelayed(hideToast, ms)
    }

    /**
     * The first video call on this phone (launch safety, 15 Dec 2026): a short "Stay safe" card at the top for 9 s —
     * never share personal details, screenshots are blocked, Report is at the top left. Once per phone.
     */
    private fun safetyTip(force: Boolean) {
        val s = session
        val prefs = context.getSharedPreferences("tf_safety", Context.MODE_PRIVATE)
        if (!force && (s.practice || !s.video || prefs.getBoolean("video_tip", false))) return
        if (!force) prefs.edit().putBoolean("video_tip", true).apply()
        main.removeCallbacks(hideToast)
        toastView?.let { (it.parent as? ViewGroup)?.removeView(it) }
        val ctx = context
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = One.card()
            setPadding(Ui.dpi(14f), Ui.dpi(12f), Ui.dpi(14f), Ui.dpi(14f))
            contentDescription = "Stay safe"
        }
        val head = Tf.row(ctx)
        head.addView(ImageView(ctx).apply { setImageDrawable(CallKit.svg(CallKit.SHIELD, 18f, One.PRI)) }, Tf.ll(Ui.dpi(18f), Ui.dpi(18f), r = 8f))
        head.addView(One.title(ctx, "Stay safe", 17f), Tf.ll(0, Tf.W, 1f))
        head.addView(ImageView(ctx).apply {
            setImageDrawable(CallKit.lu("<path d=\"M18 6 6 18\"/><path d=\"m6 6 12 12\"/>", 18f, One.SUB)); scaleType = ImageView.ScaleType.CENTER
            contentDescription = "Close"; setOnClickListener { main.removeCallbacks(hideToast); hideToast.run() }
        }, Tf.ll(Ui.dpi(28f), Ui.dpi(28f)))
        card.addView(head)
        card.addView(CallKit.t(ctx, "Never share your number, address or bank details. Screenshots are blocked. If anything feels wrong, tap Report.", 13.5f, One.SUB, 400).apply {
            setLineSpacing(0f, 1.15f); maxWidth = Ui.dpi(320f)
        }, Tf.ll(t = 3f))
        val lp = LayoutParams(-1, -2, Gravity.TOP).apply { topMargin = Ui.dpi(if (session.video) 198f else 74f); leftMargin = Ui.dpi(14f); rightMargin = Ui.dpi(14f) }   // (under my own small camera)
        conn.addView(card, lp)
        card.alpha = 0f; card.translationY = -Ui.dp(14f)
        card.animate().alpha(1f).translationY(0f).setDuration(300).setInterpolator(CallKit.EASE_OUT).start()
        toastView = card
        main.postDelayed(hideToast, 9000)
    }

    /** Reconnect: the mark bursts, flies to her name and stays there until the call ends */
    private fun like(btn: View, heartPart: View) {
        val s = session
        if (s.iLiked || landed || flying) return
        HeartBurst.play(heartPart, this)
        likeErr = ""
        val a = IntArray(2); heartPart.getLocationInWindow(a)
        val target = conn.heart   // (its place beside the name in the sheet)
        val b = IntArray(2); target.getLocationInWindow(b)
        val me = IntArray(2); getLocationInWindow(me)
        val x = a[0] - me[0] + heartPart.width / 2f; val y = a[1] - me[1] + heartPart.height / 2f - Ui.dp(10f)
        val tx = b[0] - me[0] + Ui.dp(14f); val ty = b[1] - me[1] + Ui.dp(14f)
        fly(x, y, tx - x, ty - y)
        flying = true
        conn.bind()
        s.like { e ->
            flying = false
            landed = e == null
            likeErr = e.orEmpty()
            if (e != null) toast(e,3000)
            else toast(if (s.practice) "Practice only · Hi simulated" else "Hi 👋 · Saved in Reconnect",2600)
            conn.bind()
        }
        @Suppress("UNUSED_EXPRESSION") btn
    }

    private fun fly(x: Float, y: Float, dx: Float, dy: Float) {
        val size = Ui.dpi(40f)
        val v = ImageView(context).apply { setImageDrawable(CallKit.heart(40f)); elevation = Ui.dp(60f) }
        addView(v, LayoutParams(size, size))
        val ease = android.view.animation.PathInterpolator(.45f, .05f, .35f, 1f)
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1000
            addUpdateListener {
                val t = it.animatedValue as Float
                val (ox, oy, sc) = if (t < .25f) { val e = ease.getInterpolation(t / .25f); Triple(-30f * e, -70f * e, 1f + .35f * e) }
                else { val e = ease.getInterpolation((t - .25f) / .75f); Triple(-30f + (dx / Ui.density + 30f) * e, -70f + (dy / Ui.density + 70f) * e, 1.35f - .85f * e) }
                v.x = x + Ui.dp(ox) - size / 2f; v.y = y + Ui.dp(oy) - size / 2f
                v.scaleX = sc; v.scaleY = sc
            }
            addListener(object : android.animation.AnimatorListenerAdapter() { override fun onAnimationEnd(a: android.animation.Animator) { removeView(v) } })
            start()
        }
    }

    // ═════════════════ sheets and the Go to Chat page ═════════════════
    /**
     * "+" after the balance (and "Add coins" on the low-balance note): the coin Wallet opens and the call goes on
     * (owner, 19 Nov — before, the call ended and Back then led to Recent). The call screen is put aside while the
     * Wallet is open; Back there (or "Return") comes back to this call.
     */
    private fun openAddCoins() {
        // the Wallet of the app this call is paid from (the balance on this screen is that one too)
        mgr.minimizeTo("/wallet?app=${session.callApp}&tab=coins")
    }

    private fun openReport() {
        val s = session
        reportClose = CallSheets.report(this, s, s.otherName, onClose = { reportClose = null; conn.bind() }) {
            reportClose = null
            s.ratingAsked = true
            s.hangUp()
        }
        conn.bind()
    }

    private fun reconnectButton(ctx: Context, solid: Boolean, click: () -> Unit) = Tf.row(ctx, Gravity.CENTER).apply {
        val fg = if (solid) Color.WHITE else One.PRI
        background = One.btnBg(if (solid) "main" else "soft")
        setPadding(Ui.dpi(16f), 0, Ui.dpi(18f), 0)
        addView(ReconnectGlyph(ctx, fg, if (solid) One.PRI else One.TINT), Tf.ll(Ui.dpi(25f), Ui.dpi(25f), r = 7f))
        addView(CallKit.t(ctx, "Reconnect", 15f, fg, 700))
        contentDescription = "Reconnect chat"
        setOnClickListener { click() }
        Ui.pressable(this, .96f)
    }

    private var reconnecting = false
    /** Reconnect on "Call ended" (owner, 24 Dec 2026): "Hi 👋" goes to this very person and our chat opens; if that can't be
     *  done now, Reconnect opens, where their request waits on top */
    private fun reconnectNow() {
        val who = session.peerId
        if (reconnecting) return
        if (session.practice || who.isEmpty()) { leave("/chats"); return }
        reconnecting = true
        Api.invoke("reconnect", JSONObject().put("action", "start").put("other_user_id", who).put("stay", true)) { r ->
            reconnecting = false
            if (closing) return@invoke
            val id = r.data.optString("match_id")
            leave(if (r.ok && id.isNotEmpty()) "/chat/$id" else "/chats")
        }
    }

    // ── the stars on the ticket ──
    private var starN = 0
    private var starsSent = false
    private var cantRate = false
    private val sendStars = Runnable { flushStars() }

    /** Back on the ticket: to Reconnect, where the request of this call waits */
    private fun leaveEnded() { if (session.practice) session.onCallEnded() else leave("/chats") }

    /** can this call be rated? (only calls that were picked up, once per call) — if not, the ticket shows no stars */
    private fun askStars() {
        val s = session
        // (the ticket is seen for a moment even then: a Random call goes on to Reconnect by itself after it)
        val none = { cantRate = true; conn.over.noStars(); main.postDelayed({ if (!closing) { ratingOpen = false; s.afterRating() } }, if (s.practice) 0L else 4000L); Unit }
        if (s.practice) { none(); return }
        if (starN > 0 || starsSent) return
        Api.invoke("callFeedback", JSONObject().put("action", "status").put("call_id", s.callId)) { r ->
            if (!closing && starN == 0 && !starsSent && !(r.ok && r.data.optBoolean("can_rate"))) none()
        }
    }
    /** a star was tapped: sent a moment later, so another star can still be chosen; one or two stars wait longer (Report is there) */
    private fun starsPicked(n: Int) {
        if (starsSent) return
        starN = n
        main.removeCallbacks(sendStars)
        main.postDelayed(sendStars, if (n <= 2) 7000L else 1500L)
    }
    private fun flushStars() {
        main.removeCallbacks(sendStars)
        val n = starN; val s = session
        if (n == 0 || starsSent || closing) return
        starsSent = true
        conn.over.thanks()
        if (!s.practice) Api.invoke("callFeedback", JSONObject().put("action", "rate").put("call_id", s.callId).put("stars", n).put("tags", org.json.JSONArray()).put("comment", "")) { r ->
            if (!closing && !r.ok && r.status != 409) { starsSent = false; starN = 0; conn.over.again("Not sent. Tap a star again.") } else starsDone()
        }
    }
    private fun starsDone() {
        AppReview.afterCall(AppReview.activityOf(context), session.seconds)
        if (!closing) main.postDelayed({ if (!closing) { ratingOpen = false; session.afterRating() } }, 1500)
    }
    /** "Something wrong? Report Riya" under one or two stars: the sheet with the reasons sends the stars too */
    private fun reportFromStars(n: Int) {
        main.removeCallbacks(sendStars)
        if (starsSent) return
        CallSheets.lowStars(this, session, session.otherName, n, onDone = { starsSent = true; conn.over.thanks(); starsDone() }, onSkip = { starsPicked(n) })
    }

    private fun openPeer() {
        if (peerPage != null) return
        val p = PeerPage(context, session) { closePeer() }
        peerPage = p
        addView(p, LayoutParams(-1, -1))
        p.elevation = Ui.dp(40f)
        p.alpha = 0f; p.animate().alpha(1f).setDuration(160).start()
        conn.bind()
    }

    private fun closePeer() {
        val p = peerPage ?: return
        peerPage = null
        p.dispose()
        p.animate().alpha(0f).setDuration(160).withEndAction { removeView(p) }.start()
        conn.bind()
    }

    /** the PeerPage's clock and bars follow the call */
    private fun tickPeer() { peerPage?.tick(session.seconds, session.meSpeaking || session.peerSpeaking) }

    // ═════════════════════════════════════════════════════════════════════════
    // The stage: before pick-up and calls that never connected (CallStageScreen)
    // ═════════════════════════════════════════════════════════════════════════
    private inner class StagePage(ctx: Context) : Stage.Page(ctx) {
        private lateinit var mute: CallKit.RoundBtn
        private lateinit var videoControl: CallKit.RoundBtn
        private lateinit var speaker: CallKit.RoundBtn
        private lateinit var btn: CallKit.RoundBtn
        private var action = ""

        /** the four buttons; a voice call's are as big as on the call itself, so nothing jumps when it is picked up */
        private fun controls(voice: Boolean) {
            val ctx = context; val sz = if (voice) 56f else 58f
            mute = Stage.ctl(ctx, "Mute", CallKit.MIC_ON, sz) { session.toggleMute() }
            videoControl = Stage.ctl(ctx, "Video", CallKit.CAMERA, sz) { if (session.video) session.toggleCam() }
            speaker = Stage.ctl(ctx, "Speaker", CallKit.SPEAKER, sz) { session.toggleSpeaker() }
            btn = Stage.end(ctx, "Cancel", if (voice) 56f else 64f) { onButton() }
            buttons.removeAllViews()
            buttons.addView(Stage.row(ctx, mute, videoControl, speaker, btn), LayoutParams(-1, -2))
        }

        init {
            controls(false)
            waveL.visibility = GONE; waveR.visibility = GONE   // (nobody talks yet: the rings show that it rings)
        }

        fun bind() {
            val s = session
            val ss = s.screenState
            val stg = if (ss == "ended") "ended" else if (ss == "ringing") "ringing" else "calling"
            val who = CallKit.firstName(s.otherName)
            // a voice call is the white page with both of us from the first moment (owner, 30 Dec 2026); video keeps the stage
            if (s.video == (wait != null)) { voice(!s.video); controls(!s.video) }
            title.text = if (s.video) "Video call" else "Voice call"
            val outgoing = stg != "ended" && !s.goingRandom &&
                (s.isCaller || s.call == null || s.practice)
            for (control in listOf(mute, videoControl, speaker)) control.visibility = if (outgoing) VISIBLE else GONE
            if (outgoing) {
                bindSwitch(mute, if (s.muted) "Unmute" else "Mute",
                    if (s.muted) CallKit.MIC else CallKit.MIC_ON, s.muted)
                bindSwitch(videoControl, if (!s.video) "Video" else if (s.camOff) "Camera off" else "Camera",
                    if (s.camOff) CallKit.CAMERA_OFF else CallKit.CAMERA, s.video && s.camOff)
                videoControl.isEnabled = s.video
                videoControl.alpha = if (s.video) 1f else .45f
                videoControl.contentDescription = when {
                    !s.video -> "Video available after answer"
                    s.camOff -> "Turn camera on"
                    else -> "Turn camera off"
                }
                bindSwitch(speaker, if (s.speakerOn) "Speaker on" else "Speaker",
                    if (s.speakerOn) CallKit.SPEAKER_ON else CallKit.SPEAKER, s.speakerOn)
            }
            person.set(s.otherPhoto)
            // a Reconnect call that can't reach her: "Riya is away · Connecting you to someone online…"
            if (s.goingRandom) {
                name.showLabel(R.string.label_call_view_is_away, who.ifEmpty { "She" })
                line.setText(R.string.label_call_view_connecting_you_to_someone_online); line.visibility = VISIBLE
                sub.setText(R.string.label_call_view_finding_someone_online); sub.visibility = VISIBLE; dot.visibility = VISIBLE
                person.pale = true
                rings.on = true
                action = "close"
                btn.set("Cancel", One.RED, 0f, Color.TRANSPARENT, CallKit.svg(CallKit.PHONE, 31f))
                both(name.text, line.text, who, 1, false)
                return
            }
            val st = s.settled
            words(name, if (stg == "ended") s.settledText else who.ifEmpty { "…" })
            words(sub, when { s.error.isNotEmpty() || stg == "ended" -> ""; stg == "ringing" -> "Ringing…"; else -> "Connecting…" })
            dot.visibility = sub.visibility
            words(line, when {
                s.practice -> "${if (s.video) "Video" else "Voice"} demo call · nothing billed"
                s.error.isNotEmpty() -> "${s.error}${if (s.errorDetail.isNotEmpty()) " (${s.errorDetail})" else ""}"
                stg == "ended" && st != null && st.seconds > 0 -> "Duration ${CallKit.fmt(st.seconds)}"
                stg == "ended" -> who
                else -> s.otherCity
            })
            person.pale = stg == "ended"
            rings.on = stg != "ended"
            action = if (stg == "ended") "close" else "end"
            val label = if (stg == "ended") "Close" else if (outgoing) "End" else if (s.status == "active" && !s.practice) "End" else "Cancel"
            btn.set(label, One.RED, 0f, Color.TRANSPARENT, CallKit.svg(CallKit.PHONE, 31f))
            both(if (stg == "ended") s.settledText else if (s.error.isNotEmpty()) "Not connected" else if (stg == "ringing") "Ringing…" else "Connecting…",
                if (stg == "ended" && (st == null || st.seconds <= 0)) "" else line.text, who, if (stg == "ended" || s.error.isNotEmpty()) 0 else if (s.isCaller || s.call == null) 1 else -1, stg == "ended")
        }
        private fun both(state: CharSequence, note: CharSequence, who: String, way: Int, over: Boolean) {
            val s = session
            wait?.bind("Voice call", state.toString(), note.toString(), who.ifEmpty { "…" }, if (s.showLeft && !s.practice && !over) s.rate else 0,
                s.otherPhoto, s.mePhoto.ifEmpty { CallPair.mine(context) }, way, over)
        }

        private fun bindSwitch(button: CallKit.RoundBtn, label: String, icon: String, selected: Boolean) =
            button.set(label, if (selected) One.TINT2 else One.TINT, 0f, Color.TRANSPARENT, CallKit.svg(icon, 25f, if (selected) One.PRI else One.DEEP))

        // "End" on a call that is on asks first (Exit / End call); "Cancel" while it still rings stops it at once
        private fun onButton() { if (action == "close") session.onCallEnded() else if (session.status == "active" && !session.practice) askExitOrEnd() else session.hangUp() }
    }

    // ═════════════════════════════════════════════════════════════════════════
    // The call itself: voice and video
    // ═════════════════════════════════════════════════════════════════════════
    /**
     * Voice: the white page with the two of us and the wave between us ([CallPair], his pick 12 B, 29 Dec 2026).
     * Video (28 Dec 2026, his pick 12 C): the purple stage with the other person standing on it and voice bars that move while
     * they talk; on top Report, the kind of call with its length, and the wallet ticket; in the white sheet their name, the price
     * and the time the coins last, Reconnect, and the four buttons. On a video call their camera fills the stage.
     */
    private inner class ConnPage(ctx: Context) : FrameLayout(ctx) {
        private val isVideo get() = session.video
        private var built = false
        private var builtVideo = false
        private var up = false
        private var filmOn = false

        private var page: LinearLayout? = null
        private val person = Stage.Person(ctx)
        private val waveL = Stage.leftBars(ctx)
        private val waveR = Stage.rightBars(ctx)

        // video: their camera over the stage
        private val videoLayer = FrameLayout(ctx)
        private val poster = CoverImage(ctx)
        private val remoteBox = FrameLayout(ctx)
        private val shade = GradientView(ctx, intArrayOf(Color.argb(166, 8, 17, 37), Color.argb(0, 8, 17, 37), Color.argb(0, 8, 17, 37), Color.argb(90, 8, 17, 37)), floatArrayOf(0f, .26f, .7f, 1f))
        private val camChip = Tf.row(ctx, Gravity.CENTER)
        private val camDot = CallKit.blinkDot(ctx, Stage.DOT)
        private val camIcon = ImageView(ctx).apply { setImageDrawable(CallKit.svg(CallKit.CAMERA_OFF, 15f, Color.WHITE)) }
        private val camText = CallKit.t(ctx, "", 13.5f, Color.WHITE, 700)

        // on top
        private lateinit var head: View
        private lateinit var title: TextView
        private lateinit var clock: TextView
        private lateinit var ticket: WalletTicket
        private lateinit var reportBtn: View

        // the sheet
        private lateinit var sheet: LinearLayout
        private val name = One.title(ctx, "…", 29f)
        /** the Reconnect mark beside the name once it was asked for (it flies here) */
        val heart = HeartBadge(ctx, "You asked to Reconnect")
        private val infoCoin = HD.coin(ctx)
        private val infoA = CallKit.t(ctx, "", 13.5f, One.INK, 700)
        private val infoB = CallKit.t(ctx, "", 13.5f, One.SUB, 400).apply { fontFeatureSettings = "tnum" }
        private lateinit var vHeartBtn: LinearLayout
        private lateinit var vHeartSign: View
        private lateinit var vGoChat: LinearLayout

        // video: my own camera
        private val tile = FrameLayout(ctx)
        private val tileBox = FrameLayout(ctx)
        private val tilePhoto = CoverImage(ctx)
        private val localCameraOff = CallKit.t(ctx, "Camera off", 11f, Color.WHITE, 700).apply {
            gravity = Gravity.CENTER
            background = Tf.box(Color.argb(220, 39, 34, 44), 8f)
            visibility = GONE
        }
        private val tileFace = CallFace(ctx, 84f, 0f, shadow = false)
        private val tileBorder = View(ctx)
        private val tileHeart = HeartBadge(ctx, "wants to Reconnect with you")
        private var tileX = 0f; private var tileY = 0f
        private var posterKey = "?"
        private var tileKey = "?"
        private var pillsKey = "?"
        private var lastMuted: Boolean? = null
        private var lastSpeaker: Boolean? = null
        private var lastCamOff: Boolean? = null
        private var lastTileTalk: Boolean? = null
        var practiceCam: PracticeCam? = null

        private var lastBilled = 0
        private lateinit var muteBtn: CallKit.RoundBtn
        private lateinit var camBtn: CallKit.RoundBtn
        private lateinit var videoBtn: CallKit.RoundBtn
        private var lastVideoAsk: Boolean? = null
        private lateinit var speakerBtn: CallKit.RoundBtn
        private var flipBtn: CallKit.RoundBtn? = null
        private var lastFlipOk: Boolean? = null
        private var lastHidden: Boolean? = null
        private lateinit var showBtns: TextView

        // over everything
        private val pills = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(Ui.dpi(24f), 0, Ui.dpi(24f), 0) }
        val over = EndedTicket(ctx, { leaveEnded() }, { reconnectNow() }, { leave("/wallet") }, { n -> starsPicked(n) }, { n -> reportFromStars(n) })
        private var greyAnim: ValueAnimator? = null
        private var greyed = false

        /** the voice call's page: both of us and the wave between us (his pick 12 B) */
        private var pair: CallPair? = null

        init { clipChildren = false }

        // (a video call) the purple goes up behind the phone's clock while the stage shows; over their camera, "Call ended" and the
        // white voice call that strip is navy
        fun strip() = CallKit.stageShown(this, up && built && builtVideo && !session.ended && !filmOn && !layer.open && peerPage == null)
        override fun onVisibilityAggregated(isVisible: Boolean) { super.onVisibilityAggregated(isVisible); up = isVisible; strip() }
        override fun onDetachedFromWindow() { CallKit.stageShown(this, false); super.onDetachedFromWindow() }

        private fun build() {
            built = true
            builtVideo = isVideo
            val v = builtVideo
            val ctx = context
            removeAllViews()
            // the buttons are made new below: their look is set again by bind() (muted, speaker on … stay right)
            lastMuted = null; lastSpeaker = null; lastCamOff = null; lastVideoAsk = null; lastHidden = null; flipBtn = null; lastFlipOk = null
            setBackgroundColor(One.PAGE)
            title = if (v) One.title(ctx, "Video call", 19f, Color.WHITE) else CallKit.t(ctx, "Voice call", 15f, One.SUB, 700)
            clock = if (v) CallKit.t(ctx, "00:00", 14f, Stage.SOFT, 700) else One.title(ctx, "00:00", 46f)
            clock.fontFeatureSettings = "tnum"; clock.maxLines = 1
            ticket = WalletTicket(ctx, dark = v).apply { setOnClickListener { openAddCoins() }; Ui.pressable(this, .95f) }
            val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; clipChildren = false }
            page = col
            val scene = FrameLayout(ctx).apply { clipChildren = false }
            if (!v) buildPair(ctx, col, scene) else {
            pair = null
            scene.addView(Stage.Back(ctx), LayoutParams(-1, -1))
            val room = FrameLayout(ctx).apply { clipChildren = false }
            room.addView(person.free(), LayoutParams(-1, -1))
            scene.addView(room, LayoutParams(-1, -1).apply { topMargin = Ui.dpi(Stage.TOP); bottomMargin = Ui.dpi(Stage.OVER) })
            scene.addView(waveL.free(), LayoutParams(-2, -2, Gravity.START or Gravity.CENTER_VERTICAL).apply { leftMargin = Ui.dpi(16f); topMargin = Ui.dpi(40f) })
            scene.addView(waveR.free(), LayoutParams(-2, -2, Gravity.END or Gravity.CENTER_VERTICAL).apply { rightMargin = Ui.dpi(16f); topMargin = Ui.dpi(84f) })
            run {
                videoLayer.free().removeAllViews()
                videoLayer.addView(poster, LayoutParams(-1, -1))
                videoLayer.addView(remoteBox, LayoutParams(-1, -1))
                videoLayer.addView(shade, LayoutParams(-1, -1))
                scene.addView(videoLayer, LayoutParams(-1, -1))
                scene.setOnClickListener { hideUi = !hideUi; bind() }
                camChip.free().removeAllViews()
                camChip.background = Tf.box(Stage.GLASS, 999f, 1f, Color.argb(77, 255, 255, 255))
                camChip.setPadding(Ui.dpi(13f), Ui.dpi(6f), Ui.dpi(13f), Ui.dpi(6f))
                camChip.addView(camDot, Tf.ll(Ui.dpi(7f), Ui.dpi(7f), r = 7f))
                camChip.addView(camIcon, Tf.ll(Ui.dpi(15f), Ui.dpi(15f), r = 7f))
                camChip.addView(camText)
                scene.addView(camChip, LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = Ui.dpi(Stage.OVER + 14f) })
            }

            // on top: Report at the left, the kind of call and its length in the middle, the coins at the right
            val top = Tf.row(ctx).apply { setPadding(Ui.dpi(One.SIDE), 0, Ui.dpi(One.SIDE), 0); clipChildren = false; clipToPadding = false }
            reportBtn = Stage.round(ctx, CallKit.lu(CallKit.FLAG, 18f, Color.WHITE, 2.2f), "Report this person") { openReport() }
            top.addView(reportBtn, Tf.ll(Ui.dpi(One.ROUND), Ui.dpi(One.ROUND)))
            val mid = Tf.col(ctx, Gravity.CENTER_HORIZONTAL)
            mid.addView(title, Tf.ll())
            val tr = Tf.row(ctx, Gravity.CENTER)
            tr.addView(CallKit.blinkDot(ctx, Stage.DOT), Tf.ll(Ui.dpi(8f), Ui.dpi(8f), r = 6f)); tr.addView(clock)
            mid.addView(tr, Tf.ll(t = 2f))
            top.addView(mid, Tf.ll(0, Tf.W, 1f, l = 6f, r = 6f))
            top.addView(ticket, Tf.ll(Tf.W, Ui.dpi(WalletTicket.H)))
            head = top
            scene.addView(top, LayoutParams(-1, Ui.dpi(46f)).apply { topMargin = Ui.dpi(9f) })
            buildTile(ctx, scene)
            col.addView(scene, LinearLayout.LayoutParams(-1, 0, 1f))
            buildSheet(ctx)
            col.addView(sheet, LinearLayout.LayoutParams(-1, -2).apply { topMargin = -Ui.dpi(Stage.OVER) })
            }
            addView(col, LayoutParams(-1, -1))

            // the "Show buttons" pill (video, buttons hidden)
            showBtns = CallKit.t(ctx, "", 13f, Color.WHITE, 700).apply {
                gravity = Gravity.CENTER_VERTICAL
                fontFeatureSettings = "tnum"   // the running time keeps still (all digits one width)
                background = Tf.box(Color.argb(179, 8, 17, 37), 999f)
                setPadding(Ui.dpi(16f), Ui.dpi(8f), Ui.dpi(16f), Ui.dpi(8f))
                compoundDrawablePadding = Ui.dpi(6f)
                setCompoundDrawablesWithIntrinsicBounds(CallKit.svg(CallKit.UP, 14f), null, null, null)
                setOnClickListener { hideUi = false; bind() }
                contentDescription = "Show call buttons"
                visibility = GONE
            }
            addView(showBtns, LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = Ui.dpi(18f) })

            // notes under the top line: low balance, weak network, an error
            pills.setPadding(Ui.dpi(if (v) 14f else 24f), 0, Ui.dpi(if (v) TILE_ROOM else 24f), 0)   // (a video call: beside my own small camera)
            // (the voice call: over the buttons, so neither the length nor her face is covered)
            addView(pills.free(), if (v) LayoutParams(-1, -2, Gravity.TOP).apply { topMargin = Ui.dpi(66f) } else LayoutParams(-1, -2, Gravity.BOTTOM).apply { bottomMargin = Ui.dpi(134f) })
            pills.elevation = Ui.dp(30f)

            // "Call ended", as a ticket over the page
            addView(over.free(), LayoutParams(-1, -1))
            over.elevation = Ui.dp(25f)
        }

        /** Reconnect, and "Go to Chat" once it was asked for */
        private fun recButtons(ctx: Context) = FrameLayout(ctx).apply {
            clipChildren = false
            // owner, 28 Dec 2026: the same Reconnect button in the voice and in the video call
            vHeartBtn = reconnectButton(ctx, false) { if (builtVideo) like(vHeartBtn, vHeartSign) else openPeer() }
            vHeartSign = vHeartBtn.getChildAt(0)
            addView(vHeartBtn, LayoutParams(-2, Ui.dpi(46f)))
            vGoChat = goChatPill(ctx)
            vGoChat.visibility = GONE
            addView(vGoChat, LayoutParams(-2, Ui.dpi(46f)))
        }
        private fun muteAndSpeaker(ctx: Context, sz: Float) {
            muteBtn = Stage.ctl(ctx, "Mute", CallKit.MIC_ON, sz) { session.toggleMute() }
            speakerBtn = Stage.ctl(ctx, "Speaker", CallKit.SPEAKER, sz) { session.toggleSpeaker() }
        }

        /** the voice call (his pick 12 B): the white page with the two of us, and under it the four buttons in a white card */
        private fun buildPair(ctx: Context, col: LinearLayout, scene: FrameLayout) {
            val s = session
            val time = Tf.col(ctx)
            time.addView(title, Tf.ll()); time.addView(clock, Tf.ll())
            time.addView(infoB.free().apply { maxLines = 1; setTextColor(One.SUB) }, Tf.ll(t = 2f))
            val rec = Tf.col(ctx, Gravity.CENTER_HORIZONTAL).apply { clipChildren = false }
            rec.addView(recButtons(ctx), Tf.ll())
            val price = Tf.row(ctx, Gravity.CENTER)
            price.addView(infoCoin.free(), Tf.ll(Ui.dpi(16f), Ui.dpi(16f), r = 5f)); price.addView(infoA.free())
            rec.addView(price, Tf.ll(t = 9f))
            val p = CallPair(ctx, time, rec)
            name.maxWidth = Ui.dpi(120f); name.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.dp(16f))
            p.tags(name.free(), heart.free())
            heart.layoutParams = heart.layoutParams.apply { width = Ui.dpi(26f); height = Ui.dpi(26f) }
            pair = p
            scene.addView(p, LayoutParams(-1, -1))
            val top = Tf.row(ctx).apply { setPadding(Ui.dpi(One.SIDE), 0, Ui.dpi(One.SIDE), 0); clipChildren = false; clipToPadding = false }
            reportBtn = One.round(ctx, CallKit.lu(CallKit.FLAG, 18f, One.INK, 2.2f), "Report this person") { openReport() }
            top.addView(reportBtn, Tf.ll(Ui.dpi(One.ROUND), Ui.dpi(One.ROUND)))
            top.addView(View(ctx), Tf.ll(0, 1, 1f))
            top.addView(ticket, Tf.ll(Tf.W, Ui.dpi(WalletTicket.H)))
            head = top
            scene.addView(top, LayoutParams(-1, Ui.dpi(46f)).apply { topMargin = Ui.dpi(9f) })
            col.addView(scene, LinearLayout.LayoutParams(-1, 0, 1f))
            sheet = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL; isClickable = true; clipChildren = false; clipToPadding = false
                background = Tf.box(Color.WHITE, 28f, 1f, One.EDGE); elevation = Ui.dp(3f)
                setPadding(Ui.dpi(10f), Ui.dpi(16f), Ui.dpi(10f), Ui.dpi(14f))
            }
            muteAndSpeaker(ctx, 56f)
            val end = Stage.end(ctx, "End", 56f) { askExitOrEnd() }
            // voice → video (owner, 20 Nov): asks the other person; the call then costs the video price
            videoBtn = Stage.ctl(ctx, "Video", CallKit.CAMERA, 56f) { if (s.videoAskMine) s.cancelVideoAsk() else s.askVideo() }
            videoBtn.contentDescription = "Switch to video call"
            sheet.addView(Stage.row(ctx, muteBtn, videoBtn, speakerBtn, end), Tf.ll(Tf.M, Tf.W))
            col.addView(sheet, LinearLayout.LayoutParams(-1, -2).apply { leftMargin = Ui.dpi(12f); rightMargin = Ui.dpi(12f); bottomMargin = Ui.dpi(20f) })
        }

        /** the video call's white sheet: name, price and time left, Reconnect, the buttons */
        private fun buildSheet(ctx: Context) {
            val s = session
            sheet = Stage.sheet(ctx)
            run {
                sheet.setPadding(Ui.dpi(18f), Ui.dpi(6f), Ui.dpi(18f), Ui.dpi(16f))
                val handle = FrameLayout(ctx).apply { setOnClickListener { hideUi = true; bind() }; contentDescription = "Hide call buttons" }
                handle.addView(View(ctx).apply { background = Tf.box(One.TINT2, 2f) }, LayoutParams(Ui.dpi(40f), Ui.dpi(4f), Gravity.CENTER))
                sheet.addView(handle, Tf.ll(Ui.dpi(72f), Ui.dpi(18f), g = Gravity.CENTER_HORIZONTAL))
            }
            val row = Tf.row(ctx)
            val who = Tf.col(ctx)
            val nr = Tf.row(ctx)
            // (a long name ends in "…": the Reconnect button and its mark keep their room)
            name.maxWidth = maxOf(Ui.dpi(96f), resources.displayMetrics.widthPixels - Ui.dpi(44f + 158f + 38f))
            name.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.dp(24f))
            nr.addView(name.free(), Tf.ll())
            nr.addView(heart.free(), Tf.ll(Ui.dpi(28f), Ui.dpi(28f), l = 8f))
            who.addView(nr, Tf.ll())
            val ir = Tf.row(ctx)
            ir.addView(infoCoin.free(), Tf.ll(Ui.dpi(16f), Ui.dpi(16f), r = 5f))
            ir.addView(infoA.free()); ir.addView(infoB.free().apply { maxLines = 1 })
            who.addView(ir, Tf.ll(t = 3f))
            row.addView(who, Tf.ll(0, Tf.W, 1f))
            row.addView(recButtons(ctx), Tf.ll(Tf.W, Tf.W, l = 8f))
            sheet.addView(row, Tf.ll(Tf.M, Tf.W, b = 14f))

            val sz = 50f
            muteAndSpeaker(ctx, sz)
            val end = Stage.end(ctx, "End", 56f) { askExitOrEnd() }
            camBtn = Stage.ctl(ctx, "Camera", CallKit.CAMERA, sz) { s.toggleCam() }
            // Flip: front ↔ back camera (owner, 23 Nov: only the front camera worked on a video call)
            val fb = Stage.ctl(ctx, "Flip", CallKit.SWITCH_CAM, sz) { flipCamera() }
            fb.contentDescription = "Switch between front and back camera"
            flipBtn = fb
            sheet.addView(Stage.row(ctx, muteBtn, camBtn, fb, speakerBtn, end), Tf.ll(Tf.M, Tf.W))
        }

        private fun goChatPill(ctx: Context): LinearLayout = Tf.row(ctx, Gravity.CENTER).apply {
            background = One.btnBg()
            setPadding(Ui.dpi(16f), 0, Ui.dpi(18f), 0)
            addView(ReconnectGlyph(ctx, Color.WHITE, One.PRI), Tf.ll(Ui.dpi(23f), Ui.dpi(23f), r = 7f))
            addView(CallKit.t(ctx, "Go to Chat", 15f, Color.WHITE, 700))
            contentDescription = "Go to Chat"
            setOnClickListener { openPeer() }
            Ui.pressable(this, .96f)
        }

        /** my own camera, top right under the ticket (drag it anywhere) */
        private fun buildTile(ctx: Context, scene: FrameLayout) {
            tile.free().removeAllViews()
            tile.clipChildren = false
            tileBox.removeAllViews()
            tileBox.background = Tf.box(CallKit.LAV2, 18f)
            tileBox.clipToOutline = true
            tileBox.addView(tileFace, LayoutParams(-1, -1))
            tileBox.addView(tilePhoto, LayoutParams(-1, -1))
            tile.addView(tileBox, LayoutParams(-1, -1))
            tileBorder.isClickable = false
            tile.addView(tileBorder, LayoutParams(-1, -1))
            tile.addView(localCameraOff, LayoutParams(-1, Ui.dpi(24f), Gravity.BOTTOM).apply { setMargins(Ui.dpi(5f), 0, Ui.dpi(5f), Ui.dpi(5f)) })
            tileHeart.scaleSmall()
            tile.addView(tileHeart, LayoutParams(Ui.dpi(26f), Ui.dpi(26f), Gravity.END or Gravity.TOP).apply { rightMargin = Ui.dpi(5f); topMargin = Ui.dpi(5f) })
            tileHeart.elevation = Ui.dp(10f)
            tile.elevation = Ui.dp(4f)
            tile.contentDescription = "Your camera. Tap to switch sides or drag to move."
            tile.isFocusable = true
            tile.setOnClickListener {
                val left = (Ui.dp(116f) - width).coerceAtMost(0f)
                tileX = if (tileX > left / 2f) left else 0f
                tile.translationX = tileX
            }
            val slop = android.view.ViewConfiguration.get(ctx).scaledTouchSlop
            var dragged = false
            var sx = 0f; var sy = 0f; var ox = 0f; var oy = 0f
            tile.setOnTouchListener { _, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { dragged = false; sx = e.rawX; sy = e.rawY; ox = tileX; oy = tileY; true }
                    MotionEvent.ACTION_MOVE -> {
                        val w = width.toFloat(); val h = height.toFloat()
                        if (!dragged && kotlin.math.abs(e.rawX - sx) <= slop && kotlin.math.abs(e.rawY - sy) <= slop) return@setOnTouchListener true
                        dragged = true
                        tileX = (ox + e.rawX - sx).coerceIn((Ui.dp(116f) - w).coerceAtMost(0f), 0f)
                        tileY = (oy + e.rawY - sy).coerceIn(0f, (h - Ui.dp(400f)).coerceAtLeast(0f))
                        tile.translationX = tileX; tile.translationY = tileY
                        true
                    }
                    MotionEvent.ACTION_UP -> { if (!dragged) tile.performClick(); true }
                    else -> true
                }
            }
            scene.addView(tile, LayoutParams(Ui.dpi(84f), Ui.dpi(118f), Gravity.TOP or Gravity.END).apply { topMargin = Ui.dpi(68f); rightMargin = Ui.dpi(One.SIDE) })
        }

        /** the first look (the stage of the ringing page is already there: only the sheet's new content comes) */
        fun enter() {
            if (!built || builtVideo != isVideo) build()
            sheet.alpha = 0f; sheet.animate().alpha(1f).setDuration(260).start()
            if (builtVideo && session.practice) startPracticeCam()
        }

        /** Flip: the other camera (real call: Agora; the practice call: its own camera) */
        private fun flipCamera() {
            val s = session
            if (s.camOff) return
            s.flipCam()
            if (s.practice) practiceCam?.setBack(s.backCam)
        }

        private fun startPracticeCam() {
            if (practiceCam != null || session.mode != CallSession.Mode.PRACTICE) return
            mgr.askPerms(true) { ok -> if (ok && !closing && practiceCam == null) practiceCam = PracticeCam(context, mgr.lifecycle()).also { it.start(); bind() } }
        }

        private fun put(v: TextView, s: CharSequence) { if (v.text.toString() != s.toString()) v.text = s }

        // ── every change ──
        fun bind() {
            if (!built || builtVideo != isVideo) { build(); enter() }
            val s = session
            val ctx = context
            val first = CallKit.firstName(s.otherName)
            val peerName = first.ifEmpty { "them" }
            val liked = s.iLiked || landed
            val ended = s.ended
            val v = builtVideo
            // they gave ME a heart: a banner for a few seconds (the mark on my own picture stays)
            if (s.theyLiked && !seenTheirs) { seenTheirs = true; toast("$peerName wants to Reconnect with you", 4000) }

            put(name, first.ifEmpty { "…" })
            badge(heart, liked)
            person.set(s.otherPhoto)
            val talks = s.peerSpeaking && !ended
            waveL.on = talks && v; waveR.on = talks && v
            pair?.let { it.people(s.otherPhoto, s.mePhoto.ifEmpty { CallPair.mine(context) }); it.talk(talks, s.meSpeaking && !ended) }

            if (!v) {
                filmOn = false
                showBtns.visibility = GONE
                vHeartBtn.visibility = VISIBLE; vGoChat.visibility = GONE
                val asking = s.videoAskMine
                if (lastVideoAsk != asking) {
                    lastVideoAsk = asking
                    videoBtn.set(if (asking) "Asking…" else "Video", if (asking) One.TINT2 else One.TINT, 0f, Color.TRANSPARENT,
                        CallKit.svg(CallKit.CAMERA, 25f, if (asking) One.PRI else One.DEEP))
                    videoBtn.contentDescription = if (asking) "Waiting for them to accept video. Tap to cancel" else "Switch to video call"
                }
                videoBtn.isEnabled = s.canSwitchVideo
                videoBtn.alpha = if (s.canSwitchVideo) 1f else .45f
            } else {
                badge(tileHeart, s.theyLiked)
                vHeartBtn.visibility = if (liked) GONE else VISIBLE
                vGoChat.visibility = if (liked) VISIBLE else GONE
                vHeartSign.alpha = if (flying) .35f else 1f
                // their camera fills the stage; until it comes, and while it is off, they stand on the stage themselves
                val rv = s.media?.remoteView
                placeIn(remoteBox, rv)
                remoteBox.visibility = if (s.practice) GONE else if (s.peerVideoOn) VISIBLE else INVISIBLE
                // (test pictures: the made-up call can show her camera off too)
                val peerOff = (!s.practice || s.mode == CallSession.Mode.PREVIEW) && !s.peerVideoOn
                if (s.peerVideoOn) everVideo = true
                val own = s.otherPhoto.isNotEmpty() && Friend.nameOf(s.otherPhoto) == null
                filmOn = !peerOff && (!s.practice || own)
                if (own && posterKey != s.otherPhoto) {
                    val dm = resources.displayMetrics
                    posterKey = s.otherPhoto; CallPics.fill(ctx, s.otherPhoto, dm.widthPixels, dm.heightPixels) { b -> if (posterKey == s.otherPhoto) poster.bitmap = b }
                }
                videoLayer.visibility = if (filmOn) VISIBLE else INVISIBLE
                val still = if (filmOn) INVISIBLE else VISIBLE
                person.visibility = still; waveL.visibility = still; waveR.visibility = still
                camChip.visibility = if (peerOff && !ended) VISIBLE else GONE
                if (peerOff) {
                    val connecting = !everVideo && s.seconds < 15 && !ended
                    camDot.visibility = if (connecting) VISIBLE else GONE
                    camIcon.visibility = if (connecting) GONE else VISIBLE
                    put(camText, if (connecting) "Connecting video…" else "Camera off")
                    camChip.contentDescription = if (connecting) "Connecting to $peerName" else "${first.ifEmpty { "Their" }} camera is off"
                }
                // my own camera (or my photo when it is off)
                val lv = s.media?.localView ?: practiceCam?.view
                val camOn = !s.camOff && lv != null
                placeIn(tileBox, if (camOn) lv else null, keep = 2)
                tilePhoto.visibility = if (camOn) GONE else VISIBLE
                tileFace.visibility = if (camOn) GONE else VISIBLE
                if (!camOn) {
                    tileFace.setPhoto(s.mePhoto)
                    if (tileKey != s.mePhoto) {
                        tileKey = s.mePhoto
                        tilePhoto.bitmap = null
                        if (s.mePhoto.isNotEmpty()) CallPics.fill(ctx, s.mePhoto, Ui.dpi(84f), Ui.dpi(118f)) { b -> if (tileKey == s.mePhoto) tilePhoto.bitmap = b }
                    }
                    tileFace.visibility = if (tilePhoto.bitmap != null) GONE else VISIBLE
                }
                localCameraOff.visibility = if (s.camOff) VISIBLE else GONE
                tile.contentDescription = if (s.camOff) "Your profile photo. Camera off" else "Your camera"
                if (lastTileTalk != s.meSpeaking) { lastTileTalk = s.meSpeaking; tileBorder.background = Tf.box(Color.TRANSPARENT, 18f, 3f, if (s.meSpeaking) CallKit.LILAC else Color.WHITE) }
                // tap the picture (or the handle) to hide / show the buttons
                val hidden = hideUi && !ended
                if (lastHidden != hidden) { val was = lastHidden; lastHidden = hidden; showSheet(!hidden, was != null) }
                val left1 = s.secsLeft
                showBtns.showLabel(R.string.label_call_view_show_buttons, if (s.showLeft && left1 != null && !ended) CallKit.fmtLeft(left1) + " left" else CallKit.fmt(s.seconds))
                showBtns.visibility = if (hidden) VISIBLE else GONE
                // Flip works while my camera is on (the practice call: once its camera is there)
                val flipOk = camOn && !ended && (!s.practice || practiceCam != null || s.mode == CallSession.Mode.PREVIEW)
                if (lastFlipOk != flipOk) {
                    lastFlipOk = flipOk
                    flipBtn?.let { fb -> fb.isEnabled = flipOk; fb.alpha = if (flipOk) 1f else .45f }
                }
                if (lastCamOff != s.camOff) {
                    lastCamOff = s.camOff
                    camBtn.set(if (s.camOff) "Camera on" else "Camera", if (s.camOff) One.RED_BG else One.TINT, 0f, Color.TRANSPARENT,
                        CallKit.svg(if (s.camOff) CallKit.CAMERA_OFF else CallKit.CAMERA, 25f, if (s.camOff) One.RED else One.DEEP))
                }
            }

            // on top: how long the call is; in the sheet: the price and how long the caller's coins last, counting down (owner,
            // 20 Nov). She, and a call without that number, sees no price.
            put(clock, CallKit.fmt(s.seconds))
            clock.contentDescription = "Duration ${CallKit.fmt(s.seconds)}"
            val left = s.secsLeft
            val rate = if (s.practice) (if (s.video) 45 else 15) else s.rate
            val priced = s.showLeft && rate > 0 && (!s.practice || s.mode == CallSession.Mode.PREVIEW)
            infoCoin.visibility = if (priced) VISIBLE else GONE
            put(infoA, if (!priced) "" else if (v) "$rate/min" else "$rate coins/min")
            put(infoB, when {
                s.practice && s.mode != CallSession.Mode.PREVIEW -> "Demo call · nothing billed"
                priced && left != null && !ended -> "${if (v) " · " else ""}${Stage.left(left, resources.displayMetrics.widthPixels < Ui.dpi(350f))}"
                priced -> ""
                else -> "Connected · HD Voice"
            })
            val money = when {
                s.practice && !s.previewStore && s.mode != CallSession.Mode.PREVIEW -> "Demo"
                s.billingDelayed -> "Syncing…"
                else -> s.coins?.let { wRupees(Math.floor(it.toDouble()).toLong()) } ?: "…"   // (whole coins, like 1,64,088: with the paise the number had no room, owner 28 Dec 2026)
            }
            put(ticket.amount, money)
            ticket.contentDescription = "Your coins: $money. Add coins"
            val billed = s.call?.optInt("charged_coins",0) ?: 0
            if (!s.practice && billed > lastBilled && !ended) {
                lastBilled = billed
                val earned = s.call?.optDouble("creator_earned",0.0) ?: 0.0
                toast(if (s.isPayer) "${wRupees(billed.toLong())} coins charged this call" else
                    String.format(java.util.Locale.US,"₹%.2f earned this call",earned),2400)
            }
            if (lastMuted != s.muted) {
                lastMuted = s.muted
                muteBtn.set(if (s.muted) "Unmute" else "Mute", if (s.muted) One.RED_BG else One.TINT, 0f, Color.TRANSPARENT,
                    CallKit.svg(if (s.muted) CallKit.MIC else CallKit.MIC_ON, 25f, if (s.muted) One.RED else One.DEEP))
            }
            if (lastSpeaker != s.speakerOn) {
                lastSpeaker = s.speakerOn
                speakerBtn.set("Speaker", if (s.speakerOn) One.TINT2 else One.TINT, 0f, Color.TRANSPARENT,
                    CallKit.svg(if (s.speakerOn) CallKit.SPEAKER_ON else CallKit.SPEAKER, 25f, if (s.speakerOn) One.PRI else One.DEEP))
            }

            // over the call (hidden while Go to Chat is open, unless the call is over)
            val peerOpen = peerPage != null && !ended
            bindPills(ctx, s, peerOpen || ended)
            reportBtn.visibility = if (s.live && reportClose == null && !peerOpen) VISIBLE else INVISIBLE
            if (ended && peerPage != null) closePeer()

            // the call is over: the page greys out under the ticket
            setGrey(ended)
            strip()
            over.visibility = if (ended) VISIBLE else GONE
            if (ended) bindEnded(s)
            tickPeer()
        }

        /** the sheet and the top line go away for the whole picture, and come back (video) */
        private fun showSheet(on: Boolean, move: Boolean) {
            head.animate().alpha(if (on) 1f else 0f).setDuration(260).start()
            ticket.isClickable = on; reportBtn.isClickable = on
            sheet.animate().cancel()
            if (on) {
                sheet.visibility = VISIBLE; sheet.alpha = 1f
                if (move) { sheet.translationY = Ui.dp(260f); sheet.animate().translationY(0f).setDuration(320).setInterpolator(CallKit.EASE_OUT_BACK).start() } else sheet.translationY = 0f
            } else if (move) sheet.animate().translationY(sheet.height + Ui.dp(40f)).setDuration(260).withEndAction { if (lastHidden == true) sheet.visibility = GONE }.start()
            else sheet.visibility = GONE
        }

        private fun bindPills(ctx: Context, s: CallSession, hidden: Boolean) {
            val left0 = s.secsLeft
            val low0 = s.isPayer && left0 != null && left0 <= 30 && (s.mode != CallSession.Mode.PRACTICE || s.previewLow)
            val talking = (s.status == "active" || s.practice) && s.settled == null && !s.ended && !s.practiceEnded
            val key = if (hidden || s.settled != null) "" else "${if (low0) left0 else -1}|${s.netState == "RECONNECTING"}|${s.error}|${talking && s.muted}|${talking && s.peerMuted}|${s.otherName}"
            if (key == pillsKey) return
            pillsKey = key
            pills.removeAllViews()
            if (key.isEmpty()) return
            fun pill(): LinearLayout = Tf.col(ctx, Gravity.CENTER_HORIZONTAL).apply {
                background = Tf.box(One.AMBER_BG, One.R_CARD)
                setPadding(Ui.dpi(16f), Ui.dpi(12f), Ui.dpi(16f), Ui.dpi(12f))
            }
            val left = s.secsLeft
            if (s.isPayer && left != null && left <= 30 && (s.mode != CallSession.Mode.PRACTICE || s.previewLow)) {
                // the voice call: one low line, so our faces and Reconnect stay in sight
                if (!builtVideo) {
                    val r = Tf.row(ctx).apply { background = Tf.box(One.AMBER_BG, 999f); setPadding(Ui.dpi(18f), Ui.dpi(5f), Ui.dpi(5f), Ui.dpi(5f)) }
                    r.addView(CallKit.t(ctx, "Coins low · ends in ${left}s", 14.5f, One.AMBER, 700).apply { maxLines = 1 }, Tf.ll(r = 12f))
                    r.addView(One.btn(ctx, "Add coins", size = 14f) { openAddCoins() }, Tf.ll(Tf.W, Ui.dpi(One.BTN_SMALL)))
                    pills.addView(r, Tf.ll(b = 6f))
                } else {
                val p = pill()
                p.addView(CallKit.t(ctx, "Balance running low · call ends in ${left}s", 14.5f, One.AMBER, 700).apply { gravity = Gravity.CENTER }, Tf.ll())
                // the call goes on while coins are added (owner, 19 Nov)
                p.addView(One.btn(ctx, "Add coins", icon = CallKit.lu(Lu.Wallet, 16f, Color.WHITE), size = 14f) { openAddCoins() }, Tf.ll(Tf.W, Ui.dpi(One.BTN_SMALL), t = 9f))
                pills.addView(p, Tf.ll(b = 8f))
                }
            }
            // microphone off (owner, 25 Nov): a small note at the top on both phones, like WhatsApp — "Your mic is off"
            // on mine, "Priya's mic is off" on hers; it stays while the mic is off
            fun micNote(text: String) {
                val p = Tf.row(ctx, Gravity.CENTER).apply { background = One.toastBg(); setPadding(Ui.dpi(14f), Ui.dpi(8f), Ui.dpi(16f), Ui.dpi(8f)) }
                p.addView(ImageView(ctx).apply { setImageDrawable(CallKit.svg(CallKit.MIC, 14f, Color.WHITE)) }, Tf.ll(Ui.dpi(14f), Ui.dpi(14f), r = 6f))
                p.addView(CallKit.t(ctx, text, 13f, Color.WHITE, 600).apply { maxLines = 1 })
                pills.addView(p, Tf.ll(Tf.W, Tf.W, b = 8f))
            }
            if (talking && s.muted) micNote("Your mic is off")
            if (talking && s.peerMuted) micNote("${CallKit.firstName(s.otherName).ifEmpty { "Their" }}${if (CallKit.firstName(s.otherName).isEmpty()) " mic is off" else "'s mic is off"}")
            if (s.netState == "RECONNECTING") {
                val p = Tf.row(ctx).apply { background = One.toastBg(); setPadding(Ui.dpi(16f), Ui.dpi(10f), Ui.dpi(18f), Ui.dpi(10f)) }
                p.addView(TfLoader(ctx, 16f, Color.WHITE), Tf.ll(Ui.dpi(16f), Ui.dpi(16f), r = 6f))
                p.addView(CallKit.t(ctx, "Weak network · reconnecting…", 14f, Color.WHITE, 600))
                pills.addView(p, Tf.ll(b = 8f))
            }
            if (s.error.isNotEmpty()) {
                val p = CallKit.t(ctx, s.error, 14f, Color.WHITE, 600).apply {
                    gravity = Gravity.CENTER
                    background = One.toastBg(bad = true)
                    setPadding(Ui.dpi(18f), Ui.dpi(10f), Ui.dpi(18f), Ui.dpi(10f))
                    maxWidth = Ui.dpi(320f)
                }
                pills.addView(p, Tf.ll(b = 8f))
            }
        }

        /** the ticket: how long, how many coins (she: what she earned), "Add coins" when they ran out, the stars */
        private fun bindEnded(s: CallSession) {
            val shown = s.mode == CallSession.Mode.PREVIEW
            val charged = if (shown) s.previewCharge else if (s.practice) -1L else if (s.isPayer) s.settled?.charged ?: 0L else -1L
            val earned = if (s.practice || s.isPayer) -1.0 else s.call?.optDouble("creator_earned", 0.0) ?: 0.0
            over.bind(s.otherPhoto, s.otherName, s.settled?.seconds?.takeIf { it > 0 } ?: s.seconds, charged, earned, s.ranOut && s.isPayer, s.starsWait && !cantRate || (shown && ratingOpen))
        }

        /** grayscale(.6) over the page when the call is over (and a 3 px blur under the card, where the phone can) */
        private fun setGrey(on: Boolean) {
            if (on == greyed) return
            greyed = on
            greyAnim?.cancel()
            val v = page ?: return
            if (!on) { v.setLayerType(LAYER_TYPE_NONE, null); if (Build.VERSION.SDK_INT >= 31) v.setRenderEffect(null); return }
            val paint = Paint()
            v.setLayerType(LAYER_TYPE_HARDWARE, paint)
            greyAnim = ValueAnimator.ofFloat(1f, .55f).apply {
                duration = 500
                addUpdateListener {
                    paint.colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(it.animatedValue as Float) })
                    v.setLayerPaint(paint)
                }
                start()
            }
            if (Build.VERSION.SDK_INT >= 31) {
                try { v.setRenderEffect(android.graphics.RenderEffect.createBlurEffect(Ui.dp(4f), Ui.dp(4f), android.graphics.Shader.TileMode.CLAMP)) } catch (t: Throwable) { }
            }
        }
    }

    /** a view in a box: the box keeps [keep] views of its own first, the given view is put last (or removed) */
    private fun placeIn(box: FrameLayout, v: View?, keep: Int = 0) {
        val cur = if (box.childCount > keep) box.getChildAt(box.childCount - 1) else null
        if (cur === v) return
        if (cur != null && cur is TextureView || cur is androidx.camera.view.PreviewView) box.removeView(cur)
        if (v == null) return
        (v.parent as? ViewGroup)?.removeView(v)
        box.addView(v, LayoutParams(-1, -1))
    }

    /**
     * A view the call screen keeps for the whole call, taken out of the box it was in before the screen is drawn
     * again. Voice → video draws the call screen a second time; these views were still in the voice screen's
     * boxes, and putting a view into a second box closes the whole app (owner, 21 Nov: Video → "Asking…" → app gone).
     */
    private fun <T : View> T.free(): T { (parent as? ViewGroup)?.removeView(this); return this }

    private fun show(v: View, on: Boolean, invisible: Boolean = false) { v.visibility = if (on) VISIBLE else if (invisible) INVISIBLE else GONE }

    private fun badge(b: HeartBadge, on: Boolean) {
        if (on && b.visibility != VISIBLE) { b.visibility = VISIBLE; b.pop() }
        else if (!on) b.visibility = GONE
    }

    // ═════════════════ test pictures ═════════════════
    fun previewOpen(what: String) {
        when (what) {
            "addcoins" -> addCoinsClose = CallSheets.addCoins(this, onKeep = {}) {}
            "report" -> openReport()
            "rating" -> { ratingOpen = true; conn.bind() }
            "rating5" -> { ratingOpen = true; conn.bind(); conn.over.pick(5) }
            "rating2" -> { ratingOpen = true; conn.bind(); conn.over.pick(2) }
            "ratingreport" -> { ratingOpen = true; conn.bind(); conn.over.pick(2); CallSheets.lowStars(this, session, session.otherName, 2, {}, {}) }
            "thanks" -> { ratingOpen = true; conn.bind(); conn.over.pick(5); conn.over.thanks() }
            "peer" -> openPeer()
            "peerchat" -> { openPeer(); peerPage?.preview("chat") }
            "peerlocked" -> { openPeer(); peerPage?.preview("locked") }
            "premium" -> { openPeer(); peerPage?.preview("premium") }
            "hidden" -> { hideUi = true; conn.bind() }
            // voice → video: Video tapped, she says yes after a moment (the call screen is drawn again as video)
            "switch" -> session.askVideo()
            // the end-call question (small card in the middle): the red End button / the phone's Back
            "exitask" -> askExitOrEnd()
            "endask" -> askEnd()
            "toast" -> toast("Reconnect request sent to ${CallKit.firstName(session.otherName)}", 60000)
            "liketoast" -> toast("${CallKit.firstName(session.otherName)} wants to Reconnect with you", 60000)
            "safetytip" -> { safetyTip(true); main.removeCallbacks(hideToast) }
        }
    }

    private companion object {
        /** the room my own small camera takes at the right of a video call (dp) */
        const val TILE_ROOM = 108f
    }
}
