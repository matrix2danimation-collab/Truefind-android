package app.truefind.android

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * MY AVATAR (owner, 29 Dec 2026, his pick C "बैंगनी स्टेज" of four): on top the purple stage of Home's Live cards with the avatar
 * standing big on it, under it a white sheet: round signs (the app's friends · hair · beard or jewellery · glasses · clothes ·
 * colours), big faces to slide through, the colours last. A tap changes the avatar on the stage at once; Save keeps it.
 *
 * [now]: the avatar in use (a friend's name, or an own one's letters, [AvatarMake]); [girl]: which hair and faces are offered.
 * [save] gets the choice and answers with null (kept) or the words to show.
 */
@SuppressLint("ViewConstructor")
class AvatarPage(ctx: Context, now: String?, private val girl: Boolean, private val close: () -> Unit, private val save: (String, (String?) -> Unit) -> Unit) : FrameLayout(ctx) {
    private var look = AvatarMake.look(now)?.copy(girl = girl) ?: AvatarMake.first(girl)
    /** one of the app's friends is picked instead of an own one */
    private var friend: String? = if (AvatarMake.ok(now)) null else TrueFindArt.canonical(now)
    // (nobody yet: the one shown at the start is a choice too, Save keeps it)
    private val was = if (now.isNullOrEmpty()) null else pick()
    private fun pick() = friend ?: look.code

    private class Tab(val key: String, val title: String, val icon: String)
    private val tabs = listOf(Tab("friends", "Ready faces", SMILE), Tab("hair", "Hair", SCISSORS),
        if (girl) Tab("beard", "Jewellery", GEM) else Tab("beard", "Beard", FACE), Tab("glasses", "Glasses", GLASSES), Tab("top", "Clothes", SHIRT), Tab("colour", "Colours", PALETTE))
    private var tab = if (friend != null) "friends" else "hair"

    private val stage = StageView(ctx)
    private val signs = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
    private val title = One.title(ctx, "", 22f)
    private val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(Ui.dpi(20f), 0, Ui.dpi(12f), 0) }
    private val scroller = HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; overScrollMode = OVER_SCROLL_NEVER; addView(row) }
    private val dots = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dpi(20f), 0, Ui.dpi(20f), 0) }
    private val note = Tf.t(ctx, "", 14f, One.RED, false).apply { gravity = Gravity.CENTER; visibility = View.GONE }
    private val saveBtn = Tf.t(ctx, "Save", 14.5f, One.DEEP).apply { gravity = Gravity.CENTER; background = Tf.box(Color.WHITE, 999f) }
    private var busy = false

    init {
        isClickable = true
        setBackgroundColor(Color.WHITE)
        addView(stage, LayoutParams(-1, -1))
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val top = Tf.row(ctx).apply { setPadding(Ui.dpi(16f), Ui.dpi(10f), Ui.dpi(16f), 0) }
        top.addView(FrameLayout(ctx).apply {
            background = Tf.circle(Color.argb(41, 255, 255, 255)); contentDescription = "Close"
            addView(ImageView(ctx).apply { setImageDrawable(Tf.lu(Lu.X, Color.WHITE, 20f, 2.4f)) }, LayoutParams(-2, -2, Gravity.CENTER))
            setOnClickListener { close() }; Ui.pressable(this, .94f)
        }, Tf.ll(Ui.dpi(One.ROUND), Ui.dpi(One.ROUND)))
        top.addView(One.title(ctx, "My avatar", 21f, Color.WHITE).apply { gravity = Gravity.CENTER }, Tf.ll(0, Tf.W, 1f, l = 8f, r = 8f))
        saveBtn.setOnClickListener { keep() }; Ui.pressable(saveBtn, .96f)
        top.addView(saveBtn, Tf.ll(Ui.dpi(76f), Ui.dpi(40f)))
        col.addView(top, Tf.ll(Tf.M, Ui.dpi(56f)))
        col.addView(View(ctx), Tf.ll(Tf.M, 0, 1f))
        val sheet = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; background = Tf.topRound(Color.WHITE, 30f); isClickable = true; setPadding(0, Ui.dpi(18f), 0, Ui.dpi(22f)) }
        for (t in tabs) signs.addView(ImageView(ctx).apply {
            scaleType = ImageView.ScaleType.CENTER; contentDescription = t.title
            setOnClickListener { if (tab != t.key) { tab = t.key; paint(true) } }; Ui.pressable(this, .92f)
        }, Tf.ll(Ui.dpi(46f), Ui.dpi(46f), l = 5f, r = 5f))
        sheet.addView(signs, Tf.ll(Tf.M, Tf.W))
        sheet.addView(title, Tf.ll(Tf.M, Tf.W, t = 16f, l = 20f, r = 20f))
        sheet.addView(scroller, Tf.ll(Tf.M, Ui.dpi(TILE_H + 28f), t = 12f))
        sheet.addView(dots, Tf.ll(Tf.M, Ui.dpi(114f), t = 12f))
        sheet.addView(note, Tf.ll(Tf.M, Tf.W, l = 20f, r = 20f))
        sheet.addOnLayoutChangeListener { _, _, t, _, _, _, _, _, _ -> stage.floor(t) }
        col.addView(sheet, Tf.ll(Tf.M, Tf.W))
        addView(col, LayoutParams(-1, -1))
        paint(true); stage.show(pick(), false)
    }

    /** test pictures: a tab, and a choice in it ("beard:1") */
    fun previewPick(what: String) {
        tab = what.substringBefore(':'); paint(true)
        what.substringAfter(':', "").toIntOrNull()?.let { i -> row.getChildAt(i)?.performClick() }
    }

    private fun change(l: AvatarMake.Look) { if (busy) return; friend = null; look = l; say(null); paint(false); stage.show(pick(), true) }
    private fun say(t: String?) { note.visibility = if (t == null) View.GONE else View.VISIBLE; note.text = t.orEmpty() }

    private fun keep() {
        if (busy) return
        val p = pick()
        if (p == was) { close(); return }
        busy = true; saveBtn.text = "Saving…"; saveBtn.alpha = .75f; say(null)
        save(p) { err ->
            busy = false; saveBtn.text = "Save"; saveBtn.alpha = 1f
            if (err == null) close() else say(err)
        }
    }

    // ── the sheet ──
    /** a choice: its picture's letters (or a friend's name), its name, whether it is on now, what a tap does */
    private class Opt(val pic: String, val name: String, val on: Boolean, val tap: () -> Unit)
    private fun options(): List<Opt> {
        val own = friend == null
        return when (tab) {
            "friends" -> (if (girl) TrueFindArt.women else TrueFindArt.men).map { n -> Opt(n, n, friend == n) { if (!busy) { friend = n; say(null); paint(false); stage.show(n, true) } } }
            "hair" -> AvatarMake.hairsFor(girl).map { i -> look.copy(hair = i).let { l -> Opt(l.code, AvatarMake.HAIRS[i].second, own && look.hair == i) { change(look.copy(hair = i)) } } }
            "beard" -> AvatarMake.beardsFor(girl).map { i -> look.copy(beard = i).let { l -> Opt(l.code, AvatarMake.BEARDS[i].second, own && look.beard == i) { change(look.copy(beard = i)) } } }
            "glasses" -> AvatarMake.GLASSES.indices.map { i -> look.copy(glasses = i).let { l -> Opt(l.code, AvatarMake.GLASSES[i].second, own && look.glasses == i) { change(look.copy(glasses = i)) } } }
            "top" -> AvatarMake.TOPS.indices.map { i -> look.copy(top = i).let { l -> Opt(l.code, AvatarMake.TOPS[i].second, own && look.top == i) { change(look.copy(top = i)) } } }
            else -> AvatarMake.skinDots.indices.map { i -> look.copy(skin = i).let { l -> Opt(l.code, SKIN_NAMES[i], own && look.skin == i) { change(look.copy(skin = i)) } } }
        }
    }

    /** [fresh]: another tab (its tiles are made anew); else only what changed in the ones that stand there */
    private fun paint(fresh: Boolean) {
        val ctx = context
        tabs.forEachIndexed { i, t ->
            val on = t.key == tab
            (signs.getChildAt(i) as ImageView).apply { background = Tf.circle(if (on) One.PRI else One.TINT); setImageDrawable(Tf.lu(t.icon, if (on) Color.WHITE else One.DEEP, 21f, 2.1f)); isSelected = on }
        }
        title.text = if (tab == "colour") "Face colour" else tabs.first { it.key == tab }.title
        val opts = options()
        if (fresh) { row.removeAllViews(); repeat(opts.size) { row.addView(Tile(ctx), LinearLayout.LayoutParams(Ui.dpi(TILE_W), -1).apply { rightMargin = Ui.dpi(12f) }) }; scroller.scrollTo(0, 0) }
        opts.forEachIndexed { i, o -> (row.getChildAt(i) as Tile).set(o) }
        if (fresh) { val at = opts.indexOfFirst { it.on }; if (at > 1) scroller.post { scroller.scrollTo(Ui.dpi((at - 1) * (TILE_W + 12f)), 0) } }
        dots.removeAllViews()
        when (tab) {
            "hair" -> dotRow(null, AvatarMake.hairDots, look.hairTone) { change(look.copy(hairTone = it)) }
            "beard" -> if (!girl) dotRow(null, AvatarMake.hairDots, look.hairTone) { change(look.copy(hairTone = it)) }
            "top" -> dotRow(null, AvatarMake.topDots, look.topTone) { change(look.copy(topTone = it)) }
            "colour" -> dotRow("Background", AvatarMake.backDots, look.back) { change(look.copy(back = it)) }
        }
    }
    private fun dotRow(name: String?, colors: List<Int>, on: Int, tap: (Int) -> Unit) {
        if (name != null) dots.addView(One.title(context, name, 22f), Tf.ll(Tf.M, Tf.W, b = 8f))
        val r = Tf.row(context)
        colors.forEachIndexed { i, c -> r.addView(Dot(context, c, i == on && friend == null).apply { contentDescription = "Colour ${i + 1}"; setOnClickListener { tap(i) }; Ui.pressable(this, .9f) }, Tf.ll(0, Ui.dpi(50f), 1f)) }
        dots.addView(r, Tf.ll(Tf.M, Tf.W))
    }
    private class Dot(ctx: Context, private val col: Int, private val on: Boolean) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        init { isSelected = on }
        override fun onDraw(c: Canvas) {
            val x = width / 2f; val y = height / 2f
            p.style = Paint.Style.FILL; p.color = col; c.drawCircle(x, y, Ui.dp(18f), p)
            p.style = Paint.Style.STROKE; p.strokeWidth = Ui.dp(if (on) 2.6f else 1f); p.color = if (on) One.PRI else Color.argb(24, 0, 0, 0)
            c.drawCircle(x, y, Ui.dp(if (on) 22.3f else 17.5f), p)
        }
    }

    private inner class Tile(ctx: Context) : FrameLayout(ctx) {
        private val box = FrameLayout(ctx).apply { clipToOutline = true }
        private val pic = ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_END; importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        private val name: TextView = Tf.t(ctx, "", 14f, One.SUB, false).apply { gravity = Gravity.CENTER; maxLines = 1 }
        private val tick = FrameLayout(ctx).apply { background = Tf.circle(One.PRI); addView(ImageView(ctx).apply { setImageDrawable(Tf.lu(Lu.Check, Color.WHITE, 14f, 3.4f)) }, LayoutParams(-2, -2, Gravity.CENTER)) }
        private var shown = ""
        init {
            box.addView(pic, LayoutParams(Ui.dpi(112f), Ui.dpi(TILE_H - 8f), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
            box.addView(tick, LayoutParams(Ui.dpi(22f), Ui.dpi(22f), Gravity.TOP or Gravity.END).apply { topMargin = Ui.dpi(8f); rightMargin = Ui.dpi(8f) })
            addView(box, LayoutParams(-1, Ui.dpi(TILE_H)))
            addView(name, LayoutParams(-1, -2, Gravity.BOTTOM))
            Ui.pressable(this, .97f)
        }
        fun set(o: Opt) {
            box.background = if (o.on) Tf.box(One.TINT, 26f, 2.5f, One.PRI) else Tf.box(One.SOFT, 26f)
            tick.visibility = if (o.on) View.VISIBLE else View.GONE
            name.text = o.name; name.setTextColor(if (o.on) One.DEEP else One.SUB); name.typeface = if (o.on) Ui.bold else Ui.regular
            contentDescription = o.name; isSelected = o.on
            setOnClickListener { o.tap() }
            if (shown == o.pic) return
            shown = o.pic
            val p = o.pic; val app = context.applicationContext
            Api.async({ picture(app, p, Ui.dpi(112f)) }) { b -> if (shown == p && b != null) pic.setImageBitmap(b) }
        }
    }

    /** the stage: the Live cards' purple, a light behind the avatar, a few stars, the soft shadow it stands in */
    private class StageView(ctx: Context) : View(ctx), UnderClock {
        override fun clockStrip(): android.graphics.drawable.Drawable = android.graphics.drawable.ColorDrawable(Ui.c("#3A1BB8"))
        private var foot = 0
        private var cur: Bitmap? = null
        private var key = ""
        private var pop = 1f
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pic = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val dst = RectF()
        private var anim: android.animation.ValueAnimator? = null
        private var fill: Shader? = null
        private var glow: Shader? = null
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        fun floor(y: Int) { if (y > 0 && y != foot) { foot = y; fill = null; invalidate() } }
        fun show(name: String, move: Boolean) {
            if (name == key) return
            key = name
            val app = context.applicationContext
            Api.async({ picture(app, name, 720) }) { b ->
                if (key != name || b == null) return@async
                cur = b; anim?.cancel(); pop = 1f; invalidate()
                if (move && !Lite.reducedMotion) anim = android.animation.ValueAnimator.ofFloat(.93f, 1f).apply {
                    duration = 260; interpolator = android.view.animation.OvershootInterpolator(2.2f)
                    addUpdateListener { pop = it.animatedValue as Float; invalidate() }
                    start()
                }
            }
        }
        override fun onDetachedFromWindow() { anim?.cancel(); super.onDetachedFromWindow() }
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val f = if (foot > 0) foot.toFloat() else height * .5f
            val end = f + Ui.dp(40f)
            if (fill == null) {
                fill = LinearGradient(0f, 0f, 0f, end, Ui.c("#3A1BB8"), Ui.c("#7B56FF"), Shader.TileMode.CLAMP)
                glow = RadialGradient(w / 2f, f * .55f, w * .56f, Color.argb(89, 255, 255, 255), Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP)
            }
            p.color = Color.BLACK   // (full strength: the shadow below leaves its half-clear colour in it, the stage came out pale)
            p.shader = fill; c.drawRect(0f, 0f, w, end, p)
            p.shader = glow; c.drawRect(0f, 0f, w, end, p); p.shader = null
            p.color = Color.WHITE
            var i = 0
            while (i < STARS.size) { p.alpha = (255 * STARS[i + 3]).toInt(); c.drawCircle(STARS[i] * w, STARS[i + 1] * f, Ui.dp(STARS[i + 2]), p); i += 4 }
            p.color = Color.argb(128, 42, 17, 144); c.drawOval(w / 2f - Ui.dp(140f), f - Ui.dp(36f), w / 2f + Ui.dp(140f), f + Ui.dp(8f), p)
            val b = cur ?: return
            val room = f - Ui.dp(62f)
            val h = minOf(room, Ui.dp(330f)) ; val bw = h * b.width / b.height
            val y = f + Ui.dp(6f)
            c.save(); c.scale(pop, pop, w / 2f, y)
            dst.set((w - bw) / 2f, y - h, (w + bw) / 2f, y); c.drawBitmap(b, null, dst, pic)
            c.restore()
        }
        private companion object { val STARS = floatArrayOf(.1f, .36f, 2f, .7f, .87f, .29f, 2.4f, .8f, .18f, .72f, 1.6f, .5f, .82f, .79f, 2f, .6f, .77f, .5f, 1.5f, .5f, .28f, .26f, 1.6f, .6f) }
    }

    companion object {
        private const val TILE_W = 118f
        private const val TILE_H = 132f
        /** the avatar alone, about [w] px wide (any thread): an own one, or one of the friends */
        private fun picture(ctx: Context, name: String, w: Int): Bitmap? = if (AvatarMake.ok(name)) AvatarMake.bust(name, w) else Friend.alone(ctx, name)
        private val SKIN_NAMES = listOf("Light", "Wheat", "Tan", "Deep")
        private const val SMILE = "<path d=\"M15 10V9\"/><path d=\"M16.472 15a6 6 0 0 1-8.943 0\"/><path d=\"M9 10V9\"/><circle cx=\"12\" cy=\"12\" r=\"10\"/>"
        private const val SCISSORS = "<circle cx=\"6\" cy=\"6\" r=\"3\"/><path d=\"M8.12 8.12 12 12\"/><path d=\"M20 4 8.12 15.88\"/><circle cx=\"6\" cy=\"18\" r=\"3\"/><path d=\"M14.8 14.8 20 20\"/>"
        private const val FACE = "<circle cx=\"12\" cy=\"8\" r=\"5\"/><path d=\"M20 21a8 8 0 0 0-16 0\"/>"
        private const val GEM = "<path d=\"M10.5 3 8 9l4 13 4-13-2.5-6\"/><path d=\"M17 3a2 2 0 0 1 1.6.8l3 4a2 2 0 0 1 .013 2.382l-7.99 10.986a2 2 0 0 1-3.247 0l-7.99-10.986A2 2 0 0 1 2.4 7.8l2.998-3.997A2 2 0 0 1 7 3z\"/><path d=\"M2 9h20\"/>"
        private const val GLASSES = "<circle cx=\"6\" cy=\"15\" r=\"4\"/><circle cx=\"18\" cy=\"15\" r=\"4\"/><path d=\"M14 15a2 2 0 0 0-2-2 2 2 0 0 0-2 2\"/><path d=\"M2.5 13 5 7c.7-1.3 1.4-2 3-2\"/><path d=\"M21.5 13 19 7c-.7-1.3-1.5-2-3-2\"/>"
        private const val SHIRT = "<path d=\"M20.38 3.46 16 2a4 4 0 0 1-8 0L3.62 3.46a2 2 0 0 0-1.34 2.23l.58 3.47a1 1 0 0 0 .99.84H6v10c0 1.1.9 2 2 2h8a2 2 0 0 0 2-2V10h2.15a1 1 0 0 0 .99-.84l.58-3.47a2 2 0 0 0-1.34-2.23\"/>"
        private const val PALETTE = "<path d=\"M12 22a1 1 0 0 1 0-20 10 9 0 0 1 10 9 5 5 0 0 1-5 5h-2.25a1.75 1.75 0 0 0-1.4 2.8l.3.4a1.75 1.75 0 0 1-1.4 2.8z\"/><circle cx=\"13.5\" cy=\"6.5\" r=\".5\"/><circle cx=\"17.5\" cy=\"10.5\" r=\".5\"/><circle cx=\"6.5\" cy=\"12.5\" r=\".5\"/><circle cx=\"8.5\" cy=\"7.5\" r=\".5\"/>"
    }
}
