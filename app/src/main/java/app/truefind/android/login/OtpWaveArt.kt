package app.truefind.android.login

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.sin

/** Animate only the raised wrist of the approved female actor while the OTP is requested. */
internal class OtpWaveArt(ctx: Context) : View(ctx) {
    private val image = OnboardingArt.bitmap(ctx, "female")
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    // Measured contour of the hand in the approved 580 x 605 crop.
    private val hand = Path().apply {
        moveTo(408f, 402f); lineTo(415f, 380f); lineTo(427f, 351f)
        lineTo(440f, 326f); lineTo(451f, 299f); lineTo(464f, 286f)
        lineTo(485f, 287f); lineTo(490f, 313f); lineTo(526f, 287f)
        lineTo(567f, 291f); lineTo(577f, 318f); lineTo(564f, 358f)
        lineTo(524f, 391f); lineTo(480f, 413f); lineTo(466f, 432f)
        lineTo(427f, 434f); close()
    }
    private var angle = 0f
    private var motion: ValueAnimator? = null
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    private fun startWave() {
        if (motion != null || !isAttachedToWindow || windowVisibility != VISIBLE) return
        val enabled = android.provider.Settings.Global.getFloat(context.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
        if (!enabled) return
        motion = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1800L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                val phase = it.animatedValue as Float
                angle = (sin(phase * Math.PI * 4.0) * 6.0).toFloat()
                invalidate()
            }
            start()
        }
    }
    private fun stopWave() { motion?.cancel(); motion = null; angle = 0f; invalidate() }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); startWave() }
    override fun onDetachedFromWindow() { stopWave(); super.onDetachedFromWindow() }
    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) startWave() else stopWave()
    }
    override fun onDraw(canvas: Canvas) {
        val b = image ?: return
        val s = minOf(width / b.width.toFloat(), height / b.height.toFloat())
        if (s <= 0f) return
        canvas.save()
        canvas.translate((width - b.width * s) / 2, (height - b.height * s) / 2)
        canvas.scale(s, s)
        canvas.drawBitmap(b, 0f, 0f, paint)
        if (angle != 0f) {
            paint.color = b.getPixel(0, 0)
            canvas.drawPath(hand, paint)
            canvas.save()
            canvas.rotate(angle, 445f, 426f)
            canvas.clipPath(hand)
            canvas.drawBitmap(b, 0f, 0f, paint)
            canvas.restore()
        }
        canvas.restore()
    }
}
