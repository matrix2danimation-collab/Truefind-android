package app.truefind.android

import androidx.core.graphics.drawable.toDrawable

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Choreographer
import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import android.widget.FrameLayout

/**
 * Moving from one page to the next, exactly the way FRND does it (owner, 7 Dec 2026: "exact copy — the same move, the
 * same pages passing by, the same speed, front and back"). Every number here is measured from the owner's own screen
 * recordings of FRND (720 px wide, one recorded frame every 41 ms), each move followed frame by frame: the place of every
 * page fitted to a pixel of the recording (1/360 of the width), and how dark the page under is.
 *
 * FRND has three moves:
 *
 * - TAB — the bottom bar's pages (and Reconnect's Map ↔ Home ↔ Chat). FRND's five bar pages are one ViewPager: the pages
 *   lie side by side in the bar's order and the whole row slides, so on the way to a page further away the pages in
 *   between pass by (Recents → Home: Chat, Live and Connect cross the screen). Nothing fades or darkens, each page is
 *   solid, a whole screen width per page; the bottom bar stays still. The time is ViewPager's own: (pages + 1) × 100 ms
 *   (one page 200 ms, two 300, three 400, four 500; 600 at most) on its curve 1 − (1 − t)⁵ — quick at first, then a long
 *   soft landing. Measured, share of the way on following recorded frames: one page 60 · 87–93 · 99 · 100 %; two pages
 *   45 · 72–80 · 91 · 98 · 100 %; three pages 73–78 · 83–87 · 92–94 · 96–97 · 98 · 99 %; four pages 75–82 · 85–88 ·
 *   90–93 · 95 · 96–98 · 99 % (FRND itself loses its first two or three frames on the long ones while it makes the pages
 *   in between; here they are ready, so every frame of the same curve shows). The phone's Back between two bar pages
 *   slides the same row the other way.
 * - SCREEN — opening a page that is a screen of its own (FRND's Leader Board; here every page that opens over another:
 *   Wallet, a chat, Weekly Top, Settings …): the new page slides in from the right, a whole width, over 440 ms on the
 *   curve cubic-bezier(.3, 0, .1, 1). The page under it does not stand still: it moves a quarter of the width to the left
 *   and darkens to half, both exactly in step with the new page (measured on 5 frames: new page 42 · 59 · 79 · 88 · 92 %
 *   of the way → page under 10.6 · 14.7 · 19.7 · 21.9 · 23.1 % of the width to the left, 79 · 71 · 60 · 55 · 54 % as
 *   bright). Back is the same move backwards: the page you leave slides out to the right, the page under comes back
 *   from a quarter width left and from half dark (measured 16 · 42 · 59 · 76 · 87 · 92 · 96 · 98 % → shift 21.1 · 14.7 ·
 *   10.3 · 5.8 · 3.3 · 2.2 · 1.1 · 0.6 %, brightness 57 · 71 · 79 · 87 · 93 · 95 · 98 %). Curve and time fitted over three
 *   moves: off by about a hundredth of the way.
 * - QUICK — FRND's own Profile (here: Profile): the page slides in from the right over the old page in 150 ms on Android's
 *   plain ease-in-out (½ − ½ cos πt; measured 42 · 75 · 100 % and 58 · 97 %); the old page does not move and does not
 *   darken. Back: the page slides out to the right over 300 ms on the same curve (measured 4 · 19 · 40 · 57 · 79 · 94 %),
 *   the page under it stands still, as bright as it is.
 *
 * (Until 7 Dec 2026 this app mixed its own choices in: the bar's pages opened like Profile, 3 Dec; every page opened the
 * QUICK way and Back was the Claude app's shrink-and-fade, 19 Nov. The owner's 7 Dec ask replaces all of them with FRND's.)
 *
 * - REVEAL (the round Games button above the bottom bar, owner 1 Dec — the app's own, FRND has none): Games opens inside
 *   a circle that grows out of the button until it covers the whole screen — the circle of the owner's recording of the
 *   Claude app's light / dark switch: 440 ms on the "decelerate" curve cubic-bezier(0, 0, .2, 1). The page under it does
 *   not move or darken; the circle has a clean edge.
 *
 * How it stays smooth:
 * - Only where a page is drawn changes (its drawing is not made again), and the part of the lower page that
 *   the upper page covers is not drawn at all.
 * - For a move each page that moves (or is uncovered) is one finished picture (a hardware layer), so a frame
 *   only places two or three pictures instead of drawing the pages again. The page under is darkened by the way its
 *   finished picture is put on the screen (a colour filter on the layer) — the picture itself is not made again.
 * - Pages that keep moving by themselves (Explore's bubbles, the Reconnect globe) hold still while a
 *   move runs ([running]) and go on right after it — otherwise their picture is made again in every frame.
 * - The move's clock goes by the frames that were really drawn: when the phone needs longer for one frame
 *   (a page drawn for the first time), the next frame goes on from where the last one was instead of jumping
 *   ahead. Before, one slow frame made the page jump most of the way in one go.
 * - Answers from the server wait until the move has ended ([whenStill]): filling a page in the middle of a
 *   move made it stop half way. (FRND does the same: its Leader Board slides in empty and its banner comes after.)
 *
 * The page you leave stays on screen until the move ends (the app hides it a moment later). A page that
 * isn't a view any more (a web page you went back from) is shown as the picture taken just before.
 * Phones with animations switched off get no movement.
 */
object PageFx {
    enum class Kind { TAB, PUSH, POP, REVEAL }

    /** how a page opens / closes: FRND's own screens (SCREEN) or FRND's Profile (QUICK) — see above */
    enum class Style { SCREEN, QUICK }

    // TAB: FRND's ViewPager — (pages + 1) × 100 ms, 600 at most, on 1 − (1 − t)⁵
    private const val TAB_PAGE_MS = 100f
    private const val TAB_MAX_MS = 600f
    /** ViewPager's own curve: 1 − (1 − t)⁵ */
    private fun quint(t: Float): Float { val u = 1f - t.coerceIn(0f, 1f); return 1f - u * u * u * u * u }
    /** how long FRND's row of pages takes to slide [pages] pages on */
    fun tabMs(pages: Float): Float = minOf((pages + 1f) * TAB_PAGE_MS, TAB_MAX_MS)

    // the row of bar pages that is sliding now, and where it stands (in places of the row: 1.5 = half way between its
    // second and third page) — a tap on the bar in the middle of a slide goes on from there, as FRND's ViewPager does
    private var rowViews: List<View>? = null
    private var rowPos = 0f
    /**
     * Where the row slide that is running now stands, in places of [views] (the bar's pages in the bar's order); null when
     * no row is sliding (or its pages are not among [views]).
     */
    fun rowAt(views: List<View>): Float? {
        val row = rowViews ?: return null
        if (ticker == null || row.size < 2) return null
        val k = Math.floor(rowPos.toDouble()).toInt().coerceIn(0, row.size - 2)
        val f = rowPos - k
        val a = views.indexOf(row[k]); val b = views.indexOf(row[k + 1])
        if (a < 0 || b < 0) return null
        return a + f * (b - a)
    }
    // QUICK: FRND's Profile
    private const val PUSH_MS = 150f
    private const val BACK_MS = 300f
    // SCREEN: FRND's own screens (its Leader Board), opening and Back alike
    private const val SCREEN_MS = 440f
    private val screenCurve = android.view.animation.PathInterpolator(0.3f, 0f, 0.1f, 1f)
    private const val UNDER_SHIFT = 0.25f  // the page under: this share of the width to the left …
    private const val UNDER_DARK = 0.5f    // … and this much darker, when the page over it has arrived
    private const val REVEAL_MS = 440f     // the circle out of the Games button (owner's recording, see above)
    /** Android's plain ease-in-out (AccelerateDecelerateInterpolator) */
    private fun inOut(t: Float): Float = (0.5 - 0.5 * Math.cos(Math.PI * t.coerceIn(0f, 1f))).toFloat()
    /** the circle's curve: cubic-bezier(0, 0, .2, 1) */
    private val decel = android.view.animation.PathInterpolator(0f, 0f, 0.2f, 1f)

    private var ticker: Choreographer.FrameCallback? = null
    private val held = ArrayList<View>()      // pages kept on screen until the move ends
    private val wanted = HashMap<View, Int>() // what the app last set for each of them (shown after the move)
    private val moved = ArrayList<View>()     // views whose translation we change
    private val lifted = ArrayList<Lift>()    // views lifted above the others for the move
    private val clipped = ArrayList<View>()   // views drawn only where the upper page doesn't cover them
    private val dimmed = HashMap<View, android.graphics.Paint>() // pages darkened for the move (the page under, SCREEN)
    private val shaded = HashMap<View, android.graphics.drawable.ColorDrawable>() // … and those darkened by a black sheet over them
    private val pictured = ArrayList<View>()  // pages that are one finished picture for the move (tabs, opening)
    private val iced = ArrayList<KeepPage>()  // pages held still inside while they slide (tabs): KeepPage.freeze
    private val circled = ArrayList<Circle>() // pages shown only inside a growing circle (REVEAL)
    private class Circle(val v: View, val provider: android.view.ViewOutlineProvider?, val clipTo: Boolean)

    // the round Games button just asked for the circle (where it starts, in the page container); read once by the next move
    private var revealX = 0f
    private var revealY = 0f
    private var revealAt = 0L
    // the round Games button's opening (GamesIntro) covers the screen in white and then opens Games: that page change makes no move
    private var instantAt = 0L
    /** the next page change (within 1.5 s) makes no move: something on top of the app already covers it */
    fun instantNext() { instantAt = android.os.SystemClock.uptimeMillis() }
    // a tap on the bottom bar (owner, 3 Dec 2026): every bar page — Live and Expert Talk too — slides in like Home ↔ Go Online
    private var barTapAt = 0L
    /** the bottom bar was just tapped: the page change that follows (within 1.5 s) is a tab slide */
    fun barTap() { barTapAt = android.os.SystemClock.uptimeMillis(); tapAt = barTapAt }
    // when the bar was tapped (the page speed report: how long the app worked before the slide could start)
    private var tapAt = 0L
    fun takeBarTap(): Boolean {
        val at = barTapAt; barTapAt = 0L
        return at != 0L && android.os.SystemClock.uptimeMillis() - at <= 1500
    }
    fun takeInstant(): Boolean {
        val at = instantAt; instantAt = 0L
        return at != 0L && android.os.SystemClock.uptimeMillis() - at <= 1500
    }
    /** the next page move starts as a circle out of ([x], [y]) — if it comes within 1.5 s (the button's tap) */
    fun revealFrom(x: Float, y: Float) { revealX = x; revealY = y; revealAt = android.os.SystemClock.uptimeMillis() }
    /** the circle's start, once (null: no circle asked for, or asked too long ago) */
    fun takeReveal(): android.graphics.PointF? {
        val at = revealAt; revealAt = 0L
        if (at == 0L || android.os.SystemClock.uptimeMillis() - at > 1500) return null
        return android.graphics.PointF(revealX, revealY)
    }
    /** test builds: every move takes this many times as long (Settings → Page move speed); 1 = as measured */
    @Volatile var slow = 1f
    private var overlayHost: java.lang.ref.WeakReference<ViewGroup>? = null
    private val overlays = ArrayList<Drawable>()
    private var ended: (() -> Unit)? = null
    private val clip = Rect()

    private class Lift(val v: View, val z: Float, val spot: Int, val ambient: Int)
    /** a view with a video surface inside (a call, a live room) is not made a picture: the video would not show through it */
    private fun hasSurface(v: View, left: IntArray = intArrayOf(800)): Boolean {
        if (v is android.view.SurfaceView) return true
        if (v is ViewGroup) for (i in 0 until v.childCount) {
            if (--left[0] < 0) return false
            if (hasSurface(v.getChildAt(i), left)) return true
        }
        return false
    }

    fun off(ctx: Context): Boolean = try {
        Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    } catch (e: Exception) { false }

    val running: Boolean get() = ticker != null || frozen
    fun isHeld(v: View) = held.contains(v)
    /**
     * Before the app sets which pages show again: the pages still moving get back what the app set last, so a
     * screen that only hides itself once ("already hidden: nothing to do") isn't taken for one that should show.
     */
    fun release() { if (running) for (v in held) wanted[v]?.let { v.visibility = it } }
    /**
     * The app has just set which pages show: the pages still moving stay on screen until the move ends,
     * and then get what the app set last (a screen that was told "hidden" once isn't told again).
     */
    fun reassert() { if (running) for (v in held) { wanted[v] = v.visibility; if (v.visibility != View.VISIBLE) v.visibility = View.VISIBLE } }

    /** test runs only: every frame of a move is written to the log (its clock in ms → how far along the way) */
    @Volatile var trace = false
    /** test runs only: the next move stops this far along the way (0..1) until [finish], so it can be photographed */
    var freezeAt = -1f
    private var frozen = false

    // ── work that waits for the move to end (answers from the server filling a page) ──
    private val main = Handler(Looper.getMainLooper())
    private val later = ArrayList<Pair<String, () -> Unit>>()   // (what it is, the work)
    /**
     * The work that waited for a move, one piece at a time (owner, 3 Dec 2026: "no frame may ever stop"): each answer
     * gets its own turn, so the phone can draw a frame between two of them. Before, all of them ran in one go the moment
     * the page landed (Home alone asks five things when it opens).
     */
    private fun runLater() {
        main.removeCallbacks(force)
        if (later.isEmpty()) return
        val (what, b) = later.removeAt(0)
        if (later.isNotEmpty()) { main.postDelayed(force, 2000); main.removeCallbacks(flush); main.post(flush) }
        Perf.timed("after a move: ${what.ifEmpty { "waiting work" }}") { b() }
    }
    private val flush = Runnable { if (ticker == null) runLater() }
    /** (someone switching pages again and again: nothing waits longer than 2 s — then all of it at once) */
    private val force = Runnable { val q = ArrayList(later); later.clear(); main.removeCallbacks(flush); for ((what, b) in q) Perf.timed("after moves: ${what.ifEmpty { "waiting work" }}") { b() } }
    /** Runs [block] now, or right after the move when pages are moving (never during a test's stopped move). */
    fun whenStill(what: String = "", block: () -> Unit) {
        if (ticker == null && later.isEmpty()) { block(); return }
        if (later.isEmpty()) main.postDelayed(force, 2000)
        later.add(what to block)
        if (ticker == null) { main.removeCallbacks(flush); main.post(flush) }
    }

    /**
     * A move whose frames stop coming (the phone stopped drawing for the app for a while) still ends: the app
     * must never be left "moving" — the bubbles, the globe and the answers from the server all wait for that.
     */
    private val watchdog = Runnable { if (ticker != null) { android.util.Log.w("TFFX", "a move's frames stopped: ended by the watchdog"); finish() } }

    /** Ends a running move at once (every page in its final place). */
    fun finish() {
        main.removeCallbacks(watchdog)
        ticker?.let { Choreographer.getInstance().removeFrameCallback(it) }
        ticker = null
        rowViews = null
        Perf.moveEnd()
        for (v in moved) v.translationX = 0f
        moved.clear()
        for (l in lifted) {
            l.v.translationZ = l.z
            if (Build.VERSION.SDK_INT >= 28) { l.v.outlineSpotShadowColor = l.spot; l.v.outlineAmbientShadowColor = l.ambient }
        }
        lifted.clear()
        for (v in clipped) v.clipBounds = null
        clipped.clear()
        // (the darkened pages get their own brightness back before their picture is let go)
        for (v in dimmed.keys) v.setLayerPaint(null)
        dimmed.clear()
        for ((v, d) in shaded) v.overlay.remove(d)
        shaded.clear()
        for (v in pictured) if (v.layerType == View.LAYER_TYPE_HARDWARE) v.setLayerType(View.LAYER_TYPE_NONE, null)
        pictured.clear()
        // what changed inside the moving pages meanwhile is drawn now (once, after the move)
        for (k in iced) k.thaw()
        iced.clear()
        for (k in circled) { k.v.clipToOutline = k.clipTo; k.v.outlineProvider = k.provider; k.v.invalidateOutline() }
        circled.clear()
        for (v in held) wanted[v]?.let { v.visibility = it }
        wanted.clear()
        frozen = false
        overlayHost?.get()?.let { h -> for (d in overlays) h.overlay.remove(d) }
        overlays.clear(); overlayHost = null
        held.clear()
        val e = ended; ended = null
        e?.invoke()
        // (posted: when one move ends because the next one starts, the waiting work must not run at that tap)
        if (later.isNotEmpty()) { main.removeCallbacks(flush); main.post(flush) }
    }

    /**
     * [from] / [to]: the page you leave and the page you go to (the web view counts as a page).
     * [between]: TAB only — the pages lying between them, in the order they pass by.
     * [lowerExtras]: views that move with the lower page (the bottom bar of a tab page).
     * [upperExtras]: views that move with the upper page, just under it (Reconnect's own bottom bar).
     * [snapshot]: for POP when the page you leave is already gone (a web page): its picture.
     * [moveLower]: false when the lower page is not one of the app's own (the sign-in web page): it is left alone.
     * [onEnd]: after the move (the app then hides the pages that should be hidden).
     * [origin]: REVEAL only — where the circle starts (in [container]).
     * [style]: PUSH and POP — FRND's own screens (SCREEN: 440 ms, the page under moves and darkens) or FRND's
     *   Profile (QUICK: 150 ms in, 300 ms back, the page under stands still).
     * [row] / [rowStart]: TAB of the bottom bar — the bar's pages that take part, side by side in the bar's order
     *   ([to] is one of them), and where the row stands when the slide starts, in places of [row] (not given: at [from]).
     * [withFrom] / [withTo]: TAB only — views that slide with the page you leave / the page you go to (the bottom
     *   bar, when only one of the two pages has it: Live and Expert Talk have none).
     */
    fun run(
        container: FrameLayout, kind: Kind, from: View?, to: View?, dir: Int = 1,
        lowerExtras: List<View> = emptyList(), upperExtras: List<View> = emptyList(), snapshot: Bitmap? = null, moveLower: Boolean = true,
        between: List<View> = emptyList(), onEnd: (() -> Unit)? = null, origin: android.graphics.PointF? = null,
        withFrom: List<View> = emptyList(), withTo: List<View> = emptyList(),
        barTap: Boolean = false, style: Style = Style.SCREEN,
        row: List<View> = emptyList(), rowStart: Float = Float.NaN,
    ) {
        finish()
        val w = container.width.toFloat()
        if (w <= 0f || off(container.context) || (from == null && to == null && snapshot == null) || (from != null && from === to)) { onEnd?.invoke(); return }
        ended = onEnd
        val zUp = Ui.dp(48f)
        fun hold(v: View?) { if (v != null && v !is WebView && !held.contains(v)) { held.add(v); wanted[v] = v.visibility; v.visibility = View.VISIBLE } }
        fun move(v: View?) { if (v != null && !moved.contains(v)) moved.add(v) }
        fun lift(v: View, z: Float) {
            val spot = if (Build.VERSION.SDK_INT >= 28) v.outlineSpotShadowColor else 0
            val amb = if (Build.VERSION.SDK_INT >= 28) v.outlineAmbientShadowColor else 0
            lifted.add(Lift(v, v.translationZ, spot, amb))
            v.translationZ = z
            // above the others without a big shadow (FRND's sliding page has a clean edge)
            if (Build.VERSION.SDK_INT >= 28) { v.outlineSpotShadowColor = Color.TRANSPARENT; v.outlineAmbientShadowColor = Color.TRANSPARENT }
        }
        /** [v] is drawn only left of [edge] (a place on the screen): the upper page covers the rest */
        fun cut(v: View, edge: Float) {
            if (!clipped.contains(v)) {
                if (v.clipBounds != null) return   // a view with its own clip keeps it
                clipped.add(v)
            }
            val r = (edge - v.left - v.translationX).toInt() + 2
            clip.set(0, 0, r.coerceAtLeast(0), maxOf(v.height, container.height, 1))
            v.clipBounds = clip
        }
        /** [v] is drawn only right of [edge]: the upper page, coming from the left, covers the rest */
        fun cutLeft(v: View, edge: Float) {
            if (!clipped.contains(v)) {
                if (v.clipBounds != null) return
                clipped.add(v)
            }
            val l = (edge - v.left - v.translationX).toInt() - 2
            clip.set(l.coerceAtLeast(0), 0, maxOf(v.width, container.width, 1), maxOf(v.height, container.height, 1))
            v.clipBounds = clip
        }
        /** [v] is one finished picture until the move ends (its drawing is not made again while it only changes place) */
        fun picture(v: View?) {
            if (v == null || v is WebView || pictured.contains(v) || v.layerType != View.LAYER_TYPE_NONE || hasSurface(v)) return
            v.setLayerType(View.LAYER_TYPE_HARDWARE, null)
            pictured.add(v)
        }
        /**
         * [v] is shown [dark] darker (0: as it is · 1: black) — the same on the screen as a black sheet of that strength
         * over it. For a page that is a finished picture, only how that picture is put on the screen changes:
         * nothing is drawn again.
         */
        fun dim(v: View, dark: Float) {
            val d = dark.coerceIn(0f, 1f)
            if (!pictured.contains(v) || v.layerType != View.LAYER_TYPE_HARDWARE) {
                // not a picture for this move (a page with a video inside, or one that keeps a layer of its own): a black
                // sheet of that strength over it — the same on the screen (a video itself is shown by the phone under the
                // app and keeps its brightness)
                if (v is WebView) return
                val sheet = shaded.getOrPut(v) { Color.BLACK.toDrawable().also { v.overlay.add(it) } }
                sheet.setBounds(0, 0, v.width, v.height)
                sheet.alpha = Math.round(255f * d)
                v.invalidate()
                return
            }
            val k = Math.round(255f * (1f - d))
            val p = dimmed.getOrPut(v) { android.graphics.Paint() }
            p.colorFilter = if (k >= 255) null else android.graphics.LightingColorFilter(Color.rgb(k, k, k), 0)
            v.setLayerPaint(p)
        }
        /** what moves by itself inside a moving page waits until the move ends (KeepPage.freeze) */
        fun ice(v: View?) { val k = v as? KeepPage ?: return; if (!iced.contains(k)) { k.freeze(); iced.add(k) } }
        val ms: Float
        val ease: (Float) -> Float
        val step: (Float) -> Unit
        when (kind) {
            Kind.TAB -> if (row.size >= 2 && row.indexOf(to) >= 0) {
                // the bottom bar's pages: one row side by side, exactly FRND's ViewPager — the row slides from where it
                // stands to the tapped page, every page in between passes by, and the time goes by how far that is
                val target = row.indexOf(to).toFloat()
                val start = if (!rowStart.isNaN()) rowStart.coerceIn(0f, (row.size - 1).toFloat()) else row.indexOf(from).coerceAtLeast(0).toFloat()
                ms = tabMs(Math.abs(target - start)) * slow
                ease = ::quint
                for (v in row) { if (v !== to) hold(v); move(v) }
                // every page of the row is one finished picture already in the frame of the tap, and what moves by itself
                // inside them waits until the slide ends
                for (v in row) { picture(v); ice(v) }
                rowViews = row
                step = { t ->
                    val pos = start + (target - start) * t
                    rowPos = pos
                    for (i in row.indices) row[i].translationX = (i - pos) * w
                }
            } else {
                // side by side, like the pages of FRND's ViewPager: [from] | between … | [to]
                val mid = between.filter { it !== from && it !== to && it !is WebView }
                val n = mid.size + 1
                ms = tabMs(n.toFloat()) * slow
                ease = ::quint
                val wf = withFrom.filter { it !== from && it !== to }
                val wt = withTo.filter { it !== from && it !== to && !wf.contains(it) }
                hold(from); mid.forEach { hold(it) }; wf.forEach { hold(it) }; wt.forEach { hold(it) }
                move(from); move(to); mid.forEach { move(it) }; wf.forEach { move(it) }; wt.forEach { move(it) }
                // Every page of the row is one finished picture already in the frame of the tap: the pages coming in are
                // off the screen then, so that frame may take a little longer without anything being seen to stop — and
                // every frame of the slide after it only moves finished pictures.
                picture(from); picture(to); mid.forEach { picture(it) }
                // … and what moves by itself inside them waits until the slide ends (KeepPage.freeze)
                ice(from); ice(to); mid.forEach { ice(it) }
                step = { t ->
                    val p = n * t
                    from?.translationX = -dir * w * p
                    for (v in wf) v.translationX = -dir * w * p
                    for (i in mid.indices) mid[i].translationX = dir * w * (i + 1 - p)
                    to?.translationX = dir * w * (n - p)
                    for (v in wt) v.translationX = dir * w * (n - p)
                }
            }
            Kind.PUSH -> {
                val screen = style == Style.SCREEN
                ms = (if (screen) SCREEN_MS else PUSH_MS) * slow
                ease = { t -> if (screen) screenCurve.getInterpolation(t.coerceIn(0f, 1f)) else inOut(t) }
                val upper = to
                if (upper == null) { ended = null; onEnd?.invoke(); return }
                hold(from); lowerExtras.forEach { hold(it) }
                lift(upper, zUp)
                move(upper)
                val ups = upperExtras.filter { it !== upper && it !== from }
                ups.forEach { lift(it, zUp - Ui.dp(1f)); move(it) }
                // the page under: only what the new page does not cover is drawn. QUICK: it stays where it is, as bright as
                // it is. SCREEN: it goes a quarter of the width to the left and darkens to half, in step with the new page.
                val lowers = if (moveLower) (listOfNotNull(from) + lowerExtras).filter { it !is WebView && it !== upper } else emptyList()
                lowers.forEach { picture(it) }
                if (screen) lowers.forEach { move(it) }
                // the page coming in is a finished picture already in the frame of getting ready (see the clock), and
                // nothing inside the two pages is drawn again until it has arrived
                picture(upper); ups.forEach { picture(it) }
                ice(from); ice(upper)
                step = { t ->
                    val x = dir * w * (1f - t)
                    upper.translationX = x
                    for (u in ups) u.translationX = x
                    if (screen) for (l in lowers) { l.translationX = -dir * w * UNDER_SHIFT * t; dim(l, UNDER_DARK * t) }
                    if (dir >= 0) { val edge = upper.left + x; for (l in lowers) cut(l, edge) }
                    else { val edge = upper.left + x + w; for (l in lowers) cutLeft(l, edge) }
                }
            }
            Kind.REVEAL -> {
                ms = REVEAL_MS * slow
                ease = { decel.getInterpolation(it.coerceIn(0f, 1f)) }
                val upper = to
                if (upper == null) { ended = null; onEnd?.invoke(); return }
                // the old page (and the bar with the button) stays as it is under the circle
                hold(from); lowerExtras.forEach { hold(it) }
                listOfNotNull(from).plus(lowerExtras).forEach { picture(it) }
                lift(upper, zUp)
                // the circle, in the page's own place: from the button's centre to the farthest corner
                val cx = (origin?.x ?: (container.width - Ui.dp(44f))) - upper.left - upper.translationX
                val cy = (origin?.y ?: (container.height - Ui.dp(120f))) - upper.top - upper.translationY
                val pw = (if (upper.width > 0) upper.width else container.width).toFloat()
                val ph = (if (upper.height > 0) upper.height else container.height).toFloat()
                val far = maxOf(Math.hypot(cx.toDouble(), cy.toDouble()), Math.hypot((pw - cx).toDouble(), cy.toDouble()),
                    Math.hypot(cx.toDouble(), (ph - cy).toDouble()), Math.hypot((pw - cx).toDouble(), (ph - cy).toDouble())).toFloat() + 2f
                var r = 0f
                circled.add(Circle(upper, upper.outlineProvider, upper.clipToOutline))
                upper.outlineProvider = object : android.view.ViewOutlineProvider() {
                    override fun getOutline(v: View, o: android.graphics.Outline) {
                        val rr = maxOf(r, 1f)
                        o.setRoundRect((cx - rr).toInt(), (cy - rr).toInt(), Math.ceil((cx + rr).toDouble()).toInt(), Math.ceil((cy + rr).toDouble()).toInt(), rr)
                        o.alpha = 0f   // no shadow around the circle (only its clean edge, as in the recording)
                    }
                }
                upper.clipToOutline = true
                // (a finished picture already in the frame of getting ready; the circle starts on the frame after it)
                picture(upper)
                ice(from); ice(upper)
                step = { t ->
                    r = far * t
                    upper.invalidateOutline()
                }
            }
            Kind.POP -> {
                // Back, FRND's way: the page you leave slides out to the right over the page you come back to.
                // QUICK (FRND's Profile): 300 ms, the page under stands still. SCREEN (FRND's own screens): the opening
                // backwards — the page under comes back from a quarter of the width to the left and from half dark.
                val screen = style == Style.SCREEN
                ms = (if (screen) SCREEN_MS else BACK_MS) * slow
                ease = { t -> if (screen) screenCurve.getInterpolation(t.coerceIn(0f, 1f)) else inOut(t) }
                val lowers = (listOfNotNull(to) + lowerExtras).filter { it !is WebView && it !== from }
                lowers.forEach { picture(it); ice(it) }
                if (screen) lowers.forEach { move(it) }
                /** the page under, [p] of the way back (0: a quarter width left and half dark · 1: in its place) */
                fun under(p: Float) { if (screen) for (l in lowers) { l.translationX = -w * UNDER_SHIFT * (1f - p); dim(l, UNDER_DARK * (1f - p)) } }
                if (from != null) {
                    // the page you leave is still a view: it slides off to the right, on top
                    hold(from)
                    lift(from, zUp)
                    move(from)
                    val ups = upperExtras.filter { it !== from && it !== to }
                    // (they leave with the page: on screen until the move ends, as that page is)
                    ups.forEach { hold(it); lift(it, zUp - Ui.dp(1f)); move(it) }
                    val uppers = listOf(from) + ups
                    uppers.forEach { picture(it); ice(it) }
                    step = { t ->
                        val x = w * t
                        for (u in uppers) u.translationX = x
                        under(t)
                        val edge = from.left + x
                        for (l in lowers) cut(l, edge)
                    }
                } else {
                    // the page you leave is gone (a web page): its picture slides off the same way on top
                    val shot = snapshot?.let { BitmapDrawable(container.resources, it).apply { setBounds(0, 0, container.width, container.height) } }
                    if (shot == null) { ended = null; finish(); onEnd?.invoke(); return }
                    container.overlay.add(shot); overlays.add(shot)
                    overlayHost = java.lang.ref.WeakReference(container)
                    val cw = container.width; val ch = container.height
                    step = { t ->
                        val x = (w * t).toInt()
                        shot.setBounds(x, 0, x + cw, ch)
                        under(t)
                        container.invalidate()
                    }
                }
            }
        }
        // (test builds: how long the app worked between the tap on the bar and this move — the page speed report)
        val tapWork = if ((kind == Kind.TAB || barTap) && tapAt > 0L) (android.os.SystemClock.uptimeMillis() - tapAt).toInt() else -1
        tapAt = 0L
        Perf.moveStart(kind.name, ms.toInt(), tapWork)
        step(0f)
        if (freezeAt in 0f..1f) {
            // test runs only: stay at this point of the way (0..1) until finish()
            // (a Back has most to show early: both pages are on screen for its first third only)
            // (the circle has most to show early)
            val stop = if (kind == Kind.REVEAL) ease(freezeAt / 3f) else freezeAt
            freezeAt = -1f
            frozen = true
            step(stop)
            container.postInvalidate()
            return
        }

        // The clock of the move: each drawn frame goes on from the last one. A frame that took long (the new
        // page drawn for the first time) counts as one and a half frames at most, so nothing is jumped over.
        val hz = try { container.display?.refreshRate ?: 60f } catch (e: Exception) { 60f }
        val frameNs = 1e9f / (if (hz in 30f..240f) hz else 60f)
        val born = System.nanoTime()
        var last = 0L
        var first = 0L
        var spent = 0f          // ms of the move shown so far
        var frames = 0
        var worst = 0L          // the longest wait between two frames (ms)
        // A tab slide gets one frame to get ready (owner, 3 Dec 2026): its first frame only draws both pages as finished
        // pictures, the page coming in still off the screen; the slide starts on the frame after it, from the start —
        // so however long getting ready takes, nothing is seen to stop or jump (it costs one frame, 17 ms, before it moves)
        // every move (owner, 3 Dec 2026: Profile's opening had a 73 ms frame in the middle of it): its first frame only makes
        // the pictures, the move starts on the frame after it
        val ready = true
        var moving = false
        val cb = object : Choreographer.FrameCallback {
            override fun doFrame(now: Long) {
                if (ticker !== this) return
                val gap: Long
                if (last == 0L) {
                    first = now; last = now
                    if (now <= born || ready) {
                        // still the frame of the tap itself: it shows the start (as ViewPager does)
                        Choreographer.getInstance().postFrameCallback(this)
                        return
                    }
                    // the first frame after the tap: one frame into the move
                    gap = frameNs.toLong()
                } else if (ready && !moving) {
                    // the first frame of a tab slide after its frame of getting ready: one frame into the move
                    moving = true
                    gap = frameNs.toLong()
                    last = now
                } else {
                    gap = now - last
                    last = now
                }
                frames++
                if (gap / 1_000_000L > worst) worst = gap / 1_000_000L
                spent += minOf(gap.toFloat(), frameNs * 1.5f) / 1_000_000f
                // (a phone that can't keep up at all: the move never takes more than half a second longer)
                val late = (now - first) / 1_000_000f > ms + 500f
                if (spent >= ms || late) {
                    step(1f)
                    android.util.Log.i("TFFX", "$kind ${ms.toInt()}ms took ${(now - first) / 1_000_000L}ms, $frames frames, longest gap ${worst}ms")
                    finish()
                    return
                }
                val p = ease(spent / ms)
                step(p)
                // (test runs: where the move is on each frame, to hold against FRND's measured frames)
                if (trace) android.util.Log.i("TFFX", "trace $kind ${ms.toInt()}ms at ${"%.1f".format(java.util.Locale.US, spent)} -> ${"%.4f".format(java.util.Locale.US, p)}" + (if (rowViews != null) " row ${rowViews?.size} at ${"%.4f".format(java.util.Locale.US, rowPos)}" else ""))
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
        ticker = cb
        Choreographer.getInstance().postFrameCallback(cb)
        // (a move ends by itself at its time + 0.5 s at the latest; this only catches frames that never come)
        main.removeCallbacks(watchdog); main.postDelayed(watchdog, (ms + 2500f).toLong())
    }
}
