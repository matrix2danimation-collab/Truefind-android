package app.truefind.android

import androidx.core.graphics.toColorInt

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.View
import android.widget.TextView

/** Small helpers shared by the native screens (sizes in dp = the web's px). */
object Ui {
    var density = 1f
    /** body text: messages, bios, small lines (Plus Jakarta Sans Regular 400) */
    lateinit var regular: Typeface
    /** the bottom bar's tabs (Plus Jakarta Sans Medium 500) */
    lateinit var medium: Typeface
    /** names, titles, buttons (Plus Jakarta Sans SemiBold 600) */
    lateinit var bold: Typeface
    lateinit var boldItalic: Typeface
    /** the big titles, amounts and the TrueFind name (Plus Jakarta Sans ExtraBold 800) */
    lateinit var black: Typeface
    private var ready = false

    fun init(ctx: Context) {
        density = ctx.resources.displayMetrics.density
        if (ready) return
        ready = true
        // The app's font: Plus Jakarta Sans (owner, 2 Dec 2026, his font guide: logo / big titles ExtraBold 800,
        // names SemiBold 600, chat and bios Regular 400, tabs Medium 500; was Lato, before that Carlito). The files
        // (assets/fonts/TrueFindSans-*, kept in the repo, "TrueFind Sans 2") are Plus Jakarta Sans drawn at the
        // same text widths and line height as the old TrueFind Sans (Lato at 92 %), so every screen keeps its
        // layout and nothing new is cut off; T36.SCALE stays as it is. If a file can't be read the phone's font is used.
        regular = load(ctx, "fonts/TrueFindSans-Regular.ttf") ?: Typeface.SANS_SERIF
        medium = load(ctx, "fonts/TrueFindSans-Medium.ttf") ?: regular
        bold = load(ctx, "fonts/TrueFindSans-Bold.ttf") ?: Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        boldItalic = load(ctx, "fonts/TrueFindSans-BoldItalic.ttf") ?: Typeface.create(bold, Typeface.BOLD_ITALIC)
        black = load(ctx, "fonts/TrueFindSans-Black.ttf") ?: bold
    }

    private fun load(ctx: Context, path: String): Typeface? = try {
        Typeface.createFromAsset(ctx.assets, path)
    } catch (e: Exception) {
        null
    }

    fun dp(v: Float): Float = v * density
    fun dpi(v: Float): Int = (v * density + 0.5f).toInt()

    fun c(hex: String): Int = hex.toColorInt()

    /** "#RRGGBB" + alpha 0..1 */
    fun ca(hex: String, a: Float): Int {
        val base = hex.toColorInt()
        return Color.argb((a * 255).toInt().coerceIn(0, 255), Color.red(base), Color.green(base), Color.blue(base))
    }

    fun text(ctx: Context, s: CharSequence, sizeDp: Float, color: Int, isBold: Boolean = true): TextView =
        TextView(ctx).apply {
            text = s
            setTextSize(TypedValue.COMPLEX_UNIT_PX, dp(sizeDp))
            setTextColor(color)
            typeface = if (isBold) bold else regular
            includeFontPadding = false
        }

    fun round(color: Int, radiusDp: Float, strokeColor: Int? = null, strokeDp: Float = 1f): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp)
            if (strokeColor != null) setStroke(dpi(strokeDp), strokeColor)
        }

    fun vgrad(top: Int, bottom: Int, radiusDp: Float, strokeColor: Int? = null): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom)).apply {
            cornerRadius = dp(radiusDp)
            if (strokeColor != null) setStroke(dpi(1f), strokeColor)
        }

    /**
     * The press (owner, 4 Dec 2026, his FRND recording: "बटन पर क्लिक करने के बाद कितना स्मूथ नीचे जाता है … जहाँ पर भी
     * ये बटन है"): finger down, the thing sinks in smoothly; finger up, it springs back with a tiny bounce. A button
     * (up to 64 tall) sinks deep, to .88; a bigger thing (a card) keeps its own gentler [scale]. Even a very
     * quick tap shows the whole dip. [Press] does the moving; nothing is laid out again.
     */
    fun pressable(v: View, scale: Float = 0.96f) {
        v.setTag(R_PRESS, true)
        v.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> Press.down(view, scale)
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> Press.up(view)
            }
            false
        }
    }
    /** Settings' firm press (owner, 7 Dec 2026): sinks only a fifth as deep, no bounce — see [Press.downFirm] */
    fun pressableFirm(v: View, scale: Float = 0.96f) {
        v.setTag(R_PRESS, true)
        v.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> Press.downFirm(view, scale)
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> Press.up(view)
            }
            false
        }
    }
    /**
     * Home's lounge / coins buttons (owner, 8 Dec 2026: "थोड़े कम smooth … ज़्यादा मत कर"): a short, plain press — it sinks
     * to [scale] quickly and comes straight back, no spring, no bounce. [pivotEnd]: it sinks into its bottom-right corner.
     */
    fun pressShort(v: View, scale: Float = 0.94f, pivotEnd: Boolean = false) {
        v.setTag(R_PRESS, true)
        if (pivotEnd) v.addOnLayoutChangeListener { x, l, t, r, b, _, _, _, _ -> x.pivotX = (r - l).toFloat(); x.pivotY = (b - t).toFloat() }
        v.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> view.animate().scaleX(scale).scaleY(scale).setDuration(70L)
                    .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> view.animate().scaleX(1f).scaleY(1f)
                    .setStartDelay(0L).setDuration(120L).setInterpolator(android.view.animation.DecelerateInterpolator()).start()
            }
            false
        }
    }
    /** owner, 7 Dec 2026: no press motion at all on this view (no shrink / spring) — the global net leaves it alone too */
    fun noPress(v: View) { v.setTag(R_PRESS, true) }
    /** marks a view whose press is already handled (so [Press.net] leaves it alone) */
    val R_PRESS: Int get() = R.id.tf_press
}
