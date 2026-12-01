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

    /** the big purple "Tap to talk" circle with its three soft rings and up to three people around it (350 × 228) */
    @SuppressLint("ViewConstructor")
    class Hero(ctx: Context, private val m: Zm, onTap: () -> Unit) : FrameLayout(ctx) {
        private val faces = ArrayList<Face>()
        init {
            clipChildren = false
            for ((r, a) in listOf(112f to .06f, 96f to .09f, 86f to .12f))
                addView(View(ctx).apply { background = CssBox(T36.a(T36.PRI, a), r * m.z) }, at(175f - r, 112f - r, 2 * r, 2 * r))
            val btn = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                background = CssBox(T36.PRI, 80f * m.z, shadows = shadow(m))
                contentDescription = "Tap to talk"
                isClickable = true
            }
            btn.addView(icon(ctx, m, "phone", Color.WHITE, 40f, 2f))
            btn.addView(tx(ctx, m, "Tap to talk", 19f, Color.WHITE, 900, 1.14f), LinearLayout.LayoutParams(-2, -2).apply { topMargin = m.pi(8f) })
            btn.setOnClickListener { onTap() }
            Ui.pressable(btn, 0.96f)
            addView(btn, at(95f, 32f, 160f, 160f))
            for ((x, y) in listOf(46f to 30f, 268f to 52f, 250f to 168f)) {
                val f = Face(ctx, m, 40f, 3f, Color.WHITE, true)
                f.visibility = GONE
                addView(f, at(x - 3f, y - 3f, 46f, 46f))
                faces.add(f)
            }
        }
        private fun at(x: Float, y: Float, w: Float, h: Float) = LayoutParams(m.pi(w), m.pi(h)).apply { leftMargin = m.pi(x); topMargin = m.pi(y) }
        /** the people around the circle (the app's faces of those online; none → nobody shown) */
        fun setFaces(list: List<String>) {
            faces.forEachIndexed { i, f -> val a = list.getOrNull(i); if (a == null) f.visibility = GONE else { f.set(a); f.visibility = VISIBLE } }
        }
        override fun onMeasure(w: Int, h: Int) = super.onMeasure(MeasureSpec.makeMeasureSpec(m.pi(350f), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(m.pi(228f), MeasureSpec.EXACTLY))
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
