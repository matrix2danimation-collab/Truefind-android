package app.truefind.android

import android.os.Handler
import android.os.Looper
import android.os.SystemClock

/**
 * Work that can wait for a quiet moment (owner, 3 Dec 2026: "never a hang, never a stutter"): making a hidden page
 * ready, building a page in the background. Such work holds the screen up while it runs; done while a finger is on the
 * screen (scrolling Home, tapping) it is felt as a hang. So it waits until no finger has touched the screen for a
 * little while, no page is moving, and the phone has nothing else to do at that moment. A person who keeps touching
 * the screen for long gets it done anyway after [MAX_WAIT_MS], at the next idle moment.
 */
object Quiet {
    /** when a finger last touched the screen (MainActivity tells it every touch) */
    @Volatile var lastTouchAt = 0L
        private set
    private val main = Handler(Looper.getMainLooper())
    private const val MAX_WAIT_MS = 15_000L

    fun touched() { lastTouchAt = SystemClock.uptimeMillis() }

    /**
     * Runs [work] [delayMs] from now or later: once no finger has touched the screen for [calmMs], no page is moving,
     * and the main thread has nothing else waiting. [label] names it in the page speed report (test builds).
     */
    fun run(label: String, delayMs: Long = 0L, calmMs: Long = 1200L, work: () -> Unit) {
        val start = SystemClock.uptimeMillis() + delayMs
        var done = false
        fun attempt() {
            if (done) return
            val now = SystemClock.uptimeMillis()
            val calm = now - lastTouchAt >= calmMs && !PageFx.running
            if (!calm && now - start < MAX_WAIT_MS) {
                // (not yet: asked again when the finger has been off the screen long enough)
                val wait = if (PageFx.running) 250L else (calmMs - (now - lastTouchAt)).coerceIn(100L, calmMs)
                main.postDelayed({ attempt() }, wait)
                return
            }
            Looper.myQueue().addIdleHandler {
                if (!done) {
                    // (a finger came down or a page started moving since: wait again)
                    if (PageFx.running || SystemClock.uptimeMillis() - lastTouchAt < calmMs && SystemClock.uptimeMillis() - start < MAX_WAIT_MS) {
                        main.postDelayed({ attempt() }, 150L)
                    } else {
                        done = true
                        val t0 = System.nanoTime()
                        try { work() } finally {
                            // (only when it took a while: the report's list keeps what held the screen)
                            val took = (System.nanoTime() - t0) / 1_000_000L
                            if (Perf.on && took >= 15L) Perf.timedNote(took, "quiet moment: $label (its frame follows)")
                        }
                    }
                }
                false
            }
        }
        main.postDelayed({ attempt() }, delayMs)
    }
}
