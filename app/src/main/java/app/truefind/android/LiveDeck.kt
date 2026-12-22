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
import androidx.core.graphics.toColorInt
import androidx.core.graphics.withSave
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin

/** the three kinds of live rooms on Home's Live cards, in the order they stand */
enum class LiveKind(val title: String, val cta: String, val ctaColor: String, val from: String, val to: String, val art: Int) {
    TALK("Live Talk", "Join Talk", "#5325CD", "#5325CD", "#8C73FF", R.drawable.tf_live_talk),
    DANCE("Live Dance", "Watch Live", "#D93A1A", "#FF5B52", "#FFA24D", R.drawable.tf_live_dance),
    SING("Live Singing", "Join Singing", "#D3185F", "#E3216E", "#FF7DB0", R.drawable.tf_live_sing),
}

/**
 * Home's Live cards (owner, 22 Dec 2026, his pick 3 "Purple stage" of six): one wide card at a time — Live Talk (the app's
 * purple) · Live Dance (coral) · Live Singing (pink) — with the 3D friend standing a little out of the card's top, white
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
            else if (now >= nextAt && !down && !SpeedCheck.still) goTo((pos + 1f).roundToInt().toFloat())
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

    /** One card, drawn in the design's own measures (351 × 246; the coloured box starts 34 down, her head stands over it). */
    private inner class LiveCard(ctx: Context, private val kind: LiveKind) : LoopView(ctx, 4000) {
        override val minFrameMs = 33L
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(20f, 34f, 331f, 246f, kind.from.toColorInt(), kind.to.toColorInt(), Shader.TileMode.CLAMP)
            setShadowLayer(16f, 0f, 8f, androidx.core.graphics.ColorUtils.setAlphaComponent(kind.from.toColorInt(), 64))
        }
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; strokeWidth = 2.1f; color = kind.ctaColor.toColorInt() }
        private val pic = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val titleP = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = HD.fredoka(ctx); color = Color.WHITE; textSize = 31f }
        private val btnP = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = Ui.bold; color = kind.ctaColor.toColorInt(); textSize = 15.5f }
        private val tagP = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = Ui.bold; textSize = 11.5f }
        private var art: Bitmap? = null
        private var count: Int? = null
        private val dst = RectF()
        private val path = Path()
        private val box = Path().apply { addRoundRect(0f, 34f, 351f, 246f, 26f, 26f, Path.Direction.CW) }
        /** the card and the free air over it: she is cut only at the card's round foot */
        private val room = Path().apply { addRect(0f, -10f, 351f, 140f, Path.Direction.CW); op(box, Path.Op.UNION) }
        private val words = kind.title.split(" ")

        init {
            describe()
            Thread {
                val b = try { BitmapFactory.decodeResource(ctx.resources, kind.art) } catch (_: Throwable) { null }
                post { art = b; invalidate() }
            }.start()
        }
        fun setCount(n: Int?) { if (n == count) return; count = n; describe(); invalidate() }
        private fun tag(): String = when (val n = count ?: 0) { 0 -> "No one live yet"; 1 -> "LIVE · 1 room"; else -> "LIVE · $n rooms" }
        private fun describe() { contentDescription = "${kind.title}. ${tag()}. ${kind.cta}" }

        override fun onDraw(c: Canvas) {
            val u = width / 351f
            c.withSave {
                c.scale(u, u)
                c.drawRoundRect(0f, 34f, 351f, 246f, 26f, 26f, bg)
                // two soft round lights behind the friend, breathing slowly
                c.withSave {
                    c.clipPath(box)
                    val b = sin(2f * PI.toFloat() * t)
                    p.color = Color.argb(28, 255, 255, 255); c.drawCircle(256f, 134f, 125f + 5f * b, p)
                    p.color = Color.argb(32, 255, 255, 255); c.drawCircle(256f, 138f, 88f - 4f * b, p)
                }
                art?.let {
                    val h = if (kind == LiveKind.SING) 214f else 226f; val w = h * it.width / it.height
                    dst.set(MID - w / 2f, 246f - h, MID + w / 2f, 246f)
                    c.withSave { c.clipPath(room); c.drawBitmap(it, null, dst, pic) }
                }
                drawTag(c)
                c.drawText(words[0], 20f, 117f, titleP)
                c.drawText(words[1], 20f, 149f, titleP)
                val w = btnP.measureText(kind.cta)
                p.color = Color.WHITE
                c.drawRoundRect(20f, 166f, 20f + w + 64f, 208f, 21f, 21f, p)
                c.drawText(kind.cta, 40f, 192.4f, btnP)
                val x = 40f + w + 9f
                c.drawLine(x, 187f, x + 14f, 187f, line)
                path.rewind(); path.moveTo(x + 8.5f, 181.5f); path.lineTo(x + 14f, 187f); path.lineTo(x + 8.5f, 192.5f)
                c.drawPath(path, line)
            }
        }

        /** LIVE · N rooms with a blinking dot while rooms of this kind are live (red on the purple card, white on the warm ones); else a quiet glass tag */
        private fun drawTag(c: Canvas) {
            val live = (count ?: 0) > 0
            val onRed = kind == LiveKind.TALK
            val s = tag()
            val x0 = 20f; val y0 = 54f; val h = 22f
            val lead = if (live) 20f else 10f
            p.color = if (!live) Color.argb(60, 255, 255, 255) else if (onRed) RED else Color.WHITE
            c.drawRoundRect(x0, y0, x0 + lead + tagP.measureText(s) + 10f, y0 + h, h / 2f, h / 2f, p)
            if (live) {
                p.color = if (onRed) Color.WHITE else RED
                p.alpha = (255 * (.35f + .65f * (.5f + .5f * sin(t * 6f * PI.toFloat() + 1.5f)))).toInt()
                c.drawCircle(x0 + 12f, y0 + h / 2f, 3f, p)
                p.alpha = 255
            }
            tagP.color = if (live && !onRed) "#D92318".toColorInt() else Color.WHITE
            c.drawText(s, x0 + lead, y0 + 15.2f, tagP)
        }
    }

    companion object {
        private const val EVERY = 4000L
        private const val DOTS = 30f
        /** where the friend stands, across the card */
        private const val MID = 253f
        private val RED = "#FF3B30".toColorInt()
    }
}
