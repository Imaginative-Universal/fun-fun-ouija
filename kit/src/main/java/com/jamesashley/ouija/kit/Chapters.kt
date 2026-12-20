package com.jamesashley.ouija.kit

import android.util.Log
import com.jamesashley.ouija.kit.platform.Hands
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlinx.coroutines.launch

/**
 * One part of a game (a level, a case, a station, the title): it lives under its own [root], which the game removes
 * when the chapter ends, so everything a chapter makes must be a child of [root], never of `ctx.root`. The calls
 * mirror [FuiScene]. Panels are the game's (declared once in [Game.panels]); a chapter shows and hides them with
 * `ctx.show`, and must hide its own in [dispose].
 */
abstract class Chapter {
    lateinit var ctx: SceneContext
    lateinit var game: Game
    lateinit var root: Entity
    /** For the log and the save file. */
    open val name: String get() = javaClass.simpleName
    /** Seconds since this chapter's build() finished. */
    var age = 0f
        internal set

    open suspend fun build() {}
    open fun update(dt: Float) {}
    open fun tap(e: Entity): Boolean = false
    open fun dragStart(e: Entity): Boolean = false
    open fun dragBy(d: Vector3) {}
    open fun dragEnd() {}
    open fun hand(i: Int, p: Hands.Pinch?) {}
    open fun autoplay(t: Float, dt: Float) {}
    open fun dispose() {}
}

/**
 * A scene made of chapters, one alive at a time. [go] fades the current chapter out ([fade] 1 -> 0 over [FADE] s,
 * for the chapter to dim itself by), disposes it and removes its root, builds the next under a fresh root, and fades
 * it in. The chapter reached is saved under "chapter", so the game resumes there; Restart clears it.
 * Things shared by every chapter (a dimmer, music, the hands' drawing) belong to the game: make them in [shared].
 */
abstract class Game : FuiScene() {
    /** The chapters in order, as factories (a chapter object is used once). */
    abstract val chapters: List<() -> Chapter>
    var index = -1
        private set
    var current: Chapter? = null
        private set
    /** 0: nothing shown; 1: the chapter is fully in. Multiply a chapter's brightness by it. */
    var fade = 0f
        private set
    private var pending = -1
    private var building = false
    private var live = false

    /** Made once, before the first chapter. */
    open suspend fun shared() {}
    /** Each frame, before the chapter's update (also while switching). */
    open fun always(dt: Float) {}
    /** The chapter to start in: the saved one. Override to always start at the title. */
    open fun first(): Int = Save.int("chapter", 0).coerceIn(0, chapters.size - 1)
    /** Whether reaching chapter [i] is saved as progress (false for a title or an ending). */
    open fun saves(i: Int) = true

    /** Switches to chapter [i] (the next one by default). Safe to call from a chapter. */
    fun go(i: Int = index + 1) {
        if (i !in chapters.indices) { Log.w(Kit.TAG, "chapters: no chapter $i"); return }
        pending = i
    }

    final override suspend fun build() {
        shared()
        pending = first()
    }

    final override fun update(dt: Float) {
        always(dt)
        val c = current
        if (pending >= 0 && !building) {
            if (c != null && fade > 0f) {
                fade = (fade - dt / FADE).coerceAtLeast(0f)
                if (live) runCatching { c.update(dt) }.onFailure { Log.e(Kit.TAG, "chapter ${c.name} failed", it) }
                return
            }
            switch(pending); pending = -1
            return
        }
        if (c == null || !live) return
        if (fade < 1f) fade = (fade + dt / FADE).coerceAtMost(1f)
        c.age += dt
        c.update(dt)
    }

    private fun switch(i: Int) {
        current?.let { old ->
            live = false
            runCatching { old.dispose() }.onFailure { Log.e(Kit.TAG, "chapter ${old.name} dispose failed", it) }
            runCatching { old.root.removeFromParent() }
        }
        val next = chapters[i]()
        next.ctx = ctx; next.game = this
        next.root = Entity().apply {
            components.set(TransformComponent(Vector3(0f, 0f, 0f), Quat.identity(), Vector3(1f, 1f, 1f)))
            ctx.root.addChild(this)
        }
        current = next; index = i; building = true; fade = 0f
        if (saves(i)) Save.put("chapter", i)
        ctx.scope.launch {
            val t0 = System.nanoTime()
            runCatching { next.build() }.onFailure { Log.e(Kit.TAG, "chapter ${next.name} build failed", it) }
            Log.i(Kit.TAG, "chapter %d %s built in %.0f ms".format(i, next.name, (System.nanoTime() - t0) / 1e6))
            building = false; live = true
        }
    }

    final override fun tap(e: Entity) = if (live) current?.tap(e) ?: false else false
    final override fun dragStart(e: Entity) = if (live) current?.dragStart(e) ?: false else false
    final override fun dragBy(d: Vector3) { if (live) current?.dragBy(d) }
    final override fun dragEnd() { if (live) current?.dragEnd() }
    final override fun hand(i: Int, p: Hands.Pinch?) { if (live) current?.hand(i, p) }
    final override fun autoplay(t: Float, dt: Float) { if (live && pending < 0) current?.autoplay(t, dt) }
    override fun dispose() { runCatching { current?.dispose() } }

    companion object { const val FADE = 0.45f }
}
