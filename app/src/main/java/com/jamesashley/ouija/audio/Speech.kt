package com.jamesashley.ouija.audio

import android.content.Context
import android.media.MediaPlayer
import android.util.Log
import com.jamesashley.ouija.core.Json
import com.jamesashley.ouija.kit.Kit

/**
 * One voice at a time: assets/vo/<id>.ogg, with its loudness every 50 ms from vo/env.json to move a mouth by. A line
 * with no recording runs for as long as it takes to read, so the script can be played before it is voiced.
 */
class Speech(private val context: Context) {
    private val env: Map<*, *> = runCatching {
        Json.parse(context.assets.open("vo/env.json").bufferedReader().use { it.readText() }) as Map<*, *>
    }.getOrDefault(emptyMap<String, String>())
    private var player: MediaPlayer? = null
    private var id = ""
    private var left = 0f
    private var clock = 0f
    private var held = false
    private var silent = false

    /** Speaks a line from a place in the room instead, if it can ([Around.speak]); and stops it, and holds it. */
    var placed: (String) -> Boolean = { false }
    var hush: () -> Unit = {}
    var holdPlaced: (Boolean) -> Unit = {}

    var caption: String? = null
        private set
    val speaking get() = caption != null
    /** Seconds into the line, and how long the whole of it is. */
    val into get() = clock
    var length = 0f
        private set

    fun say(id: String, text: String) {
        stop()
        this.id = id; caption = text; clock = 0f
        player = runCatching {
            // The file first: a line with no recording must not leave a player behind.
            context.assets.openFd("vo/$id.ogg").use { f ->
                MediaPlayer().also { mp ->
                    mp.setDataSource(f.fileDescriptor, f.startOffset, f.length); mp.prepare()
                    // Behind the player, this one only keeps the time, and just enough of the voice to be understood.
                    if (placed(id)) mp.setVolume(UNDER, UNDER)
                    mp.start()
                }
            }
        }.onFailure { Log.w(Kit.TAG, "speech: $id has no recording") }.getOrNull()
        silent = player == null
        left = player?.let { it.duration / 1000f + 0.25f } ?: (1.0f + text.length * 0.055f)
        length = left
    }

    fun update(dt: Float) {
        if (held) hold(false)
        if (caption == null) return
        clock += dt; left -= dt
        // The clock ends a line, not the player's own report: a player that stalls must not stop the game.
        if (left <= 0f) stop()
    }

    /** 0..1: how loud she is now. */
    fun level(): Float {
        if (caption == null) return 0f
        if (silent) return if (left > 0.6f) 0.35f + 0.35f * kotlin.math.sin(clock * 17f) else 0f
        val e = env[id] as? String ?: return 0f
        val i = runCatching { player!!.currentPosition / 50 }.getOrDefault((clock * 20).toInt())
        return (e.getOrNull(i)?.digitToIntOrNull() ?: 0) / 9f
    }

    fun hold(on: Boolean) {
        if (on == held) return
        held = on
        runCatching { if (on) player?.pause() else player?.start() }
        holdPlaced(on)
    }

    fun stop() { hush(); runCatching { player?.stop() }; runCatching { player?.release() }; player = null; caption = null; left = 0f }

    private companion object { const val UNDER = 0.08f }
}
