package app.truefind.android

import androidx.core.content.edit
import androidx.core.net.toUri

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import org.json.JSONObject

/**
 * LIVE ROOMS — the Live page and its rooms. Owner, 7 Dec 2026: the audio rooms are gone from the Live page; it shows
 * the Video Lounges (host + 3 guest seats on video or audio only) in a 2-column grid exactly like YouTube Shorts.
 *   /live                → the Live page (every video live in the Shorts grid, Go Live)
 *   /live?m=…            → the same page (the old Audio list's address)
 *   /live/leaderboard    → the hosts' Leaderboard
 *   /live/start          → starting my own live: the camera page (GoLive.kt, owner 28 Dec 2026)
 *   /live/:roomId        → inside a room (video, seats, Super Chat, gifts, join requests …); someone watching swipes
 *                          up / down to the next / previous live like Shorts (owner, 8 Dec 2026 — LiveSwipe.kt)
 *   /live?demo=1         → (admins) the demo tools, there is no Demo button on the page
 *   /live?golive=talk|game → Go Live opens at once, filled in for Home's lounge cards (owner, 4 Dec 2026):
 *                          "Late Night Talks" (Chat) or "Truth & Dare Room" (Fun)
 * The web page's address stays the single list of where the person is (so the phone's Back and the
 * web app agree); this screen draws it natively, and the web page under it stays quiet (WebBridge).
 */
@SuppressLint("ViewConstructor")
class LiveRoomsScreen(ctx: Context, val nav: Nav) : KeepPage(ctx) {
    interface Nav {
        /** open a page of the app (pushes the web address) */
        fun go(path: String)
        /** replace the current web address */
        fun replace(path: String)
        /** one step back in the web history */
        fun back()
        fun askMic(done: (Boolean) -> Unit)
        /** camera + mic for a Video Lounge's seat (the host and the guests on video) */
        fun askCameraMic(done: (Boolean) -> Unit) = askMic(done)
        fun share(title: String, text: String)
        /** a photo from the phone (report screenshots): bytes + type, or null */
        fun pickImage(done: (ByteArray?, String) -> Unit)
    }

    private val main = Handler(Looper.getMainLooper())
    private val pages = FrameLayout(ctx)
    /** sheets, dialogs and toasts go here (above the pages) */
    val layer = FrameLayout(ctx)
    val toast = DanceToast(ctx)
    val sheets = SheetSlot()
    /** a centred pop-up (Pay & Join) — closed by Back before the sheets */
    var dialog: LiveDialog? = null

    private var homePage: LiveHomePage? = null
    private var boardPage: LiveBoardPage? = null
    private var roomPage: LiveRoomPage? = null
    private var startPage: GoLivePage? = null
    /** what the camera page opens with (Home's lounge cards, the Singing list) */
    var startWant = GoLivePage.Want()
    private var current: View? = null
    private var currentPath = ""
    private val stack = ArrayList<String>()
    private var shown = false
    private var appVisible = true
    /** Host profile → Send Gift: open the gifts as soon as this room is joined */
    var giftOnJoin: String? = null

    // ── the rooms list (liveRoom "home"): shared by the Live Room page and the Audio list ──
    var home: JSONObject? = null; private set
    var homeErr = ""; private set
    private var homeLoading = false
    private var homeOwner = ""
    private var homeGeneration = 0L
    private fun ownerKey() = if (Demo.on) "demo" else Auth.userId
    private fun syncOwner() {
        val next = ownerKey()
        if (next == homeOwner) return
        homeOwner = next
        homeGeneration++
        main.removeCallbacks(homeRetry)
        homeTries = 0
        homeLoading = false
        home = null
        homeErr = ""
        homeAt = 0L
        homeTold()
        homePage?.render()
    }
    private var homeAt = 0L
    // (the 10 s refresh never wipes an error that is showing: it just asks again quietly)
    private val homePoll = Runnable { if (homeTries == 0) loadHome(auto = true); scheduleHome() }

    init {
        background = T36.page()
        isClickable = true // nothing under it gets the touches
        addView(pages, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(layer, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        layer.addView(toast, DK.flp(DK.WRAP, DK.WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, 24f, 0f, 24f, 96f))
    }

    // ── where am I ──
    private class Target(val kind: String, val roomId: String = "", val demo: Boolean = false, val goLive: String = "")
    private fun parse(full: String): Target? {
        val u = try { "https://x$full".toUri() } catch (e: Exception) { return null }
        val p = (u.path ?: "").trimEnd('/')
        if (p == "/live") {
            // (the old Audio list, /live?m=audio, is the Live page itself now)
            return Target("home", demo = u.getQueryParameter("demo") == "1", goLive = u.getQueryParameter("golive").orEmpty())
        }
        if (p == "/live/leaderboard") return Target("board")
        if (p == "/live/start") return Target("start")
        if (p.startsWith("/live/")) {
            val id = p.removePrefix("/live/").substringBefore('/')
            if (id.isNotEmpty()) return Target("room", id)
        }
        return null
    }
    private fun key(t: Target) = when (t.kind) { "room" -> "room:${t.roomId}"; else -> t.kind }

    /** the web address changed to a Live Room page (full = path + ?query) */
    fun route(full: String) {
        syncOwner()
        // the page is kept ready off the screen, so it never "becomes visible": hand it Home's filter here (22 Dec 2026)
        if (full == currentPath) { if (parse(full)?.kind == "home") homePage?.takeWanted(); return }
        val t = parse(full) ?: return
        currentPath = full
        // Back = the page before this one in my own list; anything else is a new page (it slides in from the right)
        val k = key(t)
        // a live reached by a swipe takes the place of the one before it (Back goes to the Live page, like Shorts)
        val swiped = t.kind == "room" && swipeTo == t.roomId
        if (swiped && stack.lastOrNull()?.startsWith("room:") == true) stack.removeAt(stack.size - 1)
        // my live takes the place of the camera page (Back goes to the Live page)
        if (t.kind == "room" && stack.lastOrNull() == "start") stack.removeAt(stack.size - 1)
        val back = stack.size >= 2 && stack[stack.size - 2] == k
        // Go Live opens by itself only when the page is newly opened for it — never on the way back to the Live page
        // (owner, 7 Dec 2026: it kept popping up after the Leaderboard or a live)
        pendingGoLive = if (t.goLive.isNotEmpty() && !back) t.goLive else ""
        if (back) stack.removeAt(stack.size - 1) else if (stack.lastOrNull() != k) stack.add(k)
        if (stack.size > 30) stack.removeAt(0)
        if (t.kind != "start") closeStart()
        when (t.kind) {
            "start" -> {
                val h = home
                // opened by its address alone, or without the right to host: the Live page
                if (h == null || !h.optBoolean("can_host")) { main.post { nav.replace("/live") }; return }
                closeRoom(); closeStart()
                val sp = GoLivePage(context, this, h, startWant)
                startWant = GoLivePage.Want()
                startPage = sp
                show(sp, true)
                sp.start()
            }
            "home" -> {
                val hp = homePage ?: LiveHomePage(context, this).also { homePage = it }
                closeRoom()
                show(hp, !back)
                hp.takeWanted()
                tryGoLive()
                if (t.demo) main.postDelayed({ if (current === hp) hp.openDemoIfAdmin() }, 300)
            }
            "board" -> {
                val bp = boardPage ?: LiveBoardPage(context, this).also { boardPage = it }
                closeRoom()
                show(bp, !back)
                bp.onShown()
            }
            "room" -> {
                val rp = roomPage
                if (rp != null && rp.roomId == t.roomId) { show(rp, false); return }
                val pv = if (swiped) swipeRoom else null
                swipeTo = null; swipeRoom = null
                closeRoom()
                val page = LiveRoomPage(context, this, t.roomId, pv)
                roomPage = page
                if (swiped) showInPlace(page) else show(page, !back)
                page.start()
                // the order for the next swipe: a fresh list when the one here is old
                if (home == null || System.currentTimeMillis() - homeAt > 10_000) loadHome(auto = true)
            }
        }
        if (t.kind == "home") { if (home == null || System.currentTimeMillis() - homeAt > 4000) loadHome() }
        syncActive()
    }

    /** only the page on top asks the server */
    private fun syncActive() {
        val on = shown && appVisible
        // a room keeps asking the server under a web pop-up (shown = false), only its sound stops
        roomPage?.setActive(appVisible && current === roomPage, sound = on && current === roomPage)
        val listOn = on && current === homePage
        main.removeCallbacks(homePoll)
        if (listOn) scheduleHome() else {
            main.removeCallbacks(homeRetry)
            homeTries = 0
        }
    }
    private fun scheduleHome() {
        main.removeCallbacks(homePoll)
        if (shown && appVisible && current === homePage) main.postDelayed(homePoll, Api.pace(10_000))
    }

    /**
     * The live rooms list ("home"). A failure that passes (the server busy for a moment — the platform's read
     * limit — or a weak network) is asked again by itself, 1.5 s, 4 s and 8 s later, while the page keeps showing
     * the loading outline (owner, 19 Nov: the page showed "Something went wrong · Try again", and Try again too).
     * Only when that fails as well does the error show; a list that was already there stays on screen.
     */
    private var homeTries = 0
    private val homeWaits = longArrayOf(1500L, 4000L, 8000L)
    private val homeRetry = Runnable { if (shown && appVisible) loadHome(auto = true) }
    fun loadHome() = loadHome(auto = false)
    /** pulled down to refresh: [done] when the list is back (or its reason shows) */
    private val homeWaiters = ArrayList<() -> Unit>()
    fun refreshHome(done: () -> Unit) { homeWaiters.add(done); loadHome(auto = false) }
    private fun homeTold() { val w = ArrayList(homeWaiters); homeWaiters.clear(); w.forEach { it() } }
    private fun loadHome(auto: Boolean) {
        syncOwner()
        if (!auto) { homeTries = 0; main.removeCallbacks(homeRetry); if (home == null && homeErr.isNotEmpty()) { homeErr = ""; homePage?.render() } }
        if (homeLoading) return
        homeLoading = true
        val request = homeGeneration
        LiveApi.call("home") { r0 -> PageFx.whenStill("Live list") {
            if (request == homeGeneration && homeOwner == ownerKey()) homeAnswer(r0)
        } }
    }
    // (not in the middle of a page move: the answer waits the few tenths of a second until the slide ends)
    private fun homeAnswer(r: LiveApi.Res) {
        homeLoading = false
        if (r.ok) { main.removeCallbacks(homeRetry); home = r.data; homeErr = ""; homeAt = System.currentTimeMillis(); homeTries = 0 }
        else if (home == null) {
            if (shown && appVisible && current === homePage && passing(r) && homeTries < homeWaits.size) {
                // asked again by itself; the loading outline stays meanwhile (a busy server says how long to
                // wait: then it is that long, up to 10 s — asking sooner would only be told "busy" again)
                val said = (r.data.optDouble("retry_after", 0.0) * 1000).toLong().coerceIn(0L, 10_000L)
                main.removeCallbacks(homeRetry); main.postDelayed(homeRetry, maxOf(homeWaits[homeTries++], said))
                return
            }
            homeTries = 0
            homeErr = homeError(r)
        }
        homePage?.render()
        homeTold()
        tryGoLive()
        if (r.ok) demoForAdmin()
    }

    /**
     * Admins see the demo lives by themselves (owner, 7 Dec 2026: "show me in the demo how the lives look"): the first
     * time an admin's Live page has no demo Video Lounge, the demo lives are made once on this phone. Real members never
     * see demo rooms. Removing them from the demo tools (/live?demo=1) keeps them removed.
     */
    private fun demoForAdmin() {
        val h = home ?: return
        if (!h.optBoolean("is_admin") || demoAsked) return
        val prefs = context.getSharedPreferences("tf_live", Context.MODE_PRIVATE)
        if (prefs.getBoolean("demo_v2", false)) return
        val hasDemo = DK.arr(h.optJSONArray("rooms")).any { it.optBoolean("demo") && it.optString("mode") == "video" }
        demoAsked = true
        if (hasDemo) { prefs.edit { putBoolean("demo_v2", true) }; return }
        LiveApi.call("demo_seed") { r ->
            if (!r.ok) { demoAsked = false; return@call }
            prefs.edit { putBoolean("demo_v2", true) }
            loadHome()
        }
    }
    private var demoAsked = false

    /** Home's Audio Lounges "Start" (owner, 4 Dec 2026): Go Live filled in for that lounge, once the list is here */
    private var pendingGoLive = ""
    private fun tryGoLive() {
        val g = pendingGoLive
        if (g.isEmpty()) return
        if (home == null) { if (!homeLoading) loadHome(); return }
        pendingGoLive = ""
        main.postDelayed({
            if (g == "game") LiveSheets.goLive(this, "Truth & Dare Room", listOf("Games", "Game", "Fun"))
            else LiveSheets.goLive(this, "Late Night Talks", listOf("Chat"))
        }, 350)
    }
    /** a failure that passes by itself: no answer, the server busy, or the server failing for a moment */
    private fun passing(r: LiveApi.Res): Boolean = r.status == 0 || r.status == 408 || r.status == 429 || r.status in 500..599 || r.code == "busy"
    /** what the page says when the list could not be loaded (plain words only, the code goes to App Health: 1 Jan 2027) */
    private fun homeError(r: LiveApi.Res): String = when {
        r.status == 0 -> "Please check your internet and try again."
        r.status == 429 || r.code == "busy" -> "Live Rooms are busy right now. Please try again in a moment."
        else -> r.text("Could not load live rooms.")
    }

    private fun show(v: View, forward: Boolean) {
        val old = current
        if (old === v) { syncActive(); return }
        dropPeeks(); peekShown?.let { pages.removeView(it) }; peekShown = null
        v.translationY = 0f; old?.translationY = 0f
        if (v.parent == null) pages.addView(v, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        v.bringToFront()
        current = v
        sheets.close()
        dialog?.close()
        syncActive()
        val w = (if (width > 0) width else resources.displayMetrics.widthPixels).toFloat()
        if (old == null || !shown) {
            v.translationX = 0f; v.alpha = 1f; v.visibility = View.VISIBLE
            old?.let { detach(it) }
            return
        }
        v.visibility = View.VISIBLE
        if (forward) {
            v.translationX = w; v.alpha = 1f
            v.animate().translationX(0f).setDuration(300).setInterpolator(DK.EASE).withEndAction { detach(old) }.start()
            old.animate().translationX(-w * 0.25f).setDuration(300).setInterpolator(DK.EASE).start()
        } else {
            // going back: the page underneath comes back, the old one slides away
            pages.bringChildToFront(old)
            v.translationX = -w * 0.25f
            v.animate().translationX(0f).setDuration(280).setInterpolator(DK.EASE).start()
            old.animate().translationX(w).setDuration(280).setInterpolator(DK.EASE).withEndAction { detach(old) }.start()
        }
    }

    private fun detach(v: View) {
        if (v === current) return
        v.animate().cancel()
        v.translationX = 0f
        if (v === roomPage || v is LiveRoomPage || v is GoLivePage) pages.removeView(v) else v.visibility = View.GONE
    }

    /** the camera page is over (its camera is let go at once, the page itself slides away) */
    private fun closeStart() {
        startPage?.let { it.close(); if (it !== current) pages.removeView(it) }
        startPage = null
    }

    private fun closeRoom() {
        roomPage?.let { it.close(); if (it !== current) pages.removeView(it) }
        roomPage = null
    }

    // ═══════════════ Shorts: swipe up / down inside a live → the next / previous live (owner, 8 Dec 2026) ═══════════════
    private var swipeTo: String? = null          // the live a swipe is opening (shown in place, no sideways slide)
    private var swipeRoom: JSONObject? = null    // …and its card from the list (its "Joining…" look)
    private var swNext: JSONObject? = null
    private var swPrev: JSONObject? = null
    private var peekNext: LivePeek? = null
    private var peekPrev: LivePeek? = null
    private var peekShown: LivePeek? = null      // the card that slid in, until the new room page covers it
    private var swMoving = false

    /** the lives a swipe goes through: the Live page's own order, without my own live and the full ones */
    private fun swipeList(): List<JSONObject> {
        val h = home ?: return emptyList()
        val mine = liveMine(h)?.optString("id")
        return liveOrder(h).filter { it.optString("id") != mine && !it.optBoolean("full") }
    }

    /** a finger may start moving [p] (LiveRoomPage asks on every touch) */
    fun swipeAllowed(p: LiveRoomPage): Boolean = shown && !swMoving && swipeTo == null && current === p && roomPage === p &&
        sheets.current?.isOpen != true && dialog?.isOpen != true && p.panel == null && p.canSwipe()

    fun swipeBegin(p: LiveRoomPage) {
        val list = swipeList()
        val i = list.indexOfFirst { it.optString("id") == p.roomId }
        swNext = if (i >= 0) list.getOrNull(i + 1) else list.firstOrNull { it.optString("id") != p.roomId }
        swPrev = if (i > 0) list[i - 1] else null
        dropPeeks()
        peekNext = swNext?.let { addPeek(it, p) }
        peekPrev = swPrev?.let { addPeek(it, p) }
        // the list ages while someone watches: a fresh one for the swipe after this
        if (System.currentTimeMillis() - homeAt > 10_000) loadHome(auto = true)
    }
    private fun addPeek(r: JSONObject, p: LiveRoomPage): LivePeek {
        val v = LivePeek(context, r)
        val h = pages.height.toFloat()
        v.translationY = h * 2 // off the screen until the finger brings it
        pages.addView(v, maxOf(0, pages.indexOfChild(p)), LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        return v
    }
    private fun dropPeeks() {
        peekNext?.let { pages.removeView(it) }; peekPrev?.let { pages.removeView(it) }
        peekNext = null; peekPrev = null
    }

    /** the finger moved [dy] px (up < 0): the live goes with it, the next / previous one comes in behind it */
    fun swipeDrag(p: LiveRoomPage, dy: Float) {
        val h = pages.height.toFloat()
        if (h <= 0f) return
        // nothing that way: it only gives a little (the end of the list)
        val d = if ((dy < 0 && peekNext == null) || (dy > 0 && peekPrev == null)) dy * 0.3f else dy
        p.translationY = d
        peekNext?.translationY = h + d
        peekPrev?.translationY = -h + d
    }

    /** the finger let go after [dy] px at [vy] px/s: on to the next / previous live, or back */
    fun swipeRelease(p: LiveRoomPage, dy: Float, vy: Float) {
        val h = pages.height.toFloat()
        val fast = Ui.dp(900f)
        val next = peekNext; val prev = peekPrev
        val goNext = next != null && dy < 0 && (dy < -h * 0.2f || vy < -fast)
        val goPrev = prev != null && dy > 0 && (dy > h * 0.2f || vy > fast)
        if (goNext || goPrev) {
            val peek = if (goNext) next!! else prev!!
            val room = (if (goNext) swNext else swPrev) ?: return
            (if (goNext) prev else next)?.let { pages.removeView(it) }
            peekNext = null; peekPrev = null
            swMoving = true
            p.animate().translationY(if (goNext) -h else h).setDuration(230).setInterpolator(DK.EASE).start()
            peek.animate().translationY(0f).setDuration(230).setInterpolator(DK.EASE).withEndAction {
                swMoving = false
                peekShown?.let { pages.removeView(it) }
                peekShown = peek
                swipeTo = room.optString("id")
                swipeRoom = room
                nav.replace("/live/${room.optString("id")}")
            }.start()
            return
        }
        if ((dy < -h * 0.12f && next == null) || (dy > h * 0.12f && prev == null)) showToast(if (dy < 0) "No more lives right now" else "This is the first live")
        swMoving = true
        p.animate().translationY(0f).setDuration(200).setInterpolator(DK.EASE).start()
        next?.animate()?.translationY(h)?.setDuration(200)?.setInterpolator(DK.EASE)?.start()
        val end = Runnable { swMoving = false; if (peekNext === next && peekPrev === prev) dropPeeks() }
        if (prev != null) prev.animate().translationY(-h).setDuration(200).setInterpolator(DK.EASE).withEndAction(end).start()
        else main.postDelayed(end, 210)
    }

    /** a live reached by a swipe: it takes the screen where its card already is (no sideways slide) */
    private fun showInPlace(v: View) {
        val old = current
        if (v.parent == null) pages.addView(v, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        v.animate().cancel()
        v.translationX = 0f; v.translationY = 0f; v.alpha = 1f; v.visibility = View.VISIBLE
        v.bringToFront()
        current = v
        sheets.close()
        dialog?.close()
        syncActive()
        if (old != null && old !== v) {
            old.animate().cancel()
            old.translationX = 0f; old.translationY = 0f
            if (old is LiveRoomPage) pages.removeView(old) else old.visibility = View.GONE
        }
        // the card stays under the new page for a moment (its own "Joining…" looks the same), then goes
        val card = peekShown
        peekShown = null
        if (card != null) main.postDelayed({ pages.removeView(card) }, 120)
    }

    /** visible or not (another page of the app / a web pop-up such as an incoming call is on top) */
    fun setShown(on: Boolean) {
        if (on == shown) return
        shown = on
        visibility = if (on) View.VISIBLE else View.GONE
        if (!on) { sheets.close(); dialog?.close() }
        syncActive()
    }

    /**
     * The Live Room page made once in the background (after Home shows) and kept ready off the screen, so even its
     * first visit from the bottom bar is only a slide (owner, 3 Dec 2026). Nothing is asked from the server here.
     */
    fun prepare() {
        if (homePage != null || current != null || !isAttachedToWindow) return
        val hp = LiveHomePage(context, this)
        homePage = hp
        pages.addView(hp, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        current = hp
        keepReady()
        // (drawn once off the screen with the next frame — PageHost keeps hidden pages' drawings)
        (parent as? View)?.invalidate()
    }

    /** the person left Live Rooms (another page of the app) */
    fun leave() {
        sheets.close()
        dialog?.close()
        closeRoom()
        closeStart()
        dropPeeks(); peekShown?.let { pages.removeView(it) }; peekShown = null
        swipeTo = null; swipeRoom = null; swMoving = false
        currentPath = ""
        stack.clear()
        // the Live Room page itself stays made and ready while hidden (KeepPage, owner 3 Dec 2026: the bar's pages must
        // change smoothly) — coming back is only a slide; a list, the Leaderboard or a room start fresh as before
        val c = current
        if (c == null || c !== homePage) {
            c?.let { if (it is LiveRoomPage || it is GoLivePage) pages.removeView(it) else it.visibility = View.GONE }
            current = null
        }
        main.removeCallbacks(homePoll)
        main.removeCallbacks(homeRetry); homeTries = 0
        setShown(false)
    }

    fun onAppVisible(v: Boolean) {
        appVisible = v
        syncActive()
        if (v && shown) syncOwner()
        if (v && shown && current === homePage && System.currentTimeMillis() - homeAt > 4000) loadHome()
    }

    /** phone back: a pop-up or sheet closes first; true = handled here */
    fun onBack(): Boolean {
        dialog?.let { if (it.isOpen) { it.close(); return true } }
        if (sheets.close()) return true
        roomPage?.let { if (it === current && it.onBack()) return true }
        startPage?.let { if (it === current && it.onBack()) return true }
        return false
    }

    fun showToast(s: String) = toast.show(s)

    /** the page on top (tests) */
    val currentPage: View? get() = current
    /** test runs: opens a sheet of the room on screen */
    fun previewOpen(what: String) {
        if (what == "goLiveDance") { homePage?.goLiveNow(); return }
        startPage?.let { it.preview(what); return }
        val p = roomPage ?: return
        when (what) {
            "gifts" -> LiveRoomSheets.panel(p, "gifts")
            "wish" -> LiveRoomSheets.wish(p)
            "menu" -> LiveRoomSheets.menu(p)
            "finish" -> p.endLive()
        }
    }
}

/**
 * A centred pop-up over the Live Room (JoinDialog in LiveRoom.jsx): dims the screen, the card pops in,
 * a tap outside or Back closes it.
 */
@SuppressLint("ViewConstructor")
class LiveDialog(ctx: Context, private val screen: LiveRoomsScreen) : FrameLayout(ctx) {
    private val dim = View(ctx).apply { setBackgroundColor(One.SCRIM); alpha = 0f }
    val card = android.widget.LinearLayout(ctx).apply {
        orientation = android.widget.LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
        background = One.dialogBg()
        elevation = Ui.dp(20f)
        setPadding(Ui.dpi(22f), Ui.dpi(26f), Ui.dpi(22f), Ui.dpi(22f))
        isClickable = true
    }
    var isOpen = false; private set
    private var closing = false
    var onClosed: (() -> Unit)? = null

    init {
        addView(dim, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        dim.setOnClickListener { close() }
        val box = FrameLayout(ctx)
        box.addView(card, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        box.addView(One.x(ctx) { close() },
            LayoutParams(Ui.dpi(One.ROUND), Ui.dpi(One.ROUND), Gravity.TOP or Gravity.END).apply { topMargin = Ui.dpi(10f); rightMargin = Ui.dpi(10f) })
        addView(box, LayoutParams(Ui.dpi(340f).coerceAtMost(ctx.resources.displayMetrics.widthPixels - Ui.dpi(44f)), LayoutParams.WRAP_CONTENT, Gravity.CENTER))
    }

    fun open(): LiveDialog {
        if (isOpen) return this
        screen.dialog?.close()
        screen.sheets.close()
        isOpen = true
        screen.dialog = this
        screen.layer.addView(this, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        dim.animate().alpha(1f).setDuration(200).start()
        card.alpha = 0f; card.translationY = Ui.dp(8f)
        card.animate().alpha(1f).translationY(0f).setDuration(320).setInterpolator(DK.EASE_OUT).start()
        return this
    }

    fun close() {
        if (closing || !isOpen) return
        closing = true
        try {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            imm.hideSoftInputFromWindow(windowToken, 0)
        } catch (e: Exception) { }
        card.animate().alpha(0f).setDuration(180).start()
        dim.animate().alpha(0f).setDuration(200).withEndAction {
            screen.layer.removeView(this); isOpen = false; closing = false
            if (screen.dialog === this) screen.dialog = null
            onClosed?.invoke()
        }.start()
    }
}
