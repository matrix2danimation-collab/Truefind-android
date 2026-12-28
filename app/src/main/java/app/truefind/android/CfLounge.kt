package app.truefind.android

import android.content.Context
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.TextureView
import android.view.ViewGroup
import org.json.JSONArray
import org.json.JSONObject
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.Camera1Enumerator
import org.webrtc.Camera2Enumerator
import org.webrtc.CameraEnumerator
import org.webrtc.CameraVideoCapturer
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.RtpSender
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.SoftwareVideoEncoderFactory
import org.webrtc.SurfaceTextureHelper
import org.webrtc.VideoFrame
import org.webrtc.VideoSink
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import org.webrtc.audio.JavaAudioDeviceModule
import java.util.concurrent.ConcurrentHashMap

/**
 * A Video Lounge's video through Cloudflare Realtime (owner, 8 Dec 2026 — server: functions/liveRtc). Live Dance uses it too
 * since 28 Dec 2026 ([dance]: the same server function with dance = true; a dance sends 24 pictures a second, not 15).
 *  - watching: ONE Cloudflare session per phone; Cloudflare offers the tracks of the people sending (host + guests on
 *    seats, "a" voice / "v" camera), the phone answers. Who sends comes with every room state ("rtc.pubs").
 *  - sending (host / guest on a seat): a second session; the phone offers its microphone (and camera unless the seat
 *    is audio only), Cloudflare answers. The big box sends 640 × 360 at 450 kbit/s, a small box 320 × 180 at 150.
 *  - the token stays on the server; the phone only sends its offer/answer there.
 *  - a sender who can't get through twice → onFail(publisher = true): the server writes it down and LoungeVideo tries
 *    again a little later (Cloudflare is Live's only video service since 8 Dec 2026 — no Agora). A watcher who can't →
 *    told, tries again by itself.
 * Everything below runs on its own thread ("tf-cf"); the room page is told things on the main thread.
 */
class CfLounge(
    private val ctx: Context,
    private val roomId: String,
    private val listener: LoungeVideo.Listener,
    /** the server (liveRtc); the real-Cloudflare test passes its own, signed in as its test people */
    private val rtcApi: (String, JSONObject, (LiveApi.Res) -> Unit) -> Unit = { a, b, d -> LiveApi.rtc(a, b, d) },
    private val dance: Boolean = false,
    private val onFail: (publisher: Boolean, stage: String, why: String) -> Unit,
) : LoungeEngine {

    companion object {
        @Volatile private var ready: Boolean? = null
        private var eglBase: EglBase? = null
        private var factory: PeerConnectionFactory? = null
        /** my live sends the back camera (Flip — owner, 28 Dec 2026); the front one again when the live is over */
        @Volatile var backCam = false
        const val DEFAULT_STUN = "stun:stun.cloudflare.com:3478"

        /**
         * Loads WebRTC away from the main thread as soon as a live is tapped, so it is there when the room answers
         * (23 Dec 2026, "Live hang ना हो": the app's first live held the screen while this big library loaded).
         */
        fun warm(ctx: Context) {
            if (ready != null) return
            val app = ctx.applicationContext
            Thread({ supported(app) }, "tf-cf-load").start()
        }

        /** WebRTC can load on this phone (made once for the app, kept) */
        @Synchronized fun supported(ctx: Context): Boolean {
            ready?.let { return it }
            ready = try {
                val app = ctx.applicationContext
                PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(app).createInitializationOptions())
                val egl = EglBase.create()
                val adm = JavaAudioDeviceModule.builder(app)
                    .setUseHardwareAcousticEchoCanceler(true)
                    .setUseHardwareNoiseSuppressor(true)
                    .createAudioDeviceModule()
                // VP8 in software for sending: every phone can show it (a phone's own H.264 chip isn't on all phones)
                factory = PeerConnectionFactory.builder()
                    .setAudioDeviceModule(adm)
                    .setVideoEncoderFactory(SoftwareVideoEncoderFactory())
                    .setVideoDecoderFactory(DefaultVideoDecoderFactory(egl.eglBaseContext))
                    .createPeerConnectionFactory()
                eglBase = egl
                true
            } catch (t: Throwable) { false }
            return ready == true
        }
    }

    /** someone sending in the live now (from the room state) */
    private class Pub(val uid: Int, val session: String, val tracks: List<String>, val camOff: Boolean)
    /** a track I watch */
    private class Pulled(val mid: String, val uid: Int, val video: Boolean, val track: org.webrtc.MediaStreamTrack?)
    /** a person's picture: frames go to whatever box shows them now */
    private class Proxy(val onFirst: () -> Unit) : VideoSink {
        @Volatile var target: VideoSink? = null
        @Volatile var frames = 0L
        override fun onFrame(frame: VideoFrame) {
            target?.onFrame(frame)
            if (frames++ == 0L) onFirst()
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private val thread = HandlerThread("tf-cf").also { it.start() }
    private val w = Handler(thread.looper)
    @Volatile private var dead = false
    override var enabled: Boolean? = null
        private set

    private val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    // the phone's internet: a drop is not Cloudflare's fault — wait for it to come back, then carry on (never counted
    // as a Cloudflare failure)
    private val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
    @Volatile private var online = true
    private var wasOffline = false
    private var netCb: ConnectivityManager.NetworkCallback? = null
    private var audioSet = false
    private var oldMode = AudioManager.MODE_NORMAL
    private var oldSpeaker = false

    // the room (main writes, worker reads)
    @Volatile private var pubs: List<Pub> = emptyList()
    @Volatile private var stun = DEFAULT_STUN
    @Volatile private var bigUid = 0
    @Volatile private var myUid = 0

    // ── watching (worker) ──
    private var recvPc: PeerConnection? = null
    private var recvSession = ""
    private val pulled = HashMap<String, Pulled>()
    private val notYet = HashMap<String, Long>()
    private var busy = false
    private var recvFails = 0
    private var recvConnected = false
    private var pausedClosed = false
    private val gatherWait = HashMap<String, MutableList<() -> Unit>>()
    /** "recv" / "send": that connection already knows the phone's public address (worker only) */
    private val publicAddr = HashSet<String>()

    // ── pictures ──
    private val proxies = ConcurrentHashMap<Int, Proxy>()
    private val remoteOn = ConcurrentHashMap<Int, Boolean>()
    private val views = HashMap<Int, RtcView>()      // main thread only
    private var localViewV: RtcView? = null          // main thread only
    private val localProxy = Proxy { }

    // ── sending (worker) ──
    @Volatile private var publisher = false
    @Volatile private var audioOnly = false
    @Volatile private var publishing = false
    private var starting = false
    private var publishTries = 0
    private var sendFails = 0
    private var sendPc: PeerConnection? = null
    private var sendConnected = false
    private var mySession = ""
    private var audioSrc: AudioSource? = null
    private var audioTrack: AudioTrack? = null
    private var videoSrc: VideoSource? = null
    private var videoTrack: VideoTrack? = null
    private var capturer: CameraVideoCapturer? = null
    private var helper: SurfaceTextureHelper? = null
    private var capturing = false
    private var capBig = false
    private var videoSender: RtpSender? = null
    private var audioSender: RtpSender? = null
    @Volatile private var muted = false
    @Volatile private var camOff = false
    @Volatile private var paused = false
    /** the watcher turned the sound off (Live Dance's speaker button); the pictures go on */
    @Volatile private var soundOff = false
    private val fps = if (dance) 24 else 15

    // ── who is talking ──
    private var speaking: Set<Int> = emptySet()
    private val statsLoop = object : Runnable { override fun run() { if (!dead) { stats(); w.postDelayed(this, 700) } } }
    private val pauseClose = Runnable { if (!dead && paused) { pausedClosed = true; reconcile() } }

    private fun ui(f: () -> Unit) { main.post { if (!dead) f() } }

    // how long each step takes (one line each in the phone's log, tag TFCF: the real-Cloudflare test reads them)
    @Volatile private var pullAt = 0L
    @Volatile private var pubAt = 0L
    private fun since(t: Long) = if (t == 0L) -1L else SystemClock.elapsedRealtime() - t
    private fun tlog(s: String) { try { Log.i("TFCF", s) } catch (e: Throwable) { } }

    // ───────────────────────── room → engine ─────────────────────────
    /** the room's "rtc", the person in the big box and me (main thread, every state) */
    fun setRtc(r: JSONObject?, big: Int, me: Int) {
        val list = ArrayList<Pub>()
        val arr = r?.optJSONArray("pubs") ?: JSONArray()
        for (i in 0 until arr.length()) {
            val p = arr.optJSONObject(i) ?: continue
            val session = p.optString("session")
            if (session.isEmpty()) continue
            val tr = p.optJSONArray("tracks") ?: JSONArray()
            val names = (0 until tr.length()).map { tr.optString(it) }.filter { it == "a" || it == "v" }
            list.add(Pub(p.optInt("uid"), session, names, p.optBoolean("cam_off")))
        }
        r?.optJSONArray("ice")?.optString(0)?.takeIf { it.startsWith("stun:") || it.startsWith("turn:") }?.let { stun = it }
        val before = pubs.associate { it.uid to (it.tracks.contains("v") && !it.camOff) }
        pubs = list
        bigUid = big
        myUid = me
        // a camera turned off / on shows the photo / the picture at once
        val after = list.associate { it.uid to (it.tracks.contains("v") && !it.camOff) }
        (before.keys + after.keys).forEach { uid -> if (before[uid] != after[uid]) listener.onRemoteVideo(uid, hasVideo(uid)) }
        w.post { if (!dead) { reconcile(); sizeForBox() } }
    }

    override fun start() {
        val ok = supported(ctx) && factory != null && eglBase != null
        enabled = ok
        listener.onVideoEnabled(ok)
        if (!ok) { onFail(publisher, "init", "WebRTC didn't load"); return }
        w.post {
            if (dead) return@post
            routeAudio(true)
            watchNetwork(true)
            reconcile()
            w.postDelayed(statsLoop, 1000)
        }
    }

    override fun stop() {
        if (dead) return
        dead = true
        main.removeCallbacksAndMessages(null)
        w.removeCallbacksAndMessages(null)
        w.post {
            try { closeSend() } catch (t: Throwable) { }
            try { closeRecv() } catch (t: Throwable) { }
            watchNetwork(false)
            routeAudio(false)
            thread.quitSafely()
        }
        views.values.forEach { v -> (v.parent as? ViewGroup)?.removeView(v); v.release() }
        views.clear()
        localViewV?.let { v -> (v.parent as? ViewGroup)?.removeView(v); v.release() }
        localViewV = null
        proxies.values.forEach { it.target = null }
        localProxy.target = null
    }

    // ───────────────────────── pictures (main thread) ─────────────────────────
    private fun proxyFor(uid: Int): Proxy = proxies.getOrPut(uid) {
        Proxy { tlog("first picture of $uid ${since(pullAt)} ms after its pull began"); remoteOn[uid] = true; ui { listener.onRemoteVideo(uid, hasVideo(uid)) } }
    }

    override fun viewFor(uid: Int): TextureView {
        views[uid]?.let { return it }
        val v = RtcView(ctx, eglBase!!.eglBaseContext, false)
        views[uid] = v
        proxyFor(uid).target = v
        return v
    }

    override fun hasVideo(uid: Int): Boolean {
        if (enabled != true || remoteOn[uid] != true) return false
        val p = pubs.firstOrNull { it.uid == uid } ?: return false
        return p.tracks.contains("v") && !p.camOff
    }

    override fun localView(): TextureView? {
        if (enabled != true) return null
        localViewV?.let { return it }
        val v = RtcView(ctx, eglBase!!.eglBaseContext, !backCam)
        localViewV = v
        localProxy.target = v
        return v
    }

    override val sendingVideo: Boolean get() = publishing && !audioOnly && !camOff

    // ───────────────────────── me on a seat ─────────────────────────
    override fun setSeat(on: Boolean, audio: Boolean) {
        w.post {
            if (dead) return@post
            val changed = on != publisher || audio != audioOnly
            publisher = on
            audioOnly = audio
            if (!changed) return@post
            publishTries = 0
            sendFails = 0
            if (!on) { closeSend(); ui { listener.onRemoteVideo(0, false) } }
            else { if (publishing || starting) closeSend(); publish() }
        }
    }

    override fun retryStage() {
        w.post { if (!dead && publisher && !publishing && !starting) { publishTries = 0; sendFails = 0; publish() } }
    }

    override fun setMuted(m: Boolean) {
        muted = m
        w.post { if (!dead) try { audioTrack?.setEnabled(!(muted || paused)) } catch (t: Throwable) { } }
    }

    override fun setCamOff(off: Boolean) {
        if (camOff == off) return
        camOff = off
        w.post { if (!dead) camera() }
        listener.onRemoteVideo(0, sendingVideo)
    }

    /** the voices I hear: off while the app is away or the watcher turned the sound off */
    private fun voices() = pulled.values.forEach { pl -> if (!pl.video) try { pl.track?.setEnabled(!paused && !soundOff) } catch (t: Throwable) { } }
    fun setSoundOff(off: Boolean) {
        if (soundOff == off) return
        soundOff = off
        w.post { if (!dead) voices() }
    }

    override fun setPaused(p: Boolean) {
        if (paused == p) return
        paused = p
        w.post {
            if (dead) return@post
            try { audioTrack?.setEnabled(!(muted || paused)) } catch (t: Throwable) { }
            camera()
            voices()
            w.removeCallbacks(pauseClose)
            // away for a while: stop watching (Cloudflare charges for what it sends); back: watch again
            if (paused) w.postDelayed(pauseClose, 8000)
            else if (pausedClosed) { pausedClosed = false; reconcile() }
            if (paused && speaking.isNotEmpty()) { speaking = emptySet(); ui { listener.onSpeaking(emptySet()) } }
        }
    }

    // ───────────────────────── the server (main thread for the call, worker for the answer) ─────────────────────────
    private fun api(action: String, body: JSONObject, done: (LiveApi.Res) -> Unit) {
        body.put("room_id", roomId)
        if (dance) body.put("dance", true)
        main.post { rtcApi(action, body) { r -> w.post { if (!dead) done(r) } } }
    }

    private fun config(): PeerConnection.RTCConfiguration {
        val servers = listOf(PeerConnection.IceServer.builder(stun).createIceServer())
        return PeerConnection.RTCConfiguration(servers).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            bundlePolicy = PeerConnection.BundlePolicy.MAXBUNDLE
            rtcpMuxPolicy = PeerConnection.RtcpMuxPolicy.REQUIRE
            // keep finding the phone's addresses: Wi-Fi ↔ mobile data changes carry on without asking the server again
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }
    }

    private fun observer(which: String) = object : PeerConnection.Observer {
        override fun onSignalingChange(state: PeerConnection.SignalingState?) {}
        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState?) { w.post { if (!dead) iceChanged(which, state) } }
        override fun onIceConnectionReceivingChange(receiving: Boolean) {}
        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState?) {
            if (state == PeerConnection.IceGatheringState.COMPLETE) w.post { gatherWait.remove(which)?.forEach { it() } }
        }
        // the phone's public address is known (from Cloudflare's STUN): enough to send the offer / answer now, no
        // need to wait for the rest of the search (it can take the whole 2.5 s on some networks — seen in the test)
        override fun onIceCandidate(candidate: IceCandidate?) {
            val c = candidate?.sdp ?: return
            if (c.contains(" typ srflx") || c.contains(" typ relay")) w.post { if (!dead) { publicAddr.add(which); gatherWait.remove(which)?.forEach { it() } } }
        }
        override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>?) {}
        override fun onAddStream(stream: MediaStream?) {}
        override fun onRemoveStream(stream: MediaStream?) {}
        override fun onDataChannel(channel: DataChannel?) {}
        override fun onRenegotiationNeeded() {}
        override fun onAddTrack(receiver: RtpReceiver?, streams: Array<out MediaStream>?) {}
    }

    private fun sdp(ok: (SessionDescription?) -> Unit, bad: (String) -> Unit) = object : SdpObserver {
        override fun onCreateSuccess(d: SessionDescription?) { w.post { if (!dead) ok(d) } }
        override fun onSetSuccess() { w.post { if (!dead) ok(null) } }
        override fun onCreateFailure(e: String?) { w.post { if (!dead) bad(e ?: "create failed") } }
        override fun onSetFailure(e: String?) { w.post { if (!dead) bad(e ?: "set failed") } }
    }

    /** the local description once the network addresses are found (at most 2.5 s) */
    private fun gathered(which: String, pc: PeerConnection, done: (String) -> Unit) {
        var fired = false
        val fire = { if (!fired && !dead) { fired = true; done(pc.localDescription?.description.orEmpty()) } }
        if (pc.iceGatheringState() == PeerConnection.IceGatheringState.COMPLETE || which in publicAddr) { fire(); return }
        gatherWait.getOrPut(which) { mutableListOf() }.add(fire)
        w.postDelayed({ fire() }, 2500)
    }

    private fun iceChanged(which: String, state: PeerConnection.IceConnectionState?) {
        val up = state == PeerConnection.IceConnectionState.CONNECTED || state == PeerConnection.IceConnectionState.COMPLETED
        if (up) tlog("$which connected ${since(if (which == "recv") pullAt else pubAt)} ms after its start")
        val down = state == PeerConnection.IceConnectionState.DISCONNECTED || state == PeerConnection.IceConnectionState.FAILED
        if (which == "recv") {
            if (up) { recvConnected = true; recvFails = 0 }
            else if (down) recvConnected = false
            if (state == PeerConnection.IceConnectionState.FAILED) recvFail("ice", "failed")
        } else {
            if (up) { sendConnected = true; sendFails = 0 }
            else if (down) sendConnected = false
            if (state == PeerConnection.IceConnectionState.FAILED) sendFail("ice", "failed")
        }
    }

    // ───────────────────────── watching (worker) ─────────────────────────
    private fun desired(): Set<String> {
        if (pausedClosed) return emptySet()
        val out = LinkedHashSet<String>()
        for (p in pubs) {
            if (p.session == mySession) continue
            for (t in p.tracks) out.add("${p.session}:$t")
        }
        return out
    }

    private fun reconcile() {
        if (dead || busy || enabled != true) return
        val want = desired()
        val drop = pulled.keys.filter { it !in want }
        if (drop.isNotEmpty()) {
            val mids = JSONArray()
            drop.forEach { k -> pulled.remove(k)?.let { p -> mids.put(p.mid); detach(p) } }
            if (recvSession.isEmpty() || mids.length() == 0) { reconcile(); return }
            busy = true
            api("close", JSONObject().put("session", recvSession).put("mids", mids)) { busy = false; reconcile() }
            return
        }
        val now = System.currentTimeMillis()
        val add = want.filter { it !in pulled && now - (notYet[it] ?: 0L) > 3000 }
        if (add.isEmpty()) return
        busy = true
        pull(add)
    }

    private fun pull(keys: List<String>) {
        val want = JSONArray()
        keys.take(16).forEach { k ->   // a full lounge: host + 6 seats, voice and camera = 14 tracks (owner, 8 Dec 2026)
            val i = k.lastIndexOf(':')
            want.put(JSONObject().put("session", k.substring(0, i)).put("track", k.substring(i + 1)))
        }
        val body = JSONObject().put("want", want)
        if (recvSession.isNotEmpty()) body.put("session", recvSession)
        pullAt = SystemClock.elapsedRealtime()
        api("pull", body) { r ->
            tlog("pull ${keys.size} → ${r.status} in ${since(pullAt)} ms")
            if (!r.ok) {
                busy = false
                when {
                    r.status == 409 -> { val t = System.currentTimeMillis(); keys.forEach { notYet[it] = t } } // not sending (yet) / slow down
                    r.status == 403 || r.status == 410 -> {}                                                  // the room page shows it
                    r.status == 0 -> w.postDelayed({ reconcile() }, 3000)                                    // no internet: again soon
                    else -> recvFail("pull", "${r.status} ${r.code}")
                }
                return@api
            }
            val session = r.data.optString("session")
            if (recvSession.isNotEmpty() && session != recvSession) closeRecv()
            recvSession = session
            val pc = recvPc ?: newRecvPc()
            if (pc == null) { busy = false; recvFail("pc", "no peer connection"); return@api }
            val tracks = r.data.optJSONArray("tracks") ?: JSONArray()
            val offer = r.data.optString("sdp")
            if (!r.data.optBoolean("renegotiate") || offer.isEmpty()) { record(tracks); busy = false; reconcile(); return@api }
            pc.setRemoteDescription(sdp({
                pc.createAnswer(sdp({ ans ->
                    if (ans == null) { busy = false; recvFail("answer", "empty"); return@sdp }
                    pc.setLocalDescription(sdp({
                        gathered("recv", pc) { local ->
                            tlog("recv answer ready (addresses found) at ${since(pullAt)} ms")
                            api("answer", JSONObject().put("session", recvSession).put("sdp", local)) { a ->
                                tlog("recv answer → ${a.status} at ${since(pullAt)} ms")
                                busy = false
                                if (!a.ok) { if (a.status == 0) { closeRecv(); w.postDelayed({ reconcile() }, 3000) } else recvFail("answer", "${a.status} ${a.code}"); return@api }
                                record(tracks)
                                watchRecv()
                                reconcile()
                            }
                        }
                    }, { e -> busy = false; recvFail("local", e) }), ans)
                }, { e -> busy = false; recvFail("create", e) }), MediaConstraints())
            }, { e -> busy = false; recvFail("offer", e) }), SessionDescription(SessionDescription.Type.OFFER, offer))
        }
    }

    private fun newRecvPc(): PeerConnection? {
        val f = factory ?: return null
        publicAddr.remove("recv")
        val pc = try { f.createPeerConnection(config(), observer("recv")) } catch (t: Throwable) { null } ?: return null
        recvPc = pc
        recvConnected = false
        return pc
    }

    /** the tracks Cloudflare gave me: each to its person's box (video) or to the speaker (voice) */
    private fun record(tracks: JSONArray) {
        val pc = recvPc ?: return
        val now = System.currentTimeMillis()
        for (i in 0 until tracks.length()) {
            val t = tracks.optJSONObject(i) ?: continue
            val key = "${t.optString("session")}:${t.optString("track")}"
            if (t.optString("error").isNotEmpty()) { notYet[key] = now; continue }
            val mid = t.optString("mid")
            val uid = pubs.firstOrNull { it.session == t.optString("session") }?.uid ?: 0
            val video = t.optString("track") == "v"
            val track = try { pc.transceivers.firstOrNull { it.mid == mid }?.receiver?.track() } catch (e: Throwable) { null }
            val p = Pulled(mid, uid, video, track)
            pulled[key] = p
            notYet.remove(key)
            try {
                if (video) {
                    val pr = proxyFor(uid)
                    pr.frames = 0
                    (track as? VideoTrack)?.addSink(pr)
                } else (track as? AudioTrack)?.setEnabled(!paused && !soundOff)
            } catch (e: Throwable) { }
        }
    }

    private fun detach(p: Pulled) {
        if (!p.video) return
        try { (p.track as? VideoTrack)?.removeSink(proxyFor(p.uid)) } catch (e: Throwable) { }
        if (remoteOn.remove(p.uid) == true) { val uid = p.uid; ui { listener.onRemoteVideo(uid, false) } }
    }

    /** not connected 15 s after Cloudflare's offer was answered: start again */
    private fun watchRecv() {
        if (recvConnected) return
        val pc = recvPc
        w.postDelayed({ if (!dead && recvPc === pc && !recvConnected) recvFail("ice", "no connection in 15 s") }, 15_000)
    }

    private fun recvFail(stage: String, why: String) {
        closeRecv()
        if (!online) { tlog("recv: $stage $why while the phone has no internet — waiting for it"); return }
        recvFails += 1
        if (recvFails <= 2) { w.postDelayed({ reconcile() }, 2000L * recvFails); return }
        // a watcher alone never switches the live: say so, report it, and keep trying now and then
        ui { listener.onVideoError("Live video couldn't connect. Check your internet.") }
        onFail(false, stage, why)
        recvFails = 0
        w.postDelayed({ reconcile() }, 15_000)
    }

    private fun closeRecv() {
        pulled.values.forEach { detach(it) }
        pulled.clear()
        gatherWait.remove("recv")
        publicAddr.remove("recv")
        recvSession = ""
        recvConnected = false
        val pc = recvPc
        recvPc = null
        try { pc?.dispose() } catch (t: Throwable) { }
    }

    // ───────────────────────── sending (worker) ─────────────────────────
    private fun publish() {
        if (dead || !publisher || publishing || starting || enabled != true) return
        starting = true
        val audio = audioOnly
        ui {
            val ask: ((Boolean) -> Unit) -> Unit = if (audio) listener::askMic else listener::askCameraMic
            ask { ok ->
                w.post {
                    if (dead || !publisher) { starting = false; return@post }
                    if (!ok) {
                        starting = false
                        ui { listener.onVideoError(if (audio) "Allow the microphone to talk in the live." else "Allow the camera and microphone to go on video.") }
                        return@post
                    }
                    startSend()
                }
            }
        }
    }

    private fun startSend() {
        val f = factory ?: run { starting = false; return }
        try {
            val asrc = f.createAudioSource(MediaConstraints())
            audioSrc = asrc
            val at = f.createAudioTrack("a", asrc)
            at.setEnabled(!(muted || paused))
            audioTrack = at
            if (!audioOnly) makeCamera(f)
            val vt = videoTrack
            publicAddr.remove("send")
            val pc = f.createPeerConnection(config(), observer("send")) ?: throw IllegalStateException("no peer connection")
            sendPc = pc
            sendConnected = false
            val init = { RtpTransceiver.RtpTransceiverInit(RtpTransceiver.RtpTransceiverDirection.SEND_ONLY, listOf("tf")) }
            val aTx = pc.addTransceiver(at, init())
            val vTx = if (vt != null) pc.addTransceiver(vt, init()) else null
            audioSender = aTx.sender
            videoSender = vTx?.sender
            pubAt = SystemClock.elapsedRealtime()
            pc.createOffer(sdp({ offer ->
                if (offer == null) { sendFail("offer", "empty"); return@sdp }
                pc.setLocalDescription(sdp({
                    gathered("send", pc) { local ->
                        tlog("send offer ready (addresses found) at ${since(pubAt)} ms")
                        val tracks = JSONArray().put(JSONObject().put("mid", aTx.mid.orEmpty()).put("name", "a"))
                        if (vTx != null) tracks.put(JSONObject().put("mid", vTx.mid.orEmpty()).put("name", "v"))
                        api("publish", JSONObject().put("sdp", local).put("tracks", tracks)) { r -> published(pc, r) }
                    }
                }, { e -> sendFail("local", e) }), offer)
            }, { e -> sendFail("create", e) }), MediaConstraints())
        } catch (t: Throwable) {
            sendFail("start", t.message ?: "start failed")
        }
    }

    private fun published(pc: PeerConnection, r: LiveApi.Res) {
        if (sendPc !== pc) return
        tlog("publish → ${r.status} at ${since(pubAt)} ms")
        if (!r.ok) {
            if (r.status == 403 && publishTries++ < 3) {
                // the server doesn't have me on the seat yet: try again a little later
                closeSend()
                w.postDelayed({ if (!dead && publisher) publish() }, 2000)
                return
            }
            if (r.status == 403 || r.status == 410) { closeSend(); return }
            if (r.status == 0) { closeSend(); w.postDelayed({ if (!dead && publisher && !publishing && !starting) publish() }, 3000); return }
            sendFail("publish", "${r.status} ${r.code}")
            return
        }
        val answer = r.data.optString("sdp")
        mySession = r.data.optString("session")
        pc.setRemoteDescription(sdp({
            starting = false
            publishing = true
            publishTries = 0
            sizeForBox()
            ui { listener.onRemoteVideo(0, sendingVideo) }
            w.postDelayed({ if (!dead && sendPc === pc && !sendConnected) sendFail("ice", "no connection in 15 s") }, 15_000)
            reconcile() // my own tracks are never pulled
        }, { e -> sendFail("answer", e) }), SessionDescription(SessionDescription.Type.ANSWER, answer))
    }

    private fun makeCamera(f: PeerConnectionFactory) {
        val en: CameraEnumerator = if (Camera2Enumerator.isSupported(ctx)) Camera2Enumerator(ctx) else Camera1Enumerator(true)
        val name = en.deviceNames.firstOrNull { if (backCam) en.isBackFacing(it) else en.isFrontFacing(it) } ?: en.deviceNames.firstOrNull() ?: return
        val cap = en.createCapturer(name, null) ?: return
        val h = SurfaceTextureHelper.create("tf-cap", eglBase!!.eglBaseContext)
        val src = f.createVideoSource(cap.isScreencast)
        cap.initialize(h, ctx.applicationContext, src.capturerObserver)
        capturer = cap
        helper = h
        videoSrc = src
        videoTrack = f.createVideoTrack("v", src).also { it.addSink(localProxy) }
        camera()
    }

    /** the front camera ⇄ the back one; my own picture is a mirror only from the front one */
    override fun flip() {
        w.post {
            val cap = capturer
            if (dead || cap == null || !capturing) return@post
            val en: CameraEnumerator = if (Camera2Enumerator.isSupported(ctx)) Camera2Enumerator(ctx) else Camera1Enumerator(true)
            val toBack = !backCam
            val name = en.deviceNames.firstOrNull { if (toBack) en.isBackFacing(it) else en.isFrontFacing(it) } ?: return@post
            try {
                cap.switchCamera(object : CameraVideoCapturer.CameraSwitchHandler {
                    override fun onCameraSwitchDone(front: Boolean) { backCam = !front; ui { localViewV?.setMirrored(front) } }
                    override fun onCameraSwitchError(e: String?) { tlog("flip: $e") }
                }, name)
            } catch (t: Throwable) { tlog("flip: ${t.message}") }
        }
    }

    /** the camera runs only while it is sent (not off, not away, not an audio seat) */
    private fun camera() {
        val cap = capturer ?: return
        val on = !camOff && !paused && !audioOnly
        try { videoTrack?.setEnabled(on) } catch (t: Throwable) { }
        try {
            if (on && !capturing) {
                capBig = bigUid != 0 && bigUid == myUid
                if (capBig) cap.startCapture(640, 360, fps) else cap.startCapture(320, 180, fps)
                capturing = true
            } else if (!on && capturing) {
                cap.stopCapture()
                capturing = false
            }
        } catch (t: Throwable) { }
    }

    /** the big box sends a sharper picture (Cloudflare charges for what it sends to each watcher) */
    private fun sizeForBox() {
        val big = bigUid != 0 && bigUid == myUid
        val cap = capturer
        if (cap != null && capturing && big != capBig) {
            try { if (big) cap.changeCaptureFormat(640, 360, fps) else cap.changeCaptureFormat(320, 180, fps) } catch (t: Throwable) { }
            capBig = big
        }
        try {
            videoSender?.let { s ->
                val p = s.parameters
                p.encodings.firstOrNull()?.let { e -> e.maxBitrateBps = if (big) 450_000 else 150_000; e.maxFramerate = fps }
                s.setParameters(p)
            }
            audioSender?.let { s ->
                val p = s.parameters
                p.encodings.firstOrNull()?.let { e -> e.maxBitrateBps = 32_000 }
                s.setParameters(p)
            }
        } catch (t: Throwable) { }
    }

    private fun sendFail(stage: String, why: String) {
        closeSend()
        if (!publisher || dead) return
        if (!online) { tlog("send: $stage $why while the phone has no internet — waiting for it"); return }
        sendFails += 1
        if (sendFails < 2) { w.postDelayed({ if (!dead && publisher) publish() }, 1500); return }
        // twice: tell the person; LoungeVideo tries again a little later (there is no other video service for Live)
        ui { listener.onVideoError("Your live video couldn't connect. Trying again…") }
        onFail(true, stage, why)
    }

    private fun closeSend() {
        starting = false
        val wasPublishing = publishing
        publishing = false
        mySession = ""
        gatherWait.remove("send")
        publicAddr.remove("send")
        try { if (capturing) capturer?.stopCapture() } catch (t: Throwable) { }
        capturing = false
        val pc = sendPc
        sendPc = null
        videoSender = null
        audioSender = null
        try { pc?.dispose() } catch (t: Throwable) { }
        try { videoTrack?.removeSink(localProxy) } catch (t: Throwable) { }
        try { videoTrack?.dispose() } catch (t: Throwable) { }
        try { videoSrc?.dispose() } catch (t: Throwable) { }
        try { capturer?.dispose() } catch (t: Throwable) { }
        try { helper?.dispose() } catch (t: Throwable) { }
        try { audioTrack?.dispose() } catch (t: Throwable) { }
        try { audioSrc?.dispose() } catch (t: Throwable) { }
        videoTrack = null; videoSrc = null; capturer = null; helper = null; audioTrack = null; audioSrc = null
        if (wasPublishing) ui { listener.onRemoteVideo(0, false) }
    }

    // ───────────────────────── the phone's internet (worker) ─────────────────────────
    private fun watchNetwork(on: Boolean) {
        val c = cm ?: return
        if (on && netCb == null) {
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { w.post { if (!dead) networkBack() } }
                override fun onLost(network: Network) {
                    w.post {
                        if (dead) return@post
                        val now = try { c.activeNetwork } catch (t: Throwable) { null }
                        online = now != null && now != network
                        if (!online) { wasOffline = true; tlog("internet lost") } else tlog("network $network gone, $now still there")
                    }
                }
            }
            try { c.registerDefaultNetworkCallback(cb); netCb = cb } catch (t: Throwable) { tlog("can't watch the internet: ${t.message}") }
        } else if (!on) {
            netCb?.let { try { c.unregisterNetworkCallback(it) } catch (t: Throwable) { } }
            netCb = null
        }
    }

    /** the internet is back: what stopped starts again (what still works carries on — the address search keeps going) */
    private fun networkBack() {
        online = true
        if (!wasOffline) return
        wasOffline = false
        tlog("internet back")
        w.postDelayed({
            if (dead || !online) return@postDelayed
            if (publisher && !starting && (!publishing || !sendConnected)) { tlog("send: starting again"); sendFails = 0; publishTries = 0; if (publishing) closeSend(); publish() }
            if (recvPc != null && !recvConnected) { tlog("recv: starting again"); closeRecv() }
            recvFails = 0
            reconcile()
        }, 4000)
    }

    // ───────────────────────── who is talking (worker, every 0.7 s) ─────────────────────────
    private fun stats() {
        val rpc = recvPc
        val spc = sendPc
        val loud = HashSet<Int>()
        var pending = (if (rpc != null) 1 else 0) + (if (spc != null && publishing) 1 else 0)
        val finish = {
            pending -= 1
            if (pending <= 0) {
                val now = if (paused) emptySet() else loud.toSet()
                if (now != speaking) { speaking = now; ui { listener.onSpeaking(now) } }
            }
        }
        if (pending == 0) { finish(); return }
        rpc?.getStats { report ->
            w.post {
                if (dead) return@post
                val byMid = pulled.values.associateBy { it.mid }
                for (s in report.statsMap.values) {
                    if (s.type != "inbound-rtp" || s.members["kind"] != "audio") continue
                    val level = (s.members["audioLevel"] as? Number)?.toDouble() ?: 0.0
                    val mid = s.members["mid"] as? String
                    val p = if (mid != null) byMid[mid] else null
                    if (p != null && level > 0.05) loud.add(p.uid)
                }
                finish()
            }
        }
        if (spc != null && publishing) spc.getStats { report ->
            w.post {
                if (dead) return@post
                val me = report.statsMap.values.any { s ->
                    s.type == "media-source" && s.members["kind"] == "audio" && ((s.members["audioLevel"] as? Number)?.toDouble() ?: 0.0) > 0.05
                }
                if (me && !muted && myUid != 0) loud.add(myUid)
                finish()
            }
        }
    }

    /** (the real-Cloudflare test) bytes received so far on the watching connection, and how many video frames shown */
    fun receivedBytes(done: (Long) -> Unit) {
        w.post {
            val pc = recvPc
            if (pc == null || dead) { done(0L); return@post }
            pc.getStats { rep ->
                var n = 0L
                for (s in rep.statsMap.values) if (s.type == "inbound-rtp") n += (s.members["bytesReceived"] as? Number)?.toLong() ?: 0L
                done(n)
            }
        }
    }

    // ───────────────────────── sound to the loudspeaker (like Agora did) ─────────────────────────
    @Suppress("DEPRECATION")
    private fun routeAudio(on: Boolean) {
        try {
            if (on && !audioSet) {
                oldMode = am.mode
                oldSpeaker = am.isSpeakerphoneOn
                am.mode = AudioManager.MODE_IN_COMMUNICATION
                if (!am.isWiredHeadsetOn && !am.isBluetoothScoOn && !am.isBluetoothA2dpOn) am.isSpeakerphoneOn = true
                audioSet = true
            } else if (!on && audioSet) {
                am.mode = oldMode
                am.isSpeakerphoneOn = oldSpeaker
                audioSet = false
            }
        } catch (t: Throwable) { }
    }
}
