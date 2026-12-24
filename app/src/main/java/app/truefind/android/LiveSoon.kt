package app.truefind.android

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout

/**
 * "Coming soon" in the live pages (owner, 24 Dec 2026): when a kind of room has no one live, its list shows this — the kind's own
 * 3D friend, "Coming soon" and one line under it. The same picture for Live, Singing and Live Dance, so every empty room looks alike.
 */
object LiveSoon {
    fun line(kind: LiveKind): String = when {
        kind == LiveKind.DANCE && LiveDanceScreen.SOON -> "A new Live Dance is on its way."
        kind == LiveKind.DANCE -> "No one is dancing right now. The next dance will show here."
        kind == LiveKind.SING -> "No one is singing right now. The next singing room will show here."
        else -> "No one is live right now. The next live will show here."
    }

    fun view(ctx: Context, kind: LiveKind): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
        setPadding(Ui.dpi(28f), 0, Ui.dpi(28f), 0)
        addView(ImageView(ctx).apply {
            setImageResource(kind.art); adjustViewBounds = true
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(-2, Ui.dpi(210f)))
        addView(One.title(ctx, "Coming soon", 24f).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(18f) })
        addView(Tf.t(ctx, line(kind), 15f, One.SUB).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(6f) })
    }
}
