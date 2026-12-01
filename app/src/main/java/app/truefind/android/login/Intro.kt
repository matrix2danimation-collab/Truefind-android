package app.truefind.android.login

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import app.truefind.android.AvatarArt
import app.truefind.android.T36
import app.truefind.android.Ui
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * 1. GET STARTED — theme 36 "Ice Glass" (owner, 1 Dec 2026: the Welcome screens exactly as the design he picked).
 * One page on the light ice-blue background with faint snowflakes. The purple card with its picture and the words
 * under it slide 1 → 2 → 3, then glide back to 1 and start again; a finger swipe moves them too. The dots, the
 * Get Started button and the rules line stay still. Screen 2 shows people all over India by city (owner: cities,
 * never distances). Drawn on the design's 390-wide board and scaled to fit the phone.
 */
@SuppressLint("ViewConstructor")
internal class IntroStep(ctx: Context, private val page: WelcomePage) : WelcomeStep(ctx) {

    companion object {
        const val BW = 390f
        /** the design's 844 minus the 34 of its phone status bar (the app's page starts under the phone's own) */
        const val BH = 810f
        /** the still part at the bottom: Get Started (56) and the rules line */
        const val FOOT_H = 132f
        const val REST_MS = 3000L     // each screen stays still this long
        const val SLIDE_MS = 650L     // one screen to the next
        const val BACK_MS = 1000L     // from screen 3 back to screen 1
        val EASE = PathInterpolator(0.65f, 0f, 0.35f, 1f)
        private val CARD_SNOW = arrayOf(Art36.CARD_SNOW_1, Art36.CARD_SNOW_2, Art36.CARD_SNOW_3)

        class Words(val label: String, val title: String, val text: String, val feats: List<Pair<String, String>>)
        val WORDS = listOf(
            Words("REAL CONVERSATIONS", "Voice & Video Calls", "Talk to real people across India, anytime.", listOf("star" to "HD voice & video", "coins" to "Pay per minute")),
            Words("ACROSS INDIA", "People All Over India", "See who is online right now, city by city.", listOf("shuffle" to "Random match", "bolt" to "Reconnect")),
            Words("SAFETY", "Safe & Private", "Verified people. Your data stays yours.", listOf("camera" to "Live selfie check", "image" to "Photo review", "ban" to "Block anytime")),
        )
    }

    private val main = Handler(Looper.getMainLooper())
    private var s = 1f            // how much the design board is scaled
    private var w = 0
    private var index = 0
    private var pos = 0
    private var lastMs = 0L
    private var live = false
    private var holding = false
    private var info = false
    private var appShown = true
    private val reduce = android.provider.Settings.Global.getFloat(ctx.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    private var anim: ValueAnimator? = null

    private val stage = Stage(ctx)
    private val snow = WK.artView(ctx, Art36.PAGE_SNOW_W, BW, 844f)
    private val track = Track(ctx)
    private val panels = ArrayList<Panel>()
    private val over = Board(ctx, BW, BH)
    private val dots = Dots(ctx, 3)
    private val foot = Board(ctx, BW, FOOT_H)

    init {
        setBackgroundColor(T36.BG)
        for (i in 0..2) {
            val b = Board(ctx, BW, BH)
            b.addView(card(ctx, i), LK.flp(Ui.dpi(350f), Ui.dpi(412f), Gravity.TOP or Gravity.START, l = 20f, t = 20f))
            b.addView(words(ctx, i), LK.flp(Ui.dpi(342f), -2, Gravity.TOP or Gravity.START, l = 24f, t = 476f))
            val p = Panel(ctx, b)
            panels.add(p); track.addView(p)
        }
        // the dots stay in place above the moving strip
        over.addView(dots, LK.flp(-2, Ui.dpi(8f), Gravity.TOP or Gravity.START, l = 24f, t = 452f))
        over.isClickable = false
        // Get Started and the rules line
        foot.isClickable = true
        val btn = Pill36.button(ctx, "Get Started") { if (live) page.go("login") }
        foot.addView(btn, LK.flp(Ui.dpi(342f), Ui.dpi(56f), Gravity.TOP or Gravity.START, l = 24f))
        foot.addView(Pill36.rules(ctx, page.layer, false), LK.flp(Ui.dpi(342f), -2, Gravity.TOP or Gravity.START, l = 24f, t = 72f))
        stage.addView(snow); stage.addView(track); stage.addView(over); stage.addView(foot)
        addView(stage, LayoutParams(-1, -1))
        dots.set(0, false)
    }

    // ═════════════════ the three screens ═════════════════
    /** the purple card (350 × 412, round 34) with white snow and the screen's picture (scaled .92) */
    private fun card(ctx: Context, i: Int): View {
        val box = FrameLayout(ctx).apply {
            clipChildren = false
            background = CssBox(T36.HERO, 34f, shadows = listOf(Sh(0f, 10f, 30f, 0f, Color.argb(20, 0, 0, 0))))
        }
        val inner = FrameLayout(ctx).apply {
            outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: Outline) { o.setRoundRect(0, 0, v.width, v.height, Ui.dp(34f)) } }
            clipToOutline = true
        }
        inner.addView(WK.artView(ctx, CARD_SNOW[i], 350f, 412f), FrameLayout.LayoutParams(-1, -1))
        val art = when (i) { 0 -> callsArt(ctx); 1 -> citiesArt(ctx); else -> safetyArt(ctx) }
        art.pivotX = 0f; art.pivotY = 0f; art.scaleX = 0.92f; art.scaleY = 0.92f
        inner.addView(art, LK.flp(Ui.dpi(350f), Ui.dpi(380f), Gravity.TOP or Gravity.START, l = 14f, t = 20f))
        box.addView(inner, FrameLayout.LayoutParams(-1, -1))
        return box
    }

    /** the words under the card: small label with the sky dot, title, line, and the features with thin bars */
    private fun words(ctx: Context, i: Int): View {
        val d = WORDS[i]
        val col = LK.col(ctx)
        val head = LK.row(ctx)
        head.addView(View(ctx).apply { background = CssBox(T36.SKY, 4f) }, LK.lp(Ui.dpi(8f), Ui.dpi(8f), r = 8f))
        head.addView(T36.t(ctx, d.label, 13f, T36.PRI, 700, ls = 1.82f))
        col.addView(head)
        col.addView(T36.t(ctx, d.title, 30f, T36.INK, 900, 1.14f), LK.lp(-1, -2, t = 8f))
        col.addView(T36.t(ctx, d.text, 15f, T36.MUT, 400, 1.45f), LK.lp(-1, -2, t = 8f))
        // the features wrap like the design's flex-wrap (gap 8 down, 12 across; the thin bars are items too)
        val feats = FlowRow(ctx, 12f, 8f)
        for ((k, f) in d.feats.withIndex()) {
            if (k > 0) feats.addView(View(ctx).apply { setBackgroundColor(T36.LINE) }, ViewGroup.LayoutParams(Ui.dpi(1f), Ui.dpi(16f)))
            val item = LK.row(ctx)
            item.addView(WK.icoView(ctx, Art36.icon(f.first), T36.PRI, 16f), LK.lp(Ui.dpi(16f), Ui.dpi(16f), r = 6f))
            item.addView(T36.t(ctx, f.second, 13f, T36.INK, 700).apply { maxLines = 1 })
            feats.addView(item, ViewGroup.LayoutParams(-2, -2))
        }
        col.addView(feats, LK.lp(-1, -2, t = 14f))
        return col
    }

    /** screen 1: the ringing phone and the five feature pills */
    private fun callsArt(ctx: Context): FrameLayout {
        val art = Board(ctx, 350f, 380f)
        val phone = LK.col(ctx, Gravity.CENTER_HORIZONTAL).apply {
            background = CssBox(LK.c("#16112A"), 36f, 6f, LK.c("#0B0816"), shadows = listOf(Sh(0f, 18f, 40f, 0f, Color.argb(77, 10, 5, 30))))
            setPadding(Ui.dpi(6f), Ui.dpi(28f), Ui.dpi(6f), Ui.dpi(22f))
        }
        val soft = LK.c("#D6D0EC")
        val top = LK.row(ctx)
        top.addView(WK.icoView(ctx, Art36.icon("video", 2f), soft, 14f), LK.lp(Ui.dpi(14f), Ui.dpi(14f), r = 6f))
        top.addView(T36.t(ctx, "Incoming video call", 12f, soft, 700))
        phone.addView(top)
        phone.addView(Pill36.face(ctx, "Aarohi", 84f, ring = true, online = true), LK.lp(Ui.dpi(90f), Ui.dpi(90f), t = 13f))
        phone.addView(T36.t(ctx, "Aarohi", 18f, Color.WHITE, 700), LK.lp(t = 7f))
        val ver = LK.row(ctx)
        val tick = FrameLayout(ctx).apply { background = CssBox(LK.c("#22C55E"), 7f) }
        tick.addView(WK.icoView(ctx, Art36.icon("check", 3.4f), Color.WHITE, 9f), FrameLayout.LayoutParams(Ui.dpi(9f), Ui.dpi(9f), Gravity.CENTER))
        ver.addView(tick, LK.lp(Ui.dpi(14f), Ui.dpi(14f), r = 5f))
        ver.addView(T36.t(ctx, "Verified · Mumbai", 12f, soft, 700))
        phone.addView(ver, LK.lp(t = 4f))
        phone.addView(Bars(ctx), LK.lp(Ui.dpi(104f), Ui.dpi(36f), t = 12f))
        phone.addView(T36.t(ctx, "Ringing...", 12f, LK.c("#B5ADD3"), 700), LK.lp(t = 4f))
        phone.addView(View(ctx), LK.lp(1, 0, weight = 1f))
        val btns = LK.row(ctx)
        for ((k, b) in listOf(Triple("#EF4444", 135f, "Decline"), Triple("#22C55E", 0f, "Accept")).withIndex()) {
            val c = LK.col(ctx, Gravity.CENTER_HORIZONTAL)
            val ball = FrameLayout(ctx).apply { background = CssBox(LK.c(b.first), 26f) }
            ball.addView(WK.icoView(ctx, Art36.icon("phone", 2.2f), Color.WHITE, 22f).apply { rotation = b.second }, FrameLayout.LayoutParams(Ui.dpi(22f), Ui.dpi(22f), Gravity.CENTER))
            c.addView(ball, LK.lp(Ui.dpi(52f), Ui.dpi(52f)))
            c.addView(T36.t(ctx, b.third, 11f, soft, 700), LK.lp(t = 4f))
            btns.addView(c, LK.lp(l = if (k == 0) 0f else 34f))
        }
        phone.addView(btns)
        art.addView(phone, LK.flp(Ui.dpi(188f), Ui.dpi(324f), Gravity.TOP or Gravity.START, l = 8f, t = 18f))
        val pills = listOf(
            Triple("radio", "Live Rooms", "#EF4444"), Triple("music", "Dance Rooms", "#DB2777"), Triple("game", "Games", "#6C4BFF"),
            Triple("star", "Expert Talk", "#D97706"), Triple("chat", "Unlimited chat", "#16A34A"),
        )
        val xs = floatArrayOf(172f, 194f, 184f, 200f, 176f); val ys = floatArrayOf(34f, 94f, 154f, 214f, 274f)
        for ((k, p) in pills.withIndex()) {
            val pill = Pill36.pill(ctx, Pill36.icCircle(ctx, p.first, LK.c(p.third)), p.second, if (k == 0) LK.c("#EF4444") else null)
            art.addView(pill, LK.flp(-2, Ui.dpi(46f), Gravity.TOP or Gravity.START, l = xs[k], t = ys[k]))
        }
        return art
    }

    /** screen 2: the map tile with the pin, two people online with their cities, and city tags (no distances) */
    private fun citiesArt(ctx: Context): FrameLayout {
        val art = Board(ctx, 350f, 380f)
        art.addView(WK.artView(ctx, Art36.ART_MAP, 260f, 260f), LK.flp(Ui.dpi(260f), Ui.dpi(260f), Gravity.TOP or Gravity.START, l = 45f, t = 96f))
        art.addView(Pill36.pill(ctx, Pill36.icCircle(ctx, "pin", LK.c("#E11D48")), "All over India"), LK.flp(-2, Ui.dpi(46f), Gravity.TOP or Gravity.START, t = 6f))
        val green = View(ctx).apply { background = CssBox(LK.c("#22C55E"), 6f, 2f, LK.c("#DCFCE7")) }
        art.addView(Pill36.pill(ctx, green, "24 online now", padL = 14f, leadW = 12f), LK.flp(-2, Ui.dpi(46f), Gravity.TOP or Gravity.START, l = 211f, t = 6f))
        art.addView(Pill36.person(ctx, "Ananya", "Delhi · Online"), LK.flp(-2, Ui.dpi(58f), Gravity.TOP or Gravity.START, t = 76f))
        art.addView(Pill36.person(ctx, "Riya", "Indore · Online"), LK.flp(-2, Ui.dpi(58f), Gravity.TOP or Gravity.START, l = 192f, t = 92f))
        for ((name, x, y) in listOf(Triple("Pune", 58f, 290f), Triple("Lucknow", 250f, 232f))) {
            val tag = T36.t(ctx, name, 12f, Color.WHITE, 700).apply {
                background = CssBox(Color.argb(199, 28, 20, 48), 10f)
                setPadding(Ui.dpi(9f), Ui.dpi(2f), Ui.dpi(9f), Ui.dpi(2f))
            }
            art.addView(tag, LK.flp(-2, -2, Gravity.TOP or Gravity.START, l = x, t = y))
        }
        return art
    }

    /** screen 3: the green shield and the three safety pills */
    private fun safetyArt(ctx: Context): FrameLayout {
        val art = Board(ctx, 350f, 380f)
        art.addView(WK.artView(ctx, Art36.ART_SHIELD_G, 232f, 232f), LK.flp(Ui.dpi(232f), Ui.dpi(232f), Gravity.TOP or Gravity.START, l = 60f, t = 30f))
        for ((p, xy) in listOf(Triple("check", "Verified", "#16A34A") to (0f to 72f), Triple("lock", "Private", "#6C4BFF") to (236f to 136f),
            Triple("flag", "Report & block", "#E11D48") to (14f to 262f))) {
            art.addView(Pill36.pill(ctx, Pill36.icCircle(ctx, p.first, LK.c(p.third)), p.second), LK.flp(-2, Ui.dpi(46f), Gravity.TOP or Gravity.START, l = xy.first, t = xy.second))
        }
        return art
    }

    private fun openInfo(what: String) {
        if (info) return
        info = true; plan()
        InfoSheet.open(page.layer, what) { info = false; plan() }
    }

    // ═════════════════ moving the screens ═════════════════
    private fun setTrack(x: Float) { track.translationX = x }

    private fun goTo(i: Int, ms: Long) {
        val k = i.coerceIn(0, 2)
        val d = if (reduce) 0L else ms
        pos = k; lastMs = d
        if (index != k) { index = k; dots.set(k, !reduce) }
        anim?.cancel()
        val to = -k * w.toFloat()
        if (d <= 0L || w == 0) { setTrack(to); plan(); return }
        val from = track.translationX
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = d; interpolator = EASE
            addUpdateListener { setTrack(from + (to - from) * (it.animatedValue as Float)) }
            start()
        }
        plan()
    }

    /** auto-slide: 1 → 2 → 3, then back to 1 (waits while a finger is on it, the rules are open or the app is away) */
    private val auto = Runnable {
        if (!live || holding || info || w == 0) return@Runnable
        if (!appShown) { plan(); return@Runnable }
        if (pos < 2) goTo(pos + 1, SLIDE_MS) else goTo(0, BACK_MS)
    }
    private fun plan() {
        main.removeCallbacks(auto)
        if (page.layer.preview.contains("still")) return // test pictures of one screen
        if (live && !holding && !info && w > 0) main.postDelayed(auto, lastMs + REST_MS)
    }

    // the finger
    private var downX = 0f; private var downY = 0f; private var downT = 0L
    private var tracking = false; private var dragging = false; private var dx = 0f

    private fun touch(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                tracking = live && !info && e.y < foot.top
                dragging = false; dx = 0f
                downX = e.x; downY = e.y; downT = SystemClock.uptimeMillis()
                return tracking
            }
            MotionEvent.ACTION_MOVE -> {
                if (!tracking) return false
                val mx = (e.x - downX) / Ui.density; val my = (e.y - downY) / Ui.density
                if (!dragging) {
                    if (abs(my) > 14f && abs(my) > abs(mx)) { tracking = false; return false } // up/down, not a swipe
                    if (abs(mx) < 8f) return true
                    dragging = true; holding = true; plan()
                    anim?.cancel()
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                dx = e.x - downX
                val edge = (pos == 0 && dx > 0) || (pos == 2 && dx < 0) // nothing further: soft pull
                setTrack(-pos * w + (if (edge) dx * 0.3f else dx))
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (!tracking) return false
                tracking = false
                if (!dragging) return true
                dragging = false; holding = false
                val v = (dx / Ui.density) / max(1L, SystemClock.uptimeMillis() - downT)
                var i = pos
                if (e.actionMasked == MotionEvent.ACTION_UP) {
                    if ((dx < -w * 0.18f || v < -0.45f) && i < 2) i += 1
                    else if ((dx > w * 0.18f || v > 0.45f) && i > 0) i -= 1
                }
                goTo(i, SLIDE_MS)
                return true
            }
        }
        return tracking
    }

    override fun setLive(v: Boolean) { live = v; plan() }
    override fun appVisible(v: Boolean) { appShown = v; plan() }
    override fun dispose() { live = false; main.removeCallbacksAndMessages(null); anim?.cancel(); dots.stop() }
    override fun preview(variant: String, open: String) {
        when {
            variant.contains("2") -> goTo(1, 0)
            variant.contains("3") -> goTo(2, 0)
        }
        if (variant.contains("still")) { live = false; main.removeCallbacks(auto) }
        if (open == "rules" || open == "privacy") openInfo(open)
    }

    // ═════════════════ layout ═════════════════
    /** the page: the snow, the moving strip, the dots above it, Get Started at the bottom */
    private inner class Stage(ctx: Context) : ViewGroup(ctx) {
        init { clipChildren = true }
        override fun onMeasure(wSpec: Int, hSpec: Int) {
            val ww = MeasureSpec.getSize(wSpec); val hh = MeasureSpec.getSize(hSpec)
            setMeasuredDimension(ww, hh)
            if (ww <= 0 || hh <= 0) return
            val ns = max(0.4f, min(ww / Ui.dp(BW), hh / Ui.dp(BH)))
            if (ns != s || ww != w) {
                s = ns
                val first = w == 0
                w = ww
                anim?.cancel(); setTrack(-pos * w.toFloat())
                if (first) plan()
            }
            snow.measure(MeasureSpec.makeMeasureSpec(ww, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(hh, MeasureSpec.EXACTLY))
            track.measure(MeasureSpec.makeMeasureSpec(ww * 3, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(hh, MeasureSpec.EXACTLY))
            over.measure(0, 0)
            foot.measure(0, 0)
        }
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val ww = r - l; val hh = b - t
            snow.layout(0, 0, ww, hh)
            track.layout(0, 0, ww * 3, hh)
            place(over, ww, 0)
            // the still bottom part sits at the bottom of the page, whatever the phone's height
            place(foot, ww, hh - (Ui.dp(FOOT_H) * s).roundToInt())
        }
        override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
            // a swipe that starts on a screen is ours; taps on Get Started and the rules stay with them
            if (e.actionMasked == MotionEvent.ACTION_DOWN) { touch(e); return false }
            if (!tracking) return false
            touch(e)
            return dragging
        }
        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean = touch(e) || e.actionMasked == MotionEvent.ACTION_DOWN && tracking
    }

    /** puts a design board at the centre (left = (w − 390·s) / 2), scaled by s from its top-left corner */
    private fun place(b: Board, ww: Int, top: Int) {
        b.pivotX = 0f; b.pivotY = 0f; b.scaleX = s; b.scaleY = s
        val left = ((ww - Ui.dp(BW) * s) / 2f).roundToInt()
        b.layout(left, top, left + b.measuredWidth, top + b.measuredHeight)
    }

    /** the strip of three screens side by side (moved by translationX) */
    private inner class Track(ctx: Context) : ViewGroup(ctx) {
        override fun onMeasure(wSpec: Int, hSpec: Int) {
            val ww = MeasureSpec.getSize(wSpec); val hh = MeasureSpec.getSize(hSpec)
            setMeasuredDimension(ww, hh)
            for (i in 0 until childCount) getChildAt(i).measure(MeasureSpec.makeMeasureSpec(ww / 3, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(hh, MeasureSpec.EXACTLY))
        }
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val pw = (r - l) / 3
            for (i in 0 until childCount) getChildAt(i).layout(i * pw, 0, (i + 1) * pw, b - t)
        }
    }

    /** one screen: see-through (the snow shows), with its design board */
    @SuppressLint("ViewConstructor")
    private inner class Panel(ctx: Context, val board: Board) : ViewGroup(ctx) {
        init { clipChildren = true; addView(board) }
        override fun onMeasure(wSpec: Int, hSpec: Int) {
            setMeasuredDimension(MeasureSpec.getSize(wSpec), MeasureSpec.getSize(hSpec))
            board.measure(0, 0)
        }
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) = place(board, r - l, 0)
    }

    /** the voice wave on the phone (13 bars) */
    private class Bars(ctx: Context) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#A78BFA") }
        private val hs = floatArrayOf(8f, 14f, 22f, 30f, 18f, 26f, 34f, 22f, 16f, 28f, 20f, 12f, 8f)
        override fun onDraw(c: Canvas) {
            val k = Ui.density
            for ((i, h) in hs.withIndex()) {
                val x = i * 8f * k; val y = (36f - h) / 2f * k
                c.drawRoundRect(x, y, x + 4f * k, y + h * k, 2f * k, 2f * k, p)
            }
        }
    }
}

/** The theme-36 pieces of the Welcome screens: white pills, people cards, faces, the big button, the rules line. */
internal object Pill36 {
    private fun mixWhite(c: Int, k: Float): Int = Color.rgb(
        (Color.red(c) + (255 - Color.red(c)) * k).roundToInt(), (Color.green(c) + (255 - Color.green(c)) * k).roundToInt(), (Color.blue(c) + (255 - Color.blue(c)) * k).roundToInt())

    /** a round icon (30) on the icon's own colour, very light */
    fun icCircle(ctx: Context, icon: String, color: Int, size: Float = 30f, isz: Float = 16f): View = FrameLayout(ctx).apply {
        background = CssBox(mixWhite(color, 0.84f), size / 2f)
        addView(WK.icoView(ctx, Art36.icon(icon), color, isz), FrameLayout.LayoutParams(Ui.dpi(isz), Ui.dpi(isz), Gravity.CENTER))
        layoutParams = LinearLayout.LayoutParams(Ui.dpi(size), Ui.dpi(size))
    }

    /** a white pill (46 high): lead (icon circle or dot), bold words, maybe a red live dot */
    fun pill(ctx: Context, lead: View, label: String, liveDot: Int? = null, padL: Float = 8f, leadW: Float = 30f): LinearLayout = LK.row(ctx).apply {
        background = CssBox(Color.WHITE, 23f, shadows = listOf(Sh(0f, 8f, 22f, 0f, Color.argb(41, 20, 10, 40))))
        setPadding(Ui.dpi(padL), 0, Ui.dpi(14f), 0)
        addView(lead, LK.lp(Ui.dpi(leadW), Ui.dpi(leadW), r = 8f))
        addView(LK.one(T36.t(ctx, label, 14f, LK.c("#1C1430"), 700)))
        if (liveDot != null) addView(View(ctx).apply { background = CssBox(liveDot, 4f) }, LK.lp(Ui.dpi(8f), Ui.dpi(8f), l = 8f))
    }

    /** a person card (58 high): face with the green dot, name, city line */
    fun person(ctx: Context, name: String, line: String): LinearLayout = LK.row(ctx).apply {
        background = CssBox(Color.WHITE, 29f, shadows = listOf(Sh(0f, 10f, 24f, 0f, Color.argb(46, 20, 10, 40))))
        setPadding(Ui.dpi(8f), 0, Ui.dpi(16f), 0)
        addView(face(ctx, name, 42f, ring = false, online = true), LK.lp(Ui.dpi(42f), Ui.dpi(42f), r = 10f))
        val t = LK.col(ctx)
        t.addView(T36.t(ctx, name, 15f, LK.c("#1C1430"), 700))
        t.addView(T36.t(ctx, line, 12f, LK.c("#5E5873"), 700))
        addView(t)
    }

    /** the app's own drawn face in a circle; [ring] = 3 white around it, [online] = the green dot at the bottom right */
    fun face(ctx: Context, key: String, sizeDp: Float, ring: Boolean, online: Boolean): FrameLayout = FrameLayout(ctx).apply {
        clipChildren = false
        val pad = if (ring) 3f else 0f
        if (ring) addView(View(ctx).apply { background = CssBox(Color.WHITE, sizeDp / 2f + pad) }, FrameLayout.LayoutParams(-1, -1))
        val img = ImageView(ctx).apply { setImageBitmap(AvatarArt.forKey(key, true, Ui.dpi(sizeDp))); scaleType = ImageView.ScaleType.FIT_CENTER }
        addView(img, LK.flp(Ui.dpi(sizeDp), Ui.dpi(sizeDp), Gravity.CENTER))
        if (online) {
            val ds = max(12f, (sizeDp * 0.22f).roundToInt().toFloat())
            val border = max(2f, (ds / 5f).toInt().toFloat())
            addView(View(ctx).apply { background = CssBox(LK.c("#22C55E"), ds / 2f, border, Color.WHITE) },
                LK.flp(Ui.dpi(ds), Ui.dpi(ds), Gravity.BOTTOM or Gravity.END, r = pad, b = pad))
        }
    }

    /** the big purple button of theme 36: 56 high, round, a thin white edge, the purple glow; words + arrow */
    fun button(ctx: Context, label: String, onTap: () -> Unit): FrameLayout = FrameLayout(ctx).apply {
        clipChildren = false
        background = CssBox(T36.PRI, 28f, 1f, T36.a(Color.WHITE, 0.28f), shadows = listOf(Sh(0f, 10f, 26f, 0f, T36.a(T36.PRI, 0.45f))))
        contentDescription = label
        val row = LK.row(ctx, Gravity.CENTER)
        row.addView(T36.t(ctx, label, 17f, Color.WHITE, 700))
        row.addView(WK.icoView(ctx, Art36.icon("ar", 2.4f), Color.WHITE, 20f), LK.lp(Ui.dpi(20f), Ui.dpi(20f), l = 10f))
        addView(row, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        LK.click(this, 0.985f) { onTap() }
    }

    /** "By continuing I accept the Community Guidelines, Terms of Use & Privacy Policy." (12, the links bold purple) */
    fun rules(ctx: Context, layer: LoginLayer, center: Boolean): LText = WK.linked36(ctx, 12f, T36.MUT, T36.PRI, 1.5f,
        "By continuing I accept the " to null, "Community Guidelines" to { layer.openSite("/community-guidelines") }, ", " to null,
        "Terms of Use" to { layer.openSite("/terms") }, " & " to null, "Privacy Policy" to { layer.openSite("/privacy") }, "." to null).apply {
        if (center) gravity = Gravity.CENTER_HORIZONTAL
    }
}

/** A box of a fixed design size (dp), whatever room its parent gives (it is scaled from outside). */
@SuppressLint("ViewConstructor")
internal class Board(ctx: Context, private val wDp: Float, private val hDp: Float) : FrameLayout(ctx) {
    init { clipChildren = false; clipToPadding = false }
    override fun onMeasure(wSpec: Int, hSpec: Int) =
        super.onMeasure(MeasureSpec.makeMeasureSpec(Ui.dpi(wDp), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(Ui.dpi(hDp), MeasureSpec.EXACTLY))
}

/** The page dots (theme 36): 8 high, the picked one 24 long in purple, the others 8 in lavender; .45 s glide. */
@SuppressLint("ViewConstructor")
internal class Dots(ctx: Context, private val n: Int) : View(ctx) {
    private val k = FloatArray(n)          // 0 = small dot, 1 = the long one
    private var anim: ValueAnimator? = null
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ease = PathInterpolator(0.25f, 0.1f, 0.25f, 1f)
    fun set(i: Int, animate: Boolean) {
        anim?.cancel()
        val from = k.copyOf()
        if (!animate) { for (j in 0 until n) k[j] = if (j == i) 1f else 0f; invalidate(); return }
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 450; interpolator = ease
            addUpdateListener { a -> val t = a.animatedValue as Float; for (j in 0 until n) k[j] = from[j] + ((if (j == i) 1f else 0f) - from[j]) * t; invalidate() }
            start()
        }
    }
    fun stop() { anim?.cancel() }
    override fun onMeasure(wSpec: Int, hSpec: Int) {
        // n dots of 8, one of them 24 long, 6 apart
        setMeasuredDimension(Ui.dpi(8f * n + 16f + 6f * (n - 1)), Ui.dpi(8f))
    }
    override fun onDraw(c: Canvas) {
        var x = 0f
        val r = Ui.dp(4f)
        for (j in 0 until n) {
            val ww = Ui.dp(8f + 16f * k[j])
            p.color = blend(T36.TINT2, T36.PRI, k[j])
            c.drawRoundRect(x, 0f, x + ww, Ui.dp(8f), r, r, p)
            x += ww + Ui.dp(6f)
        }
    }
    private fun blend(a: Int, b: Int, t: Float): Int = Color.argb(
        (Color.alpha(a) + (Color.alpha(b) - Color.alpha(a)) * t).roundToInt(), (Color.red(a) + (Color.red(b) - Color.red(a)) * t).roundToInt(),
        (Color.green(a) + (Color.green(b) - Color.green(a)) * t).roundToInt(), (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).roundToInt())
}

/** Children in lines like CSS flex-wrap: [gapX] between items, [gapY] between lines, each line centred up and down. */
internal class FlowRow(ctx: Context, private val gapX: Float, private val gapY: Float) : ViewGroup(ctx) {
    private val lineOf = ArrayList<Int>()
    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val maxW = if (MeasureSpec.getMode(wSpec) == MeasureSpec.UNSPECIFIED) Int.MAX_VALUE else MeasureSpec.getSize(wSpec)
        val gx = Ui.dp(gapX).roundToInt(); val gy = Ui.dp(gapY).roundToInt()
        var x = 0; var lineH = 0; var h = 0; var line = 0; var widest = 0
        lineOf.clear()
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            // each child's own size when it has one (the thin bars: 1 × 16), else as wide as its content
            val lp = c.layoutParams
            val ws = if (lp != null && lp.width > 0) MeasureSpec.makeMeasureSpec(lp.width, MeasureSpec.EXACTLY) else MeasureSpec.makeMeasureSpec(maxW, MeasureSpec.AT_MOST)
            val hs = if (lp != null && lp.height > 0) MeasureSpec.makeMeasureSpec(lp.height, MeasureSpec.EXACTLY) else MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
            c.measure(ws, hs)
            val cw = c.measuredWidth
            if (x > 0 && x + gx + cw > maxW) { h += lineH + gy; line++; x = 0; lineH = 0 }
            x += (if (x > 0) gx else 0) + cw
            widest = max(widest, x)
            lineH = max(lineH, c.measuredHeight)
            lineOf.add(line)
        }
        h += lineH
        setMeasuredDimension(if (MeasureSpec.getMode(wSpec) == MeasureSpec.EXACTLY) MeasureSpec.getSize(wSpec) else widest, h)
    }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val gx = Ui.dp(gapX).roundToInt(); val gy = Ui.dp(gapY).roundToInt()
        var i = 0; var y = 0
        while (i < childCount) {
            val line = lineOf[i]
            var j = i; var lineH = 0
            while (j < childCount && lineOf[j] == line) { lineH = max(lineH, getChildAt(j).measuredHeight); j++ }
            var x = 0
            for (k in i until j) {
                val c = getChildAt(k)
                val top = y + (lineH - c.measuredHeight) / 2
                c.layout(x, top, x + c.measuredWidth, top + c.measuredHeight)
                x += c.measuredWidth + gx
            }
            y += lineH + gy
            i = j
        }
    }
}
