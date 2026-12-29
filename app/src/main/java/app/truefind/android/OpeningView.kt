package app.truefind.android

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.view.Choreographer
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.ViewGroup
import android.widget.FrameLayout
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.sin

/**
 * The opening screen (owner, 29 Dec 2026: his pick 2 "बैंगनी पर्दा" of five; before it "Voice wave", 24 Dec). The phone itself
 * shows the white sound bars on purple the moment the app is tapped (open_mark.xml, open_bg); this carries on from the same
 * place: the bars move, the purple page closes like a round curtain into the logo's badge, the bars take their own colour and
 * the name comes. About a second and a half, then it fades into the page that got ready under it. A touch ends it at once.
 *
 * 25 Dec 2026 (owner's film: it stood still for up to 0.8 s, "हैंग ना हो एक सेकंड के लिए भी"): the pages get ready on the app's
 * main thread at the very same time, and the movement was drawn there too. It now has a surface and a thread of its own
 * ([Film]): whatever the pages do, it keeps moving. The page is first drawn when the logo stands (from then on the film draws
 * nothing either), and the film fades only once the page is there and runs calmly.
 */
@SuppressLint("ViewConstructor")
class OpeningView(ctx: Context) : FrameLayout(ctx), SurfaceHolder.Callback {
    var onGone: (() -> Unit)? = null
    /** the logo stands: the page may be drawn from here on (until then drawing it would only take from the movement) */
    var onPage: (() -> Unit)? = null
    /** the curtain has left the top of the screen: the clock over it is dark from here on */
    var onWhite: (() -> Unit)? = null
    /** how tall the navy strip behind the clock is (the surface lies over it, so it paints the same strip) */
    var strip: () -> Int = { 0 }
    var stripColor = Color.TRANSPARENT

    private val still = android.os.Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled()
    /** Android 12 and up: the phone's own start picture still lies over this (MainActivity lets go of it), nothing moves yet */
    private var covered = android.os.Build.VERSION.SDK_INT >= 31
    private var film: Film? = null
    private var gone = false
    /** the page shows under the surface: this view itself draws nothing any more */
    private var bare = false
    private var seen = false
    /** test builds: how long the main thread stood still meanwhile (for the log line only) */
    @Volatile private var mainWorst = 0L
    private val mainWatch = object : Choreographer.FrameCallback {
        var before = 0L
        override fun doFrame(now: Long) {
            if (gone) return
            val at = System.nanoTime()
            if (before != 0L) mainWorst = maxOf(mainWorst, (at - before) / 1_000_000L)
            before = at
            Choreographer.getInstance().postFrameCallback(this)
        }
    }
    private val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val uncover = Runnable { uncovered() }
    private val giveUp = Runnable { say("time is up"); finish() }
    private fun say(w: String) { if (BuildConfig.SELF_UPDATE) android.util.Log.i("TFDBG", "opening: $w") }

    init {
        setBackgroundColor(if (still) Color.WHITE else PURPLE)
        outlineProvider = null
        translationZ = Ui.dp(4000f)      // over every page, under the navy strip behind the clock
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        addView(SurfaceView(ctx).apply {
            setZOrderOnTop(true)
            holder.setFormat(PixelFormat.TRANSLUCENT)
            holder.addCallback(this@OpeningView)
        }, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    /** until the film's first picture is there: the white bars where the phone showed it */
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!seen) {
            seen = true
            postDelayed(giveUp, 6500L)
            if (BuildConfig.SELF_UPDATE) Choreographer.getInstance().postFrameCallback(mainWatch)
            if (covered) postDelayed(uncover, 700L)   // (should the phone never say its picture is gone)
        }
        if (bare) return
        val mh = Ui.dp(MARK_DP)
        if (!still) Brand.drawBars(canvas, (width - mh * Brand.MARK_RATIO) / 2f, (height - mh) / 2f, mh, white) { 1f }
    }

    override fun surfaceCreated(holder: SurfaceHolder) { say("surface") }
    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        if (gone || film != null || width <= 0 || height <= 0) return
        film = Film(holder, width.toFloat(), height.toFloat()).also { it.run = !covered; it.begin() }
    }
    override fun surfaceDestroyed(holder: SurfaceHolder) { say("surface gone"); film?.stop(wipe = OLD); finish() }

    /** the phone's start picture is gone: the logo, in the same place, begins to move */
    fun uncovered() {
        if (!covered) return
        covered = false
        removeCallbacks(uncover)
        film?.run = true
    }

    /** the film covers everything: the page may show under it, and the film hears when the page is drawn and runs calmly */
    private fun letGo() {
        if (gone || bare) return
        bare = true
        background = null
        onPage?.invoke()
        invalidate()
        var before = 0L; var calm = 0
        Choreographer.getInstance().postFrameCallback(object : Choreographer.FrameCallback {
            override fun doFrame(now: Long) {
                if (gone) return
                if (before != 0L) { if (now - before < 36_000_000L) calm++ else calm = 0 }
                before = now
                film?.pageDrawn = true
                if (calm >= 6) film?.pageCalm = true else Choreographer.getInstance().postFrameCallback(this)
            }
        })
    }

    /** ends it now (a call comes in, its time is over) */
    fun finish() {
        if (gone) return
        gone = true
        film?.stop(wipe = OLD)
        removeCallbacks(giveUp); removeCallbacks(uncover)
        bare = true; background = null
        // (never while the window is drawing or handing out a touch)
        post { onPage?.invoke(); if (OLD || windowVisibility == VISIBLE) takeAway() else waiting = true }
    }

    /**
     * The app is leaving the screen (the Home button pressed while it opens). Up to Android 11 the phone may keep the surface's
     * last picture standing over the app for good, though the view is long gone: the purple page stayed, 20 times of 55 (found and
     * measured 29 Dec 2026; taking the view away later made it 37). So there the opening ends right here, while the app still is
     * on the screen, and its surface is wiped clear first ([Film.stop]): a picture that stays behind has nothing in it.
     */
    fun leaving(): Boolean {
        if (!OLD || gone) return false
        say("leaving"); finish()
        return true
    }

    // (Android 12 and up: over, but the app is not on the screen: it goes when the app is back in front)
    private var waiting = false
    private var away = false
    private fun takeAway() {
        if (away) return
        away = true; waiting = false
        (parent as? ViewGroup)?.removeView(this); onGone?.invoke(); say("taken away")
    }
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE && waiting) postDelayed({ if (waiting && windowVisibility == VISIBLE) takeAway() }, 120L)
    }

    override fun onInterceptTouchEvent(ev: MotionEvent) = true
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) film?.hurry = true
        return true
    }

    /** the movement itself, on a thread of its own: nothing the pages do can hold it up */
    private inner class Film(private val holder: SurfaceHolder, private val w: Float, private val h: Float) : Choreographer.FrameCallback {
        @Volatile var run = false
        @Volatile var hurry = false
        @Volatile var pageDrawn = false
        @Volatile var pageCalm = false
        private val lock = Any()
        private var alive = true
        private var whiteTold = false
        private val thread = HandlerThread("tf-opening", Process.THREAD_PRIORITY_DISPLAY)
        private val navy = Paint().apply { color = stripColor }
        private val soft = Paint(Paint.FILTER_BITMAP_FLAG)
        private var t = if (still) SETTLED else 0f       // ms since the logo began to move
        private var last = 0L
        private var fade = -1f                           // ms since it began to fade
        private var told = false
        private var frames = 0
        private var drawn = false
        private var stands = false                       // the finished picture is on the screen: nothing to draw until it fades
        private var worst = 0L
        private var worstFade = 0L
        private var moving = 0
        private var paints = 0; private var paintSum = 0L; private var paintWorst = 0L
        private var late = 0

        // the logo's own place
        private val u = w / 390f
        private val lw = min(276f * u, Ui.dp(340f)); private val lh = lw / Brand.RATIO
        private val left = (w - lw) / 2f; private val top = 360f / 844f * h - lh / 2f
        private var name: Bitmap? = null
        private var whole: Bitmap? = null

        fun begin() {
            thread.start()
            Handler(thread.looper).post {
                // the name is painted once and then only moved
                name = Bitmap.createBitmap(ceil(lw).toInt() + 1, ceil(lh).toInt() + 1, Bitmap.Config.ARGB_8888).also { Brand.drawName(Canvas(it), 0f, 0f, lh, 1f) }
                if (!still) hang()
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
        /** nothing touches the surface after this */
        fun stop(wipe: Boolean = false) {
            synchronized(lock) {
                if (!alive) return
                alive = false
                // (straight on the surface: the holder gives no canvas any more once the surface is on its way out)
                if (wipe) try {
                    val s = holder.surface
                    if (s.isValid) { val c = s.lockCanvas(null); try { c.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR) } finally { s.unlockCanvasAndPost(c) }; say("wiped") }
                } catch (e: Throwable) { say("not wiped: $e") }
            }
            thread.quitSafely()
        }

        override fun doFrame(now: Long) {
            val step = if (last == 0L) 0L else (now - last) / 1_000_000L
            last = now
            if (run) {
                if (frames++ > 0 && t < SETTLED) { worst = maxOf(worst, step); moving++; if (step > 34L) late++ }
                if (fade >= 0f) worstFade = maxOf(worstFade, step)
                t += min(step, 66L).toFloat()
            }
            if (fade >= 0f) fade += min(step, 50L)
            else if (pageDrawn && (hurry || (t >= FADE_AT && (pageCalm || t >= FADE_AT + PATIENCE)))) fade = 0f
            val done = fade >= FADE
            val ok = synchronized(lock) {
                if (!alive) return
                // (nothing is drawn again while nothing changes: before it begins to move, and while the logo stands)
                if (fade < 0f && (stands || (!run && drawn))) true else try {
                    drawn = true
                    stands = t >= SETTLED
                    // a plain canvas, not the phone's hardware one: that goes through the one drawing thread the pages use as
                    // well, and their first picture kept the film waiting there (measured, 25 Dec 2026)
                    val c = changed().let { if (it == null) holder.lockCanvas() else holder.lockCanvas(it) }
                    if (c == null) false else { try { val from = System.nanoTime(); picture(c, done); val took = System.nanoTime() - from; paints++; paintSum += took; paintWorst = maxOf(paintWorst, took) } finally { holder.unlockCanvasAndPost(c) }; true }
                } catch (e: Throwable) { false }
            }
            if (!ok || done) {
                if (BuildConfig.SELF_UPDATE) android.util.Log.i("TFDBG", "opening film: moving $moving late $late longest $worst ms, fade longest $worstFade ms, whole ${t.toInt()} ms, main thread longest $mainWorst ms, painting ${w.toInt()}x${h.toInt()} usual ${paintSum / 1000 / maxOf(1, paints)} us longest ${paintWorst / 1000} us" + if (ok) "" else " (no surface)")
                this@OpeningView.post { finish() }
                return
            }
            if (!whiteTold && run && (still || t >= CLOSE_AT + CLOSE * .5f)) { whiteTold = true; this@OpeningView.post { if (!gone) onWhite?.invoke() } }
            if (!told && run && (hurry || (t >= SETTLED && stands))) { told = true; this@OpeningView.post { letGo() } }
            Choreographer.getInstance().postFrameCallback(this)
        }

        private fun picture(c: Canvas, empty: Boolean) {
            if (!empty && fade < 0f) { all(c); return }
            c.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
            if (empty) return
            // the finished picture is painted once and only gets paler
            val p = whole ?: Bitmap.createBitmap(w.toInt(), h.toInt(), Bitmap.Config.ARGB_8888).also { all(Canvas(it)); whole = it }
            soft.alpha = (255 * (1f - fade / FADE)).toInt().coerceIn(0, 255)
            c.drawBitmap(p, 0f, 0f, soft)
        }

        // the purple page, painted once; from its first moments (plain, as the phone showed it) it takes on its soft run
        private val plain = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PURPLE }
        private val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        private val hole = android.graphics.Path()
        private var curtain: Bitmap? = null
        private var curtainPaint: Paint? = null
        private fun hang() {
            val b = Bitmap.createBitmap(w.toInt(), h.toInt(), Bitmap.Config.ARGB_8888)
            Canvas(b).drawPaint(Paint().apply { shader = android.graphics.LinearGradient(0f, 0f, w, h, intArrayOf(Ui.c("#5231D9"), PURPLE, Ui.c("#814CFF")), floatArrayOf(0f, .55f, 1f), android.graphics.Shader.TileMode.CLAMP) })
            curtain = b
            curtainPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = android.graphics.BitmapShader(b, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP) }
        }

        // only what changes is painted: at first the bars, then the closing curtain with the logo (a whole screen of purple for
        // every picture was four times the work of the old opening; measured, 29 Dec 2026). The surface keeps the rest.
        private val part = android.graphics.Rect()
        private var full = 0                              // whole pictures so far with the purple in its final run
        private var lastEdge: android.graphics.RectF? = null
        private fun changed(): android.graphics.Rect? {
            if (still || fade >= 0f) return null
            val q = inOut(part(CLOSE_AT, CLOSE))
            if (q <= 0f) {
                if (t < 180f || full++ < 1) return null
                val m = Ui.dp(MARK_DP) * .62f
                part.set((w / 2f - m).toInt(), (h / 2f - m).toInt(), (w / 2f + m).toInt(), (h / 2f + m).toInt())
                return part
            }
            val was = lastEdge
            val bx = left + 271.1f / 322.3f * lh; val by = top + 246.5f / 322.3f * lh
            val cx = mix(w / 2f, bx, q); val cy = mix(h / 2f, by, q); val r = w.let { kotlin.math.hypot(it, h) * (1f - q) } + 4f
            lastEdge = android.graphics.RectF(cx - r, cy - r, cx + r, cy + r)
            if (was == null) return null
            // the curtain as it was a moment ago, and the logo's place with the sign on its way there
            val m = Ui.dp(MARK_DP) * .62f; val far = lh * .15f + 4f
            was.union(left - far, top - far, left + lw + far, top + lh + far)
            was.union(w / 2f - m, h / 2f - m, w / 2f + m, h / 2f + m)
            part.set(maxOf(0f, was.left).toInt(), maxOf(0f, was.top).toInt(), min(w, was.right + 1f).toInt(), min(h, was.bottom + 1f).toInt())
            return part
        }

        private fun all(canvas: Canvas) {
            // the sign goes from the middle of the screen, as the phone showed it, to its own place
            val q = if (still) 1f else inOut(part(CLOSE_AT, CLOSE))
            val mh = mix(Ui.dp(MARK_DP), lh, q)
            val mx = mix(w / 2f - Ui.dp(MARK_DP) * Brand.MARK_RATIO / 2f, left, q)
            val my = mix(h / 2f - Ui.dp(MARK_DP) / 2f, top, q)
            if (q <= 0f) {
                val seen = part(0f, 180f)
                if (seen < 1f) canvas.drawColor(PURPLE, PorterDuff.Mode.SRC)
                curtain?.let { soft.alpha = (255 * seen).toInt(); canvas.drawBitmap(it, 0f, 0f, soft) }
                Brand.drawBars(canvas, mx, my, mh, white) { i -> beat(i) }
                return
            }
            canvas.drawColor(Color.WHITE, PorterDuff.Mode.SRC)
            val s = strip()
            if (s > 0) canvas.drawRect(0f, 0f, w, s.toFloat(), navy)
            val n = if (still) 1f else part(CLOSE_AT + 400f, 250f)
            if (n > 0f) name?.let { soft.alpha = (255 * n).toInt(); canvas.drawBitmap(it, left, top, soft) }
            val pop = if (still) 1f else if (q < 1f) 0f else mix(.75f, 1f, back(part(CLOSE_AT + CLOSE - 50f, 250f)))
            Brand.drawMark(canvas, mx, my, mh, pop, level = true) { i -> beat(i) }
            if (q >= 1f) return
            // the curtain: a round window of purple on its way into the badge, the bars white inside it
            val bx = left + 271.1f / 322.3f * lh; val by = top + 246.5f / 322.3f * lh
            val cx = mix(w / 2f, bx, q); val cy = mix(h / 2f, by, q)
            val r = maxOf(kotlin.math.hypot(w, h) * (1f - q), 72f / 322.3f * lh)
            canvas.drawCircle(cx, cy, r, curtainPaint ?: plain)
            hole.rewind(); hole.addCircle(cx, cy, r, android.graphics.Path.Direction.CW)
            canvas.save(); canvas.clipPath(hole)
            Brand.drawBars(canvas, mx, my, mh, white) { i -> beat(i) }
            canvas.restore()
        }

        /** how tall the bar [i] is: it sounds while the curtain is up and comes to rest when it has closed */
        private fun beat(i: Int): Float {
            if (still) return 1f
            val loud = part(0f, 120f) * (1f - part(CLOSE_AT + CLOSE, 200f))
            return mix(1f, .55f + .5f * (.5f + .5f * sin(t * .015f + i * 1.3f)), loud)
        }
        private fun part(from: Float, long: Float) = ((t - from) / long).coerceIn(0f, 1f)
        private fun inOut(x: Float) = if (x < .5f) 4f * x * x * x else 1f - (2f - 2f * x).let { it * it * it } / 2f
        private fun mix(a: Float, b: Float, x: Float) = a + (b - a) * x
        /** 0 → a little over 1 → 1 */
        private fun back(x: Float): Float { val y = x - 1f; return 1f + 2.9f * y * y * y + 1.9f * y * y }
    }

    private companion object {
        /** Android 11 and older: see [leaving] */
        val OLD = android.os.Build.VERSION.SDK_INT <= 30
        /** the sign's height in open_mark.xml */
        const val MARK_DP = 92f
        /** the purple page the phone shows first (res: open_bg) */
        val PURPLE = Color.rgb(0x6C, 0x4B, 0xFF)
        /** the curtain begins to close, and how long it takes */
        const val CLOSE_AT = 350f
        const val CLOSE = 500f
        const val SETTLED = 1060f
        /** the whole name stands about half a second, long enough to read it */
        const val FADE_AT = 1500f
        const val FADE = 180f
        /** how much longer it stands, at most, for a page that is still getting ready */
        const val PATIENCE = 900f
    }
}
