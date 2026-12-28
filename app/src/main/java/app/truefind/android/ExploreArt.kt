package app.truefind.android

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

/**
 * Explore's pictures (owner, 28 Dec 2026, his pick "I · Welcome + Chamak"): the twelve faces on their soft shapes, big and sharp
 * with their shadow in them (assets/explore), and the background — the first page's lavender and mint with slanting light and
 * fine glitter — painted ONCE for the page's size, away from the screen's thread. In a frame only a few stars twinkle.
 */
internal object ExploreArt {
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

    @Volatile private var back: Bitmap? = null
    @Volatile private var wanted = 0L
    private val pBack = Paint(Paint.FILTER_BITMAP_FLAG)
    private val pPlain = Paint()
    private val pStar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = -1 }

    private fun run(h: Float, w: Float): LinearGradient {
        // the design's 165° line through the middle
        val a = 165.0 * PI / 180; val dx = sin(a).toFloat(); val dy = -kotlin.math.cos(a).toFloat()
        val half = (kotlin.math.abs(w * dx) + kotlin.math.abs(h * dy)) / 2f
        return LinearGradient(w / 2 - dx * half, h / 2 - dy * half, w / 2 + dx * half, h / 2 + dy * half,
            intArrayOf(Ui.c("#C9B8FF"), Ui.c("#C6E6DE"), Ui.c("#BDB3FF")), floatArrayOf(0f, 0.52f, 1f), Shader.TileMode.CLAMP)
    }

    fun back(w: Int, h: Int, ready: () -> Unit) {
        val key = w.toLong() shl 32 or h.toLong()
        if (wanted == key) return
        wanted = key
        pPlain.shader = run(h.toFloat(), w.toFloat())
        pool.execute {
            if (wanted != key) return@execute
            val b = try { paint(w, h) } catch (e: Throwable) { null } ?: return@execute
            b.prepareToDraw()
            if (wanted == key) { back = b; ready() }
        }
    }

    private fun paint(w: Int, h: Int): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint(Paint.DITHER_FLAG).apply { shader = run(h.toFloat(), w.toFloat()) })
        val kx = w / 390f; val ky = h / 660f
        var seed = 51L
        fun rnd(): Float { seed = seed * 16807L % 2147483647L; return seed / 2147483647f }
        val beams = arrayOf(-60f to 74f, 60f to 30f, 150f to 92f, 300f to 40f, 390f to 84f, 520f to 60f)
        val light = Paint(Paint.ANTI_ALIAS_FLAG); val dust = Paint(Paint.ANTI_ALIAS_FLAG)
        beams.forEachIndexed { k, (x, bw) ->
            val o = if (k % 2 == 1) 1f else 0.55f
            light.shader = LinearGradient(0f, 0f, 0f, h.toFloat(), Ui.ca("#ffffff", 0.34f * o), Ui.ca("#ffffff", 0.05f * o), Shader.TileMode.CLAMP)
            c.drawPath(Path().apply {
                moveTo((x + 250f) * kx, 0f); lineTo((x + 250f + bw) * kx, 0f); lineTo((x + bw - 130f) * kx, h.toFloat()); lineTo((x - 130f) * kx, h.toFloat()); close()
            }, light)
            var n = 0
            while (n < bw * 2.6f) {
                val yy = rnd().pow(1.5f) * 660f
                val px = x + 250f + rnd() * bw - 380f * (yy + 10f) / 670f
                val r = 0.35f + rnd() * 0.85f
                dust.color = Ui.ca("#ffffff", 0.35f + rnd() * 0.6f)
                c.drawCircle(px * kx, yy * ky, r * kx, dust)
                n++
            }
        }
        return b
    }

    /** the stars' places on the panel (in his picture's units: 390 × 660) and their size */
    private val stars = floatArrayOf(36f, 36f, 9f, 196f, 96f, 7f, 362f, 196f, 8f, 24f, 300f, 6f, 210f, 318f, 9f, 372f, 352f, 6f, 36f, 456f, 8f, 214f, 470f, 6f, 350f, 560f, 9f, 180f, 604f, 6f)
    private val star = Path().apply { moveTo(0f, -1f); quadTo(0f, 0f, 1f, 0f); quadTo(0f, 0f, 0f, 1f); quadTo(0f, 0f, -1f, 0f); quadTo(0f, 0f, 0f, -1f); close() }

    fun draw(c: Canvas, w: Int, h: Int, now: Long, u: Float, left: Float) {
        val b = back
        if (b != null && b.width == w && b.height == h) c.drawBitmap(b, 0f, 0f, pBack)
        else c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), pPlain)
        val t = now % 600_000L / 1000f
        for (k in 0 until stars.size / 3) {
            val q = 0.55f + 0.45f * sin(t * 2.1f + k * 1.7f)
            val s = stars[k * 3 + 2] * u * (0.6f + 0.5f * q)
            pStar.alpha = ((0.25f + 0.75f * q) * 255).toInt().coerceIn(0, 255)
            val save = c.save()
            c.translate(left + stars[k * 3] * u, stars[k * 3 + 1] * h / 660f)
            c.scale(s, s)
            c.drawPath(star, pStar)
            c.restoreToCount(save)
        }
    }
}
