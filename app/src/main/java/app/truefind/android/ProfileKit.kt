package app.truefind.android

import androidx.core.graphics.createBitmap
import androidx.core.graphics.withSave
import androidx.core.view.isGone
import androidx.core.view.isNotEmpty

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import androidx.exifinterface.media.ExifInterface
import android.text.InputFilter
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Colours of the Profile, Edit Profile, Settings and Followers screens — [One]'s, under the names these pages use. */
object PC {
    // C
    val wine = One.PRI; val plum = One.DEEP; val wineSoft = One.TINT; val wineLine = One.TINT2
    val find = One.PRI; val line = One.LINE; val faint = One.SOFT; val ink = One.INK; val sub = One.SUB
    val green = One.GREEN; val red = One.RED
    // N
    val head = wine; val headBtn = One.DEEP; val deep = plum; val onHead = wineLine; val ground = One.PAGE; val tint = wineSoft
    val share = One.TINT2; val dash = Ui.c("#B3A2FF"); val dashSoft = Ui.c("#C4B6FF"); val text = One.INK; val online = One.ONLINE
    val amberBg = One.AMBER_BG; val amber = One.AMBER; val greenBg = One.GREEN_BG; val nGreen = One.GREEN
    // F (Followers / Following)
    val fLine = One.LINE; val fSub = One.SUB; val fFace = One.TINT; val fFaceLine = One.TINT2; val fBtnOn = One.TINT; val fBadge = One.PRI
    // TILE: the square behind an icon — the app's one purple (they were ten different dark colours)
    val tNotifications = One.PRI; val tWallet = One.PRI; val tRefer = One.PRI; val tHost = One.PRI
    val tVerification = One.PRI; val tMemberships = One.PRI; val tPrivacy = One.PRI; val tBlocked = One.PRI
    val tSecurity = One.PRI; val tHelp = One.PRI; val tLogout = One.PRI; val tDelete = One.PRI
}

/** The rules of Profile.jsx (same as the server, the Control Center and the Wallet). */
object PR {
    const val MAX_PHOTOS = 5
    const val MAX_BIO = 200
    const val HOST_MIN_MINUTES = 200
    const val VIDEO_SECONDS = 7

    const val DANCE = "<circle cx=\"14.5\" cy=\"3.8\" r=\"2\"/><path d=\"M13.8 7.4 11.6 13.8\"/><path d=\"M13.3 9.2 16.6 8.6 19.4 5\"/><path d=\"M12.8 10.2 8.9 10.4 5.6 7.6\"/><path d=\"M11.6 13.8 8.6 17.2 5.2 18.8\"/><path d=\"M11.6 13.8 14.6 16.8 14.2 21.4\"/>"
    /** the 9 ready-made interests & hobbies ("Romantic Talk" taken out, owner 30 Nov) */
    val INTERESTS = listOf("Singing" to Lu.Mic, "Movies" to Lu.Clapperboard, "Dancing" to DANCE, "Talking" to Lu.MessagesSquare,
        "Music" to Lu.Headphones, "Travel" to Lu.Plane, "Cooking" to Lu.ChefHat, "Shayari" to Lu.Feather, "Gaming" to Lu.Gamepad2)

    val STATES = listOf("Andhra Pradesh", "Arunachal Pradesh", "Assam", "Bihar", "Chhattisgarh", "Goa", "Gujarat", "Haryana",
        "Himachal Pradesh", "Jharkhand", "Karnataka", "Kerala", "Madhya Pradesh", "Maharashtra", "Manipur",
        "Meghalaya", "Mizoram", "Nagaland", "Odisha", "Punjab", "Rajasthan", "Sikkim", "Tamil Nadu", "Telangana",
        "Tripura", "Uttar Pradesh", "Uttarakhand", "West Bengal", "Andaman and Nicobar Islands", "Chandigarh",
        "Dadra and Nagar Haveli and Daman and Diu", "Delhi", "Jammu and Kashmir", "Ladakh", "Lakshadweep", "Puducherry")

    val PENDING_WORDS = setOf("pending", "in_review", "review", "under_review", "submitted")

    /** JS truthiness of a JSON value */
    fun truthy(v: Any?): Boolean = when (v) {
        null, JSONObject.NULL -> false
        is Boolean -> v
        is Number -> v.toDouble().let { it != 0.0 && !it.isNaN() }
        is String -> v.isNotEmpty()
        else -> true
    }
    /** String(v || "") */
    fun str(v: Any?): String = if (!truthy(v)) "" else v.toString()
    /** a text field ("" for missing / null) */
    fun s(o: JSONObject?, k: String): String = str(o?.opt(k))

    /** srcOf: a photo item is a plain address or { url | file_url | uri | file_uri | path } */
    fun srcOf(x: Any?): String = when (x) {
        is String -> x
        is JSONObject -> listOf("url", "file_url", "uri", "file_uri", "path").map { s(x, it) }.firstOrNull { it.isNotEmpty() } ?: ""
        else -> ""
    }
    fun statusOfItem(x: Any?): String =
        if (x is JSONObject) (s(x, "status").ifEmpty { if (x.opt("approved") == false) "pending" else "" }).lowercase() else ""

    fun norm(v: Any?): String {
        val s = str(v).lowercase()
        return when (s) {
            "approved", "verified", "active", "accepted", "done" -> "approved"
            "pending", "submitted", "in_review", "review", "under_review", "applied" -> "pending"
            "rejected", "declined", "failed" -> "rejected"
            else -> "none"
        }
    }

    /** An application counts as approved / rejected only when the admin reviewed THIS application. */
    private fun reviewed(appliedAt: Any?, reviewedFor: Any?, status: Any?): String {
        if (!truthy(appliedAt)) return "none"
        if (truthy(reviewedFor) && reviewedFor == appliedAt && (status == "approved" || status == "rejected")) return status as String
        return "pending"
    }
    fun hostStatus(p: JSONObject?): String = reviewed(p?.opt("host_applied_at"), p?.opt("host_reviewed_for"), p?.opt("host_status"))
    fun creatorStatus(p: JSONObject?): String = reviewed(p?.opt("creator_submitted_at"), p?.opt("creator_reviewed_for"), p?.opt("creator_status"))
    /**
     * A girl's withdrawal check (owner, 7 Dec 2026: Creator by her voice at sign-up, her face only before she
     * withdraws): none · pending · approved · rejected. A face check sent (face_*): the admin's decision on it. None
     * sent: a Creator with an approved payout UPI is "approved", a Creator by voice (no UPI yet) "none", else her
     * Creator application decides. (Same rule as the server's faceReview, shared/payout.ts.)
     */
    fun faceStatus(p: JSONObject?): String {
        if (truthy(p?.opt("face_submitted_at"))) return reviewed(p?.opt("face_submitted_at"), p?.opt("face_reviewed_for"), p?.opt("face_status"))
        val c = creatorStatus(p)
        if (c == "approved") return if (truthy(p?.opt("creator_approved_upi_id"))) "approved" else "none"
        return c
    }
    /** the reason she sees when her withdrawal check was not approved */
    fun faceReason(p: JSONObject?): String = if (truthy(p?.opt("face_submitted_at"))) s(p, "face_reject_reason") else s(p, "creator_reject_reason")

    class VInfo(val verified: Boolean, val pending: Boolean, val at: String)
    private val VERIFIED_AT = listOf("identity_verified_at", "verified_at", "verification_completed_at", "age_verified_at", "creator_verified_at", "creator_approved_at", "host_approved_at", "host_verified_at")
    fun verificationInfo(p: JSONObject?): VInfo {
        val st = listOf(p?.opt("identity_verification_status"), p?.opt("age_verification_status"))
        val ok = st.any { norm(it) == "approved" } || creatorStatus(p) == "approved" || hostStatus(p) == "approved" || p?.opt("verified") == true || p?.opt("is_verified") == true
        val pending = !ok && st.any { norm(it) == "pending" }
        val at = VERIFIED_AT.map { s(p, it) }.firstOrNull { it.isNotEmpty() && Tf.ms(it) > 0L } ?: ""
        return VInfo(ok, pending, at)
    }

    /** Number(v) of JS for the values the server sends; null = NaN / missing */
    private fun num(v: Any?): Double? = when (v) {
        null, JSONObject.NULL -> null
        is Number -> v.toDouble().takeIf { it.isFinite() }
        is Boolean -> if (v) 1.0 else 0.0
        is String -> if (v.isEmpty()) null else if (v.isBlank()) 0.0 else v.trim().toDoubleOrNull()?.takeIf { it.isFinite() }
        is JSONArray -> if (v.length() == 0) 0.0 else if (v.length() == 1) num(v.opt(0)) else null
        else -> null
    }
    fun countOf(p: JSONObject?, keys: List<String>): Long {
        for (k in keys) {
            val v = p?.opt(k) ?: continue
            if (v is JSONArray) return v.length().toLong()
            val n = num(v) ?: continue
            return n.toLong()
        }
        return 0
    }
    fun firstNum(p: JSONObject?, keys: List<String>): Double? {
        for (k in keys) { val n = num(p?.opt(k)) ?: continue; return n }
        return null
    }

    /** errText of Profile.jsx: the server's reason / message / short error, else [fallback] */
    fun errText(d: JSONObject?, fallback: String): String {
        if (d == null) return fallback
        if (d.opt("error") == "privacy_blocked") return s(d, "reason").ifEmpty { "For your safety, numbers, links and social media IDs are not allowed here." }
        val e = d.opt("error")
        val msg = s(d, "reason").ifEmpty { s(d, "message") }.ifEmpty { if (e is String && e.length < 140) e else "" }
        return msg.ifEmpty { fallback }
    }
    fun errText(r: Api.Result, fallback: String) = errText(r.data, fallback)

    /** "17 Nov 2026" (toLocaleDateString en-IN, day numeric, month short, year numeric) */
    fun fmtDate(v: String?): String = Tf.date(v)

    fun list(r: Api.Result): List<JSONObject> = Tf.list(r)
    fun sortNew(l: List<JSONObject>): List<JSONObject> = l.sortedByDescending { Tf.ms(s(it, "created_date")) }
}

/** Photos: shrink before upload (faster on mobile data) and the small list copy, like photoUpload.js. */
object PUp {
    const val UPLOAD_ERROR = "Upload failed. Please choose a clear photo (JPG or PNG)."
    const val THUMB_PX = 360

    class Pic(val bmp: Bitmap, val w: Int, val h: Int)

    /** Reads a photo once, turned the right way up; big photos are read smaller (never under [minSide]). */
    fun decode(bytes: ByteArray, minSide: Int): Pic? = try {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        if (o.outWidth <= 0 || o.outHeight <= 0) null else {
            var s = 1
            while (max(o.outWidth, o.outHeight) / (s * 2) >= minSide) s *= 2
            val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = s })
            if (raw == null) null else {
                val or = try { ExifInterface(ByteArrayInputStream(bytes)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL) } catch (e: Exception) { ExifInterface.ORIENTATION_NORMAL }
                val m = Matrix()
                when (or) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> m.postRotate(90f)
                    ExifInterface.ORIENTATION_ROTATE_180 -> m.postRotate(180f)
                    ExifInterface.ORIENTATION_ROTATE_270 -> m.postRotate(270f)
                    ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> m.postScale(-1f, 1f)
                    ExifInterface.ORIENTATION_FLIP_VERTICAL -> m.postScale(1f, -1f)
                    ExifInterface.ORIENTATION_TRANSPOSE -> { m.postRotate(90f); m.postScale(-1f, 1f) }
                    ExifInterface.ORIENTATION_TRANSVERSE -> { m.postRotate(270f); m.postScale(-1f, 1f) }
                }
                val turned = if (m.isIdentity) raw else Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true).also { if (it !== raw) raw.recycle() }
                val sideways = or == ExifInterface.ORIENTATION_ROTATE_90 || or == ExifInterface.ORIENTATION_ROTATE_270 || or == ExifInterface.ORIENTATION_TRANSPOSE || or == ExifInterface.ORIENTATION_TRANSVERSE
                Pic(turned, if (sideways) o.outHeight else o.outWidth, if (sideways) o.outWidth else o.outHeight)
            }
        }
    } catch (e: Throwable) { null }

    /** drawJpeg: at most [maxDim] px wide / high (of the real photo), white behind see-through parts */
    fun jpeg(p: Pic, maxDim: Int, quality: Float): ByteArray? = try {
        val scale = min(1f, maxDim.toFloat() / max(p.w, p.h))
        val w = max(1, (p.w * scale).roundToInt()); val h = max(1, (p.h * scale).roundToInt())
        val out = createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.WHITE)
        c.drawBitmap(p.bmp, null, android.graphics.Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        val bo = ByteArrayOutputStream()
        out.compress(Bitmap.CompressFormat.JPEG, (quality * 100).roundToInt(), bo)
        out.recycle()
        bo.toByteArray()
    } catch (e: Throwable) { null }

    /** POST a file to Core/UploadFile (public) or Core/UploadPrivateFile — runs on the caller's (background) thread. */
    fun send(private: Boolean, bytes: ByteArray, name: String, mime: String, timeoutMs: Int = 90000): Api.Result {
        if (Demo.on) return Api.Result(200, JSONObject().put("file_url", "demo://up/$name").put("file_uri", "demo://up/$name"), null)
        val boundary = "----TrueFind" + System.nanoTime()
        val out = ByteArrayOutputStream()
        out.write("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"$name\"\r\nContent-Type: $mime\r\n\r\n".toByteArray())
        out.write(bytes)
        out.write("\r\n--$boundary--\r\n".toByteArray())
        return Api.request("POST", "/integration-endpoints/Core/${if (private) "UploadPrivateFile" else "UploadFile"}", out.toByteArray(), "multipart/form-data; boundary=$boundary", timeoutMs)
    }

    class Up(val url: String, val thumb: String, val error: Api.Result?)

    /**
     * Profile.jsx uploadPhotoAndThumb: the photo (shrunk to 1600 px / 0.86 when big) and its
     * 360 px list copy, uploaded side by side, both public. The small copy is optional.
     */
    fun photoAndThumb(bytes: ByteArray, mime: String, done: (Up) -> Unit) {
        Api.async({
            val pic = decode(bytes, 1600)
            // shrinkImage: only jpeg / png / webp are made smaller; a small one is sent as it is
            val canShrink = Regex("^image/(jpeg|jpg|png|webp)$", RegexOption.IGNORE_CASE).matches(mime)
            var full = bytes; var fullMime = mime.ifEmpty { "image/jpeg" }
            if (canShrink && pic != null) {
                val scale = min(1f, 1600f / max(pic.w, pic.h))
                if (!(scale == 1f && bytes.size < 1.5 * 1024 * 1024)) jpeg(pic, 1600, 0.86f)?.let { full = it; fullMime = "image/jpeg" }
            }
            val small = if (pic != null) jpeg(pic, THUMB_PX, 0.74f) else null
            pic?.bmp?.recycle()
            var thumbUrl = ""
            val t = if (small != null) Thread { thumbUrl = urlOf(send(false, small, "thumb.jpg", "image/jpeg")) }.apply { start() } else null
            val ext = if (fullMime == "image/jpeg") "jpg" else fullMime.substringAfter('/').ifEmpty { "jpg" }
            val r = send(false, full, "photo.$ext", fullMime)
            try { t?.join(60000) } catch (e: InterruptedException) { }
            val url = urlOf(r)
            if (url.isEmpty()) Up("", "", r) else Up(url, thumbUrl, null)
        }, done)
    }
    fun urlOf(r: Api.Result): String = if (!r.ok) "" else PR.s(r.data, "file_url").ifEmpty { PR.s(r.data, "url") }.ifEmpty { PR.s(r.data.optJSONObject("data"), "file_url") }

    /** photoUpload.js uploadProfilePhoto (screenshots for support): 1440 px / 0.82, private. Returns the file uri ("" = failed). */
    fun privatePhoto(bytes: ByteArray, mime: String, done: (String) -> Unit) {
        if (bytes.size > 15 * 1024 * 1024 || !mime.startsWith("image/")) { done(""); return }
        Api.async({
            val pic = decode(bytes, 1440)
            val full = if (pic != null) jpeg(pic, 1440, 0.82f) else null
            pic?.bmp?.recycle()
            if (full == null) "" else { val r = send(true, full, "photo.jpg", "image/jpeg"); if (r.ok) PR.s(r.data, "file_uri") else "" }
        }, done)
    }
}

/** line-height in dp (CSS line-height) */
fun TextView.lineH(dp: Float): TextView { val fm = paint.fontMetrics; setLineSpacing(Ui.dp(dp) - (fm.descent - fm.ascent), 1f); return this }
/** one line, "…" at the end */
fun TextView.ell(): TextView { maxLines = 1; isSingleLine = true; ellipsize = TextUtils.TruncateAt.END; return this }
fun TextView.maxLen(n: Int): TextView { filters = arrayOf(InputFilter.LengthFilter(n)); return this }
/** text size in dp (not scaled by the phone's font size, like the rest of the app) */
fun TextView.sizeDp(v: Float): TextView { setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, Ui.dp(v)); return this }

/** Small UI pieces of Profile.jsx */
object PUi {
    fun lu(inner: String, color: Int, size: Float, stroke: Float = 2f, fill: String = "none"): Drawable = Tf.lu(inner, color, size, stroke, fill)

    fun icon(ctx: Context, d: Drawable, sizeDp: Float): ImageView = ImageView(ctx).apply {
        setImageDrawable(d); scaleType = ImageView.ScaleType.FIT_CENTER
        layoutParams = LinearLayout.LayoutParams(Ui.dpi(sizeDp), Ui.dpi(sizeDp))
    }

    /** Title row of a card: small square icon, title and one thing on the right */
    fun secHead(ctx: Context, iconInner: String, title: String, right: View?): LinearLayout {
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; minimumHeight = Ui.dpi(44f) }
        row.addView(ImageView(ctx).apply { setImageDrawable(lu(iconInner, One.PRI, 20f)) }, LinearLayout.LayoutParams(Ui.dpi(20f), Ui.dpi(20f)).apply { rightMargin = Ui.dpi(8f) })
        row.addView(One.section(ctx, title), LinearLayout.LayoutParams(0, -2, 1f))
        if (right != null) row.addView(right)
        return row
    }

    /** "True Find" in plum and wine */
    fun wordmark(ctx: Context, size: Float): TextView {
        val s = android.text.SpannableString("True Find")
        s.setSpan(android.text.style.ForegroundColorSpan(PC.plum), 0, 4, 0)
        s.setSpan(android.text.style.ForegroundColorSpan(PC.find), 5, 9, 0)
        return Tf.t(ctx, s, size, PC.plum).apply { letterSpacing = -0.4f / size; includeFontPadding = false }
    }

    fun statusPill(ctx: Context, status: String): TextView {
        val (label, bg, fg) = when (status) {
            "approved" -> Triple("Approved", One.GREEN_BG, One.GREEN)
            "pending" -> Triple("Under review", One.AMBER_BG, One.AMBER)
            "rejected" -> Triple("Rejected", One.RED_BG, One.RED)
            else -> Triple("Not applied", One.TINT, One.SUB)
        }
        return Tf.t(ctx, label, 12f, fg).apply {
            gravity = Gravity.CENTER; background = Tf.box(bg, 999f); setPadding(Ui.dpi(10f), 0, Ui.dpi(10f), 0)
            minHeight = Ui.dpi(24f); maxLines = 1
            layoutParams = LinearLayout.LayoutParams(-2, Ui.dpi(24f))
        }
    }

    /** a light purple square with a purple line icon (the app's one icon square) */
    fun tile(ctx: Context, @Suppress("UNUSED_PARAMETER") color: Int, iconInner: String, size: Float = 42f): FrameLayout = FrameLayout(ctx).apply {
        background = One.soft((size * 0.32f).roundToInt().toFloat())
        addView(ImageView(ctx).apply { setImageDrawable(lu(iconInner, One.PRI, (size * 0.48f).roundToInt().toFloat(), 2.1f)) }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        layoutParams = LinearLayout.LayoutParams(Ui.dpi(size), Ui.dpi(size))
    }

    /** Btn: 48 high, a pill, bold 16 — primary / light / danger ([One.btnBg]) */
    fun btn(ctx: Context, label: String, kind: String = "primary", iconInner: String? = null, iconSize: Float = 18f, height: Float = 48f, onClick: () -> Unit): TfBtn {
        val fg = when (kind) { "light", "soft" -> One.DEEP; else -> Color.WHITE }
        return TfBtn(ctx, label, kind, iconInner?.let { lu(it, fg, iconSize) }, height).apply { setOnClickListener { onClick() } }
    }

    /** icon + text side by side in the middle of a wide button (the web's centred flex row with a gap) */
    fun iconText(ctx: Context, label: String, inner: String, sizeDp: Float, color: Int, iconDp: Float, gapDp: Float, bg: Drawable?, stroke: Float = 2f): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
        background = bg
        addView(ImageView(ctx).apply { setImageDrawable(lu(inner, color, iconDp, stroke)) }, LinearLayout.LayoutParams(Ui.dpi(iconDp), Ui.dpi(iconDp)).apply { rightMargin = Ui.dpi(gapDp) })
        addView(Tf.t(ctx, label, sizeDp, color), LinearLayout.LayoutParams(-2, -2))
    }

    /** a paragraph (regular weight) with its line height */
    fun para(ctx: Context, s: CharSequence, size: Float, color: Int, lh: Float, bold: Boolean = false): TextView = Tf.t(ctx, s, size, color, bold).lineH(lh)

    /** The bottom sheet of Profile.jsx: grabber, title (+ small line), round ✕, then [content]. Returns close(). */
    fun sheet(layer: TfLayer, title: String, sub: String?, content: View, onClose: () -> Unit = {}): () -> Unit {
        val ctx = layer.ctx
        val panel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = One.sheetBg()
            setPadding(Ui.dpi(One.SIDE), Ui.dpi(10f), Ui.dpi(One.SIDE), Ui.dpi(18f))
            isClickable = true
        }
        var close: () -> Unit = {}
        panel.addView(One.grabber(ctx), One.grabberLp())
        panel.addView(One.sheetHead(ctx, title, sub) { close() }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = Ui.dpi(14f) })
        panel.addView(content, LinearLayout.LayoutParams(-1, -2))
        close = layer.sheet(panel, One.SCRIM, 0.92f, 20f, { false }, onClose)
        return close
    }
}

/**
 * Confirm of Profile.jsx: centred box with Cancel / OK. [typeToConfirm] asks the member to
 * type a word first (DELETE). (Followers / Following had a black one until 23 Dec 2026: the same white box everywhere now.)
 * [onConfirm] gets this box: call [done] when the work ended, or [close].
 */
class PConfirm(private val layer: TfLayer, title: String, text: String, confirmLabel: String = "OK", danger: Boolean = false,
               typeToConfirm: String? = null, private val onConfirm: (PConfirm) -> Unit, onClosed: () -> Unit = {}) {
    private val ctx = layer.ctx
    private var busy = false
    private val ok: TfBtn
    private val cancel: TfBtn
    private var closer: () -> Unit = {}
    private var closed = false

    init {
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = One.dialogBg()
            setPadding(Ui.dpi(18f), Ui.dpi(22f), Ui.dpi(18f), Ui.dpi(18f))
        }
        card.addView(One.title(ctx, title, 20f).apply { gravity = Gravity.CENTER; maxLines = 3 })
        card.addView(PUi.para(ctx, text, 14.5f, One.SUB, 20f).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(-1, -2).apply { topMargin = Ui.dpi(8f); bottomMargin = Ui.dpi(18f) })
        var input: TfInput? = null
        if (!typeToConfirm.isNullOrEmpty()) {
            input = TfInput(ctx, "Type $typeToConfirm to confirm").apply { gravity = Gravity.CENTER; contentDescription = "Type $typeToConfirm to confirm" }
            card.addView(input, LinearLayout.LayoutParams(-1, Ui.dpi(48f)).apply { bottomMargin = Ui.dpi(12f) })
        }
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        cancel = TfBtn(ctx, "Cancel", "light").apply {
            setOnClickListener { if (!busy) close() }
        }
        ok = TfBtn(ctx, confirmLabel, if (danger) "danger" else "primary").apply {
            setOnClickListener { if (!busy && !off) { busy = true; refresh(); onConfirm(this@PConfirm) } }
        }
        row.addView(cancel, LinearLayout.LayoutParams(0, Ui.dpi(48f), 1f).apply { rightMargin = Ui.dpi(10f) })
        row.addView(ok, LinearLayout.LayoutParams(0, Ui.dpi(48f), 1f))
        card.addView(row)
        if (input != null) {
            ok.off = true
            input.onText = { t -> ok.off = t.trim().uppercase() != typeToConfirm }
        }
        closer = layer.dialog(card, One.SCRIM, 340f, 40f, { busy }) { closed = true; onClosed() }
    }
    private fun refresh() { ok.busy = busy; cancel.off = busy }
    /** the work ended (the box stays open) */
    fun done() { if (closed) return; busy = false; refresh() }
    fun close() { busy = false; closer() }
}

/**
 * A photo of the member cut to fill its box (object-fit: cover), round corners or round.
 * Private photos are signed first. "asset:" photos (test screens only) come from the app.
 */
@SuppressLint("ViewConstructor")
class PImg(ctx: Context, private val radiusDp: Float = 0f, private val round: Boolean = false,
           private val pastelAvatar: Bitmap? = null) : View(ctx) {
    private var bmp: Bitmap? = null
    private var want: List<String> = emptyList()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val r = RectF()
    var placeholder: Int = Color.TRANSPARENT
    /** what shows while there is no photo: "avatar" (the default avatar), "spin" (nothing — a loader sits on top) or "none" */
    var empty = "avatar"
    var onLoaded: ((Boolean) -> Unit)? = null
    /**
     * the shimmer while the photo is on its way (owner, 4 Dec 2026): soft lavender (#EDE9FE) with a light band
     * sliding left → right every 1.5 s, in the photo's own round shape — instead of a blank grey place
     */
    var shimmer = false

    fun set(raws: List<String>) {
        val list = raws.filter { it.isNotBlank() }.distinct()
        if (list == want && bmp != null) return
        want = list
        if (list.isEmpty()) { bmp = null; invalidate(); onLoaded?.invoke(false); return }
        // the photo is cut for the real size of the box: wait for it when not laid out yet
        if (width == 0 || height == 0) { waiting = true; return }
        fetch(list)
    }
    private var waiting = false
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        if (w > 0 && h > 0 && waiting && want.isNotEmpty()) { waiting = false; fetch(want) }
    }
    private fun fetch(list: List<String>) {
        val w = max(width, Ui.dpi(40f)); val h = max(height, Ui.dpi(40f))
        val a = list.firstOrNull { it.startsWith("asset:") }
        if (a != null) {
            bmp = if (MemberPortraits.bundled(a)) {
                pastelAvatar ?: TrueFindArt.portrait("", false, max(w, h).coerceIn(384, 768), false, a.removePrefix("asset:"))
            } else Tf.pic(context, a.removePrefix("asset:"))
            invalidate()
            onLoaded?.invoke(bmp != null)
            return
        }
        val hit = Photos.cachedCover(list, w, h)
        if (hit != null) { bmp = hit; invalidate(); onLoaded?.invoke(true); return }
        bmp = null; invalidate()
        Photos.loadCover(list, w, h) { b -> if (want == list) { bmp = b; invalidate(); onLoaded?.invoke(b != null) } }
    }
    val hasPhoto: Boolean get() = bmp != null
    /** the photo as drawn here (the hold-to-see-big photo starts with it while the whole photo loads) */
    val bitmap: Bitmap? get() = bmp
    private val photoBrush = app.truefind.android.PhotoBrush()
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        r.set(0f, 0f, w, h)
        val rad = if (round) min(w, h) / 2f else Ui.dp(radiusDp)
        if (shimmer && bmp == null && want.isNotEmpty()) {
            TfShimmer.paint(c, r, rad, p, android.os.SystemClock.uptimeMillis())
            if (!Lite.reducedMotion && isShown) postInvalidateOnAnimation()
            return
        }
        if (placeholder != Color.TRANSPARENT) { p.color = placeholder; c.drawRoundRect(r, rad, rad, p) }
        val b = bmp
        if (b != null && b === pastelAvatar) {
            // Render the same unclipped silhouette as the Home cards, not a circular photo crop.
            val k = min(w / b.width, h / b.height)
            val bw = b.width * k
            val bh = b.height * k
            r.set((w - bw) / 2f, (h - bh) / 2f, (w + bw) / 2f, (h + bh) / 2f)
            p.color = Color.WHITE
            c.drawBitmap(b, null, r, p)
        } else if (b != null) {
            val k = max(w / b.width, h / b.height)
            p.shader = photoBrush.crop(b, k, (w - b.width * k) / 2f, (h - b.height * k) / 2f)
            c.drawRoundRect(r, rad, rad, p); p.shader = null
        } else if (empty == "avatar") {
            val s = min(w, h)
            c.withSave { c.translate((w - s) / 2f, (h - s) / 2f); DefaultAvatar.draw(c, s); }
        }
    }
}

/** The full-screen photo viewer (dark, ✕ at the top, the photo, buttons at the bottom). */
object PViewer {
    class Action(val label: String, val iconInner: String, val danger: Boolean, val onClick: () -> Unit)

    fun open(layer: TfLayer, raws: List<String>, title: String, actions: List<Action>, onClosed: () -> Unit = {}): () -> Unit {
        val ctx = layer.ctx
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(Color.argb(240, 8, 17, 37)); contentDescription = title }
        var close: () -> Unit = {}
        val top = FrameLayout(ctx).apply { setPadding(Ui.dpi(12f), Ui.dpi(52f), Ui.dpi(12f), 0) }
        val x = FrameLayout(ctx).apply {
            background = Tf.circle(Color.argb(36, 255, 255, 255)); contentDescription = "Close photo"
            addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(Lu.X, Color.WHITE, 22f)) }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
            setOnClickListener { close() }
            Ui.pressable(this, .97f)
        }
        top.addView(x, FrameLayout.LayoutParams(Ui.dpi(40f), Ui.dpi(40f), Gravity.END))
        box.addView(top)
        val mid = FrameLayout(ctx).apply { setPadding(Ui.dpi(12f), Ui.dpi(12f), Ui.dpi(12f), Ui.dpi(12f)) }
        val img = FitPic(ctx)
        val spin = TfLoader(ctx, 18f, Color.WHITE)
        mid.addView(img, FrameLayout.LayoutParams(-1, -1))
        mid.addView(spin, FrameLayout.LayoutParams(Ui.dpi(18f), Ui.dpi(18f), Gravity.CENTER))
        box.addView(mid, LinearLayout.LayoutParams(-1, 0, 1f))
        if (actions.isNotEmpty()) {
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(Ui.dpi(16f), Ui.dpi(8f), Ui.dpi(16f), Ui.dpi(16f)); isClickable = true }
            actions.forEachIndexed { i, a ->
                val fg = if (a.danger) Ui.c("#FCA5A5") else Color.WHITE
                val b = PUi.iconText(ctx, a.label, a.iconInner, 14f, fg, 17f, 7f, Tf.box(if (a.danger) Color.argb(46, 220, 38, 38) else Color.argb(31, 255, 255, 255), 999f)).apply {
                    setOnClickListener { a.onClick() }
                    Ui.pressable(this, .97f)
                }
                row.addView(b, LinearLayout.LayoutParams(0, Ui.dpi(46f), 1f).apply { if (i > 0) leftMargin = Ui.dpi(10f) })
            }
            box.addView(row)
        }
        box.setOnClickListener { close() }
        img.onPhotoTap = { /* the photo itself does not close the viewer */ }
        val list = raws.filter { it.isNotBlank() }
        val a = list.firstOrNull { it.startsWith("asset:") }
        if (a != null) { img.bitmap = Tf.pic(ctx, a.removePrefix("asset:")); spin.visibility = View.GONE }
        else if (list.isNotEmpty()) {
            val side = max(ctx.resources.displayMetrics.widthPixels, ctx.resources.displayMetrics.heightPixels)
            loadFirst(list, side) { b -> img.bitmap = b; if (b != null) spin.visibility = View.GONE }
        }
        close = layer.fade(box, 30f, { false }, onClosed)
        return close
    }
    private fun loadFirst(list: List<String>, side: Int, done: (Bitmap?) -> Unit) {
        if (list.isEmpty()) { done(null); return }
        Photos.loadFull(list[0], side) { b -> if (b != null || list.size == 1) done(b) else loadFirst(list.drop(1), side, done) }
    }

    /** the photo as it is (object-fit: contain) with round 12 corners */
    private class FitPic(ctx: Context) : View(ctx) {
        var bitmap: Bitmap? = null
            set(v) { field = v; invalidate() }
        var onPhotoTap: (() -> Unit)? = null
        private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val r = RectF()
        private var shown = RectF()
        override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
            // a tap on the photo stays; around it closes (the box under it gets it)
            return shown.contains(e.x, e.y) && bitmap != null
        }
        private val photoBrush = app.truefind.android.PhotoBrush()
        override fun onDraw(c: Canvas) {
            val b = bitmap ?: return
            val k = min(width.toFloat() / b.width, height.toFloat() / b.height)
            val w = b.width * k; val h = b.height * k
            val l = (width - w) / 2f; val t = (height - h) / 2f
            shown.set(l, t, l + w, t + h)
            r.set(shown)
            p.shader = photoBrush.crop(b, k, l, t)
            c.drawRoundRect(r, Ui.dp(12f), Ui.dp(12f), p); p.shader = null
        }
    }
}

/**
 * A row whose first child (a text) gets what is left after the others (icons), like a flex
 * row where the text may shrink and the badge never does. Children are centred vertically.
 */
class ShrinkRow(ctx: Context, private val gapPx: Int) : android.view.ViewGroup(ctx) {
    override fun onMeasure(ws: Int, hs: Int) {
        val maxW = if (MeasureSpec.getMode(ws) == MeasureSpec.UNSPECIFIED) Int.MAX_VALUE / 2 else MeasureSpec.getSize(ws)
        var fixed = 0; var h = 0; var n = 0
        for (i in 1 until childCount) {
            val c = getChildAt(i); if (c.isGone) continue
            val lp = c.layoutParams
            c.measure(spec(lp.width), spec(lp.height))
            fixed += c.measuredWidth; n++; h = max(h, c.measuredHeight)
        }
        var w = fixed + n * gapPx
        if (isNotEmpty()) {
            val t = getChildAt(0)
            if (t.visibility != GONE) {
                t.measure(MeasureSpec.makeMeasureSpec(max(0, maxW - w), MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
                w += t.measuredWidth; h = max(h, t.measuredHeight)
            } else w -= if (n > 0) gapPx else 0
        }
        val lpH = layoutParams?.height ?: -2
        val outH = if (lpH > 0) lpH else h
        setMeasuredDimension(if (MeasureSpec.getMode(ws) == MeasureSpec.EXACTLY) MeasureSpec.getSize(ws) else min(w, maxW), outH)
    }
    private fun spec(v: Int) = if (v > 0) MeasureSpec.makeMeasureSpec(v, MeasureSpec.EXACTLY) else MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        var x = 0; val h = b - t
        for (i in 0 until childCount) {
            val c = getChildAt(i); if (c.isGone) continue
            val y = (h - c.measuredHeight) / 2
            c.layout(x, y, x + c.measuredWidth, y + c.measuredHeight)
            x += c.measuredWidth + gapPx
        }
    }
}
