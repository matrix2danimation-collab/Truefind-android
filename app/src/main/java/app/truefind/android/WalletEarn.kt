package app.truefind.android

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.view.Gravity
import android.graphics.drawable.GradientDrawable
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import org.json.JSONObject

/**
 * The Wallet's foot (owner, 29 Dec 2026, his pick B "दोस्त को बुलाओ" of three; before it a list of four small signs and a white
 * Earn Coins card): a purple stage like Home's Live cards with two friends and the TF coin — "Bring a friend, get 10 coins",
 * Share —, three small signs (Secure · Instant · Private) and Help & support. When a friend joins with my link and buys
 * anything — a coin pack or a Reconnect plan — I get the Refer & Earn reward (the server's number; only the sharer is
 * paid). The share message tells the friend the same. It loads its own answers and draws itself.
 */
@android.annotation.SuppressLint("ViewConstructor")
class WalletEarn(ctx: Context, private val help: () -> Unit) : LinearLayout(ctx) {
    private var code = ""
    private var reward = 10
    private val title = One.title(ctx, "", 20f, Color.WHITE).apply { gravity = Gravity.CENTER }

    init {
        orientation = VERTICAL
        val stage = FrameLayout(ctx).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Ui.c("#3A1BB8"), One.PRI, Ui.c("#8F6BFF"))).apply { cornerRadius = Ui.dp(26f) }
            clipToOutline = true
        }
        fun friend(pic: Int, side: Int, off: Float) = stage.addView(ImageView(ctx).apply {
            setImageResource(pic); scaleType = ImageView.ScaleType.FIT_START; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }, FrameLayout.LayoutParams(Ui.dpi(150f), Ui.dpi(200f), Gravity.TOP or side).apply { topMargin = Ui.dpi(68f); if (side == Gravity.START) leftMargin = Ui.dpi(off) else rightMargin = Ui.dpi(off) })
        friend(R.drawable.tf_live_talk, Gravity.START, -6f)
        friend(R.drawable.tf_live_dance, Gravity.END, -16f)
        val words = LinearLayout(ctx).apply { orientation = VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        words.addView(title, LayoutParams(-1, -2))
        words.addView(Tf.t(ctx, "When your friend buys for the first time", 13f, Ui.c("#E6DFFF"), false).apply { gravity = Gravity.CENTER }, LayoutParams(-1, -2).apply { topMargin = Ui.dpi(2f) })
        stage.addView(words, FrameLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(16f); leftMargin = Ui.dpi(12f); rightMargin = Ui.dpi(12f) })
        stage.addView(ShineCoin(ctx, "home/tf_coin.png"), FrameLayout.LayoutParams(Ui.dpi(58f), Ui.dpi(58f), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = Ui.dpi(86f) })
        stage.addView(Tf.t(ctx, "Share", 16f, One.DEEP).apply {
            gravity = Gravity.CENTER; background = Tf.box(Color.WHITE, 999f); contentDescription = "Share True Find"
            setOnClickListener { doShare() }; Ui.pressable(this, .97f)
        }, FrameLayout.LayoutParams(Ui.dpi(134f), Ui.dpi(44f), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = Ui.dpi(165f) })
        addView(stage, LayoutParams(-1, Ui.dpi(226f)))
        // three small signs
        val row = LinearLayout(ctx).apply { orientation = HORIZONTAL }
        for ((ic, a, b) in listOf(Triple(Lu.ShieldCheck, "Secure", "Google Play"), Triple("<path d=\"M13 2 3 14h9l-1 8 10-12h-9z\"/>", "Instant", "Coins at once"), Triple(Lu.Lock, "Private", "No card details"))) {
            val c = LinearLayout(ctx).apply { orientation = VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; contentDescription = "$a. $b" }
            c.addView(ImageView(ctx).apply { setImageDrawable(Tf.lu(ic, One.DEEP, 25f, 2f)) }, LayoutParams(-2, -2))
            c.addView(Tf.t(ctx, a, 13.5f, One.INK).apply { gravity = Gravity.CENTER }, LayoutParams(-1, -2).apply { topMargin = Ui.dpi(6f) })
            c.addView(Tf.t(ctx, b, 12f, One.SUB, false).apply { gravity = Gravity.CENTER }, LayoutParams(-1, -2).apply { topMargin = Ui.dpi(1f) })
            row.addView(c, LayoutParams(0, -2, 1f))
        }
        addView(row, LayoutParams(-1, -2).apply { topMargin = Ui.dpi(24f) })
        addView(One.btn(ctx, "Help & support", "second", Tf.lu(Lu.Headphones, One.DEEP, 20f, 2.2f), 15.5f) { help() }, LayoutParams(-1, Ui.dpi(48f)).apply { topMargin = Ui.dpi(22f) })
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

    private fun draw() { title.text = "Bring a friend, get ${GiftSheet.coins(reward)}" }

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
