package app.truefind.android

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/*
 * A CREATOR'S MONEY IN ONE PLACE (owner, 28 Dec 2026, his pick 14 B): "My money" — her cash with Withdraw, the new earnings
 * with Collect, the last seven days and her history on one page (History and My Dashboard are not pages of their own any
 * more) — the Withdraw page with its own big keys, and "Start earning": what is done and what is left before she can earn.
 */

/** Full pages laid over [host], each sliding in from the right over the one before; the phone's Back takes the top one off. */
class OverPages(private val host: FrameLayout, private val onChange: () -> Unit = {}) {
    private val list = ArrayList<View>()
    val open: Boolean get() = list.isNotEmpty()
    val top: View? get() = list.lastOrNull()

    fun push(v: View) {
        v.isClickable = true
        v.elevation = Ui.dp(34f + list.size)
        host.addView(v, FrameLayout.LayoutParams(-1, -1))
        list.add(v)
        v.translationX = host.width.toFloat().coerceAtLeast(1f)
        v.animate().translationX(0f).setDuration(300).setInterpolator(SdLayer.EASE_IN).start()
        onChange()
    }
    fun pop() {
        val v = list.removeLastOrNull() ?: return
        keys(v)
        v.animate().translationX(v.width.toFloat().coerceAtLeast(1f)).setDuration(260).setInterpolator(SdLayer.EASE_IN).withEndAction { host.removeView(v) }.start()
        (top as? MoneyPage)?.returned()
        onChange()
    }
    fun clear() { if (list.isEmpty()) return; list.forEach { keys(it); it.animate().cancel(); host.removeView(it) }; list.clear(); onChange() }
    /** the phone's Back */
    fun back(): Boolean { if (list.isEmpty()) return false; pop(); return true }
    private fun keys(v: View) { try { (v.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(v.windowToken, 0) } catch (e: Exception) { } }
}

/** Small pieces the money pages share. */
internal object Money {
    /** two green notes with a ₹ */
    const val CASH = "<svg viewBox=\"0 0 56 48\"><defs><linearGradient id=\"c3f\" x1=\"0\" y1=\"0\" x2=\"1\" y2=\"1\"><stop offset=\"0\" stop-color=\"#3ED598\"/><stop offset=\"1\" stop-color=\"#0E8A5A\"/></linearGradient></defs><g transform=\"rotate(-9 28 20)\"><rect x=\"8\" y=\"6\" width=\"42\" height=\"26\" rx=\"5\" fill=\"#0B6E47\"/></g><rect x=\"5\" y=\"14\" width=\"46\" height=\"28\" rx=\"5.5\" fill=\"url(#c3f)\" stroke=\"#0B7A4E\" stroke-width=\"1\"/><rect x=\"9\" y=\"18\" width=\"38\" height=\"20\" rx=\"3.5\" fill=\"none\" stroke=\"#fff\" stroke-opacity=\".6\" stroke-width=\"1.2\"/><circle cx=\"28\" cy=\"28\" r=\"7.5\" fill=\"#fff\"/><path d=\"M24.8 24.6h6.6M24.8 27.2h6.6M29 24.6c1.5 0 1.5 5.1-1.7 5.1h-1.7l4 3.6\" fill=\"none\" stroke=\"#0E8A5A\" stroke-width=\"1.5\" stroke-linecap=\"round\" stroke-linejoin=\"round\"/></svg>"
    const val BANK = "<path d=\"M3 22h18\"/><path d=\"M6 18v-7\"/><path d=\"M10 18v-7\"/><path d=\"M14 18v-7\"/><path d=\"M18 18v-7\"/><path d=\"m12 2 8 5H4z\"/>"
    fun cash(ctx: Context, w: Float): View = ImageView(ctx).apply { setImageDrawable(Tf.svg(CASH, w, w * 48f / 56f)); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }

    /** money in Lato, all its digits one width */
    fun amount(ctx: Context, s: String, size: Float, color: Int = One.INK): TextView = Tf.t(ctx, s, size, color).apply { maxLines = 1; fontFeatureSettings = "tnum" }

    /** an icon on its soft square */
    fun square(ctx: Context, icon: View, bg: Int, size: Float = 44f): FrameLayout = FrameLayout(ctx).apply { background = Tf.box(bg, size * .32f); addView(icon, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER)) }
    fun icon(ctx: Context, d: android.graphics.drawable.Drawable) = ImageView(ctx).apply { setImageDrawable(d); importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }

    fun talk(sec: Double): String { val m = Math.floor(sec / 60).toLong(); return if (m >= 60) "${m / 60} h ${m % 60} min" else "$m min" }
}

/** the last seven days as seven bars, today's in purple; a tap on a bar shows its ₹ over it */
@SuppressLint("ViewConstructor")
internal class WeekBars(ctx: Context) : View(ctx) {
    private var names: List<String> = List(7) { "" }
    private var values: List<Double> = List(7) { 0.0 }
    private var pick = -1
    private var grow = 1f
    private var seen = false
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    private val day = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = Ui.dp(12.5f) }
    private val sum = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; textSize = Ui.dp(12.5f); typeface = Ui.bold; color = One.INK }
    private val r = RectF()

    fun set(labels: List<String>, amounts: List<Double>) {
        if (labels == names && amounts == values) return
        names = labels; values = amounts; pick = -1
        contentDescription = labels.zip(amounts).joinToString(", ") { (l, v) -> "$l ${GoHistoryPage.rupees(v)}" }
        if (!seen && isAttachedToWindow) { seen = true; ValueAnimator.ofFloat(0f, 1f).apply { duration = 420; interpolator = CallKit.EASE_OUT; addUpdateListener { grow = it.animatedValue as Float; invalidate() }; start() } }
        invalidate()
    }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), Ui.dpi(HEAD + BARS + 22f))
    private val slot: Float get() = width / values.size.coerceAtLeast(1).toFloat()
    override fun onDraw(c: Canvas) {
        val n = values.size; if (n == 0) return
        val max = values.maxOrNull()?.takeIf { it > 0 } ?: 1.0
        val w = minOf(Ui.dp(24f), slot * .6f); val base = Ui.dp(HEAD + BARS)
        for (i in 0 until n) {
            val x = slot * i + slot / 2f
            val h = maxOf(Ui.dp(5f), (Ui.dp(BARS) * values[i] / max).toFloat() * grow)
            bar.color = if (values[i] <= 0) One.TINT else if (i == n - 1) One.PRI else if (i == pick) Ui.c("#B7A5FF") else One.TINT2
            r.set(x - w / 2f, base - h, x + w / 2f, base)
            val round = minOf(Ui.dp(8f), h / 2f)
            c.drawRoundRect(r, round, round, bar)
            if (i == pick) c.drawText(GoHistoryPage.rupees(values[i]), x.coerceIn(sum.measureText(GoHistoryPage.rupees(values[i])) / 2f, width - sum.measureText(GoHistoryPage.rupees(values[i])) / 2f), base - h - Ui.dp(6f), sum)
            day.typeface = if (i == n - 1) Ui.bold else Ui.regular; day.color = if (i == n - 1) One.INK else One.SUB
            c.drawText(names.getOrElse(i) { "" }, x, base + Ui.dp(17f), day)
        }
    }
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_UP) { val i = (e.x / slot).toInt().coerceIn(0, values.size - 1); pick = if (pick == i) -1 else i; invalidate() }
        return true
    }
    private companion object { const val HEAD = 18f; const val BARS = 74f }
}

/** Whose face stands beside a call in her history: the call's own row says who it was ("call-earn-<call id>"). */
internal object CallFaces {
    private val known = HashMap<String, String>()
    private fun callId(x: JSONObject) = x.optString("id").takeIf { it.startsWith("call-earn-") }?.removePrefix("call-earn-").orEmpty()
    fun of(x: JSONObject): String = known[callId(x)].orEmpty()
    fun load(items: List<JSONObject>, done: () -> Unit) {
        val ids = items.map { callId(it) }.filter { it.isNotEmpty() && it !in known }.distinct().take(60)
        if (ids.isEmpty()) return
        Api.filter("Call", JSONObject().put("id", JSONObject().put("\$in", JSONArray(ids))), null, ids.size) { r ->
            if (!r.ok) return@filter
            for (c in Tf.list(r)) {
                val caller = Tf.s(c, "caller_id")
                val who = Tf.s(c, "payer_id").ifEmpty { caller }   // (she earns: the other one pays)
                known[Tf.s(c, "id")] = MemberPortraits.ofCall(if (who == caller) Tf.s(c, "caller_photo") else "", who, girl = false)
            }
            done()
        }
    }
}

/** One line of her history: the caller's open face with the kind of call, or the kind's sign; what it was; its ₹. */
internal object EarnRow {
    private val WITH = Regex("^(Voice \\+ video|Video|Voice) call(?: with (.+))?$")
    fun time(t: Long): String = if (t <= 0) "" else IsoTime.format("h:mm a", Locale.US, t).replace("AM", "am").replace("PM", "pm")

    fun view(ctx: Context, x: JSONObject, first: Boolean): View {
        val kind = x.optString("kind"); val t = Tf.ms(x.optString("at"))
        val amount = x.optDouble("amount", x.optDouble("gems", 0.0))
        var title = x.optString("title").ifEmpty { "Earning" }; var sub = x.optString("sub")
        val sign: View
        if (kind == "call") {
            val m = WITH.find(title); val video = title.startsWith("Video") || title.startsWith("Voice + video")
            m?.let { val who = it.groupValues[2].trim(); sub = listOf(it.groupValues[1], sub).filter { s -> s.isNotEmpty() }.joinToString(" · "); title = who.ifEmpty { "${it.groupValues[1]} call" }; if (who.isEmpty()) sub = x.optString("sub") }
            val face = CallFaces.of(x)
            sign = if (face.isEmpty()) Money.square(ctx, Money.icon(ctx, Tf.lu(if (video) Lu.Video else EtIcon.Phone, One.DEEP, 21f, 2.1f)), One.TINT, 46f)
            else FrameLayout(ctx).apply {
                clipChildren = false
                addView(OpenFace(ctx, 44f).apply { set(face) }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
                addView(FrameLayout(ctx).apply {
                    background = Tf.circle(if (video) One.BLACK else One.PRI, 2f, Color.WHITE)
                    addView(Money.icon(ctx, CallKit.svg(if (video) CallKit.CAMERA else CallKit.PHONE, 10f, Color.WHITE)), FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
                }, FrameLayout.LayoutParams(Ui.dpi(20f), Ui.dpi(20f), Gravity.BOTTOM or Gravity.END))
            }
        } else {
            val icon = when (kind) { "reconnect" -> Lu.MessagesSquare; "gift" -> Lu.Gift; "collect" -> Lu.Banknote; "game" -> Lu.Gamepad2; "expert" -> Lu.Headphones; else -> Lu.Wallet }
            sign = Money.square(ctx, Money.icon(ctx, Tf.lu(icon, One.DEEP, 21f, 2.1f)), One.TINT, 46f)
            // short enough to stand beside the time on a small phone: "Rahul reconnected" · the live room's own name
            if (kind == "reconnect") sub = sub.removeSuffix(" with you")
            if (kind == "gift" && sub.startsWith("Gifts") && " · " in sub) { title += " gifts"; sub = sub.substringAfter(" · ") }
        }
        return Tf.row(ctx).apply {
            clipChildren = false
            setPadding(0, Ui.dpi(10f), 0, Ui.dpi(10f))
            if (!first) background = TopLine()
            addView(sign, Tf.ll(Ui.dpi(46f), Ui.dpi(46f), r = 12f))
            val mid = Tf.col(ctx)
            mid.addView(Tf.t(ctx, title, 15.5f, One.INK).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            val line = listOf(sub, time(t)).filter { it.isNotEmpty() }.joinToString(" · ")
            if (line.isNotEmpty()) mid.addView(Tf.t(ctx, line, 13f, One.SUB, false).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, Tf.ll(t = 2f))
            addView(mid, Tf.ll(0, Tf.W, 1f, r = 10f))
            val (s, c) = when { kind == "collect" -> GoHistoryPage.rupees(amount) to One.DEEP; amount < 0 -> "−${GoHistoryPage.rupees(amount)}" to One.RED; else -> "+${GoHistoryPage.rupees(amount)}" to One.GREEN }
            addView(Money.amount(ctx, s, 16f, c))
        }
    }
    /** the thin line between two rows */
    private class TopLine : android.graphics.drawable.Drawable() {
        private val p = Paint().apply { color = One.LINE }
        override fun draw(c: Canvas) { c.drawRect(bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.top + maxOf(1f, Ui.dp(1f)), p) }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }
}

/**
 * The way to her money from any page: "My money", Withdraw, History, "Start earning" — all of them over [over]'s page.
 * [go]: a page of the app (the live video); [changed]: her money moved (the page under it loads again).
 */
class EarnPages(private val ctx: Context, val over: OverPages, private val go: (String) -> Unit, private val voice: (() -> Unit)?, private val changed: () -> Unit) {
    fun money(known: JSONObject?) = over.push(MoneyPage(ctx, this, known) { over.pop(); changed() })
    fun history(tab: String) = over.push(GoHistoryPage(ctx, tab) { over.pop() })
    /** Withdraw — or, before she may, what is still to be done */
    fun withdraw(d: JSONObject) {
        val m = d.optJSONObject("money") ?: JSONObject()
        if (m.optString("verify") != "approved") { steps(d); return }
        over.push(WithdrawPage(ctx, m, { over.pop() }) { changed() })
    }
    /** what is done and what is left before she can go online and earn */
    fun steps(d: JSONObject) {
        val m = d.optJSONObject("money"); val me = d.optJSONObject("me")
        val face = m?.optString("verify").orEmpty().ifEmpty { "none" }
        val page = EarnSteps(ctx, faceOf(me), d.optBoolean("creator", true), face, m?.optString("verify_reason").orEmpty(), { over.pop() }) { what ->
            when (what) {
                "voice" -> { over.pop(); voice?.invoke() ?: go("/explore") }
                "video" -> { over.pop(); VerifyScreen.straight = true; go("/register/verification") }
                else -> over.pop()
            }
        }
        over.push(page)
    }
    companion object {
        /** her own picture: the avatar she picked, her photo, else her own friend of the app */
        fun faceOf(me: JSONObject?): String = MemberPortraits.chosen(MyRing.avatar)
            ?: MemberPortraits.ofCall(me?.optString("photo").orEmpty().ifEmpty { me?.optString("photo_thumb").orEmpty() }, me?.optString("profile_id").orEmpty(), girl = true)
    }
}

/** MY MONEY: cash and Withdraw, new earnings and Collect, the last seven days, the newest of her history. */
@SuppressLint("ViewConstructor")
class MoneyPage(ctx: Context, private val pages: EarnPages, known: JSONObject?, title: String = "My money", onClose: () -> Unit) : FrameLayout(ctx) {
    private var data: JSONObject? = known
    private var dash: JSONObject? = null
    private var items: List<JSONObject>? = null
    private var failed = false
    private var collecting = false
    private val col = LinearLayout(ctx)
    private val scroll = ScrollView(ctx)
    private val cash = Money.amount(ctx, "₹–", 46f, Color.WHITE)
    private val waiting = Tf.t(ctx, "", 13f, Ui.c("#FFE3A3")).apply { visibility = GONE }
    private val fresh = Money.amount(ctx, "₹–", 19f, Color.WHITE)
    private val collectBtn: TextView
    private val weekSum = Money.amount(ctx, "", 20f)
    private val bars = WeekBars(ctx)
    private val history = LinearLayout(ctx)
    private val all: TextView
    private val calls = Tf.row(ctx)
    private var alive = false
    private var pulled: (() -> Unit)? = null

    init {
        setBackgroundColor(One.PAGE)
        isClickable = true
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        box.addView(One.bar(ctx, title, listOf(One.round(ctx, Tf.lu(Lu.HelpCircle, One.INK, 20f, 2.1f), "How it works") { help() })) { onClose() })
        col.orientation = LinearLayout.VERTICAL
        col.clipChildren = false; col.clipToPadding = false
        col.setPadding(Ui.dpi(One.SIDE), Ui.dpi(8f), Ui.dpi(One.SIDE), Ui.dpi(40f))
        scroll.isVerticalScrollBarEnabled = false; scroll.overScrollMode = OVER_SCROLL_NEVER; scroll.clipChildren = false
        scroll.addView(col, LayoutParams(-1, -2))
        val hold = FrameLayout(ctx).apply { addView(scroll, LayoutParams(-1, -1)) }
        PullRefresh.inPlace(scroll, canPull = { true }) { done -> pulled = done; load() }
        box.addView(hold, LinearLayout.LayoutParams(-1, 0, 1f))
        addView(box, LayoutParams(-1, -1))

        // ── the purple card: her cash, and what is new ──
        val hero = FrameLayout(ctx).apply { background = One.hero(28f); elevation = Ui.dp(8f); outlineSpotShadowColorCompat(One.DEEP); setPadding(Ui.dpi(20f), Ui.dpi(18f), Ui.dpi(20f), Ui.dpi(18f)) }
        hero.addView(Money.cash(ctx, 74f), LayoutParams(Ui.dpi(74f), Ui.dpi(64f), Gravity.END or Gravity.TOP))
        val h = Tf.col(ctx)
        val soft = Ui.c("#EDE7FF")
        h.addView(Tf.t(ctx, "My cash", 15f, soft, false))
        h.addView(cash, Tf.ll(t = 1f)); h.addView(waiting, Tf.ll(t = 2f))
        h.addView(One.btn(ctx, "Withdraw", "second", size = 16.5f) { data?.let { pages.withdraw(it) } ?: load() }.apply { background = One.btnBg("second").apply { setStroke(0, 0) } }, Tf.ll(Tf.M, Ui.dpi(One.BTN), t = 13f))
        h.addView(View(ctx).apply { setBackgroundColor(Color.argb(56, 255, 255, 255)) }, Tf.ll(Tf.M, maxOf(1, Ui.dpi(1f)), t = 16f, b = 14f))
        val low = Tf.row(ctx)
        val n = Tf.col(ctx); n.addView(Tf.t(ctx, "New earnings", 13.5f, soft, false)); n.addView(fresh, Tf.ll(t = 1f))
        low.addView(n, Tf.ll(0, Tf.W, 1f))
        collectBtn = Tf.t(ctx, "Collect", 15f, One.GREEN).apply { gravity = Gravity.CENTER; background = Tf.box(Color.WHITE, 999f); setPadding(Ui.dpi(22f), 0, Ui.dpi(22f), 0); setOnClickListener { collect() }; Ui.pressable(this, .96f) }
        low.addView(collectBtn, Tf.ll(Tf.W, Ui.dpi(42f)))
        h.addView(low, Tf.ll(Tf.M, Tf.W))
        hero.addView(h, LayoutParams(-1, -2))
        col.addView(hero, Tf.ll(Tf.M, Tf.W))

        // ── the last seven days (the same seven India days the bars show) ──
        val wh = Tf.row(ctx); wh.addView(One.section(ctx, "Last 7 days", 19f), Tf.ll(0, Tf.W, 1f)); wh.addView(weekSum)
        col.addView(wh, Tf.ll(Tf.M, Tf.W, l = 4f, r = 4f, t = 28f))
        col.addView(bars, Tf.ll(Tf.M, Tf.W, t = 4f))

        // ── history ──
        val hh = Tf.row(ctx); hh.addView(One.section(ctx, "History", 19f), Tf.ll(0, Tf.W, 1f))
        all = Tf.t(ctx, "See all", 15f, One.PRI).apply { setPadding(Ui.dpi(10f), Ui.dpi(6f), Ui.dpi(4f), Ui.dpi(6f)); setOnClickListener { pages.history("earnings") }; Ui.pressable(this, .95f) }
        hh.addView(all)
        col.addView(hh, Tf.ll(Tf.M, Tf.W, l = 4f, t = 22f))
        history.orientation = LinearLayout.VERTICAL; history.clipChildren = false
        col.addView(history, Tf.ll(Tf.M, Tf.W, t = 4f))

        // ── her calls (they were on My Dashboard, which this page took over) ──
        calls.visibility = GONE
        col.addView(calls, Tf.ll(Tf.M, Tf.W, t = 14f))
        render()
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); if (!alive) { alive = true; saved(); load() } }
    override fun onDetachedFromWindow() { alive = false; super.onDetachedFromWindow() }

    /** seen again after Withdraw or History closed over it: the numbers may have moved */
    fun returned() { if (alive) load() }

    /** the last answers, at once; the fresh ones follow */
    private fun saved() {
        ReadCache.get("money.dash", 7L * 24 * 3600_000L) { d -> if (alive && dash == null && d != null) { dash = d; render() } }
        ReadCache.get("money.history", 7L * 24 * 3600_000L) { d -> if (alive && items == null && d != null) { items = Tf.arr(d.optJSONArray("items")); render(); faces() } }
    }
    private fun load() {
        var left = 3
        val one = { left--; if (left == 0) { pulled?.invoke(); pulled = null } }
        Api.invoke("goOnline", JSONObject().put("action", "status")) { r -> if (alive) { if (r.ok && r.data.optJSONObject("money") != null) data = r.data; failed = !r.ok && data == null; render() }; one() }
        Api.invoke("getDashboard", JSONObject(), 30000) { r -> if (alive && r.ok && r.data.optJSONObject("series") != null) { dash = r.data; ReadCache.put("money.dash", r.data); render() }; one() }
        Api.invoke("goOnline", JSONObject().put("action", "history").put("kind", "earnings")) { r ->
            if (alive && r.ok && r.data.has("items")) { items = Tf.arr(r.data.optJSONArray("items")); ReadCache.put("money.history", r.data); render(); faces() }
            else if (alive && items == null) { items = emptyList(); render() }
            one()
        }
    }
    private fun faces() = CallFaces.load(newest()) { if (alive) render() }
    private fun newest(): List<JSONObject> = items.orEmpty().filter { it.optString("kind") != "collect" }.take(3)

    private fun toCollect(): Double = data?.optJSONObject("money")?.let { maxOf(0.0, it.optDouble("to_collect", it.optDouble("gems", 0.0))) } ?: 0.0

    private fun render() {
        val ctx = context
        val m = data?.optJSONObject("money")
        cash.text = if (m != null) GoHistoryPage.rupees(m.optDouble("balance", 0.0)) else "₹–"
        fresh.text = if (m != null) GoHistoryPage.rupees(toCollect()) else "₹–"
        val ready = toCollect() > 0 && !collecting
        collectBtn.text = if (collecting) "Collecting…" else "Collect"; collectBtn.alpha = if (ready || collecting) 1f else .6f
        val p = m?.optJSONObject("payout")?.takeIf { it.optString("state") == "pending" }
        waiting.visibility = if (p != null) VISIBLE else GONE
        if (p != null) waiting.text = "${GoHistoryPage.rupees(p.optDouble("amount", 0.0))} is on its way to your UPI"

        val week = Tf.arr(dash?.optJSONObject("series")?.optJSONArray("week"))
        if (week.isNotEmpty()) {
            // (the day's own first letter, as on a calendar)
            bars.set(week.map { it.optString("l").take(1) }, week.map { it.optDouble("v", 0.0).takeIf { v -> v.isFinite() } ?: 0.0 })
            weekSum.text = GoHistoryPage.rupees(week.sumOf { it.optDouble("v", 0.0).takeIf { v -> v.isFinite() } ?: 0.0 })
        }

        history.removeAllViews()
        val top = newest()
        all.visibility = if (items.isNullOrEmpty()) INVISIBLE else VISIBLE
        val card = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; background = One.card(20f); clipChildren = false; setPadding(Ui.dpi(14f), Ui.dpi(4f), Ui.dpi(14f), Ui.dpi(4f)) }
        when {
            items == null -> { card.gravity = Gravity.CENTER; card.addView(TfLoader(ctx, 26f, One.PRI), LinearLayout.LayoutParams(Ui.dpi(26f), Ui.dpi(26f)).apply { topMargin = Ui.dpi(28f); bottomMargin = Ui.dpi(28f); gravity = Gravity.CENTER_HORIZONTAL }) }
            top.isEmpty() -> card.addView(Tf.t(ctx, if (failed) "Couldn't load your history. Pull down to try again." else "Go online and talk. What you earn shows up here.", 14.5f, One.SUB, false).lineH(20f).apply { gravity = Gravity.CENTER; setPadding(Ui.dpi(6f), Ui.dpi(22f), Ui.dpi(6f), Ui.dpi(22f)) }, Tf.ll(Tf.M, Tf.W))
            else -> top.forEachIndexed { i, x -> card.addView(EarnRow.view(ctx, x, i == 0), Tf.ll(Tf.M, Tf.W)) }
        }
        history.addView(card, Tf.ll(Tf.M, Tf.W))

        val st = dash?.optJSONObject("stats")
        calls.removeAllViews()
        calls.visibility = if (st != null) VISIBLE else GONE
        if (st != null) listOf("${st.optInt("voice_calls")}" to "Voice calls", "${st.optInt("video_calls")}" to "Video calls", Money.talk(st.optDouble("talk_seconds", 0.0)) to "Talk time").forEachIndexed { i, (v, l) ->
            calls.addView(Tf.col(ctx, Gravity.CENTER).apply {
                background = One.soft(16f).apply { setColor(One.SOFT) }
                setPadding(Ui.dpi(4f), Ui.dpi(11f), Ui.dpi(4f), Ui.dpi(11f))
                addView(Money.amount(ctx, v, 16f), Tf.ll()); addView(Tf.t(ctx, l, 12.5f, One.SUB, false).apply { maxLines = 1 }, Tf.ll(t = 1f))
            }, Tf.ll(0, Tf.W, 1f, l = if (i > 0) 9f else 0f))
        }
    }

    private fun collect() {
        if (collecting) return
        if (toCollect() <= 0) { OneToast.show(context, "Nothing new yet. Calls, gifts and Super Chat add up here."); return }
        collecting = true; render()
        Api.invoke("goOnline", JSONObject().put("action", "collect")) { r ->
            collecting = false
            if (r.ok && r.data.optJSONObject("money") != null) {
                data = r.data
                Sounds.play(Sounds.COINS)
                r.data.optString("note").takeIf { it.isNotEmpty() }?.let { OneToast.show(context, it) }
            } else OneToast.show(context, Tf.err(r, "Could not collect. Please try again."), bad = true)
            if (alive) render()
        }
    }

    private fun help() {
        val ctx = context
        var close: () -> Unit = {}
        val c = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        c.addView(One.sheetHead(ctx, "How your money works") { close() })
        fun line(icon: String, title: String, text: String) = c.addView(Tf.row(ctx, Gravity.TOP).apply {
            addView(Money.square(ctx, Money.icon(ctx, Tf.lu(icon, One.DEEP, 20f, 2.1f)), One.TINT, 40f), Tf.ll(Ui.dpi(40f), Ui.dpi(40f), r = 13f))
            addView(Tf.col(ctx).apply { addView(Tf.t(ctx, title, 15.5f, One.INK)); addView(Tf.t(ctx, text, 13.5f, One.SUB, false).lineH(18.5f), Tf.ll(t = 2f)) }, Tf.ll(0, Tf.W, 1f))
        }, Tf.ll(Tf.M, Tf.W, t = 16f))
        line(Lu.Gift, "New earnings", "Calls, gifts, Super Chat and the Reconnect bonus come here first.")
        line(Lu.Banknote, "Collect", "Moves your new earnings into My cash.")
        line(Money.BANK, "Withdraw", "Sends My cash to your verified UPI, from ₹${WData.MIN_WITHDRAW}. Usually within 2 working days.${if (WData.APP_FEE_PCT > 0) " True Find keeps ${WData.APP_FEE_PCT}% of every withdrawal (GST included)." else " There is no charge."}")
        line(Lu.ShieldCheck, "TDS", "Cut only by government rules, when your payouts in a year (April to March) go above ₹${wRupees(WData.TDS_YEAR_LIMIT.toLong())}.")
        close = OneSheet.show(this, c)
    }

    /** test pictures */
    fun preview(what: String) { when (what) { "help" -> help(); "bottom" -> scroll.post { scroll.fullScroll(FOCUS_DOWN) }; "withdraw" -> data?.let { pages.withdraw(it) } } }
}

/** a white pop-up from below inside a page that has no layer of its own */
internal object OneSheet {
    fun show(host: FrameLayout, body: View): () -> Unit {
        val ctx = host.context
        val box = FrameLayout(ctx).apply { elevation = Ui.dp(40f); isClickable = true }
        val dim = View(ctx).apply { setBackgroundColor(One.SCRIM); alpha = 0f }
        box.addView(dim, FrameLayout.LayoutParams(-1, -1))
        val s = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; background = One.sheetBg(); isClickable = true; setPadding(Ui.dpi(One.SIDE), Ui.dpi(10f), Ui.dpi(One.SIDE), Ui.dpi(26f)) }
        s.addView(One.grabber(ctx), One.grabberLp()); s.addView(body, LinearLayout.LayoutParams(-1, -2))
        val sc = ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; addView(s, FrameLayout.LayoutParams(-1, -2)) }
        box.addView(sc, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        var closed = false
        val close = { if (!closed) { closed = true; dim.animate().alpha(0f).setDuration(200).start(); sc.animate().translationY(sc.height.toFloat()).setDuration(240).setInterpolator(SdLayer.EASE_UP).withEndAction { host.removeView(box) }.start() } }
        dim.setOnClickListener { close() }
        host.addView(box, FrameLayout.LayoutParams(-1, -1))
        dim.animate().alpha(1f).setDuration(200).start()
        sc.translationY = 4000f
        sc.post { sc.translationY = sc.height.toFloat(); sc.animate().translationY(0f).setDuration(320).setInterpolator(SdLayer.EASE_UP).start() }
        return close
    }
}

/**
 * WITHDRAW: her verified UPI on top, the amount big in the middle, the page's own big keys and one button. No keyboard of the
 * phone, nothing to scroll. While a request is on its way, or before her UPI is set up, the page says so instead.
 */
@SuppressLint("ViewConstructor")
class WithdrawPage(ctx: Context, private val m: JSONObject, private val onClose: () -> Unit, private val onSent: () -> Unit) : FrameLayout(ctx) {
    private val most = Math.floor(m.optDouble("balance", 0.0)).toLong().coerceAtLeast(0L)
    private var amt = if (most >= WData.MIN_WITHDRAW) most else 0L
    private var typed = false          // the first key starts a new number
    private var sending = false
    private val upi = m.optString("upi")
    private val body = LinearLayout(ctx)
    private val big = Money.amount(ctx, "", 64f).apply { letterSpacing = -.03f }
    private val caret = View(ctx).apply { background = Tf.box(One.PRI, 2f) }
    private val have = Tf.t(ctx, "", 15f, One.SUB, false)
    private val chargeRow = Tf.row(ctx, Gravity.CENTER)
    private val send: TextView = One.btn(ctx, "", "pay", size = 17.5f) { send() }

    init {
        setBackgroundColor(One.PAGE)
        isClickable = true
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(One.bar(ctx, "Withdraw") { if (!sending) onClose() })
        body.orientation = LinearLayout.VERTICAL
        body.setPadding(Ui.dpi(One.SIDE), Ui.dpi(8f), Ui.dpi(One.SIDE), Ui.dpi(18f))
        val sc = ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; overScrollMode = OVER_SCROLL_NEVER; isFillViewport = true; addView(body, LayoutParams(-1, -1)) }
        col.addView(sc, LinearLayout.LayoutParams(-1, 0, 1f))
        addView(col, LayoutParams(-1, -1))
        val p = m.optJSONObject("payout") ?: JSONObject()
        when {
            upi.isEmpty() -> note(Tf.lu(Lu.Clock, One.PRI, 34f, 2.1f), One.TINT, "Your UPI is being set up", "Our team is setting up your payout UPI. Please check back soon. Your money stays safe here.")
            p.optString("state") == "pending" -> note(Tf.lu(Lu.Clock, One.AMBER, 34f, 2.1f), One.AMBER_BG, "${GoHistoryPage.rupees(p.optDouble("amount", 0.0))} is on its way",
                "To $upi, asked on ${Tf.dateTime(p.optString("at"))}. Usually paid within 2 working days.")
            else -> keys(if (p.optString("state") == "rejected") "Your last request was not paid${p.optString("reason").let { if (it.isNotEmpty()) ": $it" else "." }}" else "")
        }
    }

    /** one message in the page's middle, and the way back */
    private fun note(icon: android.graphics.drawable.Drawable, bg: Int, title: String, text: String) {
        val ctx = context
        body.removeAllViews()
        body.gravity = Gravity.CENTER_HORIZONTAL
        body.addView(View(ctx), LinearLayout.LayoutParams(1, 0, 1f))
        body.addView(One.dialogIcon(ctx, icon, bg, 84f))
        body.addView(One.title(ctx, title, 26f).apply { gravity = Gravity.CENTER; maxLines = 3 }, Tf.ll(Tf.M, Tf.W, t = 18f))
        body.addView(Tf.t(ctx, text, 15.5f, One.SUB, false).lineH(22f).apply { gravity = Gravity.CENTER }, Tf.ll(Tf.M, Tf.W, l = 18f, t = 8f, r = 18f))
        body.addView(View(ctx), LinearLayout.LayoutParams(1, 0, 1.4f))
        body.addView(One.btn(ctx, "OK", size = 17f) { onClose() }, Tf.ll(Tf.M, Ui.dpi(56f)))
    }

    private fun keys(warn: String) {
        val ctx = context
        if (warn.isNotEmpty()) body.addView(Tf.t(ctx, warn, 14f, One.RED, false).lineH(19f).apply { background = Tf.box(One.RED_BG, 14f); setPadding(Ui.dpi(14f), Ui.dpi(11f), Ui.dpi(14f), Ui.dpi(11f)) }, Tf.ll(Tf.M, Tf.W, b = 12f))
        // where the money goes
        body.addView(Tf.row(ctx).apply {
            background = One.card(20f); setPadding(Ui.dpi(14f), Ui.dpi(12f), Ui.dpi(14f), Ui.dpi(12f))
            addView(Money.square(ctx, Money.icon(ctx, Tf.lu(Money.BANK, One.DEEP, 22f, 2.1f)), One.TINT), Tf.ll(Ui.dpi(44f), Ui.dpi(44f), r = 13f))
            addView(Tf.col(ctx).apply { addView(Tf.t(ctx, upi, 16f, One.INK).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.MIDDLE }); addView(Tf.t(ctx, "Your verified UPI", 13.5f, One.SUB, false), Tf.ll(t = 1f)) }, Tf.ll(0, Tf.W, 1f, r = 10f))
            addView(FrameLayout(ctx).apply { background = Tf.circle(One.GREEN); addView(Money.icon(ctx, Tf.lu(Lu.Check, Color.WHITE, 16f, 3.2f)), LayoutParams(-2, -2, Gravity.CENTER)) }, Tf.ll(Ui.dpi(26f), Ui.dpi(26f)))
        }, Tf.ll(Tf.M, Tf.W))
        body.addView(View(ctx), LinearLayout.LayoutParams(1, 0, 1f))
        // the amount
        val row = Tf.row(ctx, Gravity.CENTER)
        row.addView(big); row.addView(caret, Tf.ll(Ui.dpi(3f), Ui.dpi(54f), l = 5f))
        body.addView(row, Tf.ll(Tf.M, Tf.W))
        val hr = Tf.row(ctx, Gravity.CENTER)
        hr.addView(have)
        hr.addView(Tf.t(ctx, "All", 14f, One.DEEP).apply { gravity = Gravity.CENTER; background = Tf.box(One.TINT, 999f); setPadding(Ui.dpi(13f), 0, Ui.dpi(13f), 0); setOnClickListener { amt = most; typed = false; paint() }; Ui.pressable(this, .95f) }, Tf.ll(Tf.W, Ui.dpi(29f), l = 9f))
        body.addView(hr, Tf.ll(Tf.M, Tf.W, t = 6f))
        body.addView(View(ctx), LinearLayout.LayoutParams(1, 0, 1f))
        body.addView(chargeRow, Tf.ll(Tf.M, Ui.dpi(24f)))
        // the keys (as high as the phone leaves room for: 44 … 58)
        val free = resources.displayMetrics.heightPixels / Ui.density - 560f
        val kh = (free / 4f).coerceIn(44f, 58f)
        for (r in listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("00", "0", "x"))) {
            val line = Tf.row(ctx)
            r.forEachIndexed { i, k -> line.addView(key(k), Tf.ll(0, Ui.dpi(kh), 1f, l = if (i > 0) 9f else 0f)) }
            body.addView(line, Tf.ll(Tf.M, Tf.W, t = if (r[0] == "1") 14f else 9f))
        }
        body.addView(View(ctx), LinearLayout.LayoutParams(1, 0, 1f))
        body.addView(send, Tf.ll(Tf.M, Ui.dpi(58f), t = 18f))
        body.addView(Tf.t(ctx, "TDS is cut only by government rules, above ₹${wRupees(WData.TDS_YEAR_LIMIT.toLong())} a year", 12.5f, One.SUB, false).lineH(17f).apply { gravity = Gravity.CENTER }, Tf.ll(Tf.M, Tf.W, t = 12f))
        blink()
        paint()
    }

    private fun key(k: String): View = FrameLayout(context).apply {
        background = Tf.box(One.SOFT, 18f)
        contentDescription = if (k == "x") "Delete" else k
        if (k == "x") addView(Money.icon(context, Tf.lu("<path d=\"M20 5H9l-7 7 7 7h11a2 2 0 0 0 2-2V7a2 2 0 0 0-2-2Z\"/><path d=\"m18 9-6 6\"/><path d=\"m12 9 6 6\"/>", One.INK, 27f, 2f)), LayoutParams(-2, -2, Gravity.CENTER))
        else addView(Tf.t(context, k, 26f, One.INK).apply { gravity = Gravity.CENTER }, LayoutParams(-1, -1))
        setOnClickListener { performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); press(k) }
        if (k == "x") setOnLongClickListener { amt = 0; typed = true; paint(); true }
        Ui.pressable(this, .95f)
    }
    private fun press(k: String) {
        if (sending) return
        if (k == "x") { amt /= 10; typed = true }
        else {
            // (the page opens with all her cash: the first number typed starts a new amount)
            if (!typed) { amt = 0; typed = true }
            val next = if (k == "00") amt * 100 else amt * 10 + k.toLong()
            if (next <= 9_999_999L) amt = next
        }
        paint()
    }

    private var blinker: ValueAnimator? = null
    private fun blink() { blinker = ValueAnimator.ofFloat(0f, 2f).apply { duration = 1100; repeatCount = ValueAnimator.INFINITE; addUpdateListener { val a = if ((it.animatedValue as Float) < 1.1f) 1f else 0f; if (caret.alpha != a) caret.alpha = a }; if (isAttachedToWindow) start() } }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); blinker?.start() }
    override fun onDetachedFromWindow() { blinker?.cancel(); super.onDetachedFromWindow() }

    private fun why(): String = when {
        most < WData.MIN_WITHDRAW -> "You need at least ₹${WData.MIN_WITHDRAW} to withdraw"
        amt < WData.MIN_WITHDRAW -> "At least ₹${WData.MIN_WITHDRAW}"
        amt > most -> "That is more than you have"
        else -> ""
    }
    private fun paint() {
        val ctx = context
        big.text = "₹${wRupees(amt)}"
        big.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.dp(64f))
        One.fit(big, resources.displayMetrics.widthPixels - Ui.dpi(56f), 36f)
        big.setTextColor(if (amt > most) One.RED else One.INK)
        have.text = "You have ${GoHistoryPage.rupees(m.optDouble("balance", 0.0))}"
        val no = why()
        val b = WData.breakdown(amt.toDouble(), m.optString("payout_fy"), m.optDouble("payout_fy_share_paid", 0.0))
        chargeRow.removeAllViews()
        if (no.isNotEmpty()) chargeRow.addView(Tf.t(ctx, no, 14.5f, if (amt > most) One.RED else One.AMBER))
        else {
            chargeRow.addView(Money.icon(ctx, Tf.lu(Lu.CheckCircle2, One.GREEN, 17f, 2.4f)), Tf.ll(Ui.dpi(17f), Ui.dpi(17f), r = 6f))
            chargeRow.addView(Tf.t(ctx, if (b.fee > 0) "Charge ₹${wRupees(b.fee)}" else "No charge", 14.5f, One.GREEN))
            chargeRow.addView(Tf.t(ctx, " · Govt. TDS ₹${wRupees(b.tds)}${if (b.net != b.gross) " · You get ₹${wRupees(b.net)}" else ""}", 14.5f, One.SUB, false))
        }
        send.text = when { sending -> "Sending…"; no.isNotEmpty() && amt == 0L -> "Send to my UPI"; b.net != b.gross -> "Withdraw ₹${wRupees(amt)}"; else -> "Send ₹${wRupees(amt)} to my UPI" }
        send.isEnabled = no.isEmpty() && !sending; send.alpha = if (no.isEmpty() && !sending) 1f else .5f
    }

    private fun send() {
        if (sending || why().isNotEmpty()) return
        sending = true; paint()
        val a = amt
        Api.invoke("updateMyProfile", JSONObject().put("withdraw", JSONObject().put("amount", a))) { r ->
            sending = false
            if (r.ok && r.data.optBoolean("ok")) {
                val net = WData.breakdown(a.toDouble(), m.optString("payout_fy"), m.optDouble("payout_fy_share_paid", 0.0)).net
                performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                note(Tf.lu(Lu.Check, One.GREEN, 38f, 3f), One.GREEN_BG, "₹${wRupees(net)} is on its way", "It goes to $upi.\nUsually within 2 working days.")
                onSent()
            } else {
                paint()
                OneToast.show(context, Tf.err(r, "Could not send the request. Please try again."), bad = true)
                if (r.status == 409 || r.status == 400) onSent()
            }
        }
    }
    /** test pictures: "done" · "more" */
    fun preview(what: String) { when (what) { "done" -> note(Tf.lu(Lu.Check, One.GREEN, 38f, 3f), One.GREEN_BG, "₹${wRupees(amt)} is on its way", "It goes to $upi.\nUsually within 2 working days."); "typed" -> { press("5"); press("00") }; "more" -> { press("9"); press("00"); press("0") } } }
}

/**
 * START EARNING: the three small steps before she can go online and earn — her Voice Check, a short face video, her UPI — with
 * what is done, what comes now and one button for it. [state]: her face check — none · pending · rejected · approved.
 */
@SuppressLint("ViewConstructor")
class EarnSteps(ctx: Context, raw: String, voice: Boolean, state: String, reason: String, onBack: () -> Unit, private val act: (String) -> Unit) : FrameLayout(ctx) {
    init {
        setBackgroundColor(One.PAGE)
        isClickable = true
        val wide = resources.displayMetrics.widthPixels / Ui.density
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(One.bar(ctx, "Start earning") { onBack() })
        val body = Tf.col(ctx, Gravity.CENTER_HORIZONTAL).apply { clipChildren = false; clipToPadding = false; setPadding(Ui.dpi(One.SIDE), 0, Ui.dpi(One.SIDE), Ui.dpi(16f)) }
        val sc = ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; overScrollMode = OVER_SCROLL_NEVER; isFillViewport = true; clipChildren = false; addView(body, LayoutParams(-1, -1)) }
        col.addView(sc, LinearLayout.LayoutParams(-1, 0, 1f))
        addView(col, LayoutParams(-1, -1))

        val ok = state == "approved"; val sent = state == "pending" || ok
        body.addView(OpenHead.view(ctx, raw, 184f, wide) { box ->
            // the green shield at her shoulder (amber while it is being checked, red when it was not approved)
            box.addView(FrameLayout(ctx).apply {
                background = Tf.circle(if (state == "pending") One.AMBER else if (state == "rejected") One.RED else One.GREEN, 5f, Color.WHITE); elevation = Ui.dp(4f)
                addView(Money.icon(ctx, Tf.lu(if (state == "pending") Lu.Clock else Lu.ShieldCheck, Color.WHITE, 24f, 2.3f)), LayoutParams(-2, -2, Gravity.CENTER))
            }, LayoutParams(Ui.dpi(54f), Ui.dpi(54f), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = Ui.dpi(142f); leftMargin = Ui.dpi(70f) })
        }, Tf.ll(Tf.M, Tf.W))
        val (title, sub) = when {
            !voice -> (if (sent) "One small step left" else "Three small steps") to "Then go online and earn on every call"
            state == "pending" -> "We are checking your video" to "You can earn as soon as our team has checked it"
            state == "rejected" -> "Please record a new video" to reason.ifEmpty { "Your last video was not approved" }
            ok -> "You are all set" to "Go online and earn on every call"
            else -> "Two small steps left" to "Then go online and earn on every call"
        }
        body.addView(One.title(ctx, title, 27f).apply { gravity = Gravity.CENTER; maxLines = 2 }, Tf.ll(Tf.M, Tf.W, t = 10f))
        body.addView(Tf.t(ctx, sub, 15.5f, One.SUB, false).lineH(21f).apply { gravity = Gravity.CENTER }, Tf.ll(Tf.M, Tf.W, t = 5f))

        val card = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; background = One.card(24f); setPadding(Ui.dpi(18f), Ui.dpi(18f), Ui.dpi(18f), Ui.dpi(18f)) }
        fun step(n: Int, name: String, text: String, done: Boolean, now: Boolean) = card.addView(Tf.row(ctx).apply {
            addView(FrameLayout(ctx).apply {
                background = Tf.circle(if (done) One.GREEN else if (now) One.PRI else One.TINT)
                if (done) addView(Money.icon(ctx, Tf.lu(Lu.Check, Color.WHITE, 18f, 3.2f)), LayoutParams(-2, -2, Gravity.CENTER))
                else addView(Tf.t(ctx, "$n", 16f, if (now) Color.WHITE else One.DEEP).apply { gravity = Gravity.CENTER }, LayoutParams(-1, -1))
            }, Tf.ll(Ui.dpi(34f), Ui.dpi(34f), r = 13f))
            addView(Tf.col(ctx).apply { addView(Tf.t(ctx, name, 16f, One.INK)); addView(Tf.t(ctx, text, 13.5f, One.SUB, false), Tf.ll(t = 1f)) }, Tf.ll(0, Tf.W, 1f))
        }, Tf.ll(Tf.M, Tf.W))
        fun join(done: Boolean) = card.addView(View(ctx).apply { background = Tf.box(if (done) One.GREEN else One.TINT2, 2f) }, Tf.ll(Ui.dpi(3f), Ui.dpi(26f), l = 15.5f, t = 5f, b = 5f))
        step(1, "Voice check", if (voice) "Done" else "Read one short line aloud, 8 seconds", voice, !voice)
        join(voice)
        step(2, "Face video", if (ok) "Approved" else if (sent) "Sent, our team is checking it" else "${VideoUpiForm.REC_SECONDS} seconds, only our team sees it", sent, voice && !sent)
        join(sent)
        step(3, "Your UPI", if (sent) "Added" else "Your money comes here", sent, false)
        body.addView(card, Tf.ll(Tf.M, Tf.W, t = 22f))
        body.addView(View(ctx), LinearLayout.LayoutParams(1, 0, 1f))
        val btn = when {
            !voice -> One.btn(ctx, "Start voice check", "main", Tf.lu(Lu.Mic, Color.WHITE, 21f, 2.3f), 17.5f) { act("voice") }
            state == "pending" -> One.btn(ctx, "OK", "main", null, 17.5f) { act("ok") }
            ok -> One.btn(ctx, "Continue", "main", null, 17.5f) { act("ok") }
            else -> One.btn(ctx, if (state == "rejected") "Record again" else "Record my video", "main", Tf.lu(Lu.Camera, Color.WHITE, 21f, 2.3f), 17.5f) { act("video") }
        }
        body.addView(btn, Tf.ll(Tf.M, Ui.dpi(58f), t = 24f))
        if (!sent) body.addView(Tf.t(ctx, "You can earn as soon as our team has checked it", 13.5f, One.SUB, false).apply { gravity = Gravity.CENTER }, Tf.ll(Tf.M, Tf.W, t = 14f))
    }
}

/** her open face between two voice waves on the dotted line (the first page's look), for the top of a page */
internal object OpenHead {
    /** [size]: the face, dp; [extra]: more views in the same box (the box is 184 dp for a face of 168) */
    fun view(ctx: Context, raw: String, size: Float, wide: Float, extra: (FrameLayout) -> Unit = {}): FrameLayout = FrameLayout(ctx).apply {
        clipChildren = false; clipToPadding = false
        val k = wide / 390f
        val side = Ui.dpi(One.SIDE)   // (the page's own side room: the line runs from edge to edge)
        addView(DotLine(ctx, "M-6 120C50 40 90 30 150 60S300 20 400 90", Ui.c("#C9BEFF"), sx = k), FrameLayout.LayoutParams(Ui.dpi(wide), Ui.dpi(150f), Gravity.TOP or Gravity.START).apply { topMargin = Ui.dpi(26f); leftMargin = -side })
        val y = size * .42f
        addView(TalkWave(ctx, floatArrayOf(8f, 16f, 28f, 40f, 24f, 34f, 18f, 10f), Ui.c("#B9A8FF"), 3.2f, 4.4f, 1f), FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply { topMargin = Ui.dpi(y); leftMargin = Ui.dpi(10f * k) })
        addView(TalkWave(ctx, floatArrayOf(9f, 18f, 34f, 22f, 38f, 26f, 14f, 8f), Ui.c("#7FD9B4"), 3.2f, 4.4f, 1f), FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply { topMargin = Ui.dpi(y + 20f); rightMargin = Ui.dpi(10f * k) })
        addView(OpenFace(ctx, size).apply { set(raw); tag = "face" }, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = Ui.dpi(8f) })
        extra(this)
        minimumHeight = Ui.dpi(size + 16f)
    }
}
