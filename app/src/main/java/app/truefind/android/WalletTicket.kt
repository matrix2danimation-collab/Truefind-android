package app.truefind.android


import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.view.Gravity
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.min

/**
 * The wallet's sign at the top right of every page (owner, 29 Dec 2026, his pick F "नंबर और बड़ा +" of six; before it the white
 * ticket of 7 Dec): no box — the TF coin and the coins, "coins" small under them, and beside it a round purple "+". The same
 * wherever a wallet shows: Home, Explore, Live, Open Chat, the call pages; Reconnect's tokens stand in it the same way.
 * [dark]: on the purple stage or a dark room: white words, a glass "+".
 *
 * Sizes are design px × [z]: Home is drawn zoomed (its Zm.z); the other pages pass 1 (plain dp).
 * [coin] = false: a page's own number and word ([words] · [under]) instead of the coins (Reconnect's "2 · tokens left").
 */
@SuppressLint("ViewConstructor")
class WalletTicket(ctx: Context, private val z: Float = 1f, coin: Boolean = true, dark: Boolean = false) : LinearLayout(ctx) {
    /** the upper line: the coin and the coins, or a page's own number */
    val words = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL or Gravity.END }
    /** the coins (each page sets its text) */
    val amount: TextView = T36.t(ctx, "…", 17f * z, if (dark) Color.WHITE else INK, 900).apply { maxLines = 1; fontFeatureSettings = "tnum" }
    /** the small word under them */
    val under: TextView = T36.t(ctx, "coins", 11.5f * z, if (dark) SOFT else One.SUB, 600).apply { maxLines = 1; gravity = Gravity.END }

    init {
        orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        isClickable = true
        clipChildren = false
        val col = LinearLayout(ctx).apply { orientation = VERTICAL; gravity = Gravity.END }
        if (coin) {
            words.addView(ShineCoin(ctx), LayoutParams(px(COIN), px(COIN)).apply { rightMargin = px(5f) })
            words.addView(amount, LayoutParams(-2, -2))
        }
        col.addView(words, LayoutParams(-2, -2))
        col.addView(under, LayoutParams(-2, -2).apply { topMargin = px(1f) })
        addView(col, LayoutParams(-2, -2))
        addView(FrameLayout(ctx).apply {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            background = Tf.circle(if (dark) GLASS else One.PRI)
            addView(SvgView(ctx, Svg.of(PLUS), Color.WHITE), FrameLayout.LayoutParams(px(21f), px(21f), Gravity.CENTER))
        }, LayoutParams(px(PLUS_SIZE), px(PLUS_SIZE)).apply { leftMargin = px(9f) })
    }

    private fun px(v: Float): Int = Math.round(Ui.dp(v * z))

    companion object {
        /** the sign's height (design px) */
        const val H = 40f
        private const val COIN = 18f
        private const val PLUS_SIZE = 36f
        val INK = One.INK
        private val SOFT = Color.argb(222, 255, 255, 255)
        private val GLASS = Color.argb(56, 255, 255, 255)
        private const val PLUS = """<svg viewBox="0 0 24 24"><path d="M12 5.5v13M5.5 12h13" fill="none" stroke="currentColor" stroke-width="3" stroke-linecap="round"/></svg>"""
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
    private val go = Runnable { if (canRun()) { if (!Heat.rest && getGlobalVisibleRect(seen)) anim.start() else next(REST_MS) } }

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
