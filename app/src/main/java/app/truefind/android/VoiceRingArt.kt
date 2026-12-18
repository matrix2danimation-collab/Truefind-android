package app.truefind.android

import android.content.Context
import android.graphics.SurfaceTexture
import android.media.MediaPlayer
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout

/** Only the artwork slot changes. The original portrait remains available if decoding fails. */
internal class VoiceRingArt(ctx: Context, private val portrait: View) :
    FrameLayout(ctx), TextureView.SurfaceTextureListener {
    private val movie = TextureView(ctx)
    private var player: MediaPlayer? = null
    private var visibleOnScreen = false

    init {
        visibility = GONE
        movie.surfaceTextureListener = this
        movie.alpha = 0f
        addView(movie, LayoutParams(1, 1, Gravity.CENTER))
    }

    fun show(enabled: Boolean) {
        portrait.visibility = if (enabled) GONE else VISIBLE
        visibility = if (enabled) VISIBLE else GONE
        if (!enabled) releasePlayer()
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        val h = MeasureSpec.getSize(heightSpec)
        val fit = minOf(w / 9f, h / 16f)
        movie.layoutParams.width = (9 * fit).toInt()
        movie.layoutParams.height = (16 * fit).toInt()
        super.onMeasure(widthSpec, heightSpec)
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        visibleOnScreen = isVisible
        if (isVisible) startIfReady() else releasePlayer()
    }

    private fun startIfReady() {
        if (!visibleOnScreen || visibility != VISIBLE || player != null) return
        val texture = movie.surfaceTexture ?: return
        try {
            val mp = MediaPlayer()
            player = mp
            val surface = Surface(texture)
            try { mp.setSurface(surface) } finally { surface.release() }
            requireNotNull(resources.openRawResourceFd(R.raw.voice_ring)).use {
                mp.setDataSource(it.fileDescriptor, it.startOffset, it.length)
            }
            mp.setVolume(0f, 0f)
            mp.isLooping = true
            mp.setOnErrorListener { source, _, _ ->
                if (player === source) show(false)
                true
            }
            mp.setOnPreparedListener { source ->
                if (player === source) {
                    try { source.start() } catch (_: IllegalStateException) { show(false) }
                }
            }
            mp.prepareAsync()
        } catch (_: Exception) {
            show(false)
        }
    }

    private fun releasePlayer() {
        val old = player
        player = null
        old?.release()
        movie.alpha = 0f
    }

    override fun onDetachedFromWindow() {
        visibleOnScreen = false
        releasePlayer()
        super.onDetachedFromWindow()
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) = startIfReady()
    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) = Unit
    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) {
        if (player != null && movie.alpha != 1f) movie.alpha = 1f
    }
    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
        releasePlayer()
        return true
    }
}

internal fun LinearLayout.addVoiceRingArt(portrait: View): VoiceRingArt {
    val art = VoiceRingArt(context, portrait)
    addView(art, LinearLayout.LayoutParams(-1, 0, 1f).apply {
        topMargin = Ui.dpi(6f)
        bottomMargin = Ui.dpi(6f)
    })
    return art
}
