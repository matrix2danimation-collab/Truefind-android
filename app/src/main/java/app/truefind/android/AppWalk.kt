package app.truefind.android

import android.animation.ValueAnimator
import android.app.Activity
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.FrameMetrics
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.animation.LinearInterpolator
import android.widget.AbsListView
import android.widget.ScrollView
import android.widget.Toast

/**
 * Whole-app check — test builds (owner, 10 Dec 2026, night: "the way Home scrolled by itself on my phone — do that through
 * my whole app: Profile, Reconnect, everywhere — then we know where it sticks"). On his own phone, with his real account,
 * the app opens page after page by itself (only opening and looking — no call, no message, no payment, nothing saved);
 * on each page it notes how the page opened (the longest frame, the frames that came late), then scrolls the page's
 * list down and back up and notes how smoothly that ran. The result goes to Control Center → Errors ("App check …")
 * and shows on the screen. ~2 minutes; the screen must not be touched meanwhile.
 */
object AppWalk {
    class Step(val name: String, val go: () -> Unit, val scroll: Boolean = true)

    private class Acc {
        var n = 0; var late = 0; var t0 = 0L; var t1 = 0L; var worst = 0.0; var total = 0.0
        val totals = ArrayList<Double>()
        var dl = 0.0
    }

    /** the biggest list of the page on the screen that can scroll down */
    private fun scroller(root: View): View? {
        var best: View? = null; var bestArea = 0
        val r = Rect()
        fun walk(v: View) {
            if (v.visibility != View.VISIBLE) return
            val kind = v is ScrollView || v is AbsListView || v is androidx.core.widget.NestedScrollView ||
                v is androidx.recyclerview.widget.RecyclerView || v is android.widget.HorizontalScrollView
            if (kind && v !is android.widget.HorizontalScrollView && v.isShown && v.canScrollVertically(1) && v.getGlobalVisibleRect(r)) {
                val area = r.width() * r.height()
                if (area > bestArea) { bestArea = area; best = v }
            }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(root)
        return best
    }

    fun run(act: Activity, steps: List<Step>, home: () -> Unit, done: () -> Unit) {
        if (Build.VERSION.SDK_INT < 26) { Toast.makeText(act, "Needs Android 8", Toast.LENGTH_SHORT).show(); done(); return }
        val h = Handler(Looper.getMainLooper())
        val results = ArrayList<String>()
        var acc: Acc? = null
        @Suppress("DEPRECATION") val refresh = try { act.windowManager.defaultDisplay.refreshRate } catch (e: Throwable) { 60f }
        val tickMs = 1000.0 / refresh
        val listener = Window.OnFrameMetricsAvailableListener { _, fm, _ ->
            val a = acc ?: return@OnFrameMetricsAvailableListener
            val tot = try { fm.getMetric(FrameMetrics.TOTAL_DURATION) / 1e6 } catch (e: Throwable) { 0.0 }
            val dl = if (Build.VERSION.SDK_INT >= 31) (try { fm.getMetric(FrameMetrics.DEADLINE) / 1e6 } catch (e: Throwable) { 0.0 }).takeIf { it > 0.0 } ?: tickMs else tickMs
            a.n++; a.total += tot; a.totals.add(tot); a.dl += dl
            if (tot > a.worst) a.worst = tot
            if (tot > dl * 1.5) a.late++
            val now = SystemClock.uptimeMillis(); if (a.t0 == 0L) a.t0 = now; a.t1 = now
        }
        act.window.addOnFrameMetricsAvailableListener(listener, h)
        Toast.makeText(act, "App check: pages open by themselves ~2 min — don't touch", Toast.LENGTH_LONG).show()
        val p90 = { a: Acc -> a.totals.sorted().let { if (it.isEmpty()) 0.0 else it[(it.size * 9 / 10).coerceAtMost(it.size - 1)] } }
        val fps = { a: Acc -> if (a.t1 > a.t0 && a.n > 1) (a.n - 1) * 1000.0 / (a.t1 - a.t0) else 0.0 }
        var i = 0
        fun finish() {
            try { act.window.removeOnFrameMetricsAvailableListener(listener) } catch (e: Throwable) { }
            home()
            val text = "True Find · whole app check · build ${BuildConfig.VERSION_NAME}\n" +
                "Phone: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} · ${"%.0f".format(refresh)} pictures a second\n" +
                "page: opening (longest frame · late frames) | scrolling down and up (pictures a second · late · typical · slowest 10% · longest)\n" +
                results.joinToString("\n")
            android.util.Log.i("TFDBG", text)
            try {
                var t = System.currentTimeMillis() / 1000L; val sb = StringBuilder(); repeat(7) { sb.append('a' + (t % 26).toInt()); t /= 26 }
                val chunks = text.chunked(1980)
                chunks.forEachIndexed { k, part ->
                    val tag = if (chunks.size > 1) " part ${k + 1}/${chunks.size}" else ""
                    if (Api.ready) Api.invoke("logClientError", org.json.JSONObject().put("message", "App check ${BuildConfig.VERSION_NAME} $sb$tag")
                        .put("stack", part).put("source", "manual").put("page", "speed").put("version", "android-${BuildConfig.VERSION_NAME}")) { }
                }
            } catch (e: Throwable) { }
            h.postDelayed({ try { android.app.AlertDialog.Builder(act).setTitle("App check — done").setMessage(text).setPositiveButton("OK", null).show() } catch (e: Throwable) { } }, 1200)
            done()
        }
        fun next() {
            if (i >= steps.size || act.isFinishing || act.isDestroyed) { finish(); return }
            val step = steps[i++]
            val open = Acc(); acc = open
            try { step.go() } catch (e: Throwable) { results.add("  ${step.name}: could not open (${e.javaClass.simpleName})"); acc = null; h.postDelayed({ next() }, 300); return }
            h.postDelayed({
                acc = null
                val openLine = "${step.name}: ${"%.0f".format(open.worst)} ms · ${open.late} late"
                val sv = if (step.scroll) scroller(act.window.decorView) else null
                if (sv == null) {
                    // nothing to scroll: the page is watched standing (its own movement) for 2 s
                    val still = Acc(); acc = still
                    h.postDelayed({
                        acc = null
                        results.add("  $openLine | standing: ${"%.0f".format(fps(still))}/s · ${still.late} late · longest ${"%.0f".format(still.worst)} ms")
                        next()
                    }, 2000L)
                    return@postDelayed
                }
                val span = (sv.height * 2.5f).toInt()
                val a = Acc(); acc = a
                var at = 0
                val anim = ValueAnimator.ofFloat(0f, 1f, 0f).apply {
                    duration = 3000L; interpolator = LinearInterpolator()
                    addUpdateListener {
                        val want = ((it.animatedValue as Float) * span).toInt()
                        val dy = want - at
                        if (dy != 0) { sv.scrollBy(0, dy); at = want }
                    }
                }
                anim.start()
                h.postDelayed({
                    acc = null
                    val avg = if (a.n > 0) a.total / a.n else 0.0
                    results.add("  $openLine | ${"%.0f".format(fps(a))}/s · ${a.late} late · ${"%.0f".format(avg)} · ${"%.0f".format(p90(a))} · ${"%.0f".format(a.worst)} ms")
                    // back to the top, quietly, before the next page
                    try { if (sv is androidx.recyclerview.widget.RecyclerView) sv.scrollToPosition(0) else sv.scrollTo(0, 0) } catch (e: Throwable) { }
                    h.postDelayed({ next() }, 250L)
                }, 3150L)
            }, 1800L)
        }
        h.postDelayed({ next() }, 1500L)
    }
}
