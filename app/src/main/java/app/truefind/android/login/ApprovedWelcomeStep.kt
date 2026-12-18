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
        start.setImageBitmap(motionAsset(ctx, "button"))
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
        scale = min(w / 720f, h / 1600f)
        originX = (w - px(720)) / 2
        originY = (h - px(1672)) / 2
        fun exact(n: Int) = View.MeasureSpec.makeMeasureSpec(px(n).coerceAtLeast(0), View.MeasureSpec.EXACTLY)
        artwork.measure(exact(720), exact(1425))
        start.measure(exact(625), exact(113))
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val artY = originY + px(0)
        artwork.layout(originX, artY, originX + artwork.measuredWidth, artY + artwork.measuredHeight)
        val bx = originX + px(48)
        val by = originY + px(1432)
        start.layout(bx, by, bx + start.measuredWidth, by + start.measuredHeight)
    }
}

/** Original brand and text stay fixed. Each approved avatar loops independently, with no mockup border. */
private class MovingWelcomeArt(ctx: Context) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val logo = motionAsset(ctx, "logo")
    private val copy = motionAsset(ctx, "copy_bold_lower")
    private val portraits = List(12) { motionAsset(ctx, "profile$it") }
    private val centers = intArrayOf(180,552,965,1320,15,415,735,1130,370,750,1110,1460)
    private val tops = intArrayOf(278,118,182,232,510,382,425,485,675,795,735,735)
    private val period = 1660f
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
            duration = 24000L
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
        canvas.scale(width / 720f, height / 1425f)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(logo, 0f, 0f, paint)
        hit.clear()
        for (id in portraits.indices) {
            val avatar = portraits[id]
            val x = (centers[id] - offset + period) % period
            for (center in floatArrayOf(x, x - period)) {
                val left = center - avatar.width / 2f
                if (left >= 720f || left + avatar.width <= 0f) continue
                val top = tops[id].toFloat()
                val rect = RectF(left, top, left + avatar.width, top + avatar.height)
                hit.add(id to rect)
                val press = if (id == pressId) pressAmount else 0f
                canvas.save()
                canvas.translate(0f, 11f * press)
                canvas.scale(1f - .1f * press, 1f - .1f * press, center, rect.centerY())
                canvas.drawBitmap(avatar, null, rect, paint)
                canvas.restore()
            }
        }
        canvas.drawBitmap(copy, 0f, 1150f, paint)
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
                val x = event.x * 720f / width
                val y = event.y * 1425f / height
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
    private val frames = motionAsset(ctx, "gesture")
    private val source = Rect()
    private val dest = RectF(205f,196f,365f,376f)
    private val brush = Paint(Paint.FILTER_BITMAP_FLAG)
    private var frameIndex = 12
    private val wave = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2800L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            val next = (12 + 12 * kotlin.math.sin(it.animatedFraction * Math.PI * 2)).roundToInt()
            if (frameIndex != next) { frameIndex = next; invalidate() }
        }
    }
    init {
        adjustViewBounds = true
        scaleType = ScaleType.FIT_CENTER
        setImageBitmap(motionAsset(ctx, "seated"))
        contentDescription = "TrueFind. Login with Mobile. Enter your mobile number and OTP to continue."
    }
    fun play(enabled: Boolean) {
        if (enabled && isAttachedToWindow) {
            if (!wave.isStarted) wave.start()
        } else wave.cancel()
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); play(windowVisibility == VISIBLE) }
    override fun onDetachedFromWindow() { wave.cancel(); super.onDetachedFromWindow() }
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val x = frameIndex % 5 * 160
        val y = frameIndex / 5 * 180
        source.set(x,y,x+160,y+180)
        canvas.save()
        canvas.concat(imageMatrix)
        canvas.drawBitmap(frames, source, dest, brush)
        canvas.restore()
    }
}
