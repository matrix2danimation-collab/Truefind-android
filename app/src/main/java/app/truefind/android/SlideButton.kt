package app.truefind.android

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.ViewCompat
import kotlin.math.abs

/**
 * "Slide to go online" (owner, 28 Dec 2026: his pick 13 C's button for both Go Online pages): a round white knob that is
 * pulled across the pill — to the right to go online (green), to the left to go offline (grey, the red power sign). Let go
 * before two thirds, it slides back. A tap only shows how it is done (the knob gives a small push); a screen reader's
 * double tap does it at once.
 */
@SuppressLint("ViewConstructor")
class SlideButton(ctx: Context, private val words: String, private val toLeft: Boolean, bg: Int, ink: Int, icon: Drawable, private val busyWords: String, private val onDone: () -> Unit) : FrameLayout(ctx) {
    private val label: TextView = Tf.t(ctx, words, 17f, ink).apply { gravity = Gravity.CENTER; maxLines = 1 }
    private val row = Tf.row(ctx, Gravity.CENTER)
    private val knob = FrameLayout(ctx).apply { background = Tf.circle(Color.WHITE); elevation = Ui.dp(4f) }
    private val sign = ImageView(ctx).apply { setImageDrawable(icon) }
    private val loader = TfLoader(ctx, 26f, if (toLeft) One.RED else One.GREEN).apply { visibility = View.GONE }
    private var pos = 0f            // 0 = at rest, 1 = pulled across
    private var move: ValueAnimator? = null
    private var tracker: VelocityTracker? = null
    private var downX = 0f; private var from = 0f; private var dragging = false
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    /** it was pulled across: a loader turns in the knob until [reset] */
    var busy = false
        private set

    init {
        background = Tf.box(bg, 999f)
        contentDescription = words
        clipChildren = false
        val arrows = ImageView(ctx).apply { setImageDrawable(Tf.lu("<path d=\"m6 17 5-5-5-5\"/><path d=\"m13 17 5-5-5-5\"/>", ink, 21f, 2.6f)); alpha = .8f; if (toLeft) scaleX = -1f }
        if (toLeft) row.addView(arrows, Tf.ll(Ui.dpi(21f), Ui.dpi(21f), r = 6f))
        row.addView(label)
        if (!toLeft) row.addView(arrows, Tf.ll(Ui.dpi(21f), Ui.dpi(21f), l = 6f))
        addView(row, LayoutParams(-1, -1).apply { if (toLeft) { leftMargin = Ui.dpi(14f); rightMargin = Ui.dpi(KNOB + 6f) } else { leftMargin = Ui.dpi(KNOB + 6f); rightMargin = Ui.dpi(14f) } })
        knob.addView(sign, LayoutParams(-2, -2, Gravity.CENTER))
        knob.addView(loader, LayoutParams(Ui.dpi(26f), Ui.dpi(26f), Gravity.CENTER))
        addView(knob, LayoutParams(Ui.dpi(KNOB), Ui.dpi(KNOB), (if (toLeft) Gravity.END else Gravity.START) or Gravity.CENTER_VERTICAL).apply { leftMargin = Ui.dpi(PAD); rightMargin = Ui.dpi(PAD) })
        isClickable = true
        setOnClickListener { finish() }   // (a screen reader's double tap)
    }

    private val room: Float get() = (width - Ui.dp(KNOB + PAD * 2)).coerceAtLeast(1f)
    private fun put(p: Float) {
        pos = p.coerceIn(0f, 1f)
        knob.translationX = room * pos * (if (toLeft) -1 else 1)
        row.alpha = (1f - pos * 1.7f).coerceAtLeast(0f)
    }
    private fun glide(to: Float, ms: Long, then: (() -> Unit)? = null) {
        move?.cancel()
        move = ValueAnimator.ofFloat(pos, to).apply {
            duration = ms; interpolator = CallKit.EASE_OUT
            addUpdateListener { put(it.animatedValue as Float) }
            if (then != null) addListener(object : android.animation.AnimatorListenerAdapter() {
                private var stopped = false
                override fun onAnimationCancel(a: android.animation.Animator) { stopped = true }
                override fun onAnimationEnd(a: android.animation.Animator) { if (!stopped) then() }
            })
            start()
        }
    }
    private fun finish() {
        if (busy) return
        busy = true
        glide(1f, 170) {
            performHapticFeedback(if (android.os.Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY)
            sign.visibility = View.GONE; loader.visibility = View.VISIBLE
            label.text = busyWords; contentDescription = busyWords
            row.animate().alpha(1f).setDuration(160).start()
            // (the words stand where the knob is not)
            row.translationX = if (toLeft) Ui.dp(KNOB - 8f) else -Ui.dp(KNOB - 8f)
            onDone()
        }
    }
    /** back to where it started (she went offline again, or it could not be done) */
    fun reset(animated: Boolean = true) {
        if (!busy && pos == 0f) return
        busy = false
        sign.visibility = View.VISIBLE; loader.visibility = View.GONE
        label.text = words; contentDescription = words
        row.animate().cancel(); row.translationX = 0f
        if (animated && isShown) glide(0f, 260) else { move?.cancel(); put(0f) }
    }
    /** a tap: the knob gives a small push, so it is seen that it slides */
    private fun nudge() { glide(.16f, 150) { glide(0f, 260) } }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (busy || !isEnabled) return true
        val dir = if (toLeft) -1 else 1
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                move?.cancel(); downX = e.x; from = pos; dragging = false
                tracker?.recycle(); tracker = VelocityTracker.obtain().also { it.addMovement(e) }
                knob.animate().scaleX(.95f).scaleY(.95f).setDuration(90).start()
            }
            MotionEvent.ACTION_MOVE -> {
                tracker?.addMovement(e)
                val dx = (e.x - downX) * dir
                if (!dragging && abs(dx) > slop) { dragging = true; downX = e.x - slop * dir * (if (dx > 0) 1 else -1) }
                if (dragging) put(from + (e.x - downX) * dir / room)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                knob.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
                val v = tracker?.let { it.addMovement(e); it.computeCurrentVelocity(1000); it.xVelocity * dir } ?: 0f
                tracker?.recycle(); tracker = null
                if (e.actionMasked == MotionEvent.ACTION_UP && dragging && (pos > .64f || pos > .28f && v > Ui.dp(900f))) finish()
                else if (e.actionMasked == MotionEvent.ACTION_UP && !dragging) nudge()
                else glide(0f, 240)
            }
        }
        return true
    }
    override fun onInterceptTouchEvent(e: MotionEvent) = true
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        // (the knob starts near the screen's edge: the phone's own Back swipe must not take the pull)
        if (changed) { ViewCompat.setSystemGestureExclusionRects(this, listOf(Rect(0, 0, r - l, b - t))); put(pos) }
    }
    override fun onDetachedFromWindow() { move?.cancel(); super.onDetachedFromWindow() }

    companion object {
        const val H = 66f
        private const val KNOB = 56f
        private const val PAD = 5f
        fun online(ctx: Context, onDone: () -> Unit) = SlideButton(ctx, "Slide to go online", false, One.GREEN, Color.WHITE, Tf.lu(Lu.Mic, One.GREEN, 25f, 2.4f), "Going online…", onDone)
        fun offline(ctx: Context, onDone: () -> Unit) = SlideButton(ctx, "Slide to go offline", true, Ui.c("#EDEBF3"), One.SUB, SvgDrawable(Svg.of(GoOnlineScreen.ICON_POWER), 24f, 24f, One.RED), "Going offline…", onDone)
    }
}
