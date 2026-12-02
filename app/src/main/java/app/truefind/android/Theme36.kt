package app.truefind.android

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.util.TypedValue
import androidx.core.graphics.ColorUtils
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

    // ── the app's colours → theme 36 (the same rule the pages' own colours were changed with, 1 Dec 2026) ──
    // The app's purples become the 36 purples (the lightness kept in order: the main #6C2BD9 lands on #6C4BFF), purple-
    // tinted greys become the 36 blue-greys, dark purple text becomes the 36 navy. White, black and the colours that mean
    // something (gold coins, green online / pay, red live / missed, pink hearts, blue) stay as they are.
    private val FIXED = hashMapOf(
        0x6C2BD9 to 0x6C4BFF, 0x7C3AED to 0x7A5CFF, 0x5B21B6 to 0x5B3BE8, 0x6C0FD6 to 0x6C4BFF, 0x7D0ADE to 0x7A5CFF, 0x52049A to 0x5B3BE8, 0x4A1D96 to 0x4C34B2, 0x8A4CEC to 0x7D61FF,
        0x8B5CF6 to 0x8C73FF, 0xA78BFA to 0xA996FF, 0xC4B5FD to 0xC4B5FD, 0xDDD6FE to 0xD6CDFF, 0xEDE9FE to 0xEAE6FF,
        0xF5F3FF to 0xF0EDFF, 0x1F1235 to 0x0E1B3D, 0x6B6478 to 0x55658A, 0x7C7594 to 0x6B7A9C, 0x8F87A6 to 0x8B97B3,
        0xE6E0F0 to 0xCFD6E4, 0xEEE9F5 to 0xE2E8F2,
    )
    private val L_PTS = floatArrayOf(22f, 28f, 30f, 40f, 35f, 48f, 40f, 58f, 45f, 62f, 51f, 65f, 60f, 71f, 66f, 74f, 76f, 81f, 85f, 87f, 90f, 91f, 95f, 95f, 98f, 98f, 100f, 100f)
    private val S_PTS = floatArrayOf(28f, 52f, 40f, 56f, 48f, 62f, 58f, 92f, 65f, 100f, 100f, 100f)
    private fun lerp(pts: FloatArray, x: Float): Float {
        if (x <= pts[0]) return pts[1]
        var i = 0
        while (i + 3 < pts.size) {
            val x0 = pts[i]; val y0 = pts[i + 1]; val x1 = pts[i + 2]; val y1 = pts[i + 3]
            if (x <= x1) return if (x1 > x0) y0 + (y1 - y0) * (x - x0) / (x1 - x0) else y0
            i += 2
        }
        return pts[pts.size - 1]
    }
    private fun hsl(h: Float, s: Float, l: Float): Int = ColorUtils.HSLToColor(floatArrayOf(h, (s / 100f).coerceIn(0f, 1f), (l / 100f).coerceIn(0f, 1f)))
    private val remapped = HashMap<Int, Int>()
    /** one colour of the app's old look → its theme-36 colour (alpha kept) */
    fun remap(col: Int): Int {
        remapped[col]?.let { return it }
        val a = Color.alpha(col)
        val fixed = FIXED[col and 0xFFFFFF]
        val out = if (fixed != null) fixed else {
            val f = FloatArray(3)
            ColorUtils.colorToHSL(col or (0xFF shl 24), f)
            val h = f[0]; val s = f[1] * 100f; val l = f[2] * 100f
            when {
                l >= 99.5f || l <= 1f || h < 238f || h > 292f -> col
                s < 30f -> if (l >= 96f) hsl(220f, 45f, maxOf(l, 96.5f)) else hsl(222f, if (l < 80f) minOf(s + 4f, 26f) else minOf(s + 10f, 32f), l)
                l <= 22f -> hsl(223f, 63f, maxOf(l, 9f))
                else -> { val nl = lerp(L_PTS, l); hsl(251f, lerp(S_PTS, nl), nl) }
            }
        }
        val res = (a shl 24) or (out and 0xFFFFFF)
        remapped[col] = res
        return res
    }

    /** the 36 page: ice blue with the faint snow doodles (put it on a page's own frame, so it stays still while the page scrolls) */
    fun page(): Drawable = SnowDrawable(BG, Snow36.PAGE)
    /** the white snow of the purple parts, laid over their own background; [radiiPx] = their round corners (8 values) */
    fun heroSnow(radiiPx: FloatArray? = null): Drawable = SnowDrawable(null, Snow36.HERO, radiiPx)

    /** TrueFind Sans was Lato drawn at 92 % (now Plus Jakarta Sans at the same widths): the design's Lato px are divided by this */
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

/**
 * Theme 36's snow doodles: [base] (or nothing) and the [pattern]'s dots and flakes, the 390-wide design tile stretched to
 * the width and repeated down. Drawn as lines and dots (sharp at any size, nothing kept in memory).
 */
class SnowDrawable(private val base: Int?, private val pattern: Snow36.Pattern, private val radiiPx: FloatArray? = null) : Drawable() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val clip = Path()
    private val box = RectF()
    private var alphaK = 1f
    override fun draw(c: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        c.save()
        val r = radiiPx
        if (r != null) { clip.reset(); box.set(b); clip.addRoundRect(box, r, Path.Direction.CW); c.clipPath(clip) } else c.clipRect(b)
        if (base != null) { fill.color = base; c.drawRect(b, fill) }
        val k = b.width() / pattern.w
        var y0 = b.top.toFloat()
        val d = pattern.dots
        val flakes = pattern.flakes
        while (y0 < b.bottom) {
            c.save()
            c.translate(b.left.toFloat(), y0)
            c.scale(k, k)
            var i = 0
            while (i < pattern.dotColors.size) {
                fill.color = fade(pattern.dotColors[i]); c.drawCircle(d[i * 3], d[i * 3 + 1], d[i * 3 + 2], fill); i++
            }
            for (j in flakes.indices) {
                stroke.color = fade(pattern.flakeColors[j]); stroke.strokeWidth = pattern.flakeWidths[j]; c.drawPath(flakes[j], stroke)
            }
            c.restore()
            y0 += pattern.h * k
        }
        c.restore()
    }
    private fun fade(col: Int): Int = if (alphaK >= 1f) col else Color.argb((Color.alpha(col) * alphaK).toInt(), Color.red(col), Color.green(col), Color.blue(col))
    override fun setAlpha(alpha: Int) { alphaK = alpha / 255f; invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = if (base != null) PixelFormat.OPAQUE else PixelFormat.TRANSLUCENT
}
