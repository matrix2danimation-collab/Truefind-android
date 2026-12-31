package app.truefind.android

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
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import androidx.core.graphics.PathParser

/**
 * Open Chat's look (owner, 29 Dec 2026, his pick C "तैरती बातें"): open faces at both sides, each text in a bubble with a tail and
 * its person's colour; a new text pops in (first the face, then the bubble). Behind it small voice bars and a few outlined
 * "TF"; a dotted line runs from a face to its own bubble ([OwnLine]).
 *
 * Once they are there, faces and bubbles stand quite still (owner, 30 Dec 2026: "ये avatar move नहीं होने चाहिए, हिल रहे हैं"): the soft
 * floating of 29 Dec is gone. Only the typing dots move ([TypingDots]).
 */
object ChatFloat {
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
 * The dotted line of one text (owner, 31 Dec 2026: "प्रोफाइल को उसको कनेक्ट करने की बजाय वो लाइन खुद के मैसेज को कनेक्ट करे"): from a
 * person's face, in a small bow, to the foot of that person's own bubble. Never from one face to another one's.
 *
 * It is the row's own background, so it moves with its text (a swipe, a scroll) and a quiet page draws nothing.
 */
class OwnLine(
    /** the line's start (x, y) and end (x, y) in the row; false: no line now */
    private val ends: (FloatArray) -> Boolean,
    /** 0 … 1: how far it has run */
    private val run: () -> Float,
) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeWidth = Ui.dp(2.8f) }
    private val pts = FloatArray(2 * 120)
    private val e = FloatArray(4)
    var tint: Int get() = p.color; set(v) { p.color = v; invalidateSelf() }
    override fun draw(c: Canvas) {
        val far = run()
        if (far < 1f) invalidateSelf()
        if (far <= 0f || !ends(e)) return
        val dx = e[2] - e[0]; val low = maxOf(e[1], e[3]) + Ui.dp(17f)
        val x1 = e[0] + dx * .12f; val x2 = e[2] - dx * .06f
        val gap = Ui.dp(8f); var t = 0f; var n = 0
        while (t <= far && n < pts.size - 1) {
            val u = 1f - t
            pts[n++] = u * u * u * e[0] + 3 * u * u * t * x1 + 3 * u * t * t * x2 + t * t * t * e[2]
            pts[n++] = u * u * u * e[1] + 3 * u * u * t * low + 3 * u * t * t * low + t * t * t * e[3]
            val sx = 3 * u * u * (x1 - e[0]) + 6 * u * t * (x2 - x1) + 3 * t * t * (e[2] - x2)
            val sy = 3 * u * u * (low - e[1]) + 3 * t * t * (e[3] - low)
            t += gap / maxOf(Ui.dp(20f), kotlin.math.hypot(sx, sy))
        }
        c.drawPoints(pts, 0, n, p)
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    companion object {
        const val MS = 420f
        fun ease(x: Float): Float = (1f - x).let { 1f - it * it * it }
    }
}

/** three dots that rise one after another: somebody is typing (they move only while they are on the screen) */
@SuppressLint("ViewConstructor")
class TypingDots(ctx: Context, tint: Int) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tint }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(Ui.dpi(38f), Ui.dpi(20f))
    override fun onDraw(c: Canvas) {
        val still = Lite.reducedMotion; val at = (android.os.SystemClock.uptimeMillis() % 1200L) / 1200f
        for (i in 0 until 3) {
            val k = ((at - i * .15f + 1f) % 1f) / .45f
            val up = if (still || k >= 1f) 0f else kotlin.math.sin(k * Math.PI).toFloat()
            p.alpha = 150 + (105 * up).toInt()
            c.drawCircle(Ui.dp(5f + i * 14f), height / 2f + Ui.dp(1.5f) - Ui.dp(4.5f) * up, Ui.dp(4.2f), p)
        }
        if (!still && isShown) postInvalidateOnAnimation()
    }
    override fun onVisibilityAggregated(isVisible: Boolean) { super.onVisibilityAggregated(isVisible); if (isVisible) invalidate() }
}

/** what hangs behind the texts from the start: three outlined "TF" and two small voice bars that move (the dotted lines come only with the texts: [OwnLine]) */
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
