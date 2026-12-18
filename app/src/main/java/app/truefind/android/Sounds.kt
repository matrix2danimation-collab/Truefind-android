package app.truefind.android

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.SoundPool
import android.net.Uri

/**
 * True Find's own sounds (launch, 15 Dec 2026), made for True Find (res/raw/tf_*.ogg, no one else's samples):
 *  - while the other phone rings, the caller hears a soft "trring-trring" (before: silence)
 *  - a call connects / ends, a message comes in an open chat, coins are added, Random Match finds someone
 *  - True Find's own ringtone for incoming calls, if the member picks it (Settings → Notification preferences)
 * Profile → Settings → Notification preferences → "App sounds" turns them all off. Short sounds follow the phone's
 * silent / vibrate switch; the ringback is part of a call the member started, so it plays. Never in test pictures.
 */
object Sounds {
    const val CONNECT = "connect"
    const val END = "end"
    const val MESSAGE = "message"
    const val COINS = "coins"
    const val MATCH = "match"
    private const val PREFS = "tf_sounds"

    private var app: android.app.Application? = null
    private var pool: SoundPool? = null
    private val ids = HashMap<String, Int>()
    private var ringback: MediaPlayer? = null
    private var endTone: MediaPlayer? = null

    fun init(ctx: Context) {
        if (app != null) return
        app = ctx.applicationContext as? android.app.Application
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    /** "App sounds" (on unless the member switched it off) */
    fun on(ctx: Context): Boolean = prefs(ctx).getBoolean("on", true)
    fun setOn(ctx: Context, v: Boolean) { prefs(ctx).edit().putBoolean("on", v).apply(); if (!v) ringback(false) }
    /** incoming calls: the phone's own ringtone (default) or True Find's tone */
    fun trueFindTone(ctx: Context): Boolean = prefs(ctx).getBoolean("tf_tone", false)
    fun setTrueFindTone(ctx: Context, v: Boolean) { prefs(ctx).edit().putBoolean("tf_tone", v).apply() }
    fun ringtoneUri(ctx: Context): Uri = Uri.parse("android.resource://${ctx.packageName}/${R.raw.tf_ringtone}")

    private fun loadPool(ctx: Context): SoundPool? {
        pool?.let { return it }
        return try {
            val p = SoundPool.Builder().setMaxStreams(3).setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
            ids[CONNECT] = p.load(ctx, R.raw.tf_connect, 1)
            ids[END] = p.load(ctx, R.raw.tf_end, 1)
            ids[MESSAGE] = p.load(ctx, R.raw.tf_message, 1)
            ids[COINS] = p.load(ctx, R.raw.tf_coins, 1)
            ids[MATCH] = p.load(ctx, R.raw.tf_match, 1)
            pool = p
            p
        } catch (e: Throwable) { null }
    }

    /** loads the short sounds ahead (the first one would otherwise come a moment late) */
    fun warm() { val c = app ?: return; if (!Demo.on) loadPool(c) }

    /** one short sound, when "App sounds" is on and the phone is not on silent / vibrate */
    fun play(name: String, volume: Float = 0.7f) {
        val c = app ?: return
        if (Demo.on || !on(c)) return
        val am = c.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        if (am != null && am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        val p = loadPool(c) ?: return
        val id = ids[name] ?: return
        try { p.play(id, volume, volume, 1, 0, 1f) } catch (e: Throwable) { }
    }

    /**
     * Direct-call feedback after RTC teardown. Prepare the tiny existing cue independently so a cold SoundPool
     * does not silently drop it, and never start an old cue if the user has already begun another call.
     */
    fun playEndAfterCall() {
        val c = app ?: return
        if (!endToneAllowed(c)) return
        releaseEndTone()
        try {
            val p = MediaPlayer()
            endTone = p
            p.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            c.resources.openRawResourceFd(R.raw.tf_end).use { fd ->
                p.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
            }
            p.setVolume(.55f, .55f)
            val queuedAt = android.os.SystemClock.uptimeMillis()
            p.setOnPreparedListener {
                if (endTone === it) {
                    if (android.os.SystemClock.uptimeMillis() - queuedAt <= 600L && endToneAllowed(c)) {
                        try { it.start() } catch (e: Exception) { releaseEndTone() }
                    } else releaseEndTone()
                }
            }
            p.setOnCompletionListener { if (endTone === it) releaseEndTone() }
            p.setOnErrorListener { player, _, _ -> if (endTone === player) releaseEndTone(); true }
            p.prepareAsync()
        } catch (e: Exception) { releaseEndTone() }
    }

    private fun endToneAllowed(c: Context): Boolean {
        if (Demo.on || !on(c) || ringback != null || CallMedia.hasActiveMedia()) return false
        val am = c.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        return am == null || am.ringerMode == AudioManager.RINGER_MODE_NORMAL
    }

    private fun releaseEndTone() {
        val p = endTone
        endTone = null
        try { p?.release() } catch (e: Exception) { }
    }

    /** the caller's "trring-trring" while the other phone rings ([start] = start / stop) */
    fun ringback(start: Boolean) {
        val c = app ?: return
        if (!start || Demo.on || !on(c)) {
            ringback?.let { try { it.stop() } catch (e: Throwable) { }; try { it.release() } catch (e: Throwable) { } }
            ringback = null
            return
        }
        if (ringback != null) return
        try {
            val mp = MediaPlayer()
            ringback = mp
            mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            c.resources.openRawResourceFd(R.raw.tf_ringback).use { fd ->
                mp.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
            }
            mp.isLooping = true
            mp.setVolume(0.55f, 0.55f)
            mp.setOnPreparedListener { if (ringback === it) try { it.start() } catch (e: Exception) { ringback(false) } }
            mp.setOnErrorListener { player, _, _ ->
                if (ringback === player) ringback(false)
                true
            }
            mp.prepareAsync()
        } catch (e: Exception) { ringback(false) }
    }
}
