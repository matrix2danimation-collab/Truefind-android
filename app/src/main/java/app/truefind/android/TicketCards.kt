package app.truefind.android

import androidx.core.graphics.createBitmap
import androidx.core.graphics.toColorInt
import androidx.core.graphics.withSave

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

/**
 * Ready pictures of drawings that look the same every time (10 Dec 2026, the owner's Speed check: the cards and rings
 * were drawn from scratch in every frame). Shared by look and size; at most ~24 MB, the least used dropped first (a
 * dropped one is never recycled here — a card still holding it keeps drawing it).
 */
object Baked {
    private val cache = object : android.util.LruCache<String, android.graphics.Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: android.graphics.Bitmap) = value.byteCount
    }
    fun get(k: String): android.graphics.Bitmap? = cache.get(k)
    fun put(k: String, b: android.graphics.Bitmap) { cache.put(k, b) }
}

object TK {
    // Same identities and transparent pastel silhouettes as the welcome screen.
    private val homeIds = listOf("Sneha","Nisha","Arjun","Kavya","Ankit","Priya",
        "Ishita","Meera","Aarav","Kabir","Rohan","Aman")
    private val homeImages = android.util.LruCache<Int, Bitmap>(12)
    internal fun homePortrait(ctx: Context, face: String): Bitmap? {
        val path = face.removePrefix("asset:")
        if (!path.startsWith("truefind/avatars/")) return null
        val key = TrueFindArt.canonical(path.substringAfterLast('/').substringBeforeLast('.')) ?: return null
        val index = homeIds.indexOf(key)
        if (index < 0) return null
        homeImages.get(index)?.let { return it }
        return runCatching {
            ctx.assets.open("login/motion/profile$index.webp").use { stream ->
                android.graphics.BitmapFactory.decodeStream(stream)?.also { homeImages.put(index, it) }
            }
        }.getOrNull()
    }

    /** the Home page behind the tickets (his editor's page colour): the white bottom of a ticket stands out on it */
    val PAGE = "#F6F4FF".toColorInt()   // (owner, 7 Dec 2026: soft lavender-tinted white page, so the white cards pop)
    /** Home's own page (owner, 8 Dec 2026: "बैकग्राउंड को बिल्कुल वाइट बना दे" — only the background, pure white) */
    val HOME_PAGE = Color.WHITE
    val GREEN = "#22C55E".toColorInt()

    // ── the ticket's measures (design px; the same for every style) ──
    private const val EDGE = 1.5f          // the card's border
    private const val RADIUS = 16f         // its round corners (owner, 5 Dec 2026: user cards 16)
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
    /** a card shown without its button (the Templates shop: a template is bought, not called) */
    const val HEIGHT_NB = HEIGHT - BTN_GAP - BTN_SLOT
    /** the coin rate pill just above the name (owner, 5 Dec 2026: "🪙 10/min" before the tap) — Home's cards */
    private const val RATE_SLOT = 17f
    private const val RATE_H = 16f
    /** a Home card with its coin rate */
    /** Home's cards (owner, 16 Dec 2026): approved close-up profile circle, with matching extra room above the language pill */
    private const val HOME_PHOTO = 102f
    private const val HOME_LIFT = 22f
    const val HEIGHT_RATE = HEIGHT + RATE_SLOT + HOME_LIFT

    // Home-only measurements on the 390-wide reference canvas (Dec 18, marked Home screenshot).
    const val HOME_PROFILE_HEIGHT = 176.5f
    const val HOME_PROFILE_GAP = 5.5f
    const val HOME_PROFILE_INSET = 7.5f
    private const val HOME_ACTION_TOP = 144f
    private const val HOME_ACTION_SLOT = 28f
    private const val HOME_ACTION_INSET_Y = 3.5f
    private const val HOME_ACTION_INSET_X = 8f
    /** the everyday card's soft lavender (owner, 5 Dec 2026: no flat white — #FAF8FF) and its thin light-purple edge */
    val PAPER = Color.WHITE   // (owner, 7 Dec 2026: the profile cards pure white on the #F6F4FF page; was #FAF8FF)
    private val PAPER_TOP = Grad(160f, intArrayOf("#FDFBFF".toColorInt(), "#F2ECFF".toColorInt()))
    /** owner, 7 Dec 2026: the profile cards' doodle top is pure white (Online, #New and the other profile tickets; Explore keeps lavender) */
    private val WHITE_TOP = Grad(0f, intArrayOf(Color.WHITE))
    private val PAPER_EDGE = "#E2D8FB".toColorInt()
    private const val NAME_Y = EDGE + TOP + DASH_SLOT + NAME_GAP
    private const val BTN_Y = NAME_Y + NAME_H + BTN_GAP

    enum class Look { CLASSIC, ART, PREMIUM }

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
        /** a moving top (owner, 4 Dec 2026): 0 none, 1 Cosmic Galaxy, 2 Meteor Shower, 3 Pastel Dream, 4 Royal Glass, 5 Gold Marble */
        val anim: Int = 0,
    ) {
        val premium: Boolean get() = look == Look.PREMIUM
    }

    private fun c(s: String) = s.toColorInt()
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
        classic(1, "Midnight", two(135f, "#1E1B4B", "#3A2F7A"), "#DEDBEF", "#8D86C9", "#15153A", "#1E1B4B", 0f, "", W),
        classic(2, "Lavender", two(135f, "#E4DBFF", "#C6B5FF"), "#E1DBFA", "#9D86F0", "#241A4A", W, 1.5f, "#E1DBFA", "#5B3CC4"),
        classic(3, "Mocha", two(135f, "#3B2F2F", "#6B5050"), "#E4E0E0", "#AE9F9F", "#15153A", "#3B2F2F", 0f, "", W),
        classic(4, "Royal Blue", two(135f, "#1E3A8A", "#3B5BDB"), "#DCE1F9", "#FFB703", "#15153A", "#FFB703", 0f, "", "#14122B"),
        classic(5, "Blush", two(160f, "#FFC2D4", "#DEDAFC"), "#FFD7E3", "#AA9FF7", "#611532", "#E2DFFC", 1.5f, "#BEB6F8", "#51469D"),
        classic(6, "Periwinkle", two(160f, "#C3C9FF", "#FCE7C2"), "#D8DCFF", "#F8C060", "#251F6F", "#FDEAC9", 1.5f, "#FACE85", "#875806"),
        classic(7, "Night Orchid", two(160f, "#7B2CBF", "#2A0A3D"), "#E7D9F3", "#A976D5", "#2A0A3D", W, 1.5f, "#CAABE5", "#7B2CBF"),
        classic(8, "Candy Orange", two(135f, "#F97316", "#F43F5E"), "#FEE3D0", "#FDE047", "#15153A", "#15141F", 0f, "", "#FEE875"),
        classic(9, "Ocean", two(135f, "#D3E0FB", "#E6FCF2"), "#D3E0FB", "#719AF2", "#2563EB", W, 2f, "#2563EB", "#2563EB"),
        classic(10, "Grey", two(135f, "#939597", "#C4C6C8"), "#E9EAEA", "#F5DF4D", "#15153A", "#15141F", 0f, "", "#F8E77A"),
        art(11, "Starry Night", two(160f, "#0B1026", "#1E2A5A"), "#DEDBEF", "#6C7BB8", "#14204A", "#FDE68A", "#14204A", stars = true),
        art(12, "White + Navy", duo(W, "#1E3A8A"), "#C0C8DE", "#4B61A1", "#1E3A8A", "#1E3A8A", W),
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
        art(23, "White + Coral", duo(W, "#F97066"), "#FDD7D4", "#FA8D85", "#B4514A", "#F97066", "#14122B"),
        art(24, "White + Black", duo(W, "#18181B"), "#BEBEBF", "#464649", "#18181B", "#18181B", W),
        art(25, "White + Purple", duo(W, "#7C3AED"), "#DAC8FA", "#9661F1", "#7C3AED", "#7C3AED", W),
        art(26, "Off-white + Emerald", duo("#F5F5F4", "#047857"), "#B9D9D0", "#369379", "#047857", "#047857", "#F5F5F4"),
        art(27, "White + Pink", duo(W, "#DB2777"), "#F5C3D9", "#E25292", "#DB2777", "#DB2777", W),
    )
    /** the 17 styles everyone gets (Saved 1–12, 23–27) */
    val NORMAL: List<Style> = ALL.filter { !it.premium }
    /** the 10 premium templates (Saved 13–22), sold in Profile → Templates */
    /** a duotone premium (white + one colour, owner's D40–D45): its foil ring in that colour */
    private fun ringOf(col: String): Grad {
        val k = c(col)
        return Grad(135f, intArrayOf(blend(Color.WHITE, k, .35f), k, blend(Color.BLACK, k, .25f), blend(Color.WHITE, k, .45f)), floatArrayOf(0f, .45f, .8f, 1f))
    }
    private fun premDuo(id: String, no: Int, title: String, col: String, border: String, dash: String) =
        Style(id, no, title, Look.PREMIUM, duo(W, col), c(border), Color.WHITE, c(dash), c("#15141A"), plain("#141414"), 0f, 0, Color.WHITE, ring = ringOf(col))
    private fun premAnim(id: String, no: Int, title: String, anim: Int, g1: String, g2: String, border: String, dash: String, ring: Grad, frame: Int = 0) =
        Style(id, no, title, Look.PREMIUM, two(160f, g1, g2), c(border), Color.WHITE, c(dash), c("#15141A"), plain("#141414"), 0f, 0, Color.WHITE, ring = ring, frame = frame, anim = anim)
    /**
     * The 15 premium templates (owner, 4 Dec 2026: only these, in this order) — 10 still, 5 moving. Sold in Profile → Templates.
     */
    val PREMIUM: List<Style> = listOf(
        byNo(13),                                                     // Obsidian Gold
        Style("pt_midnight_black", 28, "Midnight Black", Look.PREMIUM, two(150f, "#050507", "#1B1A22"), c("#2A2833"), Color.WHITE, c("#4A4756"), c("#15141A"),
            plain("#141414"), 0f, 0, Color.WHITE, ring = Grad(135f, intArrayOf(c("#5A5866"), c("#16151C"), c("#000000"), c("#6E6C7A")), floatArrayOf(0f, .45f, .75f, 1f)), frame = c("#3A3846")),
        byNo(15),                                                     // Sapphire Silver
        byNo(14),                                                     // Pearl Silver
        premDuo("pt_white_navy", 29, "White + Navy", "#1E3A8A", "#C0C8DE", "#4B61A1"),
        premDuo("pt_white_black", 30, "White + Black", "#18181B", "#BEBEBF", "#464649"),
        premDuo("pt_white_purple", 31, "White + Purple", "#7C3AED", "#DAC8FA", "#9661F1"),
        premDuo("pt_white_emerald", 32, "White + Emerald", "#047857", "#B9D9D0", "#369379"),
        premDuo("pt_white_coral", 33, "White + Coral", "#F97066", "#FDD7D4", "#FA8D85"),
        premDuo("pt_white_pink", 34, "White + Pink", "#DB2777", "#F5C3D9", "#E25292"),
        premAnim("pt_cosmic_galaxy", 35, "Cosmic Galaxy", 1, "#140C34", "#05041A", "#6D5BD0", "#8C7BE8",
            Grad(135f, intArrayOf(c("#9FD8FF"), c("#B58CFF"), c("#FFB3E6"), c("#9FD8FF")), floatArrayOf(0f, .35f, .7f, 1f))),
        premAnim("pt_meteor_shower", 36, "Meteor Shower", 2, "#050A24", "#0E1A4A", "#5B7BE0", "#5B7BE0",
            Grad(135f, intArrayOf(c("#CFE6FF"), c("#5B7BE0"), c("#9F7BFF"), c("#CFE6FF")), floatArrayOf(0f, .4f, .75f, 1f))),
        premAnim("pt_pastel_dream", 37, "Pastel Dream", 3, "#F4F0FF", "#E9F4FF", "#C9C2F0", "#A99BE8",
            Grad(135f, intArrayOf(Color.WHITE, c("#D9E4FF"), c("#FFD9EC"), Color.WHITE), floatArrayOf(0f, .35f, .7f, 1f))),
        premAnim("pt_royal_glass", 38, "Royal Glass", 4, "#F3EEFF", "#FFF6E0", "#D8C7F5", "#B59CE8",
            Grad(135f, intArrayOf(c("#F7E7A1"), c("#C9A6FF"), c("#F7E7A1")), floatArrayOf(0f, .5f, 1f))),
        premAnim("pt_gold_marble", 39, "Gold Marble", 5, "#121212", "#0E0E0E", "#D4AF37", "#D4AF37", GOLD, frame = c("#D4AF37")),
    )
    fun byNo(no: Int): Style = ALL.first { it.no == no }

    /**
     * Explore's ticket (owner, 7 Dec 2026): Home's everyday lavender ticket — soft lavender top with the thin doodles, the
     * half-round cuts, the dashed line, the light-purple edge — but with no call button; drawn round each profile.
     * Its top is the same 104 as Home's; the card is as wide and as tall as the caller lays it out ([bounds]).
     */
    fun exploreBg(tint: Int = 0): Drawable {
        val st = byNo(2)
        // owner, 16 Dec 2026: Home's ticket — no doodles, the top a very light colour of the ring ([tint])
        return if (tint != 0) TicketBg(Zm(1f), shown(st, VOICE_K, white = true), CLASSIC.dashW, homeColor = tint)
        else TicketBg(Zm(1f), shown(st, VOICE_K, white = true), CLASSIC.dashW, doodleColor(st, onWhite = true))
    }
    /** where Explore's ticket top ends (its dashed line), in dp from the card's top */
    const val EXPLORE_DASH_Y = EDGE + TOP + DASH_SLOT
    /** a bought premium template by its shop id (the server's card_style), or null */
    /**
     * the bought premium template of a card. Owner, 7 Dec 2026: the old 15 background templates are taken out of the app
     * completely ("पूरी तरह हटा दो") — no card shows one any more, whatever was bought; every card is an everyday style.
     */
    @Suppress("UNUSED_PARAMETER")
    fun premium(id: String?): Style? = null

    /**
     * The owner's demo people (Showcase, only on his phone): every card in a row has a different style, the 17 everyday styles only (owner, 4 Dec: premium shows only when bought)
     * (owner, 3 Dec: "डेमो वाले… हर एक में होनी चाहिए अलग अलग प्लेट्स"). [ONLINE_DEMO] for Online, [NEW_DEMO] for #New.
     */
    private val ONLINE_DEMO = intArrayOf(2, 12, 8, 11, 5, 25, 4, 24, 6, 27, 7, 23, 9, 1, 26, 3, 10)
    private val NEW_DEMO = intArrayOf(1, 26, 3, 10, 12, 8, 11, 5, 25, 4, 24, 6, 27, 7, 23, 9, 2)

    /**
     * The style of each card in a row: a bought premium template first; the demo people their own; everyone else a
     * style for everyone chosen by their id (so a person keeps the same look), moved on to the next free one when the
     * row already has it — no two cards in a row look the same while styles are left.
     */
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
            else if (want != null) NORMAL.firstOrNull { used.add(it.id) } ?: want   // a demo duplicate: the next unused everyday style (premium only when bought)
            else {
                val n = NORMAL.size
                val start = (HomeRules.hash(keys[i]) % n).toInt()
                var s: Style? = null
                for (j in 0 until n) { val t = NORMAL[(start + j) % n]; if (used.add(t.id)) { s = t; break } }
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
    private val CLASSIC = Geo(76f, EDGE + 14f, Sh(0f, 3f, 10f, 0f, Color.argb(20, 0, 0, 0)), 13f, 1.5f, 4.63f, 14f, 0f, 12f, false, 0f, 34f, 12f, 1.8f)
    // the picture tops (Starry Night, the duotones): photo 76, name 13.5, button 34 / 12 px ExtraBold
    private val ART = Geo(76f, EDGE + 14f, Sh(0f, 4f, 14f, 0f, Color.argb(51, 0, 0, 0)), 13f, 1.5f, 4.63f, 13.5f, 0f, 12f, true, 0f, 34f, 12f, 1.8f)
    // the premium foil tickets: the foil ring (76), name 13.5, button 32 / 11.5 px ExtraBold with its soft shadow
    private val PREMIUM_GEO = Geo(76f, EDGE + 14f, null, 13f, 1.5f, 4.63f, 13.5f, .2f, 11.5f, true, .2f, 32f, 10f, 1.4f)
    private fun geo(l: Look) = when (l) { Look.CLASSIC -> CLASSIC; Look.ART -> ART; Look.PREMIUM -> PREMIUM_GEO }

    // owner, 4 Dec 2026 ("F1"): big filled white logos — the phone with its sound waves, the camera with a red dot, a plain chat bubble
    class Doodle(val x: Float, val y: Float, val svg: Svg)
    /** [DOODLES] as its 28 little drawings, each on its own (so each can be put on whole pixels) */
    val DOODLE_ICONS: List<Doodle> by lazy {
        Regex("""translate\(([\d.]+) ([\d.]+)\) rotate\((-?[\d.]+) 4\.5 4\.5\) scale\(0\.3750\)"><path d="([^"]+)""").findAll(DOODLES).map { mt ->
            val (x, y, r, d) = mt.destructured
            Doodle(x.toFloat(), y.toFloat(), Svg.of("""<svg viewBox="0 0 9 9" fill="none" stroke="currentColor" stroke-linecap="round" stroke-linejoin="round"><g transform="rotate($r 4.5 4.5) scale(0.3750)"><path d="$d" stroke-width="1.200"/></g></svg>"""))
        }.toList()
    }
    const val PHONE = """<svg viewBox="0 0 24 24"><path d="M4.5 5h3.6l1.8 4.4-2.2 1.3a10 10 0 0 0 4.6 4.6l1.3-2.2 4.4 1.8v3.6a1 1 0 0 1-1 1A15 15 0 0 1 3.5 6a1 1 0 0 1 1-1z" fill="currentColor" stroke="currentColor" stroke-width="1.6" stroke-linejoin="round"/><path d="M14.5 3.2a6.5 6.5 0 0 1 6.3 6.3M14.3 6.6a3.2 3.2 0 0 1 3.1 3.1" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"/></svg>"""
    const val VIDEO = """<svg viewBox="0 0 24 24"><rect x="2" y="6" width="13.5" height="12" rx="2.8" fill="currentColor" stroke="currentColor" stroke-width="1.6"/><path d="M15.5 10.2l6.2-3.4v10.4l-6.2-3.4z" fill="currentColor" stroke="currentColor" stroke-width="1.6" stroke-linejoin="round"/></svg>"""
    const val CHAT = """<svg viewBox="0 0 24 24"><path d="M4 4h16a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2h-9.5L5 22v-4H4a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z" fill="currentColor"/></svg>"""
    /** the premium mark before the name (owner, 4 Dec: only the crown, no "PRO" words) */
    const val CROWN = """<svg viewBox="0 0 24 24"><path d="M3 8.5l4.6 3.6L12 5l4.4 7.1L21 8.5l-1.9 10H4.9z" fill="#D4A62A" stroke="#D4A62A" stroke-width="1.2" stroke-linejoin="round"/><circle cx="3" cy="8" r="1.6" fill="#D4A62A"/><circle cx="21" cy="8" r="1.6" fill="#D4A62A"/><circle cx="12" cy="4.4" r="1.6" fill="#D4A62A"/></svg>"""
    /**
     * The thin line doodles on the ticket's top (owner, 4 Dec 2026: like WhatsApp's chat wall — very thin, clean, not
     * one on another, faint from afar; cut only by the photo and at the dashed line). 118 × 104 design px, the
     * same on the left and the right (owner: one side clean and the other full looked wrong).
     */
    const val DOODLES = """<svg viewBox="0 0 118 104" fill="none" stroke="currentColor" stroke-linecap="round" stroke-linejoin="round"><g transform="translate(54.5 3) rotate(-12 4.5 4.5) scale(0.3750)"><path d="M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10z" stroke-width="1.200"/></g><g transform="translate(37.5 3) rotate(-8 4.5 4.5) scale(0.3750)"><path d="M9 17V6l9-2v11M9 17a2 2 0 1 1-4 0 2 2 0 0 1 4 0zM18 15a2 2 0 1 1-4 0 2 2 0 0 1 4 0z" stroke-width="1.200"/></g><g transform="translate(71.5 3) rotate(0 4.5 4.5) scale(0.3750)"><path d="M12 3.5l2.5 5.2 5.7.8-4.1 4 1 5.6-5.1-2.7-5.1 2.7 1-5.6-4.1-4 5.7-.8z" stroke-width="1.200"/></g><g transform="translate(12 19) rotate(-14 4.5 4.5) scale(0.3750)"><path d="M4 5h16v10H10l-5 4v-4H4z" stroke-width="1.200"/></g><g transform="translate(97 19) rotate(-8 4.5 4.5) scale(0.3750)"><path d="M19 14.5A7.5 7.5 0 1 1 9.5 5a6 6 0 0 0 9.5 9.5z" stroke-width="1.200"/></g><g transform="translate(20.5 35) rotate(-6 4.5 4.5) scale(0.3750)"><path d="M12 20a8 8 0 1 0 0-16 8 8 0 0 0 0 16zM9 10h.01M15 10h.01M8.5 14a4.5 4.5 0 0 0 7 0" stroke-width="1.200"/></g><g transform="translate(88.5 35) rotate(-12 4.5 4.5) scale(0.3750)"><path d="M5 9h11v5a4 4 0 0 1-4 4H9a4 4 0 0 1-4-4zM16 10h1.5a2 2 0 0 1 0 4H16M9 4v2M12 4v2" stroke-width="1.200"/></g><g transform="translate(3.5 35) rotate(-8 4.5 4.5) scale(0.3750)"><path d="M12 4v4M12 16v4M4 12h4M16 12h4" stroke-width="1.200"/></g><g transform="translate(105.5 35) rotate(0 4.5 4.5) scale(0.3750)"><path d="M7 17h10a3.5 3.5 0 0 0 .5-7 5 5 0 0 0-9.6-1A4 4 0 0 0 7 17z" stroke-width="1.200"/></g><g transform="translate(12 51) rotate(-14 4.5 4.5) scale(0.3750)"><path d="M4 10h16v3H4zM5 13h14v7H5zM12 10v10M12 10s-1-4-3.5-4S7 9 12 10zM12 10s1-4 3.5-4S17 9 12 10z" stroke-width="1.200"/></g><g transform="translate(97 51) rotate(-8 4.5 4.5) scale(0.3750)"><path d="M12 4a2.5 2.5 0 0 1 2.5 2.5v5a2.5 2.5 0 0 1-5 0v-5A2.5 2.5 0 0 1 12 4zM7 11a5 5 0 0 0 10 0M12 16v3" stroke-width="1.200"/></g><g transform="translate(20.5 67) rotate(-6 4.5 4.5) scale(0.3750)"><path d="M4 8h4l1.5-2h5L16 8h4v10H4zM12 16a3 3 0 1 0 0-6 3 3 0 0 0 0 6z" stroke-width="1.200"/></g><g transform="translate(88.5 67) rotate(-12 4.5 4.5) scale(0.3750)"><path d="M3 11l17-7-5 16-3-6z" stroke-width="1.200"/></g><g transform="translate(3.5 67) rotate(-8 4.5 4.5) scale(0.3750)"><path d="M12 9.5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5zM12 9.5V5M12 14.5V19M9.5 12H5M14.5 12H19" stroke-width="1.200"/></g><g transform="translate(105.5 67) rotate(0 4.5 4.5) scale(0.3750)"><path d="M6 4h3l1.5 4-2 1.2a10 10 0 0 0 4.3 4.3l1.2-2 4 1.5v3a1 1 0 0 1-1 1A14 14 0 0 1 5 5a1 1 0 0 1 1-1z" stroke-width="1.200"/></g><g transform="translate(46 83) rotate(-14 4.5 4.5) scale(0.3750)"><path d="M12 20s-7-4.4-7-10a4 4 0 0 1 7-2.6A4 4 0 0 1 19 10c0 5.6-7 10-7 10z" stroke-width="1.200"/></g><g transform="translate(63 83) rotate(-8 4.5 4.5) scale(0.3750)"><path d="M9 17V6l9-2v11M9 17a2 2 0 1 1-4 0 2 2 0 0 1 4 0zM18 15a2 2 0 1 1-4 0 2 2 0 0 1 4 0z" stroke-width="1.200"/></g><g transform="translate(29 83) rotate(-6 4.5 4.5) scale(0.3750)"><path d="M12 3.5l2.5 5.2 5.7.8-4.1 4 1 5.6-5.1-2.7-5.1 2.7 1-5.6-4.1-4 5.7-.8z" stroke-width="1.200"/></g><g transform="translate(80 83) rotate(-12 4.5 4.5) scale(0.3750)"><path d="M4 5h16v10H10l-5 4v-4H4z" stroke-width="1.200"/></g><g transform="translate(12 83) rotate(-8 4.5 4.5) scale(0.3750)"><path d="M19 14.5A7.5 7.5 0 1 1 9.5 5a6 6 0 0 0 9.5 9.5z" stroke-width="1.200"/></g><g transform="translate(97 83) rotate(0 4.5 4.5) scale(0.3750)"><path d="M12 20a8 8 0 1 0 0-16 8 8 0 0 0 0 16zM9 10h.01M15 10h.01M8.5 14a4.5 4.5 0 0 0 7 0" stroke-width="1.200"/></g><g transform="translate(54.5 96.5) rotate(14 4.5 4.5) scale(0.3750)"><path d="M5 9h11v5a4 4 0 0 1-4 4H9a4 4 0 0 1-4-4zM16 10h1.5a2 2 0 0 1 0 4H16M9 4v2M12 4v2" stroke-width="1.200"/></g><g transform="translate(37.5 96.5) rotate(8 4.5 4.5) scale(0.3750)"><path d="M12 4v4M12 16v4M4 12h4M16 12h4" stroke-width="1.200"/></g><g transform="translate(71.5 96.5) rotate(6 4.5 4.5) scale(0.3750)"><path d="M7 17h10a3.5 3.5 0 0 0 .5-7 5 5 0 0 0-9.6-1A4 4 0 0 0 7 17z" stroke-width="1.200"/></g><g transform="translate(20.5 96.5) rotate(12 4.5 4.5) scale(0.3750)"><path d="M4 10h16v3H4zM5 13h14v7H5zM12 10v10M12 10s-1-4-3.5-4S7 9 12 10zM12 10s1-4 3.5-4S17 9 12 10z" stroke-width="1.200"/></g><g transform="translate(88.5 96.5) rotate(8 4.5 4.5) scale(0.3750)"><path d="M12 4a2.5 2.5 0 0 1 2.5 2.5v5a2.5 2.5 0 0 1-5 0v-5A2.5 2.5 0 0 1 12 4zM7 11a5 5 0 0 0 10 0M12 16v3" stroke-width="1.200"/></g><g transform="translate(3.5 96.5) rotate(0 4.5 4.5) scale(0.3750)"><path d="M4 8h4l1.5-2h5L16 8h4v10H4zM12 16a3 3 0 1 0 0-6 3 3 0 0 0 0 6z" stroke-width="1.200"/></g><g transform="translate(105.5 96.5) rotate(14 4.5 4.5) scale(0.3750)"><path d="M3 11l17-7-5 16-3-6z" stroke-width="1.200"/></g></svg>"""

    /** the button's icon: "phone" (13), "video" (15) or none */
    enum class Icon { PHONE, VIDEO, CHAT, NONE }

    /**
     * One ticket card. [face]: the picture (an asset path, like Home's faces). [isNew]: the shining NEW words on the
     * top's corner (#New). The card itself opens the person ([onCard]); its button calls / chats ([onButton]).
     */
    @SuppressLint("ViewConstructor")
    class Card(ctx: Context, private val m: Zm, val style: Style, name: String, face: String, online: Boolean, isNew: Boolean,
               label: String, icon0: Icon, onCard: (() -> Unit)?, onButton: (() -> Unit)?,
               /** the ring round an everyday card's photo (owner, 4 Dec 2026): 0 gold · 1 silver · 2 bronze; -1 the plain white ring;
                *  3 Crystal Glow (owner, 8 Dec 2026: the rings are Premium Profile Templates — PhotoRings.kt) */
               tier: Int = -1,
               /** the small language pill between the photo and the name (owner, 4 Dec 2026), e.g. "Hindi" / "हिन्दी"; "" none */
               lang: String = "",
               /** coins per minute shown in the small pill above the name (owner, 5 Dec 2026); 0 = no pill */
               rate: Int = 0,
               /** what the rate is per: "min" (calls) or "day" (#New's chat: 19 coins a day, owner 5 Dec 2026) */
               rateUnit: String = "min", homeTint: Int = -1) : FrameLayout(ctx) {
        /** no button when [label] is empty (the Templates shop shows the card only) */
        private val noButton = label.isEmpty()
        private val cleanHome = homeTint in 0..5 && !noButton
        private val rateH = if (rate > 0 && !noButton) RATE_SLOT else 0f
        /** Home's cards (owner, 16 Dec 2026): the bigger photo and the taller top */
        private val home = rateH > 0f
        private val lift = if (home) HOME_LIFT else 0f
        private val nameY = if (cleanHome) 125f else NAME_Y + rateH + lift
        private val btnY = if (cleanHome) HOME_ACTION_TOP else BTN_Y + rateH + lift
        private val heightPx = m.pi(if (cleanHome) HOME_PROFILE_HEIGHT else (if (noButton) HEIGHT_NB else HEIGHT) + rateH + lift)
        private var crown: View? = null
        private var nameView: TextView? = null
        init {
            clipChildren = false; clipToPadding = false
            val g = if (cleanHome) CLASSIC else geo(style.look)
            val icon = if (icon0 == Icon.NONE && label == "Chat") Icon.CHAT else icon0
            val kind = kindOf(icon)
            val vis = shown(style, kind, white = true)
            background = if (cleanHome) {
                android.graphics.drawable.GradientDrawable().apply {
                    setColor(Color.WHITE)
                    cornerRadius = m.px(10f)
                    setStroke(m.pi(0.8f).coerceAtLeast(1), Color.rgb(232,232,236))
                }
            } else TicketBg(m, vis, g.dashW, doodleColor(style, onWhite = !style.premium), lift = lift)
            if (cleanHome) elevation = m.px(2f)
            if (!cleanHome && style.anim != 0) addView(AnimTop(ctx, m, style), LayoutParams(-1, -1))

            // the photo (76: a white ring and soft shadow; premium: the foil ring) and the green "online" dot half on its edge
            val photo = FrameLayout(ctx).apply { clipChildren = false; clipToPadding = false }
            // Home's cards (owner, 16 Dec 2026): larger circle with the packaged avatar's closer face framing
            val pS = if (cleanHome) 102f else if (home) HOME_PHOTO else g.photo
            val pTop = if (cleanHome) 6f else if (home) g.photoTop - 4f else g.photoTop
            val dIn = if (cleanHome) 11f else g.dotIn * pS / g.photo
            // no face (the Templates shop, owner 4 Dec 2026): the template only — the photo's place in one soft colour of the template
            val art = if (cleanHome) homePortrait(ctx, face) else null
            val pic: View = if (art != null) android.widget.ImageView(ctx).apply {
                scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                setImageBitmap(art)
            } else if (face.isEmpty()) View(ctx).apply { background = CssBox(blend(style.top.cols[0], Color.WHITE, .16f), 999f) }
                else CoverPic(ctx, "", 0f, round = true).apply { bitmap = Tf.pic(ctx, face) }   // Shared avatar presentation; ordinary member photos are unchanged.
            val flat = icon != Icon.NONE && !style.premium && face.isNotEmpty()
            if (cleanHome) {
                photo.addView(pic, LayoutParams(-1, -1, Gravity.CENTER))
            } else if (style.premium) {
                photo.background = FoilRing(m, style)
                photo.addView(pic, LayoutParams(m.pi(pS - 9f), m.pi(pS - 9f), Gravity.CENTER))
            } else if (tier >= 0) {
                val ph = m.pi(pS * PRing.PHOTO)
                photo.addView(pic, LayoutParams(ph, ph, Gravity.CENTER))
                photo.addView(ProfileRingView(ctx, tier), LayoutParams(-1, -1, Gravity.CENTER))
            } else {
                photo.background = CssBox(Color.WHITE, pS / 2f * m.z, shadows = g.photoShadow?.let { listOf(Sh(it.dx * m.z, it.dy * m.z, it.blur * m.z, 0f, it.color)) } ?: emptyList())
                photo.addView(pic, LayoutParams(m.pi(pS - 6f), m.pi(pS - 6f), Gravity.CENTER))
            }
            // the green dot breathes (owner, 5 Dec 2026): its view is wider than the dot so the soft ring can go out round it;
            // the dot's middle stays where it was
            if (online && (flat || cleanHome)) {
                photo.addView(View(ctx).apply { background = CssBox(c("#22C55E"), 999f, g.dotEdge * m.z, Color.WHITE); importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO },
                    LayoutParams(m.pi(g.dot), m.pi(g.dot), Gravity.TOP or Gravity.END).apply { topMargin = m.pi(dIn); rightMargin = m.pi(dIn) })
            } else if (online) {
                val d = g.dot * 2.4f
                val shift = dIn + g.dot / 2f - d / 2f
                photo.addView(HP.BreathDot(ctx, m.px(g.dot), m.px(g.dotEdge)),
                    LayoutParams(m.pi(d), m.pi(d), Gravity.TOP or Gravity.END).apply { topMargin = m.pi(shift); rightMargin = m.pi(shift) })
            }
            addView(photo, LayoutParams(m.pi(pS), m.pi(pS), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = m.pi(pTop) })

            // the language pill: white, a thin lavender edge, sitting on the photo's lower edge (half on it, half under it)
            if (lang.isNotEmpty()) {
                val pill = TextView(ctx).apply {
                    text = lang; isSingleLine = true; gravity = Gravity.CENTER
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, m.px(if (cleanHome) 8f else 10.5f)); setTextColor("#5D5578".toColorInt())
                    typeface = Typeface.create(jakarta(ctx, false), Typeface.BOLD)
                    includeFontPadding = false
                    setPadding(m.pi(9f), 0, m.pi(9f), 0)
                    background = CssBox(Color.WHITE, 8f * m.z, 1f * m.z, "#E3DCF7".toColorInt(),
                        shadows = listOf(Sh(0f, 2f * m.z, 5f * m.z, 0f, Color.argb(20, 60, 30, 140))))
                    importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                }
                addView(pill, LayoutParams(-2, m.pi(if (cleanHome) 12f else 16f), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = m.pi(if (cleanHome) 92.5f else pTop + pS - 9f) })
            }

            // NEW: only the words, shining (owner, 4 Dec 2026), 8 / 7 in from the card's inside
            if (isNew) {
                val tag = NewWords(ctx, m)
                addView(tag, LayoutParams(tag.viewW, tag.viewH, Gravity.TOP or Gravity.START).apply {
                    leftMargin = m.pi(EDGE + 8f); topMargin = m.pi(if (cleanHome) 6f else EDGE + 7f)
                })
            }

            // the coin rate (owner, 5 Dec 2026): a small lavender pill — the TF coin and "10/min" — right above the name
            if (rateH > 0f) {
                val pill = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    background = CssBox("#FFF8E1".toColorInt(), 999f, 1f * m.z, "#FDE7A9".toColorInt())   // (owner, 7 Dec 2026: warm gold rate badge)
                    setPadding(m.pi(5f), 0, m.pi(7f), 0)
                    importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                }
                val coinSize = m.pi(if (cleanHome) 8f else 11f)
                pill.addView(HD.coin(ctx), LinearLayout.LayoutParams(coinSize, coinSize).apply { rightMargin = m.pi(3f) })
                pill.addView(words(ctx, m, "$rate/$rateUnit", if (cleanHome) 8.5f else 10.5f, true, 0f, "#D97706".toColorInt()), LinearLayout.LayoutParams(-2, -2))
                addView(pill, LayoutParams(-2, m.pi(if (cleanHome) 12.5f else RATE_H), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = m.pi(if (cleanHome) 109.5f else NAME_Y - 2f + lift) })
            }

            // the name, in the middle; a premium card's crown just before it (the name stays in the middle)
            val nv = words(ctx, m, name, if (cleanHome) 10f else g.nameSize, false, g.nameLs, if (cleanHome) Color.rgb(17,25,55) else vis.name).apply { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
            nameView = nv
            addView(nv, LayoutParams(-1, m.pi(if (cleanHome) 13f else NAME_H), Gravity.TOP).apply { topMargin = m.pi(nameY); leftMargin = m.pi(EDGE + SIDE); rightMargin = m.pi(EDGE + SIDE) })
            if (!cleanHome && style.premium) {
                val cv = SvgView(ctx, Svg.of(CROWN)).apply { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
                crown = cv
                addView(cv, LayoutParams(m.pi(14f), m.pi(14f), Gravity.TOP or Gravity.START))
            }

            // the button (owner, 4 Dec 2026 "F1"): Voice call purple, Video call black, Chat pink with a white inner edge;
            // big white logos, extra-bold words, no shadow (it sits on the card)
            if (!noButton) addButton(ctx, kind, icon, label, name, onButton)
            contentDescription = if (rateH > 0f) "$name, $rate coins per ${if (rateUnit == "day") "day" else "minute"}" else name
            // owner, 11 Dec 2026: the ticket itself never presses in — only its Voice / Video / Chat button does
            // owner, 12 Dec 2026: a tap on the ticket shows a soft dark shade over it (no sinking, no vibration)
            if (onCard != null) { setOnClickListener { onCard() }; Ui.noPress(this); isHapticFeedbackEnabled = false }
        }
        private val shadeP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(34, 18, 10, 40) }
        override fun drawableStateChanged() { super.drawableStateChanged(); invalidate() }
        override fun dispatchDraw(canvas: Canvas) {
            super.dispatchDraw(canvas)
            if (isPressed) (background as? TicketBg)?.let { canvas.drawPath(it.shadePath, shadeP) }
        }
        private fun addButton(ctx: Context, kind: Kind, icon: Icon, label: String, name: String, onButton: (() -> Unit)?) {
            val btn = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
                val pill = KindButton(m, kind, !cleanHome && icon == Icon.CHAT)
                val inset = m.pi(HOME_ACTION_INSET_Y)
                background = if (cleanHome) android.graphics.drawable.InsetDrawable(pill, 0, inset, 0, inset) else pill
                contentDescription = if (icon == Icon.NONE || icon == Icon.CHAT) "$label with $name" else "$label $name"
            }
            if (icon != Icon.NONE) {
                val sz = if (cleanHome) 13f else when (icon) { Icon.VIDEO -> 23f; Icon.CHAT -> 21f; else -> 22f }
                btn.addView(SvgView(ctx, Svg.of(when (icon) { Icon.VIDEO -> VIDEO; Icon.CHAT -> CHAT; else -> PHONE }), Color.WHITE).apply { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO },
                    LinearLayout.LayoutParams(m.pi(sz), m.pi(sz)).apply { rightMargin = m.pi(2f) })
            }
            // owner, 4 Dec 2026: the words a little smaller and thinner (Bold, no extra outline); the logos stay as they were
            btn.addView(words(ctx, m, label, if (cleanHome) 9f else if (icon == Icon.CHAT) 13.5f else 12.5f, false, -.1f, Color.WHITE).apply {
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(-2, -2))
            addView(btn, LayoutParams(-1, m.pi(if (cleanHome) HOME_ACTION_SLOT else BTN_SLOT), Gravity.TOP).apply {
                val side = m.pi(if (cleanHome) HOME_ACTION_INSET_X else EDGE + SIDE)
                topMargin = m.pi(btnY); leftMargin = side; rightMargin = side
            })
            if (onButton != null) {
                btn.setOnClickListener { onButton() }
                // the pill sinks a little (owner, 5 Dec 2026); no vibration (owner, 12 Dec 2026: Voice / Video / Chat never buzz the phone)
                btn.setTag(Ui.R_PRESS, true)
                btn.isHapticFeedbackEnabled = false
                btn.setOnTouchListener { v, e ->
                    when (e.actionMasked) {
                        android.view.MotionEvent.ACTION_DOWN -> Press.down(v, 0.93f)
                        android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> Press.up(v)
                    }
                    false
                }
            } else { btn.isClickable = false; btn.isFocusable = false }
        }
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(heightPx, MeasureSpec.EXACTLY))
        }
        override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
            super.onLayout(changed, left, top, right, bottom)
            val cv = crown ?: return
            val nv = nameView ?: return
            // the crown 3 before the name's first letter, level with it; the name itself keeps the middle
            val tw = minOf(nv.paint.measureText(nv.text.toString()), nv.width.toFloat())
            val x = nv.left + (nv.width - tw) / 2f - m.px(3f) - cv.width
            val y = nv.top + (nv.height - cv.height) / 2f - m.px(.8f)
            cv.layout(Math.round(x), Math.round(y), Math.round(x) + cv.width, Math.round(y) + cv.height)
        }
    }

    // ═════════════════ the everyday look (owner, 4 Dec 2026) ═════════════════
    // Everyday tickets: a white top with the doodles; the ticket's edge and dashed line a very light shade of its button's colour.
    private class Kind(val fill: Int, val border: Int, val dash: Int, val fill2: Int = 0)
    // owner, 5 Dec 2026 (Home polish): Voice call a vivid purple run; Video call no longer harsh black — a dark indigo →
    // royal magenta run that belongs to the purple theme; Chat stays pink with its white inner edge
    // owner, 5 Dec 2026 (later): simple flat buttons, no 3D look — Voice call plain purple, Video call black again
    // owner, 7 Dec 2026: Voice call #7C4DFF; Video call no longer black — a royal purple → indigo run (#6C3CE9 → #4A1FB8)
    // owner, 23 Dec 2026 (one look for the whole app): Voice is the app's one purple, as in every pop-up and chat
    private val VOICE_K = Kind(One.PRI, c("#E3DAFB"), c("#CBBDF6"))
    // OWNER RULE (7 Dec 2026, said again because it kept changing): the Video call button is BLACK. Do not change its
    // colour in any palette / polish pass unless the owner himself asks for a new colour.
    private val VIDEO_K = Kind(c("#15141F"), c("#E6E4EC"), c("#CFCDD8"))
    private val CHAT_K = Kind(c("#FF2E7E"), c("#FCDCE8"), c("#F7B9D0"))
    private fun kindOf(icon: Icon) = when (icon) { Icon.VIDEO -> VIDEO_K; Icon.CHAT -> CHAT_K; else -> VOICE_K }

    private fun lum(col: Int) = (.3f * Color.red(col) + .59f * Color.green(col) + .11f * Color.blue(col)) / 255f
    /** [a] over [b]: k = how much of a */
    private fun blend(a: Int, b: Int, k: Float) = Color.rgb(
        Math.round(Color.red(b) + (Color.red(a) - Color.red(b)) * k), Math.round(Color.green(b) + (Color.green(a) - Color.green(b)) * k), Math.round(Color.blue(b) + (Color.blue(a) - Color.blue(b)) * k))
    /** the doodles' colour: everyday = the style's own colour, very light; premium = its foil (dark tops: gold sunk into the dark) */
    private fun doodleColor(st: Style, onWhite: Boolean = false): Int {
        if (st.anim != 0) return 0                       // the moving tops have their own art
        if (st.id == "pt_midnight_black") return c("#3E3C48")
        if (st.premium) {
            val first = st.top.cols[0]
            return if (lum(first) < .4f) blend(c("#E2C064"), first, .42f) else faint(st.dash, first)
        }
        val cand = st.top.cols.filter { lum(it) < .82f }
        val acc = if (cand.isEmpty()) st.dash else cand.minByOrNull { abs(lum(it) - .45f) }!!
        return faint(acc, if (onWhite) Color.WHITE else "#F7F3FF".toColorInt())   // (on the soft lavender top / on the white top)
    }
    /** how much darker than the white the doodles are — the same on every card (contrast 1.42 : 1), whatever its colour */
    private const val DOODLE_CONTRAST = 1.42
    private fun relLum(col: Int): Double {
        fun ch(v: Int): Double { val x = v / 255.0; return if (x <= .03928) x / 12.92 else Math.pow((x + .055) / 1.055, 2.4) }
        return .2126 * ch(Color.red(col)) + .7152 * ch(Color.green(col)) + .0722 * ch(Color.blue(col))
    }
    private fun contrastOn(a: Int, bg: Int) = (relLum(bg) + .05) / (relLum(a) + .05)
    /**
     * [acc]'s colour, as faint on [bg] as [DOODLE_CONTRAST] (owner, 4 Dec 2026: on some cards the doodles were nearly gone,
     * on others clear — each card had taken its colour's own lightness). Too light a colour is first darkened (its hue kept).
     */
    private fun faint(acc: Int, bg: Int): Int {
        var a = acc
        var n = 0
        while (contrastOn(a, bg) < DOODLE_CONTRAST * 1.6 && n < 40) { a = blend(Color.BLACK, a, .08f); n++ }
        var lo = 0f; var hi = 1f                       // k = how much of the colour over the background
        repeat(18) { val k = (lo + hi) / 2f; if (contrastOn(blend(a, bg, k), bg) < DOODLE_CONTRAST) lo = k else hi = k }
        return blend(a, bg, hi)
    }
    /**
     * what the ticket draws: premium as bought; everyday (owner, 5 Dec 2026) a soft lavender card — a light lavender
     * run on the top, #FAF8FF below — with one thin light-purple edge; the dashed line keeps its button's light shade
     */
    private fun shown(st: Style, k: Kind, white: Boolean = false): Style = if (st.premium) st else
        Style(st.id, st.no, st.title, st.look, if (white) WHITE_TOP else PAPER_TOP, PAPER_EDGE, PAPER, k.dash, c("#15153A"), st.btn, 0f, 0, Color.WHITE)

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
    class TicketBg(private val m: Zm, private val st: Style, private val dashW: Float, private val doodle: Int = 0, private val homeColor: Int = 0, private val lift: Float = 0f) : Drawable() {
        private val doodles: List<Doodle>? = if (doodle != 0) DOODLE_ICONS else null
        private val shape = Path()
        /** the ticket's outline (the card with its two holes) — the tap shade is drawn in it */
        val shadePath: Path get() = shape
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
            CssBox(Color.TRANSPARENT, RADIUS * m.z, shadows = listOf(Sh(0f, 10f * m.z, 24f * m.z, 0f, Color.argb(26, 20, 16, 10))))
            // everyday cards (owner, 5 Dec 2026): a soft purple drop shadow so they lift off the page
            else CssBox(Color.TRANSPARENT, RADIUS * m.z, shadows = listOf(Sh(0f, 6f * m.z, 16f * m.z, 0f, Color.argb(20, 108, 60, 233))))   // (owner, 7 Dec 2026: rgba(108,60,233,.08))

        override fun onBoundsChange(b: Rect) {
            super.onBoundsChange(b)
            val u = m.px(1f)
            val l = b.left.toFloat(); val t = b.top.toFloat(); val r = b.right.toFloat(); val bt = b.bottom.toFloat()
            val cy = t + (CUT_Y + lift) * u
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
            topBox.set(l + EDGE * u, t + EDGE * u, r - EDGE * u, t + (EDGE + TOP + lift) * u)
            val ir = (RADIUS - EDGE) * u
            val tp = Path().apply { addRoundRect(topBox, floatArrayOf(ir, ir, ir, ir, 0f, 0f, 0f, 0f), Path.Direction.CW) }
            topPath.reset(); topPath.op(tp, shape, Path.Op.INTERSECT)
            topShader = if (homeColor != 0) android.graphics.LinearGradient(0f, topBox.top, 0f, topBox.bottom, homeColor, Color.WHITE, Shader.TileMode.CLAMP) else if (st.top.plain) null else st.top.shader(topBox.left, topBox.top, topBox.width(), topBox.height())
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
            bake(b)
        }

        // (owner's Speed check, 10 Dec 2026: hiding #New took 18 ms off each Home frame, Online 14 — a card was drawn
        // from dozens of shapes, cut-outs and little doodles in EVERY frame) the whole card, its shadow too, is painted
        // ONCE into a picture; each frame puts that one picture down
        private var baked: android.graphics.Bitmap? = null
        private val pad = m.px(40f)
        // (11 Dec 2026) the picture is only as big as the shadow really reaches (it was 40 all round: a third of the picture
        // was see-through edge the graphics chip still had to go over in every frame). Never more than the old 40.
        private val padX: Int; private val padT: Int; private val padB: Int
        init {
            val s = shadow?.shadows?.firstOrNull()
            val reach = if (s == null) 2f else Ui.dp(s.blur) / 2f * 3f + maxOf(0f, Ui.dp(s.spread)) + 3f
            val dy = if (s == null) 0f else Ui.dp(s.dy)
            val dx = if (s == null) 0f else Math.abs(Ui.dp(s.dx))
            padX = minOf(pad, reach + dx).toInt().coerceAtLeast(2)
            padT = minOf(pad, reach - dy).toInt().coerceAtLeast(2)
            padB = minOf(pad, reach + dy).toInt().coerceAtLeast(2)
        }
        private val bakedPaint = Paint(Paint.FILTER_BITMAP_FLAG)
        private fun bake(b: Rect) {
            baked = null
            val w = b.width() + 2 * padX; val h = b.height() + padT + padB
            if (b.width() <= 0 || b.height() <= 0 || w > 2400 || h > 2400) return
            // cards of the same look and size share one picture
            val key = "t|${System.identityHashCode(st)}|$homeColor|$doodle|$dashW|$lift|${m.z}|${b.width()}x${b.height()}|$padX,$padT,$padB"
            Baked.get(key)?.let { baked = it; return }
            try {
                val bmp = createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp)
                c.translate(padX - b.left.toFloat(), padT - b.top.toFloat())
                drawRaw(c)
                Baked.put(key, bmp); baked = bmp
            } catch (e: Throwable) { baked = null }
        }

        override fun draw(c: Canvas) {
            val bmp = baked
            if (bmp != null) { c.drawBitmap(bmp, (bounds.left - padX).toFloat(), (bounds.top - padT).toFloat(), bakedPaint); return }
            drawRaw(c)
        }

        private fun drawRaw(c: Canvas) {
            val b = bounds
            if (b.width() <= 0 || b.height() <= 0) return
            val u = m.px(1f)
            // premium: the soft shadow under the ticket (not where the page-coloured holes are)
            shadow?.let {
                c.withSave {
                if (android.os.Build.VERSION.SDK_INT >= 26) c.clipOutPath(cuts) else @Suppress("DEPRECATION") c.clipPath(cuts, android.graphics.Region.Op.DIFFERENCE)
                it.draw(c)
                }
            }
            // the card (white / ivory)
            fill.shader = null; fill.color = st.bottom
            c.drawPath(shape, fill)
            // the coloured top
            if (topShader != null) { fill.shader = topShader; c.drawPath(topPath, fill); fill.shader = null }
            else { fill.color = st.top.cols[0]; c.drawPath(topPath, fill) }
            // the thin doodles, inside the top only (the photo covers some; the dashed line cuts the lowest)
            doodles?.let {
                c.withSavedCanvas { c.clipPath(topPath)
                    // each little drawing put on whole pixels (all of them sit the same on the screen's pixels, so every one is
                    // as clear as the others, left and right alike), its lines never thinner than one pixel (lighter instead)
                    val x0 = topBox.left - EDGE * u; val y0 = topBox.top
                    for (d in it) {
                        val x = Math.round(x0 + d.x * u).toFloat(); val y = Math.round(y0 + d.y * (TOP + lift) / TOP * u).toFloat()
                        d.svg.draw(c, x, y, 9f * u, 9f * u, doodle, meet = false, minStrokePx = 1f)
                    }
                }
            }
            if (st.stars || sheenShader != null) {
                c.withSavedCanvas { c.clipPath(topPath)
                    if (st.stars) {
                        val kx = topBox.width() / 140f; val ky = topBox.height() / 104f
                        var i = 0
                        while (i < STARS.size) {
                            val x = topBox.left + STARS[i] * kx; val y = topBox.top + STARS[i + 1] * ky
                            fill.color = Color.argb((STARS[i + 3] * 255).toInt(), 255, 255, 255)
                            oval.set(x - STARS[i + 2] * kx, y - STARS[i + 2] * ky, x + STARS[i + 2] * kx, y + STARS[i + 2] * ky); c.drawOval(oval, fill)
                            i += 4
                        }
                        // the crescent moon: a yellow round, a dark round over it
                        fill.color = "#FDE68A".toColorInt()
                        oval.set(topBox.left + 109f * kx, topBox.top + 11f * ky, topBox.left + 127f * kx, topBox.top + 29f * ky); c.drawOval(oval, fill)
                        fill.color = "#14204A".toColorInt()
                        oval.set(topBox.left + 114f * kx, topBox.top + 9f * ky, topBox.left + 130f * kx, topBox.top + 25f * ky); c.drawOval(oval, fill)
                    }
                    sheenShader?.let { fill.shader = it; c.drawRect(topBox, fill); fill.shader = null }
                }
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
            // (everyday: one crisp 1 px light-purple edge; premium keeps its 1.5)
            line.color = st.border; line.strokeWidth = if (st.premium) EDGE * u else maxOf(1f, u)
            c.drawPath(edge, line)
        }

        override fun setAlpha(alpha: Int) { fill.alpha = alpha; bakedPaint.alpha = alpha }
        override fun setColorFilter(cf: ColorFilter?) { fill.colorFilter = cf; bakedPaint.colorFilter = cf }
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

    /**
     * An everyday card's metal ring (owner, 4 Dec 2026): a sweep of the metal's light and dark, then a thin white edge.
     * Drawn as 90 short arcs, each its own colour (owner, 8 Dec 2026: a thin dark line showed on the ring's right side —
     * Android's sweep gradient leaves a seam where it starts; the arcs have none).
     */
    /** Home cards' ring (owner, 13 Dec 2026, pick "G", then gold / silver / bronze): one flat circle line */
    private const val FLAT_RING = 3f
    class FlatRing(color: Int, private val w: Float) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = w; this.color = color }
        override fun draw(c: Canvas) {
            val b = bounds
            c.drawCircle(b.exactCenterX(), b.exactCenterY(), minOf(b.width(), b.height()) / 2f - w / 2f, p)
        }
        override fun setAlpha(alpha: Int) { p.alpha = alpha }
        override fun setColorFilter(cf: android.graphics.ColorFilter?) { p.colorFilter = cf }
        @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }
    class TierRing(private val m: Zm, private val tier: Int, private val hollow: Boolean = false) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val arc = RectF()
        private val seg = IntArray(N)
        private fun cols(): IntArray = when (tier) {
            0 -> intArrayOf(c("#F9D976"), c("#C68B12"), c("#FFF1B0"), c("#D9A22A"), c("#F9D976"))   // gold
            1 -> intArrayOf(c("#F1F3F8"), c("#9AA3B5"), c("#FFFFFF"), c("#B8BFCC"), c("#F1F3F8"))   // silver
            else -> intArrayOf(c("#F2C29A"), c("#9A5A2B"), c("#FFE0C4"), c("#B8703A"), c("#F2C29A")) // bronze
        }
        init {
            // the same colours, in the same places, as the sweep had (start at the right, going clockwise)
            val k = cols(); val n = k.size - 1
            for (i in 0 until N) {
                val f = (i + .5f) / N * n; val j = f.toInt().coerceAtMost(n - 1); val t = f - j
                seg[i] = mix(k[j], k[j + 1], t)
            }
        }
        private fun mix(a: Int, b: Int, t: Float): Int = Color.rgb(
            Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
            Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
            Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t))
        // (Speed check, 10 Dec 2026: 90 little arcs for every ring in every frame — on Home a dozen rings or more) the
        // ring is painted once into a picture of its size; each frame puts the picture down
        private var baked: android.graphics.Bitmap? = null
        private val bakedPaint = Paint(Paint.FILTER_BITMAP_FLAG)
        override fun onBoundsChange(b: Rect) {
            super.onBoundsChange(b)
            baked = null
            if (b.width() <= 0 || b.height() <= 0 || b.width() > 1500 || b.height() > 1500) return
            val key = "r|$tier|$hollow|${m.z}|${b.width()}x${b.height()}"
            Baked.get(key)?.let { baked = it; return }
            try {
                val bmp = createBitmap(b.width(), b.height(), android.graphics.Bitmap.Config.ARGB_8888)
                val c = Canvas(bmp); c.translate(-b.left.toFloat(), -b.top.toFloat()); drawRaw(c); Baked.put(key, bmp); baked = bmp
            } catch (e: Throwable) { baked = null }
        }
        override fun draw(c: Canvas) {
            val bmp = baked
            if (bmp != null) { c.drawBitmap(bmp, bounds.left.toFloat(), bounds.top.toFloat(), bakedPaint); return }
            drawRaw(c)
        }
        private fun drawRaw(c: Canvas) {
            val b = bounds
            val cx = b.exactCenterX(); val cy = b.exactCenterY(); val r = b.width() / 2f
            val w = m.px(3.5f)
            // a little wider than the white edge leaves, so the white circle drawn after it gives the same inner line
            val sw = w + m.px(.6f); val rr = r - sw / 2f
            arc.set(cx - rr, cy - rr, cx + rr, cy + rr)
            p.style = Paint.Style.STROKE; p.strokeWidth = sw; p.strokeCap = Paint.Cap.BUTT
            val step = 360f / N
            for (i in 0 until N) { p.color = seg[i]; c.drawArc(arc, i * step - .4f, step + .8f, false, p) }
            // hollow (the Templates page, owner 12 Dec 2026): only the ring, nothing in its middle
            if (hollow) return
            p.style = Paint.Style.FILL
            p.color = Color.WHITE; c.drawCircle(cx, cy, r - w, p)
        }
        override fun setAlpha(alpha: Int) { p.alpha = alpha; bakedPaint.alpha = alpha }
        override fun setColorFilter(cf: ColorFilter?) { p.colorFilter = cf }
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
        private companion object { const val N = 90 }
    }

    /**
     * The button (owner, 4 Dec 2026 "F1"): one plain colour, round 12, no shadow; Chat with a white inner edge inside a
     * thin pink one (both inside the 34 high slot).
     */
    private class KindButton(private val m: Zm, private val k: Kind, private val edged: Boolean) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()
        private var sh: Shader? = null
        override fun onBoundsChange(b: Rect) {
            super.onBoundsChange(b)
            sh = if (k.fill2 != 0) css(115f, b.left.toFloat(), b.top.toFloat(), b.width().toFloat(), b.height().toFloat(), intArrayOf(k.fill, k.fill2), null) else null
        }
        override fun draw(c: Canvas) {
            // owner, 5 Dec 2026 (Home polish): every button a full pill (999)
            r.set(bounds)
            val rad = r.height() / 2f
            p.style = Paint.Style.FILL; p.color = k.fill; p.shader = sh
            c.drawRoundRect(r, rad, rad, p)
            p.shader = null
            if (edged) {
                val o = m.px(1.5f); val w = m.px(2f)
                r.inset(o + w / 2f, o + w / 2f)
                p.style = Paint.Style.STROKE; p.strokeWidth = w; p.color = Color.WHITE
                c.drawRoundRect(r, rad - o - w / 2f, rad - o - w / 2f, p)
            }
        }
        override fun setAlpha(alpha: Int) { p.alpha = alpha }
        override fun setColorFilter(cf: ColorFilter?) { p.colorFilter = cf }
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    /**
     * NEW as words only (owner, 4 Dec 2026): red-to-orange letters, and twice in every round two thick bands — yellow
     * with silver in their middle — race through the letters, fast, then a short rest. Nothing is drawn outside the
     * letters. Runs only while it can be seen (LoopView).
     */
    @SuppressLint("ViewConstructor")
    class NewWords(ctx: Context, private val m: Zm) : LoopView(ctx, 1150L) {
        private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = jakarta(ctx, true); textSize = m.px(9.5f); letterSpacing = 1.3f / 9.5f
        }
        private val textW = tp.measureText("NEW")
        private val fm = tp.fontMetrics
        val viewW = Math.ceil(textW.toDouble()).toInt() + m.pi(2f)
        val viewH = Math.ceil((fm.descent - fm.ascent).toDouble()).toInt()
        private val baseline = -fm.ascent
        private val base = LinearGradient(0f, 0f, textW, 0f, intArrayOf(c("#E8112D"), c("#FF3B1F"), c("#FF7A00")), null, Shader.TileMode.CLAMP)
        private val bandW = textW * .42f
        private val gapW = textW * .22f
        private val runW = 2 * bandW + gapW
        private val Y = c("#FFD400"); private val S = c("#F2F4F7"); private val T = Color.argb(0, 255, 212, 0)
        private val bands = LinearGradient(0f, 0f, runW, 0f,
            intArrayOf(T, Y, S, Y, T, T, Y, S, Y, T),
            floatArrayOf(0f, .12f, .21f, .30f, bandW / runW, (bandW + gapW) / runW, (bandW + gapW) / runW + .12f, (bandW + gapW) / runW + .21f, (bandW + gapW) / runW + .30f, 1f),
            Shader.TileMode.CLAMP)
        private val shine = Paint(tp).apply { shader = bands }
        private val mtx = Matrix()
        init {
            tp.shader = base
            contentDescription = "New"
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        override fun onDraw(c: Canvas) {
            c.drawText("NEW", 0f, baseline, tp)
            // the race: in the first 55 % of the round, from before the word to past it (linear, fast), then a rest
            if (t < .55f) {
                val x = -runW + (textW + runW) * (t / .55f)
                mtx.setTranslate(x, 0f)
                bands.setLocalMatrix(mtx)
                c.drawText("NEW", 0f, baseline, shine)
            }
        }
    }


    /**
     * The moving top of the 5 animated premium templates (owner, 4 Dec 2026), drawn over the ticket's top only and
     * under the photo, looping for ever (only while on screen — LoopView): 1 Cosmic Galaxy (a slowly turning nebula,
     * ~95 stars twinkling each at its own pace, 3 soft star flares and 5 small stars that glint), 2 Meteor Shower
     * (twinkling stars and shooting stars again and again), 3 Pastel Dream / 4 Royal Glass (soft coloured lights drifting
     * behind frosted glass — a whole pane / small glass tiles; no shine line), 5 Gold Marble (gold veins that draw in and
     * glow on black marble, no shine sweep). Sizes are the design's 118 × 104 top (× [Zm]).
     */
    @SuppressLint("ViewConstructor")
    class AnimTop(ctx: Context, private val m: Zm, private val st: Style) : LoopView(ctx, 60_000L) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val ln = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        private val clip = Path()
        private val r = RectF()
        private val rnd = java.util.Random(st.id.hashCode().toLong())
        private fun rf(a: Float, b: Float) = a + rnd.nextFloat() * (b - a)
        /** a point away from the photo mostly (like the design: 65 % of those near it are moved) */
        private fun pt(y0: Float = 2f, y1: Float = 100f): FloatArray {
            while (true) {
                val x = rf(2f, 114f); val y = rf(y0, y1)
                if (Math.hypot((x - 57).toDouble(), (y - 52).toDouble()) > 42 || rnd.nextFloat() < .35f) return floatArrayOf(x, y)
            }
        }
        // stars: x, y, size, colour, period (s), phase (s)
        private val stars = ArrayList<FloatArray>()
        private val starCol = ArrayList<Int>()
        private val meteors = ArrayList<FloatArray>()
        init {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            isClickable = false
            when (st.anim) {
                1 -> repeat(95) {
                    val q = pt(); val rr = rnd.nextFloat()
                    stars.add(floatArrayOf(q[0], q[1], if (rr < .6f) .7f else if (rr < .9f) 1.1f else 1.6f, rf(2.5f, 6f), rf(0f, 6f)))
                    starCol.add(c(listOf("#FFFFFF", "#FFFFFF", "#DCE8FF", "#FFF1DC", "#E8DEFF")[rnd.nextInt(5)]))
                }
                2 -> {
                    repeat(50) { val q = pt(); stars.add(floatArrayOf(q[0], q[1], listOf(.8f, 1f, 1.3f)[rnd.nextInt(3)], rf(.9f, 2.4f), rf(0f, 3f))); starCol.add(Color.WHITE) }
                    repeat(6) { meteors.add(floatArrayOf(rf(60f, 150f), rf(-10f, 40f), rf(1.6f, 2.4f), rf(0f, 2.4f), rf(30f, 50f))) }
                }
            }
        }
        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            super.onSizeChanged(w, h, ow, oh)
            val u = m.px(1f); val e = EDGE * u
            val ir = (RADIUS - EDGE) * u
            clip.reset(); clip.addRoundRect(RectF(e, e, w - e, e + TOP * u), floatArrayOf(ir, ir, ir, ir, 0f, 0f, 0f, 0f), Path.Direction.CW)
        }
        /** piecewise linear keyframes (t 0..1) */
        private fun key(t: Float, ts: FloatArray, vs: FloatArray): Float {
            for (i in 1 until ts.size) if (t <= ts[i]) { val k = (t - ts[i - 1]) / (ts[i] - ts[i - 1]); return vs[i - 1] + (vs[i] - vs[i - 1]) * k }
            return vs.last()
        }
        private fun ph(sec: Float, period: Float, phase: Float) = (((sec + phase) % period) + period) % period / period
        private fun ease(x: Float) = (1f - cos(Math.PI * x).toFloat()) / 2f

        override fun onDraw(c: Canvas) {
            // seconds on a running clock (not the 60 s loop, so nothing jumps when the loop starts again)
            val sec = (android.os.SystemClock.uptimeMillis() % 3_600_000L) / 1000f
            val u = m.px(1f)
            c.withSavedCanvas { c.clipPath(clip)
                c.translate(EDGE * u, EDGE * u)
                c.scale(u, u)            // from here on: the design's px in the top (0..118 × 0..104)
                when (st.anim) {
                    1 -> cosmic(c, sec)
                    2 -> meteor(c, sec)
                    3, 4 -> glass(c, sec, st.anim == 4)
                    5 -> marble(c, sec)
                }
            }
        }

        private fun glow(c: Canvas, x: Float, y: Float, rad: Float, col: Int, a: Float) {
            p.color = Color.WHITE
            p.shader = android.graphics.RadialGradient(x, y, rad, intArrayOf(Color.argb((a * 255).toInt().coerceIn(0, 255), Color.red(col), Color.green(col), Color.blue(col)), Color.argb(0, Color.red(col), Color.green(col), Color.blue(col))), null, Shader.TileMode.CLAMP)
            c.drawCircle(x, y, rad, p); p.shader = null
        }
        private fun dot(c: Canvas, x: Float, y: Float, s: Float, col: Int, a: Float) {
            glow(c, x, y, s * 1.8f, col, a * .55f)
            p.color = col; p.alpha = (a * 255).toInt().coerceIn(0, 255); c.drawCircle(x, y, s / 2f, p); p.alpha = 255
        }
        private val spark = Path().apply {   // the 4-point star (24 box)
            moveTo(12f, 0f); cubicTo(12.8f, 8f, 16f, 11.2f, 24f, 12f); cubicTo(16f, 12.8f, 12.8f, 16f, 12f, 24f)
            cubicTo(11.2f, 16f, 8f, 12.8f, 0f, 12f); cubicTo(8f, 11.2f, 11.2f, 8f, 12f, 0f); close()
        }
        private fun cosmic(c: Canvas, sec: Float) {
            // the nebula: three soft clouds turning slowly round the middle (22 s)
            c.withSavedCanvas { c.rotate(sec / 22f * 360f, 59f, 55f)
                for ((x, y, rx, ry, col) in listOf(listOf(39f, 43f, 50f, 30f, Color.argb(128, 160, 90, 255)), listOf(99f, 93f, 60f, 34f, Color.argb(115, 40, 150, 255)), listOf(79f, 37f, 30f, 20f, Color.argb(77, 255, 120, 210))).map { arrayOf(it[0], it[1], it[2], it[3], it[4]) }) {
                    c.withSave { c.translate(x as Float - 40f, y as Float - 40f); c.scale(1f, (ry as Float) / (rx as Float))
                    p.shader = android.graphics.RadialGradient(0f, 0f, rx, intArrayOf(col as Int, Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
                    c.drawCircle(0f, 0f, rx, p); p.shader = null; }
                }
            }
            // stars: each its own pace (opacity .45 → .9 → .6 → 1 → .55)
            val ts = floatArrayOf(0f, .2f, .35f, .55f, .75f, 1f); val vs = floatArrayOf(.45f, .9f, .6f, 1f, .55f, .45f)
            for (i in stars.indices) { val s = stars[i]; dot(c, s[0], s[1], s[2], starCol[i], key(ph(sec, s[3], s[4]), ts, vs)) }
            // three soft flares with thin rays
            for (f in listOf(floatArrayOf(14f, 16f, 12f, 0f, 4.2f), floatArrayOf(102f, 82f, 14f, 1.6f, 5f), floatArrayOf(100f, 18f, 9f, 2.8f, 4.6f))) {
                val k = ease(ph(sec, f[4], f[3]).let { if (it < .5f) it * 2 else (1 - it) * 2 })
                val a = .35f + .5f * k; val sc = .7f + .3f * k; val half = f[2] / 2f * sc
                ln.strokeWidth = .7f; ln.color = Color.argb((a * 200).toInt(), 230, 238, 255)
                c.drawLine(f[0] - half, f[1], f[0] + half, f[1], ln); c.drawLine(f[0], f[1] - half, f[0], f[1] + half, ln)
                dot(c, f[0], f[1], 2.2f, Color.WHITE, a)
            }
            // five small stars that glint (owner: these clearly twinkle, in a loop)
            val gts = floatArrayOf(0f, .45f, .6f, 1f); val ga = floatArrayOf(0f, 1f, .8f, 0f); val gs = floatArrayOf(.4f, 1.15f, .85f, .4f); val gr = floatArrayOf(0f, 20f, 30f, 0f)
            for (g in listOf(floatArrayOf(10f, 40f, 10f, 0f, 2.3f), floatArrayOf(106f, 48f, 9f, .8f, 2.6f), floatArrayOf(26f, 88f, 9f, 1.5f, 2.4f), floatArrayOf(92f, 94f, 10f, .4f, 2.8f), floatArrayOf(60f, 6f, 8f, 1.9f, 2.4f))) {
                val q = ph(sec, g[4], g[3]); val a = key(q, gts, ga); if (a <= .01f) continue
                val sc = key(q, gts, gs) * g[2] / 24f
                glow(c, g[0], g[1], g[2] * .9f, c("#C8DCFF"), a * .7f)
                c.withSave { c.translate(g[0], g[1]); c.rotate(key(q, gts, gr)); c.scale(sc, sc); c.translate(-12f, -12f)
                p.color = Color.WHITE; p.alpha = (a * 255).toInt(); c.drawPath(spark, p); p.alpha = 255; }
            }
        }
        private fun meteor(c: Canvas, sec: Float) {
            val ts = floatArrayOf(0f, .45f, .6f, 1f); val vs = floatArrayOf(.1f, 1f, .9f, .1f)
            for (s in stars) dot(c, s[0], s[1], s[2] * (.6f + .5f * key(ph(sec, s[3], s[4]), ts, vs)), Color.WHITE, key(ph(sec, s[3], s[4]), ts, vs))
            // shooting stars: across (−170, +120) in the first 22 % of their round, fading in and out
            val dx = -170f; val dy = 120f; val len = Math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
            for (mt in meteors) {
                val q = ph(sec, mt[2], mt[3]); if (q > .22f) continue
                val k = q / .22f
                val a = if (k < .18f) k / .18f else 1f - (k - .18f) / .82f
                val hx = mt[0] + dx * k; val hy = mt[1] + dy * k
                val tx = hx - dx / len * mt[4]; val ty = hy - dy / len * mt[4]
                ln.strokeWidth = 1.6f
                ln.shader = LinearGradient(hx, hy, tx, ty, intArrayOf(Color.argb((a * 255).toInt(), 255, 255, 255), Color.argb((a * 150).toInt(), 150, 200, 255), Color.TRANSPARENT), floatArrayOf(0f, .4f, 1f), Shader.TileMode.CLAMP)
                c.drawLine(hx, hy, tx, ty, ln); ln.shader = null
                dot(c, hx, hy, 2f, Color.WHITE, a)
            }
        }
        private fun blob(c: Canvas, x: Float, y: Float, rad: Float, col: Int) {
            p.color = Color.WHITE   // full strength: the glass's see-through white (alpha 46) was left in the paint and made the colours 18 % strong
            p.shader = android.graphics.RadialGradient(x, y, rad, intArrayOf(col, Color.argb(190, Color.red(col), Color.green(col), Color.blue(col)), Color.argb(0, Color.red(col), Color.green(col), Color.blue(col))), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(x, y, rad, p); p.shader = null
        }
        private fun path3(sec: Float, period: Float, pts: FloatArray): FloatArray {   // 0 → p1 → p2 → 0 with easing
            val q = ph(sec, period, 0f) * 3f; val i = q.toInt().coerceAtMost(2); val k = ease(q - i)
            val xs = floatArrayOf(0f, pts[0], pts[2], 0f); val ys = floatArrayOf(0f, pts[1], pts[3], 0f)
            return floatArrayOf(xs[i] + (xs[i + 1] - xs[i]) * k, ys[i] + (ys[i + 1] - ys[i]) * k)
        }
        private val TAU = (2 * Math.PI).toFloat()
        private fun sn(x: Float) = sin(x.toDouble()).toFloat()
        private fun cs(x: Float) = cos(x.toDouble()).toFloat()
        /**
         * Owner, 4 Dec 2026: the two glass tops must not move alike, and slow and smooth, nice to watch.
         * Pastel Dream: three soft colours circling slowly round the photo like a lava lamp, each breathing in and out.
         * Royal Glass: the colours glide in slow figure-of-eights, and a soft light passes over the glass tiles one after another.
         */
        private fun glass(c: Canvas, sec: Float, tiles: Boolean) {
            if (!tiles) {
                val a = TAU * sec / 12f; blob(c, 59f + 36f * cs(a), 52f + 26f * sn(a), 50f * (1f + .08f * sn(TAU * sec / 6f)), c("#FF4D9D"))
                val b = -TAU * sec / 15f + 2.1f; blob(c, 59f + 32f * cs(b), 52f + 26f * sn(b), 54f * (1f + .08f * sn(TAU * sec / 7.5f + 1f)), c("#4F6BFF"))
                val d = TAU * sec / 20f + 4.2f; blob(c, 59f + 40f * cs(d), 52f + 22f * sn(d), 40f * (1f + .1f * sn(TAU * sec / 5f + 2f)), c("#14D9B5"))
                p.color = Color.argb(46, 255, 255, 255); ln.color = Color.argb(200, 255, 255, 255); ln.strokeWidth = 1f
                r.set(6f, 6f, 112f, 98f); c.drawRoundRect(r, 12f, 12f, p); c.drawRoundRect(r, 12f, 12f, ln)
                return
            }
            val a = TAU * sec / 12f; blob(c, 59f + 44f * sn(a), 52f + 30f * sn(2f * a), 50f, c("#7C3AED"))
            val b = TAU * sec / 15f + 1.7f; blob(c, 59f - 42f * sn(b), 52f + 28f * sn(2f * b + 1f), 52f, c("#F5B700"))
            val d = TAU * sec / 20f + 3.4f; blob(c, 59f + 36f * sn(2f * d), 52f - 30f * sn(d), 40f, c("#D946EF"))
            ln.color = Color.argb(200, 255, 255, 255); ln.strokeWidth = 1f
            for (tl in listOf(floatArrayOf(6f, 6f, 34f, 28f), floatArrayOf(44f, 6f, 30f, 20f), floatArrayOf(78f, 6f, 34f, 34f), floatArrayOf(6f, 38f, 26f, 40f), floatArrayOf(86f, 44f, 26f, 32f), floatArrayOf(6f, 82f, 40f, 16f), floatArrayOf(52f, 84f, 60f, 14f))) {
                // a soft light travelling across the tiles, corner to corner (one pass in 6 s)
                val w = cs(TAU * sec / 6f - (tl[0] + tl[2] / 2f + tl[1] + tl[3] / 2f) / 38f).coerceAtLeast(0f)
                val glow = w * w * w * w
                p.color = Color.argb((40 + 70 * glow).toInt(), 255, 255, 255)
                r.set(tl[0], tl[1], tl[0] + tl[2], tl[1] + tl[3]); c.drawRoundRect(r, 8f, 8f, p); c.drawRoundRect(r, 8f, 8f, ln)
            }
        }
        // owner, 4 Dec 2026: more gold veins, 20 % quicker
        private val veins: List<Path> = listOf(
            Path().apply { moveTo(-5f, 20f); cubicTo(20f, 30f, 40f, 5f, 60f, 25f); cubicTo(80f, 45f, 100f, 40f, 125f, 20f) },
            Path().apply { moveTo(-5f, 70f); cubicTo(25f, 60f, 35f, 90f, 65f, 70f); cubicTo(95f, 50f, 100f, 60f, 125f, 85f) },
            Path().apply { moveTo(20f, -5f); cubicTo(30f, 30f, 10f, 50f, 35f, 110f) },
            Path().apply { moveTo(95f, -5f); cubicTo(80f, 30f, 105f, 60f, 90f, 110f) },
            Path().apply { moveTo(-5f, 45f); cubicTo(15f, 40f, 30f, 55f, 50f, 48f); cubicTo(70f, 41f, 85f, 30f, 125f, 42f) },
            Path().apply { moveTo(-5f, 95f); cubicTo(30f, 85f, 60f, 100f, 125f, 92f) },
            Path().apply { moveTo(58f, -5f); cubicTo(50f, 10f, 70f, 18f, 62f, 30f) },
            Path().apply { moveTo(-5f, 5f); cubicTo(10f, 12f, 18f, 4f, 30f, 10f) },
            Path().apply { moveTo(125f, 60f); cubicTo(110f, 66f, 108f, 80f, 96f, 104f) },
            Path().apply { moveTo(70f, 110f); cubicTo(66f, 96f, 80f, 88f, 75f, 70f) })
        private val veinW = floatArrayOf(.8f, 1.1f, .5f, .8f, .6f, .7f, .5f, .45f, .55f, .5f)
        private val veinT = floatArrayOf(3.6f, 4.4f, 3.2f, 4.8f, 3.9f, 4.2f, 3f, 3.4f, 3.7f, 3.1f).map { it / 1.2f }.toFloatArray()
        private val veinD = floatArrayOf(0f, 1.2f, 2.1f, .6f, 1.7f, 2.6f, .9f, 3f, 1.4f, 2.3f)
        private val seg = Path()
        private fun marble(c: Canvas, sec: Float) {
            glow(c, 35f, 31f, 45f, Color.WHITE, .08f); glow(c, 94f, 73f, 45f, Color.WHITE, .06f)
            for (i in veins.indices) {
                val pm = android.graphics.PathMeasure(veins[i], false); val L = pm.length
                ln.shader = null; ln.strokeWidth = veinW[i]; ln.color = Color.argb(64, 226, 192, 100); c.drawPath(veins[i], ln)
                // draws in, then back out (alternate), for ever
                val q = ph(sec, veinT[i] * 2f, veinD[i]); val k = ease(if (q < .5f) q * 2 else (1 - q) * 2)
                seg.reset(); pm.getSegment(0f, L * k, seg, true)
                ln.strokeWidth = veinW[i] + 2.2f; ln.color = Color.argb(60, 226, 192, 100); c.drawPath(seg, ln)
                ln.strokeWidth = veinW[i]; ln.color = c("#F1D27A"); c.drawPath(seg, ln)
            }
            // the thin gold frame over it (6 in, open at the bottom)
            ln.strokeWidth = 1f; ln.color = Color.argb(128, 212, 175, 55)
            r.set(6.5f, 6.5f, 108.5f, 140f); c.drawRoundRect(r, 11.5f, 11.5f, ln)
        }
    }

    fun faceFor(girl: Boolean, id: String) = TrueFindArt.face(girl, id)

    @Suppress("unused") private fun keep(v: Float) = max(v, 0f)
}
