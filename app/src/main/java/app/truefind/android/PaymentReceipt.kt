package app.truefind.android

/** Both fresh grants and verified replays are final. A transport success alone is inconclusive. */
internal object PaymentReceipt {
    fun confirmed(ok: Any?, pending: Any?, kind: Any?, granted: Any?): Boolean =
        ok == true && (pending == null || pending == false) &&
            (kind == "coins" || kind == "plan") && granted is Boolean
}
