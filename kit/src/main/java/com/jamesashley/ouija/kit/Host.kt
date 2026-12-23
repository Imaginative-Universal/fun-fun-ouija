package com.jamesashley.ouija.kit

import android.app.ActivityManager
import android.content.Context
import android.os.Process
import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jamesashley.ouija.kit.audio.Sfx
import com.jamesashley.ouija.kit.platform.Hands
import com.jamesashley.ouija.kit.platform.Head
import com.jamesashley.ouija.kit.platform.Walls
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.readLaunchHead
import com.jamesashley.ouija.kit.scene.yawQuat
import com.jamesashley.ouija.kit.ui.Display
import com.jamesashley.ouija.kit.ui.Ink
import com.jamesashley.ouija.kit.ui.KitTheme
import com.jamesashley.ouija.kit.ui.Plate
import com.pico.spatial.core.ecs.AttachmentPanelComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.dsl.DefaultStage
import com.pico.spatial.ui.platform.LocalStageUpperLimbRenderModelManager
import com.pico.spatial.ui.platform.ability.UpperLimbRenderMode
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * A flat SpatialUI panel the scene shows: [id], its size in dp (keep [hDp] at or under 700), and its content. A panel hides
 * what is behind the whole of it, the clear part too: with [hDp] null it is only as big as what it shows, at most [wDp]
 * wide, and [foot] says it is placed by the middle of its lower edge.
 */
class Panel(val id: String, val wDp: Int, val hDp: Int?, val foot: Boolean = false, val content: @Composable () -> Unit)

/** English or Chinese, by the menu's language setting. */
fun t(en: String, zh: String) = if (Kit.chinese) zh else en

/**
 * One scene. The host builds the Stage, anchors [SceneContext.root] under the player's head at launch (origin on
 * the floor below the eye, -z ahead), and calls [build] once, then [update] every frame. Input arrives through
 * [tap] and the drag calls (gaze-and-pinch or a mouse on the emulator) and [hand] (the direct pinch, headset only).
 */
abstract class FuiScene {
    /** Log tag and the title on the menu. */
    abstract val title: String
    open val titleZh: String get() = title
    open val palette = com.jamesashley.ouija.kit.ui.Palette()
    /** The words on the quit button. Whatever they say, it quits. */
    open val quitLabel: String get() = t("Quit", "退出")
    /** Where Menu and Quit hang, if not low on the left. It must never be behind anything: they are the way out. */
    open val menuAt: Vector3? get() = null
    /** How they are turned there (say, flat on a table), if not upright and facing the player; and their scale. */
    open val menuTurn: Quat? get() = null
    open val menuScale: Float get() = 1f
    /** Whether they are folded into one small tab just now, out of the picture. Pressed, the tab opens the menu, which has Quit in it. */
    open val menuFolded: Boolean get() = false
    /** One more button between Menu and Quit, if the scene has a use for it now, and what it does. */
    open val extraLabel: String? get() = null
    open fun extra() {}
    /** Whose games are saved, as the player knows them: said before they are all erased. */
    open val savedNames: List<String> get() = emptyList()
    /** The scene's own panels. The host adds the menu's two. */
    open val panels: List<Panel> = emptyList()
    lateinit var ctx: SceneContext

    /** What can be shown at once: made before [build], and moved by [opening] while that goes on. */
    open suspend fun prelude() {}
    open fun opening(dt: Float) {}
    /** Makes the scene, with [opening] on show. Runs on the main thread: put a `delay` between heavy parts so the frame is not held. */
    open suspend fun build() {}
    open fun update(dt: Float) {}
    /** The game stops (the menu is open, or the app is out of sight) and goes on: hold what plays on by itself. */
    open fun paused(on: Boolean) {}
    /** A tap (pinch and release) on [e]. True if taken. */
    open fun tap(e: Entity): Boolean = false
    /** A drag began on [e]. True to receive [dragBy] and [dragEnd]. */
    open fun dragStart(e: Entity): Boolean = false
    /** The drag moved by [d] metres in the root's frame. */
    open fun dragBy(d: Vector3) {}
    open fun dragEnd() {}
    /**
     * A hand's pinch this frame (0 left, 1 right), in the root's frame; null when that hand is not tracked. Called
     * every frame for both hands. [SceneContext.tips] has the index fingertips.
     */
    open fun hand(i: Int, p: Hands.Pinch?) {}
    /** Called each frame instead of waiting for input when the `autoplay` flag file is present. */
    open fun autoplay(t: Float, dt: Float) {}
    /** The scene is about to be thrown away (restart or quit). */
    open fun dispose() {}
    /** Restart was pressed: the save is being emptied, and nothing may be written to it from here any more. */
    open fun wiped() {}
}

/** What a scene can reach: the root, the head and hands, sounds, panels, the room scan, flags. */
class SceneContext(val context: Context, val root: Entity, val sfx: Sfx, val walls: Walls, internal val panelOf: (String) -> Entity?) {
    /** The host's coroutine scope (main thread), for work a scene starts after build(), such as a chapter's build. */
    lateinit var scope: kotlinx.coroutines.CoroutineScope
    /** Eye height above the root's origin at launch, metres. */
    var eyeHeight = 1.6f
    /** The eye this frame, root frame. */
    var eye = Vector3(0f, 1.6f, 0f)
    /** Unit gaze (eyes when tracked, else the face) this frame, root frame. */
    var look = Vector3(0f, 0f, -1f)
    /** Unit direction of the face this frame, root frame. */
    var face = Vector3(0f, 0f, -1f)
    /** Heading of the face, radians, 0 = -z. */
    var yaw = 0f
    /** The head is being turned so slowly that what hides from the eyes has not noticed yet: set by the scene, for all its parts. */
    var slow = false
    /** The floor's height in the root's frame (the scan's floor when found, else 0). */
    var floor = 0f
    /** Seconds since the scene was built. */
    var time = 0f
    /** Metres per panel dp. */
    var mPerDp = 0.0008f
    /** Index fingertips (left, right), root frame; null: not tracked. */
    val tips: Array<Vector3?> = arrayOf(null, null)
    /** Whether hand data has arrived at all (false on the emulator). */
    var handsLive = false
    /** Set true in build() to get every hand joint each frame in [jointPos]/[jointRot] (see Hands.jointPos). */
    var skeleton = false
    /** Hand joints, root frame, Hands.JOINTS a hand (left first), by HandJoint.Index.ordinal; filled when [skeleton]. */
    var jointPos: Array<Vector3?> = arrayOfNulls(52)
    var jointRot: Array<Quat?> = arrayOfNulls(52)
    /**
     * What each hand is doing (0 left, 1 right): curls, pinches, fist, flat, palm normal, twist, velocity. Read from
     * [jointPos] every frame when [skeleton] is on or a hand is faked. See platform/HandRig.kt.
     */
    val poses = arrayOf(com.jamesashley.ouija.kit.platform.HandPose(true), com.jamesashley.ouija.kit.platform.HandPose(false))
    /**
     * Set a hand's [com.jamesashley.ouija.kit.platform.FakePose] to drive that hand synthetically (the emulator has no
     * hands): the kit writes its joints into [jointPos], its index tip into [tips], and calls [FuiScene.hand] with a
     * pinch made from it, so the scene runs one code path. Null: the hand comes from the tracker. Set it in autoplay().
     */
    val fake: Array<com.jamesashley.ouija.kit.platform.FakePose?> = arrayOf(null, null)
    /** True while either hand is faked this frame. */
    var faking = false
        internal set
    /** The scene decides itself what lies over the player's hands: the system's cut-out of them is off. */
    var ownHands = false
    /** Whether [look] is the real eyes this frame (else the head's forward line). */
    var lookFromEyes = false
        internal set
    var autoplay = false
        internal set

    /** The panel entity [id] (null until the attachments are made). */
    fun panel(id: String): Entity? = panelOf(id)

    /** Shows panel [id] at [at] (root frame) turned to face the player, or hides it when [at] is null. */
    fun show(id: String, at: Vector3?, scale: Float = 1f) {
        val e = panelOf(id) ?: return
        if (at == null) e.move(PARKED) else e.move(at, facing(at), scale)
    }

    /** The rotation that turns a panel or display at [at] to face the eye (yaw only). */
    fun facing(at: Vector3): Quat = yawQuat(atan2(eye.x - at.x, eye.z - at.z))

    /** A point [dist] metres ahead of where the player faced at launch, at height [y]. */
    fun ahead(dist: Float, y: Float = eyeHeight, side: Float = 0f) = Vector3(side, y, -dist)

    /** What the menu's "Erase all saves" does once it is confirmed: empties the save and begins again. */
    var restart: () -> Unit = {}
    /** Opens the menu at that question, for a run with no player. */
    var askErase: () -> Unit = {}

    /** Whether the flag file [name] is in the app's external files dir (adb shell touch …/files/<name>). */
    fun flag(name: String): Boolean = File(context.getExternalFilesDir(null), name).exists()
}

/** The Stage: one app per scene; [make] builds a fresh scene (again on restart). */
fun fuiApp(scope: SpatialAppScope, make: () -> FuiScene) {
    with(scope) {
        DefaultStage {
            key(Kit.generation) { Host(make) }
        }
    }
}

private const val MENU_BTN = "kit.menubtn"
private const val MENU = "kit.menu"

@Composable
private fun Host(make: () -> FuiScene) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density
    val lengths = LocalPhysicalLengthConverter.current
    val metres = { px: Float -> lengths.dpToLength((px / density).dp, LengthUnit.Meters) }
    remember { Save.open(context); Kit.chinese = Save.bool("set.zh", Kit.chinese); 0 }
    val scene = remember { make() }
    Kit.TAG = scene.title.replace(" ", "")
    Ink.palette = scene.palette
    val sfx = remember { Sfx(context) }
    val walls = remember { Walls(context) }
    val head = remember { Head(context) }
    val hands = remember { Hands(context) }
    val stageYaw = remember { floatArrayOf(0f) }
    val limbs = LocalStageUpperLimbRenderModelManager.current
    val limbsOwn = remember { arrayOf<Boolean?>(null) }
    val dragging = remember { booleanArrayOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    /** The menu is asking whether everybody's save is really to be erased. */
    var erasing by remember { mutableStateOf(false) }
    var ready by remember { mutableStateOf(false) }
    val ctxHolder = remember { arrayOfNulls<SceneContext>(1) }
    val fakeJoints = remember { arrayOfNulls<Vector3>(52) }

    fun quit() {
        Log.i(Kit.TAG, "quit")
        runCatching { scene.dispose() }
        runCatching { context.getSystemService(ActivityManager::class.java)?.appTasks?.forEach { it.finishAndRemoveTask() } }
        scope.launch { delay(400); Process.killProcess(Process.myPid()) }
    }
    fun restart() { scene.wiped(); Save.reset(); Kit.generation++ }
    DisposableEffect(Unit) { onDispose { runCatching { scene.dispose() }; walls.stop(); head.stop(); hands.stop(); sfx.release() } }

    fun toRoot(x: Float, y: Float, z: Float): Vector3 {
        val c = cos(stageYaw[0]); val s = sin(stageYaw[0])
        val mx = metres(x); val my = -metres(y); val mz = metres(z)
        return Vector3(c * mx - s * mz, my, s * mx + c * mz)
    }
    fun px(w: Int, h: Int) = IntSize((w * density).toInt(), (h * density).toInt())

    SpatialView(
        modifier = Modifier.fillMaxSize()
            .pointerInput(Unit) {
                detectSpatialTapGesture(context, targetedToEntity = TargetEntity.any()) { tap ->
                    if (menuOpen) return@detectSpatialTapGesture
                    val e = tap.targetEntity ?: return@detectSpatialTapGesture
                    runCatching { scene.tap(e) }.onFailure { Log.e(Kit.TAG, "tap failed", it) }
                }
            }
            .pointerInput(Unit) {
                detectSpatialDragGesture(
                    context, targetedToEntity = TargetEntity.any(),
                    onDragStart = { _, v -> val e = v.targetEntity; if (!menuOpen && e != null) dragging[0] = runCatching { scene.dragStart(e) }.getOrDefault(false) },
                    onDragEnd = { _ -> if (dragging[0]) { dragging[0] = false; scene.dragEnd() } },
                    onDragCancel = { _ -> if (dragging[0]) { dragging[0] = false; scene.dragEnd() } },
                ) { v -> if (dragging[0]) scene.dragBy(toRoot(v.dragAmount.x, v.dragAmount.y, v.dragAmount.z)) }
            },
        attachments = {
            // A scene's panels draw only once its context exists (they may read ctx while composing).
            for (p in scene.panels) AttachmentPanel(p.id, size = p.hDp?.let { px(p.wDp, it) },
                alignment = if (p.foot) AttachmentPanelComponent.Alignment.BOTTOM_CENTER else AttachmentPanelComponent.Alignment.UNSPECIFIED) {
                KitTheme { if (ready) { if (p.hDp == null) Box(Modifier.widthIn(max = p.wDp.dp)) { p.content() } else p.content() } }
            }
            AttachmentPanel(MENU_BTN, size = px(310, 198)) { KitTheme { if (!menuOpen && ready && scene.menuFolded) MenuTab { menuOpen = true } else if (!menuOpen) MenuButton({ menuOpen = true }, if (ready) scene.extraLabel else null, { scene.extra() }, if (ready) scene.quitLabel else t("Quit", "退出"), ::quit) } }
            AttachmentPanel(MENU, size = px(560, 470)) {
                KitTheme {
                    if (menuOpen && erasing) ErasePanel(if (ready) scene.savedNames else emptyList(), keep = { erasing = false }, erase = { erasing = false; menuOpen = false; restart() }, quit = ::quit)
                    else if (menuOpen) MenuPanel(scene, close = { menuOpen = false }, erase = { erasing = true }, quit = ::quit)
                }
            }
        },
        initial = { content, attachments ->
            val root = Entity().apply {
                components.set(TransformComponent(Vector3(0f, 0f, 0f), Quat.identity(), Vector3(1f, 1f, 1f)))
                content.addEntity(this)
            }
            val panels = HashMap<String, Entity>()
            val ctx = SceneContext(context, root, sfx, walls) { panels[it] }
            ctxHolder[0] = ctx
            ctx.scope = scope
            ctx.restart = ::restart
            ctx.askErase = { erasing = true; menuOpen = true }
            scene.ctx = ctx
            scope.launch {
                ctx.mPerDp = lengths.dpToLength(1000.dp, LengthUnit.Meters) / 1000f
                Log.i(Kit.TAG, "panels: %.3f mm per dp".format(ctx.mPerDp * 1000f))
                val launchHead = readLaunchHead(root)
                if (launchHead != null) {
                    launchHead.eye.y.takeIf { it in 0.8f..2.2f }?.let { ctx.eyeHeight = it }
                    val at = Vector3(launchHead.eye.x, launchHead.eye.y - ctx.eyeHeight, launchHead.eye.z)
                    root.components[TransformComponent::class.java]?.apply { setPosition(at); quaternion = yawQuat(launchHead.yaw) }
                    stageYaw[0] = launchHead.yaw
                }
                ctx.eye = Vector3(0f, ctx.eyeHeight, 0f)
                for (id in scene.panels.map { it.id } + listOf(MENU_BTN, MENU)) {
                    attachments.entity(id)?.let { e -> root.addChild(e.place(PARKED)); panels[id] = e }
                }
                ctx.autoplay = ctx.flag("autoplay")
                walls.start()
                head.start()
                val t0 = System.nanoTime()
                runCatching { scene.prelude() }.onFailure { Log.e(Kit.TAG, "prelude failed", it) }
                Log.i(Kit.TAG, "opening after %.0f ms".format((System.nanoTime() - t0) / 1e6))
                scope.launch {
                    runCatching { scene.build() }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; Log.e(Kit.TAG, "build failed", it) }
                    ready = true // panels draw only now: they may read anything build() sets up (lateinit fields)
                    Log.i(Kit.TAG, "built in %.0f ms (autoplay=${ctx.autoplay})".format((System.nanoTime() - t0) / 1e6))
                }
                var worstGap = 0L; var slowFrames = 0; var logClock = 0f
                var last = System.nanoTime()
                var floorFound = false
                while (true) {
                    delay(16)
                    val now = System.nanoTime()
                    val dt = ((now - last) / 1e9f).coerceAtMost(0.1f)
                    val gapMs = (now - last) / 1_000_000
                    if (gapMs > worstGap) worstGap = gapMs
                    if (gapMs > 50) slowFrames++
                    if (!ready && gapMs > 90) Log.i(Kit.TAG, "loading: held for $gapMs ms")
                    last = now
                    Kit.tick++
                    ctx.time += dt
                    if (head.read(root)) {
                        head.eye?.let { ctx.eye = it }
                        head.look?.let { ctx.look = it }
                        head.face?.let { ctx.face = it }
                        ctx.lookFromEyes = head.fromEyes
                        ctx.yaw = head.yaw
                    }
                    if (!floorFound) runCatching { walls.floor(root) }.getOrNull()?.let { ctx.floor = it; floorFound = true; Log.i(Kit.TAG, "floor: %.2f".format(it)) }
                    hands.skeleton = ctx.skeleton
                    val real = hands.read(root, dt)
                    ctx.jointPos = hands.jointPos; ctx.jointRot = hands.jointRot
                    ctx.tips[0] = hands.tips[0]; ctx.tips[1] = hands.tips[1]
                    if (real.any { it != null }) ctx.handsLive = true
                    if (ctx.ownHands != limbsOwn[0]) {
                        limbsOwn[0] = ctx.ownHands
                        val r = runCatching { limbs.setUpperLimbRenderMode(if (ctx.ownHands) UpperLimbRenderMode.Hidden else UpperLimbRenderMode.Visible).toString() }.getOrElse { "failed: $it" }
                        Log.i(Kit.TAG, "hands: ${if (ctx.ownHands) "ours to cover" else "the real ones, over what is behind them"} ($r)")
                    }
                    val pinches = real.toMutableList()
                    ctx.faking = ctx.fake[0] != null || ctx.fake[1] != null
                    if (ctx.faking) {
                        val n = com.jamesashley.ouija.kit.platform.Joint.N
                        for (k in 0..1) {
                            val fp = ctx.fake[k]
                            if (fp != null) com.jamesashley.ouija.kit.platform.FakeHand.write(fp, fakeJoints, k * n, k == 0)
                            else for (j in 0 until n) fakeJoints[k * n + j] = hands.jointPos[k * n + j]
                        }
                        ctx.jointPos = fakeJoints
                    }
                    if (ctx.skeleton || ctx.faking) for (k in 0..1) ctx.poses[k].update(ctx.jointPos, dt)
                    if (ctx.faking) for (k in 0..1) if (ctx.fake[k] != null) {
                        val ps = ctx.poses[k]
                        val tip = ps.indexTip; val th = ps.thumbTip
                        ctx.tips[k] = tip
                        pinches[k] = if (tip == null || th == null) null else
                            Hands.Pinch(Vector3((tip.x + th.x) / 2, (tip.y + th.y) / 2, (tip.z + th.z) / 2), ps.pinch[0] > 0.8f, ps.pinch[0] > 0.9f)
                    }
                    // Menu and Quit stay in the room (not head-locked): low on the left of where the player faced at launch, or where the scene puts them.
                    val menuAt = (if (ready) scene.menuAt else null) ?: Vector3(-0.55f, ctx.eyeHeight - 0.62f, -0.75f)
                    val turn = if (ready) scene.menuTurn else null
                    if (!menuOpen && turn != null) ctx.panel(MENU_BTN)?.move(menuAt, turn, scene.menuScale)
                    else ctx.show(MENU_BTN, if (menuOpen) null else menuAt)
                    ctx.show(MENU, if (menuOpen) Vector3(ctx.eye.x - sin(ctx.yaw) * 0.9f, ctx.eyeHeight - 0.1f, ctx.eye.z - cos(ctx.yaw) * 0.9f) else null)
                    val still = menuOpen || (ready && Kit.hidden)
                    if (still != Kit.paused) runCatching { scene.paused(still) }
                    Kit.paused = still
                    if (!menuOpen && !ready) runCatching { scene.opening(dt) }.onFailure { Log.e(Kit.TAG, "opening failed", it) }
                    if (!still && ready) {
                        runCatching {
                            for (i in 0..1) scene.hand(i, pinches[i])
                            if (ctx.autoplay) scene.autoplay(ctx.time, dt)
                            scene.update(dt)
                        }.onFailure { Log.e(Kit.TAG, "frame failed", it) }
                    }
                    logClock += dt
                    if (logClock >= 10f) {
                        logClock = 0f
                        Log.i(Kit.TAG, "frames: worst gap $worstGap ms, $slowFrames over 50 ms in 10 s")
                        worstGap = 0L; slowFrames = 0
                    }
                }
            }
        },
    )
}

/** What is left of the two while nobody wants them. */
@Composable
private fun MenuTab(open: () -> Unit) {
    @Suppress("UNUSED_VARIABLE") val tick = Kit.tick
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Button(onClick = open, modifier = Modifier.width(112.dp).height(56.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Ink.TintLow, contentColor = Ink.Cyan),
        ) { Text("≡", fontSize = 28.sp, fontWeight = FontWeight.Bold) }
    }
}

/** Always there: the menu and, under it, Quit, one press each. What erases the saves is inside the menu, and asks first. */
@Composable
private fun MenuButton(open: () -> Unit, extraLabel: String?, extra: () -> Unit, quitLabel: String, quit: () -> Unit) {
    @Suppress("UNUSED_VARIABLE") val tick = Kit.tick
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
        Button(onClick = open, modifier = Modifier.width(300.dp).height(56.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Ink.TintLow, contentColor = Ink.Cyan),
        ) { Text("≡  " + t("Menu", "菜单"), fontSize = 28.sp, fontWeight = FontWeight.Bold) }
        if (extraLabel != null) Button(onClick = extra, modifier = Modifier.width(300.dp).height(56.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Ink.TintLow, contentColor = Ink.Cyan),
        ) { Text("↕  $extraLabel", maxLines = 1, fontSize = 24.sp, fontWeight = FontWeight.Bold) }
        Button(onClick = quit, modifier = Modifier.width(300.dp).height(56.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Ink.TintLow, contentColor = Ink.Red),
        ) { Text("✕  $quitLabel", maxLines = 1, fontSize = if (quitLabel.length > 8) 20.sp else 28.sp, fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun MenuPanel(scene: FuiScene, close: () -> Unit, erase: () -> Unit, quit: () -> Unit) {
    @Suppress("UNUSED_VARIABLE") val tick = Kit.tick
    Plate(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
            Text(t(scene.title, scene.titleZh).uppercase(), fontSize = 30.sp, fontFamily = Display, fontWeight = FontWeight.Bold, color = Ink.Cyan, letterSpacing = 4.sp)
            Choice(t("Resume", "继续"), true, Modifier.width(480.dp)) { close() }
            Row(Modifier.width(480.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Choice("English", !Kit.chinese, Modifier.weight(1f)) { Kit.chinese = false; Save.put("set.zh", false) }
                Choice("简体中文", Kit.chinese, Modifier.weight(1f)) { Kit.chinese = true; Save.put("set.zh", true) }
            }
            Row(Modifier.width(480.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Choice(t("Erase all saves", "清除所有存档"), false, Modifier.weight(1f)) { erase() }
                Choice(t("Quit", "退出"), false, Modifier.weight(1f), tone = Ink.Red) { quit() }
            }
        }
    }
}

/** Before everybody's save goes: whose they are. Keeping them is the big button, and Quit is here too. */
@Composable
private fun ErasePanel(saved: List<String>, keep: () -> Unit, erase: () -> Unit, quit: () -> Unit) {
    @Suppress("UNUSED_VARIABLE") val tick = Kit.tick
    val few = saved.take(5).joinToString(", ") + if (saved.size > 5) t(" and ${saved.size - 5} more", " 等${saved.size}人") else ""
    Plate(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
            Text(t("Erase all saves?", "清除所有存档？"), fontSize = 32.sp, fontFamily = Display, fontWeight = FontWeight.Bold, color = Ink.Cyan)
            Text(
                if (saved.isEmpty()) t("Nobody's game is saved yet. The game will begin again from the title.", "还没有存档。游戏将从标题重新开始。")
                else t("This erases every player's game, for good: $few.", "这将永久清除所有玩家的游戏：$few。"),
                fontSize = 21.sp, lineHeight = 28.sp, maxLines = 4, color = Ink.Text, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Choice(t("No, keep them", "不，保留"), true, Modifier.width(480.dp)) { keep() }
            Choice(t("Yes, erase them all", "是，全部清除"), false, Modifier.width(480.dp), tone = Ink.Red) { erase() }
            Choice(t("Quit the game", "退出游戏"), false, Modifier.width(240.dp)) { quit() }
        }
    }
}

@Composable
private fun Choice(label: String, on: Boolean, modifier: Modifier = Modifier, tone: androidx.compose.ui.graphics.Color = Ink.Text, act: () -> Unit) {
    Button(
        onClick = act, modifier = modifier.height(56.dp),
        colors = if (on) ButtonDefaults.buttonColors(containerColor = Ink.Cyan, contentColor = Ink.Ground)
        else ButtonDefaults.buttonColors(containerColor = Ink.Raised, contentColor = tone),
    ) { Text(label, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
}
