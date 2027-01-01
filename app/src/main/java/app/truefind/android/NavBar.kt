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
 * Owner, 28 Dec 2026 (after YouTube's bar): 48 dp high, five plain black line icons of one thickness, no names at
 * all (15:24: "नामों को हटा दें"; they were tried for half an hour); only the open tab sits in a soft grey box, its icon filled. Explore reads "Explore" with the same
 * search sign for boys and girls (it was "Go Online" with a mic for girls; the page it opens is unchanged). No purple,
 * no dot under the name, no box round Open Chat's globe. Owner, 29 Dec 2026 (his pick 3 of five): the Live tab is the face of
 * somebody live in a turning red ring, a small LIVE tag under it; the faces change every 2 s ([NavLiveFace]).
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


    private val INK = Ui.c("#0F0F0F"); private val TAB_BOX = Ui.c("#EDEDF2")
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
        "open" to Sign(line("<circle cx=\"12\" cy=\"12\" r=\"9\"/><path d=\"$GLOBE\"/>"),
            line("<circle cx=\"12\" cy=\"12\" r=\"9\" fill=\"currentColor\"/><path d=\"$GLOBE\" stroke=\"#ffffff\" stroke-width=\"1.5\"/>")),
        "recent" to Sign(line(BUBBLE + BUBBLE2), line(BUBBLE.replace("/>", " fill=\"currentColor\"/>") + BUBBLE2)))

    private val live = NavLiveFace(ctx)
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
        addView(live)
    }

    override fun onMeasure(w: Int, h: Int) {
        val s = MeasureSpec.makeMeasureSpec(Ui.dpi(NavLiveFace.BOX), MeasureSpec.EXACTLY)
        live.measure(s, s)
        setMeasuredDimension(MeasureSpec.getSize(w), barPx + shadowPx + fabRoomPx)
    }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        // over the Live tab, its circle a little above the bar's middle (the LIVE tag hangs under it)
        val w = (r - l).toFloat(); val contentW = minOf(w, Ui.dp(480f)); val cell = contentW / items.size
        val cx = (w - contentW) / 2f + cell * (items.indexOfFirst { it.key == "live" } + .5f); val cy = barTop + barPx / 2f - Ui.dp(2f)
        val h = live.measuredWidth / 2f
        live.layout((cx - h).toInt(), (cy - h).toInt(), (cx - h).toInt() + live.measuredWidth, (cy - h).toInt() + live.measuredHeight)
    }
    /** who is live now (their pictures); nobody: the app's friends (owner, 29 Dec 2026: a face always shows) */
    fun setLive(faces: List<String>, live: Boolean) { this.live.someone = live; this.live.set(faces) }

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
        val iconPx = Ui.dp(25f)
        val on = lit()
        val exploreBox = seamless && on == "explore"
        if (exploreBox) drawExploreBox(c, x0 + cell * 1, cell, top, h)
        val iy = top + (h - iconPx) / 2f
        for ((i, it) in items.withIndex()) {
            val cx = x0 + cell * i + cell / 2f
            val isOn = it.key == on
            val col = if (exploreBox && it.key == "explore") Color.WHITE else INK
            if (isOn && !exploreBox) {
                // the open tab's box (owner, 28 Dec 2026, 15:24)
                val bw = minOf(Ui.dp(52f), cell * 0.86f); val bh = Ui.dp(37f)
                rect.set(cx - bw / 2f, top + (h - bh) / 2f, cx + bw / 2f, top + (h + bh) / 2f)
                p.color = TAB_BOX; c.drawRoundRect(rect, Ui.dp(12f), Ui.dp(12f), p)
            }
            // (owner, 3 Dec 2026: only the icon pops on a tap — its box stays still)
            if (it.key == "live") { if (live.scaleX != sx[i]) { live.scaleX = sx[i]; live.scaleY = sy[i] }; continue }   // (drawn by its own view, over the box)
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
        }
    }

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
        private const val HOME = "M4 10.4a1.6 1.6 0 0 1 .6-1.25l6.4-5.2a1.6 1.6 0 0 1 2 0l6.4 5.2a1.6 1.6 0 0 1 .6 1.25V19a1.8 1.8 0 0 1-1.8 1.8h-3.4v-5.3a1 1 0 0 0-1-1h-3.6a1 1 0 0 0-1 1v5.3H5.8A1.8 1.8 0 0 1 4 19z"
        private const val FIND = "<circle cx=\"10.8\" cy=\"10.8\" r=\"7\"/><path d=\"M16 16l5 5\"/>"
        private const val GLOBE = "M3.2 12h17.6M12 3c2.6 2.5 3.9 5.5 3.9 9s-1.3 6.5-3.9 9c-2.6-2.5-3.9-5.5-3.9-9s1.3-6.5 3.9-9z"
        private const val BUBBLE = "<path d=\"M14 9a2 2 0 0 1-2 2H6l-4 4V4a2 2 0 0 1 2-2h8a2 2 0 0 1 2 2z\"/>"
        private const val BUBBLE2 = "<path d=\"M18 9h2a2 2 0 0 1 2 2v11l-4-4h-6a2 2 0 0 1-2-2v-1\"/>"
    }
}

/**
 * The bar's Live tab (owner, 29 Dec 2026, his pick 3 "जो live है उसका चेहरा"): a round face, a red-orange-pink ring turning round
 * it, a soft ring going out, and the LIVE tag. A view of its own, so only this small square is drawn again, never the bar.
 */
@SuppressLint("ViewConstructor")
internal class NavLiveFace(ctx: Context) : LoopView(ctx, 6000L) {
    private var raws: List<String> = emptyList()
    private val pics = arrayOfNulls<android.graphics.Bitmap>(MAX)
    private var n = 0
    private var turn = 0          // whole loops so far (three faces a loop; with more, the next loop goes on)
    private var lastT = 0f
    private var ver = 0
    private val face = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = Ui.dp(2.6f)
        shader = android.graphics.SweepGradient(0f, 0f, intArrayOf(RED, Ui.c("#FF7A3D"), Ui.c("#EC4899"), RED), floatArrayOf(0f, .35f, .6f, 1f))
    }
    private val word = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER; textSize = Ui.dp(8f); typeface = HD.fredoka(ctx) }
    private val r = RectF()
    /** somebody is really live: only then the word LIVE stands under the face (owner, 1 Jan 2027) */
    var someone = false
        set(v) { if (field != v) { field = v; invalidate() } }
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO; set(emptyList()) }

    fun set(list: List<String>) {
        val want = list.filter { it.isNotBlank() }.distinct().take(MAX).ifEmpty { listOf("Priya", "Kavya", "Sneha", "Kabir", "Nisha", "Aarav").mapNotNull { MemberPortraits.chosen(it) } }
        if (want == raws) return
        raws = want
        val my = ++ver
        val px = Ui.dpi(31f)
        // the new faces come in together, once they are all here (until then the old ones stay)
        val got = arrayOfNulls<android.graphics.Bitmap>(MAX); var left = want.size
        fun one(i: Int, b: android.graphics.Bitmap?) {
            if (my != ver) return
            got[i] = b
            if (--left > 0) return
            val ok = got.filterNotNull()
            if (ok.isEmpty()) return
            pics.fill(null); ok.forEachIndexed { k, x -> pics[k] = x }; n = ok.size; invalidate()
        }
        val app = context.applicationContext
        want.forEachIndexed { i, raw ->
            if (MemberPortraits.bundled(raw)) Api.async({ TrueFindArt.portrait("", false, px, true, MemberPortraits.artwork(raw).removePrefix("asset:")) }) { one(i, it) }
            else CallPics.round(app, raw, px) { b -> one(i, b?.let { Photos.circle(it.copy(android.graphics.Bitmap.Config.ARGB_8888, false)) }) }
        }
    }

    override fun onDraw(c: Canvas) {
        if (t < lastT) turn++
        lastT = t
        val cx = width / 2f; val cy = height / 2f
        val rad = Ui.dp(15.5f)
        val step = t * 3f; val part = step - step.toInt()
        val still = Lite.reducedMotion
        if (n > 0) {
            val k = (turn * 3 + step.toInt()) % n
            // the one before stays under it while the next comes in
            val q = if (still || n == 1) 1f else (part * 2000f / 300f).coerceAtMost(1f)
            if (q < 1f) pics[(k + n - 1) % n]?.let { face.alpha = 255; r.set(cx - rad, cy - rad, cx + rad, cy + rad); c.drawBitmap(it, null, r, face) }
            pics[k]?.let { val w = rad * (.86f + .14f * q); face.alpha = (255 * q).toInt(); r.set(cx - w, cy - w, cx + w, cy + w); c.drawBitmap(it, null, r, face) }
        } else { p.style = Paint.Style.FILL; p.color = One.TINT2; c.drawCircle(cx, cy, rad, p) }
        c.withSave { translate(cx, cy); if (!still) rotate(t * 3f * 360f); drawCircle(0f, 0f, Ui.dp(18.3f), ring) }
        if (!still) {
            val g = (t * 5f) % 1f
            p.style = Paint.Style.STROKE; p.strokeWidth = Ui.dp(1.5f); p.color = RED; p.alpha = (100 * (1f - g)).toInt()
            c.drawCircle(cx, cy, Ui.dp(19.8f + 5f * g), p)
        }
        if (!someone) return
        // the tag: a white edge, red, LIVE
        p.style = Paint.Style.FILL; p.color = Color.WHITE
        val ty = cy + Ui.dp(16.4f)
        r.set(cx - Ui.dp(13.5f), ty - Ui.dp(6.4f), cx + Ui.dp(13.5f), ty + Ui.dp(6.4f)); c.drawRoundRect(r, r.height() / 2f, r.height() / 2f, p)
        r.inset(Ui.dp(1.4f), Ui.dp(1.4f)); p.color = RED; c.drawRoundRect(r, r.height() / 2f, r.height() / 2f, p)
        c.drawText("LIVE", cx, ty + Ui.dp(2.9f), word)
    }

    companion object {
        /** its square (dp): the ring going out included */
        const val BOX = 54f
        private const val MAX = 6
        private val RED = Ui.c("#FF1F3D")
    }
}
