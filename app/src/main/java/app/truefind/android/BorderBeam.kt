package app.truefind.android

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.View
import android.view.animation.LinearInterpolator

/**
 * Owner, 30 Nov (from his screen recording): a thin light line with a fading tail that runs round the outer edge
 * of a box, clockwise, one lap in 6 seconds — slow on the left, fast on the right, as in his video — in VIBGYOR
 * colours that keep changing while it runs. Used on the Wallet's New user offer box.
 *
 * It is drawn in the box's overlay, so nothing inside the box moves or changes size, and taps go through.
 * The animation runs only while the box is on screen.
 */
class BorderBeam private constructor(private val radiusPx: Float) : Drawable() {

    private val path = Path()
    private val seg = Path()
    private val pm = PathMeasure()
    private var len = 0f
    private var head = 0f   // 0..1 round the edge
    private var speed = 1f  // 0.2 (slow, left side) .. 1.8 (fast, right side)
    private var hue = 0f    // VIBGYOR: the colour keeps going round
    private val hsv = FloatArray(3)
    private fun col(alpha: Int, shift: Float): Int {
        hsv[0] = (hue + shift) % 360f; hsv[1] = 0.85f; hsv[2] = 0.95f
        return Color.HSVToColor(alpha.coerceIn(0, 255), hsv)
    }

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeWidth = Ui.dp(2.2f)
    }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeWidth = Ui.dp(5f)
    }

    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = LAP_MS
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            // like his video: slow on the left, speeding up over the top, fastest on the right, slowing along the bottom
            val t = it.animatedValue as Float
            val w = (2 * Math.PI * t).toFloat()
            head = t - EASE * kotlin.math.sin(w) / (2 * Math.PI).toFloat()
            speed = 1f - EASE * kotlin.math.cos(w)
            hue = (android.os.SystemClock.uptimeMillis() % HUE_LAP_MS) * 360f / HUE_LAP_MS
            invalidateSelf()
        }
    }

    override fun onBoundsChange(b: android.graphics.Rect) {
        super.onBoundsChange(b)
        val inset = Ui.dp(0.6f)
        val r = RectF(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset)
        val rad = (radiusPx - inset).coerceAtLeast(0f)
        path.reset()
        // start in the middle of the LEFT side (the slowest point in his video), then go clockwise
        path.moveTo(r.left, r.centerY())
        path.lineTo(r.left, r.top + rad)
        path.arcTo(RectF(r.left, r.top, r.left + 2 * rad, r.top + 2 * rad), 180f, 90f)
        path.lineTo(r.right - rad, r.top)
        path.arcTo(RectF(r.right - 2 * rad, r.top, r.right, r.top + 2 * rad), -90f, 90f)
        path.lineTo(r.right, r.bottom - rad)
        path.arcTo(RectF(r.right - 2 * rad, r.bottom - 2 * rad, r.right, r.bottom), 0f, 90f)
        path.lineTo(r.left + rad, r.bottom)
        path.arcTo(RectF(r.left, r.bottom - 2 * rad, r.left + 2 * rad, r.bottom), 90f, 90f)
        path.close()
        pm.setPath(path, true)
        len = pm.length
    }

    /** one piece of the edge from (h - l) to h, wrapping round the start */
    private fun piece(h: Float, l: Float, p: Paint, c: Canvas) {
        var a = h - l
        seg.rewind()
        if (a >= 0f) pm.getSegment(a, h, seg, true)
        else { a += len; pm.getSegment(a, len, seg, true); pm.getSegment(0f, h, seg, true) }
        c.drawPath(seg, p)
    }

    override fun draw(c: Canvas) {
        if (len <= 0f) return
        val h = (((head % 1f) + 1f) % 1f) * len
        val tail = len * (0.12f + 0.10f * speed)   // a longer streak when it is fast
        // soft glow under the front part
        glow.strokeWidth = Ui.dp(5f)
        glow.color = col(128, 0f)
        piece(h, tail * 0.45f, glow, c)
        // the tail: stacked pieces, the longer ones fainter; the colour runs through the rainbow behind the head
        for (i in STEPS downTo 1) {
            val f = i.toFloat() / STEPS
            line.color = col(((1f - f) * 0.22f * 255f + 10f).toInt(), f * 300f)
            piece(h, tail * f, line, c)
        }
        // the bright head
        line.color = col(255, 0f)
        piece(h, tail * 0.12f, line, c)
        glow.strokeWidth = Ui.dp(6f)
        glow.color = col(200, 20f)
        piece(h, tail * 0.07f, glow, c)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        private const val LAP_MS = 6000L
        private const val STEPS = 28
        private const val EASE = 0.8f
        private const val HUE_LAP_MS = 4000L

        /** Puts the running line on [box] (corner radius in dp, same as the box's own corners). */
        fun attach(box: View, radiusDp: Float) {
            val beam = BorderBeam(Ui.dp(radiusDp))
            box.overlay.add(beam)
            box.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ -> beam.setBounds(0, 0, v.width, v.height) }
            box.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) { if (!beam.anim.isStarted) beam.anim.start() }
                override fun onViewDetachedFromWindow(v: View) { beam.anim.cancel() }
            })
            if (box.isAttachedToWindow) beam.anim.start()
        }
    }
}
