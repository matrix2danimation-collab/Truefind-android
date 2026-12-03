package app.truefind.android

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
 * Moving from one page to the next, the way FRND does it. Measured from the owner's screen recordings of
 * FRND (same phone, 60 pictures a second on the screen, 24 in the recording), each move followed frame by frame:
 *
 * - TAB (the bottom bar's pages, and Reconnect's Map ↔ Home ↔ Chat): both pages slide side by side, a whole
 *   screen width; nothing fades, the bottom bar stays still. Since 3 Dec 2026 (owner: "heavy — the page should be
 *   seen coming, smoothly"): 300 ms on Android's standard curve cubic-bezier(.2, 0, 0, 1) — 4 · 20 · 41 · 55 · 65 ·
 *   73 · 79 · 84 · 88 · 91 … % of the way on the screen's frames (60 a second): a soft start, the page visibly
 *   crossing in the middle, a quiet landing. Both pages are finished pictures from the frame of the tap on, and
 *   nothing inside them is drawn again until the slide ends (KeepPage.freeze). Two tabs apart adds 150 ms and the
 *   page in between passes by. (Before: FRND's ViewPager, 200 ms on 1 − (1 − t)⁵ — 35 · 60 · 76 · 87 … %; then
 *   260 ms on the same curve, the owner's "30 % slower" earlier on 3 Dec.)
 * - PUSH (opening a page: Profile, Wallet, Games, a chat …): the new page slides in from the right over the
 *   old one. The old page does not move and does not darken — the way FRND opens its Profile:
 *   12 · 59 · 89 · 100 % and 26 · 76 · 98 · 100 % at 24 pictures a second, which is 150 ms on Android's
 *   plain ease-in-out curve (½ − ½ cos πt), exactly on the screen's frames (33 · 83 · 117 ms / 50 · 100 · 133 ms).
 * - POP (Back): the way the Claude app goes back — the owner's choice on 19 Nov, from his recording of it
 *   (four Backs followed frame by frame, each page's place, size and see-through fitted to a fraction of a pixel):
 *   · the page you leave goes half a screen to the right, shrinks to 90 % and fades away, all three together:
 *     35 → 81 → 93 % of the way on three recorded frames (41 ms apart), gone after about 110 ms;
 *   · the page you come back to lies under it: it fades in at 92 % of its size, coming from 15 % of the width
 *     further left (seen 16 → 57 → 72 → 82 %, shift −12 → −6 → −4 → −2.6 %), and from about 140 ms it grows
 *     to full size (92 → 97 → 99.4 → 99.8 → 100 %); all is still after about 290 ms.
 *   Both pages turn around the middle of the screen. (Until 19 Nov: FRND's way — the page slid away over
 *   300 ms and the page under it stood still: 2 · 12 · 34 · 51 · 73 · 90 · 98 %.)
 *   Checked again on 19 Nov evening against a second recording of the Claude app (Billing → Settings): the
 *   leaving page 17.5 → 35 % to the right at 96 → 92 % size, seen 63 → 22 %; the page under seen 52 → 77 → 92
 *   → 100 %, from −7.3 → −3.6 → −1.6 → −0.5 % at 92 → 92 → 96 → 98 % size — within a few hundredths of this
 *   move. Every Back goes this way, between the bar's pages too (before that evening Recent → Explore → Home
 *   still slid sideways like a tab tap; a tab tap still does).
 *
 *   FRND has a second way too, for the pages that are separate screens of it (its room lists): Android's own
 *   screen change — 450 ms, the old page a quarter of the width to the left and darkened to half. This app
 *   used that one until 19 Nov (360 / 420 ms); the owner chose FRND's quicker, lighter Profile way for every
 *   page: nothing is blended over the whole screen and only one page moves, so each frame is cheaper too.
 *
 * How it stays smooth:
 * - Only where a page is drawn changes (its drawing is not made again), and the part of the lower page that
 *   the upper page covers is not drawn at all.
 * - For a move each page that moves (or is uncovered) is one finished picture (a hardware layer), so a frame
 *   only places two or three pictures instead of drawing the pages again. Back did this from the start
 *   (it fades and resizes whole pages); on the owner's phone its frames were the cheapest of all moves
 *   (page speed report, 19 Nov, build 100: typical 11 ms against 15–27 ms for tabs and opening, where up
 *   to a fifth of the frames came late), so tabs and opening do it too. A page coming in becomes a picture
 *   one frame after the tap: each of the first two frames then carries one page's drawing.
 * - Pages that keep moving by themselves (Explore's bubbles, the Reconnect globe) hold still while a
 *   move runs ([running]) and go on right after it — otherwise their picture is made again in every frame.
 * - The move's clock goes by the frames that were really drawn: when the phone needs longer for one frame
 *   (a page drawn for the first time), the next frame goes on from where the last one was instead of jumping
 *   ahead. Before, one slow frame made the page jump most of the way in one go.
 * - Answers from the server wait until the move has ended ([whenStill]): filling a page in the middle of a
 *   move made it stop half way.
 *
 * - REVEAL (the round Games button above the bottom bar, owner 1 Dec): Games opens inside a circle that grows out of
 *   the button until it covers the whole screen — the circle of the owner's recording of the Claude app's light / dark
 *   switch, followed frame by frame (24 pictures a second): the circle's edge reached 31 · 48 · 65 · 73 · 82 · 87 · 92 ·
 *   95 · 100 % of the way to the farthest corner, which is 440 ms on the "decelerate" curve cubic-bezier(0, 0, .2, 1)
 *   (fitted: off by about a hundredth). The page under it does not move or darken; the circle has a clean edge.
 *
 * The page you leave stays on screen until the move ends (the app hides it a moment later). A page that
 * isn't a view any more (a web page you went back from) is shown as the picture taken just before.
 * Phones with animations switched off get no movement.
 */
object PageFx {
    enum class Kind { TAB, PUSH, POP, REVEAL }

    // A tab slide (owner, 3 Dec 2026, second time: "heavy, the page should be seen coming, smooth"): 300 ms on Android's
    // own standard curve, cubic-bezier(.2, 0, 0, 1) — the page starts softly (4 % of the way on the first frame instead of
    // FRND's 28–35 %), crosses the screen in the middle and settles by itself (98 % at 233 ms). Earlier the same day:
    // 260 ms on FRND's ViewPager curve (200 ms + 30 % slower, his first ask); before that FRND's 200 ms.
    private const val TAB_MS = 300f        // + TAB_GAP_MS for each page in between
    private const val TAB_GAP_MS = 150f
    private val standard = android.view.animation.PathInterpolator(0.2f, 0f, 0f, 1f)
    private const val PUSH_MS = 150f
    private const val POP_MS = 300f
    private const val REVEAL_MS = 440f     // the circle out of the Games button (owner's recording, see above)
    // Back, the Claude app's way (ms on the move's clock; see the notes above)
    private const val POP_OLD_MS = 110f    // the page you leave: gone by then
    private const val POP_TURN_MS = 140f   // the page under it: faded in (small) until then, growing after
    private const val POP_GROW_MS = 35f    // … each 35 ms it comes 63 % closer to full size
    private const val POP_OLD_SHIFT = 0.5f // of the width, to the right
    private const val POP_OLD_SIZE = 0.9f
    private const val POP_NEW_SHIFT = 0.15f // of the width, from the left
    private const val POP_NEW_SIZE = 0.92f
    private const val POP_NEW_SEEN = 0.8f  // how visible at the turn
    private const val POP_NEW_LEFT = 0.15f // how much of its way it still has to go at the turn
    /** quick at first, then slowing (1 − (1 − t)²) */
    private fun outQuad(t: Float): Float { val u = 1f - t.coerceIn(0f, 1f); return 1f - u * u }
    /** Android's plain ease-in-out (AccelerateDecelerateInterpolator) */
    private fun inOut(t: Float): Float = (0.5 - 0.5 * Math.cos(Math.PI * t)).toFloat()
    /** the circle's curve: cubic-bezier(0, 0, .2, 1) */
    private val decel = android.view.animation.PathInterpolator(0f, 0f, 0.2f, 1f)

    private var ticker: Choreographer.FrameCallback? = null
    private val held = ArrayList<View>()      // pages kept on screen until the move ends
    private val wanted = HashMap<View, Int>() // what the app last set for each of them (shown after the move)
    private val moved = ArrayList<View>()     // views whose translation we change
    private val lifted = ArrayList<Lift>()    // views lifted above the others for the move
    private val clipped = ArrayList<View>()   // views drawn only where the upper page doesn't cover them
    private val faded = ArrayList<Look>()     // views whose size and see-through we change (Back)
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
    private var overlayHost: ViewGroup? = null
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
    /** how a view looked before the move (it gets all of it back) */
    private class Look(val v: View, val alpha: Float, val sx: Float, val sy: Float, val px: Float, val py: Float, val pivotSet: Boolean, val layer: Int)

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
        for (v in pictured) if (v.layerType == View.LAYER_TYPE_HARDWARE) v.setLayerType(View.LAYER_TYPE_NONE, null)
        pictured.clear()
        // what changed inside the moving pages meanwhile is drawn now (once, after the move)
        for (k in iced) k.thaw()
        iced.clear()
        for (k in circled) { k.v.clipToOutline = k.clipTo; k.v.outlineProvider = k.provider; k.v.invalidateOutline() }
        circled.clear()
        for (k in faded) {
            val v = k.v
            v.alpha = k.alpha; v.scaleX = k.sx; v.scaleY = k.sy
            if (Build.VERSION.SDK_INT >= 28 && !k.pivotSet) v.resetPivot() else if (k.pivotSet) { v.pivotX = k.px; v.pivotY = k.py } else { v.pivotX = v.width / 2f; v.pivotY = v.height / 2f }
            if (v.layerType != k.layer) v.setLayerType(k.layer, null)
        }
        faded.clear()
        for (v in held) wanted[v]?.let { v.visibility = it }
        wanted.clear()
        frozen = false
        overlayHost?.let { h -> for (d in overlays) h.overlay.remove(d) }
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
     * [withFrom] / [withTo]: TAB only — views that slide with the page you leave / the page you go to (the bottom
     *   bar, when only one of the two pages has it: Live and Expert Talk have none).
     */
    fun run(
        container: FrameLayout, kind: Kind, from: View?, to: View?, dir: Int = 1,
        lowerExtras: List<View> = emptyList(), upperExtras: List<View> = emptyList(), snapshot: Bitmap? = null, moveLower: Boolean = true,
        between: List<View> = emptyList(), onEnd: (() -> Unit)? = null, origin: android.graphics.PointF? = null,
        withFrom: List<View> = emptyList(), withTo: List<View> = emptyList(),
        above: List<View> = emptyList(), barTap: Boolean = false, barBack: Boolean = false,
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
        /**
         * [v] may be resized and faded in this move, turning around the middle of the screen. [picture]: it is
         * one finished picture from now on (false: not yet — a page that is still invisible is made one when it appears).
         */
        fun look(v: View, picture: Boolean = true) {
            if (v is WebView || faded.any { it.v === v }) return
            faded.add(Look(v, v.alpha, v.scaleX, v.scaleY, v.pivotX, v.pivotY, Build.VERSION.SDK_INT >= 28 && v.isPivotSet, v.layerType))
            if (picture && v.layerType == View.LAYER_TYPE_NONE && !hasSurface(v)) v.setLayerType(View.LAYER_TYPE_HARDWARE, null)
            v.pivotX = container.width / 2f - v.left
            v.pivotY = container.height / 2f - v.top
        }
        /** [v] is one finished picture until the move ends (its drawing is not made again while it only changes place) */
        fun picture(v: View?) {
            if (v == null || v is WebView || pictured.contains(v) || v.layerType != View.LAYER_TYPE_NONE || hasSurface(v)) return
            v.setLayerType(View.LAYER_TYPE_HARDWARE, null)
            pictured.add(v)
        }
        /** what moves by itself inside a moving page waits until the move ends (KeepPage.freeze) */
        fun ice(v: View?) { val k = v as? KeepPage ?: return; if (!iced.contains(k)) { k.freeze(); iced.add(k) } }
        val ms: Float
        val ease: (Float) -> Float
        val step: (Float) -> Unit
        when (kind) {
            Kind.TAB -> {
                // side by side, like the pages of a ViewPager: [from] | between … | [to]
                val mid = between.filter { it !== from && it !== to && it !is WebView }
                val n = mid.size + 1
                ms = (TAB_MS + TAB_GAP_MS * mid.size) * slow
                ease = { standard.getInterpolation(it.coerceIn(0f, 1f)) }
                val wf = withFrom.filter { it !== from && it !== to }
                val wt = withTo.filter { it !== from && it !== to && !wf.contains(it) }
                hold(from); mid.forEach { hold(it) }; wf.forEach { hold(it) }; wt.forEach { hold(it) }
                move(from); move(to); mid.forEach { move(it) }; wf.forEach { move(it) }; wt.forEach { move(it) }
                // Both pages become one finished picture each already in the frame of the tap (owner, 3 Dec 2026): the page
                // coming in is off the screen then, so that frame may take a little longer without anything being seen to
                // stop — and every frame of the slide after it only moves two finished pictures. (Until then the page coming
                // in was made a picture on the first frame of the slide: on the owner's phone that frame took 94–114 ms on
                // the way to Live and Expert Talk, and the page stood still and then jumped.)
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
                ms = PUSH_MS * slow
                ease = ::inOut
                val upper = to
                if (upper == null) { ended = null; onEnd?.invoke(); return }
                hold(from); lowerExtras.forEach { hold(it) }
                lift(upper, zUp)
                move(upper)
                // (a tap on the bottom bar, owner 3 Dec 2026: the bar's pages open the way Profile opens — the bar itself stays
                // still on top of the page coming in)
                above.forEach { if (it !== upper && it !== from) lift(it, zUp + Ui.dp(2f)) }
                val ups = upperExtras.filter { it !== upper && it !== from }
                ups.forEach { lift(it, zUp - Ui.dp(1f)); move(it) }
                // the old page stays where it is, as bright as it is: only what the new page covers is not drawn
                val lowers = if (moveLower) listOfNotNull(from) + lowerExtras else emptyList()
                lowers.forEach { picture(it) }
                // the page coming in is a finished picture already in the frame of getting ready (see the clock), and
                // nothing inside the two pages is drawn again until it has arrived (owner, 3 Dec 2026: Profile opening, too)
                picture(upper); ups.forEach { picture(it) }
                ice(from); ice(upper)
                var arrived = true
                step = { t ->
                    // (the new page is still off the screen in the frame of the tap)
                    if (!arrived && t > 0f) { arrived = true; picture(upper); ups.forEach { picture(it) } }
                    // (a bar tap to a page left of this one on the bar comes in from the left: dir = -1, owner 3 Dec 2026)
                    val x = dir * w * (1f - t)
                    upper.translationX = x
                    for (u in ups) u.translationX = x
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
            Kind.POP -> if (barBack && from != null && to != null) {
                // the phone's Back between the bar's pages (owner, 3 Dec 2026): the opening played backwards — the page you
                // leave slides out to the right over the page you go back to, which stays still; the bar stays still on top
                ms = PUSH_MS * slow
                ease = ::inOut
                hold(from); hold(to)
                lift(from, zUp)
                move(from)
                above.forEach { if (it !== from && it !== to) lift(it, zUp + Ui.dp(2f)) }
                picture(from); picture(to)
                ice(from); ice(to)
                step = { t ->
                    // (out the way it came in: to the right, or to the left when it came from the left — dir = -1)
                    val x = dir * w * t
                    from.translationX = x
                    if (dir >= 0) cut(to, to.left + x) else cutLeft(to, to.left + x + w)
                }
            } else {
                ms = POP_MS * slow
                // (each part of this move has its own curve: the step gets the plain clock, 0..1 of POP_MS)
                ease = { it }
                val lowers = (listOfNotNull(to) + lowerExtras).filter { it !is WebView }
                val looks = HashMap<View, Look>()
                fun ready(v: View, picture: Boolean) { look(v, picture); faded.firstOrNull { it.v === v }?.let { looks[v] = it } }
                // The page under is invisible in the frame of the tap: it becomes a finished picture one frame later,
                // so that frame makes only the leaving page's picture and the next one only this page's.
                var underPictures = false
                /** the page under: small and faint, a little to the left, until the turn; then it grows to full size */
                fun under(at: Float) {
                    val seen: Float; val shift: Float; val size: Float
                    if (at <= POP_TURN_MS) {
                        val g = outQuad(at / POP_TURN_MS)
                        seen = POP_NEW_SEEN * g
                        shift = 1f - (1f - POP_NEW_LEFT) * g
                        size = POP_NEW_SIZE
                    } else {
                        val k = if (at >= POP_MS) 0f else Math.exp(-((at - POP_TURN_MS) / POP_GROW_MS).toDouble()).toFloat()
                        seen = 1f - (1f - POP_NEW_SEEN) * k
                        shift = POP_NEW_LEFT * k
                        size = 1f - (1f - POP_NEW_SIZE) * k
                    }
                    if (!underPictures && at > 0f) {
                        underPictures = true
                        for (l in lowers) if (looks[l] != null && l.layerType == View.LAYER_TYPE_NONE && !hasSurface(l)) l.setLayerType(View.LAYER_TYPE_HARDWARE, null)
                    }
                    for (l in lowers) {
                        val was = looks[l] ?: continue
                        l.translationX = -POP_NEW_SHIFT * w * shift
                        l.scaleX = was.sx * size; l.scaleY = was.sy * size
                        l.alpha = was.alpha * seen
                    }
                }
                // (both pages are finished pictures already in the frame of getting ready — see the clock — owner, 3 Dec 2026)
                lowers.forEach { ready(it, true); move(it); ice(it) }
                if (from != null) {
                    // the page you leave is still a view: it goes to the right on top, shrinking and fading
                    hold(from)
                    lift(from, zUp)
                    move(from)
                    val ups = upperExtras.filter { it !== from && it !== to }
                    // (they leave with the page: on screen until the move ends, as that page is)
                    ups.forEach { hold(it); lift(it, zUp - Ui.dp(1f)); move(it) }
                    val uppers = listOf(from) + ups
                    uppers.forEach { ready(it, true); ice(it) }
                    step = { t ->
                        val at = t * POP_MS
                        val p = if (t >= 1f) 1f else outQuad(at / POP_OLD_MS)
                        for (u in uppers) {
                            // (a web page is not resized or faded: it slides off the screen, as it did)
                            val was = looks[u]
                            if (was == null) { u.translationX = w * p; continue }
                            u.translationX = POP_OLD_SHIFT * w * p
                            val size = 1f - (1f - POP_OLD_SIZE) * p
                            u.scaleX = was.sx * size; u.scaleY = was.sy * size
                            u.alpha = was.alpha * (1f - p)
                        }
                        under(at)
                    }
                } else {
                    // the page you leave is gone (a web page): its picture goes the same way on top
                    val shot = snapshot?.let { BitmapDrawable(container.resources, it).apply { setBounds(0, 0, container.width, container.height) } }
                    if (shot == null) { ended = null; finish(); onEnd?.invoke(); return }
                    container.overlay.add(shot); overlays.add(shot)
                    overlayHost = container
                    val cw = container.width; val ch = container.height
                    step = { t ->
                        val at = t * POP_MS
                        val p = if (t >= 1f) 1f else outQuad(at / POP_OLD_MS)
                        val size = 1f - (1f - POP_OLD_SIZE) * p
                        val sw = (cw * size).toInt(); val sh = (ch * size).toInt()
                        val x = ((cw - sw) / 2f + POP_OLD_SHIFT * w * p).toInt(); val y = (ch - sh) / 2
                        shot.setBounds(x, y, x + sw, y + sh)
                        shot.alpha = (255f * (1f - p)).toInt().coerceIn(0, 255)
                        under(at)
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
            val stop = if (kind == Kind.POP || kind == Kind.REVEAL) freezeAt / 3f else freezeAt
            freezeAt = -1f
            frozen = true
            step(if (kind == Kind.REVEAL) ease(stop) else stop)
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
                step(ease(spent / ms))
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
        ticker = cb
        Choreographer.getInstance().postFrameCallback(cb)
        // (a move ends by itself at its time + 0.5 s at the latest; this only catches frames that never come)
        main.removeCallbacks(watchdog); main.postDelayed(watchdog, (ms + 2500f).toLong())
    }
}
