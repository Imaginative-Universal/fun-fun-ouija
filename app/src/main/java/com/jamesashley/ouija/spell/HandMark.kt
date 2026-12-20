package com.jamesashley.ouija.spell

import android.util.Log
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.platform.Joint
import com.jamesashley.ouija.kit.scene.DynSkin
import com.jamesashley.ouija.kit.scene.Params
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.cross
import com.jamesashley.ouija.kit.scene.lerp
import com.jamesashley.ouija.kit.scene.minus
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.plus
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.times
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Ink under the player's skin: a painted picture of branching veins (tools/art/veins.py) laid on the backs of both hands
 * as a thin skin that bends with them, coming on from the first fingertip as [growth] rises. The picture holds a strip
 * for the thumb and one for each finger, wrist at the bottom, knuckles half way, fingertips at the top.
 */
class HandMark(private val ctx: SceneContext) {
    /** How much of the hands it has, 0..1. */
    var growth = 0f
    private var shown = 0f
    private val ink: Params? = Shaders.params("Veins") { set("Growth", 0f); set("Gain", 1f) }
    // The left hand's sheets are wound the other way, so that both face outward.
    private val skin = DynSkin(10, ROWS, COLS, Vector3(0f, 1.2f, 0f), Vector3(4f, 2.5f, 4f), "hand-mark") { s, i, j ->
        val v = i / (ROWS - 1f); val u = j / (COLS - 1f)
        Vector2((s % 5 + 0.01f + 0.98f * (if (s < 5) 1f - u else u)) / 5f, if (s % 5 == 0) 0.33f + 0.67f * v else v)
    }
    private var ready = false

    init {
        ink?.let { ctx.root.addChild(ModelEntity(skin.mesh, it.material).place(Vector3(0f, 0f, 0f))) }
        ctx.scope.launch {
            withContext(Dispatchers.IO) { runCatching { TextureResource.load("spell/veins.png", LoadType.FROM_ASSETS).also { it.toGlobal() } } }
                .onSuccess { t -> ink?.material?.setParameter("Tex", t); ready = true }.onFailure { Log.w(Kit.TAG, "hand: no veins ($it)") }
        }
    }

    private val chain = Array(5) { arrayOfNulls<Vector3>(6) }
    private val back = Array(5) { arrayOfNulls<Vector3>(6) }
    private var blank = true

    fun update(dt: Float) {
        // It creeps: a full hand takes most of a minute.
        shown += (growth - shown).coerceIn(-dt, dt * 0.025f)
        val want = ready && shown > 0.001f
        if (!want && blank) return
        blank = !want
        ink?.set("Growth", shown * 1.06f, 0.002f)
        skin.begin()
        if (want) for (k in 0..1) hand(k)
        skin.end()
    }

    private fun hand(k: Int) {
        val o = k * Joint.N
        fun j(i: Int) = ctx.jointPos[o + i]
        val wrist = j(Joint.WRIST) ?: return
        val index = j(Joint.prox(0)) ?: return
        val little = j(Joint.prox(3)) ?: return
        val mirror = if (k == 1) 1f else -1f
        // Across the hand, thumb side to little finger; and out of its back.
        val across = (little - index).unit()
        val up = (across.cross((lerp(index, little, 0.5f) - wrist).unit()) * mirror).unit()
        for (f in 0 until 5) {
            val c = chain[f]; val b = back[f]
            if (f == 0) {
                for (i in 0 until 4) c[i] = j(Joint.THUMB_META + i) ?: return
            } else {
                // The four rays meet at one wrist joint: they are set side by side there, as the bones are.
                c[0] = wrist + across * ((f - 2.5f) * 0.0125f)
                c[1] = j(Joint.meta(f - 1)) ?: return
                for (i in 0 until 4) c[2 + i] = j(Joint.prox(f - 1) + i) ?: return
            }
            val n = if (f == 0) 4 else 6
            for (i in 0 until n) {
                val along = (c[(i + 1).coerceAtMost(n - 1)]!! - c[(i - 1).coerceAtLeast(0)]!!).unit()
                b[i] = if (f == 0) { val w = up * 0.62f - across * 0.78f; (w - along * w.dot(along)).unit() } else (across.cross(along) * mirror).unit()
            }
        }
        for (f in 0 until 5) for (i in 0 until ROWS) row(k * 5 + f, f, i, k == 0)
    }

    /** The place a fraction [v] of the way along finger [f], wrist or thumb root to tip, from [of]. */
    private fun along(of: Array<Vector3?>, f: Int, v: Float): Vector3 {
        if (f == 0) { val x = v * 3f; val i = x.toInt().coerceAtMost(2); return lerp(of[i]!!, of[i + 1]!!, x - i) }
        // Half the picture is the back of the hand, in two bones; the other half the finger, in three.
        val x = if (v < 0.5f) (if (v < 0.11f) v / 0.11f else 1f + (v - 0.11f) / 0.39f) else 2f + (v - 0.5f) * 6f
        val i = x.toInt().coerceAtMost(4)
        return lerp(of[i]!!, of[i + 1]!!, x - i)
    }

    private fun row(s: Int, f: Int, i: Int, left: Boolean) {
        val v = i / (ROWS - 1f)
        val p = along(chain[f], f, v)
        val up = along(back[f], f, v).unit()
        val w = along(chain[f], f, (v + 0.04f).coerceAtMost(1f)) - along(chain[f], f, (v - 0.04f).coerceAtLeast(0f))
        val side = (w.unit().cross(up) * if (left) -1f else 1f).unit()
        val finger = if (f == 0) 1f else smooth((v - 0.44f) / 0.10f)
        val thick = if (f == 0) 0.0125f - 0.0035f * v else if (v < 0.5f) 0.0105f else 0.0100f - 0.0060f * (v - 0.5f)
        // Between the bones of the hand the skin runs on to the next finger's share of it.
        val mine = f >= 1 && finger < 1f
        val a = if (mine) (if (f > 1) lerp(p, along(chain[f - 1], f - 1, v), 0.5f) else p - (lerp(p, along(chain[2], 2, v), 0.5f) - p)) else p
        val b = if (mine) (if (f < 4) lerp(p, along(chain[f + 1], f + 1, v), 0.5f) else p - (lerp(p, along(chain[3], 3, v), 0.5f) - p)) else p
        for (j in 0 until COLS) {
            val c = j / (COLS - 1f) * 2f - 1f
            val t = c * 1.25f
            val round = p + side * (sin(t) * thick) + up * (cos(t) * thick)
            val q = if (!mine) round else {
                val edge = if (f == 1 && c < 0f || f == 4 && c > 0f) c * c else 0f
                val flat = lerp(p, if (c < 0f) a else b, abs(c)) + up * (0.0125f - 0.006f * edge)
                lerp(flat, round, finger)
            }
            skin.set(s, i, if (left) COLS - 1 - j else j, q.x, q.y, q.z)
        }
    }

    private fun Vector3.dot(o: Vector3) = x * o.x + y * o.y + z * o.z
    private fun Vector3.unit(): Vector3 { val l = kotlin.math.sqrt(dot(this)); return if (l < 1e-6f) Vector3(0f, 1f, 0f) else this * (1f / l) }

    private companion object { const val ROWS = 25; const val COLS = 9 }
}
