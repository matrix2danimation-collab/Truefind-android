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


@SuppressLint("ViewConstructor")
internal class ApprovedWelcomeStep(ctx: Context, private val page: WelcomePage) : WelcomeStep(ctx) {
    private val artwork = MovingWelcomeArt(ctx).apply {
        contentDescription = "True Find. Make your first true friend. Real voices. Real conversations. Anytime."
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
    }
    private val start = android.widget.TextView(ctx).apply {
        text = "Get started  ↗"
        gravity = android.view.Gravity.CENTER
        setTextColor(Color.WHITE)
        setTypeface(android.graphics.Typeface.DEFAULT_BOLD)
        background = android.graphics.drawable.GradientDrawable().apply {
            setColor(Color.BLACK)
            cornerRadius = 1000f
        }
        contentDescription = "Get started"
        isFocusable = true
        isEnabled = false
        setOnClickListener { if (isEnabled) page.go("login") }
    }
    private val footer = android.widget.TextView(ctx).apply {
        text = "Safe & Private"
        gravity = android.view.Gravity.CENTER
        setTextColor(0xff555967.toInt())
    }
    private var scale = 1f
    private var originX = 0
    private var originY = 0

    init {
        setBackgroundColor(0xfff3f3fc.toInt())
        addView(artwork)
        addView(start)
        addView(footer)
    }

    override fun setLive(v: Boolean) { start.isEnabled = v; artwork.active(v) }
    override fun appVisible(v: Boolean) { artwork.active(v && start.isEnabled) }
    override fun dispose() { artwork.active(false) }

    private fun px(n: Int) = (n * scale).roundToInt()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = View.MeasureSpec.getSize(widthMeasureSpec)
        val h = View.MeasureSpec.getSize(heightMeasureSpec)
        scale = min(w / 1152f, h / 1870f)
        originX = (w - px(1152)) / 2
        originY = (h - px(1870)) / 2
        fun exact(n: Int) = View.MeasureSpec.makeMeasureSpec(px(n).coerceAtLeast(0), View.MeasureSpec.EXACTLY)
        artwork.measure(exact(1152), exact(1590))
        start.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 42f * scale)
        footer.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, 27f * scale)
        start.measure(exact(768), exact(130))
        footer.measure(exact(1152), exact(70))
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val artY = originY + px(0)
        artwork.layout(originX, artY, originX + artwork.measuredWidth, artY + artwork.measuredHeight)
        val bx = originX + px(192)
        val by = originY + px(1632)
        footer.layout(originX, originY + px(1786), originX + footer.measuredWidth, originY + px(1786) + footer.measuredHeight)
        start.layout(bx, by, bx + start.measuredWidth, by + start.measuredHeight)
    }
}

/** Original brand and text stay fixed. All six portraits share one phase, with no mockup border. */
private class MovingWelcomeArt(ctx: Context) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val scene = motionAsset(ctx, "still")
    private val portraits = List(6) { motionAsset(ctx, "face$it") }
    private val xs = intArrayOf(500,70,395,680,206,674)
    private val ys = intArrayOf(265,460,618,636,900,1017)
    private val period = 1f
    private var offset = 0f
    private var playing = false
    private var animator: ValueAnimator? = null
    private var tapAnimation: ValueAnimator? = null
    private var pressId = -1
    private var pressAmount = 0f
    private val hit = ArrayList<Pair<Int, RectF>>()

    fun active(v: Boolean) {
        playing = v
        if (!v) { animator?.cancel(); animator = null; tapAnimation?.cancel(); pressAmount = 0f; return }
        if (!isAttachedToWindow || animator != null) return
        if (android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f) return
        animator = ValueAnimator.ofFloat(offset, offset + period).apply {
            duration = 6000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { offset = (it.animatedValue as Float) % period; invalidate() }
            start()
        }
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (playing) active(true) }
    override fun onDetachedFromWindow() { animator?.cancel(); animator = null; tapAnimation?.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        if (width == 0 || height == 0) return
        canvas.save()
        canvas.scale(width / 1152f, height / 1590f)
        canvas.drawBitmap(scene, 0f, 0f, paint)
        hit.clear()
        val phase = offset * Math.PI * 2
        val dx = 8f * kotlin.math.sin(phase).toFloat()
        val dy = 13f * kotlin.math.cos(phase).toFloat()
        for (id in portraits.indices) {
            val avatar = portraits[id]
            val left = xs[id] + dx
            val top = ys[id] - 115f + dy
            val rect = RectF(left, top, left + avatar.width, top + avatar.height)
            hit.add(id to rect)
            val k = if (id == pressId) 1f - .055f * pressAmount else 1f
            canvas.save()
            canvas.scale(k, k, rect.centerX(), rect.centerY())
            canvas.drawBitmap(avatar, null, rect, paint)
            canvas.restore()
        }
        canvas.restore()
    }

    private fun bounce(to: Float) {
        tapAnimation?.cancel()
        tapAnimation = ValueAnimator.ofFloat(pressAmount, to).apply {
            duration = if (to == 1f) 150L else 260L
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener { pressAmount = it.animatedValue as Float; invalidate() }
            start()
        }
    }
    override fun performClick(): Boolean { super.performClick(); return true }
    override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
        when (event.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                if (!playing || width == 0 || height == 0) return false
                val x = event.x * 1152f / width
                val y = event.y * 1590f / height
                val found = hit.lastOrNull { it.second.contains(x, y) } ?: return false
                pressId = found.first; bounce(1f); return true
            }
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                bounce(0f); if (event.actionMasked == android.view.MotionEvent.ACTION_UP) performClick(); return true
            }
            else -> return pressId >= 0
        }
    }
}

private fun motionAsset(ctx: Context, name: String): Bitmap =
    ctx.assets.open("login/motion/$name.webp").use { stream ->
        checkNotNull(BitmapFactory.decodeStream(stream)).apply { density = Bitmap.DENSITY_NONE }
    }

internal class SeatedLoginArt(ctx: Context) : ImageView(ctx) {
    init {
        adjustViewBounds = true
        scaleType = ScaleType.FIT_CENTER
        setImageBitmap(motionAsset(ctx, "chair"))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    fun play(@Suppress("UNUSED_PARAMETER") enabled: Boolean) = Unit
}
