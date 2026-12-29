package app.truefind.android

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView

/**
 * Home's last box, Share True Find (owner, 29 Dec 2026, his pick A "सुनहरा डिब्बा" of four; before it a green poster): a golden
 * box with his 3D coins big at the right, the reward (the server's number) and a black Share. Only the button shares.
 */
@SuppressLint("ViewConstructor")
class HomeActivities(ctx: Context, private val m: Zm, share: () -> Unit) : FrameLayout(ctx) {
    private val reward: TextView = HD.tx(ctx, m, "", 14f, BROWN2, 900).apply { maxLines = 2; ellipsize = null }

    init {
        clipChildren = false
        val box = FrameLayout(ctx)
        box.addView(Gold(ctx), LayoutParams(-1, -1))
        box.addView(One.title(ctx, "Share\nTrue Find", 28f * m.z, BROWN).apply { maxLines = 2; ellipsize = null; includeFontPadding = false; setLineSpacing(0f, .92f) },
            LayoutParams(-2, -2).apply { leftMargin = m.pi(20f); topMargin = m.pi(24f) })
        box.addView(reward, LayoutParams(m.pi(176f), -2).apply { leftMargin = m.pi(20f); topMargin = m.pi(94f) })
        val b = One.btn(ctx, "Share", "black", size = 15.5f * m.z) { share() }
        b.contentDescription = "Share True Find"
        box.addView(b, LayoutParams(m.pi(124f), m.pi(42f)).apply { leftMargin = m.pi(20f); topMargin = m.pi(132f) })
        addView(box, LayoutParams(-1, m.pi(H)).apply { leftMargin = m.pi(16f); rightMargin = m.pi(16f) })
        setShare(0)
    }
    fun setShare(coins: Int) { reward.text = if (coins > 0) "${GiftSheet.coins(coins)} when a friend buys" else "Coins when a friend buys" }

    /** the golden box with the coins, painted once a size (nothing in it moves) */
    private inner class Gold(ctx: Context) : View(ctx) {
        private var pic: Bitmap? = null
        private val p = Paint(Paint.FILTER_BITMAP_FLAG)
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            if (w <= 0 || h <= 0) return
            val app = context.applicationContext
            Api.async({ try { paint(app, w, h) } catch (e: Throwable) { null } }) { b -> if (b != null && b.width == width) { pic = b; invalidate() } }
        }
        private fun paint(ctx: Context, w: Int, h: Int): Bitmap {
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            val r = m.px(28f)
            val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), Ui.c("#FFE7B0"), Ui.c("#FFC85A"), Shader.TileMode.CLAMP) }
            c.drawRoundRect(0f, 0f, w.toFloat(), h.toFloat(), r, r, fill)
            BitmapFactory.decodeResource(ctx.resources, R.drawable.tf_share_coins, BitmapFactory.Options().apply { inScaled = false })?.let { b ->
                val cw = minOf(m.px(170f), w - m.px(180f)); val ch = cw * b.height / b.width
                val x = w - cw + m.px(6f); val y = m.px(24f) + (m.px(126f) - ch) / 2f
                // (cut at the box's round edge)
                c.clipPath(android.graphics.Path().apply { addRoundRect(0f, 0f, w.toFloat(), h.toFloat(), r, r, android.graphics.Path.Direction.CW) })
                val at = IntArray(2)
                val sm = Bitmap.createScaledBitmap(b, cw.toInt().coerceAtLeast(1), ch.toInt().coerceAtLeast(1), true)
                val a = sm.extractAlpha(Paint().apply { maskFilter = BlurMaskFilter(m.px(7f), BlurMaskFilter.Blur.NORMAL) }, at)
                c.drawBitmap(a, x + at[0], y + at[1] + m.px(9f), Paint().apply { color = Color.argb(77, 120, 70, 0) })
                c.drawBitmap(sm, x, y, p)
            }
            return out
        }
        override fun onDraw(c: Canvas) {
            pic?.let { c.drawBitmap(it, 0f, 0f, p); return }
            p.color = Ui.c("#FFDA8C"); c.drawRoundRect(RectF(0f, 0f, width.toFloat(), height.toFloat()), m.px(28f), m.px(28f), p)
        }
    }

    private companion object {
        const val H = 188f
        val BROWN = Ui.c("#4A2A00")
        val BROWN2 = Ui.c("#7A4B00")
    }
}
