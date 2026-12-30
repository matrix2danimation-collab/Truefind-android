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
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * MY AVATAR (owner, 30 Dec 2026: "ऐप में जो अवतार हैं वही सामने चाहिए"): the app's own 3D friends, never a face drawn by code. On top
 * the purple stage of Home's Live cards with the picked friend standing big on it, under it a white sheet with all of them (six
 * boys or six girls), each open on its soft shape. A tap changes the one on the stage at once; Save keeps it.
 * (It takes the place of the hair / beard / clothes maker of 29 Dec; an avatar made there is still shown wherever it is in use.)
 *
 * [now]: the avatar in use (a friend's name, or an old own one's letters, [AvatarMake]); [girl]: which friends are offered.
 * [save] gets the choice and answers with null (kept) or the words to show.
 */
@SuppressLint("ViewConstructor")
class AvatarPage(ctx: Context, now: String?, girl: Boolean, private val close: () -> Unit, private val save: (String, (String?) -> Unit) -> Unit) : FrameLayout(ctx) {
    private val names = if (girl) TrueFindArt.women else TrueFindArt.men
    private var pick = TrueFindArt.canonical(now)?.takeIf { it in names } ?: names[0]
    // (nobody yet, or an old own one: the one shown at the start is a choice too, Save keeps it)
    private val was = TrueFindArt.canonical(now)

    private val stage = StageView(ctx)
    private val tiles = names.map { Tile(ctx, it) }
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
        val sheet = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; background = Tf.topRound(Color.WHITE, 30f); isClickable = true; setPadding(0, Ui.dpi(20f), 0, Ui.dpi(22f)) }
        sheet.addView(One.title(ctx, "Choose your avatar", 22f), Tf.ll(Tf.M, Tf.W, l = 20f, r = 20f))
        val grid = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dpi(14f), 0, Ui.dpi(14f), 0) }
        for (three in tiles.chunked(3)) grid.addView(Tf.row(ctx).apply { for (t in three) addView(t, Tf.ll(0, Ui.dpi(136f), 1f, l = 6f, r = 6f)) }, Tf.ll(Tf.M, Tf.W, t = 12f))
        sheet.addView(grid, Tf.ll(Tf.M, Tf.W))
        sheet.addView(note, Tf.ll(Tf.M, Tf.W, t = 8f, l = 20f, r = 20f))
        sheet.addOnLayoutChangeListener { _, _, t, _, _, _, _, _, _ -> stage.floor(t) }
        col.addView(sheet, Tf.ll(Tf.M, Tf.W))
        addView(col, LayoutParams(-1, -1))
        paint(); stage.show(pick, false)
    }

    /** test pictures: a tap on the friend at [i] */
    fun previewPick(i: Int) { tiles.getOrNull(i)?.performClick() }

    private fun choose(n: String) { if (busy || n == pick) return; pick = n; say(null); paint(); stage.show(n, true) }
    private fun paint() { for (t in tiles) t.on(t.name == pick) }
    private fun say(t: String?) { note.visibility = if (t == null) View.GONE else View.VISIBLE; note.text = t.orEmpty() }

    private fun keep() {
        if (busy) return
        val p = pick
        if (p == was) { close(); return }
        busy = true; saveBtn.text = "Saving…"; saveBtn.alpha = .75f; say(null)
        save(p) { err ->
            busy = false; saveBtn.text = "Save"; saveBtn.alpha = 1f
            if (err == null) close() else say(err)
        }
    }

    /** one friend: open on the soft shape, the name under it; the picked one in a purple edge with a tick */
    private inner class Tile(ctx: Context, val name: String) : FrameLayout(ctx) {
        private val word: TextView = Tf.t(ctx, name, 14f, One.SUB, false).apply { gravity = Gravity.CENTER; maxLines = 1 }
        private val tick = FrameLayout(ctx).apply { background = Tf.circle(One.PRI); addView(ImageView(ctx).apply { setImageDrawable(Tf.lu(Lu.Check, Color.WHITE, 14f, 3.4f)) }, LayoutParams(-2, -2, Gravity.CENTER)) }
        init {
            clipChildren = false
            addView(OpenFace(ctx, 84f).apply { set(TrueFindArt.path(name)) }, LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = Ui.dpi(15f) })
            addView(word, LayoutParams(-1, -2, Gravity.BOTTOM).apply { bottomMargin = Ui.dpi(8f) })
            addView(tick, LayoutParams(Ui.dpi(22f), Ui.dpi(22f), Gravity.TOP or Gravity.END).apply { topMargin = Ui.dpi(8f); rightMargin = Ui.dpi(8f) })
            contentDescription = name
            setOnClickListener { choose(name) }; Ui.pressable(this, .97f)
        }
        fun on(yes: Boolean) {
            background = if (yes) Tf.box(One.TINT, 24f, 2.5f, One.PRI) else Tf.box(One.SOFT, 24f)
            tick.visibility = if (yes) View.VISIBLE else View.GONE
            word.setTextColor(if (yes) One.DEEP else One.SUB); word.typeface = if (yes) Ui.bold else Ui.regular
            isSelected = yes
        }
    }

    /** the stage: the Live cards' purple, a light behind the avatar, a few stars, the friend standing in it */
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
            Api.async({ Friend.alone(app, name) }) { b ->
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
            p.color = Color.BLACK   // (full strength: what is drawn below leaves its half-clear colour in it, the stage came out pale)
            p.shader = fill; c.drawRect(0f, 0f, w, end, p)
            p.shader = glow; c.drawRect(0f, 0f, w, end, p); p.shader = null
            p.color = Color.WHITE
            var i = 0
            while (i < STARS.size) { p.alpha = (255 * STARS[i + 3]).toInt(); c.drawCircle(STARS[i] * w, STARS[i + 1] * f, Ui.dp(STARS[i + 2]), p); i += 4 }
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
}
