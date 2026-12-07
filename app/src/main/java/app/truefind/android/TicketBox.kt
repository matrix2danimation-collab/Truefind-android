package app.truefind.android

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * The "Ticket Stub" box (owner, 8 Dec 2026: design 3 of the 10 Home lounge designs, the same family as the wallet
 * ticket): a white ticket with a soft lavender edge, two round bites at the tear line, a dashed perforation and a
 * coloured stub on the right (top → bottom colour run, a soft light at its top). Its shadow follows the ticket's
 * own shape (bites included), so the box needs its parents not to clip it.
 *
 * Sizes are in dp × [u] (the screen's px per dp, zoom included).
 */
class TicketBox(
    private val u: Float,
    private val radius: Float,
    private val stub: Float,
    private val cut: Float,
    private val edgeColor: Int,
    private val shadowColor: Int,
    private val shadowY: Float = 8f,
    private val shadowBlur: Float = 10f,
) : Drawable() {
    private val shape = Path()
    private val edge = Path()
    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stubPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = edgeColor }
    private val dash = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.argb(150, 255, 255, 255); strokeCap = Paint.Cap.ROUND }
    private var shadowPic: Bitmap? = null
    private var shadowAt = 0f
    private val shadowDraw = Paint(Paint.FILTER_BITMAP_FLAG)
    private var tearX = 0f
    private var top = 0; private var bottom = 0
    private var stubTop = Color.parseColor("#8A42FE")
    private var stubBottom = Color.parseColor("#6D28D9")

    /** the stub's colour run (top → bottom) */
    fun setStub(topColor: Int, bottomColor: Int) {
        if (topColor == stubTop && bottomColor == stubBottom) return
        stubTop = topColor; stubBottom = bottomColor
        paintStub(); invalidateSelf()
    }

    private fun paintStub() {
        val b = bounds
        stubPaint.shader = LinearGradient(0f, b.top.toFloat(), 0f, b.bottom.toFloat(), stubTop, stubBottom, Shader.TileMode.CLAMP)
        val cx = (tearX + b.right) / 2f
        glow.shader = RadialGradient(cx, b.top.toFloat(), maxOf(1f, stub * u * .9f),
            intArrayOf(Color.argb(70, 255, 255, 255), Color.argb(0, 255, 255, 255)), null, Shader.TileMode.CLAMP)
    }

    override fun onBoundsChange(b: Rect) {
        super.onBoundsChange(b)
        if (b.width() <= 0 || b.height() <= 0) return
        val l = b.left.toFloat(); val t = b.top.toFloat(); val r = b.right.toFloat(); val bt = b.bottom.toFloat()
        tearX = r - stub * u
        val card = Path().apply { addRoundRect(RectF(l, t, r, bt), radius * u, radius * u, Path.Direction.CW) }
        val holes = Path().apply { addCircle(tearX, t, cut * u, Path.Direction.CW); addCircle(tearX, bt, cut * u, Path.Direction.CW) }
        shape.reset(); shape.op(card, holes, Path.Op.DIFFERENCE)
        val e = 1.3f * u / 2f
        val inner = Path().apply { addRoundRect(RectF(l + e, t + e, r - e, bt - e), radius * u - e, radius * u - e, Path.Direction.CW) }
        val holes2 = Path().apply { addCircle(tearX, t, cut * u + e, Path.Direction.CW); addCircle(tearX, bt, cut * u + e, Path.Direction.CW) }
        edge.reset(); edge.op(inner, holes2, Path.Op.DIFFERENCE)
        line.strokeWidth = 1.3f * u
        dash.strokeWidth = 1.6f * u
        dash.pathEffect = DashPathEffect(floatArrayOf(4f * u, 4f * u), 0f)
        // the white body: a whisper of lavender at the bottom so the white reads as paper, not a hole
        body.shader = LinearGradient(0f, t, 0f, bt, Color.WHITE, Color.parseColor("#FBF9FF"), Shader.TileMode.CLAMP)
        paintStub()
        makeShadow(b)
    }

    private fun makeShadow(b: Rect) {
        shadowPic?.recycle(); shadowPic = null
        val pad = shadowBlur * 2f * u
        val w = Math.ceil(b.width() + pad * 2.0).toInt(); val h = Math.ceil(b.height() + pad * 2.0).toInt()
        if (w <= 0 || h <= 0) return
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = shadowColor; maskFilter = BlurMaskFilter(shadowBlur * u, BlurMaskFilter.Blur.NORMAL) }
        val sc = Canvas(bmp)
        sc.translate(pad - b.left, pad - b.top + shadowY * u)
        sc.drawPath(shape, p)   // a software canvas, so the blur works on every phone
        shadowPic = bmp; shadowAt = pad
    }

    override fun draw(c: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        shadowPic?.let { c.drawBitmap(it, b.left - shadowAt, b.top - shadowAt, shadowDraw) }
        c.drawPath(shape, body)
        c.save()
        c.clipPath(shape)
        c.drawRect(tearX, b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), stubPaint)
        c.drawRect(tearX, b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), glow)
        c.restore()
        c.drawPath(edge, line)
        // the perforation, just inside the stub
        val x = tearX + 1.6f * u
        c.drawLine(x, b.top + (cut + 5f) * u, x, b.bottom - (cut + 5f) * u, dash)
    }

    override fun setAlpha(alpha: Int) { body.alpha = alpha; shadowDraw.alpha = alpha }
    override fun setColorFilter(cf: ColorFilter?) { body.colorFilter = cf }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
