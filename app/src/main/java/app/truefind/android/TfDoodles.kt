package app.truefind.android

import androidx.core.graphics.createBitmap
import androidx.core.graphics.withSave

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * Home's page background (owner, 8 Dec 2026: "पीछे डूडल्स ऐड कर दो, छोटे छोटे एकदम इकट्ठे हुए… TF साथ में छोटा छोटा
 * बैकग्राउंड में पूरे को भर दो"): the lavender page with tiny "TF" marks packed close over all of it — the two letters
 * together, nothing between them, in a faint purple so the cards and words on top stay the first thing seen.
 * One small tile is drawn once and repeated (cheap: no drawing per mark, nothing moves).
 */
class TfDoodles(private val page: Int, z: Float) : Drawable() {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val tile: Bitmap

    init {
        // a tile of two rows: the second row sits half a step over, so the marks lie like bricks, close together
        val stepX = 36f * z; val stepY = 25f * z
        val w = Math.round(stepX * 2); val h = Math.round(stepY * 2)
        tile = createBitmap(w.coerceAtLeast(2), h.coerceAtLeast(2), Bitmap.Config.ARGB_8888)
        val c = Canvas(tile)
        c.drawColor(page)
        val ink = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            color = Color.argb(48, 108, 60, 233)   // the app's purple, very faint
            textSize = 12f * z   // (owner, 8 Dec 2026: 8.5 was too small — a little bigger)
            typeface = Ui.black
            textAlign = Paint.Align.CENTER
            letterSpacing = -.02f
        }
        val base = -(ink.ascent() + ink.descent()) / 2f
        fun mark(x: Float, y: Float) {
            c.withSave { c.rotate(-14f, x, y); c.drawText("TF", x, y + base, ink); }
        }
        // row 1 at the tile's quarter lines; row 2 half a step over (marks cut by the tile's edge are drawn on both sides)
        for (ox in floatArrayOf(-w.toFloat(), 0f, w.toFloat())) for (oy in floatArrayOf(-h.toFloat(), 0f, h.toFloat())) {
            mark(ox + stepX * .5f, oy + stepY * .5f); mark(ox + stepX * 1.5f, oy + stepY * .5f)
            mark(ox + stepX * 1f, oy + stepY * 1.5f); mark(ox + stepX * 2f, oy + stepY * 1.5f)
        }
        paint.shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    override fun draw(c: Canvas) { c.drawRect(bounds, paint) }
    override fun setAlpha(alpha: Int) { paint.alpha = alpha }
    override fun setColorFilter(cf: ColorFilter?) { paint.colorFilter = cf }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}
