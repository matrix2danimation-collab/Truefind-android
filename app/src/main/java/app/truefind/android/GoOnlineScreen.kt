package app.truefind.android

import androidx.core.content.edit
import androidx.core.graphics.withSave
import androidx.core.net.toUri

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.app.NotificationManagerCompat
import app.truefind.android.login.CssBox
import app.truefind.android.login.LText
import app.truefind.android.login.Sh
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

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
}

/**
 * GO ONLINE — a girl's Explore (owner, 2 Dec 2026: "ये उनमें डाल दे जो फीमेल्स होती है … सभी ऑप्शंस काम करे इसके, विड्रॉल के भी").
 * His pick: G01 "Midnight Navy + gold Reconnect", with the final Reconnect Bonus in rupees (B01–B04).
 *  - top: green "You're online!" (calls ring even when the app is closed) / carrot "Go online, earn cash!", her photo
 *    and name, the little phone holding cash; the strip under the phone's clock in the same colour ([topColor])
 *  - My cash (navy card): her balance, today, this week; Withdraw (the sheet: amount, True Find's charge, TDS, UPI)
 *  - Reconnect Bonus: this month's Reconnects (15 Silver · 45 Gold · 90 Diamond), the bonus so far in ₹ and at the
 *    next star, the days until the count starts again; last month's star on a new month
 *  - the big button: "Go Online" / "Online · 25 min · Tap to go offline"
 *  - the 1st of the month: the bonus celebration ("Collect ₹248")
 * Direct connect (owner, 2 Dec 2026 evening — the 4 points he approved):
 *  - Go Online (microphone + camera first; once, the battery tip) → "Finding match…" over the whole screen
 *    ([FindingView]): Random / Explore calls connect by themselves there (CallManager), and after each call she is
 *    back on it. It checks in with the server every 30 s ("beat").
 *  - (क) she leaves it — Back, Go Offline, another page, True Find closed — she is offline at once.
 *  - (ग) 2 calls in a row she ended within 10 s (or 2 that never reached her phone) → the server sets her offline;
 *    she is told once ("You're offline now").
 * Server: goOnline (status / on / off / beat / seen). The rules are the server's (shared/goOnline.ts).
 */
@SuppressLint("ViewConstructor")
class GoOnlineScreen(
    ctx: Context,
    private val host: FrameLayout,
    private val go: (String, JSONObject?) -> Unit,
) : KeepPage(ctx) {

    companion object {
        // Colours: no. 3 "Midnight & Neon" from his 20 combos (owner, 2 Dec 2026): midnight top while offline, neon
        // green once online, a deep-purple My cash card
        val GREEN = Ui.c("#16A34A")
        val ORANGE = Ui.c("#111827")   // offline top (the name stays; it was carrot orange)
        val INK = Ui.c("#18213D")
        val SUB = Ui.c("#56627F")
        // no. 35 "Pastel Dream" (owner, 2 Dec 2026): plum top offline, mint green online, pink → lavender My Hearts card
        val PLUM = Ui.c("#3B3355")
        val MINT = Ui.c("#34C38F")
        val PAGE_BG = Ui.c("#FAF7FF")
        val P_INK = Ui.c("#5C1230")
        val P_SUB = Ui.c("#7A1238")
        /**
         * The earnings card's picture (owner, 7 Dec 2026, 16:14 — "जेम को ख़त्म कर दे"; it was the green TF Gem): two green
         * notes, a little 3D — the back one tilted and darker, the front one with a light edge, a ₹ in a round seal, a
         * shine on top and a soft shadow under it. 56 × 48.
         */
        const val CASH_3D = """<svg viewBox="0 0 56 48"><defs><linearGradient id="cash3f" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#3ED598"/><stop offset="1" stop-color="#0E8A5A"/></linearGradient></defs><ellipse cx="28" cy="45.6" rx="20" ry="2" fill="#06301F" fill-opacity="0.22"/><rect x="7" y="9" width="44" height="26" rx="4.5" fill="#0B6B43" transform="rotate(-9 29 22)"/><rect x="4.5" y="15.5" width="47" height="27.5" rx="4.5" fill="url(#cash3f)" stroke="#0A5C39" stroke-width="1.1"/><rect x="8.5" y="19.5" width="39" height="19.5" rx="2.6" fill="none" stroke="#C9FBE4" stroke-opacity="0.75" stroke-width="1.1"/><circle cx="28" cy="29.25" r="7.4" fill="#ECFFF6"/><g transform="translate(21.65 22.9) scale(0.53)" fill="none" stroke="#0E8A5A" stroke-width="2.7" stroke-linecap="round" stroke-linejoin="round"><path d="M6 3h12"/><path d="M6 8h12"/><path d="m6 13 8.5 8"/><path d="M6 13h3"/><path d="M9 13c6.667 0 6.667-10 0-10"/></g><circle cx="13.2" cy="29.25" r="1.9" fill="#C9FBE4"/><circle cx="42.8" cy="29.25" r="1.9" fill="#C9FBE4"/><path d="M9.5 18h13" stroke="#FFFFFF" stroke-opacity="0.6" stroke-width="1.5" stroke-linecap="round"/></svg>"""
        /** the My Hearts card's heart, a little 3D: pink → magenta body, a soft dark rim at the bottom, a light shine top-left */
        const val HEART_3D = """<svg viewBox="0 0 48 45"><defs><radialGradient id="h3b" cx="0.38" cy="0.32" r="0.75"><stop offset="0" stop-color="#FF8AD8"/><stop offset="0.55" stop-color="#E23FC8"/><stop offset="1" stop-color="#A3179A"/></radialGradient><linearGradient id="h3s" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#FFFFFF" stop-opacity="0.85"/><stop offset="1" stop-color="#FFFFFF" stop-opacity="0"/></linearGradient></defs><path fill="#2A0E6E" fill-opacity="0.35" d="M24 44.5s-17-10.6-21.2-20.8C-.2 14.3 8.8 4.9 17.2 7.7c3.4 1.2 5.6 3.6 6.8 5.6 1.2-2 3.4-4.4 6.8-5.6 8.4-2.8 17.4 6.6 14.4 16C41 33.9 24 44.5 24 44.5z"/><path fill="url(#h3b)" d="M24 42s-17-10.6-21.2-20.8C-.2 11.8 8.8 2.4 17.2 5.2c3.4 1.2 5.6 3.6 6.8 5.6 1.2-2 3.4-4.4 6.8-5.6 8.4-2.8 17.4 6.6 14.4 16C41 31.4 24 42 24 42z"/><ellipse cx="13.5" cy="13" rx="6.5" ry="4.2" fill="url(#h3s)" transform="rotate(-28 13.5 13)"/><circle cx="31.5" cy="11.5" r="1.6" fill="#FFFFFF" fill-opacity="0.7"/></svg>"""
        const val HEART = """<svg viewBox="0 0 24 22"><path fill="#D946EF" d="M12 21s-8.5-5.3-10.6-10.4C-.1 5.9 4.4 1.2 8.6 2.6 10.3 3.2 11.4 4.4 12 5.4c.6-1 1.7-2.2 3.4-2.8 4.2-1.4 8.7 3.3 7.2 8C20.5 15.7 12 21 12 21z"/></svg>"""
        // design B "Earnings card" (owner, 6 Dec 2026)
        val B_PAGE = Ui.c("#F8F7FF")
        val B_INK = Ui.c("#1A1530")
        val B_SUB = Ui.c("#6B6685")
        val B_LABEL = Ui.c("#8D88A6")
        val B_PURPLE = Ui.c("#4B2FC9")
        val B_GREEN = Ui.c("#12A36B")
        val B_GREEN_DARK = Ui.c("#0E8A5A")
        val ICON_HISTORY = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M3 12a9 9 0 1 0 2.6-6.4L3 8"/><path d="M3 3v5h5"/><path d="M12 7v5l3 2"/></svg>"""
        val BODY = Ui.c("#3D4A6B")
        val GOLD_TXT = Ui.c("#8A5F00")
        const val POLL_MS = 30_000L
        const val TICK_MS = 20_000L
        /** the "Finding match…" screen checks in this often (the server stops sending calls after 75 s without) */
        const val BEAT_MS = 30_000L

        const val BOLT = "M13 3L5 14h6l-1 7 8-11h-6z"
        val ICON_RING = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M5 4h4l2 5-2.5 1.5a11 11 0 0 0 5 5L15 13l5 2v4a2 2 0 0 1-2 2A16 16 0 0 1 3 6a2 2 0 0 1 2-2z"/><path d="M15 3a6 6 0 0 1 6 6M15 7a2 2 0 0 1 2 2"/></svg>"""
        val ICON_CLOCK = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/></svg>"""
        val ICON_POWER = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linecap="round"><path d="M12 3v8"/><path d="M6.3 6.6a8 8 0 1 0 11.4 0"/></svg>"""
        val ICON_ARROW = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="3" stroke-linecap="round" stroke-linejoin="round"><path d="M5 12h14M13 6l6 6-6 6"/></svg>"""
        val ICON_BOLT = """<svg viewBox="0 0 24 24"><path d="$BOLT" fill="currentColor"/></svg>"""
        val ICON_MISSED = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M5 4h4l2 5-2.5 1.5a11 11 0 0 0 5 5L15 13l5 2v4a2 2 0 0 1-2 2A16 16 0 0 1 3 6a2 2 0 0 1 2-2z"/><path d="M16 3l5 5M21 3l-5 5"/></svg>"""
        val ICON_BATTERY = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><rect x="2.5" y="7" width="16" height="10" rx="2"/><path d="M21.5 10.5v3"/><path d="M10.5 9l-2 3h3l-2 3"/></svg>"""
        val ICON_BELL_OFF = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><path d="M8.7 3A6 6 0 0 1 18 8a21.3 21.3 0 0 0 .6 5"/><path d="M17 17H3s3-2 3-9a4.67 4.67 0 0 1 .3-1.7"/><path d="M10.3 21a1.94 1.94 0 0 0 3.4 0"/><path d="M2 2l20 20"/></svg>"""
        val CHIP = """<svg viewBox="0 0 36 28"><rect x="1" y="1" width="34" height="26" rx="6" fill="#F6C94A" stroke="#E0A100" stroke-width="2"/></svg>"""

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

        /** "₹1,240" (whole rupees, Indian grouping; paise only when there are any) */
        fun rs(v: Double): String = "₹" + wRupees(Math.floor(v * 100.0 + 0.5) / 100.0)
        /** "₹1,240" / "₹2.40" — her earnings card's money: paise, always two figures, only when there are any */
        fun rsPaise(v: Double): String = GoHistoryPage.rupees(v)
    }

    private val main = Handler(Looper.getMainLooper())
    private val toast = TfToast(host)

    /** the strip under the phone's clock follows the top's colour (MainActivity paints it) */
    var onTop: (Int) -> Unit = {}
    val topColor: Int get() = if (finding != null) FindingView.TOP else if (historyPage != null) T36.BG else B_PAGE
    /** the strip under the phone's own buttons while "Finding match…" or History covers the bar (null: as for every page) */
    val bottomColor: Int? get() = if (finding != null) FindingView.BOTTOM else if (historyPage != null) T36.BG else null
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
    private val top = FrameLayout(ctx)
    private val face = FacePic(ctx)
    private val greet: TextView
    private val hi: TextView
    private val textBox = LinearLayout(ctx)
    private val title: TextView
    private val subIcon = ImageView(ctx)
    private val sub: TextView
    private val mascot = GoMascot(ctx)
    private val cash = FrameLayout(ctx)
    private val amount: TextView
    private lateinit var heartsN: TextView
    private lateinit var heartsWorth: TextView
    private lateinit var collectBtn: TextView
    /** her earnings card: ₹ not collected yet */
    private var toCollect = 0.0
    private var collecting = false
    /** the rate chips on the purple card: Voice ₹2/min · Video ₹7/min (wrap on narrow phones) */
    private val rateChips = FlowRow(ctx, Ui.dpi(6f), Ui.dpi(6f))
    private val today: TextView
    private val week: TextView
    private val cardChip = ImageView(ctx)
    private val inProcess: TextView
    private val bonus = LinearLayout(ctx)
    private val warn = LinearLayout(ctx)
    private val button = FrameLayout(ctx)
    private var onBtnText: TextView? = null
    private var layer: View? = null
    private var layerKind = ""
    /** "Finding match…" (over the whole screen, under calls) while she is online and on this page */
    private var finding: FindingView? = null
    /** History (owner, 7 Dec 2026): her earnings and her withdrawals, a whole page over this one and the bar */
    private var historyPage: GoHistoryPage? = null
    /** True Find is not on the phone's screen (onStop) */
    private var stopped = false
    private var wasInCall = false
    /** the celebration's "Collect" (also the phone's Back while it shows) */
    private var collect: (() -> Unit)? = null

    init {
        background = GoPageBg()   // design B (6 Dec 2026): light page, a soft mint glow top-left and lavender top-right
        clipChildren = false

        col.orientation = LinearLayout.VERTICAL
        col.clipChildren = false; col.clipToPadding = false
        col.setPadding(0, 0, 0, Ui.dpi(64f + 16f + 24f))
        scroll.isVerticalScrollBarEnabled = false
        scroll.overScrollMode = View.OVER_SCROLL_NEVER
        scroll.clipChildren = false
        scroll.addView(col, FrameLayout.LayoutParams(-1, -2))
        addView(scroll, LayoutParams(-1, -1))
        // pull down at the top: where she stands loads again — the Claude-style refresh button (owner, 8 Dec 2026)
        PullRefresh.inPlace(scroll, canPull = { shown && !switching }) { done -> load { done() } }

        // ═════ the top (owner, 6 Dec 2026 — his pick "4", design B "Earnings card"): no coloured band any more —
        // the big title on the light page, the line under it, and History as a white square on the right ═════
        top.background = null
        top.clipChildren = false
        val hello = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val names = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        greet = T36.t(ctx, Home36.greeting(), 13f, SUB, 400, 1.2f)
        hi = T36.t(ctx, "Hi there", 20f, INK, 900, 1.2f).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        names.addView(greet); names.addView(hi)
        hello.addView(names)
        // (no photo / "Good afternoon" / "Hi, name" row at the top — owner, 2 Dec 2026; kept here unseen)

        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.TOP }
        textBox.orientation = LinearLayout.VERTICAL
        title = T36.t(ctx, "Go online,\nearn cash!", 27f, B_INK, 900, 1.1f)
        title.setPadding(0, Ui.dpi(2f), 0, Ui.dpi(8f))   // the 💸 reaches above / below the letters: not cut (owner, 6 Dec 2026)
        textBox.addView(title)
        val subRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        subRow.addView(subIcon, LinearLayout.LayoutParams(Ui.dpi(15f), Ui.dpi(15f)).apply { rightMargin = Ui.dpi(6f); topMargin = Ui.dpi(1f) })
        sub = T36.t(ctx, "", 12.5f, B_SUB, 400, 1.35f)
        subRow.addView(sub, LinearLayout.LayoutParams(0, -2, 1f))
        textBox.addView(subRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(0f) })
        head.addView(textBox, LinearLayout.LayoutParams(0, -2, 1f))
        val hist = FrameLayout(ctx).apply {
            background = CssBox(Color.WHITE, 13f, 1f, Ui.c("#E6E0FA"))
            contentDescription = "History"
            // her earnings and her withdrawals (owner, 7 Dec 2026; it opened her calls before)
            setOnClickListener { openHistory("earnings") }
            Ui.pressable(this, 0.94f)
        }
        hist.addView(ImageView(ctx).apply { setImageDrawable(SvgDrawable(Svg.of(ICON_HISTORY), 19f, 19f, B_PURPLE)) }, LayoutParams(Ui.dpi(19f), Ui.dpi(19f), Gravity.CENTER))
        head.addView(hist, LinearLayout.LayoutParams(Ui.dpi(40f), Ui.dpi(40f)).apply { leftMargin = Ui.dpi(12f) })
        top.addView(head, LayoutParams(-1, -2).apply { leftMargin = Ui.dpi(20f); rightMargin = Ui.dpi(16f); topMargin = Ui.dpi(14f) })
        top.addView(mascot, LayoutParams(Ui.dpi(88f), Ui.dpi(95f), Gravity.END or Gravity.TOP))
        mascot.visibility = View.GONE
        col.addView(top, LinearLayout.LayoutParams(-1, -2))

        // ═════ My earnings — the purple card (design B; owner, 7 Dec 2026, 16:14: no TF Gems any more — everything she
        // earns, calls, gifts, Super Chat, the Reconnect Bonus, waits here in ₹ until she taps Collect; then it goes into
        // her cash): the ₹ to collect, what comes here, ₹ a minute of a call, Collect ═════
        cash.background = WalletCardArt()
        cash.elevation = Ui.dp(12f)
        cash.outlineSpotShadowColorCompat(Color.argb(200, 75, 47, 201))
        cash.clipChildren = false
        cash.setPadding(Ui.dpi(18f), Ui.dpi(18f), Ui.dpi(18f), Ui.dpi(18f))
        val cardCol = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val heartRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val hCol = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        hCol.addView(T36.t(ctx, "MY EARNINGS", 10.5f, Color.argb(191, 255, 255, 255), 700, 1.2f, 1.6f))
        heartsN = T36.t(ctx, "₹0", 32f, Color.WHITE, 900, 1.1f).apply { maxLines = 1 }
        hCol.addView(heartsN, LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dpi(4f) })
        // what comes into this card (owner, 7 Dec 2026: "गिफ्ट मिले, सुपर चैट मिले, वो सभी यहाँ पर आ जाए")
        heartsWorth = T36.t(ctx, "Calls, gifts & Super Chat", 11.5f, Ui.c("#7DF0C1"), 700, 1.3f).apply {
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            background = CssBox(Color.argb(51, 75, 227, 164), 10f)
            setPadding(Ui.dpi(9f), Ui.dpi(3f), Ui.dpi(9f), Ui.dpi(3f))
        }
        hCol.addView(heartsWorth, LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dpi(4f) })
        heartRow.addView(hCol, LinearLayout.LayoutParams(0, -2, 1f))
        // the green notes on their own, a little 3D (owner, 6–7 Dec 2026: no square box behind the picture)
        heartRow.addView(ImageView(ctx).apply { setImageDrawable(SvgDrawable(Svg.of(CASH_3D), 62f, 53f)); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO },
            LinearLayout.LayoutParams(Ui.dpi(62f), Ui.dpi(53f)).apply { leftMargin = Ui.dpi(10f) })
        cardCol.addView(heartRow)
        cardCol.addView(rateChips, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(12f) })
        collectBtn = T36.t(ctx, "Collect", 14f, B_PURPLE, 900, 1.2f).apply {
            gravity = Gravity.CENTER; maxLines = 1
            background = CssBox(Color.WHITE, 14f)
            contentDescription = "Collect"
            setOnClickListener { collect() }
            Ui.pressable(this, 0.97f)
        }
        cardCol.addView(collectBtn, LinearLayout.LayoutParams(-1, Ui.dpi(44f)).apply { topMargin = Ui.dpi(14f) })
        cash.addView(cardCol, LayoutParams(-1, -2))
        col.addView(cash, LinearLayout.LayoutParams(-1, -2).apply { leftMargin = Ui.dpi(16f); rightMargin = Ui.dpi(16f); topMargin = Ui.dpi(18f) })

        // ═════ her cash: the white panel tucked under the card, with Withdraw ═════
        val cashBox = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = CssBox(Color.WHITE, 22f, shadows = listOf(Sh(0f, 8f, 20f, 0f, Color.argb(20, 75, 47, 201))))
            elevation = Ui.dp(1f)
            setPadding(Ui.dpi(16f), Ui.dpi(40f), Ui.dpi(14f), Ui.dpi(16f))
        }
        val cashCol = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val cashHead = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        cashHead.addView(T36.t(ctx, "AVAILABLE CASH", 10f, B_LABEL, 700, 1.2f, 1.4f))
        inProcess = T36.t(ctx, "", 10f, Ui.c("#8A5F00"), 700, 1.2f).apply { visibility = View.GONE }
        cashHead.addView(inProcess, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = Ui.dpi(8f) })
        cardChip.visibility = View.GONE
        cashCol.addView(cashHead)
        amount = T36.t(ctx, "₹–", 24f, B_INK, 900, 1.15f).apply { maxLines = 1 }
        cashCol.addView(amount, LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dpi(3f) })
        val tw = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        today = T36.t(ctx, "₹–", 11f, B_SUB, 700, 1.3f).apply { maxLines = 1 }
        week = T36.t(ctx, "₹–", 11f, B_SUB, 700, 1.3f).apply { maxLines = 1 }
        tw.addView(T36.t(ctx, "Today: ", 11f, B_SUB, 400, 1.3f)); tw.addView(today)
        tw.addView(T36.t(ctx, " · This week: ", 11f, B_SUB, 400, 1.3f)); tw.addView(week)
        cashCol.addView(tw, LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dpi(2f) })
        cashBox.addView(cashCol, LinearLayout.LayoutParams(0, -2, 1f))
        val wd = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = CssBox(Ui.c("#FFC93C"), 14f, gradient = intArrayOf(Ui.c("#FFC93C"), Ui.c("#F5A80E")))
            setPadding(Ui.dpi(16f), 0, Ui.dpi(16f), 0)
            contentDescription = "Withdraw"
            setOnClickListener { openWithdraw() }
        }
        wd.addView(T36.t(ctx, "Withdraw", 14f, Ui.c("#3A2600"), 900, 1.2f))
        wd.addView(ImageView(ctx).apply { setImageDrawable(SvgDrawable(Svg.of(ICON_ARROW), 14f, 14f, Ui.c("#3A2600"))) }, LinearLayout.LayoutParams(Ui.dpi(14f), Ui.dpi(14f)).apply { leftMargin = Ui.dpi(6f) })
        Ui.pressable(wd, 0.96f)
        cashBox.addView(wd, LinearLayout.LayoutParams(-2, Ui.dpi(44f)).apply { leftMargin = Ui.dpi(10f) })
        col.addView(cashBox, LinearLayout.LayoutParams(-1, -2).apply { leftMargin = Ui.dpi(16f); rightMargin = Ui.dpi(16f); topMargin = -Ui.dpi(26f) })

        // ═════ Reconnect Bonus (filled by renderBonus) ═════
        bonus.orientation = LinearLayout.VERTICAL
        bonus.background = CssBox(Color.WHITE, 22f, shadows = listOf(Sh(0f, 6f, 18f, 0f, Color.argb(20, 75, 47, 201))))
        bonus.setPadding(Ui.dpi(16f), Ui.dpi(16f), Ui.dpi(16f), Ui.dpi(16f))
        col.addView(bonus, LinearLayout.LayoutParams(-1, -2).apply { leftMargin = Ui.dpi(16f); rightMargin = Ui.dpi(16f); topMargin = Ui.dpi(16f) })

        // ═════ notifications off: calls can't ring while the app is closed ═════
        warn.orientation = LinearLayout.HORIZONTAL
        warn.gravity = Gravity.CENTER_VERTICAL
        warn.background = CssBox(Ui.c("#FFF7E6"), 16f, 1f, Ui.c("#FDE3A7"))
        warn.setPadding(Ui.dpi(12f), Ui.dpi(12f), Ui.dpi(12f), Ui.dpi(12f))
        warn.visibility = View.GONE
        warn.addView(ImageView(ctx).apply { setImageDrawable(SvgDrawable(Svg.of(ICON_BELL_OFF), 22f, 22f, Ui.c("#B45309"))) }, LinearLayout.LayoutParams(Ui.dpi(22f), Ui.dpi(22f)).apply { rightMargin = Ui.dpi(10f) })
        val warnText = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        warnText.addView(T36.t(ctx, "Notifications are off", 14.5f, Ui.c("#92400E"), 900, 1.25f))
        warnText.addView(T36.t(ctx, "Reconnect calls can't ring while True Find is in the background.", 12.5f, Ui.c("#92400E"), 400, 1.35f))
        warn.addView(warnText, LinearLayout.LayoutParams(0, -2, 1f))
        warn.addView(T36.t(ctx, "Turn on", 13.5f, Color.WHITE, 900, 1.2f).apply {
            gravity = Gravity.CENTER; background = CssBox(Ui.c("#B45309"), 16f)
            setPadding(Ui.dpi(14f), Ui.dpi(8f), Ui.dpi(14f), Ui.dpi(8f))
            setOnClickListener { openNotificationSettings() }
        }, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = Ui.dpi(8f) })
        col.addView(warn, LinearLayout.LayoutParams(-1, -2).apply { leftMargin = Ui.dpi(16f); rightMargin = Ui.dpi(16f); topMargin = Ui.dpi(14f) })

        // ═════ the big button, 16 above the bottom bar ═════
        // (a soft fade of the page's colour behind it: what scrolls under it never shows around the button)
        addView(View(ctx).apply {
            background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(T36.a(B_PAGE, 0f), T36.a(B_PAGE, 0.94f), B_PAGE))
        }, LayoutParams(-1, Ui.dpi(64f + 16f + 30f), Gravity.BOTTOM))
        button.isClickable = true
        button.setOnClickListener { toggle() }
        Ui.pressable(button, 0.97f)
        addView(button, LayoutParams(-1, Ui.dpi(64f), Gravity.BOTTOM).apply { leftMargin = Ui.dpi(16f); rightMargin = Ui.dpi(16f); bottomMargin = Ui.dpi(16f) })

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
        } else {
            visibility = View.GONE
            closeLayer()
            closeHistory(animated = false)
            main.removeCallbacks(pollTick); main.removeCallbacks(tick)
            // (क) she left "Finding match…" for another page: offline at once (a call never counts as leaving)
            if (online && !inCall()) goOff("left")
            syncFinding()
        }
    }

    /** the phone's Back while this page is on screen: closes a pop-up first; on "Finding match…" she goes offline */
    fun onBack(): Boolean {
        if (layer != null) { if (layerKind == "party") collect?.invoke() else if (voiceStep?.onBack() == true) Unit else closeLayer(); return true }
        if (historyPage != null) { closeHistory(animated = true); return true }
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

    // ═════════════════ History ═════════════════
    /** her History page (the top History button): [tab] "earnings" or "payouts" */
    fun openHistory(tab: String) {
        if (historyPage != null || finding != null) return
        val pg = GoHistoryPage(context, tab) { closeHistory(animated = true) }
        pg.elevation = Ui.dp(34f)
        host.addView(pg, LayoutParams(-1, -1))
        historyPage = pg
        pg.popIn()
        onTop(topColor); onFinding()
    }
    private fun closeHistory(animated: Boolean) {
        val pg = historyPage ?: return
        historyPage = null
        if (animated) pg.popOut { host.removeView(pg) } else host.removeView(pg)
        onTop(topColor); onFinding()
        // what she collected or withdrew meanwhile shows on the page
        if (animated && shown) load()
    }

    // ═════════════════ "Finding match…" ═════════════════
    /** shows or removes "Finding match…" to match: on this page, online, the page's data known */
    private fun syncFinding() {
        val want = shown && online && data != null
        val f0 = finding
        if (want && f0 == null) {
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
            val me = data?.optJSONObject("me")
            val m = data?.optJSONObject("money")
            f.bind(MemberPortraits.chosen(MyRing.avatar)?.let { listOf(it) } ?: listOf(me?.optString("photo_thumb").orEmpty(), me?.optString("photo").orEmpty()), sinceMs, if (m != null) rs(m.optDouble("today", 0.0)) else "₹–")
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
        drawnBtn = ""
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
    /** "Online · 25 min" counts on by itself */
    private val tick: Runnable = object : Runnable { override fun run() { if (shown) { paintButton(); main.postDelayed(this, TICK_MS) } } }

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
        hi.text = if (first.isNotEmpty()) "Hi, $first" else "Hi there"
        greet.text = Home36.greeting()
        val full = me?.optString("photo").orEmpty()
        face.setPhoto(MemberPortraits.chosen(MyRing.avatar)?.let { listOf(it) } ?: listOf(me?.optString("photo_thumb").orEmpty(), full))

        // top (design B): dark title on the light page — "You're online!" in green with its dot once she is online
        onTop(topColor)
        if (online) {
            val dot = SvgDrawable(Svg.of("""<svg viewBox="0 0 20 20"><circle cx="10" cy="10" r="10" fill="#12A36B" fill-opacity="0.22"/><circle cx="10" cy="10" r="5" fill="#12A36B"/></svg>"""), 20f, 20f)
            dot.setBounds(0, 0, Ui.dpi(20f), Ui.dpi(20f))
            title.text = SpannableStringBuilder("  You're online!").apply {
                setSpan(android.text.style.ImageSpan(dot, android.text.style.DynamicDrawableSpan.ALIGN_BASELINE), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                setSpan(ForegroundColorSpan(B_GREEN), 2, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.dp(26f / T36.SCALE))
            (title as? LText)?.cssLine(Ui.dp(1.12f * 26f))
            subIcon.setImageDrawable(SvgDrawable(Svg.of(ICON_CLOCK), 15f, 15f, B_GREEN))
            sub.setText(R.string.label_go_online_screen_calls_can_ring_now_keep_the)
        } else {
            title.text = SpannableStringBuilder("Go online,\n").apply {
                val st = length
                append("earn cash! 💸")
                setSpan(ForegroundColorSpan(B_GREEN), st, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            title.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.dp(27f / T36.SCALE))
            (title as? LText)?.cssLine(Ui.dp(1.1f * 27f))
            subIcon.setImageDrawable(SvgDrawable(Svg.of(ICON_CLOCK), 15f, 15f, B_SUB))
            sub.setText(R.string.label_go_online_screen_turn_on_availability_to_start_receiving)
        }

        // My cash
        val m = d?.optJSONObject("money")
        amount.text = if (m != null) rs(m.optDouble("balance", 0.0)) else "₹–"
        today.text = if (m != null) rs(m.optDouble("today", 0.0)) else "₹–"
        week.text = if (m != null) rs(m.optDouble("week", 0.0)) else "₹–"
        // her earnings card: ₹ not collected yet (owner, 7 Dec 2026, 16:14: no gems — calls, gifts, Super Chat, the
        // Reconnect Bonus all come here; older servers sent the same ₹ as "gems")
        toCollect = if (m != null) max(0.0, m.optDouble("to_collect", m.optDouble("gems", m.optDouble("hearts_worth", 0.0)))) else 0.0
        heartsN.text = rsPaise(toCollect)
        heartsN.contentDescription = "My earnings: ${rsPaise(toCollect)} to collect"
        collectBtn.text = if (toCollect > 0.0) "Collect ${rsPaise(toCollect)}" else "Collect"
        // ₹ a minute of a call: her share of a voice / video minute (the server's rates)
        val hv = if (m != null) m.optDouble("voice_rate", m.optDouble("gem_voice", m.optDouble("heart_voice", 0.0))) else 0.0
        val hd = if (m != null) m.optDouble("video_rate", m.optDouble("gem_video", m.optDouble("heart_video", 0.0))) else 0.0
        // the rate chips: Voice / Video only when the server sends her rates
        rateChips.removeAllViews()
        val chipTexts = ArrayList<String>()
        if (hv > 0) chipTexts.add("🎙️ Voice ${rsPaise(hv)}/min")
        if (hd > 0) chipTexts.add("📹 Video ${rsPaise(hd)}/min")
        for (s in chipTexts) {
            rateChips.addView(T36.t(context, s, 11f, Color.WHITE, 700, 1.2f).apply {
                maxLines = 1
                background = CssBox(Color.argb(36, 255, 255, 255), 9f)
                setPadding(Ui.dpi(9f), Ui.dpi(5f), Ui.dpi(9f), Ui.dpi(5f))
            })
        }
        val pend = m?.optJSONObject("payout")?.takeIf { it.optString("state") == "pending" }
        if (pend != null) {
            inProcess.showLabel(R.string.label_go_online_screen_in_process, rs(pend.optDouble("amount", 0.0)))
            inProcess.visibility = View.VISIBLE; cardChip.visibility = View.GONE
        } else { inProcess.visibility = View.GONE; cardChip.visibility = View.VISIBLE }

        renderBonus(d?.optJSONObject("bonus"))
        // ("Notifications are off" card is not shown — owner, 2 Dec 2026)
        paintButton()
    }

    /**
     * Reconnect Bonus (owner, 7 Dec 2026 — replaces Start · Silver · Gold · Diamond and the month-end % bonus): ₹2 for
     * every new person who reconnects with her, once per person, only people who have bought coins (into her earnings
     * card). The card: the name and "₹2 each", one line, this month's Reconnects and their ₹, the small rule.
     */
    private fun renderBonus(b: JSONObject?) {
        val ctx = context
        bonus.removeAllViews()
        val per = b?.optInt("per", 2)?.takeIf { it > 0 } ?: 2
        val count = b?.optInt("count", 0) ?: 0
        val rupeesMonth = if (b != null) b.optDouble("rupees", b.optDouble("gems", count * per.toDouble())) else 0.0

        // ── head: Reconnect Bonus · the green "₹2 each" pill ──
        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(T36.t(ctx, "Reconnect Bonus", 16.5f, B_INK, 900, 1.2f).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END },
            LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = Ui.dpi(8f) })
        val pill = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = CssBox(Ui.c("#E8FBF2"), 12f)
            setPadding(Ui.dpi(10f), Ui.dpi(4f), Ui.dpi(10f), Ui.dpi(4f))
        }
        pill.addView(T36.t(ctx, "₹$per each", 11f, B_GREEN_DARK, 900, 1.2f).apply { maxLines = 1 })
        head.addView(pill)
        bonus.addView(head)
        bonus.addView(T36.t(ctx, "Get ₹$per when someone new reconnects with you.", 12.5f, B_SUB, 400, 1.4f),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(4f) })

        // ── this month: Reconnects · ₹ ──
        val stats = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        fun tile(green: Boolean): LinearLayout = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = if (green) CssBox(Ui.c("#EFFBF5"), 14f, 1.5f, Ui.c("#BFEFD8")) else CssBox(Ui.c("#FBFAFF"), 14f, 1.5f, Ui.c("#EEEAFB"))
            setPadding(Ui.dpi(12f), Ui.dpi(10f), Ui.dpi(12f), Ui.dpi(10f))
        }
        val left = tile(false)
        left.addView(T36.t(ctx, "$count", 22f, B_INK, 900, 1.15f).apply { maxLines = 1 })
        left.addView(T36.t(ctx, if (count == 1) "Reconnect this month" else "Reconnects this month", 11f, B_SUB, 700, 1.3f).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(2f) })
        stats.addView(left, LinearLayout.LayoutParams(0, -2, 1f))
        val right = tile(true)
        val gRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        gRow.addView(T36.t(ctx, "+${rsPaise(rupeesMonth)}", 22f, B_GREEN_DARK, 900, 1.15f).apply { maxLines = 1 })
        right.addView(gRow)
        right.addView(T36.t(ctx, "Earned this month", 11f, B_SUB, 700, 1.3f).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(2f) })
        stats.addView(right, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = Ui.dpi(10f) })
        bonus.addView(stats, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(12f) })

        // ── the rule, small ──
        bonus.addView(T36.t(ctx, "Once per person · only people who have bought coins count", 11.5f, B_LABEL, 400, 1.35f),
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(10f) })
    }

    /** the star she has this month: medal + "Silver Star" on its own colour */
    private fun starChip(kind: String): View {
        val (bg, color) = when (kind) {
            "gold" -> intArrayOf(Ui.c("#FFE38A"), Ui.c("#F5B400")) to Ui.c("#5A4300")
            "diamond" -> intArrayOf(Ui.c("#E0F2FE"), Ui.c("#DDD6FE")) to Ui.c("#3B1F8E")
            else -> intArrayOf(Ui.c("#F3F4F6"), Ui.c("#D1D5DB")) to Ui.c("#374151")
        }
        val chip = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = GradientBox(bg, 14f, vertical = true)
            setPadding(Ui.dpi(4f), 0, Ui.dpi(10f), 0)
            minimumHeight = Ui.dpi(28f)
        }
        chip.addView(ImageView(context).apply { setImageDrawable(SvgDrawable(medal(kind), 20f, 20f)) }, LinearLayout.LayoutParams(Ui.dpi(20f), Ui.dpi(20f)).apply { rightMargin = Ui.dpi(5f) })
        chip.addView(T36.t(context, levelLabel(kind), 12.5f, color, 900, 1.2f).apply { maxLines = 1 })
        return chip
    }
    private fun lastChip(kind: String): View {
        val chip = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = CssBox(Ui.c("#F3F4F6"), 14f)
            setPadding(Ui.dpi(4f), 0, Ui.dpi(10f), 0)
            minimumHeight = Ui.dpi(28f)
        }
        chip.addView(ImageView(context).apply { setImageDrawable(SvgDrawable(medal(kind), 20f, 20f)) }, LinearLayout.LayoutParams(Ui.dpi(20f), Ui.dpi(20f)).apply { rightMargin = Ui.dpi(5f) })
        chip.addView(T36.t(context, "Last month: ${levelLabel(kind).removeSuffix(" Star")}", 11.5f, SUB, 700, 1.2f).apply { maxLines = 1 })
        return chip
    }

    // ═════════════════ the big button ═════════════════
    private fun minutesText(): String {
        val mins = max(0L, (System.currentTimeMillis() - sinceMs) / 60_000L)
        return if (mins < 60) "$mins min" else "${mins / 60}h${if (mins % 60 > 0) " ${mins % 60}m" else ""}"
    }

    private var drawnBtn = ""
    // design B (owner, 6 Dec 2026): Go Online a green bar (#0E9A62 → #1BC585) with a white power key on the right;
    // online a white bar with a green border and a green key
    private fun bigFill(online: Boolean): Drawable =
        if (online) CssBox(Color.WHITE, 22f, 2f, B_GREEN, shadows = listOf(Sh(0f, 8f, 18f, 0f, Color.argb(40, 18, 163, 107))))
        else GoBtnArt()
    /** the bar's words on the left and the round-cornered key on the right */
    private fun btnRow(big: String, small: String, fg: Int, keyBg: Int, keyFg: Int): Pair<LinearLayout, TextView> {
        val ctx = context
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(Ui.dpi(20f), 0, Ui.dpi(7f), 0) }
        val words = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val bigT = T36.t(ctx, big, 18f, fg, 900, 1.2f).apply { maxLines = 1 }
        words.addView(bigT)
        words.addView(T36.t(ctx, small, 11f, T36.a(fg, 0.85f), 700, 1.25f).apply { maxLines = 1 }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dpi(1f) })
        row.addView(words, LinearLayout.LayoutParams(0, -2, 1f))
        // (no power key on the right — owner, 6 Dec 2026; the whole bar is still the button)
        return row to bigT
    }
    private fun paintButton() {
        val kind = if (switching) "busy" else if (online) "on" else "off"
        // owner, 12 Dec 2026: the page turns green as soon as Go Online is pressed (until "Finding match…" comes over it),
        // and stays green under it while she is online; offline it is the light page again
        (background as? GoPageBg)?.setGreen(kind != "off")
        if (kind == drawnBtn) {
            if (kind == "on") onBtnText?.showLabel(R.string.label_go_online_screen_online, minutesText())
            button.alpha = if (data == null && !failed) 0.6f else 1f
            return
        }
        drawnBtn = kind
        button.removeAllViews()
        onBtnText = null
        button.alpha = if (data == null && !failed) 0.6f else 1f
        when (kind) {
            "on" -> {
                button.background = bigFill(online = true)
                button.contentDescription = "Online. Tap to go offline"
                val (row, t) = btnRow("Online · ${minutesText()}", "Tap to go offline", B_GREEN, B_GREEN, Color.WHITE)
                onBtnText = t
                button.addView(row, LayoutParams(-1, -1))
            }
            "off" -> {
                button.background = bigFill(online = false)
                button.contentDescription = "Go Online"
                button.addView(btnRow("Go Online", "Calls come only while you're online", Color.WHITE, Color.WHITE, Ui.c("#0E9A62")).first, LayoutParams(-1, -1))
            }
            else -> {
                button.background = bigFill(online)
                button.contentDescription = "One moment"
                button.addView(T36.t(context, if (online) "Going offline…" else "Going online…", 17f, if (online) B_GREEN else Color.WHITE, 900, 1.2f).apply { gravity = Gravity.CENTER },
                    LayoutParams(-1, -1))
            }
        }
    }

    /** Collect: her earnings card goes into her cash (server: goOnline "collect") */
    private fun collect() {
        if (collecting) return
        if (toCollect <= 0.0) { toast.show("Nothing to collect yet — calls, gifts and Super Chat add up here", bottomPx = Ui.dpi(88f)); return }
        collecting = true
        Api.invoke("goOnline", JSONObject().put("action", "collect")) { r ->
            collecting = false
            take(r, quiet = false)
        }
    }

    private fun toggle() {
        if (switching) return
        if (data == null) { load(); return }
        if (online) { goOff("self"); return }
        // only a Creator goes online (owner, 8 Dec 2026): first her Voice Check
        if (data?.optBoolean("creator", true) == false) { voiceSheet(); return }
        // then her face check (launch safety, 15 Dec 2026): a short live video, approved by the team, before she earns
        if (data?.optBoolean("can_earn", true) == false) { faceSheet(); return }
        // (owner, 2 Dec 2026 night: no "One quick setting" battery pop-up before going online)
        // her calls connect by themselves, so the microphone and the camera are asked for now, not when a call comes
        askPerms { ok ->
            if (!ok) { message("Allow microphone and camera", "Calls connect by themselves while you're online, so True Find needs your microphone and camera first."); return@askPerms }
            if (!shown || online || switching) return@askPerms
            switching = true
            paintButton()
            Api.invoke("goOnline", JSONObject().put("action", "on")) { r ->
                switching = false
                drawnBtn = ""
                if (!r.ok && r.data.optString("code") == "need_voice") { data?.put("creator", false); paintButton(); voiceSheet(); return@invoke }
                if (!r.ok && r.data.optString("code") == "need_face") { data?.put("can_earn", false); paintButton(); faceSheet(); return@invoke }
                take(r, quiet = false)
                if (r.ok && r.data.optBoolean("online")) button.performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP)
            }
        }
    }

    /** once, before she first goes online with battery saver holding True Find back */
    private fun batteryTip() {
        GoOnlineMode.markSeen(context, "battery", "1")
        val ctx = context
        val c = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        val ic = FrameLayout(ctx).apply { background = CssBox(Ui.c("#FFF4D6"), 38f) }
        ic.addView(ImageView(ctx).apply { setImageDrawable(SvgDrawable(Svg.of(ICON_BATTERY), 34f, 34f, Ui.c("#B45309"))) }, LayoutParams(Ui.dpi(34f), Ui.dpi(34f), Gravity.CENTER))
        c.addView(ic, LinearLayout.LayoutParams(Ui.dpi(76f), Ui.dpi(76f)).apply { topMargin = Ui.dpi(22f) })
        c.addView(T36.t(ctx, "One quick setting", 22f, INK, 900, 1.2f).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dpi(16f) })
        c.addView(T36.t(ctx, "So calls reach you instantly, set True Find's Battery to \u201CNo restrictions\u201D.\nSettings → Battery → No restrictions", 15f, SUB, 400, 1.5f).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(8f) })
        c.addView(bigButton("Open settings", Ui.c("#B45309"), Color.WHITE, Color.argb(77, 180, 83, 9)) { closeLayer(); FindingView.openBatterySettings(context) },
            LinearLayout.LayoutParams(-1, Ui.dpi(56f)).apply { topMargin = Ui.dpi(22f) })
        c.addView(T36.t(ctx, "Go online now", 16f, SUB, 700, 1.2f).apply { gravity = Gravity.CENTER; setOnClickListener { closeLayer(); toggle() } },
            LinearLayout.LayoutParams(-1, Ui.dpi(48f)).apply { topMargin = Ui.dpi(6f) })
        sheet("battery", c)
    }

    private fun notificationsOn(): Boolean = try { NotificationManagerCompat.from(context).areNotificationsEnabled() } catch (e: Exception) { true }
    private fun openNotificationSettings() {
        val ctx = context
        val i = if (Build.VERSION.SDK_INT >= 26) Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
            else Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${ctx.packageName}".toUri())
        try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) {
            try { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${ctx.packageName}".toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e2: Exception) { }
        }
    }

    // ═════════════════ pop-ups ═════════════════
    private fun popUps() {
        if (!shown || layer != null) return
        val d = data ?: return
        val party = d.optJSONObject("bonus")?.optJSONObject("celebrate")
        val id = party?.optString("id").orEmpty()
        if (party != null && id.isNotEmpty() && GoOnlineMode.seen(context, "party") != id) { celebrate(party, d); return }
        val at = d.optString("offline_at")
        if (!online && d.optString("offline_reason") in listOf("missed_calls", "short_calls") && at.isNotEmpty() && GoOnlineMode.seen(context, "auto") != at) {
            GoOnlineMode.markSeen(context, "auto", at)
            autoOffline(d)
        }
    }

    private fun dim(onTap: () -> Unit): View = View(context).apply {
        setBackgroundColor(Color.argb(158, 10, 16, 40))
        setOnClickListener { onTap() }
        alpha = 0f
        animate().alpha(1f).setDuration(220).start()
    }

    private fun closeLayer() {
        voiceStep?.dispose(); voiceStep = null
        layer?.let { v -> hideKeyboard(v); host.removeView(v) }
        layer = null; layerKind = ""; collect = null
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
            background = CssBox(Color.WHITE, 0f, corners = floatArrayOf(28f, 28f, 0f, 0f))
            setPadding(Ui.dpi(22f), Ui.dpi(12f), Ui.dpi(22f), Ui.dpi(24f))
            isClickable = true
            clipChildren = false; clipToPadding = false   // (the buttons' soft shadows are not cut)
        }
        (body as? ViewGroup)?.clipChildren = false
        s.addView(View(ctx).apply { background = CssBox(Ui.c("#D9DFEE"), 3f) }, LinearLayout.LayoutParams(Ui.dpi(44f), Ui.dpi(5f)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        s.addView(body, LinearLayout.LayoutParams(-1, -2))
        val sc = ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; isFillViewport = false; overScrollMode = View.OVER_SCROLL_NEVER }
        sc.addView(s, LayoutParams(-1, -2))
        l.addView(sc, LayoutParams(-1, -2, Gravity.BOTTOM))
        host.addView(l, LayoutParams(-1, -1))
        sc.post {
            sc.translationY = sc.height.toFloat()
            sc.animate().translationY(0f).setDuration(320).setInterpolator(android.view.animation.PathInterpolator(0.22f, 0.61f, 0.36f, 1f)).start()
        }
        layer = l; layerKind = kind
    }

    private fun message(title: String, text: String) {
        val c = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        c.addView(T36.t(context, title, 20f, INK, 900, 1.25f).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(18f) })
        c.addView(T36.t(context, text, 14.5f, SUB, 400, 1.45f).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(8f) })
        c.addView(bigButton("OK", Ui.c("#EEF2FF"), INK) { closeLayer() }, LinearLayout.LayoutParams(-1, Ui.dpi(52f)).apply { topMargin = Ui.dpi(20f) })
        sheet("message", c)
    }

    // ── Voice Check (owner, 8 Dec 2026): only a Creator goes online and earns ──
    private var voiceStep: app.truefind.android.login.VoiceStep? = null

    /** "Voice Check needed": tapping Go Online before she is a Creator */
    private fun voiceSheet() {
        val ctx = context
        val c = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        c.addView(ImageView(ctx).apply { setImageDrawable(SvgDrawable(Svg.of(app.truefind.android.login.VoiceStep.ART_MIC), 96f, 96f)) },
            LinearLayout.LayoutParams(Ui.dpi(96f), Ui.dpi(96f)).apply { topMargin = Ui.dpi(18f) })
        c.addView(T36.t(ctx, "Voice Check needed", 22f, INK, 900, 1.2f).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dpi(12f) })
        c.addView(T36.t(ctx, "Only verified creators can go online and earn. Read one short line aloud — it takes 8 seconds.", 15f, SUB, 400, 1.5f).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(8f) })
        c.addView(bigButton("Start Voice Check", Ui.c("#6C4BFF"), Color.WHITE, Color.argb(60, 108, 75, 255)) { openVoiceCheck() },
            LinearLayout.LayoutParams(-1, Ui.dpi(56f)).apply { topMargin = Ui.dpi(22f) })
        c.addView(T36.t(ctx, "Not now", 16f, SUB, 700, 1.2f).apply { gravity = Gravity.CENTER; setOnClickListener { closeLayer() } },
            LinearLayout.LayoutParams(-1, Ui.dpi(48f)).apply { topMargin = Ui.dpi(6f) })
        sheet("voice-ask", c)
    }

    /**
     * "Verify your face once" (launch safety, 15 Dec 2026): a Creator by voice goes online, takes paid calls and goes
     * live only after her short live video + UPI (the Verification page) is approved by the team — before, it was asked
     * only at her first withdrawal. The text follows the check's state (money.verify: none · pending · rejected).
     */
    private fun faceSheet() {
        val ctx = context
        val st = data?.optJSONObject("money")?.optString("verify").orEmpty()
        val c = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        val ic = FrameLayout(ctx).apply { background = CssBox(Ui.c("#EEEAFF"), 38f) }
        ic.addView(ImageView(ctx).apply { setImageDrawable(Tf.lu(Lu.ShieldCheck, Ui.c("#6C4BFF"), 34f, 2.1f)) }, LayoutParams(Ui.dpi(34f), Ui.dpi(34f), Gravity.CENTER))
        c.addView(ic, LinearLayout.LayoutParams(Ui.dpi(76f), Ui.dpi(76f)).apply { topMargin = Ui.dpi(22f) })
        val title = when (st) { "pending" -> "Checking your video"; "rejected" -> "Please verify again"; else -> "Verify your face once" }
        val text = when (st) {
            "pending" -> "Our team is checking your live video. You can go online and earn as soon as you are verified."
            "rejected" -> "Your live video was not approved. Record a new, clear video to go online and earn."
            else -> "Before you go online and earn, record a short live video and add your UPI. It keeps True Find safe for everyone."
        }
        c.addView(T36.t(ctx, title, 22f, INK, 900, 1.2f).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dpi(16f) })
        c.addView(T36.t(ctx, text, 15f, SUB, 400, 1.5f).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(8f) })
        if (st == "pending") {
            c.addView(bigButton("OK", Ui.c("#EEF2FF"), INK) { closeLayer() }, LinearLayout.LayoutParams(-1, Ui.dpi(52f)).apply { topMargin = Ui.dpi(22f) })
        } else {
            c.addView(bigButton(if (st == "rejected") "Verify again" else "Verify now", Ui.c("#6C4BFF"), Color.WHITE, Color.argb(60, 108, 75, 255)) {
                closeLayer(); go("/register/verification", null)
            }, LinearLayout.LayoutParams(-1, Ui.dpi(56f)).apply { topMargin = Ui.dpi(22f) })
            c.addView(T36.t(ctx, "Not now", 16f, SUB, 700, 1.2f).apply { gravity = Gravity.CENTER; setOnClickListener { closeLayer() } },
                LinearLayout.LayoutParams(-1, Ui.dpi(48f)).apply { topMargin = Ui.dpi(6f) })
        }
        sheet("face-ask", c)
    }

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
        layer = l; layerKind = "voice"; voiceStep = v
        if (preview.isNotEmpty()) v.preview(preview, "")
    }

    private fun bigButton(label: String, bg: Int, color: Int, shadow: Int = 0, click: () -> Unit): TextView =
        T36.t(context, label, 17f, color, 900, 1.2f).apply {
            gravity = Gravity.CENTER
            background = CssBox(bg, 28f, shadows = if (shadow != 0) listOf(Sh(0f, 8f, 20f, 0f, shadow)) else emptyList())
            setOnClickListener { click() }
            Ui.pressable(this, 0.97f)
        }

    /** 2 calls in a row ended within 10 s, or that never reached her phone: she was put offline (the design "Auto offline") */
    private fun autoOffline(d: JSONObject) {
        val ctx = context
        val c = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        val ic = FrameLayout(ctx).apply { background = CssBox(Ui.c("#FDECEC"), 38f) }
        ic.addView(ImageView(ctx).apply { setImageDrawable(SvgDrawable(Svg.of(ICON_MISSED), 34f, 34f, Ui.c("#D92D20"))) }, LayoutParams(Ui.dpi(34f), Ui.dpi(34f), Gravity.CENTER))
        c.addView(ic, LinearLayout.LayoutParams(Ui.dpi(76f), Ui.dpi(76f)).apply { topMargin = Ui.dpi(22f) })
        c.addView(T36.t(ctx, "You're offline now", 22f, INK, 900, 1.2f).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dpi(16f) })
        val n = d.optInt("missed_limit", 2)
        val short = d.optString("offline_reason") == "short_calls"
        c.addView(T36.t(ctx, if (short) "You ended $n calls in a row within 10 seconds, so we set you offline. No calls will come until you go online again."
            else "$n calls in a row didn't connect to your phone, so we set you offline. Check your internet, then go online again.", 15f, SUB, 400, 1.5f).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(8f) })
        val chips = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        fun chip(s: String, fg: Int, bg: Int) = T36.t(ctx, s, 13f, fg, 700, 1.2f).apply { background = CssBox(bg, 14f); setPadding(Ui.dpi(12f), Ui.dpi(6f), Ui.dpi(12f), Ui.dpi(6f)) }
        chips.addView(chip(if (short) "$n short calls" else "$n calls not connected", Ui.c("#B42318"), Ui.c("#FDECEC")))
        val from = Tf.ms(d.optString("went_online_at")); val to = Tf.ms(d.optString("offline_at"))
        if (from > 0 && to > from) {
            val mins = (to - from) / 60_000L
            val dur = if (mins < 60) "$mins min" else "${mins / 60} hr${if (mins % 60 > 0) " ${mins % 60} min" else ""}"
            chips.addView(chip("Online for $dur", BODY, Ui.c("#F0F3FA")), LinearLayout.LayoutParams(-2, -2).apply { leftMargin = Ui.dpi(8f) })
        }
        c.addView(chips, LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dpi(16f) })
        c.addView(bigButton("Go Online again", Ui.c("#0A8A4E"), Color.WHITE, Color.argb(77, 10, 138, 78)) { closeLayer(); if (!online) toggle() },
            LinearLayout.LayoutParams(-1, Ui.dpi(56f)).apply { topMargin = Ui.dpi(22f) })
        c.addView(T36.t(ctx, "Stay offline", 16f, SUB, 700, 1.2f).apply { gravity = Gravity.CENTER; setOnClickListener { closeLayer() } },
            LinearLayout.LayoutParams(-1, Ui.dpi(48f)).apply { topMargin = Ui.dpi(6f) })
        sheet("auto", c)
    }

    /** the 1st of the month: last month's Reconnect Bonus, with confetti (the design B03) */
    private fun celebrate(party: JSONObject, d: JSONObject) {
        closeLayer()
        val ctx = context
        val id = party.optString("id")
        val level = party.optString("level")
        val amountTxt = rs(party.optDouble("bonus", 0.0))
        val l = FrameLayout(ctx).apply { elevation = Ui.dp(40f); isClickable = true }
        l.addView(View(ctx).apply { setBackgroundColor(Color.argb(158, 10, 16, 40)) }, LayoutParams(-1, -1))
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            background = CssBox(Color.WHITE, 28f, shadows = listOf(Sh(0f, 20f, 50f, 0f, Color.argb(89, 0, 0, 0))))
            setPadding(Ui.dpi(22f), 0, Ui.dpi(22f), Ui.dpi(22f))
            clipChildren = false
            clipToPadding = false   // (the confetti top reaches the card's edges)
        }
        val art = FrameLayout(ctx)
        art.addView(PartyArt(ctx, level), LayoutParams(-1, -1))
        card.addView(art, LinearLayout.LayoutParams(-1, Ui.dpi(150f)).apply { leftMargin = -Ui.dpi(22f); rightMargin = -Ui.dpi(22f) })
        val month = party.optString("month_name").ifEmpty { "Last month" }
        card.addView(T36.t(ctx, "${month.uppercase()} · ${levelLabel(level).uppercase()}", 13f, GOLD_TXT, 900, 1.2f, 1.5f).apply { gravity = Gravity.CENTER })
        val first = d.optJSONObject("me")?.optString("first_name").orEmpty()
        card.addView(T36.t(ctx, if (first.isNotEmpty()) "Congratulations, $first! 🎉" else "Congratulations! 🎉", 22f, INK, 900, 1.2f).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(6f) })
        card.addView(T36.t(ctx, "You earned a Reconnect Bonus of", 14f, BODY, 400, 1.3f).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(6f) })
        card.addView(T36.t(ctx, amountTxt, 44f, Ui.c("#0B7F47"), 900, 1.1f).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(4f) })
        val n = party.optInt("reconnects", 0)
        card.addView(T36.t(ctx, "$n Reconnects last month · added to My cash", 13f, SUB, 400, 1.3f).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(4f) })
        val collectBtn = T36.t(ctx, "Collect $amountTxt", 17f, INK, 900, 1.2f).apply {
            gravity = Gravity.CENTER
            background = LayerDrawable(arrayOf(CssBox(Ui.c("#FFB800"), 26f, shadows = listOf(Sh(0f, 6f, 14f, 0f, Color.argb(89, 255, 184, 0)))), GradientBox(intArrayOf(Ui.c("#FFD54F"), Ui.c("#FFB800")), 26f, vertical = true)))
            Ui.pressable(this, 0.97f)
        }
        val done = {
            GoOnlineMode.markSeen(context, "party", id)
            closeLayer()
            Api.invoke("goOnline", JSONObject().put("action", "seen").put("id", id)) { _ -> load() }
            toast.show("$amountTxt added to My cash", bottomPx = Ui.dpi(88f))
        }
        collectBtn.setOnClickListener { done() }
        card.addView(collectBtn, LinearLayout.LayoutParams(-1, Ui.dpi(52f)).apply { topMargin = Ui.dpi(18f) })
        val nextWord = when (level) { "diamond" -> "New month started. Stay a Diamond Star! 💎"; "gold" -> "New month started. Go for Diamond! 💎"; else -> "New month started. Go for Gold! ⭐" }
        card.addView(T36.t(ctx, nextWord, 12.5f, SUB, 400, 1.3f).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(12f) })
        val w = min(Ui.dpi(350f), resources.displayMetrics.widthPixels - Ui.dpi(40f))
        l.addView(card, LayoutParams(w, -2, Gravity.CENTER))
        host.addView(l, LayoutParams(-1, -1))
        card.scaleX = 0.86f; card.scaleY = 0.86f; card.alpha = 0f
        card.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(380).setInterpolator(android.view.animation.OvershootInterpolator(1.4f)).start()
        layer = l; layerKind = "party"; this.collect = done
    }

    // ═════════════════ Withdraw ═════════════════
    private var sending = false
    private fun openWithdraw() {
        val d = data ?: run { load(); return }
        val m = d.optJSONObject("money") ?: JSONObject()
        val ctx = context
        val c = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        c.addView(T36.t(ctx, "Withdraw", 22f, INK, 900, 1.2f), LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(16f) })
        val balance = m.optDouble("balance", 0.0)
        c.addView(T36.t(ctx, "My cash: ${rs(balance)}", 14f, SUB, 700, 1.3f), LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(2f) })
        val verify = m.optString("verify")
        val upi = m.optString("upi")
        val payout = m.optJSONObject("payout") ?: JSONObject()
        val state = payout.optString("state")
        fun note(s: CharSequence, fg: Int = BODY, bg: Int = Ui.c("#F4F6FB"), border: Int = Ui.c("#E3E8F2")) = T36.t(ctx, s, 14f, fg, 400, 1.45f).apply {
            background = CssBox(bg, 14f, 1f, border); setPadding(Ui.dpi(14f), Ui.dpi(12f), Ui.dpi(14f), Ui.dpi(12f))
        }
        val lp = { t: Float -> LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(t) } }
        when {
            verify != "approved" -> {
                c.addView(note(if (verify == "pending") "Our team is checking your verification. You can withdraw once you are verified."
                    else if (verify == "rejected") "Your verification was not approved. Please verify again to unlock withdrawals."
                    else "Before your first withdrawal, verify once with a short live video and your UPI. Your earnings stay safe meanwhile."), lp(16f))
                if (verify != "pending") c.addView(bigButton(if (verify == "rejected") "Verify again" else "Verify now", Ui.c("#6C4BFF"), Color.WHITE, Color.argb(60, 108, 75, 255)) {
                    closeLayer(); go("/register/verification", null)
                }, LinearLayout.LayoutParams(-1, Ui.dpi(52f)).apply { topMargin = Ui.dpi(16f) })
            }
            upi.isEmpty() -> c.addView(note("Your payout UPI is being set up by our team. Please check back soon."), lp(16f))
            state == "pending" -> {
                val amt = payout.optDouble("amount", 0.0)
                c.addView(note("${rs(amt)} requested on ${Tf.dateTime(payout.optString("at"))}. Usually paid within 2 working days.", Ui.c("#92400E"), Ui.c("#FFF7E6"), Ui.c("#FDE3A7")), lp(16f))
                c.addView(breakdown(amt, m), lp(12f))
                c.addView(upiLine(upi), lp(12f))
            }
            else -> {
                if (state == "rejected") c.addView(note("Your last request was not paid${payout.optString("reason").let { if (it.isNotEmpty()) ": $it" else "." }}", Ui.c("#991B1B"), Ui.c("#FDECEC"), Ui.c("#F6C3C3")), lp(14f))
                c.addView(upiLine(upi), lp(14f))
                val most = Math.floor(balance).toLong()
                val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                val box = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    background = CssBox(Ui.c("#F8F7FF"), 14f, 1.5f, Ui.c("#DFD8FF")); setPadding(Ui.dpi(14f), 0, Ui.dpi(10f), 0)
                }
                box.addView(T36.t(ctx, "₹", 20f, INK, 900, 1.2f))
                val edit = EditText(ctx).apply {
                    inputType = InputType.TYPE_CLASS_NUMBER
                    setText(if (most >= WData.MIN_WITHDRAW) most.toString() else "")
                    hint = "Amount"
                    background = null
                    setPadding(Ui.dpi(6f), 0, 0, 0)
                    textSize = 20f
                    typeface = Ui.black
                    setTextColor(INK)
                    setHintTextColor(Ui.c("#9AA5BF"))
                    setSingleLine(true)
                }
                box.addView(edit, LinearLayout.LayoutParams(0, -1, 1f))
                row.addView(box, LinearLayout.LayoutParams(0, Ui.dpi(52f), 1f))
                row.addView(T36.t(ctx, "Max", 14f, Ui.c("#5B3BE8"), 900, 1.2f).apply {
                    gravity = Gravity.CENTER; background = CssBox(Color.WHITE, 14f, 1.5f, Ui.c("#DFD8FF")); setPadding(Ui.dpi(16f), 0, Ui.dpi(16f), 0)
                    setOnClickListener { edit.showLabel(R.string.label_amount_entry, most); edit.setSelection(edit.text.length) }
                }, LinearLayout.LayoutParams(-2, Ui.dpi(52f)).apply { leftMargin = Ui.dpi(8f) })
                c.addView(row, lp(14f))
                val bd = FrameLayout(ctx)
                c.addView(bd, lp(12f))
                val err = T36.t(ctx, "", 13.5f, Ui.c("#B42318"), 700, 1.35f).apply { visibility = View.GONE }
                fun fill() {
                    bd.removeAllViews()
                    val n = edit.text.toString().trim().toLongOrNull() ?: 0L
                    if (n > 0) bd.addView(breakdown(n.toDouble(), m), LayoutParams(-1, -2))
                    err.visibility = View.GONE
                }
                edit.addTextChangedListener(object : android.text.TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c2: Int) {}
                    override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c2: Int) {}
                    override fun afterTextChanged(s: android.text.Editable?) { fill() }
                })
                fill()
                c.addView(err, lp(10f))
                val off = most < WData.MIN_WITHDRAW
                val send = bigButton("Request withdrawal", Ui.c("#15803D"), Color.WHITE, Color.argb(70, 21, 128, 61)) {
                    if (sending) return@bigButton
                    val amt = edit.text.toString().trim().toLongOrNull() ?: 0L
                    val why = when {
                        amt < WData.MIN_WITHDRAW -> "Minimum withdrawal is ₹${WData.MIN_WITHDRAW}."
                        amt > most -> "You can withdraw up to ₹${wRupees(most)}."
                        else -> ""
                    }
                    if (why.isNotEmpty()) { err.text = why; err.visibility = View.VISIBLE; return@bigButton }
                    sending = true
                    hideKeyboard(edit)
                    Api.invoke("updateMyProfile", JSONObject().put("withdraw", JSONObject().put("amount", amt))) { r ->
                        sending = false
                        if (r.ok && r.data.optBoolean("ok")) {
                            closeLayer()
                            val net = WData.breakdown(amt.toDouble(), m.optString("payout_fy"), m.optDouble("payout_fy_share_paid", 0.0)).net
                            message("Withdrawal requested", "₹${wRupees(net)} will be sent to $upi. Usually within 2 working days.")
                            load()
                        } else {
                            err.text = Tf.err(r, "Could not send the request. Please try again.")
                            err.visibility = View.VISIBLE
                            if (r.status == 409 || r.status == 400) load()
                        }
                    }
                }.apply { alpha = if (off) 0.5f else 1f; isEnabled = !off }
                c.addView(send, LinearLayout.LayoutParams(-1, Ui.dpi(54f)).apply { topMargin = Ui.dpi(12f) })
                if (off) c.addView(T36.t(ctx, "You need at least ₹${WData.MIN_WITHDRAW} to withdraw.", 12.5f, SUB, 400, 1.35f).apply { gravity = Gravity.CENTER }, lp(8f))
            }
        }
        c.addView(T36.t(ctx, "${if (WData.APP_FEE_PCT > 0) "True Find keeps ${WData.APP_FEE_PCT}% of every withdrawal (GST included). " else "No charge on withdrawals. "}TDS is cut only as per government rules, when your payouts this year (April–March) go above ₹${wRupees(WData.TDS_YEAR_LIMIT.toLong())}.", 12f, Ui.c("#7A86A3"), 400, 1.4f), lp(14f))
        sheet("withdraw", c)
    }

    private fun upiLine(upi: String): TextView {
        val s = SpannableStringBuilder("Money goes only to your verified UPI: ")
        val a = s.length; s.append(upi)
        s.setSpan(StyleSpan(android.graphics.Typeface.BOLD), a, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        s.setSpan(ForegroundColorSpan(INK), a, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return T36.t(context, s, 13.5f, SUB, 400, 1.4f)
    }

    /** what she receives from [gross]: True Find's charge, TDS (the same maths the team pays with) */
    private fun breakdown(gross: Double, m: JSONObject): View {
        val ctx = context
        val b = WData.breakdown(gross, m.optString("payout_fy"), m.optDouble("payout_fy_share_paid", 0.0))
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = CssBox(Ui.c("#F8F7FF"), 16f, 1f, Ui.c("#E6E1FF"))
            setPadding(Ui.dpi(14f), Ui.dpi(12f), Ui.dpi(14f), Ui.dpi(12f))
        }
        val red = Ui.c("#B91C1C")
        fun row(label: String, value: String, color: Int? = null, strong: Boolean = false, first: Boolean = false) {
            val r = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            r.addView(T36.t(ctx, label, 13.5f, color ?: SUB, if (strong) 900 else 400, 1.3f), LinearLayout.LayoutParams(0, -2, 1f))
            r.addView(T36.t(ctx, value, 13.5f, color ?: INK, 900, 1.3f), LinearLayout.LayoutParams(-2, -2).apply { leftMargin = Ui.dpi(12f) })
            box.addView(r, LinearLayout.LayoutParams(-1, -2).apply { if (!first) topMargin = Ui.dpi(6f) })
        }
        row("Withdraw amount", "₹${wRupees(b.gross)}", first = true)
        if (WData.APP_FEE_PCT > 0) row("True Find charge (${WData.APP_FEE_PCT}%, GST included)", "− ₹${wRupees(b.fee)}", red)
        row("Govt. TDS (${if (b.tdsApplies) WData.TDS_PCT else 0}%)", "− ₹${wRupees(b.tds)}", red)
        box.addView(View(ctx).apply { setBackgroundColor(Ui.c("#E6E1FF")) }, LinearLayout.LayoutParams(-1, max(1, Ui.dpi(1f))).apply { topMargin = Ui.dpi(8f); bottomMargin = Ui.dpi(2f) })
        row("You receive", "₹${wRupees(b.net)}", Ui.c("#0B7F47"), strong = true)
        return box
    }

    // ═════════════════ test pictures (made-up data) ═════════════════
    /** preview: show the page as in the app; [open] = "withdraw" | "auto" | "" */
    fun startPreview(open: String) {
        setShown(true)
        if (open == "history") main.postDelayed({ openHistory("earnings") }, 2500)
        if (open == "history-tx") main.postDelayed({ openHistory("payouts") }, 2500)
        if (open == "withdraw") main.postDelayed({ openWithdraw() }, 2500)
        if (open == "battery") main.postDelayed({ batteryTip() }, 2500)
        if (open == "collect") main.postDelayed({ collect() }, 2500)
        if (open == "voice-ask") main.postDelayed({ toggle() }, 2500)
        if (open == "voice") main.postDelayed({ openVoiceCheck("voice") }, 2500)
        if (open == "voice-pass") main.postDelayed({ openVoiceCheck("voice-pass") }, 2500)
        if (open.startsWith("face")) main.postDelayed({ toggle() }, 2500)
        // (test picture: Go Online just pressed — the page green, the button waiting)
        if (open == "pressed") main.postDelayed({ switching = true; paintButton() }, 2500)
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

/** The top (design no. 3): a soft white glow from the top-right over a 160° run — midnight offline, neon green online */
class TopGlow(private val online: Boolean) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun draw(c: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        val w = b.width().toFloat(); val h = b.height().toFloat()
        val a = Math.toRadians(160.0); val dx = Math.sin(a).toFloat(); val dy = -Math.cos(a).toFloat()
        val len = (Math.abs(w * dx) + Math.abs(h * dy)) / 2f
        val cx = b.exactCenterX(); val cy = b.exactCenterY()
        p.shader = LinearGradient(cx - dx * len, cy - dy * len, cx + dx * len, cy + dy * len,
            if (online) intArrayOf(Ui.c("#3DD39B"), Ui.c("#34C38F")) else intArrayOf(Ui.c("#433B60"), Ui.c("#3B3355")),
            floatArrayOf(0f, 0.7f), Shader.TileMode.CLAMP)
        c.drawRect(b, p)
        p.shader = RadialGradient(b.right.toFloat(), b.top.toFloat(), max(w * 0.7f, 1f),
            intArrayOf(Color.argb(36, 255, 255, 255), Color.argb(0, 255, 255, 255)), floatArrayOf(0f, 0.6f), Shader.TileMode.CLAMP)
        c.drawRect(b, p)
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.OPAQUE
}

/** My cash's card — deep purple since no. 3 "Midnight & Neon" (was G01 "Midnight Navy"): the 135° navy run, two soft circles and a soft wave (design 354 × 176) */
class CashCardArt : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val clip = Path()
    private val wave = Path()
    private val r = RectF()
    override fun draw(c: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        r.set(b)
        val rad = Ui.dp(22f)
        clip.reset(); clip.addRoundRect(r, rad, rad, Path.Direction.CW)
        c.withSavedCanvas {
            c.clipPath(clip)
            // CSS 135deg: the colour line runs through the middle towards the bottom-right, (w + h) × 0.7071 long
            val w = r.width(); val h = r.height()
            // design no. 3: linear-gradient(160deg, #6d28d9, #3b0f8c)
            val cx = r.centerX(); val cy = r.centerY()
            val a = Math.toRadians(160.0); val dx = Math.sin(a).toFloat(); val dy = -Math.cos(a).toFloat()
            val len = (Math.abs(w * dx) + Math.abs(h * dy)) / 2f
            p.shader = LinearGradient(cx - dx * len, cy - dy * len, cx + dx * len, cy + dy * len,
                Ui.c("#6D28D9"), Ui.c("#3B0F8C"), Shader.TileMode.CLAMP)
            c.drawRect(r, p)
            p.shader = null
            val sx = w / 354f; val sy = h / 176f
            p.color = Color.WHITE
            p.alpha = (255 * 0.07f).toInt(); c.drawCircle(r.left + 320f * sx, r.top - 10f * sy, 90f * sx, p)
            p.alpha = (255 * 0.0595f).toInt(); c.drawCircle(r.left + 300f * sx, r.top + 190f * sy, 70f * sx, p)
            wave.reset(); wave.moveTo(r.left, r.top + 120f * sy); wave.quadTo(r.left + 120f * sx, r.top + 90f * sy, r.left + 354f * sx, r.top + 140f * sy)
            line.color = Color.WHITE; line.alpha = (255 * 0.077f).toInt(); line.strokeWidth = 22f * sx
            c.drawPath(wave, line)
        }
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/**
 * Start · Silver · Gold · Diamond, equally spaced, with a gold run up to her count (between two stops in step with
 * the Reconnects between them) and a gold ring where she is (the design's ladder, 58 tall).
 */
@SuppressLint("ViewConstructor")
class BonusLadder(ctx: Context, private val count: Int, private val stops: IntArray) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val name = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Ui.black; textAlign = Paint.Align.CENTER; textSize = Ui.dp(11.5f / T36.SCALE) }
    private val num = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Ui.regular; textAlign = Paint.Align.CENTER; textSize = Ui.dp(10.5f / T36.SCALE); color = GoOnlineScreen.SUB }
    private val r = RectF()
    private val kinds = arrayOf("start", "silver", "gold", "diamond")
    private val names = arrayOf("Start", "Silver", "Gold", "Diamond")

    /** 0..1 along the line */
    private fun frac(): Float {
        if (count <= 0) return 0f
        for (i in 1 until stops.size) {
            if (count <= stops[i]) {
                val a = stops[i - 1]; val b = stops[i]
                val inSeg = if (b > a) (count - a).toFloat() / (b - a) else 1f
                return ((i - 1) + inSeg) / (stops.size - 1)
            }
        }
        return 1f
    }

    private val pGradient = app.truefind.android.GradientBrush(LinearGradient(0f, 0f, 1f, 0f, Ui.c("#FFD54F"), Ui.c("#F5B400"), Shader.TileMode.CLAMP))
    override fun onDraw(c: Canvas) {
        val pad = Ui.dp(12f)
        val w = width - 2 * pad
        val ty = Ui.dp(10f)
        r.set(pad, ty, pad + w, ty + Ui.dp(4f))
        p.shader = null; p.color = Ui.c("#F1E9CF")
        c.drawRoundRect(r, Ui.dp(2f), Ui.dp(2f), p)
        val f = frac()
        if (f > 0f) {
            r.set(pad, ty, pad + w * f, ty + Ui.dp(4f))
            p.shader = pGradient.line(r.left, 0f, max(r.right, r.left + 1f), 0f)
            c.drawRoundRect(r, Ui.dp(2f), Ui.dp(2f), p)
            p.shader = null
        }
        val ms = Ui.dp(24f)
        for (i in 0 until 4) {
            val x = pad + w * i / 3f
            val reached = i == 0 || count >= stops[i]
            // the medals at the two ends sit inside the view (the names are centred under them)
            GoOnlineScreen.medal(kinds[i]).draw(c, x - ms / 2f, 0f, ms, ms, alpha = if (reached) 1f else 0.45f)
            name.color = if (reached) GoOnlineScreen.INK else GoOnlineScreen.SUB
            val fm = name.fontMetrics
            val nameTop = ms + Ui.dp(3f)
            val nx = x.coerceIn(name.measureText(names[i]) / 2f, width - name.measureText(names[i]) / 2f)
            c.drawText(names[i], nx, nameTop - fm.ascent, name)
            val fm2 = num.fontMetrics
            c.drawText(stops[i].toString(), nx, nameTop + (fm.descent - fm.ascent) + Ui.dp(3f) - fm2.ascent, num)
        }
        if (f > 0f) {
            val x = pad + w * f; val cy = Ui.dp(12f)
            p.color = Color.argb(51, 245, 180, 0); c.drawCircle(x, cy, Ui.dp(11f), p)
            p.color = Color.WHITE; c.drawCircle(x, cy, Ui.dp(7f), p)
            p.style = Paint.Style.STROKE; p.strokeWidth = Ui.dp(3f); p.color = Ui.c("#F5B400")
            c.drawCircle(x, cy, Ui.dp(5.5f), p)
            p.style = Paint.Style.FILL
        }
    }
}

/** the little yellow phone holding cash (the design's mascot): bobs up and down, waves its arm */
class GoMascot(ctx: Context) : LoopView(ctx, 7200L) {
    private val body = Svg.of("""<svg viewBox="0 0 130 140"><ellipse cx="62" cy="132" rx="30" ry="4.5" fill="#000000" opacity="0.18"/><rect x="32" y="16" width="62" height="108" rx="17" fill="#FFD23F" stroke="#18213D" stroke-width="2.2"/><rect x="40" y="26" width="46" height="66" rx="11" fill="#FFFFFF" stroke="#18213D" stroke-width="1.8"/><circle cx="55" cy="50" r="4.2" fill="#18213D"/><circle cx="71" cy="50" r="4.2" fill="#18213D"/><circle cx="56.4" cy="48.6" r="1.3" fill="#FFFFFF"/><circle cx="72.4" cy="48.6" r="1.3" fill="#FFFFFF"/><circle cx="48" cy="61" r="4" fill="#FF9AB8" opacity="0.85"/><circle cx="78" cy="61" r="4" fill="#FF9AB8" opacity="0.85"/><path d="M53 60 q10 13 20 0 z" fill="#18213D"/><rect x="57" y="106" width="12" height="4" rx="2" fill="#18213D"/><path d="M93 78 L108 64" fill="none" stroke="#18213D" stroke-width="2.6" stroke-linecap="round"/><g transform="rotate(-18 112 52)"><rect x="96" y="40" width="32" height="20" rx="3" fill="#4ADE80" stroke="#18213D" stroke-width="2"/><circle cx="112" cy="50" r="6" fill="#DCFCE7" stroke="#18213D" stroke-width="1.4"/></g></svg>""")
    private val arm = Svg.of("""<svg viewBox="0 0 130 140"><path d="M34 76 L16 58" fill="none" stroke="#18213D" stroke-width="2.6" stroke-linecap="round"/><circle cx="14" cy="55" r="6.5" fill="#FFD23F" stroke="#18213D" stroke-width="2"/></svg>""")
    private val rupee = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Ui.black; textAlign = Paint.Align.CENTER; color = Ui.c("#18213D") }

    private fun ease(x: Float): Float = (1f - kotlin.math.cos(x * 2f * PI.toFloat())) / 2f   // 0 → 1 → 0, eased

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val bob = -Ui.dp(5f) * ease((t * 3f) % 1f)           // 2.4 s
        val wave = (-7f + 14f * ease((t * 4f) % 1f))         // 1.8 s, −7° … 7°
        val s = min(w / 130f, h / 140f)
        val ox = (w - 130f * s) / 2f; val oy = (h - 140f * s) / 2f
        c.withSavedCanvas {
            c.translate(0f, bob)
            body.draw(c, 0f, 0f, w, h)
            // ₹ on the note (the note is turned −18° around 112, 52)
            c.withSave {
            c.translate(ox + 112f * s, oy + 52f * s)
            c.rotate(-18f)
            rupee.textSize = 9f * s
            c.drawText("₹", 0f, 1.5f * s, rupee)
            }
            c.withSave {
            c.rotate(wave, ox + 34f * s, oy + 76f * s)
            arm.draw(c, 0f, 0f, w, h)
            }
        }
    }
}

/** the celebration's top: a warm glow, confetti, ₹ coins floating and the big medal of her star */
@SuppressLint("ViewConstructor")
class PartyArt(ctx: Context, level: String) : LoopView(ctx, 7800L) {
    private val medal = GoOnlineScreen.medal(level.ifEmpty { "gold" })
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val coin = Paint(Paint.ANTI_ALIAS_FLAG)
    private val coinEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Ui.c("#C98A00") }
    private val coinTxt = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Ui.black; textAlign = Paint.Align.CENTER; color = Ui.c("#8A5F00") }
    private val confetti: List<FloatArray>   // x, y, w(0 = dot), rot, colour index (design 350 × 150)
    private val colors = intArrayOf(Ui.c("#FFC83D"), Ui.c("#4ADE80"), Ui.c("#FF9AB8"), Ui.c("#7DD3FC"), Ui.c("#A78BFA"))
    private val coins = arrayOf(floatArrayOf(40f, 96f, 0f), floatArrayOf(286f, 70f, 0.5f), floatArrayOf(84f, 30f, 1f), floatArrayOf(250f, 112f, 0.3f))
    private val clip = Path()

    init {
        val rnd = java.util.Random(11L)
        confetti = (0 until 40).map { floatArrayOf(10f + rnd.nextInt(331), 4f + rnd.nextInt(135), if (rnd.nextFloat() < 0.55f) 8f else 0f, rnd.nextInt(181).toFloat(), rnd.nextInt(colors.size).toFloat()) }
    }

    private val drawBounds = android.graphics.RectF()
    private val pRadial = app.truefind.android.GradientBrush(RadialGradient(0f, 0f, 1f, intArrayOf(Ui.c("#FFF4C2"), Color.WHITE), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP))
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val s = w / 350f
        // the card's round top corners (28)
        clip.reset(); val rr = Ui.dp(28f)
        clip.addRoundRect(drawBounds.also { bounds -> bounds.set(0f, 0f, w, h) }, floatArrayOf(rr, rr, rr, rr, 0f, 0f, 0f, 0f), Path.Direction.CW)
        c.withSavedCanvas { c.clipPath(clip)
            p.shader = pRadial.circle(w / 2f, h * 0.7f, max(w, h) * 0.7f)
            c.drawRect(0f, 0f, w, h, p)
            p.shader = null
            // coins: up 8 and back, turning −10° … 10° (2.6 s, each its own start)
            for (k in coins) {
                val ph = (((t * 3f) - k[2] / 2.6f) % 1f + 1f) % 1f
                val e = (1f - kotlin.math.cos(ph * 2f * PI.toFloat())) / 2f
                val cx = (k[0] + 13f) * s; val cy = (k[1] + 13f) * s - Ui.dp(8f) * e
                c.withSave { c.rotate(-10f + 20f * e, cx, cy)
                val rr = 10f / 24f * 26f * s
                coin.color = Ui.c("#FFC83D"); c.drawCircle(cx, cy, rr, coin)
                coinEdge.strokeWidth = 1.4f / 24f * 26f * s; c.drawCircle(cx, cy, rr, coinEdge)
                coinTxt.textSize = 10f / 24f * 26f * s
                c.drawText("₹", cx, cy + 4f / 24f * 26f * s, coinTxt)
                }
            }
            // the big medal in a white ring
            val ms = 104f * s
            val mx = w / 2f - ms / 2f; val my = 26f * s
            p.color = Color.WHITE; c.drawCircle(w / 2f, my + ms / 2f, ms / 2f + 2f * s, p)
            medal.draw(c, mx, my, ms, ms)
            // confetti over it (0.85)
            for (f in confetti) {
                p.color = colors[f[4].toInt()]; p.alpha = (255 * 0.85f).toInt()
                val x = f[0] * s; val y = f[1] * s
                if (f[2] > 0f) {
                    c.withSave { c.rotate(f[3], x, y)
                    c.drawRoundRect(x, y, x + 8f * s, y + 4f * s, 1.5f * s, 1.5f * s, p)
                    }
                } else c.drawCircle(x, y, 3f * s, p)
            }
            p.alpha = 255
        }
    }
}

/** test pictures: the Go Online page's made-up answers (Demo mode) — [scene]: on · off · new · party · auto · gold · empty */
/** design B's page (owner, 6 Dec 2026): light lavender-white with a soft mint glow top-left and a lavender one top-right */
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
    private val greenTop = Ui.c("#9BE5BF"); private val greenBottom = Ui.c("#D3F5E3")
    override fun draw(c: Canvas) {
        val b = bounds; val w = b.width().toFloat(); val h = b.height().toFloat()
        if (w <= 0f || h <= 0f) return
        // only inside its own box: drawColor would fill the whole canvas — and this page is kept ready just off the
        // screen, so that colour covered Home and the bottom bar on the phone (white screen, 6 Dec 2026)
        val ox = b.left.toFloat(); val oy = b.top.toFloat()
        c.withSave { c.clipRect(b); c.translate(ox, oy)
        p.shader = null; p.color = GoOnlineScreen.B_PAGE
        c.drawRect(0f, 0f, w, h, p)
        val r1 = w * 1.0f
        p.shader = RadialGradient(0f, 0f, r1, intArrayOf(Ui.c("#E2F8EC"), Color.argb(0, 226, 248, 236)), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, minOf(h, r1), p)
        val cx = w; val cy = h * 0.06f
        p.shader = RadialGradient(cx, cy, r1, intArrayOf(Ui.c("#ECE4FF"), Color.argb(0, 236, 228, 255)), null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, minOf(h, cy + r1), p)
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

/** design B's My Hearts card: a deep purple → violet diagonal with two soft circles, round 26 (and its outline for the shadow) */
class WalletCardArt : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private val clip = Path()
    override fun draw(c: Canvas) {
        val b = bounds; if (b.isEmpty) return
        val rad = Ui.dp(26f)
        r.set(b)
        clip.reset(); clip.addRoundRect(r, rad, rad, Path.Direction.CW)
        c.withSavedCanvas { c.clipPath(clip)
            p.color = Color.BLACK   // full alpha: the circles below leave a faint colour behind for the next draw
            p.shader = LinearGradient(r.left, r.top, r.right, r.bottom, intArrayOf(Ui.c("#3B1FB0"), Ui.c("#5C3BE6"), Ui.c("#8E5CFF")), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(r, p)
            p.shader = null
            // (no soft circles on it — owner, 6 Dec 2026)
        }
    }
    override fun getOutline(outline: android.graphics.Outline) { outline.setRoundRect(bounds, Ui.dp(26f)) }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** design B's Go Online bar: green left → right, round 22, a soft green glow under it and a light line on top */
class GoBtnArt : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    override fun draw(c: Canvas) {
        val b = bounds; if (b.isEmpty) return
        val rad = Ui.dp(22f)
        r.set(b)
        glow.color = Color.argb(70, 18, 163, 107)
        glow.maskFilter = android.graphics.BlurMaskFilter(Ui.dp(14f), android.graphics.BlurMaskFilter.Blur.NORMAL)
        c.drawRoundRect(RectF(r.left + Ui.dp(10f), r.top + Ui.dp(14f), r.right - Ui.dp(10f), r.bottom + Ui.dp(10f)), rad, rad, glow)
        p.color = Color.BLACK
        p.shader = LinearGradient(r.left, 0f, r.right, 0f, Ui.c("#0E9A62"), Ui.c("#1BC585"), Shader.TileMode.CLAMP)
        c.drawRoundRect(r, rad, rad, p)
        p.shader = null
        p.color = Color.argb(46, 255, 255, 255)
        c.drawRoundRect(RectF(r.left + rad * 0.6f, r.top + Ui.dp(1f), r.right - rad * 0.6f, r.top + Ui.dp(3f)), Ui.dp(1f), Ui.dp(1f), p)
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** the Reconnect bar: light lavender track, green fill (a little dot even at 0) */
class GoBar(ctx: Context, private val frac: Float) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private val pGradient = app.truefind.android.GradientBrush(LinearGradient(0f, 0f, 1f, 0f, Ui.c("#16B97A"), Ui.c("#5DE0A6"), Shader.TileMode.CLAMP))
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); if (w <= 0f) return
        p.shader = null; p.color = Ui.c("#EEEAFB")
        r.set(0f, 0f, w, h); c.drawRoundRect(r, h / 2f, h / 2f, p)
        val fw = maxOf(h * 2.4f, w * frac)
        r.set(0f, 0f, fw, h)
        p.color = Color.BLACK
        p.shader = pGradient.line(0f, 0f, fw, 0f)
        c.drawRoundRect(r, h / 2f, h / 2f, p)
        p.shader = null
    }
}

object GoOnlineDemo {
    var scene = "on"
    /** test pictures: a girl who is not a Creator yet (Voice Check needed) */
    var voiceScene = false
    /** test pictures: a Creator by voice whose face check is "ask" (none) · "pending" · "rejected" (15 Dec 2026) */
    var faceScene = ""
    var demoCollected = false
    private fun iso(minAgo: Long) = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
        .format(java.util.Date(System.currentTimeMillis() - minAgo * 60_000L))
    fun function(name: String, payload: JSONObject): Api.Result? {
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
            .put("to_collect", due).put("voice_rate", 2).put("video_rate", 7)
            .put("gems", due).put("gems_worth", due).put("gem_rupees", 1).put("gem_voice", 2).put("gem_video", 7)
            .put("hearts", Math.round(due)).put("hearts_worth", due).put("heart_voice", 2).put("heart_video", 7)
            .put("earned_total", 3725).put("withdrawn", 1500).put("in_process", 0).put("today", 136).put("week", 1240).put("month", if (count == 0) 0 else month)
            .put("verify", when (faceScene) { "" -> "approved"; "ask" -> "none"; else -> faceScene }).put("upi", if (faceScene.isEmpty()) "priya@okaxis" else "").put("upi_name", "Priya Sharma").put("can_withdraw", true)
            .put("payout", JSONObject().put("state", "none").put("amount", 0).put("at", "").put("reason", "")).put("payout_fy", "2026-27").put("payout_fy_share_paid", 1005)
        val d = JSONObject().put("female", true).put("online", on).put("creator", !voiceScene).put("can_earn", !voiceScene && faceScene.isEmpty()).put("since", if (on) iso(25) else "").put("missed_in_row", 0).put("missed_limit", 2)
            .put("offline_reason", if (scene == "auto") "missed_calls" else if (scene == "short") "short_calls" else if (!on) "self" else "").put("offline_at", if (on) "" else iso(3)).put("went_online_at", iso(if (scene == "auto" || scene == "short") 73 else 25))
            .put("me", JSONObject().put("profile_id", "demo-myprofile").put("name", "Priya Sharma").put("first_name", "Priya").put("photo", "").put("photo_thumb", "").put("gender", "female"))
            .put("money", money).put("bonus", bonus).put("now", iso(0))
        return Api.Result(200, d, null)
    }

    /** made-up History lines (test pictures): calls, Reconnect Bonus, gifts, Super Chat, a game, a Collect — over three days */
    private fun earnings(before: String): JSONObject {
        fun line(id: String, minAgo: Long, kind: String, title: String, sub: String, amount: Double, to: String) =
            JSONObject().put("id", id).put("at", iso(minAgo)).put("kind", kind).put("title", title).put("sub", sub).put("amount", amount).put("gems", amount).put("to", to)
        val all = listOf(
            line("e1", 12, "call", "Voice call with Rahul", "6 min", 12.0, "card"),
            line("e2", 31, "reconnect", "Reconnect Bonus", "Rahul reconnected with you", 2.0, "card"),
            line("e3", 48, "call", "Video call with Aman", "3.5 min", 24.0, "card"),
            line("e4", 95, "gift", "Live Room", "Gifts and Super Chat · Masti Night", 12.4, "card"),
            line("e4b", 120, "gift", "Chat gift", "From a chat", 0.4, "card"),
            line("e5", 140, "collect", "Moved to your cash", "From your earnings card", 86.0, "moved"),
            line("e6", 1500, "call", "Voice call with Sahil", "12 min", 24.0, "card"),
            line("e7", 1530, "reconnect", "Reconnect Bonus", "Sahil reconnected with you", 2.0, "card"),
            line("e8", 1610, "call", "Voice call with Deepak", "1.5 min", 3.0, "card"),
            line("e9", 1700, "game", "Game", "Heart Chase Boxes: your share", 4.0, "card"),
            line("e10", 3000, "call", "Video call with Karan", "8 min", 56.0, "card"),
            line("e11", 3050, "reconnect", "Reconnect Bonus", "Karan reconnected with you", 2.0, "card"),
        )
        val arr = JSONArray(); all.forEach { arr.put(it) }
        val r = JSONObject().put("kind", "earnings").put("items", if (before.isEmpty()) arr else JSONArray()).put("more", false).put("next", "")
        if (before.isEmpty()) r.put("totals", JSONObject().put("today", 52.8).put("week", 141.2).put("month", 425.2).put("to_collect", if (demoCollected) 0.0 else 163.4).put("gems", if (demoCollected) 0.0 else 163.4))
        return r
    }

    /** made-up withdrawals (test pictures): one in process, one paid, one not paid */
    private fun payouts(): JSONObject {
        val arr = JSONArray()
            .put(JSONObject().put("id", "p1").put("at", iso(60)).put("status", "pending").put("amount", 500).put("net", 0).put("tds", 0).put("fee", 0).put("upi", "priya@okaxis").put("utr", "").put("reason", "").put("decided_at", ""))
            .put(JSONObject().put("id", "p2").put("at", iso(4 * 1440)).put("status", "paid").put("amount", 1000).put("net", 1000).put("tds", 0).put("fee", 0).put("upi", "priya@okaxis").put("utr", "433912775120").put("reason", "").put("decided_at", iso(3 * 1440)))
            .put(JSONObject().put("id", "p3").put("at", iso(9 * 1440)).put("status", "rejected").put("amount", 300).put("net", 300).put("tds", 0).put("fee", 0).put("upi", "priya@okaxis").put("utr", "").put("reason", "UPI name did not match your profile name").put("decided_at", iso(8 * 1440)))
            .put(JSONObject().put("id", "p4").put("at", iso(15 * 1440)).put("status", "paid").put("amount", 500).put("net", 500).put("tds", 0).put("fee", 0).put("upi", "priya@okaxis").put("utr", "431277650981").put("reason", "").put("decided_at", iso(14 * 1440)))
        return JSONObject().put("kind", "payouts").put("items", arr).put("totals", JSONObject().put("withdrawn", 1500).put("received", 1500).put("in_process", 500).put("balance", 2225))
    }
}
