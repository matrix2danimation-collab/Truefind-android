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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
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

    private val INK = Ui.c("#111111")
    private val SUB = Ui.c("#525D77")
    private val SOFT = Ui.c("#636D85")
    private val PURPLE = Ui.c("#6C4BFF")
    private val LAV = Ui.c("#EEEAFF")
    private val LINE = Ui.c("#DED7FF")
    private val GREEN = Ui.c("#16B85C")
    private val RED = Ui.c("#DC2626")

    private var openNow = false

    /**
     * Opens the card. [onOpen]: the chat with [person] is open now (its match id); [onChanged]: the plan or the
     * Reconnects changed (the page reads them again).
     */
    @SuppressLint("SetTextI18n")
    fun show(ctx: Context, hostWidth: Int, hostHeight: Int, person: Person?, show: (View) -> (() -> Unit),
             onOpen: (String) -> Unit = {}, onChanged: () -> Unit = {}, onAddCoins: (() -> Unit)? = null) {
        if (openNow) return
        openNow = true
        val main = Handler(Looper.getMainLooper())
        val first = person?.name?.trim()?.split(Regex("\\s+"))?.firstOrNull().orEmpty().ifEmpty { "them" }
        var close: () -> Unit = {}
        var busy = false
        var planKey = "week"
        var data: JSONObject? = null
        var note = ""
        var noteBad = false

        val box = FrameLayout(ctx).apply { setBackgroundColor(Color.argb(122, 12, 24, 54)); isClickable = true; contentDescription = "Reconnect" }
        val cardW = minOf(Ui.dpi(360f), hostWidth - Ui.dpi(32f))
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            background = Tf.box(Color.WHITE, 24f)
            elevation = Ui.dp(20f); outlineSpotShadowColorCompat(Color.argb(150, 12, 24, 54))
            setPadding(Ui.dpi(18f), Ui.dpi(22f), Ui.dpi(18f), Ui.dpi(10f))
            isClickable = true
        }
        val scroll = object : ScrollView(ctx) {
            override fun onMeasure(w: Int, h: Int) { super.onMeasure(w, MeasureSpec.makeMeasureSpec((hostHeight - Ui.dpi(40f)).coerceAtLeast(Ui.dpi(300f)), MeasureSpec.AT_MOST)) }
        }.apply { isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; isFillViewport = false }
        val frame = FrameLayout(ctx)
        frame.addView(card, FrameLayout.LayoutParams(-1, -2))
        // ✕ at the top right
        val x = FrameLayout(ctx).apply {
            background = Tf.circle(Ui.c("#EFECFF")); contentDescription = "Close"; isClickable = true
            elevation = Ui.dp(22f)   // over the card (it has its own shadow, 20)
            addView(ImageView(ctx).apply { setImageDrawable(Tf.lu(Lu.X, SOFT, 16f, 2.4f)) }, FrameLayout.LayoutParams(Ui.dpi(16f), Ui.dpi(16f), Gravity.CENTER))
            setOnClickListener { if (!busy) close() }
        }
        frame.addView(x, FrameLayout.LayoutParams(Ui.dpi(32f), Ui.dpi(32f), Gravity.END or Gravity.TOP).apply { topMargin = Ui.dpi(12f); rightMargin = Ui.dpi(12f) })
        scroll.addView(frame)
        box.addView(scroll, FrameLayout.LayoutParams(cardW, -2, Gravity.CENTER))
        box.setOnClickListener { if (!busy) close() }

        // ── the top: their photo (or the Reconnect mark), the title, what we know of the call ──
        val head = FrameLayout(ctx)
        if (person != null) {
            val face = RecentFace(ctx, 72f).apply { setPhoto(listOf(person.photo)) }
            head.addView(face, FrameLayout.LayoutParams(Ui.dpi(72f), Ui.dpi(72f)))
            head.addView(FrameLayout(ctx).apply {
                background = Tf.circle(PURPLE, 2.5f, Color.WHITE)
                addView(ImageView(ctx).apply { setImageDrawable(Tf.lu(Lu.MessagesSquare, Color.WHITE, 14f, 2.4f)) }, FrameLayout.LayoutParams(Ui.dpi(14f), Ui.dpi(14f), Gravity.CENTER))
            }, FrameLayout.LayoutParams(Ui.dpi(28f), Ui.dpi(28f), Gravity.END or Gravity.BOTTOM))
            card.addView(head, Tf.ll(Ui.dpi(76f), Ui.dpi(74f)))
        } else {
            head.background = Tf.circle(PURPLE)
            head.addView(ImageView(ctx).apply { setImageDrawable(Tf.lu(Lu.MessagesSquare, Color.WHITE, 30f, 2.1f)) }, FrameLayout.LayoutParams(Ui.dpi(30f), Ui.dpi(30f), Gravity.CENTER))
            card.addView(head, Tf.ll(Ui.dpi(64f), Ui.dpi(64f)))
        }
        card.addView(Tf.t(ctx, if (person != null) "Reconnect with $first" else "Reconnect plans", 22f, INK).apply { gravity = Gravity.CENTER }, Tf.ll(Tf.M, Tf.W, t = 10f))
        val subLine = person?.line?.takeIf { it.isNotEmpty() } ?: if (person != null) "Chat and call $first again anytime." else "Chat and call again with people you talked to."
        card.addView(Tf.t(ctx, subLine, 13.5f, SUB, false).apply { gravity = Gravity.CENTER }, Tf.ll(Tf.M, Tf.W, t = 4f))

        // ── what Reconnect gives ──
        val feats = Tf.row(ctx, Gravity.TOP)
        for ((icon, label) in listOf(Lu.MessagesSquare to "Chat anytime", RC.PHONE to "Voice & video call back", Lu.Lock to "Number stays private")) {
            val f = Tf.col(ctx, Gravity.CENTER_HORIZONTAL)
            f.addView(FrameLayout(ctx).apply {
                background = Tf.box(LAV, 12f)
                addView(ImageView(ctx).apply { setImageDrawable(Tf.lu(icon, PURPLE, 19f, 2.1f)) }, FrameLayout.LayoutParams(Ui.dpi(19f), Ui.dpi(19f), Gravity.CENTER))
            }, Tf.ll(Ui.dpi(38f), Ui.dpi(38f)))
            f.addView(Tf.t(ctx, label, 12f, Ui.c("#0D1A3A")).apply { gravity = Gravity.CENTER; maxLines = 2 }, Tf.ll(Tf.M, Tf.W, t = 6f))
            feats.addView(f, Tf.ll(0, Tf.W, 1f, l = 2f, r = 2f))
        }
        card.addView(feats, Tf.ll(Tf.M, Tf.W, t = 16f))

        // ── the changing part: loading · use a Reconnect · the plans ──
        val body = Tf.col(ctx)
        card.addView(body, Tf.ll(Tf.M, Tf.W, t = 8f))
        val noteView = Tf.t(ctx, "", 13f, RED, false).apply { gravity = Gravity.CENTER; visibility = View.GONE }
        card.addView(noteView, Tf.ll(Tf.M, Tf.W, t = 10f))
        val later = Tf.t(ctx, "Not now", 14.5f, SOFT).apply {
            gravity = Gravity.CENTER; setPadding(0, Ui.dpi(12f), 0, Ui.dpi(6f)); isClickable = true
            setOnClickListener { if (!busy) close() }
        }
        card.addView(later, Tf.ll(Tf.M, Tf.W))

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

        fun bigButton(label: CharSequence, fill: Int, onTap: () -> Unit): View {
            val b = FrameLayout(ctx).apply {
                background = Tf.box(fill, 14f); elevation = Ui.dp(4f); outlineSpotShadowColorCompat(fill)
                isClickable = true; contentDescription = label.toString().replace("\uFFFC", "coins").replace("\u2060", "")
                setOnClickListener { onTap() }
            }
            if (busy) b.addView(ProgressBar(ctx).apply { indeterminateTintList = android.content.res.ColorStateList.valueOf(Color.WHITE) }, FrameLayout.LayoutParams(Ui.dpi(24f), Ui.dpi(24f), Gravity.CENTER))
            else b.addView(Tf.t(ctx, label, 16f, Color.WHITE).apply { gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END }, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER).apply { leftMargin = Ui.dpi(12f); rightMargin = Ui.dpi(12f) })
            Ui.pressable(b, .97f)
            return b
        }

        fun planRow(p: WPlan): View {
            val on = p.key == planKey
            val r = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                background = Tf.box(Color.WHITE, 14f, if (on) 2f else 1.5f, if (on) GREEN else LINE)
                clipToOutline = true
                isClickable = true; contentDescription = "${p.name} plan, ${p.coins} coins, ${p.days}, ${p.credits} Reconnects"
                setOnClickListener { if (!busy && planKey != p.key) { planKey = p.key; render() } }
            }
            val left = Tf.col(ctx).apply { setPadding(Ui.dpi(14f), 0, Ui.dpi(6f), 0) }
            val name = Tf.row(ctx)
            name.addView(Tf.t(ctx, p.name, 15.5f, Ui.c("#0D1A3A")))
            if (p.tag != null) name.addView(Tf.t(ctx, p.tag, 10.5f, Color.WHITE).apply {
                background = Tf.box(Ui.c("#EF4444"), 6f); setPadding(Ui.dpi(6f), Ui.dpi(2f), Ui.dpi(6f), Ui.dpi(2f))
            }, Tf.ll(l = 7f))
            left.addView(name)
            // "1 day · 3 token" (owner, 7 Dec 2026: "token" in place of the green bolt)
            left.addView(Tf.t(ctx, "", 12.5f, SUB, false).apply { text = RcBolt.after(ctx, "${p.days} · ${p.credits}", 14f, 3f) }, Tf.ll(t = 2f))
            left.addView(Tf.t(ctx, "Unlimited chat · voice & video call back", 11f, Ui.c("#15803D")).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, Tf.ll(t = 1f))
            r.addView(left, Tf.ll(0, Tf.W, 1f))
            val price = FrameLayout(ctx).apply {
                background = GradientDrawable().apply {
                    setColor(if (on) GREEN else Ui.c("#F8F7FF"))
                    val rr = Ui.dp(12.5f); cornerRadii = floatArrayOf(0f, 0f, rr, rr, rr, rr, 0f, 0f)
                }
                // the price in True Find coins: "149 ⬤" (owner, 7 Dec 2026)
                addView(Tf.t(ctx, "", 17f, if (on) Color.WHITE else Ui.c("#0D1A3A")).apply { gravity = Gravity.CENTER; text = RcCoins.after(ctx, "${p.coins}", 15f, 3f) }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
            }
            r.addView(price, Tf.ll(Ui.dpi(82f), Tf.M))
            return r
        }

        render = render@{
            body.removeAllViews()
            noteView.text = note
            noteView.setTextColor(if (noteBad) RED else Ui.c("#0F7A3E"))
            noteView.visibility = if (note.isEmpty()) View.GONE else View.VISIBLE
            later.visibility = if (busy) View.INVISIBLE else View.VISIBLE
            val d = data
            if (d == null) {
                body.addView(ProgressBar(ctx).apply { indeterminateTintList = android.content.res.ColorStateList.valueOf(PURPLE) },
                    Tf.ll(Ui.dpi(30f), Ui.dpi(30f), t = 26f, b = 22f, g = Gravity.CENTER_HORIZONTAL))
                return@render
            }
            val credits = d.optJSONObject("credits")?.optInt("available_request_credits") ?: 0
            val plan = d.optJSONObject("plan")
            val active = plan?.optBoolean("active") == true
            val planName = plan?.optString("name").orEmpty().ifEmpty { "Reconnect" }
            val until = plan?.optString("until").orEmpty()
            // a Reconnect left: one tap, the chat opens
            if (person != null && credits >= 1) {
                body.addView(bigButton("Reconnect with $first", PURPLE) { unlock() }, Tf.ll(Tf.M, Ui.dpi(52f), t = 18f))
                body.addView(Tf.t(ctx, "Uses 1 of your $credits Reconnects · $planName plan${if (until.isNotEmpty()) " ends ${dateText(until)}" else ""}", 12.5f, SOFT, false).apply { gravity = Gravity.CENTER },
                    Tf.ll(Tf.M, Tf.W, t = 8f))
                return@render
            }
            if (active && credits < 1) body.addView(Tf.t(ctx, "Your $planName plan's Reconnects are used up.", 13f, Ui.c("#B45309"), false).apply { gravity = Gravity.CENTER }, Tf.ll(Tf.M, Tf.W, t = 14f))
            else if (active) body.addView(Tf.t(ctx, "$planName plan · $credits Reconnects left${if (until.isNotEmpty()) " · ends ${dateText(until)}" else ""}", 13f, SOFT, false).apply { gravity = Gravity.CENTER }, Tf.ll(Tf.M, Tf.W, t = 14f))
            // the first-time offer (5 coins → 1 Reconnect — owner, 1 Dec), while it is open for this member
            val intro = d.optJSONObject("intro")
            if (intro?.optBoolean("available") == true) {
                val coins = intro.optInt("coins", 5).takeIf { it > 0 } ?: 5
                val given = intro.optInt("credits", 1).takeIf { it > 0 } ?: 1
                val offer = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    background = Tf.box(LAV, 14f, 1f, Ui.c("#DBD4FF")); setPadding(Ui.dpi(12f), Ui.dpi(10f), Ui.dpi(10f), Ui.dpi(10f))
                }
                val t = Tf.col(ctx)
                t.addView(Tf.t(ctx, "First time? Try it for $coins coins", 14f, Ui.c("#4A2FC5")))
                t.addView(Tf.t(ctx, "", 12.5f, SUB, false).apply { text = RcBolt.after(ctx, "$given", 14f, 3f) }, Tf.ll(t = 2f))
                offer.addView(t, Tf.ll(0, Tf.W, 1f))
                offer.addView(Tf.t(ctx, "Try", 14f, Color.WHITE).apply {
                    gravity = Gravity.CENTER; background = Tf.box(PURPLE, 10f); setPadding(Ui.dpi(16f), 0, Ui.dpi(16f), 0)
                    isClickable = true; setOnClickListener { tryIntro() }; Ui.pressable(this, .95f)
                }, Tf.ll(Tf.W, Ui.dpi(36f)))
                body.addView(offer, Tf.ll(Tf.M, Tf.W, t = 14f))
            }
            val h = Tf.row(ctx)
            h.addView(Tf.t(ctx, "Choose a Reconnect plan", 15f, INK), Tf.ll(0, Tf.W, 1f))
            h.addView(Tf.t(ctx, "Same for everyone", 11.5f, SOFT, false))
            body.addView(h, Tf.ll(Tf.M, Tf.W, t = 16f))
            for (p in WData.PLANS) body.addView(planRow(p), Tf.ll(Tf.M, Ui.dpi(68f), t = 8f))
            body.addView(Tf.t(ctx, "1 Reconnect = 1 person. Calls cost coins per minute, as always.", 11.5f, SOFT, false).apply { gravity = Gravity.CENTER; setLineSpacing(Ui.dp(2f), 1f) },
                Tf.ll(Tf.M, Tf.W, t = 10f))
            // the coins to pay with: bought ones only (free coins work only on voice calls — owner, 7 Dec 2026)
            val paid = RcCoins.paidOf(d)
            val free = RcCoins.freeOf(d)
            if (paid != null) {
                val line = if (free > 0) "You have ${RcCoins.num(paid)} coins to use here · ${RcCoins.num(free)} free coins work only on voice calls"
                    else "You have ${RcCoins.num(paid)} coins"
                body.addView(Tf.t(ctx, line, 11.5f, if (free > 0) Ui.c("#B45309") else SOFT, false).apply { gravity = Gravity.CENTER; setLineSpacing(Ui.dp(2f), 1f) },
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
            body.addView(bigButton(payLabel, if (short) PURPLE else GREEN) { if (short) addCoins() else buy() }, Tf.ll(Tf.M, Ui.dpi(52f), t = 12f))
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
        card.alpha = 0f; card.scaleX = .94f; card.scaleY = .94f
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(240).setInterpolator(android.view.animation.DecelerateInterpolator(2f)).start()
        load()
    }

    /** "7 Dec" */
    private fun dateText(iso: String): String {
        val t = Tf.ms(iso)
        if (t <= 0L) return ""
        return java.text.SimpleDateFormat("d MMM", java.util.Locale("en", "IN")).format(java.util.Date(t))
    }
}
