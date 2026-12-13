package app.truefind.android

import org.junit.Assert.*
import org.junit.Test
import java.net.URL

class ReleaseSourceTest {
    @Test fun allowOnlyTrustedReleaseHosts() {
        assertTrue(ReleaseSource.allowed(URL("https://github.com/releases")))
        assertTrue(ReleaseSource.allowed(URL("https://release-assets.githubusercontent.com/file")))
        assertFalse(ReleaseSource.allowed(URL("http://github.com/")))
        assertFalse(ReleaseSource.allowed(URL("https://example.org/")))
        assertFalse(ReleaseSource.allowed(URL("https://github.com:8443/")))
    }
}
