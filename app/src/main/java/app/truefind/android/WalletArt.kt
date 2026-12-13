package app.truefind.android

import androidx.core.graphics.withSave

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import androidx.core.graphics.PathParser

/**
 * The Wallet top's coin picture (owner's final design, 30 Nov): the 3D TF coin standing on two TF coins lying flat
 * (all three the same coin, the lying ones with the same edge as the standing one) and six white sparkles around them.
 * One ready-made picture (res/drawable-nodpi/wallet_header_coins.png, transparent background), shown whole in its box.
 */
class WalletHeaderCoins(ctx: Context) : View(ctx) {
    private val art: Bitmap? = try { BitmapFactory.decodeResource(resources, R.drawable.wallet_header_coins) } catch (e: Throwable) { null }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dst = RectF()

    init { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }

    override fun onDraw(c: Canvas) {
        val b = art ?: return
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f || b.width <= 0 || b.height <= 0) return
        // whole picture, as big as the box allows, never stretched
        val s = Math.min(w / b.width, h / b.height)
        val dw = b.width * s; val dh = b.height * s
        dst.set((w - dw) / 2f, (h - dh) / 2f, (w + dw) / 2f, (h + dh) / 2f)
        c.drawBitmap(b, null, dst, p)
    }
}

/** A filled icon (SVG path on a [box] × [box] grid), e.g. the phone and camera on the Wallet top's minute chips. */
class WFillIcon(ctx: Context, data: String, private val color: Int, private val box: Float = 24f) : View(ctx) {
    private val path: Path = try { PathParser.createPathFromPathData(data) } catch (e: Exception) { Path() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = this@WFillIcon.color; style = Paint.Style.FILL }
    init { importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onDraw(c: Canvas) {
        val s = Math.min(width, height) / box
        c.save(); c.translate((width - box * s) / 2f, (height - box * s) / 2f); c.scale(s, s); c.drawPath(path, p); c.restore()
    }

    companion object {
        const val PHONE = "M6.6 10.8a15.1 15.1 0 0 0 6.6 6.6l2.2-2.2a1 1 0 0 1 1-.25 11.4 11.4 0 0 0 3.6.57 1 1 0 0 1 1 1V20a1 1 0 0 1-1 1A17 17 0 0 1 3 4a1 1 0 0 1 1-1h3.5a1 1 0 0 1 1 1c0 1.25.2 2.45.57 3.57a1 1 0 0 1-.25 1z"
        /** a filled video camera */
        const val VIDEO = "M4 6h10a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2zM16 10l5-3.2v10.4L16 14z"
    }
}

/**
 * Holds the Wallet's Pay bar. A finger that starts on the bar and moves up or down scrolls the page (owner, 27 Nov:
 * with the bar showing, a swipe that began on it did not scroll); a plain tap still presses the bar / Pay button.
 */
class WPayDock(ctx: Context, private val target: () -> View?) : android.widget.FrameLayout(ctx) {
    private val slop = android.view.ViewConfiguration.get(ctx).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var dragging = false

    override fun onInterceptTouchEvent(e: android.view.MotionEvent): Boolean {
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> { downX = e.rawX; downY = e.rawY; dragging = false }
            android.view.MotionEvent.ACTION_MOVE -> {
                val dy = Math.abs(e.rawY - downY); val dx = Math.abs(e.rawX - downX)
                if (!dragging && dy > slop && dy > dx) {
                    dragging = true
                    // the page gets a finger-down where the finger started, then this move: it scrolls from here on
                    send(e, android.view.MotionEvent.ACTION_DOWN, downX, downY)
                    send(e, android.view.MotionEvent.ACTION_MOVE, e.rawX, e.rawY)
                }
            }
        }
        return dragging
    }

    override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
        if (!dragging) return false
        send(e, e.actionMasked.let { if (it == android.view.MotionEvent.ACTION_POINTER_UP || it == android.view.MotionEvent.ACTION_POINTER_DOWN) android.view.MotionEvent.ACTION_MOVE else it }, e.rawX, e.rawY)
        if (e.actionMasked == android.view.MotionEvent.ACTION_UP || e.actionMasked == android.view.MotionEvent.ACTION_CANCEL) dragging = false
        return true
    }

    private fun send(src: android.view.MotionEvent, action: Int, rawX: Float, rawY: Float) {
        val t = target() ?: return
        val loc = IntArray(2); t.getLocationOnScreen(loc)
        val ev = android.view.MotionEvent.obtain(src.downTime, src.eventTime, action, rawX - loc[0], rawY - loc[1], 0)
        t.dispatchTouchEvent(ev)
        ev.recycle()
    }
}

/** A bright band of light that runs once across the Pay bar when it appears (like payment apps' buttons). */
class WShine(private val radiusPx: Float) : android.graphics.drawable.Drawable() {
    var progress = -1f
        set(v) { field = v; invalidateSelf() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clip = Path()
    override fun draw(c: Canvas) {
        if (progress < 0f || progress > 1f) return
        val b = bounds
        val w = b.width().toFloat(); val h = b.height().toFloat()
        val band = w * 0.28f
        val x = b.left - band + (w + band * 2f) * progress
        clip.reset(); clip.addRoundRect(RectF(b), radiusPx, radiusPx, Path.Direction.CW)
        c.withSave { c.clipPath(clip)
        p.shader = android.graphics.LinearGradient(x - band / 2f, 0f, x + band / 2f, h * 0.35f,
            intArrayOf(Color.TRANSPARENT, Color.argb(95, 255, 255, 255), Color.TRANSPARENT), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(RectF(b), p)
        }
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
}
