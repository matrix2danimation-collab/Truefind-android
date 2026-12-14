package app.truefind.android

import androidx.core.graphics.createBitmap
import androidx.core.graphics.toColorInt

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.min

/**
 * The wallet "ticket" (owner, 7 Dec 2026: design 7 of the eight wallet designs — "premium, and the same wallet wherever
 * it shows: Home, Explore, Live, Expert Talk, Reconnect; the True Find coin must show with it"). A small white ticket,
 * like the profile cards: the TF coin picture and the coins on its left, a dashed tear line with a half-round cut above
 * and below it, and a purple "+" on its stub. The cuts are real holes, so the page under it (light or purple) shows
 * through them. A soft light crosses the coin every few seconds, like a reflection ([ShineCoin]).
 *
 * Sizes are design px × [z]: Home is drawn zoomed (its Zm.z); the other pages pass 1 (plain dp).
 * [coin] = false: a ticket with a page's own words in [words] instead of the coin and the coins (Reconnect's "2 token left").
 */
@SuppressLint("ViewConstructor")
class WalletTicket(ctx: Context, private val z: Float = 1f, coin: Boolean = true) : LinearLayout(ctx) {
    /** the ticket's left part: the coin and the coins, or a page's own words */
    val words = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    /** the coins (each page sets its text) */
    val amount: TextView = T36.t(ctx, "…", 15f * z, INK, 900).apply { maxLines = 1 }

    init {
        orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        background = Paper(z)
        isClickable = true
        if (coin) {
            words.addView(ShineCoin(ctx), LayoutParams(px(COIN), px(COIN)).apply { leftMargin = px(6f) })
            words.addView(amount, LayoutParams(-2, -2).apply { leftMargin = px(7f); rightMargin = px(9f) })
        } else words.setPadding(px(12f), 0, px(10f), 0)
        addView(words, LayoutParams(-2, -1))
        // the stub after the tear line: the purple "+"
        addView(FrameLayout(ctx).apply {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            addView(SvgView(ctx, Svg.of(PLUS), PLUS_COLOR), FrameLayout.LayoutParams(px(15f), px(15f), Gravity.CENTER))
        }, LayoutParams(px(STUB), -1))
    }

    private fun px(v: Float): Int = Math.round(Ui.dp(v * z))

    /**
     * The ticket's paper: white, a thin lavender edge that follows the cuts, the dashed tear line, and a soft purple
     * shadow under it (drawn outside the ticket: a parent that should show it lets its children spill — clipChildren
     * off, and clipToPadding off when the ticket sits at the edge of its padding).
     */
    private class Paper(private val z: Float) : Drawable() {
        private val shape = Path()
        private val edge = Path()
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = EDGE }
        private val dash = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = DASH; strokeCap = Paint.Cap.ROUND }
        // the soft purple shadow, made once per size: the ticket's own shape (with its cuts) blurred, so it goes round
        // the half-round cuts too instead of running straight under them (owner, 7 Dec 2026: "ticket wali line, golakar")
        private var shadowPic: Bitmap? = null
        private var shadowAt = 0f
        private val shadowDraw = Paint(Paint.FILTER_BITMAP_FLAG)
        private var tearX = 0f

        override fun onBoundsChange(b: Rect) {
            super.onBoundsChange(b)
            val u = Ui.dp(z)
            val l = b.left.toFloat(); val t = b.top.toFloat(); val r = b.right.toFloat(); val bt = b.bottom.toFloat()
            tearX = r - STUB * u
            // the ticket with its two cuts (real holes), and the edge just inside it, round the cuts too
            val card = Path().apply { addRoundRect(RectF(l, t, r, bt), RADIUS * u, RADIUS * u, Path.Direction.CW) }
            val holes = Path().apply { addCircle(tearX, t, CUT * u, Path.Direction.CW); addCircle(tearX, bt, CUT * u, Path.Direction.CW) }
            shape.reset(); shape.op(card, holes, Path.Op.DIFFERENCE)
            val e = EDGE_W * u / 2f
            val inner = Path().apply { addRoundRect(RectF(l + e, t + e, r - e, bt - e), RADIUS * u - e, RADIUS * u - e, Path.Direction.CW) }
            val holes2 = Path().apply { addCircle(tearX, t, CUT * u + e, Path.Direction.CW); addCircle(tearX, bt, CUT * u + e, Path.Direction.CW) }
            edge.reset(); edge.op(inner, holes2, Path.Op.DIFFERENCE)
            line.strokeWidth = EDGE_W * u
            dash.strokeWidth = 1.4f * u
            dash.pathEffect = DashPathEffect(floatArrayOf(3f * u, 3f * u), 0f)
            makeShadow(b, u)
        }

        private fun makeShadow(b: Rect, u: Float) {
            shadowPic?.recycle(); shadowPic = null
            val pad = SHADOW_BLUR * 2f * u
            val w = Math.ceil(b.width() + pad * 2.0).toInt(); val h = Math.ceil(b.height() + pad * 2.0).toInt()
            if (w <= 0 || h <= 0) return
            val bmp = createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = SHADOW
                maskFilter = BlurMaskFilter(SHADOW_BLUR * u, BlurMaskFilter.Blur.NORMAL)
            }
            val sc = Canvas(bmp)
            sc.translate(pad - b.left, pad - b.top + SHADOW_Y * u)
            sc.drawPath(shape, p)   // a software canvas, so the blur works on every phone
            shadowPic = bmp; shadowAt = pad
        }

        override fun draw(c: Canvas) {
            val b = bounds
            if (b.width() <= 0 || b.height() <= 0) return
            val u = Ui.dp(z)
            // the shadow follows the ticket's shape, cuts included, so each cut reads as a round bite out of the ticket
            shadowPic?.let { c.drawBitmap(it, b.left - shadowAt, b.top - shadowAt, shadowDraw) }
            c.drawPath(shape, fill)
            c.drawPath(edge, line)
            c.drawLine(tearX, b.top + 9f * u, tearX, b.bottom - 9f * u, dash)
        }

        override fun setAlpha(alpha: Int) { fill.alpha = alpha; shadowDraw.alpha = alpha }
        override fun setColorFilter(cf: ColorFilter?) { fill.colorFilter = cf }
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    companion object {
        /** the ticket's height (design px) */
        const val H = 36f
        private const val COIN = 24f
        private const val STUB = 34f      // the part after the tear line
        private const val RADIUS = 12f
        private const val CUT = 5f        // the half-round cuts
        private const val EDGE_W = 1.3f
        private const val SHADOW_Y = 3f    // the shadow sits this far below the ticket …
        private const val SHADOW_BLUR = 3.5f   // … this soft (the old CSS shadow 0 3 6)
        private val SHADOW = Color.argb(51, 108, 60, 233)
        /** the coins' dark purple (the palette's dark purple) */
        val INK = "#2D1657".toColorInt()
        private val EDGE = "#D2C4FA".toColorInt()
        private val DASH = "#C3B3F5".toColorInt()
        private val PLUS_COLOR = "#6C3CE9".toColorInt()
        private const val PLUS = """<svg viewBox="0 0 24 24"><path d="M12 5.5v13M5.5 12h13" fill="none" stroke="currentColor" stroke-width="3.4" stroke-linecap="round"/></svg>"""
    }
}

/**
 * The TF coin picture with a soft light that crosses it every few seconds, like a reflection on the coin
 * (owner, 7 Dec 2026: "shining … coin par reflection ki tarah"). The light lies only on the coin itself (never on the
 * clear corners of its picture): a broad soft band and a thin bright line behind it, leaning. It asks for new frames
 * only while the light is crossing (under a second), only while the coin can be seen, and not at all when the phone
 * has animations turned off.
 */
class ShineCoin @JvmOverloads constructor(ctx: Context, private val asset: String = "home/tf_coin_sm.png") : View(ctx) {
    private val pic = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val light = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP) }
    private val box = RectF()
    private val seen = Rect()
    private var t = -1f   // 0..1 while the light crosses; -1 = at rest
    private var live = false   // on the screen's view tree (between attach and detach)
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = CROSS_MS; interpolator = EASE
        addUpdateListener { t = it.animatedValue as Float; invalidate() }
        addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) { t = -1f; invalidate(); next(REST_MS) }
        })
    }
    private val go = Runnable { if (canRun()) { if (getGlobalVisibleRect(seen)) anim.start() else next(REST_MS) } }

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    private fun canRun(): Boolean = live && isAttachedToWindow && isShown && windowVisibility == VISIBLE && !Lite.reducedMotion
    private fun next(ms: Long) { removeCallbacks(go); if (canRun()) postDelayed(go, ms) }
    private fun sync() {
        if (canRun()) { if (!anim.isStarted) next(FIRST_MS) }
        else { removeCallbacks(go); if (anim.isStarted) anim.cancel() }
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); live = true; post { sync() } }
    override fun onDetachedFromWindow() { live = false; removeCallbacks(go); if (anim.isStarted) anim.cancel(); super.onDetachedFromWindow() }
    override fun onVisibilityChanged(changedView: View, visibility: Int) { super.onVisibilityChanged(changedView, visibility); sync() }
    override fun onWindowVisibilityChanged(visibility: Int) { super.onWindowVisibilityChanged(visibility); sync() }

    private val lightGradient = app.truefind.android.GradientBrush(LinearGradient(0f, 0f, 1f, 0f, intArrayOf(0x00FFFFFF, 0xF2FFFFFF.toInt(), 0x00FFFFFF, 0x9EFFFFFF.toInt(), 0x00FFFFFF), floatArrayOf(0f, .16f, .34f, .66f, 1f), Shader.TileMode.CLAMP))
    override fun onDraw(c: Canvas) {
        val b = Tf.pic(context, asset) ?: return
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val k = min(w / b.width, h / b.height)
        val bw = b.width * k; val bh = b.height * k
        box.set((w - bw) / 2f, (h - bh) / 2f, (w + bw) / 2f, (h + bh) / 2f)
        if (t < 0f) { c.drawBitmap(b, null, box, pic); return }
        // the coin, then the light kept to the coin's own shape (SRC_ATOP inside a layer the coin's size)
        val layer = c.saveLayer(0f, 0f, w, h, null)
        c.drawBitmap(b, null, box, pic)
        val band = w * .62f
        val x = -band + (w + h * LEAN + band) * t   // from just off the coin's left to just off its right
        light.shader = lightGradient.line(x, 0f, x + band, 0f)


        c.withSavedCanvas {
            c.skew(-LEAN, 0f)   // the light leans: its foot trails its head
            c.drawRect(x, 0f, x + band, h, light)
        }
        c.restoreToCount(layer)
    }

    private companion object {
        const val CROSS_MS = 950L    // the light takes this long to cross the coin …
        const val REST_MS = 2600L    // … then the coin rests this long
        const val FIRST_MS = 900L    // the first light, a moment after the coin shows
        const val LEAN = .5f
        val EASE = PathInterpolator(.42f, 0f, .58f, 1f)
    }
}
