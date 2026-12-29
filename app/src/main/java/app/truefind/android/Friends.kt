package app.truefind.android

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.util.LruCache
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.graphics.PathParser
import androidx.core.graphics.createBitmap
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The soft round shapes behind the open faces (the first page's look; owner, 28 Dec 2026): a circle with a little of two
 * and of three corners in it, drawn in a box of 100.
 */
internal object SoftShape {
    private val kinds = arrayOf(
        floatArrayOf(2.6f, 20f, 3.6f, 200f), floatArrayOf(3.2f, 140f, 3.4f, 80f), floatArrayOf(3.4f, 70f, 3.0f, 300f),
        floatArrayOf(3.0f, 250f, 3.2f, 20f), floatArrayOf(2.8f, 320f, 3.6f, 140f), floatArrayOf(3.3f, 180f, 3.1f, 260f))
    val count: Int get() = kinds.size

    fun path(kind: Int, size: Float): Path {
        val k = kinds[Math.floorMod(kind, kinds.size)]
        val n = 24
        val xs = FloatArray(n); val ys = FloatArray(n)
        for (i in 0 until n) {
            val a = 2 * PI * i / n
            val r = 47.0 + k[0] * cos(2 * a + Math.toRadians(k[1].toDouble())) + k[2] * cos(3 * a + Math.toRadians(k[3].toDouble()))
            xs[i] = ((50 + r * cos(a)) * size / 100).toFloat(); ys[i] = ((50 + r * sin(a)) * size / 100).toFloat()
        }
        val p = Path()
        p.moveTo(xs[0], ys[0])
        for (i in 0 until n) {
            val a = (i + n - 1) % n; val c = (i + 1) % n; val d = (i + 2) % n
            p.cubicTo(xs[i] + (xs[c] - xs[a]) / 6f, ys[i] + (ys[c] - ys[a]) / 6f, xs[c] - (xs[d] - xs[i]) / 6f, ys[c] - (ys[d] - ys[i]) / 6f, xs[c], ys[c])
        }
        p.close()
        return p
    }
}

/**
 * The app's twelve 3D friends, big and cut out: on their soft shape ([open]: the profile card, Go Online, "Call ended") or
 * standing alone ([stand]: the call pages' purple stage). A member's own photo is laid into the same soft shape. Everything
 * is put together once, away from the screen's thread, and kept.
 */
internal object Friend {
    /** the room round a face in its picture (hair over the shape, the shadow), as a part of its size */
    const val PAD = .30f
    private class Look(val color: Int, val kind: Int, val big: Int = 0)
    // (each friend's own colour, the same as on Explore and the first page)
    private val looks = mapOf(
        "Sneha" to Look(Ui.c("#A9C4FF"), 0, R.drawable.tf_live_sing), "Nisha" to Look(Ui.c("#86E8C8"), 3), "Arjun" to Look(Ui.c("#FFD3B5"), 4),
        "Kavya" to Look(Ui.c("#F3CDFA"), 5), "Ankit" to Look(Ui.c("#DCCBFF"), 2, R.drawable.tf_live_talk), "Priya" to Look(Ui.c("#FFD9B8"), 1, R.drawable.tf_live_dance),
        "Ishita" to Look(Ui.c("#FFE07A"), 0), "Meera" to Look(Ui.c("#FBC4D4"), 1), "Aarav" to Look(Ui.c("#CFE4FC"), 2),
        "Kabir" to Look(Ui.c("#7ADBD4"), 3), "Rohan" to Look(Ui.c("#FBB9DA"), 4), "Aman" to Look(Ui.c("#C8EDA9"), 5))

    /** the friend's name when [raw] is one of the app's own pictures; null for a member's own photo */
    fun nameOf(raw: String?): String? {
        if (raw.isNullOrEmpty()) return null
        val path = MemberPortraits.artwork(raw).removePrefix("asset:")
        if (!path.startsWith("truefind/avatars/")) return null
        return TrueFindArt.canonical(path.removePrefix("truefind/avatars/").substringBeforeLast('.'))
    }
    fun color(name: String?, key: String = ""): Int = if (AvatarMake.ok(name)) AvatarMake.back(name!!) else (looks[name] ?: looks.values.elementAt(Math.floorMod(key.hashCode(), looks.size))).color
    fun kind(name: String?, key: String = ""): Int = looks[name]?.kind ?: Math.floorMod(key.hashCode(), SoftShape.count)

    private val busts = object : LruCache<String, Bitmap>(9 * 1024 * 1024) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount }
    private val done = object : LruCache<String, Bitmap>(12 * 1024 * 1024) { override fun sizeOf(key: String, value: Bitmap) = value.byteCount }

    /** the friend alone, nothing behind it (worker thread) */
    private fun bust(ctx: Context, name: String): Bitmap? = if (AvatarMake.ok(name)) AvatarMake.bust(name, 720) else busts.get(name) ?: try {
        val l = looks.getValue(name)
        (if (l.big != 0) BitmapFactory.decodeResource(ctx.resources, l.big, BitmapFactory.Options().apply { inScaled = false })
        else ctx.assets.open("truefind/busts/$name.webp").use { BitmapFactory.decodeStream(it) })?.also { busts.put(name, it) }
    } catch (e: Throwable) { null }

    /** the same for the avatar page (worker thread; not to be recycled) */
    fun alone(ctx: Context, name: String): Bitmap? = bust(ctx, name)

    /** the picture [open] made before, if it is still kept */
    fun ready(raw: String, px: Int, kind: Int, color: Int): Bitmap? = done.get("$raw|${minOf(px, 640)}|$kind|$color")

    /** [raw] open on its soft shape, [px] wide without the room round it ([PAD]) */
    fun open(ctx: Context, raw: String, px: Int, kind: Int, color: Int, then: (Bitmap?) -> Unit) {
        val w = minOf(px, 640)
        val key = "$raw|$w|$kind|$color"
        done.get(key)?.let { then(it); return }
        if (raw.isBlank() || w <= 0) { then(null); return }
        val app = ctx.applicationContext
        val name = nameOf(raw)
        if (name != null) Api.async({ bust(app, name)?.let { compose(w, kind, color, it, null) }?.also { done.put(key, it) } }, then)
        else CallPics.round(app, raw, w) { sq ->
            // (a photo that can't be loaded: the app's default avatar in the same shape, not kept, so the photo is asked for again)
            Api.async({
                val pic = sq ?: createBitmap(w, w).also { DefaultAvatar.draw(Canvas(it), w.toFloat()) }
                compose(w, kind, color, null, pic).also { if (sq != null) done.put(key, it) }
            }, then)
        }
    }

    /** the friend standing alone, at most [px] high, with a soft shadow; the room round it is [STAND_PAD] of its height */
    const val STAND_PAD = .07f
    /** the picture [stand] made before, if it is still kept */
    fun standing(name: String, px: Int): Bitmap? = done.get("stand|$name|$px")
    fun stand(ctx: Context, name: String, px: Int, then: (Bitmap?) -> Unit) {
        val key = "stand|$name|$px"
        done.get(key)?.let { then(it); return }
        val app = ctx.applicationContext
        Api.async({
            bust(app, name)?.let { b ->
                val h = minOf(px, maxOf(b.height, 900)); val w = Math.round(h * b.width / b.height.toFloat()); val pad = Math.round(h * STAND_PAD)
                val one = createBitmap(w + pad * 2, h + pad * 2, Bitmap.Config.ARGB_8888)
                Canvas(one).drawBitmap(b, null, RectF(pad.toFloat(), pad.toFloat(), (pad + w).toFloat(), (pad + h).toFloat()), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
                shaded(one, h * .035f, h * .02f, Color.argb(88, 20, 5, 80))
            }?.also { done.put(key, it) }
        }, then)
    }

    /** a member's own avatar ([AvatarMake]) on its soft shape, [w] wide with [room] left round it (any thread) */
    fun made(code: String, w: Int, room: Int): Bitmap? = AvatarMake.bust(code)?.let { b ->
        val all = compose(w, Math.floorMod(code.hashCode(), SoftShape.count), AvatarMake.back(code), b, null)
        val cut = Math.round(w * PAD) - room
        Bitmap.createBitmap(all, cut, cut, w + room * 2, w + room * 2).also { if (it !== all) all.recycle() }
    }

    private fun compose(w: Int, kind: Int, color: Int, bust: Bitmap?, photo: Bitmap?): Bitmap {
        val pad = Math.round(w * PAD); val s = w + pad * 2; val f = w.toFloat()
        val out = createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.translate(pad.toFloat(), pad.toFloat())
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val shape = SoftShape.path(kind, f)
        p.color = if (bust != null) color else Color.WHITE
        c.drawPath(shape, p)
        val outside = Path().apply { addRect(-pad.toFloat(), if (bust != null) f * .58f else -pad.toFloat(), f + pad, f + pad, Path.Direction.CW) }
        if (bust != null) {
            // the shape's lower edge cuts the body, the hair may go past the shape's upper edge
            val fh = f * .985f; val fw = fh * bust.width / bust.height; val x = (f - fw) / 2f; val y = f * .985f - fh
            val l = c.saveLayer(-pad.toFloat(), -pad.toFloat(), f + pad, f + pad, null)
            c.drawBitmap(bust, null, RectF(x, y, x + fw, y + fh), p)
            outside.op(shape, Path.Op.DIFFERENCE)
            p.color = Color.BLACK; p.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
            c.drawPath(outside, p); p.xfermode = null
            c.restoreToCount(l)
        } else if (photo != null) {
            // a member's own photo: in the same shape, on a thin white edge
            val e = f * .028f
            val inner = SoftShape.path(kind, f - e * 2).apply { offset(e, e) }
            val l = c.saveLayer(-pad.toFloat(), -pad.toFloat(), f + pad, f + pad, null)
            c.drawBitmap(photo, null, RectF(0f, 0f, f, f), p)
            outside.op(inner, Path.Op.DIFFERENCE)
            p.color = Color.BLACK; p.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
            c.drawPath(outside, p); p.xfermode = null
            c.restoreToCount(l)
        }
        return shaded(out, f * .032f, f * .022f, Color.argb(48, 40, 30, 90))
    }

    /** the same picture with a soft shadow under it (made once, so nothing is blurred while the page moves) */
    private fun shaded(b: Bitmap, blur: Float, down: Float, color: Int): Bitmap {
        val at = IntArray(2)
        val a = b.extractAlpha(Paint().apply { maskFilter = BlurMaskFilter(maxOf(1f, blur), BlurMaskFilter.Blur.NORMAL) }, at)
        val out = createBitmap(b.width, b.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawBitmap(a, at[0].toFloat(), at[1] + down, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
        c.drawBitmap(b, 0f, 0f, null)
        a.recycle(); b.recycle()
        return out
    }
}

/**
 * One person's open face on its soft shape, [sizeDp] wide. The hair and the shadow are drawn past the view's own edge: its
 * parents let their children spill (clipChildren off).
 */
@SuppressLint("ViewConstructor")
internal class OpenFace(ctx: Context, private val sizeDp: Float) : View(ctx) {
    private var bmp: Bitmap? = null
    private var raw = "?"
    private var kind = 0
    private var color = One.TINT
    private var wait: Path? = null
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dst = RectF()

    /** [raws]: the person's picture (a friend of the app, or an own photo: its small copy first); [shape] / [tone]: another shape or colour */
    fun set(raws: List<String>, shape: Int = -1, tone: Int = 0) {
        val r = raws.firstOrNull { it.isNotBlank() }.orEmpty()
        val name = Friend.nameOf(r)
        val k = if (shape >= 0) shape else Friend.kind(name, r); val c = if (tone != 0) tone else Friend.color(name, r)
        if (r == raw && k == kind && c == color && (bmp != null || r.isEmpty())) return
        raw = r; kind = k; color = c; wait = null
        val px = Ui.dpi(sizeDp)
        bmp = Friend.ready(r, px, k, c)
        invalidate()
        if (bmp != null || r.isEmpty()) return
        Friend.open(context, r, px, k, c) { b -> if (raw == r && kind == k && color == c) { bmp = b; invalidate() } }
    }
    fun set(raw0: String?, shape: Int = -1, tone: Int = 0) = set(listOf(raw0.orEmpty()), shape, tone)

    /** the picture that shows now */
    val picture: Bitmap? get() = bmp
    override fun onMeasure(w: Int, h: Int) = Ui.dpi(sizeDp).let { setMeasuredDimension(it, it) }
    override fun onDraw(c: Canvas) {
        val b = bmp
        if (b != null) {
            val pad = width * Friend.PAD
            dst.set(-pad, -pad, width + pad, height + pad)
            c.drawBitmap(b, null, dst, p)
        } else {
            // its colour stands there at once, the face follows
            p.color = color
            val path = wait ?: SoftShape.path(kind, width.toFloat()).also { wait = it }
            c.drawPath(path, p)
            // no picture at all (not only "still coming"): a white head and shoulders, never a bare patch of colour
            if (raw.isEmpty()) {
                val w = width.toFloat(); val at = c.save()
                c.clipPath(path); p.color = Color.WHITE
                c.drawCircle(w * .5f, w * .42f, w * .155f, p)
                dst.set(w * .2f, w * .63f, w * .8f, w * 1.2f); c.drawOval(dst, p)
                c.restoreToCount(at)
            }
        }
    }
}

/** A light dotted line, as on the first page and Explore. [d]: its path in dp ([sx]: made wider or narrower with the phone). */
@SuppressLint("ViewConstructor")
internal class DotLine(ctx: Context, d: String, color: Int, thick: Float = 2.6f, gap: Float = 8f, sx: Float = 1f) : View(ctx) {
    private val pts: FloatArray
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; strokeCap = Paint.Cap.ROUND; strokeWidth = Ui.dp(thick) }
    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        val m = PathMeasure(PathParser.createPathFromPathData(d).apply { if (sx != 1f) transform(android.graphics.Matrix().apply { setScale(sx, 1f) }) }, false)
        val n = (m.length / gap).toInt() + 1
        val at = FloatArray(2)
        pts = FloatArray(n * 2)
        for (i in 0 until n) { m.getPosTan(i * gap, at, null); pts[i * 2] = Ui.dp(at[0]); pts[i * 2 + 1] = Ui.dp(at[1]) }
    }
    override fun onDraw(c: Canvas) = c.drawPoints(pts, p)
}

/**
 * The small voice bars beside a face (the first page's voice wave). They move while [on] (somebody is talking) and rest
 * otherwise: nothing is drawn again while they rest.
 */
@SuppressLint("ViewConstructor")
internal class TalkWave(ctx: Context, private val bars: FloatArray, color: Int, private val thick: Float = 3.4f, private val gap: Float = 4.6f, private val rest: Float = .34f) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; strokeCap = Paint.Cap.ROUND; strokeWidth = Ui.dp(thick) }
    private val pts = FloatArray(bars.size * 4)
    private var t = 0f
    private var seen = false
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1000; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
        addUpdateListener { t = it.animatedValue as Float; if (FrameGate.on(this@TalkWave)) invalidate() }
    }
    var on = false
        set(v) { if (field == v) return; field = v; sync(); invalidate() }
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    private fun sync() { if (on && seen && motionOn()) { if (!anim.isStarted) anim.start() } else if (anim.isStarted) anim.cancel() }
    override fun onVisibilityAggregated(isVisible: Boolean) { super.onVisibilityAggregated(isVisible); seen = isVisible; sync() }
    override fun onDetachedFromWindow() { seen = false; anim.cancel(); super.onDetachedFromWindow() }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(Ui.dpi(bars.size * thick + (bars.size - 1) * gap), Ui.dpi((bars.maxOrNull() ?: 0f) + 2f))
    override fun onDraw(c: Canvas) {
        val cy = height / 2f
        for (i in bars.indices) {
            val k = if (!on) (if (rest >= 1f) 1f else rest) else .35f + .65f * (.5f + .5f * sin(2 * PI * (t * 2 + i * .23)).toFloat())
            val hh = Ui.dp(maxOf(.2f, bars[i] * k - thick)) / 2f
            val x = Ui.dp(i * (thick + gap) + thick / 2f)
            pts[i * 4] = x; pts[i * 4 + 1] = cy - hh; pts[i * 4 + 2] = x; pts[i * 4 + 3] = cy + hh
        }
        c.drawLines(pts, p)
    }
}

private fun motionOn(): Boolean = android.os.Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled()

/** a call that is over: the same picture with less colour */
internal val PALE = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(.35f) })
