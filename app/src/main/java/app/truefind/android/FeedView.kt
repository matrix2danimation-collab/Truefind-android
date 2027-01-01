package app.truefind.android

import androidx.core.graphics.withSave

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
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
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Explore's moving feed, drawn natively (no web page). Since 28 Dec 2026 (owner, "Welcome Style"): the first
 * page's look on white — open faces on their soft coloured shapes in three sizes, dotted lines and small voice waves between
 * them, and only here and there a small coloured "TF" (3, at times 4, on the screen, far from each other; they move with the
 * faces, so none ever lies on a face or a name). At the top and the bottom only a light white haze (40 % of the first picture's).
 *  - Moves up on its own (32.5 per second; 25 until 8 Dec 2026) each time Explore is opened; once you
 *    touch it, it stops drifting until Explore is opened again.
 *  - Drag up or down; it glides on after you let go (the phone's own fling).
 *  - Its own clock ([clock]) moves it: one tick per screen frame while Explore shows.
 *  - A face (or its call mark) goes in under the finger and comes back; a tap → [onTap]: the call of its mark.
 * Every frame is drawn by the phone's graphics chip; the faces are ready pictures.
 */
@SuppressLint("ViewConstructor")
class FeedView(ctx: Context, private val onTap: (Person) -> Unit) : View(ctx) {

    // the twelve faces are read from the app's files once, away from the drawing
    init { FeedArt.warm(ctx.applicationContext) { postInvalidate() } }

    // ── geometry ── in his picture's own units (it is 390 wide); one unit = [u] on this phone
    private var u = Ui.dp(1f)
    private var left0 = 0f                 // (a very wide screen: the faces stay in the middle)
    /** a block of six faces, 600 high, again and again: left, top, size */
    private val SLOT_X = floatArrayOf(12f, 240f, 140f, 232f, 26f, 152f)
    private val SLOT_Y = floatArrayOf(0f, 64f, 208f, 300f, 364f, 508f)
    private val SLOT_S = floatArrayOf(146f, 124f, 98f, 146f, 124f, 98f)
    private val BLOCK = 600f
    private val TOPPAD = 20f
    private val TALL = 196f                // the tallest face with its name and city
    private val AHEAD = Ui.dp(500f)
    private val BEHIND = Ui.dp(120f)
    private val AUTO = Ui.dp(32.5f)    // per second, upward (8 Dec 2026, owner: 30% faster than 25)
    private val WARM_AHEAD = 14
    val faceSize = Ui.dpi(120f)

    // ── state ──
    private var pool: List<Person> = emptyList()
    private var byId: Map<String, Person> = emptyMap()
    private var inPool: Set<String> = emptySet()
    private val assigned = LinkedHashMap<Int, String>()
    private var cursor = 0
    private var y = 0f
    private var auto = true
    private var pressed: Int? = null       // the face under the finger …
    private var pressedMark = false        // … or only its call mark
    private var pressAt = 0L
    private val letGo = HashMap<Int, Long>()     // face → when the finger left it (it comes back out)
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
        // (1 Jan 2027: nobody touching it, the drift goes on in every other frame of a 90 or 120 screen, in the same frames as the
        // bar's face — the faces were painted 90 times a second, and on the owner's hot phone 3 of 10 frames came late)
        if (!dragging && pressed == null && letGo.isEmpty() && scroller.isFinished && !FrameGate.on(this)) return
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
        if (reset) { assigned.clear(); cursor = 0; y = 0f; scroller.forceFinished(true) }
        invalidate()
    }

    // ── paints ──
    private val pText = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Ui.bold; color = One.INK }
    private val pLoc = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Ui.text(ctx, "", 12f, Color.BLACK, false).typeface; color = Ui.c("#4F4A68") }
    private val pFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val pBmp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val GREEN = Ui.c("#22B45A"); private val GREY = Ui.c("#8C9ABB")
    private val DOT_OFF = Ui.c("#8F97B0")
    private val phonePath: Path = PathParser.createPathFromPathData("M6.6 10.8a15 15 0 0 0 6.6 6.6l2.2-2.2c.3-.3.7-.4 1-.2 1.1.4 2.3.6 3.6.6.6 0 1 .4 1 1V20c0 .6-.4 1-1 1A17 17 0 0 1 3 4c0-.6.4-1 1-1h3.5c.6 0 1 .4 1 1 0 1.3.2 2.5.6 3.6.1.3 0 .7-.2 1z")
    private val camPath: Path = PathParser.createPathFromPathData("M4 6h10a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2zM16 10l6-4v12l-6-4z")

    // ── slots ──
    private fun sOf(v: Int) = Math.floorMod(v, 6)
    private fun size(v: Int) = SLOT_S[sOf(v)] * u
    private fun slotX(v: Int) = left0 + (SLOT_X[sOf(v)] + SLOT_S[sOf(v)] / 2f) * u        // the face's middle
    private fun slotY(v: Int): Float = (TOPPAD + Math.floorDiv(v, 6) * BLOCK + SLOT_Y[sOf(v)]) * u   // its top

    private val slotList = ArrayList<Int>(24)
    private fun visibleSlots(): List<Int> {
        val lo = y - BEHIND; val hi = y + height + AHEAD
        val g0 = floor((lo / u - TOPPAD - TALL) / BLOCK).toInt() - 1
        val g1 = ceil((hi / u - TOPPAD) / BLOCK).toInt()
        slotList.clear()
        for (g in g0..g1) for (s in 0 until 6) {
            val v = 6 * g + s; val t = slotY(v)
            if (t + TALL * u >= lo && t <= hi) slotList.add(v)
        }
        return slotList
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        if (w <= 0 || h <= 0) return
        val old = u
        u = min(w / 390f, Ui.dp(1.4f))
        left0 = (w - 390f * u) / 2f
        if (ow > 0 && old != u) y = y / old * u
        makeLines(); if (w != ow || old != u || web == null) makePictures()
        val haze = 60f * u; val foot = h - Ui.dp(20f)      // (the buttons' panel covers the last 20)
        pTop.shader = LinearGradient(0f, 0f, 0f, haze, Ui.ca("#ffffff", HAZE), Ui.ca("#ffffff", 0f), Shader.TileMode.CLAMP)
        pFoot.shader = LinearGradient(0f, foot - haze, 0f, foot, Ui.ca("#ffffff", 0f), Ui.ca("#ffffff", HAZE), Shader.TileMode.CLAMP)
    }

    // ── the dotted lines and the voice waves of a block, worked out once (points and strokes, no path is measured in a frame) ──
    private val COL = intArrayOf(Ui.c("#A9B8F5"), Ui.c("#A6DDC4"), Ui.c("#F2BE9B"), Ui.c("#C9B8FA"))
    private var lines: Array<FloatArray> = emptyArray()
    private var waves: Array<FloatArray> = emptyArray()
    private fun makeLines() {
        lines = Array(6) { s ->
            val e = (s + 1) % 6; val down = if (s == 5) BLOCK else 0f
            val ax = SLOT_X[s] + SLOT_S[s] / 2; val ay = SLOT_Y[s] + SLOT_S[s] / 2
            val bx = SLOT_X[e] + SLOT_S[e] / 2; val by = SLOT_Y[e] + SLOT_S[e] / 2 + down
            val mx = (ax + bx) / 2 + if (s % 2 == 1) 46f else -46f; val my = (ay + by) / 2
            val pts = ArrayList<Float>(); var px = ax; var py = ay; var gone = 0f
            for (k in 1..400) {
                val t = k / 400f; val q = 1 - t
                val x = q * q * ax + 2 * q * t * mx + t * t * bx; val yy = q * q * ay + 2 * q * t * my + t * t * by
                gone += kotlin.math.hypot(x - px, yy - py); px = x; py = yy
                if (gone >= 7f) { gone -= 7f; pts.add(left0 + x * u); pts.add((yy + TOPPAD) * u) }
            }
            pts.toFloatArray()
        }
        val high = floatArrayOf(4f, 9f, 16f, 24f, 14f, 20f, 10f, 5f)
        waves = arrayOf(330f to 262f, 52f to 262f, 60f to 566f, 330f to 560f).map { (x, yy) ->
            FloatArray(high.size * 4) { n ->
                val i = n / 4
                when (n % 4) { 0, 2 -> left0 + (x + (i - 3.5f) * 5f) * u; 1 -> (yy + TOPPAD - high[i] / 2) * u; else -> (yy + TOPPAD + high[i] / 2) * u }
            }
        }.toTypedArray()
    }
    private val WAVE_COL = intArrayOf(1, 3, 2, 0)

    // ── a block's lines and waves, the "TF" marks and the call signs as small finished pictures (1 Jan 2027): about 400 round
    // dots and a dozen outlines were worked out again in every frame; a picture is only put down ──
    private var web: Bitmap? = null
    private val WEB_TOP = 80f; private val WEB_TALL = 624f          // (the part of a block the lines and the waves stand in)
    private var tfs: Array<Bitmap>? = null                          // place × colour
    private val TF_BOX = 44f
    private var picsFor = 0
    private fun makePictures() {
        val my = ++picsFor; val w = width; val at = u; val l = lines; val wv = waves
        web = null; tfs = null; signs.clear()
        Api.async<Pair<Bitmap, Array<Bitmap>>?>({ try { Pair(paintWeb(w, at, l, wv), Array(12) { k -> paintTf(k / 4, k % 4, at) }) } catch (e: Throwable) { null } }) { x ->
            if (my == picsFor && x != null) { web = x.first; tfs = x.second; invalidate() }
        }
    }
    private fun paintWeb(w: Int, u: Float, lines: Array<FloatArray>, waves: Array<FloatArray>): Bitmap {
        val b = Bitmap.createBitmap(w, ceil(WEB_TALL * u).toInt(), Bitmap.Config.ARGB_8888); val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeWidth = 2.4f * u }
        c.translate(0f, -WEB_TOP * u)
        for (s in lines.indices) { p.color = COL[s % 4]; c.drawPoints(lines[s], p) }
        for (i in waves.indices) { p.color = COL[WAVE_COL[i]]; c.drawLines(waves[i], p) }
        b.prepareToDraw()
        return b
    }
    private fun paintTf(i: Int, col: Int, u: Float): Bitmap {
        val n = ceil(TF_BOX * u).toInt(); val b = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        val p = Paint(pTf).apply { textSize = 21f * u; strokeWidth = 1.5f * u; color = TF_COL[col]; alpha = 204 }
        c.rotate(TF_TILT[i], n / 2f, n * .68f); c.drawText("TF", n / 2f, n * .68f, p)
        b.prepareToDraw()
        return b
    }
    /** a call mark's sign (white), [icon] px wide */
    private val signs = HashMap<Int, Bitmap>()
    private fun sign(video: Boolean, icon: Float): Bitmap {
        val n = ceil(icon).toInt()
        return signs.getOrPut(n * 2 + (if (video) 1 else 0)) {
            Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888).also { b ->
                val c = Canvas(b); c.scale(n / 24f, n / 24f)
                c.drawPath(if (video) camPath else phonePath, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
            }
        }
    }

    // ── the haze at the top and the bottom (owner, 28 Dec 2026: 60 % of the white taken away, 40 % kept) ──
    private val HAZE = 0.4f
    private val pTop = Paint(); private val pFoot = Paint()

    // ── the "TF" marks (owner, 28 Dec 2026: "पूरी स्क्रीन में 3 से 4 टीएफ मैक्सिमम"): three in a block of 600, 200 apart, in the
    // empty places; pink, orange, red and green take turns ── left (middle), base line, tilt
    private val TF_X = floatArrayOf(284f, 104f, 194f)
    private val TF_Y = floatArrayOf(29f, 230f, 443f)
    private val TF_TILT = floatArrayOf(-12f, 8f, -10f)
    private val TF_COL = intArrayOf(Ui.c("#F472A8"), Ui.c("#F59A3E"), Ui.c("#EF5A5A"), Ui.c("#3DBE7B"))
    private val pTf = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Ui.bold; textAlign = Paint.Align.CENTER; style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; letterSpacing = 0.015f; textSkewX = -0.176f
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
        if (width == 0 || height == 0) return
        val now = SystemClock.uptimeMillis()
        // (the faces are moved by the clock and by the finger; drawing only draws where they are)
        // The background: only ever inside this view (never drawColor — Explore does not clip its children, and a hidden
        // Explore is still drawn: it would paint every other page)
        pFill.color = One.PAGE
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), pFill)

        val slots = visibleSlots()
        val onScreen = visibleIds.apply { clear() }
        var missing = false
        for (v in slots) { val id = assigned[v]; if (id != null) onScreen.add(id) else missing = true }
        if (missing && pool.isNotEmpty()) {
            // nearest to the middle of the screen first
            val mid = y + height / 2f
            for (v in slots.sortedBy { abs(slotY(it) - mid) }) if (!assigned.containsKey(v)) pickFor(v, onScreen)?.let { onScreen.add(it.id) }
        }

        // the lines and the waves run under the faces
        if (pool.isNotEmpty()) {
            val g0 = floor((y / u - TOPPAD) / BLOCK).toInt() - 1
            val g1 = floor(((y + height) / u - TOPPAD) / BLOCK).toInt()
            pTf.textSize = 21f * u; pTf.strokeWidth = 1.5f * u
            for (g in g0..g1) {
                val dy = g * BLOCK * u - y
                val made = web; val marks = tfs
                if (made != null && marks != null) {
                    val t = WEB_TOP * u + dy
                    if (t < height && t + made.height > 0f) canvas.drawBitmap(made, 0f, t, pBmp)
                    for (i in TF_X.indices) {
                        val ty = (TOPPAD + TF_Y[i]) * u + dy
                        if (ty < -10f * u || ty > height + 30f * u) continue
                        val b = marks[i * 4 + Math.floorMod(g * 3 + i + 3, 4)]
                        canvas.drawBitmap(b, left0 + TF_X[i] * u - b.width / 2f, ty - b.height * .68f, pBmp)
                    }
                    continue
                }
                // (the first moment, until the pictures are made)
                canvas.withSave {
                    canvas.translate(0f, dy)
                    for (s in lines.indices) {
                        val from = (TOPPAD + SLOT_Y[s]) * u + dy; val to = (TOPPAD + SLOT_Y[(s + 1) % 6] + SLOT_S[s] + (if (s == 5) BLOCK else 0f)) * u + dy
                        if (to < 0f || from > height) continue
                        pLine.color = COL[s % 4]; pLine.strokeWidth = 2.4f * u
                        canvas.drawPoints(lines[s], pLine)
                    }
                    for (i in TF_X.indices) {
                        val ty = (TOPPAD + TF_Y[i]) * u
                        if (ty + dy < -10f * u || ty + dy > height + 30f * u) continue
                        pTf.color = TF_COL[Math.floorMod(g * 3 + i + 3, 4)]; pTf.alpha = 204
                        canvas.withSave { canvas.rotate(TF_TILT[i], left0 + TF_X[i] * u, ty); canvas.drawText("TF", left0 + TF_X[i] * u, ty, pTf) }
                    }
                    pLine.strokeWidth = 2.4f * u
                    for (i in waves.indices) {
                        val at = waves[i][1] + dy
                        if (at < -30f * u || at > height + 30f * u) continue
                        pLine.color = COL[WAVE_COL[i]]
                        canvas.drawLines(waves[i], pLine)
                    }
                }
            }
        }

        for (v in slots) {
            val id = assigned[v] ?: continue
            val p = byId[id] ?: continue
            val top = slotY(v) - y
            if (top > height || top < -TALL * u) continue
            drawFace(canvas, v, p, slotX(v), top, now)
        }
        // the light haze over the faces coming in and going out
        canvas.drawRect(0f, 0f, width.toFloat(), 60f * u, pTop)
        canvas.drawRect(0f, height - Ui.dp(20f) - 60f * u, width.toFloat(), height.toFloat(), pFoot)
    }

    /** a member's face among the twelve (its place in [FeedArt]); -1 for a member with an own photo */
    private val artFor = HashMap<String, Int>()
    private fun artOf(p: Person): Int = artFor.getOrPut(p.id + "|" + p.photo) {
        if (p.photoUrls.any { it.startsWith("http") }) -1
        else {
            val key = p.callId.ifEmpty { p.id }.ifEmpty { p.name }
            FeedArt.indexOf(if (MemberPortraits.bundled(p.photo)) MemberPortraits.artwork(p.photo) else TrueFindArt.face(p.gender != "male", key))
        }
    }
    private fun cut(text: String, paint: Paint, max: Float): String {
        if (paint.measureText(text) <= max) return text
        var t = text
        while (t.length > 1 && paint.measureText("$t…") > max) t = t.dropLast(1)
        return "$t…"
    }

    /** how far in a face is: 0 = out, 1 = fully in under the finger (in over 90 ms, back over 180 ms) */
    private fun pressOf(v: Int, now: Long): Float {
        if (pressed == v) return ((now - pressAt) / 90f).coerceIn(0f, 1f)
        val t = letGo[v] ?: return 0f
        val f = (now - t) / 180f
        if (f >= 1f) { letGo.remove(v); return 0f }
        return 1f - f * f * (3f - 2f * f)
    }
    private fun release() { pressed?.let { letGo[it] = SystemClock.uptimeMillis() }; pressed = null; invalidate() }

    // the call mark: at the face's right foot
    private fun markR(v: Int) = (when (SLOT_S[sOf(v)]) { 146f -> 18f; 124f -> 16.5f; else -> 14.5f }) * u
    private fun markX(v: Int) = size(v) / 2f - 0.04f * size(v) - markR(v)
    private fun markY(v: Int) = size(v) + 2f * u - markR(v)

    private fun drawFace(c: Canvas, v: Int, p: Person, cx: Float, top: Float, now: Long) {
        // never "Busy" (owner, 23 Nov evening): someone online is shown as online even while on a call — a tap still
        // calls, and if she is on another call the call goes to someone else by itself
        val gone = !inPool.contains(p.id)
        val s = size(v)
        val press = pressOf(v, now)
        c.withSave {
            c.translate(cx, top)
            if (press > 0f && !pressedMark) { val k = 1f - 0.09f * press; c.scale(k, k, 0f, s / 2f) }

            val art = artOf(p)
            if (art >= 0) FeedArt.face(art)?.let {
                val pad = s * FeedArt.PAD
                tmpRect.set(-s / 2f - pad, -pad, s / 2f + pad, s + pad)
                c.drawBitmap(it, null, tmpRect, pBmp)
            } else {
                // a member's own photo: round, on a white edge
                pFill.color = Color.WHITE
                c.drawCircle(0f, s / 2f, s / 2f, pFill)
                val fr = s / 2f - 4f * u
                tmpRect.set(-fr, s / 2f - fr, fr, s / 2f + fr)
                c.drawBitmap(faceOf(p), null, tmpRect, pBmp)
            }

            // call mark: Voice purple, Video black, as every call button of the app (owner, 23 Dec 2026)
            c.withSave {
                c.translate(markX(v), markY(v))
                if (press > 0f && pressedMark) { val k = 1f - 0.2f * press; c.scale(k, k) }
                val video = p.callType == "video"
                val r = markR(v)
                pFill.color = Color.WHITE; c.drawCircle(0f, 0f, r, pFill)
                pFill.color = if (gone) GREY else if (video) One.BLACK else One.PRI
                c.drawCircle(0f, 0f, r - 2.5f * u, pFill)
                val icon = r * (if (video) 1.02f else 0.94f)
                tmpRect.set(-icon / 2f, -icon / 2f, icon / 2f, icon / 2f)
                c.drawBitmap(sign(video, icon), null, tmpRect, pBmp)
            }

            // the name with its blinking dot, under it the city
            val big = SLOT_S[sOf(v)]
            pText.textSize = (if (big == 146f) 16f else if (big == 124f) 15f else 14f) * u
            pLoc.textSize = 12.5f * u
            val room = max(s, 130f * u)
            val dot = 7f * u; val gap = 5f * u
            val shown = cut(p.firstName.ifBlank { "Someone" }, pText, room - dot - gap)
            val nw = pText.measureText(shown)
            val x = -(nw + gap + dot) / 2f
            val base = s + 20f * u
            c.drawText(shown, x, base, pText)
            pFill.color = if (gone) DOT_OFF else GREEN
            if (!gone) pFill.alpha = (255 * blink(now)).roundToInt()
            c.drawCircle(x + nw + gap + dot / 2f, base - 5f * u, dot / 2f, pFill)
            pFill.alpha = 255
            val place = cut(p.place.ifBlank { "India" }, pLoc, room)
            c.drawText(place, -pLoc.measureText(place) / 2f, base + 17f * u, pLoc)
        }
    }

    private val tmpRect = RectF()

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
                pressed = under(e.x, e.y)?.also { pressAt = SystemClock.uptimeMillis(); letGo.remove(it); invalidate() }
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                val dy = e.y - lastY
                lastY = e.y
                moved += abs(dy)
                if (!dragging && abs(e.y - downY) > slop) { dragging = true; release() }
                if (dragging) { y -= dy; invalidate() }
            }
            MotionEvent.ACTION_UP -> {
                if (!dragging) {
                    val v = pressed
                    // (the finger must leave on the same face it came down on)
                    val same = v != null && under(e.x, e.y) == v
                    release()
                    if (same) assigned[v]?.let { byId[it] }?.let { onTap(it) }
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
                release()
                tracker?.recycle(); tracker = null
            }
        }
        return true
    }

    // Only the face and its call mark call (owner, 30 Nov): the name, the city and the space around them do nothing.
    private fun under(px: Float, py: Float): Int? {
        for (v in visibleSlots()) {
            val id = assigned[v] ?: continue
            if (!byId.containsKey(id)) continue
            val dx = px - slotX(v); val dy = py - (slotY(v) - y)
            val s = size(v)
            // (the mark is small: a finger may be a little beside it)
            val r = markR(v) + 5f * u; val mx = dx - markX(v); val my = dy - markY(v)
            if (mx * mx + my * my <= r * r) { pressedMark = true; return v }
            val fy = dy - s / 2f
            if (dx * dx + fy * fy <= s * s / 4f) { pressedMark = false; return v }
        }
        return null
    }
}
