package app.truefind.android

import android.content.Intent
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Owner, 9 Dec 2026 (his recording): a Live room open, True Find put away, then opened again from the phone's recent
 * apps — the screen stood still and no tap worked (message, gift, leave) until the app was closed and opened again.
 * This puts the room away and back again and again (short and long away, with a finger on the screen as it goes, as the
 * phone's home swipe does), and each time checks: the main thread answers, the screen draws, a real tap on the gift box
 * opens the gift sheet. Problems are collected and reported together.
 */
@RunWith(AndroidJUnit4::class)
class LiveResumeTest {
    private lateinit var a: android.app.Activity
    /** the test screen (LiveTestActivity) or the real app (MainActivity) */
    private var real = false
    private lateinit var fake: FakeLive
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val problems = ArrayList<String>()
    private val dir = "/data/local/tmp/tf-shots"
    private val mainH = Handler(Looper.getMainLooper())

    @Before fun start() {
        fake = FakeLive()
        LiveApi.fake = { n, p -> fake.handle(n, p) }
        shell("mkdir -p $dir")
        shell("settings put global hide_error_dialogs 1")
    }
    private fun openTestScreen() {
        val ready = CountDownLatch(1)
        LiveTestActivity.resumed = ready
        inst.targetContext.startActivity(Intent(inst.targetContext, LiveTestActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        assertTrue("the test screen did not open", ready.await(60, TimeUnit.SECONDS))
        a = LiveTestActivity.last!!
        Thread.sleep(800)
    }
    private fun openRealApp() {
        real = true
        shell("pm grant ${inst.targetContext.packageName} android.permission.POST_NOTIFICATIONS")
        val mon = inst.addMonitor(MainActivity::class.java.name, null, false)
        inst.targetContext.startActivity(Intent(inst.targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            .putExtra("tf_preview", "fx").putExtra("tf_fx_away", true).putExtra("tf_fx_room", "/live/v1"))
        a = inst.waitForMonitorWithTimeout(mon, 60_000) ?: throw AssertionError("the app did not open")
        Thread.sleep(9000)
    }

    @After fun end() {
        try { if (::a.isInitialized && answers(3000)) inst.runOnMainSync { a.finish() } } catch (e: Throwable) { }
        Thread.sleep(800)
        LiveApi.fake = null
    }

    private fun shell(cmd: String): String = try {
        val pfd = inst.uiAutomation.executeShellCommand(cmd)
        ParcelFileDescriptor.AutoCloseInputStream(pfd).use { String(it.readBytes()) }
    } catch (e: Throwable) { "" }
    private fun note(s: String) = android.util.Log.i("TFTEST", s)
    private fun check(ok: Boolean, what: String) { if (!ok) { problems.add(what); android.util.Log.w("TFTEST", "PROBLEM: $what") } }

    /** the main thread runs a small task within [ms] (never blocks this test thread for longer) */
    private fun answers(ms: Long): Boolean {
        val l = CountDownLatch(1)
        mainH.post { l.countDown() }
        return l.await(ms, TimeUnit.MILLISECONDS)
    }
    /** where the main thread stands now (when it does not answer) */
    private fun mainStack(): String = Looper.getMainLooper().thread.stackTrace.take(25).joinToString(" ← ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }

    /** [f] on the main thread with a time limit: null when the main thread did not run it */
    private fun <T> m(ms: Long = 4000, f: () -> T): T? {
        var v: T? = null
        val l = CountDownLatch(1)
        mainH.post { try { v = f() } finally { l.countDown() } }
        return if (l.await(ms, TimeUnit.MILLISECONDS)) v else null
    }

    private fun find(root: View, desc: String, out: MutableList<View>) {
        if (!root.isShown) return
        if (root.contentDescription?.toString() == desc) out.add(root)
        if (root is ViewGroup) for (i in 0 until root.childCount) find(root.getChildAt(i), desc, out)
    }
    /** the middle of the view described [desc] on the screen, or null */
    private fun centerOf(desc: String): IntArray? = m {
        val l = ArrayList<View>(); find(a.window.decorView, desc, l)
        l.lastOrNull()?.let { v -> val r = Rect(); if (v.getGlobalVisibleRect(r)) intArrayOf(r.centerX(), r.centerY()) else null }
    }
    private fun has(desc: String): Boolean = m { val l = ArrayList<View>(); find(a.window.decorView, desc, l); l.isNotEmpty() } == true

    /** frames drawn by the app's window in [ms] (something on the room page moves, so it draws by itself) */
    private fun framesIn(ms: Long): Int {
        val n = AtomicInteger(0)
        val l = ViewTreeObserver.OnDrawListener { n.incrementAndGet() }
        m { a.window.decorView.viewTreeObserver.addOnDrawListener(l); a.window.decorView.invalidate() } ?: return -1
        Thread.sleep(ms)
        m { a.window.decorView.viewTreeObserver.removeOnDrawListener(l) }
        return n.get()
    }

    private fun shot(name: String) { note("shot: $name"); shell("screencap -p $dir/$name.png") }

    /** True Find to the background the way the home key / home swipe does it */
    private fun away() { shell("input keyevent KEYCODE_HOME") }
    /** … and back, as from the recent apps: the same screen, brought to the front (not made again) */
    private fun back() {
        if (real) {
            // as the recent apps do: the app's task to the front, nothing new handed to it
            val am = inst.targetContext.getSystemService(android.app.ActivityManager::class.java)
            val t = am.appTasks.firstOrNull()
            if (t != null) t.moveToFront() else shell("monkey -p ${inst.targetContext.packageName} -c android.intent.category.LAUNCHER 1")
        } else inst.targetContext.startActivity(Intent(inst.targetContext, LiveTestActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
    }

    /** a real finger tap on the screen at [x], [y] (through the phone's input, like a person) */
    private fun tapAt(x: Int, y: Int) { shell("input tap $x $y") }

    /** the gift sheet opens from a real tap on the round gift box; closes again */
    private fun giftTapWorks(tag: String): Boolean {
        val c = centerOf("Gifts") ?: run { check(false, "$tag: no gift box on the screen"); return false }
        tapAt(c[0], c[1])
        var open = false
        val end = SystemClock.uptimeMillis() + 3000
        while (SystemClock.uptimeMillis() < end) { if (has("Gifts title")) { open = true; break }; Thread.sleep(150) }
        if (open) { shot("Z_${tag}_gifts"); shell("input keyevent KEYCODE_BACK"); Thread.sleep(900) }
        return open
    }

    private fun checkAlive(tag: String) {
        val ok = answers(4000)
        check(ok, "$tag: the main thread did not answer for 4 s — it stands at: ${if (ok) "" else mainStack()}")
        if (!ok) { shot("Z_${tag}_stuck"); return }
        val f = framesIn(2500)
        note("$tag: $f frames in 2.5 s")
        check(f > 0, "$tag: the screen drew nothing for 2.5 s after coming back")
        shot("Z_${tag}_back")
        check(giftTapWorks(tag), "$tag: a real tap on the gift box did nothing")
    }

    @Test fun awayAndBackTestScreen() {
        openTestScreen()
        m { (a as LiveTestActivity).open("/live/v1") }
        Thread.sleep(3500)
        rounds("T")
    }

    @Test fun awayAndBackRealApp() {
        openRealApp()
        rounds("M")
    }

    private fun rounds(p: String) {
        problems.clear()
        check(has("Gifts"), "the room did not open")
        shot("Z_${p}00_room")
        check(giftTapWorks("${p}start"), "$p before going away: a real tap on the gift box did nothing")

        // away for a moment, for longer than the room's pause (8 s: the video stops being watched), and for long
        for ((i, waitMs) in listOf(2_000L, 12_000L, 35_000L).withIndex()) {
            val tag = "${p}r${i + 1}_away${waitMs / 1000}s"
            note("$tag: away")
            away(); Thread.sleep(waitMs)
            back(); Thread.sleep(1500)
            checkAlive(tag)
        }

        // a finger on the room as the app goes away (the phone's home swipe starts on the app's screen)
        for ((i, moveFirst) in listOf(false, true).withIndex()) {
            val tag = "${p}f${i + 1}_finger${if (moveFirst) "_moving" else ""}"
            val dm = a.resources.displayMetrics
            val x = dm.widthPixels * 0.5f; val y0 = dm.heightPixels * 0.55f
            val t0 = SystemClock.uptimeMillis()
            fun send(act: Int, y: Float) { val e = MotionEvent.obtain(t0, SystemClock.uptimeMillis(), act, x, y, 0); try { inst.sendPointerSync(e) } catch (t: Throwable) { } finally { e.recycle() } }
            send(MotionEvent.ACTION_DOWN, y0)
            if (moveFirst) for (k in 1..6) { send(MotionEvent.ACTION_MOVE, y0 - k * dm.density * 14f); Thread.sleep(16) }
            note("$tag: away with the finger down")
            away(); Thread.sleep(6_000)
            back(); Thread.sleep(1500)
            checkAlive(tag)
        }

        val msg = if (problems.isEmpty()) "no problems" else "Problems:\n" + problems.joinToString("\n")
        note("LiveResumeTest $p: $msg")
        assertTrue(msg, problems.isEmpty())
    }
}
