package com.genesislab.spatial.audio

import android.content.res.AssetManager
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.SystemClock
import android.util.Log
import androidx.annotation.MainThread
import com.genesislab.spatial.core.GenesisRuntime
import java.io.IOException

internal enum class Cue(val file: String, val intervalMs: Long) {
    SPAWN("spawn", 75), SELECT("select", 80), COMBINE("combine", 180),
    DISCOVER("discover", 240), REJECT("reject", 140), EVOLVE("evolve", 300),
    BONUS("bonus", 180), FINALE("finale", 1000), THUNDER("thunder", 0),
}

/** Created on the main looper so load notifications and scene events are serialized. */
@MainThread
internal class GenesisAudioEngine(assets: AssetManager) {
    private val streams = IntArray(8)
    private var nextStream = 0
    private var thunderStream = 0
    private val pool = SoundPool.Builder().setMaxStreams(streams.size)
        .setAudioAttributes(AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
        .build()
    private val ids = IntArray(Cue.entries.size)
    private val ready = BooleanArray(ids.size)
    private val lastPlayed = LongArray(ids.size) { -10_000L }
    private var released = false
    private var muted = false

    init {
        pool.setOnLoadCompleteListener { _, id, status ->
            val index = ids.indexOf(id)
            if (!released && id != 0 && index >= 0) ready[index] = status == 0
        }
        for (cue in Cue.entries) {
            try {
                assets.openFd("audio/sfx_${cue.file}.wav").use {
                    ids[cue.ordinal] = pool.load(it, 1)
                }
            } catch (error: IOException) {
                Log.w("GenesisAudio", "Skipping unavailable cue $cue", error)
            }
        }
    }

    fun syncMute() {
        val requested = GenesisRuntime.ui.muted
        if (released || muted == requested) return
        muted = requested
        if (muted) stopAll()
    }

    fun stopAll() {
        if (released) return
        if (thunderStream != 0) pool.stop(thunderStream)
        thunderStream = 0
        for (stream in streams) if (stream != 0) pool.stop(stream)
        streams.fill(0)
        lastPlayed.fill(-10_000L)
    }

    fun playThunder() = play(Cue.THUNDER)

    fun play(cue: Cue, x: Float = 0f) {
        val index = cue.ordinal
        if (released || GenesisRuntime.ui.muted || !ready[index]) return
        val now = SystemClock.uptimeMillis()
        if (now - lastPlayed[index] < cue.intervalMs) return
        if (cue == Cue.THUNDER) {
            // Retrigger the attack on every strike. Keep the tail out of the UI cue ring buffer.
            if (thunderStream != 0) pool.stop(thunderStream)
            thunderStream = pool.play(ids[index], 0.9f, 0.9f, 2, 0, 1f)
            return
        }
        val pan = (x * 0.8f).coerceIn(-0.4f, 0.4f)
        val stream = pool.play(ids[index], 0.72f * (1f - pan), 0.72f * (1f + pan), 1, 0, 1f)
        if (stream != 0) {
            lastPlayed[index] = now
            // Shorter, newer cues may already have ended while an older cue is still audible.
            if (streams[nextStream] != 0) pool.stop(streams[nextStream])
            streams[nextStream] = stream
            nextStream = (nextStream + 1) % streams.size
        }
    }

    fun release() {
        if (released) return
        released = true
        pool.setOnLoadCompleteListener(null)
        pool.release()
    }
}
