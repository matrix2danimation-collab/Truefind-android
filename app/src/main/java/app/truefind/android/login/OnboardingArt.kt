package app.truefind.android.login

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import app.truefind.android.T36
import app.truefind.android.Ui

/** Owner-approved onboarding artwork, decoded without downsampling. Native controls remain separate. */
internal object OnboardingArt {
    private data class Crop(val asset: String, val x: Int, val y: Int, val w: Int, val h: Int)
    private val crops = mapOf(
        "mobile_header" to Crop("mobile_reference.webp", 148, 318, 758, 969),
        "brand" to Crop("onboarding_reference.webp", 205, 166, 130, 27),
        // cut from the same approved design, without the buttons painted on it (a piece of its green tick, its camera and
        // "Add Photo" showed on the page beside the real ones; 23 Dec 2026)
        "male_card" to Crop("male_card.webp", 0, 0, 208, 272),
        "female_card" to Crop("female_card.webp", 0, 0, 208, 272),
        "male_phone" to Crop("onboarding_reference.webp", 855, 236, 348, 286),
        "mobile" to Crop("mobile_reference.webp", 245, 448, 570, 650),
        "male" to Crop("onboarding_reference.webp", 260, 236, 310, 296),
        "male_portrait" to Crop("male_portrait.webp", 0, 0, 398, 398),
        "female" to Crop("onboarding_female.webp", 190, 158, 580, 605),
        "female_phone" to Crop("onboarding_female.webp", 1080, 158, 495, 605),
        "female_portrait" to Crop("female_portrait.webp", 0, 0, 420, 420)
    )
    private val cache = HashMap<String, Bitmap>()
    fun bitmap(ctx: Context, key: String): Bitmap? {
        cache[key]?.let { return it }
        val c = crops[key] ?: return null
        return runCatching {
            val source = ctx.assets.open("login/" + c.asset).use { BitmapFactory.decodeStream(it) } ?: return null
            val b = Bitmap.createBitmap(source, c.x, c.y, c.w, c.h)
            if (b !== source) source.recycle()
            cache[key] = b
            b
        }.getOrNull()
    }
    fun set(view: ImageView, key: String) {
        if (view.tag == key) return
        view.setImageBitmap(bitmap(view.context, key))
        view.tag = key
    }
    fun image(ctx: Context, key: String): ImageView = ImageView(ctx).apply {
        scaleType = ImageView.ScaleType.FIT_CENTER
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        set(this, key)
    }
    fun genderHero(gender: String) = if (gender == "female") "female" else "male"
    fun portrait(gender: String) = if (gender == "female") "female_portrait" else "male_portrait"

    /** Native brand row, artwork and readable native title; the scrollable form is WK.page. */
    fun header(ctx: Context, step: Int, title: String, subtitle: String, picture: View,
               height: Float, onBack: () -> Unit): LinearLayout {
        val col = LK.col(ctx, Gravity.CENTER_HORIZONTAL).apply {
            setBackgroundColor(Color.WHITE)
            setPadding(Ui.dpi(24f), Ui.dpi(28f), Ui.dpi(24f), 0)
        }
        val row = LK.row(ctx)
        val logo = image(ctx, "brand").apply { contentDescription = "TrueFind"; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES }
        row.addView(logo, LK.lp(Ui.dpi(97f), Ui.dpi(23f)))
        row.addView(View(ctx), LK.lp(0, 1, weight = 1f))
        if (step >= 3) row.addView(T36.t(ctx, "Step $step of 5", 12f, T36.MUT, 500).apply {
            background = CssBox(LK.c("#F4F4F5"), 999f)
            setPadding(Ui.dpi(10f), Ui.dpi(5f), Ui.dpi(10f), Ui.dpi(5f))
        })
        col.addView(row, LK.lp(-1, -2))
        col.addView(picture, LK.lp(-1, Ui.dpi(height), t = 22f))
        col.addView(T36.t(ctx, title, 25f, T36.INK, 900, 1.15f).apply { gravity = Gravity.CENTER }, LK.lp(-1, -2, t = 10f))
        col.addView(T36.t(ctx, subtitle, 14f, T36.MUT, 400, 1.35f).apply { gravity = Gravity.CENTER }, LK.lp(-1, -2, t = 5f))
        return col
    }
}
