package app.truefind.android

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
            t.setSpan(android.text.style.ForegroundColorSpan(Color.parseColor("#B45309")), st, t.length, 0)
            t.setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), st, t.length, 0)
            t.append(" per friend who buys")
        } else t.append("Invite friends, earn free coins")
        shareLine.text = t
    }

    private fun gamesTile(): View {
        val ctx = context
        val box = FrameLayout(ctx).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#3B0F8C"), Color.parseColor("#6A1FE0"), Color.parseColor("#8E3BFF"))).apply { cornerRadius = m.px(22f) }
            clipToOutline = true
            outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
            elevation = m.px(3f)
            contentDescription = "Games. Play, compete, win"
            setOnClickListener { v -> onGames(v) }
        }
        box.addView(GlowRing(ctx), FrameLayout.LayoutParams(-1, -1))
        // owner, 11 Dec 2026 23:18: the pad rocks left ↔ right, its four buttons light up in turn, and the light under it
        // changes colour through VIBGYOR with every swing
        box.addView(PadArt(ctx), FrameLayout.LayoutParams(-1, m.pi(108f), Gravity.TOP))
        box.addView(HD.svg(ctx, HD.sparkle("#FFD84D")), FrameLayout.LayoutParams(m.pi(18f), m.pi(18f), Gravity.TOP or Gravity.START).apply { leftMargin = m.pi(14f); topMargin = m.pi(14f) })
        box.addView(HD.svg(ctx, HD.sparkle("#FFE88A")), FrameLayout.LayoutParams(m.pi(13f), m.pi(13f), Gravity.TOP or Gravity.END).apply { rightMargin = m.pi(14f); topMargin = m.pi(22f) })
        val words = LinearLayout(ctx).apply { orientation = VERTICAL }
        words.addView(HD.tx(ctx, m, "Games", 23f, Color.WHITE, 900))
        words.addView(HD.tx(ctx, m, "Play • Compete • Win", 12.5f, Color.argb(235, 255, 255, 255), 700), LayoutParams(-2, -2).apply { topMargin = m.pi(1f) })
        box.addView(words, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { leftMargin = m.pi(14f); rightMargin = m.pi(10f); bottomMargin = m.pi(13f) })
        Ui.pressShort(box)
        return box
    }

    private fun shareTile(): Pair<View, TextView> {
        val ctx = context
        // the Share strip's own box: cream → honey with a thin white edge (owner, 8 Dec 2026 colours)
        val box = FrameLayout(ctx).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#FFF8E0"), Color.parseColor("#FFF0C6"), Color.parseColor("#FFE9B3"))).apply {
                cornerRadius = m.px(22f); setStroke(m.pi(1.5f), Color.parseColor("#FFFEFA"))
            }
            elevation = m.px(3f)
            outlineSpotShadowColorCompat(Color.parseColor("#F59E0B"))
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
        col.addView(HD.tx(ctx, m, "Share True Find", 15.5f, Color.parseColor("#78350F"), 900), LayoutParams(-2, -2).apply { topMargin = m.pi(7f) })
        val line = HD.tx(ctx, m, " ", 12f, Color.parseColor("#16803E"), 700).apply { maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END }
        col.addView(line, LayoutParams(-1, -2).apply { topMargin = m.pi(2f) })
        col.addView(View(ctx), LayoutParams(-1, 0, 1f))
        val btn = HD.tx(ctx, m, "Share", 15f, Color.WHITE, 900).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#44D779"), Color.parseColor("#2DBD61"), Color.parseColor("#18A54C"))).apply { cornerRadius = m.px(999f) }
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
        private val cols = intArrayOf(Color.parseColor("#8B5CF6"), Color.parseColor("#4F46E5"), Color.parseColor("#38BDF8"),
            Color.parseColor("#22C55E"), Color.parseColor("#FACC15"), Color.parseColor("#FB923C"), Color.parseColor("#EF4444"))
        // the four buttons (pad units, viewBox 200 × 145): Y top, R right, G bottom, W left — and their light colours
        private val btn = floatArrayOf(142f, 42f, 155f, 55f, 142f, 68f, 129f, 55f)
        private val btnCol = intArrayOf(Color.parseColor("#FFE24A"), Color.parseColor("#FF4D4D"), Color.parseColor("#3CFF7A"), Color.WHITE)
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
            glow.shader = RadialGradient(gx, gy, pw * .52f, intArrayOf(Color.argb(250, Color.red(col), Color.green(col), Color.blue(col)),
                Color.argb(120, Color.red(col), Color.green(col), Color.blue(col)), Color.TRANSPARENT), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP)
            oval.set(gx - pw * .52f, gy - pw * .13f, gx + pw * .52f, gy + pw * .13f)
            c.drawOval(oval, glow)
            // a soft colour wash behind the pad too
            glow.shader = RadialGradient(cx, top + ph * .55f, pw * .7f, intArrayOf(Color.argb(95, Color.red(col), Color.green(col), Color.blue(col)), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
            c.drawCircle(cx, top + ph * .55f, pw * .7f, glow)
            c.save()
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
                dot.shader = RadialGradient(bx, by, 9f * sx * 2.2f, intArrayOf(Color.argb((230 * lit).toInt(), Color.red(bc), Color.green(bc), Color.blue(bc)), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
                c.drawCircle(bx, by, 9f * sx * 2.2f, dot)
                dot.shader = null; dot.color = Color.argb((255 * lit).toInt(), 255, 255, 255)
                c.drawCircle(bx - 2f * sx, by - 2f * sy, 2.2f * sx, dot)
            }
            c.restore()
        }
    }

    /** the soft lilac ring of light under the pad, as in his picture */
    private class GlowRing(ctx: Context) : View(ctx) {
        private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val oval = RectF()
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            val cx = w / 2f; val cy = h * .40f
            glow.shader = RadialGradient(cx, cy, w * .55f, intArrayOf(Color.argb(150, 196, 140, 255), Color.argb(40, 196, 140, 255), Color.TRANSPARENT), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP)
            ring.strokeWidth = h * .018f
            ring.color = Color.argb(150, 230, 210, 255)
            oval.set(cx - w * .42f, cy - h * .07f, cx + w * .42f, cy + h * .17f)
            c.drawOval(oval, ring)
        }
    }

    companion object { const val TILE_H = 170f }
}
