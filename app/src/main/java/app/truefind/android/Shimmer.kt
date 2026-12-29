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

    // Owner, 28 Dec 2026: "ये लोडिंग वाला पेज हर एक जगह पर" — every page that loads shows its own outline, not a round loader.
    private fun v(ctx: Context, pad: Float = 0f) = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dpi(pad), 0, Ui.dpi(pad), 0); contentDescription = "Loading" }

    /** [n] rows of a list (people, history), each on the app's white card, or bare when they sit in one card already */
    fun rows(ctx: Context, n: Int, bare: Boolean = false): View {
        val c = v(ctx)
        repeat(n) { i ->
            val r = listRow(ctx)
            if (bare) { r.background = null; r.setPadding(0, Ui.dpi(11f), 0, Ui.dpi(11f)) }
            c.addView(r, LinearLayout.LayoutParams(-1, -2).apply { if (!bare && i > 0) topMargin = Ui.dpi(10f) })
        }
        return c
    }

    /** the Wallet: a title and two lines of three coin packages */
    fun packs(ctx: Context): View {
        val c = v(ctx)
        c.addView(Block(ctx, 8f), LinearLayout.LayoutParams(Ui.dpi(140f), Ui.dpi(20f)).apply { bottomMargin = Ui.dpi(14f) })
        repeat(3) { i ->
            val line = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            repeat(3) { k ->
                val card = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; background = One.card(); setPadding(0, Ui.dpi(16f), 0, 0) }
                card.addView(Block(ctx, 12f), LinearLayout.LayoutParams(Ui.dpi(58f), Ui.dpi(36f)))
                card.addView(Block(ctx, 7f), LinearLayout.LayoutParams(Ui.dpi(50f), Ui.dpi(15f)).apply { topMargin = Ui.dpi(12f) })
                card.addView(Block(ctx, 7f), LinearLayout.LayoutParams(Ui.dpi(64f), Ui.dpi(14f)).apply { topMargin = Ui.dpi(12f) })
                line.addView(card, LinearLayout.LayoutParams(0, Ui.dpi(132f), 1f).apply { if (k > 0) leftMargin = Ui.dpi(10f) })
            }
            c.addView(line, LinearLayout.LayoutParams(-1, -2).apply { if (i > 0) topMargin = Ui.dpi(10f) })
        }
        return c
    }

    /** Open Chat: faces and their words, left and right */
    fun chat(ctx: Context): View {
        val c = v(ctx)
        val w = floatArrayOf(190f, 150f, 220f, 130f, 176f, 160f)
        w.forEachIndexed { i, wide ->
            val mine = i % 2 == 1
            val r = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = (if (mine) Gravity.END else Gravity.START) or Gravity.CENTER_VERTICAL }
            val face = Block(ctx, 0f, round = true); val words = Block(ctx, 19f)
            val fl = LinearLayout.LayoutParams(Ui.dpi(44f), Ui.dpi(44f)); val wl = LinearLayout.LayoutParams(Ui.dpi(wide), Ui.dpi(if (i % 3 == 2) 72f else 52f))
            if (mine) { wl.rightMargin = Ui.dpi(10f); r.addView(words, wl); r.addView(face, fl) } else { wl.leftMargin = Ui.dpi(10f); r.addView(face, fl); r.addView(words, wl) }
            c.addView(r, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(18f) })
        }
        return c
    }

    /** a page to fill in or read (Verification, a profile's form): a title, two lines, boxes under it, the button */
    fun form(ctx: Context, boxes: Int = 4): View {
        val c = v(ctx)
        c.addView(Block(ctx, 8f), LinearLayout.LayoutParams(Ui.dpi(190f), Ui.dpi(22f)))
        c.addView(Block(ctx, 6f), LinearLayout.LayoutParams(-1, Ui.dpi(13f)).apply { topMargin = Ui.dpi(12f) })
        c.addView(Block(ctx, 6f), LinearLayout.LayoutParams(Ui.dpi(210f), Ui.dpi(13f)).apply { topMargin = Ui.dpi(8f) })
        repeat(boxes) { i ->
            c.addView(Block(ctx, 6f), LinearLayout.LayoutParams(Ui.dpi(96f), Ui.dpi(13f)).apply { topMargin = Ui.dpi(if (i == 0) 26f else 18f) })
            c.addView(Block(ctx, One.R_FIELD), LinearLayout.LayoutParams(-1, Ui.dpi(50f)).apply { topMargin = Ui.dpi(9f) })
        }
        c.addView(Block(ctx, 999f), LinearLayout.LayoutParams(-1, Ui.dpi(One.BTN)).apply { topMargin = Ui.dpi(26f) })
        return c
    }

    /** a list of the best: the three on the podium, then rows */
    fun board(ctx: Context): View {
        val c = v(ctx, 16f)
        val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.BOTTOM }
        for (d in floatArrayOf(72f, 92f, 72f)) {
            val one = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
            one.addView(Block(ctx, 0f, round = true), LinearLayout.LayoutParams(Ui.dpi(d), Ui.dpi(d)))
            one.addView(Block(ctx, 7f), LinearLayout.LayoutParams(Ui.dpi(58f), Ui.dpi(13f)).apply { topMargin = Ui.dpi(10f) })
            top.addView(one, LinearLayout.LayoutParams(0, -2, 1f))
        }
        c.addView(top, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(18f); bottomMargin = Ui.dpi(24f) })
        c.addView(rows(ctx, 5), LinearLayout.LayoutParams(-1, -2))
        return c
    }

    /** a white room (Live Dance): its top, the two stages, the words under them */
    fun room(ctx: Context): View {
        val c = v(ctx, 14f)
        val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(Block(ctx, 0f, round = true), LinearLayout.LayoutParams(Ui.dpi(40f), Ui.dpi(40f)))
        top.addView(Block(ctx, 7f), LinearLayout.LayoutParams(Ui.dpi(140f), Ui.dpi(16f)).apply { leftMargin = Ui.dpi(12f) })
        c.addView(top, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(10f) })
        repeat(2) { c.addView(Block(ctx, 22f), LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = Ui.dpi(12f) }) }
        repeat(3) { i -> c.addView(Block(ctx, 7f), LinearLayout.LayoutParams(Ui.dpi(210f - i * 34f), Ui.dpi(14f)).apply { topMargin = Ui.dpi(if (i == 0) 18f else 10f) }) }
        c.addView(Block(ctx, 999f), LinearLayout.LayoutParams(-1, Ui.dpi(46f)).apply { topMargin = Ui.dpi(18f); bottomMargin = Ui.dpi(14f) })
        return c
    }

    /** a small list inside a pop-up from below: in a box of its own, so the page can tell it from the answer */
    fun inSheet(ctx: Context, n: Int = 4): FrameLayout = FrameLayout(ctx).apply { addView(rows(ctx, n, bare = true), FrameLayout.LayoutParams(-1, -2)) }

    /** Explore: the round faces with their names, where the people will float */
    fun faces(ctx: Context): View = object : FrameLayout(ctx) {
        // x, y (of the page) and size (of its width)
        val at = floatArrayOf(.24f, .16f, .37f, .75f, .20f, .30f, .50f, .40f, .39f, .17f, .57f, .31f, .84f, .55f, .28f, .33f, .77f, .34f, .73f, .77f, .31f)
        init { contentDescription = "Loading"; repeat(at.size / 3) { addView(Block(ctx, 0f, round = true)); addView(Block(ctx, 7f)) } }
        override fun onMeasure(w: Int, h: Int) {
            setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h))
            for (i in 0 until at.size / 3) {
                val d = (measuredWidth * at[i * 3 + 2]).toInt()
                getChildAt(i * 2).measure(MeasureSpec.makeMeasureSpec(d, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(d, MeasureSpec.EXACTLY))
                getChildAt(i * 2 + 1).measure(MeasureSpec.makeMeasureSpec(d / 2, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(Ui.dpi(13f), MeasureSpec.EXACTLY))
            }
        }
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            for (i in 0 until at.size / 3) {
                val f = getChildAt(i * 2); val n = getChildAt(i * 2 + 1)
                val x = (width * at[i * 3]).toInt(); val y = (height * at[i * 3 + 1]).toInt()
                f.layout(x - f.measuredWidth / 2, y - f.measuredHeight / 2, x + f.measuredWidth / 2, y + f.measuredHeight / 2)
                n.layout(x - n.measuredWidth / 2, f.bottom + Ui.dpi(9f), x + n.measuredWidth / 2, f.bottom + Ui.dpi(9f) + n.measuredHeight)
            }
        }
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
