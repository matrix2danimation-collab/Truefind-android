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

/**
 * The round Games button's opening (owner, 1 Dec — "D Premium" with the weighted landing "C", the previews he approved;
 * later the same day: the white like the Claude app's light / dark switch, and the pad no longer wiggles):
 *
 *  0–430 ms     a white circle grows out of the button over the WHOLE screen — the clock's strip and the phone's button
 *               strip too, as in the Claude app — sharp edge, to the farthest corner in 430 ms on cubic-bezier(0, 0, .2, 1)
 *               (fitted to the 7 switches in his recording); the clock turns dark when the white reaches it. The white
 *               game pad comes out of the button and flies on a soft curve to the middle, growing (0–560 ms); a soft
 *               lavender light comes up behind it.
 *  480 ms       Games opens under the white (no page move: the white covers it).
 *  520–780 ms   "Games" in big bold letters comes up under the pad; a light runs over it once (750–1250 ms).
 *  560–1450 ms  the pad stands still in the middle (owner: no wiggle) while its four buttons light up one by one:
 *               green, yellow, red, white.
 *  1450–1950 ms the pad flies on a curve into the Games page's Top Games card and lands exactly on the card's own pad
 *               (the same white pad); the white fades away (1500–1850 ms) and the card grows in around the pad (1550–1950 ms).
 *  1950–2400 ms the landing has weight (option "C"): the pad stretches a little as it comes down, squashes on touching
 *               down and springs back; the whole card dips under it and springs back; a soft shadow spreads under the pad
 *               and fades. No sparkles, no shine. The phone gives one short, light buzz as it touches down (owner, 1 Dec:
 *               "a small vibration when it sticks, so it feels real").
 *  2080 ms      the game cards come up from the bottom one by one (GamesHub.introCards).
 *  2350 ms      the card's own pad takes over from the flying one (the same picture, in the same place).
 *  2600 ms      the opening is gone; the page is the normal Games page.
 *
 * The whole opening is drawn by this one view laid over the whole window (nothing is made per frame but a few
 * gradients). Phones with animations switched off open Games straight away. Back while it runs ends it at once.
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
        private const val WHITE_MS = 430f   // the Claude app's circle: the farthest corner in 430 ms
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

    /** the white has reached the clock's strip (the clock and icons turn dark then) */
    var onStrip: (() -> Unit)? = null

    private val decel = PathInterpolator(0f, 0f, 0.2f, 1f)
    private val emph = PathInterpolator(0.2f, 0f, 0f, 1f)
    private val eo = PathInterpolator(0f, 0f, 0.58f, 1f)
    private val io = PathInterpolator(0.42f, 0f, 0.58f, 1f)
    private fun seg(t: Float, a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
    private fun lerp(a: Float, b: Float, u: Float) = a + (b - a) * u
    private fun hump(u: Float) = if (u > 0f && u < 1f) sin(PI * u).toFloat() else 0f

    private val pad = Svg.of(GamePad.SVG)
    private var t = 0f
    private var fx = 0f; private var fy = 0f          // the button's centre (this view's px = the window's)
    private var anim: ValueAnimator? = null
    private var opened = false
    private var cardsGone = false
    private var swapped = false
    private var finished = false
    private var stripDone = false
    private var buzzed = false
    private var filming = false
    private val tgt = FloatArray(4)
    private var hasTarget = false
    private val here = IntArray(2)
    // the page's own part of the window (under the clock's strip, above the phone's buttons): the pad's middle is in it
    private var aL = 0f; private var aT = 0f; private var aW = 0f; private var aH = 0f
    // the middle of the clock's strip
    private var sX = 0f; private var sY = 0f

    // theme 36 (1 Dec 2026): the circle is the Games page's own ice blue, so it runs on into the page without a flash
    private val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = T36.BG }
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
    /** test pictures / test film only: the opening at [at] ms (every step on the way taken, so Games is open from 480 ms) */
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
            if (t >= FLY_AT && h.introTarget(tgt)) {
                getLocationInWindow(here)
                tgt[0] -= here[0]; tgt[1] -= here[1]
                hasTarget = true
            }
            if (t >= 1550f) h.introCard(emph.getInterpolation(seg(t, 1550f, 1950f)))
            // the card dips under the landing pad and springs back
            if (t >= LAND_AT) h.introDip(dipPx(t))
            if (!buzzed && hasTarget && t >= LAND_AT) { buzzed = true; if (!filming) buzz() }
            if (!cardsGone && t >= CARDS_AT) { cardsGone = true; h.introCards(filming) }
            if (filming && cardsGone) h.introCardsAt(t - CARDS_AT)
            if (!swapped && t >= SWAP_AT) { swapped = true; h.introPadShow() }
        }
        invalidate()
    }

    /** one short, light buzz of the phone (the pad touching down on the card) */
    private fun buzz() {
        try {
            val v = if (android.os.Build.VERSION.SDK_INT >= 31)
                (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? android.os.VibratorManager)?.defaultVibrator
            else @Suppress("DEPRECATION") (context.getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator)
            if (v == null || !v.hasVibrator()) return
            if (android.os.Build.VERSION.SDK_INT >= 26) v.vibrate(android.os.VibrationEffect.createOneShot(28, 110))
            else @Suppress("DEPRECATION") v.vibrate(28)
        } catch (e: Throwable) { }
    }

    /** how far the card is pushed down by the landing pad (px): down quickly, back up with a small spring, still by 2400 ms */
    private fun dipPx(at: Float): Float {
        if (at < LAND_AT || aW <= 0f) return 0f
        val u = seg(at, LAND_AT, SETTLE_AT)
        if (u >= 1f) return 0f
        return 14f * (aW / 540f) * exp(-6f * u) * sin(3f * PI.toFloat() * u)
    }

    private fun finish() {
        if (finished) return
        finished = true
        if (!opened) { opened = true; open() }
        if (!stripDone) { stripDone = true; onStrip?.invoke() }
        hub()?.let { if (!cardsGone) { it.introReset() } else { it.introDip(0f); if (!swapped) it.introPadShow() } }
        ended(this)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean = t < TOUCH_UNTIL && !finished

    private val padShadow = RadialGradient(0f, 0f, 1f, intArrayOf(Color.argb(140, 13, 25, 57), Color.argb(64, 13, 25, 57), Color.argb(0, 13, 25, 57)), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val hgt = height.toFloat()
        if (w <= 0f) return
        if (aW <= 0f) { aL = 0f; aT = 0f; aW = w; aH = hgt }
        val k = aW / 540f                   // the preview was made on a 540-wide screen
        val mx = aL + aW / 2f; val my = aT + aH * 0.45f
        val padW = 300f * k                 // the pad's width in the middle

        // ── the white: a circle out of the button over the whole window, then the whole screen; it fades as the pad flies ──
        val r = radius(t)
        val whiteA = 1f - eo.getInterpolation(seg(t, 1500f, 1850f))
        if (whiteA > 0f && t > 0f) {
            white.alpha = (255 * whiteA).toInt()
            if (t >= WHITE_MS) c.drawRect(0f, 0f, w, hgt, white) else if (r > 0.5f) c.drawCircle(fx, fy, r, white)
        }

        // ── where the pad is (it stands still in the middle: no wiggle) ──
        val f = emph.getInterpolation(seg(t, 0f, 560f))
        val x = lerp(fx, mx, f) - sin(PI * f).toFloat() * 40f * k
        val y = lerp(fy, my, f) - sin(PI * f).toFloat() * 30f * k
        val s0 = Ui.dp(36f) / padW          // as big as the button's icon at the start
        val s = lerp(s0, 1f, f)
        // the flight into the card
        val fl = emph.getInterpolation(seg(t, FLY_AT, LAND_AT))
        val ax: Float; val ay: Float; val sc: Float; val rot: Float; var padA = 1f
        var sx = 1f; var sy = 1f
        val dip = dipPx(t)
        if (hasTarget) {
            ax = lerp(x, tgt[0], fl) + sin(PI * fl).toFloat() * 30f * k
            ay = lerp(y, tgt[1], fl) - sin(PI * fl).toFloat() * 60f * k + dip
            sc = lerp(s, tgt[2] / padW, fl)
            rot = lerp(0f, tgt[3], fl) - 10f * sin(PI * fl).toFloat()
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
            ax = x; ay = y; sc = s; rot = 0f
            padA = 1f - eo.getInterpolation(seg(t, FLY_AT, 1700f))
        }

        // ── the soft lavender light behind the pad ──
        val glowA = eo.getInterpolation(seg(t, 250f, 650f)) * (1f - eo.getInterpolation(seg(t, 1700f, 2000f)))
        if (glowA > 0.01f) {
            val r2 = (220f * sc + 60f) * k
            val mid = ((110f * sc + 40f) / (220f * sc + 60f)).coerceIn(0.05f, 0.95f)
            glowP.shader = RadialGradient(ax, ay, r2, intArrayOf(Color.argb((77 * glowA).toInt(), 163, 142, 255), Color.argb((31 * glowA).toInt(), 163, 142, 255), Color.argb(0, 163, 142, 255)),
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
                val ink = Color.rgb(12, 23, 52); val lit = Color.rgb(171, 152, 255)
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
                shadowP.shader = padShadow
                shadowP.alpha = (255 * op).toInt().coerceIn(0, 255)
                c.withSave {
                c.translate(tgt[0], tgt[1] + dip + 0.42f * wp)
                c.scale(rx, ry)
                c.drawCircle(0f, 0f, 1f, shadowP)
                }
            }
        }

        // ── the pad (until the card's own pad takes over) ──
        if (!swapped && padA > 0.01f && t > 0f) {
            c.withSavedCanvas {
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
            }
        }
    }
}
