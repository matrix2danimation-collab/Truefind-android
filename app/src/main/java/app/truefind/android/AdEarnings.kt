package app.truefind.android

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.max

/**
 * Control Center → Earnings (owner, 9 Dec 2026): the owner's own money, in simple English.
 *  - Safe to take out: what the bank should hold (worked out from the app's records, the bank is not connected),
 *    minus what in it is not his (GST, TDS, creators, Live fund, bills, a part of the unused coins)
 *  - for a period: sales, where every ₹ went, profit, pack sales, income by source, creators, people, a chart
 *  - his book: type the real bank balance, note money that left the bank; settings; PDF; refreshes every 30 s
 */
class AdEarnings(a: AdminScreen) : AdTab(a) {
    private val main = Handler(Looper.getMainLooper())
    private var period = "month"
    private val load = AdLoad(this, "adminOps", { JSONObject().put("action", "earnings").put("period", period) }) { render() }
    private var visible = true
    private var sel = -1
    private val poll = object : Runnable { override fun run() { if (alive && visible) load.load(); main.postDelayed(this, 30_000) } }

    override fun build() { render(); load.load(); main.postDelayed(poll, 30_000) }
    override fun onVisible(v: Boolean) { visible = v }
    override fun destroy() { super.destroy(); main.removeCallbacksAndMessages(null) }

    private fun rs(v: Double) = AF.money2(v)
    private fun periodWord() = when (period) { "today" -> "today"; "week" -> "in the last 7 days"; "month" -> "this month"; else -> "since the start" }

    private fun render() {
        if (!alive) return
        root.removeAllViews()
        root.addView(AU.filters(ctx, listOf(Triple("today", "Today", 0), Triple("week", "7 days", 0), Triple("month", "This month", 0), Triple("all", "All time", 0)), period) {
            period = it; sel = -1; render(); load.load()
        })
        root.addView(AU.errorLine(ctx, load.error) { load.load() })
        val d = load.data
        if (load.loading && d == null) { root.addView(AU.loading(ctx)); return }
        if (d == null) return
        val p = AF.o(d, "period")
        val m = AF.o(d, "money")

        root.addView(safeCard(m), AU.lp(-1, -2, t = 12f))

        // ── the period ──
        root.addView(AU.section(ctx, "Sales and profit · ${periodWord()}", AU.t(ctx, "updates every 30 s", 11.5f, AK.faint)))
        val g = AdGrid(ctx, 150f, 10f)
        val prev = AF.o(d, "prev")
        g.addView(bigStat(AdIc.ReceiptText, "Sales", rs(AF.n(p, "sales")), "${AF.nf(AF.n(p, "purchases"))} packs bought", prev?.let { AF.n(p, "sales") to AF.n(it, "sales") }))
        val profit = AF.n(p, "profit")
        g.addView(bigStat(AdIc.Coins, if (profit < 0) "Your loss" else "Your profit", rs(profit), "After GST, Google, creators, bills, Live fund",
            prev?.let { profit to AF.n(it, "profit") }, if (profit < 0) AK.red else AK.green))
        root.addView(g)
        root.addView(flowCard(p), AU.lp(-1, -2, t = 10f))

        // ── packs ──
        root.addView(AU.section(ctx, "Packs sold · ${periodWord()}"))
        root.addView(packsCard(AF.list(d, "packs"), p))

        // ── by source ──
        root.addView(AU.section(ctx, "Where the coins were used · ${periodWord()}"))
        root.addView(sourcesCard(d, p))

        // ── creators ──
        root.addView(AU.section(ctx, "Creators' money"))
        root.addView(creatorsCard(AF.o(d, "creators")))

        // ── people ──
        root.addView(AU.section(ctx, "People · ${periodWord()}"))
        root.addView(peopleGrid(AF.o(d, "people")))

        // ── chart ──
        val days = AF.list(d, "days")
        if (days.size > 1) {
            root.addView(AU.section(ctx, "Day by day"))
            root.addView(AU.card(ctx).apply { addView(dayChart(days)) })
        }

        // ── book, settings, PDF ──
        root.addView(AU.section(ctx, "Your notes"))
        root.addView(bookCard(m))
        root.addView(AU.section(ctx, "How it is worked out"))
        root.addView(howCard(d))
        root.addView(AU.btn(ctx, "Download PDF", "dark", false, AdIc.Download, 16f) { pdf(d) }, AU.lp(-1, -2, t = 14f, b = 8f))
    }

    // ═════════════ Safe to take out ═════════════
    private fun safeCard(m: JSONObject?): LinearLayout {
        val ny = AF.o(m, "not_yours")
        val safe = AF.n(m, "safe")
        val c = AU.col(ctx).apply {
            background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(Ui.c("#2A1B7A"), Ui.c("#4A2FC5"), Ui.c("#6C4BFF"))).apply { cornerRadius = Ui.dp(18f) }
            setPadding(Ui.dpi(16f), Ui.dpi(16f), Ui.dpi(16f), Ui.dpi(14f))
        }
        val head = AU.row(ctx)
        head.addView(AU.icon(ctx, AdIc.Wallet, Ui.c("#C9BDFF"), 16f))
        head.addView(AU.t(ctx, "Safe to take out", 13f, Ui.c("#E4DDFF"), true), AU.lp(0, -2, 1f, l = 6f))
        c.addView(head)
        c.addView(AU.t(ctx, rs(safe), 34f, if (safe < 0) Ui.c("#FFB4B4") else Ui.c("#7CF0B0"), true), AU.lp(-1, -2, t = 4f))
        c.addView(AU.t(ctx, if (safe < 0) "Don't take money out now: the bank should hold less than what you owe."
            else "This is really yours. You can take this much out of your bank.", 12.5f, Ui.c("#D9D1FF"), false, 17f), AU.lp(-1, -2, t = 2f))

        val box = AU.col(ctx).apply { background = Tf.box(Ui.c("#22FFFFFF"), 14f); setPadding(Ui.dpi(12f), Ui.dpi(10f), Ui.dpi(12f), Ui.dpi(10f)) }
        fun line(label: String, v: Double, minus: Boolean, strong: Boolean = false, hint: String? = null) {
            val r = AU.row(ctx, Gravity.TOP)
            val col = AU.col(ctx)
            col.addView(AU.t(ctx, label, 13f, if (strong) android.graphics.Color.WHITE else Ui.c("#E4DDFF"), strong))
            if (hint != null) col.addView(AU.t(ctx, hint, 11f, Ui.c("#B8ACF5"), false, 15f))
            r.addView(col, AU.lp(0, -2, 1f, r = 8f))
            r.addView(AU.t(ctx, (if (minus && v > 0) "− " else "") + rs(v), 13.5f, android.graphics.Color.WHITE, true))
            box.addView(r, AU.lp(-1, -2, t = 6f))
        }
        val bankSet = AF.o(m, "bank_set")
        line("Should be in your bank", AF.n(m, "expected_bank"), false, true,
            if (bankSet == null) "From all sales so far, as Google sends them" else "From the ${rs(AF.n(bankSet, "amount"))} you typed ${AF.fmt(AF.s(bankSet, "at"))}")
        box.addView(AU.t(ctx, "Not yours (still in the bank):", 11.5f, Ui.c("#B8ACF5"), true), AU.lp(-1, -2, t = 10f))
        line("GST to pay the government", AF.n(ny, "gst"), true)
        if (AF.n(ny, "tds") > 0) line("TDS to pay the government", AF.n(ny, "tds"), true)
        line("Creators (earned, not paid yet)", AF.n(ny, "creators"), true)
        line("Live fund (for free viewers)", AF.n(ny, "live_fund"), true)
        line("Bills not paid yet (estimate)", AF.n(ny, "bills"), true, hint = "Agora, Cloudflare, Supabase")
        line("Kept for coins not used yet", AF.n(ny, "hold"), true, hint = "${AF.nf(AF.n(AF.o(load.data, "settings"), "hold_pct"))}% of their value: creators get paid when they are used")
        val sep = View(ctx).apply { setBackgroundColor(Ui.c("#33FFFFFF")) }
        box.addView(sep, AU.lp(-1, Ui.dpi(1f), t = 8f))
        line("Safe to take out", safe, false, true)
        c.addView(box, AU.lp(-1, -2, t = 12f))

        val setBtn = AU.btn(ctx, "Set my bank balance", "light", true) { askBank() }
        val outBtn = AU.btn(ctx, "Note money out", "light", true) { askOut() }
        c.addView(AU.btnRow(ctx, 10f, true, setBtn, outBtn), AU.lp(-1, -2, t = 12f))
        val since = AF.o(m, "since_bank")
        val foot = if (bankSet == null) "Your bank is not connected to the app. Check your bank once and tap \"Set my bank balance\" — from then on this follows every sale and payout by itself."
            else "Since then: +${rs(AF.n(since, "google_in"))} from Google, −${rs(AF.n(since, "payouts"))} paid to creators, −${rs(AF.n(since, "out"))} other money out."
        c.addView(AU.t(ctx, foot, 11.5f, Ui.c("#C9BDFF"), false, 16f), AU.lp(-1, -2, t = 10f))
        return c
    }

    private fun bigStat(icon: String, label: String, value: String, note: String, cmp: Pair<Double, Double>?, color: Int = AK.ink): LinearLayout {
        val c = AU.card(ctx, 12f)
        val h = AU.row(ctx)
        h.addView(AU.icon(ctx, icon, AK.purple, 14f))
        h.addView(AU.t(ctx, label, 12f, AK.sub, true), AU.lp(0, -2, 1f, l = 6f))
        c.addView(h)
        c.addView(AU.t(ctx, value, 22f, color, true), AU.lp(-1, -2, t = 6f))
        c.addView(AU.t(ctx, note, 11.5f, AK.faint, false, 15f), AU.lp(-1, -2, t = 2f))
        if (cmp != null && period != "all") {
            val (now, before) = cmp
            val diff = now - before
            val word = when (period) { "today" -> "yesterday"; "week" -> "the 7 days before"; else -> "last month" }
            val txt = if (abs(diff) < 0.005) "Same as $word" else "${if (diff > 0) "▲" else "▼"} ${rs(abs(diff))} vs $word"
            c.addView(AU.t(ctx, txt, 11.5f, if (abs(diff) < 0.005) AK.faint else if (diff > 0) AK.green else AK.red, true), AU.lp(-1, -2, t = 4f))
        }
        return c
    }

    // ═════════════ where every ₹ went ═════════════
    private val PARTS = listOf(
        Triple("gst", "GST (government)", Ui.c("#F59E0B")), Triple("google", "Google Play fee", Ui.c("#3B82F6")),
        Triple("creators", "Creators earned", Ui.c("#EC4899")), Triple("live_fund", "Live fund", Ui.c("#14B8A6")),
        Triple("agora", "Agora (calls)", Ui.c("#8B5CF6")), Triple("supabase", "Supabase (server)", Ui.c("#64748B")),
    )

    private fun flowCard(p: JSONObject?): LinearLayout {
        val c = AU.card(ctx)
        val sales = AF.n(p, "sales")
        val profit = AF.n(p, "profit")
        c.addView(AU.t(ctx, "Where every rupee of sales went", 14f, AK.ink, true))
        val parts = PARTS.map { Triple(it.second, AF.n(p, it.first), it.third) } + Triple(if (profit < 0) "Loss" else "Your profit", profit, if (profit < 0) AK.red else Ui.c("#16A34A"))
        if (sales > 0) c.addView(SplitBar(ctx, parts.map { max(0.0, it.second) to it.third }), AU.lp(-1, Ui.dpi(14f), t = 10f))
        else c.addView(AU.t(ctx, "No sales ${periodWord()} yet. Costs below are still counted.", 12.5f, AK.sub), AU.lp(-1, -2, t = 6f))
        fun row(label: String, v: Double, color: Int?, minus: Boolean, strong: Boolean = false) {
            val r = AU.row(ctx)
            if (color != null) r.addView(View(ctx).apply { background = Tf.box(color, 3f) }, LinearLayout.LayoutParams(Ui.dpi(10f), Ui.dpi(10f)))
            r.addView(AU.t(ctx, label, 13f, if (strong) AK.ink else AK.sub, strong), AU.lp(0, -2, 1f, l = if (color != null) 8f else 0f))
            if (sales > 0 && color != null) r.addView(AU.t(ctx, "${AF.loc(max(0.0, v) / sales * 100, 1)}%", 11.5f, AK.faint), AU.lp(-2, -2, r = 10f))
            r.addView(AU.t(ctx, (if (minus && v > 0) "− " else "") + rs(v), 13.5f, if (strong && v < 0) AK.red else AK.ink, true))
            c.addView(r, AU.lp(-1, -2, t = 8f))
        }
        row("Sales (what people paid)", sales, null, false, true)
        row(PARTS[0].second, AF.n(p, "gst"), PARTS[0].third, true)
        row(PARTS[1].second, AF.n(p, "google"), PARTS[1].third, true)
        c.addView(AU.note(ctx, "Reaches your bank: ${rs(AF.n(p, "bank_in"))} · after GST: ${rs(AF.n(p, "in_hand"))}", AK.soft, AK.sub, 12f), AU.lp(-1, -2, t = 8f))
        for (part in PARTS.drop(2)) row(part.second, AF.n(p, part.first), part.third, true)
        c.addView(View(ctx).apply { setBackgroundColor(AK.line) }, AU.lp(-1, Ui.dpi(1f), t = 10f))
        row(if (profit < 0) "Loss" else "Your profit", profit, if (profit < 0) AK.red else Ui.c("#16A34A"), false, true)
        val extra = ArrayList<String>()
        if (AF.n(p, "refunds") > 0) extra.add("${AF.nf(AF.n(p, "refunds"))} purchase${if (AF.n(p, "refunds") > 1) "s" else ""} refunded by Google (${rs(AF.n(p, "refunded_inr"))}) — not counted in sales.")
        if (AF.n(p, "cloudflare_from_fund") > 0) extra.add("Cloudflare for lives: ${rs(AF.n(p, "cloudflare_from_fund"))}, paid from the Live fund.")
        if (AF.n(p, "payouts_paid") > 0) extra.add("Paid to creators' UPI ${periodWord()}: ${rs(AF.n(p, "payouts_paid"))} (${AF.nf(AF.n(p, "payouts_count"))}).")
        if (extra.isNotEmpty()) c.addView(AU.t(ctx, extra.joinToString("\n"), 12f, AK.faint, false, 17f), AU.lp(-1, -2, t = 8f))
        return c
    }

    /** a bar split into coloured parts */
    @SuppressLint("ViewConstructor")
    private class SplitBar(ctx: Context, private val parts: List<Pair<Double, Int>>) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val outlinePath = android.graphics.Path()
        private val drawBounds = android.graphics.RectF()
        override fun onDraw(c: Canvas) {
            val total = parts.sumOf { it.first }
            if (total <= 0) return
            val w = width.toFloat(); val h = height.toFloat(); val rad = h / 2
            c.withSavedCanvas {
                val path = outlinePath.apply { rewind(); addRoundRect(drawBounds.also { bounds -> bounds.set(0f, 0f, w, h) }, rad, rad, android.graphics.Path.Direction.CW) }
                c.clipPath(path)
                var x = 0f
                for ((v, color) in parts) {
                    if (v <= 0) continue
                    val pw = (v / total * w).toFloat()
                    p.color = color; c.drawRect(x, 0f, x + pw, h, p)
                    x += pw
                }
            }
        }
    }

    // ═════════════ packs ═════════════
    private fun packsCard(packs: List<JSONObject>, p: JSONObject?): LinearLayout {
        val c = AU.card(ctx)
        if (packs.isEmpty()) { c.addView(AU.t(ctx, "No packs bought ${periodWord()}.", 13f, AK.sub)); return c }
        val head = AU.row(ctx)
        head.addView(AU.t(ctx, "Pack", 11.5f, AK.faint, true), AU.lp(0, -2, 1f))
        head.addView(AU.t(ctx, "Sold", 11.5f, AK.faint, true).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(Ui.dpi(52f), -2))
        head.addView(AU.t(ctx, "Money", 11.5f, AK.faint, true).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(Ui.dpi(96f), -2))
        c.addView(head)
        for (pk in packs) {
            val r = AU.row(ctx)
            val col = AU.col(ctx)
            col.addView(AU.t(ctx, AF.s(pk, "name"), 13.5f, AK.ink, true))
            val sub = ArrayList<String>()
            if (AF.s(pk, "app") == "secret") sub.add("Reconnect")
            if (AF.n(pk, "refunds") > 0) sub.add("${AF.nf(AF.n(pk, "refunds"))} refunded")
            if (sub.isNotEmpty()) col.addView(AU.t(ctx, sub.joinToString(" · "), 11.5f, if (AF.n(pk, "refunds") > 0) AK.red else AK.faint))
            r.addView(col, AU.lp(0, -2, 1f))
            r.addView(AU.t(ctx, "× ${AF.nf(AF.n(pk, "count"))}", 13f, AK.sub).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(Ui.dpi(52f), -2))
            r.addView(AU.t(ctx, rs(AF.n(pk, "inr")), 13.5f, AK.ink, true).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(Ui.dpi(96f), -2))
            c.addView(r, AU.lp(-1, -2, t = 10f))
        }
        c.addView(View(ctx).apply { setBackgroundColor(AK.line) }, AU.lp(-1, Ui.dpi(1f), t = 10f))
        val tot = AU.row(ctx)
        tot.addView(AU.t(ctx, "Total", 13.5f, AK.ink, true), AU.lp(0, -2, 1f))
        tot.addView(AU.t(ctx, "× ${AF.nf(AF.n(p, "purchases"))}", 13f, AK.sub).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(Ui.dpi(52f), -2))
        tot.addView(AU.t(ctx, rs(AF.n(p, "sales")), 13.5f, AK.ink, true).apply { gravity = Gravity.END }, LinearLayout.LayoutParams(Ui.dpi(96f), -2))
        c.addView(tot, AU.lp(-1, -2, t = 8f))
        return c
    }

    // ═════════════ by source ═════════════
    private fun sourcesCard(d: JSONObject, p: JSONObject?): LinearLayout {
        val c = AU.card(ctx)
        val rows = AF.list(d, "by_source").filter { AF.n(it, "coins") > 0 || AF.n(it, "creator") != 0.0 }
        c.addView(AU.t(ctx, "1 coin = ${rs(AF.n(d, "rs_per_coin"))} paid · ${rs(AF.n(d, "net_per_coin"))} after GST and Google", 12f, AK.sub), AU.lp(-1, -2, b = 4f))
        if (rows.isEmpty()) c.addView(AU.t(ctx, "No coins used ${periodWord()}.", 13f, AK.sub), AU.lp(-1, -2, t = 6f))
        rows.forEachIndexed { i, s ->
            if (i > 0) c.addView(View(ctx).apply { setBackgroundColor(AK.line) }, AU.lp(-1, Ui.dpi(1f), t = 10f))
            val key = AF.s(s, "key")
            val icon = when (key) { "voice" -> AdIc.Phone; "video" -> AdIc.Video; "live" -> AdIc.Radio; "chat" -> AdIc.MessageCircle; "games" -> AdIc.Play
                "expert" -> AdIc.Headphones; "shop" -> AdIc.Crown; else -> AdIc.Sparkles }
            val head = AU.row(ctx)
            head.addView(AU.tile(ctx, icon, AK.tint, AK.deep, 30f, 9f, 15f))
            val col = AU.col(ctx)
            col.addView(AU.t(ctx, AF.s(s, "label"), 13.5f, AK.ink, true))
            val sub = if (key == "voice" || key == "video") "${AF.nf(AF.n(s, "calls"))} calls · ${AF.nf(AF.n(s, "minutes"))} min · ${AF.nf(AF.n(s, "coins"))} coins"
                else "${AF.nf(AF.n(s, "coins"))} coins"
            col.addView(AU.t(ctx, sub, 11.5f, AK.faint))
            head.addView(col, AU.lp(0, -2, 1f, l = 10f))
            c.addView(head, AU.lp(-1, -2, t = 10f))
            val grid = AU.row(ctx, Gravity.TOP)
            fun cell(label: String, v: Double, color: Int) = AU.col(ctx).apply {
                addView(AU.t(ctx, label, 10.5f, AK.faint, true))
                addView(AU.t(ctx, rs(v), 12.5f, color, true))
            }
            grid.addView(cell("PAID", AF.n(s, "paid"), AK.ink), AU.lp(0, -2, 1f))
            grid.addView(cell("CREATOR", AF.n(s, "creator"), AK.ink), AU.lp(0, -2, 1f))
            if (AF.n(s, "fund") > 0) grid.addView(cell("LIVE FUND", AF.n(s, "fund"), AK.ink), AU.lp(0, -2, 1f))
            val kept = AF.n(s, "kept")
            grid.addView(cell("YOU KEPT", kept, if (kept < 0) AK.red else AK.green), AU.lp(0, -2, 1f))
            c.addView(grid, AU.lp(-1, -2, t = 6f, l = 40f))
        }
        val free = AF.n(p, "free_coins")
        c.addView(AU.t(ctx, "\"You kept\" is after GST and Google, before Agora and Supabase." +
            (if (free > 0) " Free coins given ${periodWord()} (daily coins, invites): ${AF.nf(free)}." else ""), 11.5f, AK.faint, false, 16f), AU.lp(-1, -2, t = 10f))
        return c
    }

    // ═════════════ creators ═════════════
    private fun creatorsCard(cr: JSONObject?): LinearLayout {
        val c = AU.card(ctx)
        fun kv(label: String, v: String, color: Int = AK.ink) = c.addView(AU.kvView(ctx, label, AU.t(ctx, v, 13.5f, color, true)), AU.lp(-1, -2, t = 6f))
        kv("Earned in all", rs(AF.n(cr, "earned_all")))
        kv("Paid to their UPI (withdrawn)", rs(AF.n(cr, "withdrawn")))
        val pc = AF.n(cr, "pending_count")
        kv("Withdraw requests waiting", if (pc > 0) "${AF.nf(pc)} · ${rs(AF.n(cr, "pending_inr"))}" else "None", if (pc > 0) AK.amber else AK.ink)
        kv("Still to pay them", rs(AF.n(cr, "owed")), AK.deep)
        if (AF.n(cr, "in_card") > 0) c.addView(AU.t(ctx, "${rs(AF.n(cr, "in_card"))} of it is still in their earnings card (not collected yet).", 11.5f, AK.faint), AU.lp(-1, -2, t = 4f))
        c.addView(AU.note(ctx, "${periodWord().replaceFirstChar { it.uppercase() }}: they earned ${rs(AF.n(cr, "earned_period"))} · you paid ${rs(AF.n(cr, "withdrawn_period"))}", AK.soft, AK.sub, 12f), AU.lp(-1, -2, t = 10f))
        val top = AF.list(cr, "top")
        if (top.isNotEmpty()) {
            c.addView(AU.t(ctx, "Earned most ${periodWord()}", 12f, AK.faint, true), AU.lp(-1, -2, t = 12f))
            top.forEachIndexed { i, t ->
                val right = AU.t(ctx, rs(AF.n(t, "earned")), 13.5f, AK.ink, true)
                c.addView(AU.person(ctx, src, JSONObject().put("full_name", AF.s(t, "name").ifEmpty { "Creator" }).put("profile_picture", AF.s(t, "photo")), 34f, "#${i + 1}",
                    { a.openMember(AF.s(t, "user_id")) }, right), AU.lp(-1, -2, t = 8f))
            }
        }
        if (pc > 0) c.addView(AU.link(ctx, "Open Payouts to pay them →") { a.setTab("payouts") }, AU.lp(-2, -2, t = 10f))
        return c
    }

    // ═════════════ people ═════════════
    private fun peopleGrid(pp: JSONObject?): View {
        val g = AdGrid(ctx, 140f, 10f)
        fun stat(label: String, v: String, note: String? = null) = AU.card(ctx, 12f).apply {
            addView(AU.t(ctx, label, 12f, AK.sub, true))
            addView(AU.t(ctx, v, 20f, AK.ink, true), AU.lp(-1, -2, t = 4f))
            if (note != null) addView(AU.t(ctx, note, 11f, AK.faint, false, 15f), AU.lp(-1, -2, t = 2f))
        }
        g.addView(stat("New members", AF.nf(AF.n(pp, "new"))))
        g.addView(stat("Used the app", AF.nf(AF.n(pp, "active"))))
        g.addView(stat("Paid money", AF.nf(AF.n(pp, "buyers")), "${AF.loc(AF.n(pp, "paying_pct"), 1)}% of those who used the app"))
        g.addView(stat("Paid for the first time", AF.nf(AF.n(pp, "first_buyers"))))
        g.addView(stat("Bought again", AF.nf(AF.n(pp, "repeat_buyers"))))
        g.addView(stat("Average per payer", rs(AF.n(pp, "avg_per_buyer"))))
        return g
    }

    // ═════════════ chart ═════════════
    private fun shortDay(d: String): String {
        val p = d.split("-")
        val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        return "${p.getOrNull(2)?.toIntOrNull() ?: ""} ${months.getOrElse((p.getOrNull(1)?.toIntOrNull() ?: 0) - 1) { "" }}"
    }
    private fun dayChart(rows: List<JSONObject>): LinearLayout {
        val c = AU.col(ctx)
        val head = AU.t(ctx, "Tap a bar for that day", 12.5f, AK.sub).apply { minHeight = Ui.dpi(18f) }
        c.addView(head, AU.lp(-1, -2, b = 8f))
        fun show(i: Int) {
            val h = rows.getOrNull(i) ?: return
            head.showLabel(R.string.label_ad_earnings_sales, shortDay(AF.s(h, "day")), rs(AF.n(h, "sales")), if (AF.n(h, "profit") < 0) "loss" else "profit", rs(AF.n(h, "profit")))
        }
        c.addView(Bars(ctx, rows, sel) { sel = it; show(it) }, AU.lp(-1, Ui.dpi(130f)))
        if (sel >= 0) show(sel)
        val axis = AU.row(ctx)
        axis.addView(AU.t(ctx, rows.firstOrNull()?.let { shortDay(AF.s(it, "day")) } ?: "", 11f, AK.faint), AU.lp(0, -2, 1f))
        axis.addView(AU.t(ctx, rows.lastOrNull()?.let { shortDay(AF.s(it, "day")) } ?: "", 11f, AK.faint).apply { gravity = Gravity.END }, AU.lp(0, -2, 1f))
        c.addView(axis, AU.lp(-1, -2, t = 5f))
        val legend = AU.row(ctx)
        fun key(color: Int, text: String) = AU.t(ctx, text, 12f, AK.sub).apply {
            compoundDrawablePadding = Ui.dpi(5f)
            setCompoundDrawablesWithIntrinsicBounds(Tf.box(color, 3f).apply { setSize(Ui.dpi(10f), Ui.dpi(10f)) }, null, null, null)
        }
        legend.addView(key(Ui.c("#BEB0FF"), "Sales"))
        legend.addView(key(Ui.c("#16A34A"), "Profit"), AU.lp(-2, -2, l = 14f))
        legend.addView(key(AK.red, "Loss"), AU.lp(-2, -2, l = 14f))
        c.addView(legend, AU.lp(-1, -2, t = 8f))
        return c
    }

    @SuppressLint("ViewConstructor")
    private class Bars(ctx: Context, private val rows: List<JSONObject>, private var sel: Int, private val onPick: (Int) -> Unit) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()
        private val top = max(1.0, rows.maxOfOrNull { max(AF.n(it, "sales"), abs(AF.n(it, "profit"))) } ?: 1.0)
        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (rows.isEmpty()) return false
            if (e.actionMasked == MotionEvent.ACTION_DOWN || e.actionMasked == MotionEvent.ACTION_MOVE || e.actionMasked == MotionEvent.ACTION_UP) {
                val i = ((e.x / width) * rows.size).toInt().coerceIn(0, rows.size - 1)
                if (i != sel) { sel = i; invalidate(); onPick(i) }
                if (e.actionMasked == MotionEvent.ACTION_DOWN) parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            return super.onTouchEvent(e)
        }
        override fun onDraw(c: Canvas) {
            val n = rows.size
            if (n == 0) return
            val hasLoss = rows.any { AF.n(it, "profit") < 0 }
            val base = if (hasLoss) height * 0.78f else height - Ui.dp(1f)
            val up = base
            val down = height - base
            val gap = Ui.dp(3f)
            val slot = width.toFloat() / n
            val bw = max(Ui.dp(2f), (slot - gap) / 2f)
            rows.forEachIndexed { i, row ->
                val x = i * slot + (slot - bw * 2) / 2f
                val s = AF.n(row, "sales"); val pr = AF.n(row, "profit")
                if (s > 0) { p.color = if (sel == i) AK.deep else Ui.c("#BEB0FF"); val h = max(Ui.dp(2f), (s / top * up).toFloat()); r.set(x, base - h, x + bw, base); c.drawRoundRect(r, Ui.dp(3f), Ui.dp(3f), p) }
                if (pr > 0) { p.color = Ui.c("#16A34A"); val h = max(Ui.dp(2f), (pr / top * up).toFloat()); r.set(x + bw, base - h, x + bw * 2, base); c.drawRoundRect(r, Ui.dp(3f), Ui.dp(3f), p) }
                else if (pr < 0 && down > 0) { p.color = AK.red; val h = max(Ui.dp(2f), (-pr / top * up).toFloat().coerceAtMost(down)); r.set(x + bw, base, x + bw * 2, base + h); c.drawRoundRect(r, Ui.dp(3f), Ui.dp(3f), p) }
            }
            p.color = AK.line
            c.drawRect(0f, base, width.toFloat(), base + Ui.dp(1f), p)
        }
    }

    // ═════════════ the owner's notes (book) ═════════════
    private val KIND_LABEL = mapOf("bank_set" to "Bank balance set", "bill" to "Bill paid", "gst" to "GST paid", "tds" to "TDS paid", "mine" to "Taken for myself", "other" to "Other money out")

    private fun bookCard(m: JSONObject?): LinearLayout {
        val c = AU.card(ctx)
        val book = AF.list(m, "book")
        if (book.isEmpty()) c.addView(AU.t(ctx, "Nothing noted yet. When money leaves your bank for something the app can't see — a bill, GST, money for yourself — note it here so \"Safe to take out\" stays right.", 12.5f, AK.sub, false, 18f))
        book.forEachIndexed { i, b ->
            val r = AU.row(ctx)
            val col = AU.col(ctx)
            val kind = AF.s(b, "kind")
            col.addView(AU.t(ctx, KIND_LABEL[kind] ?: kind, 13.5f, AK.ink, true))
            col.addView(AU.t(ctx, AF.fmt(AF.s(b, "at")) + (AF.s(b, "note").takeIf { it.isNotEmpty() }?.let { " · $it" } ?: ""), 11.5f, AK.faint).ell())
            r.addView(col, AU.lp(0, -2, 1f, r = 8f))
            r.addView(AU.t(ctx, (if (kind == "bank_set") "" else "− ") + rs(AF.n(b, "amount")), 13.5f, if (kind == "bank_set") AK.deep else AK.ink, true))
            r.addView(AU.icon(ctx, AdIc.X, AK.faint, 16f).apply {
                setPadding(Ui.dpi(4f), 0, 0, 0)
                setOnClickListener { undo(b) }
            }, AU.lp(Ui.dpi(26f), Ui.dpi(22f), l = 6f))
            c.addView(r, AU.lp(-1, -2, t = if (i > 0) 10f else 0f))
        }
        val s = AF.o(load.data, "settings")
        c.addView(View(ctx).apply { setBackgroundColor(AK.line) }, AU.lp(-1, Ui.dpi(1f), t = 12f))
        val sr = AU.row(ctx)
        sr.addView(AU.t(ctx, "GST ${AF.loc(AF.n(s, "gst_pct"), 2)}% · Google ${AF.loc(AF.n(s, "google_pct"), 2)}% · keep back ${AF.loc(AF.n(s, "hold_pct"), 2)}%", 12.5f, AK.sub), AU.lp(0, -2, 1f))
        sr.addView(AU.link(ctx, "Change") { askSettings() })
        c.addView(sr, AU.lp(-1, -2, t = 10f))
        return c
    }

    private fun howCard(d: JSONObject): LinearLayout {
        val c = AU.card(ctx)
        val s = AF.o(d, "settings")
        val lines = listOf(
            "GST (${AF.loc(AF.n(s, "gst_pct"), 2)}%) is inside every price: a ₹199 pack has ${rs(199 * AF.n(s, "gst_pct") / (100 + AF.n(s, "gst_pct")))} GST in it.",
            "Google keeps ${AF.loc(AF.n(s, "google_pct"), 2)}% and sends the rest to your bank once a month. Until then, part of \"Should be in your bank\" is still with Google.",
            "Creators: what they earned from calls, lives, chats and games. Paying them (Payouts → Paid) lowers \"Should be in your bank\" by itself.",
            "Bills are estimates from what the app counted: Agora from call minutes, Supabase \$${AF.loc(AF.n(s, "supabase_usd_month"), 2)} a month, Cloudflare from the Live fund. The real bills are on their websites — note them when you pay.",
            "Your bank is not connected. Type your real balance now and then, so the numbers stay close to your bank.",
            "Test purchases (Google Play testers) are never counted.",
        )
        lines.forEachIndexed { i, l -> c.addView(AU.t(ctx, "• $l", 12.5f, AK.sub, false, 18f), AU.lp(-1, -2, t = if (i > 0) 6f else 0f)) }
        return c
    }

    // ── sheets ──
    private fun moneySheet(title: String, intro: String, kinds: List<Pair<String, String>>?, startKind: String, cta: String, prefill: Double?, done: (String, Double, String) -> Unit) {
        val sh = AdSheet(a.layer, title)
        val b = sh.body
        b.addView(AU.t(ctx, intro, 13.5f, AK.sub, false, 19f), AU.lp(-1, -2, b = 12f))
        var kind = startKind
        if (kinds != null) {
            b.addView(AU.label(ctx, "What was it for?"))
            val flow = FlowRow(ctx, Ui.dpi(6f), Ui.dpi(6f))
            val chips = ArrayList<Pair<String, android.widget.TextView>>()
            fun paint() { for ((k, t) in chips) { val on = k == kind; t.background = Tf.box(if (on) AK.deep else AK.tint, 999f); t.setTextColor(if (on) android.graphics.Color.WHITE else AK.deep) } }
            for ((k, label) in kinds) {
                val t = AU.t(ctx, label, 12.5f, AK.deep, true).apply {
                    gravity = Gravity.CENTER; setPadding(Ui.dpi(12f), 0, Ui.dpi(12f), 0); height = Ui.dpi(32f)
                    setOnClickListener { kind = k; paint() }
                }
                chips.add(k to t); flow.addView(t)
            }
            paint()
            b.addView(flow, AU.lp(-1, -2, b = 12f))
        }
        b.addView(AU.label(ctx, "Amount (₹)"))
        val input = AU.input(ctx, "Amount in ₹", prefill?.let { if (it > 0) String.format(Locale.US, "%.2f", it) else "" } ?: "", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        b.addView(input, AU.lp(-1, -2))
        b.addView(AU.label(ctx, "Note (optional)", 10f))
        val note = AU.input(ctx, "e.g. Agora bill for November")
        b.addView(note, AU.lp(-1, -2))
        val go = AU.btn(ctx, cta, "dark")
        fun amount(): Double = input.text.toString().trim().replace(",", "").toDoubleOrNull() ?: -1.0
        go.off = amount() < 0
        input.onText = { go.off = amount() < 0 }
        val cancel = AU.btn(ctx, "Cancel", "light") { sh.close() }
        go.setOnClickListener {
            if (go.busy || go.off) return@setOnClickListener
            go.busy = true
            done(kind, amount(), note.text.toString().trim())
            main.postDelayed({ go.busy = false; sh.close() }, 150)
        }
        b.addView(AU.btnRow(ctx, 10f, true, cancel, go), AU.lp(-1, -2, t = 14f))
        sh.show()
    }

    private fun send(kind: String, amt: Double, note: String, ok: String) {
        src.fn("adminOps", JSONObject().put("action", "earnings_note").put("kind", kind).put("amount", amt).put("note", note)) { r ->
            if (r.ok) { say(ok); load.load() } else say(AF.err(r), true)
        }
    }

    private fun askBank() {
        moneySheet("Set my bank balance", "Open your bank app and type the balance you see now. From now on the app follows every sale, payout and note from this number.",
            null, "bank_set", "Save balance", null) { _, amt, note -> send("bank_set", amt, note, "Bank balance saved ✓ ${rs(amt)}") }
    }
    private fun askOut() {
        val kinds = listOf("bill" to "Bill (Agora, Cloudflare…)", "gst" to "GST paid", "tds" to "TDS paid", "mine" to "For myself", "other" to "Other")
        moneySheet("Note money out", "Money that left your bank for something the app can't see. Creator payouts are counted by themselves — don't note them here.",
            kinds, "mine", "Save", null) { kind, amt, note ->
            if (amt < 1) { say("Enter an amount from ₹1.", true); return@moneySheet }
            send(kind, amt, note, "${KIND_LABEL[kind]} ✓ ${rs(amt)}")
        }
    }
    private fun undo(b: JSONObject) {
        AdConfirm(a, "Remove this note?", "${KIND_LABEL[AF.s(b, "kind")] ?: ""} ${rs(AF.n(b, "amount"))} — remove it if it was a mistake. The numbers are worked out again.", "Remove", true) { done ->
            src.fn("adminOps", JSONObject().put("action", "earnings_undo").put("id", AF.s(b, "id"))) { r ->
                done(r.ok)
                if (r.ok) { say("Removed ✓"); load.load() } else say(AF.err(r), true)
            }
        }.open()
    }
    private fun askSettings() {
        val s = AF.o(load.data, "settings")
        val sh = AdSheet(a.layer, "Change the percentages")
        val b = sh.body
        b.addView(AU.t(ctx, "Change these only if your CA tells you the numbers are different.", 13.5f, AK.sub, false, 19f), AU.lp(-1, -2, b = 12f))
        val num = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        b.addView(AU.label(ctx, "GST inside the price (%)"))
        val gst = AU.input(ctx, "18", AF.loc(AF.n(s, "gst_pct"), 2), num); b.addView(gst, AU.lp(-1, -2))
        b.addView(AU.label(ctx, "Google Play fee (%)", 10f))
        val gg = AU.input(ctx, "15", AF.loc(AF.n(s, "google_pct"), 2), num); b.addView(gg, AU.lp(-1, -2))
        b.addView(AU.label(ctx, "Keep back on coins not used yet (%)", 10f))
        val hold = AU.input(ctx, "35", AF.loc(AF.n(s, "hold_pct"), 2), num); b.addView(hold, AU.lp(-1, -2))
        val go = AU.btn(ctx, "Save", "dark")
        val cancel = AU.btn(ctx, "Cancel", "light") { sh.close() }
        go.setOnClickListener {
            if (go.busy) return@setOnClickListener
            go.busy = true
            val body = JSONObject().put("action", "earnings_settings")
            gst.text.toString().toDoubleOrNull()?.let { body.put("gst_pct", it) }
            gg.text.toString().toDoubleOrNull()?.let { body.put("google_pct", it) }
            hold.text.toString().toDoubleOrNull()?.let { body.put("hold_pct", it) }
            src.fn("adminOps", body) { r ->
                go.busy = false
                if (r.ok) { say("Saved ✓"); sh.close(); load.load() } else say(AF.err(r), true)
            }
        }
        b.addView(AU.btnRow(ctx, 10f, true, cancel, go), AU.lp(-1, -2, t = 14f))
        sh.show()
    }

    // ═════════════ PDF ═════════════
    private fun pdf(d: JSONObject) {
        val p = AF.o(d, "period"); val m = AF.o(d, "money"); val ny = AF.o(m, "not_yours"); val cr = AF.o(d, "creators"); val pp = AF.o(d, "people")
        val doc = PdfDocument()
        val W = 595; val H = 842; val L = 40f
        var page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, 1).create())
        var c = page.canvas
        var y = 50f
        var n = 1
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11f; color = AK.ink }
        val bold = Paint(text).apply { typeface = Typeface.DEFAULT_BOLD }
        fun room(h: Float) { if (y + h > H - 40) { doc.finishPage(page); n++; page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, n).create()); c = page.canvas; y = 50f } }
        fun title(t: String) { room(30f); y += 12f; c.drawText(t, L, y, Paint(bold).apply { textSize = 13f; color = AK.deep }); y += 8f; c.drawLine(L, y, W - L, y, Paint().apply { color = AK.line }); y += 14f }
        fun line(label: String, v: String, strong: Boolean = false) {
            room(16f); val pt = if (strong) bold else text
            c.drawText(label, L, y, pt); c.drawText(v, W - L - pt.measureText(v), y, pt); y += 16f
        }
        val now = SimpleDateFormat("d MMM yyyy, h:mm a", Locale("en", "IN")).apply { timeZone = TimeZone.getTimeZone("Asia/Kolkata") }.format(Date())
        c.drawText("True Find · Earnings", L, y, Paint(bold).apply { textSize = 20f }); y += 18f
        c.drawText("Period: ${periodWord()} · made $now", L, y, Paint(text).apply { color = AK.sub }); y += 10f

        title("Safe to take out")
        line("Should be in your bank", rs(AF.n(m, "expected_bank")), true)
        line("GST to pay", "− " + rs(AF.n(ny, "gst")))
        line("TDS to pay", "− " + rs(AF.n(ny, "tds")))
        line("Creators (earned, not paid)", "− " + rs(AF.n(ny, "creators")))
        line("Live fund", "− " + rs(AF.n(ny, "live_fund")))
        line("Bills not paid yet (estimate)", "− " + rs(AF.n(ny, "bills")))
        line("Kept for coins not used yet", "− " + rs(AF.n(ny, "hold")))
        line("Safe to take out", rs(AF.n(m, "safe")), true)

        title("Sales and profit · ${periodWord()}")
        line("Sales (${AF.nf(AF.n(p, "purchases"))} packs)", rs(AF.n(p, "sales")), true)
        line("GST", "− " + rs(AF.n(p, "gst")))
        line("Google Play fee", "− " + rs(AF.n(p, "google")))
        line("Reaches the bank", rs(AF.n(p, "bank_in")))
        line("After GST", rs(AF.n(p, "in_hand")))
        line("Creators earned", "− " + rs(AF.n(p, "creators")))
        line("Live fund", "− " + rs(AF.n(p, "live_fund")))
        line("Agora (estimate)", "− " + rs(AF.n(p, "agora")))
        line("Supabase (estimate)", "− " + rs(AF.n(p, "supabase")))
        line(if (AF.n(p, "profit") < 0) "Loss" else "Your profit", rs(AF.n(p, "profit")), true)
        if (AF.n(p, "refunds") > 0) line("Refunded by Google (not in sales)", "${AF.nf(AF.n(p, "refunds"))} · ${rs(AF.n(p, "refunded_inr"))}")

        title("Packs sold")
        val packs = AF.list(d, "packs")
        if (packs.isEmpty()) line("None", "")
        for (pk in packs) line("${AF.s(pk, "name")} × ${AF.nf(AF.n(pk, "count"))}" + (if (AF.n(pk, "refunds") > 0) " (${AF.nf(AF.n(pk, "refunds"))} refunded)" else ""), rs(AF.n(pk, "inr")))

        title("Where the coins were used")
        for (s in AF.list(d, "by_source").filter { AF.n(it, "coins") > 0 || AF.n(it, "creator") != 0.0 }) {
            line("${AF.s(s, "label")} · ${AF.nf(AF.n(s, "coins"))} coins", "")
            line("    paid ${rs(AF.n(s, "paid"))} · creator ${rs(AF.n(s, "creator"))} · fund ${rs(AF.n(s, "fund"))}", "you kept ${rs(AF.n(s, "kept"))}")
        }

        title("Creators")
        line("Earned in all", rs(AF.n(cr, "earned_all")))
        line("Paid to their UPI", rs(AF.n(cr, "withdrawn")))
        line("Requests waiting", "${AF.nf(AF.n(cr, "pending_count"))} · ${rs(AF.n(cr, "pending_inr"))}")
        line("Still to pay them", rs(AF.n(cr, "owed")), true)

        title("People")
        line("New members", AF.nf(AF.n(pp, "new")))
        line("Used the app", AF.nf(AF.n(pp, "active")))
        line("Paid money", "${AF.nf(AF.n(pp, "buyers"))} (${AF.loc(AF.n(pp, "paying_pct"), 1)}%)")
        line("Bought again", AF.nf(AF.n(pp, "repeat_buyers")))
        line("Average per payer", rs(AF.n(pp, "avg_per_buyer")))

        title("Notes")
        room(40f)
        for (t in listOf("Worked out from the app's own records; the bank is not connected. Bills are estimates.",
            "GST ${AF.loc(AF.n(AF.o(d, "settings"), "gst_pct"), 2)}% inside prices, Google ${AF.loc(AF.n(AF.o(d, "settings"), "google_pct"), 2)}%. Test purchases are not counted.")) {
            room(14f); c.drawText(t, L, y, Paint(text).apply { textSize = 9.5f; color = AK.sub }); y += 14f
        }
        doc.finishPage(page)
        val out = ByteArrayOutputStream()
        try { doc.writeTo(out) } finally { doc.close() }
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = TimeZone.getTimeZone("Asia/Kolkata") }.format(Date())
        a.saveFile("truefind-earnings-$period-$day.pdf", "application/pdf", out.toByteArray()) { ok -> if (ok) say("PDF saved ✓") }
    }

    override fun previewOpen(action: String) {
        when (action) {
            "bank" -> askBank()
            "out" -> askOut()
            "settings" -> askSettings()
            "today", "week", "month", "all" -> { period = action; render(); load.load() }
            else -> {
                val idx = action.removePrefix("scroll").toIntOrNull()
                if (idx != null) main.postDelayed({ if (idx < root.childCount) a.scrollToView(root.getChildAt(idx)) }, 600)
            }
        }
    }
}
