package app.truefind.android

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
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
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * The owner's white ring round the photo on Home's Online and #New cards (3 Dec 2026: his screenshot, "एग्जैक्ट ऐसे
 * ही प्रोफाइल का सर्कल … वाइट सा", round, no doodles on it).
 *
 * Checks, each a different way: the ring is pure white all the way round (24 points, read from the screen = what the
 * GPU drew), no doodle shows through it, its width is the 3 of the design, the photo starts right inside it, the soft
 * shadow sits just outside, the green Online dot is still there, both card kinds (Online, #New, offline #New), several
 * phone sizes (zoom .85 / 1 / 1.25), the GPU layer and the software layer, scrolling the row, hide/show, taken off
 * and put back, dark mode, the app going to the background and back. Pictures: /data/local/tmp/tf-shots (names "R").
 */
@RunWith(AndroidJUnit4::class)
class OnlineRingTest {
    private lateinit var a: LiveTestActivity
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val problems = ArrayList<String>()
    private val passed = ArrayList<String>()
    private val dir = "/data/local/tmp/tf-shots"
    private var m = Zm(1f)
    private lateinit var host: FrameLayout
    private lateinit var row: HorizontalScrollView
    private val cards = ArrayList<View>()

    @Before fun start() {
        shell("mkdir -p $dir")
        val ready = CountDownLatch(1)
        LiveTestActivity.resumed = ready
        inst.targetContext.startActivity(Intent(inst.targetContext, LiveTestActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        assertTrue("the test screen did not open", ready.await(60, TimeUnit.SECONDS))
        a = LiveTestActivity.last!!
        main { build() }
        pause(900)
    }
    @After fun end() { main { a.finish() }; Thread.sleep(600) }

    /** a row of cards as Home shows it: Online (voice), Online (video), #New online, #New offline */
    private fun build() {
        val root = a.findViewById<ViewGroup>(android.R.id.content)
        if (::host.isInitialized) (host.parent as? ViewGroup)?.removeView(host)
        host = FrameLayout(a).apply { setBackgroundColor(Color.WHITE); elevation = 1000f }
        root.addView(host, FrameLayout.LayoutParams(-1, -1))
        row = HorizontalScrollView(a).apply { clipChildren = false; isHorizontalScrollBarEnabled = false }
        val line = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; clipChildren = false; setPadding(m.pi(17f), m.pi(10f), m.pi(17f), m.pi(20f)) }
        cards.clear()
        val faces = listOf("home/faces/g00.jpg", "home/faces/g01.jpg", "home/faces/b00.jpg", "home/faces/g02.jpg")
        cards.add(HD.onlineCard(a, m, "Anvi", faces[0], false, {}, {}))
        cards.add(HD.onlineCard(a, m, "Simran", faces[1], true, {}, {}))
        cards.add(HD.newCard(a, m, "Rohit", faces[2], true, {}, {}))
        cards.add(HD.newCard(a, m, "Kavya", faces[3], false, {}, {}))
        for ((i, c) in cards.withIndex()) line.addView(c, LinearLayout.LayoutParams(m.pi(150f), -2).apply { if (i > 0) leftMargin = m.pi(12f) })
        row.addView(line)
        host.addView(row, FrameLayout.LayoutParams(-1, -2).apply { topMargin = m.pi(120f) })
    }

    @Test fun ring() {
        shot("R01-cards")
        var n = 0
        fun all(what: String) {
            for (i in 0 until 2) {    // the two cards fully on screen
                check(++n, "$what — card ${i + 1}: white ring all round, no doodle in it") { ringWhite(i) }
            }
        }
        all("first look")
        check(++n, "ring width ≈ 3 (white band, then the photo)") { ringWidthOk(0) }
        check(++n, "photo starts right inside the ring (not white there)") { photoInside(0) }
        check(++n, "soft shadow just outside the ring, below it (a little darker than the doodle top)") { shadowBelow(0) }
        check(++n, "green Online dot still there") { greenDot(0) }
        check(++n, "#New card (online) has the same white ring") { ringWhite(2, needVisible = true) }
        check(++n, "#New card (offline) has the same white ring") { ringWhite(3, needVisible = true) }

        // ── different ways ──
        main { row.scrollTo(m.pi(300f), 0) }; pause(500); main { row.scrollTo(0, 0) }; pause(500)
        all("after scrolling the row")
        main { host.visibility = View.GONE }; pause(300); main { host.visibility = View.VISIBLE }; pause(600)
        all("after hide / show")
        main { val p = host.parent as ViewGroup; p.removeView(host); p.addView(host, FrameLayout.LayoutParams(-1, -1)) }; pause(800)
        all("after off the screen and back")
        main { cards.forEach { it.setLayerType(View.LAYER_TYPE_HARDWARE, null) } }; pause(500)
        all("drawn through a GPU layer")
        main { cards.forEach { it.setLayerType(View.LAYER_TYPE_SOFTWARE, null) } }; pause(500)
        all("drawn without the GPU")
        main { cards.forEach { it.setLayerType(View.LAYER_TYPE_NONE, null) } }; pause(300)
        for (z in listOf(.85f, 1.25f)) {
            m = Zm(z); main { build() }; pause(900)
            shot("R02-zoom-$z")
            all("phone size zoom $z")
            check(++n, "zoom $z: ring width ≈ 3") { ringWidthOk(0) }
        }
        m = Zm(1f); main { build() }; pause(900)
        shell("cmd uimode night yes"); pause(3000); ensure()
        shot("R03-dark-mode")
        all("phone dark mode on")
        shell("cmd uimode night no"); pause(3000); ensure()
        shell("input keyevent 3"); pause(1500)
        val ready = CountDownLatch(1); LiveTestActivity.resumed = ready
        inst.targetContext.startActivity(Intent(inst.targetContext, LiveTestActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
        ready.await(20, TimeUnit.SECONDS); pause(1200); ensure()
        all("app to the background and back")
        shot("R04-end")

        Log.i("TFTEST", "OnlineRing: ${passed.size} of $n passed")
        if (problems.isNotEmpty()) Log.i("TFTEST", "Problems:\n" + problems.joinToString("\n"))
        assertTrue("Problems:\n" + problems.joinToString("\n"), problems.isEmpty())
    }

    private fun ensure() {
        val now = LiveTestActivity.last
        var attached = false
        main { attached = ::host.isInitialized && host.isAttachedToWindow && now === a }
        if (!attached && now != null) { a = now; main { build() }; pause(1200) }
    }

    // ── the photo circle of card [i], measured on the screen ──
    /** centre (cx, cy) and outer radius of the 86 circle, in screen px (card top: 112 high, circle 14 down, centred) */
    private fun circle(i: Int): FloatArray {
        val loc = IntArray(2); var w = 0
        main { cards[i].getLocationInWindow(loc); w = cards[i].width }
        val e = max(1, Ui.dpi(1f)).toFloat()   // the card's 1 px edge before the inside
        return floatArrayOf(loc[0] + w / 2f, loc[1] + e + m.px(14f) + m.px(43f), m.px(43f))
    }
    private fun ringWhite(i: Int, needVisible: Boolean = false): Boolean {
        val (cx, cy, r) = circle(i).let { Triple(it[0], it[1], it[2]) }
        var sw = 0; main { sw = a.window.decorView.width }
        if (needVisible && (cx + r > sw || cx - r < 0)) { main { row.scrollTo((cx - sw / 2f).toInt().coerceAtLeast(0), 0) }; pause(500); return ringWhite(i, false).also { main { row.scrollTo(0, 0) }; pause(400) } }
        val screen = screenFull()
        val mid = r - m.px(HD.RING) / 2f      // the middle of the 3 wide band
        var bad = 0; var worst = Color.WHITE
        for (k in 0 until 24) {
            val t = Math.PI * 2 * k / 24
            val x = (cx + mid * cos(t)).toInt(); val y = (cy + mid * sin(t)).toInt()
            if (x !in 0 until screen.width || y !in 0 until screen.height) continue
            val c = screen.getPixel(x, y)
            if (Color.red(c) < 238 || Color.green(c) < 238 || Color.blue(c) < 238) { bad++; worst = c }
        }
        if (bad > 0) note("  card ${i + 1}: $bad of 24 ring points not white, e.g. #%06X".format(worst and 0xFFFFFF))
        return bad == 0
    }
    /** walking in from outside to the centre on 8 lines: the white band is about 3 wide (2–4.5 allowing for smoothing) */
    private fun ringWidthOk(i: Int): Boolean {
        val (cx, cy, r) = circle(i).let { Triple(it[0], it[1], it[2]) }
        val screen = screenFull()
        val widths = ArrayList<Float>()
        for (k in 0 until 8) {
            val t = Math.PI * 2 * k / 8 + .2
            var run = 0
            var d = r - 0.5f
            while (d > r - m.px(8f)) {
                val c = screen.getPixel((cx + d * cos(t)).toInt(), (cy + d * sin(t)).toInt())
                if (Color.red(c) >= 238 && Color.green(c) >= 238 && Color.blue(c) >= 238) run++ else if (run > 0) break
                d -= 1f
            }
            widths.add(run / m.z / Ui.dp(1f))
        }
        note("  ring widths (design units): " + widths.joinToString { "%.1f".format(it) })
        return widths.count { it in 2f..4.5f } >= 6
    }
    private fun photoInside(i: Int): Boolean {
        val (cx, cy, r) = circle(i).let { Triple(it[0], it[1], it[2]) }
        val screen = screenFull()
        // just inside the ring, lower half (the face's clothes / shoulders: coloured)
        val d = r - m.px(HD.RING) - m.px(4f)
        val c = screen.getPixel(cx.toInt(), (cy + d).toInt())
        note("  inside the ring: #%06X".format(c and 0xFFFFFF))
        return !(Color.red(c) > 240 && Color.green(c) > 240 && Color.blue(c) > 240)
    }
    private fun shadowBelow(i: Int): Boolean {
        val (cx, cy, r) = circle(i).let { Triple(it[0], it[1], it[2]) }
        val screen = screenFull()
        fun l(c: Int) = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
        // average a small patch just below the ring vs. one far left in the doodle top
        fun patch(x0: Float, y0: Float): Int { var s = 0; var k = 0; for (dx in -3..3) for (dy in -1..1) { s += l(screen.getPixel((x0 + dx).toInt(), (y0 + dy).toInt())); k++ }; return s / k }
        val below = patch(cx, cy + r + m.px(3f))
        val away = patch(cx - r - m.px(18f), cy - r + m.px(6f))
        note("  shadow: below $below, doodle top $away")
        return below < away - 2 || below < 248
    }
    private fun greenDot(i: Int): Boolean {
        val loc = IntArray(2); var w = 0
        main { cards[i].getLocationInWindow(loc); w = cards[i].width }
        val screen = screenFull()
        val x = loc[0] + w - m.px(15f) - m.px(6.5f); val y = loc[1] + m.px(15f) + m.px(6.5f)
        val c = screen.getPixel(x.toInt(), y.toInt())
        return Color.green(c) > 150 && Color.green(c) > Color.red(c) + 50
    }

    // ── helpers ──
    private fun check(n: Int, what: String, f: () -> Boolean) {
        val ok = try { f() } catch (e: Throwable) { note("check $n threw $e"); false }
        val line = "${if (ok) "PASS" else "FAIL"} $n. $what"
        note(line); if (ok) passed.add(line) else problems.add(line)
    }
    private fun note(s: String) = Log.i("TFTEST", s)
    private fun main(f: () -> Unit) = inst.runOnMainSync { f() }
    private fun pause(ms: Long) { Thread.sleep(ms); inst.waitForIdleSync() }
    private fun shell(cmd: String) { try { inst.uiAutomation.executeShellCommand(cmd).close() } catch (_: Exception) {}; Thread.sleep(150) }
    private fun shot(name: String) {
        pause(300)
        val b = screenFull()
        try { FileOutputStream(File(a.filesDir, "$name.png")).use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } catch (_: Exception) {}
        shell("screencap -p $dir/$name.png")
    }
    private fun screenFull(): Bitmap {
        var w = 0; var h = 0; main { w = a.window.decorView.width; h = a.window.decorView.height }
        val out = Bitmap.createBitmap(max(1, w), max(1, h), Bitmap.Config.ARGB_8888)
        val done = CountDownLatch(1)
        main { PixelCopy.request(a.window, out, { done.countDown() }, Handler(Looper.getMainLooper())) }
        done.await(5, TimeUnit.SECONDS); return out
    }
    @Suppress("unused") private fun crop(b: Bitmap, r: Rect) = Bitmap.createBitmap(b, max(0, r.left), max(0, r.top), min(b.width, r.right) - max(0, r.left), min(b.height, r.bottom) - max(0, r.top))
}
