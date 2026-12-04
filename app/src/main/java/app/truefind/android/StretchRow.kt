package app.truefind.android

import android.content.Context
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.HorizontalScrollView
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import kotlin.math.abs
import kotlin.math.exp

/**
 * A sideways row that stretches at its ends, like FRND's rows (owner, 4 Dec 2026, his screen recording of FRND
 * Connect / FRND Chat: "स्क्रॉल खत्म होने के बाद ऐसे ही स्मूथनेस वाला ये खींचना चाहिए").
 *
 * - Pull past the first or the last card: the cards stretch away from that end (they get a little wider, the
 *   end under the finger stays put — Android 12's own stretch, drawn by the app so it is the same on every phone).
 *   Let go: they ease back.
 * - A fast swipe that runs into the end stretches there for a moment and eases back on its own.
 * Only the look moves (scaleX of the row inside); nothing is laid out again, so it stays smooth.
 */
class StretchRow(ctx: Context) : HorizontalScrollView(ctx) {
    /** pulled so far, after the resistance: > 0 at the start (finger moving right), < 0 at the end */
    private var pull = 0f
    private var lastX = 0f
    private var pointer = -1
    private var touching = false
    private val holder = FloatValueHolder(0f)
    private val spring = SpringAnimation(holder).apply {
        spring = SpringForce(0f).apply { dampingRatio = SpringForce.DAMPING_RATIO_NO_BOUNCY; stiffness = 320f }
        setMinimumVisibleChange(DynamicAnimation.MIN_VISIBLE_CHANGE_PIXELS)
        addUpdateListener { _, v, _ -> pull = v; paintStretch() }
    }
    // the speed of the row while it glides (px / s), for a swipe that runs into an end
    private var lastT = 0L
    private var speed = 0f

    init {
        isHorizontalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER   // the app's own stretch takes Android's place (and the old phones' glow)
    }

    private fun maxScroll(): Int = ((getChildAt(0)?.width ?: 0) - (width - paddingLeft - paddingRight)).coerceAtLeast(0)

    // A touch that starts on a card goes to the card first: the row sees its finger-down only here (while it
    // watches), and gets the moves in onTouchEvent only after it takes the drag over — so the finger is followed
    // from here too, or the stretch never started (owner, 4 Dec 2026: "प्लेट्स खींच नहीं रही").
    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touching = true
                pointer = ev.getPointerId(0); lastX = ev.x
                if (spring.isRunning) spring.cancel()
            }
            MotionEvent.ACTION_MOVE -> {
                val i = ev.findPointerIndex(pointer)
                if (i >= 0) {
                    val x = ev.getX(i)
                    // an end with nothing more to slide: take the sideways drag here so it can stretch
                    val dx = x - lastX
                    val max = maxScroll()
                    if (abs(dx) > slop && abs(dx) > abs(ev.y - downY) && ((scrollX <= 0 && dx > 0f) || (scrollX >= max && dx < 0f))) {
                        lastX = x
                        parent?.requestDisallowInterceptTouchEvent(true)
                        grabbed = true
                        return true
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> touching = false
        }
        val r = super.onInterceptTouchEvent(ev)
        if (r && ev.actionMasked == MotionEvent.ACTION_MOVE) {
            // the row took the drag over: count from here
            val i = ev.findPointerIndex(pointer); if (i >= 0) lastX = ev.getX(i)
        }
        return r
    }
    private val slop = android.view.ViewConfiguration.get(ctx).scaledTouchSlop
    private var downY = 0f
    private var grabbed = false

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) { downY = ev.y; grabbed = false }
        return super.dispatchTouchEvent(ev)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (grabbed && ev.actionMasked == MotionEvent.ACTION_MOVE) {
            // taken at an end by onInterceptTouchEvent: the stretch alone follows the finger
            val i = ev.findPointerIndex(pointer)
            if (i >= 0) {
                val x = ev.getX(i); val dx = x - lastX; lastX = x
                stretchOnly(dx)
            }
            return true
        }
        if (grabbed && (ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL)) {
            grabbed = false; touching = false
            if (pull != 0f) letGo(0f)
            return true
        }
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touching = true
                pointer = ev.getPointerId(0); lastX = ev.x
                if (spring.isRunning) spring.cancel()   // catch the stretch where it is
            }
            MotionEvent.ACTION_POINTER_DOWN -> { pointer = ev.getPointerId(ev.actionIndex); lastX = ev.getX(ev.actionIndex) }
            MotionEvent.ACTION_POINTER_UP -> {
                if (ev.getPointerId(ev.actionIndex) == pointer) {
                    val other = if (ev.actionIndex == 0) 1 else 0
                    pointer = ev.getPointerId(other); lastX = ev.getX(other)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val i = ev.findPointerIndex(pointer)
                if (i >= 0) {
                    val x = ev.getX(i); val dx = x - lastX; lastX = x
                    val handled = super.onTouchEvent(ev)
                    stretchBy(dx)
                    return handled || pull != 0f
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                touching = false
                val r = super.onTouchEvent(ev)
                if (pull != 0f) letGo(0f)
                return r
            }
        }
        return super.onTouchEvent(ev)
    }

    /** the finger moved by [dx]: grow or shrink the stretch at the end it is at */
    private fun stretchBy(dx: Float) {
        if (dx == 0f) return
        val max = maxScroll()
        val atStart = scrollX <= 0; val atEnd = scrollX >= max
        if (pull > 0f) {
            // stretched at the start: moving left takes the stretch back first; the cards stay where they are
            val p = pull + dx * resist()
            if (p > 0f) { pull = p; if (scrollX != 0) scrollTo(0, 0) } else pull = 0f
        } else if (pull < 0f) {
            val p = pull + dx * resist()
            if (p < 0f) { pull = p; if (scrollX != max) scrollTo(max, 0) } else pull = 0f
        } else if ((atStart && dx > 0f) || (atEnd && dx < 0f)) {
            pull = dx * resist()
        } else return
        if (pull != 0f) parent?.requestDisallowInterceptTouchEvent(true)
        paintStretch()
    }

    /** grabbed at an end: the stretch follows the finger; going back past the end slides the row again */
    private fun stretchOnly(dx: Float) {
        if (dx == 0f) return
        val atStart = pull > 0f || (pull == 0f && scrollX <= 0 && dx > 0f)
        val atEnd = pull < 0f || (pull == 0f && scrollX >= maxScroll() && dx < 0f)
        if (atStart || atEnd) {
            val p = pull + dx * resist()
            pull = if (atStart) p.coerceAtLeast(0f) else p.coerceAtMost(0f)
            paintStretch()
        } else scrollBy(-dx.toInt(), 0)
    }

    /** harder to pull the further it is pulled already */
    private fun resist(): Float = 0.7f * (1f - (abs(pull) / (width.coerceAtLeast(1) * 0.5f)).coerceAtMost(0.85f))

    private fun letGo(velocity: Float) {
        holder.value = pull
        spring.setStartVelocity(velocity)
        spring.start()
    }

    /** the stretch as it is drawn: how far the far side of the row moves (px), at most about a fourteenth of the row */
    private fun paintStretch() {
        val c = getChildAt(0) ?: return
        val w = width.toFloat().coerceAtLeast(1f)
        val maxD = w * 0.28f
        // a quarter of the first stretch (owner, 4 Dec 2026: 100% → 50%, then "25% रह जाएगी")
        val d = 0.25f * maxD * (1f - exp(-abs(pull) / maxD))
        if (d < 0.5f) {
            c.scaleX = 1f
            return
        }
        // the end being pulled stays put; the cards stretch away from it
        c.pivotX = if (pull > 0f) scrollX.toFloat() else scrollX + w
        c.pivotY = c.height / 2f
        c.scaleX = 1f + d / w
    }

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)
        val now = SystemClock.uptimeMillis()
        val dt = (now - lastT).coerceAtLeast(1L)
        if (now - lastT < 100) speed = (l - oldl) * 1000f / dt else speed = 0f
        lastT = now
        // a swipe (finger already lifted) that runs into an end: a quick stretch there that eases back
        if (!touching && pull == 0f && abs(speed) > 900f) {
            val max = maxScroll()
            val hitStart = l <= 0 && oldl > 0 && speed < 0f
            val hitEnd = l >= max && oldl < max && speed > 0f
            if (hitStart || hitEnd) {
                val v = (abs(speed) * 0.32f).coerceAtMost(width * 3f)
                pull = 0f
                letGo(if (hitStart) v else -v)
                speed = 0f
            }
        }
        if (pull != 0f) paintStretch()
    }

    /** test pictures only: the end pulled by [px] and held there */
    fun hold(px: Float) { spring.cancel(); pull = px; paintStretch() }

    override fun onDetachedFromWindow() {
        spring.cancel(); pull = 0f; getChildAt(0)?.scaleX = 1f
        super.onDetachedFromWindow()
    }

}
