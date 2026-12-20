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
    private val artwork = object : View(ctx) {
        // Exclude the captured system bars, retaining the original artwork pixels.
        private val picture = ctx.assets.open("login/welcome-4988.webp.b64").use { input ->
            val bytes = android.util.Base64.decode(input.readBytes(), android.util.Base64.DEFAULT)
            val source = checkNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
            Bitmap.createBitmap(source, 0, 84, 864, 1404)
        }
        private val filter = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val black = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
        override fun onDraw(canvas: Canvas) {
            canvas.save()
            canvas.translate(leftInset, 0f)
            canvas.scale(fit, fit)
            canvas.drawBitmap(picture, Rect(0, 0, 864, 116), RectF(0f, 0f, 864f, 116f), filter)
            canvas.translate(0f, height / fit - 449f)
            // Source coordinates exclude the original 84 px status area.
            canvas.drawBitmap(picture, Rect(0, 956, 864, 1209), RectF(0f, 0f, 864f, 253f), filter)
            canvas.drawBitmap(picture, Rect(0, 1330, 864, 1398), RectF(0f, 253f, 864f, 321f), filter)
            canvas.drawBitmap(picture, Rect(0, 1398, 864, 1404), RectF(0f, 321f, 864f, 449f), filter)
            canvas.drawRoundRect(98f, 321f, 766f, 429f, 54f, 54f, black)
            // Keep the approved lettering and arrow together, with no stretching.
            canvas.drawBitmap(picture, Rect(314, 1251, 550, 1301), RectF(302.2f, 347.5f, 561.8f, 402.5f), filter)
            canvas.restore()
        }
    }
    private val motion = MovingWelcomeArt(ctx)
    private val start = android.widget.Button(ctx).apply {
        background = null
        stateListAnimator = null
        contentDescription = "Get started"
        isEnabled = false
        setOnClickListener { if (isEnabled) page.go("login") }
    }
    private var fit = 1f
    private var leftInset = 0f
    private var motionTop = 0

    init {
        artwork.contentDescription = "True Find. Live Voice Rooms. Real Indian Friends. Instant Connect. " +
            "Make your FIRST TRUE friend. Real voices. Real conversations. Anytime. Safe & Private. 10,000+ live talks daily."
        setBackgroundColor(0xfff6f5fc.toInt())
        addView(artwork)
        addView(motion)
        addView(start)
    }

    override fun setLive(v: Boolean) { start.isEnabled = v; motion.active(v) }
    override fun appVisible(v: Boolean) { motion.active(v && start.isEnabled) }
    override fun dispose() { setLive(false) }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = View.MeasureSpec.getSize(widthMeasureSpec)
        val h = View.MeasureSpec.getSize(heightMeasureSpec)
        fit = min(w / 864f, h / 1404f).coerceAtLeast(0.001f)
        leftInset = (w - 864f * fit) / 2
        motionTop = (116 * fit).roundToInt()
        fun exact(n: Int) = View.MeasureSpec.makeMeasureSpec(n, View.MeasureSpec.EXACTLY)
        artwork.measure(exact(w), exact(h))
        motion.measure(exact(w), exact((h - motionTop - (449 * fit).roundToInt()).coerceAtLeast(0)))
        val target = maxOf((108 * fit).roundToInt(), (48 * resources.displayMetrics.density).roundToInt())
        start.measure(exact((668 * fit).roundToInt()), exact(min(h, target)))
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        artwork.layout(0, 0, r - l, b - t)
        motion.layout(0, motionTop, motion.measuredWidth, motionTop + motion.measuredHeight)
        val x = (r - l - start.measuredWidth) / 2
        val y = (b - t - (74 * fit).roundToInt() - start.measuredHeight / 2).coerceIn(0, b - t - start.measuredHeight)
        start.layout(x, y, x + start.measuredWidth, y + start.measuredHeight)
    }
}

private class MovingWelcomeArt(ctx: Context) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private val strip = motionAsset(ctx, "connected")
    private val more = listOf(2,3,4,7,10,11).map { motionAsset(ctx, "profile$it") }
    private val shapes = listOf(
        intArrayOf(508,405,524,357,551,328,571,314,596,283,635,274,675,275,711,291,739,321,757,349,789,374,805,404,805,456,788,487,751,514,712,549,656,589,593,594,553,578,519,541,510,474),
        intArrayOf(84,571,109,524,145,506,178,476,210,468,252,473,291,492,312,524,326,569,360,600,375,638,375,674,353,709,310,740,194,778,141,783,102,766,77,721),
        intArrayOf(399,726,407,685,438,661,464,654,476,632,505,621,534,628,550,654,587,665,614,688,618,737,591,800,552,848,519,862,476,858,438,826),
        intArrayOf(685,791,711,746,750,717,773,672,807,644,851,638,897,645,930,669,954,702,978,750,989,859,970,908,938,942,886,950,844,942,716,888,684,854),
        intArrayOf(212,1060,232,1011,275,977,294,966,311,940,334,930,362,906,410,914,442,905,477,921,499,951,512,969,565,989,595,1037,596,1102,566,1174,520,1259,454,1314,404,1324,347,1316,300,1278,265,1229,211,1115),
        intArrayOf(681,1133,699,1093,731,1067,754,1039,790,1023,829,1024,866,1040,889,1082,926,1100,954,1137,956,1195,924,1244,881,1277,834,1277,812,1295,806,1317,762,1320,724,1304,693,1267)
    ).map { points ->
        android.graphics.Path().apply {
            moveTo(points[0].toFloat(),points[1].toFloat())
            for (i in 2 until points.size step 2) lineTo(points[i].toFloat(),points[i+1].toFloat())
            close()
        }
    }
    private val centers = intArrayOf(657,432,225,625,509,742,836,794,403,1114,818,1171,
        1220,464,1580,767,1290,1045,1770,438,1840,1120,2070,747)
    private val sizes = intArrayOf(300,300,216,295,375,266,305,278,307,292,337,321)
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
            duration = 20800L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { offset = (it.animatedValue as Float) % period; invalidate() }
            start()
        }
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (playing) active(true) }
    override fun onDetachedFromWindow() { animator?.cancel(); animator = null; tapAnimation?.cancel(); super.onDetachedFromWindow() }

    private val tint = Paint().apply {
        xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.MULTIPLY)
    }
    override fun onSizeChanged(w: Int,h: Int,oldw: Int,oldh: Int) {
        super.onSizeChanged(w,h,oldw,oldh)
        if (h > 0) tint.shader = android.graphics.LinearGradient(0f,0f,w.toFloat(),h.toFloat(),
            intArrayOf(0xffedeaff.toInt(),0xfff0faf6.toInt(),Color.WHITE,0xfff5f3ff.toInt()),
            null,android.graphics.Shader.TileMode.CLAMP)
    }
    override fun onDraw(canvas: Canvas) {
        if (width == 0 || height == 0) return
        canvas.save()
        val unit = height.toFloat() / strip.height
        val visible = width / unit
        val copies = kotlin.math.ceil(visible / strip.width).toInt()
        canvas.drawColor(Color.WHITE)
        canvas.scale(unit, unit)
        hit.clear()
        val travel = offset * strip.width
        canvas.translate(-travel, -255f)
        for (copy in 0..copies) {
            val origin = copy * strip.width.toFloat()
            canvas.drawBitmap(strip, origin, 255f, paint)
        }
        for (copy in 0..copies) {
            val origin = copy * strip.width.toFloat()
            for (id in sizes.indices) {
                val x = origin + centers[id * 2]
                val y = centers[id * 2 + 1].toFloat()
                val r = sizes[id] / 2f
                val local = x - travel
                if (local < -r * 1.12f || local > visible + r * 1.12f) continue
                hit.add(id to RectF(local-r,y-255f-r,local+r,y-255f+r))
                if (id != pressId || pressAmount <= 0f) continue
                canvas.save()
                val k = 1f + .085f * pressAmount
                canvas.scale(k,k,x,y)
                if (id < shapes.size) {
                    canvas.translate(origin,0f)
                    canvas.clipPath(shapes[id])
                    canvas.drawBitmap(strip,0f,255f,paint)
                } else {
                    canvas.drawBitmap(more[id-6],null,RectF(x-r,y-r,x+r,y+r),paint)
                }
                canvas.restore()
            }
        }
        canvas.restore()
        canvas.drawRect(0f,0f,width.toFloat(),height.toFloat(),tint)
    }

    private var downX = 0f
    private var downY = 0f
    private var pendingId = -1
    private val slop = android.view.ViewConfiguration.get(ctx).scaledTouchSlop
    override fun performClick(): Boolean {
        super.performClick()
        if (pendingId < 0) return false
        tapAnimation?.cancel()
        pressId = pendingId
        tapAnimation = ValueAnimator.ofFloat(0f,1f,0f).apply {
            duration = 410L
            addUpdateListener { pressAmount = it.animatedValue as Float; invalidate() }
            start()
        }
        return true
    }
    override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
        when (event.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                if (!playing || width == 0 || height == 0) return false
                downX = event.x
                downY = event.y
                pendingId = hit.lastOrNull {
                    val rect = it.second
                    val dx = downX * strip.height / height - rect.centerX()
                    val dy = downY * strip.height / height - rect.centerY()
                    dx*dx + dy*dy <= rect.width()*rect.width()*.25f
                }?.first ?: -1
                return pendingId >= 0
            }
            android.view.MotionEvent.ACTION_MOVE -> if (kotlin.math.abs(event.x-downX) > slop ||
                kotlin.math.abs(event.y-downY) > slop) pendingId = -1
            android.view.MotionEvent.ACTION_UP -> {
                if (playing && pendingId >= 0) performClick()
                pendingId = -1
            }
            android.view.MotionEvent.ACTION_CANCEL, android.view.MotionEvent.ACTION_POINTER_DOWN -> pendingId = -1
        }
        return true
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
