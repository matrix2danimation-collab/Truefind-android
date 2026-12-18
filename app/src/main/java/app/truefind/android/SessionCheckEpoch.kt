package app.truefind.android

/** Only the newest session check, including its retries, can update connection state. Main-thread only. */
internal class SessionCheckEpoch {
    enum class Decision { ACCEPT, IGNORE, RESTART }

    private var generation = 0L
    fun begin(): Long = ++generation
    fun invalidate() { generation++ }

    // Bearer values are compared in memory only; never persisted, returned or logged here.
    fun evaluate(request: Long, requestCredential: String, currentCredential: String): Decision = when {
        request != generation || currentCredential.isEmpty() -> Decision.IGNORE
        currentCredential != requestCredential -> Decision.RESTART
        else -> Decision.ACCEPT
    }
}
