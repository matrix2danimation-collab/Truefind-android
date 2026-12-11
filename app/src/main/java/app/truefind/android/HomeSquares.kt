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
        // the white pad (the same pad as the round Games button), tilted a little like his picture
        box.addView(HD.svg(ctx, GamePad.ICON).apply { rotation = -8f },
            FrameLayout.LayoutParams(m.pi(96f), m.pi(96f * GamePad.VB_H / GamePad.VB_W), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = m.pi(16f); leftMargin = m.pi(6f) })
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
        col.addView(HD.coin(ctx, true), LayoutParams(m.pi(44f), m.pi(44f)))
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
            c.drawCircle(cx, cy, w * .55f, glow)
            ring.strokeWidth = h * .018f
            ring.color = Color.argb(150, 230, 210, 255)
            oval.set(cx - w * .42f, cy - h * .07f, cx + w * .42f, cy + h * .17f)
            c.drawOval(oval, ring)
        }
    }

    companion object { const val TILE_H = 170f }
}
