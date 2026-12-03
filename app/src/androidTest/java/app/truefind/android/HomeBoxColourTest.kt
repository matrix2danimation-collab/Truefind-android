package app.truefind.android

import android.content.ComponentCallbacks2
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import app.truefind.android.login.CssBox
import app.truefind.android.login.Sh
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
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * The owner's Home boxes going white (3 Dec 2026): "Invite & Earn" and "Reconnect" look right at first, then turn
 * (almost) white while the app stays open. Cause: HD.BoxBg used one paint for the gradient and the soft circle;
 * the circle's colour set the paint's see-through level, so every drawing after the first was faded.
 *
 * 40 checks, each a different way in: the box picture alone (the old one must show the fault, the new one never),
 * the real slider on the screen read back from the screen itself (PixelCopy, the phone's real GPU drawing),
 * sliding, auto-sliding for a minute, data refresh, hide/show, off and on the screen, size changes, scrolling,
 * fades, layers, memory trimming, the app going to the background and back, the forced-dark-mode setting, and the
 * look itself (contrast of the words, the bolt, the chat mark, no light circle). Problems are collected and shown
 * together; pictures go to /data/local/tmp/tf-shots (names start with "H").
 */
@RunWith(AndroidJUnit4::class)
class HomeBoxColourTest {
    private lateinit var a: LiveTestActivity
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val problems = ArrayList<String>()
    private val passed = ArrayList<String>()
    private val dir = "/data/local/tmp/tf-shots"
    private val m = Zm(1f)
    private lateinit var host: FrameLayout
    private lateinit var scroll: ScrollView
    private lateinit var holder: FrameLayout
    private lateinit var slider: HD.Slider

    private val SHARE = arrayOf("#7C3AED", "#8B5CF6", "#A855F7")
    private val RECON = arrayOf("#1F1147", "#2E1065", "#3B1478")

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

    /** puts the Home boxes (in their white holder, in a scrolling page) on the test screen */
    private fun build() {
            val root = a.findViewById<ViewGroup>(android.R.id.content)
            host = FrameLayout(a).apply { setBackgroundColor(Color.WHITE); elevation = 1000f }
            root.addView(host, FrameLayout.LayoutParams(-1, -1))
            scroll = ScrollView(a)
            val col = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
            holder = FrameLayout(a).apply {
                background = CssBox(Color.WHITE, 26f, shadows = listOf(Sh(0f, 6f, 18f, 0f, Color.argb(26, 80, 50, 160))))
                clipChildren = false
            }
            slider = HD.Slider(a, m)
            holder.addView(slider, FrameLayout.LayoutParams(-1, -1))
            col.addView(View(a), LinearLayout.LayoutParams(-1, m.pi(120f)))
            col.addView(holder, LinearLayout.LayoutParams(-1, m.pi(176f)).apply { leftMargin = m.pi(17f); rightMargin = m.pi(17f) })
            col.addView(slider.dots, LinearLayout.LayoutParams(-1, m.pi(7f)).apply { topMargin = m.pi(9f) })
            col.addView(View(a), LinearLayout.LayoutParams(-1, m.pi(1600f)))
            scroll.addView(col)
            host.addView(scroll, FrameLayout.LayoutParams(-1, -1))
            slider.setPages(listOf(sharePage(), reconnectPage()))
    }

    /** the test screen was made again by the phone (dark mode switch, back from the background): build again */
    private fun ensure() {
        val now = LiveTestActivity.last
        var attached = false
        main { attached = ::holder.isInitialized && holder.isAttachedToWindow && now === a }
        if (!attached && now != null) { a = now; main { build() }; pause(1200) }
    }

    @After fun end() { main { a.finish() }; Thread.sleep(600) }

    // ───────────────────────── the 40 checks ─────────────────────────
    @Test fun all40() {
        // ── A. the box picture alone, drawn into a picture in memory ──
        check(1, "old box picture shows the fault (2nd drawing faded) — proves the cause") {
            val d = OldBoxBg(RECON.map { Color.parseColor(it) }.toIntArray(), Color.TRANSPARENT)
            val first = drawOnce(d); val second = drawAgain(d)
            lum(first) < 80 && lum(second) > 200
        }
        check(2, "new box: first drawing dark") { lum(drawOnce(newRecon())) < 80 }
        check(3, "new box: second drawing same as first") { val d = newRecon(); same(drawOnce(d), drawAgain(d)) }
        check(4, "new box: 500 drawings in a row stay the same") { val d = newRecon(); val f = drawOnce(d); (1..500).all { same(f, drawAgain(d)) } }
        check(5, "Invite & Earn box stays purple for 50 drawings") { val d = newShare(); (1..50).all { purple(drawAgain(d)) } }
        check(6, "new size between drawings (10 sizes)") { val d = newRecon(); listOf(100, 300, 50, 720, 400, 900, 120, 640, 333, 500).all { w -> d.setBounds(0, 0, w, w / 2); lum(px(d, w, w / 2)) < 80 } }
        check(7, "phone asks the picture to be see-through (setAlpha 0)") { val d = newRecon(); d.alpha = 0; lum(drawAgain(d)) < 80 }
        check(8, "phone gives a colour filter") { val d = newRecon(); d.colorFilter = android.graphics.PorterDuffColorFilter(Color.WHITE, android.graphics.PorterDuff.Mode.SRC_ATOP); lum(drawAgain(d)) < 80 }
        check(9, "soft circle colour (none / 11% / solid) never changes the gradient") {
            listOf(Color.TRANSPARENT, Color.argb(28, 255, 255, 255), Color.WHITE).all { b ->
                val d = HD.BoxBg(RECON.map { Color.parseColor(it) }.toIntArray(), b); drawOnce(d); lum(px(d, 400, 200, .1f, .9f)) < 80 }
        }
        check(10, "two boxes drawn in turns (A B A B …)") { val r = newRecon(); val s = newShare(); (1..40).all { lum(drawAgain(r)) < 80 && purple(drawAgain(s)) } }
        check(11, "1×1 size then normal size") { val d = newRecon(); d.setBounds(0, 0, 1, 1); px(d, 1, 1); d.setBounds(0, 0, 400, 200); lum(px(d, 400, 200)) < 80 }
        check(12, "empty size (0×0) does not break the next drawing") { val d = newRecon(); d.setBounds(0, 0, 0, 0); Canvas(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)).also { d.draw(it) }; d.setBounds(0, 0, 400, 200); lum(px(d, 400, 200)) < 80 }

        // ── B. the real slider on the screen, read back from the screen (the GPU's own drawing) ──
        shot("H01-first")
        check(13, "first frame: the box on screen has its colour (auto-slide may already be on Reconnect)") { okWhicheverShown() }
        check(14, "30 redraws (invalidate) in a row") { repeat(30) { main { slider.invalidate(); slider.getChildAt(0).invalidate(); slider.getChildAt(1).invalidate() }; pause(30) }; okWhicheverShown() }
        check(15, "slide to Reconnect") { main { slider.go(1) }; pause(900); lum(screenAt(1)) < 80 }
        shot("H02-reconnect")
        check(16, "slide back to Invite & Earn") { main { slider.go(0) }; pause(900); purple(screenAt(0)) }
        check(17, "20 quick slides back and forth") { repeat(20) { i -> main { slider.go(i % 2) }; pause(60) }; main { slider.go(1) }; pause(900); lum(screenAt(1)) < 80 }
        check(18, "auto-slide (8 s, 2 automatic moves)") { pause(8000); okWhicheverShown() }
        check(19, "data refresh: Invite & Earn box swapped for a new one") { main { slider.replace(0, sharePage()); slider.go(0) }; pause(900); purple(screenAt(0)) }
        check(20, "data refresh: Reconnect box swapped") { main { slider.replace(1, reconnectPage()); slider.go(1) }; pause(900); lum(screenAt(1)) < 80 }
        check(21, "hidden then shown again") { main { holder.visibility = View.GONE }; pause(300); main { holder.visibility = View.VISIBLE }; pause(600); okWhicheverShown() }
        check(22, "taken off the screen and put back") { main { (holder.parent as ViewGroup).let { p -> val i = p.indexOfChild(holder); val lp = holder.layoutParams; p.removeView(holder); p.addView(holder, i, lp) } }; pause(900); okWhicheverShown() }
        check(23, "box height changes 176 → 220 → 176") { listOf(220f, 176f).forEach { h -> main { holder.layoutParams = holder.layoutParams.apply { height = m.pi(h) } }; pause(400) }; okWhicheverShown() }
        check(24, "page scrolled down and up 20 times") { repeat(20) { i -> main { scroll.scrollTo(0, if (i % 2 == 0) 300 else 0) }; pause(40) }; main { scroll.scrollTo(0, 0) }; pause(500); okWhicheverShown() }
        check(25, "page fade (as when pages change) 0 → 1") { main { host.alpha = 0f; host.animate().alpha(1f).setDuration(400).start() }; pause(900); okWhicheverShown() }
        check(26, "drawn through a GPU layer, then without") { main { slider.setLayerType(View.LAYER_TYPE_HARDWARE, null) }; pause(400); val x = okWhicheverShown(); main { slider.setLayerType(View.LAYER_TYPE_NONE, null) }; pause(400); x && okWhicheverShown() }
        check(27, "drawn without the GPU (software layer)") { main { slider.setLayerType(View.LAYER_TYPE_SOFTWARE, null) }; pause(400); val x = okWhicheverShown(); main { slider.setLayerType(View.LAYER_TYPE_NONE, null) }; pause(300); x }
        check(28, "phone short of memory (trim memory)") { main { a.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL); a.window.decorView.invalidate() }; pause(600); okWhicheverShown() }
        check(29, "app to the background and back") {
            shell("input keyevent 3"); pause(1500)
            val ready = CountDownLatch(1); LiveTestActivity.resumed = ready
            inst.targetContext.startActivity(Intent(inst.targetContext, LiveTestActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
            ready.await(20, TimeUnit.SECONDS); pause(1200); ensure(); okWhicheverShown()
        }
        check(30, "screen turned off and on") { shell("input keyevent 26"); pause(1200); shell("input keyevent 26"); pause(600); shell("wm dismiss-keyguard"); pause(1200); ensure(); okWhicheverShown() }
        check(31, "one minute of auto-sliding, checked at every slide") {
            var bad = 0
            repeat(17) { pause(3500); if (!okWhicheverShown()) bad++ }
            note("minute: $bad bad of 17"); bad == 0
        }
        shot("H03-after-a-minute")
        check(32, "the dots follow the boxes (2 dots)") { slider.dots.childCount == 2 }

        // ── C. forced dark mode (MIUI) ──
        check(33, "app theme says: no forced dark mode") {
            val t = a.theme.obtainStyledAttributes(intArrayOf(android.R.attr.forceDarkAllowed)); val v = t.getBoolean(0, true); t.recycle(); !v
        }
        check(34, "phone's dark mode on: boxes keep their colours") {
            shell("cmd uimode night yes"); pause(3000); ensure()
            val ok = okWhicheverShown(); shot("H05-dark-mode")
            shell("cmd uimode night no"); pause(3000); ensure(); ok
        }

        // ── D. the look itself (Reconnect on screen) ──
        main { slider.go(1) }; pause(1000)
        shot("H04-look")
        val r = screenRect(); val box = box(r)
        check(35, "white title readable: contrast ≥ 4.5 against the box") { contrast(Color.WHITE, avg(box, .76f, .3f, 6)) >= 4.5 }
        check(36, "mint RECONNECT word readable: contrast ≥ 3") { contrast(Color.parseColor("#B9F7CF"), avg(box, .62f, .13f, 6)) >= 3.0 }
        check(37, "green button really green") { val c = avg(box, .5f, .87f, 6); Color.green(c) > 200 && Color.red(c) < 120 }
        check(38, "neon bolt picture is drawn (green at the bolt)") {
            (0 until 40).any { i -> val c = box.getPixel((box.width * (.80f + (i % 8) * .02f)).toInt(), (box.height * (.30f + (i / 8) * .06f)).toInt()); Color.green(c) > 150 && Color.green(c) > Color.red(c) + 60 }
        }
        check(39, "no light circle behind the bolt (top-right as dark as the middle)") { lum(avg(box, .93f, .08f, 6)) < 80 && abs(lum(avg(box, .93f, .08f, 6)) - lum(avg(box, .62f, .08f, 6))) < 25 }
        check(40, "chat mark before RECONNECT is drawn (mint pixels at its place)") {
            var hit = 0
            for (x in 0 until m.pi(15f)) for (y in 0 until m.pi(15f)) {
                val c = box.getPixel(m.pi(16f) + x, m.pi(16f) + y); if (Color.green(c) > 180 && Color.red(c) > 120) hit++
            }
            hit > 6
        }

        Log.i("TFTEST", "HomeBoxColour: ${passed.size} of 40 passed")
        if (problems.isNotEmpty()) Log.i("TFTEST", "Problems:\n" + problems.joinToString("\n"))
        assertTrue("Problems:\n" + problems.joinToString("\n"), problems.isEmpty())
    }

    // ───────────────────────── the boxes, built as Home builds them ─────────────────────────
    private fun boxView(cols: Array<String>, blob: Int) = FrameLayout(a).apply {
        background = HD.BoxBg(cols.map { Ui.c(it) }.toIntArray(), blob)
        setPadding(m.pi(16f), m.pi(16f), m.pi(16f), m.pi(14f)); clipChildren = false
    }
    private fun sharePage(): View {
        val b = boxView(SHARE, Color.argb(28, 255, 255, 255))
        val col = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        col.addView(HD.boxLabel(a, m, "INVITE & EARN", "#EDE9FE"))
        col.addView(HD.tx(a, m, "Share with your friends", 21f, Color.WHITE, 900), LinearLayout.LayoutParams(-2, -2).apply { topMargin = m.pi(10f) })
        b.addView(col, FrameLayout.LayoutParams(-1, -2))
        b.addView(HD.boxButton(a, m, "Share", Color.WHITE, Ui.c("#6D28D9")) { }, FrameLayout.LayoutParams(-1, m.pi(40f), Gravity.BOTTOM))
        return b
    }
    private fun reconnectPage(): View {
        val b = boxView(RECON, Color.TRANSPARENT)
        val col = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        col.addView(HD.boxLabel(a, m, "RECONNECT", "#b9f7cf", HD.RECONNECT_MARK))
        val row = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val words = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        words.addView(HD.tx(a, m, "Missed someone?", 22f, Color.WHITE, 900))
        words.addView(HD.tx(a, m, "Chat & call back anyone you talked to", 13f, Ui.c("#C4B5FD"), 700), LinearLayout.LayoutParams(-2, -2).apply { topMargin = m.pi(3f) })
        row.addView(words, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(RcBolt.view(a, 60f), LinearLayout.LayoutParams(m.pi(60f * RcBolt.ASPECT), m.pi(60f)).apply { leftMargin = m.pi(12f) })
        col.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = m.pi(10f) })
        b.addView(col, FrameLayout.LayoutParams(-1, -2))
        b.addView(HD.boxButton(a, m, "Plans from ₹19", Ui.c("#39FF78"), Ui.c("#052E16")) { }, FrameLayout.LayoutParams(-1, m.pi(40f), Gravity.BOTTOM))
        return b
    }
    private fun newRecon() = HD.BoxBg(RECON.map { Color.parseColor(it) }.toIntArray(), Color.TRANSPARENT).apply { setBounds(0, 0, 400, 200) }
    private fun newShare() = HD.BoxBg(SHARE.map { Color.parseColor(it) }.toIntArray(), Color.argb(28, 255, 255, 255)).apply { setBounds(0, 0, 400, 200) }

    /** the box picture exactly as it was before the fix (one paint for both) */
    private class OldBoxBg(private val cols: IntArray, private val blob: Int) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun draw(c: Canvas) {
            val b = bounds; val w = b.width().toFloat(); val h = b.height().toFloat()
            if (w <= 0f || h <= 0f) return
            val dx = 0.342f; val dy = 0.94f
            val half = (abs(w * dx) + abs(h * dy)) / 2f
            val cx = b.left + w / 2f; val cy = b.top + h / 2f
            p.shader = LinearGradient(cx - dx * half, cy - dy * half, cx + dx * half, cy + dy * half, cols, floatArrayOf(0f, .6f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(b, p); p.shader = null
            p.color = blob
            val r = Ui.dp(75f) * (w / Ui.dp(356f)).coerceIn(.8f, 1.3f)
            c.drawCircle(b.right + Ui.dp(30f) - r, b.top - Ui.dp(40f) + r, r, p)
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    }

    // ───────────────────────── reading colours ─────────────────────────
    /** one drawing of [d] at 400×200 on white; the colour at the box's empty top-middle */
    private fun drawOnce(d: Drawable): Int { d.setBounds(0, 0, 400, 200); return px(d, 400, 200) }
    private fun drawAgain(d: Drawable): Int = px(d, d.bounds.width(), d.bounds.height())
    private fun px(d: Drawable, w: Int, h: Int, fx: Float = .62f, fy: Float = .06f): Int {
        val bm = Bitmap.createBitmap(max(1, w), max(1, h), Bitmap.Config.ARGB_8888)
        val c = Canvas(bm); c.drawColor(Color.WHITE); d.draw(c)
        return bm.getPixel(min(bm.width - 1, (w * fx).toInt()), min(bm.height - 1, (h * fy).toInt()))
    }
    private fun lum(c: Int) = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000
    private fun same(x: Int, y: Int) = abs(Color.red(x) - Color.red(y)) < 4 && abs(Color.green(x) - Color.green(y)) < 4 && abs(Color.blue(x) - Color.blue(y)) < 4
    private fun purple(c: Int) = Color.blue(c) > 180 && Color.red(c) in 90..200 && Color.green(c) < 130

    /** the slider as the screen really shows it (PixelCopy of the window = what the GPU drew) */
    private fun screenRect(): Bitmap {
        val loc = IntArray(2); var w = 0; var h = 0
        main { slider.getLocationInWindow(loc); w = slider.width; h = slider.height }
        val out = Bitmap.createBitmap(max(1, w), max(1, h), Bitmap.Config.ARGB_8888)
        val done = CountDownLatch(1)
        main { PixelCopy.request(a.window, Rect(loc[0], loc[1], loc[0] + w, loc[1] + h), out, { done.countDown() }, Handler(Looper.getMainLooper())) }
        done.await(5, TimeUnit.SECONDS)
        return out
    }
    private fun box(b: Bitmap) = b
    private fun avg(b: Bitmap, fx: Float, fy: Float, r: Int): Int {
        var rr = 0; var gg = 0; var bb = 0; var n = 0
        val cx = (b.width * fx).toInt(); val cy = (b.height * fy).toInt()
        for (x in cx - r..cx + r) for (y in cy - r..cy + r) if (x in 0 until b.width && y in 0 until b.height) {
            val c = b.getPixel(x, y); rr += Color.red(c); gg += Color.green(c); bb += Color.blue(c); n++
        }
        return if (n == 0) Color.WHITE else Color.rgb(rr / n, gg / n, bb / n)
    }
    /** the empty top-middle of the box shown now (slide 0 = purple, 1 = dark) */
    private fun screenAt(@Suppress("UNUSED_PARAMETER") slide: Int): Int = avg(screenRect(), .62f, .06f, 4)
    private fun okWhicheverShown(): Boolean {
        val c = screenAt(-1); val ok = purple(c) || lum(c) < 80 || midSlide(c)
        note("  colour seen: #%06X".format(c and 0xFFFFFF) + if (ok) "" else "  ← NOT the box colour")
        return ok
    }
    /** caught in the middle of a slide: half purple, half dark — still coloured, never near-white */
    private fun midSlide(c: Int) = lum(c) < 170 && Color.blue(c) > Color.green(c) + 40
    private fun contrast(x: Int, y: Int): Double {
        fun l(c: Int): Double { fun ch(v: Int): Double { val s = v / 255.0; return if (s <= .03928) s / 12.92 else ((s + .055) / 1.055).pow(2.4) }
            return .2126 * ch(Color.red(c)) + .7152 * ch(Color.green(c)) + .0722 * ch(Color.blue(c)) }
        val a = l(x); val b = l(y); return (max(a, b) + .05) / (min(a, b) + .05)
    }

    // ───────────────────────── helpers ─────────────────────────
    private fun check(n: Int, what: String, f: () -> Boolean) {
        val ok = try { f() } catch (e: Throwable) { note("check $n threw $e"); false }
        val line = "${if (ok) "PASS" else "FAIL"} $n. $what"
        note(line); if (ok) passed.add(line) else problems.add(line)
    }
    private fun note(s: String) = Log.i("TFTEST", s)
    private fun main(f: () -> Unit) = inst.runOnMainSync { f() }
    private fun pause(ms: Long) { Thread.sleep(ms); inst.waitForIdleSync() }
    private fun shell(cmd: String) { try { inst.uiAutomation.executeShellCommand(cmd).close() } catch (_: Exception) {} ; Thread.sleep(150) }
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
}
