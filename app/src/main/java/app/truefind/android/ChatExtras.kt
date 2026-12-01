package app.truefind.android

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.min

/**
 * The chat's Instagram-like pieces (owner, 1 Dec):
 *  - a message of only emojis (up to [BIG_MAX]) shows big, without a bubble; more than that is a normal bubble
 *  - long press any message: a row of emojis to react with ([REACTIONS])
 *  - swipe a message to the right or the left: reply to it; two quick taps on it: ❤️ ([SwipeRow])
 */
object ChatExtras {
    /** the emojis of the long-press row, Instagram's six */
    val REACTIONS = listOf("❤️", "😂", "😮", "😢", "😡", "👍")
    /** up to this many emojis (and nothing else) show big without a bubble (owner: "पाँच तक") */
    const val BIG_MAX = 5
    /** lucide "reply" (the arrow that shows while a message is swiped) */
    const val REPLY_ICON = "M9 17 L4 12 L9 7 M20 18v-2a4 4 0 0 0-4-4H4"

    /**
     * How many emojis [s] is made of — 0 when it has anything else (a letter, a digit, a sign). Spaces don't count.
     * One emoji = one picture the phone draws: ❤️, 👍🏽, 👨‍👩‍👧 (joined), 🇮🇳 (a flag: two letters) and 1️⃣ are each one.
     */
    fun emojiCount(s: String?): Int {
        val t = s?.trim().orEmpty()
        if (t.isEmpty() || t.length > 120) return 0
        var n = 0
        var i = 0
        var joinNext = false   // after a zero-width joiner the next picture is part of the same emoji
        var flagOpen = false   // a flag's first letter, waiting for its second
        var keycap = false     // a digit / # / * waiting for its keycap mark (1️⃣)
        while (i < t.length) {
            val cp = t.codePointAt(i)
            i += Character.charCount(cp)
            when {
                Character.isWhitespace(cp) -> { if (keycap) return 0; joinNext = false; flagOpen = false }
                cp == 0x200D -> { if (n == 0) return 0; joinNext = true }
                // the emoji-style mark, skin tones, a flag's tags: part of the emoji before them
                cp == 0xFE0F || cp == 0xFE0E || cp in 0x1F3FB..0x1F3FF || cp in 0xE0020..0xE007F -> if (n == 0 && !keycap) return 0
                cp == 0x20E3 -> { if (!keycap) return 0; keycap = false; n++ }
                cp in 0x1F1E6..0x1F1FF -> { joinNext = false; if (flagOpen) flagOpen = false else { flagOpen = true; n++ } }
                cp in 0x30..0x39 || cp == 0x23 || cp == 0x2A -> { if (keycap) return 0; keycap = true }
                isPicture(cp) -> { if (keycap) return 0; if (joinNext) joinNext = false else n++; flagOpen = false }
                else -> return 0
            }
        }
        return if (keycap) 0 else n
    }

    private fun isPicture(cp: Int): Boolean =
        cp in 0x1F000..0x1FAFF ||   // faces, hands, hearts, animals, food, flags (regional letters) …
        cp in 0x2600..0x27BF ||     // ☀ ☕ ❤ ✨ ✅ ✌ …
        cp in 0x2300..0x23FF ||     // ⌚ ⏰ ⏳ …
        cp in 0x2B00..0x2BFF ||     // ⭐ ⬆ …
        cp in 0x2190..0x21FF ||     // ↔ ↩ …
        cp in 0x25A0..0x25FF ||     // ▶ ◀ ◻ …
        cp in 0x2900..0x297F ||     // ⤴ ⤵
        cp == 0x3030 || cp == 0x303D || cp == 0x3297 || cp == 0x3299 ||
        cp == 0x00A9 || cp == 0x00AE || cp == 0x203C || cp == 0x2049 || cp == 0x2122 || cp == 0x2139 || cp == 0x24C2

    /** the size of a big emoji message (dp): one is the biggest, five the smallest of them */
    fun bigSize(n: Int): Float = when (n) { 1 -> 46f; 2 -> 40f; 3 -> 36f; else -> 31f }

    /** what a message says, in one short line (the reply box, a reply's quote) */
    fun shortText(m: JSONObject?, gifName: (String) -> String?): String {
        if (m == null) return ""
        return when (ChatRoom.kindOf(m)) {
            "gif" -> gifName(m.optString("gif_id"))?.let { "🎁 Gift · $it" } ?: "🎁 Gift"
            "photo" -> "📷 Photo"
            "voice" -> "🎤 Voice message"
            else -> m.optString("text").replace(Regex("\\s+"), " ").trim()
        }
    }

    /** the small copy a reply carries (the same as the server makes: shared/chatExtras.ts replySnapshot) */
    fun snapshot(m: JSONObject): JSONObject {
        val k = ChatRoom.kindOf(m)
        return JSONObject().put("id", m.optString("id")).put("from_user_id", m.optString("from_user_id")).put("kind", k)
            .put("text", if (k == "text") m.optString("text").take(140) else "").put("gif_id", if (k == "gif") m.optString("gif_id") else "")
    }

    /**
     * A message's word field, "" when it is empty. (The server sends an empty field as null, and Android reads a
     * null as the word "null" — that put "Edited" under every new message: owner, 1 Dec.)
     */
    fun str(m: JSONObject, k: String): String = if (m.isNull(k)) "" else m.optString(k)

    /** what can change on a message after it was sent (its words, its reactions): a new value = draw it again */
    fun version(m: JSONObject): String =
        "${m.optString("text").hashCode()}.${str(m, "edited_at")}.${str(m, "sender_reaction")}.${str(m, "receiver_reaction")}.${m.optJSONObject("reply_to")?.optString("id").orEmpty()}"
}

/**
 * One message's row in the chat. It watches the finger without taking taps away from what is inside it:
 *  - held still for the long-press time → [onLong] (the emojis); the press inside is then cancelled
 *  - moved to the right or to the left (more sideways than up / down) → the message follows the finger with a reply
 *    arrow behind it, and let go past the mark → [onReply] (Instagram / WhatsApp's swipe to reply; both ways: owner, 1 Dec)
 *  - two quick taps on the message itself ([target]) → [onDouble] (a ❤️, like Instagram: owner, 1 Dec); a tap that
 *    could be the first of two waits a moment ([tapLater]) so the second one doesn't also open Edit · Copy
 *  - a tap on its empty part → [onEmptyTap]
 * Scrolling up and down stays with the list.
 */
@SuppressLint("ViewConstructor")
class SwipeRow(ctx: Context, private val content: View, private val arrows: Pair<View, View>?, private val canSwipe: Boolean,
               private val onReply: () -> Unit, private val onLong: (() -> Unit)?, private val onEmptyTap: () -> Unit,
               private val key: String = "", private val target: View? = null, private val onDouble: (() -> Unit)? = null) : FrameLayout(ctx) {
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private val maxPull = Ui.dp(76f)
    private val mark = Ui.dp(52f)
    private var downX = 0f
    private var downY = 0f
    private var downAt = 0L
    private var swiping = false
    private var dir = 1f
    private var longFired = false
    private var doubled = false
    private var downOnTarget = false
    private var passedMark = false
    private val long = Runnable {
        if (swiping || onLong == null) return@Runnable
        longFired = true
        try { performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) } catch (e: Exception) { /* fine */ }
        // whatever inside was being pressed lets go (no tap after a long press)
        val now = SystemClock.uptimeMillis()
        val c = MotionEvent.obtain(downAt, now, MotionEvent.ACTION_CANCEL, downX, downY, 0)
        super.dispatchTouchEvent(c); c.recycle()
        onLong.invoke()
    }

    init {
        clipChildren = false
        arrows?.let { (l, r) ->
            for ((v, g) in listOf(l to android.view.Gravity.START, r to android.view.Gravity.END)) {
                v.alpha = 0f; v.scaleX = .5f; v.scaleY = .5f
                addView(v, LayoutParams(Ui.dpi(32f), Ui.dpi(32f), g or android.view.Gravity.CENTER_VERTICAL).apply { leftMargin = Ui.dpi(6f); rightMargin = Ui.dpi(6f) })
            }
        }
        addView(content, LayoutParams(-1, -2))
    }

    /** is the finger on the message itself (not the empty part of its row)? */
    private fun onTarget(rx: Float, ry: Float): Boolean {
        val t = target ?: return false
        if (!t.isShown) return false
        val a = IntArray(2); t.getLocationOnScreen(a)
        return rx >= a[0] && rx <= a[0] + t.width && ry >= a[1] && ry <= a[1] + t.height
    }

    /** a tap that may be the first of two: what it does waits until no second tap came */
    fun tapLater(f: () -> Unit) {
        if (onDouble == null) { f(); return }
        main.removeCallbacks(single)
        pendingTap = f
        main.postDelayed(single, ViewConfiguration.getDoubleTapTimeout().toLong() + 20)
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.rawX; downY = e.rawY; downAt = e.downTime
                swiping = false; longFired = false; passedMark = false; doubled = false
                downOnTarget = onDouble != null && onTarget(e.rawX, e.rawY)
                removeCallbacks(long)
                // the second of two quick taps on the same message: a ❤️ (the first tap's own job is dropped)
                if (downOnTarget && key.isNotEmpty() && lastKey == key && e.eventTime - lastUp <= ViewConfiguration.getDoubleTapTimeout() &&
                    abs(e.rawX - lastX) < Ui.dp(48f) && abs(e.rawY - lastY) < Ui.dp(48f)) {
                    doubled = true; lastKey = ""; main.removeCallbacks(single); pendingTap = null
                    try { performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) } catch (x: Exception) { /* fine */ }
                    onDouble?.invoke()
                    return true
                }
                if (onLong != null) postDelayed(long, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> if (!longFired && (abs(e.rawX - downX) > slop || abs(e.rawY - downY) > slop)) removeCallbacks(long)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(long)
                // a plain tap on the message: remembered, a second one soon after is a double tap
                if (e.actionMasked == MotionEvent.ACTION_UP && !doubled && !longFired && !swiping && downOnTarget &&
                    abs(e.rawX - downX) < slop && abs(e.rawY - downY) < slop) { lastKey = key; lastUp = e.eventTime; lastX = e.rawX; lastY = e.rawY }
            }
        }
        // after a long press (or the second of two taps) the rest of this touch is ours (nothing inside gets a tap)
        if (longFired || doubled) return true
        return super.dispatchTouchEvent(e)
    }

    private fun sideways(dx: Float, dy: Float) = abs(dx) > slop && abs(dx) > abs(dy) * 1.6f

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        if (!canSwipe || longFired || doubled) return false
        if (e.actionMasked == MotionEvent.ACTION_MOVE && !swiping) {
            val dx = e.rawX - downX; val dy = e.rawY - downY
            if (sideways(dx, dy)) {
                swiping = true; dir = if (dx > 0) 1f else -1f
                removeCallbacks(long)
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
        }
        return swiping
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> return true
            MotionEvent.ACTION_MOVE -> {
                if (!swiping && canSwipe) {
                    val dx = e.rawX - downX; val dy = e.rawY - downY
                    if (sideways(dx, dy)) { swiping = true; dir = if (dx > 0) 1f else -1f; removeCallbacks(long); parent?.requestDisallowInterceptTouchEvent(true) }
                }
                if (swiping) follow(e.rawX - downX)
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (swiping) { release(passedMark) } else if (!longFired && abs(e.rawX - downX) < slop && abs(e.rawY - downY) < slop) onEmptyTap()
                swiping = false
                return true
            }
            MotionEvent.ACTION_CANCEL -> { if (swiping) release(false); swiping = false; return true }
        }
        return super.onTouchEvent(e)
    }

    /** the arrow on the side the message moves away from */
    private fun arrow(): View? = arrows?.let { if (dir > 0) it.first else it.second }

    /** the message follows the finger (a little slower, up to [maxPull]) the way it started; the arrow grows in behind it */
    private fun follow(dx: Float) {
        val x = min(maxPull, (dx * dir).coerceAtLeast(0f) * 0.62f)
        content.translationX = x * dir
        val p = (x / mark).coerceIn(0f, 1f)
        arrow()?.let { it.alpha = p; it.scaleX = .5f + .5f * p; it.scaleY = .5f + .5f * p }
        val past = x >= mark
        if (past && !passedMark) try { performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) } catch (e: Exception) { /* fine */ }
        passedMark = past
    }

    /** let go: back to its place; past the mark it becomes a reply */
    private fun release(reply: Boolean) {
        val from = content.translationX
        val a = arrow()
        ValueAnimator.ofFloat(from, 0f).apply {
            duration = 180
            addUpdateListener { an -> val v = an.animatedValue as Float; content.translationX = v; a?.alpha = (abs(v) / mark).coerceIn(0f, 1f) }
            start()
        }
        parent?.requestDisallowInterceptTouchEvent(false)
        if (reply) onReply()
    }

    companion object {
        // (kept here, not on the row: the chat may draw its rows again between the two taps)
        private val main = android.os.Handler(android.os.Looper.getMainLooper())
        private var lastKey = ""
        private var lastUp = 0L
        private var lastX = 0f
        private var lastY = 0f
        private var pendingTap: (() -> Unit)? = null
        private val single = Runnable { val f = pendingTap; pendingTap = null; f?.invoke() }
    }
}
