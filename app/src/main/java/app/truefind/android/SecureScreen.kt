package app.truefind.android

import android.app.Activity
import android.view.View
import android.view.WindowManager
import java.lang.ref.WeakReference

/**
 * Screenshots and screen recording are blocked (FLAG_SECURE) while a private screen is on screen (launch safety,
 * 15 Dec 2026): a call (CallView), a Video Lounge (LiveRoomPage), a Live Dance (DanceRoomPage), the face check
 * (VerifyScreen) and a chat photo opened big (ChatRoom). Nobody can record the other person and blackmail them with
 * it; a problem is reported with the Report button instead. Test pictures (Demo.on) keep it off, so the CI screenshots
 * still show these screens. Main thread only.
 */
object SecureScreen {
    private val showing = HashSet<Int>()
    private var act: WeakReference<Activity>? = null

    fun attach(a: Activity) { act = WeakReference(a); apply() }

    /** [v] (a private screen) is [on] the screen now or not */
    fun set(v: View, on: Boolean) {
        val k = System.identityHashCode(v)
        if (if (on) showing.add(k) else showing.remove(k)) apply()
    }

    private fun apply() {
        val w = act?.get()?.window ?: return
        if (showing.isNotEmpty() && !Demo.on) w.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else w.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
}
