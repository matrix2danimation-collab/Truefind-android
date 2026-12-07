package app.truefind.android

import android.annotation.SuppressLint
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import app.truefind.android.login.CssBox
import app.truefind.android.login.Sh
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * The new Home (owner, 2 Dec 2026: "पूरे का नेटिव बना दे… बिना कोई डिटेल गवाए"): the Claude Design canvas board
 * "Home" drawn natively, part for part — the profile photo, the Weekly Top button (bars + green arrow, moving) and
 * the yellow coins pill; the three sliding boxes (Earn · Daily Free Coins · Reconnect, auto every 3.5 s, swipe, dots);
 * Online and #New as cards with the lavender doodle top; Random match on the white → purple fade (dashed ring, the
 * breathing light, the Tap to talk button, four faces, Voice | Video and the rate). Sizes are the design's px (× [Zm]).
 */
object HD {
    val PUR = Color.parseColor("#8B5CF6")
    val INK = Color.parseColor("#141B3D")
    val EDGE = Color.parseColor("#ECE6F8")
    val GREEN = Color.parseColor("#22C55E")

    private var fred: Typeface? = null
    fun fredoka(ctx: Context): Typeface {
        fred?.let { return it }
        val t = try { Typeface.createFromAsset(ctx.assets, "fonts/Fredoka-SemiBold.ttf") } catch (e: Exception) { Ui.black }
        fred = t
        return t
    }

    fun tx(ctx: Context, m: Zm, s: CharSequence, size: Float, color: Int, w: Int = 400, ls: Float = 0f): TextView =
        Home36.tx(ctx, m, s, size, color, w, 1.2f, ls).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }

    fun fr(ctx: Context, m: Zm, s: CharSequence, size: Float, color: Int, lh: Float = 1.2f): TextView =
        Home36.tx(ctx, m, s, size, color, 600, lh).apply { typeface = fredoka(ctx); maxLines = 1 }

    fun svg(ctx: Context, xml: String, tint: Int = Color.BLACK): View = SvgView(ctx, Svg.of(xml), tint)

    // ── the design's icons ──
    const val PHONE_FILL = """<svg viewBox="0 0 24 24"><path fill="currentColor" d="M6.6 10.8 A15.1 15.1 0 0 0 13.2 17.4 L15.4 15.2 A1 1 0 0 1 16.4 14.95 A11.4 11.4 0 0 0 20 15.52 A1 1 0 0 1 21 16.52 V20 A1 1 0 0 1 20 21 A17 17 0 0 1 3 4 A1 1 0 0 1 4 3 H7.5 A1 1 0 0 1 8.5 4 C8.5 5.25 8.7 6.45 9.07 7.57 A1 1 0 0 1 8.82 8.57 Z"/></svg>"""
    fun phoneLine(sw: Float) = """<svg viewBox="0 0 24 24"><path d="M6.6 10.8 A15.1 15.1 0 0 0 13.2 17.4 L15.4 15.2 A1 1 0 0 1 16.4 14.95 A11.4 11.4 0 0 0 20 15.52 A1 1 0 0 1 21 16.52 V20 A1 1 0 0 1 20 21 A17 17 0 0 1 3 4 A1 1 0 0 1 4 3 H7.5 A1 1 0 0 1 8.5 4 C8.5 5.25 8.7 6.45 9.07 7.57 A1 1 0 0 1 8.82 8.57 Z" fill="none" stroke="currentColor" stroke-width="$sw"/></svg>"""
    const val VIDEO_LINE = """<svg viewBox="0 0 24 24"><rect x="3" y="6" width="13" height="12" rx="3" fill="none" stroke="currentColor" stroke-width="2.2"/><path d="M16 10l5-3v10l-5-3z" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linejoin="round"/></svg>"""
    const val BOLT = """<svg viewBox="0 0 24 24"><path d="M13.5 2L4.5 13.5h6.2L9.5 22l9.5-12.2h-6.4z" fill="#39ff78" stroke="#0f9d4a" stroke-width="1.2" stroke-linejoin="round"/></svg>"""
    const val ARROW = """<svg viewBox="0 0 24 24"><path d="M5 12h13M13 6l6 6-6 6" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"/></svg>"""
    const val PLUS = """<svg viewBox="0 0 24 24"><path d="M12 6v12M6 12h12" fill="none" stroke="currentColor" stroke-width="3" stroke-linecap="round"/></svg>"""
    fun sparkle(c: String) = """<svg viewBox="0 0 24 24"><path d="M12 2l1.8 6.2L20 10l-6.2 1.8L12 18l-1.8-6.2L4 10l6.2-1.8z" fill="$c"/><path d="M19 15l.8 2.2L22 18l-2.2.8L19 21l-.8-2.2L16 18l2.2-.8z" fill="$c"/></svg>"""
    const val DOODLE = """<svg width="120" height="120" viewBox="0 0 120 120"><g fill="none" stroke="#d9ccf7" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M14 22c-3-4-10-1-8 4 2 4 8 7 8 7s6-3 8-7c2-5-5-8-8-4z"/><path d="M52 10l2 5 5 1-4 3 1 5-4-3-4 3 1-5-4-3 5-1z"/><path d="M88 14h18a3 3 0 013 3v9a3 3 0 01-3 3h-11l-5 4v-4h-2a3 3 0 01-3-3v-9a3 3 0 013-3z"/><path d="M20 62c4 0 6 3 6 6s-3 6-6 6"/><path d="M14 58v20"/><circle cx="62" cy="64" r="7"/><path d="M58 63h0M66 63h0M59 67c2 2 4 2 6 0"/><path d="M96 56c-3-4-10-1-8 4 2 4 8 7 8 7s6-3 8-7c2-5-5-8-8-4z"/><path d="M30 100l3 6 6 1-5 4 1 6-5-3-5 3 1-6-5-4 6-1z"/><path d="M72 96a8 8 0 0116 0v6l2 3H70l2-3z"/><path d="M78 108a2 2 0 004 0"/><path d="M104 96l6 6M110 96l-6 6"/><path d="M44 40h0M100 40h0M8 92h0M58 118h0"/></g></svg>"""

    /** a row: [icon] words, centred (the design's buttons) */
    fun iconWords(ctx: Context, m: Zm, icon: View, iconPx: Float, words: TextView, gap: Float): LinearLayout =
        LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            addView(icon, LinearLayout.LayoutParams(m.pi(iconPx), m.pi(iconPx)).apply { rightMargin = m.pi(gap) })
            addView(words)
        }

    /** the TF coin (the app's own coin picture) */
    fun coin(ctx: Context, big: Boolean = false): View = CoverPicFit(ctx, if (big) "home/tf_coin.png" else "home/tf_coin_sm.png")

    // ═════════════════ header ═════════════════

    /** Weekly Top: four rising bars that gently breathe and the green arrow going up (28 × 24, 1.8 s) */
    class WeeklyBars(ctx: Context) : LoopView(ctx, 1800L) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.parseColor("#16A34A"); strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        private val cols = intArrayOf(Color.parseColor("#DDD0FF"), Color.parseColor("#C4A6FF"), Color.parseColor("#A78BFA"), Color.parseColor("#8B5CF6"))
        private val xs = floatArrayOf(2f, 8.5f, 15f, 21.5f)
        private val ys = floatArrayOf(14f, 11f, 8f, 4f)
        private val r = RectF()
        private val path = Path()
        private val ease = PathInterpolator(0.42f, 0f, 0.58f, 1f)
        override fun onDraw(c: Canvas) {
            val k = width / 28f
            for (i in 0 until 4) {
                val ph = phase(i * 150L)
                val s = 1f - 0.45f * ease.getInterpolation(if (ph < .5f) ph / .5f else (1f - ph) / .5f)
                val h = (21f - ys[i]) * s
                r.set(xs[i] * k, (21f - h) * k, (xs[i] + 4.5f) * k, 21f * k)
                p.color = cols[i]
                c.drawRoundRect(r, 1.5f * k, 1.5f * k, p)
            }
            val a = ease.getInterpolation(if (t < .5f) t / .5f else (1f - t) / .5f)
            line.strokeWidth = 2.2f * k
            line.alpha = (255 * (0.4f + 0.6f * a)).toInt()
            c.save()
            c.translate((-2f + 2f * a) * k, (3f - 3f * a) * k)
            path.reset(); path.moveTo(2f * k, 15f * k); path.lineTo(9f * k, 10f * k); path.lineTo(14f * k, 12f * k); path.lineTo(23f * k, 3f * k)
            path.moveTo(18.5f * k, 3f * k); path.lineTo(23.5f * k, 3f * k); path.lineTo(23.5f * k, 8f * k)
            c.drawPath(path, line)
            c.restore()
        }
    }

    // ═════════════════ the sliding boxes ═════════════════

    /**
     * Three boxes side by side (176 high, 26 round, soft shadow): one moves on every 3.5 s, a swipe moves it on or back,
     * a dot under it opens that box. The box itself still takes taps.
     */
    @SuppressLint("ViewConstructor", "ClickableViewAccessibility")
    class Slider(ctx: Context, private val m: Zm) : FrameLayout(ctx) {
        val dots = LinearLayout(ctx)
        private val pages = ArrayList<View>()
        private var pos = 0f
        private var slide = 0
        private var anim: ValueAnimator? = null
        private var downX = 0f; private var downY = 0f
        private var dragging = false
        private var startPos = 0f
        private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
        // (only when some of it is in sight — 3 Dec 2026: scrolled out of sight it slid on by itself every 3.5 s, and each
        // slide laid out the whole Home again for its dots; it simply waits for its next turn then)
        private val seenRect = android.graphics.Rect()
        private val auto = Runnable { if (getGlobalVisibleRect(seenRect)) go(slide + 1) else restart() }
        private var running = false
        init {
            clipToOutline = true
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(v: View, o: Outline) { o.setRoundRect(0, 0, v.width, v.height, m.px(26f)) }
            }
            dots.orientation = LinearLayout.HORIZONTAL
            dots.gravity = Gravity.CENTER
        }
        fun setPages(list: List<View>) {
            pages.forEach { removeView(it) }
            pages.clear(); pages.addAll(list)
            list.forEach { addView(it, LayoutParams(-1, -1)) }
            dots.removeAllViews()
            for (i in list.indices) dots.addView(View(context).apply {
                contentDescription = "Slide ${i + 1}"
                setOnClickListener { go(i) }
            }, LinearLayout.LayoutParams(m.pi(7f), m.pi(7f)).apply { if (i > 0) leftMargin = m.pi(6f) })
            slide = slide.coerceIn(0, max(0, list.size - 1)); pos = slide.toFloat()
            place(); paintDots(false)
        }
        /** swap one box for a fresh one (its data changed) */
        fun replace(i: Int, v: View) {
            if (i !in pages.indices) return
            removeView(pages[i]); pages[i] = v; addView(v, i, LayoutParams(-1, -1)); place()
        }
        private fun place() { val w = width.toFloat(); pages.forEachIndexed { i, v -> v.translationX = (i - pos) * w } }
        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { super.onSizeChanged(w, h, ow, oh); place() }
        private fun paintDots(animate: Boolean) {
            for (i in 0 until dots.childCount) {
                val d = dots.getChildAt(i); val on = i == slide
                d.background = CssBox(if (on) PUR else Color.parseColor("#D9CCF7"), 4f * m.z)
                val lp = d.layoutParams as LinearLayout.LayoutParams
                val target = m.pi(if (on) 20f else 7f)
                if (!animate) { lp.width = target; d.layoutParams = lp; continue }
                val from = lp.width
                ValueAnimator.ofInt(from, target).apply {
                    duration = 300; addUpdateListener { lp.width = it.animatedValue as Int; d.layoutParams = lp }; start()
                }
            }
        }
        fun go(n: Int) {
            if (pages.isEmpty()) return
            slide = ((n % pages.size) + pages.size) % pages.size
            anim?.cancel()
            anim = ValueAnimator.ofFloat(pos, slide.toFloat()).apply {
                duration = 550; interpolator = PathInterpolator(.4f, .8f, .3f, 1f)
                addUpdateListener { pos = it.animatedValue as Float; place() }
                start()
            }
            paintDots(true)
            restart()
        }
        private fun restart() { removeCallbacks(auto); if (running) postDelayed(auto, 3500) }
        override fun onAttachedToWindow() { super.onAttachedToWindow(); running = true; restart() }
        override fun onDetachedFromWindow() { running = false; removeCallbacks(auto); super.onDetachedFromWindow() }
        override fun onVisibilityChanged(changedView: View, visibility: Int) {
            super.onVisibilityChanged(changedView, visibility)
            running = isAttachedToWindow && isShown; restart()
        }
        override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; dragging = false; startPos = pos; anim?.cancel(); removeCallbacks(auto) }
                MotionEvent.ACTION_MOVE -> if (!dragging && abs(e.x - downX) > slop && abs(e.x - downX) > abs(e.y - downY)) {
                    dragging = true; parent?.requestDisallowInterceptTouchEvent(true); return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (!dragging) { if (abs(pos - slide) > .001f) go(slide) else restart() }
            }
            return dragging
        }
        override fun onTouchEvent(e: MotionEvent): Boolean {
            val w = max(1, width).toFloat()
            when (e.actionMasked) {
                MotionEvent.ACTION_MOVE -> { pos = (startPos - (e.x - downX) / w).coerceIn(-0.3f, pages.size - 0.7f); place() }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val dx = e.x - downX
                    dragging = false
                    go(if (dx < -m.px(40f)) slide + 1 else if (dx > m.px(40f)) slide - 1 else slide)
                }
            }
            return true
        }
    }

    /** one box's soft colour run (160°) with the light circle in its top-right corner */
    /**
     * A Home box's colour: the 160deg gradient + the soft circle at the top right.
     * 3 Dec 2026 (owner: "the boxes turn white after a while"): it used ONE paint for both, and setting the circle's
     * colour also set the paint's see-through level — so from the 2nd drawing on, the gradient was drawn as see-through
     * as the circle (Invite & Earn 11 %, Reconnect 0 % = all white). Now the gradient has its own paint, always fully
     * solid, and the circle its own; nothing carries over from one drawing to the next.
     */
    class BoxBg(private val cols: IntArray, private val blob: Int) : Drawable() {
        private val grad = Paint(Paint.ANTI_ALIAS_FLAG)
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
        private var shaderFor = android.graphics.Rect()
        override fun draw(c: Canvas) {
            val b = bounds; val w = b.width().toFloat(); val h = b.height().toFloat()
            if (w <= 0f || h <= 0f) return
            if (grad.shader == null || shaderFor != b) {
                // CSS 160deg: from the top (a little left) to the bottom (a little right)
                val dx = 0.342f; val dy = 0.94f
                val half = (abs(w * dx) + abs(h * dy)) / 2f
                val cx = b.left + w / 2f; val cy = b.top + h / 2f
                grad.shader = LinearGradient(cx - dx * half, cy - dy * half, cx + dx * half, cy + dy * half, cols, floatArrayOf(0f, .6f, 1f), Shader.TileMode.CLAMP)
                shaderFor = android.graphics.Rect(b)
            }
            grad.alpha = 255; grad.colorFilter = null
            c.drawRect(b, grad)
            if (Color.alpha(blob) > 0) {
                dot.color = blob
                val r = Ui.dp(75f) * (w / Ui.dp(356f)).coerceIn(.8f, 1.3f)
                c.drawCircle(b.right + Ui.dp(30f) - r, b.top - Ui.dp(40f) + r, r, dot)
            }
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    /** Reconnect's own mark (the two chat bubbles of the bottom bar's Reconnect tab) */
    const val RECONNECT_MARK = """<svg viewBox="0 0 24 24"><path d="M14 9a2 2 0 0 1-2 2H6l-4 4V4a2 2 0 0 1 2-2h8a2 2 0 0 1 2 2z" fill="none" stroke="currentColor" stroke-width="2.1" stroke-linejoin="round"/><path d="M18 9h2a2 2 0 0 1 2 2v11l-4-4h-6a2 2 0 0 1-2-2v-1" fill="none" stroke="currentColor" stroke-width="2.1" stroke-linecap="round" stroke-linejoin="round"/></svg>"""

    /** a box's small top line: ✦ WORDS (or [icon] WORDS) */
    fun boxLabel(ctx: Context, m: Zm, words: String, col: String, icon: String? = null): View =
        iconWords(ctx, m, if (icon != null) svg(ctx, icon, Color.parseColor(col)) else svg(ctx, sparkle(col)), 15f, tx(ctx, m, words, 12.5f, Color.parseColor(col), 700, 2.4f), 7f).apply { gravity = Gravity.CENTER_VERTICAL or Gravity.START }

    /** the wide button at a box's foot: words →, 18 round */
    fun boxButton(ctx: Context, m: Zm, words: String, bg: Int, fg: Int, onTap: () -> Unit): View {
        val b = iconWords(ctx, m, View(ctx), 0f, tx(ctx, m, words, 14.5f, fg, 900), 0f)
        b.removeViewAt(0)
        b.addView(svg(ctx, ARROW, fg), LinearLayout.LayoutParams(m.pi(15f), m.pi(15f)).apply { leftMargin = m.pi(6f) })
        b.background = CssBox(bg, 18f * m.z)
        b.setOnClickListener { onTap() }
        Ui.pressable(b, 0.96f)
        return b
    }

    // ═════════════════ the people cards ═════════════════

    /**
     * the doodle top of a card (112 high) — owner, 2 Dec 2026: his own doodle picture (stars, hearts, clouds, caps,
     * triangles on white; assets/home/doodle_bg.png, a piece of the picture he sent), cut to fill (cover)
     */
    class DoodleTop(ctx: Context, @Suppress("UNUSED_PARAMETER") m: Zm) : View(ctx) {
        private val pic = CoverPic(ctx, "home/doodle_bg.png")
        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { super.onSizeChanged(w, h, ow, oh); pic.layout(0, 0, w, h) }
        override fun onDraw(c: Canvas) { pic.draw(c) }
    }

    /** a round picture with a white edge and a soft shadow (the design's 86 photo, 44 faces) */
    @SuppressLint("ViewConstructor")
    class RoundFace(ctx: Context, m: Zm, size: Float, edge: Float, edgeColor: Int, shadow: Boolean) : FrameLayout(ctx) {
        private val pic: CoverPic
        private var asset = ""
        init {
            clipChildren = false
            background = CssBox(edgeColor, size / 2f * m.z, shadows = if (shadow) listOf(Sh(0f, 4f * m.z, 12f * m.z, 0f, Color.argb(46, 90, 60, 170))) else emptyList())
            pic = CoverPic(ctx, "", 0f, round = true)
            addView(pic, LayoutParams(m.pi(size - 2 * edge), m.pi(size - 2 * edge), Gravity.CENTER))
        }
        fun set(a: String) { if (a == asset) return; asset = a; pic.bitmap = Tf.pic(context, a) }
    }

    /** a card's outline: white, 18 round, the lavender edge and a soft shadow; the doodle top keeps the round corners */
    fun card(ctx: Context, m: Zm): FrameLayout = FrameLayout(ctx).apply {
        background = CssBox(Color.WHITE, 18f * m.z, 1f, EDGE, listOf(Sh(0f, 3f * m.z, 12f * m.z, 0f, Color.argb(20, 90, 60, 170))))
        clipChildren = false
    }

    /** the inside of a card, kept inside its round corners */
    fun cardInside(ctx: Context, m: Zm): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        clipToOutline = true
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, o: Outline) { o.setRoundRect(0, 0, v.width, v.height, m.px(17f)) }
        }
    }

    /** the white ring round a card's photo (owner, 3 Dec 2026) */
    const val RING = 3f

    /** the top of a card: doodles, the 86 round photo (14 down), the green dot when online */
    fun cardTop(ctx: Context, m: Zm, face: String, online: Boolean): View {
        val top = FrameLayout(ctx).apply { clipChildren = false }
        top.addView(DoodleTop(ctx, m), FrameLayout.LayoutParams(-1, -1))
        // the plain white ring round the photo (3 wide) with its soft purple shadow is back (owner, 3 Dec 2026: his
        // screenshot "एग्जैक्ट ऐसे ही प्रोफाइल का सर्कल … वाइट सा", round, no doodles on it) — Online and #New cards
        val f = RoundFace(ctx, m, 86f, RING, Color.WHITE, true)
        f.set(face)
        top.addView(f, FrameLayout.LayoutParams(m.pi(86f), m.pi(86f), Gravity.CENTER_HORIZONTAL).apply { topMargin = m.pi(14f) })
        if (online) top.addView(View(ctx).apply { background = CssBox(GREEN, 6.5f * m.z, 2f * m.z, Color.WHITE) },
            FrameLayout.LayoutParams(m.pi(13f), m.pi(13f), Gravity.END).apply { rightMargin = m.pi(15f); topMargin = m.pi(15f) })
        return top
    }

    /** Online: the card with its purple "Voice call" / "Video call" button */
    fun onlineCard(ctx: Context, m: Zm, name: String, face: String, video: Boolean, onCard: () -> Unit, onCall: () -> Unit): View {
        val c = card(ctx, m)
        val inside = cardInside(ctx, m)
        inside.addView(cardTop(ctx, m, face, true), LinearLayout.LayoutParams(-1, m.pi(112f)))
        val foot = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(m.pi(8f), m.pi(7f), m.pi(8f), m.pi(9f)); clipChildren = false }
        foot.addView(tx(ctx, m, name, 14f, INK, 900).apply { gravity = Gravity.CENTER_HORIZONTAL }, LinearLayout.LayoutParams(-1, -2))
        val btn = iconWords(ctx, m, svg(ctx, if (video) VIDEO_LINE else PHONE_FILL, Color.WHITE), 12f, tx(ctx, m, if (video) "Video call" else "Voice call", 11f, Color.WHITE, 900), 4f).apply {
            background = CssBox(PUR, 10f * m.z, shadows = listOf(Sh(0f, 3f * m.z, 8f * m.z, 0f, Color.argb(77, 139, 92, 246))))
            contentDescription = "${if (video) "Video" else "Voice"} call $name"
            setOnClickListener { onCall() }
        }
        Ui.pressable(btn, 0.94f)
        foot.addView(btn, LinearLayout.LayoutParams(-1, m.pi(31f)).apply { topMargin = m.pi(7f) })
        inside.addView(foot, LinearLayout.LayoutParams(-1, -2))
        c.addView(inside, FrameLayout.LayoutParams(-1, -2).apply { val e = max(1, Ui.dpi(1f)); leftMargin = e; topMargin = e; rightMargin = e; bottomMargin = e })
        c.contentDescription = name
        c.setOnClickListener { onCard() }
        Ui.pressable(c, 0.97f)
        return c
    }

    /** #New: the card with the yellow NEW tag and the outlined ⚡ Chat button */
    fun newCard(ctx: Context, m: Zm, name: String, face: String, online: Boolean, onCard: () -> Unit, onChat: () -> Unit): View {
        val c = card(ctx, m)
        val inside = cardInside(ctx, m)
        inside.addView(cardTop(ctx, m, face, online), LinearLayout.LayoutParams(-1, m.pi(112f)))
        val foot = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(m.pi(8f), m.pi(7f), m.pi(8f), m.pi(9f)) }
        foot.addView(tx(ctx, m, "NEW", 9f, Color.parseColor("#4C1D95"), 900, .5f).apply {
            background = CssBox(Color.parseColor("#FFD23F"), 6f * m.z); setPadding(m.pi(7f), m.pi(2f), m.pi(7f), m.pi(2f))
        }, LinearLayout.LayoutParams(-2, -2))
        foot.addView(tx(ctx, m, name, 14f, INK, 900).apply { gravity = Gravity.CENTER_HORIZONTAL }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = m.pi(3f) })
        val btn = tx(ctx, m, "Chat", 11f, PUR, 900).apply {   // no green bolt (owner, 2 Dec)
            gravity = Gravity.CENTER
            background = CssBox(Color.WHITE, 10f * m.z, 1.5f * m.z, PUR)
            contentDescription = "Chat with $name"
            setOnClickListener { onChat() }
        }
        Ui.pressable(btn, 0.94f)
        foot.addView(btn, LinearLayout.LayoutParams(-1, m.pi(31f)).apply { topMargin = m.pi(7f) })
        inside.addView(foot, LinearLayout.LayoutParams(-1, -2))
        c.addView(inside, FrameLayout.LayoutParams(-1, -2).apply { val e = max(1, Ui.dpi(1f)); leftMargin = e; topMargin = e; rightMargin = e; bottomMargin = e })
        c.contentDescription = name
        c.setOnClickListener { onCard() }
        Ui.pressable(c, 0.97f)
        return c
    }

    /** an SVG with the design's soft coloured glow around it (drop-shadow 0 0 [blurDp]) */
    @SuppressLint("ViewConstructor")
    class GlowSvg(ctx: Context, xml: String, private val glow: Int, private val blurDp: Float) : View(ctx) {
        private val svg = Svg.of(xml)
        private var bmp: Bitmap? = null
        private var halo: Bitmap? = null
        private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val off = IntArray(2)
        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            super.onSizeChanged(w, h, ow, oh)
            if (w <= 0 || h <= 0) return
            val b = svg.bitmap(w, h)
            bmp = b
            halo = b.extractAlpha(Paint().apply { maskFilter = BlurMaskFilter(Ui.dp(blurDp).coerceAtLeast(1f), BlurMaskFilter.Blur.NORMAL) }, off)
        }
        override fun onDraw(c: Canvas) {
            halo?.let { p.color = glow; c.drawBitmap(it, off[0].toFloat(), off[1].toFloat(), p) }
            bmp?.let { p.color = Color.BLACK; c.drawBitmap(it, 0f, 0f, null) }
        }
    }

    /** a section's title line: Title (Fredoka 20) + its mark ····· See all */
    fun head(ctx: Context, m: Zm, title: String, mark: View, markW: Float, markH: Float, lh: Float = 1.2f, onAll: (() -> Unit)?): View {
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(m.pi(12f), 0, m.pi(12f), 0); clipChildren = false }
        row.addView(fr(ctx, m, title, 20f, INK, lh))
        row.addView(mark, LinearLayout.LayoutParams(m.pi(markW), m.pi(markH)).apply { leftMargin = m.pi(7f) })
        row.addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f))
        // (null = no "See all" on that line; owner, 6 Dec 2026: Video Lounges has none)
        if (onAll != null) row.addView(tx(ctx, m, "See all", 13f, PUR, 900).apply { setPadding(m.pi(6f), m.pi(6f), 0, m.pi(6f)); setOnClickListener { onAll() } })
        return row
    }

    const val SHUFFLE = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"><path d="M16 3h5v5M4 20L21 3M21 16v5h-5M15 15l6 6M4 4l5 5"/></svg>"""

    /**
     * Online's title line (owner, 4 Dec 2026): Title + its mark ····· the "Random ⤨" pill in the corner (in place of
     * "See all"): light lavender, purple words, a thin lavender edge; a tap starts Random match at once.
     */
    fun headRandom(ctx: Context, m: Zm, title: String, mark: View, markW: Float, markH: Float, onRandom: () -> Unit): View {
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(m.pi(12f), 0, m.pi(12f), 0); clipChildren = false }
        row.addView(fr(ctx, m, title, 20f, INK))
        row.addView(mark, LinearLayout.LayoutParams(m.pi(markW), m.pi(markH)).apply { leftMargin = m.pi(7f) })
        row.addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f))
        // owner, 5 Dec 2026 (Home polish): the pill clearly a quick-match button — a soft purple run, white words, the
        // shuffle mark centred with them, a soft purple shadow lifting it
        val pill = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            background = HP.purpleRun(m)
            setPadding(m.pi(13f), 0, m.pi(12f), 0)
            contentDescription = "Call someone online"
            setOnClickListener { onRandom() }
        }
        // owner, 5 Dec 2026: the pill reads "Call" (was "Random") with a phone mark
        pill.addView(tx(ctx, m, "Call", 13f, Color.WHITE, 800).apply { includeFontPadding = false }, LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.CENTER_VERTICAL })
        pill.addView(svg(ctx, phoneLine(2.2f), Color.WHITE), LinearLayout.LayoutParams(m.pi(14f), m.pi(14f)).apply { leftMargin = m.pi(6f); gravity = Gravity.CENTER_VERTICAL })
        Ui.pressable(pill, 0.95f)
        row.addView(pill, LinearLayout.LayoutParams(-2, m.pi(30f)))
        return row
    }

    /** the green "online" dot with its soft ring */
    fun liveDot(ctx: Context, m: Zm): View = View(ctx).apply {
        background = CssBox(GREEN, 4.5f * m.z, 4f * m.z, Color.argb(51, 34, 197, 94))
    }

    // ═════════════════ Random match ═════════════════

    /**
     * the page → purple fade under Random match (the design's 7 colour stops); it starts and ends in Home's page colour
     * (TK.PAGE, 3 Dec 2026: the page is light lavender now, so the fade has no white band)
     */
    class FadeBg : Drawable() {
        private val p = Paint()
        private val cols = intArrayOf(TK.PAGE, Color.parseColor("#F3EEFF"), Color.parseColor("#DCCBFF"), Color.parseColor("#B597FF"),
            Color.parseColor("#9A6CFB"), Color.parseColor("#8452F0"), Color.parseColor("#7440E6"))
        private val stops = floatArrayOf(0f, .09f, .20f, .32f, .46f, .72f, 1f)
        /** the white fade at the foot (px): purple back to white, like the top (owner, 2 Dec) */
        var footPx = 0f
        private val back = intArrayOf(Color.parseColor("#7440E6"), Color.parseColor("#8452F0"), Color.parseColor("#9A6CFB"), Color.parseColor("#B597FF"),
            Color.parseColor("#DCCBFF"), Color.parseColor("#F3EEFF"), TK.PAGE)
        private val backStops = floatArrayOf(0f, .2f, .4f, .6f, .78f, .9f, 1f)
        override fun draw(c: Canvas) {
            val b = bounds
            val h = b.height().toFloat()
            if (h <= 0f) return
            // one run from top to foot (no seam): the top's stops in the upper part, then back to white in the foot
            val k = ((h - footPx) / h).coerceIn(0f, 1f)
            val cs = cols.toMutableList(); val ss = stops.map { it * k }.toMutableList()
            if (footPx > 0f) for (i in 1 until back.size) { cs.add(back[i]); ss.add(k + backStops[i] * (1f - k)) }
            p.shader = LinearGradient(0f, b.top.toFloat(), 0f, b.bottom.toFloat(), cs.toIntArray(), ss.toFloatArray(), Shader.TileMode.CLAMP)
            c.drawRect(b, p)
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.OPAQUE
    }

    /** the dashed ring, the breathing light (1.6 s: 0.8 → 1.5, fading) and the still light behind the button (250 × 210) */
    class Orbit(ctx: Context, private val m: Zm) : LoopView(ctx, 1600L) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val dash = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.argb(56, 255, 255, 255) }
        private val ease = PathInterpolator(0f, 0f, 0.58f, 1f)
        override fun onDraw(c: Canvas) {
            val k = width / 250f
            dash.strokeWidth = 1.5f * k
            dash.pathEffect = android.graphics.DashPathEffect(floatArrayOf(4.5f * k, 4.5f * k), 0f)
            c.drawCircle(125f * k, 105f * k, 104.25f * k, dash)
            val e = ease.getInterpolation(t)
            p.color = Color.argb((89 * (0.9f - 0.9f * e)).toInt().coerceIn(0, 255), 196, 170, 255)
            c.drawCircle(125f * k, 105f * k, 75f * k * (0.8f + 0.7f * e), p)
            p.color = Color.argb(71, 196, 170, 255)
            c.drawCircle(125f * k, 105f * k, 65f * k, p)
        }
    }

    /** the 100 round Tap to talk button: light purple run (145°) with its soft glow */
    class TalkBg(private val m: Zm) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val g = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun draw(c: Canvas) {
            val b = bounds; val cx = b.exactCenterX(); val cy = b.exactCenterY(); val r = min(b.width(), b.height()) / 2f
            val glow = m.px(30f)
            g.shader = RadialGradient(cx, cy, r + glow, intArrayOf(Color.argb(191, 196, 170, 255), Color.argb(90, 196, 170, 255), Color.TRANSPARENT),
                floatArrayOf(r / (r + glow), (r + glow * .4f) / (r + glow), 1f), Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, r + glow, g)
            p.shader = LinearGradient(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), Color.parseColor("#A78BFA"), Color.parseColor("#8B5CF6"), Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, r, p)
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    /**
     * Random match: the title in the corner, faces of people online popping up around Tap to talk, Voice | Video and the rate
     * (it fades in again when Voice / Video changes), "We connect you with someone online".
     */
    @SuppressLint("ViewConstructor")
    class RandomMatch(ctx: Context, private val m: Zm, private val onTalk: (video: Boolean) -> Unit) : LinearLayout(ctx) {
        var video = false; private set
        /** Voice / Video changed (the Online cards' buttons follow it) */
        var onPick: (() -> Unit)? = null
        private val faces = ArrayList<FrameLayout>()
        /**
         * owner, 7 Dec 2026 (his motion spec): the faces sit on two orbits round Tap to talk (five inner, four outer,
         * counted clockwise from 12 o'clock) and move in step with the water rings — a face zooms in as a ring passes
         * its place (the first ones 100 ms apart, clockwise), breathes gently while it shows, and one or two at a time
         * zoom out, rest 150 ms and come back as someone else a little way along the orbit. At least seven of the nine
         * always show; none ever sits on Tap to talk or on another face.
         */
        private class Slot(val deg: Float, val outer: Boolean) {
            var on = false; var first = true; var from = 0L; var exitAt = 0L; var enterAt = 0L; var rest = 0L
            var dx = 0f; var dy = 0f; var face = ""
        }
        private val slots = listOf(Slot(-90f, false), Slot(-52f, true), Slot(-18f, false), Slot(10f, true), Slot(40f, false),
            Slot(140f, false), Slot(170f, true), Slot(198f, false), Slot(232f, true))
        private var pool: List<String> = emptyList()
        private var turn = 0
        private var cursor = 0
        private var cycleAt = 0L
        private val rnd = java.util.Random()
        /** timings (ms) — change these to tune the motion */
        private val STAGGER = 100L; private val IN_MS = 450L; private val OUT_MS = 350L; private val REST_MS = 150L
        private val CYCLE_MIN = 1500L; private val CYCLE_EXTRA = 900
        private val RING_MS = 4200L; private val RINGS = 5
        private val zoomIn = PathInterpolator(0.34f, 1.56f, 0.64f, 1f)   // easeOutBack: 0.65 → about 1.04 → 1
        private val zoomOut = PathInterpolator(0.32f, 0f, 0.67f, 0f)     // easeInCubic
        private val voiceBtn: LinearLayout
        private val videoBtn: LinearLayout
        private val rateWords: TextView
        private val rateMins: TextView
        private val rate: LinearLayout
        private var rates = intArrayOf(10, 40)
        private val talkIcon: SvgView
        private lateinit var titleView: View
        private lateinit var stageView: View
        private lateinit var talkView: View
        private val wave = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

        /**
         * owner, 5 Dec 2026 (later): the rings go out from Tap to talk across the WHOLE section like ripples on water,
         * so it feels like calling — but never over the words above: they start below the "Random match" title (and so
         * stay off #New's Chat buttons above the section)
         */
        override fun dispatchDraw(c: Canvas) {
            if (::talkView.isInitialized && width > 0) {
                val cx = stageView.left + talkView.left + talkView.width / 2f
                val cy = stageView.top + talkView.top + talkView.height / 2f
                val top = titleView.bottom + m.px(10f)
                val far = maxOf(kotlin.math.hypot(cx.toDouble(), (cy - top).toDouble()), kotlin.math.hypot((width - cx).toDouble(), (height - cy).toDouble())).toFloat()
                val r0 = m.px(52f)
                c.save(); c.clipRect(0f, top, width.toFloat(), height.toFloat())
                // (motion turned off on the phone: the rings stay still at even steps)
                val now = if (Lite.reducedMotion) 0L else android.os.SystemClock.uptimeMillis()
                val period = RING_MS
                val n = RINGS
                for (i in 0 until n) {
                    val ph = ((now + i * period / n) % period) / period.toFloat()
                    val e = 1f - (1f - ph) * (1f - ph)          // fast out, slow at the end (water)
                    val rad = r0 + (far - r0) * e
                    val a = Math.pow((1f - ph).toDouble(), 0.7).toFloat()
                    // (rings only, no filled discs: a filled disc showed a hard straight cut under the title)
                    wave.strokeWidth = m.px(2.6f - 1.3f * e)
                    wave.color = Color.argb((200 * a).toInt(), 255, 255, 255)
                    c.drawCircle(cx, cy, rad, wave)
                }
                c.restore()
            }
            super.dispatchDraw(c)
        }
        init {
            orientation = VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            background = FadeBg().apply { footPx = m.px(110f) }
            clipChildren = false
            setPadding(m.pi(16f), m.pi(8f), m.pi(16f), m.pi(30f) + m.pi(110f))
            // owner, 7 Dec 2026: the title in the corner, dark, like "Online" and "#New" (it was white, in the middle);
            // the ring below stays where it was
            titleView = fr(ctx, m, "Random match", 20f, INK)
            addView(titleView, LayoutParams(-2, -2).apply { gravity = Gravity.START; leftMargin = m.pi(5f); bottomMargin = m.pi(96f) })
            val stage = FrameLayout(ctx).apply { clipChildren = false }
            // owner, 5 Dec 2026 (Home polish): radar rings going out from Tap to talk; the four faces float gently
            val radar = HP.Radar(ctx).apply { ripples = false }
            stage.addView(radar, FrameLayout.LayoutParams(-1, -1))
            val talk = LinearLayout(ctx).apply {
                orientation = VERTICAL; gravity = Gravity.CENTER
                background = TalkBg(m)
                contentDescription = "Tap to talk"
                isClickable = true
            }
            talkIcon = SvgView(ctx, Svg.of(phoneLine(1.8f)), Color.WHITE)
            talk.addView(talkIcon, LayoutParams(m.pi(28f), m.pi(28f)))
            talk.addView(tx(ctx, m, "Tap to talk", 13f, Color.WHITE, 900), LayoutParams(-2, -2).apply { topMargin = m.pi(4f) })
            talk.setOnClickListener { it.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY); onTalk(video) }
            Ui.pressable(talk, 0.93f)
            // owner, 7 Dec 2026 (his reference page): the button breathes (1 → 1.05 → 1, 2.5 s) and its phone rings
            // (a small shake at the start of each breath); the breath sits on a holder, so the press still works the same
            val talkBox = FrameLayout(ctx).apply { clipChildren = false }
            talkBox.addView(talk, FrameLayout.LayoutParams(-1, -1))
            stage.addView(talkBox, FrameLayout.LayoutParams(m.pi(100f), m.pi(100f)).apply { leftMargin = m.pi(75f); topMargin = m.pi(55f) })
            // nine faces on two orbits (stepFaces)
            repeat(slots.size) {
                val box = FrameLayout(ctx).apply { clipChildren = false; visibility = GONE }
                box.addView(RoundFace(ctx, m, 44f, 2.5f, Color.WHITE, true), FrameLayout.LayoutParams(m.pi(44f), m.pi(44f)))   // (soft shadow under each face, 7 Dec)
                box.addView(View(ctx).apply { background = CssBox(GREEN, 6f * m.z, 2f * m.z, Color.parseColor("#7440E6")) },
                    FrameLayout.LayoutParams(m.pi(12f), m.pi(12f), Gravity.END or Gravity.BOTTOM).apply { rightMargin = -m.pi(1f); bottomMargin = -m.pi(1f) })
                stage.addView(box, FrameLayout.LayoutParams(m.pi(44f), m.pi(44f)))
                faces.add(box)
            }
            addView(stage, LayoutParams(m.pi(250f), m.pi(210f)))
            val amp = m.px(3f)
            stageView = stage; talkView = talkBox
            radar.onTick = { _ ->
                stepFaces(amp)
                if (!Lite.reducedMotion) {
                    val now = android.os.SystemClock.uptimeMillis()
                    val b = (now % 2500L) / 2500f
                    val breath = 1f + 0.05f * (0.5f - 0.5f * Math.cos(2.0 * Math.PI * b).toFloat())
                    talkBox.scaleX = breath; talkBox.scaleY = breath
                    // the phone's ring: −12° / +12° twice in the first 40 % of the breath, then still
                    // (keyframes as in his page: 0 → −12 → 12 → −12 → 12 → 0 over the first half, then still)
                    val keys = floatArrayOf(0f, -12f, 12f, -12f, 12f, 0f)
                    talkIcon.rotation = if (b >= 0.5f) 0f else { val q = b / 0.1f; val k = q.toInt().coerceAtMost(4); keys[k] + (keys[k + 1] - keys[k]) * (q - k) }
                    // the green dots glow softly (0.9 ↔ 1.1, 1.5 s each way)
                    val d = (now % 3000L) / 3000f
                    val dot = 0.9f + 0.2f * (0.5f - 0.5f * Math.cos(2.0 * Math.PI * d).toFloat())
                    faces.forEach { f -> if (f.visibility == VISIBLE) f.getChildAt(1).let { it.scaleX = dot; it.scaleY = dot } }
                }
                invalidate()   // the water rings across the section move with the radar's clock
            }
            // Voice | Video
            // owner, 5 Dec 2026 (Home polish): high contrast — the picked one a bold purple run with white words, the other
            // on a clean light lavender with muted dark words
            val seg = LinearLayout(ctx).apply {
                orientation = HORIZONTAL
                background = CssBox(Color.parseColor("#F1EDFA"), 999f, 1f * m.z, Color.argb(150, 255, 255, 255), listOf(Sh(0f, 4f * m.z, 14f * m.z, 0f, Color.argb(60, 45, 15, 120))))
                setPadding(m.pi(4f), m.pi(4f), m.pi(4f), m.pi(4f))
            }
            voiceBtn = segBtn(ctx, phoneLine(2f), "Voice") { pick(false) }
            videoBtn = segBtn(ctx, VIDEO_LINE, "Video") { pick(true) }
            seg.addView(voiceBtn, LayoutParams(-2, m.pi(38f)))
            seg.addView(videoBtn, LayoutParams(-2, m.pi(38f)))
            addView(seg, LayoutParams(-2, -2).apply { topMargin = m.pi(12f) })
            // the rate
            rate = LinearLayout(ctx).apply {
                orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                background = CssBox(Color.argb(46, 255, 255, 255), 14f * m.z)
                setPadding(m.pi(12f), m.pi(5f), m.pi(12f), m.pi(5f))
            }
            rateWords = tx(ctx, m, "Voice call", 13f, Color.WHITE, 900)
            rate.addView(rateWords)
            rate.addView(coin(ctx), LayoutParams(m.pi(16f), m.pi(16f)).apply { leftMargin = m.pi(6f); rightMargin = m.pi(6f) })
            rateMins = tx(ctx, m, "", 13f, Color.WHITE, 900)
            rate.addView(rateMins)
            addView(rate, LayoutParams(-2, -2).apply { topMargin = m.pi(10f) })
            addView(tx(ctx, m, "We connect you with someone online", 12.5f, Color.argb(204, 255, 255, 255), 700).apply { gravity = Gravity.CENTER },
                LayoutParams(-2, -2).apply { topMargin = m.pi(8f) })
            paint(false)
        }
        private fun segBtn(ctx: Context, icon: String, words: String, onTap: () -> Unit): LinearLayout =
            iconWords(ctx, m, SvgView(ctx, Svg.of(icon), Color.WHITE), 15f, tx(ctx, m, words, 14f, Color.WHITE, 900), 6f).apply {
                setPadding(m.pi(22f), 0, m.pi(22f), 0)
                contentDescription = words
                setOnClickListener { onTap() }
                Ui.pressable(this, 0.93f)
            }
        private fun pick(v: Boolean) { if (v == video) return; video = v; paint(true); onPick?.invoke() }
        private fun paint(animate: Boolean) {
            for ((btn, on) in listOf(voiceBtn to !video, videoBtn to video)) {
                btn.background = if (on) HP.purpleRun(m, "#9F67FF", "#5B21B6", shadow = false) else null
                val col = if (on) Color.WHITE else Color.parseColor("#5F5876")
                (btn.getChildAt(0) as SvgView).apply { tint = col; invalidate() }
                (btn.getChildAt(1) as TextView).setTextColor(col)
            }
            talkIcon.svg = Svg.of(if (video) VIDEO_LINE else phoneLine(1.8f)); talkIcon.invalidate()
            rateWords.text = if (video) "Video call" else "Voice call"
            rateMins.text = "${rates[if (video) 1 else 0]} coins/min"
            if (animate) { rate.alpha = 0f; rate.translationY = m.px(4f); rate.animate().alpha(1f).translationY(0f).setDuration(250).setInterpolator(DecelerateInterpolator()).start() }
        }
        /** the price per minute (coins) from the server */
        fun setRates(r: IntArray) { if (r.contentEquals(rates)) return; rates = r.copyOf(); paint(false) }
        /** faces of people online (none when nobody is): up to nine show, the others take their turn */
        fun setFaces(list: List<String>) {
            pool = list.distinct()
            if (pool.isEmpty()) { slots.forEachIndexed { i, s -> s.on = false; s.enterAt = 0L; s.first = true; faces[i].visibility = GONE }; return }
            if (Lite.reducedMotion) {
                // motion turned off on the phone: four still faces round the ring, as before
                val still = listOf(-103f to -65f, 103f to -65f, -97f to 69f, 97f to 69f)
                slots.forEachIndexed { i, s ->
                    val a = if (i < still.size) pool.getOrNull(i) else null
                    s.on = false
                    faces[i].visibility = if (a == null) GONE else VISIBLE
                    if (a != null) { (faces[i].getChildAt(0) as RoundFace).set(a); put(i, still[i].first, still[i].second, 0f, 1f, 1f) }
                }
            }
        }
        /** a face's middle at ([dx], [dy]) from the middle of Tap to talk (design units) */
        private fun put(i: Int, dx: Float, dy: Float, floatPx: Float, scale: Float, alpha: Float) {
            val f = faces[i]
            f.translationX = m.px(125f + dx - 22f); f.translationY = m.px(105f + dy - 22f) + floatPx
            f.scaleX = scale; f.scaleY = scale; f.alpha = alpha
        }
        /** which of the nine places are in use: all of them, or as many as there are people, spread round the orbits */
        private fun used(i: Int): Boolean {
            val n = minOf(slots.size, pool.size)
            if (n >= slots.size) return true
            for (k in 0 until n) if (k * slots.size / n == i) return true
            return false
        }
        /**
         * a slot's place: on its orbit (inner: 112 from the middle; outer: wide as the screen lets it, 160 high), each
         * time a little way along it — but never on Tap to talk or its light (98), never closer than 60 to another face
         */
        private fun place(s: Slot) {
            val half = if (width > 0) width / m.z / 2f - 30f else 150f
            fun at(deg: Float, grow: Float): Pair<Float, Float> {
                val a = Math.toRadians(deg.toDouble())
                val rx = if (s.outer) minOf(half, 150f) + grow else 112f + grow
                val ry = if (s.outer) 160f + grow else 112f + grow
                return (rx * Math.cos(a)).toFloat().coerceIn(-half, half) to (ry * Math.sin(a)).toFloat().coerceIn(-165f, 84f)
            }
            repeat(12) {
                val (dx, dy) = at(s.deg + (rnd.nextFloat() * 2f - 1f) * 13f, (rnd.nextFloat() * 2f - 1f) * 8f)
                if (kotlin.math.hypot(dx, dy) < 98f) return@repeat
                if (slots.any { it !== s && (it.on || it.enterAt != 0L) && kotlin.math.hypot(it.dx - dx, it.dy - dy) < 60f }) return@repeat
                s.dx = dx; s.dy = dy
                return
            }
            val (dx, dy) = at(s.deg, 0f)
            s.dx = dx; s.dy = dy
        }
        /** when the next water ring reaches a place [dist] (design units) from the middle of Tap to talk */
        private fun ringReaches(dist: Float, now: Long): Long {
            if (!::talkView.isInitialized || width <= 0) return now
            val cx = stageView.left + talkView.left + talkView.width / 2f
            val cy = stageView.top + talkView.top + talkView.height / 2f
            val top = titleView.bottom + m.px(10f)
            val far = maxOf(kotlin.math.hypot(cx.toDouble(), (cy - top).toDouble()), kotlin.math.hypot((width - cx).toDouble(), (height - cy).toDouble())).toFloat()
            val r0 = m.px(52f)
            val e = ((m.px(dist) - r0) / (far - r0)).coerceIn(0f, 1f)
            val at = ((1f - Math.sqrt((1f - e).toDouble()).toFloat()) * RING_MS).toLong()
            var wait = RING_MS
            for (i in 0 until RINGS) wait = minOf(wait, ((at - (now + i * RING_MS / RINGS)) % RING_MS + RING_MS) % RING_MS)
            return now + wait
        }
        /** every frame */
        private fun stepFaces(amp: Float) {
            if (Lite.reducedMotion || pool.isEmpty()) return
            val now = android.os.SystemClock.uptimeMillis()
            var moving = 0
            slots.forEachIndexed { i, s ->
                if (!used(i)) { if (s.on || s.enterAt != 0L) { s.on = false; s.enterAt = 0L; faces[i].visibility = GONE }; return@forEachIndexed }
                if (!s.on) {
                    moving++
                    if (s.enterAt == 0L) {
                        if (now < s.rest) return@forEachIndexed
                        // the next person (not one showing now; with few people online, the same one at a new place)
                        val shown = slots.filter { it !== s && (it.on || it.enterAt != 0L) }.map { it.face }
                        for (k in pool.indices) { val a = pool[(turn + k) % pool.size]; if (a !in shown) { s.face = a; turn = (turn + k + 1) % pool.size; break } }
                        if (s.face.isEmpty()) return@forEachIndexed
                        place(s)
                        s.enterAt = ringReaches(kotlin.math.hypot(s.dx, s.dy), now) + if (s.first) i * STAGGER else 0L
                        s.first = false
                    }
                    if (now < s.enterAt) return@forEachIndexed
                    s.on = true; s.from = now; s.exitAt = 0L; s.enterAt = 0L
                    (faces[i].getChildAt(0) as RoundFace).set(s.face)
                    put(i, s.dx, s.dy, 0f, 0.65f, 0f)
                    faces[i].visibility = VISIBLE
                }
                val age = now - s.from
                val fl = HP.float(amp, 3600L, i * .23f)
                if (s.exitAt != 0L && now >= s.exitAt) {
                    moving++
                    val k = (now - s.exitAt) / OUT_MS.toFloat()
                    if (k >= 1f) { s.on = false; faces[i].visibility = GONE; s.rest = now + REST_MS }
                    else { val e = zoomOut.getInterpolation(k); put(i, s.dx, s.dy, fl, 1f - 0.3f * e, 1f - e) }
                } else if (age < IN_MS) {
                    moving++
                    val k = age / IN_MS.toFloat()
                    put(i, s.dx, s.dy, fl * k, 0.65f + 0.35f * zoomIn.getInterpolation(k), (k / 0.6f).coerceAtMost(1f))
                } else {
                    // alive: a very small breath (0.98 … 1.02) and the gentle drift, each at its own moment
                    put(i, s.dx, s.dy, fl, 1f + HP.float(0.02f, 4200L, i * .31f), 1f)
                }
            }
            // the turn goes round clockwise: one face at a time (now and then the one across from it too), never more
            // than two away at once
            if (cycleAt == 0L) cycleAt = now + 3200L
            if (now >= cycleAt && moving == 0) {
                val n = slots.size
                var sent = 0
                for (step in 0 until n) {
                    val s = slots[(cursor + step) % n]
                    if (s.on && s.exitAt == 0L && now - s.from > IN_MS + 1500L) {
                        s.exitAt = now; sent++
                        val o = slots[(cursor + step + n / 2) % n]
                        if (rnd.nextFloat() < 0.35f && o !== s && o.on && o.exitAt == 0L && now - o.from > IN_MS + 1500L) o.exitAt = now + STAGGER
                        cursor = (cursor + step + 1) % n
                        break
                    }
                }
                cycleAt = now + CYCLE_MIN + rnd.nextInt(CYCLE_EXTRA)
            }
        }
    }
}
