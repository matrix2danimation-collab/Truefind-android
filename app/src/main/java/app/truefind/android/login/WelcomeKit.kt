package app.truefind.android.login

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.truefind.android.One
import app.truefind.android.Api
import app.truefind.android.Svg
import app.truefind.android.SvgDrawable
import app.truefind.android.T36
import app.truefind.android.TfLoader
import app.truefind.android.Ui

/** Pieces of the Welcome screens (Welcome.jsx: OnHead, Button, Ico, the sheets), drawn natively. */
internal object WK {
    // ── the web's own small icons (Ico of Welcome.jsx) ──
    private fun svg(vb: String, inner: String) = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="$vb">$inner</svg>"""
    val CHEVRON = svg("0 0 16 9", """<path d="M1.4 1.2 8 7.6l6.6-6.4" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"/>""")
    val CHECK = svg("0 0 24 24", """<path d="M6.2 12.6l3.9 3.8 7.9-8.4" fill="none" stroke="currentColor" stroke-width="3.2" stroke-linecap="round" stroke-linejoin="round"/>""")
    val INFO = svg("0 0 24 24", """<circle cx="12" cy="12" r="9.5" fill="none" stroke="currentColor" stroke-width="2"/><path d="M12 11v6M12 7.4v.2" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" fill="none"/>""")
    val SEARCH = svg("0 0 24 24", """<circle cx="11" cy="11" r="6.8" fill="none" stroke="currentColor" stroke-width="2"/><path d="M16.2 16.2 21 21" stroke="currentColor" stroke-width="2" stroke-linecap="round" fill="none"/>""")
    val CLOSE = svg("0 0 24 24", """<path d="M6 6l12 12M18 6 6 18" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" fill="none"/>""")

    val FLAG = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 30 30"><defs><clipPath id="c"><circle cx="15" cy="15" r="14"/></clipPath></defs><g clip-path="url(#c)"><rect width="30" height="10.3" fill="#F7931E"/><rect y="10.3" width="30" height="9.4" fill="#FFFFFF"/><rect y="19.7" width="30" height="10.3" fill="#139A0E"/><circle cx="15" cy="15" r="3.6" fill="none" stroke="#1E2A8A" stroke-width="1.1"/><circle cx="15" cy="15" r="0.9" fill="#1E2A8A"/></g><circle cx="15" cy="15" r="14" fill="none" stroke="#000000" stroke-opacity="0.08"/></svg>"""

    fun ico(markup: String, color: Int, wDp: Float, hDp: Float = wDp): Drawable = SvgDrawable(Svg.of(markup), wDp, hDp, color)
    fun icoView(ctx: Context, markup: String, color: Int, wDp: Float, hDp: Float = wDp): ImageView = ImageView(ctx).apply {
        setImageDrawable(ico(markup, color, wDp, hDp)); scaleType = ImageView.ScaleType.FIT_CENTER
        layoutParams = LinearLayout.LayoutParams(Ui.dpi(wDp), Ui.dpi(hDp))
    }
    fun artView(ctx: Context, markup: String, wDp: Float, hDp: Float = wDp): View =
        app.truefind.android.games.SvgView(ctx, markup, wDp, hDp).apply { layoutParams = LinearLayout.LayoutParams(Ui.dpi(wDp), Ui.dpi(hDp)) }

    // ── text pieces (theme 36: the design's Lato px) ──
    fun err(ctx: Context) = T36.t(ctx, "", 13f, LK.err, 400, 1.35f).apply { visibility = View.GONE }
    fun errLp() = LK.lp(-1, -2, t = 7f, l = 2f, r = 2f)
    /** a bold purple link, 4 px above and below */
    fun link(ctx: Context, s: String, size: Float = 15f, onTap: () -> Unit): TextView = T36.t(ctx, s, size, T36.PRI, 700).apply {
        setPadding(0, Ui.dpi(4f), 0, Ui.dpi(4f))
        isClickable = true
        setOnClickListener { onTap() }
    }

    /** text with bold purple links (the legal lines): parts = text, or "[label]" → link with that label */
    fun linked(ctx: Context, size: Float, color: Int, linkColor: Int, lh: Float, vararg parts: Pair<String, (() -> Unit)?>): LText = LK.t(ctx, "", size, color, false, lh).apply {
        val sb = SpannableStringBuilder()
        for ((txt, tap) in parts) {
            val start = sb.length
            sb.append(txt)
            if (tap != null) sb.setSpan(object : ClickableSpan() {
                override fun onClick(widget: View) { tap() }
                override fun updateDrawState(ds: TextPaint) { ds.color = linkColor; ds.isUnderlineText = false; ds.typeface = Ui.bold }
            }, start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        text = sb
        movementMethod = LinkMovementMethod.getInstance()
        highlightColor = Color.TRANSPARENT
    }

    /** [linked] in the design's Lato px (theme 36) */
    fun linked36(ctx: Context, size: Float, color: Int, linkColor: Int, lh: Float, vararg parts: Pair<String, (() -> Unit)?>): LText = T36.t(ctx, "", size, color, 400, lh).apply {
        val sb = SpannableStringBuilder()
        for ((txt, tap) in parts) {
            val start = sb.length
            sb.append(txt)
            if (tap != null) sb.setSpan(object : ClickableSpan() {
                override fun onClick(widget: View) { tap() }
                override fun updateDrawState(ds: TextPaint) { ds.color = linkColor; ds.isUnderlineText = false; ds.typeface = Ui.bold }
            }, start, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        text = sb
        movementMethod = LinkMovementMethod.getInstance()
        highlightColor = Color.TRANSPARENT
    }

}

/** The big button of the sign-in pages: the app's one main button ([One.btnBg]) — a flat purple pill, white words;
 *  busy → a white spinner, off → half seen. */
@SuppressLint("ViewConstructor")
internal class Cta(ctx: Context, label: String, private val high: Float = One.BTN) : FrameLayout(ctx) {
    private val text = T36.t(ctx, label, if (high > One.BTN) 17f else 16f, Color.WHITE, 700)
    private val icon = ImageView(ctx).apply { visibility = View.GONE }
    private val words = LK.row(ctx, Gravity.CENTER)
    private val loader = TfLoader(ctx, 20f, Color.WHITE).apply { visibility = View.GONE }
    var busy = false
        set(v) { field = v; words.visibility = if (v) View.INVISIBLE else View.VISIBLE; loader.visibility = if (v) View.VISIBLE else View.GONE; look() }
    var off = false
        set(v) { field = v; look() }
    init {
        background = One.btnBg()
        words.addView(text); words.addView(icon, LK.lp(Ui.dpi(20f), Ui.dpi(20f), l = 9f))
        addView(words, LayoutParams(-2, -2, Gravity.CENTER))
        addView(loader, LayoutParams(Ui.dpi(20f), Ui.dpi(20f), Gravity.CENTER))
        LK.press(this, 0.97f)
        look()
    }
    private fun look() { isEnabled = !(off || busy); alpha = if (off && !busy) 0.5f else 1f }
    override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, MeasureSpec.makeMeasureSpec(Ui.dpi(high), MeasureSpec.EXACTLY))
    fun setLabel(s: String) { if (text.text.toString() != s) text.text = s }
    /** a sign after the words (null: none) */
    fun sign(d: Drawable?): Cta { icon.setImageDrawable(d); icon.visibility = if (d == null) View.GONE else View.VISIBLE; return this }
}

/**
 * A bottom sheet panel: grip, title + small line, close; then [header] views and a list that scrolls in the
 * rest of the room (the app's one pop-up from below; at most 80 % of the screen).
 */
@SuppressLint("ViewConstructor")
internal class SheetPanel(ctx: Context, title: String, sub: String, onClose: () -> Unit) : ViewGroup(ctx) {
    val top = LK.col(ctx)
    val list = LK.col(ctx)
    val scroll = ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; addView(list, FrameLayout.LayoutParams(-1, -2)) }
    init {
        background = One.sheetBg()
        clipChildren = false
        setPadding(Ui.dpi(One.SIDE), Ui.dpi(10f), Ui.dpi(One.SIDE), Ui.dpi(10f))
        top.addView(One.grabber(ctx), One.grabberLp())
        top.addView(One.sheetHead(ctx, title, sub, onClose), LK.lp(-1, -2))
        addView(top)
        addView(scroll)
    }
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val inner = w - paddingLeft - paddingRight
        val maxH = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED) Int.MAX_VALUE / 2 else MeasureSpec.getSize(heightMeasureSpec)
        top.measure(MeasureSpec.makeMeasureSpec(inner, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        val room = (maxH - paddingTop - paddingBottom - top.measuredHeight).coerceAtLeast(0)
        scroll.measure(MeasureSpec.makeMeasureSpec(inner + Ui.dpi(16f), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(room, MeasureSpec.AT_MOST))
        setMeasuredDimension(w, paddingTop + top.measuredHeight + scroll.measuredHeight + paddingBottom)
    }
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        top.layout(paddingLeft, paddingTop, paddingLeft + top.measuredWidth, paddingTop + top.measuredHeight)
        // the list reaches 8 px past the sides (.tfw-list margin 0 -8px; padding 0 8px)
        val y = paddingTop + top.measuredHeight
        scroll.layout(paddingLeft - Ui.dpi(8f), y, paddingLeft - Ui.dpi(8f) + scroll.measuredWidth, y + scroll.measuredHeight)
    }
}
