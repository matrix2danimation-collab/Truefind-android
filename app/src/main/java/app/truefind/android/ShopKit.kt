package app.truefind.android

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
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.mapNotNull { o ->
            val id = o.optString("id"); val kind = o.optString("kind"); val price = o.optInt("price", 0)
            if (id.isEmpty() || (kind != "avatar" && kind != "template") || price < 1) null
            else ShopItemV(id, kind, o.optString("name").ifEmpty { if (kind == "avatar") "Avatar" else "Template" }, o.optString("art"), price, o.optBoolean("owned"),
                kind == "template" && o.optBoolean("owned") && id == inUse)
        }
    }
    /** the template the member's Home card is in now ("" = none) */
    fun active(d: JSONObject?): String = d?.optString("active").orEmpty().takeIf { it != "null" }.orEmpty()
    /** a template drawn as a ticket card (the premium Home cards; their ids are TK's "pt_…") */
    fun ticket(item: ShopItemV?): TK.Style? = if (item == null || item.kind != "template") null else TK.premium(item.id)
    fun coins(d: JSONObject?): Long? = if (d != null && d.has("coins") && !d.isNull("coins")) d.optLong("coins") else null

    sealed class Buy {
        class Done(val coins: Long?) : Buy()
        class Short(val need: Int, val coins: Long?) : Buy()
        class Failed(val message: String) : Buy()
    }
    /** what a Buy answer means: bought (or already mine), not enough coins, or a failure to show */
    fun buy(status: Int, d: JSONObject): Buy = when {
        status in 200..299 && d.optBoolean("ok") -> Buy.Done(coins(d))
        status == 402 && d.optString("error") == "coins" -> Buy.Short(d.optInt("need", 0).coerceAtLeast(1), coins(d))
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
                  private val myName: () -> String = { "" }, private val myFace: () -> String = { "" }) : FrameLayout(ctx) {
    private val grid = Tf.col(ctx)
    private val sv = ScrollView(ctx)
    private val coinText = Tf.t(ctx, "", 14f, Ui.c("#B45309"))
    /** test pictures only: the page scrolled to its end */
    fun previewScroll() { sv.post { sv.scrollTo(0, grid.height) } }
    /** Home's measures (390-wide design px): the template cards are exactly Home's size */
    private val m = ctx.resources.displayMetrics.let { Zm(kotlin.math.min(it.widthPixels / it.density, 480f) / 390f) }
    /** the Templates shop (owner, 4 Dec 2026 "B1"): a black velvet page, one template big in a gold light, the others to pick below, the gold Buy bar */
    private val velvet = kind == "template"
    private var picked: String? = null
    private val bar = FrameLayout(ctx)
    init {
        background = if (velvet) Velvet.page() else T36.page()
        isClickable = true
        val page = Tf.col(ctx)
        val head = Tf.row(ctx).apply { setPadding(Ui.dpi(8f), Ui.dpi(8f), Ui.dpi(16f), Ui.dpi(8f)); background = Tf.box(if (velvet) Velvet.INK else WC.head, 0f) }
        head.addView(FrameLayout(ctx).apply {
            background = Tf.circle(Color.argb(41, 255, 255, 255)); contentDescription = "Back"
            addView(ImageView(ctx).apply { setImageDrawable(Tf.lu(Lu.ChevronLeft, Color.WHITE, 22f, 2.4f)) }, LayoutParams(-2, -2, Gravity.CENTER))
            setOnClickListener { close() }; Ui.pressable(this, .95f)
        }, Tf.ll(Ui.dpi(40f), Ui.dpi(40f), r = 10f))
        head.addView(Tf.t(ctx, if (ShopUi.isAvatar(kind)) "Avatars" else "Templates", 18f, if (velvet) Velvet.CREAM else Color.WHITE), Tf.ll(0, Tf.W, 1f))
        val pill = Tf.row(ctx).apply { background = Tf.box(if (velvet) Color.argb(38, 226, 192, 100) else Color.WHITE, 99f); setPadding(Ui.dpi(10f), Ui.dpi(4f), Ui.dpi(12f), Ui.dpi(4f)) }
        if (velvet) coinText.setTextColor(Velvet.GOLD_T)
        pill.addView(WCoins.flat(ctx, 16f), Tf.ll(Ui.dpi(16f), Ui.dpi(16f), r = 5f))
        pill.addView(coinText)
        head.addView(pill)
        page.addView(head, Tf.ll(Tf.M, Tf.W))
        sv.isVerticalScrollBarEnabled = false; sv.overScrollMode = View.OVER_SCROLL_NEVER
        grid.setPadding(Ui.dpi(16f), Ui.dpi(16f), Ui.dpi(16f), Ui.dpi(28f))
        sv.addView(grid, LayoutParams(-1, -2))
        page.addView(sv, Tf.ll(Tf.M, 0, 1f))
        if (velvet) page.addView(bar, Tf.ll(Tf.M, Ui.dpi(58f), l = 14f, t = 8f, r = 14f, b = 18f))
        addView(page, LayoutParams(-1, -1))
        refresh()
    }
    fun refresh() {
        val ctx = context
        coinText.text = coins()?.toString() ?: "—"
        grid.removeAllViews()
        val list = items().filter { it.kind == kind }
        if (list.isEmpty()) {
            grid.addView(Tf.t(ctx, "Nothing here right now.", 14f, PC.sub, false).apply { gravity = Gravity.CENTER }, Tf.ll(Tf.M, Tf.W, t = 40f))
            return
        }
        if (velvet && list.all { ShopData.ticket(it) != null }) { velvetShop(list); return }
        val size = if (ShopUi.isAvatar(kind)) 84f else 92f
        var row: LinearLayout? = null
        list.forEachIndexed { i, it ->
            if (i % 3 == 0) { row = Tf.row(ctx, Gravity.TOP); grid.addView(row, Tf.ll(Tf.M, Tf.W).apply { if (i > 0) topMargin = Ui.dpi(18f) }) }
            row?.addView(ShopUi.tile(ctx, it, size, onTap), Tf.ll(0, Tf.W, 1f))
        }
        // the last line keeps three places, so the tiles never stretch
        val left = (3 - list.size % 3) % 3
        repeat(left) { row?.addView(View(ctx), Tf.ll(0, 1, 1f)) }
    }

    /**
     * The Templates shop (owner, 4 Dec 2026 "B1"): "THE PREMIUM COLLECTION", the picked template's name, the member's
     * own card in it — big, in a gold light — what it gives, then every template to pick from (round swatches), and the
     * gold bar at the bottom: "Buy <name>  🪙 price" (owned: "Use <name>", in use: "✓ In use"). No call button on the
     * card: a template is bought, not called.
     */
    private fun velvetShop(list: List<ShopItemV>) {
        val ctx = context
        val cur = list.firstOrNull { it.id == picked } ?: list.firstOrNull { it.active } ?: list.first()
        picked = cur.id
        val st = ShopData.ticket(cur) ?: return
        grid.setPadding(0, Ui.dpi(18f), 0, Ui.dpi(16f))
        grid.gravity = Gravity.CENTER_HORIZONTAL
        grid.addView(Tf.t(ctx, "THE PREMIUM COLLECTION", 11f, Velvet.GOLD_D).apply { letterSpacing = .27f; gravity = Gravity.CENTER }, Tf.ll(Tf.M, Tf.W))
        grid.addView(Tf.t(ctx, cur.name, 24f, Velvet.CREAM).apply { gravity = Gravity.CENTER; letterSpacing = .02f }, Tf.ll(Tf.M, Tf.W, t = 6f))
        // the card, big (1.6 × Home's), drawn at that size (sharp), with a gold glow under it
        val big = Zm(m.z * 1.6f)
        val stage = FrameLayout(ctx).apply { clipChildren = false; clipToPadding = false; background = Velvet.glow() }
        stage.addView(TK.Card(ctx, big, st, myName().ifEmpty { "You" }, myFace(), true, false, "", TK.Icon.NONE, null, null).apply { elevation = Ui.dp(14f) },
            LayoutParams(big.pi(118f), big.pi(TK.HEIGHT_NB), Gravity.CENTER))
        grid.addView(stage, Tf.ll(Tf.M, big.pi(TK.HEIGHT_NB) + Ui.dpi(40f), t = 10f))
        grid.addView(Tf.t(ctx, Velvet.about(cur.id), 13f, Velvet.MUTED, false).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.25f) }, Tf.ll(Tf.M, Tf.W, l = 30f, t = 8f, r = 30f))
        // every template, to pick
        val hs = HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; clipToPadding = false; setPadding(Ui.dpi(10f), 0, Ui.dpi(10f), 0) }
        val line = Tf.row(ctx, Gravity.TOP)
        list.forEach { it ->
            val sw = ShopData.ticket(it) ?: return@forEach
            val on = it.id == cur.id
            val cell = Tf.col(ctx, Gravity.CENTER_HORIZONTAL).apply {
                contentDescription = "${it.name}, ${if (it.active) "in use" else if (it.owned) "owned" else "${it.price} coins"}"
                setOnClickListener { _ -> if (picked != it.id) { picked = it.id; refresh() } }
                Ui.pressable(this, .95f)
            }
            cell.addView(View(ctx).apply { background = Velvet.Swatch(sw, on) }, Tf.ll(Ui.dpi(56f), Ui.dpi(56f)))
            cell.addView(Tf.t(ctx, it.name, 10.5f, if (on) Velvet.CREAM else Velvet.MUTED, on).apply { gravity = Gravity.CENTER; maxLines = 2; setLineSpacing(0f, 1.05f) }, Tf.ll(Tf.M, Tf.W, t = 6f))
            val tag = if (it.active) "In use" else if (it.owned) "Owned" else "${it.price}"
            cell.addView(Tf.t(ctx, tag, 10.5f, if (it.owned) Velvet.GREEN else Velvet.GOLD_T).apply { gravity = Gravity.CENTER }, Tf.ll(Tf.M, Tf.W, t = 1f))
            line.addView(cell, Tf.ll(Ui.dpi(72f), Tf.W))
        }
        hs.addView(line, LayoutParams(-2, -2))
        grid.addView(hs, Tf.ll(Tf.M, Tf.W, t = 22f))
        hs.post { val i = list.indexOfFirst { it.id == cur.id }; if (i > 2) hs.scrollTo(Ui.dpi(72f) * (i - 2), 0) }
        // the gold bar
        bar.removeAllViews()
        val label = Tf.row(ctx).apply { setPadding(Ui.dpi(20f), 0, Ui.dpi(20f), 0) }
        if (cur.active) {
            bar.background = Tf.box(Color.argb(30, 226, 192, 100), 18f, 1f, Color.argb(90, 226, 192, 100))
            label.gravity = Gravity.CENTER
            label.addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(Lu.Check, Velvet.GOLD_T, 18f, 3f)) }, Tf.ll(Ui.dpi(18f), Ui.dpi(18f), r = 6f))
            label.addView(Tf.t(ctx, "In use on your Home card", 16f, Velvet.GOLD_T))
            bar.setOnClickListener(null); bar.isClickable = false
        } else {
            bar.background = Velvet.goldBar()
            label.gravity = Gravity.CENTER_VERTICAL
            label.addView(Tf.t(ctx, (if (cur.owned) "Use " else "Buy ") + cur.name, 17f, Velvet.INK_T).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }, Tf.ll(0, Tf.W, 1f))
            if (!cur.owned) {
                label.addView(WCoins.flat(ctx, 18f), Tf.ll(Ui.dpi(18f), Ui.dpi(18f), r = 5f))
                label.addView(Tf.t(ctx, "${cur.price}", 17f, Velvet.INK_T))
            }
            bar.setOnClickListener { onTap(cur) }
            Ui.pressable(bar, .97f)
        }
        bar.contentDescription = if (cur.active) "${cur.name} is in use" else if (cur.owned) "Use ${cur.name}" else "Buy ${cur.name} for ${cur.price} coins"
        bar.addView(label, LayoutParams(-1, -1))
    }
}

/** the Templates shop's look (owner, 4 Dec 2026 "B1": black velvet and gold) */
object Velvet {
    val INK = Ui.c("#0E0D14")
    val CREAM = Ui.c("#F6E7BC")
    val GOLD_D = Ui.c("#C9A862")
    val GOLD_T = Ui.c("#F1D27A")
    val MUTED = Ui.c("#B9AFD0")
    val GREEN = Ui.c("#4ADE80")
    val INK_T = Ui.c("#2B1D05")
    /** the page: black with a soft plum light at the top */
    fun page(): android.graphics.drawable.Drawable = object : android.graphics.drawable.Drawable() {
        private val p = android.graphics.Paint()
        override fun draw(c: android.graphics.Canvas) {
            val b = bounds
            c.drawColor(INK)
            p.shader = android.graphics.RadialGradient(b.exactCenterX(), b.top + b.height() * .28f, b.width() * .9f,
                intArrayOf(Ui.c("#2A2438"), INK), floatArrayOf(0f, 1f), android.graphics.Shader.TileMode.CLAMP)
            c.drawRect(b, p)
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.OPAQUE
    }
    /** the gold light under the big card */
    fun glow(): android.graphics.drawable.Drawable = object : android.graphics.drawable.Drawable() {
        private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        override fun draw(c: android.graphics.Canvas) {
            val b = bounds
            val cx = b.exactCenterX(); val cy = b.bottom - Ui.dp(14f)
            p.shader = android.graphics.RadialGradient(cx, cy, Ui.dp(120f), intArrayOf(Color.argb(90, 226, 192, 100), Color.argb(0, 226, 192, 100)), null, android.graphics.Shader.TileMode.CLAMP)
            c.save(); c.scale(1f, .22f, cx, cy); c.drawCircle(cx, cy, Ui.dp(120f), p); c.restore()
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }
    /** the gold Buy bar */
    fun goldBar(): android.graphics.drawable.Drawable = object : android.graphics.drawable.Drawable() {
        private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        private val r = android.graphics.RectF()
        override fun draw(c: android.graphics.Canvas) {
            r.set(bounds)
            p.shader = TK.css(100f, r.left, r.top, r.width(), r.height(), intArrayOf(Ui.c("#B8892B"), Ui.c("#F1DA8C"), Ui.c("#E2C064"), Ui.c("#B8892B")), floatArrayOf(0f, .45f, .6f, 1f))
            c.drawRoundRect(r, Ui.dp(18f), Ui.dp(18f), p)
        }
        override fun setAlpha(alpha: Int) { p.alpha = alpha }
        override fun setColorFilter(cf: android.graphics.ColorFilter?) { p.colorFilter = cf }
        @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }
    /** what a template gives, in a line */
    fun about(id: String): String {
        val metal = when (id) { "pt_pearl_silver", "pt_sapphire_silver", "pt_ice_silver" -> "Silver"; "pt_lilac_rose_gold" -> "Rose gold"; else -> "Gold" }
        return "$metal ring round your photo · ${metal.lowercase()} doodles · a crown before your name. Everyone on Home sees it."
    }
    /** a round swatch: the template's top with its foil ring in the middle; the picked one ringed in gold */
    class Swatch(private val st: TK.Style, private val on: Boolean) : android.graphics.drawable.Drawable() {
        private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        override fun draw(c: android.graphics.Canvas) {
            val b = bounds
            val cx = b.exactCenterX(); val cy = b.exactCenterY()
            val r = b.width() / 2f - Ui.dp(5f)
            if (on) { p.shader = null; p.color = Color.argb(64, 226, 192, 100); c.drawCircle(cx, cy, r + Ui.dp(5f), p); p.color = Ui.c("#E2C064"); c.drawCircle(cx, cy, r + Ui.dp(2.5f), p) }
            else { p.shader = null; p.color = Color.argb(46, 255, 255, 255); c.drawCircle(cx, cy, r + Ui.dp(1.2f), p) }
            p.color = Color.WHITE   // full strength again (the ring under it was see-through)
            p.shader = st.top.shader(cx - r, cy - r, 2 * r, 2 * r); c.drawCircle(cx, cy, r, p)
            val rr = r * .48f
            p.shader = st.ring?.shader(cx - rr, cy - rr, 2 * rr, 2 * rr); if (p.shader == null) p.color = Color.WHITE
            c.drawCircle(cx, cy, rr, p)
            p.shader = null
        }
        override fun setAlpha(alpha: Int) { p.alpha = alpha }
        override fun setColorFilter(cf: android.graphics.ColorFilter?) { p.colorFilter = cf }
        @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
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
        val tap = ShopData.newTap()
        var close: () -> Unit = {}
        var busy = false
        var have = coins
        var shortBy: Int? = coins?.let { if (it < item.price) (item.price - it).toInt() else null }

        val panel = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; background = Tf.topRound(Color.WHITE, 26f); isClickable = true }
        val head = Tf.row(ctx).apply { background = Tf.topRound(WC.head, 26f); setPadding(Ui.dpi(16f), Ui.dpi(16f), Ui.dpi(16f), Ui.dpi(40f)) }
        head.addView(FrameLayout(ctx).apply {
            background = Tf.circle(Color.argb(41, 255, 255, 255)); contentDescription = "Close"
            addView(ImageView(ctx).apply { setImageDrawable(Tf.lu(Lu.X, Color.WHITE, 18f, 2.4f)) }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
            setOnClickListener { if (!busy) close() }
        }, Tf.ll(Ui.dpi(36f), Ui.dpi(36f)))
        head.addView(Tf.t(ctx, if (ShopUi.isAvatar(item.kind)) "Buy avatar" else if (item.owned) "Template" else "Buy template", 18f, Color.WHITE), Tf.ll(l = 10f))
        panel.addView(head, Tf.ll(Tf.M, Tf.W))

        val card = Tf.col(ctx, Gravity.CENTER_HORIZONTAL).apply {
            background = Tf.box(Color.WHITE, 20f, 1f, WC.line); elevation = Ui.dp(3f)
            setPadding(Ui.dpi(16f), Ui.dpi(20f), Ui.dpi(16f), Ui.dpi(18f))
        }
        val round = ShopUi.isAvatar(item.kind)
        if (ticket != null) {
            // a premium template: the very ticket it gives on Home, Home's size, on Home's page colour
            val m = ctx.resources.displayMetrics.let { Zm(kotlin.math.min(it.widthPixels / it.density, 480f) / 390f) }
            val cw = (ctx.resources.displayMetrics.widthPixels - 4 * m.pi(9f)) / 3
            val pad = FrameLayout(ctx).apply { background = Tf.box(TK.PAGE, 18f); setPadding(Ui.dpi(18f), Ui.dpi(14f), Ui.dpi(18f), Ui.dpi(16f)); clipChildren = false; clipToPadding = false }
            pad.addView(TK.Card(ctx, m, ticket, myName.ifEmpty { "You" }, myFace, true, false, "", TK.Icon.NONE, null, null),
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
        priceRow.addView(WCoins.flat(ctx, 18f), Tf.ll(Ui.dpi(18f), Ui.dpi(18f), r = 5f))
        priceRow.addView(Tf.t(ctx, "${item.price} coins", 16f, Ui.c("#B45309")))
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
                item.owned && item.active -> { note.text = "Your card on Home shows in this style."; note.setTextColor(PC.green); barText.text = "OK"; bar.contentDescription = "OK" }
                item.owned && use != null && item.kind == "template" -> { note.text = "You own this."; note.setTextColor(PC.green); barText.text = "Use this card"; bar.contentDescription = "Use this card" }
                item.owned -> { note.text = "You own this."; note.setTextColor(PC.green); barText.text = "OK"; bar.contentDescription = "OK" }
                shortBy != null -> { note.text = "You have ${have ?: 0} coins — ${shortBy} more needed."; note.setTextColor(PC.red); barText.text = "Add coins"; bar.contentDescription = "Add coins" }
                else -> { note.text = if (have != null) "You have $have coins." else ""; note.setTextColor(WC.sub); barText.text = "Buy for ${item.price} coins"; bar.contentDescription = "Buy for ${item.price} coins" }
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
                        else { paint(); note.text = error ?: "Could not change your card. Please try again."; note.setTextColor(PC.red) }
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
                            is ShopData.Buy.Short -> { have = res.coins ?: have; shortBy = res.need; paint() }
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
