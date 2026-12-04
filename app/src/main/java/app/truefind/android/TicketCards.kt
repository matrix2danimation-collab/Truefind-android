package app.truefind.android

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import app.truefind.android.login.CssBox
import app.truefind.android.login.Sh
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin

/**
 * The ticket cards (owner, 3 Dec 2026: "टिकट वाला" — Home's Online and #New cards, and the premium templates sold in
 * Profile → Templates), drawn exactly like his Claude Design canvas "True Find – Glow Up" (boards HomeColors and
 * "Saved profile card styles"): a ticket with a coloured top, the round photo, a dashed line, and a half-round cut
 * on each side whose edge follows the cut. The cuts are real holes, so the page shows through them.
 *
 * The 27 styles he saved (Saved 1–27) are here with their own colours, unchanged: Saved 13–22 are premium (bought
 * in Templates, the buyer's own card on everybody's Home shows in it), the other 17 are for everyone. Every card
 * has the same size (owner: "साइज सभी का एक जैसा"). Sizes are the design's px at 390 wide (× [Zm]); the words are
 * Plus Jakarta Sans at the design's own sizes (the real font files, not the app's narrower TrueFind Sans).
 */
object TK {
    /** the Home page behind the tickets (his editor's page colour): the white bottom of a ticket stands out on it */
    val PAGE = Color.parseColor("#F7F5FC")
    val GREEN = Color.parseColor("#22C55E")

    // ── the ticket's measures (design px; the same for every style) ──
    private const val EDGE = 1.5f          // the card's border
    private const val RADIUS = 18f         // its round corners
    private const val TOP = 104f           // the coloured top
    private const val CUT_Y = 105f         // the cuts' middle, from the card's top
    private const val CUT_R = 8f           // the hole (page colour) …
    private const val CUT_EDGE_R = 9.5f    // … and the edge round it, in the card's border colour
    private const val DASH_SLOT = 1.8f     // the dashed line
    private const val NAME_GAP = 8f
    private const val NAME_H = 17.64f      // one line of 14 px Plus Jakarta Sans (line-height "normal" = 1.26)
    private const val BTN_GAP = 9f
    private const val BTN_SLOT = 34f
    private const val FOOT = 10f
    private const val SIDE = 8f
    /** the whole card's height: the same for every style */
    const val HEIGHT = EDGE + TOP + DASH_SLOT + NAME_GAP + NAME_H + BTN_GAP + BTN_SLOT + FOOT + EDGE
    private const val NAME_Y = EDGE + TOP + DASH_SLOT + NAME_GAP
    private const val BTN_Y = NAME_Y + NAME_H + BTN_GAP

    enum class Look { CLASSIC, ART, PREMIUM }
    /** the gold NEW on #New cards: off (owner, 4 Dec 2026: "न्यू वाला… हटा दे") */
    private const val SHOW_NEW = false

    /** a CSS linear-gradient: its angle (deg), colours and stops (0..1, null = spread evenly); one colour = plain */
    class Grad(val deg: Float, val cols: IntArray, val stops: FloatArray? = null) {
        val plain: Boolean get() = cols.size == 1
        fun shader(l: Float, t: Float, w: Float, h: Float): Shader = css(deg, l, t, w, h, cols, stops)
    }

    class Style(
        /** "s01" … for everyone; "pt_…" = a premium template (the shop's item id) */
        val id: String, val no: Int, val title: String, val look: Look,
        val top: Grad, val border: Int, val bottom: Int, val dash: Int, val name: Int,
        val btn: Grad, val btnEdgeW: Float, val btnEdge: Int, val btnText: Int,
        val ring: Grad? = null, val frame: Int = 0, val sheen: Float = 0f, val stars: Boolean = false,
    ) {
        val premium: Boolean get() = look == Look.PREMIUM
    }

    private fun c(s: String) = Color.parseColor(s)
    private fun two(deg: Float, a: String, b: String) = Grad(deg, intArrayOf(c(a), c(b)))
    private fun plain(a: String) = Grad(0f, intArrayOf(c(a)))
    /** the "duotone" top: two colours cut on the slant with a thin white line between (120°, 51.2 % / 52.8 %) */
    private fun duo(a: String, b: String) = Grad(120f, intArrayOf(c(a), c(a), Color.WHITE, Color.WHITE, c(b), c(b)), floatArrayOf(0f, .512f, .512f, .528f, .528f, 1f))
    private val GOLD = Grad(135f, intArrayOf(c("#F7E7A1"), c("#E2C064"), c("#B8892B"), c("#F1DA8C")), floatArrayOf(0f, .35f, .70f, 1f))
    private val SILVER = Grad(135f, intArrayOf(c("#FFFFFF"), c("#D1D5DB"), c("#9CA3AF"), c("#F3F4F6")), floatArrayOf(0f, .40f, .70f, 1f))
    private val ROSE = Grad(135f, intArrayOf(c("#FBE3DA"), c("#E8A99A"), c("#B76E79"), c("#F6D2C6")), floatArrayOf(0f, .40f, .75f, 1f))
    private const val W = "#FFFFFF"

    private fun classic(no: Int, title: String, top: Grad, border: String, dash: String, name: String, btn: String, edgeW: Float, edge: String, text: String) =
        Style("s%02d".format(no), no, title, Look.CLASSIC, top, c(border), Color.WHITE, c(dash), c(name), plain(btn), edgeW, if (edgeW > 0f) c(edge) else 0, c(text))
    private fun art(no: Int, title: String, top: Grad, border: String, dash: String, name: String, btn: String, text: String, stars: Boolean = false) =
        Style("s%02d".format(no), no, title, Look.ART, top, c(border), Color.WHITE, c(dash), c(name), plain(btn), 0f, 0, c(text), stars = stars)
    private fun prem(id: String, no: Int, title: String, g1: String, g2: String, border: String, bottom: String, line: String, btn: Grad, edged: Boolean, text: String, foil: Grad, sheen: Float) =
        Style(id, no, title, Look.PREMIUM, two(150f, g1, g2), c(border), c(bottom), c(line), c("#15141A"), btn, if (edged) 1f else 0f, if (edged) c(line) else 0, c(text),
            ring = foil, frame = c(line), sheen = sheen)

    /** the owner's saved styles, Saved 1–27 (canvas board "Saved profile card styles"), colours exactly as saved */
    val ALL: List<Style> = listOf(
        classic(1, "Midnight", two(135f, "#D9DEFF", "#AEB8FB"), "#B3BCF5", "#6F7DF0", "#1E1B4B", "#1E1B4B", 0f, "", W),
        classic(2, "Lavender", two(135f, "#E4DBFF", "#C6B5FF"), "#E1DBFA", "#9D86F0", "#241A4A", W, 1.5f, "#E1DBFA", "#5B3CC4"),
        classic(3, "Mocha", two(135f, "#FBE7D6", "#EFC7A8"), "#E9C9AE", "#B9805A", "#4A2E1F", "#3B2F2F", 0f, "", W),
        classic(4, "Royal Blue", two(135f, "#D6EEFF", "#9FD3FA"), "#A9D2F2", "#F5A300", "#0B4A8A", "#FFB703", 0f, "", "#14122B"),
        classic(5, "Blush", two(160f, "#FFC2D4", "#DEDAFC"), "#FFD7E3", "#AA9FF7", "#611532", "#E2DFFC", 1.5f, "#BEB6F8", "#51469D"),
        classic(6, "Periwinkle", two(160f, "#C3C9FF", "#FCE7C2"), "#D8DCFF", "#F8C060", "#251F6F", "#FDEAC9", 1.5f, "#FACE85", "#875806"),
        classic(7, "Night Orchid", two(160f, "#FAE3FF", "#EBB4F7"), "#E3BDEE", "#B865D6", "#6B2185", W, 1.5f, "#CAABE5", "#7B2CBF"),
        classic(8, "Candy Orange", two(135f, "#FFE3C4", "#FFC2A8"), "#F9C2A0", "#FB8A3C", "#8A3410", "#15141F", 0f, "", "#FEE875"),
        classic(9, "Ocean", two(135f, "#D3E0FB", "#E6FCF2"), "#D3E0FB", "#719AF2", "#2563EB", W, 2f, "#2563EB", "#2563EB"),
        classic(10, "Grey", two(135f, "#F1F3F6", "#D3D8E0"), "#C9CED6", "#8E96A3", "#15153A", "#15141F", 0f, "", "#F8E77A"),
        art(11, "Starry Night", two(160f, "#CFDBFF", "#E2D7FF"), "#BFC9F2", "#7F8FE6", "#14204A", "#FDE68A", "#14204A", stars = true),
        art(12, "White + Navy", duo(W, "#A9C4F5"), "#A9BCE6", "#5E80CF", "#1E3A8A", "#1E3A8A", W),
        prem("pt_obsidian_gold", 13, "Obsidian Gold", "#0E0E10", "#2A2A30", "#E7D391", W, "#D4AF37", GOLD, false, "#2B1D05", GOLD, .14f),
        prem("pt_pearl_silver", 14, "Pearl Silver", "#F4F5F7", "#D6DBE2", "#CFD4DA", W, "#A7B0BC", plain("#0F1E3A"), true, "#E5E7EB", SILVER, .5f),
        prem("pt_sapphire_silver", 15, "Sapphire Silver", "#081A3A", "#163E7A", "#D2D7DD", W, "#AEB6C2", SILVER, false, "#0A1F44", SILVER, .14f),
        prem("pt_champagne_ivory", 16, "Champagne Ivory", "#F4E6CF", "#E3C99D", "#E1CBA4", "#FFFCF5", "#C9A15A", plain("#141414"), true, "#E9C976", GOLD, .5f),
        prem("pt_ivory_navy", 17, "Ivory Navy", "#FBF6EC", "#EADCC1", "#E1CBA4", "#FFFCF5", "#C9A15A", plain("#13234A"), true, "#F3E3B8", GOLD, .5f),
        prem("pt_blush_champagne", 18, "Blush Champagne", "#FBE4E6", "#F1C3CB", "#E1CBA4", "#FFFCF8", "#C9A15A", plain("#141414"), true, "#F1C3CB", GOLD, .5f),
        prem("pt_lavender_champagne", 19, "Lavender Champagne", "#EEE7FF", "#D3C4F5", "#E1CBA4", "#FFFCF8", "#C9A15A", plain("#141414"), true, W, GOLD, .5f),
        prem("pt_ice_silver", 20, "Ice Silver", "#EEF3F8", "#D2DDE8", "#CFD4DA", W, "#A7B0BC", plain("#141414"), true, W, SILVER, .5f),
        prem("pt_lilac_rose_gold", 21, "Lilac Rose Gold", "#F5E6F7", "#E2C2E6", "#E1BFC1", "#FFFCF8", "#C98A8F", plain("#1A1418"), true, W, ROSE, .5f),
        prem("pt_butter_champagne", 22, "Butter Champagne", "#FFF7DC", "#F3E1A6", "#E1CBA4", "#FFFDF5", "#C9A15A", plain("#141414"), true, W, GOLD, .5f),
        art(23, "White + Coral", duo(W, "#FFBDB6"), "#F6B6AF", "#F57A70", "#B4514A", "#F97066", "#14122B"),
        art(24, "White + Black", duo(W, "#CDCDD4"), "#C0C0C8", "#7C7C86", "#18181B", "#18181B", W),
        art(25, "White + Purple", duo(W, "#CDBBFA"), "#CDBDF5", "#8B55EE", "#6D28D9", "#7C3AED", W),
        art(26, "Off-white + Emerald", duo("#F5F5F4", "#A8E6CC"), "#A6D9C3", "#2E9A78", "#047857", "#047857", "#F5F5F4"),
        art(27, "White + Pink", duo(W, "#FBB8D8"), "#F2AECB", "#E0458A", "#BE185D", "#DB2777", W),
    )
    /** the 17 styles everyone gets (Saved 1–12, 23–27) */
    val NORMAL: List<Style> = ALL.filter { !it.premium }
    /** the 10 premium templates (Saved 13–22), sold in Profile → Templates */
    val PREMIUM: List<Style> = ALL.filter { it.premium }
    fun byNo(no: Int): Style = ALL.first { it.no == no }
    /** a bought premium template by its shop id (the server's card_style), or null */
    fun premium(id: String?): Style? = if (id.isNullOrEmpty()) null else PREMIUM.firstOrNull { it.id == id }

    /**
     * The owner's demo people (Showcase, only on his phone): every card in a row has a different style, all 27 shown
     * (owner, 3 Dec: "डेमो वाले… हर एक में होनी चाहिए अलग अलग प्लेट्स"). [ONLINE_DEMO] for Online, [NEW_DEMO] for #New.
     */
    private val ONLINE_DEMO = intArrayOf(13, 2, 12, 19, 8, 11, 5, 15, 25, 18, 4, 24, 27, 14, 6, 22, 7, 23, 16, 9)
    private val NEW_DEMO = intArrayOf(20, 1, 26, 21, 3, 10, 17, 13, 2, 12, 19, 8, 11, 5, 15, 25, 18, 24, 4, 14)

    /**
     * The style of each card in a row: a bought premium template first; the demo people their own; everyone else a
     * style for everyone chosen by their id (so a person keeps the same look), moved on to the next free one when the
     * row already has it — no two cards in a row look the same while styles are left.
     */
    private val FAMILY = mapOf(1 to "indigo", 2 to "purple", 3 to "warm", 4 to "blue", 5 to "pink", 6 to "indigo", 7 to "purple",
        8 to "orange", 9 to "blue", 10 to "grey", 11 to "indigo", 12 to "blue", 13 to "black", 14 to "grey", 15 to "blue", 16 to "gold",
        17 to "gold", 18 to "pink", 19 to "purple", 20 to "grey", 21 to "pink", 22 to "gold", 23 to "orange", 24 to "grey", 25 to "purple",
        26 to "green", 27 to "pink")
    private fun fam(st: Style?) = st?.let { FAMILY[it.no] }

    fun forRow(keys: List<String>, bought: List<String?>, demo: List<Int?>, newRow: Boolean): List<Style> {
        val used = HashSet<String>()
        val out = ArrayList<Style>(keys.size)
        val table = if (newRow) NEW_DEMO else ONLINE_DEMO
        for (i in keys.indices) {
            val p = premium(bought.getOrNull(i))
            val k = demo.getOrNull(i)
            val want = when {
                p != null -> p
                k != null -> byNo(table[((k % table.size) + table.size) % table.size])
                else -> null
            }
            val pick = if (want != null && (p != null || used.add(want.id))) want
            else if (want != null) ALL.firstOrNull { used.add(it.id) } ?: want   // a demo duplicate: the next unused style
            else {
                val n = NORMAL.size
                val start = (HomeRules.hash(keys[i]) % n).toInt()
                var s: Style? = null
                val prev = fam(out.lastOrNull())
                for (j in 0 until n) { val t = NORMAL[(start + j) % n]; if (t.id !in used && fam(t) != prev) { s = t; break } }
                if (s == null) for (j in 0 until n) { val t = NORMAL[(start + j) % n]; if (t.id !in used) { s = t; break } }
                s?.let { used.add(it.id) }
                s ?: NORMAL[start]
            }
            out.add(pick)
        }
        return out
    }

    // ═════════════════ the words: Plus Jakarta Sans as in the design ═════════════════
    private var bold: Typeface? = null
    private var xbold: Typeface? = null
    /** Plus Jakarta Sans Bold (700) or ExtraBold (800): the design's own font files (assets/fonts, OFL) */
    fun jakarta(ctx: Context, extra: Boolean): Typeface {
        (if (extra) xbold else bold)?.let { return it }
        val t = try { Typeface.createFromAsset(ctx.assets, if (extra) "fonts/PlusJakartaSans-ExtraBold.ttf" else "fonts/PlusJakartaSans-Bold.ttf") }
            catch (e: Exception) { if (extra) Ui.black else Ui.bold }
        if (extra) xbold = t else bold = t
        return t
    }

    private fun words(ctx: Context, m: Zm, s: String, size: Float, extra: Boolean, ls: Float, color: Int): TextView = TextView(ctx).apply {
        text = s
        setTextColor(color)
        typeface = jakarta(ctx, extra)
        val px = m.px(size)
        setTextSize(TypedValue.COMPLEX_UNIT_PX, px)
        includeFontPadding = false
        isSingleLine = true
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        if (ls != 0f) letterSpacing = m.px(ls) / px
        gravity = Gravity.CENTER
    }

    // ═════════════════ each look's own sizes (as in the design) ═════════════════
    private class Geo(
        val photo: Float, val photoTop: Float, val photoShadow: Sh?,
        val dot: Float, val dotEdge: Float, val dotIn: Float,
        val nameSize: Float, val nameLs: Float,
        val btnSize: Float, val btnExtra: Boolean, val btnLs: Float, val btnH: Float, val btnR: Float,
        val dashW: Float,
    )
    // the Home editor's cards (Saved 1–10): photo 84 with a white ring, name 14, button 34 / 12 px
    private val CLASSIC = Geo(84f, EDGE + 10f, Sh(0f, 3f, 10f, 0f, Color.argb(20, 0, 0, 0)), 17f, 2.5f, 2f, 14f, 0f, 12f, false, 0f, 34f, 12f, 1.8f)
    // the picture tops (Starry Night, the duotones): photo 76, name 13.5, button 34 / 12 px ExtraBold
    private val ART = Geo(84f, EDGE + 10f, Sh(0f, 4f, 14f, 0f, Color.argb(51, 0, 0, 0)), 17f, 2.5f, 2f, 13.5f, 0f, 12f, true, 0f, 34f, 12f, 1.8f)
    // the premium foil tickets: the foil ring (76), name 13.5, button 32 / 11.5 px ExtraBold with its soft shadow
    private val PREMIUM_GEO = Geo(84f, EDGE + 10f, null, 15f, 2f, 3f, 13.5f, .2f, 11.5f, true, .2f, 32f, 10f, 1.4f)
    private fun geo(l: Look) = when (l) { Look.CLASSIC -> CLASSIC; Look.ART -> ART; Look.PREMIUM -> PREMIUM_GEO }

    const val PHONE = """<svg viewBox="0 0 24 24"><path d="M5 4h4l2 5-2.5 1.5a11 11 0 0 0 5 5L15 13l5 2v4a1 1 0 0 1-1 1A16 16 0 0 1 4 5a1 1 0 0 1 1-1z" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linejoin="round"/></svg>"""
    const val VIDEO = """<svg viewBox="0 0 24 24"><rect x="3" y="6" width="12" height="12" rx="2" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linejoin="round"/><path d="M15 10l6-3v10l-6-3z" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linejoin="round"/></svg>"""

    /** the button's icon: "phone" (13), "video" (15) or none */
    /** filled, simple (owner, 4 Dec: "पर्पल से भरा हुआ… सिंपल सा") */
    const val PHONE_FILLED = """<svg viewBox="0 0 24 24"><path fill="currentColor" d="M6.62 10.79c1.44 2.83 3.76 5.14 6.59 6.59l2.2-2.2c.27-.27.67-.36 1.02-.24 1.12.37 2.33.57 3.57.57.55 0 1 .45 1 1V20c0 .55-.45 1-1 1-9.39 0-17-7.61-17-17 0-.55.45-1 1-1h3.5c.55 0 1 .45 1 1 0 1.25.2 2.45.57 3.57.11.35.03.74-.25 1.02l-2.2 2.2z"/></svg>"""
    const val VIDEO_FILLED = """<svg viewBox="0 0 24 24"><path fill="currentColor" d="M17 10.5V7c0-.55-.45-1-1-1H4c-.55 0-1 .45-1 1v10c0 .55.45 1 1 1h12c.55 0 1-.45 1-1v-3.5l4 4v-11l-4 4z"/></svg>"""
    /** BOTH: a Voice call and a Video call button side by side (owner, 4 Dec: "वॉइस कॉल के साथ वीडियो कॉल की भी") */
    enum class Icon { PHONE, VIDEO, NONE, BOTH }

    /**
     * One ticket card. [face]: the picture (an asset path, like Home's faces). [isNew]: the gold shining NEW on the top's
     * corner (#New). The card itself opens the person ([onCard]); its button calls / chats ([onButton]).
     */
    @SuppressLint("ViewConstructor")
    class Card(ctx: Context, private val m: Zm, val style: Style, name: String, face: String, online: Boolean, isNew: Boolean,
               label: String, icon: Icon, onCard: (() -> Unit)?, onButton: (() -> Unit)?, onVideo: (() -> Unit)? = null) : FrameLayout(ctx) {
        private val heightPx = m.pi(HEIGHT)
        init {
            clipChildren = false; clipToPadding = false
            val g = geo(style.look)
            background = TicketBg(m, style, g.dashW)

            // the photo (a white ring and soft shadow; premium: the foil ring) and the green "online" dot on it
            val photo = FrameLayout(ctx).apply { clipChildren = false; clipToPadding = false }
            val pic = CoverPic(ctx, "", 0f, round = true).apply { bitmap = Tf.pic(ctx, face) }
            if (style.premium) {
                photo.background = FoilRing(m, style)
                photo.addView(pic, LayoutParams(m.pi(g.photo - 9f), m.pi(g.photo - 9f), Gravity.CENTER))
            } else {
                photo.background = CssBox(Color.WHITE, g.photo / 2f * m.z, shadows = g.photoShadow?.let { listOf(Sh(it.dx * m.z, it.dy * m.z, it.blur * m.z, 0f, it.color)) } ?: emptyList())
                photo.addView(pic, LayoutParams(m.pi(g.photo - 6f), m.pi(g.photo - 6f), Gravity.CENTER))
            }
            if (online) photo.addView(View(ctx).apply {
                background = CssBox(GREEN, g.dot / 2f * m.z, g.dotEdge * m.z, Color.WHITE)
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LayoutParams(m.pi(g.dot), m.pi(g.dot), Gravity.TOP or Gravity.END).apply { topMargin = m.pi(g.dotIn); rightMargin = m.pi(g.dotIn) })
            addView(photo, LayoutParams(m.pi(g.photo), m.pi(g.photo), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = m.pi(g.photoTop) })

            // NEW: the gold shining tag at the top's corner (8 in from the card's inside)
            if (isNew && SHOW_NEW) {
                val tag = NewBadge(ctx, m)
                addView(tag, LayoutParams(tag.viewW, tag.viewH, Gravity.TOP or Gravity.START).apply {
                    leftMargin = Math.round(m.px(EDGE + 8f) - tag.padX); topMargin = Math.round(m.px(EDGE + 8f) - tag.padY)
                })
            }

            // the name
            addView(words(ctx, m, name, g.nameSize, false, g.nameLs, style.name).apply { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO },
                LayoutParams(-1, m.pi(NAME_H), Gravity.TOP).apply { topMargin = m.pi(NAME_Y); leftMargin = m.pi(EDGE + SIDE); rightMargin = m.pi(EDGE + SIDE) })

            // the button(s) (premium: 32 high, in the middle of the same place)
            fun pill(black: Boolean, edge: Boolean): LinearLayout = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
                val st = Style(style.id, style.no, style.title, style.look, style.top, style.border, style.bottom, style.dash, style.name,
                    plain(if (black) "#15141F" else "#FFFFFF"), if (edge) 1.5f else 0f, if (edge) c("#8B5CF6") else 0, if (black) Color.WHITE else c("#7C3AED"))
                background = ButtonBg(m, st, g.btnR, false)
            }
            fun tap(v: View, f: (() -> Unit)?) { if (f != null) { v.setOnClickListener { f() }; Ui.pressable(v, 0.94f) } else { v.isClickable = false; v.isFocusable = false } }
            val extraY = (BTN_SLOT - g.btnH) / 2f
            val slot = LayoutParams(-1, m.pi(g.btnH), Gravity.TOP).apply {
                topMargin = m.pi(BTN_Y + extraY); leftMargin = m.pi(EDGE + SIDE); rightMargin = m.pi(EDGE + SIDE)
            }
            if (icon == Icon.BOTH) {
                // Voice: white with a purple edge and a big filled purple phone; Video: black with a big white camera
                val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
                val voice = pill(false, true).apply { contentDescription = "Voice call $name" }
                voice.addView(SvgView(ctx, Svg.of(PHONE_FILLED), c("#7C3AED")).apply { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO },
                    LinearLayout.LayoutParams(m.pi(19f), m.pi(19f)))
                val video = pill(true, false).apply { contentDescription = "Video call $name" }
                video.addView(SvgView(ctx, Svg.of(VIDEO_FILLED), Color.WHITE).apply { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO },
                    LinearLayout.LayoutParams(m.pi(22f), m.pi(22f)))
                row.addView(voice, LinearLayout.LayoutParams(0, -1, 1f).apply { rightMargin = m.pi(3.5f) })
                row.addView(video, LinearLayout.LayoutParams(0, -1, 1f).apply { leftMargin = m.pi(3.5f) })
                tap(voice, onButton); tap(video, onVideo)
                addView(row, slot)
            } else {
                // one button: Video call black; Voice call and Chat white with purple words (a purple edge so it shows on the white)
                val black = icon == Icon.VIDEO
                val btn = pill(black, !black).apply { contentDescription = if (icon == Icon.NONE) "$label with $name" else "$label $name" }
                if (icon != Icon.NONE) {
                    val sz = if (black) 19f else 17f
                    btn.addView(SvgView(ctx, Svg.of(if (black) VIDEO_FILLED else PHONE_FILLED), if (black) Color.WHITE else c("#7C3AED")).apply { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO },
                        LinearLayout.LayoutParams(m.pi(sz), m.pi(sz)).apply { rightMargin = m.pi(5f) })
                }
                btn.addView(words(ctx, m, label, g.btnSize, g.btnExtra, g.btnLs, if (black) Color.WHITE else c("#7C3AED")).apply { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO },
                    LinearLayout.LayoutParams(-2, -2))
                tap(btn, onButton)
                addView(btn, slot)
            }

            contentDescription = name
            if (onCard != null) { setOnClickListener { onCard() }; Ui.pressable(this, 0.97f) }
        }
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(heightPx, MeasureSpec.EXACTLY))
        }
    }

    // ═════════════════ drawing ═════════════════

    /** CSS linear-gradient(deg, …) over the box (l, t, w, h): the same line, length and stops as the browser's */
    fun css(deg: Float, l: Float, t: Float, w: Float, h: Float, cols: IntArray, stops: FloatArray?): Shader {
        val a = Math.toRadians(deg.toDouble())
        val sx = sin(a).toFloat(); val sy = -cos(a).toFloat()
        val len = abs(w * sx) + abs(h * sy)
        val cx = l + w / 2f; val cy = t + h / 2f
        return LinearGradient(cx - sx * len / 2f, cy - sy * len / 2f, cx + sx * len / 2f, cy + sy * len / 2f, cols, stops, Shader.TileMode.CLAMP)
    }

    /** the browser's dashed border: dashes 3 × and gaps 2 × the line's width, the gaps stretched so it starts and ends on a dash */
    private fun dashGap(length: Float, dash: Float, gap: Float): Float {
        val avail = length + gap
        val minN = floor(avail / (dash + gap))
        val maxN = minN + 1f
        val minG = (length - minN * dash) / (minN - 1f)
        val maxG = (length - maxN * dash) / (maxN - 1f)
        return if (maxG <= 0f || abs(minG - gap) < abs(maxG - gap)) minG else maxG
    }

    // the Starry Night top (its 140 × 104 drawing, stretched to the top like the design's SVG): stars x, y, r, opacity
    private val STARS = floatArrayOf(12f, 14f, 1f, .9f, 30f, 40f, .7f, .7f, 52f, 10f, 1.2f, 1f, 118f, 22f, .9f, .8f, 128f, 60f, .7f, .6f,
        100f, 84f, 1f, .8f, 20f, 80f, .8f, .7f, 70f, 92f, .6f, .6f, 88f, 8f, .7f, .7f, 40f, 64f, .6f, .5f, 132f, 92f, .9f, .8f)

    /** the ticket itself: shadow (premium), the white (or ivory) card, the coloured top, its pictures, the dashed line, the edge */
    class TicketBg(private val m: Zm, private val st: Style, private val dashW: Float) : Drawable() {
        private val shape = Path()
        private val edge = Path()
        private val topPath = Path()
        private val cuts = Path()
        private val framePath = Path()
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val dashP = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val topBox = RectF()
        private var topShader: Shader? = null
        private var sheenShader: Shader? = null
        private var dashX0 = 0f; private var dashX1 = 0f; private var dashY = 0f
        private val oval = RectF()
        private val shadow: CssBox? = if (st.premium)
            CssBox(Color.TRANSPARENT, RADIUS * m.z, shadows = listOf(Sh(0f, 10f * m.z, 24f * m.z, 0f, Color.argb(26, 20, 16, 10)))) else null

        override fun onBoundsChange(b: Rect) {
            super.onBoundsChange(b)
            val u = m.px(1f)
            val l = b.left.toFloat(); val t = b.top.toFloat(); val r = b.right.toFloat(); val bt = b.bottom.toFloat()
            val cy = t + CUT_Y * u
            // the card with its two holes; the edge 1.5 wide all round, round the holes too (the edge follows the cut)
            val card = Path().apply { addRoundRect(RectF(l, t, r, bt), RADIUS * u, RADIUS * u, Path.Direction.CW) }
            val holes = Path().apply { addCircle(l + .5f * u, cy, CUT_R * u, Path.Direction.CW); addCircle(r - .5f * u, cy, CUT_R * u, Path.Direction.CW) }
            shape.reset(); shape.op(card, holes, Path.Op.DIFFERENCE)
            val e = EDGE * u / 2f
            val inner = Path().apply { addRoundRect(RectF(l + e, t + e, r - e, bt - e), RADIUS * u - e, RADIUS * u - e, Path.Direction.CW) }
            val holes2 = Path().apply { addCircle(l + .5f * u, cy, CUT_R * u + e, Path.Direction.CW); addCircle(r - .5f * u, cy, CUT_R * u + e, Path.Direction.CW) }
            edge.reset(); edge.op(inner, holes2, Path.Op.DIFFERENCE)
            // the page colour round each hole (the design lays a page-coloured circle there): no shadow under it
            cuts.reset(); cuts.addCircle(l + .5f * u, cy, CUT_EDGE_R * u, Path.Direction.CW); cuts.addCircle(r - .5f * u, cy, CUT_EDGE_R * u, Path.Direction.CW)
            // the coloured top: inside the edge, round top corners
            topBox.set(l + EDGE * u, t + EDGE * u, r - EDGE * u, t + (EDGE + TOP) * u)
            val ir = (RADIUS - EDGE) * u
            val tp = Path().apply { addRoundRect(topBox, floatArrayOf(ir, ir, ir, ir, 0f, 0f, 0f, 0f), Path.Direction.CW) }
            topPath.reset(); topPath.op(tp, shape, Path.Op.INTERSECT)
            topShader = if (st.top.plain) null else st.top.shader(topBox.left, topBox.top, topBox.width(), topBox.height())
            sheenShader = if (st.sheen > 0f) css(115f, topBox.left, topBox.top, topBox.width(), topBox.height(),
                intArrayOf(Color.argb((st.sheen * 255).toInt(), 255, 255, 255), Color.argb(0, 255, 255, 255)), floatArrayOf(0f, .42f)) else null
            // the thin foil frame inside the top (6 in from its sides and top, open at the bottom)
            framePath.reset()
            if (st.frame != 0) {
                val h = .5f * u
                val fl = topBox.left + 6f * u + h; val ft = topBox.top + 6f * u + h; val fr = topBox.right - 6f * u - h; val fb = topBox.bottom
                val rr = 12f * u - h
                framePath.moveTo(fl, fb); framePath.lineTo(fl, ft + rr)
                framePath.arcTo(RectF(fl, ft, fl + 2 * rr, ft + 2 * rr), 180f, 90f, false)
                framePath.lineTo(fr - rr, ft)
                framePath.arcTo(RectF(fr - 2 * rr, ft, fr, ft + 2 * rr), 270f, 90f, false)
                framePath.lineTo(fr, fb)
            }
            // the dashed line: 13 in from the inside on each side, right under the top
            val dw = dashW * u
            dashX0 = l + (EDGE + 13f) * u; dashX1 = r - (EDGE + 13f) * u
            dashY = topBox.bottom + dw / 2f
            val len = dashX1 - dashX0
            val d = 3f * dw; val g = 2f * dw
            dashP.strokeWidth = dw
            dashP.pathEffect = if (len > 2 * d) DashPathEffect(floatArrayOf(d, dashGap(len, d, g)), 0f) else null
            line.strokeWidth = EDGE * u
            shadow?.setBounds(b)
        }

        override fun draw(c: Canvas) {
            val b = bounds
            if (b.width() <= 0 || b.height() <= 0) return
            val u = m.px(1f)
            // premium: the soft shadow under the ticket (not where the page-coloured holes are)
            shadow?.let {
                c.save()
                if (android.os.Build.VERSION.SDK_INT >= 26) c.clipOutPath(cuts) else @Suppress("DEPRECATION") c.clipPath(cuts, android.graphics.Region.Op.DIFFERENCE)
                it.draw(c)
                c.restore()
            }
            // the card (white / ivory)
            fill.shader = null; fill.color = st.bottom
            c.drawPath(shape, fill)
            // the coloured top
            if (topShader != null) { fill.shader = topShader; c.drawPath(topPath, fill); fill.shader = null }
            else { fill.color = st.top.cols[0]; c.drawPath(topPath, fill) }
            if (st.stars || sheenShader != null) {
                c.save(); c.clipPath(topPath)
                if (st.stars) {
                    val kx = topBox.width() / 140f; val ky = topBox.height() / 104f
                    var i = 0
                    while (i < STARS.size) {
                        val x = topBox.left + STARS[i] * kx; val y = topBox.top + STARS[i + 1] * ky
                        fill.color = Color.argb((STARS[i + 3] * 255).toInt(), 0x8B, 0x9B, 0xE8)
                        oval.set(x - STARS[i + 2] * kx, y - STARS[i + 2] * ky, x + STARS[i + 2] * kx, y + STARS[i + 2] * ky); c.drawOval(oval, fill)
                        i += 4
                    }
                    // the crescent moon: a yellow round, a dark round over it
                    fill.color = Color.parseColor("#FDE68A")
                    oval.set(topBox.left + 109f * kx, topBox.top + 11f * ky, topBox.left + 127f * kx, topBox.top + 29f * ky); c.drawOval(oval, fill)
                    fill.color = Color.parseColor("#E2E8FF")
                    oval.set(topBox.left + 114f * kx, topBox.top + 9f * ky, topBox.left + 130f * kx, topBox.top + 25f * ky); c.drawOval(oval, fill)
                }
                sheenShader?.let { fill.shader = it; c.drawRect(topBox, fill); fill.shader = null }
                c.restore()
            }
            if (st.frame != 0) {
                line.color = st.frame; line.alpha = (.55f * 255).toInt(); line.strokeWidth = u
                c.drawPath(framePath, line)
                line.alpha = 255
            }
            // the dashed line
            dashP.color = st.dash
            c.drawLine(dashX0, dashY, dashX1, dashY, dashP)
            // the edge, round the holes too
            line.color = st.border; line.strokeWidth = EDGE * u
            c.drawPath(edge, line)
        }

        override fun setAlpha(alpha: Int) { fill.alpha = alpha }
        override fun setColorFilter(cf: ColorFilter?) { fill.colorFilter = cf }
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    /** the premium photo's foil ring: 76 round in the foil, the photo 2 in from it with a 2 edge in the card's colour */
    class FoilRing(private val m: Zm, private val st: Style) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private var sh: Shader? = null
        override fun onBoundsChange(b: Rect) {
            super.onBoundsChange(b)
            sh = st.ring?.shader(b.left.toFloat(), b.top.toFloat(), b.width().toFloat(), b.height().toFloat())
        }
        override fun draw(c: Canvas) {
            val b = bounds
            val cx = b.exactCenterX(); val cy = b.exactCenterY(); val r = b.width() / 2f
            p.shader = sh; c.drawCircle(cx, cy, r, p); p.shader = null
            p.color = st.bottom; c.drawCircle(cx, cy, r - m.px(2.5f), p)
        }
        override fun setAlpha(alpha: Int) { p.alpha = alpha }
        override fun setColorFilter(cf: ColorFilter?) { p.colorFilter = cf }
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    /** the button's colour (plain or foil), its edge, and (premium) its soft shadow */
    class ButtonBg(private val m: Zm, private val st: Style, private val radius: Float, withShadow: Boolean, purpleGlow: Boolean = false) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()
        private var sh: Shader? = null
        private val shadow: CssBox? = if (withShadow) CssBox(Color.TRANSPARENT, radius * m.z, shadows = listOf(Sh(0f, 3f * m.z, 8f * m.z, 0f, Color.argb(31, 0, 0, 0))))
            else if (purpleGlow) CssBox(Color.TRANSPARENT, radius * m.z, shadows = listOf(Sh(0f, 3f * m.z, 8f * m.z, 0f, Color.argb(77, 139, 92, 246)))) else null
        override fun onBoundsChange(b: Rect) {
            super.onBoundsChange(b)
            sh = if (st.btn.plain) null else st.btn.shader(b.left.toFloat(), b.top.toFloat(), b.width().toFloat(), b.height().toFloat())
            shadow?.setBounds(b)
        }
        override fun draw(c: Canvas) {
            val b = bounds
            shadow?.draw(c)
            val rad = m.px(radius)
            r.set(b)
            p.style = Paint.Style.FILL
            if (sh != null) { p.shader = sh; c.drawRoundRect(r, rad, rad, p); p.shader = null }
            else { p.color = st.btn.cols[0]; c.drawRoundRect(r, rad, rad, p) }
            if (st.btnEdgeW > 0f) {
                val e = m.px(st.btnEdgeW)
                r.inset(e / 2f, e / 2f)
                p.style = Paint.Style.STROKE; p.strokeWidth = e; p.color = st.btnEdge
                c.drawRoundRect(r, rad - e / 2f, rad - e / 2f, p)
                p.style = Paint.Style.FILL
            }
        }
        override fun setAlpha(alpha: Int) { p.alpha = alpha }
        override fun setColorFilter(cf: ColorFilter?) { p.colorFilter = cf }
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    /**
     * The gold shining NEW (the design's "tf-gold", 2.2 s): the gold runs across it, a white flash sweeps over it and it
     * pops a little at the start of each round. Runs only while it can be seen (LoopView).
     */
    @SuppressLint("ViewConstructor")
    class NewBadge(ctx: Context, private val m: Zm) : LoopView(ctx, 2200L) {
        private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = jakarta(ctx, true); textSize = m.px(9f); color = Color.parseColor("#3A2400"); letterSpacing = 1.2f / 9f
        }
        private val textW = tp.measureText("NEW")
        /** the pill (9 px words, 4 / 8 in) */
        private val pillW = textW + m.px(16f)
        private val pillH = m.px(17f)
        /** room round the pill for its pop (×1.12) */
        val padX = m.px(4f); val padY = m.px(3f)
        val viewW = Math.round(pillW + 2 * padX); val viewH = Math.round(pillH + 2 * padY)
        private val pill = RectF(padX, padY, padX + pillW, padY + pillH)
        private val clip = Path().apply { addRoundRect(pill, pillH / 2f, pillH / 2f, Path.Direction.CW) }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        // the white flash, made once (0 … its width) and moved along each frame
        private val flashW = .55f * pillW
        private val flashShader = LinearGradient(0f, 0f, flashW, 0f, intArrayOf(Color.argb(0, 255, 255, 255), Color.WHITE, Color.argb(0, 255, 255, 255)), null, Shader.TileMode.CLAMP)
        private val flash = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = flashShader }
        private val k22 = Math.tan(Math.toRadians(22.0)).toFloat()
        private val baseline = padY + pillH / 2f - tp.fontMetrics.let { (it.ascent + it.descent) / 2f }
        private val tile: Bitmap = goldTile(Math.round(pillW * 2.5f).coerceAtLeast(1), Math.round(pillH).coerceAtLeast(1))
        private val gold = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.CLAMP)
        private val mtx = Matrix()
        private val ease = PathInterpolator(.42f, 0f, .58f, 1f)
        init {
            contentDescription = "New"
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        override fun onDraw(c: Canvas) {
            // pop: 1 → 1.12 (8 %) → 1 (16 %), then still
            val s = when {
                t < .08f -> 1f + .12f * ease.getInterpolation(t / .08f)
                t < .16f -> 1.12f - .12f * ease.getInterpolation((t - .08f) / .08f)
                else -> 1f
            }
            c.save()
            c.scale(s, s, pill.centerX(), pill.centerY())
            c.clipPath(clip)
            // the gold runs: background 250 % wide, its position 100 % → -150 % (linear)
            val off = -1.5f * pillW + 3.75f * pillW * t
            mtx.setTranslate(pill.left + off, pill.top)
            gold.setLocalMatrix(mtx)
            fill.shader = gold
            c.drawRect(pill, fill)
            fill.shader = null
            // the white flash: 55 % wide, slanted −22°, from −70 % to 130 % in the first 45 % of the round
            if (t < .45f) {
                val k = ease.getInterpolation(t / .45f)
                val fx = pill.left - .7f * pillW + 2f * pillW * k
                c.save()
                // skewX(−22°) round the band's middle: x' = x − tan 22° · (y − middle)  (the band leans like "/")
                c.skew(-k22, 0f)
                c.translate(k22 * pill.centerY() + fx, 0f)
                c.drawRect(0f, pill.top, flashW, pill.bottom, flash)
                c.restore()
            }
            // the words on top
            c.drawText("NEW", pill.centerX() - textW / 2f, baseline, tp)
            c.restore()
        }

        companion object {
            private val tiles = HashMap<String, Bitmap>()
            /** the gold run, drawn once per size: linear-gradient(110°) over a box 2.5 × the pill's width */
            private fun goldTile(w: Int, h: Int): Bitmap = tiles.getOrPut("$w|$h") {
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val p = Paint(Paint.ANTI_ALIAS_FLAG)
                p.shader = css(110f, 0f, 0f, w.toFloat(), h.toFloat(),
                    intArrayOf(Color.parseColor("#F5B800"), Color.parseColor("#FFD84A"), Color.parseColor("#FFF2A8"), Color.parseColor("#FFD84A"), Color.parseColor("#F5B800"), Color.parseColor("#FFC61A")),
                    floatArrayOf(0f, .25f, .45f, .60f, .80f, 1f))
                Canvas(bmp).drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
                bmp
            }
        }
    }

    /** the faces Home gives people (girls: the design's six; boys: the app's twenty) — a member's own, by their id */
    fun faceFor(girl: Boolean, id: String): String {
        val n = if (girl) 6 else 20
        val k = ((HomeRules.hash(id) % n).toInt() + n) % n
        return if (girl) "home/av/g${k + 1}.jpg" else "home/faces/b%02d.jpg".format(k)
    }

    @Suppress("unused") private fun keep(v: Float) = max(v, 0f)
}
