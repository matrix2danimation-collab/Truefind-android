package app.truefind.android

import android.os.SystemClock
import org.json.JSONObject

/**
 * My own photo ring — the Premium Profile Template I use (owner, 8 Dec 2026: "जो भी हम टेम्पलेट परचेज करें, हमें
 * अपडेट होनी चाहिए होम पेज पर … और प्रोफाइल पर"). The server keeps it in my shop purchases (the shop's "active"), not on
 * my profile row — so Home's photo, which is read from the profile row, always showed Bronze. Now Home and my Profile
 * both take it from here: the shop's answer (asked at most every 5 minutes), the last one kept on this phone at once,
 * and a Buy / Use on the Templates page straight away.
 *
 * [style]: "pr_…" in use, "" none (= the free Bronze), null not known yet.
 */
object MyRing {
    private var currentStyle: String? = null
    val style: String? get() = currentStyle.takeIf { forAcc == ReadCache.account() }
    private var portrait: String? = null
    private var generation = 0
    val avatar: String? get() = portrait.takeIf { forAcc == ReadCache.account() }
    private var forAcc = ""
    private var askedAt = 0L
    private var asking = false
    private val watchers = LinkedHashSet<(String) -> Unit>()
    private const val KEY = "my.ring"
    private const val EVERY_MS = 5 * 60_000L

    /** [f] runs on every change (main thread); the answer stops it (a screen made again leaves no old one behind) */
    fun watch(f: (String) -> Unit): () -> Unit { watchers.add(f); return { watchers.remove(f) } }

    /** the ring in use now (from the shop's answer, a Buy or a Use) */
    fun set(s: String, fromServer: Boolean = false, name: String? = avatar) {
        val acc = ReadCache.account()
        if (acc.isEmpty()) {
            if (Demo.on) {
                currentStyle = s
                portrait = name?.takeIf { it in TrueFindArt.people }
                forAcc = acc
                for (w in watchers.toList()) w(s)
            }
            return
        }
        if (acc != forAcc) { forAcc = acc; currentStyle = null; portrait = null; askedAt = 0L }
        if (fromServer) askedAt = SystemClock.elapsedRealtime()
        val v = s.takeIf { it != "null" }.orEmpty()
        generation++
        val next = name?.takeIf { it in TrueFindArt.people }
        if (v == style && next == portrait) return
        portrait = next
        currentStyle = v
        ReadCache.put(KEY, JSONObject().put("s", v).put("avatar", next.orEmpty()))
        for (w in watchers.toList()) w(v)
    }

    /** the signed-in member's ring: the one kept on this phone at once, the server's when the last is old */
    fun load() {
        val acc = ReadCache.account()
        if (acc.isEmpty()) return
        if (acc != forAcc) { forAcc = acc; currentStyle = null; portrait = null; askedAt = 0L }
        if (style == null) ReadCache.get(KEY) { j ->
            if (j != null && style == null && ReadCache.account() == acc) {
                val v = j.optString("s"); currentStyle = v; portrait = j.optString("avatar").takeIf { it in TrueFindArt.people }
                for (w in watchers.toList()) w(v)
            }
        }
        if (asking || (askedAt != 0L && SystemClock.elapsedRealtime() - askedAt < EVERY_MS)) return
        val before = generation
        asking = true
        Api.invoke("shop", JSONObject().put("action", "list")) { r ->
            asking = false
            if (before == generation && r.ok && r.data.optBoolean("ok") && ReadCache.account() == acc) set(ShopData.active(r.data), fromServer = true, name = r.data.optString("card_avatar"))
        }
    }
}
