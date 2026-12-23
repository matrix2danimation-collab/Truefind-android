package app.truefind.android

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject

/**
 * Incoming call, over the whole screen: the logo, "Incoming voice call", the caller's photo with its moving ring, the
 * name, the city, "is calling you...", red Decline and the purple animated Accept. White like the calling and the talking
 * page (one look, 23 Dec 2026; it was the dark night page).
 */
@SuppressLint("ViewConstructor")
class IncomingView(ctx: Context, private val call: JSONObject, private val onAccept: () -> Unit, private val onDecline: () -> Unit) : FrameLayout(ctx) {
    // the strip over the phone's own buttons has this page's colour while it shows
    override fun onVisibilityAggregated(isVisible: Boolean) { super.onVisibilityAggregated(isVisible); CallKit.nightShown(this, isVisible, One.PAGE) }
    override fun onDetachedFromWindow() { CallKit.nightShown(this, false); super.onDetachedFromWindow() }
    private val video = Tf.s(call, "type") == "video"
    private val ringArt = CallPortraitWave(ctx)
    private val face = CallFace(ctx, 156f, 4f)
    private val noteText = CallKit.t(ctx, "", 13.5f, One.AMBER, 700)
    private val declineBox: LinearLayout
    private val acceptBox: LinearLayout
    private val acceptPulse = CallPulse(ctx, video)
    private val acceptBusy = FrameLayout(ctx)
    private val acceptLabel = CallKit.t(ctx, "Accept", 14f, One.INK, 700)
    private val bottom: LinearLayout
    var busy = false
        set(v) { field = v; paintBusy() }

    init {
        isClickable = true
        clipChildren = false
        val name = CallKit.firstName(Tf.s(call, "caller_name")).ifEmpty { "Someone" }
        contentDescription = "Incoming ${if (video) "video" else "voice"} call from $name"
        setBackgroundColor(One.PAGE)
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; clipChildren = false }
        addView(col, LayoutParams(-1, -1))
        // top: the logo + safety
        val top = Tf.row(ctx).apply { setPadding(Ui.dpi(One.SIDE), Ui.dpi(16f), Ui.dpi(One.SIDE), 0) }
        top.addView(BrandLogo(ctx, 26f), Tf.ll())
        top.addView(View(ctx), Tf.ll(0, 1, 1f))
        top.addView(CallKit.safeBadge(ctx))
        col.addView(top)
        // the caller
        val mid = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; clipChildren = false; setPadding(Ui.dpi(24f), 0, Ui.dpi(24f), 0) }
        val rate = Tf.n(call, "rate_coins").toInt()
        val iPay = rate > 0 && Tf.s(call, "payer_id").let { it.isNotEmpty() && it == Tf.s(call, "callee_id") }
        val incomingLabel = "Incoming ${if (video) "video" else "voice"} call${if (iPay) " · $rate coins/min" else ""}"
        val chip = Tf.row(ctx).apply {
            background = Tf.box(One.TINT, 999f)
            setPadding(Ui.dpi(15f), Ui.dpi(8f), Ui.dpi(15f), Ui.dpi(8f))
            addView(CallKit.blinkDot(ctx, One.ONLINE), Tf.ll(Ui.dpi(7f), Ui.dpi(7f), r = 7f))
            // a girl's call to a boy is paid by him (owner, 2 Dec 2026): he sees the price before he answers
            addView(CallKit.t(ctx, incomingLabel, 14f, One.DEEP, 700))
        }
        mid.addView(chip, Tf.ll())
        val ph = FrameLayout(ctx).apply { clipChildren = false }
        ph.addView(ringArt, LayoutParams(-1, -1))
        ph.addView(face, LayoutParams(Ui.dpi(156f), Ui.dpi(156f), Gravity.CENTER))
        val badge = FrameLayout(ctx).apply {
            background = Tf.circle(if (video) One.BLACK else One.PRI, 3f, Color.WHITE)   // (Voice purple, Video black)
            elevation = Ui.dp(9f); outlineProvider = null   // (over the photo; no shadow)
            addView(ImageView(ctx).apply { setImageDrawable(if (video) CallKit.svg(CallKit.VIDEO_GLYPH, 19f) else CallKit.svg(CallKit.PHONE, 18f)) },
                LayoutParams(Ui.dpi(if (video) 19f else 18f), Ui.dpi(if (video) 19f else 18f), Gravity.CENTER))
        }
        ph.addView(badge, LayoutParams(Ui.dpi(40f), Ui.dpi(40f), Gravity.END or Gravity.BOTTOM).apply { rightMargin = Ui.dpi(43f); bottomMargin = Ui.dpi(21f) })
        mid.addView(ph, Tf.ll(Ui.dpi(234f), Ui.dpi(190f), t = 12f, b = 4f))
        mid.addView(One.title(ctx, name, 32f).apply { gravity = Gravity.CENTER }, Tf.ll(t = 14f))
        val city = Tf.s(call, "caller_city")
        if (city.isNotEmpty()) mid.addView(CallKit.t(ctx, city, 15f, One.SUB, 400), Tf.ll(t = 6f))
        mid.addView(CallingDots(ctx), Tf.ll(t = 14f))
        col.addView(mid, LinearLayout.LayoutParams(-1, 0, 1f))

        // Accept / Decline
        bottom = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; clipChildren = false; setPadding(Ui.dpi(34f), 0, Ui.dpi(34f), Ui.dpi(38f)) }
        noteText.apply {
            gravity = Gravity.CENTER
            background = Tf.box(One.AMBER_BG, 14f)
            setPadding(Ui.dpi(14f), Ui.dpi(9f), Ui.dpi(14f), Ui.dpi(9f))
            maxWidth = Ui.dpi(320f)
            visibility = GONE
        }
        bottom.addView(noteText, Tf.ll(g = Gravity.CENTER_HORIZONTAL, b = 16f))
        val row = Tf.row(ctx, Gravity.TOP).apply { clipChildren = false }
        declineBox = Tf.col(ctx, Gravity.CENTER_HORIZONTAL)
        val dec = ImageView(ctx).apply {
            setImageDrawable(CallKit.svg(CallKit.PHONE, 32f)); rotation = 135f; scaleType = ImageView.ScaleType.CENTER
            background = Tf.circle(CallKit.RED)
        }
        declineBox.addView(dec, Tf.ll(Ui.dpi(74f), Ui.dpi(74f)))
        declineBox.addView(CallKit.t(ctx, "Decline", 14f, One.INK, 700), Tf.ll(t = 9f))
        declineBox.contentDescription = "Decline call"
        declineBox.setOnClickListener { if (!busy) onDecline() }
        press(declineBox)
        row.addView(declineBox)
        row.addView(View(ctx), Tf.ll(0, 1, 1f))
        acceptBox = Tf.col(ctx, Gravity.CENTER_HORIZONTAL).apply { clipChildren = false }
        val ab = FrameLayout(ctx).apply { clipChildren = false }
        ab.addView(acceptPulse, LayoutParams(Ui.dpi(74f), Ui.dpi(74f)))
        acceptBusy.background = Tf.circle(CallKit.BLUE)
        acceptBusy.addView(TfLoader(ctx, 30f, Color.WHITE), LayoutParams(Ui.dpi(30f), Ui.dpi(30f), Gravity.CENTER))
        acceptBusy.visibility = GONE
        ab.addView(acceptBusy, LayoutParams(Ui.dpi(74f), Ui.dpi(74f)))
        acceptBox.addView(ab, Tf.ll(Ui.dpi(74f), Ui.dpi(74f)))
        acceptBox.addView(acceptLabel, Tf.ll(t = 9f))
        acceptBox.contentDescription = "Accept call"
        acceptBox.setOnClickListener { if (!busy) onAccept() }
        press(acceptBox)
        row.addView(acceptBox)
        bottom.addView(row, Tf.ll(Tf.M, Tf.W))
        col.addView(bottom)

        // tficIn: fade in from 1.03; tficUp: the buttons rise 26 px
        alpha = 0f; scaleX = if (video) 1.03f else 1f; scaleY = scaleX
        animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(350).setInterpolator(CallKit.EASE_OUT).start()
        bottom.alpha = 0f; bottom.translationY = Ui.dp(26f)
        bottom.animate().alpha(1f).translationY(0f).setStartDelay(80).setDuration(500).setInterpolator(CallKit.EASE_OUT_BACK).start()
    }

    private fun press(v: View) {
        v.setTag(Ui.R_PRESS, true)
        v.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> Press.down(view, .93f)
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> Press.up(view)
            }
            false
        }
    }

    fun setPhoto(raw: String) = face.setPhoto(raw)

    fun note(text: String) {
        noteText.text = text
        noteText.visibility = if (text.isEmpty()) GONE else VISIBLE
    }

    private fun paintBusy() {
        ringArt.on = !busy
        ringArt.visibility = if (busy) View.INVISIBLE else View.VISIBLE
        declineBox.alpha = if (busy) .55f else 1f
        acceptBox.alpha = if (busy) .75f else 1f
        acceptPulse.visibility = if (busy) GONE else VISIBLE
        acceptBusy.visibility = if (busy) VISIBLE else GONE
        acceptLabel.text = if (busy) "Connecting…" else "Accept"
    }

    /** "is calling you" and three dots fading in turn (tficDots 1.4 s, .2 s apart) */
    private class CallingDots(ctx: Context) : LoopView(ctx, 1400) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Ui.regular; color = One.SUB; textSize = Ui.dp(15f) }
        private val text = "is calling you"
        override fun onMeasure(w: Int, h: Int) {
            val fm = p.fontMetrics
            setMeasuredDimension(Math.ceil((p.measureText(text) + p.measureText("...")).toDouble()).toInt() + 2, Math.ceil((fm.descent - fm.ascent).toDouble()).toInt())
        }
        override fun onDraw(c: Canvas) {
            val y = -p.fontMetrics.ascent
            p.alpha = 255
            c.drawText(text, 0f, y, p)
            var x = p.measureText(text)
            for (i in 0 until 3) {
                val f = ((t - i * .2f / 1.4f) % 1f + 1f) % 1f
                val a = when { f <= .2f -> .25f; f <= .5f -> .25f + .75f * CallKit.EASE_IN_OUT.getInterpolation((f - .2f) / .3f); f <= .8f -> 1f - .75f * CallKit.EASE_IN_OUT.getInterpolation((f - .5f) / .3f); else -> .25f }
                p.alpha = (255 * a).toInt()
                c.drawText(".", x, y, p)
                x += p.measureText(".")
            }
        }
    }

    @Suppress("unused") private val keepTv: Class<*> = TextView::class.java
}

/**
 * The incoming call's ring: the phone's own ringtone (the choice for True Find's calls), looping, and
 * the web's buzz pattern (400 ms, 220 ms pause, 400 ms, every 2.2 s). A phone on silent stays silent,
 * a phone on vibrate only buzzes.
 */
class Ringer(private val ctx: Context) {
    private var player: MediaPlayer? = null
    private var vib: Vibrator? = null
    private var on = false

    fun start() {
        if (on) return
        on = true
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val mode = am?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL
        if (mode == AudioManager.RINGER_MODE_NORMAL) {
            try {
                // True Find's own ringtone if the member picked it (Settings → Notifications → Sounds, 15 Dec 2026)
                val uri = if (Sounds.trueFindTone(ctx)) Sounds.ringtoneUri(ctx)
                    else RingtoneManager.getActualDefaultRingtoneUri(ctx, RingtoneManager.TYPE_RINGTONE) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
                if (uri != null) {
                    val mp = MediaPlayer()
                    mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    mp.setDataSource(ctx, uri)
                    mp.isLooping = true
                    mp.setOnPreparedListener { if (on && player === it) try { it.start() } catch (e: Throwable) { } }
                    mp.setOnErrorListener { _, _, _ -> true }
                    player = mp
                    mp.prepareAsync()
                }
            } catch (e: Throwable) { player?.let { try { it.release() } catch (x: Throwable) { } }; player = null }
        }
        if (mode != AudioManager.RINGER_MODE_SILENT) {
            try {
                val v = if (Build.VERSION.SDK_INT >= 31) (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
                    else @Suppress("DEPRECATION") (ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)
                vib = v
                val pattern = longArrayOf(0, 400, 220, 400, 1180)
                if (v != null && v.hasVibrator()) {
                    if (Build.VERSION.SDK_INT >= 26) {
                        @Suppress("DEPRECATION")
                        v.vibrate(VibrationEffect.createWaveform(pattern, 0), AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE).build())
                    } else @Suppress("DEPRECATION") v.vibrate(pattern, 0)
                }
            } catch (e: Throwable) { }
        }
    }

    fun stop() {
        on = false
        player?.let { p -> try { if (p.isPlaying) p.stop() } catch (e: Throwable) { }; try { p.release() } catch (e: Throwable) { } }
        player = null
        try { vib?.cancel() } catch (e: Throwable) { }
        vib = null
    }
}
