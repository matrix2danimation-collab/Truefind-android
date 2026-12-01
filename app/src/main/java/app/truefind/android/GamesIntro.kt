package app.truefind.android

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

/**
 * The round Games button's opening (owner, 1 Dec — "D Premium", the last preview he approved):
 *
 *  0–480 ms     a white circle grows out of the button over the page until the screen is white (the circle of his
 *               recording: 440–480 ms, cubic-bezier(0, 0, .2, 1)); the white game pad comes out of the button and flies on
 *               a soft curve to the middle, growing (0–560 ms); a soft lavender light comes up behind it.
 *  480 ms       Games opens under the white (no page move: the white covers it).
 *  520–780 ms   "Games" in big bold letters comes up under the pad; a light runs over it once (750–1250 ms).
 *  680–1420 ms  the pad vibrates twice (like a pad rumbling in the hand) while its four buttons light up one by one:
 *               green, yellow, red, white.
 *  1450–1950 ms the pad flies on a curve into the Games page's Top Games card and lands exactly on the card's own pad
 *               (the same white pad); the white fades away (1500–1850 ms) and the card grows in around the pad (1550–1950 ms).
 *  1950–2400 ms the landing has weight (owner, 1 Dec: option "C", in place of the sparkles): the pad stretches a little as it
 *               comes down, squashes on touching down and springs back; the whole card dips under it and springs back; a
 *               soft shadow spreads under the pad and fades. No sparkles, no shine.
 *  2080 ms      the game cards come up from the bottom one by one (GamesHub.introCards).
 *  2350 ms      the card's own pad takes over from the flying one (the same picture, in the same place).
 *  2600 ms      the opening is gone; the page is the normal Games page.
 *
 * The whole opening is drawn by this one view on top of the app (nothing is made per frame but a few gradients).
 * Phones with animations switched off open Games straight away. Back while it runs ends it at once.
 */
@SuppressLint("ViewConstructor")
class GamesIntro(
    ctx: Context,
    private val open: () -> Unit,
    private val hub: () -> GamesHub?,
    private val ended: (GamesIntro) -> Unit,
) : View(ctx) {

    companion object {
        const val TOTAL = 2600f
        private const val OPEN_AT = 480f
        private const val FLY_AT = 1450f
        private const val LAND_AT = 1950f
        private const val SWAP_AT = 2350f   // the squash has settled and the soft shadow is gone by then
        private const val SETTLE_AT = 2400f  // the card's dip is over
        private const val CARDS_AT = 2080f
        private const val TOUCH_UNTIL = 1850f
        /** animations switched off on the phone (Developer options / Remove animations) */
        fun animationsOff(): Boolean = try {
            if (android.os.Build.VERSION.SDK_INT >= 26) !ValueAnimator.areAnimatorsEnabled() else false
        } catch (e: Throwable) { false }
    }

    private val decel = PathInterpolator(0f, 0f, 0.2f, 1f)
    private val emph = PathInterpolator(0.2f, 0f, 0f, 1f)
    private val eo = PathInterpolator(0f, 0f, 0.58f, 1f)
    private val io = PathInterpolator(0.42f, 0f, 0.58f, 1f)
    private fun seg(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
    private fun lerp(a: Float, b: Float, u: Float) = a + (b - a) * u
    private fun hump(u: Float) = if (u > 0f && u < 1f) sin(PI * u).toFloat() else 0f

    private val pad = Svg.of(GamePad.SVG)
    private var t = 0f
    private var fx = 0f; private var fy = 0f          // the button's centre (this view's px)
    private var anim: ValueAnimator? = null
    private var opened = false
    private var cardsGone = false
    private var swapped = false
    private var finished = false
    private val tgt = FloatArray(4)
    private var hasTarget = false
    private val here = IntArray(2)

    private val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val glowP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lightP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textP = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Ui.bold; textAlign = Paint.Align.CENTER; isFakeBoldText = true }
    private val shadowP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shine = Matrix()
    private var shineShader: LinearGradient? = null
    private var shineW = 0f
    init {
        isClickable = true
        isHapticFeedbackEnabled = false
        contentDescription = "Opening Games"
    }

    /** starts the opening from the button's centre ([x], [y] in this view's own px) */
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

    /** test pictures only: the opening stopped at [at] ms (every step on the way taken, so Games is open from 480 ms) */
    fun seekTo(x: Float, y: Float, at: Float) {
        fx = x; fy = y
        var tt = 0f
        while (tt < at) { step(tt); tt += 16f }
        step(at)
    }

    /** Back while it runs: straight to the end (Games open, everything in place) */
    fun skip() {
        if (finished) return
        anim?.end()
    }

    val running: Boolean get() = !finished

    private fun step(now: Float) {
        if (finished) return
        t = now
        if (!opened && t >= OPEN_AT) {
            opened = true
            open()
            hub()?.introPrepare()
        }
        val h = if (opened) hub() else null
        if (h != null) {
            if (t >= FLY_AT && h.introTarget(tgt)) {
                getLocationInWindow(here)
                tgt[0] -= here[0]; tgt[1] -= here[1]
                hasTarget = true
            }
            if (t >= 1550f) h.introCard(emph.getInterpolation(seg(t, 1550f, 1950f)))
            // the card dips under the landing pad and springs back
            if (t >= LAND_AT) h.introDip(dipPx(t))
            if (!cardsGone && t >= CARDS_AT) { cardsGone = true; h.introCards() }
            if (!swapped && t >= SWAP_AT) { swapped = true; h.introPadShow() }
        }
        invalidate()
    }

    /** how far the card is pushed down by the landing pad (px): down quickly, back up with a small spring, still by 2400 ms */
    private fun dipPx(at: Float): Float {
        if (at < LAND_AT || width <= 0) return 0f
        val u = seg(at, LAND_AT, SETTLE_AT)
        if (u >= 1f) return 0f
        return 14f * (width / 540f) * exp(-6f * u) * sin(3f * PI.toFloat() * u)
    }

    private fun finish() {
        if (finished) return
        finished = true
        if (!opened) { opened = true; open() }
        hub()?.let { if (!cardsGone) { it.introReset() } else { it.introDip(0f); if (!swapped) it.introPadShow() } }
        ended(this)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean = t < TOUCH_UNTIL && !finished

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val hgt = height.toFloat()
        if (w <= 0f) return
        val k = w / 540f                    // the preview was made on a 540-wide screen
        val mx = w / 2f; val my = hgt * 0.45f
        val padW = 300f * k                 // the pad's width in the middle

        // ── the white: a circle out of the button, then the whole screen; it fades as the pad flies ──
        val far = maxOf(hypot(fx, fy), hypot(w - fx, fy), hypot(fx, hgt - fy), hypot(w - fx, hgt - fy)) + 4f
        val r = far * decel.getInterpolation(seg(t, 0f, 480f))
        val whiteA = 1f - eo.getInterpolation(seg(t, 1500f, 1850f))
        if (whiteA > 0f) {
            white.alpha = (255 * whiteA).toInt()
            if (r >= far) c.drawRect(0f, 0f, w, hgt, white) else if (r > 0.5f) c.drawCircle(fx, fy, r, white)
        }

        // ── where the pad is ──
        val f = emph.getInterpolation(seg(t, 0f, 560f))
        var x = lerp(fx, mx, f) - sin(PI * f).toFloat() * 40f * k
        var y = lerp(fy, my, f) - sin(PI * f).toFloat() * 30f * k
        val s0 = Ui.dp(36f) / padW          // as big as the button's icon at the start
        val s = lerp(s0, 1f, f)
        // two rumbles
        val vk = if (t < 1050f) hump(seg(t, 680f, 1000f)) else hump(seg(t, 1100f, 1420f))
        val vr = vk * 2.6f * sin(t * 0.21f + 1f)
        x += vk * 3.2f * k * sin(t * 0.16f)
        y += vk * 1.6f * k * sin(t * 0.19f + 2f)
        // the flight into the card
        val fl = emph.getInterpolation(seg(t, FLY_AT, LAND_AT))
        val ax: Float; val ay: Float; var sc: Float; var rot: Float; var padA = 1f
        var sx = 1f; var sy = 1f
        val dip = dipPx(t)
        if (hasTarget) {
            ax = lerp(x, tgt[0], fl) + sin(PI * fl).toFloat() * 30f * k
            ay = lerp(y, tgt[1], fl) - sin(PI * fl).toFloat() * 60f * k + dip
            sc = lerp(s, tgt[2] / padW, fl)
            rot = lerp(0f, tgt[3], fl) - 10f * sin(PI * fl).toFloat() + vr
            if (t < LAND_AT) {
                // a little longer as it comes down …
                val d = eo.getInterpolation(seg(t, 1780f, LAND_AT))
                sy = 1f + 0.05f * d; sx = 1f - 0.03f * d
            } else {
                // … squashed as it touches down, then it springs back (still by 2320 ms)
                val u = seg(t, LAND_AT, 2320f)
                if (u < 1f) {
                    val q = exp(-5f * u) * cos(2.6f * PI.toFloat() * u)
                    sy = 1f - 0.12f * q; sx = 1f + 0.08f * q
                }
            }
        } else {
            // (no card to land in: the pad just fades where it is)
            ax = x; ay = y; sc = s; rot = vr
            padA = 1f - eo.getInterpolation(seg(t, FLY_AT, 1700f))
        }

        // ── the soft lavender light behind the pad ──
        val glowA = eo.getInterpolation(seg(t, 250f, 650f)) * (1f - eo.getInterpolation(seg(t, 1700f, 2000f)))
        if (glowA > 0.01f) {
            val r2 = (220f * sc + 60f) * k
            val mid = ((110f * sc + 40f) / (220f * sc + 60f)).coerceIn(0.05f, 0.95f)
            glowP.shader = RadialGradient(ax, ay, r2, intArrayOf(Color.argb((77 * glowA).toInt(), 167, 110, 255), Color.argb((31 * glowA).toInt(), 167, 110, 255), Color.argb(0, 167, 110, 255)),
                floatArrayOf(0f, mid, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(ax, ay, r2, glowP)
        }

        // ── "Games", big and bold, with one run of light over it ──
        val la = eo.getInterpolation(seg(t, 520f, 780f)) * (1f - eo.getInterpolation(seg(t, 1400f, 1550f)))
        if (la > 0.01f) {
            textP.textSize = 66f * k
            val tw = textP.measureText("Games")
            if (shineShader == null || shineW != tw) {
                shineW = tw
                val ink = Color.rgb(27, 16, 48); val lit = Color.rgb(183, 124, 255)
                shineShader = LinearGradient(0f, 0f, tw, 0f, intArrayOf(ink, ink, lit, ink, ink), floatArrayOf(0f, 0.4f, 0.5f, 0.6f, 1f), Shader.TileMode.CLAMP)
            }
            val dy = 16f * k * (1f - eo.getInterpolation(seg(t, 520f, 780f)))
            // the light runs from the right to the left of the word, out of sight before and after
            val run = io.getInterpolation(seg(t, 750f, 1250f))
            shine.setTranslate(mx - tw / 2f + lerp(tw, -tw, run), 0f)
            shineShader!!.setLocalMatrix(shine)
            textP.shader = shineShader
            textP.alpha = (255 * la).toInt()
            c.drawText("Games", mx, my + 193f * k + dy, textP)
        }

        // ── a soft shadow spreads under the pad as it lands (the card's own pad has its own shadow after that) ──
        if (hasTarget && !swapped && t >= 1930f) {
            val u = seg(t, 1930f, SWAP_AT)
            val op = (if (u < 0.15f) u / 0.15f else 1f - eo.getInterpolation((u - 0.15f) / 0.85f)) * 0.9f
            if (op > 0.01f) {
                val wp = tgt[2]
                val rx = 0.8f * wp * lerp(0.7f, 1.25f, eo.getInterpolation(u))
                val ry = 0.2f * wp * lerp(0.8f, 1.1f, eo.getInterpolation(u))
                shadowP.shader = RadialGradient(0f, 0f, 1f,
                    intArrayOf(Color.argb((140 * op).toInt(), 25, 0, 70), Color.argb((64 * op).toInt(), 25, 0, 70), Color.argb(0, 25, 0, 70)),
                    floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
                c.save()
                c.translate(tgt[0], tgt[1] + dip + 0.42f * wp)
                c.scale(rx, ry)
                c.drawCircle(0f, 0f, 1f, shadowP)
                c.restore()
            }
        }

        // ── the pad (until the card's own pad takes over) ──
        if (!swapped && padA > 0.01f && t > 0f) {
            c.save()
            c.translate(ax, ay)
            c.rotate(rot)
            val u = sc * padW / GamePad.VB_W
            c.scale(u * sx, u * sy)
            c.translate(-GamePad.VB_W / 2f, -GamePad.VB_H / 2f)
            pad.draw(c, 0f, 0f, GamePad.VB_W, GamePad.VB_H, alpha = padA)
            // the four buttons light up one by one: green, yellow, red, white
            for (i in 0 until 4) {
                val a = 720f + i * 150f
                val v = hump(seg(t, a, a + 220f)) * 0.95f * padA
                if (v <= 0.01f) continue
                val p = GamePad.FACE[i]; val col = GamePad.LIGHT[i]
                lightP.shader = RadialGradient(p[0], p[1], 13f, intArrayOf(Color.argb((255 * v).toInt(), Color.red(col), Color.green(col), Color.blue(col)),
                    Color.argb((150 * v).toInt(), Color.red(col), Color.green(col), Color.blue(col)), Color.argb(0, Color.red(col), Color.green(col), Color.blue(col))),
                    floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
                c.drawCircle(p[0], p[1], 13f, lightP)
            }
            c.restore()
        }
    }
}
