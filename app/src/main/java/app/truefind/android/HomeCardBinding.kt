package app.truefind.android

/** UI thread only. Both Home rows share a single time allowance per display frame. */
internal class HomeCardBinding {
    private var started: Long? = null

    fun begin(now: Long): Boolean {
        if (started != null) return false
        started = now
        return true
    }

    fun exhausted(now: Long): Boolean = started?.let { now - it >= 4L } ?: false
    fun nextFrame() { started = null }

    /** A fling may jump over whole pages. Never build skipped cards to reach the viewport. */
    fun next(ready: BooleanArray, scroll: Int, width: Int, stride: Int): Int {
        if (ready.isEmpty()) return -1
        val left = (scroll / stride).coerceIn(0, ready.lastIndex)
        val right = ((scroll + width - 1) / stride).coerceIn(left, ready.lastIndex)
        for (i in left..right) if (!ready[i]) return i
        if (right < ready.lastIndex && !ready[right + 1]) return right + 1
        if (left > 0 && !ready[left - 1]) return left - 1
        return -1
    }
}
