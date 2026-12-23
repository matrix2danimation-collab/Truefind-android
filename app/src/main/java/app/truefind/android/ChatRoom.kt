package app.truefind.android

import androidx.core.content.edit
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.core.graphics.withSave
import androidx.core.view.isGone

import android.animation.Animator
import android.animation.Keyframe
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputFilter
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Reconnect chat room for one match (/chat/:matchId) — the web's src/pages/ChatRoom.jsx, native.
 * The owner's picture (30 Nov): a white page with a deep purple panel ([ChatPanel]); the video call and voice call
 * buttons sit in the white notch at its top right; their messages are soft see-through bubbles, mine white; the
 * message box is a white pill (smiley · GIF) with a round white send button.
 * Reconnect (owner, 2 Dec 2026): free for girls — her chats are always open. A boy's chat is open once HE
 * reconnected (1 Reconnect from his plan): chat + voice / video call from here. Until then he has 2 free messages
 * ([freeLeft]: the "Hi 👋" sent when he tapped Reconnect, and one more) — then the message box locks. A locked chat
 * still opens and shows everything, but its message box, gifts and call buttons bring up the Reconnect plan card for
 * this person (ReconnectSheet). Our calls with them show between the messages ("You called · Voice · 12 min").
 * Calls from here ring her only while True Find is open or in her Recents; otherwise he is put through to another
 * girl who is online (the call screen does that — CallSession).
 * Messages stream in live. A message with a phone number, ID, email, link or abusive words is NOT sent:
 * it stays only on your side with a red ✕ "Not sent". Text and GIFs only (voice notes and photos sent
 * earlier still show). Tap the photo or the name at the top to open their full profile.
 * Back always returns to Reconnect.
 */
@SuppressLint("ViewConstructor")
class ChatRoom(
    ctx: Context,
    private val host: FrameLayout,
    private val go: (String, JSONObject?) -> Unit,
    private val goBack: () -> Unit,
    private val replace: (String) -> Unit,
) : FrameLayout(ctx) {

    private val main = Handler(Looper.getMainLooper())
    private val layer = SdLayer(host)
    /** the member's Instagram-style profile opens in its own layer (owner, 4 Dec 2026) */
    private val tfLayer = TfLayer(host)
    private val tfToast = TfToast(host)
    private val prefs = ctx.getSharedPreferences("sd", 0)

    // ── state (same names as the web) ──
    var matchId = ""; private set
    /** pinned to the top of my chat list (pinChat, only for me) */
    private var pinned = false
    private var pinBusy = false
    private var other: JSONObject? = null
    private var otherPhotoRaw = ""
    private val messages = ArrayList<JSONObject>()
    private class Pending(val id: String, val gif: Gif)
    private val pending = ArrayList<Pending>()
    private var held = ArrayList<JSONObject>()
    private var loading = true
    private var error = ""
    private var sendFailed = false
    private var balance: Int? = null
    private var lowCoins = false
    private var chatApp = "secret"
    private var otherTyping = false
    private var blockRow: JSONObject? = null
    private var gifOpen = false
    private var gifTab = "sweet"
    private var meId = ""
    private var gen = 0
    /** Reconnect (owner, 30 Nov): this chat is open — one of the two reconnected (getChats "open") */
    private var open = true
    /** our calls with this person, newest first (reconnect "calls"): shown between the messages */
    private val calls = ArrayList<JSONObject>()
    /** each chat's calls as last seen (this run of the app): a chat opened again shows them at once, and the server's
     *  answer then changes nothing when they are the same */
    private val lastCalls = HashMap<String, List<JSONObject>>()
    /** "voice" / "video" while a call from the notch is being started */
    private var callBusy = ""
    private var callHandle: CallStart.Handle? = null
    /** a Reconnect chat that is not open for me yet: calls, reactions, edits ask for a Reconnect first */
    private val locked get() = sdLook && !open
    /** a boy's free messages still left in a chat that is not open for him (2: none sent yet) */
    private var freeLeft = 0
    /** no free messages here because today's 3 free chats are used up (owner, 7 Dec 2026: "रोज़ सिर्फ़ 3 लड़कियों तक") */
    private var freeLimit = false
    /** the message box too (no free message left) */
    private val boxLocked get() = locked && freeLeft < 1
    // ── like Instagram (owner, 1 Dec) ──
    /** the message whose small Edit · Copy shows (a tap on my message), by its key */
    private var actionsFor = ""
    /** swipe to reply: the message being answered (its box shows over the message box) */
    private var replyTo: JSONObject? = null
    /** Edit: my message whose words are being changed (they are in the message box) */
    private var editing: JSONObject? = null
    /** each message's row on screen, by the message's id (a reply's quote scrolls up to it) */
    private val rowViews = HashMap<String, View>()
    /** the long press's row of emojis, over the chat */
    private var reactLayer: View? = null
    /** the box's words are being set by the app (a draft, an edit): no "typing…" for that */
    private var quietText = false

    // ── the look: a Reconnect chat wears the maroon and blush of the owner's picture (23 Nov);
    //    True Find's own chats keep the pink they had. Every colour below asks which one it is. ──
    private val sdLook get() = chatApp != "truefind"
    private val pk: SdPal get() = if (sdLook) K else KP
    // theme 36 (owner, 1 Dec 2026: the 36 colours everywhere): True Find's own chats' pinks take the 36 purples too
    private fun pc(hex: String): Int = Rs.c(hex)
    private fun pa(a: Int, r: Int, g: Int, b: Int): Int = Rs.argb(a, r, g, b)
    /** words and icons drawn straight on the page (not on a card): black on the blush, white on the pink */
    private val onBg get() = if (sdLook) Rs.INK else Color.WHITE
    private fun ckBtn(radiusDp: Float, ring: Int? = null): GradientDrawable = if (sdLook) K.btn(radiusDp).apply { if (ring != null) setStroke(Ui.dpi(2f), ring) } else CK.btn(radiusDp, ring)
    private fun ckOval(): GradientDrawable = if (sdLook) K.badge() else CK.btnOval()
    private fun ckPill(radiusDp: Float): GradientDrawable = if (sdLook) K.btn(radiusDp) else CK.pill(radiusDp)
    /** the phone's strips around this chat: white behind the clock (the page's own white over the panel), the
     *  panel's purple over the phone's buttons (a page open over the chat: its off-white); True Find's own chats:
     *  white as before (null) */
    val stripTop: Int? get() = if (!sdLook) KP.PAGE[0] else if (layer.pageOpen) Rs.BG_TOP else Color.WHITE   // theme 36: True Find's own chats: their purple top under the clock (was white)
    val stripBottom: Int? get() = if (!sdLook) null else if (layer.pageOpen) Rs.BG_END else ChatPanel.PURPLE
    var onStrip: (() -> Unit)? = null

    // ── views ──
    private val headPhoto = RoundPhoto(ctx, 43f)
    private val headRing = FrameLayout(ctx)
    private val headDot = View(ctx)
    private val headName = sdText(ctx, "", 20f, Color.WHITE).oneLine()
    private var headBack: ImageView? = null
    private val headStatus = LinearLayout(ctx)
    private val menuBtn = ImageView(ctx)
    private val errorBox = vbox(ctx, 0f, Gravity.CENTER_HORIZONTAL)
    private val scroll = ScrollView(ctx)
    private val listWrap = vbox(ctx, 6f)
    private val infoBox = vbox(ctx, 0f, Gravity.CENTER_HORIZONTAL)
    private val emptyBox = vbox(ctx, 0f, Gravity.CENTER_HORIZONTAL)
    private val listCol = vbox(ctx, 6f)
    private val tailCol = vbox(ctx, 6f)
    private val spinner = ProgressBar(ctx).apply { indeterminateTintList = android.content.res.ColorStateList.valueOf(pk.rose) }
    private val failBtn = sdText(ctx, "Message didn't send. Check your internet and tap to try again.", 14.5f, CK.red)
    private val tray = FrameLayout(ctx)
    private val composer = FrameLayout(ctx)
    private val input = EditText(ctx)
    private val counter = sdText(ctx, "", 12f, pk.soft, bold = false)
    private val gifBtn = sdText(ctx, "GIF", 14f, pk.hot)
    // Reconnect's look (23 Nov): the gifts on their own round button, a smiley for a row of quick emojis
    private val backdrop = PinkBackdrop(ctx)
    private val headBand = FrameLayout(ctx)
    private val headWhite = FrameLayout(ctx)
    private val giftBtn = ImageView(ctx)
    private val emojiBtn = ImageView(ctx)
    private val emojiBar = android.widget.HorizontalScrollView(ctx)
    private var emojiOpen = false
    private var lookNow: Boolean? = null
    private val unblockBtn = sdText(ctx, "Unblock", 15f, Color.WHITE)
    private val sendBtn = FrameLayout(ctx)
    private val sendIcon = ImageView(ctx)
    private val sendSpin = ProgressBar(ctx).apply { indeterminateTintList = android.content.res.ColorStateList.valueOf(Color.WHITE) }
    private val inputBox = LinearLayout(ctx)
    private val blockedBar = LinearLayout(ctx)
    /** "Replying to Priya" / "Edit message" with the words, over the message box (✕ takes it away) */
    private val replyBar = LinearLayout(ctx)
    private val replyIcon = ImageView(ctx)
    private val replyTitle = sdText(ctx, "", 13.5f, VIOLET)
    private val replyBody = sdText(ctx, "", 14f, Ui.c("#636D85"), bold = false).oneLine()
    private val blockedText = sdText(ctx, "", 15.5f, pk.ink2, bold = false)
    private var fx: GiftFxView? = null
    // the purple page, and the notch's two round buttons: video call · voice call (owner's picture, 30 Nov)
    private val panel = ChatPanel(ctx)
    private lateinit var headRow: LinearLayout
    private val callBox = LinearLayout(ctx)
    private val videoBtn = FrameLayout(ctx)
    private val phoneBtn = FrameLayout(ctx)
    /** a locked chat: "Chat locked · Reconnect with Priya…" · Unlock, over the message box */
    private val lockBar = LinearLayout(ctx)
    // "Connecting…" / "No internet" under the header, only while the live connection is down (ConnWatch)
    private val conn = ConnWatch()
    private val connBar = sdText(ctx, "", 13.5f, pk.ink2).apply {
        gravity = Gravity.CENTER; setPadding(dpi(12f), dpi(7f), dpi(12f), dpi(7f))
        background = rounded(pc("#FFF7E0"), 14f, 1f, pc("#F5D98B")); visibility = GONE
        contentDescription = "Connection status"
    }
    private var unsubConn: (() -> Unit)? = null
    private val connCheck = Runnable { renderConn() }
    private fun phoneOffline(): Boolean = try {
        val cm = context.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
        @Suppress("DEPRECATION") val ni = cm.activeNetworkInfo
        ni == null || !ni.isConnected
    } catch (e: Exception) { false }
    private fun renderConn() {
        main.removeCallbacks(connCheck)
        val now = android.os.SystemClock.elapsedRealtime()
        val t = if (shownNow && !Demo.on) conn.text(now, phoneOffline()) else ""
        if (t.isEmpty()) connBar.visibility = GONE else { connBar.text = t; connBar.visibility = VISIBLE }
        val w = conn.waitMs(now)
        if (shownNow && w >= 0) main.postDelayed(connCheck, if (t.isEmpty()) w + 50L else 3000L)
    }

    init {
        isClickable = true
        // the safety rules (many large patterns) are built now, off the main thread — not at the first "Send" (ChatSafety.warm)
        safetyWarm()
        addView(backdrop, LayoutParams(-1, -1))
        addView(panel, LayoutParams(-1, -1))
        val colv = vbox(ctx)
        addView(colv, LayoutParams(-1, -1))
        headBand.addView(buildHeader(), LayoutParams(-1, -2))
        headBand.addView(buildCallBox())
        colv.addView(headBand, lp(MATCH, WRAP))
        colv.addView(connBar, lp(WRAP, WRAP, t = 8f, gravity = Gravity.CENTER_HORIZONTAL))
        errorBox.background = rounded(pc("#FFF1F3"), 16f, 1f, pc("#F8B4C2"))
        errorBox.setPadding(dpi(12f), dpi(12f), dpi(12f), dpi(12f)); errorBox.visibility = GONE
        colv.addView(errorBox, lp(MATCH, WRAP, l = 14f, r = 14f, t = 12f))
        scroll.isVerticalScrollBarEnabled = false; scroll.overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS; scroll.isFillViewport = true
        listWrap.setPadding(dpi(12f), dpi(12f), dpi(12f), dpi(8f))
        listWrap.addView(infoBox, lp(MATCH, WRAP))
        listWrap.addView(spinner, lp(dpi(30f), dpi(30f), t = 64f, b = 64f, gravity = Gravity.CENTER_HORIZONTAL))
        listWrap.addView(listCol, lp(MATCH, WRAP))
        listWrap.addView(emptyBox, lp(MATCH, WRAP))
        listWrap.addView(tailCol, lp(MATCH, WRAP))
        scroll.addView(listWrap, LayoutParams(-1, -2))
        // a tap on the messages (not a scroll) closes the GIFs — the web's onClick on the list
        val slop = android.view.ViewConfiguration.get(ctx).scaledTouchSlop
        var downX = 0f; var downY = 0f
        scroll.setOnClickListener {
            if (gifOpen) { gifOpen = false; renderTray() }
            if (actionsFor.isNotEmpty() || reactLayer != null) closeExtras()
        }
        var tapCandidate = false
        scroll.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downX = e.x; downY = e.y; tapCandidate = true }
                MotionEvent.ACTION_MOVE -> if (abs(e.x - downX) >= slop || abs(e.y - downY) >= slop) tapCandidate = false
                MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> tapCandidate = false
                MotionEvent.ACTION_UP -> {
                    if (tapCandidate && abs(e.x - downX) < slop && abs(e.y - downY) < slop) view.performClick()
                    tapCandidate = false
                }
            }
            false
        }
        colv.addView(scroll, lp(MATCH, 0, 1f))
        // the keyboard opening (swipe to reply, Edit, a tap on the box) makes the list shorter: when the newest messages
        // were in view, they stay in view (owner, 1 Dec — the message being answered went under the keyboard)
        scroll.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            val h = bottom - top; val oh = oldBottom - oldTop
            if (oh > 0 && h in 1 until oh) {
                val content = scroll.getChildAt(0)?.height ?: 0
                if (content - scroll.scrollY - oh < dpi(240f)) scroll.post { scroll.scrollTo(0, max(0, content - scroll.height)) }
            }
        }
        failBtn.gravity = Gravity.CENTER; failBtn.background = rounded(pc("#FFF1F3"), 16f, 1f, pc("#F8B4C2")); failBtn.setPadding(dpi(11f), dpi(11f), dpi(11f), dpi(11f))
        failBtn.visibility = GONE; failBtn.onTap { send() }
        colv.addView(failBtn, lp(MATCH, WRAP, l = 12f, r = 12f, t = 4f))
        tray.visibility = GONE
        colv.addView(tray, lp(MATCH, WRAP, l = 10f, r = 10f))
        buildEmojiBar()
        colv.addView(emojiBar, lp(MATCH, dpi(46f), l = 12f, r = 12f, t = 4f))
        buildLockBar()
        colv.addView(lockBar, lp(MATCH, WRAP, l = 12f, r = 12f, t = 6f))
        colv.addView(buildComposer(), lp(MATCH, WRAP))
        // a page over the chat (their profile) has the blush behind the clock; back in the chat, the maroon again
        layer.onChange = { onStrip?.invoke() }
        applyLook()
    }

    /** the parts built once — the page behind, the top band, the message box — in this chat's look (see sdLook) */
    private fun applyLook() {
        val rose = sdLook
        if (lookNow == rose) return
        // bubbles already drawn in the other look are drawn again (the next renderList builds them afresh)
        if (lookNow != null) { listCol.removeAllViews(); tailCol.removeAllViews(); ticks.clear(); shownKeys = emptyList(); trimmed = -1 }
        lookNow = rose
        // Reconnect (owner's picture, 30 Nov): the white page with the purple panel; True Find's own chats: the pink
        panel.visibility = if (rose) VISIBLE else GONE
        backdrop.visibility = if (rose) GONE else VISIBLE
        backdrop.rose = false
        backdrop.dense = false
        headBand.background = null
        headBand.setPadding(0, 0, 0, dpi(if (rose) 9f else 0f))
        // the header on the panel, left of the notch (photo, name) — and the notch's call buttons
        (headRow.layoutParams as? LayoutParams)?.let { p ->
            if (rose) { p.height = dpi(50f); p.topMargin = dpi(ChatPanel.TOP + 15f); p.rightMargin = dpi(ChatPanel.NOTCH_W + 2f) }
            else { p.height = LayoutParams.WRAP_CONTENT; p.topMargin = 0; p.rightMargin = 0 }
            headRow.layoutParams = p
        }
        headRow.setPadding(dpi(2f), dpi(if (rose) 0f else 8f), dpi(4f), dpi(if (rose) 0f else 8f))
        callBox.visibility = if (rose) VISIBLE else GONE
        headWhite.background = oval(pk.tint, 2f, Color.WHITE)
        // theme 36: the Reconnect panel is ice blue, so its words and the back arrow are navy (the pink keeps white)
        headName.setTextColor(if (rose) T36.INK else Color.WHITE)
        headBack?.setImageDrawable(Icon(Lucide.ArrowLeft, if (rose) T36.INK else Color.WHITE, 26f, 2.3f))
        menuBtn.setImageDrawable(Icon(Lucide.MoreVertical, if (rose) T36.INK else Color.WHITE, 24f, 2.6f))
        spinner.indeterminateTintList = android.content.res.ColorStateList.valueOf(if (rose) T36.PRI else pk.rose)
        // no round gift button any more: the GIF chip in the message box opens the gifts (the picture)
        giftBtn.visibility = GONE
        emojiBtn.visibility = if (rose) VISIBLE else GONE
        gifBtn.visibility = VISIBLE
        // the message box: (smiley) message … GIF in Reconnect; GIF message … in the pink
        inputBox.removeAllViews()
        if (rose) {
            inputBox.addView(emojiBtn, lp(dpi(40f), dpi(44f)))
            inputBox.addView(input, lp(0, dpi(48f), 1f))
            inputBox.addView(counter, lp(WRAP, WRAP, r = 4f))
            inputBox.addView(gifBtn, lp(WRAP, dpi(26f), r = 8f))
        } else {
            inputBox.addView(gifBtn, lp(WRAP, dpi(36f)))
            inputBox.addView(input, lp(0, dpi(48f), 1f))
            inputBox.addView(emojiBtn, lp(dpi(38f), dpi(44f)))
            inputBox.addView(counter, lp(WRAP, WRAP, r = 4f))
        }
        inputBox.background = rounded(Color.WHITE, 28f, if (rose) 0f else 1.5f, pk.line)
        inputBox.elevation = if (rose) 0f else Ui.dp(3f)
        inputBox.setPadding(dpi(if (rose) 6f else 6f), 0, dpi(6f), 0)
        inputBox.minimumHeight = dpi(if (rose) 54f else 52f)
        gifBtn.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dp(if (rose) 12.5f else 14f))
        gifBtn.setPadding(dpi(if (rose) 7f else 11f), 0, dpi(if (rose) 7f else 11f), 0)
        input.setTextColor(if (rose) Ui.c("#0D1A3A") else pk.ink); input.setHintTextColor(if (rose) Ui.c("#8F9AB2") else pc("#A8909C"))
        counter.setTextColor(pk.soft)
        (sendBtn.layoutParams as? LinearLayout.LayoutParams)?.let { p -> p.width = dpi(if (rose) 54f else 52f); p.height = p.width; sendBtn.layoutParams = p }
        sendBtn.background = if (rose) oval(T36.PRI) else ckOval()
        paintSendIcon()
        sendSpin.indeterminateTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
        composer.setPadding(dpi(12f), dpi(8f), dpi(12f), dpi(if (rose) 14f else 12f))
        blockedBar.background = rounded(Color.WHITE, 20f, 1f, pk.line); blockedBar.elevation = if (rose) 0f else Ui.dp(3f)
        blockedText.setTextColor(pk.ink2)
        unblockBtn.background = ckPill(19f)
        if (!rose) emojiOpen = false
        renderEmoji()
        renderTray()
        onStrip?.invoke()
    }

    // ── a row of quick emojis over the message box (the smiley in it) ──
    private fun buildEmojiBar() {
        emojiBar.isHorizontalScrollBarEnabled = false; emojiBar.overScrollMode = View.OVER_SCROLL_NEVER
        emojiBar.background = rounded(Color.WHITE, 23f, 1f, Rs.LINE)
        val row = hbox(context).apply { setPadding(dpi(6f), 0, dpi(6f), 0) }
        for (e in EMOJIS) row.addView(TextView(context).apply {
            text = e; setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dp(23f)); setTextColor(Color.BLACK); gravity = Gravity.CENTER; includeFontPadding = false; contentDescription = "Add $e"
        }.onTap { addEmoji(e) }, lp(dpi(42f), dpi(46f)))
        emojiBar.addView(row)
        emojiBar.visibility = GONE
    }
    private fun addEmoji(e: String) {
        if (input.text.length + e.length > 500) return
        val at = input.selectionStart.let { if (it < 0) input.text.length else it }
        input.text.insert(at, e)
    }
    private fun renderEmoji() {
        val on = emojiOpen && sdLook && blockRow == null
        emojiBar.visibility = if (on) VISIBLE else GONE
        emojiBtn.setImageDrawable(Icon(Lucide.Smile, if (on) Rs.M else Rs.SOFT, 23f, 2f))
    }

    // ═════════════ open / close (the route /chat/:id) ═════════════
    fun open(id: String) {
        if (id == matchId && shownNow) return
        Perf.lap("<")
        close()
        Perf.lap("chat open: close the last one")
        matchId = id
        gen++
        val g = gen
        other = null; otherPhotoRaw = ""; messages.clear(); pending.clear(); held = readHeld(id)
        loading = true; error = ""; sendFailed = false; balance = null; lowCoins = false; chatApp = "secret"; otherTyping = false
        blockRow = null; gifOpen = false; gifTab = "sweet"; input.setText(""); shownKeys = emptyList(); trimmed = -1
        closeReactions(); actionsFor = ""; replyTo = null; editing = null; rowViews.clear(); renderReplyBar()
        listCol.removeAllViews(); tailCol.removeAllViews()
        // what was seen of this chat before (the chat list, the last visit) shows at once; the server's answer
        // follows quietly (owner, 20 Nov: the chat took half a minute to show anything)
        pinned = false; pinBusy = false
        open = true; freeLeft = 0; freeLimit = false; calls.clear(); lastCalls[id]?.let { calls.addAll(it) }; callBusy = ""; callHandle = null
        ChatCache.chat(id)?.let { c ->
            pinned = c.optBoolean("pinned", false)
            open = c.optBoolean("open", true)
            freeLeft = c.optInt("free_left", 0)
            freeLimit = c.optBoolean("free_limit", false)
            other = JSONObject((c.optJSONObject("other") ?: JSONObject()).toString())
            chatApp = if (c.optString("app") == "truefind") "truefind" else "secret"
            otherPhotoRaw = SdRules.s(other, "photo")
        }
        // a chat not seen in a list yet (opened from a notification): the look it had last time, so a True Find chat
        // does not flash Reconnect's maroon first
        if (ChatCache.chat(id) == null && prefs.getString("chat_app_$id", "") == "truefind") chatApp = "truefind"
        Perf.lap("chat open: reset, chat details")
        ChatCache.messages(id)?.let { list -> messages.addAll(list.filter { ChatKeep.fresh(it) }); loading = false }
        Perf.lap("chat open: messages from the cache")
        restoreLocals()
        ChatCache.me().takeIf { it.isNotEmpty() }?.let { meId = it }
        shownNow = true
        emojiOpen = false
        // its message notifications go (MsgNotify); a Reply that could not go from one waits in the message box
        MsgNotify.clear(context, id)
        prefs.getString("chat_draft_$id", null)?.takeIf { it.isNotEmpty() }?.let { d ->
            quietText = true; input.setText(d); input.setSelection(d.length); quietText = false
            prefs.edit { remove("chat_draft_$id") }
        }
        Perf.lap("chat open: locals, notifications, draft")
        applyLook()
        Perf.lap("chat open: applyLook")
        renderAll()
        Perf.lap("chat open: renderAll")
        if (!loading) scrollToEnd(false)
        load(g)
        Perf.lap("chat open: load asked")
        // a demo person's chat (testing only): said once each time the app is opened
        if (SdDemoChat.owns(id) && !demoTold) { demoTold = true; main.postDelayed({ if (shownNow && matchId == id) say("Demo chat, for testing: messages stay on this phone.") }, 700) }
        // a line Home left for this chat (owner, 7 Dec 2026: the girl he tapped was offline — the chat and the Hi went to a
        // girl who is online): said here, as Home's own note goes the moment Home hides
        noteOnOpen?.takeIf { it.first == id }?.let { n -> noteOnOpen = null; main.postDelayed({ if (shownNow && matchId == id) say(n.second, "sent", 4500) }, 450) }
        unsubMsg = Realtime.subscribe("Message") { ev -> onMessageEvent(ev) }
        unsubOut = ChatOutbox.watch { it -> onOutbox(it) }
        unsubMatch = Realtime.subscribe("Match") { ev -> onMatchEvent(ev) }
        unsubTyping = Realtime.subscribe("Typing") { ev -> onTypingEvent(ev) }
        conn.state(Realtime.connected, android.os.SystemClock.elapsedRealtime())
        unsubConn = Realtime.onState { up -> conn.state(up, android.os.SystemClock.elapsedRealtime()); renderConn() }
        renderConn()
        main.removeCallbacks(presence); main.postDelayed(presence, 60_000)
        main.removeCallbacks(fallback); main.postDelayed(fallback, 4000)
        Perf.lap("chat open: live updates")
    }
    private var shownNow = false
    private var demoTold = false
    // if the live connection is down, look for new messages every few seconds instead
    // (every 8 s, not 4: each look is a read from the platform's shared allowance, and too many of them made sending "busy")
    private val fallback = object : Runnable { override fun run() { main.postDelayed(this, Api.pace(8000)); if (shownNow && appVisible && !loading && error.isEmpty() && !Realtime.connected && !Demo.on) refreshLatest() } }
    /** by time; my messages still on their way stay at the end (the phone's clock may differ from the server's) */
    private fun sortMessages() { messages.sortWith(compareBy<JSONObject>({ if (it.has("_local")) 1 else 0 }, { SdRules.ms(it.optString("created_date")) })) }
    private fun refreshLatest() {
        val g = gen
        Api.filter("Message", JSONObject().put("match_id", matchId), "-created_date", 30) { m ->
            if (g != gen || !m.ok) return@filter
            val items = m.data.optJSONArray("items") ?: return@filter
            var added = false; var changed = false
            for (i in items.length() - 1 downTo 0) {
                val x = items.optJSONObject(i) ?: continue
                val ix = messages.indexOfFirst { it.optString("id") == x.optString("id") }
                val lx = if (ix < 0) localIndex(x.optString("client_key")) else -1
                if (lx >= 0) { takeSaved(lx, x); changed = true }
                else if (ix < 0) { messages.add(x); added = true } else if (messages[ix].optBoolean("read") != x.optBoolean("read") || ChatExtras.version(messages[ix]) != ChatExtras.version(x)) {
                    val m0 = messages[ix]; x.keys().forEach { k -> m0.put(k, x.get(k)) }; changed = true
                }
            }
            if (added) { sortMessages(); renderAll(); scrollToEnd(true); markRead() } else if (changed) renderList()
        }
    }
    private var unsubMsg: (() -> Unit)? = null
    private var unsubOut: (() -> Unit)? = null
    private var unsubMatch: (() -> Unit)? = null
    private var unsubTyping: (() -> Unit)? = null

    fun close() {
        if (!shownNow) return
        shownNow = false
        // what is on screen now is what shows first next time
        if (matchId.isNotEmpty() && !loading && error.isEmpty()) ChatCache.putMessages(matchId, messages.filter { !it.has("_local") })
        gen++
        unsubOut?.invoke(); unsubOut = null
        unsubMsg?.invoke(); unsubMsg = null; unsubMatch?.invoke(); unsubMatch = null; unsubTyping?.invoke(); unsubTyping = null
        unsubConn?.invoke(); unsubConn = null; main.removeCallbacks(connCheck); connBar.visibility = GONE
        main.removeCallbacks(presence); main.removeCallbacks(fallback); main.removeCallbacks(typingOff); main.removeCallbacks(typingHide); main.removeCallbacks(fxEnd)
        layer.closeAll(); tfLayer.closeAll()
        closeReactions(); actionsFor = ""
        fx?.let { (it.parent as? ViewGroup)?.removeView(it) }; fx = null
        hideKeyboard()
        Voice.stop()
        if (input.text.isNotEmpty() || otherTyping) setTyping(false)
        callHandle?.cancel(); callHandle = null; callBusy = ""
    }

    fun back(): Boolean {
        if (reactLayer != null) { closeReactions(); return true }
        if (actionsFor.isNotEmpty()) { actionsFor = ""; renderList(); return true }
        if (tfLayer.back()) return true
        return layer.back()
    }

    /** the app went to the background / came back: like the web's document.hidden, the minute checks wait */
    private var appVisible = true
    fun onAppVisible(v: Boolean) {
        appVisible = v
        if (v && shownNow) MsgNotify.clear(context, matchId)
        if (!v) { main.removeCallbacks(typingOff); if (input.text.isNotEmpty() && shownNow) setTyping(false) }
    }

    /** test shots only (made-up data): open one part of the chat room, then say so in the test log */
    fun preview(what: String, tries: Int = 0) {
        if ((loading || (other == null && error.isEmpty())) && tries < 40) { postDelayed({ preview(what, tries + 1) }, 300); return }
        if (tries >= 0) { postDelayed({ preview(what, -1) }, 900); return }
        when (what) {
            "gif" -> { gifOpen = true; renderTray() }
            "emoji" -> { emojiOpen = true; renderEmoji() }
            "gifpremium" -> { gifOpen = true; gifTab = "premium"; renderTray() }
            "menu" -> menu()
            "report" -> report()
            "gift" -> gifOf("bouquet")?.let { giftSheet(it) }
            "giftlow" -> { balance = 3; gifOf("crown")?.let { giftSheet(it) } }
            "held" -> { input.setText(R.string.example_mera_number_98765_43210_hai); send() }
            "say" -> { input.setText(R.string.example_hello_kaise_ho); send() }
            // test shot only (owner, 16 Dec 2026): a not-sent message from last night, then a message sent now — the new
            // one shows under it, at the end (it used to stay hidden above the old not-sent ones)
            "heldorder" -> {
                val at = System.currentTimeMillis() - 11 * 3600_000L
                held.add(JSONObject().put("id", "held-pv-1").put("text", "9 8 7").put("reason", "Phone numbers aren't allowed, even in parts.").put("at", at).put("after", "gone-1").put("by", meId))
                held.add(JSONObject().put("id", "held-pv-2").put("text", "two").put("reason", "Phone numbers aren't allowed, even in parts.").put("at", at + 60_000).put("after", "gone-2").put("by", meId))
                renderAll()
                input.setText(R.string.example_hello_kaise_ho); send()
            }
            // after "Reconnect" without a plan (owner, 2 Dec 2026): the "Hi 👋" that went by itself, 1 free message left
            "hi" -> { input.setText(R.string.example_hi); send() }
            // test shot only (owner, 7 Dec 2026): Chat on Home — she was offline, so the chat and the Hi went to a girl who is
            // online (the note held on screen for the picture)
            "homehi" -> { input.setText(R.string.example_hi); send(); hideKeyboard(); postDelayed({ say("Kavya is offline · Hi 👋 sent to Riya, who is online now", "sent", 60_000) }, 1200) }
            // test shot only: one message that did not go (red, tap to try again) and one on its way (the clock)
            "outbox" -> {
                val now = System.currentTimeMillis()
                fun local(key: String, text: String, state: String, ago: Long) = JSONObject().put("id", "local-$key").put("client_key", key).put("match_id", matchId)
                    .put("from_user_id", meId).put("kind", "text").put("text", text).put("created_date", isoOut.format(java.util.Date(now - ago))).put("read", false).put("_local", state)
                messages.add(local("pv-failed", "Kal shaam free ho?", "failed", 40_000).put("_why", "Message didn't send. Check your internet and tap to try again."))
                messages.add(local("pv-sending", "Coffee pe chalein? ☕", "sending", 2_000))
                renderAll(); scrollToEnd(false)
            }
            "saygif" -> gifOf("rose")?.let { sendGifNow(it) }
            "profile" -> profilePage()
            "typing" -> { otherTyping = true; renderHeader(); renderTail(); scrollToEnd(false) }
            "block" -> confirm("block")
            "blocked" -> { blockRow = JSONObject(); renderComposer(); renderList() }
            "sendgif" -> gifOf("bouquet")?.let { sendGifNow(it) }
            "toast" -> say("Message sent.")
            // test only (owner, 8 Dec 2026: the chat showed its middle for a few frames when the server's answer rebuilt it):
            // 30 older messages come in at the top, the list is rebuilt as the answer does it, and the very next drawn
            // frame is checked — the chat must already be at its newest message
            "rebuild" -> {
                val base = System.currentTimeMillis() - 86_400_000L
                for (k in 0 until 30) messages.add(JSONObject().put("id", "pv-old-$k").put("match_id", matchId)
                    .put("from_user_id", if (k % 2 == 0) meId else "other").put("kind", "text").put("text", "Purana message ${k + 1}")
                    .put("created_date", isoOut.format(java.util.Date(base + k * 60_000L))).put("read", true))
                sortMessages()
                renderAll(); scrollToEnd(true)
                var frames = 0
                val look = object : android.view.Choreographer.FrameCallback {
                    override fun doFrame(t: Long) {
                        frames++
                        val end = max(0, listWrap.height - scroll.height)
                        android.util.Log.i("TFDBG", "chat rebuild frame $frames: scroll ${scroll.scrollY} of $end ${if (end - scroll.scrollY <= dpi(4f)) "AT END" else "NOT AT END"}")
                        if (frames < 4) android.view.Choreographer.getInstance().postFrameCallback(this)
                    }
                }
                android.view.Choreographer.getInstance().postFrameCallback(look)
            }
            "error" -> { }
            "locked" -> { open = false; renderAll() }
            "unlock" -> { open = false; renderAll(); openUnlock() }
            "calling" -> { callBusy = "voice"; renderCallBtns() }
            // like Instagram (owner, 1 Dec): a tap on my message (Edit · Copy), the long press's emojis, swipe to reply, Edit
            "msgtap" -> messages.lastOrNull { isMine(it) && kindOf(it) == "text" && !it.has("_local") && ChatExtras.emojiCount(it.optString("text")) == 0 }?.let { toggleActions(it); scrollToEnd(false) }
            "react" -> messages.lastOrNull { !isMine(it) && kindOf(it) == "text" && ChatExtras.emojiCount(it.optString("text")) == 0 }?.let { m ->
                rowViews[m.optString("id")]?.let { row -> scroll.scrollTo(0, (row.top + listCol.top - dpi(260f)).coerceAtLeast(0)); postDelayed({ openReactions(m, (row as ViewGroup).getChildAt(row.childCount - 1).let { c -> (c as? ViewGroup)?.getChildAt(if (m.optJSONObject("reply_to") != null) 1 else 0) ?: c }) }, 400) }
            }
            "reply" -> messages.lastOrNull { !isMine(it) && kindOf(it) == "text" }?.let { startReply(it); hideKeyboard() }
            "liketwice" -> messages.lastOrNull { !isMine(it) && kindOf(it) == "text" && ChatExtras.str(it, "receiver_reaction").isEmpty() }?.let { likeTwice(it) }
            "editing" -> messages.lastOrNull { isMine(it) && kindOf(it) == "text" && !it.has("_local") && ChatExtras.emojiCount(it.optString("text")) == 0 }?.let { startEdit(it); hideKeyboard() }
            "sayreply" -> messages.lastOrNull { !isMine(it) && kindOf(it) == "text" }?.let { startReply(it); input.setText(R.string.example_5_baje_theek_hai); send(); hideKeyboard() }
        }
        android.util.Log.i("TFDBG", "preview open $what")
    }

    private fun load(g: Int) {
        // a busy server (right after a request many calls go out at once) is waited out — up to 6 tries, each after
        // the wait the server named; while the chat is already on screen (from before) nothing else changes
        fun again(r: Api.Result, tries: Int) = !r.ok && tries < (if (r.data.optBoolean("server_busy")) 6 else 2)
        fun waitFor(r: Api.Result) = if (r.data.optBoolean("server_busy")) Api.busyWaitMs(r) else 2500L
        var meReady = meId.isNotEmpty()
        var items: JSONArray? = null
        // the messages show once both they and "who am I" are known (mine on the right, theirs on the left)
        fun showMessages() {
            val a = items ?: return
            if (!meReady || g != gen) return
            items = null
            val fresh = ArrayList<JSONObject>()
            // (chats keep 3 days — owner, 8 Dec 2026: a message older than that is not shown; the server deletes it then)
            for (i in a.length() - 1 downTo 0) a.optJSONObject(i)?.let { if (ChatKeep.fresh(it)) fresh.add(it) }
            val same = !loading && fresh.size == messages.size && fresh.indices.all { fresh[it].optString("id") == messages[it].optString("id") && fresh[it].optBoolean("read") == messages[it].optBoolean("read") && ChatExtras.version(fresh[it]) == ChatExtras.version(messages[it]) }
            ChatCache.putMessages(matchId, fresh)
            if (!same) {
                val wasLoading = loading
                messages.clear(); messages.addAll(fresh)
                restoreLocals()
                loading = false
                renderAll(); if (wasLoading) scrollToEnd(false) else scrollToEnd(true)
            } else if (loading) { loading = false; renderAll() }
            markRead()
        }
        // the NEWEST 100 messages (oldest first on screen) — asked at once, beside the chat's details
        fun page(tries: Int) {
            Api.filter("Message", JSONObject().put("match_id", matchId), "-created_date", 100) { m ->
                if (g != gen) return@filter
                if (again(m, tries + 1)) { main.postDelayed({ if (g == gen) page(tries + 1) }, waitFor(m)); return@filter }
                if (!m.ok) { if (loading) { error = m.error ?: "Could not load chat."; loading = false; renderAll() }; return@filter }
                items = m.data.optJSONArray("items") ?: JSONArray()
                showMessages()
            }
        }
        fun chats(tries: Int) {
            Api.invoke("getChats", JSONObject().put("match_id", matchId).put("only", true)) { r ->
                if (g != gen) return@invoke
                if (again(r, tries + 1)) { main.postDelayed({ if (g == gen) chats(tries + 1) }, waitFor(r)); return@invoke }
                // (known from before: a failed look stays quiet — the chat is on screen and works)
                if (!r.ok) { if (other == null) { error = r.error ?: "Could not load chat."; loading = false; renderAll() }; return@invoke }
                val list = r.data.optJSONArray("chats")
                val chat = (0 until (list?.length() ?: 0)).mapNotNull { list!!.optJSONObject(it) }.firstOrNull { it.optString("match_id") == matchId }
                if (chat == null) { error = "Chat not found."; loading = false; renderAll(); return@invoke }
                ChatCache.putChat(chat)
                open = chat.optBoolean("open", true)
                // (my own messages on their way are counted already by the server once saved)
                freeLeft = if (open) 0 else (chat.optInt("free_left", 0) - ChatOutbox.of(matchId).count { it.state == "sending" }).coerceAtLeast(0)
                freeLimit = !open && chat.optBoolean("free_limit", false)
                other = chat.optJSONObject("other") ?: JSONObject()
                chatApp = if (chat.optString("app") == "truefind") "truefind" else "secret"
                if (chatApp == "truefind" && prefs.getString("chat_app_$matchId", "") != "truefind") prefs.edit { putString("chat_app_$matchId", "truefind") }
                applyLook()
                otherPhotoRaw = SdRules.s(other, "photo")
                Api.invoke("getWallet", JSONObject().put("app", chatApp)) { w -> if (g == gen && w.ok) { balance = w.data.optJSONObject("wallet")?.optInt("coins") ?: 0; renderTray() } }
                // did I block this person?
                if (meId.isNotEmpty()) Api.filter("Block", JSONObject().put("blocker_id", meId), null, 200) { b -> if (g == gen && b.ok) { blockRow = findBlock(b.data.optJSONArray("items")); renderComposer() } }
                renderAll()
            }
        }
        page(0)
        loadCalls(g)
        if (meReady) chats(0)
        else Api.me { u ->
            if (g != gen) return@me
            meId = u.data.optString("id")
            if (meId.isNotEmpty()) ChatCache.setMe(meId)
            meReady = true
            showMessages()
            chats(0)
        }
    }
    /** our calls with this person (the newest 60): they show between the messages */
    private fun loadCalls(g: Int) {
        if (chatApp == "truefind") return
        Api.invoke("reconnect", JSONObject().put("action", "calls").put("match_id", matchId)) { r ->
            // (owner, 8 Dec 2026: opening a chat stopped half way in for half a second. "reconnect" counts as an action,
            // so its answer came at once, in the middle of the chat sliding in, and the whole list was made again there.
            // This answer is only something to show, so it waits until the page has stopped moving, like every other
            // answer that only shows something — and when the calls are the same as before, nothing is made again.)
            PageFx.whenStill("the chat's calls") {
                if (g != gen || !r.ok) return@whenStill
                val a = r.data.optJSONArray("calls") ?: return@whenStill
                val fresh = ArrayList<JSONObject>()
                for (i in 0 until a.length()) a.optJSONObject(i)?.let { fresh.add(it) }
                if (fresh.size == calls.size && fresh.indices.all { fresh[it].toString() == calls[it].toString() }) { lastCalls[matchId] = fresh; return@whenStill }
                val near = (scroll.getChildAt(0)?.height ?: 0) - scroll.scrollY - scroll.height < dpi(220f)
                calls.clear(); calls.addAll(fresh)
                lastCalls[matchId] = fresh
                renderList()
                if (near || loading) scrollToEnd(false)
            }
        }
    }
    private fun markRead() {
        if (meId.isEmpty()) return
        Api.updateMany("Message", JSONObject().put("match_id", matchId).put("to_user_id", meId).put("read", false), JSONObject().put("\$set", JSONObject().put("read", true)))
    }
    private fun findBlock(arr: JSONArray?): JSONObject? {
        val o = other ?: return null
        val pid = SdRules.s(o, "profile_id"); val uid = SdRules.s(o, "user_id", "created_by_id")
        for (i in 0 until (arr?.length() ?: 0)) {
            val b = arr!!.optJSONObject(i) ?: continue
            if (listOf("blocked_profile_id", "blocked_id", "blocked_user_id", "profile_id").any { k -> val x = b.optString(k); x.isNotEmpty() && (x == pid || x == uid) }) return b
        }
        return null
    }
    private val otherUserId: String get() {
        val o = other
        SdRules.s(o, "user_id", "created_by_id").let { if (it.isNotEmpty()) return it }
        messages.firstOrNull { it.optString("from_user_id").let { f -> f.isNotEmpty() && f != meId && f != SdDemoChat.SELF } }?.let { return it.optString("from_user_id") }
        messages.firstOrNull { it.optString("to_user_id").let { f -> f.isNotEmpty() && f != meId && f != SdDemoChat.SELF } }?.let { return it.optString("to_user_id") }
        return ""
    }
    /** a message of mine (in a demo chat, testing only, my lines carry SdDemoChat.SELF instead of my id) */
    private fun isMine(m: JSONObject): Boolean = m.has("_local") || m.optString("from_user_id").let { it == meId || it == SdDemoChat.SELF }
    /** a message's place in the list: its one-time key when it has one — the same place while it is on its way and
     *  after the saved copy took its place (no flash, no second fade-in) */
    private fun keyOf(m: JSONObject): String = m.optString("client_key").ifEmpty { m.optString("id") }
    /** the local copy (still on its way / not sent) of the message with this one-time key */
    private fun localIndex(key: String): Int = if (key.isEmpty()) -1 else messages.indexOfFirst { it.has("_local") && it.optString("client_key") == key }
    /** the saved message takes the place of its local copy (a "Not sent" note after it follows it) */
    private fun takeSaved(ix: Int, saved: JSONObject) {
        val was = messages[ix].optString("id")
        messages[ix] = saved
        var moved = false
        for (h in held) if (h.optString("after") == was) { h.put("after", saved.optString("id")); moved = true }
        if (moved) writeHeld()
    }

    // live: new / changed / deleted messages, and "typing…"
    private fun onMessageEvent(ev: Realtime.Event) {
        val d = ev.data
        if (ev.type == "create" && d?.optString("match_id") == matchId) {
            if (messages.none { it.optString("id") == d.optString("id") }) {
                val ix = localIndex(d.optString("client_key"))
                if (ix >= 0) takeSaved(ix, d) else messages.add(d)
                // a new message from them while this chat is on screen: a small "pop" (Sounds.kt, 15 Dec 2026)
                if (ix < 0 && d.optString("to_user_id") == meId && shownNow && appVisible) Sounds.play(Sounds.MESSAGE, 0.5f)
            }
            if (d.optString("to_user_id") == meId) markRead()
            renderAll(); scrollToEnd(true)
        }
        if (ev.type == "update" && d?.optString("match_id") == matchId) {
            val i = messages.indexOfFirst { it.optString("id") == d.optString("id") }
            if (i >= 0) { val m = messages[i]; d.keys().forEach { k -> m.put(k, d.get(k)) }; renderList() }
        }
        if (ev.type == "delete") {
            val id = ev.id.ifEmpty { d?.optString("id").orEmpty() }
            if (messages.removeAll { it.optString("id") == id }) renderAll()
        }
    }
    private val typingHide = Runnable { otherTyping = false; renderHeader(); renderTail() }
    private fun onMatchEvent(ev: Realtime.Event) {
        val d = ev.data ?: return
        if (ev.type != "update" || d.optString("id") != matchId) return
        // Reconnect: I reconnected (on another phone) → the chat opens here too, at once (each boy pays for his own
        // side — owner, 2 Dec 2026: her reconnecting does not open it for me)
        if (!open && meId.isNotEmpty()) d.optJSONArray("open_for")?.let { a ->
            if ((0 until a.length()).any { i -> a.optString(i) == meId }) {
                open = true; freeLeft = 0; ChatCache.chat(matchId)?.put("open", true); renderAll()
            }
        }
        val who = d.optString("typing_user_id"); val at = SdRules.ms(d.optString("typing_at"))
        val fresh = meId.isNotEmpty() && who.isNotEmpty() && who != meId && at > 0 && System.currentTimeMillis() - at < 5000
        otherTyping = fresh
        main.removeCallbacks(typingHide)
        if (fresh) main.postDelayed(typingHide, 5000)
        renderHeader(); renderTail()
        // when they start typing, show the dots (if you're reading the latest messages)
        if (fresh && scroll.getChildAt(0).height - scroll.scrollY - scroll.height < dpi(220f)) main.postDelayed({ scrollToEnd(true) }, 30)
    }
    /** the other phone's own "… is typing" row (Typing table, 24 Nov): the same dots as from the chat's row */
    private fun onTypingEvent(ev: Realtime.Event) {
        val d = ev.data ?: return
        if (ev.type == "delete" || d.optString("match_id") != matchId || meId.isEmpty()) return
        val otherUid = other?.optString("user_id").orEmpty()
        val from = d.optString("created_by_id")
        // only the other person's row, written to me; nothing from someone I blocked (a row without its writer's
        // id is taken when it is written to me for this very chat)
        if (from == meId || (from.isNotEmpty() && otherUid.isNotEmpty() && from != otherUid) || d.optString("to_user_id") != meId || blockRow != null) return
        val at = SdRules.ms(d.optString("updated_date").ifEmpty { d.optString("typing_at") })
        val fresh = d.optBoolean("typing", false) && at > 0 && System.currentTimeMillis() - at < 5000
        otherTyping = fresh
        main.removeCallbacks(typingHide)
        if (fresh) main.postDelayed(typingHide, 5000)
        renderHeader(); renderTail()
        if (fresh && scroll.getChildAt(0).height - scroll.scrollY - scroll.height < dpi(220f)) main.postDelayed({ scrollToEnd(true) }, 30)
    }
    // keep "Online now" / "Last seen …" fresh while the chat is open
    private val presence = object : Runnable {
        override fun run() {
            main.postDelayed(this, Api.pace(60_000))
            if (!shownNow || !appVisible) return
            val g = gen
            Api.invoke("getChats", JSONObject().put("match_id", matchId).put("only", true)) { r ->
                if (g != gen || !r.ok) return@invoke
                val list = r.data.optJSONArray("chats")
                val c = (0 until (list?.length() ?: 0)).mapNotNull { list!!.optJSONObject(it) }.firstOrNull { it.optString("match_id") == matchId }
                val o2 = c?.optJSONObject("other") ?: return@invoke
                other?.let { o -> o.put("online", o2.opt("online")); if (o2.optString("last_active").isNotEmpty()) o.put("last_active", o2.optString("last_active")) }
                // The open conversation follows a portrait change on the same presence refresh.
                if (o2.has("photo") && otherPhotoRaw != SdRules.s(o2, "photo")) {
                    otherPhotoRaw = SdRules.s(o2, "photo")
                    other?.put("photo", otherPhotoRaw)?.put("photo_thumb", o2.optString("photo_thumb"))
                        ?.put("card_avatar", o2.optString("card_avatar"))
                    ChatCache.putChat(c)
                }
                // reconnected meanwhile (by them, or on another phone): the chat opens here too
                if (c.has("open") && c.optBoolean("open") != open) { open = c.optBoolean("open"); if (open) freeLeft = 0; ChatCache.putChat(c); renderAll() } else renderHeader()
            }
        }
    }

    // ═════════════ typing ping ═════════════
    private var typingPing = 0L
    private val typingOff = Runnable { setTyping(false) }
    // "… is typing" is written by this phone itself in its own row (Typing table, 24 Nov): out of this member's
    // own allowance, not the one the whole app shares (the setTyping function wrote the chat for every ping).
    // If the table is not there (the server not updated yet) or a write is refused, setTyping as before.
    private var typingRow = ""            // this phone's row for this chat
    private var typingRowFor = ""         // … and which chat it belongs to
    private var typingDirect = true
    private var typingLooking = false
    private var typingFails = 0
    private fun setTyping(flag: Boolean) {
        if (matchId.isEmpty()) return
        val id = matchId
        val to = other?.optString("user_id").orEmpty()
        if (!typingDirect || Demo.on || SdDemoChat.owns(id) || to.isEmpty() || meId.isEmpty()) { typingByServer(id, flag); return }
        if (typingRowFor != id) { typingRowFor = id; typingRow = "" }
        val data = JSONObject().put("match_id", id).put("to_user_id", to).put("typing", flag).put("typing_at", Tf.isoNow())
        // a refusal or an unknown table: never again in this app run; any other failure twice: the same
        val failed = { r: Api.Result -> r.status in 400..499 && r.status != 408 && r.status != 429 || ++typingFails >= 2 }
        if (typingRow.isNotEmpty()) {
            Api.update("Typing", typingRow, data) { r ->
                if (r.ok) return@update
                typingRow = ""
                if (failed(r)) typingDirect = false
                typingByServer(id, flag)
            }
            return
        }
        if (!flag) return          // no row of ours in this chat yet: nothing to clear (the dots go by themselves after 5 s)
        if (typingLooking) return
        typingLooking = true
        // this phone's row of this chat (made the first time, then only changed)
        Api.filter("Typing", JSONObject().put("match_id", id).put("created_by_id", meId), null, 1) { f ->
            if (!f.ok) { typingLooking = false; if (failed(f)) typingDirect = false; typingByServer(id, flag); return@filter }
            val have = f.data.optJSONArray("items")?.optJSONObject(0)?.optString("id").orEmpty()
            if (have.isNotEmpty()) {
                Api.update("Typing", have, data) { r ->
                    typingLooking = false
                    if (r.ok) { if (typingRowFor == id) typingRow = have } else { if (failed(r)) typingDirect = false; typingByServer(id, flag) }
                }
            } else {
                Api.create("Typing", data) { r ->
                    typingLooking = false
                    val made = r.data.optString("id")
                    if (r.ok && made.isNotEmpty()) { if (typingRowFor == id) typingRow = made } else { if (failed(r)) typingDirect = false; typingByServer(id, flag) }
                }
            }
        }
    }
    private fun typingByServer(id: String, flag: Boolean) { if (id.isNotEmpty()) Api.invoke("setTyping", JSONObject().put("match_id", id).put("typing", flag)) { } }
    private fun onType(v: String) {
        if (quietText) { renderSendState(); return }
        val now = System.currentTimeMillis()
        if (v.trim().isNotEmpty() && now - typingPing > 4000) { typingPing = now; setTyping(true) }
        main.removeCallbacks(typingOff); main.postDelayed(typingOff, 3500)
        renderSendState()
    }

    // ═════════════ held (not sent) messages: only on this phone, 7 days, last 30 ═════════════
    private fun readHeld(id: String): ArrayList<JSONObject> {
        val out = ArrayList<JSONObject>()
        try {
            val a = JSONArray(prefs.getString("cr_held_$id", "[]"))
            for (i in 0 until a.length()) { val h = a.optJSONObject(i) ?: continue; if (h.optString("id").isNotEmpty() && System.currentTimeMillis() - h.optLong("at") < 7L * 24 * 3600_000) out.add(h) }
        } catch (e: Exception) { /* none */ }
        return out
    }
    private fun writeHeld() {
        val list = held.takeLast(30)
        if (list.isEmpty()) prefs.edit { remove("cr_held_$matchId") } else prefs.edit { putString("cr_held_$matchId", JSONArray(list).toString()) }
    }
    /** my own last text messages here (oldest first, last 15 minutes) — for a number sent in pieces (ChatSafety.splitProblem) */
    private fun myRecentTexts(): List<String> {
        val since = System.currentTimeMillis() - ChatSafety.SPLIT_WINDOW_MS
        return messages.filter { isMine(it) && kindOf(it) == "text" && SdRules.ms(it.optString("created_date")).let { ms -> ms <= 0L || ms >= since } }
            .takeLast(ChatSafety.SPLIT_LOOK).map { it.optString("text") }
    }
    private fun holdBack(t: String, reason: String) {
        val h = JSONObject().put("id", "held-${System.currentTimeMillis()}-${(Math.random() * 1e6).toInt()}").put("text", t).put("reason", reason)
            .put("at", System.currentTimeMillis()).put("after", messages.lastOrNull()?.optString("id").orEmpty()).put("by", meId)
        held.add(h); while (held.size > 30) held.removeAt(0)
        writeHeld()
        try { performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS) } catch (e: Exception) { /* fine */ }
        renderAll(); scrollToEnd(true)
    }
    private fun dropHeld(id: String) { held.removeAll { it.optString("id") == id }; writeHeld(); renderAll() }

    // ═════════════ sending ═════════════
    private fun isPrivacyError(d: JSONObject) = d.optString("error") in listOf("privacy_blocked", "blocked", "content_blocked")
    private fun handleSendError(r: Api.Result, restore: Boolean) {
        val d = r.data
        when (d.optString("error")) {
            "insufficient_coins" -> { error = "Not enough balance. This chat costs ₹${d.opt("rate")} per message and you have ₹${d.opt("balance")}."; lowCoins = true; renderError() }
            "user_blocked", "blocked_user" -> say("You can't message this person.", "err")
            "reconnect_required" -> { open = false; freeLeft = 0; freeLimit = d.optBoolean("free_limit", false); ChatCache.chat(matchId)?.put("open", false)?.put("free_left", 0)?.put("free_limit", freeLimit); renderAll(); openUnlock() }
            "verify_required" -> say(d.optString("message").ifEmpty { "Verify your profile to chat." }, "verify")
            "premium_required" -> say(d.optString("message").ifEmpty { "Chat is for Premium members." }, "premium")
            "profile_incomplete" -> say(d.optString("message").ifEmpty { "Add your name, age, state and city to chat." }, "err")
            else -> when {
                isPrivacyError(d) -> say(d.optString("reason").ifEmpty { d.optString("message") }.ifEmpty { "For your safety, numbers, links, IDs and abusive words can't be sent." }, "err")
                restore -> { sendFailed = true; failBtn.text = failText(r); failBtn.visibility = VISIBLE }
                else -> say(d.optString("message").ifEmpty { d.optString("error") }.ifEmpty { "Couldn't send. Check your internet and try again." }, "err")
            }
        }
    }
    /**
     * Sends, and when the answer is a passing failure (no answer from the server, the server busy for a moment —
     * the platform's read limit — or failing for a moment) asks again by itself, 1.2 s and then 3 s later (busy: as
     * long as the server says, up to 8 s), with the message's one-time key, so the server answers with the message
     * it already saved instead of a second copy (owner, 19 Nov:
     * "Message didn't send. Check your internet" while the internet was fine, and it worked after going out and back).
     */
    private fun deliver(payload: JSONObject, price: Int, key: String = newKey(), again: Boolean = false, done: (Api.Result) -> Unit) {
        // one key per message: every retry of this message (by itself, or "tap to try again" with the same words)
        // carries it, so the server finds the copy it may already have saved instead of saving a second one
        payload.put("client_key", key)
        if (again) payload.put("retry", true)
        // App Health (25 Nov): a message that did not send (after its own retries) or took long — only that, never its words
        val t0 = android.os.SystemClock.elapsedRealtime()
        deliverTry(payload, price, 0) { r -> AppHealth.message(r, android.os.SystemClock.elapsedRealtime() - t0, payload.optString("kind")); done(r) }
    }
    private fun newKey() = ChatOutbox.newKey()
    private fun passingFailure(r: Api.Result): Boolean = ChatOutbox.passing(r)
    private fun deliverTry(payload: JSONObject, price: Int, attempt: Int, done: (Api.Result) -> Unit) {
        val forMatch = matchId
        val body = JSONObject(payload.toString()).put("match_id", forMatch)
        if (attempt > 0) body.put("retry", true)
        Api.invokeSend("sendMessage", body) { r ->
            // owner, 23 Nov: "Message didn't send — the chat was busy for a moment" came up although the next tries
            // worked: a busy moment is now waited out longer by itself (up to 6 tries, ~30 s at most) before the
            // red note shows — the same message every time (its one-time key), never a second copy
            if (!r.ok && attempt < 5 && passingFailure(r) && forMatch == matchId) {
                val err = r.data.optString("error")
                val wait = when {
                    r.status == 429 && err == "rate_limited" -> 900L     // sent too fast: just after the 0.6 s gap
                    // the chat busy (the platform's read limit): as long as the server said, up to 10 s — asking
                    // sooner would only be told "busy" again
                    r.status == 429 && (err == "busy" || r.data.optBoolean("server_busy")) -> (r.data.optDouble("retry_after", 3.0) * 1000).toLong().coerceIn(1500L, 10_000L)
                    attempt == 0 -> 1200L
                    attempt == 1 -> 3000L
                    else -> 5000L
                }
                main.postDelayed({ if (forMatch == matchId) deliverTry(payload, price, attempt + 1, done) else done(r) }, wait)
                return@invokeSend
            }
            if (forMatch != matchId) { done(r); return@invokeSend }
            if (r.ok) {
                val w = r.data.optJSONObject("wallet")
                if (w != null) balance = w.optInt("coins") else if (price > 0) balance = balance?.let { max(0, it - price) }
                sendFailed = false; failBtn.visibility = GONE
                main.postDelayed({ scrollToEnd(true) }, 60)
                // the message itself arrives live; show it now if it came back in the answer
                r.data.optJSONObject("message")?.let { m -> if (m.optString("id").isNotEmpty() && messages.none { it.optString("id") == m.optString("id") }) { messages.add(m); renderAll() } }
            }
            done(r)
        }
    }
    /** the red note under the chat when a message could not be sent: the real reason (only "no connection" names the internet) */
    private fun failText(r: Api.Result): String = when {
        r.status == 0 -> "Message didn't send. Check your internet and tap to try again."
        r.status == 429 && r.data.optString("error") == "rate_limited" -> "You're sending messages too fast. Tap to send again."
        r.status == 429 || r.data.optString("error") == "busy" -> "Message didn't send — the chat was busy for a moment. Tap to try again."
        r.status >= 500 -> "Message didn't send — something went wrong on our side. Tap to try again. (${r.status})"
        else -> "Message didn't send. Tap to try again." + (if (r.status > 0) " (${r.status})" else "")
    }
    /**
     * Send (owner, 30 Nov: "क्लिक किया सेंड पर तो तभी सेंड हो जाए, इंस्टाग्राम की तरह इतनी फास्ट"): the message shows in
     * the chat at once, with a small clock, and the box is free for the next one straight away — no round spinner
     * on the button, nothing waits. It goes to the server from [ChatOutbox] (in order, asked again by itself when
     * the internet or the server is gone for a moment); the clock turns into the two ticks when it is saved.
     */
    private fun send() {
        if (boxLocked) { openUnlock(); return }
        if (editing != null) { saveEdit(); return }
        val t = input.text.toString().trim()
        if (t.isEmpty() || other == null || blockRow != null) return
        Perf.lap("<")
        main.removeCallbacks(typingOff); setTyping(false)
        input.setText("")
        Perf.lap("send: the box emptied")
        val problem = ChatSafety.problem(t).ifEmpty { ChatSafety.splitProblem(t, myRecentTexts()) }
        Perf.lap("send: safety check")
        if (problem.isNotEmpty()) { holdBack(t, problem); return }
        // swipe to reply: the message goes with the one it answers (owner, 1 Dec)
        val answering = replyTo?.let { ChatExtras.snapshot(it) }
        if (replyTo != null) { replyTo = null; renderReplyBar() }
        val item = ChatOutbox.add(matchId, t, answering)
        Perf.lap("send: on its way (outbox)")
        messages.add(localOf(item))
        // a free message (not reconnected yet): one less — the box locks after the last one
        if (locked) freeLeft = (freeLeft - 1).coerceAtLeast(0)
        renderAll(); scrollToEnd(true)
        Perf.lap("send: shown")
    }
    private val isoOut = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
    /** the message as it shows while on its way (its "_local": sending / failed) */
    private fun localOf(it: ChatOutbox.Item): JSONObject = JSONObject().put("id", "local-${it.key}").put("client_key", it.key).put("match_id", it.matchId)
        .put("from_user_id", meId).put("to_user_id", other?.optString("user_id").orEmpty()).put("kind", "text").put("text", it.text)
        .put("created_date", isoOut.format(java.util.Date(it.at))).put("read", false)
        .put("_local", it.state).apply { val r = it.result; if (it.state == "failed" && r != null) put("_why", failText(r)); it.reply?.let { q -> put("reply_to", q) } }
    /** my messages still on their way / not sent (ChatOutbox), at the end as they were; one already saved is let go */
    private fun restoreLocals() {
        for (it in ChatOutbox.of(matchId)) {
            if (messages.any { m -> !m.has("_local") && m.optString("client_key") == it.key }) { ChatOutbox.drop(it.key); continue }
            if (localIndex(it.key) < 0) messages.add(localOf(it))
        }
    }
    /** a message of mine on its way changed (ChatOutbox) */
    private fun onOutbox(it: ChatOutbox.Item) {
        if (it.matchId != matchId || !shownNow) return
        val ix = localIndex(it.key)
        when (it.state) {
            "sent" -> {
                // the server's count of my free messages left in this chat (not reconnected yet)
                it.result?.data?.takeIf { d -> d.has("free_left") }?.let { d -> if (!open) freeLeft = d.optInt("free_left") }
                val saved = it.saved
                val have = saved != null && messages.any { m -> m.optString("id") == saved.optString("id") }
                when {
                    ix < 0 -> if (saved != null && saved.optString("id").isNotEmpty() && !have) { messages.add(saved); sortMessages() } else return
                    saved == null || saved.optString("id").isEmpty() || have -> messages.removeAt(ix)
                    else -> takeSaved(ix, saved)
                }
                renderAll()
            }
            "failed" -> {
                val r = it.result ?: return
                if (ix < 0) return // its saved copy is already here (it came live): nothing failed for the member
                val d = r.data
                if (isPrivacyError(d)) {
                    messages.removeAt(ix); ChatOutbox.drop(it.key)
                    holdBack(it.text, d.optString("reason").ifEmpty { d.optString("message") }.ifEmpty { "Numbers, links, IDs and abusive words aren't allowed." })
                    return
                }
                if (!ChatOutbox.passing(r)) {
                    // refused for a reason the member must see (the chat locked again, blocked, …): the words go back in the box
                    messages.removeAt(ix); ChatOutbox.drop(it.key)
                    if (input.text.isEmpty()) { input.setText(it.text); input.setSelection(it.text.length) }
                    handleSendError(r, false); renderAll()
                    return
                }
                messages[ix].put("_local", "failed").put("_why", failText(r))
                renderAll()
            }
            "sending" -> if (ix >= 0) { messages[ix].put("_local", "sending").remove("_why"); renderAll() }
        }
    }
    private fun sendGifNow(g: Gif) {
        if (boxLocked) { openUnlock(); return }
        if (other == null || blockRow != null) return
        val p = Pending("tmp-${System.currentTimeMillis()}", g)
        pending.add(p); renderTail(); main.postDelayed({ scrollToEnd(true) }, 60)
        // a gift sent while answering a message answers it (swipe to reply)
        val answering = replyTo?.optString("id").orEmpty()
        if (replyTo != null) { replyTo = null; renderReplyBar() }
        deliver(JSONObject().put("kind", "gif").put("text", "").put("gif_id", g.id).apply { if (answering.isNotEmpty()) put("reply_to_id", answering) }, g.price) { r ->
            if (!r.ok) {
                val d = r.data; val st = r.status
                val known = d.optString("error") in listOf("insufficient_coins", "privacy_blocked", "blocked", "content_blocked", "user_blocked", "blocked_user")
                if (!known && (st == 400 || (st == 422 && d.optString("reason").isEmpty()))) say("GIFs will work after the one-time server update.", "err") else handleSendError(r, false)
            }
            pending.remove(p); renderTail(); renderTray()
        }
    }

    // ═════════════ like Instagram (owner, 1 Dec): Edit · Copy, reactions, reply ═════════════
    /** a tap on my message: Edit · Copy under it (a second tap, or a tap anywhere else, takes it away) */
    private fun toggleActions(m: JSONObject) {
        if (reactLayer != null) { closeReactions(); return }
        val k = keyOf(m)
        actionsFor = if (actionsFor == k) "" else k
        if (gifOpen) { gifOpen = false; renderTray() }
        renderList()
        // (under the last message it would be under the message box: the list moves up a little to show it)
        if (actionsFor.isNotEmpty()) rowViews[m.optString("id")]?.let { v ->
            main.postDelayed({
                if (v.parent == null) return@postDelayed
                val below = v.bottom + listCol.top + dpi(10f) - (scroll.scrollY + scroll.height)
                if (below > 0) scroll.smoothScrollBy(0, below)
            }, 60)
        }
    }
    /** a tap on the chat's empty part: whatever was open over a message closes */
    private fun closeExtras() {
        var redraw = false
        if (actionsFor.isNotEmpty()) { actionsFor = ""; redraw = true }
        if (gifOpen) { gifOpen = false; renderTray() }
        closeReactions()
        if (redraw) renderList()
    }
    private fun copyMessage(m: JSONObject) {
        actionsFor = ""; renderList()
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("Message", m.optString("text")))
            // (Android 13+ shows its own "Copied" note)
            if (android.os.Build.VERSION.SDK_INT < 33) say("Copied")
        } catch (e: Exception) { say("Couldn't copy.", "err") }
    }

    /** Edit: my message's words go into the message box, "Edit message" over it; Send saves the new words */
    private fun startEdit(m: JSONObject) {
        if (locked) { openUnlock(); return }
        if (blockRow != null) return
        actionsFor = ""; closeReactions(); renderList()
        replyTo = null
        editing = m
        val t = m.optString("text")
        quietText = true; input.setText(t); input.setSelection(t.length); quietText = false
        renderReplyBar()
        showKeyboard()
    }
    /** swipe to reply: "Replying to …" over the message box; the next message (or gift) answers this one */
    private fun startReply(m: JSONObject) {
        if (locked) { openUnlock(); return }
        if (blockRow != null) return
        closeReactions()
        if (actionsFor.isNotEmpty()) { actionsFor = ""; renderList() }
        // (an edit in progress gives way to the reply: its words leave the box)
        if (editing != null) { editing = null; quietText = true; input.setText(""); quietText = false }
        replyTo = m
        renderReplyBar()
        showKeyboard()
    }
    /** ✕ on the box: no reply / the edit is dropped (its words leave the box) */
    private fun cancelBar() {
        if (editing != null) { editing = null; quietText = true; input.setText(""); quietText = false }
        replyTo = null
        renderReplyBar()
    }
    /** the send button: the paper plane — a tick while editing (Instagram's "save") */
    private fun paintSendIcon() {
        val rose = sdLook
        val e = editing != null
        sendIcon.setImageDrawable(if (e) Icon(Lucide.Check, Color.WHITE, 24f, 2.6f) else if (rose) Icon(SEND_SOLID, Color.WHITE, 23f, 1.2f, Color.WHITE) else Icon(Lucide.Send, Color.WHITE, 21f))
        sendIcon.translationX = if (e) 0f else if (rose) Ui.dp(1.5f) else -Ui.dp(2f)
        sendBtn.contentDescription = if (e) "Save" else "Send"
    }
    private fun renderReplyBar() {
        paintSendIcon()
        val e = editing; val r = replyTo
        if (e == null && r == null) { replyBar.visibility = GONE; return }
        replyBar.visibility = VISIBLE
        if (e != null) {
            replyIcon.setImageDrawable(Icon(Lucide.Pencil, VIOLET, 17f, 2.2f))
            replyTitle.setText(R.string.label_chat_room_edit_message)
            replyBody.text = e.optString("text").replace(Regex("\\s+"), " ")
        } else if (r != null) {
            replyIcon.setImageDrawable(Icon(ChatExtras.REPLY_ICON, VIOLET, 17f, 2.2f))
            replyTitle.text = if (isMine(r)) "Replying to yourself" else "Replying to ${firstName.ifEmpty { "them" }}"
            replyBody.text = ChatExtras.shortText(r) { id -> gifOf(id)?.let { g -> "${g.e} ${g.label}" } }
        }
        replyBar.contentDescription = "${replyTitle.text}: ${replyBody.text}"
    }
    private fun showKeyboard() {
        if (boxLocked) return
        input.requestFocus()
        main.postDelayed({ (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showSoftInput(input, 0) }, 60)
    }

    /** Send while editing: the new words show at once; if the server refuses, the old ones come back */
    private fun saveEdit() {
        val m = editing ?: return
        val t = input.text.toString().trim()
        if (t.isEmpty()) return
        // the same check as a new message (the server checks again)
        val problem = ChatSafety.problem(t)
        if (problem.isNotEmpty()) { say(problem, "err"); return }
        editing = null
        quietText = true; input.setText(""); quietText = false
        renderReplyBar()
        main.removeCallbacks(typingOff); setTyping(false)
        val id = m.optString("id")
        val before = m.optString("text"); val beforeAt = ChatExtras.str(m, "edited_at")
        if (t == before) return
        m.put("text", t).put("edited_at", isoOut.format(java.util.Date()))
        renderList()
        Api.invokeSend("messageAction", JSONObject().put("action", "edit").put("message_id", id).put("match_id", matchId).put("text", t)) { r ->
            val now = messages.firstOrNull { it.optString("id") == id }
            if (r.ok) {
                r.data.optJSONObject("message")?.let { ChatExtras.str(it, "edited_at") }?.takeIf { it.isNotEmpty() }?.let { at -> now?.put("edited_at", at) }
                return@invokeSend
            }
            // not saved: the old words again (only if nothing newer came meanwhile)
            if (now != null && now.optString("text") == t) { now.put("text", before).put("edited_at", beforeAt); if (shownNow) renderList() }
            if (!shownNow || matchId != m.optString("match_id", matchId)) return@invokeSend
            val d = r.data
            when {
                isPrivacyError(d) -> say(d.optString("reason").ifEmpty { "Numbers, links, IDs and abusive words aren't allowed." }, "err")
                d.optString("error") == "reconnect_required" -> { open = false; renderAll(); openUnlock() }
                d.optString("error") in listOf("user_blocked", "blocked_user") -> say("You can't message this person.", "err")
                r.status == 0 -> say("Couldn't edit. Check your internet and try again.", "err")
                else -> say(d.optString("message").ifEmpty { "Couldn't edit. Please try again." }, "err")
            }
        }
    }

    /** my emoji on a message (the same one again takes it off) — shows at once, both phones see it live */
    private fun react(m: JSONObject, emoji: String) {
        val field = if (isMine(m)) "sender_reaction" else "receiver_reaction"
        val before = ChatExtras.str(m, field)
        val next = if (before == emoji) "" else emoji
        m.put(field, next)
        renderList()
        val id = m.optString("id")
        Api.invokeSend("messageAction", JSONObject().put("action", "react").put("message_id", id).put("match_id", matchId).put("emoji", next)) { r ->
            if (r.ok) return@invokeSend
            val now = messages.firstOrNull { it.optString("id") == id }
            if (now != null && ChatExtras.str(now, field) == next) { now.put(field, before); if (shownNow) renderList() }
            if (!shownNow) return@invokeSend
            when (r.data.optString("error")) {
                "reconnect_required" -> { open = false; renderAll(); openUnlock() }
                "user_blocked", "blocked_user" -> say("You can't message this person.", "err")
                else -> say(if (r.status == 0) "Couldn't react. Check your internet and try again." else "Couldn't react. Please try again.", "err")
            }
        }
    }

    /** two quick taps on a message: a ❤️ (like Instagram — two taps again leave it on; the long-press row takes it off) */
    private fun likeTwice(m: JSONObject) {
        closeReactions()
        if (actionsFor.isNotEmpty()) { actionsFor = ""; renderList() }
        val field = if (isMine(m)) "sender_reaction" else "receiver_reaction"
        if (ChatExtras.str(m, field) != "❤️") react(m, "❤️")
    }

    /** long press on a message: the six emojis over it (the chat dims a little); a tap on one reacts */
    private fun openReactions(m: JSONObject, anchor: View) {
        closeReactions()
        if (locked) { openUnlock(); return }
        if (blockRow != null) return
        if (actionsFor.isNotEmpty()) { actionsFor = ""; renderList() }
        if (gifOpen) { gifOpen = false; renderTray() }
        hideKeyboard()
        val mine = isMine(m)
        val current = ChatExtras.str(m, if (mine) "sender_reaction" else "receiver_reaction")
        val dim = FrameLayout(context).apply { setBackgroundColor(Color.argb(64, 8, 17, 37)); isClickable = true; elevation = Ui.dp(40f) }
        dim.setOnClickListener { closeReactions() }
        val bar = hbox(context, 2f).apply {
            background = rounded(Color.WHITE, 99f); elevation = Ui.dp(12f); setPadding(dpi(8f), dpi(5f), dpi(8f), dpi(5f)); isClickable = true
            contentDescription = "React to this message"
        }
        for (e in ChatExtras.REACTIONS) {
            val v = sdText(context, e, 27f, Color.BLACK, bold = false).apply {
                gravity = Gravity.CENTER; includeFontPadding = true
                if (e == current) background = oval(Ui.c("#E9E4FF"))
                contentDescription = if (e == current) "Remove $e" else "React $e"
            }
            v.press(0.85f).onTap { closeReactions(); react(m, e) }
            bar.addView(v, lp(dpi(46f), dpi(46f)))
        }
        // over the message (under it when there is no room above, under the header)
        val a = IntArray(2); val o = IntArray(2)
        anchor.getLocationInWindow(a); getLocationInWindow(o)
        val top = a[1] - o[1]
        val barH = dpi(56f)
        val headBottom = headBand.bottom + dpi(8f)
        var y = top - barH - dpi(8f)
        if (y < headBottom) y = top + anchor.height + dpi(8f)
        y = y.coerceIn(headBottom, (height - barH - dpi(90f)).coerceAtLeast(headBottom))
        dim.addView(bar, LayoutParams(-2, -2, Gravity.TOP or (if (mine) Gravity.END else Gravity.START)).apply { topMargin = y; leftMargin = dpi(14f); rightMargin = dpi(14f) })
        addView(dim, LayoutParams(-1, -1))
        reactLayer = dim
        if (!Lite.reducedMotion) {
            dim.alpha = 0f; dim.animate().alpha(1f).setDuration(140).start()
            bar.pivotX = if (mine) Ui.dp(300f) else 0f; bar.pivotY = Ui.dp(28f)
            bar.scaleX = .7f; bar.scaleY = .7f; bar.animate().scaleX(1f).scaleY(1f).setDuration(190).setInterpolator(android.view.animation.OvershootInterpolator(1.6f)).start()
        }
    }
    private fun closeReactions() {
        val v = reactLayer ?: return
        reactLayer = null
        removeView(v)
    }

    /** a tap on a reply's quote: up to the message it answers, which lights up a moment */
    private fun jumpTo(id: String) {
        closeExtras()
        val v = rowViews[id]
        // (an older message not made yet: the rest of the chat is made now, then the jump)
        if ((v == null || v.parent == null) && trimmed > 0) { trimmed = 0; renderList(); main.post { jumpTo(id) }; return }
        if (v == null || v.parent == null || !v.isAttachedToWindow) { say("That message is further up in the chat."); return }
        val y = (v.top + listCol.top - dpi(90f)).coerceAtLeast(0)
        scroll.smoothScrollTo(0, y)
        if (Lite.reducedMotion) return
        main.postDelayed({
            v.animate().scaleX(1.04f).scaleY(1.04f).alpha(.55f).setDuration(160).withEndAction {
                v.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(220).start()
            }.start()
        }, 320)
    }

    // ═════════════ header ═════════════
    private fun buildHeader(): View {
        // on a phone 360 wide (most small ones) "Simran" had room for two letters only: less room round the photo and the menu (23 Dec 2026)
        val small = resources.displayMetrics.widthPixels / Ui.density < 390f
        val face = if (small) 44f else 48f
        val row = hbox(context, if (small) 5f else 8f).apply { setPadding(dpi(2f), dpi(8f), dpi(4f), dpi(8f)) }
        headRow = row
        row.addView(ImageView(context).apply { headBack = this; setImageDrawable(Icon(Lucide.ArrowLeft, Color.WHITE, 26f, 2.3f)); scaleType = ImageView.ScaleType.CENTER; contentDescription = "Back to chats" }
            .press().onTap { goBack() }, lp(dpi(if (small) 36f else 44f), dpi(44f)))
        val ph = FrameLayout(context)
        headRing.setPadding(dpi(2.5f), dpi(2.5f), dpi(2.5f), dpi(2.5f))
        val white = headWhite.apply { background = oval(pk.tint, 2f, Color.WHITE); setPadding(dpi(2f), dpi(2f), dpi(2f), dpi(2f)) }
        white.addView(headPhoto, LayoutParams(-1, -1)); headRing.addView(white, LayoutParams(-1, -1))
        ph.addView(headRing, LayoutParams(dpi(face), dpi(face)))
        headDot.background = oval(pk.green, 2.5f, Color.WHITE)
        ph.addView(headDot, LayoutParams(dpi(13f), dpi(13f), Gravity.END or Gravity.BOTTOM).apply { rightMargin = dpi(1f); bottomMargin = dpi(1f) })
        ph.elevation = Ui.dp(3f)
        ph.press().onTap { openProfile() }
        row.addView(ph, lp(dpi(face), dpi(face)))
        val t = vbox(context).apply { setPadding(0, dpi(2f), 0, dpi(2f)) }
        t.addView(headName, lp(WRAP, WRAP))
        headStatus.orientation = LinearLayout.HORIZONTAL; headStatus.gravity = Gravity.CENTER_VERTICAL
        t.addView(headStatus, lp(MATCH, WRAP, t = 1f))
        t.onTap { openProfile() }
        row.addView(t, lp(0, WRAP, 1f))
        menuBtn.setImageDrawable(Icon(Lucide.MoreVertical, Color.WHITE, 24f, 2.6f)); menuBtn.scaleType = ImageView.ScaleType.CENTER; menuBtn.contentDescription = "Chat options"
        menuBtn.press().onTap { gifOpen = false; renderTray(); menu() }
        row.addView(menuBtn, lp(dpi(if (small) 34f else 44f), dpi(44f)))
        return row
    }
    /** the notch's two buttons (owner, 30 Nov): voice call first (white), then video call (black) — rounded squares,
     *  no longer circles */
    private val callOrder get() = listOf(phoneBtn to "voice", videoBtn to "video")
    private fun buildCallBox(): View {
        callBox.orientation = LinearLayout.HORIZONTAL; callBox.gravity = Gravity.CENTER_VERTICAL
        for ((b, type) in callOrder) {
            b.background = if (type == "video") rounded(VIDEO_BLACK, CALL_RADIUS) else rounded(Color.WHITE, CALL_RADIUS, 1.5f, Ui.c("#DBD4FF"))
            b.contentDescription = if (type == "video") "Video call" else "Voice call"
            b.press().onTap { tapCall(type) }
            callBox.addView(b, lp(dpi(ChatPanel.BTN), dpi(ChatPanel.BTN), l = if (type == "voice") 0f else 10f))
        }
        callBox.layoutParams = LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply {
            topMargin = dpi(ChatPanel.BTN_TOP); rightMargin = dpi((ChatPanel.NOTCH_W - ChatPanel.BTN * 2 - 10f) / 2f)
        }
        renderCallBtns()
        return callBox
    }
    private fun renderCallBtns() {
        for ((b, type) in callOrder) {
            b.removeAllViews()
            val ink = if (type == "video") Color.WHITE else T36.PRI
            if (callBusy == type) b.addView(ProgressBar(context).apply { indeterminateTintList = android.content.res.ColorStateList.valueOf(if (type == "video") Color.WHITE else VIOLET) }, LayoutParams(dpi(20f), dpi(20f), Gravity.CENTER))
            else {
                val size = if (type == "video") 21f else 19f
                b.addView(ImageView(context).apply { setImageDrawable(Tf.lu(if (type == "video") Lu.Video else RC.PHONE, ink, size, 1.9f)) }, LayoutParams(dpi(size), dpi(size), Gravity.CENTER))
            }
            b.alpha = if (callBusy.isNotEmpty() && callBusy != type) .5f else 1f
        }
    }
    /** a call button: a locked chat asks for a Reconnect first; an open one rings them */
    private fun tapCall(type: String) {
        if (other == null || callBusy.isNotEmpty()) return
        if (gifOpen) { gifOpen = false; renderTray() }
        if (locked) { openUnlock(); return }
        if (blockRow != null) { say("You blocked ${firstName.ifEmpty { "this person" }}. Unblock to call.", "err"); return }
        if (Demo.on) { say("Test mode: calls ring only in the real app."); return }
        startCall(type)
    }
    /** an open chat's call: it rings their phone (paid by the minute, as every call), then the call screen opens */
    private fun startCall(type: String) {
        val to = otherUserId
        if (to.isEmpty()) return
        hideKeyboard()
        callBusy = type; renderCallBtns()
        val name = SdRules.s(other, "name")
        val photo = otherPhotoRaw
        callHandle = CallStart.start(to, type, "chat") { res ->
            callHandle = null
            callBusy = ""; renderCallBtns()
            if (!shownNow) return@start
            val d = res.data
            val id = d.optJSONObject("call")?.optString("id").orEmpty().ifEmpty { d.optString("call_id") }
            if (res.ok && id.isNotEmpty()) {
                go("/call/$id", JSONObject().put("type", type).put("peer", JSONObject().put("name", name).put("photo", photo)))
                return@start
            }
            val st = res.status
            val err = d.optString("error")
            val who = firstName.ifEmpty { "They" }
            when {
                // (an older server) she is offline: no ring — a message still reaches her
                st == 409 && d.optString("code") == "peer_offline" -> ask("$who is offline right now", "Calls ring only while $who is online. Send $who a message — it reaches her.")
                // my side of the chat is not open (not reconnected): the plan card
                st == 402 && err == "reconnect_required" -> { open = false; ChatCache.chat(matchId)?.put("open", false); renderAll(); openUnlock() }
                CallRules.busyKind(st, err, d.optString("code")) == CallRules.Busy.PEER -> ask("$who is on another call", "Try again in a few minutes, or send $who a message.")
                st == 402 || err == "insufficient_coins" || err == "insufficient_balance" -> {
                    val rate = d.optInt("rate", 0)
                    ask("Add coins to call", if (rate > 0) "${if (type == "video") "Video" else "Voice"} calls cost $rate coins per minute." else "You need coins in your wallet to make this call.", "Add coins") { go("/wallet", null) }
                }
                st == 409 -> CallStart.busyDialog(res, firstName)?.let { (t, x) -> ask(t, x) } ?: ask("Couldn't connect", err.ifEmpty { "Could not start the call. Please try again." })
                st == 403 || st == 404 -> ask("Can't call right now", if (err == "banned") "Your account can't make calls." else err.ifEmpty { d.optString("message") }.ifEmpty { "This person is not available." })
                else -> ask("Couldn't connect", d.optString("message").ifEmpty { err }.ifEmpty { res.error ?: "Something went wrong. Please try again." })
            }
        }
    }
    /** a box in the middle: title, text and OK — or Not now / [action] */
    private fun ask(title: String, text: String, action: String? = null, onAction: () -> Unit = {}) {
        val box = FrameLayout(context).apply { setBackgroundColor(Color.argb(115, 12, 24, 54)); setPadding(dpi(24f), dpi(24f), dpi(24f), dpi(24f)); contentDescription = title }
        val card = vbox(context, 0f, Gravity.CENTER_HORIZONTAL).apply { background = rounded(Color.WHITE, 24f); setPadding(dpi(18f), dpi(22f), dpi(18f), dpi(16f)); elevation = Ui.dp(16f); isClickable = true }
        card.addView(sdText(context, title, 20f, pk.ink).apply { gravity = Gravity.CENTER }, lp(MATCH, WRAP))
        card.addView(sdText(context, text, 15f, pk.sub, bold = false).apply { gravity = Gravity.CENTER; lineHeight(1.2f) }, lp(MATCH, WRAP, t = 8f, b = 18f))
        var close: () -> Unit = {}
        val two = hbox(context, 10f)
        if (action != null) {
            two.addView(sdText(context, "Not now", 16f, pk.ink2).apply { gravity = Gravity.CENTER; background = rounded(Color.WHITE, 14f, 1f, pk.line) }.press().onTap { close() }, lp(0, dpi(48f), 1f))
            two.addView(sdText(context, action, 16f, Color.WHITE).apply { gravity = Gravity.CENTER; background = rounded(VIOLET, 14f) }.press().onTap { close(); onAction() }, lp(0, dpi(48f), 1f))
        } else two.addView(sdText(context, "OK", 16f, Color.WHITE).apply { gravity = Gravity.CENTER; background = rounded(VIOLET, 14f) }.press().onTap { close() }, lp(0, dpi(48f), 1f))
        card.addView(two, lp(MATCH, WRAP))
        box.addView(card, LayoutParams(dpi(340f).coerceAtMost(resources.displayMetrics.widthPixels - dpi(48f)), -2, Gravity.CENTER))
        box.setOnClickListener { close() }
        close = layer.fade(box, z = 85f)
    }

    /** a locked chat, over the message box: 🔒 "Chat locked · Reconnect with Priya to chat…" · Unlock */
    private fun buildLockBar() {
        lockBar.orientation = LinearLayout.HORIZONTAL; lockBar.gravity = Gravity.CENTER_VERTICAL
        lockBar.background = rounded(Color.WHITE, 18f, 1f, T36.LINE)
        lockBar.setPadding(dpi(12f), dpi(10f), dpi(10f), dpi(10f))
        lockBar.visibility = GONE
        lockBar.isClickable = true
        lockBar.setOnClickListener { openUnlock() }
    }
    private fun renderLock() {
        val show = locked && other != null && !loading && error.isEmpty() && blockRow == null
        lockBar.visibility = if (show) VISIBLE else GONE
        if (!show) return
        lockBar.removeAllViews()
        val free = !boxLocked
        lockBar.addView(FrameLayout(context).apply {
            background = oval(T36.TINT)
            addView(ImageView(context).apply { setImageDrawable(Icon(if (free) Lucide.MessageCircleMore else Lucide.Lock, T36.PRI, 16f, 2.2f)) }, LayoutParams(dpi(16f), dpi(16f), Gravity.CENTER))
        }, lp(dpi(34f), dpi(34f)))
        val t = vbox(context)
        // free messages left (not reconnected yet — owner, 2 Dec 2026): "1 free message left", then the lock
        t.addView(sdText(context, if (free) "$freeLeft free message${if (freeLeft == 1) "" else "s"} left" else "Chat locked", 14.5f, T36.INK))
        t.addView(sdText(context, if (free) "Reconnect for unlimited chat, voice call and video call with ${firstName.ifEmpty { "them" }}."
            else if (freeLimit) "Free messages are for 3 people a day. Reconnect with ${firstName.ifEmpty { "them" }} to chat and call."
            else "Reconnect with ${firstName.ifEmpty { "them" }} to chat, voice call and video call again.", 12.5f, LAV, bold = false).lineHeight(1.1f), lp(WRAP, WRAP, t = 2f))
        lockBar.addView(t, lp(0, WRAP, 1f, l = 10f, r = 8f))
        lockBar.addView(sdText(context, "Unlock", 14f, Color.WHITE).apply { gravity = Gravity.CENTER; background = rounded(T36.PRI, 12f); setPadding(dpi(14f), 0, dpi(14f), 0); contentDescription = "Unlock chat" }
            .press().onTap { openUnlock() }, lp(WRAP, dpi(36f)))
        lockBar.contentDescription = if (free) "$freeLeft free messages left. Reconnect for unlimited chat and calls" else "Chat locked. Reconnect to chat and call again"
    }
    /** a locked chat's message box, gifts or call buttons: the Reconnect plan card for this person */
    private fun openUnlock() {
        val o = other ?: return
        val uid = otherUserId
        if (uid.isEmpty()) return
        if (gifOpen) { gifOpen = false; renderTray() }
        if (emojiOpen) { emojiOpen = false; renderEmoji() }
        hideKeyboard()
        val id = matchId
        val w = host.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val h = host.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
        // (today's 3 free chats used up — owner, 7 Dec 2026: the card says why there is no free message here)
        val line = if (freeLimit && !open) "Free messages are for 3 people a day — used up today" else calls.firstOrNull()?.let { RecentScreen.talkedLine(it) }.orEmpty()
        ReconnectSheet.show(context, w, h, ReconnectSheet.Person(uid, id, SdRules.s(o, "name"), otherPhotoRaw, line),
            { v -> layer.fade(v, z = 86f) },
            onOpen = { got ->
                if (got == id && shownNow && matchId == id) {
                    open = true; freeLeft = 0; ChatCache.chat(id)?.put("open", true); renderAll()
                    say("Chat unlocked. Say hi to ${firstName.ifEmpty { "them" }} 👋")
                }
            },
            // (owner, 7 Dec 2026: Reconnect is paid with True Find coins — not enough: the coin Wallet)
            onAddCoins = { go("/wallet", null) })
    }

    private val firstName get() = SdRules.s(other, "name").trim().split(Regex("\\s+")).firstOrNull().orEmpty()
    private val isOnline get() = onlineOf(other)
    private val isVerified get() = other?.let { it.optBoolean("verified") || it.optBoolean("is_verified") } == true
    private fun renderHeader() {
        val o = other
        headPhoto.set(listOf(otherPhotoRaw), Demo.round(JSONObject().put("id", SdRules.s(o, "profile_id", "id")).put("gender", SdRules.s(o, "gender")), Ui.dpi(43f)))
        // on the maroon band: a white ring (no stories any more, 26 Nov)
        headRing.background = if (sdLook) oval(Color.WHITE)
            else GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Rs.c("#F7569F"), Rs.c("#C7105F"))).apply { shape = GradientDrawable.OVAL }
        headDot.visibility = if (isOnline && !loading) VISIBLE else GONE
        headDot.background = if (sdLook) oval(Ui.c("#22C55E"), 2.5f, ChatPanel.PURPLE) else oval(pk.green, 2.5f, Color.WHITE)
        headName.text = (if (sdLook) firstName else SdRules.s(o, "name")).ifEmpty { if (loading) "" else "Chat" }
        headName.setCompoundDrawablesWithIntrinsicBounds(null, null, if (!isVerified) null else if (sdLook) Seal(18f, T36.PRI, Color.WHITE) else Seal(19f, Color.WHITE, pk.rose), null); headName.compoundDrawablePadding = dpi(6f)
        headStatus.removeAllViews()
        if (!loading) {
            when {
                sdLook -> headStatus.addView(sdText(context, if (otherTyping) "typing…" else if (isOnline) "Online" else lastSeenOf(o), 14f, LAV, bold = otherTyping).oneLine(), lp(0, WRAP, 1f))
                otherTyping -> headStatus.addView(sdText(context, "typing…", 13.5f, Color.WHITE))
                isOnline -> { headStatus.addView(View(context).apply { background = oval(pk.green) }, lp(dpi(8f), dpi(8f), r = 5f)); headStatus.addView(sdText(context, "Online now", 13.5f, Color.WHITE, bold = false)) }
                else -> headStatus.addView(sdText(context, lastSeenOf(o), 13.5f, Color.WHITE, bold = false))
            }
            if (!otherTyping && !sdLook) headStatus.addView(sdText(context, " · tap for profile", 13.5f, pa(217, 255, 255, 255), bold = false).oneLine(), lp(0, WRAP, 1f))
        }
        menuBtn.visibility = if (SdRules.s(o, "profile_id").isNotEmpty()) VISIBLE else GONE
        (headPhoto.parent?.parent?.parent as? View)?.contentDescription = "Open ${SdRules.s(o, "name").ifEmpty { "user" }}'s profile"
        renderCallBtns()
    }

    private fun renderError() {
        errorBox.removeAllViews()
        errorBox.visibility = if (error.isEmpty()) GONE else VISIBLE
        if (error.isEmpty()) return
        errorBox.addView(sdText(context, error, 15f, CK.red, bold = false).apply { gravity = Gravity.CENTER; lineHeight(1.2f) }, lp(MATCH, WRAP))
        if (other == null && !lowCoins) errorBox.addView(btn("Open Reconnect") { replace("/chats") }, lp(MATCH, dpi(44f), t = 10f))
        if (lowCoins) errorBox.addView(btn("Top up in Wallet") { go("/wallet?app=$chatApp", null) }, lp(MATCH, dpi(44f), t = 10f))
    }
    private fun btn(t: String, onClick: () -> Unit) = sdText(context, t, 16f, Color.WHITE).apply { gravity = Gravity.CENTER; background = ckBtn(22f) }.press().onTap { onClick() }

    // ═════════════ the list ═════════════
    private fun renderAll() {
        renderHeader(); Perf.lap("renderAll: header"); renderError(); renderInfo(); Perf.lap("renderAll: error, info")
        renderList(); Perf.lap("renderAll: list"); renderTail(); renderTray(); Perf.lap("renderAll: tail, tray")
        renderComposer(); Perf.lap("renderAll: composer"); renderLock(); refreshFx(); Perf.lap("renderAll: lock, fx")
    }

    private fun renderInfo() {
        infoBox.removeAllViews()
        if (loading || error.isNotEmpty()) return
        // (no "Chat open till … · … left" any more: a chat once opened stays open — owner, 20 Nov)
        infoBox.addView(infoPill("Numbers, links, IDs, email & abusive words are not sent", Lucide.ShieldCheck, pk.sub, false), lp(WRAP, WRAP, t = 2f, b = 8f))
        // (owner, 8 Dec 2026: chats keep 3 days, then go for both — from the server too)
        infoBox.addView(infoPill("Messages disappear after 3 days", Lucide.Clock, pk.sub, false), lp(WRAP, WRAP, b = 8f))
    }
    private fun infoPill(t: String, icon: String, color: Int, bold: Boolean) = sdText(context, t, if (bold) 13.5f else 13f, if (sdLook) LAV else color, bold = bold).icon(Icon(icon, if (sdLook) LAV else pk.rose, 15f), 7f).apply {
        gravity = Gravity.CENTER_VERTICAL; background = if (sdLook) rounded(Color.WHITE, 99f) else rounded(Color.WHITE, 99f, 1f, pk.line2)
        setPadding(dpi(13f), dpi(7f), dpi(13f), dpi(7f)); lineHeight(1.1f)
    }

    private var shownKeys: List<String> = emptyList()
    /**
     * How many of the oldest rows are not made yet (owner, 8 Dec 2026: a chat took 0.8–1 s after the tap before it even
     * began to slide in, because every message and call — up to 160 rows — was made first). A chat now opens with only
     * its newest [OPEN_ROWS] rows; the older ones are added above them after the chat has slid in, a few per frame, with
     * the screen held where it is. -1: decided at the next fill.
     */
    private var trimmed = -1
    private val OPEN_ROWS = 24
    private val FILL_ROWS = 12
    private val ticks = HashMap<String, ImageView>()
    private fun myHeld() = held.filter { it.optString("by").isEmpty() || meId.isEmpty() || it.optString("by") == meId }
    /** one place in the chat: a message, or (Reconnect) one of our calls */
    private class Spot(val at: Long, val msg: JSONObject?, val call: JSONObject?, val held: JSONObject? = null)
    private fun entries(): List<Pair<String, () -> View>> {
        val out = ArrayList<Pair<String, () -> View>>()
        // the messages, our calls and my not-sent (held) messages, all by their time (owner, 16 Dec 2026: held ones
        // from the night before stayed at the very end, so a message sent today was hidden above them)
        val spots = ArrayList<Spot>(messages.size + calls.size + held.size)
        for (m in messages) spots.add(Spot(SdRules.ms(m.optString("created_date")), m, null))
        if (sdLook) for (c in calls) spots.add(Spot(SdRules.ms(c.optString("started_at").ifEmpty { c.optString("at") }), null, c))
        for (h in myHeld()) spots.add(Spot(h.optLong("at"), null, null, h))
        // (a message still on its way has no server time yet: it stays at the end)
        spots.sortWith(compareBy<Spot>({ if (it.msg?.has("_local") == true && it.msg.optString("_local") != "failed") 1 else 0 }, { if (it.at > 0) it.at else Long.MAX_VALUE }))
        var lastDay = ""
        for ((i, sp) in spots.withIndex()) {
            val h = sp.held
            if (h != null) { out.add(h.optString("id") to { heldView(h) }); continue }
            val c = sp.call
            val key0 = sp.msg?.let { keyOf(it) } ?: "c-${c?.optString("id")}"
            val d = dayOf(sp.at)
            if (d.isNotEmpty() && d != lastDay) { out.add("d-$key0" to { divider(d) }); lastDay = d }
            if (c != null) { out.add(key0 to { callView(c) }); continue }
            val m = sp.msg ?: continue
            // Reconnect (the picture): the time shows once, under the last bubble of a run from the same person
            var j = i + 1
            while (j < spots.size && spots[j].held != null) j++
            val nx = spots.getOrNull(j)
            val nm = nx?.msg
            val last = !sdLook || nx == null || nm == null || isMine(nm) != isMine(m) || nx.at - sp.at > 5 * 60_000L || dayOf(nx.at) != d || j != i + 1
            val failed = m.optString("_local") == "failed"
            val ver = ChatExtras.version(m) + (if (actionsFor.isNotEmpty() && actionsFor == key0) ".a" else "") + (if (m.has("reply_to")) ".$firstName" else "")
            out.add((if (sdLook && last) "$key0|t" else key0) + (if (failed) "|f" else "") + "|v$ver" to { bubble(m, last) })
        }
        return out
    }
    private fun renderList() {
        val noMsgs = !loading && messages.isEmpty() && pending.isEmpty() && myHeld().isEmpty()
        spinner.visibility = if (loading) VISIBLE else GONE
        renderEmpty(noMsgs && error.isEmpty())
        // (a chat with no messages yet still shows our calls)
        if (loading || (noMsgs && (!sdLook || calls.isEmpty()))) { listCol.removeAllViews(); shownKeys = emptyList(); return }
        Perf.lap("renderList: start")
        val all = entries()
        Perf.lap("renderList: entries()")
        if (trimmed < 0) { trimmed = maxOf(0, all.size - OPEN_ROWS); if (trimmed > 0) fillTop(gen) }
        if (trimmed > all.size) trimmed = maxOf(0, all.size - OPEN_ROWS)
        val es = if (trimmed > 0) all.drop(trimmed) else all
        val keys = es.map { it.first }
        if (keys != shownKeys) {
            // a bubble whose time moved on to the next one is the same bubble (only its key's "|t" changed): no fade
            val before = shownKeys.map { it.substringBefore('|') }.toHashSet()
            // (the first fill of an opened chat: no fade on every row — only messages that come in later fade in)
            val firstFill = shownKeys.isEmpty()
            fun add(e: Pair<String, () -> View>) {
                val v = e.second()
                listCol.addView(v, lp(MATCH, WRAP))
                if (!firstFill && e.first.substringBefore('|') !in before && !Lite.reducedMotion) { v.alpha = 0f; v.translationY = Ui.dp(6f); v.animate().alpha(1f).translationY(0f).setDuration(220).setInterpolator(android.view.animation.DecelerateInterpolator()).start() }
            }
            // (owner, 30 Nov — sending must feel instant: a new message used to draw the whole chat again, every
            // bubble, because the time moved from the last bubble to the new one; now only from the first change on)
            var same = 0
            val most = minOf(keys.size, shownKeys.size, listCol.childCount)
            while (same < most && keys[same] == shownKeys[same]) same++
            if (listCol.childCount != shownKeys.size) same = 0
            for (k in shownKeys.drop(same)) ticks.remove(k.substringBefore('|'))
            if (same < listCol.childCount) listCol.removeViews(same, listCol.childCount - same)
            for (e in es.drop(same)) add(e)
            Perf.lap("renderList: rows made")
            shownKeys = keys
        }
        for (m in messages) ticks[keyOf(m)]?.let { paintTick(it, m) }
        Perf.lap("renderList: ticks")
    }
    /** the older rows of an opened chat, added above after it has slid in: [FILL_ROWS] per frame, the screen held still */
    private fun fillTop(g: Int) {
        PageFx.whenStill("the chat's older messages") {
            main.post {
                if (g != gen || trimmed <= 0 || loading) return@post
                val all = entries()
                // (the list changed under it — a rebuild: then everything at once, the ordinary way)
                if (trimmed > all.size || all.drop(trimmed).map { it.first } != shownKeys || listCol.childCount != shownKeys.size) {
                    trimmed = 0; renderList(); return@post
                }
                val from = maxOf(0, trimmed - FILL_ROWS)
                val oldH = listWrap.height; val oldY = scroll.scrollY
                for ((i, e) in all.subList(from, trimmed).withIndex()) listCol.addView(e.second(), i, lp(MATCH, WRAP))
                shownKeys = all.drop(from).map { it.first }
                trimmed = from
                for (m in messages) ticks[keyOf(m)]?.let { paintTick(it, m) }
                // the rows went in above: the screen stays on what it showed (unless it is on its way to the end anyway)
                scroll.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
                    override fun onPreDraw(): Boolean {
                        scroll.viewTreeObserver.removeOnPreDrawListener(this)
                        if (endWanted == 0) scroll.scrollTo(0, oldY + (listWrap.height - oldH))
                        return true
                    }
                })
                if (trimmed > 0) main.postDelayed({ fillTop(g) }, 16)
            }
        }
    }
    private fun renderEmpty(show: Boolean) {
        emptyBox.removeAllViews()
        if (!show) return
        emptyBox.setPadding(dpi(10f), dpi(if (sdLook && calls.isNotEmpty()) 26f else 44f), dpi(10f), dpi(44f))
        val glow = if (sdLook) Color.TRANSPARENT else pa(71, 160, 20, 80)
        val who = firstName.ifEmpty { "them" }
        val lead = if (boxLocked) "Reconnect with " else "Say hi to "
        val sub = if (boxLocked) "Unlock the chat to message, voice call and video call $who again."
            else if (locked) "You have $freeLeft free message${if (freeLeft == 1) "" else "s"}. Reconnect for unlimited chat and calls." else "Send a message or a GIF."
        val wave = sdText(context, if (boxLocked) "🔒" else "👋", 50f, Color.BLACK, bold = false).apply { gravity = Gravity.CENTER }
        if (sdLook) {
            // the Reconnect chat's light page (owner, 2 Dec 2026: "साफ दिखे, अच्छा दिखे, दूर से" — the white words were
            // lost on it): a white card, big dark words with the name in purple, the line under it in dark grey
            val card = vbox(context, 0f, Gravity.CENTER_HORIZONTAL).apply {
                background = rounded(Color.WHITE, 26f, 1f, T36.TINT)
                elevation = Ui.dp(4f)
                setPadding(dpi(20f), dpi(20f), dpi(20f), dpi(22f))
            }
            card.addView(wave, lp(WRAP, WRAP, gravity = Gravity.CENTER_HORIZONTAL)); if (!boxLocked) Emoji.animate(wave, "wave")
            val title = android.text.SpannableStringBuilder(lead).apply {
                val at = length
                append(who)
                setSpan(android.text.style.ForegroundColorSpan(T36.PRI), at, length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            card.addView(sdText(context, title, 28f, T36.INK).apply { gravity = Gravity.CENTER; contentDescription = lead + who }, lp(MATCH, WRAP, t = 8f, b = 6f))
            card.addView(sdText(context, sub, 16.5f, T36.MUT, bold = false).apply { gravity = Gravity.CENTER; lineHeight(1.2f) }, lp(MATCH, WRAP))
            emptyBox.addView(card, lp(MATCH, WRAP, l = 8f, r = 8f))
        } else {
            emptyBox.addView(wave, lp(WRAP, WRAP, gravity = Gravity.CENTER_HORIZONTAL)); if (!boxLocked) Emoji.animate(wave, "wave")
            emptyBox.addView(sdText(context, lead + who, 26f, Color.WHITE).shadow(2f, 1f, glow).apply { gravity = Gravity.CENTER }, lp(MATCH, WRAP, t = 10f, b = 4f))
            emptyBox.addView(sdText(context, sub, 16f, Color.WHITE, bold = true).shadow(2f, 1f, glow).apply { gravity = Gravity.CENTER; lineHeight(1.15f) }, lp(MATCH, WRAP))
        }
        if (blockRow == null && !boxLocked) {
            val r = hbox(context, 10f, Gravity.CENTER)
            for (g in GIFS.take(3)) {
                val b = FrameLayout(context).apply { background = rounded(Color.WHITE, 20f, 1f, pk.line); elevation = Ui.dp(3f); contentDescription = "Send ${g.label} GIF" }
                val e = sdText(context, g.e, 34f, Color.BLACK, bold = false); b.addView(e, LayoutParams(-2, -2, Gravity.CENTER)); Emoji.animate(e, g.cls)
                b.press().onTap { pickGif(g) }
                r.addView(b, lp(dpi(74f), dpi(74f)))
            }
            emptyBox.addView(r, lp(MATCH, WRAP, t = 18f))
        }
    }
    private fun renderTail() {
        tailCol.removeAllViews()
        for (p in pending) {
            val f = FrameLayout(context).apply { alpha = 0.85f; setPadding(dpi(6f), dpi(4f), dpi(6f), dpi(22f)) }
            if (sdLook) f.addView(FrameLayout(context).apply { background = bubbleBg(true, false); setPadding(dpi(12f), dpi(10f), dpi(16f), dpi(10f)); addView(giftCard(p.gif, true)) }, LayoutParams(-2, -2))
            else f.addView(gifView(p.gif, big = false, showPrice = false, onPink = false), LayoutParams(-2, -2))
            val tag = hbox(context, 4f).apply { background = rounded(Color.WHITE, 9f, 1f, pk.line2); setPadding(dpi(8f), dpi(2f), dpi(8f), dpi(2f)) }
            tag.addView(ProgressBar(context).apply { indeterminateTintList = android.content.res.ColorStateList.valueOf(pk.sub) }, lp(dpi(12f), dpi(12f)))
            tag.addView(sdText(context, "Sending", 11.5f, pk.sub, bold = false))
            f.addView(tag, LayoutParams(-2, -2, Gravity.END or Gravity.BOTTOM).apply { rightMargin = dpi(4f) })
            tailCol.addView(f, lp(WRAP, WRAP, gravity = Gravity.END))
        }
        if (otherTyping) {
            val b = hbox(context, 4f).apply { background = bubbleBg(false, false); setPadding(dpi(15f), dpi(12f), dpi(15f), dpi(12f)) }
            b.contentDescription = "${firstName.ifEmpty { "They" }} is typing"
            for (i in 0 until 3) { val d = View(context).apply { background = oval(if (sdLook) T36.PRI else pk.rose) }; b.addView(d, lp(dpi(7f), dpi(7f))); Emoji.typingDot(d, i) }
            tailCol.addView(b, lp(WRAP, WRAP))
        }
    }
    /**
     * To the newest message. The list is placed at its end in the very frame it is drawn after a change, before
     * anything shows (owner, 8 Dec 2026: when the server's answer rebuilt the list, the chat showed its middle —
     * yesterday's messages — for three or four frames before it jumped down to the end, which looked like a hang).
     * A new message near the end still glides down; a list that changed a lot goes there at once.
     */
    private var endWanted = 0   // 0: nothing · 1: at once · 2: glide when near
    private var endHooked = false
    private val endOnDraw = object : android.view.ViewTreeObserver.OnPreDrawListener {
        override fun onPreDraw(): Boolean {
            val want = endWanted
            endWanted = 0
            scroll.viewTreeObserver.removeOnPreDrawListener(this)
            endHooked = false
            if (want != 0) {
                val y = max(0, listWrap.height - scroll.height)
                if (y != scroll.scrollY) {
                    if (want == 2 && y - scroll.scrollY < scroll.height) scroll.smoothScrollTo(0, y) else scroll.scrollTo(0, y)
                }
            }
            return true
        }
    }
    private fun scrollToEnd(smooth: Boolean) {
        endWanted = if (!smooth || endWanted == 1) 1 else 2
        if (!endHooked) { endHooked = true; scroll.viewTreeObserver.addOnPreDrawListener(endOnDraw) }
        scroll.invalidate()
        // … and once more a moment later, for what grows after the first frame (a picture that arrives): only when the
        // list is not at its end by then, and without gliding back through it
        main.postDelayed({
            val y = max(0, listWrap.height - scroll.height)
            if (y > scroll.scrollY) { if (smooth && y - scroll.scrollY < scroll.height) scroll.smoothScrollTo(0, y) else scroll.scrollTo(0, y) }
        }, if (smooth) 120 else 80)
    }

    private fun divider(t: String) = FrameLayout(context).apply {
        val pill = if (sdLook) sdText(context, t, 12f, T36.MUT).apply { letterSpacing = .03f; background = rounded(Color.WHITE, 99f); setPadding(dpi(12f), dpi(4f), dpi(12f), dpi(4f)) }
            else sdText(context, t, 12.5f, pk.sub).apply { letterSpacing = .03f; background = rounded(Color.WHITE, 99f, 1f, pk.line2); setPadding(dpi(13f), dpi(4f), dpi(13f), dpi(4f)) }
        addView(pill, LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL).apply { topMargin = dpi(8f); bottomMargin = dpi(4f) })
    }

    private val maxBubble get() = ((resources.displayMetrics.widthPixels - dpi(24f)) * 0.8f).toInt()
    private fun bubbleBg(mine: Boolean, bare: Boolean): Drawable? {
        if (bare) return null
        // Reconnect, theme 36 (1 Dec 2026): mine in the 36 purple, theirs white — on the ice-blue panel
        if (sdLook) return if (mine) rounded(T36.PRI, 18f) else rounded(Color.WHITE, 18f)
        val r = Ui.dp(18f); val s = Ui.dp(6f)
        val radii = if (mine) floatArrayOf(r, r, r, r, s, s, r, r) else floatArrayOf(r, r, r, r, r, r, s, s)
        return if (mine) CssGradient(160f, intArrayOf(Rs.c("#F43D95"), Rs.c("#E3086C"), Rs.c("#C80962")), floatArrayOf(0f, .55f, 1f), radii, Ui.dp(1.5f), Color.WHITE)
        else GradientDrawable().apply { setColor(Color.WHITE); cornerRadii = radii; setStroke(dpi(1f), pk.line2) }
    }
    /** one message. [last]: Reconnect shows the time (and my ticks) under it — the last of a run from one person */
    /**
     * One message. [last]: Reconnect shows the time (and my ticks) under it — the last of a run from one person.
     * Like Instagram (owner, 1 Dec): a message of only emojis (up to 5) shows big, without a bubble; a reply shows the
     * message it answers over it; reactions sit on its lower edge; "Edited" under an edited one. A tap on my message:
     * Edit · Copy; a long press on any: a row of emojis; a swipe to the right: reply to it.
     */
    private fun bubble(m: JSONObject, last: Boolean = true): View {
        val mine = isMine(m)
        val k = kindOf(m)
        val local = m.has("_local")
        val g0 = if (k == "gif") gifOf(m.optString("gif_id")) else null
        // only emojis, up to 5 (owner: "पाँच तक बिना background के, उससे ज़्यादा पर text वाला background")
        val bigN = if (k == "text") ChatExtras.emojiCount(m.optString("text")).takeIf { it in 1..ChatExtras.BIG_MAX } ?: 0 else 0
        // a gift: the pink look shows it bare; Reconnect in a bubble, as a card (the picture's "Sent you a gift")
        val bare = (k == "gif" && SdRules.s(m, "gif_url").isEmpty() && !(sdLook && g0 != null)) || bigN > 0
        val b = vbox(context)
        b.background = bubbleBg(mine, bare)
        if (!bare && !sdLook) { b.elevation = Ui.dp(2f); b.outlineSpotShadowColorCompat(if (mine) Rs.argb(178, 200, 9, 98) else Rs.argb(89, 150, 0, 60)) }
        when {
            bigN > 0 -> b.setPadding(dpi(2f), 0, dpi(2f), dpi(if (sdLook) 0f else 2f))
            k == "photo" -> b.setPadding(dpi(4f), dpi(4f), dpi(4f), dpi(4f))
            sdLook && k == "gif" && g0 != null -> b.setPadding(dpi(10f), dpi(10f), dpi(16f), dpi(10f))
            sdLook -> b.setPadding(dpi(15f), dpi(10f), dpi(15f), dpi(10f))
            k == "gif" -> if (bare) b.setPadding(dpi(6f), dpi(4f), dpi(6f), dpi(4f)) else b.setPadding(dpi(13f), dpi(9f), dpi(13f), dpi(7f))
            else -> b.setPadding(dpi(13f), dpi(9f), dpi(13f), dpi(7f))
        }
        val inkOnBubble = if (sdLook) (if (mine) Color.WHITE else T36.INK) else if (mine) Color.WHITE else pk.ink
        when (k) {
            "photo" -> b.addView(photoBubble(SdRules.s(m, "media_uri", "media_url")), lp(dpi(210f).coerceAtMost(maxBubble), (dpi(210f).coerceAtMost(maxBubble) * 5 / 4)))
            // (a voice note's colours go with its bubble: white parts on a coloured one)
            "voice" -> b.addView(voiceBubble(SdRules.s(m, "media_uri", "media_url"), m.optDouble("duration_sec", 0.0), mine), lp(WRAP, WRAP))
            "gif" -> {
                val g = g0
                val url = SdRules.s(m, "gif_url")
                if (url.startsWith("https://")) b.addView(ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER; clipToOutline = true; outlineProvider = roundOutline(14f); Photos.loadFull(url, 600) { bm -> if (bm != null) setImageBitmap(bm) } }, lp(dpi(170f), dpi(170f)))
                else if (g == null) b.addView(sdText(context, "GIF", 13f, inkOnBubble, bold = false).apply { alpha = 0.7f }, lp(WRAP, WRAP))
                else if (sdLook) b.addView(giftCard(g, mine), lp(WRAP, WRAP))
                else {
                    b.addView(gifView(g, big = false, showPrice = mine, onPink = false), lp(WRAP, WRAP, gravity = Gravity.CENTER_HORIZONTAL))
                    if (!mine) b.addView(sdText(context, "You earned ${fmtHalf(g.price)}", 12f, pc("#17803A")).icon(Icon(Lucide.CoinsIcon, pc("#17803A"), 12f), 4f).apply { gravity = Gravity.CENTER }, lp(WRAP, WRAP, t = 4f, gravity = Gravity.CENTER_HORIZONTAL))
                }
            }
            else -> if (bigN > 0) {
                // big emojis, nothing behind them (the phone's own emoji pictures)
                b.addView(sdText(context, m.optString("text").trim(), ChatExtras.bigSize(bigN), Color.BLACK, bold = false).apply { includeFontPadding = true; setTextIsSelectable(false) }, lp(WRAP, WRAP))
            } else b.addView(sdText(context, m.optString("text"), 16f, inkOnBubble, bold = false).apply { lineHeight(1.15f); maxWidth = maxBubble - dpi(30f); setTextIsSelectable(false) }, lp(WRAP, WRAP))
        }
        val edited = k == "text" && ChatExtras.str(m, "edited_at").isNotEmpty() && !local
        val col = vbox(context, 0f, if (mine) Gravity.END else Gravity.START)
        // a reply: the message it answers, over it
        quoteView(m, mine)?.let { col.addView(it, lp(WRAP, WRAP, b = 3f)) }
        col.addView(b, lp(WRAP, WRAP))
        // the reactions on its lower edge
        reactionPill(m)?.let { col.addView(it, lp(WRAP, WRAP, l = if (mine) 0f else 12f, r = if (mine) 12f else 0f, t = -7f)) }
        val timeText = (if (edited) "Edited · " else "") + timeOf(SdRules.ms(m.optString("created_date")))
        if (sdLook) {
            // the time under the bubble, outside it (and my two ticks)
            if (last) {
                val meta = hbox(context, 4f, Gravity.CENTER_VERTICAL)
                meta.addView(sdText(context, timeText, 11.5f, TIME_LAV, bold = false))
                if (mine) { val tick = ImageView(context); meta.addView(tick, lp(dpi(14f), dpi(14f))); ticks[keyOf(m)] = tick; tick.tag = false; paintTick(tick, m) }
                col.addView(meta, lp(WRAP, WRAP, l = 3f, r = 3f, t = 5f, b = 6f))
            } else if (edited) col.addView(sdText(context, "Edited", 11.5f, TIME_LAV, bold = false), lp(WRAP, WRAP, l = 3f, r = 3f, t = 4f, b = 2f))
        } else {
            val meta = hbox(context, 4f, Gravity.END or Gravity.CENTER_VERTICAL)
            if (k == "photo") meta.setPadding(dpi(6f), 0, dpi(6f), dpi(2f))
            val metaColor = if (mine && !bare && k != "photo") pa(217, 255, 255, 255) else pk.soft
            meta.addView(sdText(context, timeText, 11.5f, metaColor, bold = false))
            if (mine) { val tick = ImageView(context); meta.addView(tick, lp(dpi(14f), dpi(14f))); ticks[keyOf(m)] = tick; tick.tag = (bare || k == "photo"); paintTick(tick, m) }
            b.addView(meta, lp(WRAP, WRAP, t = 3f, gravity = Gravity.END))
        }
        // a tap on my message: Edit · Copy under it
        if (actionsFor.isNotEmpty() && actionsFor == keyOf(m)) col.addView(actionsRow(m), lp(WRAP, WRAP, t = 4f, b = 6f))
        notSent(m, col, b)
        // long press: the emojis; swipe to the right or the left: reply; two quick taps: ❤️ (a message still on its way
        // can't be answered yet)
        val id = m.optString("id")
        val canAct = !local && id.isNotEmpty() && !id.startsWith("local-")
        val row = SwipeRow(context, col, if (canAct) replyArrow() to replyArrow() else null, canAct && !locked && blockRow == null,
            onReply = { startReply(m) }, onLong = if (canAct) ({ openReactions(m, b) }) else null, onEmptyTap = { closeExtras() },
            key = id, target = b, onDouble = if (canAct && !locked && blockRow == null) ({ likeTwice(m) }) else null)
        // a tap on my message: Edit · Copy (a moment later — it may be the first of two taps, a ❤️)
        if (mine && k == "text" && !local) b.setOnClickListener { row.tapLater { if (shownNow) toggleActions(m) } }
        if (id.isNotEmpty()) rowViews[id] = row
        return row
    }
    /** the arrow that grows in behind a message while it is swiped (reply) */
    private fun replyArrow(): View = ImageView(context).apply {
        setImageDrawable(Icon(ChatExtras.REPLY_ICON, if (sdLook) T36.PRI else pk.rose, 17f, 2.3f))
        scaleType = ImageView.ScaleType.CENTER
        background = oval(if (sdLook) T36.TINT else pk.tint)
        contentDescription = "Reply"
    }
    /** a reply's quote: "You replied to Priya" and the message it answers (a tap goes up to it) */
    private fun quoteView(m: JSONObject, mine: Boolean): View? {
        val q = m.optJSONObject("reply_to") ?: return null
        val qid = q.optString("id")
        val orig = messages.firstOrNull { it.optString("id") == qid }
        val toMe = orig?.let { isMine(it) } ?: q.optString("from_user_id").let { it.isNotEmpty() && (it == meId || it == SdDemoChat.SELF) }
        val who = firstName.ifEmpty { "They" }
        val caption = when {
            mine && toMe -> "You replied to yourself"
            mine -> "You replied to ${firstName.ifEmpty { "them" }}"
            toMe -> "$who replied to you"
            else -> "$who replied"
        }
        val words = ChatExtras.shortText(orig ?: q) { id -> gifOf(id)?.let { g -> "${g.e} ${g.label}" } }.ifEmpty { "Message" }
        val box = vbox(context, 0f, if (mine) Gravity.END else Gravity.START)
        box.addView(sdText(context, caption, 12f, if (sdLook) TIME_LAV else pk.sub, bold = false)
            .icon(Icon(ChatExtras.REPLY_ICON, if (sdLook) TIME_LAV else pk.sub, 12f, 2.2f), 4f).apply { gravity = Gravity.CENTER_VERTICAL }, lp(WRAP, WRAP, l = 4f, r = 4f, b = 3f))
        val qb = sdText(context, words, 14f, if (sdLook) LAV else pk.ink2, bold = false).apply {
            maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END; lineHeight(1.1f)
            maxWidth = (maxBubble * 0.86f).toInt()
            background = if (sdLook) rounded(Color.argb(200, 255, 255, 255), 16f, 1f, T36.LINE) else rounded(Color.argb(200, 255, 255, 255), 16f, 1f, pk.line2)
            setPadding(dpi(13f), dpi(8f), dpi(13f), dpi(8f))
            contentDescription = "$caption: $words"
        }
        qb.setOnClickListener { jumpTo(qid) }
        box.addView(qb, lp(WRAP, WRAP))
        return box
    }
    /** the reactions on a message: each person's emoji (the same one twice: "❤️ 2") */
    private fun reactionPill(m: JSONObject): View? {
        val list = listOf(ChatExtras.str(m, "sender_reaction"), ChatExtras.str(m, "receiver_reaction")).filter { it.isNotEmpty() }
        if (list.isEmpty()) return null
        val t = if (list.size == 2 && list[0] == list[1]) "${list[0]} 2" else list.joinToString(" ")
        return sdText(context, t, 14f, Ui.c("#0D1A3A"), bold = false).apply {
            includeFontPadding = true
            background = rounded(Color.WHITE, 99f, 1.5f, if (sdLook) ChatPanel.PURPLE else pk.line2)
            setPadding(dpi(7f), dpi(1f), dpi(7f), dpi(1f)); elevation = Ui.dp(3f)
            contentDescription = "Reactions: $t"
        }
    }
    /** a tap on my message: a small Edit · Copy under it */
    private fun actionsRow(m: JSONObject): View {
        val row = hbox(context, 0f).apply { background = rounded(Color.WHITE, 99f, 1f, Ui.c("#DED7FF")); elevation = Ui.dp(4f); setPadding(dpi(3f), 0, dpi(3f), 0) }
        fun item(icon: Drawable, label: String, desc: String, f: () -> Unit) = sdText(context, label, 13.5f, Ui.c("#0D1A3A")).icon(icon, 6f).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dpi(12f), dpi(8f), dpi(12f), dpi(8f)); contentDescription = desc
        }.press().onTap(f)
        row.addView(item(Icon(Lucide.Pencil, VIOLET, 15f, 2.2f), "Edit", "Edit this message") { startEdit(m) })
        row.addView(View(context).apply { setBackgroundColor(Ui.c("#DED7FF")) }, lp(dpi(1f), dpi(18f)))
        row.addView(item(Tf.lu(Lu.Copy, VIOLET, 15f, 2.2f), "Copy", "Copy this message") { copyMessage(m) })
        return row
    }
    /** a gift in Reconnect's chat (the picture): its picture in a soft tile · "Sent you a gift" · its name.
     *  The words are one text (its lines in their own sizes and colours), so no line can be cut off. */
    private fun giftCard(g: Gif, mine: Boolean): View {
        val row = hbox(context, 12f)
        val tile = FrameLayout(context).apply { background = rounded(if (mine) Color.argb(46, 255, 255, 255) else T36.TINT, 12f) }
        val e = sdText(context, g.e, 25f, Color.BLACK, bold = false)
        tile.addView(e, LayoutParams(-2, -2, Gravity.CENTER)); Emoji.animate(e, g.cls)
        row.addView(tile, lp(dpi(48f), dpi(48f)))
        val sb = android.text.SpannableStringBuilder()
        fun part(s: String, sizeDp: Float, color: Int, bold: Boolean) {
            val a0 = sb.length; sb.append(s)
            sb.setSpan(android.text.style.AbsoluteSizeSpan(dpi(sizeDp)), a0, sb.length, 0)
            sb.setSpan(android.text.style.ForegroundColorSpan(color), a0, sb.length, 0)
            if (bold) sb.setSpan(Compat.typefaceSpan(Ui.bold), a0, sb.length, 0)
        }
        part(if (mine) "You sent a gift" else "Sent you a gift", 15.5f, if (mine) Color.WHITE else T36.INK, true)
        sb.append("\n")
        part(if (mine) "${g.label} · ${g.price} coin${if (g.price == 1) "" else "s"}" else g.label, 13.5f, if (mine) ON_MINE_SOFT else T36.MUT, false)
        if (!mine) { sb.append("\n"); part("You earned ${fmtHalf(g.price)}", 12.5f, Ui.c("#15803D"), true) }
        val t = sdText(context, sb, 13.5f, Color.WHITE, bold = false).apply { setLineSpacing(Ui.dp(2.5f), 1f) }
        row.addView(t, lp(WRAP, WRAP))
        row.contentDescription = (if (mine) "You sent a gift: " else "Sent you a gift: ") + g.label
        return row
    }
    /**
     * One of our calls, between the messages (owner, 30 Nov — "एग्जैक्ट इंस्टाग्राम वाली"): a bubble on the side of the
     * one who called (I called: right, in my white; they called: left, in theirs), a round icon and two lines, the
     * time under it like a message. The colour tells how it went:
     *  green — we talked (any length, 1 sec to 1 hr: the exact time) · red — no answer, or declined ·
     *  amber — they called and I didn't pick up (a missed call: shown apart from the rest) · purple — on right now.
     * (Not tappable on purpose: calls cost coins, so a call never starts from an old call's bubble by mistake.)
     */
    private fun callView(c: JSONObject): View {
        val mine = c.optBoolean("mine")
        val video = c.optString("type") == "video"
        val kind = if (video) "Video" else "Voice"
        val sec = c.optInt("seconds")
        val at = SdRules.ms(c.optString("started_at").ifEmpty { c.optString("at") })
        // (title, second line, circle colour, second line on my white bubble, second line on their see-through one)
        val green = arrayOf(Ui.c("#22C55E"), Ui.c("#15803D"), Ui.c("#86EFAC"))
        val red = arrayOf(Ui.c("#EF4444"), Ui.c("#DC2626"), Ui.c("#FCA5A5"))
        val amber = arrayOf(Ui.c("#F59E0B"), Ui.c("#B45309"), Ui.c("#FCD34D"))
        val live = arrayOf(VIOLET, T36.MUT, ON_MINE_SOFT)
        val (title, sub, col) = when (c.optString("status")) {
            "ringing" -> Triple("$kind call", "Calling…", live)
            "active" -> Triple("$kind call", "On call now", live)
            "declined" -> Triple("$kind call", if (mine) "Declined" else "You declined", red)
            "missed" -> if (mine) Triple("$kind call", "No answer", red) else Triple("Missed ${kind.lowercase(Locale.US)} call", "Not picked up", amber)
            else -> when {
                sec > 0 -> Triple("$kind call", callLength(sec), green)
                mine -> Triple("$kind call", "No answer", red)
                else -> Triple("Missed ${kind.lowercase(Locale.US)} call", "Not picked up", amber)
            }
        }
        val b = hbox(context, 11f).apply { background = bubbleBg(mine, false); setPadding(dpi(9f), dpi(9f), dpi(18f), dpi(9f)) }
        b.addView(FrameLayout(context).apply {
            background = oval(col[0])
            addView(ImageView(context).apply { setImageDrawable(Tf.lu(if (video) Lu.Video else RC.PHONE, Color.WHITE, 18f, 2.2f)) }, LayoutParams(dpi(18f), dpi(18f), Gravity.CENTER))
        }, lp(dpi(38f), dpi(38f)))
        val words = vbox(context)
        words.addView(sdText(context, title, 15.5f, if (!sdLook) (if (mine) Ui.c("#0D1A3A") else Color.WHITE) else if (mine) Color.WHITE else T36.INK).oneLine(), lp(WRAP, WRAP))
        words.addView(sdText(context, sub, 13.5f, if (!sdLook) (if (mine) col[1] else col[2]) else if (mine) col[2] else col[1]).oneLine(), lp(WRAP, WRAP, t = 1f))
        b.addView(words, lp(WRAP, WRAP))
        val out = vbox(context, 0f, if (mine) Gravity.END else Gravity.START)
        out.addView(b, lp(WRAP, WRAP))
        if (at > 0) out.addView(sdText(context, timeOf(at), 11.5f, TIME_LAV, bold = false), lp(WRAP, WRAP, l = 3f, r = 3f, t = 5f, b = 6f))
        out.contentDescription = "$title, $sub" + (if (at > 0) ", " + timeOf(at) else "")
        return out
    }
    /** a call's exact length: "36 sec", "2 min 5 sec", "1 hr 2 min" */
    private fun callLength(sec: Int): String = when {
        sec < 60 -> "$sec sec"
        sec < 3600 -> (sec / 60).let { m -> if (sec % 60 == 0) "$m min" else "$m min ${sec % 60} sec" }
        else -> "${sec / 3600} hr ${(sec % 3600) / 60} min"
    }
    private fun paintTick(v: ImageView, m: JSONObject) {
        val onWhite = v.tag == true
        when (m.optString("_local")) {
            "sending" -> { v.setImageDrawable(Icon(Lucide.Clock, if (sdLook && !onWhite) TIME_LAV else if (onWhite) Color.argb(179, 140, 135, 139) else Color.argb(204, 255, 255, 255), 13f, 2.2f)); v.contentDescription = "Sending"; return }
            "failed" -> { v.setImageDrawable(Icon(ALERT, if (sdLook && !onWhite) Ui.c("#DC2626") else CK.red, 14f, 2.4f)); v.contentDescription = "Not sent"; return }
        }
        val read = m.optBoolean("read")
        // same as the web (ChatRoom.jsx): two ticks always — blue when read, grey / soft white when only sent.
        // Reconnect: under the bubble on the purple — lavender when sent, sky blue when read
        if (sdLook && !onWhite) v.setImageDrawable(Icon(Lucide.CheckCheck, if (read) T36.PRI else TIME_LAV, 14f))
        else v.setImageDrawable(if (read) Icon(Lucide.CheckCheck, Ui.c("#3B82F6"), 14f) else Icon(Lucide.CheckCheck, if (onWhite) Color.argb(179, 140, 135, 139) else Color.argb(179, 255, 255, 255), 14f))
        v.contentDescription = if (read) "Read" else "Sent"
    }
    /**
     * Under a message of mine that did not go (no internet / the server busy, even after asking again by itself):
     * "Not sent · Tap to try again" in red, as on Instagram — the bubble and the line both send it again (the same
     * message: its one-time key, never a second copy).
     */
    private fun notSent(m: JSONObject, col: LinearLayout, bubbleView: View) {
        if (m.optString("_local") != "failed") return
        val key = m.optString("client_key")
        val why = m.optString("_why")
        val tryAgain = { ChatOutbox.retry(key) }
        val line = sdText(context, "Not sent · Tap to try again", 12.5f, if (sdLook) Ui.c("#DC2626") else CK.red)
            .icon(Icon(ALERT, if (sdLook) Ui.c("#DC2626") else CK.red, 14f, 2.4f), 5f)
        line.gravity = Gravity.CENTER_VERTICAL
        line.contentDescription = "Not sent. Tap to try again." + if (why.isNotEmpty()) " $why" else ""
        line.setPadding(dpi(4f), dpi(3f), dpi(4f), dpi(5f))
        line.onTap { tryAgain() }
        col.addView(line, lp(WRAP, WRAP, t = 4f, b = 4f))
        bubbleView.alpha = 0.72f; bubbleView.isClickable = true; bubbleView.setOnClickListener { tryAgain() }
    }
    private fun heldView(h: JSONObject): View {
        val col = vbox(context, 0f, Gravity.END)
        val row = hbox(context, 7f)
        row.addView(ImageView(context).apply { setImageDrawable(Icon(Lucide.X, Color.WHITE, 15f, 3f)); scaleType = ImageView.ScaleType.CENTER; background = oval(CK.red); elevation = Ui.dp(2f); contentDescription = "Not sent" }, lp(dpi(24f), dpi(24f)))
        val b = vbox(context).apply {
            background = GradientDrawable().apply { setColor(pc("#FFF1F3")); val r = Ui.dp(18f); val s = Ui.dp(6f); cornerRadii = floatArrayOf(r, r, r, r, s, s, r, r); setStroke(dpi(1f), pc("#F8B4C2")) }
            setPadding(dpi(13f), dpi(9f), dpi(13f), dpi(7f))
        }
        b.addView(sdText(context, h.optString("text"), 16f, pc("#6B1730"), bold = false).apply { lineHeight(1.15f); maxWidth = (resources.displayMetrics.widthPixels * 0.86f).toInt() - dpi(80f) }, lp(WRAP, WRAP))
        b.addView(sdText(context, timeOf(h.optLong("at")), 11.5f, pc("#B04A63"), bold = false).icon(Icon(Lucide.X, CK.red, 13f, 3f), 4f, end = true), lp(WRAP, WRAP, t = 3f, gravity = Gravity.END))
        row.addView(b, lp(WRAP, WRAP))
        col.addView(row, lp(WRAP, WRAP))
        val note = hbox(context, 8f, Gravity.END or Gravity.CENTER_VERTICAL).apply { background = rounded(Color.WHITE, 12f); setPadding(dpi(10f), dpi(3f), dpi(10f), dpi(3f)) }
        note.addView(sdText(context, "Not sent · ${h.optString("reason")}", 13f, CK.red).apply { maxWidth = (resources.displayMetrics.widthPixels * 0.6f).toInt() })
        note.addView(sdText(context, "Remove", 13f, pk.sub).apply { paintFlags = paintFlags or Paint.UNDERLINE_TEXT_FLAG; contentDescription = "Remove this unsent message"; setPadding(0, dpi(2f), 0, dpi(2f)) }.onTap { dropHeld(h.optString("id")) })
        col.addView(note, lp(WRAP, WRAP, t = 4f))
        return FrameLayout(context).apply { addView(col, LayoutParams(-2, -2, Gravity.END)) }
    }
    private fun photoBubble(uri: String): View {
        val f = FrameLayout(context).apply { background = rounded(pk.tint, 14f); clipToOutline = true; outlineProvider = roundOutline(14f); contentDescription = "Open photo" }
        val img = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        val sp = ProgressBar(context).apply { indeterminateTintList = android.content.res.ColorStateList.valueOf(pk.rose) }
        f.addView(img, LayoutParams(-1, -1)); f.addView(sp, LayoutParams(dpi(22f), dpi(22f), Gravity.CENTER))
        var loaded: Bitmap? = null
        Photos.loadFull(uri, 1200) { b -> if (b != null) { loaded = b; img.setImageBitmap(b); sp.visibility = GONE } }
        f.onTap { loaded?.let { viewPhoto(it) } }
        return f
    }
    private fun voiceBubble(uri: String, secs: Double, mine: Boolean): View {
        val r = hbox(context, 10f).apply { minimumWidth = dpi(190f) }
        val play = FrameLayout(context).apply { background = oval(if (mine) Color.WHITE else pk.pill) }
        val ic = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER }
        play.addView(ic, LayoutParams(-1, -1))
        r.addView(play, lp(dpi(38f), dpi(38f)))
        val right = vbox(context)
        val bars = object : View(context) {
            var pct = 0f
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            override fun onDraw(c: Canvas) {
                val n = 26; val gap = Ui.dp(2f); val bw = (width - gap * (n - 1)) / n
                for (i in 0 until n) {
                    val hh = Ui.dp((5 + abs(sin(i * 1.7 + uri.length)) * 15).toFloat())
                    p.color = if ((i / 26f) * 100 < pct) (if (mine) Color.WHITE else pk.hot) else if (mine) pa(115, 255, 255, 255) else pc("#F3C6DA")
                    val x = i * (bw + gap); c.drawRoundRect(x, (height - hh) / 2, x + bw, (height + hh) / 2, Ui.dp(2f), Ui.dp(2f), p)
                }
            }
        }
        right.addView(bars, lp(MATCH, dpi(22f)))
        val time = sdText(context, mmss(secs), 11.5f, if (mine) pa(217, 255, 255, 255) else pk.soft, bold = false)
        time.fontFeatureSettings = "tnum"   // the playing time keeps still (all digits one width)
        right.addView(time)
        r.addView(right, lp(0, WRAP, 1f))
        fun paint(playing: Boolean) { ic.setImageDrawable(Icon(if (playing) Lucide.Pause else Lucide.Play, if (mine) pk.hot else Color.WHITE, 17f, 2f, if (mine) pk.hot else Color.WHITE)) }
        paint(false)
        play.contentDescription = "Play voice message"
        play.press().onTap {
            Voice.toggle(uri, onState = { playing, pos, dur ->
                paint(playing)
                bars.pct = if (dur > 0) min(100f, (pos / dur * 100).toFloat()) else 0f; bars.invalidate()
                time.text = mmss(if (playing || pos > 0) pos else if (dur > 0) dur else secs)
                play.contentDescription = if (playing) "Pause voice message" else "Play voice message"
            })
        }
        return r
    }

    // ═════════════ GIF gifts ═════════════
    private fun fmtHalf(p: Int) = if (p % 2 == 0) (p / 2).toString() else (p / 2.0).toString()
    private fun gifView(g: Gif, big: Boolean, showPrice: Boolean, onPink: Boolean): View {
        val size = if (big) 70f else 46f
        val emoji: View = if (g.many) {
            FrameLayout(context).apply {
                for ((i, t) in listOf(Triple(-0.32f, 0.12f, 0.8f), Triple(0.32f, 0.12f, 0.8f), Triple(0f, 0f, 1f)).withIndex()) {
                    val e = sdText(context, g.e, size * t.third, Color.BLACK, bold = false)
                    addView(e, LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL or Gravity.TOP).apply { leftMargin = dpi(size * 1.6f * t.first * 0.6f * 2); topMargin = dpi(size * 1.15f * t.second) })
                    Emoji.animate(e, g.cls, i * 200L)
                }
                minimumWidth = dpi(size * 1.6f); minimumHeight = dpi(size * 1.15f)
            }
        } else sdText(context, g.e, size, Color.BLACK, bold = false).also { Emoji.animate(it, g.cls) }
        if (!g.vip) {
            val v = vbox(context, 2f, Gravity.CENTER_HORIZONTAL).apply { if (big) setPadding(dpi(8f), dpi(4f), dpi(8f), dpi(4f)) }
            v.addView(emoji, lp(WRAP, WRAP))
            v.addView(sdText(context, g.label, if (big) 18f else 15f, if (onPink) Color.WHITE else pk.wine, italic = true), lp(WRAP, WRAP))
            if (showPrice) v.addView(sdText(context, g.price.toString(), 11.5f, if (onPink) Color.WHITE else pk.hot).icon(Icon(Lucide.CoinsIcon, if (onPink) Color.WHITE else pk.hot, 12f), 3f).apply { alpha = 0.9f }, lp(WRAP, WRAP))
            return v
        }
        // premium gift card: gold frame, glow, sparkles, shine
        val w = if (big) 190f else 150f
        val card = FrameLayout(context).apply {
            background = VipBg(); clipToOutline = true; outlineProvider = roundOutline(20f); elevation = Ui.dp(4f)
            outlineSpotShadowColorCompat(pa(191, 200, 10, 100))
            setPadding(dpi(if (big) 10f else 8f), dpi(if (big) 16f else 12f), dpi(if (big) 10f else 8f), dpi(if (big) 12f else 10f))
        }
        val glowTop = if (big) 50f else 40f
        card.addView(Glow(context, size).also { Emoji.animate(it, "glow") }, LayoutParams(dpi(size * 2), dpi(size * 2), Gravity.CENTER_HORIZONTAL).apply { topMargin = dpi(glowTop - size) - dpi(if (big) 16f else 12f) })
        if (!Lite.on) card.addView(Sparkles(context, size * 0.85f), LayoutParams(dpi(size * 2), dpi(size * 2), Gravity.CENTER_HORIZONTAL).apply { topMargin = dpi(glowTop - size) - dpi(if (big) 16f else 12f) })
        val v = vbox(context, 0f, Gravity.CENTER_HORIZONTAL)
        v.addView(emoji, lp(WRAP, WRAP))
        v.addView(sdText(context, g.label, if (big) 20f else 17f, Color.WHITE, italic = true).shadow(6f, 1f, pa(128, 90, 0, 30)), lp(WRAP, WRAP, t = 4f))
        val chip = sdText(context, "PREMIUM" + if (showPrice) " · " else "", 11f, pc("#5A2A00")).apply {
            letterSpacing = .06f; gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(pc("#FBE7B5"), pc("#E2B04F"))).apply { cornerRadius = Ui.dp(99f) }
            setPadding(dpi(8f), dpi(2f), dpi(8f), dpi(2f))
        }
        if (showPrice) chip.text = android.text.SpannableStringBuilder("PREMIUM · ").append(coinSpan(11f, pc("#5A2A00"))).append(g.price.toString())
        v.addView(chip, lp(WRAP, WRAP, t = 4f))
        card.addView(v, LayoutParams(-1, -2))
        if (!Lite.on) card.addView(Shine(context), LayoutParams(-1, -1))
        return FrameLayout(context).apply { addView(card, LayoutParams(dpi(w), -2)) }
    }
    private fun coinSpan(sizeDp: Float, color: Int): CharSequence {
        val s = android.text.SpannableString("￼")
        val d = Icon(Lucide.CoinsIcon, color, sizeDp); d.setBounds(0, 0, d.intrinsicWidth, d.intrinsicHeight)
        s.setSpan(IconSpan(d, Ui.dpi(3f), false), 0, 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return s
    }
    /** radial-gradient(120% 90% at 50% 0%, rgba(255,226,170,.6), rgba(226,20,112,.92) 55%, rgba(128,6,56,.98)) + gold border */
    private class VipBg(private val strong: Boolean = false) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val s = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Ui.c("#F8E2AD"); strokeWidth = Ui.dp(1.5f) }
        override fun onBoundsChange(b: android.graphics.Rect) {
            p.shader = RadialGradient(0f, 0f, 1f, intArrayOf(Color.argb(if (strong) 191 else 153, 255, 226, 170), Rs.argb(235, 226, 20, 112), Rs.argb(250, 128, 6, 56)), floatArrayOf(0f, if (strong) .6f else .55f, 1f), Shader.TileMode.CLAMP).apply {
                setLocalMatrix(android.graphics.Matrix().apply { setScale(b.width() * 1.2f, b.height() * 0.9f); postTranslate(b.exactCenterX(), b.top.toFloat()) })
            }
        }
        override fun draw(c: Canvas) { val r = Ui.dp(if (strong) 16f else 20f); val b = RectF(bounds); c.drawRoundRect(b, r, r, p); b.inset(Ui.dp(.75f), Ui.dp(.75f)); c.drawRoundRect(b, r, r, s) }
        override fun setAlpha(a: Int) {}
        override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }
    private class Glow(ctx: Context, private val size: Float) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            p.shader = RadialGradient(w / 2f, h / 2f, w / 2f * 1.414f, intArrayOf(Color.argb(153, 255, 236, 190), Rs.argb(51, 255, 160, 200), Color.argb(0, 0, 0, 0)), floatArrayOf(0f, .5f, .7f), Shader.TileMode.CLAMP)
        }
        override fun onDraw(c: Canvas) { c.drawCircle(width / 2f, height / 2f, width / 2f, p) }
    }
    /** three ✨ orbiting the gift */
    private class Sparkles(ctx: Context, private val radiusDp: Float) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = Ui.dp(10f); textAlign = Paint.Align.CENTER }
        private val t0 = System.currentTimeMillis()
        override fun onDraw(c: Canvas) {
            val now = System.currentTimeMillis() - t0
            for (i in 0 until 3) {
                val dur = (2.6 + i * 0.7) * 1000; val delay = -i * 900
                val a = 2 * Math.PI * (((now - delay) % dur) / dur)
                val x = width / 2f + (Ui.dp(radiusDp) * kotlin.math.cos(a)).toFloat(); val y = height / 2f + (Ui.dp(radiusDp) * sin(a)).toFloat()
                c.drawText("✨", x, y + Ui.dp(4f), p)
            }
            if (!Lite.reducedMotion && isShown) postInvalidateOnAnimation()
        }
    }
    /** the light sweeping across a premium gift */
    private class Shine(ctx: Context) : View(ctx) {
        private val p = Paint()
        private val t0 = System.currentTimeMillis()
        private val pGradient = app.truefind.android.GradientBrush(LinearGradient(0f, 0f, 1f, 0f, intArrayOf(Color.argb(0, 255, 255, 255), Color.argb(77, 255, 255, 255), Color.argb(0, 255, 255, 255)), null, Shader.TileMode.CLAMP))
        override fun onDraw(c: Canvas) {
            if (Lite.reducedMotion) return
            val f = ((System.currentTimeMillis() - t0) % 3200) / 3200f
            val k = if (f < 0.6f) EASE.getInterpolation(f / 0.6f) else 1f
            val w = width * 0.4f
            val x = (-1.4f + k * 3.8f) * w
            c.withSavedCanvas { c.skew(-0.32f, 0f); c.translate(x, 0f)
                p.shader = pGradient.line(0f, 0f, w, 0f)
            c.drawRect(0f, 0f, w, height.toFloat(), p); }
            if (isShown) postInvalidateOnAnimation()
        }
        companion object { val EASE = android.view.animation.AccelerateDecelerateInterpolator() }
    }

    /**
     * A tap on a gift sends it at once (owner, 1 Dec: "एक बार select करने पर ही send"); only when the coins are too few
     * does the box with "Top up" open. (Two taps in a row on gifts send one: the second waits 0.7 s.)
     */
    private fun pickGif(g: Gif) {
        val now = System.currentTimeMillis()
        if (now - swipedAt < 350 || now - gifSentAt < 700) return
        if (boxLocked) { openUnlock(); return }
        val bal = balance
        if (bal != null && bal < g.price) { giftSheet(g); return }
        gifSentAt = now
        try { performHapticFeedback(android.view.HapticFeedbackConstants.KEYBOARD_TAP) } catch (e: Exception) { /* fine */ }
        gifOpen = false; renderTray()
        sendGifNow(g)
    }
    private var gifSentAt = 0L
    private var swipedAt = 0L

    private fun renderTray() {
        tray.removeAllViews()
        tray.visibility = if (gifOpen && blockRow == null) VISIBLE else GONE
        if (tray.isGone) tray.tag = null
        if (sdLook) { gifBtn.background = rounded(if (gifOpen) VIOLET else Color.WHITE, 7f, 1.6f, VIOLET); gifBtn.setTextColor(if (gifOpen) Color.WHITE else VIOLET) }
        else { gifBtn.background = rounded(if (gifOpen) pk.pill else pk.tint, 18f); gifBtn.setTextColor(if (gifOpen) Color.WHITE else pk.hot) }
        giftBtn.background = if (gifOpen) oval(Rs.M) else oval(Color.WHITE, 1f, Rs.LINE)
        giftBtn.setImageDrawable(Icon(Lucide.Gift, if (gifOpen) Color.WHITE else Rs.M, 24f, 1.9f))
        if (!gifOpen || blockRow != null) return
        val box = vbox(context).apply { background = rounded(Color.WHITE, 22f, 1f, pk.line2); setPadding(dpi(10f), dpi(10f), dpi(10f), dpi(8f)); elevation = Ui.dp(6f) }
        val head = hbox(context, 8f)
        head.addView(sdText(context, "Send a GIF", 20f, pk.deep), lp(0, WRAP, 1f))
        val bal = sdText(context, "${balance ?: "–"} ", 14f, pk.wine).apply {
            gravity = Gravity.CENTER_VERTICAL; background = rounded(pk.tint2, 16f, 1f, pk.line); setPadding(dpi(11f), 0, dpi(11f), 0)
            setCompoundDrawablesWithIntrinsicBounds(Icon(Lucide.CoinsIcon, pk.hot, 15f), null, null, null); compoundDrawablePadding = dpi(5f)
            append(android.text.SpannableString("+").apply { setSpan(android.text.style.ForegroundColorSpan(pk.hot), 0, 1, 0); setSpan(android.text.style.RelativeSizeSpan(16f / 14f), 0, 1, 0) })
            contentDescription = "Balance ${balance ?: "–"} coins. Top up"
        }
        head.addView(bal.press().onTap { go("/wallet?app=$chatApp", null) }, lp(WRAP, dpi(32f)))
        head.addView(ImageView(context).apply { setImageDrawable(Icon(Lucide.X, pk.wine, 20f)); scaleType = ImageView.ScaleType.CENTER; contentDescription = "Close GIFs" }.onTap { gifOpen = false; renderTray() }, lp(dpi(36f), dpi(36f)))
        box.addView(head, lp(MATCH, WRAP, l = 2f, r = 2f, b = 8f))
        // the categories
        val tabsScroll = HorizontalScrollView(context).apply { isHorizontalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER }
        val tabs = hbox(context, 6f)
        var selectedTab: View? = null
        for (t in GIF_GROUPS) {
            val on = gifTab == t.first
            val tv = sdText(context, (if (t.first == "premium") "👑 " else "") + t.second, 14f, if (on) Color.WHITE else pk.wine).apply {
                gravity = Gravity.CENTER; setPadding(dpi(14f), 0, dpi(14f), 0)
                background = if (on) (if (t.first == "premium") GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(pc("#F2B84B"), pc("#FF6FAF"), pc("#E3086C"))).apply { cornerRadius = Ui.dp(17f) } else ckPill(17f)) else rounded(Color.WHITE, 17f, 1f, pk.line2)
            }
            if (on) selectedTab = tv
            tabs.addView(tv.press().onTap { gifTab = t.first; renderTray() }, lp(WRAP, dpi(34f)))
        }
        tabsScroll.addView(tabs)
        box.addView(tabsScroll, lp(MATCH, WRAP, b = 10f))
        selectedTab?.let { st -> tabsScroll.post { tabsScroll.smoothScrollTo(max(0, st.left - (tabsScroll.width - st.width) / 2), 0) } }
        // the grid (swipe sideways for the next category)
        val gridScroll = ScrollView(context).apply { isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER }
        val grid = vbox(context, 8f)
        val list = GIFS.filter { it.g == gifTab }
        val cellW = (resources.displayMetrics.widthPixels - dpi(20f) - dpi(20f) - dpi(8f) * 3) / 4
        for (i in list.indices step 4) {
            val row = hbox(context, 8f, Gravity.TOP)
            for (g in list.subList(i, min(i + 4, list.size))) row.addView(gifTile(g), lp(cellW, (cellW / 0.86f).toInt()))
            grid.addView(row, lp(MATCH, WRAP))
        }
        gridScroll.addView(grid)
        var sx = 0f; var sy = 0f; var st0 = 0L
        gridScroll.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { sx = e.rawX; sy = e.rawY; st0 = System.currentTimeMillis() }
                MotionEvent.ACTION_UP -> {
                    val dx = (e.rawX - sx) / Ui.density; val dy = (e.rawY - sy) / Ui.density
                    if (abs(dx) >= 45 && abs(dx) >= abs(dy) * 1.3f && System.currentTimeMillis() - st0 <= 800) {
                        val i = GIF_GROUPS.indexOfFirst { it.first == gifTab }
                        val next = GIF_GROUPS[max(0, min(GIF_GROUPS.size - 1, i + if (dx < 0) 1 else -1))]
                        if (next.first != gifTab) { gifTab = next.first; swipedAt = System.currentTimeMillis(); post { renderTray() } }
                    }
                }
            }
            false
        }
        box.addView(gridScroll, lp(MATCH, dpi(214f)))
        box.addView(sdText(context, "Swipe left or right for more · Text messages are free", 12.5f, pk.soft, bold = false).apply { gravity = Gravity.CENTER }, lp(MATCH, WRAP, l = 4f, r = 4f, t = 8f))
        tray.addView(box, LayoutParams(-1, -2))
        if (tray.tag != "up") { tray.tag = "up"; tray.translationY = Ui.dp(300f); tray.animate().translationY(0f).setStartDelay(70).setDuration(340).setInterpolator(SdLayer.EASE_UP).start() }
    }
    private fun gifTile(g: Gif): View {
        val v = vbox(context, 3f, Gravity.CENTER).apply {
            background = if (g.vip) VipBg(true) else rounded(pk.tint2, 16f, 1f, pk.line2)
            if (g.vip) { elevation = Ui.dp(4f); outlineSpotShadowColorCompat(pa(178, 200, 10, 100)) }
            setPadding(dpi(2f), dpi(6f), dpi(2f), dpi(6f))
            contentDescription = "${g.label} GIF, ${g.price} ${if (g.price == 1) "coin" else "coins"}"
        }
        val e = sdText(context, g.e, 30f, Color.BLACK, bold = false); v.addView(e, lp(WRAP, WRAP)); Emoji.animate(e, g.cls)
        v.addView(sdText(context, g.label, 12f, if (g.vip) Color.WHITE else pk.wine).oneLine().apply { gravity = Gravity.CENTER }, lp(MATCH, WRAP))
        val price = sdText(context, g.price.toString(), 12f, if (g.vip) pc("#5A2A00") else pk.hot).icon(Icon(Lucide.CoinsIcon, if (g.vip) pc("#5A2A00") else pk.hot, 12f), 3f).apply {
            gravity = Gravity.CENTER_VERTICAL
            if (g.vip) { background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(pc("#FBE7B5"), pc("#E2B04F"))).apply { cornerRadius = Ui.dp(99f) }; setPadding(dpi(7f), dpi(1f), dpi(7f), dpi(1f)) }
        }
        v.addView(price, lp(WRAP, WRAP))
        return v.press().onTap { pickGif(g) }
    }

    // ═════════════ composer — text + GIF only ═════════════
    private fun buildComposer(): View {
        composer.setPadding(dpi(12f), dpi(8f), dpi(12f), dpi(12f))
        val row = hbox(context, 8f, Gravity.BOTTOM)
        // Reconnect's look: the gifts on a round button of their own, left of the message box
        giftBtn.setImageDrawable(Icon(Lucide.Gift, Rs.M, 24f, 1.9f)); giftBtn.scaleType = ImageView.ScaleType.CENTER
        giftBtn.background = oval(Color.WHITE, 1f, Rs.LINE); giftBtn.contentDescription = "Gifts"
        giftBtn.press().onTap { gifOpen = !gifOpen; if (gifOpen) { hideKeyboard(); emojiOpen = false; renderEmoji() }; renderTray() }
        row.addView(giftBtn, lp(dpi(52f), dpi(52f)))
        inputBox.orientation = LinearLayout.HORIZONTAL; inputBox.gravity = Gravity.CENTER_VERTICAL
        inputBox.background = rounded(Color.WHITE, 26f, 1.5f, pk.line)
        inputBox.elevation = Ui.dp(3f); inputBox.outlineSpotShadowColorCompat(pa(115, 150, 0, 60))
        inputBox.setPadding(dpi(6f), 0, dpi(6f), 0); inputBox.minimumHeight = dpi(52f)
        gifBtn.gravity = Gravity.CENTER; gifBtn.letterSpacing = .05f; gifBtn.setPadding(dpi(11f), 0, dpi(11f), 0); gifBtn.contentDescription = "GIFs"
        gifBtn.press().onTap { if (boxLocked) { openUnlock(); return@onTap }; gifOpen = !gifOpen; if (gifOpen) { hideKeyboard(); if (emojiOpen) { emojiOpen = false; renderEmoji() } }; renderTray() }
        inputBox.addView(gifBtn, lp(WRAP, dpi(36f)))
        input.background = null; input.setTextColor(pk.ink); input.setHintTextColor(pc("#A8909C")); input.typeface = Ui.regular
        input.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dp(16f)); input.isSingleLine = true; input.filters = arrayOf(InputFilter.LengthFilter(500))
        input.imeOptions = EditorInfo.IME_ACTION_SEND or EditorInfo.IME_FLAG_NO_EXTRACT_UI; input.setPadding(dpi(6f), 0, dpi(6f), 0)
        input.contentDescription = "Message"
        input.setOnClickListener { if (boxLocked) openUnlock() }
        input.setOnEditorActionListener { _, a, ev -> if (a == EditorInfo.IME_ACTION_SEND || (ev?.keyCode == KeyEvent.KEYCODE_ENTER && ev.action == KeyEvent.ACTION_DOWN)) { send(); true } else false }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { onType(s.toString()) }
        })
        input.setOnFocusChangeListener { _, f ->
            inputBox.background = rounded(Color.WHITE, 26f, if (sdLook) 1f else 1.5f, if (f) pk.rose else pk.line)
            if (f) { if (gifOpen) { gifOpen = false; renderTray() }; main.postDelayed({ scrollToEnd(false) }, 250) }
        }
        inputBox.addView(input, lp(0, dpi(48f), 1f))
        emojiBtn.scaleType = ImageView.ScaleType.CENTER; emojiBtn.contentDescription = "Emojis"
        emojiBtn.press().onTap { if (boxLocked) { openUnlock(); return@onTap }; emojiOpen = !emojiOpen; if (emojiOpen && gifOpen) { gifOpen = false; renderTray() }; renderEmoji() }
        inputBox.addView(emojiBtn, lp(dpi(38f), dpi(44f)))
        counter.visibility = GONE
        inputBox.addView(counter, lp(WRAP, WRAP, r = 4f))
        row.addView(inputBox, lp(0, WRAP, 1f))
        sendBtn.background = ckOval()
        sendIcon.setImageDrawable(Icon(Lucide.Send, Color.WHITE, 21f)); sendIcon.scaleType = ImageView.ScaleType.CENTER; sendIcon.translationX = -Ui.dp(2f)
        sendBtn.addView(sendIcon, LayoutParams(-1, -1)); sendBtn.addView(sendSpin, LayoutParams(dpi(21f), dpi(21f), Gravity.CENTER)); sendSpin.visibility = GONE
        sendBtn.contentDescription = "Send"
        sendBtn.press().onTap { send() }
        row.addView(sendBtn, lp(dpi(52f), dpi(52f)))
        // swipe to reply / Edit (owner, 1 Dec): "Replying to Priya" · the words · ✕, over the message box
        replyBar.orientation = LinearLayout.HORIZONTAL; replyBar.gravity = Gravity.CENTER_VERTICAL
        replyBar.background = rounded(Color.WHITE, 18f); replyBar.setPadding(dpi(12f), dpi(8f), dpi(4f), dpi(8f))
        replyIcon.scaleType = ImageView.ScaleType.CENTER
        replyIcon.background = rounded(Ui.c("#EEEAFF"), 10f)
        replyBar.addView(replyIcon, lp(dpi(34f), dpi(34f), r = 10f))
        val replyWords = vbox(context)
        replyWords.addView(replyTitle.oneLine(), lp(WRAP, WRAP))
        replyWords.addView(replyBody, lp(MATCH, WRAP, t = 2f))
        replyBar.addView(replyWords, lp(0, WRAP, 1f))
        replyBar.addView(ImageView(context).apply {
            setImageDrawable(Icon(Lucide.X, Ui.c("#636D85"), 18f, 2.4f)); scaleType = ImageView.ScaleType.CENTER; contentDescription = "Cancel"
        }.onTap { cancelBar() }, lp(dpi(44f), dpi(44f)))
        replyBar.visibility = GONE
        val stack = vbox(context)
        stack.addView(replyBar, lp(MATCH, WRAP, b = 8f))
        stack.addView(row, lp(MATCH, WRAP))
        composer.addView(stack, LayoutParams(-1, -2))
        // blocked: "You blocked Priya." · Unblock
        blockedBar.orientation = LinearLayout.HORIZONTAL; blockedBar.gravity = Gravity.CENTER_VERTICAL
        blockedBar.background = rounded(Color.WHITE, 20f, 1f, pk.line); blockedBar.elevation = Ui.dp(3f)
        blockedBar.setPadding(dpi(14f), dpi(12f), dpi(14f), dpi(12f))
        blockedBar.addView(ImageView(context).apply { setImageDrawable(Icon(Lucide.Ban, CK.red, 19f)) }, lp(dpi(19f), dpi(19f), r = 10f))
        blockedBar.addView(blockedText, lp(0, WRAP, 1f))
        blockedBar.addView(unblockBtn.apply { gravity = Gravity.CENTER; background = ckPill(19f); setPadding(dpi(16f), 0, dpi(16f), 0) }.press().onTap { unblock() }, lp(WRAP, dpi(38f), l = 10f))
        blockedBar.visibility = GONE
        composer.addView(blockedBar, LayoutParams(-1, -2))
        return composer
    }
    private fun renderComposer() {
        val blocked = blockRow != null
        (inputBox.parent as View).visibility = if (blocked) GONE else VISIBLE
        if ((blocked || locked) && (replyTo != null || editing != null)) { replyTo = null; if (editing != null) { editing = null; quietText = true; input.setText(""); quietText = false } }
        renderReplyBar()
        blockedBar.visibility = if (blocked) VISIBLE else GONE
        blockedText.showLabel(R.string.label_chat_room_you_blocked, firstName.ifEmpty { "this person" })
        if (blocked && emojiOpen) emojiOpen = false
        renderEmoji()
        input.hint = if (boxLocked) "Unlock to chat with ${firstName.ifEmpty { "them" }}" else if (locked) "Free message to $firstName…" else "Message $firstName…"
        // locked (no free message left): the box takes no typing; a tap on it brings up the Reconnect card
        input.isFocusable = !boxLocked; input.isFocusableInTouchMode = !boxLocked
        if (boxLocked && input.hasFocus()) hideKeyboard()
        renderSendState()
    }
    private fun renderSendState() {
        val t = input.text.toString()
        val can = t.trim().isNotEmpty()
        // Reconnect: the round white button stays white; only its plane is faint while there is nothing to send
        if (sdLook) { sendBtn.alpha = 1f; sendBtn.elevation = 0f; sendIcon.alpha = if (can || locked) 1f else 0.5f }
        else { sendBtn.alpha = if (can) 1f else 0.45f; sendBtn.elevation = if (can) Ui.dp(6f) else 0f; sendIcon.alpha = 1f }
        sendIcon.visibility = VISIBLE; sendSpin.visibility = GONE
        counter.visibility = if (t.length > 400) VISIBLE else GONE; counter.showLabel(R.string.label_chat_room_500, t.length)
    }
    private fun hideKeyboard() {
        (context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(input.windowToken, 0)
        input.clearFocus()
    }

    // ═════════════ gift effect: after a gift, it floats over the chat (and their profile) like sparkles ═════════════
    private val fxEnd = Runnable { refreshFx() }
    private var fxId = ""
    private fun refreshFx() {
        main.removeCallbacks(fxEnd)
        var found: Triple<JSONObject, Gif, Long>? = null
        val now = System.currentTimeMillis()
        for (i in messages.indices.reversed()) {
            val m = messages[i]; val at = SdRules.ms(m.optString("created_date"))
            if (at != 0L && at < now - 10 * 60_000) break
            val g = gifOf(m.optString("gif_id")) ?: continue
            if (at == 0L) continue
            val until = at + fxMinutes(g) * 60_000L
            if (until > now) { found = Triple(m, g, until); break }
        }
        if (found == null || error.isNotEmpty() || !shownNow) { fx?.let { (it.parent as? ViewGroup)?.removeView(it) }; fx = null; fxId = ""; return }
        val (m, g, until) = found
        if (fxId != m.optString("id")) {
            fx?.let { (it.parent as? ViewGroup)?.removeView(it) }
            val who = if (isMine(m)) "You" else firstName.ifEmpty { "They" }
            val v = GiftFxView(context, g, who)
            v.elevation = Ui.dp(60f) + 79f
            host.addView(v, LayoutParams(-1, -1))
            fx = v
            fxId = m.optString("id")
        }
        main.postDelayed(fxEnd, max(1000L, until - now + 50))
    }
    private fun fxMinutes(g: Gif) = if (g.g == "premium") 10 else if (g.g == "toys") 5 else 1

    // ═════════════ their profile, menu, sheets ═════════════
    private fun openProfile() { if (other != null) { gifOpen = false; renderTray(); profilePage() } }

    /**
     * Their profile (owner, 4 Dec 2026): the same Instagram-style page as everywhere — photo on the left, name, Online,
     * place, Followers · Following, Follow and "Back to Chat", bio, interests and every photo; ⋮ keeps the chat's
     * Block / Unblock and Report. (The old pink profile is kept only for a chat without the person's id.)
     */
    private fun profilePage() {
        val o = other ?: return
        val uid = o.optString("user_id")
        if (uid.isNotEmpty() && (Demo.on || !uid.startsWith("demo"))) {
            MemberProfile.open(MemberProfile.Host(tfLayer, tfToast, { p -> go(p, null) }, host, fromChat = true,
                chatMenu = { anchor, closePage -> profileMenu(anchor, closePage) }), uid)
            return
        }
        oldProfilePage()
    }
    private fun oldProfilePage() {
        val o = other ?: return
        val root = FrameLayout(context)
        if (sdLook) root.setBackgroundColor(Rs.BG_TOP) else root.addView(PinkBackdrop(context).apply { rose = false }, LayoutParams(-1, -1))
        val sc = ScrollView(context).apply { isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS }
        root.addView(sc, LayoutParams(-1, -1))
        val col = vbox(context)
        sc.addView(col, LayoutParams(-1, -2))
        var close: () -> Unit = {}
        val d = JSONObject(o.toString())
        // the rest of the profile (about, city, interests…) when it arrives
        val pid = SdRules.s(o, "profile_id")
        fun draw() {
            col.removeAllViews()
            val name = SdRules.s(d, "full_name", "name").ifEmpty { SdRules.s(o, "name") }
            val first = name.trim().split(Regex("\\s+")).firstOrNull().orEmpty()
            val age = SdRules.ageOf(d)
            val where = listOf(SdRules.s(d, "city"), SdRules.s(d, "state").takeIf { it != SdRules.s(d, "city") }.orEmpty()).filter { it.isNotEmpty() }.joinToString(", ")
            val about = SdRules.s(d, "bio", "about", "description")
            val verified = d.optBoolean("verified") || d.optBoolean("is_verified") || SdRules.s(d, "account_type").lowercase() == "creator"
            val online = isOnline
            // top bar
            val top = FrameLayout(context).apply { setPadding(dpi(6f), dpi(16f), dpi(8f), 0) }
            top.addView(ImageView(context).apply { setImageDrawable(Icon(Lucide.ArrowLeft, onBg, 26f, 2.3f)); scaleType = ImageView.ScaleType.CENTER; contentDescription = "Back to chat" }.press().onTap { close() },
                LayoutParams(dpi(44f), dpi(44f), Gravity.START))
            val more = ImageView(context).apply { setImageDrawable(Icon(Lucide.MoreVertical, onBg, 24f, 2.6f)); scaleType = ImageView.ScaleType.CENTER; contentDescription = "More options" }
            top.addView(more.press().onTap { profileMenu(more) { close() } }, LayoutParams(dpi(44f), dpi(44f), Gravity.END))
            col.addView(top, lp(MATCH, WRAP))
            // round photo
            val ph = FrameLayout(context)
            val ring = FrameLayout(context).apply { background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(pc("#F7569F"), pc("#C7105F"))).apply { shape = GradientDrawable.OVAL }; setPadding(dpi(4f), dpi(4f), dpi(4f), dpi(4f)); elevation = Ui.dp(8f); outlineSpotShadowColorCompat(pa(153, 200, 16, 100)) }
            val white = FrameLayout(context).apply { background = oval(Color.WHITE); setPadding(dpi(5f), dpi(5f), dpi(5f), dpi(5f)) }
            val photo = RoundPhoto(context, 186f)
            photo.set(listOf(otherPhotoRaw), Demo.round(JSONObject().put("id", pid).put("gender", SdRules.s(o, "gender")), Ui.dpi(186f)))
            white.addView(photo, LayoutParams(-1, -1)); ring.addView(white, LayoutParams(-1, -1))
            ph.addView(ring, LayoutParams(dpi(204f), dpi(204f)))
            if (verified) ph.addView(ImageView(context).apply { setImageDrawable(Seal(46f, if (sdLook) Rs.SEAL else KP.rose)); scaleType = ImageView.ScaleType.CENTER; background = oval(Color.WHITE); elevation = Ui.dp(10f) }, LayoutParams(dpi(54f), dpi(54f), Gravity.END or Gravity.BOTTOM).apply { rightMargin = dpi(2f); bottomMargin = dpi(8f) })
            ph.contentDescription = if (otherPhotoRaw.isNotEmpty()) "See ${first.ifEmpty { "their" }} photo" else "No photo"
            ph.onTap { Photos.loadFull(otherPhotoRaw, 1600) { b -> if (b != null) viewPhoto(b) } }
            col.addView(ph, lp(dpi(204f), dpi(204f), t = 4f, gravity = Gravity.CENTER_HORIZONTAL))
            // name · city
            val nameRow = hbox(context, 10f, Gravity.CENTER)
            val glow = if (sdLook) Color.TRANSPARENT else Rs.argb(71, 160, 20, 80)
            nameRow.addView((if (sdLook) Rs.title(context, first.ifEmpty { "Member" } + (age?.let { ", $it" } ?: ""), 28f) else sdText(context, first.ifEmpty { "Member" } + (age?.let { ", $it" } ?: ""), 30f, Color.WHITE)).oneLine().shadow(2f, 1f, glow), lp(WRAP, WRAP))
            if (online) nameRow.addView(LiveDot(context, 12f))
            col.addView(nameRow, lp(MATCH, WRAP, l = 24f, r = 24f, t = 18f))
            col.addView(sdText(context, if (online) "Online now" else lastSeenOf(o), 15f, if (sdLook) Rs.SUB else Color.WHITE).shadow(2f, 1f, glow).apply { gravity = Gravity.CENTER }, lp(MATCH, WRAP, t = 6f))
            if (where.isNotEmpty()) col.addView(sdText(context, where, 17f, onBg).oneLine().shadow(2f, 1f, glow).icon(Icon(Lucide.MapPin, if (sdLook) Rs.ICON else Color.WHITE, 19f, 2f), 6f), lp(WRAP, WRAP, t = 6f, gravity = Gravity.CENTER_HORIZONTAL))
            // main button: back to the chat
            val back = sdText(context, "Back to Chat", 22f, Color.WHITE).icon(Icon(Lucide.MessageCircleMore, Color.WHITE, 27f, 2f), 10f).apply { gravity = Gravity.CENTER }
            val backBox = FrameLayout(context).apply { background = ckBtn(30f, Color.WHITE); elevation = Ui.dp(6f); outlineSpotShadowColorCompat(pa(191, 190, 0, 85)); addView(back, LayoutParams(-2, -1, Gravity.CENTER)) }
            col.addView(backBox.press().onTap { close() }, lp(MATCH, dpi(60f), l = 24f, r = 24f, t = 18f))
            col.addView(sdText(context, "Your private chat with ${first.ifEmpty { "them" }}. Numbers, links and IDs stay hidden.", 14f, pk.wine).apply { gravity = Gravity.CENTER; lineHeight(1.2f) }, lp(MATCH, WRAP, l = 24f, r = 24f, t = 8f))
            // about
            val sec = vbox(context).apply { setPadding(dpi(24f), 0, dpi(24f), 0) }
            if (about.isNotEmpty()) {
                sec.addView(sdText(context, "About Me", 21f, pc("#A1144A")))
                sec.addView(sdText(context, about, 17f, pc("#161216"), bold = false).lineHeight(1.2f), lp(MATCH, WRAP, t = 8f))
            }
            val g = SdRules.sexOf(d)
            val job = SdRules.s(d, "profession", "job", "work", "occupation")
            val chips = listOfNotNull(age?.let { Lucide.Calendar to "$it Years" }, g.takeIf { it.isNotEmpty() }?.let { Lucide.User to if (it == "f") "Female" else "Male" },
                job.takeIf { it.isNotEmpty() }?.let { Lucide.Briefcase to it },
                SdRules.s(d, "education").takeIf { it.isNotEmpty() }?.let { Lucide.Sparkles to it }).take(5)
            if (chips.isNotEmpty()) sec.addView(SdProfileView.Flow(context, 6f).apply {
                for ((ic, t) in chips) addView(sdText(context, t, 14.5f, pk.ink, bold = false).icon(Icon(ic, pc("#97294B"), 16f, 2f), 5f).apply { gravity = Gravity.CENTER_VERTICAL; background = rounded(Color.WHITE, 999f, 1f, pc("#EED6E2")); setPadding(dpi(9f), 0, dpi(11f), 0); minHeight = dpi(36f) })
            }, lp(MATCH, WRAP, t = 14f))
            val tagsArr = d.optJSONArray("interests") ?: d.optJSONArray("hobbies")
            val tags = (0 until (tagsArr?.length() ?: 0)).map { tagsArr!!.opt(it).toString() }.take(8)
            if (tags.isNotEmpty()) sec.addView(SdProfileView.Flow(context, 6f).apply {
                for (t in tags) addView(sdText(context, t, 14f, pk.wine).apply { background = rounded(pk.tint2, 99f, 1f, pk.line); setPadding(dpi(12f), dpi(7f), dpi(12f), dpi(7f)) })
            }, lp(MATCH, WRAP, t = 8f))
            val main1 = SdRules.s(d, "photo"); val main2 = SdRules.s(d, "profile_picture")
            val pics = photoListOf(d).filter { it != main1 && it != main2 }.take(4)
            if (pics.isNotEmpty()) {
                val row = hbox(context, 8f, Gravity.TOP)
                val side = (resources.displayMetrics.widthPixels - dpi(48f) - dpi(8f) * 3) / 4
                for (u in pics) {
                    val f = FrameLayout(context).apply { background = rounded(pk.tint, 14f, 1f, pk.line2); clipToOutline = true; outlineProvider = roundOutline(14f); contentDescription = "See photo" }
                    val img = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
                    f.addView(img, LayoutParams(-1, -1))
                    Photos.loadFull(u, 600) { b -> if (b != null) img.setImageBitmap(b) }
                    row.addView(f.press().onTap { Photos.loadFull(u, 1600) { b -> if (b != null) viewPhoto(b) } }, lp(side, side))
                }
                sec.addView(row, lp(MATCH, WRAP, t = 14f))
            }
            col.addView(sec, lp(MATCH, WRAP, t = 18f))
            if (verified) {
                val v = vbox(context).apply { setPadding(dpi(24f), 0, dpi(24f), 0) }
                v.addView(sdText(context, "Verification", 21f, pc("#A1144A")))
                val box = hbox(context, 12f).apply { background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(pc("#FDE5F1"), pc("#FFF6FA"))).apply { cornerRadius = Ui.dp(18f); setStroke(dpi(1f), pc("#F5C7DC")) }; setPadding(dpi(14f), dpi(13f), dpi(14f), dpi(13f)) }
                box.addView(ImageView(context).apply { setImageDrawable(Icon(Lucide.ShieldCheck, pk.rose, 38f, 1.8f)) }, lp(dpi(38f), dpi(38f)))
                val tx = vbox(context); tx.addView(sdText(context, "Verified Member", 17f, pc("#A91C56"))); tx.addView(sdText(context, "Identity & profile verified for a safer experience.", 14f, pk.ink2, bold = false).lineHeight(1.1f), lp(WRAP, WRAP, t = 2f))
                box.addView(tx, lp(0, WRAP, 1f))
                v.addView(box, lp(MATCH, WRAP, t = 10f))
                col.addView(v, lp(MATCH, WRAP, t = 22f))
            }
            // rules + block / report
            val rules = hbox(context, 10f, Gravity.TOP).apply { background = rounded(Color.WHITE, 16f, 1f, pk.line2); setPadding(dpi(14f), dpi(12f), dpi(14f), dpi(12f)) }
            rules.addView(ImageView(context).apply { setImageDrawable(Icon(Lucide.Lock, pk.rose, 17f)) }, lp(dpi(17f), dpi(17f), t = 1f))
            rules.addView(sdText(context, "Chat only. Phone numbers, email, links and social IDs (Instagram, Telegram, WhatsApp…) are not allowed — such messages are not sent.", 14f, pk.sub, bold = false).lineHeight(1.2f), lp(0, WRAP, 1f))
            col.addView(rules, lp(MATCH, WRAP, l = 24f, r = 24f, t = 16f))
            val two = hbox(context, 10f, Gravity.CENTER)
            two.addView(sdText(context, if (blockRow != null) "Unblock" else "Block", 15.5f, CK.red).icon(Icon(Lucide.Ban, CK.red, 16f), 6f).apply { gravity = Gravity.CENTER; background = rounded(Color.WHITE, 22f, 1f, pc("#f3a7b5")); setPadding(dpi(18f), 0, dpi(18f), 0) }
                .press().onTap { close(); if (blockRow != null) unblock() else confirm("block") }, lp(WRAP, dpi(44f)))
            two.addView(sdText(context, "Report", 15.5f, pk.ink2).icon(Icon(Lucide.Flag, pk.ink2, 16f), 6f).apply { gravity = Gravity.CENTER; background = rounded(Color.WHITE, 22f, 1f, pk.line); setPadding(dpi(18f), 0, dpi(18f), 0) }
                .press().onTap { close(); report() }, lp(WRAP, dpi(44f)))
            col.addView(two, lp(MATCH, WRAP, t = 14f, b = 30f))
        }
        draw()
        close = layer.page(root, z = 78f)
        if (pid.isNotEmpty()) Api.filter("UserProfile", JSONObject().put("id", pid), null, 1) { r ->
            val row = r.data.optJSONArray("items")?.optJSONObject(0)
            fun use(p: JSONObject) { p.keys().forEach { k -> d.put(k, p.get(k)) }; draw() }
            if (row != null) use(row) else Api.get("UserProfile", pid) { g -> if (g.ok && g.data.length() > 0) use(g.data) }
        }
    }
    private fun profileMenu(anchor: View, closePage: () -> Unit) {
        val panel = vbox(context).apply { background = rounded(Color.WHITE, 16f, 1f, pk.line2); setPadding(dpi(6f), dpi(6f), dpi(6f), dpi(6f)); elevation = Ui.dp(10f) }
        val pop = android.widget.PopupWindow(panel, dpi(176f), ViewGroup.LayoutParams.WRAP_CONTENT, true)
        pop.elevation = Ui.dp(10f)
        panel.addView(sdText(context, if (blockRow != null) "Unblock" else "Block", 15.5f, CK.red).icon(Icon(Lucide.Ban, CK.red, 17f), 10f).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dpi(10f), 0, dpi(10f), 0) }
            .onTap { pop.dismiss(); closePage(); if (blockRow != null) unblock() else confirm("block") }, lp(MATCH, dpi(44f)))
        panel.addView(sdText(context, "Report", 15.5f, pk.ink2).icon(Icon(Lucide.Flag, pk.ink2, 17f), 10f).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(dpi(10f), 0, dpi(10f), 0) }
            .onTap { pop.dismiss(); closePage(); report() }, lp(MATCH, dpi(44f)))
        pop.showAsDropDown(anchor, -dpi(176f) + anchor.width - dpi(4f), dpi(2f))
    }

    private fun sheetPanel(): LinearLayout = vbox(context).apply {
        background = pk.sheet(); setPadding(dpi(18f), dpi(10f), dpi(18f), dpi(18f))
        addView(View(context).apply { background = rounded(pc("#F2C3D8"), 3f) }, lp(dpi(44f), dpi(5f), b = 14f, gravity = Gravity.CENTER_HORIZONTAL))
    }
    private fun sheetRow(icon: String, label: String, sub: String?, danger: Boolean, onClick: () -> Unit): View {
        val r = hbox(context, 12f).apply { background = rounded(Color.WHITE, 16f, 1f, if (danger) pc("#F8C9D3") else pk.line2); setPadding(dpi(12f), dpi(8f), dpi(12f), dpi(8f)); minimumHeight = dpi(58f) }
        r.addView(ImageView(context).apply { setImageDrawable(Icon(icon, if (danger) CK.red else pk.rose, 20f)); scaleType = ImageView.ScaleType.CENTER; background = rounded(if (danger) pc("#FFE4E8") else pk.tint, 12f) }, lp(dpi(40f), dpi(40f)))
        val t = vbox(context)
        t.addView(sdText(context, label, 16f, if (danger) CK.red else pk.ink2))
        if (sub != null) t.addView(sdText(context, sub, 13f, pk.sub, bold = false), lp(WRAP, WRAP, t = 1f))
        r.addView(t, lp(0, WRAP, 1f))
        return r.press().onTap { onClick() }
    }
    private fun menu() {
        val p = sheetPanel()
        val head = hbox(context, 12f).apply { setPadding(dpi(4f), 0, dpi(4f), dpi(8f)) }
        val ring = FrameLayout(context).apply { background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(pc("#F7569F"), pc("#C7105F"))).apply { shape = GradientDrawable.OVAL }; setPadding(dpi(2f), dpi(2f), dpi(2f), dpi(2f)) }
        val w = FrameLayout(context).apply { background = oval(pk.tint, 2f, Color.WHITE); setPadding(dpi(2f), dpi(2f), dpi(2f), dpi(2f)) }
        val ph = RoundPhoto(context, 42f); ph.set(listOf(otherPhotoRaw), Demo.round(JSONObject().put("id", SdRules.s(other, "profile_id")), Ui.dpi(42f)))
        w.addView(ph, LayoutParams(-1, -1)); ring.addView(w, LayoutParams(-1, -1))
        head.addView(ring, lp(dpi(50f), dpi(50f)))
        head.addView(sdText(context, SdRules.s(other, "name"), 22f, pk.deep).oneLine(), lp(0, WRAP, 1f))
        p.addView(head, lp(MATCH, WRAP))
        var close: () -> Unit = {}
        p.addView(sheetRow(Lucide.User, "View profile", null, false) { close(); profilePage() }, lp(MATCH, WRAP, t = 8f))
        p.addView(sheetRow(if (pinned) Lucide.PinOff else Lucide.Pin, if (pinned) "Unpin chat" else "Pin chat", if (pinned) "It goes back to its normal place" else "Keep it at the top of your chats", false) { close(); togglePin() }, lp(MATCH, WRAP, t = 8f))
        if (blockRow != null) p.addView(sheetRow(Lucide.Ban, "Unblock", "Let them message you again", false) { close(); unblock() }, lp(MATCH, WRAP, t = 8f))
        else p.addView(sheetRow(Lucide.Ban, "Block", "They won't be able to message you", true) { close(); confirm("block") }, lp(MATCH, WRAP, t = 8f))
        p.addView(sheetRow(Lucide.Trash2, "Delete chat", "Removes this conversation for you", true) { close(); confirm("delete") }, lp(MATCH, WRAP, t = 8f))
        p.addView(sheetRow(Lucide.Flag, "Report", "Spam, harassment, inappropriate photos…", true) { close(); report() }, lp(MATCH, WRAP, t = 8f))
        p.contentDescription = "Chat options"
        close = layer.sheet(p, z = 80f, maxVh = 0.88f)
    }
    private fun confirm(kind: String) {
        val box = FrameLayout(context).apply { setBackgroundColor(pa(115, 60, 0, 25)); setPadding(dpi(24f), dpi(24f), dpi(24f), dpi(24f)) }
        val card = vbox(context, 0f, Gravity.CENTER_HORIZONTAL).apply { background = rounded(Color.WHITE, 24f, 1f, pk.line2); setPadding(dpi(18f), dpi(22f), dpi(18f), dpi(16f)); elevation = Ui.dp(16f); isClickable = true }
        card.addView(sdText(context, if (kind == "delete") "Delete this chat?" else "Block ${firstName}?", 24f, pk.deep).apply { gravity = Gravity.CENTER })
        card.addView(sdText(context, if (kind == "delete") "All messages in this chat will be removed for you. This can't be undone." else "They won't be able to message you. You can unblock anytime from this chat or Settings.", 15.5f, pk.sub, bold = false).apply { gravity = Gravity.CENTER; lineHeight(1.2f) }, lp(MATCH, WRAP, t = 8f, b = 18f))
        var close: () -> Unit = {}
        val two = hbox(context, 10f)
        two.addView(sdText(context, "Cancel", 16f, pk.ink2).apply { gravity = Gravity.CENTER; background = rounded(Color.WHITE, 24f, 1f, pk.line) }.press().onTap { close() }, lp(0, dpi(48f), 1f))
        two.addView(sdText(context, if (kind == "delete") "Delete" else "Block", 16f, Color.WHITE).apply { gravity = Gravity.CENTER; background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(pc("#F0506C"), pc("#C0153D"))).apply { cornerRadius = Ui.dp(24f) } }
            .press().onTap { close(); if (kind == "delete") deleteChat() else block() }, lp(0, dpi(48f), 1f))
        card.addView(two, lp(MATCH, WRAP))
        box.addView(card, LayoutParams(dpi(340f).coerceAtMost(resources.displayMetrics.widthPixels - dpi(48f)), -2, Gravity.CENTER))
        box.setOnClickListener { close() }
        close = layer.fade(box, z = 85f)
    }

    /** "Pin chat" / "Unpin chat": only my own list changes (pinChat); the chat list puts it on top at once */
    private fun togglePin() {
        if (pinBusy || matchId.isEmpty()) return
        val id = matchId
        val next = !pinned
        if (Demo.on) { pinned = next; ChatCache.chat(id)?.put("pinned", next); onPinned?.invoke(id, next); say(if (next) "Chat pinned to the top." else "Chat unpinned."); return }
        pinBusy = true
        Api.invoke("pinChat", JSONObject().put("match_id", id).put("pin", next)) { r ->
            pinBusy = false
            if (id != matchId) return@invoke
            if (!r.ok) { say(r.data.optString("error").ifEmpty { "Couldn't ${if (next) "pin" else "unpin"} the chat. Try again." }, "err"); return@invoke }
            pinned = next
            ChatCache.chat(id)?.put("pinned", next)
            onPinned?.invoke(id, next)
            say(if (next) "Chat pinned to the top." else "Chat unpinned.")
        }
    }
    /** the chat list moves the chat at once (SecretHome) */
    var onPinned: ((String, Boolean) -> Unit)? = null

    private fun block() {
        val o = other ?: return
        Api.invoke("moderateUser", JSONObject().put("profile_id", SdRules.s(o, "profile_id")).put("action", "block")) { r ->
            if (!r.ok) { say(r.data.optString("error").ifEmpty { "Couldn't block. Try again." }, "err"); return@invoke }
            blockRow = JSONObject()
            say("${firstName.ifEmpty { "They" }} can't message you now.")
            renderComposer(); renderTray(); renderList()
            Api.filter("Block", JSONObject().put("blocker_id", meId), null, 200) { b -> if (b.ok) findBlock(b.data.optJSONArray("items"))?.let { blockRow = it } }
        }
    }
    private fun unblock() {
        val o = other ?: return
        fun done(ok: Boolean, err: String?) {
            if (!ok) { say(err ?: "Couldn't unblock. Try again.", "err"); return }
            blockRow = null; say("Unblocked. You can chat again."); renderComposer(); renderList()
        }
        fun byRow(row: JSONObject?) {
            val id = row?.optString("id").orEmpty()
            if (id.isNotEmpty()) Api.delete("Block", id) { r -> done(r.ok, r.data.optString("error").ifEmpty { null }) }
            else Api.invoke("moderateUser", JSONObject().put("profile_id", SdRules.s(o, "profile_id")).put("action", "unblock")) { r -> done(r.ok, r.data.optString("error").ifEmpty { null }) }
        }
        val row = blockRow
        if (row?.optString("id").isNullOrEmpty()) Api.filter("Block", JSONObject().put("blocker_id", meId), null, 200) { b -> byRow(if (b.ok) findBlock(b.data.optJSONArray("items")) else null) }
        else byRow(row)
    }
    private fun deleteChat() {
        Api.invoke("deleteChat", JSONObject().put("match_id", matchId)) { r ->
            if (!r.ok) { say(if (r.status == 404) "Deleting chats needs a one-time server update." else r.data.optString("error").ifEmpty { "Couldn't delete. Try again." }, "err"); return@invoke }
            held.clear(); writeHeld()
            say("Chat deleted.")
            main.postDelayed({ goBack() }, 500)
        }
    }

    private class Shot(val bytes: ByteArray, val bmp: Bitmap?)
    private fun report() {
        val p = sheetPanel()
        var reason = ""; var details = ""; val shots = ArrayList<Shot>(); var busy = false
        var close: () -> Unit = {}
        p.addView(sdText(context, "Report ${firstName}", 25f, pk.deep), lp(MATCH, WRAP, l = 4f, r = 4f, b = 4f))
        p.addView(sdText(context, "Your report is private. Our team checks it and can remove them from the app. They'll also be blocked for you.", 15f, pk.sub, bold = false).lineHeight(1.2f), lp(MATCH, WRAP, l = 4f, r = 4f, b = 12f))
        val reasons = vbox(context, 6f)
        p.addView(reasons, lp(MATCH, WRAP))
        val detailsIn = EditText(context)
        val hint = sdText(context, "", 13f, pk.soft, bold = false)
        val shotsRow = hbox(context, 8f)
        val sendB = hbox(context, 8f, Gravity.CENTER)
        fun ready() = reason.isNotEmpty() && details.trim().length >= 10
        lateinit var paint: () -> Unit
        paint = {
            reasons.removeAllViews()
            for ((k, label, sub) in REPORT_REASONS) {
                val on = reason == k
                val r = hbox(context, 12f).apply { background = rounded(if (on) pk.tint2 else Color.WHITE, 16f, if (on) 1.5f else 1f, if (on) pk.rose else pk.line2); setPadding(dpi(12f), dpi(11f), dpi(12f), dpi(11f)) }
                val dot = FrameLayout(context).apply { background = oval(Color.TRANSPARENT, 2f, if (on) pk.rose else pc("#D9B3C5")) }
                if (on) dot.addView(View(context).apply { background = oval(pk.rose) }, LayoutParams(dpi(11f), dpi(11f), Gravity.CENTER))
                r.addView(dot, lp(dpi(22f), dpi(22f)))
                val t = vbox(context); t.addView(sdText(context, label, 16f, pk.ink)); if (sub.isNotEmpty()) t.addView(sdText(context, sub, 13.5f, pk.sub, bold = false))
                r.addView(t, lp(0, WRAP, 1f))
                r.contentDescription = label + if (on) ", selected" else ""
                reasons.addView(r.press().onTap { reason = k; paint() }, lp(MATCH, WRAP))
            }
            val ok = details.trim().length >= 10
            detailsIn.background = rounded(Color.WHITE, 16f, 1.5f, if (ok) pk.line else pc("#F8B4C2"))
            hint.text = if (ok) "Thank you — this helps our team." else "Please write at least 10 letters."
            hint.setTextColor(if (ok) pk.soft else CK.red)
            shotsRow.removeAllViews()
            for ((i, sh) in shots.withIndex()) {
                val f = FrameLayout(context).apply { background = rounded(pk.tint, 14f, 1f, pk.line); clipToOutline = true; outlineProvider = roundOutline(14f) }
                f.addView(ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setImageBitmap(sh.bmp) }, LayoutParams(-1, -1))
                f.addView(ImageView(context).apply { setImageDrawable(Icon(Lucide.X, Color.WHITE, 14f)); scaleType = ImageView.ScaleType.CENTER; background = oval(pa(153, 0, 0, 0)); contentDescription = "Remove screenshot ${i + 1}" }
                    .onTap { shots.removeAt(i); paint() }, LayoutParams(dpi(24f), dpi(24f), Gravity.END or Gravity.TOP).apply { setMargins(0, dpi(3f), dpi(3f), 0) })
                shotsRow.addView(f, lp(dpi(74f), dpi(98f)))
            }
            if (shots.size < 3) {
                val add = vbox(context, 4f, Gravity.CENTER).apply { background = DashedRect(); contentDescription = "Add screenshot" }
                add.addView(ImageView(context).apply { setImageDrawable(Icon(Lucide.Camera, pk.rose, 22f)) }, lp(dpi(22f), dpi(22f)))
                add.addView(sdText(context, "Add", 13f, pk.rose), lp(WRAP, WRAP))
                shotsRow.addView(add.press().onTap {
                    val pick = SdSheets.pickImage ?: return@onTap
                    pick { b, type -> if (b != null && type.startsWith("image/") && shots.size < 3) { shots.add(Shot(b, decodeSmall(b))); paint() } }
                }, lp(dpi(74f), dpi(98f)))
            }
            sendB.removeAllViews()
            sendB.background = if (ready()) GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(pc("#F0506C"), pc("#C0153D"))).apply { cornerRadius = Ui.dp(27f) } else rounded(pc("#F3E3EA"), 27f)
            if (busy) sendB.addView(ProgressBar(context).apply { indeterminateTintList = android.content.res.ColorStateList.valueOf(Color.WHITE) }, lp(dpi(19f), dpi(19f)))
            else sendB.addView(ImageView(context).apply { setImageDrawable(Icon(Lucide.Flag, if (ready()) Color.WHITE else pc("#B79AA8"), 18f)) }, lp(dpi(18f), dpi(18f)))
            sendB.addView(sdText(context, "Report & block", 17f, if (ready()) Color.WHITE else pc("#B79AA8")))
        }
        p.addView(sdText(context, "What did they do? ", 16f, pk.wine).apply { append(android.text.SpannableString("*").apply { setSpan(android.text.style.ForegroundColorSpan(CK.red), 0, 1, 0) }) }, lp(MATCH, WRAP, l = 4f, r = 4f, t = 14f, b = 6f))
        detailsIn.hint = "Describe their behaviour — what they said or sent"; detailsIn.setHintTextColor(pc("#A8909C")); detailsIn.setTextColor(pk.ink); detailsIn.typeface = Ui.regular
        detailsIn.setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dp(16f)); detailsIn.minLines = 3; detailsIn.gravity = Gravity.TOP; detailsIn.filters = arrayOf(InputFilter.LengthFilter(1000))
        detailsIn.setPadding(dpi(13f), dpi(11f), dpi(13f), dpi(11f)); detailsIn.contentDescription = "Details"
        detailsIn.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { val was = ready(); details = s.toString(); if (was != ready() || (details.trim().length >= 10) != (details.trim().length - 1 >= 10)) paint() }
        })
        p.addView(detailsIn, lp(MATCH, WRAP))
        p.addView(hint, lp(MATCH, WRAP, l = 4f, r = 4f, t = 3f))
        p.addView(sdText(context, "Screenshots ", 16f, pk.wine).apply { append(android.text.SpannableString("(up to 3, optional)").apply { setSpan(android.text.style.ForegroundColorSpan(pk.soft), 0, length, 0); setSpan(Compat.typefaceSpan(Ui.regular), 0, length, 0) }) }, lp(MATCH, WRAP, l = 4f, r = 4f, t = 14f, b = 6f))
        p.addView(shotsRow, lp(MATCH, WRAP))
        p.addView(sendB.press().onTap {
            if (!ready() || busy) return@onTap
            busy = true; paint()
            val o = other ?: return@onTap
            val evidence = JSONArray()
            fun finish() {
                Api.invoke("moderateUser", JSONObject().put("profile_id", SdRules.s(o, "profile_id")).put("action", "report").put("reason", reason).put("details", details.trim().take(1000))
                    .put("evidence_uris", evidence).put("match_id", matchId).put("app", chatApp)) { r ->
                    if (!r.ok) { busy = false; paint(); say(r.data.optString("error").ifEmpty { "Couldn't send the report. Try again." }, "err"); return@invoke }
                    Api.invoke("moderateUser", JSONObject().put("profile_id", SdRules.s(o, "profile_id")).put("action", "block")) { }
                    close()
                    blockRow = JSONObject(); renderComposer(); renderTray()
                    say("Report sent. Our team will review it — they're blocked for you.")
                }
            }
            fun upload(i: Int) {
                if (i >= shots.size) { finish(); return }
                Api.async({ shrink(shots[i].bytes, 1600, 85) }) { bytes ->
                    Api.uploadPrivate(bytes, "photo.jpg", "image/jpeg") { u ->
                        val uri = u.data.optString("file_uri").ifEmpty { u.data.optJSONObject("data")?.optString("file_uri").orEmpty() }.ifEmpty { u.data.optString("uri") }
                        if (!u.ok || uri.isEmpty()) { busy = false; paint(); say("Couldn't send the report. Try again.", "err"); return@uploadPrivate }
                        evidence.put(uri); upload(i + 1)
                    }
                }
            }
            upload(0)
        }, lp(MATCH, dpi(54f), t = 16f))
        paint()
        p.contentDescription = "Report"
        close = layer.sheet(p, z = 82f, locked = { busy }, maxVh = 0.88f)
    }
    private fun decodeSmall(b: ByteArray): Bitmap? = try {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeByteArray(b, 0, b.size, o)
        var s = 1; while (max(o.outWidth, o.outHeight) / (s * 2) >= 300) s *= 2
        BitmapFactory.decodeByteArray(b, 0, b.size, BitmapFactory.Options().apply { inSampleSize = s })
    } catch (e: Exception) { null }
    private fun shrink(b: ByteArray, maxSide: Int, q: Int): ByteArray = try {
        val bm = BitmapFactory.decodeByteArray(b, 0, b.size)
        val sc = min(1f, maxSide.toFloat() / max(bm.width, bm.height))
        val out = if (sc < 1f) bm.scale((bm.width * sc).toInt(), (bm.height * sc).toInt(), true) else bm
        java.io.ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.JPEG, q, it) }.toByteArray()
    } catch (e: Exception) { b }

    private fun giftSheet(g: Gif) {
        val p = sheetPanel()
        var close: () -> Unit = {}
        val c = vbox(context, 10f, Gravity.CENTER_HORIZONTAL).apply { setPadding(0, dpi(4f), 0, dpi(6f)) }
        c.addView(gifView(g, big = true, showPrice = false, onPink = false), lp(WRAP, WRAP))
        c.addView(sdText(context, android.text.SpannableStringBuilder("Send ").append(android.text.SpannableString(g.label).apply { setSpan(android.text.style.ForegroundColorSpan(pk.deep), 0, length, 0); setSpan(Compat.typefaceSpan(Ui.bold), 0, length, 0) }).append(" to ${firstName.ifEmpty { "them" }}"), 16.5f, pk.sub, bold = false).apply { gravity = Gravity.CENTER })
        c.addView(sdText(context, android.text.SpannableStringBuilder("Your balance: ").append(android.text.SpannableString("${balance ?: "–"}").apply { setSpan(android.text.style.ForegroundColorSpan(pk.deep), 0, length, 0); setSpan(Compat.typefaceSpan(Ui.bold), 0, length, 0) }), 15f, pk.sub, bold = false).icon(Icon(Lucide.CoinsIcon, pk.hot, 16f), 6f), lp(WRAP, WRAP))
        p.addView(c, lp(MATCH, WRAP))
        val bal = balance
        if (bal != null && bal < g.price) {
            p.addView(sdText(context, "Not enough coins · Top up", 18f, Color.WHITE).apply { gravity = Gravity.CENTER; background = ckBtn(28f) }.press().onTap { close(); go("/wallet?app=$chatApp", null) }, lp(MATCH, dpi(56f), t = 10f))
        } else {
            val label = sdText(context, android.text.SpannableStringBuilder("Send for ").append(coinSpan(18f, Color.WHITE)).append("${g.price} coin${if (g.price == 1) "" else "s"}"), 18f, Color.WHITE)
            val b = FrameLayout(context).apply {
                background = if (g.vip) GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(pc("#F2B84B"), pc("#FF6FAF"), pc("#E3086C"))).apply { cornerRadius = Ui.dp(28f) } else ckBtn(28f)
                elevation = Ui.dp(6f); outlineSpotShadowColorCompat(pa(217, 200, 9, 98))
                addView(label, LayoutParams(-2, -2, Gravity.CENTER))
            }
            p.addView(b.press().onTap {
                val bl = balance
                if (bl != null && bl < g.price) return@onTap
                close(); gifOpen = false; renderTray()
                sendGifNow(g)
            }, lp(MATCH, dpi(56f), t = 10f))
        }
        p.addView(sdText(context, "Cancel", 16f, pk.sub).apply { gravity = Gravity.CENTER }.onTap { close() }, lp(MATCH, dpi(46f), t = 8f))
        p.contentDescription = "Send ${g.label}"
        close = layer.sheet(p, z = 81f, maxVh = 0.88f)
    }

    private fun viewPhoto(b: Bitmap) {
        val f = FrameLayout(context).apply { setBackgroundColor(pa(242, 0, 0, 0)) }
        // a chat photo opened big can't be screenshotted or recorded (SecureScreen, 15 Dec 2026)
        f.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { SecureScreen.set(v, true) }
            override fun onViewDetachedFromWindow(v: View) { SecureScreen.set(v, false) }
        })
        f.addView(ImageView(context).apply { scaleType = ImageView.ScaleType.FIT_CENTER; setImageBitmap(b); contentDescription = "Photo" }, LayoutParams(-1, -1))
        var close: () -> Unit = {}
        f.addView(ImageView(context).apply { setImageDrawable(Icon(Lucide.X, Color.WHITE, 22f)); scaleType = ImageView.ScaleType.CENTER; background = oval(pa(36, 255, 255, 255)); contentDescription = "Close photo" }
            .onTap { close() }, LayoutParams(dpi(44f), dpi(44f), Gravity.END or Gravity.TOP).apply { setMargins(0, dpi(12f), dpi(14f), 0) })
        f.setOnClickListener { close() }
        close = layer.fade(f, z = 90f)
    }


    // ═════════════ toast ═════════════
    private var toastView: View? = null
    private val hideToast = Runnable { toastView?.let { v -> v.animate().alpha(0f).setDuration(200).withEndAction { (v.parent as? ViewGroup)?.removeView(v) }.start() }; toastView = null }
    private fun say(msg: String, kind: String = "ok", ms: Long = 3600) {
        toastView?.let { (it.parent as? ViewGroup)?.removeView(it) }
        val t = hbox(context, 10f).apply { background = rounded(Color.WHITE, 18f, 1f, if (kind == "err") pc("#F8B4C2") else pk.line); setPadding(dpi(14f), dpi(12f), dpi(14f), dpi(12f)); elevation = Ui.dp(12f) }
        val ic = when (kind) { "premium", "verify" -> Icon(Lucide.Lock, pk.rose, 18f); "err" -> Icon(Lucide.AlertTriangle, CK.red, 18f); "sent" -> Icon(Lucide.Send, VIOLET, 18f); else -> Icon(Lucide.ShieldCheck, pc("#17803A"), 18f) }
        t.addView(ImageView(context).apply { setImageDrawable(ic) }, lp(dpi(18f), dpi(18f)))
        t.addView(sdText(context, msg, 15f, pk.ink, bold = false).lineHeight(1.1f), lp(0, WRAP, 1f))
        if (kind == "premium") t.addView(sdText(context, "Unlock", 14f, Color.WHITE).apply { gravity = Gravity.CENTER; background = rounded(if (sdLook) Rs.M else CK.PILL_END, 16f); setPadding(dpi(12f), dpi(7f), dpi(12f), dpi(7f)) }.onTap { main.removeCallbacks(hideToast); hideToast.run(); go("/wallet?app=secret", null) })
        if (kind == "verify") t.addView(sdText(context, "Verify Now", 14f, Color.WHITE).apply { gravity = Gravity.CENTER; background = rounded(if (sdLook) Rs.M else CK.PILL_END, 16f); setPadding(dpi(12f), dpi(7f), dpi(12f), dpi(7f)) }.onTap { main.removeCallbacks(hideToast); hideToast.run(); go("/profile?open=creator", null) })
        val wrap = FrameLayout(context).apply { elevation = Ui.dp(60f) + 96f }
        wrap.addView(t, LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL))
        host.addView(wrap, LayoutParams(-1, -2, Gravity.BOTTOM).apply { setMargins(dpi(16f), 0, dpi(16f), dpi(92f)) })
        wrap.alpha = 0f; wrap.animate().alpha(1f).setDuration(200).start()
        toastView = wrap
        main.removeCallbacks(hideToast); main.postDelayed(hideToast, ms)
    }

    private fun roundOutline(r: Float) = object : android.view.ViewOutlineProvider() { override fun getOutline(v: View, o: android.graphics.Outline) { o.setRoundRect(0, 0, v.width, v.height, Ui.dp(r)) } }

    // ═════════════ helpers (same as the web) ═════════════
    companion object {
        /**
         * the chat safety rules built once per app run, on a background thread: a few seconds after the app starts
         * (MainActivity) and, at the latest, when the first chat opens — never on the first "Send"
         */
        @Volatile private var safetyBuilt = false
        fun safetyWarm() {
            if (safetyBuilt) return
            safetyBuilt = true
            Thread({ try { ChatSafety.warm() } catch (e: Throwable) { } }, "tf-safety").start()
        }
        /** Home → this chat: one line to say when it opens (match id → the words) */
        @Volatile var noteOnOpen: Pair<String, String>? = null
        /** the row of quick emojis (Reconnect's chat) */
        val EMOJIS = listOf("😊", "😂", "❤️", "😍", "🙂", "🥰", "😉", "👍", "🙏", "😎", "🤗", "🔥", "👏", "✨", "🎉", "👋", "😇", "🤔", "😋", "😢")
        /** Reconnect's chat (the owner's picture, 30 Nov; theme 36, 1 Dec 2026: the panel is the 36 ice blue): its buttons'
         *  purple, the small words on the panel (the 36 blue-grey), the times under the bubbles, the light words on my purple bubble */
        val VIOLET = Ui.c("#6C4BFF")
        val LAV = T36.MUT
        val TIME_LAV = Color.argb(217, 0x55, 0x65, 0x8A)
        val ON_MINE = Color.argb(225, 255, 255, 255)
        val ON_MINE_SOFT = Ui.c("#E4DEFF")
        /** the notch's video call button (owner, 30 Nov: black) and both buttons' corners (rounded squares) */
        val VIDEO_BLACK = Ui.c("#111111")
        const val CALL_RADIUS = 14f
        /** a round "!" (lucide circle-alert): a message that did not go */
        const val ALERT = "M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0z M12 8v4 M12 16h.01"
        /** the send button's solid paper plane (lucide send-horizontal, its outline only) */
        const val SEND_SOLID = "M3.714 3.048a.498.498 0 0 0-.683.627l2.843 7.627a2 2 0 0 1 0 1.396l-2.842 7.627a.498.498 0 0 0 .682.627l18-8.5a.5.5 0 0 0 0-.904z"
        fun kindOf(m: JSONObject): String {
            val k = (listOf("kind", "type", "message_type").map { m.optString(it) }.firstOrNull { it.isNotEmpty() } ?: "").lowercase()
            // (plain look-ups: three patterns were compiled again for every message, owner 8 Dec 2026 — a chat took long to open)
            if (k.contains("voice") || k.contains("audio")) return "voice"
            if (k.contains("photo") || k.contains("image")) return "photo"
            if (k.contains("gif") || k.contains("sticker")) return "gif"
            if (k.isEmpty() && m.optString("media_uri").isNotEmpty() && m.optString("text").isEmpty()) return "photo"
            return "text"
        }
        // (owner, 8 Dec 2026: a chat took long to open — every message made two new calendars and a new date writer for
        // its day, and another for its time. They are made once now (one set per thread) and only reused; the words
        // are the same as before.)
        private class DateKit {
            val time = java.text.SimpleDateFormat("h:mm a", Locale.US)
            val dm = java.text.SimpleDateFormat("d MMM", Locale.US)
            val dmy = java.text.SimpleDateFormat("d MMM yyyy", Locale.US)
            val cal: Calendar = Calendar.getInstance()
            var tz: java.util.TimeZone = java.util.TimeZone.getDefault()
        }
        private val dateKit = object : ThreadLocal<DateKit>() { override fun initialValue() = DateKit() }
        /** the kit, set to the phone's time zone of now (it may have changed while the app ran) */
        private fun kit(): DateKit {
            val k = dateKit.get()!!
            val z = java.util.TimeZone.getDefault()
            if (k.tz.id != z.id) { k.tz = z; k.time.timeZone = z; k.dm.timeZone = z; k.dmy.timeZone = z; k.cal.timeZone = z }
            return k
        }
        /** the day number of [ms] in the phone's time zone (days since 1970) */
        private fun dayNo(ms: Long, z: java.util.TimeZone): Long = Math.floorDiv(ms + z.getOffset(ms), 86_400_000L)
        fun timeOf(ms: Long): String = if (ms == 0L) "" else kit().time.format(java.util.Date(ms)).uppercase()
        fun dayOf(ms: Long): String {
            if (ms == 0L) return ""
            val k = kit()
            val now = System.currentTimeMillis()
            val d = dayNo(ms, k.tz); val today = dayNo(now, k.tz)
            if (d == today) return "Today"
            if (d == today - 1) return "Yesterday"
            k.cal.timeInMillis = now; val yNow = k.cal.get(Calendar.YEAR)
            k.cal.timeInMillis = ms
            return (if (k.cal.get(Calendar.YEAR) == yNow) k.dm else k.dmy).format(java.util.Date(ms))
        }
        /** the web's photoListOf: images + photos (not the ones still waiting for review) */
        fun photoListOf(d: JSONObject?): List<String> {
            val out = ArrayList<String>()
            for (key in listOf("images", "photos")) {
                val a = d?.optJSONArray(key) ?: continue
                for (i in 0 until a.length()) {
                    val x = a.opt(i)
                    val u = when (x) {
                        is String -> x
                        is JSONObject -> if (Regex("pending|review|submitted", RegexOption.IGNORE_CASE).containsMatchIn(x.optString("status"))) "" else listOf("url", "file_url", "uri", "file_uri", "path").map { x.optString(it) }.firstOrNull { it.isNotEmpty() }.orEmpty()
                        else -> ""
                    }
                    if (u.isNotEmpty()) out.add(u)
                }
            }
            return out
        }
        fun mmss(s: Double): String { val n = max(0, Math.round(s).toInt()); return "${n / 60}:${(n % 60).toString().padStart(2, '0')}" }
        /** online dot: the server's presence fields when it sends them; if none, "Online now" (as before) */
        fun onlineOf(o: JSONObject?): Boolean {
            if (o == null) return false
            if (o.opt("online") == true || o.opt("is_online") == true) return true
            if (o.opt("online") == false || o.opt("is_online") == false) return false
            val t = SdRules.ms(SdRules.s(o, "last_active", "last_seen", "last_active_at"))
            if (t > 0) return System.currentTimeMillis() - t < 5 * 60 * 1000
            return true
        }
        /** "Last seen 5m ago" · "Last seen 3h ago" · "Last seen 2d ago" · "Last seen 7 Nov" */
        fun lastSeenOf(o: JSONObject?): String {
            val t = SdRules.ms(SdRules.s(o, "last_active", "last_seen", "last_active_at"))
            if (t == 0L) return "Offline"
            val m = floor((System.currentTimeMillis() - t) / 60000.0).toLong()
            if (m < 1) return "Last seen just now"
            if (m < 60) return "Last seen ${m}m ago"
            val h = m / 60
            if (h < 24) return "Last seen ${h}h ago"
            val d = h / 24
            return if (d < 7) "Last seen ${d}d ago" else "Last seen ${IsoTime.format("d MMM", Locale.US, t)}"
        }
        val REPORT_REASONS = listOf(
            Triple("spam", "Spam or scam", "Ads, money requests, fake offers"),
            Triple("harassment", "Harassment or abuse", "Rude, threatening or abusive messages"),
            Triple("inappropriate_photos", "Inappropriate photos", "Nude, sexual or offensive pictures"),
            Triple("fake_profile", "Fake profile", "Pretending to be someone else"),
            Triple("contact_sharing", "Sharing numbers or links", "Trying to move the chat outside the app"),
            Triple("underage", "Looks under 18", ""),
            Triple("other", "Something else", ""),
        )
    }
}

/** the chat room's own colours (src/pages/ChatRoom.jsx K) */
object CK {
    val red = Ui.c("#C0153D")
    val PILL_END = Rs.c("#D80F6E")
    /** K.btn: linear-gradient(180deg,#FF4CA6 0%,#EC157C 55%,#CF0760 100%) */
    fun btn(radiusDp: Float, ring: Int? = null) = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Rs.c("#FF4CA6"), Rs.c("#EC157C"), Rs.c("#CF0760"))).apply { cornerRadius = Ui.dp(radiusDp); if (ring != null) setStroke(Ui.dpi(2f), ring) }
    fun btnOval() = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Rs.c("#FF4CA6"), Rs.c("#EC157C"), Rs.c("#CF0760"))).apply { shape = GradientDrawable.OVAL }
    /** K.pill: linear-gradient(180deg,#F23D93 0%,#D80F6E 100%) */
    fun pill(radiusDp: Float) = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Rs.c("#F23D93"), Rs.c("#D80F6E"))).apply { cornerRadius = Ui.dp(radiusDp) }
}

/** a CSS linear-gradient at any angle, with corner radii and an optional outer hairline (box-shadow 0 0 0 Npx) */
class CssGradient(private val angle: Float, private val colors: IntArray, private val stops: FloatArray?, private val radii: FloatArray, private val ringPx: Float = 0f, private val ringColor: Int = 0) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path(); private val outer = Path()
    override fun onBoundsChange(b: android.graphics.Rect) {
        val rect = RectF(b); val inner = RectF(b).apply { inset(ringPx, ringPx) }
        val a = Math.toRadians(angle.toDouble()); val dx = sin(a).toFloat(); val dy = -kotlin.math.cos(a).toFloat()
        val half = (abs(inner.width() * dx) + abs(inner.height() * dy)) / 2
        val cx = inner.centerX(); val cy = inner.centerY()
        p.shader = LinearGradient(cx - dx * half, cy - dy * half, cx + dx * half, cy + dy * half, colors, stops, Shader.TileMode.CLAMP)
        path.reset(); path.addRoundRect(inner, radii.map { max(0f, it - ringPx) }.toFloatArray(), Path.Direction.CW)
        outer.reset(); outer.addRoundRect(rect, radii, Path.Direction.CW)
        r.color = ringColor
    }
    override fun draw(c: Canvas) { if (ringPx > 0) c.drawPath(outer, r); c.drawPath(path, p) }
    override fun getOutline(o: android.graphics.Outline) { @Suppress("DEPRECATION") o.setConvexPath(outer) }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}

/** the dashed pink "Add" box */
class DashedRect : Drawable() {
    private val f = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = K.tint2 }
    private val s = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = K.line; strokeWidth = Ui.dp(1.5f); pathEffect = android.graphics.DashPathEffect(floatArrayOf(Ui.dp(5f), Ui.dp(4f)), 0f) }
    override fun draw(c: Canvas) { val b = RectF(bounds); val r = Ui.dp(14f); c.drawRoundRect(b, r, r, f); b.inset(Ui.dp(.75f), Ui.dp(.75f)); c.drawRoundRect(b, r, r, s) }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}

// ───────── GIF gifts (animated). price = coins the sender pays; the receiver earns half ─────────
class Gif(val id: String, val e: String, val label: String, val cls: String, val price: Int, val g: String, val vip: Boolean = false, val many: Boolean = false)
val GIF_GROUPS = listOf("sweet" to "Sweet", "love" to "Care", "choco" to "Chocolates", "night" to "Good night", "toys" to "Toys", "premium" to "Premium")
val GIFS = listOf(
    Gif("hi", "👋", "Hi!", "wave", 1, "sweet"), Gif("tea", "🍵", "Chai?", "float", 1, "sweet"), Gif("coffee", "☕", "Coffee?", "float", 1, "sweet"),
    Gif("blush", "🥰", "Aww", "float", 1, "sweet"), Gif("lol", "😂", "Haha", "shake", 1, "sweet"),
    Gif("rose", "🌻", "For you", "sway", 2, "love"), Gif("hug", "🤗", "Hug", "pop", 2, "love"), Gif("missyou", "🥺", "Miss you", "float", 2, "love"),
    Gif("heart", "❤️", "Love it", "beat", 2, "love"), Gif("kiss", "💋", "Kiss", "pop", 2, ""),
    Gif("choco", "🍫", "Chocolate", "pop", 2, "choco"), Gif("candy", "🍬", "Candy", "shake", 2, "choco"), Gif("cupcake", "🧁", "Cupcake", "float", 2, "choco"), Gif("donut", "🍩", "Donut", "pop", 2, "choco"),
    Gif("night", "🌙", "Good night", "tw", 1, "night"), Gif("dreams", "💤", "Sweet dreams", "float", 1, "night"), Gif("morning", "🌅", "Good morning", "glow", 1, "night"),
    Gif("teddy", "🧸", "Teddy", "pop", 5, "toys"), Gif("balloons", "🎈", "Balloons", "float", 5, "toys"), Gif("unicorn", "🦄", "Unicorn", "float", 5, "toys"),
    Gif("bouquet", "💐", "Bouquet", "sway", 10, "premium", vip = true), Gif("cake", "🎂", "Cake", "pop", 10, "premium", vip = true), Gif("champagne", "🍾", "Champagne", "shake", 10, "premium", vip = true),
    Gif("crown", "👑", "Queen", "float", 15, "premium", vip = true), Gif("roses100", "🌹", "100 Roses", "beat", 15, "", vip = true, many = true),
    Gif("ring", "💍", "Ring", "glow", 15, "", vip = true), Gif("diamond", "💎", "Diamond", "glow", 15, "premium", vip = true), Gif("car", "🏎️", "Dream car", "shake", 15, "premium", vip = true),
)
fun gifOf(id: String): Gif? = GIFS.firstOrNull { it.id == id }

/** the GIFs' little animations (the web's cr-wave, cr-float … keyframes) */
object Emoji {
    fun animate(v: View, cls: String, delayMs: Long = 0) {
        if (Lite.reducedMotion) return
        val a: Animator = when (cls) {
            "wave" -> { v.pivotX = 0f; v.post { v.pivotX = v.width * 0.7f; v.pivotY = v.height * 0.8f }
                kf(v, View.ROTATION, 1600, 0f to 0f, .2f to 18f, .4f to -10f, .6f to 14f, .8f to -4f, 1f to 0f) }
            "float" -> kf(v, View.TRANSLATION_Y, 2200, 0f to 0f, .5f to -Ui.dp(7f), 1f to 0f)
            "shake" -> kf(v, View.ROTATION, 700, 0f to 0f, .25f to -9f, .75f to 9f, 1f to 0f)
            "sway" -> { v.post { v.pivotX = v.width * 0.5f; v.pivotY = v.height * 0.9f }; kf(v, View.ROTATION, 2400, 0f to -8f, .5f to 8f, 1f to -8f) }
            "pop" -> ObjectAnimator.ofPropertyValuesHolder(v, pvh(View.SCALE_X, 0f to 1f, .5f to 1.15f, 1f to 1f), pvh(View.SCALE_Y, 0f to 1f, .5f to 1.15f, 1f to 1f), pvh(View.ROTATION, 0f to 0f, .5f to -6f, 1f to 0f)).setDuration(1400)
            "beat" -> ObjectAnimator.ofPropertyValuesHolder(v, pvh(View.SCALE_X, 0f to 1f, .15f to 1.18f, .3f to .96f, .45f to 1.12f, 1f to 1f), pvh(View.SCALE_Y, 0f to 1f, .15f to 1.18f, .3f to .96f, .45f to 1.12f, 1f to 1f)).setDuration(1300)
            "tw" -> ObjectAnimator.ofPropertyValuesHolder(v, pvh(View.ALPHA, 0f to .35f, .5f to 1f, 1f to .35f), pvh(View.SCALE_X, 0f to .8f, .5f to 1.1f, 1f to .8f), pvh(View.SCALE_Y, 0f to .8f, .5f to 1.1f, 1f to .8f)).setDuration(1800)
            "glow" -> ObjectAnimator.ofPropertyValuesHolder(v, pvh(View.ALPHA, 0f to .55f, .5f to 1f, 1f to .55f), pvh(View.SCALE_X, 0f to .92f, .5f to 1.06f, 1f to .92f), pvh(View.SCALE_Y, 0f to .92f, .5f to 1.06f, 1f to .92f)).setDuration(2400)
            else -> return
        }
        (a as? ValueAnimator)?.repeatCount = ValueAnimator.INFINITE
        a.interpolator = android.view.animation.AccelerateDecelerateInterpolator()
        a.startDelay = delayMs
        v.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(x: View) { if (!a.isStarted) a.start() }
            override fun onViewDetachedFromWindow(x: View) { a.cancel() }
        })
        if (v.isAttachedToWindow) a.start()
    }
    /** typing dots: up 4px and brighter at 40 %, one after another */
    fun typingDot(v: View, i: Int) {
        val a = ObjectAnimator.ofPropertyValuesHolder(v, pvh(View.TRANSLATION_Y, 0f to 0f, .4f to -Ui.dp(4f), .8f to 0f, 1f to 0f), pvh(View.ALPHA, 0f to .5f, .4f to 1f, .8f to .5f, 1f to .5f)).setDuration(1200)
        a.repeatCount = ValueAnimator.INFINITE; a.startDelay = i * 150L
        v.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(x: View) { if (!a.isStarted) a.start() }
            override fun onViewDetachedFromWindow(x: View) { a.cancel() }
        })
    }
    private fun pvh(p: android.util.Property<View, Float>, vararg k: Pair<Float, Float>) = PropertyValuesHolder.ofKeyframe(p, *k.map { Keyframe.ofFloat(it.first, it.second) }.toTypedArray())
    private fun kf(v: View, p: android.util.Property<View, Float>, ms: Long, vararg k: Pair<Float, Float>) = ObjectAnimator.ofPropertyValuesHolder(v, pvh(p, *k)).setDuration(ms)
}

/** gift effect: the gift floats up over the chat like sparkles; "Priya sent you a Bouquet 💐" shows for a few seconds */
@SuppressLint("ViewConstructor")
class GiftFxView(ctx: Context, g: Gif, who: String) : FrameLayout(ctx) {
    private class Item(val ch: String, val left: Float, val size: Float, val dur: Float, val delay: Float, val sx: Float)
    private val items: List<Item>
    private val bitmaps = HashMap<String, Bitmap>()
    private val t0 = System.currentTimeMillis()
    private val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    init {
        setWillNotDraw(false)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        val fxE = FX[g.id]?.first ?: listOf(g.e)
        val n = if (Lite.reducedMotion) 0 else FX[g.id]?.second ?: if (g.g == "toys") 8 else 6
        fun rnd(i: Int, k: Int): Float { val x = sin((i + 1) * 12.9898 + k * 78.233) * 43758.5453; return (x - floor(x)).toFloat() }
        items = List(n) { i ->
            val dur = 7 + rnd(i, 1) * 5
            Item(fxE[i % fxE.size], 3 + rnd(i, 2) * 88, 26 + rnd(i, 3) * 16, dur, -(dur * (i.toFloat() / n)) - rnd(i, 4), Math.round(10 + rnd(i, 5) * 34).toFloat().let { if (i % 2 == 1) -it else it })
        }
        val tag = sdText(ctx, "${if (who == "You") "You sent" else "$who sent you"} ${GIFT_NAME[g.id] ?: g.label} ${g.e}", 14.5f, K.wine).oneLine().apply {
            background = rounded(Color.argb(235, 255, 255, 255), 999f, 1f, Rs.c("#F6CFE1")); setPadding(dpi(14f), dpi(6f), dpi(14f), dpi(6f)); elevation = Ui.dp(4f)
            maxWidth = (ctx.resources.displayMetrics.widthPixels * 0.86f).toInt()
        }
        addView(tag, LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL).apply { topMargin = dpi(82f) })
        // shows for 7 s: in, stays, out
        tag.alpha = 0f; tag.translationY = -Ui.dp(6f)
        tag.animate().alpha(1f).translationY(0f).setDuration(350).start()
        tag.postDelayed({ tag.animate().alpha(0f).translationY(-Ui.dp(4f)).setDuration(840).start() }, 6160)
    }
    // each emoji drawn once at 42dp (the biggest size used), with room for its soft shadow (drop-shadow 0 4px 8px)
    private val glyph = Ui.dp(42f)
    private val side = Ui.dpi(42f + 28f)
    private fun bmp(ch: String): Bitmap = bitmaps.getOrPut(ch) {
        val b = createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = glyph; textAlign = Paint.Align.CENTER; setShadowLayer(Ui.dp(6f), 0f, Ui.dp(4f), Rs.argb(64, 150, 0, 60)) }
        val fm = tp.fontMetrics
        c.drawText(ch, side / 2f, side / 2f - (fm.ascent + fm.descent) / 2, tp)
        b
    }
    private val drawBounds = android.graphics.RectF()
    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val now = (System.currentTimeMillis() - t0) / 1000f
        val vh = height.toFloat()
        for (it in items) {
            val t = ((now - it.delay) % it.dur + it.dur) % it.dur / it.dur
            // keyframes: 0 % (0, 0, -10°, .85, 0) · 8 % op 1 · 50 % (sx, -56vh, 8°, 1) · 90 % op .95 · 100 % (-sx, -112vh, -6°, .9, 0)
            val x: Float; val y: Float; val rot: Float; val sc: Float
            if (t < 0.5f) { val k = t / 0.5f; x = it.sx * k; y = -0.56f * vh * k; rot = -10 + 18 * k; sc = 0.85f + 0.15f * k }
            else { val k = (t - 0.5f) / 0.5f; x = it.sx + (-2 * it.sx) * k; y = -0.56f * vh - 0.56f * vh * k; rot = 8 - 14 * k; sc = 1f - 0.1f * k }
            // opacity keyframes: 0 % → 0 · 8 % → 1 · 90 % → .95 · 100 % → 0
            val op = when { t < 0.08f -> t / 0.08f; t < 0.9f -> 1f - 0.05f * (t - 0.08f) / 0.82f; else -> 0.95f * (1 - (t - 0.9f) / 0.1f) }
            val k = Ui.dp(it.size) / glyph * sc                       // font-size of this one, as a share of the drawn emoji
            val half = side * k / 2
            val cx = width * it.left / 100f + Ui.dp(it.size) / 2 + Ui.dp(x)
            val cy = vh + Ui.dp(64f) - Ui.dp(it.size) / 2 + y
            c.withSave { c.rotate(rot, cx, cy)
            p.alpha = (op.coerceIn(0f, 1f) * 255).toInt()
            c.drawBitmap(bmp(it.ch), null, drawBounds.also { bounds -> bounds.set(cx - half, cy - half, cx + half, cy + half) }, p)
            }
        }
        if (items.isNotEmpty() && isShown) postInvalidateOnAnimation()
    }
    companion object {
        private val FX = mapOf(
            "bouquet" to (listOf("🌸", "🌹", "🌷", "🌺", "🌼") to 10), "roses100" to (listOf("🌹") to 18), "ring" to (listOf("💍", "✨", "💖") to 10),
            "crown" to (listOf("👑", "✨", "💖") to 10), "diamond" to (listOf("💎", "✨") to 10), "car" to (listOf("🏎️", "✨", "💖") to 8),
            "cake" to (listOf("🎂", "🎉", "✨") to 10), "champagne" to (listOf("🍾", "🥂", "🎉") to 10), "balloons" to (listOf("🎈") to 10), "heart" to (listOf("❤️", "💖") to 8),
        )
        private val GIFT_NAME = mapOf(
            "hi" to "a Hi", "tea" to "Chai", "coffee" to "Coffee", "blush" to "an Aww", "lol" to "a Haha", "rose" to "a Flower", "hug" to "a Hug", "missyou" to "Miss you",
            "heart" to "Love", "kiss" to "a Kiss", "choco" to "a Chocolate", "candy" to "a Candy", "cupcake" to "a Cupcake", "donut" to "a Donut",
            "night" to "Good night", "dreams" to "Sweet dreams", "morning" to "Good morning", "teddy" to "a Teddy", "balloons" to "Balloons", "unicorn" to "a Unicorn",
            "bouquet" to "a Bouquet", "cake" to "a Cake", "champagne" to "Champagne", "crown" to "a Queen crown", "roses100" to "100 Roses", "ring" to "a Ring",
            "diamond" to "a Diamond", "car" to "a Dream car",
        )
    }
}

/** one voice note plays at a time */
object Voice {
    private var player: MediaPlayer? = null
    private var uri = ""
    private var cb: ((Boolean, Double, Double) -> Unit)? = null
    private val main = Handler(Looper.getMainLooper())
    private val tick = object : Runnable { override fun run() { val p = player ?: return; if (p.isPlaying) { cb?.invoke(true, p.currentPosition / 1000.0, p.duration / 1000.0); main.postDelayed(this, 200) } } }
    fun toggle(u: String, onState: (Boolean, Double, Double) -> Unit) {
        val p = player
        if (p != null && uri == u) {
            if (p.isPlaying) { p.pause(); onState(false, p.currentPosition / 1000.0, p.duration / 1000.0) } else { p.start(); main.post(tick) }
            return
        }
        stop()
        uri = u; cb = onState
        Photos.url(u) { url ->
            if (url.isEmpty() || uri != u) return@url
            try {
                val mp = MediaPlayer()
                mp.setDataSource(url)
                mp.setOnPreparedListener { it.start(); main.post(tick) }
                mp.setOnCompletionListener { cb?.invoke(false, 0.0, it.duration / 1000.0) }
                mp.prepareAsync()
                player = mp
            } catch (e: Exception) { onState(false, 0.0, 0.0) }
        }
    }
    fun stop() {
        main.removeCallbacks(tick)
        player?.let { p -> try { if (p.isPlaying) p.stop() } catch (e: Exception) { }; p.release(); cb?.invoke(false, 0.0, 0.0) }
        player = null; uri = ""
    }
}

/**
 * Chats keep 3 days (owner, 8 Dec 2026: "3 दिन तक सेव रहेगी चैट, उसके बाद ऑटो डिलीट — सर्वर से भी"): the server deletes
 * every message 72 hours after it was sent (its timed jobs, every 5 minutes); the phone never shows one older than that,
 * also not from what it kept (ChatCache, Reconnect's saved list).
 */
object ChatKeep {
    const val HOURS = 72L
    /** a time [at] still inside the 3 days (no time known: shown) */
    fun fresh(at: String?): Boolean { val t = Tf.ms(at); return t <= 0L || System.currentTimeMillis() - t < HOURS * 3_600_000L }
    /** a message still inside its 3 days (one still being sent from this phone: always) */
    fun fresh(m: JSONObject): Boolean = m.has("_local") || fresh(m.optString("created_date"))
}

/**
 * What was last seen of each chat (owner, 20 Nov: "a chat should open the moment it is tapped, with everything on
 * it"): the chat list's answer and each chat's last 100 messages, for this sign-in only. A chat opens from here
 * at once, and the server's answer replaces it a moment later.
 */
object ChatCache {
    private var token = ""
    private var meId = ""
    private val chats = HashMap<String, JSONObject>()
    private val msgs = HashMap<String, List<JSONObject>>()
    private fun check() { if (token != Api.token) { token = Api.token; meId = ""; chats.clear(); msgs.clear() } }
    fun me(): String { check(); return meId }
    fun setMe(id: String) { check(); meId = id }
    fun chat(id: String): JSONObject? { check(); return chats[id] }
    fun putChat(c: JSONObject) {
        check()
        val id = c.optString("match_id").ifEmpty { c.optString("id") }
        if (id.isNotEmpty() && c.optJSONObject("other") != null) chats[id] = c
    }
    fun putChats(a: JSONArray?) { for (i in 0 until (a?.length() ?: 0)) a!!.optJSONObject(i)?.let { putChat(it) } }
    fun messages(id: String): List<JSONObject>? { check(); return msgs[id]?.map { JSONObject(it.toString()) } }
    fun putMessages(id: String, list: List<JSONObject>) {
        check()
        if (id.isEmpty()) return
        msgs[id] = list.takeLast(100).map { JSONObject(it.toString()) }
        // (a phone that keeps many chats open in a day: the oldest are let go)
        if (msgs.size > 40) msgs.keys.firstOrNull { it != id }?.let { msgs.remove(it) }
    }
}
