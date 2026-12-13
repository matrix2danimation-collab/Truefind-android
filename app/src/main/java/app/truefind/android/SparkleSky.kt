package app.truefind.android

import androidx.core.graphics.createBitmap
import androidx.core.graphics.withSave

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * Explore's page, design "2 · Sparkle Night" (owner, 4 Dec 2026): a light lavender page; since 8 Dec 2026 (owner) with
 * small "TF" doodles in soft purple, pink and yellow (before: four-point sparkles and dots). It stands still behind the moving bubbles.
 * One tile (360 × 420 dp) is drawn once and then repeated, so each frame only copies a picture (no shapes drawn
 * per frame: the feed stays as smooth as before).
 */
object SparkleSky {
    /** the page colour */
    val BG: Int = Ui.c("#F1EEFF")
    private val PURPLE = Ui.c("#C9BCFF")
    private val PINK = Ui.c("#FFC6DA")
    private val YELLOW = Ui.c("#FFE08A")

    // 8 Dec 2026 (owner): the sparkles and dots replaced by small "TF" doodles — little hand-drawn-looking letters,
    // tilted this way and that, in soft purple / pink / yellow, scattered over the tile; light, so the cards stay in front
    /** TF doodles in the tile: x, y (dp, the middle), size (sp-like dp), tilt (°) and colour */
    private val TFS = listOf(
        floatArrayOf(36f, 52f, 15f, -14f) to PURPLE, floatArrayOf(196f, 30f, 11f, 10f) to PINK, floatArrayOf(320f, 96f, 16f, 16f) to PURPLE,
        floatArrayOf(110f, 150f, 12f, 8f) to YELLOW, floatArrayOf(262f, 196f, 13f, -10f) to PINK, floatArrayOf(28f, 250f, 12f, 12f) to PINK,
        floatArrayOf(176f, 286f, 16f, -16f) to PURPLE, floatArrayOf(330f, 300f, 11f, 6f) to YELLOW, floatArrayOf(84f, 372f, 14f, -8f) to PURPLE,
        floatArrayOf(250f, 386f, 12f, 14f) to PINK, floatArrayOf(150f, 220f, 10f, 0f) to PURPLE, floatArrayOf(300f, 20f, 10f, -6f) to YELLOW,
    )

    /** draws one small "TF" doodle (outlined letters, like a pen doodle) with its middle at (x, y) */
    fun tf(c: Canvas, x: Float, y: Float, size: Float, tilt: Float, color: Int, alpha: Int = 255) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Ui.black
            textSize = size
            textAlign = Paint.Align.CENTER
            style = Paint.Style.STROKE
            strokeWidth = size * 0.09f
            strokeJoin = Paint.Join.ROUND
            this.color = color
            this.alpha = alpha
        }
        c.withSave {
        c.translate(x, y)
        c.rotate(tilt)
        c.drawText("TF", 0f, size * 0.36f, p)
        }
    }

    private var tilePaint: Paint? = null

    private fun paint(): Paint {
        tilePaint?.let { return it }
        val w = Ui.dpi(360f); val h = Ui.dpi(420f)
        val tile = createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(tile)
        c.drawColor(BG)
        for ((v, col) in TFS) tf(c, Ui.dp(v[0]), Ui.dp(v[1]), Ui.dp(v[2]), v[3], col)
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

    /**
     * Explore's top box (owner, 8 Dec 2026): the flat deep purple box with small white "TF" doodles all over it, faint.
     * The doodles are drawn once into a tile and repeated; [corner] rounds the box's foot like before.
     */
    fun topBox(color: Int, corner: Float): Drawable {
        val w = Ui.dpi(132f); val h = Ui.dpi(66f)
        val tile = createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(tile)
        c.drawColor(color)
        val white = android.graphics.Color.WHITE
        val a = 46   // about 18% — seen, but quiet behind "Explore" and the wallet
        tf(c, Ui.dp(18f), Ui.dp(16f), Ui.dp(12f), -14f, white, a)
        tf(c, Ui.dp(70f), Ui.dp(40f), Ui.dp(10f), 12f, white, a)
        tf(c, Ui.dp(112f), Ui.dp(14f), Ui.dp(11f), 8f, white, a)
        tf(c, Ui.dp(40f), Ui.dp(56f), Ui.dp(9f), 6f, white, a)
        tf(c, Ui.dp(116f), Ui.dp(54f), Ui.dp(10f), -12f, white, a)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT) }
        val radii = floatArrayOf(0f, 0f, 0f, 0f, corner, corner, corner, corner)
        return object : Drawable() {
            private val path = android.graphics.Path()
            private val rect = android.graphics.RectF()
            override fun draw(canvas: Canvas) {
                rect.set(bounds)
                path.reset(); path.addRoundRect(rect, radii, android.graphics.Path.Direction.CW)
                canvas.drawPath(path, fill)
            }
            override fun getOutline(outline: android.graphics.Outline) {
                rect.set(bounds)
                path.reset(); path.addRoundRect(rect, radii, android.graphics.Path.Direction.CW)
                @Suppress("DEPRECATION")
                if (android.os.Build.VERSION.SDK_INT >= 30) outline.setPath(path) else outline.setConvexPath(path)
            }
            override fun setAlpha(alpha: Int) {}
            override fun setColorFilter(colorFilter: ColorFilter?) {}
            @Deprecated("Deprecated in Java")
            override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
        }
    }
}
