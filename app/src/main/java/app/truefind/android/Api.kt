package app.truefind.android

import androidx.core.content.edit

import android.os.Handler
import android.os.Looper
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Calls the app's backend functions (getOnlineNow, getWallet, startCall, follow, getAppConfig …) and tables.
 * Since 24 Nov 2026 they run on Supabase ([Supa]): the "api" Edge Function answers the same addresses Base44
 * did, so the paths below are unchanged. The sign-in is Supabase Auth ([Auth]): [token] is renewed by itself
 * before it runs out, and a request the server answered with "session_expired" is asked once more with a new one.
 */
object Api {
    /** the website (truefindapp.com): web pages only — policies, invite and share links. The server is [base]. */
    @Volatile var origin: String = MainActivity.START_URL.trimEnd('/')
    @Volatile var appId: String = ""
    @Volatile var token: String = ""
    /** where every function and table of the app is asked: …/api/apps/<id> on Supabase's "api" function */
    val base: String get() = "${Supa.API}/api/apps/${appId.ifEmpty { Supa.APP_ID }}"

    class Result(val status: Int, val data: JSONObject, val error: String?) {
        val ok get() = status in 200..299
    }

    private val pool = Executors.newFixedThreadPool(3)
    /**
     * Its own lane for what the member is waiting for on screen right now (the Wallet, 21 Nov): the 3 lanes
     * above are shared by every page's reads and the background work (online pings, the number on Find …).
     * When the server answers slowly they can all be taken for up to 30 s each, and the Wallet's own asks
     * then waited in the queue behind them — "loading" for a long time with nothing wrong on the Wallet.
     */
    private val frontPool = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())
    /** a connection gets this long to open (was 15 s per server address) */
    private const val CONNECT_MS = 10000
    /** cuts off a request that went over its whole time ([requestOnce]) */
    private val guard = java.util.concurrent.Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "tf-api-guard").apply { isDaemon = true } }
    /**
     * What was read from the server (a page's people, coins, lists, pictures) goes back to the screen that
     * asked — but not in the middle of a page move: filling a page while it slides made the move stop half
     * way. It then waits the few tenths of a second until the move ends. Anything you do (a call, a message,
     * a payment, saving) is never held back.
     */
    private fun deliver(block: () -> Unit) { main.post { PageFx.whenStill("an answer", block) } }
    /** an action's answer: at once */
    private fun <T> act(work: () -> T, done: (T) -> Unit) { pool.execute { val r = work(); main.post { done(r) } } }

    val ready: Boolean get() = Demo.on || (appId.isNotEmpty() && token.isNotEmpty())

    // ── the owner's brake and a spread-out clock (8 Dec 2026, scale: "1 lakh online at once") ──
    /**
     * The owner's brake (AppConfig.poll_pace, sent with every answer as X-TF-Pace and in tf_beat): 1 = normal,
     * 2 = every background refresh of the screens (online people, chats, lists …) waits twice as long. For a sudden
     * flood of people: the server is never asked more than it can answer, and the screens keep what they show.
     */
    @Volatile var serverPace: Double = 1.0
        private set
    fun takePace(v: Double) { if (!v.isNaN() && v >= 1.0) serverPace = minOf(10.0, v) }
    /**
     * A background screen refresh's wait: [ms] × the owner's brake, ± 15 % — a lakh phones that opened True Find at
     * the same moment (a notification to everyone, the server back after a blip) must not all ask in the same second.
     * Only for refreshes of what is already on screen, never for a call's own steps.
     */
    fun pace(ms: Long): Long = (ms * serverPace * (0.85 + Math.random() * 0.3)).toLong()

    /** the bytes of an answer: unpacked when the server sent them gzip-packed (it does when asked: X-TF-Gzip) */
    private fun textOf(bytes: ByteArray?): String {
        if (bytes == null || bytes.isEmpty()) return ""
        if (bytes.size > 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) {
            return try { java.util.zip.GZIPInputStream(java.io.ByteArrayInputStream(bytes)).use { it.readBytes() }.toString(Charsets.UTF_8) } catch (e: Exception) { "" }
        }
        return bytes.toString(Charsets.UTF_8)
    }

    fun invoke(name: String, payload: JSONObject = JSONObject(), timeoutMs: Int = 30000, done: (Result) -> Unit) =
        invokeOn(pool, name, payload, timeoutMs, done)
    /** the same as [invoke], on the front lane: for the page the member is looking at and waiting for */
    fun invokeFront(name: String, payload: JSONObject = JSONObject(), timeoutMs: Int = 30000, done: (Result) -> Unit) =
        invokeOn(frontPool, name, payload, timeoutMs, done)
    private fun invokeOn(ex: java.util.concurrent.ExecutorService, name: String, payload: JSONObject, timeoutMs: Int, done0: (Result) -> Unit) {
        // (App Health: the final answer of the Google Play steps tells whether a payment got stuck — AppHealth.answer)
        // (test builds: how long the screen took to take in each answer — the page speed report names the slow ones)
        val done: (Result) -> Unit = { r -> AppHealth.answer(name, r); Perf.timed("answer of $name put on the page") { done0(r) } }
        // reading something (getWallet, getOnlineNow, getChats …) is safe to ask again
        if (name.startsWith("get")) { readWithRetry({ call(name, payload, timeoutMs) }, done, 0, ex, name); return }
        if (name in NOT_AGAIN) { ex.execute { val r = call(name, payload, timeoutMs); main.post { done(r) } }; return }
        actWithBusyRetry({ call(name, payload, timeoutMs) }, done, 0, PATIENT[name] ?: 2, ex)
    }
    /**
     * Actions that wait out a busy server longer by themselves (more tries, each wait at most 5 s): a call must
     * ring if it possibly can (owner, 20 Nov: "Couldn't connect · The server is busy" again and again on Call Back).
     * Only when nothing was done yet (retry_safe) — the call is never started twice.
     */
    private val PATIENT = mapOf("startCall" to 4)
    /** actions that reach outside services first (an SMS, a payment order, an email): never asked again by themselves */
    private val NOT_AGAIN = setOf("sendPhoneOtp", "verifyPhoneOtp", "checkPhoneLogin", "whatsappCheck", "createPremiumCheckout",
        "createCreditsCheckout", "topUpWallet", "support", "deleteAccount", "adminPayouts")
    /** asked once: the screen asks again itself (a chat message with its own key) */
    fun invokeOnce(name: String, payload: JSONObject, timeoutMs: Int = 30000, done: (Result) -> Unit) {
        pool.execute { val r = call(name, payload, timeoutMs); main.post { done(r) } }
    }
    /**
     * Chat messages' own lane (owner, 30 Nov: "send should go the moment I tap, like Instagram"): on the 3 shared
     * lanes a message waited in the queue behind the pages' reads and the background work (up to 30 s each when
     * the server answered slowly). Asked once, like [invokeOnce]: the chat asks again itself, with the message's key.
     */
    private val sendPool = Executors.newFixedThreadPool(2)
    fun invokeSend(name: String, payload: JSONObject, timeoutMs: Int = 20000, done: (Result) -> Unit) {
        sendPool.execute { val r = call(name, payload, timeoutMs); main.post { done(r) } }
    }

    // ── a busy platform (20 Nov) ──
    // Base44 answers 429 "Rate limit exceeded … after N s" when the app's server calls together go over their
    // shared allowance. The functions now wait a little themselves and then answer { error: "busy",
    // retry_after, retry_safe }. An action is asked again by itself only when the server says nothing was
    // saved yet (retry_safe) — after the wait it named (1–10 s), at most twice; otherwise the member reads
    // "The server is busy. Please try again in a moment." (never "Something went wrong").
    private const val BUSY_TEXT = "The server is busy. Please try again in a moment."
    /** a server answer that means "too many requests right now" (not "the person is busy on a call": that is 409) */
    fun isServerBusy(code: Int, json: JSONObject, text: String = ""): Boolean = code == 429 &&
        (json.optString("error") == "busy" || json.optBoolean("rate_limited") || json.optBoolean("server_busy") ||
            Regex("rate.?limit|too many requests", RegexOption.IGNORE_CASE).containsMatchIn(json.optString("error") + " " + json.optString("message") + " " + text.take(300)))
    /** seconds the server asked to wait (1–10; 4 when it didn't say) */
    fun busyWaitMs(r: Result): Long = (r.data.optDouble("retry_after", 4.0).takeIf { !it.isNaN() } ?: 4.0).let { (it * 1000).toLong().coerceIn(1000L, 10_000L) }
    /** the same wait, spread (24 Nov): every phone told "busy, 6 s" asked again at the very same moment and met
     *  the busy server together — now each waits 100–150 % of it, a moment of its own */
    private fun spreadWaitMs(r: Result): Long = busyWaitMs(r).let { it + (Math.random() * it * 0.5).toLong() }
    private fun actWithBusyRetry(work: () -> Result, done: (Result) -> Unit, tries: Int = 0, most: Int = 2, ex: java.util.concurrent.ExecutorService = pool) {
        ex.execute {
            val r = work()
            main.post {
                val again = tries < most && ready && !Demo.on && r.status == 429 && r.data.optBoolean("server_busy") && r.data.optBoolean("retry_safe")
                if (again) main.postDelayed({ actWithBusyRetry(work, done, tries + 1, most, ex) }, if (most > 2) minOf(spreadWaitMs(r), 6500L) else spreadWaitMs(r))
                else done(r)
            }
        }
    }
    /** the answer of a busy platform, made readable on every screen: its words in "error", the old code kept */
    private fun markBusy(code: Int, json: JSONObject, text: String): JSONObject {
        if (!isServerBusy(code, json, text)) return json
        // the platform itself turned the request away (its own "Rate limit exceeded", not one of our functions'
        // answers): nothing ran on the server, so asking again later is always safe (20 Nov)
        val platform = !json.has("rate_limited") && json.optString("error") != "busy" && !json.optBoolean("server_busy")
        val said = json.optString("message").takeIf { it.isNotBlank() && it != "busy" && !platform }
        json.put("error_code", json.optString("error").ifBlank { "busy" })
        if (platform) json.put("platform_said", (json.optString("message").ifBlank { json.optString("detail") }.ifBlank { text }).take(160))
        json.put("error", said ?: BUSY_TEXT)
        json.put("server_busy", true)
        if (platform) json.put("retry_safe", true)
        if (!json.has("retry_after")) {
            val m = Regex("after\\s+(\\d+(?:\\.\\d+)?)\\s*s", RegexOption.IGNORE_CASE).find(json.optString("platform_said") + " " + text.take(300))
            json.put("retry_after", m?.groupValues?.get(1)?.toDoubleOrNull()?.let { Math.ceil(it).toInt() } ?: 4)
        }
        return json
    }

    // ── a read that failed for a moment is asked again ──
    // On the owner's phone the server sometimes answered a read with 500 (or not at all) and the next
    // try worked: the page showed "Try again" / an empty list for nothing. A read (never a payment, a call
    // or a message) is now asked again up to 2 times, 0.7 s and then 1.8 s later, before it counts as failed.
    private fun passing(r: Result) = r.status == 0 || r.status == 408 || r.status == 429 || r.status in 500..599
    private fun readWithRetry(work: () -> Result, done: (Result) -> Unit, tries: Int = 0, ex: java.util.concurrent.ExecutorService = pool, label: String = "a read") {
        ex.execute {
            val r = work()
            main.post {
                // (8 Dec 2026: the waits are spread — 0.7 s / 1.8 s ± 30 % — so phones that met the same busy moment don't all ask again together)
                if (tries < 2 && ready && !Demo.on && passing(r)) main.postDelayed({ readWithRetry(work, done, tries + 1, ex, label) }, if (r.status == 429) spreadWaitMs(r) else ((if (tries == 0) 700L else 1800L) * (0.7 + Math.random() * 0.6)).toLong())
                else PageFx.whenStill(label) { done(r) }
            }
        }
    }

    private fun call(name: String, payload: JSONObject, timeoutMs: Int): Result {
        // a demo person's chat (testing only, SdDemoChat) is answered on the phone — nothing about it goes to the server
        if (Demo.on && Demo.slow) try { Thread.sleep(60_000) } catch (e: InterruptedException) { }   // (test pictures of the loading outlines)
        val result = SdDemoChat.function(name, payload) ?: if (Demo.on) Demo.function(name, payload)
            else request("POST", "/functions/$name", payload.toString().toByteArray(Charsets.UTF_8), "application/json", timeoutMs)
        if (result.ok) MemberPortraits.resolve(name, result.data)
        return result
    }

    /**
     * Any request of this app to the server (same as the web SDK): path after /api/apps/{appId}.
     * The answer is wrapped: an array answer comes back as { "items": [...] }.
     */
    fun request(method: String, path: String, body: ByteArray?, contentType: String?, timeoutMs: Int = 30000): Result {
        if (!ready) return Result(0, JSONObject(), "Not signed in yet")
        val first = requestOnce(method, path, body, contentType, timeoutMs)
        // the sign-in's hour was up (the phone slept past its renewal): a new one, then the same request once more
        if (expired(first) && Auth.renew(true)) return requestOnce(method, path, body, contentType, timeoutMs)
        return first
    }

    /** the server said the sign-in's time is up (401 "session_expired"): [Auth] makes a new one */
    private fun expired(r: Result) = r.status == 401 && r.data.optString("code") == "session_expired"

    private fun requestOnce(method: String, path: String, body: ByteArray?, contentType: String?, timeoutMs: Int): Result {
        count(method, path)
        val t0 = android.os.SystemClock.elapsedRealtime()
        val u0 = android.os.SystemClock.uptimeMillis()
        // the phone slept meanwhile (elapsed time counts sleep, uptime doesn't): not the server's fault
        fun slept() = (android.os.SystemClock.elapsedRealtime() - t0) - (android.os.SystemClock.uptimeMillis() - u0) > 2000
        var conn: HttpURLConnection? = null
        var cutOff: java.util.concurrent.ScheduledFuture<*>? = null
        val cut = java.util.concurrent.atomic.AtomicBoolean(false)
        return try {
            val bearer = Auth.fresh()
            conn = (URL("$base$path").openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = CONNECT_MS
                readTimeout = timeoutMs
                setRequestProperty("Accept", "application/json")
                setRequestProperty("X-App-Id", appId)
                setRequestProperty("Authorization", "Bearer $bearer")
                // big list answers come gzip-packed (about 4× smaller), unpacked below (textOf)
                setRequestProperty("X-TF-Gzip", "1")
                if (body != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", contentType ?: "application/json")
                }
            }
            // a hard end for the whole request (6 Dec 2026: one getAppConfig that may wait 8 s waited 111 s): the
            // connect and read limits count each step and each server address separately, so a slow network could
            // add them up again and again. After its own time + the connect time, the request is cut off.
            val c = conn
            cutOff = guard.schedule({ cut.set(true); try { c?.disconnect() } catch (e: Throwable) { } }, timeoutMs.toLong() + CONNECT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
            if (body != null) conn.outputStream.use { it.write(body) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = textOf(stream?.use { it.readBytes() })
            conn.getHeaderField("X-TF-Pace")?.toDoubleOrNull()?.let { takePace(it) }
            // a public function answered without the sign-in (its hour was up): the next request goes with a new one
            if (conn.getHeaderField("X-Session-Expired") == "1") pool.execute { Auth.renew(true) }
            val json = markBusy(code, try {
                val t = text.trim()
                if (t.startsWith("[")) JSONObject().put("items", org.json.JSONArray(t)) else JSONObject(t)
            } catch (e: Exception) { JSONObject() }, text)
            val err = if (code in 200..299) null else
                (json.optString("error").takeIf { it.isNotBlank() } ?: json.optString("message").takeIf { it.isNotBlank() }
                    ?: ("Something went wrong. Please try again." + tag(code, path)))
            if (code !in 200..299) { note(method, code); signal(code, json) }
            AppHealth.http(path, code, android.os.SystemClock.elapsedRealtime() - t0, null, json, slept())
            Result(code, json, err)
        } catch (e: Exception) {
            val why: Throwable = if (cut.get()) java.net.SocketTimeoutException("cut off after ${timeoutMs + CONNECT_MS} ms") else e
            AppHealth.http(path, 0, android.os.SystemClock.elapsedRealtime() - t0, why, null, slept())
            Result(0, JSONObject(), "Please check your internet and try again.")
        } finally {
            cutOff?.cancel(false)
            conn?.disconnect()
        }
    }

    // ── what went wrong, for finding problems on a real phone ──
    // A server answer without its own message used to say only "Something went wrong": the
    // reason was lost. Now the code and the call's name go with it, e.g. "(429 · getWallet)":
    // 401 = sign-in not accepted, 429 = too many requests, 5xx = the server failed.
    private fun tag(code: Int, path: String) = " ($code · ${path.substringBefore('?').substringAfterLast('/')})"
    private val log = ArrayDeque<String>()
    /** the last failed server answers (newest last), each "time METHOD path → code: start of the answer" */
    val failures: List<String> get() = synchronized(log) { log.toList() }
    // kept on the phone (20 Nov): the list was empty after the app was closed, so a report taken later showed nothing
    @Volatile private var store: android.content.SharedPreferences? = null
    /** MainActivity: where the failed answers are kept between app starts */
    fun keepFailuresIn(ctx: android.content.Context) {
        if (store != null) return
        val sp = ctx.getSharedPreferences("tf_api_log", android.content.Context.MODE_PRIVATE)
        sp.edit { remove("failed") } // discard historic response bodies
        store = sp
        try {
            val a = org.json.JSONArray(sp.getString("status_v2", "[]"))
            synchronized(log) { log.clear(); for (i in 0 until a.length()) log.addLast(a.optString(i)); while (log.size > 40) log.removeFirst() }
        } catch (e: Exception) { }
    }
    private fun note(method: String, code: Int) {
        val t = java.text.SimpleDateFormat("d MMM HH:mm:ss", java.util.Locale.US).format(java.util.Date())
        val line = "$t $method → $code"
        android.util.Log.w("TFApi", line)
        val snap = synchronized(log) { log.addLast(line); while (log.size > 40) log.removeFirst(); log.toList() }
        try { store?.edit { putString("status_v2", org.json.JSONArray(snap).toString()) } } catch (e: Exception) { }
    }

    // ── how many requests this phone sends (page speed report, 20 Nov): every request counts against the member's
    // own allowance on the platform, and every function's reads against the app's shared one ──
    private val sent = ArrayDeque<Pair<Long, String>>()
    private fun count(method: String, path: String) {
        val name = path.substringBefore('?').let { p -> if (p.startsWith("/functions/")) p.removePrefix("/functions/") else "$method ${p.substringAfter("/entities/").substringBefore('/')}" }
        val now = System.currentTimeMillis()
        synchronized(sent) { sent.addLast(now to name); while (sent.isNotEmpty() && now - sent.first().first > 10 * 60_000L) sent.removeFirst(); while (sent.size > 5000) sent.removeFirst() }
    }
    /** requests sent in the last [ms]: (total, by name, most first) */
    fun sentIn(ms: Long): Pair<Int, List<Pair<String, Int>>> {
        val now = System.currentTimeMillis()
        val l = synchronized(sent) { sent.filter { now - it.first <= ms } }
        return l.size to l.groupingBy { it.second }.eachCount().toList().sortedByDescending { it.second }
    }

    /** the server said this account is blocked (403 "banned") or the app is in maintenance (503): the status screens show it */
    private fun signal(code: Int, json: JSONObject) {
        val e = json.optString("error")
        if (code == 403 && e == "banned") AppStatusHooks.server("banned")
        else if (code == 503 && e == "maintenance") AppStatusHooks.server("maintenance")
    }

    /** Runs [work] off the main thread and hands its result back on the main thread. */
    fun <T> async(work: () -> T, done: (T) -> Unit) {
        pool.execute { val r = work(); deliver { done(r) } }
    }

    /** entities.X.filter(query, sort, limit) — the records as a list. */
    fun filter(entity: String, query: JSONObject, sort: String? = null, limit: Int = 0, done: (Result) -> Unit) {
        SdDemoChat.filter(entity, query)?.let { r -> deliver { done(r) }; return }
        if (Demo.on) { deliver { done(Demo.filter(entity, query)) }; return }
        val q = StringBuilder("?q=").append(java.net.URLEncoder.encode(query.toString(), "UTF-8"))
        if (sort != null) q.append("&sort=").append(java.net.URLEncoder.encode(sort, "UTF-8"))
        if (limit > 0) q.append("&limit=").append(limit)
        readWithRetry({ request("GET", "/entities/$entity$q", null, null) }, { r -> Perf.timed("answer of $entity (list) put on the page") { done(r) } }, label = entity)
    }

    /** entities.X.get(id) */
    fun get(entity: String, id: String, done: (Result) -> Unit) {
        SdDemoChat.filter(entity, JSONObject().put("id", id))?.let { r -> deliver { done(Result(r.status, r.data.optJSONArray("items")?.optJSONObject(0) ?: JSONObject(), r.error)) }; return }
        if (Demo.on) { deliver { done(Demo.filter(entity, JSONObject().put("id", id)).let { r -> Result(r.status, r.data.optJSONArray("items")?.optJSONObject(0) ?: JSONObject(), r.error) }) }; return }
        readWithRetry({ request("GET", "/entities/$entity/${java.net.URLEncoder.encode(id, "UTF-8")}", null, null) }, { r -> Perf.timed("answer of $entity put on the page") { done(r) } }, label = entity)
    }

    /** entities.X.delete(id) */
    fun delete(entity: String, id: String, done: (Result) -> Unit) {
        if (Demo.on) { main.post { done(Result(200, JSONObject(), null)) }; return }
        act({ request("DELETE", "/entities/$entity/${java.net.URLEncoder.encode(id, "UTF-8")}", null, null) }, done)
    }

    /** entities.X.create(data) — a row of the member's own (the Typing table, 24 Nov) */
    fun create(entity: String, data: JSONObject, done: (Result) -> Unit = {}) {
        if (Demo.on) { main.post { done(Result(200, JSONObject(data.toString()).put("id", "demo-row"), null)) }; return }
        act({ requestOk("POST", "/entities/$entity", data) }, done)
    }

    /** entities.X.update(id, data) — a row of the member's own */
    fun update(entity: String, id: String, data: JSONObject, done: (Result) -> Unit = {}) {
        if (Demo.on) { main.post { done(Result(200, JSONObject(data.toString()).put("id", id), null)) }; return }
        act({ requestOk("PUT", "/entities/$entity/${java.net.URLEncoder.encode(id, "UTF-8")}", data) }, done)
    }

    /** entities.X.updateMany(query, data) — PATCH …/update-many (HttpURLConnection can't send PATCH: OkHttp does) */
    fun updateMany(entity: String, query: JSONObject, data: JSONObject, done: (Result) -> Unit = {}) {
        if (Demo.on || SdDemoChat.ownsQuery(query)) { main.post { done(Result(200, JSONObject(), null)) }; return }
        act({ requestOk("PATCH", "/entities/$entity/update-many", JSONObject().put("query", query).put("data", data)) }, done)
    }

    val http: okhttp3.OkHttpClient by lazy {
        okhttp3.OkHttpClient.Builder().connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS).readTimeout(30, java.util.concurrent.TimeUnit.SECONDS).build()
    }

    private fun requestOk(method: String, path: String, body: JSONObject?): Result {
        if (!ready) return Result(0, JSONObject(), "Not signed in yet")
        val first = requestOkOnce(method, path, body)
        if (expired(first) && Auth.renew(true)) return requestOkOnce(method, path, body)
        return first
    }

    private fun requestOkOnce(method: String, path: String, body: JSONObject?): Result {
        count(method, path)
        return try {
            val rb = body?.toString()?.toRequestBody("application/json".toMediaType())
            val req = okhttp3.Request.Builder().url("$base$path").method(method, rb)
                .header("Accept", "application/json").header("X-App-Id", appId).header("Authorization", "Bearer ${Auth.fresh()}")
                .header("X-TF-Gzip", "1").build()
            http.newCall(req).execute().use { res ->
                val text = textOf(res.body?.bytes())
                res.header("X-TF-Pace")?.toDoubleOrNull()?.let { takePace(it) }
                val json = markBusy(res.code, try { val t = text.trim(); if (t.startsWith("[")) JSONObject().put("items", org.json.JSONArray(t)) else JSONObject(t) } catch (e: Exception) { JSONObject() }, text)
                val err = if (res.isSuccessful) null else (json.optString("error").ifBlank { json.optString("message") }.ifBlank { "Something went wrong. Please try again." + tag(res.code, path) })
                if (!res.isSuccessful) { note(method, res.code); signal(res.code, json) }
                Result(res.code, json, err)
            }
        } catch (e: Exception) { Result(0, JSONObject(), "Please check your internet and try again.") }
    }

    /** auth.me() — the signed-in user. */
    fun me(done: (Result) -> Unit) {
        if (Demo.on) { deliver { done(Demo.me()) }; return }
        async({ request("GET", "/entities/User/me", null, null) }, { r: Result -> Perf.timed("answer of me put on the page") { done(r) } })
    }

    /** integrations.Core.X(json) */
    fun core(endpoint: String, payload: JSONObject, done: (Result) -> Unit) {
        if (Demo.on) { main.post { done(Demo.core(endpoint, payload)) }; return }
        act({ request("POST", "/integration-endpoints/Core/$endpoint", payload.toString().toByteArray(Charsets.UTF_8), "application/json") }, done)
    }

    /** integrations.Core.UploadPrivateFile({ file }) — a photo from the phone. */
    fun uploadPrivate(bytes: ByteArray, fileName: String, mime: String, done: (Result) -> Unit) {
        if (Demo.on) { main.post { done(Result(200, JSONObject().put("file_uri", "demo://story"), null)) }; return }
        val boundary = "----TrueFind" + System.currentTimeMillis()
        val out = java.io.ByteArrayOutputStream()
        out.write("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$fileName\"\r\nContent-Type: $mime\r\n\r\n".toByteArray())
        out.write(bytes)
        out.write("\r\n--$boundary--\r\n".toByteArray())
        act({ request("POST", "/integration-endpoints/Core/UploadPrivateFile", out.toByteArray(), "multipart/form-data; boundary=$boundary", 60000) }, done)
    }
}
