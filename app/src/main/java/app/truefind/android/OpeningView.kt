package app.truefind.android

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

/**
 * The opening screen (owner, 24 Dec 2026: his pick 2 "Voice wave" of twelve, with the moving logo). The phone itself shows the
 * logo's sign on white the moment the app is tapped (open_mark.xml); this carries on from the same place: the sound bars
 * move, the tick pops in, the name slides out and a light voice wave rises from the bottom. A little over a second, then it fades
 * into the page that got ready under it. A touch ends it at once.
 */
@SuppressLint("ViewConstructor")
class OpeningView(ctx: Context) : View(ctx) {
    var onGone: (() -> Unit)? = null

    private val wave = arrayOf(Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.c("#EDE7FF") }, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.c("#E1D7FF") })
    private val still = android.os.Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled()
    private var t = -40f       // ms since the logo began to move
    /** Android 12 and up: the phone's own start picture still lies over this (MainActivity lets go of it), nothing moves yet */
    private var covered = android.os.Build.VERSION.SDK_INT >= 31
    private val uncover = Runnable { uncovered() }
    private var last = 0L
    private var gone = false
    private val giveUp = Runnable { finish() }

    init {
        setBackgroundColor(Color.WHITE)
        outlineProvider = null
        translationZ = Ui.dp(4000f)      // over every page, under the navy strip behind the clock
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** the phone's start picture is gone: the logo, in the same place, begins to move */
    fun uncovered() {
        if (!covered) return
        covered = false
        removeCallbacks(uncover)
        last = SystemClock.uptimeMillis()
        invalidate()
    }

    /** ends it now (a call comes in, a touch, its time is over) */
    fun finish() {
        if (gone) return
        gone = true
        removeCallbacks(giveUp); removeCallbacks(uncover)
        // (never while the window is drawing or handing out a touch)
        post { (parent as? ViewGroup)?.removeView(this); onGone?.invoke() }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN && t < FADE_AT) t = FADE_AT
        return true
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

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (gone) return
        val now = SystemClock.uptimeMillis()
        if (last == 0L) {
            postDelayed(giveUp, 3500L)
            if (covered) postDelayed(uncover, 700L)   // (should the phone never say its picture is gone)
            if (still) t = SETTLED
        } else if (covered) { }
        // (a frame held up by a page getting ready doesn't make the movement jump)
        else t += min(now - last, 40L).toFloat()
        last = now

        val w = width.toFloat(); val h = height.toFloat()
        // the voice wave, from the bottom edge up: his design is 390 wide, 844 high
        val u = w / 390f; val bw = 15f * u; val step = w / WAVE.size
        for (i in WAVE.indices) {
            val up = if (still) 1f else out(part(40f + abs(i - 7.5f) * 26f, 440f))
            if (up <= 0f) continue
            val high = WAVE[i] / 844f * h * up * (if (still) 1f else 1f + .035f * sin(t / 130f + i * .9f))
            val x = (step - bw) / 2f + i * step
            canvas.drawRoundRect(x, h - high, x + bw, h + bw, bw / 2f, bw / 2f, wave[i % 2])
        }
        // the logo: its sign from the middle of the screen, as the phone showed it, to its own place
        val lw = min(276f * u, Ui.dp(340f)); val lh = lw / Brand.RATIO
        val left = (w - lw) / 2f; val top = 360f / 844f * h - lh / 2f
        val g = if (still) 1f else inOut(part(0f, 440f))
        val mh = mix(Ui.dp(MARK_DP), lh, g)
        val mx = mix(w / 2f - Ui.dp(MARK_DP) * Brand.MARK_RATIO / 2f, left, g)
        val my = mix(h / 2f - Ui.dp(MARK_DP) / 2f, top, g)
        if (still) Brand.drawMark(canvas, mx, my, mh, 1f) { 1f }
        else Brand.drawMark(canvas, mx, my, mh, tick()) { i -> beat(part(20f + i * 45f, 360f)) }
        val n = if (still) 1f else out(part(340f, 280f))
        Brand.drawName(canvas, left - (1f - n) * 60f / 1476f * lw, top, lh, n)

        if (t >= FADE_AT) alpha = 1f - part(FADE_AT, FADE)
        if (t >= FADE_AT + FADE) finish() else if (!covered) postInvalidateOnAnimation()
    }

    private companion object {
        /** the sign's height in open_mark.xml */
        const val MARK_DP = 92f
        const val SETTLED = 640f
        /** the whole name stands about 0.6 s, long enough to read it (owner, 24 Dec 2026: 0.3 s more) */
        const val FADE_AT = 1220f
        const val FADE = 180f
        val WAVE = floatArrayOf(60f, 110f, 170f, 120f, 215f, 285f, 200f, 330f, 250f, 300f, 190f, 240f, 130f, 175f, 95f, 55f)
    }
}
