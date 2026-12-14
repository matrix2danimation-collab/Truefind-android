package app.truefind.android.login

import androidx.core.graphics.withSave

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import app.truefind.android.T36
import app.truefind.android.Ui
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Get Started v2 (owner, 6 Dec 2026: "लगा दे" for the onboarding redesign he approved): the pictures of the three
 * purple cards, drawn on a 324 × 400 design board. Same colours as theme 36. The white pills and the people cards stand
 * still (owner: the words must not move); only the pictures move — radar rings, flowing dashed lines, the pin and the
 * shield floating, the pulsing dots, the voice bars, the Accept button's nudge.
 * All movement runs from ONE animator ([Motion]) and only on the screen that is showing, and stops when the page is away.
 */
internal object IntroArt {
    const val W = 324f
    const val H = 400f

    private val INK = LK.c("#1C1430")
    private val MUT = LK.c("#5E5873")
    private val GREEN = LK.c("#10B981")
    private val GREEN_D = LK.c("#059669")

    // ── icons (24 × 24 line icons, stroke = currentColor) ──
    private fun ic(d: String, sw: Float = 2.2f) = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24"><path d="$d" fill="none" stroke="currentColor" stroke-width="$sw" stroke-linecap="round" stroke-linejoin="round"/></svg>"""
    val I_HD = ic("M4 5h16a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2zM7 9v6M11 9v6M7 12h4M14 9v6h1.5a3 3 0 0 0 0-6z", 2f)
    /** the ₹ coin (Pay per minute) */
    val I_RUPEE = ic("M12 22a10 10 0 1 0 0-20 10 10 0 0 0 0 20zM8.5 7.5h7M8.5 10.5h7M8.5 7.5c4.2 0 4.2 6 0 6l5 4", 2f)
    val I_RADAR = ic("M19.07 4.93A10 10 0 0 0 6.99 3.34M4 6h.01M2.29 9.62A10 10 0 1 0 21.31 8.35M16.24 7.76A6 6 0 1 0 8.23 16.67M12 18h.01M17.99 11.66A6 6 0 0 1 15.77 16.67M14 12a2 2 0 1 1-4 0 2 2 0 0 1 4 0zM13.41 10.59l5.66-5.66", 2f)

    // ── the soft light inside the purple card (350 × 412) ──
    val CARD_GLOW = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 350 412"><defs>
<radialGradient id="ga"><stop offset="0" stop-color="#FFFFFF" stop-opacity="0.24"/><stop offset="1" stop-color="#FFFFFF" stop-opacity="0"/></radialGradient>
<radialGradient id="gb"><stop offset="0" stop-color="#B49CFF" stop-opacity="0.42"/><stop offset="1" stop-color="#B49CFF" stop-opacity="0"/></radialGradient>
<radialGradient id="gc"><stop offset="0" stop-color="#FFFFFF" stop-opacity="0.12"/><stop offset="1" stop-color="#FFFFFF" stop-opacity="0"/></radialGradient></defs>
<ellipse cx="62" cy="48" rx="190" ry="170" fill="url(#ga)"/><ellipse cx="322" cy="262" rx="230" ry="210" fill="url(#gb)"/><ellipse cx="175" cy="420" rx="170" ry="120" fill="url(#gc)"/></svg>"""

    // ═════════════════ the shared pieces ═════════════════
    /** a white pill: crisp white edge, soft lift, 10 / 16 inside; [lead] = the round icon or a dot */
    fun pill(ctx: Context, lead: View, label: String, liveDot: View? = null, padL: Float = 10f): LinearLayout = LK.row(ctx).apply {
        background = CssBox(Color.argb(247, 255, 255, 255), 999f, 1f, Color.argb(179, 255, 255, 255),
            shadows = listOf(Sh(0f, 10f, 24f, 0f, Color.argb(31, 26, 22, 37))))
        setPadding(Ui.dpi(padL), Ui.dpi(10f), Ui.dpi(16f), Ui.dpi(10f))
        addView(lead)
        addView(LK.one(T36.t(ctx, label, 12.5f, INK, 700)), LK.lp(l = 9f))
        if (liveDot != null) addView(liveDot, LK.lp(Ui.dpi(13f), Ui.dpi(13f), l = 7f))
    }

    /** the round icon of a pill (26), on a very light tint of its colour */
    fun icon(ctx: Context, markup: String, color: Int): View = FrameLayout(ctx).apply {
        background = CssBox(mix(color, 0.86f), 13f)
        addView(WK.icoView(ctx, markup, color, 14f), FrameLayout.LayoutParams(Ui.dpi(14f), Ui.dpi(14f), Gravity.CENTER))
        layoutParams = LinearLayout.LayoutParams(Ui.dpi(26f), Ui.dpi(26f))
    }
    fun iconN(ctx: Context, name: String, color: Int): View = icon(ctx, Art36.icon(name), color)

    private fun mix(c: Int, k: Float): Int = Color.rgb(
        (Color.red(c) + (255 - Color.red(c)) * k).toInt(), (Color.green(c) + (255 - Color.green(c)) * k).toInt(), (Color.blue(c) + (255 - Color.blue(c)) * k).toInt())

    private fun at(v: View, l: Float, t: Float, w: Int = -2, h: Int = -2) = v.also { it.layoutParams = LK.flp(w, h, Gravity.TOP or Gravity.START, l = l, t = t) }
    private fun atEnd(v: View, r: Float, t: Float) = v.also { it.layoutParams = LK.flp(-2, -2, Gravity.TOP or Gravity.END, r = r, t = t) }

    // ═════════════════ screen 1: the call ═════════════════
    fun calls(ctx: Context, m: Motion): FrameLayout {
        val art = Board(ctx, W, H)
        // the phone (152 × 296): dark frame, the screen inside
        val phone = FrameLayout(ctx).apply {
            clipChildren = false
            background = CssBox(LK.c("#0F0C17"), 30f, 1f, Color.argb(20, 255, 255, 255), shadows = listOf(Sh(0f, 22f, 40f, 0f, Color.argb(115, 20, 10, 60))))
        }
        val scr = LK.col(ctx, Gravity.CENTER_HORIZONTAL).apply {
            background = CssBox(LK.c("#221C33"), 25f, gradient = intArrayOf(LK.c("#241D37"), LK.c("#1A1625")))
            setPadding(Ui.dpi(8f), Ui.dpi(14f), Ui.dpi(8f), Ui.dpi(12f))
        }
        // "Incoming / Audio & Video Call" with the camera chip
        val head = LK.row(ctx)
        val chip = FrameLayout(ctx).apply { background = CssBox(Color.argb(72, 108, 75, 255), 10f) }
        chip.addView(WK.icoView(ctx, Art36.icon("video", 2.2f), LK.c("#C9BBFF"), 11f), FrameLayout.LayoutParams(Ui.dpi(11f), Ui.dpi(11f), Gravity.CENTER))
        head.addView(chip, LK.lp(Ui.dpi(20f), Ui.dpi(20f)))
        val ht = LK.col(ctx)
        ht.addView(T36.t(ctx, "INCOMING", 8f, LK.c("#8F87A8"), 400, ls = 0.64f))
        ht.addView(LK.one(T36.t(ctx, "Audio & Video Call", 9f, LK.c("#CFC8E6"), 700)), LK.lp(t = 1f))
        head.addView(ht, LK.lp(l = 6f))
        scr.addView(head)
        // the face with its pulsing ring and the green dot
        val face = FrameLayout(ctx).apply { clipChildren = false }
        face.addView(Ring(ctx, m, 0), FrameLayout.LayoutParams(-1, -1))
        face.addView(Pill36.face(ctx, "Aarohi", 58f, ring = false, online = false), LK.flp(Ui.dpi(58f), Ui.dpi(58f), Gravity.CENTER))
        face.addView(View(ctx).apply { background = CssBox(GREEN, 6.5f, 2.5f, LK.c("#1C1729")) }, LK.flp(Ui.dpi(13f), Ui.dpi(13f), Gravity.BOTTOM or Gravity.END, r = 8f, b = 9f))
        scr.addView(face, LK.lp(Ui.dpi(74f), Ui.dpi(74f), t = 4f))
        scr.addView(T36.t(ctx, "Aarohi", 15f, Color.WHITE, 700), LK.lp(t = 1f))
        val ver = LK.row(ctx)
        val tick = FrameLayout(ctx).apply { background = CssBox(GREEN, 6f) }
        tick.addView(WK.icoView(ctx, Art36.icon("check", 3.5f), Color.WHITE, 8f), FrameLayout.LayoutParams(Ui.dpi(8f), Ui.dpi(8f), Gravity.CENTER))
        ver.addView(tick, LK.lp(Ui.dpi(12f), Ui.dpi(12f)))
        ver.addView(T36.t(ctx, "Verified · Mumbai", 9.5f, LK.c("#BDB6D4"), 400), LK.lp(l = 4f))
        scr.addView(ver, LK.lp(t = 2f))
        // voice + video: the mic, the moving bars, the camera with its pulse
        val av = LK.row(ctx).apply {
            background = CssBox(Color.argb(15, 255, 255, 255), 999f, 1f, Color.argb(20, 255, 255, 255))
            setPadding(Ui.dpi(8f), Ui.dpi(5f), Ui.dpi(8f), Ui.dpi(5f))
        }
        av.addView(WK.icoView(ctx, Art36.icon("mic", 2.2f), LK.c("#A992FF"), 11f))
        av.addView(Bars(ctx, m), LK.lp(Ui.dpi(30f), Ui.dpi(14f), l = 7f))
        av.addView(View(ctx).apply { setBackgroundColor(Color.argb(38, 255, 255, 255)) }, LK.lp(Ui.dpi(1f), Ui.dpi(12f), l = 7f))
        val cam = FrameLayout(ctx).apply { clipChildren = false }
        cam.addView(Pulse(ctx, m, 0, Color.argb(64, 16, 185, 129), 1600L), FrameLayout.LayoutParams(-1, -1))
        cam.addView(WK.icoView(ctx, Art36.icon("video", 2.2f), LK.c("#7EE2B8"), 11f), FrameLayout.LayoutParams(Ui.dpi(11f), Ui.dpi(11f), Gravity.CENTER))
        av.addView(cam, LK.lp(Ui.dpi(18f), Ui.dpi(18f), l = 7f))
        scr.addView(av, LK.lp(t = 8f))
        scr.addView(Connecting(ctx, m), LK.lp(Ui.dpi(80f), Ui.dpi(14f), t = 5f))
        scr.addView(View(ctx), LK.lp(1, 0, weight = 1f))
        // Decline / Accept
        val acts = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; LK.noClip(this) }
        for (k in 0..1) {
            val c = LK.col(ctx, Gravity.CENTER_HORIZONTAL)
            c.addView(CallBall(ctx, m, accept = k == 1), LK.lp(Ui.dpi(42f), Ui.dpi(42f)))
            c.addView(T36.t(ctx, if (k == 0) "Decline" else "Accept", 9f, LK.c("#BDB6D4"), 400), LK.lp(t = 4f))
            acts.addView(c, LK.lp(Ui.dpi(48f), -2, l = if (k == 0) 0f else 12f))
        }
        scr.addView(acts)
        phone.addView(scr, LK.flp(-1, -1, l = 5f, t = 5f, r = 5f, b = 5f))
        art.addView(at(phone, 14f, 20f, Ui.dpi(152f), Ui.dpi(296f)))
        // four still pills on a soft arc along the right edge
        val pills = listOf(Triple("radio", "Live Rooms", "#EF4444"), Triple("music", "Dance Rooms", "#DB2777"), Triple("game", "Games", "#6C4BFF"), Triple("chat", "Unlimited chat", "#16A34A"))
        val rs = floatArrayOf(22f, 8f, 8f, 22f); val ts = floatArrayOf(36f, 100f, 164f, 228f)
        for ((k, p) in pills.withIndex()) {
            val dot = if (k == 0) Blink(ctx, m, 0) else null
            art.addView(atEnd(pill(ctx, iconN(ctx, p.first, LK.c(p.third)), p.second, dot), rs[k], ts[k]))
        }
        return art
    }

    // ═════════════════ screen 2: people across India ═════════════════
    private val MAP: String by lazy {
        val L = floatArrayOf(42f, 250f); val T = floatArrayOf(162f, 190f); val R = floatArrayOf(282f, 250f); val B = floatArrayOf(162f, 310f)
        fun lerp(a: FloatArray, b: FloatArray, t: Float) = floatArrayOf(a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t)
        val grid = StringBuilder()
        for (t in floatArrayOf(.25f, .5f, .75f)) {
            val a = lerp(L, B, t); val b = lerp(T, R, t); val c = lerp(L, T, t); val d = lerp(B, R, t)
            grid.append("""<path d="M${a[0]} ${a[1]}L${b[0]} ${b[1]}M${c[0]} ${c[1]}L${d[0]} ${d[1]}"/>""")
        }
        fun node(x: Int, y: Int) = """<circle cx="$x" cy="$y" r="8" fill="#FFFFFF" fill-opacity="0.16"/><circle cx="$x" cy="$y" r="5.5" fill="#FFFFFF" fill-opacity="0.3"/><circle cx="$x" cy="$y" r="3.4" fill="#FFFFFF"/>"""
        """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 324 400"><defs>
<linearGradient id="mt" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#A58EFF"/><stop offset="1" stop-color="#7650FF"/></linearGradient>
<linearGradient id="ml" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#4A27C9"/><stop offset="1" stop-color="#3A1DA6"/></linearGradient>
<linearGradient id="mr" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#3B1FAE"/><stop offset="1" stop-color="#2E168C"/></linearGradient>
<radialGradient id="ms"><stop offset="0" stop-color="#1E0D6B" stop-opacity="0.55"/><stop offset="1" stop-color="#1E0D6B" stop-opacity="0"/></radialGradient></defs>
<ellipse cx="162" cy="334" rx="150" ry="26" fill="url(#ms)"/>
<path d="M30 262 L162 196 L294 262 L162 328 Z" fill="#FFFFFF" fill-opacity="0.08"/>
<path d="M42 250 L162 310 L162 326 L42 266 Z" fill="url(#ml)"/>
<path d="M282 250 L162 310 L162 326 L282 266 Z" fill="url(#mr)"/>
<path d="M42 250 L162 190 L282 250 L162 310 Z" fill="url(#mt)"/>
<path d="M82 250 L122 230 L142 240 L102 260 Z" fill="#FFFFFF" fill-opacity="0.12"/>
<path d="M182 220 L222 240 L202 250 L162 230 Z" fill="#FFFFFF" fill-opacity="0.12"/>
<path d="M162 270 L202 250 L222 260 L182 280 Z" fill="#FFFFFF" fill-opacity="0.1"/>
<g fill="none" stroke="#E4DBFF" stroke-opacity="0.22" stroke-width="4" stroke-linecap="round">$grid</g>
<g fill="none" stroke="#F1ECFF" stroke-opacity="0.8" stroke-width="1.1" stroke-linecap="round">$grid</g>
<path d="M42 250 L162 190 L282 250" fill="none" stroke="#FFFFFF" stroke-opacity="0.6" stroke-width="1.3" stroke-linejoin="round"/>
<path d="M42 250 L162 310 L282 250" fill="none" stroke="#FFFFFF" stroke-opacity="0.18" stroke-width="1"/>
${node(116, 228)}${node(206, 276)}${node(104, 272)}${node(240, 238)}
<ellipse cx="162" cy="252" rx="16" ry="6" fill="#2A137F" fill-opacity="0.5"/></svg>"""
    }
    /** the glossy pin (its own small box so it can float): viewBox 128 164 68 90 of the board */
    private val PIN = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="128 164 68 90"><defs>
<linearGradient id="pg" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#FFFFFF"/><stop offset="0.55" stop-color="#E9E3FF"/><stop offset="1" stop-color="#B9A8FF"/></linearGradient>
<radialGradient id="pc"><stop offset="0" stop-color="#8B6BFF"/><stop offset="1" stop-color="#5832E6"/></radialGradient></defs>
<path d="M162 250 C150 234 134 222 134 200 A28 28 0 1 1 190 200 C190 222 174 234 162 250Z" fill="url(#pg)" stroke="#FFFFFF" stroke-opacity="0.9"/>
<path d="M144 186 A20 20 0 0 1 158 176" stroke="#FFFFFF" stroke-width="4" stroke-linecap="round" fill="none" stroke-opacity="0.9"/>
<circle cx="162" cy="200" r="11" fill="url(#pc)"/><circle cx="162" cy="200" r="4" fill="#FFFFFF"/></svg>"""

    fun cities(ctx: Context, m: Motion): FrameLayout {
        val art = Board(ctx, W, H)
        art.addView(at(WK.artView(ctx, MAP, W, H), 0f, 0f, Ui.dpi(W), Ui.dpi(H)))
        art.addView(at(Radar(ctx, m, 1), 0f, 0f, Ui.dpi(W), Ui.dpi(H)))
        art.addView(at(Links(ctx, m, 1), 0f, 0f, Ui.dpi(W), Ui.dpi(H)))
        val pin = at(WK.artView(ctx, PIN, 68f, 90f), 128f, 164f, Ui.dpi(68f), Ui.dpi(90f))
        m.add(1) { t -> pin.translationY = -Ui.dp(4f) * wave(t, 4000L) }
        art.addView(pin)
        // the top badges
        art.addView(at(pill(ctx, icon(ctx, I_RADAR, T36.PRI), "Live Discovery"), 12f, 14f))
        art.addView(atEnd(pill(ctx, Ping(ctx, m, 1).apply { layoutParams = LinearLayout.LayoutParams(Ui.dpi(22f), Ui.dpi(22f)) }, "24 online now", padL = 8f).apply {
            (getChildAt(1).layoutParams as LinearLayout.LayoutParams).leftMargin = Ui.dpi(4f)
        }, 12f, 14f))
        // two people online, joined to their cities on the map
        art.addView(at(person(ctx, "Ananya", "Delhi"), 12f, 66f))
        art.addView(atEnd(person(ctx, "Riya", "Indore"), 12f, 120f))
        for ((name, x, y) in listOf(Triple("Pune", 56f, 282f), Triple("Lucknow", 214f, 206f))) {
            val tag = T36.t(ctx, name, 10.5f, Color.WHITE, 700).apply {
                background = CssBox(INK, 12f, 1f, Color.argb(46, 255, 255, 255), shadows = listOf(Sh(0f, 6f, 14f, 0f, Color.argb(89, 26, 22, 37))))
                setPadding(Ui.dpi(9f), Ui.dpi(4f), Ui.dpi(9f), Ui.dpi(4f))
            }
            art.addView(at(tag, x, y))
        }
        return art
    }

    /** a person card: face with the green dot, name, "City · Online" */
    private fun person(ctx: Context, name: String, city: String): LinearLayout = LK.row(ctx).apply {
        background = CssBox(Color.argb(250, 255, 255, 255), 999f, 1f, Color.argb(179, 255, 255, 255), shadows = listOf(Sh(0f, 10f, 24f, 0f, Color.argb(31, 26, 22, 37))))
        setPadding(Ui.dpi(6f), Ui.dpi(6f), Ui.dpi(14f), Ui.dpi(6f))
        addView(Pill36.face(ctx, name, 36f, ring = false, online = true), LK.lp(Ui.dpi(36f), Ui.dpi(36f)))
        val t = LK.col(ctx)
        t.addView(T36.t(ctx, name, 13f, INK, 700))
        val line = SpannableString("$city · Online")
        line.setSpan(ForegroundColorSpan(GREEN_D), city.length + 3, line.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        t.addView(T36.t(ctx, line, 11f, MUT, 400), LK.lp(t = 1f))
        addView(t, LK.lp(l = 9f))
    }

    // ═════════════════ screen 3: safe & private ═════════════════
    private val RINGS = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 324 400"><defs>
<radialGradient id="rg"><stop offset="0.6" stop-color="#FFFFFF" stop-opacity="0.02"/><stop offset="1" stop-color="#FFFFFF" stop-opacity="0.12"/></radialGradient>
<radialGradient id="rs"><stop offset="0" stop-color="#1A0B66" stop-opacity="0.55"/><stop offset="1" stop-color="#1A0B66" stop-opacity="0"/></radialGradient></defs>
<g fill="url(#rg)" stroke="#FFFFFF" stroke-opacity="0.2"><circle cx="162" cy="186" r="138"/><circle cx="162" cy="186" r="106"/><circle cx="162" cy="186" r="76" stroke-opacity="0.3"/></g>
<circle cx="162" cy="186" r="76" fill="#FFFFFF" fill-opacity="0.06"/>
<ellipse cx="166" cy="292" rx="82" ry="16" fill="url(#rs)"/></svg>"""
    /** the 3D shield and the silver lock (shrunk .88 round the centre); viewBox 92 96 148 184 of the board */
    private val SHIELD = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="92 96 148 184"><defs>
<linearGradient id="sf" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#6EE7B7"/><stop offset="0.5" stop-color="#10B981"/><stop offset="1" stop-color="#047857"/></linearGradient>
<linearGradient id="si" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#D1FAE5"/><stop offset="0.6" stop-color="#6EE7B7"/><stop offset="1" stop-color="#34D399"/></linearGradient>
<linearGradient id="ss" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#065F46"/><stop offset="1" stop-color="#064E3B"/></linearGradient>
<linearGradient id="lk" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#FFFFFF"/><stop offset="1" stop-color="#D5D8E3"/></linearGradient>
<linearGradient id="sk" x1="0" y1="0" x2="1" y2="0"><stop offset="0" stop-color="#C7CBD8"/><stop offset="0.5" stop-color="#FFFFFF"/><stop offset="1" stop-color="#AEB3C4"/></linearGradient></defs>
<g transform="translate(162 186) scale(0.88) translate(-162 -186)">
<path d="M162 118 L222 140 V192 C222 232 196 258 162 272 C128 258 102 232 102 192 V140 Z" fill="#1A0B66" fill-opacity="0.28"/>
<path d="M168 112 L230 134 V184 C230 226 202 254 168 268 L162 264 V112 Z" fill="url(#ss)"/>
<path d="M162 108 L222 130 V182 C222 222 196 248 162 262 C128 248 102 222 102 182 V130 Z" fill="url(#sf)"/>
<path d="M162 122 L210 140 V183 C210 214 190 236 162 248 C134 236 114 214 114 183 V140 Z" fill="url(#si)" fill-opacity="0.55"/>
<path d="M162 108 L222 130 V182 C222 222 196 248 162 262" fill="none" stroke="#A7F3D0" stroke-opacity="0.6" stroke-width="1.2"/>
<path d="M162 109 L103 131 V182 C103 200 108 214 116 226" fill="none" stroke="#FFFFFF" stroke-opacity="0.65" stroke-width="1.6"/>
<path d="M120 142 L150 131 C138 160 132 190 134 220 C122 205 118 190 118 176 Z" fill="#FFFFFF" fill-opacity="0.22"/>
<path d="M146 176 V164 a16 16 0 0 1 32 0 V176" fill="none" stroke="url(#sk)" stroke-width="7" stroke-linecap="round"/>
<path d="M144 176 V164 a16 16 0 0 1 32 0" fill="none" stroke="#FFFFFF" stroke-opacity="0.7" stroke-width="1.4"/>
<rect x="138" y="174" width="48" height="40" rx="10" fill="url(#lk)"/>
<rect x="138" y="174" width="48" height="40" rx="10" fill="none" stroke="#FFFFFF" stroke-width="1.2"/>
<rect x="141" y="206" width="42" height="5" rx="2.5" fill="#B8BDCC" fill-opacity="0.5"/>
<circle cx="162" cy="190" r="5.5" fill="#065F46"/><rect x="159.6" y="192" width="4.8" height="11" rx="2.4" fill="#065F46"/></g></svg>"""

    fun safety(ctx: Context, m: Motion): FrameLayout {
        val art = Board(ctx, W, H)
        art.addView(at(WK.artView(ctx, RINGS, W, H), 0f, 0f, Ui.dpi(W), Ui.dpi(H)))
        val shield = at(WK.artView(ctx, SHIELD, 148f, 184f), 92f, 96f, Ui.dpi(148f), Ui.dpi(184f))
        m.add(2) { t -> shield.translationY = -Ui.dp(4f) * wave(t, 4500L) }
        art.addView(shield)
        art.addView(at(pill(ctx, icon(ctx, Art36.icon("check", 2.8f), LK.c("#16A34A")), "Verified"), 16f, 70f))
        art.addView(atEnd(pill(ctx, iconN(ctx, "lock", T36.PRI), "Private"), 10f, 178f))
        art.addView(at(pill(ctx, iconN(ctx, "flag", LK.c("#E11D48")), "Report & block"), 26f, 268f))
        return art
    }

    /** 0 → 1 → 0 smoothly over [period] */
    fun wave(t: Long, period: Long): Float = (0.5f - 0.5f * cos(2.0 * PI * (t % period) / period)).toFloat()
    /** 0 → 1 over [period], then again (offset by [delay]) */
    fun phase(t: Long, period: Long, delay: Long = 0L): Float = (((t - delay) % period + period) % period).toFloat() / period

    // ═════════════════ the moving bits ═════════════════
    /** base: a small view that is redrawn by the [Motion] while its screen shows */
    abstract class Mv(ctx: Context, m: Motion, panel: Int) : View(ctx) {
        protected var t = Motion.STILL_T
        protected val p = Paint(Paint.ANTI_ALIAS_FLAG)
        init { m.add(panel) { tt -> t = tt; invalidate() } }
    }

    /** the ring round the caller's face: grows and fades every 2 s */
    @SuppressLint("ViewConstructor")
    class Ring(ctx: Context, m: Motion, panel: Int) : Mv(ctx, m, panel) {
        init { p.style = Paint.Style.STROKE; p.strokeWidth = Ui.dp(1.5f); p.color = Color.rgb(155, 128, 255) }
        override fun onDraw(c: Canvas) {
            val f = phase(t, 2000L)
            val r = Ui.dp(35f) * (0.92f + 0.26f * f)
            p.alpha = (140 * (1f - f)).toInt()
            c.drawCircle(width / 2f, height / 2f, r, p)
        }
    }

    /** a soft dot that grows and fades (the camera on the phone) */
    @SuppressLint("ViewConstructor")
    class Pulse(ctx: Context, m: Motion, panel: Int, private val color: Int, private val period: Long) : Mv(ctx, m, panel) {
        override fun onDraw(c: Canvas) {
            val f = phase(t, period)
            p.color = color
            p.alpha = (Color.alpha(color) * (1f - f)).toInt()
            c.drawCircle(width / 2f, height / 2f, width / 2f * (0.9f + 0.3f * f), p)
        }
    }

    /** the seven voice bars, rising and falling one after the other */
    @SuppressLint("ViewConstructor")
    class Bars(ctx: Context, m: Motion, panel: Int = 0) : Mv(ctx, m, panel) {
        private val r = RectF()
        private val pGradient = app.truefind.android.GradientBrush(LinearGradient(0f, 0f, 1f, 0f, LK.c("#B9A6FF"), LK.c("#7C5CFF"), Shader.TileMode.CLAMP))
        override fun onDraw(c: Canvas) {
            p.shader = pGradient.line(0f, 0f, 0f, height.toFloat())
            val bw = Ui.dp(2.5f); val gap = Ui.dp(2f); val hh = height.toFloat()
            for (k in 0 until 7) {
                val h = Ui.dp(4f) + (hh - Ui.dp(4f)) * wave(t + 1000L - k * 120L, 1000L)
                val x = k * (bw + gap)
                r.set(x, (hh - h) / 2f, x + bw, (hh + h) / 2f)
                c.drawRoundRect(r, bw / 2f, bw / 2f, p)
            }
        }
    }

    /** "Connecting..." with its three dots blinking one after another */
    @SuppressLint("ViewConstructor")
    class Connecting(ctx: Context, m: Motion, panel: Int = 0) : Mv(ctx, m, panel) {
        init { p.typeface = Ui.regular; p.textSize = Ui.dp(9.5f / T36.SCALE); p.color = LK.c("#9A93B2"); p.textAlign = Paint.Align.LEFT }
        override fun onDraw(c: Canvas) {
            val word = "Connecting"
            val dotW = p.measureText(".")
            val total = p.measureText(word) + dotW * 3
            var x = (width - total) / 2f
            val y = height / 2f - (p.descent() + p.ascent()) / 2f
            p.alpha = 255
            c.drawText(word, x, y, p)
            x += p.measureText(word)
            for (k in 0..2) {
                p.alpha = (255 * (0.35f + 0.65f * (1f - wave(t + k * 200L, 1200L)))).toInt()
                c.drawText(".", x, y, p); x += dotW
            }
        }
    }

    /** the red Decline / green Accept ball; Accept gives a small nudge every 1.8 s */
    @SuppressLint("ViewConstructor")
    class CallBall(ctx: Context, m: Motion, private val accept: Boolean) : Mv(ctx, m, 0) {
        private val phone = WK.ico(Art36.icon("phone", 2.2f), Color.WHITE, 18f)
        private val sh = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pGradient = app.truefind.android.GradientBrush(LinearGradient(0f, 0f, 1f, 0f, if (accept) LK.c("#34D399") else LK.c("#FF7A72"), if (accept) LK.c("#059669") else LK.c("#E5484D"), Shader.TileMode.CLAMP))
        override fun onDraw(c: Canvas) {
            val cx = width / 2f; val cy = height / 2f; val r = width / 2f
            p.shader = pGradient.line(0f, 0f, width.toFloat(), height.toFloat())

            sh.color = if (accept) Color.argb(60, 5, 150, 105) else Color.argb(55, 229, 72, 77)
            c.drawCircle(cx, cy + Ui.dp(3f), r - Ui.dp(1f), sh)
            c.drawCircle(cx, cy, r - Ui.dp(2f), p)
            var rot = if (accept) 0f else 135f
            if (accept) {
                val f = phase(t, 1800L)
                rot = when { f < .1f -> -12f * (f / .1f); f < .2f -> -12f + 24f * ((f - .1f) / .1f); f < .3f -> 12f * (1f - (f - .2f) / .1f); else -> 0f }
            }
            val s = Ui.dpi(18f)
            c.withSave { c.rotate(rot, cx, cy)
            phone.setBounds((cx - s / 2f).toInt(), (cy - s / 2f).toInt(), (cx + s / 2f).toInt(), (cy + s / 2f).toInt())
            phone.draw(c); }
        }
    }

    /** the red live dot (Live Rooms): soft halo, blinks */
    @SuppressLint("ViewConstructor")
    class Blink(ctx: Context, m: Motion, panel: Int) : Mv(ctx, m, panel) {
        override fun onDraw(c: Canvas) {
            val a = 0.35f + 0.65f * (1f - wave(t, 1600L))
            p.color = Color.rgb(239, 68, 68)
            p.alpha = (46 * a).toInt(); c.drawCircle(width / 2f, height / 2f, width / 2f, p)
            p.alpha = (255 * a).toInt(); c.drawCircle(width / 2f, height / 2f, Ui.dp(3.5f), p)
        }
    }

    /** the green "online" dot with its ping ring */
    @SuppressLint("ViewConstructor")
    class Ping(ctx: Context, m: Motion, panel: Int) : Mv(ctx, m, panel) {
        override fun onDraw(c: Canvas) {
            val f = phase(t, 1600L)
            val cx = width / 2f; val cy = height / 2f; val r = Ui.dp(4.5f)
            p.color = Color.rgb(16, 185, 129)
            p.alpha = (180 * (1f - f)).toInt(); c.drawCircle(cx, cy, r * (1f + 1.6f * f), p)
            p.alpha = 255; c.drawCircle(cx, cy, r, p)
        }
    }

    /** three radar rings spreading out from the pin, one a second */
    @SuppressLint("ViewConstructor")
    class Radar(ctx: Context, m: Motion, panel: Int) : Mv(ctx, m, panel) {
        private val oval = RectF()
        init { p.style = Paint.Style.STROKE; p.color = Color.WHITE; p.strokeWidth = Ui.dp(1.4f) }
        override fun onDraw(c: Canvas) {
            val cx = Ui.dp(162f); val cy = Ui.dp(250f)
            for (k in 0..2) {
                val f = phase(t, 3000L, k * 1000L)
                val s = 0.35f + 0.9f * f
                p.alpha = (230 * (1f - f)).toInt()
                oval.set(cx - Ui.dp(70f) * s, cy - Ui.dp(35f) * s, cx + Ui.dp(70f) * s, cy + Ui.dp(35f) * s)
                c.drawOval(oval, p)
            }
        }
    }

    /** the dashed lines from the two people to their cities, the dashes flowing, a glowing dot at each card */
    @SuppressLint("ViewConstructor")
    class Links(ctx: Context, m: Motion, panel: Int) : Mv(ctx, m, panel) {
        private val paths = listOf(
            floatArrayOf(70f, 116f, 52f, 160f, 90f, 204f, 116f, 228f),
            floatArrayOf(194f, 170f, 184f, 214f, 194f, 248f, 206f, 276f))
        private val path = Path()
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        init { p.style = Paint.Style.STROKE; p.color = Color.WHITE; p.alpha = 230; p.strokeWidth = Ui.dp(1.5f); p.strokeCap = Paint.Cap.ROUND }
        override fun onDraw(c: Canvas) {
            val d = Ui.density
            p.pathEffect = DashPathEffect(floatArrayOf(3f * d, 5f * d), -16f * d * phase(t, 1400L))
            for (q in paths) {
                path.reset(); path.moveTo(q[0] * d, q[1] * d); path.cubicTo(q[2] * d, q[3] * d, q[4] * d, q[5] * d, q[6] * d, q[7] * d)
                c.drawPath(path, p)
                dot.alpha = 60; c.drawCircle(q[0] * d, q[1] * d, 6f * d, dot)
                dot.alpha = 255; c.drawCircle(q[0] * d, q[1] * d, 3.2f * d, dot)
            }
        }
    }
}

/**
 * One animator for all the moving bits of Get Started: each bit says on which screen (0, 1, 2) it is; only the screen
 * that shows is moved, and nothing runs while the page is away or the phone's animations are off.
 */
internal class Motion {
    companion object { const val STILL_T = 1200L }
    private val items = ArrayList<Pair<Int, (Long) -> Unit>>()
    var panel = 0
        set(v) { field = v }
    private val start = SystemClock.uptimeMillis()
    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1000L; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
        addUpdateListener {
            val t = SystemClock.uptimeMillis() - start + STILL_T
            for ((k, f) in items) if (k == panel) f(t)
        }
    }
    fun add(panel: Int, f: (Long) -> Unit) { items.add(panel to f); f(STILL_T) }
    fun run(on: Boolean) { if (on) { if (!anim.isStarted) anim.start() } else anim.cancel() }
    fun stop() { anim.cancel() }
}
