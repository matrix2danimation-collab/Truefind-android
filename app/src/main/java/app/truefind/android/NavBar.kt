package app.truefind.android

import androidx.core.graphics.withSave

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View

/**
 * True Find bottom bar — native copy of components/BottomNav.jsx:
 * Home · Explore · Expert Talk · Reconnect (owner, 1 Dec later: the Games tab left the bar — Games is now the round
 * purple button that floats above the bar at the bottom right, on every page that has the bar; on Explore it sits
 * above the Voice / Video / Random panel. A tap on it opens Games with the circle reveal of the owner's recording
 * (PageFx.Kind.REVEAL). Before that: Home · Explore · Expert Talk · Games · Reconnect (owner, 1 Dec: Expert Talk in the centre, Reconnect at the right end; Wallet tab out, Games and Expert Talk in; 30 Nov: the Call Back tab and the heart "Find" tab are gone —
 * everyone you talked to on a call is in Reconnect, with the chat and calling back; Reconnect carries the red count
 * of unread messages). Same sizes (the web's f(n, min) on a 853 design), colours; a tapped tab's icon (only the icon, not its name) pops: dips to .8, then back a touch past full size (owner, 3 Dec).
 * Owner, 1 Dec: the lit tab has no purple glow behind it and no underline — only its purple icon and bold name.
 * It shows on Home, Explore and Reconnect only (NativePages decides).
 * The view is [fabRoomPx] + [shadowPx] taller than the bar: the strip right above the bar only draws the
 * bar's soft shadow, the room above it holds the round Games button; both let every other touch through.
 * Owner, 28 Dec 2026 (his pick "D" of four, after YouTube's bar): 48 dp high, five plain black line icons of one
 * thickness; the open tab's icon is filled and only it has its name under it. Explore reads "Explore" with the same
 * search sign for boys and girls (it was "Go Online" with a mic for girls; the page it opens is unchanged). No purple,
 * no dot under the name, no box round Open Chat's globe; the Live sign stands still (only its middle dot is red).
 * Owner's rules (19 Nov): a tap on the bar never vibrates the phone; the count is only the
 * number in its red badge (no growing "live" ring, no blinking); on Explore the bar has no top line or
 * shadow, so Explore's Voice / Video / Random panel and the bar read as one piece ([seamless]).
 */
@SuppressLint("ViewConstructor")
class NavBar(ctx: Context, private val onTab: (key: String, path: String) -> Unit) : android.widget.FrameLayout(ctx) {

    class Item(val key: String, val label: String, val path: String)
    // Reconnect keeps Recent's key and address (/chats): the Back steps Wallet → Reconnect → Explore → Home stay as they were
    // owner, 1 Dec: Home · Explore · Expert Talk · Games · Reconnect (Expert Talk in the centre, Reconnect last at the right) — the Wallet tab is gone (the Wallet still opens
    // from Home's coin balance at the top, Explore's coins and Settings → Wallet)
    // owner, 1 Dec (later): Games is out of the bar (the round button above it): Home · Explore · Expert Talk · Reconnect
    // owner, 3 Dec 2026: Live in the very centre (after Explore, before Expert Talk) — the blinking red dot with three
    // half-circle waves going out on each side; it opens Live Rooms (/live)
    // owner, 22 Dec 2026: Open Chat in Expert Talk's place ("एक्सपर्ट टॉक की जगह पर लगाएंगे"), with its own globe sign
    private val items = listOf(Item("home", "Home", "/"), Item("explore", "Explore", "/explore"),
        Item("live", "Live", "/live"), Item("open", "Open Chat", "/open-chat"), Item("recent", "Reconnect", "/chats"))


    private val INK = Ui.c("#0F0F0F")
    private val wDp: Float get() = minOf(resources.displayMetrics.widthPixels / resources.displayMetrics.density, 480f)
    /** f(n, min): max(min px, min(100vw, 480px) / 853 * n) */
    private fun f(n: Float, min: Float) = maxOf(min, wDp / 853f * n)
    private fun u(n: Float) = wDp / 853f * n
    val barDp: Float get() = 48f
    val barPx: Int get() = Ui.dpi(barDp)
    val shadowPx = Ui.dpi(16f)

    // ── the round Games button (owner, 1 Dec): above the bar at the bottom right ──
    /** tapped: opens Games; x / y = the button's centre in the bar's parent (where the circle reveal starts) */
    var onGames: (x: Float, y: Float) -> Unit = { _, _ -> }
    /** Explore: how high its Voice / Video / Random panel is (px) — the button sits above it there */
    var exploreLift: () -> Float = { 0f }
    private val fabD = Ui.dp(56f)
    private val CYCLE = 7000L
    private val fabGap = Ui.dp(16f)          // between the button and what is under it (the bar, Explore's panel)
    private val fabSide = Ui.dp(16f)         // from the right edge
    private val fabMaxLift = Ui.dp(160f)
    /** the room above the bar's shadow strip that holds the button (it never grows: the view keeps one height) */
    val fabRoomPx: Int = Ui.dpi(56f + 16f + 160f + 12f)
    /** how far above the bar's top the button reaches on Home / Reconnect (the "Never miss a call" card goes above it) */
    val fabAbovePx: Int get() = (fabGap + fabD + Ui.dp(8f)).toInt()
    private val barTop: Float get() = (fabRoomPx + shadowPx).toFloat()
    private var liftFrac = 0f                 // 0 on Home / Reconnect, 1 on Explore (moves with the tab slide)
    private var liftAnim: ValueAnimator? = null
    private var fabScale = 1f
    /** 0 = the Games button in its place, 1 = slid away below the bar's top (Home while it is scrolled down) */
    private var away = 0f
    private var awayAnim: ValueAnimator? = null
    private var awayWant = false
    /** Home (owner, 5 Dec 2026): the round Games button slides down out of the way while the page is scrolled down */
    fun fabAway(on: Boolean) { scrollAway = on; applyAway(on || holdAway) }
    private var scrollAway = false
    /** the background-steps strip above the bar (NotifyPrompt, owner 6 Dec) keeps the Games button away while it shows */
    var holdAway = false
        set(v) { if (field != v) { field = v; applyAway(scrollAway || v) } }
    private fun applyAway(on: Boolean) {
        if (on == awayWant) return
        awayWant = on
        awayAnim?.cancel()
        if (!isShown || !isAttachedToWindow) { away = if (on) 1f else 0f; invalidate(); return }
        val from = away
        awayAnim = ValueAnimator.ofFloat(from, if (on) 1f else 0f).apply {
            duration = if (on) 220 else 260
            interpolator = if (on) android.view.animation.AccelerateInterpolator(1.4f) else android.view.animation.OvershootInterpolator(1.3f)
            addUpdateListener { away = it.animatedValue as Float; invalidate() }
            start()
        }
    }
    private var fabAnim: ValueAnimator? = null
    private var fabDown = false

    var current = "home"          // the tab of the page on screen
        set(v) {
            if (field != v) {
                field = v; pressed = null
                // the button rises above Explore's panel and comes down again with the tab slide (200 ms, the same curve);
                // a page without the bar ("") leaves it where it is, so it stays put while Games opens over it
                if (v.isNotEmpty()) liftTo(if (v == "explore" && !girlExplore) 1f else 0f)
                invalidate()
            }
        }
    private var pressed: String? = null   // tapped, lit at once while its page opens
    private var pressedAt = 0L
    private var touched: String? = null   // a finger is on this tab: lit from the moment it touches (as FRND's bar answers a touch)
    var unread = 0
        set(v) { if (field != v) { val was = field; field = v; onUnread?.invoke(v); if (v > 0 && was == 0) popBadge() else invalidate() } }
    /** Home's bell follows the same unread count (owner, 5 Dec 2026) */
    var onUnread: ((Int) -> Unit)? = null
    /** Explore: no top line and no shadow, so the panel above and the bar are one piece */
    var seamless = false
        set(v) { if (field != v) { field = v; invalidate() } }
    /** a girl's Explore is her Go Online page (owner, 2 Dec 2026): no round Games button there */
    var girlExplore = false
        set(v) { if (field != v) { field = v; if (current == "explore") liftTo(if (v) 0f else 1f); invalidate() } }
    // owner, 7 Dec 2026: the round Games button is on Home only — no other page shows it
    // owner, 12 Dec 2026: the round black Games button is off (Home's Games tile opens Games) — never shown, never tapped
    private val fabHidden: Boolean get() = true
    /** her Go Online state: while a girl is online her Explore icon carries a small green dot, on every page that has the bar */
    var girlOnline = false
        set(v) { if (field != v) { field = v; invalidate() } }

    // the five signs, one line thickness (1.9 on 24); filled = the open tab
    private class Sign(val off: Svg, val on: Svg)
    private val signs = mapOf(
        "home" to Sign(line("<path d=\"$HOME\"/>"), line("<path d=\"$HOME\" fill=\"currentColor\" stroke=\"none\"/>")),
        "explore" to Sign(line(FIND), line(FIND, 2.9f)),
        "live" to Sign(line(WAVES + dot(2.4f)), line(WAVES + dot(2.9f), 2.5f)),
        "open" to Sign(line("<circle cx=\"12\" cy=\"12\" r=\"9\"/><path d=\"$GLOBE\"/>"),
            line("<circle cx=\"12\" cy=\"12\" r=\"9\" fill=\"currentColor\"/><path d=\"$GLOBE\" stroke=\"#ffffff\" stroke-width=\"1.5\"/>")),
        "recent" to Sign(line(BUBBLE + BUBBLE2), line(BUBBLE.replace("/>", " fill=\"currentColor\"/>") + BUBBLE2)))

    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    // tap animation (owner, 3 Dec 2026, style 7 "पॉप"): only the icon moves, its name stays still
    private var sx = FloatArray(items.size) { 1f }
    private var sy = FloatArray(items.size) { 1f }
    private var badgePop = 1f   // the count pops in once when it first appears (.32 s); nothing else moves

    init {
        isClickable = true
        contentDescription = "True Find"
        // a tap on the bar never vibrates (owner, 19 Nov) — not even where the phone's own touch vibration is on
        isHapticFeedbackEnabled = false
        setWillNotDraw(false)
        clipChildren = false
    }

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(MeasureSpec.getSize(w), barPx + shadowPx + fabRoomPx)
        fabView.measure(MeasureSpec.makeMeasureSpec(fabBoxW, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(fabBoxH, MeasureSpec.EXACTLY))
    }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        layoutFab()
    }

    // ── the open tab's name: its icon goes up a little and the name comes in under it (0 = icon alone, 1 = with its name) ──
    private val named = FloatArray(items.size) { -1f }
    private var namedAt = 0L
    /** moves every tab's [named] towards where it belongs (160 ms); true while something still moves */
    private fun stepNames(on: String): Boolean {
        val now = android.os.SystemClock.uptimeMillis()
        val d = ((now - namedAt).coerceIn(0L, 32L)) / 160f
        namedAt = now
        var moving = false
        for ((i, it) in items.withIndex()) {
            val to = if (it.key == on) 1f else 0f
            named[i] = when {
                named[i] < 0f || Lite.reducedMotion -> to
                named[i] < to -> minOf(to, named[i] + d)
                else -> maxOf(to, named[i] - d)
            }
            if (named[i] != to) moving = true
        }
        return moving
    }

    private fun liftTo(to: Float) {
        liftAnim?.cancel(); liftAnim = null
        if (!isShown || !isAttachedToWindow) { liftFrac = to; return }
        val from = liftFrac
        if (from == to) return
        liftAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 200
            interpolator = android.animation.TimeInterpolator { t -> val u = t - 1f; u * u * u * u * u + 1f }
            addUpdateListener { liftFrac = from + (to - from) * (it.animatedValue as Float); invalidate() }
            start()
        }
    }
    private fun fabCx(): Float { val contentW = minOf(width.toFloat(), Ui.dp(480f)); val x0 = (width - contentW) / 2f; return x0 + contentW - fabSide - fabD / 2f }
    private fun fabCy(): Float = barTop - fabGap - fabD / 2f - liftFrac * minOf(exploreLift(), fabMaxLift)

    private fun popBadge() {
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 320
            addUpdateListener { val f = it.animatedFraction; badgePop = if (f < .6f) .4f + (1.18f - .4f) * (f / .6f) else 1.18f - .18f * ((f - .6f) / .4f); invalidate() }
            start()
        }
    }

    private fun lit(): String = touched ?: pressed?.takeIf { System.currentTimeMillis() - pressedAt < 1500 } ?: current

    private val pGradient = app.truefind.android.GradientBrush(LinearGradient(0f, 0f, 1f, 0f, Color.argb(0, 91, 59, 232), Color.argb(14, 91, 59, 232), Shader.TileMode.CLAMP))
    override fun onDraw(c: Canvas) {
        val top = barTop
        val w = width.toFloat(); val h = barPx.toFloat()
        if (!seamless) {
            // soft shadow above the bar: 0 -4px 16px rgba(91,33,182,.06)
            p.shader = pGradient.line(0f, fabRoomPx.toFloat(), 0f, top)
            c.drawRect(0f, fabRoomPx.toFloat(), w, top, p); p.shader = null
        }
        p.color = Color.WHITE; c.drawRect(0f, top, w, top + h, p)
        // top line: 1.5 (on the 853 design) #ece8ff — not on Explore, where the white panel above flows into the bar
        if (!seamless) { p.color = Ui.c("#ece8ff"); c.drawRect(0f, top, w, top + maxOf(1f, Ui.dp(u(1.5f))), p) }
        val contentW = minOf(w, Ui.dp(480f)); val x0 = (w - contentW) / 2f
        val cell = contentW / items.size
        val iconPx = Ui.dp(24f); val gap = Ui.dp(2f); val labelPx = Ui.dp(10.5f)
        text.textSize = labelPx; text.textAlign = Paint.Align.CENTER; text.typeface = Ui.bold
        val on = lit()
        val moving = stepNames(on)
        val exploreBox = seamless && on == "explore"
        if (exploreBox) drawExploreBox(c, x0 + cell * 1, cell, top, h)
        val fm = text.fontMetrics
        val lineH = Ui.dp(13f)
        val alone = (h - iconPx) / 2f                      // the icon by itself: in the bar's middle
        val withName = (h - iconPx - gap - lineH) / 2f     // … and with its name under it
        for ((i, it) in items.withIndex()) {
            val cx = x0 + cell * i + cell / 2f
            val isOn = it.key == on
            val k = named[i].let { v -> 1f - (1f - v) * (1f - v) }
            val iy = top + alone + (withName - alone) * k
            val col = if (exploreBox && it.key == "explore") Color.WHITE else INK
            // (owner, 3 Dec 2026: only the icon pops on a tap — the name under it doesn't)
            c.save(); if (sx[i] != 1f || sy[i] != 1f) c.scale(sx[i], sy[i], cx, iy + iconPx / 2f)
            signs[it.key]?.let { s -> (if (isOn) s.on else s.off).draw(c, cx - iconPx / 2f, iy, iconPx, iconPx, col) }
            if (it.key == "explore" && girlExplore && girlOnline) {
                // a small green dot with a white ring: she is online
                val dx = cx + iconPx * 0.42f; val dy = iy + iconPx * 0.1f
                p.color = Color.WHITE; c.drawCircle(dx, dy, Ui.dp(5.5f), p)
                p.color = Ui.c("#22C55E"); c.drawCircle(dx, dy, Ui.dp(3.8f), p)
            }
            if (it.key == "recent" && unread > 0) drawBadge(c, cx + iconPx / 2f, iy)
            c.restore()
            if (k > 0f) {
                text.color = col; text.alpha = (255 * k).toInt()
                val fit = cell * 0.94f
                val tw = text.measureText(it.label)
                if (tw > fit) text.textSize = labelPx * fit / tw
                c.drawText(it.label, cx, top + withName + iconPx + gap + (lineH - (fm.descent - fm.ascent)) / 2f - fm.ascent, text)
                text.textSize = labelPx
            }
        }
        if (moving) postInvalidateOnAnimation()
        // (owner, 11 Dec 2026: the round Games button is its own small view now — [fabView] — black, opening into the line)
        fabView.invalidate()
    }

    // the button's paints, made once around (0, 0): the canvas is moved to its centre
    private val fabFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        // owner, 4 Dec 2026: the same round button and pad, in the new colours — pink → purple → deep indigo (145°)
        val h = fabD / 2f * 0.82f; val v = fabD / 2f * 0.57f
        shader = LinearGradient(-v, -h, v, h, intArrayOf(Ui.c("#FF4FB3"), Ui.c("#8B3DFF"), Ui.c("#3D1FC2")), floatArrayOf(0f, .55f, 1f), Shader.TileMode.CLAMP)
    }
    private val fabShade = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        val r = fabD / 2f + Ui.dp(10f)
        shader = RadialGradient(0f, 0f, r, intArrayOf(Color.argb(80, 139, 61, 255), Color.argb(38, 139, 61, 255), Color.argb(0, 139, 61, 255)),
            floatArrayOf(0f, (fabD / 2f) / r, 1f), Shader.TileMode.CLAMP)
    }
    private val padIcon = Svg.of(GamePad.ICON)
    private val fabEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = Ui.dp(2f); color = Color.WHITE }   // a clean white edge (owner, 4 Dec 2026)

    /** the round Games button: pink → purple → indigo with a white edge (owner, 4 Dec 2026), the white game pad, a soft purple shadow under it */
    private fun drawFab(c: Canvas) {
        if (fabHidden || away >= .999f) return
        val r = fabD / 2f
        c.save()
        // (slid away: down behind the bar, fading; the bar is drawn first, so the button goes under nothing — it fades)
        c.translate(fabCx(), fabCy() + away * (fabGap + fabD))
        if (away > 0f) c.saveLayerAlpha(-r * 2, -r * 2, r * 2, r * 2, (255 * (1f - away)).toInt().coerceIn(0, 255))
        if (fabScale != 1f) c.scale(fabScale, fabScale)
        c.save(); c.translate(0f, Ui.dp(4f)); c.drawCircle(0f, 0f, r + Ui.dp(10f), fabShade); c.restore()
        c.drawCircle(0f, 0f, r, fabFill)
        c.drawCircle(0f, 0f, r - Ui.dp(1f), fabEdge)
        // the white game pad (owner, 1 Dec: white like an Xbox pad, black +, green · yellow · red · white buttons)
        val iw = Ui.dp(36f); val ih = iw * GamePad.VB_H / GamePad.VB_W
        padIcon.draw(c, -iw / 2f, -ih / 2f + Ui.dp(1f), iw, ih)
        if (away > 0f) c.restore()
        c.restore()
    }
    private fun inFab(x: Float, y: Float): Boolean {
        val dx = x - fabCx(); val dy = y - fabCy(); val r = fabD / 2f + Ui.dp(6f)
        if (dx * dx + dy * dy <= r * r) return true
        // open: the whole black line is the button too
        val k = fabView.openK
        return k > .05f && y >= fabCy() - fabD / 2f && y <= fabCy() + fabD / 2f && x <= fabCx() + r && x >= fabCx() + fabD / 2f - PILL_W * k
    }

    // ═══════════ the round Games button (owner, 11 Dec 2026) ═══════════
    // Black now ("गुल्लक ब्लैक"), the white pad on it. Every few seconds it opens to the left into a black line — Home's old
    // game line in small: the pad → a wire → three faces → a wire → PLAY — the electricity runs from the pad down the wire,
    // lights the faces one by one, runs on to PLAY, PLAY flashes, and the line closes back into the round button.
    private val PILL_W = Ui.dp(188f)
    private val fabPad = Ui.dpi(14f)   // room round it for its shadow
    private val fabBoxW = (PILL_W + 2 * fabPad).toInt()
    private val fabBoxH = (fabD + 2 * fabPad).toInt()
    private val fabView = FabLine(ctx)
    init { addView(fabView) }
    /** the faces the line shows (Home's own faces, the same as its Live box) */
    fun setGameFaces(list: List<String>) = fabView.setFaces(list.take(3))
    private fun layoutFab() {
        val right = (fabCx() + fabD / 2f + fabPad).toInt()
        val top = (fabCy() - fabD / 2f - fabPad).toInt()
        fabView.layout(right - fabBoxW, top, right, top + fabBoxH)
    }

    private inner class FabLine(ctx: Context) : android.widget.FrameLayout(ctx) {
        var openK = 0f
        private val pics = List(3) { PImg(ctx, round = true).apply { shimmer = false; empty = "avatar"; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO } }
        private val faceD = Ui.dp(24f)
        private val start = android.os.SystemClock.uptimeMillis()
        private val black = Paint(Paint.ANTI_ALIAS_FLAG)
        private val shade = Paint(Paint.ANTI_ALIAS_FLAG)
        private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = Ui.dp(1.5f); color = Ui.c("#55535F") }
        private val wire = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeWidth = Ui.dp(1.6f) }
        private val zap = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val play = Paint(Paint.ANTI_ALIAS_FLAG)
        private val playWord = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; typeface = Ui.black; textSize = Ui.dp(10.5f); letterSpacing = .12f }
        private val path = android.graphics.Path()
        private val clip = android.graphics.Path()
        private val rect = android.graphics.RectF()
        init {
            setWillNotDraw(false); clipChildren = true
            isClickable = false; isFocusable = false; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            pics.forEach { addView(it, LayoutParams(faceD.toInt(), faceD.toInt())) }
        }
        fun setFaces(list: List<String>) { pics.forEachIndexed { i, p -> p.set(listOf(list.getOrNull(i) ?: list.firstOrNull() ?: "")) } }
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) { place() }
        // the line's parts, in px from the line's left when it is fully open (dp: PLAY 8–48, wire 48–62, faces 62–118, wire 118–132, pad 132–188)
        private fun xOpen(dp: Float) = Ui.dp(dp)
        private fun lineLeft(): Float = fabPad + PILL_W - PILL_W * maxOf(openK, fabD / PILL_W)
        private fun place() {
            val k = openK
            val shift = (1f - k) * PILL_W * .5f   // the parts slide in from the button as the line opens
            val cy = fabPad + fabD / 2f
            pics.forEachIndexed { i, p ->
                val cx = fabPad + xOpen(74f + 16f * i) + shift
                p.layout((cx - faceD / 2f).toInt(), (cy - faceD / 2f).toInt(), (cx + faceD / 2f).toInt(), (cy + faceD / 2f).toInt())
                p.alpha = ((k - .45f) / .55f).coerceIn(0f, 1f)
                p.visibility = if (k > .4f) VISIBLE else INVISIBLE
            }
        }
        /** the cycle: 0–500 opens, 500–2400 the electricity, holds, 3000–3500 closes, then rests round till 7000 */
        private fun phase(now: Long): Float = ((now - start) % CYCLE).toFloat()
        private fun ease(x: Float): Float { val u = 1f - x.coerceIn(0f, 1f); return 1f - u * u * u }
        private fun noise(a: Int, b: Int): Float { var h = a * 374761393 + b * 668265263; h = (h xor (h ushr 13)) * 1274126177; return ((h xor (h ushr 16)) and 0xffff) / 65535f * 2f - 1f }

        override fun dispatchDraw(c: Canvas) {
            if (fabHidden || away >= .999f) return
            val reduced = Lite.reducedMotion
            val now = android.os.SystemClock.uptimeMillis()
            val ph = if (reduced) CYCLE - 1f else phase(now)
            val k = when {
                ph < 500f -> ease(ph / 500f)
                ph < 3000f -> 1f
                ph < 3500f -> 1f - ease((ph - 3000f) / 500f)
                else -> 0f
            }
            if (k != openK) { openK = k; place() }
            val r = fabD / 2f
            val cy = fabPad + r
            val padCx = fabPad + PILL_W - r
            c.save()
            c.translate(0f, away * (fabGap + fabD))
            if (away > 0f) c.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), (255 * (1f - away)).toInt().coerceIn(0, 255))
            if (fabScale != 1f) c.scale(fabScale, fabScale, padCx, cy)
            val left = fabPad + PILL_W - (fabD + (PILL_W - fabD) * k)
            // shadow, then the black body (the round button, or the line it opens into)
            shade.shader = android.graphics.LinearGradient(0f, cy - r, 0f, cy + r + Ui.dp(8f), Color.argb(70, 0, 0, 0), Color.argb(0, 0, 0, 0), Shader.TileMode.CLAMP)
            rect.set(left - Ui.dp(3f), cy - r + Ui.dp(4f), padCx + r + Ui.dp(3f), cy + r + Ui.dp(9f))
            c.drawRoundRect(rect, r + 3f, r + 3f, shade)
            black.shader = android.graphics.LinearGradient(0f, cy - r, 0f, cy + r, Ui.c("#3B3B47"), Ui.c("#0B0B10"), Shader.TileMode.CLAMP)
            rect.set(left, cy - r, padCx + r, cy + r)
            c.drawRoundRect(rect, r, r, black)
            c.drawRoundRect(rect, r, r, edge)
            if (k > .02f) {
                clip.reset(); clip.addRoundRect(rect, r, r, android.graphics.Path.Direction.CW)
                c.withSavedCanvas { c.clipPath(clip)
                    val shift = (1f - k) * PILL_W * .5f
                    val ox = fabPad + shift
                    val a = (255 * ((k - .35f) / .65f).coerceIn(0f, 1f)).toInt()
                    // PLAY (the Aurora pink square), flashing white when the electricity reaches it
                    rect.set(ox + xOpen(8f), cy - Ui.dp(14f), ox + xOpen(48f), cy + Ui.dp(14f))
                    play.shader = android.graphics.LinearGradient(rect.left, 0f, rect.right, 0f, intArrayOf(Ui.c("#E11D74"), Ui.c("#FF3CA4"), Ui.c("#FB923C")), null, Shader.TileMode.CLAMP)
                    play.alpha = a
                    c.drawRoundRect(rect, Ui.dp(8f), Ui.dp(8f), play)
                    val flash = if (ph in 1900f..2500f) (1f - kotlin.math.abs(ph - 2050f) / 450f).coerceIn(0f, 1f) else 0f
                    if (flash > 0f) { play.shader = null; play.color = Color.WHITE; play.alpha = (150 * flash * a / 255f).toInt(); c.drawRoundRect(rect, Ui.dp(8f), Ui.dp(8f), play) }
                    playWord.alpha = a
                    val fm = playWord.fontMetrics
                    c.drawText("PLAY", rect.centerX() + Ui.dp(.6f), cy - (fm.ascent + fm.descent) / 2f, playWord)
                    // the two wires: faint, then the electricity
                    wire.color = Color.WHITE; wire.alpha = (70 * a / 255f).toInt()
                    val w1a = ox + xOpen(48f); val w1b = ox + xOpen(62f)
                    val w2a = ox + xOpen(118f); val w2b = ox + xOpen(132f)
                    c.drawLine(w1a, cy, w1b, cy, wire); c.drawLine(w2a, cy, w2b, cy, wire)
                    // wire 2: from the pad (right) to the faces (left), 500–900; wire 1: faces → PLAY, 1500–1900
                    zapRun(c, w2b, w2a, cy, ((ph - 500f) / 400f), ph, a)
                    zapRun(c, w1b, w1a, cy, ((ph - 1500f) / 400f), ph, a)
                    // the faces light one by one, right to left, 900–1500
                    for (i in 0 until 3) {
                        val centre = 1100f + (2 - i) * 120f
                        val lit = (1f - kotlin.math.abs(ph - centre) / 260f).coerceIn(0f, 1f)
                        if (lit <= 0f) continue
                        val fcx = ox + xOpen(74f + 16f * i)
                        ring.strokeWidth = Ui.dp(2f); ring.color = Ui.c("#7DF9FF"); ring.alpha = (230 * lit * a / 255f).toInt()
                        c.drawCircle(fcx, cy, faceD / 2f + Ui.dp(1.5f), ring)
                        ring.strokeWidth = Ui.dp(4f); ring.alpha = (70 * lit * a / 255f).toInt()
                        c.drawCircle(fcx, cy, faceD / 2f + Ui.dp(3f), ring)
                    }
                }
            }
            // the faces (children), over the line, under the round pad
            if (k > .4f) {
                rect.set(left, cy - r, padCx + r, cy + r)
                clip.reset(); clip.addRoundRect(rect, r, r, android.graphics.Path.Direction.CW)
                c.withSave { c.clipPath(clip); super.dispatchDraw(c); }
            }
            // the round pad end: the white pad on black
            black.shader = android.graphics.LinearGradient(0f, cy - r, 0f, cy + r, Ui.c("#3B3B47"), Ui.c("#0B0B10"), Shader.TileMode.CLAMP)
            c.drawCircle(padCx, cy, r, black)
            c.drawCircle(padCx, cy, r - Ui.dp(.75f), edge)
            val iw = Ui.dp(36f); val ih = iw * GamePad.VB_H / GamePad.VB_W
            padIcon.draw(c, padCx - iw / 2f, cy - ih / 2f + Ui.dp(1f), iw, ih)
            if (away > 0f) c.restore()
            c.restore()
            // next picture: every frame while the line moves; at rest, wake up when the next opening starts
            if (!reduced && isShown) {
                if (Heat.rest) postInvalidateDelayed(500L) else if (ph < 3600f) postInvalidateOnAnimation() else postInvalidateDelayed((CYCLE - ph).toLong().coerceAtLeast(16L))
            }
        }

        /** one wire's electricity: a crackling bright line from [x0] to the head at [f] (0..1) of the way to [x1], fading after */
        private fun zapRun(c: Canvas, x0: Float, x1: Float, cy: Float, f: Float, ph: Float, a: Int) {
            if (f <= 0f || f > 2.2f) return
            val head = f.coerceAtMost(1f)
            val fade = if (f <= 1f) 1f else (1f - (f - 1f) / 1.2f).coerceIn(0f, 1f)
            val hx = x0 + (x1 - x0) * head
            val seg = 5
            path.reset(); path.moveTo(x0, cy)
            val tick = (ph / 40f).toInt()
            for (i in 1..seg) {
                val x = x0 + (hx - x0) * i / seg
                val y = if (i == seg) cy else cy + noise(i, tick) * Ui.dp(2.6f)
                path.lineTo(x, y)
            }
            zap.color = Ui.c("#7DF9FF"); zap.strokeWidth = Ui.dp(4.5f); zap.alpha = (80 * fade * a / 255f).toInt()
            c.drawPath(path, zap)
            zap.color = Color.WHITE; zap.strokeWidth = Ui.dp(1.6f); zap.alpha = (255 * fade * a / 255f).toInt()
            c.drawPath(path, zap)
            if (f <= 1f) { zap.style = Paint.Style.FILL; zap.alpha = (220 * a / 255f).toInt(); c.drawCircle(hx, cy, Ui.dp(2.4f), zap); zap.style = Paint.Style.STROKE }
        }
    }
    private fun pressFab(down: Boolean) {
        fabAnim?.cancel()
        fabAnim = ValueAnimator.ofFloat(fabScale, if (down) .92f else 1f).apply {
            duration = 150; addUpdateListener { fabScale = it.animatedValue as Float; invalidate() }; start()
        }
    }
    /** the button's centre in the bar's parent (where the circle starts) */
    fun gamesCentre(): android.graphics.PointF = android.graphics.PointF(left + translationX + fabCx(), top + translationY + fabCy())
    private var fabTapAt = 0L
    /** test runs only: a finger on the tab [key] and lifted [holdMs] later — the same touches a real tap gives */
    fun testTap(key: String, holdMs: Long = 70L) {
        val i = items.indexOfFirst { it.key == key }
        if (i < 0 || width <= 0) return
        val contentW = minOf(width.toFloat(), Ui.dp(480f)); val x0 = (width - contentW) / 2f
        val x = x0 + (i + .5f) * contentW / items.size
        val y = barTop + barPx / 2f
        val t = android.os.SystemClock.uptimeMillis()
        val down = MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0)
        dispatchTouchEvent(down); down.recycle()
        postDelayed({
            val up = MotionEvent.obtain(t, android.os.SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0)
            dispatchTouchEvent(up); up.recycle()
        }, holdMs)
    }

    /** the same as a tap on the button (also the page-move test's tap) */
    fun tapGames() {
        val now = System.currentTimeMillis()
        if (now - fabTapAt < 1500) return   // Games is already on its way
        fabTapAt = now
        val c = gamesCentre()
        onGames(c.x, c.y)
    }

    private val boxPath = android.graphics.Path()
    private val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val boxLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }

    /**
     * Explore's tab: one purple shape that comes down out of the panel above (no line between them), its two top
     * corners curving softly into the panel and its bottom corners a little rounded; a faint glow inside and a thin
     * line of light along its bottom. [left] and [cell] = Explore's place in the bar; [top] / [h] = the bar.
     */
    private fun drawExploreBox(c: Canvas, left: Float, cell: Float, top: Float, h: Float) {
        val pad = cell * 0.08f
        val l = left + pad; val r = left + cell - pad; val b = top + h * 0.90f
        val f = Ui.dp(14f); val k = Ui.dp(14f)
        boxPath.rewind()
        boxPath.moveTo(l - f, top); boxPath.lineTo(r + f, top)
        boxPath.quadTo(r, top, r, top + f)
        boxPath.lineTo(r, b - k); boxPath.quadTo(r, b, r - k, b)
        boxPath.lineTo(l + k, b); boxPath.quadTo(l, b, l, b - k)
        boxPath.lineTo(l, top + f); boxPath.quadTo(l, top, l - f, top)
        boxPath.close()
        // the panel ends in its violet (plate 28 "Night Sky", owner 30 Nov); the box is that same violet all the way
        // down, as on the plate — one piece with the panel, no glow inside it any more
        boxPaint.shader = null; boxPaint.color = ExploreArt.NIGHT_FOOT
        c.drawPath(boxPath, boxPaint)
        boxLine.strokeWidth = Ui.dp(1.2f); boxLine.color = Color.argb(90, 255, 255, 255)
        c.drawLine(l + k, b - Ui.dp(0.6f), r - k, b - Ui.dp(0.6f), boxLine)
    }

    /** red count at the heart's top-right: only the number in its red badge (white edge), steady — no ring, no blinking */
    private fun drawBadge(c: Canvas, right: Float, top: Float) {
        val txt = if (unread > 99) "99+" else unread.toString()
        val hb = Ui.dp(f(34f, 17f)); val pad = Ui.dp(f(8f, 4f)); val border = Ui.dp(f(3.5f, 2f))
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Ui.bold; textSize = Ui.dp(f(21f, 10.5f)); textAlign = Paint.Align.CENTER; color = Color.WHITE }
        val bw = maxOf(hb, tp.measureText(txt) + 2 * pad + 2 * border)
        val r0 = right + Ui.dp(f(18f, 10f)); val t0 = maxOf(top - Ui.dp(f(10f, 6f)), barTop + Ui.dp(1.5f))   // (never over the bar's top line)
        rect.set(r0 - bw, t0, r0, t0 + hb)
        val cx = rect.centerX(); val cy = rect.centerY()
        c.withSave { c.scale(badgePop, badgePop, cx, cy)
        p.color = Color.WHITE; c.drawRoundRect(rect, hb / 2f, hb / 2f, p)
        val inner = RectF(rect.left + border, rect.top + border, rect.right - border, rect.bottom - border)
        p.color = Ui.c("#FF1F3D"); c.drawRoundRect(inner, inner.height() / 2f, inner.height() / 2f, p)
        val fm = tp.fontMetrics
        c.drawText(txt, cx, cy - (fm.ascent + fm.descent) / 2f, tp)
        }
    }

    // ── touches: the top shadow strip lets touches through; each tab squeezes on touch and springs on tap (owner, 3 Dec) ──
    private var downIdx = -1
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        // the round Games button (above the bar): it takes its own touches; everything else above the bar goes through
        if (e.actionMasked == MotionEvent.ACTION_DOWN) fabDown = !fabHidden && away < .5f && inFab(e.x, e.y)
        if (fabDown) {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> pressFab(true)
                MotionEvent.ACTION_MOVE -> if (!inFab(e.x, e.y)) { fabDown = false; pressFab(false) }
                MotionEvent.ACTION_UP -> { fabDown = false; pressFab(false); tapGames() }
                MotionEvent.ACTION_CANCEL -> { fabDown = false; pressFab(false) }
            }
            return true
        }
        if (e.actionMasked == MotionEvent.ACTION_DOWN && e.y < barTop) return false
        val contentW = minOf(width.toFloat(), Ui.dp(480f)); val x0 = (width - contentW) / 2f
        val idx = ((e.x - x0) / (contentW / items.size)).toInt().coerceIn(0, items.size - 1)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downIdx = idx; touched = items[idx].key; press(idx, true) }
            MotionEvent.ACTION_MOVE -> if (idx != downIdx || e.y < barTop - Ui.dp(20f)) { if (downIdx >= 0) press(downIdx, false); downIdx = -1; touched = null; invalidate() }
            MotionEvent.ACTION_UP -> {
                val was = downIdx
                downIdx = -1; touched = null
                if (was >= 0) {
                    if (idx == was) {
                        val item = items[idx]
                        // (owner, 3 Dec 2026) the tab lit by the finger stays lit until its page is on screen — it used to
                        // flick back to the old tab when the finger lifted and light again .12 s later — and the page starts
                        // on the very next frame (was .12 s later): the slide's own frame of getting ready keeps the pop
                        // and the page work apart now (PageFx)
                        if (item.key != current && !busy()) { pressed = item.key; pressedAt = System.currentTimeMillis() }
                        bounce(was)
                        postOnAnimation { tap(item) }
                    } else press(was, false)
                }
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> { if (downIdx >= 0) press(downIdx, false); downIdx = -1; touched = null; invalidate() }
        }
        return true
    }

    private val pressAnims = arrayOfNulls<ValueAnimator>(items.size)
    // finger down: the icon shrinks a little (.9) so the touch is seen; finger lifted without a tap: back to 1
    private fun press(i: Int, down: Boolean) {
        pressAnims[i]?.cancel()
        val fx = sx[i]; val fy = sy[i]; val to = if (down) .9f else 1f
        pressAnims[i] = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (down) 110 else 200
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener { val t = it.animatedValue as Float; sx[i] = fx + (to - fx) * t; sy[i] = fy + (to - fy) * t; invalidate() }
            start()
        }
    }
    // the tap: "pop" (owner, 3 Dec 2026, style 7) — the icon (only the icon) dips to .8, then pops back up
    // a touch past full size and settles (.45 s)
    private fun bounce(i: Int) {
        pressAnims[i]?.cancel()
        val from = sx[i]
        pressAnims[i] = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 450
            interpolator = android.view.animation.LinearInterpolator()
            addUpdateListener {
                val t = it.animatedValue as Float
                val v = if (t < .25f) from + (.8f - from) * (t / .25f)
                else { val u = (t - .25f) / .75f - 1f; .8f + .2f * (1f + 2.70158f * u * u * u + 1.70158f * u * u) }
                sx[i] = v; sy[i] = v
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) { sx[i] = 1f; sy[i] = 1f; invalidate() }
            })
            start()
        }
    }

    /** another tab's page is already on its way (tapped a moment ago, not on screen yet) */
    private fun busy(): Boolean = pressed != null && System.currentTimeMillis() - pressedAt < 1500
    private fun tap(it: Item) {
        // (no vibration on a tab tap: owner, 19 Nov)
        if (it.key == current) { pressed = null; invalidate(); onTab(it.key, it.path); return }
        if (busy() && pressed != it.key) return // another page is already on its way
        pressed = it.key; pressedAt = System.currentTimeMillis()
        invalidate()
        onTab(it.key, it.path)
        postDelayed({ if (pressed == it.key) { pressed = null; invalidate() } }, 1500)
    }

    override fun dispatchSetPressed(pressed: Boolean) {}

    companion object {
        private fun line(inner: String, w: Float = 1.9f) = Svg.lucide(inner, w)
        private fun dot(r: Float) = "<circle cx=\"12\" cy=\"12\" r=\"$r\" fill=\"#FF2D55\" stroke=\"none\"/>"
        private const val HOME = "M4 10.4a1.6 1.6 0 0 1 .6-1.25l6.4-5.2a1.6 1.6 0 0 1 2 0l6.4 5.2a1.6 1.6 0 0 1 .6 1.25V19a1.8 1.8 0 0 1-1.8 1.8h-3.4v-5.3a1 1 0 0 0-1-1h-3.6a1 1 0 0 0-1 1v5.3H5.8A1.8 1.8 0 0 1 4 19z"
        private const val FIND = "<circle cx=\"10.8\" cy=\"10.8\" r=\"7\"/><path d=\"M16 16l5 5\"/>"
        private const val WAVES = "<path d=\"M8 16a5.7 5.7 0 0 1 0-8M16 8a5.7 5.7 0 0 1 0 8M5 19a9.9 9.9 0 0 1 0-14M19 5a9.9 9.9 0 0 1 0 14\"/>"
        private const val GLOBE = "M3.2 12h17.6M12 3c2.6 2.5 3.9 5.5 3.9 9s-1.3 6.5-3.9 9c-2.6-2.5-3.9-5.5-3.9-9s1.3-6.5 3.9-9z"
        private const val BUBBLE = "<path d=\"M14 9a2 2 0 0 1-2 2H6l-4 4V4a2 2 0 0 1 2-2h8a2 2 0 0 1 2 2z\"/>"
        private const val BUBBLE2 = "<path d=\"M18 9h2a2 2 0 0 1 2 2v11l-4-4h-6a2 2 0 0 1-2-2v-1\"/>"
    }
}
