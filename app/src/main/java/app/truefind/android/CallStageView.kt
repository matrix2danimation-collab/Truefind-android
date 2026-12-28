package app.truefind.android

import android.annotation.SuppressLint
import android.content.Context
import android.view.View

/** "Finding someone…" / "Calling Riya…" from Explore: the same page as Random Match's ([FindingPage]), kept and shown again. */
@SuppressLint("ViewConstructor")
internal class CallStageView(ctx: Context) : FindingPage(ctx) {
    var onCancel: (() -> Unit)? = null

    /** [stage]: "search" (it can be stopped) or "calling"; [face]: the picture of the one who is called, or mine while it searches */
    fun show(stage: String, type: String, rate: Int, face: String, name: String) {
        bind(stage, type, rate, listOf(face), name, null, if (stage == "search") ({ onCancel?.invoke() }) else null)
        if (visibility != View.VISIBLE) { visibility = View.VISIBLE; enter() }
    }
    fun hide() { visibility = View.GONE }
}
