package app.truefind.android.login

import android.annotation.SuppressLint
import android.content.Context

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint

import android.graphics.BitmapFactory

import android.view.View

import android.widget.ImageView
import kotlin.math.min
import kotlin.math.roundToInt

@SuppressLint("ViewConstructor")
internal class ApprovedWelcomeStep(ctx: Context, private val page: WelcomePage) : WelcomeStep(ctx) {
    private val artwork = object : View(ctx) {
        // Exclude the captured system bars, retaining the original artwork pixels.
        private val picture = ctx.assets.open("login/welcome-4988.webp.b64").use { input ->
            val bytes = android.util.Base64.decode(input.readBytes(), android.util.Base64.DEFAULT)
            val source = checkNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
            Bitmap.createBitmap(source, 0, 84, 864, 1404)
        }
        private val brush = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            shader = android.graphics.BitmapShader(picture,
                android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
        }
        override fun onDraw(canvas: Canvas) {
            // Extend only pastel edge pixels into spare space on taller displays.
            canvas.save()
            canvas.translate(leftInset, topInset)
            canvas.scale(fit, fit)
            canvas.drawRect(-leftInset / fit, -topInset / fit, (width - leftInset) / fit, (height - topInset) / fit, brush)
            canvas.restore()
        }
    }
    private val start = android.widget.Button(ctx).apply {
        background = null
        stateListAnimator = null
        contentDescription = "Get started"
        isEnabled = false
        setOnClickListener { if (isEnabled) page.go("login") }
    }
    private var fit = 1f
    private var leftInset = 0f
    private var topInset = 0f

    init {
        artwork.contentDescription = "True Find. Live Voice Rooms. Real Indian Friends. Instant Connect. " +
            "Make your FIRST TRUE friend. Real voices. Real conversations. Anytime. Safe & Private. 10,000+ live talks daily."
        addView(artwork)
        addView(start)
    }

    override fun setLive(v: Boolean) { start.isEnabled = v }
    override fun appVisible(v: Boolean) = Unit
    override fun dispose() { start.isEnabled = false }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = View.MeasureSpec.getSize(widthMeasureSpec)
        val h = View.MeasureSpec.getSize(heightMeasureSpec)
        fit = min(w / 864f, h / 1404f).coerceAtLeast(0.001f)
        leftInset = (w - 864f * fit) / 2
        topInset = (h - 1404f * fit) / 2
        fun exact(n: Int) = View.MeasureSpec.makeMeasureSpec(n, View.MeasureSpec.EXACTLY)
        artwork.measure(exact(w), exact(h))
        start.measure(exact((581 * fit).roundToInt()), exact((95 * fit).roundToInt()))
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        artwork.layout(0, 0, r - l, b - t)
        val x = (leftInset + 141 * fit).roundToInt()
        val y = (topInset + (1313 - 84) * fit).roundToInt()
        start.layout(x, y, x + start.measuredWidth, y + start.measuredHeight)
    }
}

private fun motionAsset(ctx: Context, name: String): Bitmap =
    ctx.assets.open("login/motion/$name.webp").use { stream ->
        checkNotNull(BitmapFactory.decodeStream(stream)).apply { density = Bitmap.DENSITY_NONE }
    }

internal class SeatedLoginArt(ctx: Context) : ImageView(ctx) {
    init {
        adjustViewBounds = true
        scaleType = ScaleType.FIT_CENTER
        setImageBitmap(motionAsset(ctx, "chair"))
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    fun play(@Suppress("UNUSED_PARAMETER") enabled: Boolean) = Unit
}
