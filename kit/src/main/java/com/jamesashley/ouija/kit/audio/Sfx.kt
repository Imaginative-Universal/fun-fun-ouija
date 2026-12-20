package com.jamesashley.ouija.kit.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.util.Log
import com.jamesashley.ouija.kit.Kit
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.random.Random

/**
 * Short sounds through one SoundPool (it takes rapid, overlapping plays). Sounds are either made in code
 * ([synth]: a function of time, written once to the cache as a WAV) or loaded from assets ([asset]).
 * Each returns an id for [play]; 0 means it failed to load and [play] does nothing.
 */
class Sfx(private val context: Context) {
    private val pool = SoundPool.Builder().setMaxStreams(12)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
        .build()
    private val last = HashMap<Int, Long>()

    /** A sound made in code: [f] gives the sample (-1..1) at time t seconds; the Random is seeded by [name]. */
    fun synth(name: String, seconds: Float, f: (Float, Random) -> Float): Int =
        runCatching { pool.load(wav(context, name, seconds, f), 1) }.onFailure { Log.w(Kit.TAG, "sfx: $name failed ($it)") }.getOrDefault(0)

    /** A sound file in assets, e.g. "audio/beep.ogg". */
    fun asset(path: String): Int =
        runCatching { context.assets.openFd(path).use { pool.load(it, 1) } }.onFailure { Log.w(Kit.TAG, "sfx: $path failed ($it)") }.getOrDefault(0)

    /**
     * Plays [id]. [pan] -1 (left) to 1 (right); [rate] 0.5 to 2; [minGapMs]: skipped if the same sound played more
     * recently than this. Returns the stream id (0: not played) for [stop] and [loop] sounds.
     */
    fun play(id: Int, volume: Float = 0.6f, pan: Float = 0f, rate: Float = 1f, minGapMs: Long = 0, loop: Boolean = false, priority: Int = 1): Int {
        if (id == 0) return 0
        val now = System.nanoTime() / 1_000_000
        if (minGapMs > 0 && now - (last[id] ?: 0L) < minGapMs) return 0
        last[id] = now
        val p = pan.coerceIn(-1f, 1f)
        val l = volume * (if (p > 0f) 1f - p else 1f); val r = volume * (if (p < 0f) 1f + p else 1f)
        return pool.play(id, l, r, priority, if (loop) -1 else 0, rate.coerceIn(0.5f, 2f))
    }

    fun setVolume(stream: Int, volume: Float, pan: Float = 0f) {
        if (stream == 0) return
        val p = pan.coerceIn(-1f, 1f)
        pool.setVolume(stream, volume * (if (p > 0f) 1f - p else 1f), volume * (if (p < 0f) 1f + p else 1f))
    }
    fun setRate(stream: Int, rate: Float) { if (stream != 0) pool.setRate(stream, rate.coerceIn(0.5f, 2f)) }
    fun stop(stream: Int) { if (stream != 0) pool.stop(stream) }
    fun pauseAll() = pool.autoPause()
    fun resumeAll() = pool.autoResume()
    fun release() = pool.release()

    companion object {
        /** Writes a mono 16-bit 44.1 kHz WAV of [f] to the cache and returns its path. Also used for spatial sources. */
        fun wav(context: Context, name: String, seconds: Float, f: (Float, Random) -> Float): String {
            val rate = 44100
            val n = (rate * seconds).toInt()
            val rnd = Random(name.hashCode())
            val data = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN)
            data.put("RIFF".toByteArray()).putInt(36 + n * 2).put("WAVE".toByteArray())
            data.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
            data.put("data".toByteArray()).putInt(n * 2)
            for (i in 0 until n) data.putShort((f(i / rate.toFloat(), rnd).coerceIn(-1f, 1f) * 32000).toInt().toShort())
            val file = File(context.cacheDir, "$name.wav")
            file.writeBytes(data.array())
            return file.absolutePath
        }
    }
}
