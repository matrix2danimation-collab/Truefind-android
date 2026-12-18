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

/** Fit the whole frame above the call controls; keep the original UI as a decoder fallback. */
internal class VoiceRingArt(ctx: Context, private val top: View, private val center: View, showHeader: Boolean = true) :
    FrameLayout(ctx), TextureView.SurfaceTextureListener {
    private val callerClip = if (showHeader) 0 else
        resources.getIdentifier("voice_ring_caller_2k", "raw", ctx.packageName)
    private val movie = TextureView(ctx)
    private var player: MediaPlayer? = null
    private var visibleOnScreen = false

    private val title = CallKit.t(ctx, "", 28f, Ui.c("#301A49"), 800)
    private val detail = CallKit.t(ctx, "", 15f, Ui.c("#523568"), 600)

    fun caption(name: CharSequence, info: CharSequence) {
        title.text = name
        detail.text = info
    }

    init {
        setBackgroundColor(Ui.c("#E8C6F4"))
        visibility = GONE
        movie.surfaceTextureListener = this
        movie.alpha = 0f
        addView(movie, LayoutParams(1, 1, Gravity.CENTER))
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(Ui.dpi(14f), Ui.dpi(22f), Ui.dpi(14f), 0)
        }
        header.addView(CallKit.t(ctx, "True Find", 17f, Ui.c("#632BB9"), 800))
        title.maxLines = 1
        title.ellipsize = android.text.TextUtils.TruncateAt.END
        header.addView(title, Tf.ll(t = 9f))
        header.addView(detail, Tf.ll(t = 4f))
        if (showHeader) addView(header, LayoutParams(-1, -2))
    }

    fun show(enabled: Boolean) {
        val original = if (!enabled) VISIBLE else GONE
        top.visibility = original
        center.visibility = original
        visibility = if (enabled) VISIBLE else GONE
        if (!enabled) releasePlayer()
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        val h = MeasureSpec.getSize(heightSpec)
        // The centered portrait video must never be larger than its available viewport.
        val frameW = if (callerClip != 0) 1440.0 else 9.0
        val frameH = if (callerClip != 0) 2562.0 else 16.0
        val fit = minOf(w / frameW, h / frameH)
        movie.layoutParams.width = (frameW * fit).toInt().coerceIn(0, w)
        movie.layoutParams.height = (frameH * fit).toInt().coerceIn(0, h)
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
            requireNotNull(resources.openRawResourceFd(if (callerClip != 0) callerClip else R.raw.voice_ring)).use {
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
