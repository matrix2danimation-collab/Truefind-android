package app.truefind.android.games

import app.truefind.android.showLabel
import app.truefind.android.R

import androidx.core.graphics.drawable.toDrawable

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Shader
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import app.truefind.android.GamePad
import app.truefind.android.T36
import app.truefind.android.Ui

/** "More games coming soon" (Quiz · Banter · Deep) is hidden until these games are made — a store
 *  build should not show games that can't be played. true = show it again (same switch as Games.jsx). */
private const val SHOW_SOON_GAMES = false

/** Native Games page — port of Games.jsx (header, Top Games card, the four games, coming soon). */
@SuppressLint("ViewConstructor")
class GamesHub(ctx: Context, layer: GamesLayer) : GameScreen(ctx, layer) {
    private object TG {
        val ink = G.c("#0d1a3a"); val dark = G.c("#091125"); val purple = G.c("#5430f4"); val vivid = G.c("#5d3af9")
        val sub = G.c("#5e6a85"); val soft = G.c("#77839e")
    }
    private val btnGrad = listOf<CssBg.Layer>(CssBg.Linear(180f, intArrayOf(G.c("#603efb"), G.c("#472eb7"))))
    /** Play now: one flat purple, no shine, no round dot (owner, 3 Dec: simple buttons, option B) */
    private val playPurple = G.c("#5b3de6")

    private class Live(val key: String, val title: String, val sub: String, val tags: List<Pair<String, String>>, val art: String, val shadow: List<Svg.Shadow>, val bgFrom: String, val bgTo: String)

    private val live = listOf(
        Live("heart-chase", "Heart Chase Boxes", "4 secret boxes, dhoondo pehle", listOf("Users" to "1 vs 1", "Timer" to "15 sec turns"), HubArt.heart, HubArt.heartShadow, "#fff8fc", "#fbe9f6"),
        Live("mood-changer", "Mood Changer", "Mood share karo, baat karo", listOf("Users" to "1 vs 1", "Mic" to "Voice call"), HubArt.mood, HubArt.moodShadow, "#f9f8ff", "#ebe6ff"),
        // ClueMe is off the Games page (owner, 1 Dec: only the first two games); its screens stay in the app.
        // Dress Code was removed from the app completely (owner, 7 Dec 2026).
        // Live("clue-me", "ClueMe", "Clue do, naam bujhao", listOf("Users" to "1 vs 1", "Timer" to "${NameGuess.ROUND_SECONDS} sec rounds"), HubArt.clue, HubArt.clueShadow, "#f9f8ff", "#eeeaff"),
    )

    private val toast: Toast
    private var sheet: Sheet? = null
    private var shown = false

    // ───────── the round Games button's opening (GamesIntro, owner 1 Dec) ─────────
    // The white page covers this page while the pad wiggles; then the pad flies into the Top Games card and sticks where the
    // card's own pad is, the card grows in around it, and the game cards come up from the bottom one by one.
    private lateinit var scrollView: View
    private lateinit var topCardView: View
    private lateinit var padView: SvgView
    private val gameCards = ArrayList<View>()
    private val cardPadShadow = listOf(Svg.Shadow(GamePad.CARD_SHADOW, 0f, 10f, 8.2f, G.c("#0b1632"), 0.45f))
    private val cardAt = IntArray(2)
    private var anchored = false


    // each game's Play button word ("Play · 20 coins" for a boy — see paintPlay)
    private val playLabels = mutableMapOf<String, Pair<TextView, View>>()
    // "No match? All 20 coins come back" under the cards — a boy's only (girls play free)
    private lateinit var trust: View
    private lateinit var trustT: TextView
    init {
        // owner, 8 Dec 2026: Games page in design P8 "Aurora" (picked from the 12 premium options): soft lavender with a pink
        // and a sky light at the top, an aurora Top Games banner and white game cards with an aurora edge
        background = CssBg(0f, listOf(
            CssBg.Radial(0.22f, 0.066f, 0.46f, 0.175f, intArrayOf(G.ca("#FBCFE8", 0.8f), G.ca("#FBCFE8", 0f))),
            CssBg.Radial(0.874f, 0.098f, 0.39f, 0.164f, intArrayOf(G.ca("#BAE6FD", 0.8f), G.ca("#BAE6FD", 0f))),
        ), fill = G.c("#F6F4FF"))


        val scroll = scrollPage(ctx)
        scrollView = scroll
        val col = G.vbox(ctx)
        col.pad(0f, 0f, 0f, 34f)
        scroll.addView(col, FrameLayout.LayoutParams(G.MATCH, G.WRAP))
        addView(scroll, FrameLayout.LayoutParams(G.MATCH, G.MATCH))

        // ── header: only Back (owner, 3 Dec: no "True Find" name and no wallet coins on the Games page) ──
        val header = FrameLayout(ctx)
        header.pad(16f, 10f, 16f, 0f)
        val back = FrameLayout(ctx).apply {
            background = G.oval(Color.WHITE, G.c("#ECE6FB"), 1f)
            G.shadow(this, 3f, G.ca("#3C288C", 0.35f))
            contentDescription = "Back"
            addView(G.icon(ctx, "ChevronLeft", P8.ink, 22f, 2.4f), FrameLayout.LayoutParams(G.dpi(22f), G.dpi(22f), Gravity.CENTER))
        }
        G.click(back, 0.97f) { layer.back() }
        header.addView(back, FrameLayout.LayoutParams(G.dpi(40f), G.dpi(40f), Gravity.START or Gravity.CENTER_VERTICAL))

        col.addView(header, G.lp(G.MATCH, G.WRAP))

        // ── premium card: Top Games ──
        topCardView = topCard(ctx)
        col.addView(topCardView, G.lp(G.MATCH, G.WRAP).m(16f, 14f, 16f, 0f))

        // ── Play now ──
        col.addView(G.hbox(ctx).apply {
            addView(P8.t(ctx, "Play now", 20f, P8.ink, Ui.black), G.lpw(1f))
            addView(P8.t(ctx, "${live.size} games", 13f, P8.violet, Ui.black))
        }, G.lp(G.MATCH, G.WRAP).m(16f, 24f, 16f, 0f))
        val cards = G.vbox(ctx, 14f)
        live.forEachIndexed { i, g -> cards.addView(gameCard(ctx, g, i).also { gameCards.add(it) }, G.lp(G.MATCH, G.WRAP)) }
        col.addView(cards, G.lp(G.MATCH, G.WRAP).m(16f, 12f, 16f, 0f))
        trustT = P8.t(ctx, "", 12f, P8.sub, Ui.bold)
        trust = G.hbox(ctx, 6f, Gravity.CENTER).apply {
            addView(G.icon(ctx, "ShieldCheck", P8.violet, 15f, 2.2f), LinearLayout.LayoutParams(G.dpi(15f), G.dpi(15f)))
            addView(trustT)
            visibility = View.GONE
        }
        col.addView(trust, G.lp(G.MATCH, G.WRAP).m(16f, 20f, 16f, 0f))

        // ── More games coming soon (hidden for now: SHOW_SOON_GAMES) ──
        if (SHOW_SOON_GAMES) {
            col.addView(sectionTitle(ctx, G.icon(ctx, "Hourglass", TG.vivid, 19f, 2.3f), 19f, 19f, "More games coming soon"), G.lp(G.MATCH, G.WRAP).m(18f, 24f, 18f, 0f))
            val soon = G.hbox(ctx, 10f, Gravity.TOP)
            listOf(Triple("Quiz", "Fun first-call questions", HubArt.soonCrush to (34f to 30f)),
                Triple("Banter", "Playful and friendly", HubArt.soonFlirty to (26f to 32f)),
                Triple("Deep", "Real talk, real you", HubArt.soonDeep to (32f to 32f))).forEachIndexed { i, (t, s, art) ->
                soon.addView(soonTile(ctx, t, s, art.first, art.second.first, art.second.second, i), G.lpw(1f))
            }
            col.addView(soon, G.lp(G.MATCH, G.WRAP).m(14f, 12f, 14f, 0f))
        }

        toast = Toast(this, G.round(G.ca("#0d1939", 0.92f), 99f), Color.WHITE, 14.5f, false, 24f).padding(18f, 11f, 18f, 11f)
    }

    /** before the white page goes: the top of the page, the card and the game cards hidden (they come in with the pad) */
    fun introPrepare() {
        scrollView.scrollTo(0, 0)
        anchored = false
        topCardView.animate().cancel(); topCardView.alpha = 0f; topCardView.translationY = 0f; topCardView.scaleX = 1f; topCardView.scaleY = 1f
        // the card fades in as one finished picture: faded part by part, its glows and shines would show as pale boxes
        topCardView.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        cardLayered = true
        padView.alpha = 0f
        // the game cards wait below the screen (not faded: a fading card showed pale boxes behind its button and picture)
        val far = (rootView?.height ?: 0).let { if (it > 0) it * 1.5f else G.dp(2000f) }
        for (c in gameCards) { c.animate().cancel(); c.alpha = 1f; c.translationY = far }
    }
    private var cardLayered = false
    private val cardLoc = IntArray(2)

    /** the landing pad pushes the card down by [px] (it springs back): GamesIntro moves its pad by the same */
    fun introDip(px: Float) { topCardView.translationY = px }

    /**
     * Where the card's pad is now, in the window: [out] = centre x, centre y, the pad's width (all px) and its turn (degrees).
     * The card's place is read once (before the card grows in); the pad's own float is followed every frame.
     */
    fun introTarget(out: FloatArray): Boolean {
        val v = padView
        if (!v.isAttachedToWindow || v.width == 0 || v.height == 0) return false
        if (!anchored) {
            (v.parent as? View ?: return false).getLocationInWindow(cardAt)
            anchored = true
            // its picture is drawn now, while it is hidden, so it is there the moment the flying pad lands
            Svg.bitmapAsync(GamePad.CARD, v.width, v.height, GamePad.CARD_VB_W, cardPadShadow) { }
        }
        val m = minOf(v.width / GamePad.CARD_VB_W, v.height / GamePad.CARD_VB_H)
        val ox = (v.width - GamePad.CARD_VB_W * m) / 2f; val oy = (v.height - GamePad.CARD_VB_H * m) / 2f
        // the pad's centre inside the picture (viewBox units → px), then turned with the view around its middle
        val px = ox + (GamePad.CARD_PAD_X + GamePad.VB_W / 2f * GamePad.CARD_PAD_S - GamePad.CARD_VB_X) * m - v.width / 2f
        val py = oy + (GamePad.CARD_PAD_Y + GamePad.VB_H / 2f * GamePad.CARD_PAD_S - GamePad.CARD_VB_Y) * m - v.height / 2f
        val r = Math.toRadians(v.rotation.toDouble())
        val rx = (px * Math.cos(r) - py * Math.sin(r)).toFloat(); val ry = (px * Math.sin(r) + py * Math.cos(r)).toFloat()
        out[0] = cardAt[0] + v.left + v.width / 2f + v.translationX + rx
        out[1] = cardAt[1] + v.top + v.height / 2f + v.translationY + ry
        out[2] = GamePad.VB_W * GamePad.CARD_PAD_S * m
        out[3] = v.rotation
        return true
    }

    /** the card grows in around the landing pad: [p] 0..1 (it turns around the pad, so the pad's place never moves) */
    fun introCard(p: Float) {
        val c = topCardView
        c.pivotX = padView.left + padView.width / 2f
        c.pivotY = padView.top + padView.height / 2f
        c.alpha = p
        val s = 0.9f + 0.1f * p
        c.scaleX = s; c.scaleY = s
        if (p >= 1f && cardLayered) { cardLayered = false; c.setLayerType(View.LAYER_TYPE_NONE, null) }
    }

    /** the flying pad has landed: the card's own pad takes over (the same picture) */
    fun introPadShow() { padView.alpha = 1f }

    /**
     * The game cards come up from the bottom one by one (130 ms apart, 600 ms each), each from below the screen.
     * [film]: the test film moves them itself with [introCardsAt] (the same way), frame by frame.
     */
    fun introCards(film: Boolean = false) {
        val h = (rootView?.height ?: height).toFloat().takeIf { it > 0f } ?: G.dp(800f)
        cardFrom.clear()
        gameCards.forEachIndexed { i, c ->
            c.animate().cancel()
            c.alpha = 1f
            // where its top is without the move (the page is at its top), so it starts just under the screen's bottom
            c.getLocationInWindow(cardLoc)
            val top = cardLoc[1] - c.translationY
            c.translationY = maxOf(h * (0.63f - 0.08f * minOf(i, 3)), h - top + G.dp(8f))
            cardFrom.add(c.translationY)
            if (!film) c.animate().translationY(0f).setStartDelay(130L * i).setDuration(600).setInterpolator(cardEase).start()
        }
    }
    private val cardFrom = ArrayList<Float>()
    private val cardEase = android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f)

    /** test film only: the game cards [ms] after they began to come up (as [introCards] moves them) */
    fun introCardsAt(ms: Float) {
        gameCards.forEachIndexed { i, c ->
            val u = ((ms - 130f * i) / 600f).coerceIn(0f, 1f)
            c.translationY = cardFrom.getOrElse(i) { 0f } * (1f - cardEase.getInterpolation(u))
        }
    }

    /** the opening was cut short (Back, the page left): everything as it normally is */
    fun introReset() {
        topCardView.alpha = 1f; topCardView.scaleX = 1f; topCardView.scaleY = 1f; topCardView.translationY = 0f
        if (cardLayered) { cardLayered = false; topCardView.setLayerType(View.LAYER_TYPE_NONE, null) }
        padView.alpha = 1f
        for (c in gameCards) { c.animate().cancel(); c.alpha = 1f; c.translationY = 0f }
    }

    fun onShown(v: Boolean) { shown = v }

    fun note(msg: String) = toast.show(msg, 3200)

    // ── Heart Chase's Play button tells the boy the entry before he taps (the game starts at once) ──
    private fun paintPlay(key: String) {
        val (t, box) = playLabels[key] ?: return
        val label = GamePrice.label(context, key)
        t.text = label
        box.contentDescription = label
        if (::trust.isInitialized) {
            val e = maxOf(GamePrice.entry(context, "heart-chase"), GamePrice.entry(context, "mood-changer"))
            trustT.showLabel(R.string.label_games_hub_no_match_all_coins_come_back, e)
            trust.visibility = if (e > 0) View.VISIBLE else View.GONE
        }
    }
    /** Asks the game who this member is and what a game costs (read only), so the button is right even the first time. */
    private fun loadPrice(key: String) {
        val fn = when (key) { "heart-chase" -> "heartChase"; "mood-changer" -> "moodChanger"; else -> return }
        GameApi.call(fn, org.json.JSONObject().put("action", "enter")) { r ->
            if (!r.ok) return@call
            GamePrice.remember(context, key, r.data)
            paintPlay(key)
        }
    }

    override fun onBack(): Boolean {
        sheet?.let { if (it.isOpen) { it.close(); return true } }
        return false
    }

    // ───────── parts ─────────
    private fun sectionTitle(ctx: Context, icon: View, w: Float, h: Float, label: String): View {
        val row = G.hbox(ctx, 9f)
        row.addView(icon, LinearLayout.LayoutParams(G.dpi(w), G.dpi(h)))
        row.addView(G.text(ctx, label, 18f, TG.dark).lineH(1.1f))
        return row
    }

    /** Design P8 "Aurora" (owner, 8 Dec 2026, from the 12 premium options): an aurora Top Games banner (pink → violet → sky)
     *  with a frosted band under white chips, and white game cards with a 5 dp aurora edge, the game's picture in its own
     *  soft light and a Play button in the same aurora (Heart Chase pink, Mood Changer violet → sky). The white pad still
     *  sits top-right in the banner (the opening lands there). */
    private object P8 {
        val ink = G.c("#141B3D"); val sub = G.c("#6B6F8E"); val violet = G.c("#8B5CF6"); val neon = G.c("#39FF88")
        val hc = intArrayOf(G.c("#FF8FC6"), G.c("#EC407A")); val mc = intArrayOf(G.c("#A78BFA"), G.c("#38BDF8"))
        fun t(ctx: Context, s: String, size: Float, color: Int, face: android.graphics.Typeface, ls: Float = 0f): TextView =
            G.text(ctx, s, size, color).lineH(1.25f).apply { typeface = face; if (ls != 0f) letterSpacing = ls; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        /** GAME ZONE on the banner: white glass, a green dot */
        fun pill(ctx: Context, label: String): View = G.hbox(ctx, 6f).apply {
            background = G.round(G.ca("#ffffff", 0.22f), 99f, G.ca("#ffffff", 0.3f), 1f)
            pad(9f, 0f, 10f, 0f)
            addView(View(ctx).apply { background = G.oval(neon) }, LinearLayout.LayoutParams(G.dpi(6f), G.dpi(6f)))
            addView(t(ctx, label, 10f, Color.WHITE, Ui.black, 0.1f))
        }
        /** a white chip on the banner's frosted band */
        fun chip(ctx: Context, ic: String, label: String): View = G.hbox(ctx, 6f).apply {
            background = G.round(G.ca("#ffffff", 0.88f), 99f, G.ca("#ffffff", 0.95f), 1f)
            G.shadow(this, 2f, G.ca("#5A3CB4", 0.45f))
            pad(9f, 0f, 11f, 0f)
            addView(G.icon(ctx, ic, violet, 14f, 2.3f), LinearLayout.LayoutParams(G.dpi(14f), G.dpi(14f)))
            addView(t(ctx, label, 11.5f, ink, Ui.bold))
        }
        /** a soft lilac chip on a white game card */
        fun lchip(ctx: Context, ic: String, label: String): View = G.hbox(ctx, 5f).apply {
            background = G.round(G.c("#F3F0FF"), 99f)
            pad(8f, 0f, 10f, 0f)
            addView(G.icon(ctx, ic, G.c("#6C4BFF"), 13f, 2.3f), LinearLayout.LayoutParams(G.dpi(13f), G.dpi(13f)))
            addView(t(ctx, label, 11f, G.c("#4B33C9"), Ui.bold))
        }
    }

    private fun topCard(ctx: Context): View {
        val card = PctFrame(ctx)
        // the aurora, and along the bottom the frosted band the chips sit on (edge to edge; the card's round outline clips it)
        card.background = android.graphics.drawable.LayerDrawable(arrayOf(CssBg(26f, listOf(
            CssBg.Linear(120f, intArrayOf(G.c("#FF8FC6"), G.c("#A78BFA"), G.c("#7DD3FC")), floatArrayOf(0f, 0.5f, 1f)),
            CssBg.Radial(0.18f, 0.93f, 0.34f, 0.64f, intArrayOf(G.ca("#FF5CA8", 0.35f), G.ca("#FF5CA8", 0f))),
            CssBg.Radial(0.84f, 0.39f, 0.32f, 0.59f, intArrayOf(G.ca("#ffffff", 0.45f), G.ca("#ffffff", 0f))),
        )), G.ca("#ffffff", 0.14f).toDrawable())).apply {
            setLayerGravity(1, Gravity.BOTTOM or Gravity.FILL_HORIZONTAL)
            setLayerHeight(1, G.dpi(64f))
        }
        G.shadow(card, 12f, G.ca("#A78BFA", 0.7f), 26f)
        card.clipChildren = true
        card.clipToOutline = true
        card.pad(16f, 16f, 16f, 16f)
        rise(card, 0)

        // the floating game pad — the white pad of the round Games button (the opening's pad flies in and sticks right here)
        val pad = SvgView(ctx, GamePad.CARD, GamePad.CARD_VB_W, GamePad.CARD_VB_H).apply { shadows = cardPadShadow }
        padView = pad
        card.place(pad, PctFrame.Spec(widthFrac = 0.46f, maxWdp = 176f, rightDp = 8f, topDp = 12f), FrameLayout.LayoutParams(G.dpi(100f), G.WRAP))
        float(pad)

        val col = G.vbox(ctx)
        col.addView(P8.pill(ctx, "GAME ZONE"), LinearLayout.LayoutParams(G.WRAP, G.dpi(22f)))
        col.addView(P8.t(ctx, "Top Games", 30f, Color.WHITE, Ui.black), G.lp(G.WRAP, G.WRAP).m(t = 10f))
        col.addView(P8.t(ctx, "Play together on call", 13f, G.ca("#ffffff", 0.92f), Ui.bold), G.lp(G.WRAP, G.WRAP).m(t = 2f))
        val chips = G.hbox(ctx, 8f)
        listOf("Mic" to "On call", "Timer" to "Quick rounds", "Trophy" to "Score & win").forEach { (ic, t) ->
            chips.addView(P8.chip(ctx, ic, t), LinearLayout.LayoutParams(G.WRAP, G.dpi(30f)))
        }
        col.addView(chips, G.lp(G.WRAP, G.WRAP).m(t = 46f))
        card.addView(col, FrameLayout.LayoutParams(G.MATCH, G.WRAP))
        return card
    }

    private fun gameCard(ctx: Context, g: Live, i: Int): View {
        val heart = g.key == "heart-chase"
        val aurora = if (heart) P8.hc else P8.mc
        val card = FrameLayout(ctx)
        card.minimumHeight = G.dpi(166f)
        card.background = CssBg(24f, listOf(CssBg.Radial(0.78f, 0.5f, 0.26f, 0.56f, intArrayOf(G.ca("#E9D5FF", 0.8f), G.ca("#E9D5FF", 0f)))),
            fill = Color.WHITE, border = G.c("#EEE9FB"), borderDp = 1f)
        G.shadow(card, 8f, G.ca("#7C5CDC", 0.4f), 24f)
        card.clipToOutline = true
        card.contentDescription = "Play ${g.title}. ${g.sub}. ${g.tags.joinToString(", ") { it.second }}"
        // the aurora edge along the top
        card.addView(View(ctx).apply { background = CssBg(0f, listOf(CssBg.Linear(120f, aurora))); importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO },
            FrameLayout.LayoutParams(G.MATCH, G.dpi(5f), Gravity.TOP))

        // the game's picture in its own soft light, at the right
        val art = SvgView(ctx, g.art, 150f, 130f).apply { shadows = g.shadow }
        card.addView(art, FrameLayout.LayoutParams(G.dpi(142f), G.dpi(123f), Gravity.END or Gravity.TOP).apply { topMargin = G.dpi(18f); rightMargin = G.dpi(12f) })

        val col = G.vbox(ctx)
        col.pad(16f, 22f, 16f, 16f)
        col.addView(P8.t(ctx, g.title, 19f, P8.ink, Ui.black))
        col.addView(P8.t(ctx, g.sub, 12.5f, P8.sub, Ui.medium), G.lp(G.WRAP, G.WRAP).m(t = 3f))
        val chips = G.hbox(ctx, 6f)
        chips.addView(P8.lchip(ctx, "Users", "1 vs 1"), LinearLayout.LayoutParams(G.WRAP, G.dpi(24f)))
        g.tags.lastOrNull()?.let { (ic, t) -> chips.addView(P8.lchip(ctx, ic, t), LinearLayout.LayoutParams(G.WRAP, G.dpi(24f))) }
        col.addView(chips, G.lp(G.WRAP, G.WRAP).m(t = 9f))
        val play = G.hbox(ctx, 6f, Gravity.CENTER).apply {
            background = CssBg(18f, listOf(CssBg.Linear(120f, aurora)))
            G.shadow(this, 6f, G.ca("#A78BFA", 0.8f), 18f)
            pad(14f, 0f, 16f, 0f)
            contentDescription = "Play now"
        }
        play.addView(G.icon(ctx, "Play", Color.WHITE, 12f, 0f, Color.WHITE), LinearLayout.LayoutParams(G.dpi(12f), G.dpi(12f)))
        val playT = P8.t(ctx, "Play now", 13.5f, Color.WHITE, Ui.black)
        play.addView(playT)
        G.click(play, 0.96f) { openGame(g.key) }
        playLabels[g.key] = playT to play
        paintPlay(g.key)
        post { loadPrice(g.key) }
        col.addView(play, G.lp(G.WRAP, G.dpi(36f)).m(t = 14f))
        card.addView(col, FrameLayout.LayoutParams(G.MATCH, G.WRAP))

        G.click(card, 0.97f) { openGame(g.key) }
        rise(card, 120L + i * 80L, 12f, 450)
        return card
    }

    private fun soonTile(ctx: Context, title: String, sub: String, art: String, vbW: Float, vbH: Float, i: Int): View {
        val tile = FrameLayout(ctx)
        tile.background = CssBg(18f, listOf(CssBg.Linear(165f, intArrayOf(G.c("#f6f4ff"), G.c("#ede9ff")))), border = Color.WHITE, borderDp = 3f)
        tile.foreground = inset(CssBg(15f, emptyList(), border = G.c("#e7e2ff"), borderDp = 1.5f), 3f)
        G.shadow(tile, 4f, G.c("#5b3be8"), 18f)
        tile.contentDescription = "$title, coming soon. $sub"
        val col = G.vbox(ctx, 0f, Gravity.CENTER_HORIZONTAL)
        col.pad(8f, 18f, 8f, 13f)
        val h = if (vbH >= 32f) 32f else 31f
        col.addView(FrameLayout(ctx).apply {
            addView(SvgView(ctx, art, vbW, vbH), FrameLayout.LayoutParams((G.dp(h) * vbW / vbH).toInt(), G.dpi(h), Gravity.CENTER))
        }, G.lp(G.MATCH, G.dpi(34f)).m(t = 6f))
        col.addView(G.text(ctx, title, 15f, TG.ink).lineH(1.1f).apply { gravity = Gravity.CENTER }, G.lp(G.WRAP, G.WRAP).m(t = 8f))
        col.addView(G.text(ctx, sub, 11.5f, TG.soft, bold = false).lineH(1.3f).apply { gravity = Gravity.CENTER }, G.lp(G.WRAP, G.WRAP).m(t = 4f))
        tile.addView(col, FrameLayout.LayoutParams(G.MATCH, G.WRAP))
        val badge = G.hbox(ctx, 3f)
        badge.addView(G.icon(ctx, "Lock", G.c("#9d87ff"), 9f, 2.8f))
        badge.addView(G.text(ctx, "SOON", 9.5f, G.c("#9d87ff")).lineH(1f).apply { letterSpacing = 0.06f })
        tile.addView(badge, FrameLayout.LayoutParams(G.WRAP, G.WRAP, Gravity.TOP or Gravity.END).m(t = 7f, r = 8f))
        G.click(tile, 0.97f) { toast.show("$title is coming soon!", 2400) }
        rise(tile, 300L + i * 60L, 12f, 450)
        return tile
    }

    fun showClueSheet() = openClueSheet()

    private fun openGame(key: String) {
        when (key) {
            "clue-me" -> openClueSheet()
            else -> layer.open(key)
        }
    }

    // ───────── ClueMe sheet: example, rules, one phone / two phones ─────────
    private fun openClueSheet() {
        if (sheet?.isOpen == true) return
        val ctx = context
        val s = Sheet(this, CssBg(floatArrayOf(26f, 26f, 0f, 0f), emptyList(), fill = Color.WHITE), G.ca("#0B1631", 0.45f), 18f, 10f, 18f, 20f, 0f)
        sheet = s
        val p = s.panel
        // grip + title row, and the round close button 12 px from the sheet's top and right edge (web: absolute,
        // right 12, top 12 of the sheet). This top part spans the whole sheet, its padding included, so the
        // button is neither cut off nor out of reach of a tap.
        p.clipToPadding = false
        val top = FrameLayout(ctx)
        val topCol = G.vbox(ctx).apply { pad(18f, 10f, 18f, 0f) }
        topCol.addView(View(ctx).apply { background = G.round(G.c("#d2c8ff"), 2f) }, LinearLayout.LayoutParams(G.dpi(40f), G.dpi(4f)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = G.dpi(14f) })
        val row = G.hbox(ctx, 14f)
        row.pad(0f, 0f, 40f, 0f)
        val box = FrameLayout(ctx).apply {
            background = CssBg(18f, listOf(CssBg.Linear(160f, intArrayOf(G.c("#8569ff"), G.c("#5d3af9"), G.c("#492ad4")), floatArrayOf(0f, 0.55f, 1f))))
            G.shadow(this, 6f, G.c("#4a2ec2"), 18f)
            addView(ImageView(ctx).apply { setImageDrawable(SvgDrawable(HubArt.clueIcon, 34f)) }, FrameLayout.LayoutParams(G.dpi(34f), G.dpi(34f), Gravity.CENTER))
        }
        row.addView(box, LinearLayout.LayoutParams(G.dpi(62f), G.dpi(62f)))
        val tcol = G.vbox(ctx)
        tcol.addView(G.text(ctx, "ClueMe", 25f, TG.ink).lineH(1.1f))
        tcol.addView(G.text(ctx, "Clue do, naam bujhao · 1 vs 1", 14.5f, TG.sub, bold = false).lineH(1.3f), G.lp(G.WRAP, G.WRAP).m(t = 4f))
        row.addView(tcol, G.lpw(1f))
        topCol.addView(row, G.lp(G.MATCH, G.WRAP))
        top.addView(topCol, FrameLayout.LayoutParams(G.MATCH, G.WRAP))
        val close = FrameLayout(ctx).apply {
            background = G.oval(G.c("#efecff"))
            contentDescription = "Close"
            addView(G.icon(ctx, "X", G.c("#49587b"), 18f, 2.2f), FrameLayout.LayoutParams(G.dpi(18f), G.dpi(18f), Gravity.CENTER))
        }
        G.click(close, 0.97f) { s.close() }
        top.addView(close, FrameLayout.LayoutParams(G.dpi(34f), G.dpi(34f), Gravity.END or Gravity.TOP).m(t = 12f, r = 12f))
        p.addView(top, G.lp(G.MATCH, G.WRAP).m(l = -18f, t = -10f, r = -18f))

        val ex = G.vbox(ctx).apply {
            background = CssBg(16f, listOf(CssBg.Linear(180f, intArrayOf(G.c("#f8f7ff"), G.c("#efecff")))), border = G.c("#e6e0ff"), borderDp = 1.5f)
            pad(15f, 13f, 15f, 13f)
        }
        ex.addView(G.text(ctx, "EXAMPLE", 11.5f, TG.vivid).apply { letterSpacing = 0.1f })
        val exText = SpannableStringBuilder()
        exText.append("पंखा · Fan"); exText.setSpan(ForegroundColorSpan(TG.ink), 0, exText.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        exText.setSpan(StyleSpan(android.graphics.Typeface.BOLD), 0, exText.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        exText.append(" ")
        val a = exText.length; exText.append("→"); exText.setSpan(ForegroundColorSpan(TG.vivid), a, exText.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        exText.append(" Chhat par lagta hai, ghoomta rehta hai, garmi me sabse zaroori.")
        ex.addView(G.text(ctx, exText, 15f, G.c("#3d4863"), bold = false).lineH(1.45f), G.lp(G.MATCH, G.WRAP).m(t = 5f))
        p.addView(ex, G.lp(G.MATCH, G.WRAP).m(t = 16f))

        p.addView(G.text(ctx, "Rules", 16.5f, TG.dark), G.lp(G.WRAP, G.WRAP).m(t = 18f, b = 10f))
        val rules = G.vbox(ctx, 10f)
        NameGuess.RULES.forEachIndexed { n, r ->
            val li = G.hbox(ctx, 10f, Gravity.TOP)
            li.addView(G.text(ctx, "${n + 1}", 12.5f, TG.purple).apply { gravity = Gravity.CENTER; background = G.oval(G.c("#e8e3ff")) }, LinearLayout.LayoutParams(G.dpi(22f), G.dpi(22f)))
            li.addView(G.text(ctx, r, 14.5f, G.c("#3d4863"), bold = false).lineH(1.45f), G.lpw(1f))
            rules.addView(li, G.lp(G.MATCH, G.WRAP))
        }
        p.addView(rules, G.lp(G.MATCH, G.WRAP))

        val one = FrameLayout(ctx).apply {
            background = CssBg(16f, btnGrad)
            G.shadow(this, 8f, G.c("#4a2ec2"), 16f)
            clipToOutline = true
            val r1 = G.hbox(ctx, 9f, Gravity.CENTER)
            r1.addView(G.icon(ctx, "Smartphone", Color.WHITE, 19f, 2.2f))
            r1.addView(G.text(ctx, "Play on one phone", 16f, Color.WHITE))
            addView(r1, FrameLayout.LayoutParams(G.MATCH, G.MATCH))
            addView(ShineView(ctx, 0L), FrameLayout.LayoutParams(G.MATCH, G.MATCH))
        }
        G.click(one, 0.97f) { s.close(); layer.open("clue-local") }
        p.addView(one, G.lp(G.MATCH, G.dpi(52f)).m(t = 20f))
        val two = G.hbox(ctx, 9f, Gravity.CENTER).apply { background = G.round(Color.WHITE, 16f, G.c("#dbd3ff"), 1.5f) }
        two.addView(G.icon(ctx, "Users", TG.vivid, 18f, 2.2f))
        two.addView(G.text(ctx, "Play on 2 phones (code)", 15f, G.c("#3f2b96")))
        G.click(two, 0.97f) { s.close(); layer.open("clue-online") }
        p.addView(two, G.lp(G.MATCH, G.dpi(48f)).m(t = 10f))
    }

    // ───────── animations ─────────
    private fun rise(v: View, delay: Long, dy: Float = 12f, ms: Long = 450) = G.rise(v, delay, dy, ms)

    private fun twinkle(v: View, delay: Long) {
        v.alpha = 0.2f; v.scaleX = 0.6f; v.scaleY = 0.6f
        anims.add(ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 2600; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator(); startDelay = delay
            addUpdateListener {
                val t = it.animatedValue as Float
                val k = G.ease(if (t < 0.5f) t * 2f else (1f - t) * 2f)
                v.alpha = 0.2f + 0.8f * k
                val s = 0.6f + 0.4f * k
                v.scaleX = s; v.scaleY = s
            }
            start()
        })
    }

    private fun float(v: View) {
        v.rotation = -9f
        anims.add(ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 3800; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
            addUpdateListener {
                val t = it.animatedValue as Float
                val k = G.ease(if (t < 0.5f) t * 2f else (1f - t) * 2f)
                v.translationY = -G.dp(6f) * k
                v.rotation = -9f + 3f * k
            }
            start()
        })
    }

    private fun inset(d: android.graphics.drawable.Drawable, dp: Float): android.graphics.drawable.Drawable {
        val px = G.dpi(dp)
        return android.graphics.drawable.InsetDrawable(d, px, px, px, px)
    }
}
