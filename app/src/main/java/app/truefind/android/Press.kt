package app.truefind.android

import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.EditText
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.min

/**
 * The app's button press (owner, 4 Dec 2026, his FRND Celeb Connect recording: the "240/min" button sinks in
 * smoothly under the finger and springs back when it is let go; "जहाँ पर भी ये बटन है … पे का बटन, चेक का बटन,
 * टेम्पलेट वाला पेमेंट वाला बटन … ऐसे ही स्मूथनेस").
 *
 * - [down]: the view sinks in on a spring (no fixed-time step, so a second tap in the middle never jumps):
 *   a button (up to 64 tall) to .88 (owner, 4 Dec: a little deeper than FRND's), a bigger thing to its own gentler scale.
 * - [up]: back to full size on a softer spring with a tiny bounce. A tap quicker than the dip still shows it all.
 * - [net]: every button in the app that was made without [Ui.pressable] gets the same press too (fed with every
 *   touch of the screen by MainActivity). It only takes button-sized things that can be tapped and have their own
 *   background, and leaves alone anything that already moves by itself when pressed.
 */
object Press {
    private const val BUTTON_SCALE = 0.88f
    private const val MIN_DIP_MS = 110L
    private class St(val x: SpringAnimation, val y: SpringAnimation) { var downAt = 0L; var pendingUp: Runnable? = null; var firm = false }
    private val states = WeakHashMap<View, St>()

    private fun stateOf(v: View): St = states.getOrPut(v) {
        St(SpringAnimation(v, DynamicAnimation.SCALE_X), SpringAnimation(v, DynamicAnimation.SCALE_Y))
    }

    fun down(v: View, scale: Float = 0.96f) {
        val st = stateOf(v)
        st.pendingUp?.let { v.removeCallbacks(it) }; st.pendingUp = null
        val h = v.height
        val to = if (h in 1..Ui.dpi(64f)) min(scale, BUTTON_SCALE) else scale
        st.downAt = SystemClock.uptimeMillis()
        st.firm = false
        go(st, to, SpringForce.DAMPING_RATIO_NO_BOUNCY, 1500f)
    }

    /**
     * The firm press (owner, 7 Dec 2026, Settings' buttons: "बहुत सॉफ्ट हैं … 80% हार्ड … 20% स्मूथ"): the same press,
     * but it sinks only a fifth as deep as [down] would, moves quicker and comes back with no bounce.
     */
    fun downFirm(v: View, scale: Float = 0.96f) {
        val st = stateOf(v)
        st.pendingUp?.let { v.removeCallbacks(it) }; st.pendingUp = null
        val h = v.height
        val soft = if (h in 1..Ui.dpi(64f)) min(scale, BUTTON_SCALE) else scale
        val to = 1f - (1f - soft) * 0.2f
        st.downAt = SystemClock.uptimeMillis()
        st.firm = true
        go(st, to, SpringForce.DAMPING_RATIO_NO_BOUNCY, 3000f)
    }

    fun up(v: View) {
        val st = states[v] ?: return
        val minMs = if (st.firm) FIRM_DIP_MS else MIN_DIP_MS
        val damping = if (st.firm) SpringForce.DAMPING_RATIO_NO_BOUNCY else 0.55f
        val stiff = if (st.firm) 1800f else 700f
        val left = minMs - (SystemClock.uptimeMillis() - st.downAt)
        if (left > 0) {
            val r = Runnable { st.pendingUp = null; go(st, 1f, damping, stiff) }
            st.pendingUp = r
            v.postDelayed(r, left)
        } else go(st, 1f, damping, stiff)
    }
    private const val FIRM_DIP_MS = 70L

    private fun go(st: St, to: Float, damping: Float, stiffness: Float) {
        for (a in listOf(st.x, st.y)) {
            a.spring = SpringForce(to).apply { dampingRatio = damping; this.stiffness = stiffness }
            a.setMinimumVisibleChange(DynamicAnimation.MIN_VISIBLE_CHANGE_SCALE)
            a.start()
        }
    }

    // ── the net: buttons made without Ui.pressable ──
    private var netView: java.lang.ref.WeakReference<View>? = null
    private var x0 = 0f; private var y0 = 0f
    private var fingerDown = false
    private val hit = Rect()

    fun net(root: View, e: MotionEvent) {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                release()
                fingerDown = true
                x0 = e.rawX; y0 = e.rawY
                val v = find(root, e.rawX.toInt(), e.rawY.toInt()) ?: return
                if (!buttonLike(v)) return
                // wait two frames: a view with a press of its own has started moving by then — leave it alone
                v.postDelayed({
                    if (fingerDown && v.isAttachedToWindow && v.scaleX == 1f && v.scaleY == 1f && states[v]?.x?.isRunning != true) {
                        netView = java.lang.ref.WeakReference(v)
                        down(v, BUTTON_SCALE)
                    }
                }, 34)
            }
            MotionEvent.ACTION_MOVE -> {
                val slop = ViewConfiguration.get(root.context).scaledTouchSlop
                if (abs(e.rawX - x0) > slop || abs(e.rawY - y0) > slop) { fingerDown = false; release() }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { fingerDown = false; release() }
        }
    }

    private fun release() { netView?.get()?.let { up(it) }; netView = null }

    private fun buttonLike(v: View): Boolean {
        if (v.getTag(Ui.R_PRESS) == true || v is EditText) return false
        if (v.background == null) return false
        val h = v.height; val w = v.width
        val screenW = v.resources.displayMetrics.widthPixels
        return h >= Ui.dpi(24f) && h <= Ui.dpi(64f) && w <= screenW * 0.92f
    }

    /** the deepest view under the finger that can be tapped */
    private fun find(v: View, x: Int, y: Int): View? {
        if (v.visibility != View.VISIBLE || v.alpha <= 0.01f) return null
        if (!v.getGlobalVisibleRect(hit) || !hit.contains(x, y)) return null
        if (v is ViewGroup) {
            for (i in v.childCount - 1 downTo 0) {
                val c = find(v.getChildAt(i), x, y)
                if (c != null) return c
            }
        }
        return if (v.isClickable && v.isEnabled && v.hasOnClickListeners()) v else null
    }
}
