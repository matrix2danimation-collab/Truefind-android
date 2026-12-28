package app.truefind.android

import androidx.core.view.isVisible

import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import org.json.JSONObject

/**
 * The native Home, Profile (with Settings and every screen inside it), Edit your
 * profile, Verification, Recent, Expert Talk, My Dashboard, Reconnect Earning
 * and the bottom bar.
 *
 * A screen shows whenever its address is open (the app's own Router keeps the address):
 *   /, /home            → Home              /profile[?…]          → Profile
 *   /profile/edit       → Edit your profile  /register/verification → Verification
 *   /chats              → Recent (RecentScreen)
 *   /, /home, /explore, /chats → the bottom bar
 *   /open-chat          → Open Chat (one chat for everyone)
 *   /expert-talk        → Expert Talk (member side or the expert's panel)
 *   /dashboard          → My Dashboard        /secret-earnings      → Reconnect Earning
 * Before, these followed the address of the web page hidden underneath; now MainActivity tells
 * them the address ([setRoute]) and their taps go back to it ([Host]).
 */
class NativePages(private val act: ComponentActivity, private val root: FrameLayout, private val onChange: () -> Unit) {

    /** moving around and signing out (MainActivity) */
    interface Host {
        /** navigate(path, { state, replace }) */
        fun go(path: String, state: JSONObject?, replace: Boolean)
        /** navigate(-n); false when there is no page behind */
        fun back(n: Int): Boolean
        val canGoBack: Boolean
        /** log out: [presence] says "offline" to Explore first */
        fun logout(presence: Boolean)
    }

    companion object {
        val NAV_ON = setOf("/", "/home", "/explore", "/chats")
        /** the bar's own pages that show the bar too (owner, 3 Dec 2026: all five bar pages keep the bar, like Home · Go Online ·
         *  Reconnect) — the Live Room page (not a room) and Expert Talk (an expert's own panel too since 7 Dec 2026: she
         *  uses the whole app) */
        val NAV_ALSO = setOf("/live", "/open-chat", "/expert-talk")
    }
    /** this account is an Expert Talk expert (MainActivity sets it): Expert Talk shows her panel; she uses the whole app */
    var expertAccount = false

    private val main = Handler(Looper.getMainLooper())
    lateinit var host: Host

    // ── where the app is ──
    var path = "/"; private set
    var search = ""; private set
    var usr: JSONObject? = null; private set
    var idx = -1; private set
    var preview = ""                 // test mode (emulator screenshots): which screen
    private var appVisible = true

    // ── the native screens ──
    val layer = TfLayer(root)
    val toast = TfToast(root)
    /** test builds: how long making each page takes at the app's start (TFDBG "boot page …", 1 Dec 2026) */
    private inline fun <T> made(name: String, make: () -> T): T {
        val t = android.os.SystemClock.uptimeMillis()
        val v = make()
        if (BuildConfig.SELF_UPDATE) android.util.Log.i("TFDBG", "boot page $name ${android.os.SystemClock.uptimeMillis() - t} ms")
        return v
    }
    val nav = made("nav") { NavBar(act) { key, p -> tab(key, p) } }
    val home = made("home") { HomeScreen(act, this) }
    val profile = made("profile") { ProfileScreen(act, this) }
    /** Edit your profile: made on its first visit (1 Dec 2026: making it at every start cost 56–108 ms on the test
     *  phone, and most members open it rarely), then put where it always was, right after Profile */
    private var builderMade: BuilderScreen? = null
    val builder: BuilderScreen
        get() = builderMade ?: made("builder") { BuilderScreen(act, this) }.also { b ->
            builderMade = b
            b.visibility = View.GONE
            val at = root.indexOfChild(profile).let { if (it >= 0) it + 1 else -1 }
            root.addView(b, at, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
    val verify = made("verify") { VerifyScreen(act, this) }
    val expert = made("expert") { ExpertTalkScreen(act, this) }
    /** Open Chat (owner, 22 Dec 2026): the bar's fourth page, in Expert Talk's place */
    val openChat = made("open chat") { OpenChatScreen(act, this) }
    val dash = made("dash") { DashboardScreen(act, this) }
    val earn = made("earn") { SecretEarningsScreen(act, this) }
    val recent = made("recent") { RecentScreen(act, this) }
    /** the native calls */
    var calls: CallManager? = null
    private val callPill = CallPill(act) { calls?.returnToCall() }
    private val screens: List<View> get() = listOfNotNull(home, profile, builderMade, verify, expert, openChat, dash, earn, recent)
    /** the full pages this part shows (for the move between pages) */
    val pageViews: List<View> get() = screens
    /** the new member's scratch card while it is open */
    var gift: GiftSheet? = null
    fun rootView(): FrameLayout = root
    /** the activity (the camera needs it) */
    val activity: ComponentActivity get() = act
    /** signed in at the last update */
    var signedIn = false; private set
    /** camera + microphone for the live selfie videos (MainActivity asks the phone) */
    var askCamera: ((Boolean) -> Unit) -> Unit = { it(false) }

    init {
        for (s in screens) { s.visibility = View.GONE; root.addView(s, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)) }
        nav.visibility = View.GONE
        nav.elevation = Ui.dp(16f); nav.outlineProvider = null
        root.addView(nav, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.BOTTOM))
        callPill.visibility = View.GONE
        callPill.elevation = Ui.dp(18f)
        root.addView(callPill, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.BOTTOM or android.view.Gravity.CENTER_HORIZONTAL))
        layer.onChange = { onChange() }
        toast.overSheet = { layer.sheetOpen }
        // the keyboard came or went on Open Chat: its page takes the whole room above it (no bar in between)
        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> if (openShown) root.post { fitOpenChat() } }
    }

    /** MainActivity: the address now (path, ?query), what was handed along with it, and its place in the history. */
    fun setRoute(path: String, search: String, state: JSONObject?, idx: Int) {
        this.path = path.ifEmpty { "/" }
        this.search = search
        this.usr = state
        this.idx = idx
    }

    /** Settings → Check for update (MainActivity asks GitHub) */
    var checkUpdate: () -> Unit = {}
    /** Settings → Page speed report (test builds) */
    var speedReport: () -> Unit = {}
    /** test builds: Settings → Speed check (Home scrolls by itself, part by part — SpeedCheck) */
    var speedCheck: () -> Unit = {}
    /** test builds: the whole app, page after page, opened and scrolled by itself (AppWalk) */
    var appCheck: () -> Unit = {}
    /** test builds: Settings → "Page move speed" (how long page moves take, to try on the phone) */
    var moveSpeed: () -> Unit = {}
    private var profilePrefetched = false

    // ═════════════════ which screen shows ═════════════════
    private fun p(): String = path.trimEnd('/').ifEmpty { "/" }
    val onHome: Boolean get() = p() == "/" || p() == "/home"
    val onProfile: Boolean get() = p() == "/profile"
    val onBuilder: Boolean get() = p() == "/profile/edit"
    val onVerify: Boolean get() = p() == "/register/verification"
    val onExpert: Boolean get() = p() == "/expert-talk"
    val onOpenChat: Boolean get() = p() == "/open-chat"
    val onDash: Boolean get() = p() == "/dashboard"
    val onEarn: Boolean get() = p() == "/secret-earnings"
    val onRecent: Boolean get() = p() == "/chats"

    /** the bottom bar is on screen */
    var navShown = false; private set

    /**
     * Called by MainActivity whenever the page or the login changes ([signedIn]: signed in and inside the app).
     * Returns the bottom of the page area for the native Explore (px, or -1 = leave as it is).
     */
    /** the page now opening was opened afresh (a tap), not gone back to (MainActivity sets it before [update]) */
    var freshOpen = true
    fun update(signedIn: Boolean): Int {
        if (preview.isNotEmpty()) return -1
        this.signedIn = signedIn
        val live = signedIn
        val showNav = live && (NAV_ON.contains(p()) || (NAV_ALSO.contains(p()) && !(p() == "/live" && search.contains("m="))))
        val showHome = live && onHome
        val showProfile = live && onProfile
        val showBuilder = live && onBuilder
        val showVerify = live && onVerify
        val showExpert = live && onExpert
        val showOpen = live && onOpenChat
        val showDash = live && onDash
        val showEarn = live && onEarn
        val showRecent = live && onRecent
        navShown = showNav
        nav.visibility = if (showNav) View.VISIBLE else View.GONE
        nav.current = when (p()) { "/", "/home" -> "home"; "/explore" -> "explore"; "/live" -> "live"; "/open-chat" -> "open"; "/chats" -> "recent"; else -> "" }
        // Explore: its white Voice / Video / Random panel and the bar are one piece (no line, no shadow between them)
        nav.seamless = false   // (a girl's Explore, Go Online: the bar stands alone)
        val innerH = root.height - root.paddingTop - root.paddingBottom
        val pageH = if (showNav && innerH > 0) innerH - nav.barPx else ViewGroup.LayoutParams.MATCH_PARENT
        sizeTo(home, pageH)
        sizeTo(expert, pageH)   // Expert Talk ends where the bar starts (owner, 3 Dec 2026)
        openShown = showOpen
        if (showOpen) fitOpenChat() else sizeTo(openChat, pageH)
        home.setShown(showHome)
        // Profile gets its data ready while Home shows, so opening it is instant (like FRND)
        if (showHome && !profilePrefetched) { profilePrefetched = true; main.postDelayed({ profile.prefetch() }, 1500) }
        if (!live) profilePrefetched = false
        profile.setShown(showProfile, search, usr, fresh = freshOpen)
        if (showBuilder || builderMade != null) builder.setShown(showBuilder)
        verify.setShown(showVerify)
        expert.setShown(showExpert)
        openChat.setShown(showOpen)
        dash.setShown(showDash)
        earn.setShown(showEarn, search)
        recent.setShown(showRecent)
        // the Recent list is loaded once in the background after sign-in (the first visit shows it at once)
        if (live) recent.warm()
        if (!(showHome || showProfile || showBuilder || showVerify || showExpert || showOpen || showDash || showEarn || showRecent)) layer.closeAll()
        // "Call in progress · Return": on every page but games, rooms and calls
        val cm = calls
        val pillOn = live && cm != null && cm.enabled && cm.pillVisible(path + search)
        callPill.visibility = if (pillOn) View.VISIBLE else View.GONE
        if (pillOn) (callPill.layoutParams as FrameLayout.LayoutParams).let { lp ->
            // above the bottom bar; on Profile 24 dp from the bottom (as before); on the Wallet above its Pay bar (a call put
            // aside while coins are added); on other pages where the web's pill sat (84 px)
            val onWallet = p() == "/wallet"
            val b = if (showNav) nav.barPx + Ui.dpi(12f)
                else if (onWallet) Ui.dpi(WData.payLiftDp((if (root.width > 0) root.width else act.resources.displayMetrics.widthPixels) / Ui.density) + WData.PAY_SHADOW_ROOM + 72f + 14f)
                else if (showHome || showProfile || showBuilder || showVerify) Ui.dpi(24f) else Ui.dpi(84f)
            if (lp.bottomMargin != b) { lp.bottomMargin = b; callPill.layoutParams = lp }
        }
        return if (showNav && innerH > 0) innerH - nav.barPx else -1
    }

    private var openShown = false
    /** Open Chat ends where the bar starts; while the keyboard is up the bar is away and the page ends at the keyboard */
    private fun fitOpenChat() {
        if (!openShown) return
        val innerH = root.height - root.paddingTop - root.paddingBottom
        if (innerH <= 0) return
        val typing = root.paddingBottom > Ui.dpi(140f)
        val v = if (typing) View.GONE else View.VISIBLE
        if (nav.visibility != v) nav.visibility = v
        sizeTo(openChat, if (typing) innerH else innerH - nav.barPx)
    }
    private fun sizeTo(v: View, h: Int) {
        val lp = v.layoutParams as FrameLayout.LayoutParams
        if (lp.height != h) { lp.height = h; v.layoutParams = lp }
    }

    // ═════════════════ moving around ═════════════════
    /** Home read the True Find wallet (MainActivity hands it to the Wallet page, which asks for the same) */
    var onWallet: (JSONObject) -> Unit = {}
    /** navigate(path, { state, replace }) */
    fun go(path: String, state: JSONObject? = null, replace: Boolean = false) {
        if (preview.isNotEmpty()) { toast.show("→ $path"); return }
        host.go(path, state, replace)
    }
    /** navigate(-1), or Home when there is nothing before (the ‹ button of Profile) */
    fun historyBack() {
        if (preview.isNotEmpty()) { act.finish(); return }
        if (!host.back(1)) host.go("/", null, false)
    }
    /** a page was opened from another page of the app (there is one to go back to) */
    val canGoBack: Boolean get() = preview.isEmpty() && host.canGoBack

    /** this phone's own id (the web's deviceId() of presence.js) */
    fun deviceId(done: (String?) -> Unit) = done(Session.deviceId(act))

    /**
     * Log out: off Explore at once (presence offline) and this phone's notifications off
     * (1.5 s at most), then the server's log-out → the sign-in pages.
     */
    fun logout(presence: Boolean = true) {
        if (preview.isNotEmpty()) { toast.show("→ log out"); return }
        host.logout(presence)
    }

    /** navigate(-n) */
    fun backBy(n: Int) {
        if (preview.isNotEmpty()) return
        host.back(maxOf(1, n))
    }

    private fun tab(key: String, path: String) {
        val here = nav.current
        if (key == here) {
            // the tab you are on: back to its top
            when (key) { "home" -> home.scrollTop(); "recent" -> recent.scrollTop(); else -> {} }
            return
        }
        // the bar's pages are one row side by side, as in FRND: the row slides to the tapped page (owner, 7 Dec 2026)
        PageFx.barTap()
        // the Wallet opened from the bar keeps its fixed Back step (→ Recent); opened from a button it goes back to that page
        go(path, if (key == "wallet") JSONObject().put(Router.TAB, true) else null)
    }

    // ═════════════════ phone Back / app on screen ═════════════════
    /** Back: a native pop-up closes first. */
    fun onBack(): Boolean {
        gift?.let { if (it.back()) return true }
        if (layer.back()) return true
        // (Home's "Finding someone…" screen also covers Call Back when a call there goes to someone else)
        if ((home.isVisible || home.sheets.matching) && home.onBack()) return true
        if (dash.isVisible && dash.onBack()) return true
        if (profile.isVisible && profile.onBack()) return true
        if (verify.isVisible && verify.onBack()) return true
        if (builderMade?.visibility == View.VISIBLE && builder.onBack()) return true
        if (expert.isVisible && expert.onBack()) return true
        if (openChat.isVisible && openChat.onBack()) return true
        if (recent.isVisible && recent.onBack()) return true
        return false
    }

    fun onAppVisible(v: Boolean) {
        appVisible = v
        home.onAppVisible(v)
        profile.onAppVisible(v)
        verify.onAppVisible(v)
        expert.onAppVisible(v)
        openChat.onAppVisible(v)
        dash.onAppVisible(v)
        recent.onAppVisible(v)
    }

    // ═════════════════ test mode (emulator screenshots on GitHub only) ═════════════════
    /** test pictures: the "Call in progress · Return" pill over the native Home */
    fun previewPill() {
        callPill.visibility = View.VISIBLE
        (callPill.layoutParams as FrameLayout.LayoutParams).let { lp -> lp.bottomMargin = nav.barPx + Ui.dpi(12f); callPill.layoutParams = lp }
    }

    fun startPreview(what: String, open0: String) {
        preview = what
        // "settings=apply,form": an address (?settings=apply) and then a test action on that screen ("form")
        val open = if (!open0.startsWith("?") && open0.substringBefore(",").contains("=")) "?" + open0.replaceFirst(",", "|") else open0
        Demo.on = true
        DemoHome.on = true
        val h = root.resources.displayMetrics.heightPixels
        val navTop = h - Ui.dpi(90f) - nav.barPx
        when {
            what.startsWith("home") -> {
                path = "/"; nav.visibility = View.VISIBLE; nav.current = "home"; nav.unread = 3
                nav.girlExplore = Demo.girl   // (a girl's bar carries her green online dot, as in the app)
                sizeTo(home, navTop); home.setShown(true)
                // (then the same height as in the app: down to the bar's top — the test pictures showed the white
                // behind the pages in the gap; theme 36's ice-blue page made that gap stand out)
                root.post { val inner = root.height - root.paddingTop - root.paddingBottom; if (inner > 0) sizeTo(home, inner - nav.barPx) }
            }
            what.startsWith("nav") -> {
                path = "/explore"; nav.visibility = View.VISIBLE; nav.current = what.removePrefix("nav-").ifEmpty { "explore" }; nav.unread = 12
            }
            what.startsWith("profile") -> {
                path = "/profile"
                profile.setShown(true, if (open.startsWith("?")) open.substringBefore("|") else "", null)
            }
            what.startsWith("builder") -> { path = "/profile/edit"; builder.setShown(true) }
            what.startsWith("verify") -> { path = "/register/verification"; verify.setShown(true) }
            what.startsWith("et") -> {
                path = "/expert-talk"; signedIn = true
                app.truefind.android.games.GameApi.demo = true
                EtDemo.on = true; EtDemo.expert = what == "et-expert"
                // the bottom bar as in the app (Expert Talk keeps it since 3 Dec; an expert's panel too since 7 Dec 2026)
                nav.visibility = View.VISIBLE; nav.current = ""
                sizeTo(expert, navTop)
                root.post { val inner = root.height - root.paddingTop - root.paddingBottom; if (inner > 0) sizeTo(expert, inner - nav.barPx) }
                expert.setShown(true)
            }
            what.startsWith("oc") -> {
                path = "/open-chat"; signedIn = true
                OpenChatDemo.scene = act.intent?.getStringExtra("tf_scene").orEmpty()
                nav.visibility = View.VISIBLE; nav.current = "open"; nav.unread = 3
                sizeTo(openChat, navTop)
                openShown = true
                root.post { fitOpenChat() }
                openChat.setShown(true)
            }
            what.startsWith("dash") -> { path = "/dashboard"; signedIn = true; EtDemo.on = true; EtDemo.creator = what == "dash-creator"; dash.setShown(true) }
            what.startsWith("earn") -> { path = "/secret-earnings"; signedIn = true; EtDemo.on = true; earn.setShown(true, if (what == "earn-admin") "?creator=demo-c1" else "") }
            what.startsWith("recent") -> {
                DemoHome.recentScene = act.intent?.getStringExtra("tf_scene").orEmpty()
                path = "/chats"; nav.visibility = View.VISIBLE; nav.current = "recent"; nav.unread = 3
                recent.setShown(true)
            }
        }
        // "?settings=apply|form": the address, then a test action on that screen
        val action = if (open.startsWith("?")) open.substringAfter("|", "") else open
        main.postDelayed({
            android.util.Log.i("TFDBG", "preview open $action")
            if (action.isNotEmpty()) when {
                what.startsWith("home") -> home.previewOpen(action)
                what.startsWith("profile") -> profile.previewOpen(action)
                what.startsWith("verify") -> verify.previewOpen(action)
                what.startsWith("builder") -> builder.previewOpen(action)
                what.startsWith("et") -> expert.previewOpen(action)
                what.startsWith("oc") -> openChat.previewOpen(action)
                what.startsWith("dash") -> dash.previewOpen(action)
                what.startsWith("earn") -> earn.previewOpen(action)
                what.startsWith("recent") -> recent.previewOpen(action)
            }
        }, 3500)
    }
}

/** "Call in progress · Return" — same pill as the web's ActiveCallBanner. */
class CallPill(ctx: android.content.Context, onTap: () -> Unit) : android.widget.LinearLayout(ctx) {
    init {
        orientation = HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL
        background = Tf.box(One.INK, 999f)
        setPadding(Ui.dpi(14f), 0, Ui.dpi(6f), 0)
        minimumHeight = Ui.dpi(42f)
        val dot = LiveBlinkDot(ctx)
        addView(dot, Tf.ll(Ui.dpi(8f), Ui.dpi(8f), r = 9f))
        addView(Tf.t(ctx, "Call in progress", 13.5f, android.graphics.Color.WHITE), Tf.ll(r = 9f))
        val ret = Tf.t(ctx, "Return", 12.5f, android.graphics.Color.WHITE).apply {
            gravity = android.view.Gravity.CENTER
            background = One.btnBg()
            setPadding(Ui.dpi(12f), 0, Ui.dpi(12f), 0)
            compoundDrawablePadding = Ui.dpi(5f)
            setCompoundDrawablesWithIntrinsicBounds(Tf.svg("<svg viewBox=\"0 0 24 24\"><path fill=\"#fff\" d=\"M6.6 10.8a15.1 15.1 0 0 0 6.6 6.6l2.2-2.2a1 1 0 0 1 1-.25 11.4 11.4 0 0 0 3.6.57 1 1 0 0 1 1 1V20a1 1 0 0 1-1 1A17 17 0 0 1 3 4a1 1 0 0 1 1-1h3.5a1 1 0 0 1 1 1c0 1.25.2 2.45.57 3.57a1 1 0 0 1-.25 1z\"/></svg>", 13f), null, null, null)
        }
        addView(ret, Tf.ll(h = Ui.dpi(30f)))
        contentDescription = "Return to your call"
        setOnClickListener { onTap() }
        Ui.pressable(this, 0.97f)
    }

    // ── hold and move it anywhere: top, bottom, left, right (owner, 19 Nov evening: on the Wallet it covered the
    //    packs while paying). A tap still returns to the call; a move never does. It stays where it was put. ──
    private val slop = android.view.ViewConfiguration.get(ctx).scaledTouchSlop.toFloat()
    private var downX = 0f; private var downY = 0f; private var fromX = 0f; private var fromY = 0f
    private var dragging = false
    /** where it was put (its top-left inside the screen); null: its own place above the bar */
    private var placedX = Float.NaN; private var placedY = Float.NaN
    private val edge get() = Ui.dp(8f)
    private fun clampX(x: Float): Float { val pw = (parent as? View)?.width ?: return x; return x.coerceIn(edge, maxOf(edge, pw - width - edge)) }
    private fun clampY(y: Float): Float {
        val pv = parent as? View ?: return y
        val top = pv.paddingTop + edge
        return y.coerceIn(top, maxOf(top, pv.height - height - pv.paddingBottom - edge))
    }
    override fun dispatchTouchEvent(e: android.view.MotionEvent): Boolean {
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; fromX = left + translationX; fromY = top + translationY; dragging = false }
            android.view.MotionEvent.ACTION_MOVE -> {
                val dx = e.rawX - downX; val dy = e.rawY - downY
                if (!dragging && dx * dx + dy * dy > slop * slop) {
                    dragging = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                    // the tap is off: the press and the click are cancelled
                    val c = android.view.MotionEvent.obtain(e).apply { action = android.view.MotionEvent.ACTION_CANCEL }
                    super.dispatchTouchEvent(c); c.recycle()
                    animate().scaleX(1.05f).scaleY(1.05f).setDuration(120).start()
                }
                if (dragging) { placeAt(fromX + dx, fromY + dy); return true }
            }
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> if (dragging) {
                dragging = false
                animate().scaleX(1f).scaleY(1f).setDuration(140).start()
                return true
            }
        }
        return super.dispatchTouchEvent(e)
    }
    private fun placeAt(x: Float, y: Float) {
        placedX = clampX(x); placedY = clampY(y)
        translationX = placedX - left; translationY = placedY - top
    }
    // the page under it changes its own place (above the bar, above the Pay bar …): where it was put stays
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        if (!placedX.isNaN()) placeAt(placedX, placedY)
    }
}

/** a small dot blinking 1 → .35 → 1 every 1.2 s */
class LiveBlinkDot @JvmOverloads constructor(ctx: android.content.Context, private val color: Int = Ui.c("#22C55E"), private val ms: Long = 1200, private val low: Float = .35f) : View(ctx) {
    private val pt = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private var a = 1f
    private val anim = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
        duration = ms; repeatCount = android.animation.ValueAnimator.INFINITE; interpolator = android.view.animation.LinearInterpolator()
        addUpdateListener { val f = it.animatedValue as Float; val k = if (f < .5f) f / .5f else (1f - f) / .5f; a = 1f - (1f - low) * smooth(k); invalidate() }
    }
    private fun smooth(x: Float) = x * x * (3 - 2 * x)
    // blinks only while it can be seen
    private fun sync() { if (isAttachedToWindow && isShown && windowVisibility == VISIBLE) { if (!anim.isStarted) anim.start() else if (anim.isPaused) anim.resume() } else if (anim.isRunning) anim.pause() }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); post { sync() } }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }
    override fun onVisibilityChanged(changedView: View, visibility: Int) { super.onVisibilityChanged(changedView, visibility); sync() }
    override fun onWindowVisibilityChanged(visibility: Int) { super.onWindowVisibilityChanged(visibility); sync() }
    override fun onDraw(c: android.graphics.Canvas) { pt.color = color; pt.alpha = (a * 255).toInt(); c.drawCircle(width / 2f, height / 2f, minOf(width, height) / 2f, pt) }
}
