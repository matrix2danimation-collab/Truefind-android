package app.truefind.android

import android.annotation.SuppressLint
import android.content.Context
import app.truefind.android.login.CssBox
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
class HomeScreen(ctx: Context, private val pages: NativePages) : KeepPage(ctx) {

    class Streak(val day: Int, val done: Int, val bonus: Int)
    class Daily(val ready: Boolean, val nextAt: Long, val amount: Int, val streak: Streak?, val busy: Boolean = false)

    private val main = Handler(Looper.getMainLooper())
    private val dm = ctx.resources.displayMetrics
    val m = Zm(min(dm.widthPixels / dm.density, 480f) / 390f)
    private val prefs = ctx.getSharedPreferences("tfhome", 0)
    val sheets = HomeSheets(this, pages)

    // ── data (same names as the web) ──
    var me: JSONObject? = null; private set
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
    private val avatar = FacePic(ctx)
    private val coinText: TextView
    private val hiText: TextView
    private val greetText: TextView
    private val seg: Home36.Seg
    private val hero: Home36.Hero
    private val topRow = LinearLayout(ctx)
    private val verifyBar: VerifyBarView
    private val dailyBox: DailyBox
    private var rmOnline: TextView? = null
    private val body = ArrayList<View>()      // everything under the greeting (hidden behind the join card)
    private var joinCard: View? = null
    private val onlineBox = LinearLayout(ctx)
    private val onlineCount: TextView
    private val onlineRow: CardRow
    private val onlineEmpty: TextView
    private val creatorsBox = FrameLayout(ctx)
    private val creatorsEmpty: TextView
    private var onlineKeys = ""
    private var creatorKeys = ""
    private var creatorsAnimated = false
    private var selCreator: String? = null
    private val spinner = PullSpinner(ctx)

    init {
        background = T36.page()
        clipChildren = false
        scroll.isVerticalScrollBarEnabled = false
        scroll.overScrollMode = View.OVER_SCROLL_NEVER
        scroll.isFillViewport = true
        pull.addView(scroll, LayoutParams(-1, -1))
        addView(pull, LayoutParams(-1, -1))
        val content = FrameLayout(ctx).apply { clipChildren = false }
        scroll.addView(content, LayoutParams(-1, -2))
        // (theme 36, owner 1 Dec 2026: no purple doodle top any more — the Ice Glass Home is on the ice-blue page)
        column.orientation = LinearLayout.VERTICAL
        column.clipChildren = false; column.clipToPadding = false
        column.setPadding(m.pi(16f), 0, m.pi(16f), m.pi(12f) + Ui.dpi(16f))
        content.addView(column, LayoutParams(-1, -2))

        // ══ theme 36 "Ice Glass" (owner, 1 Dec 2026: the Home like the design's picture; his pick: the 36 top, the rest under it) ══
        val side = m.pi(4f)   // the design's 20 at the sides (the page keeps its 16 for the parts under the 36 top)
        // ── photo · Good evening / Hi, Name! · the coins pill ──
        val header = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; clipChildren = false }
        val me = FrameLayout(ctx).apply { contentDescription = "My profile"; setOnClickListener { pages.go("/profile") }; background = CssBox(T36.TINT2, 26f * m.z) }
        avatar.bg = Ui.c("#DBEAFE")
        me.addView(avatar, LayoutParams(m.pi(46f), m.pi(46f), Gravity.CENTER))
        Ui.pressable(me, 0.97f)
        header.addView(me, LinearLayout.LayoutParams(m.pi(52f), m.pi(52f)))
        val greet = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        greetText = Home36.tx(ctx, m, Home36.greeting(), 13f, T36.MUT, 700)
        greet.addView(greetText)
        hiText = Home36.tx(ctx, m, "Hi there!", 22f, T36.INK, 900, 1.14f).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        greet.addView(hiText, LinearLayout.LayoutParams(-2, -2).apply { topMargin = m.pi(2f) })
        header.addView(greet, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = m.pi(9f); rightMargin = m.pi(12f) })
        val wallet = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = CssBox(Color.WHITE, 20f * m.z, 1f, Color.argb(179, 255, 255, 255), Home36.shadow(m))
            setPadding(m.pi(8f), 0, m.pi(6f), 0)
            contentDescription = "Wallet"
            setOnClickListener { pages.go("/wallet") }
        }
        wallet.addView(CoverPicFit(ctx, "home/tf_coin_sm.png"), LinearLayout.LayoutParams(m.pi(22f), m.pi(22f)).apply { rightMargin = m.pi(6f) })
        coinText = Home36.tx(ctx, m, "…", 15f, T36.INK, 700)
        wallet.addView(coinText, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = m.pi(6f) })
        wallet.addView(FrameLayout(ctx).apply {
            background = CssBox(T36.PRI, 14f * m.z)
            addView(Home36.icon(ctx, m, "plus", Color.WHITE, 14f, 3f), LayoutParams(m.pi(14f), m.pi(14f), Gravity.CENTER))
        }, LinearLayout.LayoutParams(m.pi(28f), m.pi(28f)))
        Ui.pressable(wallet, 0.97f)
        header.addView(wallet, LinearLayout.LayoutParams(-2, m.pi(40f)))
        column.addView(header, LinearLayout.LayoutParams(-1, -2).apply { topMargin = m.pi(16f); leftMargin = side; rightMargin = side })

        // ── the big purple "Tap to talk" circle (a random call of the picked kind) and Voice | Video under it ──
        seg = Home36.Seg(ctx, m)
        hero = Home36.Hero(ctx, m) { startRandom(if (seg.video) "video" else "voice") }
        seg.onChange = { v -> hero.setVideo(v) }
        val heroBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; clipChildren = false }
        heroBox.addView(hero, LinearLayout.LayoutParams(m.pi(350f), m.pi(228f)))
        heroBox.addView(seg, LinearLayout.LayoutParams(m.pi(250f), m.pi(46f)).apply { topMargin = m.pi(10f) })
        column.addView(heroBox, LinearLayout.LayoutParams(-1, -2).apply { topMargin = m.pi(20f); leftMargin = side; rightMargin = side })
        body.add(heroBox)

        // ── Daily Free Coins + Verification (placed under the 36 top, below) ──
        val vd = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        dailyBox = DailyBox(ctx, m) { openClaim() }
        vd.addView(dailyBox, LinearLayout.LayoutParams(-1, m.pi(64f)))
        verifyBar = VerifyBarView(ctx, m) { verifyOpen() }
        vd.addView(verifyBar, LinearLayout.LayoutParams(-1, m.pi(64f)).apply { topMargin = m.pi(8f) })

        // ── Online now (36): round photos, the first two with the purple ring; a tap → Voice / Video ──
        onlineBox.orientation = LinearLayout.VERTICAL
        onlineBox.clipChildren = false
        onlineBox.addView(Home36.head(ctx, m, "Online now", null, "See all") { pages.go("/explore") }, LinearLayout.LayoutParams(-1, -2))
        onlineCount = TextView(ctx)   // (the count pill is not part of the 36 design)
        onlineRow = CardRow(ctx, { m.pi(67f) + m.pi(3.75f) }, glide = true)
        onlineRow.setPadding(m.pi(16f) + side, m.pi(2f), m.pi(16f) + side, m.pi(4f))
        onlineBox.addView(onlineRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = m.pi(12f); leftMargin = -m.pi(16f) - side; rightMargin = -m.pi(16f) - side })
        onlineEmpty = Home36.tx(ctx, m, "No one is online right now. Check back in a minute!", 13f, T36.MUT).apply {
            gravity = Gravity.CENTER
            background = Home36.glass(m, 16f)
            setPadding(m.pi(14f), m.pi(18f), m.pi(14f), m.pi(18f))
            visibility = GONE
        }
        onlineBox.addView(onlineEmpty, LinearLayout.LayoutParams(-1, -2).apply { topMargin = m.pi(12f) })
        column.addView(onlineBox, LinearLayout.LayoutParams(-1, -2).apply { topMargin = m.pi(20f); leftMargin = side; rightMargin = side })
        body.add(onlineBox)
        // ── Top this week (36): three glass cards — the rank, the photo, the name, this week's talk time; a tap → video call ──
        val topBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; clipChildren = false }
        topBox.addView(Home36.head(ctx, m, "Top this week", "trophy", "See all") { sheets.allCreators() }, LinearLayout.LayoutParams(-1, -2))
        topRow.orientation = LinearLayout.HORIZONTAL
        topRow.clipChildren = false
        creatorsBox.clipChildren = false
        creatorsBox.addView(topRow, LayoutParams(-1, -2))
        creatorsEmpty = Home36.tx(ctx, m, "No creators online yet. New people join every day!", 13f, T36.MUT).apply {
            gravity = Gravity.CENTER
            background = Home36.glass(m, 16f)
            setPadding(m.pi(14f), m.pi(18f), m.pi(14f), m.pi(18f))
        }
        creatorsBox.addView(creatorsEmpty, LayoutParams(-1, -2))
        topBox.addView(creatorsBox, LinearLayout.LayoutParams(-1, -2).apply { topMargin = m.pi(12f) })
        column.addView(topBox, LinearLayout.LayoutParams(-1, -2).apply { topMargin = m.pi(20f); leftMargin = side; rightMargin = side })
        body.add(topBox)
        // ── under the 36 top (owner's pick): Daily Free Coins · Verification · Live Rooms · Reconnect · Safe & Privacy ──
        column.addView(vd, LinearLayout.LayoutParams(-1, -2).apply { topMargin = m.pi(22f) })
        body.add(vd)
        // ── below the first screen (Live Rooms, Reconnect, Safe & Privacy, the footer): made a moment after Home is first
        //    drawn (1 Dec 2026, professional: the app's start was 137–382 ms in Home alone on the test phone) ──
        post { buildLower() }

        // pull down at the top to refresh (same as the web)
        addView(spinner, LayoutParams(Ui.dpi(42f), Ui.dpi(42f), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = Ui.dpi(4f) })
        spinner.elevation = Ui.dp(20f)
        pull.canPull = { scroll.scrollY <= 0 && !pages.layer.open && !spinner.spinning }
        pull.onPull = { d -> spinner.pull(d, 64f) }
        pull.onRelease = { d -> if (d >= 64f) refreshNow() else spinner.hide() }
        render()
    }

    private var lowerBuilt = false
    private val earnBox = FrameLayout(context)
    private var earnWasApproved: Boolean? = null
    private fun earnApproved(): Boolean {
        val me = me ?: return false
        return (if (myGender() == "f") HomeRules.creatorStatus(me) else HomeRules.hostStatus(me)) == "approved"
    }
    /** the Earn card's words follow the member's status (Start → Open once earnings are open) */
    private fun refreshEarn() {
        if (!lowerBuilt) return
        val a = earnApproved()
        if (a == earnWasApproved) return
        earnWasApproved = a
        earnBox.removeAllViews()
        earnBox.addView(Home36.earnCard(context, m, a) { goEarn() }, LayoutParams(-1, -2))
    }
    private fun buildLower() {
        if (lowerBuilt) return
        lowerBuilt = true
        val ctx = context
        // ── Earn (owner, 2 Dec 2026: the Live Rooms boxes — Live Dance, Live Room, Game, Expert Talk, Dashboard — and the
        //    Reconnect card are gone from Home; only Earn stays, as one wide card) ──
        earnBox.clipChildren = false
        refreshEarn()
        addBody(earnBox)
        // (Random Match: the 36 "Tap to talk" circle at the top is it now)
        // (Weekly Top Creators: the 36 "Top this week" at the top is it now; See all opens the whole list)
        // ── Safe & Privacy ──
        addBody(sectionHead(ctx, "Safe & Privacy", SvgView(ctx, Svg.of(HomeArt.SHIELD_HEAD18)), null) {}, m.pi(24f))
        addBody(HomeTiles.safety(ctx, m) { k -> sheets.safety(k) }, m.pi(100f))
        // ── footer ──
        addBody(HomeTiles.footer(ctx, m, Calendar.getInstance().get(Calendar.YEAR)), m.pi(84f))
        // (not a member of this app yet: the join card stands in for the whole page body, these parts too)
        if (needsApp.isNotEmpty()) body.forEach { it.visibility = GONE }
    }

    private fun gapLp(h: Int = -2) = LinearLayout.LayoutParams(-1, h).apply { topMargin = m.pi(14f) }
    private fun addBody(v: View, h: Int = -2) { column.addView(v, gapLp(h)); body.add(v) }

    private fun liveDot(ctx: Context): View = FrameLayout(ctx).apply {
        background = Tf.circle(Ui.c("#FEE2E2"))
        addView(View(ctx).apply { background = Tf.circle(Ui.c("#EF4444")) }, LayoutParams(m.pi(7f), m.pi(7f), Gravity.CENTER))
    }

    /** "Live Rooms ─────── All rooms ›" */
    private fun sectionHead(ctx: Context, title: String, icon: View, link: String?, onLink: () -> Unit): View {
        val r = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        r.addView(icon, LinearLayout.LayoutParams(m.pi(if (title == "Live Rooms") 16f else 18f), m.pi(if (title == "Live Rooms") 16f else 18f)).apply { rightMargin = m.pi(8f) })
        r.addView(Tf.tpx(ctx, title, m.px(17f), Ui.c("#0E1B3D")).apply { letterSpacing = -0.1f / 17f })
        r.addView(View(ctx).apply { setBackgroundColor(Ui.c("#E4DEFF")) }, LinearLayout.LayoutParams(0, max(1, m.pi(1f)), 1f).apply { leftMargin = m.pi(10f); rightMargin = m.pi(10f) })
        if (link != null) r.addView(Tf.tpx(ctx, link, m.px(12.5f), Ui.c("#5B3BE8")).apply {
            gravity = Gravity.CENTER_VERTICAL
            compoundDrawablePadding = m.pi(2f)
            setCompoundDrawablesWithIntrinsicBounds(null, null, SvgDrawable(Svg.of(HomeArt.CHEV_13), 13f * m.z), null)
            setPadding(0, m.pi(6f), 0, m.pi(6f))
            setOnClickListener { onLink() }
        })
        return r
    }

    // ═════════════════ Random Match box ═════════════════
    private fun randomMatch(ctx: Context): View {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = Tf.boxPx(Ui.c("#EFECFF"), m.px(22f))
            setPadding(m.pi(14f), m.pi(14f), m.pi(14f), m.pi(14f))
            minimumHeight = m.pi(366f)
            clipToOutline = true
        }
        val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val tt = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        tt.addView(Tf.tpx(ctx, "Random Match", m.px(19f), Ui.c("#0E1B3D")).apply { letterSpacing = -0.2f / 19f; setPadding(0, m.pi(2f), 0, m.pi(2f)) })
        tt.addView(Tf.tpx(ctx, "Meet a new person instantly", m.px(13f), Ui.c("#41495B"), false).apply { setPadding(0, m.pi(1f), 0, m.pi(2f)) })
        top.addView(tt, LinearLayout.LayoutParams(0, -2, 1f))
        val on = Tf.tpx(ctx, "", m.px(12f), Ui.c("#166534")).apply {
            compoundDrawablePadding = m.pi(5f)
            setCompoundDrawablesWithIntrinsicBounds(DotDrawable(Ui.c("#16A34A"), 6f * m.z), null, null, null)
            maxLines = 1
        }
        rmOnline = on
        top.addView(on)
        box.addView(top)
        // the two cards and the live matching circle (156 high)
        val stage = AbsBox(ctx)
        val cw = m.pi(118f); val ch = m.pi(140f)
        stage.put(rmCard(ctx, "home/rm_boy.jpg", Ui.c("#DBEAFE"), -5f), m.px(26f), m.px(8f), cw, ch)
        val girl = rmCard(ctx, "home/rm_girl.jpg", Ui.c("#FCE7F3"), 5f)
        stage.addView(girl, FrameLayout.LayoutParams(cw, ch, Gravity.END).apply { rightMargin = m.pi(26f); topMargin = m.pi(8f) })
        val circle = RmCircle(ctx, m)
        stage.addView(circle, FrameLayout.LayoutParams(m.pi(130f), m.pi(130f), Gravity.CENTER_HORIZONTAL).apply { topMargin = m.pi(46f + 32f - 65f) })
        box.addView(stage, LinearLayout.LayoutParams(-1, m.pi(156f)).apply { topMargin = m.pi(12f) })
        // Choose Match Mode
        val div = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        div.addView(View(ctx).apply { setBackgroundColor(Ui.c("#D7CEFF")) }, LinearLayout.LayoutParams(0, max(1, m.pi(1f)), 1f))
        div.addView(Tf.tpx(ctx, "Choose Match Mode", m.px(12.5f), Ui.c("#41495B")).apply { setPadding(m.pi(10f), m.pi(1f), m.pi(10f), m.pi(1f)) })
        div.addView(View(ctx).apply { setBackgroundColor(Ui.c("#D7CEFF")) }, LinearLayout.LayoutParams(0, max(1, m.pi(1f)), 1f))
        box.addView(div, LinearLayout.LayoutParams(-1, -2).apply { topMargin = m.pi(12f) })
        // Voice / Video
        val btns = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val voice = Tf.tpx(ctx, "Voice Call", m.px(14.5f), Ui.c("#6C4BFF")).apply {
            gravity = Gravity.CENTER
            background = Tf.boxPx(Color.WHITE, m.px(23f), m.px(1.5f), Ui.c("#6C4BFF"))
            compoundDrawablePadding = m.pi(7f)
            setCompoundDrawablesWithIntrinsicBounds(SvgDrawable(Svg.of(HomeArt.MIC_PURPLE16), 16f * m.z), null, null, null)
            // a tap starts the call straight away — no "Random Voice Call" pop-up first (owner, 19 Nov)
            setOnClickListener { startRandom("voice") }
        }
        val video = Tf.tpx(ctx, "Video Call", m.px(14.5f), Color.WHITE).apply {
            gravity = Gravity.CENTER
            background = Tf.boxPx(Ui.c("#6C4BFF"), m.px(23f))
            compoundDrawablePadding = m.pi(7f)
            setCompoundDrawablesWithIntrinsicBounds(SvgDrawable(Svg.of(HomeArt.VIDEO_WHITE16), 16f * m.z), null, null, null)
            setOnClickListener { startRandom("video") }
        }
        // the text + icon sit centred in the pill
        for (b in listOf(voice, video)) { Ui.pressable(b, 0.97f) }
        btns.addView(centered(ctx, voice), LinearLayout.LayoutParams(0, m.pi(46f), 1f).apply { rightMargin = m.pi(5f) })
        btns.addView(centered(ctx, video), LinearLayout.LayoutParams(0, m.pi(46f), 1f).apply { leftMargin = m.pi(5f) })
        box.addView(btns, LinearLayout.LayoutParams(-1, m.pi(46f)).apply { topMargin = m.pi(12f) })
        // (no "10 coins / min · 40 coins / min" under the buttons: owner, 19 Nov evening)
        return box
    }

    /** a view centred in a full-width cell (the web's flex: 1 + justify-content: center) — the cell takes the background */
    private fun centered(ctx: Context, v: TextView): View {
        val cell = FrameLayout(ctx)
        cell.background = v.background; v.background = null
        cell.setOnClickListener(if (v.hasOnClickListeners()) View.OnClickListener { v.performClick() } else null)
        if (cell.hasOnClickListeners()) Ui.pressable(cell, 0.97f)
        v.setOnTouchListener(null); v.isClickable = false
        cell.addView(v, LayoutParams(-2, -2, Gravity.CENTER))
        return cell
    }

    private fun rmCard(ctx: Context, asset: String, bg: Int, rot: Float): View {
        val card = FrameLayout(ctx).apply {
            background = Tf.boxPx(Color.WHITE, m.px(20f), m.px(1.5f), Ui.c("#E8C25A"))
            setPadding(m.pi(3f), m.pi(3f), m.pi(3f), m.pi(3f))
            rotation = rot
        }
        val inner = FrameLayout(ctx).apply { background = Tf.boxPx(bg, m.px(17f)); clipToOutline = true }
        inner.addView(CoverPic(ctx, asset, m.px(17f)), LayoutParams(-1, -1))
        val tag = Tf.tpx(ctx, "Online", m.px(10f), Color.WHITE).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = Tf.boxPx(Ui.c("#0E1B3D"), m.px(9f))
            setPadding(m.pi(6f), 0, m.pi(7f), 0)
            compoundDrawablePadding = m.pi(4f)
            setCompoundDrawablesWithIntrinsicBounds(DotDrawable(Ui.c("#22C55E"), 6f * m.z), null, null, null)
        }
        inner.addView(tag, LayoutParams(-2, m.pi(18f)).apply { leftMargin = m.pi(6f); topMargin = m.pi(6f) })
        val ok = FrameLayout(ctx).apply {
            background = Tf.circle(Ui.c("#6C4BFF")).apply { setStroke(max(1, m.pi(1.5f)), Color.WHITE) }
            addView(SvgView(ctx, Svg.of(HomeArt.CHECK_RM)), LayoutParams(m.pi(11f), m.pi(11f), Gravity.CENTER))
        }
        inner.addView(ok, LayoutParams(m.pi(20f), m.pi(20f), Gravity.END or Gravity.BOTTOM).apply { rightMargin = m.pi(6f); bottomMargin = m.pi(6f) })
        card.addView(inner, LayoutParams(-1, -1))
        return card
    }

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
            if (System.currentTimeMillis() - lastBack > 2000 || profiles == null) { lastBack = System.currentTimeMillis(); loadWallet(); loadPeople(); loadDaily(); loadRates() }
            schedulePoll()
        } else {
            visibility = GONE
            sheets.closeAll()
            main.removeCallbacks(poll)
            pages.toast.clear()
        }
    }

    fun onAppVisible(v: Boolean) {
        appVisible = v
        if (!shown) return
        if (v) { loadWallet(); loadPeople(); loadDaily(); schedulePoll() } else main.removeCallbacks(poll)
    }

    // every minute: coins and people; the daily coins (they change once a day) every 10 minutes — fewer server
    // calls from everyone's Home (20 Nov: the app's shared server allowance ran out → "busy" everywhere)
    private var dailyAt = 0L
    private val poll = Runnable {
        if (shown && appVisible) { loadWallet(); loadPeople(); if (android.os.SystemClock.elapsedRealtime() - dailyAt > 10 * 60_000L) loadDaily() }
        schedulePoll()
    }
    private fun schedulePoll() { main.removeCallbacks(poll); if (shown) main.postDelayed(poll, 60_000) }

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
            if (j != null && profiles == null) { profiles = HomeRules.uniq(Tf.arr(j.optJSONArray("profiles"))); render() }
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
        return Daily(ready, Tf.ms(d.optString("next_at").takeIf { d.has("next_at") && !d.isNull("next_at") }), amt, streak)
    }

    private fun loadDaily(done: (() -> Unit)? = null) {
        if (!Api.ready) { done?.invoke(); return }
        dailyAt = android.os.SystemClock.elapsedRealtime()
        Api.invoke("claimDailyCoins", JSONObject().put("peek", true)) { r ->
            if (r.ok) {
                daily = parseDaily(r.data, r.data.optBoolean("ready"))
                dailyFresh = true
                render()
                maybePop()
            }
            done?.invoke()
        }
    }

    private fun loadPeople(done: ((List<JSONObject>?) -> Unit)? = null) {
        if (!Api.ready) { done?.invoke(null); return }
        // week: the Weekly Top row's minutes (only Home asks for them: the feed elsewhere doesn't read the calls)
        Api.invoke("getDiscoverProfiles", JSONObject().put("week", true)) { r ->
            if (r.ok) {
                val list = HomeRules.uniq(Tf.arr(r.data.optJSONArray("profiles")))
                val need = r.data.optString("needs_membership").takeIf { it.isNotEmpty() && it != "secret" && it != "null" && r.data.opt("needs_membership") != false } ?: ""
                profiles = list
                needsApp = need
                if (need.isEmpty()) ReadCache.put("home.people", r.data)
                render()
                done?.invoke(list)
            } else {
                if (profiles == null) { profiles = emptyList(); render() }
                done?.invoke(null)
            }
        }
    }

    private fun loadRates() {
        if (!Api.ready) return
        Api.invoke("getAppConfig") { r ->
            val rt = r.data.optJSONObject("config")?.optJSONObject("rates") ?: return@invoke
            if (r.data.optBoolean("fallback")) return@invoke
            rates = intArrayOf(rt.optInt("voice", rates[0]), rt.optInt("video", rates[1]))
            prefs.edit().putInt("rate_voice", rates[0]).putInt("rate_video", rates[1]).apply()
            render()
        }
    }

    /** pull down at the top: everything loads again (the spinner turns until it is all here) */
    private fun refreshNow() {
        spinner.spin(22f)
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        lastBack = System.currentTimeMillis()
        val t0 = System.currentTimeMillis()
        var left = 4
        val one = { left -= 1; if (left == 0) main.postDelayed({ spinner.hide() }, (650 - (System.currentTimeMillis() - t0)).coerceAtLeast(0)) }
        main.postDelayed({ if (spinner.spinning) spinner.hide() }, 8000)
        loadMe { one() }; loadWallet { one() }; loadPeople { one() }; loadDaily { one() }
    }

    // ═════════════════ derived ═════════════════
    private fun myIds(): Set<String> = listOfNotNull(me?.optString("_uid"), me?.optString("_pid"), me?.optString("id")).filter { it.isNotEmpty() }.toSet()
    fun isMe(p: JSONObject): Boolean { val ids = myIds(); return ids.contains(p.optString("id")) || ids.contains(p.optString("user_id")) || ids.contains(p.optString("created_by_id")) }
    fun others(): List<JSONObject> = (profiles ?: emptyList()).filter { !isMe(it) }
    fun creators(): List<JSONObject> {
        fun rank(p: JSONObject) = if (HomeRules.isFree(p)) 2 else if (HomeRules.isBusy(p)) 1 else 0
        return others().sortedWith(Comparator { a, b ->
            val d = HomeRules.weekMins(b) - HomeRules.weekMins(a)
            if (d != 0.0) (if (d > 0) 1 else -1) else rank(b) - rank(a)
        })
    }
    fun myGender() = HomeRules.genderOf(me)
    fun rateOf(type: String) = if (type == "video") rates[1] else rates[0]
    fun myPhotoRaws(): List<String> { val full = HomeRules.photoOf(me); return listOf(HomeRules.thumbOf(me, full), full).filter { it.isNotEmpty() } }

    private val girls by lazy { (0 until 20).map { "home/faces/g%02d.jpg".format(it) } }
    private val boys by lazy { (0 until 20).map { "home/faces/b%02d.jpg".format(it) } }

    // ═════════════════ drawing the data ═════════════════
    private fun render() {
        refreshEarn()
        val me = me
        avatar.setPhoto(myPhotoRaws())
        coinText.text = coins?.let { Tf.inr(it) } ?: "…"
        val first = HomeRules.firstName(me)
        hiText.text = if (first.isNotEmpty()) "Hi, $first!" else "Hi there!"
        greetText.text = Home36.greeting()
        verifyBar.set(HomeRules.verifyOf(me))
        dailyBox.set(daily?.let { Daily(it.ready, it.nextAt, it.amount, it.streak, claiming) })
        val others = others()
        val onlineList = others.filter { HomeRules.isOnline(it) } // (on a call too: shown as online — 23 Nov evening)
        rmOnline?.text = if (profiles == null) "Checking who is online…" else if (onlineList.isNotEmpty()) "${onlineList.size} online now" else "Tap a call to start"
        // join card instead of the page body (not a member of this app yet)
        if (needsApp.isNotEmpty()) {
            if (joinCard == null) { joinCard = sheets.joinCard(needsApp) { needsApp = ""; render(); loadAllNow() }; column.addView(joinCard, 1, gapLp()) }
            body.forEach { it.visibility = GONE }
            return
        } else {
            joinCard?.let { column.removeView(it) }; joinCard = null
            body.forEach { it.visibility = VISIBLE }
        }
        renderOnline(others)
        renderCreators()
    }

    private fun loadAllNow() { loadMe(); loadWallet(); loadPeople(); loadDaily() }

    /** Online: only people online right now (free first), up to 20, the other gender; 3D faces, two neighbours never the same. */
    private fun renderOnline(others: List<JSONObject>) {
        val myG = myGender()
        val list = others.filter { HomeRules.isOnline(it) && (myG.isEmpty() || HomeRules.genderOf(it).isEmpty() || HomeRules.genderOf(it) != myG) }
            .sortedWith(compareByDescending<JSONObject> { if (HomeRules.isFree(it)) 1 else 0 }).take(20)
        val keys = list.joinToString("|") { (HomeRules.idOf(it).ifEmpty { it.optString("id") }) + ":" + HomeRules.isFree(it) + ":" + HomeRules.firstName(it) + HomeRules.ageOf(it) + HomeRules.cityOf(it) }
        // the people around the "Tap to talk" circle: the first three online (the same faces as in Online now)
        hero.setFaces(list.take(3).mapIndexed { i, p -> faceOf(p, i, myG) })
        onlineEmpty.visibility = if (list.isEmpty()) VISIBLE else GONE
        onlineRow.visibility = if (list.isEmpty()) GONE else VISIBLE
        onlineCount.visibility = if (list.isEmpty()) GONE else VISIBLE
        onlineCount.text = list.size.toString()
        if (keys == onlineKeys) return
        onlineKeys = keys
        val row = onlineRow.row
        row.removeAllViews()
        list.forEachIndexed { i, p ->
            row.addView(Home36.onlineItem(context, m, HomeRules.firstName(p).ifEmpty { "Member" }, faceOf(p, i, myG), i < 2) { sheets.person(p) },
                LinearLayout.LayoutParams(m.pi(67f), -2).apply { if (i > 0) leftMargin = m.pi(3.75f) })
        }
    }

    /** a person's face: one of the app's 3D faces by their id, two neighbours never the same */
    private fun faceOf(p: JSONObject, i: Int, myG: String): String {
        val set = if (HomeRules.genderOf(p) == "m" || (HomeRules.genderOf(p).isEmpty() && myG == "f")) boys else girls
        val n = ((HomeRules.hash(HomeRules.idOf(p).ifEmpty { p.optString("id") }) + i) % set.size).toInt()
        return set[n]
    }

    /** Top this week (36): the first three creators as glass cards; a tap → video call straight away. */
    private fun renderCreators() {
        val all = creators()
        val top = all.take(3)
        val myG = myGender()
        val keys = top.joinToString("|") { (HomeRules.idOf(it).ifEmpty { it.optString("id") }) + ":" + HomeRules.weekMins(it) + HomeRules.firstName(it) }
        creatorsEmpty.visibility = if (top.isEmpty()) VISIBLE else GONE
        topRow.visibility = if (top.isEmpty()) GONE else VISIBLE
        if (keys == creatorKeys) return
        creatorKeys = keys
        topRow.removeAllViews()
        top.forEachIndexed { i, p ->
            val mins = HomeRules.weekMins(p)
            val week = if (mins >= 60) "${HomeRules.jsRound(mins / 60)} h" else if (mins > 0) "${HomeRules.jsRound(mins)} min" else ""
            topRow.addView(Home36.topCard(context, m, i, HomeRules.firstName(p).ifEmpty { "Creator" }, faceOf(p, i, myG), week) { callPerson(p, "video") },
                LinearLayout.LayoutParams(0, -2, 1f).apply { if (i > 0) leftMargin = m.pi(10f) })
        }
    }

    private fun repaintCreatorBorders() { /* (theme 36's cards have no picked border) */ }

    // ═════════════════ actions ═════════════════
    private fun verifyOpen() { val v = HomeRules.verifyOf(me) ?: return; pages.go(v.to) }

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
            prefs.edit().putString(key, today).apply()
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
                prefs.edit().putBoolean("tf_daily_ever", true).apply()
                render()
                if (!quiet) say(if (day >= 7) "Day 7 streak! $amount free coins added" else "$amount free coins added${if (day > 1) " · day $day streak" else ""}")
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
            "scroll1" -> scroll.scrollTo(0, (column.height * 0.33f).toInt())
            "scroll2" -> scroll.scrollTo(0, (column.height * 0.62f).toInt())
            "scroll3" -> scroll.scrollTo(0, column.height)
        }
    }

    /** Test mode: made-up data straight away. */
    fun previewData() { loadAllNow(); loadRates() }

    override fun onAttachedToWindow() { super.onAttachedToWindow() }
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
            setCompoundDrawablesWithIntrinsicBounds(SvgDrawable(HomeGlyph.shield("#6C4BFF", true), 10f * m.z), null, null, null)
        })
        main = Tf.tpx(ctx, "Checking…", m.px(16f), Ui.c("#0E1B3D")).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        mid.addView(main, LayoutParams(-1, -2).apply { topMargin = m.pi(2f) })
        capText = Tf.tpx(ctx, "", m.px(12f), Ui.c("#6C4BFF")).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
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
        main.setTextColor(if (full) Ui.c("#4C34B2") else Ui.c("#0E1B3D"))
        // icon
        seal.visibility = if (full) VISIBLE else GONE
        ring.visibility = if (full) GONE else VISIBLE
        ring.tf = nv?.tf ?: listOf("todo", "todo", "todo"); ring.sd = nv?.sd ?: listOf("todo")
        ring.glyph = if (tf) HomeGlyph.shield("#16A34A", true) else HomeGlyph.shield(if (wait) "#B45309" else "#6C4BFF", false)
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
            capText.setTextColor(if (wait) Ui.c("#B45309") else Ui.c("#6C4BFF"))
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
                background = Tf.boxPx(if (tf) Ui.c("#DB2777") else Ui.c("#6C4BFF"), m.px(18f)); setPadding(m.pi(16f), 0, m.pi(16f), 0)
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
