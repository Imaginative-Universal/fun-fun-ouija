package com.jamesashley.ouija.guide

import android.content.Context
import android.util.Log
import com.jamesashley.ouija.core.Json
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.X_AXIS
import com.jamesashley.ouija.kit.scene.Z_AXIS
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.yawQuat
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Koko while she is a paper cut-out: her body picture, with patches for the eyes and the mouth laid on it (made by
 * tools/art/faces.py). She stands up off the table like a page of a pop-up book.
 */
class Koko(private val context: Context, parent: Entity) {
    private var height = 0.34f
    private val root = Entity().place(PARKED).also { parent.addChild(it) }
    private val hinge = Entity().place(Vector3(0f, 0f, 0f)).also { root.addChild(it) }
    /** Her shadow, lying on the table. */
    private val fall = Entity().place(Vector3(0f, 0.0012f, 0f)).also { root.addChild(it) }
    private val textures = HashMap<String, TextureResource?>()
    private val eyes = paper()
    private val mouth = paper()
    private var stage = ""
    private var eyesNow = ""
    private var mouthNow = ""
    private val rnd = Random(5)

    var at = PARKED
    var face = "happy"
    /** How far she has come, 0 the plain toy. From 1 her shadow keeps its own time; from 2 it has grown and she does not blink. */
    var act = 0
    /** How open her mouth is, 0..1, from the voice. */
    var voice = 0f
    var shown = false
    /** The flame that lights her, in her parent's frame with its height, and how brightly it burns; and how far it is from her to the table's edge that way. */
    var flame: Vector3? = null
    var flameK = 0f
    var edge: (Float) -> Float = { 9f }
    private var dark: UnlitMaterial? = null
    /** What her shadow has turned to, how long it is, and how much of it is the flame's doing. */
    private var fallTo = 0f
    private var fallLong = 1f
    private var byFlame = 0f
    /** She has turned her back, which is another picture. */
    var turned = false
    /** The paper has been left lying: there is nobody in it. */
    var fallen = false
    /** Metres she hangs above the table. */
    var lift = 0f
    /** Set alight: the paper browns, blackens and is gone. */
    var alight = false
    /** How scorched she is by a fight, 0 clean paper to 1. */
    var char = 0f
        set(v) {
            if (kotlin.math.abs(v - field) < 0.004f && !(v == 0f && field > 0f)) return
            field = v; if (!alight) for (m in skins) m.setBaseColor(singed())
        }
    private fun singed(w: Float = 1f) = Color4((0.02f + 0.98f * w) * (1f - 0.50f * char), (0.012f + 0.988f * w * w) * (1f - 0.66f * char), (0.01f + 0.99f * w * w * w) * (1f - 0.76f * char), 1f)
    /** 0 whole, 1 ash. */
    var ash = 0f
        private set
    private var turn = 0f
    private var fell = 0f
    private val skins = ArrayList<UnlitMaterial>()
    private val lights = List(2) { Shaders.params("Soft") { set("Color", Color4(1f, 0.04f, 0.02f, 1f)); set("Gain", 0f) } }
    private var lit = false
    private var burning = 0f
    private var up = 0f
    private var clock = 0f
    private var blinkAt = 2f
    private var mouthHold = 0f

    private fun paper() = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply { setCullingMode(MaterialCullingMode.NONE); setDepthWrite(false); setApplyToneMapping(false) }

    /** Reads the pictures of [name] ahead of time, off the main thread, so that [wear] does not hold up the frames. */
    suspend fun prefetch(name: String, back: Boolean = false) {
        val files = context.assets.list("koko/$name")?.filter { it.endsWith(".png") }?.map { it.removeSuffix(".png") }.orEmpty() + if (back) listOf("../back") else emptyList()
        for (part in files) {
            val key = "$name/$part"
            if (key in textures) continue
            val t = withContext(Dispatchers.IO) { runCatching { load(name, part) }.getOrNull() } ?: continue
            if (key !in textures) textures[key] = t
        }
    }

    private fun load(stage: String, part: String) =
        TextureResource.load(if (part == "../back") "koko/back.png" else "koko/$stage/$part.png", LoadType.FROM_ASSETS).also { it.toGlobal() }

    private var next: (() -> Unit)? = null
    /** In her last looks (h1 to h3) she has the one face, that blinks and speaks. */
    private val meek get() = stage.startsWith("h")
    /** In the fight (f1, and f2 when she is nearly beaten) she glares, and winces when she is hurt; between words her teeth are bared. */
    private val feral get() = stage.startsWith("f")
    /** She folds down flat, and what gets up again is [name]: one of her last looks, a toy again, who blinks; or, with [then] 2 or more, one that does not. */
    fun become(name: String, tall: Float, then: Int = 0) { if (stage != name) next = { act = then; val burnt = char; wear(name, tall); char = burnt } }

    /** Puts on the pictures of [name] (k0, k1, ...). Any not yet fetched are read on the main thread. */
    fun wear(name: String, tall: Float = 0.34f) {
        if (stage == name && tall == height && ash == 0f) return
        ash = 0f; alight = false; lift = 0f; char = 0f
        for (m in listOf(eyes, mouth)) { m.setBaseColor(Color4(1f, 1f, 1f, 1f)); m.setOpacity(1f) }
        turned = false; fallen = false; turn = 0f; fell = 0f
        height = tall
        runCatching {
            val l = Json.parse(context.assets.open("koko/$name/layout.json").bufferedReader().use { it.readText() }) as Map<*, *>
            val old = hinge.getChildren().toList() + fall.getChildren().toList()
            stage = name; eyesNow = ""; mouthNow = ""
            val body = paper().apply { setBaseColorTexture(texture("body")!!) }
            val w = (l["aspect"] as Double).toFloat() * height
            val dark = paper().apply { setBaseColorTexture(texture("body")!!); setBaseColor(Color4(0f, 0f, 0f, 1f)); setOpacity(0.34f) }
            this.dark = dark
            fall.addChild(layer(dark, w, height * 0.8f, Vector3(0f, height * 0.4f, 0f), -13f))
            hinge.addChild(layer(body, w, height, Vector3(0f, height / 2, 0f), -12f))
            for ((part, m, sort) in listOf(Triple("eyes", eyes, -11f), Triple("mouth", mouth, -10f))) {
                val b = (l[part] as List<*>).map { (it as Double).toFloat() * height }
                hinge.addChild(layer(m, b[2], b[3], Vector3(b[0], height / 2 + b[1], 0.0008f * (sort + 13f)), sort))
            }
            show("eyes", "open"); show("mouth", "closed")
            val glow = l["glow"] as? List<*>
            lit = glow != null; burning = 0f
            glow?.forEachIndexed { i, g -> lights.getOrNull(i)?.let { p ->
                val (x, y) = (g as List<*>).map { (it as Double).toFloat() * height }
                val w = height * 0.062f
                hinge.addChild(meshEntity("koko-eye", p.material) {
                    quadUv(Vector3(-w, -w, 0f), Vector3(w, -w, 0f), Vector3(w, w, 0f), Vector3(-w, w, 0f), Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, 1f), Vector2(0f, 1f))
                }.place(Vector3(x, height / 2 + y, 0.0040f)).also { it.components.set(SortAsUIElementComponent(-9f)) })
            } }
            for (p in listOf("eyes_blink", "eyes_joy", "eyes_stern", "mouth_small", "mouth_open")) if (!meek && !feral || p != "eyes_joy" && p != "eyes_stern") texture(p)
            old.forEach { it.removeFromParent() }
            // From the last lessons on the paper has two sides.
            skins.clear(); skins += listOf(body, eyes, mouth)
            val two = act >= 5
            for (m in skins) m.setCullingMode(if (two) MaterialCullingMode.BACK else MaterialCullingMode.NONE)
            if (two) texture("../back")?.let { t ->
                val back = paper().apply { setBaseColorTexture(t); setCullingMode(MaterialCullingMode.BACK) }
                hinge.addChild(layer(back, height * 0.70f, height * 1.06f, Vector3(0f, height * 0.53f, -0.002f), -12f).also { it.move(Vector3(0f, height * 0.53f, -0.002f), yawQuat(PI.toFloat())) })
            }
        }.onFailure { Log.e(Kit.TAG, "koko: cannot wear $name", it) }
    }

    private fun layer(m: UnlitMaterial, w: Float, h: Float, p: Vector3, sort: Float): Entity =
        ModelEntity(MeshResource.createPlane(w, h), m).place(p).also { it.components.set(SortAsUIElementComponent(sort)) }

    private fun texture(part: String): TextureResource? = textures.getOrPut("$stage/$part") {
        runCatching { load(stage, part) }
            .onFailure { Log.w(Kit.TAG, "koko: no $stage/$part ($it)") }.getOrNull()
    }

    private fun show(part: String, which: String) {
        val now = if (part == "eyes") eyesNow else mouthNow
        if (now == which) return
        val t = texture("${part}_$which") ?: return
        if (part == "eyes") { eyes.setBaseColorTexture(t); eyesNow = which } else { mouth.setBaseColorTexture(t); mouthNow = which }
    }

    /** One frame. [toEye]: the heading, in her parent's frame, that faces the player. */
    fun update(dt: Float, toEye: Float) {
        clock += dt
        up = (up + (if (shown && next == null) dt else -dt) / 0.55f).coerceIn(0f, 1f)
        if (up <= 0f) next?.let { next = null; it() }
        if (up <= 0f || stage.isEmpty()) { root.move(PARKED); return }
        turn = (turn + (if (turned) dt else -dt) / 2.4f).coerceIn(0f, 1f)
        fell = (fell + (if (fallen) dt else -dt) / 0.7f).coerceIn(0f, 1f)
        val facing = toEye + PI.toFloat() * smooth(turn)
        root.move(at, yawQuat(facing))
        // Up off the table with a little overshoot, then a paper sway; she nods with her voice.
        val k = smooth(up)
        val over = sin(k * PI.toFloat()) * 0.16f
        val sway = sin(clock * 1.7f) * 0.018f
        val nod = voice * 0.03f
        // With her back turned she tips away from the player, and there is nothing between them and what stood behind her.
        val lean = Quat(X_AXIS, (-PI / 2).toFloat() * (1f - k) + over + nod + (PI / 2).toFloat() * 0.97f * fell * fell)
        hinge.move(Vector3(0f, lift + kotlin.math.abs(sin(clock * 3.1f)) * 0.004f * voice, 0f), lean * Quat(Z_AXIS, sway))

        // The shadow stands when she stands. Later it sways to a beat of its own, and reaches further than she is tall.
        val own = if (act >= 1) sin(clock * 0.9f) * 0.10f else sway
        // By daylight it lies to her right. A flame near her turns it away from itself, drawn out and darker, and it
        // trembles as the flame does; it comes round slowly, as if it had to be told.
        byFlame += ((if (flame != null) flameK.coerceIn(0f, 1f) else 0f) - byFlame) * (dt * 1.6f).coerceAtMost(1f)
        var aim = facing - 1.35f; var reach = if (act >= 2) 1.45f else 1f
        flame?.let { f ->
            val dx = at.x - f.x; val dz = at.z - f.z; val d = kotlin.math.hypot(dx, dz)
            val lit = kotlin.math.atan2(-dx, -dz)
            var by = lit - aim; while (by > PI) by -= 2 * PI.toFloat(); while (by < -PI) by += 2 * PI.toFloat()
            val b = smooth(byFlame)
            aim += by * b
            // The lower the flame against her, the longer.
            val far = (d * height / (f.y * 1.1f).coerceAtLeast(0.03f) / (height * 0.8f) * 0.55f).coerceIn(1.1f, 2.3f)
            reach += (far - reach) * b
        }
        val shake = byFlame * (0.5f * sin(clock * 9.1f) + 0.3f * sin(clock * 14.7f + 1f) + 0.2f * sin(clock * 5.3f + 2f))
        var go = aim - fallTo; while (go > PI) go -= 2 * PI.toFloat(); while (go < -PI) go += 2 * PI.toFloat()
        fallTo += go * (dt * 3f).coerceAtMost(1f); fallLong += (reach - fallLong) * (dt * 3f).coerceAtMost(1f)
        val cast = fallTo + own + 0.035f * shake
        val most = if (byFlame > 0.02f) (edge(cast) / (height * 0.8f)).coerceAtLeast(0.5f) else 9f
        dark?.setOpacity(0.34f + byFlame * (0.18f + 0.05f * shake))
        fall.move(Vector3(0f, 0.0012f, 0f), yawQuat(cast - facing) * Quat(X_AXIS, (-PI / 2).toFloat()))
        val long = (1f - fell) * k * minOf(fallLong * (1f + 0.05f * shake), most)
        fall.components[TransformComponent::class.java]?.setScaleVector(if (long < 0.02f) Vector3(0.001f, 0.001f, 1f) else Vector3(1f, long, 1f))

        val blinking = clock > blinkAt && act < 2
        if (clock > blinkAt + 0.13f) blinkAt = clock + 1.8f + rnd.nextFloat() * 3.6f
        show("eyes", when {
            feral -> if (face == "wince") "blink" else "open"
            !meek && (face == "joy" || face == "laugh") -> "joy"
            blinking -> "blink"
            !meek && face == "stern" -> "stern"
            else -> "open"
        })
        // The red comes up in her eyes over the lesson, and jumps with her voice; shut or turned away, it is gone.
        burning = if (lit) (burning + dt / 45f).coerceAtMost(1f) else 0f
        val see = if (lit && (eyesNow == "open" || eyesNow == "stern") && turn < 0.25f && fell <= 0f) 1f else 0f
        for (p in lights) p?.set("Gain", see * k * (0.22f + 0.50f * burning + 0.30f * voice + 0.05f * sin(clock * 2.7f)), 0.01f)
        if (alight) {
            ash = (ash + dt / 6f).coerceAtMost(1f)
            val w = 1f - smooth(ash / 0.55f); val o = 1f - smooth((ash - 0.45f) / 0.5f)
            for (m in skins) { m.setBaseColor(singed(w)); m.setOpacity(if (m === eyes || m === mouth) w else o) }
            dark?.setOpacity(0.34f * o); for (p in lights) p?.set("Gain", 0f, 0f)
            if (ash >= 1f) { shown = false; up = 0f }
        }
        // Each mouth shape stays at least a twelfth of a second, as drawn animation does.
        mouthHold -= dt
        if (mouthHold <= 0f) {
            val m = if (voice > 0.5f) "open" else if (voice > 0.16f) "small" else if (feral && face == "wince") "small" else if (face == "laugh" && !meek) "open" else "closed"
            if (m != mouthNow) { show("mouth", m); mouthHold = 0.083f }
        }
    }
}
