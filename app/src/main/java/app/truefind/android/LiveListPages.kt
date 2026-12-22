package app.truefind.android

import androidx.core.graphics.withSave
import androidx.core.view.isNotEmpty

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import org.json.JSONObject

/** the lives of the Live page: Video Lounges only (owner, 7 Dec 2026: the audio rooms are gone from the Live page) */
internal fun liveVideoRooms(home: JSONObject?): List<JSONObject> = DK.arr(home?.optJSONArray("rooms")).filter { it.optString("mode", "audio") == "video" }
internal fun liveMine(home: JSONObject?): JSONObject? = home?.optJSONObject("my_room")?.takeIf { it.optBoolean("live") }
private val SINGING = Regex("sing|song|gaana|gana|music|गाना|गीत", RegexOption.IGNORE_CASE)
/** a singing room: its category is Music, or its name speaks of singing (the Live page's filter and Home's Live Singing card) */
internal fun liveIsSinging(r: JSONObject): Boolean = r.optString("category") == "Music" || SINGING.containsMatchIn(r.optString("name"))
/** the Live page's order: the ones you follow first, then by level, then by how many watch (the swipe follows it too) */
internal fun liveOrder(home: JSONObject?): List<JSONObject> = liveVideoRooms(home).sortedWith(compareByDescending<JSONObject> { if (it.optBoolean("followed")) 1 else 0 }
    .thenByDescending { it.optInt("level") }.thenByDescending { it.optLong("viewers") })

/** "You are live: … · tap to go back" (the purple banner of the list) */
internal fun liveMineBanner(ctx: Context, r: JSONObject, open: () -> Unit): View {
    val card = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        background = DK.grad(DK.GRAD, 18f); elevation = Ui.dp(6f)
        outlineSpotShadowColorCompat(Ui.c("#6d4cff"))
        setPadding(Ui.dpi(14f), Ui.dpi(12f), Ui.dpi(14f), Ui.dpi(12f))
        contentDescription = "You are live: ${r.optString("name")}. Tap to go back"
        isClickable = true
        setOnClickListener { open() }
        Ui.pressable(this, 0.97f)
    }
    card.addView(BlinkDot(ctx, Ui.c("#ff8fb1")), DK.llp(Ui.dpi(10f), Ui.dpi(10f)))
    val tx = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dpi(12f), 0, Ui.dpi(8f), 0) }
    tx.addView(DK.t(ctx, "You are live: ${r.optString("name")}", 15.5f, Color.WHITE))
    tx.addView(DK.t(ctx, "${LK.k(r.optLong("viewers"))} in your room · tap to go back", 13f, Ui.ca("#ffffff", 0.9f), false))
    card.addView(tx, DK.llp(0, DK.WRAP, 1f))
    card.addView(ImageView(ctx).apply { setImageDrawable(DIcon(DIcon.CHEVRON_RIGHT, Color.WHITE, 20f)) })
    return card
}

/** the floating "+ Go Live" / "Open My Live" button at the bottom of the Live page */
internal fun liveGoLiveButton(ctx: Context): TextView = DK.button(ctx, "Go Live", null, 54f, 17f).apply {
    setPadding(Ui.dpi(14f), 0, Ui.dpi(26f), 0)
    background = DK.grad(DK.GRAD, 27f)
    elevation = Ui.dp(10f)
    compoundDrawablePadding = Ui.dpi(8f)
    val plus = object : android.graphics.drawable.Drawable() {
        private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { color = Ui.ca("#ffffff", 0.22f) }
        private val icon = DIcon(DIcon.PLUS, Color.WHITE, 20f, stroke = 2.8f)
        override fun getIntrinsicWidth() = Ui.dpi(28f)
        override fun getIntrinsicHeight() = Ui.dpi(28f)
        override fun draw(c: android.graphics.Canvas) {
            val b = bounds
            c.drawCircle(b.exactCenterX(), b.exactCenterY(), b.width() / 2f, p)
            val s = Ui.dpi(20f); val l = b.left + (b.width() - s) / 2; val t = b.top + (b.height() - s) / 2
            icon.setBounds(l, t, l + s, t + s); icon.draw(c)
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }
    setCompoundDrawablesRelativeWithIntrinsicBounds(plus, null, null, null)
    visibility = View.GONE
}

// ═════════════════════════════ /live — the Live page: Video Lounges ═════════════════════════════
/**
 * The Live page (owner, 5–7 Dec 2026, from his canvas design "Live page – Video Lounges"): every video live in
 * a 2-column grid like YouTube Shorts — tall cards (1:2, owner 7 Dec 2026: taller, as he marked) and a tiny 3 dp gap — one card
 * after another, as many as are live. The audio rooms are gone from here (owner, 7 Dec 2026).
 * A card: the host's photo, LIVE, how many watch (Full when the viewer cap is reached), the room's name and
 * the host. Go Live floats at the bottom; pull down to refresh.
 */
@SuppressLint("ViewConstructor")
class LiveHomePage(ctx: Context, private val screen: LiveRoomsScreen) : FrameLayout(ctx) {
    private lateinit var pull: PagePull
    override fun onInterceptTouchEvent(e: android.view.MotionEvent): Boolean = (::pull.isInitialized && pull.intercept(e)) || super.onInterceptTouchEvent(e)
    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: android.view.MotionEvent): Boolean = (::pull.isInitialized && pull.touch(e)) || super.onTouchEvent(e)
    private val rv = RecyclerView(ctx)
    private val adapter = Adapter()
    private val goLive = liveGoLiveButton(ctx)
    // owner, 7 Dec 2026: the same wallet as Home and every other page — the white ticket with the TF coin picture
    // ([WalletTicket]; before: a lavender pill with a coin that was not the TF coin)
    private val wallet = WalletTicket(ctx)
    private val coinText = wallet.amount
    private var coinsAsked = 0L
    /** the filter on top: "dance" (Live Dance), "live" (every live) or "sing" (singing rooms). Live Dance shows its
     *  lives here in the same boxes (owner, 16 Dec 2026: no separate page) */
    private var filter = "live"
    private var danceHome: JSONObject? = null
    private var danceErr = ""
    private var danceAsked = 0L
    private var danceBusy = false
    private fun loadDance(force: Boolean = false, done: (() -> Unit)? = null) {
        val now = System.currentTimeMillis()
        if (danceBusy || (!force && danceHome != null && now - danceAsked < 10_000)) { done?.invoke(); return }
        danceBusy = true; danceAsked = now
        DanceApi.call("home") { r ->
            danceBusy = false
            if (r.ok) { danceHome = r.data; danceErr = "" } else if (danceHome == null) danceErr = r.text("Could not load Live Dance. Please try again.")
            if (filter == "dance") render()
            done?.invoke()
        }
    }
    /** a live dance as a box of the grid (the same box as a lounge: its title, the host, how many watch) */
    private fun danceCard(d: JSONObject): JSONObject = JSONObject(d.toString()).apply {
        put("name", d.optString("title").ifEmpty { DK.mode(d.optString("mode")).label })
        put("seats_taken", 0); put("full", false); put("dance", true)
        put("viewers", d.optLong("viewers") + 1)
    }
    private val chipViews = LinkedHashMap<String, TextView>()
    private fun paintChips() {
        for ((k, v) in chipViews) {
            val on = k == filter
            v.background = GradientDrawable().apply { cornerRadius = Ui.dp(22f); setColor(if (on) Ui.c("#1E1B4B") else Color.WHITE); if (!on) setStroke(Ui.dpi(1f), Ui.c("#E4E0F0")) }
            v.setTextColor(if (on) Color.WHITE else Ui.c("#1E1B4B"))
        }
    }
    private fun isSinging(r: JSONObject): Boolean = liveIsSinging(r)
    private fun pick(key: String) {
        if (filter != key) { filter = key; paintChips(); render(); rv.scrollToPosition(0); if (key == "dance") loadDance() }
    }
    /** Home's Live cards ask for a filter ([wanted]) before they open this page (owner, 22 Dec 2026) */
    private fun takeWanted() { val k = wanted ?: return; wanted = null; pick(k) }
    override fun onVisibilityAggregated(isVisible: Boolean) { super.onVisibilityAggregated(isVisible); if (isVisible && wanted != null) post { takeWanted() } }

    init {
        background = GradientDrawable().apply { setColor(Ui.c("#F2F0F7")) }
        isClickable = true
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        // the white top: "Live" · Leaderboard · coins (the design)
        val bar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, Ui.dp(18f), Ui.dp(18f), Ui.dp(18f), Ui.dp(18f)) }
            setPadding(Ui.dpi(16f), Ui.dpi(12f), Ui.dpi(12f), Ui.dpi(12f))
        }
        bar.addView(Ui.text(ctx, "Live", 22f, Ui.c("#1E1B4B")).apply { letterSpacing = -0.01f }, DK.llp(0, DK.WRAP, 1f))
        bar.addView(DK.iconButton(ctx, DIcon(DIcon.TROPHY, Ui.c("#1E1B4B"), 22f), 40f, null, "Leaderboard").apply { setOnClickListener { screen.nav.go("/live/leaderboard") } })
        wallet.apply {
            contentDescription = "Your coins"
            setOnClickListener { screen.nav.go("/wallet") }
            Ui.pressable(this, 0.95f)
        }
        bar.clipChildren = false; bar.clipToPadding = false   // (the ticket's soft shadow falls a little round it, inside the bar)
        bar.addView(wallet, DK.llp(DK.WRAP, Ui.dpi(WalletTicket.H), l = 4f))
        col.addView(bar, DK.llp(DK.MATCH, DK.WRAP))
        // the filters Live Dance · Live · Singing (owner, 16 Dec 2026: big — the three share the whole row; each its own list, here)
        val chips = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(Ui.dpi(12f), 0, Ui.dpi(12f), 0) }
        for ((key, label) in listOf("dance" to "Live Dance", "live" to "Live", "sing" to "Singing")) {
            val chip = Ui.text(ctx, label, 16.5f, Ui.c("#1E1B4B")).apply {
                gravity = Gravity.CENTER; isSingleLine = true
                contentDescription = label
                setOnClickListener { pick(key) }
                Ui.pressable(this, 0.95f)
            }
            chipViews[key] = chip
            chips.addView(chip, DK.llp(0, Ui.dpi(46f), 1f, l = if (chips.isNotEmpty()) 8f else 0f))
        }
        paintChips()
        col.addView(chips, DK.llp(DK.MATCH, DK.WRAP, t = 10f))
        // the grid: 2 columns, cards 1:2 (twice as tall as wide), 3 dp between them
        val glm = GridLayoutManager(ctx, 2)
        glm.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int = if (adapter.items.getOrNull(position)?.type == T_ROOM || adapter.items.getOrNull(position)?.type == T_SKELETON) 1 else 2
        }
        rv.layoutManager = glm
        rv.adapter = adapter
        rv.itemAnimator = null
        rv.clipToPadding = false
        rv.setPadding(0, 0, 0, Ui.dpi(110f))
        rv.addItemDecoration(object : RecyclerView.ItemDecoration() {
            override fun getItemOffsets(out: android.graphics.Rect, v: View, parent: RecyclerView, state: RecyclerView.State) {
                val pos = parent.getChildAdapterPosition(v)
                val it = adapter.items.getOrNull(pos) ?: return
                if (it.type != T_ROOM && it.type != T_SKELETON) return
                val gap = Ui.dpi(3f)
                val lp = v.layoutParams as GridLayoutManager.LayoutParams
                // half the gap on the inner side of each column, the whole gap under each row
                if (lp.spanIndex == 0) { out.left = 0; out.right = gap / 2 } else { out.left = gap - gap / 2; out.right = 0 }
                out.bottom = gap
            }
        })
        col.addView(rv, DK.llp(DK.MATCH, 0, 1f, t = 8f))
        addView(col, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        goLive.setOnClickListener {
            if (filter == "dance") {
                val my = danceHome?.optJSONObject("my_room")?.takeIf { it.optBoolean("live") }
                screen.nav.go(if (my != null) "/dance/${my.optString("id")}" else "/dance")
                return@setOnClickListener
            }
            val m = liveMine(screen.home); if (m != null) openRoom(m) else LiveSheets.goLive(screen)
        }
        addView(goLive, DK.flp(DK.WRAP, Ui.dpi(54f), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL, b = 18f))
        render()
        pull = PagePull(this, topDp = 64f, canPull = { isShown && !rv.canScrollVertically(-1) }) { done -> loadCoins(true); if (filter == "dance") loadDance(true, done) else screen.refreshHome(done) }
    }

    private fun openRoom(r: JSONObject) = screen.nav.go(if (r.optBoolean("dance")) "/dance/${r.optString("id")}" else "/live/${r.optString("id")}")

    /** (admins) the demo tools: /live?demo=1 — there is no Demo button on the page */
    fun openDemoIfAdmin() {
        val h = screen.home
        if (h == null) { postDelayed({ if (screen.home != null) openDemoIfAdmin() }, 800); return }
        if (h.optBoolean("is_admin")) LiveSheets.demo(screen) { screen.loadHome() }
    }

    /** the coins in the pill (asked again at most every 20 s, or after a pull) */
    private fun loadCoins(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - coinsAsked < 20_000) return
        coinsAsked = now
        LiveApi.other("getWallet", JSONObject().put("app", "truefind")) { r ->
            if (r.ok) coinText.text = LK.n(r.data.optJSONObject("wallet")?.optLong("coins") ?: 0)
        }
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == View.VISIBLE && isAttachedToWindow && isShown) loadCoins()
    }

    /** the Live Dance filter: the lives dancing now, in the same boxes */
    private fun renderDance() {
        val d = danceHome
        val my = d?.optJSONObject("my_room")?.takeIf { it.optBoolean("live") }
        goLive.visibility = if (d?.optBoolean("can_host") == true || my != null) View.VISIBLE else View.GONE
        goLive.text = if (my != null) "Open My Live" else "Go Live Dance"
        goLive.contentDescription = goLive.text
        val items = ArrayList<Item>()
        if (my != null) items.add(Item(T_MINE, danceCard(my)))
        when {
            d == null && danceErr.isEmpty() -> repeat(6) { items.add(Item(T_SKELETON, key = "s$it")) }
            d == null -> items.add(Item(T_ERROR))
            else -> {
                val list = DK.arr(d.optJSONArray("rooms")).filter { it.optBoolean("live", true) && it.optString("id") != my?.optString("id") }
                    .sortedByDescending { it.optLong("viewers") }
                if (list.isEmpty()) items.add(Item(T_EMPTY)) else list.forEach { items.add(Item(T_ROOM, danceCard(it))) }
            }
        }
        adapter.set(items)
        loadDance()
        loadCoins()
    }

    fun render() {
        if (filter == "dance") { renderDance(); return }
        val h = screen.home
        val mine = liveMine(h)
        goLive.visibility = if (h != null) View.VISIBLE else View.GONE
        goLive.text = if (mine != null) "Open My Live" else "Go Live"
        goLive.contentDescription = goLive.text
        val items = ArrayList<Item>()
        // (owner, 8 Dec 2026: no "Video Lounges · N live" title row — the lives start right under the top bar)
        if (mine != null) items.add(Item(T_MINE, mine))
        when {
            h == null && screen.homeErr.isEmpty() -> repeat(6) { items.add(Item(T_SKELETON, key = "s$it")) }
            h == null -> items.add(Item(T_ERROR))
            else -> {
                // the ones you follow first, then by level, then by how many watch
                val list = liveOrder(h).let { all -> if (filter == "sing") all.filter { isSinging(it) } else all }
                if (list.isEmpty()) items.add(Item(T_EMPTY)) else list.forEach { items.add(Item(T_ROOM, it)) }
            }
        }
        adapter.set(items)
        if (h != null) loadCoins()
    }

    // ───────── the grid's items ─────────
    private class Item(val type: Int, val room: JSONObject? = null, val key: String = "") {
        fun id(): String = when (type) { T_ROOM -> "r" + room?.optString("id"); T_SKELETON -> key; else -> "t$type" }
    }
    private inner class Adapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        var items: List<Item> = emptyList()
        @SuppressLint("NotifyDataSetChanged")
        fun set(list: List<Item>) {
            val old = items
            items = list
            if (old.size == list.size && old.indices.all { old[it].id() == list[it].id() }) notifyItemRangeChanged(0, list.size)
            else notifyDataSetChanged()
        }
        override fun getItemCount() = items.size
        override fun getItemViewType(position: Int) = items[position].type
        override fun onCreateViewHolder(parent: ViewGroup, type: Int): RecyclerView.ViewHolder = object : RecyclerView.ViewHolder(when (type) {
            T_ROOM -> LoungeCard(context)
            T_SKELETON -> SkeletonCard(context)
            else -> FrameLayout(context)
        }) {}
        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val it = items[position]
            when (it.type) {
                T_ROOM -> (holder.itemView as LoungeCard).bind(it.room!!, { r -> openRoom(r) }, { r -> share(r) })
                T_SKELETON -> {}
                else -> bindSimple(holder.itemView as FrameLayout, it)
            }
        }
    }

    private fun share(r: JSONObject) {
        val h = r.optJSONObject("host")
        screen.nav.share(r.optString("name"), "Watch ${h?.optString("name").orEmpty()}'s live \"${r.optString("name")}\" on True Find 💜 Room ID: ${r.optString("code")}")
    }

    private fun bindSimple(f: FrameLayout, it: Item) {
        f.removeAllViews()
        f.layoutParams = RecyclerView.LayoutParams(RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT)
        val ctx = context
        when (it.type) {
            T_TITLE -> {
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadii = floatArrayOf(Ui.dp(18f), Ui.dp(18f), Ui.dp(18f), Ui.dp(18f), 0f, 0f, 0f, 0f) }
                    setPadding(Ui.dpi(16f), Ui.dpi(16f), Ui.dpi(16f), Ui.dpi(14f))
                }
                row.addView(Ui.text(ctx, "Video Lounges 🎥", 18f, Ui.c("#1E1B4B")), DK.llp(0, DK.WRAP, 1f))
                val n = liveVideoRooms(screen.home).size
                if (n > 0) row.addView(Ui.text(ctx, "$n live", 13f, Ui.c("#6D28D9")))
                f.addView(row, DK.flp(DK.MATCH, DK.WRAP))
            }
            T_MINE -> f.addView(liveMineBanner(ctx, it.room!!) { openRoom(it.room) }, DK.flp(DK.MATCH, DK.WRAP, l = 12f, t = 4f, r = 12f, b = 10f))
            T_ERROR -> {
                val c = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(Ui.dpi(10f), Ui.dpi(40f), Ui.dpi(10f), Ui.dpi(40f)) }
                val dance = filter == "dance"
                c.addView(DK.t(ctx, if (dance) danceErr else screen.homeErr, 15f, DK.SUB, false, 0).apply { gravity = Gravity.CENTER })
                c.addView(DK.lineButton(ctx, "Try again", heightDp = 44f).apply { setPadding(Ui.dpi(26f), 0, Ui.dpi(26f), 0); setOnClickListener { if (dance) loadDance(true) else screen.loadHome() } }, DK.llp(DK.WRAP, Ui.dpi(44f), t = 14f))
                f.addView(c, DK.flp(DK.MATCH, DK.WRAP, l = 16f, r = 16f))
            }
            T_EMPTY -> {
                val c = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                    setBackgroundColor(Color.WHITE)
                    setPadding(Ui.dpi(18f), Ui.dpi(30f), Ui.dpi(18f), Ui.dpi(36f))
                }
                c.addView(FrameLayout(ctx).apply {
                    background = DK.oval(Ui.c("#ebe6ff"))
                    addView(ImageView(ctx).apply { setImageDrawable(DIcon(DIcon.VIDEO, DK.PURPLE, 34f)); scaleType = ImageView.ScaleType.CENTER }, DK.flp())
                }, DK.llp(Ui.dpi(78f), Ui.dpi(78f)))
                c.addView(DK.t(ctx, when (filter) { "sing" -> "No one is singing right now"; "dance" -> "No one is dancing right now"; else -> "No one is live right now" }, 17.5f, DK.INK, true, 0).apply { gravity = Gravity.CENTER }, DK.llp(DK.WRAP, DK.WRAP, t = 14f, b = 4f))
                c.addView(DK.t(ctx, if (screen.home?.optBoolean("can_host") == true) "Go live and invite people to your seats." else "Check back soon. New lives start all the time.", 14.5f, DK.SUB, false, 0).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.2f) })
                f.addView(c, DK.flp(DK.MATCH, DK.WRAP))
                c.fadeUpIn()
            }
        }
    }

    companion object {
        /** the filter Home asked for ("live" · "dance" · "sing"), taken when the page is next seen */
        var wanted: String? = null
        const val T_TITLE = 1; const val T_MINE = 2; const val T_SKELETON = 3; const val T_ERROR = 4; const val T_EMPTY = 5; const val T_ROOM = 6
        /** the card's background when the host has no photo (the design's gradients) */
        private val GRADS = listOf(
            intArrayOf(Ui.c("#1E1B6E"), Ui.c("#2A1450"), Ui.c("#0D0A26")), intArrayOf(Ui.c("#7A1FA2"), Ui.c("#B0247A"), Ui.c("#2A0A33")),
            intArrayOf(Ui.c("#0E7490"), Ui.c("#4C1D95"), Ui.c("#0B0719")), intArrayOf(Ui.c("#4C1D95"), Ui.c("#6D28D9"), Ui.c("#3A2A05")),
        )
    }

    /** a card twice as tall as it is wide (owner, 7 Dec 2026: longer than the 2:3 Shorts card, to the line he drew) */
    private open class TallFrame(ctx: Context) : FrameLayout(ctx) {
        override fun onMeasure(w: Int, h: Int) {
            val width = MeasureSpec.getSize(w)
            super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec((width * 2f).toInt(), MeasureSpec.EXACTLY))
        }
    }

    private class SkeletonCard(ctx: Context) : TallFrame(ctx) {
        init {
            layoutParams = RecyclerView.LayoutParams(RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT)
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Ui.c("#e7e2ff"), Ui.c("#f3f0ff"), Ui.c("#e7e2ff")))
        }
    }

    /** one live: the host's photo, LIVE · watching · ⋮ on top, the room's name and the host at the bottom */
    private class LoungeCard(ctx: Context) : TallFrame(ctx) {
        private val photo = CoverView(ctx).apply { fallbackFace = false }
        private val initial = Ui.text(ctx, "", 54f, Ui.ca("#ffffff", 0.5f)).apply { gravity = Gravity.CENTER }
        private val livePill = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        private val watch = Ui.text(ctx, "", 10f, Color.WHITE)
        private val full = Ui.text(ctx, "Full", 10f, Ui.c("#1A0B2E"))
        private val title = Ui.text(ctx, "", 14f, Color.WHITE)
        private val hostAv = AvatarView(ctx, 18f, Ui.c("#F5C542"), 1.5f)
        private val hostName = Ui.text(ctx, "", 11f, Ui.ca("#ffffff", 0.88f))
        private val more = FrameLayout(ctx)

        init {
            layoutParams = RecyclerView.LayoutParams(RecyclerView.LayoutParams.MATCH_PARENT, RecyclerView.LayoutParams.WRAP_CONTENT)
            addView(initial, DK.flp())
            addView(photo, DK.flp())
            // the design's shade: the bottom 55% of the card, clear at its top, 92% dark at 80% of its height
            addView(ShadeView(ctx, intArrayOf(Ui.ca("#0F0A23", 0f), Ui.ca("#0F0A23", 0f), Ui.ca("#0F0A23", 0.92f)), floatArrayOf(0f, 0.45f, 0.89f)), DK.flp(DK.MATCH, DK.MATCH))
            // top: LIVE · watching · Full · ⋮
            val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            livePill.background = DK.pill(Ui.c("#EF4444"))
            livePill.setPadding(Ui.dpi(7f), 0, Ui.dpi(7f), 0)
            livePill.addView(BlinkDot(ctx, Color.WHITE), DK.llp(Ui.dpi(5f), Ui.dpi(5f), r = 4f))
            livePill.addView(Ui.text(ctx, "LIVE", 10f, Color.WHITE))
            top.addView(livePill, DK.llp(DK.WRAP, Ui.dpi(19f)))
            watch.apply {
                gravity = Gravity.CENTER_VERTICAL; background = DK.pill(Ui.ca("#000000", 0.45f)); setPadding(Ui.dpi(6f), 0, Ui.dpi(7f), 0)
                setCompoundDrawablesRelativeWithIntrinsicBounds(DIcon(DIcon.EYE, Color.WHITE, 11f, stroke = 2.4f), null, null, null); compoundDrawablePadding = Ui.dpi(3f)
            }
            top.addView(watch, DK.llp(DK.WRAP, Ui.dpi(19f), l = 5f))
            full.apply { gravity = Gravity.CENTER; background = DK.pill(Ui.c("#FCD34D")); setPadding(Ui.dpi(7f), 0, Ui.dpi(7f), 0) }
            top.addView(full, DK.llp(DK.WRAP, Ui.dpi(19f), l = 5f))
            top.addView(View(ctx), DK.llp(0, 1, 1f))
            more.addView(ImageView(ctx).apply { setImageDrawable(DIcon(LK.MORE, Color.WHITE, 16f, stroke = 2.6f)); scaleType = ImageView.ScaleType.CENTER; alpha = 0.85f }, DK.flp())
            more.isClickable = true
            top.addView(more, DK.llp(Ui.dpi(26f), Ui.dpi(26f)))
            addView(top, DK.flp(DK.MATCH, DK.WRAP, Gravity.TOP, l = 9f, t = 9f, r = 5f))
            // bottom: the room's name (2 lines) and the host
            val bottom = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            title.maxLines = 2; title.ellipsize = android.text.TextUtils.TruncateAt.END; title.setLineSpacing(0f, 1.1f)
            bottom.addView(title)
            val who = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            who.addView(hostAv)
            LK.ellipsize(hostName)
            who.addView(hostName, DK.llp(0, DK.WRAP, 1f, l = 6f))
            bottom.addView(who, DK.llp(DK.MATCH, DK.WRAP, t = 6f))
            addView(bottom, DK.flp(DK.MATCH, DK.WRAP, Gravity.BOTTOM, l = 10f, r = 10f, b = 10f))
            isClickable = true
            // no press: the live box stays still when tapped (owner, 7 Dec 2026)
        }

        fun bind(r: JSONObject, open: (JSONObject) -> Unit, share: (JSONObject) -> Unit) {
            val host = r.optJSONObject("host") ?: JSONObject()
            val name = host.optString("name").ifEmpty { "Host" }
            val g = GRADS[(r.optString("id").hashCode() and 0x7fffffff) % GRADS.size]
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, g)
            val pic = host.optString("photo")
            photo.visibility = if (pic.isNotEmpty()) View.VISIBLE else View.GONE
            photo.set(pic)
            initial.text = name.take(1).uppercase()
            initial.visibility = if (pic.isEmpty()) View.VISIBLE else View.GONE
            val seats = r.optInt("seats_taken")
            val watching = maxOf(0L, r.optLong("viewers") - 1 - seats)
            watch.text = LK.k(watching)
            full.visibility = if (r.optBoolean("full")) View.VISIBLE else View.GONE
            title.text = r.optString("name")
            hostAv.set(pic)
            hostName.text = name
            contentDescription = "${name} is live: ${r.optString("name")}, $watching watching${if (r.optBoolean("full")) ", full" else ""}"
            setOnClickListener { open(r) }
            more.contentDescription = "Share ${r.optString("name")}"
            more.setOnClickListener { share(r) }
        }
    }
}

// ═════════════════════════════ /live/leaderboard ═════════════════════════════
/** The hosts' Leaderboard (Leaderboard in LiveRooms.jsx): Weekly / Monthly / All Time, by gifts received. */
@SuppressLint("ViewConstructor")
class LiveBoardPage(ctx: Context, private val screen: LiveRoomsScreen) : FrameLayout(ctx) {
    // pull down to refresh (owner, 19 Nov evening)
    private lateinit var pull: PagePull
    override fun onInterceptTouchEvent(e: android.view.MotionEvent): Boolean = (::pull.isInitialized && pull.intercept(e)) || super.onInterceptTouchEvent(e)
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: android.view.MotionEvent): Boolean = (::pull.isInitialized && pull.touch(e)) || super.onTouchEvent(e)
    private var period = "week"
    private var data: JSONObject? = null
    private var err = ""
    private var all = false
    private var seq = 0
    private val tabs = ArrayList<TextView>()
    private val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val sv = ScrollView(ctx)

    init {
        background = T36.page()
        isClickable = true
        sv.isVerticalScrollBarEnabled = false
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, Ui.dpi(40f)) }
        sv.addView(col)
        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(Ui.dpi(6f), Ui.dpi(6f), Ui.dpi(6f), 0) }
        head.addView(DK.iconButton(ctx, DIcon(DIcon.CHEVRON_LEFT, DK.INK, 28f), 44f, null, "Back").apply { setOnClickListener { screen.nav.back() } })
        head.addView(Ui.text(ctx, "Leaderboard", 24f, DK.INK).apply { gravity = Gravity.CENTER }, DK.llp(0, DK.WRAP, 1f))
        head.addView(DK.iconButton(ctx, DIcon(DIcon.INFO, DK.PURPLE, 24f), 44f, null, "How the ranking works").apply { setOnClickListener { LiveSheets.rankInfo(screen) } })
        col.addView(head)
        val tabRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("week" to "Weekly", "month" to "Monthly", "all" to "All Time").forEach { (k, l) ->
            val t = Ui.text(ctx, l, 15f, DK.INK).apply {
                gravity = Gravity.CENTER; tag = k; contentDescription = l; isClickable = true
                setOnClickListener { if (period != k) { period = k; paintTabs(); load() } }
            }
            tabs.add(t)
            tabRow.addView(t, DK.llp(0, Ui.dpi(42f), 1f, l = if (tabs.size == 1) 0f else 8f))
        }
        col.addView(tabRow, DK.llp(DK.MATCH, DK.WRAP, l = 16f, t = 12f, r = 16f))
        col.addView(body, DK.llp())
        addView(sv, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        paintTabs()
        pull = PagePull(this, canPull = { isShown && !sv.canScrollVertically(-1) }) { done -> load(done) }
    }

    fun onShown() { if (data == null || err.isNotEmpty()) load() }

    private fun paintTabs() {
        tabs.forEach { t ->
            val on = t.tag == period
            t.setTextColor(if (on) Color.WHITE else DK.INK)
            t.background = if (on) DK.grad(DK.GRAD, 21f) else DK.pill(Color.WHITE, DK.LINE, 1.5f)
            t.isSelected = on
        }
    }

    private fun load(done: (() -> Unit)? = null) {
        val my = ++seq
        // pulled down to refresh: the board stays on screen until the new one is here
        if (done == null) { data = null; err = ""; all = false; render() }
        LiveApi.call("leaderboard", JSONObject().put("period", period)) { r ->
            done?.invoke()
            if (my != seq) return@call
            if (r.ok) { data = r.data; err = "" } else if (done == null || data == null) err = r.text("Could not load the leaderboard.")
            render()
        }
    }

    private fun render() {
        body.removeAllViews()
        val ctx = context
        val d = data
        if (d == null && err.isEmpty()) { body.addView(FrameLayout(ctx).apply { addView(DotsSpinner(ctx), DK.flp(Ui.dpi(30f), Ui.dpi(30f), Gravity.CENTER)) }, DK.llp(DK.MATCH, Ui.dpi(150f))); return }
        if (d == null) { body.addView(DK.t(ctx, err, 15f, DK.SUB, false, 0).apply { gravity = Gravity.CENTER }, DK.llp(l = 20f, t = 40f, r = 20f)); return }
        val top = DK.arr(d.optJSONArray("top"))
        if (top.isEmpty()) {
            val c = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(Ui.dpi(28f), Ui.dpi(50f), Ui.dpi(28f), Ui.dpi(20f)) }
            c.addView(ImageView(ctx).apply { setImageDrawable(DIcon(DIcon.TROPHY, Ui.c("#c2b4ff"), 46f)) })
            c.addView(DK.t(ctx, "No gifts yet ${when (period) { "week" -> "this week"; "month" -> "this month"; else -> "" }}".trim(), 16f, DK.INK, true, 0).apply { gravity = Gravity.CENTER }, DK.llp(DK.WRAP, DK.WRAP, t = 10f))
            c.addView(DK.t(ctx, "Hosts appear here when they receive gifts in their live rooms.", 14f, DK.SUB, false, 0).apply { gravity = Gravity.CENTER }, DK.llp(DK.WRAP, DK.WRAP, t = 6f))
            body.addView(c)
            return
        }
        // the podium: 2 · 1 · 3
        val podium = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.TOP
            background = object : android.graphics.drawable.Drawable() {
                private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                private val r = android.graphics.RectF()
                override fun draw(c: android.graphics.Canvas) {
                    val b = bounds
                    val rad = Math.max(1f, b.width() * 0.9f)
                    val sh = android.graphics.RadialGradient(0f, 0f, 1f, intArrayOf(Ui.c("#e8e3ff"), Ui.c("#f8f6ff")), floatArrayOf(0f, 0.7f), android.graphics.Shader.TileMode.CLAMP)
                    sh.setLocalMatrix(android.graphics.Matrix().apply { setScale(rad, Math.max(1f, b.height() * 0.8f)); postTranslate(b.exactCenterX(), b.top + b.height() * 0.1f) })
                    p.shader = sh
                    r.set(b); c.drawRoundRect(r, Ui.dp(26f), Ui.dp(26f), p)
                }
                override fun setAlpha(alpha: Int) {}
                override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
                @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
            }
            setPadding(Ui.dpi(6f), Ui.dpi(14f), Ui.dpi(6f), Ui.dpi(18f))
            clipChildren = false; clipToPadding = false
        }
        podium.addView(podiumCol(top.getOrNull(1), 2), DK.llp(0, DK.WRAP, 1f))
        podium.addView(podiumCol(top.getOrNull(0), 1), DK.llp(0, DK.WRAP, 1f, l = 6f, r = 6f))
        podium.addView(podiumCol(top.getOrNull(2), 3), DK.llp(0, DK.WRAP, 1f))
        body.addView(podium, DK.llp(DK.MATCH, DK.WRAP, l = 14f, t = 34f, r = 14f))
        podium.fadeUpIn()
        val rows = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val me = d.optJSONObject("me")
        if (me != null && me.optInt("rank") > 3) rows.addView(row(me, true), DK.llp(b = 8f))
        top.drop(3).take(if (all) 27 else 7).forEach { rows.addView(row(it, false), DK.llp(b = 4f)) }
        body.addView(rows, DK.llp(DK.MATCH, DK.WRAP, l = 14f, t = 16f, r = 14f))
        if (top.size > 10) {
            body.addView(DK.lineButton(ctx, if (all) "Show Top 10" else "View Top 30 Ranking", stroke = Ui.c("#d0c6ff")).apply {
                setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, DIcon(LK.CHEVRON_DOWN, DK.PURPLE, 19f).let { if (all) RotatedDrawable(it) else it }, null)
                compoundDrawablePadding = Ui.dpi(8f)
                setOnClickListener { all = !all; render() }
            }, DK.llp(DK.MATCH, Ui.dpi(50f), l = 14f, t = 14f, r = 14f))
        }
    }

    private fun openHost(p: JSONObject) { val id = p.optString("room_id"); if (id.isNotEmpty()) LiveSheets.hostProfile(screen, id, null) }

    private fun podiumCol(p: JSONObject?, place: Int): View {
        val ctx = context
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; clipChildren = false; clipToPadding = false }
        if (p == null) return col
        val first = place == 1
        col.setPadding(0, if (first) 0 else Ui.dpi(26f), 0, 0)
        col.contentDescription = "Rank $place: ${p.optString("name")}, ${LK.n(p.optLong("value"))} diamonds"
        col.isClickable = true
        col.setOnClickListener { openHost(p) }
        Ui.pressable(col, 0.97f)
        val ring = when (place) { 1 -> Ui.c("#f5b301"); 2 -> Ui.c("#c3c9d6"); else -> Ui.c("#f0a37a") }
        val face = if (first) 96f else 74f
        val box = FrameLayout(ctx).apply { clipChildren = false; clipToPadding = false }
        box.addView(AvatarView(ctx, face, ring, if (first) 4f else 3f).apply { set(p.optString("photo")) }, DK.flp(DK.WRAP, DK.WRAP, Gravity.CENTER_HORIZONTAL or Gravity.TOP))
        if (first) box.addView(ImageView(ctx).apply { setImageDrawable(DIcon(DIcon.CROWN, Ui.c("#e59a00"), 30f, Ui.c("#ffd54a"))) }, DK.flp(Ui.dpi(30f), Ui.dpi(30f), Gravity.TOP or Gravity.CENTER_HORIZONTAL, t = -24f))
        val badge = Ui.text(ctx, "$place", 14f, if (first) Ui.c("#6b3d00") else Ui.c("#3a3f4a")).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, when (place) {
                1 -> intArrayOf(Ui.c("#ffd75e"), Ui.c("#f0a500")); 2 -> intArrayOf(Ui.c("#eef1f6"), Ui.c("#aeb6c4")); else -> intArrayOf(Ui.c("#ffc3a0"), Ui.c("#e07b45"))
            }).apply { shape = GradientDrawable.OVAL; setStroke(Ui.dpi(2f), Color.WHITE) }
        }
        val faceTotal = Ui.dp(face + (if (first) 8f else 6f))
        box.addView(badge, DK.flp(Ui.dpi(26f), Ui.dpi(26f), Gravity.TOP or Gravity.CENTER_HORIZONTAL, t = (faceTotal - Ui.dp(16f)) / Ui.density))
        col.addView(box, DK.llp(DK.WRAP, DK.WRAP))
        col.addView(LK.nameBadge(ctx, p.optString("name"), if (first) 16f else 14.5f, DK.INK, 15f).apply { maxWidth = Ui.dpi(if (first) 120f else 100f) }, DK.llp(DK.WRAP, DK.WRAP, t = 15f))
        col.addView(LK.levelChip(ctx, p.optInt("level", 1)), DK.llp(DK.WRAP, DK.WRAP, t = 5f))
        col.addView(Ui.text(ctx, LK.n(p.optLong("value")), if (first) 17f else 15f, DK.INK).apply {
            setCompoundDrawablesRelativeWithIntrinsicBounds(LK.diamond(if (first) 18f else 16f), null, null, null); compoundDrawablePadding = Ui.dpi(4f)
        }, DK.llp(DK.WRAP, DK.WRAP, t = 6f))
        return col
    }

    private fun row(p: JSONObject, you: Boolean): View {
        val ctx = context
        val f = FrameLayout(ctx).apply { clipChildren = false; clipToPadding = false }
        val r = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = if (you) GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Ui.c("#f2efff"), Ui.c("#f9f8ff"))).apply { cornerRadius = Ui.dp(16f); setStroke(Ui.dpi(1.5f), Ui.c("#beb0ff")) }
                else GradientDrawable().apply { setColor(if (p.optInt("rank") % 2 == 1) Color.TRANSPARENT else Ui.c("#f5f3ff")); cornerRadius = Ui.dp(16f) }
            setPadding(Ui.dpi(if (you) 14f else 12f), Ui.dpi(if (you) 14f else 9f), Ui.dpi(if (you) 14f else 12f), Ui.dpi(if (you) 14f else 9f))
            isClickable = true
            contentDescription = "${if (you) "You, " else ""}rank ${p.optInt("rank")}: ${p.optString("name")}"
            setOnClickListener { openHost(p) }
            Ui.pressable(this, 0.98f)
        }
        r.addView(Ui.text(ctx, if (you) "#${p.optInt("rank")}" else "${p.optInt("rank")}", if (you) 19f else 15.5f, if (you) DK.PURPLE else DK.INK).apply { gravity = Gravity.CENTER }, DK.llp(Ui.dpi(if (you) 34f else 26f), DK.WRAP))
        r.addView(AvatarView(ctx, if (you) 46f else 40f).apply { set(p.optString("photo")) }, DK.llp(DK.WRAP, DK.WRAP, l = 11f))
        val mid = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dpi(11f), 0, Ui.dpi(6f), 0) }
        mid.addView(LK.nameBadge(ctx, p.optString("name"), 15f, DK.INK, 15f).apply { maxWidth = Ui.dpi(150f) }, DK.llp(DK.WRAP, DK.WRAP))
        if (you) mid.addView(LK.levelChip(ctx, p.optInt("level", 1), true), DK.llp(DK.WRAP, DK.WRAP, t = 3f))
        r.addView(mid, DK.llp(0, DK.WRAP, 1f))
        if (!you) r.addView(LK.levelChip(ctx, p.optInt("level", 1), true), DK.llp(DK.WRAP, DK.WRAP, r = 6f))
        r.addView(Ui.text(ctx, LK.n(p.optLong("value")), 15f, DK.INK).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            setCompoundDrawablesRelativeWithIntrinsicBounds(LK.diamond(16f), null, null, null); compoundDrawablePadding = Ui.dpi(4f)
            minWidth = Ui.dpi(92f)
        }, DK.llp(DK.WRAP, DK.WRAP))
        f.addView(r, DK.flp(DK.MATCH, DK.WRAP, t = if (you) 11f else 0f))
        if (you) f.addView(Ui.text(ctx, "You", 11.5f, Color.WHITE).apply { background = DK.grad(DK.GRAD, 99f); setPadding(Ui.dpi(9f), Ui.dpi(2f), Ui.dpi(9f), Ui.dpi(2f)) },
            DK.flp(DK.WRAP, DK.WRAP, Gravity.TOP or Gravity.START, l = 56f))
        return f
    }
}

/** a drawable turned upside down (the chevron of "Show Top 10") */
class RotatedDrawable(private val d: android.graphics.drawable.Drawable) : android.graphics.drawable.Drawable() {
    override fun getIntrinsicWidth() = d.intrinsicWidth
    override fun getIntrinsicHeight() = d.intrinsicHeight
    override fun draw(c: android.graphics.Canvas) {
        d.bounds = bounds
        c.withSave { c.rotate(180f, bounds.exactCenterX(), bounds.exactCenterY()); d.draw(c); }
    }
    override fun setAlpha(alpha: Int) { d.alpha = alpha }
    override fun setColorFilter(cf: android.graphics.ColorFilter?) { d.colorFilter = cf }
    @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}
