package app.truefind.android

import androidx.core.content.edit
import androidx.core.view.isVisible

import android.annotation.SuppressLint
import android.content.Context
import app.truefind.android.login.CssBox
import app.truefind.android.login.Sh
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * TRUE FIND · HOME — native version of src/pages/Home.jsx with the look of
 * components/home/HomeView.jsx (design "13 · Home"). Same data (auth.me +
 * UserProfile, getWallet, claimDailyCoins, getDiscoverProfiles, getOnlineNow,
 * getAppConfig), same rules, same calls (startCall), same pop-ups.
 */
@SuppressLint("ViewConstructor")
/** room under Online and #New kept inside their finished pictures (their cards' shadows), taken off the gap below (10 Dec 2026) */
private const val LAYER_FOOT = 12f

class HomeScreen(ctx: Context, private val pages: NativePages) : KeepPage(ctx) {

    class Streak(val day: Int, val done: Int, val bonus: Int)
    class Daily(val ready: Boolean, val nextAt: Long, val amount: Int, val streak: Streak?, val busy: Boolean = false, val base: Int = 0)

    private val main = Handler(Looper.getMainLooper())
    private val dm = ctx.resources.displayMetrics
    val m = Zm(min(dm.widthPixels / dm.density, 480f) / 390f)
    private val prefs = ctx.getSharedPreferences("tfhome", 0)
    val sheets = HomeSheets(this, pages)

    // ── data (same names as the web) ──
    var me: JSONObject? = null; private set
    /** Home's own photo (top-left) and the ring now round it — see [setMyRing] (declared before init: set while building) */
    private var myFace: FrameLayout? = null
    private var myRingNow: String? = null
    var coins: Long? = null; private set
    private var earned: Long? = null
    private var daily: Daily? = null
    private var claiming = false
    private var dailyFresh = false
    var profiles: List<JSONObject>? = null; private set
    private var needsApp = ""
    var rates = intArrayOf(prefs.getInt("rate_voice", 10), prefs.getInt("rate_video", 40)); private set
    private var shown = false
    private var appVisible = true
    private var loadingAll = false
    private var lastBack = 0L
    private var claimOpen = false

    // ── views ──
    private val pull = PullHost(ctx)
    private val scroll = ScrollView(ctx)
    private val column = LinearLayout(ctx)
    /** Speed check (test builds, 10 Dec 2026): Home's scroll and its parts by name */
    internal val checkScroll: ScrollView get() = scroll
    private fun firstWords(v: View): String? = when (v) {
        is TextView -> v.text?.toString()?.takeIf { it.isNotBlank() }?.take(16)
        is ViewGroup -> (0 until v.childCount).asSequence().mapNotNull { firstWords(v.getChildAt(it)) }.firstOrNull()
        else -> null
    }
    internal fun checkParts(): List<Pair<String, View>> {
        val out = ArrayList<Pair<String, View>>()
        for (i in 0 until column.childCount) {
            val v = column.getChildAt(i)
            when {
                v === rm -> out.add("Random match" to v)
                v === newBox -> out.add("#New" to v)
                v is HomeLounges -> {
                    val row = (v.getChildAt(v.childCount - 1) as? ViewGroup)
                    if (row != null && row.childCount >= 2) { out.add("Live box" to row.getChildAt(0)); out.add("game line" to row.getChildAt(1)) }
                    else out.add("Live box + game line" to v)
                }
                i == 0 -> out.add("top (name, wallet)" to v)
                else -> if (v.isVisible && v.height > 0) out.add((firstWords(v) ?: "part $i") to v)
            }
        }
        return out
    }
    private val avatar = FacePic(ctx)
    private val pastelAvatar = android.widget.ImageView(ctx).apply {
        scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
        visibility = View.GONE
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    private var cornerPortrait: android.graphics.Bitmap? = null
    private val coinText: TextView
    private val hiText: TextView
    private val slider: HD.Slider
    private lateinit var dailySlide: DailySlide
    private var refer: JSONObject? = null     // Refer & Earn ("referral" mine): my code, the reward, coins earned
    private var referAt = 0L
    private var shareKey = "-"
    private val body = ArrayList<View>()      // everything under the header (hidden behind the join card)
    private var joinCard: View? = null
    private val onlineGrid = LinearLayout(ctx)
    private val onlineEmpty: TextView
    private val newBox = LinearLayout(ctx)
    private val newGrid = LinearLayout(ctx)
    private val rm: HD.RandomMatch
    private var onlineKeys = ""
    private var newKeys = ""
    private val spinner = PullSpinner(ctx)
    /** what Online and #New were last made from (render(); here, above init, so they are set before init draws) */
    private var drawnPeople: Any? = NOT_YET
    private lateinit var lounges: HomeLounges
    private lateinit var dailyStrip: DailyStrip
    private lateinit var goldDailyCaption: TextView
    private lateinit var squares: HomeActivities
    /** when the Audio Lounges were last asked for (they are asked again at most every 2 minutes by the minute poll) */
    private var loungesAt = 0L
    private var loungesLoading = false
    private var drawnFor = ""
    /** the beat's coins ([Beat]), listened to while Home is on the window */
    private var beatOff: (() -> Unit)? = null
    /** my ring's changes ([MyRing]), listened to while Home is on the window */
    private var ringOff: (() -> Unit)? = null
    /**
     * (8 Dec 2026, scale) Online and #New sorted off the main thread when the people come ([loadPeople]) — for the list
     * and the "me" they were sorted for ([Prep]); here, above init, like the other fields render() reads
     */
    private var prep: Prep? = null
    private val sorter = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "tf-home-people") }
    /** a row's cards still to be made, a few each frame ([fillGrid]) */
    private val fills = HashMap<LinearLayout, Runnable>()
    // Both rows bind on the main thread. Give the whole screen one budget per frame.
    private val cardBinding = HomeCardBinding()

    init {
        Showcase.init(ctx)
        // (8 Dec 2026, scale) the phone's beat brings the coins every ~30 s: Home no longer asks for the wallet every
        // minute; when the coins changed, the wallet is read once (so the Wallet page's copy is fresh too)
        // (listened to while Home is on the window: a Home made again never leaves an old listener behind)
        addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                if (ringOff == null) ringOff = MyRing.watch { refreshMyPortrait() }
                if (beatOff != null) return
                beatOff = Beat.listen { d ->
                    if (!d.has("coins") || Demo.on || coins == null) return@listen
                    val c = HomeRules.num(d.opt("coins")).toLong()
                    val e = HomeRules.num(d.opt("earned")).toLong()
                    if (c != coins || (earned != null && e != earned)) loadWallet()
                }
            }
            override fun onViewDetachedFromWindow(v: View) { beatOff?.invoke(); beatOff = null; ringOff?.invoke(); ringOff = null }
        })
        // the Home of the Claude Design board "Home" (owner, 2 Dec 2026: "पूरे का नेटिव बना दे… बिना कोई डिटेल गवाए");
        // the page is his editor's light lavender (3 Dec 2026, the ticket cards: "टिकट के नीचे का व्हाइट… अलग से दिखना चाहिए")
        // (owner, 8 Dec 2026: the tiny "TF" doodles behind Home taken off again — plain lavender page)
        // (owner, 8 Dec 2026, 17:14: only the background made pure white — TK.HOME_PAGE)
        setBackgroundColor(TK.HOME_PAGE)
        clipChildren = false
        scroll.isVerticalScrollBarEnabled = false
        scroll.overScrollMode = View.OVER_SCROLL_NEVER
        scroll.isFillViewport = true
        pull.addView(scroll, LayoutParams(-1, -1))
        addView(pull, LayoutParams(-1, -1))
        val content = FrameLayout(ctx).apply { clipChildren = false }
        scroll.addView(content, LayoutParams(-1, -2))
        column.orientation = LinearLayout.VERTICAL
        column.clipChildren = false; column.clipToPadding = false
        content.addView(column, LayoutParams(-1, -2))

        // ── the photo (Hi, name under it) ········ the coins pill · Leaderboard · bell ──
        // (owner, 6 Dec 2026: "Hi, name" moves under the photo so there is good space between the name and the wallet,
        // and a Leaderboard button sits after the wallet; it opens the Weekly Top leaderboard page)
        // owner, 8 Dec 2026: the photo always wears its ring (Bronze when none is bought), "Hi, name" bigger, the trophy
        // beside the photo, the bell gone and the wallet moved to the right end where the bell was — the wallet as it is
        val header = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.TOP; clipChildren = false }
        val meCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.START
            contentDescription = "My profile"; setOnClickListener { pages.go("/profile") }
            clipChildren = false
        }
        val me = FrameLayout(ctx).apply { clipChildren = false }
        val face = FrameLayout(ctx).apply { clipChildren = false }
        avatar.bg = Ui.c("#DBEAFE")
        face.addView(avatar, LayoutParams(m.pi(FACE), m.pi(FACE), Gravity.CENTER))
        face.addView(pastelAvatar, LayoutParams(m.pi(FACE), m.pi(FACE), Gravity.CENTER))
        me.addView(face, LayoutParams(m.pi(FACE), m.pi(FACE)))
        myFace = face
        refreshMyPortrait()
        // the small green online dot at the photo's bottom-right
        me.addView(View(ctx).apply { background = CssBox(HD.GREEN, 6.5f * m.z, 2f * m.z, Color.WHITE) },
            LayoutParams(m.pi(13f), m.pi(13f), Gravity.BOTTOM or Gravity.END).apply { rightMargin = m.pi(2f); bottomMargin = m.pi(2f) })
        // the photo's row: the photo, and the trophy right beside it
        val faceRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; clipChildren = false }
        faceRow.addView(me, LinearLayout.LayoutParams(m.pi(FACE), m.pi(FACE)))
        meCol.addView(faceRow, LinearLayout.LayoutParams(-2, m.pi(FACE)))
        hiText = HD.tx(ctx, m, "Hi there", 20f, HD.INK, 900).apply {
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; maxWidth = m.pi(190f)
        }
        meCol.addView(hiText, LinearLayout.LayoutParams(-2, -2).apply { topMargin = m.pi(5f) })
        Ui.pressable(meCol, 0.96f)
        // the left side takes only the room the wallet leaves, so a long name is cut short with "…" and never pushes the
        // wallet off the screen
        val meBox = FrameLayout(ctx).apply { clipChildren = false }
        meBox.addView(meCol, LayoutParams(-2, -2, Gravity.START))
        // the Leaderboard button (owner, 6 Dec 2026): a round white button with a gold trophy — now beside the photo
        val board = HP.Round(ctx, m, HP.TROPHY, Ui.c("#F59E0B")).apply {
            contentDescription = "Leaderboard"
            setOnClickListener { sheets.allCreators() }
        }
        Ui.pressable(board, 0.92f)
        faceRow.addView(board, LinearLayout.LayoutParams(m.pi(40f), m.pi(40f)).apply { leftMargin = m.pi(12f) })
        header.addView(meBox, LinearLayout.LayoutParams(0, -2, 1f))
        // owner, 7 Dec 2026: the wallet is the white "ticket" (design 7 of the eight wallet designs) — unchanged; it sits
        // at the right end, in line with the photo
        val wallet = WalletTicket(ctx, m.z).apply {
            contentDescription = "Wallet"
            setOnClickListener { pages.go("/wallet") }
        }
        coinText = wallet.amount
        Ui.pressable(wallet, 0.95f)
        val right = FrameLayout(ctx).apply { clipChildren = false }
        right.addView(wallet, LayoutParams(-2, m.pi(WalletTicket.H), Gravity.CENTER_VERTICAL or Gravity.END))
        header.addView(right, LinearLayout.LayoutParams(-2, m.pi(FACE)).apply { leftMargin = m.pi(10f) })
        column.addView(header, LinearLayout.LayoutParams(-1, -2).apply { topMargin = m.pi(15f); leftMargin = m.pi(20f); rightMargin = m.pi(20f) })

        // ── the three sliding boxes: Earn · Daily Free Coins · Reconnect ──
        val sl = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; clipChildren = false }
        val holder = FrameLayout(ctx).apply {
            background = CssBox(Color.WHITE, 26f * m.z, shadows = listOf(Sh(0f, 6f * m.z, 18f * m.z, 0f, Color.argb(26, 80, 50, 160))))
            clipChildren = false
        }
        slider = HD.Slider(ctx, m)
        holder.addView(slider, LayoutParams(-1, -1))
        sl.addView(holder, LinearLayout.LayoutParams(-1, m.pi(176f)))
        sl.addView(slider.dots, LinearLayout.LayoutParams(-1, m.pi(7f)).apply { topMargin = m.pi(9f) })
        // owner, 4 Dec 2026: the sliding boxes (Daily · Share · Reconnect) are off Home — Audio Lounges takes their place,
        // with Daily Free Coins as a small strip under it (the boxes are still made, only not shown)

        // ── Audio Lounges (owner, 4 Dec 2026): right under the header — the Audio Rooms live now, Late Night Talks / Truth & Dare ──
        column.addView(goldenShareStrip(), LinearLayout.LayoutParams(-1, -2).apply {
            marginStart = m.pi(15f); marginEnd = m.pi(15f); topMargin = m.pi(16f)
        })
        lounges = HomeLounges(ctx, m) { pages.go(it) }
        lounges.setFaces(loungeFaces(emptyList()))
        pages.nav.setGameFaces(loungeFaces(emptyList()))   // the round Games button's line (owner, 11 Dec 2026)
        // (owner, 8 Dec 2026: the lounges take the whole width — the Video Lounge box runs edge to edge; they keep their own insets inside)
        // (owner, 8 Dec 2026 20:03: the Live box starts higher — the white gap over it 16 → 6)
        column.addView(lounges, LinearLayout.LayoutParams(-1, -2).apply { topMargin = m.pi(6f) })
        body.add(lounges)
        // ── Daily Free Coins, small (owner, 4 Dec 2026) ──
        dailyStrip = DailyStrip(ctx, m, { if (daily?.ready == true) openClaim() else loadDaily { openClaim() } }, { shareApp() })
        // owner, 9 Dec 2026: the Free Coins / Share strip is off Home — both are at the bottom of the Wallet now (the Live
        // box's "Earn Coins" opens it); the daily pop-up still opens by itself once a day
        // owner, 3 Dec 2026: the Earn box is gone, Daily Free Coins is now "Share with your friends"; Reconnect stays
        // owner, 4 Dec 2026: Daily Free Coins is back as the first box (his design, as it is): Daily · Share · Reconnect
        dailySlide = DailySlide(ctx, m) { if (daily?.ready == true) openClaim() else loadDaily { openClaim() } }
        slider.setPages(listOf(dailySlide, sharePage(), reconnectPage()))

        // ── Online: three cards; the button calls her (Voice or Video, as picked under Random match) ──
        val onlineBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; clipChildren = false }
        // owner, 4 Dec 2026: "See all" off; the "Random ⤨" pill in the corner starts Random match (Voice / Video as picked below)
        // (owner, 5 Dec 2026: the dot by "Online" breathes too)
        // (owner, 5 Dec 2026: "See all" in place of the Call pill — the same as #New's)
        onlineBox.addView(HD.head(ctx, m, "Online", HP.BreathDot(ctx, m.px(9f), 0f, TK.GREEN), 18f, 18f) { pages.go("/explore") }, LinearLayout.LayoutParams(-1, -2))
        onlineGrid.orientation = LinearLayout.HORIZONTAL
        onlineGrid.clipChildren = false
        onlineBox.addView(rowScroller(onlineGrid), LinearLayout.LayoutParams(-1, -2).apply { topMargin = m.pi(12f) - m.pi(4f) })
        onlineEmpty = HD.tx(ctx, m, "No one is online right now. Check back in a minute!", 13f, T36.MUT, 700).apply {
            maxLines = 3; gravity = Gravity.CENTER
            background = CssBox(Ui.c("#F8F4FF"), 18f * m.z, 1f, HD.EDGE)
            setPadding(m.pi(14f), m.pi(18f), m.pi(14f), m.pi(18f))
            visibility = GONE
        }
        onlineBox.addView(onlineEmpty, LinearLayout.LayoutParams(-1, -2).apply { topMargin = m.pi(12f) })
        // (owner, 10 Dec 2026: "इसको लाइट पेज बना दे" — Home still dropped frames while scrolling) the Online block is ONE
        // finished picture on the graphics chip (a hardware layer): a scroll moves that picture instead of drawing every
        // card's photo, ring, shadow, pills and words again in each frame. Its side and foot room is now padding inside
        // it (was margin), so the cards' soft shadows are inside the picture — the page looks the same.
        onlineBox.setPadding(m.pi(TK.HOME_PROFILE_INSET), 0, m.pi(TK.HOME_PROFILE_INSET), m.pi(LAYER_FOOT))
        // (owner's phone report, 10 Dec 2026: every card's green dot breathes, so this finished picture had to be painted
        // again in nearly every frame — costlier than no picture at all: taken off again)
        column.addView(onlineBox, LinearLayout.LayoutParams(-1, -2).apply { topMargin = m.pi(18f) })
        body.add(onlineBox)

        // ── #New: the newest people (three cards) ──
        newBox.orientation = LinearLayout.VERTICAL
        newBox.clipChildren = false
        // no green bolt by #New (owner, 2 Dec)
        // owner, 7 Dec 2026: #New's "See all" opens Reconnect
        newBox.addView(HD.head(ctx, m, "#New", View(ctx), 0f, 0f) { pages.go("/chats") }, LinearLayout.LayoutParams(-1, -2))
        newGrid.orientation = LinearLayout.HORIZONTAL
        newGrid.clipChildren = false
        newBox.addView(rowScroller(newGrid), LinearLayout.LayoutParams(-1, -2).apply { topMargin = m.pi(12f) - m.pi(4f) })
        // (10 Dec 2026: one finished picture too — see Online)
        newBox.setPadding(m.pi(TK.HOME_PROFILE_INSET), 0, m.pi(TK.HOME_PROFILE_INSET), m.pi(LAYER_FOOT))
        column.addView(newBox, LinearLayout.LayoutParams(-1, -2).apply { topMargin = m.pi(16f - LAYER_FOOT) })
        body.add(newBox)

        // ── Random match: under #New again (owner, 3 Dec: Online → #New → Random match), white → purple → white ──
        rm = HD.RandomMatch(ctx, m) { v -> startRandom(if (v) "video" else "voice") }
        rm.setRates(rates)
        rm.onPick = { renderOnline(onlineOf(others(), myGender())) }
        squares = HomeActivities(ctx, m, { v -> openGamesFrom(v) }, { shareApp() },
            { pages.go("/dance") }, { lounges.openSinging() })
        column.addView(squares, LinearLayout.LayoutParams(-1, -2).apply { topMargin = m.pi(22f); bottomMargin = m.pi(10f) })
        body.add(squares)


        // pull down at the top to refresh (same as the web)
        addView(spinner, LayoutParams(Ui.dpi(42f), Ui.dpi(42f), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = Ui.dpi(4f) })
        spinner.elevation = Ui.dp(20f)
        pull.canPull = { scroll.scrollY <= 0 && !pages.layer.open && !spinner.spinning }
        pull.onPull = { d -> spinner.pull(d, 64f) }
        pull.onRelease = { d -> if (d >= 64f) refreshNow() else spinner.hide() }
        // owner, 5 Dec 2026 (Home polish): the round Games button must never sit on a card's button — it shows only at
        // the top of Home (the cards' buttons are under it there) and at the page's end (the room under Random match
        // keeps it clear of everything); in between, while the cards pass under it, it slides away
        scroll.setOnScrollChangeListener { _, _, y, _, _ ->
            ScrollCalm.moved()
            pages.nav.fabAway(!(y < m.pi(48f) || !scroll.canScrollVertically(1)))
        }
        render()
    }

    private fun earnApproved(): Boolean {
        val me = me ?: return false
        return (if (myGender() == "f") HomeRules.creatorStatus(me) else HomeRules.hostStatus(me)) == "approved"
    }

    // ═════════════════ the three boxes ═════════════════
    private fun box(cols: Array<String>, blob: Int): FrameLayout = FrameLayout(context).apply {
        background = HD.BoxBg(cols.map { Ui.c(it) }.toIntArray(), blob)
        setPadding(m.pi(16f), m.pi(16f), m.pi(16f), m.pi(14f))
        clipChildren = false
    }
    private fun footButton(b: FrameLayout, v: View) = b.addView(v, LayoutParams(-1, m.pi(40f), Gravity.BOTTOM))

    /** The compact daily strip keeps claim on the left and Share in the former timer slot. */
    private fun goldenShareStrip(): View {
        val ctx = context
        fun rounded(from: String, to: String, stroke: String, radius: Float) =
            GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Ui.c(from), Ui.c(to))).apply {
                cornerRadius = m.px(radius)
                setStroke(m.pi(1f).coerceAtLeast(1), Ui.c(stroke))
            }
        val fg = Ui.c("#50310E")
        val claim = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = Ui.dpi(48f)
            addView(HD.coin(ctx), LinearLayout.LayoutParams(m.pi(29f), m.pi(29f)))
            val labels = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            labels.addView(HD.tx(ctx, m, "Share TrueFind", 14f, fg, 900))
            goldDailyCaption = HD.tx(ctx, m, "Daily reward", 12f, Ui.c("#745632"), 600)
            labels.addView(goldDailyCaption)
            addView(labels, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = m.pi(9f) })
            isFocusable = true
            setOnClickListener { if (daily?.ready == true) openClaim() else loadDaily { openClaim() } }
        }
        val share = FrameLayout(ctx).apply {
            minimumWidth = Ui.dpi(66f)
            minimumHeight = Ui.dpi(48f)
            contentDescription = "Share App"
            isFocusable = true
            setOnClickListener { shareApp() }
            Ui.pressable(this, 0.97f)
            addView(HD.tx(ctx, m, "Share", 13f, Ui.c("#FFE294"), 900).apply {
                gravity = Gravity.CENTER
                setPadding(m.pi(10f), 0, m.pi(10f), 0)
                background = rounded("#2B241B", "#13100D", "#C29A42", 9f)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LayoutParams(-1, m.pi(31f), Gravity.CENTER))
        }
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = ShareStripReferenceBackground(m.px(12f), m.pi(1f).coerceAtLeast(1).toFloat())
            minimumHeight = m.pi(57f)
            setPaddingRelative(m.pi(13f), m.pi(1f), m.pi(9f), m.pi(1f))
            addView(claim, LinearLayout.LayoutParams(0, -2, 1f))
            addView(share, LinearLayout.LayoutParams(-2, -2).apply { marginStart = m.pi(8f) })
        }
    }

    private fun paintGoldenDaily() {
        if (!::goldDailyCaption.isInitialized) return
        val d = daily
        goldDailyCaption.text = when {
            claiming -> "Claiming…"
            d == null -> "Daily reward"
            d.ready -> "Claim ${Tf.inr((if (d.base > 0) d.base else d.amount).toLong())} Coins"
            else -> "Claimed today"
        }
    }

    /**
     * Share with your friends (owner, 3 Dec 2026; replaces Daily Free Coins): the app's link with my invite code;
     * a friend who joins with it and makes a first recharge brings us both the Refer & Earn coins (the existing,
     * guarded Refer & Earn — the owner picked it over coins for the tap itself). At the side: the coins earned so far.
     */
    private fun sharePage(): View {
        val ctx = context
        val r = refer
        val reward = r?.optInt("reward") ?: 0
        val earned = r?.optJSONObject("stats")?.optInt("coins") ?: 0
        val b = box(arrayOf("#7C3AED", "#8B5CF6", "#A855F7"), Color.argb(28, 255, 255, 255))
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(HD.boxLabel(ctx, m, "INVITE & EARN", "#EDE9FE"))
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val words = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        words.addView(HD.tx(ctx, m, "Share with your friends", 21f, Color.WHITE, 900))
        val sub = if (reward > 0) "Your friend buys anything: you get $reward coins" else "Invite your friends to True Find"
        words.addView(HD.tx(ctx, m, sub, 12.5f, Ui.c("#EDE9FE"), 700).apply { maxLines = 2 }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = m.pi(3f) })
        row.addView(words, LinearLayout.LayoutParams(0, -2, 1f))
        // the coins earned so far (they go straight into the wallet when a friend recharges)
        val got = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            background = CssBox(Color.argb(46, 255, 255, 255), 14f * m.z)
            setPadding(m.pi(10f), m.pi(6f), m.pi(10f), m.pi(6f))
            contentDescription = "$earned coins earned"
        }
        val gl = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        gl.addView(HD.coin(ctx), LinearLayout.LayoutParams(m.pi(18f), m.pi(18f)))
        gl.addView(HD.tx(ctx, m, Tf.inr(earned.toLong()), 17f, Color.WHITE, 900), LinearLayout.LayoutParams(-2, -2).apply { leftMargin = m.pi(5f) })
        got.addView(gl)
        got.addView(HD.tx(ctx, m, "earned", 11f, Ui.c("#EDE9FE"), 700))
        row.addView(got, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = m.pi(10f) })
        col.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = m.pi(10f) })
        b.addView(col, LayoutParams(-1, -2))
        footButton(b, HD.boxButton(ctx, m, "Share", Color.WHITE, Ui.c("#6D28D9")) { shareApp() })
        return b
    }

    /** the phone's share sheet with the app's link and my invite code (as Refer & Earn's own Share) */
    /** the Games tile: opens Games the way the round Games button does, its circle starting at the tile's middle */
    private fun openGamesFrom(v: View) {
        val a = IntArray(2); v.getLocationInWindow(a)
        val b = IntArray(2); (pages.nav.parent as? View)?.getLocationInWindow(b)
        pages.nav.onGames(a[0] - b[0] + v.width / 2f, a[1] - b[1] + v.height / 2f)
    }

    fun shareApp() {
        val r = refer
        val code = r?.optString("code").orEmpty()
        val reward = r?.optInt("reward") ?: 0
        val link = if (code.isNotEmpty()) "${Api.origin}/?ref=${android.net.Uri.encode(code)}" else Api.origin
        val msg = if (code.isNotEmpty() && reward > 0)
            "Join me on True Find — talk to real people on voice and video calls. Use my invite code $code: when you buy anything on True Find (a coin pack or a Reconnect plan), I get $reward coins as a thank-you. $link"
        else "Join me on True Find — talk to real people on voice and video calls: $link"
        try {
            context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "text/plain"; putExtra(android.content.Intent.EXTRA_SUBJECT, "True Find"); putExtra(android.content.Intent.EXTRA_TEXT, msg)
            }, null))
        } catch (e: Exception) { say("Could not open sharing on this phone.") }
        if (code.isEmpty()) loadRefer(true)
    }

    private fun loadRefer(force: Boolean = false) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (!force && refer != null && now - referAt < 10 * 60_000L) return
        referAt = now
        // (only reading: not put on the page in the middle of a page move — it waits until the slide ends, owner 3 Dec 2026)
        Api.invoke("referral", JSONObject().put("action", "mine")) { r -> PageFx.whenStill("Home Share box") { if (r.ok) { refer = r.data; refreshBoxes() } } }
    }

    /** Reconnect: the dark purple box — Missed someone? · the green bolt · Plans from 36 coins → */
    private fun reconnectPage(): View {
        val ctx = context
        // owner, 3 Dec 2026: no light circle behind the bolt; Reconnect's own chat mark (small) before RECONNECT
        val b = box(arrayOf("#1F1147", "#2E1065", "#3B1478"), Color.TRANSPARENT)
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(HD.boxLabel(ctx, m, "RECONNECT", "#b9f7cf", HD.RECONNECT_MARK))
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val words = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        words.addView(HD.tx(ctx, m, "Missed someone?", 22f, Color.WHITE, 900))
        words.addView(HD.tx(ctx, m, "Chat & call back anyone you talked to", 13f, Ui.c("#C4B5FD"), 700), LinearLayout.LayoutParams(-2, -2).apply { topMargin = m.pi(3f) })
        row.addView(words, LinearLayout.LayoutParams(0, -2, 1f))
        // (owner, 7 Dec 2026: the green bolt picture is gone from everywhere)
        col.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = m.pi(10f) })
        b.addView(col, LayoutParams(-1, -2))
        // (owner, 7 Dec 2026: Reconnect is paid with True Find coins — "पैसे की जगह कॉइन")
        footButton(b, HD.boxButton(ctx, m, "Plans from ${WData.fromCoins} coins", Ui.c("#39FF78"), Ui.c("#052E16")) { pages.go("/chats") })
        return b
    }

    /** the Share box follows my invite code, the reward and the coins earned */
    private fun refreshBoxes() {
        val r = refer
        if (::dailyStrip.isInitialized) dailyStrip.setShare(r?.optInt("reward") ?: 0)   // (the Share strip after Collect)
        if (::squares.isInitialized) squares.setShare(r?.optInt("reward") ?: 0)
        val k = if (r == null) "" else "${r.optString("code")}|${r.optInt("reward")}|${r.optJSONObject("stats")?.optInt("coins")}"
        if (k != shareKey) { shareKey = k; slider.replace(1, sharePage()) }
    }

    private fun gapLp(h: Int = -2) = LinearLayout.LayoutParams(-1, h).apply { topMargin = m.pi(14f) }

    // ═════════════════ shown / hidden ═════════════════
    fun setShown(on: Boolean) {
        if (on == shown) return
        shown = on
        if (on) {
            visibility = VISIBLE
            // (1 Dec 2026, professional) the last coins, name and people at once, before the server answers
            restoreSaved()
            // back on Home after another page: your name / photo may have changed, and coins after a call
            loadMe()
            MyRing.load()   // and the ring I use (bought or changed on the Templates page)
            if (System.currentTimeMillis() - lastBack > 2000 || profiles == null) { lastBack = System.currentTimeMillis(); loadWallet(); loadPeople(); loadDaily(); loadRates(); loadLounges() }
            schedulePoll()
        } else {
            visibility = GONE
            pages.nav.fabAway(false)
            sheets.closeAll()
            main.removeCallbacks(poll)
            pages.toast.clear()
        }
    }

    fun onAppVisible(v: Boolean) {
        appVisible = v
        if (!shown) return
        if (v) { loadWallet(); loadPeople(); loadDaily(); if (loungesDue()) loadLounges(); schedulePoll() } else main.removeCallbacks(poll)
    }

    // every minute: coins and people; the daily coins (they change once a day) every 10 minutes — fewer server
    // calls from everyone's Home (20 Nov: the app's shared server allowance ran out → "busy" everywhere)
    private var dailyAt = 0L
    // (8 Dec 2026, scale) the coins come with the phone's beat ([Beat]) — the wallet is asked here only when the beat
    // doesn't answer; the minute is spread ± 15 % and follows the owner's brake (Api.pace)
    private val poll = Runnable {
        if (shown && appVisible) { if (!Beat.covers) loadWallet(); loadPeople(); if (android.os.SystemClock.elapsedRealtime() - dailyAt > 10 * 60_000L) loadDaily(); if (loungesDue()) loadLounges() }
        schedulePoll()
    }
    private fun schedulePoll() { main.removeCallbacks(poll); if (shown) main.postDelayed(poll, Api.pace(60_000)) }

    fun onBack(): Boolean = sheets.onBack()

    fun scrollTop() { scroll.smoothScrollTo(0, 0) }

    // ═════════════════ data ═════════════════
    /**
     * The last answers kept on this phone (ReadCache): the name and photo, the coins and — when not older than 10
     * minutes — the people online and this week's top, shown the moment Home opens; the server's new answers replace
     * them a moment later. Only what is still empty is filled (a fresh answer is never replaced by an older one).
     */
    private var restored = false
    private fun restoreSaved() {
        if (restored || Demo.on || pages.preview.isNotEmpty() || ReadCache.account().isEmpty()) return
        restored = true
        ReadCache.get("home.me") { j -> if (j != null && me == null) { me = j; render() } }
        ReadCache.get("home.wallet") { j ->
            val w = j?.optJSONObject("wallet")
            if (w != null && coins == null) {
                coins = HomeRules.num(w.opt("coins")).toLong(); earned = HomeRules.num(w.opt("earned_coins")).toLong()
                pages.onWallet(j)   // the Wallet opens with it too (its own answer replaces it)
                render()
            }
        }
        ReadCache.get("home.people", 10 * 60_000L) { j ->
            if (j != null && profiles == null) takePeople(j, "", saved = true, done = null)
        }
    }

    private fun loadMe(done: (() -> Unit)? = null) {
        if (!Api.ready) { main.postDelayed({ if (shown) loadMe() }, 700); done?.invoke(); return }
        Api.me { r ->
            val user = r.data
            val uid = user.optString("id")
            if (!r.ok || uid.isEmpty()) { done?.invoke(); return@me }
            Api.filter("UserProfile", JSONObject().put("created_by_id", uid)) { pr ->
                val prof = if (pr.ok) Tf.list(pr).firstOrNull() else null
                val next = JSONObject(user.toString())
                prof?.keys()?.forEach { k -> next.put(k, prof.get(k)) }
                next.put("_uid", uid).put("_pid", prof?.optString("id").orEmpty())
                if (!pr.ok && me != null) { done?.invoke(); return@filter }
                me = next
                Showcase.setFor(context, next)   // the owner's showcase profiles (only on his phone)
                if (pr.ok && prof != null) ReadCache.put("home.me", next)
                // a girl's Explore is her Go Online page (owner, 2 Dec 2026): the phone remembers who is signed in
                if (prof != null && !Demo.on) GoOnlineMode.set(context, prof.optString("gender"))
                render()
                // Signed in but sign-up never finished (no profile, or one without name / gender / date of birth /
                // state / city): nothing here works without a finished profile, so the sign-up carries on.
                // (the web's Home did this; the page under the native Home used to — now the app does)
                if (pr.ok && shown && !Demo.on && pages.preview.isEmpty()) {
                    val finished = prof != null && (prof.opt("profile_complete") == true ||
                        listOf("full_name", "gender", "date_of_birth", "state", "city").all { k -> !prof.isNull(k) && prof.optString(k).isNotEmpty() })
                    if (!finished) { pages.go("/welcome", null, true); done?.invoke(); return@filter }
                    // joined from a friend's invite: the code is used once, quietly
                    if (prof?.opt("profile_complete") == true) applyInvite()
                    // an older main photo without its small list copy: this phone makes it once (quietly, later)
                    ThumbBackfill.maybe(context, next)
                }
                done?.invoke()
            }
        }
    }

    /** a friend's invite code kept on this phone: used once the member has a finished profile (lib/referral.js) */
    private var inviteTrying = false
    private fun applyInvite() {
        val code = Session.refCode(context)
        if (inviteTrying || !Regex("^TF[A-HJ-NP-Z2-9]{5}$").matches(code)) return
        inviteTrying = true
        Api.invoke("referral", JSONObject().put("action", "apply").put("code", code).put("device_id", Session.deviceId(context))) { r ->
            inviteTrying = false
            if (r.ok) {
                Session.setRefCode(context, "")
                say("Invite from ${r.data.optString("inviter").ifEmpty { "your friend" }} added — recharge to get your bonus coins")
            } else if (r.status in 400..499 && r.status != 401 && r.status != 429) Session.setRefCode(context, "")
        }
    }

    private fun loadWallet(done: (() -> Unit)? = null) {
        if (!Api.ready) { done?.invoke(); return }
        Api.invoke("getWallet", JSONObject().put("app", "truefind")) { r ->
            val w = r.data.optJSONObject("wallet")
            if (r.ok && w != null) {
                coins = HomeRules.num(w.opt("coins")).toLong()
                earned = HomeRules.num(w.opt("earned_coins")).toLong()
                ReadCache.put("home.wallet", r.data)
                pages.onWallet(r.data)
                render()
            }
            done?.invoke()
        }
    }

    private fun parseDaily(d: JSONObject, ready: Boolean, amountDef: Int = 10): Daily {
        val s = d.optJSONObject("streak")
        val streak = s?.let { Streak(HomeRules.num(it.opt("day")).toInt().takeIf { v -> v > 0 } ?: 1, HomeRules.num(it.opt("done")).toInt(), HomeRules.num(it.opt("bonus_amount")).toInt()) }
        val amt = HomeRules.num(d.opt("amount")).toInt().takeIf { it > 0 } ?: amountDef
        val base = HomeRules.num(s?.opt("daily")).toInt()   // the everyday amount (not the day-7 total)
        return Daily(ready, Tf.ms(d.optString("next_at").takeIf { d.has("next_at") && !d.isNull("next_at") }), amt, streak, base = base)
    }

    private fun loadDaily(done: (() -> Unit)? = null) {
        loadRefer()   // the Share box's numbers come along
        if (!Api.ready) { done?.invoke(); return }
        dailyAt = android.os.SystemClock.elapsedRealtime()
        // (only a look — "peek" — not the claim: waits until a page move ends before it is put on the page, owner 3 Dec 2026)
        Api.invoke("claimDailyCoins", JSONObject().put("peek", true)) { r -> PageFx.whenStill("Home daily coins") {
            if (r.ok) {
                daily = parseDaily(r.data, r.data.optBoolean("ready"))
                dailyFresh = true
                render()
                maybePop()
            }
            done?.invoke()
        } }
    }

    private fun loadPeople(done: ((List<JSONObject>?) -> Unit)? = null) {
        if (!Api.ready) { done?.invoke(null); return }
        // week: the Weekly Top row's minutes (only Home asks for them: the feed elsewhere doesn't read the calls)
        Api.invoke("getDiscoverProfiles", JSONObject().put("week", true)) { r ->
            if (r.ok) {
                val data = r.data
                val need = data.optString("needs_membership").takeIf { it.isNotEmpty() && it != "secret" && it != "null" && data.opt("needs_membership") != false } ?: ""
                takePeople(data, need, saved = false, done = done)
            } else {
                if (profiles == null) { profiles = emptyList(); render() }
                done?.invoke(null)
            }
        }
    }

    /**
     * The people came — the server's answer, or the list kept on this phone ([saved]): (8 Dec 2026, scale: "1 lakh
     * online — make it smooth") the 200 people are read and sorted for Online and #New off the main thread; the page
     * only puts the cards up. Who I am is taken now, on the main thread. The kept list goes up only while no answer
     * has come meanwhile (as before).
     */
    private fun takePeople(data: JSONObject, need: String, saved: Boolean, done: ((List<JSONObject>?) -> Unit)?) {
        val who = Who(myIds(), myGender(), Showcase.on, rates.copyOf())
        val show = if (who.show) Showcase.people(who.gender == "f") else emptyList()
        sorter.execute {
            val list = try { HomeRules.uniq(Tf.arr(data.optJSONArray("profiles"))) } catch (e: Throwable) { null }
            val pre = if (list == null) null else try { prepOf(list, show, who) } catch (e: Throwable) { null }
            // (the pictures the cards will show — faces, the round faces of Random match, Crystal Glow's ring — are read
            // here too: each is read once and kept, so the cards find them ready on the main thread)
            if (pre != null) try { warmPics(pre, who.gender) } catch (e: Throwable) { }
            main.post {
                if (saved && profiles != null) { done?.invoke(null); return@post }
                Perf.timed("Home: the people on the page") {
                    val got = list ?: HomeRules.uniq(Tf.arr(data.optJSONArray("profiles")))
                    profiles = got
                    prep = pre
                    if (!saved) {
                        needsApp = need
                        if (need.isEmpty()) ReadCache.put("home.people", data)
                    }
                    render()
                    done?.invoke(got)
                }
            }
        }
    }

    private fun loadRates() {
        if (!Api.ready) return
        Api.invoke("getAppConfig", JSONObject(), 8000) { r ->
            val rt = r.data.optJSONObject("config")?.optJSONObject("rates") ?: return@invoke
            if (r.data.optBoolean("fallback")) return@invoke
            rates = intArrayOf(rt.optInt("voice", rates[0]), rt.optInt("video", rates[1]))
            prefs.edit { putInt("rate_voice", rates[0]).putInt("rate_video", rates[1]) }
            render()
        }
    }

    /** pull down at the top: everything loads again (the spinner turns until it is all here) */
    private fun refreshNow() {
        spinner.spin(22f)
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        lastBack = System.currentTimeMillis()
        val t0 = System.currentTimeMillis()
        var left = 5
        val one = { left -= 1; if (left == 0) main.postDelayed({ spinner.hide() }, (650 - (System.currentTimeMillis() - t0)).coerceAtLeast(0)) }
        main.postDelayed({ if (spinner.spinning) spinner.hide() }, 8000)
        loadMe { one() }; loadWallet { one() }; loadPeople { one() }; loadDaily { one() }; loadLounges { one() }
    }

    // ═════════════════ derived ═════════════════
    private fun myIds(): Set<String> = listOfNotNull(me?.optString("_uid"), me?.optString("_pid"), me?.optString("id")).filter { it.isNotEmpty() }.toSet()
    fun isMe(p: JSONObject): Boolean = isMe(p, myIds())
    private fun isMe(p: JSONObject, ids: Set<String>): Boolean = ids.contains(p.optString("id")) || ids.contains(p.optString("user_id")) || ids.contains(p.optString("created_by_id"))
    fun others(): List<JSONObject> { val ids = myIds(); return (profiles ?: emptyList()).filter { !isMe(it, ids) } +
        (if (Showcase.on) Showcase.people(myGender() == "f") else emptyList()) }   // + the owner's showcase people (Showcase)

    /** who the people are sorted for: my ids, my gender, the owner's showcase on, the rates (the cards show them) */
    private class Who(val ids: Set<String>, val gender: String, val show: Boolean, val rates: IntArray) {
        val key: String = ids.sorted().joinToString(",") + "|" + gender + "|" + show + "|" + rates.joinToString(",")
    }
    /** Online's and #New's people, sorted (off the main thread) from [profiles] for [forKey] */
    private class Prep(val profiles: List<JSONObject>, val forKey: String, val online: List<JSONObject>, val news: List<JSONObject>)
    /** (the sorter's thread) the pictures Online's and #New's cards and Random match's ring will show, read into [Tf.pic]'s keep */
    private fun warmPics(p: Prep, myG: String) {
        val ctx = context
        val top = p.online.take(20)
        for ((i, x) in top.withIndex()) { Tf.pic(ctx, faceOf(x, i, myG)); Tf.pic(ctx, ringFaceOf(x, i, myG)) }
        for ((i, x) in p.news.withIndex()) Tf.pic(ctx, faceOf(x, i + 3, myG))
        (top + p.news).map { PRing.tierOf(it.optString("card_style")) }.distinct().forEach {
            Tf.pic(ctx, TrueFindArt.ring(it))
        }
    }
    /** (the sorter's thread) the same lists render() makes — [onlineOf], [newOf] — from the people that just came */
    private fun prepOf(list: List<JSONObject>, show: List<JSONObject>, who: Who): Prep {
        val others = list.filter { !isMe(it, who.ids) } + show
        return Prep(list, who.key, onlineOf(others, who.gender), newOf(others, who.gender))
    }
    fun creators(): List<JSONObject> {
        fun rank(p: JSONObject) = if (HomeRules.isFree(p)) 2 else if (HomeRules.isBusy(p)) 1 else 0
        return others().sortedWith(Comparator { a, b ->
            val d = HomeRules.weekMins(b) - HomeRules.weekMins(a)
            if (d != 0.0) (if (d > 0) 1 else -1) else rank(b) - rank(a)
        })
    }
    fun myGender() = HomeRules.genderOf(me)
    fun rateOf(type: String) = if (type == "video") rates[1] else rates[0]
    /**
     * My own ring on Home's photo (owner, 8 Dec 2026: "अगर मैंने परचेस कर रखी है कोई सी टेम्पलेट, तो वो मेरी खुद की
     * प्रोफाइल के ऊपर भी दिखेगी"): the Premium Profile Template I bought and use (my card_style "pr_…") goes round my
     * own photo at the top-left too, the same ring others see on my Home card — Gold, Silver, Bronze or his still Crystal
     * Glow picture. No ring bought: the free Bronze ring (owner, 8 Dec 2026: the ring must always show).
     */
    /**
     * Which ring my photo wears: the shop's "active" ([MyRing]) — the server keeps it in my purchases, not on my
     * profile row, so the profile row's card_style alone left the photo on Bronze though Silver was in use (owner,
     * 8 Dec 2026). The test pictures (made-up member) still use the made-up profile's card_style.
     */
    private fun myRingStyle(): String =
        if (Demo.on || pages.preview.isNotEmpty()) me?.optString("card_style").orEmpty()
        else MyRing.style ?: me?.optString("card_style").orEmpty()
    private fun refreshMyPortrait() {
        val face = myFace ?: return
        val raws = myPhotoRaws()
        val portrait = raws.firstOrNull()?.takeIf { MemberPortraits.bundled(it) }
            ?.let { TK.homePortrait(context, it) }
        if (portrait !== cornerPortrait) {
            cornerPortrait = portrait
            pastelAvatar.setImageBitmap(portrait)
        }
        pastelAvatar.visibility = if (portrait == null) View.GONE else View.VISIBLE
        avatar.visibility = if (portrait == null) View.VISIBLE else View.GONE
        if (portrait == null) avatar.setPhoto(raws)
        val style = myRingStyle()
        val st = if (PRing.isRing(style)) style else "pr_bronze"
        val showRing = portrait == null || st != "pr_bronze"
        val ringKey = if (showRing) st else "pastel"
        if (ringKey == myRingNow) return
        myRingNow = ringKey
        val box = m.pi(FACE)
        face.findViewWithTag<View>("myRing")?.let { face.removeView(it) }
        val ph = if (showRing) Math.round(box * PRing.PHOTO) else box
        avatar.layoutParams = LayoutParams(ph, ph, Gravity.CENTER)
        pastelAvatar.layoutParams = LayoutParams(ph, ph, Gravity.CENTER)
        if (showRing) face.addView(ProfileRingView(context, PRing.tierOf(st)).apply { tag = "myRing" },
            LayoutParams(box, box, Gravity.CENTER))
    }
    fun myPhotoRaws(): List<String> {
        TrueFindArt.selected(MyRing.avatar)?.let { return listOf("asset:$it") }
        val full = HomeRules.originalPhoto(me)
        return listOf(HomeRules.thumbOf(me, full), full).filter { it.isNotEmpty() }
    }

    // ═════════════════ drawing the data ═════════════════
    /**
     * What the Online and #New rows were last made from. Every server answer (the coins, the daily coins, the rates,
     * my name) drew Home again, and each time all the people were sorted again with their dates — 60–280 ms with the
     * screen held on the owner's phone (page speed report, 3 Dec 2026). The people are now looked at again only when
     * the people themselves (or who I am) changed.
     */
    private fun render() {
        Perf.lap("<")
        refreshBoxes()
        if (::dailySlide.isInitialized) dailySlide.set(daily, claiming)
        if (::dailyStrip.isInitialized) dailyStrip.set(daily, claiming)
        paintGoldenDaily()
        refreshMyPortrait()
        // (only when the words change: setting the same words again lays the page out again)
        setIfNew(hiText, HomeRules.firstName(me).let { if (it.isEmpty()) "Hi there" else "Hi, $it" })
        setIfNew(coinText, coins?.let { Tf.inr(it) } ?: "…")
        rm.setRates(rates)
        // join card instead of the page body (not a member of this app yet)
        if (needsApp.isNotEmpty()) {
            if (joinCard == null) { joinCard = sheets.joinCard(needsApp) { needsApp = ""; render(); loadAllNow() }; column.addView(joinCard, 1, LinearLayout.LayoutParams(-1, -2).apply { topMargin = m.pi(14f); leftMargin = m.pi(16f); rightMargin = m.pi(16f) }) }
            body.forEach { it.visibility = GONE }
            drawnPeople = NOT_YET
            return
        } else {
            joinCard?.let { column.removeView(it) }; joinCard = null
            body.forEach { if (it.visibility != VISIBLE) it.visibility = VISIBLE }
        }
        val forKey = Who(myIds(), myGender(), Showcase.on, rates).key   // (the cards show the rate)
        if (profiles === drawnPeople && forKey == drawnFor) return
        drawnPeople = profiles; drawnFor = forKey
        // the people not here yet (first open): three shimmering cards in each row, not "No one is online" (owner, 4 Dec 2026)
        if (profiles == null) { showSkeleton(); return }
        // sorted already, off the main thread, for these people and this "me" (else — e.g. my profile came after the
        // people — sorted here, the same way)
        Perf.lap("home render: the top, the boxes")
        val pre = prep
        if (pre != null && pre.profiles === profiles && pre.forKey == forKey) {
            renderOnline(pre.online)
            Perf.lap("home render: Online (sorted off the main thread)")
            renderNew(pre.news)
            Perf.lap("home render: #New (sorted off the main thread)")
        } else {
            val others = others()
            val myG = myGender()
            renderOnline(onlineOf(others, myG))
            renderNew(newOf(others, myG))
        }
    }
    private fun showSkeleton() {
        onlineEmpty.visibility = GONE
        onlineGrid.visibility = VISIBLE
        newBox.visibility = VISIBLE
        onlineKeys = SKELETON; newKeys = SKELETON
        fillGrid(onlineGrid, List(3) { { TfShimmer.homeCard(context, m) } }) {}
        fillGrid(newGrid, List(3) { { TfShimmer.homeCard(context, m) } }) {}
        // (the skeleton cards are the ticket's height)
        for (g in listOf(onlineGrid, newGrid)) for (i in 0 until g.childCount) g.getChildAt(i).layoutParams.height = m.pi(TK.HOME_PROFILE_HEIGHT)
    }
    private fun setIfNew(t: TextView, words: String) { if (t.text.toString() != words) t.text = words }

    private fun loadAllNow() { loadMe(); loadWallet(); loadPeople(); loadDaily(); loadLounges() }

    /** the Audio Rooms live now (the same list as Live Room: liveRoom "home") for Audio Lounges */
    private fun loadLounges(done: (() -> Unit)? = null) {
        if (Demo.on && Demo.liveHome) { if (::lounges.isInitialized) lounges.set(Demo.liveHomeData()); done?.invoke(); return }
        if (!Api.ready && LiveApi.fake == null) { if (::lounges.isInitialized) lounges.set(null); done?.invoke(); return }
        if (loungesLoading) { done?.invoke(); return }
        loungesLoading = true
        LiveApi.call("home") { r ->
            loungesLoading = false
            loungesAt = android.os.SystemClock.elapsedRealtime()
            if (::lounges.isInitialized) { if (r.ok) lounges.set(r.data) else lounges.set(null) }
            done?.invoke()
        }
    }
    private fun loungesDue() = android.os.SystemClock.elapsedRealtime() - loungesAt > 120_000L

    private fun otherGender(list: List<JSONObject>, myG: String): List<JSONObject> =
        list.filter { val g = HomeRules.genderOf(it); myG.isEmpty() || g.isEmpty() || g != myG }

    /** Online's people: online right now (free first), the other gender (the sorter's thread or the main thread) */
    private fun onlineOf(others: List<JSONObject>, myG: String): List<JSONObject> =
        // (each person's "free" worked out once, not again at every comparison of the sort)
        otherGender(others.filter { HomeRules.isOnline(it) }, myG).map { it to HomeRules.isFree(it) }
            .sortedWith(compareByDescending<Pair<JSONObject, Boolean>> { if (it.second) 1 else 0 }).map { it.first }
            // the owner's demo Aarav in Crystal Glow is the first card (owner, 8 Dec 2026: "डेमो वाली प्रोफाइल पर … लगा के भी दिखा")
            .let { l -> l.partition { Showcase.isShow(it) && it.optString("card_style") == "pr_crystal" }.let { (a, b) -> a + b } }

    /** #New's people: the newest who joined, the other gender, 20 (the sorter's thread or the main thread) */
    private fun newOf(others: List<JSONObject>, myG: String): List<JSONObject> =
        // (each date read once, not again at every comparison of the sort)
        otherGender(others, myG).map { it to Tf.ms(it.optString("created_date")) }.sortedByDescending { it.second }.map { it.first }.take(20)

    /** Online: people online right now (free first), the other gender — three cards; Random match's ring shows four of them */
    private fun renderOnline(list: List<JSONObject>) {
        val myG = myGender()
        // (owner, 7 Dec 2026: they take turns popping up round Tap to talk, 4 … 12 at a time)
        rm.setFaces(list.take(20).mapIndexed { i, p -> ringFaceOf(p, i, myG) })
        val faces = loungeFaces(list)
        if (::lounges.isInitialized) lounges.setFaces(faces)
        pages.nav.setGameFaces(faces)
        val top = list.take(20)
        onlineEmpty.visibility = if (top.isEmpty()) VISIBLE else GONE
        onlineGrid.visibility = if (top.isEmpty()) GONE else VISIBLE
        val keys = top.joinToString("|") { (HomeRules.idOf(it).ifEmpty { it.optString("id") }) + ":" + HomeRules.firstName(it) + ":" + it.optString("card_style") + ":" + it.optString("card_face") + ":" + it.optString("card_avatar") + ":" + langOf(it) + ":" + HomeRules.genderOf(it) } + "|" + myG + "|" + rates.joinToString(",")
        if (keys == onlineKeys) return
        val firstLoad = onlineKeys == SKELETON
        onlineKeys = keys
        val styles = ticketStyles(top, false)
        fillGrid(onlineGrid, top.mapIndexed { i, p -> {
            // owner, 4 Dec 2026: Voice call and Video call take turns along the row (Voice, Video, Voice …)
            val vid = i % 2 == 1
            TK.Card(context, m, styles[i], HomeRules.firstName(p).ifEmpty { "Member" }, faceOf(p, i, myG), true, false,
                if (vid) "Video call" else "Voice call", if (vid) TK.Icon.VIDEO else TK.Icon.PHONE,
                { person(p) }, { if (Showcase.isShow(p)) say(Showcase.SAY) else callPerson(p, if (vid) "video" else "voice") }, tierOf(p, i), langOf(p),
                rate = rateOf(if (vid) "video" else "voice"), homeTint = i % 3)
        } }, keepSkeleton = firstLoad) { pages.go("/explore") }
    }

    /** #New: the newest people who joined (the other gender) — three cards; Chat opens the chat with them ([chatWith]) */
    private fun renderNew(list: List<JSONObject>) {
        val myG = myGender()
        newPeople = list
        newBox.visibility = if (list.isEmpty()) GONE else VISIBLE
        val keys = list.joinToString("|") { (HomeRules.idOf(it).ifEmpty { it.optString("id") }) + ":" + HomeRules.isOnline(it) + HomeRules.firstName(it) + ":" + it.optString("card_style") + ":" + it.optString("card_face") + ":" + it.optString("card_avatar") + ":" + langOf(it) + ":" + HomeRules.genderOf(it) } + "|" + myG + "|" + rates[0]
        if (keys == newKeys) return
        val firstLoad = newKeys == SKELETON
        newKeys = keys
        val styles = ticketStyles(list, true)
        fillGrid(newGrid, list.mapIndexed { i, p -> {
            TK.Card(context, m, styles[i], HomeRules.firstName(p).ifEmpty { "Member" }, faceOf(p, i + 3, myG), HomeRules.isOnline(p), true,
                "Chat", TK.Icon.NONE, { person(p) }, { chatWith(p) }, tierOf(p, i), langOf(p), rate = WData.PLANS.firstOrNull { it.key == "day" }?.coins ?: WData.fromCoins, rateUnit = "day", homeTint = 3 + i % 3)   // (owner, 7 Dec 2026: the day plan, 36 coins)
        } }, keepSkeleton = firstLoad) { pages.go("/explore") }
    }

    /**
     * the ring round a card's photo. Owner, 8 Dec 2026: the rings are Premium Profile Templates (PhotoRings.kt) — the one
     * the person uses (card_style "pr_…": Silver 5, Gold 15, Crystal Glow 49 coins), Bronze (free) when they have none.
     * The owner's demo people keep gold · silver · bronze in turn along the row (4 Dec 2026), and Aarav wears Crystal
     * Glow (owner, 8 Dec 2026: "डेमो वाली प्रोफाइल पर एक पर लगा के भी दिखा", Showcase).
     */
    private fun tierOf(p: JSONObject, i: Int): Int {
        val cs = p.optString("card_style")
        if (Showcase.isShow(p) && !PRing.isRing(cs)) return i % 3
        return PRing.tierOf(cs)
    }
    /** the language on a person's profile (their first one); "Hindi" when they have not set one */
    private fun langOf(p: JSONObject): String {
        val a = p.optJSONArray("languages")
        val first = if (a != null && a.length() > 0) a.optString(0) else p.optString("language")
        return first.trim().takeIf { it.isNotEmpty() && it != "null" } ?: "Hindi"
    }

    /** a person's card (Voice / Video) — a showcase person only says it is a demo */
    private fun person(p: JSONObject) { if (Showcase.isShow(p)) say(Showcase.SAY) else sheets.person(p) }

    /**
     * Chat on Home (owner, 7 Dec 2026: "होम पेज पर … चैट क्लिक करता है, तो ऑटो हाय चला जाए"): the chat with this person
     * opens at once and "Hi 👋" goes by itself — the server sends it (reconnect "start"; no earlier call needed). A boy's
     * new chat with a girl who is offline goes to a girl who is online ("दूसरे के पास चली जाए जो ऑनलाइन है"): the chat that
     * opens is hers, and a short note says so. Out of free messages (2 a chat, 3 new chats a day): the plan card.
     */
    private var chatOpening = ""
    /** the people on #New's cards (test pictures tap the first one's Chat) */
    private var newPeople: List<JSONObject> = emptyList()
    private fun chatWith(p: JSONObject) {
        if (Showcase.isShow(p)) { say(Showcase.SAY); return }
        val uid = HomeRules.idOf(p)
        if (uid.isEmpty() || chatOpening.isNotEmpty()) return
        chatOpening = uid
        Api.invoke("reconnect", JSONObject().put("action", "start").put("other_user_id", uid)) { r ->
            chatOpening = ""
            val d = r.data
            val id = d.optString("match_id")
            if (!r.ok || id.isEmpty()) {
                say(d.optString("message").ifEmpty { d.optString("error") }.takeIf { it.isNotEmpty() && it.length < 120 } ?: "Could not open the chat. Please try again.")
                return@invoke
            }
            val card = d.optJSONObject("other") ?: p
            val photo = HomeRules.photoOf(card)
            val other = JSONObject().put("user_id", HomeRules.idOf(card).ifEmpty { uid }).put("name", HomeRules.fullName(card))
                .put("photo", photo).put("photo_thumb", card.optString("photo_thumb")).put("verified", card.optBoolean("verified"))
                .put("online", HomeRules.isOnline(card)).put("age", card.opt("age") ?: JSONObject.NULL).put("gender", card.optString("gender"))
                .put("profile_id", card.optString("id"))
            val open = d.optBoolean("open")
            val free = d.optInt("free_left", 0)
            val chat = JSONObject().put("match_id", id).put("open", open).put("other", other).put("app", "secret")
                .put("free_left", free).put("free_limit", d.optBoolean("free_limit", false))
            // the girl he tapped was offline: the chat (and the Hi) went to a girl who is online now — said in the chat
            // (Home's own note goes the moment Home hides), or here when the plan card opens instead
            val asked = d.optJSONObject("asked")
            val note = if (d.optBoolean("redirected") && asked != null) {
                val was = asked.optString("name").trim().split(Regex("\\s+")).firstOrNull().orEmpty().ifEmpty { "She" }
                val now = HomeRules.firstName(card).ifEmpty { "someone" }
                if (d.optBoolean("hi")) "$was is offline · Hi 👋 sent to $now, who is online now" else "$was is offline · $now is online now"
            } else ""
            if (open || free >= 1) { ChatCache.putChat(chat); if (note.isNotEmpty()) ChatRoom.noteOnOpen = id to note; pages.go("/chat/$id"); return@invoke }
            if (note.isNotEmpty()) say(note)
            // no free message left here: the plan card (1 Reconnect → unlimited chat + calls), then the chat
            val w = pages.rootView().width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
            val h = pages.rootView().height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
            ChatCache.putChat(chat)
            val line = if (d.optBoolean("free_limit")) "Free messages are for 3 people a day — used up today" else ""
            ReconnectSheet.show(context, w, h, ReconnectSheet.Person(HomeRules.idOf(card).ifEmpty { uid }, id, HomeRules.fullName(card), card.optString("photo_thumb").ifEmpty { photo }, line),
                { v -> pages.layer.fade(v, 40f) },
                onOpen = { cid -> pages.go("/chat/$cid") },
                onAddCoins = { pages.go("/wallet") })
        }
    }

    /**
     * Each card's ticket (owner, 3 Dec 2026): a premium template the person bought (card_style); the owner's demo
     * people one each (every card in a row different); everyone else a style for everyone by their id, never the same
     * as another card in the row while styles are left.
     */
    private fun ticketStyles(list: List<JSONObject>, newRow: Boolean): List<TK.Style> =
        TK.forRow(
            list.map { HomeRules.idOf(it).ifEmpty { it.optString("id") } },
            list.map { it.optString("card_style").takeIf { s -> s.isNotEmpty() && s != "null" } },
            list.map { if (Showcase.isShow(it)) it.optString("id").removePrefix("show-").toIntOrNull() else null },
            newRow)

    /**
     * the cards' row: rigid native tickets, with horizontal scrolling only when there is overflow.
     * A vertical drag starting on a profile must continue scrolling the Home page.
     */
    private fun rowScroller(row: LinearLayout): View = SolidProfileRow(context).apply {
        clipChildren = false; clipToPadding = false
        setPadding(0, m.pi(4f), 0, m.pi(10f))
        isFillViewport = true
        addView(row, LayoutParams(-1, -2))
    }

    /**
     * three equal cards in view, 9 apart (an empty place keeps the size when there are fewer); more slide sideways,
     * and after the last one comes a "See more" card (owner, 4 Dec 2026: "20 प्रोफाइल पूरी देखने के बाद … सी मोर
     * आना चाहिए", like FRND's "See More Rooms") that opens the same page as the row's "See all"
     */
    private fun fillGrid(grid: LinearLayout, cards: List<() -> View>, keepSkeleton: Boolean = false, onMore: () -> Unit) {
        fills.remove(grid)?.let { grid.removeCallbacks(it) }
        val viewport = grid.parent as? SolidProfileRow
        viewport?.setOnScrollChangeListener(null)
        val gap = m.pi(TK.HOME_PROFILE_GAP)
        val inset = m.pi(TK.HOME_PROFILE_INSET)
        val cw = ((resources.displayMetrics.widthPixels - 2 * inset - 2 * gap) / 3).coerceAtLeast(1)
        val stride = (cw + gap).coerceAtLeast(1)
        val n = maxOf(3, cards.size)
        val ready = BooleanArray(n)
        fun lp(i: Int) = LinearLayout.LayoutParams(cw, -2).apply { if (i > 0) leftMargin = gap }
        fun make(i: Int): View {
            ready[i] = true
            return cards.getOrNull(i)?.invoke() ?: View(context)
        }
        // Keep the entire scroll range from the first frame. Only bind visible cards and
        // a small look-ahead. A fling can skip directly to the end of the row.
        val first = ((viewport?.scrollX ?: 0) / stride).coerceIn(0, n - 3)
        // The initial three shimmer views already reserve the correct card height.
        // Replace them in place, a frame at a time, instead of constructing six tickets at once.
        val reuse = keepSkeleton && grid.childCount == 3 && viewport != null && cards.isNotEmpty()
        if (!reuse) grid.removeAllViews()
        for (i in grid.childCount until n) {
            val child = if ((!reuse && i in first..first + 2) || viewport == null) make(i)
                else android.widget.Space(context)
            grid.addView(child, lp(i))
        }
        if (viewport == null || (n <= 3 && !reuse)) return
        if (n > 3) grid.addView(seeMoreCard(onMore), LinearLayout.LayoutParams(cw, -1).apply { leftMargin = gap })
        var pending = false
        val binder = object : Runnable {
            override fun run() {
                pending = false
                if (fills[grid] !== this) return
                if (cardBinding.begin(android.os.SystemClock.uptimeMillis())) {
                    android.view.Choreographer.getInstance().postFrameCallback { cardBinding.nextFrame() }
                }
                val width = viewport.width.coerceAtLeast(3 * cw)
                while (true) {
                    val i = cardBinding.next(ready, viewport.scrollX, width, stride)
                    if (i < 0) break
                    if (cardBinding.exhausted(android.os.SystemClock.uptimeMillis())) {
                        pending = true
                        grid.postOnAnimation(this)
                        return
                    }
                    val child = make(i)
                    grid.removeViewAt(i)
                    grid.addView(child, i, lp(i))
                }
                if (ready.all { it }) {
                    viewport.setOnScrollChangeListener(null)
                    fills.remove(grid)
                }
            }
        }
        fills[grid] = binder
        fun schedule() {
            if (!pending) { pending = true; grid.postOnAnimation(binder) }
        }
        viewport.setOnScrollChangeListener { _, _, _, _, _ -> schedule() }
        schedule()
    }

    /** the "See more" card at the end of a row: the app's purple, a round arrow, "See more" under it */
    private fun seeMoreCard(onMore: () -> Unit): View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
        background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Ui.c("#8B5CF6"), Ui.c("#6D28D9"))).apply { cornerRadius = m.px(18f) }
        contentDescription = "See more"
        val ring = FrameLayout(context).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.argb(46, 255, 255, 255)); setStroke(m.pi(1.5f), Color.WHITE) }
        }
        ring.addView(SvgView(context, Svg.of(SEE_MORE_ARROW), Color.WHITE).apply { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO },
            FrameLayout.LayoutParams(m.pi(22f), m.pi(22f), Gravity.CENTER))
        addView(ring, LinearLayout.LayoutParams(m.pi(46f), m.pi(46f)))
        addView(HD.tx(context, m, "See more", 13.5f, Color.WHITE, 800).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(-2, -2).apply { topMargin = m.pi(10f) })
        setOnClickListener { onMore() }
        Ui.pressable(this, 0.95f)
    }

    // Home draws the cards from inside its own init (render()), before the lines down here have run: a plain val —
    // and even a "by lazy" one — is still null at that moment, and the app closed on open (2–3 Dec 2026).
    // The lists live in the companion object (made once, before any Home exists); these getters keep no field of their own.
    private val girlAv: List<String> get() = FACES_GIRL
    private val girlRing: List<String> get() = FACES_GIRL_RING
    private val boys: List<String> get() = FACES_BOY

    /** a person's picture: the design's illustrated girls (six), the app's faces for boys; by their id, neighbours differ */
    private fun faceOf(p: JSONObject, i: Int, myG: String): String {
        TrueFindArt.selected(p.optString("card_avatar"))?.let { return it }
        // a demo person with a face of their own (Aarav, owner 8 Dec 2026)
        p.optString("photo").takeIf { MemberPortraits.bundled(it) }?.let { return it.removePrefix("asset:") }
        p.optString("card_face").takeIf { it.isNotEmpty() && it != "null" }?.let { return MemberPortraits.artwork(it) }
        val boy = HomeRules.genderOf(p) == "m" || (HomeRules.genderOf(p).isEmpty() && myG == "f")
        val set = if (boy) boys else girlAv
        val n = (HomeRules.hash(HomeRules.idOf(p).ifEmpty { p.optString("id").ifEmpty { i.toString() } }) % set.size).toInt()
        return set[n]
    }
    /**
     * The small round faces on the two Video Lounges that show while no room is live (owner, 5 Dec 2026: real profile
     * pictures, not colours): the people online now, each in the face the Online cards give them, then the app's own
     * faces so there are always seven, all different.
     */
    private fun loungeFaces(people: List<JSONObject>): List<String> {
        val myG = myGender()
        val real = people.take(7).mapIndexed { i, p -> faceOf(p, i, myG) }
        val pad = boys.indices.flatMap { i -> listOf(boys[(i * 3) % boys.size], girlAv[i % girlAv.size]) }
        return (real + pad).distinct().take(7)
    }

    /** the same person's face, closer, for Random match's ring */
    private fun ringFaceOf(p: JSONObject, i: Int, myG: String): String {
        val f = faceOf(p, i, myG)
        val k = girlAv.indexOf(f)
        return if (k >= 0) girlRing[k] else f
    }

    // ═════════════════ actions ═════════════════

    fun goEarn() {
        val me = me
        if (me == null) { pages.go("/profile"); return }
        val female = myGender() == "f"
        val st = if (female) HomeRules.creatorStatus(me) else HomeRules.hostStatus(me)
        if (st == "approved") pages.go("/wallet?tab=earnings") else pages.go("/profile?open=${if (female) "creator" else "host"}")
    }

    // ── Daily Free Coins ──
    private fun openClaim() { if (daily != null) { claimOpen = true; DailyClaimSheet.open(this, pages, daily!!, HomeRules.firstName(me), firstTime()) { claimOpen = false } } }
    private fun firstTime(): Boolean = !prefs.getBoolean("tf_daily_ever", false) && (daily?.streak?.done ?: 0) == 0

    /** The pop-up opens by itself once a day (per user, Indian date) when today's coins are ready. */
    private fun maybePop() {
        val d = daily ?: return
        if (!dailyFresh || !d.ready || needsApp.isNotEmpty() || claimOpen || !shown) return
        if (pages.preview.isNotEmpty()) return   // test screens: the pop-up opens only when asked ("daily")
        val key = "tf_daily_pop:${me?.optString("_uid")?.ifEmpty { null } ?: "me"}"
        val today = Tf.todayIst()
        if (prefs.getString(key, "") == today) return
        main.postDelayed({
            if (!shown || claimOpen || prefs.getString(key, "") == today) return@postDelayed
            prefs.edit { putString(key, today) }
            openClaim()
        }, 700)
    }

    /** Claims today's coins. quiet: the pop-up shows the result itself. → ok / already / error */
    fun claimDaily(quiet: Boolean, done: (ok: Boolean, already: Boolean, amount: Int, day: Int, error: String) -> Unit) {
        if (claiming) { done(false, false, 0, 0, ""); return }
        claiming = true; render()
        Api.invoke("claimDailyCoins", JSONObject()) { r ->
            claiming = false
            val d = r.data
            if (r.ok) {
                val amount = HomeRules.num(d.opt("claimed")).toInt().takeIf { it > 0 } ?: HomeRules.num(d.opt("amount")).toInt().takeIf { it > 0 } ?: 10
                daily = parseDaily(d, false, amount)
                val v = d.optJSONObject("wallet")?.opt("coins")
                if (v != null && v != JSONObject.NULL) coins = HomeRules.num(v).toLong() else loadWallet()
                val day = HomeRules.num(d.optJSONObject("streak")?.opt("done")).toInt()
                prefs.edit { putBoolean("tf_daily_ever", true) }
                render()
                Sounds.play(Sounds.COINS)
                if (!quiet) say("$amount free coins added")
                done(true, false, amount, if (day > 0) day else 1, "")
            } else if (d.has("next_at") && !d.isNull("next_at")) {
                daily = parseDaily(d, false)
                render()
                say("You already claimed today's coins")
                done(false, true, 0, 0, "")
            } else {
                render()
                val msg = Tf.err(r, "Could not claim the coins. Please try again.")
                if (!quiet) say(msg)
                done(false, false, 0, 0, msg)
            }
        }
    }

    fun say(text: String) = pages.toast.show(text, bottomPx = pages.nav.barPx + Ui.dpi(16f))

    // ── calls ──
    private var calling = ""
    private var matchRun = 0
    private var lastMatch = ""
    val callingType: String get() = calling

    fun showCoins(type: String, d: JSONObject) {
        val rate = HomeRules.num(d.opt("rate")).toInt().takeIf { it > 0 } ?: rateOf(type)
        val bal = if (d.has("balance") && !d.isNull("balance")) HomeRules.num(d.opt("balance")).toLong() else (coins ?: 0L)
        sheets.dialog("Add coins to call", "${if (type == "video") "Video" else "Voice"} calls cost $rate coins per minute. Your balance is ${Tf.inr(bal)} coins.", "Add coins") { pages.go("/wallet") }
    }

    /**
     * Call one person (Weekly Top Creators / the person sheet). Server busy (read limit): wait as asked (≤ 12 s) and try once more.
     * The "Calling …" screen shows at the first tap (owner, 19 Nov: the call screen came only seconds later, so he tapped
     * "Video Call" again and again); Cancel there (or Back) stops it, and a call that was already made then is ended.
     */
    private var callRun = 0
    /** the tap being started now (Cancel ends whatever it made) */
    private var starting: CallStart.Handle? = null
    fun callPerson(p: JSONObject, type: String) {
        if (calling.isNotEmpty()) return
        calling = type
        val run = ++callRun
        sheets.refreshPerson()
        sheets.showMatching(type, "direct", HomeRules.firstName(p)) { cancelCall() }
        // one tap = one call: a lost / busy answer is asked again by itself (the server answers with the call this tap
        // already made), and a start that never got through is closed on the server (CallStart, 23 Nov)
        starting = CallStart.start(HomeRules.idOf(p), type) { r ->
            if (run != callRun) return@start
            starting = null
            val id = r.data.optJSONObject("call")?.optString("id").orEmpty()
            calling = ""
            if (r.ok && id.isNotEmpty()) {
                sheets.hideMatching()
                sheets.closeAll()
                // the call screen knows at once who is being called (name, photo) and whether it is a video call
                pages.go("/call/$id", peerHint(p).put("type", type))
                return@start
            }
            val d = r.data
            val st = r.status
            // they are on another call: never "<name> is busy" (owner, 23 Nov evening) — the call goes to someone else
            // by itself, the same way as Random Match (the "Calling …" screen turns into "Finding someone for you…")
            if (CallRules.busyKind(st, d.optString("error"), d.optString("code")) == CallRules.Busy.PEER) {
                startRandom(type, insteadOf = HomeRules.idOf(p)); return@start
            }
            sheets.hideMatching()
            sheets.closePersonAndAll()
            val busy = CallStart.busyDialog(r, HomeRules.firstName(p))
            when {
                st == 402 || d.optString("error") == "insufficient_coins" -> showCoins(type, d)
                // I am on another call myself (my other call is still on)
                busy != null -> sheets.dialog(busy.first, busy.second)
                else -> {
                    val why = d.optString("detail").take(160)
                    val code = if (r.ok) "no_call" else if (st > 0) "code $st${if (why.isNotEmpty()) ": $why" else ""}" else "Network Error"
                    val base = if (r.ok) "Something went wrong. Please try again." else Tf.err(r, "Something went wrong. Please try again.")
                    sheets.dialog("Couldn't connect", "$base ($code)")
                }
            }
        }
    }

    /** Cancel on the "Calling …" screen of a direct call (or Back): nothing rings */
    fun cancelCall() {
        if (calling.isEmpty()) return
        callRun += 1
        // nothing rings: a call this tap already made is ended at once
        starting?.cancel(); starting = null
        calling = ""
        sheets.hideMatching()
        sheets.refreshPerson()
    }

    /**
     * Random Match: searches without stopping until someone picks up — no "No one is free" pop-up, no second tap
     * (owner, 21 Nov). One creator at a time rings for 12 s, then the next (RandomSearch). Cancel / Back stops it.
     */
    private var search: RandomSearch? = null
    /**
     * [insteadOf]: a call that found that person on another call (Home, or Call Back's buttons) goes to someone else by
     * itself (owner, 23 Nov evening) — the "Calling …" screen (if up) turns into the search.
     */
    fun startRandom(type: String, insteadOf: String = "") {
        if (sheets.matching && insteadOf.isEmpty()) return
        search?.cancel(); search = null // (never two searches at once)
        val run = ++matchRun
        sheets.closeConfirm()
        sheets.showMatching(type, "search", "") { cancelRandom() }
        val s = RandomSearch(type, object : RandomSearch.Host {
            override fun stage(stage: String, name: String, photo: String) {
                if (run != matchRun) return
                // ("random": the calling screen with its Cancel — the search can be stopped while she rings too)
                if (stage == "search") sheets.showMatching(type, "search", "") { cancelRandom() }
                else sheets.showMatching(type, "random", name) { cancelRandom() }
            }
            override fun found(callId: String, peer: JSONObject) {
                if (run != matchRun) return
                search = null
                lastMatch = ""
                sheets.hideMatching()
                if (insteadOf.isNotEmpty()) sheets.closePersonAndAll() // (the pop-up of the one who was on another call)
                pages.go("/call/$callId", JSONObject().put("peer", peer).put("type", type))
            }
            override fun onCoins(data: JSONObject) { if (run != matchRun) return; search = null; sheets.hideMatching(); showCoins(type, data) }
            override fun onStop(title: String, text: String) { if (run != matchRun) return; search = null; sheets.hideMatching(); sheets.dialog(title, text) }
        }, insteadOf)
        search = s
        s.start()
    }

    fun cancelRandom() { matchRun += 1; search?.cancel(); search = null; sheets.hideMatching() }

    /** what the call screen shows before it has loaded anything (the web's location.state.peer) */
    private fun peerHint(p: JSONObject) = JSONObject().put("peer", JSONObject().put("name", HomeRules.firstName(p)).put("photo", HomeRules.listPhoto(p, HomeRules.photoOf(p))))

    /** test mode only: open one pop-up so the emulator can photograph it */
    fun previewOpen(what: String) {
        val first = others().firstOrNull()
        when (what) {
            "confirm" -> sheets.confirm("video")
            "person" -> first?.let { sheets.person(it) }
            "all" -> sheets.allCreators()
            "all2" -> sheets.allCreators().previewScroll()
            "daily" -> openClaim()
            "dialog" -> sheets.safety("verified")
            "match" -> sheets.showMatching("video", "search", "") { cancelRandom() }
            "toast" -> say("10 free coins added · day 2 streak")
            // (6 Dec 2026) the lounges row slid to the game box; "play": its Play button tapped (opens Games);
            // "board": the header's Leaderboard button tapped
            "lounge2", "play", "board" -> main.postDelayed({
                (lounges.getChildAt(1) as? android.widget.HorizontalScrollView)?.let { it.scrollTo(it.getChildAt(0).width, 0) }
                val found = ArrayList<View>()
                val label = if (what == "board") "Leaderboard" else "Play"
                column.findViewsWithText(found, label, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION)
                if (what != "lounge2") main.postDelayed({ found.firstOrNull { it.contentDescription == label }?.performClick() }, 600)
            }, 2500)
            // (a moment later: the cards come with the people, and the page grows)
            "scroll1" -> main.postDelayed({ scroll.scrollTo(0, (column.height * 0.33f).toInt()) }, 2500)
            // (owner, 7 Dec 2026) #New's row in view — its Chat pill "36/day"; "newchat": its first card's Chat tapped (the
            // chat opens with the Hi sent, or the plan card when today's free chats are used up)
            "newrow", "newchat" -> main.postDelayed({
                (newGrid.parent?.parent as? View)?.let { scroll.scrollTo(0, (it.top - m.pi(40f)).coerceAtLeast(0)) }
                if (what == "newchat") main.postDelayed({ newPeople.firstOrNull { !Showcase.isShow(it) }?.let { chatWith(it) } }, 800)
            }, 2500)
            "scroll2" -> main.postDelayed({ scroll.scrollTo(0, (column.height * 0.62f).toInt()) }, 2500)
            "scroll3" -> main.postDelayed({ scroll.scrollTo(0, column.height) }, 2500)
            // the rows' ends: both rows slid to the end (See more); the old "stretch" preview now shows a rigid row.
            // "press": the first Online card's button held down
            "seemore", "stretch", "press", "rows" -> main.postDelayed({
                (onlineGrid.parent?.parent as? View)?.let { scroll.scrollTo(0, (it.top - m.pi(6f)).coerceAtLeast(0)) }
                for (g in listOf(onlineGrid, newGrid)) {
                    val hs = g.parent as? SolidProfileRow ?: continue
                    if (what != "press" && what != "rows") hs.scrollTo(g.width, 0)
                }
                if (what == "press") {
                    val card = onlineGrid.getChildAt(0) as? ViewGroup
                    val btn = (0 until (card?.childCount ?: 0)).map { card!!.getChildAt(it) }.lastOrNull { it.hasOnClickListeners() }
                    btn?.let { Press.down(it, .94f) }
                }
            }, 2500)
            // the ticket cards (3 Dec 2026): Online at the top of the screen, both rows slid on by (n − 1) × 3 cards
            else -> if (what.startsWith("cards")) main.postDelayed({
                val n = (what.removePrefix("cards").toIntOrNull() ?: 1).coerceAtLeast(1) - 1
                (onlineGrid.parent?.parent as? View)?.let { scroll.scrollTo(0, (it.top - m.pi(6f)).coerceAtLeast(0)) }
                for (g in listOf(onlineGrid, newGrid)) {
                    val hs = g.parent as? android.widget.HorizontalScrollView ?: continue
                    val step = (g.getChildAt(1)?.left ?: 0) - (g.getChildAt(0)?.left ?: 0)
                    hs.scrollTo(step * 3 * n, 0)
                }
            }, 2500)
        }
    }

    /** Test mode: made-up data straight away. */
    fun previewData() { loadAllNow(); loadRates() }

    override fun onAttachedToWindow() { super.onAttachedToWindow() }

    companion object {
        /** the photo's box at the top-left, ring included (owner, 8 Dec 2026: 44 → 54, so the ring shows and the photo keeps its size) */
        const val FACE = 54f
        /** render(): the people not drawn yet */
        private val NOT_YET = Any()
        private const val SKELETON = "\u0000skeleton"
        /** the arrow inside the See more card's ring */
        private const val SEE_MORE_ARROW = """<svg viewBox="0 0 24 24"><path d="M9 5l7 7-7 7" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"/></svg>"""
        private val FACES_GIRL = TrueFindArt.women.map(TrueFindArt::path)
        private val FACES_GIRL_RING = FACES_GIRL
        private val FACES_BOY = TrueFindArt.men.map(TrueFindArt::path)
    }
}

/** The Verification bar (VerifyBar of HomeView.jsx). */
@SuppressLint("ViewConstructor")
class VerifyBarView(ctx: Context, private val m: Zm, private val onOpen: () -> Unit) : LinearLayout(ctx) {
    private val ring = StepRing(ctx)
    private val seal = SvgView(ctx, Svg.of(HomeArt.SEAL_FULL))
    private val main: TextView
    private val capText: TextView
    private val capTicks = LinearLayout(ctx)
    private val right = FrameLayout(ctx)
    private var v: HomeRules.Verify? = null
    private var drawn = "?"

    init {
        orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(m.pi(11f), 0, m.pi(12f), 0)
        val icon = FrameLayout(ctx)
        icon.addView(ring, FrameLayout.LayoutParams(-1, -1)); icon.addView(seal, FrameLayout.LayoutParams(-1, -1))
        addView(icon, LayoutParams(m.pi(42f), m.pi(42f)).apply { rightMargin = m.pi(11f) })
        val mid = LinearLayout(ctx).apply { orientation = VERTICAL }
        mid.addView(Tf.tpx(ctx, "VERIFICATION", m.px(10.5f), Ui.c("#5B3BE8")).apply {
            letterSpacing = 0.9f / 10.5f
            compoundDrawablePadding = m.pi(4f)
            setCompoundDrawablesWithIntrinsicBounds(SvgDrawable(HomeGlyph.shield("#6C3BEF", true), 10f * m.z), null, null, null)
        })
        main = Tf.tpx(ctx, "Checking…", m.px(16f), Ui.c("#1B192C")).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        mid.addView(main, LayoutParams(-1, -2).apply { topMargin = m.pi(2f) })
        capText = Tf.tpx(ctx, "", m.px(12f), Ui.c("#6C3BEF")).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        mid.addView(capText, LayoutParams(-1, -2).apply { topMargin = m.pi(2f) })
        capTicks.orientation = HORIZONTAL; capTicks.gravity = Gravity.CENTER_VERTICAL
        mid.addView(capTicks, LayoutParams(-1, -2).apply { topMargin = m.pi(2f) })
        addView(mid, LayoutParams(0, -2, 1f).apply { rightMargin = m.pi(11f) })
        addView(right, LayoutParams(-2, -2))
        setOnClickListener { if (v != null) onOpen() }
        Ui.pressable(this, 0.985f)
        set(null)
    }

    fun set(nv: HomeRules.Verify?) {
        val key = nv?.let { "${it.state}|${it.left}|${it.waiting}|${it.step}|${it.tf}|${it.sd}" } ?: ""
        if (key == drawn) return
        drawn = key
        v = nv
        val st = nv?.state ?: ""
        val full = st == "full"; val tf = st == "tf"; val wait = nv?.waiting == true
        background = if (full) GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Ui.c("#F1EEFF"), Color.WHITE, Color.WHITE)).apply {
            cornerRadius = m.px(18f); setStroke(max(1, m.pi(1f)), Ui.c("#DFD8FF"))
        } else Tf.boxPx(Color.WHITE, m.px(18f), max(1f, m.px(1f)), Ui.c("#E2E8F2"))
        fun plural(n: Int) = "$n step${if (n == 1) "" else "s"} left"
        main.text = if (nv == null) "Checking…" else if (full) "Fully Verified" else if (tf) (if (wait) "Reconnect in review" else "Reconnect pending") else plural(nv.left)
        main.setTextColor(if (full) Ui.c("#5325CD") else Ui.c("#1B192C"))
        // icon
        seal.visibility = if (full) VISIBLE else GONE
        ring.visibility = if (full) GONE else VISIBLE
        ring.tf = nv?.tf ?: listOf("todo", "todo", "todo"); ring.sd = nv?.sd ?: listOf("todo")
        ring.glyph = if (tf) HomeGlyph.shield("#16A34A", true) else HomeGlyph.shield(if (wait) "#B45309" else "#6C3BEF", false)
        ring.invalidate()
        // caption
        capTicks.removeAllViews()
        if (nv == null) { capText.visibility = GONE; capTicks.visibility = GONE }
        else if (full || tf) {
            capText.visibility = GONE; capTicks.visibility = VISIBLE
            fun tick() = SvgView(context, HomeGlyph.tick())
            capTicks.addView(tick(), LayoutParams(m.pi(11f), m.pi(11f)).apply { rightMargin = m.pi(4f) })
            capTicks.addView(Tf.tpx(context, if (full) "True Find" else "True Find verified", m.px(12f), Ui.c("#15803D")))
            if (full) {
                capTicks.addView(tick(), LayoutParams(m.pi(11f), m.pi(11f)).apply { leftMargin = m.pi(9f); rightMargin = m.pi(4f) })
                capTicks.addView(Tf.tpx(context, "Reconnect", m.px(12f), Ui.c("#15803D")))
            }
        } else {
            capTicks.visibility = GONE; capText.visibility = VISIBLE
            capText.text = if (wait) "${nv.step} · in review" else "Next: ${nv.step}"
            capText.setTextColor(if (wait) Ui.c("#B45309") else Ui.c("#6C3BEF"))
        }
        // right side
        right.removeAllViews()
        if (nv == null) return
        when {
            full -> right.addView(FrameLayout(context).apply {
                background = Tf.circle(Ui.c("#EDE9FF"))
                addView(SvgView(context, Svg.of(HomeArt.CHEV_PURPLE)), FrameLayout.LayoutParams(m.pi(14f), m.pi(14f), Gravity.CENTER))
            }, FrameLayout.LayoutParams(m.pi(30f), m.pi(30f)))
            wait -> right.addView(Tf.tpx(context, "In review", m.px(12f), Ui.c("#B45309")).apply {
                gravity = Gravity.CENTER_VERTICAL
                background = Tf.boxPx(Ui.c("#FEF3C7"), m.px(14f)); setPadding(m.pi(10f), 0, m.pi(10f), 0)
                compoundDrawablePadding = m.pi(5f)
                setCompoundDrawablesWithIntrinsicBounds(SvgDrawable(Svg.of(HomeArt.CLOCK_AMBER), 12f * m.z), null, null, null)
            }, FrameLayout.LayoutParams(-2, m.pi(28f)))
            else -> right.addView(Tf.tpx(context, if (tf) "Verify" else "Continue", m.px(14f), Color.WHITE).apply {
                gravity = Gravity.CENTER
                background = Tf.boxPx(if (tf) Ui.c("#DB2777") else Ui.c("#6C3BEF"), m.px(18f)); setPadding(m.pi(16f), 0, m.pi(16f), 0)
            }, FrameLayout.LayoutParams(-2, m.pi(36f)))
        }
    }
}

/** The TF coin picture as a drawable (img tf-coin-sm). */
class CoinPicDrawable(private val ctx: Context, private val sizeDp: Float) : android.graphics.drawable.Drawable() {
    private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
    override fun getIntrinsicWidth() = Ui.dpi(sizeDp)
    override fun getIntrinsicHeight() = Ui.dpi(sizeDp)
    override fun draw(c: android.graphics.Canvas) {
        val b = Tf.pic(ctx, "home/tf_coin_sm.png") ?: return
        val r = bounds
        val k = min(r.width().toFloat() / b.width, r.height().toFloat() / b.height)
        val w = b.width * k; val h = b.height * k
        c.drawBitmap(b, null, android.graphics.RectF(r.exactCenterX() - w / 2f, r.exactCenterY() - h / 2f, r.exactCenterX() + w / 2f, r.exactCenterY() + h / 2f), p)
    }
    override fun setAlpha(a: Int) { p.alpha = a }
    override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}

/** Pull down at the top of a page to refresh (the child decides when it is at the top). */
class PullHost(ctx: Context) : FrameLayout(ctx) {
    private val g = PullGesture(ctx)
    var canPull: () -> Boolean get() = g.canPull; set(v) { g.canPull = v }
    var onPull: (Float) -> Unit get() = g.onPull; set(v) { g.onPull = v }
    var onRelease: (Float) -> Unit get() = g.onRelease; set(v) { g.onRelease = v }
    override fun onInterceptTouchEvent(e: MotionEvent): Boolean = g.intercept(e)
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean = g.touch(e)
}

/**
 * The pull-down gesture itself, for any page (a page passes its onInterceptTouchEvent / onTouchEvent here).
 * It starts at the same distance the page's own scrolling does (never later), and a page sees a touch before
 * its scroll does, so a pull at the top is always the pull — before 19 Nov the scroll could take it first.
 */
class PullGesture(ctx: Context) {
    var canPull: () -> Boolean = { false }
    var onPull: (Float) -> Unit = {}
    var onRelease: (Float) -> Unit = {}
    private val slop = min(Ui.dp(10f), android.view.ViewConfiguration.get(ctx).scaledTouchSlop.toFloat())
    private var track = false; private var pulling = false
    private var x0 = 0f; private var y0 = 0f; private var d = 0f
    private fun travel(dy: Float): Float { val v = ((dy - slop) / Ui.density).coerceAtLeast(0f) * 0.55f; return if (v <= 60f) v else min(112f, 60f + (v - 60f) * 0.4f) }
    fun intercept(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { pulling = false; track = canPull(); x0 = e.x; y0 = e.y; d = 0f }
            MotionEvent.ACTION_MOVE -> if (track && !pulling) {
                val dx = e.x - x0; val dy = e.y - y0
                if (abs(dx) >= slop || abs(dy) >= slop) { if (dy > 0 && dy > abs(dx) * 1.4f && canPull()) pulling = true else track = false }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (!pulling) track = false
        }
        return pulling
    }
    fun touch(e: MotionEvent): Boolean {
        if (!pulling) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> { d = travel(e.y - y0); onPull(d) }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { pulling = false; track = false; onRelease(if (e.actionMasked == MotionEvent.ACTION_UP) d else 0f); d = 0f }
        }
        return true
    }
}

@Suppress("unused") private val keepVG: Class<*> = ViewGroup::class.java

/** Flat-color samples from the supplied 468x74 strip, with its original diagonal highlight. */
private class ShareStripReferenceBackground(
    private val radius: Float,
    private val edge: Float
) : android.graphics.drawable.Drawable() {
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val rect = android.graphics.RectF()
    private val colors = android.graphics.Color::parseColor
    private val baseColors = arrayOf("#FAE8CE", "#F9E0BE", "#F9DFBC", "#FBDDB9", "#FCDCB5",
        "#FBDAB1", "#FAD8AB", "#FCD6A9", "#FBD4A6", "#F9D2A1").map(colors).toIntArray()
    private val creamColors = arrayOf("#F9E8CE", "#FAE8CE", "#FBE7CE", "#FBE6CA",
        "#FCE5C6", "#FBE2C3", "#FBE2C3").map(colors).toIntArray()
    private val baseStops = floatArrayOf(0f, 0.34f, 0.421f, 0.506f, 0.592f,
        0.677f, 0.763f, 0.848f, 0.934f, 1f)
    private val creamStops = floatArrayOf(0f, 0.25f, 0.335f, 0.421f, 0.506f, 0.592f, 1f)
    private var base: android.graphics.Shader? = null
    private var highlight: android.graphics.Shader? = null
    private var opacity = 255

    override fun onBoundsChange(bounds: android.graphics.Rect) {
        rect.set(bounds)
        val w = rect.width()
        val h = rect.height()
        if (w <= 0f || h <= 0f) return
        fun horizontal(samples: IntArray, stops: FloatArray) = android.graphics.LinearGradient(
            rect.left, rect.top, rect.right, rect.top, samples, stops, android.graphics.Shader.TileMode.CLAMP
        )
        base = horizontal(baseColors, baseStops)
        // The transition runs from x=303 at the top to x=149 at the bottom, in 468px reference coordinates.
        val x = rect.left + w * (303f / 468f)
        val slope = w * (154f / 468f) / h
        val feather = (w * (7f / 468f)) / (1f + slope * slope)
        val mask = android.graphics.LinearGradient(
            x - feather / 2f, rect.top - slope * feather / 2f,
            x + feather / 2f, rect.top + slope * feather / 2f,
            android.graphics.Color.WHITE, android.graphics.Color.TRANSPARENT, android.graphics.Shader.TileMode.CLAMP
        )
        highlight = android.graphics.ComposeShader(horizontal(creamColors, creamStops), mask, android.graphics.PorterDuff.Mode.DST_IN)
    }

    override fun draw(canvas: android.graphics.Canvas) {
        if (rect.isEmpty) return
        paint.style = android.graphics.Paint.Style.FILL
        paint.alpha = opacity
        paint.shader = base
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.shader = highlight
        canvas.drawRoundRect(rect, radius, radius, paint)
        paint.shader = null
        paint.style = android.graphics.Paint.Style.STROKE
        paint.strokeWidth = edge
        paint.color = android.graphics.Color.rgb(227, 199, 159)
        paint.alpha = opacity
        val inset = edge / 2f
        canvas.drawRoundRect(rect.left + inset, rect.top + inset, rect.right - inset, rect.bottom - inset,
            (radius - inset).coerceAtLeast(0f), (radius - inset).coerceAtLeast(0f), paint)
    }

    override fun setAlpha(alpha: Int) { opacity = alpha; invalidateSelf() }
    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }
    @Deprecated("Deprecated by Drawable") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}
