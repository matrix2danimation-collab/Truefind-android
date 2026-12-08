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
class CrystalRingView(ctx: Context, @Suppress("unused") private val flow: Boolean = true) : LoopView(ctx, LOOP_MS) {
    // 8 Dec 2026, afternoon (owner: "बिल्कुल स्लो मूवमेंट … स्मोक जैसी डिसअपियर होने वाली … लूप में"): the fire moves,
    // very slowly, on every page — the flames sway a little to and fro, and soft smoke wisps rise off the flame tips,
    // grow a little and melt away, one after another, round and round. ~30 frames a second is plenty for this slow a move.
    override val minFrameMs: Long get() = 33L
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val sway = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val wisp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val pic: Bitmap? = firePic(ctx)
    private val smoke: Bitmap? = pic?.let { smokeOf(it) }
    private val dst = android.graphics.RectF()

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onDraw(c: Canvas) {
        val bmp = pic ?: return
        val s = min(width, height).toFloat()
        val cx = width / 2f; val cy = height / 2f
        dst.set(cx - s / 2f, cy - s / 2f, cx + s / 2f, cy + s / 2f)
        val turn = (t * 2.0 * Math.PI)
        // 1) his fire ring, as it is
        c.drawBitmap(bmp, null, dst, paint)
        // 2) the flames alive: the same fire, half seen, swaying a couple of degrees to and fro over the whole loop
        sway.alpha = 105
        c.save(); c.rotate((2.4 * Math.sin(turn)).toFloat(), cx, cy); c.drawBitmap(bmp, null, dst, sway); c.restore()
        // 3) the smoke: three soft wisps off the flame tips, each rising (growing ~9 %), drifting round a few degrees and
        //    fading away like smoke; a new one comes up as the last melts
        val sm = smoke ?: return
        for (k in 0 until WISPS) {
            val p = ((t + k.toFloat() / WISPS) % 1f)
            val a = if (p < .3f) p / .3f else 1f - (p - .3f) / .7f          // comes up gently, melts away slowly
            val ease = 1f - (1f - p) * (1f - p)
            wisp.alpha = (205f * a * a.coerceAtLeast(0f)).toInt().coerceIn(0, 255)
            val sc = 1f + .09f * ease
            c.save()
            c.rotate(k * (360f / WISPS) + 9f * ease, cx, cy)
            c.scale(sc, sc, cx, cy)
            c.drawBitmap(sm, null, dst, wisp)
            c.restore()
        }
    }

    private companion object {
        const val LOOP_MS = 9000L   // one wisp's whole life: very slow
        const val WISPS = 3
        @Volatile private var picCache: Bitmap? = null
        @Volatile private var smokeCache: Bitmap? = null
        fun firePic(ctx: Context): Bitmap? = picCache ?: Tf.pic(ctx, "home/rings/crystal_fire.png")?.also { picCache = it }
        /**
         * The smoke picture, made once from his fire: only the flame tips (out past the ring's band), a little paler, and
         * soft — drawn small and stretched back up, so it reads as smoke, not as a second fire.
         */
        fun smokeOf(src: Bitmap): Bitmap? = smokeCache ?: runCatching {
            val n = 128
            val small = Bitmap.createScaledBitmap(src, n, n, true)
            val px = IntArray(n * n); small.getPixels(px, 0, n, 0, 0, n, n)
            val half = n / 2f
            for (y in 0 until n) for (x in 0 until n) {
                val i = y * n + x
                val r = Math.hypot((x + .5 - half), (y + .5 - half)).toFloat() / half
                val keep = ((r - .74f) / .14f).coerceIn(0f, 1f)          // flame tips only, never the band or the photo
                val col = px[i]
                val al = (Color.alpha(col) * keep * .9f).toInt()
                fun pale(v: Int, to: Int) = (v + (to - v) * .45f).toInt()
                px[i] = Color.argb(al, pale(Color.red(col), 215), pale(Color.green(col), 236), pale(Color.blue(col), 255))
            }
            Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888)
        }.getOrNull()?.also { smokeCache = it }
    }
}
