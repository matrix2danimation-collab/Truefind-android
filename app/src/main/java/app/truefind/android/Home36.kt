package app.truefind.android

import androidx.core.graphics.toColorInt

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import app.truefind.android.login.Art36
import app.truefind.android.login.CssBox
import app.truefind.android.login.Sh
import app.truefind.android.login.WK
import java.util.Calendar
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Theme 36 "Ice Glass" Home (owner, 1 Dec 2026: "वो होम पेज चेंज करके ये लगाना है", and his pick "ऊपर 36, नीचे बाकी"): the
 * top of the Home exactly as the design — Good evening / Hi, Name! with the coins pill; the big purple "Tap to talk"
 * circle with people around it and the Voice / Video switch; Online now (round photos); Top this week (three glass
 * cards). Sizes are the design's px (× [Zm]); words in the design's Lato px.
 */
object Home36 {
    private val GLASS = Color.argb(168, 255, 255, 255)
    private val GLASS_EDGE = Color.argb(179, 255, 255, 255)
    private val SHADOW = Color.argb(20, 0, 0, 0)

    /** words in the design's Lato px, scaled with the Home */
    fun tx(ctx: Context, m: Zm, s: CharSequence, size: Float, color: Int, w: Int = 400, lh: Float = 1.2f, ls: Float = 0f): TextView =
        T36.t(ctx, s, size * m.z, color, w, lh, ls * m.z)

    /** Good morning / Good afternoon / Good evening, by the phone's clock */
    fun greeting(): String {
        val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return when { h < 12 -> "Good morning"; h < 17 -> "Good afternoon"; else -> "Good evening" }
    }

    /** the 36 glass card: see-through white, a white edge, a soft shadow */
    internal fun glass(m: Zm, radius: Float): CssBox = CssBox(GLASS, radius * m.z, 1f, GLASS_EDGE, listOf(Sh(0f, 10f * m.z, 30f * m.z, 0f, SHADOW)))
    internal fun shadow(m: Zm) = listOf(Sh(0f, 10f * m.z, 30f * m.z, 0f, SHADOW))

    fun icon(ctx: Context, m: Zm, name: String, color: Int, size: Float, sw: Float = 2.2f): ImageView =
        WK.icoView(ctx, Art36.icon(name, sw), color, size * m.z).apply { layoutParams = LinearLayout.LayoutParams(m.pi(size), m.pi(size)) }

    /** a section's title line: (icon) Title ····· See all */
    fun head(ctx: Context, m: Zm, title: String, iconName: String?, link: String?, onLink: () -> Unit): View {
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        if (iconName != null) row.addView(icon(ctx, m, iconName, T36.PRI, 20f), LinearLayout.LayoutParams(m.pi(20f), m.pi(20f)).apply { rightMargin = m.pi(8f) })
        row.addView(tx(ctx, m, title, 19f, T36.INK, 900, 1.14f), LinearLayout.LayoutParams(0, -2, 1f))
        if (link != null) row.addView(tx(ctx, m, link, 14f, T36.PRI, 700).apply {
            setPadding(m.pi(6f), m.pi(6f), 0, m.pi(6f))
            setOnClickListener { onLink() }
        })
        return row
    }

    /** a round photo (one of the app's own faces) with an optional [ring] around it and the green online dot */
    @SuppressLint("ViewConstructor")
    class Face(ctx: Context, private val m: Zm, private val size: Float, private val ringW: Float, ringColor: Int, private val online: Boolean) : FrameLayout(ctx) {
        private var pic: CoverPic? = null
        private var asset = ""
        private val dot = View(ctx)
        init {
            clipChildren = false
            if (ringW > 0f) background = CssBox(ringColor, (size / 2f + ringW) * m.z)
            if (online) {
                val ds = max(12f, (size * 0.22f).roundToInt().toFloat())
                dot.background = CssBox("#22C55E".toColorInt(), ds / 2f * m.z, max(2f, (ds / 5f).toInt().toFloat()) * m.z, Color.WHITE)
                addView(dot, LayoutParams(m.pi(ds), m.pi(ds), Gravity.END or Gravity.BOTTOM).apply { rightMargin = m.pi(ringW); bottomMargin = m.pi(ringW) })
            }
        }
        fun set(face: String) {
            if (face == asset) return
            asset = face
            pic?.let { removeView(it) }
            val p = CoverPic(context, face, 0f, round = true)
            pic = p
            addView(p, 0, LayoutParams(m.pi(size), m.pi(size), Gravity.CENTER))
        }
        /** the whole box: the photo and its ring */
        val box: Int get() = m.pi(size + 2 * ringW)
    }

    /**
     * The "Tap to talk" button — the final design (owner, 2 Dec 2026: "लगा दे"): one solid purple circle (176) with a soft
     * shadow; a soft light behind it that slowly breathes; the icon and the small line follow Voice / Video (phone +
     * "Voice call", camera + "Video call"); a tap presses it in, sends out one ring and gives a short buzz (350 × 228).
     */
    @SuppressLint("ViewConstructor")
    class Hero(ctx: Context, private val m: Zm, onTap: () -> Unit) : FrameLayout(ctx) {
        private val phoneIc = icon(ctx, m, "phone", Color.WHITE, 44f, 2f)
        private val videoIc = icon(ctx, m, "video", Color.WHITE, 44f, 2f).apply { alpha = 0f; scaleX = .6f; scaleY = .6f }
        private val sub = tx(ctx, m, "Voice call", 12.5f, Color.argb(217, 255, 255, 255), 700)
        private val ring = Ring(ctx, m.px(88f))
        private var video = false
        init {
            clipChildren = false
            addView(Halo(ctx, m.px(118f)), LayoutParams(m.pi(240f), m.pi(240f)).apply { leftMargin = m.pi(55f); topMargin = -m.pi(6f) })
            addView(ring, LayoutParams(m.pi(270f), m.pi(270f)).apply { leftMargin = m.pi(40f); topMargin = -m.pi(21f) })
            val btn = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                    intArrayOf("#8064FF".toColorInt(), "#5B3FE0".toColorInt(), "#4A2FD0".toColorInt())).apply { shape = android.graphics.drawable.GradientDrawable.OVAL }
                elevation = 14f * m.z * context.resources.displayMetrics.density
                outlineAmbientShadowColor(this)
                contentDescription = "Tap to talk, voice call"
                isClickable = true
            }
            val ic = FrameLayout(ctx)
            ic.addView(phoneIc, LayoutParams(m.pi(44f), m.pi(44f)))
            ic.addView(videoIc, LayoutParams(m.pi(44f), m.pi(44f)))
            btn.addView(ic, LinearLayout.LayoutParams(m.pi(44f), m.pi(44f)))
            btn.addView(tx(ctx, m, "Tap to talk", 21f, Color.WHITE, 900, 1.14f), LinearLayout.LayoutParams(-2, -2).apply { topMargin = m.pi(8f) })
            btn.addView(sub, LinearLayout.LayoutParams(-2, -2).apply { topMargin = m.pi(2f) })
            btn.setOnClickListener {
                it.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                ring.fire()
                onTap()
            }
            Ui.pressable(btn, 0.93f)
            addView(btn, LayoutParams(m.pi(176f), m.pi(176f)).apply { leftMargin = m.pi(87f); topMargin = m.pi(26f) })
        }
        private fun outlineAmbientShadowColor(v: View) {
            if (android.os.Build.VERSION.SDK_INT >= 28) { v.outlineAmbientShadowColor = "#4A2FD0".toColorInt(); v.outlineSpotShadowColor = "#4A2FD0".toColorInt() }
        }
        /** Voice / Video picked under it: the icon and the small line change with a quick cross-fade */
        fun setVideo(v: Boolean) {
            if (v == video) return
            video = v
            val (show, hide) = if (v) videoIc to phoneIc else phoneIc to videoIc
            hide.animate().alpha(0f).scaleX(.6f).scaleY(.6f).setDuration(160).start()
            show.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(200).setStartDelay(60).start()
            sub.text = if (v) "Video call" else "Voice call"
            (getChildAt(2) as? View)?.contentDescription = if (v) "Tap to talk, video call" else "Tap to talk, voice call"
        }
        /** (design has no faces around the button; kept so Home's code stays the same) */
        @Suppress("UNUSED_PARAMETER")
        fun setFaces(list: List<String>) {}
        override fun onMeasure(w: Int, h: Int) = super.onMeasure(MeasureSpec.makeMeasureSpec(m.pi(350f), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(m.pi(228f), MeasureSpec.EXACTLY))
    }

    /** the soft purple light behind the button, slowly breathing (4 s; only while on screen) */
    private class Halo(ctx: Context, private val r: Float) : LoopView(ctx, 4000L) {
        private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        private val halo = app.truefind.android.GradientBrush(android.graphics.RadialGradient(0f, 0f, 1f, intArrayOf(Color.argb(62, 122, 92, 255), Color.argb(32, 122, 92, 255), Color.TRANSPARENT), floatArrayOf(.55f, .78f, 1f), android.graphics.Shader.TileMode.CLAMP))
        override fun onDraw(c: android.graphics.Canvas) {
            val k = 0.5f - 0.5f * kotlin.math.cos((t * 2.0 * Math.PI).toFloat())
            val rr = r * (0.94f + 0.10f * k)
            p.shader = halo.circle(width / 2f, height / 2f, rr)
            p.alpha = ((48f + 14f * k) * 255f / 62f).toInt().coerceIn(0, 255)
            c.drawCircle(width / 2f, height / 2f, rr, p)
        }
    }

    /** one ring that grows out of the button and fades when it is tapped */
    private class Ring(ctx: Context, private val r: Float) : View(ctx) {
        private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE; color = "#7A5CFF".toColorInt() }
        private var f = -1f
        private var anim: android.animation.ValueAnimator? = null
        fun fire() {
            anim?.cancel()
            anim = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 480; interpolator = android.view.animation.DecelerateInterpolator()
                addUpdateListener { f = it.animatedValue as Float; invalidate() }
                addListener(object : android.animation.AnimatorListenerAdapter() { override fun onAnimationEnd(a: android.animation.Animator) { f = -1f; invalidate() } })
                start()
            }
        }
        override fun onDraw(c: android.graphics.Canvas) {
            if (f < 0f) return
            p.strokeWidth = r * 0.035f
            p.alpha = (230 * (1f - f)).toInt()
            c.drawCircle(width / 2f, height / 2f, r * (1f + 0.45f * f), p)
        }
    }

    /**
     * Earn (owner, 2 Dec 2026: the six Home boxes go, only Earn stays, "अच्छे वाला डिज़ाइन"): one wide gold-edged card —
     * the coin stack in a soft gold circle, "EARN" and its line, a dark "Start" / "Open" button; the gold shine runs on
     * its edge. [approved]: earnings already open (then "Your earnings" → Open).
     */
    fun earnCard(ctx: Context, m: Zm, approved: Boolean, onTap: () -> Unit): View {
        val card = FrameLayout(ctx).apply {
            background = CssBox("#FFFBEB".toColorInt(), 22f * m.z, 1.5f * m.z, "#F5C542".toColorInt(), listOf(Sh(0f, 10f * m.z, 26f * m.z, 0f, Color.argb(36, 217, 150, 20))))
            clipChildren = false; clipToPadding = false
            contentDescription = if (approved) "Your earnings" else "Earn with True Find"
        }
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(m.pi(16f), m.pi(14f), m.pi(14f), m.pi(14f)) }
        val disc = FrameLayout(ctx).apply { background = CssBox("#FEF3C7".toColorInt(), 28f * m.z, 1f * m.z, "#FDE68A".toColorInt()) }
        disc.addView(EarnCoins(ctx), FrameLayout.LayoutParams(m.pi(34f), m.pi(34f), Gravity.CENTER))
        row.addView(disc, LinearLayout.LayoutParams(m.pi(56f), m.pi(56f)))
        val words = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        words.addView(tx(ctx, m, "EARN", 11f, "#B45309".toColorInt(), 900, ls = 1.2f))
        words.addView(tx(ctx, m, if (approved) "Your earnings" else "Earn with True Find", 18f, T36.INK, 900, 1.14f), LinearLayout.LayoutParams(-2, -2).apply { topMargin = m.pi(3f) })
        words.addView(tx(ctx, m, if (approved) "See your ₹ and withdraw" else "Talk and get paid in ₹", 13f, T36.MUT, 700).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END },
            LinearLayout.LayoutParams(-2, -2).apply { topMargin = m.pi(3f) })
        row.addView(words, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = m.pi(14f); rightMargin = m.pi(10f) })
        val go = tx(ctx, m, if (approved) "Open  →" else "Start  →", 14f, Color.WHITE, 900).apply {
            gravity = Gravity.CENTER; background = CssBox(T36.INK, 20f * m.z); setPadding(m.pi(16f), 0, m.pi(16f), 0)
        }
        row.addView(go, LinearLayout.LayoutParams(-2, m.pi(40f)))
        card.addView(row, FrameLayout.LayoutParams(-1, -2))
        card.addView(EarnShine(ctx, m), FrameLayout.LayoutParams(-1, -1).apply { val p = m.pi(14f); leftMargin = -p; topMargin = -p; rightMargin = -p; bottomMargin = -p })
        card.setOnClickListener { onTap() }
        Ui.pressable(card, 0.97f)
        return card
    }

    /** Voice | Video (250 wide): the picked one white with a soft shadow, the other see-through */
    @SuppressLint("ViewConstructor")
    class Seg(ctx: Context, private val m: Zm) : LinearLayout(ctx) {
        var video = false
            private set
        /** called when Voice / Video changes (the button above follows it) */
        var onChange: ((Boolean) -> Unit)? = null
        private val icons = ArrayList<ImageView>()
        private val words = ArrayList<TextView>()
        private val cells = ArrayList<LinearLayout>()
        private val names = listOf("phone" to "Voice", "video" to "Video")
        init {
            orientation = HORIZONTAL
            background = CssBox(T36.SURF2, 23f * m.z)
            setPadding(m.pi(4f), m.pi(4f), m.pi(4f), m.pi(4f))
            clipChildren = false
            for ((k, n) in names.withIndex()) {
                val cell = LinearLayout(ctx).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER; contentDescription = n.second; isClickable = true }
                val ic = icon(ctx, m, n.first, T36.INK, 18f)
                cell.addView(ic, LayoutParams(m.pi(18f), m.pi(18f)).apply { rightMargin = m.pi(8f) })
                val w = tx(ctx, m, n.second, 15f, T36.INK, 700)
                cell.addView(w)
                cell.setOnClickListener { val was = video; video = k == 1; paint(); if (was != video) onChange?.invoke(video) }
                addView(cell, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply { if (k > 0) leftMargin = m.pi(4f) })
                cells.add(cell); icons.add(ic); words.add(w)
            }
            paint()
        }
        private fun paint() {
            for (k in cells.indices) {
                val on = (k == 1) == video
                val col = if (on) T36.INK else T36.MUT
                cells[k].background = if (on) CssBox(Color.WHITE, 19f * m.z, shadows = shadow(m)) else null
                icons[k].setImageDrawable(WK.ico(Art36.icon(names[k].first, 2.2f), col, 18f * m.z))
                words[k].setTextColor(col)
            }
        }
        override fun onMeasure(w: Int, h: Int) = super.onMeasure(MeasureSpec.makeMeasureSpec(m.pi(250f), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(m.pi(46f), MeasureSpec.EXACTLY))
    }

    /** one person in "Online now": the round photo (62; the first two with the purple ring), the name under it */
    fun onlineItem(ctx: Context, m: Zm, name: String, face: String, ring: Boolean, onTap: () -> Unit): View {
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; clipChildren = false; contentDescription = name }
        val f = Face(ctx, m, 62f, 2.5f, if (ring) T36.PRI else Color.TRANSPARENT, true)
        f.set(face)
        col.addView(f, LinearLayout.LayoutParams(f.box, f.box))
        col.addView(tx(ctx, m, name, 13f, T36.INK, 700).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER_HORIZONTAL },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = m.pi(4f) })
        col.setOnClickListener { onTap() }
        Ui.pressable(col, 0.96f)
        return col
    }

    /** one card of "Top this week": the rank's medal, the round photo, the name and this week's talk time */
    fun topCard(ctx: Context, m: Zm, rank: Int, name: String, face: String, week: String, onTap: () -> Unit): View {
        val card = FrameLayout(ctx).apply { background = glass(m, 22f); clipChildren = false; contentDescription = "$name, rank ${rank + 1}" }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(m.pi(8f), m.pi(12f), m.pi(8f), m.pi(12f)) }
        val f = Face(ctx, m, 54f, 0f, 0, false)
        f.set(face)
        col.addView(f, LinearLayout.LayoutParams(m.pi(54f), m.pi(54f)))
        col.addView(tx(ctx, m, name, 14f, T36.INK, 700).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER_HORIZONTAL },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = m.pi(6f) })
        col.addView(tx(ctx, m, "THIS WEEK", 10f, T36.MUT, 700, ls = 0.6f), LinearLayout.LayoutParams(-2, -2).apply { topMargin = m.pi(6f) })
        val chip = tx(ctx, m, week.ifEmpty { "New" }, 13f, "#15803D".toColorInt(), 700).apply {
            gravity = Gravity.CENTER; maxLines = 1
            background = CssBox("#DCFCE7".toColorInt(), 14f * m.z)
            setPadding(m.pi(10f), 0, m.pi(10f), 0)
        }
        col.addView(chip, LinearLayout.LayoutParams(-2, m.pi(28f)).apply { topMargin = m.pi(6f) })
        card.addView(col, FrameLayout.LayoutParams(-1, -2))
        val medal = arrayOf("#F5B301", "#A3AAB8", "#D9822B")[rank.coerceIn(0, 2)]
        val md = tx(ctx, m, (rank + 1).toString(), 12f, Color.WHITE, 900).apply { gravity = Gravity.CENTER; background = CssBox(medal.toColorInt(), 12f * m.z) }
        card.addView(md, FrameLayout.LayoutParams(m.pi(24f), m.pi(24f)).apply { leftMargin = m.pi(8f); topMargin = m.pi(8f) })
        card.setOnClickListener { onTap() }
        Ui.pressable(card, 0.97f)
        return card
    }
}
