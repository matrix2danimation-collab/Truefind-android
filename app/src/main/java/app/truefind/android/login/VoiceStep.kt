package app.truefind.android.login

import app.truefind.android.One
import android.widget.FrameLayout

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
        /** she may stop by herself after this many seconds (the server needs 2.5 seconds of clear voice) */
        const val LEAST = 4
        const val RATE = 16000
        /** the check was opened outside sign-up and is closed: its picture goes too */
        fun free() = StageArt.clear()
        /** short, easy English lines (the app speaks English); one is picked for each try */
        val LINES = listOf(
            "Hi! I am happy to join True Find and make new friends.",
            "Hello! Music, movies and good talks always make my day.",
            "Namaste! I love talking to new people every evening.",
            "Hi there! Today is a lovely day to start a new chat.",
            "Hello! I enjoy simple talks, good songs and sweet tea.",
            "Hi! My favourite time to talk is after a long day.",
        )
    }

    private val main = Handler(Looper.getMainLooper())
    private val lineText = One.asTitle(LK.t(ctx, "", 17.5f, One.INK, true, 1.32f))
    private val bars = VoiceBars(ctx)
    private val redDot = View(ctx).apply { background = app.truefind.android.Tf.circle(Ui.c("#EF2B3D")) }
    private val timer = T36.t(ctx, "", 15.5f, One.INK, 700)
    private val whole = T36.t(ctx, "of 0:0$SECONDS", 15f, One.SUB, 400)
    private val status = LK.row(ctx)
    private val note = LK.col(ctx)
    private val lock = LK.row(ctx, Gravity.TOP)
    private val cta = Cta(ctx, "Start recording", 56f)
    private val mic = LK.lu(app.truefind.android.Lu.Mic, Color.WHITE, 20f, 2.4f)
    private val square = app.truefind.android.Tf.box(Color.WHITE, 4f).apply { setSize(Ui.dpi(15f), Ui.dpi(15f)) }
    private val skip = WK.link(ctx, "Continue: our team will listen to my recording", 14f) { page.voiceSkip(); page.voiceNext() }.apply { gravity = Gravity.CENTER_HORIZONTAL }
    private val stage = StagePage(ctx, StageLook.MIC, if (page.voiceStandalone) 0 else 4, 5,
        StagePage.words(ctx, "Say it", "like her", StagePage.line(ctx, "A quick voice check, only $SECONDS seconds."), 33f, false), wide = true,
        close = if (page.voiceStandalone) ({ if (page.voiceState != "checking") { stop(); page.voiceBack() } }) else null)
    /** she has read enough and tapped "Stop and check" */
    @Volatile private var enough = false
    private var rec: Thread? = null
    @Volatile private var stopRec = false
    private var alive = true
    private var startedAt = 0L
    private val tick = object : Runnable {
        override fun run() {
            if (page.voiceState != "recording") return
            drawTime()
            main.postDelayed(this, 200)
        }
    }

    init {
        if (page.voiceLine.isEmpty()) page.voiceLine = LINES.random()
        // the line to read: she says it in a bubble
        stage.extra(FrameLayout(ctx).apply {
            background = android.graphics.drawable.GradientDrawable().apply { setColor(Color.WHITE); val r = Ui.dp(24f); val q = Ui.dp(6f); cornerRadii = floatArrayOf(r, r, r, r, r, r, q, q) }
            setPadding(Ui.dpi(16f), Ui.dpi(14f), Ui.dpi(14f), Ui.dpi(15f)); elevation = Ui.dp(4f)
            addView(lineText, FrameLayout.LayoutParams(Ui.dpi(138f), -2))
        })
        val sheet = stage.sheet
        // the moving bars, and under them how long
        val meter = FrameLayout(ctx).apply { background = app.truefind.android.Tf.box(One.TINT, 26f); setPadding(Ui.dpi(20f), Ui.dpi(16f), Ui.dpi(20f), Ui.dpi(16f)); addView(bars, FrameLayout.LayoutParams(-1, -1)) }
        sheet.addView(meter, LK.lp(-1, Ui.dpi(96f), t = 2f))
        status.addView(redDot, LK.lp(Ui.dpi(10f), Ui.dpi(10f), r = 8f)); status.addView(timer, LK.lp(0, -2, weight = 1f)); status.addView(whole)
        sheet.addView(status, LK.lp(-1, -2, t = 13f))
        sheet.addView(note, LK.lp(-1, -2, t = 12f))
        lock.addView(WK.icoView(ctx, Art36.icon("lock", 2.1f), One.SUB, 18f), LK.lp(Ui.dpi(18f), Ui.dpi(18f), r = 10f, t = 1f))
        lock.addView(T36.t(ctx, "Private. Only our team hears it, and it is deleted within 30 days.", 14f, One.SUB, 400, 1.4f), LK.lp(0, -2, weight = 1f))
        sheet.addView(lock, LK.lp(-1, -2, t = 14f))
        sheet.addView(LK.grow(ctx, 16f))
        cta.setOnClickListener { onCta() }
        sheet.addView(cta, LK.lp(-1, -2))
        sheet.addView(skip, LK.lp(-1, -2, t = 10f))
        addView(stage, LayoutParams(-1, -1))
        draw()
    }
    private fun gone() = ((SystemClock.elapsedRealtime() - startedAt) / 1000).toInt().coerceIn(0, SECONDS)
    /** the seconds, and the button that opens once there is enough to check */
    private fun drawTime() {
        val s = gone(); val t = "Recording  0:0$s"
        if (timer.text.toString() != t) timer.text = t
        val ready = s >= LEAST
        cta.off = !ready || enough; cta.setLabel(if (ready) "Stop and check" else "Keep reading…"); cta.sign(if (ready) square else null)
    }

    /** the screen for the current state: ready · recording · checking · pass · again (silent / not sure / failed) · error */
    private fun draw() {
        val said = "“${page.voiceLine}”"; if (lineText.text.toString() != said) lineText.text = said
        note.removeAllViews()
        val st = page.voiceState
        cta.busy = st == "checking"; cta.off = false; cta.sign(null)
        redDot.visibility = if (st == "recording") View.VISIBLE else View.GONE
        status.visibility = if (st == "recording" || st == "ready") View.VISIBLE else View.GONE
        lock.visibility = status.visibility
        note.visibility = if (st == "recording" || st == "ready") View.GONE else View.VISIBLE
        when (st) {
            "recording" -> { bars.done = false; bars.live = true; drawTime() }
            "checking" -> { bars.live = false; note.addView(box("Checking your voice…", "This takes a few seconds.", T36.PRI, T36.TINT, "clock")) }
            "pass" -> {
                bars.live = false; bars.done = true
                note.addView(box("Voice verified", if (page.voiceStandalone) "You are a True Find Creator. One more step: verify your face with a short live video, then go online and earn." else "You are a True Find Creator. Finish your profile, then verify your face once to take calls, go live and earn.", One.GREEN, One.GREEN_BG, "check"))
                setCta("Continue")
            }
            "again", "error" -> {
                bars.live = false
                note.addView(box(page.voiceTitle, page.voiceMsg, if (st == "error") LK.err else One.AMBER, if (st == "error") One.RED_BG else One.AMBER_BG, "info"))
                setCta(if (page.voiceTriesLeft == 0) (if (page.voiceStandalone) "Close" else "Continue") else "Try again")
            }
            else -> { bars.live = false; bars.done = false; timer.text = "Tap, then read the line aloud"; setCta("Start recording"); cta.sign(mic) }
        }
        // after two tries that did not pass (or no tries left) she may go on: the team listens to her recording
        skip.visibility = if (!page.voiceStandalone && (st == "again" || st == "error") && page.voiceTriesLeft != 0 && page.voiceFails >= 2) View.VISIBLE else View.GONE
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
            "recording" -> if (gone() >= LEAST) { enough = true; drawTime(); if (LoginApi.demo != null) { page.voiceState = "pass"; page.voicePassed = true; draw() } }
            "checking" -> {}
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
        page.voiceState = "recording"; stopRec = false; enough = false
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
                    while (!stopRec && !enough && got < want) {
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
    override fun setLive(v: Boolean) { stage.live(v); if (v && !page.voiceStandalone) StageArt.warm(context, "girlcard") }
    override fun dispose() { alive = false; stage.live(false); stop(); bars.live = false; main.removeCallbacksAndMessages(null) }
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
            p.color = when { done -> One.GREEN; live -> T36.PRI; else -> T36.TINT2 }
            c.drawRoundRect(r, bw / 2f, bw / 2f, p)
        }
    }
}
