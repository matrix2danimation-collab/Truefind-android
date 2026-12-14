package app.truefind.android

import androidx.core.graphics.toColorInt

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
    private fun c(h: String) = h.toColorInt()

    /**
     * A photo with its ring, [sizePx] wide (the ring's box): the tiles and the Buy sheet show the member's own Home face
     * ([face], an asset path) in it, so he sees how it looks on him.
     */
    fun preview(ctx: Context, tier: Int, face: String, sizePx: Int, ringOnly: Boolean = false): View {
        val box = FrameLayout(ctx).apply { clipChildren = false; clipToPadding = false; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
        val m = Zm(sizePx / Ui.dp(76f))
        // ringOnly (owner, 12 Dec 2026, the Templates page): the ring by itself — nothing in its middle
        val pic: View = if (ringOnly) View(ctx) else if (face.isEmpty()) View(ctx).apply { background = CssBox(c("#E9E3FB"), 999f) }
            else CoverPic(ctx, "", 0f, round = true).apply { bitmap = Tf.pic(ctx, face) }
        if (tier == CRYSTAL) {
            val ph = Math.round(sizePx * CRYSTAL_PHOTO)
            box.addView(pic, FrameLayout.LayoutParams(ph, ph, Gravity.CENTER))
            val v = Math.round(sizePx * CRYSTAL_VIEW)
            box.addView(CrystalRingView(ctx), FrameLayout.LayoutParams(v, v, Gravity.CENTER))
        } else {
            box.background = TK.TierRing(m, tier, hollow = ringOnly)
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
class CrystalRingView @JvmOverloads constructor(ctx: Context, private val flow: Boolean = true) : LoopView(ctx, TURN_MS) {
    // the blue fire ring stands still (owner, 8 Dec 2026, afternoon): no frames are drawn again
    override val minFrameMs: Long get() = Long.MAX_VALUE
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val pic: Bitmap? = Tf.pic(ctx, "home/rings/crystal_fire.png")
    private val flowOn = false   // (the crystal band's light flow — off with the fire ring)
    private val dst = android.graphics.RectF()
    private val light = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.BUTT
    }
    private val head = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rot = android.graphics.Matrix()
    private var wide: android.graphics.SweepGradient? = null
    private var core: android.graphics.SweepGradient? = null
    private var cx = 0f; private var cy = 0f

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        cx = w / 2f; cy = h / 2f
        // each half of the circle: nothing, then the tail growing brighter, the head, and nothing right after it
        val pos = floatArrayOf(0f, .22f, .46f, .495f, .5f, .5f, .72f, .96f, .995f, 1f)
        fun cols(tail: Int, top: Int) = intArrayOf(0, 0, tail, top, 0, 0, 0, tail, top, 0)
        wide = android.graphics.SweepGradient(cx, cy, cols(Color.argb(120, 110, 200, 255), Color.argb(210, 190, 235, 255)), pos)
        core = android.graphics.SweepGradient(cx, cy, cols(Color.argb(170, 200, 240, 255), Color.argb(255, 255, 255, 255)), pos)
    }

    override fun onDraw(c: Canvas) {
        val bmp = pic ?: return
        val s = min(width, height).toFloat()
        dst.set((width - s) / 2f, (height - s) / 2f, (width + s) / 2f, (height + s) / 2f)
        c.drawBitmap(bmp, null, dst, paint)
        if (!flow || !flowOn) return
        // the crystal band of the picture: from 0.593 to 0.724 of the view's half (measured on his image)
        val half = s / 2f
        val rIn = half * .593f; val rOut = half * .724f
        val mid = (rIn + rOut) / 2f; val band = rOut - rIn
        rot.setRotate(t * 360f, cx, cy)
        wide?.setLocalMatrix(rot); core?.setLocalMatrix(rot)
        light.shader = wide; light.strokeWidth = band * .92f; c.drawCircle(cx, cy, mid, light)
        light.shader = core; light.strokeWidth = band * .5f; c.drawCircle(cx, cy, mid, light)
        light.shader = null
        // the two heads: a small bright spot of light where each streak is
        for (k in 0..1) {
            val a = Math.toRadians((t * 360.0 + k * 180.0 - 1.5))
            val hx = cx + mid * Math.cos(a).toFloat(); val hy = cy + mid * Math.sin(a).toFloat()
            head.color = Color.argb(130, 200, 240, 255); c.drawCircle(hx, hy, band * .8f, head)
            head.color = Color.argb(255, 255, 255, 255); c.drawCircle(hx, hy, band * .32f, head)
        }
    }

    private companion object { const val TURN_MS = 2600L }
}
