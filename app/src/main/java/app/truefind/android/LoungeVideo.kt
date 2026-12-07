package app.truefind.android

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.TextureView
import android.view.ViewGroup
import io.agora.rtc2.ChannelMediaOptions
import io.agora.rtc2.ClientRoleOptions
import io.agora.rtc2.Constants
import io.agora.rtc2.IRtcEngineEventHandler
import io.agora.rtc2.RtcEngine
import io.agora.rtc2.RtcEngineConfig
import io.agora.rtc2.video.VideoCanvas
import io.agora.rtc2.video.VideoEncoderConfiguration
import org.json.JSONObject

/**
 * The live video of a Video Lounge (owner, 7 Dec 2026): the host in the big box and up to 3 guests beside, each on
 * video or on audio only (face hidden). Same channel and passes as the audio rooms ("tf_<room id>", liveRoomToken):
 *  - everyone watches (audience, "low latency" — a second behind, the cheaper kind for the app)
 *  - the host and the guests on seats send their mic, and their camera unless they sat down on audio only
 *  - the pass follows the CURRENT seat and is renewed before it runs out
 *  - no pass / no keys → enabled = false (the boxes show photos)
 * One Agora engine is shared by the whole app (calls, Live Dance, games, audio rooms): like LiveVoice, this class
 * borrows the engine that is already there, adds its own listener only while the room is open, and takes it away again.
 */
class LoungeVideo(private val ctx: Context, private val roomId: String, private val listener: Listener) {
    interface Listener {
        fun onVideoEnabled(on: Boolean)
        /** a person's picture started (true) or stopped (false); uid 0 = my own camera */
        fun onRemoteVideo(uid: Int, on: Boolean)
        /** who is talking now (Agora uids; my own uid while I talk) */
        fun onSpeaking(uids: Set<Int>)
        fun onVideoError(msg: String)
        fun askCameraMic(done: (Boolean) -> Unit)
        fun askMic(done: (Boolean) -> Unit)
    }

    private val main = Handler(Looper.getMainLooper())
    private var dead = false
    var enabled: Boolean? = null
        private set
    private var engine: RtcEngine? = null
    private var myUid = 0
    /** the server has me on a seat (host or guest) */
    private var publisher = false
    /** an audio-only seat: the camera is never sent */
    private var audioOnly = false
    private var publishing = false
    private var publishTries = 0
    private var muted = false
    private var camOff = false
    private var paused = false
    private val remoteOn = HashMap<Int, Boolean>()
    private val views = HashMap<Int, TextureView>()
    private var localView: TextureView? = null
    private var localTalking = false
    private var remoteTalking: Set<Int> = emptySet()
    private var speaking: Set<Int> = emptySet()
    private val quiet = Runnable { remoteTalking = emptySet(); localTalking = false; pushSpeaking() }

    companion object {
        private var current: LoungeVideo? = null
        private val mainH = Handler(Looper.getMainLooper())
        private fun post(f: (LoungeVideo) -> Unit) { mainH.post { val v = current; if (v != null && !v.dead) f(v) } }

        private val handler = object : IRtcEngineEventHandler() {
            override fun onUserOffline(uid: Int, reason: Int) { post { it.setRemote(uid, false); it.dropSpeaker(uid) } }
            override fun onRemoteVideoStateChanged(uid: Int, state: Int, reason: Int, elapsed: Int) {
                val on = state == Constants.REMOTE_VIDEO_STATE_STARTING || state == Constants.REMOTE_VIDEO_STATE_DECODING
                val off = state == Constants.REMOTE_VIDEO_STATE_STOPPED || state == Constants.REMOTE_VIDEO_STATE_FAILED
                if (on || off) post { it.setRemote(uid, on) }
            }
            override fun onFirstRemoteVideoFrame(uid: Int, width: Int, height: Int, elapsed: Int) { post { it.setRemote(uid, true) } }
            override fun onTokenPrivilegeWillExpire(token: String?) { post { it.renew(0) } }
            override fun onRequestToken() { post { it.renew(0) } }
            override fun onLocalAudioStateChanged(state: Int, reason: Int) {
                // 3 = LOCAL_AUDIO_STREAM_STATE_FAILED; reason 3 = device busy, 4 = recording failed
                if (state == 3) post { it.deviceFailed(reason == 3 || reason == 4, false) }
            }
            override fun onLocalVideoStateChanged(source: Constants.VideoSourceType?, state: Int, reason: Int) {
                // 3 = LOCAL_VIDEO_STREAM_STATE_FAILED (camera busy or not allowed)
                if (state == 3) post { it.deviceFailed(true, true) }
            }
            override fun onAudioVolumeIndication(speakers: Array<out AudioVolumeInfo>?, totalVolume: Int) {
                // Agora sends the local volume (uid 0) and the remote ones in separate calls
                var hasLocal = false; var local = false; var hasRemote = speakers == null || speakers.isEmpty()
                val remote = HashSet<Int>()
                if (speakers != null) for (s in speakers) {
                    if (s.uid == 0) { hasLocal = true; local = s.volume > 12 }
                    else { hasRemote = true; if (s.volume > 12) remote.add(s.uid) }
                }
                post { it.levels(hasLocal, local, hasRemote, remote) }
            }
        }

        /** Agora keeps ONE engine for the app: use it as it is (never re-made, never reset), or make the first one */
        private fun engineFor(ctx: Context, appId: String): RtcEngine? {
            existing()?.let { e -> try { e.addHandler(handler) } catch (t: Throwable) { }; return e }
            return try {
                val cfg = RtcEngineConfig().apply {
                    mContext = ctx.applicationContext
                    mAppId = appId
                    mEventHandler = handler
                    mChannelProfile = Constants.CHANNEL_PROFILE_LIVE_BROADCASTING
                }
                RtcEngine.create(cfg)
            } catch (t: Throwable) { null }
        }

        /** the engine another part of the app already made (read only: RtcEngine.create would drop their listeners) */
        private fun existing(): RtcEngine? = try {
            val f = RtcEngine::class.java.getDeclaredField("mInstance")
            f.isAccessible = true
            f.get(null) as? RtcEngine
        } catch (t: Throwable) { null }
    }

    /** start watching (after joining the room) */
    fun start() {
        current?.let { if (it !== this) it.stop() }
        current = this
        fetchPass(3) { tk, problem ->
            if (dead) return@fetchPass
            if (tk == null) {
                setEnabled(false)
                listener.onVideoError(problem ?: "Live video could not connect. Check your internet and try again.")
                return@fetchPass
            }
            if (!tk.optBoolean("enabled", false)) { setEnabled(false); return@fetchPass }
            val e = engineFor(ctx, tk.optString("app_id"))
            if (e == null) { setEnabled(false); listener.onVideoError("Live video could not load."); return@fetchPass }
            engine = e
            try { e.addHandler(handler) } catch (t: Throwable) { }
            myUid = tk.optInt("uid")
            try {
                e.enableAudio()
                e.enableVideo()
                e.setDefaultAudioRoutetoSpeakerphone(true)
                e.enableAudioVolumeIndication(250, 3, true)
                // 640 × 360 (portrait on a phone), 15 frames a second: four people together stay in Agora's HD price tier
                e.setVideoEncoderConfiguration(VideoEncoderConfiguration(
                    VideoEncoderConfiguration.VD_640x360, VideoEncoderConfiguration.FRAME_RATE.FRAME_RATE_FPS_15,
                    VideoEncoderConfiguration.STANDARD_BITRATE, VideoEncoderConfiguration.ORIENTATION_MODE.ORIENTATION_MODE_ADAPTIVE))
                e.muteLocalAudioStream(true) // nothing is sent until I have a seat
                e.muteAllRemoteAudioStreams(paused)
                e.muteAllRemoteVideoStreams(paused)
            } catch (t: Throwable) { }
            val opts = ChannelMediaOptions().apply {
                channelProfile = Constants.CHANNEL_PROFILE_LIVE_BROADCASTING
                clientRoleType = Constants.CLIENT_ROLE_AUDIENCE
                // the "low latency" audience: about a second behind, the cheaper kind of watching for the app
                audienceLatencyLevel = Constants.AUDIENCE_LATENCY_LEVEL_LOW_LATENCY
                autoSubscribeAudio = true; autoSubscribeVideo = true
                publishCameraTrack = false; publishMicrophoneTrack = false
            }
            val token = tk.optString("token").takeIf { it.isNotEmpty() && it != "null" }
            val rc = try { e.joinChannel(token, tk.optString("channel"), myUid, opts) } catch (t: Throwable) { -1 }
            if (rc < 0) {
                setEnabled(false)
                listener.onVideoError("Live video could not connect. Try again. ($rc)")
                return@fetchPass
            }
            setEnabled(true)
            // the pictures that were asked for before the engine was ready
            views.forEach { (uid, v) -> bindRemote(uid, v) }
            if (publisher) goOnStage()
        }
    }

    /** leave the channel (the room closes, or another room opens) */
    fun stop() {
        if (dead) return
        dead = true
        main.removeCallbacksAndMessages(null)
        val e = engine
        if (current === this) current = null
        try {
            if (publishing) {
                e?.updateChannelMediaOptions(ChannelMediaOptions().apply { publishCameraTrack = false; publishMicrophoneTrack = false })
                e?.stopPreview()
                e?.setupLocalVideo(VideoCanvas(null, VideoCanvas.RENDER_MODE_HIDDEN, 0))
            }
            views.keys.forEach { uid -> e?.setupRemoteVideo(VideoCanvas(null, VideoCanvas.RENDER_MODE_HIDDEN, uid)) }
            e?.leaveChannel()
            e?.muteLocalAudioStream(false)
            e?.muteAllRemoteAudioStreams(false)
            e?.muteAllRemoteVideoStreams(false)
            e?.removeHandler(handler)
        } catch (t: Throwable) { }
        publishing = false
        views.values.forEach { (it.parent as? ViewGroup)?.removeView(it) }
        views.clear()
        localView?.let { (it.parent as? ViewGroup)?.removeView(it) }
        localView = null
        remoteOn.clear()
        engine = null
    }

    private fun setEnabled(on: Boolean) {
        if (enabled == on) return
        enabled = on
        listener.onVideoEnabled(on)
    }

    // ── pictures ──
    /** a person's picture: a TextureView that shows their video (made once per person) */
    fun viewFor(uid: Int): TextureView {
        views[uid]?.let { return it }
        val v = TextureView(ctx)
        views[uid] = v
        if (enabled == true) bindRemote(uid, v)
        return v
    }
    private fun bindRemote(uid: Int, v: TextureView) {
        try { engine?.setupRemoteVideo(VideoCanvas(v, VideoCanvas.RENDER_MODE_HIDDEN, uid)) } catch (t: Throwable) { }
    }
    /** their video is coming in now */
    fun hasVideo(uid: Int): Boolean = enabled == true && remoteOn[uid] == true
    private fun setRemote(uid: Int, on: Boolean) {
        if (remoteOn[uid] == on) return
        remoteOn[uid] = on
        listener.onRemoteVideo(uid, on)
    }

    /** my own camera picture (while I send it) */
    fun localView(): TextureView? = localView
    val sendingVideo: Boolean get() = publishing && !audioOnly && !camOff

    // ── me on a seat ──
    /** [on] = the server has me on a seat (host or guest); [audio] = an audio-only seat (the camera is never sent) */
    fun setSeat(on: Boolean, audio: Boolean) {
        if (on == publisher && audio == audioOnly) return
        val was = publisher && publishing
        publisher = on
        audioOnly = audio
        publishTries = 0
        if (enabled != true) return
        when {
            !on -> leaveStage()
            was -> tracks()
            else -> goOnStage()
        }
    }

    /** on a seat but not sending (camera / microphone not allowed or failed): try once more */
    fun retryStage() {
        if (dead || enabled != true || !publisher || publishing) return
        publishTries = 0
        goOnStage()
    }

    fun setMuted(m: Boolean) {
        muted = m
        if (publishing) try { engine?.muteLocalAudioStream(m || paused) } catch (t: Throwable) { }
        pushSpeaking()
    }

    fun setCamOff(off: Boolean) {
        if (camOff == off) return
        camOff = off
        if (publishing && !audioOnly) try { engine?.enableLocalVideo(!off); engine?.muteLocalVideoStream(off) } catch (t: Throwable) { }
        listener.onRemoteVideo(0, sendingVideo)
    }

    /** the app went to the background / a pop-up covers the room: no sound or pictures in or out until it comes back */
    fun setPaused(p: Boolean) {
        if (paused == p) return
        paused = p
        if (enabled != true || dead) return
        try {
            engine?.muteAllRemoteAudioStreams(p)
            engine?.muteAllRemoteVideoStreams(p)
            if (publishing) {
                engine?.muteLocalAudioStream(muted || p)
                if (!audioOnly) engine?.muteLocalVideoStream(camOff || p)
            }
        } catch (t: Throwable) { }
        if (p) { remoteTalking = emptySet(); localTalking = false; pushSpeaking() }
    }

    private fun goOnStage() {
        val ask: ((Boolean) -> Unit) -> Unit = if (audioOnly) listener::askMic else listener::askCameraMic
        ask { ok ->
            if (dead || !publisher) return@ask
            if (!ok) { listener.onVideoError(if (audioOnly) "Allow the microphone to talk in the live." else "Allow the camera and microphone to go on video."); return@ask }
            fetchPass(3) { tk, _ ->
                if (dead || !publisher || publishing) return@fetchPass
                if (tk == null) { listener.onVideoError("Couldn’t go live. Check your internet and try again."); return@fetchPass }
                if (tk.optString("role") != "host") {
                    // the server doesn't have me on the seat yet: keep watching and ask again a little later
                    if (publishTries++ < 3) main.postDelayed({ if (!dead && publisher && !publishing) goOnStage() }, 2000)
                    return@fetchPass
                }
                val e = engine ?: return@fetchPass
                try {
                    tk.optString("token").takeIf { it.isNotEmpty() && it != "null" }?.let { e.renewToken(it) }
                    e.setClientRole(Constants.CLIENT_ROLE_BROADCASTER, ClientRoleOptions())
                    publishing = true
                    publishTries = 0
                    tracks()
                } catch (t: Throwable) {
                    publishing = false
                    listener.onVideoError("Your camera/mic couldn’t go live. Try again.")
                }
            }
        }
    }

    /** what I send, for the seat I have now: the mic always, the camera unless audio only */
    private fun tracks() {
        val e = engine ?: return
        try {
            val video = !audioOnly
            if (video) {
                val lv = localView ?: TextureView(ctx).also { localView = it }
                e.setupLocalVideo(VideoCanvas(lv, VideoCanvas.RENDER_MODE_HIDDEN, 0).apply { mirrorMode = Constants.VIDEO_MIRROR_MODE_ENABLED })
                e.enableLocalVideo(!camOff)
                e.startPreview()
            } else {
                e.stopPreview()
                e.enableLocalVideo(false)
            }
            e.muteLocalAudioStream(muted || paused)
            e.muteLocalVideoStream(!video || camOff || paused)
            e.updateChannelMediaOptions(ChannelMediaOptions().apply {
                clientRoleType = Constants.CLIENT_ROLE_BROADCASTER
                publishMicrophoneTrack = true
                publishCameraTrack = video
            })
        } catch (t: Throwable) { listener.onVideoError("Your camera/mic couldn’t go live. Try again.") }
        listener.onRemoteVideo(0, sendingVideo)
    }

    private fun leaveStage() {
        val e = engine ?: return
        try {
            e.updateChannelMediaOptions(ChannelMediaOptions().apply {
                publishCameraTrack = false; publishMicrophoneTrack = false
                clientRoleType = Constants.CLIENT_ROLE_AUDIENCE
            })
            e.stopPreview()
            e.setClientRole(Constants.CLIENT_ROLE_AUDIENCE, ClientRoleOptions().apply { audienceLatencyLevel = Constants.AUDIENCE_LATENCY_LEVEL_LOW_LATENCY })
            e.muteLocalAudioStream(true)
        } catch (t: Throwable) { }
        publishing = false
        localTalking = false
        pushSpeaking()
        listener.onRemoteVideo(0, false)
        renew(0) // a pass without the right to send
    }

    // ── from the engine (already on the main thread) ──
    private fun levels(hasLocal: Boolean, local: Boolean, hasRemote: Boolean, remote: Set<Int>) {
        if (paused) return
        if (hasLocal) localTalking = local
        if (hasRemote) remoteTalking = remote
        main.removeCallbacks(quiet); main.postDelayed(quiet, 1500)
        pushSpeaking()
    }
    private fun dropSpeaker(uid: Int) { if (remoteTalking.contains(uid)) { remoteTalking = remoteTalking - uid; pushSpeaking() } }
    private fun pushSpeaking() {
        val now = if (localTalking && publishing && !muted && !paused && myUid != 0) remoteTalking + myUid else remoteTalking
        if (now == speaking) return
        speaking = now
        listener.onSpeaking(now)
    }
    private fun deviceFailed(busy: Boolean, camera: Boolean) {
        if (!publishing) return
        listener.onVideoError(when {
            camera -> "The camera couldn’t start (another app may be using it)."
            busy -> "The microphone is busy (another app may be using it)."
            else -> "Allow the microphone to talk in the live."
        })
    }

    // ── the pass ──
    private fun fetchPass(tries: Int, done: (JSONObject?, String?) -> Unit) {
        LiveApi.token(roomId) { r ->
            if (dead) return@token
            if (r.ok) { done(r.data, null); return@token }
            val code = r.data.optString("code")
            if (code.startsWith("AGORA_")) { done(null, "Live video is not set up correctly ($code)."); return@token }
            if (tries <= 1) { done(null, null); return@token }
            main.postDelayed({ if (!dead) fetchPass(tries - 1, done) }, 1200L * (4 - tries))
        }
    }

    private fun renew(attempt: Int) {
        if (dead || attempt > 3) return
        LiveApi.token(roomId) { r ->
            if (dead) return@token
            val t = r.data.optString("token")
            if (r.ok) { if (t.isNotEmpty() && t != "null") try { engine?.renewToken(t) } catch (x: Throwable) { } }
            else main.postDelayed({ renew(attempt + 1) }, 5000)
        }
    }
}
