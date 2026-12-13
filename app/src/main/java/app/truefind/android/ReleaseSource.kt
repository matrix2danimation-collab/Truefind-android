package app.truefind.android

import java.net.HttpURLConnection
import java.net.URL

/** Only the release manifest and its GitHub-hosted downloads are used by test builds. */
internal object ReleaseSource {
    const val MAX_APK = 256L * 1024 * 1024
    private val hosts = setOf("github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com")
    fun allowed(url: URL): Boolean = url.protocol == "https" && url.host in hosts &&
        url.userInfo == null && (url.port == -1 || url.port == 443)
    fun open(url: URL): HttpURLConnection {
        require(allowed(url))
        return url.openConnection() as HttpURLConnection
    }
}
