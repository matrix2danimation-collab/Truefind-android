package app.truefind.android

import androidx.core.view.isGone
import androidx.core.view.isVisible

import android.animation.ValueAnimator
import android.app.Activity
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.FrameMetrics
import android.view.View
import android.view.Window
import android.view.animation.LinearInterpolator
import android.widget.Toast

/**
 * Speed check — test builds (owner, 10 Dec 2026: Home still stutters while scrolling on his phone, and the test emulator
 * cannot show a real phone's graphics). Settings → Speed check: Home scrolls down and up by itself a few times — first
 * as it is, then with everything still, then with ONE part hidden at a time (each hidden part keeps its room, so the
 * scroll is the same) — and the real frame times of this phone are written down for each: the app's part, painting and
 * the graphics chip. The result goes to Control Center → Errors ("Speed check …") and shows on the screen. ~45 s.
 */
object SpeedCheck {
    /** while true, the self-moving decorations hold still (the check's "everything still" round) */
    @Volatile var still = false

    private class Acc { var n = 0; var late = 0; var app = 0.0; var sync = 0.0; var issue = 0.0; var swap = 0.0; var chip = 0.0; var total = 0.0
        val totals = ArrayList<Double>(); var dl = 0.0; var t0 = 0L; var t1 = 0L }

    /** the screen's pages and how many views each holds (do the hidden pages kept ready cost each frame?) */
    private fun pagesNote(home: View): String {
        var p: View? = home
        while (p != null && p !is PageHost) p = p.parent as? View
        val host = p as? PageHost ?: return "pages: (not found)"
        fun count(v: View): Int = if (v is android.view.ViewGroup) 1 + (0 until v.childCount).sumOf { count(v.getChildAt(it)) } else 1
        val sb = StringBuilder("pages on the screen (views in each): ")
        for (i in 0 until host.childCount) {
            val c = host.getChildAt(i)
            val state = when {
                c.isGone -> "off"
                c is KeepPage && c.asleep -> "asleep"
                c is KeepPage && c.parked -> "kept"
                c.isVisible -> "shown"
                else -> "hidden"
            }
            if (state == "off") continue
            val name = ((c as? android.view.ViewGroup)?.getChildAt(0)?.javaClass?.simpleName ?: c.javaClass.simpleName).ifBlank { "page" }
            sb.append("$name $state ${count(c)} · ")
        }
        return sb.toString().trimEnd(' ', '·')
    }
    private fun hostOf(home: View): PageHost? { var p: View? = home; while (p != null && p !is PageHost) p = p.parent as? View; return p as? PageHost }

    fun run(act: Activity, home: HomeScreen, done: () -> Unit) {
        if (Build.VERSION.SDK_INT < 26) { Toast.makeText(act, "Needs Android 8", Toast.LENGTH_SHORT).show(); done(); return }
        val h = Handler(Looper.getMainLooper())
        val parts = home.checkParts().filter { it.second.height > 0 }
        val host = hostOf(home)
        val pagesLine = try { pagesNote(home) } catch (e: Throwable) { "pages: ?" }
        fun keep(on: Boolean) { if (PageHost.skipKept != !on) { PageHost.skipKept = !on; host?.invalidate() } }
        val rounds = ArrayList<Pair<String, () -> Unit>>()
        val restore = { still = false; keep(true); parts.forEach { it.second.visibility = View.VISIBLE } }
        val allHidden = { still = true; parts.forEach { it.second.visibility = View.INVISIBLE } }
        // (11 Dec order: the rounds to be compared run one after the other — the phone warms up as the check goes on;
        // "as it is" runs again at the end to show how much the warming alone changed)
        rounds.add("as it is" to { restore() })
        rounds.add("only the page (all hidden)" to { restore(); allHidden() })
        rounds.add("only the page, other pages not kept" to { restore(); allHidden(); keep(false) })
        rounds.add("as it is, other pages not kept" to { restore(); keep(false) })
        rounds.add("everything still" to { restore(); still = true })
        for ((name, v) in parts) rounds.add("without $name" to { restore(); v.visibility = View.INVISIBLE })
        rounds.add("as it is (again, at the end)" to { restore() })
        val results = ArrayList<String>()
        var acc: Acc? = null
        @Suppress("DEPRECATION") val refresh = try { act.windowManager.defaultDisplay.refreshRate } catch (e: Throwable) { 60f }
        val tickMs = 1000.0 / refresh
        val listener = Window.OnFrameMetricsAvailableListener { _, fm, _ ->
            val a = acc ?: return@OnFrameMetricsAvailableListener
            fun ms(k: Int) = try { fm.getMetric(k) / 1e6 } catch (e: Throwable) { 0.0 }
            val tot = ms(FrameMetrics.TOTAL_DURATION)
            a.n++; a.total += tot; a.totals.add(tot)
            val now = android.os.SystemClock.uptimeMillis(); if (a.t0 == 0L) a.t0 = now; a.t1 = now
            a.app += ms(FrameMetrics.INPUT_HANDLING_DURATION) + ms(FrameMetrics.ANIMATION_DURATION) + ms(FrameMetrics.LAYOUT_MEASURE_DURATION) + ms(FrameMetrics.DRAW_DURATION)
            a.sync += ms(FrameMetrics.SYNC_DURATION)
            a.issue += ms(FrameMetrics.COMMAND_ISSUE_DURATION)
            a.swap += ms(FrameMetrics.SWAP_BUFFERS_DURATION)
            if (Build.VERSION.SDK_INT >= 31) a.chip += ms(FrameMetrics.GPU_DURATION)
            val dl = if (Build.VERSION.SDK_INT >= 31) ms(FrameMetrics.DEADLINE).takeIf { it > 0.0 } ?: tickMs else tickMs
            a.dl += dl
            if (tot > dl * 1.5) a.late++
        }
        act.window.addOnFrameMetricsAvailableListener(listener, h)
        val sv = home.checkScroll
        val maxY = (sv.getChildAt(0)?.height ?: 0) - sv.height
        Toast.makeText(act, "Speed check: please don't touch the screen (~${rounds.size * 5} s)", Toast.LENGTH_LONG).show()
        var i = 0
        fun next() {
            if (i >= rounds.size) {
                act.window.removeOnFrameMetricsAvailableListener(listener)
                restore(); sv.scrollTo(0, 0)
                val text = "True Find · speed check · build ${BuildConfig.VERSION_NAME}\n" +
                    "Phone: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} · ${"%.0f".format(refresh)} pictures a second\n" +
                    "Home scrolling down and up — round: pictures a second · late · typical frame (app · sync · painting · swap · chip) · slowest 10%\n" +
                    results.joinToString("\n") + "\n" + pagesLine
                android.util.Log.i("TFDBG", text)
                try {
                    var t = System.currentTimeMillis() / 1000L; val sb = StringBuilder(); repeat(7) { sb.append('a' + (t % 26).toInt()); t /= 26 }
                    // (in parts of up to 1990 letters: the server keeps no more in one note)
                    val chunks = text.chunked(1980)
                    chunks.forEachIndexed { k, part ->
                        val tag = if (chunks.size > 1) " part ${k + 1}/${chunks.size}" else ""
                        if (Api.ready) Api.invoke("logClientError", org.json.JSONObject().put("message", "Speed check ${BuildConfig.VERSION_NAME} $sb$tag")
                            .put("stack", part).put("source", "manual").put("page", "speed").put("version", "android-${BuildConfig.VERSION_NAME}")) { }
                    }
                } catch (e: Throwable) { }
                android.app.AlertDialog.Builder(act).setTitle("Speed check — done").setMessage(text).setPositiveButton("OK", null).show()
                done(); return
            }
            val (name, set) = rounds[i++]
            set()
            sv.scrollTo(0, 0)
            h.postDelayed({
                val a = Acc(); acc = a
                // down and up twice, like a hand scrolling steadily
                val anim = ValueAnimator.ofFloat(0f, 1f, 0f, 1f, 0f).apply {
                    duration = 4000L; interpolator = LinearInterpolator()
                    addUpdateListener { sv.scrollTo(0, ((it.animatedValue as Float) * maxY.coerceAtLeast(0)).toInt()) }
                }
                anim.start()
                h.postDelayed({
                    acc = null
                    val avg = { x: Double -> if (a.n > 0) x / a.n else 0.0 }
                    val p90 = a.totals.sorted().let { if (it.isEmpty()) 0.0 else it[(it.size * 9 / 10).coerceAtMost(it.size - 1)] }
                    val fps = if (a.t1 > a.t0 && a.n > 1) (a.n - 1) * 1000.0 / (a.t1 - a.t0) else 0.0
                    val f1 = { x: Double -> "%.1f".format(avg(x)) }
                    results.add("  $name: ${"%.0f".format(fps)}/s · ${a.late} late · ${f1(a.total)} ms (${f1(a.app)} · ${f1(a.sync)} · ${f1(a.issue)} · ${f1(a.swap)} · ${f1(a.chip)}) · ${"%.0f".format(p90)} ms · screen ${"%.0f".format(if (a.n > 0) 1000.0 / avg(a.dl) else 0.0)}")
                    next()
                }, 4150L)
            }, 700L)
        }
        next()
    }
}
