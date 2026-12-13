package app.truefind.android

import androidx.core.graphics.withSave

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable

/**
 * A Reconnect plan drawn as a ticket (owner, 1 Dec, design 7): a rounded card with two half-round notches cut out
 * of its top and bottom edges where the price part starts, and a dashed line between the notches. The notches are
 * real holes, so the page shows through whatever its colour.
 */
class TicketBg(var fill: Int, var dash: Int, var stripe: Int = 0, var edge: Int = 0, private val rightPx: Float, private val radiusPx: Float, private val notchPx: Float) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = Ui.dp(2f)
        pathEffect = DashPathEffect(floatArrayOf(Ui.dp(5f), Ui.dp(4f)), 0f)
    }
    private val path = Path()
    private val edgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = Ui.dp(1.5f) }

    override fun onBoundsChange(b: android.graphics.Rect) {
        super.onBoundsChange(b)
        path.reset()
        val card = Path().apply { addRoundRect(RectF(b), radiusPx, radiusPx, Path.Direction.CW) }
        val x = b.right - rightPx
        val holes = Path().apply {
            addCircle(x, b.top.toFloat(), notchPx, Path.Direction.CW)
            addCircle(x, b.bottom.toFloat(), notchPx, Path.Direction.CW)
        }
        path.op(card, holes, Path.Op.DIFFERENCE)
    }

    override fun draw(c: Canvas) {
        val b = bounds
        paint.color = fill
        c.drawPath(path, paint)
        val x = b.right - rightPx
        dashPaint.color = dash
        c.drawLine(x, b.top + notchPx + Ui.dp(3f), x, b.bottom - notchPx - Ui.dp(3f), dashPaint)
        // the picked one: a thin edge all round (it stands out on the white page — a real shadow showed grey in the
        // notches) and a green band down its left edge (owner, 1 Dec: way H)
        if (edge != 0) {
            edgePaint.color = edge
            c.drawPath(path, edgePaint)
        }
        if (stripe != 0) {
            c.withSave { c.clipPath(path)
            paint.color = stripe
            c.drawRect(b.left.toFloat(), b.top.toFloat(), b.left + Ui.dp(6f), b.bottom.toFloat(), paint)
            }
        }
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(cf: ColorFilter?) { paint.colorFilter = cf }
    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
