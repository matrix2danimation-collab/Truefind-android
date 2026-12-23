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
    val INK = One.INK
    val SUB = One.SUB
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
        val pastel = faceRaws.firstOrNull { it.isNotBlank() }
            ?.takeIf { MemberPortraits.bundled(it) }
            ?.let { TK.homePortrait(ctx, it) }
        val face = PImg(ctx, round = pastel == null, pastelAvatar = pastel).apply {
            placeholder = if (pastel == null) One.TINT else Color.TRANSPARENT
            shimmer = pastel == null
        }
        val inner = FrameLayout(ctx).apply { if (pastel == null) background = Tf.circle(Color.WHITE) }
        inner.addView(face, FrameLayout.LayoutParams(-1, -1))
        box.addView(inner, FrameLayout.LayoutParams(-1, -1))
        if (badge != null) box.addView(badge, FrameLayout.LayoutParams(Ui.dpi(34f), Ui.dpi(34f), Gravity.END or Gravity.BOTTOM).apply { rightMargin = Ui.dpi(2f); bottomMargin = Ui.dpi(4f) })
        face.set(faceRaws)
        // Profile photos no longer render the retired Premium Templates.
        val setRing: (String) -> Unit = {}
        row.addView(box, LinearLayout.LayoutParams(Ui.dpi(size), Ui.dpi(size)))

        // ── name, Online, place, Followers · Following ──
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        // (a long name is cut, the tick stays beside it)
        val nr = ShrinkRow(ctx, Ui.dpi(5f))
        nr.addView(One.title(ctx, name.ifEmpty { "Member" }, 22f))
        if (verified) nr.addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(Lu.BadgeCheck, Color.WHITE, 18f, 2f, "#6C4BFF")); contentDescription = "Verified"; layoutParams = android.view.ViewGroup.LayoutParams(Ui.dpi(18f), Ui.dpi(18f)) })
        col.addView(nr, LinearLayout.LayoutParams(-1, -2))
        if (expert) col.addView(expertPill(ctx), LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dpi(4f) })
        if (online != null) {
            col.addView(Tf.t(ctx, onlineText, 13f, SUB, false).lineH(18f).apply {
                compoundDrawablePadding = Ui.dpi(6f)
                setCompoundDrawablesWithIntrinsicBounds(DotDrawable(if (online) One.ONLINE else One.HINT, 8f), null, null, null)
            }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dpi(2f) })
        }
        if (place.isNotEmpty()) {
            val pill = Tf.t(ctx, place, 12.5f, INK, false).lineH(16f).apply {
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                background = Tf.box(One.TINT, 999f); setPadding(Ui.dpi(9f), Ui.dpi(5f), Ui.dpi(11f), Ui.dpi(5f))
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
        nums.addView(View(ctx).apply { setBackgroundColor(One.EDGE) }, LinearLayout.LayoutParams(Ui.dpi(1f), Ui.dpi(30f)))
        nums.addView(num(following, "Following", onFollowing), LinearLayout.LayoutParams(0, -2, 1f))
        col.addView(nums, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(8f) })
        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = Ui.dpi(14f) })
        return Parts(row, box, face, setRing)
    }

    /** "✓✓ Verified Expert": verified as a creator and made an expert by True Find (owner, 7 Dec 2026: "double verified") */
    private const val CHECK_CHECK = "<path d=\"M18 6 7 17l-5-5\"/><path d=\"m22 10-7.5 7.5L13 16\"/>"
    fun expertPill(ctx: Context): TextView = Tf.t(ctx, "Verified Expert", 12f, Color.WHITE).lineH(15f).apply {
        maxLines = 1
        background = One.btnBg()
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

    /** a button of a profile (Follow, Message, Back to Chat): the app's button with an icon — [filled] purple, else white with an edge */
    fun button(ctx: Context, label: String, icon: String, filled: Boolean, onClick: () -> Unit): FrameLayout =
        TfBtn(ctx, label, if (filled) "primary" else "light", PUi.lu(icon, if (filled) Color.WHITE else One.DEEP, 18f, 2f)).apply {
            contentDescription = label; setOnClickListener { onClick() }
        }
}
