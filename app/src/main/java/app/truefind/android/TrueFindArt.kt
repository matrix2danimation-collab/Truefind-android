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
    fun init(ctx: Context) { assets = ctx.applicationContext.assets }
    private val sources = object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val portraits = object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    fun portrait(id: String, girl: Boolean, size: Int, round: Boolean, asset: String = face(girl, id)): Bitmap? {
        if (!::assets.isInitialized || size < 1) return null
        val key = "$asset/$size/$round"
        portraits.get(key)?.let { return it }
        val source = sources.get(asset) ?: runCatching {
            assets.open(asset).use { BitmapFactory.decodeStream(it) }?.also { sources.put(asset, it) }
        }.getOrNull() ?: return null
        val scaled = Bitmap.createScaledBitmap(source, size, size, true)
        // Photos.circle owns and recycles its input. Never give it the shared source bitmap.
        if (round && scaled === source) return Photos.circle(source.copy(Bitmap.Config.ARGB_8888, false) ?: return null).also { portraits.put(key, it) }
        return (if (round) Photos.circle(scaled) else scaled).also { portraits.put(key, it) }
    }

    /** Decode thumbnails off the UI thread. Reusing compressed originals keeps uploads sharp. */
    fun thumbnail(ctx: Context, name: String): Bitmap? = runCatching {
        ctx.assets.open(path(name)).use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 2 })
        }
    }.getOrNull()
}
