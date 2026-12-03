package app.truefind.android

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Base64
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/**
 * Pages show their last answer at once (owner, 1 Dec 2026: "fully professional — it must never wait"): the coins,
 * the people on Home, the Reconnect chats … are kept on this phone per account, shown the moment a page opens
 * (also right after the app starts, before the server has answered), and replaced as soon as the server's new
 * answer comes. Big apps do the same: a page never opens empty when it was full a moment ago.
 *
 * Kept only in the app's own private cache folder, one small file per page part; another account on this phone
 * never sees them (the files belong to the signed-in account) and signing out deletes them all ([clear]).
 */
object ReadCache {
    private var dir: File? = null
    private val mem = HashMap<String, JSONObject>()
    private val NOT_NAME = Regex("[^A-Za-z0-9._-]")
    private val disk = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    fun init(ctx: Context) {
        if (dir != null) return
        dir = File(ctx.applicationContext.cacheDir, "reads").apply { mkdirs() }
    }

    private var lastToken = ""
    private var lastAccount = ""
    /** the account signed in on this phone (the sign-in token's subject), "" when signed out or in test mode */
    fun account(): String {
        if (Demo.on) return ""
        val t = Api.token
        if (t.isEmpty()) return ""
        if (t == lastToken) return lastAccount
        val acc = try {
            val part = t.split('.')[1]
            JSONObject(String(Base64.decode(part, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING), Charsets.UTF_8)).optString("sub")
        } catch (e: Exception) { "" }
        lastToken = t; lastAccount = acc
        return acc
    }

    private fun fileName(account: String, key: String): String =
        "a" + Integer.toHexString(account.hashCode()) + "_" + key.replace(NOT_NAME, "_")

    /**
     * The last saved answer for [key] of the signed-in account, when it is not older than [maxAgeMs]: read on a
     * background thread, given on the main thread (null when there is none).
     */
    fun get(key: String, maxAgeMs: Long = Long.MAX_VALUE, done: (JSONObject?) -> Unit) {
        val acc = account()
        if (acc.isEmpty()) { done(null); return }
        val name = fileName(acc, key)
        val fresh = { box: JSONObject? -> box?.takeIf { System.currentTimeMillis() - it.optLong("at") <= maxAgeMs }?.optJSONObject("data") }
        synchronized(mem) { mem[name] }?.let { done(fresh(it)); return }
        val d = dir ?: run { done(null); return }
        disk.execute {
            val box = try { File(d, name).takeIf { it.exists() }?.readText()?.let { JSONObject(it) } } catch (e: Throwable) { null }
            if (box != null) synchronized(mem) { mem.putIfAbsent(name, box) }
            main.post { if (account() == acc) done(fresh(box)) else done(null) }
        }
    }

    /** keeps [data] as the newest answer for [key] (memory now, the file a moment later) */
    fun put(key: String, data: JSONObject?) {
        if (data == null) return
        val acc = account()
        if (acc.isEmpty()) return
        val name = fileName(acc, key)
        val box = JSONObject().put("at", System.currentTimeMillis()).put("data", data)
        synchronized(mem) { mem[name] = box }
        val d = dir ?: return
        // (the text is made on the disk thread, owner 3 Dec 2026: a long answer — Home's people — took the main thread
        // tens of milliseconds to turn into text; the answer is not changed after it arrived, a failure only skips the file)
        disk.execute {
            val text = try { box.toString() } catch (e: Throwable) { return@execute }
            try {
                val tmp = File(d, "$name.tmp")
                tmp.writeText(text)
                if (!tmp.renameTo(File(d, name))) tmp.delete()
            } catch (e: Throwable) { }
        }
    }

    /** signing out: every saved answer goes */
    fun clear() {
        synchronized(mem) { mem.clear() }
        lastToken = ""; lastAccount = ""
        val d = dir ?: return
        disk.execute { try { d.listFiles()?.forEach { it.delete() } } catch (e: Throwable) { } }
    }
}
