package app.truefind.android

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

/**
 * The Reconnect chat's page (owner's picture, 30 Nov): white, with one deep purple panel over almost all of it.
 * The panel's top right corner is cut out — a white "notch" that holds the video call and voice call buttons —
 * and its other corners are round. The header (back, photo, name) and the messages sit on the purple.
 */
class ChatPanel(ctx: Context) : View(ctx) {
    companion object {
        /** the panel: theme 36 (owner, 1 Dec 2026) — the 36 ice blue (was #4D1D95, the picture's purple) */
        val PURPLE = T36.BG
        /** where the panel starts on the left, under the white strip at the top (dp) */
        const val TOP = 10f
        /** the notch: its width (the two round buttons and the room around them) and its depth (dp) */
        const val NOTCH_W = 124f
        const val NOTCH_H = 70f
        /** the two call buttons in the notch: their size and how far from the top (dp) */
        const val BTN = 46f
        const val BTN_TOP = 12f
        /** the panel's top-left corner, and the notch's three curves (dp) */
        private const val RADIUS = 28f
        private const val CURVE = 20f
    }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PURPLE }
    private val path = Path()
    private val box = RectF()

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { build(w.toFloat(), h.toFloat()) }

    private fun build(w: Float, h: Float) {
        path.reset()
        if (w <= 0f || h <= 0f) return
        val t = Ui.dp(TOP); val r = Ui.dp(RADIUS); val c = Ui.dp(CURVE)
        val nx = w - Ui.dp(NOTCH_W); val nh = Ui.dp(NOTCH_H)
        path.moveTo(0f, h)
        path.lineTo(0f, t + r)
        box.set(0f, t, 2 * r, t + 2 * r); path.arcTo(box, 180f, 90f)                  // top left (round)
        path.lineTo(nx - c, t)
        box.set(nx - 2 * c, t, nx, t + 2 * c); path.arcTo(box, 270f, 90f)              // down into the notch
        path.lineTo(nx, nh - c)
        box.set(nx, nh - 2 * c, nx + 2 * c, nh); path.arcTo(box, 180f, -90f)           // the notch's inner curve
        path.lineTo(w - c, nh)
        box.set(w - 2 * c, nh, w, nh + 2 * c); path.arcTo(box, 270f, 90f)              // top right (round)
        path.lineTo(w, h)
        path.close()
    }

    // theme 36 (owner, 1 Dec 2026): the faint snow doodles of the Ice Glass page inside the panel
    private val snow = SnowDrawable(null, Snow36.PAGE)

    override fun onDraw(c: Canvas) {
        c.drawColor(Color.WHITE)
        c.drawPath(path, paint)
        c.withSavedCanvas {
            c.clipPath(path)
            snow.setBounds(0, 0, width, height)
            snow.draw(c)
        }
    }
}
