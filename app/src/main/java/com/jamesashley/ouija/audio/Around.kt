package com.jamesashley.ouija.audio

import android.util.Log
import com.jamesashley.ouija.core.Haunt
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.place
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ObjectAudioComponent
import com.pico.spatial.core.ecs.audio.AudioPlayerController
import com.pico.spatial.core.ecs.resource.AudioResource
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Sounds that have a place in the room (the SDK's Object Audio, so they stay where they are as the head turns), and the
 * one who makes them: as [dread] rises, steps, nails, weeping and whispers behind the player, and now and then a breath in
 * the ear. The files are mono, in assets/sfx3d.
 */
class Around(private val ctx: SceneContext) {
    var dread = 0f
    /** The playthrough: what the room sounds of, and how hard (core's [Haunt]). */
    var run = 1
    var gentle = false
    private class Source(val e: Entity) { var player: AudioPlayerController? = null; var left = 0f; var ear = 0f; var with: (() -> Vector3)? = null; var walk: Pair<Vector3, Vector3>? = null; var age = 0f; var long = 1f }
    private val sources = List(8) { Source(Entity().apply { components.set(ObjectAudioComponent()) }.place(Vector3(0f, 1f, 0f)).also { ctx.root.addChild(it) }) }
    private val sounds = HashMap<String, AudioResource>()
    private val rnd = Random(System.nanoTime())
    private var wait = 14f
    private var breathed = 60f
    private var last = ""

    init {
        ctx.scope.launch {
            val found = withContext(Dispatchers.IO) { LONG.keys.mapNotNull { n ->
                runCatching { n to AudioResource.load(n, "asset://sfx3d/$n.ogg", LoadType.FROM_ASSETS) }.onFailure { Log.w(Kit.TAG, "around: no $n ($it)") }.getOrNull()
            } }
            sounds.putAll(found)
            Log.i(Kit.TAG, "around: ${sounds.size} of ${LONG.size} sounds")
        }
    }

    /** Plays [name] at [at] (root frame), moving to [to] while it lasts. */
    fun play(name: String, at: Vector3, volume: Float = 1f, to: Vector3? = null) { start(name, at, volume, to, 0f) }

    /** Plays [name] from a thing that moves: [at] is where it is, each frame. */
    fun follow(name: String, volume: Float, at: () -> Vector3) { start(name, at(), volume, null, 0f)?.with = at }

    /** A breath in the left (-1) or right (+1) ear, which goes with the head. */
    fun breathe(side: Float = if (rnd.nextBoolean()) 1f else -1f) { start("blow", ear(side), if (gentle) 0.45f else 0.9f, null, side); breathed = 0f }

    /** Lines of hers that will be spoken from a place in the room, by id. */
    private val voices = HashMap<String, AudioResource>()
    private val mouth = Source(Entity().apply { components.set(ObjectAudioComponent()) }.place(Vector3(0f, 1f, 0f)).also { ctx.root.addChild(it) })
    /** Where she speaks from while she is not to be seen; null: nowhere in particular, as in every other lesson. */
    var voice: (() -> Vector3)? = null

    /** Reads the recordings of the lines [ids], those there are. */
    fun fetchVoices(ids: List<String>) { ctx.scope.launch {
        val found = withContext(Dispatchers.IO) { ids.filter { it !in voices }.mapNotNull { n -> runCatching { n to AudioResource.load("vo-$n", "asset://vo/$n.ogg", LoadType.FROM_ASSETS) }.onFailure { Log.w(Kit.TAG, "around: no voice $n ($it)") }.getOrNull() } }
        voices.putAll(found)
        Log.i(Kit.TAG, "around: ${voices.size} lines to be spoken in place")
    } }

    /** Speaks the line [id] from [voice], and is true; or false if it is not to come from there, or cannot. */
    fun speak(id: String): Boolean {
        hush()
        val at = voice ?: return false; val r = voices[id] ?: return false
        mouth.e.move(at())
        mouth.player = runCatching { mouth.e.playAudio(r).also { it.setVolume(1f) } }.onFailure { Log.w(Kit.TAG, "around: $id failed ($it)") }.getOrNull()
        return mouth.player != null
    }
    fun hush() { runCatching { mouth.player?.stop(); mouth.player?.close() }; mouth.player = null }
    fun holdVoice(on: Boolean) { runCatching { if (on) mouth.player?.pause() else mouth.player?.resume() } }

    private fun ear(side: Float): Vector3 {
        // The right of a heading y is (cos y, -sin y); the mouth is just behind the ear.
        val x = cos(ctx.yaw) * side * 0.16f + sin(ctx.yaw) * 0.07f; val z = -sin(ctx.yaw) * side * 0.16f + cos(ctx.yaw) * 0.07f
        return Vector3(ctx.eye.x + x, ctx.eye.y - 0.01f, ctx.eye.z + z)
    }

    /** As in [Sounds]. */
    var muted = false

    private fun start(name: String, at: Vector3, volume: Float, to: Vector3?, side: Float): Source? {
        if (muted) return null
        val r = sounds[name] ?: return null
        val s = sources.firstOrNull { it.left <= 0f } ?: return null
        s.e.move(at)
        s.ear = side; s.walk = to?.let { at to it }; s.age = 0f; s.long = LONG.getValue(name); s.left = s.long + 0.3f
        s.player = runCatching { s.e.playAudio(r).also { it.setVolume(volume.coerceIn(0f, 1f)) } }.onFailure { Log.w(Kit.TAG, "around: $name failed ($it)") }.getOrNull()
        return s
    }

    /** A point [away] metres off, [aside] radians round from where the player faces (PI: straight behind). */
    private fun round(aside: Float, away: Float, up: Float): Vector3 {
        val h = ctx.yaw + aside
        return Vector3(ctx.eye.x - sin(h) * away, ctx.floor + up, ctx.eye.z - cos(h) * away)
    }

    /** Somewhere on a real wall of the room within [reach] metres, at [up] off the floor, or null if none is known. */
    private fun wall(reach: Float, up: Float): Vector3? = ctx.walls.spans(ctx.root).mapNotNull { w ->
        val along = (rnd.nextFloat() - 0.5f) * w.width * 0.8f
        Vector3(w.base.x + w.along.x * along, ctx.floor + up, w.base.z + w.along.z * along)
            .takeIf { kotlin.math.hypot(it.x - ctx.eye.x, it.z - ctx.eye.z) < reach }
    }.randomOrNull(rnd)

    private fun happen() {
        val may = buildList {
            for (s in Haunt.sounds(run)) if (dread > s.from || s.from == 0f) repeat(s.shares) { add(s.name) }
            if (dread > 0.25f && breathed > 75f - 35f * dread) { add("blow"); add("blow") }
        }.filter { it != last }.ifEmpty { listOf("board") }
        val n = may.random(rnd)
        last = n
        haunt(n)
    }

    /** Makes the sound [n] where it belongs about the player, as dread has it now, or [volume] if given. */
    fun haunt(n: String, volume: Float? = null) {
        val side = if (rnd.nextBoolean()) 1f else -1f
        val back = side * (2.3f + rnd.nextFloat() * 0.8f)
        val v = volume ?: ((0.45f + 0.5f * dread) * Haunt.loud(run) * if (gentle) 0.6f else 1f)
        when (n) {
            "blow" -> breathe(side)
            // Somebody crosses behind the chair.
            "steps" -> play(n, round(side * 2.2f, 2.0f, 0.1f), v, round(side * -2.5f, 1.3f, 0.1f))
            "voices" -> play(n, round(side * 1.7f, 0.9f, 1.4f), v * 0.8f, round(side * 3.4f, 0.7f, 1.4f))
            "rattle" -> play(n, round(back, 0.9f, 1.5f), v)
            "weep" -> play(n, round(back, 2.8f, 0.7f), v)
            // Right behind, as loud as it gets: the one meant to make them jump. Gentle, it is only a door somewhere.
            "bang" -> play(n, round(side * 2.9f, 2.4f, 1.0f), if (gentle) 0.45f else 1f)
            // From far behind up to the back of the chair, and there it stops.
            "approach" -> play(n, round(back, 3.2f, 0.1f), v, round(side * 2.9f, 0.55f, 0.1f))
            // In the walls, the window, the door: on a wall the scan knows, if there is one.
            "walls", "knock", "glass" -> play(n, wall(4f, if (n == "walls") 0.4f + rnd.nextFloat() * 1.6f else 1.2f) ?: round(back, 2.6f, 1.2f), v)
            // Across the floor under the chair, from one side to the other.
            "skitter" -> play(n, round(side * 1.3f, 1.1f, 0.02f), v, round(side * -1.9f, 1.2f, 0.02f))
            "slither" -> play(n, round(side * 2.6f, 0.35f, 0.0f), v, round(side * 3.3f, 0.25f, 0.0f))
            "ball" -> play(n, round(back, 3.4f, 0.03f), v, round(side * 0.4f, 0.45f, 0.03f))
            "above" -> play(n, round(side * 1.2f, 1.6f, 2.6f), v, round(side * -2.6f, 1.4f, 2.6f))
            "wings" -> play(n, round(side * 2.6f, 1.2f, 2.3f), v, round(side * -0.6f, 2.5f, 2.6f))
            "click" -> start(n, ear(side), v.coerceAtLeast(0.7f), null, side)
            "growl", "pant" -> play(n, round(back, 0.9f, 0.6f), v)
            // The Devil of the card, too big for the room: behind the chair and over the head, shifting from foot to foot.
            "chains" -> { val up = ctx.eye.y - ctx.floor + 0.9f; play(n, round(PI.toFloat() + side * 0.35f, 1.6f, up), v, round(PI.toFloat() - side * 0.35f, 1.4f, up)) }
            "clap" -> play(n, round(back, 2.6f, 1.4f), v)
            else -> play(n, round(back, 2.3f, if (n == "board") 0.05f else 1.2f), v)
        }
        Log.i(Kit.TAG, "around: $n")
    }

    /** One frame. [talking]: Koko is speaking; nothing new starts over her. */
    fun update(dt: Float, talking: Boolean) {
        breathed += dt
        if (mouth.player != null) voice?.let { mouth.e.move(it()) }
        for (s in sources) if (s.left > 0f) {
            s.left -= dt; s.age += dt
            if (s.ear != 0f) s.e.move(ear(s.ear))
            s.with?.let { s.e.move(it()) }
            s.walk?.let { (a, b) -> val k = (s.age / s.long).coerceIn(0f, 1f); s.e.move(Vector3(a.x + (b.x - a.x) * k, a.y + (b.y - a.y) * k, a.z + (b.z - a.z) * k)) }
            if (s.left <= 0f) { runCatching { s.player?.stop(); s.player?.close() }; s.player = null; s.ear = 0f; s.walk = null; s.with = null }
        }
        if (dread <= 0f) return
        wait -= dt
        if (wait > 0f || talking) return
        happen()
        wait = (26f - 17f * dread) * (0.6f + rnd.nextFloat() * 0.8f) * Haunt.pace(run) * if (gentle) 1.7f else 1f
    }

    fun quiet() { hush(); for (s in sources) { runCatching { s.player?.stop(); s.player?.close() }; s.player = null; s.left = 0f; s.with = null; s.walk = null; s.ear = 0f } }

    private companion object {
        /** Every sound and how long it lasts, seconds. */
        val LONG = mapOf("blow" to 2.5f, "steps" to 3.6f, "scratch" to 4.0f, "weep" to 5.7f, "rattle" to 2.4f, "voices" to 3.5f, "board" to 1.5f, "drip" to 5.5f, "scan" to 5.8f, "seal" to 1.6f, "salt" to 6.3f,
            "bang" to 2.0f, "walls" to 4.3f, "skitter" to 2.0f, "slither" to 1.9f, "approach" to 4.5f, "click" to 0.4f, "knock" to 2.7f, "hum" to 4.7f,
            "wings" to 1.5f, "growl" to 2.7f, "pant" to 2.1f, "clap" to 1.5f, "ball" to 4.3f, "creak" to 3.8f, "above" to 4.2f, "musicbox" to 5.0f, "glass" to 1.7f,
            "scream" to 1.6f, "jaw" to 1.3f, "nape" to 3.5f, "nails" to 1.8f,
            // What the figures are heard by, and the picture breaking as one becomes another.
            "tick" to 2.0f, "wet" to 2.5f, "wheeze" to 2.5f, "moan" to 2.0f, "drag" to 1.9f, "flicker" to 0.8f,
            // The barred door.
            "pound" to 0.9f, "bend" to 2.4f,
            // The Devil on the card.
            "chains" to 6.2f)
    }
}
