package app.truefind.android

import androidx.core.graphics.withSave

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import app.truefind.android.games.GamesHub
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

/** Reveal the Games page, then dock its own card from the touch location. */
@SuppressLint("ViewConstructor")
class GamesIntro(
    ctx: Context,
    private val open: () -> Unit,
    private val hub: () -> GamesHub?,
    private val ended: (GamesIntro) -> Unit,
) : View(ctx) {

    companion object {
        const val TOTAL = 720f
        private const val WHITE_MS = 145f
        private const val OPEN_AT = 160f
        private const val LAND_AT = 640f
        private const val CARDS_AT = 415f
        private const val TOUCH_UNTIL = 580f
        /** animations switched off on the phone (Developer options / Remove animations) */
        fun animationsOff(): Boolean = try {
            if (android.os.Build.VERSION.SDK_INT >= 26) !ValueAnimator.areAnimatorsEnabled() else false
        } catch (e: Throwable) { false }
    }

    /** the white has reached the clock's strip (the clock and icons turn dark then) */
    var onStrip: (() -> Unit)? = null

    private val decel = PathInterpolator(0f, 0f, 0.2f, 1f)
    private val emph = PathInterpolator(0.2f, 0f, 0f, 1f)
    private fun seg(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)

    private var t = 0f
    private var fx = 0f; private var fy = 0f          // the button's centre (this view's px = the window's)
    private var anim: ValueAnimator? = null
    private var opened = false
    private var cardsGone = false
    private var finished = false
    private var stripDone = false
    private var filming = false
    // the page's own part of the window (under the clock's strip, above the phone's buttons): the pad's middle is in it
    private var aL = 0f; private var aT = 0f; private var aW = 0f; private var aH = 0f
    // the middle of the clock's strip
    private var sX = 0f; private var sY = 0f

    // theme 36 (1 Dec 2026): the circle is the Games page's own ice blue, so it runs on into the page without a flash
    private val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    init {
        isClickable = true
        isHapticFeedbackEnabled = false
        contentDescription = "Opening Games"
    }

    /** the page's part of the window (px): the pad stands in its middle and is sized by its width, as before */
    fun area(left: Float, top: Float, w: Float, h: Float) { aL = left; aT = top; aW = w; aH = h }
    /** the middle of the clock's strip (px): the clock turns dark when the white reaches it */
    fun strip(x: Float, y: Float) { sX = x; sY = y }

    /** starts the opening from the button's centre ([x], [y] in the window's px) */
    fun start(x: Float, y: Float) {
        fx = x; fy = y
        anim = ValueAnimator.ofFloat(0f, TOTAL).apply {
            duration = TOTAL.toLong()
            interpolator = LinearInterpolator()
            addUpdateListener { step(it.animatedValue as Float) }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) { step(TOTAL); finish() }
            })
            start()
        }
    }

    /** test pictures / test film only: the opening is moved by [filmTo] (the game cards too), from the button at [x], [y] */
    fun film(x: Float, y: Float) { fx = x; fy = y; filming = true; t = -1f }
    /** test pictures / test film only: the opening at [at] ms (every step on the way taken, so Games is open from 160 ms) */
    fun filmTo(at: Float) {
        var tt = maxOf(t, 0f) + 16f
        while (tt < at) { step(tt); tt += 16f }
        step(at)
    }

    /** Back while it runs: straight to the end (Games open, everything in place) */
    fun skip() {
        if (finished) return
        anim?.end()
    }

    val running: Boolean get() = !finished

    /** the white circle's radius at [at] ms (0 before the view is laid out) */
    private fun radius(at: Float): Float {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || at <= 0f) return 0f
        val far = maxOf(hypot(fx, fy), hypot(w - fx, fy), hypot(fx, h - fy), hypot(w - fx, h - fy)) + 4f
        return far * decel.getInterpolation(seg(at, 0f, WHITE_MS))
    }

    private fun step(now: Float) {
        if (finished) return
        t = now
        if (!stripDone && width > 0 && radius(t) >= hypot(sX - fx, sY - fy)) { stripDone = true; onStrip?.invoke() }
        if (!opened && t >= OPEN_AT) {
            opened = true
            open()
            hub()?.introPrepare()
        }
        val h = if (opened) hub() else null
        if (h != null) {
            h.dockFrom(fy, emph.getInterpolation(seg(t, OPEN_AT, LAND_AT)))
            if (!cardsGone && t >= CARDS_AT) { cardsGone = true; h.introCards(filming) }
            if (filming && cardsGone) h.introCardsAt(t - CARDS_AT)
        }
        invalidate()
    }

    private fun finish() {
        if (finished) return
        finished = true
        if (!opened) { opened = true; open() }
        if (!stripDone) { stripDone = true; onStrip?.invoke() }
        hub()?.let { it.dockFrom(fy, 1f); if (!cardsGone) it.introReset() }
        ended(this)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean = t < TOUCH_UNTIL && !finished

    private val padShadow = RadialGradient(0f, 0f, 1f, intArrayOf(Color.argb(140, 13, 25, 57), Color.argb(64, 13, 25, 57), Color.argb(0, 13, 25, 57)), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
    override fun onDraw(c: Canvas) {
        val opacity = 1f - decel.getInterpolation(seg(t, OPEN_AT, 310f))
        if (opacity <= 0f) return
        white.alpha = (255 * opacity).toInt()
        c.drawCircle(fx, fy, radius(t), white)
    }
}
