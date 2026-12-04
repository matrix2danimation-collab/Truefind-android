package app.truefind.android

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
 * left, name, Online, place, Followers · Following — then Follow and Message, the bio, the interests and every photo
 * they put up. Opens from the Followers / Following list. The data: the server's follow { action: "profile" }
 * (public fields only: never phone, e-mail, UPI or verification files).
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

    fun open(host: Host, userId: String, onChanged: () -> Unit = {}): () -> Unit {
        if (userId.isEmpty()) return {}
        val page = MemberProfilePage(host.layer.ctx, host, userId, onChanged)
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
        render()
        load()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        postDelayed({
            val par = parent as? ViewGroup ?: return@postDelayed
            for (i in 0 until par.childCount) { val c = par.getChildAt(i)
                android.util.Log.i("TFDBG", "member sibling $i ${c.javaClass.simpleName} z=${c.z} vis=${c.visibility} a=${c.alpha} ${c.width}x${c.height}@${c.left},${c.top} click=${c.isClickable} me=${c === this}") }
        }, 2500)
    }
    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        val r = super.dispatchTouchEvent(ev)
        if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN || ev.actionMasked == android.view.MotionEvent.ACTION_UP) android.util.Log.i("TFDBG", "member touch ${ev.actionMasked} at ${ev.x},${ev.y} handled=$r")
        return r
    }

    private fun load() {
        error = ""
        Api.invoke("follow", JSONObject().put("action", "profile").put("user_id", userId)) { r ->
            if (!alive) return@invoke
            val got = r.data.optJSONObject("profile")
            if (r.ok && got != null) p = got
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
        val face = listOf(d.optString("photo"), d.optString("photo_thumb")).filter { it.isNotBlank() }
        val head = ProfileHead.build(ctx, face, name, d.optBoolean("verified"), online, if (online) "Online" else "Offline", place,
            d.optLong("followers"), d.optLong("following"), null, null, null)
        head.photoBox.setOnClickListener { if (face.isNotEmpty()) PViewer.open(pages.layer, listOf(d.optString("photo")).filter { it.isNotBlank() }.ifEmpty { face }, name, emptyList()) }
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
        // ── Photos: every photo they put up (approved ones only) ──
        if (photos.isNotEmpty()) {
            body.addView(secHead(Lu.Image, "Photos"), LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(18f) })
            body.addView(photoGrid(photos, name), LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(10f) })
        }
        col.addView(body, LinearLayout.LayoutParams(-1, -2))
    }

    private fun secHead(icon: String, title: String): View {
        val ctx = context
        val r = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        r.addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(icon, Ui.c("#6C4BFF"), 20f, 2f)) }, LinearLayout.LayoutParams(Ui.dpi(20f), Ui.dpi(20f)).apply { rightMargin = Ui.dpi(8f) })
        r.addView(Tf.t(ctx, title, 17f, ProfileHead.INK).lineH(22f))
        return r
    }

    /** three across, square, rounded; a tap shows the photo big */
    private fun photoGrid(photos: List<String>, name: String): View {
        val ctx = context
        val grid = object : ViewGroup(ctx) {
            val g = Ui.dpi(8f)
            override fun onMeasure(ws: Int, hs: Int) {
                val w = MeasureSpec.getSize(ws); val c = (w - 2 * g) / 3
                for (i in 0 until childCount) getChildAt(i).measure(MeasureSpec.makeMeasureSpec(c, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(c, MeasureSpec.EXACTLY))
                val rows = (childCount + 2) / 3
                setMeasuredDimension(w, if (rows == 0) 0 else rows * c + (rows - 1) * g)
            }
            override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
                val c = (r - l - 2 * g) / 3
                for (i in 0 until childCount) { val x = (i % 3) * (c + g); val y = (i / 3) * (c + g); getChildAt(i).layout(x, y, x + c, y + c) }
            }
        }
        photos.forEachIndexed { i, uri ->
            val cell = FrameLayout(ctx).apply { background = Tf.box(PC.tint, 14f); clipToOutline = true; contentDescription = "Photo ${i + 1} of $name" }
            val img = PImg(ctx, 14f).apply { empty = "none" }
            cell.addView(img, LayoutParams(-1, -1))
            img.set(listOf(uri))
            cell.setOnClickListener { PViewer.open(pages.layer, listOf(uri), name, emptyList()) }
            Ui.pressable(cell, .97f)
            grid.addView(cell)
        }
        return grid
    }

    // ── Follow / Unfollow ──
    private fun tapFollow() {
        android.util.Log.i("TFDBG", "member tapFollow busy=$busy p=${p != null}")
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
            android.util.Log.i("TFDBG", "member follow set alive=$alive ok=${r.ok} status=${r.status} data=${r.data.toString().take(200)}")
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
                    ReconnectSheet.show(context, w, h, ReconnectSheet.Person(userId, id, d.optString("name"), d.optString("photo_thumb").ifEmpty { d.optString("photo") }, ""),
                        { v -> pages.layer.fade(v, 40f) }, onOpen = { cid -> goChat(cid) })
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
