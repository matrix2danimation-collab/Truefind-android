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
 * starts that lounge (Go Live, filled in), everyone else sees the live rooms. "See all" opens every live Audio Room.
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
        addView(HD.head(ctx, m, "Video Lounges", View(ctx), 0f, 0f, 1.5f) { go("/live?m=audio") }, LayoutParams(-1, -2).apply { topMargin = -m.pi(3f) })
        val scroller = StretchRow(ctx).apply {
            clipChildren = false; clipToPadding = false
            isHorizontalScrollBarEnabled = false
            setPadding(m.pi(8f), m.pi(4f), m.pi(8f), m.pi(10f))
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
        col.addView(title(r.optString("name").ifBlank { "Audio Room" }), LayoutParams(-1, -2).apply { topMargin = m.pi(TITLE_GAP) })
        val sub = listOf(host.optString("name"), r.optString("language")).filter { it.isNotBlank() }.joinToString(" · ")
        col.addView(subLine(sub.ifEmpty { "Live now" }), LayoutParams(-1, -2).apply { topMargin = m.pi(2f) })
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
        Ui.pressable(card, 0.97f)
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
        col.addView(subLine(if (game) "Play together with someone online" else "Slow, easy talks for night owls"), LayoutParams(-1, -2).apply { topMargin = m.pi(2f) })
        col.addView(View(ctx), LayoutParams(-1, 0, 1f))
        val bottom = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        // the two lounges show different faces (talk: the first four, game: the next three)
        val mine = if (game) faces.drop(4).take(3) else faces.take(4)
        bottom.addView(faceStack(mine.map { "asset:$it" }, mine.size.coerceAtLeast(1), game), LayoutParams(-2, -2))
        // no room is live here yet, so there is no listener number to show (no made-up count): the pill invites instead
        bottom.addView(proofPill(if (canHost) "Start it" else "Open now", false), LayoutParams(-2, m.pi(24f)).apply { leftMargin = m.pi(8f) })
        bottom.addView(View(ctx), LayoutParams(0, 1, 1f))
        val open = { if (canHost) go("/live?golive=${if (game) "game" else "talk"}") else go("/live?m=audio") }
        bottom.addView(joinButton("Join", open), LayoutParams(-2, m.pi(32f)))
        col.addView(bottom, LayoutParams(-1, -2))
        card.addView(col, FrameLayout.LayoutParams(-1, -1))
        card.contentDescription = "$name. Join"
        card.setOnClickListener { open() }
        Ui.pressable(card, 0.97f)
        return card
    }

    /** the card itself: deep purple (the game room a little brighter), a thin neon-green edge, a soft ring in the corner */
    private fun shell(game: Boolean): FrameLayout {
        val ctx = context
        val cols = if (game) intArrayOf(Color.parseColor("#240A47"), Color.parseColor("#5B21B6"), Color.parseColor("#7C3AED"))
            else intArrayOf(Color.parseColor("#16072E"), Color.parseColor("#3B0F7A"), Color.parseColor("#5B21B6"))
        val f = FrameLayout(ctx).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, cols).apply {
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
        return f
    }

    /** LIVE ROOM / GAME ROOM pill ····· sound bars (moving while the room is live) */
    private fun topLine(game: Boolean, live: Boolean): View {
        val ctx = context
        val line = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val pill = LinearLayout(ctx).apply {
            orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            // (owner, 5 Dec 2026: GAME ROOM tag white-on-glass with a green dot; LIVE ROOM tag all red — red glass, red dot, red words)
            background = CssBox(if (game) Color.argb(36, 255, 255, 255) else Color.argb(46, 255, 59, 78), 999f)
            setPadding(m.pi(9f), m.pi(4f), m.pi(10f), m.pi(4f))
        }
        val dotCol = if (game) NEON else LIVE_RED
        pill.addView(if (live) PulseDot(ctx, dotCol) else View(ctx).apply { background = CssBox(dotCol, 3f * m.z) }, LayoutParams(m.pi(6f), m.pi(6f)))
        val tag = HD.tx(ctx, m, if (game) "GAME ROOM" else "LIVE ROOM", 10f, if (game) Color.WHITE else LIVE_RED, 900, .1f)
        pill.addView(tag, LayoutParams(-2, -2).apply { leftMargin = m.pi(6f) })
        line.addView(pill)
        // owner, 5 Dec 2026: LIVE ROOM blinks softly (the words and the dot fade a little and come back)
        if (!game && !Lite.reducedMotion) blink(pill)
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
    private fun subLine(s: String): View = HD.tx(context, m, s, 12.5f, Color.parseColor("#C4B5FD"), 600).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }

    /**
     * Join (owner, 5 Dec 2026, his pick "F4"): a flat pill of the seven rainbow colours (VIBGYOR, a little brightened so
     * they show on the purple card), slowly flowing; white bold word. Nothing outside the pill (no shadow, no 3D).
     * Inside it the shine takes turns: a big soft band runs forward (left → right), then a thin straight line comes
     * back (right → left), then the big one again …
     */
    private fun joinButton(label: String, onTap: () -> Unit): View {
        val ctx = context
        val box = FrameLayout(ctx).apply {
            background = CssBox(RAINBOW[0], 999f)
            clipToOutline = true
            outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
            minimumHeight = m.pi(32f)
            contentDescription = label
            setOnClickListener { onTap() }
        }
        box.addView(RainbowShine(ctx), FrameLayout.LayoutParams(-1, -1))
        box.addView(HD.tx(ctx, m, label, 13.5f, Color.WHITE, 900).apply {
            gravity = Gravity.CENTER
            setPadding(m.pi(18f), 0, m.pi(18f), 0)
            setShadowLayer(m.px(1f), 0f, m.px(.6f), Color.argb(72, 0, 0, 0))   // just enough to read on the yellow part
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }, FrameLayout.LayoutParams(-2, -1, Gravity.CENTER))
        Ui.pressable(box, 0.94f)
        return box
    }

    /** the flowing rainbow and the big-forward / thin-back shine (one loop = 1.6 s; the colours move one round in 2 s) */
    private inner class RainbowShine(ctx: Context) : LoopView(ctx, 1600) {
        private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()
        private val mx = android.graphics.Matrix()
        private var rainbow: android.graphics.LinearGradient? = null
        private var tileW = 0f
        private val cw = Color.argb(0, 255, 255, 255)
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            super.onSizeChanged(w, h, ow, oh)
            tileW = w * 3f
            rainbow = android.graphics.LinearGradient(0f, 0f, tileW, 0f, RAINBOW, null, android.graphics.Shader.TileMode.REPEAT)
            bg.shader = rainbow
        }
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            r.set(0f, 0f, w, h)
            val still = Lite.reducedMotion
            // the colours flow to the left, one whole round every 2 s
            val flow = if (still) 0f else (android.os.SystemClock.uptimeMillis() % 2000L) / 2000f
            mx.setTranslate(-flow * tileW, 0f); rainbow?.setLocalMatrix(mx)
            c.drawRoundRect(r, h / 2, h / 2, bg)
            if (still) return
            val dy = h * .45f   // the shine leans like the Celeb one
            // owner, 5 Dec 2026: "it sticks once after the shine, then starts suddenly" — no dead gap any more. The big
            // band glides forward over the first half, the thin line glides back over the second half; each eases in
            // and out (no sudden start or stop) and leaves the pill just as the next one comes in, so the loop never
            // stands still and never jumps.
            val half = if (t < .5f) t / .5f else (t - .5f) / .5f
            // mostly steady speed with a soft ease (a full ease would crawl while off the pill and read as a pause)
            val e = .6f * half + .4f * (0.5f - 0.5f * kotlin.math.cos(Math.PI * half).toFloat())
            val shader: android.graphics.Shader = if (t < .5f) {   // big band, forward
                val hw = .4f * w
                val cx = (-.4f + 1.8f * e) * w   // from just off the left to just off the right
                android.graphics.LinearGradient(cx - hw, h / 2 + dy, cx + hw, h / 2 - dy,
                    intArrayOf(cw, Color.argb(230, 255, 255, 255), Color.argb(140, 255, 255, 255), cw),
                    floatArrayOf(0f, .5f, .67f, 1f), android.graphics.Shader.TileMode.CLAMP)
            } else {   // thin straight line, back
                val hw = .05f * w
                val cx = (1.25f - 1.5f * e) * w
                android.graphics.LinearGradient(cx - hw, h / 2 + dy, cx + hw, h / 2 - dy,
                    intArrayOf(cw, Color.argb(242, 255, 255, 255), cw), null, android.graphics.Shader.TileMode.CLAMP)
            }
            p.shader = shader
            c.drawRoundRect(r, h / 2, h / 2, p)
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

    /** the neon dot that pulses on a live room's tag */
    private inner class PulseDot(ctx: Context, col: Int = NEON) : LoopView(ctx, 1400) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = col }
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
        private const val CARD_W = 270f
        /** owner, 5 Dec 2026 (Home polish): 23 % lower than before (178) so Online shows on the first screen */
        private const val CARD_H = 136f
        private const val TITLE_GAP = 9f
        private const val MAX = 8
        private val NEON = Color.parseColor("#39FF88")
        /** the LIVE ROOM tag's red (owner, 5 Dec 2026) */
        private val LIVE_RED = Color.parseColor("#FF4D5E")
        /** the Join button's seven rainbow colours (VIBGYOR, brightened), first and last the same so the flow has no seam */
        private val RAINBOW = intArrayOf(
            Color.parseColor("#B05CFF"), Color.parseColor("#6C5CFF"), Color.parseColor("#3D8BFF"), Color.parseColor("#22D36B"),
            Color.parseColor("#FFD93D"), Color.parseColor("#FF9A3D"), Color.parseColor("#FF4D6A"), Color.parseColor("#B05CFF"))
    }
}
