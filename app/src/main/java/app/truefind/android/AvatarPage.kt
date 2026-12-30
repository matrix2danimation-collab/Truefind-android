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
 * MY AVATAR (owner, 30 Dec 2026: "हर एक अवतार को कस्टमाइज होना चाहिए … हेयर, बाल, मूछ, दाढ़ी, सभी कुछ"): the app's own 3D friends, and every one
 * of them can be changed part by part with the pieces of the others ([AvatarMake]); the face stays the friend's own picture, no face
 * is ever drawn by code. On top the purple stage with the avatar big on its own colour, under it a white sheet: the parts as tabs
 * (Avatar · Hair · Moustache · Beard · Glasses · Clothes · Headphones · Background; girls: Avatar · Hair · Earrings · Bindi · Glasses ·
 * Clothes · Background), six pictures of MY avatar with that part changed, and the colours. A tap changes the one on the stage at
 * once; another friend starts from that friend's own look; Save keeps it. An untouched friend is kept as the friend.
 *
 * [now]: the avatar in use (a friend's name, or an own one's letters); [girl]: which friends are offered.
 * [save] gets the choice and answers with null (kept) or the words to show.
 */
@SuppressLint("ViewConstructor")
class AvatarPage(ctx: Context, now: String?, private val girl: Boolean, private val close: () -> Unit, private val save: (String, (String?) -> Unit) -> Unit) : FrameLayout(ctx) {
    /** one tab: its words, what each picture is called, how a choice is put into the look and read from it */
    private class Kind(val word: String, val names: List<String>, val now: (AvatarMake.Look) -> Int, val with: (AvatarMake.Look, Int) -> AvatarMake.Look, val zoom: RectF = HEAD, val dots: Int = 0)

    private val friends = if (girl) TrueFindArt.women else TrueFindArt.men
    private val kinds: List<Kind> = buildList {
        add(Kind("Avatar", friends, { it.face }, { _, i -> AvatarMake.of(friends[i])!! }))
        add(Kind("Hair", if (girl) AvatarMake.HAIRS_G else AvatarMake.HAIRS_B, { it.hair }, { l, i -> l.copy(hair = i) }, if (girl) LONG else HEAD, 1))
        if (girl) {
            add(Kind("Earrings", AvatarMake.EARS, { it.wear }, { l, i -> l.copy(wear = i) }, FACE))
            add(Kind("Bindi", AvatarMake.BINDIS, { it.bindi }, { l, i -> l.copy(bindi = i) }, FACE))
        } else {
            add(Kind("Moustache", AvatarMake.MOUS, { it.mous }, { l, i -> l.copy(mous = i) }, FACE, 1))
            add(Kind("Beard", AvatarMake.BEARDS, { it.beard }, { l, i -> l.copy(beard = i) }, FACE, 1))
        }
        add(Kind("Glasses", AvatarMake.GLASSES, { it.glass }, { l, i -> l.copy(glass = i) }, FACE))
        add(Kind("Clothes", if (girl) AvatarMake.TOPS_G else AvatarMake.TOPS_B, { it.top }, { l, i -> if (i == l.top) l else l.copy(top = i, topTone = 0) }, BODY, 2))
        if (!girl) add(Kind("Headphones", AvatarMake.PHONES, { it.wear }, { l, i -> l.copy(wear = i) }, BODY))
        add(Kind("Background", emptyList(), { it.back }, { l, i -> l.copy(back = i) }))
    }

    private var look = lookOf(now)
    // (nobody yet: the one shown at the start is a choice too, Save keeps it)
    private val was = TrueFindArt.canonical(now)
    private var tab = 0
    private var turn = 0

    private val stage = StageView(ctx)
    private val tabs = kinds.map { k -> Tf.t(ctx, k.word, 14f, One.SUB).apply { gravity = Gravity.CENTER; setPadding(Ui.dpi(15f), 0, Ui.dpi(15f), 0); contentDescription = k.word } }
    private val tabRow = HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; clipToPadding = false; setPadding(Ui.dpi(16f), 0, Ui.dpi(16f), 0) }
    private val tiles = List(6) { Tile(ctx, it) }
    private val grid = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dpi(12f), 0, Ui.dpi(12f), 0) }
    private val dots = Tf.row(ctx).apply { setPadding(Ui.dpi(12f), 0, Ui.dpi(12f), 0) }
    private val backs = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL; setPadding(Ui.dpi(12f), 0, Ui.dpi(12f), 0) }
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
        val sheet = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; background = Tf.topRound(Color.WHITE, 30f); isClickable = true; setPadding(0, Ui.dpi(16f), 0, Ui.dpi(14f)) }
        sheet.addView(One.title(ctx, "Customise your avatar", 20f), Tf.ll(Tf.M, Tf.W, l = 20f, r = 20f))
        val row = Tf.row(ctx)
        for ((i, t) in tabs.withIndex()) { t.setOnClickListener { open(i) }; Ui.pressable(t, .96f); row.addView(t, Tf.ll(Tf.W, Ui.dpi(38f), l = if (i == 0) 0f else 8f)) }
        tabRow.addView(row)
        sheet.addView(tabRow, Tf.ll(Tf.M, Tf.W, t = 12f))
        // (the pictures and the colours have one fixed height: the sheet never jumps from tab to tab)
        val small = resources.displayMetrics.let { it.heightPixels / it.density } < 700f
        val th = if (small) 88f else 104f
        for (three in tiles.chunked(3)) grid.addView(Tf.row(ctx).apply { for (t in three) addView(t, Tf.ll(0, Ui.dpi(th), 1f, l = 4f, r = 4f)) }, Tf.ll(Tf.M, Tf.W, t = 8f))
        for (six in AvatarMake.BACKS.indices.chunked(6)) backs.addView(Tf.row(ctx).apply { for (i in six) addView(dot(AvatarMake.BACKS[i], 46f) { change(look.copy(back = i)) }, Tf.ll(0, Ui.dpi(56f), 1f)) }, Tf.ll(Tf.M, Tf.W, t = 6f, b = 6f))
        val body = FrameLayout(ctx)
        body.addView(grid, LayoutParams(-1, -2)); body.addView(backs, LayoutParams(-1, -1))
        sheet.addView(body, Tf.ll(Tf.M, Ui.dpi((th + 8f) * 2), t = 4f))
        sheet.addView(dots, Tf.ll(Tf.M, Ui.dpi(48f), t = 6f))
        sheet.addView(note, Tf.ll(Tf.M, Tf.W, t = 4f, l = 20f, r = 20f))
        sheet.addOnLayoutChangeListener { _, _, t, _, _, _, _, _, _ -> stage.floor(t) }
        col.addView(sheet, Tf.ll(Tf.M, Tf.W))
        addView(col, LayoutParams(-1, -1))
        open(0); stage.show(look, false)
    }

    private fun lookOf(n: String?): AvatarMake.Look {
        val c = TrueFindArt.canonical(n)
        return (AvatarMake.look(c) ?: c?.let { AvatarMake.of(it) })?.takeIf { it.girl == girl } ?: AvatarMake.of(friends[0])!!
    }

    /** test pictures: a tap on the picture at [i] of the tab called [word], then on its colour [tone] */
    fun previewPick(i: Int, word: String = "Avatar", tone: Int = -1) {
        val k = kinds.indexOfFirst { it.word == word }; if (k < 0) return
        open(k)
        if (word == "Background") { change(look.copy(back = i)); return }
        tiles.getOrNull(i)?.performClick(); if (tone >= 0) dots.getChildAt(tone)?.performClick()
    }
    fun previewSave() = keep()

    private fun open(i: Int) {
        tab = i
        val k = kinds[i]
        for ((n, t) in tabs.withIndex()) { val on = n == i; t.background = Tf.box(if (on) One.PRI else One.TINT, 999f); t.setTextColor(if (on) Color.WHITE else One.DEEP); t.isSelected = on }
        tabs[i].let { t -> tabRow.post { tabRow.smoothScrollTo(maxOf(0, t.left - (tabRow.width - t.width) / 2 + Ui.dpi(16f)), 0) } }
        val back = k.names.isEmpty()
        grid.visibility = if (back) View.GONE else View.VISIBLE; backs.visibility = if (back) View.VISIBLE else View.GONE
        for (t in tiles) t.clear()
        paint()
    }

    private fun change(l: AvatarMake.Look) {
        if (busy || l == look) return
        val other = l.face != look.face
        look = l; say(null); stage.show(l, other); paint()
    }

    /** the pictures of this tab, with MY avatar as it is now; what is not needed any more is not made */
    private fun paint() {
        val k = kinds[tab]; val l = look; val mine = ++turn
        val on = k.now(l)
        if (k.names.isEmpty()) mark(backs.getChildAt(on / 6) as LinearLayout, on % 6).also { mark(backs.getChildAt(1 - on / 6) as LinearLayout, -1) }
        for ((i, t) in tiles.withIndex()) {
            if (i >= k.names.size) { t.visibility = View.INVISIBLE; continue }
            t.visibility = View.VISIBLE; t.name(k.names[i]); t.on(i == on)
            val want = k.with(l, i)
            // (the colour of a tab's part shows on all of its pictures)
            val seen = if (k.dots == 2) want.copy(topTone = l.topTone) else want
            Api.async({ if (turn != mine) null else try { cut(AvatarMake.whole(seen, true), k.zoom) } catch (e: Throwable) { null } }) { b -> if (turn == mine && b != null) t.pic(b) }
        }
        dots.removeAllViews()
        val colours = when (k.dots) { 1 -> AvatarMake.hairDots(); 2 -> AvatarMake.topDots(l); else -> IntArray(0) }
        for ((i, c) in colours.withIndex()) dots.addView(dot(c, 32f) { change(if (k.dots == 1) look.copy(hairTone = i) else look.copy(topTone = i)) }, Tf.ll(0, Tf.M, 1f))
        if (colours.isNotEmpty()) mark(dots, if (k.dots == 1) l.hairTone else l.topTone)
    }
    private fun cut(b: Bitmap, z: RectF): Bitmap {
        val w = b.width; val h = b.height
        val x = (z.left * w).toInt(); val y = (z.top * h).toInt()
        return Bitmap.createBitmap(b, x, y, minOf(w - x, (z.width() * w).toInt()), minOf(h - y, (z.height() * h).toInt())).also { if (it !== b) b.recycle() }
    }

    private fun dot(color: Int, size: Float, tap: () -> Unit) = FrameLayout(context).apply {
        addView(View(context).apply { background = Tf.circle(color) }, LayoutParams(Ui.dpi(size), Ui.dpi(size), Gravity.CENTER))
        contentDescription = "Colour"
        setOnClickListener { tap() }; Ui.pressable(this, .94f)
    }
    private fun mark(row: LinearLayout, on: Int) {
        for (i in 0 until row.childCount) {
            val f = row.getChildAt(i) as FrameLayout
            val size = f.getChildAt(0).layoutParams.width
            while (f.childCount > 1) f.removeViewAt(1)
            f.isSelected = i == on
            if (i == on) f.addView(View(context).apply { background = Tf.box(Color.TRANSPARENT, 999f, 2.5f, One.PRI) }, LayoutParams(size + Ui.dpi(8f), size + Ui.dpi(8f), Gravity.CENTER))
        }
    }
    private fun say(t: String?) { note.visibility = if (t == null) View.GONE else View.VISIBLE; note.text = t.orEmpty() }

    private fun keep() {
        if (busy) return
        val p = look.name
        if (p == was) { close(); return }
        busy = true; saveBtn.text = "Saving…"; saveBtn.alpha = .75f; say(null)
        save(p) { err ->
            busy = false; saveBtn.text = "Save"; saveBtn.alpha = 1f
            if (err == null) close() else say(err)
        }
    }
    override fun onDetachedFromWindow() { turn++; AvatarMake.rest(); super.onDetachedFromWindow() }

    /** one choice: my avatar with this part, its name under it; the picked one in a purple edge with a tick */
    private inner class Tile(ctx: Context, private val i: Int) : FrameLayout(ctx) {
        private val word: TextView = Tf.t(ctx, "", 13f, One.SUB, false).apply { gravity = Gravity.CENTER; maxLines = 1 }
        private val face = ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        private val tick = FrameLayout(ctx).apply { background = Tf.circle(One.PRI); addView(ImageView(ctx).apply { setImageDrawable(Tf.lu(Lu.Check, Color.WHITE, 13f, 3.4f)) }, LayoutParams(-2, -2, Gravity.CENTER)) }
        init {
            addView(face, LayoutParams(-1, -1).apply { topMargin = Ui.dpi(6f); bottomMargin = Ui.dpi(25f) })
            addView(word, LayoutParams(-1, -2, Gravity.BOTTOM).apply { bottomMargin = Ui.dpi(5f) })
            addView(tick, LayoutParams(Ui.dpi(20f), Ui.dpi(20f), Gravity.TOP or Gravity.END).apply { topMargin = Ui.dpi(7f); rightMargin = Ui.dpi(7f) })
            setOnClickListener { change(kinds[tab].with(look, i)) }; Ui.pressable(this, .97f)
        }
        fun name(n: String) { word.text = n; contentDescription = n }
        fun clear() = face.setImageDrawable(null)
        fun pic(b: Bitmap) = face.setImageBitmap(b)
        fun on(yes: Boolean) {
            background = if (yes) Tf.box(One.TINT, 22f, 2.5f, One.PRI) else Tf.box(One.SOFT, 22f)
            tick.visibility = if (yes) View.VISIBLE else View.GONE
            word.setTextColor(if (yes) One.DEEP else One.SUB); word.typeface = if (yes) Ui.bold else Ui.regular
            isSelected = yes
        }
    }

    /** the stage: the Live cards' purple, a light, a few stars, the avatar on its own colour's soft shape, standing in the sheet */
    private class StageView(ctx: Context) : View(ctx), UnderClock {
        override fun clockStrip(): android.graphics.drawable.Drawable = android.graphics.drawable.ColorDrawable(Ui.c("#3A1BB8"))
        private var foot = 0
        private var cur: Bitmap? = null
        private var tone = 0
        private var key: AvatarMake.Look? = null
        private var pop = 1f
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pic = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val dst = RectF()
        private var anim: android.animation.ValueAnimator? = null
        private var fill: Shader? = null
        private var glow: Shader? = null
        private var shape: android.graphics.Path? = null
        private var shapeAt = 0f
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        fun floor(y: Int) { if (y > 0 && y != foot) { foot = y; fill = null; invalidate() } }
        fun show(l: AvatarMake.Look, move: Boolean) {
            key = l; tone = AvatarMake.BACKS[l.back]; invalidate()
            val app = context.applicationContext
            Api.async({ if (key !== l) null else try { frame(app, l) } catch (e: Throwable) { null } }) { b ->
                if (key !== l || b == null) return@async
                cur = b; anim?.cancel(); pop = 1f; invalidate()
                if (move && !Lite.reducedMotion) anim = android.animation.ValueAnimator.ofFloat(.93f, 1f).apply {
                    duration = 260; interpolator = android.view.animation.OvershootInterpolator(2.2f)
                    addUpdateListener { pop = it.animatedValue as Float; invalidate() }
                    start()
                }
            }
        }
        /** an untouched friend: the own picture, laid into the same frame so that nothing jumps when a part changes */
        private fun frame(app: Context, l: AvatarMake.Look): Bitmap? {
            val n = l.name
            if (AvatarMake.ok(n)) return AvatarMake.whole(l)
            val b = Friend.alone(app, n) ?: return null
            val i = l.face * 2 + if (l.girl) 12 else 0
            val h = 864; val w = 784; val u = w / 980f
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val tall = 940f * AT[i] * u; val wide = tall * b.width / b.height
            val x = (490f - AT[i] * AT[i + 1]) * u; val y = AvatarMake.FOOT * h - tall
            Canvas(out).drawBitmap(b, null, RectF(x, y, x + wide, y + tall), pic)
            return out
        }
        override fun onDetachedFromWindow() { anim?.cancel(); super.onDetachedFromWindow() }
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val f = if (foot > 0) foot.toFloat() else height * .5f
            val end = f + Ui.dp(40f)
            if (fill == null) {
                fill = LinearGradient(0f, 0f, 0f, end, Ui.c("#3A1BB8"), Ui.c("#7B56FF"), Shader.TileMode.CLAMP)
                glow = RadialGradient(w / 2f, f * .55f, w * .56f, Color.argb(89, 255, 255, 255), Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP)
            }
            p.color = Color.BLACK   // (full strength: what is drawn below leaves its half-clear colour in it, the stage came out pale)
            p.shader = fill; c.drawRect(0f, 0f, w, end, p)
            p.shader = glow; c.drawRect(0f, 0f, w, end, p); p.shader = null
            p.color = Color.WHITE
            var i = 0
            while (i < STARS.size) { p.alpha = (255 * STARS[i + 3]).toInt(); c.drawCircle(STARS[i] * w, STARS[i + 1] * f, Ui.dp(STARS[i + 2]), p); i += 4 }
            // (the frame's height with the feet on the sheet's edge)
            val h = minOf(f - Ui.dp(58f), Ui.dp(350f)) / AvatarMake.FOOT
            if (h <= 0) return
            val s = h * .86f
            if (shape == null || shapeAt != s) { shape = SoftShape.path(2, s); shapeAt = s }
            c.save(); c.translate((w - s) / 2f, f - s * .93f); p.color = tone; c.drawPath(shape!!, p); c.restore()
            val b = cur ?: return
            val bw = h * b.width / b.height; val y = f + Ui.dp(2f) - h * AvatarMake.FOOT
            c.save(); c.scale(pop, pop, w / 2f, f)
            dst.set((w - bw) / 2f, y, (w + bw) / 2f, y + h); c.drawBitmap(b, null, dst, pic)
            c.restore()
        }
        private companion object {
            val STARS = floatArrayOf(.1f, .36f, 2f, .7f, .87f, .29f, 2.4f, .8f, .18f, .72f, 1.6f, .5f, .82f, .79f, 2f, .6f, .77f, .5f, 1.5f, .5f, .28f, .26f, 1.6f, .6f)
            /** each friend's own picture against the frame: how much bigger, and where the face's middle is (in a picture 940 high) */
            val AT = floatArrayOf(1.031f, 390.0f, 1.022f, 358.5f, 0.851f, 397.5f, 0.966f, 389.0f, 1.046f, 390.5f, 1.061f, 383.0f, 0.984f, 461.5f, 1.006f, 338.5f, 0.877f, 409.0f, 0.912f, 384.0f, 1.043f, 430.0f, 0.936f, 367.0f)
        }
    }
    private companion object {
        // what a tab's pictures show of the frame
        val HEAD = RectF(.10f, .02f, .90f, .72f)
        val LONG = RectF(.02f, .0f, .98f, .955f)
        val FACE = RectF(.17f, .22f, .83f, .69f)
        val BODY = RectF(.06f, .30f, .94f, .955f)
    }
}
