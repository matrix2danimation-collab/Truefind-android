package app.truefind.android

import androidx.core.graphics.createBitmap
import androidx.core.graphics.withSave

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.OverScroller
import androidx.core.graphics.PathParser
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Explore's moving feed, drawn natively (no web page): round profile bubbles
 * in the same fixed pattern as the web — one left + one right, then one in the
 * centre, again and again — over the still wallpaper (pearl white with thin purple heart doodles, [Wallpaper]).
 *  - Moves up on its own (32.5 per second; 25 until 8 Dec 2026) each time Explore is opened; once you
 *    touch it, it stops drifting until Explore is opened again.
 *  - Drag up or down; it glides on after you let go (the phone's own fling).
 *  - Its own clock ([clock]) moves it: one tick per screen frame while Explore shows.
 *  - A bubble shrinks and fades as it reaches the top, fades in at the bottom.
 *  - Tap a bubble → [onTap].
 * Every frame is drawn by the phone's graphics chip; photos are decoded once,
 * already round and at the size they are shown.
 */
@SuppressLint("ViewConstructor")
class FeedView(ctx: Context, private val onTap: (Person) -> Unit) : View(ctx) {

    // ── geometry (in dp) ── the pattern is the web's; the sizes are the native app's own since 20 Nov (bigger bubbles:
    // the owner wanted the "Moti · Dil" design in the native app only, the web's Explore keeps its older look)
    // 7 Dec 2026 (owner): every profile sits in Home's lavender ticket (no call button). A card is CARD_W × CARD_H; the
    // rows are a card's height + ROW_GAP apart, so a centre card and the side cards above / below it never touch
    // (they are diagonal to each other with open space between), and the left / right pair is far apart sideways.
    private val CARD_W = Ui.dp(118f)
    private val CARD_H = Ui.dp(160f)
    private val ROW_GAP = Ui.dp(20f)
    private val ROW = CARD_H + ROW_GAP
    private val TOPPAD = Ui.dp(14f)
    private val SLOT_X = floatArrayOf(0.24f, 0.76f, 0.50f)
    private val AVA = Ui.dp(84f)       // bubble size (20 Nov: 66 → 84)
    private val AHEAD = Ui.dp(600f)
    private val BEHIND = Ui.dp(220f)
    private val AUTO = Ui.dp(32.5f)    // per second, upward (8 Dec 2026, owner: 30% faster than 25)
    private val BLOCK_W = CARD_W
    private val BLOCK_H = CARD_H
    private val PHOTO_TOP = Ui.dp(10.5f)   // the photo's top, from the card's top (inside the lavender top)
    private val MARK_R = Ui.dp(14f)        // the call mark at the photo's foot …
    private val MARK_IN = Ui.dp(5f)        // … its middle this far above the photo's lowest point (it stays above the dashed line)
    private val SIDE_IN = Ui.dp(10f)       // the name and the city keep this far from the card's sides
    private val DOT = Ui.dp(7f)        // the blinking dot after the name…
    private val DOT_GAP = Ui.dp(6f)    // …and its gap
    private val WARM_AHEAD = 14
    val faceSize = Ui.dpi(76f)

    // ── state ──
    private var pool: List<Person> = emptyList()
    private var byId: Map<String, Person> = emptyMap()
    private var inPool: Set<String> = emptySet()
    private val assigned = LinkedHashMap<Int, String>()
    private val born = HashMap<Int, Long>()       // slot → when it was first shown (pulse phase)
    private val tapAt = HashMap<Int, Long>()
    private var cursor = 0
    private var y = 0f
    private var auto = true
    private var dragging = false
    private var downY = 0f
    private var lastY = 0f
    private var moved = 0f
    private val scroller = OverScroller(ctx)
    private var tracker: VelocityTracker? = null
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop.toFloat()
    private val maxFling = ViewConfiguration.get(ctx).scaledMaximumFlingVelocity.toFloat()

    /** A sheet, dialog or call screen is on top: no drift. */
    var blocked = false
    /** Explore is on screen: the feed's clock runs (drift, glide, the pulsing rings). */
    var running = false
        set(v) { field = v; if (v) startClock() else stopClock() }

    /** Explore was opened again (tab tap): the drift plays once more. */
    fun reopened() { auto = true; scroller.forceFinished(true); running = true; startClock() }

    /** Explore is (still) on screen: make sure the clock runs, without starting the drift again. */
    fun keepRunning() { if (!running) running = true else startClock() }

    // ── the feed's own clock ──
    // One tick per screen frame while Explore shows: each tick moves the bubbles (the drift, or the glide after
    // a swipe) and asks for one new picture. Until 19 Nov the next frame was only asked for from inside the
    // drawing itself, and while a page move ran it waited for one "the move has ended" call to start again. When
    // that call didn't come (or the drawing wasn't asked for), nothing asked for a frame any more: the bubbles
    // stood still — no drift, no glide after a swipe — until the app was closed. The clock asks for its next
    // tick itself, every frame, whatever happens around it, so the feed can no longer stop on its own.
    private var clockOn = false
    private var lastTick = 0L
    private val clock = object : android.view.Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!clockOn) return
            if (!running || !isAttachedToWindow) { clockOn = false; return }
            tick(frameTimeNanos / 1_000_000L)
            android.view.Choreographer.getInstance().postFrameCallback(this)
        }
    }
    private fun startClock() {
        if (!running || clockOn || !isAttachedToWindow) return
        clockOn = true
        lastTick = 0L
        android.view.Choreographer.getInstance().postFrameCallback(clock)
    }
    private fun stopClock() {
        clockOn = false
        android.view.Choreographer.getInstance().removeFrameCallback(clock)
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); startClock() }
    override fun onDetachedFromWindow() { stopClock(); super.onDetachedFromWindow() }

    /** one frame of the clock: move (unless pages are moving: then the bubbles hold still), then a new picture */
    private fun tick(nowMs: Long) {
        val dt = if (lastTick == 0L) 0f else min(0.05f, (nowMs - lastTick) / 1000f)
        lastTick = nowMs
        // While pages are moving the bubbles hold still: for the move this page is one finished picture, and
        // drawing the bubbles again in each of its frames made the slide into Explore stutter (19 Nov). The
        // clock keeps ticking meanwhile, so they go on by themselves on the first frame after the move.
        if (PageFx.running && !dragging) return
        if (scroller.computeScrollOffset()) y = scroller.currY.toFloat()
        else if (auto && !dragging && !blocked && pool.isNotEmpty()) y += AUTO * dt
        invalidate()
    }

    fun setPool(list: List<Person>, all: List<Person>, reset: Boolean) {
        pool = list
        byId = all.associateBy { it.id }
        inPool = list.map { it.id }.toHashSet()
        if (reset) { assigned.clear(); born.clear(); cursor = 0; y = 0f; scroller.forceFinished(true) }
        invalidate()
    }

    // ── paints ──
    private val INK = Ui.c("#122450")
    private val pText = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Ui.bold; textSize = Ui.dp(14f); color = Ui.c("#24164F") }
    private val pLoc = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Ui.bold; textSize = Ui.dp(12.5f); color = Ui.c("#5B4A8C") }
    private val pFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val pBmp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val GREEN = Ui.c("#22c55e"); private val GREY = Ui.c("#8C9ABB")
    private val VIOLET = Ui.c("#7C3AED"); private val DOT_OFF = Ui.c("#B0BAD1")
    /** the metal rings' colours (the same as Home's TierRing), going once round: gold, silver, bronze */
    private val TIER_COLS = arrayOf(
        intArrayOf(Ui.c("#F9D976"), Ui.c("#C68B12"), Ui.c("#FFF1B0"), Ui.c("#D9A22A"), Ui.c("#F9D976")),
        intArrayOf(Ui.c("#F1F3F8"), Ui.c("#9AA3B5"), Ui.c("#FFFFFF"), Ui.c("#B8BFCC"), Ui.c("#F1F3F8")),
        intArrayOf(Ui.c("#F2C29A"), Ui.c("#9A5A2B"), Ui.c("#FFE0C4"), Ui.c("#B8703A"), Ui.c("#F2C29A")),
    )
    /**
     * each metal ring drawn once into a picture, as many thin slices of colour round the circle (the phone's own sweep
     * gradient left a dark hairline where it starts and ends); null until made
     */
    private val tierPics = arrayOfNulls<Bitmap>(3)
    private fun tierPic(t: Int): Bitmap? {
        tierPics[t]?.let { return it }
        return try {
            val outer = AVA / 2f + Ui.dp(2f); val band = Ui.dp(3.5f)
            val n = Math.ceil((outer * 2).toDouble()).toInt() + 2
            val b = createBitmap(n, n, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            val cols = TIER_COLS[t]
            val ps = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = band }
            val mid = n / 2f; val rr = outer - band / 2f
            val box = RectF(mid - rr, mid - rr, mid + rr, mid + rr)
            val steps = 240
            for (i in 0 until steps) {
                val f = i.toFloat() / steps * (cols.size - 1)
                val k = f.toInt().coerceAtMost(cols.size - 2)
                ps.color = androidx.core.graphics.ColorUtils.blendARGB(cols[k], cols[k + 1], f - k)
                c.drawArc(box, i * 360f / steps - .5f, 360f / steps + 1f, false, ps)
            }
            tierPics[t] = b
            b
        } catch (e: Throwable) { null }
    }

    private val phonePath: Path = PathParser.createPathFromPathData("M6.6 10.8a15 15 0 0 0 6.6 6.6l2.2-2.2c.3-.3.7-.4 1-.2 1.1.4 2.3.6 3.6.6.6 0 1 .4 1 1V20c0 .6-.4 1-1 1A17 17 0 0 1 3 4c0-.6.4-1 1-1h3.5c.6 0 1 .4 1 1 0 1.3.2 2.5.6 3.6.1.3 0 .7-.2 1z")
    private val camPath: Path = PathParser.createPathFromPathData("M4 6h10a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2zM16 10l6-4v12l-6-4z")

    // ── slots ──
    private fun slotX(v: Int) = SLOT_X[Math.floorMod(v, 3)] * width
    private fun slotY(v: Int): Float {
        val g = Math.floorDiv(v, 3); val s = Math.floorMod(v, 3)
        return TOPPAD + (2 * g + (if (s == 2) 1 else 0)) * ROW
    }

    private fun visibleSlots(): List<Int> {
        val lo = y - BEHIND; val hi = y + height + AHEAD
        val r0 = floor((lo - TOPPAD) / ROW).toInt() - 1
        val r1 = ceil((hi - TOPPAD) / ROW).toInt() + 1
        val out = ArrayList<Int>(24)
        for (r in r0..r1) {
            val g = Math.floorDiv(r, 2)
            if (Math.floorMod(r, 2) == 0) { out.add(3 * g); out.add(3 * g + 1) } else out.add(3 * g + 2)
        }
        return out
    }

    private fun pickFor(v: Int, onScreen: MutableSet<String>): Person? {
        if (pool.isEmpty()) return null
        assigned[v]?.let { id -> byId[id]?.let { return it } }
        var p: Person? = null
        for (i in pool.indices) {
            val c = pool[(cursor + i) % pool.size]
            if (!onScreen.contains(c.id) || pool.size <= onScreen.size) { p = c; cursor = (cursor + i + 1) % pool.size; break }
        }
        if (p == null) { p = pool[cursor % pool.size]; cursor = (cursor + 1) % pool.size }
        assigned[v] = p.id
        if (assigned.size > 400) assigned.remove(assigned.keys.first())
        warmAhead()
        return p
    }

    private val asked = HashSet<String>()   // photos being fetched right now

    private fun warmAhead() {
        for (i in 0 until min(WARM_AHEAD, pool.size)) {
            val p = pool[(cursor + i) % pool.size]
            val urls = p.photoUrls
            if (urls.isEmpty() || Photos.get(urls[0], faceSize) != null) continue
            val k = urls[0]
            if (asked.add(k)) Photos.load(urls, faceSize) { asked.remove(k) }
        }
    }

    private fun faceOf(p: Person): Bitmap {
        val urls = p.photoUrls
        if (urls.isNotEmpty()) {
            for (u in urls) Photos.get(u, faceSize)?.let { return it }
            val k = urls[0]
            if (urls.any { !Photos.hasFailed(it) } && asked.add(k)) Photos.load(urls, faceSize) { asked.remove(k); if (it != null) invalidate() }
        }
        return AvatarArt.forPerson(p, faceSize)
    }

    // ── frame ──
    private val visibleIds = HashSet<String>()
    override fun onDraw(canvas: Canvas) {
        val now = SystemClock.uptimeMillis()
        // (the bubbles are moved by the clock and by the finger; drawing only draws where they are)

        // the wallpaper stands still behind the moving bubbles (plain ground colour until its picture is there)
        // theme 36 (owner, 1 Dec 2026): the Ice Glass page — ice blue with the faint snow doodles (was "Moti · Dil")
        snow.setBounds(0, 0, width, height)
        snow.draw(canvas)

        val slots = visibleSlots()
        val onScreen = visibleIds.apply { clear() }
        for (v in slots) assigned[v]?.let { onScreen.add(it) }
        // nearest to the middle of the screen first (same order as the web)
        val mid = y + height / 2f
        val order = slots.sortedBy { abs(slotY(it) - mid) }
        for (v in order) {
            if (!assigned.containsKey(v) && pool.isNotEmpty()) pickFor(v, onScreen)?.let { onScreen.add(it.id) }
        }
        for (v in slots) {
            val id = assigned[v] ?: continue
            val p = byId[id] ?: continue
            val top = slotY(v) - y
            if (top > height + Ui.dp(10f) || top < -BLOCK_H) continue
            if (!born.containsKey(v)) born[v] = now
            drawBubble(canvas, v, p, slotX(v), top, now)
        }
    }

    /** 1 = fully shown; a bubble shrinks and fades as it reaches the top, and fades in at the bottom */
    private fun fade(top: Float): Float {
        val kTop = ((top + Ui.dp(40f)) / Ui.dp(120f)).coerceIn(0f, 1f)
        val kBot = ((height - top) / Ui.dp(70f)).coerceIn(0f, 1f)
        return min(kTop, kBot)
    }

    // ── the name and the city sit under the ticket's dashed line, each in the middle and cut with … if too long ──
    private val PIN_W = Ui.dp(10f); private val PIN_H = Ui.dp(12.5f); private val PIN_GAP = Ui.dp(3f)
    private val PIN_RED = Ui.c("#EF4444")
    /** a location pin in a 24 × 30 box: round head, pointed foot */
    private val pinPath = Path().apply {
        moveTo(12f, 30f)
        cubicTo(12f, 30f, 1f, 18.5f, 1f, 11.5f)
        cubicTo(1f, 5.2f, 5.9f, 0.5f, 12f, 0.5f)
        cubicTo(18.1f, 0.5f, 23f, 5.2f, 23f, 11.5f)
        cubicTo(23f, 18.5f, 12f, 30f, 12f, 30f)
        close()
    }
    /** the ticket, drawn once into a picture (every card looks the same) and then only copied: smooth with many cards */
    private val SHADOW_PAD = Ui.dp(26f)
    private var ticket: Bitmap? = null
    private val tickets = arrayOfNulls<Bitmap>(TrueFindArt.rings.size)
    /** the ticket for a ring (owner, 16 Dec 2026): Home's ticket, no doodles, the top lightly in that ring's colour */
    private fun ticketPic(tier: Int): Bitmap? {
        tickets[tier]?.let { return it }
        return try {
            val pad = SHADOW_PAD.roundToInt()
            val w = Math.round(CARD_W); val h = Math.round(CARD_H)
            val b = createBitmap(w + 2 * pad, h + 2 * pad, Bitmap.Config.ARGB_8888)
            TK.exploreBg(TrueFindArt.ringTint(tier)).apply { setBounds(pad, pad, pad + w, pad + h); draw(Canvas(b)) }
            tickets[tier] = b
            b
        } catch (e: Throwable) { null }
    }
    private fun ticketPic(): Bitmap? {
        ticket?.let { return it }
        return try {
            // room all round for the ticket's soft purple shadow (as on Home), so it is not cut off square
            val pad = SHADOW_PAD.roundToInt()
            val w = Math.round(CARD_W); val h = Math.round(CARD_H)
            val b = createBitmap(w + 2 * pad, h + 2 * pad, Bitmap.Config.ARGB_8888)
            TK.exploreBg().apply { setBounds(pad, pad, pad + w, pad + h); draw(Canvas(b)) }
            ticket = b
            b
        } catch (e: Throwable) { null }
    }
    private fun cut(text: String, paint: Paint, max: Float): String {
        if (paint.measureText(text) <= max) return text
        var t = text
        while (t.length > 1 && paint.measureText("$t…") > max) t = t.dropLast(1)
        return "$t…"
    }

    private fun drawBubble(c: Canvas, v: Int, p: Person, cx: Float, top: Float, now: Long) {
        // never "Busy" (owner, 23 Nov evening): someone online is shown as online even while on a call — a tap still
        // calls, and if she is on another call the call goes to someone else by itself
        val gone = !inPool.contains(p.id)
        // fade + shrink at the top, fade in at the bottom
        val k = fade(top)
        if (k <= 0f) return
        val save = if (k < 1f) c.saveLayerAlpha(cx - BLOCK_W, top - Ui.dp(30f), cx + BLOCK_W, top + BLOCK_H + Ui.dp(30f), (k * 255).roundToInt())
        else c.save()
        val sc = 0.72f + 0.28f * k
        c.translate(cx, top)
        if (sc < 1f) c.scale(sc, sc, 0f, BLOCK_H * 0.4f)

        // ── the ticket round the profile (owner, 7 Dec 2026): Home's lavender ticket, no call button ──
        // owner, 16 Dec 2026: her own template (the ring she bought) as on Home; no template → gold · silver · bronze by place
        val own = p.cardStyle.takeIf { PRing.isRing(it) }?.let { PRing.tierOf(it) }
        val tier = own ?: Math.floorMod(v + Math.floorDiv(v, 3), 3)
        ticketPic(tier)?.let { val pad = SHADOW_PAD.roundToInt().toFloat(); c.drawBitmap(it, -Math.round(CARD_W) / 2f - pad, -pad, pBmp) }

        // ── avatar ──
        val cy = PHOTO_TOP + AVA / 2f
        c.withSavedCanvas {
            c.translate(0f, cy)
            tapAt[v]?.let { t ->
                val f = (now - t) / 350f
                if (f >= 1f) tapAt.remove(v) else { val s = 1f - 0.12f * (1f - abs(1f - 2f * f)); c.scale(s, s) }
            }
            val r = AVA / 2f
            // 7 Dec 2026 (owner): Home's gold · silver · bronze metal rings round the photo (one of the three per card, mixed
            // so neighbours differ); a thin white edge inside the metal, as on Home's tickets; grey when gone
            if (own == null) tierPic(tier)?.let { c.drawBitmap(it, -it.width / 2f, -it.height / 2f, pBmp) }
            pFill.color = if (gone) GREY else Color.WHITE
            c.drawCircle(0f, 0f, r + Ui.dp(2f) - Ui.dp(3.5f), pFill)
            // (no pulsing circle around the photo any more: owner, 20 Nov — the bubbles only move)
            val fr = r - Ui.dp(4f)
            val face = faceOf(p)
            tmpRect.set(-fr, -fr, fr, fr)
            c.drawBitmap(face, null, tmpRect, pBmp)
            // her template's own ring picture over the photo (its clear middle is the photo's opening)
            if (own != null) Tf.pic(context, TrueFindArt.ring(own))?.let {
                val half = (r - Ui.dp(1.5f)) / PRing.PHOTO
                tmpRect.set(-half, -half, half, half)
                c.drawBitmap(it, null, tmpRect, pBmp)
            }

            // call mark at the bottom of the photo: purple camera = video, green phone = voice
            val video = p.callType == "video"
            val br = MARK_R; val by = r - MARK_IN
            pFill.color = Color.WHITE; c.drawCircle(0f, by, br, pFill)
            pFill.color = if (gone) GREY else if (video) VIOLET else GREEN
            c.drawCircle(0f, by, br - Ui.dp(2.5f), pFill)
            c.withSave {
            val icon = if (video) Ui.dp(14f) else Ui.dp(13f)
            c.translate(-icon / 2f, by - icon / 2f)
            c.scale(icon / 24f, icon / 24f)
            pFill.color = Color.WHITE
            c.drawPath(if (video) camPath else phonePath, pFill)
            }

            // (no blue verified tick on the photo any more: owner, 30 Nov)
        }

        // ── under the dashed line: the name with its blinking dot, then the red pin and the city (owner, 7 Dec 2026) ──
        val dashY = Ui.dp(TK.EXPLORE_DASH_Y)
        val room = CARD_W - 2 * SIDE_IN
        val dot = DOT; val gap = DOT_GAP
        val shown = cut(p.firstName.ifBlank { "Someone" }, pText, room - dot - gap)
        val nw = pText.measureText(shown)
        val tw = nw + gap + dot
        val nameBase = dashY + Ui.dp(22f)
        var x = -tw / 2f
        c.drawText(shown, x, nameBase, pText); x += nw + gap
        pFill.color = if (gone) DOT_OFF else GREEN
        if (!gone) pFill.alpha = (255 * blink(now)).roundToInt()
        c.drawCircle(x + dot / 2f, nameBase - Ui.dp(5f), dot / 2f, pFill)
        pFill.alpha = 255

        val place = cut(p.place.ifBlank { "India" }, pLoc, room - PIN_W - PIN_GAP)
        val cw = PIN_W + PIN_GAP + pLoc.measureText(place)
        val cityBase = nameBase + Ui.dp(20f)
        val cx0 = -cw / 2f
        c.withSave {
        c.translate(cx0, cityBase - PIN_H + Ui.dp(1f))
        c.scale(PIN_W / 24f, PIN_H / 30f)
        pFill.color = PIN_RED; c.drawPath(pinPath, pFill)
        pFill.color = Color.WHITE; c.drawCircle(12f, 11.5f, 4.2f, pFill)
        }
        c.drawText(place, cx0 + PIN_W + PIN_GAP, cityBase, pLoc)

        c.restoreToCount(save)
    }

    private val tmpRect = RectF()

    // the wallpaper's picture is drawn in the background the first time; the feed shows it as soon as it is there
    private val snow = SparkleSky.page()   // 4 Dec (owner): "2 · Sparkle Night"

    private fun blink(now: Long): Float {
        // opacity 1 → .25 → 1 every 1.1 s (ease-in-out)
        val f = (now % 1100L) / 1100f
        return (0.625f + 0.375f * cos(2 * PI * f)).toFloat()
    }

    // ── touch: drag, fling, tap ──
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (tracker == null) tracker = VelocityTracker.obtain()
        tracker?.addMovement(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                auto = false
                scroller.forceFinished(true)
                // a finger on the feed means it is on screen: its clock must run (it can never be left stopped)
                if (isShown && windowVisibility == VISIBLE) keepRunning()
                downY = e.y; lastY = e.y; moved = 0f; dragging = false
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                val dy = e.y - lastY
                lastY = e.y
                moved += abs(dy)
                if (!dragging && abs(e.y - downY) > slop) dragging = true
                if (dragging) { y -= dy; invalidate() }
            }
            MotionEvent.ACTION_UP -> {
                if (!dragging) {
                    hit(e.x, e.y)
                } else {
                    tracker?.computeCurrentVelocity(1000, maxFling)
                    val vy = tracker?.yVelocity ?: 0f
                    scroller.fling(0, y.roundToInt(), 0, (-vy).roundToInt(), 0, 0, Int.MIN_VALUE / 2, Int.MAX_VALUE / 2)
                }
                dragging = false
                tracker?.recycle(); tracker = null
                postInvalidateOnAnimation()
            }
            MotionEvent.ACTION_CANCEL -> {
                dragging = false
                tracker?.recycle(); tracker = null
            }
        }
        return true
    }

    // Only the round photo calls (owner, 30 Nov): a tap on the name, the city or the space around them does nothing.
    // The circle is the photo with its white ring and the call mark at its foot, as drawn (smaller near the top).
    private fun hit(px: Float, py: Float) {
        for (v in visibleSlots()) {
            val id = assigned[v] ?: continue
            val p = byId[id] ?: continue
            val cx = slotX(v); val top = slotY(v) - y
            val k = fade(top)
            if (k <= 0f) continue
            val sc = 0.72f + 0.28f * k
            val pivot = top + BLOCK_H * 0.4f
            val cy = pivot + (PHOTO_TOP + AVA / 2f - BLOCK_H * 0.4f) * sc
            val r = AVA / 2f * sc
            val dx = px - cx; val dyC = py - cy
            val inPhoto = dx * dx + dyC * dyC <= r * r
            // the call mark (radius 15) sits on the photo's foot, its middle r - 2 below the photo's middle
            val bR = MARK_R * sc; val bY = cy + (AVA / 2f - MARK_IN) * sc
            val inMark = dx * dx + (py - bY) * (py - bY) <= bR * bR
            if (inPhoto || inMark) {
                tapAt[v] = SystemClock.uptimeMillis()
                invalidate()
                onTap(p)
                return
            }
        }
    }
}

/**
 * Explore's wallpaper (design "#83-1 Moti · Dil", chosen by the owner on 20 Nov): pearl white with thin purple
 * heart doodles, for the native app only (the web's Explore keeps its older purple background). One picture of
 * 360 × 420 (assets/explore/moti-dil.svg), drawn once, off the main thread, and then repeated across the feed.
 */
object Wallpaper {
    val GROUND: Int = SparkleSky.BG
    private const val FILE = "explore/moti-dil.svg"
    /** how strongly the doodles show (of 255): 36 ≈ 14 % (owner, 30 Nov: barely there, seen only when you look closely; was 100 %) */
    private const val DOODLE_ALPHA = 36

    /** the repeating picture; null until it has been drawn (the plain ground colour shows meanwhile) */
    var paint: Paint? = null
        private set
    private var asked = false
    private val waiting = ArrayList<() -> Unit>()

    /** Draws the picture if that has not been done yet; [ready] is called (on the main thread) once it is there. */
    fun load(ctx: Context, ready: () -> Unit) {
        if (paint != null) return
        waiting.add(ready)
        if (asked) return
        asked = true
        val assets = ctx.applicationContext.assets
        val w = Ui.dpi(360f); val h = Ui.dpi(420f)
        Api.async({
            try {
                val xml = assets.open(FILE).bufferedReader().use { it.readText() }
                val tile = createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val c = Canvas(tile)
                c.drawColor(GROUND)
                // the doodles very faint (owner, 30 Nov): seen only when you look closely
                val layer = c.saveLayerAlpha(0f, 0f, w.toFloat(), h.toFloat(), DOODLE_ALPHA)
                Svg.once(xml).draw(c, 0f, 0f, w.toFloat(), h.toFloat(), meet = false)
                c.restoreToCount(layer)
                tile.setHasAlpha(false)   // nothing shows through it: the phone draws it without blending
                Paint(Paint.FILTER_BITMAP_FLAG).apply { shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT) }
            } catch (e: Throwable) {
                null   // no picture (not enough memory, a broken file): the plain ground colour stays
            }
        }) { made ->
            paint = made
            val call = ArrayList(waiting)
            waiting.clear()
            if (made != null) call.forEach { it() }
        }
    }
}
