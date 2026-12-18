package app.truefind.android

import kotlin.math.roundToInt

/** Display-only framing for the approved, immutable avatar PNGs. Never used on member photos. */
internal object AvatarPresentation {
    private val colors = mapOf(
        "Ankit" to 0xFFE5DDFB.toInt(), "Aarav" to 0xFFDCECFB.toInt(),
        "Kabir" to 0xFFE0F3E9.toInt(), "Rohan" to 0xFFEAE8ED.toInt(),
        "Arjun" to 0xFFFFE7D9.toInt(), "Aman" to 0xFFFFF1CC.toInt(),
        "Sneha" to 0xFFF9DFEA.toInt(), "Priya" to 0xFFFFEFCF.toInt(),
        "Nisha" to 0xFFE6E1FB.toInt(), "Ishita" to 0xFFD8F3EE.toInt(),
        "Kavya" to 0xFFD8F3E3.toInt(), "Meera" to 0xFFF5DCE8.toInt()
    )
    // Face centre, measured from the original 362px portraits. This keeps asymmetric hairstyles
    // from pushing the eyes off-centre when the image is displayed in a circle.
    private val centers = mapOf("Ankit" to 207, "Aarav" to 186, "Kabir" to 171,
        "Rohan" to 166, "Arjun" to 171, "Aman" to 166, "Sneha" to 219,
        "Priya" to 184, "Nisha" to 183, "Ishita" to 170, "Kavya" to 211, "Meera" to 193)

    fun color(name: String): Int = colors.getValue(name)
    data class Frame(val pixels: IntArray, val side: Int)

    /** Replace only edge-connected neutral white pixels; preserve all enclosed character detail. */
    fun tintBackground(pixels: IntArray, width: Int, height: Int, tint: Int): IntArray {
        require(width > 0 && height > 0 && pixels.size == width * height)
        val out = pixels.copyOf()
        val queue = IntArray(pixels.size)
        val seen = BooleanArray(pixels.size)
        var head = 0
        var tail = 0
        fun enqueue(i: Int) {
            if (seen[i]) return
            seen[i] = true
            val c = pixels[i]
            val r = (c ushr 16) and 255
            val g = (c ushr 8) and 255
            val b = c and 255
            val low = minOf(r, g, b)
            if ((c ushr 24) >= 250 && low >= 230 && maxOf(r, g, b) - low <= 18) {
                queue[tail++] = i
            }
        }
        for (x in 0 until width) enqueue(x)
        for (y in 0 until height) {
            enqueue(y * width)
            enqueue(y * width + width - 1)
        }
        while (head < tail) {
            val i = queue[head++]
            out[i] = tint
            val x = i % width
            val y = i / width
            if (x > 0) enqueue(i - 1)
            if (x + 1 < width) enqueue(i + 1)
            if (y > 0) enqueue(i - width)
            if (y + 1 < height) enqueue(i + width)
        }
        return out
    }

    /** 22% closer, retaining the top of the hair and a little shoulder. No intermediate upscaling. */
    fun frame(name: String, pixels: IntArray, width: Int, height: Int): Frame {
        val colored = tintBackground(pixels, width, height, color(name))
        val side = (minOf(width, height) * .82f).roundToInt().coerceAtLeast(1)
        val center = (centers.getValue(name) * width / 362f).roundToInt()
        val left = (center - side / 2).coerceIn(0, width - side)
        val cropped = IntArray(side * side)
        for (y in 0 until side) {
            val start = y * width + left
            colored.copyInto(cropped, y * side, start, start + side)
        }
        return Frame(cropped, side)
    }
}
