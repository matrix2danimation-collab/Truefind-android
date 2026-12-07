package app.truefind.android

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.truefind.android.login.CssBox
import app.truefind.android.login.Sh
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale

/**
 * HISTORY (owner, 7 Dec 2026 — the History button at the top of a girl's Go Online page): a whole page that pops in,
 * like the Wallet's Transactions, with two tabs:
 *  - Earnings: what she earned, newest first, by day — each call (who called, how long, its whole rupees), the
 *    Reconnect Bonus (₹2 for each new person), gifts, Super Chat and the rest, and each Collect (her earnings card
 *    moved to her cash). All in ₹ (owner, 7 Dec 2026, 16:14: no TF Gems any more).
 *    Today / This week / This month on top. 40 lines at a time; more come as she scrolls down.
 *  - Transactions: her withdrawals — in process, paid (to which UPI, the bank reference), not paid (and why).
 * Server: goOnline { action: "history", kind: "earnings" | "payouts", before? } (shared/goOnline.ts).
 */
@SuppressLint("ViewConstructor")
class GoHistoryPage(ctx: Context, startTab: String, private val onClose: () -> Unit) : FrameLayout(ctx) {

    companion object {
        val INK = Ui.c("#111111")
        val SUB = Ui.c("#636D85")
        val MUTED = Ui.c("#8790A4")
        val GREEN = Ui.c("#0E9A62")
        val PURPLE = Ui.c("#4B2FC9")
        val AMBER = Ui.c("#B45309")
        val RED = Ui.c("#DC2626")
        private fun ic(inner: String) = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round">$inner</svg>"""
        val I_BACK = ic("""<path d="M19 12H5"/><path d="m12 19-7-7 7-7"/>""")
        val I_PHONE = ic("""<path d="M22 16.92v3a2 2 0 0 1-2.18 2 19.79 19.79 0 0 1-8.63-3.07 19.5 19.5 0 0 1-6-6 19.79 19.79 0 0 1-3.07-8.67A2 2 0 0 1 4.11 2h3a2 2 0 0 1 2 1.72 12.84 12.84 0 0 0 .7 2.81 2 2 0 0 1-.45 2.11L8.09 9.91a16 16 0 0 0 6 6l1.27-1.27a2 2 0 0 1 2.11-.45 12.84 12.84 0 0 0 2.81.7A2 2 0 0 1 22 16.92z"/>""")
        val I_VIDEO = ic("""<path d="m16 13 5.2 3.5a.5.5 0 0 0 .8-.4V7.9a.5.5 0 0 0-.8-.4L16 10.5"/><rect x="2" y="6" width="14" height="12" rx="2"/>""")
        val I_CASH = ic("""<rect x="2" y="6" width="20" height="12" rx="2"/><circle cx="12" cy="12" r="2.5"/><path d="M6 12h.01M18 12h.01"/>""")
        val I_GIFT = ic("""<rect x="3" y="8" width="18" height="4" rx="1"/><path d="M12 8v13"/><path d="M19 12v7a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2v-7"/><path d="M7.5 8a2.5 2.5 0 0 1 0-5C10 3 12 8 12 8s2-5 4.5-5a2.5 2.5 0 0 1 0 5"/>""")
        val I_GAME = ic("""<path d="M6 11h4M8 9v4"/><path d="M15 12h.01M18 10h.01"/><path d="M17.3 5H6.7a4 4 0 0 0-4 3.6C2.6 9.4 2 14.5 2 16a3 3 0 0 0 3 3c1 0 1.5-.5 2-1l1.4-1.4a2 2 0 0 1 1.4-.6h4.4a2 2 0 0 1 1.4.6L17 18c.5.5 1 1 2 1a3 3 0 0 0 3-3c0-1.5-.6-6.6-.7-7.3a4 4 0 0 0-4-3.7z"/>""")
        val I_EXPERT = ic("""<path d="M3 14h3a2 2 0 0 1 2 2v3a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-7a9 9 0 0 1 18 0v7a2 2 0 0 1-2 2h-1a2 2 0 0 1-2-2v-3a2 2 0 0 1 2-2h3"/>""")
        val I_INFO = ic("""<circle cx="12" cy="12" r="10"/><path d="M12 16v-4M12 8h.01"/>""")
        val I_CHECK = ic("""<path d="M20 6 9 17l-5-5"/>""")
        val I_CLOCK = ic("""<circle cx="12" cy="12" r="9"/><path d="M12 7v5l3 2"/>""")
        val I_X = ic("""<path d="M18 6 6 18"/><path d="m6 6 12 12"/>""")
        /** Reconnect's own mark, the two chat bubbles (owner, 7 Dec 2026: no green bolt anywhere) */
        val I_RECONNECT = ic("""<path d="M14 9a2 2 0 0 1-2 2H6l-4 4V4a2 2 0 0 1 2-2h8a2 2 0 0 1 2 2z"/><path d="M18 9h2a2 2 0 0 1 2 2v11l-4-4h-6a2 2 0 0 1-2-2v-1"/>""")

        /** "14", "2.5", "0.4" — a plain number as she reads it */
        fun num(v: Double): String {
            val x = Math.round(Math.abs(v) * 100.0) / 100.0
            return if (x == Math.floor(x)) wRupees(x.toLong()) else String.format(Locale.US, "%.2f", x).trimEnd('0').trimEnd('.')
        }
        /** "₹1,240" / "₹2.40" — money as she reads it: Indian grouping, paise (always two figures) only when there are any (no sign) */
        fun rupees(v: Double): String {
            val p = Math.round(Math.abs(v) * 100.0)
            val whole = wRupees(p / 100L)
            return if (p % 100L == 0L) "₹$whole" else "₹$whole." + String.format(Locale.US, "%02d", p % 100L)
        }
    }

    private var tab = if (startTab == "payouts") "payouts" else "earnings"
    private val seg = LinearLayout(ctx)
    private val list = LinearLayout(ctx)
    private val scroll = ScrollView(ctx)

    // earnings: the lines so far, where the next page starts, the totals
    private val eItems = ArrayList<JSONObject>()
    private var eNext = ""
    private var eMore = false
    private var eLoading = false
    private var eLoaded = false
    private var eFailed = false
    private var eTotals: JSONObject? = null
    // withdrawals
    private val pItems = ArrayList<JSONObject>()
    private var pLoading = false
    private var pLoaded = false
    private var pFailed = false
    private var pTotals: JSONObject? = null
    /** the pull-down refresh waiting for its list */
    private var pullDone: (() -> Unit)? = null
    private fun pulled() { val d = pullDone; pullDone = null; d?.invoke() }

    init {
        background = T36.page()
        isClickable = true   // (nothing under the page takes a tap)
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        // top: ← (back) · "History"
        val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(Ui.dpi(8f), Ui.dpi(10f), Ui.dpi(16f), Ui.dpi(6f)) }
        top.addView(FrameLayout(ctx).apply {
            isClickable = true; contentDescription = "Back"
            setOnClickListener { onClose() }
            addView(ImageView(ctx).apply { setImageDrawable(SvgDrawable(Svg.of(I_BACK), 22f, 22f, INK)) }, LayoutParams(Ui.dpi(22f), Ui.dpi(22f), Gravity.CENTER))
            Ui.pressable(this, 0.92f)
        }, LinearLayout.LayoutParams(Ui.dpi(44f), Ui.dpi(44f)))
        col.addView(top, LinearLayout.LayoutParams(-1, -2))
        col.addView(T36.t(ctx, "History", 24f, INK, 900, 1.25f), LinearLayout.LayoutParams(-1, -2).apply { leftMargin = Ui.dpi(20f); rightMargin = Ui.dpi(20f); topMargin = Ui.dpi(2f) })
        // Earnings | Transactions — a grey track, the chosen one a white pill (as the Wallet's Transactions)
        seg.orientation = LinearLayout.HORIZONTAL
        seg.background = CssBox(Ui.c("#EAEDF4"), 10f)
        seg.setPadding(Ui.dpi(3f), Ui.dpi(3f), Ui.dpi(3f), Ui.dpi(3f))
        col.addView(seg, LinearLayout.LayoutParams(-1, Ui.dpi(40f)).apply { leftMargin = Ui.dpi(20f); rightMargin = Ui.dpi(20f); topMargin = Ui.dpi(14f) })
        list.orientation = LinearLayout.VERTICAL
        list.clipChildren = false; list.clipToPadding = false
        list.setPadding(Ui.dpi(20f), Ui.dpi(10f), Ui.dpi(20f), Ui.dpi(30f))
        scroll.isVerticalScrollBarEnabled = false
        scroll.overScrollMode = View.OVER_SCROLL_NEVER
        scroll.isFillViewport = true
        scroll.addView(list, LayoutParams(-1, -2))
        // more lines as she comes near the bottom
        // (the scroll view's own listener: it goes with the page — a window-wide one would stay after the page closed)
        scroll.setOnScrollChangeListener { _, _, y, _, _ ->
            if (tab != "earnings" || !eMore || eLoading) return@setOnScrollChangeListener
            val child = scroll.getChildAt(0) ?: return@setOnScrollChangeListener
            if (y + scroll.height >= child.height - Ui.dpi(400f)) loadEarnings(more = true)
        }
        // the list sits in a holder that cuts it at its top edge (rows never slide over the tabs)
        val hold = FrameLayout(ctx).apply { clipChildren = true; clipToPadding = true }
        hold.addView(scroll, LayoutParams(-1, -1))
        // pull down at the top: the open tab loads again — the Claude-style refresh button (owner, 8 Dec 2026)
        PullRefresh.inPlace(scroll, canPull = { !eLoading && !pLoading }) { done ->
            pullDone = done
            if (tab == "earnings") loadEarnings(more = false) else loadPayouts()
        }
        col.addView(hold, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = Ui.dpi(8f) })
        addView(col, LayoutParams(-1, -1))
        paintSeg()
        show()
    }

    /** pops in (fades up), as the Wallet's Transactions */
    fun popIn() {
        alpha = 0f; translationY = Ui.dp(28f); scaleX = 0.985f; scaleY = 0.985f
        post { animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f).setDuration(320).setInterpolator(android.view.animation.DecelerateInterpolator(2.2f)).withLayer().start() }
    }
    fun popOut(done: () -> Unit) {
        animate().cancel()
        animate().alpha(0f).translationY(Ui.dp(20f)).setDuration(200).setInterpolator(android.view.animation.AccelerateInterpolator(1.4f)).withLayer().withEndAction { done() }.start()
    }

    private fun paintSeg() {
        seg.removeAllViews()
        for ((k, label) in listOf("earnings" to "Earnings", "payouts" to "Transactions")) {
            val on = tab == k
            seg.addView(T36.t(context, label, 14f, if (on) INK else SUB, if (on) 900 else 700, 1.2f).apply {
                gravity = Gravity.CENTER
                background = if (on) CssBox(Color.WHITE, 8f) else null
                elevation = if (on) Ui.dp(2f) else 0f
                if (on) outlineSpotShadowColorCompat(Color.argb(70, 166, 146, 255))
                isClickable = true; isSelected = on
                contentDescription = label
                setOnClickListener { if (tab != k) { tab = k; paintSeg(); scroll.scrollTo(0, 0); show() } }
            }, LinearLayout.LayoutParams(0, -1, 1f))
        }
    }

    /** the chosen tab: drawn from what is known, loaded the first time */
    private fun show() {
        if (tab == "earnings") { renderEarnings(); if (!eLoaded && !eLoading) loadEarnings(more = false) }
        else { renderPayouts(); if (!pLoaded && !pLoading) loadPayouts() }
    }

    // ═════════════════ data ═════════════════
    private fun loadEarnings(more: Boolean) {
        if (eLoading) return
        if (more && (!eMore || eNext.isEmpty())) return
        eLoading = true; eFailed = false
        if (!more) renderEarnings()
        val body = JSONObject().put("action", "history").put("kind", "earnings")
        if (more) body.put("before", eNext)
        Api.invoke("goOnline", body) { r ->
            eLoading = false
            if (!more) pulled()
            if (!r.ok || !r.data.has("items")) { eFailed = true; if (tab == "earnings") renderEarnings(); return@invoke }
            val arr = r.data.optJSONArray("items")
            if (!more) eItems.clear()
            val seen = eItems.map { it.optString("id") }.toHashSet()
            if (arr != null) for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { if (seen.add(it.optString("id"))) eItems.add(it) }
            eMore = r.data.optBoolean("more"); eNext = r.data.optString("next")
            r.data.optJSONObject("totals")?.let { eTotals = it }
            eLoaded = true
            if (tab == "earnings") renderEarnings()
        }
    }

    private fun loadPayouts() {
        if (pLoading) return
        pLoading = true; pFailed = false
        renderPayouts()
        Api.invoke("goOnline", JSONObject().put("action", "history").put("kind", "payouts")) { r ->
            pLoading = false
            pulled()
            if (!r.ok || !r.data.has("items")) { pFailed = true; if (tab == "payouts") renderPayouts(); return@invoke }
            pItems.clear()
            val arr = r.data.optJSONArray("items")
            if (arr != null) for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { pItems.add(it) }
            pTotals = r.data.optJSONObject("totals")
            pLoaded = true
            if (tab == "payouts") renderPayouts()
        }
    }

    // ═════════════════ drawing ═════════════════
    private fun lp(t: Float = 0f, b: Float = 0f) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(t); bottomMargin = Ui.dpi(b) }

    /** a white card on the ice page, as the Wallet's rows: a very light edge and a soft lavender glow */
    private fun card(pad: Float = 12f): LinearLayout = LinearLayout(context).apply {
        background = CssBox(Color.WHITE, 14f, 1f, Ui.c("#EEEAFF"))
        elevation = Ui.dp(3f)
        outlineSpotShadowColorCompat(Color.argb(70, 166, 146, 255))
        setPadding(Ui.dpi(pad), Ui.dpi(pad), Ui.dpi(pad), Ui.dpi(pad))
    }

    /** "+₹12" in green / "−₹2" in red — money, one line */
    private fun moneyText(text: String, color: Int, sizeSp: Float): TextView =
        T36.t(context, text, sizeSp, color, 900, 1.2f).apply { maxLines = 1 }

    private fun centerNote(title: String, line: String, tryAgain: (() -> Unit)? = null): View {
        val c = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(0, Ui.dpi(36f), 0, Ui.dpi(20f)) }
        c.addView(T36.t(context, title, 16f, INK, 900, 1.3f).apply { gravity = Gravity.CENTER })
        if (line.isNotEmpty()) c.addView(T36.t(context, line, 13f, SUB, 400, 1.45f).apply { gravity = Gravity.CENTER }, lp(t = 4f))
        if (tryAgain != null) c.addView(T36.t(context, "Try again", 14f, PURPLE, 900, 1.2f).apply {
            gravity = Gravity.CENTER; background = CssBox(Ui.c("#EEEAFF"), 18f)
            setPadding(Ui.dpi(18f), Ui.dpi(9f), Ui.dpi(18f), Ui.dpi(9f))
            setOnClickListener { tryAgain() }
            Ui.pressable(this, 0.96f)
        }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dpi(14f) })
        return c
    }

    private fun loader(top: Float): View = FrameLayout(context).apply {
        addView(TfLoader(context, 26f, PURPLE), LayoutParams(Ui.dpi(26f), Ui.dpi(26f), Gravity.CENTER))
        setPadding(0, Ui.dpi(top), 0, Ui.dpi(12f))
    }

    /** a round badge with a line icon */
    private fun badge(icon: String, fg: Int, bg: String): View = FrameLayout(context).apply {
        background = CssBox(Ui.c(bg), 18f)
        addView(ImageView(context).apply { setImageDrawable(SvgDrawable(Svg.of(icon), 17f, 17f, fg)) }, LayoutParams(Ui.dpi(17f), Ui.dpi(17f), Gravity.CENTER))
    }

    /** Today / Yesterday / "5 December 2026" (the phone's own days) */
    private fun dayLabel(t: Long): String {
        if (t <= 0) return "Earlier"
        val c = Calendar.getInstance().apply { timeInMillis = t }
        val now = Calendar.getInstance()
        fun same(a: Calendar, b: Calendar) = a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)
        if (same(c, now)) return "Today"
        now.add(Calendar.DAY_OF_YEAR, -1)
        if (same(c, now)) return "Yesterday"
        return java.text.SimpleDateFormat("d MMMM yyyy", Locale.US).format(java.util.Date(t))
    }
    private fun clock(t: Long): String = if (t <= 0) "" else java.text.SimpleDateFormat("h:mm a", Locale.US).format(java.util.Date(t)).replace("AM", "am").replace("PM", "pm")

    private fun renderEarnings() {
        list.removeAllViews()
        // Today · This week · This month (₹)
        val tot = eTotals
        val sum = card(14f).apply { orientation = LinearLayout.VERTICAL }
        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        for ((i, pair) in listOf("Today" to "today", "This week" to "week", "This month" to "month").withIndex()) {
            val cell = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
            // (its own width, so it sits centred over its label)
            cell.addView(moneyText(if (tot != null) rupees(tot.optDouble(pair.second, 0.0)) else "₹–", GREEN, 19f), LinearLayout.LayoutParams(-2, -2))
            cell.addView(T36.t(context, pair.first, 11.5f, SUB, 700, 1.3f).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dpi(2f) })
            row.addView(cell, LinearLayout.LayoutParams(0, -2, 1f))
            if (i < 2) row.addView(View(context).apply { setBackgroundColor(Ui.c("#EEEAFF")) }, LinearLayout.LayoutParams(Ui.dpi(1f), -1))
        }
        sum.addView(row, LinearLayout.LayoutParams(-1, -2))
        val waiting = if (tot != null) tot.optDouble("to_collect", tot.optDouble("gems", 0.0)) else 0.0
        if (waiting > 0) sum.addView(T36.t(context, "${rupees(waiting)} waiting in your earnings card · tap Collect to move it to your cash", 11.5f, PURPLE, 700, 1.4f).apply {
            gravity = Gravity.CENTER; background = CssBox(Ui.c("#F3F0FF"), 10f); setPadding(Ui.dpi(10f), Ui.dpi(6f), Ui.dpi(10f), Ui.dpi(6f))
        }, lp(t = 12f))
        list.addView(sum, lp(t = 4f, b = 6f))

        if (eItems.isEmpty()) {
            when {
                eLoading || !eLoaded && !eFailed -> list.addView(loader(40f), lp())
                eFailed -> list.addView(centerNote("Couldn't load your history", "Check your internet and try again.") { loadEarnings(more = false) }, lp())
                else -> list.addView(centerNote("No earnings yet", "Go online and talk — what you earn shows up here."), lp())
            }
            return
        }
        var lastDay = ""
        for (x in eItems) {
            val t = Tf.ms(x.optString("at"))
            val day = dayLabel(t)
            if (day != lastDay) {
                lastDay = day
                list.addView(T36.t(context, day, 13f, SUB, 900, 1.3f), lp(t = 14f, b = 8f))
            }
            list.addView(earnRow(x, t), lp(b = 10f))
        }
        when {
            eLoading -> list.addView(loader(8f), lp())
            eFailed -> list.addView(centerNote("Couldn't load more", "") { loadEarnings(more = true) }, lp())
            !eMore -> list.addView(T36.t(context, "That's everything", 12f, MUTED, 700, 1.3f).apply { gravity = Gravity.CENTER }, lp(t = 10f))
        }
    }

    private fun earnRow(x: JSONObject, t: Long): View {
        val kind = x.optString("kind")
        val title = x.optString("title").ifEmpty { "Earning" }
        val amount = x.optDouble("amount", x.optDouble("gems", 0.0))
        val r = card(12f).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val b = when (kind) {
            "call" -> if (title.startsWith("Video") || title.startsWith("Voice + video")) badge(I_VIDEO, Ui.c("#0E7C53"), "#E3F7EE") else badge(I_PHONE, Ui.c("#0E7C53"), "#E3F7EE")
            "reconnect" -> badge(I_RECONNECT, Ui.c("#12A36B"), "#E8FBF2")
            "collect" -> badge(I_CASH, PURPLE, "#EEEAFF")
            "gift" -> badge(I_GIFT, Ui.c("#DB2777"), "#FCE7F3")
            "game" -> badge(I_GAME, Ui.c("#7C3AED"), "#F1EBFF")
            "expert" -> badge(I_EXPERT, Ui.c("#1D4ED8"), "#E8EFFF")
            else -> badge(I_INFO, SUB, "#EEF1F7")
        }
        r.addView(b, LinearLayout.LayoutParams(Ui.dpi(36f), Ui.dpi(36f)))
        val mid = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        mid.addView(T36.t(context, title, 14f, INK, 900, 1.3f).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        val sub = x.optString("sub")
        val line = listOf(sub, clock(t)).filter { it.isNotEmpty() }.joinToString(" · ")
        if (line.isNotEmpty()) mid.addView(T36.t(context, line, 11.5f, MUTED, 400, 1.35f).apply { maxLines = 2; ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(2f) })
        r.addView(mid, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = Ui.dpi(12f) })
        val right: View = when {
            kind == "collect" -> LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.END
                addView(T36.t(context, rupees(amount), 14.5f, PURPLE, 900, 1.2f).apply { gravity = Gravity.END })
                addView(T36.t(context, "to cash", 10.5f, MUTED, 700, 1.2f).apply { gravity = Gravity.END })
            }
            amount < 0 -> moneyText("−${rupees(amount)}", RED, 14.5f)
            else -> moneyText("+${rupees(amount)}", GREEN, 14.5f)
        }
        r.addView(right, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = Ui.dpi(10f) })
        return r
    }

    private fun renderPayouts() {
        list.removeAllViews()
        val tot = pTotals
        val sum = card(14f).apply { orientation = LinearLayout.HORIZONTAL }
        val cells = listOf(
            Triple("Received", tot?.optDouble("received", 0.0), GREEN),
            Triple("In process", tot?.optDouble("in_process", 0.0), AMBER),
            Triple("Balance", tot?.optDouble("balance", 0.0), INK),
        )
        for ((i, c) in cells.withIndex()) {
            val cell = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
            cell.addView(T36.t(context, if (c.second != null) "₹${num(c.second!!)}" else "–", 18f, c.third, 900, 1.2f).apply { gravity = Gravity.CENTER; maxLines = 1 })
            cell.addView(T36.t(context, c.first, 11.5f, SUB, 700, 1.3f).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dpi(2f) })
            sum.addView(cell, LinearLayout.LayoutParams(0, -2, 1f))
            if (i < 2) sum.addView(View(context).apply { setBackgroundColor(Ui.c("#EEEAFF")) }, LinearLayout.LayoutParams(Ui.dpi(1f), -1))
        }
        list.addView(sum, lp(t = 4f, b = 6f))
        if (pItems.isEmpty()) {
            when {
                pLoading || !pLoaded && !pFailed -> list.addView(loader(40f), lp())
                pFailed -> list.addView(centerNote("Couldn't load your withdrawals", "Check your internet and try again.") { loadPayouts() }, lp())
                else -> list.addView(centerNote("No withdrawals yet", "Money you withdraw to your UPI shows here."), lp())
            }
            return
        }
        list.addView(T36.t(context, "Withdrawals", 13f, SUB, 900, 1.3f), lp(t = 14f, b = 8f))
        for (x in pItems) list.addView(payoutRow(x), lp(b = 10f))
    }

    private fun payoutRow(x: JSONObject): View {
        val status = x.optString("status")
        val amount = x.optDouble("amount", 0.0)
        val net = x.optDouble("net", 0.0)
        val r = card(12f).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.TOP }
        val (b, word, color) = when (status) {
            "paid" -> Triple(badge(I_CHECK, GREEN, "#E3F7EE"), "Paid", GREEN)
            "rejected" -> Triple(badge(I_X, RED, "#FDECEC"), "Not paid", RED)
            else -> Triple(badge(I_CLOCK, AMBER, "#FFF4E0"), "In process", AMBER)
        }
        r.addView(b, LinearLayout.LayoutParams(Ui.dpi(36f), Ui.dpi(36f)))
        val mid = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        mid.addView(T36.t(context, "Withdrawal", 14f, INK, 900, 1.3f))
        mid.addView(T36.t(context, word, 12f, color, 900, 1.3f), LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dpi(1f) })
        val upi = x.optString("upi")
        val details = ArrayList<String>()
        when (status) {
            "paid" -> {
                if (upi.isNotEmpty()) details.add("To $upi")
                x.optString("utr").takeIf { it.isNotEmpty() }?.let { details.add("Ref $it") }
                if (x.optDouble("tds", 0.0) > 0) details.add("TDS ₹${num(x.optDouble("tds", 0.0))}")
            }
            "rejected" -> x.optString("reason").takeIf { it.isNotEmpty() }?.let { details.add(it) }
            else -> if (upi.isNotEmpty()) details.add("To $upi")
        }
        Tf.dateTime(x.optString("at")).takeIf { it.isNotEmpty() }?.let { details.add("Asked $it") }
        if (details.isNotEmpty()) mid.addView(T36.t(context, details.joinToString(" · "), 11.5f, MUTED, 400, 1.4f).apply { maxLines = 3; ellipsize = TextUtils.TruncateAt.END },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(2f) })
        r.addView(mid, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = Ui.dpi(12f) })
        val right = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.END }
        right.addView(T36.t(context, "₹${num(amount)}", 15f, if (status == "rejected") MUTED else color, 900, 1.2f).apply { gravity = Gravity.END })
        if (status == "paid" && net > 0 && Math.abs(net - amount) >= 0.01) right.addView(T36.t(context, "You got ₹${num(net)}", 10.5f, MUTED, 700, 1.2f).apply { gravity = Gravity.END })
        r.addView(right, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = Ui.dpi(10f) })
        return r
    }
}
