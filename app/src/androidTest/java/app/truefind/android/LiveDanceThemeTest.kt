package app.truefind.android

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.EditText
import androidx.recyclerview.widget.RecyclerView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The Video Lounge as the owner drew it (9 Dec 2026): the host on the whole screen, 3 seats left + 3 right, his top bar,
 * the round gift box, gifts-only sheet, the host's profile (Followers · Following · photos · Reconnect), Super Chats in
 * price order, and gifts / Super Chats flying from the sender to the one who gets them. Run three times over.
 * (Made from LiveScreensTest's helpers.)
 *
 * Opens every native Live screen with a pretend server (FakeLive), taps what a person would tap, checks what
 * happens and saves a picture of each screen in /data/local/tmp/tf-shots (names start with "L"; the GitHub
 * build pulls them). Owner, 7 Dec 2026: the Live page is the Video Lounges grid (YouTube Shorts look), and a room
 * is the host + 3 guest seats on video or audio only, with pinned Super Chats.
 * Problems are collected and reported together at the end, so one run shows everything.
 */
@RunWith(AndroidJUnit4::class)
class LiveDanceThemeTest {
    private lateinit var a: LiveTestActivity
    private lateinit var fake: FakeLive
    private lateinit var dfake: FakeDance
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val problems = ArrayList<String>()
    private val dir = "/data/local/tmp/tf-shots"

    @Before fun start() {
        fake = FakeLive()
        LiveApi.fake = { n, p -> fake.handle(n, p) }
        dfake = FakeDance()
        DanceApi.fake = { n, p -> dfake.handle(n, p) }
        shell("mkdir -p $dir")
        val ready = CountDownLatch(1)
        LiveTestActivity.resumed = ready
        inst.targetContext.startActivity(Intent(inst.targetContext, LiveTestActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        assertTrue("the test screen did not open", ready.await(60, TimeUnit.SECONDS))
        a = LiveTestActivity.last!!
        dismissSystemDialogs()
        pause(800)
    }

    @After fun end() {
        main { a.finish() }
        Thread.sleep(800)
        LiveApi.fake = null
        DanceApi.fake = null
    }

    private fun main(f: () -> Unit) = inst.runOnMainSync { f() }
    /** [f] on the main thread, its answer back here */
    @Suppress("UNCHECKED_CAST")
    private fun <T> m(f: () -> T): T { var v: Any? = null; main { v = f() }; return v as T }

    private fun shell(cmd: String) {
        try {
            val pfd = inst.uiAutomation.executeShellCommand(cmd)
            ParcelFileDescriptor.AutoCloseInputStream(pfd).use { it.readBytes() }
        } catch (e: Throwable) { }
    }

    private fun act(f: (LiveTestActivity) -> Unit) { main { f(a) } }
    private fun pause(ms: Long) { Thread.sleep(ms); main { } }
    private fun check(ok: Boolean, what: String) { if (!ok) { problems.add(what); android.util.Log.w("TFTEST", "PROBLEM: $what") } }
    private fun note(s: String) = android.util.Log.i("TFTEST", s)

    private fun dismissSystemDialogs() {
        try {
            val ua = inst.uiAutomation
            for (i in 0 until 3) {
                val root = ua.rootInActiveWindow ?: return
                if (root.packageName?.toString() == inst.targetContext.packageName) return
                val btn = root.findAccessibilityNodeInfosByText("Wait").firstOrNull() ?: root.findAccessibilityNodeInfosByText("Close app").firstOrNull() ?: return
                var n: AccessibilityNodeInfo? = btn
                while (n != null && !n.isClickable) n = n.parent
                (n ?: btn).performAction(AccessibilityNodeInfo.ACTION_CLICK)
                Thread.sleep(700)
            }
        } catch (e: Throwable) { }
    }

    private fun onScreen(): String {
        val out = ArrayList<String>()
        fun walk(v: View) {
            if (!v.isShown) return
            v.contentDescription?.let { out.add(it.toString()) }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        main { walk(a.window.decorView) }
        return out.take(60).joinToString(" | ")
    }

    private fun shot(name: String) {
        note("shot: $name")
        dismissSystemDialogs()
        pause(350)
        shell("screencap -p $dir/$name.png")
        if (!File("$dir/$name.png").exists()) {
            main {
                val v = a.window.decorView
                val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
                v.draw(android.graphics.Canvas(b))
                val f = File(a.filesDir, "shots").apply { mkdirs() }
                FileOutputStream(File(f, "$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
        }
    }

    private fun find(root: View, desc: String, prefix: Boolean, out: MutableList<View>) {
        if (!root.isShown) return
        val cd = root.contentDescription?.toString() ?: (root as? android.widget.TextView)?.takeIf { it.isClickable }?.text?.toString()
        if (cd != null && (cd == desc || (prefix && cd.startsWith(desc)))) out.add(root)
        if (root is ViewGroup) for (i in 0 until root.childCount) find(root.getChildAt(i), desc, prefix, out)
    }

    private fun views(desc: String, prefix: Boolean = false): List<View> {
        val list = ArrayList<View>()
        main { find(a.window.decorView, desc, prefix, list) }
        return list
    }

    private fun tap(desc: String, prefix: Boolean = false): Boolean {
        note("tap: $desc")
        var done = false
        main {
            val list = ArrayList<View>()
            find(a.window.decorView, desc, prefix, list)
            list.lastOrNull()?.let { it.performClick(); done = true }
        }
        check(done, "nothing to tap: \"$desc\" — on screen: ${if (done) "" else onScreen()}")
        return done
    }

    private fun has(desc: String, prefix: Boolean = false) = views(desc, prefix).isNotEmpty()

    /** all visible texts (for checks on words that are not buttons) */
    private fun texts(): String {
        val out = StringBuilder()
        fun walk(v: View) {
            if (!v.isShown) return
            if (v is android.widget.TextView) out.append(v.text).append(" | ")
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        main { walk(a.window.decorView) }
        return out.toString()
    }
    private fun seesText(t: String) = texts().contains(t)

    private fun type(desc: String, text: String) {
        var done = false
        main {
            val l = ArrayList<View>(); find(a.window.decorView, desc, false, l)
            (l.lastOrNull() as? EditText)?.let { it.setText(text); done = true }
        }
        check(done, "no text box \"$desc\" — on screen: ${if (done) "" else onScreen()}")
    }

    private fun back() { act { x -> if (!x.screen.onBack()) x.screen.nav.back() } }
    /** a finger moving up or down the screen ([fromY] → [toY], parts of its height) at [x] (part of its width), like a person */
    private fun swipeV(fromY: Float, toY: Float, x: Float = 0.3f, ms: Long = 180) {
        val dm = inst.targetContext.resources.displayMetrics
        val w = dm.widthPixels.toFloat(); val h = dm.heightPixels.toFloat()
        val t0 = SystemClock.uptimeMillis()
        val steps = 10
        fun send(action: Int, t: Long, y: Float) { val e = MotionEvent.obtain(t0, t, action, w * x, h * y, 0); try { inst.sendPointerSync(e) } finally { e.recycle() } }
        send(MotionEvent.ACTION_DOWN, t0, fromY)
        for (i in 1..steps) send(MotionEvent.ACTION_MOVE, t0 + ms * i / steps, fromY + (toY - fromY) * i / steps)
        send(MotionEvent.ACTION_UP, t0 + ms + 15, toY)
    }
    /** a finger that stops half way through a swipe ([fromY] → [midY]), a picture of that moment, then goes on to [toY] */
    private fun swipeWithShot(fromY: Float, midY: Float, toY: Float, name: String, x: Float = 0.3f) {
        val dm = inst.targetContext.resources.displayMetrics
        val w = dm.widthPixels.toFloat(); val h = dm.heightPixels.toFloat()
        val t0 = SystemClock.uptimeMillis()
        var t = t0
        fun send(action: Int, y: Float) { val e = MotionEvent.obtain(t0, t, action, w * x, h * y, 0); try { inst.sendPointerSync(e) } finally { e.recycle() } }
        send(MotionEvent.ACTION_DOWN, fromY)
        for (i in 1..8) { t += 25; send(MotionEvent.ACTION_MOVE, fromY + (midY - fromY) * i / 8) }
        Thread.sleep(500)
        shot(name)
        for (i in 1..4) { t = SystemClock.uptimeMillis(); send(MotionEvent.ACTION_MOVE, midY + (toY - midY) * i / 4); Thread.sleep(16) }
        t = SystemClock.uptimeMillis(); send(MotionEvent.ACTION_UP, toY)
    }
    private fun called(action: String) = fake.log().contains(action)
    /** the room on top (read on the main thread only, inside m { }) */
    private fun page(): LiveRoomPage? = a.screen.currentPage as? LiveRoomPage
    private fun room(): LiveRoomPage? = m { page() }
    /** waits up to [ms] for [cond] (checked here; use m { } inside it for the screen) */
    private fun waitFor(ms: Long, cond: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) { if (cond()) return true; Thread.sleep(150) }
        return false
    }

    // ── the Live page's grid ──
    private fun grid(): RecyclerView? {
        fun walk(v: View): RecyclerView? {
            if (v is RecyclerView && v.isShown) return v
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))?.let { return it }
            return null
        }
        return (a.screen.currentPage as? View)?.let { walk(it) }
    }
    /** scroll the grid by [screens] of its own height (minus = up) */
    private fun scrollGrid(screens: Float) { main { grid()?.let { it.scrollBy(0, (it.height * screens).toInt()) } } }
    /** the live cards whose whole box is on the screen */
    private fun cardsFullyShown(): Int = m {
        var n = 0
        fun walk(v: View) {
            if (!v.isShown) return
            val cd = v.contentDescription?.toString()
            if (cd != null && cd.contains(" is live: ")) { val r = Rect(); if (v.getGlobalVisibleRect(r) && r.height() >= v.height - 2 && v.height > 0) n++ }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(a.window.decorView)
        n
    }
    /** every live card on the screen has the same size, and is twice as tall as wide (owner, 7 Dec 2026) */
    private fun sameShape(): Boolean = m {
        val sizes = HashSet<String>()
        var tall = true
        fun walk(v: View) {
            if (!v.isShown) return
            val cd = v.contentDescription?.toString()
            if (cd != null && cd.contains(" is live: ") && v.width > 0) {
                sizes.add("${v.width}x${v.height}")
                if (Math.abs(v.height - v.width * 2f) > 3f) tall = false
            }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(a.window.decorView)
        sizes.size == 1 && tall
    }



    @Test fun theDanceLook() {
        // the Live page: Live Dance opens here, under the same filters (owner, 12 Dec 2026)
        act { it.open("/live") }; pause(2500)
        tap("Live Dance"); pause(2200)
        shot("T01_live_dance_filter")
        check(has("Solo Dance:", true), "the Live Dance boxes did not open on the Live page — ${onScreen()}")
        check(has("Live") && has("Singing"), "the filters went away")
        tap("Singing"); pause(1200); shot("T02_singing_filter")
        tap("Live"); pause(1200)
        // a Video Lounge in the Live Dance room's look
        act { it.open("/live/v1") }; pause(3200)
        shot("T03_room")
        check(room() != null, "the room did not open")
        for (i in 1..2) { type("Chat message", "Kya baat hai $i 🔥"); pause(150); tap("Send message"); pause(900) }
        check(seesText("Kya baat hai 2 🔥"), "chat line not shown")
        tap("Gifts"); pause(1200); tap("Rose, 10 coins"); pause(250); tap("Send Gift"); Thread.sleep(450)
        shot("T04_gift_flying")
        pause(2200)
        fake.otherSc("v1", "Zoya", 250, "Hello from Delhi! Keep going 💜")
        act { x -> (x.screen.currentPage as? LiveRoomPage)?.refresh() }
        pause(2600)
        shot("T05_chat_and_super_chat")
        tap("Room menu"); pause(700); shot("T06_menu"); back(); pause(500)
        tap("Leave room"); pause(800); tap("Exit"); pause(1500)
        // a singing room
        act { it.open("/live/v5") }; pause(3200)
        shot("T07_singing_room")
        tap("Leave room"); pause(800); tap("Exit"); pause(1500)
        // a full lounge
        act { it.open("/live/v2") }; pause(3000)
        shot("T08_six_seats")
        note("Problems: ${problems.size}")
        problems.forEach { note("PROBLEM: $it") }
        assertTrue("Problems:\n" + problems.joinToString("\n"), problems.isEmpty())
    }
}
