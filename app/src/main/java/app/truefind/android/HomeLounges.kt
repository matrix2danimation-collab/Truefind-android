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
    private val row = LinearLayout(ctx).apply { orientation = HORIZONTAL; clipChildren = false; clipToPadding = false }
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
        // owner, 8 Dec 2026 (morning): the clay boxes side by side again in a sideways row, a little narrower so a part of
        // the next box shows at the right
        val scroller = StretchRow(ctx).apply {
            clipChildren = false; clipToPadding = false
            isHorizontalScrollBarEnabled = false
            setPadding(m.pi(8f), m.pi(4f), m.pi(8f), m.pi(14f))
            addView(row, LayoutParams(-2, -2))
        }
        addView(scroller, LayoutParams(-1, -2).apply { topMargin = m.pi(5f) })
        // until the rooms are here: two shimmering cards of the cards' own size
        for (i in 0 until 2) row.addView(TfShimmer.Block(ctx, 22f * m.z), cardLp(i))
    }

    private fun cardLp(i: Int) = LayoutParams(m.pi(CARD_W), m.pi(CARD_H)).apply { if (i > 0) leftMargin = m.pi(12f) }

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
        // (a sideways row again: every live room, and the two lounges when fewer than two rooms are live)
        var i = 0
        rooms.forEach { row.addView(roomCard(it), cardLp(i++)) }
        if (rooms.size < 2) {
            row.addView(lounge(false, canHost), cardLp(i++))
            row.addView(lounge(true, canHost), cardLp(i++))
        }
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
        col.addView(title(r.optString("name").ifBlank { "Audio Room" }, game), LayoutParams(-1, -2).apply { topMargin = m.pi(TITLE_GAP) })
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
        bottom.addView(proofPill(if (n > 0) "${Tf.inr(n)} listening" else "Live now", true, game), LayoutParams(-2, m.pi(24f)).apply { leftMargin = m.pi(8f) })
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
        col.addView(title(name, game).apply { if (game) (this as android.widget.TextView).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, m.px(17f)) } },
            LayoutParams(-1, -2).apply { topMargin = m.pi(TITLE_GAP) })
        col.addView(subLine(if (game) "Play together with someone online" else "Slow, easy talks for night owls", game), LayoutParams(-1, -2).apply { topMargin = m.pi(2f) })
        col.addView(View(ctx), LayoutParams(-1, 0, 1f))
        val bottom = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        // the two lounges show different faces (talk: the first four, game: the next three)
        val mine = if (game) faces.drop(4).take(3) else faces.take(4)
        bottom.addView(faceStack(mine.map { "asset:$it" }, mine.size.coerceAtLeast(1), game), LayoutParams(-2, -2))
        // no room is live here yet, so there is no listener number to show (no made-up count): the pill invites instead
        bottom.addView(proofPill("Open now", false, game), LayoutParams(-2, m.pi(24f)).apply { leftMargin = m.pi(8f) })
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
     * The box (owner, 8 Dec 2026: design 5 "Pastel Clay"): a soft pastel box (live lavender, game blush pink) with puffy
     * clay bubbles at its top-right — the live box a violet bubble under its sound bars and a small pink one, the game
     * box a pink bubble with a white game pad and a small gold one — a thin white light on its top edge and a soft shadow.
     */
    private fun shell(game: Boolean): FrameLayout {
        val ctx = context
        val f = FrameLayout(ctx).apply {
            background = if (game) ClayBox(m.px(1f), 28f, Color.parseColor("#FFEDF3"), Color.parseColor("#FFC9DC"), Color.argb(46, 219, 39, 119))
                else ClayBox(m.px(1f), 28f, Color.parseColor("#F1EAFF"), Color.parseColor("#DCCBFF"), Color.argb(46, 124, 58, 237))
            setPadding(m.pi(16f), m.pi(14f), m.pi(16f), m.pi(14f))
            clipChildren = false; clipToPadding = false
        }
        // the bubbles sit in their own layer, cut by the box's round edge (the box itself is not cut: its shadow shows)
        val deco = FrameLayout(ctx).apply {
            clipToOutline = true
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(v: View, o: android.graphics.Outline) { o.setRoundRect(0, 0, v.width, v.height, m.px(28f)) }
            }
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        if (game) {
            deco.addView(ClayBubble(ctx, Color.parseColor("#F9A8D4"), Color.parseColor("#EC4899")), FrameLayout.LayoutParams(m.pi(118f), m.pi(118f), Gravity.TOP or Gravity.END).apply { topMargin = -m.pi(22f); rightMargin = -m.pi(14f) })
            deco.addView(HD.svg(ctx, PAD, Color.WHITE), FrameLayout.LayoutParams(m.pi(58f), m.pi(58f), Gravity.TOP or Gravity.END).apply { topMargin = m.pi(14f); rightMargin = m.pi(16f) })
            deco.addView(ClayBubble(ctx, Color.parseColor("#FDE68A"), Color.parseColor("#F59E0B")), FrameLayout.LayoutParams(m.pi(34f), m.pi(34f), Gravity.TOP or Gravity.END).apply { topMargin = m.pi(84f); rightMargin = m.pi(110f) })
        } else {
            deco.addView(ClayBubble(ctx, Color.parseColor("#C4B5FD"), Color.parseColor("#8B5CF6")), FrameLayout.LayoutParams(m.pi(124f), m.pi(124f), Gravity.TOP or Gravity.END).apply { topMargin = -m.pi(30f); rightMargin = -m.pi(22f) })
            deco.addView(ClayBubble(ctx, Color.parseColor("#FBCFE8"), Color.parseColor("#F472B6")), FrameLayout.LayoutParams(m.pi(38f), m.pi(38f), Gravity.TOP or Gravity.END).apply { topMargin = m.pi(80f); rightMargin = m.pi(112f) })
        }
        f.addView(deco, FrameLayout.LayoutParams(-1, -1).apply { setMargins(-m.pi(16f), -m.pi(14f), -m.pi(16f), -m.pi(14f)) })
        return f
    }

    /** LIVE ROOM / GAME ROOM pill ····· sound bars (moving while the room is live) */
    private fun topLine(game: Boolean, live: Boolean): View {
        val ctx = context
        val line = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val pill = LinearLayout(ctx).apply {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = CssBox(Color.argb(210, 255, 255, 255), 999f)   // (owner, 8 Dec 2026, clay: a soft white pill)
            setPadding(m.pi(9f), m.pi(4f), m.pi(10f), m.pi(4f))
        }
        // (owner, 6 Dec 2026: the LIVE ROOM tag stays still — no blink, no pulsing dot; a plain green dot)
        pill.addView(View(ctx).apply { background = CssBox(DOT_GREEN, 3f * m.z) }, LayoutParams(m.pi(6f), m.pi(6f)))
        val tag = HD.tx(ctx, m, if (game) "GAME ROOM" else "LIVE ROOM", 10f, if (game) GAME_DEEP else LIVE_DEEP, 900, .1f)
        pill.addView(tag, LayoutParams(-2, -2).apply { leftMargin = m.pi(6f) })
        // owner, 7 Dec 2026 (later): the LIVE ROOM tag is back to white-on-glass, its green light blinking
        if (!game && !Lite.reducedMotion) blink(pill.getChildAt(0))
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
        val edge = Color.WHITE   // (owner, 8 Dec 2026, clay: a white ring)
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

    private fun title(s: String, game: Boolean = false): View = HD.tx(context, m, s, 20f, if (game) GAME_INK else LIVE_INK, 900).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
    // (on the live card's bright purple the soft lavender line was hard to read: there it is near-white)
    private fun subLine(s: String, game: Boolean): View = HD.tx(context, m, s, 12.5f, if (game) GAME_SUB else LIVE_SUB, 600).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }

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
        private val top = Paint(Paint.ANTI_ALIAS_FLAG)
        private val shine = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            super.onSizeChanged(w, h, ow, oh)
            // owner, 8 Dec 2026 (clay): a soft orange run, lighter at the top, with a white light just inside the top
            fill.shader = android.graphics.LinearGradient(0f, 0f, 0f, h.toFloat(), Color.parseColor("#FDBA74"), Color.parseColor("#F97316"), android.graphics.Shader.TileMode.CLAMP)
            top.shader = android.graphics.LinearGradient(0f, 0f, 0f, h * .5f, Color.argb(120, 255, 255, 255), Color.argb(0, 255, 255, 255), android.graphics.Shader.TileMode.CLAMP)
        }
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
            c.drawRoundRect(r, h / 2, h / 2, top)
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
    private fun proofPill(words: String, live: Boolean, game: Boolean = false): View {
        val ctx = context
        val pill = LinearLayout(ctx).apply {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = CssBox(Color.argb(190, 255, 255, 255), 999f)   // (owner, 8 Dec 2026, clay)
            setPadding(m.pi(8f), 0, m.pi(9f), 0)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        if (live) pill.addView(PulseDot(ctx), LayoutParams(m.pi(6f), m.pi(6f)).apply { rightMargin = m.pi(5f) })
        pill.addView(HD.tx(ctx, m, words, 11f, if (game) GAME_DEEP else LIVE_DEEP, 800))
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

    /** the neon dot that pulses on a live room's tag */
    private inner class PulseDot(ctx: Context) : LoopView(ctx, 1400) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = DOT_GREEN }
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
        /** owner, 7 Dec 2026 night: wider (was 270), the purple box reaching where the pink one began */
        private const val CARD_W = 284f
        /** owner, 7 Dec 2026 night: the lounge boxes taller again, down to where the Share strip began (was 136) */
        private const val CARD_H = 172f
        private const val TITLE_GAP = 9f
        /** the clay colours (owner, 8 Dec 2026, design 5) */
        private val LIVE_INK = Color.parseColor("#2E1065")
        private val LIVE_SUB = Color.parseColor("#6B5B95")
        private val LIVE_DEEP = Color.parseColor("#5B21B6")
        private val GAME_INK = Color.parseColor("#831843")
        private val GAME_SUB = Color.parseColor("#9D5C7A")
        private val GAME_DEEP = Color.parseColor("#BE185D")
        private val DOT_GREEN = Color.parseColor("#22C55E")
        private const val PAD = """<svg viewBox="0 0 24 24"><path d="M7 7h10a5 5 0 0 1 5 5v1.5A3.5 3.5 0 0 1 18.5 17c-1 0-1.9-.5-2.6-1.2L14.5 14h-5l-1.4 1.8A3.4 3.4 0 0 1 5.5 17 3.5 3.5 0 0 1 2 13.5V12a5 5 0 0 1 5-5z" fill="currentColor"/><path d="M7 10v4M5 12h4" stroke="#EC4899" stroke-width="1.6" stroke-linecap="round"/><circle cx="16" cy="11" r="1.1" fill="#EC4899"/><circle cx="18" cy="13" r="1.1" fill="#EC4899"/></svg>"""
        private const val MAX = 8
        private val NEON = Color.parseColor("#39FF88")
        /** the live card's colour: exactly the purple of the owner's picture (7 Dec 2026) */
        private val LIVE_PURPLE = Color.parseColor("#8A42FE")
        /** the game card's colour: exactly the pink of the owner's second picture (7 Dec 2026) */
        private val GAME_PINK = Color.parseColor("#FF3CA4")
        private val NEON_TEXT = Color.parseColor("#5CFF9F")
    }
}
