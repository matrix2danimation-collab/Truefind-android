package app.truefind.android

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import app.truefind.android.login.CssBox
import org.json.JSONObject

/**
 * "Earn Coins" at the bottom of the Wallet (owner, 9 Dec 2026). Since 28 Dec 2026 only Share & Earn (his ask: the coins to
 * collect are gone — free coins come once, to a new member, as a scratch card on Home): share True Find; when a friend joins
 * with my link and buys anything — a coin pack or a Reconnect plan — I get the Refer & Earn reward (10 coins; only the
 * sharer is paid). The share message tells the friend the same. It loads its own answers and draws itself.
 */
class WalletEarn(ctx: Context) : LinearLayout(ctx) {
    private val m = Zm(1f)
    private var code = ""
    private var reward = 10
    private val share = LinearLayout(ctx)

    init {
        orientation = VERTICAL
        addView(One.section(ctx, "Earn Coins", 20f), LayoutParams(-2, -2))
        addView(share, LayoutParams(-1, -2).apply { topMargin = m.pi(12f) })
        draw()
    }

    private var asked = false
    /** the Wallet is on screen: my share code is asked for, once (never while the page is only kept ready) */
    fun opened() { if (asked) return; asked = true; load() }

    private fun load() {
        Api.invoke("referral", JSONObject().put("action", "mine")) { r ->
            if (r.ok) {
                code = r.data.optString("code")
                r.data.optInt("reward").takeIf { it > 0 }?.let { reward = it }
            }
            draw()
        }
    }

    /** the app's white card */
    private fun card(): LinearLayout = LinearLayout(context).apply {
        orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        background = One.card()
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

    private fun draw() {
        share.removeAllViews()
        val col = LinearLayout(context).apply { orientation = VERTICAL }
        val s = card()
        s.addView(HD.coin(context, big = true), LayoutParams(m.pi(48f), m.pi(48f)))
        val w = LinearLayout(context).apply { orientation = VERTICAL }
        w.addView(HD.tx(context, m, "Share & Earn $reward Coins", 16f, One.INK, 900))
        w.addView(HD.tx(context, m, "Share True Find with a friend. When your friend joins with your link and buys anything — a coin pack or a Reconnect plan — you get $reward coins.",
            13f, One.SUB, 600).apply { maxLines = 5; ellipsize = null }, LayoutParams(-1, -2).apply { topMargin = m.pi(3f) })
        s.addView(w, LayoutParams(0, -2, 1f).apply { leftMargin = m.pi(12f); rightMargin = m.pi(10f) })
        col.addView(s, LayoutParams(-1, -2))
        col.addView(pill("Share", One.PRI) { doShare() }, LayoutParams(-1, m.pi(One.BTN)).apply { topMargin = m.pi(10f) })
        col.addView(HD.tx(context, m, "Your friend sees this in the message too. The coins come once, after your friend's first purchase.",
            12f, One.HINT, 600).apply { maxLines = 3; ellipsize = null; gravity = Gravity.CENTER }, LayoutParams(-1, -2).apply { topMargin = m.pi(8f) })
        share.addView(col, LayoutParams(-1, -2))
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

    private fun say(t: String) = OneToast.show(context, t)
}
