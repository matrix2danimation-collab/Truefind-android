package app.truefind.android

import androidx.core.graphics.withSave

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator

/**
 * The pull-down-to-refresh button — owner, 7 Dec 2026: an exact copy of the Claude app's refresh (his screen
 * recording): a small round white button slides down from the top over the page (the page itself stays still),
 * with a circular arrow in it that grows and turns as the finger pulls (faint until the pull is far enough, then
 * full colour); let go far enough and it settles and turns as a spinning arc, then slides back up when done.
 * Drawn the way Android's own Material 3 pull-to-refresh draws it (40 dp button, 2.5 dp line, 10 × 5 dp arrow
 * head, the 1.332 s spinning arc). Replaces the five-dot loader (Nov 16 / Nov 23). [dots] = the arrow's colour
 * (True Find purple; Reconnect pink); [ring] is no longer drawn (kept so every page's call stays the same).
 */
class PullSpinner @JvmOverloads constructor(ctx: Context, dots: Int = BLUE, ring: Int = Ui.c("#E8E3FF")) : View(ctx) {
    companion object {
        val BLUE = Ui.c("#6C4BFF")
        /** Reconnect: its own pink, not the blue (owner, 19 Nov evening) */
        val PINK get() = K.rose
        val PINK_RING get() = K.line
        private val FOSI = PathInterpolator(0.4f, 0f, 0.2f, 1f)   // Material "fast out, slow in"
    }
    private val disc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        setShadowLayer(Ui.dp(1.6f), 0f, Ui.dp(0.6f), 0x40000000)
    }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = dots; style = Paint.Style.STROKE; strokeWidth = Ui.dp(2.5f); strokeCap = Paint.Cap.BUTT
    }
    private val head = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = dots; style = Paint.Style.FILL }
    private val headPath = android.graphics.Path()
    private val box = android.graphics.RectF()
    private var frac = 0f          // how far pulled, 1 = far enough to refresh
    var spinning = false
        private set
    private var t0 = 0L
    private var turn0 = 0f         // the spinning arc starts where the pulled arrow's arc was (no jump)
    private var back: ValueAnimator? = null
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1332; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
        addUpdateListener { invalidate() }
    }

    init {
        background = null
        outlineProvider = null          // its own soft shadow (drawn), not the page-level one
        setLayerType(LAYER_TYPE_SOFTWARE, null)
        alpha = 0f
        translationY = -Ui.dp(48f)
    }

    /** d = how far it has come down (dp). The button follows the finger 1 : 1. */
    fun pull(d: Float, readyAt: Float) {
        animate().cancel(); back?.cancel(); back = null
        place(d, readyAt)
    }

    private fun place(d: Float, readyAt: Float) {
        frac = (d / readyAt).coerceAtLeast(0f)
        alpha = if (d <= 0.5f) 0f else 1f
        translationY = Ui.dp(d - 46f)
        scaleX = 1f; scaleY = 1f
        invalidate()
    }

    fun spin(restDp: Float) {
        back?.cancel(); back = null
        spinning = true
        alpha = 1f
        animate().translationY(Ui.dp(restDp)).scaleX(1f).scaleY(1f).setDuration(260)
            .setInterpolator(PathInterpolator(0.2f, 0f, 0f, 1f)).start()
        // start 0.5 s into the arc's cycle: it is long already (like the full arrow), and turned to the arrow's place
        val f = frac.coerceAtLeast(1f)
        val over = (f - 1f).coerceIn(0f, 2f)
        val arrowStart = (-0.25f + 0.4f + (over - over * over / 4f) * 2f) * 0.5f * 360f
        turn0 = arrowStart - (500f / 6660f * 5f * 216f + 286f * 500f / 1332f - 90f)
        t0 = android.os.SystemClock.uptimeMillis() - 500
        if (!anim.isStarted) anim.start()
    }

    fun hide() {
        if (spinning) {
            // done: slides back up under the top, still turning
            animate().translationY(-Ui.dp(48f)).setDuration(280).setInterpolator(PathInterpolator(0.3f, 0f, 0.8f, 0.15f))
                .withEndAction { anim.cancel(); spinning = false; alpha = 0f; frac = 0f }.start()
        } else {
            // let go too early: the button goes back up the way it came, its arrow shrinking
            val from = translationY / Ui.density + 46f
            if (from <= 0.5f) { place(0f, 64f); return }
            back?.cancel()
            back = ValueAnimator.ofFloat(from, 0f).apply {
                duration = 220; interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)
                addUpdateListener { place(it.animatedValue as Float, 64f) }
                start()
            }
        }
    }

    override fun onDraw(c: Canvas) {
        val cx = width / 2f; val cy = height / 2f
        c.drawCircle(cx, cy, min(cx, cy) - Ui.dp(1.6f), disc)
        val r = Ui.dp(6.75f) * (min(cx, cy) - Ui.dp(1.6f)) / Ui.dp(19f)
        box.set(cx - r, cy - r, cx + r, cy + r)
        if (spinning) {
            // Material 3's spinning arc: grows to 290°, shrinks again, the whole turning on
            val t = android.os.SystemClock.uptimeMillis() - t0
            val local = (t % 1332).toFloat()
            val turns = (t % 6660).toFloat() / 1332f
            val base = 286f * local / 1332f
            val endP = 290f * FOSI.getInterpolation((local / 666f).coerceAtMost(1f))
            val startP = if (local < 666f) 0f else 290f * FOSI.getInterpolation((local - 666f) / 666f)
            val start = turns * 216f + startP + base - 90f + turn0
            arc.alpha = 255
            c.drawArc(box, start, (endP - startP).coerceAtLeast(1f), false, arc)
            return
        }
        // the pull: an arc with an arrow head, growing and turning with the finger
        val f = frac
        val adjusted = ((min(1f, f) - 0.4f).coerceAtLeast(0f)) * 5f / 3f
        val over = (abs(f) - 1f).coerceIn(0f, 2f)
        val tension = over - over * over / 4f
        val rotation = (-0.25f + 0.4f * adjusted + tension * 2f) * 0.5f
        val startA = rotation * 360f
        val endA = (rotation + adjusted * 0.8f) * 360f
        val a = if (f < 1f) 77 else 255
        arc.alpha = a; head.alpha = a
        val sweep = endA - startA
        if (sweep > 0.1f) c.drawArc(box, startA, sweep, false, arc)
        val scale = min(1f, adjusted)
        if (scale > 0f) {
            val w = Ui.dp(10f) * scale * (r / Ui.dp(6.75f)); val h = Ui.dp(5f) * scale * (r / Ui.dp(6.75f))
            headPath.reset()
            headPath.moveTo(0f, 0f); headPath.lineTo(w, 0f); headPath.lineTo(w / 2f, h); headPath.close()
            headPath.offset(cx + r - w / 2f, cy - arc.strokeWidth / 2f)
            c.withSave { c.rotate(endA, cx, cy); c.drawPath(headPath, head); }
        }
    }

    private fun min(a: Float, b: Float) = if (a < b) a else b
    private fun abs(a: Float) = if (a < 0f) -a else a
}


/**
 * Pull down at the top of a page to refresh — for any page (owner, 19 Nov evening: Reconnect, Live Room,
 * Live Dance, Games, Expert Talk, Dashboard and its earnings pages too; "wherever it is needed").
 * [scroll] goes inside a [PullHost] with the five-dot circle over it, the same as Home. [refresh] loads the page
 * again and calls done() when everything is back: the circle turns at least 0.65 s, at most 8 s. No vibration.
 */
class PullRefresh private constructor(val host: PullHost, val spinner: PullSpinner) {
    companion object {
        /** [scroll] has no parent yet: the returned host goes where it would have gone */
        fun around(scroll: View, dots: Int = PullSpinner.BLUE, ring: Int = Ui.c("#E8E3FF"), canPull: () -> Boolean = { true },
                   refresh: (done: () -> Unit) -> Unit): PullRefresh {
            val ctx = scroll.context
            val host = PullHost(ctx)
            val sp = PullSpinner(ctx, dots, ring)
            host.addView(scroll, android.widget.FrameLayout.LayoutParams(-1, -1))
            host.addView(sp, android.widget.FrameLayout.LayoutParams(Ui.dpi(42f), Ui.dpi(42f), android.view.Gravity.TOP or android.view.Gravity.CENTER_HORIZONTAL).apply { topMargin = Ui.dpi(4f) })
            sp.elevation = Ui.dp(20f)
            val pr = PullRefresh(host, sp)
            host.canPull = { !scroll.canScrollVertically(-1) && !sp.spinning && scroll.isShown && canPull() }
            host.onPull = { d -> sp.pull(d, 64f) }
            host.onRelease = { d -> if (d >= 64f) pr.start(refresh) else sp.hide() }
            return pr
        }
        /** [scroll] already sits in a parent: the host takes its place there */
        fun inPlace(scroll: View, dots: Int = PullSpinner.BLUE, ring: Int = Ui.c("#E8E3FF"), canPull: () -> Boolean = { true },
                    refresh: (done: () -> Unit) -> Unit): PullRefresh {
            val parent = scroll.parent as android.view.ViewGroup
            val i = parent.indexOfChild(scroll); val lp = scroll.layoutParams
            parent.removeViewAt(i)
            val pr = around(scroll, dots, ring, canPull, refresh)
            parent.addView(pr.host, i, lp)
            return pr
        }
    }
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private var run = 0
    val busy: Boolean get() = spinner.spinning
    /** the refresh itself (also for a page's own "refresh" moments) */
    fun start(refresh: (done: () -> Unit) -> Unit) {
        val my = ++run
        spinner.spin(22f)
        val t0 = android.os.SystemClock.uptimeMillis()
        var ended = false
        val end = {
            if (!ended && my == run) {
                ended = true
                main.postDelayed({ if (my == run) spinner.hide() }, (650 - (android.os.SystemClock.uptimeMillis() - t0)).coerceAtLeast(0))
            }
        }
        main.postDelayed({ if (my == run && spinner.spinning) { ended = true; spinner.hide() } }, 8000)
        try { refresh { main.post { end() } } } catch (e: Exception) { end() }
    }
}

/**
 * Pull-to-refresh on a page that keeps its own layout (it can't be put inside a [PullHost]): the page hands its
 * onInterceptTouchEvent / onTouchEvent to [intercept] / [touch]; the circle sits at the page's top ([topDp]).
 */
class PagePull(page: android.view.ViewGroup, dots: Int = PullSpinner.BLUE, ring: Int = Ui.c("#E8E3FF"), topDp: Float = 4f,
               private val canPull: () -> Boolean, private val refresh: (done: () -> Unit) -> Unit) {
    val spinner = PullSpinner(page.context, dots, ring)
    private val g = PullGesture(page.context)
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private var run = 0
    init {
        page.addView(spinner, android.widget.FrameLayout.LayoutParams(Ui.dpi(42f), Ui.dpi(42f), android.view.Gravity.TOP or android.view.Gravity.CENTER_HORIZONTAL).apply { topMargin = Ui.dpi(topDp) })
        spinner.elevation = Ui.dp(20f)
        g.canPull = { !spinner.spinning && canPull() }
        g.onPull = { d -> spinner.pull(d, 64f) }
        g.onRelease = { d -> if (d >= 64f) start() else spinner.hide() }
    }
    fun intercept(e: android.view.MotionEvent): Boolean = g.intercept(e)
    fun touch(e: android.view.MotionEvent): Boolean = g.touch(e)
    val busy: Boolean get() = spinner.spinning
    /** the refresh: the circle turns until done() (at least 0.65 s, at most 8 s) */
    fun start() {
        val my = ++run
        spinner.spin(22f)
        val t0 = android.os.SystemClock.uptimeMillis()
        var ended = false
        val end = {
            if (!ended && my == run) {
                ended = true
                main.postDelayed({ if (my == run) spinner.hide() }, (650 - (android.os.SystemClock.uptimeMillis() - t0)).coerceAtLeast(0))
            }
        }
        main.postDelayed({ if (my == run && spinner.spinning) { ended = true; spinner.hide() } }, 8000)
        try { refresh { main.post { end() } } } catch (e: Exception) { end() }
    }
}


/**
 * The loading loader everywhere (owner, 8 Dec 2026: "dal de"): the same spinning arc as the Claude-style refresh
 * button — Material 3's arc that grows to 290°, shrinks again and keeps turning (1.332 s) — in place of the old
 * five-dot "long train". Every loader class (TfLoader, WSpinner, DotsSpinner, games TfSpinner) draws through this.
 */
object LoadArc {
    private val FOSI = PathInterpolator(0.4f, 0f, 0.2f, 1f)
    private val box = android.graphics.RectF()
    fun draw(c: Canvas, cx: Float, cy: Float, size: Float, color: Int, p: Paint) {
        if (size <= 0f) return
        val stroke = maxOf(Ui.dp(2f), size * 0.1f)
        val r = size / 2f - stroke / 2f - size * 0.06f
        val t = android.os.SystemClock.uptimeMillis()
        val local = (t % 1332).toFloat()
        val turns = (t % 6660).toFloat() / 1332f
        val base = 286f * local / 1332f
        val endP = 290f * FOSI.getInterpolation((local / 666f).coerceAtMost(1f))
        val startP = if (local < 666f) 0f else 290f * FOSI.getInterpolation((local - 666f) / 666f)
        p.style = Paint.Style.STROKE; p.strokeWidth = stroke; p.strokeCap = Paint.Cap.BUTT
        p.color = color
        box.set(cx - r, cy - r, cx + r, cy + r)
        c.drawArc(box, turns * 216f + startP + base - 90f, (endP - startP).coerceAtLeast(1f), false, p)
    }
}
