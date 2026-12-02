package app.truefind.android

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import app.truefind.android.login.CssBox
import app.truefind.android.login.Sh

/**
 * "FINDING MATCH…" — a girl's screen while she is online (owner, 2 Dec 2026, the second Go Online: "वो एक फाइंड मैच
 * में चली जाएगी… लड़कियों की जो कॉलिंग के अंदर है, वो कॉलिंग के अंदर ही चली जाएगी फिर").
 *  - Random / Explore calls connect by themselves while it shows (no ring, no Accept — CallManager picks them up);
 *    after each call she comes back here.
 *  - Leaving it (Back, Go Offline, another page, closing True Find) sets her offline — GoOnlineScreen does that.
 *  - It keeps the phone's screen on.
 * Midnight navy like her cash card, a green radar round her photo, "Online · 12 min" and today's cash on top, three
 * short rules in the middle, and the Go Offline button at the bottom. Battery saver on: a small "Fix" strip.
 */
@SuppressLint("ViewConstructor")
class FindingView(ctx: Context, private val onOffline: () -> Unit) : FrameLayout(ctx) {
    companion object {
        val TOP = Ui.c("#0E1A3F")
        val BOTTOM = Ui.c("#0A1432")
        private val GREEN = Ui.c("#22C55E")
        private val GOLD = Ui.c("#FFD54F")
        private val SOFT = Ui.c("#C9D3F2")
        private val RED = Ui.c("#D92D20")
        private const val DOTS_MS = 420L

        private val ICON_BOLT = """<svg viewBox="0 0 24 24"><path d="M13 3L5 14h6l-1 7 8-11h-6z" fill="currentColor"/></svg>"""
        private val ICON_STAY = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><rect x="6" y="2.5" width="12" height="19" rx="2.5"/><path d="M10.5 18.5h3"/></svg>"""
        private val ICON_TIMER = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="13.5" r="7.5"/><path d="M12 9.5v4l2.5 1.5M9.5 2.5h5"/></svg>"""
        private val ICON_POWER = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.6" stroke-linecap="round"><path d="M12 3v8"/><path d="M6.3 6.6a8 8 0 1 0 11.4 0"/></svg>"""
        private val ICON_BATTERY = """<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><rect x="2.5" y="7" width="16" height="10" rx="2"/><path d="M21.5 10.5v3"/><path d="M10.5 9l-2 3h3l-2 3"/></svg>"""

        /** battery saver may hold back True Find (Android's "battery optimisation" — "No restrictions" turns it off) */
        fun batteryOk(ctx: Context): Boolean = try {
            Build.VERSION.SDK_INT < 23 || (ctx.getSystemService(Context.POWER_SERVICE) as PowerManager).isIgnoringBatteryOptimizations(ctx.packageName)
        } catch (e: Throwable) { true }

        /** True Find's own page in the phone's settings (Battery → "No restrictions" is there) */
        fun openBatterySettings(ctx: Context) {
            try { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (e: Exception) { }
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private val face = FacePic(ctx)
    private val since: TextView
    private val today: TextView
    private val dots: TextView
    private val battery = LinearLayout(ctx)
    private var dotN = 0
    private var sinceMs = 0L

    init {
        isClickable = true; isFocusable = true
        keepScreenOn = true
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(TOP, Ui.c("#14275E"), BOTTOM))
        contentDescription = "Finding match"

        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; clipChildren = false; clipToPadding = false }
        addView(col, LayoutParams(-1, -1))

        // ── top: "● Online · 12 min" · "Today ₹120" ──
        val topRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(Ui.dpi(16f), Ui.dpi(12f), Ui.dpi(16f), 0) }
        val pill = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = CssBox(Color.argb(30, 255, 255, 255), 17f, 1f, Color.argb(46, 255, 255, 255))
            setPadding(Ui.dpi(4f), 0, Ui.dpi(14f), 0)
        }
        pill.addView(PingDot(ctx, GREEN, Ui.dp(10f), 1600L, 2.4f, 0.7f, 1f), LinearLayout.LayoutParams(Ui.dpi(28f), Ui.dpi(28f)))
        since = T36.t(ctx, "Online", 14f, Color.WHITE, 800, 1.2f).apply { maxLines = 1 }
        pill.addView(since)
        topRow.addView(pill, LinearLayout.LayoutParams(-2, Ui.dpi(34f)))
        topRow.addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f))
        today = T36.t(ctx, "Today ₹–", 14f, GOLD, 800, 1.2f).apply {
            gravity = Gravity.CENTER_VERTICAL; maxLines = 1
            background = CssBox(Color.argb(28, 255, 213, 79), 17f, 1f, Color.argb(80, 255, 213, 79))
            setPadding(Ui.dpi(14f), 0, Ui.dpi(14f), 0)
        }
        topRow.addView(today, LinearLayout.LayoutParams(-2, Ui.dpi(34f)))
        col.addView(topRow, LinearLayout.LayoutParams(-1, -2))

        col.addView(View(ctx), LinearLayout.LayoutParams(1, 0, 0.6f))

        // ── the radar round her photo ──
        val radar = FrameLayout(ctx).apply { clipChildren = false }
        radar.addView(Radar(ctx), LayoutParams(-1, -1))
        val ring = FrameLayout(ctx).apply { background = CssBox(Color.WHITE, 70f, shadows = listOf(Sh(0f, 0f, 24f, 0f, Color.argb(120, 34, 197, 94)))) }
        face.bg = Ui.c("#BBF7D0")
        ring.addView(face, LayoutParams(Ui.dpi(128f), Ui.dpi(128f), Gravity.CENTER))
        radar.addView(ring, LayoutParams(Ui.dpi(140f), Ui.dpi(140f), Gravity.CENTER))
        col.addView(radar, LinearLayout.LayoutParams(Ui.dpi(280f), Ui.dpi(280f)))

        // "Finding match…" (the dots run; their own box, so the words never move)
        val titleRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.BOTTOM }
        titleRow.addView(View(ctx), LinearLayout.LayoutParams(Ui.dpi(26f), 1))
        titleRow.addView(T36.t(ctx, "Finding match", 27f, Color.WHITE, 900, 1.15f))
        dots = T36.t(ctx, "", 27f, Color.WHITE, 900, 1.15f)
        titleRow.addView(dots, LinearLayout.LayoutParams(Ui.dpi(26f), -2))
        col.addView(titleRow, LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dpi(2f) })
        col.addView(T36.t(ctx, "Keep the app open — calls connect instantly", 14.5f, SOFT, 400, 1.35f).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(8f); leftMargin = Ui.dpi(24f); rightMargin = Ui.dpi(24f) })

        col.addView(View(ctx), LinearLayout.LayoutParams(1, 0, 0.5f))

        // ── how it works: three short lines ──
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = CssBox(Color.argb(20, 255, 255, 255), 18f, 1f, Color.argb(36, 255, 255, 255))
            setPadding(Ui.dpi(14f), Ui.dpi(12f), Ui.dpi(14f), Ui.dpi(12f))
        }
        fun rule(icon: String, tint: Int, text: String, first: Boolean = false) {
            val r = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val ic = FrameLayout(ctx).apply { background = CssBox(Color.argb(36, Color.red(tint), Color.green(tint), Color.blue(tint)), 15f) }
            ic.addView(ImageView(ctx).apply { setImageDrawable(SvgDrawable(Svg.of(icon), 16f, 16f, tint)) }, LayoutParams(Ui.dpi(16f), Ui.dpi(16f), Gravity.CENTER))
            r.addView(ic, LinearLayout.LayoutParams(Ui.dpi(30f), Ui.dpi(30f)))
            r.addView(T36.t(ctx, text, 13.5f, Color.argb(232, 255, 255, 255), 600, 1.3f), LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = Ui.dpi(12f) })
            card.addView(r, LinearLayout.LayoutParams(-1, -2).apply { if (!first) topMargin = Ui.dpi(10f) })
        }
        rule(ICON_BOLT, GOLD, "Calls connect by themselves — no ringing, no Accept", first = true)
        rule(ICON_STAY, GREEN, "Stay on this screen. Leaving it sets you offline")
        rule(ICON_TIMER, Ui.c("#93C5FD"), "Ending 2 calls in a row within 10 seconds sets you offline")
        col.addView(card, LinearLayout.LayoutParams(-1, -2).apply { leftMargin = Ui.dpi(16f); rightMargin = Ui.dpi(16f) })

        // ── battery saver on: "Fix" (True Find's page in Settings → Battery → No restrictions) ──
        battery.orientation = LinearLayout.HORIZONTAL
        battery.gravity = Gravity.CENTER_VERTICAL
        battery.background = CssBox(Ui.c("#FFF4D6"), 14f)
        battery.setPadding(Ui.dpi(12f), Ui.dpi(9f), Ui.dpi(9f), Ui.dpi(9f))
        battery.addView(ImageView(ctx).apply { setImageDrawable(SvgDrawable(Svg.of(ICON_BATTERY), 20f, 20f, Ui.c("#B45309"))) }, LinearLayout.LayoutParams(Ui.dpi(20f), Ui.dpi(20f)))
        battery.addView(T36.t(ctx, "Set Battery to “No restrictions” so calls reach you fast", 12.5f, Ui.c("#92400E"), 700, 1.3f),
            LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = Ui.dpi(10f); rightMargin = Ui.dpi(8f) })
        battery.addView(T36.t(ctx, "Fix", 13.5f, Color.WHITE, 900, 1.2f).apply {
            gravity = Gravity.CENTER; background = CssBox(Ui.c("#B45309"), 15f)
            setPadding(Ui.dpi(16f), Ui.dpi(7f), Ui.dpi(16f), Ui.dpi(7f))
            contentDescription = "Fix battery setting"
            setOnClickListener { openBatterySettings(context) }
        })
        battery.visibility = View.GONE
        col.addView(battery, LinearLayout.LayoutParams(-1, -2).apply { leftMargin = Ui.dpi(16f); rightMargin = Ui.dpi(16f); topMargin = Ui.dpi(10f) })

        // ── Go Offline ──
        val off = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            background = CssBox(Color.WHITE, 28f, shadows = listOf(Sh(0f, 8f, 22f, 0f, Color.argb(90, 0, 0, 0))))
            contentDescription = "Go Offline"
            isClickable = true
            setOnClickListener { onOffline() }
        }
        off.addView(ImageView(ctx).apply { setImageDrawable(SvgDrawable(Svg.of(ICON_POWER), 21f, 21f, RED)) }, LinearLayout.LayoutParams(Ui.dpi(21f), Ui.dpi(21f)).apply { rightMargin = Ui.dpi(10f) })
        off.addView(T36.t(ctx, "Go Offline", 17.5f, RED, 900, 1.2f))
        Ui.pressable(off, 0.97f)
        col.addView(off, LinearLayout.LayoutParams(-1, Ui.dpi(56f)).apply { leftMargin = Ui.dpi(16f); rightMargin = Ui.dpi(16f); topMargin = Ui.dpi(14f); bottomMargin = Ui.dpi(18f) })
    }

    /** her photo, when she went online (the phone's clock), today's cash ("₹120") */
    fun bind(photos: List<String>, onlineSinceMs: Long, todayText: String) {
        face.setPhoto(photos)
        sinceMs = onlineSinceMs
        today.text = "Today $todayText"
        paintSince()
        battery.visibility = if (batteryOk(context)) View.GONE else View.VISIBLE
    }

    private fun paintSince() {
        val mins = if (sinceMs > 0) maxOf(0L, (System.currentTimeMillis() - sinceMs) / 60_000L) else 0L
        since.text = if (sinceMs <= 0) "Online" else if (mins < 60) "Online · $mins min" else "Online · ${mins / 60}h${if (mins % 60 > 0) " ${mins % 60}m" else ""}"
    }

    private val dotTick = object : Runnable {
        override fun run() {
            dotN = (dotN + 1) % 4
            dots.text = ".".repeat(dotN)
            if (dotN == 0) paintSince()
            main.postDelayed(this, DOTS_MS)
        }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); main.removeCallbacks(dotTick); main.post(dotTick) }
    override fun onDetachedFromWindow() { main.removeCallbacks(dotTick); super.onDetachedFromWindow() }
    override fun onWindowVisibilityChanged(v: Int) {
        super.onWindowVisibilityChanged(v)
        if (v == View.VISIBLE) { battery.visibility = if (batteryOk(context)) View.GONE else View.VISIBLE }
    }

    /** three green rings that keep going out from her photo, over a soft green glow */
    private class Radar(ctx: Context) : LoopView(ctx, 2700L) {
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private var shaderFor = 0
        override fun onDraw(c: Canvas) {
            val cx = width / 2f; val cy = height / 2f
            val maxR = minOf(width, height) / 2f
            if (shaderFor != width) {
                shaderFor = width
                glow.shader = RadialGradient(cx, cy, maxR, intArrayOf(Color.argb(70, 34, 197, 94), Color.argb(0, 34, 197, 94)), floatArrayOf(0.25f, 1f), Shader.TileMode.CLAMP)
            }
            c.drawCircle(cx, cy, maxR, glow)
            val start = Ui.dp(70f)
            for (i in 0 until 3) {
                val f = phase(i * 900L)
                val r = start + (maxR - start) * f
                val a = ((1f - f) * 150).toInt().coerceIn(0, 255)
                fill.color = Color.argb((a * 0.18f).toInt(), 34, 197, 94)
                c.drawCircle(cx, cy, r, fill)
                ring.strokeWidth = Ui.dp(2f)
                ring.color = Color.argb(a, 74, 222, 128)
                c.drawCircle(cx, cy, r, ring)
            }
        }
    }
}
