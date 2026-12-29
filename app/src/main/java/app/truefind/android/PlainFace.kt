package app.truefind.android

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.View
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Only the character, no circle and no colour behind it (owner, 24 Dec 2026: "गोल सर्कल नहीं दिखाना, केवल अवतार्स"): Reconnect's
 * list and the chat's top. Always the avatar, as on Home and Explore — the one they chose, else the one the app gives them.
 * Each of the 12 is cut out once, off the main thread, and shared.
 */
@SuppressLint("ViewConstructor")
class PlainFace(ctx: Context) : View(ctx) {
    companion object {
        private val made = ConcurrentHashMap<String, Bitmap>()
        private val work = Executors.newSingleThreadExecutor { r -> Thread(r, "plain-faces").apply { isDaemon = true } }
        private val main = Handler(Looper.getMainLooper())

        /** "Kavya" … for this person: their own avatar when the picture is one, else the app's face for their id */
        fun nameFor(photo: String, girl: Boolean, id: String): String {
            val path = if (MemberPortraits.bundled(photo)) MemberPortraits.artwork(photo) else TrueFindArt.face(girl, id)
            return path.substringAfterLast('/').substringBeforeLast('.')
        }

        private fun cut(ctx: Context, name: String): Bitmap? = made[name] ?: runCatching {
            if (AvatarMake.ok(name)) return AvatarMake.trimmed(name)?.also { made[name] = it }
            val b = ctx.assets.open(TrueFindArt.sourcePath(TrueFindArt.path(name))).use { BitmapFactory.decodeStream(it) }
            val w = b.width; val h = b.height
            val px = IntArray(w * h)
            b.getPixels(px, 0, w, 0, 0, w, h); b.recycle()
            val out = AvatarPresentation.tintBackground(px, w, h, 0)
            // the picture's empty edges go, so every character fills its place
            var l = w; var t = h; var r = -1; var d = -1
            for (y in 0 until h) for (x in 0 until w) if ((out[y * w + x] ushr 24) != 0) {
                if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > d) d = y
            }
            if (r < l || d < t) return null
            Bitmap.createBitmap(out, t * w + l, w, r - l + 1, d - t + 1, Bitmap.Config.ARGB_8888).also { made[name] = it }
        }.getOrNull()
    }

    private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dst = RectF()
    private var name = ""
    private var bmp: Bitmap? = null

    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }

    fun set(photo: String, girl: Boolean, id: String) {
        if (id.isEmpty() && photo.isEmpty()) { name = ""; bmp = null; invalidate(); return }
        val n = nameFor(photo, girl, id)
        if (n == name && bmp != null) return
        name = n; bmp = made[n]; invalidate()
        if (bmp == null) {
            val app = context.applicationContext
            work.execute { val b = cut(app, n); main.post { if (name == n && b != null) { bmp = b; invalidate() } } }
        }
    }

    override fun onDraw(c: Canvas) {
        val b = bmp ?: return
        val k = minOf(width.toFloat() / b.width, height.toFloat() / b.height)
        val w = b.width * k; val h = b.height * k
        dst.set((width - w) / 2f, height - h, (width + w) / 2f, height.toFloat())
        c.drawBitmap(b, null, dst, p)
    }
}
