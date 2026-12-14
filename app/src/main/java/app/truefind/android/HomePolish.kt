package app.truefind.android

import androidx.core.graphics.toColorInt
import androidx.core.graphics.withSave
import androidx.core.view.isVisible

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import app.truefind.android.login.CssBox
import app.truefind.android.login.Sh
import kotlin.math.PI
import kotlin.math.sin

/**
 * Home polish (owner, 5 Dec 2026 — his 7-part "Home Screen UI/UX polish" prompt + screen recording): the small new
 * pieces used by Home — the gold coins pill, the notification bell, the Collect button's glint, the breathing online
 * dot, the purple → pink photo ring, the Random match radar and the Random pill's purple run.
 */
object HP {
    val DEEP = "#5B21B6".toColorInt()
    val PINK_DOT = "#FF2E7E".toColorInt()

    /** the bell (outline, 2.0 like the bottom bar's icons) */
    const val BELL = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M6 8.5a6 6 0 0 1 12 0c0 6.2 2.5 8 2.5 8h-17S6 14.7 6 8.5z"/><path d="M10.3 20a1.9 1.9 0 0 0 3.4 0"/></svg>"""

    /**
     * The coins pill: a warm gold run (light butter → amber), a gold-amber edge running round it, a soft inner shadow
     * (a light line along the top inside, a deeper amber along the bottom inside) and its own warm shadow under it.
     */
    class CoinPillBg(private val m: Zm) : Drawable() {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val inner = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val r = RectF()
        private val shade = CssBox(Color.TRANSPARENT, 999f, shadows = listOf(Sh(0f, 3f * m.z, 10f * m.z, 0f, Color.argb(90, 214, 150, 0))))
        private var fillSh: Shader? = null; private var edgeSh: Shader? = null; private var topSh: Shader? = null
        override fun onBoundsChange(b: Rect) {
            super.onBoundsChange(b)
            shade.setBounds(b)
            val l = b.left.toFloat(); val t = b.top.toFloat(); val rr = b.right.toFloat(); val bb = b.bottom.toFloat()
            fillSh = LinearGradient(l, t, l, bb, intArrayOf("#FFF1A8".toColorInt(), "#FFD84A".toColorInt(), "#FFC21A".toColorInt()), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP)
            edgeSh = LinearGradient(l, t, rr, bb, intArrayOf("#FFE38A".toColorInt(), "#F59E0B".toColorInt(), "#D97706".toColorInt(), "#FFD25E".toColorInt()), floatArrayOf(0f, .35f, .7f, 1f), Shader.TileMode.CLAMP)
            // the inner shadow: light at the top inside, warm amber at the bottom inside
            topSh = LinearGradient(l, t, l, bb, intArrayOf(Color.argb(200, 255, 255, 255), Color.argb(0, 255, 255, 255), Color.argb(0, 180, 100, 0), Color.argb(110, 180, 100, 0)), floatArrayOf(0f, .35f, .7f, 1f), Shader.TileMode.CLAMP)
        }
        override fun draw(c: Canvas) {
            val b = bounds
            if (b.width() <= 0) return
            shade.draw(c)
            val ew = m.px(1.6f)
            r.set(b); val rad = r.height() / 2f
            fill.shader = fillSh; c.drawRoundRect(r, rad, rad, fill)
            // inner shadow just inside the edge
            r.inset(ew + m.px(1.2f), ew + m.px(1.2f))
            inner.strokeWidth = m.px(2.2f); inner.shader = topSh
            c.drawRoundRect(r, r.height() / 2f, r.height() / 2f, inner)
            // the gold-amber edge
            r.set(b); r.inset(ew / 2f, ew / 2f)
            edge.strokeWidth = ew; edge.shader = edgeSh
            c.drawRoundRect(r, r.height() / 2f, r.height() / 2f, edge)
        }
        override fun setAlpha(alpha: Int) { fill.alpha = alpha }
        override fun setColorFilter(cf: ColorFilter?) { fill.colorFilter = cf }
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    /** a trophy (outline, 2.0 like the bell) for the Leaderboard button */
    const val TROPHY = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M7 4h10v5a5 5 0 0 1-10 0V4z"/><path d="M7 6H4.5v1.5A3 3 0 0 0 7.4 10.5"/><path d="M17 6h2.5v1.5a3 3 0 0 1-2.9 3"/><path d="M12 14v3.5"/><path d="M8.5 20.5h7"/><path d="M9.5 17.5h5v3h-5z"/></svg>"""

    /** a round white button like the bell, with one icon in [tint] (the Leaderboard button) */
    @SuppressLint("ViewConstructor")
    class Round(ctx: Context, m: Zm, icon: String, tint: Int) : FrameLayout(ctx) {
        init {
            background = CssBox(Color.WHITE, 999f, 1f * m.z, "#ECE6FB".toColorInt(), listOf(Sh(0f, 3f * m.z, 10f * m.z, 0f, Color.argb(36, 60, 30, 140))))
            addView(SvgView(ctx, Svg.of(icon), tint).apply { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO },
                LayoutParams(m.pi(21f), m.pi(21f), Gravity.CENTER))
        }
    }

    /** the round white bell button with its pink "unread" dot (shown only when something is unread) */
    @SuppressLint("ViewConstructor")
    class Bell(ctx: Context, m: Zm) : FrameLayout(ctx) {
        private val dot: View
        init {
            clipChildren = false
            background = CssBox(Color.WHITE, 999f, 1f * m.z, "#ECE6FB".toColorInt(), listOf(Sh(0f, 3f * m.z, 10f * m.z, 0f, Color.argb(36, 60, 30, 140))))
            addView(SvgView(ctx, Svg.of(BELL), HD.INK).apply { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO },
                LayoutParams(m.pi(21f), m.pi(21f), Gravity.CENTER))
            dot = View(ctx).apply {
                background = CssBox(PINK_DOT, 999f, 2f * m.z, Color.WHITE)
                visibility = GONE
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            addView(dot, LayoutParams(m.pi(11f), m.pi(11f), Gravity.TOP or Gravity.END).apply { topMargin = m.pi(6f); rightMargin = m.pi(7f) })
            contentDescription = "Notifications"
        }
        fun setUnread(n: Int) {
            val on = n > 0
            if ((dot.isVisible) == on) return
            dot.visibility = if (on) VISIBLE else GONE
            contentDescription = if (on) "Notifications, $n unread" else "Notifications"
            if (on && !Lite.reducedMotion) { dot.scaleX = .3f; dot.scaleY = .3f; dot.animate().scaleX(1f).scaleY(1f).setDuration(320).setInterpolator(android.view.animation.OvershootInterpolator(2.2f)).start() }
        }
    }

    /**
     * A soft diagonal light that sweeps across its pill every [periodMs] (owner, 5 Dec: the Collect button "naturally
     * attracts taps"); it is drawn only while it moves and only while the button can be seen.
     */
    class Glint @JvmOverloads constructor(ctx: Context, periodMs: Long = 3200L) : LoopView(ctx, periodMs) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()
        private val sweep = .30f       // the part of the loop the light takes to cross
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO; isClickable = false; isFocusable = false }
        // no size of its own: it only takes the size it is given (it must never widen the button it lies on)
        override fun onMeasure(w: Int, h: Int) {
            fun own(s: Int) = if (MeasureSpec.getMode(s) == MeasureSpec.EXACTLY) MeasureSpec.getSize(s) else 0
            setMeasuredDimension(own(w), own(h))
        }
        private val pGradient = app.truefind.android.GradientBrush(LinearGradient(0f, 0f, 1f, 0f, intArrayOf(Color.argb(0, 255, 255, 255), Color.argb(170, 255, 255, 255), Color.argb(0, 255, 255, 255)), null, Shader.TileMode.CLAMP))
        override fun onDraw(c: Canvas) {
            if (Lite.reducedMotion || t > sweep) return
            val w = width.toFloat(); val h = height.toFloat()
            val k = EASE.getInterpolation(t / sweep)
            val band = h * 0.9f
            val x = -band * 2f + (w + band * 3f) * k
            c.withSavedCanvas {
                path.reset(); path.addRoundRect(0f, 0f, w, h, h / 2f, h / 2f, Path.Direction.CW); c.clipPath(path)
                p.shader = pGradient.line(x, 0f, x + band, 0f)
                // the band leans (a diagonal glint)
                c.skew(-0.45f, 0f); c.translate(h * 0.22f, 0f)
                c.drawRect(x - band, -h, x + band * 2f, h * 2f, p)
            }
        }
        companion object { private val EASE = PathInterpolator(.45f, 0f, .25f, 1f) }
    }

    /** the green "online" dot that breathes: a soft ring goes out from it and it swells a touch (1.8 s); white edge */
    @SuppressLint("ViewConstructor")
    class BreathDot(ctx: Context, private val dotPx: Float, private val edgePx: Float, private val edgeColor: Int = Color.WHITE) : LoopView(ctx, 1800L) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        override fun onDraw(c: Canvas) {
            val cx = width / 2f; val cy = height / 2f; val r = dotPx / 2f
            val calm = Lite.reducedMotion
            if (!calm) {
                val e = OUT.getInterpolation(t)
                p.color = TK.GREEN; p.alpha = (110 * (1f - e)).toInt()
                c.drawCircle(cx, cy, r * (1f + .9f * e), p)
            }
            val s = if (calm) 1f else 1f + .08f * (0.5f - 0.5f * kotlin.math.cos(2.0 * PI * t).toFloat())
            p.alpha = 255; p.color = edgeColor; c.drawCircle(cx, cy, r * s, p)
            p.color = TK.GREEN; c.drawCircle(cx, cy, (r - edgePx) * s, p)
        }
        companion object { private val OUT = PathInterpolator(0f, 0f, .58f, 1f) }
    }

    /** an everyday card's photo ring (owner, 5 Dec 2026): a vivid purple → pink → violet sweep, then a thin white edge */
    class GradRing(private val m: Zm) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private var sh: Shader? = null
        override fun onBoundsChange(b: Rect) {
            super.onBoundsChange(b)
            sh = SweepGradient(b.exactCenterX(), b.exactCenterY(),
                intArrayOf("#8B5CF6".toColorInt(), "#EC4899".toColorInt(), "#F472B6".toColorInt(), "#A855F7".toColorInt(), "#6D28D9".toColorInt(), "#8B5CF6".toColorInt()), null)
        }
        override fun draw(c: Canvas) {
            val b = bounds
            val cx = b.exactCenterX(); val cy = b.exactCenterY(); val r = b.width() / 2f
            c.withSave { c.rotate(-90f, cx, cy)
            p.shader = sh; c.drawCircle(cx, cy, r, p); p.shader = null
            }
            p.color = Color.WHITE; c.drawCircle(cx, cy, r - m.px(3.5f), p)
        }
        override fun setAlpha(alpha: Int) { p.alpha = alpha }
        override fun setColorFilter(cf: ColorFilter?) { p.colorFilter = cf }
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    /** a soft purple run (top-left light → bottom-right deep), any corner radius, with a soft purple shadow under it */
    fun purpleRun(m: Zm, light: String = "#A78BFA", deep: String = "#7C3AED", shadow: Boolean = true): Drawable =
        CssBox(Color.TRANSPARENT, 999f, shadows = if (shadow) listOf(Sh(0f, 4f * m.z, 10f * m.z, 0f, Color.argb(80, 124, 58, 237))) else emptyList(),
            gradient = intArrayOf(light.toColorInt(), deep.toColorInt()))

    /**
     * Random match's radar (owner, 5 Dec 2026): three soft rings that go out from the Tap to talk circle one after
     * another and fade, over the dashed ring and the still light behind the button. [onTick] moves the four faces
     * (they float gently up and down, each at its own moment). Design box 250 × 210, centre (125, 105).
     */
    class Radar(ctx: Context) : LoopView(ctx, 2400L) {
        var onTick: ((Float) -> Unit)? = null
        /** false: the rings are drawn by the section itself, across the whole page (owner, 5 Dec 2026, later) */
        var ripples = true
        /** false: no still dashed ring (owner, 8 Dec 2026: remove the lines that don't move, on Random match) */
        var dashed = true
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
        private val dash = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.argb(60, 255, 255, 255) }
        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            val gap = 4.5f * w / 250f
            dash.pathEffect = if (gap > 0f) android.graphics.DashPathEffect(floatArrayOf(gap, gap), 0f) else null
        }
        override fun onDraw(c: Canvas) {
            val k = width / 250f
            val cx = 125f * k; val cy = 105f * k
            dash.strokeWidth = 1.5f * k
            if (dashed) c.drawCircle(cx, cy, 104.25f * k, dash)
            if (ripples && !Lite.reducedMotion) for (i in 0 until 3) {
                val ph = phase(i * 800L)
                val e = OUT.getInterpolation(ph)
                val rad = (52f + (118f - 52f) * e) * k
                val a = (1f - e)
                glow.color = Color.argb((46 * a).toInt(), 214, 196, 255)
                c.drawCircle(cx, cy, rad, glow)
                ring.strokeWidth = (2.2f - 1.2f * e) * k
                ring.color = Color.argb((190 * a).toInt(), 255, 255, 255)
                c.drawCircle(cx, cy, rad, ring)
            }
            glow.color = Color.argb(71, 196, 170, 255)
            c.drawCircle(cx, cy, 65f * k, glow)
            onTick?.invoke(t)
        }
        companion object { private val OUT = PathInterpolator(.2f, .6f, .35f, 1f) }
    }

    /** a gentle float: −amp … +amp, over [periodMs], shifted by [shift] (0..1) — read from the clock so all stay smooth */
    fun float(ampPx: Float, periodMs: Long, shift: Float): Float {
        if (Lite.reducedMotion) return 0f
        val ph = (android.os.SystemClock.uptimeMillis() % periodMs) / periodMs.toFloat() + shift
        return ampPx * sin(2.0 * PI * ph).toFloat()
    }

}
