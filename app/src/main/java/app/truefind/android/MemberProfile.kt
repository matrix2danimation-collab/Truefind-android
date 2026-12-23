package app.truefind.android

import androidx.core.view.isEmpty

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import org.json.JSONObject

/**
 * Another member's profile (owner, 4 Dec 2026): the same Instagram-style top as his own Profile — big photo on the
 * left, name, Online, place, Followers · Following — then Follow and Message, the bio, the interests and their photos
 * and reels in Instagram's grid (8 Dec 2026), and at the end when they joined and the rights line. Opens from the
 * Followers / Following list. The data: the server's follow { action: "profile" } (public fields only: never phone,
 * e-mail, UPI or verification files).
 */
object MemberProfile {
    /**
     * Where the page lives: its pop-up layer, the short messages, moving to another page, and (opened from a chat)
     * "Back to Chat" in place of Message and the chat's own ⋮ (Block / Unblock, Report).
     */
    class Host(val layer: TfLayer, val toast: TfToast, val go: (String) -> Unit, val root: FrameLayout,
               val fromChat: Boolean = false, val chatMenu: ((View, () -> Unit) -> Unit)? = null)

    /** [onChanged]: they were followed / unfollowed / blocked here (the list behind can ask again) */
    fun open(pages: NativePages, userId: String, onChanged: () -> Unit = {}) =
        open(Host(pages.layer, pages.toast, { pages.go(it) }, pages.rootView()), userId, onChanged)

    /** test screens only: the page opened last */
    var last: java.lang.ref.WeakReference<MemberProfilePage>? = null
    fun open(host: Host, userId: String, onChanged: () -> Unit = {}): () -> Unit {
        if (userId.isEmpty()) return {}
        val page = MemberProfilePage(host.layer.ctx, host, userId, onChanged)
        last = java.lang.ref.WeakReference(page)
        page.close = host.layer.page(page, z = 14f) { page.alive = false }
        return { page.close() }
    }
}

@SuppressLint("ViewConstructor")
class MemberProfilePage(ctx: Context, private val pages: MemberProfile.Host, private val userId: String, private val onChanged: () -> Unit) : FrameLayout(ctx) {
    var close: () -> Unit = {}
    var alive = true
    private var p: JSONObject? = null
    private var error = ""
    private var busy = false
    private val scroll = ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; isFillViewport = true }
    private val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

    init {
        background = T36.page()
        scroll.addView(col, LayoutParams(-1, -2))
        addView(scroll, LayoutParams(-1, -1))
        // pull down at the top: the profile again (owner, 4 Dec 2026: "manual refresh too")
        PullRefresh.inPlace(scroll, canPull = { !busy }) { done -> load(done) }
        render()
        load()
    }

    /** while the page is open its numbers and follow state come again by themselves every 20 s (owner, 4 Dec 2026) */
    private val again = Runnable { if (alive && isAttachedToWindow) { if (!busy) load(quiet = true); schedule() } }
    private fun schedule() { removeCallbacks(again); postDelayed(again, 20_000) }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); schedule() }
    override fun onDetachedFromWindow() { removeCallbacks(again); super.onDetachedFromWindow() }

    private fun load(done: () -> Unit = {}, quiet: Boolean = false) {
        if (!quiet) error = ""
        Api.invoke("follow", JSONObject().put("action", "profile").put("user_id", userId)) { r ->
            done()
            if (!alive) return@invoke
            val got = r.data.optJSONObject("profile")
            if (r.ok && got != null) { if (got.toString() == p?.toString()) return@invoke; p = got }
            else if (quiet && p != null) return@invoke
            else error = r.data.optString("error").takeIf { it.isNotEmpty() && it.length < 120 } ?: if (r.status == 0) "No internet. Check your connection and try again." else "Could not open this profile. Please try again."
            render()
        }
    }

    private fun bar(): View {
        val ctx = context
        val bar = FrameLayout(ctx)
        fun circle(icon: String, desc: String, go: (View) -> Unit) = FrameLayout(ctx).apply {
            background = Tf.circle(Color.WHITE); elevation = Ui.dp(1.5f); contentDescription = desc
            addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(icon, ProfileHead.INK, 20f, 2f)) }, LayoutParams(-2, -2, Gravity.CENTER))
            setOnClickListener { go(this) }; Ui.pressable(this, .94f)
        }
        bar.addView(circle("<path d=\"M19 12H5\"/><path d=\"m12 19-7-7 7-7\"/>", "Back") { close() }, LayoutParams(Ui.dpi(42f), Ui.dpi(42f), Gravity.START or Gravity.CENTER_VERTICAL))
        if (p != null && p?.optBoolean("me") != true) bar.addView(circle(Lu.EllipsisVertical, "More") { v -> pages.chatMenu?.invoke(v) { close() } ?: menu() }, LayoutParams(Ui.dpi(42f), Ui.dpi(42f), Gravity.END or Gravity.CENTER_VERTICAL))
        return bar
    }

    private fun render() {
        val ctx = context
        col.removeAllViews()
        val top = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; clipChildren = false
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Ui.c("#D6CDFF"), Ui.c("#E5E0FF"), T36.BG))
            setPadding(Ui.dpi(16f), Ui.dpi(8f), Ui.dpi(16f), Ui.dpi(14f))
        }
        top.addView(bar(), LinearLayout.LayoutParams(-1, Ui.dpi(48f)))
        col.addView(top, LinearLayout.LayoutParams(-1, -2))
        val d = p
        if (d == null) {
            val c = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(Ui.dpi(24f), Ui.dpi(80f), Ui.dpi(24f), 0) }
            if (error.isEmpty()) c.addView(TfLoader(ctx, 30f, PC.head), LinearLayout.LayoutParams(Ui.dpi(30f), Ui.dpi(30f)))
            else {
                c.addView(Tf.t(ctx, error, 14.5f, PC.sub, false).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-1, -2))
                c.addView(PUi.btn(ctx, "Try again", "primary", Lu.RefreshCw, 17f) { error = ""; render(); load() }, LinearLayout.LayoutParams(Ui.dpi(200f), Ui.dpi(46f)).apply { topMargin = Ui.dpi(16f) })
            }
            col.addView(c, LinearLayout.LayoutParams(-1, -2))
            return
        }
        val name = d.optString("name").ifEmpty { "Member" }
        val online = d.optBoolean("online")
        val place = listOf(d.optString("city"), d.optString("state")).filter { it.isNotBlank() }.joinToString(", ")
        val photos = Tf.arr(d.optJSONArray("photos")).map { it.optString("uri") }.filter { it.isNotBlank() }
        val face = TrueFindArt.selected(d.optString("card_avatar"))?.let { listOf("asset:$it") }
            ?: listOf(d.optString("photo"), d.optString("photo_thumb")).filter { it.isNotBlank() }
        val head = ProfileHead.build(ctx, face, name, d.optBoolean("verified"), online, if (online) "Online" else "Offline", place,
            d.optLong("followers"), d.optLong("following"), { openList("followers") }, { openList("following") }, null,
            // the template this member uses — the same ring as round their photo on Home (owner, 8 Dec 2026)
            if (d.optBoolean("me")) (MyRing.style ?: d.optString("card_style")) else d.optString("card_style"))   // (no "Verified Expert" badge: Expert Talk is closed since 22 Dec 2026)
        head.photoBox.setOnClickListener { if (face.isNotEmpty()) PViewer.open(pages.layer, face.take(1), name, emptyList()) }
        top.addView(head.view, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(4f) })

        val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dpi(16f), 0, Ui.dpi(16f), Ui.dpi(40f)) }
        // ── Follow · Message ──
        if (!d.optBoolean("me")) {
            val btns = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            val iFollow = d.optBoolean("i_follow")
            val label = if (iFollow) "Following" else if (d.optBoolean("follows_me")) "Follow back" else "Follow"
            val fb = if (busy) FrameLayout(ctx).apply { background = ProfileHead.pinkFill(12f); addView(TfLoader(ctx, 18f, Color.WHITE), LayoutParams(Ui.dpi(18f), Ui.dpi(18f), Gravity.CENTER)) }
                else ProfileHead.button(ctx, label, if (iFollow) Lu.Check else USER_PLUS, !iFollow) { tapFollow() }
            btns.addView(fb, LinearLayout.LayoutParams(0, Ui.dpi(46f), 1f))
            btns.addView(if (pages.fromChat) ProfileHead.button(ctx, "Back to Chat", Lu.MessageCircle, false) { close() }
                else ProfileHead.button(ctx, "Message", Lu.MessageCircle, false) { message() }, LinearLayout.LayoutParams(0, Ui.dpi(46f), 1f).apply { leftMargin = Ui.dpi(10f) })
            body.addView(btns, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(2f) })
        }
        // ── Bio ──
        val bio = d.optString("bio").trim()
        if (bio.isNotEmpty()) {
            val b = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(Ui.c("#EEEAFF"), Ui.c("#DFD8FF"))).apply { cornerRadius = Ui.dp(16f) }
                setPadding(Ui.dpi(16f), Ui.dpi(14f), Ui.dpi(16f), Ui.dpi(14f))
            }
            b.addView(Tf.t(ctx, "Bio", 15.5f, ProfileHead.INK).lineH(20f))
            b.addView(Tf.t(ctx, bio, 14f, Ui.c("#424C63"), false).lineH(20f), LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(4f) })
            body.addView(b, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(14f) })
        }
        // ── Interests ──
        val interests = Tf.strs(d.optJSONArray("interests")).filter { it.isNotBlank() }
        if (interests.isNotEmpty()) {
            body.addView(secHead(Lu.Sparkles, "Interests"), LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(18f) })
            val flow = SdProfileView.Flow(ctx, 8f)
            for (t in interests) flow.addView(Tf.t(ctx, t, 13.5f, Ui.c("#4A2FC5")).apply {
                background = Tf.box(Color.WHITE, 999f, 1f, Ui.c("#E1DBFF")); setPadding(Ui.dpi(14f), Ui.dpi(8f), Ui.dpi(14f), Ui.dpi(8f))
            })
            body.addView(flow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(10f) })
        }
        // ── Photos & reels like Instagram (owner, 8 Dec 2026): the grid / reels tabs, three across in tall places from
        // edge to edge; a tap shows the photo big or plays the reel ──
        val reels = PostGrid.reelsOf(d.optJSONArray("reels"))
        if (photos.isNotEmpty() || reels.isNotEmpty()) {
            body.addView(secHead(Lu.Image, "Photos"), LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(18f) })
            val posts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            postsBox = posts
            fillPosts(posts, photos, reels, name)
            body.clipToPadding = false
            body.addView(posts, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(8f); leftMargin = -Ui.dpi(16f); rightMargin = -Ui.dpi(16f) })
        } else postsBox = null
        // ── the end: when they joined, and the rights line (owner, 8 Dec 2026) ──
        body.addView(PostGrid.footer(ctx, d.optString("joined")), LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(36f) })
        col.addView(body, LinearLayout.LayoutParams(-1, -2))
    }

    private fun secHead(icon: String, title: String): View {
        val ctx = context
        val r = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        r.addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(icon, Ui.c("#6C4BFF"), 20f, 2f)) }, LinearLayout.LayoutParams(Ui.dpi(20f), Ui.dpi(20f)).apply { rightMargin = Ui.dpi(8f) })
        r.addView(Tf.t(ctx, title, 17f, ProfileHead.INK).lineH(22f))
        return r
    }

    /** which tab of the grid shows: 0 = photos and reels, 1 = reels only */
    private var postTab = 0
    private var postsBox: LinearLayout? = null
    private fun fillPosts(box: LinearLayout, photos: List<String>, reels: List<PostGrid.Post>, name: String) {
        val ctx = context
        box.removeAllViews()
        box.addView(PostGrid.tabs(ctx, postTab) { t -> if (t != postTab) { postTab = t; fillPosts(box, photos, reels, name) } }, LinearLayout.LayoutParams(-1, Ui.dpi(48f)))
        val grid = PostGrid.Grid(ctx)
        if (postTab == 0) photos.forEachIndexed { i, uri ->
            val cell = PostGrid.tile(ctx, PostGrid.Post(false, uri, ""), "Photo ${i + 1} of $name")
            cell.setOnClickListener { PViewer.open(pages.layer, listOf(uri), name, emptyList()) }
            grid.addView(cell)
        }
        reels.forEachIndexed { i, r ->
            val cell = PostGrid.tile(ctx, r, "Reel ${i + 1} of $name")
            cell.setOnClickListener { ReelPage.open(pages.layer, r.ref, r.thumb, "Reel of $name", null) }
            grid.addView(cell)
        }
        if (grid.isEmpty()) box.addView(PostGrid.empty(ctx, "No reels yet."), LinearLayout.LayoutParams(-1, -2))
        else box.addView(grid, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(2f) })
    }

    /** test screens: the grid near the top, or the very end of the page */
    fun previewScroll(toEnd: Boolean) {
        post {
            val box = postsBox
            if (toEnd || box == null) { scroll.scrollTo(0, col.height); return@post }
            var y = 0; var v: View = box
            while (v !== col) { y += v.top; v = (v.parent as? View) ?: break }
            scroll.scrollTo(0, (y - Ui.dpi(120f)).coerceAtLeast(0))
        }
    }

    /** their Followers / Following, Instagram style (owner, 4 Dec 2026) */
    fun openList(kind: String) {
        val d = p ?: return
        val page = MemberPeoplePage(context, pages, userId, d.optString("name").ifEmpty { "Member" }, kind, d.optLong("followers"), d.optLong("following"))
        page.close = pages.layer.page(page, z = 16f) { page.alive = false; load(quiet = true) }
    }

    // ── Follow / Unfollow ──
    private fun tapFollow() {
        val d = p ?: return
        if (busy) return
        if (d.optBoolean("i_follow")) {
            PConfirm(pages.layer, "Unfollow ${Tf.firstName(d.optString("name")).ifEmpty { "them" }}?", "They will be removed from your Following list. You can follow them again anytime.", "Unfollow",
                danger = true, dark = true, onConfirm = { box -> box.close(); setFollow(false) })
        } else setFollow(true)
    }
    private fun setFollow(on: Boolean) {
        val d = p ?: return
        busy = true; render()
        Api.invoke("follow", JSONObject().put("action", "set").put("user_id", userId).put("on", on)) { r ->
            if (!alive) return@invoke
            busy = false
            if (r.ok && !PR.truthy(r.data.opt("error"))) {
                val was = d.optBoolean("i_follow")
                d.put("i_follow", on)
                if (was != on) d.put("followers", maxOf(0L, d.optLong("followers") + if (on) 1 else -1))
                onChanged()
            } else toast(r.data.optString("error").takeIf { it.isNotEmpty() && it.length < 120 } ?: "Couldn't update. Try again.", true, top = true, ms = 3000, style = "profile")
            render()
        }
    }

    // ── Message: their Reconnect chat (the same steps as Reconnect's own button) ──
    private fun message() {
        val d = p ?: return
        if (busy) return
        busy = true
        Api.invoke("reconnect", JSONObject().put("action", "open").put("other_user_id", userId)) { r ->
            if (!alive) return@invoke
            busy = false
            val res = r.data
            val id = res.optString("match_id")
            if (!r.ok || id.isEmpty()) {
                toast(res.optString("message").ifEmpty { res.optString("error") }.ifEmpty { "Could not open the chat. Please try again." }, true, top = true, ms = 3000, style = "profile")
                return@invoke
            }
            val other = JSONObject().put("user_id", userId).put("name", d.optString("name")).put("photo", d.optString("photo")).put("photo_thumb", d.optString("photo_thumb"))
                .put("verified", d.optBoolean("verified")).put("online", d.optBoolean("online")).put("age", d.opt("age") ?: JSONObject.NULL).put("gender", d.optString("gender"))
            val open = res.optBoolean("open")
            val credits = res.optInt("credits", 0)
            val free = res.optInt("free_left", 0)
            val chat = JSONObject().put("match_id", id).put("open", open).put("other", other)
            when {
                open -> { ChatCache.putChat(chat); goChat(id) }
                credits >= 1 || free < 1 -> {
                    val w = pages.root.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
                    val h = pages.root.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
                    // (today's 3 free chats used up — owner, 7 Dec 2026: the card says why)
                    val why = if (res.optBoolean("free_limit")) "Free messages are for 3 people a day — used up today" else ""
                    ReconnectSheet.show(context, w, h, ReconnectSheet.Person(userId, id, d.optString("name"), d.optString("photo_thumb").ifEmpty { d.optString("photo") }, why),
                        { v -> pages.layer.fade(v, 40f) }, onOpen = { cid -> goChat(cid) }, onAddCoins = { close(); postDelayed({ pages.go("/wallet") }, 200) })
                }
                else -> {
                    // a boy's first of his 2 free messages, sent by itself (as in Reconnect)
                    if (free >= 2) ChatOutbox.add(id, "Hi 👋", null)
                    ChatCache.putChat(chat.put("free_left", if (free >= 2) free - 1 else free))
                    goChat(id)
                }
            }
        }
    }
    private fun goChat(id: String) { close(); postDelayed({ pages.go("/chat/$id") }, 200) }
    private fun toast(text: String, bad: Boolean, top: Boolean = true, ms: Long = 3000, style: String = "profile") = pages.toast.show(text, bad, top = top, ms = ms, style = style)

    // ── ⋮ : Block ──
    private fun menu() {
        val d = p ?: return
        val name = Tf.firstName(d.optString("name")).ifEmpty { "them" }
        PConfirm(pages.layer, "Block $name?", "They can't see you or call you, and you stop following each other. You can unblock them in Settings → Blocked users.", "Block",
            danger = true, dark = true, onConfirm = { box ->
                Api.invoke("follow", JSONObject().put("action", "block").put("user_id", userId)) { r ->
                    box.close()
                    if (r.ok && !PR.truthy(r.data.opt("error"))) { toast("You blocked $name.", false, top = true, ms = 3000, style = "profile"); onChanged(); close() }
                    else toast("Could not block. Please try again.", true, top = true, ms = 3000, style = "profile")
                }
            })
    }

    companion object {
        const val USER_PLUS = "<path d=\"M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2\"/><circle cx=\"9\" cy=\"7\" r=\"4\"/><line x1=\"19\" x2=\"19\" y1=\"8\" y2=\"14\"/><line x1=\"22\" x2=\"16\" y1=\"11\" y2=\"11\"/>"
    }
}


/** One member's Followers / Following list (tabs), each person with my own Follow button; a tap opens their profile. */
@SuppressLint("ViewConstructor")
class MemberPeoplePage(ctx: Context, private val host: MemberProfile.Host, private val userId: String, private val name: String,
                       private var kind: String, private var followers: Long, private var following: Long) : FrameLayout(ctx) {
    var close: () -> Unit = {}
    var alive = true
    private val lists = HashMap<String, List<JSONObject>?>()
    private var error = ""
    private var busyId = ""
    private val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val tabs = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; background = Tf.box(Color.WHITE, 14f); setPadding(Ui.dpi(4f), Ui.dpi(4f), Ui.dpi(4f), Ui.dpi(4f)) }
    private val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dpi(16f), Ui.dpi(14f), Ui.dpi(16f), Ui.dpi(40f)) }
    private val scroll = ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; isFillViewport = true }

    init {
        background = T36.page()
        val top = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Ui.c("#D6CDFF"), Ui.c("#E5E0FF"), T36.BG))
            setPadding(Ui.dpi(16f), Ui.dpi(8f), Ui.dpi(16f), Ui.dpi(10f))
        }
        val bar = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        bar.addView(FrameLayout(ctx).apply {
            background = Tf.circle(Color.WHITE); elevation = Ui.dp(1.5f); contentDescription = "Back"
            addView(ImageView(ctx).apply { setImageDrawable(PUi.lu("<path d=\"M19 12H5\"/><path d=\"m12 19-7-7 7-7\"/>", ProfileHead.INK, 20f, 2f)) }, LayoutParams(-2, -2, Gravity.CENTER))
            setOnClickListener { close() }; Ui.pressable(this, .94f)
        }, LinearLayout.LayoutParams(Ui.dpi(42f), Ui.dpi(42f)))
        bar.addView(Tf.t(ctx, name, 18f, ProfileHead.INK).lineH(24f).ell(), LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = Ui.dpi(12f) })
        top.addView(bar, LinearLayout.LayoutParams(-1, Ui.dpi(48f)))
        top.addView(tabs, LinearLayout.LayoutParams(-1, Ui.dpi(48f)).apply { topMargin = Ui.dpi(10f) })
        col.addView(top, LinearLayout.LayoutParams(-1, -2))
        col.addView(body, LinearLayout.LayoutParams(-1, -2))
        scroll.addView(col, LayoutParams(-1, -2))
        addView(scroll, LayoutParams(-1, -1))
        PullRefresh.inPlace(scroll, canPull = { busyId.isEmpty() }) { done -> load(kind, done) }
        renderTabs(); render(); load(kind)
    }

    private fun renderTabs() {
        val ctx = context
        tabs.removeAllViews()
        listOf("followers" to "Followers", "following" to "Following").forEach { (id, label) ->
            val on = id == kind
            val n = if (id == "followers") followers else following
            tabs.addView(Tf.t(ctx, "$label ${ProfileHead.short(n)}", 14.5f, if (on) Color.WHITE else ProfileHead.SUB).apply {
                gravity = Gravity.CENTER; background = if (on) Tf.box(Ui.c("#6C4BFF"), 11f) else null; contentDescription = "$label: $n"
                setOnClickListener { if (kind != id) { kind = id; renderTabs(); render(); load(id) } }
            }, LinearLayout.LayoutParams(0, -1, 1f))
        }
    }

    private fun load(k: String, done: () -> Unit = {}) {
        if (lists[k] == null) error = ""
        Api.invoke("follow", JSONObject().put("action", "list").put("kind", k).put("user_id", userId)) { r ->
            done()
            if (!alive) return@invoke
            if (r.ok && !PR.truthy(r.data.opt("error"))) {
                lists[k] = Tf.arr(r.data.optJSONArray("people"))
                followers = r.data.optLong("followers", followers); following = r.data.optLong("following", following)
                error = ""
                renderTabs()
            } else if (lists[k] == null) error = r.data.optString("error").takeIf { it.isNotEmpty() && it.length < 120 } ?: "Could not load this list. Please try again."
            if (k == kind) render()
        }
    }

    private fun render() {
        val ctx = context
        body.removeAllViews()
        val rows = lists[kind]
        when {
            rows == null && error.isEmpty() -> body.addView(TfLoader(ctx, 28f, PC.head), LinearLayout.LayoutParams(Ui.dpi(28f), Ui.dpi(28f)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = Ui.dpi(40f) })
            rows == null -> {
                body.addView(Tf.t(ctx, error, 14f, PC.sub, false).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(30f) })
                body.addView(PUi.btn(ctx, "Try again", "primary", Lu.RefreshCw, 17f) { error = ""; render(); load(kind) }, LinearLayout.LayoutParams(Ui.dpi(200f), Ui.dpi(46f)).apply { gravity = Gravity.CENTER_HORIZONTAL; topMargin = Ui.dpi(14f) })
            }
            rows.isEmpty() -> body.addView(Tf.t(ctx, if (kind == "followers") "No followers yet." else "Not following anyone yet.", 14f, PC.sub, false).apply { gravity = Gravity.CENTER },
                LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(40f) })
            else -> {
                val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; background = Tf.box(Color.WHITE, 16f) }
                rows.forEachIndexed { i, p ->
                    if (i > 0) box.addView(View(ctx).apply { setBackgroundColor(Ui.c("#EEEAF8")) }, LinearLayout.LayoutParams(-1, Ui.dpi(1f)))
                    box.addView(row(p), LinearLayout.LayoutParams(-1, -2))
                }
                body.addView(box, LinearLayout.LayoutParams(-1, -2))
            }
        }
    }

    private fun row(p: JSONObject): View {
        val ctx = context
        val uid = p.optString("user_id")
        val nm = p.optString("name").ifEmpty { "Member" }
        val r = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = Ui.dpi(64f)
            setPadding(Ui.dpi(12f), Ui.dpi(8f), Ui.dpi(10f), Ui.dpi(8f)); contentDescription = "Open $nm's profile"
            setOnClickListener { if (busyId.isEmpty() && uid.isNotEmpty() && !p.optBoolean("me")) MemberProfile.open(host, uid) { load(kind) } }
        }
        Ui.pressable(r, .98f)
        val face = FrameLayout(ctx).apply { clipChildren = false }
        val img = PImg(ctx, round = true).apply { placeholder = Ui.c("#E9E7F2") }
        face.addView(img, LayoutParams(-1, -1))
        img.set(listOf(p.optString("photo_thumb"), p.optString("photo")).filter { it.isNotBlank() })
        if (p.optBoolean("online")) face.addView(View(ctx).apply { background = Tf.circle(PC.green, 2f, Color.WHITE) },
            LayoutParams(Ui.dpi(13f), Ui.dpi(13f), Gravity.END or Gravity.BOTTOM))
        r.addView(face, LinearLayout.LayoutParams(Ui.dpi(46f), Ui.dpi(46f)).apply { rightMargin = Ui.dpi(12f) })
        val mid = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val nr = ShrinkRow(ctx, Ui.dpi(5f))
        nr.addView(Tf.t(ctx, if (p.optBoolean("me")) "$nm (You)" else nm, 15f, ProfileHead.INK).lineH(20f).ell())
        if (p.optBoolean("verified")) nr.addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(Lu.BadgeCheck, Color.WHITE, 16f, 2f, "#6C4BFF")); layoutParams = ViewGroup.LayoutParams(Ui.dpi(16f), Ui.dpi(16f)) })
        mid.addView(nr, LinearLayout.LayoutParams(-2, -2))
        val place = listOf(p.optString("city"), p.optString("state")).filter { it.isNotBlank() }.joinToString(", ")
        val iF = p.optBoolean("i_follow"); val fm = p.optBoolean("follows_me")
        val tie = if (iF && fm) "You follow each other" else if (fm) "Follows you" else ""
        mid.addView(Tf.t(ctx, listOf(tie, place).filter { it.isNotEmpty() }.joinToString(" · ").ifEmpty { "True Find member" }, 12.5f, ProfileHead.SUB, false).lineH(16f).ell())
        r.addView(mid, LinearLayout.LayoutParams(0, -2, 1f))
        if (!p.optBoolean("me") && uid.isNotEmpty()) {
            val label = if (iF) "Following" else if (fm) "Follow back" else "Follow"
            val b: View = if (busyId == uid) FrameLayout(ctx).apply { background = ProfileHead.pinkFill(10f); addView(TfLoader(ctx, 15f, Color.WHITE), LayoutParams(Ui.dpi(15f), Ui.dpi(15f), Gravity.CENTER)) }
                else Tf.t(ctx, label, 13.5f, if (iF) ProfileHead.INK else Color.WHITE).apply {
                    gravity = Gravity.CENTER; maxLines = 1; setPadding(Ui.dpi(12f), 0, Ui.dpi(12f), 0)
                    background = if (iF) Tf.box(Color.WHITE, 10f, 1.5f, Ui.c("#F6C3D6")) else ProfileHead.pinkFill(10f)
                    contentDescription = "$label $nm"
                    setOnClickListener { toggle(p) }; Ui.pressable(this, .96f)
                }
            r.addView(b, LinearLayout.LayoutParams(Ui.dpi(104f), Ui.dpi(34f)))
        }
        return r
    }

    private fun toggle(p: JSONObject) {
        if (busyId.isNotEmpty()) return
        val uid = p.optString("user_id")
        val on = !p.optBoolean("i_follow")
        fun go() {
            busyId = uid; render()
            Api.invoke("follow", JSONObject().put("action", "set").put("user_id", uid).put("on", on)) { r ->
                busyId = ""
                if (!alive) return@invoke
                if (r.ok && !PR.truthy(r.data.opt("error"))) p.put("i_follow", on)
                else host.toast.show(r.data.optString("error").takeIf { it.isNotEmpty() && it.length < 120 } ?: "Couldn't update. Try again.", true, top = true, ms = 3000, style = "profile")
                render()
            }
        }
        if (!on) PConfirm(host.layer, "Unfollow ${Tf.firstName(p.optString("name")).ifEmpty { "them" }}?", "They will be removed from your Following list. You can follow them again anytime.", "Unfollow",
            danger = true, dark = true, onConfirm = { box -> box.close(); go() }) else go()
    }
}
