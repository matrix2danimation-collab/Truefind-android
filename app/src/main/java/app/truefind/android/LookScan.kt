package app.truefind.android

import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.TextView

/**
 * Test phone only (owner, 30 Dec 2026: "पूरी एप्लीकेशन की एक जैसी ब्रांडिंग"): writes down how every page looks — each text's
 * size, letters and colour, each button's size, corner and fill — so the whole app can be measured, not guessed.
 * One line per different thing and page, tag TFLOOK; the picture sets keep them as look.txt.
 */
internal object LookScan {
    private val said = HashSet<String>()
    fun scan(root: View, page: String) { try { walk(root, 1f, page, "") } catch (_: Throwable) { } }

    private fun hex(c: Int) = String.format("#%08X", c).let { if (it.startsWith("#FF")) "#" + it.substring(3) else it }
    private fun say(s: String) { if (said.add(s)) android.util.Log.i("TFLOOK", s) }
    private fun face(t: TextView): String {
        val f = t.typeface
        return when (f) {
            null -> "phone"
            HD.fredoka(t.context) -> "Fredoka"
            Ui.bold -> "LatoB"
            Ui.regular -> "Lato"
            Ui.black -> "Black"
            Ui.boldItalic -> "LatoBI"
            else -> if (f.isBold) "otherB" else "other"
        }
    }
    private fun fill(v: View): String = when (val b = v.background) {
        null -> "-"
        is ColorDrawable -> hex(b.color)
        is GradientDrawable -> if (android.os.Build.VERSION.SDK_INT < 24) "?" else {
            val many = b.colors
            val c = if (many != null) many.joinToString(">") { hex(it) } else b.color?.defaultColor?.let { hex(it) } ?: "none"
            val r = try { b.cornerRadius } catch (e: Throwable) { -1f }
            "$c r${Math.round(r / Ui.density)}"
        }
        else -> b.javaClass.simpleName
    }
    private fun walk(v: View, alpha: Float, page: String, ground: String) {
        if (v.visibility != View.VISIBLE || v.width == 0 || v.height == 0) return
        val a = alpha * v.alpha
        if (a < .3f) return
        val r = Rect()
        if (!v.getGlobalVisibleRect(r)) return
        val f = fill(v)
        val g = if (f == "-" || f.startsWith("none") || f.startsWith("#00")) ground else f
        val at = "${Math.round(r.left / Ui.density)},${Math.round(r.top / Ui.density)}"
        if (v is TextView && v.text.isNotBlank()) {
            val s = v.text.toString().replace('\n', ' ').replace('|', '/').trim().take(40)
            say("T | $page | $s | ${Math.round(v.textSize / Ui.density * 10) / 10f} | ${face(v)} | ${hex(v.currentTextColor)} | on $g | $at")
        }
        if (v.isClickable && f != "-") {
            val name = (v.contentDescription ?: (v as? TextView)?.text ?: "").toString().replace('\n', ' ').take(30)
            say("B | $page | $name | ${Math.round(v.width / Ui.density)}x${Math.round(v.height / Ui.density)} | $f | $at")
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i), a, page, g)
    }
}
