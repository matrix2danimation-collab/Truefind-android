package app.truefind.android

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import app.truefind.android.login.CssBox
import androidx.core.graphics.toColorInt
import androidx.core.graphics.withSave
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/** the three kinds of live rooms on Home's Live cards, in the order they stand */
enum class LiveKind(val title: String, val cta: String, val ctaColor: String, val top: String, val from: String, val to: String, val glow: String, val art: Int) {
    TALK("Live Talk", "Join Talk", "#1238CF", "#0B1E86", "#1238CF", "#3F86FF", "#8FC0FF", R.drawable.tf_live_talk),
    DANCE("Live Dance", if (LiveDanceScreen.SOON) "Open" else "Watch Live", "#D10056", "#8D0038", "#D10056", "#FF1F74", "#FF9CC3", R.drawable.tf_live_dance),
    SING("Live Singing", "Join Singing", "#04775A", "#00493A", "#04775A", "#17C48D", "#8FF0C4", R.drawable.tf_live_sing),
}

/**
 * Home's Live cards (owner, 22 Dec 2026, his pick 3 "Purple stage" of six): one wide card at a time — Live Talk
 * (blue) · Live Dance (pink) · Live Singing (green), since 28 Dec 2026 in the glitter look of his three pictures: deep colour to
 * bright, slanting light bands with gold dust, a glass sheen, a glowing edge, small stars — with the 3D friend standing a little out of the card's top, white
 * words and a white button; the next card peeks in at the right. They go round by themselves every 4 s and by a finger
 * either way; after a finger they wait 4 s. A tap opens that kind's rooms. [onFront] tells which kind is in front (the
 * faces under it change). (Before, the same morning: three black cards from his video.)
 */
@SuppressLint("ViewConstructor")
class LiveDeck(ctx: Context, private val m: Zm, private val onFront: (LiveKind) -> Unit, private val open: (LiveKind) -> Unit) : ViewGroup(ctx) {
    private val kinds = LiveKind.entries
    private val cards = kinds.map { LiveCard(ctx, it) }
    /** the place of the row: 0 = Talk in front, 1 = Dance, 2 = Singing, 3 = Talk again … */
    private var pos = 0f
    private var cardW = 0
    private var cardH = 0
    private var gap = 0
    private var front = -1
    private var mover: ValueAnimator? = null
    private var nextAt = 0L
    private var down = false
    private var dragging = false
    private var downX = 0f
    private var downY = 0f
    private var startPos = 0f
    private var tracker: VelocityTracker? = null
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private val dotP = Paint(Paint.ANTI_ALIAS_FLAG)

    init {
        setWillNotDraw(false)
        clipChildren = false
        cards.forEachIndexed { i, c ->
            addView(c)
            c.setOnClickListener { if (abs(rel(i)) < .5f) open(kinds[i]) else goTo(pos + rel(i)) }
            Ui.noPress(c)
        }
    }

    /** how many rooms of this kind are live now (null: not known yet) */
    fun setCount(k: LiveKind, n: Int?) = cards[k.ordinal].setCount(n)

    /** how far card [i] is from the front: −1.5 … 1.5 (the three stand in a circle) */
    private fun rel(i: Int): Float {
        var d = (i - pos) % 3f
        if (d > 1.5f) d -= 3f else if (d < -1.5f) d += 3f
        return d
    }

    override fun onMeasure(ws: Int, hs: Int) {
        val w = MeasureSpec.getSize(ws)
        cardW = (w * 351f / 411f).roundToInt()
        cardH = (cardW * 246f / 351f).roundToInt()
        gap = (w * 16f / 411f).roundToInt()
        for (c in cards) c.measure(MeasureSpec.makeMeasureSpec(cardW, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(cardH, MeasureSpec.EXACTLY))
        setMeasuredDimension(w, cardH + m.pi(DOTS))
    }
    override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val x = gap
        for (c in cards) {
            c.layout(x, 0, x + cardW, cardH)
        }
        place()
    }

    private fun place() {
        if (cardW == 0) return
        for (i in cards.indices) {
            cards[i].translationX = rel(i) * (cardW + gap)
        }
        val f = ((pos.roundToInt() % 3) + 3) % 3
        if (f != front) { front = f; onFront(kinds[f]) }
        invalidate()
    }
    override fun dispatchDraw(c: Canvas) {
        super.dispatchDraw(c)
        // the three dots: the front card's is a purple bar
        val y = cardH + m.px(17f)
        val step = m.px(18f); val r = m.px(3.5f)
        for (i in 0..2) {
            val on = (1f - abs(rel(i))).coerceIn(0f, 1f)
            val hw = r + m.px(5f) * on
            val x = width / 2f + (i - 1) * step
            dotP.color = androidx.core.graphics.ColorUtils.blendARGB(T36.TINT2, T36.PRI, on)
            c.drawRoundRect(x - hw, y - r, x + hw, y + r, r, r, dotP)
        }
    }

    // ── moving ──
    private fun goTo(target: Float) {
        mover?.cancel()
        rest()
        if (Lite.reducedMotion) { pos = wrap(target); place(); return }
        mover = ValueAnimator.ofFloat(pos, target).apply {
            duration = 520L
            interpolator = PathInterpolator(.22f, .8f, .24f, 1f)
            addUpdateListener { pos = it.animatedValue as Float; place() }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                private var cut = false
                override fun onAnimationCancel(a: android.animation.Animator) { cut = true }
                override fun onAnimationEnd(a: android.animation.Animator) { if (!cut) { pos = wrap(target); place() } }
            })
            start()
        }
    }
    private fun wrap(p: Float) = ((p % 3f) + 3f) % 3f

    /** wait a while before moving by itself again (a finger here, or on the faces under the cards) */
    fun rest() { nextAt = android.os.SystemClock.uptimeMillis() + EVERY }
    private val seen = android.graphics.Rect()
    private val auto = object : Runnable {
        override fun run() {
            if (!isAttachedToWindow) return
            val now = android.os.SystemClock.uptimeMillis()
            if (!isShown || windowVisibility != VISIBLE || !hasWindowFocus() || !getGlobalVisibleRect(seen) || seen.height() < cardH / 2) rest()
            else if (now >= nextAt && !down && !SpeedCheck.still && !Heat.rest) goTo((pos + 1f).roundToInt().toFloat())
            postDelayed(this, 250L)
        }
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); rest(); removeCallbacks(auto); if (!Lite.reducedMotion) postDelayed(auto, 250L) }
    override fun onDetachedFromWindow() {
        removeCallbacks(auto); mover?.cancel(); mover = null
        pos = wrap(pos.roundToInt().toFloat()); down = false; dragging = false
        super.onDetachedFromWindow()
    }

    // ── a finger ──
    override fun canScrollHorizontally(direction: Int) = true
    override fun onInterceptTouchEvent(e: MotionEvent): Boolean { track(e); return dragging }
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean { track(e); return true }
    private fun track(e: MotionEvent) {
        if (e.actionMasked == MotionEvent.ACTION_DOWN) { tracker?.recycle(); tracker = VelocityTracker.obtain() }
        // measured in the screen's own place, so the page moving under the finger does not count
        tracker?.addMovement(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                down = true; dragging = false
                downX = e.x; downY = e.y
                if (mover?.isRunning == true) { mover?.cancel(); dragging = true; parent?.requestDisallowInterceptTouchEvent(true) }
                startPos = pos
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = e.x - downX
                if (!dragging && abs(dx) > slop && abs(dx) > abs(e.y - downY)) {
                    dragging = true; downX = e.x; startPos = pos
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                if (dragging && cardW > 0) { pos = startPos + ((downX - e.x) / (cardW + gap).toFloat()).coerceIn(-1.2f, 1.2f); place() }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    tracker?.computeCurrentVelocity(1000)
                    val v = if (e.actionMasked == MotionEvent.ACTION_UP) tracker?.xVelocity ?: 0f else 0f
                    val from = startPos.roundToInt()
                    val moved = pos - startPos
                    val to = when {
                        abs(v) > m.px(320f) && (moved == 0f || sign(-v) == sign(moved)) -> from + sign(-v).toInt()
                        abs(moved) > .3f -> from + sign(moved).toInt()
                        else -> from
                    }
                    goTo(to.toFloat())
                } else if (mover?.isRunning != true && abs(pos - pos.roundToInt()) > .001f) goTo(pos.roundToInt().toFloat())   // caught on its way, let go
                tracker?.recycle(); tracker = null
                down = false; dragging = false
                rest()
            }
        }
    }

    // ═════════════════ one card ═════════════════

    /**
     * One card in the design's own measures (351 × 246; the coloured box starts 34 down, her head stands over it).
     * Smooth (owner, 22 Dec 2026: "हैंग ना हो"): the whole card — colours, shadow, lights, friend, words, button — is painted ONCE,
     * away from the main thread, into one picture for the graphics chip; a slide only moves that picture. Only the small
     * LIVE tag is drawn over it, and its dot blinks on the app's one clock for all dots ([Blink]).
     */
    private inner class LiveCard(ctx: Context, private val kind: LiveKind) : FrameLayout(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pic = Paint(Paint.FILTER_BITMAP_FLAG)
        private val tagP = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = Ui.bold; textSize = 11.5f }
        private var card: Bitmap? = null
        private var askedW = 0
        private var count: Int? = null
        private val dst = RectF()
        private val dot = View(ctx).apply {
            background = CssBox(if (kind != LiveKind.DANCE) Color.WHITE else RED, 999f)
            visibility = INVISIBLE; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        init {
            setWillNotDraw(false); clipChildren = false
            addView(dot)
            if (!Lite.reducedMotion) Blink.add(dot, 1300L, .35f)
            describe()
        }
        fun setCount(n: Int?) {
            if (n == count) return
            count = n; describe(); dot.visibility = if ((n ?: 0) > 0) VISIBLE else INVISIBLE; invalidate()
        }
        private fun tag(): String = if (kind == LiveKind.DANCE && LiveDanceScreen.SOON) "Coming soon" else when (val n = count ?: 0) { 0 -> "No one live yet"; 1 -> "LIVE · 1 room"; else -> "LIVE · $n rooms" }
        private fun describe() { contentDescription = "${kind.title}. ${tag()}. ${kind.cta}" }

        override fun onMeasure(ws: Int, hs: Int) {
            val w = MeasureSpec.getSize(ws)
            val d = MeasureSpec.makeMeasureSpec((w * 6f / 351f).roundToInt(), MeasureSpec.EXACTLY)
            dot.measure(d, d)
            setMeasuredDimension(w, MeasureSpec.getSize(hs))
        }
        override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val u = width / 351f
            val x = (29f * u).roundToInt(); val y = (62f * u).roundToInt()
            dot.layout(x, y, x + dot.measuredWidth, y + dot.measuredHeight)
        }
        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            super.onSizeChanged(w, h, ow, oh)
            if (w <= 0 || w == askedW) return
            askedW = w
            painter.execute {
                val b = try { paintCard(context, kind, w) } catch (_: Throwable) { null }
                post { if (askedW == w && b != null) { card = b; invalidate() } }
            }
        }

        override fun onDraw(c: Canvas) {
            val u = width / 351f
            val b = card
            if (b != null) {
                val pad = BLEED * u
                dst.set(-pad, 0f, width + pad, b.height.toFloat() * (width + 2 * pad) / b.width)
                c.drawBitmap(b, null, dst, pic)
            } else {
                // (the first moment, until the picture is ready: the plain coloured box)
                p.color = kind.from.toColorInt()
                c.drawRoundRect(0f, 34f * u, width.toFloat(), 246f * u, 26f * u, 26f * u, p)
            }
            c.withSave { c.scale(u, u); drawTag(c) }
        }

        /** LIVE · N rooms while rooms of this kind are live (red on blue and green, white on the pink card); else a quiet glass tag */
        private fun drawTag(c: Canvas) {
            val live = (count ?: 0) > 0
            val onRed = kind != LiveKind.DANCE
            val s = tag()
            val x0 = 20f; val y0 = 54f; val h = 22f
            val lead = if (live) 20f else 10f
            p.color = if (!live) Color.argb(60, 255, 255, 255) else if (onRed) RED else Color.WHITE
            c.drawRoundRect(x0, y0, x0 + lead + tagP.measureText(s) + 10f, y0 + h, h / 2f, h / 2f, p)
            tagP.color = if (live && !onRed) "#D92318".toColorInt() else Color.WHITE
            c.drawText(s, x0 + lead, y0 + 15.2f, tagP)
        }
    }

    companion object {
        /** room round the card in its picture, for the soft shadow */
        private const val BLEED = 26f
        /** the cards are painted here, one after the other */
        private val painter = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "live-cards").apply { priority = Thread.NORM_PRIORITY - 1; isDaemon = true } }

        /** the whole card but its LIVE tag, [w] px wide (+ [BLEED] at the sides and foot) */
        private fun paintCard(ctx: Context, kind: LiveKind, w: Int): Bitmap {
            val u = w / 351f
            val out = Bitmap.createBitmap(((351f + 2 * BLEED) * u).roundToInt(), ((246f + BLEED) * u).roundToInt(), Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            c.scale(u, u); c.translate(BLEED, 0f)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val from = kind.from.toColorInt(); val ink = kind.ctaColor.toColorInt()
            val to = kind.to.toColorInt(); val glow = kind.glow.toColorInt()
            c.drawRoundRect(0f, 34f, 351f, 246f, 26f, 26f, Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(0f, 34f, 0f, 246f, intArrayOf(kind.top.toColorInt(), from, to), floatArrayOf(0f, .42f, 1f), Shader.TileMode.CLAMP)
                setShadowLayer(13f, 0f, 3f, androidx.core.graphics.ColorUtils.setAlphaComponent(to, 130))
            })
            val box = Path().apply { addRoundRect(0f, 34f, 351f, 246f, 26f, 26f, Path.Direction.CW) }
            c.withSave { c.clipPath(box); glitter(c, kind, glow) }
            c.drawRoundRect(.6f, 34.6f, 350.4f, 245.4f, 25.4f, 25.4f, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.1f; color = Color.argb(190, 255, 255, 255) })
            BitmapFactory.decodeResource(ctx.resources, kind.art)?.let {
                val h = if (kind == LiveKind.SING) 214f else 226f; val fw = h * it.width / it.height
                // the card and the free air over it: she is cut only at the card's round foot
                val room = Path().apply { addRect(0f, -10f, 351f, 140f, Path.Direction.CW); op(box, Path.Op.UNION) }
                c.withSave {
                    c.clipPath(room)
                    c.drawBitmap(it, null, RectF(MID - fw / 2f, 246f - h, MID + fw / 2f, 246f), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                }
                it.recycle()
            }
            star(c, 165f, 58f, 9f, 242); star(c, 330f, 62f, 5f, 230); star(c, 176f, 226f, 5.5f, 204); star(c, 333f, 196f, 4f, 178)
            val words = kind.title.split(" ")
            val titleP = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = HD.fredoka(ctx); color = Color.WHITE; textSize = 31f }
            c.drawText(words[0], 20f, 117f, titleP)
            c.drawText(words[1], 20f, 149f, titleP)
            val btnP = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = Ui.bold; color = ink; textSize = 15.5f }
            val tw = btnP.measureText(kind.cta)
            p.color = Color.WHITE
            c.drawRoundRect(20f, 166f, 20f + tw + 64f, 208f, 21f, 21f, p)
            c.drawText(kind.cta, 40f, 192.4f, btnP)
            val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; strokeWidth = 2.1f; color = ink }
            val x = 40f + tw + 9f
            c.drawLine(x, 187f, x + 14f, 187f, line)
            c.drawPath(Path().apply { moveTo(x + 8.5f, 181.5f); lineTo(x + 14f, 187f); lineTo(x + 8.5f, 192.5f) }, line)
            // straight into the graphics chip's memory, so its first showing costs the main thread nothing
            if (android.os.Build.VERSION.SDK_INT >= 26) out.copy(Bitmap.Config.HARDWARE, false)?.let { out.recycle(); return it }
            out.prepareToDraw()
            return out
        }
        /** the light of his pictures (28 Dec 2026): slanting bands full of gold dust, glass over the top, a glow along the edge */
        private fun glitter(c: Canvas, kind: LiveKind, glow: Int) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            val dust = java.util.Random(91L * (kind.ordinal + 7))
            val slant = 130f; val top = 34f; val h = 212f
            p.shader = LinearGradient(0f, top, 0f, top + h, intArrayOf(Color.argb(76, 255, 255, 255), Color.argb(23, 255, 255, 255), Color.argb(56, 255, 255, 255)), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP)
            val at = floatArrayOf(-60f, 30f, 128f, 205f, 305f, 385f); val wide = floatArrayOf(34f, 46f, 30f, 52f, 34f, 40f)
            for (i in at.indices) c.drawPath(Path().apply { moveTo(at[i] + slant, top); lineTo(at[i] + slant + wide[i], top); lineTo(at[i] + wide[i], top + h); lineTo(at[i], top + h); close() }, p)
            p.shader = null
            for (i in at.indices) for (n in 0 until 420) {
                // most of the dust at the top, some at the foot
                val r = dust.nextFloat()
                val t = if (dust.nextFloat() < .62f) r * r * .62f else 1f - r * r * r * .34f
                val x = at[i] + slant * (1f - t) + dust.nextFloat() * wide[i] + (dust.nextFloat() - .5f) * 8f
                val size = .22f + dust.nextFloat() * dust.nextFloat() * .75f
                p.color = if (dust.nextFloat() < .6f) GOLD_DUST else Color.WHITE
                p.alpha = (255 * (.35f + dust.nextFloat() * .65f) * (if (t < .5f) 1f - t * 1.3f else t - .25f)).toInt().coerceIn(0, 255)
                c.drawCircle(x, top + t * h, size, p)
            }
            p.alpha = 255
            p.shader = LinearGradient(0f, top, 0f, top + 86f, Color.argb(51, 255, 255, 255), Color.argb(13, 255, 255, 255), Shader.TileMode.CLAMP)
            c.drawPath(Path().apply { moveTo(0f, top); lineTo(351f, top); lineTo(351f, top + 52f); quadTo(170f, top + 88f, 0f, top + 84f); close() }, p)
            p.shader = null
            val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 9f; color = glow; alpha = 215; maskFilter = android.graphics.BlurMaskFilter(9f, android.graphics.BlurMaskFilter.Blur.NORMAL) }
            c.drawRoundRect(-1f, top - 1f, 352f, top + h + 1f, 27f, 27f, edge)
            // a light behind the friend
            p.shader = android.graphics.RadialGradient(MID, 150f, 125f, Color.argb(87, 255, 255, 255), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            c.drawRect(0f, top, 351f, top + h, p)
        }
        private fun star(c: Canvas, x: Float, y: Float, r: Float, a: Int) {
            val path = Path().apply {
                moveTo(x, y - r); quadTo(x, y, x + r * .8f, y); quadTo(x, y, x, y + r); quadTo(x, y, x - r * .8f, y); quadTo(x, y, x, y - r); close()
            }
            c.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; alpha = a; setShadowLayer(r * .7f, 0f, 0f, Color.WHITE) })
        }
        private val GOLD_DUST = "#FFE9C4".toColorInt()
        private const val EVERY = 4000L
        private const val DOTS = 30f
        /** where the friend stands, across the card */
        private const val MID = 253f
        private val RED = "#FF3B30".toColorInt()
    }
}
