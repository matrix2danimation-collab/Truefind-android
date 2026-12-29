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

// ═══════════════════════════════════ 2. LOGIN — mobile number only (OTP) ═══════════════════════════════════
@SuppressLint("ViewConstructor")
internal class PhoneStep(ctx: Context, private val page: WelcomePage, initialVerify: Boolean = false) : WelcomeStep(ctx) {
    private val main = Handler(Looper.getMainLooper())
    private var sent = initialVerify
    private var busy = false
    private var passed = false
    private var alive = true
    private var live = false
    private var error = ""
    private val number = LK.row(ctx)
    private val input = WInput(ctx, 16f, "Mobile number", One.INK).apply {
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
    private val boxes = OtpBoxes(ctx, WelcomePage.OTP_LENGTH, 48f, 14f, 8f, 22f)
    private val resend = T36.t(ctx, "Resend OTP", 13.5f, One.PRI, 700)
    private val sendButton = T36.t(ctx, "Send OTP", 14f, Color.WHITE, 700).apply {
        gravity = Gravity.CENTER
        background = One.btnBg()
        setOnClickListener { if (!busy && !passed && !sent) send(false) }
    }
    /** under the boxes: what will happen, and once the code has gone what happened (owner, 28 Dec 2026: it said "will be
     *  sent", with a green tick, before and after) */
    private val codeNote = T36.t(ctx, "", 13f, One.SUB, 400)
    private val errV = WK.err(ctx)
    private val cta = Cta(ctx, "Verify & Continue")
    private val tick = object : Runnable {
        override fun run() { if (!alive || !live) return; drawResend(); main.postDelayed(this, 1000L) }
    }
    private val art = SeatedLoginArt(ctx)
    init {
        art.minimumHeight = Ui.dpi(112f)
        val sheet = WK.sheet(ctx, 17f).apply {
            background = null
            setPadding(Ui.dpi(21f), Ui.dpi(14f), Ui.dpi(21f), Ui.dpi(20f))
            addView(One.asTitle(T36.t(ctx, "Login with Mobile", 26f, LK.ink, 700)).apply { gravity = Gravity.CENTER }, LK.lp(-1,-2))
            addView(T36.t(ctx, "Enter your mobile number and OTP to continue", 14f, One.SUB, 400).apply { gravity = Gravity.CENTER }, LK.lp(-1,-2,t = 5f))
        }
        sheet.addView(T36.t(ctx, "Mobile Number", 14f, One.INK, 700), LK.lp(t = 15f))
        number.setPadding(Ui.dpi(12f), 0, Ui.dpi(6f), 0)
        number.addView(WK.artView(ctx, WK.FLAG, 26f), LK.lp(Ui.dpi(26f), Ui.dpi(26f), r = 8f))
        number.addView(T36.t(ctx, "+91", 16f, One.INK, 700), LK.lp(r = 9f))
        number.addView(View(ctx).apply { setBackgroundColor(T36.LINE) }, LK.lp(Ui.dpi(1f), Ui.dpi(24f), r = 10f))
        number.addView(input, LK.lp(0, -1, weight = 1f))
        number.addView(sendButton, LK.lp(Ui.dpi(92f), Ui.dpi(40f), l = 2f))
        sheet.addView(number, LK.lp(-1, Ui.dpi(52f), t = 6f))
        val otpLine = LK.row(ctx)
        otpLine.addView(T36.t(ctx, "Enter OTP", 14f, One.INK, 700), LK.lp(0,-2,weight = 1f))
        otpLine.addView(resend, LK.lp(-2,-2))
        sheet.addView(otpLine, LK.lp(-1,-2,t = 13f))
        val otp = FrameLayout(ctx)
        otp.addView(boxes, LayoutParams(-1, -1)); otp.addView(hidden, LayoutParams(-1, -1))
        sheet.addView(otp, LK.lp(-1, Ui.dpi(48f), t = 8f))
        sheet.addView(codeNote, LK.lp(-1, -2, t = 8f))
        sheet.addView(errV, WK.errLp())
        sheet.addView(cta, LK.lp(-1, -2, t = 18f))
        sheet.addView(T36.t(ctx, "Private & secure login", 13f, One.SUB, 400).apply {
            gravity = Gravity.CENTER
        }, LK.lp(-1,-2,t = 10f))
        sheet.addView(Pill36.rules(ctx, page.layer, false), LK.lp(-1, -2, t = 12f))
        val content = LK.col(ctx).apply {
            setBackgroundColor(Color.WHITE)
            addView(art, LK.lp(-1, Ui.dpi(112f), weight = 1f))
            addView(sheet, LK.lp(-1,-2))
        }
        addView(android.widget.ScrollView(ctx).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(content, FrameLayout.LayoutParams(-1, -2))
        }, LayoutParams(-1, -1))
        input.put(page.phone)
        input.onText = { raw ->
            val v = WelcomePage.cleanPhone(raw)
            if (v != raw) input.put(v)
            if (v != page.phone) { sent = false; passed = false; hidden.put(""); page.inlineReset() }
            page.phone = v; error = ""; page.loginNote = ""; draw()
        }
        input.setOnEditorActionListener { _, _, _ -> submit(); true }
        number.setOnClickListener { if (!busy && !passed) LK.showKeyboard(input) }
        hidden.onText = { v ->
            val d = WelcomePage.onlyDigits(v).take(WelcomePage.OTP_LENGTH)
            if (d != v) hidden.put(d)
            error = ""; page.verifyNote = ""; draw()
            // all six are in: checked at once, no button needed (owner, 28 Dec 2026: the code page must feel smooth)
            if (d.length == WelcomePage.OTP_LENGTH && sent && !busy) main.postDelayed({ if (alive && sent && !busy && !passed && hidden.value.length == WelcomePage.OTP_LENGTH) submit() }, 160L)
        }
        hidden.setOnFocusChangeListener { _, _ -> draw() }
        input.setOnFocusChangeListener { _, _ -> draw() }
        hidden.setOnEditorActionListener { _, _, _ -> submit(); true }
        // (owner, 28 Dec 2026: "OTP पर क्लिक नहीं हो रहा" — the empty field lay over the boxes, switched off until the code had
        // gone, and swallowed every tap without a word. Before the code: a good number sends it, else the number is asked for)
        boxes.setOnClickListener {
            when {
                busy || passed -> {}
                sent -> LK.showKeyboard(hidden)
                WelcomePage.validPhone(page.phone) -> send(false)
                else -> { error = if (page.phone.isEmpty()) "Enter your mobile number first." else "Please enter a valid 10-digit mobile number."; draw(); LK.showKeyboard(input) }
            }
        }
        resend.setOnClickListener { if (sent && !busy && !passed && left() == 0) send(true) }
        cta.setOnClickListener { submit() }
        draw()
    }
    private var numberLook = -1
    private fun left() = maxOf(0, WelcomePage.RESEND_SECONDS - ((SystemClock.elapsedRealtime() - page.sentAt) / 1000L).toInt())
    private fun words(v: TextView, t: String) { if (v.text.toString() != t) v.text = t }
    private fun drawResend() {
        val l = left()
        words(resend, if (!sent) "Resend OTP" else if (l > 0) "Resend OTP in ${WelcomePage.pad2(l / 60)}:${WelcomePage.pad2(l % 60)}" else "Resend OTP")
        resend.isEnabled = sent && l == 0 && !busy && !passed
    }
    private fun draw() {
        if (!alive) return
        sendButton.isEnabled = !busy && !sent && !passed
        words(sendButton, if (sent) "Sent ✓" else if (busy) "Sending…" else "Send OTP")
        words(codeNote, if (sent) (if (page.alreadySent) "✓  Use the code already sent on WhatsApp" else "✓  Code sent on WhatsApp") else "A 6-digit code will be sent on WhatsApp")
        codeNote.setTextColor(if (sent) One.GREEN else One.SUB)
        val look = (if (input.hasFocus()) 1 else 0) + (if (error.isNotEmpty() && !sent) 2 else 0)
        if (look != numberLook) { numberLook = look; number.background = One.field(focused = input.hasFocus(), bad = error.isNotEmpty() && !sent) }   // (a wrong code reddens the code, not the number)
        input.isEnabled = !busy && !passed
        // (a switched-off field still takes the taps meant for the boxes under it: out of the way until the code has gone)
        hidden.visibility = if (sent && !passed) View.VISIBLE else View.INVISIBLE
        hidden.isEnabled = sent && !busy && !passed
        boxes.set(hidden.value, hidden.hasFocus() && sent, error.isNotEmpty() && sent, passed)
        val msg = error.ifEmpty { page.verifyNote.ifEmpty { page.loginNote } }
        errV.text = msg; errV.visibility = if (msg.isEmpty()) View.GONE else View.VISIBLE
        cta.setLabel("Verify & Continue")
        cta.off = !sent; cta.busy = busy; drawResend()
    }
    private fun send(force: Boolean) {
        if (!WelcomePage.validPhone(page.phone)) { error = "Please enter a valid 10-digit mobile number."; draw(); return }
        busy = true; error = ""; draw()
        val done: (String) -> Unit = { err ->
            if (alive) {
                busy = false
                if (err.isEmpty()) { sent = true; page.inlineSent(); hidden.put(""); draw(); hidden.post { if (alive && sent) LK.showKeyboard(hidden) } }
                else { error = err; draw() }
            }
        }
        if (!force && page.otpPhone == page.phone && page.sentAt > 0 && left() > 0) done("") else page.sendOtp(done)
    }
    private fun submit() {
        if (busy || !alive) return
        if (!sent) { send(false); return }
        if (hidden.value.length != WelcomePage.OTP_LENGTH) { error = "Please enter the 6-digit OTP."; draw(); return }
        busy = true; error = ""; page.verifyNote = ""; draw()
        LK.hideKeyboard(hidden)
        val next = { passed = true; page.afterVerify { busy = false; draw() } }
        if (passed) next() else page.checkOtp(hidden.value) { err ->
            if (!alive) return@checkOtp
            if (err == "") next() else if (err != null) {
                // a wrong code: the boxes shake, empty themselves and are ready for the right one
                busy = false; error = err; hidden.put(""); draw(); boxes.shake(); LK.showKeyboard(hidden)
            }
        }
    }
    override fun setLive(v: Boolean) { if (v) page.wakeSender(); art.play(v); live = v; main.removeCallbacks(tick); if (v) main.post(tick) else { LK.hideKeyboard(hidden); boxes.stop() } }
    override fun appVisible(v: Boolean) { art.play(v && live); if (v && live) { main.removeCallbacks(tick); main.post(tick) } else main.removeCallbacks(tick) }
    override fun onBack(): Boolean {
        if (busy || passed) return true
        if (!sent) return false
        sent = false; page.inlineReset(); hidden.put(""); error = ""; draw(); return true
    }
    override fun dispose() { art.play(false); alive = false; live = false; main.removeCallbacksAndMessages(null); boxes.stop() }
    override fun refresh() = draw()
    override fun preview(variant: String, open: String) {
        if (variant.contains("filled")) { page.phone = page.phone.ifEmpty { "9876543210" }; input.put(page.phone) }
        if (variant.startsWith("verify")) { sent = true; if (variant.contains("typing")) hidden.put("482") }
        if (variant.contains("error")) error = "Invalid or expired OTP."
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

// ═══════════════════════════════════ 3. VERIFY OTP ═══════════════════════════════════
@SuppressLint("ViewConstructor")
internal class OtpStep(ctx: Context, private val page: WelcomePage) : WelcomeStep(ctx) {
    private val main = Handler(Looper.getMainLooper())
    private var code = ""
    private var error = ""
    private var busy = false
    private var passed = false
    private var live = false
    private val boxes = OtpBoxes(ctx, WelcomePage.OTP_LENGTH, 58f, 14f, 10.8f, 24f)
    private val hidden = WInput(ctx, 16f, "").apply {
        inputType = InputType.TYPE_CLASS_NUMBER
        setTextColor(Color.TRANSPARENT); setHintTextColor(Color.TRANSPARENT)
        isCursorVisible = false
        Compat.autofill(this, "smsOTPCode")
        alpha = 0.01f
        contentDescription = "6-digit OTP"
    }
    private val errV = WK.err(ctx)
    private val ownerV = LK.col(ctx)
    private val cta = Cta(ctx, "Verify & Continue")
    private val resend = LK.row(ctx, Gravity.CENTER)
    private val demoBox = LK.row(ctx)
    private val sheet = WK.sheet(ctx)

    init {
        sheet.addView(WK.label(ctx, "Mobile Number"))
        val p = page.phone
        val shown = if (p.length == 10) "+91 ${p.substring(0, 5)} ${p.substring(5)}" else "+91 $p"
        val num = LK.row(ctx).apply { background = CssBox(Color.WHITE, 14f, 1.5f, T36.PRI); setPadding(Ui.dpi(12f), 0, Ui.dpi(12f), 0) }
        num.addView(WK.artView(ctx, WK.FLAG, 26f), LK.lp(Ui.dpi(26f), Ui.dpi(26f), r = 10f))
        num.addView(T36.t(ctx, shown, 17f, T36.INK, 700), LK.lp(0, -2, weight = 1f))
        num.addView(WK.link(ctx, "Change", 15f) { page.goBack("verify") }.apply { setPadding(0, 0, 0, 0) }, LK.lp(l = 12f))
        sheet.addView(num, LK.lp(-1, Ui.dpi(56f), t = 8f))
        sheet.addView(WK.label(ctx, "Enter OTP"), LK.lp(t = 16f))
        val otp = FrameLayout(ctx).apply { clipChildren = false }
        otp.addView(boxes, LayoutParams(-1, Ui.dpi(58f)))
        otp.addView(hidden, LayoutParams(-1, -1))
        sheet.addView(otp, LK.lp(-1, Ui.dpi(58f), t = 8f))
        sheet.addView(errV, WK.errLp())
        sheet.addView(ownerV, LK.lp(-1, -2, t = 7f, l = 2f, r = 2f))
        resend.minimumHeight = Ui.dpi(26f)
        sheet.addView(resend, LK.lp(-1, -2, t = 10f))
        sheet.addView(cta, LK.lp(-1, -2, t = 18f))
        sheet.addView(demoBox, LK.lp(-1, Ui.dpi(48f), t = 20f))
        sheet.addView(LK.grow(ctx, 16f))
        sheet.addView(WK.iconLine(ctx, Art36.icon("lock", 2f), "We never share your number with anyone.", 13f, true), LK.lp(-1, -2))
        addView(WK.page(ctx, OnboardingArt.header(ctx, 2, "Login with Mobile", "Enter the 6-digit OTP sent on WhatsApp", OtpWaveArt(ctx), 224f) { page.verifyNote = ""; page.goBack("verify") }, sheet), LayoutParams(-1, -1))

        hidden.onText = { v -> onChange(v) }
        hidden.setOnFocusChangeListener { _, _ -> draw() }
        otp.setOnClickListener { LK.showKeyboard(hidden) }
        boxes.setOnClickListener { LK.showKeyboard(hidden) }
        cta.setOnClickListener { verify(code) }
        draw()
    }

    private fun left(): Int = maxOf(0, WelcomePage.RESEND_SECONDS - ((SystemClock.elapsedRealtime() - page.sentAt) / 1000L).toInt())

    private val tick = object : Runnable { override fun run() { drawResend(); if (live && left() > 0) main.postDelayed(this, 1000) } }

    private fun onChange(v: String) {
        val digits = WelcomePage.onlyDigits(v).take(WelcomePage.OTP_LENGTH)
        if (digits != v) hidden.put(digits)
        code = digits
        if (error.isNotEmpty()) error = ""
        draw()
        if (digits.length == WelcomePage.OTP_LENGTH) verify(digits)
    }

    private fun verify(value: String) {
        if (busy) return
        if (value.length != WelcomePage.OTP_LENGTH) { error = "Please enter the ${WelcomePage.OTP_LENGTH}-digit OTP."; draw(); return }
        busy = true; error = ""; draw()
        val after = {
            passed = true
            // (the right code made the sign-in; the next step could not open — no internet …: said here, Verify tries again)
            page.afterVerify { busy = false; if (page.verifyNote.isNotEmpty()) { error = page.verifyNote; page.verifyNote = "" }; draw() }
        }
        if (passed) { after(); return }
        page.checkOtp(value) { err ->
            when {
                err == null -> { /* a sign-in link is opening in the web page: stays busy */ }
                err.isNotEmpty() -> {
                    busy = false; error = err; code = ""; hidden.put(""); draw()
                    main.postDelayed({ LK.showKeyboard(hidden) }, 30)
                }
                else -> after()
            }
        }
    }

    private fun doResend() {
        if (left() > 0 || busy) return
        busy = true; code = ""; hidden.put(""); error = ""; draw()
        page.sendOtp { err ->
            passed = false; busy = false
            if (err.isNotEmpty()) error = err
            draw(); main.removeCallbacks(tick); main.post(tick)
            LK.showKeyboard(hidden)
        }
    }

    private fun drawResend() {
        resend.removeAllViews()
        resend.addView(WK.icoView(context, Art36.icon("clock", 2f), T36.MUT, 16f), LK.lp(Ui.dpi(16f), Ui.dpi(16f), r = 6f))
        val l = left()
        if (l > 0) resend.addView(WK.linked36(context, 14f, T36.MUT, T36.INK, 1.2f, "Didn't get the code? Resend in " to null, "00:${WelcomePage.pad2(l)}" to {}).apply { movementMethod = null; fontFeatureSettings = "tnum" })
        else {
            resend.addView(T36.t(context, "Didn't get the code? ", 14f, T36.MUT))
            resend.addView(WK.link(context, "Resend OTP", 14f) { doResend() }.apply { setPadding(0, Ui.dpi(4f), 0, Ui.dpi(4f)) })
        }
    }

    private fun draw() {
        boxes.set(code, hidden.hasFocus() && !busy, error.isNotEmpty())
        hidden.isEnabled = !busy
        errV.text = error; errV.visibility = if (error.isNotEmpty()) View.VISIBLE else View.GONE
        ownerV.visibility = View.GONE
        cta.busy = busy
        drawResend()
        // DEMO box: the code shown on screen when the server is in demo mode
        demoBox.removeAllViews()
        val demo = page.demoOtp
        demoBox.visibility = if (demo.isNotEmpty()) View.VISIBLE else View.GONE
        if (demo.isNotEmpty()) {
            demoBox.background = CssBox(LK.c("#FFFBEB"), 14f, 1f, LK.c("#D9B84A"), dashed = true)
            demoBox.setPadding(Ui.dpi(10f), 0, Ui.dpi(8f), 0)
            demoBox.addView(LK.t(context, "DEMO", 10.5f, LK.c("#5B4300"), true, ls = 0.8f).apply { background = CssBox(LK.c("#F8D66B"), 6f); setPadding(Ui.dpi(7f), Ui.dpi(3f), Ui.dpi(7f), Ui.dpi(3f)) })
            demoBox.addView(LK.t(context, "OTP", 13f, LK.c("#6B5A1E")), LK.lp(l = 10f))
            demoBox.addView(LK.t(context, demo, 15f, LK.ink, true, ls = 2f), LK.lp(l = 10f))
            demoBox.addView(View(context), LK.lp(0, 1, weight = 1f))
            val fill = LK.t(context, "Auto-fill", 12.5f, Color.WHITE, true).apply { gravity = Gravity.CENTER; background = CssBox(LK.ink, 10f); setPadding(Ui.dpi(12f), 0, Ui.dpi(12f), 0) }
            LK.click(fill, 0.97f) { code = demo; hidden.put(demo); error = ""; draw(); verify(demo) }
            demoBox.addView(fill, LK.lp(-2, Ui.dpi(32f)))
        }
    }

    private val focusLater = Runnable { LK.autoFocus(hidden) }
    override fun setLive(v: Boolean) {
        live = v
        main.removeCallbacks(focusLater); main.removeCallbacks(tick)
        if (v) { main.postDelayed(focusLater, 480); main.post(tick) } else LK.hideKeyboard(hidden)
    }
    override fun refresh() = draw()
    override fun dispose() { live = false; main.removeCallbacksAndMessages(null); boxes.stop() }
    override fun preview(variant: String, open: String) {
        when {
            variant.contains("error") -> { code = ""; error = "Invalid or expired OTP."; draw() }
            variant.contains("typing") -> { code = "482"; hidden.put("482"); draw() }
            variant.contains("resend") -> { page.sentAt = SystemClock.elapsedRealtime() - (WelcomePage.RESEND_SECONDS - 20) * 1000L; draw() }
        }
    }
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
            "active" -> CssBox(Color.WHITE, rDp, 2f, if (bad) LK.bad else T36.PRI)
            "filled" -> CssBox(Color.WHITE, rDp, 1.5f, LINE)
            "activeBad" -> CssBox(T36.SURF2, rDp, 2f, LK.bad)
            "good" -> CssBox(Color.WHITE, rDp, 2f, app.truefind.android.One.GREEN)
            "filledBad" -> CssBox(T36.SURF2, rDp, 2f, LK.bad)
            "bad" -> CssBox(T36.SURF2, rDp, 2f, LK.bad)
            else -> CssBox(Color.WHITE, rDp, 1.5f, LINE)
        }
    }
    /** a little darker than a card's edge: the empty boxes could hardly be seen (owner, 28 Dec 2026) */
    private val LINE = "#C4B9EC".toColorInt()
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
                c.drawRoundRect(l + w / 2f - Ui.dp(1f), h / 2f - Ui.dp(11f), l + w / 2f + Ui.dp(1f), h / 2f + Ui.dp(11f), Ui.dp(2f), Ui.dp(2f), p)
            }
        }
    }
}

// ═══════════════════════════════════ 4. SELECT GENDER ═══════════════════════════════════
@SuppressLint("ViewConstructor")
internal class GenderStep(ctx: Context, private val page: WelcomePage) : WelcomeStep(ctx) {
    private val cards = HashMap<String, GenderCard>()
    private val hero = OnboardingArt.image(ctx, OnboardingArt.genderHero(page.gender))
    private val cta = Cta(ctx, "Continue")
    init {
        val sheet = WK.sheet(ctx, 18f)
        val row = LK.row(ctx)
        for ((v, label) in listOf("male" to "Male", "female" to "Female")) {
            val card = GenderCard(ctx, v, label)
            cards[v] = card
            LK.click(card, 0.98f) { page.gender = v; draw(true) }
            row.addView(card, LK.lp(0, Ui.dpi(154f), weight = 1f, r = if (v == "male") 12f else 0f))
        }
        sheet.addView(row, LK.lp(-1, -2, t = 8f))
        // "Other / Prefer not to say" stood here and only answered "not supported": no choice is shown that does not work (23 Dec 2026)
        cta.setOnClickListener { if (page.gender == "male" || page.gender == "female") page.afterGender() }
        sheet.addView(LK.grow(ctx, 12f))
        sheet.addView(cta, LK.lp(-1, -2, t = 12f))
        // the picture: the blue and the pink person (the old one, its dark ring now the page's lavender)
        addView(WK.page(ctx, OnboardingArt.header(ctx, 3, "What’s your gender?", "Select your gender to find true friends", hero, 210f) { page.goBack("gender") }, sheet), LayoutParams(-1, -1))
        draw(false)
    }
    private fun draw(animate: Boolean) {
        for ((v, c) in cards) c.setOn(page.gender == v, animate)
        OnboardingArt.set(hero, OnboardingArt.genderHero(page.gender))
        cta.off = page.gender.isEmpty()
    }
    override fun preview(variant: String, open: String) {
        if (variant.contains("female")) { page.gender = "female"; draw(true) } else if (variant.contains("male")) { page.gender = "male"; draw(true) }
    }
}

/** A gender card: picked → purple border and lilac, and the chat doodles bloom out from the circle. */
@SuppressLint("ViewConstructor")
internal class GenderCard(ctx: Context, private val kind: String, label: String) : FrameLayout(ctx) {
    private var on = false
    private val mark = FrameLayout(ctx)
    private val tick = ImageView(ctx).apply { setImageDrawable(WK.ico(WK.CHECK, Color.WHITE, 13f)) }
    init {
        clipChildren = true
        val col = LK.col(ctx, Gravity.CENTER)
        col.addView(OnboardingArt.image(ctx, if (kind == "male") "male_card" else "female_card"), LK.lp(Ui.dpi(90f), Ui.dpi(100f)))
        col.addView(T36.t(ctx, label, 16f, T36.INK, 700), LK.lp(t = 5f))
        addView(col, LayoutParams(-1, -1))
        mark.addView(tick, LayoutParams(Ui.dpi(13f), Ui.dpi(13f), Gravity.CENTER))
        addView(mark, LK.flp(Ui.dpi(22f), Ui.dpi(22f), Gravity.TOP or Gravity.END, t = 12f, r = 12f))
        isClickable = true
        setOn(false, false)
        outlineProvider = object : android.view.ViewOutlineProvider() { override fun getOutline(view: View, o: android.graphics.Outline) { o.setRoundRect(0, 0, view.width, view.height, Ui.dp(22f)) } }
        clipToOutline = true
    }
    fun setOn(v: Boolean, animate: Boolean) {
        on = v
        // theme 36: a white card with a thin edge; picked → lavender with the purple edge
        val male = kind == "male"
        val accent = LK.c(if (male) "#26A269" else "#D9589A")
        val pale = LK.c(if (male) "#E9F8EF" else "#FDEBF4")
        background = CssBox(pale, One.R_CARD, if (v) 2f else 1f, if (v) accent else LK.c(if (male) "#C4E8D3" else "#F1C8DF"))
        mark.background = CssBox(accent, 11f)
        mark.visibility = if (v) View.VISIBLE else View.INVISIBLE
        tick.visibility = if (v) View.VISIBLE else View.INVISIBLE
        isSelected = v
    }
}

/** The doodles of a picked gender card: a circle at 50 % / 41 % that grows from 18 % to 80 % (clip-path), fading to .62. */
@SuppressLint("ViewConstructor")
internal class Bloom(ctx: Context, private val kind: String) : View(ctx) {
    private var bmp: Bitmap? = null
    private var k = 0f        // 0 = folded, 1 = open
    private var fade = 0f
    private var anim: ValueAnimator? = null
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val clip = Path()
    init { WK.doodle(ctx, kind) { b -> bmp = b; invalidate() } }
    fun set(on: Boolean, animate: Boolean) {
        anim?.cancel()
        val target = if (on) 1f else 0f
        if (!animate) { k = target; fade = target; invalidate(); return }
        val from = k; val fromF = fade
        anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (on) 380 else 220
            interpolator = if (on) PathInterpolator(0.2f, 0.8f, 0.2f, 1f) else PathInterpolator(0.42f, 0f, 1f, 1f)
            addUpdateListener {
                val t = it.animatedValue as Float
                k = from + (target - from) * t
                val ft = minOf(1f, t * (if (on) 380f / 200f else 220f / 200f))
                fade = fromF + (target - fromF) * ft
                invalidate()
            }
            start()
        }
    }
    private val imageRect = android.graphics.RectF()
    override fun onDraw(c: Canvas) {
        val b = bmp ?: return
        if (fade <= 0.001f) return
        val w = width.toFloat(); val h = height.toFloat()
        // object-fit: cover, centred
        val s = maxOf(w / b.width, h / b.height)
        val dw = b.width * s; val dh = b.height * s
        val scale = 0.92f + 0.08f * k
        val ref = sqrt(w * w + h * h) / sqrt(2f)
        val r = ref * (0.18f + (0.80f - 0.18f) * k)
        c.withSavedCanvas {
            clip.reset(); clip.addCircle(w * 0.5f, h * 0.41f, r, Path.Direction.CW); c.clipPath(clip)
            c.scale(scale, scale, w / 2f, h / 2f)
            p.alpha = (0.62f * fade * 255).toInt().coerceIn(0, 255)
            imageRect.set((w - dw) / 2f, (h - dh) / 2f, (w + dw) / 2f, (h + dh) / 2f)
            c.drawBitmap(b, null, imageRect, p)
        }
    }
}

// ═══════════════════════════════════ 5. COMPLETE PROFILE ═══════════════════════════════════
@SuppressLint("ViewConstructor")
internal class ProfileStep(ctx: Context, private val page: WelcomePage) : WelcomeStep(ctx) {
    private val touched = HashSet<String>()
    private val nameIn = WInput(ctx, 16f / T36.SCALE, "Your name").apply {
        typeface = Ui.bold
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS or InputType.TYPE_TEXT_VARIATION_PERSON_NAME
        filters = arrayOf(InputFilter.LengthFilter(40))
        Compat.autofill(this, "name")
        imeOptions = EditorInfo.IME_ACTION_NEXT
    }
    private val dobIn = WInput(ctx, 16f / T36.SCALE, "DD/MM/YYYY").apply { typeface = Ui.bold; inputType = InputType.TYPE_CLASS_NUMBER; imeOptions = EditorInfo.IME_ACTION_DONE }
    private val bioIn = WInput(ctx, 15f / T36.SCALE, "Write a few words about yourself").apply {
        isSingleLine = false
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        minLines = 3; maxLines = 4
        gravity = Gravity.TOP or Gravity.START
        filters = arrayOf(InputFilter.LengthFilter(200))
        background = One.field()
        setPadding(Ui.dpi(14f), Ui.dpi(12f), Ui.dpi(14f), Ui.dpi(12f))
    }
    private val nameRow = field(ctx, WK.PERSON, 16f, 17f)
    private val dobRow = field(ctx, WK.CALENDAR, 16f, 17f)
    private val stateRow = field(ctx, WK.PIN, 16f, 17f)
    private val cityRow = field(ctx, WK.PIN, 16f, 17f)
    private val ageV = T36.t(ctx, "", 12f, T36.PRI, 700).apply { background = CssBox(T36.TINT, 11f); setPadding(Ui.dpi(9f), Ui.dpi(4f), Ui.dpi(9f), Ui.dpi(4f)) }
    private val stateV = LK.one(T36.t(ctx, "", 16f, T36.INK, 700))
    private val cityV = LK.one(T36.t(ctx, "", 16f, T36.INK, 700))
    private val stateChev = WK.icoView(ctx, WK.CHEVRON, LK.sub, 13f, 8f)
    private val cityChev = WK.icoView(ctx, WK.CHEVRON, LK.sub, 13f, 8f)
    private val nameErr = WK.err(ctx); private val dobErr = WK.err(ctx); private val stateErr = WK.err(ctx); private val cityErr = WK.err(ctx)
    private val alert = LK.row(ctx, Gravity.TOP)
    private val cta = Cta(ctx, "Create Profile")
    private val avatar = ImageView(ctx)
    private var choosingLocation = false

    private fun field(ctx: Context, icon: String, iw: Float, ih: Float): LinearLayout = LK.row(ctx).apply {
        setPadding(Ui.dpi(14f), 0, Ui.dpi(14f), 0)
        val ic = FrameLayout(ctx).apply { background = CssBox(T36.TINT, 17f); addView(ImageView(ctx).apply { setImageDrawable(WK.ico(icon, T36.PRI, iw, ih)) }, LayoutParams(Ui.dpi(iw), Ui.dpi(ih), Gravity.CENTER)) }
        if (icon != WK.PERSON && icon != WK.CALENDAR) addView(ic, LK.lp(Ui.dpi(28f), Ui.dpi(28f), r = 8f))
    }
    private fun body(ctx: Context, label: String, v: View): LinearLayout = LK.col(ctx).apply {
        addView(T36.t(ctx, label, 12f, T36.MUT, 400))
        addView(v, LK.lp(-1, -2, t = 1f))
    }

    init {
        val sheet = WK.sheet(ctx, 22f)
        
        // name
        nameRow.addView(nameIn, LK.lp(0, -1, weight = 1f))
        // date of birth
        dobRow.addView(dobIn, LK.lp(0, -1, weight = 1f))
        dobRow.addView(ageV, LK.lp(l = 8f)); dobRow.addView(WK.icoView(ctx, WK.CALENDAR, T36.INK, 18f), LK.lp(Ui.dpi(20f), Ui.dpi(20f), l = 6f))
        // state / city (pickers)
        stateRow.addView(body(ctx, "State", stateV), LK.lp(0, -2, weight = 1f))
        stateRow.addView(stateChev, LK.lp(Ui.dpi(13f), Ui.dpi(8f), l = 12f))
        cityRow.addView(body(ctx, "City", cityV), LK.lp(0, -2, weight = 1f))
        cityRow.addView(cityChev, LK.lp(Ui.dpi(13f), Ui.dpi(8f), l = 12f))
        val fields = LK.col(ctx)
        fields.addView(T36.t(ctx, "Full Name", 14f, One.INK, 700)); fields.addView(nameRow, LK.lp(-1, Ui.dpi(48f), t = 6f)); fields.addView(nameErr, WK.errLp())
        fields.addView(T36.t(ctx, "Date of Birth", 14f, One.INK, 700), LK.lp(t = 14f)); fields.addView(dobRow, LK.lp(-1, Ui.dpi(48f), t = 6f)); fields.addView(dobErr, WK.errLp())
        
        
        sheet.addView(fields, LK.lp(-1, -2, t = 12f))
        sheet.addView(T36.t(ctx, "About Me / Bio", 14f, One.INK, 700), LK.lp(t = 14f))
        sheet.addView(bioIn, LK.lp(-1, Ui.dpi(90f), t = 6f))
        alert.setPadding(Ui.dpi(14f), Ui.dpi(11f), Ui.dpi(14f), Ui.dpi(11f))
        sheet.addView(alert, LK.lp(-1, -2, t = 12f))
        sheet.addView(cta, LK.lp(-1, -2, t = 16f))
        
        // theme 36: the round photo spot is the picture of the top (a white circle with the person, on the lavender circle)
        val pic = FrameLayout(ctx).apply { clipChildren = false }
        avatar.scaleType = ImageView.ScaleType.CENTER_CROP
        avatar.background = CssBox(One.TINT, 999f)
        // round for every picture (the ground's own outline did not cut the picture)
        avatar.outlineProvider = object : android.view.ViewOutlineProvider() { override fun getOutline(v: View, o: android.graphics.Outline) { o.setOval(0, 0, v.width, v.height) } }
        avatar.clipToOutline = true
        pic.addView(avatar, LayoutParams(Ui.dpi(132f), Ui.dpi(132f), Gravity.CENTER))
        // on the circle's lower right edge, as in the approved design. They stood over the title before: a centred view moves
        // by its whole margin, not by half of it (23 Dec 2026). "Avatar", not "Add Photo": the app has avatars, no photos.
        val add = T36.t(ctx, "Avatar", 11f, T36.INK, 700).apply {
            gravity = Gravity.CENTER
            background = CssBox(Color.WHITE, 999f, 1f, T36.LINE)
            contentDescription = "Choose profile avatar"
            setOnClickListener { chooseAvatar() }
        }
        val pencil = FrameLayout(ctx).apply {
            background = CssBox(T36.PRI, 999f, 2f, Color.WHITE)
            addView(ImageView(ctx).apply { setImageDrawable(app.truefind.android.PUi.lu(app.truefind.android.Lu.Pencil, Color.WHITE, 15f, 2.2f)) }, LayoutParams(Ui.dpi(16f), Ui.dpi(16f), Gravity.CENTER))
            contentDescription = "Choose profile avatar"
            setOnClickListener { chooseAvatar() }
        }
        pic.addView(pencil, LayoutParams(Ui.dpi(36f), Ui.dpi(36f), Gravity.CENTER).apply { leftMargin = Ui.dpi(51f); topMargin = Ui.dpi(40f) })
        pic.addView(add, LayoutParams(Ui.dpi(58f), Ui.dpi(22f), Gravity.CENTER).apply { leftMargin = Ui.dpi(51f); topMargin = Ui.dpi(63f) })
        avatar.setOnClickListener { chooseAvatar() }
        addView(WK.page(ctx, OnboardingArt.header(ctx, 5, "Create Your Profile", "Let others get to know the real you", pic, 152f) { page.goBack("profile") }, sheet), LayoutParams(-1, -1))

        nameIn.put(page.fName); dobIn.put(page.fDob); bioIn.put(page.fBio)
        bioIn.onText = { page.fBio = it.take(200) }
        nameIn.onText = { v -> page.fName = v; draw() }
        nameIn.setOnFocusChangeListener { _, f -> if (!f) { val t = page.fName.replace(Regex("[\\s\\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF]+"), " ").trim(); page.fName = t; nameIn.put(t); touched.add("name") }; draw() }
        dobIn.onText = { v -> val m = WelcomePage.maskDob(v); if (m != v) dobIn.put(m); page.fDob = m; draw() }
        dobIn.setOnFocusChangeListener { _, f -> if (!f) touched.add("dob"); draw() }
        dobIn.setOnEditorActionListener { _, _, _ -> LK.hideKeyboard(dobIn); false }
        nameRow.setOnClickListener { LK.showKeyboard(nameIn) }
        dobRow.setOnClickListener { LK.showKeyboard(dobIn) }
        LK.click(stateRow, 0.99f) { pickState() }
        LK.click(cityRow, 0.99f) { openCity() }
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
        val showState = if (touched.contains("state") && page.fState.isEmpty()) "Please select your state." else ""
        val showCity = if (touched.contains("city") && page.fCity.isEmpty()) (if (page.fState.isNotEmpty()) "Please select your city." else "Select your state first.") else ""
        fun look(row: View, bad: Boolean, focused: Boolean) {
            row.background = One.field(focused, bad)
        }
        look(nameRow, showName.isNotEmpty(), nameIn.hasFocus()); look(dobRow, showDob.isNotEmpty(), dobIn.hasFocus())
        look(stateRow, showState.isNotEmpty(), false); look(cityRow, showCity.isNotEmpty(), false)
        for ((v, t) in listOf(nameErr to showName, dobErr to showDob, stateErr to showState, cityErr to showCity)) { v.text = t; v.visibility = if (t.isNotEmpty()) View.VISIBLE else View.GONE }
        ageV.showLabel(R.string.label_welcome_steps_yrs, dob.age); ageV.visibility = if (dob.ok) View.VISIBLE else View.GONE
        stateV.text = page.fState.ifEmpty { "Select state" }; stateV.setTextColor(if (page.fState.isEmpty()) LK.ph else LK.ink)
        cityV.text = page.fCity.ifEmpty { "Select city" }; cityV.setTextColor(if (page.fCity.isEmpty()) LK.ph else LK.ink)
        cityChev.setImageDrawable(WK.ico(WK.CHEVRON, if (page.fState.isEmpty()) T36.TINT2 else T36.MUT, 13f, 8f))
        if (page.fAvatar.isNotEmpty()) {
            avatar.tag = null
            avatar.setImageBitmap(app.truefind.android.TrueFindArt.originalDetail(app.truefind.android.TrueFindArt.path(page.fAvatar)))
        } else OnboardingArt.set(avatar, OnboardingArt.portrait(page.gender))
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
