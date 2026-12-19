package app.truefind.android

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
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
 * "Finding someone…" / "Calling Riya…" — the native copy of the web's
 * CallStageScreen (white page, round photo with lilac pulses, purple panel
 * at the bottom with the red Cancel button while searching).
 */
@SuppressLint("ViewConstructor")
class CallStageView(ctx: Context) : FrameLayout(ctx) {
    // Night Highlights: the phone's button strip under this screen is dark while it shows
    override fun onVisibilityAggregated(isVisible: Boolean) { super.onVisibilityAggregated(isVisible); CallKit.nightShown(this, isVisible, CallKit.N_CARD) }
    override fun onDetachedFromWindow() { CallKit.nightShown(this, false); super.onDetachedFromWindow() }
    // Night Highlights (owner, 11 Dec 2026): white words on the dark night page, lavender brand, dark panel
    private val INK = CallKit.N_INK; private val SUB = CallKit.N_SUB; private val PURPLE = CallKit.N_BRAND
    private val LILAC = CallKit.N_ACC; private val LILAC_TEXT = CallKit.N_CHIP; private val GREEN = Ui.c("#22C55E")
    private val RED = Ui.c("#FF3B30"); private val PANEL = CallKit.N_CARD; private val LAV2 = CallKit.N_CARD

    private val kind: TextView
    private val photo: ImageView
    private val line: TextView
    private val sub: TextView
    private val status: TextView
    private val cancelBox: LinearLayout
    private val spacer: View
    private val pulses: PulseView
    private val callWave = CallPortraitWave(ctx, CallKit.N_BRAND)
    var onCancel: (() -> Unit)? = null

    init {
        background = CallKit.nightPage()
        isClickable = true // nothing under it can be tapped
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; clipChildren = false }
        addView(col, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))

        // top: title + kind, "100% Safe & Secure" on the right
        val top = FrameLayout(ctx).apply { setPadding(Ui.dpi(16f), Ui.dpi(14f), Ui.dpi(16f), 0); minimumHeight = Ui.dpi(48f) }
        val mid = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        mid.addView(Ui.text(ctx, "True Find", 23f, PURPLE))
        kind = Ui.text(ctx, "", 11.5f, SUB).apply { setPadding(0, Ui.dpi(2f), 0, 0) }
        mid.addView(kind)
        top.addView(mid, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
        val safe = CallKit.safeBadge(ctx)
        top.addView(safe, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.CENTER_VERTICAL))
        col.addView(top)

        // middle: photo with pulses, text
        val center = LinearLayout(ctx).apply { clipChildren = false; orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(Ui.dpi(24f), 0, Ui.dpi(24f), 0) }
        val ph = FrameLayout(ctx).apply { clipChildren = false }
        pulses = PulseView(ctx, LILAC)
        ph.addView(pulses, LayoutParams(Ui.dpi(140f), Ui.dpi(140f), Gravity.CENTER))
        ph.addView(callWave, LayoutParams(-1, -1))
        photo = ImageView(ctx).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(LAV2); setStroke(Ui.dpi(4f), CallKit.N_CARD) }
            setPadding(Ui.dpi(4f), Ui.dpi(4f), Ui.dpi(4f), Ui.dpi(4f))
            elevation = Ui.dp(8f)
        }
        ph.addView(photo, LayoutParams(Ui.dpi(140f), Ui.dpi(140f), Gravity.CENTER))
        center.addView(ph, LinearLayout.LayoutParams(Ui.dpi(220f), Ui.dpi(179f)).apply { bottomMargin = Ui.dpi(18f) })
        line = Ui.text(ctx, "", 24f, INK).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.2f); maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END }
        center.addView(line)
        sub = Ui.text(ctx, "", 14f, SUB, false).apply { gravity = Gravity.CENTER; setPadding(0, Ui.dpi(6f), 0, 0) }
        center.addView(sub)
        col.addView(center, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        // bottom panel
        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            background = GradientDrawable().apply {
                setColor(PANEL)
                cornerRadii = floatArrayOf(Ui.dp(32f), Ui.dp(32f), Ui.dp(32f), Ui.dp(32f), 0f, 0f, 0f, 0f)
            }
            setPadding(Ui.dpi(22f), Ui.dpi(22f), Ui.dpi(22f), Ui.dpi(26f))
        }
        status = Ui.text(ctx, "", 12.5f, LILAC_TEXT, false).apply {
            compoundDrawablePadding = Ui.dpi(7f)
            setCompoundDrawablesWithIntrinsicBounds(GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(GREEN); setSize(Ui.dpi(7f), Ui.dpi(7f)) }, null, null, null)
        }
        panel.addView(status)
        cancelBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        val btn = ImageView(ctx).apply {
            setImageDrawable(PathIcon(PathIcon.PHONE, Color.WHITE, 30f))
            rotation = 135f
            scaleType = ImageView.ScaleType.CENTER
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(RED); setStroke(Ui.dpi(3f), Color.WHITE) }
            setOnClickListener { onCancel?.invoke() }
            contentDescription = "Cancel"
        }
        Ui.pressable(btn, 0.94f)
        cancelBox.addView(btn, LinearLayout.LayoutParams(Ui.dpi(72f), Ui.dpi(72f)))
        cancelBox.addView(Ui.text(ctx, "Cancel", 13f, Color.WHITE).apply { setPadding(0, Ui.dpi(8f), 0, 0) })
        panel.addView(cancelBox, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = Ui.dpi(14f) })
        spacer = View(ctx)
        panel.addView(spacer, LinearLayout.LayoutParams(1, Ui.dpi(96f)).apply { topMargin = Ui.dpi(14f) })
        col.addView(panel, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
    }

    /** stage: "search" or "calling" */
    fun show(stage: String, type: String, rate: Int, face: Bitmap?, name: String) {
        val video = type == "video"
        kind.showLabel(R.string.label_call_stage_view_call_coins_min, if (video) "Video" else "Voice", rate)
        val who = name.trim().split(Regex("\\s+")).firstOrNull().orEmpty()
        if (stage == "search") {
            line.text = if (video) "Finding a video partner…" else "Finding someone to talk…"
            sub.setText(R.string.label_call_stage_view_only_people_who_are_online_right) // (no "free" / "busy" words — owner, 23 Nov evening)
            status.setText(R.string.label_call_stage_view_searching)
            cancelBox.visibility = View.VISIBLE; spacer.visibility = View.GONE
        } else {
            line.text = if (who.isNotEmpty()) "Calling $who…" else "Calling…"
            sub.setText(R.string.label_call_stage_view_please_wait_a_moment)
            status.setText(R.string.label_call_stage_view_connecting)
            cancelBox.visibility = View.GONE; spacer.visibility = View.VISIBLE
        }
        if (face != null) {
            photo.scaleType = ImageView.ScaleType.CENTER_CROP
            photo.setImageBitmap(face)
        } else {
            photo.scaleType = ImageView.ScaleType.CENTER
            photo.setImageDrawable(PathIcon(if (video) PathIcon.VIDEO else PathIcon.PHONE, PURPLE, 52f))
        }
        val calling = stage == "calling"
        callWave.visibility = if (calling) View.VISIBLE else View.GONE
        pulses.visibility = if (calling) View.GONE else View.VISIBLE
        if (calling) pulses.stop() else pulses.start()
        if (visibility != View.VISIBLE) {
            visibility = View.VISIBLE
            alpha = 0f; scaleX = 0.97f; scaleY = 0.97f
            animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(400).start()
        }
    }

    fun hide() {
        pulses.stop()
        visibility = View.GONE
    }

    /** Two lilac circles growing and fading (dcsPulse 1.5 s, second one .75 s later). */
    private class PulseView(ctx: Context, private val color: Int) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        private var t = 0f
        private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1500; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
            addUpdateListener { t = it.animatedValue as Float; invalidate() }
        }
        private var requested = false
        private var visibleToUser = false
        private fun syncAnimation() {
            val motion = android.os.Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled()
            if (requested && visibleToUser && motion) {
                if (!anim.isStarted) anim.start()
            } else if (anim.isStarted) anim.cancel()
        }
        override fun onVisibilityAggregated(isVisible: Boolean) {
            super.onVisibilityAggregated(isVisible)
            visibleToUser = isVisible
            syncAnimation()
        }
        override fun onDetachedFromWindow() {
            visibleToUser = false
            anim.cancel()
            super.onDetachedFromWindow()
        }
        fun start() { requested = true; syncAnimation() }
        fun stop() { requested = false; anim.cancel() }
        override fun onDraw(c: Canvas) {
            val r = width / 2f
            for (i in 0..1) {
                val f = (t + i * 0.5f) % 1f
                val e = 1f - (1f - f) * (1f - f)   // ease-out
                p.color = color
                p.style = Paint.Style.STROKE; p.strokeWidth = Ui.dp(1.5f)   // Night Highlights: thin rings
                p.alpha = (0.75f * (1f - e) * 255).toInt()
                c.drawCircle(r, r, r * (1f + 0.75f * e), p)
            }
        }
    }
}
