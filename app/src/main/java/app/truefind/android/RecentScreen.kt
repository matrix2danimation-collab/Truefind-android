package app.truefind.android

import androidx.core.graphics.drawable.toDrawable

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
 * Reconnect requests (owner, 24 Dec 2026): a call where nobody reconnected waits on top of the chats as "Reconnect with
 * Riya?" — one card per person, red Reject and green Reconnect; the cards pile up and the chats move down; a card goes only
 * when it is rejected or reconnected ("ask" in getChats). No All / Unread any more.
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
        /** null: the server didn't say */
        val girl: Boolean? = when (o.optString("gender").lowercase()) { "f", "female", "girl" -> true; "m", "male", "boy" -> false; else -> null }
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
        /** we talked and nobody reconnected: the call their request is about ({id, type, seconds, at, mine}); null: none waits */
        val ask: JSONObject? = raw.optJSONObject("ask")
        val key: String get() = if (ask != null) "ask:$otherId" else matchId.ifEmpty { "u:$otherId" }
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
    /** the person whose chat is being opened (their row shows the loader) */
    private var opening = ""
    /** the requests rejected here (their call's id): gone at once, also while an older answer is still on its way */
    private val rejected = HashSet<String>()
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
    private var emptyView: View? = null

    // ── views ──
    private val pull = PullHost(ctx)
    private val scroll = ScrollView(ctx)
    private val column = RecentMaxWidth(ctx, 480f)
    /** "⚡ 2 left" at the top right (owner, 30 Nov: the big purple plan card is gone; a tap opens the plans in the Wallet) */
    // owner, 7 Dec 2026: the chip is drawn as the wallet's ticket, the same design as on every other page ([WalletTicket])
    private val leftChip = WalletTicket(ctx, coin = false)
    // owner, 24 Dec 2026: the chats on the white page, no box and no line between them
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
        addView(pull, LayoutParams(-1, -1).apply { topMargin = Ui.dpi(BAR) })
        val content = FrameLayout(ctx).apply { clipChildren = false; clipToPadding = false }
        scroll.addView(content, LayoutParams(-1, -2))
        column.clipChildren = false; column.clipToPadding = false
        column.setPadding(0, 0, 0, Ui.dpi(120f))
        content.addView(column, LayoutParams(-1, -2, Gravity.CENTER_HORIZONTAL))

        // the app's one top (one look, 23 Dec 2026): the two chat bubbles on the purple sign, "Reconnect", "N token left" as
        // the wallet's ticket; it stays while the list scrolls. Its line is the first thing of the page
        leftChip.setOnClickListener { pages.go("/wallet?app=secret") }
        Ui.pressable(leftChip, .95f)
        leftChip.visibility = View.INVISIBLE
        addView(One.tabBar(ctx, One.Sign(ctx, Tf.lu(Lu.MessagesSquare, Color.WHITE, 22f, 2.3f)), "Reconnect", listOf(leftChip)).apply { contentDescription = "Reconnect" },
            LayoutParams(-1, Ui.dpi(BAR), Gravity.TOP))
        column.addView(Tf.t(ctx, "Chat and call again with people you talked to", 13.5f, One.SUB, false),
            LinearLayout.LayoutParams(-2, -2).apply { leftMargin = Ui.dpi(One.SIDE); rightMargin = Ui.dpi(One.SIDE); topMargin = Ui.dpi(2f) })
        listBox.orientation = LinearLayout.VERTICAL
        listBox.clipChildren = false; listBox.clipToPadding = false
        listBox.setPadding(0, Ui.dpi(10f), 0, 0)   // the first chat as far down as before (its own 10 gap is gone)
        // (as wide as the page: a pressed chat is shaded from edge to edge; the loading and message cards keep their side space)
        column.addView(listBox, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(4f) })

        // pull down at the top: the list loads again (the Claude-style refresh button, 7 Dec 2026)
        spinner.elevation = Ui.dp(20f)
        addView(spinner, LayoutParams(Ui.dpi(42f), Ui.dpi(42f), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = Ui.dpi(BAR + 2f) })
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
        Push.onReconnect = on
        if (on) {
            visibility = VISIBLE
            Push.clearAsks(context)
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
            Push.clearAsks(context)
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
        rows.clear(); rejected.clear()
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
        val list = base.filter { it.ask == null || it.ask.optString("id") !in rejected } + shows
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
        /** the page's top (sign, name, token ticket), dp */
        private const val BAR = 60f
        /** a character's place in a row, dp */
        private const val FACE = 54f
        private val INK = One.INK
        private val SUB = One.SUB
        private val SOFT = One.HINT
        private val PURPLE = One.PRI
        private val RED = One.RED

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

        /** a request's line: "12 min · 5 min ago" (owner, 28 Dec 2026: without "You talked") */
        fun askLine(a: JSONObject): String {
            val ago = agoText(a.optString("at"))
            return "${lengthText(a.optInt("seconds"))}${if (a.optString("type") == "video") " on video" else ""}${if (ago.isEmpty()) "" else " · ${if (ago == "Just now" || ago == "Yesterday") ago.lowercase(IN) else ago}"}"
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
    private fun render() {
        Perf.lap("<")
        drawPlan()
        Perf.lap("reconnect render: the token chip")
        val ctx = context
        val all = items
        // the requests first, the newest call on top; the chats under them
        val list = all?.let { l -> l.filter { it.ask != null }.sortedByDescending { ms(it.ask!!.optString("at")) } + l.filter { it.ask == null } }
        val w = ArrayList<Any>()
        when {
            all == null -> w.addAll(shimmers ?: List(5) { i ->
                RecentShimmer(ctx, One.R_CARD, One.TINT, One.SOFT).apply { layoutParams = LinearLayout.LayoutParams(-1, Ui.dpi(76f)).apply { topMargin = Ui.dpi(if (i == 0) -4f else 10f); leftMargin = Ui.dpi(One.SIDE); rightMargin = Ui.dpi(One.SIDE) } }
            }.also { shimmers = it })
            failed && all.isEmpty() -> w.add(messageCard("Couldn't load Reconnect", "Check your internet and try again.", "Try again") { items = null; render(); load() }.apply {
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(-2f); leftMargin = Ui.dpi(One.SIDE); rightMargin = Ui.dpi(One.SIDE) } })
            // (owner, 28 Dec 2026: an empty page has the app's friend and "Coming soon")
            all.isEmpty() -> w.add(emptyView ?: ComingSoon.view(ctx, R.drawable.tf_live_dance, "People you talk to on a call will show here.").apply {
                layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(70f); bottomMargin = Ui.dpi(30f) }
            }.also { emptyView = it })
            else -> {
                // (one row per chat: the same chat twice would want the same row in two places — the first one counts)
                val seen = HashSet<String>()
                for (it in list!!) if (seen.add(it.key)) w.add(it)
                // the rows of every chat stay made (8 Dec 2026, scale)
                val keep = all.map { it.key }.toHashSet()
                rows.keys.retainAll(keep)
            }
        }
        if (all != null && all.isNotEmpty()) w.add(lockNote ?: Tf.t(ctx, "Numbers, links and IDs are never shared in chat.", 12.5f, One.SUB, false).apply {
            gravity = Gravity.CENTER
            setCompoundDrawablesWithIntrinsicBounds(Tf.lu(Lu.Lock, One.SUB, 13f), null, null, null); compoundDrawablePadding = Ui.dpi(6f)
            layoutParams = LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dpi(16f); gravity = Gravity.CENTER_HORIZONTAL }
        }.also { lockNote = it })
        if (all != null) shimmers = null
        showList(w)
    }

    // ═════════════════ the list on the screen ═════════════════
    /** what a chat's row is made from: its data, its loader, its "12 min ago" (a row is made again only when one changes) */
    private fun fromOf(it: Item): String = it.sig + "|" + (opening == it.key) + "|" + agoText(it.ask?.optString("at") ?: it.activityAt)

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
        // (a request's card is a little lower than a chat's row: counted as such, so all that show are made at once)
        val askH = Ui.dpi(72f)
        val lastSeen = if (first) {
            val end = scroll.scrollY + viewH - listTop
            var y = 0; var n = 0
            while (n < list.size && y < end) { y += if ((list[n] as? Item)?.ask != null) askH else rowH; n++ }
            n + if ((list.getOrNull(n) as? Item)?.ask != null) 0 else 2
        } else -1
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
                v = (if (it.ask != null) askCard(it, it.ask) else rowView(it)).apply { layoutParams = LinearLayout.LayoutParams(-1, -2) }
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

    /**
     * A call where nobody reconnected (owner, 24 Dec 2026; since 28 Dec 2026, his approved picture, one short row a person:
     * three requests filled the whole screen and pushed the chats down): her face, her name, "12 min · 1 min ago", a small
     * red ✕ (Reject) and the green Reconnect. It waits here, one row per person, until one of the two is tapped.
     */
    private fun askCard(it: Item, a: JSONObject): View {
        val ctx = context
        // a small phone: smaller buttons, and the line on two lines when it does not fit (never cut)
        val wide = resources.displayMetrics.widthPixels / Ui.density
        val small = wide < 390f
        val pad = if (small) 8f else 10f; val face = if (small) 46f else 52f; val gap = if (small) 6f else 8f
        val no = if (small) 38f else 44f; val yes = if (small) 92f else 102f
        val room = Ui.dp(wide - 2 * One.SIDE - 2 * pad - face - (gap + 2f) - gap - no - gap - yes)
        val card = Tf.row(ctx).apply {
            background = One.card()
            setPadding(Ui.dpi(pad), Ui.dpi(5f), Ui.dpi(pad), Ui.dpi(5f))
        }
        card.addView(faceOf(it), Tf.ll(Ui.dpi(face), Ui.dpi(54f)))
        val t = Tf.col(ctx)
        t.addView(One.title(ctx, it.first, 17.5f))
        t.addView(Tf.t(ctx, "", 12.5f, SUB, false).apply {
            val line = askLine(a)
            text = if (paint.measureText(line) > room) line.replaceFirst(" · ", "\n") else line
            maxLines = 2; ellipsize = TextUtils.TruncateAt.END
        }, Tf.ll(t = 3f))
        card.addView(t, Tf.ll(0, Tf.W, 1f, l = gap + 2f, r = gap))
        // (a little bigger than they look: 44 high under the finger)
        card.addView(FrameLayout(ctx).apply {
            contentDescription = "Reject ${it.first}"
            addView(ImageView(ctx).apply {
                background = Tf.box(One.RED_BG, 999f); scaleType = ImageView.ScaleType.CENTER
                setImageDrawable(Tf.lu(Lu.X, One.RED, 18f, 2.8f))
            }, LayoutParams(Ui.dpi(no), Ui.dpi(36f), Gravity.CENTER))
            setOnClickListener { _ -> rejectTap(it) }
            Ui.pressable(this, .94f)
        }, Tf.ll(Ui.dpi(no), Ui.dpi(44f)))
        val busy = opening == it.key
        card.addView(FrameLayout(ctx).apply {
            isClickable = true; contentDescription = "Reconnect with ${it.first}"
            addView(FrameLayout(ctx).apply {
                background = One.btnBg("pay")
                if (busy) addView(TfLoader(ctx, 18f, Color.WHITE), LayoutParams(Ui.dpi(18f), Ui.dpi(18f), Gravity.CENTER))
                else addView(Tf.t(ctx, "Reconnect", if (small) 13.5f else 14.5f, Color.WHITE), LayoutParams(-2, -2, Gravity.CENTER))
            }, LayoutParams(-1, Ui.dpi(36f), Gravity.CENTER))
            setOnClickListener { _ -> reconnectTap(it) }
            Ui.pressable(this, .96f)
        }, Tf.ll(Ui.dpi(yes), Ui.dpi(44f), l = gap))
        return FrameLayout(ctx).apply {
            setPadding(Ui.dpi(One.SIDE), 0, Ui.dpi(One.SIDE), Ui.dpi(8f)); clipToPadding = false
            addView(card, LayoutParams(-1, -2))
        }
    }

    /** Reject: this person's card goes at once, only this one; a new call with them brings a new one */
    private fun rejectTap(it: Item) {
        if (Showcase.isShowId(it.key)) { pages.toast.show(Showcase.SAY); return }
        if (opening == it.key) return
        val call = it.ask?.optString("id").orEmpty()
        rejected.add(call)
        items = items?.filter { x -> x.key != it.key }
        sig = ""   // (the server's next answer is always looked at)
        render()
        Api.invoke("reconnect", JSONObject().put("action", "reject").put("other_user_id", it.otherId)) { r ->
            if (r.ok) return@invoke
            rejected.remove(call); sig = ""
            pages.toast.show(r.data.optString("message").ifEmpty { "Could not reject. Please try again." }, bad = true)
            load()
        }
    }

    /**
     * One person: photo, name, when; what happened last (a message, or our call), Unlock / the unread count.
     * (Owner, 3 Dec 2026: "never a hang" — a new message, a tap on a row or the 45 s refresh made every row again,
     * 190–220 ms with the screen held on the owner's phone: a row is made again only when its own data, loader or
     * "12 min ago" changed — [rows], [fromOf], [place].)
     */
    /** only their character, no circle (owner, 24 Dec 2026) */
    private fun faceOf(it: Item) = PlainFace(context).apply { set(it.photo, it.girl ?: !GoOnlineMode.isGirl(context), it.otherId) }

    private fun rowView(it: Item): View {
        val ctx = context
        val r = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            // no box and no line (owner, 24 Dec 2026); a tap shades the row softly
            background = android.graphics.drawable.StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed), Color.argb(16, 60, 30, 140).toDrawable())
            }
            setTag(RecentRowsBox.ROW, true); Ui.noPress(this)
            setPadding(Ui.dpi(One.SIDE), Ui.dpi(9f), Ui.dpi(One.SIDE), Ui.dpi(9f))
            isClickable = true; isLongClickable = true
        }
        val face = FrameLayout(ctx)
        face.addView(faceOf(it), LayoutParams(Ui.dpi(FACE), Ui.dpi(FACE)))
        if (opening == it.key) face.addView(ProgressBar(ctx).apply {
            indeterminateTintList = android.content.res.ColorStateList.valueOf(PURPLE); background = Tf.circle(Color.argb(200, 255, 255, 255))
        }, LayoutParams(Ui.dpi(FACE), Ui.dpi(FACE)))
        r.addView(face, Tf.ll(Ui.dpi(FACE), Ui.dpi(FACE)))

        val col = Tf.col(ctx)
        // name (+ tick) ........ when
        val when0 = agoText(it.activityAt)
        val l1 = RecentLine(ctx, Ui.dpi(23f)).add(One.title(ctx, it.name, 17f).apply { maxLines = 1; isSingleLine = true; ellipsize = TextUtils.TruncateAt.END }, shrinks = true)
        if (it.verified) l1.add(ImageView(ctx).apply { setImageDrawable(Seal(15f, One.PRI)) }, 4f, Ui.dpi(15f), Ui.dpi(15f))
        val hot = it.unread > 0 || (!it.open && it.openedBy == "them")
        l1.add(Tf.t(ctx, when0, 12f, if (hot) PURPLE else SOFT, hot), 8f, atEnd = true)
        col.addView(l1, LinearLayout.LayoutParams(-1, Ui.dpi(23f)))

        // the second line: typing · their message · "Sana reconnected with you" · our last call
        val line = Tf.row(ctx)
        val msgAt = ms(it.lastAt)
        val callAt = ms(it.call?.optString("at"))
        val showMsg = it.lastText.isNotEmpty() && (it.call == null || msgAt >= callAt)
        val txt: TextView
        when {
            it.typing && it.open -> txt = Tf.t(ctx, "typing…", 13.5f, PURPLE, true)
            showMsg -> txt = Tf.t(ctx, (if (it.lastMine) "You: " else "") + it.lastText, 13.5f, if (it.unread > 0) INK else SUB, it.unread > 0)
            it.open && it.openedBy == "them" -> txt = Tf.t(ctx, "${it.first} reconnected with you · Say hi 👋", 13.5f, PURPLE, true)
            it.open && it.call == null -> txt = Tf.t(ctx, "Reconnected · Say hi 👋", 13.5f, PURPLE, true)
            it.call != null -> {
                val (words, bad) = callLine(it.call)
                val video = it.call.optString("type") == "video"
                line.addView(ImageView(ctx).apply { setImageDrawable(Tf.lu(if (video) Lu.Video else RC.PHONE, if (bad) RED else PURPLE, 14f, 2.1f)) }, Tf.ll(Ui.dpi(14f), Ui.dpi(14f), r = 6f))
                // (a narrow phone, "Unlock" beside it: the sign in front says voice or video already, so the minutes fit)
                val tight = !it.open && ctx.resources.displayMetrics.widthPixels / Ui.density < 375f
                txt = Tf.t(ctx, if (tight) words.replace(" · Voice · ", " · ").replace(" · Video · ", " · ") else words, 13.5f, if (bad) RED else SUB, false)
            }
            else -> txt = Tf.t(ctx, "Say hi 👋", 13.5f, SUB, false)
        }
        txt.maxLines = 1; txt.isSingleLine = true; txt.ellipsize = TextUtils.TruncateAt.END
        line.addView(txt, Tf.ll(0, Tf.W, 1f))
        when {
            !it.open -> line.addView(Tf.row(ctx, Gravity.CENTER).apply {
                background = One.btnBg("soft"); setPadding(Ui.dpi(9f), 0, Ui.dpi(10f), 0)
                addView(ImageView(ctx).apply { setImageDrawable(Tf.lu(Lu.Lock, PURPLE, 12f, 2.4f)) }, Tf.ll(Ui.dpi(12f), Ui.dpi(12f), r = 5f))
                addView(Tf.t(ctx, "Unlock", 12.5f, One.DEEP))
                contentDescription = "Locked. Unlock chat"
            }, Tf.ll(Tf.W, Ui.dpi(24f), l = 8f))
            it.unread > 0 -> line.addView(Tf.t(ctx, if (it.unread > 99) "99+" else "${it.unread}", 11.5f, Color.WHITE).apply {
                gravity = Gravity.CENTER; background = Tf.box(PURPLE, 10f); minWidth = Ui.dpi(20f); setPadding(Ui.dpi(6f), 0, Ui.dpi(6f), 0)
            }, Tf.ll(Tf.W, Ui.dpi(20f), l = 8f))
            showMsg && it.lastMine -> line.addView(ImageView(ctx).apply {
                setImageDrawable(Tf.lu(CHECKS, if (it.lastRead) One.GREEN else One.HINT, 16f, 2.2f))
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
            background = One.card()
            setPadding(Ui.dpi(21f), Ui.dpi(30f), Ui.dpi(21f), Ui.dpi(30f))
        }
        val ic = FrameLayout(ctx).apply { background = Tf.circle(RC.soft) }
        ic.addView(ImageView(ctx).apply { setImageDrawable(Tf.lu(Lu.MessagesSquare, RC.purple, 26f)) }, LayoutParams(Ui.dpi(26f), Ui.dpi(26f), Gravity.CENTER))
        c.addView(ic, LinearLayout.LayoutParams(Ui.dpi(58f), Ui.dpi(58f)))
        c.addView(One.section(ctx, title).apply { gravity = Gravity.CENTER; maxLines = 2 }, Tf.ll(Tf.M, Tf.W, t = 12f))
        c.addView(Tf.t(ctx, text, 14f, RC.sub, false).apply { gravity = Gravity.CENTER; setLineSpacing(Ui.dp(3f), 1f) }, Tf.ll(Tf.M, Tf.W, t = 6f))
        if (button != null) {
            c.addView(One.btn(ctx, button, size = 15f) { onTap() }, LinearLayout.LayoutParams(-2, Ui.dpi(44f)).apply { topMargin = Ui.dpi(14f) })
        }
        return c
    }

    // ═════════════════ taps ═════════════════
    /** a row: their chat (made first when there is none yet — nothing is paid) */
    private fun openItem(it: Item) {
        if (Showcase.isShowId(it.key)) { pages.toast.show(Showcase.SAY); return }
        if (opening.isNotEmpty()) return
        // (a chat opens, locked or not: her messages, and his free message when one is left — owner, 24 Dec 2026; the plan
        // card comes inside. Somebody he only rang, with no chat yet: the plan card)
        if (!it.open && it.matchId.isEmpty() && it.call != null && !GoOnlineMode.isGirl(context)) { openUnlock(it); return }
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
     * "Reconnect" on "Reconnect with Riya?" (owner, 24 Dec 2026): "Hi 👋" goes to this very person by itself and our chat opens
     * — nobody else's request is touched, and no token is used yet. A boy may send one more message there; then the chat asks
     * for a token (1 token = 1 person). No free message left (today's 3 people are used up): the plan card for her.
     */
    private fun reconnectTap(it: Item) {
        if (Showcase.isShowId(it.key)) { pages.toast.show(Showcase.SAY); return }
        if (opening.isNotEmpty()) return
        opening = it.key; render()
        Api.invoke("reconnect", JSONObject().put("action", "start").put("other_user_id", it.otherId).put("stay", true)) { r ->
            opening = ""; render()
            val d = r.data
            val id = d.optString("match_id")
            if (!r.ok || id.isEmpty()) { dialog("Can't open the chat", d.optString("message").ifEmpty { d.optString("error") }.ifEmpty { "Please check your internet and try again." }); return@invoke }
            val open = d.optBoolean("open")
            val free = d.optInt("free_left", 0)
            val chat = JSONObject(it.raw.toString()).put("match_id", id).put("open", open).put("free_left", free).apply { remove("ask") }
            if (!open && free < 1 && !d.optBoolean("hi")) { openUnlock(Item(chat), d.optBoolean("free_limit")); return@invoke }
            ChatCache.putChat(chat)
            // her card goes now; the server's list follows
            items = items?.filter { x -> x.key != it.key }; sig = ""
            render(); load()
            pages.go("/chat/$id")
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
        val box = FrameLayout(ctx).apply { setBackgroundColor(One.SCRIM); contentDescription = title }
        var close: () -> Unit = {}
        val card = One.dialogCard(ctx, title, text,
            if (action != null) listOf(One.btn(ctx, "Cancel", "second") { close() }, One.btn(ctx, action, "danger") { close(); onAction() })
            else listOf(One.btn(ctx, "OK") { close() }))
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
            "reconnect" -> list.firstOrNull { it.ask != null }?.let { reconnectTap(it) }
            "reject" -> list.firstOrNull { it.ask != null }?.let { rejectTap(it) }
            "delete" -> list.firstOrNull()?.let { askDelete(it) }
            "open" -> list.firstOrNull { it.open }?.let { openItem(it) }
            "openlocked" -> list.firstOrNull { !it.open && it.matchId.isNotEmpty() }?.let { openItem(it) }
            "scroll" -> scroll.scrollTo(0, listBox.height)
        }
        android.util.Log.i("TFDBG", "preview open $what")
    }
}


/** the chats on the pure white page: no box, no line between two chats (owner, 24 Dec 2026; before: one box with thin lines) */
class RecentRowsBox(ctx: Context) : LinearLayout(ctx) {
    companion object { val ROW: Int get() = R.id.tf_recent_row }
}
