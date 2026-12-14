package app.truefind.android

import androidx.core.view.isNotEmpty

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import kotlin.math.hypot
import kotlin.math.min

/**
 * RECONNECT · Online Map (/reconnect-map) — the web's map view of SecretApp.jsx, native:
 * header (back · Online Map · credits), "Verified Boys & Girls Across India", the 3D Earth
 * (Near You / Online filters, full screen), "N People · M Online", the gliding strip of
 * people and the location promise. The bottom bar stays the web's own.
 */
@SuppressLint("ViewConstructor")
class SdMapPage(private val h: SecretHome) : FrameLayout(h.context) {
    private val scroll = ScrollView(context)
    private val col = vbox(context)
    private val planBox = FrameLayout(context)
    private val noticeBox = sdText(context, "", 15f, Rs.c("#166534"), bold = false)
    private val mapBox = object : FrameLayout(context) {
        // the white 4px frame on top of the map (outside the full screen)
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.WHITE }
        override fun dispatchDraw(c: Canvas) {
            super.dispatchDraw(c)
            if (!fullOn) { p.strokeWidth = Ui.dp(4f); val r = Ui.dp(26f); val i = Ui.dp(2f); c.drawRoundRect(i, i, width - i, height - i, r - i, r - i, p) }
        }
    }
    private val mapInner = FrameLayout(context)
    private var fullOn = false
    private val globe = GlobeMap(context, onOpen = { h.openProfile(it) },
        onGroup = { list, title -> allSheet(list, title) }, onFull = { setFull(!fullOn) }, say = { h.say(it) })
    private val spin = ProgressBar(context).apply { indeterminateTintList = android.content.res.ColorStateList.valueOf(Rs.c("#FF9BCB")) }
    private val empty = sdText(context, "", 14.5f, K.wine).apply { gravity = Gravity.CENTER; background = rounded(Rs.argb(240, 255, 255, 255), 16f); setPadding(dpi(14f), dpi(12f), dpi(14f), dpi(12f)) }
    private val filters = hbox(context, 8f)
    private val nearBtn = sdText(context, "Near You", 14.5f, K.wine)
    private val onlineBtn = sdText(context, "Online", 14.5f, K.wine)
    private val peopleBtn = LinearLayout(context)
    private val peopleText = sdText(context, "", 19f, Color.WHITE).oneLine()
    private val peopleDot = FrameLayout(context)
    private val strip = HorizontalScrollView(context)
    private val stripRow = LinearLayout(context)
    private var filter = "all"
    private var fullHost: FrameLayout? = null

    init {
        clipChildren = false
        scroll.isVerticalScrollBarEnabled = false
        scroll.overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
        scroll.isFillViewport = true
        addView(scroll, LayoutParams(-1, -1))
        col.setPadding(dpi(16f), dpi(10f), dpi(16f), dpi(34f))
        scroll.addView(col, LayoutParams(-1, -2))
        col.addView(h.pageHeader("Online Map"), lp(MATCH, WRAP))
        col.addView(h.pageSub("Verified Boys & Girls Across India"), lp(MATCH, WRAP, t = 3f))
        col.addView(planBox, lp(MATCH, WRAP, t = 8f))
        noticeBox.background = rounded(Rs.c("#F0FDF4"), 14f, 1f, Rs.argb(89, 22, 163, 74))
        noticeBox.setPadding(dpi(14f), dpi(11f), dpi(14f), dpi(11f)); noticeBox.gravity = Gravity.CENTER
        noticeBox.setOnClickListener { h.clearNotice() }
        col.addView(noticeBox, lp(MATCH, WRAP, t = 12f))

        // the map: rounded, white frame; full screen on the button
        mapBox.clipToOutline = true
        mapBox.outlineProvider = object : android.view.ViewOutlineProvider() { override fun getOutline(v: View, o: android.graphics.Outline) { if (fullOn) o.setRect(0, 0, v.width, v.height) else o.setRoundRect(0, 0, v.width, v.height, Ui.dp(26f)) } }
        // flat (no soft pink shadow under it: owner, 23 Nov night — clean between the map and the bar)
        mapBox.setBackgroundColor(Rs.c("#081125"))
        mapInner.addView(globe, LayoutParams(-1, -1))
        mapInner.addView(spin, LayoutParams(dpi(30f), dpi(30f), Gravity.CENTER))
        mapInner.addView(empty, LayoutParams(-1, -2, Gravity.TOP).apply { leftMargin = 0; rightMargin = 0 })
        // filters: Near You · Online (one at a time; tap again for everyone)
        styleFilter(nearBtn, Lucide.MapPin); styleFilter(onlineBtn, null)
        nearBtn.contentDescription = "Near You"; onlineBtn.contentDescription = "Online"
        nearBtn.press().onTap {
            if (filter != "near" && h.meNow == null) { h.say("Add your city in your profile to see people near you."); return@onTap }
            filter = if (filter == "near") "all" else "near"; render()
        }
        onlineBtn.press().onTap { filter = if (filter == "online") "all" else "online"; render() }
        filters.addView(nearBtn, lp(WRAP, dpi(42f))); filters.addView(onlineBtn, lp(WRAP, dpi(42f)))
        mapInner.addView(filters, LayoutParams(-2, -2, Gravity.TOP or Gravity.START).apply { setMargins(dpi(12f), dpi(12f), 0, 0) })
        mapBox.addView(mapInner, LayoutParams(-1, -1))
        val vw = resources.displayMetrics.widthPixels / Ui.density
        // a little taller, so India shows bigger (owner, 23 Nov night: "थोड़ा और बेहतरीन दिखाओ")
        col.addView(mapBox, lp(MATCH, dpi(min(vw * 1.32f, 620f)), t = 14f))
        mapInner.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> placeEmpty() }

        // everyone on the map: verified boys and girls, online first
        peopleBtn.orientation = LinearLayout.HORIZONTAL; peopleBtn.gravity = Gravity.CENTER_VERTICAL
        // green (owner, 20 Nov): the "N People · M Online" bar
        peopleBtn.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Rs.c("#22C55E"), Rs.c("#15924A"))).apply { cornerRadius = Ui.dp(29f); setStroke(dpi(2f), Color.WHITE) }
        peopleBtn.setPadding(dpi(22f), 0, dpi(18f), 0)
        peopleBtn.addView(peopleDot, lp(dpi(19f), dpi(19f), r = 12f))
        peopleText.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.dp((vw * .044f).coerceIn(15f, 19f)))
        peopleBtn.addView(peopleText, lp(0, WRAP, 1f))
        peopleBtn.addView(ImageView(context).apply { setImageDrawable(Icon(Lucide.ChevronRight, Color.WHITE, 24f)) }, lp(dpi(24f), dpi(24f), l = 12f))
        peopleBtn.press().onTap { allSheet(h.onlineNow ?: emptyList(), null) }
        col.addView(peopleBtn, lp(MATCH, dpi(58f), t = 14f))

        // the first 40 (online first) glide by on their own
        strip.isHorizontalScrollBarEnabled = false; strip.overScrollMode = View.OVER_SCROLL_NEVER; strip.clipToPadding = false
        stripRow.orientation = LinearLayout.HORIZONTAL
        stripRow.setPadding(dpi(16f), dpi(4f), dpi(16f), dpi(12f))
        strip.addView(stripRow)
        strip.setOnTouchListener { _, e -> if (e.actionMasked == MotionEvent.ACTION_DOWN || e.actionMasked == MotionEvent.ACTION_MOVE) pauseStrip(); false }
        col.addView(strip, lp(MATCH, WRAP, l = -16f, r = -16f, t = 16f))

        // privacy promise
        val promise = hbox(context, 10f).apply { background = rounded(Color.WHITE, 16f, 1f, K.line); setPadding(dpi(14f), dpi(12f), dpi(14f), dpi(12f)) }
        promise.addView(ImageView(context).apply { setImageDrawable(Icon(Lucide.ShieldCheck, Rs.c("#16a34a"), 22f)) }, lp(dpi(22f), dpi(22f)))
        val pt = android.text.SpannableStringBuilder()
        val b0 = pt.length; pt.append("Don't worry about your location."); pt.setSpan(android.text.style.ForegroundColorSpan(K.wine), b0, pt.length, 0)
        pt.setSpan(Compat.typefaceSpan(Ui.bold), b0, pt.length, 0)
        pt.append(" Your exact location is never shared — the map only shows the city you chose in your profile.")
        promise.addView(sdText(context, pt, 13.5f, K.sub, bold = false).lineHeight(1.25f), lp(0, WRAP, 1f))
        col.addView(promise, lp(MATCH, WRAP, t = 10f))
    }

    private fun styleFilter(t: TextView, icon: String?) {
        t.gravity = Gravity.CENTER_VERTICAL
        t.setPadding(dpi(13f), 0, dpi(if (icon != null) 16f else 15f), 0)
        t.elevation = Ui.dp(4f)
    }
    private fun paintFilters() {
        for ((t, on) in listOf(nearBtn to (filter == "near"), onlineBtn to (filter == "online"))) {
            t.background = rounded(if (on) K.pill else Rs.argb(240, 255, 255, 255), 21f)
            t.setTextColor(if (on) Color.WHITE else K.wine)
            t.compoundDrawablePadding = dpi(7f)
            if (t === nearBtn) t.setCompoundDrawablesWithIntrinsicBounds(Icon(Lucide.MapPin, if (on) Color.WHITE else K.rose, 17f), null, null, null)
            else t.setCompoundDrawablesWithIntrinsicBounds(DotDrawable(9f, if (on) 2f else 0f), null, null, null)
            (t as View).contentDescription = (if (t === nearBtn) "Near You" else "Online") + if (on) ", on" else ""
        }
    }

    /** a still green dot with an optional white ring (the filter's Dot) */
    private class DotDrawable(sizeDp: Float, private val ringDp: Float) : android.graphics.drawable.Drawable() {
        private val s = Ui.dpi(sizeDp + 2 * ringDp)
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        override fun getIntrinsicWidth() = s
        override fun getIntrinsicHeight() = s
        override fun draw(c: Canvas) {
            val b = bounds; val r = b.width() / 2f
            if (ringDp > 0) { p.color = Rs.argb(230, 255, 255, 255); c.drawCircle(b.exactCenterX(), b.exactCenterY(), r, p) }
            p.color = K.green; c.drawCircle(b.exactCenterX(), b.exactCenterY(), r - Ui.dp(ringDp), p)
        }
        override fun setAlpha(a: Int) {}
        override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }

    private fun placeEmpty() {
        // left 12%, right 12%, top 42%
        val w = mapInner.width; val hh = mapInner.height
        val lpE = empty.layoutParams as LayoutParams
        val side = (w * 0.12f).toInt(); val top = (hh * 0.42f).toInt()
        if (lpE.leftMargin != side || lpE.topMargin != top) { lpE.leftMargin = side; lpE.rightMargin = side; lpE.topMargin = top; empty.layoutParams = lpE }
    }

    // ═════════════ who shows on the map ═════════════
    private val mapPeople get() = h.onlineNow ?: emptyList()
    private val shownOnMap: List<JSONObject> get() {
        val all = mapPeople
        if (filter == "online") return all.filter { SdRules.liveOf(it) }
        val me = h.meNow
        if (filter == "near" && me != null) {
            val myGeo = SdRules.geoOf(SdRules.s(me, "city"), SdRules.s(me, "state"))
            val myXY = mapXY(myGeo[1], myGeo[0])
            val myState = SdRules.s(me, "state").lowercase()
            return all.filter { p ->
                (myState.isNotEmpty() && SdRules.s(p, "state").lowercase() == myState) || run {
                    val g = SdRules.geoOf(SdRules.s(p, "city"), SdRules.s(p, "state")); val xy = mapXY(g[1], g[0])
                    hypot(xy[0] - myXY[0], xy[1] - myXY[1]) < 66
                }
            }
        }
        return all
    }

    private var stripIds: List<String> = emptyList()
    fun render() {
        val shown = shownOnMap
        globe.me = h.meNow; globe.mine = h.mineNow
        globe.setPeople(shown)
        // plan line
        planBox.removeAllViews()
        h.planPill()?.let { planBox.addView(it, LayoutParams(-2, dpi(28f), Gravity.CENTER_HORIZONTAL)) }
        planBox.visibility = if (planBox.isNotEmpty()) VISIBLE else GONE
        noticeBox.text = h.noticeNow; noticeBox.visibility = if (h.noticeNow.isNotEmpty()) VISIBLE else GONE
        paintFilters()
        val loaded = h.onlineNow != null
        spin.visibility = if (loaded) GONE else VISIBLE
        empty.visibility = if (loaded && shown.isEmpty()) VISIBLE else GONE
        empty.text = when (filter) { "near" -> "No verified members near you yet."; "online" -> "No one's online right now — the map updates live."; else -> "No verified members on the map yet." }
        // N People · M Online
        val all = mapPeople; val onN = all.count { SdRules.liveOf(it) }
        peopleText.showLabel(R.string.label_sd_map_page_online, all.size, if (all.size == 1) "Person" else "People", onN)
        peopleBtn.contentDescription = "${all.size} verified people across India, $onN online now. Show everyone"
        peopleDot.removeAllViews()
        if (onN > 0) peopleDot.addView(LiveDot(context, 13f, 2.5f, Rs.argb(217, 255, 255, 255)), LayoutParams(-2, -2, Gravity.CENTER))
        else peopleDot.addView(View(context).apply { background = oval(Rs.c("#E1DAFF")) }, LayoutParams(dpi(13f), dpi(13f), Gravity.CENTER))
        // the strip
        strip.visibility = if (all.isNotEmpty()) VISIBLE else GONE
        val first = shown.take(40)
        val ids = first.map { it.optString("id") + SdRules.liveOf(it) }
        if (ids != stripIds) {
            stripIds = ids
            stripRow.removeAllViews()
            for ((i, p) in first.withIndex()) stripRow.addView(personCard(p), lp(cardW(), WRAP, l = if (i == 0) 0f else 12f))
        }
        restartStrip()
    }

    /** test shots only: the full-screen map, everyone, a filter, the end of the page */
    fun preview(what: String) {
        when (what) {
            "full" -> setFull(true)
            "all" -> allSheet(h.onlineNow ?: emptyList(), null)
            "near", "online" -> { filter = what; render() }
            "scroll" -> scroll.scrollTo(0, scroll.getChildAt(0).height)
            // closer in: state names and big cities, then towns, first names, highways and roads
            "zoom-north" -> globe.showAt(78.0, 27.6, 7.0)
            "zoom-haryana" -> globe.showAt(76.7, 29.1, 16.0)
            "zoom-delhi" -> globe.showAt(77.15, 28.62, 40.0)
            "zoom-south" -> globe.showAt(78.0, 14.5, 6.0)
            // all of India (24 Nov): capitals, states, towns, districts at each zoom — on the page and full screen
            "india" -> globe.showAt(80.5, 22.6, 2.6)
            "india-city" -> globe.showAt(77.2, 28.6, 4.2)
            else -> if (what.startsWith("full-")) {
                setFull(true)
                val at = when (what) {
                    "full-india" -> doubleArrayOf(81.5, 22.8, 3.4); "full-north" -> doubleArrayOf(79.0, 28.0, 8.5)
                    "full-up" -> doubleArrayOf(80.9, 26.9, 20.0); "full-close" -> doubleArrayOf(80.95, 26.85, 55.0)
                    "full-ne" -> doubleArrayOf(92.6, 25.6, 8.5); "full-south" -> doubleArrayOf(78.0, 12.6, 7.5)
                    "full-ladakh" -> doubleArrayOf(76.2, 33.6, 7.0); else -> doubleArrayOf(80.5, 22.6, 3.4)
                }
                globe.postDelayed({ globe.showAt(at[0], at[1], at[2]) }, 1400)
            }
        }
    }

    fun setActive(on: Boolean) { globe.active = on; if (!on) { setFull(false); stopStrip() } else restartStrip() }

    /** full screen: the map leaves the page and covers the whole phone (the bottom bar too) */
    fun setFull(on: Boolean) {
        if (on == fullOn) return
        fullOn = on
        globe.full = on
        (mapInner.parent as? ViewGroup)?.removeView(mapInner)
        if (on) {
            val f = FrameLayout(context).apply { setBackgroundColor(Rs.c("#081125")); isClickable = true; elevation = Ui.dp(60f) }
            f.addView(mapInner, LayoutParams(-1, -1))
            h.hostRoot.addView(f, LayoutParams(-1, -1))
            fullHost = f
        } else {
            fullHost?.let { (it.parent as? ViewGroup)?.removeView(it) }
            fullHost = null
            mapBox.addView(mapInner, LayoutParams(-1, -1))
        }
        mapBox.invalidateOutline(); mapBox.invalidate()
    }
    val isFull get() = fullOn

    // ═════════════ person card (photo, "Tanvi J.", city, Online / last seen) ═════════════
    private fun cardW(): Int {
        val vw = min(resources.displayMetrics.widthPixels / Ui.density, 480f)
        return dpi(((vw - 68f) / 4f).coerceIn(82f, 112f))
    }
    private fun personCard(p: JSONObject): View {
        val live = SdRules.liveOf(p)
        val card = vbox(context).apply { background = rounded(Color.WHITE, 18f, 1f, K.line); setPadding(dpi(3f), dpi(8f), dpi(3f), dpi(3f)) }
        // a round photo with a soft pink ring (owner, 20 Nov: the photos are circles)
        val w = cardW() - dpi(6f)
        val d = (w - dpi(14f)).coerceAtLeast(dpi(40f))
        val photo = FrameLayout(context)
        val ringV = FrameLayout(context).apply { background = oval(Rs.c("#FFE1EF"), 2f, Rs.c("#F7A8CB")); setPadding(dpi(3f), dpi(3f), dpi(3f), dpi(3f)) }
        val img = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true; outlineProvider = SD_CIRCLE_OUTLINE; setBackgroundColor(Rs.c("#F6D6E6")) }
        val raws = listOf(SdRules.s(p, "photo_thumb"), SdRules.s(p, "photo", "profile_picture")).filter { it.isNotBlank() }
        val demo = Demo.cover(p, d, d)
        if (demo != null) img.setImageBitmap(demo)
        else Photos.cachedCover(raws, d, d)?.let { img.setImageBitmap(it) } ?: Photos.loadCover(raws, d, d) { b -> if (b != null) img.setImageBitmap(b) }
        ringV.addView(img, LayoutParams(-1, -1))
        photo.addView(ringV, LayoutParams(d, d, Gravity.CENTER_HORIZONTAL))
        card.addView(photo, lp(MATCH, d))
        val dot = View(context).apply { background = oval(if (live) Rs.c("#34C759") else Rs.c("#9CA5BB"), 2.5f, Color.WHITE); elevation = Ui.dp(3f); outlineProvider = null }
        val texts = vbox(context, 1f, Gravity.CENTER_HORIZONTAL).apply { setPadding(dpi(3f), dpi(7f), dpi(3f), dpi(6f)) }
        texts.addView(sdText(context, shortName(SdRules.s(p, "name", "full_name")), 14f, K.wine2).oneLine().apply { gravity = Gravity.CENTER }, lp(MATCH, WRAP))
        val city = SdRules.cityOf(p)
        if (city.isNotEmpty()) texts.addView(sdText(context, city, 12f, K.sub, bold = false).oneLine().icon(Icon(Lucide.MapPin, K.rose, 11f), 3f), lp(WRAP, WRAP))
        texts.addView(sdText(context, if (live) "Online" else SdRules.seenText(p).removePrefix("Last seen "), 11.5f, if (live) Rs.c("#15803D") else K.soft).oneLine().apply { gravity = Gravity.CENTER }, lp(MATCH, WRAP))
        card.addView(texts, lp(MATCH, WRAP))
        val wrap = FrameLayout(context).apply { clipChildren = false }
        wrap.addView(card, LayoutParams(-1, -2))
        // the status dot sits on the circle's lower right
        wrap.addView(dot, LayoutParams(dpi(14f), dpi(14f)).apply {
            val cx = dpi(3f) + w / 2 + (d * 0.354f).toInt(); val cy = dpi(8f) + d / 2 + (d * 0.354f).toInt()
            leftMargin = cx - dpi(7f); topMargin = cy - dpi(7f)
        })
        wrap.contentDescription = "${SdRules.s(p, "name")}, ${SdRules.s(p, "age")}, $city, ${SdRules.seenText(p)}"
        wrap.press().onTap { h.openProfile(p) }
        return wrap
    }
    private fun roundOutline(r: Float) = object : android.view.ViewOutlineProvider() { override fun getOutline(v: View, o: android.graphics.Outline) { o.setRoundRect(0, 0, v.width, v.height, Ui.dp(r)) } }

    // glides right-to-left on its own; any touch pauses it, it resumes a few seconds later
    private val main = Handler(Looper.getMainLooper())
    private var stripPaused = false
    private val resume = Runnable { stripPaused = false }
    private val glide = object : Runnable {
        override fun run() {
            main.postDelayed(this, 2800)
            if (stripPaused || !strip.isShown || stripRow.width <= strip.width + dpi(4f)) return
            val step = cardW() + dpi(12f)
            if (strip.scrollX + strip.width >= stripRow.width - dpi(6f)) strip.smoothScrollTo(0, 0) else strip.smoothScrollBy(step, 0)
        }
    }
    private fun restartStrip() { main.removeCallbacks(glide); if (!GlobeMap.REDUCED) main.postDelayed(glide, 2800) }
    private fun stopStrip() { main.removeCallbacks(glide) }
    private fun pauseStrip() { stripPaused = true; main.removeCallbacks(resume); main.postDelayed(resume, 4500) }

    // ═════════════ everyone on the map (or one city's group): online first ═════════════
    fun allSheet(people: List<JSONObject>, title: String?) {
        val list = people.filter { SdRules.liveOf(it) } + people.filter { !SdRules.liveOf(it) }
        val liveN = list.count { SdRules.liveOf(it) }
        val panel = vbox(context).apply { background = K.sheet(); setPadding(dpi(16f), dpi(10f), dpi(16f), dpi(22f)) }
        panel.addView(View(context).apply { background = rounded(Rs.c("#F2C3D8"), 3f) }, lp(dpi(44f), dpi(5f), b = 12f, gravity = Gravity.CENTER_HORIZONTAL))
        val head = hbox(context, 10f)
        if (liveN > 0) head.addView(LiveDot(context, 10f)) else head.addView(View(context).apply { background = oval(Rs.c("#9CA5BB")) }, lp(dpi(10f), dpi(10f)))
        val t = vbox(context)
        t.addView(sdText(context, title ?: "${list.size} verified across India", 22f, K.wine, serif = true))
        t.addView(sdText(context, "$liveN online now · ${list.size - liveN} offline", 13.5f, K.sub, bold = false), lp(WRAP, WRAP, t = 2f))
        head.addView(t, lp(0, WRAP, 1f))
        var close: () -> Unit = {}
        head.addView(ImageView(context).apply { setImageDrawable(Icon(Lucide.X, K.wine, 24f)); scaleType = ImageView.ScaleType.CENTER; contentDescription = "Close" }.onTap { close() }, lp(dpi(44f), dpi(44f)))
        panel.addView(head, lp(MATCH, WRAP, b = 14f))
        if (list.isEmpty()) panel.addView(sdText(context, "No verified members here yet.", 15f, K.sub, bold = false).apply { gravity = Gravity.CENTER }, lp(MATCH, WRAP, t = 10f, b = 10f))
        val cols = 3
        val gap = dpi(10f)
        val tileW = (resources.displayMetrics.widthPixels - dpi(32f) - gap * (cols - 1)) / cols
        val tileH = (tileW / 0.78f).toInt()
        var row: LinearLayout? = null
        for ((i, p) in list.withIndex()) {
            if (i % cols == 0) { row = hbox(context, 10f, Gravity.TOP); panel.addView(row, lp(MATCH, WRAP, t = if (i == 0) 0f else 10f)) }
            row!!.addView(tile(p, tileW, tileH) { close(); h.openProfile(p) }, lp(tileW, tileH))
        }
        close = h.layer.sheet(panel, z = 85f, maxVh = 0.86f)
    }
    private fun tile(p: JSONObject, w: Int, hh: Int, onClick: () -> Unit): View {
        val live = SdRules.liveOf(p)
        val f = FrameLayout(context).apply {
            background = rounded(Rs.c("#F6D6E6"), 16f, 3f, Color.WHITE); clipToOutline = true; outlineProvider = roundOutline(16f); elevation = Ui.dp(3f)
            setPadding(dpi(3f), dpi(3f), dpi(3f), dpi(3f))
        }
        val img = ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
        val raws = listOf(SdRules.s(p, "photo", "profile_picture")).filter { it.isNotBlank() }
        val demo = Demo.cover(p, w, hh)
        if (demo != null) img.setImageBitmap(demo) else Photos.cachedCover(raws, w, hh)?.let { img.setImageBitmap(it) } ?: Photos.loadCover(raws, w, hh) { b -> if (b != null) img.setImageBitmap(b) }
        f.addView(img, LayoutParams(-1, -1))
        f.addView(object : View(context) {
            val pp = Paint()
            override fun onSizeChanged(w2: Int, h2: Int, ow: Int, oh: Int) { pp.shader = LinearGradient(0f, 0f, 0f, h2.toFloat(), intArrayOf(Rs.argb(0, 122, 0, 54), Rs.argb(0, 122, 0, 54), Rs.argb(230, 92, 0, 40)), floatArrayOf(0f, .42f, 1f), Shader.TileMode.CLAMP) }
            override fun onDraw(c: Canvas) { c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), pp) }
        }, LayoutParams(-1, -1))
        val tx = vbox(context).apply { setPadding(dpi(4f), 0, dpi(3f), dpi(3f)) }
        val nameRow = hbox(context, 5f)
        if (live) nameRow.addView(LiveDot(context, 7f)) else nameRow.addView(View(context).apply { background = oval(Rs.c("#C4CDE1")) }, lp(dpi(7f), dpi(7f)))
        nameRow.addView(sdText(context, SdRules.firstName(SdRules.s(p, "name", "full_name")) + SdRules.s(p, "age").let { if (it.isNotEmpty()) ", $it" else "" }, 15f, Color.WHITE).oneLine(), lp(0, WRAP, 1f))
        tx.addView(nameRow, lp(MATCH, WRAP))
        val city = SdRules.cityOf(p)
        if (city.isNotEmpty()) tx.addView(sdText(context, city, 12f, Rs.argb(224, 255, 255, 255), bold = false).oneLine(), lp(MATCH, WRAP))
        tx.addView(sdText(context, SdRules.seenText(p), 11.5f, if (live) Rs.c("#86EFAC") else Rs.argb(191, 255, 255, 255)).oneLine(), lp(MATCH, WRAP))
        f.addView(tx, LayoutParams(-1, -2, Gravity.BOTTOM))
        f.contentDescription = "${SdRules.s(p, "name")}, $city, ${SdRules.seenText(p)}"
        f.press().onTap { onClick() }
        return f
    }

    companion object {
        fun shortName(n: String): String {
            val w = n.ifBlank { "Member" }.trim().split(Regex("\\s+"))
            return if (w.size > 1) "${w[0]} ${w[w.size - 1][0]}." else w[0]
        }
    }
}

/** a round photo's outline (the map's people cards) */
private val SD_CIRCLE_OUTLINE = object : android.view.ViewOutlineProvider() { override fun getOutline(v: View, o: android.graphics.Outline) { o.setOval(0, 0, v.width, v.height) } }
