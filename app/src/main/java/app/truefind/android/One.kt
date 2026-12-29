package app.truefind.android

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * ONE LOOK FOR THE WHOLE APP (owner, 23 Dec 2026: "हर जगह का यूआई एकदम एक जैसा होना चाहिए").
 *
 * Every page, pop-up and button takes its colours, titles, top bar, buttons, cards, boxes to type in, switches and
 * sheets from here, so nothing can drift apart again. The look is the one he already chose for Home, Open Chat and
 * the bar at the bottom:
 *  - page: white; a card: white, a thin lavender edge, corners 18
 *  - one purple [PRI] for every main button, link, picked thing and switch
 *  - titles (a page, a section, a pop-up) in Fredoka; everything else in Lato
 *  - every button is a flat pill: purple (main), white with an edge (second), red (delete, block, log out)
 *  - every page's top: a round Back (or the page's own purple sign on the bar's pages), its title, its buttons on the right
 *  - every pop-up from below: white, corners 26, a small grabber, the title at the left and a round X
 *
 * What stays its own, on his own words (CLAUDE.md): Video is black, Voice purple, Chat pink on Home's cards; the wallet
 * ticket and its TF coin; Open Chat's globe sign; Home's Live cards; green for money and Pay; the live rooms' dark stage.
 */
object One {
    // ── colours ──
    /** every page */
    val PAGE = Color.WHITE
    /** the one purple */
    val PRI = Ui.c("#6C4BFF")
    /** purple words on a light purple fill, a pressed button */
    val DEEP = Ui.c("#5231D9")
    /** titles and main words */
    val INK = Ui.c("#1B192C")
    /** second words */
    val SUB = Ui.c("#646478")
    /** hints in a box to type in */
    val HINT = Ui.c("#7D7D92")
    /** the thin edge of a card, a white button, a box to type in */
    val EDGE = Ui.c("#E6E1F6")
    /** the line between two rows */
    val LINE = Ui.c("#EFECF8")
    /** a light purple fill: a switch's track, a picked row, an icon's square, a soft button */
    val TINT = Ui.c("#F1EDFF")
    /** a stronger light purple: rings, the grabber, dots that are not picked */
    val TINT2 = Ui.c("#DCD4FF")
    /** a very light fill (a box inside a card, the area behind chat bubbles) */
    val SOFT = Ui.c("#F7F5FF")
    val RED = Ui.c("#DC2626")
    val RED_BG = Ui.c("#FEEDED")
    /** money and "done" words; [ONLINE] is the dot */
    val GREEN = Ui.c("#15803D")
    val GREEN_BG = Ui.c("#E7F7ED")
    val ONLINE = Ui.c("#22C55E")
    val AMBER = Ui.c("#B45309")
    val AMBER_BG = Ui.c("#FFF4E0")
    /** Video, everywhere (his rule of 7 Dec 2026) */
    val BLACK = Ui.c("#15141F")
    /** behind a pop-up */
    val SCRIM = Color.argb(128, 18, 14, 40)

    // ── sizes (dp) ──
    const val R_CARD = 18f
    const val R_SHEET = 26f
    const val R_DIALOG = 24f
    const val R_FIELD = 16f
    const val BTN = 54f
    const val BTN_SMALL = 36f
    /** the round buttons of a page's top and a pop-up's X */
    const val ROUND = 40f
    const val SIDE = 16f

    // ── one ladder of sizes (owner, 30 Dec 2026: "एक जैसा फ़ॉन्ट साइज") ──
    // The pages had grown 36 sizes of Lato and 24 of Fredoka, half a step apart. Whatever size a page asks for, its words now
    // stand on the next step of these two ladders; a new size is not made anywhere.
    /** words (Lato): 11 a tag · 12 the smallest line · 13 second lines · 14 small buttons, names on cards · 15 text · 16 rows, buttons · 18 numbers */
    fun step(dp: Float): Float = when {
        dp < 9.5f -> dp   // (inside a drawn picture)
        dp <= 11f -> 11f
        dp <= 16f -> Math.round(dp + .01f).toFloat()
        dp < 17f -> 16f
        dp <= 19f -> 18f
        dp <= 21f -> 20f
        dp <= 23f -> 22f
        else -> dp        // (a big number has its own place)
    }
    /** titles (Fredoka): 16 · 18 a section · 20 a pop-up · 22 a page · 24 the bar's pages · 28 · 32 a big first word */
    fun titleStep(dp: Float): Float = when {
        dp < 16.6f -> dp
        dp <= 18.4f -> 18f
        dp <= 20.4f -> 20f
        dp <= 22.6f -> 22f
        dp <= 25f -> 24f
        dp <= 29.5f -> 28f
        dp <= 33f -> 32f
        else -> dp
    }

    // ── words ──
    /** a title: a page 22, a section 18, a pop-up 20 */
    fun title(ctx: Context, s: CharSequence, size: Float = 22f, color: Int = INK): TextView = Tf.t(ctx, s, 16f, color).apply {
        setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.dp(titleStep(size)))
        typeface = HD.fredoka(ctx); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
    }
    fun section(ctx: Context, s: CharSequence, size: Float = 18f): TextView = title(ctx, s, size)
    /** a long name is written a little smaller (down to [smallest] dp) before it is cut with "…" */
    fun fit(t: TextView, roomPx: Int, smallest: Float): TextView {
        val s = t.text.toString(); val low = Ui.dp(smallest)
        while (t.textSize > low && t.paint.measureText(s) > roomPx) t.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, t.textSize - Ui.dp(1f))
        return t
    }
    /** turns any words into a title (same size, the app's title letters) */
    fun <T : TextView> asTitle(t: T, color: Int? = INK): T { t.typeface = HD.fredoka(t.context); if (color != null) t.setTextColor(color); return t }

    // ── fills ──
    fun card(radius: Float = R_CARD): GradientDrawable = Tf.box(Color.WHITE, radius, 1f, EDGE)
    fun field(focused: Boolean = false, bad: Boolean = false, radius: Float = R_FIELD): GradientDrawable =
        Tf.box(Color.WHITE, radius, 1.5f, if (bad) RED else if (focused) PRI else EDGE)
    fun soft(radius: Float = R_FIELD): GradientDrawable = Tf.box(TINT, radius)
    fun sheetBg(): GradientDrawable = Tf.topRound(Color.WHITE, R_SHEET)
    fun dialogBg(): GradientDrawable = Tf.box(Color.WHITE, R_DIALOG)
    fun circle(): GradientDrawable = Tf.circle(Color.WHITE, 1f, EDGE)
    /** the purple card that holds money (the Wallet's balance, a creator's earnings) or the invite code */
    fun hero(radius: Float = 22f): GradientDrawable = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(DEEP, PRI, Ui.c("#814CFF"))).apply { cornerRadius = Ui.dp(radius) }
    /** the short message over a page: dark ink, white words; red when something went wrong */
    fun toastBg(bad: Boolean = false): GradientDrawable = Tf.box(if (bad) Ui.c("#B3261E") else Color.argb(240, 27, 25, 44), 22f)

    /** a button's fill. [kind]: main · second · soft · danger · black · pay (green: paying, collecting, going online) */
    fun btnBg(kind: String = "main", radius: Float = 999f): GradientDrawable = when (kind) {
        "second" -> Tf.box(Color.WHITE, radius, 1.5f, EDGE)
        "soft" -> Tf.box(TINT, radius)
        "danger" -> Tf.box(RED, radius)
        "black" -> Tf.box(BLACK, radius)
        "pay" -> Tf.box(GREEN, radius)
        else -> Tf.box(PRI, radius)
    }
    fun btnInk(kind: String = "main"): Int = when (kind) { "second", "soft" -> DEEP; else -> Color.WHITE }

    // ── pieces ──
    private const val ARROW = "<path d=\"M19 12H5\"/><path d=\"m12 19-7-7 7-7\"/>"

    /** a round white button: Back, a pop-up's X, the settings wheel … */
    fun round(ctx: Context, icon: Drawable, label: String, onClick: () -> Unit): FrameLayout = FrameLayout(ctx).apply {
        background = circle(); contentDescription = label
        addView(ImageView(ctx).apply { setImageDrawable(icon) }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        setOnClickListener { onClick() }
        Ui.pressable(this, .94f)
    }
    fun back(ctx: Context, label: String = "Back", onClick: () -> Unit): FrameLayout = round(ctx, Tf.lu(ARROW, INK, 20f, 2.2f), label, onClick)
    fun x(ctx: Context, label: String = "Close", onClick: () -> Unit): FrameLayout = round(ctx, Tf.lu(Lu.X, INK, 18f, 2.3f), label, onClick)

    /**
     * A page's top: [left] (a round Back, or the page's sign), the title, and the page's own things at the right
     * (round buttons, the wallet ticket), each 8 apart. White, 60 high, 16 at the sides.
     */
    fun bar(ctx: Context, left: View?, title: View, right: List<View> = emptyList(), side: Float = SIDE): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setBackgroundColor(PAGE); minimumHeight = Ui.dpi(60f)
        clipChildren = false; clipToPadding = false
        setPadding(Ui.dpi(side), Ui.dpi(10f), Ui.dpi(side), Ui.dpi(10f))
        if (left != null) addView(left, LinearLayout.LayoutParams(Ui.dpi(ROUND), Ui.dpi(ROUND)).apply { rightMargin = Ui.dpi(12f) })
        addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        for (v in right) {
            val p = v.layoutParams
            val w = if (p != null && p.width != 0) p.width else if (v is WalletTicket) -2 else Ui.dpi(ROUND)
            val h = if (p != null && p.height != 0) p.height else Ui.dpi(if (v is WalletTicket) WalletTicket.H else ROUND)
            addView(v, LinearLayout.LayoutParams(w, h).apply { leftMargin = Ui.dpi(8f) })
        }
    }
    /** a sub-page's top: round Back + title */
    fun bar(ctx: Context, title: String, right: List<View> = emptyList(), onBack: () -> Unit): LinearLayout = bar(ctx, back(ctx, "Back", onBack), title(ctx, title), right)

    /** the top of a page of the bar: its purple sign (like Open Chat's), its name, its buttons, the wallet ticket */
    fun tabBar(ctx: Context, sign: View, name: String, right: List<View>): LinearLayout = bar(ctx, sign, title(ctx, name, 24f), right)

    /**
     * A page's sign: its bar icon in white on the purple rounded square — the shape and the purple of Open Chat's own
     * sign (his pick 1 of 22 Dec 2026), so the bar's pages open with the same mark.
     */
    @SuppressLint("ViewConstructor")
    class Sign(ctx: Context, private val icon: Drawable) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PRI }
        private val r = RectF()
        init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
        override fun onDraw(c: Canvas) {
            val s = minOf(width, height).toFloat()
            r.set(0f, 0f, s, s); c.drawRoundRect(r, s * .32f, s * .32f, p)
            val g = (s * .56f).toInt(); val o = ((s - g) / 2f).toInt()
            icon.setBounds(o, o, o + g, o + g); icon.draw(c)
        }
    }

    /** the grabber at the top of a pop-up from below */
    fun grabber(ctx: Context): View = View(ctx).apply { background = Tf.box(TINT2, 2f) }
    fun grabberLp(bottom: Float = 14f) = LinearLayout.LayoutParams(Ui.dpi(40f), Ui.dpi(4f)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = Ui.dpi(bottom) }

    /** the head of a pop-up from below: title (+ a small line) at the left, the round X at the right */
    fun sheetHead(ctx: Context, title: CharSequence, sub: CharSequence? = null, onClose: (() -> Unit)?): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.TOP
        val t = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = Ui.dpi(ROUND) }
        t.addView(title(ctx, title, 20f).apply { maxLines = 2 })
        if (!sub.isNullOrEmpty()) t.addView(Tf.t(ctx, sub, 13.5f, SUB, false).lineH(18f), LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(3f) })
        addView(t, LinearLayout.LayoutParams(0, -2, 1f).apply { rightMargin = Ui.dpi(12f) })
        if (onClose != null) addView(x(ctx, "Close", onClose), LinearLayout.LayoutParams(Ui.dpi(ROUND), Ui.dpi(ROUND)))
    }

    /** a button: [kind] main · second · soft · danger · black */
    fun btn(ctx: Context, label: CharSequence, kind: String = "main", icon: Drawable? = null, size: Float = 16f, onClick: (() -> Unit)? = null): TextView =
        Tf.t(ctx, label, size, btnInk(kind)).apply {
            gravity = Gravity.CENTER; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            background = btnBg(kind)
            setPadding(Ui.dpi(16f), 0, Ui.dpi(16f), 0)
            if (icon != null) inlineIcon(icon, 8f)
            if (onClick != null) setOnClickListener { onClick() }
            Ui.pressable(this, .97f)
        }
    /** the quiet choice under a main button: "Not now", "Cancel", "Skip" */
    fun textBtn(ctx: Context, label: CharSequence, onClick: () -> Unit): TextView = Tf.t(ctx, label, 15f, SUB).apply {
        gravity = Gravity.CENTER; setOnClickListener { onClick() }; Ui.pressable(this, .97f)
    }

    /**
     * The small pop-up in the middle of the screen ("Not enough coins", "Log out?" …): [top] (a picture or a round icon),
     * title, words, [body] (a box to type in, a list), then its one or two [buttons] side by side ([btn]: the quiet one
     * first, the main one last).
     */
    fun dialogCard(ctx: Context, title: CharSequence, text: CharSequence?, buttons: List<View>, top: View? = null, body: View? = null): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
        background = dialogBg(); isClickable = true
        setPadding(Ui.dpi(18f), Ui.dpi(22f), Ui.dpi(18f), Ui.dpi(18f))
        if (top != null) addView(top, ((top.layoutParams as? LinearLayout.LayoutParams) ?: LinearLayout.LayoutParams(-2, -2)).apply { bottomMargin = Ui.dpi(12f) })
        addView(title(ctx, title, 20f).apply { gravity = Gravity.CENTER; maxLines = 3 }, LinearLayout.LayoutParams(-1, -2))
        if (!text.isNullOrEmpty()) addView(Tf.t(ctx, text, 14.5f, SUB, false).lineH(20f).apply { gravity = Gravity.CENTER; tag = "words" }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(8f) })
        if (body != null) addView(body, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(14f) })
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        buttons.forEachIndexed { i, b -> row.addView(b, LinearLayout.LayoutParams(0, Ui.dpi(48f), 1f).apply { if (i > 0) leftMargin = Ui.dpi(10f) }) }
        if (buttons.isNotEmpty()) addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(18f) })
    }
    /** the icon over a pop-up's title: a light round place with the icon in it */
    fun dialogIcon(ctx: Context, icon: Drawable, bg: Int = TINT, size: Float = 56f): FrameLayout = FrameLayout(ctx).apply {
        background = Tf.circle(bg)
        addView(ImageView(ctx).apply { setImageDrawable(icon) }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        layoutParams = LinearLayout.LayoutParams(Ui.dpi(size), Ui.dpi(size))
    }

    /**
     * A pop-up from below that asks one thing ("Voice Check needed", "Turn on notifications" …): [top] (a [dialogIcon] or
     * a picture), title, words, [extra] (small chips, a list), the main [button], and the [quiet] choice under it.
     */
    fun ask(ctx: Context, top: View?, title: CharSequence, text: CharSequence?, button: View, quiet: View? = null, extra: View? = null): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
        if (top != null) addView(top, ((top.layoutParams as? LinearLayout.LayoutParams) ?: LinearLayout.LayoutParams(-2, -2)).apply { topMargin = Ui.dpi(8f); bottomMargin = Ui.dpi(14f) })
        addView(title(ctx, title, 22f).apply { gravity = Gravity.CENTER; maxLines = 3 }, LinearLayout.LayoutParams(-1, -2))
        if (!text.isNullOrEmpty()) addView(Tf.t(ctx, text, 15f, SUB, false).lineH(21.5f).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(8f) })
        if (extra != null) addView(extra, ((extra.layoutParams as? LinearLayout.LayoutParams) ?: LinearLayout.LayoutParams(-2, -2)).apply { topMargin = Ui.dpi(16f) })
        addView(button, LinearLayout.LayoutParams(-1, Ui.dpi(BTN)).apply { topMargin = Ui.dpi(20f) })
        if (quiet != null) addView(quiet, LinearLayout.LayoutParams(-1, Ui.dpi(46f)).apply { topMargin = Ui.dpi(4f) })
    }

    /**
     * One choice in a pop-up's list (the ⋮ of a page, a long press on a message): a line [icon] in the row's own colour,
     * the words, and a small line under them when it needs one. Red for Block, Delete, Leave, Report.
     */
    fun menuRow(ctx: Context, icon: ((Int) -> Drawable)?, label: CharSequence, sub: CharSequence? = null, danger: Boolean = false, onClick: () -> Unit): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        minimumHeight = Ui.dpi(if (sub.isNullOrEmpty()) 52f else 60f)
        setPadding(Ui.dpi(4f), Ui.dpi(6f), Ui.dpi(4f), Ui.dpi(6f))
        if (icon != null) addView(ImageView(ctx).apply { setImageDrawable(icon(if (danger) RED else PRI)); scaleType = ImageView.ScaleType.CENTER },
            LinearLayout.LayoutParams(Ui.dpi(24f), Ui.dpi(24f)).apply { rightMargin = Ui.dpi(14f) })
        val t = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        t.addView(Tf.t(ctx, label, 16f, if (danger) RED else INK))
        if (!sub.isNullOrEmpty()) t.addView(Tf.t(ctx, sub, 13f, SUB, false).lineH(17f), LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(2f) })
        addView(t, LinearLayout.LayoutParams(0, -2, 1f))
        contentDescription = label
        setOnClickListener { onClick() }
        Ui.pressable(this, .98f)
    }

    /** a chip to pick (Popular · Sweet …, a report's reasons): picked = light purple with a purple edge */
    fun paintChip(t: TextView, on: Boolean) {
        t.background = if (on) Tf.box(TINT, 999f, 1.5f, PRI) else Tf.box(Color.WHITE, 999f, 1.5f, EDGE)
        t.setTextColor(if (on) DEEP else INK)
    }

    /** a row that shows a tap with a soft shade (lists) */
    fun rowTouch(fill: Int = Color.WHITE): Drawable = RippleDrawable(ColorStateList.valueOf(Color.argb(22, 60, 40, 160)),
        GradientDrawable().apply { setColor(fill) }, GradientDrawable().apply { setColor(Color.WHITE) })
}

/**
 * The one switch between two or three lists (All · Unread, Coins · Reconnect, Followers · Following, Live Dance · Live ·
 * Singing …): a light purple pill, the open one a white pill with purple words. [onPick] is asked on every tap.
 */
@SuppressLint("ViewConstructor")
class OneSeg(ctx: Context, labels: List<CharSequence>, private var on: Int = 0, private val textSize: Float = 14.5f, private val onPick: (Int) -> Unit) : LinearLayout(ctx) {
    private val tabs = ArrayList<TextView>()
    init {
        orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        background = Tf.box(One.TINT, 999f)
        setPadding(Ui.dpi(4f), Ui.dpi(4f), Ui.dpi(4f), Ui.dpi(4f))
        labels.forEachIndexed { i, s ->
            val t = Tf.t(ctx, s, textSize, One.SUB).apply {
                gravity = Gravity.CENTER; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(Ui.dpi(6f), 0, Ui.dpi(6f), 0)
                setOnClickListener { onPick(i) }
                Ui.noPress(this)
            }
            tabs.add(t)
            addView(t, LayoutParams(0, -1, 1f))
        }
        paint()
    }
    fun tab(i: Int): TextView = tabs[i]
    fun set(i: Int) { if (i == on) return; on = i; paint() }
    fun label(i: Int, s: CharSequence) { if (tabs[i].text.toString() != s.toString()) tabs[i].text = s }
    private fun paint() {
        tabs.forEachIndexed { i, t ->
            val me = i == on
            t.background = if (me) Tf.box(Color.WHITE, 999f) else null
            t.setTextColor(if (me) One.PRI else One.SUB)
            t.isSelected = me
        }
    }
    companion object { const val H = 46f }
}

/**
 * The small pop-up as a window of its own ([One.dialogCard]), for what is not on a page: the app's update, a permission
 * the phone must give, the memory game. (They were the phone's own grey boxes.) [buttons] gets the function that closes it.
 */
class OneDialog(ctx: Context, title: CharSequence, text: CharSequence? = null, body: View? = null, closable: Boolean = true,
                onClosed: () -> Unit = {}, buttons: (() -> Unit) -> List<View> = { emptyList() }) {
    private val d = android.app.Dialog(ctx)
    private val card: LinearLayout
    init {
        d.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        card = One.dialogCard(ctx, title, text, buttons { close() }, body = body)
        d.setContentView(card)
        d.setCancelable(closable); d.setCanceledOnTouchOutside(closable)
        d.setOnDismissListener { onClosed() }
        d.window?.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
            setDimAmount(.5f)
            setLayout(minOf(Ui.dpi(340f), ctx.resources.displayMetrics.widthPixels - Ui.dpi(48f)), android.view.WindowManager.LayoutParams.WRAP_CONTENT)
        }
    }
    fun show(): OneDialog { try { d.show() } catch (e: Exception) { /* the screen is closing */ }; return this }
    /** other words in the open box ("Downloading… 40%") */
    fun words(s: CharSequence) { card.findViewWithTag<TextView>("words")?.text = s }
    fun close() { try { d.dismiss() } catch (e: Exception) { /* gone already */ } }
}

/** the app's short message ([TfToast]) from a place that has no page of its own (the update, the admin's approval) */
object OneToast {
    private var on: Pair<java.lang.ref.WeakReference<FrameLayout>, TfToast>? = null
    fun show(ctx: Context, text: String, bad: Boolean = false, ms: Long = 3200) {
        var c: Context? = ctx
        while (c is android.content.ContextWrapper && c !is android.app.Activity) c = c.baseContext
        val act = c as? android.app.Activity ?: return
        if (act.isFinishing || act.isDestroyed) return
        val root = act.findViewById<View>(android.R.id.content) as? FrameLayout ?: return
        val t = on?.takeIf { it.first.get() === root }?.second ?: TfToast(root).also { on = java.lang.ref.WeakReference(root) to it }
        t.show(text, bad = bad, bottomPx = Ui.dpi(110f), ms = ms)
    }
}
