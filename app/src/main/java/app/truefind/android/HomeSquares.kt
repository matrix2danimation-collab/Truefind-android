package app.truefind.android

import androidx.core.graphics.toColorInt
import androidx.core.graphics.withSave

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Home's two square tiles (owner, 11 Dec 2026), in Random match's old place at the end of Home, from his picture: on the
 * left **Games** (deep violet, the white game pad on a glowing ring, sparkles, "Play • Compete • Win"), on the right the
 * **Share True Find** tile — the old Share strip's own colours made square: the cream-to-honey box, the gold TF coin,
 * the brown title, "Get N coins" in deep gold, the rest in green, and the green Share button. No arrows on either.
 * Only Share's green button shares; the Games tile opens Games.
 */
@SuppressLint("ViewConstructor")
class HomeSquares(ctx: Context, private val m: Zm, private val onGames: (View) -> Unit, private val onShare: () -> Unit) : LinearLayout(ctx) {
    private val shareLine: TextView
    private var reward = -1

    init {
        orientation = HORIZONTAL
        clipChildren = false
        addView(gamesTile(), LayoutParams(0, m.pi(TILE_H), 1f))
        val share = shareTile()
        shareLine = share.second
        addView(share.first, LayoutParams(0, m.pi(TILE_H), 1f).apply { leftMargin = m.pi(12f) })
        setShare(0)
    }

    /** Refer & Earn's coins per friend (the server's own number; 0 = not known yet) */
    fun setShare(coins: Int) {
        if (coins == reward) return
        reward = coins
        val t = android.text.SpannableStringBuilder()
        if (coins > 0) {
            t.append("Get ")
            val st = t.length
            t.append("$coins coins")
            t.setSpan(android.text.style.ForegroundColorSpan("#B45309".toColorInt()), st, t.length, 0)
            t.setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), st, t.length, 0)
            t.append(" per friend who buys")
        } else t.append("Invite friends, earn free coins")
        shareLine.text = t
    }

    /**
     * Games (owner, 12 Dec 2026): his black "Top Games — Play together on call" picture, the whole tile black, the two
     * cubes and the small ring taken out of it (`games_tile_black.jpg`).
     */
    private fun gamesTile(): View {
        val ctx = context
        val box = FrameLayout(ctx).apply {
            background = GradientDrawable().apply { setColor("#1A1638".toColorInt()); cornerRadius = m.px(22f) }
            clipToOutline = true
            outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
            elevation = m.px(3f)
            contentDescription = "Top Games. Play together on call"
            setOnClickListener { v -> onGames(v) }
        }
        box.addView(android.widget.ImageView(ctx).apply {
            setImageResource(R.drawable.games_tile_color); scaleType = android.widget.ImageView.ScaleType.FIT_XY   // the whole colour picture fills the tile (no plain bands)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }, FrameLayout.LayoutParams(-1, -1))
        box.addView(Twinkles(ctx), FrameLayout.LayoutParams(-1, -1))
        Ui.pressShort(box)
        return box
    }

    /**
     * The Games picture's stars shine like real stars (owner, 12 Dec 2026, from his FRND video): each of the picture's four
     * big stars flares in turn — a bright little core with thin long glints that grow and fade — and small four-point
     * sparkles pop up here and there round the pad, grow, turn a little and go, one after another. Small, but bright.
     */
    private inner class Twinkles(ctx: Context) : LoopView(ctx, 3200) {
        // the picture (owner, 12 Dec 2026 15:02: the colour one) is 845 × 730; its stars' middles, found in the picture
        private val stars = floatArrayOf(498f, 145f, 444f, 185f, 798f, 228f, 477f, 510f, 792f, 548f)
        private val spots = floatArrayOf(560f, 120f, 700f, 150f, 430f, 330f, 800f, 330f, 540f, 620f, 700f, 640f, 640f, 180f, 820f, 440f, 410f, 450f, 760f, 600f)
        private val PW = 845f; private val PH = 730f
        private val core = Paint(Paint.ANTI_ALIAS_FLAG)
        private val ray = Paint(Paint.ANTI_ALIAS_FLAG)
        private val star = android.graphics.Path()
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        override fun onDraw(c: Canvas) {
            if (Lite.reducedMotion) return
            val w = width.toFloat(); val h = height.toFloat()
            val sx = w / PW; val sy = h / PH          // FIT_XY, as the picture is shown
            val sc = minOf(sx, sy); val ox = 0f; val oy = 0f
            val ms = android.os.SystemClock.uptimeMillis()
            // the four big stars: each flares once every 3.2 s, one after another
            for (i in 0 until stars.size / 2) {
                val p = (((ms + i * 640L) % 3200L) / 3200f)
                val f = if (p < .22f) kotlin.math.sin(p / .22f * Math.PI).toFloat() else 0f
                val x = ox + stars[i * 2] * sx; val y = oy + stars[i * 2 + 1] * sy
                // a soft steady glow, so they always shine a little
                glowAt(c, x, y, m.px(7f), 70 + (110 * f).toInt(), Color.rgb(190, 220, 255))
                if (f > 0f) flare(c, x, y, f)
            }
            // the small sparkles: one pops every ~0.35 s at the next spot, lives 0.9 s
            val n = spots.size / 2
            for (k in 0 until 3) {
                val slot = (ms / 350L) - k
                val age = ((ms - slot * 350L) / 900f)
                if (age < 0f || age > 1f) continue
                val i = (((slot * 7) % n + n) % n).toInt()
                val x = ox + spots[i * 2] * sx; val y = oy + spots[i * 2 + 1] * sy
                val g = kotlin.math.sin(age * Math.PI).toFloat()
                val size = m.px(6.5f) * g
                val col = if (i % 2 == 0) Color.rgb(255, 246, 200) else Color.rgb(214, 232, 255)
                glowAt(c, x, y, size * 1.6f, (150 * g).toInt(), col)
                sparkle(c, x, y, size, age * 40f, (255 * g).toInt(), col)
            }
        }
        private fun glowAt(c: Canvas, x: Float, y: Float, r: Float, a: Int, col: Int) {
            if (r <= 0f || a <= 0) return
            core.shader = RadialGradient(x, y, r, intArrayOf(Color.argb(a.coerceIn(0, 255), Color.red(col), Color.green(col), Color.blue(col)), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
            c.drawCircle(x, y, r, core)
            core.shader = null
        }
        /** a big star's flare: thin long glints (longer across than up), a white-hot middle */
        private fun flare(c: Canvas, x: Float, y: Float, f: Float) {
            val len = m.px(15f) * f
            ray.strokeCap = Paint.Cap.ROUND
            ray.color = Color.WHITE
            ray.shader = android.graphics.LinearGradient(x - len, y, x + len, y, intArrayOf(Color.TRANSPARENT, Color.WHITE, Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
            ray.strokeWidth = m.px(1.3f); c.drawLine(x - len, y, x + len, y, ray)
            ray.shader = android.graphics.LinearGradient(x, y - len * .8f, x, y + len * .8f, intArrayOf(Color.TRANSPARENT, Color.WHITE, Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
            c.drawLine(x, y - len * .8f, x, y + len * .8f, ray)
            ray.shader = null
            glowAt(c, x, y, m.px(10f) * f, (230 * f).toInt(), Color.WHITE)
            sparkle(c, x, y, m.px(5f) * (.6f + .4f * f), 0f, (255 * f).toInt(), Color.WHITE)
        }
        /** a four-point sparkle (thin waist, sharp points) */
        private fun sparkle(c: Canvas, x: Float, y: Float, r: Float, turn: Float, a: Int, col: Int) {
            if (r <= .5f || a <= 0) return
            val k = r * .22f
            star.reset()
            star.moveTo(0f, -r); star.quadTo(k, -k, r, 0f); star.quadTo(k, k, 0f, r); star.quadTo(-k, k, -r, 0f); star.quadTo(-k, -k, 0f, -r); star.close()
            c.withSave { c.translate(x, y); c.rotate(turn)
            core.color = col; core.alpha = a.coerceIn(0, 255)
            c.drawPath(star, core)
            }
        }
    }

    private fun shareTile(): Pair<View, TextView> {
        val ctx = context
        // the Share strip's own box: cream → honey with a thin white edge (owner, 8 Dec 2026 colours)
        val box = FrameLayout(ctx).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf("#FFF8E0".toColorInt(), "#FFF0C6".toColorInt(), "#FFE9B3".toColorInt())).apply {
                cornerRadius = m.px(22f); setStroke(m.pi(1.5f), "#FFFEFA".toColorInt())
            }
            elevation = m.px(3f)
            outlineSpotShadowColorCompat("#F59E0B".toColorInt())
            setPadding(m.pi(13f), m.pi(13f), m.pi(13f), m.pi(13f))
            clipChildren = false
            contentDescription = "Share True Find"
        }
        box.addView(HD.svg(ctx, HD.sparkle("#F5B82E")).apply { alpha = .95f }, FrameLayout.LayoutParams(m.pi(13f), m.pi(13f), Gravity.TOP or Gravity.END).apply { rightMargin = m.pi(4f); topMargin = m.pi(2f) })
        box.addView(HD.svg(ctx, HD.sparkle("#A78BFA")).apply { alpha = .9f }, FrameLayout.LayoutParams(m.pi(9f), m.pi(9f), Gravity.TOP or Gravity.END).apply { rightMargin = m.pi(30f); topMargin = m.pi(30f) })
        val col = LinearLayout(ctx).apply { orientation = VERTICAL; clipChildren = false }
        // owner, 12 Dec 2026: the 3D TF coins from his picture (just the coins, no background)
        col.addView(android.widget.ImageView(ctx).apply { setImageResource(R.drawable.share_coins); scaleType = android.widget.ImageView.ScaleType.FIT_START; adjustViewBounds = true; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO },
            LayoutParams(m.pi(66f), m.pi(49f)))
        col.addView(HD.tx(ctx, m, "Share True Find", 15.5f, "#78350F".toColorInt(), 900), LayoutParams(-2, -2).apply { topMargin = m.pi(7f) })
        val line = HD.tx(ctx, m, " ", 12f, "#16803E".toColorInt(), 700).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END }
        col.addView(line, LayoutParams(-1, -2).apply { topMargin = m.pi(2f) })
        col.addView(View(ctx), LayoutParams(-1, 0, 1f))
        val btn = HD.tx(ctx, m, "Share", 15f, Color.WHITE, 900).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf("#44D779".toColorInt(), "#2DBD61".toColorInt(), "#18A54C".toColorInt())).apply { cornerRadius = m.px(999f) }
            contentDescription = "Share True Find"
            setOnClickListener { onShare() }
        }
        Ui.pressShort(btn)
        col.addView(btn, LayoutParams(-1, m.pi(36f)))
        box.addView(col, FrameLayout.LayoutParams(-1, -1))
        Ui.noPress(box)   // only the green Share shares (owner, 8 Dec 2026)
        return box to line
    }

    /**
     * The Games tile's pad, moving (owner, 11 Dec 2026 23:18): it tilts left, right, left… (one swing 1.2 s); with every
     * swing the coloured light and reflection under it moves on to the next of the seven VIBGYOR colours; the four small
     * buttons on its right light up one after another, each with a soft glow.
     */
    private inner class PadArt(ctx: Context) : LoopView(ctx, 2400) {
        private val pad = Svg.of(GamePad.ICON)
        private val lightMatrix = android.graphics.Matrix()
        private val padLights = android.util.LruCache<Int, RadialGradient>(16)
        private val washes = android.util.LruCache<Int, RadialGradient>(16)
        private val buttons = android.util.LruCache<Int, RadialGradient>(4)
        private fun light(cache: android.util.LruCache<Int, RadialGradient>, hue: Int, x: Float, y: Float, radius: Float, peak: Int): RadialGradient {
            var gradient = cache.get(hue)
            if (gradient == null) {
                val rgb = hue and 0x00ffffff
                val bright = rgb or (peak shl 24)
                gradient = if (cache === padLights) RadialGradient(0f, 0f, 1f,
                    intArrayOf(bright, rgb or (120 shl 24), Color.TRANSPARENT), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP)
                else RadialGradient(0f, 0f, 1f, bright, Color.TRANSPARENT, Shader.TileMode.CLAMP)
                cache.put(hue, gradient)
            }
            lightMatrix.setScale(radius, radius)
            lightMatrix.postTranslate(x, y)
            gradient.setLocalMatrix(lightMatrix)
            return gradient
        }
        private val cols = intArrayOf("#8B5CF6".toColorInt(), "#4F46E5".toColorInt(), "#38BDF8".toColorInt(),
            "#22C55E".toColorInt(), "#FACC15".toColorInt(), "#FB923C".toColorInt(), "#EF4444".toColorInt())
        // the four buttons (pad units, viewBox 200 × 145): Y top, R right, G bottom, W left — and their light colours
        private val btn = floatArrayOf(142f, 42f, 155f, 55f, 142f, 68f, 129f, 55f)
        private val btnCol = intArrayOf("#FFE24A".toColorInt(), "#FF4D4D".toColorInt(), "#3CFF7A".toColorInt(), Color.WHITE)
        private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
        private val oval = RectF()
        private val start = android.os.SystemClock.uptimeMillis()
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        private fun mix(p: Int, q: Int, f: Float) = Color.rgb((Color.red(p) + (Color.red(q) - Color.red(p)) * f).toInt(),
            (Color.green(p) + (Color.green(q) - Color.green(p)) * f).toInt(), (Color.blue(p) + (Color.blue(q) - Color.blue(p)) * f).toInt())
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            val still = Lite.reducedMotion
            val ms = if (still) 0L else android.os.SystemClock.uptimeMillis() - start
            // tilt: a smooth swing, −9° … +9°, one swing every 1.2 s
            val ang = if (still) -6f else 9f * kotlin.math.sin(ms / 1200.0 * Math.PI).toFloat()
            // the colour: the next VIBGYOR colour with each swing, blending over the last quarter of the swing
            val swing = (ms / 1200L).toInt(); val f = (ms % 1200L) / 1200f
            val blend = ((f - .7f) / .3f).coerceIn(0f, 1f)
            val col = mix(cols[swing % 7], cols[(swing + 1) % 7], blend)
            val pw = m.px(100f); val ph = pw * GamePad.VB_H / GamePad.VB_W
            val cx = w / 2f + m.px(3f); val top = m.px(14f)
            // the coloured light and reflection under the pad (it leans with the tilt)
            // owner, 12 Dec 2026: the light sits up under the pad's lower edge (it read as a separate ring below it)
            val gy = top + ph * .86f
            val gx = cx + ang * m.px(1.4f)
            glow.shader = light(padLights, col, gx, gy, pw * .52f, 250)
            oval.set(gx - pw * .52f, gy - pw * .13f, gx + pw * .52f, gy + pw * .13f)
            c.drawOval(oval, glow)
            // a soft colour wash behind the pad too
            glow.shader = light(washes, col, cx, top + ph * .55f, pw * .7f, 95)
            c.drawCircle(cx, top + ph * .55f, pw * .7f, glow)
            c.withSavedCanvas {
                c.rotate(ang, cx, top + ph * .6f)
                val l = cx - pw / 2f
                pad.draw(c, l, top, pw, ph)
                // the four buttons light up one after another (one every 0.3 s)
                val sx = pw / GamePad.VB_W; val sy = ph / GamePad.VB_H
                val on = if (still) 0 else ((ms / 300L) % 4).toInt()
                val pulse = if (still) 1f else (1f - (ms % 300L) / 300f * .5f)
                for (i in 0 until 4) {
                    val bx = l + btn[i * 2] * sx; val by = top + btn[i * 2 + 1] * sy
                    val lit = if (i == on) pulse else .0f
                    if (lit <= 0f) continue
                    val bc = btnCol[i]
                    dot.shader = light(buttons, bc, bx, by, 9f * sx * 2.2f, 230)
                    dot.alpha = (255 * lit).toInt()
                    c.drawCircle(bx, by, 9f * sx * 2.2f, dot)
                    dot.shader = null; dot.color = Color.argb((255 * lit).toInt(), 255, 255, 255)
                    c.drawCircle(bx - 2f * sx, by - 2f * sy, 2.2f * sx, dot)
                }
            }
        }
    }

    /** the soft lilac ring of light under the pad, as in his picture */
    private class GlowRing(ctx: Context) : View(ctx) {
        private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val oval = RectF()
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        private val glowRadial = app.truefind.android.GradientBrush(RadialGradient(0f, 0f, 1f, intArrayOf(Color.argb(150, 196, 140, 255), Color.argb(40, 196, 140, 255), Color.TRANSPARENT), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP))
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            val cx = w / 2f; val cy = h * .40f
            glow.shader = glowRadial.circle(cx, cy, w * .55f)
            ring.strokeWidth = h * .018f
            ring.color = Color.argb(150, 230, 210, 255)
            oval.set(cx - w * .42f, cy - h * .07f, cx + w * .42f, cy + h * .17f)
            c.drawOval(oval, ring)
        }
    }

    companion object { const val TILE_H = 170f }
}
