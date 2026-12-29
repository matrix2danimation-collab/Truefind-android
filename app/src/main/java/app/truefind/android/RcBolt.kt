package app.truefind.android

import androidx.core.graphics.drawable.toDrawable

import android.content.Context
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout

/**
 * The green neon Reconnect bolt (owner, 30 Nov: "रिचार्ज होने के बाद जो अमाउंट दिखेगी ना उसके पीछे लगेगा वो" —
 * shown small after every Reconnect count: the chip on the Reconnect tab, the Wallet's Reconnect balance and
 * "3 Reconnects ⚡" in every plan). The picture is the owner's own, cut out of its checkered background
 * (assets/reconnect/bolt.png, 157 × 240).
 */
object RcBolt {
    private const val PATH = "reconnect/bolt.png"
    /** width ÷ height of the picture */
    const val ASPECT = 157f / 240f

    /** the bolt as its own small picture, [hDp] tall */
    fun view(ctx: Context, hDp: Float): ImageView = ImageView(ctx).apply {
        Tf.pic(ctx, PATH)?.let { setImageBitmap(it) }
        scaleType = ImageView.ScaleType.FIT_CENTER
        adjustViewBounds = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        layoutParams = LinearLayout.LayoutParams(Ui.dpi(hDp * ASPECT), Ui.dpi(hDp))
    }

    /** the same picture to put inside a line of text */
    fun drawable(ctx: Context, hDp: Float): Drawable? = Tf.pic(ctx, PATH)?.let {
        it.toDrawable(ctx.resources).apply { setBounds(0, 0, Ui.dpi(hDp * ASPECT), Ui.dpi(hDp)) }
    }

    /**
     * "[text] token" — after a Reconnect count the word "token", small and lowercase (owner, 7 Dec 2026: "रिकनेक्ट का निशान
     * … बैटरी वाला, ये हटा दे … टोकन लिख दे छोटे अक्षरों में"), in place of the green bolt that stood there; in one
     * TextView's text. ([hDp] / [gapDp]: the bolt's size and gap, no longer used.)
     */
    fun after(ctx: Context, text: CharSequence, hDp: Float, gapDp: Float = 4f): CharSequence {
        val s = SpannableStringBuilder(text).append(" ")
        val a = s.length
        // (its number, right before it, says "token" or "tokens")
        s.append(unit(Regex("(\\d+)\\D*$").find(text)?.groupValues?.get(1)?.toIntOrNull() ?: 1))
        s.setSpan(android.text.style.RelativeSizeSpan(0.8f), a, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        return s
    }

    /** the word after a Reconnect count (owner, 7 Dec 2026) */
    const val TOKEN = "token"
    fun unit(n: Int): String = if (n == 1) TOKEN else "${TOKEN}s"
}

/**
 * The Reconnect mark: the bottom bar's lit Reconnect icon (two chat bubbles in the purple gradient). Also beside
 * the "Reconnect" title on its tab (owner, 30 Nov: "नेविगेशन बार में देखो ये लोगो रहा, ये लोगो यहाँ इसके साथ लिखना है").
 */
object RcMark {
    const val SVG = "<svg viewBox=\"0 0 24 24\"><defs><linearGradient id=\"g\" x1=\"0\" y1=\"0\" x2=\"0\" y2=\"1\"><stop offset=\"0\" stop-color=\"#7a5cff\"/><stop offset=\"1\" stop-color=\"#5b3be8\"/></linearGradient></defs>" +
                "<path d=\"M14 9a2 2 0 0 1-2 2H6l-4 4V4a2 2 0 0 1 2-2h8a2 2 0 0 1 2 2z\" fill=\"url(#g)\" stroke=\"url(#g)\" stroke-width=\"1.6\" stroke-linejoin=\"round\"/>" +
                "<path d=\"M18 9h2a2 2 0 0 1 2 2v11l-4-4h-6a2 2 0 0 1-2-2v-1\" fill=\"none\" stroke=\"url(#g)\" stroke-width=\"2\" stroke-linecap=\"round\" stroke-linejoin=\"round\"/></svg>"

    /** the mark as a picture [sizeDp] square */
    fun drawable(sizeDp: Float): Drawable = Tf.svg(SVG, sizeDp)
}
