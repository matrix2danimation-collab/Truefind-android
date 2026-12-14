package app.truefind.android

import android.widget.TextView
import androidx.annotation.StringRes

internal fun TextView.showLabel(@StringRes label: Int, vararg values: Any?) {
    text = resources.getString(label, *values)
}
