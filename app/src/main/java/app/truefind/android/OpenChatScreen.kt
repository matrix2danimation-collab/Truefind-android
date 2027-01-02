package app.truefind.android

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.edit
import androidx.core.view.doOnPreDraw
import androidx.core.view.isVisible
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONArray
import org.json.JSONObject

/** Open Chat's own sign (the owner's pick 1, 22 Dec 2026): a white globe inside a chat bubble on a purple rounded
 *  square. The same picture everywhere — never in a circle, never another colour, also when its tab is not open. */
object OpenChatArt {
    private val PURPLE = One.PRI
    private val globe = Svg.of("""<svg viewBox="0 0 24 24"><path d="M12 3a9 9 0 1 1-4.4 16.85L3.4 21l1.2-4.1A9 9 0 0 1 12 3z" fill="none" stroke="#FFFFFF" stroke-width="1.95" stroke-linecap="round" stroke-linejoin="round"/><path d="M3.4 12h17.2M12 3c2.7 2.5 3.9 5.5 3.9 9s-1.2 6.5-3.9 9c-2.7-2.5-3.9-5.5-3.9-9s1.2-6.5 3.9-9z" fill="none" stroke="#FFFFFF" stroke-width="1.95" stroke-linecap="round" stroke-linejoin="round"/></svg>""")
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    fun draw(c: Canvas, l: Float, t: Float, size: Float) {
        p.color = PURPLE
        r.set(l, t, l + size, t + size)
        c.drawRoundRect(r, size * .32f, size * .32f, p)
        val g = size * .68f
        globe.draw(c, l + (size - g) / 2f, t + (size - g) / 2f, g, g, Color.WHITE)
    }
    class Tile(ctx: Context) : View(ctx) { override fun onDraw(c: Canvas) = draw(c, 0f, 0f, minOf(width, height).toFloat()) }
}

/**
 * OPEN CHAT (owner, 22 Dec 2026: "ओपन चैट … एक्सपर्ट टॉक की जगह") — one chat for everyone in the app, the bar's fourth page.
 * A boy's text is 1 bought coin, a girl has 30 free texts a day and then goes on with coins right here (31 Dec 2026). The page is WhatsApp-like: swipe = reply, one tap =
 * Edit · Copy, two taps = ❤️, a long press = the emojis and Reply / Copy / Delete message (or Report / Block).
 * A tap on a person shows only Reconnect (no voice or video call here).
 *
 * The owner asked that the page never says the price on the button, how many people read a text or how many are here.
 * A boy sees one small line over the box until his very first text: a text uses 1 coin ([hint]; it was a pop-up until
 * 23 Dec 2026, the owner had it taken away).
 *
 * The server decides everything (function openChat): who sits with whom (30 people at a table), the coins, the words.
 * Live texts come on the table's own private channel ([Realtime.table]); while that is down the page asks by itself.
 */
@SuppressLint("ViewConstructor", "SetTextI18n")
class OpenChatScreen(ctx: Context, private val pages: NativePages) : KeepPage(ctx) {
    private class Msg(var j: JSONObject, var state: Int = OK) {
        var tries = 0
        /** the writer knows that this text may use coins */
        var pay = false
        val at = SystemClock.elapsedRealtime()
        /** where the person's face hangs: at the left (the bigger ones) or at the right; the same person keeps the side in a run */
        var left = true
        /** it pops in when it is first shown: how long it waits (ms), −1 when it has been shown */
        var popIn = -1L
        /** when the dotted line to this text starts to run (uptime); 0: it is there */
        var lineAt = 0L
        var fresh = true
        val id: String get() = j.optString("id")
        val key: String get() = j.optString("client_key")
    }
    private companion object {
        const val OK = 0; const val SENDING = 1; const val FAILED = 2
        /** how long the talk takes to move up for a new text (ms) */
        const val GLIDE = 420L
        /** the room over a text (dp) */
        const val ROOM = 22f
        val LINE_MINE = Ui.c("#C9BEFF")
        /** my sign stays this long after the last letter; the others are told this often; theirs stays this long after the last word of it */
        const val TYPE_MS = 4000L; const val TELL_MS = 4000L; const val SOME_MS = 6500L
        const val WORDS = 200
        const val KEEP = 200               // texts kept on the page
        const val EDIT_MS = 15 * 60_000L
        val PURPLE = One.PRI; val DEEP = One.DEEP; val INK = One.INK; val SUB = One.SUB
        val PAGE = Color.WHITE; val SOFT = One.TINT; val EDGE = One.EDGE; val RED = One.RED
        val DIGITS = Regex("[0-9०-९](?:[\\s.,_/-]*[0-9०-९]){4,}")
    }

    private val main = Handler(Looper.getMainLooper())
    private var shown = false
    private var appVisible = true
    private var gen = 0
    private var asking = false
    private var askAgain = false
    private var room = 0
    private var me: JSONObject? = null
    private var hidden = HashSet<String>()
    private val list = ArrayList<Msg>()
    private var loaded = false
    private var failText = ""
    private var account = ""
    private var live = false
    private var stopLive: (() -> Unit)? = null
    private var liveTopic = ""
    private var replyTo: Msg? = null
    private var editing: Msg? = null
    private var toolsFor = ""
    private var unseen = 0
    private var closeSheet: (() -> Unit)? = null

    // ── the page ──
    private val wallet = WalletTicket(ctx)
    private val rv = RecyclerView(ctx)
    private val sky = ChatSky(ctx)
    private val myFace = OpenFace(ctx, 40f)
    private val lm = LinearLayoutManager(ctx).apply { stackFromEnd = true }
    private val adapter = Adapter()
    private val typing = TypingAdapter()
    private val centre = vbox(ctx, 14f, Gravity.CENTER)
    private val newPill = sdText(ctx, "", 14f, Color.WHITE)
    private val warnBox = sdText(ctx, "", 14f, One.RED, bold = false)
    private val bar = hbox(ctx)
    private val barTitle = sdText(ctx, "", 13f, DEEP)
    private val barText = sdText(ctx, "", 14f, SUB, bold = false)
    private val input = EditText(ctx)
    private val counter = sdText(ctx, "", 12f, SUB)
    private val emojiBtn = ImageView(ctx)
    private val emojiRow = HorizontalScrollView(ctx)
    private val sendBtn = ImageView(ctx)
    private val foot = sdText(ctx, "", 13f, SUB, bold = false)
    private val prefs = ctx.getSharedPreferences("tf_open_chat", Context.MODE_PRIVATE)
    private val hint = hbox(ctx)
    private val hintText = sdText(ctx, "", 13f, SUB, bold = false)
    private var quiet = false

    init {
        background = GradientDrawable().apply { setColor(PAGE) }
        isClickable = true
        val col = vbox(ctx)
        col.addView(header(), lp(MATCH, WRAP))
        val mid = FrameLayout(ctx)
        rv.layoutManager = lm; rv.adapter = ConcatAdapter(adapter, typing); rv.itemAnimator = null
        rv.clipToPadding = false; rv.setPadding(dpi(10f), dpi(4f), dpi(10f), dpi(16f)); rv.clipChildren = false; rv.overScrollMode = OVER_SCROLL_NEVER
        rv.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(r: RecyclerView, dx: Int, dy: Int) { if (unseen > 0 && atEnd()) { unseen = 0; paintNew() } }
        })
        // (what hangs behind the texts is a little taller than the page)
        mid.addView(sky, LayoutParams(-1, -1).apply { topMargin = -dpi(6f); bottomMargin = -dpi(6f) })
        mid.addView(rv, LayoutParams(-1, -1))
        centre.visibility = GONE
        mid.addView(centre, LayoutParams(-1, -2, Gravity.CENTER).apply { leftMargin = dpi(30f); rightMargin = dpi(30f) })
        newPill.apply {
            background = rounded(PURPLE, 20f); gravity = Gravity.CENTER; setPadding(dpi(16f), dpi(9f), dpi(16f), dpi(9f)); elevation = Ui.dp(4f); visibility = GONE
        }.press().onTap { toEnd() }
        mid.addView(newPill, LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dpi(10f) })
        col.addView(mid, lp(MATCH, 0, 1f))
        warnBox.apply { background = rounded(One.RED_BG, 14f); setPadding(dpi(14f), dpi(12f), dpi(14f), dpi(12f)); lineHeight(1.12f); visibility = GONE }
        col.addView(warnBox, lp(MATCH, WRAP, l = 14f, r = 14f, b = 10f))
        col.addView(composer(), lp(MATCH, WRAP))
        addView(col, LayoutParams(-1, -1))
        paintCentre(); paintFoot()
    }

    private fun header(): View {
        wallet.apply { contentDescription = "Your coins"; setOnClickListener { pages.go("/wallet") }; Ui.pressable(this, .95f) }
        return One.tabBar(context, OpenChatArt.Tile(context), "Open Chat", listOf(wallet))
    }

    private fun composer(): View {
        val box = vbox(context).apply {
            clipChildren = false
            background = GradientDrawable().apply { setColor(Color.WHITE); val r = Ui.dp(20f); cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f) }
            setPadding(dpi(14f), dpi(10f), dpi(14f), dpi(8f))
            isClickable = true
        }
        // what a text uses: one small line, gone for good after OK or his first text
        hint.visibility = GONE
        hint.addView(hintText.oneLine(), lp(0, WRAP, 1f, l = 6f))
        hint.addView(sdText(context, "OK", 14f, PURPLE).apply { gravity = Gravity.CENTER; contentDescription = "OK, understood" }.press().onTap { told() }, lp(dpi(48f), dpi(36f)))
        box.addView(hint, lp(MATCH, WRAP, b = 4f))
        // "Replying to Sneha" / "Edit message", over the box
        bar.apply { background = rounded(One.SOFT, 14f); setPadding(dpi(14f), dpi(8f), dpi(4f), dpi(8f)); visibility = GONE }
        val words = vbox(context, 1f)
        words.addView(barTitle.oneLine(), lp(MATCH, WRAP)); words.addView(barText.oneLine(), lp(MATCH, WRAP))
        bar.addView(words, lp(0, WRAP, 1f))
        bar.addView(ImageView(context).apply { setImageDrawable(Icon(Lucide.X, SUB, 19f, 2.3f)); scaleType = ImageView.ScaleType.CENTER; contentDescription = "Cancel" }.onTap { dropBar() }, lp(dpi(44f), dpi(40f)))
        box.addView(bar, lp(MATCH, WRAP, b = 9f))
        // a row of quick emojis (the smiley in the box)
        emojiRow.apply { isHorizontalScrollBarEnabled = false; overScrollMode = OVER_SCROLL_NEVER; background = rounded(One.SOFT, 23f); visibility = GONE }
        val er = hbox(context).apply { setPadding(dpi(6f), 0, dpi(6f), 0) }
        for (e in ChatRoom.EMOJIS) er.addView(sdText(context, e, 23f, Color.BLACK, bold = false).apply { gravity = Gravity.CENTER; contentDescription = "Add $e" }.onTap { addEmoji(e) }, lp(dpi(42f), dpi(46f)))
        emojiRow.addView(er)
        box.addView(emojiRow, lp(MATCH, WRAP, b = 9f))
        val row = hbox(context, 0f, Gravity.BOTTOM).apply { clipChildren = false }
        row.addView(myFace, lp(dpi(40f), dpi(40f), r = 9f, b = 4f))
        val field = hbox(context).apply { background = rounded(SOFT, 24f); setPadding(dpi(4f), 0, dpi(12f), 0); minimumHeight = dpi(48f) }
        emojiBtn.apply { setImageDrawable(Icon(Lucide.Smile, SUB, 23f, 2f)); scaleType = ImageView.ScaleType.CENTER; contentDescription = "Emojis" }.press().onTap {
            emojiRow.isVisible = !emojiRow.isVisible
            emojiBtn.setImageDrawable(Icon(Lucide.Smile, if (emojiRow.isVisible) PURPLE else SUB, 23f, 2f))
        }
        field.addView(emojiBtn, lp(dpi(40f), dpi(48f)))
        input.apply {
            background = null; setTextColor(INK); setHintTextColor(One.HINT); typeface = Ui.regular; hint = "Say something to everyone"
            setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dp(16f))
            // one "Send" key on the keyboard, and the words still go on to the next line (up to 5)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT
            setHorizontallyScrolling(false); maxLines = 5
            filters = arrayOf(InputFilter.LengthFilter(1600))
            imeOptions = EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            setPadding(dpi(2f), dpi(12f), dpi(4f), dpi(12f)); contentDescription = "Your message"
            setOnEditorActionListener { _, a, _ -> if (a == EditorInfo.IME_ACTION_SEND) { send(); true } else false }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) { if (!quiet) { warn(""); typed() }; paintCounter() }
            })
        }
        field.addView(input, lp(0, WRAP, 1f))
        counter.visibility = GONE
        field.addView(counter, lp(WRAP, WRAP, l = 4f))
        row.addView(field, lp(0, WRAP, 1f))
        sendBtn.apply { background = oval(PURPLE); setImageDrawable(Icon(Lucide.Send, Color.WHITE, 21f, 2.2f)); scaleType = ImageView.ScaleType.CENTER; contentDescription = "Send" }.press().onTap { send() }
        row.addView(sendBtn, lp(dpi(48f), dpi(48f), l = 9f))
        box.addView(row, lp(MATCH, WRAP))
        foot.gravity = Gravity.CENTER; foot.visibility = GONE
        box.addView(foot, lp(MATCH, WRAP, t = 7f))
        return box
    }

    // ═════════════════ shown / hidden (NativePages) ═════════════════
    fun setShown(on: Boolean) {
        if (on == shown) return
        shown = on
        visibility = if (on) VISIBLE else GONE
        sky.move(on)
        if (on) paintMyFace()
        if (on) { checkAccount(); if (appVisible) start() } else { stop(15_000L); hideKeyboard(); closeSheet?.invoke(); closeSheet = null; toolsFor = "" }
    }
    fun onAppVisible(v: Boolean) {
        if (v == appVisible) return
        appVisible = v
        if (!shown) return
        if (v) { checkAccount(); start() } else stop(0L)
    }
    fun onBack(): Boolean {
        if (toolsFor.isNotEmpty()) { openTools(""); return true }
        if (emojiRow.isVisible) { emojiBtn.performClick(); return true }
        if (editing != null || replyTo != null) { dropBar(); return true }
        return false
    }

    /** another account on this phone: nothing of the last one stays */
    private fun checkAccount() {
        val a = myId()
        if (a == account) return
        main.removeCallbacks(again)
        main.removeCallbacks(leave)
        sending = false
        accountEpoch++
        account = a
        list.clear(); me = null; room = 0; loaded = false; failText = ""; hidden.clear(); replyTo = null; editing = null; unseen = 0
        quiet = true; input.setText(""); quiet = false
        all(); paintBar(); paintNew(); paintCentre(); paintFoot()
    }
    private fun paintMyFace() = myFace.set(pages.home.myPhotoRaws())
    private fun myId() = if (Demo.on) "demo-me" else Auth.userId

    private var accountEpoch = 0L
    private val leave = Runnable { if (account.isNotEmpty() && account == myId() && !Demo.on && Api.token.isNotEmpty()) Api.invoke("openChat", JSONObject().put("action", "leave")) { } }
    private fun start() {
        main.removeCallbacks(leave)
        gen++; asking = false; askAgain = false
        ask(true)
    }
    /** off the page: the live channel closes at once, the seat is given back [seatMs] later (a quick look at another tab keeps it) */
    private fun stop(seatMs: Long) {
        gen++; asking = false
        main.removeCallbacks(poll)
        myTyping(false); someTyping(false)
        dropLive()
        main.removeCallbacks(leave)
        if (room > 0) { if (seatMs <= 0) leave.run() else main.postDelayed(leave, seatMs) }
    }

    private val poll = Runnable { if (shown && appVisible) ask(!live) }
    private fun plan() { main.removeCallbacks(poll); if (shown && appVisible) main.postDelayed(poll, if (Demo.on) 600_000L else if (live) 40_000L else Api.pace(8000)) }

    /** my seat, my coins / free texts and (full) the texts */
    private fun ask(full: Boolean) {
        if (asking) { if (full) askAgain = true; return }
        asking = true
        val g = gen
        val from = SystemClock.elapsedRealtime()
        Api.invokeFront("openChat", JSONObject().put("action", "open").put("room", room).put("full", full)) { r ->
            if (g != gen || account != myId()) return@invokeFront
            asking = false
            if (r.ok) {
                failText = ""
                hidden = HashSet(strings(r.data.optJSONArray("hidden")))
                takeMe(r.data.optJSONObject("me"))
                val newRoom = r.data.optInt("room")
                val moved = newRoom != room
                room = newRoom
                r.data.optJSONArray("messages")?.let { takeAll(it, from, moved) }
                loaded = true
                listen(r.data.optString("topic"))
                online()
            } else if (!loaded || r.status == 503) {
                failText = r.data.optString("message").takeIf { it.isNotEmpty() && it.length < 160 } ?: "Couldn't open the chat. Check your internet and try again."
            }
            paintCentre()
            if (askAgain) { askAgain = false; ask(true) } else plan()
        }
    }
    private fun strings(a: JSONArray?): List<String> = if (a == null) emptyList() else (0 until a.length()).map { a.optString(it) }

    private fun takeMe(m: JSONObject?) {
        if (m == null) return
        me = m
        wallet.amount.text = LK.n(m.optDouble("coins", 0.0).toLong())
        paintFoot()
    }
    private val girl: Boolean get() = me?.optBoolean("girl") ?: GoOnlineMode.isGirl(context)

    // ── live ──
    private fun listen(topic: String) {
        if (topic.isEmpty() || Demo.on) { dropLive(); return }
        if (topic == liveTopic) return
        dropLive()
        liveTopic = topic
        val watch = ++subscription
        fun active() = watch == subscription && shown && appVisible && account == myId()
        stopLive = Realtime.table(topic, { d -> if (active()) onLive(d) }) { up ->
            if (!active()) return@table
            val was = live
            live = up
            // (what was written between my last look and this moment is read once)
            if (up && !was && shown) ask(true) else if (!up) plan()
        }
    }
    private var subscription = 0L
    private fun dropLive() { subscription++; stopLive?.invoke(); stopLive = null; liveTopic = ""; live = false }

    private fun onLive(d: JSONObject) {
        val id = d.optString("id")
        when (d.optString("t")) {
            "new" -> d.optJSONObject("m")?.let { add(it) }
            "edit" -> change(id) { it.put("text", d.optString("text")).put("edited", true) }
            "react" -> change(id) { it.put("reactions", d.optJSONObject("reactions") ?: JSONObject()) }
            "del" -> gone(id)
            // (nobody is told who it is; my own comes back too: that one is not "somebody")
            "typing" -> if (d.optString("k") !in myKeys) someTyping(true)
        }
    }

    // ── the list ──
    private fun indexOf(id: String) = if (id.isEmpty()) -1 else list.indexOfLast { it.id == id }
    private fun mine(m: Msg) = m.j.optString("user_id").let { it == myId() || it.isEmpty() }
    private fun change(id: String, f: (JSONObject) -> Unit) { val i = indexOf(id); if (i >= 0) { f(list[i].j); adapter.notifyItemChanged(i) } }
    private fun gone(id: String) {
        val i = indexOf(id)
        if (i >= 0) { list.removeAt(i); adapter.notifyItemRemoved(i) }
        if (replyTo?.id == id || editing?.id == id) dropBar()
        for ((k, m) in list.withIndex()) m.j.optJSONObject("reply_to")?.let { q -> if (q.optString("id") == id) { q.put("text", "Message deleted"); adapter.notifyItemChanged(k) } }
        paintCentre()
    }
    private fun add(j: JSONObject) {
        val who = j.optString("user_id")
        if (who in hidden || indexOf(j.optString("id")) >= 0) return
        // my own text, back from the server: it takes the place of the one waiting on the page
        val key = j.optString("client_key")
        if (who == myId() && key.isNotEmpty()) {
            val i = list.indexOfLast { it.key == key }
            if (i >= 0) { list[i].j = j; list[i].state = OK; adapter.notifyItemChanged(i); return }
        }
        // (texts still on their way stay last)
        var at = list.size
        while (at > 0 && list[at - 1].state != OK) at--
        val end = atEnd() || lm.isSmoothScrolling
        if (who != myId()) someTyping(false, soft = false)   // (the text is here; if another one still types, the sign is back in a moment)
        list.add(at, Msg(j).apply { popIn = 0L }); sides(); adapter.notifyItemInserted(at)
        trim()
        paintCentre()
        if (end) glide() else { unseen++; paintNew() }
    }
    private fun trim() { if (list.size > KEEP) { val n = list.size - KEEP; repeat(n) { list.removeAt(0) }; adapter.notifyItemRangeRemoved(0, n) } }
    private fun takeAll(a: JSONArray, from: Long, moved: Boolean) {
        val end = atEnd() || !loaded || moved
        val got = (0 until a.length()).mapNotNull { a.optJSONObject(it) }.filter { it.optString("user_id") !in hidden }.takeLast(KEEP)
        val ids = got.mapTo(HashSet()) { it.optString("id") }
        val keys = got.mapNotNullTo(HashSet()) { it.optString("client_key").ifEmpty { null } }
        // kept: what came live while the question was on its way, and my texts still going
        val keep = list.filter { if (it.state != OK) it.key !in keys else !moved && it.at >= from && it.id !in ids }
        val same = keep.size + got.size == list.size && got.indices.all { k -> list[k].j.toString() == got[k].toString() }
        if (same) return
        // the first look: the texts on the screen pop in one after another, as in his film
        val first = !loaded || moved
        val was = list.associateBy({ it.id }, { it.left })
        list.clear(); got.mapTo(list) { Msg(it).apply { left = was[id] ?: true } }; list.addAll(keep)
        sides(was.keys)
        if (first) { val n = minOf(7, list.size); for (k in 0 until n) list[list.size - n + k].popIn = 120L + k * 170L }
        all()
        if (end) toEnd()
    }
    @SuppressLint("NotifyDataSetChanged") private fun all() = adapter.notifyDataSetChanged()
    /** left and right take turns; a person who writes twice stays on the side; [kept]: texts that already hang somewhere */
    private fun sides(kept: Set<String> = emptySet()) {
        var side = false; var who = ""
        for ((i, m) in list.withIndex()) {
            val u = m.j.optString("user_id")
            if (mine(m)) { side = false; who = u; continue }   // (mine always hang at the right: the next one comes from the left)
            if ((m.id in kept && m.id.isNotEmpty()) || (kept.isEmpty() && i < list.size - 1 && !m.fresh)) { side = m.left; who = u; m.fresh = false; continue }
            m.left = if (u == who) side else !side
            m.fresh = false; side = m.left; who = u
        }
    }
    /** the green dots: who wrote in the last minutes (looked at again with every answer) */
    private fun online() { for (i in 0 until rv.childCount) (rv.getChildViewHolder(rv.getChildAt(i)) as? Row)?.paintDot() }
    private fun atEnd(): Boolean = list.isEmpty() || lm.findLastVisibleItemPosition() >= list.size - 2
    /** a new text at the foot: the talk moves up softly and makes room for it (the lines go up with it) */
    private fun glide() {
        val low = if (rv.childCount > 0) rv.getChildAt(rv.childCount - 1) else null
        if (Lite.reducedMotion || low == null || !shown) { toEnd(); return }
        unseen = 0; paintNew()
        if (rv.computeVerticalScrollRange() <= rv.height) {
            // few texts, nothing above the edge: the whole talk starts where it stood
            val was = low.top + rv.translationY
            rv.scrollToPosition(last)
            rv.doOnPreDraw {
                val d = was - low.top
                if (low.parent === rv && d > 0f) { rv.animate().cancel(); rv.translationY = d; rv.animate().translationY(0f).setDuration(GLIDE).setInterpolator(android.view.animation.DecelerateInterpolator(1.6f)).start() }
            }
        } else lm.startSmoothScroll(object : androidx.recyclerview.widget.LinearSmoothScroller(context) {
            override fun getVerticalSnapPreference() = SNAP_TO_END
            override fun calculateSpeedPerPixel(m: android.util.DisplayMetrics) = GLIDE / (150f * m.density)
        }.apply { targetPosition = last })
    }
    private fun toEnd() { unseen = 0; paintNew(); if (last >= 0) rv.scrollToPosition(last) }
    /** the last row of the page: a text, or the typing sign under the texts */
    private val last: Int get() = list.size + typing.itemCount - 1

    // ── typing (owner, 31 Dec 2026): I see my own face with the dots; the others see one sign for all, without a face or a name ──
    private var iType = false
    private var someType = false
    /** made-up words that go with my typing and come back with it, so that I know my own; new ones for every text, they say nothing about me */
    private val myKeys = ArrayList<String>().apply { add(newKey()) }
    private fun newKey() = java.util.UUID.randomUUID().toString().take(8)
    private var toldAt = 0L
    private var aloneTill = 0L
    private val iStopped = Runnable { myTyping(false) }
    private val someStopped = Runnable { someTyping(false) }

    private fun typed() {
        if (editing != null || input.text.isBlank()) { myTyping(false); return }
        myTyping(true)
        main.removeCallbacks(iStopped)
        if (Demo.on) return
        main.postDelayed(iStopped, TYPE_MS)
        val now = SystemClock.elapsedRealtime()
        if (!live || room <= 0 || now - toldAt < TELL_MS || now < aloneTill) return
        toldAt = now
        val g = gen
        Api.invoke("openChat", JSONObject().put("action", "typing").put("k", myKeys.last())) { r ->
            if (g != gen || !r.ok) return@invoke
            if (r.data.optBoolean("alone")) aloneTill = SystemClock.elapsedRealtime() + 15_000L   // (nobody here to see it)
            if (r.data.optBoolean("others")) someTyping(true)
        }
    }
    private fun myTyping(on: Boolean, soft: Boolean = true) {
        if (!on) main.removeCallbacks(iStopped)
        if (on == iType) return
        typeRow(on, if (someType) 1 else 0, soft) { iType = on }
    }
    private fun someTyping(on: Boolean, soft: Boolean = true) {
        main.removeCallbacks(someStopped)
        if (on && !Demo.on) main.postDelayed(someStopped, SOME_MS)
        if (on == someType) return
        typeRow(on, 0, soft) { someType = on }
    }
    /** the sign comes: the talk moves up for it; it goes: the talk comes softly down again ([soft]) */
    private fun typeRow(on: Boolean, at: Int, soft: Boolean, set: () -> Unit) {
        val end = atEnd()
        val h = if (on) 0 else rv.findViewHolderForAdapterPosition(list.size + at)?.itemView?.height ?: 0
        set()
        if (on) typing.notifyItemInserted(at) else typing.notifyItemRemoved(at)
        if (!end || !shown) return
        if (on) glide()
        else if (soft && h > 0 && !Lite.reducedMotion) rv.doOnPreDraw {
            rv.animate().cancel(); rv.translationY = -h.toFloat()
            rv.animate().translationY(0f).setDuration(240L).setInterpolator(android.view.animation.DecelerateInterpolator(1.6f)).start()
        }
    }

    private fun paintNew() { newPill.isVisible = unseen > 0; newPill.text = if (unseen == 1) "1 new message" else "$unseen new messages" }
    private val price: Double get() = me?.optDouble("price", 1.0) ?: 1.0
    /** a girl's free texts are over for today: from here a text uses coins, as a boy's does */
    private val freeOver: Boolean get() = girl && me.let { it != null && it.optInt("free_left") <= 0 }
    private fun wasTold() = prefs.getBoolean("told_${myId()}", false)
    private fun needsHint() = (!girl || freeOver) && price > 0 && !wasTold()
    private fun told() { prefs.edit { putBoolean("told_${myId()}", true) }; hint.isVisible = false }
    private fun paintFoot() {
        val m = me
        hint.isVisible = needsHint()
        hintText.text = LK.n(price.toLong()).let { (if (freeOver) "Free texts are over. " else "") + if (it == "1") "Each text uses 1 coin" else "Each text uses $it coins" }
        foot.isVisible = m != null && girl
        if (m != null && girl) m.optInt("free_left").let { foot.text = when { it <= 0 -> "Free texts come back tomorrow"; it == 1 -> "1 free text left today"; else -> "$it free texts left today" } }
    }
    private fun paintCounter() {
        val n = words(input.text.toString())
        counter.isVisible = n > WORDS - 40
        counter.text = "$n/$WORDS"; counter.setTextColor(if (n > WORDS) RED else SUB)
    }
    private fun words(s: String) = s.trim().let { if (it.isEmpty()) 0 else it.split(Regex("\\s+")).size }
    private fun paintCentre() {
        centre.removeAllViews()
        centre.isVisible = list.isEmpty()
        if (list.isNotEmpty()) return
        fun line(t: String) = centre.addView(sdText(context, t, 16f, SUB, bold = false).apply { gravity = Gravity.CENTER; lineHeight(1.15f) }, lp(WRAP, WRAP))
        when {
            failText.isNotEmpty() -> {
                line(failText)
                centre.addView(sdText(context, "Try again", 15f, Color.WHITE).apply { background = rounded(PURPLE, 22f); gravity = Gravity.CENTER; setPadding(dpi(24f), 0, dpi(24f), 0) }.press().onTap { failText = ""; paintCentre(); ask(true) }, lp(WRAP, dpi(44f)))
            }
            !loaded -> centre.addView(TfShimmer.chat(context), lp(LayoutParams.MATCH_PARENT, WRAP))
            else -> line("It's quiet here.\nBe the first to say something 👋")
        }
    }
    private fun warn(t: String) {
        warnBox.isVisible = t.isNotEmpty()
        if (t.isEmpty()) return
        val s = android.text.SpannableStringBuilder("Not sent. ").append(t)
        s.setSpan(Compat.typefaceSpan(Ui.bold), 0, 9, 0)
        warnBox.text = s
    }
    private fun say(t: String) = pages.toast.show(t, bottomPx = pages.nav.barPx + dpi(96f))

    // ═════════════════ writing ═════════════════
    private fun addEmoji(e: String) {
        val at = input.selectionStart.let { if (it < 0) input.text.length else it }
        input.text.insert(at, e)
    }
    private fun paintBar() {
        val e = editing; val r = replyTo
        bar.isVisible = e != null || r != null
        sendBtn.setImageDrawable(if (e != null) Icon(Lucide.Check, Color.WHITE, 23f, 2.6f) else Icon(Lucide.Send, Color.WHITE, 21f, 2.2f))
        sendBtn.contentDescription = if (e != null) "Save" else "Send"
        if (e != null) { barTitle.text = "Edit message"; barText.text = flat(e.j) }
        else if (r != null) { barTitle.text = if (mine(r)) "Replying to yourself" else "Replying to ${r.j.optString("name")}"; barText.text = flat(r.j) }
    }
    private fun flat(j: JSONObject) = j.optString("text").replace(Regex("\\s+"), " ").trim()
    private fun setInput(t: String) { quiet = true; input.setText(t); input.setSelection(input.text.length); quiet = false; paintCounter() }
    private fun dropBar() { if (editing != null) setInput(""); editing = null; replyTo = null; paintBar() }
    private fun startReply(m: Msg) {
        if (m.state != OK) return
        openTools("")
        if (editing != null) { editing = null; setInput("") }
        replyTo = m; paintBar(); showKeyboard()
    }
    private fun startEdit(m: Msg) { openTools(""); replyTo = null; editing = m; setInput(m.j.optString("text")); paintBar(); showKeyboard() }

    private fun send() {
        val t = input.text.toString().trim()
        if (t.isEmpty()) return
        val n = words(t)
        if (n > WORDS) { warn("A message can have up to $WORDS words. This one has $n."); return }
        if (DIGITS.containsMatchIn(t)) { warn("Numbers can't be shared in Open Chat."); return }
        editing?.let { saveEdit(it, t); return }
        val m = me
        if (m != null && (!girl || freeOver) && price > 0 && m.optDouble("coins", 0.0) < price) { lowCoins(""); return }
        // (a text shows at once and goes by itself; this many waiting means the internet is gone)
        if (list.count { it.state == SENDING } >= 15) { say("One moment, your last texts are still going."); return }
        val r = replyTo
        val j = JSONObject().put("id", "").put("user_id", myId()).put("text", t).put("girl", girl).put("reactions", JSONObject())
            .put("client_key", "oc" + java.util.UUID.randomUUID().toString().replace("-", ""))
        if (r != null) j.put("reply_to", JSONObject().put("id", r.id).put("user_id", r.j.optString("user_id")).put("name", r.j.optString("name")).put("text", flat(r.j).take(140)))
        myTyping(false, soft = false); myKeys.add(newKey()); if (myKeys.size > 3) myKeys.removeAt(0)
        // (coins are taken from a girl only for a text written when she knew it: the line over the box, or OK before)
        list.add(Msg(j, SENDING).apply { popIn = 0L; pay = !girl || freeOver || wasTold() }); adapter.notifyItemInserted(list.size - 1); trim()
        replyTo = null; setInput(""); warn(""); paintBar(); paintCentre(); glide()
        pump()
    }

    // one text after another, in the order they were written
    private var sending = false
    private val again = Runnable { sending = false; pump() }
    private fun pump() {
        if (sending || account.isEmpty() || account != myId()) return
        val epoch = accountEpoch
        val m = list.firstOrNull { it.state == SENDING } ?: return
        sending = true
        val acc = account
        val p = JSONObject().put("action", "send").put("text", m.j.optString("text")).put("client_key", m.key).put("pay", m.pay)
        m.j.optJSONObject("reply_to")?.let { p.put("reply_to_id", it.optString("id")) }
        Api.invokeSend("openChat", p) { r ->
            if (epoch != accountEpoch || acc != account) return@invokeSend
            if (acc != myId()) { sending = false; return@invokeSend }
            val err = r.data.optString("error")
            when {
                r.ok && r.data.optJSONObject("message") != null -> { r.data.optJSONObject("message")?.let { x ->
                        val i = list.indexOf(m)
                        if (i >= 0) {
                            m.j = x; m.state = OK
                            // (the live copy may have come first)
                            val twin = list.indexOfFirst { it !== m && it.id == m.id }
                            if (twin >= 0) { list.removeAt(twin); adapter.notifyItemRemoved(twin) }
                            adapter.notifyItemChanged(list.indexOf(m))
                        }
                    }
                    if (m.pay && needsHint()) told()   // (written with the line in sight)
                    takeMe(r.data.optJSONObject("me")); sending = false; pump()
                }
                // the short pause between two texts: it goes by itself when the pause is over
                err == "slow" && m.tries < 3 -> {
                    m.tries++
                    main.postDelayed(again, r.data.optLong("wait_ms", 3000L).coerceIn(200L, 10_000L) + 80)
                }
                (r.status == 0 || r.status == 429 || r.status >= 500) && err != "open_chat_off" && m.tries < 2 -> { m.tries++; main.postDelayed(again, if (r.status == 429) Api.busyWaitMs(r) else 1500L * m.tries) }
                r.ok || err == "slow" || r.status == 0 || r.status == 429 || (r.status >= 500 && err != "open_chat_off") -> { m.state = FAILED; list.indexOf(m).let { if (it >= 0) adapter.notifyItemChanged(it) }; sending = false; pump() }
                else -> { sending = false; refused(m, err, r.data) }
            }
        }
    }
    /** the server said no (words, coins, free texts …): the text goes back into the box, nothing was taken */
    private fun refused(m: Msg, err: String, d: JSONObject) {
        takeMe(d.optJSONObject("me"))
        // out of coins / free texts / muted: the ones behind it can't go either
        val out = if (err == "coins" || err == "free_over" || err == "muted" || err == "open_chat_off") list.filter { it.state == SENDING } else listOf(m)
        for (x in out) { val i = list.indexOf(x); if (i >= 0) { list.removeAt(i); adapter.notifyItemRemoved(i) } }
        if (input.text.isBlank() && editing == null) setInput(out.joinToString(" ") { it.j.optString("text") }.take(1600))
        paintCentre()
        val say = d.optString("message").takeIf { it.isNotEmpty() && it.length < 200 } ?: "Something went wrong. Please try again."
        // (free texts just ended: the words are back in the box, the line over it says what the next Send uses)
        if (err == "free_over" && price > 0) warn("")
        else if (err == "coins") lowCoins(if (d.optDouble("free_coins", 0.0) >= 1) say else "") else warn(say)
        pump()
    }
    private fun saveEdit(m: Msg, t: String) {
        if (t == m.j.optString("text")) { dropBar(); return }
        val was = m.j.optString("text"); val wasEdited = m.j.optBoolean("edited")
        editing = null; setInput(""); warn(""); paintBar()
        change(m.id) { it.put("text", t).put("edited", true) }
        Api.invokeSend("openChat", JSONObject().put("action", "edit").put("id", m.id).put("text", t)) { r ->
            if (r.ok) return@invokeSend
            change(m.id) { it.put("text", was).put("edited", wasEdited) }
            if (input.text.isBlank() && replyTo == null && editing == null && indexOf(m.id) >= 0) { editing = m; setInput(t); paintBar() }
            warn(r.data.optString("message").takeIf { it.isNotEmpty() && it.length < 200 } ?: "Couldn't save. Please try again.")
        }
    }

    // ═════════════════ a text: tap, two taps, long press ═════════════════
    private fun openTools(id: String) {
        val old = toolsFor
        if (old == id) return
        toolsFor = id
        indexOf(old).let { if (it >= 0) adapter.notifyItemChanged(it) }
        indexOf(id).let { if (it >= 0) { adapter.notifyItemChanged(it); if (it == list.size - 1) rv.post { rv.scrollToPosition(it) } } }
    }
    private fun canEdit(m: Msg) = mine(m) && m.state == OK && System.currentTimeMillis() - SdRules.ms(m.j.optString("created_date")) < EDIT_MS
    private fun copy(m: Msg) {
        openTools("")
        try {
            (context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("Message", m.j.optString("text")))
            if (android.os.Build.VERSION.SDK_INT < 33) say("Copied")
        } catch (e: Exception) { say("Couldn't copy.") }
    }
    private fun react(m: Msg, emoji: String) {
        if (m.state != OK) return
        val now = m.j.optJSONObject("reactions") ?: JSONObject()
        val old = now.optString(myId())
        if (old == emoji) return
        fun put(e: String) = change(m.id) { j -> val o = j.optJSONObject("reactions") ?: JSONObject().also { j.put("reactions", it) }; if (e.isEmpty()) o.remove(myId()) else o.put(myId(), e) }
        put(emoji)
        Api.invokeSend("openChat", JSONObject().put("action", "react").put("id", m.id).put("emoji", emoji)) { r ->
            if (r.ok) return@invokeSend
            put(old)
            if (r.status in 400..499) r.data.optString("message").takeIf { it.isNotEmpty() && it.length < 120 }?.let { say(it) }
        }
    }
    private fun delete(m: Msg) {
        Api.invoke("openChat", JSONObject().put("action", "delete").put("id", m.id)) { r ->
            if (r.ok || r.status == 404) gone(m.id) else say("Couldn't delete. Please try again.")
        }
    }

    /** a white sheet from the bottom, as the app's others */
    private fun sheet(fill: (LinearLayout, () -> Unit) -> Unit) {
        closeSheet?.invoke()
        hideKeyboard()
        val panel = vbox(context).apply {
            background = One.sheetBg()
            setPadding(dpi(One.SIDE), dpi(10f), dpi(One.SIDE), dpi(20f)); isClickable = true
        }
        panel.addView(One.grabber(context), One.grabberLp())
        var close: () -> Unit = {}
        fill(panel) { close() }
        close = pages.layer.sheet(panel, dim = One.SCRIM, onClose = { closeSheet = null })
        closeSheet = close
    }
    private fun title(t: String) = One.title(context, t, 22f).apply { gravity = Gravity.CENTER; maxLines = 3 }
    private fun note(t: String) = sdText(context, t, 15f, SUB, bold = false).apply { gravity = Gravity.CENTER; lineHeight(1.15f) }
    private fun big(t: String, kind: String = "main", f: () -> Unit) = One.btn(context, t, kind, onClick = f)
    private fun plain(t: String, f: () -> Unit) = One.textBtn(context, t, f)

    private fun holdMenu(m: Msg) {
        if (m.state != OK) return
        openTools("")
        val my = mine(m)
        sheet { p, close ->
            val row = hbox(context)
            val picked = m.j.optJSONObject("reactions")?.optString(myId()).orEmpty()
            for ((i, e) in ChatExtras.REACTIONS.withIndex()) {
                if (i > 0) row.addView(View(context), lp(0, 1, 1f))
                row.addView(sdText(context, e, 25f, Color.BLACK, bold = false).apply {
                    gravity = Gravity.CENTER; background = if (e == picked) oval(One.TINT2) else oval(One.SOFT); contentDescription = "React $e"
                }.press().onTap { close(); react(m, if (e == picked) "" else e) }, lp(dpi(48f), dpi(48f)))
            }
            p.addView(row, lp(MATCH, WRAP, b = 8f))
            fun item(icon: (Int) -> Drawable, t: String, red: Boolean = false, f: () -> Unit) = p.addView(One.menuRow(context, icon, t, danger = red) { close(); f() }, lp(MATCH, WRAP))
            item({ c -> Icon(ChatExtras.REPLY_ICON, c, 22f, 2.1f) }, "Reply") { startReply(m) }
            item({ c -> Tf.lu(Lu.Copy, c, 22f, 2f) }, "Copy") { copy(m) }
            if (my) item({ c -> Icon(Lucide.Trash2, c, 22f) }, "Delete message", true) { delete(m) }
            else {
                item({ c -> Icon(Lucide.Flag, c, 22f) }, "Report", true) { main.postDelayed({ reportSheet(m) }, 260) }
                item({ c -> Icon(Lucide.Ban, c, 22f) }, "Block ${m.j.optString("name")}", true) { main.postDelayed({ blockSheet(m) }, 260) }
            }
        }
    }
    private fun reportSheet(m: Msg) {
        if (!shown) return
        sheet { p, close ->
            p.addView(One.sheetHead(context, "What is wrong?") { close() }, lp(MATCH, WRAP, b = 6f))
            for (r in listOf("Abuse", "Spam", "Sexual content", "Sharing contact details", "Other")) p.addView(One.menuRow(context, null, r) {
                close()
                Api.invoke("openChat", JSONObject().put("action", "report").put("id", m.id).put("reason", r)) { x ->
                    if (x.ok || x.status == 404) { hide(m.j.optString("user_id")); say("Thank you. You won't see their texts any more.") } else say("Couldn't send the report. Please try again.")
                }
            }, lp(MATCH, WRAP))
        }
    }
    private fun blockSheet(m: Msg) {
        if (!shown) return
        val n = m.j.optString("name")
        sheet { p, close ->
            p.addView(title("Block $n?"), lp(MATCH, WRAP))
            p.addView(note("You won't see each other's messages any more."), lp(MATCH, WRAP, t = 8f))
            p.addView(big("Block", "danger") {
                close()
                Api.invoke("moderateUser", JSONObject().put("profile_id", m.j.optString("profile_id")).put("action", "block")) { r ->
                    if (r.ok) { hide(m.j.optString("user_id")); say("$n is blocked.") } else say("Couldn't block. Please try again.")
                }
            }, lp(MATCH, dpi(One.BTN), t = 20f))
            p.addView(plain("Cancel") { close() }, lp(MATCH, dpi(46f), t = 4f))
        }
    }
    /** someone I blocked or reported: their texts leave my page */
    private fun hide(uid: String) {
        if (uid.isEmpty() || uid == myId()) return
        hidden.add(uid)
        if (list.removeAll { it.j.optString("user_id") == uid }) { all(); paintCentre() }
        if (replyTo?.j?.optString("user_id") == uid) dropBar()
    }

    /** a tap on a person (owner: only Reconnect here — no voice call, no video call) */
    private fun person(m: Msg) {
        if (mine(m) || m.state != OK) return
        openTools("")
        val n = m.j.optString("name")
        sheet { p, close ->
            val top = hbox(context, 15f)
            top.addView(RoundPhoto(context, 88f).apply { set(listOf(faceOf(m.j))) }, lp(dpi(88f), dpi(88f)))
            top.addView(title(n).apply { gravity = Gravity.START; oneLine() }, lp(0, WRAP, 1f))
            p.addView(top, lp(MATCH, WRAP, b = 16f))
            if (m.j.optBoolean("girl") != girl) {
                p.addView(big("Reconnect") {
                    close()
                    pages.home.chatWith(JSONObject().put("user_id", m.j.optString("user_id")).put("id", m.j.optString("profile_id")).put("name", n).put("photo", faceOf(m.j)), stay = true) { say(it) }
                }, lp(MATCH, dpi(One.BTN)))
                p.addView(note("Chat and talk with $n in private"), lp(MATCH, WRAP, t = 14f))
            } else p.addView(big("Reply") { close(); startReply(m) }, lp(MATCH, dpi(One.BTN)))   // (a private chat is between a girl and a boy)
        }
    }
    private fun lowCoins(why: String) = sheet { p, close ->
        p.gravity = Gravity.CENTER_HORIZONTAL
        p.addView(ShineCoin(context), lp(dpi(72f), dpi(72f), b = 10f))
        p.addView(title(if (girl) "Free texts are over" else "Your coins are finished"), lp(MATCH, WRAP))
        p.addView(note(why.ifEmpty { if (girl) "Add coins to write now. Your free texts come back tomorrow." else "You can keep reading for free. Add coins to write again." }), lp(MATCH, WRAP, t = 8f))
        p.addView(big("Add coins") { close(); pages.go("/wallet") }, lp(MATCH, dpi(One.BTN), t = 20f))
        p.addView(plain("Keep reading") { close() }, lp(MATCH, dpi(46f), t = 4f))
    }
    private fun faceOf(j: JSONObject): String = MemberPortraits.chosen(j.optString("avatar")) ?: ("asset:" + TrueFindArt.face(j.optBoolean("girl"), j.optString("user_id")))

    private fun showKeyboard() {
        input.requestFocus()
        if (Demo.on) return   // (test pictures: the page without the keyboard over it)
        main.postDelayed({ try { (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(input, InputMethodManager.SHOW_IMPLICIT) } catch (e: Exception) { } }, 60)
    }
    private fun hideKeyboard() {
        input.clearFocus()
        try { (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(windowToken, 0) } catch (e: Exception) { }
    }
    /** the page got smaller or bigger (the keyboard): the last text stays in sight */
    private var lastH = 0
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val end = lastH > 0 && b - t != lastH && atEnd()
        lastH = b - t
        super.onLayout(changed, l, t, r, b)
        if (end) rv.post { toEnd() }
    }

    // ── a text's dotted line (OwnLine): from the face to that person's own bubble ──
    private fun runOf(x: Msg): Float {
        if (x.lineAt == 0L) return 1f
        val k = (SystemClock.uptimeMillis() - x.lineAt) / OwnLine.MS
        if (k >= 1f) { x.lineAt = 0L; return 1f }
        return if (k <= 0f) 0f else OwnLine.ease(k)
    }
    private fun tintOf(x: Msg): Int = if (mine(x)) LINE_MINE else { val f = faceOf(x.j); androidx.core.graphics.ColorUtils.blendARGB(Friend.color(Friend.nameOf(f), f), Color.BLACK, .04f) }

    // ═════════════════ one text ═════════════════
    private inner class Adapter : RecyclerView.Adapter<Row>() {
        override fun getItemCount() = list.size
        override fun getItemViewType(position: Int) = list[position].let { if (mine(it)) 2 else if (it.left) 0 else 1 }
        override fun onCreateViewHolder(parent: ViewGroup, type: Int) = Row(FrameLayout(context), type == 2, type == 0)
        override fun onBindViewHolder(h: Row, position: Int) = h.bind(list[position])
    }

    /** one text: the open face with the name under it, and beside it the bubble in the person's colour; mine is purple, at the right */
    private inner class Row(box: FrameLayout, private val my: Boolean, private val left: Boolean) : RecyclerView.ViewHolder(box) {
        private var m: Msg = Msg(JSONObject())
        private val size = if (my) 58f else if (left) 88f else 70f
        private val maxW = minOf(dpi(252f), resources.displayMetrics.widthPixels - dpi(20f + size + 6f + 26f))
        private val open = OpenFace(context, size)
        private val name = sdText(context, "", 13f, INK)
        private val dot = View(context).apply { background = oval(One.ONLINE) }
        private val who = vbox(context, 0f, Gravity.CENTER_HORIZONTAL).apply { clipChildren = false }
        private val qWho = sdText(context, "", 13f, if (my) Color.WHITE else INK)
        private val qText = sdText(context, "", 13f, if (my) Color.WHITE else INK, bold = false)
        private val quote = vbox(context, 1f)
        private val words = sdText(context, "", 16f, if (my) Color.WHITE else INK, bold = my)
        private val edited = sdText(context, "Edited", 11.5f, if (my) Ui.c("#E4DDFF") else SUB, bold = false)
        private val body = vbox(context)
        private val pill = sdText(context, "", 13f, INK, bold = false)
        private val tools = hbox(context, 8f)
        private val fail = sdText(context, "Not sent · tap to try again", 13f, RED)
        private val shape = TalkBubble(left)
        private val swipe: SwipeRow
        private val col = vbox(context, 0f, if (left) Gravity.START else Gravity.END).apply { clipChildren = false }
        private val own = OwnLine({ ends(it) }, { runOf(m) })
        val face: View get() = who
        val bubble: View = FrameLayout(context).apply { clipChildren = false }

        init {
            box.layoutParams = RecyclerView.LayoutParams(-1, -2)
            // (a new face or bubble pops a little over its size: nothing on the way may cut it, a padding neither)
            box.clipChildren = false; box.clipToPadding = false
            box.setPadding(0, dpi(ROOM), 0, dpi(3f))   // (above each text there is room for the dotted line)
            quote.background = rounded(if (my) Ui.c("#8468FF") else SOFT, 10f); quote.setPadding(dpi(10f), dpi(6f), dpi(10f), dpi(6f))
            qText.maxLines = 2; qText.ellipsize = TextUtils.TruncateAt.END; qWho.oneLine()
            for (t in listOf(qWho, qText)) t.maxWidth = maxW - dpi(48f)
            words.maxWidth = maxW - dpi(28f); words.lineHeight(1.1f)
            quote.addView(qWho, lp(WRAP, WRAP)); quote.addView(qText, lp(WRAP, WRAP))
            body.addView(quote, lp(WRAP, WRAP, t = 2f, b = 6f))
            body.addView(words, lp(WRAP, WRAP))
            body.addView(edited, lp(WRAP, WRAP, t = 2f, gravity = Gravity.END))
            pill.apply { background = rounded(Color.WHITE, 12f, 1f, EDGE); setPadding(dpi(7f), dpi(1f), dpi(7f), dpi(1f)); includeFontPadding = true }
            val wrap = bubble as FrameLayout
            wrap.addView(body, LayoutParams(-2, -2))
            wrap.addView(pill, LayoutParams(-2, -2, Gravity.BOTTOM or (if (left) Gravity.END else Gravity.START)).apply { leftMargin = dpi(12f); rightMargin = dpi(12f) })
            val side = if (left) Gravity.START else Gravity.END
            col.addView(wrap, lp(WRAP, WRAP))
            col.addView(tools, lp(WRAP, WRAP, t = 6f))
            if (my) col.addView(fail, lp(WRAP, WRAP, t = 5f, r = 14f))
            // the face, and under it its dot and name
            who.addView(open, lp(dpi(size), dpi(size)))
            if (!my) {
                val under = hbox(context, 5f, Gravity.CENTER)
                under.addView(dot, lp(dpi(7f), dpi(7f)))
                name.oneLine(); name.maxWidth = dpi(size + 6f)
                under.addView(name, lp(WRAP, WRAP))
                who.addView(under, lp(WRAP, WRAP, t = 1f))
            }
            val line = hbox(context, 0f, side or Gravity.TOP).apply { clipChildren = false }
            val w = if (my) size else size + 12f
            if (left) { line.addView(who, lp(dpi(w), WRAP)); line.addView(col, lp(WRAP, WRAP, t = 8f)) }
            else { line.addView(col, lp(WRAP, WRAP, t = if (my) 2f else 4f)); line.addView(who, lp(dpi(w), WRAP)) }
            line.background = own
            line.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> own.invalidateSelf() }
            fun arrow() = ImageView(context).apply { setImageDrawable(Icon(ChatExtras.REPLY_ICON, PURPLE, 17f, 2.2f)); scaleType = ImageView.ScaleType.CENTER; background = oval(SOFT) }
            swipe = SwipeRow(context, line, arrow() to arrow(), true, { startReply(m) }, { holdMenu(m) }, { openTools("") },
                key = "oc" + System.identityHashCode(this), target = body, onDouble = { react(m, "❤️") })
            swipe.clipChildren = false; swipe.clipToPadding = false
            box.addView(swipe, FrameLayout.LayoutParams(-1, -2))
            body.setOnClickListener { swipe.tapLater { if (m.state == OK) openTools(if (toolsFor == m.id) "" else m.id) } }
            if (!my) { who.setOnClickListener { person(m) }; Ui.pressable(open, .95f); open.setOnClickListener { person(m) } }
            fail.setOnClickListener { m.state = SENDING; m.tries = 0; indexOfMsg()?.let { adapter.notifyItemChanged(it) }; pump() }
        }
        /** where my dotted line starts (at the face) and ends (under the bubble) */
        private fun ends(e: FloatArray): Boolean {
            if (body.width == 0 || tools.isVisible || fail.isVisible) return false
            val tail = Ui.dp(TalkBubble.TAIL); val x = (col.left + bubble.left + body.left).toFloat()
            val l = x + if (left) tail else 0f; val r = x + body.width - if (left) 0f else tail
            val inside = minOf((r - l) * .5f, Ui.dp(104f))
            e[2] = if (left) l + inside else r - inside
            e[3] = col.top + bubble.top + body.bottom + Ui.dp(3f)
            val face = Ui.dp(size); val mid = who.left + open.left + face / 2f
            if (e[3] < who.top + face * .86f) { e[0] = mid + (if (left) 1f else -1f) * face * .40f; e[1] = who.top + face * .84f }
            else { e[0] = mid; e[1] = who.bottom + Ui.dp(4f) }   // (a tall bubble: from under the name)
            return true
        }

        /** wrote something in the last five minutes */
        fun paintDot() { if (!my) dot.isVisible = System.currentTimeMillis() - SdRules.ms(m.j.optString("created_date")) < 5 * 60_000L }
        private fun indexOfMsg() = list.indexOf(m).takeIf { it >= 0 }

        private var was: Msg? = null
        fun bind(x: Msg) {
            m = x
            val j = x.j
            val text = j.optString("text")
            if (my) { open.set(pages.home.myPhotoRaws()); shape.colors(PURPLE, 0) }
            else {
                val f = faceOf(j)
                open.set(f); open.contentDescription = "Open ${j.optString("name")}"
                name.text = j.optString("name"); paintDot()
                shape.colors(Color.WHITE, androidx.core.graphics.ColorUtils.blendARGB(Friend.color(Friend.nameOf(f), f), Color.BLACK, .06f))
            }
            if (x.popIn >= 0L) {
                // first the face, then its bubble, then the line from the one to the other
                x.lineAt = if (Lite.reducedMotion) 0L else SystemClock.uptimeMillis() + x.popIn + 520L
                ChatFloat.enter(who, bubble, left, x.popIn); x.popIn = -1L
            } else if (indexOfMsg() != null && was !== x) ChatFloat.rest(who, bubble)
            own.paint(tintOf(x))
            val again = was === x
            was = x
            val q = j.optJSONObject("reply_to")
            quote.isVisible = q != null
            if (q != null) { qWho.text = if (q.optString("user_id") == myId()) "You" else q.optString("name"); qText.text = q.optString("text").replace(Regex("\\s+"), " ") }
            // only emojis (up to 5): big, without a bubble
            val n = if (q == null) ChatExtras.emojiCount(text) else 0
            val bigOne = n in 1..ChatExtras.BIG_MAX
            words.text = text
            words.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dp(if (bigOne) ChatExtras.bigSize(n) else 16f))
            body.background = if (bigOne) null else shape
            val tail = dpi(TalkBubble.TAIL)
            if (bigOne) body.setPadding(tail, 0, tail, 0) else body.setPadding(dpi(14f) + (if (left) tail else 0), dpi(11f), dpi(14f) + (if (left) 0 else tail), dpi(14f))
            edited.isVisible = j.optBoolean("edited") && !bigOne
            body.contentDescription = if (my) "You: $text" else "${j.optString("name")}: $text"
            val re = reactionsText(j.optJSONObject("reactions"))
            // (a new ❤️ jumps up)
            if (re.isNotEmpty() && pill.text.toString() != re && pill.isVisible.not() && !Lite.reducedMotion && again && x.state == OK) { pill.scaleX = .3f; pill.scaleY = .3f; pill.animate().scaleX(1f).scaleY(1f).setDuration(300).setInterpolator(android.view.animation.OvershootInterpolator(3f)).start() }
            pill.isVisible = re.isNotEmpty(); pill.text = re
            (body.layoutParams as LayoutParams).let { val b = if (re.isNotEmpty()) dpi(10f) else 0; if (it.bottomMargin != b) { it.bottomMargin = b; body.layoutParams = it } }
            fail.isVisible = x.state == FAILED
            tools.removeAllViews()
            val opened = toolsFor.isNotEmpty() && toolsFor == x.id
            tools.isVisible = opened
            if (opened) {
                fun tool(t: String, f: () -> Unit) = tools.addView(sdText(context, t, 14f, DEEP).apply { background = rounded(Color.WHITE, 20f, 1f, EDGE); gravity = Gravity.CENTER; setPadding(dpi(16f), 0, dpi(16f), 0) }.press().onTap(f), lp(WRAP, dpi(40f)))
                if (canEdit(x)) tool("Edit") { startEdit(x) }
                if (!my) tool("Reply") { startReply(x) }
                tool("Copy") { copy(x) }
            }
        }
        private fun reactionsText(o: JSONObject?): String {
            if (o == null || o.length() == 0) return ""
            val count = LinkedHashMap<String, Int>()
            for (k in o.keys()) o.optString(k).takeIf { it.isNotEmpty() }?.let { count[it] = (count[it] ?: 0) + 1 }
            val n = count.values.sum()
            val top = count.entries.sortedByDescending { it.value }.take(3).joinToString("") { it.key }
            return if (n > 1) "$top $n" else top
        }
    }

    // ═════════════════ the typing sign ═════════════════
    private inner class TypingAdapter : RecyclerView.Adapter<TypingRow>() {
        override fun getItemCount() = (if (someType) 1 else 0) + (if (iType) 1 else 0)
        override fun getItemViewType(position: Int) = if (someType && position == 0) 0 else 1
        override fun onCreateViewHolder(parent: ViewGroup, type: Int) = TypingRow(hbox(context, 0f, (if (type == 1) Gravity.END else Gravity.START) or Gravity.TOP), type == 1)
        override fun onBindViewHolder(h: TypingRow, position: Int) = h.bind()
    }
    /** mine: my face and the dots in a bubble, at the right; somebody else's: only the dots, never who */
    private inner class TypingRow(row: LinearLayout, private val my: Boolean) : RecyclerView.ViewHolder(row) {
        private val face = OpenFace(context, 58f)
        private val bubble = FrameLayout(context)
        init {
            row.layoutParams = RecyclerView.LayoutParams(-1, -2)
            row.clipChildren = false; row.clipToPadding = false; row.setPadding(0, dpi(14f), 0, dpi(3f))
            bubble.addView(TypingDots(context, if (my) PURPLE else Ui.c("#8F88AD")), LayoutParams(-2, -2))
            if (my) {
                bubble.background = TalkBubble(false).apply { colors(Color.WHITE, LINE_MINE) }
                bubble.setPadding(dpi(15f), dpi(11f), dpi(15f + TalkBubble.TAIL), dpi(14f))
                row.addView(bubble, lp(WRAP, WRAP, t = 2f)); row.addView(face, lp(dpi(58f), dpi(58f)))
            } else {
                bubble.background = rounded(Color.WHITE, 21f, 1.5f, EDGE); bubble.setPadding(dpi(16f), dpi(11f), dpi(16f), dpi(11f))
                row.addView(bubble, lp(WRAP, WRAP, l = 6f))
            }
            row.contentDescription = if (my) "You are typing" else "Someone is typing"
        }
        fun bind() { if (my) face.set(pages.home.myPhotoRaws()); ChatFloat.enter(face, bubble, !my, 0L) }
    }

    // ═════════════════ test pictures ═════════════════
    fun previewOpen(action: String) {
        val my = list.lastOrNull { mine(it) }
        val her = list.lastOrNull { it.j.optString("name") == "Kavya" }
        when (action) {
            "person" -> her?.let { person(it) }
            "same" -> list.lastOrNull { it.j.optString("name") == "Kabir" }?.let { person(it) }
            "tools" -> my?.let { openTools(it.id) }
            "hold" -> my?.let { holdMenu(it) }
            "holdher" -> her?.let { holdMenu(it) }
            "report" -> her?.let { reportSheet(it) }
            "block" -> her?.let { blockSheet(it) }
            "reply" -> her?.let { startReply(it) }
            "edit" -> my?.let { startEdit(it) }
            "emoji" -> emojiBtn.performClick()
            "typing" -> { told(); input.setText("Haan sahi baat"); input.setSelection(input.text.length) }
            "someone" -> { told(); repeat(3) { onLive(JSONObject().put("t", "typing").put("k", "p$it")) } }
            "bothtype" -> { previewOpen("typing"); previewOpen("someone") }
            "mykey" -> { told(); onLive(JSONObject().put("t", "typing").put("k", myKeys.last())) }
            "typesend" -> { previewOpen("bothtype"); main.postDelayed({ send() }, 1200) }
            "typestop" -> { previewOpen("bothtype"); main.postDelayed({ input.setText(""); someTyping(false) }, 1200) }
            "low" -> lowCoins("")
            "first" -> { prefs.edit { clear() }; paintFoot() }
            "firstsent" -> { prefs.edit { clear() }; paintFoot(); setInput("Hello sabko"); send() }
            "number" -> { setInput("Call me 98765 43210"); send() }
            "abuse" -> { told(); setInput("tu blockedword hai"); send() }
            "sent" -> { told(); setInput("Good night everyone"); send(); main.postDelayed({ list.lastOrNull()?.let { react(it, "❤️") } }, 1200) }
            // (the page starts empty and the texts come one after another: the dotted lines grow with them)
            "talk" -> OpenChatDemo.talk().forEachIndexed { i, j -> main.postDelayed({ add(j) }, 1200L + i * 1500L) }
            "long" -> { setInput(List(170) { "chai" }.joinToString(" ")) }
            "keyboard" -> { input.requestFocus(); (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(input, 0) }
        }
    }
}

/** Test pictures only (emulator, no login): a made-up Open Chat. */
object OpenChatDemo {
    private fun iso(minAgo: Long) = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US)
        .apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date(System.currentTimeMillis() - minAgo * 60_000L))
    var scene = ""
    private var n = 0
    private fun msg(who: String, girl: Boolean, text: String, min: Long, reply: JSONObject? = null, react: String = "", many: Int = 0): JSONObject {
        val mine = who == "me"
        val re = JSONObject(); repeat(many) { re.put("p$it", react) }
        return JSONObject().put("id", "oc-${n++}").put("created_date", iso(min)).put("user_id", if (mine) "demo-me" else "demo-oc-$who").put("profile_id", "p-$who")
            .put("name", if (mine) "Ankit" else who).put("avatar", if (mine) "" else who).put("girl", girl).put("text", text).put("reactions", re).put("edited", false)
            .apply { if (reply != null) put("reply_to", JSONObject().put("id", reply.optString("id")).put("user_id", reply.optString("user_id")).put("name", reply.optString("name")).put("text", reply.optString("text"))) }
    }
    private fun me() = JSONObject().put("girl", Demo.girl).put("free_left", if (Demo.girl && scene != "freeover") 27 else 0).put("price", if (Demo.girl && scene != "freeover") 0 else 1).put("coins", if (scene == "nocoins") 0 else 1250)
    fun talk(): List<JSONObject> {
        val s = msg("Sneha", true, "Hi! Kaun kaun jaag raha hai?", 0)
        return listOf(s, msg("Kabir", false, "Main, aur chai bhi khatam 😅", 0, reply = s), msg("Priya", true, "Koi acchi movie batao", 0), msg("Rohan", false, "Comedy dekho, mood accha rahega", 0),
            msg("Kavya", true, "Haan! Thriller ke baad neend nahi aati", 0), msg("Kavya", true, "😂😂", 0), msg("Arjun", false, "Kal match kaun dekhega?", 0), msg("Meera", true, "Main bhi, popcorn ke saath", 0))
    }
    fun function(name: String, p: JSONObject): Api.Result? {
        if (name != "openChat") return null
        fun ok(d: JSONObject) = Api.Result(200, d.put("ok", true), null)
        return when (p.optString("action")) {
            "open" -> {
                if (scene == "off") return Api.Result(503, JSONObject().put("error", "open_chat_off").put("message", "Open Chat is closed for a while. Please come back later."), "open_chat_off")
                n = 0
                val sneha = msg("Sneha", true, "Hi! Kaun kaun abhi tak office mein hai?", 9, react = "❤️", many = 4)
                val a = JSONArray()
                if (scene != "empty") {
                    a.put(msg("Rohan", false, "Kal match kaun kaun dekh raha hai", 16)); a.put(msg("Meera", true, "😂😂", 14))
                    a.put(msg("Nisha", true, "Aaj bahut thand hai yaar", 12)); a.put(msg("Aarav", false, "Good evening everyone", 11)); a.put(sneha)
                    a.put(msg("Kabir", false, "Main, aur chai bhi khatam 😅", 7, reply = sneha)); a.put(msg("Priya", true, "Koi acchi movie batao, weekend ke liye", 5))
                    a.put(msg("me", Demo.girl, "Comedy dekho, mood accha rahega", 3)); a.put(msg("Kavya", true, "Haan! Thriller ke baad neend nahi aati", 1, react = "😂", many = 2))
                }
                if (scene == "speed") for (k in 0 until 180) a.put(msg(listOf("Sneha", "Kabir", "me", "Priya", "Rohan", "Kavya")[k % 6], k % 2 == 0, "Message ${k + 1}: aaj kya kiya? Kal milte hain sab log yahin par", 1, react = if (k % 5 == 0) "❤️" else "", many = if (k % 5 == 0) 2 else 0))
                ok(JSONObject().put("room", 1).put("topic", "oc:1").put("me", me()).put("hidden", JSONArray()).put("messages", a))
            }
            "send" -> if (p.optString("text").contains("blockedword")) Api.Result(422, JSONObject().put("error", "blocked").put("message", "Abusive words aren't allowed. Please be respectful."), "blocked")
                else ok(JSONObject().put("me", me()).put("message", msg("me", Demo.girl, p.optString("text"), 0).put("client_key", p.optString("client_key"))))
            else -> ok(JSONObject())
        }
    }
}
