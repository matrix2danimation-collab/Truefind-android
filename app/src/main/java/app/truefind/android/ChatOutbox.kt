package app.truefind.android

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.json.JSONObject

/**
 * Chat messages on their way (owner, 30 Nov: "क्लिक किया सेंड पर तो तभी सेंड हो जाए, इंस्टाग्राम की तरह इतनी फास्ट" —
 * the send button's round spinner stayed for seconds and nothing could be sent meanwhile).
 *
 * A text message now shows in the chat the moment Send is tapped (with a small clock), and goes to the server
 * from here, in the background:
 *  - one message at a time, in the order they were written (a burst of messages arrives in the same order);
 *  - each with its own one-time key, so asking again never makes a second copy on the server;
 *  - a passing failure (no internet for a moment, the server busy) is asked again by itself, the same way as
 *    before (up to 6 tries, ~20 s), before the message shows "Not sent · Tap to try again";
 *  - it keeps going when the chat is closed (going back right after Send no longer loses a message that needed
 *    a second try); the chat shows what is still on its way when it opens again.
 * Its own lane to the server ([Api.invokeSend]): a message never waits behind the pages' reads.
 */
object ChatOutbox {
    class Item(val matchId: String, val key: String, val text: String, val at: Long, val reply: JSONObject? = null) {
        /** "sending" (waiting or on its way) · "failed" (tap to try again) · "sent" (only in the last notice) */
        var state = "sending"
        /** the server's answer that ended it (failed: why) */
        var result: Api.Result? = null
        /** the saved message (sent) */
        var saved: JSONObject? = null
        /** asked before (tap to try again): the server first looks for the copy it may already have */
        var again = false
        internal var onWay = false
    }

    private val main = Handler(Looper.getMainLooper())
    private val items = ArrayList<Item>()
    private val watchers = ArrayList<(Item) -> Unit>()
    private var busy = false
    private var lastStart = 0L
    /** the server takes one message every 0.6 s from one member: the next one leaves just after that, never sooner */
    private const val GAP_MS = 650L

    fun newKey() = "m" + java.util.UUID.randomUUID().toString().replace("-", "")

    /** a new text message for [matchId]: on its way at once (or right after the ones before it). [reply]: the small
     *  copy of the message it answers (swipe to reply, owner 1 Dec) — the server makes its own from the id */
    fun add(matchId: String, text: String, reply: JSONObject? = null): Item {
        val it = Item(matchId, newKey(), text, System.currentTimeMillis(), reply)
        items.add(it)
        pump()
        return it
    }

    /** the messages of one chat still on their way or not sent, oldest first */
    fun of(matchId: String): List<Item> = items.filter { it.matchId == matchId }

    /** "Tap to try again": the same message (its key) goes again */
    fun retry(key: String) {
        val it = items.find { i -> i.key == key } ?: return
        if (it.state != "failed") return
        it.state = "sending"; it.result = null; it.again = true
        // to the end of the line: it goes after the ones already waiting (as on Instagram)
        items.remove(it); items.add(it)
        tell(it)
        pump()
    }

    /** taken out (the chat found it saved already, or the member removed it) */
    fun drop(key: String) { items.removeAll { it.key == key && !it.onWay } }

    /** the open chat listens while it is on screen; returns how to stop listening */
    fun watch(w: (Item) -> Unit): () -> Unit { watchers.add(w); return { watchers.remove(w) } }

    private fun tell(it: Item) { for (w in watchers.toList()) try { w(it) } catch (e: Exception) { /* one screen's trouble stays there */ } }

    private fun pump() {
        if (busy) return
        val next = items.firstOrNull { it.state == "sending" && !it.onWay } ?: return
        busy = true
        next.onWay = true
        val wait = (GAP_MS - (SystemClock.elapsedRealtime() - lastStart)).coerceAtLeast(0L)
        val go = Runnable {
            lastStart = SystemClock.elapsedRealtime()
            val t0 = lastStart
            deliver(next, 0) { r ->
                AppHealth.message(r, SystemClock.elapsedRealtime() - t0, "text")
                next.onWay = false
                busy = false
                if (r.ok) {
                    next.state = "sent"
                    next.result = r   // (the room reads my free messages left from it — Reconnect, 2 Dec 2026)
                    next.saved = r.data.optJSONObject("message")?.also { m -> if (m.optString("client_key").isEmpty()) m.put("client_key", next.key) }
                    items.remove(next)
                    tell(next)
                } else {
                    next.state = "failed"; next.result = r
                    tell(next)
                    // no internet / the server busy even after waiting: the ones behind it would only wait as long
                    // and fail the same way — they show "Not sent" now too (each one can be tapped to try again)
                    if (passing(r)) for (q in items.filter { it !== next && it.state == "sending" && !it.onWay }) { q.state = "failed"; q.result = r; tell(q) }
                }
                pump()
            }
        }
        if (wait > 0) main.postDelayed(go, wait) else go.run()
    }

    /** a failure that may be gone in a moment: no answer, the server busy or failing for a moment, sent too fast */
    fun passing(r: Api.Result): Boolean = !r.ok && (r.status == 0 || r.status == 408 || r.status in 500..599 ||
        (r.status == 429 && (r.data.optBoolean("server_busy") || r.data.optString("error").let { it == "busy" || it == "rate_limited" || it.isEmpty() })))

    private fun deliver(it: Item, attempt: Int, done: (Api.Result) -> Unit) {
        val body = JSONObject().put("match_id", it.matchId).put("kind", "text").put("text", it.text).put("client_key", it.key)
        it.reply?.optString("id")?.takeIf { id -> id.isNotEmpty() }?.let { id -> body.put("reply_to_id", id) }
        if (attempt > 0 || it.again) body.put("retry", true)
        Api.invokeSend("sendMessage", body) { r ->
            if (!r.ok && attempt < 5 && passing(r)) {
                val err = r.data.optString("error")
                val wait = when {
                    r.status == 429 && err == "rate_limited" -> 900L
                    r.status == 429 && (err == "busy" || r.data.optBoolean("server_busy")) -> (r.data.optDouble("retry_after", 3.0) * 1000).toLong().coerceIn(1500L, 10_000L)
                    attempt == 0 -> 1200L
                    attempt == 1 -> 3000L
                    else -> 5000L
                }
                main.postDelayed({ deliver(it, attempt + 1, done) }, wait)
                return@invokeSend
            }
            done(r)
        }
    }
}
