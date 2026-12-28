package com.jamesashley.ouija.room

import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.board.BoardSet
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.scene.Params
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.TAU
import com.jamesashley.ouija.kit.scene.UP
import com.jamesashley.ouija.kit.scene.cross
import com.jamesashley.ouija.kit.scene.dist
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.minus
import com.jamesashley.ouija.kit.scene.normalized
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.plus
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.times
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.round
import kotlin.math.sin

/**
 * Something looks the room over before the game begins: a ring of light full of signs goes out from the player across
 * the floor, the walls and the tables, again and again while the player is asked to look down ([hint]): the headset only
 * finds a table it has been shown. Then the table it has chosen is drawn round in the same light, and stays so until the
 * board is on it.
 */
class Survey(private val ctx: SceneContext, private val table: BoardSet, private val around: Around) {
    private val wave: Params? = Shaders.params("Scan") { set("Gain", 0f) }
    private val line: Params? = Shaders.params("Edge") { set("Gain", 0f) }
    private var room: Entity? = null
    private var rim: Entity? = null
    private var length = 0f
    private var age = -1f
    /** [age] when the table was chosen; negative: not yet. */
    private var chosen = -1f
    /** [age] when the table last turned out to lie otherwise than it was drawn. */
    private var changed = -1f
    /** Seconds the player has spent looking down. */
    private var looked = 0f
    private var enough = ENOUGH
    private var pulse = 0f
    private var again = 0f
    private var listed = 0f
    private var drawn = emptyList<Vector3>()
    /** The table's edge is no longer where it was drawn. */
    private fun moved() = table.outline.let { o -> o.size != drawn.size || o.any { p -> drawn.minOf { dist(it, p) } > 0.02f } }
    private var flare = 0f
    private var fade = 1f
    /** The room is still being looked over. */
    val running get() = age >= 0f && (chosen < 0f || age < chosen + SHOWN || age < minOf(changed + STILL, chosen + LONGEST))

    enum class Hint { LOOK, SLOWLY }
    /** What the player is to do now; null: nothing. */
    val hint get() = if (age < 0f || chosen >= 0f) null else if (looked > STUCK) Hint.SLOWLY else Hint.LOOK
    /** It has gone on long enough to offer to play without a table. */
    val stuck get() = hint != null && (looked > STUCK || age > PATIENCE)

    /** The player would rather play without one. */
    fun giveUp() { if (age >= 0f && chosen < 0f) { table.report(); table.own(); choose() } }

    /** [anew]: the last look went wrong, so what the scan knew is forgotten, and there is longer to look. */
    fun begin(anew: Boolean = false) {
        clear()
        enough = if (anew) ENOUGH_ANEW else ENOUGH
        if (anew) ctx.walls.again()
        age = 0f; chosen = -1f; changed = -1f; looked = 0f; again = 0f; listed = 0f; fade = 1f
        table.unsettle()
        pulse()
    }

    /** The light goes out over the room once more, over what the scan knows by now. */
    private fun pulse() {
        pulse = 0f
        room?.removeFromParent(); room = null
        val c = Vector3(ctx.eye.x, ctx.floor + 0.35f, ctx.eye.z)
        wave?.let { w -> room = meshEntity("survey", w.material) {
            // The floor, in squares, and what the room scan knows of the walls and the tops of things.
            val y = ctx.floor + 0.01f - c.y; val s = 1f
            for (i in -4 until 4) for (j in -4 until 4) face(Vector3(i * s, y, j * s + s), Vector3(s, 0f, 0f), Vector3(0f, 0f, -s), i * s, -j * s)
            for (p in ctx.walls.spans(ctx.root)) {
                val o = Vector3(p.base.x, ctx.floor + p.base.y, p.base.z) + p.normal * 0.015f - c
                face(o - p.along * (p.width / 2), p.along * p.width, Vector3(0f, p.height, 0f), 0f, 0f, p.width, p.height)
            }
            for (t in ctx.walls.tops(ctx.root)) for (i in 1 until t.outline.size - 1) {
                fun v(n: Int) = Vector3(t.outline[n].x - c.x, t.y + 0.008f - c.y, t.outline[n].z - c.z)
                fun uv(q: Vector3) = Vector2(q.x, -q.z)
                val a = v(0); val b = v(i); val d = v(i + 1)
                quadUv(a, b, d, a, uv(a), uv(b), uv(d), uv(a))
            }
        }.place(c).also { ctx.root.addChild(it) } }
        around.play("scan", c, 0.8f)
    }

    private fun com.jamesashley.ouija.kit.scene.MeshBuilder.face(o: Vector3, a: Vector3, b: Vector3, u: Float, v: Float, w: Float = 1f, h: Float = 1f) =
        quadUv(o, o + a, o + a + b, o + b, Vector2(u, v), Vector2(u + w, v), Vector2(u + w, v + h), Vector2(u, v + h))

    private fun outline() {
        val m = line ?: return
        val o = table.outline
        rim?.removeFromParent(); rim = null
        if (o.size < 3) return
        drawn = o
        // One band all the way round, its corners rounded: separate strips lay over each other inside each corner and left a notch outside.
        val line = rounded(o.map { it + Vector3(0f, 0.004f, 0f) })
        if (line.size < 3) return
        val whole = line.indices.sumOf { dist(line[it], line[(it + 1) % line.size]).toDouble() }.toFloat()
        length = closing(whole)
        val stretch = length / whole
        val across = line.indices.map { i ->
            val a = (line[i] - line[(i + line.size - 1) % line.size]).normalized().cross(UP); val b = (line[(i + 1) % line.size] - line[i]).normalized().cross(UP)
            val mid = (a + b).normalized()
            // As wide across the bend as along the side.
            mid * (WIDTH / 2 / (mid.x * a.x + mid.y * a.y + mid.z * a.z).coerceAtLeast(0.5f))
        }
        rim = meshEntity("survey-rim", m.material) {
            var u = 0f
            for (i in line.indices) {
                val j = (i + 1) % line.size; val a = line[i]; val b = line[j]; val v = u + dist(a, b) * stretch
                quadUv(a - across[i], b - across[j], b + across[j], a + across[i], Vector2(u, 0f), Vector2(v, 0f), Vector2(v, 1f), Vector2(u, 1f))
                u = v
            }
        // Before the figures that stand on the table, which it would shine through.
        }.also { it.components.set(com.pico.spatial.core.ecs.SortAsUIElementComponent(-30f)); ctx.root.addChild(it) }
    }

    /** The outline [o] with a small bend in place of each corner. */
    private fun rounded(o: List<Vector3>): List<Vector3> {
        val c = o.filterIndexed { i, p -> dist(p, o[(i + 1) % o.size]) > 0.01f }
        return c.indices.flatMap { i ->
            val p = c[i]; val a = c[(i + c.size - 1) % c.size]; val b = c[(i + 1) % c.size]
            val r = minOf(BEND, dist(p, a) * 0.45f, dist(p, b) * 0.45f)
            val s = p + (a - p).normalized() * r; val e = p + (b - p).normalized() * r
            List(BENDS + 1) { k -> val t = k / BENDS.toFloat(); s * ((1 - t) * (1 - t)) + p * (2 * t * (1 - t)) + e * (t * t) }
        }
    }

    /**
     * The length near [l] at which the line's end meets its beginning: the `Edge` graph waves it by 23 and 41 radians a
     * metre and sends a light along it 1.3 times a metre, and each must come out whole.
     */
    private fun closing(l: Float): Float = (-120..120).map { l * (1f + it * 0.0015f) }.minBy { x ->
        fun off(turns: Float) = abs(turns - round(turns))
        off(x * 23f / TAU) + off(x * 41f / TAU) + 0.6f * off(x * 1.3f)
    }

    /** Draws round the table as it now lies, whole and at once, while its height is being set. [clear] takes it away. */
    fun mark() { age = -1f; room?.removeFromParent(); room = null; wave?.set("Gain", 0f); outline(); line?.set("Drawn", length * 1.02f + 0.02f); line?.set("Gain", 0.9f) }

    /** The light leaps up once: that one. */
    fun flare() { flare = 1f }

    /** [age] of the light going over the table she is looking at; negative: it is not. */
    private var sought = -1f
    /** The light goes once over the top of the table that was found, from the middle out, as if she looked it over. */
    fun seek() {
        val o = table.outline
        if (o.size < 3 || wave == null) return
        room?.removeFromParent(); room = null
        val n = o.size.toFloat()
        val c = Vector3(o.sumOf { it.x.toDouble() }.toFloat() / n, o.sumOf { it.y.toDouble() }.toFloat() / n, o.sumOf { it.z.toDouble() }.toFloat() / n)
        room = meshEntity("survey-top", wave.material) {
            // A fan from the middle, a hair above the top, with uv in metres as the room's has.
            fun v(q: Vector3) = Vector3(q.x - c.x, q.y + 0.006f - c.y, q.z - c.z)
            fun uv(q: Vector3) = Vector2(q.x, -q.z)
            val m = Vector3(0f, 0.006f, 0f)
            for (i in o.indices) { val b = v(o[i]); val d = v(o[(i + 1) % o.size]); quadUv(m, b, d, m, uv(m), uv(b), uv(d), uv(m)) }
        }.place(c).also { ctx.root.addChild(it) }
        reach = o.maxOf { dist(Vector3(it.x, c.y, it.z), c) }
        sought = 0f
        around.play("scan", c, 0.45f)
    }
    private var reach = 1f

    fun clear() { sought = -1f; age = -1f; room?.removeFromParent(); room = null; rim?.removeFromParent(); rim = null; wave?.set("Gain", 0f); line?.set("Gain", 0f) }

    private fun choose() { chosen = age; again = AGAIN; outline(); flare = 0.6f }

    fun update(dt: Float) {
        if (age < 0f) return
        age += dt; pulse += dt
        if (sought >= 0f) {
            // Over the table only: out to its far corners in a second and a little, and gone soon after.
            sought += dt
            wave?.set("Radius", 0.03f + reach * 1.15f * smooth(sought / 1.3f))
            wave?.set("Gain", 0.9f * smooth(sought / 0.25f) * (1f - smooth((sought - 1.5f) / 0.8f)))
            if (sought > 2.4f) { sought = -1f; room?.removeFromParent(); room = null }
        } else {
            wave?.set("Radius", 0.2f + 1.75f * pulse)
            wave?.set("Gain", 0.95f * smooth(pulse / 0.4f) * (1f - smooth((pulse - 2.9f) / 0.9f)))
        }
        if (pulse > 4f && sought < 0f) { if (chosen < 0f) pulse() else if (room != null) { room?.removeFromParent(); room = null } }
        again -= dt
        if (chosen < 0f) {
            // A run with no player has no head to bow.
            if (ctx.look.y < DOWN || ctx.autoplay) looked += dt
            if (looked < enough || again > 0f) return
            again = AGAIN
            if (table.seek()) { table.report(); choose() }
            else if (age > listed) { listed = age + 3f; table.report() }
            return
        }
        // The scan goes on drawing the table larger and truer for a moment: follow it until she comes.
        if (table.real && running && again <= 0f) { again = AGAIN; if (table.seek() && moved()) { changed = age; outline() } }
        // It stays until the board is down on it, or a while, if this lesson has none.
        if (table.shown || age > chosen + 22f) fade = (fade - dt / 2.5f).coerceAtLeast(0f)
        flare = (flare - dt / 1.4f).coerceAtLeast(0f)
        line?.set("Drawn", length * 1.02f * smooth((age - chosen) / 1.6f) + 0.02f)
        line?.set("Gain", fade * (0.85f + 0.12f * sin(age * 2.2f) + 0.9f * flare))
        if (fade <= 0f) clear()
    }

    private companion object {
        /** How long the table found is shown before she comes. */
        const val SHOWN = 2f
        /** She waits until the scan has left the table alone this long, but no longer than [LONGEST] after it was found. */
        const val STILL = 1.5f
        const val LONGEST = 5f
        /** Of the line round the table, and how far from a corner it begins to bend, in how many pieces. */
        const val WIDTH = 0.085f
        const val BEND = 0.10f
        const val BENDS = 10
        /** The look's height (of a unit vector) that counts as down: about 20 degrees. */
        const val DOWN = -0.35f
        /** Seconds of looking down before anything is chosen, so that the scan is of now. */
        const val ENOUGH = 1.2f
        const val ENOUGH_ANEW = 4f
        const val STUCK = 5f
        const val PATIENCE = 12f
        const val AGAIN = 0.4f
    }
}
