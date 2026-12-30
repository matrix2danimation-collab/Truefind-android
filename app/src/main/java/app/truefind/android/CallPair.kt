package app.truefind.android

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.Gravity
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * The connected voice call (owner, 28 Dec 2026, night: his pick 12 B "दोनों साथ", put in on 29 Dec): a white page, no purple —
 * the other person big at the top right, me at the lower left, and between the two a wave of voice bars that moves with
 * whoever is talking (from her end to mine, or from mine to hers); a soft halo of their own colour behind the one who talks.
 * At the left the length of the call, at the right beside me Reconnect and the price.
 *
 * Everything stands on a sheet of [W] × [H] dp that is made to fit the phone ([onLayout]).
 */
@SuppressLint("ViewConstructor")
internal class CallPair(ctx: Context, clock: View, rec: View) : FrameLayout(ctx) {
    private val sheet = FrameLayout(ctx).apply { clipChildren = false }
    private val wave = Wave(ctx)
    private val her = OpenFace(ctx, HER)
    private val me = OpenFace(ctx, ME)
    private val herBars = TalkWave(ctx, BARS, One.GREEN, 3f, 2f, .3f)
    private val meBars = TalkWave(ctx, BARS, One.PRI, 3f, 2f, .3f)

    /** the other one's name on their tag ([name], [mark]: the Reconnect mark beside it) */
    fun tags(name: TextView, mark: View? = null) {
        fun tag(vararg v: View) = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; clipChildren = false
            background = Tf.box(Color.WHITE, 999f); elevation = Ui.dp(3f)
            setPadding(Ui.dpi(13f), 0, Ui.dpi(15f), 0)
            for (x in v) addView(x, LinearLayout.LayoutParams(-2, -2).apply { if (x !== v[0]) leftMargin = Ui.dpi(8f) })
        }
        put(if (mark != null) tag(herBars, name, mark) else tag(herBars, name), -1f, 262f, right = 26f, h = 32f)
        put(tag(meBars, CallKit.t(context, "You", 15f, One.INK, 700)), 56f, 540f, h = 32f)
    }

    init {
        clipChildren = false
        addView(sheet, LayoutParams(Ui.dpi(W), Ui.dpi(H)))
        sheet.addView(wave, LayoutParams(-1, -1))
        sheet.addView(her, LayoutParams(Ui.dpi(HER), Ui.dpi(HER)).apply { leftMargin = Ui.dpi(HX); topMargin = Ui.dpi(HY) })
        sheet.addView(me, LayoutParams(Ui.dpi(ME), Ui.dpi(ME)).apply { leftMargin = Ui.dpi(MX); topMargin = Ui.dpi(MY) })
        put(clock, 20f, 72f)
        put(rec, 206f, 456f)
    }
    private fun put(v: View, x: Float, y: Float, right: Float = -1f, h: Float = -2f) =
        sheet.addView(v, LayoutParams(-2, if (h > 0) Ui.dpi(h) else -2, Gravity.TOP or if (right >= 0) Gravity.END else Gravity.START).apply { topMargin = Ui.dpi(y); if (right >= 0) rightMargin = Ui.dpi(right) else leftMargin = Ui.dpi(x) })

    fun people(herRaw: String, meRaw: String) {
        her.set(herRaw); me.set(meRaw)
        fun look(r: String) = Friend.nameOf(r).let { Friend.kind(it, r) to ColorUtils.blendARGB(Friend.color(it, r), Color.WHITE, .45f) }
        wave.look(look(herRaw), look(meRaw))
    }
    /** before the talk: small waves run along the bars, 1 = from me to them (I call), -1 = from them to me (they call), 0 = still */
    fun ring(way: Int) = wave.ring(way)
    /** the call is over: less colour on them */
    fun pale(on: Boolean) = her.setLayerType(if (on) LAYER_TYPE_HARDWARE else LAYER_TYPE_NONE, if (on) Paint().apply { colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(.25f) }) } else null)
    fun talk(herTalks: Boolean, meTalks: Boolean) { herBars.on = herTalks; meBars.on = meTalks; wave.talk(herTalks, meTalks) }

    override fun onMeasure(w: Int, h: Int) {
        super.onMeasure(w, h)
        setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h))
    }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        val k = min((r - l) / Ui.dp(W), (b - t) / Ui.dp(H)).coerceIn(.5f, 1.25f)
        sheet.pivotX = 0f; sheet.pivotY = 0f; sheet.scaleX = k; sheet.scaleY = k
        sheet.translationX = ((r - l) - Ui.dp(W) * k) / 2f
        sheet.translationY = ((b - t) - Ui.dp(H) * k) / 2f
    }

    /** the bars between the two, and the halo behind whoever talks: one small view, one clock, and it rests when nobody talks */
    private class Wave(ctx: Context) : View(ctx) {
        private val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND; strokeWidth = Ui.dp(5f) }
        private val halo = Paint(Paint.ANTI_ALIAS_FLAG)
        private var herShape: Path? = null; private var meShape: Path? = null
        private var herTint = 0; private var meTint = 0; private var kinds = -1
        private var herOn = false; private var meOn = false
        private var herV = 0f; private var meV = 0f
        private var way = 0; private var ringV = 0f
        private var t = 0f; private var last = 0L; private var seen = false
        private val pts = FloatArray(4 * 5)
        private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1000; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
            addUpdateListener { if (FrameGate.on(this@Wave)) step() }
        }
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        fun look(h: Pair<Int, Int>, m: Pair<Int, Int>) {
            val k = h.first * 100 + m.first
            if (k == kinds && herTint == h.second && meTint == m.second) return
            kinds = k; herTint = h.second; meTint = m.second
            herShape = SoftShape.path(h.first, Ui.dp(HER)); meShape = SoftShape.path(m.first, Ui.dp(ME)); invalidate()
        }
        fun talk(h: Boolean, m: Boolean) { if (h == herOn && m == meOn) return; herOn = h; meOn = m; sync() }
        fun ring(w: Int) { if (w == way) return; if (w != 0) lastWay = w; way = w; sync() }
        private var lastWay = 1
        private fun step() {
            val now = android.os.SystemClock.uptimeMillis(); val d = if (last == 0L) .016f else ((now - last) / 1000f).coerceIn(0f, .1f); last = now
            t += d
            val e = (d * 6f).coerceAtMost(1f)
            herV += ((if (herOn) 1f else 0f) - herV) * e; meV += ((if (meOn) 1f else 0f) - meV) * e
            ringV += ((if (way != 0) 1f else 0f) - ringV) * e
            if (!herOn && !meOn && way == 0 && herV < .01f && meV < .01f && ringV < .01f) { herV = 0f; meV = 0f; ringV = 0f; anim.cancel(); last = 0L }
            invalidate()
        }
        private fun sync() {
            if (!seen) { anim.cancel(); last = 0L; return }
            if (Lite.reducedMotion) { herV = if (herOn) 1f else 0f; meV = if (meOn) 1f else 0f; ringV = if (way != 0) 1f else 0f; t = 1.6f; invalidate(); return }
            if ((herOn || meOn || way != 0 || herV > 0f || meV > 0f || ringV > 0f) && !anim.isStarted) { last = 0L; anim.start() }
        }
        override fun onVisibilityAggregated(isVisible: Boolean) { super.onVisibilityAggregated(isVisible); seen = isVisible; sync() }
        override fun onDetachedFromWindow() { seen = false; anim.cancel(); super.onDetachedFromWindow() }

        private fun glow(c: Canvas, shape: Path?, tint: Int, v: Float, x: Float, y: Float, size: Float, beat: Float) {
            if (shape == null || v < .02f) return
            val k = 1f + (.05f + .05f * beat) * v
            c.save(); c.translate(Ui.dp(x), Ui.dp(y)); c.scale(k, k, Ui.dp(size / 2f), Ui.dp(size / 2f))
            halo.color = tint; halo.alpha = (255 * min(1f, v * 1.3f) * .8f).toInt(); c.drawPath(shape, halo); c.restore()
        }
        override fun onDraw(c: Canvas) {
            val syl = .55f + .45f * kotlin.math.abs(sin(t * 6.1f) * sin(t * 2.3f + 2f))   // (words with small gaps, like real talk)
            glow(c, herShape, herTint, herV, HX, HY, HER, syl); glow(c, meShape, meTint, meV, MX, MY, ME, syl)
            val a = herV * syl; val b = meV * syl
            if (ringV > .01f) glow(c, herShape, herTint, ringV * .85f, HX, HY, HER, .5f + .5f * sin(t * 3.1f))
            for (g in 0 until 4) {
                var n = 0
                for (i in g * 5 until min(N, g * 5 + 5)) {
                    val p = i / (N - 1f)
                    val x = 314f - i * 11.6f; val y = 364f + 39f * sin((p - .5) * PI).toFloat()
                    val w1 = .5f + .5f * sin(t * 9f - p * 11f); val w2 = .5f + .5f * sin(t * 9f + p * 11f); val r = .6f + .4f * sin(i * 2.7f + t * 13f)
                    // her voice starts at her end and runs to me, mine the other way
                    val run = maxOf(0f, sin(t * 4.4f + p * 7f * lastWay)); val hum = ringV * run * run * 17f
                    val h = 7f + hum + a * (1f - .5f * p) * 56f * (.35f + .65f * w1) * r + b * (.5f + .5f * p) * 56f * (.35f + .65f * w2) * r
                    val hh = maxOf(.4f, h - 5f) / 2f
                    pts[n++] = Ui.dp(x); pts[n++] = Ui.dp(y - hh); pts[n++] = Ui.dp(x); pts[n++] = Ui.dp(y + hh)
                }
                bar.color = COLORS[g]; c.drawLines(pts, 0, n, bar)
            }
        }
    }

    companion object {
        private var photo = ""; private var small = ""; private var photoOf = "?"
        /** my own photo, as Home knows it (so I stand on a call's page at once, before the server's answer) */
        fun remember(raws: List<String>) { small = raws.firstOrNull().orEmpty(); photo = raws.lastOrNull().orEmpty(); photoOf = ReadCache.account() }
        /** is it one of my own pictures? (a page that has no picture of the other one gives mine) */
        fun isMine(ctx: Context, raw: String) = raw.isNotEmpty() && (raw == mine(ctx) || (photoOf == ReadCache.account() && (raw == photo || raw == small)))
        /** my picture on a call: my avatar, else my photo, else the face the app shows for me */
        fun mine(ctx: Context): String = TrueFindArt.selected(MyRing.avatar)?.let { "asset:$it" }
            ?: (if (photoOf == ReadCache.account()) photo else "").ifEmpty { if (ReadCache.account().isEmpty()) "asset:" + TrueFindArt.path(if (GoOnlineMode.isGirl(ctx)) "Sneha" else "Ankit") else MemberPortraits.ofCall("", ReadCache.account(), girl = GoOnlineMode.isGirl(ctx)) }

        /** the sheet's size and places, from his picture (390 wide, without the strip behind the phone's clock) */
        const val W = 390f
        const val H = 590f
        private const val HER = 218f; private const val HX = 164f; private const val HY = 66f
        private const val ME = 172f; private const val MX = 14f; private const val MY = 384f
        private const val N = 19
        private val COLORS = intArrayOf(Ui.c("#FFB27A"), Ui.c("#F39BC4"), Ui.c("#B9A8FF"), Ui.c("#6C4BFF"))
        private val BARS = floatArrayOf(9f, 15f, 11f)
    }
}

/**
 * The same page before the talk (owner, 30 Dec 2026: "ऑडियो कॉल पर ये वाली लगानी है"): looking for someone, calling, ringing, an
 * incoming voice call, declined, no answer. At the left the kind of call, how it stands and one small line; both of us with
 * small waves between; the price beside me. When it is picked up only the words change ([CallPair] stays where it is).
 */
@SuppressLint("ViewConstructor")
internal class CallWait(ctx: Context) : FrameLayout(ctx) {
    private val kind = CallKit.t(ctx, "", 15f, One.SUB, 700).apply { maxLines = 2; maxWidth = Ui.dpi(ROOM) }
    private val state = One.title(ctx, "", 28f).apply { maxLines = 3; maxWidth = Ui.dpi(ROOM) }
    private val note = CallKit.t(ctx, "", 14f, One.SUB, 400).apply { maxLines = 7; maxWidth = Ui.dpi(ROOM) }
    private val name = One.title(ctx, "", 16f).apply { maxWidth = Ui.dpi(120f); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
    private val price = CallKit.t(ctx, "", 13.5f, One.INK, 700)
    private val priceRow = Tf.row(ctx, Gravity.CENTER)
    private val pair: CallPair

    init {
        clipChildren = false
        val time = Tf.col(ctx)
        time.addView(kind, Tf.ll()); time.addView(state, Tf.ll(t = 4f)); time.addView(note, Tf.ll(t = 5f))
        priceRow.addView(HD.coin(ctx), Tf.ll(Ui.dpi(16f), Ui.dpi(16f), r = 5f)); priceRow.addView(price)
        val rec = FrameLayout(ctx)
        rec.addView(priceRow, LayoutParams(Ui.dpi(140f), -2).apply { topMargin = Ui.dpi(12f) })
        pair = CallPair(ctx, time, rec)
        pair.tags(name)
        addView(pair, LayoutParams(-1, -1))
    }
    /** [way]: see [CallPair.ring]; [over]: the call is over */
    fun bind(kind0: String, state0: String, note0: String, who: String, rate: Int, her: String, me: String, way: Int, over: Boolean = false) {
        put(kind, kind0); put(state, state0); put(note, note0)
        put(name, who); put(price, if (rate > 0) "$rate coins/min" else ""); priceRow.visibility = if (rate > 0) VISIBLE else GONE
        state.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.dp(28f))
        // (its longest word stands on one line)
        val room = Ui.dpi(ROOM); val word = state0.split(' ').maxByOrNull { state.paint.measureText(it) }.orEmpty()
        while (state.textSize > Ui.dp(20f) && state.paint.measureText(word) > room) state.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, state.textSize - Ui.dp(1f))
        pair.people(her, me); pair.ring(way); pair.pale(over)
    }
    private fun put(v: TextView, s: String) { if (v.text.toString() != s) v.text = s; val g = if (s.isEmpty()) GONE else VISIBLE; if (v.visibility != g) v.visibility = g }
    private companion object { const val ROOM = 142f }
}
