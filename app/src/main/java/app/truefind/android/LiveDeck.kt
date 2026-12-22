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

/** the three kinds of live rooms on Home's black cards, in the order they stand */
enum class LiveKind(val title: String, val cta: String, val ctaColor: String, val art: Int) {
    TALK("Live Talk", "Join Talk", "#D9F4B0", R.drawable.tf_live_talk),
    DANCE("Live Dance", "Watch Live", "#F8D8A8", R.drawable.tf_live_dance),
    SING("Live Singing", "Join Singing", "#FBB4DA", R.drawable.tf_live_sing),
}

/**
 * Home's black Live cards (owner, 22 Dec 2026, from his video): three black cards — Live Talk · Live Dance · Live
 * Singing — the front one big in the middle, the other two smaller at its sides and turned a little away. They go round
 * by themselves every 4 s and by a finger either way; after a finger they wait 4 s. A tap on a side card brings it to the
 * front, a tap on the front card opens its rooms. [onFront] tells which kind is in front (the faces under it change).
 */
@SuppressLint("ViewConstructor")
class LiveDeck(ctx: Context, private val m: Zm, private val onFront: (LiveKind) -> Unit, private val open: (LiveKind) -> Unit) : ViewGroup(ctx) {
    private val kinds = LiveKind.entries
    private val cards = kinds.map { LiveCard(ctx, it) }
    /** the place of the row: 0 = Talk in front, 1 = Dance, 2 = Singing, 3 = Talk again … */
    private var pos = 0f
    private var cardW = 0
    private var cardH = 0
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
    private val order = arrayOf(0, 1, 2)

    init {
        setWillNotDraw(false)
        isChildrenDrawingOrderEnabled = true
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
        cardW = (w * .5f).roundToInt()
        cardH = (cardW * 412f / 240f).roundToInt()
        for (c in cards) c.measure(MeasureSpec.makeMeasureSpec(cardW, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(cardH, MeasureSpec.EXACTLY))
        setMeasuredDimension(w, cardH + m.pi(DOTS))
    }
    override fun onLayout(ch: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val x = (width - cardW) / 2
        for (c in cards) {
            c.layout(x, 0, x + cardW, cardH)
            // a far eye: the sides lean only a little, as in the video
            c.cameraDistance = 9f * cardW * resources.displayMetrics.densityDpi / 72f
        }
        place()
    }

    private fun place() {
        if (cardW == 0) return
        for (i in cards.indices) {
            val r = rel(i); val a = abs(r)
            val near = a.coerceAtMost(1f)
            val c = cards[i]
            c.translationX = sign(r) * cardW * (.80f * near + 1.5f * (a - near))
            c.rotationY = 28f * r.coerceIn(-1f, 1f)
            val s = 1f - .17f * near
            c.scaleX = s; c.scaleY = s
        }
        order.sortByDescending { abs(rel(it)) }
        val f = ((pos.roundToInt() % 3) + 3) % 3
        if (f != front) { front = f; onFront(kinds[f]) }
        invalidate()
    }
    override fun getChildDrawingOrder(count: Int, i: Int): Int = order[i]

    override fun dispatchDraw(c: Canvas) {
        super.dispatchDraw(c)
        // the three dots: the front card's is a purple bar
        val y = cardH + m.px(15f)
        val gap = m.px(20f); val r = m.px(3.5f)
        for (i in 0..2) {
            val on = (1f - abs(rel(i))).coerceIn(0f, 1f)
            val hw = r + m.px(5f) * on
            val x = width / 2f + (i - 1) * gap
            dotP.color = androidx.core.graphics.ColorUtils.blendARGB("#CFC9DC".toColorInt(), "#6D3CF0".toColorInt(), on)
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
                if (dragging && cardW > 0) { pos = startPos + ((downX - e.x) / (cardW * .8f)).coerceIn(-1.2f, 1.2f); place() }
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

    /** One black card, drawn in the video's own measures (240 × 412): LIVE tag, title, the 3D friend with moving lights, the button. */
    private inner class LiveCard(ctx: Context, private val kind: LiveKind) : LoopView(ctx, 2400) {
        override val minFrameMs = 33L
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        private val pic = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val titleP = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = Ui.bold; color = Color.WHITE; textSize = 30f }
        private val btnP = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = Ui.bold; color = INK; textSize = 15.5f }
        private val tagP = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = Ui.bold; color = Color.WHITE; textSize = 11.5f }
        private var art: Bitmap? = null
        private var count: Int? = null
        private val dst = RectF(0f, 83f, 240f, 328f)
        private val path = Path()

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
            val u = width / 240f
            c.withSave {
                c.scale(u, u)
                p.shader = null; p.color = BLACK
                c.drawRoundRect(0f, 0f, 240f, 412f, 18f, 18f, p)
                drawTag(c)
                c.drawText(kind.title, 16f, 72f, titleP)
                when (kind) { LiveKind.TALK -> voice(c); LiveKind.DANCE -> spots(c); LiveKind.SING -> bars(c) }
                art?.let { c.drawBitmap(it, null, dst, pic) }
                if (kind == LiveKind.TALK) chatBadge(c)
                p.color = kind.ctaColor.toColorInt()
                c.drawRoundRect(16f, 344f, 224f, 387f, 14f, 14f, p)
                c.drawText(kind.cta, 29f, 371f, btnP)
                line.color = INK; line.strokeWidth = 1.8f
                c.drawLine(195f, 365.5f, 210f, 365.5f, line)
                path.rewind(); path.moveTo(204.5f, 360f); path.lineTo(210f, 365.5f); path.lineTo(204.5f, 371f)
                c.drawPath(path, line)
            }
        }

        /** red LIVE · N rooms with a blinking white dot while rooms of this kind are live; else a quiet grey tag */
        private fun drawTag(c: Canvas) {
            val live = (count ?: 0) > 0
            val s = tag()
            val x0 = 16f; val y0 = 15f; val h = 22f
            val lead = if (live) 21f else 10f
            p.color = if (live) RED else Color.argb(38, 255, 255, 255)
            c.drawRoundRect(x0, y0, x0 + lead + tagP.measureText(s) + 10f, y0 + h, h / 2f, h / 2f, p)
            if (live) {
                p.color = Color.WHITE; p.alpha = (255 * (.35f + .65f * (.5f + .5f * sin(t * 4f * PI.toFloat() + 1.5f)))).toInt()
                c.drawCircle(x0 + 12.5f, y0 + h / 2f, 3f, p)
                p.alpha = 255
            }
            tagP.alpha = if (live) 255 else 190
            c.drawText(s, x0 + lead, y0 + 15.2f, tagP)
        }

        /** Live Singing: two columns of music lights (red → pink on the left, violet → blue on the right) running up and down */
        private fun bars(c: Canvas) {
            for (i in 0..6) {
                val y = 151f + 17f * i
                val f = i / 6f
                light(c, 18f, y, blend("#FF2A44", "#E0189C", f), wave(i, 0f))
                light(c, 207f, y, blend("#7A22FF", "#3A2BFF", f), wave(6 - i, .45f))
            }
        }
        private fun wave(i: Int, shift: Float): Float { val s = .5f + .5f * sin(2f * PI.toFloat() * (t * 2f + shift - i / 7f)); return .22f + .78f * s * s }
        private fun light(c: Canvas, x: Float, y: Float, col: Int, a: Float) {
            p.color = col
            p.alpha = (46 * a).toInt(); c.drawRoundRect(x - 4f, y - 6f, x + 19f, y + 6f, 6f, 6f, p)
            p.alpha = (255 * a).toInt(); c.drawRoundRect(x, y - 2.5f, x + 15f, y + 2.5f, 1.5f, 1.5f, p)
            p.alpha = 255
        }

        /** Live Dance: two stage lights swinging behind her and walking through the colours */
        private fun spots(c: Canvas) {
            for (side in 0..1) {
                val dir = if (side == 0) 1f else -1f
                val x = if (side == 0) 24f else 215f; val y = 142f
                val hue = ((t + side * .18f) % 1f) * 360f
                val col = Color.HSVToColor(floatArrayOf(hue, .85f, 1f))
                val swing = 9f * sin(2f * PI.toFloat() * (t + side * .5f))
                path.rewind()
                path.moveTo(x - 3f, y); path.lineTo(x + 5f * dir, y - 3f)
                path.lineTo(x + 74f * dir, y + 78f + swing); path.lineTo(x + 40f * dir, y + 104f + swing); path.close()
                p.shader = LinearGradient(x, y, x + 60f * dir, y + 95f, Color.argb(165, Color.red(col), Color.green(col), Color.blue(col)), Color.argb(20, Color.red(col), Color.green(col), Color.blue(col)), Shader.TileMode.CLAMP)
                p.color = Color.WHITE
                c.drawPath(path, p)
                p.shader = null
                p.color = col; c.drawRoundRect(x - 6.5f, y - 4.5f, x + 6.5f, y + 4.5f, 1.5f, 1.5f, p)
                p.color = Color.argb(200, 255, 255, 255); c.drawRoundRect(x - 3.5f, y - 1.8f, x + 3.5f, y + 1.8f, 1f, 1f, p)
            }
        }

        /** Live Talk: voice waves going out from both sides of his head */
        private fun voice(c: Canvas) {
            for (side in 0..1) for (k in 0..2) {
                val f = (t * 2f + 1f - k / 3f) % 1f
                val a = .22f + .78f * (1f - f) * (1f - f)
                val r = 15f + 11f * k
                val cx = if (side == 0) 60f else 180f
                val col = blend(if (side == 0) "#2FE6C0" else "#B7F34D", if (side == 0) "#3E8BFF" else "#2FE6C0", k / 2f)
                val from = if (side == 0) 142f else -38f
                line.color = col
                line.strokeWidth = 9f; line.alpha = (38 * a).toInt(); c.drawArc(cx - r, 201f - r, cx + r, 201f + r, from, 76f, false, line)
                line.strokeWidth = 3.6f; line.alpha = (255 * a).toInt(); c.drawArc(cx - r, 201f - r, cx + r, 201f + r, from, 76f, false, line)
            }
            line.alpha = 255
        }
        /** the white square at his shoulder: two talk bubbles */
        private fun chatBadge(c: Canvas) {
            p.color = Color.WHITE; c.drawRoundRect(176f, 273.4f, 226.4f, 323.4f, 12f, 12f, p)
            p.color = "#7FE3C4".toColorInt()
            c.drawRoundRect(198f, 283f, 218.5f, 300f, 7f, 7f, p)
            path.rewind(); path.moveTo(209f, 298f); path.lineTo(216f, 298f); path.lineTo(216f, 305f); path.close(); c.drawPath(path, p)
            p.color = Color.WHITE; c.drawRoundRect(182.5f, 290f, 211f, 312.5f, 9f, 9f, p)
            p.color = "#7C4DFF".toColorInt()
            c.drawRoundRect(184f, 291.5f, 209.5f, 311f, 8f, 8f, p)
            path.rewind(); path.moveTo(187.5f, 308f); path.lineTo(195.5f, 309f); path.lineTo(187f, 316f); path.close(); c.drawPath(path, p)
            p.color = Color.WHITE
            for (k in 0..2) {
                val b = .5f + .5f * sin(2f * PI.toFloat() * (t * 2f - k * .16f))
                c.drawCircle(190.8f + 6f * k, 301.2f - 1.6f * b, 1.9f, p)
            }
        }
        private fun blend(a: String, b: String, f: Float) = androidx.core.graphics.ColorUtils.blendARGB(a.toColorInt(), b.toColorInt(), f)
    }

    companion object {
        private const val EVERY = 4000L
        private const val DOTS = 28f
        private val BLACK = "#0C0C0D".toColorInt()
        private val INK = "#15141F".toColorInt()
        private val RED = "#FF3B30".toColorInt()
    }
}
