package app.truefind.android

import androidx.core.content.edit
import androidx.core.graphics.withSave

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.truefind.android.login.CssBox
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.max
import kotlin.math.min

/**
 * Who is signed in on this phone, as far as Explore goes (owner, 2 Dec 2026): a girl's Explore is her Go Online page
 * ([GoOnlineScreen]); a boy's Explore stays the normal one. Remembered on the phone (Home and Explore learn it from the
 * member's profile), forgotten on sign-out.
 */
object GoOnlineMode {
    private const val PREFS = "tf_go_online"
    private var g: String? = null
    /** the gender became known or changed: MainActivity shows the right Explore */
    var onChange: (() -> Unit)? = null

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun gender(ctx: Context): String { g?.let { return it }; val v = prefs(ctx).getString("gender", "").orEmpty(); g = v; return v }
    fun isGirl(ctx: Context): Boolean = if (Demo.on) Demo.girl else gender(ctx) == "f"
    /** from a profile's gender ("female" / "male" / "f" / "m"); anything else is ignored */
    fun set(ctx: Context, gender: String?) {
        val s = gender.orEmpty().trim().lowercase()
        val v = when { s.startsWith("f") -> "f"; s.startsWith("m") -> "m"; else -> return }
        if (gender(ctx) == v) return
        g = v
        prefs(ctx).edit { putString("gender", v) }
        onChange?.invoke()
    }
    fun clear(ctx: Context) { g = ""; on = false; prefs(ctx).edit { clear() }; onOnline?.invoke(false) }

    // her Go Online state as last seen (owner, 2 Dec 2026): the bottom bar's tab shows it on every page —
    // green "Online" while she is online, black "Go Online" when she is not
    private var on: Boolean? = null
    var onOnline: ((Boolean) -> Unit)? = null
    fun online(ctx: Context): Boolean { on?.let { return it }; val v = prefs(ctx).getBoolean("online", false); on = v; return v }
    fun setOnline(ctx: Context, v: Boolean) {
        if (online(ctx) == v) return
        on = v
        if (!Demo.on) prefs(ctx).edit { putBoolean("online", v) }
        onOnline?.invoke(v)
    }
    /** what this phone already showed her (the month's celebration, the "you're offline now" sheet) */
    fun seen(ctx: Context, key: String): String = prefs(ctx).getString("seen_$key", "").orEmpty()
    fun markSeen(ctx: Context, key: String, v: String) { prefs(ctx).edit { putString("seen_$key", v) } }
    /** "Start voice check" was tapped on another page (Start earning): her Go Online page opens it when it is next seen */
    var wantVoice = false
    /** she earns: My Dashboard is "My money" for her (known from the last answer) */
    fun earns(ctx: Context): Boolean = isGirl(ctx) && prefs(ctx).getBoolean("earns", false)
    fun setEarns(ctx: Context, v: Boolean) { if (prefs(ctx).getBoolean("earns", false) != v) prefs(ctx).edit { putBoolean("earns", v) } }
}

/**
 * GO ONLINE — a girl's Explore (owner, 2 Dec 2026). Its look since 28 Dec 2026 is his pick: 13 A for this first page, with
 * 13 C's slide button and 13 C for the online page ([FindingView]):
 *  - her open face between two voice waves, "Ready to talk, Neha?", her ₹ a minute of a call
 *  - one card: "To collect" with Collect, "My cash" with Withdraw; under it Today, This week, Reconnect bonus
 *  - "Slide to go online" ([SlideButton]) over the bottom bar
 *  - the round button at the top: "My money" ([MoneyPage]: cash, new earnings, the last seven days, history)
 * Direct connect (owner, 2 Dec 2026 evening — the 4 points he approved):
 *  - Go Online (microphone + camera first) → "Finding a match…" over the whole screen: Random / Explore calls connect by
 *    themselves there (CallManager), and after each call she is back on it. It checks in with the server every 30 s ("beat").
 *  - (क) she leaves it — Back, the slide, another page, True Find closed — she is offline at once.
 *  - (ग) 2 calls in a row she ended within 10 s (or 2 that never reached her phone) → the server sets her offline;
 *    she is told once ("You're offline now").
 * Before she may earn (Voice Check, face video, UPI): "Start earning" ([EarnSteps]) says what is left.
 * Server: goOnline (status / on / off / beat / seen / collect / history). The rules are the server's (shared/goOnline.ts).
 */
@SuppressLint("ViewConstructor")
class GoOnlineScreen(
    ctx: Context,
    private val host: FrameLayout,
    private val go: (String, JSONObject?) -> Unit,
) : KeepPage(ctx) {

    companion object {
        val INK = One.INK
        val SUB = One.SUB
        val ICON_HISTORY = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M3 12a9 9 0 1 0 2.6-6.4L3 8"/><path d="M3 3v5h5"/><path d="M12 7v5l3 2"/></svg>"""
        /** the page's top (sign, name, History), dp */
        const val BAR = 60f
        const val POLL_MS = 30_000L
        const val TICK_MS = 20_000L
        /** the online page checks in this often (the server stops sending calls after 75 s without) */
        const val BEAT_MS = 30_000L

        val ICON_POWER = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linecap="round"><path d="M12 3v8"/><path d="M6.3 6.6a8 8 0 1 0 11.4 0"/></svg>"""
        val ICON_MISSED = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M5 4h4l2 5-2.5 1.5a11 11 0 0 0 5 5L15 13l5 2v4a2 2 0 0 1-2 2A16 16 0 0 1 3 6a2 2 0 0 1 2-2z"/><path d="M16 3l5 5M21 3l-5 5"/></svg>"""
        /** the medals of the Reconnect Bonus (Start · Silver · Gold · Diamond), 24 × 24 */
        fun medal(kind: String): Svg = Svg.of(when (kind) {
            "silver" -> medalSvg("#F3F4F6", "#9CA3AF")
            "gold" -> medalSvg("#FFE38A", "#E8A90C")
            "diamond" -> """<svg viewBox="0 0 24 24"><defs><linearGradient id="dm" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#A5F3FC"/><stop offset="1" stop-color="#8B5CF6"/></linearGradient></defs><path d="M6 3h12l4 6-10 12L2 9z" fill="url(#dm)" stroke="#5B21B6" stroke-width="1.2" stroke-linejoin="round"/><path d="M2 9h20M9 3l3 6 3-6M12 9v12" fill="none" stroke="#FFFFFF" stroke-opacity="0.7" stroke-width="1"/></svg>"""
            // (the start: Reconnect's two chat bubbles in the white circle — owner, 7 Dec 2026: no green bolt anywhere)
            else -> """<svg viewBox="0 0 24 24"><circle cx="12" cy="12" r="10" fill="#FFFFFF" stroke="#D9DEEA" stroke-width="2"/><g transform="translate(6.6 6.6) scale(.45)" fill="none" stroke="#34C38F" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"><path d="M14 9a2 2 0 0 1-2 2H6l-4 4V4a2 2 0 0 1 2-2h8a2 2 0 0 1 2 2z"/><path d="M18 9h2a2 2 0 0 1 2 2v11l-4-4h-6a2 2 0 0 1-2-2v-1"/></g></svg>"""
        })
        private fun medalSvg(a: String, b: String) = """<svg viewBox="0 0 24 24"><defs><linearGradient id="m$a" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="$a"/><stop offset="1" stop-color="$b"/></linearGradient></defs><circle cx="12" cy="12" r="10.5" fill="url(#m$a)" stroke="#FFFFFF" stroke-width="1.5"/><path d="M12 6.5l1.7 3.5 3.8.5-2.8 2.6.7 3.8L12 15.1l-3.4 1.8.7-3.8-2.8-2.6 3.8-.5z" fill="#FFFFFF" fill-opacity="0.95"/></svg>"""
        fun levelLabel(kind: String): String = when (kind) { "silver" -> "Silver Star"; "gold" -> "Gold Star"; "diamond" -> "Diamond Star"; else -> "" }
    }

    private val main = Handler(Looper.getMainLooper())
    private val toast = TfToast(host)

    /** the strip under the phone's clock follows the top's colour (MainActivity paints it) */
    var onTop: (Int) -> Unit = {}
    val topColor: Int get() = if (finding != null) FindingView.TOP else One.PAGE
    /** the strip under the phone's own buttons while "Finding match…" covers the bar (null: as for every page) */
    val bottomColor: Int? get() = if (finding != null) FindingView.BOTTOM else null
    /** "Finding match…" came or went (MainActivity paints the strips again) */
    var onFinding: () -> Unit = {}
    /** a call rings or is on (MainActivity: CallManager.busyWithCall) — a call never sets her offline */
    var inCall: () -> Boolean = { false }
    /** microphone + camera, asked before she goes online (her calls connect by themselves) — MainActivity */
    var askPerms: (done: (Boolean) -> Unit) -> Unit = { it(true) }
    /** "Finding match…" is on screen: a Random / Explore call to her is picked up by itself (CallManager) */
    val findingUp: Boolean get() = finding != null && online && shown && !stopped

    // ── data ──
    private var data: JSONObject? = null
    private var online = false
    private var sinceMs = 0L          // went online at (the phone's clock)
    private var clockShift = 0L       // the server's clock minus the phone's
    private var loading = false
    private var switching = false
    private var shown = false
    private var lastLoad = 0L
    private var failed = false

    // ── views ──
    private val scroll = ScrollView(ctx)
    private val col = LinearLayout(ctx)
    private val face: OpenFace
    private val hello: TextView
    private val rates: TextView
    private val due = Money.amount(ctx, "₹–", 23f)
    private val cash = Money.amount(ctx, "₹–", 23f)
    private val onWay = Tf.t(ctx, "", 12.5f, One.AMBER).apply { visibility = View.GONE; maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
    private val collectBtn: TextView
    private val today = Money.amount(ctx, "₹–", 17f)
    private val week = Money.amount(ctx, "₹–", 17f)
    private val bonus = Money.amount(ctx, "₹–", 17f)
    private val slide = SlideButton.online(ctx) { toggle() }
    /** her earnings not collected yet, ₹ */
    private var toCollect = 0.0
    private var collecting = false
    /** My money, Withdraw, History, Start earning: whole pages over this one and the bar */
    private val over = OverPages(host) { onTop(topColor); onFinding() }
    private val money = EarnPages(ctx, over, { p -> go(p, null) }, { openVoiceCheck() }) { if (shown) load() }
    private var layer: View? = null
    /** "Finding match…" (over the whole screen, under calls) while she is online and on this page */
    private var finding: FindingView? = null
    /** True Find is not on the phone's screen (onStop) */
    private var stopped = false
    private var wasInCall = false

    init {
        background = GoPageBg()   // the white page; light green from the slide until the online page is up
        clipChildren = false
        val wide = resources.displayMetrics.widthPixels / Ui.density

        col.orientation = LinearLayout.VERTICAL
        col.clipChildren = false; col.clipToPadding = false
        col.setPadding(Ui.dpi(One.SIDE), 0, Ui.dpi(One.SIDE), Ui.dpi(SlideButton.H + 16f + 26f))
        scroll.isVerticalScrollBarEnabled = false
        scroll.overScrollMode = View.OVER_SCROLL_NEVER
        scroll.clipChildren = false
        scroll.addView(col, FrameLayout.LayoutParams(-1, -2))
        addView(scroll, LayoutParams(-1, -1).apply { topMargin = Ui.dpi(BAR) })
        // pull down at the top: where she stands loads again — the Claude-style refresh button (owner, 8 Dec 2026)
        PullRefresh.inPlace(scroll, canPull = { shown && !switching }) { done -> load { done() } }

        // ═════ the top: the tab's mic on its purple sign, "Go Online", and the way to My money; it stays while the page scrolls ═════
        val hist = One.round(ctx, SvgDrawable(Svg.of(ICON_HISTORY), 19f, 19f, One.INK), "My money and history") { if (finding == null) money.money(data) }
        addView(One.bar(ctx, One.Sign(ctx, Tf.lu(Lu.Mic, Color.WHITE, 22f, 2.4f)), One.title(ctx, "Go Online", 24f), listOf(hist)).apply { background = null }, LayoutParams(-1, Ui.dpi(BAR), Gravity.TOP))

        // ═════ her ═════
        val head = OpenHead.view(ctx, "", 176f, wide)
        face = head.findViewWithTag("face")
        col.addView(head, LinearLayout.LayoutParams(-1, -2))
        hello = One.title(ctx, "Ready to talk?", 26f).apply { gravity = Gravity.CENTER }
        col.addView(hello, Tf.ll(Tf.M, Tf.W, t = 6f))
        rates = Tf.t(ctx, " ", 14.5f, SUB, false).apply { gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        col.addView(rates, Tf.ll(Tf.M, Tf.W, t = 5f))

        // ═════ her money: what is new, and her cash ═════
        val card = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; background = One.card(22f); setPadding(Ui.dpi(16f), Ui.dpi(16f), Ui.dpi(16f), Ui.dpi(16f)) }
        fun line(sign: View, label: String, amount: TextView, note: View?, btn: View) = card.addView(Tf.row(ctx).apply {
            addView(sign, Tf.ll(Ui.dpi(44f), Ui.dpi(44f), r = 13f))
            addView(Tf.col(ctx).apply { addView(Tf.t(ctx, label, 13.5f, SUB, false)); addView(amount, Tf.ll(t = 1f)); if (note != null) addView(note, Tf.ll(t = 1f)) }, Tf.ll(0, Tf.W, 1f, r = 8f))
            addView(btn, Tf.ll(Tf.W, Ui.dpi(40f)))
        }, Tf.ll(Tf.M, Tf.W))
        collectBtn = One.btn(ctx, "Collect", "pay", size = 14.5f) { collect() }.apply { setPadding(Ui.dpi(18f), 0, Ui.dpi(18f), 0) }
        line(Money.square(ctx, Money.cash(ctx, 32f), One.GREEN_BG), "To collect", due, null, collectBtn)
        card.addView(View(ctx).apply { setBackgroundColor(One.LINE) }, Tf.ll(Tf.M, max(1, Ui.dpi(1f)), t = 15f, b = 15f))
        line(Money.square(ctx, Money.icon(ctx, Tf.lu(Money.BANK, One.DEEP, 22f, 2.1f)), One.TINT), "My cash", cash, onWay,
            One.btn(ctx, "Withdraw", "soft", size = 14.5f) { data?.let { money.withdraw(it) } ?: load() }.apply { setPadding(Ui.dpi(18f), 0, Ui.dpi(18f), 0) })
        col.addView(card, Tf.ll(Tf.M, Tf.W, t = 24f))

        // ═════ Today · This week · Reconnect bonus ═════
        val tiles = Tf.row(ctx)
        fun tile(v: TextView, label: String, onTap: () -> Unit) = tiles.addView(Tf.col(ctx, Gravity.CENTER).apply {
            background = Tf.box(One.SOFT, 16f); setPadding(Ui.dpi(4f), Ui.dpi(11f), Ui.dpi(4f), Ui.dpi(11f))
            addView(v, Tf.ll()); addView(Tf.t(ctx, label, 12.5f, SUB, false).apply { maxLines = 1 }, Tf.ll(t = 1f))
            setOnClickListener { onTap() }; Ui.pressable(this, .97f)
        }, Tf.ll(0, Tf.W, 1f, l = if (tiles.childCount > 0) 9f else 0f))
        tile(today, "Today") { money.money(data) }
        tile(week, "This week") { money.money(data) }
        tile(bonus, "Reconnect bonus") { bonusSheet() }
        col.addView(tiles, Tf.ll(Tf.M, Tf.W, t = 16f))

        // ═════ the slide button, 16 above the bottom bar ═════
        // (a soft fade of the page's colour behind it: what scrolls under it never shows around the button)
        addView(View(ctx).apply {
            background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(T36.a(One.PAGE, 0f), T36.a(One.PAGE, 0.94f), One.PAGE))
        }, LayoutParams(-1, Ui.dpi(SlideButton.H + 16f + 26f), Gravity.BOTTOM))
        addView(slide, LayoutParams(-1, Ui.dpi(SlideButton.H), Gravity.BOTTOM).apply { leftMargin = Ui.dpi(One.SIDE); rightMargin = Ui.dpi(One.SIDE); bottomMargin = Ui.dpi(16f) })

        render()
    }

    // ═════════════════ shown / hidden ═════════════════
    val isOn: Boolean get() = shown
    fun setShown(on: Boolean) {
        if (on == shown) { if (on && visibility != View.VISIBLE) visibility = View.VISIBLE; return }
        shown = on
        if (on) {
            visibility = View.VISIBLE
            scroll.scrollTo(0, 0)
            load()
            schedulePoll()
            main.removeCallbacks(tick); main.postDelayed(tick, TICK_MS)
            if (GoOnlineMode.wantVoice) { GoOnlineMode.wantVoice = false; main.postDelayed({ if (shown) openVoiceCheck() }, 350) }
        } else {
            visibility = View.GONE
            closeLayer()
            over.clear()
            main.removeCallbacks(pollTick); main.removeCallbacks(tick)
            // (क) she left "Finding match…" for another page: offline at once (a call never counts as leaving)
            if (online && !inCall()) goOff("left")
            syncFinding()
        }
    }

    /** the phone's Back while this page is on screen: closes a pop-up first; on "Finding match…" she goes offline */
    fun onBack(): Boolean {
        if (layer != null) { if (voiceStep?.onBack() == true) Unit else closeLayer(); return true }
        if (over.back()) { load(); return true }
        if (finding != null) { goOff("self"); return true }
        return false
    }

    /** True Find left the phone's screen (onStop): (क) offline at once — unless a call is on */
    fun appAway() {
        stopped = true
        if (online && !inCall()) goOff("app_closed")
    }
    /** True Find is on the phone's screen again (onStart) */
    fun appBack() { stopped = false }

    /**
     * A call came or ended (CallManager). Ended: back on "Finding match…" the page asks the server again (2 calls
     * in a row ended within 10 s may have set her offline); ended with True Find away from the screen → offline.
     */
    fun callsChanged() {
        val busy = inCall()
        if (busy == wasInCall) return
        wasInCall = busy
        if (busy || !online) return
        if (stopped) goOff("app_closed")
        else if (!shown) goOff("left")
        else main.postDelayed({ if (shown && !inCall()) load() }, 900)
    }

    // ═════════════════ the online page ═════════════════
    /** shows or removes the online page to match: on this page, online, the page's data known */
    private fun syncFinding() {
        val want = shown && online && data != null
        val f0 = finding
        if (want && f0 == null) {
            over.clear()
            val f = FindingView(context) { goOff("self") }
            f.elevation = Ui.dp(30f)
            host.addView(f, LayoutParams(-1, -1))
            f.alpha = 0f
            f.animate().alpha(1f).setDuration(240).start()
            finding = f
            onTop(topColor); onFinding()
        } else if (!want && f0 != null) {
            finding = null
            f0.animate().cancel()
            f0.animate().alpha(0f).setDuration(180).withEndAction { host.removeView(f0) }.start()
            onTop(topColor); onFinding()
        }
        finding?.let { f ->
            val m = data?.optJSONObject("money")
            f.bind(EarnPages.faceOf(data?.optJSONObject("me")), sinceMs, if (m != null) GoHistoryPage.rupees(m.optDouble("today", 0.0)) else "₹–", if (m != null) GoHistoryPage.rupees(toCollect) else "₹–")
        }
        if (online) startBeat() else stopBeat()
    }

    /** offline now ([why]: self — Go Offline / Back · left — another page · app_closed — True Find went away) */
    private fun goOff(why: String) {
        if (!online && finding == null) return
        online = false
        GoOnlineMode.setOnline(context, false)
        stopBeat()
        syncFinding()
        paintButton()
        if (Demo.on) { GoOnlineDemo.function("goOnline", JSONObject().put("action", "off")); return }
        Api.invoke("goOnline", JSONObject().put("action", "off").put("reason", why)) { r ->
            // (a lost answer: the server sets her offline by itself 3 minutes after the last check-in)
            if (r.ok && shown) take(r, quiet = true)
        }
    }

    /** the check-in is on its 30 s rhythm ([startBeat]) */
    private var beatOn = false
    /** "Finding match…" checks in every 30 s (also during a call); the server may have set her offline meanwhile */
    private val beatTick: Runnable = object : Runnable {
        override fun run() {
            if (!online) { beatOn = false; return }
            if (finding != null || inCall()) {
                if (Demo.on) Unit
                else {
                    // (scale, 8 Dec 2026) on "Finding match…" with the page on the screen, the page comes with the check-in:
                    // it was asked for separately every 30 s as well ("status") — two requests where one does
                    val withPage = beatBringsPage()
                    val ask = JSONObject().put("action", "beat")
                    if (withPage) ask.put("page", true)
                    Api.invoke("goOnline", ask) { r ->
                        val page = if (withPage && r.ok) r.data.optJSONObject("page") else null
                        when {
                            page != null -> { lastLoad = System.currentTimeMillis(); PageFx.whenStill("Go Online") { take(Api.Result(r.status, page, null), quiet = true) } }
                            // (a server without it, or the check-in failed: the page asks the usual way)
                            withPage -> load()
                            r.ok && r.data.has("online") && !r.data.optBoolean("online") && online -> load()
                        }
                    }
                }
            }
            main.postDelayed(this, BEAT_MS)
        }
    }
    /** the page's own 30 s look is left out while the check-in brings the page (on "Finding match…", no call on) */
    private fun beatBringsPage(): Boolean = online && finding != null && !inCall() && shown && appOn && !Demo.on
    /**
     * The check-in keeps its own 30 s rhythm once she is online (8 Dec 2026): every answer of the page started it
     * over, and the page asked every 30 s too — so the check-in could wait minute after minute (also through a call),
     * and after a long call the server's 3-minute rule could set her offline before it came.
     */
    private fun startBeat() { if (beatOn) return; beatOn = true; main.removeCallbacks(beatTick); main.postDelayed(beatTick, BEAT_MS) }
    private fun stopBeat() { beatOn = false; main.removeCallbacks(beatTick) }

    private var appOn = true
    fun onAppVisible(visible: Boolean) {
        appOn = visible
        if (!shown) return
        if (visible) { load(); schedulePoll(); main.removeCallbacks(tick); main.postDelayed(tick, TICK_MS) }
        else { main.removeCallbacks(pollTick); main.removeCallbacks(tick) }
    }

    private val pollTick = Runnable { if (shown && appOn && !beatBringsPage()) load(); schedulePoll() }
    private fun schedulePoll() { main.removeCallbacks(pollTick); if (shown && appOn) main.postDelayed(pollTick, Api.pace(POLL_MS)) }
    private val tick: Runnable = object : Runnable { override fun run() { if (shown) { finding?.minute(); main.postDelayed(this, TICK_MS) } } }

    // ═════════════════ data ═════════════════
    fun load(done: (() -> Unit)? = null) {
        if (loading) { done?.invoke(); return }
        if (!Api.ready) { main.postDelayed({ if (shown) load() }, 700); done?.invoke(); return }
        loading = true
        lastLoad = System.currentTimeMillis()
        Api.invoke("goOnline", JSONObject().put("action", "status")) { r ->
            loading = false
            // (only reading where she stands: not in the middle of a page move — it waits the few tenths of a second
            // until the slide ends, owner 3 Dec 2026)
            PageFx.whenStill("Go Online") { take(r, quiet = true); done?.invoke() }
        }
    }

    /** an answer of goOnline (status / on / off): the page shows it */
    private fun take(r: Api.Result, quiet: Boolean) {
        val d = r.data
        if (!r.ok) {
            if (!quiet || data == null) {
                failed = data == null
                if (!quiet) message("Couldn't do that", Tf.err(r, "Something went wrong. Please try again."))
                else if (r.status != 401) toast.show("Could not load. Check your internet.", bottomPx = Ui.dpi(88f))
            }
            render()
            return
        }
        if (d.has("female") && !d.optBoolean("female")) {
            // not a girl (a profile changed, or the phone remembered wrong): the normal Explore
            GoOnlineMode.set(context, "m")
            return
        }
        failed = false
        data = d
        online = d.optBoolean("online")
        // (क) online on the server, but she is not on "Finding match…" (True Find opened on another page): offline
        if (online && !shown && !inCall() && !switching) { goOff("left"); return }
        GoOnlineMode.setOnline(context, online)
        val serverNow = Tf.ms(d.optString("now"))
        if (serverNow > 0) clockShift = serverNow - System.currentTimeMillis()
        sinceMs = if (online) Tf.ms(d.optString("since")).let { if (it > 0) it - clockShift else System.currentTimeMillis() } else 0L
        d.optString("note").takeIf { it.isNotEmpty() }?.let { toast.show(it, bottomPx = Ui.dpi(88f)) }
        render()
        syncFinding()
        // once: "You're offline now" (2 calls in a row); the month's bonus to collect
        main.post { popUps() }
    }

    // ═════════════════ drawing the data ═════════════════
    private fun render() {
        val d = data
        val me = d?.optJSONObject("me")
        val first = me?.optString("first_name").orEmpty()
        hello.text = if (first.isNotEmpty()) "Ready to talk, $first?" else "Ready to talk?"
        hello.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.dp(26f)); One.fit(hello, resources.displayMetrics.widthPixels - Ui.dpi(40f), 19f)
        if (d != null || !MyRing.avatar.isNullOrEmpty()) face.set(EarnPages.faceOf(me))
        onTop(topColor)

        val m = d?.optJSONObject("money")
        // everything she earns — calls, gifts, Super Chat, the Reconnect Bonus — waits here in ₹ until she taps Collect
        // (owner, 7 Dec 2026; older servers sent the same ₹ as "gems")
        toCollect = if (m != null) max(0.0, m.optDouble("to_collect", m.optDouble("gems", m.optDouble("hearts_worth", 0.0)))) else 0.0
        due.text = if (m != null) GoHistoryPage.rupees(toCollect) else "₹–"
        collectBtn.alpha = if (toCollect > 0 || m == null) 1f else .5f
        cash.text = if (m != null) GoHistoryPage.rupees(m.optDouble("balance", 0.0)) else "₹–"
        today.text = if (m != null) GoHistoryPage.rupees(m.optDouble("today", 0.0)) else "₹–"
        week.text = if (m != null) GoHistoryPage.rupees(m.optDouble("week", 0.0)) else "₹–"
        val pend = m?.optJSONObject("payout")?.takeIf { it.optString("state") == "pending" }
        onWay.visibility = if (pend != null) View.VISIBLE else View.GONE
        if (pend != null) onWay.text = "${GoHistoryPage.rupees(pend.optDouble("amount", 0.0))} on its way"
        // ₹ a minute of a call: her share of a voice / video minute (the server's rates)
        val hv = m?.optDouble("voice_rate", m.optDouble("gem_voice", 0.0)) ?: 0.0
        val hd = m?.optDouble("video_rate", m.optDouble("gem_video", 0.0)) ?: 0.0
        rates.text = listOfNotNull(if (hv > 0) "Voice ${GoHistoryPage.rupees(hv)} a minute" else null, if (hd > 0) "Video ${GoHistoryPage.rupees(hd)} a minute" else null).joinToString(" · ").ifEmpty { " " }
        val b = d?.optJSONObject("bonus")
        bonus.text = if (b != null) GoHistoryPage.rupees(b.optDouble("rupees", b.optDouble("gems", 0.0))) else "₹–"
        paintButton()
    }

    /**
     * Reconnect bonus (owner, 7 Dec 2026): ₹2 for every new person who reconnects with her, once per person, only people who
     * have bought coins. The tile shows this month's ₹; a tap says how it works.
     */
    private fun bonusSheet() {
        val b = data?.optJSONObject("bonus") ?: return
        val ctx = context
        val per = b.optInt("per", 2).takeIf { it > 0 } ?: 2; val n = b.optInt("count", 0)
        val row = Tf.row(ctx)
        fun cell(v: String, label: String, green: Boolean) = row.addView(Tf.col(ctx, Gravity.CENTER).apply {
            background = Tf.box(if (green) One.GREEN_BG else One.SOFT, 16f); setPadding(Ui.dpi(6f), Ui.dpi(12f), Ui.dpi(6f), Ui.dpi(12f))
            addView(Money.amount(ctx, v, 21f, if (green) One.GREEN else INK), Tf.ll()); addView(Tf.t(ctx, label, 12.5f, SUB, false), Tf.ll(t = 1f))
        }, Tf.ll(0, Tf.W, 1f, l = if (row.childCount > 0) 10f else 0f))
        cell("$n", if (n == 1) "person this month" else "people this month", false)
        cell(GoHistoryPage.rupees(b.optDouble("rupees", b.optDouble("gems", 0.0))), "earned this month", true)
        row.layoutParams = LinearLayout.LayoutParams(-1, -2)
        sheet("bonus", One.ask(ctx, One.dialogIcon(ctx, Tf.lu(Lu.MessagesSquare, One.PRI, 34f, 2.1f), size = 72f), "Reconnect bonus",
            "You get ₹$per when someone new reconnects with you. Once per person, and only people who have bought coins count.", One.btn(ctx, "OK") { closeLayer() }, extra = row))
    }

    // ═════════════════ the slide button ═════════════════
    private fun paintButton() {
        // owner, 12 Dec 2026: the page turns green as soon as she goes online (until the online page comes over it), and stays
        // green under it while she is online; offline it is the white page again
        (background as? GoPageBg)?.setGreen(switching || online)
        slide.alpha = if (data == null && !failed) 0.6f else 1f
        if (!switching && !online) slide.reset()
    }

    /** Collect: her earnings card goes into her cash (server: goOnline "collect") */
    private fun collect() {
        if (collecting) return
        if (toCollect <= 0.0) { toast.show("Nothing to collect yet. Calls, gifts and Super Chat add up here.", bottomPx = Ui.dpi(100f)); return }
        collecting = true; collectBtn.text = "…"
        Api.invoke("goOnline", JSONObject().put("action", "collect")) { r ->
            collecting = false; collectBtn.text = "Collect"
            if (r.ok) Sounds.play(Sounds.COINS)
            take(r, quiet = false)
        }
    }

    /** the slide button was pulled across */
    private fun toggle() {
        if (switching || online) return
        if (data == null) { slide.reset(); load(); return }
        // only a Creator goes online: her Voice Check (owner, 8 Dec 2026), then her face check (launch safety, 15 Dec 2026)
        if (data?.optBoolean("creator", true) == false || data?.optBoolean("can_earn", true) == false) { slide.reset(); money.steps(data!!); return }
        // her calls connect by themselves, so the microphone and the camera are asked for now, not when a call comes
        askPerms { ok ->
            if (!ok) { slide.reset(); message("Allow microphone and camera", "Calls connect by themselves while you're online, so True Find needs your microphone and camera first."); return@askPerms }
            if (!shown || online || switching) { if (!online && !switching) slide.reset(); return@askPerms }
            switching = true
            paintButton()
            Api.invoke("goOnline", JSONObject().put("action", "on")) { r ->
                switching = false
                val code = if (r.ok) "" else r.data.optString("code")
                if (code == "need_voice" || code == "need_face") {
                    data?.put(if (code == "need_voice") "creator" else "can_earn", false)
                    paintButton(); data?.let { money.steps(it) }; return@invoke
                }
                take(r, quiet = false)
                paintButton()
            }
        }
    }

    // ═════════════════ pop-ups ═════════════════
    private fun popUps() {
        if (!shown || layer != null || over.open) return
        val d = data ?: return
        val at = d.optString("offline_at")
        if (!online && d.optString("offline_reason") in listOf("missed_calls", "short_calls") && at.isNotEmpty() && GoOnlineMode.seen(context, "auto") != at) {
            GoOnlineMode.markSeen(context, "auto", at)
            autoOffline(d)
        }
    }

    private fun dim(onTap: () -> Unit): View = View(context).apply {
        setBackgroundColor(One.SCRIM)
        setOnClickListener { onTap() }
        alpha = 0f
        animate().alpha(1f).setDuration(220).start()
    }

    private fun closeLayer() {
        voiceStep?.let { it.dispose(); app.truefind.android.login.VoiceStep.free() }; voiceStep = null
        layer?.let { v -> hideKeyboard(v); host.removeView(v) }
        layer = null
    }
    private fun hideKeyboard(v: View) {
        try { (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(v.windowToken, 0) } catch (e: Exception) { }
    }

    /** a white sheet from the bottom with the little grey handle; [body] inside */
    private fun sheet(kind: String, body: View) {
        closeLayer()
        val ctx = context
        val l = FrameLayout(ctx).apply { elevation = Ui.dp(40f) }
        l.addView(dim { closeLayer() }, LayoutParams(-1, -1))
        val s = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = One.sheetBg()
            setPadding(Ui.dpi(One.SIDE), Ui.dpi(10f), Ui.dpi(One.SIDE), Ui.dpi(20f))
            isClickable = true
        }
        (body as? ViewGroup)?.clipChildren = false
        s.addView(One.grabber(ctx), One.grabberLp())
        s.addView(body, LinearLayout.LayoutParams(-1, -2))
        val sc = ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; isFillViewport = false; overScrollMode = View.OVER_SCROLL_NEVER }
        sc.addView(s, LayoutParams(-1, -2))
        l.addView(sc, LayoutParams(-1, -2, Gravity.BOTTOM))
        host.addView(l, LayoutParams(-1, -1))
        sc.post {
            sc.translationY = sc.height.toFloat()
            sc.animate().translationY(0f).setDuration(320).setInterpolator(android.view.animation.PathInterpolator(0.22f, 0.61f, 0.36f, 1f)).start()
        }
        layer = l
    }

    private fun message(title: String, text: String) {
        val c = One.ask(context, null, title, text, One.btn(context, "OK") { closeLayer() })
        sheet("message", c)
    }

    // ── Voice Check (owner, 8 Dec 2026): only a Creator goes online and earns ──
    private var voiceStep: app.truefind.android.login.VoiceStep? = null

    /** the Voice Check over the whole page; a pass makes her a Creator on the server at once (voiceCheck) */
    private fun openVoiceCheck(preview: String = "") {
        closeLayer()
        val ctx = context
        val vh = object : app.truefind.android.login.VoiceHost {
            override var voiceState = "ready"
            override var voiceLine = ""
            override var voiceTitle = ""
            override var voiceMsg = ""
            override var voicePassed = false
            override var voiceFails = 0
            override var voiceTriesLeft = -1
            override val voiceStandalone = true
            override fun voiceSkip() {}
            override fun voiceNext() { closeLayer(); load() }
            override fun voiceBack() { closeLayer(); if (voicePassed) load() }
        }
        val v = app.truefind.android.login.VoiceStep(ctx, vh)
        val l = FrameLayout(ctx).apply { elevation = Ui.dp(40f); isClickable = true; setBackgroundColor(T36.BG) }
        l.addView(v, LayoutParams(-1, -1))
        host.addView(l, LayoutParams(-1, -1))
        l.translationX = host.width.toFloat()
        l.animate().translationX(0f).setDuration(300).setInterpolator(android.view.animation.PathInterpolator(0.22f, 0.61f, 0.36f, 1f)).start()
        layer = l; voiceStep = v
        if (preview.isNotEmpty()) v.preview(preview, "")
    }

    /** 2 calls in a row ended within 10 s, or that never reached her phone: she was put offline (the design "Auto offline") */
    private fun autoOffline(d: JSONObject) {
        val ctx = context
        val n = d.optInt("missed_limit", 2)
        val short = d.optString("offline_reason") == "short_calls"
        val text = if (short) "You ended $n calls in a row within 10 seconds, so we set you offline. No calls will come until you go online again."
            else "$n calls in a row didn't connect to your phone, so we set you offline. Check your internet, then go online again."
        val chips = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        fun chip(s: String, fg: Int, bg: Int) = T36.t(ctx, s, 13f, fg, 700, 1.2f).apply { background = CssBox(bg, 999f); setPadding(Ui.dpi(12f), Ui.dpi(6f), Ui.dpi(12f), Ui.dpi(6f)) }
        chips.addView(chip(if (short) "$n short calls" else "$n calls not connected", One.RED, One.RED_BG))
        val from = Tf.ms(d.optString("went_online_at")); val to = Tf.ms(d.optString("offline_at"))
        if (from > 0 && to > from) {
            val mins = (to - from) / 60_000L
            val dur = if (mins < 60) "$mins min" else "${mins / 60} hr${if (mins % 60 > 0) " ${mins % 60} min" else ""}"
            chips.addView(chip("Online for $dur", One.DEEP, One.TINT), LinearLayout.LayoutParams(-2, -2).apply { leftMargin = Ui.dpi(8f) })
        }
        val c = One.ask(ctx, One.dialogIcon(ctx, SvgDrawable(Svg.of(ICON_MISSED), 34f, 34f, One.RED), One.RED_BG, 72f), "You're offline now", text,
            One.btn(ctx, "Go online again", "pay") { closeLayer(); if (!online) toggle() }, One.textBtn(ctx, "Stay offline") { closeLayer() }, chips)
        sheet("auto", c)
    }

    // ═════════════════ test pictures (made-up data) ═════════════════
    /** preview: the page as in the app with [open] on it: money · money-help · money-bottom · withdraw (-typed / -more / -done) ·
     *  history · history-tx · bonus · collect · voice-ask · face-ask / -pending / -rejected · voice · voice-pass · pressed */
    fun startPreview(open: String) {
        setShown(true)
        main.postDelayed({
            val d = data ?: return@postDelayed
            when {
                open.startsWith("money") -> { money.money(d); if (open.contains('-')) main.postDelayed({ (over.top as? MoneyPage)?.preview(open.substringAfter('-')) }, 1500) }
                open.startsWith("withdraw") -> { money.withdraw(d); if (open.contains('-')) main.postDelayed({ (over.top as? WithdrawPage)?.preview(open.substringAfter('-')) }, 900) }
                open == "history" -> money.history("earnings")
                open == "history-tx" -> money.history("payouts")
                open == "bonus" -> bonusSheet()
                open == "collect" -> collect()
                open == "voice-ask" || open.startsWith("face") -> money.steps(d)
                open == "voice" || open == "voice-pass" -> openVoiceCheck(open)
                // (Go Online just slid: the page green, the button waiting)
                open == "pressed" -> { switching = true; paintButton() }
            }
        }, 2500)
    }
}

/** a top→bottom (or left→right) gradient with round corners */
class GradientBox(private val colors: IntArray, private val radiusDp: Float, private val vertical: Boolean = false) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    override fun draw(c: Canvas) {
        val b = bounds
        r.set(b)
        p.shader = if (vertical) LinearGradient(0f, r.top, 0f, r.bottom, colors, null, Shader.TileMode.CLAMP)
            else LinearGradient(r.left, 0f, r.right, 0f, colors, null, Shader.TileMode.CLAMP)
        val rr = min(Ui.dp(radiusDp), min(r.width(), r.height()) / 2f)
        c.drawRoundRect(r, rr, rr, p)
    }
    override fun setAlpha(alpha: Int) { p.alpha = alpha }
    override fun setColorFilter(cf: ColorFilter?) { p.colorFilter = cf }
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** the Go Online page's ground: white; light green while she goes online (owner, 12 Dec 2026; the online page's green, 28 Dec) */
class GoPageBg : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    /** 0 = the light page, 1 = all green (Go Online pressed — owner, 12 Dec 2026); it fades over 300 ms */
    private var green = 0f
    private var want = false
    private var fade: android.animation.ValueAnimator? = null
    fun setGreen(on: Boolean) {
        if (on == want) return
        want = on
        fade?.cancel()
        fade = android.animation.ValueAnimator.ofFloat(green, if (on) 1f else 0f).apply {
            duration = if (Lite.reducedMotion) 0L else 300L
            addUpdateListener { green = it.animatedValue as Float; invalidateSelf() }
            start()
        }
    }
    private val greenTop = FindingView.TOP; private val greenBottom = Color.WHITE
    override fun draw(c: Canvas) {
        val b = bounds; val w = b.width().toFloat(); val h = b.height().toFloat()
        if (w <= 0f || h <= 0f) return
        // only inside its own box: drawColor would fill the whole canvas — and this page is kept ready just off the
        // screen, so that colour covered Home and the bottom bar on the phone (white screen, 6 Dec 2026)
        val ox = b.left.toFloat(); val oy = b.top.toFloat()
        c.withSave { c.clipRect(b); c.translate(ox, oy)
        p.shader = null; p.color = One.PAGE
        c.drawRect(0f, 0f, w, h, p)
        if (green > 0f) {
            p.shader = LinearGradient(0f, 0f, 0f, h, greenTop, greenBottom, Shader.TileMode.CLAMP)
            p.alpha = Math.round(255 * green)
            c.drawRect(0f, 0f, w, h, p)
            p.alpha = 255
        }
        p.shader = null
        }
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.OPAQUE
}

/** test pictures: the Go Online page's made-up answers (Demo mode) — [scene]: on · off · new · party · auto · gold · empty */
object GoOnlineDemo {
    var scene = "on"
    /** test pictures: a girl who is not a Creator yet (Voice Check needed) */
    var voiceScene = false
    /** test pictures: a Creator by voice whose face check is "ask" (none) · "pending" · "rejected" (15 Dec 2026) */
    var faceScene = ""
    var demoCollected = false
    private fun iso(minAgo: Long) = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
        .format(java.util.Date(System.currentTimeMillis() - minAgo * 60_000L))
    /** the last seven days of the same made-up girl (they add up to her week) */
    private fun week(): JSONObject {
        val names = listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat")
        val now = java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_WEEK) - 1
        val a = JSONArray(); listOf(210, 164, 96, 248, 186, 200, 136).forEachIndexed { i, v -> a.put(JSONObject().put("l", names[(now + 1 + i) % 7]).put("v", v)) }
        return JSONObject().put("role", "creator").put("stats", JSONObject().put("voice_calls", 42).put("video_calls", 7).put("talk_seconds", 3 * 3600 + 25 * 60).put("gifts", 18))
            .put("money", JSONObject().put("week", 1240)).put("series", JSONObject().put("week", a))
    }
    /** who called ([CallFaces]) */
    fun calls(ids: JSONArray): JSONObject {
        val out = JSONArray()
        for (i in 0 until ids.length()) { val id = ids.optString(i); out.put(JSONObject().put("id", id).put("caller_id", "boy-$id").put("payer_id", "boy-$id").put("caller_photo", "")) }
        return JSONObject().put("items", out)
    }
    var active = false
    fun function(name: String, payload: JSONObject): Api.Result? {
        if (name == "getDashboard" && active) return Api.Result(200, week(), null)
        if (name != "goOnline") return null
        val a = payload.optString("action")
        if (a == "on") scene = if (scene == "auto" || scene == "short") "on" else if (scene == "off" || scene == "empty") "on" else scene
        if (a == "off") scene = "off"
        if (a == "seen") return Api.Result(200, JSONObject().put("ok", true), null)
        if (a == "collect") demoCollected = true
        if (a == "beat") return Api.Result(200, JSONObject().put("ok", true).put("online", scene in listOf("on", "new", "party", "gold")), null)
        if (a == "history") return Api.Result(200, if (payload.optString("kind") == "payouts") payouts() else earnings(payload.optString("before")), null)
        val on = scene in listOf("on", "new", "party", "gold")
        // Reconnect Bonus (owner, 7 Dec 2026): ₹2 for each new person who reconnects; no levels
        val count = when (scene) { "new", "party", "empty" -> 0; "gold" -> 52; else -> 14 }
        val month = 6480.0
        val bonus = JSONObject().put("month", "2026-12").put("count", count).put("rupees", count * 2).put("total_count", count + 9).put("total_rupees", (count + 9) * 2)
            .put("gems", count * 2).put("total_gems", (count + 9) * 2)
            .put("per", 2).put("days_left", if (scene == "new" || scene == "party") 30 else 29)
            .put("level", "").put("level_label", "").put("percent", 0).put("so_far", 0).put("next", JSONObject.NULL)
            .put("levels", JSONArray()).put("last", JSONObject.NULL).put("celebrate", JSONObject.NULL)
        // her earnings card (owner, 7 Dec 2026: ₹, gifts and Super Chat too — so paise show up)
        val due = if (demoCollected) 0.0 else 163.4
        val money = JSONObject().put("balance", if (demoCollected) 2388.4 else 2225.0)
            .put("to_collect", due).put("voice_rate", 1.3).put("video_rate", 5)
            .put("gems", due).put("gems_worth", due).put("gem_rupees", 1).put("gem_voice", 1.3).put("gem_video", 5)
            .put("hearts", Math.round(due)).put("hearts_worth", due).put("heart_voice", 1.3).put("heart_video", 5)
            .put("earned_total", 3725).put("withdrawn", 1500).put("in_process", 0).put("today", 136).put("week", 1240).put("month", if (count == 0) 0 else month)
            .put("verify", when (faceScene) { "" -> "approved"; "ask" -> "none"; else -> faceScene }).put("upi", if (faceScene.isEmpty()) "neha@okaxis" else "").put("upi_name", "Neha Verma").put("can_withdraw", true)
            .put("payout", JSONObject().put("state", "none").put("amount", 0).put("at", "").put("reason", "")).put("payout_fy", "2026-27").put("payout_fy_share_paid", 1005)
        val d = JSONObject().put("female", true).put("online", on).put("creator", !voiceScene).put("can_earn", !voiceScene && faceScene.isEmpty()).put("since", if (on) iso(25) else "").put("missed_in_row", 0).put("missed_limit", 2)
            .put("offline_reason", if (scene == "auto") "missed_calls" else if (scene == "short") "short_calls" else if (!on) "self" else "").put("offline_at", if (on) "" else iso(3)).put("went_online_at", iso(if (scene == "auto" || scene == "short") 73 else 25))
            .put("me", JSONObject().put("profile_id", "demo-myprofile").put("name", "Neha Verma").put("first_name", "Neha").put("photo", "").put("photo_thumb", "").put("gender", "female"))
            .put("money", money).put("bonus", bonus).put("now", iso(0))
        return Api.Result(200, d, null)
    }

    /** made-up History lines (test pictures): calls, Reconnect Bonus, gifts, Super Chat, a game, a Collect — over three days */
    private fun earnings(before: String): JSONObject {
        fun line(id: String, minAgo: Long, kind: String, title: String, sub: String, amount: Double, to: String) =
            JSONObject().put("id", id).put("at", iso(minAgo)).put("kind", kind).put("title", title).put("sub", sub).put("amount", amount).put("gems", amount).put("to", to)
        val all = listOf(
            line("call-earn-1", 12, "call", "Voice call with Rahul", "6 min", 7.8, "card"),
            line("e2", 31, "reconnect", "Reconnect bonus", "Rahul reconnected with you", 2.0, "card"),
            line("call-earn-3", 48, "call", "Video call with Aman", "4 min", 20.0, "card"),
            line("e4", 95, "gift", "Live Room", "Gifts and Super Chat · Masti Night", 12.4, "card"),
            line("e4b", 120, "gift", "Chat gift", "From a chat", 0.4, "card"),
            line("e5", 140, "collect", "Moved to your cash", "From your earnings card", 86.0, "moved"),
            line("call-earn-6", 1500, "call", "Voice call with Sahil", "12 min", 15.6, "card"),
            line("e7", 1530, "reconnect", "Reconnect bonus", "Sahil reconnected with you", 2.0, "card"),
            line("call-earn-8", 1610, "call", "Voice call with Deepak", "2 min", 2.6, "card"),
            line("e9", 1700, "game", "Game", "Heart Chase Boxes: your share", 4.0, "card"),
            line("call-earn-10", 3000, "call", "Video call with Karan", "8 min", 40.0, "card"),
            line("e11", 3050, "reconnect", "Reconnect bonus", "Karan reconnected with you", 2.0, "card"),
        )
        val arr = JSONArray(); all.forEach { arr.put(it) }
        val r = JSONObject().put("kind", "earnings").put("items", if (before.isEmpty()) arr else JSONArray()).put("more", false).put("next", "")
        if (before.isEmpty()) r.put("totals", JSONObject().put("today", 52.8).put("week", 141.2).put("month", 425.2).put("to_collect", if (demoCollected) 0.0 else 163.4).put("gems", if (demoCollected) 0.0 else 163.4))
        return r
    }

    /** made-up withdrawals (test pictures): one in process, one paid, one not paid */
    private fun payouts(): JSONObject {
        val arr = JSONArray()
            .put(JSONObject().put("id", "p1").put("at", iso(60)).put("status", "pending").put("amount", 500).put("net", 0).put("tds", 0).put("fee", 0).put("upi", "neha@okaxis").put("utr", "").put("reason", "").put("decided_at", ""))
            .put(JSONObject().put("id", "p2").put("at", iso(4 * 1440)).put("status", "paid").put("amount", 1000).put("net", 1000).put("tds", 0).put("fee", 0).put("upi", "neha@okaxis").put("utr", "433912775120").put("reason", "").put("decided_at", iso(3 * 1440)))
            .put(JSONObject().put("id", "p3").put("at", iso(9 * 1440)).put("status", "rejected").put("amount", 300).put("net", 300).put("tds", 0).put("fee", 0).put("upi", "neha@okaxis").put("utr", "").put("reason", "UPI name did not match your profile name").put("decided_at", iso(8 * 1440)))
            .put(JSONObject().put("id", "p4").put("at", iso(15 * 1440)).put("status", "paid").put("amount", 500).put("net", 500).put("tds", 0).put("fee", 0).put("upi", "neha@okaxis").put("utr", "431277650981").put("reason", "").put("decided_at", iso(14 * 1440)))
        return JSONObject().put("kind", "payouts").put("items", arr).put("totals", JSONObject().put("withdrawn", 1500).put("received", 1500).put("in_process", 500).put("balance", 2225))
    }
}
