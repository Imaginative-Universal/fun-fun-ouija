package com.jamesashley.ouija.kit.audio

import android.content.Context
import android.media.MediaPlayer
import android.util.Log
import com.jamesashley.ouija.kit.Kit

/**
 * The music bed: one looping track per mood (assets/audio/<track>.ogg), crossfaded when the track changes, ducked
 * under speech, silent in the dark between sessions. [update] is called every frame with where the game is.
 */
class Music(private val context: Context) {
    private class Deck(val name: String, val player: MediaPlayer) { var gain = 0f }
    private val decks = ArrayList<Deck>()
    private var duck = 1f
    private var paused = false

    /**
     * [track]: what should be playing (null: nothing); [speaking]: someone is talking; [hold]: the game is paused
     * (the music keeps playing, quieter).
     */
    fun update(dt: Float, track: String?, speaking: Boolean, hold: Boolean) {
        if (track != null && decks.none { it.name == track }) start(track)
        // A fight does not steal in.
        val k = (dt / if (track?.startsWith("fight") == true) 0.8f else FADE_S).coerceAtMost(1f)
        duck += ((if (speaking) DUCK else 1f) * (if (hold) 0.6f else 1f) - duck) * (dt * 4f).coerceAtMost(1f)
        val it = decks.iterator()
        while (it.hasNext()) {
            val d = it.next()
            val target = if (d.name == track) 1f else 0f
            d.gain += (target - d.gain).coerceIn(-k, k)
            if (d.gain <= 0f && target == 0f) { runCatching { d.player.stop() }; d.player.release(); it.remove(); continue }
            val v = d.gain * duck * VOLUME
            runCatching { d.player.setVolume(v, v) }
        }
        paused = hold
    }

    /** Stops every track where it is ([on]), or starts them again. */
    fun hide(on: Boolean) { for (d in decks) runCatching { if (on) d.player.pause() else d.player.start() } }

    private fun start(name: String) {
        runCatching {
            val mp = MediaPlayer()
            context.assets.openFd("audio/$name.ogg").use { fd -> mp.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length) }
            mp.isLooping = true
            mp.setVolume(0f, 0f)
            mp.prepare()
            mp.start()
            decks += Deck(name, mp)
            Log.i(Kit.TAG, "music: $name")
        }.onFailure { Log.w(Kit.TAG, "music: $name failed ($it)") }
    }

    fun stop() {
        decks.forEach { runCatching { it.player.stop() }; it.player.release() }
        decks.clear()
    }

    private companion object {
        const val FADE_S = 2.5f
        const val DUCK = 0.45f
        const val VOLUME = 0.55f
    }
}
