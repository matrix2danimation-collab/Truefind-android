package app.truefind.android

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * THE PURPLE STAGE (owner, 28 Dec 2026, his pick 12 C of four calling screens): every call page — finding someone, calling,
 * ringing, the incoming call, the voice call, the video call with a camera off — is Home's Live card made as big as the
 * page: a purple stage with two soft light beams and a few stars, the 3D friend (or the member's photo) standing on it,
 * voice bars at both sides, and under it a white sheet with the name, the price and the buttons. The purple goes up behind
 * the phone's clock too ([Strip]).
 */
internal object Stage {
    private val COLORS = intArrayOf(Ui.c("#2B0F9A"), Ui.c("#5A2FE8"), Ui.c("#9B7BFF"))
    /** the small quiet words on the stage */
    val SOFT = Ui.c("#EDE7FF")
    /** a round button on the stage: only its edge */
    val LINE = Color.argb(89, 255, 255, 255)
    val GLASS = Color.argb(46, 255, 255, 255)
    val DOT = Ui.c("#4ADE80")

    /** the picture is always painted for this height, so the strip behind the clock and the page under it are one */
    fun height(ctx: Context): Float = ctx.resources.displayMetrics.heightPixels * .72f

    /** the stage's own picture, [w] × [h], painted from the top of the screen */
    class Art(val w: Float, val h: Float, stars: Boolean = true) {
        private val fill = Paint().apply {
            shader = LinearGradient(0f, 0f, 1f, 1f, COLORS, floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP).apply { setLocalMatrix(Matrix().apply { setScale(w, h) }) }
        }
        private val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        private val beamA = beam(-.10f, .55f, .487f, -.03f, .641f, -.03f, -.10f, .75f)
        private val beamB = beam(-.313f, 1.45f, 1.077f, .20f, 1.077f, .48f, -.143f, 1.45f)   // (down to the page's foot: the sheet is not always there)
        private fun beam(vararg v: Float) = Path().apply { moveTo(v[0] * w, v[1] * h); for (i in 2 until v.size step 2) lineTo(v[i] * w, v[i + 1] * h); close() }
        private val dots: FloatArray
        private val sparks = Path()
        init {
            val r = java.util.Random(4)
            dots = FloatArray(26 * 4) { i -> when (i % 4) { 0 -> r.nextFloat() * w; 1 -> r.nextFloat() * h * .92f; 2 -> Ui.dp(.7f + r.nextFloat() * 1.3f); else -> .25f + r.nextFloat() * .5f } }
            val m = Matrix()
            if (stars) for (s in arrayOf(floatArrayOf(.12f, .27f, 1f), floatArrayOf(.88f, .245f, .8f), floatArrayOf(.93f, .50f, 1.1f), floatArrayOf(.075f, .47f, .75f))) {
                val p = androidx.core.graphics.PathParser.createPathFromPathData("M0-10C1.2-3 3-1.2 10 0C3 1.2 1.2 3 0 10C-1.2 3-3 1.2-10 0C-3-1.2-1.2-3 0-10Z")
                m.setScale(Ui.dp(s[2]), Ui.dp(s[2])); m.postTranslate(s[0] * w, s[1] * h); p.transform(m); sparks.addPath(p)
            }
        }
        fun draw(c: Canvas, bottom: Float) {
            c.drawRect(0f, 0f, w, maxOf(h, bottom), fill)
            white.alpha = 23; c.drawPath(beamA, white)
            white.alpha = 20; c.drawPath(beamB, white)
            var i = 0
            while (i < dots.size) { white.alpha = (255 * dots[i + 3]).toInt(); c.drawCircle(dots[i], dots[i + 1], dots[i + 2], white); i += 4 }
            white.alpha = 255; c.drawPath(sparks, white)
        }
    }

    /** the stage behind a page (the page starts under the phone's status bar; the picture starts at the top of the screen) */
    class Back(ctx: Context, private val stars: Boolean = true) : View(ctx), UnderClock {
        override fun clockStrip(): Drawable = Strip(context)
        private var art: Art? = null
        private var above = 0f
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        private fun top(): Float = (ViewCompat.getRootWindowInsets(this)?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())?.top ?: 0).toFloat()
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) { above = top(); val h = height(context); if (r > l && (art == null || art!!.w != (r - l).toFloat() || art!!.h != h)) art = Art((r - l).toFloat(), h, stars) }
        override fun onDraw(c: Canvas) { val a = art ?: return; c.save(); c.clipRect(0, 0, width, height); c.translate(0f, -above); a.draw(c, height + above); c.restore() }
    }

    /** the same picture's top, behind the phone's clock */
    class Strip(private val ctx: Context) : Drawable() {
        private var art: Art? = null
        override fun draw(c: Canvas) {
            val b = bounds
            if (b.width() <= 0) return
            val a = art?.takeIf { it.w == b.width().toFloat() } ?: Art(b.width().toFloat(), height(ctx)).also { art = it }
            c.save(); c.clipRect(b); a.draw(c, 0f); c.restore()
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(cf: ColorFilter?) {}
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.OPAQUE
    }

    /**
     * Who stands on the stage: one of the app's friends cut out, standing on the sheet's edge ([UNDER] of it behind the
     * sheet), or a member's own photo in its soft shape.
     */
    class Person(ctx: Context) : View(ctx) {
        private var raw = "?"
        private var bmp: Bitmap? = null
        private var friend = false
        private var ratio = 1f
        private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val dst = RectF()
        /** the call is over: less colour */
        var pale = false
            set(v) { if (field == v) return; field = v; p.colorFilter = if (v) PALE else null; invalidate() }

        fun set(raw0: String?) {
            val r = raw0.orEmpty()
            if (r == raw && (bmp != null || r.isEmpty())) return
            raw = r; bmp = null; invalidate()
            if (r.isEmpty()) return
            val name = Friend.nameOf(r)
            friend = name != null
            val px = Ui.dpi(if (name != null) 400f else 290f); val shape = Friend.kind(null, r)
            // the same person on the next page of the call stands there at once; a new one comes up
            val kept = if (name != null) Friend.standing(name, px) else Friend.ready(r, px, shape, 0)
            if (kept != null) { put(kept); animate().cancel(); alpha = 1f; translationY = 0f; return }
            val got = { b: Bitmap? -> if (raw == r && b != null) { put(b); rise() } }
            if (name != null) Friend.stand(context, name, px, got) else Friend.open(context, r, px, shape, 0, got)
        }
        private fun put(b: Bitmap) { bmp = b; ratio = b.width / b.height.toFloat(); invalidate() }
        /** comes up from behind the sheet */
        private fun rise() {
            animate().cancel()
            alpha = 0f; translationY = Ui.dp(26f)
            animate().alpha(1f).translationY(0f).setDuration(360).setInterpolator(CallKit.EASE_OUT_BACK).start()
        }
        override fun onDraw(c: Canvas) {
            val b = bmp ?: return
            if (width == 0 || height == 0) return
            if (friend) {
                // the picture has [Friend.STAND_PAD] of its height round it for the shadow
                val k = 1f + Friend.STAND_PAD * 2f
                val bw = b.width / (b.height / k) - Friend.STAND_PAD * 2f   // the friend's own width ÷ height
                val h = minOf((height + Ui.dp(UNDER)) * .95f, Ui.dp(400f), width * .82f / bw)
                val full = h * k; val fw = full * ratio
                val bottom = height + Ui.dp(UNDER) + h * Friend.STAND_PAD
                dst.set((width - fw) / 2f, bottom - full, (width + fw) / 2f, bottom)
            } else {
                val s = minOf(height * .80f, width * .80f, Ui.dp(300f)); val pad = s * Friend.PAD
                val x = (width - s) / 2f; val y = (height - s) / 2f - Ui.dp(4f)
                dst.set(x - pad, y - pad, x + s + pad, y + s + pad)
            }
            c.drawBitmap(b, null, dst, p)
        }
        companion object { const val UNDER = 22f }
    }

    // ── the pieces of a call page ──

    private val LEFT = floatArrayOf(8f, 16f, 28f, 40f, 24f, 34f, 18f, 10f)
    private val RIGHT = floatArrayOf(9f, 18f, 34f, 22f, 38f, 26f, 14f, 8f)
    private val BARS = Color.argb(191, 255, 255, 255)
    fun leftBars(ctx: Context) = TalkWave(ctx, LEFT, BARS)
    fun rightBars(ctx: Context) = TalkWave(ctx, RIGHT, BARS)

    /** a round button at the stage's top (Report): its white edge only */
    fun round(ctx: Context, icon: Drawable, label: String, onClick: () -> Unit): FrameLayout = FrameLayout(ctx).apply {
        background = Tf.circle(Color.argb(20, 255, 255, 255), 1.5f, LINE); contentDescription = label
        addView(ImageView(ctx).apply { setImageDrawable(icon) }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        setOnClickListener { onClick() }
        Ui.pressable(this, .94f)
    }

    /** the white sheet under the stage: name, price, buttons */
    fun sheet(ctx: Context): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = Tf.topRound(Color.WHITE, 30f)
        isClickable = true
        clipChildren = false; clipToPadding = false
        setPadding(Ui.dpi(22f), Ui.dpi(22f), Ui.dpi(22f), Ui.dpi(22f))
    }

    /** short words for the time the coins still last: "1 h 21 min left" · "12 min left" · the last ten minutes as a clock; on a
     *  [narrow] phone "81 min left" · "2 h left" (it stands beside the Reconnect button) */
    fun left(s: Long, narrow: Boolean = false): String = when {
        s >= 6000 && narrow -> "${s / 3600} h left"
        s >= 3600 && narrow -> "${s / 60} min left"
        s >= 3600 -> "${s / 3600} h ${s / 60 % 60} min left"
        s >= 600 -> "${s / 60} min left"
        else -> "${CallKit.fmt(s)} left"
    }

    /**
     * A call page before and besides the talk: the stage with its [title] and [sub] on top, the friend with soft white rings,
     * and the sheet with the [name], a [line] and whatever the page puts in [buttons].
     */
    @SuppressLint("ViewConstructor")
    open class Page(ctx: Context) : FrameLayout(ctx) {
        val rings = CallPortraitWave(ctx, Color.WHITE)
        val person = Person(ctx)
        val waveL = leftBars(ctx)
        val waveR = rightBars(ctx)
        val title: TextView = One.title(ctx, "", 20f, Color.WHITE).apply { gravity = Gravity.CENTER }
        val sub: TextView = CallKit.t(ctx, "", 14f, SOFT, 700).apply { gravity = Gravity.CENTER }
        val dot = CallKit.blinkDot(ctx, DOT)
        val name: TextView = One.title(ctx, "", 29f).apply { gravity = Gravity.CENTER; maxLines = 2 }
        val line: TextView = CallKit.t(ctx, "", 15f, One.SUB, 400).apply { gravity = Gravity.CENTER }
        val sheet = sheet(ctx)
        val buttons = FrameLayout(ctx).apply { clipChildren = false }
        /** the part over the sheet */
        val scene = FrameLayout(ctx).apply { clipChildren = false }
        private val back = Back(ctx)
        private val stand = ArrayList<View>()
        private val texts = Tf.col(ctx)
        /** a voice call: the white page with both of us ([CallWait]) in the purple stage's place; null: the stage */
        protected var wait: CallWait? = null
            private set

        /** a voice call's look on or off (video keeps the purple stage) */
        protected fun voice(on: Boolean) {
            if (on == (wait != null)) return
            val g = if (on) GONE else VISIBLE
            back.visibility = g; texts.visibility = g; for (v in stand) v.visibility = g
            wait?.let { scene.removeView(it) }
            wait = if (on) CallWait(context).also { scene.addView(it, LayoutParams(-1, -1)) } else null
            sheet.background = if (on) Tf.box(Color.WHITE, 28f, 1f, One.EDGE) else Tf.topRound(Color.WHITE, 30f)
            sheet.elevation = if (on) Ui.dp(3f) else 0f
            if (on) sheet.setPadding(Ui.dpi(10f), Ui.dpi(16f), Ui.dpi(10f), Ui.dpi(14f)) else sheet.setPadding(Ui.dpi(22f), Ui.dpi(22f), Ui.dpi(22f), Ui.dpi(22f))
            sheet.layoutParams = (sheet.layoutParams as LinearLayout.LayoutParams).apply {
                val m = if (on) Ui.dpi(12f) else 0
                setMargins(m, if (on) 0 else -Ui.dpi(OVER), m, if (on) Ui.dpi(20f) else 0)
            }
            buttons.layoutParams = (buttons.layoutParams as LinearLayout.LayoutParams).apply { topMargin = if (on) 0 else Ui.dpi(18f) }
            told()
        }
        private fun told() = CallKit.stageShown(this, up && !covered && wait == null)

        init {
            isClickable = true   // nothing under a call page can be tapped
            clipChildren = false
            setBackgroundColor(One.PAGE)
            addView(back, LayoutParams(-1, -1))
            val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; clipChildren = false }
            addView(col, LayoutParams(-1, -1))
            // the friend and the rings stand between the words on top and the sheet
            val room = FrameLayout(ctx).apply { clipChildren = false }
            room.addView(rings, LayoutParams(Ui.dpi(370f), Ui.dpi(330f), Gravity.CENTER))
            room.addView(person, LayoutParams(-1, -1))
            scene.addView(room, LayoutParams(-1, -1).apply { topMargin = Ui.dpi(TOP); bottomMargin = Ui.dpi(OVER) })
            scene.addView(waveL, LayoutParams(-2, -2, Gravity.START or Gravity.CENTER_VERTICAL).apply { leftMargin = Ui.dpi(16f); topMargin = Ui.dpi(30f) })
            scene.addView(waveR, LayoutParams(-2, -2, Gravity.END or Gravity.CENTER_VERTICAL).apply { rightMargin = Ui.dpi(16f); topMargin = Ui.dpi(74f) })
            val top = Tf.col(ctx, Gravity.CENTER_HORIZONTAL)
            top.addView(title, Tf.ll())
            val r = Tf.row(ctx, Gravity.CENTER)
            r.addView(dot, Tf.ll(Ui.dpi(8f), Ui.dpi(8f), r = 6f)); r.addView(sub)
            top.addView(r, Tf.ll(t = 3f))
            scene.addView(top, LayoutParams(-1, -2).apply { topMargin = Ui.dpi(14f); leftMargin = Ui.dpi(64f); rightMargin = Ui.dpi(64f) })
            stand.addAll(listOf(room, top))
            col.addView(scene, LinearLayout.LayoutParams(-1, 0, 1f))
            sheet.gravity = Gravity.CENTER_HORIZONTAL
            texts.addView(name, Tf.ll(Tf.M, Tf.W))
            texts.addView(line, Tf.ll(Tf.M, Tf.W, t = 3f))
            sheet.addView(texts, Tf.ll(Tf.M, Tf.W))
            sheet.addView(buttons, Tf.ll(Tf.M, Tf.W, t = 18f))
            // (the stage goes a little behind the sheet's round corners)
            col.addView(sheet, LinearLayout.LayoutParams(-1, -2).apply { topMargin = -Ui.dpi(OVER) })
        }
        /** fades in; the sheet comes up from below */
        fun enter() {
            alpha = 0f; animate().alpha(1f).setDuration(260).start()
            sheet.translationY = Ui.dp(300f)
            sheet.animate().translationY(0f).setStartDelay(40).setDuration(460).setInterpolator(CallKit.EASE_OUT_BACK).start()
        }
        fun words(v: TextView, s: CharSequence) { if (v.text.toString() != s.toString()) v.text = s; val g = if (s.isEmpty()) GONE else VISIBLE; if (v.visibility != g) v.visibility = g }
        private var up = false
        /** a pop-up dims this page: the strip behind the clock is navy again */
        var covered = false
            set(v) { if (field != v) { field = v; told() } }
        override fun onVisibilityAggregated(isVisible: Boolean) { super.onVisibilityAggregated(isVisible); up = isVisible; CallKit.nightShown(this, isVisible, One.PAGE); told() }
        override fun onDetachedFromWindow() { CallKit.nightShown(this, false); CallKit.stageShown(this, false); super.onDetachedFromWindow() }
    }
    /** the words on top take this much (dp); the stage goes this far behind the sheet's round corners */
    const val TOP = 62f
    const val OVER = 30f

    /** a round button of the sheet with its word under it: light purple, or red to end the call */
    fun ctl(ctx: Context, label: String, icon: String, size: Float = 58f, onClick: () -> Unit) =
        CallKit.RoundBtn(ctx, label, size, One.TINT, 0f, Color.TRANSPARENT, CallKit.svg(icon, 25f, One.DEEP), labelWeight = 400, onClick = onClick).apply { text.setTextColor(One.SUB); minimumWidth = 0 }
    fun end(ctx: Context, label: String, size: Float = 64f, onClick: () -> Unit) =
        CallKit.RoundBtn(ctx, label, size, One.RED, 0f, Color.TRANSPARENT, CallKit.svg(CallKit.PHONE, 31f), 135f, labelWeight = 400, onClick = onClick).apply { text.setTextColor(One.SUB); minimumWidth = 0 }
    /** the buttons side by side, each the same share of the sheet; their circles stand on one middle line */
    fun row(ctx: Context, vararg v: View): LinearLayout = Tf.row(ctx, Gravity.BOTTOM).apply { clipChildren = false; for (b in v) addView(b, LinearLayout.LayoutParams(0, -2, 1f)) }
}
