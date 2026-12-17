package app.truefind.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache

/** Only packaged illustrations are resolved here. Member photos still use the signed photo loader. */
object TrueFindArt {
    val men = listOf("Ankit", "Aarav", "Rohan", "Kabir", "Vivek", "Aman", "Arjun", "Gurpreet", "Sahil", "Dev")
    val women = listOf("Sneha", "Priya", "Nisha", "Ishita", "Kavya", "Meera", "Neha", "Aditi", "Simran", "Riya")
    val people = men + women
    fun selected(name: String?) = name?.takeIf { it in people }?.let { path(it) }
    fun path(name: String) = "truefind/avatars/$name.jpg"
    fun face(girl: Boolean, id: String): String {
        val group = if (girl) women else men
        return path(group[(HomeRules.hash(id) % group.size).toInt()])
    }

    // Preserve server ids and the original numeric values used for the first three podium places.
    val rings = listOf("Gold", "Silver", "Bronze", "Crystal", "Platinum", "Titanium", "Master", "Legendary", "Emerald", "Ruby", "Aurora")
    val ringIds = rings.map { "pr_" + it.lowercase() }
    fun ring(tier: Int) = "truefind/rings/${rings.getOrElse(tier) { "Bronze" }}.webp"

    private lateinit var assets: android.content.res.AssetManager
    private val tints = HashMap<Int, Int>()
    /**
     * A very light colour of a ring (owner, 16 Dec 2026: "जिस जैसी टेम्पलेट होगी वैसे ही बैकग्राउंड वाला लाइट कलर"): the
     * average colour of the ring's own picture (its band, not the clear middle), mixed mostly with white. Every ring —
     * Gold, Silver, Crystal, Platinum, Emerald … — gets its own, read once.
     */
    fun ringTint(tier: Int): Int {
        tints[tier]?.let { return it }
        var out = 0xFFFFF3E8.toInt()
        try {
            if (::assets.isInitialized) {
                val o = BitmapFactory.Options().apply { inSampleSize = 4 }
                val b = assets.open(ring(tier)).use { BitmapFactory.decodeStream(it, null, o) }
                if (b != null) {
                    val w = b.width; val h = b.height; val cx = w / 2f; val cy = h / 2f; val R = minOf(w, h) / 2f
                    var r = 0L; var g = 0L; var bl = 0L; var n = 0L
                    for (y in 0 until h) for (x in 0 until w) {
                        val d = Math.hypot((x - cx).toDouble(), (y - cy).toDouble()) / R
                        if (d < .80 || d > 1.0) continue
                        val c = b.getPixel(x, y)
                        if ((c ushr 24) < 200) continue
                        r += (c shr 16) and 255; g += (c shr 8) and 255; bl += c and 255; n++
                    }
                    if (n > 0) {
                        val avg = android.graphics.Color.rgb((r / n).toInt(), (g / n).toInt(), (bl / n).toInt())
                        out = androidx.core.graphics.ColorUtils.blendARGB(android.graphics.Color.WHITE, avg, .20f)
                    }
                }
            }
        } catch (_: Throwable) {}
        tints[tier] = out
        return out
    }
    fun init(ctx: Context) {
        if (::assets.isInitialized) return
        assets = ctx.applicationContext.assets
        kotlin.concurrent.thread(name = "avatar-detail", isDaemon = true) {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
            for (path in bundledPaths) originalDetail(path)
        }
    }
    private val sources = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val portraits = object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    // All consumers share one restored source. Do not recycle the returned bitmap.
    private val bundledPaths = people.map { path(it) }.toSet()
    // Keep the public .jpg identifiers stable for saved profiles and older clients.
    private val approved = listOf("Sneha", "Ankit", "Simran", "Dev").associate {
        path(it) to "truefind/portraits/$it.webp"
    }
    fun sourcePath(asset: String) = approved[asset] ?: asset

    fun originalDetail(path: String): Bitmap? {
        if (path !in bundledPaths || !::assets.isInitialized) return null
        sources.get(path)?.let { return it }
        return runCatching {
            val src = assets.open(sourcePath(path)).use { BitmapFactory.decodeStream(it, null,
                BitmapFactory.Options().apply { inMutable = true; inPreferredConfig = Bitmap.Config.ARGB_8888 })
            } ?: return null
            if (path in approved) {
                sources.put(path, src)
                return src
            }
            val w = src.width
            val h = src.height
            val pixels = IntArray(w*h)
            src.getPixels(pixels,0,w,0,0,w,h)
            AvatarDetail.apply(pixels,w,h)
            src.setPixels(pixels,0,w,0,0,w,h)
            sources.put(path,src)
            src
        }.getOrNull()
    }

    fun portrait(id: String, girl: Boolean, size: Int, round: Boolean, asset: String = face(girl, id)): Bitmap? {
        if (!::assets.isInitialized || size < 1) return null
        val key = "$asset/$size/$round"
        portraits.get(key)?.let { return it }
        val source = originalDetail(asset) ?: sources.get(asset) ?: runCatching {
            assets.open(sourcePath(asset)).use { BitmapFactory.decodeStream(it) }?.also { sources.put(asset, it) }
        }.getOrNull() ?: return null
        val scaled = Bitmap.createScaledBitmap(source, size, size, true)
        // Photos.circle owns and recycles its input. Never give it the shared source bitmap.
        if (round && scaled === source) return Photos.circle(source.copy(Bitmap.Config.ARGB_8888, false) ?: return null).also { portraits.put(key, it) }
        return (if (round) Photos.circle(scaled) else scaled).also { portraits.put(key, it) }
    }

    /** Decode thumbnails off the UI thread. Reusing compressed originals keeps uploads sharp. */
    fun thumbnail(ctx: Context, name: String): Bitmap? = runCatching {
        originalDetail(path(name))?.copy(Bitmap.Config.ARGB_8888, false) ?: ctx.assets.open(sourcePath(path(name))).use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 1; inPreferredConfig = Bitmap.Config.ARGB_8888 })
        }
    }.getOrNull()
}
