package app.truefind.android.login

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Owner-approved 18 Dec welcome artwork. The original WebP is packaged unchanged;
 * only the interior of its presentation mockup is drawn, without the outer phone
 * card, drop shadow or decorative watermark. The single native button opens
 * the existing number screen, leaving OTP, consent and signup unchanged.
 */
@SuppressLint("ViewConstructor")
internal class ApprovedWelcomeStep(ctx: Context, private val page: WelcomePage) : WelcomeStep(ctx) {
    private val artwork = ImageView(ctx).apply {
        scaleType = ImageView.ScaleType.FIT_XY
        contentDescription = "True Find. Make your first true friend. Real voices. Real conversations. Anytime."
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
    }
    private val start = ImageButton(ctx).apply {
        scaleType = ImageView.ScaleType.FIT_XY
        setPadding(0, 0, 0, 0)
        background = null
        contentDescription = "Get started"
        isFocusable = true
        isEnabled = false
        setOnClickListener { if (isEnabled) page.go("login") }
    }
    private var scale = 1f
    private var originX = 0
    private var originY = 0

    init {
        setBackgroundColor(Color.WHITE)
        val image = ctx.assets.open("login/approved_welcome.webp").use {
            checkNotNull(BitmapFactory.decodeStream(it))
        }
        // Source reference: 952 x 2048. The white screen panel is 779 x 1672.
        // Preserve exact pixels of logo, avatars, copy and button, with no extra mockup padding.
        artwork.setImageBitmap(Bitmap.createBitmap(image, 138, 318, 779, 1244))
        start.setImageBitmap(Bitmap.createBitmap(image, 190, 1646, 676, 130))
        image.recycle()
        addView(artwork)
        addView(start)
    }

    override fun setLive(v: Boolean) { start.isEnabled = v }

    private fun px(n: Int) = (n * scale).roundToInt()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = View.MeasureSpec.getSize(widthMeasureSpec)
        val h = View.MeasureSpec.getSize(heightMeasureSpec)
        scale = min(w / 779f, h / 1672f)
        originX = (w - px(779)) / 2
        originY = (h - px(1672)) / 2
        fun exact(n: Int) = View.MeasureSpec.makeMeasureSpec(px(n).coerceAtLeast(0), View.MeasureSpec.EXACTLY)
        artwork.measure(exact(779), exact(1244))
        start.measure(exact(676), exact(130))
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val artY = originY + px(64)
        artwork.layout(originX, artY, originX + artwork.measuredWidth, artY + artwork.measuredHeight)
        val bx = originX + px(52)
        val by = originY + px(1392)
        start.layout(bx, by, bx + start.measuredWidth, by + start.measuredHeight)
    }
}
