package app.truefind.android

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * ONLINE — a girl's screen while she is online (owner, 2 Dec 2026: "वो एक फाइंड मैच में चली जाएगी…"; its look since
 * 28 Dec 2026: his pick 13 C): light green, "You're online" and for how long, her open face in soft green circles that breathe,
 * "Finding a match…", today's ₹ and the ₹ to collect, and "Slide to go offline".
 *  - Random / Explore calls connect by themselves while it shows (no ring, no Accept — CallManager picks them up);
 *    after each call she comes back here.
 *  - Leaving it (Back, the slide, another page, closing True Find) sets her offline — GoOnlineScreen does that.
 *  - It keeps the phone's screen on.
 */
@SuppressLint("ViewConstructor")
class FindingView(ctx: Context, private val onOffline: () -> Unit) : FrameLayout(ctx) {
    companion object {
        /** the page's top (the strip under the clock follows it) and its foot */
        val TOP = One.GREEN_BG
        val BOTTOM = Color.WHITE
        private val WAVE = Ui.c("#7FD9B4")
    }

    private val since: TextView
    private val today = Money.amount(ctx, "₹–", 21f)
    private val due = Money.amount(ctx, "₹–", 21f)
    private val face: OpenFace
    private var sinceMs = 0L

    init {
        isClickable = true; isFocusable = true
        keepScreenOn = true
        setBackgroundColor(BOTTOM)
        contentDescription = "You are online. Finding a match"
        clipChildren = false
        // the light green fades into white under her face
        addView(View(ctx).apply { background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(TOP, BOTTOM)) }, LayoutParams(-1, Ui.dpi(520f)))

        val wide = resources.displayMetrics.widthPixels / Ui.density
        val col = Tf.col(ctx, Gravity.CENTER_HORIZONTAL).apply { clipChildren = false; clipToPadding = false }
        addView(col, LayoutParams(-1, -1))
        val on = Tf.row(ctx, Gravity.CENTER)
        on.addView(PingDot(ctx, One.ONLINE, Ui.dp(10f), 1600L, 2.4f, .7f, 1f), Tf.ll(Ui.dpi(26f), Ui.dpi(26f), r = 1f))
        on.addView(One.title(ctx, "You’re online", 24f, One.GREEN))
        col.addView(on, Tf.ll(t = 18f))
        since = Tf.t(ctx, "", 14.5f, One.SUB, false).apply { gravity = Gravity.CENTER }
        col.addView(since, Tf.ll(t = 2f))

        // her face in the middle of the breathing circles, a voice wave at each side
        val size = min(196f, wide * .5f)
        val mid = FrameLayout(ctx).apply { clipChildren = false }
        mid.addView(Circles(ctx, size), LayoutParams(-1, -1))
        face = OpenFace(ctx, size)
        mid.addView(face, LayoutParams(-2, -2, Gravity.CENTER))
        val bars = floatArrayOf(8f, 16f, 28f, 40f, 24f, 34f, 18f)
        mid.addView(TalkWave(ctx, bars, WAVE, 3.4f, 4.6f).apply { this.on = true }, LayoutParams(-2, -2, Gravity.CENTER_VERTICAL or Gravity.START).apply { leftMargin = Ui.dpi(wide * .07f) })
        mid.addView(TalkWave(ctx, bars.reversedArray(), WAVE, 3.4f, 4.6f).apply { this.on = true }, LayoutParams(-2, -2, Gravity.CENTER_VERTICAL or Gravity.END).apply { rightMargin = Ui.dpi(wide * .07f) })
        col.addView(mid, LinearLayout.LayoutParams(-1, 0, 1f))

        col.addView(One.title(ctx, "Finding a match…", 27f).apply { gravity = Gravity.CENTER }, Tf.ll(Tf.M, Tf.W))
        col.addView(Tf.t(ctx, "Keep the app open. Calls connect by themselves.", 14.5f, One.SUB, false).lineH(20f).apply { gravity = Gravity.CENTER }, Tf.ll(Tf.M, Tf.W, l = 20f, t = 6f, r = 20f))

        val cells = Tf.row(ctx)
        fun cell(v: TextView, label: String) = cells.addView(Tf.col(ctx, Gravity.CENTER).apply {
            background = One.card(18f); setPadding(Ui.dpi(4f), Ui.dpi(12f), Ui.dpi(4f), Ui.dpi(12f))
            addView(v, Tf.ll()); addView(Tf.t(ctx, label, 12.5f, One.SUB, false), Tf.ll(t = 2f))
        }, Tf.ll(0, Tf.W, 1f, l = if (cells.childCount > 0) 10f else 0f))
        cell(today, "Today"); cell(due, "To collect")
        col.addView(cells, Tf.ll(Tf.M, Tf.W, l = One.SIDE, t = 28f, r = One.SIDE))
        col.addView(SlideButton.offline(ctx) { onOffline() }, Tf.ll(Tf.M, Ui.dpi(SlideButton.H), l = One.SIDE, t = 40f, r = One.SIDE, b = 30f))
    }

    /** her picture, when she went online (the phone's clock), today's ₹ and what waits to be collected */
    fun bind(raw: String, onlineSinceMs: Long, todayText: String, dueText: String) {
        face.set(raw, tone = Ui.c("#A7E6C2"))
        sinceMs = onlineSinceMs
        today.text = todayText; due.text = dueText
        minute()
    }

    /** "25 minutes" counts on */
    fun minute() {
        val m = if (sinceMs > 0) maxOf(0L, (System.currentTimeMillis() - sinceMs) / 60_000L) else 0L
        val s = when { m < 1 -> "Just now"; m == 1L -> "1 minute"; m < 60 -> "$m minutes"; m % 60 == 0L -> "${m / 60} h"; else -> "${m / 60} h ${m % 60} min" }
        if (since.text.toString() != s) since.text = s
    }

    /** three soft green circles round her face that breathe one after the other, and a thin ring going out: it is searching */
    private class Circles(ctx: Context, private val face: Float) : LoopView(ctx, 3600L) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = One.ONLINE }
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = One.ONLINE; strokeWidth = Ui.dp(2f) }
        override fun onDraw(c: Canvas) {
            val cx = width / 2f; val cy = height / 2f
            val k = min(1.06f, height / Ui.dp(face * 2.12f))
            val r = floatArrayOf(face * 1.09f, face * .84f, face * .595f); val a = floatArrayOf(.07f, .09f, .12f)
            for (i in 0..2) {
                val b = 1f + .03f * sin(2 * PI * (t + i * .16)).toFloat()
                fill.alpha = (255 * a[i]).toInt()
                c.drawCircle(cx, cy, Ui.dp(r[i]) * k * b, fill)
            }
            val f = (t * 2f) % 1f
            ring.alpha = (90 * (1f - f) * min(1f, f * 6f)).toInt()
            c.drawCircle(cx, cy, Ui.dp(r[2] + (r[0] - r[2]) * f) * k, ring)
        }
    }
}
