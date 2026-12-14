package app.truefind.android

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.graphics.withSave
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Shader

/** Move the view's unit gradient instead of allocating another shader for each frame. */
internal class GradientBrush(private val shader: Shader) {
    private val matrix = Matrix()
    private val values = floatArrayOf(1f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 1f)
    fun line(x: Float, y: Float, endX: Float, endY: Float) = transform(x, y, endX - x, endY - y)
    fun circle(x: Float, y: Float, radius: Float) = transform(x, y, radius, 0f)

    private fun transform(x: Float, y: Float, dx: Float, dy: Float): Shader {
        if (values[0] == dx && values[3] == dy && values[2] == x && values[5] == y) return shader
        values[0] = dx
        values[1] = -dy
        values[2] = x
        values[3] = dy
        values[4] = dx
        values[5] = y
        matrix.setValues(values)
        shader.setLocalMatrix(matrix)
        return shader
    }
}

internal class PhotoBrush {
    private val matrix = Matrix()
    private var source: Bitmap? = null
    private var shader: BitmapShader? = null
    fun crop(bitmap: Bitmap, scale: Float, x: Float, y: Float): Shader {
        if (source !== bitmap) {
            shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            source = bitmap
        }
        matrix.setScale(scale, scale)
        matrix.postTranslate(x, y)
        return checkNotNull(shader).apply { setLocalMatrix(matrix) }
    }
}

/** Preserve the enclosing view receiver for width, height and drawing helpers. */
internal inline fun Canvas.withSavedCanvas(block: () -> Unit) {
    withSave { block() }
}
