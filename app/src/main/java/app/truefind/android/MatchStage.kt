package app.truefind.android

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.view.Gravity
import android.view.View

/**
 * "Finding someone…" and "Calling Riya…" before a call is there (Random Match, a tap on a face): the purple stage of every
 * call page ([Stage]; owner, 28 Dec 2026, his pick 12 C). While it looks for someone I stand on the stage myself, then the one
 * who is being called; the red Cancel is in the white sheet under it.
 */
@SuppressLint("ViewConstructor")
internal open class FindingPage(ctx: Context) : Stage.Page(ctx) {
    private var onCancel: (() -> Unit)? = null
    private val safe = CallKit.safeLine(ctx)
    private val cancel = Stage.end(ctx, "Cancel") { onCancel?.invoke() }

    init {
        buttons.addView(cancel, LayoutParams(-2, -2, Gravity.CENTER_HORIZONTAL))
        // (the sheet keeps its height when there is nothing to cancel)
        buttons.minimumHeight = Ui.dpi(86f)
        sheet.addView(safe, Tf.ll(Tf.M, Tf.W, t = 14f))
        waveL.visibility = GONE; waveR.visibility = GONE
    }

    /** [stage]: "search" or "calling"; [title] replaces the first line of a search */
    protected fun bind(stage: String, type: String, rate: Int, raws: List<String>, who: String, first: String?, stop: (() -> Unit)?) {
        val video = type == "video"
        val search = stage == "search"
        title.showLabel(R.string.label_call_view_call, if (video) "Video" else "Voice", "")
        words(sub, if (rate > 0) "$rate coins/min" else ""); dot.visibility = GONE
        val n = Tf.firstName(who)
        words(name, if (search) first ?: if (video) "Finding a video partner…" else "Finding someone to talk…" else if (n.isNotEmpty()) "Calling $n…" else "Calling…")
        // (one line on small phones too)
        name.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.dp(29f)); One.fit(name, resources.displayMetrics.widthPixels - Ui.dpi(46f), 22f)
        // (no "free" / "busy" words anywhere — owner, 23 Nov evening)
        words(line, if (search) "Only people who are online right now" else "Please wait a moment")
        person.set(raws.firstOrNull { it.isNotBlank() } ?: "")
        // a voice call: the white page with both of us, from the first moment (owner, 30 Dec 2026)
        voice(!video)
        // (as high as the ringing page's card, so nothing jumps between the two)
        safe.visibility = if (video) VISIBLE else GONE
        if (!video) sheet.setPadding(Ui.dpi(10f), Ui.dpi(12f), Ui.dpi(10f), Ui.dpi(10f))
        wait?.let {
            val me = CallPair.mine(context); val her = raws.firstOrNull { r -> r.isNotBlank() }.orEmpty()
            it.bind("Voice call", if (search) "Finding someone…" else "Calling…", if (search) "Only people who are online right now" else "", n.ifEmpty { "Someone" },
                rate, if (search || CallPair.isMine(context, her)) "" else her, me, 1)
        }
        onCancel = stop
        cancel.visibility = if (stop != null) VISIBLE else INVISIBLE
        contentDescription = name.text
    }
}

/** Random Match and a call from Home. */
@SuppressLint("ViewConstructor")
internal class MatchStage(ctx: Context) : FindingPage(ctx) {
    var stageName = ""
    init { enter() }
    fun show(stage: String, type: String, rate: Int, photoRaws: List<String>, name: String, title: String?, cancel: (() -> Unit)?) =
        bind(stage, type, rate, photoRaws, name, title, cancel)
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

