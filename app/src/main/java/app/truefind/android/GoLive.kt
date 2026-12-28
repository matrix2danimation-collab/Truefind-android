package app.truefind.android

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.lifecycle.LifecycleOwner
import org.json.JSONObject

/**
 * Starting a live (owner, 28 Dec 2026, his approved pictures 1–6, after YouTube's way): the white + on the Live page opens this
 * page — the camera at once, Flip / Mic / Camera at the top right, under it the live's name (filled in already) with Edit, a white
 * "Go live", and the three kinds at the foot: Live Dance · Live Talk · Live Singing. Go live counts 3, 2, 1 and the live starts.
 * Nothing has to be typed. (Before: a long form in a sheet.)
 */
@SuppressLint("ViewConstructor")
class GoLivePage(ctx: Context, private val screen: LiveRoomsScreen, private val home: JSONObject, private val want: Want) : FrameLayout(ctx) {
    /** what opens it: Home's lounge cards fill in a name and a category, the Singing list its own kind */
    class Want(val name: String = "", val cats: List<String> = emptyList(), val kind: String = "talk")

    companion object {
        const val FLIP = "M11 19H4a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2h5 M13 5h7a2 2 0 0 1 2 2v10a2 2 0 0 1-2 2h-5 M9 12a3 3 0 1 0 6 0a3 3 0 1 0 -6 0z M18 22l-3-3 3-3 M6 2l3 3-3 3"
        const val PEN = "M21.174 6.812a1 1 0 0 0-3.986-3.987L3.842 16.174a2 2 0 0 0-.5.83l-1.321 4.352a.5.5 0 0 0 .623.622l4.353-1.32a2 2 0 0 0 .83-.497z M15 5l4 4"
        const val TAG = "M12.586 2.586A2 2 0 0 0 11.172 2H4a2 2 0 0 0-2 2v7.172a2 2 0 0 0 .586 1.414l8.704 8.704a2.426 2.426 0 0 0 3.42 0l6.58-6.58a2.426 2.426 0 0 0 0-3.42z M7.5 7.5L7.51 7.5"
        const val GLOBE = "M2 12a10 10 0 1 0 20 0a10 10 0 1 0 -20 0z M12 2a14.5 14.5 0 0 0 0 20 14.5 14.5 0 0 0 0-20 M2 12h20"
        const val SING_CAT = "Music"
        /** chosen on the camera page: my live (or dance) begins with the mic / the camera off; read once by its page */
        private var startMuted = false
        private var startCamOff = false
        fun takeStart(): Pair<Boolean, Boolean> { val p = Pair(startMuted, startCamOff); startMuted = false; startCamOff = false; return p }
    }

    private val main = Handler(Looper.getMainLooper())
    private val my = home.optJSONObject("me")
    private val mine = home.optJSONObject("my_room")
    private fun strings(key: String) = home.optJSONArray(key)?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }?.ifEmpty { null }
    private val cats = (strings("categories") ?: LK.CATEGORIES).filter { it != SING_CAT }
    private val langs = strings("languages") ?: LK.LANGUAGES
    private val first = DK.first(my?.optString("name")).ifEmpty { "My" }

    // ── what will go live ──
    private var kind = want.kind        // talk · sing · dance
    private val sing get() = kind == "sing"
    private val dance get() = kind == "dance"
    /** how a dance goes: solo, two dancers … (two by themselves unless Edit says otherwise) */
    private var mode = "battle"
    private var danceName = if (first == "My") "My dance" else "$first’s dance"
    /** a name for each kind: a talk named after singing would become a singing room */
    private var talkName = want.name.ifEmpty { mine?.optString("name").orEmpty().takeIf { it.length >= 3 && !liveIsSinging(JSONObject().put("name", it)) } ?: if (first == "My") "My live" else "$first’s live" }
    private var singName = mine?.optString("name").orEmpty().takeIf { it.length >= 3 && mine?.let { m -> liveIsSinging(m) } == true } ?: if (first == "My") "My singing room" else "$first’s singing room"
    private var name: String
        get() = if (dance) danceName else if (sing) singName else talkName
        set(v) { if (dance) danceName = v else if (sing) singName = v else talkName = v }
    private var about = mine?.optString("description").orEmpty()
    private var category = want.cats.firstOrNull { cats.contains(it) } ?: mine?.optString("category")?.takeIf { cats.contains(it) } ?: cats.firstOrNull() ?: "Chat"
    private var language = mine?.optString("language")?.takeIf { langs.contains(it) } ?: langs.firstOrNull() ?: "Hindi"
    private var back = false
    private var micOff = false
    private var camOff = false

    private var cam: PracticeCam? = null
    private val camBox = FrameLayout(ctx)
    private val offCover = LinearLayout(ctx)
    private val offText = Ui.text(ctx, "", 15f, Color.WHITE, false)
    private val allow = One.btn(ctx, "Allow camera", "second") { openCamera(true) }
    private val title = DK.t(ctx, "", 17f, Color.WHITE)
    private val sub = DK.t(ctx, "", 13f, Ui.ca("#ffffff", 0.9f), false)
    private val tabs = LinkedHashMap<String, TextView>()
    private val micTool: Tool; private val camTool: Tool; private val flipTool: Tool
    private val chrome = FrameLayout(ctx)          // everything but the camera, away during the count
    private val count = CountDown(ctx)
    private var closed = false
    private var starting = false

    init {
        setBackgroundColor(Ui.c("#17131F"))
        isClickable = true
        addView(camBox, DK.flp())
        // the camera off (or not allowed): the person's face on the dark page
        offCover.apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
            setBackgroundColor(Ui.c("#17131F"))
            addView(AvatarView(ctx, 112f, Ui.ca("#ffffff", 0.5f), 2f).apply { set(my?.optString("photo")) })
            addView(offText.apply { gravity = Gravity.CENTER }, DK.llp(DK.WRAP, DK.WRAP, t = 16f))
            addView(allow, DK.llp(DK.WRAP, Ui.dpi(44f), t = 16f))
            setPadding(Ui.dpi(30f), 0, Ui.dpi(30f), Ui.dpi(90f))
            visibility = View.GONE
        }
        addView(offCover, DK.flp())
        addView(shade(true), DK.flp(DK.MATCH, Ui.dpi(170f), Gravity.TOP))
        addView(shade(false), DK.flp(DK.MATCH, Ui.dpi(320f), Gravity.BOTTOM))

        chrome.addView(DK.iconButton(ctx, DIcon(DIcon.X, Color.WHITE, 27f, stroke = 2.3f), 48f, GradientDrawable(), "Close").apply { setOnClickListener { screen.nav.back() } },
            DK.flp(Ui.dpi(48f), Ui.dpi(48f), Gravity.TOP or Gravity.START, l = 6f, t = 8f))
        flipTool = Tool(FLIP, "Flip") { flip() }
        micTool = Tool(DIcon.MIC, "Mic on") { micOff = !micOff; paint() }
        camTool = Tool(DIcon.VIDEO, "Camera on") { camOff = !camOff; if (camOff) closeCamera() else openCamera(false); paint() }
        chrome.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            listOf(flipTool, micTool, camTool).forEach { addView(it, DK.llp(Ui.dpi(76f), Ui.dpi(60f))) }
        }, DK.flp(DK.WRAP, DK.WRAP, Gravity.TOP or Gravity.END, t = 10f, r = 4f))

        val foot = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val info = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        info.addView(AvatarView(ctx, 44f).apply { set(my?.optString("photo")) })
        info.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(title); addView(sub, DK.llp(t = 2f))
        }, DK.llp(0, DK.WRAP, 1f, l = 11f, r = 10f))
        info.addView(Ui.text(ctx, "Edit", 14f, Color.WHITE).apply {
            gravity = Gravity.CENTER_VERTICAL; background = DK.pill(Ui.ca("#ffffff", 0.24f)); setPadding(Ui.dpi(14f), 0, Ui.dpi(16f), 0)
            setCompoundDrawablesRelativeWithIntrinsicBounds(DIcon(PEN, Color.WHITE, 15f, stroke = 2.2f), null, null, null); compoundDrawablePadding = Ui.dpi(7f)
            isClickable = true; contentDescription = "Edit details"; setOnClickListener { edit() }; Ui.pressable(this, .96f)
        }, DK.llp(DK.WRAP, Ui.dpi(40f)))
        foot.addView(info, DK.llp())
        foot.addView(Ui.text(ctx, "Go live", 17f, Ui.c("#0F0F0F")).apply {
            gravity = Gravity.CENTER; background = DK.pill(Color.WHITE); isClickable = true; contentDescription = "Go live"
            setOnClickListener { begin() }; Ui.pressable(this, .97f)
        }, DK.llp(DK.MATCH, Ui.dpi(One.BTN), t = 18f))
        fun tab(s: String, on: () -> Unit) = Ui.text(ctx, s, 14.5f, Color.WHITE).apply {
            gravity = Gravity.CENTER; setPadding(Ui.dpi(13f), 0, Ui.dpi(13f), 0); isClickable = true; contentDescription = s; setOnClickListener { on() }
        }
        for ((k, s) in listOf("dance" to "Live Dance", "talk" to "Live Talk", "sing" to "Live Singing")) tabs[k] = tab(s) { kind = k; paint() }
        foot.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            tabs.values.forEach { addView(it, DK.llp(DK.WRAP, Ui.dpi(40f), l = 2f, r = 2f)) }
        }, DK.llp(t = 12f))
        chrome.addView(foot, DK.flp(DK.MATCH, DK.WRAP, Gravity.BOTTOM, l = 16f, r = 16f, b = 14f))
        addView(chrome, DK.flp())
        count.visibility = View.GONE
        addView(count, DK.flp())
        paint()
    }

    private fun shade(top: Boolean) = View(context).apply {
        val c = intArrayOf(Ui.ca("#000000", if (top) .45f else 0f), Ui.ca("#000000", if (top) 0f else .75f))
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, c)
    }

    /** a sign with its word under it (Flip · Mic · Camera) */
    private inner class Tool(icon: String, label: String, tap: () -> Unit) : LinearLayout(context) {
        private val img = ImageView(context)
        private val word = Ui.text(context, "", 11.5f, Color.WHITE)
        init {
            orientation = VERTICAL; gravity = Gravity.CENTER; isClickable = true
            addView(img, DK.llp(Ui.dpi(26f), Ui.dpi(26f)))
            word.setShadowLayer(Ui.dp(3f), 0f, Ui.dp(1f), Ui.ca("#000000", .5f)); word.isSingleLine = true
            addView(word, DK.llp(DK.WRAP, DK.WRAP, t = 4f))
            setOnClickListener { tap() }
            show(icon, label)
        }
        fun show(icon: String, label: String) { img.setImageDrawable(DIcon(icon, Color.WHITE, 26f, stroke = 2.1f)); word.text = label; contentDescription = label }
    }

    private fun paint() {
        title.text = name
        sub.text = if (dance) DK.mode(mode).let { "${it.label} · $language · entry ${it.fee} coins" } else if (sing) "Singing · $language · ${LK.SING_SEATS} seats" else "$category · $language · ${LK.VIDEO_SEATS} seats"
        tabs.forEach { (k, t) -> t.background = if (k == kind) DK.pill(Ui.ca("#ffffff", .26f)) else null; t.isSelected = k == kind }
        micTool.show(if (micOff) DIcon.MIC_OFF else DIcon.MIC, if (micOff) "Mic off" else "Mic on")
        camTool.show(if (camOff) DIcon.VIDEO_OFF else DIcon.VIDEO, if (camOff) "Camera off" else "Camera on")
        flipTool.alpha = if (camOff) .45f else 1f
        if (camOff) { offText.text = "Your camera is off"; allow.visibility = View.GONE; offCover.visibility = View.VISIBLE }
    }

    // ───────────────────────── the camera ─────────────────────────
    fun start() { CfLounge.warm(context); CfLounge.backCam = false; openCamera(false) }

    private fun openCamera(asked: Boolean) {
        screen.nav.askCameraMic { ok ->
            if (closed || camOff) return@askCameraMic
            if (!ok) {
                offText.text = "Allow the camera and the microphone to go live"; allow.visibility = View.VISIBLE; offCover.visibility = View.VISIBLE
                if (asked) screen.showToast("Allow them in your phone’s Settings › Apps › True Find")
                return@askCameraMic
            }
            closeCamera()
            offCover.visibility = View.GONE
            cam = PracticeCam(context, context as? LifecycleOwner).also { camBox.addView(it.view, DK.flp()); it.setBack(back); it.start() }
        }
    }
    private fun closeCamera() { cam?.stop(); cam = null; camBox.removeAllViews() }
    private fun flip() { if (camOff) return; back = !back; cam?.setBack(back) }

    /** the page is gone: the camera goes with it */
    fun close() { closed = true; main.removeCallbacksAndMessages(null); count.stop(); closeCamera() }

    /** phone back: the count stops first */
    fun onBack(): Boolean {
        if (starting) return true
        if (count.visibility == View.VISIBLE) { cancel(); return true }
        return false
    }

    // ───────────────────────── Edit details ─────────────────────────
    private fun edit() {
        val ctx = context
        val s = LiveSheets.sheet(screen, "Edit details")
        LiveSheets.label(s.body, "Title", 2f)
        val nameIn = LiveSheets.input(ctx, "Name your live", 40).apply { setText(name); contentDescription = "Title" }
        s.body.addView(nameIn, DK.llp(DK.MATCH, Ui.dpi(48f)))
        if (!dance) LiveSheets.label(s.body, "Description (optional)")
        val aboutIn = LiveSheets.input(ctx, "Tell people what this live is about", 180, 2).apply { setText(about); contentDescription = "Description" }
        if (!dance) s.body.addView(aboutIn, DK.llp(DK.MATCH, DK.WRAP))
        var cat = category; var lang = language; var how = mode
        val money = DK.t(ctx, "", 13.5f, One.DEEP, false, 0).apply { background = One.soft(14f); setPadding(Ui.dpi(13f), Ui.dpi(11f), Ui.dpi(13f), Ui.dpi(11f)); setLineSpacing(0f, 1.2f) }
        // 10 coins = ₹2, for an entry as for a gift (the server's own share: functions/liveDance)
        fun price() { val fee = DK.mode(how).fee; money.text = ctx.getString(R.string.label_dance_go_live_money, fee, fee / 5) }
        /** a line with its sign; a tap opens its choices under it */
        fun line(icon: String, label: String, value: String, options: List<String>, picked: (String) -> Unit) {
            val v = Ui.text(ctx, value, 16f, One.INK, false)
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = Ui.dpi(58f) }
            row.addView(ImageView(ctx).apply { setImageDrawable(DIcon(icon, One.INK, 22f, stroke = 1.9f)) }, DK.llp(Ui.dpi(22f), Ui.dpi(22f), l = 3f, r = 16f))
            row.addView(LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; addView(Ui.text(ctx, label, 12.5f, One.SUB, false)); addView(v, DK.llp(DK.WRAP, DK.WRAP, t = 2f)) }, DK.llp(0, DK.WRAP, 1f))
            s.body.addView(row, DK.llp(t = 4f))
            if (options.isEmpty()) return
            val open = ImageView(ctx).apply { setImageDrawable(DIcon(DIcon.CHEVRON_RIGHT, One.HINT, 19f)) }
            row.addView(open, DK.llp(Ui.dpi(19f), Ui.dpi(19f)))
            val chips = LiveSheets.chipRow(s.body, options, value) { v.text = it; picked(it) }
            chips.visibility = View.GONE
            row.isClickable = true; row.contentDescription = "$label: $value"
            row.setOnClickListener { val on = chips.visibility != View.VISIBLE; chips.visibility = if (on) View.VISIBLE else View.GONE; open.rotation = if (on) 90f else 0f }
        }
        if (dance) {
            val modes = listOf("solo", "battle", "duo", "team")
            line(DIcon.USERS, "Dance", DK.mode(how).label, modes.map { DK.mode(it).label }) { l -> how = modes.first { DK.mode(it).label == l }; price() }
        } else if (!sing) line(TAG, "Category", cat, cats) { cat = it }
        line(GLOBE, "Language", lang, langs) { lang = it }
        if (dance) { price(); s.body.addView(money, DK.llp(t = 8f)) }
        else line(DIcon.USERS, "Who can join you", "Up to ${if (sing) LK.SING_SEATS else LK.VIDEO_SEATS} people, you choose", emptyList()) {}
        val err = DK.t(ctx, "", 14f, One.RED, true, 0).apply { visibility = View.GONE }
        s.body.addView(err, DK.llp(t = 8f))
        s.body.addView(One.btn(ctx, "Save") {
            val n = nameIn.text.toString().trim()
            if (n.length < 3) { err.text = "Write at least 3 letters for the title."; err.visibility = View.VISIBLE; return@btn }
            name = n; about = aboutIn.text.toString().trim(); category = cat; language = lang; mode = how
            paint(); s.hideKeyboard(); s.close()
        }, DK.llp(DK.MATCH, Ui.dpi(One.BTN), t = 14f))
        s.body.addView(DK.t(ctx, if (dance) "Dress and dance decently. Numbers, links, IDs and adult content are not allowed." else "Keep it respectful. Numbers, links, IDs and adult content are not allowed.", 12.5f, One.SUB, false, 0).apply { gravity = Gravity.CENTER }, DK.llp(t = 10f))
        screen.sheets.open(s)
    }

    // ───────────────────────── 3, 2, 1 ─────────────────────────
    private fun begin() {
        if (starting || count.visibility == View.VISIBLE) return
        screen.nav.askCameraMic { ok ->
            if (closed) return@askCameraMic
            if (!ok) { openCamera(true); return@askCameraMic }
            if (cam == null && !camOff) openCamera(false)
            chrome.visibility = View.INVISIBLE
            count.visibility = View.VISIBLE
            count.run({ cancel() }) { goLive() }
        }
    }
    private fun cancel() { count.stop(); count.visibility = View.GONE; chrome.visibility = View.VISIBLE }

    private fun goLive() {
        if (closed || starting) return
        starting = true
        count.waiting()
        if (dance) {
            DanceApi.call("go_live", JSONObject().put("mode", mode).put("title", name).put("language", language)) { r -> answered(r.ok, r.data, "/dance/", { r.text("Could not start the live. Try again.") }) { id, f -> DanceApi.call("end", JSONObject().put("room_id", id)) { f() } } }
            return
        }
        // rtc "cf": this app carries the live's video through Cloudflare (owner, 8 Dec 2026)
        val body = JSONObject().put("mode", "video").put("name", name).put("category", if (sing) SING_CAT else category).put("language", language).put("description", about).put("rtc", "cf")
        LiveApi.call("go_live", body) { r -> answered(r.ok, r.data, "/live/", { r.text("Could not start the live. Try again.") }) { id, f -> LiveApi.call("end", JSONObject().put("room_id", id)) { f() } } }
    }
    /** the server answered: into my live at [path], or back to the camera with the reason */
    private fun answered(ok: Boolean, d: JSONObject, path: String, why: () -> String, end: (String, () -> Unit) -> Unit) {
        starting = false
        val id = d.optJSONObject("room")?.optString("id").orEmpty()
        if (closed) {
            // left the page while the server was answering: a live nobody is in ends at once
            if (ok && id.isNotEmpty()) end(id) { screen.loadHome() }
            return
        }
        if (!ok || id.isEmpty()) { cancel(); screen.showToast(why()); return }
        closeCamera()   // (the live opens the same camera itself)
        CfLounge.backCam = back && !camOff
        startMuted = micOff; startCamOff = camOff
        screen.loadHome()
        screen.nav.replace(path + id)
    }

    /** test phone: Edit open / the count standing at 3 */
    fun preview(what: String) { when (what) { "edit" -> edit(); "count" -> begin(); "dance" -> { kind = "dance"; paint() } } }

    /** the ring running round the number, "Going live…", Cancel */
    @SuppressLint("ViewConstructor")
    private class CountDown(ctx: Context) : FrameLayout(ctx) {
        private val main = Handler(Looper.getMainLooper())
        private var part = 0f
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = Ui.dp(5f); strokeCap = Paint.Cap.ROUND }
        private val ring = object : View(ctx) {
            override fun onDraw(c: Canvas) {
                val g = line.strokeWidth
                line.color = Ui.ca("#ffffff", .28f); c.drawOval(g, g, width - g, height - g, line)
                line.color = Color.WHITE; c.drawArc(g, g, width - g, height - g, -90f, 360f * part, false, line)
            }
        }
        private val num = One.title(ctx, "3", 84f, Color.WHITE).apply { gravity = Gravity.CENTER; includeFontPadding = false }
        private val spin = DotsSpinner(ctx, Color.WHITE).apply { visibility = View.GONE }
        private val head = One.title(ctx, "Going live…", 24f, Color.WHITE)
        private val cancel = Ui.text(ctx, "Cancel", 15.5f, Color.WHITE).apply { gravity = Gravity.CENTER; background = DK.pill(Ui.ca("#ffffff", .26f)); isClickable = true; contentDescription = "Cancel" }
        private var run: ValueAnimator? = null
        private var ticks: List<Runnable> = emptyList()

        init {
            setBackgroundColor(Ui.ca("#000000", .45f)); isClickable = true
            val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
            col.addView(FrameLayout(ctx).apply {
                addView(ring, DK.flp()); addView(num, DK.flp()); addView(spin, DK.flp(Ui.dpi(40f), Ui.dpi(40f), Gravity.CENTER))
            }, DK.llp(Ui.dpi(170f), Ui.dpi(170f)))
            col.addView(head, DK.llp(DK.WRAP, DK.WRAP, t = 22f))
            col.addView(Ui.text(ctx, "Smile! You are about to go live.", 14.5f, Color.WHITE, false), DK.llp(DK.WRAP, DK.WRAP, t = 7f))
            addView(col, DK.flp(DK.MATCH, DK.WRAP, Gravity.TOP, t = 130f))
            addView(cancel, DK.flp(Ui.dpi(130f), Ui.dpi(46f), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, b = 52f))
        }
        fun run(onCancel: () -> Unit, done: () -> Unit) {
            stop()
            num.visibility = View.VISIBLE; spin.visibility = View.GONE; cancel.visibility = View.VISIBLE; num.text = "3"; part = 0f
            cancel.setOnClickListener { onCancel() }
            // (the count goes by the clock, so it is the same when the phone's animations are off)
            ticks = listOf(Runnable { num.text = "2" }, Runnable { num.text = "1" }, Runnable { done() })
            ticks.forEachIndexed { i, r -> main.postDelayed(r, 1000L * (i + 1)) }
            run = ValueAnimator.ofFloat(0f, 1f).apply { duration = 3000L; interpolator = LinearInterpolator(); addUpdateListener { part = it.animatedValue as Float; ring.invalidate() }; start() }
        }
        /** the server is asked: dots in the ring */
        fun waiting() { num.visibility = View.GONE; spin.visibility = View.VISIBLE; cancel.visibility = View.GONE; part = 1f; ring.invalidate() }
        fun stop() { ticks.forEach { main.removeCallbacks(it) }; ticks = emptyList(); run?.cancel(); run = null }
    }
}

/**
 * After Finish (his picture 6): the live's own numbers, real ones from the server (liveRoom "end" → recap); [most] is the most
 * people watching at one time as this phone saw it. White, the app's one look.
 */
@SuppressLint("ViewConstructor")
class LiveRecapView(ctx: Context, photo: String, room: String, startedMs: Long, recap: JSONObject, most: Long, done: () -> Unit) : FrameLayout(ctx) {
    init {
        setBackgroundColor(One.PAGE); isClickable = true
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(Ui.dpi(20f), Ui.dpi(34f), Ui.dpi(20f), Ui.dpi(24f)) }
        col.addView(AvatarView(ctx, 92f).apply { set(photo) })
        col.addView(One.title(ctx, "Live ended", 25f), DK.llp(DK.WRAP, DK.WRAP, t = 14f))
        val at = if (startedMs > 0) " · " + java.text.SimpleDateFormat("h:mm a", java.util.Locale.US).format(java.util.Date(startedMs)).lowercase() else ""
        col.addView(DK.t(ctx, room + at, 14.5f, One.SUB, false).apply { gravity = Gravity.CENTER }, DK.llp(DK.WRAP, DK.WRAP, t = 4f))
        val card = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; background = One.card(); setPadding(Ui.dpi(16f), Ui.dpi(4f), Ui.dpi(16f), Ui.dpi(4f)) }
        fun row(a: String, b: String) {
            if (card.childCount > 0) card.addView(View(ctx).apply { setBackgroundColor(One.LINE) }, DK.llp(DK.MATCH, Ui.dpi(1f)))
            card.addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                addView(Ui.text(ctx, a, 15f, One.SUB, false), DK.llp(0, DK.WRAP, 1f)); addView(Ui.text(ctx, b, 15.5f, One.INK))
            }, DK.llp(DK.MATCH, Ui.dpi(48f)))
        }
        val sec = recap.optLong("seconds")
        val watched = recap.optLong("watched")
        row("Time live", span(sec))
        row("People who watched", LK.n(watched))
        row("Most at one time", LK.n(minOf(most, watched)))
        row("New followers", LK.n(recap.optLong("followers")))
        row("Gifts and Super Chats", "${LK.n(recap.optLong("coins"))} coins")
        col.addView(card, DK.llp(t = 20f))
        col.addView(LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; background = One.soft(One.R_CARD); setPadding(0, Ui.dpi(14f), 0, Ui.dpi(15f))
            addView(Ui.text(ctx, "You earned", 14f, One.SUB, false), DK.llp(DK.WRAP, DK.WRAP))
            addView(One.title(ctx, "₹" + String.format(java.util.Locale.US, "%,.2f", recap.optDouble("earned", 0.0)), 32f), DK.llp(DK.WRAP, DK.WRAP, t = 2f))
        }, DK.llp(t = 14f))
        col.addView(One.btn(ctx, "Done", onClick = done), DK.llp(DK.MATCH, Ui.dpi(One.BTN), t = 18f))
        addView(android.widget.ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; addView(col) }, DK.flp())
        addView(One.x(ctx) { done() }, DK.flp(Ui.dpi(One.ROUND), Ui.dpi(One.ROUND), Gravity.TOP or Gravity.END, t = 10f, r = One.SIDE))
        col.fadeUpIn()
    }
    companion object {
        /** 4:12 · 1:04:12 */
        fun span(sec: Long): String { val s = maxOf(0L, sec); val h = s / 3600; return if (h > 0) String.format(java.util.Locale.US, "%d:%02d:%02d", h, s % 3600 / 60, s % 60) else String.format(java.util.Locale.US, "%02d:%02d", s / 60, s % 60) }
    }
}
