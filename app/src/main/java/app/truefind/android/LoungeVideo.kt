package app.truefind.android

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.TextureView
import org.json.JSONObject

/** What carries a Video Lounge's video (CfLounge — Cloudflare, the only one since 8 Dec 2026). */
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
    fun flip()
}

/**
 * The live video of a Video Lounge (owner, 7 Dec 2026): the host in the big box and up to 3 guests beside, each on
 * video or on audio only. It goes through Cloudflare Realtime only (CfLounge — owner, 8 Dec 2026: Agora was taken out of
 * Live, "लाइव वाले अगोरा को हटा दे"). When Cloudflare doesn't work for a person sending, the server is told (it writes it
 * down for the owner) and the phone tries again by itself, a little later each time — the live stays on Cloudflare.
 * LiveRoomPage / VideoRoomViews make the same calls as before. [dance]: a Live Dance room (DanceRoomPage), on Cloudflare since
 * 28 Dec 2026.
 */
class LoungeVideo(private val ctx: Context, private val roomId: String, private val listener: Listener, private val dance: Boolean = false) {
    interface Listener {
        fun onVideoEnabled(on: Boolean)
        /** a person's picture started (true) or stopped (false); uid 0 = my own camera */
        fun onRemoteVideo(uid: Int, on: Boolean)
        /** who is talking now (the room's uids — "agora_uid" in the room state, the same numbers; my own uid while I talk) */
        fun onSpeaking(uids: Set<Int>)
        fun onVideoError(msg: String)
        fun askCameraMic(done: (Boolean) -> Unit)
        fun askMic(done: (Boolean) -> Unit)
    }

    private val main = Handler(Looper.getMainLooper())
    private var inner: CfLounge? = null
    private var started = false
    private var dead = false
    private var rtc: JSONObject? = null
    private var bigUid = 0
    private var myUid = 0
    private var retries = 0

    val enabled: Boolean? get() = inner?.enabled
    /** the service this live's video uses: "cf" (Cloudflare, the only one since 8 Dec 2026), "" before start() */
    val engineNow: String get() = if (inner != null) "cf" else ""

    /** the room's "rtc" from the server, who is in the big box, and me (call before start(), then on every state) */
    fun setRtc(r: JSONObject?, big: Int, me: Int) {
        rtc = r
        bigUid = big
        myUid = me
        inner?.setRtc(r, big, me)
    }

    fun start() {
        if (started || dead) return
        started = true
        val n = CfLounge(ctx, roomId, listener, dance = dance) { publisher, stage, why -> cfFailed(publisher, stage, why) }
        inner = n
        n.setSoundOff(soundOff)
        n.setRtc(rtc, bigUid, myUid)
        n.start()
        listener.onRemoteVideo(0, n.sendingVideo)
    }

    fun stop() {
        if (dead) return
        dead = true
        main.removeCallbacksAndMessages(null)
        inner?.stop()
        inner = null
    }

    /**
     * Cloudflare didn't work on this phone: the server writes it down for the owner. A person sending tries again by
     * itself (3 s, 6 s, 9 s … at most every 30 s); a watcher already tries again on its own (CfLounge).
     */
    private fun cfFailed(publisher: Boolean, stage: String, why: String) {
        LiveApi.rtc("fail", JSONObject().put("room_id", roomId).put("stage", stage).put("reason", why).put("dance", dance)) { }
        if (!publisher || dead) return
        retries += 1
        main.postDelayed({ if (!dead) inner?.retryStage() }, minOf(30_000L, 3_000L * retries))
    }

    fun viewFor(uid: Int): TextureView = inner?.viewFor(uid) ?: TextureView(ctx)
    fun hasVideo(uid: Int): Boolean = inner?.hasVideo(uid) == true
    fun localView(): TextureView? = inner?.localView()
    val sendingVideo: Boolean get() = inner?.sendingVideo == true
    fun setSeat(on: Boolean, audio: Boolean) { if (!on) retries = 0; inner?.setSeat(on, audio) }
    fun retryStage() { inner?.retryStage() }
    fun setMuted(m: Boolean) { inner?.setMuted(m) }
    fun setCamOff(off: Boolean) { inner?.setCamOff(off) }
    fun setPaused(p: Boolean) { inner?.setPaused(p) }
    fun flip() { inner?.flip() }
    private var soundOff = false
    /** the watcher's speaker button (Live Dance) */
    fun setSoundOff(off: Boolean) { soundOff = off; inner?.setSoundOff(off) }
}
