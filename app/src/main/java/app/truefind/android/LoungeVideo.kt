package app.truefind.android

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.TextureView
import org.json.JSONObject

/** One way of carrying a Video Lounge's video: AgoraLounge (until 8 Dec 2026, and the way back) or CfLounge. */
interface LoungeEngine {
    val enabled: Boolean?
    fun start()
    fun stop()
    fun viewFor(uid: Int): TextureView
    fun hasVideo(uid: Int): Boolean
    fun localView(): TextureView?
    val sendingVideo: Boolean
    fun setSeat(on: Boolean, audio: Boolean)
    fun retryStage()
    fun setMuted(m: Boolean)
    fun setCamOff(off: Boolean)
    fun setPaused(p: Boolean)
}

/**
 * The live video of a Video Lounge (owner, 7 Dec 2026): the host in the big box and up to 3 guests beside, each on
 * video or on audio only. Since 8 Dec 2026 a live goes through Cloudflare Realtime (CfLounge — several times cheaper
 * for the people watching); the server says which in the room's "rtc" (engine "cf" or "agora"). When a person SENDING
 * can't use Cloudflare, the server puts the whole live back on Agora and every phone follows it here (AgoraLounge) —
 * the live never stops for that. Same calls for LiveRoomPage / VideoRoomViews either way.
 */
class LoungeVideo(private val ctx: Context, private val roomId: String, private val listener: Listener) {
    interface Listener {
        fun onVideoEnabled(on: Boolean)
        /** a person's picture started (true) or stopped (false); uid 0 = my own camera */
        fun onRemoteVideo(uid: Int, on: Boolean)
        /** who is talking now (Agora uids — Cloudflare lives use the same numbers; my own uid while I talk) */
        fun onSpeaking(uids: Set<Int>)
        fun onVideoError(msg: String)
        fun askCameraMic(done: (Boolean) -> Unit)
        fun askMic(done: (Boolean) -> Unit)
    }

    private val main = Handler(Looper.getMainLooper())
    private var inner: LoungeEngine? = null
    private var engine = ""
    private var started = false
    private var dead = false
    // remembered, so the other engine starts where this one was
    private var seatOn = false
    private var seatAudio = false
    private var muted = false
    private var camOff = false
    private var paused = false
    private var rtc: JSONObject? = null
    private var bigUid = 0
    private var myUid = 0

    val enabled: Boolean? get() = inner?.enabled
    /** "cf" or "agora": the service this live's video uses now */
    val engineNow: String get() = engine

    /** the room's "rtc" from the server, who is in the big box, and me (call before start(), then on every state) */
    fun setRtc(r: JSONObject?, big: Int, me: Int) {
        rtc = r
        bigUid = big
        myUid = me
        if (!started || dead) return
        val want = wanted()
        if (want != engine) { switchTo(want); return }
        (inner as? CfLounge)?.setRtc(r, big, me)
    }

    private fun wanted(): String = if (rtc?.optString("engine") == "cf" && CfLounge.supported(ctx)) "cf" else "agora"

    fun start() {
        if (started || dead) return
        started = true
        switchTo(wanted())
    }

    fun stop() {
        if (dead) return
        dead = true
        main.removeCallbacksAndMessages(null)
        inner?.stop()
        inner = null
    }

    private fun switchTo(e: String) {
        if (dead) return
        inner?.stop()
        engine = e
        val n: LoungeEngine = if (e == "cf") CfLounge(ctx, roomId, listener) { publisher, stage, why -> cfFailed(publisher, stage, why) }
            else AgoraLounge(ctx, roomId, listener)
        inner = n
        if (n is CfLounge) n.setRtc(rtc, bigUid, myUid)
        n.start()
        n.setSeat(seatOn, seatAudio)
        n.setMuted(muted)
        n.setCamOff(camOff)
        n.setPaused(paused)
        listener.onRemoteVideo(0, n.sendingVideo)
    }

    /**
     * Cloudflare didn't work on this phone. A sender: the server puts the live back on Agora (everyone follows on their
     * next state). A watcher alone never switches a live: it is told, and tries again on its own.
     */
    private fun cfFailed(publisher: Boolean, stage: String, why: String) {
        LiveApi.rtc("fail", JSONObject().put("room_id", roomId).put("stage", stage).put("reason", why)) { r ->
            if (dead) return@rtc
            if (publisher && r.data.optString("engine") == "agora") {
                rtc = JSONObject().put("engine", "agora")
                if (engine != "agora") switchTo("agora")
            }
        }
    }

    // ── the same calls as before, for whichever engine is on ──
    fun viewFor(uid: Int): TextureView = inner?.viewFor(uid) ?: TextureView(ctx)
    fun hasVideo(uid: Int): Boolean = inner?.hasVideo(uid) == true
    fun localView(): TextureView? = inner?.localView()
    val sendingVideo: Boolean get() = inner?.sendingVideo == true
    fun setSeat(on: Boolean, audio: Boolean) { seatOn = on; seatAudio = audio; inner?.setSeat(on, audio) }
    fun retryStage() { inner?.retryStage() }
    fun setMuted(m: Boolean) { muted = m; inner?.setMuted(m) }
    fun setCamOff(off: Boolean) { camOff = off; inner?.setCamOff(off) }
    fun setPaused(p: Boolean) { paused = p; inner?.setPaused(p) }
}
