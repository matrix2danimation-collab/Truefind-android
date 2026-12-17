package app.truefind.android

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import kotlin.math.max

/** Geometry uses one scale for x and y, even on devices with rounded reference pixels. */
internal object HomeActivityFit {
    internal data class Placement(val scale: Float, val left: Float, val top: Float, val artTop: Float)
    fun place(width: Float, height: Float, sourceWidth: Int, sourceHeight: Int,
              sourceTop: Int, sourceBottom: Int, sideInset: Int = 0): Placement {
        val artTop = height * 151f / 835f
        val y0 = sourceHeight * sourceTop / 2048f
        val y1 = sourceHeight * sourceBottom / 2048f
        // Fill the card below the native header, using a single aspect-preserving scale.
        // Constrain the crop to the illustration-only portion (no baked title or CTA).
        // The Games poster arrives with a white printed frame. Exclude that frame without
        // stretching the remaining illustration or changing the original resource.
        val x0 = sourceWidth * sideInset / 1152f
        val usableWidth = sourceWidth - 2f * x0
        val scale = max(width / usableWidth, (height - artTop) / (y1 - y0))
        return Placement(scale, (width - sourceWidth * scale) / 2f, artTop - y0 * scale, artTop)
    }
}

/**
 * Draw the original, density-independent 1152 x 2048 WebP using its own proportions.
 * The shorter 4:5 carousel displays a deliberate portrait crop, not a squeezed bitmap.
 * No resized/encoded file is made. The original pixels are filtered only when displayed.
 */
internal class HomeActivityArtwork(
    ctx: Context, image: Int, private val sourceTop: Int, private val sourceBottom: Int,
    private val topColor: Int, private val baseColor: Int, private val sideInset: Int = 0
) : View(ctx) {
    private val bitmap = BitmapFactory.decodeResource(resources, image, BitmapFactory.Options().apply {
        inScaled = false
        inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
    })
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    private val target = RectF()
    private var artTop = 0f
    private var fadeEnd = 0f
    private var backdrop: LinearGradient? = null
    private var fade: LinearGradient? = null

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0 || bitmap == null) return
        val p = HomeActivityFit.place(w.toFloat(), h.toFloat(), bitmap.width, bitmap.height, sourceTop, sourceBottom, sideInset)
        artTop = p.artTop
        target.set(p.left, p.top, p.left + bitmap.width * p.scale, p.top + bitmap.height * p.scale)
        backdrop = LinearGradient(0f, 0f, 0f, artTop, topColor, baseColor, Shader.TileMode.CLAMP)
        fadeEnd = artTop + h * 36f / 835f
        fade = LinearGradient(0f, artTop, 0f, fadeEnd, baseColor, baseColor and 0x00FFFFFF, Shader.TileMode.CLAMP)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        paint.shader = backdrop
        paint.color = baseColor
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.shader = null
        if (bitmap == null || target.isEmpty) return
        val saved = canvas.save()
        canvas.clipRect(0f, artTop, width.toFloat(), height.toFloat())
        paint.color = android.graphics.Color.WHITE
        canvas.drawBitmap(bitmap, null, target, paint)
        canvas.restoreToCount(saved)
        // A short color fade hides the join with the native header, never stretching an edge.
        paint.shader = fade
        canvas.drawRect(0f, artTop, width.toFloat(), fadeEnd, paint)
        paint.shader = null
    }
}
