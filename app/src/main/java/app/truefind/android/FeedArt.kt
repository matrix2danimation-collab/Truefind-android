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

    fun indexOf(face: String): Int =
        names.indexOf(TrueFindArt.canonical(face.substringAfterLast('/').substringBeforeLast('.')) ?: "")
    fun face(i: Int): Bitmap? = faces.getOrNull(i)

    @Synchronized fun warm(app: Context, ready: () -> Unit) {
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
