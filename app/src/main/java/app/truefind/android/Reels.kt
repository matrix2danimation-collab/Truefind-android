package app.truefind.android

import androidx.core.graphics.scale

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Reels on the profile (owner, 8 Dec 2026: "5 फोटो वो डाल सकते हैं … और रील भी डाल सकते हैं"). A video from the
 * phone becomes a short reel before it goes up: its first 30 seconds, 720p at about 2 Mbit/s — about 8 MB for 30
 * seconds instead of the camera's 40–60 MB, so it goes up quickly on mobile data and the storage lasts — with a
 * cover picture from its start. Then the reel is on the profile at once (no review, like photos).
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
object ReelMaker {
    const val MAX_SECONDS = 30
    const val MAX_REELS = 5
    private const val SHORT_SIDE = 720
    private const val VIDEO_BITRATE = 2_000_000
    /** the storage's limit for one public file: a video that can't be made smaller is only sent when under it */
    private const val RAW_MAX_BYTES = 20L * 1024 * 1024
    private val RAW_TYPES = setOf("video/mp4", "video/3gpp", "video/webm", "video/quicktime")

    /** the phone's video picker (MainActivity): the chosen video, or null */
    var pick: (((Uri?) -> Unit) -> Unit)? = null

    /** what the video is: its length, its size as seen (turned upright), a cover picture from near its start */
    class Info(val ms: Long, val w: Int, val h: Int, val cover: Bitmap?)
    /** the uploaded reel: the video's and the cover's links; [cut]: it was longer than 30 seconds */
    class Done(val video: String, val thumb: String, val sec: Double, val w: Int, val h: Int, val cut: Boolean)

    /** reads the video (off the main thread); null: not a video this phone can read */
    fun inspect(ctx: Context, uri: Uri): Info? {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(ctx, uri)
            if (mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) != "yes") return null
            val ms = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val w0 = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val h0 = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rot = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val side = rot % 180 != 0
            val w = if (side) h0 else w0; val h = if (side) w0 else h0
            if (ms <= 0L || w <= 0 || h <= 0) return null
            val frame = try { mmr.getFrameAtTime(min(500_000L, ms * 500L), MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: mmr.frameAtTime } catch (e: Throwable) { null }
            Info(ms, w, h, frame?.let { smaller(it, 540) })
        } catch (e: Throwable) {
            null
        } finally {
            try { mmr.release() } catch (e: Throwable) { }
        }
    }

    private fun smaller(b: Bitmap, short: Int): Bitmap {
        val s = min(b.width, b.height); if (s <= short) return b
        val k = short.toFloat() / s
        val out = b.scale(max(1, (b.width * k).roundToInt()), max(1, (b.height * k).roundToInt()), true)
        if (out !== b) b.recycle()
        return out
    }
    private fun jpeg(b: Bitmap): ByteArray? = try { ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 84, it) }.toByteArray() } catch (e: Throwable) { null }

    private fun sizeOf(ctx: Context, uri: Uri): Long = try {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else -1L } ?: -1L
    } catch (e: Throwable) { -1L }

    /**
     * Makes the reel and uploads it. [progress] gets the words for its place in the grid ("Making reel 40%",
     * "Uploading…"); [done] gets the uploaded reel, or null and the words of the problem. Must be called on the main
     * thread; the long parts run off it and every answer comes back on it.
     */
    fun make(ctx: Context, uri: Uri, info: Info, progress: (String) -> Unit, done: (Done?, String) -> Unit) {
        val app = ctx.applicationContext
        val main = Handler(Looper.getMainLooper())
        val cut = info.ms > MAX_SECONDS * 1000L + 500L
        val clipMs = min(info.ms, MAX_SECONDS * 1000L)
        val short = min(info.w, info.h)
        val k = if (short > SHORT_SIDE) SHORT_SIDE.toFloat() / short else 1f
        val outW = ((info.w * k).roundToInt()) and 1.inv(); val outH = ((info.h * k).roundToInt()) and 1.inv()
        val sec = (clipMs / 100L) / 10.0

        fun upload(file: File?, mime: String) {
            progress("Uploading…")
            Api.async({
                val bytes = try { file?.readBytes() ?: app.contentResolver.openInputStream(uri)?.use { it.readBytes() } } catch (e: Throwable) { null }
                if (bytes == null || bytes.isEmpty()) return@async null to "Could not read this video. Please try another one."
                val cover = info.cover?.let { jpeg(it) }
                var thumbUrl = ""
                val t = if (cover != null) Thread { thumbUrl = PUp.urlOf(PUp.send(false, cover, "reel.jpg", "image/jpeg")) }.apply { start() } else null
                val ext = when (mime) { "video/3gpp" -> "3gp"; "video/webm" -> "webm"; "video/quicktime" -> "mov"; else -> "mp4" }
                val r = PUp.send(false, bytes, "reel.$ext", mime, 240_000)
                try { t?.join(90_000) } catch (e: InterruptedException) { }
                file?.delete()
                val url = PUp.urlOf(r)
                when {
                    url.isEmpty() -> null to PR.errText(r.data, if (r.status == 0) "No internet. Check your connection and try again." else "Could not upload the reel. Please try again.")
                    thumbUrl.isEmpty() -> null to "Could not upload the reel. Please try again."
                    else -> Done(url, thumbUrl, sec, if (file != null) outW else info.w, if (file != null) outH else info.h, cut) to ""
                }
            }) { (d, err) -> done(d, err) }
        }
        /** the video as it is: only when this phone can't make it smaller and it is short and small enough already */
        fun asItIs(why: String) {
            val type = (app.contentResolver.getType(uri) ?: "").lowercase()
            val size = sizeOf(app, uri)
            if (!cut && type in RAW_TYPES && size in 1..RAW_MAX_BYTES) upload(null, type)
            else done(null, why)
        }

        val out = File(app.cacheDir, "reel_${System.currentTimeMillis()}.mp4")
        var finished = false
        var transformer: Transformer? = null
        try {
            val item = MediaItem.Builder().setUri(uri)
                .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setEndPositionMs(clipMs).build())
                .build()
            val effects = ArrayList<Effect>()
            if (k < 1f) effects.add(Presentation.createForHeight(outH))
            val edited = EditedMediaItem.Builder(item).setEffects(Effects(emptyList(), effects)).build()
            val composition = Composition.Builder(listOf(EditedMediaItemSequence(listOf(edited))))
                .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
                .build()
            val tr = Transformer.Builder(app)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setEncoderFactory(DefaultEncoderFactory.Builder(app)
                    .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(VIDEO_BITRATE).build())
                    .build())
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        finished = true
                        if (out.length() > 0L) upload(out, "video/mp4") else { out.delete(); asItIs("Could not make this video into a reel. Please try another one.") }
                    }
                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        finished = true
                        out.delete()
                        android.util.Log.w("TFReel", "reel make failed: ${exportException.errorCodeName} ${exportException.message}")
                        asItIs("Could not make this video into a reel. Please try another one.")
                    }
                })
                .build()
            transformer = tr
            tr.start(composition, out.absolutePath)
        } catch (e: Throwable) {
            android.util.Log.w("TFReel", "reel make could not start: $e")
            out.delete()
            asItIs("Could not make this video into a reel. Please try another one.")
            return
        }
        progress("Making reel 0%")
        val holder = ProgressHolder()
        val tick = object : Runnable {
            override fun run() {
                if (finished) return
                try { if (transformer?.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) progress("Making reel ${holder.progress}%") } catch (e: Throwable) { }
                main.postDelayed(this, 500)
            }
        }
        main.postDelayed(tick, 500)
    }
}

/**
 * A reel full screen: it plays round and round with its sound, a tap stops it / plays it on, ✕ closes it. Tall
 * videos fill the screen like Instagram; wide ones show whole. On his own reel there is Delete. The cover shows
 * until the first picture of the video is ready.
 */
@SuppressLint("ViewConstructor")
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
class ReelPage(ctx: Context, private val video: String, thumb: String, title: String, private val onDelete: (() -> Unit)?) : FrameLayout(ctx) {
    var close: () -> Unit = {}
    private var player: ExoPlayer? = null
    private val tex = TextureView(ctx)
    private val cover = PImg(ctx, 0f).apply { empty = "none" }
    private val spin = TfLoader(ctx, 30f, Color.WHITE)
    private val paused = ImageView(ctx).apply { setImageDrawable(PUi.lu(PLAY, Color.WHITE, 64f, 1.6f, "#FFFFFF")); alpha = 0.92f; visibility = GONE }
    private val note = Tf.t(ctx, "", 14f, Color.WHITE, false).apply { gravity = Gravity.CENTER; visibility = GONE }
    private var vw = 0; private var vh = 0
    private var stoppedByTap = false
    private var muted = false
    private lateinit var sound: ImageView

    companion object {
        /** opens the reel on [layer]; [onDelete] only for the member's own reel. Answers how to close it. */
        fun open(layer: TfLayer, video: String, thumb: String, title: String, onDelete: (() -> Unit)?, onClosed: () -> Unit = {}): () -> Unit {
            val page = ReelPage(layer.ctx, video, thumb, title, onDelete)
            page.close = layer.fade(page, 32f, { false }) { page.release(); onClosed() }
            return page.close
        }
        private const val PLAY = "<polygon points=\"6 3 20 12 6 21 6 3\"/>"
        private const val VOL_ON = "<path d=\"M11 4.7a.7.7 0 0 0-1.2-.5L6.4 7.6A1.4 1.4 0 0 1 5.4 8H3a1 1 0 0 0-1 1v6a1 1 0 0 0 1 1h2.4a1.4 1.4 0 0 1 1 .4l3.4 3.4a.7.7 0 0 0 1.2-.5z\"/><path d=\"M16 9a5 5 0 0 1 0 6\"/><path d=\"M19.4 18.4a9 9 0 0 0 0-12.8\"/>"
        private const val VOL_OFF = "<path d=\"M11 4.7a.7.7 0 0 0-1.2-.5L6.4 7.6A1.4 1.4 0 0 1 5.4 8H3a1 1 0 0 0-1 1v6a1 1 0 0 0 1 1h2.4a1.4 1.4 0 0 1 1 .4l3.4 3.4a.7.7 0 0 0 1.2-.5z\"/><path d=\"m22 9-6 6\"/><path d=\"m16 9 6 6\"/>"
    }

    init {
        setBackgroundColor(Color.BLACK)
        isClickable = true
        contentDescription = title
        addView(tex, LayoutParams(-1, -1, Gravity.CENTER))
        addView(cover, LayoutParams(-1, -1))
        cover.set(listOf(thumb).filter { it.isNotBlank() })
        addView(spin, LayoutParams(Ui.dpi(30f), Ui.dpi(30f), Gravity.CENTER))
        addView(paused, LayoutParams(Ui.dpi(64f), Ui.dpi(64f), Gravity.CENTER))
        addView(note, LayoutParams(-1, -2, Gravity.CENTER).apply { leftMargin = Ui.dpi(32f); rightMargin = Ui.dpi(32f); topMargin = Ui.dpi(90f) })
        // the top: ✕ on the left; sound (and Delete on his own reel) on the right
        val bar = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(Ui.dpi(12f), Ui.dpi(48f), Ui.dpi(12f), 0) }
        fun round(icon: String, desc: String, tap: () -> Unit) = FrameLayout(ctx).apply {
            background = Tf.circle(Color.argb(70, 0, 0, 0)); contentDescription = desc
            addView(ImageView(ctx).apply { setImageDrawable(PUi.lu(icon, Color.WHITE, 22f, 2f)) }, LayoutParams(Ui.dpi(22f), Ui.dpi(22f), Gravity.CENTER))
            setOnClickListener { tap() }; Ui.pressable(this, .94f)
        }
        bar.addView(round(Lu.X, "Close reel") { close() }, LinearLayout.LayoutParams(Ui.dpi(42f), Ui.dpi(42f)))
        bar.addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f))
        val snd = round(VOL_ON, "Sound on") { toggleSound() }
        sound = snd.getChildAt(0) as ImageView
        bar.addView(snd, LinearLayout.LayoutParams(Ui.dpi(42f), Ui.dpi(42f)))
        if (onDelete != null) bar.addView(round(Lu.Trash2, "Delete reel") { onDelete.invoke() }, LinearLayout.LayoutParams(Ui.dpi(42f), Ui.dpi(42f)).apply { leftMargin = Ui.dpi(10f) })
        addView(bar, LayoutParams(-1, -2, Gravity.TOP))
        setOnClickListener { togglePlay() }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); start() }
    override fun onDetachedFromWindow() { release(); super.onDetachedFromWindow() }
    /** the app went to the background (or came back): the reel stops and goes on with it */
    override fun onWindowVisibilityChanged(v: Int) {
        super.onWindowVisibilityChanged(v)
        val p = player ?: return
        if (v != VISIBLE) p.pause() else if (!stoppedByTap) p.play()
    }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { super.onSizeChanged(w, h, ow, oh); fit() }

    private fun start() {
        if (player != null) return
        // test screens (made-up reels): only the cover, stopped
        if (!video.startsWith("https://")) { spin.visibility = GONE; paused.visibility = VISIBLE; return }
        val p = try { ExoPlayer.Builder(context).build() } catch (e: Throwable) { null } ?: run { failed(); return }
        player = p
        p.setVideoTextureView(tex)
        p.repeatMode = Player.REPEAT_MODE_ONE
        p.volume = if (muted) 0f else 1f
        p.addListener(object : Player.Listener {
            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width <= 0 || videoSize.height <= 0) return
                vw = (videoSize.width * (if (videoSize.pixelWidthHeightRatio > 0f) videoSize.pixelWidthHeightRatio else 1f)).roundToInt()
                vh = videoSize.height
                fit()
            }
            override fun onRenderedFirstFrame() {
                spin.visibility = GONE
                cover.animate().alpha(0f).setDuration(160).start()
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                spin.visibility = if (playbackState == Player.STATE_BUFFERING && !stoppedByTap) VISIBLE else GONE
            }
            override fun onPlayerError(error: PlaybackException) { failed() }
        })
        p.setMediaItem(MediaItem.fromUri(video))
        p.prepare()
        p.playWhenReady = true
    }

    private fun failed() {
        spin.visibility = GONE; paused.visibility = GONE
        cover.alpha = 1f
        note.text = "Could not play this reel. Check your internet and try again."
        note.visibility = VISIBLE
    }

    /** tall: fills the screen (cut a little at the sides, like Instagram); otherwise whole, with black around it */
    private fun fit() {
        val w = width; val h = height
        if (w <= 0 || h <= 0 || vw <= 0 || vh <= 0) return
        val va = vw.toFloat() / vh; val sa = w.toFloat() / h
        val cutShare = 1f - min(va, sa) / max(va, sa)
        val fill = vh >= vw && cutShare < 0.3f
        val s = if (fill) max(w.toFloat() / vw, h.toFloat() / vh) else min(w.toFloat() / vw, h.toFloat() / vh)
        val tw = (vw * s).roundToInt(); val th = (vh * s).roundToInt()
        val lp = tex.layoutParams as LayoutParams
        if (lp.width != tw || lp.height != th) { lp.width = tw; lp.height = th; lp.gravity = Gravity.CENTER; tex.layoutParams = lp }
    }

    private fun togglePlay() {
        val p = player ?: return
        stoppedByTap = p.isPlaying
        if (stoppedByTap) p.pause() else p.play()
        paused.visibility = if (stoppedByTap) VISIBLE else GONE
    }
    private fun toggleSound() {
        muted = !muted
        player?.volume = if (muted) 0f else 1f
        sound.setImageDrawable(PUi.lu(if (muted) VOL_OFF else VOL_ON, Color.WHITE, 22f, 2f))
        (sound.parent as? View)?.contentDescription = if (muted) "Sound off" else "Sound on"
    }

    fun release() {
        val p = player ?: return
        player = null
        try { p.release() } catch (e: Throwable) { }
    }
}
