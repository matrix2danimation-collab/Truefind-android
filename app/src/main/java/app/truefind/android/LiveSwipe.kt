package app.truefind.android

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import org.json.JSONObject

/**
 * Shorts in Live (owner, 8 Dec 2026: "लाइव स्ट्रीम पर क्लिक करने के बाद हम शॉर्ट्स की तरह स्क्रॉल कर सकते हैं"):
 * inside a live, someone watching swipes up for the next live and down for the previous one, in the Live page's order
 * (LiveRoomsScreen does the moving, LiveRoomPage notices the finger). The host and the guests on seats don't swipe away.
 *
 * LivePeek is the next / previous live while the finger moves it in — the host's photo filling the screen, LIVE and how
 * many watch, the room's name and the host — and it stays as that room's "Joining…" until the room is in.
 */
@SuppressLint("ViewConstructor")
class LivePeek(ctx: Context, room: JSONObject) : FrameLayout(ctx) {
    init {
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(VideoRoomViews.BG_TOP, VideoRoomViews.BG_BOTTOM))
        isClickable = true
        val host = room.optJSONObject("host") ?: JSONObject()
        val name = host.optString("name").ifEmpty { "Host" }
        val pic = host.optString("photo")
        // the host's photo, softly darker, the whole screen
        if (pic.isNotEmpty()) addView(CoverView(ctx).apply { fallbackFace = false; dim = 0.82f; set(pic) }, DK.flp())
        else addView(Ui.text(ctx, name.take(1).uppercase(), 120f, Ui.ca("#ffffff", 0.18f)).apply { gravity = Gravity.CENTER }, DK.flp())
        addView(ShadeView(ctx, intArrayOf(Ui.ca("#0F0A23", 0.55f), Ui.ca("#0F0A23", 0f), Ui.ca("#0F0A23", 0f), Ui.ca("#0F0A23", 0.92f)), floatArrayOf(0f, 0.18f, 0.55f, 0.92f)), DK.flp())

        // LIVE · watching (top left, where the room's header sits)
        val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val livePill = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = DK.pill(Ui.c("#EF4444")); setPadding(Ui.dpi(9f), 0, Ui.dpi(9f), 0)
        }
        livePill.addView(BlinkDot(ctx, Color.WHITE), DK.llp(Ui.dpi(6f), Ui.dpi(6f), r = 5f))
        livePill.addView(Ui.text(ctx, "LIVE", 12f, Color.WHITE))
        top.addView(livePill, DK.llp(DK.WRAP, Ui.dpi(24f)))
        val watching = maxOf(0L, room.optLong("viewers") - 1 - room.optInt("seats_taken"))
        top.addView(Ui.text(ctx, LK.k(watching), 12f, Color.WHITE).apply {
            gravity = Gravity.CENTER_VERTICAL; background = DK.pill(Ui.ca("#000000", 0.45f)); setPadding(Ui.dpi(8f), 0, Ui.dpi(9f), 0)
            setCompoundDrawablesRelativeWithIntrinsicBounds(DIcon(DIcon.EYE, Color.WHITE, 13f, stroke = 2.4f), null, null, null); compoundDrawablePadding = Ui.dpi(4f)
        }, DK.llp(DK.WRAP, Ui.dpi(24f), l = 6f))
        addView(top, DK.flp(DK.WRAP, DK.WRAP, Gravity.TOP or Gravity.START, l = 14f, t = 64f))

        // joining… (the middle)
        val mid = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        mid.addView(DotsSpinner(ctx, Ui.c("#e9e2ff")), DK.llp(Ui.dpi(34f), Ui.dpi(34f)))
        mid.addView(Ui.text(ctx, "Joining…", 14f, Ui.ca("#ffffff", 0.85f), false), DK.llp(DK.WRAP, DK.WRAP, t = 10f))
        addView(mid, DK.flp(DK.WRAP, DK.WRAP, Gravity.CENTER))

        // the room's name and the host (bottom)
        val bottom = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        bottom.addView(Ui.text(ctx, room.optString("name"), 22f, Color.WHITE).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END; setLineSpacing(0f, 1.1f) })
        val who = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        who.addView(AvatarView(ctx, 26f, VideoRoomViews.GOLD, 1.8f).apply { set(pic) })
        who.addView(LK.ellipsize(Ui.text(ctx, name, 14f, Ui.ca("#ffffff", 0.9f))), DK.llp(0, DK.WRAP, 1f, l = 8f))
        bottom.addView(who, DK.llp(DK.MATCH, DK.WRAP, t = 10f))
        addView(bottom, DK.flp(DK.MATCH, DK.WRAP, Gravity.BOTTOM, l = 18f, r = 18f, b = 40f))
        contentDescription = "$name is live: ${room.optString("name")}"
    }
}

/** is there a view under ([x], [y] on the screen) inside [v] that can still scroll that way (the chat)? */
internal fun scrollsUnder(v: View, x: Float, y: Float, dir: Int, root: View = v): Boolean {
    if (v.visibility != View.VISIBLE) return false
    val at = IntArray(2)
    v.getLocationOnScreen(at)
    if (x < at[0] || y < at[1] || x > at[0] + v.width || y > at[1] + v.height) return false
    if (v !== root && v.canScrollVertically(dir)) return true
    if (v is ViewGroup) for (i in v.childCount - 1 downTo 0) if (scrollsUnder(v.getChildAt(i), x, y, dir, root)) return true
    return false
}
