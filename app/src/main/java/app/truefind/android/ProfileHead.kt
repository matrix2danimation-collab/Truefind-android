package app.truefind.android

import android.content.Context
import android.graphics.Color
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The top of a profile, Instagram style (owner, 4 Dec 2026, from his pink reference picture): the big round photo
 * on the left in the member's ring (the Premium Profile Template they use, 8 Dec 2026); on the right the name, Online, the place in a small white pill and Followers ·
 * Following. The same top on his own Profile (with the camera badge) and on another member's profile.
 */
object ProfileHead {
    val INK = Ui.c("#0D1A3A")
    val SUB = Ui.c("#525D77")
    val PINK_A = Ui.c("#FB4F74")
    val PINK_B = Ui.c("#E0156F")
    private const val PIN = "<path d=\"M20 10c0 4.993-5.539 10.193-7.399 11.799a1 1 0 0 1-1.202 0C9.539 20.193 4 14.993 4 10a8 8 0 0 1 16 0\"/><circle cx=\"12\" cy=\"10\" r=\"3\"/>"

    class Parts(val view: LinearLayout, val photoBox: FrameLayout, val face: PImg,
                /** puts the member's ring (card_style "pr_…"; anything else = the free Bronze) round the photo */
                val setRing: (String) -> Unit)

    /**
     * [online] null: no Online line. [onFollowers] / [onFollowing] null: the numbers are only shown.
     * [badge]: the camera badge on the photo (own Profile), or null.
     * [ring]: the Premium Profile Template the member uses (card_style "pr_…") — the same ring as round their photo on
     * Home (owner, 8 Dec 2026: the template bought shows on Home and on the profile); none = the free Bronze.
     * [expert]: an Expert Talk expert — "Verified Expert" with a double tick under the name (owner, 7 Dec 2026).
     */
    fun build(ctx: Context, faceRaws: List<String>, name: String, verified: Boolean, online: Boolean?, onlineText: String, place: String,
              followers: Long, following: Long, onFollowers: (() -> Unit)?, onFollowing: (() -> Unit)?, badge: View?, ring: String = "", expert: Boolean = false): Parts {
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; clipChildren = false }
        // ── the photo ──
        val size = 118f
        val box = FrameLayout(ctx).apply { clipChildren = false; contentDescription = "Profile photo" }
        // the ring (owner, 8 Dec 2026): Gold · Silver · Bronze are Home's metal rings (TK.TierRing), Crystal Glow his own
        // picture with its light flow — the very ring round this member's photo on Home, only bigger
        val face = PImg(ctx, round = true).apply { placeholder = Ui.c("#E9E7F2"); shimmer = true }
        val inner = FrameLayout(ctx).apply { background = Tf.circle(Color.WHITE) }
        inner.addView(face, FrameLayout.LayoutParams(-1, -1))
        box.addView(inner, FrameLayout.LayoutParams(-1, -1))
        if (badge != null) box.addView(badge, FrameLayout.LayoutParams(Ui.dpi(34f), Ui.dpi(34f), Gravity.END or Gravity.BOTTOM).apply { rightMargin = Ui.dpi(2f); bottomMargin = Ui.dpi(4f) })
        face.set(faceRaws)
        val boxPx = Ui.dpi(size)
        val rm = Zm(boxPx / Ui.dp(76f))
        var ringNow: String? = null
        var crystal: View? = null
        val setRing: (String) -> Unit = { style ->
            val st = if (PRing.isRing(style)) style else "pr_bronze"
            if (st != ringNow) {
                ringNow = st
                crystal?.let { box.removeView(it) }; crystal = null
                val tier = PRing.tierOf(st)
                if (tier == PRing.CRYSTAL) {
                    box.background = null
                    val gap = Math.round(boxPx * (1f - PRing.CRYSTAL_PHOTO) / 2f)
                    inner.layoutParams = FrameLayout.LayoutParams(-1, -1).apply { setMargins(gap, gap, gap, gap) }
                    val v = Math.round(boxPx * PRing.CRYSTAL_VIEW)
                    val cv = CrystalRingView(ctx).apply { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
                    // over the photo, under the camera badge
                    box.addView(cv, box.indexOfChild(inner) + 1, FrameLayout.LayoutParams(v, v, Gravity.CENTER))
                    crystal = cv
                } else {
                    box.background = TK.TierRing(rm, tier)
                    val gap = rm.pi(5f)   // the photo 66 of the ring's 76, as on Home
                    inner.layoutParams = FrameLayout.LayoutParams(-1, -1).apply { setMargins(gap, gap, gap, gap) }
                }
            }
        }
        setRing(ring)
        row.addView(box, LinearLayout.LayoutParams(Ui.dpi(size), Ui.dpi(size)))

        // ── name, Online, place, Followers · Following ──
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        // (a long name is cut, the tick stays beside it)
        val nr = ShrinkRow(ctx, Ui.dpi(5f))
        nr.addView(Tf.t(ctx, name.ifEmpty { "Member" }, 22f, INK).lineH(28f).ell())
        if (verified) nr.addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(Lu.BadgeCheck, Color.WHITE, 18f, 2f, "#6C4BFF")); contentDescription = "Verified"; layoutParams = android.view.ViewGroup.LayoutParams(Ui.dpi(18f), Ui.dpi(18f)) })
        col.addView(nr, LinearLayout.LayoutParams(-1, -2))
        if (expert) col.addView(expertPill(ctx), LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dpi(4f) })
        if (online != null) {
            col.addView(Tf.t(ctx, onlineText, 13f, SUB, false).lineH(18f).apply {
                compoundDrawablePadding = Ui.dpi(6f)
                setCompoundDrawablesWithIntrinsicBounds(DotDrawable(if (online) PC.online else Ui.c("#A3A9B8"), 8f), null, null, null)
            }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dpi(2f) })
        }
        if (place.isNotEmpty()) {
            val pill = Tf.t(ctx, place, 12.5f, INK, false).lineH(16f).apply {
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                background = Tf.box(Color.WHITE, 999f); setPadding(Ui.dpi(9f), Ui.dpi(5f), Ui.dpi(11f), Ui.dpi(5f))
                compoundDrawablePadding = Ui.dpi(5f); gravity = Gravity.CENTER_VERTICAL
                setCompoundDrawablesWithIntrinsicBounds(PUi.lu(PIN, Color.WHITE, 14f, 2f, "#6C4BFF"), null, null, null)
                contentDescription = "Location: $place"
            }
            col.addView(pill, LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dpi(7f) })
        }
        val nums = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        fun num(n: Long, label: String, tap: (() -> Unit)?): View {
            val c = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                setPadding(Ui.dpi(4f), Ui.dpi(4f), Ui.dpi(4f), Ui.dpi(4f)); contentDescription = "$label: $n"
            }
            c.addView(Tf.t(ctx, short(n), 18f, INK).lineH(22f).apply { gravity = Gravity.CENTER })
            c.addView(Tf.t(ctx, label, 12.5f, SUB, false).lineH(16f).apply { gravity = Gravity.CENTER })
            if (tap != null) { c.setOnClickListener { tap() }; Ui.pressable(c, .95f) }
            return c
        }
        nums.addView(num(followers, "Followers", onFollowers), LinearLayout.LayoutParams(0, -2, 1f))
        nums.addView(View(ctx).apply { setBackgroundColor(Ui.c("#D9D4EE")) }, LinearLayout.LayoutParams(Ui.dpi(1f), Ui.dpi(30f)))
        nums.addView(num(following, "Following", onFollowing), LinearLayout.LayoutParams(0, -2, 1f))
        col.addView(nums, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(8f) })
        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = Ui.dpi(14f) })
        return Parts(row, box, face, setRing)
    }

    /** "✓✓ Verified Expert": verified as a creator and made an expert by True Find (owner, 7 Dec 2026: "double verified") */
    private const val CHECK_CHECK = "<path d=\"M18 6 7 17l-5-5\"/><path d=\"m22 10-7.5 7.5L13 16\"/>"
    fun expertPill(ctx: Context): TextView = Tf.t(ctx, "Verified Expert", 12f, Color.WHITE).lineH(15f).apply {
        maxLines = 1
        background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(Ui.c("#5B3BE8"), Ui.c("#8B6CFF"))).apply { cornerRadius = Ui.dp(999f) }
        setPadding(Ui.dpi(8f), Ui.dpi(4f), Ui.dpi(10f), Ui.dpi(4f))
        compoundDrawablePadding = Ui.dpi(4f); gravity = Gravity.CENTER_VERTICAL
        setCompoundDrawablesWithIntrinsicBounds(PUi.lu(CHECK_CHECK, Color.WHITE, 14f, 2.4f), null, null, null)
        contentDescription = "Verified Expert"
    }

    /** 12.8K, 1.2M (Instagram's short numbers) */
    fun short(n: Long): String = when {
        n >= 1_000_000 -> trim(n / 1_000_000.0) + "M"
        n >= 10_000 -> trim(n / 1_000.0) + "K"
        else -> n.toString()
    }
    private fun trim(v: Double): String { val s = String.format(java.util.Locale.US, "%.1f", Math.floor(v * 10) / 10); return s.removeSuffix(".0") }

    /** the pink Follow button look (filled) */
    fun pinkFill(radiusDp: Float) = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(PINK_A, PINK_B)).apply { cornerRadius = Ui.dp(radiusDp) }

    /** a button: icon + words, filled pink or white with a light pink line */
    fun button(ctx: Context, label: String, icon: String, filled: Boolean, onClick: () -> Unit): FrameLayout = FrameLayout(ctx).apply {
        background = if (filled) pinkFill(12f) else Tf.box(Color.WHITE, 12f, 1.5f, Ui.c("#F6C3D6"))
        if (filled) elevation = Ui.dp(2f)
        contentDescription = label
        addView(Tf.t(ctx, label, 15.5f, if (filled) Color.WHITE else INK).apply {
            maxLines = 1; gravity = Gravity.CENTER_VERTICAL
            compoundDrawablePadding = Ui.dpi(7f)
            setCompoundDrawablesWithIntrinsicBounds(PUi.lu(icon, if (filled) Color.WHITE else INK, 18f, 2f), null, null, null)
        }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        setOnClickListener { onClick() }; Ui.pressable(this, .97f)
    }
}
