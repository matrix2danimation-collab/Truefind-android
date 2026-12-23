package app.truefind.android

import androidx.core.graphics.drawable.toDrawable

import androidx.core.content.edit
import androidx.core.view.isVisible

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * True Find · RECONNECT — the bottom bar's tab (address /chats; owner, 30 Nov: it takes the place of Call Back, and of
 * the old Reconnect pages with the map). Everyone you talked to on a call is here, newest first: their chat when you
 * have one, or just your last call with them ("You called · Voice · 12 min", "12 min ago"). A chat is locked until
 * one of the two reconnects (1 Reconnect from a plan, the same plans for boys and girls); a locked row shows
 * "Unlock". A tap opens the chat — locked or not; inside, text, voice and video calls ask for the plan
 * (ReconnectSheet). Press and hold a row: delete it from your list (only for you; a new call brings it back).
 * The plan card on top shows the running plan and its Reconnects left ("Get more"); All / Unread below it.
 * Data: getChats { app: "secret", with_calls: true }, getRequestCredits, reconnect { open | hide }.
 * Fresh every time the tab opens, every 45 s while it is on screen, when a message comes, and when you pull down.
 */
@SuppressLint("ViewConstructor")
class RecentScreen(ctx: Context, val pages: NativePages) : KeepPage(ctx) {

    /** one person: their chat (or none yet) and our last call */
    class Item(val raw: JSONObject) {
        val matchId: String = raw.optString("match_id")
        private val o: JSONObject = raw.optJSONObject("other") ?: JSONObject()
        val otherId: String = o.optString("user_id")
        val name: String = o.optString("name").ifEmpty { "Member" }
        val first: String get() = Tf.firstName(name).ifEmpty { "them" }
        val photo: String = o.optString("photo_thumb").ifEmpty { o.optString("photo") }
        val full: String = o.optString("photo")
        val verified: Boolean = o.optBoolean("verified")
        val open: Boolean = raw.optBoolean("open")
        val openedBy: String = raw.optString("opened_by")
        val unread: Int = raw.optInt("unread")
        val typing: Boolean = raw.optBoolean("typing")
        // (chats keep 3 days — owner, 8 Dec 2026: a last message older than that is not shown, also from the saved list)
        private val last: JSONObject? = raw.optJSONObject("last")?.takeIf { ChatKeep.fresh(it.optString("at")) }
        val lastText: String = last?.optString("text").orEmpty()
        val lastMine: Boolean = last?.optBoolean("mine") == true
        val lastRead: Boolean = last?.optBoolean("read") == true
        val lastAt: String = last?.optString("at").orEmpty()
        val call: JSONObject? = raw.optJSONObject("last_call")
        val activityAt: String = raw.optString("last_message_at")
        val pinned: Boolean = raw.optBoolean("pinned")
        val key: String get() = matchId.ifEmpty { "u:$otherId" }
        /** the row's whole content as text (a row is made again only when it changes) — worked out once, on the list's own
         *  thread when it loads (8 Dec 2026: it was written out again at every look, twice per row per load — with 200
         *  chats that alone held the screen up for a fifth of a second at each new message) */
        val sig: String by lazy { raw.toString() }
    }

    private val main = Handler(Looper.getMainLooper())
    /** reads the lists off the main thread (Reconnect's chats → rows) */
    private val parse = java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "tf-reconnect-list") }

    // ── data ──
    private var items: List<Item>? = null
    private var credits: JSONObject? = null
    private var failed = false
    private var sig = ""
    private var loaded = false
    private var loadSeq = 0
    /** the sign-in the list belongs to (someone else signs in → the list starts again) */
    private var dataToken = ""
    /** the account the list on screen belongs to (1 Dec 2026: the sign-in token is renewed every hour — a new token
     *  of the same account no longer empties the list) */
    private var dataAccount = ""
    private var shown = false
    private var appVisible = true
    /** All / Unread */
    private var filter = "all"
    /** the person whose chat is being opened (their row shows the loader) */
    private var opening = ""
    /** "Reconnect with Riya?" after a call: the calls already answered with "Not now" (this phone) */
    private val prefs = ctx.getSharedPreferences("reconnect", 0)
    /** the rows made last time ([place]; here, above init, so it exists before init draws) */
    private val rows = HashMap<String, Pair<String, View>>()
    // ── the list on the screen ([place]; also above init) ──
    /** what the list shows, in order: a chat ([Item], its row made when it is put) or a ready view */
    private var want: List<Any> = emptyList()
    /** for each of [want]: its view when it is made already ([rows], made from the same data) */
    private var ready: Array<View?> = arrayOfNulls(0)
    /** for each chat of [want] whose row is to be made again: its old row, left in its place until the new one is put
     *  (the list keeps its length meanwhile — nothing under the finger jumps) */
    private var stale: Array<View?> = arrayOfNulls(0)
    /** for each chat of [want]: what its row is made from ([fromOf]) */
    private var froms: Array<String?> = arrayOfNulls(0)
    /** the views already in the right order — they stay where they are; the others are moved ([staying]) */
    private var stay: Set<View> = emptySet()
    /** how much of [want] is on the screen */
    private var placed = 0
    private var placeMore: Runnable? = null
    /** the five grey loading cards, and "Numbers, links and IDs are never shared in chat." under the list (made once) */
    private var shimmers: List<View>? = null
    private var lockNote: View? = null

    // ── views ──
    private val pull = PullHost(ctx)
    private val scroll = ScrollView(ctx)
    private val column = RecentMaxWidth(ctx, 480f)
    /** "⚡ 2 left" at the top right (owner, 30 Nov: the big purple plan card is gone; a tap opens the plans in the Wallet) */
    // owner, 7 Dec 2026: the chip is drawn as the wallet's ticket, the same design as on every other page ([WalletTicket])
    private val leftChip = WalletTicket(ctx, coin = false)
    private val promptBox = FrameLayout(ctx)
    private val seg = LinearLayout(ctx)
    // owner, 12 Dec 2026: the chats are one box — no gap between them, a thin line between two chats
    private val listBox = RecentRowsBox(ctx)
    private val spinner = PullSpinner(ctx)
    private var closeDialog: (() -> Unit)? = null
    private var unsubMsg: (() -> Unit)? = null
    private var unsubMatch: (() -> Unit)? = null

    init {
        background = T36.page()
        clipChildren = false
        scroll.isVerticalScrollBarEnabled = false
        scroll.overScrollMode = View.OVER_SCROLL_NEVER
        scroll.isFillViewport = true
        scroll.clipChildren = false
        pull.addView(scroll, LayoutParams(-1, -1))
        addView(pull, LayoutParams(-1, -1))
        val content = FrameLayout(ctx).apply { clipChildren = false; clipToPadding = false }
        scroll.addView(content, LayoutParams(-1, -2))
        column.clipChildren = false; column.clipToPadding = false
        column.setPadding(0, 0, 0, Ui.dpi(120f))
        content.addView(column, LayoutParams(-1, -2, Gravity.CENTER_HORIZONTAL))

        // "Reconnect" with the bottom bar's Reconnect mark before it, its line; on the right, small, "⚡ 2 left"
        // (owner, 30 Nov: "टॉप कॉर्नर राइट में छोटा सा दिखना चाहिए कि वन लेफ्ट, टू लेफ्ट … छोटा सा लोगो … उसके साथ")
        val top = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dpi(20f), Ui.dpi(30f), Ui.dpi(20f), 0)
        }
        val titleRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; contentDescription = "Reconnect" }
        titleRow.addView(ImageView(ctx).apply { setImageDrawable(RcMark.drawable(27f)); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }, LinearLayout.LayoutParams(Ui.dpi(27f), Ui.dpi(27f)))
        titleRow.addView(Tf.t(ctx, "Reconnect", 22f, Ui.c("#111111")), LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = Ui.dpi(9f) })
        leftChip.setOnClickListener { pages.go("/wallet?app=secret") }
        Ui.pressable(leftChip, .95f)
        leftChip.visibility = View.INVISIBLE
        // (the ticket's soft shadow falls a little under it: the rows above it let it show)
        titleRow.clipChildren = false; top.clipChildren = false; top.clipToPadding = false
        titleRow.addView(leftChip, LinearLayout.LayoutParams(-2, Ui.dpi(WalletTicket.H)).apply { leftMargin = Ui.dpi(10f) })
        top.addView(titleRow, LinearLayout.LayoutParams(-1, -2))
        top.addView(Tf.t(ctx, "Chat and call again with people you talked to", 12.5f, Ui.c("#525D77"), false), LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dpi(5f) })
        column.addView(top, LinearLayout.LayoutParams(-1, -2))
        // "Reconnect with Riya?" right after a call
        column.addView(promptBox, LinearLayout.LayoutParams(-1, -2).apply { leftMargin = Ui.dpi(20f); rightMargin = Ui.dpi(20f) })
        // All / Unread on a light track
        seg.orientation = LinearLayout.HORIZONTAL
        seg.background = Tf.box(Ui.c("#E5DFFF"), 12f)
        seg.setPadding(Ui.dpi(4f), Ui.dpi(4f), Ui.dpi(4f), Ui.dpi(4f))
        column.addView(seg, LinearLayout.LayoutParams(-1, Ui.dpi(44f)).apply { leftMargin = Ui.dpi(20f); rightMargin = Ui.dpi(20f); topMargin = Ui.dpi(20f) })
        listBox.orientation = LinearLayout.VERTICAL
        listBox.clipChildren = false; listBox.clipToPadding = false
        listBox.setPadding(0, Ui.dpi(10f), 0, 0)   // the first chat as far down as before (its own 10 gap is gone)
        column.addView(listBox, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(6f); leftMargin = Ui.dpi(20f); rightMargin = Ui.dpi(20f) })

        // pull down at the top: the list loads again (the Claude-style refresh button, 7 Dec 2026)
        spinner.elevation = Ui.dp(20f)
        addView(spinner, LayoutParams(Ui.dpi(42f), Ui.dpi(42f), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = Ui.dpi(4f) })
        pull.canPull = { scroll.scrollY <= 0 && !pages.layer.open && !spinner.spinning }
        pull.onPull = { d -> spinner.pull(d, 64f) }
        pull.onRelease = { d -> if (d >= 64f) refreshNow() else spinner.hide() }
        render()
    }

    /** test set "scale": a quick finger fling down (1) or up (-1) the list, as a person looking through 200 chats */
    fun flingTest(dir: Int) { scroll.fling(dir * Ui.dpi(7000f)) }

    // ═════════════════ shown / hidden ═════════════════
    fun setShown(on: Boolean) {
        if (on == shown) return
        shown = on
        if (on) {
            visibility = VISIBLE
            checkToken()
            placeRest()
            restoreSaved()
            if (appVisible) load()
            schedulePoll()
            listen(appVisible)
        } else {
            visibility = GONE
            cancelRefreshes()
            listen(false)
            closeAll()
        }
    }

    fun onAppVisible(v: Boolean) {
        appVisible = v
        if (!shown) return
        cancelRefreshes()
        if (v) {
            listen(true)
            // Keep cached rows visible and let the first frame draw before refreshing.
            main.postDelayed(resumeLoad, 350)
            schedulePoll()
        } else {
            listen(false)
            loadSeq++ // Ignore an in-flight response rather than rebuilding a hidden list.
        }
    }

    private val resumeLoad = Runnable { if (shown && appVisible) load() }
    private val retryLoad = Runnable { if (shown && appVisible) load() }
    private fun cancelRefreshes() {
        main.removeCallbacks(poll)
        main.removeCallbacks(resumeLoad)
        main.removeCallbacks(retryLoad)
        main.removeCallbacks(soon)
    }

    private val poll = Runnable { if (shown && appVisible) load(); schedulePoll() }
    private fun schedulePoll() { main.removeCallbacks(poll); if (shown && appVisible) main.postDelayed(poll, 45_000) }

    /** a new message or a chat opened somewhere: the list is read again a moment later (once for many) */
    private val soon = Runnable { if (shown && appVisible) load() }
    private fun listen(on: Boolean) {
        unsubMsg?.invoke(); unsubMsg = null; unsubMatch?.invoke(); unsubMatch = null
        if (!on || Demo.on) return
        unsubMsg = Realtime.subscribe("Message") { _ -> main.removeCallbacks(soon); main.postDelayed(soon, 900) }
        unsubMatch = Realtime.subscribe("Match") { _ -> main.removeCallbacks(soon); main.postDelayed(soon, 900) }
    }

    /** The app has opened: the list is loaded once in the background, so the first visit shows it at once. */
    fun warm() {
        checkToken()
        if (loaded || items != null || warming) return
        warming = true
        main.postDelayed({ warming = false; if (!loaded && !shown && pages.signedIn) load() }, 4000)
    }
    private var warming = false

    /** another account signed in on this phone: nothing of the last one is shown */
    private fun checkToken() {
        if (dataToken.isEmpty() || dataToken == Api.token) return
        if (dataAccount.isNotEmpty() && dataAccount == ReadCache.account()) { dataToken = Api.token; return }
        dataToken = ""; dataAccount = ""; items = null; credits = null; loaded = false; sig = ""; failed = false; opening = ""
        rows.clear()
        loadSeq++
        closeAll()
        render()
    }

    fun onBack(): Boolean = false

    /** the bottom bar's Reconnect tapped while Reconnect is open: back to the top */
    fun scrollTop() { scroll.smoothScrollTo(0, 0) }

    private fun closeAll() { closeDialog?.invoke(); closeDialog = null }

    // ═════════════════ data ═════════════════
    private fun itemsOf(d: JSONObject): List<Item> {
        val arr = d.optJSONArray("chats") ?: JSONArray()
        return (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }.map { Item(it) }.filter { it.otherId.isNotEmpty() }
    }

    /**
     * (1 Dec 2026, professional) the list kept on this phone (ReadCache, up to 12 hours old) at once, while the
     * server is asked: Reconnect never opens on a loader when it had chats a moment ago. The server's answer replaces it.
     */
    private fun restoreSaved() {
        if (items != null || Demo.on || ReadCache.account().isEmpty()) return
        val acc = ReadCache.account()
        ReadCache.get("reconnect.credits", 12 * 3600_000L) { c -> if (c != null && credits == null && acc == ReadCache.account()) credits = c }
        ReadCache.get("reconnect.chats", 12 * 3600_000L) { d ->
            if (d == null || items != null || acc != ReadCache.account()) return@get
            val list = itemsOf(d)
            for (it in list) if (it.matchId.isNotEmpty() && !Showcase.isShowId(it.matchId)) ChatCache.putChat(it.raw)
            items = list
            dataAccount = acc
            render()
        }
    }

    fun load(done: (() -> Unit)? = null) {
        main.removeCallbacks(retryLoad)
        if (!Api.ready) {
            if (shown && appVisible) main.postDelayed(retryLoad, 700)
            done?.invoke()
            return
        }
        val seq = ++loadSeq
        val tok = Api.token
        var left = 2
        var chats: Api.Result? = null
        var newCredits: JSONObject? = null
        fun finish() {
            if (--left > 0) return
            if (seq != loadSeq || tok != Api.token) { done?.invoke(); return }
            newCredits?.let { credits = it }
            val r = chats
            if (r == null || !r.ok) {
                failed = true
                if (items == null) items = emptyList()
                render(); done?.invoke(); return
            }
            // the chats are read into rows (and each row's content written out once) off the main thread: with a big list
            // (200 chats) that took the screen a fifth of a second at every new message (8 Dec 2026, scale)
            val data = r.data
            parse.execute {
                val base = try { itemsOf(data).also { l -> l.forEach { it.sig } } } catch (e: Throwable) { null }
                // (8 Dec 2026) the list's sign is made here too, and "12 min ago" is worked out once for each chat here:
                // the first date of the app made on the main thread read the phone's calendar and time zone data —
                // a third of a second held on the test phone the first time Reconnect's list came
                val baseSig = try { base?.joinToString("~") { it.sig } } catch (e: Throwable) { null }
                try { base?.forEach { agoText(it.activityAt) } } catch (e: Throwable) { }
                main.post { if (base == null) { done?.invoke() } else apply(base, data, seq, tok, done, baseSig) }
            }
        }
        Api.invoke("getChats", JSONObject().put("app", "secret").put("with_calls", true)) { r -> chats = r; finish() }
        Api.invoke("getRequestCredits", JSONObject()) { r -> if (r.ok) newCredits = r.data; finish() }
    }


    /** the chats read off the main thread go on the page (the same steps as before, in the same order) */
    private fun apply(base: List<Item>, data: JSONObject, seq: Int, tok: String, done: (() -> Unit)?, baseSig: String? = null) {
        if (seq != loadSeq || tok != Api.token) { done?.invoke(); return }
        Perf.lap("<")
        // + the owner's showcase chats (only on his phone; Showcase)
        val shows = if (Showcase.on) Showcase.chats(GoOnlineMode.isGirl(context)).map { Item(it) } else emptyList()
        val list = base + shows
        ReadCache.put("reconnect.chats", data)
        credits?.let { ReadCache.put("reconnect.credits", it) }
        // the chats keep what the list knew, so a chat opens at once (ChatRoom reads it first)
        for (it in list) if (it.matchId.isNotEmpty() && !Showcase.isShowId(it.matchId)) ChatCache.putChat(it.raw)
        Perf.lap("reconnect apply: kept (cache, chats)")
        // (the same sign as before — every chat's content, then the credits — the chats' part made off the main thread)
        val s = (if (baseSig != null) (if (shows.isEmpty()) baseSig else (if (base.isEmpty()) "" else "$baseSig~") + shows.joinToString("~") { it.sig })
                 else list.joinToString("~") { it.sig }) + "#" + (credits?.toString() ?: "")
        Perf.lap("reconnect apply: the list's sign")
        val wasFailed = failed
        failed = false
        loaded = true
        dataToken = tok
        dataAccount = ReadCache.account()
        if (s == sig && !wasFailed && items != null) { done?.invoke(); return }
        sig = s
        items = list
        render()
        done?.invoke()
    }

    /** pull down at the top: load again; the loader turns at least 0.65 s (at most 8 s) */
    private fun refreshNow() {
        spinner.spin(22f)
        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        val t0 = System.currentTimeMillis()
        var ended = false
        val end = {
            if (!ended) { ended = true; main.postDelayed({ spinner.hide() }, (650 - (System.currentTimeMillis() - t0)).coerceAtLeast(0)) }
        }
        main.postDelayed({ end() }, 8000)
        load { end() }
    }

    // ═════════════════ the words on screen ═════════════════
    companion object {
        private val IN = Locale("en", "IN")
        private val INK = Ui.c("#111111")
        private val SUB = Ui.c("#525D77")
        private val SOFT = Ui.c("#8790A4")
        private val PURPLE = Ui.c("#6C4BFF")
        private val RED = Ui.c("#DC2626")

        private fun ms(t: String?): Long = Tf.ms(t, plainUtc = true)
        /** two ticks (lucide check-check) */
        private const val CHECKS = "<path d=\"M18 6 7 17l-5-5\"/><path d=\"m22 10-7.5 7.5L13 16\"/>"

        /** Just now · 12 min ago · 3 h ago · Yesterday · 27 Nov (owner, 30 Nov: "इतने मिनट पहले") */
        fun agoText(t: String?): String {
            val at = ms(t)
            if (at <= 0L) return ""
            val d = System.currentTimeMillis() - at
            val m = d / 60000
            if (m < 1) return "Just now"
            if (m < 60) return "$m min ago"
            val h = m / 60
            if (h < 24) return "$h h ago"
            // (8 Dec 2026: the day by arithmetic — two calendars a row, twice for every row at each draw, were the most
            // of a long list's time; the same answer: the phone's own time zone, its offset on that day)
            if (dayNo(at) == dayNo(System.currentTimeMillis()) - 1) return "Yesterday"
            return IsoTime.format("d MMM", IN, at)
        }
        private fun dayNo(t: Long): Long = Math.floorDiv(t + java.util.TimeZone.getDefault().getOffset(t), 86_400_000L)

        /** 12 min · 45 sec */
        fun lengthText(sec: Int): String = if (sec < 60) "$sec sec" else "${(sec + 30) / 60} min"

        /** "You called · Voice · 12 min", "Called you · Video · 4 min", "Missed voice call", "No answer · Voice call" */
        fun callLine(c: JSONObject): Pair<String, Boolean> {
            val video = c.optString("type") == "video"
            val kind = if (video) "Video" else "Voice"
            val mine = c.optBoolean("mine")
            val sec = c.optInt("seconds")
            return when (c.optString("status")) {
                "missed" -> if (mine) "No answer · $kind call" to true else "Missed ${kind.lowercase(IN)} call" to true
                "declined" -> if (mine) "Declined · $kind call" to true else "You declined · $kind call" to false
                "ringing", "active" -> "$kind call" to false
                else -> if (sec > 0) (if (mine) "You called · $kind · ${lengthText(sec)}" else "Called you · $kind · ${lengthText(sec)}") to false
                    else (if (mine) "You called · $kind" else "Called you · $kind") to false
            }
        }

        /** the Reconnect card's line: "You talked 12 min ago · Voice · 12 min" (a call that was not picked up:
         *  "Voice call yesterday") */
        fun talkedLine(c: JSONObject): String {
            val ago = agoText(c.optString("at"))
            val whenTxt = when { ago.isEmpty() -> ""; ago == "Just now" -> " just now"; ago == "Yesterday" -> " yesterday"; ago.endsWith("ago") -> " $ago"; else -> " on $ago" }
            val kind = if (c.optString("type") == "video") "Video" else "Voice"
            val sec = c.optInt("seconds")
            return if (sec > 0) "You talked$whenTxt · $kind · ${lengthText(sec)}" else "$kind call$whenTxt"
        }

        /** "7 Dec" */
        fun dateText(iso: String): String { val t = Tf.ms(iso); return if (t <= 0L) "" else IsoTime.format("d MMM", IN, t) }
    }

    // ═════════════════ drawing ═════════════════
    private fun drawSeg() {
        val ctx = context
        seg.removeAllViews()
        val unread = items.orEmpty().count { it.unread > 0 }
        for ((k, label) in listOf("all" to "All", "unread" to if (unread > 0) "Unread ($unread)" else "Unread")) {
            val on = filter == k
            seg.addView(Tf.t(ctx, label, 13f, if (on) INK else Ui.c("#636D85")).apply {
                gravity = Gravity.CENTER
                background = if (on) Tf.box(Color.WHITE, 9f) else null
                elevation = if (on) Ui.dp(2f) else 0f
                isClickable = true; isSelected = on
                contentDescription = label
                setOnClickListener { if (filter != k) { filter = k; render() } }
            }, LinearLayout.LayoutParams(0, -1, 1f))
        }
    }

    private fun render() {
        Perf.lap("<")
        drawSeg()
        drawPlan()
        Perf.lap("reconnect render: All/Unread, the token chip")
        drawPrompt()
        Perf.lap("reconnect render: \"Reconnect with …?\"")
        val ctx = context
        val all = items
        val list = all?.filter { filter == "all" || it.unread > 0 }
        val w = ArrayList<Any>()
        when {
            all == null -> w.addAll(shimmers ?: List(5) { i ->
                RecentShimmer(ctx, 14f, Ui.c("#EDEFF5"), Ui.c("#F7F5FF")).apply { layoutParams = LinearLayout.LayoutParams(-1, Ui.dpi(76f)).apply { topMargin = Ui.dpi(if (i == 0) -4f else 10f) } }
            }.also { shimmers = it })
            failed && all.isEmpty() -> w.add(messageCard("Couldn't load Reconnect", "Check your internet and try again.", "Try again") { items = null; render(); load() }.apply {
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(-2f) } })
            all.isEmpty() -> w.add(messageCard("No one here yet", "People you talk to on a call show here. Reconnect with them to chat and call again.", null) {}.apply {
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(-2f) } })
            list!!.isEmpty() -> w.add(Tf.t(ctx, "No unread chats. You're all caught up.", 14f, Ui.c("#636D85"), false).apply {
                gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(30f) } })
            else -> {
                // (one row per chat: the same chat twice would want the same row in two places — the first one counts)
                val seen = HashSet<String>()
                for (it in list) if (seen.add(it.key)) w.add(it)
                // the rows of every chat stay made — also of those that All / Unread hides now: back on All they are put
                // back, not made again (8 Dec 2026, scale)
                val keep = all.map { it.key }.toHashSet()
                rows.keys.retainAll(keep)
            }
        }
        if (all != null && all.isNotEmpty()) w.add(lockNote ?: Tf.t(ctx, "Numbers, links and IDs are never shared in chat.", 12f, Ui.c("#636D85"), false).apply {
            gravity = Gravity.CENTER
            setCompoundDrawablesWithIntrinsicBounds(Tf.lu(Lu.Lock, Ui.c("#636D85"), 13f), null, null, null); compoundDrawablePadding = Ui.dpi(6f)
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dpi(16f); gravity = Gravity.CENTER_HORIZONTAL }
        }.also { lockNote = it })
        if (all != null) shimmers = null
        showList(w)
    }

    // ═════════════════ the list on the screen ═════════════════
    /** what a chat's row is made from: its data, its loader, its "12 min ago" (a row is made again only when one changes) */
    private fun fromOf(it: Item): String = it.sig + "|" + (opening == it.key) + "|" + agoText(it.activityAt)

    /**
     * Shows [w] in the list, changing only what is different (owner, 8 Dec 2026: "nothing may hang, also with 1 lakh"):
     * the whole list was taken off and put back at every new message, every refresh and every tap on a row — with 200
     * chats that held the screen 0.4–0.7 s on the test phone. Now a row that is the same stays where it is, a chat that
     * moved up is moved, a changed or new chat gets its row made; what is gone is taken off. The rows on the screen are
     * put at once; the rest follow a few in each next frame ([place]) — while Reconnect is not open, only the first
     * screenful (the rest when it opens). The list looks and works the same.
     */
    private fun showList(w: List<Any>) {
        placeMore?.let { listBox.removeCallbacks(it) }; placeMore = null
        want = w
        ready = arrayOfNulls(w.size)
        stale = arrayOfNulls(w.size)
        froms = arrayOfNulls(w.size)
        for (i in w.indices) {
            val e = w[i]
            if (e is View) ready[i] = e
            else if (e is Item) {
                val f = fromOf(e); froms[i] = f
                val had = rows[e.key]
                if (had != null && had.first == f) ready[i] = had.second
                else if (had != null) stale[i] = had.second
            }
        }
        // what is no longer wanted goes: a chat no longer in the list, the loading cards, an old message (a chat whose
        // row is made again keeps its old row until then)
        val wanted = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<View, Boolean>())
        for (i in ready.indices) (ready[i] ?: stale[i])?.let { wanted.add(it) }
        for (i in listBox.childCount - 1 downTo 0) if (listBox.getChildAt(i) !in wanted) listBox.removeViewAt(i)
        Perf.lap("reconnect list: what is made, what goes")
        stay = staying()
        Perf.lap("reconnect list: what stays")
        placed = 0
        place(true)
    }

    /**
     * The views that can stay where they are: the longest run of the wanted views already in the list in the right
     * order (a chat with a new message moves up — one view moves, not the 199 under it).
     */
    private fun staying(): Set<View> {
        val at = java.util.IdentityHashMap<View, Int>()
        for (i in 0 until listBox.childCount) at[listBox.getChildAt(i)] = i
        // the places in the list, in the wanted order (views not in the list are left out; an old row stands for its chat)
        val seq = ArrayList<View>()
        for (i in ready.indices) { val v = ready[i] ?: stale[i]; if (v != null && at.containsKey(v)) seq.add(v) }
        if (seq.isEmpty()) return emptySet()
        // longest increasing run of places (patience sorting, with the way back)
        val tails = IntArray(seq.size)
        val prev = IntArray(seq.size) { -1 }
        var len = 0
        for (k in seq.indices) {
            val p = at[seq[k]]!!
            var lo = 0; var hi = len
            while (lo < hi) { val mid = (lo + hi) ushr 1; if (at[seq[tails[mid]]]!! < p) lo = mid + 1 else hi = mid }
            if (lo > 0) prev[k] = tails[lo - 1]
            tails[lo] = k
            if (lo == len) len++
        }
        val out = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<View, Boolean>())
        var k = tails[len - 1]
        while (k >= 0) { out.add(seq[k]); k = prev[k] }
        return out
    }

    /**
     * Puts [want] in the list in order, from [placed] on: a view already in its place is left; a view that moves is
     * moved; a chat's row not made yet is made. First the rows that are on the screen (and two more), then about 5 ms of
     * work per frame, each next part in the next frame — never a long hold.
     */
    private fun place(first: Boolean) { Perf.timed(if (first) "Reconnect: the rows on the screen" else "Reconnect: more rows") { placeNow(first) } }
    private fun placeNow(first: Boolean) {
        val list = want
        val box = listBox
        val rowH = Ui.dpi(82f)
        val viewH = scroll.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
        val listTop = column.top + box.top
        // the last place seen on the screen now (+2): put before anything waits
        val lastSeen = if (first) ((scroll.scrollY + viewH - listTop) / rowH).coerceAtLeast(0) + 2 else -1
        // (while Reconnect is not open, the first screenful only: the rest when it opens — see setShown)
        val upTo = if (shown || first) list.size else 0
        val t0 = android.os.SystemClock.uptimeMillis()
        var i = placed
        while (i < upTo) {
            if (i > lastSeen && (!shown || android.os.SystemClock.uptimeMillis() - t0 >= 5L)) break
            // a view here that is not staying is taken off now; it is put back in its own place when its turn comes
            val old = stale[i]
            while (i < box.childCount) {
                val c = box.getChildAt(i)
                if (c === ready[i] || c === old || c in stay) break
                box.removeViewAt(i)
            }
            var v = ready[i]
            if (v == null) {
                val it = list[i] as Item
                v = rowView(it).apply { layoutParams = LinearLayout.LayoutParams(-1, -2) }
                rows[it.key] = froms[i]!! to v
                ready[i] = v
                // its old row goes as the new one comes
                if (old != null) { (old.parent as? android.view.ViewGroup)?.removeView(old); stale[i] = null }
            }
            if (i < box.childCount && box.getChildAt(i) === v) { i++; continue }
            (v.parent as? android.view.ViewGroup)?.removeView(v)
            box.addView(v, i)
            i++
        }
        placed = i
        if (i >= list.size) {
            while (box.childCount > list.size) box.removeViewAt(box.childCount - 1)
        } else if (shown) {
            val r = Runnable { placeMore = null; if (shown) place(false) }
            placeMore = r
            box.postOnAnimation(r)
        }
    }

    /** Reconnect opened: the rest of the list (only its first screenful was put while it was not open) */
    private fun placeRest() { if (placed < want.size && placeMore == null) place(true) }

    /** the chip at the top right: the green bolt and "2 left" (Reconnects left in the plan; 0 without one) */
    private fun drawPlan() {
        val ctx = context
        leftChip.words.removeAllViews()
        val d = credits
        // Reconnect is free for girls (owner, 2 Dec 2026): no plans, no "2 left" for her
        if (d == null || GoOnlineMode.isGirl(ctx)) { leftChip.visibility = View.INVISIBLE; return }
        leftChip.visibility = View.VISIBLE
        val left = d.optJSONObject("credits")?.optInt("available_request_credits") ?: 0
        leftChip.words.addView(Tf.t(ctx, "$left", 15f, WalletTicket.INK))
        // (owner, 7 Dec 2026: "token", small, in place of the green bolt — "2 token left")
        leftChip.words.addView(Tf.t(ctx, RcBolt.TOKEN, 12.5f, WalletTicket.INK), Tf.ll(l = 4f))
        leftChip.words.addView(Tf.t(ctx, "left", 14f, WalletTicket.INK), Tf.ll(l = 4f))
        leftChip.contentDescription = "$left Reconnect${if (left == 1) "" else "s"} left. Open Reconnect plans"
    }

    /** "Reconnect with Riya?" — the person of a call that just ended (10 minutes), until "Not now" */
    private fun drawPrompt() {
        val ctx = context
        promptBox.removeAllViews()
        val it = items?.firstOrNull() ?: run { promptBox.visibility = GONE; return }
        val c = it.call
        val fresh = c != null && !it.open && c.optInt("seconds") > 0 && c.optString("status") == "ended" &&
            System.currentTimeMillis() - ms(c.optString("at")) < 10 * 60_000 && !prefs.getBoolean("no_${c.optString("id")}", false)
        if (!fresh) { promptBox.visibility = GONE; return }
        promptBox.visibility = VISIBLE
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = Tf.box(Color.WHITE, 18f, 1.5f, Ui.c("#D4CAFF"))
            elevation = Ui.dp(3f); outlineSpotShadowColorCompat(Color.argb(90, 108, 75, 255))
            setPadding(Ui.dpi(14f), Ui.dpi(14f), Ui.dpi(14f), Ui.dpi(12f))
        }
        val top = Tf.row(ctx)
        top.addView(RecentFace(ctx, 46f).apply { setPhoto(listOf(it.photo, it.full)) }, Tf.ll(Ui.dpi(46f), Ui.dpi(46f)))
        val t = Tf.col(ctx)
        t.addView(Tf.t(ctx, "Reconnect with ${it.first}?", 16.5f, INK).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        t.addView(Tf.t(ctx, "You talked ${lengthText(c!!.optInt("seconds"))} · chat and call again anytime", 12.5f, SUB, false).apply { maxLines = 2 }, Tf.ll(t = 3f))
        top.addView(t, Tf.ll(0, Tf.W, 1f, l = 12f))
        card.addView(top)
        val btns = Tf.row(ctx)
        btns.addView(Tf.t(ctx, "Not now", 14.5f, SUB).apply {
            gravity = Gravity.CENTER; background = Tf.box(Color.WHITE, 12f, 1f, Ui.c("#E1DBFF")); isClickable = true
            setOnClickListener { prefs.edit { putBoolean("no_${c.optString("id")}", true) }; drawPrompt() }
            Ui.pressable(this, .96f)
        }, Tf.ll(0, Ui.dpi(42f), 1f, r = 10f))
        btns.addView(Tf.row(ctx, Gravity.CENTER).apply {
            background = Tf.box(PURPLE, 12f); isClickable = true; contentDescription = "Reconnect with ${it.first}"
            addView(ImageView(ctx).apply { setImageDrawable(Tf.lu(Lu.MessagesSquare, Color.WHITE, 17f, 2.2f)) }, Tf.ll(Ui.dpi(17f), Ui.dpi(17f), r = 7f))
            addView(Tf.t(ctx, "Reconnect", 15f, Color.WHITE))
            setOnClickListener { _ -> reconnectTap(it) }
            Ui.pressable(this, .96f)
        }, Tf.ll(0, Ui.dpi(42f), 1.4f))
        card.addView(btns, Tf.ll(Tf.M, Tf.W, t = 12f))
        promptBox.addView(card, LayoutParams(-1, -2).apply { topMargin = Ui.dpi(12f) })
    }

    /**
     * One person: photo, name, when; what happened last (a message, or our call), Unlock / the unread count.
     * (Owner, 3 Dec 2026: "never a hang" — a new message, a tap on a row or the 45 s refresh made every row again,
     * 190–220 ms with the screen held on the owner's phone: a row is made again only when its own data, loader or
     * "12 min ago" changed — [rows], [fromOf], [place].)
     */
    private fun rowView(it: Item): View {
        val ctx = context
        val r = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            // (owner, 12 Dec 2026) no box of its own: the list's one box is drawn behind the rows ([RecentRowsBox]);
            // a tap shades the row softly
            background = android.graphics.drawable.StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed), Color.argb(16, 60, 30, 140).toDrawable())
            }
            setTag(RecentRowsBox.ROW, true); Ui.noPress(this)
            setPadding(Ui.dpi(12f), Ui.dpi(12f), Ui.dpi(12f), Ui.dpi(12f))
            isClickable = true; isLongClickable = true
        }
        val face = FrameLayout(ctx)
        face.addView(RecentFace(ctx, 48f).apply { setPhoto(listOf(it.photo, it.full)) }, LayoutParams(Ui.dpi(48f), Ui.dpi(48f)))
        if (opening == it.key) face.addView(ProgressBar(ctx).apply {
            indeterminateTintList = android.content.res.ColorStateList.valueOf(PURPLE); background = Tf.circle(Color.argb(200, 255, 255, 255))
        }, LayoutParams(Ui.dpi(48f), Ui.dpi(48f)))
        r.addView(face, Tf.ll(Ui.dpi(48f), Ui.dpi(48f)))

        val col = Tf.col(ctx)
        // name (+ tick) ........ when
        val when0 = agoText(it.activityAt)
        val l1 = RecentLine(ctx, Ui.dpi(21f)).add(Tf.t(ctx, it.name, 15f, INK).apply { maxLines = 1; isSingleLine = true; ellipsize = TextUtils.TruncateAt.END }, shrinks = true)
        if (it.verified) l1.add(ImageView(ctx).apply { setImageDrawable(Tf.lu(Lu.BadgeCheck, PURPLE, 14f, 2.2f)) }, 4f, Ui.dpi(14f), Ui.dpi(14f))
        val hot = it.unread > 0 || (!it.open && it.openedBy == "them")
        l1.add(Tf.t(ctx, when0, 11.5f, if (hot) PURPLE else SOFT, hot), 8f, atEnd = true)
        col.addView(l1, LinearLayout.LayoutParams(-1, Ui.dpi(21f)))

        // the second line: typing · their message · "Sana reconnected with you" · our last call
        val line = Tf.row(ctx)
        val msgAt = ms(it.lastAt)
        val callAt = ms(it.call?.optString("at"))
        val showMsg = it.lastText.isNotEmpty() && (it.call == null || msgAt >= callAt)
        val txt: TextView
        when {
            it.typing && it.open -> txt = Tf.t(ctx, "typing…", 13f, PURPLE, true)
            showMsg -> txt = Tf.t(ctx, (if (it.lastMine) "You: " else "") + it.lastText, 13f, if (it.unread > 0) Ui.c("#0D1A3A") else SUB, it.unread > 0)
            it.open && it.openedBy == "them" -> txt = Tf.t(ctx, "${it.first} reconnected with you · Say hi 👋", 13f, PURPLE, true)
            it.open && it.call == null -> txt = Tf.t(ctx, "Reconnected · Say hi 👋", 13f, PURPLE, true)
            it.call != null -> {
                val (words, bad) = callLine(it.call)
                val video = it.call.optString("type") == "video"
                line.addView(ImageView(ctx).apply { setImageDrawable(Tf.lu(if (video) Lu.Video else RC.PHONE, if (bad) RED else PURPLE, 14f, 2.1f)) }, Tf.ll(Ui.dpi(14f), Ui.dpi(14f), r = 6f))
                // (a narrow phone, "Unlock" beside it: the sign in front says voice or video already, so the minutes fit)
                val tight = !it.open && ctx.resources.displayMetrics.widthPixels / Ui.density < 375f
                txt = Tf.t(ctx, if (tight) words.replace(" · Voice · ", " · ").replace(" · Video · ", " · ") else words, 13f, if (bad) RED else SUB, false)
            }
            else -> txt = Tf.t(ctx, "Say hi 👋", 13f, SUB, false)
        }
        txt.maxLines = 1; txt.isSingleLine = true; txt.ellipsize = TextUtils.TruncateAt.END
        line.addView(txt, Tf.ll(0, Tf.W, 1f))
        when {
            !it.open -> line.addView(Tf.row(ctx, Gravity.CENTER).apply {
                background = Tf.box(Ui.c("#EEEAFF"), 99f, 1f, Ui.c("#DBD4FF")); setPadding(Ui.dpi(9f), 0, Ui.dpi(10f), 0)
                addView(ImageView(ctx).apply { setImageDrawable(Tf.lu(Lu.Lock, PURPLE, 12f, 2.4f)) }, Tf.ll(Ui.dpi(12f), Ui.dpi(12f), r = 5f))
                addView(Tf.t(ctx, "Unlock", 12f, PURPLE))
                contentDescription = "Locked. Unlock chat"
            }, Tf.ll(Tf.W, Ui.dpi(24f), l = 8f))
            it.unread > 0 -> line.addView(Tf.t(ctx, if (it.unread > 99) "99+" else "${it.unread}", 11.5f, Color.WHITE).apply {
                gravity = Gravity.CENTER; background = Tf.box(PURPLE, 10f); minWidth = Ui.dpi(20f); setPadding(Ui.dpi(6f), 0, Ui.dpi(6f), 0)
            }, Tf.ll(Tf.W, Ui.dpi(20f), l = 8f))
            showMsg && it.lastMine -> line.addView(ImageView(ctx).apply {
                setImageDrawable(Tf.lu(CHECKS, if (it.lastRead) Ui.c("#16A34A") else Ui.c("#B1B9CB"), 16f, 2.2f))
                contentDescription = if (it.lastRead) "Seen" else "Sent"
            }, Tf.ll(Ui.dpi(16f), Ui.dpi(16f), l = 8f))
        }
        col.addView(line, Tf.ll(Tf.M, Tf.W, t = 4f))
        r.addView(col, Tf.ll(0, Tf.W, 1f, l = 12f))
        r.contentDescription = "${it.name}. ${if (it.open) "" else "Locked. "}${txt.text}. $when0"
        r.setOnClickListener { _ -> openItem(it) }
        r.setOnLongClickListener { _ -> askDelete(it); true }
        Ui.pressable(r, .985f)
        return r
    }

    /** "No one here yet" / "Couldn't load" */
    private fun messageCard(title: String, text: String, button: String?, onTap: () -> Unit): View {
        val ctx = context
        val c = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            background = Tf.box(Color.WHITE, 16f, 1f, RC.line)
            setPadding(Ui.dpi(21f), Ui.dpi(30f), Ui.dpi(21f), Ui.dpi(30f))
        }
        val ic = FrameLayout(ctx).apply { background = Tf.circle(RC.soft) }
        ic.addView(ImageView(ctx).apply { setImageDrawable(Tf.lu(Lu.MessagesSquare, RC.purple, 26f)) }, LayoutParams(Ui.dpi(26f), Ui.dpi(26f), Gravity.CENTER))
        c.addView(ic, LinearLayout.LayoutParams(Ui.dpi(58f), Ui.dpi(58f)))
        c.addView(Tf.t(ctx, title, 18f, RC.ink).apply { gravity = Gravity.CENTER }, Tf.ll(Tf.M, Tf.W, t = 12f))
        c.addView(Tf.t(ctx, text, 14f, RC.sub, false).apply { gravity = Gravity.CENTER; setLineSpacing(Ui.dp(3f), 1f) }, Tf.ll(Tf.M, Tf.W, t = 6f))
        if (button != null) {
            val b = Tf.t(ctx, button, 15f, Color.WHITE).apply {
                gravity = Gravity.CENTER; background = RC.btn(12f); setPadding(Ui.dpi(22f), 0, Ui.dpi(22f), 0)
                setOnClickListener { onTap() }
            }
            Ui.pressable(b, 0.95f)
            c.addView(b, LinearLayout.LayoutParams(-2, Ui.dpi(42f)).apply { topMargin = Ui.dpi(14f) })
        }
        return c
    }

    // ═════════════════ taps ═════════════════
    /** a row: their chat (made first when there is none yet — nothing is paid) */
    private fun openItem(it: Item) {
        if (Showcase.isShowId(it.key)) { pages.toast.show(Showcase.SAY); return }
        if (opening.isNotEmpty()) return
        if (!it.open && it.call != null && !GoOnlineMode.isGirl(context)) { openUnlock(it); return }
        if (it.matchId.isNotEmpty()) { ChatCache.putChat(it.raw); pages.go("/chat/${it.matchId}"); return }
        opening = it.key; render()
        withChat(it) { id, err ->
            opening = ""; render()
            if (id.isNotEmpty()) pages.go("/chat/$id") else dialog("Can't open the chat", err)
        }
    }

    /** the chat with this person: its id (made on the server when there is none yet) */
    private fun withChat(it: Item, done: (String, String) -> Unit) {
        if (it.matchId.isNotEmpty()) { done(it.matchId, ""); return }
        Api.invoke("reconnect", JSONObject().put("action", "open").put("other_user_id", it.otherId)) { r ->
            val id = r.data.optString("match_id")
            if (r.ok && id.isNotEmpty()) {
                // the chat screen knows the person at once (and that it is locked)
                ChatCache.putChat(JSONObject(it.raw.toString()).put("match_id", id).put("open", r.data.optBoolean("open")))
                done(id, "")
            } else done("", r.data.optString("message").ifEmpty { r.data.optString("error") }.ifEmpty { "Please try again." })
        }
    }

    /** the plan card */
    private fun openPlans() {
        val w = pages.rootView().width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val h = pages.rootView().height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
        ReconnectSheet.show(context, w, h, null, { v -> pages.layer.fade(v, 40f) }, onChanged = { load() }, onAddCoins = { pages.go("/wallet") })
    }

    /**
     * "Reconnect" on "Reconnect with Riya?" (owner, 2 Dec 2026). Free for girls: her chat just opens. A boy with
     * Reconnects in his plan: the plan card (1 Reconnect → unlimited chat + voice / video calls). Without: "Hi 👋" goes
     * to her by itself and the chat opens — he may send one more message, then it locks ("केवल 2 ही मैसेज").
     */
    private fun reconnectTap(it: Item) {
        if (!it.open && it.call != null && !GoOnlineMode.isGirl(context)) { openUnlock(it); return }
        if (opening.isNotEmpty()) return
        opening = it.key; render()
        val body = JSONObject().put("action", "open")
        if (it.matchId.isNotEmpty()) body.put("match_id", it.matchId) else body.put("other_user_id", it.otherId)
        Api.invoke("reconnect", body) { r ->
            opening = ""; render()
            val d = r.data
            val id = d.optString("match_id")
            if (!r.ok || id.isEmpty()) { dialog("Can't open the chat", d.optString("message").ifEmpty { d.optString("error") }.ifEmpty { "Please try again." }); return@invoke }
            val open = d.optBoolean("open")
            val credits = d.optInt("credits", 0)
            val free = d.optInt("free_left", 0)
            val chat = JSONObject(it.raw.toString()).put("match_id", id).put("open", open)
            when {
                open -> { ChatCache.putChat(chat); load(); pages.go("/chat/$id") }
                credits >= 1 || free < 1 -> openUnlock(Item(JSONObject(it.raw.toString()).put("match_id", id)), d.optBoolean("free_limit"))
                else -> {
                    // the first of his 2 free messages, sent by itself (the second he types himself)
                    if (free >= 2) ChatOutbox.add(id, "Hi 👋", null)
                    ChatCache.putChat(chat.put("free_left", if (free >= 2) free - 1 else free))
                    load()
                    pages.go("/chat/$id")
                }
            }
        }
    }

    /** "Reconnect with Riya" (after a call): the plan card for her; the chat opens once she is reconnected */
    private fun openUnlock(it: Item, freeLimit: Boolean = false) {
        val w = pages.rootView().width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val h = pages.rootView().height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
        // (today's 3 free chats used up — owner, 7 Dec 2026: the card says why there is no free message)
        val line = if (freeLimit) "Free messages are for 3 people a day — used up today" else it.call?.let { c -> talkedLine(c) }.orEmpty()
        ReconnectSheet.show(context, w, h, ReconnectSheet.Person(it.otherId, it.matchId, it.name, it.photo.ifEmpty { it.full }, line),
            { v -> pages.layer.fade(v, 40f) },
            onOpen = { id -> load(); pages.go("/chat/$id") },
            onChanged = { load() },
            onAddCoins = { pages.go("/wallet") })
    }

    /** press and hold: delete this chat from my list (only for me) */
    private fun askDelete(it: Item) {
        if (Showcase.isShowId(it.key)) { pages.toast.show(Showcase.SAY); return }
        dialog("Delete chat with ${it.first}?", "It goes from your Reconnect list only. ${it.first} still sees it. Talk on a call again and ${it.first} comes back.", "Delete") {
            val body = JSONObject().put("action", "hide")
            if (it.matchId.isNotEmpty()) body.put("match_id", it.matchId) else body.put("other_user_id", it.otherId)
            // gone at once; the server's answer follows
            items = items?.filter { x -> x.key != it.key }
            render()
            Api.invoke("reconnect", body) { r ->
                if (!r.ok) { pages.toast.show(r.data.optString("message").ifEmpty { "Could not delete. Please try again." }, bad = true); load() }
                else pages.toast.show("Chat deleted")
            }
        }
    }

    // ═════════════════ the message box ═════════════════
    /** a box in the middle: title, text and OK — or Cancel / [action] */
    private fun dialog(title: String, text: String, action: String? = null, onAction: () -> Unit = {}) {
        closeDialog?.invoke()
        val ctx = context
        val box = FrameLayout(ctx).apply { setBackgroundColor(Color.argb(107, 12, 24, 54)); contentDescription = title }
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            background = ShadowBox(Color.WHITE, 20f, 24f, 50f, -20f, Color.argb(128, 20, 39, 87))
            setPadding(Ui.dpi(18f), Ui.dpi(22f), Ui.dpi(18f), Ui.dpi(16f))
            isClickable = true
        }
        card.addView(Tf.t(ctx, title, 19f, RC.ink).apply { gravity = Gravity.CENTER }, Tf.ll(Tf.M, Tf.W))
        card.addView(Tf.t(ctx, text, 14.5f, RC.sub, false).apply { gravity = Gravity.CENTER; setLineSpacing(Ui.dp(3f), 1f) }, Tf.ll(Tf.M, Tf.W, t = 8f, b = 18f))
        var close: () -> Unit = {}
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        fun btn(label: String, fill: Int?, color: Int, onTap: () -> Unit): TextView = Tf.t(ctx, label, 15.5f, color).apply {
            gravity = Gravity.CENTER
            background = if (fill != null) Tf.box(fill, 12f) else Tf.box(Color.WHITE, 12f, 1f, RC.line)
            setOnClickListener { onTap() }
            Ui.pressable(this, 0.95f)
        }
        if (action != null) {
            row.addView(btn("Cancel", null, RC.sub) { close() }, LinearLayout.LayoutParams(0, Ui.dpi(46f), 1f).apply { rightMargin = Ui.dpi(10f) })
            row.addView(btn(action, RED, Color.WHITE) { close(); onAction() }, LinearLayout.LayoutParams(0, Ui.dpi(46f), 1f))
        } else row.addView(btn("OK", PURPLE, Color.WHITE) { close() }, LinearLayout.LayoutParams(0, Ui.dpi(46f), 1f))
        card.addView(row, LinearLayout.LayoutParams(-1, Ui.dpi(46f)))
        val hostW = pages.rootView().width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        box.addView(card, LayoutParams(minOf(Ui.dpi(340f), hostW - Ui.dpi(48f)), -2, Gravity.CENTER))
        box.setOnClickListener { close() }
        close = pages.layer.fade(box, 40f) { if (closeDialog === close) closeDialog = null }
        closeDialog = close
    }

    // ═════════════════ test screens (emulator only, made-up data) ═════════════════
    fun previewOpen(what: String) {
        val list = items.orEmpty()
        when (what) {
            "plans" -> openPlans()
            "unlock" -> list.firstOrNull { !it.open }?.let { openUnlock(it) }
            // "Reconnect" without a plan (owner, 2 Dec 2026): "Hi 👋" goes by itself, the chat opens with 1 free message
            "reconnect" -> list.firstOrNull { !it.open && it.matchId.isNotEmpty() }?.let { reconnectTap(it) }
            "delete" -> list.firstOrNull()?.let { askDelete(it) }
            "open" -> list.firstOrNull { it.open }?.let { openItem(it) }
            "openlocked" -> list.firstOrNull { !it.open && it.matchId.isNotEmpty() }?.let { openItem(it) }
            "unread" -> { filter = "unread"; render() }
            "scroll" -> scroll.scrollTo(0, listBox.height)
        }
        android.util.Log.i("TFDBG", "preview open $what")
    }
}


/**
 * Reconnect's list (owner, 12 Dec 2026: "सब चैट के अलग-अलग डिब्बे जोड़कर एक बड़ा डिब्बा, बीच में कोई खाली जगह नहीं"): the chat
 * rows next to each other are drawn as one white box — round 14 corners, a thin lavender edge, a soft purple shadow —
 * with a thin line between two chats (from the name, not under the photo). Other views in the list (loading cards,
 * messages, the lock note) are left as they are.
 */
class RecentRowsBox(ctx: Context) : LinearLayout(ctx) {
    companion object { val ROW: Int get() = R.id.tf_recent_row }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; setShadowLayer(Ui.dp(8f), 0f, Ui.dp(3f), Color.argb(34, 166, 146, 255)) }
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = Ui.dp(1f); color = Ui.c("#EEEAFF") }
    private val line = Paint().apply { color = Ui.c("#F0EDFA"); strokeWidth = Ui.dp(1f) }
    private val r = android.graphics.RectF()
    private val runOf = HashMap<View, Path>()
    private val runs = ArrayList<Path>()
    init { setWillNotDraw(false) }
    private fun isRow(v: View) = v.isVisible && v.getTag(ROW) == true
    override fun dispatchDraw(canvas: Canvas) {
        runOf.clear(); runs.clear()
        val rad = Ui.dp(14f)
        var i = 0
        while (i < childCount) {
            if (!isRow(getChildAt(i))) { i++; continue }
            var j = i
            while (j + 1 < childCount && isRow(getChildAt(j + 1))) j++
            val a = getChildAt(i); val b = getChildAt(j)
            r.set(0f, a.top.toFloat(), width.toFloat(), b.bottom.toFloat())
            canvas.drawRoundRect(r, rad, rad, fill)
            val e = edge.strokeWidth / 2f
            canvas.drawRoundRect(r.left + e, r.top + e, r.right - e, r.bottom - e, rad - e, rad - e, edge)
            val p = Path().apply { addRoundRect(r, rad, rad, Path.Direction.CW) }
            runs.add(p)
            for (k in i..j) {
                runOf[getChildAt(k)] = p
                if (k > i) { val y = getChildAt(k).top.toFloat(); canvas.drawLine(Ui.dp(72f), y, width - Ui.dp(12f), y, line) }
            }
            i = j + 1
        }
        super.dispatchDraw(canvas)
    }
    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        val p = runOf[child] ?: return super.drawChild(canvas, child, drawingTime)
        canvas.save(); canvas.clipPath(p)
        val ok = super.drawChild(canvas, child, drawingTime)
        canvas.restore()
        return ok
    }
}
