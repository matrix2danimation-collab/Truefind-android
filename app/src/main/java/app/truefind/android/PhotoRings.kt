package app.truefind.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import app.truefind.android.login.CssBox
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sin

/**
 * Premium Profile Templates (owner, 8 Dec 2026): the rings round a member's photo on Home's cards — "ब्रोंज तो फ्री में,
 * सिल्वर 5 की, गोल्ड 15 की, क्रिस्टल 49 कॉइन की". Their shop ids are the server's card_style ("pr_…"); a card with no
 * ring bought shows Bronze (free, everybody has it). Gold · Silver · Bronze are TK.TierRing's metal rings; Crystal
 * Glow is his own design ("Crystal Glow" image, 7–8 Dec): a ring of faceted crystal pieces in purple, blue and cyan,
 * a soft purple glow round it, pieces that flash white now and then and small stars that twinkle — only inside the
 * thin ring, nothing on the photo, the ring itself never turns.
 */
object PRing {
    const val GOLD = 0
    const val SILVER = 1
    const val BRONZE = 2
    const val CRYSTAL = 3

    /** the ring of a card_style / shop id; anything else (no ring bought) is Bronze */
    fun tierOf(id: String?): Int = when (id) {
        "pr_gold" -> GOLD
        "pr_silver" -> SILVER
        "pr_crystal" -> CRYSTAL
        else -> BRONZE
    }
    fun isRing(id: String?): Boolean = id != null && id.startsWith("pr_")
    /** a shop item drawn as a ring (its art "ring:pr_…") */
    fun isRingItem(art: String?): Boolean = art != null && art.startsWith("ring:")
    fun idOfArt(art: String): String = art.removePrefix("ring:")

    /** the Crystal ring's photo: 3/4 of the ring's box (the thicker crystal sits round it) */
    const val CRYSTAL_PHOTO = .75f
    /** the Crystal view is this much bigger than the ring's box: room for the glow round it */
    const val CRYSTAL_VIEW = 1.3f

    /**
     * The game-shop tile's soft colours (top → bottom) and its edge, by ring — like an item's rarity colour in a game:
     * warm for Bronze, cool for Silver, golden for Gold, lavender → ice blue for Crystal Glow.
     */
    class Look(val top: Int, val bottom: Int, val edge: Int, val ink: Int)
    fun look(tier: Int): Look = when (tier) {
        GOLD -> Look(c("#FFF9E3"), c("#FCE3A0"), c("#F2D58A"), c("#8A5A00"))
        SILVER -> Look(c("#F7F9FC"), c("#DEE3EC"), c("#D3D9E4"), c("#4B5563"))
        CRYSTAL -> Look(c("#F1EAFF"), c("#D5EEFF"), c("#CDB8FF"), c("#5B21B6"))
        else -> Look(c("#FFF3E8"), c("#F5D6BD"), c("#EBCBB2"), c("#8A4A1F"))
    }
    private fun c(h: String) = Color.parseColor(h)

    /**
     * A photo with its ring, [sizePx] wide (the ring's box): the tiles and the Buy sheet show the member's own Home face
     * ([face], an asset path) in it, so he sees how it looks on him.
     */
    fun preview(ctx: Context, tier: Int, face: String, sizePx: Int): View {
        val box = FrameLayout(ctx).apply { clipChildren = false; clipToPadding = false; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        val m = Zm(sizePx / Ui.dp(76f))
        val pic: View = if (face.isEmpty()) View(ctx).apply { background = CssBox(c("#E9E3FB"), 999f) }
            else CoverPic(ctx, "", 0f, round = true).apply { bitmap = Tf.pic(ctx, face) }
        if (tier == CRYSTAL) {
            box.background = CssBox(Color.WHITE, sizePx / 2f)
            val ph = Math.round(sizePx * CRYSTAL_PHOTO)
            box.addView(pic, FrameLayout.LayoutParams(ph, ph, Gravity.CENTER))
            val v = Math.round(sizePx * CRYSTAL_VIEW)
            box.addView(CrystalRingView(ctx), FrameLayout.LayoutParams(v, v, Gravity.CENTER))
        } else {
            box.background = TK.TierRing(m, tier)
            box.addView(pic, FrameLayout.LayoutParams(m.pi(76f - 10f), m.pi(76f - 10f), Gravity.CENTER))
        }
        return box
    }

    /** the tile's stage: the ring's soft colours, round 12 */
    fun stage(tier: Int, radiusPx: Float): GradientDrawable {
        val l = look(tier)
        return GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(l.top, l.bottom)).apply { cornerRadius = radiusPx }
    }
}

/**
 * Crystal Glow (owner, 8 Dec 2026), drawn from his design in 200 × 200 units round the middle (100, 100): 32 crystal
 * pieces between radius 77 and 98, each cut in four (lighter towards the photo, darker outside), coloured round the ring
 * purple → blue → cyan → pink → purple; a white shine at the top-left; a thin white outer edge and a white inner edge;
 * a soft purple glow outside that breathes (2.8 s); a third of the pieces flash white in turn (each its own 2–5 s); nine
 * four-pointed stars twinkle (1.5–3 s). The view is [PRing.CRYSTAL_VIEW] × the ring's box (the glow goes round it).
 * The pieces are drawn once into a picture (per size); a frame only lays that down and adds the flashes and stars.
 * "Remove animations" on (and the test pictures): one still frame with the stars lit.
 */
class CrystalRingView(ctx: Context) : LoopView(ctx, 60_000L) {
    override val minFrameMs: Long get() = if (Lite.on) 50L else 33L
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val flashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var flashPaths: List<Path> = emptyList()
    private var sizeFor = -1
    private var base: Bitmap? = null
    private var unit = 1f       // px per design unit
    private var cx = 0f
    private var cy = 0f
    private val star = Path()
    private val t0 = android.os.SystemClock.uptimeMillis()

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        prepare(min(w, h))
    }

    private fun prepare(s: Int) {
        if (s <= 0 || s == sizeFor) return
        sizeFor = s
        cx = width / 2f; cy = height / 2f
        unit = s / (200f * PRing.CRYSTAL_VIEW)
        base = CrystalArt.picture(s)
        flashPaths = CrystalArt.flashes.map { tri -> CrystalArt.path(tri.pts, cx, cy, unit) }
        // the glow: from just inside the ring's outer edge (98) out to 128, purple fading away
        val r = 128f * unit
        glowPaint.shader = RadialGradient(cx, cy, r,
            intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb(140, 168, 85, 247), Color.argb(70, 168, 85, 247), Color.TRANSPARENT),
            floatArrayOf(0f, 92f / 128f, 100f / 128f, 110f / 128f, 1f), Shader.TileMode.CLAMP)
    }

    override fun onDraw(c: Canvas) {
        prepare(min(width, height))
        val bmp = base ?: return
        val still = Lite.reducedMotion
        val ms = android.os.SystemClock.uptimeMillis() - t0
        // the glow, breathing .45 ↔ 1 (2.8 s)
        val g = if (still) 1f else .45f + .55f * easeInOut(wave(ms, 2800L, 0L))
        glowPaint.alpha = (255 * g).toInt()
        c.drawCircle(cx, cy, 128f * unit, glowPaint)
        // the crystal pieces (drawn once) and the shine
        c.drawBitmap(bmp, cx - bmp.width / 2f, cy - bmp.height / 2f, paint)
        // the pieces that flash: dark until 62 % of their time, brightest (.9) at 78 %, gone again at 100 %
        if (!still) {
            CrystalArt.flashes.forEachIndexed { i, f ->
                val p = (((ms + f.phaseMs) % f.durMs).toFloat() / f.durMs)
                val a = when {
                    p < .62f -> 0f
                    p < .78f -> .9f * smooth((p - .62f) / .16f)
                    else -> .9f * (1f - smooth((p - .78f) / .22f))
                }
                if (a > .01f) { flashPaint.alpha = (255 * a).toInt(); c.drawPath(flashPaths[i], flashPaint) }
            }
        }
        // the edges: outer white (2, .95) and inner white (3.2)
        rimPaint.color = Color.argb(242, 255, 255, 255); rimPaint.strokeWidth = 2f * unit
        c.drawCircle(cx, cy, 98f * unit, rimPaint)
        rimPaint.color = Color.WHITE; rimPaint.strokeWidth = 3.2f * unit
        c.drawCircle(cx, cy, 77f * unit, rimPaint)
        // the stars: grow from nothing, lit by 45 %, a little smaller at 60 %, gone at 100 % (turning up to 25°)
        CrystalArt.stars.forEach { st ->
            val (op, sc, rot) = if (still) Triple(1f, .9f, 22f) else starAt(((ms + st.phaseMs) % st.durMs).toFloat() / st.durMs)
            if (op <= .01f) return@forEach
            val x = cx + (st.x - 100f) * unit; val y = cy + (st.y - 100f) * unit
            c.save()
            c.translate(x, y); c.rotate(rot); c.scale(sc * st.size * unit, sc * st.size * unit)
            // a soft halo (the design's 2 px glow), then the star
            paint.color = st.color; paint.alpha = (90 * op).toInt()
            c.save(); c.scale(1.7f, 1.7f); c.drawPath(starPath(), paint); c.restore()
            paint.alpha = (255 * op).toInt()
            c.drawPath(starPath(), paint)
            c.restore()
        }
        paint.alpha = 255
    }

    /** a four-pointed star of size 1 (the design's "M0,-s Q0,0 s,0 Q0,0 0,s Q0,0 -s,0 Q0,0 0,-s") */
    private fun starPath(): Path {
        if (star.isEmpty) {
            star.moveTo(0f, -1f)
            star.quadTo(0f, 0f, 1f, 0f); star.quadTo(0f, 0f, 0f, 1f)
            star.quadTo(0f, 0f, -1f, 0f); star.quadTo(0f, 0f, 0f, -1f)
            star.close()
        }
        return star
    }

    private fun starAt(p: Float): Triple<Float, Float, Float> = when {
        p < .45f -> { val e = easeInOut(p / .45f); Triple(e, .15f + .85f * e, 20f * e) }
        p < .60f -> { val e = easeInOut((p - .45f) / .15f); Triple(1f, 1f - .1f * e, 20f + 5f * e) }
        else -> { val e = easeInOut((p - .60f) / .40f); Triple(1f - e, .9f - .75f * e, 25f - 25f * e) }
    }
    private fun wave(ms: Long, dur: Long, phase: Long): Float {
        val p = ((ms + phase) % dur).toFloat() / dur
        return if (p < .5f) p * 2f else (1f - p) * 2f
    }
    private fun smooth(x: Float): Float { val t = x.coerceIn(0f, 1f); return t * t * (3f - 2f * t) }
    private fun easeInOut(x: Float): Float = smooth(x)
}

/**
 * The Crystal Glow design itself, worked out once (the same for every card): the pieces with their colours, which of
 * them flash, and the stars. The same steps as his preview (seeded random numbers, seed 11), so the ring in the app is
 * the ring he chose.
 */
object CrystalArt {
    class Tri(val pts: FloatArray, val color: Int)
    class Flash(val pts: FloatArray, val durMs: Long, val phaseMs: Long)
    class Star(val x: Float, val y: Float, val size: Float, val color: Int, val durMs: Long, val phaseMs: Long)

    private const val R = 98f
    private const val RI = 77f
    private const val N = 32
    private val STOPS = intArrayOf(0xFFA78BFA.toInt(), 0xFF60A5FA.toInt(), 0xFF67E8F9.toInt(), 0xFF22D3EE.toInt(),
        0xFF818CF8.toInt(), 0xFFC026D3.toInt(), 0xFFA855F7.toInt(), 0xFF7DD3FC.toInt())
    /** flash and twinkle times that go into a minute evenly (no jump when the minute comes round) */
    private val FLASH_MS = longArrayOf(2000, 2400, 3000, 4000, 5000)
    private val STAR_MS = longArrayOf(1500, 2000, 2400, 3000)

    val tris: List<Tri>
    val flashes: List<Flash>
    val stars: List<Star>

    init {
        var seed = 11L
        fun rd(): Double { seed = (seed * 16807L) % 2147483647L; return (seed - 1).toDouble() / 2147483646.0 }
        fun pt(a: Double, r: Double) = floatArrayOf((100 + r * sin(a)).toFloat(), (100 - r * cos(a)).toFloat())
        val tau = 2 * PI
        val t = ArrayList<Tri>(N * 4); val f = ArrayList<Flash>(); val s = ArrayList<Star>()
        for (i in 0 until N) {
            val a0 = i.toDouble() / N * tau; val a1 = (i + 1).toDouble() / N * tau; val am = (a0 + a1) / 2
            val rm = (R + RI) / 2.0 + (rd() - .5) * 3.5
            val o0 = pt(a0, R.toDouble()); val o1 = pt(a1, R.toDouble()); val i0 = pt(a0, RI.toDouble()); val i1 = pt(a1, RI.toDouble())
            val mid = pt(am + (rd() - .5) * .03, rm)
            val base = colorAt(am * 180 / PI)
            val four = listOf(Triple(o0, o1, .78), Triple(i0, i1, 1.32), Triple(o0, i0, 1.0), Triple(o1, i1, 1.14))
            for ((p, q, k0) in four) {
                val k = k0 * (.9 + rd() * .24)
                val pts = floatArrayOf(p[0], p[1], q[0], q[1], mid[0], mid[1])
                t.add(Tri(pts, shade(base, k)))
                if (rd() < .3) {
                    val du = 2.2 + rd() * 2.6; val delay = rd() * 5
                    f.add(Flash(pts, nearest(FLASH_MS, du * 1000), (delay * 1000).toLong()))
                }
            }
        }
        val spCols = intArrayOf(Color.WHITE, 0xFFE0F2FE.toInt())
        for (j in 0 until 9) {
            val a = rd() * tau; val rr = RI - 1 + rd() * (R - RI + 6)
            val p = pt(a, rr)
            val size = if (j % 4 == 0) 9.0 else 4.5 + rd() * 3.5
            val dur = 1.6 + rd() * 1.6; val delay = rd() * 3
            s.add(Star(p[0], p[1], size.toFloat(), spCols[j % 2], nearest(STAR_MS, dur * 1000), (delay * 1000).toLong()))
        }
        tris = t; flashes = f; stars = s
    }

    private fun nearest(set: LongArray, ms: Double): Long = set.minByOrNull { kotlin.math.abs(it - ms) } ?: set[0]

    private fun colorAt(deg: Double): IntArray {
        val n = STOPS.size; val g = 360.0 / n
        val i = (floor(deg / g).toInt()) % n
        val t = ((deg - i * g) / g).toFloat()
        val a = STOPS[i]; val b = STOPS[(i + 1) % n]
        return intArrayOf(
            (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt())
    }
    /** lighter above 1 (towards white, at most 85 %), darker below 1 */
    private fun shade(c: IntArray, k: Double): Int {
        fun ch(v: Int): Int = (if (k >= 1) v + (255 - v) * min(.85, k - 1) else v * k).toInt().coerceIn(0, 255)
        return Color.rgb(ch(c[0]), ch(c[1]), ch(c[2]))
    }

    /** a piece as a path, at [unit] px per design unit round ([cx], [cy]) */
    fun path(pts: FloatArray, cx: Float, cy: Float, unit: Float): Path = Path().apply {
        moveTo(cx + (pts[0] - 100f) * unit, cy + (pts[1] - 100f) * unit)
        lineTo(cx + (pts[2] - 100f) * unit, cy + (pts[3] - 100f) * unit)
        lineTo(cx + (pts[4] - 100f) * unit, cy + (pts[5] - 100f) * unit)
        close()
    }

    /** the still part (the pieces and the shine) for a view [s] px wide, made once per size and kept */
    private val kept = HashMap<Int, Bitmap>()
    fun picture(s: Int): Bitmap {
      synchronized(kept) {
        kept[s]?.let { return it }
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val unit = s / (200f * PRing.CRYSTAL_VIEW)
        val cx = s / 2f; val cy = s / 2f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for (tri in tris) {
            val path = path(tri.pts, cx, cy, unit)
            // filled, and stroked .5 in its own colour so no hairline shows between two pieces
            p.style = Paint.Style.FILL; p.color = tri.color; c.drawPath(path, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = .5f * unit; p.strokeJoin = Paint.Join.ROUND; c.drawPath(path, p)
        }
        // the shine over the pieces: white .55 at the top-left, nothing in the middle, .3 at the bottom-right
        val mid = (R + RI) / 2f
        p.style = Paint.Style.STROKE; p.strokeWidth = (R - RI) * unit
        p.shader = LinearGradient(cx - mid * unit, cy - mid * unit, cx + mid * unit, cy + mid * unit,
            intArrayOf(Color.argb(140, 255, 255, 255), Color.argb(0, 255, 255, 255), Color.argb(0, 255, 255, 255), Color.argb(77, 255, 255, 255)),
            floatArrayOf(0f, .4f, .75f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, mid * unit, p)
        p.shader = null
        if (kept.size > 6) kept.clear()
        kept[s] = bmp
        return bmp
      }
    }
}
