package app.truefind.android

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.view.View
import androidx.core.graphics.PathParser
import androidx.core.graphics.withSave
import kotlin.math.ceil
import kotlin.math.min

/**
 * True Find's one and only logo (final, owner, 23 Dec 2026): six sound bars with the verified badge in front, TRUE in dark
 * ink and FIND in purple. Drawn from curves, so it is sharp at every size. The app icon (ic_launcher_fg.xml), the
 * notification mark (ic_stat_tf.xml) and the website's /icons/logo.svg have the same shapes: never another logo beside it.
 */
object Brand {
    /** the logo's own box: wide and high */
    private const val W = 1476.1f
    private const val H = 322.3f
    /** wide ÷ high */
    const val RATIO = W / H

    private fun shape(d: String): Path = PathParser.createPathFromPathData(d).apply { fillType = Path.FillType.EVEN_ODD }
    private const val BARS = "M31.7 176.9L31.7 126.1C31.7 111 12.1 104.5 3.1 116.7C1.1 119.4 0 122.7 0 126.1L0 176.9C0 192 19.6 198.5 28.6 186.3C30.6 183.6 31.7 180.3 31.7 176.9ZM88.5 225.7L88.5 77.4C88.5 62.2 68.9 55.7 59.9 67.9C57.9 70.6 56.8 74 56.8 77.4L56.8 225.7C56.8 240.8 76.4 247.3 85.4 235.1C87.4 232.4 88.5 229 88.5 225.7ZM145.3 287.2L145.3 15.9C145.3 0.7 125.7 -5.8 116.7 6.4C114.7 9.1 113.6 12.5 113.6 15.9L113.6 287.2C113.6 290.5 114.7 293.9 116.7 296.6C125.7 308.8 145.3 302.3 145.3 287.2ZM202.1 180.3L202.1 97.7C202.1 94.2 201 90.8 198.8 88C189.7 75.9 170.4 82.7 170.4 97.7L170.4 205.3C170.4 219.2 188.3 227.3 194.2 215.4C194.7 214.4 195.1 213.3 195.2 212.2C195.9 206.5 195.5 200.6 196.8 194.9C197.5 192 198.5 189.2 200 186.6C200.5 185.6 201.1 184.7 201.5 183.6C201.9 182.6 202.1 181.4 202.1 180.3ZM227.2 168.8C227.2 171.2 229.7 171 231.3 170.9C232.7 170.8 234 170.8 235.3 170.7C236.6 170.6 238.5 170.9 239.7 170.2C240.7 169.7 241.6 168.7 242.4 168C247.2 163.8 251.7 159.2 257.3 156.2C258.2 155.7 258.9 155.1 258.9 154L258.9 59.1C258.9 55.7 257.8 52.5 255.8 49.7C247.1 37.4 227.2 43.8 227.2 59.1L227.2 168.8ZM284 154.4C284 154.5 284 154.7 284 154.8C284.2 155.4 284.5 155.9 285 156.2C287.1 157.6 289.2 158.8 291.2 160.3C293.5 162.2 300.9 169.4 302.5 170.2C303.6 170.9 306.1 170.7 307.4 170.7C308.6 170.8 309.8 170.8 311 170.9C312.8 171 315.7 171.5 315.7 168.9L315.7 125.4C315.7 122 314.6 118.7 312.6 116C303.9 103.6 284 110.1 284 125.4L284 154.4Z"
    private val bars by lazy { shape(BARS) }
    /** each sound bar on its own, with the middle of its height (the opening screen moves them one after another) */
    private val eachBar by lazy { BARS.split("Z").filter { it.isNotBlank() }.map { shape(it + "Z") }.map { p -> p to android.graphics.RectF().also { p.computeBounds(it, true) }.centerY() } }
    private val badge by lazy { shape("M346.9 245.8C346.2 237.1 334.7 230.6 331 222.9C326.7 214.4 331.2 200.5 325.1 193.4C323.9 191.9 322 190.7 320.1 190.1C312 187.5 301.1 190.5 293.7 186.1C286.7 182 279.4 170.7 271.1 170.7C262.8 170.7 255.5 182 248.5 186.1C241.1 190.5 230.2 187.5 222.1 190.1C220.2 190.7 218.3 191.9 217.1 193.4C211 200.5 215.5 214.4 211.2 222.9C207.5 230.6 194.6 238.2 195.3 247.2C196 255.9 207.5 262.4 211.2 270.1C215.5 278.6 211 292.5 217.1 299.6C218.3 301.1 220.2 302.3 222.1 302.9C230.2 305.5 241.1 302.5 248.5 306.9C255.5 311 262.8 322.3 271.1 322.3C279.4 322.3 286.7 311 293.7 306.9C301.1 302.5 312 305.5 320.1 302.9C322 302.3 323.9 301.1 325.1 299.6C331.2 292.5 326.7 278.6 331 270.1C334.7 262.4 347.6 254.8 346.9 245.8ZM238.5 253.6C232.4 247.5 241.6 238.2 247.7 244.3L261.1 257.7L294.9 223.3C301 217.1 310.3 226.3 304.3 232.4L265.8 271.5C263.3 274.1 259.1 274.1 256.5 271.6L238.5 253.6Z") }
    private val nameTrue by lazy { shape("M438.1 75.2L567.1 75.2L567.1 105.8L520 105.8L520 231L485.1 231L485.1 105.8L438.1 105.8ZM585.4 75.2L644.1 75.2C651.6 75.2 655.9 75.6 659.9 76.2C684.2 80.3 699.6 97.9 699.6 121.8C699.6 143.3 687 159.5 665.5 165.8L662.6 166.6L709.6 231L668.9 231L624.8 168.2L620 168.2L620 231L585.4 231ZM620 102.6L620 142.2L632.5 142.2C645.7 142.2 648 142.1 651.5 141.1C670 135.8 670.7 109.8 652.5 104C648.1 102.6 647.8 102.6 633.4 102.6ZM722.1 75.2L756.8 75.2L756.8 163.8C756.8 171.8 757 176.2 757.7 179.8C760.5 193.5 770.7 201.8 785.8 201.8C800.9 201.8 811.1 193.5 813.9 179.8C814.6 176.2 814.8 171.8 814.8 163.8L814.8 75.2L849.6 75.2L849.6 165.8C849.6 170.8 849.5 174 849.1 177.1C845.4 209.5 823.8 230.5 791.5 233C787.7 233.3 784 233.3 780.2 233C747.9 230.5 726.3 209.5 722.6 177.1C722.2 174 722.1 170.8 722.1 165.8ZM876.1 75.2L985.1 75.2L985.1 105.5L910.9 105.5L910.9 137.2L977.5 137.2L977.5 166.2L910.9 166.2L910.9 200.8L986.6 200.8L986.6 231L876.1 231Z") }
    private val nameFind by lazy { shape("M1011.6 75.2L1108.3 75.2L1108.3 95.4L1033.1 95.4L1033.1 143.5L1103.6 143.5L1103.6 163.4L1033.1 163.4L1033.1 231L1011.6 231ZM1133.8 75.2L1155.3 75.2L1155.3 231L1133.8 231ZM1189.6 75.2L1205.6 75.2L1287.8 189.8L1287.8 75.2L1309.3 75.2L1309.3 231L1292.8 231L1211.1 117.2L1211.1 231L1189.6 231ZM1343.6 75.2L1390.1 75.2C1402.1 75.2 1407.1 75.6 1413.1 76.8C1447.7 83 1472.7 110 1475.9 144.8C1476.4 150.4 1476.4 156 1475.9 161.5C1472.7 196.2 1447.7 223.2 1413.1 229.5C1407.1 230.7 1402.1 231 1390.1 231L1343.6 231ZM1365.1 95.5L1365.1 210.5L1387.1 210.5C1399.1 210.5 1404.5 210.3 1409.7 209.5C1434.5 205.3 1451.7 186 1453.7 159.8C1454.1 155.2 1454.1 150.8 1453.7 146.2C1451.7 120 1434.5 100.6 1409.7 96.5C1404.5 95.6 1399.1 95.5 1387.1 95.5Z") }

    private val violet = Ui.c("#6D28D9")
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ui.c("#0F172A") }
    private val purple = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = violet }
    private val sound = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(0f, 0f, 0f, 303f, intArrayOf(Ui.c("#4F1487"), Ui.c("#8338EE"), Ui.c("#4F1487")), null, Shader.TileMode.CLAMP)
    }

    /** the whole logo, [h] high, from its top left corner */
    fun draw(c: Canvas, left: Float, top: Float, h: Float) = c.withSave {
        translate(left, top); scale(h / H, h / H)
        drawPath(bars, sound); drawPath(badge, purple)
        drawPath(nameTrue, ink); drawPath(nameFind, purple)
    }

    private val snow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE }
    /** the whole logo in white, for the purple stage (sign-up) */
    fun drawWhite(c: Canvas, left: Float, top: Float, h: Float) = c.withSave {
        translate(left, top); scale(h / H, h / H)
        drawPath(bars, snow); drawPath(badge, snow); drawPath(nameTrue, snow); drawPath(nameFind, snow)
    }

    /** the sign alone (bars and badge) is this wide for a height of 1 */
    const val MARK_RATIO = 346.9f / H
    val barCount get() = eachBar.size
    /** the sign alone, [h] high, from its top left corner: every bar as tall as [bar] says (1 = its own height), the badge at [tick]; [level]: all bars grow from one line */
    fun drawMark(c: Canvas, left: Float, top: Float, h: Float, tick: Float, level: Boolean = false, bar: (Int) -> Float) = c.withSave {
        translate(left, top); scale(h / H, h / H)
        eachBar.forEachIndexed { i, (p, mid) -> withSave { scale(1f, bar(i), 0f, if (level) PLAIN_H / 2f else mid); drawPath(p, sound) } }
        if (tick > 0.01f) { scale(tick, tick, 271.1f, 246.5f); drawPath(badge, purple) }
    }
    /** the six bars whole, without the badge and without the bite it takes out of them: left edge, top (the bottom mirrors it) */
    private val plain = floatArrayOf(0f, 110.4f, 56.8f, 61.6f, 113.6f, 0f, 170.4f, 82.3f, 227.2f, 43.6f, 284f, 109.6f)
    private const val PLAIN_W = 31.7f
    private const val PLAIN_H = 303f
    /** wide ÷ high of the bars alone */
    const val BARS_RATIO = 315.7f / PLAIN_H
    /** the bars alone in one paint; [h] is the height of the whole SIGN (so they stand exactly on the sign's own bars) */
    fun drawBars(c: Canvas, left: Float, top: Float, h: Float, p: Paint, bar: (Int) -> Float) {
        val k = h / H
        for (i in 0 until 6) {
            val x = left + plain[i * 2] * k; val half = (PLAIN_H / 2f - plain[i * 2 + 1]) * bar(i) * k; val mid = top + PLAIN_H / 2f * k
            // (nothing shared here: the opening film draws on a thread of its own while a page may draw a loading sign)
            c.drawRoundRect(x, mid - half, x + PLAIN_W * k, mid + half, PLAIN_W * k / 2f, PLAIN_W * k / 2f, p)
        }
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shade = android.graphics.Matrix()
    private val run by lazy { LinearGradient(0f, 0f, 0f, 1f, intArrayOf(Ui.c("#4F1487"), Ui.c("#8338EE"), Ui.c("#4F1487")), null, Shader.TileMode.CLAMP) }
    /**
     * The loading sign (owner, 29 Dec 2026, his pick 5 "भरता रंग", without the badge): the logo's bars pale, the colour rises
     * in them like water and sinks again. Purple loaders are in the logo's own run of purple, others (white on a button) in theirs.
     */
    fun drawLoading(c: Canvas, cx: Float, cy: Float, size: Float, color: Int, ms: Long) {
        if (size <= 0f) return
        val h = size * .92f; val k = h / PLAIN_H; val left = cx - h * BARS_RATIO / 2f; val top = cy - h / 2f
        val sign = h * H / PLAIN_H
        val r = android.graphics.Color.red(color); val g = android.graphics.Color.green(color); val b = android.graphics.Color.blue(color)
        val own = b > r && r > g && b - g > 60 && g < 150      // one of the app's purples
        val a = android.graphics.Color.alpha(color)
        fill.shader = null; fill.color = color; fill.alpha = a * (if (own) 48 else 82) / 255
        drawBars(c, left, top, sign, fill) { 1f }
        val t = (ms % 2200L).toFloat()
        // (the phone's animations are off, e.g. by its battery saver: the sign stands full, never pale and stuck)
        val level = if (Lite.reducedMotion) 1f else if (t < 1700f) io(t / 1700f) else 1f - io((t - 1700f) / 500f)
        if (own) { shade.setScale(1f, h); shade.postTranslate(0f, top); run.setLocalMatrix(shade); fill.shader = run }
        fill.alpha = a
        val water = top + h - level * h * 1.06f
        for (i in 0 until 6) {
            val x = left + plain[i * 2] * k; val w = PLAIN_W * k; val half = (PLAIN_H / 2f - plain[i * 2 + 1]) * k
            val y = water + kotlin.math.sin(i * 1.15f + ms % 100000L / 111f) * h * .03f
            if (y >= cy + half) continue
            c.save(); c.clipRect(x - 1f, y, x + w + 1f, cy + half + 1f)
            c.drawRoundRect(x, cy - half, x + w, cy + half, w / 2f, w / 2f, fill)
            c.restore()
        }
        fill.shader = null
    }
    private fun io(x: Float) = if (x < .5f) 4f * x * x * x else 1f - (2f - 2f * x).let { it * it * it } / 2f

    /** the name alone (TRUE FIND) of a logo [h] high whose top left corner is [left], [top]; [seen] 0..1 */
    fun drawName(c: Canvas, left: Float, top: Float, h: Float, seen: Float) {
        if (seen <= 0f) return
        c.withSave {
            translate(left, top); scale(h / H, h / H)
            val a = (255 * seen).toInt().coerceIn(0, 255)
            ink.alpha = a; purple.alpha = a
            drawPath(nameTrue, ink); drawPath(nameFind, purple)
            ink.alpha = 255; purple.alpha = 255
        }
    }
}

/** the logo on a light page, [heightDp] high (smaller where the row has less room, never cut) */
class BrandLogo(ctx: Context, heightDp: Float) : View(ctx) {
    private val high = Ui.dp(heightDp)
    init { contentDescription = "True Find"; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val full = high * Brand.RATIO
        val mode = MeasureSpec.getMode(widthMeasureSpec); val room = MeasureSpec.getSize(widthMeasureSpec).toFloat()
        val w = if (mode == MeasureSpec.UNSPECIFIED) full else min(full, room)
        setMeasuredDimension(if (mode == MeasureSpec.EXACTLY) room.toInt() else ceil(w).toInt(), ceil(w / Brand.RATIO).toInt())
    }
    override fun onDraw(canvas: Canvas) { super.onDraw(canvas); Brand.draw(canvas, 0f, 0f, min(high, width / Brand.RATIO)) }
}
