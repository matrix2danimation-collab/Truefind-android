package app.truefind.android.login

import app.truefind.android.One
import app.truefind.android.withSavedCanvas

import app.truefind.android.showLabel
import app.truefind.android.R

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.animation.PathInterpolator
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import app.truefind.android.Compat
import app.truefind.android.TfLoader
import app.truefind.android.T36
import androidx.core.graphics.toColorInt
import app.truefind.android.Ui
import org.json.JSONObject
import kotlin.math.sqrt

/** a plain text box for the Welcome screens: no line of its own (the row around it draws the box) */
@SuppressLint("ViewConstructor")
internal class WInput(ctx: Context, size: Float, hint: String, color: Int = LK.ink, hintColor: Int = LK.ph) : EditText(ctx) {
    var onText: ((String) -> Unit)? = null
    private var setting = false
    init {
        background = null
        setPadding(0, 0, 0, 0)
        setTextSize(TypedValue.COMPLEX_UNIT_PX, Ui.dp(size))
        typeface = Ui.regular
        setTextColor(color); setHintTextColor(hintColor)
        this.hint = hint
        includeFontPadding = false
        isSingleLine = true; maxLines = 1
        gravity = Gravity.CENTER_VERTICAL or Gravity.START
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { if (!setting) onText?.invoke(s?.toString().orEmpty()) }
        })
    }
    /** sets the text (keeping the cursor at the end) without telling [onText] */
    fun put(v: String) { if (text?.toString() == v) return; setting = true; setText(v); setSelection(v.length); setting = false }
    val value: String get() = text?.toString().orEmpty()
}

/** BootScreen: the soft white-to-lilac page with the big blue spinner. */
internal class BootStep(ctx: Context) : WelcomeStep(ctx) {
    init {
        setBackgroundColor(T36.BG)
        addView(TfLoader(ctx, 34f), LayoutParams(Ui.dpi(34f), Ui.dpi(34f), Gravity.CENTER))
    }
}

// ═══════════════════════════════════ 2. LOGIN — the number, then the code (one page, two looks) ═══════════════════════════════════
@SuppressLint("ViewConstructor")
internal class PhoneStep(ctx: Context, private val page: WelcomePage, initialVerify: Boolean = false) : WelcomeStep(ctx) {
    private companion object { const val ARROW = """<path d="M5 12h14"/><path d="m12 5 7 7-7 7"/>""" }
    private val main = Handler(Looper.getMainLooper())
    private var sent = initialVerify
    private var busy = false
    private var passed = false
    private var alive = true
    private var live = false
    private var error = ""
    private val number = LK.row(ctx)
    private val input = WInput(ctx, 19f, "10-digit number", One.INK).apply {
        typeface = Ui.bold
        inputType = InputType.TYPE_CLASS_PHONE
        imeOptions = EditorInfo.IME_ACTION_DONE
        Compat.autofill(this, "phone"); Compat.autofillYes(this)
    }
    private val hidden = WInput(ctx, 16f, "").apply {
        inputType = InputType.TYPE_CLASS_NUMBER
        filters = arrayOf(InputFilter.LengthFilter(WelcomePage.OTP_LENGTH))
        setTextColor(Color.TRANSPARENT); setHintTextColor(Color.TRANSPARENT)
        isCursorVisible = false; alpha = 0.01f
        contentDescription = "6-digit WhatsApp OTP"
        imeOptions = EditorInfo.IME_ACTION_DONE
        Compat.autofill(this, "smsOTPCode")
    }
    private val boxes = OtpBoxes(ctx, WelcomePage.OTP_LENGTH, 64f, 19f, 8f, 27f)
    private val resend = T36.t(ctx, "Resend code", 14.5f, One.PRI, 700)
    /** the number is whole: a green tick at the end of its box */
    private val good = ImageView(ctx).apply { setImageDrawable(WK.ico(WK.CHECK, One.GREEN, 24f)) }
    private val codeNote = T36.t(ctx, "", 14.5f, One.GREEN, 700)
    private val errV = WK.err(ctx)
    private val cta = Cta(ctx, "Send code", 56f)
    private val arrow = LK.lu(ARROW, Color.WHITE, 20f, 2.6f)
    private val tick = object : Runnable {
        override fun run() { if (!alive || !live) return; drawResend(); main.postDelayed(this, 1000L) }
    }
    /** the two halves of the page: the number, then the code (one page, so the keyboard stays up between them) */
    private val first = LK.col(ctx); private val second = LK.col(ctx)
    private val stage = StagePage(ctx, if (initialVerify) StageLook.POINT else StageLook.SEAT, if (initialVerify) 2 else 1, 5, if (initialVerify) codeWords() else numberWords())
    private var asCode = initialVerify
    /** the digits being checked */
    private var code = ""

    private fun numberWords() = StagePage.words(context, "Login with", "your mobile", StagePage.line(context, "We send a 6-digit code on your WhatsApp."), 31f, true, lineW = 166f)
    private fun codeWords(): View {
        val p = page.phone; val n = if (p.length == 10) "${p.substring(0, 5)} ${p.substring(5)}" else p
        val s = android.text.SpannableString("Sent on WhatsApp\nto $n").apply { setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), length - n.length, length, 0) }
        val edit = StagePage.pill(context, LK.icon(context, app.truefind.android.PUi.lu(app.truefind.android.Lu.Pencil, Color.WHITE, 15f, 2.3f), 15f), "Edit") { if (!busy && !passed) toNumber() }
        return StagePage.words(context, "Type the", "code here", StagePage.line(context, s), 31f, true, pill = edit, lineW = 166f)
    }
    init {
        number.setPadding(Ui.dpi(16f), 0, Ui.dpi(14f), 0)
        number.addView(WK.artView(ctx, WK.FLAG, 26f), LK.lp(Ui.dpi(26f), Ui.dpi(26f), r = 9f))
        number.addView(T36.t(ctx, "+91", 18f, One.INK, 700), LK.lp(r = 11f))
        number.addView(View(ctx).apply { setBackgroundColor(T36.LINE) }, LK.lp(Ui.dpi(1.5f), Ui.dpi(26f), r = 12f))
        number.addView(input, LK.lp(0, -1, weight = 1f))
        number.addView(good, LK.lp(Ui.dpi(24f), Ui.dpi(24f), l = 6f))
        first.addView(T36.t(ctx, "Mobile number", 14.5f, One.INK, 700))
        first.addView(number, LK.lp(-1, Ui.dpi(60f), t = 8f))
        val otp = FrameLayout(ctx).apply { LK.noClip(this) }
        otp.addView(boxes, LayoutParams(-1, -1)); otp.addView(hidden, LayoutParams(-1, -1))
        second.addView(otp, LK.lp(-1, Ui.dpi(64f), t = 8f))
        val line = LK.row(ctx)
        line.addView(codeNote, LK.lp(0, -2, weight = 1f)); line.addView(resend, LK.lp(l = 8f))
        second.addView(line, LK.lp(-1, -2, t = 13f))
        val sheet = stage.sheet
        // (one over the other: while the keys go from the number to the code nothing is seen twice)
        val halves = FrameLayout(ctx).apply { LK.noClip(this); addView(first, LayoutParams(-1, -2)); addView(second, LayoutParams(-1, -2)) }
        sheet.addView(halves, LK.lp(-1, -2))
        sheet.addView(errV, WK.errLp())
        sheet.addView(cta, LK.lp(-1, -2, t = 18f))
        sheet.addView(LK.grow(ctx, 12f))
        sheet.addView(Pill36.rules(ctx, page.layer, true), LK.lp(-1, -2))
        stage.keep = cta
        addView(stage, LayoutParams(-1, -1))
        input.put(page.phone)
        input.onText = { raw -> if (busy || passed) input.put(page.phone) else {
            val v = WelcomePage.cleanPhone(raw)
            if (v != raw) input.put(v)
            if (v != page.phone) { sent = false; passed = false; hidden.put(""); page.inlineReset() }
            page.phone = v; error = ""; page.loginNote = ""; draw()
        } }
        input.setOnEditorActionListener { _, _, _ -> submit(); true }
        number.setOnClickListener { if (!busy && !passed) LK.showKeyboard(input) }
        hidden.onText = { v -> if (busy || passed) hidden.put(code) else {
            val d = WelcomePage.onlyDigits(v).take(WelcomePage.OTP_LENGTH)
            if (d != v) hidden.put(d)
            code = d; error = ""; page.verifyNote = ""; draw()
            // all six are in: checked at once, no button needed (owner, 28 Dec 2026: the code page must feel smooth)
            if (d.length == WelcomePage.OTP_LENGTH && sent && !busy) main.postDelayed({ if (alive && sent && !busy && !passed && hidden.value.length == WelcomePage.OTP_LENGTH) submit() }, 160L)
        } }
        hidden.setOnFocusChangeListener { _, _ -> draw() }
        input.setOnFocusChangeListener { _, _ -> draw() }
        hidden.setOnEditorActionListener { _, _, _ -> submit(); true }
        // (owner, 28 Dec 2026: "OTP पर क्लिक नहीं हो रहा": a tap on the boxes always opens the keys)
        boxes.setOnClickListener { if (sent && !busy && !passed) LK.showKeyboard(hidden) }
        resend.setOnClickListener { if (sent && !busy && !passed && left() == 0) send(true) }
        cta.setOnClickListener { submit() }
        draw()
    }
    /** "Edit" and the phone's Back on the code: the number again, ready to be changed */
    private fun toNumber() {
        sent = false; page.inlineReset(); hidden.put(""); error = ""; draw()
        first.visibility = View.VISIBLE; LK.showKeyboard(input)
        input.post { if (alive && live && !sent) LK.showKeyboard(input) }
    }
    private var numberLook = -1
    private fun left() = maxOf(0, WelcomePage.RESEND_SECONDS - ((SystemClock.elapsedRealtime() - page.sentAt) / 1000L).toInt())
    private fun words(v: TextView, t: String) { if (v.text.toString() != t) v.text = t }
    private fun drawResend() {
        val l = left()
        words(resend, if (l > 0) "Resend in ${WelcomePage.pad2(l / 60)}:${WelcomePage.pad2(l % 60)}" else "Resend code")
        resend.setTextColor(if (l > 0) One.SUB else One.PRI)
        resend.isEnabled = sent && l == 0 && !busy && !passed
    }
    private fun draw() {
        if (!alive) return
        if (sent != asCode) {
            asCode = sent
            stage.turn(if (sent) StageLook.POINT else StageLook.SEAT, if (sent) 2 else 1, 5, if (sent) codeWords() else numberWords(), live)
        }
        // (the half that comes is there before the other one goes: the keyboard never loses its field in between)
        if (sent) { second.visibility = View.VISIBLE; if (!input.hasFocus()) first.visibility = View.GONE } else { first.visibility = View.VISIBLE; if (!hidden.hasFocus()) second.visibility = View.GONE }
        first.alpha = if (sent) 0f else 1f; second.alpha = if (sent) 1f else 0f
        words(codeNote, if (page.alreadySent) "✓ Use the code already sent" else "✓ Code sent on WhatsApp")
        val bad = error.isNotEmpty() && !sent
        val look = if (bad) 2 else if (input.hasFocus()) 1 else 0
        if (look != numberLook) { numberLook = look; number.background = StageBox(look, 20f) }
        good.visibility = if (WelcomePage.validPhone(page.phone)) View.VISIBLE else View.GONE
        // (a field switched off while the server answers takes the keyboard down with it: they stay on and only refuse the keys)
        // (and only once the number has taken the keys over: switched off while it still has them, it closes them)
        if (sent || !hidden.hasFocus()) hidden.isEnabled = sent
        boxes.set(hidden.value, hidden.hasFocus() && sent, error.isNotEmpty() && sent, passed)
        val msg = error.ifEmpty { page.verifyNote.ifEmpty { page.loginNote } }
        words(errV, msg); errV.visibility = if (msg.isEmpty()) View.GONE else View.VISIBLE
        cta.setLabel(if (sent) "Verify" else "Send code"); cta.sign(if (sent) null else arrow)
        cta.off = if (sent) hidden.value.length != WelcomePage.OTP_LENGTH && !passed else false
        cta.busy = busy; drawResend()
    }
    private fun send(force: Boolean) {
        if (!WelcomePage.validPhone(page.phone)) { error = "Please enter a valid 10-digit mobile number."; draw(); return }
        busy = true; error = ""; draw()
        val done: (String) -> Unit = { err ->
            if (alive) {
                busy = false
                if (err.isEmpty()) { sent = true; page.inlineSent(); hidden.put(""); draw(); toCode() }
                else { error = err; draw() }
            }
        }
        if (!force && page.otpPhone == page.phone && page.sentAt > 0 && left() > 0) done("") else page.sendOtp(done)
    }
    /** the code half takes the keys over, then the number half goes */
    private fun toCode() { second.post { if (alive && sent) { hidden.isEnabled = true; LK.showKeyboard(hidden); first.visibility = View.GONE } } }
    private fun submit() {
        if (busy || !alive) return
        if (!sent) { send(false); return }
        if (hidden.value.length != WelcomePage.OTP_LENGTH) { error = "Please enter the 6-digit code."; draw(); return }
        busy = true; error = ""; page.verifyNote = ""; draw()
        val next = { passed = true; page.afterVerify { busy = false; draw() } }
        if (passed) next() else page.checkOtp(hidden.value) { err ->
            if (!alive) return@checkOtp
            if (err == "") next() else if (err != null) {
                // a wrong code: the boxes shake, empty themselves and are ready for the right one
                busy = false; error = err; hidden.put(""); draw(); boxes.shake(); LK.showKeyboard(hidden)
            }
        }
    }
    override fun setLive(v: Boolean) {
        if (v) { page.wakeSender(); StageArt.warm(context, "girlpoint", "pair") }
        live = v; stage.live(v); main.removeCallbacks(tick); if (v) main.post(tick) else { LK.hideKeyboard(hidden); boxes.stop() }
    }
    override fun appVisible(v: Boolean) { stage.live(v && live); main.removeCallbacks(tick); if (v && live) main.post(tick) }
    override fun onBack(): Boolean {
        if (busy || passed) return true
        if (!sent) return false
        toNumber(); return true
    }
    override fun dispose() { stage.live(false); alive = false; live = false; main.removeCallbacksAndMessages(null); boxes.stop() }
    override fun refresh() = draw()
    override fun preview(variant: String, open: String) {
        if (variant.contains("filled")) { page.phone = page.phone.ifEmpty { "9876543210" }; input.put(page.phone) }
        if (variant.startsWith("verify")) { sent = true; if (variant.contains("typing")) hidden.put("482") }
        if (variant.contains("resend")) page.sentAt = SystemClock.elapsedRealtime() - WelcomePage.RESEND_SECONDS * 1000L
        if (variant.contains("error")) error = if (sent) "Wrong OTP. Please check and try again." else "Please enter a valid 10-digit mobile number."
        draw()
        if (open == "rules") InfoSheet.open(page.layer, "rules")
        if (open == "privacy") InfoSheet.open(page.layer, "privacy")
    }
}

/** a 1 px line along the top (border-top) */
internal class TopLine(private val color: Int) : android.graphics.drawable.Drawable() {
    private val p = Paint().apply { this.color = this@TopLine.color }
    override fun draw(c: Canvas) { val b = bounds; c.drawRect(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.top + Ui.dp(1f), p) }
    override fun setAlpha(alpha: Int) { p.alpha = alpha }
    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}

/** The OTP boxes (.tfo-box): filled, active (purple ring + blinking caret) and bad (red) states. */
@SuppressLint("ViewConstructor")
internal class OtpBoxes(ctx: Context, private val n: Int, private val hDp: Float, private val rDp: Float, private val gapDp: Float, private val sizeDp: Float) : View(ctx) {
    private var code = ""
    private var focused = false
    private var bad = false
    private var caretOn = true
    private val main = Handler(Looper.getMainLooper())
    private val blink = object : Runnable { override fun run() { caretOn = !caretOn; invalidate(); main.postDelayed(this, 500) } }
    private val tp = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Ui.black; textSize = Ui.dp(sizeDp / T36.SCALE); color = T36.INK; textAlign = Paint.Align.CENTER }
    private val fills = HashMap<String, CssBox>()
    init { isClickable = true }
    /** when each digit came in: it pops up softly in its box (owner, 28 Dec 2026: the code page must feel smooth) */
    private val cameAt = LongArray(n)
    private var good = false
    fun set(code: String, focused: Boolean, bad: Boolean, good: Boolean = false) {
        val now = SystemClock.uptimeMillis()
        for (i in 0 until n) { val c = code.getOrNull(i); if (c != null && c != this.code.getOrNull(i)) cameAt[i] = now }
        this.code = code; this.focused = focused; this.bad = bad; this.good = good
        main.removeCallbacks(blink)
        if (focused) { caretOn = true; main.postDelayed(blink, 500) }
        invalidate()
    }
    /** a wrong code: the row shakes once */
    fun shake() {
        if (app.truefind.android.Lite.reducedMotion) return
        android.animation.ObjectAnimator.ofFloat(this, "translationX", 0f, Ui.dp(9f), -Ui.dp(8f), Ui.dp(6f), -Ui.dp(4f), Ui.dp(2f), 0f).setDuration(360L).start()
    }
    fun stop() { main.removeCallbacks(blink) }
    override fun onDetachedFromWindow() { stop(); super.onDetachedFromWindow() }
    private fun box(kind: String): CssBox = fills.getOrPut(kind) {
        when (kind) {
            "active" -> CssBox(Color.WHITE, rDp, 2f, One.PRI, shadows = listOf(Sh(0f, 0f, 0f, 4.5f, Color.argb(34, 108, 75, 255))))
            "filled" -> CssBox(One.TINT, rDp, 2f, One.PRI)
            "good" -> CssBox(One.GREEN_BG, rDp, 2f, One.GREEN)
            "activeBad", "filledBad", "bad" -> CssBox(Color.WHITE, rDp, 2f, One.RED)
            else -> CssBox(Color.WHITE, rDp, 2f, LINE)
        }
    }
    /** a little darker than a card's edge: the empty boxes could hardly be seen (owner, 28 Dec 2026) */
    private val LINE = "#CFC3FF".toColorInt()
    private val layerPaint = Paint()
    /** .55 → a little over 1 → 1 */
    private fun pop(t: Float): Float { val u = t - 1f; return .55f + .45f * (1f + 2.7f * u * u * u + 1.7f * u * u) }
    override fun onDraw(c: Canvas) {
        val gap = Ui.dp(gapDp)
        val w = (width - gap * (n - 1)) / n
        val h = height.toFloat()
        for (i in 0 until n) {
            val l = i * (w + gap)
            val ch = code.getOrNull(i)?.toString() ?: ""
            val active = focused && (i == code.length || (i == n - 1 && code.length == n))
            val kind = when {
                good -> "good"
                active -> if (bad) "activeBad" else "active"
                ch.isNotEmpty() -> if (bad) "filledBad" else "filled"
                bad -> "bad"
                else -> "idle"
            }
            val d = box(kind)
            d.setBounds(l.toInt(), 0, (l + w).toInt(), h.toInt())
            d.draw(c)
            if (ch.isNotEmpty()) {
                val fm = tp.fontMetrics
                val t = ((SystemClock.uptimeMillis() - cameAt[i]) / 170f).coerceIn(0f, 1f)
                val k = if (app.truefind.android.Lite.reducedMotion) 1f else pop(t)
                c.save(); c.scale(k, k, l + w / 2f, h / 2f)
                c.drawText(ch, l + w / 2f, h / 2f - (fm.ascent + fm.descent) / 2f, tp)
                c.restore()
                if (t < 1f) postInvalidateOnAnimation()
            } else if (active && caretOn) {
                val p = layerPaint.apply { color = T36.PRI; isAntiAlias = true }
                c.drawRoundRect(l + w / 2f - Ui.dp(1f), h / 2f - Ui.dp(14f), l + w / 2f + Ui.dp(1.2f), h / 2f + Ui.dp(14f), Ui.dp(2f), Ui.dp(2f), p)
            }
        }
    }
}

// ═══════════════════════════════════ 3. MALE / FEMALE ═══════════════════════════════════
@SuppressLint("ViewConstructor")
internal class GenderStep(ctx: Context, private val page: WelcomePage) : WelcomeStep(ctx) {
    private val cards = LinkedHashMap<String, GenderCard>()
    private val cta = Cta(ctx, "Continue", 56f).sign(LK.lu("""<path d="M5 12h14"/><path d="m12 5 7 7-7 7"/>""", Color.WHITE, 20f, 2.6f))
    private val stage = StagePage(ctx, StageLook.PAIR, 3, 5, StagePage.words(ctx, "You", "are…", StagePage.line(ctx, "Tap one. It cannot be changed later.").apply { gravity = Gravity.CENTER_HORIZONTAL }, 33f, false, center = true), wide = true, centred = true)
    init {
        val row = LK.row(ctx)
        for (v in listOf("male", "female")) {
            val card = GenderCard(ctx, v == "male"); cards[v] = card
            LK.click(card, 0.97f) { if (page.gender != v) { page.gender = v; draw(true); warm() } }
            row.addView(card, LK.lp(0, Ui.dpi(146f), weight = 1f, r = if (v == "male") 14f else 0f))
        }
        stage.sheet.addView(row, LK.lp(-1, -2))
        val note = LK.row(ctx).apply { background = app.truefind.android.Tf.box(One.TINT, 20f); setPadding(Ui.dpi(16f), Ui.dpi(13f), Ui.dpi(16f), Ui.dpi(13f)) }
        note.addView(WK.icoView(ctx, Art36.icon("mic", 2.2f), One.DEEP, 22f), LK.lp(Ui.dpi(22f), Ui.dpi(22f), r = 12f))
        note.addView(T36.t(ctx, "Next for girls: read one short line aloud. It keeps True Find safe.", 14.5f, One.SUB, 400, 1.4f), LK.lp(0, -2, weight = 1f))
        stage.sheet.addView(note, LK.lp(-1, -2, t = 18f))
        stage.sheet.addView(LK.grow(ctx, 16f))
        cta.setOnClickListener { if (page.gender == "male" || page.gender == "female") page.afterGender() }
        stage.sheet.addView(cta, LK.lp(-1, -2))
        addView(stage, LayoutParams(-1, -1))
        draw(false)
    }
    /** the next page's avatar is read while this one is looked at */
    private fun warm() = StageArt.warm(context, if (page.gender == "male") "boycard" else "mic")
    private fun draw(move: Boolean) { for ((v, c) in cards) c.setOn(page.gender == v, move); cta.off = page.gender.isEmpty() }
    override fun setLive(v: Boolean) { stage.live(v); if (v && page.gender.isNotEmpty()) warm() }
    override fun appVisible(v: Boolean) = stage.live(v)
    override fun dispose() = stage.live(false)
    override fun preview(variant: String, open: String) {
        if (variant.contains("female")) { page.gender = "female"; draw(true) } else if (variant.contains("male")) { page.gender = "male"; draw(true) }
    }
}

// ═══════════════════════════════════ 5. MAKE YOUR PROFILE ═══════════════════════════════════
@SuppressLint("ViewConstructor")
internal class ProfileStep(ctx: Context, private val page: WelcomePage) : WelcomeStep(ctx) {
    private val touched = HashSet<String>()
    private val girl = page.gender == "female"
    private val nameIn = WInput(ctx, 17f, "Your name", One.INK).apply {
        typeface = Ui.bold
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS or InputType.TYPE_TEXT_VARIATION_PERSON_NAME
        filters = arrayOf(InputFilter.LengthFilter(40))
        Compat.autofill(this, "name")
        imeOptions = EditorInfo.IME_ACTION_NEXT
    }
    private val dobIn = WInput(ctx, 17f, "DD/MM/YYYY", One.INK).apply { typeface = Ui.bold; inputType = InputType.TYPE_CLASS_NUMBER; imeOptions = EditorInfo.IME_ACTION_DONE }
    private val bioIn = WInput(ctx, 16f, "A few words (you can skip this)", One.INK).apply {
        isSingleLine = false
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        minLines = 1; maxLines = 3
        filters = arrayOf(InputFilter.LengthFilter(200))
    }
    private val nameBox = StageField(ctx, "Full name", nameIn)
    private val dobBox = StageField(ctx, "Date of birth", dobIn, WK.icoView(ctx, Art36.icon("calendar", 2f), One.SUB, 21f))
    private val bioBox = StageField(ctx, "About you", bioIn)
    private val nameErr = WK.err(ctx); private val dobErr = WK.err(ctx)
    private val alert = LK.row(ctx, Gravity.TOP)
    private val cta = Cta(ctx, "Create profile", 56f).sign(LK.lu("""<path d="M5 12h14"/><path d="m12 5 7 7-7 7"/>""", Color.WHITE, 20f, 2.6f))
    private val card = StageCard(ctx)
    /** on the "My avatar" button: a small face sign, then the face that was picked */
    private val face = ImageView(ctx).apply {
        layoutParams = LinearLayout.LayoutParams(Ui.dpi(26f), Ui.dpi(26f)); scaleType = ImageView.ScaleType.CENTER_CROP
        outlineProvider = object : android.view.ViewOutlineProvider() { override fun getOutline(v: View, o: android.graphics.Outline) { o.setOval(0, 0, v.width, v.height) } }
        clipToOutline = true
    }
    private var shownFace: String? = null
    private val stage = StagePage(ctx, if (girl) StageLook.GIRL_CARD else StageLook.BOY_CARD, if (girl) 5 else 4, if (girl) 5 else 4,
        StagePage.words(ctx, "Make your", "profile", StagePage.line(ctx, "Your name comes on the card as you type."), 30f, true, pill = StagePage.pill(ctx, face, "My avatar") { chooseAvatar() }.apply { setPadding(Ui.dpi(6f), 0, Ui.dpi(15f), 0) }, lineW = 140f))
    private var choosingLocation = false

    init {
        stage.onArt(card, if (girl) StageLook.GIRL_NAME else StageLook.BOY_NAME)
        val s = stage.sheet
        s.addView(nameBox, LK.lp(-1, -2)); s.addView(nameErr, WK.errLp())
        s.addView(dobBox, LK.lp(-1, -2, t = 11f)); s.addView(dobErr, WK.errLp())
        s.addView(bioBox, LK.lp(-1, -2, t = 11f))
        alert.setPadding(Ui.dpi(14f), Ui.dpi(11f), Ui.dpi(14f), Ui.dpi(11f))
        s.addView(alert, LK.lp(-1, -2, t = 12f))
        s.addView(LK.grow(ctx, 16f))
        s.addView(cta, LK.lp(-1, -2))
        addView(stage, LayoutParams(-1, -1))

        nameIn.put(page.fName); dobIn.put(page.fDob); bioIn.put(page.fBio)
        bioIn.onText = { page.fBio = it.take(200) }
        bioIn.setOnFocusChangeListener { _, _ -> draw() }
        nameIn.onText = { v -> page.fName = v; draw() }
        nameIn.setOnFocusChangeListener { _, f -> if (!f) { val t = page.fName.replace(Regex("[\\s\\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF]+"), " ").trim(); page.fName = t; nameIn.put(t); if (t.isNotEmpty()) touched.add("name") }; draw() }
        dobIn.onText = { v -> val m = WelcomePage.maskDob(v); if (m != v) dobIn.put(m); page.fDob = m; draw() }
        dobIn.setOnFocusChangeListener { _, f -> if (!f && page.fDob.isNotEmpty()) touched.add("dob"); draw() }
        dobIn.setOnEditorActionListener { _, _, _ -> LK.hideKeyboard(dobIn); false }
        // (a tappable box would take the focus itself when the keyboard's "next" is pressed: only the field in it may)
        for ((b, i) in listOf(nameBox to nameIn, dobBox to dobIn, bioBox to bioIn)) { b.setOnClickListener { LK.showKeyboard(i) }; b.isFocusable = false }
        nameIn.setOnEditorActionListener { _, _, _ -> LK.showKeyboard(dobIn); true }
        cta.setOnClickListener { save() }
        draw()
    }

    /** the same avatar page as in the app (owner, 29 Dec 2026): a ready face or an own one; it is kept with the profile */
    private fun chooseAvatar() {
        if (page.profileBusy) return
        LK.hideKeyboard(this)
        var close: () -> Unit = {}
        val maker = app.truefind.android.AvatarPage(context, page.fAvatar.ifEmpty { null }, page.gender == "female", { close() }) { name, done -> page.fAvatar = name; draw(); done(null) }
        val panel = FrameLayout(context).apply { addView(maker, FrameLayout.LayoutParams(-1, page.layer.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels)) }
        close = page.layer.sheet(panel, maxFrac = 1f)
    }

    private val cities: List<String> get() = Places.WELCOME[page.fState] ?: emptyList()

    private fun pickState() {
        LK.hideKeyboard(this)
        PickerSheet.open(page.layer, "Select State", "${Places.WELCOME.size} states & union territories", "Search state", Places.WELCOME.keys.toList(), page.fState) { s ->
            if (s != page.fState) page.fCity = ""
            page.fState = s; touched.add("state"); draw()
            if (choosingLocation) { if (page.fCity.isEmpty()) postDelayed({ openCity() }, 260L) else { choosingLocation = false; save() } }
        }
    }
    private fun openCity() {
        LK.hideKeyboard(this)
        if (page.fState.isEmpty()) { touched.add("city"); draw(); pickState(); return }
        PickerSheet.open(page.layer, "Select City", "${cities.size} districts in ${page.fState}", "Search city / district", cities, page.fCity) { c ->
            page.fCity = c; touched.add("city"); draw()
            if (choosingLocation) { choosingLocation = false; postDelayed({ save() }, 260L) }
        }
    }

    private fun draw() {
        val nameErrT = WelcomePage.checkName(page.fName)
        val dob = WelcomePage.checkDob(page.fDob)
        val showName = if (touched.contains("name")) nameErrT else ""
        val showDob = if ((touched.contains("dob") || page.fDob.length == 10) && !dob.ok) dob.error else ""
        nameBox.look(nameIn.hasFocus(), showName.isNotEmpty()); dobBox.look(dobIn.hasFocus(), showDob.isNotEmpty()); bioBox.look(bioIn.hasFocus(), false)
        for ((v, t) in listOf(nameErr to showName, dobErr to showDob)) { if (v.text.toString() != t) v.text = t; v.visibility = if (t.isNotEmpty()) View.VISIBLE else View.GONE }
        val sex = if (girl) "Female" else "Male"
        card.set(page.fName.trim(), if (dob.ok) "${dob.age} · $sex" else sex)
        if (shownFace != page.fAvatar) {
            shownFace = page.fAvatar
            if (page.fAvatar.isEmpty()) { face.background = null; face.setImageDrawable(android.graphics.drawable.InsetDrawable(LK.lu(app.truefind.android.EtIcon.Smile, Color.WHITE, 20f, 2.2f), Ui.dpi(3f))) }
            else { face.background = app.truefind.android.Tf.circle(Color.WHITE); face.setImageBitmap(app.truefind.android.TrueFindArt.originalDetail(app.truefind.android.TrueFindArt.path(page.fAvatar))) }
        }
        // the message box
        alert.removeAllViews()
        if (page.profileMsg.isNotEmpty()) {
            val bad = page.profileMsgType == "error"
            alert.visibility = View.VISIBLE
            alert.background = CssBox(if (bad) One.RED_BG else One.TINT, 14f)
            alert.addView(WK.icoView(context, WK.INFO, if (bad) LK.err else LK.purple, 15f), LK.lp(Ui.dpi(15f), Ui.dpi(15f), t = 1.5f, r = 9f))
            alert.addView(T36.t(context, page.profileMsg, 13f, if (bad) One.RED else One.INK, 400, 1.4f), LK.lp(0, -2, weight = 1f))
        } else alert.visibility = View.GONE
        cta.busy = page.profileBusy
    }

    private fun save() {
        touched.addAll(listOf("name", "dob", "state", "city"))
        page.profileMsg = ""; page.profileMsgType = ""
        val dob = WelcomePage.checkDob(page.fDob)
        val ready = WelcomePage.checkName(page.fName).isEmpty() && dob.ok
        draw()
        if (!ready || page.profileBusy) return
        if (page.fState.isEmpty() || page.fCity.isEmpty()) { choosingLocation = true; if (page.fState.isEmpty()) pickState() else openCity(); return }
        if (page.gender != "male" && page.gender != "female") { page.go("gender", -1); return }
        LK.hideKeyboard(this)
        val payload = JSONObject().put("full_name", page.fName.trim().replace(Regex("[\\s\\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF]+"), " ")).put("date_of_birth", dob.iso)
            .put("gender", page.gender).put("state", page.fState).put("city", page.fCity).put("phone", page.phone)
        page.saveFromForm(payload)
    }

    override fun setLive(v: Boolean) = stage.live(v)
    override fun refresh() = draw()
    override fun preview(variant: String, open: String) {
        when {
            variant.contains("filled") -> { page.fName = "Aarav Sharma"; page.fDob = "14/08/1999"; page.fState = "Haryana"; page.fCity = "Rohtak"; nameIn.put(page.fName); dobIn.put(page.fDob); draw() }
            variant.contains("errors") -> { page.fName = "A"; page.fDob = "31/02/2010"; nameIn.put("A"); dobIn.put(page.fDob); save() }
            variant.contains("fail") -> { page.fName = "Aarav Sharma"; page.fDob = "14/08/1999"; page.fState = "Haryana"; page.fCity = "Rohtak"; nameIn.put(page.fName); dobIn.put(page.fDob); page.profileMsgType = "error"; page.profileMsg = "Could not save your profile. Please try again."; draw() }
        }
        if (open == "state") pickState()
        if (open == "city") { page.fState = "Haryana"; draw(); openCity() }
    }
}

// ═══════════════════════════════════ the pickers and the rules sheet ═══════════════════════════════════
internal object PickerSheet {
    /** PickerSheet of Welcome.jsx: title, count, search box, the list (picked one ticked) */
    fun open(layer: LoginLayer, title: String, subtitle: String, placeholder: String, options: List<String>, value: String, onPick: (String) -> Unit) {
        val ctx = layer.context
        var close: () -> Unit = {}
        val panel = SheetPanel(ctx, title, subtitle) { close() }
        val search = LK.row(ctx).apply {
            background = One.field(radius = 999f)
            setPadding(Ui.dpi(14f), 0, Ui.dpi(14f), 0)
        }
        search.addView(WK.icoView(ctx, WK.SEARCH, LK.ph, 17f), LK.lp(Ui.dpi(17f), Ui.dpi(17f), r = 10f))
        val q = WInput(ctx, 15f, placeholder, LK.optInk, LK.ph).apply { inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS; contentDescription = placeholder }
        search.addView(q, LK.lp(0, -1, weight = 1f))
        panel.top.addView(search, LK.lp(-1, Ui.dpi(46f), t = 12f, b = 6f))
        fun fill(text: String) {
            panel.list.removeAllViews()
            val s = text.trim().lowercase()
            val list = if (s.isEmpty()) options else options.filter { it.lowercase().contains(s) }
            for (o in list) {
                val on = o == value
                val row = LK.row(ctx).apply {
                    setPadding(Ui.dpi(10f), Ui.dpi(12f), Ui.dpi(10f), Ui.dpi(12f))
                    background = if (on) CssBox(One.TINT, 12f) else BottomLine(One.LINE)
                }
                row.addView(LK.t(ctx, o, 15f, if (on) One.DEEP else One.INK, on), LK.lp(0, -2, weight = 1f))
                if (on) row.addView(WK.icoView(ctx, WK.CHECK, LK.purpleDeep, 17f), LK.lp(Ui.dpi(17f), Ui.dpi(17f), l = 10f))
                row.isClickable = true
                row.setOnClickListener { onPick(o); close() }
                panel.list.addView(row, LK.lp(-1, -2, l = 8f, r = 8f))
            }
            if (list.isEmpty()) panel.list.addView(LK.t(ctx, "No match found", 12.5f, LK.ph).apply { gravity = Gravity.CENTER; setPadding(0, Ui.dpi(26f), 0, Ui.dpi(26f)) }, LK.lp(-1, -2))
            panel.list.setPadding(0, 0, 0, Ui.dpi(6f))
        }
        fill("")
        q.onText = { fill(it) }
        close = layer.sheet(panel)
    }
}

/** a 1 px line along the bottom (border-bottom) */
internal class BottomLine(private val color: Int) : android.graphics.drawable.Drawable() {
    private val p = Paint().apply { this.color = this@BottomLine.color }
    override fun draw(c: Canvas) { val b = bounds; c.drawRect(b.left.toFloat(), b.bottom - Ui.dp(1f), b.right.toFloat(), b.bottom.toFloat(), p) }
    override fun setAlpha(alpha: Int) { p.alpha = alpha }
    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}

/** Community Guidelines / Terms of Use / Privacy Policy → the rules every member agrees to (lib/safetyRules.js) */
internal object InfoSheet {
    private val SAFETY = listOf(
        LK.I.Smartphone to "Phone verified by OTP when you sign up",
        LK.I.BadgeCheck to "Creators pass a voice check and a live video check before they earn",
        LK.I.Ban to "Block anyone instantly from any profile or chat",
        LK.I.Flag to "Report a profile and moderators review it",
        LK.I.Eye to "You choose whether your city and state are shown",
        LK.I.Lock to "Your phone number, email and documents are never shown to others",
        LK.I.Wallet to "Coins are bought only through Google Play",
    )
    private val RULES = listOf(
        LK.I.Users to "18+ only. One real account per person",
        LK.I.HeartHandshake to "Be respectful — harassment, abuse or hate speech gets banned",
        LK.I.TriangleAlert to "No nudity or explicit content in calls, lives or chats",
        LK.I.Wallet to "Never ask another member for money, OTPs or bank details",
        LK.I.Ban to "No fake profiles, impersonation or spam",
        LK.I.Flag to "Break the rules and your account can be suspended",
    )

    fun open(layer: LoginLayer, first: String, onClose: () -> Unit = {}) {
        val ctx = layer.context
        var close: () -> Unit = {}
        val panel = SheetPanel(ctx, "Rules & Privacy", "Every member agrees to these when joining True Find") { close() }
        val parts = if (first == "privacy") listOf("Your privacy & safety" to SAFETY, "Community guidelines" to RULES) else listOf("Community guidelines" to RULES, "Your privacy & safety" to SAFETY)
        for ((title, items) in parts) {
            panel.list.addView(One.section(ctx, title, 17f), LK.lp(-1, -2, t = 16f, b = 10f, l = 10f, r = 10f))
            for ((i, item) in items.withIndex()) {
                val row = LK.row(ctx, Gravity.TOP)
                row.addView(LK.icon(ctx, LK.lu(item.first, One.PRI, 18f), 18f), LK.lp(Ui.dpi(18f), Ui.dpi(18f), t = 1f, r = 12f))
                row.addView(LK.t(ctx, item.second, 14.5f, One.INK, false, 1.4f), LK.lp(0, -2, weight = 1f))
                panel.list.addView(row, LK.lp(-1, -2, t = if (i == 0) 0f else 10f, l = 10f, r = 10f))
            }
        }
        // the full documents: the public pages on the website (web pages/Legal.jsx), in the phone's browser
        val full = LK.t(ctx, "Read the full Terms of Use, Privacy Policy, Refund Policy and Child Safety Standards", 14f, One.PRI, true, 1.4f)
        full.setOnClickListener {
            app.truefind.android.Site.open(ctx, app.truefind.android.Api.origin.trimEnd('/') + "/legal")   // in a tab over the app
        }
        panel.list.addView(full, LK.lp(-1, -2, t = 16f, l = 10f, r = 10f))
        panel.list.setPadding(0, 0, 0, Ui.dpi(6f))
        close = layer.sheet(panel, onClose = onClose)
    }
}
