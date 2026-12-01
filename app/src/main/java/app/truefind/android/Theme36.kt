package app.truefind.android

import android.content.Context
import android.graphics.Color
import android.util.TypedValue
import app.truefind.android.login.LText

/**
 * Theme 36 · "Ice Glass" (owner, 1 Dec 2026): the colours of the design he picked from the 50 themes.
 *  - Welcome, Login, OTP, Gender and Profile are drawn exactly as the design (ice-blue page, purple card, Lato).
 *  - Home, Explore, Expert Talk, Reconnect, Games, Wallet and Chat keep their own layout: only their colours and
 *    background take these values (owner: "केवल कलर और बैकग्राउंड, डिज़ाइन में कोई चेंज नहीं").
 * Green (online, Reconnect bolt, Pay), red (live, missed, errors), gold (coins) and black (the Video button,
 * the New user offer box) keep their meaning and colour.
 */
object T36 {
    /** the page: light ice blue */
    val BG = Color.parseColor("#EEF4FF")
    /** cards and sheets */
    val SURF = Color.WHITE
    /** a very light purple fill (OTP boxes, soft buttons) */
    val SURF2 = Color.parseColor("#F0EDFF")
    /** main text (deep navy) */
    val INK = Color.parseColor("#0E1B3D")
    /** second text (blue-grey, 5.3:1 on the page) */
    val MUT = Color.parseColor("#55658A")
    /** hints in text boxes */
    val PH = Color.parseColor("#8B97B3")
    /** the purple of buttons, links and the picked tab */
    val PRI = Color.parseColor("#6C4BFF")
    /** a lighter purple (gradients) */
    val PRI2 = Color.parseColor("#8C73FF")
    /** a deeper purple (pressed, the far end of gradients) */
    val PRI_D = Color.parseColor("#4C34B2")
    /** light lavender behind icons and picked rows */
    val TINT = Color.parseColor("#EAE6FF")
    /** a stronger lavender (dots that are not picked, rings) */
    val TINT2 = Color.parseColor("#D6CDFF")
    /** borders and dividers */
    val LINE = Color.parseColor("#CFD6E4")
    /** ice blue and lavender accents */
    val SKY = Color.parseColor("#7DD3FC")
    val LAV = Color.parseColor("#C4B5FD")
    /** the coloured parts (cards on Welcome, top boxes): the purple, with white words */
    val HERO = PRI
    /** second words on the purple (4.6:1) */
    val HERO_MUT = Color.parseColor("#F4F1FF")
    /** the glass cards: white, a white edge, a soft shadow */
    val GLASS = Color.argb(168, 255, 255, 255)
    val GLASS_EDGE = Color.argb(179, 255, 255, 255)

    /** TrueFind Sans is Lato drawn at 92 %: the design's Lato px are divided by this */
    const val SCALE = 0.92f

    /** colour with alpha 0..1 */
    fun a(color: Int, alpha: Float): Int = Color.argb((alpha * 255).toInt().coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    /**
     * Words in the design's own sizes: [size] and [lh] (CSS line-height, × size) are the design's Lato px,
     * [w] 400 / 700 / 900, [ls] letter spacing in px. Lines are [lh] × size tall (Lato's own "normal" is 1.2).
     */
    fun t(ctx: Context, s: CharSequence, size: Float, color: Int, w: Int = 400, lh: Float = 1.2f, ls: Float = 0f): LText = LText(ctx).apply {
        text = s
        val px = Ui.dp(size / SCALE)
        setTextSize(TypedValue.COMPLEX_UNIT_PX, px)
        setTextColor(color)
        typeface = when { w >= 900 -> Ui.black; w >= 600 -> Ui.bold; else -> Ui.regular }
        includeFontPadding = false
        if (ls != 0f) letterSpacing = Ui.dp(ls) / px
        if (lh > 0f) cssLine(Ui.dp(lh * size))
    }
}
