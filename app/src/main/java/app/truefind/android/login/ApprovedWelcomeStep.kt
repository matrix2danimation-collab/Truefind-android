package app.truefind.android.login

import android.annotation.SuppressLint
import android.content.Context
import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.animation.LinearInterpolator
import android.graphics.BitmapFactory
import android.graphics.Color
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Owner-approved 18 Dec welcome artwork. The original WebP is packaged unchanged;
 * only the interior of its presentation mockup is drawn, without the outer phone
 * card, drop shadow or decorative watermark. The single native button opens
 * the existing number screen, leaving OTP, consent and signup unchanged.
 */
@SuppressLint("ViewConstructor")
internal class ApprovedWelcomeStep(ctx: Context, private val page: WelcomePage) : WelcomeStep(ctx) {
    private val artwork = MovingWelcomeArt(ctx).apply {
        contentDescription = "True Find. Make your first true friend. Real voices. Real conversations. Anytime."
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
    }
    private val start = ImageButton(ctx).apply {
        scaleType = ImageView.ScaleType.FIT_XY
        setPadding(0, 0, 0, 0)
        background = null
        contentDescription = "Get started"
        isFocusable = true
        isEnabled = false
        setOnClickListener { if (isEnabled) page.go("login") }
    }
    private var scale = 1f
    private var originX = 0
    private var originY = 0

    init {
        setBackgroundColor(Color.WHITE)
        val image = ctx.assets.open("login/approved_welcome.webp").use {
            checkNotNull(BitmapFactory.decodeStream(it))
        }
        // Source reference: 952 x 2048. The white screen panel is 779 x 1672.
        // Preserve exact pixels of logo, avatars, copy and button, with no extra mockup padding.
        artwork.picture = Bitmap.createBitmap(image, 138, 318, 779, 1244)
        start.setImageBitmap(Bitmap.createBitmap(image, 190, 1646, 676, 130))
        image.recycle()
        addView(artwork)
        addView(start)
    }

    override fun setLive(v: Boolean) { start.isEnabled = v; artwork.active(v) }
    override fun appVisible(v: Boolean) { artwork.active(v && start.isEnabled) }
    override fun dispose() { artwork.active(false) }

    private fun px(n: Int) = (n * scale).roundToInt()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = View.MeasureSpec.getSize(widthMeasureSpec)
        val h = View.MeasureSpec.getSize(heightMeasureSpec)
        scale = min(w / 779f, h / 1672f)
        originX = (w - px(779)) / 2
        originY = (h - px(1672)) / 2
        fun exact(n: Int) = View.MeasureSpec.makeMeasureSpec(px(n).coerceAtLeast(0), View.MeasureSpec.EXACTLY)
        artwork.measure(exact(779), exact(1244))
        start.measure(exact(676), exact(130))
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val artY = originY + px(64)
        artwork.layout(originX, artY, originX + artwork.measuredWidth, artY + artwork.measuredHeight)
        val bx = originX + px(52)
        val by = originY + px(1392)
        start.layout(bx, by, bx + start.measuredWidth, by + start.measuredHeight)
    }
}

/** Only the portrait collage moves; the approved logo, tagline and Get Started remain fixed. */
private class MovingWelcomeArt(ctx: Context) : View(ctx) {
    var picture: Bitmap? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val gallery = Rect(0, 0, 779, 922)
    private val copy = Rect(0, 922, 779, 1244)
    private val logo = Rect(44, 10, 270, 74)
    private val target = RectF()
    private var offset = 0f
    private var playing = false
    private var animator: ValueAnimator? = null

    fun active(v: Boolean) {
        playing = v
        if (!v) { animator?.cancel(); animator = null; return }
        if (!isAttachedToWindow || animator != null) return
        val enabled = android.provider.Settings.Global.getFloat(context.contentResolver,
            android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) != 0f
        if (!enabled) { offset = 0f; invalidate(); return }
        animator = ValueAnimator.ofFloat(0f, 779f).apply {
            duration = 14000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { offset = it.animatedValue as Float; invalidate() }
            start()
        }
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (playing) active(true) }
    override fun onDetachedFromWindow() { animator?.cancel(); animator = null; super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        val image = picture ?: return
        if (width == 0 || height == 0) return
        canvas.save()
        canvas.scale(width / 779f, height / 1244f)
        canvas.drawColor(Color.WHITE)
        canvas.save()
        canvas.clipRect(0f, 0f, 779f, 922f)
        for (i in 0..1) {
            val left = i * 779f - offset
            target.set(left, 0f, left + 779f, 922f)
            canvas.drawBitmap(image, gallery, target, paint)
            paint.color = Color.WHITE
            canvas.drawRect(left + logo.left, logo.top.toFloat(), left + logo.right, logo.bottom.toFloat(), paint)
        }
        canvas.restore()
        target.set(logo.left.toFloat(), logo.top.toFloat(), logo.right.toFloat(), logo.bottom.toFloat())
        canvas.drawBitmap(image, logo, target, paint)
        target.set(0f, 922f, 779f, 1244f)
        canvas.drawBitmap(image, copy, target, paint)
        canvas.restore()
    }
}
