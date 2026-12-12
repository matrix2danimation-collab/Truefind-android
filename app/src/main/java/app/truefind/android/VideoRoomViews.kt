package app.truefind.android

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.TextUtils
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min

/** What LiveRoomPage needs from the screen of a live: the audio room's LiveViews or the Video Lounge's VideoRoomViews. */
interface LiveRoomViews {
    val root: View
    val hearts: HeartsView
    fun update()
    fun chatChanged()
    fun updateSpeaking()
    fun giftBurst(g: JSONObject)
    fun burst(v: View)
    fun onBack(): Boolean
    /** a person's video started or stopped (uid 0 = me) */
    fun videoChanged() {}
    /** a Super Chat was sent (mine or someone else's): it flies to the host (owner, 9 Dec 2026) */
    fun scFly(m: JSONObject) {}
}

/**
 * VIDEO LOUNGE — inside a video live room (owner, 5–7 Dec 2026, his canvas design "Live Video Room"):
 *  - the host in the big box (left half, full height) and 6 guest seats beside it in 2 columns × 3 rows (owner, 8 Dec
 *    2026, 20:11: "होस्ट के अलावा 6 … होस्ट भी अच्छी तरह से दिखे पूरा" — it was 3 seats, 60 / 40); the host can put a guest
 *    in the big box
 *  - an empty seat: "+ Join" → ask the host on video (6 coins/min) or audio only (4 coins/min, face hidden — the server's rates)
 *  - pinned Super Chats (10–500 coins, 1/2/10 min) above the chat; chat lines; floating hearts; gifts
 *  - the host: Requests (accept / decline), a guest's controls (mute, big box, remove), end live
 * The room's data, polling and actions are LiveRoomPage's (the same as the audio rooms).
 */
@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
class VideoRoomViews(private val page: LiveRoomPage) : LiveRoomViews {
    private val ctx: Context = page.context
    private val main = Handler(Looper.getMainLooper())

    companion object {
        val BG_TOP = Ui.c("#0F071E")
        val BG_BOTTOM = Ui.c("#1A0B2E")
        val SUBTLE = Ui.c("#B8A9C9")
        val GOLD = Ui.c("#FFD200")
        val GOLD_GRAD = intArrayOf(Ui.c("#FFD200"), Ui.c("#F7971E"))
        val PINK_GRAD = intArrayOf(Ui.c("#FF4D8D"), Ui.c("#9D4EDD"))
        /** a box's colours when it shows no video (from the design: each person has their own glow) */
        private val TINTS = listOf(
            intArrayOf(Ui.c("#3A1C6E"), Ui.c("#1A0B2E")), intArrayOf(Ui.c("#5B1A4F"), Ui.c("#1A0B2E")), intArrayOf(Ui.c("#0F4C5C"), Ui.c("#1A0B2E")),
            intArrayOf(Ui.c("#4A3410"), Ui.c("#1A0B2E")), intArrayOf(Ui.c("#14452C"), Ui.c("#1A0B2E")), intArrayOf(Ui.c("#3B1F5E"), Ui.c("#1A0B2E")),
        )
        private val NAME_COLORS = listOf("#F9A8D4", "#5EEAD4", "#FCD34D", "#86EFAC", "#D8B4FE", "#93C5FD", "#FDBA74")
        fun tintOf(id: String): IntArray = TINTS[(id.hashCode() and 0x7fffffff) % TINTS.size]
        fun nameColor(id: String): Int = Ui.c(NAME_COLORS[(id.hashCode() and 0x7fffffff) % NAME_COLORS.size])
        /** names in the chat on the light page (the Live Dance room's look): deeper colours */
        private val INK_NAMES = listOf("#be185d", "#0f766e", "#b45309", "#15803d", "#7c3aed", "#1d4ed8", "#c2410c")
        fun inkName(id: String): Int = Ui.c(INK_NAMES[(id.hashCode() and 0x7fffffff) % INK_NAMES.size])
        fun glassPill(a: Float = 0.45f): GradientDrawable = GradientDrawable().apply { setColor(Ui.ca("#000000", a)); cornerRadius = Ui.dp(99f); setStroke(Ui.dpi(1f), Ui.ca("#ffffff", 0.12f)) }
    }

    // ═════════════════════════ the screen ═════════════════════════
    /**
     * The room (owner, 9 Dec 2026, his picture "Chill Talk Room"): the host fills the whole screen, top to bottom; the 6
     * seats stand over the video, 3 down the left side and 3 down the right, each the size a seat had before; the top bar
     * of his picture (‹ · name · LIVE · ID · share · ⋯ — the host and the Online count under it); the chat at the bottom
     * over the video; the round gift box at the bottom right.
     */
    private val seatsLayer = SeatsLayer()
    private val headerBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    /** the stage (owner, 12 Dec 2026: the Live Dance room's look) — a rounded dark card: the host's video, LIVE · watching ·
     *  Host on top, the 6 seats 3 down each side */
    private val stage = FrameLayout(ctx)
    private val STAGE_TOP = Ui.dpi(50f)
    override val root: FrameLayout = object : FrameLayout(ctx) {
        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            super.onSizeChanged(w, h, ow, oh)
            // a seat keeps the size it had (8 Dec 2026): the boxes took 46% of the height, 3 rows; the host's box half the width, 2 seats beside it
            val gap = Ui.dpi(6f)
            val inner = w - Ui.dpi(12f)
            val bw = (inner - gap) / 2
            val sw = max(Ui.dpi(60f), (inner - bw - 2 * gap) / 2)
            val sh = max(Ui.dpi(72f), ((h * 0.46f).toInt() - 2 * gap) / 3)
            // the stage card (owner, 12 Dec 2026: the Live Dance room's look): its top row, then the 3 rows of seats
            val space = STAGE_TOP + 3 * sh + 2 * gap + Ui.dpi(10f)
            post {
                seatsLayer.seatW = sw; seatsLayer.seatH = sh; seatsLayer.requestLayout()
                val lp = stage.layoutParams as? LinearLayout.LayoutParams
                if (lp != null && lp.height != space) { lp.height = space; stage.layoutParams = lp }
            }
            pinW = max(Ui.dpi(230f), (w * 0.72f).toInt())
        }
    }
    override val hearts = HeartsView(ctx)
    private val burstFx = BurstView(ctx)
    private val giftLayer = FrameLayout(ctx)
    private var pinW = Ui.dpi(270f)

    // the top bar (his picture)
    private val titleTv = Ui.text(ctx, "", 16f, DK.INK)
    private val idTv = Ui.text(ctx, "", 12.5f, DK.SUB, false)
    private val hostAv = AvatarView(ctx, 40f, Ui.c("#b4a3ff"), 2f, online = true)
    private val hostName = Ui.text(ctx, "", 12f, Color.WHITE)
    private val onlineTv = Ui.text(ctx, "", 12.5f, Color.WHITE)
    private val reqPill = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private val reqPillCount = Ui.text(ctx, "", 10f, Color.WHITE)
    private var menuPop: FrameLayout? = null

    // the boxes
    private val mainBox = SeatBox(true)
    private val sideBoxes = List(LK.VIDEO_SEATS) { SeatBox(false) }

    // pinned Super Chats + chat
    private val pinScroll = HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER }
    private val pinRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
    private val pinCards = LinkedHashMap<String, PinCard>()
    /** the chat (owner, 7 Dec 2026): 8–9 lines on screen, scrolls up and down, the older lines fade out towards the top */
    private val chatScroll = object : android.widget.ScrollView(ctx) {
        override fun getBottomFadingEdgeStrength(): Float = 0f
    }.apply {
        isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER
        isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(Ui.dpi(70f))
        isFillViewport = true
    }
    private val chatCol = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.BOTTOM }
    private var chatAtEnd = true
    private val chatViews = LinkedHashMap<String, View>()

    // the bar at the bottom
    private val input = EditText(ctx)
    private val sendBtn = FrameLayout(ctx)
    private val micBtn = roundIcon(DIcon.MIC, "Mic", label = "Mic on")
    private val camBtn = roundIcon(DIcon.VIDEO, "Camera")
    private val scBtn = LinearLayout(ctx)
    /** the round gift box of his picture (bottom right, over the video) */
    private val giftBtn = GiftBoxButton()
    private val heartBtn = roundIcon(DIcon.HEART, "Send hearts", Ui.c("#FF4D8D"), "Hearts")
    private val usersBtn = roundIcon(DIcon.USERS, "People in the room", label = "People")

    private val ticker = object : Runnable { override fun run() { tickPins(); main.postDelayed(this, 1000) } }

    init {
        // the Live Dance room's look (owner, 12 Dec 2026): the light page, the white top bar, the dark stage card,
        // the chat on the light page, a white message box and a white bar with the big purple gift ball
        root.background = T36.page()
        root.clipChildren = false
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; clipChildren = false }
        headerBox.addView(headerTop(), DK.llp(DK.MATCH, Ui.dpi(60f)))
        headerBox.addView(View(ctx).apply { setBackgroundColor(DK.LINE) }, DK.llp(DK.MATCH, Ui.dpi(1f)))
        col.addView(headerBox, DK.llp(DK.MATCH, DK.WRAP))
        // the stage card
        stage.apply {
            background = DK.stageBg(); elevation = Ui.dp(6f)
            outlineSpotShadowColorCompat(Ui.c("#412c9b"))
            DK.roundClip(this, 26f)
        }
        stage.addView(mainBox, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        stage.addView(ShadeView(ctx, intArrayOf(Ui.ca("#000000", 0.42f), Ui.ca("#000000", 0f)), floatArrayOf(0f, 1f)), DK.flp(DK.MATCH, Ui.dpi(110f), Gravity.TOP))
        stage.addView(headerHost(), DK.flp(DK.MATCH, Ui.dpi(32f), Gravity.TOP, l = 10f, t = 10f, r = 10f))
        sideBoxes.forEach { seatsLayer.addView(it) }
        stage.addView(seatsLayer, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        col.addView(stage, DK.llp(DK.MATCH, Ui.dpi(400f), l = 8f, t = 10f, r = 8f))

        pinScroll.addView(pinRow)
        pinScroll.visibility = View.GONE
        col.addView(pinScroll, DK.llp(DK.MATCH, DK.WRAP, l = 8f, t = 8f, r = 8f))

        // the chat: the newest line at the bottom; a finger scrolls back up through the older ones
        chatScroll.addView(chatCol, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        chatScroll.setOnScrollChangeListener { v, _, y, _, _ ->
            val child = (v as android.widget.ScrollView).getChildAt(0)
            chatAtEnd = child == null || y + v.height >= child.height - Ui.dpi(40f)
        }
        chatScroll.setFadingEdgeLength(Ui.dpi(40f))
        val chatArea = FrameLayout(ctx)
        chatArea.addView(chatScroll, DK.flp(DK.MATCH, DK.MATCH, r = 54f))
        col.addView(chatArea, DK.llp(DK.MATCH, 0, 1f, l = 10f, t = 4f, r = 8f))
        col.addView(bar(), DK.llp(DK.MATCH, DK.WRAP))
        root.addView(col, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        root.addView(hearts, DK.flp(Ui.dpi(60f), Ui.dpi(300f), Gravity.BOTTOM or Gravity.END, r = 4f, b = 140f))
        root.addView(burstFx, DK.flp())
        root.addView(giftLayer, DK.flp())
        giftLayer.isClickable = false
        main.postDelayed(ticker, 1000)
        root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { main.removeCallbacks(ticker); main.postDelayed(ticker, 1000) }
            override fun onViewDetachedFromWindow(v: View) {
                main.removeCallbacks(ticker)
                // nothing half-flown stays behind (a cancelled animation never reaches its end)
                flying.toList().forEach { it.animate().cancel() }
                flying.clear(); giftLayer.removeAllViews()
            }
        })
    }

    // ───────── the top bar (his picture): ‹ · room name · LIVE · ID · share · ⋯ ─────────
    private fun glassCircle(icon: String, desc: String, iconDp: Float, click: () -> Unit): FrameLayout = FrameLayout(ctx).apply {
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Ui.ca("#000000", 0.38f)); setStroke(Ui.dpi(1f), Ui.ca("#ffffff", 0.14f)) }
        addView(ImageView(ctx).apply { setImageDrawable(DIcon(icon, Color.WHITE, iconDp, stroke = 2.4f)); scaleType = ImageView.ScaleType.CENTER }, DK.flp())
        isClickable = true; contentDescription = desc
        setOnClickListener { click() }
        Ui.pressable(this, 0.92f)
    }

    private fun whiteCircle(icon: String, desc: String, iconDp: Float, click: () -> Unit): FrameLayout = FrameLayout(ctx).apply {
        background = DK.pill(Color.WHITE, DK.LINE)
        addView(ImageView(ctx).apply { setImageDrawable(DIcon(icon, DK.INK, iconDp, stroke = 2.2f)); scaleType = ImageView.ScaleType.CENTER }, DK.flp())
        isClickable = true; contentDescription = desc
        setOnClickListener { click() }
        Ui.pressable(this, 0.92f)
    }

    /** the Live Dance room's top bar: ‹ · the host's photo · room name / "Video Lounge · ID" · share · ⋯ */
    private fun headerTop(): View {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Ui.ca("#ffffff", 0.92f))
            setPadding(Ui.dpi(2f), 0, Ui.dpi(10f), 0)
        }
        row.addView(DK.iconButton(ctx, DIcon(DIcon.CHEVRON_LEFT, DK.INK, 28f), 44f, null, "Leave room").apply { setOnClickListener { page.leave() } })
        val pill = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = DK.pill(Color.WHITE, DK.LINE)
            setPadding(Ui.dpi(4f), Ui.dpi(3f), Ui.dpi(14f), Ui.dpi(3f))
            isClickable = true; contentDescription = "Host profile"
            setOnClickListener { openHostProfile() }
        }
        pill.addView(hostAv, DK.llp(DK.WRAP, DK.WRAP))
        val tx = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dpi(9f), 0, 0, 0) }
        LK.ellipsize(titleTv)
        tx.addView(titleTv)
        LK.ellipsize(idTv).apply {
            isClickable = true; contentDescription = "Copy Room ID"
            setOnClickListener { page.copyId() }
        }
        tx.addView(idTv)
        pill.addView(tx, DK.llp(0, DK.WRAP, 1f))
        row.addView(pill, DK.llp(0, Ui.dpi(50f), 1f))
        row.addView(whiteCircle(DIcon.SHARE, "Share room", 18f) { page.share() }, DK.llp(Ui.dpi(40f), Ui.dpi(40f), l = 8f))
        row.addView(whiteCircle(LK.MORE, "Room menu", 21f) { showMenu() }, DK.llp(Ui.dpi(40f), Ui.dpi(40f), l = 6f))
        return row
    }

    /** the stage's top row (the Live Dance stage): ● LIVE · 👁 watching · … · 👑 Host · Requests (the host) */
    private fun headerHost(): View {
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = DK.pill(Ui.ca("#ff3b5c", 0.92f)); setPadding(Ui.dpi(11f), 0, Ui.dpi(12f), 0)
            addView(BlinkDot(ctx, Color.WHITE), DK.llp(Ui.dpi(7f), Ui.dpi(7f), r = 6f))
            addView(Ui.text(ctx, "LIVE", 12.5f, Color.WHITE).apply { letterSpacing = 0.04f })
            contentDescription = "Live"
        }, DK.llp(DK.WRAP, Ui.dpi(30f)))
        onlineTv.apply {
            gravity = Gravity.CENTER_VERTICAL; background = DK.glass(); setPadding(Ui.dpi(10f), 0, Ui.dpi(12f), 0)
            setCompoundDrawablesRelativeWithIntrinsicBounds(DIcon(DIcon.EYE, Color.WHITE, 15f), null, null, null); compoundDrawablePadding = Ui.dpi(5f)
            isClickable = true; setOnClickListener { LiveRoomSheets.panel(page, "users") }
        }
        row.addView(onlineTv, DK.llp(DK.WRAP, Ui.dpi(30f), l = 6f))
        row.addView(View(ctx), DK.llp(0, 1, 1f))
        // the host's own Requests
        reqPill.apply {
            background = DK.glass()
            setPadding(Ui.dpi(10f), 0, Ui.dpi(10f), 0)
            addView(ImageView(ctx).apply { setImageDrawable(DIcon(LK.USER_PLUS, Color.WHITE, 14f, stroke = 2.2f)) }, DK.llp(Ui.dpi(14f), Ui.dpi(14f), r = 5f))
            addView(Ui.text(ctx, "Requests", 12f, Color.WHITE))
            reqPillCount.apply { gravity = Gravity.CENTER; background = DK.pill(Ui.c("#FF1E42")); setPadding(Ui.dpi(4f), 0, Ui.dpi(4f), 0); minWidth = Ui.dpi(16f) }
            addView(reqPillCount, DK.llp(DK.WRAP, Ui.dpi(16f), l = 5f))
            isClickable = true; contentDescription = "Join requests"
            setOnClickListener { LoungeSheets.requests(page) }
            visibility = View.GONE
        }
        row.addView(reqPill, DK.llp(DK.WRAP, Ui.dpi(30f), r = 6f))
        hostName.apply {
            gravity = Gravity.CENTER_VERTICAL; background = GradientDrawable().apply { setColor(Ui.ca("#0A142E", 0.45f)); cornerRadius = Ui.dp(99f); setStroke(Ui.dpi(1f), Ui.ca("#ffce66", 0.7f)) }
            setPadding(Ui.dpi(10f), 0, Ui.dpi(12f), 0); maxWidth = Ui.dpi(130f); isSingleLine = true; ellipsize = TextUtils.TruncateAt.END
            isClickable = true; setOnClickListener { openHostProfile() }
        }
        row.addView(hostName, DK.llp(DK.WRAP, Ui.dpi(30f)))
        return row
    }

    private fun openHostProfile() {
        if (page.room() == null) return
        LiveSheets.hostProfile(page.screen, page.roomId, if (page.isHost()) null else ({ LiveRoomSheets.panel(page, "gifts", giftTo = page.host()?.optString("user_id")) }), page.isHost(),
            hostUserId = page.host()?.optString("user_id").orEmpty())
    }

    // ───────── the ⋯ menu of his picture: Room Info · Members (N) · Gift Ranking · Leave Room ─────────
    private fun showMenu() {
        if (menuPop != null) { closeMenu(); return }
        val isHost = page.isHost()
        val pop = FrameLayout(ctx).apply { isClickable = true; contentDescription = "Close menu"; setOnClickListener { closeMenu() } }
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = Ui.dp(18f) }
            elevation = Ui.dp(14f)
            setPadding(Ui.dpi(6f), Ui.dpi(6f), Ui.dpi(6f), Ui.dpi(6f))
            isClickable = true
        }
        fun item(icon: String, label: String, red: Boolean = false, f: () -> Unit) {
            if (card.childCount > 0) card.addView(View(ctx).apply { setBackgroundColor(Ui.c("#EEEAF6")) }, DK.llp(DK.MATCH, Ui.dpi(1f), l = 12f, r = 12f))
            val c = if (red) Ui.c("#DC2626") else Ui.c("#15141F")
            card.addView(Ui.text(ctx, label, 15f, c).apply {
                gravity = Gravity.CENTER_VERTICAL
                setCompoundDrawablesRelativeWithIntrinsicBounds(DIcon(icon, c, 21f, stroke = 2.1f), null, null, null); compoundDrawablePadding = Ui.dpi(14f)
                setPadding(Ui.dpi(12f), 0, Ui.dpi(16f), 0)
                isClickable = true; contentDescription = label
                setOnClickListener { closeMenu(); f() }
            }, DK.llp(DK.MATCH, Ui.dpi(50f)))
        }
        item(DIcon.INFO, "Room Info") { LiveRoomSheets.panel(page, "info") }
        item(DIcon.USERS, "Members (${LK.n(page.room()?.optLong("viewers") ?: page.watching())})") { LiveRoomSheets.panel(page, "users") }
        item(DIcon.GIFT, "Gift Ranking") { LiveRoomSheets.giftRanking(page) }
        item(LK.MORE, "More options") { LiveRoomSheets.menu(page) }
        item(DIcon.LOG_OUT, if (isHost) "End Live (Host)" else "Leave Room", true) { page.leave() }
        pop.addView(card, DK.flp(Ui.dpi(236f), DK.WRAP, Gravity.TOP or Gravity.END, t = 56f, r = 10f))
        root.addView(pop, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        menuPop = pop
        card.pivotX = Ui.dp(226f); card.pivotY = 0f
        card.alpha = 0f; card.scaleX = 0.9f; card.scaleY = 0.9f
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(170).setInterpolator(DK.EASE_OUT).start()
    }

    private fun closeMenu() {
        val p = menuPop ?: return
        menuPop = null
        val card = p.getChildAt(0)
        card?.animate()?.cancel()
        card?.animate()?.alpha(0f)?.scaleX(0.94f)?.scaleY(0.94f)?.setDuration(120)?.withEndAction { root.removeView(p) }?.start() ?: root.removeView(p)
    }

    // ───────── the bar at the bottom ─────────
    /** a cell of the white bar (the Live Dance room's Mic / Camera cells): an icon with its name under it */
    private fun roundIcon(icon: String, desc: String, tint: Int = DK.PURPLE, label: String = desc): FrameLayout = FrameLayout(ctx).apply {
        background = GradientDrawable().apply { setColor(Color.TRANSPARENT); cornerRadius = Ui.dp(16f) }
        val c = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        c.addView(ImageView(ctx).apply { setImageDrawable(DIcon(icon, tint, 22f, stroke = 2.1f)); scaleType = ImageView.ScaleType.CENTER; tag = "icon" }, DK.llp(Ui.dpi(24f), Ui.dpi(24f)))
        c.addView(Ui.text(ctx, label, 11f, DK.INK, false).apply { isSingleLine = true; tag = "label" }, DK.llp(DK.WRAP, DK.WRAP, t = 3f))
        addView(c, DK.flp(DK.MATCH, DK.MATCH, l = 2f, t = 5f, r = 2f, b = 5f))
        isClickable = true; contentDescription = desc
        Ui.pressable(this, 0.92f)
    }
    private fun setIcon(b: FrameLayout, icon: String, tint: Int, bg: Int, label: String? = null) {
        (b.findViewWithTag<ImageView>("icon"))?.setImageDrawable(DIcon(icon, tint, 22f, stroke = 2.1f))
        if (label != null) (b.findViewWithTag<TextView>("label"))?.text = label
        (b.background as? GradientDrawable)?.setColor(bg)
    }

    private fun bar(): View {
        val wrap = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dpi(8f), Ui.dpi(4f), Ui.dpi(8f), Ui.dpi(10f)) }
        // the message box (white pill) + send
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = DK.pill(Color.WHITE, DK.LINE); elevation = Ui.dp(2f)
            setPadding(Ui.dpi(16f), 0, Ui.dpi(5f), 0)
        }
        input.apply {
            background = null; setPadding(0, 0, 0, 0)
            setTextColor(DK.INK); setHintTextColor(Ui.c("#8f9bb7")); textSize = 14.5f; typeface = Ui.regular
            isSingleLine = true; imeOptions = EditorInfo.IME_ACTION_SEND
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            filters = arrayOf(android.text.InputFilter.LengthFilter(200))
            contentDescription = "Chat message"
            setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_SEND) { doSend(); true } else false }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    sendBtn.background = if (s.isNullOrBlank()) DK.oval(Ui.c("#e2dbff")) else GradientDrawable(GradientDrawable.Orientation.TL_BR, DK.GRAD).apply { shape = GradientDrawable.OVAL }
                }
            })
        }
        box.addView(input, DK.llp(0, DK.MATCH, 1f))
        sendBtn.apply {
            background = DK.oval(Ui.c("#e2dbff"))
            addView(ImageView(ctx).apply { setImageDrawable(DIcon(DIcon.SEND, Color.WHITE, 18f, stroke = 2.4f)); scaleType = ImageView.ScaleType.CENTER }, DK.flp())
            isClickable = true; contentDescription = "Send message"
            setOnClickListener { doSend() }
        }
        box.addView(sendBtn, DK.llp(Ui.dpi(40f), Ui.dpi(40f)))
        wrap.addView(box, DK.llp(DK.MATCH, Ui.dpi(50f)))
        // the white bar: Super Chat · Hearts · Mic · Camera · People — then the big gift ball
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; clipChildren = false }
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = DK.card(22f); elevation = Ui.dp(2f)
            setPadding(Ui.dpi(4f), 0, Ui.dpi(4f), 0)
        }
        fun cell(v: View) = card.addView(v, DK.llp(0, DK.MATCH, 1f))
        scBtn.apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; isClickable = true; contentDescription = "Super Chat"
            addView(ImageView(ctx).apply { setImageDrawable(ScBubble(24f)) }, DK.llp(Ui.dpi(24f), Ui.dpi(23f)))
            addView(Ui.text(ctx, "Super Chat", 11f, DK.INK, false).apply { isSingleLine = true }, DK.llp(DK.WRAP, DK.WRAP, t = 3f))
            setOnClickListener { LoungeSheets.superChat(page) }
            Ui.pressable(this, 0.92f)
        }
        cell(scBtn)
        heartBtn.setOnClickListener { v -> page.like(); burst(v) }
        cell(heartBtn)
        micBtn.setOnClickListener { page.toggleMic() }
        cell(micBtn)
        camBtn.setOnClickListener { page.toggleCam() }
        cell(camBtn)
        usersBtn.setOnClickListener { LiveRoomSheets.panel(page, "users") }
        cell(usersBtn)
        row.addView(card, DK.llp(0, Ui.dpi(62f), 1f))
        giftBtn.setOnClickListener { LiveRoomSheets.panel(page, "gifts") }
        row.addView(giftBtn, DK.llp(Ui.dpi(66f), Ui.dpi(66f), l = 8f))
        wrap.addView(row, DK.llp(DK.MATCH, DK.WRAP, t = 8f))
        return wrap
    }

    private fun doSend() {
        val t = input.text.toString().trim()
        if (t.isEmpty()) return
        page.send(t) { ok -> if (ok) input.setText("") }
    }

    // ═════════════════════════ who sits where ═════════════════════════
    /** one person on the stage */
    class P(val o: JSONObject, val host: Boolean, val me: Boolean) {
        val id: String = o.optString("user_id")
        val uid: Int = o.optInt("agora_uid")
        val name: String = o.optString("name")
        val photo: String = o.optString("photo")
        val muted: Boolean = o.optBoolean("muted")
        val camOff: Boolean = o.optBoolean("cam_off")
        val audio: Boolean = o.optString("media") == "audio"
        fun user(): JSONObject = JSONObject().put("user_id", id).put("profile_id", o.optString("profile_id")).put("name", name).put("photo", photo)
    }

    /** the big box and the three seats as they are now */
    private fun seating(): Pair<P?, List<P?>> {
        val myId = page.myId()
        val hostO = page.host()
        val host = hostO?.let { P(it, true, it.optString("user_id") == myId) }
        val guests = page.cohosts().take(LK.VIDEO_SEATS).map { P(it, false, it.optString("user_id") == myId) }
        val spot = page.spotlightId()
        val star = guests.firstOrNull { it.id == spot && !it.audio }
        val side = ArrayList<P?>()
        if (star != null) guests.forEach { side.add(if (it === star) host else it) } else side.addAll(guests)
        while (side.size < LK.VIDEO_SEATS) side.add(null)
        return Pair(star ?: host, side)
    }

    // ═════════════════════════ updates ═════════════════════════
    override fun update() {
        val r = page.room() ?: return
        val h = page.host()
        val isHost = page.isHost()
        titleTv.text = r.optString("name").ifEmpty { "Live" }
        idTv.text = "${if (r.optString("category") == "Music") "Singing" else "Video Lounge"} · ID ${r.optString("code")}"
        hostAv.set(h?.optString("photo"))
        hostName.text = "👑 ${DK.first(h?.optString("name")).ifEmpty { "Host" }}"
        val watching = page.watching()
        onlineTv.text = LK.k(watching)
        onlineTv.contentDescription = "$watching watching"
        val (big, side) = seating()
        mainBox.bind(big)
        // my own request waits in the first empty seat
        var pendingShown = false
        side.forEachIndexed { i, p ->
            val pending = p == null && !pendingShown && page.me()?.optBoolean("wish") == true && !page.onSeat()
            if (pending) pendingShown = true
            sideBoxes[i].bind(p, pending)
        }
        val reqs = page.wishlist().size
        reqPill.visibility = if (isHost) View.VISIBLE else View.GONE
        reqPillCount.text = "$reqs"
        reqPillCount.visibility = if (reqs > 0) View.VISIBLE else View.GONE
        reqPill.contentDescription = if (reqs > 0) "Join requests: $reqs" else "Join requests"
        // the bar: mic / camera for the people on a seat, Super Chat · gifts · hearts for everyone but the host
        val onSeat = page.onSeat()
        val audioSeat = page.mySeatMedia() == "audio"
        micBtn.visibility = if (onSeat) View.VISIBLE else View.GONE
        camBtn.visibility = if (onSeat && !audioSeat) View.VISIBLE else View.GONE
        val m = page.me()
        val muted = m?.optBoolean("muted") == true
        setIcon(micBtn, if (muted) DIcon.MIC_OFF else DIcon.MIC, if (muted) Ui.c("#e11d48") else DK.PURPLE, if (muted) Ui.c("#fff1f2") else Color.TRANSPARENT, if (muted) "Mic off" else "Mic on")
        micBtn.contentDescription = if (muted) "Turn mic on" else "Turn mic off"
        val camOff = m?.optBoolean("cam_off") == true
        setIcon(camBtn, if (camOff) DIcon.VIDEO_OFF else DIcon.VIDEO, if (camOff) Ui.c("#e11d48") else DK.PURPLE, if (camOff) Ui.c("#fff1f2") else Color.TRANSPARENT, if (camOff) "Camera off" else "Camera")
        camBtn.contentDescription = if (camOff) "Turn camera on" else "Turn camera off"
        scBtn.visibility = if (isHost) View.GONE else View.VISIBLE
        giftBtn.visibility = if (isHost) View.GONE else View.VISIBLE
        heartBtn.visibility = if (isHost) View.GONE else View.VISIBLE
        usersBtn.visibility = if (isHost) View.VISIBLE else View.GONE
        input.hint = "Say something…"   // chat is free for everyone (owner, 7 Dec 2026)
        syncPins()
    }

    override fun videoChanged() {
        val (big, side) = seating()
        mainBox.bind(big)
        var pendingShown = false
        side.forEachIndexed { i, p ->
            val pending = p == null && !pendingShown && page.me()?.optBoolean("wish") == true && !page.onSeat()
            if (pending) pendingShown = true
            sideBoxes[i].bind(p, pending)
        }
    }

    override fun updateSpeaking() {
        mainBox.paintSpeaking()
        sideBoxes.forEach { it.paintSpeaking() }
    }

    // ═════════════════════════ the seats over the video ═════════════════════════
    /** 3 seats down the left side and 3 down the right (owner, 9 Dec 2026), under the top bar; seat size from the screen
     *  (root.onSizeChanged). Children: the 6 seats in order — left column top to bottom, then the right column. */
    private inner class SeatsLayer : ViewGroup(ctx) {
        var seatW = Ui.dpi(84f)
        var seatH = Ui.dpi(110f)
        private val gap = Ui.dpi(6f)
        private val side = Ui.dpi(8f)
        private fun exact(px: Int) = MeasureSpec.makeMeasureSpec(max(0, px), MeasureSpec.EXACTLY)
        init { clipChildren = false }

        override fun onMeasure(wSpec: Int, hSpec: Int) {
            for (i in 0 until childCount) getChildAt(i).measure(exact(seatW), exact(seatH))
            setMeasuredDimension(MeasureSpec.getSize(wSpec), MeasureSpec.getSize(hSpec))
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val w = r - l
            val top = STAGE_TOP
            for (i in 0 until childCount) {
                val right = i >= 3
                val row = i % 3
                val x = if (right) w - side - seatW else side
                val y = top + row * (seatH + gap)
                getChildAt(i).layout(x, y, x + seatW, y + seatH)
            }
        }
    }

    /** the round gift box (his picture): a glossy pink → purple ball with the gift in it */
    private inner class GiftBoxButton : FrameLayout(ctx) {
        init {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                gradientType = GradientDrawable.RADIAL_GRADIENT
                gradientRadius = Ui.dp(40f)
                setGradientCenter(0.35f, 0.3f)
                colors = intArrayOf(Ui.c("#ac99ff"), Ui.c("#6d4cff"), Ui.c("#492ec1"))
                setStroke(Ui.dpi(3f), Ui.c("#ffd166"))
            }
            elevation = Ui.dp(6f)
            // the shine on the ball
            addView(View(ctx).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Ui.ca("#ffffff", 0.32f)) }; rotation = -25f },
                DK.flp(Ui.dpi(24f), Ui.dpi(11f), Gravity.TOP or Gravity.START, l = 12f, t = 8f))
            addView(Ui.text(ctx, "🎁", 30f, Color.WHITE, false).apply { gravity = Gravity.CENTER; includeFontPadding = false }, DK.flp())
            isClickable = true; contentDescription = "Gifts"
            Ui.pressable(this, 0.9f)
        }
    }

    // ═════════════════════════ a box on the stage ═════════════════════════
    private inner class SeatBox(val big: Boolean) : FrameLayout(ctx) {
        /** the big box is the whole screen now (owner, 9 Dec 2026): square edges */
        private val radius = if (big) 0f else 12f
        private val bg = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Ui.c("#2A1450"), BG_BOTTOM)).apply { cornerRadius = Ui.dp(radius) }
        private val frame = GradientDrawable().apply { cornerRadius = Ui.dp(radius); setColor(Color.TRANSPARENT) }
        private val video = FrameLayout(ctx)
        private val cover = CoverView(ctx).apply { fallbackFace = false }
        private val shade = ShadeView(ctx, intArrayOf(Ui.ca("#0F071E", 0f), Ui.ca("#0F071E", 0.65f)), floatArrayOf(0f, 1f))
        private val center = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        private val centerAv = AvatarView(ctx, if (big) 64f else 40f, Ui.ca("#ffffff", 0.3f), 1.5f)
        private val centerTx = Ui.text(ctx, "", if (big) 12f else 10f, SUBTLE, false)
        private val badge = Ui.text(ctx, "HOST", if (big) 10f else 9f, Ui.c("#1A0B2E"))
        private val ratePill = Ui.text(ctx, "", 10f, Ui.c("#1A0B2E"))
        private val namePill = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        private val nameTx = Ui.text(ctx, "", if (big) 12f else 10f, Color.WHITE)
        /** a seat box's name can be this wide (6 seats, 8 Dec 2026: the boxes are narrower — onSizeChanged) */
        private var nameMax = Ui.dpi(46f)
        private val micIc = ImageView(ctx)
        private val empty = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        private val pending = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        private val reqBtn = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        private val reqCount = Ui.text(ctx, "", 10f, Color.WHITE)
        private var p: P? = null
        private var showsVideo = false

        init {
            background = bg
            foreground = frame
            if (!big) DK.roundClip(this, radius)
            addView(cover, DK.flp())
            addView(video, DK.flp())
            addView(center, DK.flp(DK.MATCH, DK.MATCH))
            center.addView(centerAv)
            center.addView(centerTx, DK.llp(DK.WRAP, DK.WRAP, t = 6f))
            addView(shade, DK.flp(DK.MATCH, Ui.dpi(if (big) 120f else 60f), Gravity.BOTTOM))
            badge.apply { gravity = Gravity.CENTER; background = DK.grad(GOLD_GRAD, 99f); letterSpacing = 0.08f; setPadding(Ui.dpi(8f), 0, Ui.dpi(8f), 0) }
            addView(badge, DK.flp(DK.WRAP, Ui.dpi(if (big) 20f else 17f), Gravity.TOP or Gravity.START, l = 8f, t = 8f))
            ratePill.apply {
                gravity = Gravity.CENTER_VERTICAL; background = DK.pill(Ui.ca("#FFD200", 0.92f)); setPadding(Ui.dpi(5f), 0, Ui.dpi(7f), 0)
                setCompoundDrawablesRelativeWithIntrinsicBounds(CoinIcon(12f), null, null, null); compoundDrawablePadding = Ui.dpi(3f)
            }
            addView(ratePill, DK.flp(DK.WRAP, Ui.dpi(18f), Gravity.TOP or Gravity.END, t = 8f, r = 8f))
            namePill.background = GradientDrawable().apply { setColor(Ui.ca("#000000", 0.45f)); cornerRadius = Ui.dp(99f) }
            namePill.setPadding(Ui.dpi(if (big) 8f else 6f), Ui.dpi(3f), Ui.dpi(if (big) 8f else 6f), Ui.dpi(3f))
            LK.ellipsize(nameTx)
            namePill.addView(nameTx, DK.llp(DK.WRAP, DK.WRAP))
            namePill.addView(micIc, DK.llp(Ui.dpi(12f), Ui.dpi(12f), l = if (big) 5f else 4f))
            // the big screen: the name only when a guest is in it (the top bar shows the host), at the top middle between the seats
            addView(namePill, if (big) DK.flp(DK.WRAP, DK.WRAP, Gravity.TOP or Gravity.CENTER_HORIZONTAL, t = 122f)
                else DK.flp(DK.WRAP, DK.WRAP, Gravity.BOTTOM or Gravity.START, l = 5f, b = 5f))
            // an empty seat: "+ Join"
            empty.addView(FrameLayout(ctx).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Ui.ca("#ffffff", 0.10f)); setStroke(Ui.dpi(1f), Ui.ca("#ffffff", 0.22f)) }
                addView(ImageView(ctx).apply { setImageDrawable(DIcon(DIcon.PLUS, Ui.ca("#ffffff", 0.85f), 18f, stroke = 2.4f)); scaleType = ImageView.ScaleType.CENTER }, DK.flp())
            }, DK.llp(Ui.dpi(40f), Ui.dpi(40f)))
            empty.addView(Ui.text(ctx, "+ Join", 11f, Color.WHITE), DK.llp(DK.WRAP, DK.WRAP, t = 8f))
            addView(empty, DK.flp())
            // my request is waiting
            pending.addView(DotsSpinner(ctx, GOLD), DK.llp(Ui.dpi(26f), Ui.dpi(26f)))
            pending.addView(Ui.text(ctx, "Request sent", if (big) 11f else 10f, Color.WHITE), DK.llp(DK.WRAP, DK.WRAP, t = 7f))
            pending.addView(Ui.text(ctx, if (big) "Waiting for host…" else "Waiting…", 10f, SUBTLE, false), DK.llp(DK.WRAP, DK.WRAP, t = 2f))
            addView(pending, DK.flp())
            // the host's Requests button (big box)
            reqBtn.apply {
                background = GradientDrawable().apply { setColor(Ui.ca("#0F071E", 0.55f)); cornerRadius = Ui.dp(99f); setStroke(Ui.dpi(1f), Ui.ca("#ffffff", 0.16f)) }
                setPadding(Ui.dpi(9f), 0, Ui.dpi(9f), 0)
                addView(ImageView(ctx).apply { setImageDrawable(DIcon(LK.USER_PLUS, Color.WHITE, 13f, stroke = 2.2f)) }, DK.llp(Ui.dpi(13f), Ui.dpi(13f), r = 5f))
                addView(Ui.text(ctx, "Requests", 11f, Color.WHITE))
                reqCount.apply { gravity = Gravity.CENTER; background = DK.pill(Ui.c("#FF1E42")); setPadding(Ui.dpi(4f), 0, Ui.dpi(4f), 0); minWidth = Ui.dpi(16f) }
                addView(reqCount, DK.llp(DK.WRAP, Ui.dpi(16f), l = 5f))
                isClickable = true; contentDescription = "Join requests"
                setOnClickListener { LoungeSheets.requests(page) }
                visibility = View.GONE
            }
            addView(reqBtn, DK.flp(DK.WRAP, Ui.dpi(28f), Gravity.TOP or Gravity.END, t = 8f, r = 8f))
            isClickable = true
            setOnClickListener { if (big) tappedBig() else tapped() }
            // no press: a seat box stays still when tapped (owner, 7 Dec 2026)
        }

        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            super.onSizeChanged(w, h, ow, oh)
            // the name fits the box: its pill's padding, the mic and the gaps take about 34 dp
            if (!big) { val m = max(Ui.dpi(30f), w - Ui.dpi(36f)); if (m != nameMax) { nameMax = m; nameTx.maxWidth = m } }
        }

        fun personId(): String? = p?.id

        /** a tap on the big screen: the keyboard goes away; a guest in it opens their sheet (the host is in the top bar) */
        private fun tappedBig() {
            if (onBack()) return
            val person = p ?: return
            if (!person.host) tapped()
        }

        fun setRequests(n: Int) {
            reqBtn.visibility = if (n >= 0) View.VISIBLE else View.GONE
            reqCount.text = "$n"
            reqCount.visibility = if (n > 0) View.VISIBLE else View.GONE
            reqBtn.contentDescription = if (n > 0) "Join requests: $n" else "Join requests"
            // the host's own rate pill never shows on the big box (the Requests button is there)
            if (n >= 0) ratePill.visibility = View.GONE
        }

        fun bind(person: P?, waiting: Boolean = false) {
            p = person
            val demo = page.room()?.optBoolean("demo") == true
            empty.visibility = if (person == null && !waiting) View.VISIBLE else View.GONE
            pending.visibility = if (person == null && waiting) View.VISIBLE else View.GONE
            if (person == null) {
                bg.colors = intArrayOf(Ui.ca("#ffffff", 0.06f), Ui.ca("#ffffff", 0.03f))
                cover.visibility = View.GONE; center.visibility = View.GONE; shade.visibility = View.GONE
                badge.visibility = View.GONE; namePill.visibility = View.GONE; ratePill.visibility = View.GONE
                setVideo(null)
                contentDescription = if (waiting) "Your request is waiting for the host" else if (page.isHost()) "Empty seat: see requests" else "Empty seat: join"
                paintSpeaking()
                return
            }
            bg.colors = tintOf(person.id)
            shade.visibility = if (big) View.GONE else View.VISIBLE
            namePill.visibility = if (big && person.host) View.GONE else View.VISIBLE
            nameTx.maxWidth = if (big) Ui.dpi(150f) else nameMax
            nameTx.text = if (person.me) (if (big) "${DK.first(person.name)} (you)" else "You") else DK.first(person.name)
            micIc.setImageDrawable(DIcon(if (person.muted) DIcon.MIC_OFF else DIcon.MIC, if (person.muted) Ui.c("#FF6B81") else Color.WHITE, 12f, stroke = 2.4f))
            badge.visibility = if (person.host && !big) View.VISIBLE else View.GONE
            // my own paid seat shows its price a minute
            val rate = if (person.me && !person.host) page.me()?.optInt("seat_rate") ?: 0 else 0
            ratePill.visibility = View.GONE   // owner, 8 Dec 2026: no "N/min" on the seat box (not for me, not for others)
            ratePill.text = "$rate/min"
            // what shows: the video, or the photo (a demo room's "video", or while the video starts), or camera off / audio only
            val v = page.video
            val tv: View? = when {
                person.audio || person.camOff -> null
                person.me -> v?.takeIf { it.sendingVideo }?.localView()
                v != null && v.hasVideo(person.uid) -> v.viewFor(person.uid)
                else -> null
            }
            setVideo(tv)
            val noFace = person.audio || person.camOff
            cover.visibility = if (tv == null && !noFace) View.VISIBLE else View.GONE
            if (tv == null && !noFace) { cover.set(person.photo); cover.dim = if (demo) 1f else 0.9f }
            center.visibility = if (noFace) View.VISIBLE else View.GONE
            if (noFace) {
                centerAv.set(person.photo)
                centerTx.text = if (person.audio) "🎙 Audio only" else "Camera off"
            }
            contentDescription = "${person.name}${if (person.host) ", host" else ""}${if (person.audio) ", audio only" else ""}"
            paintSpeaking()
        }

        private fun setVideo(tv: View?) {
            if (tv == null) { if (showsVideo) { video.removeAllViews(); showsVideo = false }; return }
            if (tv.parent === video) { showsVideo = true; return }
            (tv.parent as? ViewGroup)?.removeView(tv)
            video.removeAllViews()
            video.addView(tv, DK.flp())
            showsVideo = true
        }

        fun paintSpeaking() {
            val person = p
            val on = person != null && !person.muted && page.speakingNow(person.uid)
            if (big) { frame.setStroke(0, Color.TRANSPARENT); return }
            frame.setStroke(Ui.dpi(if (on) 2.5f else 1f), if (on) GOLD else Ui.ca("#ffffff", 0.22f))
        }

        private fun tapped() {
            val person = p
            when {
                person == null && page.isHost() -> LoungeSheets.requests(page)
                person == null && page.onSeat() -> page.screen.showToast("You are already on a seat")
                person == null && page.me()?.optBoolean("wish") == true -> LoungeSheets.cancelRequest(page)
                person == null -> LoungeSheets.joinSeat(page)
                person.me -> LoungeSheets.mySeat(page)
                else -> LiveRoomSheets.person(page, person.user())
            }
        }
    }

    // ═════════════════════════ pinned Super Chats ═════════════════════════
    private inner class PinCard(val id: String) : FrameLayout(ctx) {
        private val av = AvatarView(ctx, 20f, Ui.ca("#ffffff", 0.75f), 1.5f)
        private val name = Ui.text(ctx, "", 12.5f, Color.WHITE)
        private val amount = Ui.text(ctx, "", 11f, Color.WHITE)
        private val text = Ui.text(ctx, "", 12.5f, Color.WHITE, false)
        private val note = Ui.text(ctx, "✓ Added to the host's earnings", 9.5f, Color.WHITE)
        private val timer = Ui.text(ctx, "", 12f, Color.WHITE)
        private val track = View(ctx)
        private val fill = View(ctx)
        var until = 0L; var total = 60_000L

        init {
            DK.roundClip(this, 14f)
            val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dpi(11f), Ui.dpi(9f), Ui.dpi(11f), Ui.dpi(12f)) }
            val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            head.addView(av)
            LK.ellipsize(name)
            head.addView(name, DK.llp(0, DK.WRAP, 1f, l = 7f))
            amount.apply { gravity = Gravity.CENTER_VERTICAL; setPadding(Ui.dpi(3f), 0, Ui.dpi(8f), 0); setCompoundDrawablesRelativeWithIntrinsicBounds(CoinIcon(14f), null, null, null); compoundDrawablePadding = Ui.dpi(4f) }
            head.addView(amount, DK.llp(DK.WRAP, Ui.dpi(20f), l = 6f))
            col.addView(head)
            text.maxLines = 2; text.ellipsize = TextUtils.TruncateAt.END; text.setLineSpacing(0f, 1.1f)
            col.addView(text, DK.llp(DK.MATCH, DK.WRAP, t = 5f))
            val foot = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            note.alpha = 0.92f
            foot.addView(note, DK.llp(0, DK.WRAP, 1f))
            foot.addView(timer)
            col.addView(foot, DK.llp(DK.MATCH, DK.WRAP, t = 6f))
            addView(col, DK.flp(DK.MATCH, DK.WRAP))
            addView(track, DK.flp(DK.MATCH, Ui.dpi(3f), Gravity.BOTTOM))
            addView(fill, DK.flp(0, Ui.dpi(3f), Gravity.BOTTOM or Gravity.START))
            isClickable = true
        }

        fun bind(o: JSONObject) {
            val amt = o.optInt("amount")
            val t = LK.scTier(amt)
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, t.bg)
            for (tv in listOf(name, amount, text, note, timer)) tv.setTextColor(t.fg)
            av.set(o.optString("photo"))
            name.text = o.optString("name")
            amount.text = "$amt"
            amount.background = DK.pill(if (t.n == 2) Ui.ca("#1A0B2E", 0.12f) else Ui.ca("#ffffff", 0.22f))
            text.text = o.optString("text")
            text.typeface = if (t.n >= 2) Ui.bold else Ui.regular
            track.setBackgroundColor(if (t.n == 2) Ui.ca("#1A0B2E", 0.18f) else Ui.ca("#ffffff", 0.3f))
            fill.setBackgroundColor(t.bar)
            until = DK.ms(o.optString("until"))
            total = t.pinSec * 1000L
            contentDescription = "Super Chat from ${o.optString("name")}, $amt coins: ${o.optString("text")}"
            setOnClickListener { page.openUser(JSONObject().put("user_id", o.optString("user_id")).put("name", o.optString("name")).put("photo", o.optString("photo"))) }
            tick()
        }

        /** false = its time is over */
        fun tick(): Boolean {
            val left = until - System.currentTimeMillis()
            if (left <= 0) return false
            val s = (left / 1000).toInt()
            timer.text = "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
            val w = width
            if (w > 0) (fill.layoutParams as LayoutParams).let { lp -> val nw = (w * min(1f, left.toFloat() / total)).toInt(); if (lp.width != nw) { lp.width = nw; fill.layoutParams = lp } }
            return true
        }
    }

    /** pinned Super Chats in order of price (owner, 9 Dec 2026): the dearest stays first and keeps its place; a cheaper
     *  one comes after it; only a dearer one goes before it. The same price: the older first. */
    private fun syncPins() {
        val list = page.pins().sortedWith(compareByDescending<JSONObject> { it.optInt("amount") }.thenBy { DK.ms(it.optString("at")) })
        val ids = list.map { it.optString("id") }
        // gone from the server (or their time is over): taken away
        pinCards.keys.filter { it !in ids }.forEach { k -> pinCards.remove(k)?.let { pinRow.removeView(it) } }
        list.forEachIndexed { i, o ->
            val id = o.optString("id")
            val c = pinCards[id] ?: PinCard(id).also { card ->
                pinCards[id] = card
                pinRow.addView(card, i.coerceAtMost(pinRow.childCount), LinearLayout.LayoutParams(pinW, LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = Ui.dpi(8f) })
                card.alpha = 0f; card.translationX = -Ui.dp(40f)
                card.animate().alpha(1f).translationX(0f).setDuration(420).setInterpolator(DK.EASE).start()
            }
            // a card already shown moves to its place in the order (no animation: only a new card slides in)
            if (pinRow.indexOfChild(c) != i && pinRow.indexOfChild(c) >= 0) {
                val lp = c.layoutParams
                pinRow.removeView(c)
                pinRow.addView(c, i.coerceAtMost(pinRow.childCount), lp)
            }
            c.bind(o)
        }
        pinScroll.visibility = if (pinCards.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun tickPins() {
        val gone = pinCards.filter { (_, c) -> !c.tick() }.keys.toList()
        gone.forEach { k -> pinCards.remove(k)?.let { pinRow.removeView(it) } }
        if (gone.isNotEmpty() && pinCards.isEmpty()) pinScroll.visibility = View.GONE
    }

    // ═════════════════════════ chat ═════════════════════════
    override fun chatChanged() {
        val list = page.visibleMsgs().takeLast(80)
        val ids = list.map { it.optString("id") }.toSet()
        chatViews.keys.filter { it !in ids }.forEach { k -> chatViews.remove(k)?.let { chatCol.removeView(it) } }
        var added = false
        for (m in list) {
            val id = m.optString("id")
            if (chatViews.containsKey(id)) continue
            val v = chatLine(m)
            chatViews[id] = v
            chatCol.addView(v, DK.llp(DK.WRAP, DK.WRAP, t = 5f))
            added = true
        }
        // a new line shows at once — unless the person scrolled up to read older ones
        if (added && chatAtEnd) chatScroll.post { chatCol.let { chatScroll.scrollTo(0, maxOf(0, it.height - chatScroll.height)) } }
    }

    /** a chat line on the light page (owner, 12 Dec 2026: the Live Dance room's chat): the person's photo, their name
     *  in colour and the words in ink; gifts in a purple pill; Super Chats in their coloured card */
    private fun chatLine(m: JSONObject): View {
        val kind = m.optString("kind")
        val name = m.optString("name")
        val uid = m.optString("user_id")
        val user = JSONObject().put("user_id", uid).put("profile_id", m.optString("profile_id")).put("name", name).put("photo", m.optString("photo"))
        fun sys(s: CharSequence, color: Int = DK.SUB): TextView = Ui.text(ctx, s, 12.5f, color, false).apply { setPadding(Ui.dpi(4f), Ui.dpi(2f), Ui.dpi(4f), Ui.dpi(2f)); setLineSpacing(0f, 1.15f) }
        fun who(sb: SpannableStringBuilder, color: Int) { val a = sb.length; sb.append(name); sb.setSpan(StyleSpan(Typeface.BOLD), a, sb.length, 0); sb.setSpan(ForegroundColorSpan(color), a, sb.length, 0) }
        var withFace = true
        val v: View = when (kind) {
            "system" -> { withFace = false; sys(m.optString("text")) }
            "join" -> sys(SpannableStringBuilder().also { who(it, DK.SUB); it.append(" joined") })
            "wish" -> sys(SpannableStringBuilder().also { who(it, Ui.c("#b45309")); it.append(if (m.optString("text").contains("audio")) " wants to join on audio 🙋" else " wants to join on video 🙋") }, Ui.c("#b45309"))
            "cohost" -> sys(SpannableStringBuilder().also { who(it, DK.PURPLE); it.append(when { m.optString("text").contains("audio") -> " joined on audio 🎙"; m.optString("text").contains("video") -> " joined on video 🎥"; else -> " joined a seat" }) }, DK.PURPLE)
            "gift" -> {
                val g = LK.gift(m.optString("gift_id"))
                val sb = SpannableStringBuilder()
                val a0 = sb.length; sb.append(name); sb.setSpan(StyleSpan(Typeface.BOLD), a0, sb.length, 0)
                sb.append(" sent ${g?.name ?: "a gift"} ${g?.e ?: "🎁"}")
                if (m.optInt("count") > 1) { val c0 = sb.length; sb.append(" x${m.optInt("count")}"); sb.setSpan(ForegroundColorSpan(Ui.c("#ffe08a")), c0, sb.length, 0) }
                m.optString("to_name").takeIf { it.isNotEmpty() }?.let { sb.append(" → $it") }
                Ui.text(ctx, sb, 13f, Color.WHITE, false).apply {
                    background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Ui.c("#6d4cff"), Ui.c("#4C34B2"))).apply { cornerRadius = Ui.dp(14f) }
                    setPadding(Ui.dpi(11f), Ui.dpi(5f), Ui.dpi(11f), Ui.dpi(5f))
                }
            }
            "sc" -> {
                val amt = m.optInt("coins")
                val t = LK.scTier(amt)
                LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    background = GradientDrawable(GradientDrawable.Orientation.TL_BR, t.bg).apply { cornerRadius = Ui.dp(12f) }
                    setPadding(Ui.dpi(10f), Ui.dpi(6f), Ui.dpi(10f), Ui.dpi(6f))
                    val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                    head.addView(Ui.text(ctx, name, 12.5f, t.fg))
                    head.addView(Ui.text(ctx, "$amt", 10.5f, t.fg).apply {
                        gravity = Gravity.CENTER_VERTICAL; background = DK.pill(if (t.n == 2) Ui.ca("#1A0B2E", 0.12f) else Ui.ca("#ffffff", 0.22f))
                        setPadding(Ui.dpi(3f), 0, Ui.dpi(7f), 0); setCompoundDrawablesRelativeWithIntrinsicBounds(CoinIcon(12f), null, null, null); compoundDrawablePadding = Ui.dpi(3f)
                    }, DK.llp(DK.WRAP, Ui.dpi(17f), l = 6f))
                    addView(head)
                    addView(Ui.text(ctx, m.optString("text"), 13f, t.fg, t.n >= 2).apply { setLineSpacing(0f, 1.15f) }, DK.llp(DK.WRAP, DK.WRAP, t = 2f))
                }
            }
            else -> {
                val sb = SpannableStringBuilder(); who(sb, inkName(uid))
                sb.append("  ")
                val a = sb.length; sb.append(m.optString("text")); sb.setSpan(ForegroundColorSpan(Ui.c("#323d56")), a, sb.length, 0)
                Ui.text(ctx, sb, 14f, DK.INK, false).apply { setPadding(Ui.dpi(2f), Ui.dpi(3f), Ui.dpi(4f), Ui.dpi(3f)); setLineSpacing(0f, 1.15f) }
            }
        }
        val out: View = if (!withFace || uid.isEmpty()) v else LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            addView(AvatarView(ctx, 30f).apply { set(m.optString("photo")) }, DK.llp(DK.WRAP, DK.WRAP, r = 8f))
            addView(v, DK.llp(0, DK.WRAP, 1f).apply { width = LinearLayout.LayoutParams.WRAP_CONTENT; weight = 0f })
        }
        if (uid.isNotEmpty() && kind != "system") { out.isClickable = true; out.setOnClickListener { page.openUser(user) } }
        return out
    }

    // ═════════════════════════ gifts and Super Chats fly (owner, 9 Dec 2026) ═════════════════════════
    // A gift or a Super Chat rises from the person who sent it (their seat, my own button, or their line in the chat)
    // and flies to the person who gets it (the host on the big screen, or a guest's seat), where it pops.
    override fun burst(v: View) = burstFx.burst(v)

    /** the views flying now (at most 8 at once; the rest only pop where they land) */
    private val flying = ArrayList<View>()

    private fun pointOf(v: View): android.graphics.PointF? {
        if (!v.isShown || v.width == 0) return null
        val a = IntArray(2); val b = IntArray(2)
        v.getLocationInWindow(a); root.getLocationInWindow(b)
        return android.graphics.PointF(a[0] - b[0] + v.width / 2f, a[1] - b[1] + v.height / 2f)
    }

    /** the box a person is in now (the big screen or a seat) */
    private fun boxOf(userId: String): SeatBox? {
        if (userId.isEmpty()) return null
        if (mainBox.personId() == userId) return mainBox
        return sideBoxes.firstOrNull { it.personId() == userId }
    }

    /** where a person on screen is: the big screen → the host's face (upper middle), a seat → its middle */
    private fun targetOf(userId: String): android.graphics.PointF {
        val box = boxOf(userId)
        if (box != null && box !== mainBox) pointOf(box)?.let { return it }
        return hostPoint()
    }

    /** the host's face on the stage (its upper middle) */
    private fun hostPoint(): android.graphics.PointF {
        val p = pointOf(stage) ?: return android.graphics.PointF(root.width / 2f, root.height * 0.3f)
        return android.graphics.PointF(p.x, p.y - stage.height * 0.08f)
    }

    /** where something someone sent starts: their seat, my own button, their line in the chat, or the chat's corner */
    private fun sourceOf(userId: String, msgId: String, mine: Boolean, myButton: View): android.graphics.PointF {
        val box = boxOf(userId)
        if (box != null && box !== mainBox) pointOf(box)?.let { return it }
        if (mine && myButton.visibility == View.VISIBLE) pointOf(myButton)?.let { return it }
        chatViews[msgId]?.let { line ->
            val r = android.graphics.Rect()
            if (line.getGlobalVisibleRect(r) && r.height() > line.height / 2) {
                val a = IntArray(2); val b = IntArray(2); line.getLocationInWindow(a); root.getLocationInWindow(b)
                return android.graphics.PointF(a[0] - b[0] + Ui.dp(40f), a[1] - b[1] + line.height / 2f)
            }
        }
        if (box === mainBox) return hostPoint()
        return android.graphics.PointF(Ui.dp(56f), root.height - Ui.dp(120f))
    }

    /** the person a gift went to: the server's to_user_id, or the seat with that name, or the host */
    private fun receiverOf(g: JSONObject): String {
        val to = g.optString("to_user_id")
        if (to.isNotEmpty()) return to
        val name = g.optString("to_name")
        val people = listOfNotNull(page.host()) + page.cohosts()
        return people.firstOrNull { name.isNotEmpty() && it.optString("name") == name }?.optString("user_id") ?: page.host()?.optString("user_id").orEmpty()
    }

    /**
     * [v] appears at [from] (grows in), flies on an arc to [to] and pops there with a ring. Only the view's
     * translation / scale / alpha change (no layout), on a hardware layer: smooth on cheap phones.
     */
    private fun fly(v: View, wPx: Int, hPx: Int, from: android.graphics.PointF, to: android.graphics.PointF, ringColor: Int, landed: () -> Unit = {}) {
        if (root.width == 0 || flying.size >= 8) { landed(); return }
        giftLayer.addView(v, FrameLayout.LayoutParams(wPx, hPx))
        flying.add(v)
        v.translationX = from.x - wPx / 2f; v.translationY = from.y - hPx / 2f
        v.alpha = 0f; v.scaleX = 0.3f; v.scaleY = 0.3f
        v.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        val cx = (from.x + to.x) / 2f + (if (to.x >= from.x) -1 else 1) * Ui.dp(24f)
        val cy = min(from.y, to.y) - Ui.dp(70f)
        fun done() { flying.remove(v); v.setLayerType(View.LAYER_TYPE_NONE, null); giftLayer.removeView(v) }
        v.animate().alpha(1f).scaleX(1.15f).scaleY(1.15f).setDuration(240).setInterpolator(DK.EASE_OUT).withEndAction {
            if (!v.isAttachedToWindow) { done(); return@withEndAction }
            val a = android.animation.ValueAnimator.ofFloat(0f, 1f).setDuration(820)
            a.interpolator = android.view.animation.PathInterpolator(0.4f, 0f, 0.25f, 1f)
            a.addUpdateListener { va ->
                val t = va.animatedValue as Float
                val u = 1f - t
                val x = u * u * from.x + 2 * u * t * cx + t * t * to.x
                val y = u * u * from.y + 2 * u * t * cy + t * t * to.y
                v.translationX = x - wPx / 2f; v.translationY = y - hPx / 2f
                val s = 1.15f - 0.25f * t
                v.scaleX = s; v.scaleY = s
            }
            a.addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(an: android.animation.Animator) {
                    if (!v.isAttachedToWindow) { done(); return }
                    ring(to, ringColor)
                    landed()
                    v.animate().scaleX(1.55f).scaleY(1.55f).alpha(0f).setDuration(380).setInterpolator(DK.EASE_OUT).withEndAction { done() }.start()
                }
                override fun onAnimationCancel(an: android.animation.Animator) { done() }
            })
            a.start()
        }.start()
    }

    /** a soft ring that opens where something landed */
    private fun ring(at: android.graphics.PointF, color: Int) {
        val size = Ui.dpi(84f)
        val r = View(ctx).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor((color and 0xFFFFFF) or (0x2E shl 24)); setStroke(Ui.dpi(3f), color) } }
        giftLayer.addView(r, FrameLayout.LayoutParams(size, size))
        r.translationX = at.x - size / 2f; r.translationY = at.y - size / 2f
        r.scaleX = 0.35f; r.scaleY = 0.35f; r.alpha = 1f
        r.animate().scaleX(2.1f).scaleY(2.1f).alpha(0f).setDuration(560).setInterpolator(DK.EASE_OUT).withEndAction { giftLayer.removeView(r) }.start()
    }

    /** a short line at the top middle (between the seat columns): "Rahul sent Rose ×5 to Riya" */
    private fun label(text: String) {
        val tv = Ui.text(ctx, text, 12.5f, Color.WHITE).apply {
            background = GradientDrawable().apply { setColor(Ui.ca("#0F071E", 0.72f)); cornerRadius = Ui.dp(99f); setStroke(Ui.dpi(1f), Ui.ca("#FFD200", 0.45f)) }
            setPadding(Ui.dpi(12f), Ui.dpi(6f), Ui.dpi(12f), Ui.dpi(6f))
            isSingleLine = true; ellipsize = TextUtils.TruncateAt.END
            maxWidth = max(Ui.dpi(140f), root.width - 2 * (seatsLayer.seatW + Ui.dpi(14f)))
        }
        giftLayer.addView(tv, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = headerBox.bottom + Ui.dpi(12f) })
        tv.alpha = 0f; tv.translationY = -Ui.dp(8f)
        tv.animate().alpha(1f).translationY(0f).setDuration(260).withEndAction {
            tv.animate().alpha(0f).setStartDelay(1500).setDuration(320).withEndAction { giftLayer.removeView(tv) }.start()
        }.start()
    }

    override fun giftBurst(g: JSONObject) {
        val gift = LK.gift(g.optString("gift_id"))
        val n = max(1, g.optInt("count"))
        val from = g.optString("user_id")
        val mine = from.isNotEmpty() && from == page.myId() || g.optString("name") == "You"
        val to = receiverOf(g)
        val toName = g.optString("to_name").ifEmpty { (listOfNotNull(page.host()) + page.cohosts()).firstOrNull { it.optString("user_id") == to }?.optString("name").orEmpty() }
        val sender = if (mine) "You" else DK.first(g.optString("name")).ifEmpty { "Someone" }
        label("$sender sent ${gift?.name ?: "a gift"}${if (n > 1) " ×$n" else ""}${if (toName.isNotEmpty()) " to ${DK.first(toName)}" else ""}")
        val size = Ui.dpi(74f)
        val v = FrameLayout(ctx).apply {
            background = GradientDrawable().apply { gradientType = GradientDrawable.RADIAL_GRADIENT; gradientRadius = Ui.dp(37f); colors = intArrayOf(Ui.ca("#FFD200", 0.55f), Ui.ca("#FFD200", 0f)); shape = GradientDrawable.OVAL }
            addView(Ui.text(ctx, gift?.e ?: "🎁", 40f, Color.WHITE, false).apply { gravity = Gravity.CENTER; includeFontPadding = false }, DK.flp())
            if (n > 1) addView(Ui.text(ctx, "×$n", 12f, Color.WHITE).apply { gravity = Gravity.CENTER; background = DK.pill(Ui.c("#E9348F")); setPadding(Ui.dpi(6f), 0, Ui.dpi(6f), 0) },
                DK.flp(DK.WRAP, Ui.dpi(18f), Gravity.BOTTOM or Gravity.END))
        }
        fly(v, size, size, sourceOf(from, g.optString("id"), mine, giftBtn), targetOf(to), Ui.c("#FFD200")) { boxOf(to)?.takeIf { it !== mainBox }?.let { burstFx.burst(it) }; hearts.add(2) }
    }

    /** a Super Chat flies to the host (its coins are the host's) */
    override fun scFly(m: JSONObject) {
        val amt = m.optInt("coins", m.optInt("amount"))
        if (amt <= 0) return
        val t = LK.scTier(amt)
        val from = m.optString("user_id")
        val mine = from.isNotEmpty() && from == page.myId()
        val host = page.host()?.optString("user_id").orEmpty()
        val v = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, t.bg).apply { cornerRadius = Ui.dp(99f); setStroke(Ui.dpi(1.5f), Ui.ca("#ffffff", 0.7f)) }
            addView(ImageView(ctx).apply { setImageDrawable(ScBubble(20f)) }, DK.llp(Ui.dpi(20f), Ui.dpi(19f)))
            addView(Ui.text(ctx, "$amt", 14f, t.fg).apply {
                setCompoundDrawablesRelativeWithIntrinsicBounds(CoinIcon(14f), null, null, null); compoundDrawablePadding = Ui.dpi(3f)
            }, DK.llp(DK.WRAP, DK.WRAP, l = 5f))
        }
        val w = Ui.dpi(if (amt >= 100) 96f else 86f)
        if (!mine) label("${DK.first(m.optString("name")).ifEmpty { "Someone" }} sent a Super Chat · $amt")
        fly(v, w, Ui.dpi(38f), sourceOf(from, m.optString("id"), mine, scBtn), targetOf(host), t.bar) { hearts.add(3) }
    }

    override fun onBack(): Boolean {
        if (menuPop != null) { closeMenu(); return true }
        if (input.hasFocus()) {
            input.clearFocus()
            try { (ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(input.windowToken, 0) } catch (e: Exception) { }
            return true
        }
        return false
    }

    /** the Super Chat button's picture: a speech bubble from gold to purple (the design) */
    private class ScBubble(sizeDp: Float) : android.graphics.drawable.Drawable() {
        private val px = Ui.dpi(sizeDp)
        private val path = androidx.core.graphics.PathParser.createPathFromPathData("M16 2C8.8 2 3 7 3 13.2c0 3.5 1.9 6.7 4.9 8.7L6.5 28l6.3-3.4c1 .2 2.1.3 3.2.3 7.2 0 13-5 13-11.7S23.2 2 16 2z")
        private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        override fun getIntrinsicWidth() = px
        override fun getIntrinsicHeight() = (px * 30f / 32f).toInt()
        override fun draw(c: android.graphics.Canvas) {
            val b = bounds
            c.save(); c.translate(b.left.toFloat(), b.top.toFloat()); c.scale(b.width() / 32f, b.height() / 30f)
            paint.shader = android.graphics.LinearGradient(0f, 0f, 32f, 30f, Ui.c("#FFD200"), Ui.c("#9D4EDD"), android.graphics.Shader.TileMode.CLAMP)
            c.drawPath(path, paint)
            c.restore()
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }
}

/** The sheets of a Video Lounge: join a seat, cancel the request, my seat, the host's requests, Super Chat. */
object LoungeSheets {
    private fun coinsLine(ctx: Context): TextView = DK.t(ctx, "", 13.5f, DK.SUB, false).apply { visibility = View.GONE }
    private fun loadCoins(tv: TextView, done: ((Long) -> Unit)? = null) {
        LiveApi.other("getWallet", JSONObject().put("app", "truefind")) { r ->
            if (!r.ok) return@other
            val c = r.data.optJSONObject("wallet")?.optLong("coins") ?: 0L
            tv.text = "Your coins: ${LK.n(c)}"; tv.visibility = View.VISIBLE
            done?.invoke(c)
        }
    }

    // ───────── an empty seat: ask the host on video or audio only ─────────
    fun joinSeat(page: LiveRoomPage) {
        val screen = page.screen
        val ctx = screen.context
        val s = LiveSheets.sheet(screen, "Join the live")
        var media = "video"
        s.note("Ask ${DK.first(page.host()?.optString("name")).ifEmpty { "the host" }} for a seat. Join on video, or on audio only — then your face stays hidden.")
        val cards = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val views = HashMap<String, LinearLayout>()
        fun card(key: String, icon: String, title: String, sub: String): LinearLayout {
            val c = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                setPadding(Ui.dpi(10f), Ui.dpi(14f), Ui.dpi(10f), Ui.dpi(14f))
                isClickable = true; contentDescription = title
                Ui.pressable(this, 0.97f)
            }
            c.addView(FrameLayout(ctx).apply {
                background = GradientDrawable(GradientDrawable.Orientation.TL_BR, DK.GRAD).apply { shape = GradientDrawable.OVAL }
                addView(ImageView(ctx).apply { setImageDrawable(DIcon(icon, Color.WHITE, 22f)); scaleType = ImageView.ScaleType.CENTER }, DK.flp())
            }, DK.llp(Ui.dpi(46f), Ui.dpi(46f)))
            c.addView(DK.t(ctx, title, 15.5f, DK.INK).apply { gravity = Gravity.CENTER }, DK.llp(DK.WRAP, DK.WRAP, t = 8f))
            c.addView(DK.t(ctx, sub, 12.5f, DK.SUB, false, 2).apply { gravity = Gravity.CENTER }, DK.llp(DK.WRAP, DK.WRAP, t = 2f))
            val price = "${page.seatRate(key)} coins / min"   // the same for everyone (owner, 7 Dec 2026: girls pay too)
            c.addView(Ui.text(ctx, price, 13f, Ui.c("#92400e")).apply {
                gravity = Gravity.CENTER_VERTICAL; background = DK.pill(Ui.c("#fff7e6")); setPadding(Ui.dpi(9f), 0, Ui.dpi(10f), 0)
                setCompoundDrawablesRelativeWithIntrinsicBounds(CoinIcon(14f), null, null, null); compoundDrawablePadding = Ui.dpi(4f)
            }, DK.llp(DK.WRAP, Ui.dpi(26f), t = 10f))
            views[key] = c
            return c
        }
        fun paint() {
            views.forEach { (k, c) ->
                val on = k == media
                c.background = GradientDrawable().apply { setColor(if (on) DK.SOFT else Color.WHITE); cornerRadius = Ui.dp(18f); setStroke(Ui.dpi(if (on) 2f else 1f), if (on) DK.PURPLE else DK.LINE) }
                c.isSelected = on
            }
        }
        cards.addView(card("video", DIcon.VIDEO, "Video", "Camera and mic on").apply { setOnClickListener { media = "video"; paint() } }, DK.llp(0, DK.WRAP, 1f))
        cards.addView(card("audio", DIcon.MIC, "Audio only", "Your face stays hidden").apply { setOnClickListener { media = "audio"; paint() } }, DK.llp(0, DK.WRAP, 1f, l = 10f))
        paint()
        s.body.addView(cards, DK.llp(DK.MATCH, DK.WRAP, t = 4f))
        val coins = coinsLine(ctx)
        s.body.addView(coins, DK.llp(DK.WRAP, DK.WRAP, t = 12f, gravity = Gravity.CENTER_HORIZONTAL))
        loadCoins(coins)
        val err = DK.t(ctx, "", 14f, Ui.c("#be123c"), true, 0).apply { gravity = Gravity.CENTER; visibility = View.GONE }
        s.body.addView(err, DK.llp(DK.MATCH, DK.WRAP, t = 8f))
        val send = LiveSheets.busyButton(ctx, "Send request", DIcon(LK.USER_PLUS, Color.WHITE, 19f))
        send.btn.contentDescription = "Send request"
        s.body.addView(send.box, DK.llp(DK.MATCH, Ui.dpi(50f), t = 12f))
        s.body.addView(DK.t(ctx, "The host decides. Coins are taken only while you are on the seat, one minute at a time. Leave any time.", 12.5f, DK.SUB, false, 0).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.2f) }, DK.llp(t = 10f))
        send.btn.setOnClickListener {
            if (send.busy) return@setOnClickListener
            send.set(true); err.visibility = View.GONE
            page.requestSeat(media) { r ->
                send.set(false)
                if (r == null) { s.close(); return@requestSeat }
                if (r.noCoins) {
                    val sb = SpannableStringBuilder("You need ${LK.n(r.data.optLong("need"))} coins for a minute. You have ${LK.n(r.data.optLong("balance"))}.  Top up")
                    sb.setSpan(ForegroundColorSpan(DK.PURPLE), sb.length - 6, sb.length, 0)
                    err.text = sb
                    err.setOnClickListener { s.close(); screen.nav.go("/wallet") }
                } else { err.text = r.text(); err.setOnClickListener(null) }
                err.visibility = View.VISIBLE
            }
        }
        screen.sheets.open(s)
    }

    fun cancelRequest(page: LiveRoomPage) {
        val screen = page.screen
        val ctx = screen.context
        val s = LiveSheets.sheet(screen, "Your request")
        val media = page.me()?.optString("wish_media").orEmpty()
        s.note("You asked to join on ${if (media == "audio") "audio only" else "video"}. The host will see it and decide.")
        s.body.addView(DK.lineButton(ctx, "Cancel my request", DIcon(DIcon.X, DK.PURPLE, 18f)).apply {
            contentDescription = "Cancel my request"
            setOnClickListener { s.close(); page.cancelRequest() }
        }, DK.llp(DK.MATCH, Ui.dpi(50f), t = 6f))
        s.body.addView(DK.button(ctx, "Keep waiting").apply { setOnClickListener { s.close() } }, DK.llp(DK.MATCH, Ui.dpi(50f), t = 10f))
        screen.sheets.open(s)
    }

    // ───────── my seat: mic, camera, leave ─────────
    fun mySeat(page: LiveRoomPage) {
        val screen = page.screen
        val ctx = screen.context
        val host = page.isHost()
        val audio = page.mySeatMedia() == "audio"
        val s = LiveSheets.sheet(screen, if (host) "You are live" else "Your seat")
        val rate = page.me()?.optInt("seat_rate") ?: 0
        s.note(when {
            host -> "You are in the big box. Tap a guest to mute them, put them in the big box or take them off the seat."
            rate > 0 -> "You are on ${if (audio) "audio only" else "video"}: $rate coins a minute, paid one minute at a time."
            else -> "You are on ${if (audio) "audio only" else "video"}."
        })
        val muted = page.me()?.optBoolean("muted") == true
        s.body.addView(DK.lineButton(ctx, if (muted) "Turn mic on" else "Turn mic off", DIcon(if (muted) DIcon.MIC else DIcon.MIC_OFF, DK.PURPLE, 19f)).apply {
            setOnClickListener { s.close(); page.toggleMic() }
        }, DK.llp(DK.MATCH, Ui.dpi(50f), t = 4f))
        if (!audio) {
            val off = page.me()?.optBoolean("cam_off") == true
            s.body.addView(DK.lineButton(ctx, if (off) "Turn camera on" else "Turn camera off", DIcon(if (off) DIcon.VIDEO else DIcon.VIDEO_OFF, DK.PURPLE, 19f)).apply {
                setOnClickListener { s.close(); page.toggleCam() }
            }, DK.llp(DK.MATCH, Ui.dpi(50f), t = 10f))
        }
        if (host) s.body.addView(DK.button(ctx, "End live", colors = LK.RED_GRAD).apply { setOnClickListener { s.close(); LiveRoomSheets.endConfirm(page) } }, DK.llp(DK.MATCH, Ui.dpi(50f), t = 10f))
        else s.body.addView(DK.button(ctx, "Leave seat", colors = LK.RED_GRAD).apply {
            contentDescription = "Leave seat"
            setOnClickListener { s.close(); leaveSeat(page) }
        }, DK.llp(DK.MATCH, Ui.dpi(50f), t = 10f))
        screen.sheets.open(s)
    }

    fun leaveSeat(page: LiveRoomPage) {
        val screen = page.screen
        val ctx = screen.context
        val s = LiveSheets.sheet(screen, "Leave the seat?")
        s.note("You will watch the live again as a viewer. The minute you are in is already paid.")
        s.body.addView(DK.button(ctx, "Leave seat", colors = LK.RED_GRAD).apply { contentDescription = "Yes, leave the seat"; setOnClickListener { s.close(); page.leaveSeat() } }, DK.llp(DK.MATCH, Ui.dpi(50f), t = 4f))
        s.body.addView(DK.lineButton(ctx, "Stay on the seat").apply { setOnClickListener { s.close() } }, DK.llp(DK.MATCH, Ui.dpi(50f), t = 10f))
        screen.sheets.open(s)
    }

    // ───────── the host: who wants to join ─────────
    fun requests(page: LiveRoomPage) {
        val screen = page.screen
        val ctx = screen.context
        val s = LiveSheets.sheet(screen, "Join requests")
        val list = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val head = DK.t(ctx, "", 13.5f, DK.SUB, false, 0).apply { gravity = Gravity.CENTER }
        s.body.addView(head, DK.llp(DK.MATCH, DK.WRAP, b = 10f))
        s.body.addView(list, DK.llp(DK.MATCH, DK.WRAP))
        val busy = HashSet<String>()
        fun render() {
            val taken = page.cohosts().size
            head.text = "$taken of ${LK.VIDEO_SEATS} seats taken · guests pay for their seat by the minute"
            list.removeAllViews()
            val wl = page.wishlist()
            if (wl.isEmpty()) {
                list.addView(DK.t(ctx, "No requests right now. People who tap an empty seat show up here.", 15f, DK.SUB, false, 0).apply { gravity = Gravity.CENTER; setPadding(0, Ui.dpi(18f), 0, Ui.dpi(18f)) })
                return
            }
            for (u in wl) {
                val id = u.optString("user_id")
                val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, Ui.dpi(8f), 0, Ui.dpi(8f)) }
                row.addView(AvatarView(ctx, 44f).apply { set(u.optString("photo")); isClickable = true; setOnClickListener { s.close(); LiveRoomSheets.person(page, u) } })
                val tx = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dpi(10f), 0, Ui.dpi(6f), 0) }
                tx.addView(LK.ellipsize(DK.t(ctx, u.optString("name"), 15.5f, DK.INK)))
                val audio = u.optString("media") == "audio"
                tx.addView(Ui.text(ctx, (if (audio) "🎙 Audio only" else "🎥 Video") + " · ${page.seatRate(if (audio) "audio" else "video")} coins/min", 12.5f, if (audio) Ui.c("#0f766e") else DK.PURPLE), DK.llp(DK.WRAP, DK.WRAP, t = 2f))
                row.addView(tx, DK.llp(0, DK.WRAP, 1f))
                val decline = Ui.text(ctx, "Decline", 13.5f, DK.SUB).apply {
                    gravity = Gravity.CENTER; background = DK.pill(Color.WHITE, DK.LINE, 1.5f); setPadding(Ui.dpi(12f), 0, Ui.dpi(12f), 0)
                    isClickable = true; contentDescription = "Decline ${u.optString("name")}"
                }
                val accept = Ui.text(ctx, "Accept", 13.5f, Color.WHITE).apply {
                    gravity = Gravity.CENTER; background = DK.grad(DK.GRAD, 99f); setPadding(Ui.dpi(14f), 0, Ui.dpi(14f), 0)
                    isClickable = true; contentDescription = "Accept ${u.optString("name")}"
                }
                decline.setOnClickListener {
                    if (!busy.add(id)) return@setOnClickListener
                    page.declineRequest(u) { busy.remove(id); if (s.isOpen) render() }
                }
                accept.setOnClickListener {
                    if (!busy.add(id)) return@setOnClickListener
                    accept.alpha = 0.6f
                    page.acceptRequest(u) { busy.remove(id); if (s.isOpen) render() }
                }
                row.addView(decline, DK.llp(DK.WRAP, Ui.dpi(34f)))
                row.addView(accept, DK.llp(DK.WRAP, Ui.dpi(34f), l = 8f))
                list.addView(row)
                list.addView(View(ctx).apply { setBackgroundColor(DK.LINE) }, DK.llp(DK.MATCH, Ui.dpi(1f)))
            }
        }
        render()
        page.wishRender = { if (s.isOpen) render() else page.wishRender = null }
        screen.sheets.open(s)
    }

    // ───────── Super Chat: 10–500 coins, pinned on top ─────────
    fun superChat(page: LiveRoomPage) {
        val screen = page.screen
        val ctx = screen.context
        val s = LiveSheets.sheet(screen, "Send a Super Chat")
        var amount = 50
        val coins = coinsLine(ctx)
        val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(coins, DK.llp(0, DK.WRAP, 1f))
        top.addView(Ui.text(ctx, "+ Top up", 13.5f, DK.PURPLE).apply {
            gravity = Gravity.CENTER; background = DK.pill(DK.SOFT); setPadding(Ui.dpi(12f), 0, Ui.dpi(12f), 0)
            isClickable = true; contentDescription = "Top up"; setOnClickListener { s.close(); screen.nav.go("/wallet") }
        }, DK.llp(DK.WRAP, Ui.dpi(30f)))
        s.body.addView(top, DK.llp(DK.MATCH, DK.WRAP, b = 10f))
        coins.visibility = View.VISIBLE; coins.text = " "
        var balance = -1L
        // the amount: quick picks, a slider and the number itself
        val presets = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val chips = HashMap<Int, TextView>()
        LK.SC_PRESETS.forEachIndexed { i, v ->
            val c = Ui.text(ctx, "$v", 14f, DK.INK).apply { gravity = Gravity.CENTER; isClickable = true; contentDescription = "$v coins" }
            chips[v] = c
            presets.addView(c, DK.llp(0, Ui.dpi(36f), 1f, l = if (i > 0) 6f else 0f))
        }
        s.body.addView(presets, DK.llp(DK.MATCH, DK.WRAP))
        val slideRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val seek = SeekBar(ctx).apply { max = LK.SC_MAX - LK.SC_MIN; contentDescription = "Super Chat amount" }
        slideRow.addView(seek, DK.llp(0, DK.WRAP, 1f))
        val amt = EditText(ctx).apply {
            inputType = InputType.TYPE_CLASS_NUMBER; textSize = 16f; typeface = Ui.bold; setTextColor(DK.INK)
            gravity = Gravity.END or Gravity.CENTER_VERTICAL; isSingleLine = true
            background = GradientDrawable().apply { setColor(DK.SOFT); cornerRadius = Ui.dp(12f) }
            setPadding(Ui.dpi(10f), 0, Ui.dpi(10f), 0); filters = arrayOf(android.text.InputFilter.LengthFilter(3))
            contentDescription = "Amount in coins"
        }
        slideRow.addView(amt, DK.llp(Ui.dpi(78f), Ui.dpi(40f), l = 8f))
        s.body.addView(slideRow, DK.llp(DK.MATCH, DK.WRAP, t = 10f))
        s.body.addView(DK.t(ctx, "Min ${LK.SC_MIN} · Max ${LK.SC_MAX} coins", 11.5f, DK.SUB, false).apply { gravity = Gravity.CENTER }, DK.llp(DK.MATCH, DK.WRAP, t = 2f))
        // the live preview, in the colours it will have
        LiveSheets.label(s.body, "LIVE PREVIEW", 14f)
        val pv = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dpi(12f), Ui.dpi(10f), Ui.dpi(12f), Ui.dpi(12f)) }
        val pvHead = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val pvName = Ui.text(ctx, "You", 12.5f, Color.WHITE)
        val pvAmt = Ui.text(ctx, "", 11f, Color.WHITE).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(Ui.dpi(3f), 0, Ui.dpi(8f), 0); setCompoundDrawablesRelativeWithIntrinsicBounds(CoinIcon(14f), null, null, null); compoundDrawablePadding = Ui.dpi(4f) }
        val pvTier = Ui.text(ctx, "", 10f, Color.WHITE).apply { letterSpacing = 0.06f }
        pvHead.addView(AvatarView(ctx, 22f, Ui.ca("#ffffff", 0.75f), 1.5f).apply { set(page.me()?.optString("photo")) })
        pvHead.addView(pvName, DK.llp(DK.WRAP, DK.WRAP, l = 7f))
        pvHead.addView(pvAmt, DK.llp(DK.WRAP, Ui.dpi(20f), l = 6f))
        pvHead.addView(View(ctx), DK.llp(0, 1, 1f))
        pvHead.addView(pvTier)
        pv.addView(pvHead)
        val pvText = Ui.text(ctx, "", 13f, Color.WHITE, false).apply { setLineSpacing(0f, 1.15f) }
        pv.addView(pvText, DK.llp(DK.MATCH, DK.WRAP, t = 6f))
        val pvFoot = Ui.text(ctx, "", 10.5f, Color.WHITE)
        pv.addView(pvFoot, DK.llp(DK.MATCH, DK.WRAP, t = 8f))
        DK.roundClip(pv, 14f)
        s.body.addView(pv, DK.llp(DK.MATCH, DK.WRAP))
        // the message
        val msgRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = Ui.dp(14f); setStroke(Ui.dpi(1.5f), DK.LINE) }
            setPadding(Ui.dpi(12f), 0, Ui.dpi(10f), 0)
        }
        val msg = EditText(ctx).apply {
            background = null; hint = "Write your highlighted message…"; textSize = 14f; typeface = Ui.regular; setTextColor(DK.INK); setHintTextColor(DK.SUB)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            maxLines = 3; contentDescription = "Super Chat message"
        }
        msgRow.addView(msg, DK.llp(0, DK.WRAP, 1f))
        val counter = Ui.text(ctx, "", 11.5f, DK.SUB)
        msgRow.addView(counter, DK.llp(DK.WRAP, DK.WRAP, l = 6f))
        s.body.addView(msgRow, DK.llp(DK.MATCH, Ui.dpi(52f), t = 12f))
        val err = DK.t(ctx, "", 13.5f, Ui.c("#be123c"), true, 0).apply { gravity = Gravity.CENTER; visibility = View.GONE }
        s.body.addView(err, DK.llp(DK.MATCH, DK.WRAP, t = 8f))
        val send = LiveSheets.busyButton(ctx, "Send", null, 50f, colors = intArrayOf(Ui.c("#F7971E"), Ui.c("#FFB300"), Ui.c("#F7971E")))
        send.btn.contentDescription = "Send Super Chat"
        // owner, 8 Dec 2026: no purple-blue band over the button — it was the button's own shadow showing through it
        // while it is faded (no message yet); the button has no shadow now
        send.btn.elevation = 0f; send.btn.outlineProvider = null
        s.body.addView(send.box, DK.llp(DK.MATCH, Ui.dpi(50f), t = 12f))
        s.body.addView(DK.t(ctx, "Your Super Chat is pinned above the chat, and the host earns from it.", 12f, DK.SUB, false, 0).apply { gravity = Gravity.CENTER }, DK.llp(t = 8f))

        var syncing = false
        fun paint() {
            val t = LK.scTier(amount)
            chips.forEach { (v, c) ->
                val on = v == amount
                c.setTextColor(if (on) Color.WHITE else DK.INK)
                c.background = if (on) DK.grad(t.bg, 12f) else GradientDrawable().apply { setColor(DK.SOFT); cornerRadius = Ui.dp(12f) }
            }
            syncing = true
            if (seek.progress != amount - LK.SC_MIN) seek.progress = amount - LK.SC_MIN
            if (amt.text.toString() != "$amount" && !amt.hasFocus()) amt.setText("$amount")
            syncing = false
            pv.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, t.bg)
            // the slider in the tier's colour (not the phone's default)
            seek.progressTintList = android.content.res.ColorStateList.valueOf(t.bg[0])
            seek.thumbTintList = android.content.res.ColorStateList.valueOf(t.bg[0])
            for (tv in listOf(pvName, pvAmt, pvTier, pvText, pvFoot)) tv.setTextColor(t.fg)
            pvAmt.text = "$amount"
            pvAmt.background = DK.pill(if (t.n == 2) Ui.ca("#1A0B2E", 0.12f) else Ui.ca("#ffffff", 0.22f))
            pvTier.text = "TIER ${t.n}"
            val m = msg.text.toString().trim()
            pvText.text = m.ifEmpty { "Your message shows here" }
            pvText.alpha = if (m.isEmpty()) 0.75f else 1f
            pvText.typeface = if (t.n >= 2) Ui.bold else Ui.regular
            pvFoot.text = "📌 Pinned for ${LK.pinLabel(t.pinSec)} · up to ${t.limit} letters"
            val len = msg.text.toString().length
            counter.text = "$len/${t.limit}"
            counter.setTextColor(if (len > t.limit) Ui.c("#be123c") else DK.SUB)
            val lack = balance in 0 until amount
            send.btn.text = if (lack) "Not enough coins" else "Send · $amount coins"
            send.btn.alpha = if (lack || m.isEmpty() || len > t.limit) 0.6f else 1f
        }
        chips.forEach { (v, c) -> c.setOnClickListener { amount = v; amt.clearFocus(); paint() } }
        seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, p: Int, user: Boolean) { if (user && !syncing) { amount = LK.SC_MIN + p; amt.clearFocus(); paint() } }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        amt.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(x: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(x: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(e: Editable?) {
                if (syncing) return
                val v = e?.toString()?.toIntOrNull() ?: return
                if (v in LK.SC_MIN..LK.SC_MAX && v != amount) { amount = v; paint() }
            }
        })
        msg.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(x: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(x: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(e: Editable?) { paint() }
        })
        paint()
        loadCoins(coins) { c -> balance = c; paint() }
        send.btn.setOnClickListener {
            if (send.busy) return@setOnClickListener
            val t = LK.scTier(amount)
            val m = msg.text.toString().trim()
            err.visibility = View.GONE
            when {
                m.isEmpty() -> { err.text = "Write your message."; err.visibility = View.VISIBLE; return@setOnClickListener }
                m.length > t.limit -> { err.text = "Up to ${t.limit} letters for $amount coins. Pick more coins for a longer message."; err.visibility = View.VISIBLE; return@setOnClickListener }
                balance in 0 until amount -> {
                    val sb = SpannableStringBuilder("You have ${LK.n(balance)} coins.  Top up")
                    sb.setSpan(ForegroundColorSpan(DK.PURPLE), sb.length - 6, sb.length, 0)
                    err.text = sb; err.setOnClickListener { s.close(); screen.nav.go("/wallet") }; err.visibility = View.VISIBLE
                    return@setOnClickListener
                }
            }
            send.set(true)
            page.superChat(amount, m) { r ->
                send.set(false)
                if (r == null) { s.hideKeyboard(); s.close(); return@superChat }
                err.text = if (r.noCoins) "You need ${LK.n(r.data.optLong("need"))} coins. You have ${LK.n(r.data.optLong("balance"))}." else r.text("Super Chat not sent.")
                err.visibility = View.VISIBLE
            }
        }
        screen.sheets.open(s)
    }

}
