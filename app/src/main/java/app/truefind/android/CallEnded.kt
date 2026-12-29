package app.truefind.android

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView

/**
 * "Call ended" (owner, 28 Dec 2026, his pick 11 B of three): a white ticket with the other person's open face coming out of its
 * top, how long the talk was and the coins it used (she: what she earned), and under the tear line the stars and Reconnect.
 * The stars are part of the ticket, so no second pop-up comes after a call.
 */
@SuppressLint("ViewConstructor")
internal class EndedTicket(ctx: Context, onBack: () -> Unit, onReconnect: () -> Unit, private val onCoins: () -> Unit,
                           private val onStars: (Int) -> Unit, private val onReport: (Int) -> Unit) : FrameLayout(ctx) {
    private val face = OpenFace(ctx, FACE)
    private val time = value("00:00")
    private val money = value("0")
    private val coin = HD.coin(ctx)
    private val moneyWord = CallKit.t(ctx, "coins used", 13f, One.SUB, 400)
    private val moneyBox = Tf.col(ctx, Gravity.CENTER_HORIZONTAL)
    private val split = View(ctx).apply { setBackgroundColor(One.EDGE) }
    private val more = One.btn(ctx, "Add coins", "second", CallKit.lu(Lu.Wallet, 16f, One.DEEP)) { onCoins() }
    private val rate = Tf.col(ctx, Gravity.CENTER_HORIZONTAL)
    private val ask = CallKit.t(ctx, "", 15.5f, One.INK, 700).apply { gravity = Gravity.CENTER; maxLines = 2 }
    private val stars = ArrayList<ImageView>()
    private val report = CallKit.t(ctx, "", 13.5f, One.RED, 700).apply { gravity = Gravity.CENTER; visibility = GONE }
    private var picked = 0
    private var closed = false
    private var who = ""

    private fun value(s: String) = CallKit.t(context, s, 22f, One.INK, 700).apply { fontFeatureSettings = "tnum" }

    init {
        setBackgroundColor(One.SCRIM)
        isClickable = true
        visibility = GONE
        val scroll = ScrollView(ctx).apply { isFillViewport = true; isVerticalScrollBarEnabled = false; overScrollMode = OVER_SCROLL_NEVER; clipChildren = false }
        val col = Tf.col(ctx, Gravity.CENTER).apply { clipChildren = false; clipToPadding = false; setPadding(Ui.dpi(28f), Ui.dpi(16f), Ui.dpi(28f), Ui.dpi(8f)) }
        scroll.addView(col, LayoutParams(-1, -2))
        addView(scroll, LayoutParams(-1, -1))
        val holder = FrameLayout(ctx).apply { clipChildren = false }
        val ticket = Paper(ctx)
        holder.addView(ticket, LayoutParams(-1, -2).apply { topMargin = Ui.dpi(UP) })
        holder.addView(face, LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        col.addView(holder, LinearLayout.LayoutParams(minOf(Ui.dpi(360f), resources.displayMetrics.widthPixels - Ui.dpi(56f)), -2))

        // over the tear line: how long, how much
        val top = ticket.top
        top.setPadding(Ui.dpi(20f), Ui.dpi(FACE - UP + 12f), Ui.dpi(20f), Ui.dpi(28f))
        top.addView(One.title(ctx, "Call ended", 27f), Tf.ll())
        val box = Tf.row(ctx).apply { background = Tf.box(One.SOFT, 18f); setPadding(Ui.dpi(6f), Ui.dpi(11f), Ui.dpi(6f), Ui.dpi(11f)) }
        val t = Tf.col(ctx, Gravity.CENTER_HORIZONTAL)
        t.addView(time, Tf.ll()); t.addView(CallKit.t(ctx, "talk time", 13f, One.SUB, 400), Tf.ll(t = 2f))
        box.addView(t, Tf.ll(0, Tf.W, 1f))
        box.addView(split, Tf.ll(Ui.dpi(1f), Ui.dpi(40f)))
        val m = Tf.row(ctx, Gravity.CENTER)
        m.addView(coin, Tf.ll(Ui.dpi(20f), Ui.dpi(20f), r = 6f)); m.addView(money)
        moneyBox.addView(m, Tf.ll()); moneyBox.addView(moneyWord, Tf.ll(t = 2f))
        box.addView(moneyBox, Tf.ll(0, Tf.W, 1f))
        top.addView(box, Tf.ll(Tf.M, Tf.W, t = 15f))
        top.addView(more, Tf.ll(Tf.M, Ui.dpi(44f), t = 12f))

        // under it: the stars and Reconnect
        val low = ticket.low
        low.setPadding(Ui.dpi(18f), Ui.dpi(18f), Ui.dpi(18f), Ui.dpi(20f))
        rate.addView(ask, Tf.ll(Tf.M, Tf.W))
        val row = Tf.row(ctx, Gravity.CENTER).apply { clipChildren = false; clipToPadding = false }
        for (n in 1..5) row.addView(ImageView(ctx).apply {
            scaleType = ImageView.ScaleType.CENTER
            contentDescription = "$n star${if (n > 1) "s" else ""}"
            setOnClickListener { if (!closed) { pick(n); onStars(n) } }
            stars.add(this)
        }, Tf.ll(Ui.dpi(45f), Ui.dpi(46f)))
        rate.addView(row, Tf.ll(Tf.M, Tf.W, t = 4f))
        report.setOnClickListener { onReport(picked) }
        rate.addView(report, Tf.ll(Tf.M, Ui.dpi(34f)))
        low.addView(rate, Tf.ll(Tf.M, Tf.W, b = 12f))
        low.addView(Tf.row(ctx, Gravity.CENTER).apply {
            background = One.btnBg()
            addView(ReconnectGlyph(ctx, Color.WHITE, One.PRI), Tf.ll(Ui.dpi(25f), Ui.dpi(25f), r = 8f))
            addView(CallKit.t(ctx, "Reconnect", 16.5f, Color.WHITE, 700))
            contentDescription = "Reconnect"
            setOnClickListener { onReconnect() }
            Ui.pressable(this, .97f)
        }, Tf.ll(Tf.M, Ui.dpi(One.BTN)))
        col.addView(CallKit.t(ctx, "Back", 16.5f, Color.WHITE, 700).apply { gravity = Gravity.CENTER; setOnClickListener { onBack() }; Ui.pressable(this, .97f) },
            Tf.ll(Ui.dpi(160f), Ui.dpi(48f), t = 12f))
        paint()
    }

    /** [charged]: coins the call used (the one who pays); [earned]: ₹ of the one who earns; both < 0: neither is shown */
    fun bind(photo: String, name: String, seconds: Long, charged: Long, earned: Double, addCoins: Boolean, rateable: Boolean) {
        face.set(photo)
        who = CallKit.firstName(name).ifEmpty { "them" }
        time.text = CallKit.fmtLeft(seconds)
        val paid = charged >= 0; val got = earned >= 0
        coin.visibility = if (paid) VISIBLE else GONE
        money.text = if (paid) wRupees(charged) else if (got) String.format(java.util.Locale.US, "₹%.2f", earned) else ""
        moneyWord.text = if (paid) "coins used" else "you earned"
        val g = if (paid || got) VISIBLE else GONE
        moneyBox.visibility = g; split.visibility = g
        more.visibility = if (addCoins) VISIBLE else GONE
        if (!closed && picked == 0) { ask.text = "How was your call with $who?"; rate.visibility = if (rateable) VISIBLE else GONE }
    }

    private fun paint() = stars.forEachIndexed { i, v ->
        val on = i < picked
        v.setImageDrawable(STAR(on))
    }
    /** the picked stars pop in one by one (his ask of 30 Nov) */
    fun pick(n: Int) {
        picked = n
        paint()
        ask.text = CallSheets.STAR_WORDS[n]
        report.text = "Something wrong? Report $who"
        report.visibility = if (n <= 2) VISIBLE else GONE
        stars.forEachIndexed { i, v ->
            v.animate().cancel(); v.scaleX = 1f; v.scaleY = 1f; v.alpha = 1f
            if (i < n) {
                v.scaleX = 0.6f; v.scaleY = 0.6f; v.alpha = 0.35f
                v.animate().setStartDelay(i * 90L).alpha(1f).scaleX(1.3f).scaleY(1.3f).setDuration(140).withEndAction {
                    v.animate().setStartDelay(0).scaleX(1f).scaleY(1f).setDuration(170).start()
                }.start()
            }
        }
    }
    /** the stars were sent: they stay as they are */
    fun thanks() { closed = true; ask.text = "Thanks for your feedback"; report.visibility = GONE }
    /** they could not be sent: they can be tapped again */
    fun again(text: String) { closed = false; ask.text = text }
    /** nothing to rate (rated already, or too old) */
    fun noStars() { if (picked == 0) rate.visibility = GONE }

    /** the ticket's paper: round corners, two half-round cuts where its dashed tear line runs */
    private class Paper(ctx: Context) : LinearLayout(ctx) {
        val top = Tf.col(ctx, Gravity.CENTER_HORIZONTAL)
        val low = Tf.col(ctx, Gravity.CENTER_HORIZONTAL)
        private val path = Path()
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        private val dash = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = One.TINT2; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeWidth = Ui.dp(2.2f); pathEffect = DashPathEffect(floatArrayOf(Ui.dp(7f), Ui.dp(7f)), 0f) }
        private val tear = Path()
        init {
            orientation = VERTICAL
            isClickable = true
            setWillNotDraw(false)
            addView(top, LayoutParams(-1, -2)); addView(low, LayoutParams(-1, -2))
        }
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            super.onLayout(changed, l, t, r, b)
            val w = (r - l).toFloat(); val h = (b - t).toFloat(); val y = top.bottom.toFloat(); val cut = Ui.dp(12f)
            val holes = Path().apply { addCircle(0f, y, cut, Path.Direction.CW); addCircle(w, y, cut, Path.Direction.CW) }
            path.reset(); path.addRoundRect(RectF(0f, 0f, w, h), Ui.dp(28f), Ui.dp(28f), Path.Direction.CW); path.op(holes, Path.Op.DIFFERENCE)
            tear.reset(); tear.moveTo(Ui.dp(24f), y); tear.lineTo(w - Ui.dp(24f), y)
        }
        override fun onDraw(c: Canvas) { c.drawPath(path, fill); c.drawPath(tear, dash) }
    }

    companion object {
        /** the face's size, and how much of it stands over the ticket (dp) */
        const val FACE = 176f
        const val UP = 86f
        private const val STAR_PATH = "M12 2.6l2.9 5.9 6.5.95-4.7 4.58 1.11 6.47L12 17.45l-5.81 3.05 1.11-6.47L2.6 9.45l6.5-.95z"
        @Suppress("FunctionName") private fun STAR(on: Boolean) = SvgDrawable(Svg.of("<svg viewBox=\"0 0 24 24\"><path d=\"$STAR_PATH\" fill=\"${if (on) "#FFC83D" else "#FFFFFF"}\" stroke=\"${if (on) "#F0A90B" else "#B9ADE8"}\" stroke-width=\"1.7\" stroke-linejoin=\"round\"/></svg>"), 34f, 34f)
    }
}
