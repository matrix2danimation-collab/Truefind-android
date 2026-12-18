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

/** Original brand and text stay fixed. Each approved avatar loops independently, with no mockup border. */
private class MovingWelcomeArt(ctx: Context) : View(ctx) {
    var picture: Bitmap? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val logo = Rect(48, 15, 265, 65)
    private val copy = Rect(42, 935, 735, 1244)
    private val target = RectF()
    private val clip = android.graphics.Path()
    private val names = app.truefind.android.TrueFindArt.people
    private val portraits = names.map { name ->
        runCatching {
            val path = app.truefind.android.TrueFindArt.sourcePath(app.truefind.android.TrueFindArt.path(name))
            app.truefind.android.TrueFindArt.originalDetail(app.truefind.android.TrueFindArt.path(name)) ?: ctx.assets.open(path).use { BitmapFactory.decodeStream(it) }
        }.getOrNull()
    }
    private val order = listOf(6, 8, 0, 10, 4, 2, 1, 7, 5, 9, 3, 11)
    private val period = 1860f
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
            duration = 48000L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { offset = (it.animatedValue as Float) % period; invalidate() }
            start()
        }
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (playing) active(true) }
    override fun onDetachedFromWindow() { animator?.cancel(); animator = null; tapAnimation?.cancel(); super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        val image = picture ?: return
        if (width == 0 || height == 0) return
        canvas.save()
        canvas.scale(width / 779f, height / 1244f)
        canvas.drawColor(Color.WHITE)
        hit.clear()
        canvas.save()
        canvas.clipRect(0f, 80f, 779f, 922f)
        for (i in order.indices) {
            val id = order[i]
            val avatar = portraits.getOrNull(id) ?: continue
            val lane = i / 6
            val p = i % 6
            val size = if (lane == 0) (if (p % 3 == 1) 222f else 292f) else (if (p % 3 == 0) 340f else 270f)
            val base = p * 310f + (if (lane == 0) 35f else -95f)
            val x = ((base - offset) % period + period) % period
            val y = if (lane == 0) 100f + (p % 3) * 45f else 510f + (p % 2) * 70f
            for (left in floatArrayOf(x, x - period)) {
                if (left > 779f || left + size < 0f) continue
                val r = RectF(left, y, left + size, y + size)
                hit.add(id to RectF(r))
                val press = if (id == pressId) pressAmount else 0f
                canvas.save()
                canvas.translate(0f, 19f * press)
                canvas.scale(1f - 0.10f * press, 1f - 0.10f * press, r.centerX(), r.centerY())
                clip.reset()
                clip.addOval(r, android.graphics.Path.Direction.CW)
                canvas.clipPath(clip)
                canvas.drawBitmap(avatar, null, r, paint)
                canvas.restore()
            }
        }
        canvas.restore()
        target.set(logo.left.toFloat(), logo.top.toFloat(), logo.right.toFloat(), logo.bottom.toFloat())
        canvas.drawBitmap(image, logo, target, paint)
        target.set(copy.left.toFloat(), copy.top.toFloat(), copy.right.toFloat(), copy.bottom.toFloat())
        canvas.drawBitmap(image, copy, target, paint)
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
                val x = event.x * 779f / width
                val y = event.y * 1244f / height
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
