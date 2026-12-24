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
import kotlinx.coroutines.delay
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
    /** What share of the room's own sounds is heard ([Haunt.share]). */
    var share = 1f
    /** Before the Sight: the room says little. */
    var early = false
    private val sparing = Haunt.Sparing()
    private class Source(val e: Entity) { var player: AudioPlayerController? = null; var left = 0f; var ear = 0f; var with: (() -> Vector3)? = null; var walk: ((Float) -> Vector3)? = null; var age = 0f; var long = 1f }
    private val sources = List(14) { Source(Entity().apply { components.set(ObjectAudioComponent()) }.place(Vector3(0f, 1f, 0f)).also { ctx.root.addChild(it) }) }
    private val sounds = HashMap<String, AudioResource>()
    private val rnd = Random(System.nanoTime())
    private var wait = 14f
    private var breathed = 60f
    private val deck = Haunt.Deck(rnd)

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
    private var raps = 0
    /** One knock on wood; no two running are the same. */
    fun rap(at: Vector3, volume: Float) { raps++; play("rap${1 + raps % 3}", at, volume) }

    private class Told { var next = 0f; var n = 0; var asked = 0f }
    private val told = HashMap<String, Told>()
    private var clock = 0f
    private var over = false
    /**
     * The house rule: whatever can be looked at straight is heard as well, from where it is. Called each frame while [who] is
     * to be seen: one of [names] by turns, about every [every] seconds, following [at]; the first after [first]. Quieter while
     * Koko speaks. What is silent is so on purpose, and is on the list in AGENTS.md.
     */
    fun presence(who: String, dt: Float, names: List<String>, every: Float, volume: Float, first: Float = 0.6f, at: () -> Vector3) {
        val t = told.getOrPut(who) { Told().also { it.next = first; it.asked = clock } }
        if (clock - t.asked > 1f) { t.next = first; t.n = 0 }
        t.asked = clock; t.next -= dt
        if (t.next > 0f) return
        t.next = every * (0.85f + 0.3f * rnd.nextFloat())
        if (t.n == 0) Log.i(Kit.TAG, "around: $who is heard")
        follow(names[t.n++ % names.size], volume * (if (gentle) 0.45f else 1f) * if (over) 0.55f else 1f, at)
    }

    /** Plays [name] from a thing that moves: [at] is where it is, each frame. */
    fun follow(name: String, volume: Float, at: () -> Vector3) { start(name, at(), volume, null, 0f)?.with = at }

    /**
     * Plays [name] going round the player's head while it lasts: from [from] to [to] radians of the way they face now (to the
     * left; PI is straight behind), [away] metres off and [up] metres over the floor, each at a share 0..1 of the way.
     */
    fun circle(name: String, volume: Float, from: Float, to: Float, away: (Float) -> Float, up: (Float) -> Float) {
        // The way they faced stays: whoever turns to look finds it was where they heard it.
        val yaw = ctx.yaw
        fun at(k: Float): Vector3 { val h = yaw + from + (to - from) * k; val d = away(k); return Vector3(ctx.eye.x - sin(h) * d, ctx.floor + up(k), ctx.eye.z - cos(h) * d) }
        start(name, at(0f), volume, null, 0f)?.walk = ::at
    }

    /** Somebody goes by right behind them: [name], from the ear on [side] (1: the left) round the back of the head to the other. */
    fun pass(name: String, volume: Float, side: Float = if (rnd.nextBoolean()) 1f else -1f, away: Float = 0.5f, up: Float = ctx.eye.y - ctx.floor - 0.05f) {
        val half = PI.toFloat() / 2
        circle(name, volume, side * half * 0.9f, side * half * 3.1f, { k -> away * (1f - 0.18f * sin(k * PI.toFloat())) }, { up })
        Log.i(Kit.TAG, "around: $name goes by behind, from the ${if (side > 0f) "left" else "right"}")
    }

    /** What comes up to the shock, going round and in, and stops short of it. */
    fun rise(volume: Float) = circle("riser", volume, PI.toFloat() * 0.8f, -PI.toFloat() * 1.2f, { k -> 1.9f - 1.5f * k }, { k -> ctx.eye.y - ctx.floor + 0.5f - 0.5f * k })

    /** From every side at once, a different sound from each, so that there is nowhere it comes from. */
    fun shock() {
        val up = ctx.eye.y - ctx.floor; val half = PI.toFloat() / 2
        start("shock1", round(0f, 0.5f, up - 0.5f), 1f, null, 0f)
        start("shock2", round(half * 0.8f, 0.45f, up), 0.9f, null, 0f)
        start("shock3", round(-half * 0.8f, 0.45f, up), 0.9f, null, 0f)
        start("shock4", round(PI.toFloat(), 0.4f, up), 1f, null, 0f)
        start("shock5", Vector3(ctx.eye.x, ctx.eye.y + 0.7f, ctx.eye.z), 0.9f, null, 0f)
        Log.i(Kit.TAG, "around: the shock, ${sources.count { it.left > 0f }} at once")
    }
    /** And what is left of it, twice round and away. */
    fun whirl() = circle("whirl", 0.9f, PI.toFloat() * 0.4f, PI.toFloat() * 4.4f, { k -> 0.4f + 2.2f * k * k }, { k -> ctx.eye.y - ctx.floor + 0.6f * k })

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
        // Only the fox's lines have these; the others are not looked for.
        val deep = withContext(Dispatchers.IO) {
            val there = runCatching { ctx.context.assets.list("vo_deep") }.getOrNull().orEmpty().toSet()
            ids.flatMap { listOf("${it}_low", "${it}_hiss") }.filter { "$it.ogg" in there && it !in voices }
                .mapNotNull { n -> runCatching { n to AudioResource.load("vo-$n", "asset://vo_deep/$n.ogg", LoadType.FROM_ASSETS) }.onFailure { Log.w(Kit.TAG, "around: no $n ($it)") }.getOrNull() }
        }
        voices.putAll(deep)
        Log.i(Kit.TAG, "around: ${voices.size} lines to be spoken in place")
    } }

    /** Says the line [id] from close behind the player's left shoulder, whoever else is speaking. */
    fun beneath(id: String) {
        fetchVoices(listOf(id))
        ctx.scope.launch {
            var waited = 0
            while (id !in voices && waited < 1500) { delay(50); waited += 50 }
            val r = voices[id] ?: return@launch
            chorus[0].e.move(round(2.6f, 0.45f, ctx.eye.y - ctx.floor - 0.05f))
            chorus[0].player = runCatching { chorus[0].e.playAudio(r).also { it.setVolume(if (gentle) 0.4f else 0.8f) } }.onFailure { Log.w(Kit.TAG, "around: $id failed ($it)") }.getOrNull()
        }
    }

    /** Speaks the line [id] from [voice], and is true; or false if it is not to come from there, or cannot. */
    fun speak(id: String): Boolean {
        hush()
        val at = voice ?: return false; val r = voices[id] ?: return false
        mouth.e.move(at())
        mouth.player = runCatching { mouth.e.playAudio(r).also { it.setVolume(1f) } }.onFailure { Log.w(Kit.TAG, "around: $id failed ($it)") }.getOrNull()
        if (mouth.player != null) surround(id)
        return mouth.player != null
    }

    /** Two that say it after the fox from behind the player, left and right, and one whispering it round their head. */
    private val chorus = List(3) { Source(Entity().apply { components.set(ObjectAudioComponent()) }.place(Vector3(0f, 1f, 0f)).also { ctx.root.addChild(it) }) }
    private var spoken = 0f
    private fun surround(id: String) {
        val low = voices["${id}_low"] ?: return; val hiss = voices["${id}_hiss"] ?: return
        spoken = 0f; ring()
        for ((i, c) in chorus.withIndex()) c.player = runCatching { c.e.playAudio(if (i < 2) low else hiss).also { it.setVolume((if (i < 2) 0.6f else 0.8f) * if (gentle) 0.4f else 1f) } }
            .onFailure { Log.w(Kit.TAG, "around: $id's double failed ($it)") }.getOrNull()
        Log.i(Kit.TAG, "around: $id from all round, ${chorus.count { it.player != null }} behind the fox")
    }

    /** Where they are now: the two keep to the back of the head, the whisper goes round it, close by one ear and then far off. */
    private fun ring() {
        val up = ctx.eye.y - ctx.floor
        chorus[0].e.move(round(2.2f, 1.1f, up - 0.35f)); chorus[1].e.move(round(-2.2f, 1.1f, up - 0.35f))
        chorus[2].e.move(round(PI.toFloat() * 0.5f + spoken * TURN, 0.95f - 0.65f * cos(spoken * TURN * 1.5f), up + 0.15f * sin(spoken)))
    }

    private val speakers get() = chorus + mouth
    fun hush() { for (s in speakers) { runCatching { s.player?.stop(); s.player?.close() }; s.player = null } }
    fun holdVoice(on: Boolean) { for (s in speakers) runCatching { if (on) s.player?.pause() else s.player?.resume() } }

    private fun ear(side: Float): Vector3 {
        // The right of a heading y is (cos y, -sin y); the mouth is just behind the ear.
        val x = cos(ctx.yaw) * side * 0.16f + sin(ctx.yaw) * 0.07f; val z = -sin(ctx.yaw) * side * 0.16f + cos(ctx.yaw) * 0.07f
        return Vector3(ctx.eye.x + x, ctx.eye.y - 0.01f, ctx.eye.z + z)
    }

    /** As in [Sounds]. */
    var muted = false

    private fun start(name: String, at: Vector3, volume: Float, to: Vector3?, side: Float): Source? {
        if (muted) return null
        val r = sounds[name] ?: return null.also { Log.w(Kit.TAG, "around: no sound $name") }
        val s = sources.firstOrNull { it.left <= 0f } ?: return null.also { Log.w(Kit.TAG, "around: nothing free for $name") }
        s.e.move(at)
        s.ear = side; s.walk = to?.let { b -> { k -> Vector3(at.x + (b.x - at.x) * k, at.y + (b.y - at.y) * k, at.z + (b.z - at.z) * k) } }; s.age = 0f; s.long = LONG.getValue(name); s.left = s.long + 0.3f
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
        }.ifEmpty { listOf("board") }
        haunt(deck.draw(may))
    }

    /** Makes the sound [n] where it belongs about the player, as dread has it now, or [volume] if given. */
    fun haunt(n: String, volume: Float? = null) {
        val side = if (rnd.nextBoolean()) 1f else -1f
        val back = side * (2.3f + rnd.nextFloat() * 0.8f)
        val v = volume ?: ((0.45f + 0.5f * dread) * Haunt.loud(run) * if (gentle) 0.6f else 1f)
        when (n) {
            "blow" -> breathe(side)
            // Somebody crosses behind the chair: from one ear to the other, close, and as near as it is their own height.
            "steps" -> pass(n, v, side, 1.1f, 0.15f)
            "pass" -> pass(n, v.coerceAtLeast(0.6f), side, 0.55f)
            "run" -> pass(n, v.coerceAtLeast(0.6f), side, 0.9f, 0.3f)
            "voices" -> pass(n, v * 0.8f, side, 0.35f)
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
            "slither" -> pass(n, v, side, 0.5f, 0.05f)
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
        breathed += dt; clock += dt; over = talking
        if (mouth.player != null) voice?.let { mouth.e.move(it()) }
        if (chorus[2].player != null) { spoken += dt; ring() }
        for (s in sources) if (s.left > 0f) {
            s.left -= dt; s.age += dt
            if (s.ear != 0f) s.e.move(ear(s.ear))
            s.with?.let { s.e.move(it()) }
            s.walk?.let { s.e.move(it((s.age / s.long).coerceIn(0f, 1f))) }
            if (s.left <= 0f) { runCatching { s.player?.stop(); s.player?.close() }; s.player = null; s.ear = 0f; s.walk = null; s.with = null }
        }
        if (dread <= 0f) return
        wait -= dt
        if (wait > 0f || talking) return
        if (sparing.next(share)) happen() else Log.i(Kit.TAG, "around: one left out")
        wait = (26f - 17f * dread) * (0.6f + rnd.nextFloat() * 0.8f) * Haunt.pace(run) * (if (early) Haunt.EARLY else 1f) * if (gentle) 1.7f else 1f
    }

    fun quiet() { hush(); for (s in sources) { runCatching { s.player?.stop(); s.player?.close() }; s.player = null; s.left = 0f; s.with = null; s.walk = null; s.ear = 0f } }

    private companion object {
        /** Radians a second the whisper goes round the head: once in seven seconds. */
        const val TURN = 0.9f
        /** Every sound and how long it lasts, seconds. */
        val LONG = mapOf("joint1" to 2.2f, "joint2" to 2.2f, "joint3" to 2.2f, "tips" to 1.0f, "blow" to 2.5f, "steps" to 3.6f, "scratch" to 4.0f, "weep" to 5.7f, "rattle" to 2.4f, "voices" to 3.5f, "board" to 1.5f, "drip" to 5.5f, "scan" to 5.8f, "seal" to 1.6f, "salt" to 6.3f,
            "bang" to 2.0f, "walls" to 4.3f, "skitter" to 2.0f, "slither" to 1.9f, "approach" to 4.5f, "click" to 0.4f, "knock" to 2.7f, "hum" to 4.7f,
            "wings" to 1.5f, "growl" to 2.7f, "pant" to 2.1f,
            // The dog of the fifth playthrough, round by round, and beaten; and the fire of the sign and the bolt (tools/art/battle.py).
            "dog_growl1" to 3.5f, "dog_growl2" to 3.3f, "dog_growl3" to 2.6f, "dog_bark1" to 1.4f, "dog_bark2" to 2.1f, "dog_bark3" to 1.5f, "dog_yelp" to 2.7f, "dog_whimper1" to 3.7f, "dog_whimper2" to 3.0f,
            "blaze" to 3.2f, "fireburst" to 2.2f, "suck" to 8.2f, "salt_take" to 0.42f, "salt_throw" to 0.8f,
            "clap" to 1.5f, "ball" to 4.3f, "creak" to 3.8f, "above" to 4.2f, "musicbox" to 5.0f, "glass" to 1.7f,
            "scream" to 1.6f, "jaw" to 1.3f, "nape" to 3.5f, "nails" to 1.8f, "palm" to 0.9f, "squeak" to 2.4f, "letin1" to 3.7f, "letin2" to 10.4f, "thanks" to 2.0f,
            // What the figures are heard by, and the picture breaking as one becomes another.
            "tread1" to 3.4f, "tread2" to 3.4f, "sleeve1" to 1.4f, "sleeve2" to 1.5f, "lion1" to 2.4f, "lion2" to 1.8f, "lion3" to 2.2f, "lion_roar" to 3.0f, "lion_roar2" to 3.2f, "lion_roar3" to 3.2f, "hoof1" to 0.55f, "hoof2" to 0.55f, "hoof3" to 0.55f, "hoof4" to 0.55f, "rush1" to 1.0f, "rush2" to 1.0f, "rush3" to 1.0f, "robe1" to 2.7f, "robe2" to 2.9f,
            "tick" to 2.0f, "wet" to 2.5f, "wheeze" to 2.5f, "moan" to 2.0f, "drag" to 1.9f, "flicker" to 0.8f,
            // Each figure's own call (tools/art/calls.py).
            "call_bent1" to 2.3f, "call_bent2" to 2.4f, "call_bride1" to 2.5f, "call_bride2" to 2.7f, "call_crawl1" to 2.5f, "call_crawl2" to 2.8f, "call_creep1" to 3.0f, "call_creep2" to 3.2f, "call_hands1" to 2.5f, "call_hands2" to 2.7f, "call_lilith1" to 1.8f, "call_lilith2" to 1.9f, "call_old1" to 2.4f, "call_old2" to 2.6f, "call_pazuzu1" to 1.7f, "call_pazuzu2" to 1.9f, "call_sewn1" to 2.0f, "call_sewn2" to 2.2f, "call_shroud1" to 2.3f, "call_shroud2" to 2.4f, "call_sit1" to 2.1f, "call_sit2" to 2.2f, "call_tall1" to 2.7f, "call_tall2" to 2.9f, "call_veil1" to 2.6f, "call_veil2" to 2.8f, "call_widow1" to 2.5f, "call_widow2" to 2.8f, "call_witch1" to 2.8f, "call_witch2" to 3.0f,
            // The barred door.
            "pound" to 1.6f, "bend" to 2.4f,
            // The Devil on the card.
            "chains" to 6.2f,
            // The poppet and who it was, the button and who that was, the boy under the table, and what comes out of the wall.
            "cryfar" to 2.0f, "crynear" to 1.5f, "gasp" to 1.0f, "press" to 0.8f, "fall" to 2.1f, "mew" to 1.6f, "bell" to 1.1f, "rap1" to 0.4f, "rap2" to 0.4f, "rap3" to 0.4f, "claps1" to 1.5f, "claps2" to 1.6f, "claps3" to 1.5f, "taps" to 1.1f, "spiders" to 9.6f, "shears" to 4.7f,
            // The seal's own beat, the mouth in the ceiling, and hers (tools/art/deep.py).
            "throb" to 1.2f, "maw1" to 10.5f, "maw2" to 10.5f, "maw3" to 10.5f, "drool1" to 3.5f, "drool2" to 4.0f,
            // Going by behind; and the shock at the end of the basement, one for each side.
            "pass" to 4.4f, "run" to 2.0f, "riser" to 1.8f, "shock1" to 2.4f, "shock2" to 2.4f, "shock3" to 2.4f, "shock4" to 2.4f, "shock5" to 2.4f, "whirl" to 2.6f,
            // The second playthrough's seance, its tentacles, and the weather in the attic's window.
            "tambourine" to 7.7f, "violin" to 7.6f, "horn" to 4.5f, "crash" to 1.8f, "beside1" to 2.7f, "beside2" to 4.2f, "slime" to 7.3f, "gurgle" to 7.5f, "slurp" to 4.1f,
            "rain" to 9.0f, "thunder" to 9.0f, "dust" to 3.6f, "knife" to 0.9f, "teeth" to 4.0f)
    }
}
