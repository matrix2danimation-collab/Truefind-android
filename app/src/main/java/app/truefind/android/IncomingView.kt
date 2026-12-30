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
import org.json.JSONObject

/**
 * Incoming call, over the whole screen: the same purple stage as every call page ([Stage]; owner, 28 Dec 2026, his pick 12 C) —
 * "Incoming voice call" on top, the caller standing on the stage with soft moving rings, and in the white sheet the name, the
 * city, "is calling you...", the red Decline and the purple animated Accept.
 */
@SuppressLint("ViewConstructor")
internal class IncomingView(ctx: Context, private val call: JSONObject, private val onAccept: () -> Unit, private val onDecline: () -> Unit) : Stage.Page(ctx) {
    private val video = Tf.s(call, "type") == "video"
    private val noteText = CallKit.t(ctx, "", 13.5f, One.AMBER, 700)
    private val declineBox: LinearLayout
    private val acceptBox: LinearLayout
    private val acceptPulse = CallPulse(ctx, video)
    private val acceptBusy = FrameLayout(ctx)
    private val acceptLabel = CallKit.t(ctx, "Accept", 14f, One.INK, 700)
    private var raw = ""   // (before init: the voice page is bound there)
    var busy = false
        set(v) { field = v; paintBusy() }

    init {
        val who = CallKit.firstName(Tf.s(call, "caller_name")).ifEmpty { "Someone" }
        contentDescription = "Incoming ${if (video) "video" else "voice"} call from $who"
        val rate = Tf.n(call, "rate_coins").toInt()
        val iPay = rate > 0 && Tf.s(call, "payer_id").let { it.isNotEmpty() && it == Tf.s(call, "callee_id") }
        words(title, "Incoming ${if (video) "video" else "voice"} call")
        (title.parent as? View)?.let { t -> (t.layoutParams as? LayoutParams)?.apply { leftMargin = Ui.dpi(One.SIDE); rightMargin = Ui.dpi(One.SIDE) } }
        // a girl's call to a boy is paid by him (owner, 2 Dec 2026): he sees the price before he answers
        words(sub, if (iPay) "$rate coins/min" else "True Find")
        waveL.visibility = GONE; waveR.visibility = GONE
        words(name, who)
        words(line, Tf.s(call, "caller_city"))
        sheet.setPadding(Ui.dpi(34f), Ui.dpi(20f), Ui.dpi(34f), Ui.dpi(20f))
        val at = sheet.indexOfChild(buttons)
        if (video) sheet.addView(CallingDots(ctx), at, Tf.ll(t = 5f)) else sheet.addView(View(ctx), at, Tf.ll(1, 0))
        noteText.apply {
            gravity = Gravity.CENTER
            background = Tf.box(One.AMBER_BG, 14f)
            setPadding(Ui.dpi(14f), Ui.dpi(9f), Ui.dpi(14f), Ui.dpi(9f))
            maxWidth = Ui.dpi(320f)
            visibility = GONE
        }
        sheet.addView(noteText, at + 1, Tf.ll(g = Gravity.CENTER_HORIZONTAL, t = 12f))

        // Accept / Decline
        val row = Tf.row(ctx, Gravity.TOP).apply { clipChildren = false }
        declineBox = Tf.col(ctx, Gravity.CENTER_HORIZONTAL)
        val dec = ImageView(ctx).apply {
            setImageDrawable(CallKit.svg(CallKit.PHONE, 32f)); rotation = 135f; scaleType = ImageView.ScaleType.CENTER
            background = Tf.circle(CallKit.RED)
        }
        declineBox.addView(dec, Tf.ll(Ui.dpi(72f), Ui.dpi(72f)))
        declineBox.addView(CallKit.t(ctx, "Decline", 14f, One.INK, 700), Tf.ll(t = 9f))
        declineBox.contentDescription = "Decline call"
        declineBox.setOnClickListener { if (!busy) onDecline() }
        press(declineBox)
        row.addView(declineBox)
        row.addView(View(ctx), Tf.ll(0, 1, 1f))
        acceptBox = Tf.col(ctx, Gravity.CENTER_HORIZONTAL).apply { clipChildren = false }
        val ab = FrameLayout(ctx).apply { clipChildren = false }
        ab.addView(acceptPulse, LayoutParams(Ui.dpi(72f), Ui.dpi(72f)))
        acceptBusy.background = Tf.circle(CallKit.BLUE)
        acceptBusy.addView(TfLoader(ctx, 30f, Color.WHITE), LayoutParams(Ui.dpi(30f), Ui.dpi(30f), Gravity.CENTER))
        acceptBusy.visibility = GONE
        ab.addView(acceptBusy, LayoutParams(Ui.dpi(72f), Ui.dpi(72f)))
        acceptBox.addView(ab, Tf.ll(Ui.dpi(72f), Ui.dpi(72f)))
        acceptBox.addView(acceptLabel, Tf.ll(t = 9f))
        acceptBox.contentDescription = "Accept call"
        acceptBox.setOnClickListener { if (!busy) onAccept() }
        press(acceptBox)
        row.addView(acceptBox)
        buttons.addView(row, LayoutParams(-1, -2))
        (buttons.layoutParams as LinearLayout.LayoutParams).topMargin = Ui.dpi(22f)
        sheet.addView(CallKit.safeLine(ctx), Tf.ll(Tf.M, Tf.W, t = 16f))
        if (!video) {
            voice(true)
            sheet.setPadding(Ui.dpi(34f), Ui.dpi(16f), Ui.dpi(34f), Ui.dpi(14f))
            (buttons.layoutParams as LinearLayout.LayoutParams).topMargin = Ui.dpi(4f)
            bindVoice()
        }
        enter()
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

    fun setPhoto(raw0: String) { raw = raw0; if (video) person.set(raw0) else bindVoice() }
    /** an incoming voice call: the white page with both of us, like the call itself (owner, 30 Dec 2026) */
    private fun bindVoice() {
        val who = CallKit.firstName(Tf.s(call, "caller_name")).ifEmpty { "Someone" }
        val pay = Tf.s(call, "payer_id").let { it.isNotEmpty() && it == Tf.s(call, "callee_id") }
        wait?.bind("Incoming voice call", who, listOf(Tf.s(call, "caller_city"), if (busy) "Connecting…" else "is calling you…").filter { it.isNotEmpty() }.joinToString("\n"),
            who, if (pay) Tf.n(call, "rate_coins").toInt() else 0, raw, CallPair.mine(context), if (busy) 0 else -1)
    }

    fun note(text: String) {
        noteText.text = text
        noteText.visibility = if (text.isEmpty()) GONE else VISIBLE
    }

    private fun paintBusy() {
        if (!video) bindVoice()
        rings.on = !busy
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
