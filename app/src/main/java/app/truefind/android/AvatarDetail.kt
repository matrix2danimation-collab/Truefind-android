package app.truefind.android

/** Mild sRGB unsharp mask. Read the original grid, preserving coordinates and alpha.
 * Separable Gaussian (sigma 1.1 px), strength 0.65. Never filter an already scaled portrait. */
internal object AvatarDetail {
    fun apply(pixels: IntArray, width: Int, height: Int) {
        require(width > 0 && height > 0 && width * height == pixels.size)
        val rows = IntArray(pixels.size)
        for (shift in 0..16 step 8) {
            for (y in 0 until height) {
                val start = y * width
                val end = start + width - 1
                for (i in start..end) {
                    var sum = 0
                    for (k in -3..3) {
                        val sample = pixels[(i+k).coerceIn(start,end)] ushr shift and 255
                        sum += sample * weights[k+3]
                    }
                    rows[i] = sum
                }
            }
            for (y in 0 until height) {
                for (x in 0 until width) {
                    val i = y * width + x
                    var sum = 0
                    for (k in -3..3) sum += rows[(y+k).coerceIn(0,height-1)*width+x] * weights[k+3]
                    val original = pixels[i] ushr shift and 255
                    val diff = (original * 65536 - sum) * 13
                    val change = (diff + if (diff >= 0) 655360 else -655360) / 1310720
                    val channel = (original + change).coerceIn(0,255)
                    pixels[i] = (pixels[i] and (255 shl shift).inv()) or (channel shl shift)
                }
            }
        }
    }
    private val weights = intArrayOf(2,18,61,94,61,18,2)
}
