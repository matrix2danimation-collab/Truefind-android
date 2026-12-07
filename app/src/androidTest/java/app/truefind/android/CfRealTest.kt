package app.truefind.android

import android.Manifest
import android.content.Intent
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * The Video Lounge through the REAL Cloudflare (owner, 8 Dec 2026), through the REAL server: two test people made by
 * the workflow (ci/cf_e2e_setup.py) — a host who went live on Cloudflare and a viewer who joined. On this emulator:
 * the host's CfLounge sends the (emulated) camera and mic, the viewer's CfLounge watches; the test checks the
 * picture arrives, how much data it uses, camera off / on, and watching again after the app was away.
 * Runs only when the workflow passes the test people (cfApi …); skipped in every other test run.
 * Pictures go to /data/local/tmp/tf-shots (CF01 …), notes to the log ("TFTEST").
 */
@RunWith(AndroidJUnit4::class)
class CfRealTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val args = InstrumentationRegistry.getArguments()
    private val dir = "/data/local/tmp/tf-shots"
    private val problems = ArrayList<String>()
    private val pool = Executors.newFixedThreadPool(3)
    private val main = Handler(Looper.getMainLooper())
    private var host: CfLounge? = null
    private var viewer: CfLounge? = null
    private var a: LiveTestActivity? = null

    private fun note(s: String) { Log.i("TFTEST", s) }
    private fun check(ok: Boolean, what: String) { note((if (ok) "ok: " else "PROBLEM: ") + what); if (!ok) problems.add(what) }
    private fun pause(ms: Long) = Thread.sleep(ms)
    private fun mainSync(f: () -> Unit) = inst.runOnMainSync { f() }
    private fun <T> onMain(f: () -> T): T { var r: T? = null; inst.runOnMainSync { r = f() }; @Suppress("UNCHECKED_CAST") return r as T }
    private fun shell(cmd: String) { try { inst.uiAutomation.executeShellCommand(cmd).close() } catch (e: Exception) { } }
    private fun shot(name: String) { note("shot: $name"); pause(300); shell("screencap -p $dir/$name.png") }

    /** the real server, as one of the test people */
    private fun post(fn: String, body: JSONObject, jwt: String): Pair<Int, JSONObject> {
        val api = args.getString("cfApi")!!
        val c = URL("$api/$fn").openConnection() as HttpURLConnection
        return try {
            c.requestMethod = "POST"
            c.connectTimeout = 15000; c.readTimeout = 30000
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty("Accept", "application/json")
            c.setRequestProperty("X-App-Id", "truefind")
            c.setRequestProperty("Authorization", "Bearer $jwt")
            c.doOutput = true
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText().orEmpty()
            code to (try { JSONObject(text) } catch (e: Exception) { JSONObject().put("raw", text.take(200)) })
        } catch (e: Exception) { 0 to JSONObject().put("error", "network: ${e.message}") } finally { c.disconnect() }
    }

    /** what CfLounge calls instead of LiveApi.rtc: the same liveRtc, signed in as [jwt] */
    private fun realApi(jwt: String, tag: String): (String, JSONObject, (LiveApi.Res) -> Unit) -> Unit = { action, body, done ->
        val payload = JSONObject(body.toString()).put("action", action)
        pool.execute {
            val (code, json) = post("liveRtc", payload, jwt)
            note("$tag liveRtc $action → $code ${if (code != 200) json.toString().take(160) else ""}")
            main.post { done(LiveApi.Res(Api.Result(code, json, if (code in 200..299) null else "http $code"))) }
        }
    }

    private class Ears(val tag: String, val errs: MutableList<String>) : LoungeVideo.Listener {
        override fun onVideoEnabled(on: Boolean) { Log.i("TFTEST", "$tag video enabled: $on") }
        override fun onRemoteVideo(uid: Int, on: Boolean) { Log.i("TFTEST", "$tag picture $uid: $on") }
        override fun onSpeaking(uids: Set<Int>) {}
        override fun onVideoError(msg: String) { Log.i("TFTEST", "$tag error: $msg"); errs.add("$tag: $msg") }
        override fun askCameraMic(done: (Boolean) -> Unit) = done(true)
        override fun askMic(done: (Boolean) -> Unit) = done(true)
    }

    private fun bytes(l: CfLounge): Long {
        val got = CountDownLatch(1)
        var n = 0L
        l.receivedBytes { n = it; got.countDown() }
        got.await(5, TimeUnit.SECONDS)
        return n
    }

    @Test fun realCloudflare() {
        val api = args.getString("cfApi")
        assumeTrue("not the real-Cloudflare run", !api.isNullOrEmpty())
        val room = args.getString("cfRoom")!!
        val hostJwt = args.getString("cfHost")!!
        val viewerJwt = args.getString("cfViewer")!!
        shell("mkdir -p $dir")
        val ctx = inst.targetContext
        for (p in listOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)) try { inst.uiAutomation.grantRuntimePermission(ctx.packageName, p) } catch (e: Exception) { }

        // a screen to show the pictures on
        val ready = CountDownLatch(1)
        LiveTestActivity.resumed = ready
        ctx.startActivity(Intent(ctx, LiveTestActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        ready.await(60, TimeUnit.SECONDS)
        a = LiveTestActivity.last

        check(CfLounge.supported(ctx), "WebRTC loads on the phone")
        var (code, hs) = post("liveRoom", JSONObject().put("action", "state").put("room_id", room), hostJwt)
        check(code == 200 && hs.optJSONObject("rtc")?.optString("engine") == "cf", "the test live is on Cloudflare ($code ${hs.optJSONObject("rtc")})")
        val hostUid = hs.optJSONObject("host")?.optInt("agora_uid") ?: 0
        val errs = ArrayList<String>()
        val fails = ArrayList<String>()

        // ── the host sends ──
        mainSync {
            host = CfLounge(ctx, room, Ears("host", errs), realApi(hostJwt, "host")) { p, s, w -> fails.add("host $p $s $w") }.also {
                it.setRtc(hs.optJSONObject("rtc"), hostUid, hostUid)
                it.start()
                it.setSeat(true, false)
            }
        }
        var hostSession = ""
        for (i in 0 until 20) {
            pause(2000)
            hs = post("liveRoom", JSONObject().put("action", "state").put("room_id", room), hostJwt).second
            mainSync { host?.setRtc(hs.optJSONObject("rtc"), hostUid, hostUid) }
            val pubs = hs.optJSONObject("rtc")?.optJSONArray("pubs")
            hostSession = (0 until (pubs?.length() ?: 0)).mapNotNull { pubs?.optJSONObject(it) }.firstOrNull { it.optInt("uid") == hostUid }?.optString("session").orEmpty()
            if (hostSession.isNotEmpty() && onMain { host?.sendingVideo == true }) break
        }
        check(hostSession.isNotEmpty(), "the host's camera and mic reached Cloudflare (session in the room)")
        check(onMain { host?.sendingVideo == true }, "the host sends video")

        // ── the viewer watches ──
        var vs = post("liveRoom", JSONObject().put("action", "join").put("room_id", room), viewerJwt).second
        val viewerUid = vs.optJSONObject("me")?.optInt("agora_uid") ?: 0
        val t0 = System.currentTimeMillis()
        mainSync {
            viewer = CfLounge(ctx, room, Ears("viewer", errs), realApi(viewerJwt, "viewer")) { p, s, w -> fails.add("viewer $p $s $w") }.also {
                it.setRtc(vs.optJSONObject("rtc"), hostUid, viewerUid)
                it.start()
            }
        }
        // the boxes: the host's own camera (left) and what the viewer gets (right)
        mainSync {
            val act = a ?: return@mainSync
            val row = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; setBackgroundColor(Color.BLACK) }
            fun box(label: String, v: android.view.View?) = FrameLayout(act).apply {
                setBackgroundColor(Color.DKGRAY)
                if (v != null) addView(v, FrameLayout.LayoutParams(-1, -1))
                addView(TextView(act).apply { text = label; setTextColor(Color.WHITE); textSize = 14f; setPadding(16, 16, 16, 16) })
            }
            row.addView(box("Host camera (sending)", host?.localView()), LinearLayout.LayoutParams(0, -1, 1f))
            row.addView(box("Viewer (through Cloudflare)", viewer?.viewFor(hostUid)), LinearLayout.LayoutParams(0, -1, 1f))
            act.addContentView(row, FrameLayout.LayoutParams(-1, -1))
        }
        var seen = false
        for (i in 0 until 30) {
            pause(1500)
            vs = post("liveRoom", JSONObject().put("action", "state").put("room_id", room), viewerJwt).second
            mainSync { viewer?.setRtc(vs.optJSONObject("rtc"), hostUid, viewerUid) }
            if (i % 3 == 0) post("liveRoom", JSONObject().put("action", "state").put("room_id", room), hostJwt) // keeps the live on
            if (onMain { viewer?.hasVideo(hostUid) == true }) { seen = true; break }
        }
        val firstMs = System.currentTimeMillis() - t0
        check(seen, "the viewer sees the host's video through Cloudflare (after ${firstMs / 1000.0} s)")
        pause(3000)
        shot("CF01_real_cloudflare")

        // ── how much data one watcher gets (Cloudflare charges for it): the host alone in the big box ──
        val v = viewer!!
        val b1 = bytes(v)
        pause(10_000)
        val b2 = bytes(v)
        val kbps = (b2 - b1) * 8 / 10.0 / 1000.0
        note("viewer receives $kbps kbit/s (host alone, big box; the fund counts 563 with headers)")
        check(kbps in 5.0..700.0, "one watcher's data stays within what the Live fund counts ($kbps kbit/s)")
        post("liveRoom", JSONObject().put("action", "state").put("room_id", room), hostJwt)

        // ── camera off → the photo; on → the picture again ──
        post("liveRoom", JSONObject().put("action", "camera").put("room_id", room).put("off", true), hostJwt)
        mainSync { host?.setCamOff(true) }
        var off = false
        for (i in 0 until 10) {
            pause(1500)
            vs = post("liveRoom", JSONObject().put("action", "state").put("room_id", room), viewerJwt).second
            mainSync { viewer?.setRtc(vs.optJSONObject("rtc"), hostUid, viewerUid) }
            if (onMain { viewer?.hasVideo(hostUid) == false }) { off = true; break }
        }
        check(off, "camera off: the viewer shows the photo")
        shot("CF02_camera_off")
        post("liveRoom", JSONObject().put("action", "camera").put("room_id", room).put("off", false), hostJwt)
        mainSync { host?.setCamOff(false) }
        var on = false
        for (i in 0 until 12) {
            pause(1500)
            vs = post("liveRoom", JSONObject().put("action", "state").put("room_id", room), viewerJwt).second
            mainSync { viewer?.setRtc(vs.optJSONObject("rtc"), hostUid, viewerUid) }
            if (onMain { viewer?.hasVideo(hostUid) == true }) { on = true; break }
        }
        check(on, "camera on again: the picture comes back")
        post("liveRoom", JSONObject().put("action", "state").put("room_id", room), hostJwt)

        // ── the viewer's app goes away 12 s (stops watching: no data) and comes back (watches again) ──
        mainSync { viewer?.setPaused(true) }
        pause(12_000)
        post("liveRoom", JSONObject().put("action", "state").put("room_id", room), hostJwt)
        val away1 = bytes(v)
        pause(4000)
        val away2 = bytes(v)
        check(away2 - away1 < 4000, "away: no video comes in (${away2 - away1} bytes in 4 s)")
        mainSync { viewer?.setPaused(false) }
        var back = false
        for (i in 0 until 15) {
            pause(1500)
            vs = post("liveRoom", JSONObject().put("action", "state").put("room_id", room), viewerJwt).second
            mainSync { viewer?.setRtc(vs.optJSONObject("rtc"), hostUid, viewerUid) }
            if (i % 3 == 0) post("liveRoom", JSONObject().put("action", "state").put("room_id", room), hostJwt)
            if (onMain { viewer?.hasVideo(hostUid) == true }) { back = true; break }
        }
        check(back, "back in the app: watching again")
        shot("CF03_back")

        check(fails.isEmpty(), "no Cloudflare failure reported: $fails")
        check(errs.isEmpty(), "no error shown: $errs")
        note("RESULT: ${if (problems.isEmpty()) "all good" else "problems: $problems"}")
        assertTrue("Problems: $problems", problems.isEmpty())
    }

    @After fun end() {
        try { inst.runOnMainSync { host?.stop(); viewer?.stop() } } catch (e: Throwable) { }
        try { inst.runOnMainSync { a?.finish() } } catch (e: Throwable) { }
        Thread.sleep(1500)
        File(dir).listFiles()?.forEach { Log.i("TFTEST", "file ${it.name}") }
    }
}
