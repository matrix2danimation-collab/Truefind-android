package app.truefind.android

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewOutlineProvider
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withSave
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * The new member's free coins (owner, 28 Dec 2026, his pick 9 B of four): a pop-up with a scratch card. The purple is
 * scratched away with the finger, the coins of the gift are under it; "Collect" puts them into the wallet (tapped at once,
 * it opens the card itself). The coins come once, only to a new member; how many is the server's setting, never made up here.
 */
@SuppressLint("ViewConstructor")
class GiftSheet private constructor(ctx: Context, private val home: HomeScreen, private val pages: NativePages, private var amount: Int,
                                    name: String, private val onClosed: () -> Unit) : FrameLayout(ctx) {

    companion object {
        fun open(home: HomeScreen, pages: NativePages, amount: Int, name: String, onClosed: () -> Unit) {
            val s = GiftSheet(home.context, home, pages, amount, name, onClosed)
            s.elevation = Ui.dp(400f)
            pages.rootView().addView(s, LayoutParams(-1, -1))
            pages.gift = s
            s.enter()
        }
        fun coins(n: Int) = if (n == 1) "1 coin" else "${Tf.inr(n.toLong())} coins"
    }

    private var phase = "ready"     // ready · busy · done · out
    private val dim = View(ctx).apply { setBackgroundColor(One.SCRIM); alpha = 0f }
    private val sheet = FrameLayout(ctx)
    private val title: TextView
    private val sub: TextView
    private val note: TextView
    private val btn: TextView
    private val x: View
    private val card: ScratchCard
    private val fx = Confetti(ctx)

    init {
        isClickable = true
        addView(dim, LayoutParams(-1, -1))
        dim.setOnClickListener { if (phase != "busy") close() }
        val dm = resources.displayMetrics
        val root = pages.rootView()
        val hostH = (root.height - root.paddingTop - root.paddingBottom).takeIf { it > 0 } ?: dm.heightPixels
        val wide = min(Ui.dpi(480f), dm.widthPixels)
        sheet.background = One.sheetBg()
        sheet.isClickable = true
        val col = Tf.col(ctx, Gravity.CENTER_HORIZONTAL).apply { clipChildren = false; clipToPadding = false; setPadding(Ui.dpi(One.SIDE), Ui.dpi(11f), Ui.dpi(One.SIDE), Ui.dpi(26f)) }
        col.addView(One.grabber(ctx), One.grabberLp(21f))
        title = One.title(ctx, if (name.isEmpty()) "You have a gift" else "You have a gift, $name", 25f).apply { gravity = Gravity.CENTER; maxLines = 2 }
        One.fit(title, wide - Ui.dpi(124f), 20f)
        col.addView(title, Tf.ll(l = 46f, r = 46f))
        sub = Tf.t(ctx, "Scratch the card with your finger", 15.5f, One.SUB, false).apply { gravity = Gravity.CENTER }
        col.addView(sub, Tf.ll(t = 5f))
        // (as big as the phone leaves room for)
        val side = min(Ui.dpi(276f), min(wide - Ui.dpi(72f), hostH - Ui.dpi(310f))).coerceAtLeast(Ui.dpi(170f))
        card = ScratchCard(ctx, side, amount) { opened() }
        col.addView(card, LinearLayout.LayoutParams(side, side).apply { topMargin = Ui.dpi(26f) })
        note = Tf.t(ctx, "One gift for every new member. It goes to your wallet.", 13.5f, One.SUB, false).lineH(18f).apply { gravity = Gravity.CENTER; minLines = 1 }
        col.addView(note, Tf.ll(Tf.M, Tf.W, t = 28f))
        // green, like every button that collects or pays ([One])
        btn = One.btn(ctx, "Collect", "pay", size = 17f) { if (phase == "done") close() else collect() }
        col.addView(btn, Tf.ll(Tf.M, Ui.dpi(One.BTN), t = 26f))
        sheet.addView(col, LayoutParams(-1, -2))
        x = One.x(ctx) { close() }
        sheet.addView(x, LayoutParams(Ui.dpi(One.ROUND), Ui.dpi(One.ROUND), Gravity.END).apply { topMargin = Ui.dpi(18f); rightMargin = Ui.dpi(One.SIDE) })
        addView(sheet, LayoutParams(wide, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        addView(fx, LayoutParams(-1, -1))
    }

    private fun enter() {
        dim.animate().alpha(1f).setDuration(260).start()
        sheet.translationY = 4000f
        sheet.post {
            sheet.translationY = sheet.height.toFloat()
            sheet.animate().translationY(0f).setStartDelay(40).setDuration(420).setInterpolator(PathInterpolator(.2f, .85f, .25f, 1f)).withEndAction { card.hint() }.start()
        }
    }

    fun back(): Boolean { if (phase != "busy") close(); return true }

    fun close() {
        if (phase == "out") return
        phase = "out"
        card.stop()
        dim.animate().alpha(0f).setDuration(240).start()
        sheet.animate().translationY(sheet.height.toFloat() + Ui.dp(40f)).setStartDelay(0).setDuration(280).setInterpolator(PathInterpolator(.42f, 0f, 1f, 1f))
            .withEndAction { (parent as? FrameLayout)?.removeView(this); if (pages.gift === this) pages.gift = null; onClosed() }.start()
    }

    /** the purple is off: the gift is seen */
    private fun opened() {
        if (phase != "ready" && phase != "busy") return
        fx.burst()
        if (phase == "ready") { title.text = "You got ${coins(amount)}"; sub.text = "Tap Collect to take ${if (amount == 1) "it" else "them"}" }
    }

    private fun collect() {
        if (phase != "ready") return
        phase = "busy"
        card.open()
        paint("Collecting…")
        home.claimGift { ok, already, got, error ->
            if (phase == "out") return@claimGift
            when {
                ok -> {
                    phase = "done"
                    if (got > 0 && got != amount) { amount = got; card.amount(got) }
                    title.text = "${coins(amount)} added"
                    sub.text = "${if (amount == 1) "It is" else "They are"} in your wallet now"
                    paint("Great!")
                    x.visibility = GONE
                    fly()
                }
                already -> close()
                else -> { phase = "ready"; note.text = error; note.setTextColor(One.RED); paint("Collect") }
            }
        }
    }
    private fun paint(words: String) {
        btn.text = words
        btn.isEnabled = phase != "busy"; btn.alpha = if (phase == "busy") .7f else 1f
        if (phase != "ready") { note.text = "One gift for every new member. It goes to your wallet."; note.setTextColor(One.SUB) }
    }

    /** coins fly from the card into the wallet on Home */
    private fun fly() {
        val from = IntArray(2); card.getLocationInWindow(from)
        val me = IntArray(2); getLocationInWindow(me)
        val to = IntArray(2); home.walletView.getLocationInWindow(to)
        val s = Ui.dpi(26f)
        val sx = from[0] - me[0] + card.width / 2f - s / 2f; val sy = from[1] - me[1] + card.height * .36f - s / 2f
        val tx = to[0] - me[0] + Ui.dp(10f); val ty = to[1] - me[1] + (home.walletView.height - s) / 2f
        for (i in 0 until 8) {
            val c = HD.coin(context)
            addView(c, LayoutParams(s, s))
            c.x = sx; c.y = sy; c.alpha = 0f
            val midX = (tx - sx) * .5f + ((Math.random() - .5) * Ui.dp(120f)).toFloat(); val midY = (ty - sy) * .45f - Ui.dp(60f)
            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 850; startDelay = 80L + i * 70L; interpolator = PathInterpolator(.4f, 0f, .6f, 1f)
                addUpdateListener {
                    val f = it.animatedValue as Float
                    val dx: Float; val dy: Float; val k: Float; val a: Float
                    if (f < .5f) { val g = f / .5f; dx = midX * g; dy = midY * g; k = 1f + .1f * g; a = min(1f, g * 5f) }
                    else { val g = (f - .5f) / .5f; dx = midX + (tx - sx - midX) * g; dy = midY + (ty - sy - midY) * g; k = 1.1f - .5f * g; a = 1f - .7f * g }
                    c.x = sx + dx; c.y = sy + dy; c.scaleX = k; c.scaleY = k; c.alpha = a
                }
                addListener(object : android.animation.AnimatorListenerAdapter() { override fun onAnimationEnd(a: android.animation.Animator) { removeView(c) } })
                start()
            }
        }
    }

    /** test pictures: half scratched · open · collected */
    fun preview(what: String) { when (what) { "scratch" -> card.previewScratch(); "open" -> card.open(); "done" -> { card.open(); collect() } } }
}

/** the card: the gift under a purple layer that a finger scratches away; two fifths scratched, and the rest goes by itself */
@SuppressLint("ViewConstructor")
internal class ScratchCard(ctx: Context, side: Int, amount: Int, private val onOpen: () -> Unit) : FrameLayout(ctx) {
    private val u = side / 276f          // (before the card: it is drawn with it)
    private val face = Face(ctx, side, amount)
    private val hand = ImageView(ctx).apply { setImageDrawable(SvgDrawable(Svg.of(HAND), 60f, 64f)); importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO; elevation = Ui.dp(16f) }   // (over the card, which has a shadow)
    private var walk: ValueAnimator? = null

    init {
        clipChildren = false
        addView(face, LayoutParams(-1, -1))
        addView(hand, LayoutParams(Ui.dpi(60f), Ui.dpi(64f)))
        place(206f, 176f)
        contentDescription = "Scratch card with your gift. Double tap to open it"
        isClickable = true
        setOnClickListener { open() }   // (for a screen reader; a finger scratches)
    }
    /** the finger's tip at (x, y) of the 276 wide drawing */
    private fun place(x: Float, y: Float) { hand.translationX = x * u - Ui.dp(24f); hand.translationY = y * u - Ui.dp(12f) }
    private fun hideHand() { walk?.cancel(); walk = null; if (hand.alpha > 0f) hand.animate().alpha(0f).setDuration(160).start() }

    /** the hand shows how: it wipes over the card a few times, until a finger comes */
    fun hint() {
        if (face.open || hand.alpha < 1f || (android.os.Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled())) return
        val xs = floatArrayOf(206f, 84f, 200f, 92f, 206f); val ys = floatArrayOf(176f, 96f, 104f, 158f, 176f)
        walk = ValueAnimator.ofFloat(0f, 4f).apply {
            duration = 2600; startDelay = 500; repeatCount = 3; interpolator = PathInterpolator(.45f, 0f, .55f, 1f)
            addUpdateListener {
                val t = it.animatedValue as Float; val i = min(3, t.toInt()); val f = t - i; val e = f * f * (3 - 2 * f)
                place(xs[i] + (xs[i + 1] - xs[i]) * e, ys[i] + (ys[i + 1] - ys[i]) * e)
            }
            start()
        }
    }
    fun stop() { walk?.cancel(); walk = null }
    fun open() { hideHand(); face.reveal() }
    fun amount(n: Int) = face.amount(n)
    fun previewScratch() = face.previewScratch()
    override fun onDetachedFromWindow() { stop(); super.onDetachedFromWindow() }

    private inner class Face(ctx: Context, private val side: Int, private var amount: Int) : View(ctx) {
        private val k = min(1f, 560f / side)              // (the layer's picture is at most 560 wide: quick to send to the screen)
        private val s = side.toFloat()
        private val top: Bitmap = createBitmap((side * k).toInt(), (side * k).toInt())
        private val pen = Canvas(top)
        private val rub = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 48f * u * k; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pic = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.argb(140, 255, 255, 255); strokeWidth = 2f * u }
        private val words = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = HD.fredoka(ctx); color = One.INK; textAlign = Paint.Align.CENTER; textSize = 40f * u }
        private val coin = Tf.pic(ctx, "home/tf_coin.png")
        private val box = RectF(); private val stroke = Path()
        private val seen = BooleanArray(N * N); private var rubbed = 0
        private var lx = 0f; private var ly = 0f
        private var shade = 1f
        var open = false; private set

        init {
            outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: Outline) { o.setRoundRect(0, 0, v.width, v.height, 30f * u) } }
            clipToOutline = true
            elevation = Ui.dp(14f)
            outlineSpotShadowColorCompat(Ui.c("#5231D9"))
            cover()
        }

        /** the purple layer: the app's gradient, "TF" all over it, two soft bands of light */
        private fun cover() {
            val c = pen; val q = u * k
            c.save(); c.scale(q, q)
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.shader = LinearGradient(0f, 0f, 276f, 276f, intArrayOf(Ui.c("#8E72FF"), One.PRI, Ui.c("#4425B8")), floatArrayOf(0f, .55f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, 276f, 276f, p); p.shader = null
            p.color = Color.argb(26, 255, 255, 255)
            c.drawPath(Path().apply { moveTo(-20f, 90f); lineTo(120f, -20f); lineTo(190f, -20f); lineTo(-20f, 150f); close() }, p)
            p.color = Color.argb(20, 255, 255, 255)
            c.drawPath(Path().apply { moveTo(120f, 300f); lineTo(300f, 130f); lineTo(300f, 200f); lineTo(200f, 300f); close() }, p)
            p.apply { color = Color.argb(87, 255, 255, 255); typeface = HD.fredoka(context); textSize = 26f; textSkewX = -.2f; style = Paint.Style.STROKE; strokeWidth = 1.3f }
            for (i in -1 until 5) for (j in 0 until 6) c.withSave { translate(14f + i * 62 + (j % 2) * 30, 40f + j * 52); rotate(-10f); drawText("TF", 0f, 0f, p) }
            c.restore()
        }
        fun amount(n: Int) { amount = n; invalidate() }

        override fun onDraw(c: Canvas) {
            if (shade < 1f || rubbed > 0) {
                fill.color = Ui.c("#FFF8E6"); c.drawRect(0f, 0f, s, s, fill)
                fill.color = Ui.c("#FFEFC2"); c.drawCircle(138f * u, 120f * u, 150f * u, fill)
                box.set(89f * u, 50f * u, 187f * u, 148f * u)
                coin?.let { c.drawBitmap(it, null, box, pic) }
                c.drawText(GiftSheet.coins(amount), 138f * u, 192f * u, words)
            }
            if (shade > 0f) { pic.alpha = (255 * shade).toInt(); box.set(0f, 0f, s, s); c.drawBitmap(top, null, box, pic); pic.alpha = 255 }
            val h = edge.strokeWidth / 2f
            c.drawRoundRect(h, h, s - h, s - h, 30f * u - h, 30f * u - h, edge)
        }

        // ── the finger ──
        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (open) return true
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { parent.requestDisallowInterceptTouchEvent(true); hideHand(); lx = e.x; ly = e.y; line(e.x + .1f, e.y) }
                MotionEvent.ACTION_MOVE -> { for (i in 0 until e.historySize) line(e.getHistoricalX(i), e.getHistoricalY(i)); line(e.x, e.y) }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> parent.requestDisallowInterceptTouchEvent(false)
            }
            if (rubbed >= N * N * 2 / 5) reveal()
            return true
        }
        private fun line(x: Float, y: Float) {
            stroke.rewind(); stroke.moveTo(lx * k, ly * k); stroke.lineTo(x * k, y * k)
            pen.drawPath(stroke, rub)
            // which parts of the card are free now
            val steps = (maxOf(kotlin.math.abs(x - lx), kotlin.math.abs(y - ly)) / (10f * u)).toInt() + 1
            val cell = s / N; val r = 22f * u
            for (i in 0..steps) {
                val px = lx + (x - lx) * i / steps; val py = ly + (y - ly) * i / steps
                for (cx in ((px - r) / cell).toInt()..((px + r) / cell).toInt()) for (cy in ((py - r) / cell).toInt()..((py + r) / cell).toInt())
                    if (cx in 0 until N && cy in 0 until N && !seen[cy * N + cx]) { seen[cy * N + cx] = true; rubbed++ }
            }
            lx = x; ly = y
            invalidate()
        }
        fun reveal() {
            if (open) return
            open = true
            performHapticFeedback(if (android.os.Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS)
            this@ScratchCard.contentDescription = "Your gift: ${GiftSheet.coins(amount)}"
            ValueAnimator.ofFloat(1f, 0f).apply { duration = 420; addUpdateListener { shade = it.animatedValue as Float; invalidate() }; start() }
            onOpen()
        }
        fun previewScratch() {
            val pts = floatArrayOf(40f, 96f, 90f, 74f, 150f, 68f, 214f, 84f, 130f, 108f, 34f, 130f, 110f, 108f, 170f, 106f, 246f, 118f, 150f, 144f, 46f, 168f, 120f, 146f, 236f, 158f, 150f, 180f, 70f, 204f, 214f, 196f)
            lx = pts[0] * u; ly = pts[1] * u
            for (i in 2 until pts.size step 2) line(pts[i] * u, pts[i + 1] * u)
        }
    }

    private companion object {
        const val N = 22
        const val HAND = "<svg viewBox=\"0 0 60 64\"><circle cx=\"24\" cy=\"20\" r=\"20\" fill=\"#fff\" opacity=\".35\"/><g transform=\"translate(16 12) scale(1.12)\"><path d=\"M8 -4c2.6 0 4.6 2 4.6 4.6V14l9.6 2.2c3 .7 5 3.5 4.6 6.5l-1.6 11.8c-.4 2.9-2.8 5-5.7 5H6.8c-1.8 0-3.5-.8-4.6-2.2L-7.7 24.6c-1.3-1.700-1.1-4 .4-5.4 1.4-1.4 3.700-1.5 5.3-.2L3.4 23V.6C3.4-2 5.4-4 8-4Z\" fill=\"#fff\" stroke=\"#1B192C\" stroke-width=\"2.2\" stroke-linejoin=\"round\"/></g></svg>"
    }
}

/** Confetti falling from the top; stops by itself when every piece has fallen. */
internal class Confetti(ctx: Context) : View(ctx) {
    private class P(var x: Float, var y: Float, val vx: Float, var vy: Float, val w: Float, val h: Float, var r: Float, val vr: Float, var sw: Float, val c: Int, val k: Char)
    private val colors = listOf("#6C4BFF", "#F5B921", "#E11D48", "#22C55E", "#3B82F6", "#FF8A3D", "#AE9CFF", "#FFFFFF").map { Ui.c(it) }
    private val parts = ArrayList<P>()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var running = false
    private var lastAt = 0L
    init { isClickable = false; isFocusable = false; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    fun burst() {
        val w = width / Ui.density; val h = height / Ui.density
        for (i in 0 until 150) {
            val k = if (Math.random() < .18) 'c' else if (Math.random() < .5) 's' else 'r'
            parts.add(P((Math.random() * w).toFloat(), (-20 - Math.random() * h * .6).toFloat(), ((Math.random() - .5) * 1.4).toFloat(), (2 + Math.random() * 2.6).toFloat(),
                (6 + Math.random() * 6).toFloat(), (9 + Math.random() * 8).toFloat(), (Math.random() * 6.28).toFloat(), ((Math.random() - .5) * .25).toFloat(), (Math.random() * 6.28).toFloat(), colors[i % colors.size], k))
        }
        if (!running) { running = true; lastAt = 0L; postInvalidateOnAnimation() }
    }
    override fun onDraw(c: Canvas) {
        if (!running) return
        val d = Ui.density; val h = height / d
        // The pieces' steps were made for 60 pictures a second (one step each 16.7 ms): the step is sized by the
        // time since the last picture, so they fall just as fast on a screen that shows 90 or 120.
        val now = android.os.SystemClock.uptimeMillis()
        val k = if (lastAt == 0L) 1f else ((now - lastAt) / 16.667f).coerceIn(0.25f, 3f)
        lastAt = now
        for (q in parts) {
            q.sw += .08f * k; q.x += (q.vx + sin(q.sw.toDouble()).toFloat() * .8f) * k; q.y += q.vy * k; q.r += q.vr * k; q.vy = min(q.vy + .025f * k, 4.4f)
            c.withSave {
                translate(q.x * d, q.y * d); rotate(Math.toDegrees(q.r.toDouble()).toFloat()); scale(1f, cos(q.sw * 1.3).toFloat())
                p.color = q.c
                when (q.k) {
                    'c' -> drawCircle(0f, 0f, q.w * .45f * d, p)
                    's' -> drawRect(-q.w * .25f * d, -q.h * .7f * d, q.w * .25f * d, q.h * .7f * d, p)
                    else -> drawRect(-q.w / 2f * d, -q.h / 2f * d, q.w / 2f * d, q.h / 2f * d, p)
                }
            }
        }
        parts.removeAll { it.y >= h + 30 }
        if (parts.isNotEmpty()) postInvalidateOnAnimation() else running = false
    }
}
