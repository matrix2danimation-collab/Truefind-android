package app.truefind.android.login

import app.truefind.android.showLabel
import app.truefind.android.R

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.LinearLayout
import app.truefind.android.PUp
import app.truefind.android.T36
import app.truefind.android.Ui
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Voice Check (owner, 7 Dec 2026): right after a girl picks Female she reads one short line aloud (8 seconds). The
 * server measures how high the voice is (no paid service): a clearly female voice makes her a Creator as soon as her
 * profile is saved. Her face (live video + UPI) is checked once before she can go online, take paid calls, host or go
 * live and earn (launch safety, 15 Dec 2026; was: only before her first withdrawal). Every recording stays private
 * (she and the True Find team only), so the team can listen and take Creator away from a fake, and it is deleted
 * after 30 days (jobs.ts voiceRecordings).
 * Not sure / failed: she can try again; after two tries she may go on as a member (the team listens to her
 * recording and can approve her later).
 */
/** who shows the Voice Check: sign-up (WelcomePage, step 3) or the Go Online page (a girl who is not a Creator yet) */
internal interface VoiceHost {
    var voiceState: String
    var voiceLine: String
    var voiceTitle: String
    var voiceMsg: String
    var voicePassed: Boolean
    var voiceFails: Int
    var voiceTriesLeft: Int
    /** outside sign-up: no step bars, no "continue without it" (her profile is made already) */
    val voiceStandalone: Boolean get() = false
    fun voiceSkip()
    /** after a pass (or going on without one at sign-up) */
    fun voiceNext()
    fun voiceBack()
}

internal class VoiceStep(ctx: Context, private val page: VoiceHost) : WelcomeStep(ctx) {
    companion object {
        const val SECONDS = 8
        const val RATE = 16000
        /** short, easy English lines (the app speaks English); one is picked for each try */
        val LINES = listOf(
            "Hi! I am happy to join True Find and make new friends.",
            "Hello! Music, movies and good talks always make my day.",
            "Namaste! I love talking to new people every evening.",
            "Hi there! Today is a lovely day to start a new chat.",
            "Hello! I enjoy simple talks, good songs and sweet tea.",
            "Hi! My favourite time to talk is after a long day.",
        )
        /** the purple microphone with sound waves and the green tick (theme 36 art, like the shield of Verify OTP) */
        const val ART_MIC = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 200 200"><defs><linearGradient id="f36mc1" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#9881FF"/><stop offset="1" stop-color="#5D40DB"/></linearGradient><linearGradient id="f36mc2" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#8070C6"/><stop offset="1" stop-color="#3F2C95"/></linearGradient><linearGradient id="f36mc3" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#D1C6FF"/><stop offset="1" stop-color="#A396DB"/></linearGradient><linearGradient id="f36mc4" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#64D68E"/><stop offset="1" stop-color="#1DA951"/></linearGradient><linearGradient id="f36mc5" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#FFFFFF"/><stop offset="1" stop-color="#DBDBDB"/></linearGradient></defs><ellipse cx="100" cy="190" rx="50" ry="7" fill="rgba(0,0,0,0.1)"/><path d="M40 70 C30 84 30 108 40 122" fill="none" stroke="#C4B5FD" stroke-width="7" stroke-linecap="round"/><path d="M22 58 C6 82 6 110 22 134" fill="none" stroke="#D6CDFF" stroke-width="6" stroke-linecap="round"/><path d="M160 70 C170 84 170 108 160 122" fill="none" stroke="#C4B5FD" stroke-width="7" stroke-linecap="round"/><path d="M178 58 C194 82 194 110 178 134" fill="none" stroke="#D6CDFF" stroke-width="6" stroke-linecap="round"/><path d="M58 96 C58 124 78 142 100 142 C122 142 142 124 142 96" fill="none" stroke="url(#f36mc2)" stroke-width="9" stroke-linecap="round"/><rect x="94" y="142" width="12" height="26" rx="4" fill="url(#f36mc2)"/><rect x="70" y="164" width="60" height="12" rx="6" fill="url(#f36mc2)"/><rect x="70" y="22" width="60" height="104" rx="30" fill="url(#f36mc1)"/><path d="M100 22 A30 30 0 0 1 130 52 V96 A30 30 0 0 1 100 126 Z" fill="url(#f36mc2)" opacity=".55"/><rect x="82" y="50" width="36" height="6" rx="3" fill="url(#f36mc3)"/><rect x="82" y="64" width="36" height="6" rx="3" fill="url(#f36mc3)"/><rect x="82" y="78" width="36" height="6" rx="3" fill="url(#f36mc3)"/><ellipse cx="84" cy="44" rx="7" ry="16" fill="#FFFFFF" opacity=".32" transform="rotate(-12 84 44)"/><circle cx="152" cy="152" r="22" fill="url(#f36mc4)"/><path d="M141 152l8 8 13-15" fill="none" stroke="url(#f36mc5)" stroke-width="5.0" stroke-linecap="round" stroke-linejoin="round"/></svg>"""
        const val GREEN = "#15803D"
        const val GREEN_BG = "#E8F8EE"
        const val AMBER = "#9A5B00"
        const val AMBER_BG = "#FFF4DD"
    }

    private val main = Handler(Looper.getMainLooper())
    private val sheet = WK.sheet(ctx)
    private val lineText = T36.t(ctx, "", 14f, T36.INK, 400, 1.35f)
    private val bars = VoiceBars(ctx)
    private val timer = T36.t(ctx, "0:0$SECONDS", 15f, T36.MUT, 700)
    private val note = LK.col(ctx)
    private val cta = Cta(ctx, "Start recording", arrow = true, heightDp = 50f, reference = true)
    private val skip = WK.link(ctx, "Continue — our team will listen to my recording", 14f) { page.voiceSkip(); page.voiceNext() }.apply { gravity = Gravity.CENTER_HORIZONTAL }
    private var rec: Thread? = null
    @Volatile private var stopRec = false
    private var alive = true
    private var startedAt = 0L
    private val tick = object : Runnable {
        override fun run() {
            if (page.voiceState != "recording") return
            val left = max(0, SECONDS - ((SystemClock.elapsedRealtime() - startedAt) / 1000).toInt())
            timer.showLabel(R.string.label_voice_step_0_0, left)
            main.postDelayed(this, 200)
        }
    }

    init {
        if (page.voiceLine.isEmpty()) page.voiceLine = LINES.random()
        // the line to read: a white card with a soft purple edge
        val card = LK.col(ctx).apply {
            background = CssBox(Color.WHITE, 12f, 1f, T36.LINE)
            setPadding(Ui.dpi(18f), Ui.dpi(16f), Ui.dpi(18f), Ui.dpi(16f))
        }
        val lab = LK.row(ctx)
        lab.addView(WK.icoView(ctx, Art36.icon("mic", 2.2f), T36.PRI, 16f), LK.lp(Ui.dpi(16f), Ui.dpi(16f), r = 6f))
        lab.addView(T36.t(ctx, "Voice Verification", 15f, T36.INK, 700))
        card.addView(lab)
        card.addView(lineText, LK.lp(-1, -2, t = 10f))
        // the moving bars and the seconds left
        val meter = LK.row(ctx).apply { background = CssBox(T36.TINT, 14f); setPadding(Ui.dpi(14f), Ui.dpi(10f), Ui.dpi(14f), Ui.dpi(10f)) }
        meter.addView(bars, LK.lp(0, Ui.dpi(40f), weight = 1f, r = 12f))
        meter.addView(timer)
        card.addView(meter, LK.lp(-1, -2, t = 14f))
        sheet.addView(card, LK.lp(-1, -2))
        sheet.addView(note, LK.lp(-1, -2, t = 12f))
        if (!page.voiceStandalone) {
            val next = LK.col(ctx).apply {
                background = CssBox(Color.WHITE, 14f, 1f, T36.LINE)
                setPadding(Ui.dpi(14f), Ui.dpi(12f), Ui.dpi(14f), Ui.dpi(12f))
                addView(T36.t(ctx, "Video Verification", 15f, T36.INK, 700))
                addView(T36.t(ctx, "Complete your profile first. A live video check is required before going online and earning.", 13f, T36.MUT, 400, 1.35f), LK.lp(t = 4f))
            }
            sheet.addView(next, LK.lp(-1, -2, t = 10f))
        }
        cta.setOnClickListener { onCta() }
        sheet.addView(cta, LK.lp(-1, -2, t = 16f))
        sheet.addView(skip, LK.lp(-1, -2, t = 12f))
        sheet.addView(LK.grow(ctx, 16f))
        sheet.addView(WK.iconLine(ctx, Art36.icon("lock", 2f), "Your recording is private. Only the True Find team can hear it, and it is deleted within 30 days.", 13f, true), LK.lp(-1, -2))
        addView(WK.page(ctx, OnboardingArt.header(ctx, if (page.voiceStandalone) 0 else 4,
            "Verify Your Profile", "Voice & video verification keeps TrueFind safe and authentic",
            OnboardingArt.image(ctx, "female_phone"), 205f) {
            if (page.voiceState != "checking") { stop(); page.voiceBack() }
        }, sheet), LayoutParams(-1, -1))
        draw()
    }

    /** the screen for the current state: ready · recording · checking · pass · again (silent / not sure / failed) · error */
    private fun draw() {
        lineText.showLabel(R.string.label_voice_step_value, page.voiceLine)
        note.removeAllViews()
        val st = page.voiceState
        cta.busy = st == "checking"
        cta.off = st == "recording"
        when (st) {
            "recording" -> { setCta("Recording… speak now"); bars.live = true }
            "checking" -> { bars.live = false; note.addView(box("Checking your voice…", "This takes a few seconds.", T36.PRI, T36.TINT, "clock")) }
            "pass" -> {
                bars.live = false; bars.done = true
                note.addView(box("Voice verified", if (page.voiceStandalone) "You are a True Find Creator. One more step: verify your face with a short live video, then go online and earn." else "You are a True Find Creator. Finish your profile, then verify your face once to take calls, go live and earn.", LK.c(GREEN), LK.c(GREEN_BG), "check"))
                setCta("Verify & Continue")
            }
            "again", "error" -> {
                bars.live = false
                note.addView(box(page.voiceTitle, page.voiceMsg, if (st == "error") LK.err else LK.c(AMBER), if (st == "error") T36.a(LK.err, 0.08f) else LK.c(AMBER_BG), "info"))
                setCta(if (page.voiceTriesLeft == 0) (if (page.voiceStandalone) "Close" else "Continue") else "Try again")
            }
            else -> { bars.live = false; bars.done = false; setCta("Start recording") }
        }
        // after two tries that did not pass (or no tries left) she may go on: the team listens to her recording
        skip.visibility = if (!page.voiceStandalone && (st == "again" || st == "error") && page.voiceTriesLeft != 0 && page.voiceFails >= 2) View.VISIBLE else View.GONE
        timer.text = if (st == "recording") timer.text else "0:0$SECONDS"
    }
    private fun setCta(label: String) { cta.setLabel(label) }

    private fun box(title: String, msg: String, color: Int, bg: Int, icon: String): LinearLayout = LK.row(ctx = context, gravity = Gravity.TOP).apply {
        background = CssBox(bg, 14f); setPadding(Ui.dpi(14f), Ui.dpi(12f), Ui.dpi(14f), Ui.dpi(12f))
        addView(WK.icoView(context, Art36.icon(icon, 2.4f), color, 18f), LK.lp(Ui.dpi(18f), Ui.dpi(18f), r = 10f, t = 1f))
        val c = LK.col(context)
        c.addView(T36.t(context, title, 14.5f, color, 700, 1.3f))
        if (msg.isNotEmpty()) c.addView(T36.t(context, msg, 13f, T36.MUT, 400, 1.4f), LK.lp(-1, -2, t = 3f))
        addView(c, LK.lp(0, -2, weight = 1f))
    }

    private fun onCta() {
        when (page.voiceState) {
            "pass" -> page.voiceNext()
            "recording", "checking" -> {}
            else -> {
                if (page.voiceTriesLeft == 0) { if (page.voiceStandalone) { page.voiceBack(); return }; page.voiceSkip(); page.voiceNext(); return }
                if (page.voiceState == "again" || page.voiceState == "error") page.voiceLine = LINES.filter { it != page.voiceLine }.random()
                askMicThenRecord()
            }
        }
    }

    private fun askMicThenRecord() {
        val ask = app.truefind.android.games.GameVoice.micAsker
        if (ask == null) { record(); return }
        ask { ok ->
            if (!alive) return@ask
            if (ok) record()
            else { page.voiceFails++; page.voiceState = "error"; page.voiceTitle = "Microphone is off"; page.voiceMsg = "Allow the microphone for True Find in your phone settings, then try again."; draw() }
        }
    }

    // ── recording: 16 kHz mono, 8 seconds, then a WAV goes to the server ──
    @SuppressLint("MissingPermission")
    private fun record() {
        if (LoginApi.demo != null) { page.voiceState = "recording"; startedAt = SystemClock.elapsedRealtime(); main.post(tick); draw(); return }
        page.voiceState = "recording"; stopRec = false
        startedAt = SystemClock.elapsedRealtime(); main.post(tick)
        draw()
        rec = Thread {
            var ar: AudioRecord? = null
            val pcm = ByteArrayOutputStream()
            var ok = false
            try {
                val minBuf = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
                val size = max(minBuf, RATE / 5 * 2)
                ar = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size)
                if (ar.state != AudioRecord.STATE_INITIALIZED) {
                    ar.release()
                    ar = AudioRecord(MediaRecorder.AudioSource.MIC, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, size)
                }
                if (ar.state == AudioRecord.STATE_INITIALIZED) {
                    ar.startRecording()
                    val buf = ShortArray(RATE / 20) // 50 ms
                    val bb = ByteBuffer.allocate(buf.size * 2).order(ByteOrder.LITTLE_ENDIAN)
                    val want = RATE * SECONDS
                    var got = 0
                    while (!stopRec && got < want) {
                        val n = ar.read(buf, 0, min(buf.size, want - got))
                        if (n <= 0) break
                        bb.clear()
                        var e = 0.0
                        for (i in 0 until n) { bb.putShort(buf[i]); e += buf[i].toDouble() * buf[i] }
                        pcm.write(bb.array(), 0, n * 2)
                        got += n
                        val lvl = min(1f, (sqrt(e / n) / 6000.0).toFloat())
                        main.post { bars.push(lvl) }
                    }
                    ok = got >= RATE * 3
                }
            } catch (e: Throwable) { ok = false }
            finally { try { ar?.stop() } catch (e: Throwable) { }; try { ar?.release() } catch (e: Throwable) { } }
            val bytes = if (ok && !stopRec) wav(pcm.toByteArray()) else null
            main.post { if (alive && !stopRec) recorded(bytes) }
        }.apply { isDaemon = true; start() }
    }

    private fun recorded(wav: ByteArray?) {
        if (wav == null) {
            page.voiceFails++; page.voiceState = "error"; page.voiceTitle = "Could not record"; page.voiceMsg = "Please allow the microphone and try again."
            draw(); return
        }
        page.voiceState = "checking"; draw()
        val line = page.voiceLine
        Thread {
            val up = PUp.send(true, wav, "voice-${System.currentTimeMillis()}.wav", "audio/wav")
            val uri = if (up.ok) up.data.optString("file_uri") else ""
            main.post {
                if (!alive) return@post
                if (uri.isEmpty()) { page.voiceFails++; page.voiceState = "error"; page.voiceTitle = "Upload failed"; page.voiceMsg = "Please check your internet and try again."; draw(); return@post }
                LoginApi.fn("voiceCheck", JSONObject().put("file_uri", uri).put("line", line)) { r -> if (alive) checked(r) }
            }
        }.apply { isDaemon = true; start() }
    }

    private fun checked(r: LoginApi.R) {
        page.voiceTriesLeft = if (r.data.has("tries_left")) r.data.optInt("tries_left", -1) else page.voiceTriesLeft
        if (!r.ok) {
            page.voiceFails++
            page.voiceState = "error"
            page.voiceTitle = if (r.status == 429) "Too many tries" else "Could not check your voice"
            page.voiceMsg = LoginApi.friendly(r, "Please try again in a moment.")
            if (r.data.optString("code") == "too_many") page.voiceTriesLeft = 0
            draw(); return
        }
        when (r.data.optString("result")) {
            "pass" -> { page.voiceState = "pass"; page.voicePassed = true }
            "silent" -> { page.voiceFails++; page.voiceState = "again"; page.voiceTitle = "We couldn't hear you clearly"; page.voiceMsg = "Please read the line a little louder, in a quiet place." }
            "bad_file" -> { page.voiceFails++; page.voiceState = "again"; page.voiceTitle = "The recording didn't work"; page.voiceMsg = "Please try once more." }
            else -> { page.voiceFails++; page.voiceState = "again"; page.voiceTitle = "We couldn't confirm your voice"; page.voiceMsg = "Please read the line again in your normal voice, in a quiet place." }
        }
        draw()
    }

    private fun wav(pcm: ByteArray): ByteArray {
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()); h.putInt(36 + pcm.size); h.put("WAVE".toByteArray())
        h.put("fmt ".toByteArray()); h.putInt(16); h.putShort(1); h.putShort(1); h.putInt(RATE); h.putInt(RATE * 2); h.putShort(2); h.putShort(16)
        h.put("data".toByteArray()); h.putInt(pcm.size)
        return h.array() + pcm
    }

    private fun stop() { stopRec = true; main.removeCallbacks(tick); if (page.voiceState == "recording") page.voiceState = "ready" }

    override fun refresh() { draw() }
    override fun dispose() { alive = false; stop(); bars.live = false; main.removeCallbacksAndMessages(null) }
    override fun onBack(): Boolean = page.voiceState == "checking"
    override fun appVisible(v: Boolean) { if (!v && page.voiceState == "recording") { stop(); draw() } }

    // ── test pictures ──
    override fun preview(variant: String, open: String) {
        page.voiceLine = LINES[0]
        when {
            variant.contains("rec") -> { page.voiceState = "recording"; startedAt = SystemClock.elapsedRealtime() - 3000; main.post(tick); bars.demo() }
            variant.contains("checking") -> page.voiceState = "checking"
            variant.contains("pass") -> { page.voiceState = "pass"; page.voicePassed = true }
            variant.contains("silent") -> { page.voiceState = "again"; page.voiceFails = 1; page.voiceTitle = "We couldn't hear you clearly"; page.voiceMsg = "Please read the line a little louder, in a quiet place." }
            variant.contains("fail") -> { page.voiceState = "again"; page.voiceFails = 2; page.voiceTitle = "We couldn't confirm your voice"; page.voiceMsg = "Please read the line again in your normal voice, in a quiet place." }
            else -> page.voiceState = "ready"
        }
        draw()
    }
}

/** 23 rounded bars: still and soft lilac when idle; while recording they follow her voice (newest on the right). */
@SuppressLint("ViewConstructor")
internal class VoiceBars(ctx: Context) : View(ctx) {
    private val n = 23
    private val lv = FloatArray(n) { 0f }
    private val idle = FloatArray(n) { i -> 0.18f + 0.22f * (0.5f + 0.5f * kotlin.math.sin(i * 0.9f).toFloat()) }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private var wave: ValueAnimator? = null
    private var phase = 0f
    var done = false
        set(v) { field = v; invalidate() }
    var live = false
        set(v) {
            if (field == v) return
            field = v
            if (v) lv.fill(0.08f)
            invalidate()
        }

    fun push(level: Float) {
        System.arraycopy(lv, 1, lv, 0, n - 1)
        lv[n - 1] = max(0.08f, min(1f, level))
        invalidate()
    }
    /** test pictures: a made-up voice */
    fun demo() {
        live = true
        wave?.cancel()
        wave = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 900; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
            addUpdateListener { phase += 0.35f; push(0.25f + 0.6f * kotlin.math.abs(kotlin.math.sin(phase).toFloat() * kotlin.math.cos(phase * 0.37f).toFloat())) }
            start()
        }
    }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow(); wave?.cancel() }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f) return
        val gap = Ui.dp(4f)
        val bw = (w - gap * (n - 1)) / n
        for (i in 0 until n) {
            val v = if (live) lv[i] else idle[i]
            val bh = max(bw, h * v)
            val x = i * (bw + gap)
            r.set(x, (h - bh) / 2f, x + bw, (h + bh) / 2f)
            p.color = when { done -> LK.c(VoiceStep.GREEN); live -> T36.PRI; else -> T36.TINT2 }
            c.drawRoundRect(r, bw / 2f, bw / 2f, p)
        }
    }
}


/** Male account verification presentation follows the approved reference.
 * Existing backend validates male age rather than female voice classification.
 * Never present an unrecorded voice/video as verified. */
internal class MaleVerificationStep(ctx: Context, private val page: WelcomePage) : WelcomeStep(ctx) {
    init {
        val sheet = WK.sheet(ctx, 18f)
        fun card(title: String, description: String, icon: String) = LK.row(ctx, Gravity.TOP).apply {
            background = CssBox(Color.WHITE, 12f, 1f, T36.LINE)
            setPadding(Ui.dpi(13f), Ui.dpi(14f), Ui.dpi(13f), Ui.dpi(14f))
            val image = WK.icoView(ctx, Art36.icon(icon, 2f), T36.PRI, 22f).apply { background = CssBox(T36.TINT, 8f) }
            addView(image, LK.lp(Ui.dpi(36f), Ui.dpi(36f), r = 12f))
            val text = LK.col(ctx)
            text.addView(T36.t(ctx, title, 15f, T36.INK, 700))
            text.addView(T36.t(ctx, description, 13f, T36.MUT, 400, 1.35f), LK.lp(t = 4f))
            addView(text, LK.lp(0, -2, weight = 1f))
        }
        sheet.addView(card("Voice Verification", "Not required for male accounts.", "mic"), LK.lp(-1, -2))
        sheet.addView(card("Video Verification", "Not required for male accounts. Your age will be checked when you enter your date of birth.", "camera"), LK.lp(-1, -2, t = 12f))
        sheet.addView(LK.grow(ctx, 16f))
        val cta = Cta(ctx, "Verify & Continue", heightDp = 50f, reference = true)
        cta.setOnClickListener { page.voiceNext() }
        sheet.addView(cta, LK.lp(-1, -2, t = 18f))
        addView(WK.page(ctx, OnboardingArt.header(ctx, 4, "Verify Your Profile",
            "Verification keeps TrueFind safe and authentic", OnboardingArt.image(ctx, "male_phone"), 205f) { page.voiceBack() }, sheet),
            LayoutParams(-1, -1))
    }
}
