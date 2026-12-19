package app.truefind.android

import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeProfileSwipeTest {
    @Test fun repeatedSideSwipesStayInEachRowAndVerticalDragsStillMoveHome() {
        val inst = InstrumentationRegistry.getInstrumentation()
        inst.runOnMainSync {
            val ctx = inst.targetContext
            val u = ViewConfiguration.get(ctx).scaledTouchSlop.coerceAtLeast(4)
            val page = ScrollView(ctx)
            val column = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            page.addView(column)
            column.addView(View(ctx), LinearLayout.LayoutParams(-1, 8 * u))
            val rows = (1..2).map {
                SolidProfileRow(ctx).also { row ->
                    row.addView(LinearLayout(ctx).apply {
                        repeat(6) {
                            addView(View(ctx).apply { isClickable = true },
                                LinearLayout.LayoutParams(10 * u, -1))
                        }
                    })
                    column.addView(row, LinearLayout.LayoutParams(-1, 12 * u))
                }
            }
            column.addView(View(ctx), LinearLayout.LayoutParams(-1, 40 * u))
            val width = 30 * u
            val height = 36 * u
            page.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
            page.layout(0, 0, width, height)
            val initialY = 4 * u
            page.scrollTo(0, initialY)
            var time = SystemClock.uptimeMillis() - 20_000L
            fun drag(x: Int, y: Int, offsets: List<Pair<Int, Int>>) {
                val down = time
                fun send(action: Int, dx: Int, dy: Int, advance: Long = 25L) {
                    time += advance
                    val event = MotionEvent.obtain(down, time, action,
                        (x + dx * u).toFloat(), (y + dy * u).toFloat(), 0)
                    try { page.dispatchTouchEvent(event) } finally { event.recycle() }
                }
                send(MotionEvent.ACTION_DOWN, 0, 0, 0)
                offsets.forEach { (dx, dy) -> send(MotionEvent.ACTION_MOVE, dx, dy) }
                val (dx, dy) = offsets.last()
                // Lift after holding at the endpoint so unrelated inertial flings
                // do not affect the following synthetic gesture.
                send(MotionEvent.ACTION_MOVE, dx, dy, 120)
                send(MotionEvent.ACTION_UP, dx, dy)
                time += 35
            }
            rows.forEachIndexed { index, row ->
                val y = row.top - initialY + 7 * u
                repeat(20) { pass ->
                    val direction = if (pass % 2 == 0) -1 else 1
                    val before = row.scrollX
                    // The first MOVE crosses slop on BOTH axes, but X dominates.
                    drag(15 * u, y, listOf(4 * direction to -2, 8 * direction to -3, 12 * direction to -4))
                    assertEquals("Home shifted in row $index, swipe $pass", initialY, page.scrollY)
                    assertTrue("Row $index did not move on swipe $pass",
                        (row.scrollX - before) * direction < 0)
                }
                row.scrollTo(0, 0)
                drag(15 * u, y, listOf(4 to -2, 8 to -3, 12 to -4))
                assertEquals("Home moved when swiping past the left edge", initialY, page.scrollY)
                row.scrollTo(60 * u, 0)
                val rightEdge = row.scrollX
                drag(15 * u, y, listOf(-4 to -2, -8 to -3, -12 to -4))
                assertEquals(rightEdge, row.scrollX)
                assertEquals("Home moved when swiping past the right edge", initialY, page.scrollY)
            }
            val row = rows[0]
            val before = row.scrollX
            val y = row.top - initialY + 9 * u
            drag(15 * u, y, listOf(0 to -2, 0 to -4, 0 to -6, 0 to -8))
            assertTrue("Vertical drag from a card should scroll Home", page.scrollY > initialY)
            assertEquals("Vertical drag must not move the row", before, row.scrollX)
        }
    }
}
