package com.jamesashley.ouija.kit.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import com.jamesashley.ouija.kit.Kit
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * A small live synthesiser for sound that follows the hands continuously (SoundPool in [Sfx] is for one-shots): [count]
 * voices, each a sine with up to four extra harmonics ([Voice.bright] 0 pure .. 1 buzzy), gliding to its target pitch
 * and level, panned, through a stereo echo for space. Set a voice's fields from the frame loop at any time; the audio
 * thread reads them. [start] once, [release] in dispose(). Untested on a headset for latency: if it lags, keep the hands'
 * sound in [Sfx] loops instead.
 */
class Voices(val count: Int = 10, private val rate: Int = 48000) {
    class Voice {
        /** Hz. */
        @Volatile var freq = 220f
        /** 0 .. 1. */
        @Volatile var amp = 0f
        /** -1 left .. 1 right. */
        @Volatile var pan = 0f
        @Volatile var bright = 0.2f
        /** Seconds to glide to a new pitch. */
        @Volatile var glide = 0.06f
        internal var f = 220f; internal var a = 0f; internal var ph = 0.0
    }

    val voice = Array(count) { Voice() }
    @Volatile var master = 0.5f
    /** Echo amount 0 .. 1. */
    @Volatile var space = 0.3f

    @Volatile private var running = false
    private var gate = 1f
    private var thread: Thread? = null

    fun start() {
        if (running) return
        running = true
        thread = Thread({ loop() }, "fui-voices").apply { priority = Thread.MAX_PRIORITY; start() }
    }

    fun release() { running = false; runCatching { thread?.join(300) }; thread = null }

    private fun loop() {
        val frames = 256
        val track = runCatching {
            val min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_FLOAT)
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setChannelMask(AudioFormat.CHANNEL_OUT_STEREO).build())
                .setBufferSizeInBytes(maxOf(min, frames * 8 * 4))
                .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.onFailure { Log.w(Kit.TAG, "voices: no AudioTrack ($it)") }.getOrNull() ?: run { running = false; return }
        track.play()
        Log.i(Kit.TAG, "voices: $count voices at $rate Hz")
        val out = FloatArray(frames * 2)
        val tab = FloatArray(TABLE) { sin(2 * PI * it / TABLE).toFloat() }
        // The bright wave: the sine plus four harmonics, precomputed (one lookup a sample instead of five).
        val tabB = FloatArray(TABLE) { i -> val x = 2 * PI * i / TABLE; ((sin(x) + sin(2 * x) * 0.5 + sin(3 * x) * 0.33 + sin(4 * x) * 0.25 + sin(5 * x) * 0.2) / 2.28).toFloat() }
        val dl = IntArray(2) { (rate * (if (it == 0) 0.23f else 0.31f)).toInt() }
        val delay = Array(2) { FloatArray(dl[it]) }
        val di = IntArray(2)
        val dt = 1f / rate
        fun idx(ph: Double): Int { val x = ph - kotlin.math.floor(ph); return (x * TABLE).toInt() and (TABLE - 1) }
        while (running) {
            out.fill(0f)
            for (v in voice) {
                val gk = 1f - exp(-frames * dt / maxOf(0.005f, v.glide))
                val f0 = v.f; val f1 = v.f + (v.freq - v.f) * gk
                val a0 = v.a; val a1 = v.a + (v.amp.coerceIn(0f, 1f) - v.a) * (1f - exp(-frames * dt / 0.02f))
                v.f = f1; v.a = a1
                if (a0 < 1e-4f && a1 < 1e-4f) continue
                val br = v.bright.coerceIn(0f, 1f)
                val pr = (1f + v.pan.coerceIn(-1f, 1f)) / 2f
                val gl = sqrt(1f - pr); val gr = sqrt(pr)
                var ph = v.ph
                for (i in 0 until frames) {
                    val k = i.toFloat() / frames
                    val f = f0 + (f1 - f0) * k; val a = a0 + (a1 - a0) * k
                    ph += f * dt
                    val j = idx(ph)
                    val x = (tab[j] * (1f - br) + tabB[j] * br) * a
                    out[i * 2] += x * gl; out[i * 2 + 1] += x * gr
                }
                v.ph = ph - kotlin.math.floor(ph)
            }
            gate += ((if (Kit.paused) 0f else 1f) - gate) * (1f - exp(-frames * dt / 0.15f))
            val m = master * gate; val sp = space
            for (i in 0 until frames) for (c in 0..1) {
                val o = i * 2 + c
                val d = delay[c]; val j = di[c]
                val wet = d[j]
                d[j] = out[o] + wet * 0.38f
                di[c] = (j + 1) % d.size
                val y = (out[o] + wet * sp) * m
                out[o] = y / (1f + kotlin.math.abs(y)) // soft clip
            }
            track.write(out, 0, out.size, AudioTrack.WRITE_BLOCKING)
        }
        runCatching { track.stop(); track.release() }
    }

    private fun sqrt(x: Float) = kotlin.math.sqrt(x)

    private companion object { const val TABLE = 2048 }
}
