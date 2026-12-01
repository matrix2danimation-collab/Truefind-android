package app.truefind.android

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.View
import android.view.animation.PathInterpolator
import kotlin.math.hypot

/**
 * The round Games button's opening (owner, 1 Dec, later: "exactly like the Claude app's white switch", and no
 * starting animation after it — the Games page simply there, as it is):
 *
 * The Games page grows out of the button inside a circle over the WHOLE screen — the strip behind the clock and the
 * phone's own button strip included — while the screen you were on stands still around it. That is how the Claude app
 * switches light / dark in the owner's recording, and how Telegram's theme switch is known to be built: a picture of
 * the screen as it was is laid over the app, the page changes under it, and a growing hole in the picture shows the
 * new page.
 *
 * Measured from the owner's recording (all 7 switches in it, every frame, 24 a second): the circle starts at the tap
 * point; its edge is sharp (1–2 px, no glow, no shadow); nothing else moves or fades; it reaches the farthest corner of
 * the screen in 430 ms on the decelerate curve cubic-bezier(0, 0, .2, 1) (fitted: off by 2 % of the screen; the next
 * best curves were 25–200 % further off).
 *
 * This view is that picture (the whole window, taken with PixelCopy), cut by the circle. The clock and icons change
 * colour when the circle reaches the middle of their strip ([onTop]), not before (dark icons on the old purple).
 */
@SuppressLint("ViewConstructor")
class GamesReveal(
    act: Activity,
    private val shot: Bitmap,
    private val cx: Float, private val cy: Float,     // the button's centre on the whole screen (px)
    private val topX: Float, private val topY: Float, // the middle of the strip behind the clock
) : View(act) {

    companion object {
        /** the circle's time to the farthest corner (the owner's recording, fitted over its 7 switches) */
        const val MS = 430L

        /** animations switched off on the phone (Developer options / Remove animations) */
        fun animationsOff(): Boolean = try {
            Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled()
        } catch (e: Throwable) { false }

        /** a picture of the whole screen as it is now (null: none could be taken — then the page just opens) */
        fun capture(act: Activity, done: (Bitmap?) -> Unit) {
            val decor = act.window.decorView
            val w = decor.width; val h = decor.height
            if (w <= 0 || h <= 0) { done(null); return }
            val bmp = try { Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) } catch (e: Throwable) { done(null); return }
            // older phones: the screen drawn again into the picture
            val soft = { try { decor.draw(Canvas(bmp)); done(bmp) } catch (e: Throwable) { done(null) } }
            if (Build.VERSION.SDK_INT >= 26) {
                try {
                    PixelCopy.request(act.window, bmp, { res -> if (res == PixelCopy.SUCCESS) done(bmp) else soft() }, Handler(Looper.getMainLooper()))
                } catch (e: Throwable) { soft() }
            } else soft()
        }
    }

    private val decel = PathInterpolator(0f, 0f, 0.2f, 1f)
    private val shotP = Paint(Paint.FILTER_BITMAP_FLAG)
    // the hole: cut out of the picture with a smooth (anti-aliased) edge
    private val holeP = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
    private var r = 0f
    private var anim: ValueAnimator? = null
    private var topDone = false

    /** the circle has reached the middle of the clock's strip */
    var onTop: (() -> Unit)? = null
    /** the circle has covered the screen (or Back ended it): take this view away */
    var onEnd: ((GamesReveal) -> Unit)? = null
    var running = true
        private set
    private var growing = false

    init {
        // the picture and its hole are one layer, so the hole shows what is under it
        setLayerType(LAYER_TYPE_HARDWARE, null)
        isClickable = true
        isHapticFeedbackEnabled = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    private fun far(): Float {
        val w = width.toFloat(); val h = height.toFloat()
        return maxOf(hypot(cx, cy), hypot(w - cx, cy), hypot(cx, h - cy), hypot(w - cx, h - cy)) + 2f
    }

    /** the circle grows (430 ms, decelerate) until the picture is gone */
    fun grow() {
        if (!running || growing) return
        growing = true
        val far = far()
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = MS
            interpolator = decel
            addUpdateListener { setRadius(far * (it.animatedValue as Float)) }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) { finish() }
            })
            start()
        }
    }

    /** test pictures only: the circle as it is [at] ms after it starts */
    fun seek(at: Float) {
        setRadius(far() * decel.getInterpolation((at / MS).coerceIn(0f, 1f)))
    }

    private fun setRadius(v: Float) {
        r = v
        if (!topDone && r >= hypot(topX - cx, topY - cy)) { topDone = true; onTop?.invoke() }
        invalidate()
    }

    /** the circle has covered everything (or Back): the picture goes, the page under it stays */
    fun finish() {
        if (!running) return
        running = false
        anim?.let { it.removeAllListeners(); it.removeAllUpdateListeners(); it.cancel() }
        anim = null
        if (!topDone) { topDone = true; onTop?.invoke() }
        onEnd?.invoke(this)
    }

    // (taps wait until the page is open)
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean = running

    override fun onDraw(c: Canvas) {
        if (shot.isRecycled) return
        c.drawBitmap(shot, 0f, 0f, shotP)
        if (r > 0.5f) c.drawCircle(cx, cy, r, holeP)
    }
}
