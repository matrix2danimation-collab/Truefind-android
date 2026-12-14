package app.truefind.android

import androidx.core.net.toUri

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

/**
 * Test builds only: when GitHub has built a newer APK, the app says
 * "Update available" with an Update button. Tapping it downloads the new
 * version inside the app and opens Android's install screen — no file is
 * left in the phone's Downloads. (Not for the Play Store version: there the
 * Play Store updates the app.)
 */
class Updater(private val activity: Activity) {
    private val main = Handler(Looper.getMainLooper())
    private var lastCheck = 0L
    private var showing = false
    /** a call is ringing / on, or the app was opened for one: no "Update available" box over it (asked again later) */
    var holdOff: () -> Boolean = { false }
    private var pendingApk: File? = null

    private val dir get() = File(activity.cacheDir, "updates")
    private val expectedApk get() = BuildConfig.UPDATE_INFO_URL.substringBeforeLast('/') +
        if (BuildConfig.PREVIEW) "/TrueFind-preview.apk" else "/TrueFind-test.apk"

    /** Called when the app comes to the screen; asks GitHub at most every 10 minutes. */
    fun check() {
        if (!BuildConfig.SELF_UPDATE || showing || holdOff()) return
        // came back from "Allow from this source": carry on with the install
        pendingApk?.let { if (canInstall()) { pendingApk = null; install(it); return } }
        val now = System.currentTimeMillis()
        if (now - lastCheck < 10 * 60 * 1000) return
        lastCheck = now
        if (pendingApk == null) dir.listFiles()?.forEach { it.delete() } // old downloads
        thread {
            val info = fetchJson(BuildConfig.UPDATE_INFO_URL).second ?: return@thread
            val code = info.optInt("versionCode", 0)
            val url = info.optString("apk", "")
            if (code > BuildConfig.VERSION_CODE && url == expectedApk) main.post { offer(url) }
        }
    }

    /**
     * Settings → Check for update: asks GitHub now (no 10-minute wait) and always answers —
     * the Update box, "You have the latest version", or that it couldn't check.
     */
    fun checkNow() {
        if (!BuildConfig.SELF_UPDATE) { say("Updates come from the Play Store."); return }
        if (showing) return
        lastCheck = System.currentTimeMillis()
        say("Checking for update…")
        thread {
            val (_, info) = fetchJson(BuildConfig.UPDATE_INFO_URL)
            main.post {
                when {
                    info == null -> say("Couldn't check right now. Please check your internet and try again.")
                    else -> {
                        val code = info.optInt("versionCode", 0)
                        val url = info.optString("apk", "")
                        if (code > BuildConfig.VERSION_CODE && url == expectedApk) offer(url)
                        else say("You have the latest version (${BuildConfig.VERSION_NAME}).")
                    }
                }
            }
        }
    }

    private fun say(text: String) {
        if (!activity.isFinishing) android.widget.Toast.makeText(activity, text, android.widget.Toast.LENGTH_SHORT).show()
    }

    private fun offer(url: String) {
        if (activity.isFinishing || activity.isDestroyed || showing) return
        if (holdOff()) { lastCheck = 0L; return } // a call came meanwhile: offered the next time instead
        showing = true
        AlertDialog.Builder(activity)
            .setTitle("Update available")
            .setMessage("A new version of True Find is ready. Update now?")
            .setPositiveButton("Update") { _, _ -> showing = false; download(url) }
            .setNegativeButton("Later") { _, _ -> showing = false }
            .setOnCancelListener { showing = false }
            .show()
    }

    private fun download(url: String) {
        showing = true
        val box = AlertDialog.Builder(activity)
            .setTitle("Updating True Find")
            .setMessage("Downloading… 0%")
            .setCancelable(false)
            .show()
        thread {
            val file = File(dir, "TrueFind-update.apk")
            val ok = try {
                dir.mkdirs()
                require(url == expectedApk)
                var conn = ReleaseSource.open(URL(url))
                try {
                    conn.instanceFollowRedirects = false
                    conn.connectTimeout = 20000; conn.readTimeout = 60000
                    // GitHub sends the file from another address: follow it
                    var hops = 0
                    while (conn.responseCode in 300..399 && hops < 5) {
                        val next = conn.getHeaderField("Location") ?: break
                        conn.disconnect()
                        conn = ReleaseSource.open(URL(conn.url, next))
                        conn.instanceFollowRedirects = false

                        conn.connectTimeout = 20000; conn.readTimeout = 60000
                        hops++
                    }
                    if (conn.responseCode !in 200..299) throw Exception("HTTP ${conn.responseCode}")
                    val total = conn.contentLengthLong
                    require(total <= ReleaseSource.MAX_APK)
                    var done = 0L
                    var lastPct = -1
                    conn.inputStream.use { input ->
                        file.outputStream().use { out ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                require(done + n <= ReleaseSource.MAX_APK)
                                out.write(buf, 0, n)
                                done += n
                                if (total > 0) {
                                    val pct = (done * 100 / total).toInt()
                                    if (pct != lastPct) { lastPct = pct; main.post { box.setMessage("Downloading… $pct%") } }
                                }
                            }
                        }
                    }
                    require(done > 0 && (total < 0 || total == done))
                    trustedPackage(file)
                } finally {
                    conn.disconnect()
                }
            } catch (e: Exception) {
                false
            }
            if (!ok) file.delete()
            main.post {
                if (activity.isFinishing || activity.isDestroyed) return@post
                box.dismiss()
                showing = false
                if (ok) install(file)
                else AlertDialog.Builder(activity).setTitle("Update failed")
                    .setMessage("Please check your internet and try again.")
                    .setPositiveButton("OK", null).show()
            }
        }
    }

    private fun trustedPackage(file: File): Boolean {
        val pm = activity.packageManager
        val flags = if (Build.VERSION.SDK_INT >= 28) android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
                    else android.content.pm.PackageManager.GET_SIGNATURES
        val apk = pm.getPackageArchiveInfo(file.absolutePath, flags) ?: return false
        if (apk.packageName != activity.packageName) return false
        val installed = pm.getPackageInfo(activity.packageName, flags)
        fun signingKeys(pkg: android.content.pm.PackageInfo) =
            if (Build.VERSION.SDK_INT >= 28) pkg.signingInfo?.apkContentsSigners?.toSet()
            else pkg.signatures?.toSet()
        val keys = signingKeys(installed)
        return !keys.isNullOrEmpty() && signingKeys(apk) == keys &&
            androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(apk) >
            androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(installed)
    }

    private fun canInstall() = Build.VERSION.SDK_INT < 26 || activity.packageManager.canRequestPackageInstalls()

    private fun install(file: File) {
        if (!canInstall()) {
            // first time only: Android asks to allow installs from True Find
            pendingApk = file
            AlertDialog.Builder(activity)
                .setTitle("One-time permission")
                .setMessage("Android needs your OK to install updates from True Find. Turn on \"Allow from this source\", then come back.")
                .setPositiveButton("Open settings") { _, _ ->
                    activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${activity.packageName}".toUri()))
                }
                .setNegativeButton("Later", null)
                .show()
            return
        }
        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.files", file)
        val i = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try { activity.startActivity(i) } catch (e: Exception) { }
    }

    /** Reads a small JSON file from GitHub (follows its redirects). Returns (status, json). */
    private fun fetchJson(url: String): Pair<Int, JSONObject?> {
        var target = URL("$url?t=${System.currentTimeMillis()}")
        repeat(6) {
            var conn: HttpURLConnection? = null
            try {
                val c = ReleaseSource.open(target).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 15000; readTimeout = 15000; useCaches = false
                }
                conn = c

                val code = c.responseCode
                if (code in 300..399) {
                    val next = c.getHeaderField("Location") ?: return code to null
                    target = URL(target, next)
                } else if (code in 200..299) {
                    val raw = c.inputStream.bufferedReader().use { reader ->
                        val buf = CharArray(16385)
                        var size = 0
                        while (size < buf.size) {
                            val read = reader.read(buf, size, buf.size - size)
                            if (read < 0) break
                            size += read
                        }
                        require(size < buf.size)
                        String(buf, 0, size)
                    }
                    return code to JSONObject(raw)
                } else {
                    return code to null
                }
            } catch (e: Exception) {
                return 0 to null
            } finally {
                conn?.disconnect()
            }
        }
        return 0 to null
    }
}
