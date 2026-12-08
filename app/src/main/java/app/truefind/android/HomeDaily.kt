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

/**
 * Daily Free Coins as a small strip (owner, 4 Dec 2026): the big Daily box made into one slim, eye-catching line under
 * Audio Lounges — the app's violet, the gold TF coin (a green tick once claimed), "Daily Free Coins" and under it
 * "N coins ready for you" or "Claimed ✓ · Next in 9h 29m 53s" (every second, only while it is on screen); at the right
 * a neon-green "Collect" when today's coins are ready (it opens the claim pop-up with its confetti).
 */
@SuppressLint("ViewConstructor")
class DailyStrip(ctx: Context, private val m: Zm, private val onClaim: () -> Unit, private val onShare: () -> Unit = {}) : FrameLayout(ctx) {
    // owner, 8 Dec 2026: the strip in his picture — warm cream box, brown title, green line, green Collect / Share
    private val green = Color.parseColor("#16803E")
    private val soft = Color.parseColor("#16803E")
    private val line2: TextView
    private val title: TextView
    /** Refer & Earn's coins per friend (the server's own number; 0 = not known yet) */
    private var reward = 0
    private val tick: FrameLayout
    private val collect: TextView
    /** the Collect button (its green pill) with the glint over it */
    private val collectBox: FrameLayout
    private val main = Handler(Looper.getMainLooper())
    private var nextAt = 0L
    private var ready = false
    private var known = false
    private var amount = 10
    private var claiming = false
    private var running = false
    private val clock = object : Runnable {
        override fun run() { paint(); if (running && known && !ready) main.postDelayed(this, 1000) }
    }

    init {
        // owner, 8 Dec 2026: exactly his picture — a cream-to-honey box (#FFF8E0 → #FFE9B3) with a thin white edge
        background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(Color.parseColor("#FFF8E0"), Color.parseColor("#FFF0C6"), Color.parseColor("#FFE9B3"))).apply {
            cornerRadius = m.px(20f); setStroke(m.pi(1.5f), Color.parseColor("#FFFEFA"))
        }
        elevation = m.px(3f)
        outlineSpotShadowColorCompat(Color.parseColor("#F59E0B"))
        setPadding(m.pi(12f), m.pi(11f), m.pi(12f), m.pi(11f))
        clipChildren = false
        // two small sparkles (gold, lavender) left of the button
        addView(HD.svg(ctx, HD.sparkle("#F5B82E")).apply { alpha = .95f }, LayoutParams(m.pi(12f), m.pi(12f), Gravity.TOP or Gravity.END).apply { rightMargin = m.pi(104f); topMargin = m.pi(1f) })
        addView(HD.svg(ctx, HD.sparkle("#A78BFA")).apply { alpha = .9f }, LayoutParams(m.pi(8f), m.pi(8f), Gravity.BOTTOM or Gravity.END).apply { rightMargin = m.pi(118f); bottomMargin = m.pi(1f) })

        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; clipChildren = false }
        val coinBox = FrameLayout(ctx).apply { clipChildren = false }
        coinBox.addView(HD.coin(ctx, true), LayoutParams(m.pi(38f), m.pi(38f), Gravity.CENTER))
        tick = FrameLayout(ctx).apply {
            background = CssBox(HD.GREEN, 8f * m.z, 2f * m.z, Color.parseColor("#FFF0C6"))
            addView(HD.svg(ctx, DailySlide.TICK, Color.WHITE), LayoutParams(m.pi(8f), m.pi(8f), Gravity.CENTER))
            visibility = GONE
        }
        coinBox.addView(tick, LayoutParams(m.pi(16f), m.pi(16f), Gravity.BOTTOM or Gravity.END).apply { rightMargin = -m.pi(3f); bottomMargin = -m.pi(3f) })
        row.addView(coinBox, LinearLayout.LayoutParams(m.pi(38f), m.pi(38f)))
        val words = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        title = HD.tx(ctx, m, "Daily Free Coins", 16f, Color.parseColor("#78350F"), 900).apply { maxLines = 1 }
        words.addView(title)
        line2 = HD.tx(ctx, m, " ", 12.5f, soft, 700).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        words.addView(line2, LinearLayout.LayoutParams(-2, -2).apply { topMargin = m.pi(1f) })
        row.addView(words, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = m.pi(10f) })
        collect = HD.tx(ctx, m, "Collect", 15f, Color.WHITE, 900).apply {
            gravity = Gravity.CENTER
            setPadding(m.pi(20f), 0, m.pi(20f), 0)
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        // the green pill with a diagonal glint sweeping across it every few seconds (owner, 5 Dec 2026)
        collectBox = FrameLayout(ctx).apply {
            background = greenPill()
            clipToOutline = true
            outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
            contentDescription = "Collect daily free coins"
            setOnClickListener { tapped() }
            visibility = GONE
        }
        collectBox.addView(collect, LayoutParams(-2, -1, Gravity.CENTER))
        // (owner, 7 Dec 2026: no shine on this button — only the Video Lounge Join shines)
        Ui.pressable(collectBox)   // owner, 8 Dec 2026: Collect / Share sinks in when pressed and springs back (7 Dec: none)
        row.addView(collectBox, LinearLayout.LayoutParams(-2, m.pi(37f)).apply { leftMargin = m.pi(8f) })
        addView(row, LayoutParams(-1, -2, Gravity.CENTER_VERTICAL))
        contentDescription = "Daily free coins"
        // owner, 8 Dec 2026: Share works only from its green button — a tap elsewhere on the strip shares nothing
        // (Collect still works from the whole strip, as before)
        setOnClickListener { if (!sharing) tapped() }
        Ui.noPress(this)   // owner, 7 Dec 2026: no smooth press motion on the Daily / Share strip
    }

    /** the server's daily coins (null: not known yet) */
    /**
     * owner, 5 Dec 2026: once today's coins are collected, the same strip (same size) turns into a Share strip — share
     * the app; a friend who joins with my invite brings the Refer & Earn coins — until the next day's coins are ready
     */
    private val sharing: Boolean get() = known && !ready && !claiming
    /** the green button of his picture (light green on top, deeper below) — the same for Collect and Share */
    private fun greenPill() = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
        intArrayOf(Color.parseColor("#44D779"), Color.parseColor("#2DBD61"), Color.parseColor("#18A54C"))).apply { cornerRadius = m.px(999f) }
    private var sharedLook = false
    private fun tapped() { if (sharing) onShare() else if (ready && !claiming) onClaim() }
    fun setShare(coins: Int) { if (coins != reward) { reward = coins; paint() } }

    fun set(d: HomeScreen.Daily?, claiming: Boolean) {
        known = d != null
        this.claiming = claiming
        amount = d?.let { if (it.base > 0) it.base else it.amount } ?: 10
        nextAt = d?.nextAt ?: 0L
        ready = d?.ready == true || (d != null && nextAt > 0 && System.currentTimeMillis() >= nextAt)
        paint()
        restartClock()
    }

    private fun paint() {
        if (known && !ready && nextAt > 0 && System.currentTimeMillis() >= nextAt) ready = true
        tick.visibility = GONE
        collectBox.visibility = if (known && (ready || sharing)) VISIBLE else GONE
        collect.text = if (claiming) "…" else if (sharing) "Share" else "Collect"
        // owner, 8 Dec 2026 (replaces the gold Share of 7 Dec): Share looks the same as Collect — the green button of his picture
        if (sharedLook != sharing) sharedLook = sharing
        title.text = if (sharing) "Share True Find" else "Free Coins"
        collectBox.contentDescription = if (sharing) "Share True Find" else "Collect daily free coins"
        contentDescription = title.text
        val t = android.text.SpannableStringBuilder()
        when {
            sharing -> {
                if (reward > 0) {
                    t.append("Get ")
                    val st = t.length
                    t.append("$reward coins")
                    t.setSpan(android.text.style.ForegroundColorSpan(Color.parseColor("#B45309")), st, t.length, 0)   // (deep gold, as the coins, readable on cream)
                    t.setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), st, t.length, 0)
                    t.append(" per friend who recharges")   // (Refer & Earn pays after the friend's first recharge)
                } else t.append("Invite friends, earn free coins")
            }
            !known -> t.append("Free coins for new members")
            claiming -> t.append("Collecting…")
            ready -> { t.append("$amount coins ready for you"); t.setSpan(android.text.style.ForegroundColorSpan(green), 0, t.length, 0) }
            else -> {
                t.append("Claimed ✓ · Next in ")
                val st = t.length
                val left = ((nextAt - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
                t.append("${left / 3600}h ${(left % 3600) / 60}m ${left % 60}s")
                t.setSpan(android.text.style.ForegroundColorSpan(Color.parseColor("#B45309")), st, t.length, 0)
                t.setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), st, t.length, 0)
            }
        }
        line2.text = t
    }

    private fun restartClock() {
        main.removeCallbacks(clock)
        running = isAttachedToWindow && isShown
        if (running && known && !ready) main.post(clock)
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); restartClock() }
    override fun onDetachedFromWindow() { running = false; main.removeCallbacks(clock); super.onDetachedFromWindow() }
    override fun onVisibilityChanged(changedView: android.view.View, visibility: Int) { super.onVisibilityChanged(changedView, visibility); restartClock() }
}
