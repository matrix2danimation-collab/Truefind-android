package app.truefind.android

import android.graphics.Rect
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ScrollView
import android.widget.TextView
import java.util.IdentityHashMap
import kotlin.math.max
import kotlin.math.min

/**
 * Test phone only (23 Dec 2026, "छोटे छोटे errors … सभी को fix कर दे"): finds words that are cut on the page on screen —
 * the lower part of a line outside its box or its row, a word wider than its box, a label shortened with "…", two texts
 * on top of each other. Each one is written once to the log (tag TFCUT); the picture sets keep them as cuts.txt.
 * Something found has to be there twice, 2 s apart: a page still moving is not a cut word.
 */
internal object CutWords {
    private const val TAG = "TFCUT"
    /** a cut thinner than this (px) can't be seen */
    private const val SEEN = 2

    private class Words(val view: TextView, val ink: Rect, val path: List<View>)

    private var before = emptySet<String>()
    private val said = HashSet<String>()
    private val looked = HashSet<String>()

    fun scan(root: View, page: String) {
        val now = LinkedHashSet<String>()
        try {
            val all = ArrayList<Words>()
            walk(root, 1f, ArrayList(), all, now)
            overlaps(all, now)
            // (so the results say that this page was looked at, and how much was on it)
            if (all.isNotEmpty() && looked.add(page)) android.util.Log.i(TAG, "looked at | $page | ${all.size} texts")
        } catch (e: Throwable) {
            android.util.Log.i(TAG, "$page | the check stopped: ${e.javaClass.simpleName}")
        }
        for (f in now) if (f in before && said.add("$page|$f")) android.util.Log.i(TAG, "$page | $f")
        before = now
    }

    private fun walk(v: View, alpha: Float, path: ArrayList<View>, all: ArrayList<Words>, out: MutableSet<String>) {
        if (v.visibility != View.VISIBLE || v.width == 0 || v.height == 0) return
        val a = alpha * v.alpha
        if (a < .4f) return
        path.add(v)
        if (v is TextView) look(v, path, all, out)
        if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i), a, path, all, out)
        path.removeAt(path.size - 1)
    }

    private fun words(t: TextView): String = "\"" + t.text.toString().replace('\n', ' ').trim().take(60) + "\""

    private fun look(t: TextView, path: List<View>, all: MutableList<Words>, out: MutableSet<String>) {
        val lay = t.layout ?: return
        val text = t.text.toString()
        if (text.isBlank() || t.scaleX != 1f || t.scaleY != 1f || t.rotation != 0f) return
        if (path.any { it.scaleX != 1f || it.scaleY != 1f || it.rotation != 0f }) return
        val at = IntArray(2)
        t.getLocationInWindow(at)
        val lines = if (t.maxLines in 1 until lay.lineCount) t.maxLines else lay.lineCount
        if (lines == 0) return
        if (lay.getEllipsisCount(lines - 1) > 0) out.add("shortened | ${words(t)}")
        // where Android itself cuts this box's own drawing (TextView.onDraw)
        // (the app's own LText moves its words a little, and draws tight lines without that cut)
        val own = t as? app.truefind.android.login.LText
        val lift = (own?.lift ?: 0f).toInt()
        val room = t.height - t.compoundPaddingTop - t.compoundPaddingBottom
        val most = lay.height - room
        val edge = if (own?.drawsItself == true) 0 else (if (most == t.scrollY) 0 else t.extendedPaddingBottom) - lift.coerceAtMost(0)
        // (…and 2 dp under their box, where the box round it lets them)
        val spill = if ((t.parent as? ViewGroup)?.clipChildren == false) Ui.dpi(2f) else 0
        val clip = if (own?.drawsItself == true) Rect(at[0], at[1], at[0] + t.width, at[1] + t.height + spill)
            else Rect(at[0] + t.compoundPaddingLeft, at[1], at[0] + t.width - t.compoundPaddingRight, at[1] + t.height - edge)
        val scrolls = clipOf(t, clip)
        val union = Rect()
        val r = Rect(); val g = Rect()
        for (i in 0 until lines) {
            val from = lay.getLineStart(i); val to = min(lay.getLineVisibleEnd(i), text.length)
            if (to <= from || text.substring(from, to).isBlank() || lay.getEllipsisCount(i) > 0) continue
            val base = t.getLineBounds(i, r)
            t.paint.getTextBounds(text, from, to, g)
            val left = at[0] + t.compoundPaddingLeft + lay.getLineLeft(i).toInt() - t.scrollX
            val ink = Rect(left, at[1] + base + g.top - t.scrollY + lift, left + lay.getLineWidth(i).toInt(), at[1] + base + g.bottom - t.scrollY + lift)
            // wholly outside: hidden on purpose (a closed part of the page, a list's next row)
            if (ink.top >= clip.bottom || ink.bottom <= clip.top || ink.left >= clip.right || ink.right <= clip.left) continue
            union.union(ink)
            if (scrolls) continue
            val below = ink.bottom - clip.bottom; val above = clip.top - ink.top
            val right = ink.right - clip.right; val leftOut = clip.left - ink.left
            if (below >= SEEN) out.add("cut below ${below}px | ${words(t)}")
            if (above >= SEEN) out.add("cut above ${above}px | ${words(t)}")
            // (a line's width can be a little more than its ink; a slanted last letter leans out of it)
            val lean = left + g.right - clip.right
            if (right > SEEN + t.textSize * .12f || lean >= SEEN) out.add("cut right ${max(right, lean)}px | ${words(t)}")
            if (leftOut > SEEN + t.textSize * .12f) out.add("cut left ${leftOut}px | ${words(t)}")
        }
        if (!union.isEmpty && union.intersect(clip)) all.add(Words(t, Rect(union), ArrayList(path)))
    }

    /** narrows [clip] to what the boxes round [t] let through. true: it lies in something that scrolls and is partly out of it. */
    private fun clipOf(t: View, clip: Rect): Boolean {
        val full = Rect(clip)
        val at = IntArray(2)
        var next = t.parent as? ViewGroup
        while (next != null) {
            val p: ViewGroup = next
            p.getLocationInWindow(at)
            val scroller = p is ScrollView || p is HorizontalScrollView || p.javaClass.name.let { "Recycler" in it || "Pager" in it || "Scroll" in it } ||
                p.canScrollVertically(1) || p.canScrollVertically(-1) || p.canScrollHorizontally(1) || p.canScrollHorizontally(-1)
            if (scroller) return !Rect(at[0], at[1], at[0] + p.width, at[1] + p.height).contains(full)
            val padded = p.clipToPadding && (p.paddingLeft or p.paddingTop or p.paddingRight or p.paddingBottom) != 0
            if (padded) cut(clip, at[0] + p.paddingLeft, at[1] + p.paddingTop, at[0] + p.width - p.paddingRight, at[1] + p.height - p.paddingBottom)
            if ((p.parent as? ViewGroup)?.clipChildren != false) cut(clip, at[0], at[1], at[0] + p.width, at[1] + p.height)
            next = p.parent as? ViewGroup
        }
        return false
    }
    private fun cut(c: Rect, l: Int, t: Int, r: Int, b: Int) {
        c.left = max(c.left, l); c.top = max(c.top, t); c.right = min(c.right, r); c.bottom = min(c.bottom, b)
    }

    /** two texts of the same small part of a page, one on the other (a pop-up over a page has its own ground and doesn't count) */
    private fun overlaps(all: List<Words>, out: MutableSet<String>) {
        for (i in all.indices) for (j in i + 1 until all.size) {
            val a = all[i]; val b = all[j]
            val r = Rect(a.ink)
            if (!r.intersect(b.ink) || r.width() < 4 || r.height() < 4) continue
            val seen = IdentityHashMap<View, Boolean>()
            a.path.forEach { seen[it] = true }
            val k = b.path.indexOfLast { it in seen }
            if (k < 0 || b.path.size - k > 5 || a.path.size - k > 5) continue
            // what lies on top has its own ground up to the part they share: put there on purpose
            if (b.path.subList(k + 1, b.path.size).any { it.background != null }) continue
            out.add("over each other | ${words(a.view)} and ${words(b.view)}")
        }
    }
}
