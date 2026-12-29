package app.truefind.android

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.RippleDrawable
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import java.util.WeakHashMap

/** a page or a drawing that knows itself what goes on behind the phone's clock over it */
internal interface UnderClock {
    /** (null: look at what lies on it as on any other page) */
    fun clockStrip(): Drawable?
    /** its colour in one word: a light one takes a dark clock */
    val clockTone: Int get() = ClockStrip.PURPLE
}

/**
 * What stands right under the phone's clock (owner, 30 Dec 2026, his pick 10 A): the strip behind the clock is the page's own —
 * white over a white page (dark clock), purple over the purple stage, dark over a camera or a live room, dimmed under a
 * pop-up. (Until then it was navy #0B1A45 on every page.) Nothing has to tell it: it looks at the views themselves, only the
 * big ones (pages, the shade behind a pop-up), from the top one down until nothing shows through any more. No picture of the
 * screen is taken, so it costs next to nothing.
 */
internal class ClockStrip(private val root: ViewGroup, private val show: (Drawable?, Int) -> Unit) {
    private var r = 0f; private var g = 0f; private var b = 0f; private var left = 1f
    private var own: Drawable? = null; private var ownBy: UnderClock? = null
    private var last = Int.MIN_VALUE; private var lastBy: UnderClock? = null
    private var minW = 0f; private var minH = 0f
    private var at = 0L
    private var waiting = false
    private val again = Runnable { waiting = false; look() }

    /** before each frame: looks at most every 40 ms, and once more after the last frame */
    fun frame() {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - at >= 40) look() else if (!waiting) { waiting = true; root.postDelayed(again, 60) }
    }
    fun forget() { last = Int.MIN_VALUE; lastBy = null }
    fun stop() { root.removeCallbacks(again) }

    fun look() {
        at = android.os.SystemClock.uptimeMillis()
        if (root.width == 0) return
        minW = root.width * .9f; minH = root.height * .2f
        r = 0f; g = 0f; b = 0f; left = 1f; own = null; ownBy = null
        inside(root, Ui.dp(3f), root.paddingTop + Ui.dp(3f), 1f)
        val by = ownBy
        if (by != null) { if (by !== lastBy) { lastBy = by; last = Int.MIN_VALUE; show(own, by.clockTone) }; return }
        if (left > 0f) put(Color.WHITE, 1f)
        val c = Color.rgb((r + .5f).toInt().coerceIn(0, 255), (g + .5f).toInt().coerceIn(0, 255), (b + .5f).toInt().coerceIn(0, 255))
        if (c == last && lastBy == null) return
        last = c; lastBy = null
        show(null, c)
    }

    private fun put(c: Int, alpha: Float) {
        val a = Color.alpha(c) / 255f * alpha * left
        r += Color.red(c) * a; g += Color.green(c) * a; b += Color.blue(c) * a; left -= a
        if (left < .01f) left = 0f
    }

    private fun inside(p: ViewGroup, x: Float, y: Float, alpha: Float) {
        val n = p.childCount
        // the big children over this point, the one drawn last first (mostly one: no list is made)
        var one: View? = null; var more: ArrayList<View>? = null
        for (i in n - 1 downTo 0) {
            val v = p.getChildAt(i) ?: continue
            if (v.visibility != View.VISIBLE || v.alpha < .02f || v.width < minW || v.height < minH) continue
            val vx = x + p.scrollX - v.x; val vy = y + p.scrollY - v.y
            if (vx < 0f || vy < 0f || vx >= v.width || vy >= v.height) continue
            if (one == null) one = v else (more ?: ArrayList<View>().also { it.add(one); more = it }).add(v)
        }
        val list = more
        if (list == null) { one?.let { over(it, x + p.scrollX - it.x, y + p.scrollY - it.y, alpha) }; return }
        list.sortWith { a, b2 -> b2.z.compareTo(a.z) }   // (a stable sort: equal ones stay as they are drawn)
        for (v in list) { over(v, x + p.scrollX - v.x, y + p.scrollY - v.y, alpha); if (left <= 0f || ownBy != null) return }
    }

    private fun over(v: View, x: Float, y: Float, alpha: Float) {
        val a = alpha * v.alpha
        if (v is ViewGroup && v is UnderClock && known(v, a)) return
        if (v is ViewGroup) { inside(v, x, y, a); if (left <= 0f || ownBy != null) return }
        val bg = v.background
        val mine = v as? UnderClock ?: bg as? UnderClock
        if (mine != null && known(mine, a)) return
        if (v is TextureView || v is SurfaceView) { put(DARK, a); return }
        when (bg) {
            null, is RippleDrawable -> {}
            is ColorDrawable -> put(bg.color, a * bg.alpha / 255f)
            else -> put(top(bg, v), a)
        }
    }

    /** alone on top: its own drawing; seen through a shade: its colour under that shade */
    private fun known(by: UnderClock, a: Float): Boolean {
        val d = by.clockStrip() ?: return false
        if (left > .98f && a > .98f) { ownBy = by; own = d } else put(by.clockTone, a)
        return true
    }

    /** the colour at the top left of a drawn background, taken once */
    private val tops = WeakHashMap<Drawable, Int>()
    private fun top(d: Drawable, v: View): Int = tops.getOrPut(d) {
        val one = createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        try {
            val c = Canvas(one); val old = d.copyBounds()
            if (old.isEmpty) d.setBounds(0, 0, v.width, v.height)
            c.translate(-Ui.dp(3f), -Ui.dp(3f)); d.draw(c)
            if (old.isEmpty) d.bounds = old
        } catch (e: Throwable) { return@getOrPut Color.TRANSPARENT }
        one.getPixel(0, 0).also { one.recycle() }
    }

    companion object {
        val DARK = Ui.c("#0F0F14")
        val PURPLE = Ui.c("#3A1BB8")
        /** a light strip takes a dark clock */
        fun light(c: Int): Boolean = ColorUtils.calculateLuminance(c) > .38
    }
}

/** the sign-up pages' purple stage, going on behind the clock: the top row of its own colours, with the light beam in it */
internal class StageTop : Drawable() {
    private val fill = Paint(); private val beam = Path()
    private val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; alpha = 23 }
    override fun onBoundsChange(b: android.graphics.Rect) {
        val w = b.width().toFloat(); val h = b.height().toFloat()
        fill.shader = LinearGradient(0f, 0f, w, 0f, Ui.c("#2B0F9A"), Ui.c("#5A2FE8"), Shader.TileMode.CLAMP)
        beam.reset(); beam.moveTo(.524f * w, 0f); beam.lineTo(.676f * w, 0f); beam.lineTo(.595f * w, h); beam.lineTo(.438f * w, h); beam.close()
    }
    override fun draw(c: Canvas) { c.drawRect(bounds, fill); c.drawPath(beam, white) }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.OPAQUE
}
