package app.truefind.android

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import androidx.core.graphics.createBitmap

/**
 * The app's avatars DOING something (owner, 30 Dec 2026: "अवतार मीनिंग वाले"): the unplugged cable of "No internet", the wrench,
 * the coins, the hourglass, the shield, the headset, the two dancers. assets/truefind/poses, cut out, read beside the page;
 * at most three are kept.
 */
internal object Poses {
    const val OFF = "off"; const val FIX = "fix"; const val OOPS = "oops"; const val UP = "up"
    const val COINS = "coins"; const val WAIT = "wait"; const val SHIELD = "shield"; const val HELP = "help"
    const val GIRL_DANCE = "gdance"; const val BOY_DANCE = "bdance"
    /** width ÷ height of each picture (a page has its size before the picture is read) */
    private val ratio = mapOf(OFF to 595f / 760, FIX to 671f / 747, OOPS to 758f / 760, UP to 502f / 760, COINS to 652f / 760, WAIT to 520f / 760,
        SHIELD to 547f / 760, HELP to 563f / 760, GIRL_DANCE to 543f / 900, BOY_DANCE to 548f / 900)
    fun wide(name: String): Float = ratio[name] ?: 1f
    val MINT = Ui.c("#D8F3E3")
    val ROSE = Ui.c("#FFE0EE")
    /** the soft shape's colour behind each: green behind the pink girl's friend, pink behind her */
    fun tone(name: String): Int = when (name) { FIX, OOPS, WAIT -> ROSE; else -> MINT }

    private val kept = object : LruCache<String, Bitmap>(3) {}
    private fun read(app: Context, name: String): Bitmap? = try { app.assets.open("truefind/poses/$name.webp").use { BitmapFactory.decodeStream(it) } } catch (e: Throwable) { null }
    fun load(ctx: Context, name: String, then: (Bitmap?) -> Unit) = made(ctx, name, then) { read(it, name) }

    /** the avatar standing in its soft shape: the shape's lower edge cuts the body, hair and hands may go past it ([w] px wide) */
    fun loadOpen(ctx: Context, name: String, w: Int, kind: Int, color: Int, then: (Bitmap?) -> Unit) = made(ctx, "$name|$w|$kind", then) { app ->
        read(app, name)?.let { b ->
            val s = w.toFloat(); val pad = Math.round(s * PAD)
            val out = createBitmap(w + pad * 2, w + pad * 2, Bitmap.Config.ARGB_8888)
            val c = Canvas(out); c.translate(pad.toFloat(), pad.toFloat())
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val shape = SoftShape.path(kind, s)
            p.color = color; c.drawPath(shape, p)
            val h = s * TALL; val bw = h * b.width / b.height; val y = s * .985f - h
            val l = c.saveLayer(-pad.toFloat(), -pad.toFloat(), s + pad, s + pad, null)
            c.drawBitmap(b, null, RectF((s - bw) / 2f, y, (s + bw) / 2f, y + h), p)
            val outside = Path().apply { addRect(-pad.toFloat(), s * .66f, s + pad, s + pad, Path.Direction.CW) }
            outside.op(shape, Path.Op.DIFFERENCE)
            p.color = Color.BLACK; p.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT); c.drawPath(outside, p)
            c.restoreToCount(l)
            b.recycle()
            out
        }
    }
    const val PAD = .16f
    private const val TALL = 1.1f

    private fun made(ctx: Context, key: String, then: (Bitmap?) -> Unit, make: (Context) -> Bitmap?) {
        kept.get(key)?.let { then(it); return }
        val app = ctx.applicationContext
        Api.async({ make(app) }) { b -> if (b != null) kept.put(key, b); then(b) }
    }
}

/** One avatar of [Poses], [highDp] high; it comes up a little when it is there. */
@SuppressLint("ViewConstructor")
internal class PoseView(ctx: Context, private val name: String, private val highDp: Float) : View(ctx) {
    private var bmp: Bitmap? = null
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dst = RectF()
    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        Poses.load(ctx, name) { b -> bmp = b; invalidate() }
    }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(Ui.dpi(highDp * Poses.wide(name)), Ui.dpi(highDp))
    override fun onDraw(c: Canvas) { val b = bmp ?: return; dst.set(0f, 0f, width.toFloat(), height.toFloat()); c.drawBitmap(b, null, dst, p) }
}

/** The avatar in its soft shape ([Poses.loadOpen]), [sizeDp] wide; hair and hands are drawn past the view's edge (clipChildren off). */
@SuppressLint("ViewConstructor")
internal class OpenPose(ctx: Context, name: String, private val sizeDp: Float, private val kind: Int = 1) : View(ctx) {
    private var bmp: Bitmap? = null
    private val tone = Poses.tone(name)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dst = RectF()
    private var wait: Path? = null
    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        Poses.loadOpen(ctx, name, minOf(Ui.dpi(sizeDp), 700), kind, tone) { b -> bmp = b; invalidate() }
    }
    override fun onMeasure(w: Int, h: Int) = Ui.dpi(sizeDp).let { setMeasuredDimension(it, it) }
    override fun onDraw(c: Canvas) {
        val b = bmp
        if (b == null) { p.color = tone; c.drawPath(wait ?: SoftShape.path(kind, width.toFloat()).also { wait = it }, p); return }
        val pad = width * Poses.PAD
        dst.set(-pad, -pad, width + pad, height + pad); c.drawBitmap(b, null, dst, p)
    }
}

/** The top of a white page: an avatar in its shape between two voice waves on the dotted line (the look of "Start earning"). */
internal object PoseHead {
    fun view(ctx: Context, name: String, size: Float): FrameLayout = FrameLayout(ctx).apply {
        clipChildren = false; clipToPadding = false
        val wide = resources.displayMetrics.widthPixels / Ui.density; val k = wide / 390f
        val y = size * .30f
        addView(DotLine(ctx, "M-6 104C50 24 90 14 150 44S300 4 400 74", Ui.c("#C9BEFF"), sx = k), FrameLayout.LayoutParams(Ui.dpi(wide), Ui.dpi(120f), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = Ui.dpi(y) })
        addView(TalkWave(ctx, floatArrayOf(8f, 16f, 28f, 40f, 24f, 34f, 18f, 10f), Ui.c("#B9A8FF"), 3.2f, 4.4f, 1f), FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply { topMargin = Ui.dpi(y + 34f) })
        addView(TalkWave(ctx, floatArrayOf(9f, 18f, 34f, 22f, 38f, 26f, 14f, 8f), Ui.c("#7FD9B4"), 3.2f, 4.4f, 1f), FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply { topMargin = Ui.dpi(y + 50f) })
        addView(OpenPose(ctx, name, size), FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = Ui.dpi(size * .13f) })
        minimumHeight = Ui.dpi(size * 1.13f + 4f)
    }
}

/** a soft round patch of colour ([SoftShape]) */
internal class SoftPatch(color: Int, private val kind: Int) : android.graphics.drawable.Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
    private var path: Path? = null
    override fun onBoundsChange(b: android.graphics.Rect) { path = SoftShape.path(kind, b.width().toFloat()).apply { offset(b.left.toFloat(), b.top.toFloat()) } }
    override fun draw(c: Canvas) { path?.let { c.drawPath(it, p) } }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}

/** soft beams and small stars behind the dancer on the pink card (still) */
internal class PartyLight(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val beams = Path(); private val stars = Path()
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onSizeChanged(w0: Int, h0: Int, ow: Int, oh: Int) {
        val w = w0.toFloat(); val h = h0.toFloat(); beams.reset(); stars.reset()
        for (x in floatArrayOf(.12f, .5f, .88f)) { beams.moveTo(w * x, -h * .1f); beams.lineTo(w * (x * .7f + .15f) - w * .13f, h * 1.05f); beams.lineTo(w * (x * .7f + .15f) + w * .13f, h * 1.05f); beams.close() }
        val m = android.graphics.Matrix()
        for (s in arrayOf(floatArrayOf(.86f, .16f, 1.05f), floatArrayOf(.93f, .5f, .7f), floatArrayOf(.1f, .62f, .85f), floatArrayOf(.16f, .36f, .55f), floatArrayOf(.8f, .78f, .6f))) {
            m.setScale(Ui.dp(s[2]), Ui.dp(s[2])); m.postTranslate(s[0] * w, s[1] * h)
            stars.addPath(androidx.core.graphics.PathParser.createPathFromPathData("M0-10C1.2-3 3-1.2 10 0C3 1.2 1.2 3 0 10C-1.2 3-3 1.2-10 0C-3-1.2-1.2-3 0-10Z").apply { transform(m) })
        }
    }
    override fun onDraw(c: Canvas) { p.alpha = 20; c.drawPath(beams, p); p.alpha = 235; c.drawPath(stars, p) }
}
