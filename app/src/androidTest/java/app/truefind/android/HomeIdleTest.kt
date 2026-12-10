package app.truefind.android

import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Owner, 10 Dec 2026 (his phone's own speed report): Home was asked to draw ~1,500 times a second while nobody touched
 * it (the Live box's blinking LIVE dots, each on its own clock), the phone got hot and everything stuttered. This opens
 * the real app's Home with live rooms (the test's pretend server), leaves it alone, then scrolls it, and writes down:
 * how many times the page was asked to draw, and how many frames were drawn, per second.
 */
@RunWith(AndroidJUnit4::class)
class HomeIdleTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private lateinit var a: android.app.Activity
    private lateinit var fake: FakeLive
    private val mainH = Handler(Looper.getMainLooper())
    private val dir = "/data/local/tmp/tf-shots"

    private fun shell(cmd: String): String = try {
        ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(cmd)).use { String(it.readBytes()) }
    } catch (e: Throwable) { "" }
    private fun note(s: String) = android.util.Log.i("TFTEST", s)
    private fun <T> m(f: () -> T): T? {
        var v: T? = null; val l = CountDownLatch(1)
        mainH.post { try { v = f() } finally { l.countDown() } }
        return if (l.await(5, TimeUnit.SECONDS)) v else null
    }
    private fun texts(root: View, out: MutableList<String>) {
        if (!root.isShown) return
        if (root is TextView) out.add(root.text.toString())
        if (root is ViewGroup) for (i in 0 until root.childCount) texts(root.getChildAt(i), out)
    }

    @Before fun start() = try { start0() } catch (t: Throwable) { note("START FAILED: $t ${t.stackTrace.take(6).joinToString(" ← ")}"); throw t }
    private fun start0() {
        shell("pm grant ${inst.targetContext.packageName} android.permission.POST_NOTIFICATIONS")
        fake = FakeLive()
        LiveApi.fake = { n, p -> fake.handle(n, p) }
        shell("mkdir -p $dir")
        shell("settings put global hide_error_dialogs 1")
        val mon = inst.addMonitor(MainActivity::class.java.name, null, false)
        inst.targetContext.startActivity(Intent(inst.targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            .putExtra("tf_preview", "fx").putExtra("tf_fx_away", true).putExtra("tf_fx_room", "/"))
        a = inst.waitForMonitorWithTimeout(mon, 60_000) ?: throw AssertionError("the app did not open")
        Thread.sleep(14_000)
    }
    @After fun end() { try { m { a.finish() } } catch (e: Throwable) { }; Thread.sleep(800); LiveApi.fake = null }

    /** draw asks and frames per second over [ms] while [during] runs on this thread */
    private fun measure(label: String, ms: Long, during: () -> Unit = { Thread.sleep(ms) }): String {
        val frames = AtomicInteger(0)
        val l = ViewTreeObserver.OnDrawListener { frames.incrementAndGet() }
        m { a.window.decorView.viewTreeObserver.addOnDrawListener(l) }
        val asks0 = KeepPage.drawAsks
        val t0 = System.nanoTime()
        during()
        val sec = (System.nanoTime() - t0) / 1e9
        val asks = KeepPage.drawAsks - asks0
        m { a.window.decorView.viewTreeObserver.removeOnDrawListener(l) }
        val r = "$label: ${"%.0f".format(asks / sec)} draw asks a second · ${"%.1f".format(frames.get() / sec)} frames a second (${"%.1f".format(sec)} s)"
        note("RESULT $r")
        return r
    }

    @Test fun homeAtRestAndScrolling() = try { run0() } catch (t: Throwable) { note("TEST FAILED: $t ${t.stackTrace.take(8).joinToString(" ← ")}"); throw t }
    private fun run0() {
        val words = ArrayList<String>(); m { texts(a.window.decorView, words) }
        note("Home words: " + words.filter { it == "LIVE" || it.contains("Late Night") || it == "Random match" }.groupingBy { it }.eachCount())
        shell("screencap -p $dir/Z_home_live.png")
        val rest = measure("Home at rest", 15_000L)
        val dm = a.resources.displayMetrics
        val x = dm.widthPixels / 2; val y1 = (dm.heightPixels * 0.75).toInt(); val y2 = (dm.heightPixels * 0.30).toInt()
        val scroll = measure("Home scrolling", 0L) {
            repeat(4) { shell("input swipe $x $y1 $x $y2 250"); Thread.sleep(1200); shell("input swipe $x $y2 $x $y1 250"); Thread.sleep(1200) }
        }
        shell("input swipe $x $y2 $x $y1 120"); Thread.sleep(2500)
        val rest2 = measure("Home at rest again (top)", 10_000L)
        note("HomeIdleTest: $rest | $scroll | $rest2")
    }
}
