package app.truefind.android

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.View
import android.view.animation.LinearInterpolator

/**
 * Owner, 30 Nov — the box light of his reference screen recording, measured from it frame by frame and rebuilt
 * as it is (a rebuilt copy differs from the recording by about 1% on the edge pixels):
 *
 *  1. a light that runs round the box's outer edge, clockwise, one lap in 6 s: almost standing still on the left
 *     side, fastest on the right side (the measured curve is the table LAP below, close to cubic-bezier(.65,0,.35,1));
 *  2. the light is a round soft spot (brightest in the middle, fading the same way to both sides, no tail) that
 *     shows only on the edge: a sharp line and a soft band just inside it at 30%. Because the spot is round,
 *     at a corner it lights both edges at once;
 *  3. see [OfferGlow] for the glow that never goes out.
 *
 * Later 30 Nov (owner, after seeing it on his phone: too thin and too short to catch): 2.5 times bigger — the line
 * 5dp (was 2dp, as in the recording), the band 7dp (was 5dp; line + band = the box's 12dp side padding, so the
 * light never runs over the packs), the spot 2.5 times as long. The spot's size follows the length of the box's edge. It is drawn in the box's overlay: nothing inside the box moves, taps go through.
 * The animation runs only while the box is on screen.
 */
class BorderBeam private constructor(private val radiusPx: Float, private val color: Int) : Drawable() {

    private val edge = Path()
    private val pm = PathMeasure()
    private var len = 0f
    private var t = 0f                       // 0..1 through the lap
    private val xy = FloatArray(2)
    private val box = RectF()
    private val m = Matrix()
    private var spot: RadialGradient? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = LAP_MS
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { t = it.animatedValue as Float; invalidateSelf() }
    }

    override fun onBoundsChange(b: Rect) {
        super.onBoundsChange(b)
        val r = RectF(b)
        val rad = radiusPx
        edge.reset()
        // from the middle of the LEFT side, clockwise (up, along the top, down the right, back along the bottom)
        edge.moveTo(r.left, r.centerY())
        edge.lineTo(r.left, r.top + rad)
        edge.arcTo(RectF(r.left, r.top, r.left + 2 * rad, r.top + 2 * rad), 180f, 90f)
        edge.lineTo(r.right - rad, r.top)
        edge.arcTo(RectF(r.right - 2 * rad, r.top, r.right, r.top + 2 * rad), -90f, 90f)
        edge.lineTo(r.right, r.bottom - rad)
        edge.arcTo(RectF(r.right - 2 * rad, r.bottom - 2 * rad, r.right, r.bottom), 0f, 90f)
        edge.lineTo(r.left + rad, r.bottom)
        edge.arcTo(RectF(r.left, r.bottom - 2 * rad, r.left + 2 * rad, r.bottom), 90f, 90f)
        edge.close()
        pm.setPath(edge, true)
        len = pm.length
        // the spot: its reach is 220 px on the recording's 2585 px edge → that share of this box's edge, times 2.5
        val reach = (len * SPOT_REACH).coerceAtLeast(1f)
        val cols = IntArray(SPOT_A.size) { i ->
            Color.argb((SPOT_A[i] * 255f + 0.5f).toInt(), Color.red(color), Color.green(color), Color.blue(color))
        }
        val stops = FloatArray(SPOT_A.size) { i -> i.toFloat() / (SPOT_A.size - 1) }
        spot = RadialGradient(0f, 0f, reach, cols, stops, Shader.TileMode.CLAMP)
        paint.shader = spot
    }

    /** how far round the edge the light is at time [u] (0..1): the measured table, joined by straight pieces */
    private fun lap(u: Float): Float {
        val x = u.coerceIn(0f, 1f) * (LAP.size - 1)
        val i = x.toInt().coerceAtMost(LAP.size - 2)
        return LAP[i] + (LAP[i + 1] - LAP[i]) * (x - i)
    }

    override fun draw(c: Canvas) {
        val sh = spot ?: return
        if (len <= 0f) return
        // the slowest point is on the left side, a little below the middle
        var d = (START + lap(t)) % 1f
        if (d < 0f) d += 1f
        pm.getPosTan(d * len, xy, null)
        m.setTranslate(xy[0], xy[1])
        sh.setLocalMatrix(m)
        val b = bounds
        // the sharp line, on the very edge
        val lw = Ui.dp(LINE_DP)
        paint.strokeWidth = lw
        paint.alpha = 255
        box.set(b.left + lw / 2f, b.top + lw / 2f, b.right - lw / 2f, b.bottom - lw / 2f)
        var rr = (radiusPx - lw / 2f).coerceAtLeast(0f)
        c.drawRoundRect(box, rr, rr, paint)
        // the soft band just inside it, at 30%
        val bw = Ui.dp(BAND_DP)
        val inset = lw + bw / 2f
        paint.strokeWidth = bw
        paint.alpha = (BAND_ALPHA * 255f + 0.5f).toInt()
        box.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset)
        rr = (radiusPx - inset).coerceAtLeast(0f)
        c.drawRoundRect(box, rr, rr, paint)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        /** the light of the recording: a very light lavender */
        val LIGHT = Color.rgb(206, 188, 252)
        private const val LAP_MS = 6000L
        private const val LINE_DP = 5f
        private const val BAND_DP = 7f
        private const val BAND_ALPHA = 0.30f
        private const val SPOT_REACH = 2.5f * 220f / 2584.8f
        private const val START = 1f - 10f / 2584.8f
        /** the spot's strength from its middle (first) to its rim (last), in 12 equal steps — measured */
        private val SPOT_A = floatArrayOf(1f, 0.90f, 0.80f, 0.685f, 0.535f, 0.385f, 0.255f, 0.165f, 0.10f, 0.045f, 0.02f, 0f)
        /** share of the lap done after each 0.1 s of the 6 s — measured over three laps of the recording */
        private val LAP = floatArrayOf(
            0.0f, 0.0003f, 0.0012f, 0.0027f, 0.0047f, 0.0071f, 0.01f, 0.0136f, 0.018f, 0.0229f, 0.0287f, 0.0356f, 0.0437f,
            0.0523f, 0.0621f, 0.0735f, 0.0861f, 0.1f, 0.1158f, 0.1335f, 0.1537f, 0.1762f, 0.2013f, 0.2293f, 0.2605f, 0.2949f,
            0.3332f, 0.3745f, 0.4183f, 0.4637f, 0.5113f, 0.5593f, 0.6052f, 0.6477f, 0.6869f, 0.7228f, 0.755f, 0.7843f, 0.811f,
            0.8349f, 0.8557f, 0.8742f, 0.8906f, 0.9053f, 0.9186f, 0.9311f, 0.9421f, 0.9518f, 0.9595f, 0.9662f, 0.9728f,
            0.9787f, 0.9838f, 0.9879f, 0.9911f, 0.994f, 0.9963f, 0.998f, 0.999f, 0.9997f, 1.0f,
        )

        /** Puts the running light on [box] (corner radius in dp, same as the box's own corners). */
        fun attach(box: View, radiusDp: Float, color: Int = LIGHT) {
            val beam = BorderBeam(Ui.dp(radiusDp), color)
            box.overlay.add(beam)
            box.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ -> beam.setBounds(0, 0, v.width, v.height) }
            box.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) { if (!beam.anim.isStarted) beam.anim.start() }
                override fun onViewDetachedFromWindow(v: View) { beam.anim.cancel() }
            })
            if (box.isAttachedToWindow) beam.anim.start()
        }
    }
}

/**
 * Owner, 30 Nov — the glow of his reference recording that never goes out (it is what still shines after the
 * running light has passed): it rises from the box's bottom edge, strongest right on the edge and gone by about
 * half-way up, and climbs both side edges, fading towards the top. Measured from the recording at clean places.
 *
 * Painted once per size into a small picture (one dot per dp) and stretched over the box inside its round
 * corners; it goes behind the box's contents (use it as a layer of the box's background).
 */
class OfferGlow(private val radiusDp: Float, private val color: Int = GLOW) : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val box = RectF()
    private var bmp: Bitmap? = null

    override fun onBoundsChange(b: Rect) {
        super.onBoundsChange(b)
        val den = Ui.density.coerceAtLeast(0.5f)
        val w = Math.round(b.width() / den)
        val h = Math.round(b.height() / den)
        bmp?.recycle(); bmp = null; paint.shader = null
        if (w < 4 || h < 4) return
        val px = IntArray(w * h)
        val rgb = color and 0x00FFFFFF
        val rad = radiusDp
        for (y in 0 until h) {
            val yc = y + 0.5f
            val db = h - yc                                  // dp above the bottom edge
            val v = lin(db)
            val e = Math.pow((1.0 - db / 200.0).coerceIn(0.0, 1.0), 1.3).toFloat()   // strength on the side edge at this height
            val wide = 9f + 10f * e                          // how far the side glow reaches in
            // where the round corners pull the side edge in
            val dy = when {
                yc < rad -> rad - yc
                yc > h - rad -> yc - (h - rad)
                else -> 0f
            }.coerceIn(0f, rad)
            val pull = rad - Math.sqrt((rad * rad - dy * dy).toDouble().coerceAtLeast(0.0)).toFloat()
            val more = (e - v).coerceAtLeast(0f)
            for (x in 0 until w) {
                val xc = x + 0.5f
                val ds = Math.min(xc - pull, (w - pull) - xc).coerceAtLeast(0f)
                val i = (v + more * Math.exp((-ds / wide).toDouble()).toFloat()).coerceIn(0f, 1f)
                px[y * w + x] = ((i * 255f + 0.5f).toInt() shl 24) or rgb
            }
        }
        val bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bm.setPixels(px, 0, w, 0, 0, w, h)
        bmp = bm
        paint.shader = BitmapShader(bm, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply {
                setScale(b.width() / w.toFloat(), b.height() / h.toFloat())
                postTranslate(b.left.toFloat(), b.top.toFloat())
            })
        }
    }

    /** the glow's strength [d] dp above the bottom edge — the measured table, joined by straight pieces */
    private fun lin(d: Float): Float {
        if (d <= V_D[0]) return V_A[0]
        for (i in 1 until V_D.size) if (d <= V_D[i]) {
            val f = (d - V_D[i - 1]) / (V_D[i] - V_D[i - 1])
            return V_A[i - 1] + (V_A[i] - V_A[i - 1]) * f
        }
        return 0f
    }

    override fun draw(c: Canvas) {
        if (paint.shader == null) return
        box.set(bounds)
        val r = Ui.dp(radiusDp)
        c.drawRoundRect(box, r, r, paint)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        /** the glow of the recording: violet */
        val GLOW = Color.rgb(111, 82, 199)
        /** the box under it in the recording: almost black, a touch of violet */
        val BOX = Color.rgb(7, 5, 15)
        val BOX_LINE = Color.rgb(21, 16, 43)
        private val V_D = floatArrayOf(0.5f, 1.5f, 5.5f, 9.5f, 13.5f, 17.5f, 21.5f, 25.5f, 29.5f, 33.5f, 37.5f, 41.5f, 45.5f, 49.5f,
            53.5f, 57.5f, 61.5f, 77.5f, 97.5f, 117.5f, 137f, 157f)
        private val V_A = floatArrayOf(1.0f, 0.97f, 0.79f, 0.63f, 0.51f, 0.43f, 0.38f, 0.34f, 0.29f, 0.26f, 0.22f, 0.20f, 0.175f, 0.15f,
            0.13f, 0.117f, 0.11f, 0.07f, 0.045f, 0.027f, 0.016f, 0f)
    }
}
