package app.truefind.android

internal object RecoveryPolicy {
    fun restartDue(waitMs: Long, barrierMs: Long, attempts: Int, active: Boolean): Boolean =
        active && attempts >= 2 && waitMs >= 3500L && barrierMs >= 700L

    /** frames had to be drawn by hand ([FrameRescue.draw]) again and again: the phone's frame signal is gone for good, and a page
     *  that moves once a second is no better than one that stands still. [at]: when they were drawn, the newest last */
    fun signalGone(at: List<Long>): Boolean = at.size >= 3 && at.last() - at[at.size - 3] <= 20_000L
}

/** Main-thread only. Null = request a link. Empty = try another photo during a short 404 cooldown. */
internal class PhotoLinkCache(private val clock: () -> Long) {
    private data class Entry(val value: String, val until: Long)
    private val links = LinkedHashMap<String, Entry>()
    fun clear() = links.clear()
    operator fun get(raw: String): String? {
        val entry = links[raw] ?: return null
        if (clock() < entry.until) return entry.value
        links.remove(raw)
        return null
    }

    fun record(raw: String, url: String, status: Int, started: Long) {
        val entry = when {
            status == 404 -> Entry("", clock() + 30_000L)
            status in 200..299 && url.isNotBlank() -> Entry(url, started + 3_300_000L)
            else -> return
        }
        links[raw] = entry
        if (links.size > 512) links.remove(links.keys.first())
    }
}
