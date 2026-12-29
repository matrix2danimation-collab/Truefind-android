package app.truefind.android.login

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import android.os.Build
import android.util.LruCache
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.graphics.PathParser
import app.truefind.android.Api
import app.truefind.android.Brand
import app.truefind.android.Lite
import app.truefind.android.One
import app.truefind.android.T36
import app.truefind.android.StageTop
import app.truefind.android.Tf
import app.truefind.android.Ui
import app.truefind.android.UnderClock
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Sign-up on the purple stage (owner, 29 Dec 2026, 20:59: his pick B "बैंगनी स्टेज" of two): the app's own avatars show what to
 * do on each page — the girl in the armchair holds up a phone with the code, the girl points at the code boxes, the two
 * point at Male and Female, the girl speaks into a microphone, and the last one holds a card on which the name appears.
 *
 * A page = the stage ([StageScene]: logo, step dots, title with its second part in yellow, one line) and a white sheet under it.
 * The sheet takes what its content needs, the stage the rest ([StageLook.high] at most, [StageLook.low] at least: then the page
 * scrolls), so it fits every phone, also with the keyboard up. The avatar stands on the sheet's edge and shrinks with the stage.
 */
internal class StageLook(
    val art: String,
    /** the stage's height on a 390 wide phone, and the least it can do with (dp) */
    val high: Float, val low: Float,
    /** the avatar on a 390 wide phone: left edge, width, and the picture's height ÷ width */
    val x: Float, val w: Float, val ratio: Float,
    /** which part of the picture stands over the sheet's edge (1: all of it; the pointing finger goes past it) */
    val base: Float = 1f,
    /** nothing above this line belongs to the avatar (dp) */
    val top: Float = 50f,
    /** 0: keeps its left side when it shrinks, 1: its right side, .5: its middle */
    val pull: Float = 1f,
    /** the avatar goes over the sheet (a finger, the chair's legs) */
    val front: Boolean = false,
    /** the finger taps now and then */
    val taps: Boolean = false,
    /** how much bigger it may get on a page with room to spare */
    val most: Float = 1f,
    /** the sheet's content begins this much over the sheet's edge (the Male / Female cards) */
    val lift: Float = 0f,
) {
    companion object {
        val SEAT = StageLook("seat", 392f, 204f, 152f, 252f, 1150f / 912f, .918f, 50f, 1f, front = true, most = 1.1f)
        val POINT = StageLook("girlpoint", 346f, 246f, 152f, 232f, 1000f / 757f, .93f, 61f, 1f, front = true, taps = true)
        val PAIR = StageLook("pair", 400f, 244f, 26f, 338f, 929f / 1150f, 1f, 122f, .5f, taps = true, lift = 22f)
        val MIC = StageLook("mic", 400f, 270f, 2f, 236f, 1000f / 911f, 1f, 126f, 0f)
        val GIRL_CARD = StageLook("girlcard", 374f, 268f, 146f, 236f, 1000f / 767f, .948f, 70f, 1f)
        val BOY_CARD = StageLook("boycard", 374f, 268f, 142f, 244f, 1000f / 789f, .948f, 70f, 1f)
        /** the empty card in the avatar's hands, between the fingers (parts of the picture) */
        val GIRL_NAME = RectF(.165f, .600f, .835f, .915f)
        val BOY_NAME = RectF(.160f, .592f, .840f, .855f)
    }
}

/** The avatars' pictures: read beside the page (never on its thread), the last three are kept until sign-up is over. */
internal object StageArt {
    private val kept = object : LruCache<String, Bitmap>(3) {}
    private var life = 0
    fun ready(name: String): Bitmap? = kept.get(name)
    fun load(ctx: Context, name: String, then: (Bitmap?) -> Unit) {
        kept.get(name)?.let { then(it); return }
        val app = ctx.applicationContext; val my = life
        Api.async({ read(app, name) }) { b -> if (b != null && my == life) kept.put(name, b); then(b) }
    }
    /** the next page's picture is ready before the page is opened */
    fun warm(ctx: Context, vararg names: String) { for (n in names) if (kept.get(n) == null) load(ctx, n) {} }
    fun clear() { life++; kept.evictAll() }
    private fun read(ctx: Context, name: String): Bitmap? {
        fun decode(o: BitmapFactory.Options) = try { ctx.assets.open("login/stage/$name.webp").use { BitmapFactory.decodeStream(it, null, o) } } catch (e: Throwable) { null }
        // (straight into the graphics memory: showing it costs the page nothing)
        if (Build.VERSION.SDK_INT >= 28) decode(BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.HARDWARE })?.let { return it }
        return decode(BitmapFactory.Options())
    }
}

/** the purple of the app's stage, two soft beams, a few stars at the right (never behind the words) */
private class StageGround : Drawable(), UnderClock {
    override fun clockStrip(): Drawable = StageTop()
    private val fill = Paint()
    private val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val a = Path(); private val b = Path(); private val star = Path()
    private val dots = floatArrayOf(.70f, .075f, 1.1f, .5f, .97f, .30f, 1.4f, .55f, .90f, .62f, 1.2f, .5f, .965f, .80f, 1.6f, .45f, .62f, .90f, 1f, .45f, .56f, .80f, 1.3f, .4f, .80f, .035f, 1f, .5f)
    override fun onBoundsChange(r: android.graphics.Rect) {
        val w = r.width().toFloat(); val h = r.height().toFloat()
        if (w <= 0f || h <= 0f) return
        fill.shader = LinearGradient(0f, 0f, 1f, 1f, intArrayOf(Ui.c("#2B0F9A"), Ui.c("#5A2FE8"), Ui.c("#9B7BFF")), floatArrayOf(0f, .5f, 1f), Shader.TileMode.CLAMP).apply { setLocalMatrix(Matrix().apply { setScale(w, h) }) }
        fun beam(p: Path, vararg v: Float) { p.reset(); p.moveTo(v[0] * w, v[1] * h); for (i in 2 until v.size step 2) p.lineTo(v[i] * w, v[i + 1] * h); p.close() }
        beam(a, -.10f, .55f, .487f, -.05f, .641f, -.05f, -.10f, .75f)
        beam(b, .154f, 1.05f, 1.077f, .20f, 1.077f, .48f, .385f, 1.05f)
        star.reset(); val m = Matrix()
        for (s in arrayOf(floatArrayOf(.905f, .135f, .85f), floatArrayOf(.955f, .68f, 1.05f))) {
            m.setScale(Ui.dp(s[2]), Ui.dp(s[2])); m.postTranslate(s[0] * w, s[1] * h)
            star.addPath(Path(SPARK).apply { transform(m) })
        }
    }
    override fun draw(c: Canvas) {
        val w = bounds.width().toFloat(); val h = bounds.height().toFloat()
        c.drawRect(0f, 0f, w, h, fill)
        c.save(); c.clipRect(0f, 0f, w, h)
        white.alpha = 23; c.drawPath(a, white); white.alpha = 20; c.drawPath(b, white)
        var i = 0
        while (i < dots.size) { white.alpha = (255 * dots[i + 3]).toInt(); c.drawCircle(dots[i] * w, dots[i + 1] * h, Ui.dp(dots[i + 2]), white); i += 4 }
        white.alpha = 255; c.drawPath(star, white); c.restore()
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.OPAQUE
    private companion object { val SPARK: Path = PathParser.createPathFromPathData("M0-10C1.2-3 3-1.2 10 0C3 1.2 1.2 3 0 10C-1.2 3-3 1.2-10 0C-3-1.2-1.2-3 0-10Z") }
}

/** the final logo in white (the same shapes: [Brand]) */
private class WhiteLogo(ctx: Context) : View(ctx) {
    init { contentDescription = "True Find"; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(Math.ceil((Ui.dp(H) * Brand.RATIO).toDouble()).toInt(), Ui.dpi(H))
    override fun onDraw(c: Canvas) = Brand.drawWhite(c, 0f, 0f, Ui.dp(H))
    private companion object { const val H = 25f }
}

/** where he is: a long dot for this page */
private class StageDots(ctx: Context, private val at: Int, private val of: Int) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    init { contentDescription = "Step $at of $of"; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(Ui.dpi(22f + (of - 1) * 13f), Ui.dpi(8f))
    override fun onDraw(c: Canvas) {
        var x = 0f; val h = height.toFloat()
        for (i in 1..of) { val w = Ui.dp(if (i == at) 22f else 8f); p.color = if (i <= at) Color.WHITE else Color.argb(89, 255, 255, 255); c.drawRoundRect(x, 0f, x + w, h, h / 2f, h / 2f, p); x += w + Ui.dp(5f) }
    }
}

/** one avatar: it comes up once its picture is there; [taps]: the finger taps twice every few seconds */
private class StageAvatar(ctx: Context) : ImageView(ctx) {
    private var name = ""
    private var taps = false
    private var live = false; private var seen = false
    private var nudge = 0f
    private val tap = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 3600L; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator(); startDelay = 900L
        addUpdateListener {
            val t = it.animatedValue as Float
            val y = if (t < .26f) Ui.dp(5f) * sin(t / .13f * Math.PI.toFloat()).let { v -> v * v } else 0f
            // (drawn again only while the finger moves: a quarter of the time)
            if (nudge != y) { nudge = y; invalidate() }
        }
    }
    init { scaleType = ScaleType.FIT_XY; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    fun show(n: String, taps: Boolean) {
        this.taps = taps; sync()
        if (n == name) return
        val first = name.isEmpty(); name = n
        val was = StageArt.ready(n)
        if (was != null) { setImageBitmap(was); if (!first) come(); return }
        setImageDrawable(null)
        StageArt.load(context, n) { b -> if (b != null && name == n) { setImageBitmap(b); come() } }
    }
    private fun come() { if (Lite.reducedMotion) return; alpha = 0f; animate().alpha(1f).setDuration(220).start() }
    fun live(v: Boolean) { live = v; sync() }
    private fun sync() { if (taps && live && seen && !Lite.reducedMotion) { if (!tap.isStarted) tap.start() } else { tap.cancel(); if (nudge != 0f) { nudge = 0f; invalidate() } } }
    override fun onVisibilityAggregated(isVisible: Boolean) { super.onVisibilityAggregated(isVisible); seen = isVisible; sync() }
    override fun onDetachedFromWindow() { seen = false; tap.cancel(); super.onDetachedFromWindow() }
    override fun onDraw(c: Canvas) { if (nudge == 0f) { super.onDraw(c); return }; c.save(); c.translate(0f, nudge); super.onDraw(c); c.restore() }
}

/**
 * One sign-up page: [look] says who stands where, [words] what stands beside; [sheet]: the white part (fill it, a
 * [LK.grow] in it pushes what follows to the page's foot).
 */
@SuppressLint("ViewConstructor")
internal class StagePage(ctx: Context, private var look: StageLook, step: Int, of: Int, words: View, private val wide: Boolean = false, private val centred: Boolean = false, close: (() -> Unit)? = null) : ScrollView(ctx) {
    val sheet: LinearLayout = LK.col(ctx).apply { setPadding(Ui.dpi(20f), Ui.dpi(22f), Ui.dpi(20f), Ui.dpi(20f)); isClickable = true }
    /** something of its own in the stage, at the right (the line to read aloud) */
    private var extra: View? = null
    /** drawn on the avatar, e.g. the name on the card: [part] of the picture */
    private var onArt: View? = null; private var part = RectF()
    /** with the keyboard up on a small phone the page is scrolled so far that this stays in sight */
    var keep: View? = null
    private val avatar = StageAvatar(ctx)
    private val scene = FrameLayout(ctx).apply { background = StageGround(); LK.noClip(this) }
    private val body = Body(ctx)
    private var words = words
    private var dots: View? = null
    private var room = 0; private var settledRoom = 0; private var again = false

    init {
        isVerticalScrollBarEnabled = false; overScrollMode = OVER_SCROLL_NEVER; isFillViewport = true
        setBackgroundColor(Color.WHITE)
        // (Android lays a grey film over a page that takes the focus while keys, not fingers, are in use)
        if (Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
        val white = Tf.topRound(Color.WHITE, 32f)
        sheet.background = if (look.lift > 0f) android.graphics.drawable.InsetDrawable(white, 0, Ui.dpi(look.lift), 0, 0) else white
        // (such a background brings its own inner space with it: said again)
        if (look.lift > 0f) sheet.setPadding(Ui.dpi(20f), 0, Ui.dpi(20f), Ui.dpi(20f))
        scene.addView(WhiteLogo(ctx), LK.flp(-2, -2, Gravity.TOP or Gravity.START, l = 20f, t = 14f))
        if (close != null) scene.addView(FrameLayout(ctx).apply {
            background = Tf.circle(Color.argb(48, 255, 255, 255)); contentDescription = "Close"
            addView(ImageView(ctx).apply { setImageDrawable(WK.ico(WK.CLOSE, Color.WHITE, 20f)) }, LayoutParams(Ui.dpi(20f), Ui.dpi(20f), Gravity.CENTER))
            LK.click(this, .94f, close)
        }, LK.flp(Ui.dpi(40f), Ui.dpi(40f), Gravity.TOP or Gravity.END, r = 16f, t = 7f))
        dots(step, of); say(words, wide)
        body.addView(scene)
        if (!look.front) body.addView(avatar)
        body.addView(sheet)
        if (look.front) body.addView(avatar)
        addView(body, LayoutParams(-1, -2))
        avatar.show(look.art, look.taps)
    }
    private fun dots(step: Int, of: Int) {
        dots?.let { scene.removeView(it) }; dots = null
        if (step > 0) dots = StageDots(context, step, of).also { scene.addView(it, LK.flp(-2, -2, Gravity.TOP or Gravity.END, r = 20f, t = 22f)) }
    }
    private fun say(v: View, wide: Boolean) = scene.addView(v, LK.flp(if (wide) -1 else -2, -2, Gravity.TOP or Gravity.START, l = 20f, r = 20f, t = if (wide) 58f else 64f))
    /** the same page goes on to its next step (number → code): the avatar and the words change, the keyboard stays */
    fun turn(to: StageLook, step: Int, of: Int, v: View, move: Boolean) {
        if (to === look) return
        look = to; dots(step, of); scene.removeView(words); words = v; say(v, false)
        if (move && !Lite.reducedMotion) { v.alpha = 0f; v.translationX = Ui.dp(14f); v.animate().alpha(1f).translationX(0f).setDuration(240).start() }
        avatar.show(to.art, to.taps); again = true; body.jump = true; body.requestLayout()
    }
    fun extra(v: View) { extra = v; body.addView(v, body.indexOfChild(sheet)) }
    fun onArt(v: View, where: RectF) { onArt = v; part = where; body.addView(v, body.indexOfChild(avatar) + 1) }
    fun live(v: Boolean) = avatar.live(v)

    override fun onMeasure(w: Int, h: Int) { room = MeasureSpec.getSize(h); super.onMeasure(w, h) }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        if (room == settledRoom && !again) return
        val smaller = again || (settledRoom > 0 && room < settledRoom); settledRoom = room; again = false
        val k = keep ?: return
        val over = body.height - room
        if (over <= 0 || !smaller) return
        val box = android.graphics.Rect(0, 0, k.width, k.height); offsetDescendantRectToMyCoords(k, box)
        val to = (box.bottom + Ui.dpi(14f) - room).coerceIn(0, over)
        post { scrollTo(0, to) }
    }

    /** the stage, the avatar on the sheet's edge, the sheet */
    private inner class Body(ctx: Context) : ViewGroup(ctx) {
        private var stage = 0; private var was = 0
        /** the next change of size is another picture: it does not grow or shrink into its place */
        var jump = false
        init { clipChildren = false; clipToPadding = false }
        private fun exact(v: Int) = MeasureSpec.makeMeasureSpec(max(0, v), MeasureSpec.EXACTLY)
        private val free = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        private val at = RectF(); private val before = RectF()
        override fun onMeasure(ws: Int, hs: Int) {
            val w = MeasureSpec.getSize(ws)
            // (a page wider than a phone keeps a phone's measures)
            val z = min(w / Ui.dp(390f), 1.15f); val small = min(1f, z); val lift = Ui.dpi(look.lift)
            sheet.measure(exact(w), free)
            val need = sheet.measuredHeight - lift
            val low = Ui.dpi(look.low)
            stage = (room - need).coerceIn(low, max(low, Ui.dpi(look.high * z)))
            val all = max(room, stage + need)
            sheet.measure(exact(w), exact(all - stage + lift))
            // the avatar: its place on a 390 wide phone, smaller when the stage is lower
            val full = look.w * z
            val k = ((stage / Ui.density - (if (look.top > 58f) 58f + (look.top - 58f) * small else look.top * small)) / (full * look.ratio * look.base)).coerceIn(.3f, look.most)
            val aw = Ui.dp(full * k); val ah = aw * look.ratio
            val left = (w - Ui.dp(390f * z)) / 2f + Ui.dp(look.x * z) + (Ui.dp(full) - aw) * look.pull
            val top = stage - ah * look.base
            at.set(left, top, left + aw, top + ah)
            avatar.measure(exact(aw.toInt()), exact(ah.toInt()))
            onArt?.measure(exact((aw * part.width()).toInt()), exact((ah * part.height()).toInt()))
            extra?.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.AT_MOST), free)
            // (it reaches as far as it did: the sheet moves over it)
            scene.measure(exact(w), exact(max(stage, was) + Ui.dpi(UNDER)))
            // on a narrower phone the words and the bubble are as much smaller as the avatar beside them
            words.pivotX = if (wide) words.measuredWidth / 2f - (if (centred) 0f else words.measuredWidth / 2f) else 0f; words.pivotY = 0f; words.scaleX = small; words.scaleY = small
            extra?.let { it.pivotX = it.measuredWidth.toFloat(); it.pivotY = 0f; it.scaleX = small; it.scaleY = small }
            setMeasuredDimension(w, all)
        }
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val w = r - l; val lift = Ui.dpi(look.lift)
            scene.layout(0, 0, w, scene.measuredHeight)
            sheet.layout(0, stage - lift, w, stage - lift + sheet.measuredHeight)
            fun put(v: View, x: Float, y: Float) { val a = Math.round(x); val c = Math.round(y); v.layout(a, c, a + v.measuredWidth, c + v.measuredHeight) }
            put(avatar, at.left, at.top)
            onArt?.let { put(it, at.left + at.width() * part.left, at.top + at.height() * part.top) }
            extra?.let { put(it, (w - Ui.dpi(16f) - it.measuredWidth).toFloat(), Ui.dp(58f + 66f * min(1f, w / Ui.dp(390f)))) }
            // the keyboard comes or goes: the sheet and the avatar glide to their new place instead of jumping
            if (was != 0 && was != stage && isShown && !Lite.reducedMotion) {
                glide(sheet, 0f, (was - stage).toFloat(), 1f)
                if (!jump && before.width() > 0f && at.width() > 0f) {
                    val k = before.width() / at.width()
                    glide(avatar, before.left - at.left, before.top - at.top, k)
                    onArt?.let { glide(it, before.left + before.width() * part.left - at.left - at.width() * part.left, before.top + before.height() * part.top - at.top - at.height() * part.top, k) }
                }
            }
            jump = false; was = stage; before.set(at)
        }
        private fun glide(v: View, dx: Float, dy: Float, k: Float) {
            v.pivotX = 0f; v.pivotY = 0f; v.translationX = dx; v.translationY = dy; v.scaleX = k; v.scaleY = k
            v.animate().translationX(0f).translationY(0f).scaleX(1f).scaleY(1f).alpha(1f).setDuration(200).setInterpolator(android.view.animation.DecelerateInterpolator(1.6f)).start()
        }
    }

    companion object {
        /** the stage goes on behind the sheet's round corners (dp) */
        private const val UNDER = 34f
        private val YELLOW = Ui.c("#FFD84D")
        private val SOFT = Ui.c("#E9E2FF")

        /** the title ([b] in yellow, [apart]: on a line of its own), one line under it, and a glass pill */
        fun words(ctx: Context, a: String, b: String, line: TextView, size: Float, apart: Boolean, center: Boolean = false, pill: View? = null, lineW: Float = 0f): LinearLayout =
            LK.col(ctx, if (center) Gravity.CENTER_HORIZONTAL else Gravity.START).apply {
                val all = a + (if (apart) "\n" else " ") + b
                val s = android.text.SpannableString(all).apply { setSpan(android.text.style.ForegroundColorSpan(YELLOW), all.length - b.length, all.length, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
                addView(One.asTitle(LK.t(ctx, s, size, Color.WHITE, true, 1.14f), Color.WHITE).apply { if (center) gravity = Gravity.CENTER_HORIZONTAL }, LK.lp())
                if (lineW > 0f) line.maxWidth = Ui.dpi(lineW)
                addView(line, LK.lp(t = if (apart) 9f else 5f))
                if (pill != null) addView(pill, LK.lp(-2, Ui.dpi(36f), t = 14f))
            }
        fun line(ctx: Context, s: CharSequence): TextView = LK.t(ctx, s, 15f, SOFT, false, 1.42f)
        /** a small glass button on the stage */
        fun pill(ctx: Context, icon: View, label: String, tap: () -> Unit): LinearLayout = LK.row(ctx).apply {
            background = Tf.box(Color.argb(48, 255, 255, 255), 999f); setPadding(Ui.dpi(13f), 0, Ui.dpi(15f), 0)
            addView(icon); addView(LK.t(ctx, label, 14.5f, Color.WHITE, true), LK.lp(l = 7f))
            contentDescription = label
            LK.click(this, .96f, tap)
        }
    }
}

/** A box to type in with its name inside, over the words (the last sign-up page): grey edge, purple with a soft glow while typing, red when wrong. */
@SuppressLint("ViewConstructor")
internal class StageField(ctx: Context, label: String, val input: View, end: View? = null) : LinearLayout(ctx) {
    private val name = LK.t(ctx, label, 13f, One.SUB, true)
    private var look = -1
    init {
        orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setPadding(Ui.dpi(16f), Ui.dpi(9f), Ui.dpi(14f), Ui.dpi(9f))
        val c = LK.col(ctx); c.addView(name, LK.lp()); c.addView(input, LK.lp(-1, -2, t = 2f))
        addView(c, LayoutParams(0, -2, 1f))
        if (end != null) addView(end, LK.lp(l = 10f))
        look(false, false)
    }
    fun look(focused: Boolean, bad: Boolean) {
        val k = if (bad) 2 else if (focused) 1 else 0
        if (k == look) return
        look = k
        background = StageBox(k); name.setTextColor(if (bad) One.RED else if (focused) One.PRI else One.SUB)
    }
}
/** the box of a [StageField] and of the number: 0 quiet · 1 typing · 2 wrong */
internal class StageBox(private val kind: Int, private val r: Float = 19f) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val b = RectF()
    override fun draw(c: Canvas) {
        b.set(bounds); val e = Ui.dp(1f)
        // (the glow lies outside the box: what holds it lets it spill)
        if (kind != 0) { p.style = Paint.Style.FILL; p.color = if (kind == 1) Color.argb(28, 108, 75, 255) else Color.argb(24, 220, 38, 38); val g = Ui.dp(4.5f); c.drawRoundRect(b.left - g, b.top - g, b.right + g, b.bottom + g, Ui.dp(r) + g, Ui.dp(r) + g, p) }
        p.style = Paint.Style.FILL; p.color = Color.WHITE; c.drawRoundRect(b, Ui.dp(r), Ui.dp(r), p)
        p.style = Paint.Style.STROKE; p.strokeWidth = Ui.dp(2f); p.color = if (kind == 1) One.PRI else if (kind == 2) One.RED else One.EDGE
        b.inset(e, e); c.drawRoundRect(b, Ui.dp(r) - e, Ui.dp(r) - e, p)
    }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}

/** the name on the card in the avatar's hands: as big as it fits, on one line, and the age under it */
@SuppressLint("ViewConstructor")
internal class StageCard(ctx: Context) : View(ctx) {
    private val big = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = app.truefind.android.HD.fredoka(ctx); textAlign = Paint.Align.CENTER }
    private val small = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Ui.bold; color = One.SUB; textAlign = Paint.Align.CENTER }
    private var name = ""; private var under = ""
    fun set(n: String, u: String) { if (n == name && u == under) return; name = n; under = u; contentDescription = listOf(n, u).filter { it.isNotEmpty() }.joinToString(", "); invalidate() }
    override fun onDraw(c: Canvas) {
        val w = width * .95f; val h = height.toFloat(); val mid = width / 2f
        val s = name.ifEmpty { "Your name" }
        big.color = if (name.isEmpty()) Ui.c("#B4AFC6") else One.INK
        big.textSize = min(Ui.dp(21f), h * .34f)
        val wide = big.measureText(s)
        if (wide > w) big.textSize = max(Ui.dp(11f), big.textSize * w / wide * .98f)
        val t = android.text.TextUtils.ellipsize(s, big, w, android.text.TextUtils.TruncateAt.END).toString()
        small.textSize = min(Ui.dp(13f), h * .2f)
        val gap = Ui.dp(4f); val bh = big.descent() - big.ascent(); val sh = if (under.isEmpty()) 0f else small.descent() - small.ascent() + gap
        val top = (h - bh - sh) / 2f
        c.drawText(t, mid, top - big.ascent(), big)
        if (under.isNotEmpty()) c.drawText(under, mid, top + bh + gap - small.ascent(), small)
    }
}

/** Male (green) and Female (pink): the sign, a ring that becomes a tick, the word */
@SuppressLint("ViewConstructor")
internal class GenderCard(ctx: Context, private val male: Boolean) : FrameLayout(ctx) {
    private val tone = Ui.c(if (male) "#15803D" else "#DB2777")
    private val pale = Ui.c(if (male) "#DDF5E6" else "#FFE1EF")
    private val mark = FrameLayout(ctx)
    private val tick = ImageView(ctx).apply { setImageDrawable(WK.ico(WK.CHECK, Color.WHITE, 14f)) }
    init {
        val sign = FrameLayout(ctx).apply {
            background = Tf.circle(Color.WHITE)
            addView(ImageView(ctx).apply { setImageDrawable(LK.lu(if (male) MARS else VENUS, tone, 25f, 2.6f)) }, LayoutParams(Ui.dpi(25f), Ui.dpi(25f), Gravity.CENTER))
        }
        addView(sign, LK.flp(Ui.dpi(46f), Ui.dpi(46f), Gravity.TOP or Gravity.START, l = 18f, t = 18f))
        mark.addView(tick, LayoutParams(Ui.dpi(14f), Ui.dpi(14f), Gravity.CENTER))
        addView(mark, LK.flp(Ui.dpi(28f), Ui.dpi(28f), Gravity.TOP or Gravity.END, r = 18f, t = 27f))
        addView(One.asTitle(LK.t(ctx, if (male) "Male" else "Female", 25f, One.INK, true)), LK.flp(-2, -2, Gravity.BOTTOM or Gravity.START, l = 18f, b = 17f))
        elevation = Ui.dp(5f)
        contentDescription = if (male) "Male" else "Female"
        setOn(false, false)
    }
    fun setOn(v: Boolean, move: Boolean) {
        background = Tf.box(pale, 28f, 3f, if (v) tone else Color.WHITE)
        mark.background = if (v) Tf.circle(tone) else Tf.circle(Color.WHITE, 2f, Ui.c("#D9D5E6"))
        tick.visibility = if (v) VISIBLE else INVISIBLE
        isSelected = v
        if (v && move && !Lite.reducedMotion) { mark.scaleX = .5f; mark.scaleY = .5f; mark.animate().scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(android.view.animation.OvershootInterpolator(2.4f)).start() }
    }
    private companion object {
        const val MARS = """<path d="M16 3h5v5"/><path d="m21 3-6.75 6.75"/><circle cx="10" cy="14" r="6"/>"""
        const val VENUS = """<path d="M12 15v7"/><path d="M9 19h6"/><circle cx="12" cy="9" r="6"/>"""
    }
}
