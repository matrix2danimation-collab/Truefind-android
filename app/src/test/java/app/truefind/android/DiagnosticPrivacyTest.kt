package app.truefind.android

import org.junit.Assert.assertEquals
import org.junit.Test

class DiagnosticPrivacyTest {
    @Test fun redactsBeforeTruncation() {
        assertEquals("…", DiagnosticPrivacy.clean("Bearer abc.xyz", 5))
        assertEquals("… …", DiagnosticPrivacy.clean("OTP=123456 example@bank", 80))
        assertEquals("…", DiagnosticPrivacy.clean("+91 90000 00000", 80))
        assertEquals("…", DiagnosticPrivacy.clean("eyJabc.abc.xyz", 80))
        assertEquals("page…", DiagnosticPrivacy.clean("page?secret=abc&more=123", 80))
    }
    @Test fun keepsUsefulContext() {
        assertEquals("GET 503", DiagnosticPrivacy.clean("GET\n503", 80))
        assertEquals("Live", DiagnosticPrivacy.clean("Live Rooms", 4))
    }
}
