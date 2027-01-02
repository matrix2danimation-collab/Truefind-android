package app.truefind.android

import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock

/**
 * A hot phone (28 Dec 2026): every speed report of the owner's Xiaomi said "heat: severe", and Home was drawn 30-55 times a
 * second with nobody touching it (its little dots and the faces row). Android slows a hot phone down, and that is when the
 * app stood still for seconds. So while the phone itself says it is SEVERELY hot, the things that move by themselves rest
 * once nobody has touched the screen for [AFTER_MS]; a finger wakes them at once. On a phone that is not hot nothing changes.
 */
object Heat {
    const val AFTER_MS = 8_000L
    @Volatile private var hot = false
    @Volatile private var shownAt = 0L
    /** the rule by itself (unit test) */
    internal fun restDue(hot: Boolean, now: Long, touchedAt: Long, shownAt: Long): Boolean = hot && now - maxOf(touchedAt, shownAt) >= AFTER_MS
    /** the moving things hold still now */
    val rest: Boolean get() = hot && restDue(true, SystemClock.uptimeMillis(), AppHealth.touchedAt, shownAt)
    /** the phone itself says it is severely hot */
    val isHot: Boolean get() = hot
    /**
     * Every how many frames the moving things draw on a screen of [hz] frames a second (2 Jan 2027, "charging पर लगाने के
     * बाद hang": his Xiaomi said "heat: severe" again, Home drawn ~38 times a second by its small moving things). Hot: at most
     * ~30 a second, still moving; cool: as before (every frame at 60, ~45 a second on 90 / 120).
     */
    internal fun every(hz: Float, hot: Boolean): Int {
        val usual = if (hz > 70f) Math.round(hz / 45f).coerceAtLeast(2) else 1
        return if (hot) maxOf(usual, Math.round(hz / 30f)) else usual
    }
    /** the app is on the screen (again) */
    fun shown() { shownAt = SystemClock.uptimeMillis() }
    fun init(ctx: Context) {
        if (Build.VERSION.SDK_INT < 29) return
        try {
            val pm = ctx.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            pm.addThermalStatusListener({ it.run() }) { s -> hot = s >= PowerManager.THERMAL_STATUS_SEVERE }
        } catch (e: Throwable) { }
    }
}
