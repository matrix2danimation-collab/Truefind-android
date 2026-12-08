package app.truefind.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import app.truefind.android.login.CssBox
import kotlin.math.min

/**
 * Premium Profile Templates (owner, 8 Dec 2026): the rings round a member's photo on Home's cards — "ब्रोंज तो फ्री में,
 * सिल्वर 5 की, गोल्ड 15 की, क्रिस्टल 49 कॉइन की". Their shop ids are the server's card_style ("pr_…"); a card with no
 * ring bought shows Bronze (free, everybody has it). Gold · Silver · Bronze are TK.TierRing's metal rings; Crystal
 * Glow is his own "Crystal Glow" picture (8 Dec), still — no animation.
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

    /** the Crystal ring's photo: 3/4 of the ring's box (his picture's crystal sits round it) */
    const val CRYSTAL_PHOTO = .75f
    /** the Crystal view is this much bigger than the ring's box: room for the glow round it */
    const val CRYSTAL_VIEW = 1.3f
    /** the fire ring's view where its smoke can rise (8 Dec 2026): bigger than the ring itself, the ring drawn at
     *  [CRYSTAL_VIEW] of the box inside it, the rest is room for the smoke going up and fading */
    const val CRYSTAL_ROOM = 1.75f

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
            val ph = Math.round(sizePx * CRYSTAL_PHOTO)
            box.addView(pic, FrameLayout.LayoutParams(ph, ph, Gravity.CENTER))
            val v = Math.round(sizePx * CRYSTAL_ROOM)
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
 * Crystal Glow (owner, 8 Dec 2026, morning: "लाइव एनिमेशन नहीं चाहिए … एग्जैक्टली हर एक कलर, हर एक शाइनिंग इसी तरह"):
 * his own "Crystal Glow" picture itself, cut out round the photo — every colour, every shine and the soft purple glow
 * exactly as in his image (assets home/rings/crystal_glow.png); the picture itself never changes (no flashing pieces,
 * no twinkling stars, no breathing glow). The picture is [PRing.CRYSTAL_VIEW] × the ring's box; its empty middle is
 * the photo's place ([PRing.CRYSTAL_PHOTO] of the box), the glow goes round it.
 *
 * Later that morning (owner: "इसमें फ्लो होना चाहिए पेरीफेरी पे राउंडेड में एनिमेशन का, लाइटनिंग का"): a streak of
 * light flows round and round inside the crystal band — a bright white-blue head with a fading tail, two of them
 * opposite each other, one turn in [TURN_MS]. Only on the band: never on the photo, never outside the ring.
 *
 * 8 Dec 2026, afternoon (owner sent a blue fire ring picture: "क्रिस्टल वाली टेम्पलेट में ये लुक जोड़", picked "B"):
 * the crystal goes — the ring is now his blue fire ring (assets home/rings/crystal_fire.png: his picture with the
 * checkered back taken out and its glowing middle cleared for the photo), flames reaching out to the view's edge.
 * It stands still everywhere (the crystal band's light flow above is off: it was drawn for the crystal band).
 */
class CrystalRingView(ctx: Context, private val flow: Boolean = true) : LoopView(ctx, LOOP_MS) {
    // 8 Dec 2026, afternoon (owner: "ये सर्कल में क्यों घूम रही है? … धुआं सा निकलता है, आराम आराम से ख़त्म हो जाता है अपने
    // आप, वैसे धुआं सा निकलता रहे"): nothing turns. His fire ring stands still and soft blue smoke keeps coming off the
    // flames: each puff starts in the flames, rises slowly upward (a little outward too), spreads and fades away by
    // itself; a new one comes up all the time, each from a different place, in a loop.
    // On Home's profile cards (flow = false, owner's rule) the ring stands still with no smoke, and fills its view.
    override val minFrameMs: Long get() = if (flow) 33L else Long.MAX_VALUE
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val puffP = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val pic: Bitmap? = Tf.pic(ctx, "home/rings/crystal_fire.png")
    private val dst = android.graphics.RectF()
    private val pd = android.graphics.RectF()

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onDraw(c: Canvas) {
        val bmp = pic ?: return
        val cx = width / 2f; val cy = height / 2f
        // the fire ring: the whole view on the cards; inside the smoke's room elsewhere ([PRing.CRYSTAL_ROOM])
        val fs = min(width, height).toFloat() * (if (flow) PRing.CRYSTAL_VIEW / PRing.CRYSTAL_ROOM else 1f)
        dst.set(cx - fs / 2f, cy - fs / 2f, cx + fs / 2f, cy + fs / 2f)
        c.drawBitmap(bmp, null, dst, paint)
        if (!flow) return
        val puffs = puffs()
        val rr = fs / 2f
        for (k in 0 until PUFFS) {
            val u = t * LIVES + k.toFloat() / PUFFS
            val life = Math.floor(u.toDouble()).toInt()
            val p = u - life                                    // 0..1 through this puff's life
            val seed = k * 31 + life * 7
            val th = hash(seed) * 2.0 * Math.PI                 // where on the ring it comes off
            val r0 = rr * (.72f + .13f * hash(seed + 1))         // in the flames
            val e = 1f - (1f - p) * (1f - p)                    // fast at first, slower and slower
            val out = r0 + .10f * rr * e
            val x = cx + Math.cos(th).toFloat() * out + Math.sin(p * 2.0 * Math.PI + k).toFloat() * .03f * rr
            val y = cy + Math.sin(th).toFloat() * out - .30f * rr * e   // smoke goes up
            val half = rr * (.14f + .22f * e)                   // spreads as it rises
            val a = if (p < .15f) p / .15f else Math.pow((1.0 - (p - .15f) / .85f), 1.4).toFloat()
            puffP.alpha = (255f * .42f * a).toInt().coerceIn(0, 255)
            pd.set(x - half, y - half, x + half, y + half)
            c.drawBitmap(puffs[(k + life) % puffs.size], null, pd, puffP)
        }
    }

    private companion object {
        const val LOOP_MS = 12_000L
        const val LIVES = 3          // each puff lives 4 s
        const val PUFFS = 22
        fun hash(i: Int): Float { val v = Math.sin(i * 12.9898) * 43758.5453; return (v - Math.floor(v)).toFloat() }
        @Volatile private var puffCache: Array<Bitmap>? = null
        /** three soft cloudy puffs (a few blurred blobs each), smoke blue, made once */
        fun puffs(): Array<Bitmap> = puffCache ?: Array(3) { v -> puff(v + 1) }.also { puffCache = it }
        private fun puff(seed: Int): Bitmap {
            val n = 64
            val rnd = java.util.Random(seed * 7919L)
            val acc = FloatArray(n * n)
            repeat(7) {
                val bx = n / 2f + (rnd.nextFloat() * .36f - .18f) * n
                val by = n / 2f + (rnd.nextFloat() * .36f - .18f) * n
                val br = (.16f + rnd.nextFloat() * .14f) * n
                val w = .5f + rnd.nextFloat() * .5f
                for (y in 0 until n) for (x in 0 until n) {
                    val f = (1f - Math.hypot((x - bx).toDouble(), (y - by).toDouble()).toFloat() / br).coerceAtLeast(0f)
                    acc[y * n + x] += f * f * w
                }
            }
            // soften: three box-blur passes
            val tmp = FloatArray(n * n)
            repeat(3) {
                for (y in 0 until n) for (x in 0 until n) {
                    var sum = 0f; var cnt = 0
                    for (dy in -2..2) for (dx in -2..2) { val xx = x + dx; val yy = y + dy
                        if (xx in 0 until n && yy in 0 until n) { sum += acc[yy * n + xx]; cnt++ } }
                    tmp[y * n + x] = sum / cnt
                }
                System.arraycopy(tmp, 0, acc, 0, acc.size)
            }
            val mx = acc.maxOrNull()?.takeIf { it > 0f } ?: 1f
            val px = IntArray(n * n) { i -> Color.argb((255f * (acc[i] / mx)).toInt().coerceIn(0, 255), 86, 150, 226) }
            return Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888)
        }
    }
}
