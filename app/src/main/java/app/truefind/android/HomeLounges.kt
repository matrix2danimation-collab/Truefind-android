package app.truefind.android

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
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
    private var drawnKey: String? = null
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
        if (loaded) set(lastHome)
    }

    init {
        orientation = VERTICAL
        clipChildren = false
        // (owner, 5 Dec 2026: the heading reads "Video Lounges")
        // (owner, 5 Dec 2026: the title's last letters were cut at the bottom — "g" lost its tail. The line is taller now
        // (1.2 → 1.5 of the size); the extra room is taken back from the margins so the title and the cards stay where they were)
        // (owner, 6 Dec 2026: no "See all" beside "Video Lounges")
        addView(HD.head(ctx, m, "Video Lounges", View(ctx), 0f, 0f, 1.5f, null), LayoutParams(-1, -2).apply { topMargin = -m.pi(3f) })
        // owner, 8 Dec 2026: the Video Lounge box on top, the small game box under it (one under the other, full width)
        row.setPadding(m.pi(8f), m.pi(4f), m.pi(8f), m.pi(10f))
        addView(row, LayoutParams(-1, -2).apply { topMargin = m.pi(5f) })
        // until the rooms are here: two shimmering cards of the cards' own size
        for (i in 0 until 2) row.addView(TfShimmer.Block(ctx, 22f * m.z), cardLp(i, if (i == 0) CARD_H else GAME_H))
    }

    private fun cardLp(i: Int, h: Float = CARD_H) = LayoutParams(-1, m.pi(h)).apply { if (i > 0) topMargin = m.pi(12f) }

    /**
     * [home]: liveRoom "home"'s answer (rooms, can_host), or null when it could not be had (then the two lounges
     * show, each opening the live rooms).
     */
    fun set(home: JSONObject?) {
        loaded = true; lastHome = home
        val rooms = DK.arr(home?.optJSONArray("rooms")).filter { it.optString("mode", "audio") == "audio" && it.optString("id").isNotEmpty() }
            .sortedWith(compareByDescending<JSONObject> { if (it.optBoolean("followed")) 1 else 0 }.thenByDescending { it.optLong("viewers") })
            .take(MAX)
        val canHost = home?.optBoolean("can_host") == true
        val key = rooms.joinToString("|") { "${it.optString("id")}:${it.optString("name")}:${it.optLong("viewers")}:${it.optString("category")}" } + "|$canHost|" + (if (rooms.size < 2) faces.joinToString(",") else "")
        if (key == drawnKey) return
        drawnKey = key
        row.removeAllViews()
        // (one under the other there is room for two boxes: up to two live rooms; with none, Late Night Talks and the small
        // game box; with one, that room and the small game box)
        var i = 0
        val shown = rooms.take(2)
        shown.forEach { row.addView(roomCard(it), cardLp(i++)) }
        if (shown.isEmpty()) row.addView(lounge(false, canHost), cardLp(i++))
        if (shown.size < 2) row.addView(gameBox(), cardLp(i++, GAME_H))
    }

    // ═════════════════ the cards ═════════════════

    private fun isGame(r: JSONObject): Boolean = Regex("fun|game|truth|dare", RegexOption.IGNORE_CASE).containsMatchIn(r.optString("category") + " " + r.optString("name"))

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
        bottom.addView(joinButton("Join", open), LayoutParams(-2, m.pi(32f)))
        col.addView(bottom, LayoutParams(-1, -2))
        card.addView(col, FrameLayout.LayoutParams(-1, -1))
        card.contentDescription = "${r.optString("name")}, ${host.optString("name")} is live, ${r.optLong("viewers")} listening. Join"
        card.setOnClickListener { open() }
        Ui.noPress(card)   // owner, 7 Dec 2026: no smooth press motion on the lounge boxes
        return card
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
        bottom.addView(if (game) playButton(open) else joinButton("Join", open), LayoutParams(if (game) m.pi(76f) else -2, m.pi(32f)))
        col.addView(bottom, LayoutParams(-1, -2))
        card.addView(col, FrameLayout.LayoutParams(-1, -1))
        card.contentDescription = "$name. ${if (game) "Play" else "Join"}"
        card.setOnClickListener { open() }
        Ui.noPress(card)   // owner, 7 Dec 2026: no smooth press motion on the lounge boxes
        return card
    }

    /**
     * The game box, small (owner, 8 Dec 2026: half its height — the size he drew — with the game first, then the faces,
     * then Play moved up into the same line, and motion in it): the same pink box, GAME ROOM (its green light blinking)
     * and the two games' names, three faces, the white Play; behind them little hearts float up and the soft ring in the
     * corner breathes. The whole box opens the Games page.
     */
    private fun gameBox(): View {
        val ctx = context
        val open = { go("/games") }
        val f = FrameLayout(ctx).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Color.parseColor("#F06292"), Color.parseColor("#EC407A"))).apply {
                cornerRadius = m.px(20f); setStroke(m.pi(1f), Color.argb(46, 255, 255, 255))
            }
            clipToOutline = true
            outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
        }
        f.addView(GameMotion(ctx), FrameLayout.LayoutParams(-1, -1))
        val line = LinearLayout(ctx).apply {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(m.pi(15f), m.pi(10f), m.pi(14f), m.pi(10f))
        }
        val col = LinearLayout(ctx).apply { orientation = VERTICAL }
        col.addView(topLine(true, false))
        col.addView(HD.tx(ctx, m, "Heart Chase & Mood Changer", 16f, Color.WHITE, 900).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END },
            LayoutParams(-1, -2).apply { topMargin = m.pi(5f) })
        line.addView(col, LayoutParams(0, -2, 1f))
        // the faces (the same three as before: the app's own pictures 5–7)
        val mine = faces.drop(4).take(3)
        line.addView(faceStack(mine.map { "asset:$it" }, mine.size.coerceAtLeast(1), true), LayoutParams(-2, -2).apply { leftMargin = m.pi(8f) })
        // (owner, 7 Dec 2026: Play stays white, its word in the game box's deep pink)
        line.addView(playButton(open), LayoutParams(m.pi(76f), m.pi(32f)).apply { leftMargin = m.pi(10f) })
        f.addView(line, FrameLayout.LayoutParams(-1, -1))
        f.contentDescription = "Heart Chase & Mood Changer. Play"
        f.setOnClickListener { open() }
        Ui.noPress(f)   // owner, 7 Dec 2026: no smooth press motion on the lounge boxes
        return f
    }

    /**
     * The small game box's motion (owner, 8 Dec 2026): the soft white ring in its top-right corner breathes (a little
     * bigger and brighter, then back, every 3.9 s) and four little white hearts float up from its bottom edge behind the
     * faces and Play, swaying a little and fading out near the top — one every ~1 s, each 3.9 s long. One 7.8 s round,
     * so it joins up without a jump. Drawn as one picture, only while it can be seen; with "Remove animations" only the
     * still ring shows. No shine.
     */
    private inner class GameMotion(ctx: Context) : LoopView(ctx, 7800) {
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.WHITE }
        private val heart = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        private val heartPath = android.graphics.Path().apply {
            moveTo(.5f, .9f)
            cubicTo(.1f, .62f, 0f, .38f, .12f, .22f)
            cubicTo(.24f, .06f, .44f, .1f, .5f, .26f)
            cubicTo(.56f, .1f, .76f, .06f, .88f, .22f)
            cubicTo(1f, .38f, .9f, .62f, .5f, .9f)
            close()
        }
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO; isClickable = false }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            if (w <= 0f) return
            val u = m.px(1f)
            val still = Lite.reducedMotion
            val sec = if (still) 0f else t * 7.8f
            // the ring: the same soft ring as the big game box's corner (116 across, 12 thick, its middle just off the corner)
            val breathe = if (still) 0f else .5f + .5f * sin(2.0 * Math.PI * sec / 3.9).toFloat()
            ring.strokeWidth = 12f * u
            ring.alpha = (24 + 14 * breathe).toInt()
            c.drawCircle(w - 12f * u, 12f * u, 52f * u * (1f + .06f * breathe), ring)
            if (still) return
            // the hearts float up behind the faces and Play
            for (i in 0 until 4) {
                val p = ((sec + i * .975f) / 3.9f) % 1f
                val a = sin(Math.PI * p).toFloat()
                val size = (10f + 2f * (i % 3)) * u * (.75f + .35f * p)
                val x = w * LANES[i] + 4f * u * sin(2.0 * Math.PI * (p * 1.5 + i * .25)).toFloat()
                val y = h + 6f * u - (h * .9f) * p
                heart.alpha = (165 * a).toInt()
                c.save(); c.translate(x - size / 2f, y - size / 2f); c.scale(size, size); c.drawPath(heartPath, heart); c.restore()
            }
        }
    }

    /** the card itself: deep purple (the game room a little brighter), a thin neon-green edge, a soft ring in the corner */
    private fun shell(game: Boolean): FrameLayout {
        val ctx = context
        // each card is one flat colour: live = the purple (#8A42FE), game = the pink (#FF3CA4) of the owner's FRND pictures
        // owner, 7 Dec 2026: the game card a softer pastel berry-pink run (#F06292 → #EC407A) that sits well beside the purple
        val bg = if (game) GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Color.parseColor("#F06292"), Color.parseColor("#EC407A")))
            else GradientDrawable().apply { setColor(LIVE_PURPLE) }
        val f = FrameLayout(ctx).apply {
            background = bg.apply {
                cornerRadius = m.px(20f); setStroke(m.pi(1f), Color.argb(46, 255, 255, 255))   // (owner, 5 Dec 2026: lounge cards 20 round; the thin edge is white, not green)
            }
            setPadding(m.pi(15f), m.pi(12f), m.pi(15f), m.pi(12f))
            clipToOutline = true
            outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
        }
        // the game room: a soft neon ring peeking in at the top-right corner (the live room has its sound bars there)
        if (game) f.addView(View(ctx).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setStroke(m.pi(12f), Color.argb(24, 255, 255, 255)) }
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }, FrameLayout.LayoutParams(m.pi(116f), m.pi(116f), Gravity.TOP or Gravity.END).apply { topMargin = -m.pi(46f); rightMargin = -m.pi(46f) })
        // the live room card: a silver shine sweeps across it now and then (owner, 5 Dec 2026, from his video — exactly that)
        // (owner, 5 Dec 2026, from his phone video: the shine stopped short of the card's edges — the card cut it at its
        // inner padding. It now runs over the whole card, edge to edge; only the card's round corners cut it)
        // (owner, 7 Dec 2026: no shine over the big box any more — only the Join button shines)
        return f
    }

    /** LIVE ROOM / GAME ROOM pill ····· sound bars (moving while the room is live) */
    private fun topLine(game: Boolean, live: Boolean): View {
        val ctx = context
        val line = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val pill = LinearLayout(ctx).apply {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = CssBox(Color.argb(36, 255, 255, 255), 999f)   // (owner, 5 Dec 2026: the tag is white-on-glass; only its small dot stays green)
            setPadding(m.pi(9f), m.pi(4f), m.pi(10f), m.pi(4f))
        }
        // owner, 8 Dec 2026: the LIVE ROOM light is red — blinking, with a soft ring going out from it (it was green);
        // the GAME ROOM light stays green and blinks too. (The red light's own box is a little bigger for its ring; it
        // takes no extra height and the word stays where it was.)
        if (!game) {
            pill.setPadding(m.pi(5f), m.pi(4f), m.pi(10f), m.pi(4f))
            pill.addView(LiveDot(ctx), LayoutParams(m.pi(16f), m.pi(16f)).apply { topMargin = -m.pi(2.5f); bottomMargin = -m.pi(2.5f) })
        } else {
            pill.addView(View(ctx).apply { background = CssBox(NEON, 3f * m.z) }, LayoutParams(m.pi(6f), m.pi(6f)))
        }
        val tag = HD.tx(ctx, m, if (game) "GAME ROOM" else "LIVE ROOM", 10f, Color.WHITE, 900, .1f)
        pill.addView(tag, LayoutParams(-2, -2).apply { leftMargin = m.pi(if (game) 6f else 1f) })
        if (game && !Lite.reducedMotion) blink(pill.getChildAt(0))
        line.addView(pill)
        line.addView(View(ctx), LayoutParams(0, 1, 1f))
        // (owner, 5 Dec 2026: the sound bars always move up and down like a voice, in an ordered wave)
        if (!game) line.addView(SoundBars(ctx, true), LayoutParams(m.pi(62f), m.pi(28f)))
        return line
    }

    /** a soft blink: full → 35 % → full, about once a second, only while the view is on the window */
    private fun blink(v: View) {
        val a = android.animation.ObjectAnimator.ofFloat(v, View.ALPHA, 1f, .35f).apply {
            duration = 650; repeatCount = android.animation.ValueAnimator.INFINITE; repeatMode = android.animation.ValueAnimator.REVERSE
            interpolator = android.view.animation.AccelerateDecelerateInterpolator()
        }
        v.addOnAttachStateChangeListener(object : OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(x: View) { a.start() }
            override fun onViewDetachedFromWindow(x: View) { a.cancel(); x.alpha = 1f }
        })
    }

    /** up to [n] small round faces overlapping (photos first, then soft colours), with the card's colour round each */
    private fun faceStack(photos: List<String>, n: Int, game: Boolean): View {
        val ctx = context
        val edge = Color.parseColor(if (game) "#3A1275" else "#2A0D5A")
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
    private fun joinButton(label: String, onTap: () -> Unit): View {
        val ctx = context
        val f = FrameLayout(ctx).apply {
            contentDescription = label
            setOnClickListener { onTap() }
            minimumHeight = m.pi(32f)
        }
        f.addView(BeatPill(ctx), FrameLayout.LayoutParams(-1, -1))
        f.addView(HD.tx(ctx, m, label, 13.5f, Color.WHITE, 900).apply {
            gravity = Gravity.CENTER
            setPadding(m.pi(18f), 0, m.pi(18f), 0)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }, FrameLayout.LayoutParams(-2, -1, Gravity.CENTER))
        Ui.noPress(f)
        return f
    }

    /**
     * The 7A pill: draws the orange fill and the sweeping shine, and gives its button the heartbeat (scale 1 → 1.08 →
     * 0.98 → 1.06 → 1, then rest). The shine starts 0.35 s into the round and crosses in 0.7 s; both ease in and out.
     */
    private inner class BeatPill(ctx: Context) : LoopView(ctx, 2000) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = JOIN_ORANGE }
        private val shine = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()
        private val clear = Color.argb(0, 255, 255, 255)
        private val cols = intArrayOf(clear, Color.argb(230, 255, 255, 255), clear)
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        // (owner, 7 Dec 2026 bug: the pill asked for all the room it was offered, so Join stretched over "Start it" and
        // its word went off the card.) It asks for nothing itself: the button's word sets the size and the pill fills it.
        override fun onMeasure(wSpec: Int, hSpec: Int) {
            fun pick(spec: Int) = if (MeasureSpec.getMode(spec) == MeasureSpec.EXACTLY) MeasureSpec.getSize(spec) else 0
            setMeasuredDimension(pick(wSpec), pick(hSpec))
        }
        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            // the beat grows the button a little past its own box: let the rows around it show that, not cut it.
            // (owner, 7 Dec 2026 bug, from his phone video: Join's right side and top were cut flat at the top of each beat —
            // the card itself still cut its column at its inner padding. Now every box up to and including the card lets
            // it show; only the card's own round edge (clipToOutline) still bounds it, and the card's 15 padding leaves room.)
            var v: android.view.ViewParent? = parent?.parent
            repeat(3) {
                (v as? android.view.ViewGroup)?.apply { clipChildren = false; clipToPadding = false }
                v = v?.parent
            }
        }
        private fun ez(x: Float) = 0.5f - 0.5f * kotlin.math.cos(Math.PI * x.coerceIn(0f, 1f)).toFloat()
        private fun beat(x: Float): Float {
            // keyframes (share of the 2 s round → size), eased between each pair
            val k = floatArrayOf(0f, .08f, .16f, .24f, .40f)
            val v = floatArrayOf(1f, 1.08f, .98f, 1.06f, 1f)
            if (x >= k[4]) return 1f
            var i = 0; while (x > k[i + 1]) i++
            return v[i] + (v[i + 1] - v[i]) * ez((x - k[i]) / (k[i + 1] - k[i]))
        }
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            r.set(0f, 0f, w, h)
            c.drawRoundRect(r, h / 2, h / 2, fill)
            val host = parent as? View ?: return
            if (Lite.reducedMotion) { host.scaleX = 1f; host.scaleY = 1f; return }
            val s = beat(t)
            host.scaleX = s; host.scaleY = s
            // the shine: a slanted white band (60% of the pill wide) from just off the left to just off the right
            val sp = phase(350) / .35f
            if (sp >= 1f) return
            val cx = (-.8f + 2.6f * ez(sp)) * w
            val half = .3f * w
            val dy = h * .36f   // the -20° lean
            shine.shader = android.graphics.LinearGradient(cx - half, h / 2 + dy, cx + half, h / 2 - dy, cols, null, android.graphics.Shader.TileMode.CLAMP)
            c.save()
            c.clipRect(r)
            c.drawRoundRect(r, h / 2, h / 2, shine)
            c.restore()
        }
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
        f.addView(HD.tx(ctx, m, "Play", 13.5f, Color.parseColor("#D10F72"), 900).apply {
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
                intArrayOf(Color.parseColor("#FF3B5C"), Color.parseColor("#FF1744"), Color.parseColor("#D50032")), floatArrayOf(0f, .5f, 1f), android.graphics.Shader.TileMode.CLAMP)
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
            val r = m.px(3f)
            if (Lite.reducedMotion) { dot.alpha = 255; c.drawCircle(cx, cy, r, dot); return }
            val lit = .5f + .5f * kotlin.math.cos(2.0 * Math.PI * t).toFloat()   // 1 at the start of the round, 0 halfway
            val p = t / .75f
            if (p < 1f) {
                val ease = 1f - (1f - p) * (1f - p)
                ring.strokeWidth = m.px(1.3f)
                ring.alpha = (190 * (1f - p)).toInt()
                c.drawCircle(cx, cy, r + (minOf(cx, cy) - r - m.px(.8f)) * ease, ring)
            }
            dot.alpha = (255 * (.45f + .55f * lit)).toInt()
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
        private const val CARD_H = 186f
        private const val TITLE_GAP = 9f
        /** the small game box (owner, 8 Dec 2026): half the big box's height, the size he drew */
        private const val GAME_H = 93f
        /** where the game box's four hearts float up, across its width */
        private val LANES = floatArrayOf(.56f, .68f, .9f, .79f)
        /** the LIVE ROOM light (owner, 8 Dec 2026: red, it was green) */
        private val LIVE_RED = Color.parseColor("#FF3B30")
        private const val MAX = 8
        private val NEON = Color.parseColor("#39FF88")
        /** the live card's colour: exactly the purple of the owner's picture (7 Dec 2026) */
        private val LIVE_PURPLE = Color.parseColor("#8A42FE")
        /** the game card's colour: exactly the pink of the owner's second picture (7 Dec 2026) */
        private val GAME_PINK = Color.parseColor("#FF3CA4")
        private val NEON_TEXT = Color.parseColor("#5CFF9F")
    }
}
