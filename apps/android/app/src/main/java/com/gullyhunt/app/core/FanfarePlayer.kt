package com.gullyhunt.app.core

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.gullyhunt.play.Fanfare
import com.gullyhunt.play.FanfareTune
import com.gullyhunt.play.fanfarePcm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Plays an award tune ([fanfarePcm]: six desi tunes) on the media volume. Off when the player
 * turns sound off in Profile. The samples are made once per kind and kept.
 */
object FanfarePlayer {
    private const val RATE = 22050
    private const val PREFS = "gullyhunt_ui"
    private const val KEY = "sound_on"
    private val cache = mutableMapOf<Pair<Fanfare, FanfareTune>, ShortArray>()
    private var track: AudioTrack? = null

    fun enabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, true)

    fun setEnabled(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
        if (!on) stop()
    }

    /** Starts the sound; returns right away. Safe to call often (the last call wins). */
    suspend fun play(context: Context, kind: Fanfare, tune: FanfareTune = FanfareTune.DHOL) {
        if (!enabled(context)) return
        val pcm = withContext(Dispatchers.Default) {
            synchronized(cache) { cache.getOrPut(kind to tune) { fanfarePcm(kind, RATE, tune = tune) } }
        }
        withContext(Dispatchers.Main) {
            stop()
            runCatching {
                val t = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(pcm.size * 2)
                    .build()
                t.write(pcm, 0, pcm.size)
                t.play()
                track = t
            }
        }
    }

    fun stop() {
        track?.let { runCatching { it.stop() }; it.release() }
        track = null
    }
}
