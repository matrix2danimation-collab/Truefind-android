package app.truefind.android

import android.view.View
import android.view.ViewGroup

/** Measure each visible row, then position its children without materialising row lists. */
internal fun ViewGroup.layoutWrappedChildren(
    available: Int, horizontal: Int, vertical: Int, centered: Boolean, middle: Boolean,
    startX: Int = paddingLeft, startY: Int = paddingTop
) {
    var first = 0
    var y = startY
    while (first < childCount) {
        var end = first
        var rowWidth = 0
        var rowHeight = 0
        var occupied = false
        while (end < childCount) {
            val child = getChildAt(end)
            if (child.visibility != View.GONE) {
                val nextWidth = rowWidth + (if (occupied) horizontal else 0) + child.measuredWidth
                if (occupied && nextWidth > available) break
                rowWidth = nextWidth
                rowHeight = maxOf(rowHeight, child.measuredHeight)
                occupied = true
            }
            end++
        }
        var x = startX + if (centered) (available - rowWidth) / 2 else 0
        for (i in first until end) {
            val child = getChildAt(i)
            if (child.visibility == View.GONE) continue
            val top = y + if (middle) (rowHeight - child.measuredHeight) / 2 else 0
            child.layout(x, top, x + child.measuredWidth, top + child.measuredHeight)
            x += child.measuredWidth + horizontal
        }
        y += rowHeight + vertical
        first = end
    }
}
