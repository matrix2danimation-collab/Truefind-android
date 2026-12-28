package app.truefind.android

import androidx.core.content.edit
import androidx.core.graphics.toColorInt
import androidx.core.net.toUri
import androidx.core.view.isVisible

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.view.Gravity
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import app.truefind.android.games.GameApi
import app.truefind.android.games.GameVoice
import app.truefind.android.games.GamesDemo
import app.truefind.android.games.GamesLayer
import app.truefind.android.login.LoginLayer
import org.json.JSONObject


/**
 * True Find for Android — every screen is drawn by the phone itself; the backend stays on Base44
 * (the same functions and data as the website).
 *
 *  - Signed in, the app leads itself: [Router] keeps where you are and where Back goes, [Session] keeps
 *    the sign-in, [SessionWork] does what the web page did in the background (online / offline, the red
 *    number on Find, who am I). There is NO web page while you are signed in. (Before, the whole web app
 *    ran hidden under the native screens and every page change went through it — two apps at once, which
 *    made page moves hang.)
 *  - Only signing in and signing out still use a web page for a moment, hidden under the native sign-in
 *    pages (LoginLayer): Base44's one-time sign-in link, Google's page and the server's log-out only work
 *    in a browser. It is made when it is needed and thrown away as soon as you are in.
 *
 * The screens: Home, Profile, Recent, Expert Talk, Dashboard (NativePages) · Explore · Reconnect
 * (SecretHome + its own bar SdNavBar, one chat in ChatRoom) · Wallet · Games · Live Dance · Live Rooms ·
 * Control Center · calls (CallManager) · status screens (AppStatus) · sign-in pages (LoginLayer).
 */
class MainActivity : ComponentActivity() {

    companion object {
        const val START_URL = "https://truefindapp.com/"
        /** the old Base44 address: the same app and server, only no longer shown (a sign-in saved with it moves to START_URL) */
        const val OLD_ORIGIN = "https://true-find.base44.app"
        // only addresses True Find owns: the app's sign-in and bridges are given to these pages alone
        // (truefindapp.in was removed: it is not ours, so a page there must never be treated as the app)
        val ORIGINS = setOf("https://truefindapp.com", "https://www.truefindapp.com", OLD_ORIGIN)
    }

    private lateinit var root: FrameLayout
    private lateinit var edgeGlow: EdgeGlow
    // every touch passes the glow first (it only looks; the screen gets the touch as before)
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        // (work that can wait — a hidden page made ready — waits until no finger has been on the screen for a moment: Quiet)
        Quiet.touched()
        AppHealth.touchedAt = android.os.SystemClock.uptimeMillis()
        // (10 Dec 2026: every page — a finger dragging = scrolling: the moving decorations hold still meanwhile, ScrollCalm)
        ScrollCalm.touch(ev.actionMasked == android.view.MotionEvent.ACTION_MOVE)
        if (::edgeGlow.isInitialized) try { edgeGlow.feed(ev) } catch (e: Exception) { }
        // every button sinks in and springs back like FRND's, even ones made without Ui.pressable (owner, 4 Dec 2026)
        try { Press.net(window.decorView, ev) } catch (e: Exception) { }
        return super.dispatchTouchEvent(ev)
    }
    /** the sign-in web page: only there while signing in or out (never while the app's own pages lead) */
    private var web: WebView? = null
    private lateinit var explore: ExploreScreen
    /** a girl's Explore: her Go Online page (owner, 2 Dec 2026) — boys keep [explore] */
    private lateinit var goOnline: GoOnlineScreen
    private lateinit var secret: SecretHome
    private lateinit var pages: NativePages
    private var chatRoom: ChatRoom? = null
    private lateinit var wallet: WalletScreen
    private var walletPreviewing = false
    private lateinit var games: GamesLayer
    /** calls drawn by the phone: the incoming screen, the call screen, the Return pill (CallManager) */
    private lateinit var calls: CallManager
    private var callPreview = ""
    private var path = "/"
    private var search = ""
    private var preview = ""

    // ── where the app is ──
    /** the app's own history: where you are, where Back goes (signed in) */
    private val router = Router()
    /** signed in and inside the app: the app's own pages lead; there is no web page */
    private var native = false
    /** the app's pages are being left for a sign-in page (log out, "Finish profile" …): they stay until it shows */
    private var leaving = false
    private var signingOut = false
    /** the address the sign-in web page last told ("" = nothing since it was opened) */
    private var webRoute = ""
    private var webSynced = false
    /** on the way to a sign-in page: the web page has said it holds the app's sign-in (none when logging out) */
    private var webAgrees = false
    /** the app's history as it was when a tap inside the app opened a sign-in page: Back there returns to it */
    private var returnTo: String? = null
    private lateinit var work: SessionWork
    private lateinit var sdNav: SdNavBar
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private lateinit var dance: LiveDanceScreen
    private lateinit var login: LoginLayer
    /** Google sign-in came back while the app was closed (truefind://auth): handed over once the page is up */
    private var pendingAuth: Uri? = null
    private var danceOn = false
    private lateinit var live: LiveRoomsScreen
    private var liveOn = false
    private var cover = false
    private var navTopCss = -1f
    /** this phone's WebView can run the app's script before a page's own code (asked only when a web page is made) */
    private val scriptAtStart: Boolean by lazy { try { WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT) } catch (e: Throwable) { false } }
    private val updater by lazy { Updater(this) }
    // status screens (maintenance, announcement, blocked, errors) and the notifications card. (The Control Center is
    // not in the app any more — owner, 14 Dec 2026: the admin panel is on the website, truefindapp.com/admin, see
    // openAdminPanel.)
    private lateinit var status: AppStatus
    private lateinit var notify: NotifyPrompt
    private lateinit var rules: RulesReminder

    // ── permissions asked by the web page (mic / camera for calls, location for the map) ──
    private var pendingWebPermission: PermissionRequest? = null
    private val askMedia = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { _ ->
        val req = pendingWebPermission ?: return@registerForActivityResult
        pendingWebPermission = null
        answer(req)
    }

    private fun answer(req: PermissionRequest) {
        val ok = ArrayList<String>()
        for (r in req.resources) {
            if (r == PermissionRequest.RESOURCE_AUDIO_CAPTURE && has(Manifest.permission.RECORD_AUDIO)) ok.add(r)
            if (r == PermissionRequest.RESOURCE_VIDEO_CAPTURE && has(Manifest.permission.CAMERA)) ok.add(r)
            if (r == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID) ok.add(r)
        }
        if (ok.isEmpty()) req.deny() else req.grant(ok.toTypedArray())
    }
    private var pendingGeo: Pair<String, GeolocationPermissions.Callback>? = null
    private val askLocation = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { _ ->
        val (origin, cb) = pendingGeo ?: return@registerForActivityResult
        pendingGeo = null
        cb.invoke(origin, has(Manifest.permission.ACCESS_FINE_LOCATION) || has(Manifest.permission.ACCESS_COARSE_LOCATION), false)
    }
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private val pickFile = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        fileCallback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(r.resultCode, r.data))
        fileCallback = null
    }

    // Reconnect "Add to your story": the phone's photo picker
    private var pickDone: ((ByteArray?, String) -> Unit)? = null
    private val pickPhoto = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val cb = pickDone ?: return@registerForActivityResult
        pickDone = null
        if (uri == null) { cb(null, ""); return@registerForActivityResult }
        val type = contentResolver.getType(uri) ?: "image/jpeg"
        Api.async({ try { contentResolver.openInputStream(uri)?.use { it.readBytes() } } catch (e: Exception) { null } }) { bytes -> cb(bytes, type) }
    }
    // a video from the phone for a reel (owner, 8 Dec 2026): only its address — the reel is made from it (Reels.kt)
    private var videoDone: ((android.net.Uri?) -> Unit)? = null
    private val pickVideo = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        val cb = videoDone ?: return@registerForActivityResult
        videoDone = null
        cb(uri)
    }
    // the microphone for the games' voice (native Agora)
    private var micDone: ((Boolean) -> Unit)? = null
    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        val cb = micDone
        micDone = null
        cb?.invoke(ok)
    }

    private fun has(p: String) = ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    // microphone (+ camera for video) for the native calls: asked before a call is answered or while it rings
    private var callPermDone: ((Boolean) -> Unit)? = null
    private var callPermVideo = false
    private val askCallAv = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { _ ->
        val cb = callPermDone ?: return@registerForActivityResult
        callPermDone = null
        cb(has(Manifest.permission.RECORD_AUDIO) && (!callPermVideo || has(Manifest.permission.CAMERA)))
    }
    private fun askCallPerms(video: Boolean, done: (Boolean) -> Unit) {
        val need = ArrayList<String>()
        if (!has(Manifest.permission.RECORD_AUDIO)) need.add(Manifest.permission.RECORD_AUDIO)
        if (video && !has(Manifest.permission.CAMERA)) need.add(Manifest.permission.CAMERA)
        if (need.isEmpty()) { done(true); return }
        callPermDone?.invoke(false)
        callPermDone = done; callPermVideo = video
        try { askCallAv.launch(need.toTypedArray()) } catch (e: Exception) { callPermDone = null; done(false) }
    }

    // camera + microphone for the native live selfie videos (Become a Host / Creator, verification)
    private var camDone: ((Boolean) -> Unit)? = null
    private val askCam = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { _ ->
        val cb = camDone ?: return@registerForActivityResult
        camDone = null
        cb(has(Manifest.permission.CAMERA) && has(Manifest.permission.RECORD_AUDIO))
    }
    // camera + mic for dancing live (native Live Dance)
    private var avCb: ((Boolean) -> Unit)? = null
    private val askAv = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { _ ->
        val cb = avCb; avCb = null
        cb?.invoke(has(Manifest.permission.CAMERA) && has(Manifest.permission.RECORD_AUDIO))
    }

    /** test builds: how long each part of the app's start takes on this phone (TFDBG "boot …", 1 Dec 2026) */
    private var bootAt = 0L
    private fun boot(step: String) {
        val now = android.os.SystemClock.uptimeMillis()
        if (BuildConfig.SELF_UPDATE && bootAt > 0L) android.util.Log.i("TFDBG", "boot $step ${now - bootAt} ms")
        bootAt = now
    }

    /**
     * (10 Dec 2026, owner: "reopened from Recents — the screen froze, nothing worked") AppHealth's watcher calls this
     * when the main thread is idle but no message gets through: Android is holding them back until the next screen
     * frame, and that frame never comes. It asks Android for a frame again (the plain way) and notes what waits at the
     * head of the queue, so the next report shows what held the screen. Runs on the main thread (let through).
     */
    private fun unstick(round: Int): String {
        val sb = StringBuilder()
        // what waits at the head of the main queue (a "barrier" there = waiting for a frame)
        try {
            val lines = ArrayList<String>()
            android.os.Looper.getMainLooper().dump({ if (lines.size < 4) lines.add(it.trim()) }, "")
            sb.append("queue: ").append(lines.drop(1).joinToString(" | ").take(420))
        } catch (e: Throwable) { }
        val ch = android.view.Choreographer.getInstance()
        try { ch.postFrameCallback { } } catch (e: Throwable) { }
        try { window.decorView.invalidate() } catch (e: Throwable) { }
        try {
            @Suppress("DEPRECATION") val d = if (android.os.Build.VERSION.SDK_INT >= 30) display ?: windowManager.defaultDisplay else windowManager.defaultDisplay
            sb.append(" · screen ${"%.0f".format(d.refreshRate)}/s · focus ${hasWindowFocus()} · ${lifecycleState()}")
        } catch (e: Throwable) { }
        // Only the watchdog decides whether frame recovery has failed.
        return sb.toString()
    }

    /** the app closes itself and opens again on its first page (only for a screen that can no longer draw) */
    private fun restartFresh(note: String) {
        try {
            AppHealth.issue("hang", "frozen", code = "RESTARTED", detail = "Frame recovery timed out — restarting · $note", now = true)
            AppHealth.saveNow()
        } catch (e: Throwable) { }
        openAfresh()
    }

    /** the app closes and opens again at once: nothing it held in memory is left */
    private fun openAfresh() {
        try {
            val i = packageManager.getLaunchIntentForPackage(packageName)?.apply {
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
            }
            if (i != null) {
                val pi = android.app.PendingIntent.getActivity(this, 7301, i,
                    android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_CANCEL_CURRENT)
                // only the second way, should the first not open it: the app takes it back as it opens (forgetSecondStart). It
                // used to come 0.3 s later whatever happened, and the app, already open again, started once more (23 Dec 2026)
                (getSystemService(ALARM_SERVICE) as? android.app.AlarmManager)?.set(android.app.AlarmManager.ELAPSED_REALTIME,
                    android.os.SystemClock.elapsedRealtime() + 3000L, pi)
                // the person has just tapped the app: it may open itself again straight away too
                try { startActivity(i) } catch (e: Throwable) { }
            }
        } catch (e: Throwable) { }
        Thread { try { Thread.sleep(120) } catch (e: Throwable) { }; android.os.Process.killProcess(android.os.Process.myPid()); kotlin.system.exitProcess(0) }.start()
    }
    /** the app is open again: the second start openAfresh had put in the phone's clock is not needed any more */
    private fun forgetSecondStart() {
        try {
            val i = packageManager.getLaunchIntentForPackage(packageName) ?: return
            val pi = android.app.PendingIntent.getActivity(applicationContext, 7301, i, android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_NO_CREATE) ?: return
            (getSystemService(ALARM_SERVICE) as? android.app.AlarmManager)?.cancel(pi)
            pi.cancel()
        } catch (e: Throwable) { }
    }
    private fun lifecycleState(): String = when { isFinishing -> "finishing"; isDestroyed -> "destroyed"; else -> if (hasWindowFocus()) "shown" else "no focus" }

    override fun onCreate(savedInstanceState: Bundle?) {
        bootAt = android.os.SystemClock.uptimeMillis()
        setTheme(R.style.Theme_TrueFind)   // (the start picture's theme was only for the moment before this)
        super.onCreate(savedInstanceState)
        Ui.init(this)
        SecureScreen.attach(this)   // no screenshots of calls, lives, the face check, chat photos (15 Dec 2026)
        Thread { forgetSecondStart() }.start()
        Sounds.init(this)           // True Find's own sounds (15 Dec 2026)
        AppHealth.unstick = { r -> (if (isDestroyed) "gone" else unstick(r)).also { android.util.Log.i("TFDBG", "fx step wake $r: $it") } }
        AppHealth.restart = { note -> if (!(::calls.isInitialized && calls.busyWithCall)) restartFresh(note) }
        Photos.assets = applicationContext.assets
        Lite.init(this)
        Heat.init(this)
        // pages show their last answers at once (ReadCache, 1 Dec 2026)
        ReadCache.init(this)
        // failed server answers are kept on the phone for the page speed report (20 Nov)
        Api.keepFailuresIn(this)
        // call ends that never reached the server (a lost answer, the app closed) are sent again (CallEnder, 23 Nov)
        CallEnder.init(this)
        // notifications while the app is closed (Firebase, when this build has it): this phone's push token
        Push.onToken = { _ -> runOnUiThread { web?.evaluateJavascript("try{window.dispatchEvent(new Event('tf-native-token'))}catch(e){}", null); if (Api.token.isNotEmpty()) Push.register(this, Api.token.takeLast(24)) } }
        // a message, like or note arrived while the app is open: the red number on Find is asked again
        Push.onMessage = { t -> runOnUiThread {
            if (::work.isInitialized && (t == "msg" || t == "like" || t == "info")) work.unreadSoon(300)
            // a member is calling this expert for a booked session (owner, 7 Dec 2026): Expert Talk looks at once
            if (t == "et" && ::pages.isInitialized) pages.expert.watchNow()
        } }
        Push.onCall = { id -> runOnUiThread { if (::calls.isInitialized) calls.pushWhileOpen(id) } }
        Push.init(this)
        // the sign-in (Supabase Auth) renews itself every hour: live updates take the new one; one the server ended signs out here
        Auth.onRenewed = { _ -> if (!isDestroyed) tokenChanged() }
        Auth.onEnded = { if (!isDestroyed && Api.token.isNotEmpty()) sessionRejected() }
        WindowCompat.setDecorFitsSystemWindows(window, false)
        // no grey veil of the phone's own over the strips at the top and bottom: they take the page's colours (owner, 21 Nov)
        if (android.os.Build.VERSION.SDK_INT >= 29) { window.isNavigationBarContrastEnforced = false; window.isStatusBarContrastEnforced = false }
        // 3 Dec 2026: no forced dark mode from the phone (MIUI) — it washed the Home boxes to white (theme says the same)
        if (android.os.Build.VERSION.SDK_INT >= 29) window.decorView.isForceDarkAllowed = false
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightNavigationBars = true
        }
        navyStatusBar()

        // (PageHost: pages that were shown once stay ready while hidden, so coming back to them is only a move)
        root = PageHost(this).apply { clipChildren = false }
        // white as before; the strip under the phone's status bar turns Explore's purple while Explore is open
        appBg = AppBackground { root.paddingTop }
        appBg.bottomStrip = { root.paddingBottom }
        root.background = appBg
        boot("start")
        setContentView(root)
        // The phone's own picture rate (60, 90 or 120) is never asked to change (23 Dec 2026). From 10 Dec the app asked for a
        // steady 60; on the owner's Xiaomi every way back from Recents (90 a second) into the app then switched the screen's
        // mode, and some of those switches lost the frame the app was waiting for: Home stood still and had to start again
        // (App Health: 21 restarts in 11 days, none before the ask, none on a phone that ignores it). What made 90 heavy
        // then is gone: moving things draw in every other frame there (FrameGate), cards are drawn once.
        addNavyStrip()
        if (savedInstanceState == null) showOpening()
        // the Reconnect page ends exactly where its bar starts — checked again whenever the screen's edges change
        // (the phone's insets can arrive after the page was sized: a white band showed between the page and the bar)
        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> root.post { sizeSecretPage() } }
        // keep everything clear of the status bar, the phone's own buttons and the keyboard
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            v.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
            navyStripHeight(bars.top)
            // Reconnect's bar (the page's blush) runs on down over the phone's own button strip
            if (::sdNav.isInitialized && sdNav.below != bars.bottom) {
                sdNav.below = bars.bottom
                (sdNav.layoutParams as? FrameLayout.LayoutParams)?.let { it.bottomMargin = -bars.bottom; sdNav.layoutParams = it }
            }
            WindowInsetsCompat.CONSUMED
        }

        // the app's own history: every change shows the page it now points at
        router.onChange = { move -> onRouterChange(move) }

        boot("content")
        explore = ExploreScreen(this, root) { p, state -> navigate(p, state) }
        explore.visibility = View.GONE
        root.addView(explore, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        boot("explore")
        // a girl's Explore is her Go Online page (owner, 2 Dec 2026): green / carrot top under the clock, no Games button
        goOnline = GoOnlineScreen(this, root) { p, state -> navigate(p, state) }
        goOnline.visibility = View.GONE
        root.addView(goOnline, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        goOnline.onTop = { c -> if (goOnline.isOn) pageStrip(c) }
        // Go Online, direct connect (2 Dec 2026): "Finding match…" covers the bar (the strips follow it), calls never
        // set her offline, and the microphone + camera are asked for before she goes online
        goOnline.onFinding = { root.post { if (!isDestroyed) update() } }
        goOnline.inCall = { ::calls.isInitialized && calls.busyWithCall }
        goOnline.askPerms = { done -> askCallPerms(true, done) }
        // the member's gender became known (Home / Explore read the profile): the right Explore shows
        GoOnlineMode.onChange = { root.post { if (!isDestroyed) update() } }
        // her Online / Go Online shows on the bar's tab on every page (green online, black offline)
        GoOnlineMode.onOnline = { v -> root.post { if (!isDestroyed) pages.nav.girlOnline = v } }
        secret = SecretHome(this, root) { p, state -> navigate(p, state) }
        secret.visibility = View.GONE
        root.addView(secret, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        // Reconnect's own bottom bar (Home · Chat · Map; 26 Nov: Discover and Likes went with the like feature)
        sdNav = SdNavBar(this) { to -> navigate(to) }
        secret.onLikesDot = { on -> sdNav.homeDot = on }
        sdNav.visibility = View.GONE
        root.addView(sdNav, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, android.view.Gravity.BOTTOM))
        SdSheets.pickImage = { cb -> pickDone = cb; try { pickPhoto.launch("image/*") } catch (e: Exception) { pickDone = null; cb(null, "") } }
        ReelMaker.pick = { cb -> videoDone?.invoke(null); videoDone = cb; try { pickVideo.launch("video/*") } catch (e: Exception) { videoDone = null; cb(null) } }
        // native Home, Profile, Recent … and the bottom bar
        boot("secret")
        pages = NativePages(this, root) { update() }
        explore.myRaws = { pages.home.myPhotoRaws() }   // (I stand on the stage while Explore looks for someone)
        // the round Games button above the bar (owner, 1 Dec): Games opens in a circle out of the button; on Explore
        // the button sits above the Voice / Video / Random panel
        pages.nav.onGames = { x, y -> openGamesIntro(x, y) }
        pages.nav.exploreLift = { explore.panelPx.toFloat() }
        pages.host = object : NativePages.Host {
            override fun go(path: String, state: JSONObject?, replace: Boolean) = navigate(path, state, replace)
            override fun back(n: Int): Boolean = goBack(n)
            override val canGoBack: Boolean get() = native && router.canGoBack
            override fun logout(presence: Boolean) = signOut(presence)
        }
        pages.checkUpdate = { updater.checkNow() }
        // test builds: the "Update available" box never covers a ringing / running call (seen in the push test, 23 Nov)
        updater.holdOff = { overLock || (::calls.isInitialized && (calls.busyWithCall || calls.callWaiting)) }
        // test builds: how smoothly the app draws on this phone (Settings → Page speed report)
        pages.speedReport = { Perf.show(this) }
        pages.speedCheck = {
            navigate("/")
            root.postDelayed({ try { SpeedCheck.run(this, pages.home) { } } catch (e: Throwable) { } }, 1500)
        }
        pages.appCheck = { appWalk() }
        pages.moveSpeed = { askMoveSpeed() }
        if (BuildConfig.SELF_UPDATE) PageFx.slow = try { getSharedPreferences("tf_test", MODE_PRIVATE).getFloat("fx_slow", 1f).coerceIn(1f, 3f) } catch (e: Exception) { 1f }
        if (BuildConfig.SELF_UPDATE) Perf.start(this)
        // (10 Dec 2026) any list on any page that scrolls just after a finger (a fling goes on after the finger is lifted)
        try { window.decorView.viewTreeObserver.addOnScrollChangedListener { ScrollCalm.scrolled() } } catch (e: Throwable) { }
        // the chat safety rules are built in the background a few seconds after the start, so the first "Send" in a
        // chat never waits for them (owner, 8 Dec 2026: "मैसेज सेंड करते टाइम … कहीं भी हैंग ना हो")
        root.postDelayed({ ChatRoom.safetyWarm() }, 4000)
        pages.onWallet = { d -> if (::wallet.isInitialized && !walletPreviewing) wallet.offer(d) }
        secret.onCredits = { d -> if (::wallet.isInitialized && !walletPreviewing) wallet.offerCredits(d) }
        pages.askCamera = { cb ->
            if (has(Manifest.permission.CAMERA) && has(Manifest.permission.RECORD_AUDIO)) cb(true)
            else { camDone = cb; try { askCam.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)) } catch (e: Exception) { camDone = null; cb(false) } }
        }
        // calls are drawn by the phone (incoming screen, call screen, the Return pill)
        boot("pages")
        calls = CallManager(this, root, object : CallManager.Host {
            override fun path() = this@MainActivity.path + this@MainActivity.search
            override fun go(path: String) { if (callPreview.isEmpty()) navigate(path) }
            override fun changed() { if (calls.busyWithCall) opening?.finish(); if (overLock && !calls.busyWithCall) showOverLock(false); update(); goOnline.callsChanged() }
            override fun askPerms(video: Boolean, done: (Boolean) -> Unit) = askCallPerms(video, done)
            // a Reconnect call that could not reach her: Explore's Random Match puts him through to another girl
            override fun randomInstead(type: String, insteadOf: String) {
                if (callPreview.isNotEmpty()) return
                navigate("/explore")
                root.postDelayed({ if (!isDestroyed) explore.randomInstead(type, insteadOf) }, 250)
            }
            // her "Finding match…" screen is up: a Random / Explore call to her connects by itself
            override fun autoAnswerHere(): Boolean = goOnline.findingUp
        })
        pages.calls = calls
        // Night Highlights (owner, 11 Dec 2026): while a call screen is up, the strip over the phone's buttons is dark too
        CallKit.onStageChanged = stageChanged
        CallKit.onNightChanged = nightChanged
        // Random Match asks for the microphone (+ camera) before it starts searching
        RandomSearch.perms = { v, done -> askCallPerms(v, done) }
        var lastH = 0
        root.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ -> val h = bottom - top; if (h != lastH) { lastH = h; root.post { update() } } }

        boot("calls")
        wallet = WalletScreen(this, { p, state -> navigate(p, state) }, { walletBack() }, { url -> openCheckout(url) }, { app -> walletAddress(app) })
        wallet.visibility = View.GONE
        root.addView(wallet, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        boot("wallet")
        games = GamesLayer(this, { p, state -> navigate(p, state) }, { fallback -> if (!goBack()) navigate(fallback) })
        root.addView(games, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        GameVoice.micAsker = { done ->
            if (has(Manifest.permission.RECORD_AUDIO)) done(true)
            else {
                micDone?.invoke(false)
                micDone = done
                try { askMic.launch(Manifest.permission.RECORD_AUDIO) } catch (e: Exception) { micDone = null; done(false) }
            }
        }

        boot("games")
        dance = LiveDanceScreen(this, object : LiveDanceScreen.Nav {
            override fun go(path: String) = navigate(path)
            override fun replace(path: String) = navigate(path, null, true)
            override fun back() {
                if (goBack()) return
                dance.toList()
            }
            override fun askCameraMic(done: (Boolean) -> Unit) {
                if (has(Manifest.permission.CAMERA) && has(Manifest.permission.RECORD_AUDIO)) { done(true); return }
                avCb?.invoke(false)
                avCb = done
                try { askAv.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)) } catch (e: Exception) { avCb = null; done(false) }
            }
            // the host of a 2-dancer battle is only heard
            override fun askMic(done: (Boolean) -> Unit) = askMicOnly(done)
            override fun share(title: String, text: String) {
                try {
                    val i = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_SUBJECT, title); putExtra(Intent.EXTRA_TEXT, text) }
                    startActivity(Intent.createChooser(i, title))
                } catch (e: Exception) { }
            }
        })
        dance.visibility = View.GONE
        root.addView(dance, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // status screens and the "Never miss a call" card
        boot("dance")
        notify = NotifyPrompt(this, root)
        // the rules reminder every 3 months (its links open the website's policy pages in a browser tab)
        rules = RulesReminder(this, root) { p -> openBrowserTab(Api.origin.trimEnd('/') + p) }
        boot("status")
        status = AppStatus(this, root, object : AppStatus.Host {
            override fun webJs(code: String) { web?.evaluateJavascript(code, null) }
            // (there is no web page any more: "Go to Home" opens the app's Home when signed in)
            override fun webLoad(url: String) { if (native && !leaving) navigate("/", null, true) }
            override fun retrySession() { if (::work.isInitialized) work.retry() }
        }, { p -> navigate(p) }, { signOut(true) })
        // force update (15 Dec 2026): never over a call; test builds take the new APK from GitHub
        AppStatusHooks.inCall = { ::calls.isInitialized && calls.busyWithCall }
        AppStatusHooks.updateNow = { updater.checkNow() }
        // (the card sits above the round Games button too, owner 1 Dec)
        notify.navPx = { if (pages.nav.isVisible) pages.nav.barPx else 0 }
        notify.onShown = { pages.nav.holdAway = it }
        notify.busyElsewhere = { fxTest || pages.layer.open || pages.gift != null || (cover && !native) || status.blocking || rules.open }
        rules.busyElsewhere = { fxTest || pages.layer.open || pages.gift != null || (cover && !native) || status.blocking }
        CrashNote.install(this)
        // App Health (25 Nov): app use, pages and problems for the Control Center (AppHealth.kt)
        AppHealth.init(this)
        // native Live Rooms (/live …)
        boot("status")
        live = LiveRoomsScreen(this, object : LiveRoomsScreen.Nav {
            override fun go(path: String) = navigate(path)
            override fun replace(path: String) = navigate(path, null, true)
            override fun back() {
                if (goBack()) return
                // opened straight on this page: a room / the Leaderboard → the Live page → Home
                val atTop = pathOnly(this@MainActivity.path) == "/live"
                replace(if (atTop) "/" else "/live")
            }
            override fun askMic(done: (Boolean) -> Unit) = askMicOnly(done)
            // a Video Lounge's seat: camera + mic (the same ask as Live Dance)
            override fun askCameraMic(done: (Boolean) -> Unit) {
                if (has(Manifest.permission.CAMERA) && has(Manifest.permission.RECORD_AUDIO)) { done(true); return }
                avCb?.invoke(false)
                avCb = done
                try { askAv.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)) } catch (e: Exception) { avCb = null; done(false) }
            }
            override fun share(title: String, text: String) {
                try {
                    val i = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_SUBJECT, title); putExtra(Intent.EXTRA_TEXT, text) }
                    startActivity(Intent.createChooser(i, title))
                } catch (e: Exception) { }
            }
            override fun pickImage(done: (ByteArray?, String) -> Unit) {
                pickDone?.invoke(null, "")
                pickDone = done
                try { pickPhoto.launch("image/*") } catch (e: Exception) { pickDone = null; done(null, "") }
            }
        })
        live.visibility = View.GONE
        root.addView(live, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // native sign-in pages (over everything else while signed out, or while a sign-in page opened from the app shows)
        boot("live")
        login = LoginLayer(this, object : LoginLayer.Host {
            override fun signedIn(next: String) = this@MainActivity.signedIn(next)
            override fun signOut(then: String) = this@MainActivity.signOutFromLogin(then)
            override fun finishApp() { finish() }
            override fun pickPhoto(done: (ByteArray?, String) -> Unit) {
                pickDone?.invoke(null, "")
                pickDone = done
                try { pickPhoto.launch("image/*") } catch (e: Exception) { pickDone = null; done(null, "") }
            }
            override fun openTab(url: String): Boolean = openBrowserTab(url)
            override fun backToApp(): Boolean = this@MainActivity.backToApp()
        })
        // the sign-in layer shows or goes: the pages move
        var loginSeen = false
        login.onChange = {
            if (login.shown != loginSeen) { loginSeen = login.shown; note("sign-in page " + if (loginSeen) "shown" else "hidden") }
            update()
        }
        root.addView(login, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // the soft glow at a list's top / bottom end (owner, 19 Nov evening): True Find's blue, Reconnect's pink.
        // It sits over the pages (under the call screen) and never takes a touch.
        edgeGlow = EdgeGlow(this) {
            val p = pathOnly(path)
            if (p == "/secret-app" || p == "/reconnect-map" || Regex("^/chat/[^/]+$").matches(p)) K.rose else PullSpinner.BLUE
        }
        edgeGlow.elevation = Ui.dp(99f)
        root.addView(edgeGlow, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))

        // what the web page did in the background for a signed-in member (online / offline, the number on Find …)
        boot("login")
        work = SessionWork(this, object : SessionWork.Host {
            override fun unread(n: Int) { pages.nav.unread = n }
            override fun rejected() { sessionRejected() }
            override fun offline(on: Boolean) { note(if (on) "the sign-in could not be checked (no answer from the server)" else "the server answers again"); status.setSessionOffline(on) }
            // an Expert Talk expert uses the whole app (owner, 7 Dec 2026): no page is closed to her any more; her phone
            // only watches for a member calling her for a booked session (ExpertTalkScreen.watch)
            override fun expert(on: Boolean) { pages.expertAccount = on; pages.expert.watch(on) }
            override fun barShown(): Boolean = pages.navShown
        })
        // an expert away from Expert Talk (owner, 7 Dec 2026): a member calling her for a session brings Expert Talk up —
        // never in the middle of another call, a game, a live or Live Dance (there: a buzz and a note)
        pages.expert.canJump = {
            val p = pathOnly(path)
            !calls.busyWithCall && !(p.startsWith("/games/") || p.startsWith("/live/") || p == "/dance" || p.startsWith("/dance/") ||
                p.startsWith("/call/") || p == "/demo-call")
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // the Games button's opening: Back ends it at once (Games open, everything in place)
                gamesIntro?.let { if (it.running) { it.skip(); return } }
                backAt = uptime()
                if (::login.isInitialized && login.shown && login.onBack()) return
                if (status.onBack()) return
                // a call on screen (or ringing) answers Back first
                if (calls.onBack()) return
                if (dance.isVisible) {
                    if (!dance.onBack()) dance.nav.back()
                    return
                }
                if (live.isVisible) {
                    if (!live.onBack()) live.nav.back()
                    return
                }
                chatRoom?.let { r -> if (r.isVisible) { if (!r.back()) chatBack(); return } }
                if (wallet.isVisible && wallet.onBack()) return
                if (pages.onBack()) return
                if (games.isVisible && games.onBack()) return
                if (explore.isVisible && explore.onBack()) return
                if (goOnline.isVisible && goOnline.onBack()) return
                if (secret.isVisible && secret.back()) return
                if (preview.isNotEmpty() || walletPreviewing || callPreview.isNotEmpty()) { finish(); return }
                if (native) {
                    if (leaving) return
                    // the page before; nothing behind: the app's own steps (Wallet → Recent → Explore → Home,
                    // Profile → Home); the app is left only from Home
                    // True Find Home: "Tap again to exit" (black, white words); a second Back within 2 s leaves the app
                    // (owner, 21 Nov morning — the history behind Home is not walked any more)
                    if (pathOnly(path).let { it == "/" || it == "/home" }) {
                        val t = uptime()
                        if (t - exitAskAt < 2000) { finish(); return }
                        exitAskAt = t; exitTip(); return
                    }
                    if (router.back()) return
                    if (router.up()) return
                    finish()
                    return
                }
                // a sign-in web page that is not one of the app's own (Google's): its own history
                val w = web
                if (w != null && w.canGoBack()) { w.goBack(); return }
                finish()
            }
        })

        // test mode (emulator pictures on GitHub only): the native call screens with made-up data
        val callScene = intent?.getStringExtra("tf_call").orEmpty()
        if (callScene.isNotEmpty() && BuildConfig.SELF_UPDATE) { startCallPreview(callScene); return }
        // test mode (emulator pictures on GitHub only): a native games screen with made-up data
        val gamesPreview = intent?.getStringExtra("tf_games").orEmpty()
        if (gamesPreview.isNotEmpty() && BuildConfig.SELF_UPDATE) { startGamesPreview(gamesPreview); return }
        // test mode (emulator pictures on GitHub only): the native Wallet with made-up data
        val walletScene = intent?.getStringExtra("tf_wallet").orEmpty()
        if (walletScene.isNotEmpty() && BuildConfig.SELF_UPDATE) { startWalletPreview(walletScene); return }
        // test mode (emulator pictures on GitHub only): the Control Center / status screens / notifications card, made-up data
        // test mode (emulator pictures only): every loader of the app side by side (owner, 8 Dec 2026)
        if (BuildConfig.SELF_UPDATE && intent?.getStringExtra("tf_loaders") != null) {
            val col = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.VERTICAL; gravity = android.view.Gravity.CENTER
                setBackgroundColor(T36.BG)
            }
            fun row(label: String, v: android.view.View, sz: Float, dark: Boolean = false) {
                val r = android.widget.LinearLayout(this).apply {
                    gravity = android.view.Gravity.CENTER_VERTICAL; setPadding(Ui.dpi(24f), Ui.dpi(14f), Ui.dpi(24f), Ui.dpi(14f))
                    if (dark) setBackgroundColor(Ui.c("#5B3DE6"))
                }
                r.addView(v, android.widget.LinearLayout.LayoutParams(Ui.dpi(sz), Ui.dpi(sz)))
                r.addView(T36.t(this, label, 15f, if (dark) android.graphics.Color.WHITE else Ui.c("#111111"), 700, 1.3f),
                    android.widget.LinearLayout.LayoutParams(-2, -2).apply { leftMargin = Ui.dpi(18f) })
                col.addView(r, android.widget.LinearLayout.LayoutParams(-1, -2))
            }
            row("TfLoader (Expert Talk, Profile…)", TfLoader(this, 30f), 30f)
            row("WSpinner (Wallet)", WSpinner(this, 26f, Ui.c("#6C4BFF")), 26f)
            row("DotsSpinner (Live Dance)", DotsSpinner(this), 28f)
            row("Games loader", app.truefind.android.games.TfSpinner(this, 28f), 28f)
            row("Games loader on purple", app.truefind.android.games.TfSpinner(this, 22f, true), 22f, dark = true)
            setContentView(col)
            return
        }
        val miscScene = intent?.getStringExtra("tf_misc").orEmpty()
        if (miscScene.isNotEmpty() && BuildConfig.SELF_UPDATE) { startMiscPreview(miscScene); return }
        // test mode (emulator screenshots on GitHub only): a native screen with made-up data, no web page
        preview = intent?.getStringExtra("tf_preview").orEmpty()
        if (preview.isNotEmpty() && BuildConfig.SELF_UPDATE) { startPreview(); return }
        // test mode: a native sign-in page with made-up answers
        val loginScene = intent?.getStringExtra("tf_login").orEmpty()
        if (loginScene.isNotEmpty() && BuildConfig.SELF_UPDATE) {
            preview = "login"
            watchFrames()
            pageStrip(T36.BG); navStrip(T36.BG)   // the sign-in pages' ice blue under the clock and the phone's buttons (theme 36)
            login.startPreview(loginScene, intent?.getStringExtra("tf_open").orEmpty())
            return
        }
        // test runs only (ci/session-test.sh): a made-up sign-in stays, to try the change between the two modes
        SessionWork.skipCheck = BuildConfig.SELF_UPDATE && intent?.getBooleanExtra("tf_test_nocheck", false) == true
        // test runs only (ci/push-test.sh): what the phone still needs so calls ring while closed (BgSetup)
        if (BuildConfig.SELF_UPDATE && intent?.getBooleanExtra("tf_bgcheck", false) == true) android.util.Log.i("TFDBG", "bgcheck ${BgSetup.report(this)}")
        val pushPath = intent?.let { pushOpen(it, true) }
        val linkPath = intent?.data?.takeIf { isOurs(it) }?.let { u -> (u.encodedPath ?: "/").ifEmpty { "/" } + (u.encodedQuery?.let { "?$it" } ?: "") }
        boot("work and the rest")
        startSession(pushPath ?: linkPath, savedInstanceState)
        boot("session")
        // the first picture on the screen
        if (BuildConfig.SELF_UPDATE) root.post { boot("first frame") }
    }

    /** one line in the phone's log whenever the app changes between its own pages and the sign-in pages (no personal data) */
    private fun note(what: String) { android.util.Log.i("TFDBG", "mode: $what") }

    // ═════════════════ signed in → the app's own pages · signed out → the sign-in pages ═════════════════
    /**
     * The app opens: a sign-in kept on this phone goes straight to the app's own pages; without one the native
     * sign-in pages open (WhatsApp OTP, Supabase Auth). There is no web page any more.
     */
    private fun startSession(first: String?, saved: Bundle?) {
        if (Session.load(this)) {
            note("start: sign-in kept on this phone")
            val restored = saved?.getString("tf_router")?.let { router.restore(it) } == true
            enterNative(first ?: "/", restored && first == null)
            return
        }
        note("start: no sign-in on this phone, the sign-in pages open")
        returnTo = null
        showLogin(first?.takeIf { LoginLayer.isLoginPath(pathOnly(it)) } ?: "/welcome")
    }

    /** The sign-in pages lead from [target] (/welcome …): signed out, or a sign-in page opened from the app. */
    private fun showLogin(target: String) {
        AppHealth.page(pathOnly(target))
        native = false; leaving = false; signingOut = false
        main.removeCallbacks(leaveTimeout); showBusy(false)
        // (signed in on a sign-in page — Finish profile —: calls still reach this phone)
        calls.enabled = Api.token.isNotEmpty()
        router.clear()
        setPath(target)
        login.open(target)
        update()
    }

    /** The sign-in pages finished (the right OTP, a finished profile): the app's own pages from [next]. */
    private fun signedIn(next: String) {
        if (native || Api.token.isEmpty()) return
        note("signed in: the app's own pages take over")
        returnTo = null
        val t = pathOnly(next).let { if (LoginLayer.isLoginPath(it)) "/" else next }
        enterNative(t, false)
    }

    /** the account that signed out while the app stayed open ("" = none did) */
    private var leftAccount = ""
    private var openingAfresh = false

    private fun enterNative(target: String, restored: Boolean, move: Router.Move = Router.Move.RESET) {
        // Another account signed in while the app stayed open: every page still holds the last one's name, coins and
        // earnings. The app opens afresh, so the next person never sees them, not even for a moment (23 Dec 2026).
        if (openingAfresh) return
        val account = ReadCache.account()
        if (leftAccount.isNotEmpty() && account.isNotEmpty() && account != leftAccount) {
            openingAfresh = true
            note("another account: the app opens afresh")
            Auth.keepNow(this)   // (the new sign-in is on the phone before the app closes)
            showBusy(true)
            openAfresh()
            return
        }
        native = true; leaving = false; signingOut = false
        main.removeCallbacks(leaveTimeout); showBusy(false)
        Session.save(this)
        calls.enabled = true
        tokenChanged()
        calls.signedIn(Api.token)
        login.close()
        work.start()
        // (the first page of the app just shows: no move from the sign-in page)
        fxPath = ""
        note("native" + if (restored && router.started) " (history kept)" else " at ${pathOnly(target)}")
        if (restored && router.started) onRouterChange(move)
        else {
            var t = guard(target)
            // (Home takes nothing from the address: whatever the sign-in page left there is dropped)
            if (Router.same(pathOnly(t), "/")) t = pathOnly(t)
            // (a page opened from a notification or a link sits on Home: Back goes there)
            router.reset(t, null, if (Router.same(t, "/")) null else "/")
        }
    }

    /**
     * Leaves the app's own pages for a sign-in page ([target], e.g. /welcome to finish a profile). Back on its
     * first page comes back to the page it was opened from.
     */
    private fun enterLogin(target: String, replace: Boolean = false) {
        if (!native || leaving) return
        // Back on that page comes back here (a page that sent you there in its own place: to the page before it)
        returnTo = if (replace) router.saveBelow() else router.save()
        note("leaving for the sign-in page ${pathOnly(target)}")
        showLogin(target)
    }

    /**
     * Log out (the web's logout()): this phone stops getting this account's notifications, Explore is told
     * "offline" ([presence]; 1.5 s at most), the sign-in is forgotten on this phone and on the server, then
     * Get Started.
     */
    private fun signOut(presence: Boolean) {
        if (preview.isNotEmpty() || fxTest) return
        if (!native) { signOutFromLogin("/welcome"); return }
        if (leaving) return
        leaving = true; signingOut = true
        returnTo = null
        // (a quiet "one moment" over the page until the sign-in page is up)
        showBusy(true)
        note("signing out")
        Push.unregister(this)
        // (signing out: a girl's Go Online ends too — her phone no longer gets this account's calls)
        work.stop(presence, signout = true) { finishSignOut("/welcome") }
        main.removeCallbacks(leaveTimeout); main.postDelayed(leaveTimeout, 6_000)
    }
    /** a sign-in page signs out (the number belongs to another account …): then [then] */
    private fun signOutFromLogin(then: String) {
        if (native) { signOut(false); return }
        returnTo = null
        if (Api.token.isEmpty()) { showLogin(then); return }
        note("signing out from a sign-in page")
        Push.unregister(this)
        work.stop(false) { finishSignOut(then) }
    }
    private fun finishSignOut(then: String) {
        if (!leaving && native) return
        main.removeCallbacks(leaveTimeout)
        val old = Api.token
        ReadCache.account().let { if (it.isNotEmpty()) leftAccount = it }
        ReadCache.clear()   // the saved answers belong to the account that is leaving
        Session.clear(this)
        GoOnlineMode.clear(this)
        Api.token = ""
        // the server forgets this phone's sign-in too
        Auth.logout(old)
        tokenChanged()
        calls.signedIn("")
        if (isDestroyed) return
        showLogin(then)
    }
    /** "Who am I" was answered with "not signed in", or the server ended the sign-in: it is over on this phone. */
    private fun sessionRejected() {
        note("the server no longer accepts this sign-in")
        when {
            // on the sign-in pages: forgotten here, Get Started again
            !native -> { work.stop(false); finishSignOut("/welcome") }
            !leaving -> signOut(false)
        }
    }

    /** Back on the first sign-in page, opened from a page of the app (Complete my profile …): that page again. */
    private fun backToApp(): Boolean {
        val saved = returnTo ?: return false
        returnTo = null
        if (native || Api.token.isEmpty() || !Api.ready || !router.restore(saved)) return false
        note("Back on the sign-in page: the app's page again")
        enterNative(router.current.url, true, Router.Move.POP)
        return true
    }
    /** a log-out that never finished (the "offline" message hung): it finishes now */
    private val leaveTimeout = Runnable { if (leaving && signingOut) { note("log-out finished after waiting"); finishSignOut("/welcome") } }

    /** a quiet "one moment" over the page while the sign-in page is on its way (shown after a third of a second) */
    private var busyView: View? = null
    private val busyShow = Runnable { busyView?.let { v -> v.visibility = View.VISIBLE; v.alpha = 0f; v.animate().alpha(1f).setDuration(160).start() } }
    private fun showBusy(on: Boolean) {
        main.removeCallbacks(busyShow)
        if (!on) { busyView?.let { root.removeView(it) }; busyView = null; return }
        if (busyView != null) return
        val box = FrameLayout(this).apply { isClickable = true; visibility = View.INVISIBLE; elevation = Ui.dp(400f); outlineProvider = null; setBackgroundColor(Color.argb(40, 18, 22, 31)) }
        val card = FrameLayout(this).apply { background = Tf.box(Color.WHITE, 18f); elevation = Ui.dp(6f) }
        card.addView(TfLoader(this, 26f), FrameLayout.LayoutParams(Ui.dpi(26f), Ui.dpi(26f), android.view.Gravity.CENTER))
        box.addView(card, FrameLayout.LayoutParams(Ui.dpi(84f), Ui.dpi(64f), android.view.Gravity.CENTER))
        root.addView(box, FrameLayout.LayoutParams(-1, -1))
        busyView = box
        main.postDelayed(busyShow, 350)
    }

    /** the things that follow the sign-in (live updates, notifications, status screens): once per change */
    private var signalled: String? = null
    private fun tokenChanged() {
        val t = Api.token
        Push.keepAuth(this, Api.origin, Api.appId, t)
        // (the app's id may still be on its way from the sign-in page: its next message tries again)
        if (t.isNotEmpty() && !Api.ready) return
        if (t == signalled) return
        signalled = t
        Realtime.tokenChanged()
        if (t.isNotEmpty()) Push.register(this, t.takeLast(24))
        if (::status.isInitialized) status.tokenChanged(t.isNotEmpty())
        if (t.isNotEmpty()) CrashNote.sendPending(this)
    }

    // ═════════════════ (the sign-in web page is gone: Supabase's WhatsApp OTP sign-in is native) ═════════════════
    // ═════════════════ opened from a notification (Push) ═════════════════
    private var overLock = false
    /** an incoming call may show over the lock screen (and wake the screen) while it rings / its screen is open */
    private fun showOverLock(on: Boolean) {
        overLock = on
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(on); setTurnScreenOn(on) }
        else @Suppress("DEPRECATION") {
            val f = WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            if (on) window.addFlags(f) else window.clearFlags(f)
        }
        if (on) main.postDelayed(wakeForCall, 800) else releaseCallWake()
    }

    /**
     * Android 9 and 10 (seen in the push test, 23 Nov) can open the call screen over the lock screen
     * and still leave the screen dark: if it is still dark a moment later, the screen is switched on
     * for the ringing (at most 45 s, let go as soon as the call screen goes).
     */
    private var callWake: android.os.PowerManager.WakeLock? = null
    private val wakeForCall = Runnable {
        if (!overLock || Build.VERSION.SDK_INT >= 30) return@Runnable
        try {
            val pm = getSystemService(android.os.PowerManager::class.java) ?: return@Runnable
            if (pm.isInteractive) return@Runnable
            releaseCallWake()
            @Suppress("DEPRECATION")
            callWake = pm.newWakeLock(android.os.PowerManager.SCREEN_BRIGHT_WAKE_LOCK or android.os.PowerManager.ACQUIRE_CAUSES_WAKEUP, "truefind:incoming-call").apply { setReferenceCounted(false); acquire(45_000L) }
            android.util.Log.i("TFDBG", "call: screen woken")
        } catch (e: Throwable) { }
    }
    private fun releaseCallWake() {
        main.removeCallbacks(wakeForCall)
        try { callWake?.let { if (it.isHeld) it.release() } } catch (e: Throwable) { }
        callWake = null
    }
    /** a tapped notification: a call rings / is answered here, anything else opens its page. [cold]: the app was
     *  closed, the page's address is returned (the app opens on it) instead. */
    private fun pushOpen(i: Intent, cold: Boolean): String? {
        val call = i.getStringExtra(Push.EXTRA_CALL).orEmpty()
        val url = i.getStringExtra(Push.EXTRA_URL)
        if (call.isEmpty() && url == null) return null
        i.removeExtra(Push.EXTRA_CALL); i.removeExtra(Push.EXTRA_URL)
        if (call.isNotEmpty() && !Push.ownTap(this, i)) return null   // not from our own notification: the app just opens
        if (call.isNotEmpty()) {
            android.util.Log.i("TFDBG", "push open call=$call act=${i.getStringExtra(Push.EXTRA_ACT).orEmpty()} cold=$cold")
            showOverLock(true)
            calls.fromNotification(call, i.getStringExtra(Push.EXTRA_ACT).orEmpty())
            return null
        }
        val u = url.orEmpty().takeIf { it.startsWith("/") && !it.startsWith("//") } ?: "/"
        // an admin alert (/admin?tab=health): the admin panel on the website, over the app (owner, 14 Dec 2026)
        if (pathOnly(u) == "/admin") { openAdminPanel(u); return if (cold) "/" else null }
        // an admin panel sign-in waiting for this phone's fingerprint (or a phone to link): approved here (AdminApprove)
        if (pathOnly(u) == "/admin-approve") { main.postDelayed({ if (!isFinishing) AdminApprove.open(this, u) }, if (cold) 1200L else 0L); return if (cold) "/" else null }
        if (cold) return u
        openedFromOutsideNow()
        navigate(u)
        return null
    }

    /**
     * A tapped notification or link opens a page while something lies over the one on screen (a member's profile, a sheet):
     * that goes first. It used to stay on top of Home, Reconnect, Open Chat, Profile and Dashboard, so the tap seemed to do nothing.
     */
    private fun openedFromOutsideNow() { if (::pages.isInitialized) pages.layer.closeAll() }

    private fun isOurs(u: Uri): Boolean = u.scheme == "https" && ORIGINS.contains("https://${u.host}")

    // ═════════════════ moving around ═════════════════
    /** a page the app has (the web showed "Page not found" for anything else) */
    private fun known(p: String): Boolean =
        p == "/" || p == "/home" || p == "/explore" || p == "/chats" || p == "/wallet" || p == "/profile" || p == "/profile/edit" ||
            p == "/register/verification" || p == "/secret-app" || p == "/reconnect-map" || Regex("^/chat/[^/]+$").matches(p) ||
            p == "/games" || p.startsWith("/games/") || p == "/dance" || p.startsWith("/dance/") || p == "/live" || p.startsWith("/live/") ||
            p == "/open-chat" || p == "/expert-talk" || p == "/dashboard" || p == "/secret-earnings"
    /** where [target] really leads: an unknown address is Home */
    private fun guard(target: String): String {
        var p = pathOnly(target)
        // Reconnect's own pages (home, map, chat list) are gone (owner, 30 Nov): Reconnect is the bar's tab (/chats)
        if (p == "/secret-app" || p == "/reconnect-map") p = "/chats"
        // the lives dancing now are a list of the Live page (28 Dec 2026)
        if (p == "/dance") { LiveHomePage.wanted = "dance"; p = "/live" }
        return if (p != pathOnly(target)) p else if (known(p)) target else "/"
    }
    /** /call/<id> and /demo-call are the call screen (never a page of the history) */
    private fun openCallPage(full: String, state: JSONObject?): Boolean {
        val p = pathOnly(full)
        val q = full.indexOf('?').let { if (it >= 0) full.substring(it) else "" }
        if (p == "/demo-call") { calls.openPractice(state ?: JSONObject()); return true }
        val id = Regex("^/call/([^/]+)$").find(p)?.groupValues?.get(1) ?: return false
        calls.openCall(Uri.decode(id), state, q)
        return true
    }

    /**
     * Opens a page (the web's navigate(path, { state, replace })). Signed in, the app's own history takes it;
     * on the sign-in pages the sign-in web page's router does.
     */
    private fun navigate(full: String, state: JSONObject? = null, replace: Boolean = false) {
        // a test preview has no pages behind it; a chat still opens over it as in the app, so the taps that lead to a chat
        // (a row of the chat list, Send Request on a demo profile) can be photographed
        if (Demo.on && preview.isNotEmpty()) Regex("^/chat/([^/?]+)$").find(pathOnly(full))?.groupValues?.get(1)?.let { id ->
            val r = room(); r.visibility = View.VISIBLE; r.open(id); roomShown = true; roomStrips(); sdNav.visibility = View.GONE
            return
        }
        // (and True Find's Settings, opened from Reconnect's My Profile: the Profile page with its Settings drawer)
        if (Demo.on && preview.startsWith("secret") && pathOnly(full) == "/profile" && full.contains("open=settings")) {
            secret.layer.closeAll(); secret.visibility = View.GONE; sdNav.visibility = View.GONE
            pages.startPreview("profile", "settings=1")
            return
        }
        // on the sign-in pages: only another sign-in page opens (the app's pages need the sign-in first)
        if (!native) { if (LoginLayer.isLoginPath(pathOnly(full))) { AppHealth.page(pathOnly(full)); login.go(full, replace) }; return }
        if (leaving) return
        // the admin panel is on the website now (owner, 14 Dec 2026): /admin (an alert on the owner's phone, the
        // "Maintenance is ON" pill) opens truefindapp.com/admin in the browser; the app stays where it was
        if (pathOnly(full) == "/admin") { openAdminPanel(full); return }
        if (pathOnly(full) == "/admin-approve") { AdminApprove.open(this, full); return }
        if (openCallPage(full, state)) { AppHealth.page(pathOnly(full)); return }
        // a sign-in page (finish the profile, sign in again …): the sign-in layer takes over
        if (LoginLayer.isLoginPath(pathOnly(full))) { enterLogin(full, replace); return }
        val t = guard(full)
        nativeNavAt = uptime()
        router.go(t, if (t == full) state else null, replace)
    }
    // ═════════════════ the round Games button's opening (owner, 1 Dec) ═════════════════
    private var gamesIntro: GamesIntro? = null
    /**
     * The round Games button: the owner's approved opening ("D Premium" with the weighted landing "C", GamesIntro) — the
     * white comes out of the button like the Claude app's light / dark switch, over the whole screen with the clock's strip;
     * the white pad stands still in the middle with "Games" under it (owner, 1 Dec, later: no wiggle), flies into the Games
     * page's Top Games card and sticks there, then the game cards come up. [x] / [y]: the button's centre in [root].
     * Phones with animations off open Games straight away.
     */
    private fun openGamesIntro(x: Float, y: Float) {
        if (gamesIntro != null) return
        val decor = window.decorView as? ViewGroup
        if (decor == null || GamesIntro.animationsOff() || PageFx.off(this)) { pages.go("/games"); return }
        val gi = gamesIntroOver(decor,
            open = { PageFx.instantNext(); pages.go("/games") },
            ended = { v -> decor.removeView(v); if (gamesIntro === v) gamesIntro = null })
        gamesIntro = gi
        val at = IntArray(2); root.getLocationInWindow(at)
        gi.start(at[0] + x, at[1] + y)
    }

    /** the opening laid over the whole window (the white covers the clock's strip too); the clock turns dark when the white reaches it */
    private fun gamesIntroOver(decor: ViewGroup, open: () -> Unit, ended: (GamesIntro) -> Unit): GamesIntro {
        val gi = GamesIntro(this, open, hub = { if (::games.isInitialized) games.introHub() else null }, ended = ended)
        val at = IntArray(2); root.getLocationInWindow(at)
        // the page's own part of the window (under the clock's strip): the pad stands in its middle, as before
        gi.area((at[0] + root.paddingLeft).toFloat(), (at[1] + root.paddingTop).toFloat(),
            (root.width - root.paddingLeft - root.paddingRight).toFloat(), (root.height - root.paddingTop - root.paddingBottom).toFloat())
        gi.strip(decor.width / 2f, (at[1] + root.paddingTop) / 2f)
        gi.onStrip = { navyStatusBar() }   // the clock stays white on the navy strip (owner, 3 Dec 2026)
        gi.elevation = Ui.dp(400f)
        decor.addView(gi, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        return gi
    }

    /**
     * Test film of the Games button's opening: one frame at a time — each frame is drawn, "film frame <n> ready" goes to the
     * test log, and the next frame comes when the test computer has taken its picture (broadcast …FILM_NEXT). 60 frames a
     * second for the white and the pad's way to the middle, 30 a second after that, up to 3 s.
     */
    private fun filmGamesIntro(gi: GamesIntro) {
        val times = ArrayList<Float>()
        times.add(-1f)                                                     // Home, just before the tap
        var tt = 0f
        while (tt < 699.9f) { times.add(tt); tt += 1000f / 60f }
        tt = 700f
        while (tt <= 3000.1f) { times.add(tt); tt += 1000f / 30f }
        var n = 0
        val ready = Runnable { android.util.Log.i("TFDBG", "film frame $n ready ${times[n].toInt()}") }
        gi.filmTo(times[0])
        root.postDelayed(ready, 800)
        ContextCompat.registerReceiver(this, object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, i: Intent) {
                root.post {
                    if (n + 1 >= times.size) { android.util.Log.i("TFDBG", "film end"); return@post }
                    n++
                    gi.filmTo(times[n])
                    // the frame Games opens in (under the white) gets a little longer to lay the page out
                    root.postDelayed(ready, if (times[n] in 470f..520f) 1200L else 350L)
                }
            }
        }, IntentFilter("app.truefind.android.FILM_NEXT"), ContextCompat.RECEIVER_EXPORTED)
        android.util.Log.i("TFDBG", "preview open games intro film ${times.size}")
    }

    /** [n] pages back; false when there is no page behind */
    private var exitAskAt = 0L
    private fun exitTip() {
        val v = TextView(this).apply {
            setText(R.string.label_main_activity_tap_again_to_exit); setTextColor(Color.WHITE); textSize = 14f; typeface = Ui.bold; gravity = Gravity.CENTER
            background = android.graphics.drawable.GradientDrawable().apply { setColor("#101215".toColorInt()); cornerRadius = Ui.dp(22f) }
            setPadding(Ui.dpi(20f), Ui.dpi(11f), Ui.dpi(20f), Ui.dpi(11f)); elevation = Ui.dp(30f); alpha = 0f
        }
        root.addView(v, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = Ui.dpi(96f) })
        v.animate().alpha(1f).setDuration(150).start()
        v.postDelayed({ v.animate().alpha(0f).setDuration(200).withEndAction { root.removeView(v) }.start() }, 2000)
    }

    private fun goBack(n: Int = 1): Boolean {
        if (!native) {
            val w = web ?: return false
            if (!w.canGoBackOrForward(-n)) return false
            backAt = uptime()
            w.goBackOrForward(-n)
            return true
        }
        if (leaving) return true
        return router.back(n)
    }
    /** a chat's Back: the page you came from, or the Reconnect chats (the web's goBack in ChatRoom.jsx) */
    private fun chatBack() { if (!goBack()) navigate("/chats", null, true) }
    private fun room(): ChatRoom = chatRoom ?: ChatRoom(this, root, go = { p, st -> navigate(p, st) }, goBack = { chatBack() }, replace = { navigate(it, null, true) }).also {
        it.visibility = View.GONE
        // a Reconnect chat has a maroon top and a blush page: the phone's strips follow (True Find's own chats: white as before)
        it.onStrip = { if (roomShown) roomStrips() }
        // pinned / unpinned in the chat: the Reconnect chat list moves it at once
        it.onPinned = { id, on -> if (::secret.isInitialized) secret.chatPinned(id, on) }
        root.addView(it, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        chatRoom = it
    }

    /** The app's own history changed: the pages follow (and move the way that change asks for). */
    private fun onRouterChange(move: Router.Move) {
        if (!native) return
        val e = router.current
        // Reconnect's old pages (home, map, chat list), however they were reached: the Reconnect tab (owner, 30 Nov)
        if (pathOnly(e.path) == "/secret-app" || pathOnly(e.path) == "/reconnect-map") { router.go("/chats", null, true); return }
        path = e.path; search = e.search
        routeIdx = router.idx
        Perf.page(e.path, e.search)
        AppHealth.page(e.path, e.search)
        pages.setRoute(e.path, e.search, e.state, router.idx)
        moveHint = move
        lastMove = move
        if (move == Router.Move.POP) backAt = uptime()
        update()
        calls.routeChanged()
    }

    /** the address in two parts, as the rest of the app keeps it: path and ?query */
    private fun setPath(full: String) {
        val q = full.indexOf('?')
        path = if (q >= 0) full.substring(0, q) else full
        search = if (q >= 0) full.substring(q) else ""
    }
    private fun pathOnly(p: String) = p.substringBefore('?').trimEnd('/').ifEmpty { "/" }
    /** the microphone alone (a live's audio seat, the host of a 2-dancer battle) */
    private fun askMicOnly(done: (Boolean) -> Unit) {
        if (has(Manifest.permission.RECORD_AUDIO)) { done(true); return }
        micDone?.invoke(false)
        micDone = done
        try { askMic.launch(Manifest.permission.RECORD_AUDIO) } catch (e: Exception) { micDone = null; done(false) }
    }

    private fun isDance(p: String): Boolean { val o = pathOnly(p); return o == "/dance" || o.startsWith("/dance/") }
    private fun isLive(p: String): Boolean { val o = pathOnly(p); return o == "/live" || o.startsWith("/live/") }

    // ── the move between pages (PageFx: FRND's tab slide, push and back) ──
    private var backAt = 0L        // phone Back, or a page's own back arrow
    private var nativeNavAt = 0L   // a tap in a native screen opened another page
    private var fxPath = ""        // the address at the last move check ("" until the first page shows)
    private var fxIdx = -1         // the history position at the last move check
    private var routeIdx = -1      // the history position now
    private var moveHint: Router.Move? = null   // what the app's own history just did (read once by the next move check)
    private var lastMove: Router.Move? = null   // the same, kept: a page opened afresh starts at its top, a page gone back to stays where it was
    private fun pageViews(): List<View> = buildList {
        add(explore); add(goOnline); add(secret); add(wallet); add(games); add(dance); add(live)
        if (::login.isInitialized) add(login)
        chatRoom?.let { add(it) }
        addAll(pages.pageViews)
    }
    /** the full native page on screen (null: the sign-in web page shows) — pages still sliding away don't count */
    private fun shownPage(): View? = pageViews().filter { it.isVisible && it.parent === root && !PageFx.isHeld(it) }
        .maxByOrNull { root.indexOfChild(it) }
    /** pages of the bottom bar that slide side by side (Find and Wallet open over it, with their own back arrow) */
    private fun tabIndex(p: String): Int = when (pathOnly(p).let { if (it == "/home") "/" else it }) {
        "/" -> 0; "/explore" -> 1; "/chats" -> 2; else -> -1   // the bar: Home · Explore · Reconnect · Wallet (owner, 30 Nov)
    }
    /**
     * Where a page sits on the bottom bar, in the bar's order (Home · Explore / Go Online · Live · Expert Talk · Reconnect).
     * Between two of them the whole row slides, as FRND's bar pages do (owner, 7 Dec 2026) — see update().
     */
    private fun barIndex(p: String): Int = when (pathOnly(p).let { if (it == "/home") "/" else it }) {
        "/" -> 0; "/explore" -> 1; "/live" -> 2; "/open-chat" -> 3; "/chats" -> 4; else -> -1
    }
    private fun uptime() = android.os.SystemClock.uptimeMillis()

    /** Shows the native screens that fit the page now, and moves to it the way FRND does when the page changes. */
    private fun update() {
        // while the screens are still being made (onCreate), just show what fits
        if (!::dance.isInitialized || !::live.isInitialized || !::wallet.isInitialized || !::games.isInitialized || !::login.isInitialized || !::work.isInitialized) { updateNow(); return }
        Perf.lap("<")
        val hint = moveHint; moveHint = null
        val before = shownPage()
        val navBefore = pages.nav.isVisible && !PageFx.isHeld(pages.nav)
        val fromPath = fxPath
        val fromIdx = fxIdx
        PageFx.release()
        Perf.lap("update: before updateNow")
        updateNow()
        Perf.lap("update: updateNow")
        // What the app shows now, read before the pages of a running move are put back on screen (reassert): the page you
        // go to may itself be one of them — a tap in the middle of a slide of the bar's row, on a page that is passing by
        // (7 Dec 2026: it was then not seen as the page shown, and the row did not go on to it)
        val after = pageViews().filter { it.isVisible && it.parent === root }.maxByOrNull { root.indexOfChild(it) }
        val navAfter = pages.nav.isVisible
        PageFx.reassert()
        // the bottom bar came back (e.g. after reading a chat): the red number on Find is asked again
        if (navAfter && !navBefore) work.barBack()
        val toPath = path
        if (Api.token.isEmpty() || preview.isNotEmpty() || walletPreviewing) { fxPath = ""; return }
        readyTabs()
        fxPath = toPath; fxIdx = routeIdx
        if (fromPath.isEmpty()) return                       // the app just opened: no move
        if (PageFx.takeInstant()) { PageFx.finish(); return } // the Games button's white opening covers this change (GamesIntro)
        val now = uptime()
        val webToWeb = before == null && after == null
        if (webToWeb) return                                 // the sign-in web page moves its own pages
        if (before === after) return                         // the same native page
        if (pathOnly(fromPath) == pathOnly(toPath)) return   // same address (the app opening, a sheet)
        val tA = tabIndex(fromPath); val tB = tabIndex(toPath)
        // the app's own history says which way it went; on the sign-in pages: a Back a moment ago, or an earlier place in the history
        val goingBack = if (native && hint != null) hint == Router.Move.POP else (now - backAt < 1500 || (routeIdx >= 0 && fromIdx >= 0 && routeIdx < fromIdx))
        // the round Games button (owner, 1 Dec): Games opens inside a circle growing out of the button
        val bA = barIndex(fromPath); val bB = barIndex(toPath)
        val barTab = PageFx.takeBarTap() && bA >= 0 && bB >= 0 && bA != bB && !goingBack
        val toGames = pathOnly(toPath).let { it == "/games" || it.startsWith("/games/") }
        val reveal = if (toGames && !goingBack && after != null) PageFx.takeReveal() else null
        // two pages of the bottom bar, both with the bar (owner, 7 Dec 2026: "exactly FRND"): FRND's bar pages are one row
        // side by side — a tap, the phone's Back or any other way from one to the other slides that row, and the pages
        // in between pass by
        val barRow = bA >= 0 && bB >= 0 && bA != bB && before != null && after != null && navBefore && navAfter
        val kind = when {
            reveal != null -> PageFx.Kind.REVEAL
            barRow -> PageFx.Kind.TAB
            native && hint == Router.Move.POP -> PageFx.Kind.POP
            tA >= 0 && tB >= 0 && tA != tB -> PageFx.Kind.TAB
            goingBack -> PageFx.Kind.POP
            tA < 0 && tB >= 0 -> PageFx.Kind.POP
            else -> PageFx.Kind.PUSH
        }
        val nativeLed = now - nativeNavAt < 1500
        // (the sign-in web page counts as a page only while it leads)
        val fromV: View? = before ?: if (native) null else web
        val toV: View? = after ?: if (native) null else web
        // (test builds: the frames of this move are counted under this name — Settings → Page speed report)
        Perf.nextLabel = Perf.pageName(pathOnly(fromPath)) + " → " + Perf.pageName(pathOnly(toPath), search)
        // Profile opens and closes FRND's Profile way (quick, the page under stands still); every other page FRND's
        // screen way (the page under moves a quarter to the left and darkens) — owner, 7 Dec 2026
        fun styleOf(upper: View?) = if (upper != null && upper === pages.profile) PageFx.Style.QUICK else PageFx.Style.SCREEN
        Perf.lap("update: after updateNow, before the move")
        when (kind) {
            PageFx.Kind.TAB -> if (barRow) {
                // the bar's pages that are there (the two of this move, and every other one kept ready), in the bar's order
                val all = (0..4).mapNotNull { barPage(it) }.filter { it === fromV || it === toV || barReady(it) }
                // a tap in the middle of a slide: the row goes on from where it stands
                val at = PageFx.rowAt(all) ?: all.indexOf(fromV).toFloat()
                val goal = all.indexOf(toV)
                val lo = Math.floor(minOf(at, goal.toFloat()).toDouble()).toInt().coerceIn(0, all.size - 1)
                val hi = Math.ceil(maxOf(at, goal.toFloat()).toDouble()).toInt().coerceIn(0, all.size - 1)
                PageFx.run(root, kind, fromV, toV, dir = if (bB > bA) 1 else -1,
                    row = all.subList(lo, hi + 1).toList(), rowStart = at - lo, barTap = barTab, onEnd = { settle() })
            } else PageFx.run(root, kind, fromV, toV, dir = if (tB > tA) 1 else -1,
                // Home ↔ Recent: Explore lies between them and passes by (as the tab between does in FRND)
                between = (if (GoOnlineMode.isGirl(this)) goOnline else explore).let { mid -> if (minOf(tA, tB) == 0 && maxOf(tA, tB) == 2 && mid.parked) listOf(mid) else emptyList() },
                // (the bar slides with the page that has it, when only one of the two has)
                withFrom = if (navBefore && !navAfter) listOf(pages.nav) else emptyList(),
                withTo = if (navAfter && !navBefore) listOf(pages.nav) else emptyList(),
                onEnd = { settle() })
            PageFx.Kind.REVEAL -> PageFx.run(root, kind, fromV, toV,
                // the bar (with the button) stays under the circle until Games covers it
                lowerExtras = if (navBefore && !navAfter) listOf(pages.nav) else emptyList(),
                origin = reveal, onEnd = { settle() })
            PageFx.Kind.PUSH -> PageFx.run(root, kind, fromV, toV,
                lowerExtras = if (navBefore && !navAfter) listOf(pages.nav) else emptyList(),
                // Reconnect's pink bar comes in with its page
                upperExtras = if (after === secret && before != null) listOf(sdNav) else emptyList(),
                moveLower = before != null || nativeLed, style = styleOf(after), onEnd = { settle() })
            PageFx.Kind.POP -> {
                backAt = 0L
                PageFx.run(root, kind, before, toV,
                    lowerExtras = if (navAfter && !navBefore) listOf(pages.nav) else emptyList(),
                    // … and leaves with it
                    upperExtras = if (before === secret && after != null) listOf(sdNav) else emptyList(),
                    style = styleOf(before), onEnd = { settle() })
            }
        }
        Perf.lap("update: the move set going (PageFx.run)")
    }
    /** the page of the bottom bar at place [i] of the bar (Home · Explore / Go Online · Live · Expert Talk · Reconnect) */
    private fun barPage(i: Int): View? = when (i) {
        0 -> pages.home
        1 -> if (GoOnlineMode.isGirl(this)) goOnline else explore
        2 -> if (::live.isInitialized) live else null
        3 -> pages.openChat
        4 -> pages.recent
        else -> null
    }
    /**
     * A bar page that can take part in a slide of the row: kept ready off the screen (every bar page is, a few seconds
     * after Home first shows: readyTabs) — or still on it from a slide that the next one cuts short. A page that was
     * never made yet is left out: the row is then that one page shorter for this slide.
     */
    private fun barReady(v: View): Boolean = v.parent === root && v is KeepPage && (v.parked || PageFx.isHeld(v))
    /**
     * [work] at a quiet moment [delay] from now or later: no finger on the screen for a moment, no page moving, nothing
     * else to do (Quiet) — making a page ready holds the screen up while it runs (owner, 3 Dec 2026: "never a hang")
     */
    private fun whenQuiet(delay: Long, label: String = "", work: () -> Unit) = Quiet.run("getting a page ready: ${label.ifEmpty { "?" }}", delay) { work() }
    /**
     * Explore and Recent get ready in the background a moment after Home first shows: laid out and drawn off
     * the screen, and Explore's people read once (as Recent's calls already are), so their first visit moves
     * as smoothly as the later ones — FRND's tabs are all there from the start too.
     */
    private var tabsReadied = false
    private fun readyTabs() {
        if (tabsReadied || Api.token.isEmpty() || !(pages.onHome && pages.home.isVisible)) return
        tabsReadied = true
        whenQuiet(1500, "Explore / Go Online") {
            if (GoOnlineMode.isGirl(this)) {
                // a girl's Explore: her Go Online page, read once off the screen
                goOnline.keepReady()
                if (goOnline.parked) goOnline.load { if (goOnline.parked) root.invalidate() }
                return@whenQuiet
            }
            explore.keepReady()
            // (its bubbles are drawn once off the screen when the people have come)
            if (explore.parked) explore.load { if (explore.parked) root.invalidate() }
        }
        whenQuiet(2400, "Reconnect") { pages.recent.keepReady() }
        // the Live Room page of the bar: made and laid out off the screen once (nothing asked from the server), so its first
        // visit is only a slide too (owner, 3 Dec 2026: "the bar's pages feel heavy")
        whenQuiet(3300, "Live") { if (::live.isInitialized && !liveOn) live.prepare() }
        // Open Chat laid out once off the screen (nothing asked from the server, no seat taken): its first visit is only a slide too
        whenQuiet(4200, "Open Chat") { if (!pages.onOpenChat) pages.openChat.keepReady() }
        // the chat page itself, made once off the screen (nothing opened, nothing asked from the server): the first chat
        // opened is then only filled and slid in, not built first (owner, 8 Dec 2026: "चैट … प्रोफाइल खोलते टाइम … कहीं भी हैंग ना हो")
        whenQuiet(5200, "a chat") { if (chatRoom == null) room() }
        // the Wallet, drawn once from the balance Home has just read (nothing asked from the server): its first opening held
        // the screen longest of all pages (his phone's report, 22 Dec 2026: 399 ms)
        whenQuiet(6400, "Wallet") { if (!walletPreviewing) wallet.prepare() }
    }
    /** the pages that stay ready while hidden (KeepPage) */
    private fun keptPages(): List<KeepPage> = buildList {
        addAll(listOf(pages.home, explore, goOnline, pages.recent, wallet, secret, pages.profile))
        // the bar's Live Room page and Expert Talk stay ready while hidden too (owner, 3 Dec 2026)
        add(pages.expert)
        add(pages.openChat)
        if (::live.isInitialized) add(live)
    }
    override fun onStop() {
        // (App Health: the screen time ends first, so the going-away heartbeat carries it)
        AppHealth.foreground(false)
        // (test builds, 10 Dec 2026: the phone's own speed numbers to the Control Center — Perf.sendIfWorth)
        if (BuildConfig.SELF_UPDATE) try { Perf.sendIfWorth(this) } catch (e: Throwable) { }
        // off the screen: Explore is told "offline" at once (as the web page did when it was hidden)
        if (::work.isInitialized) work.onVisible(false)
        // Android drops every drawing while the app is away: hidden pages are drawn again one by one after
        // coming back (onStart), not all of them in the first frame
        if (::wallet.isInitialized) for (p in keptPages()) p.appStopped()
        // Go Online (क): True Find closed / put away while she is online → offline at once (not during a call)
        if (::goOnline.isInitialized) goOnline.appAway()
        super.onStop()
    }
    override fun onStart() {
        super.onStart()
        if (::goOnline.isInitialized) goOnline.appBack()
        AppHealth.foreground(true)
        if (::work.isInitialized) work.onVisible(true)
        if (!::wallet.isInitialized) return
        var i = 0
        for (p in keptPages()) if (p.asleep) whenQuiet(900L + 450L * i++, "after the app came back: ${p.javaClass.simpleName}") { p.wake() }
    }
    /** after a move: the pages that should be hidden now are hidden (no new move from here) */
    private fun settle() {
        if (!::dance.isInitialized) return
        updateNow()
        fxPath = path; fxIdx = routeIdx
    }

    private lateinit var appBg: AppBackground

    // ═════════════════ the phone's status bar: dark navy blue on every page (owner, 3 Dec 2026) ═════════════════
    // Welcome, login / logout, Home, Explore, chats, Profile, Wallet, calls, games — every page, at all times,
    // with a white clock, network and battery. The phone paints its own bar navy (older phones), and a navy strip
    // laid over the very top of the window covers it on every phone (Android 15 and up no longer paint it), so no
    // page's own colour or opening animation (the Games button's white) can show under the clock.
    private val NAVY = Color.rgb(11, 26, 69)   // #0B1A45, dark navy blue
    private var navyStrip: View? = null

    /** the phone's own status bar in navy, white clock and icons */
    private fun navyStatusBar() {
        @Suppress("DEPRECATION")
        window.statusBarColor = NAVY
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = false
    }

    private var opening: OpeningView? = null
    /**
     * The opening screen (owner, 24 Dec 2026, his pick 2 "Voice wave"): only when the app is opened by its icon — never over
     * a call, a tapped notification, a link or a test scene. The pages get ready under it, so it holds nothing up.
     */
    private fun showOpening() {
        val i = intent ?: return
        if (i.action != Intent.ACTION_MAIN || i.data != null || i.hasExtra(Push.EXTRA_CALL) || i.hasExtra(Push.EXTRA_URL)) return
        if (BuildConfig.SELF_UPDATE && !i.hasExtra("opening_show") && i.extras?.keySet()?.any { it.startsWith("tf_") } == true) return
        val decor = window.decorView as? ViewGroup ?: return
        val v = OpeningView(this)
        v.strip = { navyStrip?.layoutParams?.height ?: 0 }
        v.stripColor = NAVY
        root.alpha = 0f
        v.onPage = { root.alpha = 1f }
        // test film: the main thread held up on purpose, again and again, while the opening runs (set "open")
        if (BuildConfig.SELF_UPDATE && i.hasExtra("opening_jam")) for (n in 0..5) root.postDelayed({ android.os.SystemClock.sleep(450) }, 60L + n * 500L)
        v.onGone = {
            if (opening === v) {
                opening = null
                @Suppress("DEPRECATION")
                window.navigationBarColor = navNow ?: T36.BG
            }
        }
        opening = v
        // Android 12 and up fades its own start picture out first: the logo went pale for a moment and came back. It is taken
        // away in one go instead, with the same logo already standing under it.
        if (android.os.Build.VERSION.SDK_INT >= 31) splashScreen.setOnExitAnimationListener { p -> p.remove(); opening?.uncovered() }
        @Suppress("DEPRECATION")
        window.navigationBarColor = Color.TRANSPARENT
        decor.addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    /** the navy strip over the top of the whole window (above every page, layer and opening animation) */
    private fun addNavyStrip() {
        val decor = window.decorView as? ViewGroup ?: return
        val v = View(this).apply {
            setBackgroundColor(NAVY)
            outlineProvider = null                 // no shadow under it
            translationZ = Ui.dp(5000f)            // above everything else laid over the window
            isClickable = false; isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        decor.addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, Gravity.TOP))
        navyStrip = v
        ViewCompat.getRootWindowInsets(decor)?.let {
            navyStripHeight(it.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()).top)
        }
    }

    // (taken back in onDestroy: a closed window must not stay in memory)
    private val stageChanged: () -> Unit = { paintStrip() }
    private val nightChanged: () -> Unit = { root.post { if (!isDestroyed && !nightStrips()) update() } }
    /** the strip behind the phone's clock: navy; over a call page the top of its own purple stage (his pick 12 C, 28 Dec 2026) */
    private fun paintStrip() { navyStrip?.background = if (CallKit.stageOn) Stage.Strip(this) else android.graphics.drawable.ColorDrawable(NAVY) }

    /** the strip is exactly as tall as the phone's status bar */
    private fun navyStripHeight(h: Int) {
        val v = navyStrip ?: return
        val lp = v.layoutParams ?: return
        if (lp.height == h) return
        lp.height = h
        v.layoutParams = lp
    }

    /** Reconnect's bar is showing: the page's blush runs on under the phone's own button strip — the strip is
     *  painted the same blush (older phones paint it themselves) and the bar may draw over the padding (owner, 21 Nov) */
    private var sdBottomOn: Boolean? = null

    private var roomShown = false
    /** one Reconnect chat is open: maroon behind the clock (white clock), blush over the phone's buttons */
    private fun roomStrips() {
        val r = chatRoom
        pageStrip(r?.stripTop)
        appBg.bottom = r?.stripBottom
        navStrip(r?.stripBottom ?: Color.WHITE)
    }
    /** a Night Highlights call screen is up: the strip over the phone's buttons in its dark bottom colour */
    private fun nightStrips(): Boolean {
        val c = CallKit.nightBottom ?: return false
        appBg.bottom = c; navStrip(c)
        return true
    }
    private var navNow: Int? = null
    /** the phone's own button strip in [col] (phones that paint it themselves) */
    private fun navStrip(col: Int) {
        if (navNow == col) return
        navNow = col
        if (opening != null) return   // (the opening screen runs on under the phone's buttons; it hands the colour over as it goes)
        @Suppress("DEPRECATION")
        window.navigationBarColor = col
        // dark buttons on a light strip, light buttons on a dark one (the night call screens, 11 Dec 2026)
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightNavigationBars = androidx.core.graphics.ColorUtils.calculateLuminance(col) > 0.4
    }
    private var stripNow: Int? = -1
    /** the status bar's strip in [col] (null: white as before); white clock and icons on a chat's maroon, dark elsewhere.
     */
    private fun pageStrip(col: Int?) {
        if (stripNow == col) return
        stripNow = col
        appBg.top = col
        // (3 Dec 2026: whatever the page's own top colour, the phone's status bar stays navy with a white clock)
        navyStatusBar()
    }
    private fun sdBottom(on: Boolean) {
        root.clipToPadding = !on
        sdBottomOn = on
    }

    /** Reconnect's pages end where its own bar starts (the room inside the phone's edges, less the bar) */
    private fun sizeSecretPage() {
        if (!::secret.isInitialized || !::sdNav.isInitialized) return
        val innerH = root.height - root.paddingTop - root.paddingBottom
        sizeTo(secret, if (innerH > 0) innerH - sdNav.barPx else ViewGroup.LayoutParams.MATCH_PARENT)
    }
    private fun sizeTo(v: View, h: Int) {
        val lp = v.layoutParams as FrameLayout.LayoutParams
        if (lp.height != h) { lp.height = h; v.layoutParams = lp }
    }

    private fun updateNow() {
        if (walletPreviewing) return
        if (preview.isNotEmpty()) return
        // signed in and inside the app: its own pages show. Otherwise only the sign-in pages do.
        val inApp = native
        val covered = cover && !native
        // ── Live Dance ──
        val wantDance = inApp && isDance(path + search)
        if (wantDance) {
            danceOn = true
            dance.route(path + search)
            dance.setShown(true)
        } else if (danceOn) {
            danceOn = false
            dance.leave()
        }
        // ── Live Rooms ──
        if (::live.isInitialized) {
            val wantLive = inApp && isLive(path + search)
            if (wantLive) {
                liveOn = true
                live.route(path + search)
                live.setShown(true)
            } else if (liveOn) {
                liveOn = false
                live.leave()
            }
        }

        pages.freshOpen = lastMove != Router.Move.POP
        // a girl's Explore is her Go Online page: the bar has no Games button there and no join with Explore's panel
        val girl = GoOnlineMode.isGirl(this)
        pages.nav.girlExplore = girl
        pages.nav.girlOnline = girl && GoOnlineMode.online(this)
        pages.expertAccount = ::work.isInitialized && work.isExpert
        Perf.lap("updateNow: dance, live")
        val navTop = pages.update(inApp)
        Perf.lap("updateNow: pages.update")
        val p = path.trimEnd('/')
        val onExplore = p == "/explore"
        // Reconnect: which page (the web's SecretApp view)
        val tab = try { "x://x$search".toUri().getQueryParameter("tab") } catch (e: Exception) { null }
        val secretView = when (p) { "/secret-app" -> if (tab == "chat") "chat" else "home"; "/reconnect-map" -> "map"; else -> "" }
        val chatId = Regex("^/chat/([^/]+)$").find(p)?.groupValues?.get(1).orEmpty()
        val show = onExplore && inApp && !girl
        val showGirl = onExplore && inApp && girl
        val showSecret = secretView.isNotEmpty() && inApp
        // one chat: over the whole screen (no bar on that page)
        val showRoom = chatId.isNotEmpty() && inApp
        if (showRoom) room().open(chatId) else chatRoom?.close()
        Perf.lap("updateNow: chat open/close")
        chatRoom?.let { r -> if (showRoom != (r.isVisible)) r.visibility = if (showRoom) View.VISIBLE else View.GONE }
        // Explore ends where the bottom bar starts; the Reconnect pages end where their own bar starts
        sizeTo(explore, if (pages.navShown && navTop > 0) navTop else ViewGroup.LayoutParams.MATCH_PARENT)
        sizeTo(goOnline, if (pages.navShown && navTop > 0) navTop else ViewGroup.LayoutParams.MATCH_PARENT)
        // the Live Room page ends where the bar starts too (owner, 3 Dec 2026: the bar stays on all five bar pages); a room is full screen
        if (::live.isInitialized) sizeTo(live, if (pages.navShown && navTop > 0) navTop else ViewGroup.LayoutParams.MATCH_PARENT)
        sizeSecretPage()
        Perf.lap("updateNow: sizes")
        // (its own "open" state counts too: a page move may hold its view visible or hidden for a moment, and the
        // two must never be left disagreeing — that left Explore on screen with its bubbles stopped. While Explore
        // is open, every screen update also makes sure its bubbles are moving: setShown(true) again only checks that.)
        if (show || explore.isVisible || explore.isOn) explore.setShown(show)
        if (showGirl || goOnline.isVisible || goOnline.isOn) goOnline.setShown(showGirl)
        Perf.lap("updateNow: explore setShown")
        secret.setShown(showSecret, secretView.ifEmpty { secret.page }, search)
        Perf.lap("updateNow: reconnect setShown")
        if (secretView.isNotEmpty()) sdNav.current = secretView
        sdNav.visibility = if (showSecret) View.VISIBLE else View.GONE
        // the bar's grey runs on down under the phone's own button strip (it may draw over the padding there; owner, 21 Nov)
        sdBottom(showSecret)
        // the strip under the phone's status bar in the page's own top colour: no separate white strip (owner, 21 Nov)
        roomShown = showRoom
        if (showRoom) roomStrips() else {
            appBg.bottom = null
            // one look (23 Dec 2026): every page is white from the clock to the phone's buttons; only "Finding match…" is dark
            navStrip(if (showGirl) goOnline.bottomColor ?: One.PAGE else One.PAGE)
            pageStrip(if (showGirl) goOnline.topColor else One.PAGE)
        }
        nightStrips()   // a call screen is up: its dark bottom wins
        // native Wallet: full screen
        Perf.lap("updateNow: bars, strips")
        val showWallet = p == "/wallet" && inApp
        // opened afresh (a tap, not Back): the Wallet starts at its top on the tab its address asks for (owner, 19 Nov)
        wallet.setShown(showWallet, search.removePrefix("?"), fresh = lastMove != Router.Move.POP)
        Perf.lap("updateNow: wallet")
        if (!previewing) games.setRoute(path, inApp, false)
        Perf.lap("updateNow: games")
        // maintenance / announcement / blocked / error screens, "Never miss a call"
        if (::status.isInitialized && ::notify.isInitialized && ::rules.isInitialized) {
            status.update(path + search, Api.token.isNotEmpty(), covered)
            notify.update(pages.onHome && pages.home.isVisible, inApp)
            rules.update(pages.onHome && pages.home.isVisible, inApp)
        }
        Perf.lap("updateNow: status, notify, rules")
    }

    /** Test mode: a status screen or the notifications card with made-up data (no web page, no login). */
    private fun startMiscPreview(scene: String) {
        preview = "misc"
        watchFrames()
        val open = intent.getStringExtra("tf_open").orEmpty()
        val ready = Runnable { android.util.Log.i("TFDBG", "preview open $open") }
        // the status screens and the card over the native Home (made-up data), as members see them
        Demo.girl = intent.getBooleanExtra("tf_girl", false)
        root.post { pages.startPreview("home", "") }
        root.postDelayed({
            if (scene.startsWith("notify")) notify.startPreview(scene) else if (scene == "rules") rules.startPreview() else status.startPreview(scene)
            root.postDelayed(ready, 1200)
        }, 3000)
    }

    /** The Wallet's back arrow: the page before, or Home when the Wallet was the first page. */
    private fun walletBack() { if (!goBack()) navigate("/") }

    /** Keeps ?app=secret in the address when the Wallet switches (as the web page does). */
    private fun walletAddress(app: String) {
        if (!native || leaving || pathOnly(router.path) != "/wallet") return
        val u = try { "x://x/${router.search}".toUri() } catch (e: Exception) { return }
        val b = StringBuilder()
        fun add(k: String, v: String) { b.append(if (b.isEmpty()) "?" else "&").append(Uri.encode(k)).append("=").append(Uri.encode(v)) }
        var done = false
        for (k in u.queryParameterNames) {
            if (k == "app") { if (app == "secret") { add("app", "secret"); done = true } }
            else for (v in u.getQueryParameters(k)) add(k, v)
        }
        if (app == "secret" && !done) add("app", "secret")
        router.replaceSearch(b.toString())
    }

    /**
     * A Reconnect plan's payment page (only when online payments are switched on on the server): it opens in
     * the phone's browser, on top of the app; back in the app the Wallet reads the plan again.
     */
    private var checkoutOpen = false
    private fun openCheckout(url: String) {
        checkoutOpen = true
        if (!openBrowserTab(url)) { try { startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) } catch (e: Exception) { checkoutOpen = false; wallet.checkoutClosed() } }
    }

    /** Test mode: the native Wallet with made-up data (WalletDemo), no web page, no login. */
    private fun startWalletPreview(scene: String) {
        walletPreviewing = true
        watchFrames()
        wallet.source = WalletDemo(scene)
        wallet.setShown(true, if (scene.startsWith("secret")) "app=secret" else "")
        // (the strips the real app shows)
        pageStrip(One.PAGE); navStrip(One.PAGE)
        val open = intent.getStringExtra("tf_open").orEmpty()
        if (open.isNotEmpty()) root.postDelayed({ wallet.previewOpen(open) }, 2500)
    }

    /**
     * Test runs only: the page moves (PageFx) with made-up data — the same code as on the phone: every step
     * is a tap's call into the app's own history (Router), nothing else. The CI records the screen.
     */
    private var fxTest = false
    /**
     * Test builds only, test set "backtest" (1 Dec 2026, owner: "Back must work right everywhere"): the phone's Back on
     * every page, with made-up data. For each case the app starts on Home, opens the case's pages one after another,
     * then presses the phone's Back until it is on Home again (at most 4 times), and writes where every Back led
     * ("TFBACK" lines). A Back that stays on the same page, or lands on a page that was never open and is not one of the
     * fixed steps, is a PROBLEM.
     */
    private fun startBackTest() {
        fxTest = true
        Demo.on = true; DemoHome.on = true; DemoHome.dailyTaken = true
        Api.origin = "https://true-find.base44.app"; Api.appId = "demo"; Api.token = "demo"
        preview = ""
        native = true
        calls.enabled = true
        app.truefind.android.games.GameApi.demo = true
        fun say(s: String) = android.util.Log.i("TFBACK", s)
        fun here() = router.path + router.search
        val cases: List<Pair<String, List<String>>> = listOf(
            "Explore" to listOf("/explore"),
            "Open Chat" to listOf("/open-chat"),
            "Reconnect" to listOf("/chats"),
            "Games" to listOf("/games"),
            "Wallet" to listOf("/wallet"),
            "Profile" to listOf("/profile"),
            "Profile > Edit profile" to listOf("/profile", "/profile?edit=1"),
            "Profile > Settings" to listOf("/profile", "/profile?settings=1"),
            "Profile > Followers" to listOf("/profile", "/profile?people=followers"),
            "Dashboard" to listOf("/dashboard"),
            "Live Room" to listOf("/live"),
            "Live Dance" to listOf("/dance"),
            "Verification" to listOf("/register/verification"),
            "Explore > Wallet" to listOf("/explore", "/wallet"),
            "Reconnect > Wallet" to listOf("/chats", "/wallet"),
            "Open Chat > Wallet" to listOf("/open-chat", "/wallet"),
        )
        val step = 3200L
        var t = 6000L
        root.postDelayed({ say("start"); router.reset("/") }, 1500)
        cases.forEachIndexed { ci, (name, pages0) ->
            val n = ci + 1
            val seen = ArrayList<String>()
            root.postDelayed({ router.reset("/"); PageFx.finish(); seen.clear(); seen.add("/"); say("case $n $name: start at ${here()}") }, t)
            t += step
            for (p in pages0) {
                root.postDelayed({ navigate(p); root.postDelayed({ PageFx.finish(); seen.add(here()); say("case $n open $p -> at ${here()}") }, step - 400) }, t)
                t += step
            }
            for (b in 1..4) {
                root.postDelayed({
                    val before = here()
                    if (pathOnly(before) == "/" || pathOnly(before) == "/home") return@postDelayed
                    onBackPressedDispatcher.onBackPressed()
                    root.postDelayed({
                        PageFx.finish()
                        val after = here()
                        val problem = when {
                            isFinishing -> "PROBLEM the app closed"
                            after == before -> "PROBLEM Back stayed on the same page"
                            // the owner's fixed steps (17 Nov: Wallet → Recent → Explore → Home) may lead to a page not opened before
                            Router.stepAbove(pathOnly(before), before.substringAfter('?', "").let { q -> if (q.isEmpty()) "" else "?$q" }) == after -> "ok (his fixed step)"
                            seen.none { it == after || pathOnly(it) == pathOnly(after) } -> "PROBLEM landed on a page that was never open"
                            else -> "ok"
                        }
                        say("case $n back $b: $before -> $after  $problem")
                    }, step - 400)
                }, t)
                t += step
            }
        }
        root.postDelayed({ say("end") }, t + 1000)
    }

    /** test runs: which bar pages are on screen, kept ready off it ("parked") or not made / thrown away ("gone") */
    private fun pageStates(): String {
        fun st(v: View) = if (v.isVisible) "shown" else if (v is KeepPage && v.parked) (if (v.asleep) "asleep" else "parked") else "gone"
        return "home=${st(pages.home)} explore=${st(explore)} live=${st(live)} open=${st(pages.openChat)} recent=${st(pages.recent)}"
    }

    private fun startFxTest() {
        fxTest = true
        Perf.logTasks = true
        // every frame of every move goes to the log: its clock → how far along (held against FRND's measured frames)
        PageFx.trace = true
        Demo.on = true; DemoHome.on = true; DemoHome.dailyTaken = true
        Api.origin = "https://true-find.base44.app"; Api.appId = "demo"; Api.token = "demo"
        watchFrames()
        preview = ""
        fun say(what: String) = android.util.Log.i("TFDBG", "fx step $what")
        native = true
        calls.enabled = true
        // test set "switchacc" (23 Dec 2026): one member signs out, another signs in while the app stays open → the app must
        // open afresh. Both sign-ins are made up and the test phone's internet is off: no server is asked.
        if (intent.getBooleanExtra("tf_fx_switch", false)) {
            fun madeUp(id: String): String = "x." + android.util.Base64.encodeToString(JSONObject().put("sub", id).toString().toByteArray(),
                android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING) + ".x"
            root.postDelayed({ Demo.on = false; Api.token = madeUp("member-a"); say("switch: ${ReadCache.account()} signs out"); leaving = true; finishSignOut("/welcome") }, 6000)
            root.postDelayed({
                Auth.take(this, JSONObject().put("access_token", madeUp("member-b")).put("refresh_token", "r").put("expires_in", 3600).put("user", JSONObject().put("id", "member-b")))
                say("switch: ${ReadCache.account()} signs in")
                signedIn("/")
            }, 11_000)
            return
        }
        // test set "liveroom" (owner, 23 Dec 2026: "लाइव हैंग हो रहा है … ये रिपोर्ट निकालनी है"): very busy Live rooms with made-up
        // people (LiveDemo: 300 texts a minute, gifts, Super Chats), watched, swiped through, then hosted; every slow piece
        // of work is in the log
        if (intent.getBooleanExtra("tf_fx_live_room", false)) {
            LiveDemo.start()
            var t = 2000L
            fun step(what: String, stay: Long, act: () -> Unit) {
                root.postDelayed({ say("liveroom $what"); act() }, t)
                // (words cut or on top of each other: looked at twice while the page stays)
                for (k in listOf(3500L, 5500L)) root.postDelayed({ CutWords.scan(window.decorView, "live $what") }, t + k)
                t += stay
            }
            step("0 Home", 7000) { say("start"); router.reset("/") }
            step("1 the Live page", 9000) { PageFx.barTap(); navigate("/live") }
            step("2 a busy room", 34_000) { navigate("/live/" + LiveDemo.ROOM) }
            step("3 the gifts", 8000) { live.previewOpen("gifts") }
            step("4 back to the room", 6000) { onBackPressedDispatcher.onBackPressed() }
            step("5 swiped to the next lives", 28_000) { }
            step("6 back to the Live page", 7000) { onBackPressedDispatcher.onBackPressed() }
            step("7 my own room", 40_000) { navigate("/live/" + LiveDemo.MINE) }
            step("8 the Join list", 9000) { live.previewOpen("wish") }
            step("14 the camera page", 9000) { router.reset("/"); navigate("/live"); root.postDelayed({ LiveSheets.goLive(live) }, 900) }
            step("15 Edit details", 8000) { live.previewOpen("edit") }
            step("19 a dance on the camera page", 7000) { live.sheets.close(); live.previewOpen("dance") }
            step("20 Edit a dance", 7000) { live.previewOpen("edit") }
            step("21 the camera page again", 6000) { router.reset("/"); navigate("/live"); root.postDelayed({ LiveSheets.goLive(live) }, 900) }
            step("16 the count", 12_000) { live.sheets.close(); root.postDelayed({ live.previewOpen("count") }, 1500) }
            step("17 my live, just started", 9000) { }
            step("18 after Finish", 9000) { live.previewOpen("finish") }
            step("9 a plain live (the dark room, as before)", 9000) { router.reset("/"); navigate("/live/demo-live-2") }
            step("10 a dance battle", 34_000) { router.reset("/"); navigate("/dance/" + LiveDemo.DANCE) }
            step("10b the dance list", 9000) { router.reset("/"); navigate("/dance") }
            step("10c Go Live Dance", 9000) { live.previewOpen("goLiveDance") }
            step("10d a dance to pay for", 9000) { live.sheets.close(); router.reset("/"); navigate("/dance/demo-dance-9") }
            step("10e a solo dance", 9000) { router.reset("/"); navigate("/dance/demo-dance-2") }
            step("10f two dancers and a host", 9000) { router.reset("/"); navigate("/dance/demo-dance-3") }
            step("10g five against five", 9000) { router.reset("/"); navigate("/dance/demo-dance-4") }
            step("11 no one live", 9000) { LiveDemo.empty = true; router.reset("/"); LiveHomePage.wanted = "live"; navigate("/live"); live.loadHome() }
            step("12 no one singing", 9000) { router.reset("/"); LiveHomePage.wanted = "sing"; navigate("/live") }
            step("13 the dance list", 9000) { router.reset("/"); LiveHomePage.wanted = "dance"; navigate("/live") }
            root.postDelayed({
                Perf.report(this).lines().forEach { say("perf| $it") }
                say("liveroom end: ${LiveDemo.sent} texts, gifts and Super Chats came in")
            }, t)
            return
        }
        // each move stops part of the way (45 %) for a picture ("fx frozen N"), then ends 9 s later (steps 24 s apart:
        // the test phone takes several seconds per picture)
        // test sets "fx" (steps 1–6) and "fx2" (7–11) each on their own test phone: the emulator tends to stop
        // after ~4 minutes, so each half is short. Every step starts from Home.
        val from = intent.getIntExtra("tf_fx_from", 1)
        val to = intent.getIntExtra("tf_fx_to", 11)
        // (the games list with made-up answers, for the Games button's steps)
        if (to >= 12) app.truefind.android.games.GameApi.demo = true
        fun frozenStep(k: Int, what: String, act: () -> Unit) {
            say("$k $what")
            PageFx.freezeAt = 0.45f
            act()
            root.postDelayed({ say("frozen $k"); }, 3000)
            root.postDelayed({ PageFx.finish(); say("now $k: ${router.path}${router.search} (page ${router.idx}) · ${pageStates()}"); say("done $k") }, 12000)
        }
        val list: List<Pair<String, () -> Unit>> = listOf(
            "Home -> Explore (tab)" to { navigate("/explore") },
            "Explore -> Home (tab back)" to { navigate("/") },
            "Home -> Profile (open)" to { navigate("/profile") },
            "Profile -> Home (back)" to { goBack() },
            "Home -> Wallet (open)" to { navigate("/wallet", JSONObject().put(Router.TAB, true)) },
            "Wallet -> Recent (back: the fixed step above the Wallet)" to { goBack() },
            "Recent -> Home (tab)" to { navigate("/") },
            "Home -> Recent (tab)" to { navigate("/chats") },
            "Recent -> Reconnect (open)" to { navigate("/secret-app") },
            "Reconnect Home -> Map (its own tab)" to { navigate("/reconnect-map") },
            "Reconnect -> Recent (back, two pages)" to { goBack(2) },
            // test set "gamesfab" (12–15): the round Games button above the bar — its tap, the circle, Back, and on Explore
            "Home -> Games (round Games button: the circle)" to { pages.nav.tapGames() },
            "Games -> Home (back)" to { goBack() },
            "Home -> Explore (tab: the button rises above Voice / Video / Random)" to { navigate("/explore") },
            "Explore -> Games (round Games button: the circle)" to { pages.nav.tapGames() },
            // test set "barfx" (16–19, owner 3 Dec 2026): all five bar pages keep the bar and slide side by side; Back as on Go Online
            "Home -> Live (bar tap: the row slides, Explore passes by, the bar stays)" to { PageFx.barTap(); navigate("/live") },
            "Live -> Open Chat (bar tap: side by side, the bar stays)" to { PageFx.barTap(); navigate("/open-chat") },
            "Expert Talk -> Live (back: the row slides back)" to { goBack() },
            "Live -> Home (back: the row slides back, Explore passes by)" to { goBack() },
            // test set "barfx2" (16–23, owner 3 Dec 2026, "heavy"): the same, then Live and Expert Talk again from the bar — both
            // must still be there, kept ready off the screen ("parked"), not made again — and the slide the other way round
            "Home -> Open Chat (bar tap: Explore and Live pass by)" to { PageFx.barTap(); navigate("/open-chat") },
            "Expert Talk -> Reconnect (bar tap)" to { PageFx.barTap(); navigate("/chats") },
            "Reconnect -> Live (bar tap, the other way: Expert Talk passes by)" to { PageFx.barTap(); navigate("/live") },
            "Live -> Home (bar tap, the other way: Explore passes by)" to { PageFx.barTap(); navigate("/") },
        )
        root.postDelayed({
            say("start"); router.reset("/")
            // the second half starts where the first half ends (on Recent), without a move
            if (from in 7..11 && !intent.getBooleanExtra("tf_fx_live", false)) { navigate("/chats"); PageFx.finish() }
        }, 1500)
        // test set "barstress" (owner, 3 Dec 2026: "no frame may ever stop — test it in depth"): real finger taps on the
        // bottom bar, both ways, quickly one after another, and the phone's Back in between — each must end on the right
        // page with the others kept ready; the log gets each move's numbers and the full page speed report at the end
        // test set "chatfx" (owner, 8 Dec 2026: opening a chat the second time stopped half way in for half a second):
        // Reconnect's list → a chat → Back, eight times, the moves running freely; every main-thread task over 16 ms is
        // written to the log with its name (Perf.logTasks), and each move's frames (PageFx.trace)
        // test set "audit" (owner, 8 Dec 2026: "open every single thing — chat, sending a message, profile, settings, log
        // out, log in — nothing may hang"): the whole app walked through, one step every few seconds; every piece of
        // main-thread work of 40 ms and more is written to the log by name (Perf.logTasks), after the step's own line
        // test set "scale" (owner, 8 Dec 2026: "if 5,000, 10,000, 50,000, 1 lakh people come online, when will the app
        // hang?"): the server never sends more than 500 people on Explore, 200 on Home or 200 chats on Reconnect, so from
        // about a thousand online on the phone gets the same full lists as at a lakh (DemoCrowd). Each page is shown with a
        // small crowd (40) and then with the full lists and asked again several times while on the screen; every answer's
        // main-thread time goes to the log ("took N ms: answer of …"), and every main-thread task of 40 ms and more
        // test (owner, 9 Dec 2026: a Live room stood still after coming back from the recent apps): the real screen opens a
        // room (the test's pretend server answers Live) and the device test puts the app away and back again and again
        // test walk "homeidle" (owner, 10 Dec 2026, his phone's speed report): Home with people live in the Live box, left
        // alone for 20 s, then scrolled by the test script for ~12 s — how often Home is asked to draw, frames, report
        if (intent.getBooleanExtra("tf_fx_homeidle", false)) {
            Demo.liveHome = true; Demo.liveCrowd = true
            root.postDelayed({ say("start"); router.reset("/") }, 1500)
            // (later: the Speed check runs here, as it runs on the owner's phone from Settings)
            root.postDelayed({
                say("homeidle rest")
                SpeedCheck.run(this, pages.home) { say("homeidle scroll"); root.postDelayed({ say("homeidle end") }, 1000) }
            }, 14_000)
            return
        }
        if (intent.getBooleanExtra("tf_fx_away", false)) {
            root.postDelayed({ say("start"); router.reset("/") }, 1500)
            val room = intent.getStringExtra("tf_fx_room") ?: "/live/v1"
            if (room != "/") root.postDelayed({ navigate(room); say("away room open") }, 4500)
            return
        }
        if (intent.getBooleanExtra("tf_fx_scale", false)) {
            Perf.logAnswers = true
            val big = 100_000
            val steps: List<Pair<String, () -> Unit>> = listOf(
                "crowd 40: bar Explore" to { DemoCrowd.crowd = 40; PageFx.barTap(); navigate("/explore") },
                "crowd 40: Explore asks again" to { explore.load() },
                "crowd 40: Explore asks again" to { explore.load() },
                "crowd 1 lakh: Explore asks again (500 people)" to { DemoCrowd.crowd = big; explore.load() },
                "crowd 1 lakh: Explore asks again" to { explore.load() },
                "crowd 1 lakh: Explore asks again" to { explore.load() },
                "crowd 40: bar Home" to { DemoCrowd.crowd = 40; PageFx.barTap(); navigate("/") },
                "crowd 40: Home asks again" to { pages.home.previewData() },
                "crowd 40: Home asks again" to { pages.home.previewData() },
                "crowd 1 lakh: Home asks again (200 people)" to { DemoCrowd.crowd = big; pages.home.previewData() },
                "crowd 1 lakh: Home asks again" to { pages.home.previewData() },
                "crowd 1 lakh: Home asks again" to { pages.home.previewData() },
                "crowd 40: bar Reconnect" to { DemoCrowd.crowd = 40; PageFx.barTap(); navigate("/chats") },
                "crowd 40: Reconnect asks again" to { pages.recent.load() },
                "crowd 40: Reconnect asks again" to { pages.recent.load() },
                "crowd 1 lakh: Reconnect asks again (200 chats)" to { DemoCrowd.crowd = big; pages.recent.load() },
                "crowd 1 lakh: Reconnect asks again" to { pages.recent.load() },
                "crowd 1 lakh: Reconnect asks again" to { pages.recent.load() },
                "crowd 1 lakh: Reconnect flung down the list" to { pages.recent.flingTest(1) },
                "crowd 1 lakh: Reconnect flung up again" to { pages.recent.flingTest(-1) },
                "crowd 1 lakh: bar Explore" to { PageFx.barTap(); navigate("/explore") },
                "crowd 1 lakh: bar Home" to { PageFx.barTap(); navigate("/") },
                "crowd 1 lakh: bar Reconnect" to { PageFx.barTap(); navigate("/chats") },
                "crowd 1 lakh: bar Home" to { PageFx.barTap(); navigate("/") },
                // (owner, 24 Dec 2026: a request's Reconnect opens that very person's chat, Reject takes only its own card)
                "requests: Reconnect's list" to { DemoCrowd.crowd = 0; PageFx.barTap(); navigate("/chats") },
                "requests: Reconnect with the first" to { pages.recent.previewOpen("reconnect") },
                "requests: her chat is open" to { },
                "requests: a tea gift" to { chatRoom?.preview("giftsend", -1) },
                "requests: back to the list" to { goBack() },
                "requests: Reject the next" to { pages.recent.previewOpen("reject") },
                "requests: one card left" to { },
            )
            var t = 9000L
            steps.forEachIndexed { k, (name, act) ->
                root.postDelayed({ say("scale ${k + 1} $name (at ${router.path})"); act() }, t)
                t += 3600L
            }
            root.postDelayed({ Perf.report(this).lines().forEach { say("perf| $it") }; say("scale end") }, t + 1000L)
            return
        }
        if (intent.getBooleanExtra("tf_fx_appwalk", false)) {
            // (the test emulator draws in software: with the decorations still it keeps up)
            SpeedCheck.still = true
            root.postDelayed({ say("start"); appWalk() }, 6000)
            root.postDelayed({ say("appwalk end") }, 6000L + 150_000L)
            return
        }
        if (intent.getBooleanExtra("tf_fx_audit", false)) {
            val steps: List<Pair<String, () -> Unit>> = listOf(
                "bar Explore" to { PageFx.barTap(); navigate("/explore") },
                "bar Live" to { PageFx.barTap(); navigate("/live") },
                "bar Open Chat" to { PageFx.barTap(); navigate("/open-chat") },
                "bar Reconnect" to { PageFx.barTap(); navigate("/chats") },
                "chat open" to { navigate("/chat/m1") },
                "chat send a message" to { chatRoom?.preview("say", -1) },
                "chat send another" to { chatRoom?.preview("say", -1) },
                "chat emoji tray" to { chatRoom?.preview("emoji", -1) },
                "chat GIF tray" to { chatRoom?.preview("gif", -1) },
                "chat back to the list" to { goBack() },
                "Reconnect map" to { navigate("/reconnect-map") },
                "map back" to { goBack() },
                "bar Home" to { PageFx.barTap(); navigate("/") },
                "Wallet" to { navigate("/wallet") },
                "Wallet back" to { goBack() },
                "Profile" to { navigate("/profile") },
                "Edit profile" to { navigate("/profile?edit=1") },
                "Edit profile back" to { goBack() },
                "Settings" to { navigate("/profile?settings=1") },
                "Settings > Notifications" to { navigate("/profile?settings=notifications") },
                "Settings > Privacy" to { navigate("/profile?settings=privacy") },
                "Settings > Blocked" to { navigate("/profile?settings=blocked") },
                "Settings > Memberships" to { navigate("/profile?settings=memberships") },
                "Settings > Verification" to { navigate("/profile?settings=verification") },
                "Settings > Apply" to { navigate("/profile?settings=apply") },
                "Followers" to { navigate("/profile?people=followers") },
                "another member's profile" to { pages.profile.previewOpen("member") },
                // (as a tapped notification opens it, with the member's profile still open: the profile must go, 23 Dec 2026)
                "Dashboard" to { router.reset("/"); pushOpen(Intent().putExtra(Push.EXTRA_URL, "/dashboard"), false) },
                "Verification" to { navigate("/register/verification") },
                "Games" to { router.reset("/"); navigate("/games") },
                "Heart Chase" to { navigate("/games/heart-chase") },
                "Mood Changer" to { router.reset("/games"); navigate("/games/mood-changer") },
                "Live Dance" to { router.reset("/"); navigate("/dance") },
                "Home again" to { router.reset("/") },
                // logging out ends on the sign-in pages; the test shows them with made-up answers (no real server)
                "log out: the sign-in page" to {
                    app.truefind.android.login.LoginApi.demo = app.truefind.android.login.LoginDemo::answer
                    app.truefind.android.login.LoginDemo.scene = "welcome-phone-demo"
                    showLogin("/welcome")
                },
                "log in: phone number" to { login.startPreview("welcome-phone-demo", "") },
                "log in: the code" to { login.startPreview("welcome-verify-demo", "") },
                "log in: gender" to { login.startPreview("welcome-gender", "") },
                "log in: profile" to { login.startPreview("welcome-profile", "") },
            )
            var t = 9000L
            steps.forEachIndexed { k, (name, act) ->
                root.postDelayed({ say("audit ${k + 1} $name (at ${router.path}${router.search})"); act() }, t)
                // (words cut or on top of each other: looked at twice, when the page has come to rest)
                root.postDelayed({ CutWords.scan(window.decorView, "walk ${k + 1} $name") }, t + 2300L)
                root.postDelayed({ CutWords.scan(window.decorView, "walk ${k + 1} $name") }, t + 3300L)
                t += 3600L
            }
            root.postDelayed({ Perf.report(this).lines().forEach { say("perf| $it") }; say("audit end") }, t + 1000L)
            // then the whole-app check runs once on the test phone too (does it get through every page?)
            if (intent.getBooleanExtra("tf_fx_appwalk", false)) {
                root.postDelayed({ say("appwalk start"); router.reset("/"); SpeedCheck.still = true; appWalk() }, t + 3000L)
                root.postDelayed({ say("appwalk end") }, t + 3000L + 140_000L)
            }
            return
        }
        if (intent.getBooleanExtra("tf_fx_chat", false)) {
            Demo.bigChat = true
            // as on a real phone that has opened this chat before: 120 of its messages are kept (ChatCache) and show at once
            run {
                val now = System.currentTimeMillis()
                val iso = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", java.util.Locale.US)
                val list = (0 until 120).map { k ->
                    val mine = k % 3 == 0
                    JSONObject().put("id", "seed-$k").put("match_id", "m1").put("from_user_id", if (mine) "demo-me" else "demo-other")
                        .put("to_user_id", if (mine) "demo-other" else "demo-me").put("kind", "text")
                        .put("text", if (k % 9 == 0) "😂😂" else if (k % 11 == 0) "❤️" else "Message ${k + 1}: aaj kya kiya? Kal milte hain")
                        .put("created_date", iso.format(java.util.Date(now - (120 - k) * 9 * 60_000L))).put("read", true)
                }
                ChatCache.setMe("demo-me")
                ChatCache.putMessages("m1", list)
            }
            var t = 6000L
            root.postDelayed({ PageFx.barTap(); navigate("/chats") }, t); t += 4000L
            for (k in 1..8) {
                root.postDelayed({ say("chat open $k (at ${router.path})"); navigate("/chat/m1") }, t)
                root.postDelayed({ say("chat open $k done: ${router.path}") }, t + 2500L)
                t += 3500L
                root.postDelayed({ say("chat back $k"); goBack() }, t)
                t += 3000L
            }
            root.postDelayed({ Perf.report(this).lines().forEach { say("perf| $it") }; say("chat end") }, t)
            return
        }
        if (intent.getBooleanExtra("tf_fx_bar", false)) {
            val seq = listOf("live", "open", "recent", "open", "live", "explore", "home", "recent", "home", "open",
                "BACK", "BACK", "live", "home", "explore", "live", "open", "recent", "BACK", "BACK", "BACK", "explore", "home")
            var t = 7000L
            // a second tap in the middle of a slide (owner, 7 Dec 2026: exactly FRND): Home → Reconnect, and while the row is
            // still sliding, Explore — the row must go on from where it stands (the log's "row … at"), not start again
            root.postDelayed({
                say("bar cut 1 recent (at ${router.path})")
                PageFx.barTap(); navigate("/chats")
                // … and on the third frame of that slide, the tap on Explore
                var seen = 0
                val watch = object : Runnable {
                    override fun run() {
                        if (PageFx.running) seen++
                        if (seen >= 3) { say("bar cut 2 explore (at ${router.path}) moving=${PageFx.running}"); PageFx.barTap(); navigate("/explore") }
                        else root.postDelayed(this, 8)
                    }
                }
                root.postDelayed(watch, 8)
            }, t)
            root.postDelayed({ say("bar cut done: at=${router.path} moving=${PageFx.running} · ${pageStates()}"); pages.nav.testTap("home") }, t + 2600)
            t += 5200L
            seq.forEachIndexed { i, k ->
                root.postDelayed({
                    say("bar ${i + 1} $k (at ${router.path})")
                    if (k == "BACK") onBackPressedDispatcher.onBackPressed() else pages.nav.testTap(k)
                }, t)
                root.postDelayed({
                    say("bar done ${i + 1}: at=${router.path} moving=${PageFx.running} · ${pageStates()}")
                    say("perf| ${Perf.lastMove()}")
                }, t + 2200)
                t += 2600L
            }
            // then Reconnect, left alone for a few seconds: what still draws by itself shows in the report (3 Dec 2026)
            root.postDelayed({ say("bar idle recent (at ${router.path})"); pages.nav.testTap("recent") }, t)
            root.postDelayed({ Perf.report(this).lines().forEach { say("perf| $it") }; say("barstress end") }, t + 9000)
            return
        }
        // test set "fx3": the moves running freely — each must end on the right page with the pages it left
        // kept ready ("parked"); the log gets one TFFX line per move and where the app's history stands
        if (intent.getBooleanExtra("tf_fx_live", false)) {
            fun state(v: View) = if (v.isVisible) "shown" else if (v is KeepPage && v.parked) (if (v.asleep) "asleep" else "parked") else "gone"
            val live: List<Pair<String, () -> Unit>> = listOf(
                "Home -> Explore" to { navigate("/explore") },
                "Explore -> Home" to { navigate("/") },
                "Home -> Wallet (open)" to { navigate("/wallet", JSONObject().put(Router.TAB, true)) },
                "Wallet -> Recent (back)" to { goBack() },
                "Recent -> Home (back: Explore is the step above Recent, then Home)" to { goBack(); goBack() },
                "Home -> Recent (Explore passes by)" to { navigate("/chats") },
            )
            var t = 8000L
            live.forEachIndexed { i, (what, act) ->
                root.postDelayed({ say("live ${i + 1} $what"); act() }, t)
                root.postDelayed({
                    say("live done ${i + 1}: at=${router.path}${router.search} page=${router.idx} moving=${PageFx.running} home=${state(pages.home)} explore=${state(explore)} recent=${state(pages.recent)} wallet=${state(wallet)} " +
                        "x=${pages.home.translationX.toInt()},${explore.translationX.toInt()},${pages.recent.translationX.toInt()},${wallet.translationX.toInt()}")
                    say("perf| ${Perf.lastMove()}")
                }, t + 4500)
                t += 8000L
            }
            root.postDelayed({ Perf.report(this).lines().forEach { say("perf| $it") }; say("end") }, t)
            return
        }
        var at = 6000L
        for (k in from..to.coerceAtMost(list.size)) {
            val (what, act) = list[k - 1]
            root.postDelayed({ frozenStep(k, what, act) }, at)
            at += 24000L
        }
        root.postDelayed({ Perf.report(this).lines().forEach { say("perf| $it") }; say("end") }, at)
    }

    /** test pictures (owner, 7 Dec 2026 — Reconnect paid with coins): the made-up bought / free coins, today's free chats used up */
    private fun demoCoins() {
        Demo.coinsPaid = intent.getIntExtra("tf_coins", 200)
        Demo.coinsFree = intent.getIntExtra("tf_free", 10)
        Demo.freeLimit = intent.getBooleanExtra("tf_freelimit", false)
        Demo.homeChat = intent.getBooleanExtra("tf_homechat", false)
    }

    private fun startPreview() {
        if (preview == "fx") { startFxTest(); return }
        if (preview == "backtest") { startBackTest(); return }
        if (preview.startsWith("home") || preview.startsWith("nav") || preview.startsWith("profile") || preview.startsWith("builder") || preview.startsWith("verify") ||
            preview.startsWith("et") || preview.startsWith("oc") || preview.startsWith("dash") || preview.startsWith("earn") || preview.startsWith("recent")) {
            Demo.liveCrowd = intent.getBooleanExtra("tf_live_crowd", false)   // (speed test: 24 rooms of each kind)
            Demo.liveHome = intent.getBooleanExtra("tf_live_home", false)   // (test: people live now on Home, 22 Dec 2026)
            Demo.girl = intent.getBooleanExtra("tf_girl", false)
            Demo.admin = intent.getBooleanExtra("tf_admin_role", false)
            Showcase.test = intent.getBooleanExtra("tf_showcase", false)
            if (intent.getBooleanExtra("tf_daily_taken", false)) DemoHome.dailyTaken = true   // (test: today's coins collected → the Share strip)
            Demo.premium = intent.getBooleanExtra("tf_premium", false)
            Demo.noChats = intent.getBooleanExtra("tf_nochats", false)
            DemoHome.photoCount = intent.getIntExtra("tf_photos", -1)   // (test: how many photos the made-up profile has)
            DemoHome.reelCount = intent.getIntExtra("tf_reels", -1)     // (test: how many reels it has; -1: one)
            DemoHome.shop12 = intent.getBooleanExtra("tf_shop12", false)   // (test: 12 tiles in the Templates shop, 8 Dec 2026)
            DemoHome.memberRing = intent.getStringExtra("tf_memberring").orEmpty()   // (test: the opened member's ring, 8 Dec 2026)
            DemoHome.myRing = intent.getStringExtra("tf_myring").orEmpty()   // (test: my own bought ring on Home's photo, 8 Dec 2026)
            demoCoins()
            watchFrames()
            // test pictures / test film of the round Games button's opening (owner, 1 Dec): "games-intro-<ms>" = Home, then the
            // opening stopped at that time; "games-intro-film" = the opening one frame at a time (filmGamesIntro)
            val intro = intent.getStringExtra("tf_open").orEmpty().takeIf { preview.startsWith("home") && it.startsWith("games-intro-") }
            if (intro != null) {
                root.post { pages.startPreview(preview, ""); pageStrip(One.PAGE) }
                root.postDelayed({
                    GameApi.demo = true
                    val gi = gamesIntroOver(window.decorView as ViewGroup, open = {
                        games.setRoute("/games", true, false); games.visibility = View.VISIBLE
                        pages.home.visibility = View.GONE; pages.nav.visibility = View.GONE
                        pageStrip(T36.BG)
                    }, ended = { })
                    val c = pages.nav.gamesCentre()
                    val at = IntArray(2); root.getLocationInWindow(at)
                    gi.film(at[0] + c.x, at[1] + c.y)
                    if (intro == "games-intro-film") { filmGamesIntro(gi); return@postDelayed }
                    val ms = intro.removePrefix("games-intro-").toFloatOrNull() ?: 900f
                    // the page needs a moment to lay out after it opens: the steps before 480 ms first, the rest a little later
                    gi.filmTo(minOf(ms, 470f))
                    root.postDelayed({
                        if (ms > 470f) gi.filmTo(minOf(ms, 1440f))
                        root.postDelayed({
                            if (ms > 1440f) gi.filmTo(ms)
                            android.util.Log.i("TFDBG", "preview open games intro $ms")
                        }, 1500)
                    }, 2500)
                }, 4000)
                return
            }
            root.post {
                val open = intent.getStringExtra("tf_open").orEmpty()
                pages.startPreview(preview, open)
                pageStrip(One.PAGE)
            }
            return
        }
        Demo.on = true
        Demo.premium = intent.getBooleanExtra("tf_premium", false)
        Demo.girl = intent.getBooleanExtra("tf_girl", false)
        Demo.noBlur = intent.getBooleanExtra("tf_noblur", false)
        Demo.noChats = intent.getBooleanExtra("tf_nochats", false)
        demoCoins()
        Demo.notJoined = intent.getBooleanExtra("tf_notjoined", false)
        Demo.tfChat = intent.getBooleanExtra("tf_tfchat", false)
        intent.getStringExtra("tf_lite")?.let { Lite.forceForTests(it == "1") }
        intent.getStringExtra("tf_mapoff")?.let { GlobeMap.testOff = it.split(",").filter { s -> s.isNotBlank() }.toSet() }
        if (intent.getBooleanExtra("tf_mapcheck", false)) GlobeMap.testCheck = true
        watchFrames()
        val open = intent.getStringExtra("tf_open").orEmpty()
        // one chat (/chat/:id): the whole screen
        if (preview == "chatroom") {
            val r = room()
            r.visibility = View.VISIBLE
            r.open(intent.getStringExtra("tf_chat") ?: "m1")
            roomShown = true; roomStrips()
            if (open.isNotEmpty()) root.postDelayed({ r.preview(open) }, 1500)
            return
        }
        // a girl's Explore, the Go Online page (owner, 2 Dec 2026): tf_open = on (the online page) · off · empty ·
        // auto (2 calls not connected) · short (2 calls she ended within 10 s) · pressed · bonus · money(-help / -bottom) ·
        // withdraw(-typed / -more / -done) · history · history-tx · voice-ask · voice · face-ask / -pending / -rejected
        if (preview == "goonline") {
            Demo.girl = true
            val scene = open.ifEmpty { "on" }
            val pageScene = scene == "pressed" || scene == "collect" || scene == "bonus" || listOf("money", "withdraw", "history", "voice", "face").any { scene.startsWith(it) }
            GoOnlineDemo.active = true
            GoOnlineDemo.voiceScene = scene.startsWith("voice")
            // face-ask · face-pending · face-rejected: a Creator by voice whose face check is not approved yet (15 Dec 2026)
            GoOnlineDemo.faceScene = if (scene.startsWith("face")) scene.removePrefix("face-") else ""
            GoOnlineDemo.scene = if (pageScene) "off" else scene
            pages.nav.visibility = View.VISIBLE; pages.nav.girlExplore = true; pages.nav.girlOnline = scene == "on"; pages.nav.current = "explore"; pages.nav.seamless = false
            // (the strips follow "Finding match…" here without a page move)
            goOnline.onFinding = { root.post { if (!isDestroyed) { pageStrip(goOnline.topColor); navStrip(goOnline.bottomColor ?: Color.WHITE) } } }
            goOnline.startPreview(if (pageScene) scene else "")
            root.post { val innerH = root.height - root.paddingTop - root.paddingBottom; if (innerH > 0) sizeTo(goOnline, innerH - pages.nav.barPx) }
            pageStrip(goOnline.topColor)
            root.postDelayed({ android.util.Log.i("TFDBG", "preview open goonline $scene") }, 3500)
            return
        }
        val screen = if (preview.startsWith("secret")) secret else explore
        val lp = screen.layoutParams as FrameLayout.LayoutParams
        lp.height = (resources.displayMetrics.heightPixels - 90 * resources.displayMetrics.density).toInt()
        screen.layoutParams = lp
        val view = when (preview) { "secret-map" -> "map"; "secret-chat" -> "chat"; else -> "home" }
        if (screen === explore) {
            explore.setShown(true)
            // the bottom bar under Explore too, as in the app (its Explore tab joins the Voice / Video / Random panel)
            pages.nav.visibility = View.VISIBLE; pages.nav.current = "explore"; pages.nav.seamless = false
            root.post { val innerH = root.height - root.paddingTop - root.paddingBottom; if (innerH > 0) sizeTo(explore, innerH - pages.nav.barPx) }
        } else {
            secret.setShown(true, view, "")
            // Reconnect's own bar under its pages, as in the app
            sdNav.current = view; sdNav.visibility = View.VISIBLE
            sdBottom(true)
            navStrip(One.PAGE)
            pageStrip(One.PAGE)
            root.post { sizeSecretPage() }
        }
        if (open.isNotEmpty()) root.postDelayed({ secret.previewOpen(open) }, 3500)
    }

    /** Test mode: a call screen (or the incoming call / the Return pill) with made-up data, no web page, no login. */
    private fun startCallPreview(scene: String) {
        callPreview = scene
        Demo.on = true
        Demo.girl = intent.getBooleanExtra("tf_girl", false)
        watchFrames()
        val open = intent.getStringExtra("tf_open").orEmpty()
        root.post {
            if (scene == "pill") {
                // "Call in progress · Return" over the native Home
                pages.startPreview("home", "")
                calls.preview("pill", "", Demo.girl)
                pages.previewPill()
            } else calls.preview(scene, open, Demo.girl)
            android.util.Log.i("TFDBG", "preview open call $scene $open")
        }
    }

    /** test runs only: write slow frames (and a count every 2 s) to the log, to see where time goes */
    private fun watchFrames() {
        val t = android.os.HandlerThread("tf-frames").apply { start() }
        var frames = 0; var slow = 0; var worst = 0L
        val ms = { m: android.view.FrameMetrics, k: Int -> m.getMetric(k) / 1_000_000 }
        window.addOnFrameMetricsAvailableListener({ _, m, _ ->
            frames++
            val total = ms(m, android.view.FrameMetrics.TOTAL_DURATION)
            if (total > worst) worst = total
            if (total > 100) {
                slow++
                val gpu = if (android.os.Build.VERSION.SDK_INT >= 31) ms(m, android.view.FrameMetrics.GPU_DURATION) else -1
                android.util.Log.i("TFDBG", "slow frame #$frames total=${total}ms anim=${ms(m, android.view.FrameMetrics.ANIMATION_DURATION)} layout=${ms(m, android.view.FrameMetrics.LAYOUT_MEASURE_DURATION)} draw=${ms(m, android.view.FrameMetrics.DRAW_DURATION)} sync=${ms(m, android.view.FrameMetrics.SYNC_DURATION)} issue=${ms(m, android.view.FrameMetrics.COMMAND_ISSUE_DURATION)} swap=${ms(m, android.view.FrameMetrics.SWAP_BUFFERS_DURATION)} gpu=$gpu")
            }
        }, android.os.Handler(t.looper))
        val scene = listOf("tf_preview", "tf_login", "tf_misc", "tf_call", "tf_wallet", "tf_open", "tf_chat").mapNotNull { intent.getStringExtra(it)?.ifEmpty { null } }.joinToString("/")
        val tick = object : Runnable { override fun run() {
            android.util.Log.i("TFDBG", "frames so far $frames (slow >100ms: $slow, worst ${worst}ms)")
            if (scene.isNotEmpty() && !fxTest) CutWords.scan(window.decorView, scene)
            root.postDelayed(this, 2000)
        } }
        root.postDelayed(tick, 2000)
    }

    private var previewing = false

    /** Test mode: the games with made-up answers (GamesDemo), no web page, no login. */
    private fun startGamesPreview(scene: String) {
        previewing = true
        GameApi.demo = true
        GamesDemo.scene = scene
        GamesDemo.girl = intent.getBooleanExtra("tf_girl", false)
        val path = when {
            scene.startsWith("hc") -> "/games/heart-chase"
            scene.startsWith("mc") -> "/games/mood-changer"
            scene.startsWith("cm") -> "/games/clue-me"
            else -> "/games"
        }
        games.setRoute(path, true, false)
        val open = intent.getStringExtra("tf_open").orEmpty()
        if (open.isNotEmpty()) root.postDelayed({ games.open(open) }, 2500)
        // the test phone loads the games' voice engine once (no call), see GameVoice.selfCheck
        if (scene == "voice-check") root.postDelayed({ android.util.Log.i("TFVOICE", app.truefind.android.games.GameVoice.selfCheck(this)) }, 1500)
    }

    /**
     * Test builds, Settings → "Page move speed": every page move takes 1 / 1.25 / 1.5 / 2 times as long, kept on
     * this phone. For the owner to find, beside FRND and Claude on his own phone, the speed that looks right to
     * him: measured frame by frame the moves already take as long as theirs, yet they look quicker to him.
     */
    private fun askMoveSpeed() {
        val steps = floatArrayOf(1f, 1.25f, 1.5f, 2f)
        val names = arrayOf("As measured from FRND and Claude (now the app's own)", "A little slower · 1.25×", "Slower · 1.5×", "Much slower · 2×")
        val at = steps.indexOfFirst { Math.abs(it - PageFx.slow) < 0.01f }.coerceAtLeast(0)
        android.app.AlertDialog.Builder(this)
            .setTitle("Page move speed")
            .setSingleChoiceItems(names, at) { d, i ->
                PageFx.slow = steps[i]
                try { getSharedPreferences("tf_test", MODE_PRIVATE).edit { putFloat("fx_slow", steps[i]) } } catch (e: Exception) { }
                pages.profile.drawer?.refresh()
                d.dismiss()
                android.widget.Toast.makeText(this, if (i == 0) "Page moves: as measured." else "Page moves: ${steps[i]}× as long.", android.widget.Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    /**
     * Coming back to the app (owner, 3 Dec 2026: "never a hang"): the page speed report showed the coming back itself
     * holding the screen 121 ms. What can wait a moment — tidying the notifications, a Google Play payment finished
     * meanwhile, the app's own settings, the notification prompt, the test builds' update check — now runs a moment
     * later, at a quiet moment (never after the app has gone away again).
     */
    private var resumedRun = 0
    private var resumedNow = false
    private fun afterComingBack(label: String, work: () -> Unit) {
        val run = resumedRun
        Quiet.run("after coming back: $label", delayMs = 700L, calmMs = 300L) { if (run == resumedRun && resumedNow && !isFinishing) work() }
    }

    /**
     * (owner, 10 Dec 2026: Home still stutters on his phone; the Speed check — the only way to see which part of Home costs
     * the time on a real phone — had not been run) test builds run it ONCE by themselves for each new version, on Home,
     * after 6 s there; a message says not to touch the screen. The result reaches the Control Center by itself.
     */
    private var autoCheckPosted = false
    /**
     * Whole-app check (owner, 10 Dec 2026, night): page after page opens by itself on his phone and is scrolled —
     * only opening and looking: no call, no message, no payment, nothing saved, no game started, no log out.
     */
    private fun appWalk() {
        val bar = { r: String -> { PageFx.barTap(); navigate(r) } }
        val steps = listOf(
            AppWalk.Step("Home", { router.reset("/") }),
            AppWalk.Step("Explore", bar("/explore")),
            AppWalk.Step("Live", bar("/live")),
            AppWalk.Step("Open Chat", bar("/open-chat")),
            AppWalk.Step("Reconnect", bar("/chats")),
            AppWalk.Step("Reconnect map", { navigate("/reconnect-map") }, scroll = false),
            AppWalk.Step("back to Reconnect", { goBack() }, scroll = false),
            AppWalk.Step("Home (bar)", bar("/")),
            AppWalk.Step("Wallet", { navigate("/wallet") }),
            AppWalk.Step("Wallet back", { goBack() }, scroll = false),
            AppWalk.Step("Profile", { navigate("/profile") }),
            AppWalk.Step("Edit profile", { navigate("/profile?edit=1") }),
            AppWalk.Step("Edit profile back", { goBack() }, scroll = false),
            AppWalk.Step("Settings", { navigate("/profile?settings=1") }),
            AppWalk.Step("Settings > Notifications", { navigate("/profile?settings=notifications") }),
            AppWalk.Step("Settings > Privacy", { navigate("/profile?settings=privacy") }),
            AppWalk.Step("Settings > Memberships", { navigate("/profile?settings=memberships") }),
            AppWalk.Step("Followers", { navigate("/profile?people=followers") }),
            AppWalk.Step("Dashboard", { router.reset("/"); navigate("/dashboard") }),
            AppWalk.Step("Games", { router.reset("/"); navigate("/games") }),
            AppWalk.Step("Live Dance", { router.reset("/"); navigate("/dance") }),
            AppWalk.Step("Home again", { router.reset("/") }),
        )
        try { AppWalk.run(this, steps, home = { router.reset("/") }) { } } catch (e: Throwable) { }
    }

    private fun autoSpeedCheck() {
        if (!BuildConfig.SELF_UPDATE || Demo.on || autoCheckPosted) return
        val prefs = try { getSharedPreferences("tf_test", MODE_PRIVATE) } catch (e: Exception) { return }
        if (prefs.getInt("auto_speed_check", 0) == BuildConfig.VERSION_CODE) return
        autoCheckPosted = true
        root.postDelayed({
            autoCheckPosted = false
            if (!resumedNow || router.path != "/" || !Auth.has(this)) return@postDelayed
            prefs.edit { putInt("auto_speed_check", BuildConfig.VERSION_CODE) }
            // (10 Dec 2026, night: the owner asked for the whole app, page by page)
            android.app.AlertDialog.Builder(this).setTitle("App check")
                .setMessage("अब ऐप के सारे पेज एक-एक करके अपने-आप खुलेंगे और ऊपर-नीचे होंगे — करीब 2 मिनट। कोई कॉल, मैसेज या पेमेंट नहीं होगा। तब तक स्क्रीन को न छुएँ।")
                .setCancelable(false)
                .setPositiveButton("OK") { _, _ -> appWalk() }
                .show()
        }, 6000)
    }

    override fun onResume() {
        super.onResume()
        Heat.shown()
        resumedNow = true
        // (test walk "awayhome": back from the home screen — do messages and frames flow again?)
        if (intent?.getBooleanExtra("tf_fx_away", false) == true) {
            val t0 = android.os.SystemClock.uptimeMillis()
            root.post { android.util.Log.i("TFDBG", "fx step back flowed at ${router.path} after ${android.os.SystemClock.uptimeMillis() - t0} ms") }
            android.view.Choreographer.getInstance().postFrameCallback { android.util.Log.i("TFDBG", "fx step back frame at ${router.path} after ${android.os.SystemClock.uptimeMillis() - t0} ms") }
        }
        Push.visible = true
        Push.clearCalls(this) // the app rings it itself now
        afterComingBack("notifications tidied") { Push.tidy(this) }
        calls.onAppVisible(true)
        // a call's "call in progress" service the phone refused while True Find was away starts now (CallService)
        CallService.refresh(this)
        // a Google Play payment that finished while True Find was away (UPI confirmed later): the server adds it now
        if (!Demo.on && Auth.has(this)) afterComingBack("Google Play payments") { PlayBilling.recover(this) }
        explore.onAppVisible(true)
        autoSpeedCheck()
        goOnline.onAppVisible(true)
        secret.onAppVisible(true)
        pages.onAppVisible(true)
        chatRoom?.onAppVisible(true)
        wallet.onAppVisible(true)
        // back from a plan's payment page in the phone's browser: the Wallet reads the plan again
        if (checkoutOpen) { checkoutOpen = false; wallet.checkoutClosed() }
        afterComingBack("app settings") { status.onAppVisible(true) }
        afterComingBack("notification prompt") { notify.onAppVisible(true) }
        if (preview.isEmpty() && !walletPreviewing && !previewing && !fxTest && callPreview.isEmpty()) afterComingBack("update check") { updater.check() } // test builds: "Update available" when GitHub has a newer APK
        dance.onAppVisible(true)
        live.onAppVisible(true)
        if (::login.isInitialized) login.onAppVisible(true)
    }

    override fun onPause() {
        resumedNow = false
        resumedRun++
        Push.visible = false
        calls.onAppVisible(false)
        explore.onAppVisible(false)
        goOnline.onAppVisible(false)
        secret.onAppVisible(false)
        pages.onAppVisible(false)
        chatRoom?.onAppVisible(false)
        wallet.onAppVisible(false)
        status.onAppVisible(false); notify.onAppVisible(false)
        dance.onAppVisible(false)
        live.onAppVisible(false)
        if (::login.isInitialized) login.onAppVisible(false)
        if (web != null) CookieManager.getInstance().flush()
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // signed in: where the app was (its own history); on the sign-in pages: the web page's
        if (native && !leaving && router.started && !fxTest) outState.putString("tf_router", router.save())
        else web?.saveState(outState)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val data = intent.data
        if (pushOpen(intent, false) != null) return
        data?.takeIf { isOurs(it) }?.let { u ->
            if (native) { openedFromOutsideNow(); navigate((u.encodedPath ?: "/").ifEmpty { "/" } + (u.encodedQuery?.let { "?$it" } ?: "")) }
        }
    }

    /**
     * The admin panel (owner, 14 Dec 2026: truefindapp.com/admin; the Control Center is no longer in the app). [path]
     * "/admin?tab=health" (the old Control Center's sections) opens the same page there. A Custom Tab, or the browser.
     */
    private fun openAdminPanel(path: String) {
        val tab = try { Uri.parse("x://x$path").getQueryParameter("tab").orEmpty() } catch (e: Exception) { "" }
        val page = when (tab) {
            "verify" -> "verification"; "errors" -> "issues"; "experts" -> "experts"
            "overview", "earnings", "health", "pages", "growth", "members", "reports", "live", "payouts", "support", "settings", "system" -> tab
            else -> "overview"
        }
        val url = "${Api.origin.trimEnd('/')}/admin/#/$page"
        if (!openBrowserTab(url)) try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (e: Exception) { /* no browser on this phone */ }
    }

    /** Opens [url] in a Chrome Custom Tab (the phone's browser in the app's own window); false when there is none. */
    private fun openBrowserTab(url: String): Boolean = try {
        val i = Intent(Intent.ACTION_VIEW, url.toUri())
        // a Custom Tab without the browser library: the session extra (empty) is what asks for it
        i.putExtras(Bundle().apply { putBinder("android.support.customtabs.extra.SESSION", null) })
        i.putExtra("android.support.customtabs.extra.TOOLBAR_COLOR", Color.WHITE)
        i.putExtra("android.support.customtabs.extra.TITLE_VISIBILITY", 1)
        startActivity(i)
        true
    } catch (e: Exception) { false }

    override fun onDestroy() {
        if (CallKit.onStageChanged === stageChanged) CallKit.onStageChanged = null
        if (CallKit.onNightChanged === nightChanged) CallKit.onNightChanged = null
        AppHealth.unstick = null
        AppHealth.restart = null
        if (::work.isInitialized) work.stop(false)
        if (::status.isInitialized) status.shutdown()
        calls.shutdown()
        games.shutdown()
        dance.leave()
        live.leave()
        main.removeCallbacksAndMessages(null)
        web?.let { w -> web = null; root.removeView(w); try { w.destroy() } catch (e: Throwable) { } }
        super.onDestroy()
    }
}
