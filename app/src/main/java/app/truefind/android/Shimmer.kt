package app.truefind.android

import androidx.core.graphics.toColorInt

import android.content.Context
import app.truefind.android.login.CssBox
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout

/**
 * The shimmer loading look (owner, 4 Dec 2026): while a photo, a card or the Profile page is on its way, its place
 * shows in soft lavender (#EDE9FE) with a light band (white at 60 %) sliding left → right every 1.5 s, in the
 * exact round corners / circle of what will come — instead of a blank grey place or a spinner.
 * Still (no band) when the phone's animations are off.
 */
object TfShimmer {
    val BASE = "#EDE9FE".toColorInt()
    private val LIGHT = Color.argb(153, 255, 255, 255)
    private val CLEAR = Color.argb(0, 245, 243, 255)
    const val PERIOD = 1500L

    // Reuse the color stops and move the gradient instead of making a shader per frame.
    private class Band {
        val gradient = LinearGradient(0f, 0f, 1f, 0f, intArrayOf(CLEAR, LIGHT, CLEAR),
            floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP)
        val transform = android.graphics.Matrix()
    }
    private val bands = object : ThreadLocal<Band>() {
        override fun initialValue(): Band = Band()
    }

    /** paints the shimmer into [r] (corner [rad]) at the time [now] (ms) */
    fun paint(c: Canvas, r: RectF, rad: Float, p: Paint, now: Long) {
        val w = r.width()
        p.shader = null
        p.color = BASE
        c.drawRoundRect(r, rad, rad, p)
        if (Lite.reducedMotion || w <= 0f) return
        val f = (now % PERIOD).toFloat() / PERIOD
        // the band (as wide as the block) runs from fully left of it to fully right of it
        val mid = r.left - .5f * w + 2f * w * f
        val band = bands.get() ?: return
        band.transform.setScale(w, 1f)
        band.transform.postTranslate(mid - .5f * w, 0f)
        band.gradient.setLocalMatrix(band.transform)
        p.shader = band.gradient
        c.drawRoundRect(r, rad, rad, p)
        p.shader = null
    }

    /** a shimmering block: [radiusDp] corners, or a circle when [round] */
    class Block(ctx: Context, private val radiusDp: Float, private val round: Boolean = false) : LoopView(ctx, PERIOD) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            r.set(0f, 0f, w, h)
            val rad = if (round) minOf(w, h) / 2f else minOf(Ui.dp(radiusDp), h / 2f)
            // every block of a page shows the same band at the same moment (one wave over the page)
            TfShimmer.paint(c, r, rad, p, android.os.SystemClock.uptimeMillis())
        }
    }

    /**
     * A Home ticket card while the people load: the card's white ticket with its border and round corners,
     * the round photo, the name and the button — each a shimmering block. [m]: Home's zoom.
     */
    fun homeCard(ctx: Context, m: Zm): View {
        val card = FrameLayout(ctx).apply {
            background = CssBox(Color.WHITE, 18f * m.z, 1.5f * m.z, "#ECE6FB".toColorInt())
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            contentDescription = "Loading"
        }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        col.addView(Block(ctx, 0f, round = true), LinearLayout.LayoutParams(m.pi(72f), m.pi(72f)).apply { topMargin = m.pi(16f) })
        col.addView(View(ctx).apply { background = Tf.dashedBox(Color.TRANSPARENT, 0f, 1f, "#E5DDFA".toColorInt()) },
            LinearLayout.LayoutParams(-1, m.pi(1.5f)).apply { topMargin = m.pi(16f) })
        col.addView(Block(ctx, 999f), LinearLayout.LayoutParams(m.pi(58f), m.pi(13f)).apply { topMargin = m.pi(10f) })
        col.addView(Block(ctx, 10f), LinearLayout.LayoutParams(-1, m.pi(34f)).apply { topMargin = m.pi(10f); leftMargin = m.pi(9f); rightMargin = m.pi(9f) })
        card.addView(col, FrameLayout.LayoutParams(-1, -1))
        return card
    }

    /** a row of a list on its way (a round picture, two lines, a number at the right), on the app's white card */
    fun listRow(ctx: Context, end: Boolean = true): View {
        val r = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = One.card(); setPadding(Ui.dpi(12f), Ui.dpi(12f), Ui.dpi(14f), Ui.dpi(12f))
            contentDescription = "Loading"
        }
        r.addView(Block(ctx, 0f, round = true), LinearLayout.LayoutParams(Ui.dpi(36f), Ui.dpi(36f)))
        val c = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        c.addView(Block(ctx, 6f), LinearLayout.LayoutParams(Ui.dpi(140f), Ui.dpi(13f)))
        c.addView(Block(ctx, 6f), LinearLayout.LayoutParams(Ui.dpi(96f), Ui.dpi(11f)).apply { topMargin = Ui.dpi(8f) })
        r.addView(c, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = Ui.dpi(12f) })
        if (end) r.addView(Block(ctx, 6f), LinearLayout.LayoutParams(Ui.dpi(48f), Ui.dpi(14f)))
        return r
    }

    /** one premium template card's place on Profile (card + its name + its price line), while the shop loads */
    fun templateTile(ctx: Context, cardW: Int, cardH: Int): View {
        val tile = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        tile.addView(Block(ctx, 14f), LinearLayout.LayoutParams(cardW, cardH))
        tile.addView(Block(ctx, 999f), LinearLayout.LayoutParams((cardW * .72f).toInt(), Ui.dpi(12f)).apply { topMargin = Ui.dpi(9f) })
        tile.addView(Block(ctx, 999f), LinearLayout.LayoutParams((cardW * .4f).toInt(), Ui.dpi(11f)).apply { topMargin = Ui.dpi(6f) })
        return tile
    }

    /**
     * The whole Profile page's outline while it loads the first time (replaces the spinner in the middle): the top
     * (round photo, name, Online, place, numbers), the bio box, the three tiles, Templates, the cards and the photos.
     */
    fun profilePage(ctx: Context): View {
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dpi(16f), Ui.dpi(58f), Ui.dpi(16f), Ui.dpi(20f)); contentDescription = "Loading your profile" }
        val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(Block(ctx, 0f, round = true), LinearLayout.LayoutParams(Ui.dpi(118f), Ui.dpi(118f)))
        val lines = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        lines.addView(Block(ctx, 8f), LinearLayout.LayoutParams(Ui.dpi(120f), Ui.dpi(22f)))
        lines.addView(Block(ctx, 6f), LinearLayout.LayoutParams(Ui.dpi(64f), Ui.dpi(13f)).apply { topMargin = Ui.dpi(10f) })
        lines.addView(Block(ctx, 999f), LinearLayout.LayoutParams(Ui.dpi(132f), Ui.dpi(26f)).apply { topMargin = Ui.dpi(10f) })
        lines.addView(Block(ctx, 10f), LinearLayout.LayoutParams(-1, Ui.dpi(36f)).apply { topMargin = Ui.dpi(12f) })
        top.addView(lines, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = Ui.dpi(14f) })
        col.addView(top, LinearLayout.LayoutParams(-1, -2))
        col.addView(Block(ctx, 16f), LinearLayout.LayoutParams(-1, Ui.dpi(86f)).apply { topMargin = Ui.dpi(22f) })
        fun row(n: Int, h: Float, r: Float, gapTop: Float) {
            val line = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            for (i in 0 until n) line.addView(Block(ctx, r), LinearLayout.LayoutParams(0, Ui.dpi(h), 1f).apply { if (i > 0) leftMargin = Ui.dpi(9f) })
            col.addView(line, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(gapTop) })
        }
        row(3, 92f, 16f, 12f)
        col.addView(Block(ctx, 16f), LinearLayout.LayoutParams(-1, Ui.dpi(52f)).apply { topMargin = Ui.dpi(12f) })
        row(3, 150f, 14f, 12f)
        col.addView(Block(ctx, 8f), LinearLayout.LayoutParams(Ui.dpi(90f), Ui.dpi(18f)).apply { topMargin = Ui.dpi(22f) })
        row(3, 104f, 14f, 10f)
        return col
    }
}
