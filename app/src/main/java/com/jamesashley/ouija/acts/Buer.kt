package com.jamesashley.ouija.acts

import android.util.Log
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.core.Approach
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.Puffs
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.TAU
import com.jamesashley.ouija.kit.scene.Z_AXIS
import com.jamesashley.ouija.kit.scene.ease
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.yawQuat
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The wheel that goes round the plain: a dead lion's face that stays the right way up, and five starved legs round it that do
 * not. He does not roll. He climbs over himself, a foot at a time, and rests on two of them between; those in the air hang
 * folded. He keeps to a circle round the player that gets smaller, and at the last he comes before them in a few flashes of
 * light ([Flicker]), and stays, in mist. Each foot is heard where it comes down, and he growls. He is never cut: he comes and
 * goes as mist does, and is somewhere else only after the dark has fallen. Pictures from tools/art/buer.py, sounds from lion.py.
 */
class Buer(private val ctx: SceneContext, private val around: Around, private val gentle: () -> Boolean) {
    private val root = Entity().place(PARKED).also { ctx.root.addChild(it) }
    private val wheel = Entity().also { root.addChild(it.place(Vector3(0f, 0f, 0f))) }
    private val dust = Puffs(DUST, Vector3(0f, 1f, 0f), Vector3(4f, 3f, 4f), "buer-dust")
    private val shroud = Shroud(ctx, "buer", -34.5f, -31f)
    private val limbs = ArrayList<Entity>()
    private val flicker = Flicker(ctx) { n -> around.play(GROWLS[n % 3], mouthless(), 0.45f + 0.11f * n) }
    private var pose = -1
    private var skins: List<UnlitMaterial> = emptyList()
    private var loaded = false

    private var here = false
    /** Where he is round the player, radians from straight ahead, to the left; and how far off. */
    private var heading = 0f
    private var away = FAR
    private var awayGoal = FAR
    private var rolled = 0f
    private var speed = 0f
    /** He goes on round until he is told to stop, and then to this heading. */
    private var stopAt: Float? = null
    private var awake = -1f
    private var leaving = -1f
    private var taken = 0
    private var ahead = 0f
    private var clock = 0f
    private var feet = 0
    private var steps = 0
    private var roared = true
    /** So long after the roar he does not growl. */
    private var quiet = 0f
    private var shown = 0f

    var mouth: Vector3? = null
        private set

    suspend fun load() {
        if (loaded) return
        loaded = true
        skins = figure(root, wheel, limbs)
        ctx.wear(dust.mesh, Shaders.params("Puff") { set("VeinGain", 0f); set("Drift", 0.08f) }?.material, -34f)
        Log.i(Kit.TAG, "buer: ${skins.size} of 2 pictures")
    }

    /** The circle he keeps to: [k] 0 along the edge of the plain, 1 at the table. From 0.8 on he stands still, out of sight. */
    fun circle(k: Float, yaw: Float) {
        if (!here) { here = true; size = SIZE; heading = 0.9f; away = FAR; shown = 0f; awake = -1f; leaving = -1f; taken = 0 }
        ahead = yaw
        awayGoal = FAR + (NEAR - FAR) * k.coerceIn(0f, 1f)
        stopAt = if (k >= 0.8f) BEHIND else null
    }

    private var size = SIZE
    /** Once he has been here he is smaller ([small], of what he was), and keeps to the foot of the walls, [r] metres off. */
    fun lap(r: Float, yaw: Float, small: Float) {
        // If he can still be seen he goes on from where he is.
        if (!here || shown < 0.05f) { heading = 2.6f; away = r; shown = 0f; size = SIZE * small }
        here = true; ahead = yaw; awayGoal = r; awake = -1f; leaving = -1f; stopAt = null
    }
    /** Another lesson begins, and he is still about: he goes on round. Else there is nothing of him yet. */
    fun carry() { if (!here || awake >= 0f || leaving >= 0f) clear() else Log.i(Kit.TAG, "buer: still there, %.1f m off".format(away)) }
    /** As [clear], but he fades if he is to be seen. */
    fun leave() { if (here && shown > 0.05f) banish() else clear() }
    /** Where he is now, if he is. */
    val at: Vector3? get() = if (here && leaving < 0f) Vector3(ctx.eye.x - sin(ahead + heading) * away, ctx.floor + size, ctx.eye.z - cos(ahead + heading) * away) else null

    /** He comes round to the front, where his face is. */
    fun wake() { if (!here) circle(0.8f, ahead); awake = 0f; roared = false; stopAt = FRONT; awayGoal = if (gentle()) 2.5f else 2.2f; if (!gentle()) { pose = -1; flicker.start(POSES.size, 4) } }
    private fun mouthless() = near(ctx.eye, Vector3(ctx.eye.x - sin(ahead + heading) * away, ctx.floor + size, ctx.eye.z - cos(ahead + heading) * away)).first
    /** One thing more is his. */
    fun haul() { if (awake >= 0f) { taken++; awayGoal = minOf(awayGoal, Approach.metres(taken, gentle()) + 0.45f); roar(0.55f + 0.07f * taken) } }
    fun nearer() { if (awake >= 0f) awayGoal = (awayGoal * 0.82f).coerceAtLeast(if (gentle()) 1.6f else 1.3f).also { roar(1f) } }
    /** Every step nearer to the player he roars, never twice running in the same way; when gentle he only growls. */
    private fun roar(v: Float) {
        // Not before he has come: a lesson taken up again in the middle goes through all of its steps at once.
        if (!roared) return
        val n = roars++
        Log.i(Kit.TAG, "buer: roars, %.1f m off".format(away)); quiet = 3.8f
        around.follow(if (gentle()) GROWLS[n % 3] else ROARS[n % 3], v.coerceAtMost(1f) * if (gentle()) 0.5f else 1f) { throat }
    }
    private var roars = 0
    fun banish() { if (here && leaving < 0f) leaving = 0f }
    fun clear() { here = false; awake = -1f; roared = true; leaving = -1f; mouth = null; shown = 0f; flicker.clear(); root.move(PARKED) }

    private fun turn(a: Float): Float { var d = a % TAU; if (d > PI) d -= TAU; if (d < -PI) d += TAU; return d }

    fun update(dt: Float) {
        clock += dt
        flicker.update(dt)
        if (!here) { dust.begin(); dust.end(); shroud.draw(dt, ctx.eye, PARKED, 1f, 0f); return }
        if (leaving >= 0f) { leaving += dt; if (leaving > 3f) { clear(); return } }
        shown = ease(shown, if (leaving >= 0f) 0f else 1f, dt, 0.8f)
        if (awake >= 0f) awake += dt
        val calm = if (gentle()) 0.6f else 1f
        // In the flashes he is only ever somewhere else, half way over himself.
        val held = flicker.on
        // Not before it is dark: until then he stands where he stood, and goes out with the room.
        if (held && (pose >= 0 || flicker.light < 0.04f) && flicker.step != pose) {
            pose = flicker.step; speed = 0f; shown = 1f
            val q = POSES.getOrNull(pose)
            heading = q?.first ?: FRONT; away = q?.second ?: awayGoal; rolled = if (q == null) 0f else pose * 2.9f + 0.45f
        }
        val stop = stopAt
        // Always the same way round. He slows as he comes to where he will stop.
        val most = (if (stop == null) 1.9f else 2.6f) * calm / away.coerceAtLeast(1.5f)
        val want = if (leaving >= 0f) most * 1.5f else if (stop == null) most else { var left = turn(heading - stop); if (left < 0f) left += TAU; if (left < 0.02f || left > TAU - 0.06f) 0f else minOf(most, left * 0.9f + 0.04f) }
        // One foot, and then the next: nearly still on two of them, and then over.
        val turnOf = TAU / LEGS; val part = (rolled / turnOf).let { it - floor(it) }
        val gait = 0.16f + 2.9f * sin(PI.toFloat() * part).let { it * it }
        if (!held) {
            speed = ease(speed, want, dt, 0.35f)
            heading = turn(heading - speed * gait * dt)
            val step = (awayGoal - away).coerceIn(-dt * 0.7f * calm * gait, dt * 1.5f)
            away += step
            rolled += (speed * gait * away * dt + abs(step)) / size
            // Stopped, he brings the last foot down.
            if (speed * away < 0.05f && part in 0.02f..0.98f) rolled += minOf(0.5f * dt, (1f - part) * turnOf)
        }

        // Each foot is heard as it comes down, on the ground just ahead of him.
        val down = floor(rolled / turnOf + 0.02f).toInt()
        if (held) feet = down
        else if (down != feet) {
            if (steps++ % 10 == 0) Log.i(Kit.TAG, "buer: foot %d, %.1f m off, loud %.2f".format(steps, away, loud() * shown))
            feet = down
            val b = ahead + heading - sin(turnOf / 2) * size / away.coerceAtLeast(1f)
            val foot = near(ctx.eye, Vector3(ctx.eye.x - sin(b) * away, ctx.floor + 0.05f, ctx.eye.z - cos(b) * away)).first
            around.play("hoof${1 + Math.floorMod(down, 4)}", foot, loud() * shown * (if (gentle()) 0.6f else 1f))
        }

        val a = ahead + heading
        // He sways a little on his feet, standing.
        val still = 1f - (speed * away).coerceIn(0f, 1f)
        val x = ctx.eye.x - sin(a) * away; val z = ctx.eye.z - cos(a) * away; val y = ctx.floor + size * 0.97f * cos(turnOf / 2 * (1f - 2f * part))
        val (p, k) = near(ctx.eye, Vector3(x, y, z))
        root.move(p, yawQuat(atan2(ctx.eye.x - p.x, ctx.eye.z - p.z)), size * k)
        wheel.move(Vector3(0f, 0f, 0f), Quat(Z_AXIS, -rolled + 0.03f * still * sin(clock * 0.7f)))
        for ((i, l) in limbs.withIndex()) {
            val t = TAU * i / LEGS - rolled; val up = (1f + cos(t)) / 2
            // In the air they hang from the hip, and are not quite quiet.
            l.move(Vector3(0f, 0f, -0.012f * i), Quat(Z_AXIS, TAU * i / LEGS + 0.42f * sin(t) * up + 0.75f * up * up * up * (if (sin(t) < 0f) -1f else 1f) * smooth(abs(sin(t)) * 4f + 0.35f) + 0.05f * up * sin(clock * (2.3f + 0.4f * i) + i * 2f)), 1f - 0.26f * up)
        }
        // Out on the plain there is only starlight on him; the candles find him when he is close.
        val lit = (0.22f + 0.70f * (1f - (away - 1.5f) / (FAR - 1.5f)).coerceIn(0f, 1f)) * (if (held) 1.25f else if (awake >= 0f) 0.9f + 0.1f * sin(clock * 1.3f) else 0.75f)
        shroud.draw(dt, ctx.eye, Vector3(p.x, p.y - size * k, p.z), 2f * size * k, if (held) 0f else smooth(shown), 0.5f)
        for (m in skins) m.setOpacity(if (held) minOf(flicker.light, smooth(shown)) else smooth(shown))
        for (m in skins) m.setBaseColor(Color4(lit, lit * 0.96f, lit * 0.90f, 1f))
        mouth = if (awake < 2f || leaving >= 0f) null else Vector3(p.x + (ctx.eye.x - p.x) * 0.06f, p.y - 0.22f * size * k, p.z + (ctx.eye.z - p.z) * 0.06f)

        dust.begin(); dust.eye(ctx.eye)
        val go = (speed * away / 1.5f).coerceIn(0f, 1f) * shown
        if (go > 0.03f) for (i in 0 until DUST) {
            val age = (clock * 0.45f + i * 0.618f) % 1f
            val b = a + age * 0.9f
            val (q, s) = near(ctx.eye, Vector3(ctx.eye.x - sin(b) * away, ctx.floor + 0.12f + 0.5f * age, ctx.eye.z - cos(b) * away))
            dust.color(0.16f, 0.13f, 0.10f, 0.45f * go * (1f - age))
            dust.puff(q.x, q.y, q.z, (0.4f + 1.1f * age) * s * size / SIZE, i * 0.17f, age * 0.4f, i.toFloat())
        }
        dust.end()
        if (!held && leaving < 0f) {
            quiet -= dt
            if (!roared) { roared = true; roars = 0; roar(1f) }
            else if (quiet <= 0f) around.presence("buer", dt, GROWLS, if (stopAt != null) 7f else 10f, 0.9f * loud(), 1.8f) { throat }
        }
        throat = p
    }
    private var throat = PARKED
    /** How loud he is from where he is: what is drawn nearer than it is ([near]) has to be heard as if it were not. */
    private fun loud() = (1.12f - 0.72f * away / FAR).coerceIn(0.35f, 1f) * (if (size < SIZE * 0.9f) 0.6f else 1f)

    companion object {
        /** His face on [root] and his legs on [wheel], half his height being 1; returns what they wear. */
        suspend fun figure(root: Entity, wheel: Entity, limbs: MutableList<Entity>? = null): List<UnlitMaterial> {
            val skins = ArrayList<UnlitMaterial>()
            suspend fun skin(n: String): UnlitMaterial? = withContext(Dispatchers.IO) { runCatching { TextureResource.load("buer/$n.png", LoadType.FROM_ASSETS).also { it.toGlobal() } } }
                .onFailure { Log.w(Kit.TAG, "buer: no $n.png ($it)") }.getOrNull()?.let { t ->
                    UnlitMaterial.create(BlendingMode.TRANSPARENT).apply { setBaseColorTexture(t); setCullingMode(MaterialCullingMode.NONE); setDepthWrite(false); setApplyToneMapping(false) }.also { skins += it }
                }
            skin("leg")?.let { m ->
                for (i in 0 until LEGS) wheel.addChild(meshEntity("buer-leg", m) {
                    // The hip is under the mane, the hoof on the rim.
                    val w = LEG * LEG_ASPECT / 2; val r0 = 1f - LEG
                    quadUv(Vector3(-w, 1f, 0f), Vector3(w, 1f, 0f), Vector3(w, r0, 0f), Vector3(-w, r0, 0f), Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, 1f), Vector2(0f, 1f))
                }.place(Vector3(0f, 0f, -0.012f * i), Quat(Z_AXIS, TAU * i / LEGS)).also { it.components.set(SortAsUIElementComponent(-33f - 0.1f * i)); limbs?.add(it) })
            }
            skin("face")?.let { m ->
                root.addChild(meshEntity("buer-face", m) {
                    val h = FACE / 2
                    quadUv(Vector3(-h, -h, 0f), Vector3(h, -h, 0f), Vector3(h, h, 0f), Vector3(-h, h, 0f), Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, 1f), Vector2(0f, 1f))
                }.place(Vector3(0f, 0f, 0.05f)).also { it.components.set(SortAsUIElementComponent(-32f)) })
            }
            return skins
        }

        private const val LEGS = 5
        private val GROWLS = listOf("lion1", "lion3", "lion2")
        private val ROARS = listOf("lion_roar", "lion_roar2", "lion_roar3")
        private const val DUST = 14
        /** Half his height. */
        private const val SIZE = 1.12f
        /** Where he is in each flash as he comes, and how far off. */
        private val POSES = listOf(-1.25f to 6f, 0.40f to 4.8f, -0.95f to 3.8f, 0.10f to 3.0f, -0.60f to 2.4f, -0.30f to 1.55f)
        /** Of his half height: the length of a leg and the width of the face with its mane. */
        private const val LEG = 0.86f
        private const val LEG_ASPECT = 0.278f
        private const val FACE = 0.80f
        private const val FAR = 8f
        private const val NEAR = 2.2f
        /** Behind the player's right shoulder; and ahead, to the right of Koko. */
        private const val BEHIND = -2.3f
        private const val FRONT = -0.42f
        /** Nothing is drawn further off than this: a dome of 8 m did not show on the emulator, one of 2.8 m did. */
        const val SHELL = 2.5f

        /** Where to draw what is at [p], and how much smaller, so that from [eye] it looks the same but is inside the shell. */
        fun near(eye: Vector3, p: Vector3): Pair<Vector3, Float> {
            val x = p.x - eye.x; val y = p.y - eye.y; val z = p.z - eye.z
            val d = sqrt(x * x + y * y + z * z)
            if (d <= SHELL) return p to 1f
            val k = SHELL / d
            return Vector3(eye.x + x * k, eye.y + y * k, eye.z + z * k) to k
        }
    }
}
