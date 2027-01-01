package app.truefind.android

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout

/**
 * An empty page (owner, 24 Dec 2026 for the live lists; 28 Dec 2026: every empty room, list and chat): one of the app's 3D
 * friends, what is so right now and one line of what will show here. The same picture everywhere, so every empty page looks alike.
 * (Until 1 Jan 2027 each said "Coming soon": it read as if the app were not finished.)
 */
object ComingSoon {
    fun view(ctx: Context, art: Int, title: String, line: CharSequence, artDp: Float = 200f): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
        setPadding(Ui.dpi(28f), 0, Ui.dpi(28f), 0)
        addView(ImageView(ctx).apply {
            setImageResource(art); adjustViewBounds = true
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(-2, Ui.dpi(artDp)))
        addView(One.title(ctx, title, 24f).apply { gravity = Gravity.CENTER; maxLines = 2 },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(18f) })
        addView(Tf.t(ctx, line, 15f, One.SUB).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(6f) })
    }
}

/** nobody live in the live pages: the kind's own friend and its words ([ComingSoon]) */
object LiveSoon {
    fun title(kind: LiveKind): String = when {
        kind == LiveKind.DANCE -> "No one is dancing right now"
        kind == LiveKind.SING -> "No one is singing right now"
        else -> "No one is live right now"
    }
    fun line(kind: LiveKind): String = when {
        kind == LiveKind.DANCE -> "The next dance will show here."
        kind == LiveKind.SING -> "The next singing room will show here."
        else -> "The next live will show here."
    }

    fun view(ctx: Context, kind: LiveKind): LinearLayout = ComingSoon.view(ctx, kind.art, title(kind), line(kind), 210f)
}
