package app.truefind.android

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import androidx.core.graphics.PathParser
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.cos
import kotlin.math.sin

/**
 * Open Chat's floating look (owner, 29 Dec 2026, his pick C "तैरती बातें" and its film): open faces at both sides, each text in a
 * bubble with a tail and its person's colour, everything hanging in the air and moving a little; a new text pops in (first
 * the face, then the bubble). Behind it small voice bars and a few outlined "TF"; a dotted line runs from one person's face to
 * the next one's ([ChatLinks]).
 *
 * Smooth: one clock moves only the places of what is on the screen (nothing is painted again), and it rests while the
 * list is scrolled, the page is away or the phone's animations are off.
 */
class ChatFloat(private val rv: RecyclerView, private val back: View) {
    /** a row that floats: [face] and [bubble] drift apart from each other */
    interface Floats { val face: View; val bubble: View; val seed: Int }
    private var on = false
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 60_000L; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
        addUpdateListener { if (FrameGate.on(rv)) step((it.animatedValue as Float) * 60f) }
    }
    init {
        rv.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = sync()
            override fun onViewDetachedFromWindow(v: View) { anim.cancel() }
        })
    }
    fun run(v: Boolean) { on = v; sync() }
    private fun sync() { if (on && rv.isAttachedToWindow && !Lite.reducedMotion) { if (!anim.isStarted) anim.start() } else anim.cancel() }

    // (every wave ends where it began after the 60 s, so the start over is not seen)
    private fun step(t: Float) {
        if (!rv.isShown || rv.windowVisibility != View.VISIBLE || ScrollCalm.busy || SpeedCheck.still || Heat.rest || rv.scrollState != RecyclerView.SCROLL_STATE_IDLE) return
        val a = (t * W1).toDouble(); val b = (t * W2).toDouble()
        for (i in 0 until rv.childCount) {
            val h = rv.getChildViewHolder(rv.getChildAt(i)) as? Floats ?: continue
            val s = h.seed
            h.face.translationX = Ui.dp((sin(a + s * 1.7) * 2.6).toFloat()); h.face.translationY = Ui.dp((cos(b + s * 2.1) * 3.4).toFloat())
            h.bubble.translationX = Ui.dp((sin(a + s * 1.7) * 1.7).toFloat()); h.bubble.translationY = Ui.dp((cos(b + s * 2.1) * 2.5).toFloat())
        }
        back.translationY = Ui.dp((sin(t * W3.toDouble()) * 5).toFloat())
    }

    companion object {
        private const val W1 = (2 * Math.PI * 8 / 60).toFloat()
        private const val W2 = (2 * Math.PI * 9 / 60).toFloat()
        private const val W3 = (2 * Math.PI * 6 / 60).toFloat()
        /** the face pops up, then its bubble grows out of the tail; [wait] ms first */
        fun enter(face: View, bubble: View, left: Boolean, wait: Long) {
            if (Lite.reducedMotion) return
            fun pop(v: View, at: Long, ms: Long) {
                v.animate().cancel()
                v.scaleX = 0f; v.scaleY = 0f; v.alpha = 0f
                v.animate().scaleX(1f).scaleY(1f).alpha(1f).setStartDelay(at).setDuration(ms).setInterpolator(OvershootInterpolator(1.5f)).start()
            }
            pop(face, wait, 420)
            bubble.pivotX = if (left) 0f else bubble.width.toFloat(); bubble.pivotY = Ui.dp(26f)
            // (not laid out yet: its width is known a moment later)
            if (bubble.width == 0) bubble.post { bubble.pivotX = if (left) 0f else bubble.width.toFloat() }
            pop(bubble, wait + 220, 380)
        }
        /** a row used again for another text stands still and whole */
        fun rest(face: View, bubble: View) {
            for (v in arrayOf(face, bubble)) { v.animate().cancel(); v.scaleX = 1f; v.scaleY = 1f; v.alpha = 1f }
        }
    }
}

/** a text's bubble: a round box with a small tail at the side of its face ([left]); the tail stands in the view's own [TAIL] of room */
class TalkBubble(private val left: Boolean) : Drawable() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = Ui.dp(1.5f); strokeJoin = Paint.Join.ROUND }
    private val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(14, 50, 35, 120) }
    private val path = Path()
    private var edged = true
    fun colors(bg: Int, edge: Int) { fill.color = bg; line.color = edge; edged = edge != 0; invalidateSelf() }
    override fun onBoundsChange(b: android.graphics.Rect) {
        val e = Ui.dp(1f); val t = Ui.dp(TAIL); val r = Ui.dp(19f)
        val l = b.left + (if (left) t else e); val rr = b.right - (if (left) e else t); val top = b.top + e; val bt = b.bottom - Ui.dp(3f)
        path.reset()
        val box = Path().apply { addRoundRect(RectF(l, top, rr, bt), r, r, Path.Direction.CW) }
        val y = top + Ui.dp(15f); val x = if (left) l else rr; val s = if (left) -1f else 1f
        val tail = Path().apply {
            moveTo(x - s * Ui.dp(4f), y)
            cubicTo(x + s * Ui.dp(2f), y + Ui.dp(7f), x + s * Ui.dp(6f), y + Ui.dp(11f), x + s * Ui.dp(TAIL - 1f), y + Ui.dp(13f))
            cubicTo(x + s * Ui.dp(6f), y + Ui.dp(15f), x + s * Ui.dp(2f), y + Ui.dp(14.5f), x - s * Ui.dp(4f), y + Ui.dp(13f))
            close()
        }
        path.op(box, tail, Path.Op.UNION)
    }
    override fun draw(c: Canvas) {
        // (a soft shadow of two pale copies: no blur, so a scroll costs nothing)
        c.save(); c.translate(0f, Ui.dp(1.2f)); c.drawPath(path, shadow); c.translate(0f, Ui.dp(1.4f)); c.drawPath(path, shadow); c.restore()
        c.drawPath(path, fill)
        if (edged) c.drawPath(path, line)
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    companion object { const val TAIL = 13f }
}

/**
 * The dotted lines of the talk (owner, 29 Dec 2026, 19:17): none on an empty page and none for the first person alone. When
 * somebody else answers, a line runs from the last face down to the new one, and then that face pops up; so the line grows on
 * with the talk, and it moves up together with the texts. The same person twice: no line between.
 *
 * It belongs to the list's own drawing (under the rows): a scroll costs a few dots, a quiet page nothing.
 */
class ChatLinks : RecyclerView.ItemDecoration() {
    /** a row of the talk, as the line sees it */
    interface Knot {
        /** the face's middle from the list's left edge, its top and the foot of its name from the row's top */
        val faceX: Float; val faceTop: Float; val faceFoot: Float
        val tint: Int
        /** does a line come to this row from the one before / go on to the next one? where that other face hangs (x), or −1 */
        fun before(): Float; fun after(): Float
        /** 0 … 1: how far the line to this row has run */
        fun run(now: Long): Float
        fun nextTint(): Int; fun nextRun(now: Long): Float
    }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeWidth = Ui.dp(2.8f) }
    private val pts = FloatArray(2 * 120)
    override fun onDraw(c: Canvas, rv: RecyclerView, state: RecyclerView.State) {
        val now = android.os.SystemClock.uptimeMillis(); var moving = false
        for (i in 0 until rv.childCount) {
            val v = rv.getChildAt(i); val k = rv.getChildViewHolder(v) as? Knot ?: continue
            val from = k.before()
            if (from >= 0f) {
                val run = k.run(now); if (run < 1f) moving = true
                // the face before: the row over this one, or (when it is off the screen) a little over this row
                val up = if (i > 0) rv.getChildAt(i - 1) else null
                val foot = (up?.let { rv.getChildViewHolder(it) } as? Knot)?.let { up.top + it.faceFoot } ?: (v.top - Ui.dp(3f))
                line(c, from, foot, k.faceX, v.top + k.faceTop, run, k.tint)
            }
            // the last row on the screen: its line goes on to the one under the edge
            if (i == rv.childCount - 1) { val to = k.after(); if (to >= 0f) line(c, k.faceX, v.top + k.faceFoot, to, v.bottom + Ui.dp(27f), k.nextRun(now), k.nextTint()) }
        }
        if (moving) rv.postInvalidateOnAnimation()
    }
    /** small dots, evenly set, along a soft S from one face to the next, as far as it has [run] */
    private fun line(c: Canvas, x0: Float, y0: Float, x3: Float, y3: Float, run: Float, tint: Int) {
        if (run <= 0f) return
        val dx = x3 - x0; val sag = Ui.dp(15f)
        val x1 = x0 + dx * .22f; val y1 = y0 + sag; val x2 = x3 - dx * .30f; val y2 = y3 - sag
        val gap = Ui.dp(8f); var t = 0f; var n = 0
        while (t <= run && n < pts.size - 1) {
            val u = 1f - t
            pts[n++] = u * u * u * x0 + 3 * u * u * t * x1 + 3 * u * t * t * x2 + t * t * t * x3
            pts[n++] = u * u * u * y0 + 3 * u * u * t * y1 + 3 * u * t * t * y2 + t * t * t * y3
            val sx = 3 * u * u * (x1 - x0) + 6 * u * t * (x2 - x1) + 3 * t * t * (x3 - x2)
            val sy = 3 * u * u * (y1 - y0) + 6 * u * t * (y2 - y1) + 3 * t * t * (y3 - y2)
            t += gap / maxOf(Ui.dp(20f), kotlin.math.hypot(sx, sy))
        }
        p.color = tint
        c.drawPoints(pts, 0, n, p)
    }
    companion object {
        const val MS = 460f
        fun ease(x: Float): Float = (1f - x).let { 1f - it * it * it }
    }
}

/** what hangs behind the texts from the start: three outlined "TF" and two small voice bars that move (the dotted lines come only with the talk: [ChatLinks]) */
@SuppressLint("ViewConstructor")
class ChatSky(ctx: Context) : FrameLayout(ctx) {
    private var pic: Bitmap? = null
    private val p = Paint(Paint.FILTER_BITMAP_FLAG)
    private val a = TalkWave(ctx, BARS, Ui.c("#CFC2FF"), 3f, 4f)
    private val b = TalkWave(ctx, BARS, Ui.c("#FFC9A0"), 3f, 4f)
    init {
        setWillNotDraw(false); clipChildren = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        addView(a, LayoutParams(-2, -2)); addView(b, LayoutParams(-2, -2))
    }
    fun move(on: Boolean) { a.on = on; b.on = on }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, bt: Int) {
        val w = r - l; val h = bt - t
        fun put(v: View, x: Float, y: Float) { val px = (w * x).toInt(); val py = (h * y).toInt(); v.layout(px, py, px + v.measuredWidth, py + v.measuredHeight) }
        put(a, .84f, .035f); put(b, .03f, .585f)
    }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        // (the keyboard only makes it shorter: the picture for the whole height stays)
        val have = pic
        if (w <= 0 || h <= 0 || (have != null && have.width == w && have.height >= h)) return
        Api.async({ try { paint(w, h) } catch (e: Throwable) { null } }) { x -> if (x != null) { pic = x; invalidate() } }
    }
    private fun paint(w: Int, h: Int): Bitmap {
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(out)
        val k = w / 410f; val v = h / 700f
        val tf = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f * k; typeface = HD.fredoka(context); textSkewX = -.2f }
        for ((x, y, s, col) in listOf(Mark(300f, 330f, 22f, "#FB7185"), Mark(26f, 215f, 20f, "#22C55E"), Mark(186f, 628f, 20f, "#F59E0B"))) { tf.textSize = s * k; tf.color = Ui.c(col); c.drawText("TF", x * k, y * v, tf) }
        return out
    }
    private data class Mark(val x: Float, val y: Float, val s: Float, val col: String)
    override fun onDraw(c: Canvas) { pic?.let { c.drawBitmap(it, 0f, 0f, p) } }
    private companion object { val BARS = floatArrayOf(8f, 16f, 26f, 14f, 20f, 9f) }
}
