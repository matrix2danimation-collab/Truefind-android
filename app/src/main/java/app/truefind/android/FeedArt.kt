package app.truefind.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.util.concurrent.Executors

/**
 * Explore's pictures (owner, 28 Dec 2026): the twelve faces of the first page on their soft shapes, big and sharp
 * (assets/explore), read once away from the screen's thread.
 */
internal object FeedArt {
    /** the shadow's room round a face, as a part of the face's size */
    const val PAD = 26f / 400f
    private val names = listOf("Sneha", "Nisha", "Arjun", "Kavya", "Ankit", "Priya", "Ishita", "Meera", "Aarav", "Kabir", "Rohan", "Aman")
    private val faces = arrayOfNulls<Bitmap>(12)
    private val pool = Executors.newSingleThreadExecutor { r -> Thread(r, "explore-art").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 } }
    private var asked = false

    // members' own avatars ([AvatarMake]): the places after the twelve, each drawn once when it is first asked for
    private val made = ArrayList<String>()
    private val madePics = android.util.LruCache<Int, Bitmap>(16)
    private val asking = HashSet<Int>()
    private var redraw: (() -> Unit)? = null

    fun indexOf(face: String): Int {
        val name = TrueFindArt.canonical(face.substringAfterLast('/').substringBeforeLast('.')) ?: return -1
        if (AvatarMake.ok(name)) return 12 + (made.indexOf(name).takeIf { it >= 0 } ?: made.size.also { made.add(name) })
        return names.indexOf(name)
    }
    fun face(i: Int): Bitmap? {
        if (i < 12) return faces.getOrNull(i)
        madePics.get(i)?.let { return it }
        val code = made.getOrNull(i - 12) ?: return null
        if (asking.add(i)) Api.async({ try { Friend.made(code, 400, 26) } catch (e: Throwable) { null } }) { b -> asking.remove(i); if (b != null) { madePics.put(i, b); redraw?.invoke() } }
        return null
    }

    @Synchronized fun warm(app: Context, ready: () -> Unit) {
        redraw = ready
        if (asked) return
        asked = true
        pool.execute {
            for (i in faces.indices) {
                faces[i] = try { app.assets.open("explore/face$i.webp").use { BitmapFactory.decodeStream(it) } } catch (e: Throwable) { null }
                faces[i]?.prepareToDraw()
            }
            ready()
        }
    }
}
