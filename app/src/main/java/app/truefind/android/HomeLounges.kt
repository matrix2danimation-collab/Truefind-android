package app.truefind.android

import androidx.core.graphics.createBitmap
import androidx.core.graphics.toColorInt
import androidx.core.graphics.withSave

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.text.TextPaint
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import app.truefind.android.login.CssBox
import org.json.JSONObject
import kotlin.math.sin

/**
 * Audio Lounges on Home (owner, 4 Dec 2026, from the upgrade preview): under #New, a sideways row of big dark-purple
 * cards with neon-green touches. Each card is an Audio Room that is LIVE right now (the same rooms as Live Room,
 * from liveRoom "home"): its LIVE ROOM / GAME ROOM tag, moving sound bars, the room's name, the host · language,
 * small round faces (host + seats) and Join (opens the room). When fewer than two rooms are live, the
 * two lounges of the preview fill the row: "Late Night Talks" and "Truth & Dare Room" — an approved host / creator
 * starts that lounge (Go Live, filled in), everyone else sees the live rooms. (No "See all" on this line since 6 Dec 2026.)
 */
@SuppressLint("ViewConstructor")
class HomeLounges(ctx: Context, private val m: Zm, private val go: (String) -> Unit) : LinearLayout(ctx) {
    private val row = LinearLayout(ctx).apply { orientation = VERTICAL; clipChildren = false; clipToPadding = false }
    /** the picture of the home answer last given to [set] (null = none yet / none could be had) and whether [set] has run at all */
    private var lastHome: JSONObject? = null
    private var loaded = false
    /**
     * Faces for the two lounges that show while no room is live (owner, 5 Dec 2026: "प्रोफाइल की छोटी छोटी फोटो आनी चाहिए,
     * कलर सा नहीं"): the app's own profile pictures (assets, the same faces as the Online cards), never plain colours.
     */
    private var faces: List<String> = emptyList()
    fun setFaces(list: List<String>) {
        if (list == faces) return
        faces = list
        fillAll()
    }

    private val shownKeys = arrayOfNulls<String>(3)
    private var dance: JSONObject? = null
    private val strips: List<LiveStrip> = LiveKind.entries.mapIndexed { i, _ -> LiveStrip(ctx).apply { visibility = if (i == 0) VISIBLE else INVISIBLE } }
    private val stage = FrameLayout(ctx).apply { clipChildren = false; clipToPadding = false }
    private val deck: LiveDeck = LiveDeck(ctx, m, { showFaces(it) }, { openKind(it) })

    init {
        orientation = VERTICAL
        clipChildren = false
        // (owner, 5 Dec 2026: the heading reads "Video Lounges")
        // (owner, 5 Dec 2026: the title's last letters were cut at the bottom — "g" lost its tail. The line is taller now
        // (1.2 → 1.5 of the size); the extra room is taken back from the margins so the title and the cards stay where they were)
        // (owner, 6 Dec 2026: no "See all" beside "Video Lounges")
        // (owner, 8 Dec 2026: the lounges take the whole width so the Video Lounge box can go edge to edge; the heading keeps
        // its old place)
        // (owner, 8 Dec 2026: no "Video Lounges" heading over the box any more)
        // owner, 8 Dec 2026: the Video Lounge box on top, the small game box under it (one under the other, full width)
        row.setPadding(0, m.pi(4f), 0, m.pi(10f))
        addView(row, LayoutParams(-1, -2).apply { topMargin = m.pi(5f) })
        // owner, 22 Dec 2026: the cards Live Talk · Live Dance · Live Singing (LiveDeck) in place of the one
        // Live box, and under them the faces live in the front card's rooms
        row.addView(deck, LayoutParams(-1, -2))
        for (f in strips) stage.addView(f, FrameLayout.LayoutParams(-1, -1))
        row.addView(stage, LayoutParams(-1, m.pi(STRIP_H)).apply { topMargin = m.pi(6f) })
        fillAll()
    }

    // ═════════════════ the three kinds (owner, 22 Dec 2026) ═════════════════
    /** Live Dance's answer (liveDance "home"): the dances live now; null when it could not be had */
    fun setDance(home: JSONObject?) { dance = home; fillAll() }

    /** the rooms of a kind that are live now (my own too: it counts, but is not among the faces) */
    private fun roomsOf(k: LiveKind): List<JSONObject> = when (k) {
        LiveKind.TALK -> liveOrder(lastHome).filter { !liveIsSinging(it) }
        LiveKind.SING -> liveOrder(lastHome).filter { liveIsSinging(it) }
        LiveKind.DANCE -> if (LiveDanceScreen.SOON) emptyList() else DK.arr(dance?.optJSONArray("rooms")).filter { it.optBoolean("live", true) }
    }
    private fun fillAll() = LiveKind.entries.forEach { fill(it) }
    private fun fill(k: LiveKind) {
        val i = k.ordinal
        val rooms = roomsOf(k)
        val mine = (if (k == LiveKind.DANCE) dance?.optJSONObject("my_room")?.takeIf { it.optBoolean("live") } else liveMine(lastHome))?.optString("id")
        val open = rooms.filter { !it.optBoolean("full") && it.optString("id") != mine }.take(MAX_STRIP)
        deck.setCount(k, rooms.size)
        // (owner, 28 Dec 2026: the faces under Dance and Singing say LIVE like Talk's. Talk's and Singing's test lives come from the
        // server, for the admin's phone only; Live Dance has none while it is "Coming soon", so there his phone shows the same
        // test hosts. Everybody else sees LIVE only on somebody who really is live)
        val demos = if (open.isEmpty() && k != LiveKind.TALK) liveOrder(lastHome).filter { it.optBoolean("demo") && !liveIsSinging(it) }.reversed().take(8) else emptyList()
        val key = if (demos.isNotEmpty()) "demo|" + demos.joinToString("|") { it.optString("id") } else if (open.isEmpty()) "none|" + faces.joinToString(",") else open.joinToString("|") { "${it.optString("id")}:${it.optJSONObject("host")?.optString("photo")}:${it.optJSONObject("host")?.optString("name")}" }
        if (key == shownKeys[i]) return
        shownKeys[i] = key
        val strip = strips[i]
        strip.clear()
        if (open.isNotEmpty()) open.forEach { r ->
            val host = r.optJSONObject("host") ?: JSONObject()
            val to = (if (k == LiveKind.DANCE) "/dance/" else "/live/") + r.optString("id")
            strip.add(host.optString("photo"), host.optString("name").ifBlank { "Live" }, true) { go(to) }
        } else if (demos.isNotEmpty()) demos.forEach { r ->
            val host = r.optJSONObject("host") ?: JSONObject()
            strip.add(host.optString("photo"), host.optString("name").ifBlank { "Live" }, true) { openKind(k) }
        } else {
            // no one live in this kind: the app's faces with no LIVE tag, as before (each kind starts at another face)
            val f = faces.take(8); val at = if (f.isEmpty()) 0 else (i * 3) % f.size
            (f.drop(at) + f.take(at)).forEach { strip.add("asset:$it", null, false) { openKind(k) } }
        }
        strip.done(if (strip.visibility == VISIBLE) 0L else 500L + 400L * i)
    }
    /** the front card changed: its faces fade in, the others go */
    private fun showFaces(k: LiveKind) {
        strips.forEachIndexed { i, v ->
            v.animate().cancel()
            if (i == k.ordinal) {
                v.hurry()
                if (v.visibility != VISIBLE) { v.alpha = 0f; v.translationX = m.px(24f); v.visibility = VISIBLE }
                if (Lite.reducedMotion) { v.alpha = 1f; v.translationX = 0f } else v.animate().alpha(1f).translationX(0f).setDuration(260L).start()
            } else if (v.visibility == VISIBLE) {
                if (Lite.reducedMotion) v.visibility = INVISIBLE else v.animate().alpha(0f).setDuration(140L).withEndAction { v.visibility = INVISIBLE }.start()
            }
        }
    }
    /** a card's button: the Live page with that kind's filter on */
    private fun openKind(k: LiveKind) {
        LiveHomePage.wanted = when (k) { LiveKind.TALK -> "live"; LiveKind.DANCE -> "dance"; LiveKind.SING -> "sing" }
        go("/live")
    }

    /** a place in the column: the Video Lounge boxes edge to edge; the game line ([inset]) as far in as everything else */
    private fun cardLp(i: Int, h: Float = CARD_H, inset: Boolean = false) = LayoutParams(-1, m.pi(h)).apply {
        if (i > 0) topMargin = m.pi(12f)
        if (inset) { leftMargin = m.pi(17f); rightMargin = m.pi(17f) }
    }

    /**
     * [home]: liveRoom "home"'s answer (rooms, can_host), or null when it could not be had (then the two lounges
     * show, each opening the live rooms).
     */
    fun set(home: JSONObject?) {
        loaded = true; lastHome = home
        fillAll()
    }

    // ═════════════════ the cards ═════════════════

    // owner, 16 Dec 2026: the old games are removed, so no lounge is a "GAME ROOM" (it opened Games) — every one is a LIVE ROOM
    @Suppress("UNUSED_PARAMETER") private fun isGame(r: JSONObject): Boolean = false

    /** a room that is live now */
    private fun roomCard(r: JSONObject): View {
        val ctx = context
        val host = r.optJSONObject("host") ?: JSONObject()
        val game = isGame(r)
        val card = shell(game)
        val col = LinearLayout(ctx).apply { orientation = VERTICAL }
        col.addView(topLine(game, true))
        col.addView(title(r.optString("name").ifBlank { "Audio Room" }), LayoutParams(-1, -2).apply { topMargin = m.pi(TITLE_GAP) })
        val sub = listOf(host.optString("name"), r.optString("language")).filter { it.isNotBlank() }.joinToString(" · ")
        col.addView(subLine(sub.ifEmpty { "Live now" }, game), LayoutParams(-1, -2).apply { topMargin = m.pi(2f) })
        col.addView(View(ctx), LayoutParams(-1, 0, 1f))
        val bottom = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        // the small round faces: the host and the people on the room's seats (their photos), the rest soft colours
        val faces = ArrayList<String>()
        host.optString("photo").takeIf { it.isNotBlank() }?.let { faces.add(it) }
        for (k in listOf("seats", "cohosts", "co_hosts", "speakers", "listeners")) {
            val a = r.optJSONArray(k) ?: continue
            for (j in 0 until a.length()) { val o = a.optJSONObject(j) ?: continue; (o.optString("photo").ifBlank { o.optJSONObject("user")?.optString("photo").orEmpty() }).takeIf { it.isNotBlank() }?.let { faces.add(it) } }
        }
        // (owner, 5 Dec 2026: only real faces — no plain colour circles; a person without a photo shows the default avatar)
        val shown = faces.distinct().take(4)
        bottom.addView(faceStack(shown, shown.size.coerceAtLeast(1), game), LayoutParams(-2, -2))
        // live social proof (owner, 5 Dec 2026): the room's real listener count from the server, never a made-up one
        val n = r.optLong("viewers")
        bottom.addView(proofPill(if (n > 0) "${Tf.inr(n)} listening" else "Live now", true), LayoutParams(-2, m.pi(24f)).apply { leftMargin = m.pi(8f) })
        bottom.addView(View(ctx), LayoutParams(0, 1, 1f))
        val open = { go("/live/${r.optString("id")}") }
        // owner, 8 Dec 2026 (his pick 7 "Corner tab"): Join is a white tab in the box's bottom-right corner; its old place
        // keeps its height so nothing else moves
        bottom.addView(View(ctx), LayoutParams(1, m.pi(42f)))
        col.addView(bottom, LayoutParams(-1, -2))
        card.addView(col, FrameLayout.LayoutParams(-1, -1))
        card.addView(cornerTab(open), cornerLp())
        card.contentDescription = "${r.optString("name")}, ${host.optString("name")} is live, ${r.optLong("viewers")} listening. Join"
        card.setOnClickListener { open() }
        Ui.noPress(card)   // owner, 7 Dec 2026: no smooth press motion on the lounge boxes
        return card
    }

    /**
     * The moving row of live faces: by itself it slides slowly to the left, round and round (the row is laid out three
     * times and the middle one is kept in view, so it never ends either way); a finger stops it and can push it either
     * way, and it starts moving again a moment after the finger lets go. Few faces (they all fit) stand still.
     */
    private class Item(val pic: String, val name: String?, val live: Boolean, val tap: () -> Unit)

    private inner class LiveStrip(ctx: Context) : android.widget.HorizontalScrollView(ctx) {
        private val line = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; clipChildren = false }
        private val items = ArrayList<Item>()
        private var setW = 0
        private var copies = 1
        private var held = false
        private var resumeAt = 0L
        private var lastFrame = 0L
        private var carry = 0f
        private val speed = m.px(26f)   // dp a second
        init {
            isHorizontalScrollBarEnabled = false
            overScrollMode = OVER_SCROLL_NEVER
            clipToPadding = false
            // no padding: the faces run right out to the box's edges (a padded edge cut them off short of the edge)
            addView(line, LayoutParams(-2, -1))
        }
        fun add(pic: String, name: String?, live: Boolean, tap: () -> Unit) { items.add(Item(pic, name, live, tap)) }
        fun clear() { removeCallbacks(grow); removeCallbacks(frame); items.clear(); setW = 0 }
        /**
         * The faces of [items] are made a few at a time (owner, 22 Dec 2026: "नीचे के लाइव्स भी हैंग ना हो"): the row in view gets the
         * faces that fit the screen at once, the rest two a frame; a row not in view ([later] ms) waits its turn.
         */
        fun done(later: Long = 0L) {
            removeCallbacks(grow); line.removeAllViews(); copies = 1
            if (later <= 0L) { repeat(minOf(items.size, 6)) { addNext() }; postOnAnimation(grow) } else postDelayed(grow, later)
        }
        /** this row is coming into view: make its faces now if they are still waiting */
        fun hurry() { if (line.childCount < minOf(items.size, 6)) { removeCallbacks(grow); while (line.childCount < minOf(items.size, 6)) addNext(); postOnAnimation(grow) } }
        private fun addNext() { line.addView(chip(items[line.childCount % items.size]), LinearLayout.LayoutParams(m.pi(CHIP_W), -1)) }
        override fun hasOverlappingRendering() = false   // (its fade needs no extra layer)
        override fun draw(c: android.graphics.Canvas) {
            if (!Perf.on) { super.draw(c); return }
            val t0 = System.nanoTime(); super.draw(c); Perf.drew("LiveStrip (faces row)", System.nanoTime() - t0)
        }
        /** enough faces to overflow: two copies of the row, one after the other (it goes round); else one, standing still */
        private fun wantCopies() = if (width > 0 && !Lite.reducedMotion && items.size * m.pi(CHIP_W) > width) 2 else 1
        private val grow = object : Runnable {
            override fun run() {
                if (items.isEmpty()) return
                copies = wantCopies()
                val want = items.size * copies
                var k = 0
                while (line.childCount < want && k < 2) { addNext(); k++ }
                if (line.childCount < want) { postOnAnimation(this); return }
                setW = if (copies == 2) items.size * m.pi(CHIP_W) else 0
                if (setW > 0) tick()
            }
        }
        private fun chip(it: Item): View {
            val ctx = context
            if (it.live) return LiveFace(ctx, it).apply {
                contentDescription = "${it.name} is live"
                setOnClickListener { _ -> it.tap() }
                Ui.pressShort(this)
            }
            val box = LinearLayout(ctx).apply { orientation = VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; clipChildren = false }
            val ph = FrameLayout(ctx).apply { clipChildren = false }
            // Use the same transparent portrait and pastel silhouette as Home's Online cards.
            val art = TK.homePortrait(ctx, MemberPortraits.artwork(it.pic))
            val pic: View = if (art != null) ImageView(ctx).apply {
                scaleType = ImageView.ScaleType.FIT_CENTER
                setImageBitmap(art)
            } else FrameLayout(ctx).apply {
                // Keep a real host's photo; a soft-corner tile replaces its old circular crop.
                background = GradientDrawable().apply {
                    setColor("#EDE4FF".toColorInt())
                    cornerRadius = m.px(13f)
                }
                clipToOutline = true
                addView(PImg(ctx, round = false).apply {
                    shimmer = true; empty = "avatar"; set(listOf(it.pic))
                }, FrameLayout.LayoutParams(-1, -1))
            }
            pic.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            val boxPx = m.pi(PHOTO)
            ph.addView(pic, FrameLayout.LayoutParams(boxPx, boxPx, Gravity.CENTER_HORIZONTAL))
            box.addView(ph, LinearLayout.LayoutParams(-1, m.pi(PHOTO)).apply { topMargin = m.pi(4f) })
            box.contentDescription = "Live rooms"
            box.setOnClickListener { _ -> it.tap() }
            Ui.pressShort(box)
            return box
        }
        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            super.onSizeChanged(w, h, ow, oh)
            post { arrange() }
        }
        private fun arrange() {
            if (items.isEmpty() || width == 0 || copies == wantCopies() && line.childCount == items.size * copies) return
            if (wantCopies() == 1 && line.childCount > items.size) { line.removeViews(items.size, line.childCount - items.size); copies = 1; setW = 0; scrollTo(0, 0); return }
            removeCallbacks(grow)
            if (line.childCount > 0) postOnAnimation(grow) else postDelayed(grow, 300L)
        }
        private val frame = object : Runnable {
            override fun run() {
                if (!isAttachedToWindow || setW == 0) return
                val now = android.os.SystemClock.uptimeMillis()
                val dt = if (lastFrame == 0L) 16L else (now - lastFrame).coerceAtMost(48L)
                lastFrame = now
                // (9 Dec 2026: holds still while Home scrolls — ScrollCalm)
                if (!held && now >= resumeAt && isShown && !ScrollCalm.busy && !SpeedCheck.still && !Heat.rest) {
                    carry += speed * dt / 1000f
                    val step = carry.toInt()
                    // (10 Dec 2026: moves on the app's beat, together with everything else — Tempo)
                    if (step > 0 && FrameGate.on(this@LiveStrip)) { carry -= step; movedAt = now; scrollBy(step, 0) }
                }
                wrap()
                // (9 Dec 2026: out of sight — another page, or scrolled away — it only looks again 5 times a second)
                // (10 Dec 2026, evening: the screen froze after Recents — with the app away it still asked for every frame)
                if (isShown && windowVisibility == VISIBLE && !Heat.rest && getGlobalVisibleRect(seenRect)) postOnAnimation(this) else { lastFrame = 0L; postDelayed(this, 200L) }
            }
        }
        private val seenRect = android.graphics.Rect()
        private var movedAt = 0L
        private fun tick() { removeCallbacks(frame); lastFrame = 0L; postOnAnimation(frame) }
        /** past the first copy it jumps back by one (the same faces, so no one sees it); pushed to the very start, forward by one */
        private fun wrap() {
            if (setW == 0) return
            if (scrollX > setW) scrollTo(scrollX - setW, 0)
            else if (scrollX <= 0) scrollTo(scrollX + setW, 0)
        }
        override fun onScrollChanged(l: Int, t: Int, ol: Int, ot: Int) { super.onScrollChanged(l, t, ol, ot); if (held) wrap() }
        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> { held = true; deck.rest() }
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> { held = false; deck.rest(); resumeAt = android.os.SystemClock.uptimeMillis() + 1800L }
            }
            return super.onTouchEvent(e)
        }
        override fun onInterceptTouchEvent(e: android.view.MotionEvent): Boolean {
            if (e.actionMasked == android.view.MotionEvent.ACTION_DOWN) { held = true; deck.rest() }
            if (e.actionMasked == android.view.MotionEvent.ACTION_UP || e.actionMasked == android.view.MotionEvent.ACTION_CANCEL) { held = false; deck.rest(); resumeAt = android.os.SystemClock.uptimeMillis() + 1800L }
            return super.onInterceptTouchEvent(e)
        }
        override fun onAttachedToWindow() { super.onAttachedToWindow(); if (setW > 0) tick() }
        override fun onDetachedFromWindow() { removeCallbacks(frame); super.onDetachedFromWindow() }
    }

    /**
     * One live face: photo in a thin red ring, LIVE tag, name — drawn by ONE view (it was ten views a face, 22 Dec 2026).
     * Inside it only the photo (it loads by itself) and the tag's white dot (it blinks on the one clock of all dots).
     */
    private inner class LiveFace(ctx: Context, private val it: Item) : FrameLayout(ctx) {
        private val art = TK.homePortrait(ctx, MemberPortraits.artwork(it.pic))
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val nameP = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = Ui.bold; textSize = m.px(12.5f); color = "#1E1B4B".toColorInt() }
        private val tagP = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = Ui.bold; textSize = m.px(8.5f); color = Color.WHITE; letterSpacing = .08f }
        private val artP = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private var shown: CharSequence = ""
        private val tagW = tagP.measureText("LIVE")
        private val red = "#FF3B30".toColorInt()
        private val dot = View(ctx).apply { background = CssBox(Color.WHITE, 999f); importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        init {
            setWillNotDraw(false)
            if (art == null) addView(PImg(ctx, round = true).apply { shimmer = true; empty = "avatar"; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO; set(listOf(it.pic)) },
                LayoutParams(m.pi(PHOTO - 10f), m.pi(PHOTO - 10f), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = m.pi(TOP + 5f) })
            addView(dot, LayoutParams(m.pi(5f), m.pi(5f), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = m.pi(TAG_Y - 2.5f) })
            dot.translationX = -(tagW + m.px(3.5f)) / 2f
            if (!Lite.reducedMotion) blink(dot)
        }
        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            super.onSizeChanged(w, h, ow, oh)
            shown = TextUtils.ellipsize(it.name ?: "", nameP, w - m.px(4f), TextUtils.TruncateAt.END)
            val a = art ?: return
            // the bundled friend: filling the circle, cut round by the brush (no clipping)
            val d = m.px(PHOTO - 10f); val k = maxOf(d / a.width, d / a.height)
            artP.shader = android.graphics.BitmapShader(a, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP).apply {
                setLocalMatrix(android.graphics.Matrix().apply { setScale(k, k); postTranslate((w - a.width * k) / 2f, m.px(TOP + 5f) + (d - a.height * k) / 2f) })
            }
        }
        override fun onDraw(c: Canvas) {
            val cx = width / 2f; val cy = m.px(TOP + PHOTO / 2f)
            p.style = Paint.Style.STROKE; p.strokeWidth = m.px(2.5f); p.color = red
            c.drawCircle(cx, cy, m.px(PHOTO / 2f - 1.25f), p)
            p.style = Paint.Style.FILL
            if (art != null) {
                val r = m.px(PHOTO / 2f - 5f)
                p.color = "#EDE6FF".toColorInt(); c.drawCircle(cx, cy, r, p)
                c.drawCircle(cx, cy, r, artP)
            }
            c.drawText(shown, 0, shown.length, cx - nameP.measureText(shown, 0, shown.length) / 2f, m.px(TOP + PHOTO + 20f), nameP)
        }
        override fun drawChild(c: Canvas, child: View, time: Long): Boolean {
            // the tag stands over the photo and under its dot
            if (child === dot) {
                val hw = (tagW + m.px(5f + 3.5f + 13f)) / 2f; val cx = width / 2f; val y = m.px(TAG_Y); val hh = m.px(6.5f); val e = m.px(1.5f)
                p.color = Color.WHITE; c.drawRoundRect(cx - hw - e, y - hh - e, cx + hw + e, y + hh + e, hh + e, hh + e, p)
                p.color = red; c.drawRoundRect(cx - hw, y - hh, cx + hw, y + hh, hh, hh, p)
                c.drawText("LIVE", cx - tagW / 2f + m.px(4.5f), y + m.px(3.05f), tagP)
            }
            return super.drawChild(c, child, time)
        }
    }

    /**
     * Soft VIBGYOR lights in the Live box's glow (owner, 8 Dec 2026 20:03): three blurred lights that slowly walk through
     * violet · indigo · blue · green · yellow · orange · red and grow and shrink with the voice wave; faint, so the
     * Aurora colours stay the box's own.
     */
    private inner class RainbowLights(ctx: Context) : LoopView(ctx, 1600) {
        private val cols = intArrayOf("#8B5CF6".toColorInt(), "#4F46E5".toColorInt(), "#38BDF8".toColorInt(),
            "#34D399".toColorInt(), "#FDE047".toColorInt(), "#FB923C".toColorInt(), "#F43F5E".toColorInt())
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        private val dot: android.graphics.Bitmap by lazy {
            val n = 128
            val b = createBitmap(n, n, android.graphics.Bitmap.Config.ALPHA_8)
            val c = Canvas(b)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = android.graphics.RadialGradient(n / 2f, n / 2f, n / 2f, intArrayOf(Color.WHITE, Color.argb(110, 255, 255, 255), Color.TRANSPARENT), floatArrayOf(0f, .45f, 1f), android.graphics.Shader.TileMode.CLAMP)
            }
            c.drawCircle(n / 2f, n / 2f, n / 2f, p)
            b
        }
        private val dst = RectF()
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        private fun hue(k: Float): Int {
            val x = ((k % 1f) + 1f) % 1f * cols.size
            val i = x.toInt() % cols.size
            val f = x - x.toInt()
            val p = cols[i]; val q = cols[(i + 1) % cols.size]
            return Color.rgb((Color.red(p) + (Color.red(q) - Color.red(p)) * f).toInt(), (Color.green(p) + (Color.green(q) - Color.green(p)) * f).toInt(), (Color.blue(p) + (Color.blue(q) - Color.blue(p)) * f).toInt())
        }
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            val still = Lite.reducedMotion
            val walk = if (still) 0f else (android.os.SystemClock.uptimeMillis() % 14000L) / 14000f
            // the voice wave's beat (the bars run twice a loop): grow and shrink with it
            val beat = if (still) .5f else .5f + .5f * sin(t * 2.0 * 2.0 * Math.PI).toFloat()
            val spots = floatArrayOf(
                .84f, .16f, .34f, 0f,     // behind the voice wave, top right
                .46f, .55f, .30f, .33f,   // the middle
                .10f, .90f, .32f, .66f)   // bottom left
            for (k in 0 until 3) {
                val cx = spots[k * 4] * w; val cy = spots[k * 4 + 1] * h
                val r = spots[k * 4 + 2] * w * (.86f + .22f * beat)
                paint.color = hue(walk + spots[k * 4 + 3])
                paint.alpha = (78 + 42 * beat).toInt()
                dst.set(cx - r, cy - r * .8f, cx + r, cy + r * .8f)
                c.drawBitmap(dot, null, dst, paint)
            }
        }
    }

    /** one of the two lounges of the preview, when few rooms are live */
    private fun lounge(game: Boolean, canHost: Boolean): View {
        val ctx = context
        val card = shell(game)
        val col = LinearLayout(ctx).apply { orientation = VERTICAL }
        col.addView(topLine(game, false))
        // owner, 5 Dec 2026: the game room shows the app's two games by name (not Truth & Dare)
        val name = if (game) "Heart Chase & Mood Changer" else "Late Night Talks"
        col.addView(title(name).apply { if (game) (this as android.widget.TextView).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, m.px(17f)) } },
            LayoutParams(-1, -2).apply { topMargin = m.pi(TITLE_GAP) })
        col.addView(subLine(if (game) "Play together with someone online" else "Slow, easy talks for night owls", game), LayoutParams(-1, -2).apply { topMargin = m.pi(2f) })
        col.addView(View(ctx), LayoutParams(-1, 0, 1f))
        val bottom = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        // the two lounges show different faces (talk: the first four, game: the next three)
        val mine = if (game) faces.drop(4).take(3) else faces.take(4)
        bottom.addView(faceStack(mine.map { "asset:$it" }, mine.size.coerceAtLeast(1), game), LayoutParams(-2, -2))
        // no room is live here yet, so there is no listener number to show (no made-up count): the pill invites instead
        bottom.addView(proofPill("Open now", false), LayoutParams(-2, m.pi(24f)).apply { leftMargin = m.pi(8f) })
        bottom.addView(View(ctx), LayoutParams(0, 1, 1f))
        // owner, 6 Dec 2026: the game box opens the Games page (not a live room) and its button reads "Play" — white words
        // on a neon-red pill whose glow stays inside the pill (nothing spills out of it)
        // owner, 7 Dec 2026: Join opens the Live page with every live on it (never Go Live)
        val open = if (game) ({ go("/games") }) else ({ go("/live") })
        // (the Play pill has its own fixed width: its drawn light must not stretch it across the card)
        bottom.addView(if (game) playButton(open) else View(ctx), LayoutParams(if (game) m.pi(76f) else 1, m.pi(if (game) 32f else 42f)))
        col.addView(bottom, LayoutParams(-1, -2))
        card.addView(col, FrameLayout.LayoutParams(-1, -1))
        if (!game) card.addView(cornerTab(open), cornerLp())
        card.contentDescription = "$name. ${if (game) "Play" else "Join"}"
        card.setOnClickListener { open() }
        Ui.noPress(card)   // owner, 7 Dec 2026: no smooth press motion on the lounge boxes
        return card
    }

    /**
     * The game line (owner, 8 Dec 2026, from his own drawing: game → wire → faces → wire → PLAY): no box and no border —
     * only the things themselves, in the Aurora Glass colours. A glossy violet game pad that sways while its two buttons
     * light up in turn (someone is playing), a glowing wire to five faces (a green "online" light blinking by the first),
     * another wire to a square PLAY with a red live light blinking at its corner. A light runs down the wires: pad → the
     * faces (each one lights up as it passes) → PLAY. No game name. The whole line opens the Games page.
     */
    private fun gameLine(): View {
        val photos = (faces.drop(4) + faces.take(4)).take(5).map { "asset:$it" }
        val v = GameLine(context, photos)
        v.contentDescription = "Games: play with someone now. Play"
        v.setOnClickListener { android.util.Log.i("TFDBG", "lounge game line tapped: opening /games"); go("/games") }
        // owner, 8 Dec 2026: a tap on the line presses PLAY in (only PLAY moves; the line itself stays still)
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> v.pressPlay(true)
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> v.pressPlay(false)
            }
            false
        }
        Ui.noPress(v)   // owner, 7 Dec 2026: no smooth press motion on the lounge boxes
        return v
    }

    /** the game line: the drawn parts underneath, the five faces (photos) laid on top at their places */
    private inner class GameLine(ctx: Context, photos: List<String>) : FrameLayout(ctx) {
        private val art = GameArt(ctx, photos.size)
        fun pressPlay(down: Boolean) = art.press(down)
        private val heads = photos.map { p ->
            PImg(ctx, round = true).apply { shimmer = true; empty = "avatar"; set(listOf(p)); importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        }
        init {
            clipChildren = false; clipToPadding = false
            addView(art, LayoutParams(-1, -1))
            heads.forEach { addView(it, LayoutParams(m.pi(FACE), m.pi(FACE))) }
        }
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val w = r - l; val h = b - t
            art.layout(0, 0, w, h)
            art.geo(w, h)
            heads.forEachIndexed { i, v ->
                val x = art.faceLeft(i).toInt(); val y = art.faceTop().toInt()
                v.layout(x, y, x + v.measuredWidth, y + v.measuredHeight)
            }
        }
    }

    /**
     * The drawn parts of the game line. One 2.6 s round: the light runs along the first wire (0 – 36 %), the faces light
     * up one after another (38 – 60 %), the light runs along the second wire into PLAY (64 – 100 %). The pad sways every
     * 1.3 s and presses its buttons in turn; the two small lights blink every 1.3 s, the red one sending out a ring.
     * With "Remove animations" everything stands still.
     */
    private inner class GameArt(ctx: Context, private val count: Int) : LoopView(ctx, 2600) {
        /** how far PLAY is pressed in (1 = not pressed); set by the line's touch */
        var pressK = 1f
            set(v) { field = v; invalidate() }
        private var pressAnim: android.animation.ValueAnimator? = null
        /** finger down: PLAY sinks to .94 quickly; finger up: it comes straight back (owner, 8 Dec 2026: short, no bounce) */
        fun press(down: Boolean) {
            pressAnim?.cancel()
            pressAnim = android.animation.ValueAnimator.ofFloat(pressK, if (down) .94f else 1f).apply {
                duration = if (down) 70L else 120L
                interpolator = android.view.animation.DecelerateInterpolator()   // (owner: less smooth — no bounce)
                addUpdateListener { pressK = it.animatedValue as Float }
                start()
            }
        }
        private var u = 1f; private var cy = 0f
        private var padCx = 0f; private var padS = 1f
        private var fx0 = 0f; private var fstep = 0f; private var fsize = 0f
        private val play = RectF()
        private val wire1 = android.graphics.Path(); private val wire2 = android.graphics.Path()
        private val pm1 = android.graphics.PathMeasure(); private val pm2 = android.graphics.PathMeasure()
        private val wireCore1 = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        private val wireGlow1 = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; alpha = 60 }
        private val wireCore2 = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        private val wireGlow2 = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; alpha = 60 }
        private val node = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        private val nodeEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = "#A855F7".toColorInt() }
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private var rings: Array<android.graphics.Shader?> = arrayOfNulls(count)
        private val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = "#B8F4FF".toColorInt() }
        private val pulseGlow = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pulseCore = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        private val padBody = Svg.of(PAD_BODY)
        private val padFill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val padSheen = Paint(Paint.ANTI_ALIAS_FLAG)
        private val padTint = Paint().apply { xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_IN) }
        private val padGloss = Paint().apply { xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_ATOP) }
        private val cross = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.WHITE; strokeCap = Paint.Cap.ROUND }
        private val button = Paint(Paint.ANTI_ALIAS_FLAG)
        private val part = Paint(Paint.ANTI_ALIAS_FLAG)
        private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = .18f }
        private val glowDot = Paint(Paint.ANTI_ALIAS_FLAG)
        private val playFill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val playSheen = Paint(Paint.ANTI_ALIAS_FLAG)
        private val playRim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.argb(110, 255, 255, 255) }
        private val playWord = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textAlign = Paint.Align.CENTER }
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
        private val dotRing = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        private var glowPic: android.graphics.Bitmap? = null
        private var padGlowPic: android.graphics.Bitmap? = null
        private val padGlow = Paint(Paint.FILTER_BITMAP_FLAG)
        private val hsv = floatArrayOf(0f, .9f, 1f)
        private val glowDraw = Paint(Paint.FILTER_BITMAP_FLAG)
        private val pos = FloatArray(2)
        private val tan = FloatArray(2)
        // the electricity: each wire sampled at N points (place and the way across it), a zigzag drawn through them
        private val w1x = FloatArray(N); private val w1y = FloatArray(N); private val w1nx = FloatArray(N); private val w1ny = FloatArray(N)
        private val w2x = FloatArray(N); private val w2y = FloatArray(N); private val w2nx = FloatArray(N); private val w2ny = FloatArray(N)
        private val bolt = android.graphics.Path()
        private val boltCore = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.WHITE; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
        private val boltGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = "#67E8F9".toColorInt(); strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
        private val boltHaze = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = "#A855F7".toColorInt(); strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND }
        private val spark = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.WHITE; strokeCap = Paint.Cap.ROUND }
        private val reflect = Paint(Paint.ANTI_ALIAS_FLAG)
        private val reflectCols = intArrayOf(Color.argb(0, 255, 255, 255), Color.argb(225, 255, 255, 255), Color.argb(0, 255, 255, 255))
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO; isClickable = false }

        /** a fixed "random" number 0..1 for (a, b): the same every time, so the crackle needs no random maker each frame */
        private fun noise(a: Int, b: Int): Float {
            var h = a * 374761393 + b * 668265263
            h = (h xor (h ushr 13)) * 1274126177
            return ((h xor (h ushr 16)) and 0xFFFF) / 65535f
        }

        private fun sample(pm: android.graphics.PathMeasure, xs: FloatArray, ys: FloatArray, nxs: FloatArray, nys: FloatArray) {
            for (k in 0 until N) {
                pm.getPosTan(pm.length * k / (N - 1), pos, tan)
                xs[k] = pos[0]; ys[k] = pos[1]; nxs[k] = -tan[1]; nys[k] = tan[0]
            }
        }

        /**
         * The electric current on a wire, from its start up to [head] (0..1): a zigzag that changes 18 times a second
         * (white core, cyan glow, violet haze); with [withHead] a bright spark at its front throwing off three little sparks.
         */
        private fun current(c: Canvas, wi: Int, xs: FloatArray, ys: FloatArray, nxs: FloatArray, nys: FloatArray, pm: android.graphics.PathMeasure, head: Float, alpha: Float, tick: Int, withHead: Boolean) {
            if (alpha <= 0f || head <= 0f) return
            bolt.reset()
            bolt.moveTo(xs[0], ys[0])
            val last = (head * (N - 1)).toInt()
            for (k in 1..minOf(last, N - 1)) {
                val j = if (k == N - 1) 0f else (noise(tick, k + wi * 31) - .5f) * 2f * 3.4f * u
                bolt.lineTo(xs[k] + nxs[k] * j, ys[k] + nys[k] * j)
            }
            if (!pm.getPosTan(pm.length * head, pos, null)) return
            bolt.lineTo(pos[0], pos[1])
            boltHaze.alpha = (70 * alpha).toInt(); c.drawPath(bolt, boltHaze)
            boltGlow.alpha = (190 * alpha).toInt(); c.drawPath(bolt, boltGlow)
            boltCore.alpha = (255 * alpha).toInt(); c.drawPath(bolt, boltCore)
            if (!withHead) return
            c.withSave { c.translate(pos[0], pos[1])
            pulseGlow.alpha = (255 * alpha).toInt(); c.drawCircle(0f, 0f, 8f * u, pulseGlow)
            pulseCore.alpha = (255 * alpha).toInt(); c.drawCircle(0f, 0f, 2.4f * u, pulseCore)
            spark.alpha = (230 * alpha).toInt()
            for (sp in 0 until 3) {
                val ang = noise(tick, 100 + sp + wi * 7) * 6.2832f
                val len = (2.5f + 3f * noise(tick, 200 + sp + wi * 7)) * u
                val r0 = 3.4f * u
                val ca = kotlin.math.cos(ang); val sa = kotlin.math.sin(ang)
                c.drawLine(ca * r0, sa * r0, ca * (r0 + len), sa * (r0 + len), spark)
            }
            }
        }

        fun faceLeft(i: Int) = fx0 + i * fstep
        fun faceTop() = cy - fsize / 2f

        fun geo(w: Int, h: Int) {
            if (w <= 0 || h <= 0) return
            u = m.px(1f); cy = h / 2f
            // owner, 8 Dec 2026: the controller bigger (it looked small in the line): 72 dp across (was 56)
            padS = 72f * u / 20f              // the pad's body is 20 of its 24 units wide: 72 dp across
            padCx = 38f * u
            val padRight = padCx + 36f * u + 2f * u
            val pw = 84f * u; val ph = 40f * u
            play.set(w - pw - 3f * u, cy - ph / 2f, w - 3f * u, cy + ph / 2f)
            fsize = FACE * u; fstep = (FACE - 9f) * u
            val facesW = fsize + (count - 1) * fstep
            val free = play.left - padRight - facesW
            fx0 = padRight + free / 2f
            // the wires: a gentle S between the parts
            fun wave(p: android.graphics.Path, x1: Float, x2: Float) {
                val d = x2 - x1
                p.reset(); p.moveTo(x1, cy); p.cubicTo(x1 + d * .35f, cy - 8f * u, x1 + d * .65f, cy + 8f * u, x2, cy)
            }
            val a1 = padRight + 4f * u; val b1 = fx0 - 4f * u
            val a2 = fx0 + facesW + 4f * u; val b2 = play.left - 5f * u
            wave(wire1, a1, b1); wave(wire2, a2, b2)
            pm1.setPath(wire1, false); pm2.setPath(wire2, false)
            sample(pm1, w1x, w1y, w1nx, w1ny); sample(pm2, w2x, w2y, w2nx, w2ny)
            boltCore.strokeWidth = 1.4f * u; boltGlow.strokeWidth = 3.6f * u; boltHaze.strokeWidth = 7f * u; spark.strokeWidth = 1.1f * u
            val cyan = "#22D3EE".toColorInt(); val violet = "#A855F7".toColorInt(); val pink = "#F472B6".toColorInt()
            val g1 = android.graphics.LinearGradient(a1, 0f, b1, 0f, cyan, violet, android.graphics.Shader.TileMode.CLAMP)
            val g2 = android.graphics.LinearGradient(a2, 0f, b2, 0f, violet, pink, android.graphics.Shader.TileMode.CLAMP)
            wireCore1.shader = g1; wireGlow1.shader = g1; wireCore2.shader = g2; wireGlow2.shader = g2
            wireCore1.strokeWidth = 2.2f * u; wireCore2.strokeWidth = 2.2f * u
            wireGlow1.strokeWidth = 6.5f * u; wireGlow2.strokeWidth = 6.5f * u
            nodeEdge.strokeWidth = 1.6f * u
            ring.strokeWidth = 2.4f * u; halo.strokeWidth = 3f * u
            rings = Array(count) { i ->
                val l = faceLeft(i); val t = faceTop()
                android.graphics.LinearGradient(l, t, l + fsize, t + fsize, intArrayOf(cyan, violet, pink), null, android.graphics.Shader.TileMode.CLAMP)
            }
            pulseGlow.shader = android.graphics.RadialGradient(0f, 0f, 8f * u, intArrayOf(Color.argb(230, 255, 255, 255), Color.argb(150, 120, 230, 255), Color.argb(0, 120, 230, 255)), floatArrayOf(0f, .35f, 1f), android.graphics.Shader.TileMode.CLAMP)
            // the pad: violet → magenta, a glass light over its top half
            // owner, 8 Dec 2026 (from his controller picture): a black body — dark graphite at the top to near-black below
            padFill.shader = android.graphics.LinearGradient(0f, 7f, 0f, 17f, "#3B3B47".toColorInt(), "#0B0B10".toColorInt(), android.graphics.Shader.TileMode.CLAMP)
            padSheen.shader = android.graphics.LinearGradient(0f, 7f, 0f, 12f, Color.argb(95, 220, 230, 255), Color.argb(0, 220, 230, 255), android.graphics.Shader.TileMode.CLAMP)
            padTint.shader = padFill.shader; padGloss.shader = padSheen.shader
            cross.strokeWidth = 1.7f
            // PLAY: the game card's Aurora run (deep pink → pink → orange), a glass light over its top half
            playFill.shader = android.graphics.LinearGradient(play.left, play.top, play.right, play.bottom, intArrayOf("#E11D74".toColorInt(), "#FF3CA4".toColorInt(), "#FB923C".toColorInt()), null, android.graphics.Shader.TileMode.CLAMP)
            playSheen.shader = android.graphics.LinearGradient(0f, play.top, 0f, play.centerY(), Color.argb(95, 255, 255, 255), Color.argb(0, 255, 255, 255), android.graphics.Shader.TileMode.CLAMP)
            playRim.strokeWidth = 1f * u
            playWord.typeface = Ui.black; playWord.textSize = 15f * u; playWord.letterSpacing = .1f
            dotRing.strokeWidth = 1.4f * u
            makeGlow(w, h)
        }

        private var padPic: android.graphics.Bitmap? = null
        private val padDst = RectF(1.5f, 6f, 22.5f, 18f)
        private val padPicPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        /** the pad's body, tinted and glossed, as one picture (twice the size it shows, so it stays sharp as it sways) */
        private fun makePad() {
            padPic?.recycle(); padPic = null
            val k = padS * 2f
            val bw = Math.ceil((padDst.width() * k).toDouble()).toInt(); val bh = Math.ceil((padDst.height() * k).toDouble()).toInt()
            if (bw <= 0 || bh <= 0 || bw > 2000 || bh > 2000) return
            try {
                val bmp = createBitmap(bw, bh, android.graphics.Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                c.scale(k, k); c.translate(-padDst.left, -padDst.top)
                padBody.draw(c, 0f, 0f, 24f, 24f, Color.WHITE)
                c.drawRect(0f, 6f, 24f, 18f, padTint)
                c.drawRect(0f, 6f, 24f, 18f, padGloss)
                padPic = bmp
            } catch (e: Throwable) { padPic = null }
        }

        /** the soft coloured light under the pad (violet) and under PLAY (pink), blurred once */
        private fun makeGlow(w: Int, h: Int) {
            makePad()
            glowPic?.recycle(); glowPic = null
            val bmp = createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { maskFilter = android.graphics.BlurMaskFilter(8f * u, android.graphics.BlurMaskFilter.Blur.NORMAL) }
            p.color = Color.argb(120, 255, 60, 164)
            c.drawRoundRect(RectF(play.left + 6f * u, play.top + 8f * u, play.right - 6f * u, play.bottom + 5f * u), 11f * u, 11f * u, p)
            glowPic = bmp
            // the controller's light (owner, 8 Dec 2026: RGB, under it only): its shape kept as a mask, coloured as it is drawn
            padGlowPic?.recycle(); padGlowPic = null
            val mask = createBitmap(w, h, android.graphics.Bitmap.Config.ALPHA_8)
            val mp = Paint(Paint.ANTI_ALIAS_FLAG).apply { maskFilter = android.graphics.BlurMaskFilter(9f * u, android.graphics.BlurMaskFilter.Blur.NORMAL); color = Color.WHITE }
            Canvas(mask).drawRoundRect(RectF(padCx - 32f * u, cy - 8f * u, padCx + 32f * u, cy + 24f * u), 18f * u, 18f * u, mp)
            padGlowPic = mask
        }

        private fun ez(x: Float) = .5f - .5f * kotlin.math.cos(Math.PI * x.coerceIn(0f, 1f)).toFloat()
        private fun blendRgb(a: Int, b: Int, f: Float) = Color.rgb(
            (Color.red(a) + (Color.red(b) - Color.red(a)) * f).toInt(),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * f).toInt(),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f).toInt())

        private val reflection = app.truefind.android.GradientBrush(android.graphics.LinearGradient(0f, 0f, 1f, 0f, reflectCols, null, android.graphics.Shader.TileMode.CLAMP))
        override fun onDraw(c: Canvas) {
            if (width == 0) return
            val still = Lite.reducedMotion
            val tt = if (still) .5f else t
            glowPic?.let { c.drawBitmap(it, 0f, 0f, glowDraw) }
            // the controller's RGB light (owner, 8 Dec 2026): under it only, its colour sliding round red → yellow → green →
            // blue → violet → red once a round, and breathing on and off softly (it never goes fully dark)
            padGlowPic?.let {
                if (still) { padGlow.color = Color.argb(150, 168, 85, 247) }
                else {
                    // owner, 8 Dec 2026: each time the controller goes up and down the light takes the next colour —
                    // red, yellow, green, blue — sliding smoothly into it as the controller comes down, brightest when it
                    // is down and dimmer when it is up (one colour per bob, four bobs a round)
                    val b = tt * 4f
                    val k = b.toInt() % 4
                    val f = b - b.toInt()
                    val mix = ez(((f - .55f) / .45f).coerceIn(0f, 1f))
                    padGlow.color = blendRgb(RGB_LIGHT[k], RGB_LIGHT[(k + 1) % 4], mix)
                    val up = .5f + .5f * kotlin.math.sin(2.0 * Math.PI * tt * 4).toFloat()   // the same rise as the controller's
                    padGlow.alpha = (120 + 120 * (1f - up)).toInt()
                }
                c.drawBitmap(it, 0f, 0f, padGlow)
            }
            // the wires and their small end knobs
            c.drawPath(wire1, wireGlow1); c.drawPath(wire1, wireCore1)
            c.drawPath(wire2, wireGlow2); c.drawPath(wire2, wireCore2)
            for ((pm, k) in listOf(pm1 to 0f, pm1 to 1f, pm2 to 0f, pm2 to 1f)) {
                if (pm.getPosTan(pm.length * k, pos, null)) { c.drawCircle(pos[0], pos[1], 3f * u, node); c.drawCircle(pos[0], pos[1], 3f * u, nodeEdge) }
            }
            // the faces' rings (the photos lie on top) and their light as the run passes
            for (i in 0 until count) {
                val cx = faceLeft(i) + fsize / 2f
                ring.shader = rings[i]
                c.drawCircle(cx, cy, fsize / 2f + 1.6f * u, ring)
                if (!still) {
                    val d = kotlin.math.abs(tt - (.36f + i * .05f)) / .08f
                    if (d < 1f) { halo.alpha = (230 * (1f - d)).toInt(); c.drawCircle(cx, cy, fsize / 2f + 3.6f * u, halo) }
                }
            }
            // the electricity (owner, 8 Dec 2026): it runs from the pad along the first wire (0 – 32 % of the round) and dies
            // away; the faces light up one by one; then it runs along the second wire into PLAY (58 – 86 %) and dies away
            if (!still) {
                val tick = (tt * 2.6f * 18f).toInt()
                if (tt < .32f) current(c, 1, w1x, w1y, w1nx, w1ny, pm1, ez(tt / .32f), 1f, tick, true)
                else if (tt < .42f) current(c, 1, w1x, w1y, w1nx, w1ny, pm1, 1f, 1f - (tt - .32f) / .10f, tick, false)
                if (tt >= .58f && tt < .86f) current(c, 2, w2x, w2y, w2nx, w2ny, pm2, ez((tt - .58f) / .28f), 1f, tick, true)
                else if (tt >= .86f && tt < .96f) current(c, 2, w2x, w2y, w2nx, w2ny, pm2, 1f, 1f - (tt - .86f) / .10f, tick, false)
            }
            // the pad: sways and bobs, its two buttons pressed in turn
            val sway = if (still) 0f else kotlin.math.sin(2.0 * Math.PI * tt * 2).toFloat()
            val press = if (still) 0f else kotlin.math.sin(2.0 * Math.PI * tt * 4).toFloat()
            val lift = if (still) 0f else 1.5f * u * (.5f + .5f * press)
            c.save()
            c.translate(padCx, cy - lift)
            c.rotate(5f * sway)
            c.scale(padS, padS)
            c.translate(-12f, -12f)
            // (9 Dec 2026: the pad's body is one finished picture, made once — it used to be painted into a layer of its
            // own in every frame, the costliest thing on Home for the graphics chip)
            val pic = padPic
            if (pic != null) c.drawBitmap(pic, null, padDst, padPicPaint)
            else {
                val layer = c.saveLayer(1.5f, 6f, 22.5f, 18f, null)
                padBody.draw(c, 0f, 0f, 24f, 24f, Color.WHITE)
                c.drawRect(0f, 6f, 24f, 18f, padTint)
                c.drawRect(0f, 6f, 24f, 18f, padGloss)
                c.restoreToCount(layer)
            }
            // the controller's parts (owner, 8 Dec 2026, from his picture: a black pad with Xbox-coloured buttons): a small
            // touchpad, the D-pad on the left, two sticks, and the four face buttons — Y yellow, B red, A green, X blue —
            // pressed one after another (the pressed one lights up and sinks a little)
            part.color = "#15151B".toColorInt(); c.drawRoundRect(10.3f, 8.3f, 13.7f, 10.5f, .5f, .5f, part)
            edge.color = Color.argb(90, 200, 210, 230); c.drawRoundRect(10.3f, 8.3f, 13.7f, 10.5f, .5f, .5f, edge)
            part.color = "#4A4A57".toColorInt()
            c.drawRoundRect(5.15f, 10.95f, 8.45f, 12.05f, .3f, .3f, part); c.drawRoundRect(6.25f, 9.85f, 7.35f, 13.15f, .3f, .3f, part)
            for (sx in floatArrayOf(9.9f, 14.1f)) {
                part.color = "#101015".toColorInt(); c.drawCircle(sx, 13f, .95f, part)
                edge.color = Color.argb(120, 160, 170, 190); c.drawCircle(sx, 13f, .95f, edge)
            }
            val down = if (still) -1 else ((tt * 8f).toInt() % 4)
            for (i in 0 until 4) {
                val bx = 17.2f + XB_DX[i] * 1.3f; val by = 11.4f + XB_DY[i] * 1.3f
                val on = i == down
                if (on) { glowDot.color = XB_COLS[i]; glowDot.alpha = 120; c.drawCircle(bx, by, 1.25f, glowDot) }
                button.color = XB_COLS[i]; button.alpha = if (on) 255 else 215
                c.drawCircle(bx, by, if (on) .52f else .6f, button)
            }
            c.restore()
            // PLAY: square (small round corners), the Aurora pink run, a glass light, a thin white edge, the word
            val r = 11f * u
            // owner, 8 Dec 2026: PLAY sinks in while the line is pressed ([pressK] 1 → .94 → 1)
            c.save(); c.scale(pressK, pressK, play.centerX(), play.centerY())
            c.drawRoundRect(play, r, r, playFill)
            c.save(); c.clipRect(play.left, play.top, play.right, play.centerY()); c.drawRoundRect(play, r, r, playSheen); c.restore()
            c.drawRoundRect(play.left + .5f * u, play.top + .5f * u, play.right - .5f * u, play.bottom - .5f * u, r, r, playRim)
            // the reflection (owner, 8 Dec 2026: PLAY "blinks like a reflection"): as the electricity reaches it, a slanted
            // white light slides across it once (84 – 99 % of the round)
            if (!still && tt >= .84f && tt < .99f) {
                val sp = (tt - .84f) / .15f
                val pw = play.width()
                val cx = play.left + (-.4f + 1.8f * ez(sp)) * pw
                val half = .22f * pw
                val dy = play.height() * .5f
                reflect.shader = reflection.line(cx - half, play.centerY() + dy, cx + half, play.centerY() - dy)
                c.withSave { c.clipRect(play); c.drawRoundRect(play, r, r, reflect); }
            }
            val fm = playWord.fontMetrics
            c.drawText("PLAY", play.centerX() + 1f * u, play.centerY() - (fm.ascent + fm.descent) / 2f, playWord)
            c.restore()
            // the two small lights: green "online" by the first face, red "live" at PLAY's corner (it sends out a ring)
            val blinkK = if (still) 1f else .45f + .55f * (.5f + .5f * kotlin.math.cos(2.0 * Math.PI * tt * 2).toFloat())
            // (owner, 8 Dec 2026: no green dot on the first face any more)
            val rx = play.left + 3f * u; val ry = play.top + 3f * u
            if (!still) {
                val p = ((tt * 2f) % 1f) / .75f
                if (p < 1f) {
                    val e = 1f - (1f - p) * (1f - p)
                    dotRing.color = LIVE_RED; dotRing.alpha = (200 * (1f - p)).toInt()
                    c.drawCircle(rx, ry, 4f * u + 5.5f * u * e, dotRing)
                }
            }
            c.drawCircle(rx, ry, 5.2f * u, white)
            dot.color = LIVE_RED; dot.alpha = (255 * blinkK).toInt(); c.drawCircle(rx, ry, 3.8f * u, dot)
        }
    }

    /** the card itself: deep purple (the game room a little brighter), a thin neon-green edge, a soft ring in the corner */
    private fun shell(game: Boolean): FrameLayout {
        val ctx = context
        // owner, 8 Dec 2026: the Video Lounge box in Aurora Glass (his design 1) and edge to edge — no space at either side,
        // so no round corners; its words a little further in than before so they sit where the rest of Home's words do
        // (a live game room: the same in the Aurora pink run)
        val f = FrameLayout(ctx).apply {
            background = AuroraBox(m.px(1f), 0f, game)
            setPadding(m.pi(22f), m.pi(12f), m.pi(22f), m.pi(12f))
            clipToOutline = true
            outlineProvider = android.view.ViewOutlineProvider.BOUNDS
            clipToPadding = false   // the Join corner tab sits out in the padding, flush with the box's edges
        }
        return f
    }

    /** LIVE ROOM / GAME ROOM pill ····· sound bars (moving while the room is live) */
    private fun topLine(game: Boolean, live: Boolean, count: Int? = null): View {
        val ctx = context
        val line = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val pill = LinearLayout(ctx).apply {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = CssBox(Color.argb(46, 255, 255, 255), 999f, 1f * m.z, Color.argb(77, 255, 255, 255))   // (owner, 8 Dec 2026: Aurora Glass — white glass with a thin white edge)
            setPadding(m.pi(9f), m.pi(4f), m.pi(10f), m.pi(4f))
        }
        // owner, 8 Dec 2026: the LIVE ROOM light is red — blinking, with a soft ring going out from it (it was green);
        // the GAME ROOM light stays green and blinks too. (The red light's own box is a little bigger for its ring; it
        // takes no extra height and the word stays where it was.)
        if (!game) {
            pill.setPadding(m.pi(5f), m.pi(4f), m.pi(10f), m.pi(4f))
            // owner, 8 Dec 2026: the red light bigger and its blink plainer to see (box 24, light 10 across; was 16 / 6)
            pill.addView(LiveDot(ctx), LayoutParams(m.pi(24f), m.pi(24f)).apply { topMargin = -m.pi(6.5f); bottomMargin = -m.pi(6.5f); rightMargin = -m.pi(2f) })
        } else {
            pill.addView(View(ctx).apply { background = CssBox(NEON, 3f * m.z) }, LayoutParams(m.pi(6f), m.pi(6f)))
        }
        val tag = HD.tx(ctx, m, if (game) "GAME ROOM" else if (count == null) "LIVE ROOM" else "LIVE ROOM  ·  $count live", 10f, Color.WHITE, 900, .1f)
        pill.addView(tag, LayoutParams(-2, -2).apply { leftMargin = m.pi(if (game) 6f else 1f) })
        if (game && !Lite.reducedMotion) blink(pill.getChildAt(0))
        line.addView(pill)
        line.addView(View(ctx), LayoutParams(0, 1, 1f))
        // (owner, 5 Dec 2026: the sound bars always move up and down like a voice, in an ordered wave)
        // (owner, 8 Dec 2026 20:03: the voice wave a little bigger — 62 × 28 → 74 × 34)
        // (owner, 11 Dec 2026: nothing at the Live box's top right — no "Earn Coins", no voice wave)
        return line
    }

    /** a soft blink: full → 35 % → full, about once a second, only while the view is on the window */
    // (10 Dec 2026: one clock for all the dots — Blink; each dot had an endless animation of its own)
    private fun blink(v: View) = Blink.add(v, 1300L, .35f)

    /** up to [n] small round faces overlapping (photos first, then soft colours), with the card's colour round each */
    private fun faceStack(photos: List<String>, n: Int, game: Boolean): View {
        val ctx = context
        val edge = (if (game) "#3A1275" else "#2A0D5A").toColorInt()
        val line = LinearLayout(ctx).apply { orientation = HORIZONTAL; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        for (i in 0 until maxOf(n, photos.size).coerceAtMost(4)) {
            // (owner, 5 Dec 2026: the photo is the circle — a thin white ring and the card's own colour round it, no pastel fill)
            val dot = FrameLayout(ctx).apply {
                background = CssBox(Color.WHITE, 14f * m.z, 2f * m.z, edge)
                setPadding(m.pi(1.5f), m.pi(1.5f), m.pi(1.5f), m.pi(1.5f))
            }
            dot.addView(PImg(ctx, round = true).apply { shimmer = true; empty = "avatar"; set(listOfNotNull(photos.getOrNull(i))) }, FrameLayout.LayoutParams(-1, -1))
            line.addView(dot, LayoutParams(m.pi(26f), m.pi(26f)).apply { if (i > 0) leftMargin = -m.pi(8f) })
        }
        return line
    }

    private fun title(s: String): View = HD.tx(context, m, s, 19.5f, Color.WHITE, 900).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
    // (on the live card's bright purple the soft lavender line was hard to read: there it is near-white)
    private fun subLine(s: String, game: Boolean): View = HD.tx(context, m, s, 12.5f, Color.argb(225, 255, 255, 255), 600).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }

    /**
     * Join on the Video Lounge boxes (owner, 7 Dec 2026: option "7A" he picked): the Celeb-orange pill with white words
     * that beats like a heart — lub-dub — and right after the beat a white shine sweeps across it, every 2 s.
     */
    /** "Earn Coins": a round glass pill (like the LIVE ROOM tag) with the TF coin; opens the Wallet */
    private fun earnButton(): View {
        val ctx = context
        val b = LinearLayout(ctx).apply {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = CssBox(Color.argb(56, 255, 255, 255), 999f, 1f * m.z, Color.argb(110, 255, 255, 255))
            setPadding(m.pi(5f), 0, m.pi(13f), 0)
            contentDescription = "Earn Coins"
            setOnClickListener { go("/wallet") }
        }
        b.addView(HD.coin(ctx), LayoutParams(m.pi(26f), m.pi(26f)))
        b.addView(HD.tx(ctx, m, "Earn Coins", 12.5f, Color.WHITE, 900), LayoutParams(-2, -2).apply { leftMargin = m.pi(6f) })
        Ui.pressShort(b)
        return b
    }

    /** where the corner tab sits: flush with the box's right and bottom edges (out past the box's inner padding) */
    private fun cornerLp() = FrameLayout.LayoutParams(m.pi(114f), m.pi(43f), Gravity.BOTTOM or Gravity.END).apply {
        rightMargin = -m.pi(22f); bottomMargin = m.pi(2f)   // owner, 8 Dec 2026 17:12: a little higher — 14 dp up from the box's bottom, in line with the faces
    }

    /** Join as the owner's "Corner tab" (8 Dec 2026, pick 7): white, the top-left corner round, "JOIN →" in purple, still */
    private fun cornerTab(onTap: () -> Unit): View = CornerTab(context).apply {
        contentDescription = "Join"
        setOnClickListener { onTap() }
        // owner, 8 Dec 2026: a short plain press (no spring), sinking into its corner so it never leaves the box's edges
        Ui.pressShort(this, pivotEnd = true)
    }

    private inner class CornerTab(ctx: Context) : View(ctx) {
        private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        private val word = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TAB_PURPLE; typeface = Ui.black; textSize = m.px(16f); letterSpacing = .08f
        }
        private val arrow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TAB_PURPLE; style = Paint.Style.STROKE; strokeWidth = m.px(2.2f)
            strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
        }
        private val shape = android.graphics.Path()
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            val r = m.px(10f)   // pick B: less round, so the left edge stands straight between the corners
            shape.reset()
            shape.addRoundRect(0f, 0f, w, h, floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r), android.graphics.Path.Direction.CW)   // owner, 8 Dec 2026 18:28 (pick B): both left corners round, a straight upright edge between
            c.drawPath(shape, bg)
            val tw = word.measureText("JOIN"); val aw = m.px(13f); val gap = m.px(8f)
            val x0 = (w - tw - gap - aw) / 2f
            val fm = word.fontMetrics
            val cy = h / 2f
            c.drawText("JOIN", x0, cy - (fm.ascent + fm.descent) / 2f, word)
            val ax = x0 + tw + gap; val ah = m.px(4.5f)
            c.drawLine(ax, cy, ax + aw, cy, arrow)
            c.drawLine(ax + aw - ah, cy - ah, ax + aw, cy, arrow)
            c.drawLine(ax + aw - ah, cy + ah, ax + aw, cy, arrow)
        }
    }

    private fun joinButton(label: String, onTap: () -> Unit): View {
        val ctx = context
        val f = FrameLayout(ctx).apply {
            contentDescription = label
            setOnClickListener { onTap() }
            minimumHeight = m.pi(42f)
        }
        // owner, 8 Dec 2026: Join stands still — no heartbeat, no shine; just the gold → orange pill
        f.background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf("#FCD34D".toColorInt(), "#F59E0B".toColorInt(), "#EA8A0C".toColorInt())).apply { cornerRadius = m.px(999f) }
        // owner, 8 Dec 2026: Join bigger (it looked small on the box): 42 dp tall, a bigger word, more room either side
        f.addView(HD.tx(ctx, m, label, 16.5f, Color.WHITE, 900).apply {
            gravity = Gravity.CENTER
            setPadding(m.pi(28f), 0, m.pi(28f), 0)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }, FrameLayout.LayoutParams(-2, -1, Gravity.CENTER))
        Ui.noPress(f)
        return f
    }

    /** "Play" on the game box (owner, 6 Dec 2026): white words on a neon-red pill; its light is drawn inside the pill only */
    private fun playButton(onTap: () -> Unit): View {
        val ctx = context
        val f = FrameLayout(ctx).apply {
            contentDescription = "Play"
            setOnClickListener { android.util.Log.i("TFDBG", "lounge Play tapped: opening /games"); onTap() }
            minimumHeight = m.pi(32f)
        }
        // owner, 7 Dec 2026: Play is white (not red), its word in the game box's deep pink
        f.background = CssBox(Color.WHITE, 999f)
        f.addView(HD.tx(ctx, m, "Play", 13.5f, "#D10F72".toColorInt(), 900).apply {
            gravity = Gravity.CENTER
            setPadding(m.pi(20f), 0, m.pi(20f), 0)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        Ui.noPress(f)
        return f
    }

    /**
     * The neon-red pill: a hot red fill, a bright neon line just inside its edge and a soft light in the middle that
     * breathes slowly. Everything is drawn within the pill's own bounds — no halo outside it.
     */
    private inner class NeonPill(ctx: Context) : LoopView(ctx, 2200) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val r = RectF()
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            super.onSizeChanged(w, h, ow, oh)
            fill.shader = android.graphics.LinearGradient(0f, 0f, 0f, h.toFloat(),
                intArrayOf("#FF3B5C".toColorInt(), "#FF1744".toColorInt(), "#D50032".toColorInt()), floatArrayOf(0f, .5f, 1f), android.graphics.Shader.TileMode.CLAMP)
            glow.shader = android.graphics.RadialGradient(w / 2f, h / 2f, maxOf(w, h) * .55f,
                intArrayOf(Color.argb(150, 255, 150, 165), Color.argb(0, 255, 60, 90)), null, android.graphics.Shader.TileMode.CLAMP)
        }
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            if (w <= 0f) return
            val rad = h / 2f
            r.set(0f, 0f, w, h)
            c.drawRoundRect(r, rad, rad, fill)
            val k = if (Lite.reducedMotion) .7f else .45f + .55f * (0.5f + 0.5f * sin(t * 2f * Math.PI).toFloat())
            glow.alpha = (255 * k).toInt()
            c.drawRoundRect(r, rad, rad, glow)
            // the neon tube line, just inside the edge
            val lw = m.px(1.6f)
            r.inset(lw, lw)
            line.strokeWidth = lw
            line.color = Color.argb((150 + 90 * k).toInt(), 255, 190, 200)
            c.drawRoundRect(r, r.height() / 2f, r.height() / 2f, line)
        }
    }

    /**
     * The small see-through pill beside the faces (owner, 5 Dec 2026: "+18 listening" / "24 Live"): a frosted white pill
     * with a thin light edge; on a live room a tiny pulsing neon dot before the real listener count.
     */
    private fun proofPill(words: String, live: Boolean): View {
        val ctx = context
        val pill = LinearLayout(ctx).apply {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = CssBox(Color.argb(40, 255, 255, 255), 999f, 1f * m.z, Color.argb(60, 255, 255, 255))
            setPadding(m.pi(8f), 0, m.pi(9f), 0)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        if (live) pill.addView(PulseDot(ctx), LayoutParams(m.pi(6f), m.pi(6f)).apply { rightMargin = m.pi(5f) })
        pill.addView(HD.tx(ctx, m, words, 11f, Color.WHITE, 800))
        return pill
    }

    /**
     * "Holo Foil" (owner, 6 Dec 2026 — option 2 of the 12 shine looks; replaces the silver band of his 5 Dec video):
     * a soft rainbow foil band — pink, cyan, gold, violet — slides across the whole card like a hologram sticker,
     * easing in and out over about 1.33 s, then the card rests; one sweep every 3.8 s. The colours are laid on with
     * SCREEN, so they only brighten the purple (never dull it). It sits under the words, faces and Join.
     */
    private inner class Shine(ctx: Context) : LoopView(ctx, 3800) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SCREEN) }
        private val mx = android.graphics.Matrix()
        private var bw = 0f
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO; isClickable = false }
        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            super.onSizeChanged(w, h, ow, oh)
            bw = w * 1.05f
            // the band leans about 20° off upright (CSS 110°): the colours run across it
            val nx = .94f; val ny = .342f
            val dx = nx * bw / 2f; val dy = ny * bw / 2f
            p.shader = android.graphics.LinearGradient(-dx, -dy, dx, dy,
                intArrayOf(0, Color.argb(115, 255, 120, 220), Color.argb(140, 120, 240, 255), Color.argb(128, 255, 240, 140), Color.argb(115, 160, 120, 255), 0),
                floatArrayOf(0f, .25f, .425f, .6f, .775f, 1f), android.graphics.Shader.TileMode.CLAMP)
        }
        override fun onDraw(c: Canvas) {
            val k = t * 3800f / 1330f
            if (k >= 1f || width == 0) return
            val e = if (k < .5f) 4f * k * k * k else 1f - Math.pow((-2f * k + 2f).toDouble(), 3.0).toFloat() / 2f
            // from fully off the left edge to fully off the right edge
            val x = -width * .58f + width * 2.25f * e
            mx.setTranslate(x, height / 2f); p.shader.setLocalMatrix(mx)
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
        }
    }

    /**
     * The LIVE ROOM light (owner, 8 Dec 2026): a red dot that blinks (full → 45 % → full, every 1.4 s) and, as it lights
     * up, a thin red ring that goes out from it and fades. Stands still (a plain red dot) with "Remove animations".
     */
    private inner class LiveDot(ctx: Context) : LoopView(ctx, 1400) {
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = LIVE_RED }
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = LIVE_RED; style = Paint.Style.STROKE }
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        override fun onDraw(c: Canvas) {
            val cx = width / 2f; val cy = height / 2f
            val r = m.px(5f)
            if (Lite.reducedMotion) { dot.alpha = 255; c.drawCircle(cx, cy, r, dot); return }
            val lit = .5f + .5f * kotlin.math.cos(2.0 * Math.PI * t).toFloat()   // 1 at the start of the round, 0 halfway
            val p = t / .75f
            if (p < 1f) {
                val ease = 1f - (1f - p) * (1f - p)
                ring.strokeWidth = m.px(1.8f)
                ring.alpha = (220 * (1f - p)).toInt()
                c.drawCircle(cx, cy, r + (minOf(cx, cy) - r - m.px(.8f)) * ease, ring)
            }
            dot.alpha = (255 * (.25f + .75f * lit)).toInt()
            c.drawCircle(cx, cy, r, dot)
        }
    }

    /** the neon dot that pulses on a live room's tag */
    private inner class PulseDot(ctx: Context) : LoopView(ctx, 1400) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = NEON }
        override fun onDraw(c: Canvas) {
            val k = if (Lite.reducedMotion) 1f else .55f + .45f * (0.5f + 0.5f * sin(t * 2f * Math.PI).toFloat())
            p.alpha = (255 * k).toInt()
            c.drawCircle(width / 2f, height / 2f, minOf(width, height) / 2f, p)
        }
    }

    /** eight rounded neon bars; on a live room they rise and fall like a voice */
    private inner class SoundBars(ctx: Context, private val moving: Boolean) : LoopView(ctx, 1600) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; alpha = 230 }   // (owner, 5 Dec 2026: white bars)
        private val r = RectF()
        private val base = floatArrayOf(.35f, .75f, .5f, 1f, .6f, .85f, .4f, .25f)
        /** the ordered shape (low at the ends, tall in the middle) the moving bars keep */
        private val env = floatArrayOf(.5f, .68f, .86f, 1f, 1f, .86f, .68f, .5f)
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        override fun onDraw(c: Canvas) {
            val n = base.size
            val w = width.toFloat(); val h = height.toFloat()
            val bw = w / (n * 1.8f - .8f)
            for (i in 0 until n) {
                // a wave runs across the bars (each a little after the one before), with a second, faster beat mixed in
                val a = (t * 2.0 - i * .11) * 2.0 * Math.PI
                val b = (t * 3.0 + i * .23) * 2.0 * Math.PI
                val k = if (!moving || Lite.reducedMotion) base[i]
                    else (env[i] * (.3f + .7f * (.62f * (0.5f + 0.5f * sin(a).toFloat()) + .38f * (0.5f + 0.5f * sin(b).toFloat())))).coerceIn(.18f, 1f)
                val bh = h * k
                val x = i * bw * 1.8f
                r.set(x, (h - bh) / 2f, x + bw, (h + bh) / 2f)
                c.drawRoundRect(r, bw / 2f, bw / 2f, p)
            }
            if (!moving) return
        }
        override fun onAttachedToWindow() { super.onAttachedToWindow(); if (!moving) invalidate() }
    }

    companion object {
        /** Join (owner, 7 Dec 2026, "7A"): the orange of the "Celeb" chip in his reference video */
        private val JOIN_ORANGE = Color.rgb(235, 158, 30)
        /** owner, 7 Dec 2026 night: wider (270 → 300); 8 Dec 2026 morning: back to the purple / pink boxes, wider again to where he drew (300 → 330), the next box still peeking */
        private const val CARD_W = 330f
        /** owner, 7 Dec 2026 night: the lounge boxes taller again, down to where the Share strip began (was 136) */
        // owner, 8 Dec 2026 20:03: the Live box taller (186 → 246) for its row of live faces; 20:23: the faces bigger (54 → 68)
        // and closer together, the names bigger — the box 262
        private const val CARD_H = 262f
        private const val STRIP_H = 108f
        private const val CHIP_W = 84f
        private const val PHOTO = 70f
        private const val TOP = 4f          // a live face's ring starts here
        private const val TAG_Y = 72f       // the middle of its LIVE tag
        private const val MAX_STRIP = 24
        private const val TITLE_GAP = 9f
        /** the game line (owner, 8 Dec 2026): its height and its faces' size */
        private const val LINE_H = 64f
        /** the points along each wire the electricity's zigzag goes through */
        private const val N = 16
        /** the controller's light, one colour per bob (owner, 8 Dec 2026): red, yellow, green, blue */
        private val RGB_LIGHT = intArrayOf("#FF3B3B".toColorInt(), "#FFC93C".toColorInt(), "#3CCB5A".toColorInt(), "#2F8CFF".toColorInt())
        /** the controller's face buttons (Xbox colours): Y top, B right, A bottom, X left */
        private val XB_COLS = intArrayOf("#FFC93C".toColorInt(), "#F0453A".toColorInt(), "#3CCB5A".toColorInt(), "#2F8CFF".toColorInt())
        private val XB_DX = floatArrayOf(0f, 1f, 0f, -1f)
        private val XB_DY = floatArrayOf(-1f, 0f, 1f, 0f)
        private const val FACE = 32f
        /** the game line's pad: its body only (filled, the cross and buttons are drawn over it) */
        private const val PAD_BODY = """<svg viewBox="0 0 24 24"><path d="M7 7h10a5 5 0 0 1 5 5v1.5A3.5 3.5 0 0 1 18.5 17c-1 0-1.9-.5-2.6-1.2L14.5 14h-5l-1.4 1.8A3.4 3.4 0 0 1 5.5 17 3.5 3.5 0 0 1 2 13.5V12a5 5 0 0 1 5-5z" fill="currentColor"/></svg>"""
        /** the LIVE ROOM light (owner, 8 Dec 2026: red, it was green) */
        private val LIVE_RED = "#FF3B30".toColorInt()
        private const val MAX = 8
        private val NEON = "#39FF88".toColorInt()
        private val TAB_PURPLE = "#6D28D9".toColorInt()
        /** the live card's colour: exactly the purple of the owner's picture (7 Dec 2026) */
        private val LIVE_PURPLE = "#8A42FE".toColorInt()
        /** the game card's colour: exactly the pink of the owner's second picture (7 Dec 2026) */
        private val GAME_PINK = "#FF3CA4".toColorInt()
        private val NEON_TEXT = "#5CFF9F".toColorInt()
    }
}
