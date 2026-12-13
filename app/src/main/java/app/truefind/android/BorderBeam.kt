package app.truefind.android

import androidx.core.graphics.createBitmap
import androidx.core.graphics.withSave

import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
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
 * Owner, 30 Nov — the New user offer box's light show (the last version he settled on in the previews). One lap, 4.2 s:
 *
 *  1. 0 – 2.1 s: two lights set off from the box's bottom-right corner — one up the right side and along the top,
 *     one along the bottom and up the left side — slow at first, faster towards the end, and meet in the top-left corner;
 *  2. 2.1 – 2.55 s: where they meet, a flash;
 *  3. half a second's wait, then 2.6 – 3.7 s: a slanted white gleam (as on Templates' "NEW") leaves that corner and
 *     crosses the whole box to the bottom-right corner; each offer card rises a little as the gleam reaches it and
 *     settles back as it leaves;
 *  4. half a second's wait in the starting corner, then again.
 *
 * Each light is the round soft spot measured from his screen recording, showing only on the edge (a sharp 5dp line and
 * a soft 7dp band inside it), 40% brighter than there and, in the end, about as long as in the recording (1.04 times).
 * Drawn in the box's overlay; taps go through. Runs only while the box is on screen. See [OfferGlow] for the still glow.
 */
class BorderBeam private constructor(private val radiusPx: Float, private val color: Int, private val cards: List<View>, private val host: View) : Drawable() {

    private val edge = Path()
    private val clip = Path()
    private val pm = PathMeasure()
    private var len = 0f
    private var t = 0f                       // ms into the lap
    private val xy = FloatArray(2)
    private val tl = FloatArray(2)           // where the lights meet: the middle of the top-left corner
    private val br = FloatArray(2)           // where they start: the middle of the bottom-right corner
    private var sTl = 0f
    private val box = RectF()
    private val m = Matrix()
    private var spot: RadialGradient? = null
    private var flash: RadialGradient? = null
    private var gleam: LinearGradient? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tmp = IntArray(2)
    private val tmp2 = IntArray(2)

    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = LAP_MS
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { t = (it.animatedValue as Float) * LAP_MS; lift(); invalidateSelf() }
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
        clip.reset()
        clip.addRoundRect(r, rad, rad, Path.Direction.CW)
        if (len <= 0f) return
        sTl = (r.height() / 2f - rad) + (Math.PI * rad / 4.0).toFloat()
        pm.getPosTan(sTl.coerceIn(0f, len), tl, null)
        pm.getPosTan((sTl + len / 2f) % len, br, null)
        val rgb = color and 0x00FFFFFF
        val reach = (len * SPOT_REACH).coerceAtLeast(1f)
        spot = RadialGradient(0f, 0f, reach, IntArray(SPOT_A.size) { i -> ((SPOT_A[i] * 255f + 0.5f).toInt() shl 24) or rgb },
            FloatArray(SPOT_A.size) { i -> i.toFloat() / (SPOT_A.size - 1) }, Shader.TileMode.CLAMP)
        // the flash: white, strongest in the middle; drawn at radius 1 and stretched to its size of the moment
        flash = RadialGradient(0f, 0f, 1f, IntArray(FLASH_A.size) { i -> ((FLASH_A[i] * 255f + 0.5f).toInt() shl 24) or 0x00FFFFFF },
            FloatArray(FLASH_A.size) { i -> i.toFloat() / (FLASH_A.size - 1) }, Shader.TileMode.CLAMP)
        // the gleam: a soft white bar with a bright middle, GLEAM_HALF dp to each side
        val half = Ui.dp(GLEAM_HALF)
        gleam = LinearGradient(-half, 0f, half, 0f, IntArray(GLEAM_A.size) { i -> ((GLEAM_A[i] * 255f + 0.5f).toInt() shl 24) or 0x00FFFFFF },
            GLEAM_AT, Shader.TileMode.CLAMP)
    }

    /** where the gleam is along the corner-to-corner line (px from the meeting corner), or NaN when there is none */
    private fun gleamPos(): Float {
        if (t < T_GLEAM0 || t > T_GLEAM1) return Float.NaN
        var f = (t - T_GLEAM0) / (T_GLEAM1 - T_GLEAM0)
        f = f * f * (3f - 2f * f)
        val half = Ui.dp(GLEAM_HALF)
        val d = Math.hypot((br[0] - tl[0]).toDouble(), (br[1] - tl[1]).toDouble()).toFloat()
        return -half + f * (d + 2f * half)
    }

    /** each offer card rises as the gleam reaches it and settles as it leaves */
    private fun lift() {
        if (cards.isEmpty() || len <= 0f) return
        val pos = gleamPos()
        val d = Math.hypot((br[0] - tl[0]).toDouble(), (br[1] - tl[1]).toDouble()).toFloat()
        if (pos.isNaN() || d <= 0f) { for (c in cards) if (c.translationY != 0f) c.translationY = 0f; return }
        val dx = (br[0] - tl[0]) / d; val dy = (br[1] - tl[1]) / d
        host.getLocationInWindow(tmp)
        for (c in cards) {
            if (c.width == 0) continue
            c.getLocationInWindow(tmp2)
            val cx = tmp2[0] - tmp[0] + c.width / 2f
            val cy = tmp2[1] - tmp[1] - c.translationY + c.height / 2f
            val along = (cx - tl[0]) * dx + (cy - tl[1]) * dy
            val x = (Math.abs(pos - along) / Ui.dp(LIFT_REACH)).coerceIn(0f, 1f)
            c.translationY = -Ui.dp(LIFT_DP) * (0.5f + 0.5f * Math.cos(Math.PI * x).toFloat())
        }
    }

    /** the edge (line + band) painted through the shader now on [paint], at [strength] */
    private fun strokeEdge(c: Canvas, strength: Float) {
        val b = bounds
        val lw = Ui.dp(LINE_DP)
        paint.strokeWidth = lw
        paint.alpha = (strength.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
        box.set(b.left + lw / 2f, b.top + lw / 2f, b.right - lw / 2f, b.bottom - lw / 2f)
        var rr = (radiusPx - lw / 2f).coerceAtLeast(0f)
        c.drawRoundRect(box, rr, rr, paint)
        val bw = Ui.dp(BAND_DP)
        val inset = lw + bw / 2f
        paint.strokeWidth = bw
        paint.alpha = (strength.coerceIn(0f, 1f) * BAND_ALPHA * 255f + 0.5f).toInt()
        box.set(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset)
        rr = (radiusPx - inset).coerceAtLeast(0f)
        c.drawRoundRect(box, rr, rr, paint)
    }

    override fun draw(c: Canvas) {
        val sp = spot ?: return
        val fl = flash ?: return
        val gl = gleam ?: return
        if (len <= 0f) return
        // 1. the two lights
        val k = (t / 250f).coerceIn(0f, 1f) * (1f - ((t - T_LINES) / 200f).coerceIn(0f, 1f))
        if (k > 0f) {
            val u = (t / T_LINES).coerceIn(0f, 1f)
            val p = Math.pow(u.toDouble(), 1.6).toFloat()
            val sBr = sTl + len / 2f
            paint.shader = sp
            for (dir in 0..1) {
                var d = (if (dir == 0) sBr - p * len / 2f else sBr + p * len / 2f) % len
                if (d < 0f) d += len
                pm.getPosTan(d, xy, null)
                m.setTranslate(xy[0], xy[1]); sp.setLocalMatrix(m)
                strokeEdge(c, k)
            }
        }
        // 2. the flash where they meet
        if (t >= T_LINES && t <= T_FLASH1) {
            val f = (t - T_LINES) / (T_FLASH1 - T_LINES)
            val rad = Ui.dp(26f + 95f * Math.pow(f.toDouble(), 0.6).toFloat())
            val amp = (f / 0.12f).coerceAtMost(1f) * Math.pow((1f - f).toDouble(), 1.5).toFloat()
            m.setScale(rad, rad); m.postTranslate(tl[0], tl[1]); fl.setLocalMatrix(m)
            fill.shader = fl
            fill.alpha = (amp * 0.95f * 255f + 0.5f).toInt()
            c.withSave { c.clipPath(clip)
            c.drawCircle(tl[0], tl[1], rad, fill)
            }
            m.setScale(rad * 1.8f, rad * 1.8f); m.postTranslate(tl[0], tl[1]); fl.setLocalMatrix(m)
            paint.shader = fl
            strokeEdge(c, amp)
        }
        // 3. the gleam across the box
        val pos = gleamPos()
        if (!pos.isNaN()) {
            val d = Math.hypot((br[0] - tl[0]).toDouble(), (br[1] - tl[1]).toDouble()).toFloat()
            if (d > 0f) {
                val ang = Math.toDegrees(Math.atan2((br[1] - tl[1]).toDouble(), (br[0] - tl[0]).toDouble())).toFloat()
                val half = Ui.dp(GLEAM_HALF)
                fill.shader = gl
                fill.alpha = 255
                c.withSave { c.clipPath(clip)
                c.translate(tl[0], tl[1]); c.rotate(ang); c.translate(pos, 0f)
                c.drawRect(-half, -2f * d, half, 2f * d, fill)
                }
            }
        }
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        /** the light: the recording's very light lavender (206, 188, 252), made 40% whiter (owner, 30 Nov: more shine) */
        val LIGHT = Color.rgb(223, 216, 255)
        private const val T_LINES = 2100f
        private const val T_FLASH1 = 2550f
        private const val GAP = 500f
        private const val T_GLEAM0 = T_LINES + GAP
        private const val T_GLEAM1 = T_GLEAM0 + 1100f
        private const val LAP_MS = 4200L                 // T_GLEAM1 + GAP
        private const val LINE_DP = 5f
        private const val BAND_DP = 7f
        private const val BAND_ALPHA = 0.42f
        private const val SPOT_REACH = 1.04f * 220f / 2584.8f
        private const val GLEAM_HALF = 34f
        private const val LIFT_DP = 7f
        private const val LIFT_REACH = 95f
        /** the spot's strength from its middle (first) to its rim (last), in 12 equal steps — measured from the recording
         *  (1, .90, .80, .685, .535, .385, .255, .165, .10, .045, .02, 0), then 40% stronger, full at most */
        private val SPOT_A = floatArrayOf(1f, 1f, 1f, 0.959f, 0.749f, 0.539f, 0.357f, 0.231f, 0.14f, 0.063f, 0.028f, 0f)
        private val FLASH_A = floatArrayOf(1f, 0.70f, 0.44f, 0.23f, 0.076f, 0f)
        private val GLEAM_AT = floatArrayOf(0f, 0.25f, 0.39f, 0.5f, 0.61f, 0.75f, 1f)
        private val GLEAM_A = floatArrayOf(0f, 0.149f, 0.289f, 0.72f, 0.289f, 0.149f, 0f)

        /** Puts the light show on [box] (corner radius in dp, same as the box's own corners); [cards] rise with the gleam. */
        fun attach(box: View, radiusDp: Float, cards: List<View> = emptyList(), color: Int = LIGHT) {
            val beam = BorderBeam(Ui.dp(radiusDp), color, cards, box)
            box.overlay.add(beam)
            box.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ -> beam.setBounds(0, 0, v.width, v.height) }
            // only while the box can be seen (3 Dec 2026): the Wallet stays ready, hidden, off the screen after its first
            // visit, and the light kept running there — a new frame asked for at every tick, on every page
            beam.anim.addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationCancel(animation: android.animation.Animator) { for (c in cards) c.translationY = 0f }
            })
            ShownRunner(box, beam.anim)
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
        val bm = createBitmap(w, h, Bitmap.Config.ARGB_8888)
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
        val GLOW = Color.rgb(121, 90, 255)
        /** the box under it in the recording: almost black, a touch of violet */
        val BOX = Color.rgb(8, 17, 37)
        val BOX_LINE = Color.rgb(11, 21, 48)
        private val V_D = floatArrayOf(0.5f, 1.5f, 5.5f, 9.5f, 13.5f, 17.5f, 21.5f, 25.5f, 29.5f, 33.5f, 37.5f, 41.5f, 45.5f, 49.5f,
            53.5f, 57.5f, 61.5f, 77.5f, 97.5f, 117.5f, 137f, 157f)
        private val V_A = floatArrayOf(1.0f, 0.97f, 0.79f, 0.63f, 0.51f, 0.43f, 0.38f, 0.34f, 0.29f, 0.26f, 0.22f, 0.20f, 0.175f, 0.15f,
            0.13f, 0.117f, 0.11f, 0.07f, 0.045f, 0.027f, 0.016f, 0f)
    }
}
