package app.truefind.android

/** Per-call local feedback; server retries, settlement updates and screen dismissal can overlap. */
internal class CallEndCue {
    private var played = false

    fun take(realDirectCall: Boolean, from: String, status: String, talked: Boolean, explicitExit: Boolean = false): Boolean {
        if (!realDirectCall || played) return false
        val knownCall = from == "active" || from == "ringing"
        val disconnected = status == "ended" || status == "settling" || status == "settle_failed"
        if (!(explicitExit && knownCall) && !(disconnected && (knownCall || talked))) return false
        played = true
        return true
    }
}
