package com.jamesashley.ouija.acts

import android.util.Log
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.audio.Sounds
import com.jamesashley.ouija.board.BoardSet
import com.jamesashley.ouija.breach.Breach
import com.jamesashley.ouija.breach.tornBoards
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.scene.MeshBuilder
import com.jamesashley.ouija.kit.scene.Puffs
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.TAU
import com.jamesashley.ouija.kit.scene.X_AXIS
import com.jamesashley.ouija.kit.scene.card
import com.jamesashley.ouija.kit.scene.ease
import com.jamesashley.ouija.kit.scene.flat
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.yawQuat
import com.jamesashley.ouija.unseen.Ghosts
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The fifth playthrough: every way through that the earlier ones opened, all at once in the player's own room (the cellar
 * in the floor, the hatch in the ceiling, the mirror, the paper door), and the three who came through them, looking on.
 * Before that [Buer] only rolls along the foot of the walls now and then, and is gone when looked at.
 */
class Openings(private val ctx: SceneContext, private val table: BoardSet, private val sounds: Sounds, private val around: Around,
               private val ghosts: Ghosts, private val gentle: () -> Boolean, private val angle: (Vector3) -> Float) {
    private class Hole(val breach: Breach, val at: Vector3) { var due = -1f; var opened = false }
    private val holes = ArrayList<Hole>()
    private val smoke = Puffs(12, Vector3(0f, 1.2f, 0f), Vector3(4f, 3f, 4f), "openings-smoke")
    private val buer = Buer(ctx, around, gentle)
    private var bird: Ghosts.Film? = null
    private var her: Ghosts.Film? = null
    private var here = 0f
    /** How much light there is on those who look on, 0 to 1: in a fight they are only shapes in the dark. */
    var shade = 1f
    private var watching = false
    private var fleeing = -1f
    private var clock = 0f
    private var lap = 0f
    private var laps = false
    private var blank = true

    init { ctx.wear(smoke.mesh, Shaders.params("Puff") { set("VeinGain", 0f); set("Drift", 0.1f) }?.material, -44f) }

    /** Where the dog comes up. */
    val below get() = table.world(Vector3(FLOOR.x, ctx.floor - table.at.y, FLOOR.z))

    /**
     * Boarded sides going off into the dark (tools/art/stills.py, boards), the snapped boards and joists of the house round
     * the top of them ([wood], as in the ceiling's throat), and the rungs of a ladder, each darker than the last.
     */
    private fun shaft(b: Breach, t: TextureResource, wood: TextureResource?, seed: Int, r: Float, g: Float, l: Float) {
        fun lit(k: Float, of: TextureResource?) = UnlitMaterial.create().apply { of?.let { setBaseColorTexture(it) }; setBaseColor(Color4(r * k, g * k, l * k, 1f)); setCullingMode(MaterialCullingMode.NONE); setApplyToneMapping(false) }
        val rnd = kotlin.random.Random(seed); val splinters = MeshBuilder()
        // Made for a hole twice as wide as these.
        val rim = Entity().place(Vector3(0f, 0f, 0f), scale = 0.5f)
        rim.addChild(meshEntity("shaft-boards", lit(0.60f, wood)) { tornBoards(this, splinters, rnd, -0.03f, 0.06f, 0.17f, false) }.place(Vector3(0f, 0f, 0f)))
        rim.addChild(meshEntity("shaft-joists", lit(0.34f, wood)) { tornBoards(this, splinters, rnd, -0.12f, 0.20f, 0.46f, true) }.place(Vector3(0f, 0f, 0f)))
        rim.addChild(meshEntity("shaft-splinters", lit(0.95f, wood), splinters).place(Vector3(0f, 0f, 0f)))
        b.world.addChild(rim)
        for (n in 0 until RUNGS) {
            val z = -0.34f - 0.30f * n; val k = 0.62f * (1f - n / RUNGS.toFloat()).let { it * it }
            b.world.addChild(meshEntity("shaft-rung$n", lit(k, wood)) {
                rod(Vector3(-0.20f, 0.30f, z), Vector3(0.20f, 0.30f, z), 0.028f)
                for (x in floatArrayOf(-0.21f, 0.21f)) rod(Vector3(x, 0.30f, z + 0.16f), Vector3(x, 0.30f, z - 0.15f), 0.040f)
            }.place(Vector3(0f, 0f, 0f)))
        }
        val h = 0.50f; val c = listOf(-h to -h, h to -h, h to h, -h to h); val deep = -3.4f
        val m = UnlitMaterial.create().apply { setBaseColorTexture(t); setBaseColor(Color4(r, g, l, 1f)); setCullingMode(MaterialCullingMode.NONE); setApplyToneMapping(false) }
        b.world.addChild(meshEntity("shaft", m) {
            for (n in 0 until 4) {
                val p = c[n]; val q = c[(n + 1) % 4]; val u = 0.25f * n
                quadUv(Vector3(p.first, p.second, deep), Vector3(q.first, q.second, deep), Vector3(q.first, q.second, 0f), Vector3(p.first, p.second, 0f),
                    Vector2(u, 0f), Vector2(u + 0.25f, 0f), Vector2(u + 0.25f, 1f), Vector2(u, 1f))
            }
        })
    }

    private fun hole(p: Vector3, turn: Quat, r: Float, seed: Int, edge: FloatArray? = null): Breach {
        val at = table.world(Vector3(p.x, ctx.floor - table.at.y + p.y, p.z)); val q = yawQuat(table.yaw) * turn
        return (if (edge == null) Breach(ctx.root, at, q, r, seed) else Breach(ctx.root, at, q, r, seed, edge)).also { holes += Hole(it, at) }
    }

    private suspend fun picture(name: String): TextureResource? = withContext(Dispatchers.IO) { runCatching { TextureResource.load("breach/$name.jpg", LoadType.FROM_ASSETS).also { it.toGlobal() } } }
        .onFailure { Log.w(Kit.TAG, "openings: no $name ($it)") }.getOrNull()

    /** Makes them, shut: a hitch, so at the start of a lesson. */
    fun make() {
        if (holes.isNotEmpty()) return
        ctx.scope.launch { buer.load() }
        val quarter = PI.toFloat() / 2
        val cellar = hole(FLOOR, Quat(X_AXIS, -quarter), 0.46f, 5); val hatch = hole(Vector3(0.30f, TOP, -1.45f), Quat(X_AXIS, quarter), 0.44f, 9)
        ctx.scope.launch { val wood = picture("plank"); picture("boards")?.let { t -> shaft(cellar, t, wood, 41, 0.72f, 0.76f, 0.80f); shaft(hatch, t, wood, 57, 1f, 0.92f, 0.82f) } }
        // The two upright ones are turned to the player.
        fun turned(p: Vector3) = yawQuat(atan2(-p.x, 0.45f - p.z))
        val oval = FloatArray(64) { i -> val a = TAU * i / 64; 1f / hypot(cos(a) / 0.40f, sin(a) / 0.86f) }
        val glass = Vector3(-1.45f, 1.02f, -1.05f); val door = Vector3(1.45f, 0.95f, -1.10f)
        val m = hole(glass, turned(glass), 1f, 0, oval)
        ctx.scope.launch {
            picture("parlour_grey")?.let { t -> m.world.addChild(meshEntity("openings-grey", flat().apply { setBaseColorTexture(t) }) { card(6.6f, 4.8f, 0f, 0.1f, -3.2f) }) }
        }
        val w = hole(door, turned(door), 1f, 0, Breach.rect(0.39f, 0.92f)).world
        ctx.scope.launch { Beyond.picture()?.let { Beyond.strips(w, it) } }
        bird = ghosts.film(2.0f, -31f)?.also { it.stand() }
        her = ghosts.film(1.7f, -27f)?.also { m.world.addChild(it.entity) }
        Log.i(Kit.TAG, "openings: four made")
    }

    /** The first [n] of them are open. */
    fun open(n: Int) {
        make()
        for ((i, h) in holes.withIndex()) if (i < n && !h.opened) {
            h.opened = true; h.breach.open()
            sounds.play(when (i) { 2 -> "crack"; 3 -> "page"; else -> "tear" }, if (gentle()) 0.35f else 0.8f, h.at); around.play("blow", h.at, 0.4f)
        }
    }
    /** They come to see. */
    fun attend() { make(); watching = true; fleeing = -1f; buer.lap(2.35f, table.yaw, SMALL); around.play("voices", holes[2].at, 0.4f) }
    /** All of them go, each by the way they came. */
    fun flee() { if (!watching) return; fleeing = 0f; buer.banish(); sounds.play("breath", 0.9f); around.play("steps", holes[2].at, 0.7f) }
    fun close() { for ((i, h) in holes.withIndex()) h.due = 0.5f * i }

    /** [laps]: he is about, though they have not come to look on yet. */
    fun began(laps: Boolean) { this.laps = laps; lap = 25f; if (laps) ctx.scope.launch { buer.load() } }
    fun clear() {
        watching = false; laps = false; fleeing = -1f; here = 0f; buer.clear()
        for (f in listOfNotNull(bird, her)) { f.hide(); f.update(0f); f.entity.removeFromParent() }
        bird = null; her = null
        for (h in holes) h.breach.root.removeFromParent()
        holes.clear()
    }

    private val linger = com.jamesashley.ouija.core.Linger()
    private fun slow() = ctx.slow

    fun update(dt: Float) {
        clock += dt
        for ((i, h) in holes.withIndex()) {
            if (h.due >= 0f) { h.due -= dt; if (h.due < 0f) { h.breach.close(); h.opened = false; sounds.play("stone", 0.6f, h.at); Log.i(Kit.TAG, "openings: $i shut") } }
            h.breach.update(dt)
        }
        if (laps && !watching) {
            lap -= dt
            if (lap < 0f) { lap = 45f; buer.lap(2.35f, table.yaw, SMALL); Log.i(Kit.TAG, "openings: he rolls by") }
            buer.at?.let { if (linger.goes(dt, angle(it) < 20f, slow()) || lap < 33f) { linger.clear(); buer.banish() } }
        }
        buer.update(dt)
        if (fleeing >= 0f) { fleeing += dt; if (fleeing > 4.5f) watching = false }
        here = ease(here, if (watching && fleeing < 0f) 1f else 0f, dt, 1.4f)
        val away = smooth(fleeing / 3f)
        bird?.let { f ->
            if (f.name != "pazuzu" && ghosts.has("pazuzu")) f.wear("pazuzu")
            // Back under the hatch, and up.
            val p = table.world(Vector3(-0.95f + 1.25f * away, ctx.floor - table.at.y + 2.2f * away * away, -1.95f + 0.5f * away))
            look(f, f.name == "pazuzu") { f.entity.move(p, ctx.facing(p)) }
            if (f.opacity > 0.3f) around.presence("bird", dt, listOf("wings", "wheeze"), 8f, 0.6f, 1f) { table.world(Vector3(-0.95f, 0f, -1.95f)).let { Vector3(it.x, ctx.floor + 1.5f, it.z) } }
            f.update(dt)
        }
        her?.let { f ->
            if (f.name != "lilith" && ghosts.has("lilith")) f.wear("lilith")
            look(f, f.name == "lilith") { f.entity.move(Vector3(0.05f, -1.0f, -0.65f - 2.2f * away)) }
            if (f.opacity > 0.3f) around.presence("her", dt, listOf("hum", "click"), 9f, 0.6f, 4f) { table.world(Vector3(-1.45f, 0f, -1.05f)).let { Vector3(it.x, ctx.floor + 1.5f, it.z) } }
            f.update(dt)
        }
        val any = holes.any { it.breach.open > 0.02f }
        if (!any && blank) return
        smoke.begin(); smoke.eye(ctx.eye)
        if (any) for ((i, h) in holes.withIndex()) for (k in 0 until 3) {
            // Up out of the floor, down out of the ceiling, and along the foot of the other two.
            val t = (clock * 0.16f + k / 3f + i * 0.21f) % 1f; val rise = when (i) { 0 -> 0.7f * t; 1 -> -0.4f * t; else -> 0.1f * t - 0.5f }
            smoke.color(0.05f, 0.055f, 0.065f, 0.55f * h.breach.open * (1f - t) * smooth(t * 6f))
            smoke.puff(h.at.x + 0.25f * sin(k * 2.1f + i), h.at.y + rise, h.at.z + 0.25f * cos(k * 2.1f + i), 0.35f + 0.5f * t, k * 0.31f + i * 0.17f, t, clock * 0.2f + k)
        }
        smoke.end(); blank = !any
    }

    private fun look(f: Ghosts.Film, ready: Boolean, put: () -> Unit) {
        f.soft = gentle(); f.gain = 0.7f * shade
        if (ready && here > 0.01f) { f.opacity = here; put() } else f.hide()
    }

    private companion object {
        /** Metres from the floor to the hatch. */
        const val TOP = 2.36f
        const val RUNGS = 9
        val FLOOR = Vector3(-0.35f, 0.012f, -1.75f)
        /** How big the wheel is in here, of what he was on the plain. */
        const val SMALL = 0.42f
    }
}
