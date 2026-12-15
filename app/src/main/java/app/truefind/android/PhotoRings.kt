package app.truefind.android

import androidx.core.graphics.toColorInt

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout

/** Server catalogue ids map to the same illustrated rings on every surface. */
object PRing {
    const val GOLD = 0
    const val SILVER = 1
    const val BRONZE = 2
    const val CRYSTAL = 3

    /** the ring of a card_style / shop id; anything else (no ring bought) is Bronze */
    fun tierOf(id: String?): Int = TrueFindArt.ringIds.indexOf(id).takeIf { it >= 0 } ?: BRONZE
    fun isRing(id: String?): Boolean = id in TrueFindArt.ringIds
    /** a shop item drawn as a ring (its art "ring:pr_…") */
    fun isRingItem(art: String?): Boolean = art != null && art.startsWith("ring:")
    fun idOfArt(art: String): String = art.removePrefix("ring:")

    // 210 px circular opening in a 256 px artboard, including a small antialiased inner edge.
    const val PHOTO = .814f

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
        val ph = Math.round(sizePx * PHOTO)
        if (!ringOnly) {
            val pic = if (face.startsWith("photo:")) PImg(ctx, round = true).apply { set(listOf(face.removePrefix("photo:"))) }
                else CoverPic(ctx, "", 0f, round = true).apply { bitmap = Tf.pic(ctx, face) }
            box.addView(pic, FrameLayout.LayoutParams(ph, ph, Gravity.CENTER))
        }
        box.addView(ProfileRingView(ctx, tier), FrameLayout.LayoutParams(sizePx, sizePx, Gravity.CENTER))
        return box
    }

    /** the tile's stage: the ring's soft colours, round 12 */
    fun stage(tier: Int, radiusPx: Float): GradientDrawable {
        val l = look(tier)
        return GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(l.top, l.bottom)).apply { cornerRadius = radiusPx }
    }
}

/** Static transparent artwork needs no frame timer. The photo stays a separate view. */
@android.annotation.SuppressLint("AppCompatCustomView", "ViewConstructor")
class ProfileRingView(ctx: Context, tier: Int) : android.widget.ImageView(ctx) {
    init {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        setImageBitmap(Tf.pic(ctx, TrueFindArt.ring(tier)))
    }
}
