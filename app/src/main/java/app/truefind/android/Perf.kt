package app.truefind.android

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.PowerManager
import android.provider.Settings
import android.view.FrameMetrics
import android.view.Window
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/**
 * How smoothly the app really draws on this phone — test builds only (Settings → Page speed report).
 *
 * A screen recording cannot show this: it keeps 24 pictures a second while the screen shows 60 or more, so a
 * picture the app delivered late is simply not in it. Android itself can tell: for every frame the app draws
 * it reports how long the frame took from the screen's tick it was meant for until the picture was handed
 * over (the window's frame metrics, Android 7+). A frame that came after its tick was late: the screen
 * showed the old picture once more, which is the small stutter the eye feels.
 *
 * Two kinds of late (19 Nov, after the first report from the owner's phone showed "0 late · worst 143 ms"):
 *  - the frame itself took too long (Android 12+ says how long it was allowed: the "deadline"), or
 *  - the app was busy with other work and started the frame late. Android then plans that frame anew with a
 *    later deadline, so by Android's own rule it is "on time" — but the old picture stayed on the screen all
 *    that while. Both count here now, by the ticks the old picture stayed ("ticks lost"); a wait of 50 ms or
 *    more is listed on its own with what took the time (waiting to start / layout / drawing / painting).
 *
 * Each frame is counted under what was happening when it was drawn:
 *  - a page move (TAB / OPEN / BACK, from → to), or
 *  - the page that was on screen (its own animations: floating bubbles, a loader, a blinking badge).
 * Nothing is sent anywhere and nothing is kept after the app closes; the report is text to copy.
 */
object Perf {
    private class Bucket {
        var frames = 0; var late = 0; var lost = 0; var sumMs = 0.0; var worstMs = 0.0
        val bins = IntArray(51)   // frames by how long they took: 0–2, 2–4 … 98–100, 100+ ms
        val appBins = IntArray(51)   // the same for the app's own part of each frame (main thread)
        val paintBins = IntArray(51)   // … for the painting (sync + painting + swap: the drawing thread and the graphics chip)
        val gpuBins = IntArray(51)   // … for the graphics chip's own work (Android 12+)
        var gpuFrames = 0
        fun typical(): Double = median(bins)
        fun typicalApp(): Double = median(appBins)
        fun typicalPaint(): Double = median(paintBins)
        fun typicalGpu(): Double = median(gpuBins, gpuFrames)
        private fun median(h: IntArray, of: Int = frames): Double { var n = 0; for (i in h.indices) { n += h[i]; if (n * 2 >= of) return i * 2 + 1.0 }; return 0.0 }
    }
    private class Move(val label: String, val planMs: Int, val startNs: Long, val wallMs: Long, val tapMs: Int) {
        var endNs = 0L; var frames = 0; var late = 0; var lost = 0; var worstMs = 0.0
        /** the first frame of the move (the frame of the tap: both pages made ready), ms; -1 until it came */
        var firstMs = -1.0
        /** the app's own part (waiting to start + touch + animation + layout + drawing) of its busiest frame, ms */
        var appWorstMs = 0.0
    }
    /** a wait of 50 ms or more: the old picture stayed that long */
    private class Wait(val wallMs: Long, val where: String, val ms: Double, val parts: String)

    private val lock = Any()
    private val moveStats = LinkedHashMap<String, Bucket>()
    private val moveCount = HashMap<String, Int>()
    private val pageStats = LinkedHashMap<String, Bucket>()
    private val moves = ArrayDeque<Move>()               // the last 40 moves
    private val timeline = ArrayDeque<Pair<Long, String>>()   // (when, page) — the last 40 page changes
    private val waits = ArrayDeque<Wait>()                // the last 40 waits of 50 ms or more
    private val worstWaits = ArrayList<Wait>()            // the 8 longest waits since counting started (never pushed out)
    private var allowSumNs = 0L; private var allowN = 0    // what Android allowed an ordinary frame (Android 12+)
    private var screen: android.view.Display? = null
    private var running: Move? = null
    private var since = System.currentTimeMillis()
    private var started = false
    private var periodNs = 16_666_667L
    private var thread: HandlerThread? = null

    val on: Boolean get() = started

    // ── the app's own work on its main thread (owner, 3 Dec 2026: "never a hang") ──
    // Every piece of work the app's main thread does (a server answer put on a page, a page made ready, a frame) is
    // timed; each one of [SLOW_TASK_MS] or more is kept with its name, so a report says exactly what held the screen up.
    private class Task(val wallMs: Long, val ms: Long, val what: String)
    private val tasks = ArrayDeque<Task>()   // the last 80
    private val worstTasks = ArrayList<Task>()   // the 8 slowest since counting started (never pushed out)
    private const val SLOW_TASK_MS = 40L
    private var taskStartNs = 0L
    private var taskLine = ""
    /** named work timed inside the message running now (its own line says it; the message's plain line is then left out) */
    private var namedInMsgMs = 0L
    private fun noteTask(ms: Long, what: String) {
        synchronized(lock) {
            val t = Task(System.currentTimeMillis(), ms, what)
            tasks.addLast(t); while (tasks.size > 80) tasks.removeFirst()
            keepWorst(worstTasks, t) { it.ms.toDouble() }
        }
        if (logTasks) android.util.Log.i("TFDBG", "slow task ${ms} ms: $what")
    }
    private fun <T> keepWorst(list: ArrayList<T>, v: T, size: (T) -> Double) {
        list.add(v); list.sortByDescending(size); while (list.size > 8) list.removeAt(list.size - 1)
    }
    /** test runs: each slow piece of work is written to the phone's log as well */
    @Volatile var logTasks = false
    /** a short name for Looper's line ">>>>> Dispatching to Handler (x) {id} callback@hash: what" */
    private fun taskName(line: String): String {
        if (line.contains("Choreographer\$FrameDisplayEventReceiver") || line.contains("Choreographer\$FrameHandler")) return "a frame (layout + drawing)"
        val cb = line.substringAfter("} ", "").substringBeforeLast(": ").substringBefore('@').trim()
        val name = if (cb.isNotEmpty() && cb != "null") cb else line.substringAfter("(", "").substringBefore(")")
        return name.removePrefix("app.truefind.android.").removePrefix("android.")
    }
    /** runs [block] and keeps its time under [name] when it was slow (work that is not a message: an idle moment's work) */
    // (test builds: the parts of one piece of work, each with its time — "lap" lines in the log)
    private var lapAt = 0L
    fun lap(name: String) {
        if (!logTasks) return
        val n = System.nanoTime()
        if (name == "<") { lapAt = n; return }
        val ms = (n - lapAt) / 1e6; lapAt = n
        if (ms >= 1.5) android.util.Log.i("TFDBG", "lap ${"%.1f".format(java.util.Locale.US, ms)} ms: $name")
    }
    inline fun <T> timed(name: String, block: () -> T): T {
        if (!on) return block()
        val t = System.nanoTime()
        try { return block() } finally {
            val ns = System.nanoTime() - t; val ms = ns / 1_000_000L
            if (logAnswers) took(ns, name)
            if (ms >= 40L) timedNote(ms, name)
        }
    }
    /** test set "scale": every timed piece of work is written to the log with its exact time ("took N ms: …") */
    @Volatile var logAnswers = false
    fun took(ns: Long, name: String) { android.util.Log.i("TFDBG", "took ${"%.1f".format(java.util.Locale.US, ns / 1e6)} ms: $name") }
    fun timedNote(ms: Long, name: String) {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) namedInMsgMs += ms
        noteTask(ms, name)
    }

    /** Starts counting the frames of [window] (once; Android 7+). */
    fun start(act: Activity) {
        if (started) return
        val window: Window = act.window ?: return
        started = true
        // every message of the main thread is timed (Android's own Looper log, test builds only)
        try {
            android.os.Looper.getMainLooper().setMessageLogging { line ->
                if (line.startsWith(">")) { taskStartNs = System.nanoTime(); taskLine = line; namedInMsgMs = 0L }
                else if (line.startsWith("<") && taskStartNs != 0L) {
                    val ms = (System.nanoTime() - taskStartNs) / 1_000_000L
                    taskStartNs = 0L
                    // (a message whose time is already told by the named work inside it — "answer of getWallet put on
                    // the page" — is not listed a second time as "Api$$ExternalSyntheticLambda45")
                    if (ms >= SLOW_TASK_MS && ms - namedInMsgMs >= SLOW_TASK_MS) noteTask(ms, taskName(taskLine))
                    namedInMsgMs = 0L
                }
            }
        } catch (e: Throwable) { }
        since = System.currentTimeMillis()
        screen = try { act.windowManager.defaultDisplay } catch (e: Throwable) { null }
        tick()
        val t = HandlerThread("tf-perf").apply { start() }
        thread = t
        try {
            window.addOnFrameMetricsAvailableListener({ _, m, _ -> frame(m) }, Handler(t.looper))
        } catch (e: Throwable) { started = false }
    }

    /** How long one tick of the screen is now (the phone may change between 60 and 90 pictures a second). */
    private fun tick() {
        val hz = try { screen?.refreshRate ?: 60f } catch (e: Throwable) { 60f }
        periodNs = (1e9 / (if (hz in 30f..240f) hz else 60f)).toLong()
    }

    /** The page on screen from now on (its own frames are counted under this name). */
    fun page(path: String, search: String) {
        if (!started) return
        tick()
        val name = pageName(path, search)
        synchronized(lock) {
            if (timeline.peekLast()?.second == name) return
            timeline.addLast(System.nanoTime() to name)
            while (timeline.size > 40) timeline.removeFirst()
        }
    }

    // ── what keeps drawing while nobody touches the screen (3 Dec 2026) ──
    // A page that draws by itself all the time (a looping animation, a loader left running) costs a frame every tick on
    // a hot phone. Frames drawn while no finger touched the screen for a second and no page moved are counted per page,
    // with the views that asked for them (KeepPage tells; [invalidated]).
    private class Still { var frames = 0; val seconds = HashSet<Long>() }
    private val still = LinkedHashMap<String, Still>()
    /** who asked: how many times, and in how many different seconds (a view that keeps animating asks in nearly every second) */
    private class Ask { var n = 0; var lastSec = -1L; var secs = 0 }
    private val askers = HashMap<String, Ask>()
    private fun untouched(nowUptimeMs: Long): Boolean = nowUptimeMs - Quiet.lastTouchAt >= 1000L && !PageFx.running
    /**
     * a view inside [page] asked to be drawn again (test builds): counted under the page on screen, as
     * "the page it is in › the view" — a page hidden off the screen that keeps animating shows up this way too
     */
    fun invalidated(page: android.view.View, target: android.view.View) {
        if (!started || !untouched(android.os.SystemClock.uptimeMillis())) return
        fun nm(v: android.view.View) = v.javaClass.simpleName.ifEmpty { v.javaClass.name.substringAfterLast('.') }
        val sec = android.os.SystemClock.uptimeMillis() / 1000L
        synchronized(lock) {
            val k = (timeline.peekLast()?.second ?: "?") + " · " + nm(page) + " › " + nm(target)
            val a = askers[k] ?: (if (askers.size < 400) Ask().also { askers[k] = it } else return)
            a.n++; if (a.lastSec != sec) { a.lastSec = sec; a.secs++ }
        }
    }

    // ── how long each moving thing takes to draw on the main thread (10 Dec 2026) ──
    private val drawNs = HashMap<String, LongArray>()
    fun drew(what: String, ns: Long) {
        if (!started) return
        synchronized(lock) { val a = drawNs.getOrPut(what) { LongArray(2) }; a[0] += ns; a[1]++ }
    }

    // ── who asks a whole page to lay itself out again (10 Dec 2026: frames of 40–70 ms with "layout" on Home) ──
    private val layoutAskers = HashMap<String, Int>()
    private var layoutLookAt = 0L
    fun layoutAsked(page: android.view.View) {
        if (!started) return
        val now = android.os.SystemClock.uptimeMillis()
        val pg = timeline.peekLast()?.second ?: "?"
        // where it came from: the first True Find line under Android's own (looked at most 5 times a second)
        val who = if (now - layoutLookAt >= 200L) {
            layoutLookAt = now
            val st = Throwable().stackTrace
            val f = st.firstOrNull { it.className.startsWith("app.truefind") && !it.className.contains("KeepPage") && !it.className.contains("Perf") }
            if (f != null) f.className.substringAfterLast('.') + "." + f.methodName + ":" + f.lineNumber else "Android"
        } else return
        synchronized(lock) {
            val k = "$pg · $who"
            if (layoutAskers.size < 300 || layoutAskers.containsKey(k)) layoutAskers[k] = (layoutAskers[k] ?: 0) + 1
        }
    }

    /** What the next move is called (set just before PageFx starts it). */
    @Volatile var nextLabel = ""

    /** [tapMs]: a tap on the bottom bar — how long the app worked between the tap and the move's start (-1: not a bar tap) */
    fun moveStart(kind: String, planMs: Int, tapMs: Int = -1) {
        if (!started) return
        tick()
        val what = when (kind) { "PUSH" -> "OPEN"; "POP" -> "BACK"; else -> kind }
        val m = Move("$what ${nextLabel.ifEmpty { "?" }}", planMs, System.nanoTime(), System.currentTimeMillis(), tapMs)
        nextLabel = ""
        synchronized(lock) {
            running = m
            moves.addLast(m)
            while (moves.size > 40) moves.removeFirst()
            moveCount[m.label] = (moveCount[m.label] ?: 0) + 1
        }
    }

    fun moveEnd() {
        if (!started) return
        synchronized(lock) { running?.let { if (it.endNs == 0L) it.endNs = System.nanoTime() }; running = null }
    }

    private fun frame(m: FrameMetrics) {
        try {
            if (m.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1L) return
            val total = m.getMetric(FrameMetrics.TOTAL_DURATION)
            if (total <= 0L) return
            // when the frame was meant to show (the same clock as System.nanoTime); older phones: about now
            val at = if (Build.VERSION.SDK_INT >= 26) m.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP) else System.nanoTime() - total
            // how long Android allowed for it (Android 12+ says so; before: one tick)
            val limit = if (Build.VERSION.SDK_INT >= 31) m.getMetric(FrameMetrics.DEADLINE).takeIf { it > 0L } ?: periodNs else periodNs
            // a frame that was started late gets a new, later limit from Android: the screen still waited, so never more than two ticks
            val allow = minOf(limit, 2 * periodNs)
            val ms = total / 1e6
            val lost = if (total > allow) ((total - allow + periodNs - 1) / periodNs).toInt() else 0
            val late = lost > 0
            val long = ms >= 50.0
            val parts = if (long) parts(m) else ""
            synchronized(lock) {
                if (limit <= 3 * periodNs) { allowSumNs += limit; allowN++ }
                val mv = moves.newest { at >= it.startNs - periodNs && (it.endNs == 0L || at <= it.endNs) }
                val b: Bucket
                val where: String
                if (mv != null) {
                    if (mv.frames == 0) mv.firstMs = ms
                    val app = appPart(m)
                    if (app > mv.appWorstMs) mv.appWorstMs = app
                    mv.frames++; if (late) mv.late++; mv.lost += lost; if (ms > mv.worstMs) mv.worstMs = ms
                    b = moveStats.getOrPut(mv.label) { Bucket() }
                    where = mv.label
                } else {
                    var name = "?"
                    for (e in timeline) { if (e.first <= at) name = e.second else break }
                    b = pageStats.getOrPut(name) { Bucket() }
                    where = name
                    if (untouched(at / 1_000_000L)) {
                        val st = still.getOrPut(name) { Still() }
                        st.frames++; if (st.seconds.size < 3600) st.seconds.add(at / 1_000_000_000L)
                    }
                }
                b.frames++; b.sumMs += ms
                b.bins[minOf(50, (ms / 2.0).toInt())]++
                b.appBins[minOf(50, (appPart(m) / 2.0).toInt())]++
                b.paintBins[minOf(50, (paintPart(m) / 2.0).toInt())]++
                val gpu = gpuPart(m)
                if (gpu >= 0.0) { b.gpuBins[minOf(50, (gpu / 2.0).toInt())]++; b.gpuFrames++ }
                if (late) b.late++
                b.lost += lost
                if (ms > b.worstMs) b.worstMs = ms
                if (long) {
                    val w = Wait(System.currentTimeMillis(), where, ms, parts)
                    waits.addLast(w); while (waits.size > 40) waits.removeFirst()
                    keepWorst(worstWaits, w) { it.ms }
                }
            }
        } catch (e: Throwable) { }
    }

    /** the app's own work in a frame (main thread), ms: waiting to start + touch + animation + layout + drawing */
    private fun appPart(m: FrameMetrics): Double {
        fun g(id: Int): Long = try { m.getMetric(id) } catch (e: Throwable) { 0L }
        return (g(FrameMetrics.UNKNOWN_DELAY_DURATION) + g(FrameMetrics.INPUT_HANDLING_DURATION) + g(FrameMetrics.ANIMATION_DURATION) +
            g(FrameMetrics.LAYOUT_MEASURE_DURATION) + g(FrameMetrics.DRAW_DURATION)) / 1e6
    }

    /** the drawing thread's and the graphics chip's part (sync + painting + swap), ms */
    private fun paintPart(m: FrameMetrics): Double {
        fun g(id: Int): Long = try { m.getMetric(id) } catch (e: Throwable) { 0L }
        return (g(FrameMetrics.SYNC_DURATION) + g(FrameMetrics.COMMAND_ISSUE_DURATION) + g(FrameMetrics.SWAP_BUFFERS_DURATION)) / 1e6
    }
    /** the graphics chip's own work on the frame, ms (Android 12+; -1 when not told) */
    private fun gpuPart(m: FrameMetrics): Double {
        if (Build.VERSION.SDK_INT < 31) return -1.0
        val v = try { m.getMetric(FrameMetrics.GPU_DURATION) } catch (e: Throwable) { -1L }
        return if (v >= 0L) v / 1e6 else -1.0
    }

    /**
     * What a long frame spent its time on (only the parts of 8 ms or more). "painting" is now told in its own parts
     * (3 Dec 2026): sync (pictures handed to the graphics memory), painting (the drawing thread's work), swap (waiting
     * for the graphics chip to take the frame) and the graphics chip's own time (Android 12+).
     */
    private fun parts(m: FrameMetrics): String {
        fun g(id: Int): Long = try { m.getMetric(id) / 1_000_000L } catch (e: Throwable) { 0L }
        val list = arrayListOf(
            "waiting to start" to g(FrameMetrics.UNKNOWN_DELAY_DURATION),
            "touch" to g(FrameMetrics.INPUT_HANDLING_DURATION),
            "animation" to g(FrameMetrics.ANIMATION_DURATION),
            "layout" to g(FrameMetrics.LAYOUT_MEASURE_DURATION),
            "drawing" to g(FrameMetrics.DRAW_DURATION),
            "sync" to g(FrameMetrics.SYNC_DURATION),
            "painting" to g(FrameMetrics.COMMAND_ISSUE_DURATION),
            "swap" to g(FrameMetrics.SWAP_BUFFERS_DURATION))
        if (Build.VERSION.SDK_INT >= 31) list.add("graphics chip" to g(FrameMetrics.GPU_DURATION))
        return list.filter { it.second >= 8L }.sortedByDescending { it.second }.joinToString(" · ") { "${it.first} ${it.second}" }
    }

    private fun <T> ArrayDeque<T>.newest(test: (T) -> Boolean): T? {
        val it = descendingIterator()
        while (it.hasNext()) { val v = it.next(); if (test(v)) return v }
        return null
    }

    fun reset() {
        synchronized(lock) {
            moveStats.clear(); moveCount.clear(); pageStats.clear(); moves.clear(); waits.clear(); tasks.clear(); worstWaits.clear(); worstTasks.clear()
            still.clear(); askers.clear(); layoutAskers.clear(); drawNs.clear(); allowSumNs = 0L; allowN = 0; since = System.currentTimeMillis()
        }
    }

    /** A short name for the page at this address. */
    fun pageName(path: String, search: String = ""): String {
        val p = path.trimEnd('/').ifEmpty { "/" }
        return when {
            p == "/" || p == "/home" -> "Home"
            p == "/explore" -> "Explore"
            p == "/chats" -> "Reconnect"
            p == "/wallet" -> if (search.contains("app=secret")) "Wallet (Reconnect)" else "Wallet"
            p == "/profile/edit" -> "Edit profile"
            p == "/profile" -> if (search.isEmpty()) "Profile" else "Profile (inside)"
            p == "/secret-app" -> "Reconnect (old address)"
            p == "/reconnect-map" -> "Reconnect (old map address)"
            p.startsWith("/chat/") -> "Chat room"
            p.startsWith("/games") -> "Games"
            p.startsWith("/dance") -> "Live Dance"
            p.startsWith("/live") -> "Live Rooms"
            p == "/expert-talk" -> "Expert Talk"
            p == "/dashboard" || p == "/secret-earnings" -> "Dashboard"
            p == "/admin" -> "Control Center"
            p == "/register/verification" -> "Verification"
            else -> p
        }
    }

    private fun pct(a: Int, b: Int): String = if (b <= 0) "0%" else String.format(Locale.US, "%.1f%%", a * 100.0 / b)
    private fun ms(v: Double): String = String.format(Locale.US, "%.0f ms", v)

    /** The move that ended last, in one line (test runs write it to the phone's log). */
    fun lastMove(): String = synchronized(lock) {
        val m = moves.peekLast() ?: return "no move yet"
        val took = if (m.endNs > 0L) "${(m.endNs - m.startNs) / 1_000_000L} ms" else "running"
        "${m.label}: planned ${m.planMs} ms, took $took, ${m.frames} frames, ${m.late} late (${m.lost} ticks lost), worst ${ms(m.worstMs)}, " +
            "first ${ms(maxOf(0.0, m.firstMs))}, work ${m.tapMs} ms, app worst ${ms(m.appWorstMs)}"
    }

    /** The report as text. */
    fun report(act: Activity): String {
        val sb = StringBuilder()
        val disp = try { act.windowManager.defaultDisplay } catch (e: Throwable) { null }
        val hz = try { disp?.refreshRate ?: 0f } catch (e: Throwable) { 0f }
        val can = try {
            val cur = disp?.mode
            disp?.supportedModes.orEmpty().filter { cur == null || (it.physicalWidth == cur.physicalWidth && it.physicalHeight == cur.physicalHeight) }
                .map { Math.round(it.refreshRate) }.distinct().sorted().joinToString(", ")
        } catch (e: Throwable) { "" }
        val dm = act.resources.displayMetrics
        val pm = act.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val saver = try { pm?.isPowerSaveMode == true } catch (e: Throwable) { false }
        val heat = if (Build.VERSION.SDK_INT >= 29) try {
            when (pm?.currentThermalStatus) { android.os.PowerManager.THERMAL_STATUS_NONE -> "normal"; android.os.PowerManager.THERMAL_STATUS_LIGHT -> "light"; android.os.PowerManager.THERMAL_STATUS_MODERATE -> "moderate"; android.os.PowerManager.THERMAL_STATUS_SEVERE -> "severe"; android.os.PowerManager.THERMAL_STATUS_CRITICAL -> "critical"; android.os.PowerManager.THERMAL_STATUS_EMERGENCY -> "emergency"; android.os.PowerManager.THERMAL_STATUS_SHUTDOWN -> "shutdown"; else -> "?" }
        } catch (e: Throwable) { "?" } else "not told by this Android"
        val anim = try { Settings.Global.getFloat(act.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) } catch (e: Throwable) { 1f }
        val time = SimpleDateFormat("HH:mm:ss", Locale.US)
        sb.append("True Find · page speed · build ${BuildConfig.VERSION_NAME}\n")
        sb.append("Phone: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}\n")
        sb.append("Screen: ${dm.widthPixels}×${dm.heightPixels} · now ${Math.round(hz)} pictures a second" + (if (can.isNotEmpty()) " (can do: $can)" else "") + "\n")
        sb.append("Battery saver: ${if (saver) "ON" else "off"} · animation speed setting: ${anim}× · heat: $heat\n")
        sb.append("Page move speed (the app's test setting): " + (if (PageFx.slow <= 1.01f) "as measured (1×)" else "${PageFx.slow}× as long") + "\n")
        if (!started) { sb.append("\nThis Android cannot measure frames (needs Android 7 or newer).\n"); return sb.toString() }
        synchronized(lock) {
            sb.append("Counted since ${time.format(Date(since))} (now ${time.format(Date())})\n")
            if (allowN > 0) sb.append("Android allows an ordinary frame about ${String.format(Locale.US, "%.0f", allowSumNs / 1e6 / allowN)} ms here (one tick is ${String.format(Locale.US, "%.1f", periodNs / 1e6)} ms)\n")
            sb.append("\"late\" = the picture came after the tick it was meant for · \"ticks lost\" = how many ticks the old picture stayed on in all\n")
            sb.append("\nPAGE MOVES — times · frames · late · ticks lost · typical frame · longest wait\n")
            if (moveStats.isEmpty()) sb.append("  (none yet: change pages a few times, then open this again)\n")
            for ((k, b) in moveStats.entries.sortedByDescending { it.value.lost * 1000 / maxOf(1, it.value.frames) }) {
                sb.append("  $k  ×${moveCount[k] ?: 0} · ${b.frames} frames · ${b.late} late (${pct(b.late, b.frames)}) · ${b.lost} ticks lost · typical ${String.format(Locale.US, "%.0f", b.typical())} ms · longest ${ms(b.worstMs)}\n")
            }
            val all = Bucket()
            for (b in moveStats.values) { all.frames += b.frames; all.late += b.late; all.lost += b.lost; if (b.worstMs > all.worstMs) all.worstMs = b.worstMs }
            if (moveStats.isNotEmpty()) sb.append("  ALL MOVES: ${all.frames} frames · ${all.late} late (${pct(all.late, all.frames)}) · ${all.lost} ticks lost · longest ${ms(all.worstMs)}\n")
            sb.append("\nPAGES WHILE OPEN (their own animations) — frames · late · ticks lost · typical frame (of it: the app's own part · painting · graphics chip) · longest wait\n")
            if (pageStats.isEmpty()) sb.append("  (none yet)\n")
            fun f0(v: Double) = String.format(Locale.US, "%.0f", v)
            for ((k, b) in pageStats.entries.sortedByDescending { it.value.frames }) {
                val gpu = if (b.gpuFrames > 0) " · chip ${f0(b.typicalGpu())}" else ""
                sb.append("  $k: ${b.frames} frames · ${b.late} late (${pct(b.late, b.frames)}) · ${b.lost} ticks lost · typical ${f0(b.typical())} ms (app ${f0(b.typicalApp())} · painting ${f0(b.typicalPaint())}$gpu) · longest ${ms(b.worstMs)}\n")
            }
            sb.append("\nDRAWING WHILE NOBODY TOUCHES (no finger for 1 s, no page moving) — page on screen: frames · in how many seconds\n")
            if (still.isEmpty()) sb.append("  (none)\n")
            for ((k, st) in still.entries.sortedByDescending { it.value.frames }.take(8)) sb.append("  $k: ${st.frames} frames in ${st.seconds.size} s\n")
            sb.append("  who asked to be drawn meanwhile (page on screen · page it is in › view × times, in how many different seconds):\n")
            if (askers.isEmpty()) sb.append("    (nobody)\n")
            for ((k, a) in askers.entries.sortedByDescending { it.value.secs * 1000 + minOf(999, it.value.n) }.take(12)) sb.append("    $k ×${a.n} in ${a.secs} s\n")
            val secs = ((System.currentTimeMillis() - since) / 1000.0).coerceAtLeast(1.0)
            sb.append("\nDRAWING THE MOVING THINGS (main thread) — what · ms a second · draws · ms each\n")
            if (drawNs.isEmpty()) sb.append("  (nothing)\n")
            for ((k, a) in drawNs.entries.sortedByDescending { it.value[0] }.take(10))
                sb.append("  $k ${"%.1f".format(a[0] / 1e6 / secs)} ms/s · ${a[1]} · ${"%.2f".format(if (a[1] > 0) a[0] / 1e6 / a[1] else 0.0)} ms\n")
            sb.append("\nWHO ASKED FOR A NEW LAYOUT OF THE PAGE (looked at most 5 times a second) — page · where · times\n")
            if (layoutAskers.isEmpty()) sb.append("  (nobody)\n")
            for ((k, n) in layoutAskers.entries.sortedByDescending { it.value }.take(10)) sb.append("  $k ×$n\n")
            sb.append("\nLONGEST WAITS SINCE COUNTING STARTED — when · where · how long · what took the time\n")
            if (worstWaits.isEmpty()) sb.append("  (none)\n")
            for (w in worstWaits) sb.append("  ${time.format(Date(w.wallMs))} ${w.where}: ${ms(w.ms)}" + (if (w.parts.isNotEmpty()) " · ${w.parts}" else "") + "\n")
            sb.append("\nSLOWEST WORK SINCE COUNTING STARTED — when · how long · what\n")
            if (worstTasks.isEmpty()) sb.append("  (none)\n")
            for (t in worstTasks) sb.append("  ${time.format(Date(t.wallMs))} ${t.ms} ms · ${t.what}\n")
            sb.append("\nLONG WAITS (50 ms or more, the newest last) — when · where · how long · what took the time\n")
            if (waits.isEmpty()) sb.append("  (none)\n")
            for (w in waits) sb.append("  ${time.format(Date(w.wallMs))} ${w.where}: ${ms(w.ms)}" + (if (w.parts.isNotEmpty()) " · ${w.parts}" else "") + "\n")
            sb.append("\nSLOW WORK ON THE APP'S MAIN THREAD (40 ms or more, the newest last) — when · how long · what\n")
            if (tasks.isEmpty()) sb.append("  (none)\n")
            for (t in tasks) sb.append("  ${time.format(Date(t.wallMs))} ${t.ms} ms · ${t.what}\n")
            sb.append("\nLAST MOVES — planned · really took · frames · late · longest wait · first frame (getting ready) · app's work before it (bar taps) · app's part of its busiest frame\n")
            val last = ArrayList(moves).takeLast(15)
            if (last.isEmpty()) sb.append("  (none yet)\n")
            for (m in last) {
                val took = if (m.endNs > 0L) "${(m.endNs - m.startNs) / 1_000_000L} ms" else "running"
                sb.append("  ${time.format(Date(m.wallMs))} ${m.label}: ${m.planMs} ms · $took · ${m.frames} frames · ${m.late} late (${m.lost} ticks) · longest ${ms(m.worstMs)}" +
                    (if (m.firstMs >= 0) " · first ${ms(m.firstMs)}" else "") + (if (m.tapMs >= 0) " · work ${m.tapMs} ms" else "") +
                    (if (m.frames > 0) " · app ${ms(m.appWorstMs)}" else "") + "\n")
            }
        }
        // the server answers that failed lately (20 Nov): with these, an error on a photo can be traced to its real
        // reason — 429 = the server was busy (too many requests), 5xx = a server failure, 401 = sign-in not accepted
        val bad = Api.failures
        sb.append("\nSERVER ANSWERS THAT FAILED (the newest last, kept when the app closes) — when · call · code: start of the answer\n")
        if (bad.isEmpty()) sb.append("  (none)\n") else bad.takeLast(25).forEach { sb.append("  $it\n") }
        // how many requests this phone sent (each one counts against the member's own allowance on the server)
        val (n1, _) = Api.sentIn(60_000L)
        val (n5, by5) = Api.sentIn(5 * 60_000L)
        sb.append("\nREQUESTS THIS PHONE SENT — last minute: $n1 · last 5 minutes: $n5\n")
        by5.take(12).forEach { (name, n) -> sb.append("  $name ×$n\n") }
        if (KeepPage.healedAll > 0) sb.append("\nPages laid out again by the safety net: ${KeepPage.healedAll}\n")
        return sb.toString()
    }

    // ── the speed numbers from the owner's own phone (10 Dec 2026) ──
    // Home still dropped frames on his phone, and the test emulator cannot show a real phone's speed. A test build now
    // sends the short form of this report by itself when the app is put away (at most every 10 minutes, and only after
    // enough new frames): Control Center → Errors, "Speed report …". It tells which part of a frame takes the time —
    // the app's own work, painting, or the graphics chip — page by page, and the slowest work.
    private var sentFrames = 0
    private var sentAt = 0L
    fun sendIfWorth(act: Activity) {
        if (!started || Demo.on || !Api.ready) return
        val frames = synchronized(lock) { pageStats.values.sumOf { it.frames } }
        val now = System.currentTimeMillis()
        if (frames - sentFrames < 400 || now - sentAt < 10 * 60_000L) return
        sentFrames = frames; sentAt = now
        val text = try { short(report(act)) } catch (e: Throwable) { return }
        // a word made of letters from the time, so each report is a row of its own (numbers count as the same error)
        var t = now / 1000L; val sb = StringBuilder()
        repeat(7) { sb.append('a' + (t % 26).toInt()); t /= 26 }
        Api.invoke("logClientError", org.json.JSONObject().put("message", "Speed report ${BuildConfig.VERSION_NAME} $sb")
            .put("stack", text).put("source", "manual").put("page", "speed").put("version", "android-${BuildConfig.VERSION_NAME}")) { }
    }
    /** the report's most telling lines, under 2,000 letters: the phone, the pages' frames, the slowest work and waits */
    private fun short(full: String): String {
        val lines = full.lines()
        val out = StringBuilder()
        fun add(l: String) { if (out.length + l.length + 1 <= 1990) out.append(l).append('\n') }
        lines.take(4).forEach(::add)
        fun section(head: String, n: Int) {
            val i = lines.indexOfFirst { it.startsWith(head) }
            if (i < 0) return
            add(head.take(30))
            lines.drop(i + 1).takeWhile { it.isNotBlank() }.take(n).forEach { add(it.trim().take(170)) }
        }
        section("PAGES WHILE OPEN", 5)
        section("SLOWEST WORK SINCE", 4)
        section("LONGEST WAITS SINCE", 3)
        section("DRAWING WHILE NOBODY", 7)
        section("DRAWING THE MOVING THINGS", 8)
        section("WHO ASKED FOR A NEW LAYOUT", 4)
        return out.toString()
    }

    /** Settings → Page speed report: the numbers, with Copy. */
    fun show(act: Activity) {
        val text = report(act)
        val tv = TextView(act).apply {
            this.text = text
            typeface = Typeface.MONOSPACE
            textSize = 11f
            setTextIsSelectable(true)
            val p = Ui.dpi(16f)
            setPadding(p, p, p, p)
        }
        AlertDialog.Builder(act)
            .setTitle("Page speed report")
            .setView(ScrollView(act).apply { addView(tv) })
            .setPositiveButton("Copy") { _, _ ->
                try {
                    (act.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("True Find page speed", text))
                    Toast.makeText(act, "Copied. Paste it in the chat.", Toast.LENGTH_SHORT).show()
                } catch (e: Throwable) { }
            }
            .setNeutralButton("Start again") { _, _ -> reset(); Toast.makeText(act, "Counting from now.", Toast.LENGTH_SHORT).show() }
            .setNegativeButton("Close", null)
            .show()
    }
}
