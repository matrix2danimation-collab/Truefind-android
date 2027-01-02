package app.truefind.android

/** Remove credentials and contact data before diagnostic strings enter a saved batch. */
internal object DiagnosticPrivacy {
    private val controls = Regex("""[\p{Cntrl}]+""")
    private val bearer = Regex("""(?i)\bBearer\s+[\w.+/=-]+""")
    private val field = Regex("""(?i)\b(?:access_token|refresh_token|token|otp|password|passcode|authorization|api[-_]?key|signature|phone|mobile|upi|email)["']?\s*[:=]\s*["']?[^&\s"',}]+""")
    private val query = Regex("""[?&][^\s#]*""")
    private val contact = Regex("""[\w.%+-]+@[\w.-]+""")
    private val phone = Regex("""(?<!\d)\+?\d(?:[ ()-]?\d){9,14}(?!\d)""")
    private val jwt = Regex("""\beyJ[\w-]+\.[\w-]+\.[\w-]+""")

    fun clean(value: String, limit: Int): String {
        var s = controls.replace(value.take(4096), " ")
        for (pattern in listOf(bearer, jwt, field, query, contact, phone)) s = pattern.replace(s, "…")
        return s.trim().take(limit)
    }
}
