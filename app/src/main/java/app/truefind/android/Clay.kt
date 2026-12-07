package app.truefind.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.View

/**
 * "Pastel Clay" (owner, 8 Dec 2026: design 5 of his 10 Home lounge designs): a soft pastel box (a diagonal colour run),
 * a thin white light along its top edge like soft clay, and a wide soft coloured shadow under it. The shadow is drawn
 * outside the box, so its parents must not clip it. Sizes in dp × [u].
 */
class ClayBox(
    private val u: Float,
    private val radius: Float,
    private val from: Int,
    private val to: Int,
    private val shadowColor: Int,
    private val shadowY: Float = 9f,
    private val shadowBlur: Float = 12f,
) : Drawable() {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val r = RectF()
    private var shadowPic: Bitmap? = null
    private var shadowAt = 0f
    private val shadowDraw = Paint(Paint.FILTER_BITMAP_FLAG)

    override fun onBoundsChange(b: Rect) {
        super.onBoundsChange(b)
        if (b.width() <= 0 || b.height() <= 0) return
        fill.shader = LinearGradient(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), from, to, Shader.TileMode.CLAMP)
        rim.strokeWidth = 1.6f * u
        rim.shader = LinearGradient(0f, b.top.toFloat(), 0f, b.top + b.height() * .55f,
            Color.argb(235, 255, 255, 255), Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP)
        shadowPic?.recycle(); shadowPic = null
        val pad = shadowBlur * 2f * u
        val w = Math.ceil(b.width() + pad * 2.0).toInt(); val h = Math.ceil(b.height() + pad * 2.0).toInt()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = shadowColor; maskFilter = BlurMaskFilter(shadowBlur * u, BlurMaskFilter.Blur.NORMAL) }
        val c = Canvas(bmp)
        // a little narrower than the box, so the shadow pools under it like a soft object on a table
        c.drawRoundRect(RectF(pad + 6f * u, pad + shadowY * u, pad + b.width() - 6f * u, pad + b.height() + shadowY * u - 2f * u), radius * u, radius * u, p)
        shadowPic = bmp; shadowAt = pad
    }

    override fun draw(c: Canvas) {
        val b = bounds
        if (b.width() <= 0 || b.height() <= 0) return
        shadowPic?.let { c.drawBitmap(it, b.left - shadowAt, b.top - shadowAt, shadowDraw) }
        r.set(b)
        c.drawRoundRect(r, radius * u, radius * u, fill)
        val e = rim.strokeWidth / 2f
        r.inset(e, e)
        c.drawRoundRect(r, radius * u - e, radius * u - e, rim)
    }

    override fun setAlpha(alpha: Int) { fill.alpha = alpha; shadowDraw.alpha = alpha }
    override fun setColorFilter(cf: ColorFilter?) { fill.colorFilter = cf }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/** A puffy clay bubble: a diagonal colour run, a soft white light at its top-left and a deeper tone at its bottom-right. */
class ClayBubble(ctx: Context, private val from: Int, private val to: Int) : View(ctx) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val light = Paint(Paint.ANTI_ALIAS_FLAG)
    private val deep = Paint(Paint.ANTI_ALIAS_FLAG)
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        val s = minOf(w, h).toFloat()
        fill.shader = LinearGradient(0f, 0f, s, s, from, to, Shader.TileMode.CLAMP)
        light.shader = RadialGradient(s * .32f, s * .26f, s * .46f, Color.argb(170, 255, 255, 255), Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP)
        deep.shader = RadialGradient(s * .78f, s * .82f, s * .55f, Color.argb(60, 40, 0, 60), Color.argb(0, 40, 0, 60), Shader.TileMode.CLAMP)
    }
    override fun onDraw(c: Canvas) {
        val s = minOf(width, height) / 2f
        c.drawCircle(s, s, s, fill)
        c.drawCircle(s, s, s, deep)
        c.drawCircle(s, s, s, light)
    }
}
