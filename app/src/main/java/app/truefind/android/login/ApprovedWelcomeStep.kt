package app.truefind.android.login

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.LinearInterpolator
import android.widget.ImageView
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Welcome (Get Started), the owner's picture "1000084988" (21 Dec 2026) fitted to the whole phone screen:
 * the TRUEFIND name on top, the title, line, black "Get started" and the safe line pinned to the bottom, one soft
 * lavender / mint page behind everything (no gap at the top or bottom on any phone). Between them the connected
 * profiles move together from right to left, the same motion as before (one strip, 20.8 s a round, endless);
 * a tap on a face pops it a little. All sizes are the picture's own (941 wide), scaled to the phone's width.
 */
@SuppressLint("ViewConstructor")
internal class ApprovedWelcomeStep(ctx: Context, private val page: WelcomePage) : WelcomeStep(ctx) {
    private val screen = WelcomeScreenView(ctx)
    private val start = android.widget.Button(ctx).apply {
        background = null
        stateListAnimator = null
        contentDescription = "Get started"
        isEnabled = false
        setOnClickListener { if (isEnabled) page.go("login") }
        setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> screen.pressButton(true)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> screen.pressButton(false)
            }
            false
        }
    }

    init {
        screen.contentDescription = "True Find. Live Voice Rooms. Real Indian Friends. Instant Connect. " +
            "Make your FIRST TRUE friend. Real voices. Real conversations. Anytime. Safe & Private. Verified creators."
        setBackgroundColor(WelcomeScreenView.BASE)
        addView(screen)
        addView(start)
    }

    override fun setLive(v: Boolean) { start.isEnabled = v; screen.active(v) }
    override fun appVisible(v: Boolean) { screen.active(v && start.isEnabled) }
    override fun dispose() { setLive(false) }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = View.MeasureSpec.getSize(widthMeasureSpec)
        val h = View.MeasureSpec.getSize(heightMeasureSpec)
        fun exact(n: Int) = View.MeasureSpec.makeMeasureSpec(n, View.MeasureSpec.EXACTLY)
        screen.measure(exact(w), exact(h))
        val b = screen.buttonRect(w, h)
        start.measure(exact(b.width().roundToInt()), exact(b.height().roundToInt()))
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        screen.layout(0, 0, r - l, b - t)
        val rect = screen.buttonRect(r - l, b - t)
        start.layout(rect.left.roundToInt(), rect.top.roundToInt(), rect.left.roundToInt() + start.measuredWidth, rect.top.roundToInt() + start.measuredHeight)
    }
}

private class WelcomeScreenView(ctx: Context) : View(ctx) {
    companion object {
        const val BASE = 0xfff5f3fc.toInt()
        // the picture's measures (941 × 1672; its phone page runs from y 95 under the clock to y 1630 above the home bar)
        const val REF_W = 941f
        const val REF_TOP = 95f
        const val REF_BOTTOM = 1630f
        const val STRIP_K = 0.816f           // the moving strip's size in the picture
        const val STRIP_TOP = 208f
        const val STRIP_BOTTOM = 1117f
        const val STRIP_SHOWN = 1153f        // how much of the strip the picture shows across
        const val MAX_GROW = 1.2f
        private val INK = 0xff121826.toInt()
        private val PURPLE = 0xff5b1fc4.toInt()
        private val LOGO_INK = 0xff22105a.toInt()
        private val LOGO_ICON = 0xff5f22c4.toInt()
        private val SUB = 0xff2b3240.toInt()
        private val FOOT = 0xff6b7686.toInt()
    }

    private fun font(name: String, fallback: Typeface): Typeface = try {
        Typeface.createFromAsset(context.assets, "fonts/$name")
    } catch (e: Exception) { fallback }
    private val fBlack = font("PlusJakartaSans-ExtraBold.ttf", Typeface.DEFAULT_BOLD)
    private val fBold = font("PlusJakartaSans-Bold.ttf", Typeface.DEFAULT_BOLD)
    private val fMedium = font("TrueFindSans-Medium.ttf", Typeface.DEFAULT)
    private val fRegular = font("TrueFindSans-Regular.ttf", Typeface.DEFAULT)

    // ── the moving profiles (unchanged motion) ──
    private val bmp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val multiply = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY) }
    private val strip = motionAsset(ctx, "connected")
    private val more = listOf(2, 3, 4, 7, 10, 11).map { motionAsset(ctx, "profile$it") }
    private val shapes = listOf(
        intArrayOf(508,405,524,357,551,328,571,314,596,283,635,274,675,275,711,291,739,321,757,349,789,374,805,404,805,456,788,487,751,514,712,549,656,589,593,594,553,578,519,541,510,474),
        intArrayOf(84,571,109,524,145,506,178,476,210,468,252,473,291,492,312,524,326,569,360,600,375,638,375,674,353,709,310,740,194,778,141,783,102,766,77,721),
        intArrayOf(399,726,407,685,438,661,464,654,476,632,505,621,534,628,550,654,587,665,614,688,618,737,591,800,552,848,519,862,476,858,438,826),
        intArrayOf(685,791,711,746,750,717,773,672,807,644,851,638,897,645,930,669,954,702,978,750,989,859,970,908,938,942,886,950,844,942,716,888,684,854),
        intArrayOf(212,1060,232,1011,275,977,294,966,311,940,334,930,362,906,410,914,442,905,477,921,499,951,512,969,565,989,595,1037,596,1102,566,1174,520,1259,454,1314,404,1324,347,1316,300,1278,265,1229,211,1115),
        intArrayOf(681,1133,699,1093,731,1067,754,1039,790,1023,829,1024,866,1040,889,1082,926,1100,954,1137,956,1195,924,1244,881,1277,834,1277,812,1295,806,1317,762,1320,724,1304,693,1267)
    ).map { p -> Path().apply { moveTo(p[0].toFloat(), p[1].toFloat()); for (i in 2 until p.size step 2) lineTo(p[i].toFloat(), p[i + 1].toFloat()); close() } }
    // centres and sizes are in the strip's space moved 255 down (as the old screen had them)
    private val centers = intArrayOf(657,432,225,625,509,742,836,794,403,1114,818,1171,
        1220,464,1580,767,1290,1045,1770,438,1840,1120,2070,747)
    private val sizes = intArrayOf(300,300,216,295,375,266,305,278,307,292,337,321)
    private var offset = 0f
    private var playing = false
    private var animator: ValueAnimator? = null
    private var tapAnimation: ValueAnimator? = null
    private var pressId = -1
    private var pressAmount = 0f
    private val hit = ArrayList<Pair<Int, RectF>>()

    // the layout for this size
    private var s = 1f
    private var unit = 1f
    private var stripLeft = 0f
    private var stripTop = 0f
    private var still: Bitmap? = null
    private var buttonDown = false

    fun active(v: Boolean) {
        playing = v
        if (!v) { animator?.cancel(); animator = null; tapAnimation?.cancel(); pressAmount = 0f; return }
        if (!isAttachedToWindow || animator != null) return
        if (android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f) return
        animator = ValueAnimator.ofFloat(offset, offset + 1f).apply {
            duration = 20800L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { offset = (it.animatedValue as Float) % 1f; invalidate() }
            start()
        }
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (playing) active(true) }
    override fun onDetachedFromWindow() { animator?.cancel(); animator = null; tapAnimation?.cancel(); super.onDetachedFromWindow() }

    fun pressButton(down: Boolean) { if (buttonDown != down) { buttonDown = down; invalidate() } }

    private fun scaleFor(w: Int, h: Int) = min(w / REF_W, h / (REF_BOTTOM - REF_TOP)).coerceAtLeast(0.001f)
    private fun leftFor(w: Int, sc: Float) = (w - REF_W * sc) / 2f
    private fun top(y: Float, sc: Float) = (y - REF_TOP) * sc
    private fun bottom(y: Float, h: Int, sc: Float) = h - (REF_BOTTOM - y) * sc

    /** the black "Get started" pill: wider (x 89–852) and 50% taller (153) than the picture (owner, 21 Dec 2026), kept to the phone's bottom */
    fun buttonRect(w: Int, h: Int): RectF {
        val sc = scaleFor(w, h); val l = leftFor(w, sc)
        return RectF(l + 89f * sc, bottom(1395f, h, sc), l + 852f * sc, bottom(1548f, h, sc))
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        s = scaleFor(w, h)
        val a = top(STRIP_TOP, s); val b = bottom(STRIP_BOTTOM, h, s)
        val natural = (STRIP_BOTTOM - STRIP_TOP) * s
        val grow = ((b - a) / natural).coerceIn(0.5f, MAX_GROW)
        unit = STRIP_K * s * grow
        stripTop = a + ((b - a) - strip.height * unit) / 2f
        stripLeft = (w - STRIP_SHOWN * unit) / 2f
        still?.recycle()
        still = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { drawStill(Canvas(it), w, h) }
    }

    /** the page, the name on top and the words + button at the bottom (drawn once) */
    private fun drawStill(c: Canvas, w: Int, h: Int) {
        c.drawColor(BASE)
        val g = Paint(Paint.ANTI_ALIAS_FLAG)
        fun glow(x: Float, y: Float, r: Float, col: Int) {
            g.shader = RadialGradient(x, y, r, intArrayOf(col, col and 0x00ffffff), null, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), g)
        }
        val big = maxOf(w, h).toFloat()
        glow(0f, 0f, big * .62f, 0xffebe5fd.toInt())
        glow(w.toFloat(), 0f, big * .55f, 0xffe4f3ec.toInt())
        glow(0f, h.toFloat(), big * .55f, 0xffe8f4f1.toInt())
        glow(w.toFloat(), h.toFloat(), big * .6f, 0xffe9e3fc.toInt())
        glow(w / 2f, h * .45f, w * .75f, 0xffffffff.toInt())
        g.shader = null

        val l = leftFor(w, s)
        val x = { v: Float -> l + v * s }
        val tp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
        fun fit(face: Typeface, text: String, width: Float): Float {
            tp.typeface = face; tp.textSize = 100f
            return 100f * width * s / tp.measureText(text)
        }

        // ── TRUEFIND (icon x 53–112, y 132–187; name x 129–307, baseline 172) ──
        val ic = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = LOGO_ICON; strokeCap = Paint.Cap.ROUND; strokeWidth = 5.4f * s }
        val bars = floatArrayOf(55.8f,151.6f,165.4f, 65.5f,143.5f,173.5f, 75.3f,133f,184f, 84.9f,147.3f,169f, 94.9f,140.4f,161f, 104.9f,151.6f,161f)
        for (i in bars.indices step 3) c.drawLine(x(bars[i]), top(bars[i + 1], s), x(bars[i]), top(bars[i + 2], s), ic)
        val bcx = x(99.9f); val bcy = top(174.7f, s)
        val badge = Path()
        val n = 9
        for (k in 0 until n * 2) {
            val ang = Math.PI * 2 * k / (n * 2) - Math.PI / 2
            val r = (if (k % 2 == 0) 12.6f else 10.6f) * s
            val px = bcx + (r * Math.cos(ang)).toFloat(); val py = bcy + (r * Math.sin(ang)).toFloat()
            if (k == 0) badge.moveTo(px, py) else badge.lineTo(px, py)
        }
        badge.close()
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 3.2f * s; strokeJoin = Paint.Join.ROUND }
        c.drawPath(badge, ring)
        c.drawPath(badge, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = LOGO_ICON; strokeJoin = Paint.Join.ROUND; style = Paint.Style.FILL_AND_STROKE; strokeWidth = 1.2f * s })
        val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 2.6f * s; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        c.drawPath(Path().apply { moveTo(bcx - 5f * s, bcy + .3f * s); lineTo(bcx - 1.6f * s, bcy + 3.6f * s); lineTo(bcx + 5.2f * s, bcy - 3.6f * s) }, tick)
        tp.typeface = fBold; tp.textSize = 100f
        val wTrue = tp.measureText("TRUE")
        tp.typeface = fMedium
        val wFind = tp.measureText("FIND")
        val logoSize = 100f * 178f * s / (wTrue + wFind)
        tp.color = LOGO_INK; tp.textSize = logoSize
        tp.typeface = fBold; c.drawText("TRUE", x(129f), top(172f, s), tp)
        tp.typeface = fMedium; c.drawText("FIND", x(129f) + wTrue * logoSize / 100f, top(172f, s), tp)

        // ── the title (line 1 x 199–742, baseline 1229; line 2 baseline 1304) ──
        val ts = fit(fBlack, "Make your FIRST", 543f)
        tp.typeface = fBlack; tp.textSize = ts
        fun two(a: String, ca: Int, b2: String, cb: Int, baseline: Float) {
            val wa = tp.measureText(a); val wb = tp.measureText(b2)
            val sx = x(470.5f) - (wa + wb) / 2f
            if (b2.endsWith(".")) {
                // Jakarta leaves a wide space before the full stop: close it up like the picture
                val core = b2.dropLast(1); val wc = tp.measureText(core); val wd = tp.measureText(".")
                val tight = wd * .35f
                val sx2 = x(470.5f) - (wa + wb - tight) / 2f
                tp.color = ca; c.drawText(a, sx2, baseline, tp)
                tp.color = cb; c.drawText(core, sx2 + wa, baseline, tp); c.drawText(".", sx2 + wa + wc - tight, baseline, tp)
                return
            }
            tp.color = ca; c.drawText(a, sx, baseline, tp)
            tp.color = cb; c.drawText(b2, sx + wa, baseline, tp)
        }
        two("Make your ", INK, "FIRST", PURPLE, bottom(1204f, h, s))
        two("TRUE", PURPLE, " friend.", INK, bottom(1279f, h, s))

        // ── the line (x 185–755, baseline 1366) ──
        val line = "Real voices. Real conversations. Anytime."
        tp.typeface = fRegular; tp.textSize = fit(fRegular, line, 570f); tp.color = SUB
        c.drawText(line, x(470f) - tp.measureText(line) / 2f, bottom(1341f, h, s), tp)

        // ── the safe line (lock + words, x 251–690, baseline 1581) ──
        // (never a number we can't show is true: "10,000+ live talks daily" stood here until 23 Dec 2026)
        val foot = "Safe & Private \u2022 Verified creators"
        tp.typeface = fRegular; tp.textSize = fit(fRegular, foot, 412f); tp.color = FOOT
        val fw = tp.measureText(foot)
        val lockW = 15f * s; val gap = 12f * s
        val fx = x(470.5f) - (lockW + gap + fw) / 2f
        val fb = bottom(1592f, h, s)
        val lk = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = FOOT }
        c.drawRoundRect(fx, fb - 13f * s, fx + lockW, fb + 1f * s, 2.6f * s, 2.6f * s, lk)
        lk.style = Paint.Style.STROKE; lk.strokeWidth = 2.4f * s
        c.drawArc(fx + 3f * s, fb - 22f * s, fx + lockW - 3f * s, fb - 8f * s, 180f, 180f, false, lk)
        c.drawLine(fx + 3f * s, fb - 15f * s, fx + 3f * s, fb - 12f * s, lk)
        c.drawLine(fx + lockW - 3f * s, fb - 15f * s, fx + lockW - 3f * s, fb - 12f * s, lk)
        c.drawText(foot, fx + lockW + gap, fb, tp)
    }

    private fun drawButton(c: Canvas) {
        val r = buttonRect(width, height)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (buttonDown) 0xff2a2a33.toInt() else Color.BLACK }
        c.save()
        if (buttonDown) c.scale(.97f, .97f, r.centerX(), r.centerY())
        c.drawRoundRect(r, r.height() / 2f, r.height() / 2f, p)
        val tp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = fMedium; color = Color.WHITE; textSize = 100f }
        val label = "Get started"
        tp.textSize = 100f * 168f * s / tp.measureText(label)   // "Get started" x 360–528
        val tw = tp.measureText(label)
        val aw = 22f * s; val gap = 23f * s
        val sx = r.centerX() - (tw + gap + aw) / 2f
        val base = r.centerY() + 11f * s
        c.drawText(label, sx, base, tp)
        val ap = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 3f * s; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        val ax = sx + tw + gap; val ay = base
        c.drawLine(ax, ay, ax + aw, ay - aw, ap)
        c.drawPath(Path().apply { moveTo(ax + 5f * s, ay - aw); lineTo(ax + aw, ay - aw); lineTo(ax + aw, ay - aw + 17f * s) }, ap)
        c.restore()
    }

    override fun onDraw(canvas: Canvas) {
        if (width == 0 || height == 0) return
        still?.let { canvas.drawBitmap(it, 0f, 0f, null) }
        // the strip is white where it is empty: multiplied onto the page, only the faces, lines and tags show
        canvas.save()
        canvas.clipRect(0f, stripTop, width.toFloat(), stripTop + strip.height * unit)
        canvas.translate(stripLeft, stripTop)
        canvas.scale(unit, unit)
        val travel = offset * strip.width
        canvas.translate(-travel, -255f)
        val visible = (width - stripLeft) / unit
        val copies = ceil((visible + travel) / strip.width).toInt()
        for (copy in -1..copies) canvas.drawBitmap(strip, copy * strip.width.toFloat(), 255f, multiply)
        hit.clear()
        val from = -stripLeft / unit
        for (copy in -1..copies) {
            val origin = copy * strip.width.toFloat()
            for (id in sizes.indices) {
                val px = origin + centers[id * 2]
                val py = centers[id * 2 + 1].toFloat()
                val r = sizes[id] / 2f
                val local = px - travel
                if (local < from - r * 1.12f || local > visible + r * 1.12f) continue
                hit.add(id to RectF(stripLeft + (local - r) * unit, stripTop + (py - 255f - r) * unit, stripLeft + (local + r) * unit, stripTop + (py - 255f + r) * unit))
                if (id != pressId || pressAmount <= 0f) continue
                canvas.save()
                val k = 1f + .085f * pressAmount
                canvas.scale(k, k, px, py)
                if (id < shapes.size) {
                    canvas.translate(origin, 0f)
                    canvas.clipPath(shapes[id])
                    canvas.drawBitmap(strip, 0f, 255f, bmp)
                } else {
                    canvas.drawBitmap(more[id - 6], null, RectF(px - r, py - r, px + r, py + r), bmp)
                }
                canvas.restore()
            }
        }
        canvas.restore()
        drawButton(canvas)
    }

    private var downX = 0f
    private var downY = 0f
    private var pendingId = -1
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    override fun performClick(): Boolean {
        super.performClick()
        if (pendingId < 0) return false
        tapAnimation?.cancel()
        pressId = pendingId
        tapAnimation = ValueAnimator.ofFloat(0f, 1f, 0f).apply {
            duration = 410L
            addUpdateListener { pressAmount = it.animatedValue as Float; invalidate() }
            start()
        }
        return true
    }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!playing || width == 0 || height == 0) return false
                downX = event.x; downY = event.y
                pendingId = hit.lastOrNull {
                    val rc = it.second
                    val dx = downX - rc.centerX(); val dy = downY - rc.centerY()
                    dx * dx + dy * dy <= rc.width() * rc.width() * .25f
                }?.first ?: -1
                return pendingId >= 0
            }
            MotionEvent.ACTION_MOVE -> if (abs(event.x - downX) > slop || abs(event.y - downY) > slop) pendingId = -1
            MotionEvent.ACTION_UP -> { if (playing && pendingId >= 0) performClick(); pendingId = -1 }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> pendingId = -1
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
