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
 * Opens every native Live screen with a pretend server (FakeLive), taps what a person would tap, checks what
 * happens and saves a picture of each screen in /data/local/tmp/tf-shots (names start with "L"; the GitHub
 * build pulls them). Owner, 7 Dec 2026: the Live page is the Video Lounges grid (YouTube Shorts look), and a room
 * is the host + 3 guest seats on video or audio only, with pinned Super Chats.
 * Problems are collected and reported together at the end, so one run shows everything.
 */
@RunWith(AndroidJUnit4::class)
class LiveScreensTest {
    private lateinit var a: LiveTestActivity
    private lateinit var fake: FakeLive
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val problems = ArrayList<String>()
    private val dir = "/data/local/tmp/tf-shots"

    @Before fun start() {
        fake = FakeLive()
        LiveApi.fake = { n, p -> fake.handle(n, p) }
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

    @Test fun directoryProductionDock() {
        shell("pm grant ${inst.targetContext.packageName} android.permission.POST_NOTIFICATIONS")
        val monitor = inst.addMonitor(MainActivity::class.java.name, null, false)
        inst.targetContext.startActivity(Intent(inst.targetContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            .putExtra("tf_preview", "fx").putExtra("tf_fx_away", true).putExtra("tf_fx_room", "/live"))
        val real = inst.waitForMonitorWithTimeout(monitor, 40_000) ?: throw AssertionError("MainActivity Live dock never opened")
        inst.removeMonitor(monitor)
        try {
            val decor = real.window.decorView
            fun matching(desc: String): View? = m {
                val matches = ArrayList<View>()
                find(decor, desc, false, matches)
                matches.lastOrNull()
            }
            fun dock(v: View): NavBar? {
                if (!v.isShown) return null
                if (v is NavBar) return v.takeIf { it.current == "live" }
                if (v is ViewGroup) for (i in 0 until v.childCount) dock(v.getChildAt(i))?.let { return it }
                return null
            }
            assertTrue("MainActivity Live list and real bottom nav not visible",
                waitFor(20_000) { m { dock(decor) != null } && matching("Go Live") != null })
            val point = m {
                val nav = dock(decor) ?: return@m null
                val found = ArrayList<View>(); find(decor, "Go Live", false, found)
                val plus = found.lastOrNull() ?: return@m null
                val navAt = IntArray(2); val plusAt = IntArray(2)
                nav.getLocationOnScreen(navAt); plus.getLocationOnScreen(plusAt)
                val content = minOf(nav.width, Ui.dpi(480f))
                val reconnectLeft = navAt[0] + (nav.width - content) / 2f + content * .8f
                val reconnectRight = reconnectLeft + content / 5f
                val x = plusAt[0] + plus.width / 2
                val y = plusAt[1] + plus.height / 2
                val gap = navAt[1] + nav.height - nav.barPx - (plusAt[1] + plus.height)
                note("Live +: x=$x, Reconnect slot $reconnectLeft..$reconnectRight, gap above dock=$gap")
                if (x.toFloat() !in reconnectLeft..reconnectRight || gap !in Ui.dpi(8f)..Ui.dpi(36f)) null else x to y
            }
            assertTrue("Red + does not sit over the real Reconnect slot", point != null)
            shell("screencap -p $dir/L10_live_real_dock.png")
            val (tapX, tapY) = requireNotNull(point)
            shell("input tap $tapX $tapY")
            assertTrue("The actual red + above Reconnect could not be tapped", waitFor(5000) { matching("Live Video") != null })
            shell("screencap -p $dir/L11_live_real_create.png")
        } finally {
            main { real.finish() }
        }
    }

    @Test fun directoryPreview() {
        act { it.open("/live") }; pause(2200)
        check(has("Live Dance") && has("Live") && has("Singing"), "Three Live filters were not present")
        check(!has("Leaderboard") && !has("Your coins"), "Removed toolbar is still visible")
        val fittedAndPositioned = m {
            val page = a.screen.currentPage as? LiveHomePage ?: return@m false
            val col = page.getChildAt(0) as? ViewGroup ?: return@m false
            val grid = col.getChildAt(1) as? RecyclerView ?: return@m false
            val first = grid.getChildAt(0) as? ViewGroup ?: return@m false
            val cover = first.getChildAt(1) as? CoverView ?: return@m false
            val action = page.getChildAt(1) as? ViewGroup ?: return@m false
            cover.portraitFitColor != null && action.left >= page.width / 2 && action.childCount == 1
        }
        check(fittedAndPositioned, "The Live portrait or red corner action was not positioned as expected")
        shot("L01_live_grid")
        tap("Go Live"); pause(850)
        val menu = listOf("Live Video", "Audio", "Singing").map { views(it).lastOrNull() }
        check(menu.all { it != null } && m { menu.zipWithNext().all { (one, two) ->
            one != null && two != null && one.parent === two.parent && one.top < two.top
        } }, "Create choices were missing or out of order")
        shot("L06_create_live")
        tap("Audio"); pause(900)
        check(has("Choose thumbnail") && !has("Room name"), "Thumbnail step should be first")
        shot("L07_live_thumbnail")
        val sample = inst.targetContext.assets.open("truefind/avatars/Sneha.png").use { it.readBytes() }
        act { it.nextPickedPhoto = sample }
        tap("Choose thumbnail")
        check(waitFor(5000) { has("Live thumbnail preview") && has("Continue with thumbnail") }, "Thumbnail preview did not load")
        val preview = views("Live thumbnail preview").singleOrNull()
        check(preview != null && m { kotlin.math.abs(preview.height - 2 * preview.width) <= 1 },
            "Thumbnail preview must share the directory's 1:2 frame")
        shot("L08_live_thumbnail_chosen")
        tap("Continue with thumbnail"); pause(1100)
        check(has("Room name") && seesText("Microphone only"), "Audio room form did not open after thumbnail selection")
        check(!called("go_live"), "Selecting a thumbnail unexpectedly started a broadcast")
        shot("L09_audio_setup")
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test fun everyScreen() {
        // ═══════ the Live page (/live): every Video Lounge in the Shorts grid ═══════
        note("step: live page")
        act { it.open("/live") }
        pause(2600)
        shot("L01_live_grid")
        check(has("Riya Sharma is live: ", true), "Video Lounge card missing — on screen: ${onScreen()}")
        check(!has("Vikram Rao is live: ", true), "an audio room is on the Live page (owner, 7 Dec: the audio rooms are gone)")
        check(!seesText("Audio Room"), "the Live page still shows an Audio Room")
        check(has("Live Dance") && has("Live") && has("Singing"), "Live filter row is incomplete")
        check(!has("Leaderboard") && !has("Your coins"), "The removed Live title/wallet row is still on screen")
        val positioned = m {
            val page = a.screen.currentPage as? LiveHomePage ?: return@m false
            val column = page.getChildAt(0) as? ViewGroup ?: return@m false
            val chips = column.getChildAt(0) as? ViewGroup ?: return@m false
            val action = page.getChildAt(1) as? ViewGroup ?: return@m false
            val grid = column.getChildAt(1) as? androidx.recyclerview.widget.RecyclerView ?: return@m false
            val firstCard = grid.getChildAt(0) as? ViewGroup ?: return@m false
            val cover = firstCard.getChildAt(1) as? CoverView ?: return@m false
            chips.childCount == 3 && chips.top <= Ui.dpi(10f) && action.width >= Ui.dpi(48f) &&
                action.left >= page.width / 2 && action.childCount == 1 &&
                action.getChildAt(0) is android.widget.ImageView && cover.portraitFitColor != null
        }
        check(positioned, "Expected tabs first, a fitted avatar, and a bottom-right icon-only Go Live button")
        check(has("Go Live"), "Go Live button missing")
        check(!has("Demo mode"), "there must be no Demo button on the page (owner rule)")
        val full = cardsFullyShown()
        note("cards fully on the first screen: $full")
        check(full >= 2, "fewer than 2 whole cards on the first screen ($full)")
        check(sameShape(), "the cards are not all the same size, or not twice as tall as wide")
        check(seesText("12.1K"), "12,100 watching is not shown short (12.1K)")
        // admins: the demo lives are made once by themselves (the owner sees them without the demo tools)
        check(waitFor(5000) { called("demo_seed") }, "the admin's demo lives were not asked for (demo_seed)")
        // scrolling down: the same boxes go on, two by two
        scrollGrid(0.9f); pause(900)
        shot("L02_live_grid_more")
        check(sameShape(), "the cards further down are not the same size")
        scrollGrid(1.5f); pause(900)
        shot("L03_live_grid_end")
        check(views("Arjun Malik is live: ", true).any { it.contentDescription.toString().endsWith(", full") }, "the full live has no Full mark")
        scrollGrid(-20f); pause(500)

        // ── admins: /live?demo=1 opens the demo tools ──
        act { it.open("/live?demo=1") }
        pause(1500)
        shot("L04_demo_tools")
        check(seesText("Demo video lives"), "the demo tools still talk about audio rooms")
        back(); pause(600)
        act { it.open("/live") }; pause(900)

        // Leaderboard remains available by route, not by a trophy in the Live directory.
        act { it.open("/live/leaderboard") }; pause(1600)
        shot("L05_leaderboard")
        check(called("leaderboard"), "leaderboard not asked")
        back(); pause(900)

        // ═══════ inside a Video Lounge, as a viewer ═══════
        note("step: room as viewer")
        tap("Riya Sharma is live: ", true)
        pause(2800)
        shot("L10_room")
        check(called("join"), "join not sent")
        check(room() != null, "the room page did not open — on screen: ${onScreen()}")
        check(has("Riya Sharma, host"), "the host's big box is missing — on screen: ${onScreen()}")
        check(has("Rahul"), "Rahul's video seat is missing")
        check(has("Ananya, audio only"), "Ananya's audio-only seat is missing")
        check(seesText("Audio only"), "the audio-only box does not say Audio only")
        check(has("Empty seat: join"), "the empty seat (+ Join) is missing")
        check(has("Super Chat from Karan, 100 coins: ", true), "the pinned Super Chat is missing")
        check(has("Super Chat") && has("Gifts") && has("Send hearts"), "Super Chat / gifts / hearts missing")
        check(!has("Turn mic off") && !has("Turn camera off"), "a viewer sees the mic / camera buttons")
        check(waitFor(7000) { fake.count("state") > 0 }, "the room is not asked again (state)")

        // ── a chat line (2 coins) ──
        val before = fake.balance
        type("Chat message", "Superb 🔥"); pause(200)
        tap("Send message"); pause(1500)
        check(called("message"), "message not sent")
        check(fake.balance == before, "a chat line took coins (${before} → ${fake.balance}): chat is free")
        check(seesText("Superb 🔥"), "my message is not in the chat")
        tap("Send hearts"); pause(500)
        check(called("like"), "like not sent")
        shot("L11_chat_and_hearts")

        // ── an empty seat: ask the host, on audio only ──
        note("step: seat request")
        tap("Empty seat: join"); pause(1200)
        shot("L12_join_seat")
        check(seesText("6 coins / min") && seesText("4 coins / min"), "the seat prices are not shown (video 6, audio only 4 a minute)")
        check(seesText("Your coins: "), "the join sheet does not show my coins")
        tap("Audio only"); pause(300)
        shot("L13_join_seat_audio")
        tap("Send request"); pause(1600)
        check(fake.bodiesOf("wish").any { it.contains("\"media\":\"audio\"") && it.contains("\"on\":true") }, "the audio-only request was not sent")
        check(has("Your request is waiting for the host"), "the seat does not show Request sent — on screen: ${onScreen()}")
        check(seesText("Request sent") && seesText("Waiting…"), "no 'Request sent · Waiting…' in my seat box")
        shot("L14_request_sent")
        tap("Your request is waiting for the host"); pause(900)
        shot("L15_cancel_request")
        tap("Cancel my request"); pause(1400)
        check(fake.bodiesOf("wish").any { it.contains("\"on\":false") }, "cancel not sent")
        check(has("Empty seat: join"), "the seat did not become empty again after cancelling")

        // ── ask for a video seat; the host accepts → on video, 5 coins a minute ──
        tap("Empty seat: join"); pause(1000)
        tap("Video"); pause(200)
        tap("Send request"); pause(1300)
        check(fake.bodiesOf("wish").count { it.contains("\"media\":\"video\"") } >= 1, "the video request was not sent")
        val b2 = fake.balance
        fake.acceptMe("v1")
        check(waitFor(8000) { m { page()?.isCo() == true } }, "I am not on the seat after the host accepted")
        pause(1300)
        check(fake.balance == b2 - FakeLive.VIDEO_RATE, "the first video minute did not cost 5 coins (${b2} → ${fake.balance})")
        check(has("Turn mic off"), "no mic button on my seat — on screen: ${onScreen()}")
        check(has("Turn camera off"), "no camera button on my video seat")
        // (owner, 8 Dec 2026: no "N/min" on any seat box; a small seat box names me "You")
        check(seesText("You | "), "my seat box does not say You")
        shot("L16_on_video_seat")
        tap("Turn camera off"); pause(1300)
        check(fake.bodiesOf("camera").any { it.contains("\"off\":true") }, "camera off not sent")
        check(seesText("Camera off"), "my box does not say Camera off")
        shot("L17_camera_off")
        tap("Vikas"); pause(900)
        shot("L18_my_seat")
        tap("Leave seat"); pause(800)
        shot("L19_leave_seat")
        tap("Yes, leave the seat"); pause(1600)
        check(called("cohost_leave"), "cohost_leave not sent")
        check(waitFor(5000) { m { page()?.isCo() == false } }, "still on the seat after leaving")
        check(!has("Turn mic off") && !has("Turn mic on"), "the mic button still shows after leaving the seat")

        // ── an audio-only seat: my face stays hidden, 3 coins a minute ──
        tap("Empty seat: join"); pause(1000)
        tap("Audio only"); pause(200)
        tap("Send request"); pause(1300)
        val b3 = fake.balance
        fake.acceptMe("v1")
        check(waitFor(8000) { m { page()?.isCo() == true } }, "not on the audio seat after the host accepted")
        pause(1300)
        check(fake.balance == b3 - FakeLive.AUDIO_RATE, "the first audio minute did not cost 3 coins (${b3} → ${fake.balance})")
        check(has("Vikas, audio only"), "my box is not audio only — on screen: ${onScreen()}")
        check(has("Turn mic off"), "no mic button on my audio seat")
        check(!has("Turn camera off") && !has("Turn camera on"), "an audio-only seat shows the camera button")
        shot("L20_on_audio_seat")
        tap("Room menu"); pause(900)
        shot("L21_room_menu")
        tap("Leave seat"); pause(800)
        tap("Yes, leave the seat"); pause(1500)
        check(waitFor(5000) { m { page()?.isCo() == false } }, "still on the audio seat after leaving")

        // ── Super Chat: 10–500 coins, pinned above the chat ──
        note("step: super chat")
        tap("Super Chat"); pause(1200)
        shot("L22_super_chat")
        check(seesText("Pinned for 2:00"), "50 coins does not say pinned for 2 minutes")
        tap("100 coins"); pause(300)
        type("Super Chat message", "Aap dono ki jodi kamaal hai! 💜🔥"); pause(400)
        check(seesText("TIER 3"), "100 coins is not tier 3")
        check(seesText("Pinned for 10:00"), "100 coins does not pin for 10 minutes")
        shot("L23_super_chat_100")
        val b4 = fake.balance
        tap("Send Super Chat"); pause(2000)
        check(called("super_chat"), "super_chat not sent")
        check(fake.balance == b4 - 100, "the Super Chat did not cost 100 coins (${b4} → ${fake.balance})")
        check(waitFor(4000) { has("Super Chat from Vikas, 100 coins: ", true) }, "my Super Chat is not pinned on top — on screen: ${onScreen()}")
        shot("L24_super_chat_pinned")

        // ── gifts ──
        note("step: gifts")
        tap("Gifts"); pause(1200)
        shot("L25_gifts")
        tap("Teddy, 50 coins"); pause(200)
        tap("x5"); pause(300)
        check(seesText("Send Gift · 250 coins"), "the price on the send button is not 5 × 50 = 250")
        val b5 = fake.balance
        tap("Send Gift"); pause(900)
        shot("L26_gift_sent")
        pause(900)
        check(fake.balance == b5 - 250, "Teddy x5 did not cost 250 coins (${b5} → ${fake.balance})")

        // ── a guest on a seat · the host · the people watching ──
        tap("Rahul"); pause(1000)
        shot("L27_guest")
        check(has("Send a gift to Rahul"), "the guest's sheet has no gift")
        check(seesText("On a seat · video"), "the guest's sheet does not say On a seat · video")
        back(); pause(500)
        tap("Follow"); pause(1000)
        check(called("follow"), "follow not sent")
        check(has("Following"), "Follow did not turn into Following")
        tap("Host profile"); pause(1500)
        shot("L28_host_profile")
        back(); pause(500)
        val w = m { page()?.watching() ?: 0L }
        tap("$w watching"); pause(1400)
        check(called("users"), "users not asked")
        shot("L29_people")
        back(); pause(500)

        // ── leave → back to the Live page ──
        tap("Leave room"); pause(900)
        check(seesText("Do you want to exit?"), "leaving did not ask first")
        shot("L29b_exit_confirm")
        tap("Exit"); pause(1300)
        check(called("leave"), "leave not sent")
        var last = ""
        main { last = a.history.lastOrNull().orEmpty() }
        check(last.substringBefore('?') == "/live", "Leave room went to \"$last\" instead of the Live page")

        // ═══════ Shorts: swipe up / down to the next / previous live (owner, 8 Dec 2026) ═══════
        note("step: swipe")
        act { it.open("/live") }; pause(1400)
        val order = m { liveOrder(a.screen.home).filter { it.optString("id") != liveMine(a.screen.home)?.optString("id") && !it.optBoolean("full") }.map { it.optString("id") } }
        check(order.size >= 3, "not enough lives to swipe through: $order")
        if (order.size >= 3) {
            act { it.open("/live/${order[0]}") }; pause(2600)
            check(room()?.roomId == order[0], "the first live did not open")
            val leaves = fake.count("leave")
            swipeV(0.42f, 0.08f)                                   // up: the next live
            check(waitFor(5000) { m { page()?.roomId } == order[1] }, "swipe up did not open the next live (${order[1]}): on ${m { page()?.roomId }}")
            check(waitFor(3000) { fake.count("leave") > leaves }, "the live swiped away was not left")
            pause(2200)
            check(has("Super Chat") && has("Gifts"), "the next live is not drawn after the swipe — on screen: ${onScreen()}")
            shot("L12a_swiped_to_next")
            swipeWithShot(0.42f, 0.22f, 0.04f, "L12b_swiping_to_the_next")   // up again (a picture half way): the third
            check(waitFor(5000) { m { page()?.roomId } == order[2] }, "the second swipe up did not open the third live (${order[2]})")
            pause(2200)
            shot("L12c_the_next_live")
            swipeV(0.14f, 0.52f)                                   // down: back to the second
            check(waitFor(5000) { m { page()?.roomId } == order[1] }, "swipe down did not go back to the live before (${order[1]}): on ${m { page()?.roomId }}")
            pause(1500)
            swipeV(0.14f, 0.52f)                                   // down: the first
            check(waitFor(5000) { m { page()?.roomId } == order[0] }, "swipe down did not reach the first live")
            pause(1500)
            swipeV(0.14f, 0.52f)                                   // down from the first: it only gives a little
            pause(1400)
            check(m { page()?.roomId } == order[0], "a swipe down from the first live went somewhere")
            check(m { page()?.translationY ?: 1f } == 0f, "the first live did not settle back after the swipe down")
            swipeV(0.42f, 0.36f, ms = 400)                        // a small slow move is not a swipe
            pause(900)
            check(m { page()?.roomId } == order[0], "a small move changed the live")
            check(waitFor(5000) { fake.count("state") > 0 }, "the live after the swipes is not asked again")
            // Back after swiping: the exit question, then the Live page (not the lives swiped through)
            back(); pause(900)
            tap("Exit"); pause(1300)
            var lastPath = ""
            main { lastPath = a.history.lastOrNull().orEmpty() }
            check(lastPath.substringBefore('?') == "/live", "after the swipes Back went to \"$lastPath\" instead of the Live page")
        }

        // ═══════ a full live (the viewer cap): try again later ═══════
        note("step: full")
        act { it.open("/live/v7") }; pause(2400)
        shot("L30_room_full")
        check(seesText("This live is full"), "no 'This live is full'")
        check(has("Try again"), "no Try again on a full live")
        val j = fake.count("join")
        tap("Try again"); pause(2200)
        check(fake.count("join") > j, "Try again did not ask again")

        // ═══════ moved out while watching: the Live fund could not pay for more free watchers (owner, 7 Dec 2026) ═══════
        note("step: moved out")
        act { it.open("/live/v8") }; pause(2400)
        check(!seesText("This live is full"), "v8 was full at once")
        fake.moveOut("v8", true)
        var waited = 0
        while (waited < 14 && !seesText("This live is full")) { pause(1000); waited++ }
        shot("L30b_moved_out")
        check(seesText("This live is full"), "moved out: no 'This live is full' (waited $waited s)")
        check(seesText("Try again in a little while"), "moved out: no 'Try again in a little while'")
        check(has("Try again"), "moved out: no Try again")
        fake.moveOut("v8", false)
        val j2 = fake.count("join")
        tap("Try again"); pause(2600)
        check(fake.count("join") > j2, "moved out: Try again did not ask again")
        check(!seesText("This live is full"), "moved out: still full after Try again")
        shot("L30c_back_in")

        // ═══════ not enough coins for a seat ═══════
        note("step: no coins")
        fake.balance = 2
        act { it.open("/live/v3") }; pause(2600)
        tap("Empty seat: join"); pause(1100)
        tap("Send request"); pause(1400)
        check(seesText("You need 6 coins for a minute. You have 2."), "no 'You need 6 coins for a minute' message")
        shot("L31_no_coins_seat")
        tap("You need 6 coins", true); pause(1200)
        var outside = ""
        main { outside = a.outside.lastOrNull().orEmpty() }
        check(outside == "/wallet", "Top up did not open the Wallet (went to \"$outside\")")
        fake.balance = 1240

        // ═══════ a full lounge: the host and all 6 seats (owner, 8 Dec 2026: "होस्ट के अलावा 6") ═══════
        note("step: six seats")
        act { it.open("/live/v2") }; pause(2800)
        shot("L10b_six_seats")
        check(has("Pooja Mehta, host"), "the host's big box is missing in a full lounge — on screen: ${onScreen()}")
        for (n in listOf("Dev", "Tara", "Arjun", "Rohan")) check(has(n), "$n's seat is missing in a full lounge")
        check(has("Kabir, audio only") && has("Nisha, audio only"), "the audio-only seats are missing in a full lounge")
        check(!has("Empty seat: join"), "a full lounge shows an empty seat")

        // ═══════ ended / can't open ═══════
        act { it.open("/live/ended1") }; pause(2000)
        shot("L32_ended")
        act { it.open("/live/gone1") }; pause(2000)
        check(seesText("Can't open this room"), "no 'Can't open this room'")

        // ═══════ the host: Go Live → my Video Lounge → requests → the big box → End ═══════
        note("step: host")
        act { it.open("/live") }; pause(1800)
        tap("Go Live"); pause(1100)
        val video = views("Live Video").singleOrNull()
        val audio = views("Audio").singleOrNull()
        val singing = views("Singing").lastOrNull()
        check(video != null && audio != null && singing != null, "Create choices are missing")
        if (video != null && audio != null && singing != null) check(m {
            video.parent === audio.parent && audio.parent === singing.parent &&
                video.top < audio.top && audio.top < singing.top && audio.isEnabled
        }, "Create choices must be Video, Audio, Singing in order")
        check(!called("go_live"), "Opening the Create sheet started a live")
        shot("L06_create_live")
        tap("Live Video"); pause(850)
        check(has("Choose thumbnail") && !has("Room name"), "Thumbnail step should precede the room form")
        shot("L07_live_thumbnail")
        val sample = inst.targetContext.assets.open("truefind/avatars/Sneha.png").use { it.readBytes() }
        act { it.nextPickedPhoto = sample }
        tap("Choose thumbnail"); pause(1000)
        check(has("Live thumbnail preview") && has("Continue with thumbnail"), "Chosen image preview is missing")
        check(!called("go_live"), "Selecting a thumbnail started a live")
        shot("L08_live_thumbnail_chosen")
        tap("Use profile photo"); pause(1000)
        check(has("Room name"), "Normal Live setup did not follow the thumbnail choice")
        shot("L40_go_live")
        check(seesText("Video Lounge"), "Go Live does not start a Video Lounge")
        type("Room name", "Vikas ki Mehfil")
        tap("Start Live"); pause(3000)
        check(called("go_live"), "go_live not sent")
        check(fake.bodiesOf("go_live").any { it.contains("\"mode\":\"video\"") }, "Go Live did not ask for a video room")
        check(room()?.isHost() == true, "not in my own room as the host — on screen: ${onScreen()}")
        check(has("Join requests: 2"), "the host's Requests button (2) is missing — on screen: ${onScreen()}")
        check(!has("Super Chat") && !has("Send hearts") && !has("Gifts"), "the host sees Super Chat / hearts / gifts")
        type("Chat message", "Welcome sabko 🙏"); pause(200)
        tap("Send message"); pause(1400)
        check(fake.bodiesOf("message").any { it.contains("Welcome sabko") }, "host message not sent")
        shot("L41_host_room")
        tap("Join requests: 2"); pause(1000)
        shot("L42_requests")
        check(seesText("Audio only · 4 coins/min"), "the audio-only request does not show its price")
        tap("Accept Priya"); pause(1700)
        check(called("seat_accept"), "seat_accept not sent")
        back(); pause(600)
        check(waitFor(5000) { has("Priya") }, "Priya is not on a seat after Accept")
        shot("L43_after_accept")
        tap("Priya"); pause(1000)
        shot("L44_guest_controls")
        check(has("Show in the big box"), "the host cannot put a guest in the big box")
        tap("Show in the big box"); pause(1600)
        check(fake.bodiesOf("spotlight").any { it.contains("u_Priya") }, "spotlight not sent")
        check(m { page()?.spotlightId() } == "u_Priya", "Priya is not in the big box")
        shot("L45_big_box")
        tap("Join requests: 1"); pause(1000)
        tap("Decline Sahil"); pause(1400)
        check(called("seat_reject"), "seat_reject not sent")
        back(); pause(600)
        // the phone's Back asks first; Keep Live stays
        back(); pause(900)
        shot("L46_end_confirm")
        tap("Keep Live"); pause(600)
        check(room() != null, "Keep Live left the room")
        back(); pause(700)
        tap("End Live"); pause(1700)
        check(called("end"), "end not sent")

        // ═══════ the video engine: Cloudflare only (owner, 8 Dec 2026 — Agora is out of Live) ═══════
        note("step: video engine")
        act { it.open("/live/voice1") }
        val on = waitFor(9000) { m { page()?.voiceOn == true } }
        note("voice1: voiceOn=${m { page()?.voiceOn }} on=$on engine=${m { page()?.video?.engineNow }}")
        val one = try {
            val f = io.agora.rtc2.RtcEngine::class.java.getDeclaredField("mInstance"); f.isAccessible = true; f.get(null) != null
        } catch (t: Throwable) { note("mInstance: ${t.javaClass.simpleName} ${t.message}"); false }
        note("Agora engine made: $one")
        check(on && m { page()?.video?.engineNow } == "cf", "the live video did not start on Cloudflare")
        check(!one, "Live made an Agora engine (Live is Cloudflare only since 8 Dec 2026)")
        check(!fake.log().contains("liveRoomToken"), "Live still asked for an Agora pass (liveRoomToken)")
        pause(1200)
        shot("L50_video_engine")
        act { it.open("/live") }; pause(1200)

        note("step: audio live")
        tap("Go Live"); pause(800)
        tap("Audio"); pause(850)
        check(has("Choose thumbnail") && !has("Room name"), "Audio Live skipped the first thumbnail step")
        tap("Use profile photo"); pause(900)
        check(seesText("Microphone only"), "Audio setup did not disclose camera-free behavior")
        type("Room name", "Audio Live Test")
        val cameraAsks = a.cameraAsked
        tap("Start Live"); pause(2800)
        check(fake.bodiesOf("go_live").any { it.contains("\"audio_only\":true") }, "Audio setup did not start a mic-only Cloudflare room")
        check(m { page()?.audioOnlyRoom() == true && page()?.mySeatMedia() == "audio" }, "Host is not on a microphone-only stage")
        check(!has("Turn camera on") && !has("Turn camera off") && a.cameraAsked == cameraAsks,
            "Audio room showed a camera or asked for camera permission")
        shot("L51_audio_live")
        note("calls: ${fake.log().groupingBy { it }.eachCount()}")
        assertTrue("Problems:\n" + problems.joinToString("\n"), problems.isEmpty())
    }
}
