package app.truefind.android

import androidx.core.net.toUri

import androidx.core.view.isEmpty
import androidx.core.view.isNotEmpty
import androidx.core.view.isVisible

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.InsetDrawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.min

/**
 * True Find · Profile (pages/Profile.jsx), native. Everything of the page:
 * photo, name, Online, Dashboard, location, Followers / Following, Edit Profile, Share,
 * Bio, Photos & reels (Instagram grid: New → Photo / Reel; make main, replace, remove), Interests, Joined, Verification,
 * and — kept in the address like the web (?edit=1, ?people=…, ?settings=…) — the Edit
 * Profile page, the Followers / Following page and the Settings drawer with its screens.
 */
@SuppressLint("ViewConstructor")
class ProfileScreen(ctx: Context, val pages: NativePages) : KeepPage(ctx) {
    class Ph(val ref: String, val pending: Boolean, val index: Int, val own: Boolean)

    private val main = Handler(Looper.getMainLooper())

    // ── data ──
    var me: JSONObject? = null; private set
    var profile: JSONObject? = null; private set
    var notifications: List<JSONObject> = emptyList()
    var blocked: List<JSONObject> = emptyList()
    /** Avatar / Templates shop: what is for sale (the server's list), my True Find coins */
    var shopItems: List<ShopItemV> = emptyList(); private set
    /** the shop's first answer has come (until then the template cards shimmer) */
    private var shopLoaded = false
    var shopCoins: Long? = null; private set
    private var shopSeq = 0
    private val shopBoxes = HashMap<String, LinearLayout>()
    private var shopPage: ShopAllPage? = null
    private var shopPageClose: (() -> Unit)? = null
    private var shopSheetClose: (() -> Unit)? = null
    var premium: JSONObject? = null
    /** followers, following (from the server) */
    var followCounts: LongArray? = null
    var uploading = false; private set
    var uploadingAvatar = false; private set
    private var loading = false
    // The last profile seen on this phone (for this sign-in): the page opens with it at once and is
    // refreshed underneath. Before, every first open showed a blank page with a spinner for ~1 s
    // (two server answers in a row) — seen frame by frame on the phone video.
    private val saved = ctx.getSharedPreferences("tfprofile", 0)
    private fun signKey() = Api.token.hashCode().toString()
    private fun restoreSaved() {
        if (profile != null || Api.token.isEmpty() || saved.getString("k", null) != signKey()) return
        try {
            me = JSONObject(saved.getString("me", null) ?: return)
            profile = JSONObject(saved.getString("p", null) ?: return)
        } catch (e: Exception) { me = null; profile = null }
    }
    /** loads the profile in the background (from Home), so the first open is instant */
    fun prefetch() { if (profile == null && !loading && pages.signedIn) { restoreSaved(); load() } }
    private var loadError = ""
    private var loadSeq = 0

    // ── the address ──
    var search = ""; private set
    var usr: JSONObject? = null; private set
    private var shown = false

    // ── views ──
    private val scroll = ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; isFillViewport = true }
    private val pageCol = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(PC.ground) }
    private val center = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; background = T36.page(); setPadding(Ui.dpi(24f), 0, Ui.dpi(24f), 0) }
    private var edit: PEditPage? = null
    private var people: PPeoplePage? = null
    var drawer: PSettings? = null; private set
    private var sheetClose: (() -> Unit)? = null
    private var viewerClose: (() -> Unit)? = null

    init {
        background = T36.page()
        isClickable = true
        scroll.addView(pageCol, LayoutParams(-1, -2))
        addView(scroll, LayoutParams(-1, -1))
        // pull down at the top: the profile, the numbers and the templates again (owner, 4 Dec 2026)
        PullRefresh.inPlace(scroll, canPull = { drawer == null && edit == null && people == null && !pages.layer.open && profile != null }) { done ->
            load(); loadShop(); loadCounts(true, done)
        }
        addView(center, LayoutParams(-1, -1))
        center.visibility = GONE
    }

    /** the pull-down refresh of Settings: the same as Profile's own */
    fun pullReload(done: () -> Unit) { load(); loadShop(); loadCounts(true, done) }

    // ═════════════════ derived (same as the web) ═════════════════
    val gender: String get() = PR.s(profile, "gender").lowercase()
    val isFemale: Boolean get() = gender.startsWith("f")
    val name: String get() = PR.s(profile, "full_name").ifEmpty { PR.s(me, "full_name") }
    val locationText: String get() {
        val city = PR.s(profile, "city")
        return if (city.isNotEmpty()) "$city, ${PR.s(profile, "state").ifEmpty { "India" }}" else PR.s(profile, "state")
    }
    val interests: List<String> get() = Tf.strs(profile?.optJSONArray("hobbies")).filter { PR.truthy(it) }
    val joinedAt: String get() = PR.s(profile, "created_date").ifEmpty { PR.s(me, "created_date") }
    val vInfo: PR.VInfo get() = PR.verificationInfo(profile)
    /** women: Become a Creator first; an approved Creator can then apply to Host */
    val applyKind: String get() = if (isFemale && PR.creatorStatus(profile) != "approved") "creator" else "host"
    val applyStatus: String get() = if (applyKind == "host") PR.hostStatus(profile) else PR.creatorStatus(profile)
    val photoField: String get() {
        if ((profile?.optJSONArray("images")?.length() ?: 0) > 0) return "images"
        if ((profile?.optJSONArray("photos")?.length() ?: 0) > 0) return "photos"
        return "images"
    }
    private fun currentList(): JSONArray = profile?.optJSONArray(photoField) ?: JSONArray()
    val photos: List<Ph> get() {
        val p = profile ?: return emptyList()
        val arr = currentList()
        var mainList = (0 until arr.length()).map { it to arr.opt(it) }.filter { PR.srcOf(it.second).isNotEmpty() }
        val pic = PR.srcOf(p.opt("profile_picture"))
        if (pic.isNotEmpty()) mainList = mainList.sortedByDescending { PR.srcOf(it.second) == pic }
        // (owner, 8 Dec 2026: photos go live at once — nothing waits for a review any more)
        val out = ArrayList(mainList.map { (i, raw) -> Ph(PR.srcOf(raw), false, i, true) }.distinctBy { it.ref })
        if (pic.isNotEmpty() && out.none { it.ref == pic }) out.add(0, Ph(pic, false, -1, false))
        return out.take(PR.MAX_PHOTOS)
    }
    /** my reels, newest first (owner, 8 Dec 2026: "और रील भी डाल सकते हैं") */
    val reels: List<PostGrid.Post> get() = PostGrid.reelsOf(profile?.optJSONArray("reels"))
    /** the round photo: the main photo, else the first photo that is not in review */
    val displayRaws: List<String> get() = MemberPortraits.chosen(MyRing.avatar)?.let { listOf(it) } ?: avatarRaws
    val avatarRaws: List<String> get() = listOfNotNull(PR.srcOf(profile?.opt("profile_picture")).ifEmpty { null }, photos.firstOrNull { !it.pending }?.ref)
    val unread: Int get() = notifications.count { !PR.truthy(it.opt("read")) && !PR.truthy(it.opt("is_read")) }
    val premiumActive: Boolean get() = premium?.let { p -> !PR.truthy(p.opt("until")) || Tf.ms(PR.s(p, "until")) > System.currentTimeMillis() } ?: false
    val coins: Double? get() = PR.firstNum(profile, listOf("coin_balance", "coins", "wallet_balance", "balance"))

    // ═════════════════ shown / the address ═════════════════
    fun setShown(on: Boolean, search: String, usr: JSONObject?, fresh: Boolean = false) {
        val was = shown
        shown = on
        visibility = if (on) VISIBLE else GONE
        if (!on) {
            main.removeCallbacks(countsAgain)
            // left the page (not just covered by a call screen): like the web, the page starts fresh next time
            if (was && !pages.onProfile) tearDown()
            if (!pages.signedIn) clearData()
            return
        }
        this.search = search; this.usr = usr
        // opened afresh (a tap — not Back from a page opened over it): from the top, not where it was left
        // (owner, 20 Nov: scrolled down, Back, opened again → it was still down there)
        if (!was && fresh) { scroll.stopNestedScroll(); scroll.fling(0); scroll.scrollTo(0, 0) }
        if (profile == null) { restoreSaved(); if (profile != null) renderPage() }
        // made in the background but not yet (no quiet moment came): made now, before it slides in
        else if (renderWaiting || pageCol.isEmpty()) renderPage()
        if (!was && !loading) load()
        if (!was && profile != null) loadShop()
        // fresh Followers · Following on every visit, and again every 20 s while it shows (owner, 4 Dec 2026)
        if (!was && profile != null) loadCounts(true)
        if (!was) scheduleCounts()
        applyAddress()
    }

    private fun tearDown() {
        sheetClose?.invoke(); sheetClose = null
        shopSheetClose?.invoke(); shopSheetClose = null
        shopPageClose?.invoke(); shopPageClose = null; shopPage = null
        viewerClose?.invoke(); viewerClose = null
        edit?.let { removeView(it) }; edit = null
        people?.let { removeView(it) }; people = null
        drawer?.let { it.release(); removeView(it) }; drawer = null
        scroll.visibility = VISIBLE
        hideStickNow()
    }
    private fun clearData() {
        me = null; profile = null; notifications = emptyList(); blocked = emptyList(); premium = null; followCounts = null
        shopItems = emptyList(); shopCoins = null; shopLoaded = false
        loadError = ""; loadSeq++; loading = false
        pageCol.removeAllViews(); drawnSig = ""; renderWaiting = false
        saved.edit().clear().apply()
    }

    private fun q(name: String): String? = try { ("tf://x/" + (if (search.startsWith("?")) search else "?$search")).toUri().getQueryParameter(name) } catch (e: Exception) { null }
    val depth: Int get() = PR.firstNum(usr, listOf("tfDepth"))?.toInt() ?: 0
    val fromList: Boolean get() = PR.truthy(usr?.opt("fromList"))
    /** this settings screen was opened from another page (an ?open= link), not from Profile itself */
    val fromOutside: Boolean get() = PR.truthy(usr?.opt("fromOutside"))
    val panelId: String? get() { val s = q("settings"); return if (!s.isNullOrEmpty() && s != "1") s else null }

    private fun applyAddress() {
        if (!shown) return
        val p = profile
        val editOpen = q("edit") == "1"
        val kind = q("people")?.takeIf { it == "followers" || it == "following" }
        val settingsOpen = !q("settings").isNullOrEmpty()
        // old links like /profile?open=host still open the right place
        val open = q("open")
        if (p != null && !open.isNullOrEmpty()) {
            val target = when (open) {
                "host", "creator" -> "apply"; "settings" -> "1"
                "verification", "notifications", "privacy", "blocked", "memberships", "help", "security" -> open
                else -> null
            }
            // (opened from another page — Home's Verification bar, Reconnect, a Wallet button: its back arrow goes
            // back to that page, like the phone's Back; owner, 19 Nov evening)
            if (target != null) { replaceQuery("?settings=$target", JSONObject().put("fromOutside", true)); return }
        }
        if (p == null) { renderCenter(); return }
        center.visibility = GONE
        // Edit Profile page
        if (editOpen) {
            if (edit == null) { edit = PEditPage(context, this).also { addView(it, indexOfChild(center), LayoutParams(-1, -1)) } }
        } else edit?.let { it.closed(); removeView(it); edit = null }
        // Followers / Following page
        if (!editOpen && kind != null) {
            val pp = people ?: PPeoplePage(context, this).also { people = it; addView(it, indexOfChild(center), LayoutParams(-1, -1)) }
            pp.setKind(kind)
        } else people?.let { removeView(it); people = null }
        scroll.visibility = if (edit != null || people != null) INVISIBLE else VISIBLE
        if (scroll.visibility != VISIBLE) hideStickNow() else syncStick()
        // Settings drawer (slides in from the left)
        if (settingsOpen) {
            val d = drawer ?: PSettings(context, this).also { drawer = it; addView(it, LayoutParams(-1, -1)); it.slideIn() }
            d.setPanel(panelId)
        } else drawer?.let { d -> drawer = null; d.slideOut { removeView(d) } }
    }

    // ── moving around (like navigate() of the web page) ──
    private fun st(d: Int, extra: JSONObject?): JSONObject {
        val o = JSONObject().put("tfDepth", d)
        extra?.keys()?.forEach { k -> o.put(k, extra.get(k)) }
        return o
    }
    private val here: String get() = pages.path.ifEmpty { "/profile" }
    fun pushQuery(s: String, extra: JSONObject? = null) { if (pages.preview.isNotEmpty()) { previewGo(s); return }; pages.go(here + s, st(depth + 1, extra)) }
    fun replaceQuery(s: String, extra: JSONObject? = null) { if (pages.preview.isNotEmpty()) { previewGo(s); return }; pages.go(here + s, st(depth, extra), replace = true) }
    fun backToPage() { if (pages.preview.isNotEmpty()) { previewGo(""); return }; if (depth > 0) pages.backBy(depth) else replaceQuery("") }
    fun openEdit() = pushQuery("?edit=1")
    fun openPeople(kind: String) = pushQuery("?people=$kind")
    fun openDrawer(startPanel: String?) = pushQuery(if (startPanel != null) "?settings=$startPanel" else "?settings=1")
    fun closeDrawer() { if (fromOutside && pages.canGoBack && pages.preview.isEmpty()) pages.backBy(1) else backToPage() }
    fun openPanel(id: String) = pushQuery("?settings=$id", JSONObject().put("fromList", true))
    fun panelBack() { if (pages.preview.isNotEmpty()) { previewGo("?settings=1"); return }; if (fromList || (fromOutside && pages.canGoBack)) pages.backBy(1) else replaceQuery("?settings=1") }
    fun leaveTo(path: String) { backToPage(); main.postDelayed({ pages.go(path) }, 260) }
    fun go(path: String) = pages.go(path)
    /** test screens only: there is no web page, so the address changes here */
    private fun previewGo(s: String) { search = s; usr = null; applyAddress() }

    // ═════════════════ the phone's Back ═════════════════
    /** Pop-ups close first (they sit in the layer); the pages of the address go back through the web history. */
    fun onBack(): Boolean {
        if (pages.preview.isNotEmpty()) {
            if (drawer?.panel != null) { panelBack(); return true }
            if (drawer != null || edit != null || people != null) { previewGo(""); return true }
        }
        return false
    }
    fun onAppVisible(v: Boolean) { drawer?.onAppVisible(v) }

    // ═════════════════ data ═════════════════
    fun say(text: String, bad: Boolean = false) = pages.toast.show(text, bad, top = true, ms = 3000, style = "profile")

    fun load() {
        val seq = ++loadSeq
        loading = true; loadError = ""
        if (profile == null) renderCenter()
        Api.me { r ->
            if (seq != loadSeq) return@me
            val user = r.data
            val id = PR.s(user, "id")
            if (!r.ok || id.isEmpty()) { loadFailed(seq); return@me }
            if (me != null && PR.s(me, "id") != id) { profile = null; notifications = emptyList(); blocked = emptyList(); premium = null; followCounts = null }
            me = user
            val tries = arrayListOf(JSONObject().put("created_by_id", id), JSONObject().put("user_id", id))
            // (a member without an e-mail is not looked up by e-mail: an empty question would match anyone)
            PR.s(user, "email").takeIf { it.isNotEmpty() }?.let { tries.add(JSONObject().put("created_by", it)) }
            findProfile(tries, 0, 0, seq, id)
        }
    }
    private fun findProfile(tries: List<JSONObject>, i: Int, failed: Int, seq: Int, uid: String) {
        if (i >= tries.size) { gotProfile(null, failed, seq, uid); return }
        Api.filter("UserProfile", tries[i]) { r ->
            if (seq != loadSeq) return@filter
            if (!r.ok) { findProfile(tries, i + 1, failed + 1, seq, uid); return@filter }
            val p = PR.list(r).firstOrNull()
            if (p != null) gotProfile(p, failed, seq, uid) else findProfile(tries, i + 1, failed, seq, uid)
        }
    }
    /** the Blocked users list again (after a Block from the Followers list) */
    fun reloadBlocked() {
        val uid = PR.s(me, "id")
        if (uid.isEmpty()) return
        val seq = loadSeq
        Api.filter("Block", JSONObject().put("blocker_id", uid)) { r -> if (seq == loadSeq && r.ok) { blocked = PR.list(r); drawer?.refresh() } }
    }
    private fun gotProfile(p: JSONObject?, failed: Int, seq: Int, uid: String) {
        // no internet is not the same as "no profile yet": one failed lookup is enough to be unsure
        if (p == null && failed > 0) { loadFailed(seq); return }
        loading = false
        val firstTime = profile == null || PR.s(profile, "id") != PR.s(p, "id")
        profile = p
        if (p != null) saved.edit().putString("k", signKey()).putString("me", me?.toString()).putString("p", p.toString()).apply()
        if (p != null) {
            Api.filter("Block", JSONObject().put("blocker_id", uid)) { r -> if (seq == loadSeq) { blocked = if (r.ok) PR.list(r) else emptyList(); drawer?.refresh() } }
            if (firstTime) loadShop()
            Api.filter("Notification", JSONObject().put("user_id", uid)) { r -> if (seq == loadSeq) { notifications = if (r.ok) PR.sortNew(PR.list(r)).take(40) else emptyList(); drawer?.refresh() } }
            Api.filter("PremiumAccess", JSONObject().put("user_id", uid).put("app", "secret")) { r -> if (seq == loadSeq) { premium = if (r.ok) PR.sortNew(PR.list(r)).firstOrNull() else null; drawer?.refresh() } }
            if (firstTime || followCounts == null) loadCounts()
        }
        renderPage()
        applyAddress()
        drawer?.refresh()
    }
    private fun loadFailed(seq: Int) {
        if (seq != loadSeq) return
        loading = false
        loadError = "Could not load your profile. Please check your internet and try again."
        if (profile == null) renderCenter()
    }
    /** Followers · Following; [fresh]: read now, not the server's few-seconds memory (owner, 4 Dec 2026: a new follower showed 0) */
    fun loadCounts(fresh: Boolean = false, done: () -> Unit = {}) {
        Api.invoke("follow", JSONObject().put("action", "counts").put("fresh", fresh)) { r ->
            done()
            if (!r.ok || PR.truthy(r.data.opt("error"))) return@invoke
            val next = longArrayOf(PR.firstNum(r.data, listOf("followers"))?.toLong() ?: 0, PR.firstNum(r.data, listOf("following"))?.toLong() ?: 0)
            if (followCounts?.contentEquals(next) == true) return@invoke
            followCounts = next
            renderPage(); people?.renderTabs()
        }
    }
    /** while Profile is on screen the numbers come again by themselves every 20 s */
    private val countsAgain = Runnable { if (shown) { loadCounts(true); scheduleCounts() } }
    private fun scheduleCounts() { main.removeCallbacks(countsAgain); main.postDelayed(countsAgain, 20_000) }
    fun setCounts(followers: Long, following: Long) { followCounts = longArrayOf(followers, following); renderPage(); people?.renderTabs() }

    /** updateMyProfile { updates } — the saved profile comes back (or the error) */
    fun saveUpdates(updates: JSONObject, done: (JSONObject?, Api.Result?) -> Unit) {
        Api.invoke("updateMyProfile", JSONObject().put("updates", updates)) { r ->
            val d = r.data
            if (!r.ok || d.opt("ok") == false || (PR.truthy(d.opt("error")) && !PR.truthy(d.opt("profile")))) { done(null, r); return@invoke }
            val next = d.optJSONObject("profile")
            profile = next ?: JSONObject((profile ?: JSONObject()).toString()).also { m -> updates.keys().forEach { k -> m.put(k, updates.get(k)) } }
            renderPage(); drawer?.refresh(); edit?.profileChanged()
            done(next, null)
        }
    }
    /** Become a Host / Become a Creator: checked and saved on the server */
    fun applyFor(apply: JSONObject, done: (JSONObject?, Api.Result?) -> Unit) {
        Api.invoke("updateMyProfile", JSONObject().put("apply", apply), 60000) { r ->
            val p = r.data.optJSONObject("profile")
            if (!r.ok || p == null) { done(null, r); return@invoke }
            profile = p
            renderPage(); drawer?.refresh()
            done(p, null)
        }
    }

    // ═════════════════ actions ═════════════════
    private fun share() {
        val ctx = context
        val col = Tf.col(ctx)
        fun option(label: String, icon: String, action: () -> Unit) {
            col.addView(PUi.btn(ctx, label, "light", icon, 18f) {
                sheetClose?.invoke()
                action()
            }, Tf.ll(Tf.M, Ui.dpi(48f), t = 8f))
        }
        option("Copy link", Lu.Copy) {
            if (copy(Api.origin + here)) say("Profile link copied.") else say("Could not copy the link.", true)
        }
        option("Share profile", Lu.User) { sendProfile() }
        option("Share app", Lu.Share2) { pages.home.shareApp() }
        col.addView(PUi.btn(ctx, "Done", "primary") { sheetClose?.invoke() }, Tf.ll(Tf.M, Ui.dpi(48f), t = 16f))
        sheetClose = PUi.sheet(pages.layer, "Share True Find", "Share your profile or invite a friend to the app.", col) { sheetClose = null }
    }

    private fun sendProfile() {
        val url = Api.origin + here
        try {
            val i = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_SUBJECT, "${name.ifEmpty { "My" }} profile on True Find"); putExtra(Intent.EXTRA_TEXT, url) }
            context.startActivity(Intent.createChooser(i, null))
        } catch (e: Exception) {
            copy(url); say("Profile link copied.")
        }
    }
    fun copy(text: String): Boolean = try {
        (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("True Find", text)); true
    } catch (e: Exception) { false }

    private fun objectStyle(): Boolean { val a = currentList(); return (0 until a.length()).any { a.opt(it) is JSONObject } }
    private fun makeItem(url: String): Any = if (objectStyle()) JSONObject().put("url", url).put("uploaded_at", isoNow()) else url
    private fun isoNow() = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", java.util.Locale.US).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }.format(java.util.Date())
    private fun thumbsOf(url: String, thumb: String): JSONArray? = if (thumb.isEmpty()) null else JSONArray().put(JSONObject().put("uri", url).put("thumb", thumb))

    /** the phone's photo picker → (bytes, type) */
    fun pick(done: (ByteArray, String) -> Unit) {
        val p = SdSheets.pickImage ?: return
        p { bytes, type -> if (bytes != null) done(bytes, type) }
    }

    private fun addPhoto() {
        if (uploading) return
        pick { bytes, type ->
            val p = profile ?: return@pick
            if (!type.startsWith("image/")) { say("Please choose a photo.", true); return@pick }
            if (photos.size >= PR.MAX_PHOTOS) { say("You can add up to ${PR.MAX_PHOTOS} photos.", true); return@pick }
            if (bytes.size > 15 * 1024 * 1024) { say("This photo is too big. Please choose another one.", true); return@pick }
            uploading = true; renderPage()
            PUp.photoAndThumb(bytes, type) { up ->
                if (up.url.isEmpty()) { uploading = false; renderPage(); say(PR.errText(up.error?.data, "Could not add the photo. Please try again."), true); return@photoAndThumb }
                val list = currentList()
                val next = JSONArray(); for (i in 0 until list.length()) next.put(list.opt(i)); next.put(makeItem(up.url))
                val trimmed = JSONArray(); for (i in 0 until min(next.length(), PR.MAX_PHOTOS)) trimmed.put(next.opt(i))
                val updates = JSONObject().put(photoField, trimmed)
                thumbsOf(up.url, up.thumb)?.let { updates.put("photo_thumbs", it) }
                if (!PR.truthy(p.opt("profile_picture"))) updates.put("profile_picture", up.url)
                saveUpdates(updates) { _, err ->
                    uploading = false; renderPage()
                    // (owner, 8 Dec 2026: no review — the photo is on the profile at once)
                    if (err == null) say("Photo added.") else say(PR.errText(err, "Could not add the photo. Please try again."), true)
                }
            }
        }
    }

    fun changeAvatar() {
        if (uploadingAvatar) return
        // the profile photo is replaced by the new one at once
        mainPhoto()?.let { m -> if (m.own) { replacePhoto(m); return } }
        pick { bytes, type ->
            if (profile == null) return@pick
            if (!type.startsWith("image/")) { say("Please choose a photo.", true); return@pick }
            if (bytes.size > 15 * 1024 * 1024) { say("This photo is too big. Please choose another one.", true); return@pick }
            uploadingAvatar = true; renderPage(); edit?.profileChanged()
            PUp.photoAndThumb(bytes, type) { up ->
                if (up.url.isEmpty()) { uploadingAvatar = false; renderPage(); edit?.profileChanged(); say(PR.errText(up.error?.data, "Could not change your photo. Please try again."), true); return@photoAndThumb }
                val updates = JSONObject().put("profile_picture", up.url)
                thumbsOf(up.url, up.thumb)?.let { updates.put("photo_thumbs", it) }
                val cur = currentList()
                if (cur.length() < PR.MAX_PHOTOS) { val a = JSONArray().put(makeItem(up.url)); for (i in 0 until cur.length()) a.put(cur.opt(i)); updates.put(photoField, a) }
                saveUpdates(updates) { _, err ->
                    uploadingAvatar = false; renderPage(); edit?.profileChanged()
                    if (err != null) say(PR.errText(err, "Could not change your photo. Please try again."), true)
                    else say("Profile photo updated.")
                }
            }
        }
    }

    private fun makeMain(ph: Ph) {
        if (!ph.own || ph.index < 0 || ph.ref == PR.s(profile, "profile_picture")) return
        val cur = currentList()
        val a = JSONArray().put(cur.opt(ph.index))
        for (i in 0 until cur.length()) if (i != ph.index) a.put(cur.opt(i))
        saveUpdates(JSONObject().put(photoField, a).put("profile_picture", ph.ref)) { _, err ->
            if (err == null) { viewerClose?.invoke(); viewerClose = null; say("Main photo changed.") } else say(PR.errText(err, "Could not change the main photo."), true)
        }
    }

    /** the server's photo_action (updateMyProfile): delete / main / replace */
    private fun photoAction(action: JSONObject, done: (JSONObject?, Api.Result?) -> Unit) {
        Api.invoke("updateMyProfile", JSONObject().put("photo_action", action)) { r ->
            val next = r.data.optJSONObject("profile")
            if (!r.ok || next == null) { done(null, r); return@invoke }
            profile = next
            renderPage(); drawer?.refresh(); edit?.profileChanged()
            done(next, null)
        }
    }
    /** a server from before 19 Nov does not know "replace" / deleting a photo in review */
    private fun oldServer(r: Api.Result?): Boolean = r != null && r.status == 400 && PR.s(r.data, "error") == "Invalid photo action."

    /** Delete a photo (owner, 19 Nov): it leaves the profile; the main photo's place goes to the next one. */
    private fun removePhoto(ph: Ph) {
        val isMain = ph.ref == PR.s(profile, "profile_picture")
        PConfirm(pages.layer, "Delete this photo?",
            if (isMain) "It will be removed from your profile. Your next photo becomes your profile photo." else "It will be removed from your profile.",
            "Delete", danger = true, onConfirm = { box ->
            photoAction(JSONObject().put("type", "delete").put("uri", ph.ref)) { _, err ->
                if (err == null) { box.close(); viewerClose?.invoke(); viewerClose = null; say("Photo deleted."); return@photoAction }
                if (ph.own && oldServer(err)) {
                    // (an older server: an approved photo is removed the way it was before)
                    val cur = currentList()
                    val a = JSONArray(); for (i in 0 until cur.length()) if (i != ph.index) a.put(cur.opt(i))
                    val updates = JSONObject().put(photoField, a)
                    if (isMain) updates.put("profile_picture", if (a.length() > 0) PR.srcOf(a.opt(0)) else "")
                    saveUpdates(updates) { _, e2 ->
                        box.close()
                        if (e2 == null) { viewerClose?.invoke(); viewerClose = null; say("Photo deleted.") } else say(PR.errText(e2, "Could not delete the photo."), true)
                    }
                    return@photoAction
                }
                box.close()
                say(PR.errText(err, "Could not delete the photo. Please try again."), true)
            }
        })
    }

    /**
     * Replace a photo with a new one from the phone (owner, 19 Nov). The new photo is on the profile at once, in the
     * old one's place (owner, 8 Dec 2026: no review); the main photo stays the main photo.
     */
    private var replacing = ""
    fun replacePhoto(ph: Ph) {
        if (uploading || uploadingAvatar) return
        pick { bytes, type ->
            if (profile == null) return@pick
            if (!type.startsWith("image/")) { say("Please choose a photo.", true); return@pick }
            if (bytes.size > 15 * 1024 * 1024) { say("This photo is too big. Please choose another one.", true); return@pick }
            val isMain = ph.ref == PR.s(profile, "profile_picture")
            uploading = true; replacing = ph.ref; if (isMain) uploadingAvatar = true
            renderPage(); edit?.profileChanged()
            fun end() { uploading = false; uploadingAvatar = false; replacing = ""; renderPage(); edit?.profileChanged() }
            PUp.photoAndThumb(bytes, type) { up ->
                if (up.url.isEmpty()) { end(); say(PR.errText(up.error?.data, "Could not upload the photo. Please try again."), true); return@photoAndThumb }
                val act = JSONObject().put("type", "replace").put("uri", ph.ref).put("new_uri", up.url)
                if (up.thumb.isNotEmpty()) act.put("thumb", up.thumb)
                photoAction(act) { _, err ->
                    if (err == null) { end(); viewerClose?.invoke(); viewerClose = null; say("Photo changed."); return@photoAction }
                    if (ph.own && oldServer(err)) {
                        // (an older server: the new photo goes in the old photo's place, the old way)
                        val cur = currentList()
                        val a = JSONArray()
                        if (isMain) { a.put(makeItem(up.url)); for (i in 0 until cur.length()) a.put(cur.opt(i)) }
                        else { for (i in 0 until cur.length()) if (i != ph.index) a.put(cur.opt(i)); a.put(makeItem(up.url)) }
                        val updates = JSONObject().put(photoField, a)
                        if (isMain) updates.put("profile_picture", up.url)
                        thumbsOf(up.url, up.thumb)?.let { updates.put("photo_thumbs", it) }
                        saveUpdates(updates) { _, e2 ->
                            end()
                            if (e2 == null) { viewerClose?.invoke(); viewerClose = null; say("Photo changed.") }
                            else say(PR.errText(e2, "Could not replace the photo."), true)
                        }
                        return@photoAction
                    }
                    end()
                    say(PR.errText(err, "Could not replace the photo. Please try again."), true)
                }
            }
        }
    }

    fun saveEdit(d: PEditPage.Draft, done: () -> Unit) {
        val p = profile
        val basic = JSONObject(); val extra = JSONObject()
        if (d.bio.trim() != PR.s(p, "bio")) basic.put("bio", d.bio.trim())
        if (d.fullName.trim().isNotEmpty() && d.fullName.trim() != PR.s(p, "full_name")) extra.put("full_name", d.fullName.trim())
        if (d.city.trim() != PR.s(p, "city")) extra.put("city", d.city.trim())
        if (d.state != PR.s(p, "state")) extra.put("state", d.state)
        if (d.locationVisible != (p?.opt("location_visible") != false)) extra.put("location_visible", d.locationVisible)
        if (basic.length() == 0 && extra.length() == 0) { done(); backToPage(); return }
        val all = JSONObject(basic.toString()); extra.keys().forEach { all.put(it, extra.get(it)) }
        saveUpdates(all) { _, err ->
            if (err == null) { done(); backToPage(); say("Profile saved."); return@saveUpdates }
            if (err.data.opt("error") != "privacy_blocked" && basic.length() > 0 && extra.length() > 0) {
                saveUpdates(basic) { _, e2 ->
                    done()
                    if (e2 == null) { backToPage(); say("Bio saved. Name or location could not be changed right now.", true) }
                    else say(PR.errText(e2, "Could not save your profile."), true)
                }
                return@saveUpdates
            }
            done()
            say(PR.errText(err, "Could not save your profile."), true)
        }
    }

    fun setLocationVisible(v: Boolean, done: () -> Unit = {}) {
        saveUpdates(JSONObject().put("location_visible", v)) { _, err ->
            done()
            if (err == null) say(if (v) "Location is visible on your profile." else "Location is hidden.") else say(PR.errText(err, "Could not change this setting."), true)
        }
    }

    fun unblock(b: JSONObject) {
        val id = PR.s(b, "id")
        blocked = blocked.filter { PR.s(it, "id") != id }
        drawer?.refresh()
        Api.async({ Api.request("DELETE", "/entities/Block/$id", null, null) }) { r -> if (r.ok || Demo.on) say("Unblocked.") else { say("Could not unblock. Please try again.", true); load() } }
    }

    fun markRead() {
        val rows = notifications.filter { !PR.truthy(it.opt("read")) && !PR.truthy(it.opt("is_read")) }
        if (rows.isEmpty()) return
        notifications = notifications.map { JSONObject(it.toString()).put("read", true) }
        drawer?.refresh()
        for (n in rows) {
            val id = PR.s(n, "id")
            if (!Demo.on) Api.async({ Api.request("PUT", "/entities/Notification/$id", JSONObject().put("read", true).toString().toByteArray(), "application/json") }) { }
        }
    }

    fun joinSecret(done: () -> Unit) {
        Api.invoke("joinApp", JSONObject().put("app", "secret")) { r ->
            if (!r.ok) { done(); say(PR.errText(r, "Could not join right now."), true); return@invoke }
            load()
            done()
            say("You joined Reconnect.")
        }
    }

    fun doLogout() {
        PConfirm(pages.layer, "Log out?", "You can log in again anytime with your mobile number.", "Log out", danger = true, onConfirm = { _ ->
            // off Explore at once, and this phone stops getting this account's notifications; then the web logs out
            pages.logout()
        })
    }

    /** Terms, Privacy, Refund, Community Guidelines, Child Safety: the public pages on the website, in the phone's browser
     *  (owner, 30 Nov: "Terms & policies" and "Log out" on Profile opened an empty page — they went to a Settings screen that does not exist) */
    fun openLegal() {
        if (!Site.open(context, Api.origin.trimEnd('/') + "/legal")) say("Could not open the page. Please try again.", true)
    }

    fun doDelete() {
        PConfirm(pages.layer, "Delete your account?", "Your profile, photos, chats and coins will be removed forever. This cannot be undone.", "Delete",
            danger = true, typeToConfirm = "DELETE", onConfirm = { box ->
                Api.invoke("deleteAccount", JSONObject()) { r ->
                    if (r.ok) pages.logout(presence = false)
                    else { box.close(); say(PR.errText(r, "Could not delete your account. Please try again."), true) }
                }
            })
    }

    // ═════════════════ sheets & the photo viewer ═════════════════
    /** the profile photo (the round one): View, Change (Edit) and Remove (owner, 19 Nov: the profile photo could not be removed) */
    private fun avatarSheet() {
        val ctx = context
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val hasPhoto = avatarRaws.isNotEmpty()
        val main0 = mainPhoto()
        if (hasPhoto) col.addView(PUi.btn(ctx, "View photo", "light", Lu.Eye, 17f) { sheetClose?.invoke(); main.postDelayed({ viewAvatar() }, 10) }, LinearLayout.LayoutParams(-1, Ui.dpi(48f)).apply { bottomMargin = Ui.dpi(10f) })
        col.addView(PUi.btn(ctx, "Upload photo", "primary", Lu.Camera, 17f) { sheetClose?.invoke(); changeAvatar() }, LinearLayout.LayoutParams(-1, Ui.dpi(48f)))
        // no photo? an avatar instead (owner, 4 Dec 2026)
        col.addView(PUi.btn(ctx, "Choose avatar", "light", Lu.User, 17f) { sheetClose?.invoke(); main.postDelayed({ openShopAll("avatar") }, 10) }, LinearLayout.LayoutParams(-1, Ui.dpi(48f)).apply { topMargin = Ui.dpi(10f) })
        if (main0 != null) col.addView(PUi.btn(ctx, "Remove photo", "danger", Lu.Trash2, 17f) { sheetClose?.invoke(); removePhoto(main0) }, LinearLayout.LayoutParams(-1, Ui.dpi(48f)).apply { topMargin = Ui.dpi(10f) })
        sheetClose = PUi.sheet(pages.layer, "Profile picture", "Put up your photo, or choose an avatar", col) { sheetClose = null }
    }
    /** the approved main photo as a grid photo (null: none yet) */
    private fun mainPhoto(): Ph? {
        val pic = PR.s(profile, "profile_picture")
        if (pic.isEmpty()) return null
        return photos.firstOrNull { it.ref == pic && !it.pending } ?: Ph(pic, false, -1, false)
    }

    /** Long press on the profile photo: a pencil shows on top of it; the pencil opens Change / Remove (owner, 19 Nov). */
    private fun showPencil(av: FrameLayout) {
        if (av.findViewWithTag<View>("pencil") != null) return
        val ctx = context
        val pen = FrameLayout(ctx).apply {
            tag = "pencil"; contentDescription = "Edit profile photo"
            background = Tf.circle(PC.head, 2f, Color.WHITE)
            elevation = Ui.dp(6f)
            addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(Lu.Pencil, Color.WHITE, 15f, 2.2f)) }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
            setOnClickListener { hidePencil(av); avatarSheet() }
            Ui.pressable(this, .95f)
        }
        // inside the photo's own square, at its top: nothing around it can cut it (owner, 19 Nov: it showed half cut)
        av.addView(pen, FrameLayout.LayoutParams(Ui.dpi(32f), Ui.dpi(32f), Gravity.TOP or Gravity.CENTER_HORIZONTAL))
        pen.scaleX = 0.4f; pen.scaleY = 0.4f; pen.alpha = 0f
        pen.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(180).start()
        main.postDelayed({ hidePencil(av) }, 5000)
    }
    private fun hidePencil(av: FrameLayout) {
        val pen = av.findViewWithTag<View>("pencil") ?: return
        pen.tag = null
        pen.animate().alpha(0f).scaleX(0.6f).scaleY(0.6f).setDuration(150).withEndAction { av.removeView(pen) }.start()
    }
    private fun viewAvatar() {
        viewerClose = PViewer.open(pages.layer, avatarRaws, "Profile photo", emptyList()) { viewerClose = null }
    }
    /** a photo full screen with what can be done with it: every photo — main or other — can be replaced or deleted */
    private fun viewPhoto(ph: Ph) {
        val acts = ArrayList<PViewer.Action>()
        val isMain = ph.ref == PR.s(profile, "profile_picture")
        if (ph.own && !isMain) acts.add(PViewer.Action("Make main", Lu.Star, false) { makeMain(ph) })
        acts.add(PViewer.Action("Replace", Lu.RefreshCw, false) { replacePhoto(ph) })
        acts.add(PViewer.Action("Delete", Lu.Trash2, true) { removePhoto(ph) })
        viewerClose = PViewer.open(pages.layer, listOf(ph.ref), if (isMain) "Main photo" else "Photo", acts) { viewerClose = null }
    }
    private fun bioSheet() {
        val ctx = context
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val input = TfInput(ctx, "Write a few words about yourself", multiLine = true, lines = 4).apply { setText(PR.s(profile, "bio")); maxLen(PR.MAX_BIO); contentDescription = "Bio" }
        col.addView(input, LinearLayout.LayoutParams(-1, -2))
        val count = Tf.t(ctx, "", 12f, PC.sub, false).apply { gravity = Gravity.END }
        col.addView(count, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(6f); leftMargin = Ui.dpi(2f); rightMargin = Ui.dpi(2f) })
        val upd = { count.showLabel(R.string.label_et_kit_value, input.value.length, PR.MAX_BIO) }
        upd(); input.onText = { upd() }
        lateinit var save: TfBtn
        save = PUi.btn(ctx, "Save") {
            save.busy = true
            saveUpdates(JSONObject().put("bio", input.value.trim())) { _, err ->
                save.busy = false
                if (err == null) { sheetClose?.invoke(); sheetClose = null; say("Bio saved.") } else say(PR.errText(err, "Could not save your bio."), true)
            }
        }
        col.addView(save, LinearLayout.LayoutParams(-1, Ui.dpi(48f)).apply { topMargin = Ui.dpi(10f) })
        sheetClose = PUi.sheet(pages.layer, "About you", "Numbers, links and social media IDs are not allowed.", col) { sheetClose = null }
        input.requestFocus()
        input.postDelayed({ try { (ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).showSoftInput(input, 0) } catch (e: Exception) { } }, 380)
    }
    fun openInterests() = interestSheet()
    private fun interestSheet() {
        val ctx = context
        val keys = PR.INTERESTS.map { it.first }
        val sel = ArrayList(interests.filter { keys.contains(it) })
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        lateinit var save: TfBtn
        val grid = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val cells = ArrayList<() -> Unit>()
        fun label() = save.label("Save · ${sel.size} selected")
        for (rowStart in PR.INTERESTS.indices step 2) {
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            for (j in rowStart until min(rowStart + 2, PR.INTERESTS.size)) {
                val (key, inner) = PR.INTERESTS[j]
                val cell = FrameLayout(ctx)
                val inRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(Ui.dpi(10f), 0, Ui.dpi(10f), 0) }
                val ic = FrameLayout(ctx)
                val icon = ImageView(ctx)
                ic.addView(icon, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
                inRow.addView(ic, LinearLayout.LayoutParams(Ui.dpi(30f), Ui.dpi(30f)).apply { rightMargin = Ui.dpi(10f) })
                inRow.addView(Tf.t(ctx, key, 13.5f, PC.ink).ell(), LinearLayout.LayoutParams(0, -2, 1f))
                cell.addView(inRow, FrameLayout.LayoutParams(-1, -1))
                val tick = FrameLayout(ctx).apply { background = Tf.circle(PC.wine) }
                tick.addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(Lu.Check, Color.WHITE, 11f, 3.2f)) }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
                cell.addView(tick, FrameLayout.LayoutParams(Ui.dpi(17f), Ui.dpi(17f), Gravity.END or Gravity.TOP).apply { topMargin = Ui.dpi(5f); rightMargin = Ui.dpi(5f) })
                val paint = {
                    val on = sel.contains(key)
                    cell.background = Tf.box(if (on) Ui.c("#EFEBFF") else Color.WHITE, 13f, 1.5f, if (on) PC.wine else PC.line)
                    ic.background = Tf.box(if (on) PC.wine else PC.faint, 9f)
                    icon.setImageDrawable(PUi.lu(inner, if (on) Color.WHITE else PC.plum, 16f, 2.1f))
                    tick.visibility = if (on) VISIBLE else GONE
                    cell.contentDescription = key + if (on) ", selected" else ""
                }
                paint(); cells.add(paint)
                cell.setOnClickListener { if (sel.contains(key)) sel.remove(key) else sel.add(key); paint(); label() }
                Ui.pressable(cell, .97f)
                row.addView(cell, LinearLayout.LayoutParams(0, Ui.dpi(48f), 1f).apply { if (j > rowStart) leftMargin = Ui.dpi(10f) })
            }
            if (row.childCount == 1) row.addView(View(ctx), LinearLayout.LayoutParams(0, Ui.dpi(48f), 1f).apply { leftMargin = Ui.dpi(10f) })
            grid.addView(row, LinearLayout.LayoutParams(-1, -2).apply { if (rowStart > 0) topMargin = Ui.dpi(10f) })
        }
        col.addView(grid)
        save = PUi.btn(ctx, "") {
            save.busy = true
            saveUpdates(JSONObject().put("hobbies", JSONArray(sel))) { _, err ->
                save.busy = false
                if (err == null) { sheetClose?.invoke(); sheetClose = null; say("Interests saved.") } else say(PR.errText(err, "Could not save your interests."), true)
            }
        }
        label()
        col.addView(save, LinearLayout.LayoutParams(-1, Ui.dpi(48f)).apply { topMargin = Ui.dpi(16f) })
        sheetClose = PUi.sheet(pages.layer, "Choose your interests", "Tap to select. Tap again to remove.", col) { sheetClose = null }
    }

    // ═════════════════ drawing the page ═════════════════
    private fun renderCenter() {
        if (profile != null || !shown) return
        center.removeAllViews()
        center.visibility = VISIBLE
        val ctx = context
        // loading: the page's own outline shimmering (owner, 4 Dec 2026), not a spinner in the middle
        if (loading) {
            center.gravity = Gravity.TOP; center.setPadding(0, 0, 0, 0)
            center.addView(TfShimmer.profilePage(ctx), LinearLayout.LayoutParams(-1, -2))
            return
        }
        center.gravity = Gravity.CENTER; center.setPadding(Ui.dpi(24f), 0, Ui.dpi(24f), 0)
        center.addView(PUi.wordmark(ctx, 24f), LinearLayout.LayoutParams(-2, -2))
        center.addView(Tf.t(ctx, loadError.ifEmpty { "Your profile is not set up yet." }, 14f, PC.sub, false).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dpi(14f) })
        val b = if (loadError.isNotEmpty()) PUi.btn(ctx, "Try again", "primary", Lu.RefreshCw, 17f) { load() } else PUi.btn(ctx, "Complete my profile") { pages.go("/welcome") }
        center.addView(b, LinearLayout.LayoutParams(min(Ui.dpi(280f), resources.displayMetrics.widthPixels - Ui.dpi(48f)), Ui.dpi(48f)).apply { topMargin = Ui.dpi(14f) })
    }

    private fun cardBox(radius: Float = 18f) = Tf.box(Color.WHITE, radius, 1f, PC.line)

    // ═════════════════ 28 Nov (owner): the page laid out like Blinkit's "Your account", in light purple ═════════════════
    private val TOP = Color.WHITE
    private val PAGE = Color.WHITE
    private val INK = T36.INK
    private val GREY = Ui.c("#646478")
    private var photoSheetBox: LinearLayout? = null
    /** the photos on the page itself, and the premium templates under "Templates" */
    private var photoInline: LinearLayout? = null
    private var tplStrip: LinearLayout? = null
    private var photoSheetClose: (() -> Unit)? = null
    /** the bar that stays at the top once the name has scrolled away (Blinkit: "← Profile") */
    private val stickBar = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        setBackgroundColor(Color.WHITE); elevation = Ui.dp(1f); alpha = 0f; visibility = GONE
        setPadding(Ui.dpi(14f), Ui.dpi(8f), Ui.dpi(14f), Ui.dpi(8f)); isClickable = true
    }
    private var nameBottom = Ui.dpi(260f)

    private fun roundBack(): View = FrameLayout(context).apply {
        background = Tf.circle(Color.WHITE)
        elevation = Ui.dp(1.5f)
        contentDescription = "Back"
        addView(ImageView(context).apply { setImageDrawable(PUi.lu("<path d=\"M19 12H5\"/><path d=\"m12 19-7-7 7-7\"/>", INK, 20f, 2f)) }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        setOnClickListener { pages.historyBack() }
        Ui.pressable(this, .94f)
    }

    private fun setupStick() {
        if (stickBar.parent != null) return
        stickBar.addView(roundBack(), LinearLayout.LayoutParams(Ui.dpi(40f), Ui.dpi(40f)))
        stickBar.addView(Tf.t(context, "Profile", 17f, INK), LinearLayout.LayoutParams(-2, -2).apply { leftMargin = Ui.dpi(14f) })
        addView(stickBar, LayoutParams(-1, -2, Gravity.TOP))
        scroll.viewTreeObserver.addOnScrollChangedListener { syncStick() }
    }

    /**
     * The bar shows only while the name is scrolled away (owner, 4 Dec 2026: "Settings sometimes does nothing").
     * The bug: scrolling down again while the bar was fading out left it on the page, see-through (alpha 0) but
     * still there and still catching taps, right over the ‹ and the Settings button — so a tap on Settings went
     * to the invisible bar. Now there is one wanted state; the bar is GONE (no taps) whenever it is not wanted,
     * and it never sits on the Edit Profile or Followers pages.
     */
    private var stickWanted = false
    private fun syncStick() {
        val want = scroll.isVisible && pageCol.isNotEmpty() && scroll.scrollY > nameBottom
        if (want == stickWanted && (want || stickBar.visibility != VISIBLE || stickBar.alpha > 0f)) return
        stickWanted = want
        stickBar.animate().cancel()
        if (want) {
            stickBar.visibility = VISIBLE; stickBar.isClickable = true
            stickBar.animate().alpha(1f).setDuration(160).start()
        } else {
            stickBar.isClickable = false
            stickBar.animate().alpha(0f).setDuration(140).withEndAction { if (!stickWanted) stickBar.visibility = GONE }.start()
        }
    }
    /** at once, no fade (a page opened over Profile, or Profile drawn again) */
    private fun hideStickNow() {
        stickWanted = false
        stickBar.animate().cancel()
        stickBar.alpha = 0f; stickBar.isClickable = false; stickBar.visibility = GONE
    }

    /** one line of a list: icon, words, (value), arrow — it sinks a little under the finger (the owner's Blinkit video) */
    private fun listRow(icon: String, label: String, value: String = "", valueColor: Int = GREY, arrow: Boolean = true, onClick: (() -> Unit)? = null): LinearLayout {
        val ctx = context
        val r = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(Ui.dpi(16f), 0, Ui.dpi(14f), 0); minimumHeight = Ui.dpi(52f)
            background = Tf.box(Color.WHITE, 12f)
            contentDescription = if (value.isNotEmpty()) "$label: $value" else label
        }
        r.addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(icon, INK, 21f, 1.7f)) }, LinearLayout.LayoutParams(Ui.dpi(22f), Ui.dpi(22f)).apply { rightMargin = Ui.dpi(14f) })
        r.addView(Tf.t(ctx, label, 15f, INK, false).lineH(20f).ell(), LinearLayout.LayoutParams(0, -2, 1f))
        if (value.isNotEmpty()) r.addView(Tf.t(ctx, value, 13.5f, valueColor, valueColor != GREY).lineH(18f).ell(), LinearLayout.LayoutParams(-2, -2).apply { leftMargin = Ui.dpi(8f); rightMargin = Ui.dpi(if (arrow) 6f else 2f) })
        if (arrow) r.addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(Lu.ChevronRight, Ui.c("#949BAC"), 18f, 2f)) }, LinearLayout.LayoutParams(Ui.dpi(18f), Ui.dpi(18f)))
        if (onClick != null) { r.setOnClickListener { onClick() }; Ui.pressable(r, .96f) }
        return r
    }

    /** a white box with a title and lines (thin lines between them) */
    private fun listBox(title: String, rows: List<View>): LinearLayout {
        val ctx = context
        val b = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; background = Tf.box(Color.WHITE, 16f); clipChildren = false }
        if (title.isNotEmpty()) b.addView(Tf.t(ctx, title, 17f, INK).lineH(22f), LinearLayout.LayoutParams(-1, -2).apply { leftMargin = Ui.dpi(16f); topMargin = Ui.dpi(16f); bottomMargin = Ui.dpi(10f) })
        rows.forEachIndexed { i, v ->
            if (i > 0 || title.isNotEmpty()) b.addView(View(ctx).apply { setBackgroundColor(Ui.c("#E9E4FF")) }, LinearLayout.LayoutParams(-1, Ui.dpi(1f)))
            b.addView(v, LinearLayout.LayoutParams(-1, Ui.dpi(52f)))
        }
        return b
    }

    // (owner, 3 Dec 2026: "never a hang") — the page is made again only when something it shows has changed: every visit
    // asked the server again and made the whole page twice more (the profile, then the follower numbers) while the
    // member was already looking at it. And a page made in the background (from Home) waits for a quiet moment.
    private var drawnSig = ""
    private var renderWaiting = false
    /** everything the page shows comes from these */
    private fun pageSig(p: JSONObject): String = buildString {
        append(p.toString()).append('|').append(PR.s(me, "full_name")).append('|').append(PR.s(me, "created_date")).append('|')
        append(followCounts?.joinToString(",")).append('|').append(uploadingAvatar)
    }
    fun renderPage() {
        if (profile == null) return
        if (!shown && pages.preview.isEmpty()) {
            if (!renderWaiting) { renderWaiting = true; Quiet.run("Profile made ready") { if (renderWaiting && !shown) { renderWaiting = false; renderNow() } } }
            return
        }
        renderWaiting = false
        renderNow()
    }
    private fun renderNow() {
        val p = profile ?: return
        val sig = pageSig(p)
        if (sig == drawnSig && pageCol.isNotEmpty()) { fillPhotoSheet(); return }
        drawnSig = sig
        val ctx = context
        center.visibility = GONE
        setupStick()
        pageCol.removeAllViews()
        pageCol.setBackgroundColor(Color.WHITE)

        // ── the top: light purple fading into the page, round back button, big photo, name, Online · place ──
        val top = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(TOP, Color.WHITE, PAGE))
            setPadding(Ui.dpi(16f), Ui.dpi(8f), Ui.dpi(16f), Ui.dpi(18f))
            clipChildren = false
        }
        val bar = FrameLayout(ctx)
        bar.addView(roundBack(), FrameLayout.LayoutParams(Ui.dpi(42f), Ui.dpi(42f), Gravity.START or Gravity.CENTER_VERTICAL))
        bar.addView(Tf.t(ctx, "Profile", 21f, T36.INK), FrameLayout.LayoutParams(-2, -2, Gravity.START or Gravity.CENTER_VERTICAL).apply { leftMargin = Ui.dpi(50f) })
        bar.addView(FrameLayout(ctx).apply {
            background = Tf.circle(T36.TINT); contentDescription = "Wallet"
            addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(Lu.Wallet, T36.PRI, 20f, 2f)) }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
            setOnClickListener { pages.go("/wallet") }; Ui.pressable(this)
        }, FrameLayout.LayoutParams(Ui.dpi(40f), Ui.dpi(40f), Gravity.END or Gravity.CENTER_VERTICAL).apply { rightMargin = Ui.dpi(48f) })
        // Settings in the top-right corner (owner, 30 Nov)
        bar.addView(FrameLayout(ctx).apply {
            contentDescription = "Settings"   // just the icon, no white circle behind it (owner, 30 Nov)
            addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(Lu.Settings, INK, 24f, 1.8f)) }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
            setOnClickListener { openDrawer(null) }; Ui.pressable(this, .94f)
        }, FrameLayout.LayoutParams(Ui.dpi(42f), Ui.dpi(42f), Gravity.END or Gravity.CENTER_VERTICAL))
        top.addView(bar, LinearLayout.LayoutParams(-1, Ui.dpi(48f)))

        // ── Instagram-style top (owner, 4 Dec 2026): photo on the left; name, Online, place, Followers · Following ──
        val fol = followCounts?.get(0) ?: PR.countOf(p, listOf("followers_count", "followers"))
        val fwg = followCounts?.get(1) ?: PR.countOf(p, listOf("following_count", "following"))
        val cam = FrameLayout(ctx).apply { background = Tf.circle(PC.head, 2.5f, Color.WHITE); contentDescription = "Change profile picture" }
        if (uploadingAvatar) cam.addView(TfLoader(ctx, 13f, Color.WHITE), FrameLayout.LayoutParams(Ui.dpi(13f), Ui.dpi(13f), Gravity.CENTER))
        else cam.addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(Lu.Camera, Color.WHITE, 16f, 2.1f)) }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        cam.setOnClickListener { avatarSheet() }
        val head = ProfileHead.build(ctx, displayRaws, name.ifEmpty { "Your name" }, vInfo.verified, true, "Online", locationText,
            fol.toLong(), fwg.toLong(), { openPeople("followers") }, { openPeople("following") }, cam, myRingNow(), expert = PR.truthy(profile?.opt("is_expert")))
        headRing = head.setRing
        val av = head.photoBox
        val face = head.face
        av.setOnClickListener { avatarSheet() }
        val peekRaws = TrueFindArt.selected(MyRing.avatar)?.let { listOf("asset:$it") } ?: avatarRaws.ifEmpty { listOfNotNull(photos.firstOrNull { it.pending }?.ref?.takeIf { it.isNotBlank() }) }
        PhotoPeek.attach(av, peekRaws, { face.bitmap }, this@ProfileScreen, .97f, onEmpty = { showPencil(av) }, onClosed = { showPencil(av) })
        top.addView(head.view, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(4f) })
        pageCol.addView(top, LinearLayout.LayoutParams(-1, -2))
        top.post { nameBottom = (top.bottom - Ui.dpi(40f)).coerceAtLeast(Ui.dpi(120f)) }

        val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(Ui.dpi(14f), 0, Ui.dpi(14f), Ui.dpi(20f)); clipChildren = false }

        val bioText = PR.s(p, "bio")
        val ban = Tf.row(ctx).apply {
            setPadding(Ui.dpi(8f), Ui.dpi(8f), Ui.dpi(8f), Ui.dpi(8f))
            minimumHeight = Ui.dpi(44f)
            contentDescription = if (bioText.isEmpty()) "Add your bio" else "Edit bio: $bioText"
            setOnClickListener { bioSheet() }; Ui.pressable(this, .97f)
        }
        ban.addView(Tf.t(ctx, bioText.ifEmpty { "Add your bio" }, 14f, if (bioText.isEmpty()) T36.PRI else T36.INK, false).apply {
            maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END
        }, Tf.ll(0, Tf.W, 1f))
        ban.addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(Lu.Pencil, T36.PRI, 17f, 2f)) }, Tf.ll(Ui.dpi(20f), Ui.dpi(20f), l = 10f))
        body.addView(ban, LinearLayout.LayoutParams(-1, -2))

        // ── three tiles: Edit Profile, Share Profile, Dashboard ──
        val tiles = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; clipChildren = false }
        listOf(Triple(Lu.Pencil, "Edit Profile") { openEdit() }, Triple(Lu.Share2, "Share Profile") { share() }, Triple(Lu.LayoutDashboard, "Dashboard") { pages.go("/dashboard") }).forEachIndexed { i, (ic, t, go) ->
            val color = if (i == 0) Color.WHITE else T36.INK
            val tile = Tf.row(ctx, Gravity.CENTER).apply {
                background = Tf.box(if (i == 0) T36.PRI else T36.BG, 12f)
                contentDescription = t; setOnClickListener { go() }; Ui.pressable(this, .97f)
            }
            if (resources.displayMetrics.widthPixels >= Ui.dpi(375f)) {
                tile.addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(ic, color, 15f, 2f)) }, Tf.ll(Ui.dpi(15f), Ui.dpi(15f), r = 4f))
            }
            tile.addView(Tf.t(ctx, t, 12.5f, color).apply { gravity = Gravity.CENTER; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END })
            tiles.addView(tile, Tf.ll(0, Ui.dpi(46f), 1f, l = if (i > 0) 6f else 0f))
        }
        body.addView(tiles, gap(4f))
        val weekly = Tf.row(ctx).apply {
            background = Tf.box(T36.TINT, 16f)
            setPadding(Ui.dpi(16f), Ui.dpi(14f), Ui.dpi(16f), Ui.dpi(14f))
            setOnClickListener { pages.home.sheets.allCreators() }; Ui.pressable(this, .98f)
        }
        weekly.addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(Lu.Crown, T36.PRI, 24f, 2f)) }, Tf.ll(Ui.dpi(24f), Ui.dpi(24f), r = 12f))
        weekly.addView(Tf.t(ctx, "Weekly top creators", 15f, T36.INK), Tf.ll(0, Tf.W, 1f))
        weekly.addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(Lu.ChevronRight, T36.PRI, 20f, 2f)) })
        body.addView(weekly, gap(14f))

        // ── Photos & reels: every post of the member, right on the page (owner, 4 Dec 2026; Instagram's grid 8 Dec 2026) ──
        val phHead = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        phHead.addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(Lu.Image, Ui.c("#6C3BEF"), 20f, 2f)) }, LinearLayout.LayoutParams(Ui.dpi(20f), Ui.dpi(20f)).apply { rightMargin = Ui.dpi(8f) })
        phHead.addView(Tf.t(ctx, "Photos", 17f, INK).lineH(22f).apply { maxLines = 1 }, LinearLayout.LayoutParams(0, -2, 1f))
        // two plain boxes in the Photos line, where the owner drew them (7 Dec 2026): Avatar · Templates. Only a box each —
        // no cards, no pictures, no animation — so Profile opens as fast as before (the template cards built here made it
        // hang on 5 Dec). A tap opens the Avatars / Templates page, which builds its cards there.
        phHead.addView(shopBox(Lu.User, "Avatar") { openShopAll("avatar") }, LinearLayout.LayoutParams(-2, Ui.dpi(34f)).apply { rightMargin = Ui.dpi(8f) })
        phHead.addView(shopBox(Lu.Crown, "Templates") { openShopAll("template") }, LinearLayout.LayoutParams(-2, Ui.dpi(34f)).apply { rightMargin = Ui.dpi(10f) })
        phHead.addView(Tf.t(ctx, "${photos.size} / ${PR.MAX_PHOTOS}", 13.5f, GREY, false).lineH(18f).apply { maxLines = 1 })
        body.addView(phHead, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(20f); leftMargin = Ui.dpi(2f); rightMargin = Ui.dpi(2f) })
        // the New button, the tabs and the grid run from edge to edge of the screen, like Instagram's
        val phBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        photoInline = phBox
        fillPhotos(phBox)
        body.clipToPadding = false
        body.addView(phBox, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(14f); leftMargin = -Ui.dpi(14f); rightMargin = -Ui.dpi(14f) })

        // ── Log out, last (everything else is in Settings, top right) ──
        val lo = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            background = Tf.box(Color.WHITE, 14f, 1.5f, Ui.c("#FCD7D7")); contentDescription = "Log out"
            setOnClickListener { doLogout() }; Ui.pressable(this, .97f)
        }
        lo.addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(Lu.LogOut, Ui.c("#DC2626"), 20f, 2f)) }, LinearLayout.LayoutParams(Ui.dpi(20f), Ui.dpi(20f)).apply { rightMargin = Ui.dpi(8f) })
        lo.addView(Tf.t(ctx, "Log out", 15.5f, Ui.c("#DC2626")).lineH(20f))
        body.addView(lo, LinearLayout.LayoutParams(-1, Ui.dpi(52f)).apply { topMargin = Ui.dpi(22f) })

        // ── at the very bottom: when I joined, True Find + the version, grey, and the rights line (owner, 8 Dec 2026:
        // "बंदा कब ज्वाइन करा था, और ऑल रिजर्व 2026 फ्रॉम ट्रू फाइंड") ──
        val foot = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        PostGrid.joinedLine(ctx, joinedAt)?.let { foot.addView(it, LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = Ui.dpi(14f) }) }
        foot.addView(Tf.t(ctx, "True Find", 30f, Ui.c("#B1B8C9")).lineH(36f).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-1, -2))
        val ver = try { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "" } catch (e: Exception) { "" }
        if (ver.isNotEmpty()) foot.addView(Tf.t(ctx, "v$ver", 14f, Ui.c("#B1B8C9")).lineH(18f).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(-1, -2))
        foot.addView(PostGrid.rightsLine(ctx), LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(10f) })
        body.addView(foot, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(40f); bottomMargin = Ui.dpi(20f) })

        pageCol.addView(body, LinearLayout.LayoutParams(-1, -2))
        pageCol.addView(View(ctx), LinearLayout.LayoutParams(-1, 0, 1f))
        fillPhotoSheet()
    }

    private fun gap(dp: Float) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(dp) }

    /** a small white box with a purple icon and its word (Avatar / Templates in the Photos line, owner 7 Dec 2026) */
    private fun shopBox(icon: String, word: String, go: () -> Unit): View {
        val ctx = context
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            background = Tf.box(Color.WHITE, 12f, 1f, Ui.c("#EBEAF1"))
            setPadding(Ui.dpi(9f), 0, Ui.dpi(11f), 0)
            contentDescription = word
            addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(icon, Ui.c("#6C3BEF"), 15f, 2.1f)) }, LinearLayout.LayoutParams(Ui.dpi(15f), Ui.dpi(15f)).apply { rightMargin = Ui.dpi(5f) })
            addView(Tf.t(ctx, word, 13f, INK).lineH(17f).apply { maxLines = 1 })
            // one tap opens one page: a second fast tap while it slides in does nothing
            setOnClickListener { if (shopPage == null) go() }
            Ui.pressable(this, .95f)
        }
    }

    /**
     * "NEW" on Templates with a neon shine, seen from far (owner, 30 Nov): the same purple tag and words, a soft purple glow
     * that pulses out from it, and a white gleam that runs across it every 2.4 s. Runs only while it is on screen.
     */
    private fun neonNew(): View {
        val ctx = context
        val frame = FrameLayout(ctx).apply { clipChildren = false; clipToPadding = false; contentDescription = "New" }
        // the glow gets the tag's exact size after layout (a full-size child made the badge fill the whole row and hid
        // the word "Templates" — owner's recording, 30 Nov)
        val halo = View(ctx).apply { background = Tf.box(Ui.c("#4ADE80"), 8f); alpha = 0f }
        frame.addView(halo, FrameLayout.LayoutParams(0, 0, Gravity.CENTER))
        val tag = FrameLayout(ctx).apply {
            background = Tf.box(Ui.c("#16A34A"), 6f); clipToOutline = true   // green (owner, 30 Nov)
            elevation = Ui.dp(4f)
            if (android.os.Build.VERSION.SDK_INT >= 28) { outlineSpotShadowColor = Ui.c("#22C55E"); outlineAmbientShadowColor = Ui.c("#22C55E") }
        }
        tag.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, orr, ob ->
            if (r - l != orr - ol || b - t != ob - ot) {
                val lp = halo.layoutParams as FrameLayout.LayoutParams
                lp.width = r - l; lp.height = b - t; halo.layoutParams = lp
            }
        }
        tag.addView(Tf.t(ctx, "NEW", 11.5f, Color.WHITE).apply { gravity = Gravity.CENTER; setPadding(Ui.dpi(8f), 0, Ui.dpi(8f), 0) }, FrameLayout.LayoutParams(-2, -1, Gravity.CENTER))
        val gleam = View(ctx).apply {
            background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.argb(0, 255, 255, 255), Color.argb(190, 255, 255, 255), Color.argb(0, 255, 255, 255)))
            rotation = 20f; translationX = -Ui.dp(30f)
        }
        tag.addView(gleam, FrameLayout.LayoutParams(Ui.dpi(12f), Ui.dpi(40f), Gravity.CENTER_VERTICAL))
        frame.addView(tag, FrameLayout.LayoutParams(-2, -1, Gravity.CENTER))
        val run = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 2400; repeatCount = android.animation.ValueAnimator.INFINITE
            interpolator = android.view.animation.LinearInterpolator()
            addUpdateListener { a ->
                val p = a.animatedValue as Float
                // the glow: grows out of the tag and fades (first 60 % of the lap)
                val g = (p / 0.6f).coerceIn(0f, 1f)
                halo.alpha = if (p < 0.6f) 0.75f * (1f - g) else 0f
                halo.scaleX = 1f + 0.25f * g; halo.scaleY = 1f + 0.55f * g
                // the gleam: crosses the tag once per lap
                val x = ((p - 0.1f) / 0.4f).coerceIn(0f, 1f)
                gleam.translationX = -Ui.dp(20f) + (tag.width + Ui.dp(28f)) * x
            }
        }
        // only while it can be seen (3 Dec 2026): Profile is made ready in the background and kept, hidden, off the
        // screen — the glow kept running there all the time, asking for a new frame at every tick on every page
        ShownRunner(frame, run)
        return frame
    }

    /** Photos & reels in a sheet (test screens only now: the grid is on the page itself) */
    private fun photoSheet() {
        val box = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        photoSheetBox = box
        fillPhotoSheet()
        photoSheetClose = PUi.sheet(pages.layer, "Photos", "${photos.size} / ${PR.MAX_PHOTOS} · the first one is your main photo", box) { photoSheetBox = null; photoSheetClose = null }
    }

    private fun fillPhotoSheet() {
        photoInline?.let { if (it.isAttachedToWindow || it.parent != null) fillPhotos(it) }
        val box = photoSheetBox ?: return
        fillPhotos(box)
    }
    /** which tab of the grid shows: 0 = photos and reels, 1 = reels only */
    private var postTab = 0
    /** a reel on its way up: its cover and the words in its place ("Making reel 40%", "Uploading…") */
    private var reelBusy = false
    private var reelLabel = ""
    private var reelCover: android.graphics.Bitmap? = null
    private var reelBusyText: TextView? = null
    private var reelClose: (() -> Unit)? = null

    /**
     * Photos and reels like Instagram (owner, 8 Dec 2026, his screenshot): the New button, the grid / reels tabs and
     * the posts three across in tall 3 : 4 places — the photos (main first), then the reels (newest first). No empty
     * "+" places. Into [box].
     */
    private fun fillPhotos(box: LinearLayout) {
        val ctx = context
        box.removeAllViews()
        val ph = photos
        val rl = reels
        val newRow = FrameLayout(ctx).apply { setPadding(Ui.dpi(16f), 0, Ui.dpi(16f), 0) }
        newRow.addView(PostGrid.newButton(ctx) { newSheet() }, FrameLayout.LayoutParams(-2, -2, Gravity.START))
        box.addView(newRow, LinearLayout.LayoutParams(-1, -2))
        box.addView(PostGrid.tabs(ctx, postTab) { t -> if (t != postTab) { postTab = t; fillPhotoSheet() } }, LinearLayout.LayoutParams(-1, Ui.dpi(48f)).apply { topMargin = Ui.dpi(14f) })
        val grid = PostGrid.Grid(ctx)
        reelBusyText = null
        if (postTab == 0) {
            ph.forEachIndexed { i, p -> grid.addView(photoTile(p, i)) }
            if (uploading && replacing.isEmpty()) grid.addView(PostGrid.busyTile(ctx, null, "Uploading…"))
        }
        if (reelBusy) grid.addView(PostGrid.busyTile(ctx, reelCover, reelLabel).also { reelBusyText = it.tag as? TextView })
        rl.forEachIndexed { i, r -> grid.addView(reelTile(r, i)) }
        if (grid.isEmpty()) {
            box.addView(PostGrid.empty(ctx, if (postTab == 0) "Your photos and reels show here. Tap New to add one." else "No reels yet. Tap New to add one."), LinearLayout.LayoutParams(-1, -2))
        } else box.addView(grid, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(2f) })
    }

    /** a photo's place: a tap opens it (Make main / Replace / Delete), holding shows it big (owner, 21 Nov) */
    private fun photoTile(ph: Ph, i: Int): View {
        val swapping = replacing.isNotEmpty() && replacing == ph.ref
        val main0 = ph.ref == PR.s(profile, "profile_picture") || (i == 0 && PR.s(profile, "profile_picture").isEmpty())
        val cell = PostGrid.tile(context, PostGrid.Post(false, ph.ref, ""), if (main0) "Main photo" else "Photo ${i + 1}", dim = swapping)
        if (swapping) cell.addView(TfLoader(context, 20f, Color.WHITE), FrameLayout.LayoutParams(Ui.dpi(20f), Ui.dpi(20f), Gravity.CENTER))
        cell.setOnClickListener { if (!uploading) viewPhoto(ph) }
        PhotoPeek.attach(cell, listOf(ph.ref), { PostGrid.imgOf(cell)?.bitmap }, this@ProfileScreen, .97f)
        return cell
    }

    /** a reel's place: a tap plays it full screen, with Delete */
    private fun reelTile(r: PostGrid.Post, i: Int): View {
        val cell = PostGrid.tile(context, r, "Reel ${i + 1}")
        cell.setOnClickListener { openReel(r) }
        return cell
    }

    private fun openReel(r: PostGrid.Post) {
        if (reelClose != null) return
        reelClose = ReelPage.open(pages.layer, r.ref, r.thumb, "Your reel", { removeReel(r) }) { reelClose = null }
    }

    /** test screens: the Photos line near the top */
    private fun scrollToGrid() {
        val box = photoInline ?: return
        box.post {
            var y = 0; var v: View = box
            while (v !== pageCol) { y += v.top; v = (v.parent as? View) ?: break }
            scroll.scrollTo(0, (y - Ui.dpi(130f)).coerceAtLeast(0))
        }
    }

    /** New (owner, 8 Dec 2026): Instagram's New — a photo or a reel */
    private fun newSheet() {
        if (uploading || uploadingAvatar || reelBusy) { say("Please wait, your last one is still going up."); return }
        val ctx = context
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val ph = photos.size
        col.addView(newRow(Lu.Image, "Photo", if (ph >= PR.MAX_PHOTOS) "All ${PR.MAX_PHOTOS} added. Delete one to add another." else "${PR.MAX_PHOTOS - ph} of ${PR.MAX_PHOTOS} left") {
            sheetClose?.invoke(); main.postDelayed({ addPhoto() }, 10)
        }, LinearLayout.LayoutParams(-1, -2))
        // owner, 12 Dec 2026: no Reel here any more — New adds a photo only
        sheetClose = PUi.sheet(pages.layer, "New", "It shows on your profile at once.", col) { sheetClose = null }
    }
    private fun newRow(icon: String, title: String, sub: String, go: () -> Unit): View {
        val ctx = context
        val r = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = Tf.box(Color.WHITE, 16f, 1f, PC.line); setPadding(Ui.dpi(14f), Ui.dpi(12f), Ui.dpi(14f), Ui.dpi(12f))
            contentDescription = title; setOnClickListener { go() }; Ui.pressable(this, .97f)
        }
        val ic = FrameLayout(ctx).apply { background = Tf.circle(Ui.c("#F1EDFF")) }
        ic.addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(icon, INK, 22f, 1.8f)) }, FrameLayout.LayoutParams(Ui.dpi(22f), Ui.dpi(22f), Gravity.CENTER))
        r.addView(ic, LinearLayout.LayoutParams(Ui.dpi(44f), Ui.dpi(44f)).apply { rightMargin = Ui.dpi(12f) })
        val t = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        t.addView(Tf.t(ctx, title, 16f, INK).lineH(20f))
        t.addView(Tf.t(ctx, sub, 12.5f, GREY, false).lineH(16f), LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dpi(2f) })
        r.addView(t, LinearLayout.LayoutParams(0, -2, 1f))
        r.addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(Lu.ChevronRight, GREY, 20f, 2f)) }, LinearLayout.LayoutParams(Ui.dpi(20f), Ui.dpi(20f)))
        return r
    }

    /**
     * A reel from the phone (owner, 8 Dec 2026): its first 30 seconds made into a 720p reel with a cover (Reels.kt),
     * uploaded, then on the profile at once — newest first, 5 at most. Its place in the grid shows how far it is.
     */
    private fun addReel() {
        if (uploading || uploadingAvatar || reelBusy) return
        if (reels.size >= ReelMaker.MAX_REELS) { say("You can add up to ${ReelMaker.MAX_REELS} reels. Delete one to add another.", true); return }
        val pick = ReelMaker.pick ?: return
        pick { uri ->
            if (uri == null || profile == null) return@pick
            reelBusy = true; reelLabel = "Getting ready…"; reelCover = null; postTab = 0
            fillPhotoSheet()
            val ctx = context
            Api.async({ ReelMaker.inspect(ctx, uri) }) { info ->
                fun stop(msg: String) { reelBusy = false; reelCover = null; fillPhotoSheet(); say(msg, true) }
                when {
                    info == null -> stop("This video can't be used. Please choose another one.")
                    info.ms < 1000L -> stop("This video is too short. Please choose another one.")
                    else -> {
                        reelCover = info.cover; fillPhotoSheet()
                        ReelMaker.make(ctx, uri, info, { label -> reelLabel = label; reelBusyText?.text = label }) { d, err ->
                            if (d == null) { stop(err); return@make }
                            reelLabel = "Saving…"; reelBusyText?.text = reelLabel
                            val add = JSONObject().put("video", d.video).put("thumb", d.thumb).put("sec", d.sec).put("w", d.w).put("h", d.h)
                            Api.invoke("updateMyProfile", JSONObject().put("reel_add", add), 30000) { r ->
                                val next = r.data.optJSONObject("profile")
                                reelBusy = false; reelCover = null
                                if (r.ok && next != null) {
                                    profile = next
                                    renderPage(); drawer?.refresh(); edit?.profileChanged()
                                    say(if (d.cut) "Reel added. Its first ${ReelMaker.MAX_SECONDS} seconds are used." else "Reel added.")
                                } else { fillPhotoSheet(); say(PR.errText(r.data, "Could not add the reel. Please try again."), true) }
                            }
                        }
                    }
                }
            }
        }
    }

    /** Delete a reel (from its full-screen page): off the profile, and its files are deleted on the server */
    private fun removeReel(r: PostGrid.Post) {
        PConfirm(pages.layer, "Delete this reel?", "It will be removed from your profile.", "Delete", danger = true, onConfirm = { box ->
            Api.invoke("updateMyProfile", JSONObject().put("reel_delete", JSONObject().put("video", r.ref))) { res ->
                box.close()
                val next = res.data.optJSONObject("profile")
                if (res.ok && next != null) {
                    profile = next
                    reelClose?.invoke(); reelClose = null
                    renderPage(); drawer?.refresh()
                    say("Reel deleted.")
                } else say(PR.errText(res.data, "Could not delete the reel. Please try again."), true)
            }
        })
    }

    private fun gap() = LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(14f) }

    /** a view of [hDp] height with [v] centred in it (a 44 tap area around a smaller pill) */
    private fun wrapH(v: View, hDp: Float): FrameLayout = FrameLayout(context).apply {
        val lp = v.layoutParams
        addView(v, FrameLayout.LayoutParams(lp?.width ?: -2, lp?.height ?: -2, Gravity.CENTER_VERTICAL))
        minimumHeight = Ui.dpi(hDp)
        layoutParams = ViewGroup.LayoutParams(-2, Ui.dpi(hDp))
    }

    private fun flatBtn(label: String, inner: String, bg: Int, fg: Int, onClick: () -> Unit): View = PUi.iconText(context, label, inner, 15f, fg, 16f, 8f, Tf.box(bg, 12f)).apply {
        setOnClickListener { onClick() }; Ui.pressable(this, .97f)
    }

    private fun infoCard(inner: String, tileBg: Int, tileFg: Int, label: String, value: String, valueColor: Int, onClick: (() -> Unit)?): LinearLayout {
        val ctx = context
        val c = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; background = cardBox(16f); setPadding(Ui.dpi(12f), 0, Ui.dpi(12f), 0) }
        val t = FrameLayout(ctx).apply { background = Tf.box(tileBg, 9f) }
        t.addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(inner, tileFg, 16f)) }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        c.addView(t, LinearLayout.LayoutParams(Ui.dpi(32f), Ui.dpi(32f)).apply { rightMargin = Ui.dpi(10f) })
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        col.addView(Tf.t(ctx, label, 12.5f, PC.sub, false).lineH(16f))
        col.addView(Tf.t(ctx, value, 14.5f, valueColor).lineH(19f).ell())
        c.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        if (onClick != null) { c.setOnClickListener { onClick() }; Ui.pressable(c, .97f) }
        return c
    }

    // ═════════════════ Avatar and Templates (owner, 19 Nov evening) ═════════════════
    // Only "Avatar" on the box (no "Real photo / Avatar · soon", no "soon" anywhere); both rows scroll sideways,
    // "See all" opens a page with all of them, tapping one opens the Buy sheet (Wallet-like, "Buy for N coins").
    // What is for sale comes from the server (the shop function); with nothing for sale yet the empty places show.
    private fun avatarSpace(): View = shopSpace("avatar")
    private fun templateSpace(): View = shopSpace("template")
    private fun shopSpace(kind: String): View {
        val c = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; background = cardBox(); setPadding(Ui.dpi(14f), Ui.dpi(8f), Ui.dpi(14f), Ui.dpi(14f)) }
        shopBoxes[kind] = c
        fillShopBox(kind, c)
        return c
    }
    private fun fillShopBox(kind: String, c: LinearLayout) {
        val ctx = context
        c.removeAllViews()
        val list = shopItems.filter { it.kind == kind }
        val avatar = kind == "avatar"
        c.addView(PUi.secHead(ctx, if (avatar) Lu.User else Lu.Crown, if (avatar) "Avatar" else "Templates", if (list.isNotEmpty()) ShopUi.seeAll(ctx) { openShopAll(kind) } else null))
        if (!avatar && list.isEmpty()) c.addView(PUi.para(ctx, "Premium frames for your profile photo will show here.", 12.5f, PC.sub, 17f), LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(2f) })
        c.addView(ShopUi.row(ctx, kind, list) { openShopBuy(it) }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(if (list.isEmpty()) 10f else 4f) })
    }
    /** the premium templates under "Templates": a sideways row (tap → the Buy sheet), "See all" opens them all */
    private fun fillTplStrip(c: LinearLayout) {
        val ctx = context
        c.removeAllViews()
        val list = shopItems.filter { it.kind == "template" }
        // the shop not here yet: three shimmering cards in the cards' own size (owner, 4 Dec 2026)
        if (!shopLoaded) {
            val cw = Ui.dpi(104f)
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, Ui.dpi(2f), 0, Ui.dpi(4f)) }
            for (i in 0 until 3) row.addView(TfShimmer.templateTile(ctx, cw, Zm(cw / Ui.dp(118f)).pi(TK.HEIGHT_NB)), LinearLayout.LayoutParams(-2, -2).apply { if (i > 0) leftMargin = Ui.dpi(10f) })
            c.addView(row, LinearLayout.LayoutParams(-1, -2))
            return
        }
        if (list.isEmpty() || list.any { ShopData.ticket(it) == null }) { c.addView(ShopUi.row(ctx, "template", list) { openShopBuy(it) }, LinearLayout.LayoutParams(-1, -2)); return }
        // the real ticket cards, small, with the member's own name on them (as in the Templates shop)
        val hs = android.widget.HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; overScrollMode = View.OVER_SCROLL_NEVER; clipToPadding = false }
        val line = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.TOP; clipChildren = false; setPadding(0, Ui.dpi(2f), 0, Ui.dpi(4f)) }
        val cardW = Ui.dpi(104f)
        val zm = Zm(cardW / Ui.dp(118f))
        val who = myCardName().ifEmpty { "You" }
        list.forEachIndexed { i, it ->
            val st = ShopData.ticket(it) ?: return@forEachIndexed
            val tile = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                contentDescription = "${it.name}, ${if (it.active) "in use" else if (it.owned) "owned" else "${it.price} coins"}"
                setOnClickListener { _ -> openShopBuy(it) }
            }
            tile.addView(TK.Card(ctx, zm, st, who, "", false, false, "", TK.Icon.NONE, { openShopBuy(it) }, null), LinearLayout.LayoutParams(cardW, zm.pi(TK.HEIGHT_NB)))
            tile.addView(Tf.t(ctx, it.name, 12.5f, INK).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; gravity = Gravity.CENTER }, LinearLayout.LayoutParams(cardW, -2).apply { topMargin = Ui.dpi(6f) })
            tile.addView(ShopUi.priceLine(ctx, it), LinearLayout.LayoutParams(-2, -2).apply { topMargin = Ui.dpi(2f) })
            Ui.pressable(tile, .97f)
            line.addView(tile, LinearLayout.LayoutParams(-2, -2).apply { if (i > 0) leftMargin = Ui.dpi(10f) })
        }
        hs.addView(line, FrameLayout.LayoutParams(-2, -2))
        c.addView(hs, LinearLayout.LayoutParams(-1, -2))
    }
    /** the photo's ring at the top ([ProfileHead]), changed when the ring in use changes */
    private var headRing: ((String) -> Unit)? = null
    /**
     * The ring I use (owner, 8 Dec 2026: the template bought shows on my Profile as on Home): the shop's answer once it
     * is here, else the one Home last had ([MyRing]); "" = the free Bronze.
     */
    private fun myRingNow(): String =
        if (shopLoaded && shopItems.isNotEmpty()) shopItems.firstOrNull { ShopData.isRing(it) && it.active }?.id?.substringBefore("~").orEmpty()
        else MyRing.style ?: PR.s(profile, "card_style")
    private fun refreshShop() {
        headRing?.invoke(myRingNow())
        tplStrip?.let { fillTplStrip(it) }
        for ((k, c) in shopBoxes) if (c.isAttachedToWindow) fillShopBox(k, c)
        shopPage?.refresh()
    }
    /** what is for sale + my coins (on the first load and on every visit: coins may have been added in the Wallet) */
    fun loadShop() {
        if (pendingPortrait != null) return
        val shopAccount = ReadCache.account()
        val my = ++shopSeq
        Api.invoke("shop", JSONObject().put("action", "list")) { r ->
            if (my != shopSeq || shopAccount != ReadCache.account()) return@invoke
            // (no answer: the cards stop shimmering and the empty places show, as before)
            if (!r.ok || !r.data.optBoolean("ok")) { if (!shopLoaded) { shopLoaded = true; refreshShop() }; return@invoke }
            shopItems = ShopData.items(r.data)
            shopLoaded = true
            shopCoins = ShopData.coins(r.data)
            val previous = MyRing.avatar
            MyRing.set(ShopData.active(r.data), fromServer = true, name = r.data.optString("card_avatar"))
            if (previous != MyRing.avatar) renderPage()   // Home's photo takes the same ring
            refreshShop()
        }
    }
    private var pendingPortrait: String? = null
    private fun choosePortrait(name: String) {
        if (pendingPortrait != null || name == MyRing.avatar.orEmpty()) return
        if (name.isNotEmpty() && name !in TrueFindArt.people) return
        val account = ReadCache.account()
        ++shopSeq
        pendingPortrait = name
        shopPage?.savingAvatar(name)
        // One tap is sufficient. Only mark the choice active when the server confirms the stored value.
        Api.invokeFront("shop", JSONObject().put("action", "avatar").put("name", name)) { res ->
            pendingPortrait = null
            if (account != ReadCache.account()) return@invokeFront
            ++shopSeq
            if (!res.ok || !res.data.optBoolean("ok") || res.data.opt("card_avatar") != name) {
                shopPage?.savingAvatar(null)
                say(when {
                    res.status == 0 -> "Check your connection and tap Apply again."
                    res.data.optString("error") == "Complete your profile first." -> "Complete your profile before choosing an avatar."
                    else -> "Could not save your avatar. Tap Apply to retry."
                }, true)
                loadShop()
                return@invokeFront
            }
            profile?.put("card_avatar", name)
            MyRing.set(myRingNow(), name = name)
            shopPage?.savingAvatar(null)
            renderPage()
            refreshShop()
            if (!shopLoaded) loadShop()
            say(if (name.isEmpty()) "Your profile photo is back." else "Avatar applied.")
        }
    }

    private fun openShopAll(kind: String) {
        shopPageClose?.invoke()
        // the shop's list not here yet (first visit, slow net): the page shows the loader and fills when it comes
        if (!shopLoaded) loadShop()
        val page = ShopAllPage(context, kind, { shopItems }, { shopCoins }, { openShopBuy(it) }, { shopPageClose?.invoke() }, { myCardName() }, { myCardFace() }, { shopLoaded },
            { choosePortrait(it) }, { openShopAll("avatar") }, { pages.go("/wallet") })
        shopPage = page
        pendingPortrait?.let { page.savingAvatar(it) }
        shopPageClose = pages.layer.page(page, z = 12f) { shopPage = null; shopPageClose = null }
    }
    private fun openShopBuy(item: ShopItemV) {
        shopSheetClose?.invoke()
        shopSheetClose = ShopBuySheet.open(pages.layer, item, shopCoins,
            buy = { tap, done ->
                Api.invoke("shop", JSONObject().put("action", "buy").put("item_id", item.id).put("client_buy_id", tap)) { r ->
                    val res = ShopData.buy(r.status, r.data)
                    if (res is ShopData.Buy.Short) shopCoins = res.coins ?: shopCoins
                    done(res)
                }
            },
            addCoins = { pages.go("/wallet") },
            bought = { got, coins ->
                // a template is put on the member's Home card at once (the server did it with the purchase)
                val tpl = got.kind == "template"
                shopItems = shopItems.map { x ->
                    if (x.id == got.id) ShopItemV(x.id, x.kind, x.name, x.art, x.price, true, tpl)
                    else ShopItemV(x.id, x.kind, x.name, x.art, x.price, x.owned, if (tpl && x.kind == "template") false else x.active)
                }
                if (coins != null) shopCoins = coins
                if (tpl) MyRing.set(got.id)   // Home's photo wears it at once too
                refreshShop()
                say(if (ShopData.isRing(got)) (if (got.price == 0) "Your photo on Home now has this ring." else "Bought! Your photo on Home now has this ring.")
                    else if (tpl) "Bought! Your card on Home now shows in this style." else "Bought! It's yours now.")
            },
            use = { done ->
                Api.invoke("shop", JSONObject().put("action", "use").put("item_id", item.id)) { r ->
                    if (r.ok && r.data.optBoolean("ok")) done(true, null)
                    else done(false, r.data.optString("error").takeIf { it.isNotEmpty() && it.length < 120 } ?: if (r.status == 0) "No internet. Check your connection and try again." else null)
                }
            },
            used = { got ->
                shopItems = shopItems.map { x -> ShopItemV(x.id, x.kind, x.name, x.art, x.price, x.owned, if (x.kind == "template") x.id == got.id else x.active) }
                MyRing.set(got.id)   // Home's photo wears it at once too
                refreshShop()
                say(if (ShopData.isRing(got)) "Your photo on Home now has this ring." else "Your card on Home now shows in this style.")
            },
            myName = myCardName(), myFace = myCardFace())
    }

    /** the member's first name and the face Home gives them: shown on the template cards (owner, 3 Dec 2026) */
    private fun myCardName(): String = HomeRules.firstName(profile ?: me)
    private fun myCardFace(): String {
        TrueFindArt.selected(MyRing.avatar)?.let { return it }
        avatarRaws.firstOrNull()?.let { return "photo:$it" }
        val p = profile ?: me
        val girl = HomeRules.genderOf(p) == "f"
        return TK.faceFor(girl, HomeRules.idOf(p).ifEmpty { p?.optString("id").orEmpty() })
    }

    // ═════════════════ test screens (emulator only) ═════════════════
    fun previewOpen(what: String) {
        when (what) {
            "avatar" -> avatarSheet()
            "bio" -> bioSheet()
            "interests" -> interestSheet()
            "viewer" -> photos.firstOrNull()?.let { viewPhoto(it) }
            "logout" -> doLogout()
            "delete" -> doDelete()
            "toast" -> say("Photo added.")
            "scroll" -> scroll.scrollTo(0, pageCol.height)
            "mid" -> scroll.scrollTo(0, Ui.dpi(560f))
            "photos" -> photoSheet()
            // Photos & reels like Instagram (owner, 8 Dec 2026): the grid, the reels tab, New, a reel full screen, the end
            "grid" -> scrollToGrid()
            "reels-tab" -> { postTab = 1; fillPhotoSheet(); scrollToGrid() }
            "new" -> { scrollToGrid(); main.postDelayed({ newSheet() }, 300) }
            "reel" -> reels.firstOrNull()?.let { openReel(it) }
            "reel-busy" -> { reelBusy = true; reelLabel = "Making reel 40%"; reelCover = null; fillPhotoSheet(); scrollToGrid() }
            // the "Settings does nothing" bug (4 Dec 2026): scroll down, up, down and up fast (the sticky bar's fade cut
            // short), then a real finger tap on the Settings button: the Settings screen must open
            "stickbug" -> {
                scroll.scrollTo(0, Ui.dpi(700f))
                main.postDelayed({ scroll.scrollTo(0, 0) }, 300)
                main.postDelayed({ scroll.scrollTo(0, Ui.dpi(700f)) }, 360)
                main.postDelayed({ scroll.scrollTo(0, 0) }, 900)
                main.postDelayed({
                    val found = ArrayList<View>()
                    pageCol.findViewsWithText(found, "Settings", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION)
                    val g = found.firstOrNull() ?: return@postDelayed
                    val at = IntArray(2); g.getLocationInWindow(at); val me = IntArray(2); getLocationInWindow(me)
                    val x = (at[0] - me[0] + g.width / 2).toFloat(); val y = (at[1] - me[1] + g.height / 2).toFloat()
                    android.util.Log.i("TFDBG", "stickbug: bar visible=${stickBar.isVisible} alpha=${stickBar.alpha}")
                    val t = android.os.SystemClock.uptimeMillis()
                    dispatchTouchEvent(android.view.MotionEvent.obtain(t, t, android.view.MotionEvent.ACTION_DOWN, x, y, 0))
                    dispatchTouchEvent(android.view.MotionEvent.obtain(t, t + 60, android.view.MotionEvent.ACTION_UP, x, y, 0))
                }, 1500)
            }
            // another member's profile (owner, 4 Dec 2026): with photos, and one without any
            "member" -> MemberProfile.open(pages, "u1")
            "member-nophoto" -> MemberProfile.open(pages, "u5")
            "member-grid", "member-end" -> { MemberProfile.open(pages, "u1"); main.postDelayed({ MemberProfile.last?.get()?.previewScroll(what == "member-end") }, 1500) }
            "member-following" -> { MemberProfile.open(pages, "u1"); main.postDelayed({ MemberProfile.last?.get()?.openList("following") }, 1500) }
            "member-followers" -> { MemberProfile.open(pages, "u1"); main.postDelayed({ MemberProfile.last?.get()?.openList("followers") }, 1500) }
            // Profile → Templates (3 Dec 2026): the page, the Buy sheet of one not bought yet, of the one in use
            // the two boxes in the Photos line (7 Dec 2026): a real tap on each
            "box-avatar", "box-templates" -> {
                val found = ArrayList<View>()
                pageCol.findViewsWithText(found, if (what == "box-avatar") "Avatar" else "Templates", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION)
                found.firstOrNull()?.performClick()
            }
            "templates", "templates2", "tbuy", "tinuse", "tcrystal", "tsilver-in-use" -> {
                val go = {
                    when (what) {
                        "templates" -> openShopAll("template")
                        // the rings (owner, 8 Dec 2026): Crystal Glow's Buy sheet; the shop after Silver was bought
                        "tcrystal" -> shopItems.firstOrNull { it.id == "pr_crystal" }?.let { openShopBuy(it) }
                        "tsilver-in-use" -> {
                            shopItems = shopItems.map { x -> ShopItemV(x.id, x.kind, x.name, x.art, x.price, x.owned || x.id == "pr_silver", x.id == "pr_silver") }
                            openShopAll("template")
                        }
                        "templates2" -> { openShopAll("template"); main.postDelayed({ shopPage?.previewScroll() }, 600) }
                        "tbuy" -> shopItems.firstOrNull { it.kind == "template" && !it.owned }?.let { openShopBuy(it) }
                        else -> shopItems.firstOrNull { it.kind == "template" && it.active }?.let { openShopBuy(it) }
                    }
                }
                if (shopItems.isEmpty()) { loadShop(); main.postDelayed({ go() }, 1200) } else go()
            }
            // hold on the main photo / on the profile photo (the big photo stays: no finger is lifted)
            "peek", "peek-avatar" -> {
                val found = ArrayList<View>()
                pageCol.findViewsWithText(found, if (what == "peek") "Main photo" else "Profile photo", View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION)
                found.firstOrNull()?.performLongClick()
            }
            else -> drawer?.previewOpen(what) ?: edit?.previewOpen(what) ?: people?.previewOpen(what)
        }
    }

    @Suppress("unused") private fun keepTv(t: TextView) = t
}
