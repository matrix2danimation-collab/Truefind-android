package app.truefind.android

import androidx.core.graphics.drawable.toDrawable

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.ColorDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import java.util.UUID
import kotlin.math.min

/**
 * Profile → Avatar / Templates (owner, 19 Nov evening): the rows scroll sideways, "See all" opens a page with
 * all of them, and tapping one opens a Wallet-like sheet "Buy for N coins" that really buys it with True Find
 * coins (the shop function). What is for sale and the prices come from the server's list.
 */
class ShopItemV(val id: String, val kind: String, val name: String, val art: String, val price: Int, var owned: Boolean,
                /** a template that is in use: the member's card on Home shows in it (owner, 3 Dec 2026) */
                var active: Boolean = false)

/** The answers of the shop function, read without any screen (so they can be checked on their own). */
object ShopData {
    fun items(d: JSONObject?): List<ShopItemV> {
        val a = d?.optJSONArray("items") ?: return emptyList()
        val inUse = active(d)
        // the photo rings (owner, 8 Dec 2026): a free one (Bronze) is everybody's; the ring in use is Bronze when none is
        val ringInUse = if (PRing.isRing(inUse)) inUse else "pr_bronze"
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.mapNotNull { o ->
            val id = o.optString("id"); val kind = o.optString("kind"); val price = o.optInt("price", -1); val art = o.optString("art")
            val ring = kind == "template" && PRing.isRingItem(art)
            if (id.isEmpty() || (kind != "avatar" && kind != "template") || price < 0 || (price == 0 && !ring)) null
            else if (ring) ShopItemV(id, kind, o.optString("name").ifEmpty { "Ring" }, art, price, o.optBoolean("owned") || price == 0, id == ringInUse)
            else ShopItemV(id, kind, o.optString("name").ifEmpty { if (kind == "avatar") "Avatar" else "Template" }, art, price, o.optBoolean("owned"),
                kind == "template" && o.optBoolean("owned") && id == inUse)
        }
    }
    /** a photo ring (Premium Profile Templates, 8 Dec 2026), not a picture */
    fun isRing(item: ShopItemV?): Boolean = item != null && item.kind == "template" && PRing.isRingItem(item.art)
    /** the template the member's Home card is in now ("" = none) */
    fun active(d: JSONObject?): String = d?.optString("active").orEmpty().takeIf { it != "null" }.orEmpty()
    /** a template drawn as a ticket card (the premium Home cards; their ids are TK's "pt_…") */
    fun ticket(item: ShopItemV?): TK.Style? = if (item == null || item.kind != "template") null else TK.premium(item.id)
    fun coins(d: JSONObject?): Long? = if (d != null && d.has("coins") && !d.isNull("coins")) d.optLong("coins") else null

    sealed class Buy {
        class Done(val coins: Long?) : Buy()
        /** [note]: why, when the coins are there but free (free coins work only for voice calls) */
        class Short(val need: Int, val coins: Long?, val note: String = "") : Buy()
        class Failed(val message: String) : Buy()
    }
    /** what a Buy answer means: bought (or already mine), not enough coins, or a failure to show */
    fun buy(status: Int, d: JSONObject): Buy = when {
        status in 200..299 && d.optBoolean("ok") -> Buy.Done(coins(d))
        status == 402 && d.optString("error") == "coins" -> Buy.Short(d.optInt("need", 0).coerceAtLeast(1), coins(d), d.optString("note").takeIf { it != "null" }.orEmpty())
        status == 429 && (d.optString("error") == "busy" || d.optBoolean("server_busy")) -> Buy.Failed("The shop is busy right now. Please try again in a moment.")
        status == 0 -> Buy.Failed("No internet. Check your connection and try again — you were not charged twice.")
        else -> Buy.Failed(d.optString("error").takeIf { it.isNotEmpty() && it != "coins" && it.length < 120 } ?: "Could not buy it. Please try again.")
    }
    /** one id per Buy sheet: the same tap sent again (after a dropped answer) is charged once */
    fun newTap(): String = "t" + UUID.randomUUID().toString().replace("-", "").take(24)
}

object ShopUi {
    private val GOLD = Ui.c("#B45309")
    fun isAvatar(kind: String) = kind == "avatar"

    /** the picture: an avatar is round, a template is a rounded square */
    fun art(ctx: Context, item: ShopItemV?, kind: String): View {
        val round = isAvatar(kind)
        return PImg(ctx, if (round) 0f else 14f, round).apply { if (item != null && item.art.isNotEmpty()) set(listOf(item.art)) }
    }

    /** price "🪙 30", "Owned" or (a template on the member's Home card now) "In use" */
    fun priceLine(ctx: Context, item: ShopItemV): View {
        val r = Tf.row(ctx, Gravity.CENTER)
        if (item.owned) {
            r.addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(Lu.Check, PC.green, 13f, 3f)) }, Tf.ll(Ui.dpi(13f), Ui.dpi(13f), r = 3f))
            r.addView(Tf.t(ctx, if (item.active) "In use" else "Owned", 12f, PC.green))
        } else {
            r.addView(WCoins.flat(ctx, 14f), Tf.ll(Ui.dpi(14f), Ui.dpi(14f), r = 3f))
            r.addView(Tf.t(ctx, "${item.price}", 12.5f, GOLD))
        }
        return r
    }

    /** one tile: picture + name + price (or Owned) */
    fun tile(ctx: Context, item: ShopItemV, sizeDp: Float, onTap: (ShopItemV) -> Unit): View {
        val c = Tf.col(ctx, Gravity.CENTER_HORIZONTAL).apply {
            contentDescription = "${item.name}, ${if (item.owned) "owned" else "${item.price} coins"}"
            setOnClickListener { onTap(item) }
        }
        val round = isAvatar(item.kind)
        val frame = FrameLayout(ctx).apply {
            background = if (round) Tf.circle(PC.faint, 2f, if (item.owned) PC.green else PC.line) else Tf.box(PC.faint, 16f, 2f, if (item.owned) PC.green else PC.line)
            setPadding(Ui.dpi(3f), Ui.dpi(3f), Ui.dpi(3f), Ui.dpi(3f))
        }
        frame.addView(art(ctx, item, item.kind), FrameLayout.LayoutParams(-1, -1))
        c.addView(frame, Tf.ll(Ui.dpi(sizeDp), Ui.dpi(sizeDp)))
        c.addView(Tf.t(ctx, item.name, 12.5f, PC.ink).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER; maxWidth = Ui.dpi(sizeDp + 12f) }, Tf.ll(t = 6f))
        c.addView(priceLine(ctx, item), Tf.ll(t = 2f))
        Ui.pressable(c, 0.96f)
        return c
    }

    /** the row in the box: sideways scroll; nothing for sale yet → the empty places (no words) */
    fun row(ctx: Context, kind: String, items: List<ShopItemV>, onTap: (ShopItemV) -> Unit): View {
        val round = isAvatar(kind)
        if (items.isEmpty()) {
            val row = Tf.row(ctx)
            val n = if (round) 5 else 4
            for (i in 0 until n) {
                val cell = FrameLayout(ctx).apply {
                    background = if (round) Tf.dashedBox(Ui.c("#F9F8FF"), 999f, 1.5f, PC.dashSoft) else Tf.dashedBox(Ui.c("#F9F8FF"), 12f, 1.5f, PC.dashSoft)
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                }
                cell.addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(if (round) Lu.User else Lu.Crown, PC.dash, 18f, 2f)) }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
                row.addView(cell, LinearLayout.LayoutParams(0, Ui.dpi(56f), 1f).apply { if (i > 0) leftMargin = Ui.dpi(8f) })
            }
            return row
        }
        val hs = HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; clipToPadding = false }
        val line = Tf.row(ctx, Gravity.TOP)
        val size = if (round) 64f else 72f
        items.forEachIndexed { i, it -> line.addView(tile(ctx, it, size, onTap), Tf.ll(Ui.dpi(size + 12f), Tf.W).apply { if (i > 0) leftMargin = Ui.dpi(6f) }) }
        hs.addView(line, FrameLayout.LayoutParams(-2, -2))
        return hs
    }

    /** "See all ›" */
    fun seeAll(ctx: Context, onTap: () -> Unit): TextView = Tf.t(ctx, "See all", 14f, PC.head).apply {
        gravity = Gravity.CENTER_VERTICAL; compoundDrawablePadding = Ui.dpi(2f)
        setCompoundDrawablesWithIntrinsicBounds(null, null, PUi.lu(Lu.ChevronRight, PC.head, 16f, 2.2f), null)
        setOnClickListener { onTap() }; Ui.pressable(this, .97f)
        layoutParams = LinearLayout.LayoutParams(-2, Ui.dpi(44f))
    }
}

/** See all: every avatar (or template) on a page of its own, three across; tap → the Buy sheet. */
@SuppressLint("ViewConstructor")
class ShopAllPage(ctx: Context, private val kind: String, private val items: () -> List<ShopItemV>, private val coins: () -> Long?,
                  private val onTap: (ShopItemV) -> Unit, private val close: () -> Unit,
                  /** the member's own first name and Home face, shown on the template cards */
                  private val myName: () -> String = { "" }, private val myFace: () -> String = { "" },
                  /** the shop's list has come (until then: the loader, not "Nothing here") */
                  private val ready: () -> Boolean = { true },
                  private val chooseAvatar: (String) -> Unit = {}, private val avatars: () -> Unit = {},
                  private val wallet: () -> Unit = {}, private val avatarGender: () -> String = { "" }) : FrameLayout(ctx) {
    /** cards still to be put on the page, a row a frame (7 Dec 2026: all 15 cards at once made the page stick as it slid in) */
    private var fillSeq = 0
    private val grid = Tf.col(ctx)
    private val sv = ScrollView(ctx)
    private val coinText = Tf.t(ctx, "", 14f, Ui.c("#B45309"))
    /** test pictures only: the page scrolled to its end */
    fun previewScroll() { sv.post { sv.scrollTo(0, grid.height) } }
    /** Home's measures (390-wide design px): the template cards are exactly Home's size */
    private val m = ctx.resources.displayMetrics.let { Zm(kotlin.math.min(it.widthPixels / it.density, 480f) / 390f) }
    /** the Templates shop (owner, 4 Dec 2026): every template on the page, two across, each with its own Buy button */
    private val store = kind == "template"
    init {
        setBackgroundColor(Color.WHITE)
        isClickable = true
        val page = Tf.col(ctx)
        val head = Tf.row(ctx).apply { setPadding(Ui.dpi(4f), Ui.dpi(6f), Ui.dpi(16f), Ui.dpi(6f)) }
        head.addView(FrameLayout(ctx).apply {
            contentDescription = "Back"
            addView(ImageView(ctx).apply { setImageDrawable(Tf.lu(Lu.ChevronLeft, T36.INK, 24f, 2f)) }, LayoutParams(-2, -2, Gravity.CENTER))
            setOnClickListener { close() }; Ui.pressable(this, .95f)
        }, Tf.ll(Ui.dpi(48f), Ui.dpi(48f)))
        head.addView(Tf.t(ctx, if (ShopUi.isAvatar(kind)) "Avatars" else "Templates", 20f, T36.INK), Tf.ll(0, Tf.W, 1f))
        val pill = Tf.row(ctx).apply {
            background = Tf.box(T36.TINT, 99f)
            setPadding(Ui.dpi(10f), Ui.dpi(6f), Ui.dpi(10f), Ui.dpi(6f))
            setOnClickListener { wallet() }; Ui.pressable(this)
        }
        pill.addView(WCoins.flat(ctx, 18f), Tf.ll(Ui.dpi(18f), Ui.dpi(18f), r = 5f))
        coinText.setTextColor(T36.INK)
        pill.addView(coinText)
        pill.addView(Tf.t(ctx, "+", 19f, T36.PRI), Tf.ll(l = 7f))
        head.addView(pill)
        page.addView(head, Tf.ll(Tf.M, Tf.W))
        sv.isVerticalScrollBarEnabled = false; sv.overScrollMode = View.OVER_SCROLL_NEVER
        grid.setPadding(Ui.dpi(16f), Ui.dpi(16f), Ui.dpi(16f), Ui.dpi(28f))
        sv.addView(grid, LayoutParams(-1, -2))
        page.addView(sv, Tf.ll(Tf.M, 0, 1f))
        addView(page, LayoutParams(-1, -1))
        refresh()
    }
    fun refresh() {
        val ctx = context
        coinText.text = coins()?.let { Tf.inr(it) } ?: "—"
        grid.removeAllViews()
        val seq = ++fillSeq
        // Templates (owner, 7 Dec 2026): the old background templates are gone. Owner, 8 Dec 2026: the Premium Profile
        // Templates are the photo rings, shown like a game's shop (ringGrid); the empty section while none is for sale
        if (store) {
            val rings = items().filter { ShopData.isRing(it) }
            if (rings.isEmpty() && !ready()) {
                grid.addView(TfLoader(ctx, 26f, PC.head), Tf.ll(Ui.dpi(26f), Ui.dpi(26f), t = 60f, g = Gravity.CENTER_HORIZONTAL))
                return
            }
            if (rings.isEmpty()) profileTemplatesSection() else ringGrid(rings)
            return
        }
        val list = items().filter { it.kind == kind }
        if (ShopUi.isAvatar(kind)) {
            avatarGrid(seq)
            return
        }
        if (list.isEmpty() && !ready()) {
            grid.addView(TfLoader(ctx, 26f, PC.head), Tf.ll(Ui.dpi(26f), Ui.dpi(26f), t = 60f, g = Gravity.CENTER_HORIZONTAL))
            return
        }
        if (list.isEmpty()) {
            grid.addView(Tf.t(ctx, "Nothing here right now.", 14f, PC.sub, false).apply { gravity = Gravity.CENTER }, Tf.ll(Tf.M, Tf.W, t = 40f))
            return
        }
        if (store && list.all { ShopData.ticket(it) != null }) { storeGrid(list, seq); return }
        val size = if (ShopUi.isAvatar(kind)) 84f else 92f
        val rows = list.chunked(3)
        fun addRow(r: Int) {
            val row = Tf.row(ctx, Gravity.TOP)
            rows[r].forEach { row.addView(ShopUi.tile(ctx, it, size, onTap), Tf.ll(0, Tf.W, 1f)) }
            // the last line keeps three places, so the tiles never stretch
            repeat(3 - rows[r].size) { row.addView(View(ctx), Tf.ll(0, 1, 1f)) }
            grid.addView(row, Tf.ll(Tf.M, Tf.W).apply { if (r > 0) topMargin = Ui.dpi(18f) })
        }
        inSteps(rows.size, 3, seq) { addRow(it) }
    }

    /**
     * Puts [count] rows on the page: the first [now] at once (what the eye sees as the page slides in), the rest one a
     * frame, so no single frame builds them all. A newer [refresh] stops an older fill ([seq]).
     */
    private fun inSteps(count: Int, now: Int, seq: Int, add: (Int) -> Unit) {
        var r = 0
        while (r < count && r < now) add(r++)
        fun next() {
            if (seq != fillSeq || !isAttachedToWindow || r >= count) return
            add(r++)
            if (r < count) postOnAnimation { next() }
        }
        if (r < count) postOnAnimation { next() }
    }
    override fun onDetachedFromWindow() { fillSeq++; super.onDetachedFromWindow() }

    /**
     * The Templates shop (owner, 4 Dec 2026): every template at once, two across — the member's own card in it (no call
     * button: a template is bought, not called), its name, and its own button: "Buy · 🪙 price", "Use this" (owned) or
     * "In use". The button opens the short Buy sheet (Add coins when short).
     */
    private fun storeGrid(list: List<ShopItemV>, seq: Int) {
        val ctx = context
        grid.setPadding(Ui.dpi(14f), Ui.dpi(14f), Ui.dpi(14f), Ui.dpi(28f))
        grid.addView(Tf.t(ctx, "Stand out on Home", 21f, PC.ink), Tf.ll(Tf.M, Tf.W))
        grid.addView(Tf.t(ctx, "Pick a template — your card in Online and #New shows in it, for everyone.", 13f, PC.sub, false), Tf.ll(Tf.M, Tf.W, t = 2f, b = 14f))
        val inner = resources.displayMetrics.widthPixels - 2 * Ui.dpi(14f)
        val tileW = (inner - Ui.dpi(12f)) / 2
        val cardW = tileW - 2 * Ui.dpi(12f)
        val zm = Zm(cardW / Ui.dp(118f))   // the card drawn at the tile's size (sharp)
        val name = myName().ifEmpty { "You" }
        val pairs = list.chunked(2)
        fun addRow(r: Int) {
          val row = Tf.row(ctx, Gravity.TOP).apply { clipChildren = false }
          grid.addView(row, Tf.ll(Tf.M, Tf.W).apply { if (r > 0) topMargin = Ui.dpi(12f) })
          pairs[r].forEachIndexed { j, it ->
            val i = r * 2 + j
            val st = ShopData.ticket(it) ?: return@forEachIndexed
            val tile = Tf.col(ctx, Gravity.CENTER_HORIZONTAL).apply {
                background = Tf.box(Color.WHITE, 20f); elevation = Ui.dp(2f); clipChildren = false
                setPadding(Ui.dpi(12f), Ui.dpi(12f), Ui.dpi(12f), Ui.dpi(12f))
                contentDescription = "${it.name}, ${if (it.active) "in use" else if (it.owned) "owned" else "${it.price} coins"}"
            }
            tile.addView(TK.Card(ctx, zm, st, name, "", false, false, "", TK.Icon.NONE, { onTap(it) }, null), Tf.ll(cardW, zm.pi(TK.HEIGHT_NB)))
            tile.addView(Tf.t(ctx, it.name, 15f, PC.ink).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END; gravity = Gravity.CENTER }, Tf.ll(Tf.M, Tf.W, t = 10f))
            tile.addView(buyButton(ctx, it), Tf.ll(Tf.M, Ui.dpi(38f), t = 8f))
            row.addView(tile, LinearLayout.LayoutParams(tileW, -2).apply { if (i % 2 == 1) leftMargin = Ui.dpi(12f) })
          }
        }
        // two rows (4 cards) fill the screen as it slides in; the other cards follow a row a frame
        inSteps(pairs.size, 2, seq) { addRow(it) }
    }

    /**
     * Premium Profile Templates (owner, 8 Dec 2026: "जैसे कि हम गेम में कोई चीज़ खरीदते हैं तो वो कैसे दिखती है, वैसे ही"): the
     * rings in a game shop's grid — three across, small tiles (not too small) so 10–12 fit on one screen without
     * scrolling. A tile: the ring on its own soft colours with the member's own Home face in it, its name, and its chip —
     * the price with the TF coin (purple), "Free" (green), "Use" (an owned one) or "✓ In use". A tap opens the Buy sheet.
     */
    private companion object { val workers = java.util.concurrent.Executors.newSingleThreadExecutor() }
    private var applying: String? = null
    fun savingAvatar(id: String?) {
        applying = id
        if (ShopUi.isAvatar(kind)) refresh()
    }
    private fun avatarGrid(seq: Int) {
        val ctx = context
        val selected = MyRing.avatar
        grid.addView(Tf.t(ctx, "Choose your avatar", 21f, T36.INK))
        grid.addView(Tf.t(ctx, "Use one avatar across True Find. Your name and gallery stay the same.", 14f, T36.MUT, false), Tf.ll(Tf.M, Tf.W, t = 6f, b = 12f))
        if (selected != null) grid.addView(Tf.t(ctx, if (applying == "") "Saving…" else "Use my profile photo", 14f, T36.PRI).apply {
            background = Tf.box(T36.TINT, 12f); gravity = Gravity.CENTER
            isEnabled = applying == null; setOnClickListener { chooseAvatar("") }; Ui.pressable(this)
        }, Tf.ll(Tf.M, Ui.dpi(46f), b = 12f))
        val people = TrueFindArt.forGender(avatarGender())
        if (people.isEmpty()) {
            grid.addView(Tf.t(ctx, "Complete your profile to choose an avatar.", 14f, T36.MUT, false))
            return
        }
        val side = min(Ui.dpi(94f), (resources.displayMetrics.widthPixels - Ui.dpi(80f)) / 3)
        people.chunked(3).forEach { names ->
            val row = Tf.row(ctx)
            names.forEach { name ->
                val active = name == selected
                val tile = Tf.col(ctx, Gravity.CENTER_HORIZONTAL).apply {
                    background = Tf.box(if (active) T36.TINT else Color.WHITE, 16f, 1f, if (active) T36.PRI else T36.LINE)
                    setPadding(0, Ui.dpi(8f), 0, Ui.dpi(10f))
                    val number = people.indexOf(name) + 1
                    contentDescription = if (active) "Avatar $number, in use" else "Apply avatar $number"
                    isEnabled = !active && applying == null
                    isSelected = active
                    setOnClickListener { chooseAvatar(name) }; Ui.pressable(this, .97f)
                }
                val face = CoverPic(ctx, "", 0f, round = true)
                tile.addView(face, Tf.ll(side, side))
                val label = when {
                    name == applying -> "Saving…"
                    active -> "✓ In use"
                    else -> "Apply"
                }
                tile.addView(Tf.t(ctx, label, 14f, if (active) Ui.c("#097552") else T36.PRI_D).apply {
                    gravity = Gravity.CENTER
                    background = Tf.box(if (active) Ui.c("#D9FAEC") else T36.TINT, 12f)
                    importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                }, Tf.ll(Tf.M, Ui.dpi(34f), l = 8f, r = 8f, t = 9f))
                row.addView(tile, Tf.ll(0, Tf.W, 1f, l = 3f, r = 3f))
                workers.execute {
                    val bmp = TrueFindArt.thumbnail(ctx.applicationContext, name)
                    post { if (seq == fillSeq) face.bitmap = bmp }
                }
            }
            grid.addView(row, Tf.ll(Tf.M, Tf.W, b = 10f))
        }
    }

    private fun ringGrid(list: List<ShopItemV>) {
        val ctx = context
        grid.setPadding(Ui.dpi(14f), Ui.dpi(14f), Ui.dpi(14f), Ui.dpi(28f))
        grid.addView(Tf.t(ctx, "Premium profile rings", 21f, PC.ink), Tf.ll(Tf.M, Tf.W))
        grid.addView(Tf.t(ctx, "Your ring appears around your profile photo for everyone on Home.", 14f, PC.sub, false), Tf.ll(Tf.M, Tf.W, t = 2f, b = 12f))
        val gap = Ui.dpi(10f)
        val tileW = (resources.displayMetrics.widthPixels - 2 * Ui.dpi(14f) - 2 * gap) / 3
        val face = myFace()
        list.chunked(3).forEachIndexed { r, three ->
            val row = Tf.row(ctx, Gravity.TOP).apply { clipChildren = false }
            three.forEachIndexed { j, it -> row.addView(ringTile(it, tileW, face), LinearLayout.LayoutParams(tileW, -2).apply { if (j > 0) leftMargin = gap }) }
            if (three.size < 3 && r == list.lastIndex / 3) {
                row.addView(Tf.t(ctx, "Change\navatar", 15f, T36.PRI).apply {
                    background = Tf.box(T36.BG, 16f)
                    gravity = Gravity.CENTER
                    setOnClickListener { avatars() }; Ui.pressable(this)
                }, Tf.ll(tileW, Tf.M, l = 10f))
            }
            grid.addView(row, Tf.ll(Tf.M, Tf.W).apply { if (r > 0) topMargin = gap })
        }
    }

    /** one game-shop tile (see [ringGrid]) */
    private fun ringTile(it: ShopItemV, tileW: Int, face: String): View {
        val ctx = context
        val tier = PRing.tierOf(PRing.idOfArt(it.art))
        // owner, 12 Dec 2026: only the ring and its price under it — no face inside, no coloured box behind it
        val tile = Tf.col(ctx, Gravity.CENTER_HORIZONTAL).apply {
            clipChildren = false; clipToPadding = false
            setPadding(Ui.dpi(6f), Ui.dpi(6f), Ui.dpi(6f), Ui.dpi(8f))
            contentDescription = "${it.name}, ${when { it.active -> "in use"; it.price == 0 -> "free"; it.owned -> "owned"; else -> "${it.price} coins" }}"
            setOnClickListener { _ -> onTap(it) }
        }
        tile.background = Tf.box(if (it.active) T36.SURF2 else Color.WHITE, 16f, 1f, if (it.active) T36.TINT2 else Color.WHITE)
        val ringPx = min(Ui.dpi(98f), tileW - Ui.dpi(12f))
        val stage = FrameLayout(ctx).apply { clipChildren = false; clipToPadding = false }
        stage.addView(PRing.preview(ctx, tier, face, ringPx), FrameLayout.LayoutParams(ringPx, ringPx, Gravity.CENTER))
        tile.addView(stage, Tf.ll(Tf.M, ringPx + Ui.dpi(2f)))
        tile.addView(Tf.t(ctx, it.name, 13.5f, T36.INK).apply { maxLines = 1; gravity = Gravity.CENTER }, Tf.ll(Tf.M, Tf.W, t = 3f))
        tile.addView(ringChip(it), Tf.ll(Tf.M, Ui.dpi(31f), t = 6f))
        Ui.pressable(tile, .97f)
        return tile
    }

    /** a tile's chip: "✓ In use" (green), "Free" (green), "Use" (purple edge) or 🪙 price (purple) */
    private fun ringChip(it: ShopItemV): View {
        val ctx = context
        val b = Tf.row(ctx, Gravity.CENTER)
        when {
            it.active -> {
                b.background = Tf.box(Ui.c("#E7F8EE"), 99f)
                b.addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(Lu.Check, Ui.c("#0E9F55"), 13f, 3f)) }, Tf.ll(Ui.dpi(13f), Ui.dpi(13f), r = 3f))
                b.addView(Tf.t(ctx, "In use", 12.5f, Ui.c("#0E9F55")))
            }
            it.price == 0 -> {
                val bronze = it.id == "pr_bronze"
                b.background = Tf.box(if (bronze) T36.PRI else T36.TINT, 99f)
                b.addView(Tf.t(ctx, if (bronze) "Free" else "Use", 13f, if (bronze) Color.WHITE else T36.PRI_D))
            }
            it.owned -> {
                b.background = Tf.box(Color.WHITE, 99f, 1.5f, Ui.c("#6C3BEF"))
                b.addView(Tf.t(ctx, "Use", 12.5f, Ui.c("#6C3BEF")))
            }
            else -> {
                b.background = Tf.box(Ui.c("#6C3BEF"), 99f)
                b.addView(WCoins.flat(ctx, 15f), Tf.ll(Ui.dpi(15f), Ui.dpi(15f), r = 4f))
                b.addView(Tf.t(ctx, "${it.price}", 13f, Color.WHITE))
            }
        }
        b.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        return b
    }

    /** the Templates page now: the "Premium Profile Templates" heading and an empty place under it */
    private fun profileTemplatesSection() {
        val ctx = context
        grid.setPadding(Ui.dpi(14f), Ui.dpi(14f), Ui.dpi(14f), Ui.dpi(28f))
        grid.addView(Tf.t(ctx, "Premium profile rings", 21f, PC.ink), Tf.ll(Tf.M, Tf.W))
        val empty = Tf.col(ctx, Gravity.CENTER).apply {
            background = Tf.box(Color.WHITE, 20f); elevation = Ui.dp(2f)
            setPadding(Ui.dpi(16f), Ui.dpi(28f), Ui.dpi(16f), Ui.dpi(28f))
        }
        empty.addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(Lu.Crown, Ui.c("#B9A9F5"), 30f, 2f)) }, Tf.ll(Ui.dpi(30f), Ui.dpi(30f)))
        empty.addView(Tf.t(ctx, "Coming soon", 15f, PC.sub).apply { gravity = Gravity.CENTER }, Tf.ll(Tf.M, Tf.W, t = 8f))
        grid.addView(empty, Tf.ll(Tf.M, Tf.W, t = 14f))
    }
    /** "Buy · 🪙 49" (purple), "Use this" (purple edge) or "✓ In use" (green) */
    private fun buyButton(ctx: Context, it: ShopItemV): View {
        val b = Tf.row(ctx, Gravity.CENTER)
        when {
            it.active -> {
                b.background = Tf.box(Ui.c("#E7F8EE"), 12f)
                b.addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(Lu.Check, Ui.c("#0E9F55"), 15f, 3f)) }, Tf.ll(Ui.dpi(15f), Ui.dpi(15f), r = 4f))
                b.addView(Tf.t(ctx, "In use", 14.5f, Ui.c("#0E9F55")))
            }
            it.owned -> {
                b.background = Tf.box(Color.WHITE, 12f, 2f, Ui.c("#6C3BEF"))
                b.addView(Tf.t(ctx, "Use this", 14.5f, Ui.c("#6C3BEF")))
            }
            else -> {
                b.background = Tf.box(Ui.c("#6C3BEF"), 12f)
                b.addView(Tf.t(ctx, "Buy ·", 14.5f, Color.WHITE), Tf.ll(r = 5f))
                b.addView(WCoins.flat(ctx, 16f), Tf.ll(Ui.dpi(16f), Ui.dpi(16f), r = 4f))
                b.addView(Tf.t(ctx, "${it.price}", 14.5f, Color.WHITE))
            }
        }
        if (!it.active) { b.setOnClickListener { _ -> onTap(it) }; Ui.pressable(b, .96f) }
        b.contentDescription = if (it.active) "${it.name} is in use" else if (it.owned) "Use ${it.name}" else "Buy ${it.name} for ${it.price} coins"
        return b
    }
}

/**
 * The Buy sheet, made like the Wallet's: purple top, a white card over it, the green bar at the bottom —
 * "Buy for N coins". Not enough coins → "Add coins" (the Wallet). Already owned → "You own this".
 */
object ShopBuySheet {
    /**
     * [use] (templates): makes an owned template the member's Home card again; [used] after it worked.
     * [myName] / [myFace]: shown on a template's card (it is drawn as the ticket it gives on Home).
     */
    fun open(layer: TfLayer, item: ShopItemV, coins: Long?, buy: (tap: String, done: (ShopData.Buy) -> Unit) -> Unit,
             addCoins: () -> Unit, bought: (ShopItemV, Long?) -> Unit,
             use: ((done: (ok: Boolean, error: String?) -> Unit) -> Unit)? = null, used: (ShopItemV) -> Unit = {},
             myName: String = "", myFace: String = ""): () -> Unit {
        val ctx = layer.ctx
        val ticket = ShopData.ticket(item)
        // a photo ring (Premium Profile Templates, owner 8 Dec 2026): shown on the member's own Home face, Bronze is free
        val ring = ShopData.isRing(item)
        val tap = ShopData.newTap()
        var close: () -> Unit = {}
        var busy = false
        var have = coins
        var shortBy: Int? = coins?.let { if (!item.owned && it < item.price) (item.price - it).toInt() else null }
        /** the server's reason when coins are there but free ones (free coins work only for voice calls) */
        var shortNote = ""

        val panel = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; background = Tf.topRound(Color.WHITE, 26f); isClickable = true }
        val head = Tf.row(ctx).apply { background = Tf.topRound(WC.head, 26f); setPadding(Ui.dpi(16f), Ui.dpi(16f), Ui.dpi(16f), Ui.dpi(40f)) }
        head.addView(FrameLayout(ctx).apply {
            background = Tf.circle(Color.argb(41, 255, 255, 255)); contentDescription = "Close"
            addView(ImageView(ctx).apply { setImageDrawable(Tf.lu(Lu.X, Color.WHITE, 18f, 2.4f)) }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
            setOnClickListener { if (!busy) close() }
        }, Tf.ll(Ui.dpi(36f), Ui.dpi(36f)))
        head.addView(Tf.t(ctx, if (ShopUi.isAvatar(item.kind)) "Buy avatar" else if (ring) "Profile ring" else if (item.owned) "Template" else "Buy template", 18f, Color.WHITE), Tf.ll(l = 10f))
        panel.addView(head, Tf.ll(Tf.M, Tf.W))

        val card = Tf.col(ctx, Gravity.CENTER_HORIZONTAL).apply {
            background = Tf.box(Color.WHITE, 20f, 1f, WC.line); elevation = Ui.dp(3f)
            setPadding(Ui.dpi(16f), Ui.dpi(20f), Ui.dpi(16f), Ui.dpi(18f))
        }
        val round = ShopUi.isAvatar(item.kind)
        if (ring) {
            // the ring, big, on its game-shop colours, with the member's own Home face in it
            val tier = PRing.tierOf(PRing.idOfArt(item.art))
            val ringPx = Ui.dpi(112f)
            val stage = FrameLayout(ctx).apply { background = PRing.stage(tier, Ui.dp(18f)); clipChildren = false; clipToPadding = false }
            stage.addView(PRing.preview(ctx, tier, myFace, ringPx), FrameLayout.LayoutParams(ringPx, ringPx, Gravity.CENTER))
            card.addView(stage, Tf.ll(Ui.dpi(184f), ringPx + Ui.dpi(44f)))
        } else if (ticket != null) {
            // a premium template: the very ticket it gives on Home, Home's size, on Home's page colour
            val m = ctx.resources.displayMetrics.let { Zm(kotlin.math.min(it.widthPixels / it.density, 480f) / 390f) }
            val cw = (ctx.resources.displayMetrics.widthPixels - 4 * m.pi(9f)) / 3
            val pad = FrameLayout(ctx).apply { background = Tf.box(TK.PAGE, 18f); setPadding(Ui.dpi(18f), Ui.dpi(14f), Ui.dpi(18f), Ui.dpi(16f)); clipChildren = false; clipToPadding = false }
            pad.addView(TK.Card(ctx, m, ticket, myName.ifEmpty { "You" }, "", false, false, "", TK.Icon.NONE, null, null),
                FrameLayout.LayoutParams(cw, m.pi(TK.HEIGHT_NB), Gravity.CENTER))
            card.addView(pad, Tf.ll(Tf.W, Tf.W))
        } else {
            val frame = FrameLayout(ctx).apply {
                background = if (round) Tf.circle(PC.faint, 3f, Ui.c("#C4B6FF")) else Tf.box(PC.faint, 20f, 3f, Ui.c("#C4B6FF"))
                setPadding(Ui.dpi(4f), Ui.dpi(4f), Ui.dpi(4f), Ui.dpi(4f))
            }
            frame.addView(ShopUi.art(ctx, item, item.kind), FrameLayout.LayoutParams(-1, -1))
            card.addView(frame, Tf.ll(Ui.dpi(if (round) 112f else 124f), Ui.dpi(if (round) 112f else 124f)))
        }
        card.addView(Tf.t(ctx, item.name, 18f, WC.ink).apply { gravity = Gravity.CENTER }, Tf.ll(Tf.M, Tf.W, t = 12f))
        val priceRow = Tf.row(ctx, Gravity.CENTER)
        if (item.price == 0) priceRow.addView(Tf.t(ctx, "Free", 16f, Ui.c("#0E9F55")))
        else {
            priceRow.addView(WCoins.flat(ctx, 18f), Tf.ll(Ui.dpi(18f), Ui.dpi(18f), r = 5f))
            priceRow.addView(Tf.t(ctx, "${item.price} coins", 16f, Ui.c("#B45309")))
        }
        card.addView(priceRow, Tf.ll(Tf.M, Tf.W, t = 4f))
        val note = Tf.t(ctx, "", 13.5f, WC.sub, false).apply { gravity = Gravity.CENTER }
        card.addView(note, Tf.ll(Tf.M, Tf.W, t = 10f))
        val cardWrap = FrameLayout(ctx).apply { setPadding(Ui.dpi(14f), 0, Ui.dpi(14f), 0) }
        cardWrap.addView(card, FrameLayout.LayoutParams(-1, -2))
        panel.addView(cardWrap, Tf.ll(Tf.M, Tf.W).apply { topMargin = -Ui.dpi(26f) })

        val bar = FrameLayout(ctx).apply {
            background = PayGreenDrawable(16f); elevation = Ui.dp(10f)
            outlineProvider = object : ViewOutlineProvider() { override fun getOutline(view: View, outline: Outline) { outline.setRoundRect(0, 0, view.width, view.height, Ui.dp(16f)) } }
        }
        val barText = Tf.t(ctx, "", 17f, Ui.c("#05301A")).apply { gravity = Gravity.CENTER }
        val spin = WSpinner(ctx, 20f, Ui.c("#05301A")).apply { visibility = View.GONE }
        bar.addView(barText, FrameLayout.LayoutParams(-1, -1))
        bar.addView(spin, FrameLayout.LayoutParams(Ui.dpi(20f), Ui.dpi(20f), Gravity.CENTER))
        panel.addView(bar, Tf.ll(Tf.M, Ui.dpi(56f), l = 16f, t = 16f, r = 16f, b = 22f))

        fun paint() {
            when {
                // a template: in use on Home, or owned and can be put back on (owner, 3 Dec 2026)
                ring && item.owned && item.active -> { note.setText(R.string.label_shop_kit_your_photo_on_home_has_this); note.setTextColor(PC.green); barText.setText(R.string.label_shop_kit_ok); bar.contentDescription = "OK" }
                ring && item.owned && use != null -> {
                    note.text = if (item.price == 0) "Free for everyone." else "You own this."; note.setTextColor(PC.green)
                    barText.text = if (item.price == 0) "Use for free" else "Use this ring"; bar.contentDescription = barText.text
                }
                item.owned && item.active -> { note.setText(R.string.label_shop_kit_your_card_on_home_shows_in); note.setTextColor(PC.green); barText.setText(R.string.label_shop_kit_ok); bar.contentDescription = "OK" }
                item.owned && use != null && item.kind == "template" -> { note.setText(R.string.label_shop_kit_you_own_this); note.setTextColor(PC.green); barText.setText(R.string.label_shop_kit_use_this_card); bar.contentDescription = "Use this card" }
                item.owned -> { note.setText(R.string.label_shop_kit_you_own_this); note.setTextColor(PC.green); barText.setText(R.string.label_shop_kit_ok); bar.contentDescription = "OK" }
                shortBy != null -> { note.text = shortNote.ifEmpty { "You have ${have ?: 0} coins — ${shortBy} more needed." }; note.setTextColor(PC.red); barText.setText(R.string.label_shop_kit_add_coins); bar.contentDescription = "Add coins" }
                else -> { note.text = if (have != null) "You have $have coins." else ""; note.setTextColor(WC.sub); barText.showLabel(R.string.label_shop_kit_buy_for_coins, item.price); bar.contentDescription = "Buy for ${item.price} coins" }
            }
            barText.visibility = if (busy) View.INVISIBLE else View.VISIBLE
            spin.visibility = if (busy) View.VISIBLE else View.GONE
        }
        bar.setOnClickListener {
            if (busy) return@setOnClickListener
            when {
                item.owned && !item.active && use != null && item.kind == "template" -> {
                    busy = true; paint()
                    use { ok, error ->
                        busy = false
                        if (ok) { item.active = true; paint(); close(); used(item) }
                        else { paint(); note.text = error ?: if (ring) "Could not change your ring. Please try again." else "Could not change your card. Please try again."; note.setTextColor(PC.red) }
                    }
                }
                item.owned -> close()
                shortBy != null -> { close(); addCoins() }
                else -> {
                    busy = true; paint()
                    buy(tap) { res ->
                        busy = false
                        when (res) {
                            is ShopData.Buy.Done -> { item.owned = true; if (item.kind == "template") item.active = true; have = res.coins ?: have; paint(); close(); bought(item, res.coins) }
                            is ShopData.Buy.Short -> { have = res.coins ?: have; shortBy = res.need; shortNote = res.note; paint() }
                            is ShopData.Buy.Failed -> { paint(); note.text = res.message; note.setTextColor(PC.red) }
                        }
                    }
                }
            }
        }
        Ui.pressable(bar, 0.98f)
        paint()
        close = layer.sheet(panel, Color.argb(128, 12, 23, 52), 0.92f, 22f, { busy })
        return close
    }
}
