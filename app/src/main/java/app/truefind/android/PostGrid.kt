package app.truefind.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import java.util.Locale

/**
 * Photos and reels on a profile like Instagram (owner, 8 Dec 2026, with his Instagram screenshot: "ऐसे आना चाहिए …
 * इसकी तरह से सेम साइज होना चाहिए"): the round New button (his own profile only), the grid / reels tabs, then the
 * posts three across in tall places (3 wide : 4 high) from edge to edge with a hair of space between. A reel shows
 * its cover with the white play mark in the corner. No empty "+" places any more ("ऐसे मत बनाओ, प्लस प्लस").
 * Used by his own Profile and by another member's profile; at the end of both, when the member joined and the
 * rights line ("ऑल रिजर्व 2026 फ्रॉम ट्रू फाइंड").
 */
object PostGrid {
    /** one place: a photo ([ref] = the photo) or a reel ([ref] = the video, [thumb] = its cover picture) */
    class Post(val reel: Boolean, val ref: String, val thumb: String, val sec: Double = 0.0)

    const val GRID_ICON = "<rect width=\"18\" height=\"18\" x=\"3\" y=\"3\" rx=\"2\"/><path d=\"M3 9h18\"/><path d=\"M3 15h18\"/><path d=\"M9 3v18\"/><path d=\"M15 3v18\"/>"
    /** Instagram's reels mark: a rounded square, the clapper band and a filled play triangle */
    const val REEL_ICON = "<rect width=\"18\" height=\"18\" x=\"3\" y=\"3\" rx=\"5\"/><path d=\"M3 8.5h18\"/><path d=\"M8.2 3.3l3 5.2\"/><path d=\"M13.9 3.3l3 5.2\"/><path d=\"M10.2 12.1v5.8l4.9-2.9z\" fill=\"currentColor\" stroke-width=\"1\"/>"
    /** the corner mark of a reel in the grid: white rounded square with a dark play triangle (his screenshot) */
    private const val REEL_MARK = "<svg viewBox=\"0 0 24 24\"><rect x=\"2.6\" y=\"3.4\" width=\"18.8\" height=\"18.8\" rx=\"5\" fill=\"#000000\" fill-opacity=\"0.22\"/>" +
        "<rect x=\"2.6\" y=\"2.6\" width=\"18.8\" height=\"18.8\" rx=\"5\" fill=\"#FFFFFF\"/><path d=\"M9.6 7.6v9.2l7.3-4.6z\" fill=\"#15141F\"/></svg>"

    private val INK = Ui.c("#111111")
    private val OFF = Ui.c("#9AA1B4")
    private val HAIR = Ui.c("#DCD6F2")
    private val SOFT = Ui.c("#8A93A8")
    const val RIGHTS = "© 2026 True Find. All rights reserved."

    /** a member's reels from the server ({ video, thumb, sec }), newest first */
    fun reelsOf(arr: JSONArray?): List<Post> = Tf.arr(arr).mapNotNull { o ->
        val v = o.optString("video")
        if (v.isBlank()) null else Post(true, v, o.optString("thumb"), o.optDouble("sec", 0.0))
    }

    /** the two tabs (everything · reels only), Instagram's dark line under the one showing and a hairline under both */
    fun tabs(ctx: Context, active: Int, onTab: (Int) -> Unit): View {
        val row = FrameLayout(ctx)
        val icons = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(GRID_ICON to "Photos and reels", REEL_ICON to "Reels").forEachIndexed { i, (ic, desc) ->
            val on = i == active
            val t = FrameLayout(ctx).apply {
                contentDescription = desc; isSelected = on
                setOnClickListener { onTab(i) }
            }
            t.addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(ic, if (on) INK else OFF, 24f, 1.8f)) }, FrameLayout.LayoutParams(Ui.dpi(24f), Ui.dpi(24f), Gravity.CENTER))
            if (on) t.addView(View(ctx).apply { setBackgroundColor(INK) }, FrameLayout.LayoutParams(-1, Ui.dpi(1.5f), Gravity.BOTTOM))
            icons.addView(t, LinearLayout.LayoutParams(0, -1, 1f))
        }
        row.addView(View(ctx).apply { setBackgroundColor(HAIR) }, FrameLayout.LayoutParams(-1, Ui.dpi(1f), Gravity.BOTTOM))
        row.addView(icons, FrameLayout.LayoutParams(-1, -1))
        return row
    }

    /** three across, every place 3 wide : 4 high, [gapDp] between them (Instagram's grid) */
    class Grid @JvmOverloads constructor(ctx: Context, private val gapDp: Float = 2f) : ViewGroup(ctx) {
        private val g get() = Ui.dpi(gapDp)
        private fun cellW(w: Int) = (w - 2 * g) / 3
        private fun cellH(w: Int) = cellW(w) * 4 / 3
        override fun onMeasure(ws: Int, hs: Int) {
            val w = MeasureSpec.getSize(ws)
            val cw = cellW(w); val ch = cellH(w)
            for (i in 0 until childCount) getChildAt(i).measure(MeasureSpec.makeMeasureSpec(cw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(ch, MeasureSpec.EXACTLY))
            val rows = (childCount + 2) / 3
            setMeasuredDimension(w, if (rows == 0) 0 else rows * ch + (rows - 1) * g)
        }
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val w = r - l
            val cw = cellW(w); val ch = cellH(w)
            for (i in 0 until childCount) {
                // the last column takes the pixels left over, so the row ends exactly at the edge
                val col = i % 3
                val x = col * (cw + g); val y = (i / 3) * (ch + g)
                getChildAt(i).layout(x, y, if (col == 2) w else x + cw, y + ch)
            }
        }
    }

    /** one place: the photo or the reel's cover cut to fill it; a reel has the white play mark top right */
    fun tile(ctx: Context, post: Post, desc: String, dim: Boolean = false): FrameLayout {
        val cell = FrameLayout(ctx).apply { setBackgroundColor(Ui.c("#ECE8FB")); contentDescription = desc }
        val img = PImg(ctx, 0f).apply { empty = "none"; shimmer = true; alpha = if (dim) 0.55f else 1f }
        cell.addView(img, FrameLayout.LayoutParams(-1, -1))
        img.set(listOf(if (post.reel) post.thumb else post.ref))
        if (post.reel) {
            cell.addView(ImageView(ctx).apply { setImageDrawable(Tf.svg(REEL_MARK, 22f)) }, FrameLayout.LayoutParams(Ui.dpi(22f), Ui.dpi(22f), Gravity.TOP or Gravity.END).apply { topMargin = Ui.dpi(7f); rightMargin = Ui.dpi(7f) })
        }
        cell.tag = img
        Ui.pressable(cell, .97f)
        return cell
    }

    /** the picture drawn in a [tile] (the hold-to-see-big photo starts with it) */
    fun imgOf(tile: View): PImg? = tile.tag as? PImg

    /** the place of a photo or reel on its way up: its picture (when there is one) under a dark veil, a spinner, [label]
     *  (the tile's tag is the label's TextView) */
    fun busyTile(ctx: Context, cover: Bitmap?, label: String): FrameLayout {
        val cell = FrameLayout(ctx).apply { setBackgroundColor(Ui.c("#2A2540")); contentDescription = label }
        if (cover != null) cell.addView(ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setImageBitmap(cover) }, FrameLayout.LayoutParams(-1, -1))
        cell.addView(View(ctx).apply { setBackgroundColor(Color.argb(120, 10, 8, 24)) }, FrameLayout.LayoutParams(-1, -1))
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
        col.addView(TfLoader(ctx, 22f, Color.WHITE), LinearLayout.LayoutParams(Ui.dpi(22f), Ui.dpi(22f)))
        val words = Tf.t(ctx, label, 12f, Color.WHITE).lineH(15f).apply { gravity = Gravity.CENTER; maxLines = 2 }
        col.addView(words, LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dpi(8f) })
        cell.addView(col, FrameLayout.LayoutParams(-1, -2, Gravity.CENTER).apply { leftMargin = Ui.dpi(6f); rightMargin = Ui.dpi(6f) })
        cell.tag = words   // (the words change as it goes: "Making reel 40%" → "Uploading…")
        return cell
    }

    /** Instagram's round New button (+) with "New" under it */
    fun newButton(ctx: Context, onTap: () -> Unit): View {
        val col = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            contentDescription = "New photo or reel"; setOnClickListener { onTap() }
        }
        val ring = FrameLayout(ctx).apply { background = Tf.circle(Color.WHITE, 1.5f, Ui.c("#CFC6F3")) }
        ring.addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(Lu.Plus, INK, 30f, 1.4f)) }, FrameLayout.LayoutParams(Ui.dpi(30f), Ui.dpi(30f), Gravity.CENTER))
        col.addView(ring, LinearLayout.LayoutParams(Ui.dpi(66f), Ui.dpi(66f)))
        col.addView(Tf.t(ctx, "New", 12.5f, INK).lineH(16f).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dpi(6f) })
        Ui.pressable(col, .95f)
        return col
    }

    /** a grey line in the middle of an empty grid */
    fun empty(ctx: Context, text: String): View =
        Tf.t(ctx, text, 13.5f, SOFT, false).lineH(19f).apply { gravity = Gravity.CENTER; setPadding(Ui.dpi(24f), Ui.dpi(28f), Ui.dpi(24f), Ui.dpi(18f)) }

    /** "Joined November 2026" (the month the member joined; "" when unknown) */
    fun joinedText(iso: String?): String {
        val t = Tf.ms(iso); if (t <= 0L) return ""
        return "Joined " + IsoTime.format("MMMM yyyy", Locale.ENGLISH, t)
    }
    /** the joined line with its little calendar (null when the date is unknown) */
    fun joinedLine(ctx: Context, iso: String?): TextView? {
        val s = joinedText(iso); if (s.isEmpty()) return null
        return Tf.t(ctx, s, 13f, SOFT, false).lineH(17f).apply {
            gravity = Gravity.CENTER; compoundDrawablePadding = Ui.dpi(6f)
            setCompoundDrawablesWithIntrinsicBounds(PUi.lu(Lu.CalendarDays, SOFT, 14f, 2f), null, null, null)
        }
    }
    fun rightsLine(ctx: Context): TextView = Tf.t(ctx, RIGHTS, 12f, Ui.c("#9AA2B6"), false).lineH(16f).apply { gravity = Gravity.CENTER }

    /** the end of another member's profile: when they joined, then the rights line */
    fun footer(ctx: Context, joinedIso: String?): View {
        val f = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        joinedLine(ctx, joinedIso)?.let { f.addView(it, LinearLayout.LayoutParams(-2, -2)) }
        f.addView(rightsLine(ctx), LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(8f) })
        return f
    }
}
