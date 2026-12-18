package app.truefind.android

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.os.Handler
import android.os.HandlerThread
import android.view.Gravity
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.widget.FrameLayout

/** One full-viewport caller backdrop. The action is a separate foreground sibling. */
internal class CallerMovie(ctx: Context, private val top: View, private val center: View) :
    FrameLayout(ctx), SurfaceHolder.Callback {
    private val movie = SurfaceView(ctx)
    private var shown = false
    @Volatile private var ticket: Any? = null
    // Player construction, file access, preparation, callbacks and teardown share one queue.
    private object Decoder {
        val queue by lazy { Handler(HandlerThread("CallerMovie").apply { start() }.looper) }
        var owner: Any? = null
        var player: MediaPlayer? = null
        fun clear() {
            owner = null
            val old = player
            player = null
            runCatching { old?.release() }
        }
    }

    init {
        visibility = GONE
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(Ui.c("#CCADEF"), Ui.c("#DCCBF1"), Ui.c("#ECE2F6")))
        movie.holder.addCallback(this)
        addView(movie, LayoutParams(1, 1, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
    }

    fun show(enabled: Boolean) {
        top.visibility = if (enabled) GONE else VISIBLE
        center.visibility = top.visibility
        visibility = if (enabled) VISIBLE else GONE
        if (!enabled) stopMovie()
    }

    override fun onMeasure(widthSpec: Int, heightSpec: Int) {
        val w = MeasureSpec.getSize(widthSpec)
        val h = MeasureSpec.getSize(heightSpec)
        // Keep the feet above the circle. The lower part of the frame extends behind it.
        val gap = minOf(Ui.dpi(38f), h / 9)
        val scale = minOf(w / 1440.0, (h - gap) / 2562.0)
        val lp = movie.layoutParams as LayoutParams
        lp.width = (1440 * scale).toInt()
        lp.height = (2562 * scale).toInt()
        lp.bottomMargin = gap
        super.onMeasure(widthSpec, heightSpec)
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        shown = isVisible
        if (isVisible) play() else stopMovie()
    }

    private fun play() {
        if (!shown || visibility != VISIBLE || ticket != null) return
        val surface = movie.holder.surface
        if (!surface.isValid) return
        val id = Any()
        ticket = id
        Decoder.queue.post {
            try {
                if (ticket !== id || !surface.isValid) return@post
                Decoder.clear()
                Decoder.owner = id
                val mp = MediaPlayer()
                Decoder.player = mp
                mp.setSurface(surface)
                val clip = resources.getIdentifier("voice_ring_caller_2k", "raw", context.packageName)
                requireNotNull(resources.openRawResourceFd(if (clip == 0) R.raw.voice_ring else clip)).use {
                    mp.setDataSource(it.fileDescriptor, it.startOffset, it.length)
                }
                mp.setVolume(0f, 0f)
                mp.isLooping = true
                mp.setOnErrorListener { _, _, _ ->
                    if (Decoder.owner === id) Decoder.clear()
                    true
                }
                mp.setOnPreparedListener {
                    if (ticket !== id || Decoder.owner !== id) return@setOnPreparedListener
                    // A non-zero playback parameter starts a prepared player. Lock the
                    // caller clip to its source timeline; keep 1x default start as a
                    // compatibility fallback for decoders that reject explicit params.
                    val started = runCatching {
                        it.playbackParams = PlaybackParams().allowDefaults().setSpeed(1f).setPitch(1f)
                    }
                    if (started.isFailure) runCatching { it.start() }.onFailure { Decoder.clear() }
                }
                mp.prepareAsync()
            } catch (_: Exception) {
                if (Decoder.owner === id) Decoder.clear()
            }
        }
    }

    private fun stopMovie() {
        val id = ticket ?: return
        ticket = null
        Decoder.queue.post { if (Decoder.owner === id) Decoder.clear() }
    }

    override fun onDetachedFromWindow() {
        shown = false
        stopMovie()
        super.onDetachedFromWindow()
    }

    override fun surfaceCreated(holder: SurfaceHolder) = play()
    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = play()
    override fun surfaceDestroyed(holder: SurfaceHolder) = stopMovie()
}
