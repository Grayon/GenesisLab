package com.genesislab.spatial.audio

import android.content.res.AssetManager
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.SystemClock
import android.util.Log
import androidx.annotation.MainThread
import com.genesislab.spatial.core.GenesisRuntime
import java.io.IOException
import kotlin.math.abs
import kotlin.random.Random

internal enum class Cue(val file: String, val intervalMs: Long) {
    SPAWN("spawn", 75), SELECT("select", 80), COMBINE("combine", 180),
    DISCOVER("discover", 240), REJECT("reject", 140), EVOLVE("evolve", 300),
    BONUS("bonus", 180), FINALE("finale", 1000), THUNDER("thunder", 0),
    GRAB("grab", 85), MAGNET("magnet", 320), RAIN("rain", 280),
    ICE("ice", 230), FIRE("fire", 220), RAINBOW("rainbow", 340),
    SUN("sun", 320), COSMOS("cosmos", 380),
}

/** Created on the main looper so load notifications and scene events are serialized. */
@MainThread
internal class GenesisAudioEngine(assets: AssetManager) {
    private val streams = IntArray(10)
    private val endsAt = LongArray(streams.size)
    private val priorities = IntArray(streams.size)
    private var nextStream = 0
    private var thunderStream = 0
    private var finaleStream = 0
    private val pool = SoundPool.Builder().setMaxStreams(12)
        .setAudioAttributes(AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
        .build()
    private val ids = IntArray(Cue.entries.size)
    private val durationsMs = LongArray(ids.size)
    private val ready = BooleanArray(ids.size)
    private val lastPlayed = LongArray(ids.size) { -10_000L }
    private val jitter = Random(0x6E51)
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
                    // The generator writes a 44-byte PCM header and 88,200 bytes/second.
                    durationsMs[cue.ordinal] = (it.length - 44L) * 1000L / 88_200L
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
        if (finaleStream != 0) pool.stop(finaleStream)
        thunderStream = 0
        finaleStream = 0
        for (stream in streams) if (stream != 0) pool.stop(stream)
        streams.fill(0)
        endsAt.fill(0L)
        nextStream = 0
        lastPlayed.fill(-10_000L)
    }

    fun playThunder() = play(Cue.THUNDER)

    fun playGrab(x: Float = 0f) = play(Cue.GRAB, x)

    fun playMagnet(x: Float = 0f, strong: Boolean = false) =
        trigger(Cue.MAGNET, x, 0f, strong = strong)

    fun playSynthesis(resultId: String, firstDiscovery: Boolean, x: Float = 0f, z: Float = 0f) {
        when (resultId) {
            "lightning" -> play(Cue.THUNDER, x, z)
            "storm" -> {
                play(Cue.THUNDER, x, z)
                play(Cue.RAIN, x, z)
            }
            "rain" -> {
                play(Cue.RAIN, x, z)
                if (firstDiscovery) play(Cue.DISCOVER, x, z)
                else trigger(Cue.COMBINE, x, z, gain = .5f)
            }
            "ice" -> {
                play(Cue.ICE, x, z)
                if (firstDiscovery) play(Cue.DISCOVER, x, z)
            }
            "rainbow" -> play(Cue.RAINBOW, x, z)
            "sun", "daynight" -> play(Cue.SUN, x, z)
            "star", "galaxy", "cosmos" -> play(Cue.COSMOS, x, z)
            "lava", "volcano", "campfire", "fire" -> {
                play(Cue.FIRE, x, z)
                if (firstDiscovery) play(Cue.DISCOVER, x, z)
            }
            else -> play(if (firstDiscovery) Cue.DISCOVER else Cue.COMBINE, x, z)
        }
    }

    fun play(cue: Cue, x: Float = 0f, z: Float = 0f) = trigger(cue, x, z)

    private fun trigger(cue: Cue, x: Float, z: Float, gain: Float = 1f, strong: Boolean = false) {
        val index = cue.ordinal
        if (released) return
        syncMute()
        if (muted || !ready[index]) return
        val now = SystemClock.uptimeMillis()
        if (now - lastPlayed[index] < cue.intervalMs) return
        val priority = when (cue) {
            Cue.THUNDER, Cue.FINALE -> 3
            Cue.SPAWN, Cue.SELECT, Cue.GRAB, Cue.MAGNET, Cue.COMBINE, Cue.REJECT -> 1
            else -> 2
        }
        // Reserve one voice each for the strike and the finale.
        val slot = when (cue) {
            Cue.THUNDER -> {
                if (thunderStream != 0) pool.stop(thunderStream)
                thunderStream = 0
                null
            }
            Cue.FINALE -> {
                if (finaleStream != 0) pool.stop(finaleStream)
                finaleStream = 0
                null
            }
            else -> availableSlot(now, priority) ?: return
        }
        val rate = when (cue) {
            Cue.SPAWN, Cue.SELECT, Cue.GRAB, Cue.COMBINE -> .97f + .06f * jitter.nextFloat()
            Cue.MAGNET -> (if (strong) 1.014f else .987f) + .016f * jitter.nextFloat()
            else -> 1f
        }
        val volume = (if (cue == Cue.THUNDER) .9f else .72f) * gain / (1f + .16f * abs(z))
        val pan = (x * 0.8f).coerceIn(-0.4f, 0.4f)
        val left = (volume * (1f - pan)).coerceAtMost(1f)
        val right = (volume * (1f + pan)).coerceAtMost(1f)
        val stream = pool.play(ids[index], left, right, priority, 0, rate)
        if (stream == 0) return
        lastPlayed[index] = now
        when {
            slot != null -> {
                streams[slot] = stream
                priorities[slot] = priority
                endsAt[slot] = now + (durationsMs[index] / rate).toLong() + 20L
                nextStream = (slot + 1) % streams.size
            }
            cue == Cue.THUNDER -> thunderStream = stream
            else -> finaleStream = stream
        }
    }

    // SoundPool has no completion callback. Prefer expired voices, then the
    // shortest remaining tail of the lowest priority we can safely replace.
    private fun availableSlot(now: Long, priority: Int): Int? {
        var best = nextStream
        for (offset in streams.indices) {
            val i = (nextStream + offset) % streams.size
            if (endsAt[i] <= now) {
                best = i
                break
            }
            if (priorities[i] < priorities[best] ||
                (priorities[i] == priorities[best] && endsAt[i] < endsAt[best])
            ) best = i
        }
        if (endsAt[best] > now && priorities[best] > priority) return null
        if (streams[best] != 0) pool.stop(streams[best])
        streams[best] = 0
        endsAt[best] = 0L
        return best
    }

    fun release() {
        if (released) return
        stopAll()
        released = true
        pool.setOnLoadCompleteListener(null)
        pool.release()
    }
}
