package app.truefind.android

import android.annotation.SuppressLint
import android.view.Choreographer

/**
 * A screen whose next frame got lost (1 Jan 2027; the owner's Xiaomi, Home standing still when it comes back from another app).
 *
 * What his phone's own reports show every time: the app has asked Android for its next frame, Android holds every other message
 * back until that frame comes — and it never comes. Asking once more the plain way (postFrameCallback, invalidate) does nothing
 * then: Android's [Choreographer] notes "a frame is already on its way" and sends no second ask. So until now the app could only
 * wait 3.5 s and start afresh. Two ways past that note:
 *  1. [ask]: the ask goes straight to the phone's frame signal again. The frame comes, everything goes on, nothing is lost.
 *  2. [draw]: the signal stays silent — the waiting frame is drawn by hand, as if it had come.
 * Only if neither helps does the app start afresh, as before ([RecoveryPolicy]).
 *
 * Both use a part of Android that is open to apps but not promised for ever ("unsupported"): where it is missing they return
 * false and nothing else changes. Main thread only.
 */
internal object FrameRescue {
    @delegate:SuppressLint("DiscouragedPrivateApi", "SoonBlockedPrivateApi", "PrivateApi")
    private val signal: Any? by lazy(LazyThreadSafetyMode.NONE) {
        try { Choreographer::class.java.getDeclaredField("mDisplayEventReceiver").apply { isAccessible = true }.get(Choreographer.getInstance()) } catch (e: Throwable) { null }
    }
    private val again: java.lang.reflect.Method? by lazy(LazyThreadSafetyMode.NONE) {
        var c: Class<*>? = signal?.javaClass
        while (c != null && c.simpleName != "DisplayEventReceiver") c = c.superclass
        try { c?.getDeclaredMethod("scheduleVsync")?.apply { isAccessible = true } } catch (e: Throwable) { null }
    }
    /** test (set "stall"): the signal stays silent, so the second way is tried too */
    @Volatile var deaf = false

    /** both ways are open on this phone (test log) */
    val ready: Boolean get() = again != null && signal is Runnable

    /** the frame signal is asked for once more; false: this phone does not let an app do that */
    fun ask(): Boolean {
        val m = again ?: return false
        if (deaf) return true
        return try { m.invoke(signal); true } catch (e: Throwable) { false }
    }

    /** the waiting frame is drawn now (Android's own receiver is a Runnable whose run() is exactly that) */
    fun draw(): Boolean {
        val r = signal as? Runnable ?: return false
        return try { r.run(); true } catch (e: Throwable) { android.util.Log.w("TFFX", "frame by hand failed", e); false }
    }
}
