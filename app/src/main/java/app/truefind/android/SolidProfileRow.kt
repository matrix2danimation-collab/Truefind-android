package app.truefind.android

import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.HorizontalScrollView
import kotlin.math.abs

/** Lock a drag only after touch slop, and give ties to the page's vertical scroll. */
internal enum class ProfileDragAxis {
    PENDING, VERTICAL, HORIZONTAL;

    fun update(dx: Float, dy: Float, slop: Float): ProfileDragAxis {
        if (this != PENDING) return this
        val x = abs(dx)
        val y = abs(dy)
        if (maxOf(x, y) <= slop) return PENDING
        return if (y >= x) VERTICAL else HORIZONTAL
    }
}

/**
 * Home profile tickets stay at their measured dimensions. Native horizontal
 * scrolling/flinging only when the row has content outside the viewport;
 * no animated scale, edge stretch or Android overscroll.
 */
internal class SolidProfileRow(ctx: Context) : HorizontalScrollView(ctx) {
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop.toFloat()
    private var axis = ProfileDragAxis.PENDING
    private var downX = 0f
    private var downY = 0f
    private var activePointer = -1

    init {
        isHorizontalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
    }

    private fun hasOverflow() = canScrollHorizontally(-1) || canScrollHorizontally(1)

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                axis = ProfileDragAxis.PENDING
                activePointer = event.getPointerId(0)
                downX = event.x
                downY = event.y
                // The page sees MOVE before this row does. Claim the stream on DOWN
                // so a diagonal horizontal swipe cannot be stolen by vertical slop.
                parent?.requestDisallowInterceptTouchEvent(hasOverflow())
            }
            MotionEvent.ACTION_MOVE -> {
                val i = event.findPointerIndex(activePointer)
                if (i >= 0) axis = axis.update(event.getX(i) - downX, event.getY(i) - downY, slop)
                // A vertical drag can go to the page on its next MOVE. Keep a
                // horizontal drag locked all the way to UP, even at either edge.
                if (axis == ProfileDragAxis.VERTICAL) {
                    parent?.requestDisallowInterceptTouchEvent(false)
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (event.getPointerId(event.actionIndex) == activePointer) {
                    val i = if (event.actionIndex == 0) 1 else 0
                    activePointer = event.getPointerId(i)
                    downX = event.getX(i)
                    downY = event.getY(i)
                }
            }
        }
        val handled = super.dispatchTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            parent?.requestDisallowInterceptTouchEvent(false)
            activePointer = -1
            axis = ProfileDragAxis.PENDING
        }
        return handled
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_MOVE &&
            (axis != ProfileDragAxis.HORIZONTAL || !hasOverflow())) {
            return false
        }
        return super.onInterceptTouchEvent(event)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_MOVE &&
            (axis != ProfileDragAxis.HORIZONTAL || !hasOverflow())) {
            // Do not feed a pending or vertical MOVE to the native X scroller.
            return true
        }
        return super.onTouchEvent(event)
    }
}
