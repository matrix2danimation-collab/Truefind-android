package app.truefind.android

import android.content.Context
import android.graphics.SurfaceTexture
import android.view.TextureView
import org.webrtc.EglBase
import org.webrtc.EglRenderer
import org.webrtc.GlRectDrawer
import org.webrtc.VideoFrame
import org.webrtc.VideoSink
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * A person's video in a Cloudflare live (CfLounge): a TextureView (so it sits in the rounded boxes like Agora's did),
 * the picture cropped to fill its box. It can leave its box and come back (the big box / spotlight moves it).
 */
class RtcView(ctx: Context, egl: EglBase.Context, mirror: Boolean) : TextureView(ctx), TextureView.SurfaceTextureListener, VideoSink {
    private val renderer = EglRenderer("tf-rtc")
    @Volatile private var released = false

    init {
        renderer.init(egl, EglBase.CONFIG_PLAIN, GlRectDrawer())
        renderer.setMirror(mirror)
        surfaceTextureListener = this
    }

    override fun onFrame(frame: VideoFrame) { if (!released) renderer.onFrame(frame) }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, width: Int, height: Int) {
        if (released) return
        if (width > 0 && height > 0) renderer.setLayoutAspectRatio(width.toFloat() / height)
        renderer.createEglSurface(st)
    }

    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, width: Int, height: Int) {
        if (!released && width > 0 && height > 0) renderer.setLayoutAspectRatio(width.toFloat() / height)
    }

    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        if (released) return true
        val done = CountDownLatch(1)
        renderer.releaseEglSurface { done.countDown() }
        try { done.await(1, TimeUnit.SECONDS) } catch (e: InterruptedException) { }
        return true
    }

    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}

    fun release() {
        if (released) return
        released = true
        try { renderer.release() } catch (t: Throwable) { }
    }
}
