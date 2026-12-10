package app.truefind.android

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

    private class Acc { var n = 0; var late = 0; var app = 0.0; var paint = 0.0; var chip = 0.0; var total = 0.0; val totals = ArrayList<Double>() }

    fun run(act: Activity, home: HomeScreen, done: () -> Unit) {
        if (Build.VERSION.SDK_INT < 26) { Toast.makeText(act, "Needs Android 8", Toast.LENGTH_SHORT).show(); done(); return }
        val h = Handler(Looper.getMainLooper())
        val parts = home.checkParts().filter { it.second.height > 0 }
        val rounds = ArrayList<Pair<String, () -> Unit>>()
        val restore = { still = false; PageHost.skipKept = false; parts.forEach { it.second.visibility = View.VISIBLE } }
        rounds.add("as it is" to { restore() })
        rounds.add("everything still" to { restore(); still = true })
        for ((name, v) in parts) rounds.add("without $name" to { restore(); v.visibility = View.INVISIBLE })
        rounds.add("only the page (all hidden)" to { restore(); still = true; parts.forEach { it.second.visibility = View.INVISIBLE } })
        // (the other pages kept ready behind Home — do they cost each frame?)
        rounds.add("as it is, other pages not kept" to { restore(); PageHost.skipKept = true })
        rounds.add("all hidden, other pages not kept" to { restore(); still = true; PageHost.skipKept = true; parts.forEach { it.second.visibility = View.INVISIBLE } })
        val results = ArrayList<String>()
        var acc: Acc? = null
        @Suppress("DEPRECATION") val refresh = try { act.windowManager.defaultDisplay.refreshRate } catch (e: Throwable) { 60f }
        val tickMs = 1000.0 / refresh
        val listener = Window.OnFrameMetricsAvailableListener { _, fm, _ ->
            val a = acc ?: return@OnFrameMetricsAvailableListener
            fun ms(k: Int) = try { fm.getMetric(k) / 1e6 } catch (e: Throwable) { 0.0 }
            val tot = ms(FrameMetrics.TOTAL_DURATION)
            a.n++; a.total += tot; a.totals.add(tot)
            a.app += ms(FrameMetrics.INPUT_HANDLING_DURATION) + ms(FrameMetrics.ANIMATION_DURATION) + ms(FrameMetrics.LAYOUT_MEASURE_DURATION) + ms(FrameMetrics.DRAW_DURATION)
            a.paint += ms(FrameMetrics.SYNC_DURATION) + ms(FrameMetrics.COMMAND_ISSUE_DURATION)
            a.chip += if (Build.VERSION.SDK_INT >= 31) ms(FrameMetrics.GPU_DURATION) else ms(FrameMetrics.SWAP_BUFFERS_DURATION)
            if (tot > tickMs * 1.5) a.late++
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
                    "Home scrolling down and up — round: frames · late · typical frame (app · painting · chip) · slowest 10%\n" +
                    results.joinToString("\n")
                android.util.Log.i("TFDBG", text)
                try {
                    var t = System.currentTimeMillis() / 1000L; val sb = StringBuilder(); repeat(7) { sb.append('a' + (t % 26).toInt()); t /= 26 }
                    if (Api.ready) Api.invoke("logClientError", org.json.JSONObject().put("message", "Speed check ${BuildConfig.VERSION_NAME} $sb")
                        .put("stack", text.take(1990)).put("source", "manual").put("page", "speed").put("version", "android-${BuildConfig.VERSION_NAME}")) { }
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
                    results.add("  $name: ${a.n} frames · ${a.late} late · ${"%.1f".format(avg(a.total))} ms (${"%.1f".format(avg(a.app))} · ${"%.1f".format(avg(a.paint))} · ${"%.1f".format(avg(a.chip))}) · ${"%.0f".format(p90)} ms")
                    next()
                }, 4150L)
            }, 700L)
        }
        next()
    }
}
