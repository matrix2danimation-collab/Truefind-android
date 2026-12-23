package app.truefind.android

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.Toast
import app.truefind.android.login.CssBox
import org.json.JSONObject

/**
 * "Earn Coins" at the bottom of the Wallet (owner, 9 Dec 2026): Home's Free Coins / Share strip moved here, opened by the
 * Live box's "Earn Coins" button.
 *  - Daily free coins: today's coins, Collect (the same server step as Home's daily pop-up).
 *  - Share & Earn: share True Find; when a friend joins with my link and buys anything — a coin pack or a Reconnect plan
 *    — I get the Refer & Earn reward (10 coins; only the sharer is paid). The share message tells the friend the same.
 * It loads its own answers and draws itself; [onCoins] tells the Wallet to fetch the new balance after a Collect.
 */
class WalletEarn(ctx: Context, private val onCoins: () -> Unit) : LinearLayout(ctx) {
    private val m = Zm(1f)
    private var ready: Boolean? = null       // today's coins ready to collect (null: not known yet)
    private var amount = 0
    private var claiming = false
    private var code = ""
    private var reward = 10
    private val daily = LinearLayout(ctx)
    private val share = LinearLayout(ctx)

    init {
        orientation = VERTICAL
        addView(HD.tx(ctx, m, "Earn Coins", 19f, Ui.c("#14122B"), 900), LayoutParams(-2, -2).apply { leftMargin = m.pi(4f) })
        addView(daily, LayoutParams(-1, -2).apply { topMargin = m.pi(12f) })
        addView(share, LayoutParams(-1, -2).apply { topMargin = m.pi(12f) })
        draw()
    }

    private var asked = false
    /** the Wallet is on screen: today's coins and my share code are asked for, once (never while the page is only kept ready) */
    fun opened() { if (asked) return; asked = true; load() }

    private fun load() {
        Api.invoke("claimDailyCoins", JSONObject().put("peek", true)) { r ->
            if (r.ok) {
                ready = r.data.optBoolean("ready")
                amount = HomeRules.num(r.data.opt("amount")).toInt().takeIf { it > 0 } ?: HomeRules.num(r.data.opt("daily")).toInt()
            }
            draw()
        }
        Api.invoke("referral", JSONObject().put("action", "mine")) { r ->
            if (r.ok) {
                code = r.data.optString("code")
                r.data.optInt("reward").takeIf { it > 0 }?.let { reward = it }
            }
            draw()
        }
    }

    private fun card(top: String, bottom: String): LinearLayout = LinearLayout(context).apply {
        orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Ui.c(top), Ui.c(bottom))).apply { cornerRadius = m.px(18f); setStroke(m.pi(1f), Ui.c("#F2E3B3")) }
        setPadding(m.pi(14f), m.pi(14f), m.pi(14f), m.pi(14f))
    }

    private fun pill(words: String, bg: Int, onTap: () -> Unit): View = HD.tx(context, m, words, 15f, Color.WHITE, 900).apply {
        gravity = Gravity.CENTER
        background = CssBox(bg, 999f)
        setPadding(m.pi(20f), 0, m.pi(20f), 0)
        contentDescription = words
        setOnClickListener { onTap() }
        Ui.pressShort(this)
    }

    private fun words(box: LinearLayout, title: String, sub: CharSequence) {
        val w = LinearLayout(context).apply { orientation = VERTICAL }
        w.addView(HD.tx(context, m, title, 16.5f, Ui.c("#7A3E0B"), 900))
        w.addView(HD.tx(context, m, sub, 12.5f, Ui.c("#3F6212"), 700).apply { maxLines = 3; ellipsize = null }, LayoutParams(-1, -2).apply { topMargin = m.pi(3f) })
        box.addView(w, LayoutParams(0, -2, 1f).apply { leftMargin = m.pi(12f); rightMargin = m.pi(10f) })
    }

    private fun draw() {
        daily.removeAllViews()
        val d = card("#FFF7DD", "#FDEFC2")
        d.addView(HD.coin(context, big = true), LayoutParams(m.pi(48f), m.pi(48f)))
        val sub = when (ready) {
            true -> "${if (amount > 0) amount else 10} coins ready for you today"
            false -> "Collected today. Come back tomorrow"
            null -> "Free coins every day"
        }
        words(d, "Daily Free Coins", sub)
        if (ready == true) d.addView(pill(if (claiming) "…" else "Collect", Ui.c("#16A34A")) { collect() }, LayoutParams(-2, m.pi(42f)))
        daily.addView(d, LayoutParams(-1, -2))

        share.removeAllViews()
        val col = LinearLayout(context).apply { orientation = VERTICAL }
        val s = card("#F5F0FF", "#E9DFFF").apply { (background as android.graphics.drawable.GradientDrawable).setStroke(m.pi(1f), Ui.c("#DCCBFF")) }
        s.addView(HD.coin(context, big = true), LayoutParams(m.pi(48f), m.pi(48f)))
        val w = LinearLayout(context).apply { orientation = VERTICAL }
        w.addView(HD.tx(context, m, "Share & Earn $reward Coins", 16.5f, Ui.c("#4C1D95"), 900))
        w.addView(HD.tx(context, m, "Share True Find with a friend. When your friend joins with your link and buys anything — a coin pack or a Reconnect plan — you get $reward coins.",
            12.5f, Ui.c("#5B5675"), 600).apply { maxLines = 5; ellipsize = null }, LayoutParams(-1, -2).apply { topMargin = m.pi(3f) })
        s.addView(w, LayoutParams(0, -2, 1f).apply { leftMargin = m.pi(12f); rightMargin = m.pi(10f) })
        col.addView(s, LayoutParams(-1, -2))
        col.addView(pill("Share", Ui.c("#7C3AED")) { doShare() }, LayoutParams(-1, m.pi(46f)).apply { topMargin = m.pi(10f) })
        col.addView(HD.tx(context, m, "Your friend sees this in the message too. The coins come once, after your friend's first purchase.",
            11.5f, Ui.c("#81899D"), 600).apply { maxLines = 3; ellipsize = null; gravity = Gravity.CENTER }, LayoutParams(-1, -2).apply { topMargin = m.pi(8f) })
        share.addView(col, LayoutParams(-1, -2))
    }

    private fun collect() {
        if (claiming) return
        claiming = true; draw()
        Api.invoke("claimDailyCoins", JSONObject()) { r ->
            claiming = false
            if (r.ok) {
                val got = HomeRules.num(r.data.opt("claimed")).toInt().takeIf { it > 0 } ?: HomeRules.num(r.data.opt("amount")).toInt().takeIf { it > 0 } ?: amount
                ready = false
                say("$got free coins added")
                onCoins()
            } else if (r.data.has("next_at") && !r.data.isNull("next_at")) {
                ready = false
                say("You already collected today's coins")
            } else say(Tf.err(r, "Could not collect the coins. Please try again."))
            draw()
        }
    }

    private fun doShare() {
        val link = if (code.isNotEmpty()) "${Api.origin}/?ref=${android.net.Uri.encode(code)}" else Api.origin
        val msg = if (code.isNotEmpty())
            "Join me on True Find — talk to real people on voice and video calls. Use my invite code $code: when you buy anything on True Find (a coin pack or a Reconnect plan), I get $reward coins as a thank-you. $link"
        else "Join me on True Find — talk to real people on voice and video calls: $link"
        try {
            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"; putExtra(Intent.EXTRA_SUBJECT, "True Find"); putExtra(Intent.EXTRA_TEXT, msg)
            }, null))
        } catch (e: Exception) { say("Could not open sharing on this phone.") }
    }

    private fun say(t: String) = Toast.makeText(context, t, Toast.LENGTH_SHORT).show()
}
