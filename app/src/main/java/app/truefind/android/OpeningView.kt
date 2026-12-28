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
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.sin

/**
 * The opening screen (owner, 24 Dec 2026: his pick 2 "Voice wave" of twelve, with the moving logo). The phone itself shows the
 * logo's sign on white the moment the app is tapped (open_mark.xml); this carries on from the same place: the sound bars
 * move, the tick pops in, the name slides out and a light voice wave rises from the bottom. A little over a second, then it fades
 * into the page that got ready under it. A touch ends it at once.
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
    private val uncover = Runnable { uncovered() }
    private val giveUp = Runnable { finish() }

    init {
        setBackgroundColor(Color.WHITE)
        outlineProvider = null
        translationZ = Ui.dp(4000f)      // over every page, under the navy strip behind the clock
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        addView(SurfaceView(ctx).apply {
            setZOrderOnTop(true)
            holder.setFormat(PixelFormat.TRANSLUCENT)
            holder.addCallback(this@OpeningView)
        }, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    /** until the film's first picture is there: the logo's sign where the phone showed it */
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
        Brand.drawMark(canvas, (width - mh * Brand.MARK_RATIO) / 2f, (height - mh) / 2f, mh, 1f) { 1f }
    }

    override fun surfaceCreated(holder: SurfaceHolder) {}
    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        if (gone || film != null || width <= 0 || height <= 0) return
        film = Film(holder, width.toFloat(), height.toFloat()).also { it.run = !covered; it.begin() }
    }
    override fun surfaceDestroyed(holder: SurfaceHolder) { film?.stop(); finish() }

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
        film?.stop()
        removeCallbacks(giveUp); removeCallbacks(uncover)
        // (never while the window is drawing or handing out a touch)
        post { onPage?.invoke(); (parent as? ViewGroup)?.removeView(this); onGone?.invoke() }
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
        private val thread = HandlerThread("tf-opening", Process.THREAD_PRIORITY_DISPLAY)
        private val wave = arrayOf(Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.c("#EDE7FF") }, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.c("#E1D7FF") })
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
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
        /** nothing touches the surface after this */
        fun stop() { synchronized(lock) { if (!alive) return; alive = false }; thread.quitSafely() }

        override fun doFrame(now: Long) {
            val step = if (last == 0L) 0L else (now - last) / 1_000_000L
            last = now
            if (run) {
                if (frames++ > 0 && t < SETTLED) { worst = maxOf(worst, step); moving++; if (step > 34L) late++ }
                if (fade >= 0f) worstFade = maxOf(worstFade, step)
                t += min(step, 50L).toFloat()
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
                    val c = holder.lockCanvas()
                    if (c == null) false else { try { val from = System.nanoTime(); picture(c, done); val took = System.nanoTime() - from; paints++; paintSum += took; paintWorst = maxOf(paintWorst, took) } finally { holder.unlockCanvasAndPost(c) }; true }
                } catch (e: Throwable) { false }
            }
            if (!ok || done) {
                if (BuildConfig.SELF_UPDATE) android.util.Log.i("TFDBG", "opening film: moving $moving late $late longest $worst ms, fade longest $worstFade ms, whole ${t.toInt()} ms, main thread longest $mainWorst ms, painting ${w.toInt()}x${h.toInt()} usual ${paintSum / 1000 / maxOf(1, paints)} us longest ${paintWorst / 1000} us" + if (ok) "" else " (no surface)")
                this@OpeningView.post { finish() }
                return
            }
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

        private fun all(canvas: Canvas) {
            canvas.drawColor(Color.WHITE, PorterDuff.Mode.SRC)
            // the voice wave, from the bottom edge up: his design is 390 wide, 844 high
            val bw = 15f * u; val step = w / WAVE.size
            for (i in WAVE.indices) {
                val up = if (still) 1f else out(part(40f + abs(i - 7.5f) * 26f, 440f))
                if (up <= 0f) continue
                val high = WAVE[i] / 844f * h * up * (if (still) 1f else 1f + .035f * (1f - part(420f, 200f)) * sin(t / 130f + i * .9f))
                val x = (step - bw) / 2f + i * step
                canvas.drawRoundRect(x, h - high, x + bw, h + bw, bw / 2f, bw / 2f, wave[i % 2])
            }
            // the logo: its sign from the middle of the screen, as the phone showed it, to its own place
            val g = if (still) 1f else inOut(part(0f, 440f))
            val mh = mix(Ui.dp(MARK_DP), lh, g)
            val mx = mix(w / 2f - Ui.dp(MARK_DP) * Brand.MARK_RATIO / 2f, left, g)
            val my = mix(h / 2f - Ui.dp(MARK_DP) / 2f, top, g)
            if (still) Brand.drawMark(canvas, mx, my, mh, 1f) { 1f }
            else Brand.drawMark(canvas, mx, my, mh, tick()) { i -> beat(part(20f + i * 45f, 360f)) }
            val n = if (still) 1f else out(part(340f, 280f))
            if (n > 0f) name?.let { soft.alpha = (255 * n).toInt(); canvas.drawBitmap(it, left - (1f - n) * 60f / 1476f * lw, top, soft) }
            val s = strip()
            if (s > 0) canvas.drawRect(0f, 0f, w, s.toFloat(), navy)
        }

        private fun part(from: Float, long: Float) = ((t - from) / long).coerceIn(0f, 1f)
        private fun out(x: Float): Float { val y = 1f - x; return 1f - y * y * y }
        private fun inOut(x: Float) = if (x < .5f) 4f * x * x * x else 1f - (2f - 2f * x).let { it * it * it } / 2f
        private fun mix(a: Float, b: Float, x: Float) = a + (b - a) * x
        /** a sound bar: down, up a little past its own height, and there */
        private fun beat(x: Float) = when {
            x < .3f -> mix(1f, .28f, inOut(x / .3f))
            x < .72f -> mix(.28f, 1.12f, inOut((x - .3f) / .42f))
            else -> mix(1.12f, 1f, inOut((x - .72f) / .28f))
        }
        /** the tick: away while the bars move, then it pops in */
        private fun tick(): Float = when {
            t < 60f -> 1f
            t < 180f -> 1f - part(60f, 120f)
            t < 330f -> 0f
            t < 470f -> mix(0f, 1.2f, out(part(330f, 140f)))
            else -> mix(1.2f, 1f, inOut(part(470f, 110f)))
        }
    }

    private companion object {
        /** the sign's height in open_mark.xml */
        const val MARK_DP = 92f
        const val SETTLED = 640f
        /** the whole name stands about 0.6 s, long enough to read it (owner, 24 Dec 2026: 0.3 s more) */
        const val FADE_AT = 1220f
        const val FADE = 180f
        /** how much longer it stands, at most, for a page that is still getting ready */
        const val PATIENCE = 900f
        val WAVE = floatArrayOf(60f, 110f, 170f, 120f, 215f, 285f, 200f, 330f, 250f, 300f, 190f, 240f, 130f, 175f, 95f, 55f)
    }
}
