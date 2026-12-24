package app.truefind.android

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import kotlin.math.max

/**
 * The stage of a SINGING room (owner, 24 Dec 2026, his approved picture): on a white page the mic band, one host on top,
 * under the host 4 people on the left (2 × 2) and 4 on the right (2 × 2) who sing against each other — no "Team A / B"
 * words — and the mic band again. The chat stays under it as in every live. Seats 0, 2, 4, 6 are the left side, 1, 3, 5, 7 the right.
 * The bands are still pictures (sing_band_top / _bottom): nothing here is drawn again and again.
 */
@SuppressLint("ViewConstructor")
class SingStage(ctx: Context, private val host: View, private val hostChip: View) : ViewGroup(ctx) {
    private val bandTop = band(R.drawable.sing_band_top)
    private val bandBottom = band(R.drawable.sing_band_bottom)
    private val seats = ArrayList<View>()
    private val side = Ui.dpi(12f)
    private val gap = Ui.dpi(5f)
    private val middle = Ui.dpi(18f)
    /** a short page (the keyboard is open): no bands, so the chat keeps its room */
    private var bands = true

    private companion object { val pool: java.util.concurrent.ExecutorService = java.util.concurrent.Executors.newSingleThreadExecutor() }

    init {
        clipChildren = false
        addView(bandTop); addView(host); addView(hostChip); addView(bandBottom)
    }

    private fun band(pic: Int) = ImageView(context).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        // (read away from the screen's thread: opening the room must not wait for them)
        val img = this
        val res = resources
        pool.execute {
            val b = try { android.graphics.BitmapFactory.decodeResource(res, pic, android.graphics.BitmapFactory.Options().apply { inScaled = false }) } catch (e: Throwable) { null }
            if (b != null) img.post { img.setImageBitmap(b) }
        }
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun addSeat(v: View) { seats.add(v); addView(v) }

    /** [pageH]: the whole room's height */
    fun fit(pageH: Int): Int { bands = pageH >= Ui.dpi(560f); return (pageH * if (!bands) 0.5f else if (pageH < Ui.dpi(690f)) 0.66f else 0.6f).toInt() }

    private fun exact(px: Int) = MeasureSpec.makeMeasureSpec(max(0, px), MeasureSpec.EXACTLY)
    private var hostH = 0
    private var seatW = 0
    private var seatH = 0
    private var topH = 0
    private var bottomH = 0

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val w = MeasureSpec.getSize(wSpec); val h = MeasureSpec.getSize(hSpec)
        // (the pictures are 390 × 60 and 390 × 66)
        topH = if (bands) w * 60 / 390 else 0
        bottomH = if (bands) w * 66 / 390 else 0
        val left = max(0, h - topH - bottomH - gap * (if (bands) 5 else 3))
        hostH = (left * 0.42f).toInt()
        seatH = (left - hostH) / 2
        seatW = (w - 2 * side - middle - 2 * gap) / 4
        bandTop.measure(exact(w), exact(topH)); bandBottom.measure(exact(w), exact(bottomH))
        host.measure(exact(w - 2 * side), exact(hostH))
        hostChip.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.AT_MOST), exact(Ui.dpi(32f)))
        seats.forEach { it.measure(exact(seatW), exact(seatH)) }
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        bandTop.layout(0, 0, w, topH)
        var y = topH + if (bands) gap else 0
        host.layout(side, y, w - side, y + hostH)
        hostChip.layout(w - side - gap - hostChip.measuredWidth, y + gap, w - side - gap, y + gap + hostChip.measuredHeight)
        y += hostH + gap
        seats.forEachIndexed { i, v ->
            val k = i / 2
            val x = (if (i % 2 == 0) side else side + 2 * seatW + gap + middle) + (k % 2) * (seatW + gap)
            val sy = y + (k / 2) * (seatH + gap)
            v.layout(x, sy, x + seatW, sy + seatH)
        }
        y += 2 * seatH + 2 * gap
        bandBottom.layout(0, y, w, y + bottomH)
    }
}
