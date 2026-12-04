package app.truefind.android

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import app.truefind.android.login.CssBox

/**
 * Home's first sliding box (owner, 4 Dec 2026, from his FRND-style design — "एज इट इज़"): Daily Free Coins on the
 * app's violet. DAILY FREE COINS (green) · the gold TF coin with a green tick · "10 coins" · "Claimed today ✓" and the
 * countdown pill "Next reward in 20h 48m 11s" (every second, only while Home is on screen) — or, when today's coins
 * are ready, "Ready to claim" and a green "Claim now" button that opens the claim pop-up (its confetti).
 * The number is the everyday amount the server gives (Control Center's daily coins, 10), never more.
 */
@SuppressLint("ViewConstructor")
class DailySlide(ctx: Context, private val m: Zm, private val onClaim: () -> Unit) : FrameLayout(ctx) {
    private val green = Color.parseColor("#3DFF7A")
    private val soft = Color.parseColor("#E6DEFF")
    private val amountText: TextView
    private val stateText: TextView
    private val tick: FrameLayout
    private val timerPill: LinearLayout
    private val timerWords: TextView
    private val claimBtn: android.view.View
    private val main = Handler(Looper.getMainLooper())
    private var nextAt = 0L
    private var ready = false
    private var known = false
    private var running = false
    private val clock = object : Runnable {
        override fun run() { paintTimer(); if (running && !ready) main.postDelayed(this, 1000) }
    }

    init {
        background = HD.BoxBg(intArrayOf(Color.parseColor("#6C3CF0"), Color.parseColor("#4B1FC2"), Color.parseColor("#2E0F7E")), Color.TRANSPARENT)
        setPadding(m.pi(16f), m.pi(16f), m.pi(16f), m.pi(14f))
        clipChildren = false

        // three small sparkles at the top right (two gold, one green)
        fun spark(col: String, size: Float, right: Float, top: Float) = addView(HD.svg(ctx, HD.sparkle(col)).apply { alpha = .9f },
            LayoutParams(m.pi(size), m.pi(size), Gravity.TOP or Gravity.END).apply { rightMargin = m.pi(right); topMargin = m.pi(top) })
        spark("#FFD84D", 20f, 2f, -2f)
        spark("#FFD84D", 11f, 30f, 20f)
        spark("#3DFF7A", 9f, 58f, 0f)

        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(HD.boxLabel(ctx, m, "DAILY FREE COINS", "#3DFF7A"))
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; clipChildren = false }
        // the big gold TF coin with its green tick (shown once today's coins are claimed)
        val coinBox = FrameLayout(ctx).apply { clipChildren = false }
        coinBox.addView(HD.coin(ctx, true), LayoutParams(m.pi(54f), m.pi(54f), Gravity.CENTER))
        tick = FrameLayout(ctx).apply {
            background = CssBox(HD.GREEN, 11f * m.z, 2.5f * m.z, Color.parseColor("#4B1FC2"))
            addView(HD.svg(ctx, TICK, Color.WHITE), LayoutParams(m.pi(11f), m.pi(11f), Gravity.CENTER))
            visibility = GONE
        }
        coinBox.addView(tick, LayoutParams(m.pi(22f), m.pi(22f), Gravity.BOTTOM or Gravity.END).apply { rightMargin = -m.pi(4f); bottomMargin = -m.pi(4f) })
        row.addView(coinBox, LinearLayout.LayoutParams(m.pi(54f), m.pi(54f)))
        val words = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        amountText = HD.tx(ctx, m, "10 coins", 24f, Color.WHITE, 900)
        words.addView(amountText)
        stateText = HD.tx(ctx, m, " ", 13f, green, 700)
        words.addView(stateText, LinearLayout.LayoutParams(-2, -2).apply { topMargin = m.pi(2f) })
        row.addView(words, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = m.pi(12f) })
        col.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = m.pi(10f) })
        addView(col, LayoutParams(-1, -2))

        // the foot: the countdown pill, or the Claim button when the coins are ready
        timerPill = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            background = CssBox(Color.argb(31, 255, 255, 255), 16f * m.z, 1f * m.z, Color.argb(46, 255, 255, 255))
        }
        timerPill.addView(HD.svg(ctx, CLOCK, soft), LinearLayout.LayoutParams(m.pi(15f), m.pi(15f)).apply { rightMargin = m.pi(6f) })
        timerWords = HD.tx(ctx, m, " ", 13f, soft, 600)
        timerPill.addView(timerWords)
        addView(timerPill, LayoutParams(-1, m.pi(40f), Gravity.BOTTOM))
        claimBtn = HD.boxButton(ctx, m, "Claim now", green, Color.parseColor("#052E16")) { onClaim() }
        claimBtn.visibility = GONE
        addView(claimBtn, LayoutParams(-1, m.pi(40f), Gravity.BOTTOM))
        contentDescription = "Daily free coins"
    }

    /** the server's daily coins (null: not known yet) */
    fun set(d: HomeScreen.Daily?, claiming: Boolean) {
        known = d != null
        val amount = d?.let { if (it.base > 0) it.base else it.amount } ?: 10
        val a = "$amount coins"
        if (amountText.text.toString() != a) amountText.text = a
        nextAt = d?.nextAt ?: 0L
        ready = d?.ready == true || (d != null && nextAt > 0 && System.currentTimeMillis() >= nextAt)
        paint(claiming)
        restartClock()
    }

    private fun paint(claiming: Boolean = false) {
        tick.visibility = if (known && !ready) VISIBLE else GONE
        val st = when { !known -> " "; claiming -> "Claiming…"; ready -> "Ready to claim"; else -> "Claimed today ✓" }
        if (stateText.text.toString() != st) stateText.text = st
        claimBtn.visibility = if (known && ready) VISIBLE else GONE
        timerPill.visibility = if (known && ready) GONE else VISIBLE
        paintTimer()
    }

    private fun paintTimer() {
        if (!known) { timerWords.text = "Next reward in …"; return }
        val left = (nextAt - System.currentTimeMillis()) / 1000
        if (left <= 0 && !ready && nextAt > 0) { ready = true; paint(); return }
        val h = left / 3600; val mi = (left % 3600) / 60; val s = left % 60
        val t = android.text.SpannableStringBuilder("Next reward in ")
        val st = t.length
        t.append("${h}h ${mi}m ${s}s")
        t.setSpan(android.text.style.ForegroundColorSpan(Color.WHITE), st, t.length, 0)
        t.setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), st, t.length, 0)
        timerWords.text = t
    }

    private fun restartClock() {
        main.removeCallbacks(clock)
        running = isAttachedToWindow && isShown
        if (running && !ready) main.post(clock)
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); restartClock() }
    override fun onDetachedFromWindow() { running = false; main.removeCallbacks(clock); super.onDetachedFromWindow() }
    override fun onVisibilityChanged(changedView: android.view.View, visibility: Int) { super.onVisibilityChanged(changedView, visibility); restartClock() }

    companion object {
        const val TICK = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="4" stroke-linecap="round" stroke-linejoin="round"><path d="M5 12l5 5 9-10"/></svg>"""
        const val CLOCK = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"><circle cx="12" cy="13" r="8"/><path d="M12 9v4l3 2M9 2h6"/></svg>"""
    }
}
