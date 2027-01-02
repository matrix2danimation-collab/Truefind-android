package app.truefind.android

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject

/**
 * RECONNECT · the plan card (owner, 30 Nov). Reconnect is for people you already talked to on a call: their chat
 * (messages, voice and video calls back) is locked until one of the two reconnects. This card opens in the middle
 * of the screen — from a locked chat (its message box, call buttons or gifts) or from Reconnect's "Get more":
 *   - with Reconnects left in a running plan: "Reconnect with Riya" uses 1 of them, and the chat opens at once;
 *   - without: the Reconnect plans — paid with True Find coins in one tap (owner, 7 Dec 2026: "रिकनेक्ट का वॉलेट ख़त्म …
 *     कॉइन से ही पेमेंट"): Daily 36 · 3, Weekly 149 · 8, Monthly 339 · 15 Reconnects (buyReconnectPlan); the chat opens
 *     by itself once the plan is there. Bought coins only — free coins work only on voice calls; without enough of
 *     them the button says "Add coins" ([show]'s onAddCoins: the coin Wallet). The first-time offer (1 Reconnect for
 *     5 coins) shows when it is still open for this member.
 * [show] puts the card over the page (a layer's fade) and gives back its close function.
 */
object ReconnectSheet {
    /** the person to reconnect with (null: just the plans, from "Get more") */
    class Person(val userId: String, val matchId: String, val name: String, val photo: String, val line: String)

    private val INK = One.INK
    private val SUB = One.SUB
    private val SOFT = One.HINT
    private val PURPLE = One.PRI
    private val LINE = One.EDGE
    private val RED = One.RED

    private var openNow = false

    /**
     * Opens the card. [onOpen]: the chat with [person] is open now (its match id); [onChanged]: the plan or the
     * Reconnects changed (the page reads them again).
     */
    @SuppressLint("SetTextI18n")
    fun show(ctx: Context, hostWidth: Int, hostHeight: Int, person: Person?, show: (View) -> (() -> Unit),
             onOpen: (String) -> Unit = {}, onChanged: () -> Unit = {}, onAddCoins: (() -> Unit)? = null) {
        if (openNow) return
        // Reconnect is free for girls: no plans for her, from anywhere (owner, 2 Jan 2027: "लड़की को भी दिख रहा है")
        if (GoOnlineMode.isGirl(ctx)) { OneToast.show(ctx, "Reconnect is free for you"); return }
        openNow = true
        val main = Handler(Looper.getMainLooper())
        val first = person?.name?.trim()?.split(Regex("\\s+"))?.firstOrNull().orEmpty().ifEmpty { "them" }
        var close: () -> Unit = {}
        var busy = false
        var planKey = "week"
        var data: JSONObject? = null
        var note = ""
        var noteBad = false

        val box = FrameLayout(ctx).apply { setBackgroundColor(One.SCRIM); isClickable = true; contentDescription = "Reconnect" }
        // (owner, 30 Dec 2026, his pick 5 B: a white pop-up from below — title at the left, three upright cards, the picked one
        // bigger and purple, one green button; the same everywhere the plans open)
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(Ui.dpi(16f), Ui.dpi(10f), Ui.dpi(16f), Ui.dpi(14f))
        }
        val scroll = object : ScrollView(ctx) {
            override fun onMeasure(w: Int, h: Int) { super.onMeasure(w, MeasureSpec.makeMeasureSpec((hostHeight - Ui.dpi(40f)).coerceAtLeast(Ui.dpi(300f)), MeasureSpec.AT_MOST)) }
        }.apply { isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; isFillViewport = false; background = One.sheetBg(); clipToOutline = true; isClickable = true }
        scroll.addView(card, FrameLayout.LayoutParams(-1, -2))
        box.addView(scroll, FrameLayout.LayoutParams(minOf(Ui.dpi(480f), hostWidth), -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        box.setOnClickListener { if (!busy) close() }
        card.addView(One.grabber(ctx), One.grabberLp())

        // ── the top: the title and what it is for (with a person: their open face before it) ──
        val subLine = person?.line?.takeIf { it.isNotEmpty() } ?: if (person != null) "Chat and call $first again anytime." else "Chat and call again with people you talked to."
        val head = One.sheetHead(ctx, if (person != null) "Reconnect with $first" else "Reconnect plans", subLine) { if (!busy) close() }
        if (person != null) {
            head.gravity = Gravity.CENTER_VERTICAL; head.clipChildren = false
            head.addView(OpenFace(ctx, 58f).apply { set(person.photo) }, 0, Tf.ll(Ui.dpi(58f), Ui.dpi(58f), r = 14f))
        }
        card.clipChildren = false; card.clipToPadding = false
        card.addView(head, Tf.ll(Tf.M, Tf.W))

        // ── the changing part: loading · use a Reconnect · the plans ──
        val body = Tf.col(ctx)
        card.addView(body, Tf.ll(Tf.M, Tf.W, t = 8f))
        val noteView = Tf.t(ctx, "", 13f, RED, false).apply { gravity = Gravity.CENTER; visibility = View.GONE }
        card.addView(noteView, Tf.ll(Tf.M, Tf.W, t = 10f))

        fun say(t: String, bad: Boolean) { note = t; noteBad = bad }
        lateinit var render: () -> Unit
        lateinit var load: () -> Unit

        fun unlock() {
            val p = person ?: return
            if (busy) return
            busy = true; say("", false); render()
            val body2 = JSONObject().put("action", "unlock")
            if (p.matchId.isNotEmpty()) body2.put("match_id", p.matchId) else body2.put("other_user_id", p.userId)
            Api.invoke("reconnect", body2) { r ->
                busy = false
                val d = r.data
                val id = d.optString("match_id")
                if (r.ok && d.optBoolean("open") && id.isNotEmpty()) {
                    onChanged()
                    close()
                    onOpen(id)
                    return@invoke
                }
                when (d.optString("error")) {
                    "plan_required", "no_credits" -> { say("", false); load(); return@invoke }
                    "user_blocked" -> say(d.optString("message").ifEmpty { "You can't reconnect with this person." }, true)
                    else -> say(d.optString("message").ifEmpty { d.optString("error") }.ifEmpty { "Could not reconnect. Please try again." }, true)
                }
                render()
            }
        }

        // not enough bought coins: the coin Wallet (the page that opened this card takes the member there)
        fun addCoins() {
            if (busy) return
            val go = onAddCoins
            if (go != null) { close(); go() }
            else { say("Add coins in your Wallet first, then come back here.", true); render() }
        }

        // the plan, paid with True Find coins in one tap (owner, 7 Dec 2026 — no separate Reconnect payment)
        fun buy() {
            if (busy) return
            val plan = WData.PLANS.find { it.key == planKey } ?: return
            val paid = RcCoins.paidOf(data)
            if (paid != null && paid < plan.coins) { addCoins(); return }
            busy = true; say("", false); render()
            Api.invoke("buyReconnectPlan", JSONObject().put("plan", plan.key)) { r ->
                busy = false
                val d = r.data
                if (r.ok && d.optBoolean("ok")) {
                    onChanged()
                    // with a person: their chat opens with the new plan's first Reconnect
                    if (person != null) { say("", false); render(); main.postDelayed({ unlock() }, 250); return@invoke }
                    say("Done — your ${d.optString("name").ifEmpty { plan.name }} plan is on: ${d.optInt("credits_added", plan.credits)} Reconnects.", false)
                    load()
                    return@invoke
                }
                when (d.optString("error")) {
                    "insufficient_coins" -> {
                        say(d.optString("message").ifEmpty { "You need ${plan.coins} coins. Add coins in your Wallet." }, true)
                        // (the coins as the server just counted them: the button turns into "Add coins")
                        data?.put("coins", JSONObject().put("total", d.optDouble("coins", 0.0)).put("paid", d.optDouble("paid_coins", 0.0)).put("free", d.optDouble("free_coins", 0.0)))
                    }
                    "free_for_girls" -> say(d.optString("message").ifEmpty { "Reconnect is free for you — no plan needed." }, false)
                    else -> say(d.optString("message").ifEmpty { d.optString("error") }.ifEmpty { "Could not take the plan. Please try again." }, true)
                }
                render()
            }
        }

        fun tryIntro() {
            if (busy) return
            busy = true; say("", false); render()
            Api.invoke("claimIntroOffer", JSONObject()) { r ->
                busy = false
                val d = r.data
                if (r.ok && d.optBoolean("ok")) {
                    onChanged()
                    if (person != null) { say("", false); unlock(); return@invoke }
                    say("Done — you have ${d.optInt("credits", 1)} Reconnect to use.", false)
                    load(); return@invoke
                }
                say(when (d.optString("error")) {
                    "insufficient_coins" -> d.optString("message").ifEmpty { "You need 5 True Find coins. Add coins in your Wallet first." }
                    "verify_first" -> d.optString("message").ifEmpty { "Complete your verification first to get this offer." }
                    "offer_used" -> "The first-time offer is for your first plan only."
                    else -> d.optString("message").ifEmpty { d.optString("error") }.ifEmpty { "Could not start the offer. Please try again." }
                }, true)
                if (d.optString("error") == "offer_used") { load(); return@invoke }
                render()
            }
        }

        fun bigButton(label: CharSequence, kind: String, onTap: () -> Unit): View {
            val b = FrameLayout(ctx).apply {
                background = One.btnBg(kind)
                isClickable = true; contentDescription = label.toString().replace("\uFFFC", "coins").replace("\u2060", "")
                setOnClickListener { onTap() }
            }
            if (busy) b.addView(TfLoader(ctx, 24f, Color.WHITE), FrameLayout.LayoutParams(Ui.dpi(24f), Ui.dpi(24f), Gravity.CENTER))
            else b.addView(Tf.t(ctx, label, 16f, Color.WHITE).apply { gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END }, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER).apply { leftMargin = Ui.dpi(12f); rightMargin = Ui.dpi(12f) })
            Ui.pressable(b, .97f)
            return b
        }

        /** one plan as an upright card: its name, its days, the price in coins, how many people */
        fun planCard(p: WPlan): View {
            val on = p.key == planKey
            val c = Tf.col(ctx, Gravity.CENTER).apply {
                background = if (on) GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(One.DEEP, Ui.c("#7B52FF"))).apply { cornerRadius = Ui.dp(22f) } else Tf.box(Color.WHITE, 22f, 1.5f, LINE)
                if (on) { elevation = Ui.dp(8f); if (android.os.Build.VERSION.SDK_INT >= 28) { outlineSpotShadowColor = One.DEEP; outlineAmbientShadowColor = One.DEEP } }
                isClickable = true; isSelected = on; contentDescription = "${p.name} plan, ${p.coins} coins, ${p.days}, ${p.credits} Reconnects" + if (on) ", picked" else ""
                setOnClickListener { if (!busy && planKey != p.key) { planKey = p.key; render() } }
            }
            c.addView(Tf.t(ctx, p.name, 16f, if (on) Color.WHITE else INK).apply { maxLines = 1 }, Tf.ll())
            c.addView(Tf.t(ctx, p.days, 13f, if (on) Ui.c("#E4DCFF") else SUB, false).apply { maxLines = 1 }, Tf.ll(t = 2f))
            c.addView(One.title(ctx, "", 28f, if (on) Color.WHITE else INK).apply { text = RcCoins.after(ctx, "${p.coins}", 19f, 4f); ellipsize = null }, Tf.ll(t = 14f))
            c.addView(Tf.t(ctx, "${p.credits} tokens", 14f, if (on) Ui.c("#FFD84D") else One.DEEP).apply { maxLines = 1 }, Tf.ll(t = 8f))
            val f = FrameLayout(ctx).apply { clipChildren = false }
            f.addView(c, FrameLayout.LayoutParams(-1, Ui.dpi(if (on) 206f else 182f), Gravity.CENTER))
            if (p.tag != null) f.addView(Tf.t(ctx, "Popular", 12.5f, INK).apply {
                gravity = Gravity.CENTER; background = Tf.box(Ui.c("#FFD84D"), 999f); setPadding(Ui.dpi(11f), 0, Ui.dpi(11f), 0); elevation = Ui.dp(9f); outlineProvider = null
            }, FrameLayout.LayoutParams(-2, Ui.dpi(24f), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = Ui.dpi(if (on) 0f else 12f) })
            return f
        }

        render = render@{
            body.removeAllViews()
            noteView.text = note
            noteView.setTextColor(if (noteBad) RED else One.GREEN)
            noteView.visibility = if (note.isEmpty()) View.GONE else View.VISIBLE
            val d = data
            if (d == null) {
                body.addView(TfShimmer.inSheet(ctx, 2), Tf.ll(Tf.M, Tf.W, t = 10f, b = 10f))
                return@render
            }
            val credits = d.optJSONObject("credits")?.optInt("available_request_credits") ?: 0
            val plan = d.optJSONObject("plan")
            val active = plan?.optBoolean("active") == true
            val planName = plan?.optString("name").orEmpty().ifEmpty { "Reconnect" }
            val until = plan?.optString("until").orEmpty()
            // a Reconnect left: one tap, the chat opens
            if (person != null && credits >= 1) {
                body.addView(bigButton("Reconnect with $first", "main") { unlock() }, Tf.ll(Tf.M, Ui.dpi(One.BTN), t = 18f))
                body.addView(Tf.t(ctx, "Uses 1 of your $credits Reconnects · $planName plan${if (until.isNotEmpty()) " ends ${dateText(until)}" else ""}", 12.5f, SOFT, false).apply { gravity = Gravity.CENTER },
                    Tf.ll(Tf.M, Tf.W, t = 8f))
                return@render
            }
            if (active && credits < 1) body.addView(Tf.t(ctx, "Your $planName plan's Reconnects are used up.", 13f, One.AMBER, false).apply { gravity = Gravity.CENTER }, Tf.ll(Tf.M, Tf.W, t = 14f))
            else if (active) body.addView(Tf.t(ctx, "$planName plan · $credits Reconnects left${if (until.isNotEmpty()) " · ends ${dateText(until)}" else ""}", 13f, SOFT, false).apply { gravity = Gravity.CENTER }, Tf.ll(Tf.M, Tf.W, t = 14f))
            val cards = Tf.row(ctx, Gravity.CENTER).apply { clipChildren = false; clipToPadding = false }
            WData.PLANS.forEachIndexed { i, p -> cards.addView(planCard(p), Tf.ll(0, Ui.dpi(230f), 1f, l = if (i > 0) 9f else 0f)) }
            body.addView(cards, Tf.ll(Tf.M, Tf.W, t = 12f))
            body.addView(Tf.t(ctx, "1 token = 1 person. Calls cost coins a minute, as always.", 13f, SUB, false).apply { gravity = Gravity.CENTER }, Tf.ll(Tf.M, Tf.W, t = 8f))
            // the coins to pay with: bought ones only (free coins work only on voice calls — owner, 7 Dec 2026)
            val paid = RcCoins.paidOf(d)
            val free = RcCoins.freeOf(d)
            if (paid != null) {
                val line = if (free > 0) "You have ${RcCoins.num(paid)} coins to use here · ${RcCoins.num(free)} free coins work only on voice calls"
                    else "You have ${RcCoins.num(paid)} coins"
                body.addView(Tf.t(ctx, line, 12.5f, if (free > 0) One.AMBER else SUB, false).apply { gravity = Gravity.CENTER; setLineSpacing(Ui.dp(2f), 1f) },
                    Tf.ll(Tf.M, Tf.W, t = 6f))
            }
            val plan2 = WData.PLANS.find { it.key == planKey }
            val short = plan2 != null && paid != null && paid < plan2.coins
            val payLabel: CharSequence = when {
                plan2 == null -> "Pay"
                short -> RcCoins.price(ctx, "Add coins · need ", plan2.coins, 15f)
                person != null -> RcCoins.price(ctx, "Pay ", plan2.coins, 15f, " · Reconnect with $first")
                else -> RcCoins.price(ctx, "Pay ", plan2.coins, 15f)
            }
            body.addView(bigButton(payLabel, if (short) "main" else "pay") { if (short) addCoins() else buy() }, Tf.ll(Tf.M, Ui.dpi(One.BTN), t = 14f))
            // the first-time offer (5 coins → 1 Reconnect — owner, 1 Dec), while it is open for this member
            val intro = d.optJSONObject("intro")
            if (intro?.optBoolean("available") == true) {
                val coins = intro.optInt("coins", 5).takeIf { it > 0 } ?: 5
                val given = intro.optInt("credits", 1).takeIf { it > 0 } ?: 1
                body.addView(Tf.t(ctx, "First time? Try $given ${RcBolt.unit(given)} for $coins coins", 15f, One.DEEP).apply {
                    gravity = Gravity.CENTER; isClickable = true; setOnClickListener { tryIntro() }; Ui.pressable(this, .97f)
                }, Tf.ll(Tf.M, Ui.dpi(46f), t = 4f))
            }
        }

        load = {
            data = null; render()
            Api.invoke("getRequestCredits", JSONObject()) { r ->
                if (!r.ok) {
                    data = JSONObject().put("credits", JSONObject().put("available_request_credits", 0)).put("plan", JSONObject().put("active", false))
                    say(r.data.optString("message").ifEmpty { "Couldn't read your plan. Check your internet and try again." }, true)
                } else {
                    data = r.data
                    // the plans as the server prices them (coins)
                    r.data.optJSONArray("plans")?.let { a -> WData.setPlans((0 until a.length()).mapNotNull { i -> a.optJSONObject(i)?.let { o -> o.keys().asSequence().associateWith { k -> o.opt(k) } } }) }
                }
                render()
            }
        }

        close = show(box)
        // the card's own close also forgets it (so it can open again)
        val inner = close
        close = { openNow = false; inner() }
        box.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) { openNow = false }
        })
        scroll.translationY = Ui.dp(420f)
        scroll.animate().translationY(0f).setDuration(320).setInterpolator(android.view.animation.DecelerateInterpolator(2f)).start()
        load()
    }

    /** "7 Dec" */
    private fun dateText(iso: String): String {
        val t = Tf.ms(iso)
        if (t <= 0L) return ""
        return IsoTime.format("d MMM", java.util.Locale("en", "IN"), t)
    }
}
