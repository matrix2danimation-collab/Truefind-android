package app.truefind.android

import android.content.Context
import android.graphics.SurfaceTexture
import android.view.TextureView
import org.webrtc.EglBase
import org.webrtc.EglRenderer
import org.webrtc.GlRectDrawer
import org.webrtc.VideoFrame
import org.webrtc.VideoSink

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

    fun setMirrored(on: Boolean) { if (!released) renderer.setMirror(on) }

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
        // (9 Dec 2026: a Live room stood still after the app came back from the recent apps) the main thread never waits
        // for the video's own drawing thread here any more: the picture's surface is let go of by that thread when it is
        // done with it (Android is told "we release it ourselves")
        if (released) return true
        renderer.releaseEglSurface { try { st.release() } catch (t: Throwable) { } }
        return false
    }

    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}

    fun release() {
        if (released) return
        released = true
        // (waits for the video's drawing thread to finish: done on a thread of its own, never on the main thread)
        Thread({ try { renderer.release() } catch (t: Throwable) { } }, "tf-rtc-release").start()
    }
}
