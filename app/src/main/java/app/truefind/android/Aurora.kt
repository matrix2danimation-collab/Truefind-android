package app.truefind.android

import androidx.core.graphics.createBitmap
import androidx.core.graphics.toColorInt
import androidx.core.graphics.withSave

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * "Aurora Glass" (owner, 8 Dec 2026: design 1 of his 10 Home lounge designs, for the Video Lounge box): a diagonal
 * colour run — deep violet → violet → magenta (a game room: deep pink → pink → orange) — with two soft blurred lights
 * like northern lights (cyan at the top right, pink at the bottom left; a game room gold and violet) and a glass sheen
 * over the top half. Drawn once into a picture when its size is known. Sizes in dp × [u]; [radius] 0 = square edges.
 */
class AuroraBox(private val u: Float, private val radius: Float, private val game: Boolean) : Drawable() {
    private var pic: Bitmap? = null
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val clip = Path()

    override fun onBoundsChange(b: Rect) {
        super.onBoundsChange(b)
        pic?.recycle(); pic = null
        val w = b.width(); val h = b.height()
        if (w <= 0 || h <= 0) return
        val bmp = createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val fw = w.toFloat(); val fh = h.toFloat()
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val run = if (game) intArrayOf("#E11D74".toColorInt(), "#FF3CA4".toColorInt(), "#FB923C".toColorInt())
            else intArrayOf("#4C1D95".toColorInt(), "#7C3AED".toColorInt(), "#C026D3".toColorInt())
        p.shader = LinearGradient(0f, 0f, fw, fh, run, null, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, fw, fh, p)
        // the two soft lights (a software canvas, so the blur works on every phone)
        p.shader = null
        p.maskFilter = BlurMaskFilter(50f * u, BlurMaskFilter.Blur.NORMAL)
        p.color = if (game) Color.argb(140, 253, 224, 71) else Color.argb(153, 34, 211, 238)
        c.drawCircle(fw - 35f * u, 25f * u, 95f * u, p)
        p.color = if (game) Color.argb(140, 168, 85, 247) else Color.argb(153, 244, 114, 182)
        c.drawOval(RectF(-50f * u, fh - 70f * u, 120f * u, fh + 80f * u), p)
        // the glass sheen over the top half
        p.maskFilter = null
        p.shader = LinearGradient(0f, 0f, 0f, fh * .5f, Color.argb(56, 255, 255, 255), Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, fw, fh * .5f, p)
        pic = bmp
        clip.reset()
        if (radius > 0f) clip.addRoundRect(RectF(b), radius * u, radius * u, Path.Direction.CW)
    }

    override fun draw(c: Canvas) {
        val bmp = pic ?: return
        val b = bounds
        if (radius > 0f) { c.withSave { c.clipPath(clip); c.drawBitmap(bmp, b.left.toFloat(), b.top.toFloat(), paint); } }
        else c.drawBitmap(bmp, b.left.toFloat(), b.top.toFloat(), paint)
    }

    override fun getOutline(outline: Outline) {
        if (radius > 0f) outline.setRoundRect(bounds, radius * u) else outline.setRect(bounds)
        outline.alpha = 1f
    }

    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(cf: ColorFilter?) { paint.colorFilter = cf }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}
