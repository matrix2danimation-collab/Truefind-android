package app.truefind.android

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Random Match's full screen: the same white page as the call that follows it ([CallView]'s ringing stage) — the
 * kind of call and its price on top, the round photo with purple rings, "Finding someone for you…" / "Calling Riya…",
 * and the white panel with the red Cancel while searching. (One look, 23 Dec 2026; it was the dark night page.)
 */
@SuppressLint("ViewConstructor")
class MatchStage(ctx: Context) : FrameLayout(ctx) {
    // the strip over the phone's buttons is this page's white while it shows
    override fun onVisibilityAggregated(isVisible: Boolean) { super.onVisibilityAggregated(isVisible); CallKit.nightShown(this, isVisible, One.PAGE) }
    override fun onDetachedFromWindow() { CallKit.nightShown(this, false); super.onDetachedFromWindow() }
    var stageName = ""

    private val kind: TextView
    private val photo = FacePic(ctx)
    private val icon = ImageView(ctx)
    private val line: TextView
    private val sub: TextView
    private val status: TextView
    private val cancelBox = LinearLayout(ctx)
    private val spacer = View(ctx)
    private val pulses = Pulses(ctx)
    private var onCancel: (() -> Unit)? = null

    init {
        setBackgroundColor(One.PAGE)
        isClickable = true
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; clipChildren = false }
        addView(col, LayoutParams(-1, -1))
        kind = CallKit.kindPill(ctx)
        col.addView(kind, LinearLayout.LayoutParams(-2, Ui.dpi(34f)).apply { topMargin = Ui.dpi(24f); gravity = Gravity.CENTER_HORIZONTAL })
        val center = LinearLayout(ctx).apply { clipChildren = false; orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(Ui.dpi(24f), 0, Ui.dpi(24f), 0) }
        val ph = FrameLayout(ctx).apply { clipChildren = false }
        // Reserve the full pulse extent without changing the avatar or the layout size.
        ph.addView(pulses, LayoutParams(Ui.dpi(248f), Ui.dpi(248f), Gravity.CENTER))
        val circle = FrameLayout(ctx).apply { background = Tf.circle(One.TINT); setPadding(Ui.dpi(3f), Ui.dpi(3f), Ui.dpi(3f), Ui.dpi(3f)) }
        circle.addView(photo, LayoutParams(-1, -1)); circle.addView(icon, LayoutParams(Ui.dpi(54f), Ui.dpi(54f), Gravity.CENTER))
        ph.addView(circle, LayoutParams(Ui.dpi(140f), Ui.dpi(140f)))
        // (the rings spread to 248: the words start under them)
        center.addView(ph, LinearLayout.LayoutParams(Ui.dpi(140f), Ui.dpi(140f)).apply { topMargin = Ui.dpi(30f); bottomMargin = Ui.dpi(60f) })
        line = One.title(ctx, "", 26f).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.2f); maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END }
        center.addView(line)
        sub = Tf.t(ctx, "", 15f, One.SUB, false).apply { gravity = Gravity.CENTER; setPadding(0, Ui.dpi(6f), 0, 0) }
        center.addView(sub)
        col.addView(center, LinearLayout.LayoutParams(-1, 0, 1f))
        col.addView(CallKit.safeLine(ctx), LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = Ui.dpi(14f) })
        val panel = FrameLayout(ctx).apply { background = Tf.box(Color.WHITE, 28f, 1f, One.EDGE) }
        val pc = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(Ui.dpi(16f), Ui.dpi(16f), Ui.dpi(16f), Ui.dpi(18f)) }
        status = Tf.t(ctx, "", 13.5f, One.SUB, false).apply { gravity = Gravity.CENTER_VERTICAL; compoundDrawablePadding = Ui.dpi(7f) }
        val srow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        srow.addView(LiveBlinkDot(ctx, One.ONLINE, 1200, .35f), LinearLayout.LayoutParams(Ui.dpi(7f), Ui.dpi(7f)).apply { rightMargin = Ui.dpi(7f) })
        srow.addView(status)
        pc.addView(srow, LinearLayout.LayoutParams(-2, -2))   // centred in the panel (alignItems: center)
        cancelBox.orientation = LinearLayout.VERTICAL; cancelBox.gravity = Gravity.CENTER_HORIZONTAL
        val btn = ImageView(ctx).apply {
            setImageDrawable(PathIcon(PathIcon.PHONE, Color.WHITE, 30f)); rotation = 135f; scaleType = ImageView.ScaleType.CENTER
            background = Tf.circle(One.RED)
            contentDescription = "Cancel"
            setOnClickListener { onCancel?.invoke() }
        }
        Ui.pressable(btn, .94f)
        cancelBox.addView(btn, LinearLayout.LayoutParams(Ui.dpi(56f), Ui.dpi(56f)))
        cancelBox.addView(Tf.t(ctx, "Cancel", 12.5f, One.INK).apply { setPadding(0, Ui.dpi(5f), 0, 0) }, LinearLayout.LayoutParams(-2, -2))
        pc.addView(cancelBox, LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dpi(14f) })
        pc.addView(spacer, LinearLayout.LayoutParams(1, Ui.dpi(76f)).apply { topMargin = Ui.dpi(14f) })
        panel.addView(pc, LayoutParams(-1, -2))
        col.addView(panel, LinearLayout.LayoutParams(-1, -2).apply { leftMargin = Ui.dpi(16f); rightMargin = Ui.dpi(16f); bottomMargin = Ui.dpi(16f) })
        alpha = 0f; scaleX = .97f; scaleY = .97f
        animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(400).start()
        panel.translationY = Ui.dp(400f)
        panel.animate().translationY(0f).setStartDelay(50).setDuration(500).setInterpolator(android.view.animation.PathInterpolator(.22f, 1f, .36f, 1f)).start()
    }

    /** stage: "search" or "calling"; title replaces the first line (search) */
    fun show(stage: String, type: String, rate: Int, photoRaws: List<String>, name: String, title: String?, cancel: (() -> Unit)?) {
        val video = type == "video"
        kind.showLabel(R.string.label_call_view_call, if (video) "Video" else "Voice", if (rate > 0) " · $rate coins/min" else "")
        val who = Tf.firstName(name)
        line.text = title ?: if (stage == "search") (if (video) "Finding a video partner…" else "Finding someone to talk…") else if (who.isNotEmpty()) "Calling $who…" else "Calling…"
        // (no "free" / "busy" words anywhere — owner, 23 Nov evening)
        sub.text = if (stage == "search") "Only people who are online right now" else "Please wait a moment"
        status.text = if (stage == "search") "Searching" else "Connecting"
        onCancel = cancel
        cancelBox.visibility = if (cancel != null) VISIBLE else GONE
        spacer.visibility = if (cancel != null) GONE else VISIBLE
        if (photoRaws.isNotEmpty()) { photo.visibility = VISIBLE; icon.visibility = GONE; photo.setPhoto(photoRaws) }
        else {
            photo.visibility = GONE; icon.visibility = VISIBLE
            icon.setImageDrawable(if (stage == "search") (if (video) Svg.lucide("<rect x=\"2\" y=\"6\" width=\"14\" height=\"12\" rx=\"2\"/><path d=\"M16 10l6-3v10l-6-3z\"/>", 2f).let { SvgDrawable(it, 54f, 54f, One.PRI) }
                else PathIcon(PathIcon.PHONE, One.PRI, 50f)) else SvgDrawable(Svg.of("<svg viewBox=\"0 0 124 124\"><circle cx=\"62\" cy=\"48\" r=\"21\" fill=\"#6C4BFF\"/></svg>"), 54f))
        }
    }

    private class Pulses(ctx: Context) : LoopView(ctx, 1500) {
        // two thin purple rings spreading out and fading
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = One.PRI; style = Paint.Style.STROKE; strokeWidth = Ui.dp(1.5f) }
        override fun onDraw(c: Canvas) {
            val cx = width / 2f
            val cy = height / 2f
            val r = Ui.dpi(140f) / 2f
            // Native anti-aliased rings stay crisp on high-density screens without a video decoder.
            // Compute the two fixed phases directly rather than allocating a float array each frame.
            for (i in 0..1) {
                val f = (t + i * .5f) % 1f; val e = 1f - (1f - f) * (1f - f)
                p.alpha = (.75f * (1f - e) * 255).toInt()
                c.drawCircle(cx, cy, r * (1f + .75f * e), p)
            }
        }
    }

    companion object {
        const val DOODLE = "<svg viewBox=\"0 0 140 140\"><g fill=\"none\" stroke-width=\"2.4\" stroke-linecap=\"round\" stroke-linejoin=\"round\"><g stroke=\"#8063FF\" opacity=\"0.28\"><path d=\"M22 34c-6-9-20-3-11 9l11 11 11-11c9-12-5-18-11-9z\"/><path d=\"M98 52l4 9 10 1-8 6 3 10-9-6-9 6 3-10-8-6 10-1z\"/><path d=\"M50 118v-14l10-3v14\"/><circle cx=\"47\" cy=\"119\" r=\"3\"/><circle cx=\"57\" cy=\"116\" r=\"3\"/><path d=\"M118 112l-6 10h8l-6 10\"/></g><g stroke=\"#091125\" opacity=\"0.16\"><path d=\"M66 18q8-10 16 0t16 0t16 0\"/><circle cx=\"28\" cy=\"88\" r=\"7\"/><path d=\"M66 74a6 6 0 1 1 6 6a10 10 0 1 1-10-10\"/><path d=\"M92 104v14M85 111h14\"/><path d=\"M10 128c6-4 12 4 18 0\"/><path d=\"M124 22l6 6M130 22l-6 6\"/></g></g></svg>"
        const val PANEL_DOODLE = "<svg viewBox=\"0 0 120 120\"><g fill=\"none\" stroke=\"#fff\" stroke-width=\"2\" stroke-linecap=\"round\" stroke-linejoin=\"round\" opacity=\"0.13\"><path d=\"M20 30c-5-8-17-3-9 8l9 9 9-9c8-11-4-16-9-8z\"/><path d=\"M84 44l3 8 9 1-7 5 3 9-8-5-8 5 3-9-7-5 9-1z\"/><path d=\"M56 16q7-9 14 0t14 0\"/><circle cx=\"26\" cy=\"78\" r=\"6\"/><path d=\"M44 102v-12l9-3v12\"/><circle cx=\"41\" cy=\"103\" r=\"3\"/><circle cx=\"50\" cy=\"100\" r=\"3\"/><path d=\"M82 92v12M76 98h12\"/><path d=\"M104 100l-5 9h7l-5 9\"/></g></svg>"
    }
}

/** A background-only view: as big as its parent when the parent's size is known, never asking for more. */
class FillView(ctx: Context) : View(ctx) {
    override fun onMeasure(w: Int, h: Int) {
        val ww = if (MeasureSpec.getMode(w) == MeasureSpec.EXACTLY) MeasureSpec.getSize(w) else 0
        val hh = if (MeasureSpec.getMode(h) == MeasureSpec.EXACTLY) MeasureSpec.getSize(h) else 0
        setMeasuredDimension(ww, hh)
    }
}

/** A rotated repeating pattern (an SVG <pattern> with patternTransform rotate). */
class PatternFill(private val markup: String, private val tileDp: Float, private val rotate: Float, private val key: String) : android.graphics.drawable.Drawable() {
    private val p by lazy { SvgPattern.paint(Svg.of(markup), tileDp, rotate, key) }
    override fun draw(c: Canvas) { c.drawRect(bounds, p) }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}

@Suppress("unused") private val keepVA: Class<*> = ValueAnimator::class.java
@Suppress("unused") private val keepLI: Class<*> = LinearInterpolator::class.java
