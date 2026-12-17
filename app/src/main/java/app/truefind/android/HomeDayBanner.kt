package app.truefind.android

import android.content.Context
import android.graphics.*
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import java.util.Calendar

/** The device's local time. Only the Home banner changes; room and user data stay separate. */
internal enum class HomeDayBanner(
    val title: String, val art: Int, val left: Int, val right: Int, val subtitle: String?
) {
    MORNING("First Light", R.drawable.tf_home_morning, 0xFF7145D1.toInt(), 0xFF7F41CD.toInt(), null),
    DAYTIME("Daytime Talks", R.drawable.tf_home_daytime, 0xFF6539AB.toInt(), 0xFFA422D1.toInt(), "Drop in for a chat"),
    AFTERNOON("Golden Hour", R.drawable.tf_home_afternoon, 0xFFAA1668.toInt(), 0xFFB53766.toInt(), null),
    EVENING("Late Night Talks", R.drawable.tf_home_evening, 0xFF6337AA.toInt(), 0xFFB32AD5.toInt(), "Slow, easy talks for night owls");

    companion object {
        fun atHour(hour: Int): HomeDayBanner = when (hour) {
            in 5..7 -> MORNING
            in 8..15 -> DAYTIME
            in 16..17 -> AFTERNOON
            else -> EVENING
        }
        fun now(): HomeDayBanner = atHour(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
    }
}

/** Original, unmodified art at its natural aspect ratio. Blend only the edges into the avatar strip. */
internal class HomeDayArt(context: Context, private val theme: HomeDayBanner) : Drawable() {
    private val original = (context.resources.getDrawable(theme.art, context.theme) as BitmapDrawable).bitmap
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var composed: Bitmap? = null

    override fun onBoundsChange(bounds: Rect) { super.onBoundsChange(bounds); composed = null }
    override fun draw(canvas: Canvas) {
        val w = bounds.width()
        val h = bounds.height()
        if (w <= 0 || h <= 0) return
        val bitmap = composed ?: compose(w, h).also { composed = it }
        canvas.drawBitmap(bitmap, null, bounds, paint)
    }
    private fun compose(w: Int, h: Int): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        p.shader = LinearGradient(0f, 0f, w.toFloat(), h * .72f, theme.left, theme.right, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = null
        // Fit into the upper 60% without stretching. The narrow fade is over the parapet,
        // so the couple stays visible and the scrolling avatars remain on clean color.
        // The approved evening reference contains sample text, names and badges.
        // Use only its scenic upper-right portion; the real heading, live count and
        // scrolling live profiles are drawn by HomeLounges, never baked into the background.
        val src = when (theme) {
            HomeDayBanner.EVENING -> Rect(original.width * 1000 / 2048, 0, original.width, original.height * 670 / 1152)
            // The supplied 1080×693 Daytime reference is a complete mock-up. Its
            // scenic portion has no headings, sample portraits, names or LIVE badges.
            HomeDayBanner.DAYTIME -> Rect(original.width * 430 / 1080, 0, original.width, original.height * 415 / 693)
            else -> Rect(0, 0, original.width, original.height)
        }
        val scale = minOf(w.toFloat() / original.width, h * .60f / src.height())
        val dw = src.width() * scale
        val dh = src.height() * scale
        val x = w - dw
        val layer = c.saveLayer(0f, 0f, w.toFloat(), dh, null)
        c.drawBitmap(original, src, RectF(x, 0f, w.toFloat(), dh), p)
        p.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        // Only feather the left edge when the natural aspect ratio leaves room on the left.
        if (x > 1f) {
            p.shader = LinearGradient(x, 0f, x + dw * .19f, 0f, Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w.toFloat(), dh, p)
        }
        p.shader = LinearGradient(0f, dh * .78f, 0f, dh, Color.BLACK, Color.TRANSPARENT, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), dh, p)
        c.restoreToCount(layer)
        return bmp
    }
    override fun setAlpha(alpha: Int) { paint.alpha = alpha; invalidateSelf() }
    override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter; invalidateSelf() }
    @Suppress("DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
