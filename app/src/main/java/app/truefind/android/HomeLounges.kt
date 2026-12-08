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
        // owner, 8 Dec 2026 (design 5 "Pastel Clay"): Late Night Talks, under it the game box, under that the coin strip —
        // one under the other, full width (no sideways row any more)
        row.setPadding(m.pi(8f), m.pi(4f), m.pi(8f), m.pi(12f))
        addView(row, LayoutParams(-1, -2).apply { topMargin = m.pi(5f) })
        // until the rooms are here: two shimmering cards of the cards' own size
        for (i in 0 until 2) row.addView(TfShimmer.Block(ctx, 22f * m.z), cardLp(i, if (i == 0) CARD_H else GAME_H))
    }

    private fun cardLp(i: Int, h: Float = CARD_H) = LayoutParams(-1, m.pi(h)).apply { if (i > 0) topMargin = m.pi(14f) }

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
        // (stacked one under the other there is room for two boxes: up to two live rooms; with none, Late Night Talks and the
        // game box; with one, that room and the game box)
        var i = 0
        val shown = rooms.take(2)
        shown.forEach { row.addView(roomCard(it), cardLp(i++)) }
        if (shown.isEmpty()) row.addView(lounge(false, canHost), cardLp(i++))
        // owner, 8 Dec 2026: the game box is small now (a short strip under Late Night Talks)
        if (shown.size < 2) row.addView(gameStrip(), cardLp(i++, GAME_H))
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
     * The game box, small (owner, 8 Dec 2026: "this small" — only as tall as its top part was — made nicely and with
     * motion): a short blush-pink clay strip with GAME ROOM, the two games' names and the line on the left; at its right
     * the pink clay bubble with the white game pad that sways as if being played, little hearts rising from behind it,
     * a small gold bubble floating, and the white Play pill under the pad. The whole strip opens the Games page.
     */
    private fun gameStrip(): View {
        val ctx = context
        val open = { go("/games") }
        val f = FrameLayout(ctx).apply {
            background = ClayBox(m.px(1f), GAME_R, Color.parseColor("#FFEDF3"), Color.parseColor("#FFC9DC"), Color.argb(46, 219, 39, 119), 8f, 11f)
            clipChildren = false; clipToPadding = false
        }
        // the moving picture, cut by the strip's round edge (the strip itself is not cut, so its soft shadow shows)
        f.addView(GamePlay(ctx).apply {
            clipToOutline = true
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(v: View, o: android.graphics.Outline) { o.setRoundRect(0, 0, v.width, v.height, m.px(GAME_R)) }
            }
        }, FrameLayout.LayoutParams(-1, -1))
        val col = LinearLayout(ctx).apply { orientation = VERTICAL }
        col.addView(topLine(true, false))
        val name = HD.tx(ctx, m, "Heart Chase & Mood Changer", 17f, GAME_INK, 900).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        // on a narrow phone the name gets a little smaller (down to 14) rather than being cut short
        val full = name.textSize
        name.addOnLayoutChangeListener { v, l, _, r, _, ol, _, or2, _ ->
            val tv = v as android.widget.TextView
            if (r - l == or2 - ol) return@addOnLayoutChangeListener
            val room = (r - l - tv.paddingLeft - tv.paddingRight).toFloat()
            if (room <= 0f) return@addOnLayoutChangeListener
            val need = Paint(tv.paint).apply { textSize = full }.measureText(tv.text.toString())
            val size = if (need <= room) full else maxOf(full * 14f / 17f, full * room / need)
            if (kotlin.math.abs(tv.textSize - size) > .5f) tv.post { tv.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size) }
        }
        col.addView(name, LayoutParams(-1, -2).apply { topMargin = m.pi(7f) })
        col.addView(subLine("Play together with someone online", true), LayoutParams(-1, -2).apply { topMargin = m.pi(2f) })
        f.addView(col, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL).apply { leftMargin = m.pi(16f); rightMargin = m.pi(GAME_SIDE) })
        // (owner, 7 Dec 2026: Play stays white, its word in the game box's deep pink)
        f.addView(playButton(open), FrameLayout.LayoutParams(m.pi(76f), m.pi(32f), Gravity.BOTTOM or Gravity.END).apply { rightMargin = m.pi(14f); bottomMargin = m.pi(12f) })
        f.contentDescription = "Heart Chase & Mood Changer. Play"
        f.setOnClickListener { open() }
        Ui.noPress(f)   // owner, 7 Dec 2026: no smooth press motion on the lounge boxes
        return f
    }

    /**
     * The small game box's moving picture (owner, 8 Dec 2026): the pink clay bubble breathes slowly, the white game pad on
     * it sways and bobs as if someone is playing (its soft shadow growing and shrinking under it), three little hearts
     * rise out from behind the pad and fade, and a small gold bubble floats at the bubble's upper left. One 7.2 s round —
     * the pad sways every 1.8 s, the hearts every 2.4 s, the bubble breathes every 3.6 s — so it joins up without a jump.
     * Drawn as one picture and only while it can be seen; with the phone's "Remove animations" it stands still. No shine.
     */
    private inner class GamePlay(ctx: Context) : LoopView(ctx, 7200) {
        private val pad = Svg.of(PAD)
        private val big = Paint(Paint.ANTI_ALIAS_FLAG); private val bigDeep = Paint(Paint.ANTI_ALIAS_FLAG); private val bigLight = Paint(Paint.ANTI_ALIAS_FLAG)
        private val gold = Paint(Paint.ANTI_ALIAS_FLAG); private val goldDeep = Paint(Paint.ANTI_ALIAS_FLAG); private val goldLight = Paint(Paint.ANTI_ALIAS_FLAG)
        private val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(157, 23, 77) }
        private val heart = Paint(Paint.ANTI_ALIAS_FLAG)
        private val heartPath = android.graphics.Path()
        private var bx = 0f; private var by = 0f; private var br = 0f   // the big bubble: middle and radius
        private var gx = 0f; private var gy = 0f; private var gr = 0f   // the gold bubble
        private var px = 0f; private var py = 0f; private var ps = 0f   // the pad: middle and size
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO; isClickable = false }

        private fun clay(fill: Paint, deep: Paint, light: Paint, cx: Float, cy: Float, r: Float, a: String, b: String) {
            val l = cx - r; val top = cy - r; val d = 2f * r
            fill.shader = android.graphics.LinearGradient(l, top, l + d, top + d, Color.parseColor(a), Color.parseColor(b), android.graphics.Shader.TileMode.CLAMP)
            deep.shader = android.graphics.RadialGradient(l + d * .78f, top + d * .82f, d * .55f, Color.argb(60, 40, 0, 60), Color.argb(0, 40, 0, 60), android.graphics.Shader.TileMode.CLAMP)
            light.shader = android.graphics.RadialGradient(l + d * .32f, top + d * .26f, d * .46f, Color.argb(170, 255, 255, 255), Color.argb(0, 255, 255, 255), android.graphics.Shader.TileMode.CLAMP)
        }

        private fun ball(c: Canvas, cx: Float, cy: Float, r: Float, f: Paint, d: Paint, l: Paint) {
            c.drawCircle(cx, cy, r, f); c.drawCircle(cx, cy, r, d); c.drawCircle(cx, cy, r, l)
        }

        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            super.onSizeChanged(w, h, ow, oh)
            val u = m.px(1f)
            // the bubble hangs off the top-right corner; the pad sits on it, above the Play pill; the gold bubble at its upper left
            br = 54f * u; bx = w - 42f * u; by = 40f * u
            ps = 50f * u; px = w - 52f * u; py = 30f * u
            gr = 9f * u; gx = w - 104f * u; gy = 17f * u
            clay(big, bigDeep, bigLight, bx, by, br, "#F9A8D4", "#EC4899")
            clay(gold, goldDeep, goldLight, gx, gy, gr, "#FDE68A", "#F59E0B")
            // a heart in a 1 × 1 box
            heartPath.reset()
            heartPath.moveTo(.5f, .9f)
            heartPath.cubicTo(.1f, .62f, 0f, .38f, .12f, .22f)
            heartPath.cubicTo(.24f, .06f, .44f, .1f, .5f, .26f)
            heartPath.cubicTo(.56f, .1f, .76f, .06f, .88f, .22f)
            heartPath.cubicTo(1f, .38f, .9f, .62f, .5f, .9f)
            heartPath.close()
        }

        override fun onDraw(c: Canvas) {
            if (width == 0) return
            val u = m.px(1f)
            val still = Lite.reducedMotion
            val sec = if (still) .45f else t * 7.2f   // seconds into the round
            fun wave(period: Float, shift: Float = 0f) = sin(2.0 * Math.PI * (sec / period + shift)).toFloat()
            // the big bubble breathes: 3 % bigger and back, every 3.6 s
            val k = 1f + .03f * (.5f + .5f * wave(3.6f))
            c.save(); c.scale(k, k, bx, by); ball(c, bx, by, br, big, bigDeep, bigLight); c.restore()
            // the gold bubble floats up and down 3 dp, every 2.4 s
            ball(c, gx, gy + 3f * u * wave(2.4f, .25f), gr, gold, goldDeep, goldLight)
            // three little hearts rise out from behind the pad and fade: one every 0.8 s, each 2.4 s long
            if (!still) for (i in 0 until 3) {
                val p = ((sec + i * .8f) / 2.4f) % 1f
                val a = sin(Math.PI * p).toFloat()   // 0 → 1 → 0
                val size = (9f + 2f * (i % 2)) * u * (.65f + .45f * p)
                val x = px + HX[i] * u + 3f * u * sin(2.0 * Math.PI * (p + i * .3)).toFloat()
                val y = py + 4f * u - 34f * u * p
                heart.color = if (i == 1) Color.rgb(255, 228, 241) else Color.WHITE
                heart.alpha = (235 * a).toInt()
                c.save(); c.translate(x - size / 2f, y - size / 2f); c.scale(size, size); c.drawPath(heartPath, heart); c.restore()
            }
            // the pad sways (±7°, every 1.8 s) and bobs (2 dp, every 0.9 s) as if being played; its shadow shrinks as it lifts
            val lf = if (still) 0f else .5f + .5f * wave(.9f)
            val tilt = if (still) 0f else 7f * wave(1.8f)
            shade.alpha = (44f - 16f * lf).toInt()
            val sw = ps * .3f * (1f - .15f * lf)
            c.drawOval(px - sw, py + 12.5f * u, px + sw, py + 16.5f * u, shade)
            c.save()
            c.translate(px, py - 2f * u * lf)
            c.rotate(tilt)
            pad.draw(c, -ps / 2f, -ps / 2f, ps, ps, Color.WHITE)
            c.restore()
        }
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
        private const val CARD_W = 300f
        /** owner, 7 Dec 2026 night: the lounge boxes taller again, down to where the Share strip began (was 136) */
        private const val CARD_H = 172f
        private const val TITLE_GAP = 9f
        /** the small game box (owner, 8 Dec 2026): its height, its round corners and the room kept at its right for the bubble */
        private const val GAME_H = 100f
        private const val GAME_R = 24f
        private const val GAME_SIDE = 102f
        /** where the three hearts rise, across from the pad's middle (dp) */
        private val HX = floatArrayOf(-23f, 22f, -2f)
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
