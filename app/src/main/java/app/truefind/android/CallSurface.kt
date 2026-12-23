package app.truefind.android

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

internal object CallSurface {
    // (one look, 23 Dec 2026: the call page is white like every page; it was a cream page with its own greys)
    val PAPER = One.PAGE
    val INK = One.INK
    val SUB = One.SUB
    val LINE = One.EDGE
    val SOFT = One.TINT
    val ACTIVE = One.TINT2
    val OFF = One.RED_BG
}

/** Only the ring animates: the photo, name and controls do not move with it. */
internal class CallPortraitWave(ctx: Context, waveColor: Int = One.PRI) : LoopView(ctx, 2000L) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = waveColor; style = Paint.Style.STROKE; strokeWidth = Ui.dp(1.45f)
    }
    private val path = Path()
    private val angles = DoubleArray(97) { PI * 2 * it / 96 }
    private val xs = DoubleArray(97) { cos(angles[it]) }
    private val ys = DoubleArray(97) { sin(angles[it]) }
    var on = true
        set(value) { if (field != value) { field = value; invalidate() } }

    override fun onDraw(c: Canvas) {
        if (!on) return
        val x = width / 2f; val y = height / 2f
        val max = minOf(x - Ui.dp(6f), (y - Ui.dp(6f)) / .83f)
        if (max <= 0f) return
        for (layer in 0..2) {
            val age = (t + 1f - layer * .105f) % 1f
            val rad = max * (.70 + age * .26)
            paint.alpha = (abs(sin(PI * age)) * (156 - 24 * layer)).toInt()
            path.rewind()
            for (i in angles.indices) {
                val r = rad + Ui.dp(1.65f) * sin(angles[i] * 3 + layer * .2) +
                    Ui.dp(1.5f) * sin(angles[i] * 5 - age * 2 * PI)
                val px = (x + r * xs[i]).toFloat()
                val py = (y + r * ys[i] * .82).toFloat()
                if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.close()
            c.drawPath(path, paint)
        }
    }
}

/** Filled front chat bubble, outline behind. Native vector, legible at toolbar size. */
internal class ReconnectGlyph(ctx: Context, private val ink: Int, private val paper: Int) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val rearTail = Path().apply { moveTo(15f, 19f); lineTo(20f, 22f); lineTo(20f, 18f) }
    private val frontTail = Path().apply { moveTo(3f, 12f); lineTo(3f, 17f); lineTo(8f, 13f); close() }
    override fun onDraw(c: Canvas) {
        c.save()
        c.scale(width / 24f, height / 24f)
        paint.color = ink; paint.style = Paint.Style.STROKE; paint.strokeWidth = 1.5f
        c.drawRoundRect(8f, 8f, 23f, 19f, 4f, 4f, paint)
        c.drawPath(rearTail, paint)
        paint.style = Paint.Style.FILL; paint.color = paper
        c.drawRoundRect(0f, 1f, 18f, 15f, 5f, 5f, paint)
        paint.color = ink
        c.drawRoundRect(1f, 2f, 17f, 14f, 4f, 4f, paint)
        c.drawPath(frontTail, paint)
        paint.color = paper; paint.strokeWidth = 1.2f
        c.drawLine(5f, 7f, 13f, 7f, paint)
        c.drawLine(5f, 10f, 10f, 10f, paint)
        c.restore()
    }
}
