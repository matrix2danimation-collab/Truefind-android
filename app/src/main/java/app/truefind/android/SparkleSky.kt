package app.truefind.android

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.drawable.Drawable
import androidx.core.graphics.PathParser

/**
 * Explore's page, design "2 · Sparkle Night" (owner, 4 Dec 2026): a light lavender page with small four-point
 * sparkles and dots in soft purple, pink and yellow. It stands still behind the moving bubbles.
 * One tile (360 × 420 dp) is drawn once and then repeated, so each frame only copies a picture (no shapes drawn
 * per frame: the feed stays as smooth as before).
 */
object SparkleSky {
    /** the page colour */
    val BG: Int = Ui.c("#F1EEFF")
    private val PURPLE = Ui.c("#C9BCFF")
    private val PINK = Ui.c("#FFC6DA")
    private val YELLOW = Ui.c("#FFE08A")

    /** sparkles in the tile: x, y, size (dp) and colour */
    private val STARS = listOf(
        floatArrayOf(30f, 60f, 18f) to PURPLE, floatArrayOf(318f, 110f, 22f) to PINK, floatArrayOf(170f, 300f, 14f) to YELLOW,
        floatArrayOf(55f, 384f, 20f) to PURPLE, floatArrayOf(300f, 352f, 16f) to PINK, floatArrayOf(110f, 196f, 10f) to YELLOW,
        floatArrayOf(244f, 34f, 12f) to PURPLE, floatArrayOf(330f, 244f, 12f) to YELLOW,
    )
    /** dots in the tile: x, y (dp) and colour */
    private val DOTS = listOf(
        floatArrayOf(92f, 122f) to PINK, floatArrayOf(240f, 262f) to YELLOW, floatArrayOf(20f, 282f) to PURPLE,
        floatArrayOf(292f, 404f) to PINK, floatArrayOf(150f, 410f) to PURPLE, floatArrayOf(346f, 30f) to PINK,
    )
    private val star: Path = PathParser.createPathFromPathData("M12 1c1 6 4 9 11 11-7 2-10 5-11 11-1-6-4-9-11-11 7-2 10-5 11-11z")

    private var tilePaint: Paint? = null

    private fun paint(): Paint {
        tilePaint?.let { return it }
        val w = Ui.dpi(360f); val h = Ui.dpi(420f)
        val tile = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(tile)
        c.drawColor(BG)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for ((v, col) in STARS) {
            val s = Ui.dp(v[2])
            c.save()
            c.translate(Ui.dp(v[0]), Ui.dp(v[1]))
            c.scale(s / 24f, s / 24f)
            p.color = col
            c.drawPath(star, p)
            c.restore()
        }
        val r = Ui.dp(3.5f)
        for ((v, col) in DOTS) { p.color = col; c.drawCircle(Ui.dp(v[0]), Ui.dp(v[1]), r, p) }
        tile.setHasAlpha(false)
        val made = Paint(Paint.FILTER_BITMAP_FLAG).apply { shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT) }
        tilePaint = made
        return made
    }

    /** the page as a background (Explore's own background and the feed's still wallpaper) */
    fun page(): Drawable = object : Drawable() {
        override fun draw(canvas: Canvas) {
            val b = bounds
            canvas.drawRect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(), paint())
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(colorFilter: ColorFilter?) {}
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.OPAQUE
    }
}
