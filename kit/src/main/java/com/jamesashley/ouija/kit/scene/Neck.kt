package com.jamesashley.ouija.kit.scene

import android.content.Context
import android.net.Uri
import android.util.Log
import com.jamesashley.ouija.kit.Kit
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ObjectAudioComponent
import com.pico.spatial.core.ecs.audio.AudioPlayerController
import com.pico.spatial.core.ecs.audio.Directivity
import com.pico.spatial.core.ecs.audio.DistanceAttenuationMode
import com.pico.spatial.core.ecs.resource.AudioResource
import com.pico.spatial.core.math.Vector3
import java.io.File

/**
 * The static's "haptic" (after Magic Leap's Tonandi): a very low thump placed at the base of the player's skull, a
 * little behind and below the ears, so a touch is felt in the neck more than heard.
 *
 * One spatial source ([ObjectAudioComponent]) that follows the head, and one player per strength, made once and
 * replayed: the SDK's notes warn that making a new player for each short effect drops frames.
 * [ready] false (loading failed): the caller falls back to the flat thump in [the app's sounds].
 */
class Neck(private val root: Entity, private val context: Context) {
    private val source = Entity()
    private val players = arrayOfNulls<AudioPlayerController>(3)
    var ready = false
        private set

    /**
     * The static's loops (see [the app's sounds.staticFiles]): the contact's buzz and the hiss and crackle
     * bed, plain and harsh, all from a second source that follows the fingertip (the thumps stay at the neck).
     */
    private val sizzleSource = Entity()
    private val loops = arrayOfNulls<Loop>(4)

    private class Loop(val player: AudioPlayerController, val name: String) {
        var on = false
        /** [volume] 0 stops it. False if the player refused (use the fallback). */
        fun set(volume: Float, rate: Float): Boolean = runCatching {
            if (volume < 0.005f) {
                if (on) { player.stop(); on = false; Log.i(Kit.TAG, "static: $name off") }
                return@runCatching true
            }
            player.setVolume(volume.coerceIn(0f, 1f))
            player.setPlaybackSpeed(rate.coerceIn(0.5f, 2f))
            if (!on) { on = player.play(); if (on) Log.i(Kit.TAG, "static: $name on") }
            on
        }.getOrDefault(false)
    }

    fun build(files: List<String>, staticFiles: List<String> = emptyList()) {
        runCatching {
            // Omnidirectional, no fall-off with distance, dry (no room reverb: it is inside the player, not in the room).
            source.components.set(dry())
            root.addChild(source)
            files.forEachIndexed { k, path ->
                val res = AudioResource.load("neck$k", Uri.fromFile(File(path)), context)
                players[k] = source.prepareAudio(res)
            }
            ready = players.all { it != null }
            Log.i(Kit.TAG, "neck: spatial thump ready=$ready")
        }.onFailure { Log.w(Kit.TAG, "neck: spatial thump unavailable, flat fallback: $it") }
        if (staticFiles.size < 4) return
        runCatching {
            sizzleSource.components.set(dry())
            root.addChild(sizzleSource)
            val names = listOf("buzz", "harsh buzz", "sizzle", "harsh sizzle")
            // All four at the fingertip (second pass): the contact's buzz too, so the touch sounds where it is felt.
            staticFiles.forEachIndexed { k, path ->
                val res = AudioResource.load("static$k", Uri.fromFile(File(path)), context)
                val p = sizzleSource.prepareAudio(res)
                p.setLoop(true)
                loops[k] = Loop(p, names[k])
            }
            Log.i(Kit.TAG, "neck: spatial static ready=${loops.all { it != null }}")
        }.onFailure { Log.w(Kit.TAG, "neck: spatial static unavailable, flat fallback: $it") }
    }

    /** The touch's grains (see [the app's sounds.grainFiles]), each played from the fingertip. */
    private val grainSource = Entity()
    private val grains = ArrayList<List<AudioPlayerController>>()
    private val lastGrain = IntArray(4) { -1 }
    private val rnd = java.util.Random(23)

    fun buildGrains(files: List<List<String>>) {
        runCatching {
            grainSource.components.set(dry())
            root.addChild(grainSource)
            for ((kind, takes) in files.withIndex()) grains += takes.mapIndexed { k, path ->
                grainSource.prepareAudio(AudioResource.load("grain${kind}_$k", Uri.fromFile(File(path)), context))
            }
            Log.i(Kit.TAG, "neck: ${grains.sumOf { it.size }} touch grains ready at the fingertip")
        }.onFailure { grains.clear(); Log.w(Kit.TAG, "neck: touch grains unavailable, flat fallback: $it") }
    }

    /**
     * A grain of [kind] (0 tick, 1 snap, 2 discharge, 3 the arc snapping) at [at], dry, at [volume]: never the take
     * played last, at a random pitch. False if it could not play (use the flat fallback).
     */
    fun grain(kind: Int, at: Vector3, volume: Float): Boolean {
        val takes = grains.getOrNull(kind) ?: return false
        if (takes.isEmpty()) return false
        var k = rnd.nextInt(takes.size)
        if (takes.size > 1 && k == lastGrain[kind]) k = (k + 1 + rnd.nextInt(takes.size - 1)) % takes.size
        lastGrain[kind] = k
        val p = takes[k]
        grainSource.move(at)
        return runCatching {
            if (p.isPlaying()) p.stop()
            p.setVolume(volume.coerceIn(0f, 1f))
            p.setPlaybackSpeed(0.86f + 0.32f * rnd.nextFloat())
            p.seekTo(0)
            p.play()
        }.getOrDefault(false)
    }

    private fun dry() = ObjectAudioComponent().apply {
        volume = 1f; reverbVolume = 0f; directivity = Directivity(0f, 0f)
        distanceAttenuationMode = DistanceAttenuationMode.FIXED
    }

    /**
     * The contact's buzz at the fingertip [at] at [volume] (0 stops it), pitched by [rate]; [harsh] for a security ball or a
     * honeypot (4 dB hotter). False if it could not play (use the flat fallback).
     */
    fun hum(volume: Float, rate: Float, harsh: Boolean, at: Vector3? = null): Boolean {
        val plain = loops[0] ?: return false
        val nasty = loops[1] ?: return false
        at?.let { sizzleSource.move(it) }
        return plain.set(if (harsh) 0f else volume, rate) and nasty.set(if (harsh) volume * HARSH_GAIN else 0f, rate)
    }

    /**
     * The hiss and crackle bed at [volume] (0 stops it) and [rate], from the fingertip [at]; [harsh] for a
     * security ball or a honeypot. It starts and stops with the beams. False if it could not play (use the fallback).
     */
    fun sizzle(volume: Float, rate: Float, at: Vector3?, harsh: Boolean): Boolean {
        val plain = loops[2] ?: return false
        val nasty = loops[3] ?: return false
        at?.let { sizzleSource.move(it) }
        return plain.set(if (harsh) 0f else volume, rate) and nasty.set(if (harsh) volume * 1.4f else 0f, rate)
    }

    /** Each frame: follow the head. Forward is (-sin yaw, 0, -cos yaw), so behind is (sin, 0, cos). */
    fun follow(eye: Vector3?, yaw: Float) {
        val e = eye ?: return
        source.move(Vector3(e.x + kotlin.math.sin(yaw) * BACK, e.y - DOWN, e.z + kotlin.math.cos(yaw) * BACK))
    }

    /** Thump [kind]: 0 a tick, 1 a snap, 2 a discharge. False if it could not play (use the fallback). */
    fun thump(kind: Int): Boolean {
        val p = players.getOrNull(kind) ?: return false
        return runCatching { if (p.isPlaying()) p.stop(); p.seekTo(0); p.play() }.getOrDefault(false)
    }

    companion object {
        /** The base of the skull from the eyes: about 9 cm back and 12 cm down. */
        const val BACK = 0.09f
        const val DOWN = 0.12f
    }
}

/** The harsh static loop is about 4 dB over the plain one. */
private const val HARSH_GAIN = 1.58f
