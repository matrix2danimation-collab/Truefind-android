package app.truefind.android

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import app.truefind.android.login.Art36
import app.truefind.android.login.CssBox
import app.truefind.android.login.Sh
import app.truefind.android.login.WK
import java.util.Calendar
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Theme 36 "Ice Glass" Home (owner, 1 Dec 2026: "वो होम पेज चेंज करके ये लगाना है", and his pick "ऊपर 36, नीचे बाकी"): the
 * top of the Home exactly as the design — Good evening / Hi, Name! with the coins pill; the big purple "Tap to talk"
 * circle with people around it and the Voice / Video switch; Online now (round photos); Top this week (three glass
 * cards). Sizes are the design's px (× [Zm]); words in the design's Lato px.
 */
object Home36 {
    private val GLASS = Color.argb(168, 255, 255, 255)
    private val GLASS_EDGE = Color.argb(179, 255, 255, 255)
    private val SHADOW = Color.argb(20, 0, 0, 0)

    /** words in the design's Lato px, scaled with the Home */
    fun tx(ctx: Context, m: Zm, s: CharSequence, size: Float, color: Int, w: Int = 400, lh: Float = 1.2f, ls: Float = 0f): TextView =
        T36.t(ctx, s, size * m.z, color, w, lh, ls * m.z)

    /** Good morning / Good afternoon / Good evening, by the phone's clock */
    fun greeting(): String {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when { h < 12 -> "Good morning"; h < 17 -> "Good afternoon"; else -> "Good evening" }
    }

    /** the 36 glass card: see-through white, a white edge, a soft shadow */
    internal fun glass(m: Zm, radius: Float): CssBox = CssBox(GLASS, radius * m.z, 1f, GLASS_EDGE, listOf(Sh(0f, 10f * m.z, 30f * m.z, 0f, SHADOW)))
    internal fun shadow(m: Zm) = listOf(Sh(0f, 10f * m.z, 30f * m.z, 0f, SHADOW))

    fun icon(ctx: Context, m: Zm, name: String, color: Int, size: Float, sw: Float = 2.2f): ImageView =
        WK.icoView(ctx, Art36.icon(name, sw), color, size * m.z).apply { layoutParams = LinearLayout.LayoutParams(m.pi(size), m.pi(size)) }

    /** a section's title line: (icon) Title ····· See all */
    fun head(ctx: Context, m: Zm, title: String, iconName: String?, link: String?, onLink: () -> Unit): View {
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        if (iconName != null) row.addView(icon(ctx, m, iconName, T36.PRI, 20f), LinearLayout.LayoutParams(m.pi(20f), m.pi(20f)).apply { rightMargin = m.pi(8f) })
        row.addView(tx(ctx, m, title, 19f, T36.INK, 900, 1.14f), LinearLayout.LayoutParams(0, -2, 1f))
        if (link != null) row.addView(tx(ctx, m, link, 14f, T36.PRI, 700).apply {
            setPadding(m.pi(6f), m.pi(6f), 0, m.pi(6f))
            setOnClickListener { onLink() }
        })
        return row
    }

    /** a round photo (one of the app's own faces) with an optional [ring] around it and the green online dot */
    @SuppressLint("ViewConstructor")
    class Face(ctx: Context, private val m: Zm, private val size: Float, private val ringW: Float, ringColor: Int, private val online: Boolean) : FrameLayout(ctx) {
        private var pic: CoverPic? = null
        private var asset = ""
        private val dot = View(ctx)
        init {
            clipChildren = false
            if (ringW > 0f) background = CssBox(ringColor, (size / 2f + ringW) * m.z)
            if (online) {
                val ds = max(12f, (size * 0.22f).roundToInt().toFloat())
                dot.background = CssBox(Color.parseColor("#22C55E"), ds / 2f * m.z, max(2f, (ds / 5f).toInt().toFloat()) * m.z, Color.WHITE)
                addView(dot, LayoutParams(m.pi(ds), m.pi(ds), Gravity.END or Gravity.BOTTOM).apply { rightMargin = m.pi(ringW); bottomMargin = m.pi(ringW) })
            }
        }
        fun set(face: String) {
            if (face == asset) return
            asset = face
            pic?.let { removeView(it) }
            val p = CoverPic(context, face, 0f, round = true)
            pic = p
            addView(p, 0, LayoutParams(m.pi(size), m.pi(size), Gravity.CENTER))
        }
        /** the whole box: the photo and its ring */
        val box: Int get() = m.pi(size + 2 * ringW)
    }

    /**
     * The "Tap to talk" button — design D "Liquid Blob" (owner, 2 Dec 2026: "4 लगा दे", D · Liquid Blob): a glossy purple
     * drop that slowly changes its shape and colour, with a soft glow; the phone icon and "Tap to talk" on it (350 × 228).
     */
    @SuppressLint("ViewConstructor")
    class Hero(ctx: Context, private val m: Zm, onTap: () -> Unit) : FrameLayout(ctx) {
        init {
            clipChildren = false
            val orb = FrameLayout(ctx).apply {
                clipChildren = false
                contentDescription = "Tap to talk"
                isClickable = true
            }
            orb.addView(Blob(ctx, m.px(88f)), LayoutParams(-1, -1))
            val words = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
            words.addView(icon(ctx, m, "phone", Color.WHITE, 42f, 2f))
            words.addView(tx(ctx, m, "Tap to talk", 20f, Color.WHITE, 900, 1.14f).apply { setShadowLayer(8f * m.z, 0f, 2f * m.z, Color.argb(70, 20, 0, 60)) },
                LinearLayout.LayoutParams(-2, -2).apply { topMargin = m.pi(8f) })
            orb.addView(words, LayoutParams(-2, -2, Gravity.CENTER))
            orb.setOnClickListener { onTap() }
            Ui.pressable(orb, 0.95f)
            addView(orb, LayoutParams(m.pi(228f), m.pi(228f)).apply { leftMargin = m.pi(61f) })
        }
        /** design D has no faces around the button (kept so Home's code stays the same) */
        @Suppress("UNUSED_PARAMETER")
        fun setFaces(list: List<String>) {}
        override fun onMeasure(w: Int, h: Int) = super.onMeasure(MeasureSpec.makeMeasureSpec(m.pi(350f), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(m.pi(228f), MeasureSpec.EXACTLY))
    }

    /**
     * The liquid drop itself (radius [r] px, drawn in the middle of the view): its edge is a smooth closed curve whose
     * radius waves a little (two slow waves, one 6 s loop that joins up exactly), filled with a purple → violet → pink
     * gradient that slowly turns and shifts its colours; a soft glow behind it, a shadow under it and a glossy shine on top.
     * Only runs while on screen (LoopView).
     */
    private class Blob(ctx: Context, private val r: Float) : LoopView(ctx, 6000L) {
        private val fill = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        private val glow = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        private val shine = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        private val rim = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE }
        private val path = android.graphics.Path()
        private val oval = android.graphics.RectF()
        private val n = 10
        private val xs = FloatArray(n); private val ys = FloatArray(n)
        private val argb = android.animation.ArgbEvaluator()
        private fun mix(a: String, b: String, k: Float) = argb.evaluate(k, Color.parseColor(a), Color.parseColor(b)) as Int

        override fun onDraw(c: android.graphics.Canvas) {
            val cx = width / 2f; val cy = height / 2f
            val w = (t * 2.0 * Math.PI).toFloat()
            val k = (0.5f - 0.5f * kotlin.math.cos(w))          // 0 → 1 → 0 over the loop (colour shift)
            // soft glow behind (bigger, lighter drop)
            glow.shader = android.graphics.RadialGradient(cx, cy + r * 0.08f, r * 1.32f,
                intArrayOf(Color.argb(105, 139, 107, 255), Color.argb(45, 160, 120, 255), Color.TRANSPARENT), floatArrayOf(0f, 0.62f, 1f), android.graphics.Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy + r * 0.08f, r * 1.32f, glow)
            // the drop's edge
            for (i in 0 until n) {
                val a = (i * 2.0 * Math.PI / n).toFloat()
                val rr = r * (1f + 0.055f * kotlin.math.sin(2 * a + w) + 0.035f * kotlin.math.sin(3 * a - 2 * w + 1f) + 0.02f * kotlin.math.sin(a + 3 * w))
                xs[i] = cx + rr * kotlin.math.cos(a); ys[i] = cy + rr * kotlin.math.sin(a)
            }
            path.reset()
            path.moveTo(xs[0], ys[0])
            for (i in 0 until n) {      // smooth curve through the points (Catmull-Rom → Bézier)
                val p0 = (i - 1 + n) % n; val p1 = i; val p2 = (i + 1) % n; val p3 = (i + 2) % n
                path.cubicTo(xs[p1] + (xs[p2] - xs[p0]) / 6f, ys[p1] + (ys[p2] - ys[p0]) / 6f,
                    xs[p2] - (xs[p3] - xs[p1]) / 6f, ys[p2] - (ys[p3] - ys[p1]) / 6f, xs[p2], ys[p2])
            }
            path.close()
            // the fill: a gradient that turns ±20° and shifts its colours
            val ang = Math.toRadians(135.0 + 20.0 * kotlin.math.sin(w)).toFloat()
            val dx = kotlin.math.cos(ang) * r; val dy = kotlin.math.sin(ang) * r
            fill.shader = android.graphics.LinearGradient(cx - dx, cy - dy, cx + dx, cy + dy,
                intArrayOf(mix("#8B6BFF", "#9F6BFF", k), mix("#5B3FE0", "#6A3FE6", k), mix("#C26BFF", "#9C5CFF", k)), floatArrayOf(0f, 0.5f, 1f), android.graphics.Shader.TileMode.CLAMP)
            fill.setShadowLayer(r * 0.22f, 0f, r * 0.2f, Color.argb(95, 74, 47, 208))
            c.drawPath(path, fill)
            // depth: darker at the bottom edge, lighter at the top edge
            rim.strokeWidth = r * 0.10f
            rim.shader = android.graphics.LinearGradient(cx, cy - r, cx, cy + r, Color.argb(70, 255, 255, 255), Color.argb(55, 20, 0, 70), android.graphics.Shader.TileMode.CLAMP)
            c.save(); c.clipPath(path); c.drawPath(path, rim); c.restore()
            // the glossy shine, top-left, moving a little with the drop
            val sx = cx - r * 0.20f + r * 0.03f * kotlin.math.sin(w); val sy = cy - r * 0.58f + r * 0.03f * kotlin.math.cos(w)
            oval.set(sx - r * 0.55f, sy - r * 0.24f, sx + r * 0.55f, sy + r * 0.24f)
            shine.shader = android.graphics.LinearGradient(0f, oval.top, 0f, oval.bottom, Color.argb(150, 255, 255, 255), Color.argb(0, 255, 255, 255), android.graphics.Shader.TileMode.CLAMP)
            c.save(); c.rotate(-16f, sx, sy); c.drawOval(oval, shine); c.restore()
        }
    }

    /** Voice | Video (250 wide): the picked one white with a soft shadow, the other see-through */
    @SuppressLint("ViewConstructor")
    class Seg(ctx: Context, private val m: Zm) : LinearLayout(ctx) {
        var video = false
            private set
        private val icons = ArrayList<ImageView>()
        private val words = ArrayList<TextView>()
        private val cells = ArrayList<LinearLayout>()
        private val names = listOf("phone" to "Voice", "video" to "Video")
        init {
            orientation = HORIZONTAL
            background = CssBox(T36.SURF2, 23f * m.z)
            setPadding(m.pi(4f), m.pi(4f), m.pi(4f), m.pi(4f))
            clipChildren = false
            for ((k, n) in names.withIndex()) {
                val cell = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER; contentDescription = n.second; isClickable = true }
                val ic = icon(ctx, m, n.first, T36.INK, 18f)
                cell.addView(ic, LayoutParams(m.pi(18f), m.pi(18f)).apply { rightMargin = m.pi(8f) })
                val w = tx(ctx, m, n.second, 15f, T36.INK, 700)
                cell.addView(w)
                cell.setOnClickListener { video = k == 1; paint() }
                addView(cell, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { if (k > 0) leftMargin = m.pi(4f) })
                cells.add(cell); icons.add(ic); words.add(w)
            }
            paint()
        }
        private fun paint() {
            for (k in cells.indices) {
                val on = (k == 1) == video
                val col = if (on) T36.INK else T36.MUT
                cells[k].background = if (on) CssBox(Color.WHITE, 19f * m.z, shadows = shadow(m)) else null
                icons[k].setImageDrawable(WK.ico(Art36.icon(names[k].first, 2.2f), col, 18f * m.z))
                words[k].setTextColor(col)
            }
        }
        override fun onMeasure(w: Int, h: Int) = super.onMeasure(MeasureSpec.makeMeasureSpec(m.pi(250f), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(m.pi(46f), MeasureSpec.EXACTLY))
    }

    /** one person in "Online now": the round photo (62; the first two with the purple ring), the name under it */
    fun onlineItem(ctx: Context, m: Zm, name: String, face: String, ring: Boolean, onTap: () -> Unit): View {
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; clipChildren = false; contentDescription = name }
        val f = Face(ctx, m, 62f, 2.5f, if (ring) T36.PRI else Color.TRANSPARENT, true)
        f.set(face)
        col.addView(f, LinearLayout.LayoutParams(f.box, f.box))
        col.addView(tx(ctx, m, name, 13f, T36.INK, 700).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER_HORIZONTAL },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = m.pi(4f) })
        col.setOnClickListener { onTap() }
        Ui.pressable(col, 0.96f)
        return col
    }

    /** one card of "Top this week": the rank's medal, the round photo, the name and this week's talk time */
    fun topCard(ctx: Context, m: Zm, rank: Int, name: String, face: String, week: String, onTap: () -> Unit): View {
        val card = FrameLayout(ctx).apply { background = glass(m, 22f); clipChildren = false; contentDescription = "$name, rank ${rank + 1}" }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(m.pi(8f), m.pi(12f), m.pi(8f), m.pi(12f)) }
        val f = Face(ctx, m, 54f, 0f, 0, false)
        f.set(face)
        col.addView(f, LinearLayout.LayoutParams(m.pi(54f), m.pi(54f)))
        col.addView(tx(ctx, m, name, 14f, T36.INK, 700).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER_HORIZONTAL },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = m.pi(6f) })
        col.addView(tx(ctx, m, "THIS WEEK", 10f, T36.MUT, 700, ls = 0.6f), LinearLayout.LayoutParams(-2, -2).apply { topMargin = m.pi(6f) })
        val chip = tx(ctx, m, week.ifEmpty { "New" }, 13f, Color.parseColor("#15803D"), 700).apply {
            gravity = Gravity.CENTER; maxLines = 1
            background = CssBox(Color.parseColor("#DCFCE7"), 14f * m.z)
            setPadding(m.pi(10f), 0, m.pi(10f), 0)
        }
        col.addView(chip, LinearLayout.LayoutParams(-2, m.pi(28f)).apply { topMargin = m.pi(6f) })
        card.addView(col, FrameLayout.LayoutParams(-1, -2))
        val medal = arrayOf("#F5B301", "#A3AAB8", "#D9822B")[rank.coerceIn(0, 2)]
        val md = tx(ctx, m, (rank + 1).toString(), 12f, Color.WHITE, 900).apply { gravity = Gravity.CENTER; background = CssBox(Color.parseColor(medal), 12f * m.z) }
        card.addView(md, FrameLayout.LayoutParams(m.pi(24f), m.pi(24f)).apply { leftMargin = m.pi(8f); topMargin = m.pi(8f) })
        card.setOnClickListener { onTap() }
        Ui.pressable(card, 0.97f)
        return card
    }
}
