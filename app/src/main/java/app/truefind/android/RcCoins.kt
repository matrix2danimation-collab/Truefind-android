package app.truefind.android

import android.content.Context
import android.text.SpannableStringBuilder
import android.text.Spanned
import org.json.JSONObject

/**
 * Reconnect is paid with True Find coins (owner, 7 Dec 2026: "रिकनेक्ट का वॉलेट ख़त्म … पैसे की जगह कॉइन"): a price is the
 * number with the small TF coin (his flat TF coin picture, home/tf_coin_sm.png) right after it — "149 ⬤" — the way
 * [RcBolt.after] puts the green bolt after a count of Reconnects.
 */
object RcCoins {
    /** [text] with the TF coin after it, [hDp] tall */
    fun after(ctx: Context, text: CharSequence, hDp: Float, gapDp: Float = 4f): CharSequence {
        val d = CoinPicDrawable(ctx, hDp).apply { setBounds(0, 0, Ui.dpi(hDp), Ui.dpi(hDp)) }
        val s = SpannableStringBuilder(text).append("⁠￼")
        s.setSpan(IconSpan(d, Ui.dpi(gapDp), true), s.length - 1, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return s
    }

    /** [before] + "149 ⬤" + [rest] */
    fun price(ctx: Context, before: String, coins: Int, hDp: Float, rest: String = ""): CharSequence {
        val s = SpannableStringBuilder(after(ctx, "$before$coins", hDp, 3f))
        if (rest.isNotEmpty()) s.append(rest)
        return s
    }

    /**
     * The coins a member can pay a plan with: the BOUGHT ones (free coins work only on voice calls — owner, 7 Dec 2026).
     * From getRequestCredits' "coins" ({ total, paid, free }) or a wallet row ({ coins, free_coins }); null: not known.
     */
    fun paidOf(d: JSONObject?): Double? {
        if (d == null) return null
        d.optJSONObject("coins")?.let { c -> if (c.has("paid")) return c.optDouble("paid", 0.0).coerceAtLeast(0.0) }
        if (!d.has("coins") || d.opt("coins") is JSONObject) return null
        val all = d.optDouble("coins", 0.0).coerceAtLeast(0.0)
        val free = d.optDouble("free_coins", 0.0).coerceIn(0.0, all)
        return all - free
    }

    /** the free part, the same way (0 when not known) */
    fun freeOf(d: JSONObject?): Double {
        if (d == null) return 0.0
        d.optJSONObject("coins")?.let { c -> return c.optDouble("free", 0.0).coerceAtLeast(0.0) }
        val all = d.optDouble("coins", 0.0).coerceAtLeast(0.0)
        return d.optDouble("free_coins", 0.0).coerceIn(0.0, all)
    }

    /** "200" / "12.5" (whole coins without ".0") */
    fun num(v: Double): String = if (v == Math.floor(v)) v.toLong().toString() else String.format(java.util.Locale.US, "%.1f", v)
}
