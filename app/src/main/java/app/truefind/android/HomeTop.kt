package app.truefind.android

import androidx.core.graphics.drawable.toDrawable
import androidx.core.graphics.withSave

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * What the Weekly Top Creators page shows, from the server's answer (weeklyTop) — or, when that can't be had
 * (an older server, no connection), from Home's own list in its order. Kept apart from the drawing so it can
 * be checked on its own.
 */
object TopRank {
    class Row(val p: JSONObject, val rank: Int, val minutes: Int, val earned: Int = 0)
    class Result(val top3: List<Row>, val rest: List<Row>, val myRank: Int?, val myMinutes: Int, val among: String, val fromServer: Boolean, val myEarned: Int = 0)

    const val MAX = 30

    fun build(server: JSONObject?, local: List<JSONObject>): Result {
        val list = server?.optJSONArray("top")
        if (server != null && server.optBoolean("ok") && list != null) {
            val rows = (0 until list.length()).mapNotNull { list.optJSONObject(it) }.take(MAX)
                .mapIndexed { i, p -> Row(p, p.optInt("week_rank", i + 1).takeIf { it > 0 } ?: (i + 1), p.optInt("week_talk_minutes", 0), p.optInt("week_earned_inr", 0).coerceAtLeast(0)) }
                .sortedBy { it.rank }
            val me = server.optJSONObject("me")
            val rank = me?.let { if (it.has("rank") && !it.isNull("rank")) it.optInt("rank").takeIf { r -> r > 0 } else null }
            return Result(rows.take(3), rows.drop(3), rank, me?.optInt("minutes", 0) ?: 0, me?.optString("among").orEmpty(), true, me?.optInt("earned_inr", 0)?.coerceAtLeast(0) ?: 0)
        }
        // no answer from the server: Home's list as it is (its own order), no rank of yours
        val rows = local.take(MAX).mapIndexed { i, p -> Row(p, i + 1, HomeRules.weekMins(p).roundToInt()) }
        return Result(rows.take(3), rows.drop(3), null, 0, "", false)
    }

    /** "2 h 10 min" · "45 min" · "0 min" */
    fun timeText(minutes: Int): String {
        val m = minutes.coerceAtLeast(0)
        val h = m / 60; val r = m % 60
        return when { h > 0 && r > 0 -> "$h h $r min"; h > 0 -> "$h h"; else -> "$r min" }
    }
    /** "₹3,720" — whole rupees, Indian grouping */
    fun rupees(v: Int): String {
        val s = v.coerceAtLeast(0).toString()
        if (s.length <= 3) return "₹$s"
        val last3 = s.takeLast(3); var head = s.dropLast(3); val parts = ArrayList<String>()
        while (head.length > 2) { parts.add(0, head.takeLast(2)); head = head.dropLast(2) }
        if (head.isNotEmpty()) parts.add(0, head)
        return "₹" + parts.joinToString(",") + "," + last3
    }
    fun amongText(among: String): String = when (among) { "creators" -> "among the creators"; "boys" -> "among the boys"; else -> "" }
}

/**
 * Home → Weekly Top Creators → See all: a page of its own.
 * Look (owner, 1 Dec, from his "Final Scoreboard" picture): a purple top — X, the title in the middle — the first
 * three standing on a podium (1 in the middle on the tallest block, 2 on the left, 3 on the right), each with a
 * small rank badge on the photo, the name and a white pill with the talk time; on every block a medal on a purple
 * ribbon (gold 1, silver 2, bronze 3). Under it a white list: "Your rank", then 4 to 30 — place, photo, name and
 * talk time on the right, thin lines between the rows.
 * Ranked by minutes talked in True Find calls over the last 7 days (as before). Tap anyone → their Voice / Video
 * sheet. Pull down to refresh.
 */
@SuppressLint("ViewConstructor")
class TopCreatorsPage(ctx: Context, private val home: HomeScreen, private val sheets: HomeSheets, private val close: () -> Unit) : FrameLayout(ctx) {
    companion object {
        /** the page's purple: the same as Home's top strip under the clock (#5325CD), so the two meet without a line */
        val TOP = Ui.c("#5325CD"); val LOW = Ui.c("#7942F6")
        val GOLD = intArrayOf(Ui.c("#FFC83D"), Ui.c("#F0A000"), Ui.c("#FFE596"))
        val SILVER = intArrayOf(Ui.c("#D9DDE4"), Ui.c("#A9B0BC"), Ui.c("#F2F4F7"))
        val BRONZE = intArrayOf(Ui.c("#F7A04A"), Ui.c("#DC6E12"), Ui.c("#FFCB96"))
        fun metal(rank: Int) = when (rank) { 1 -> GOLD; 2 -> SILVER; else -> BRONZE }
    }
    private val PURPLE = Ui.c("#5B3BE8"); private val DEEP = Ui.c("#402C9A"); private val INK = Ui.c("#1B192C"); private val SUB = Ui.c("#646478")
    private val scroll = ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; isFillViewport = true; overScrollMode = View.OVER_SCROLL_NEVER }
    private val col = Tf.col(ctx)
    private var data: JSONObject? = null
    private var failed = false
    private var seq = 0
    private val pull: PagePull

    init {
        background = T36.page()
        isClickable = true
        val page = Tf.col(ctx)
        // header on the purple: X · title in the middle · (the same width empty, so the title stays in the middle)
        val head = Tf.row(ctx).apply { setBackgroundColor(TOP); setPadding(Ui.dpi(8f), Ui.dpi(8f), Ui.dpi(8f), Ui.dpi(4f)) }
        head.addView(ImageView(ctx).apply {
            setImageDrawable(Tf.lu(Lu.X, Color.WHITE, 24f, 2.4f)); scaleType = ImageView.ScaleType.CENTER; contentDescription = "Close"
            setOnClickListener { close() }
        }.also { Ui.pressable(it, 0.92f) }, Tf.ll(Ui.dpi(44f), Ui.dpi(44f)))
        val tcol = Tf.col(ctx, Gravity.CENTER_HORIZONTAL)
        tcol.addView(Tf.t(ctx, "Weekly Top Creators", 19f, Color.WHITE).apply { gravity = Gravity.CENTER })
        tcol.addView(Tf.t(ctx, "Most talk time on calls · cash earned · last 7 days", 12f, Ui.c("#EBEAF1"), false).apply { gravity = Gravity.CENTER }, Tf.ll(t = 2f))
        head.addView(tcol, Tf.ll(0, Tf.W, 1f))
        head.addView(View(ctx), Tf.ll(Ui.dpi(44f), Ui.dpi(44f)))
        page.addView(head, Tf.ll(Tf.M, Tf.W))
        scroll.addView(col, LayoutParams(-1, -2))
        page.addView(scroll, Tf.ll(Tf.M, 0, 1f))
        addView(page, LayoutParams(-1, -1))
        pull = PagePull(this, topDp = 58f, canPull = { isShown && !scroll.canScrollVertically(-1) }) { done -> load(done) }
        render()
        load(null)
    }
    override fun onInterceptTouchEvent(e: MotionEvent): Boolean = pull.intercept(e) || super.onInterceptTouchEvent(e)
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean = pull.touch(e) || super.onTouchEvent(e)

    /** test mode only: the list scrolled down a little (the emulator's second picture) */
    fun previewScroll() { postDelayed({ scroll.smoothScrollTo(0, Ui.dpi(300f)) }, 600) }

    private fun load(done: (() -> Unit)?) {
        val my = ++seq
        // the owner's showcase list (only on his phone; Showcase): 20 made-up people, no server asked
        if (Showcase.on) { postDelayed({ done?.invoke(); if (my == seq) { data = Showcase.weekly(home.myGender() == "f"); failed = false; render() } }, 300); return }
        if (Demo.on) { postDelayed({ done?.invoke(); if (my == seq) { data = demoData(); failed = false; render() } }, 300); return }
        Api.invoke("weeklyTop", JSONObject()) { r ->
            done?.invoke()
            if (my != seq) return@invoke
            if (r.ok && r.data.optBoolean("ok")) { data = r.data; failed = false } else if (data == null) failed = true
            render()
        }
    }

    /** test mode: the server's answer made up from Home's made-up people (no server is asked) */
    private fun demoData(): JSONObject {
        val arr = org.json.JSONArray()
        var mins = 2140
        home.creators().take(TopRank.MAX).forEachIndexed { i, p ->
            arr.put(JSONObject(p.toString()).put("week_rank", i + 1).put("week_talk_minutes", mins).put("week_earned_inr", mins * 3))
            mins -= if (i < 3) 165 else 47
        }
        return JSONObject().put("ok", true).put("top", arr).put("me", JSONObject().put("rank", 57).put("minutes", 134).put("earned_inr", if (Demo.girl) 402 else 0).put("among", if (Demo.girl) "creators" else "boys"))
    }

    private fun render() {
        val ctx = context
        col.removeAllViews()
        if (data == null && !failed) {
            col.addView(TfLoader(ctx, 28f, PURPLE), Tf.ll(Ui.dpi(28f), Ui.dpi(28f), t = 80f, g = Gravity.CENTER_HORIZONTAL))
            return
        }
        val res = TopRank.build(data, home.creators())
        if (res.top3.isEmpty()) {
            col.addView(Tf.t(ctx, "No one has talked on calls this week yet. The list fills up as calls happen.", 14f, SUB, false).apply { gravity = Gravity.CENTER },
                Tf.ll(Tf.M, Tf.W, l = 16f, t = 60f, r = 16f))
            return
        }
        col.addView(podium(ctx, res.top3), Tf.ll(Tf.M, Tf.W))
        // the white part: "Your rank" first, then 4 … 30
        if (res.fromServer) col.addView(yourRank(ctx, res), Tf.ll(Tf.M, Tf.W, l = 14f, t = 14f, r = 14f, b = 4f))
        res.rest.forEachIndexed { i, row ->
            if (i > 0) col.addView(View(ctx).apply { setBackgroundColor(Ui.c("#EAEDF4")) }, Tf.ll(Tf.M, 1, l = 20f, r = 20f))
            col.addView(rowView(ctx, row), Tf.ll(Tf.M, Tf.W))
        }
        if (!res.fromServer) col.addView(Tf.t(ctx, "Couldn't load this week's ranking. Pull down to try again.", 12.5f, SUB, false).apply { gravity = Gravity.CENTER },
            Tf.ll(Tf.M, Tf.W, l = 16f, t = 14f, r = 16f))
        col.addView(View(ctx), Tf.ll(Tf.M, Ui.dpi(28f)))
    }

    // ── the podium: 2 · 1 · 3 ──
    private fun podium(ctx: Context, top: List<TopRank.Row>): View {
        val box = Tf.row(ctx, Gravity.BOTTOM).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(TOP, LOW))
            setPadding(0, Ui.dpi(14f), 0, 0)
            clipChildren = false; clipToPadding = false
        }
        // 2nd on the left, 1st in the middle (a little wider), 3rd on the right; the blocks touch each other
        for (k in listOf(1, 0, 2)) {
            val r = top.getOrNull(k)
            val weight = if (k == 0) 1.1f else 1f
            // an empty place (fewer than 3 this week): its block alone, no one on it
            box.addView(place(ctx, r, k), Tf.ll(0, Tf.W, weight))
        }
        return box
    }
    private fun place(ctx: Context, r: TopRank.Row?, k: Int): View {
        val rank = k + 1
        val first = k == 0
        val c = Tf.col(ctx, Gravity.CENTER_HORIZONTAL).apply { clipChildren = false; clipToPadding = false }
        if (r != null) {
            val size = if (first) 86f else 70f
            // the photo: a soft white ring; the small rank badge sits over its bottom edge
            val holder = FrameLayout(ctx).apply { clipChildren = false; clipToPadding = false }
            val ph = FrameLayout(ctx)
            val full = HomeRules.photoOf(r.p)
            val faceSize = Ui.dpi(size * PRing.PHOTO)
            val raws = TrueFindArt.selected(r.p.optString("card_avatar"))?.let { listOf("asset:$it") }
                ?: listOf(HomeRules.listPhoto(r.p, full), full)
            ph.addView(RectPhoto(ctx, Ui.dp(999f)).apply { set(raws) }, LayoutParams(faceSize, faceSize, Gravity.CENTER))
            ph.addView(ProfileRingView(ctx, k), LayoutParams(-1, -1))
            holder.addView(ph, LayoutParams(Ui.dpi(size), Ui.dpi(size), Gravity.CENTER_HORIZONTAL or Gravity.TOP))
            holder.addView(RankBadge(ctx, rank), LayoutParams(Ui.dpi(22f), Ui.dpi(27f), Gravity.CENTER_HORIZONTAL or Gravity.TOP).apply { topMargin = Ui.dpi(size - 12f) })
            c.addView(holder, Tf.ll(Tf.W, Ui.dpi(size + 15f)))
            val age = HomeRules.ageOf(r.p)
            c.addView(Tf.t(ctx, "${HomeRules.firstName(r.p).ifEmpty { "Creator" }}${if (age != null) ", $age" else ""}", if (first) 16f else 14.5f, Color.WHITE).apply {
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER
            }, Tf.ll(Tf.M, Tf.W, l = 4f, t = 4f, r = 4f))
            // the white pill with the talk time
            c.addView(Tf.t(ctx, TopRank.timeText(r.minutes), 12.5f, Ui.c("#5325CD")).apply {
                gravity = Gravity.CENTER; maxLines = 1
                background = Tf.box(Color.WHITE, 14f)
                setPadding(Ui.dpi(12f), Ui.dpi(6f), Ui.dpi(12f), Ui.dpi(6f))
            }, Tf.ll(Tf.W, Tf.W, t = 7f, b = 4f))
            // the cash she earned from calls this week, on a green note (owner, 16 Dec 2026)
            c.addView(cashPill(ctx, r.earned), Tf.ll(Tf.W, Tf.W, b = 12f))
            c.setOnClickListener { if (Showcase.isShow(r.p)) home.say(Showcase.SAY) else sheets.person(r.p) }
            c.contentDescription = "Number ${r.rank}, ${HomeRules.firstName(r.p)}, ${TopRank.timeText(r.minutes)}, earned ${TopRank.rupees(r.earned)} this week"
            Ui.pressable(c, 0.97f)
        }
        // the block it stands on: the middle one is the tallest
        val front = when (k) { 0 -> 150f; 1 -> 122f; else -> 100f }
        c.addView(PodiumBlock(ctx, rank, Ui.dp(front)), Tf.ll(Tf.M, Ui.dpi(front + PodiumBlock.TOP_DP)))
        return c
    }

    // ── Your rank ──
    private fun yourRank(ctx: Context, res: TopRank.Result): View {
        val box = Tf.row(ctx).apply {
            background = Tf.box(Ui.c("#F3F0FF"), 16f, 1f, Ui.c("#D8CFFF"))
            setPadding(Ui.dpi(6f), Ui.dpi(10f), Ui.dpi(14f), Ui.dpi(10f))
        }
        box.addView(Tf.t(ctx, res.myRank?.let { "$it" } ?: "—", 16f, DEEP).apply { gravity = Gravity.CENTER; maxLines = 1 }, Tf.ll(Ui.dpi(40f), Tf.W))
        val raws = home.myPhotoRaws()
        val ph = FrameLayout(ctx).apply { background = Tf.circle(Ui.c("#B6A5FF")); setPadding(Ui.dpi(2f), Ui.dpi(2f), Ui.dpi(2f), Ui.dpi(2f)) }
        ph.addView(RectPhoto(ctx, Ui.dp(999f)).apply { set(raws) }, LayoutParams(-1, -1))
        box.addView(ph, Tf.ll(Ui.dpi(46f), Ui.dpi(46f), l = 4f, r = 12f))
        val t = Tf.col(ctx)
        t.addView(Tf.t(ctx, "Your rank", 15.5f, INK))
        TopRank.amongText(res.among).takeIf { it.isNotEmpty() }?.let { t.addView(Tf.t(ctx, it.replaceFirstChar { ch -> ch.uppercase() }, 12.5f, SUB, false), Tf.ll(t = 3f)) }
        box.addView(t, Tf.ll(0, Tf.W, 1f))
        val right = Tf.col(ctx, Gravity.END)
        right.addView(Tf.t(ctx, TopRank.timeText(res.myMinutes), 15f, PURPLE).apply { maxLines = 1 })
        if (res.among == "creators") right.addView(cashLine(ctx, res.myEarned), Tf.ll(t = 4f))
        box.addView(right, Tf.ll(l = 8f))
        box.contentDescription = "Your rank " + (res.myRank?.toString() ?: "not known") + ", " + TopRank.timeText(res.myMinutes) + " this week"
        return box
    }

    // ── 4 … 30: place · photo · name · talk time on the right ──
    private fun rowView(ctx: Context, r: TopRank.Row): View {
        val row = Tf.row(ctx).apply {
            setPadding(Ui.dpi(20f), Ui.dpi(12f), Ui.dpi(20f), Ui.dpi(12f))
            background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(Ui.c("#14000000")), null, Color.WHITE.toDrawable())
            setOnClickListener { if (Showcase.isShow(r.p)) home.say(Showcase.SAY) else sheets.person(r.p) }
        }
        row.addView(Tf.t(ctx, "${r.rank}", 16f, INK).apply { maxLines = 1 }, Tf.ll(Ui.dpi(30f), Tf.W))
        val full = HomeRules.photoOf(r.p)
        val phWrap = FrameLayout(ctx).apply { clipChildren = false }
        phWrap.addView(RectPhoto(ctx, Ui.dp(999f)).apply { set(listOf(HomeRules.listPhoto(r.p, full), full)) }, LayoutParams(Ui.dpi(52f), Ui.dpi(52f)))
        if (HomeRules.isOnline(r.p)) phWrap.addView(View(ctx).apply { background = Tf.circle(Ui.c("#1A9A50"), 2f, Color.WHITE) },
            LayoutParams(Ui.dpi(13f), Ui.dpi(13f), Gravity.END or Gravity.BOTTOM))
        row.addView(phWrap, Tf.ll(Ui.dpi(52f), Ui.dpi(52f), r = 16f))
        val age = HomeRules.ageOf(r.p)
        row.addView(Tf.t(ctx, "${HomeRules.firstName(r.p).ifEmpty { "Creator" }}${if (age != null) ", $age" else ""}", 16f, INK).apply {
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        }, Tf.ll(0, Tf.W, 1f))
        val right = Tf.col(ctx, Gravity.END)
        right.addView(Tf.t(ctx, TopRank.timeText(r.minutes), 15f, INK).apply { maxLines = 1 })
        right.addView(cashLine(ctx, r.earned), Tf.ll(t = 4f))
        row.addView(right, Tf.ll(l = 10f))
        row.contentDescription = "Number ${r.rank}, ${HomeRules.firstName(r.p)}, ${TopRank.timeText(r.minutes)}, earned ${TopRank.rupees(r.earned)} this week"
        return row
    }

    // ── the cash earned this week: a green note and the rupees (owner, 16 Dec 2026) ──
    private val CASH = Ui.c("#14874A")
    /** on the podium: a green pill, a white note and "₹3,720" */
    private fun cashPill(ctx: Context, rs: Int): View {
        val r = Tf.row(ctx, Gravity.CENTER).apply {
            background = Tf.box(Ui.c("#1FA35C"), 14f, 1f, Ui.c("#7BE0A6"))
            setPadding(Ui.dpi(9f), Ui.dpi(4f), Ui.dpi(11f), Ui.dpi(4f))
        }
        r.addView(ImageView(ctx).apply { setImageDrawable(Tf.lu(Lu.Banknote, Color.WHITE, 16f, 2f)) }, Tf.ll(Ui.dpi(16f), Ui.dpi(16f), r = 5f))
        r.addView(Tf.t(ctx, TopRank.rupees(rs), 12.5f, Color.WHITE).apply { maxLines = 1 })
        return r
    }
    /** in the white list: a green note and "₹1,440" in green */
    private fun cashLine(ctx: Context, rs: Int): View {
        val r = Tf.row(ctx, Gravity.CENTER_VERTICAL or Gravity.END)
        r.addView(ImageView(ctx).apply { setImageDrawable(Tf.lu(Lu.Banknote, CASH, 15f, 2f)) }, Tf.ll(Ui.dpi(15f), Ui.dpi(15f), r = 4f))
        r.addView(Tf.t(ctx, TopRank.rupees(rs), 13f, CASH).apply { maxLines = 1 })
        return r
    }
}

/**
 * One podium block (owner, 1 Dec picture): a light top face drawn in perspective (slanted on its outer side —
 * both sides for the middle one), a lavender front, and on the front a medal on a purple V ribbon.
 */
@SuppressLint("ViewConstructor")
class PodiumBlock(ctx: Context, private val rank: Int, private val frontPx: Float) : View(ctx) {
    companion object { const val TOP_DP = 14f }
    private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val path = android.graphics.Path()
    private val m = TopCreatorsPage.metal(rank)
    override fun onDraw(c: android.graphics.Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val tf = Ui.dp(TOP_DP); val ins = Ui.dp(12f)
        val insL = if (rank == 3) 0f else ins          // 2 (left): slanted on the left · 1: both · 3 (right): on the right
        val insR = if (rank == 2) 0f else ins
        // top face
        p.style = android.graphics.Paint.Style.FILL
        p.color = Ui.c("#C7BAFF")
        path.reset(); path.moveTo(insL, 0f); path.lineTo(w - insR, 0f); path.lineTo(w, tf); path.lineTo(0f, tf); path.close()
        c.drawPath(path, p)
        // front
        p.color = if (rank == 1) Ui.c("#B3A2FF") else Ui.c("#AC99FF")
        c.drawRect(0f, tf, w, h, p)
        // a faint shade where a lower block meets the middle one
        if (rank != 1) {
            p.color = Color.argb(26, 51, 36, 118)
            if (rank == 2) c.drawRect(w - Ui.dp(3f), tf, w, h, p) else c.drawRect(0f, tf, Ui.dp(3f), h, p)
        }
        // the medal and its ribbon
        val d = Ui.dp(if (rank == 1) 60f else 52f)
        val cx = w / 2f
        val my = tf + Ui.dp(22f) + d / 2f
        val a = d * 0.62f; val b = d * 0.20f
        val ribTop = tf; val ribBot = my - d * 0.36f
        p.color = Ui.c("#896EFF")
        path.reset(); path.moveTo(cx - a, ribTop); path.lineTo(cx - a + d * 0.42f, ribTop); path.lineTo(cx + b, ribBot); path.lineTo(cx - b, ribBot); path.close()
        c.drawPath(path, p)
        p.color = Ui.c("#7859FF")
        path.reset(); path.moveTo(cx + a, ribTop); path.lineTo(cx + a - d * 0.42f, ribTop); path.lineTo(cx - b, ribBot); path.lineTo(cx + b, ribBot); path.close()
        c.drawPath(path, p)
        // the small loop the medal hangs from
        p.color = m[1]
        val lw = d * 0.28f; val lh = d * 0.14f
        c.drawRoundRect(cx - lw / 2f, ribBot - lh * 0.4f, cx + lw / 2f, ribBot + lh, lh / 2f, lh / 2f, p)
        // the medal: dark edge, main colour, a light inner ring, the number
        c.drawCircle(cx, my, d / 2f, p)
        p.color = m[0]; c.drawCircle(cx, my, d / 2f - Ui.dp(3f), p)
        p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = Ui.dp(2f); p.color = m[2]
        c.drawCircle(cx, my, d / 2f - Ui.dp(8f), p)
        // a soft shine on the upper left
        p.strokeWidth = Ui.dp(2.5f); p.strokeCap = android.graphics.Paint.Cap.ROUND; p.color = Color.argb(150, 255, 255, 255)
        val rr = d / 2f - Ui.dp(12f)
        c.drawArc(cx - rr, my - rr, cx + rr, my + rr, 200f, 55f, false, p)
        p.style = android.graphics.Paint.Style.FILL
        p.typeface = Ui.bold; p.textAlign = android.graphics.Paint.Align.CENTER; p.textSize = d * 0.5f
        p.color = m[1]
        val base = my - (p.descent() + p.ascent()) / 2f
        c.drawText("$rank", cx + Ui.dp(1f), base + Ui.dp(1.2f), p)
        p.color = Color.WHITE
        c.drawText("$rank", cx, base, p)
    }
}

/** The small rank badge over a podium photo (owner, 1 Dec picture): a round metal badge with two ribbon tails. */
@SuppressLint("ViewConstructor")
class RankBadge(ctx: Context, private val rank: Int) : View(ctx) {
    private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val path = android.graphics.Path()
    private val m = TopCreatorsPage.metal(rank)
    override fun onDraw(c: android.graphics.Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val r = w / 2f; val cy = r
        // two tails below the badge
        p.style = android.graphics.Paint.Style.FILL; p.color = m[1]
        path.reset(); path.moveTo(w * 0.22f, cy); path.lineTo(w * 0.48f, cy); path.lineTo(w * 0.38f, h); path.lineTo(w * 0.27f, h - Ui.dp(3f)); path.lineTo(w * 0.12f, h); path.close()
        c.drawPath(path, p)
        path.reset(); path.moveTo(w * 0.52f, cy); path.lineTo(w * 0.78f, cy); path.lineTo(w * 0.88f, h); path.lineTo(w * 0.73f, h - Ui.dp(3f)); path.lineTo(w * 0.62f, h); path.close()
        c.drawPath(path, p)
        // the badge: white edge, metal inside, the number
        p.color = Color.WHITE; c.drawCircle(r, cy, r, p)
        p.color = m[0]; c.drawCircle(r, cy, r - Ui.dp(1.6f), p)
        p.typeface = Ui.bold; p.textAlign = android.graphics.Paint.Align.CENTER; p.textSize = r * 1.05f
        p.color = when (rank) { 1 -> Ui.c("#7A4A00"); 2 -> Ui.c("#5C6472"); else -> Color.WHITE }
        c.drawText("$rank", r, cy - (p.descent() + p.ascent()) / 2f, p)
    }
}

/**
 * The Weekly Top card's doodles (owner, 20 Nov: crowns, hearts and rings behind the first three, a clean premium
 * look): a quiet, even pattern — crowns (every fourth one gold), hearts, rings and four-point sparkles — in
 * see-through white over the purple, each a little turned. Drawn inside the card's rounded corners.
 */
class CrownDoodles(private val radiusDp: Float) : android.graphics.drawable.Drawable() {
    private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { strokeJoin = android.graphics.Paint.Join.ROUND; strokeCap = android.graphics.Paint.Cap.ROUND }
    private val clip = android.graphics.Path()
    private val shape = android.graphics.Path()
    private val box = android.graphics.RectF()
    override fun draw(c: android.graphics.Canvas) {
        val b = bounds; if (b.isEmpty) return
        c.withSavedCanvas {
            box.set(b); clip.reset(); clip.addRoundRect(box, Ui.dp(radiusDp), Ui.dp(radiusDp), android.graphics.Path.Direction.CW)
            c.clipPath(clip)
            val cell = Ui.dp(44f)
            val cols = (b.width() / cell).toInt() + 2; val rows = (b.height() / cell).toInt() + 2
            for (j in 0 until rows) for (i in 0 until cols) {
                val k = (i * 7 + j * 13 + i * j * 3) and 0x7fffffff
                // offset every other row, a little jitter inside the cell
                val x = b.left + (i + if (j % 2 == 1) 0.5f else 0f) * cell + ((k % 9) - 4) * Ui.dp(1.2f)
                val y = b.top + (j + 0.5f) * cell + (((k / 9) % 9) - 4) * Ui.dp(1.2f)
                val turn = (((k / 81) % 7) - 3) * 6f
                val size = Ui.dp(11f + (k % 4) * 1.5f)
                c.withSave { c.translate(x, y); c.rotate(turn)
                when (k % 5) {
                    0, 3 -> crown(c, size, if ((i + j) % 4 == 0) android.graphics.Color.argb(78, 245, 197, 66) else android.graphics.Color.argb(40, 255, 255, 255))
                    1 -> heart(c, size * 0.9f, android.graphics.Color.argb(36, 255, 182, 222))
                    2 -> ring(c, size * 0.45f, android.graphics.Color.argb(34, 255, 255, 255))
                    else -> sparkle(c, size * 0.55f, android.graphics.Color.argb(46, 255, 255, 255))
                }
                }
            }
        }
    }
    private fun crown(c: android.graphics.Canvas, s: Float, col: Int) {
        p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = Ui.dp(1.4f); p.color = col
        val w = s; val h = s * 0.72f
        shape.reset()
        shape.moveTo(-w / 2f, h / 2f); shape.lineTo(-w / 2f, -h / 4f); shape.lineTo(-w / 4f, h / 8f); shape.lineTo(0f, -h / 2f)
        shape.lineTo(w / 4f, h / 8f); shape.lineTo(w / 2f, -h / 4f); shape.lineTo(w / 2f, h / 2f); shape.close()
        c.drawPath(shape, p)
        p.style = android.graphics.Paint.Style.FILL
        c.drawCircle(0f, -h / 2f - Ui.dp(1.5f), Ui.dp(1.4f), p)
        c.drawCircle(-w / 2f, -h / 4f - Ui.dp(1.5f), Ui.dp(1.2f), p)
        c.drawCircle(w / 2f, -h / 4f - Ui.dp(1.5f), Ui.dp(1.2f), p)
    }
    private fun heart(c: android.graphics.Canvas, s: Float, col: Int) {
        p.style = android.graphics.Paint.Style.FILL; p.color = col
        val h = s
        shape.reset()
        shape.moveTo(0f, h * 0.35f)
        shape.cubicTo(-h * 0.55f, -h * 0.05f, -h * 0.35f, -h * 0.55f, 0f, -h * 0.25f)
        shape.cubicTo(h * 0.35f, -h * 0.55f, h * 0.55f, -h * 0.05f, 0f, h * 0.35f)
        shape.close()
        c.drawPath(shape, p)
    }
    private fun ring(c: android.graphics.Canvas, r: Float, col: Int) {
        p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = Ui.dp(1.4f); p.color = col
        c.drawCircle(0f, 0f, r, p)
    }
    private fun sparkle(c: android.graphics.Canvas, r: Float, col: Int) {
        p.style = android.graphics.Paint.Style.FILL; p.color = col
        val q = r * 0.28f
        shape.reset()
        shape.moveTo(0f, -r); shape.quadTo(q, -q, r, 0f); shape.quadTo(q, q, 0f, r); shape.quadTo(-q, q, -r, 0f); shape.quadTo(-q, -q, 0f, -r); shape.close()
        c.drawPath(shape, p)
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}
