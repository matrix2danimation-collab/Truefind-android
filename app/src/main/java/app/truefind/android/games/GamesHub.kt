package app.truefind.android.games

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
import app.truefind.android.rupees
import org.json.JSONObject

/** "More games coming soon" (Quiz · Banter · Deep) is hidden until these games are made — a store
 *  build should not show games that can't be played. true = show it again (same switch as Games.jsx). */
private const val SHOW_SOON_GAMES = false

/** Native Games page — port of Games.jsx (header, Top Games card, the four games, coming soon). */
@SuppressLint("ViewConstructor")
class GamesHub(ctx: Context, layer: GamesLayer) : GameScreen(ctx, layer) {
    // pull down to refresh (owner, 19 Nov evening): the coins in the header come again
    private lateinit var pull: app.truefind.android.PagePull
    override fun onInterceptTouchEvent(e: android.view.MotionEvent): Boolean = (::pull.isInitialized && pull.intercept(e)) || super.onInterceptTouchEvent(e)
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: android.view.MotionEvent): Boolean = (::pull.isInitialized && pull.touch(e)) || super.onTouchEvent(e)

    private object TG {
        val ink = G.c("#0d1a3a"); val dark = G.c("#091125"); val purple = G.c("#5430f4"); val vivid = G.c("#5d3af9")
        val sub = G.c("#5e6a85"); val soft = G.c("#77839e")
    }
    private val btnGrad = listOf<CssBg.Layer>(CssBg.Linear(180f, intArrayOf(G.c("#603efb"), G.c("#472eb7"))))

    private class Live(val key: String, val title: String, val sub: String, val tags: List<Pair<String, String>>, val art: String, val shadow: List<Svg.Shadow>, val bgFrom: String, val bgTo: String)

    private val live = listOf(
        Live("heart-chase", "Heart Chase Boxes", "4 secret boxes, dhoondo pehle", listOf("Users" to "1 vs 1", "Timer" to "15 sec turns"), HubArt.heart, HubArt.heartShadow, "#fff8fc", "#fbe9f6"),
        Live("mood-changer", "Mood Changer", "Mood share karo, baat karo", listOf("Users" to "1 vs 1", "Mic" to "Voice call"), HubArt.mood, HubArt.moodShadow, "#f9f8ff", "#ebe6ff"),
        // ClueMe and Dress Code are off the Games page (owner, 1 Dec: only the first two games); their screens stay in the app
        // Live("clue-me", "ClueMe", "Clue do, naam bujhao", listOf("Users" to "1 vs 1", "Timer" to "${NameGuess.ROUND_SECONDS} sec rounds"), HubArt.clue, HubArt.clueShadow, "#f9f8ff", "#eeeaff"),
        // Live("dress-code", "Dress Code", "Style battle", listOf("Users" to "1 vs 1", "Shirt" to DressData.designsLabel), HubArt.dress, HubArt.dressShadow, "#f9f8ff", "#ece8ff"),
    )

    private val coinsText: TextView
    private val walletBtn: LinearLayout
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


    init {
        background = T36.page()
        // soft lavender light at the top, like Home
        val glow = View(ctx).apply {
            background = CssBg(0f, listOf(
                CssBg.Radial(0f, 0f, 0.8f, 0.7f, intArrayOf(G.c("#f4f1ff"), G.ca("#f4f1ff", 0f)), floatArrayOf(0f, 0.7f)),
                CssBg.Radial(1f, 0f, 1.2f, 0.9f, intArrayOf(G.c("#e9e3ff"), G.ca("#e9e3ff", 0f)), floatArrayOf(0f, 0.62f)),
            ))
        }
        addView(glow, FrameLayout.LayoutParams(G.MATCH, G.dpi(280f)))

        val scroll = scrollPage(ctx)
        scrollView = scroll
        val col = G.vbox(ctx)
        col.pad(0f, 0f, 0f, 34f)
        scroll.addView(col, FrameLayout.LayoutParams(G.MATCH, G.WRAP))
        addView(scroll, FrameLayout.LayoutParams(G.MATCH, G.MATCH))

        // ── header: back · True Find · wallet ──
        val header = FrameLayout(ctx)
        header.pad(14f, 10f, 14f, 0f)
        val back = FrameLayout(ctx).apply {
            background = G.oval(Color.WHITE, G.c("#e1dbff"), 1.5f)
            G.shadow(this, 3f, G.ca("#5b3be8", 0.5f))
            contentDescription = "Back"
            addView(G.icon(ctx, "ChevronLeft", TG.vivid, 23f, 2.4f), FrameLayout.LayoutParams(G.dpi(23f), G.dpi(23f), Gravity.CENTER))
        }
        G.click(back, 0.97f) { layer.back() }
        header.addView(back, FrameLayout.LayoutParams(G.dpi(42f), G.dpi(42f), Gravity.START or Gravity.CENTER_VERTICAL))

        val logo = G.vbox(ctx, 0f, Gravity.CENTER_HORIZONTAL)
        logo.addView(SvgView(ctx, HubArt.logo, 34.6f, 21.2f), LinearLayout.LayoutParams(G.dpi(31f), G.dpi(19f)))
        val brand = SpannableStringBuilder("True Find").apply {
            setSpan(ForegroundColorSpan(G.c("#0c1734")), 0, 5, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(ForegroundColorSpan(TG.purple), 5, 9, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        logo.addView(G.text(ctx, brand, 23f, TG.ink).lineH(1f), G.lp(G.WRAP, G.WRAP).m(t = 4f))
        header.addView(logo, FrameLayout.LayoutParams(G.WRAP, G.WRAP, Gravity.CENTER))

        walletBtn = G.hbox(ctx, 7f, Gravity.CENTER).apply {
            background = CssBg(12f, listOf(CssBg.Linear(180f, intArrayOf(G.c("#f8f7ff"), G.c("#efecff")))), border = G.c("#e9e3ff"), borderDp = 1.5f)
            minimumWidth = G.dpi(82f)
            pad(11f, 0f, 8f, 0f)
            contentDescription = "Wallet"
        }
        walletBtn.addView(G.coin(ctx, 17f))
        coinsText = G.text(ctx, "–", 15f, G.c("#49587b"), bold = true).lineH(1f)
        walletBtn.addView(coinsText)
        walletBtn.addView(G.icon(ctx, "ChevronRight", G.c("#49587b"), 12f, 2.6f))
        G.click(walletBtn, 0.97f) { layer.openWeb("/wallet") }
        header.addView(walletBtn, FrameLayout.LayoutParams(G.WRAP, G.dpi(36f), Gravity.END or Gravity.CENTER_VERTICAL))
        col.addView(header, G.lp(G.MATCH, G.WRAP))

        // ── premium card: Top Games ──
        topCardView = topCard(ctx)
        col.addView(topCardView, G.lp(G.MATCH, G.WRAP).m(14f, 16f, 14f, 0f))

        // ── Play now ──
        col.addView(sectionTitle(ctx, SvgView(ctx, HubArt.miniPad(), 30f, 20f), 25f, 17f, "Play now"), G.lp(G.MATCH, G.WRAP).m(18f, 24f, 18f, 0f))
        val cards = G.vbox(ctx, 12f)
        live.forEachIndexed { i, g -> cards.addView(gameCard(ctx, g, i).also { gameCards.add(it) }, G.lp(G.MATCH, G.WRAP)) }
        col.addView(cards, G.lp(G.MATCH, G.WRAP).m(14f, 12f, 14f, 0f))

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

        refreshWallet()
        pull = app.truefind.android.PagePull(this, canPull = { isShown && !scroll.canScrollVertically(-1) && sheet == null }) { done -> refreshWallet(done) }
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

    fun onShown(v: Boolean) {
        if (v && !shown) refreshWallet()
        shown = v
    }

    /** Wallet balance in the header (same wallet as Home). */
    fun refreshWallet(done: (() -> Unit)? = null) {
        GameApi.call("getWallet", JSONObject().put("app", "truefind")) { r ->
            done?.invoke()
            if (!r.ok) return@call
            val w = r.data.obj("wallet") ?: return@call
            if (w.hasNum("coins")) {
                val v = w.long("coins")
                coinsText.text = rupees(v)
                walletBtn.contentDescription = "Wallet, ${rupees(v)} coins"
            }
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

    private fun topCard(ctx: Context): View {
        val card = PctFrame(ctx)
        card.background = android.graphics.drawable.LayerDrawable(arrayOf(CssBg(24f, listOf(
            CssBg.Linear(162f, intArrayOf(G.c("#6846fd"), G.c("#5b37f9"), G.c("#4a2ec2"), G.c("#3e2b94"), G.c("#322472")), floatArrayOf(0f, 0.24f, 0.5f, 0.74f, 1f)),
            CssBg.Radial(0.84f, 0.26f, 0f, 0f, intArrayOf(G.ca("#a38eff", 0.45f), G.ca("#a38eff", 0f)), floatArrayOf(0f, 0.46f), circle = true),
        ), border = G.ca("#ffffff", 0.12f), borderDp = 1.5f),
            T36.heroSnow(FloatArray(8) { G.dp(24f) })))   // theme 36: the white snow doodles of the purple parts
        G.shadow(card, 14f, G.c("#442da7"), 24f)
        card.clipChildren = true
        card.clipToOutline = true
        card.pad(18f, 18f, 18f, 16f)
        rise(card, 0)

        // twinkling dots
        listOf(Triple(0.58f, 0.12f, 4f), Triple(0.92f, 0.10f, 5f), Triple(0.96f, 0.60f, 4f), Triple(0.66f, 0.64f, 6f), Triple(0.40f, 0.08f, 3f)).forEachIndexed { n, (l, t, s) ->
            val dot = View(ctx).apply { background = G.oval(Color.WHITE); G.shadow(this, 2f, Color.WHITE) }
            card.place(dot, PctFrame.Spec(left = l, top = t), FrameLayout.LayoutParams(G.dpi(s), G.dpi(s)))
            twinkle(dot, n * 600L)
        }
        // the floating game pad — the white pad of the round Games button (owner, 1 Dec: the pad of the button's opening flies
        // in and sticks right here, so this is the same pad; before: HubArt.pad, a purple-edged pad)
        val pad = SvgView(ctx, GamePad.CARD, GamePad.CARD_VB_W, GamePad.CARD_VB_H).apply { shadows = cardPadShadow }
        padView = pad
        card.place(pad, PctFrame.Spec(widthFrac = 0.43f, maxWdp = 186f, rightDp = 6f, topDp = 12f), FrameLayout.LayoutParams(G.dpi(100f), G.WRAP))
        float(pad)

        val col = G.vbox(ctx)
        // GAME ZONE pill
        val pill = G.hbox(ctx, 7f).apply {
            background = CssBg(99f, listOf(CssBg.Linear(180f, intArrayOf(G.ca("#ffffff", 0.18f), G.ca("#ffffff", 0.06f)))), border = G.ca("#ffc4ec", 0.7f), borderDp = 1.5f)
            pad(3f, 0f, 12f, 0f)
        }
        val red = FrameLayout(ctx).apply {
            background = CssBg.ovalOf(listOf(CssBg.Linear(180f, intArrayOf(G.c("#f43f5e"), G.c("#be123c")))))
            addView(SvgView(ctx, HubArt.miniPad("#fff", "#be123c"), 30f, 20f), FrameLayout.LayoutParams(G.dpi(12f), G.dpi(8f), Gravity.CENTER))
        }
        pill.addView(red, LinearLayout.LayoutParams(G.dpi(19f), G.dpi(19f)))
        pill.addView(G.text(ctx, "GAME ZONE", 10.5f, Color.WHITE).lineH(1f).apply { letterSpacing = 0.16f })
        col.addView(pill, LinearLayout.LayoutParams(G.WRAP, G.dpi(26f)))

        val title = G.text(ctx, "Top Games", 31f, Color.WHITE, bold = true, italic = true).lineH(1.05f).apply {
            letterSpacing = -0.01f
            setPadding(0, 0, G.dpi(4f), G.dpi(2f))
            setShadowLayer(G.dp(10f), 0f, 0f, G.ca("#c3b6ff", 0.35f))
        }
        title.addOnLayoutChangeListener { v, _, top, _, bottom, _, _, _, _ ->
            val h = (bottom - top).toFloat()
            (v as TextView).paint.shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(Color.WHITE, Color.WHITE, G.c("#e2dbff")), floatArrayOf(0f, 0.48f, 1f), Shader.TileMode.CLAMP)
        }
        col.addView(title, G.lp(G.WRAP, G.WRAP).m(t = 11f))
        col.addView(G.text(ctx, "Play together on call", 14.5f, G.c("#e9e4ff"), bold = false).lineH(1.35f), G.lp(G.WRAP, G.WRAP).m(t = 6f))
        card.place(col, PctFrame.Spec(widthFrac = 0.58f), FrameLayout.LayoutParams(G.dpi(100f), G.WRAP))

        // three feature chips (below the title block)
        val chips = G.hbox(ctx, 8f)
        listOf("Mic" to "On call", "Timer" to "Quick rounds", "Trophy" to "Score & win").forEach { (ic, t) ->
            val chip = G.vbox(ctx, 6f, Gravity.CENTER).apply {
                background = G.round(G.ca("#ffffff", 0.075f), 13f, G.ca("#ffffff", 0.07f), 1f)
                pad(4f, 0f, 4f, 0f)
            }
            chip.addView(G.icon(ctx, ic, G.c("#ffd877"), 17f, 2.2f))
            chip.addView(G.text(ctx, t, 12.5f, Color.WHITE).lineH(1f).ellipsize1().apply { gravity = Gravity.CENTER })
            chips.addView(chip, G.lpw(1f, G.dpi(56f)))
        }
        // chips sit under the text: an invisible spacer column holds the height
        val holder = G.vbox(ctx)
        val spacer = View(ctx)
        holder.addView(spacer, G.lp(G.MATCH, 0))
        holder.addView(chips, G.lp(G.MATCH, G.WRAP).m(t = 16f))
        card.addView(holder, FrameLayout.LayoutParams(G.MATCH, G.WRAP))
        col.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
            val h = bottom - top
            val lp = spacer.layoutParams
            if (lp.height != h) { lp.height = h; spacer.post { spacer.layoutParams = lp } }
        }
        return card
    }

    private fun gameCard(ctx: Context, g: Live, i: Int): View {
        val card = PctFrame(ctx)
        card.minimumHeight = G.dpi(152f)
        card.background = CssBg(22f, listOf(CssBg.Linear(100f, intArrayOf(G.c(g.bgFrom), G.c(g.bgTo)))), border = Color.WHITE, borderDp = 3f)
        card.foreground = CssBg(19f, emptyList(), border = G.c("#e6e0ff"), borderDp = 1.5f).let { inset(it, 3f) }
        G.shadow(card, 6f, G.c("#5b3be8"), 22f)
        card.clipToOutline = true
        card.contentDescription = "Play ${g.title}. ${g.sub}. ${g.tags.joinToString(", ") { it.second }}"

        val art = SvgView(ctx, g.art, 150f, 130f).apply { shadows = g.shadow }
        card.place(art, PctFrame.Spec(widthFrac = 0.44f, maxWdp = 172f, rightDp = -4f, vCenter = true), FrameLayout.LayoutParams(G.dpi(100f), G.WRAP))

        val col = G.vbox(ctx)
        col.pad(18f, 16f, 0f, 16f)
        col.addView(G.text(ctx, g.title, 22f, TG.ink).lineH(1.1f))
        col.addView(G.text(ctx, g.sub, 13.5f, TG.sub, bold = false).lineH(1.3f), G.lp(G.WRAP, G.WRAP).m(t = 4f))
        val tags = G.hbox(ctx, 6f)
        for ((ic, t) in g.tags) {
            val tag = G.hbox(ctx, 5f).apply {
                background = G.round(Color.WHITE, 99f, G.c("#ded7ff"), 1f)
                pad(7f, 0f, 9f, 0f)
            }
            tag.addView(G.icon(ctx, ic, TG.vivid, 13f, 2.3f))
            tag.addView(G.text(ctx, t, 12f, G.c("#462eb3")).ellipsize1())
            tags.addView(tag, LinearLayout.LayoutParams(G.WRAP, G.dpi(24f)))
        }
        col.addView(tags, G.lp(G.WRAP, G.WRAP).m(t = 10f))
        // Play now
        val play = FrameLayout(ctx).apply {
            background = CssBg(99f, btnGrad)
            G.shadow(this, 6f, G.c("#4a2ec2"), 99f)
            clipToOutline = true
        }
        val playRow = G.hbox(ctx, 8f)
        playRow.pad(8f, 0f, 18f, 0f)
        val dot = FrameLayout(ctx).apply { background = G.oval(G.ca("#ffffff", 0.2f)) }
        dot.addView(G.icon(ctx, "Play", Color.WHITE, 11f, 0f, Color.WHITE), FrameLayout.LayoutParams(G.dpi(11f), G.dpi(11f), Gravity.CENTER).m(l = 1.5f))
        playRow.addView(dot, LinearLayout.LayoutParams(G.dpi(24f), G.dpi(24f)))
        playRow.addView(G.text(ctx, "Play now", 14.5f, Color.WHITE))
        play.addView(playRow, FrameLayout.LayoutParams(G.WRAP, G.MATCH))
        play.addView(ShineView(ctx, (i * 1300).toLong()), FrameLayout.LayoutParams(G.MATCH, G.MATCH))
        col.addView(play, LinearLayout.LayoutParams(G.WRAP, G.dpi(38f)).m(t = 14f))
        card.place(col, PctFrame.Spec(widthFrac = 0.6f), FrameLayout.LayoutParams(G.dpi(100f), G.WRAP))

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
