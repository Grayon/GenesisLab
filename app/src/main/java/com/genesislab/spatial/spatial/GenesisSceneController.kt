package com.genesislab.spatial.spatial

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.AssetManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import androidx.annotation.MainThread
import com.genesislab.spatial.audio.Cue
import com.genesislab.spatial.audio.GenesisAudioEngine
import com.genesislab.spatial.core.DemoDirector
import com.genesislab.spatial.core.GenesisRuntime
import com.genesislab.spatial.core.model.*
import com.genesislab.spatial.core.observeOnMain
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.AccessibilityComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.OpacityControllerComponent
import com.pico.spatial.core.ecs.ViewCoordinateSpace
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.DataProvider
import com.pico.spatial.tracking.hand.HandJoint
import com.pico.spatial.tracking.hand.HandPinch
import com.pico.spatial.tracking.hand.HandPose
import com.pico.spatial.tracking.hand.HandTrackingData
import com.pico.spatial.tracking.hand.HandTrackingProvider
import com.pico.spatial.tracking.hmd.HMDPose
import com.pico.spatial.tracking.hmd.HMDTrackingData
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import com.pico.spatial.ui.foundation.content.clearAccessibilityActions
import com.pico.spatial.ui.foundation.content.setAccessibilityActions
import com.pico.spatial.ui.foundation.gesture.SpatialPointerInfo
import com.pico.spatial.ui.foundation.gesture.data.InteractionKind
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.*
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

private const val INJECT = 0.28f
private const val MIN_SCALE = 0.72f
private const val MAX_SCALE = 1.42f
private const val UNFOLD_SCALE = 1.26f
private const val HAND_TRACKING_PERMISSION = "com.picovr.permission.HAND_TRACKING"
private const val CAROUSEL_IDLE_SPEED = 0.2094395f // 12 deg/s
private const val CAROUSEL_SELECTED_SPEED = 0.06981317f // 4 deg/s
private const val CAROUSEL_CYCLE_SECONDS = 10f
private const val CAROUSEL_REPLENISH_SECONDS = 1.2f
private const val CAROUSEL_LOW_STOCK = 4
private const val CAROUSEL_STOCK_TARGET = 6
private const val FRESH_ORB_PROTECT_MS = 28_000L
private val RECYCLE_BIN_LOCAL = Vector3(RECYCLE_BIN_LOCAL_VEC.x, RECYCLE_BIN_LOCAL_VEC.y, RECYCLE_BIN_LOCAL_VEC.z)
private val operationSequence = AtomicLong()
private val spin = Array(1440) { EulerAngles(0f, it * 0.25f, 0f) }
private val carouselOrbit = Array(1440) { i ->
    val a = i * TAU / 1440f
    Vector3(CAROUSEL_RADIUS * sin(a), CAROUSEL_Y, CAROUSEL_RADIUS * cos(a))
}
private val vortexScales = samples(65) { uniform(1f + 0.26f * it) }
private val vortexTilt = EulerAngles(14f, 0f, 0f)
// Emitters read left to right. The corresponding front slots fill from the centre out.
private val emitterSlots = intArrayOf(2, 0, 1, 3)
private val deskSizes = samples(701) { uniform(BASE_SCALE * (MIN_SCALE + (MAX_SCALE - MIN_SCALE) * it)) }

/** One result route for every catalog ID, independent of recipe, session and discovery status. */
internal enum class SynthesisVfx(
    val tier: BurstTier,
    val weather: RoomPhenomenon? = null,
    val strike: Boolean = false,
) {
    SUBTLE(BurstTier.SUBTLE),
    ICONIC(BurstTier.ICONIC),
    LIGHTNING(BurstTier.WEATHER_SPECTACLE, strike = true),
    STORM(BurstTier.WEATHER_SPECTACLE, RoomPhenomenon.STORM, strike = true),
    RAIN(BurstTier.WEATHER_SPECTACLE, RoomPhenomenon.RAIN),
    SNOW(BurstTier.WEATHER_SPECTACLE, RoomPhenomenon.SNOW),
    RAINBOW(BurstTier.WEATHER_SPECTACLE, RoomPhenomenon.RAINBOW),
    SUNBURST(BurstTier.WEATHER_SPECTACLE, RoomPhenomenon.SUNBURST),
    STAR_TEASE(BurstTier.WEATHER_SPECTACLE, RoomPhenomenon.STAR_TEASE);

    companion object {
        fun forElement(resultId: String): SynthesisVfx = when (resultId) {
            "lightning" -> LIGHTNING
            "storm" -> STORM
            "rain" -> RAIN
            "ice" -> SNOW
            "rainbow" -> RAINBOW
            "sun", "daynight" -> SUNBURST
            "star", "galaxy" -> STAR_TEASE
            "lava", "volcano", "campfire", "ocean", "crystal", "plant", "forest",
            "life", "creature", "moon", "cosmos" -> ICONIC
            "water", "fire", "earth", "wind", "mud", "steam", "rock", "sand", "cloud",
            "dust", "island", "seed", "glass", "flower", "fish", "time", "human",
            "village", "lighthouse", "city" -> SUBTLE
            else -> error("Missing synthesis VFX for $resultId")
        }
    }
}

private const val ALIGNED = "已对齐身前"
private val ZERO_VEC = Vec3(0f, 0f, 0f)

private fun Vector3.vec() = Vec3(x, y, z)
private fun Vec3.sdk() = Vector3(x, y, z)
private fun isFiniteNonZero(v: Vector3): Boolean =
    v.x.isFinite() && v.y.isFinite() && v.z.isFinite() && (v.x != 0f || v.y != 0f || v.z != 0f)
private val InteractionKind.remote get() = this == InteractionKind.GazePinch || this == InteractionKind.RayBasedPinch

private enum class HandSide { LEFT, RIGHT }

private class HandSample(
    val pos: Vector3?,
    val pinchScore: Float,
    val isPinching: Boolean,
)

private class TrackedHandState(
    val leftPos: Vector3?,
    val leftPinch: Float,
    val leftPinching: Boolean,
    val rightPos: Vector3?,
    val rightPinch: Float,
    val rightPinching: Boolean,
)

private fun extractHandSample(pose: HandPose?, pinch: HandPinch?): HandSample {
    val pinchScore = if (pinch != null && pinch.isReady && pinch.pinchValue.isFinite()) pinch.pinchValue else 0f
    val pinchByScore = pinch != null && pinch.isReady && pinchScore >= 0.52f
    var thumbTip: Vector3? = null
    var indexTip: Vector3? = null
    var palm: Vector3? = null
    var wrist: Vector3? = null
    val joints = pose?.handJoints
    if (joints != null) {
        for (i in joints.indices) {
            val joint = joints[i]
            val pos = joint.position
            if (!isFiniteNonZero(pos)) continue
            when (joint.index) {
                HandJoint.Index.THUMB_TIP -> thumbTip = pos
                HandJoint.Index.INDEX_TIP -> indexTip = pos
                HandJoint.Index.PALM -> palm = pos
                HandJoint.Index.WRIST -> wrist = pos
                else -> Unit
            }
        }
    }
    val pinchByTips = thumbTip != null && indexTip != null && distance(thumbTip, indexTip) <= 0.042f
    val isPinching = pinchByScore || pinchByTips
    val chosen = when {
        pinchByScore && isFiniteNonZero(pinch.pinchPose.position) -> pinch.pinchPose.position
        thumbTip != null && indexTip != null -> midpoint(thumbTip, indexTip)
        palm != null -> palm
        wrist != null -> wrist
        else -> null
    }
    return HandSample(chosen, pinchScore, isPinching)
}

private fun distance(a: Vector3, b: Vector3): Float {
    val x = a.x - b.x
    val y = a.y - b.y
    val z = a.z - b.z
    return sqrt(x*x + y*y + z*z)
}

private fun midpoint(a: Vector3, b: Vector3) =
    Vector3((a.x + b.x) / 2, (a.y + b.y) / 2, (a.z + b.z) / 2)

private fun arc(start: Vector3, end: Vector3, height: Float, shake: Float = 0f) = samples(48) { t ->
    val u = t * t * (3f - 2f * t)
    Vector3(
        start.x + (end.x - start.x) * u + shake * sin(3.5f * TAU * t) * (1f - t),
        start.y + (end.y - start.y) * u + 4f * height * t * (1f - t),
        start.z + (end.z - start.z) * u,
    )
}

/** Bake translations at creation, then index immutable SDK values from the ECS loop. */
@MainThread
private class CrystalMotion(
    val node: Node, centre: Vector3, private val phase: Float, private val rise: Float = 0.024f,
) {
    private val heights = samples(193) {
        Vector3(centre.x, centre.y - 0.004f + it * (rise + 0.008f), centre.z)
    }
    private var turn = 0f
    private var lift = 0f

    fun frame(dt: Float, time: Float, raised: Boolean) {
        lift = (lift + if (raised) dt * 5f else -dt * 5f).coerceIn(0f, 1f)
        val amplitude = 0.0035f * sin(time * 2.1f + phase)
        node.place(heights.at((0.004f + amplitude + rise * lift) / (rise + 0.008f)))
        turn = (turn + dt * (0.043f + 0.072f * lift)) % 1f
        node.rotate(spin[(turn * spin.size).toInt()])
    }
}

@MainThread
private class OrbBody(val orb: OrbInstance, val node: Node, val visualNode: Node) {
    val motion = CrystalMotion(visualNode, ORIGIN, orb.slotIndex * 1.7f)
    var load: Job? = null
    var flame: LivingFlameRig? = null
    var returning: Array<Vector3>? = null
    var age = 0f

    fun returnHome(target: Vector3, shake: Float = 0f) {
        returning = arc(node.position, target, 0.032f, shake)
        age = 0f
    }

    fun frame(dt: Float, liveSlot: Vector3) {
        val path = returning ?: return
        age += dt / 0.34f
        if (age >= 1f) {
            node.place(liveSlot)
            returning = null
        } else node.place(path.at(age))
    }
}

private sealed interface InputOwner
private object Idle : InputOwner
private class Scaling : InputOwner {
    var replayed = false
}
private class PendingPointer(
    val pointerId: Long,
    val target: Entity,
    var down: Vec3,
    var kind: InteractionKind,
    var sawPinch: Boolean,
    var pinchStartMs: Long,
    var downHandSide: HandSide? = null,
    var downHandRoot: Vec3? = null,
) {
    var last = down
    var active = false
    var seen = true
}

private class DeskMove(val pointerId: Long, val kind: InteractionKind) : InputOwner

private class HandGrab(
    val pointerId: Long,
    val body: OrbBody,
    val kind: InteractionKind,
    var handSide: HandSide?,
    val gazePull: GazePullMotion?,
    var recycleDwellSec: Float = 0f,
)

private class MultiGrab : InputOwner {
    val hands = GrabHands<HandGrab> { it.body }
    var partner: OrbBody? = null
    var strong = false
    var world = false
    var recycleBody: OrbBody? = null
}

private class Commit(
    val a: OrbBody, val b: OrbBody?, val session: Long, dragged: Boolean,
    val completion: CompletableDeferred<Boolean>?,
) : InputOwner {
    val id = "scene_${session}_${operationSequence.incrementAndGet()}"
    val destination = if (b == null) CORE else midpoint(a.node.position, b.node.position)
    val duration = if (dragged) 0.14f else 0.36f
    val pathA = arc(a.node.position, destination, if (dragged) 0.027f else 0.115f)
    val pathB = b?.let { arc(it.node.position, destination, if (dragged) 0.027f else 0.115f) }
    var age = 0f
    var queued = false
}

/** One instance per SpatialView.initial, never retained by the game session. */
@MainThread
internal class GenesisSceneController(
    private val content: SpatialViewContent,
    private val appContext: Context,
    assets: AssetManager,
    private val dockHeightMetres: Float,
    private val captionHeightMetres: Float,
) {
    private val store = GenesisRuntime.store
    private val ui = GenesisRuntime.ui
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())
    private val resources = SceneResourceRegistry()
    private val audio = GenesisAudioEngine(assets)
    val root = Entity().apply { setName("genesis_root") }
    private val rootNode = Node(root)
    private val hmdProvider = HMDTrackingProvider()
    private val handProvider = HandTrackingProvider()
    private val firstPose = AtomicReference<HMDPose?>()
    @Volatile private var latestPose: HMDPose? = null
    @Volatile private var latestRawHeadPos: Vector3? = null
    @Volatile private var latestHands: TrackedHandState? = null
    private var handListenerRegistered = false
    private var lastHandPermGranted = false
    private var handRetryTimer = 0f
    private val listener = object : DataProvider.DataListener<HMDTrackingData> {
        override fun onProvideData(data: HMDTrackingData) {
            // Tracking thread. Publish only immutable tracking data, never touch the scene here.
            val pose = data.hmdPose
            val p = pose.position
            val q = pose.rotation
            if (validRawHeadPose(p.x, p.y, p.z, q.x, q.y, q.z, q.w)) {
                latestRawHeadPos = p
            }
            if (!validHeadPose(p.x, p.y, p.z, q.x, q.y, q.z, q.w)) return
            latestPose = pose
            if (firstPose.get() == null) firstPose.compareAndSet(null, pose)
        }
    }
    private val handListener = object : DataProvider.DataListener<HandTrackingData> {
        override fun onProvideData(data: HandTrackingData) {
            // Tracking thread. Never call HandPose.joint() (can throw) and never touch ECS here.
            val left = extractHandSample(data.left, data.leftPinch)
            val right = extractHandSample(data.right, data.rightPinch)
            if (left.pos != null || right.pos != null) {
                latestHands = TrackedHandState(
                    left.pos, left.pinchScore, left.isPinching,
                    right.pos, right.pinchScore, right.isPinching,
                )
            }
        }
    }
    private var anchored = false
    private var rootYawRad = 0f
    private var seenRecenter = ui.recenterNonce
    private var alignedUntil = 0f
    private val desk = root.child("desk_root")
    private val moveHandle = desk.entity.child("workbench_move_handle", Vector3(0f, HANDLE_Y, HANDLE_Z))
    private val recycleVortex = desk.entity.child("recycle_vortex", RECYCLE_BIN_LOCAL)
    private var recycleVortexSwirl: Node? = null
    private var recycleVortexCore: Node? = null
    private var carouselTrackOuter: Node? = null
    private var carouselTrackAccent: Node? = null
    private var carouselAngle = 0f
    private var carouselSpeed = CAROUSEL_IDLE_SPEED
    private var carouselTimer = 0f
    private var carouselPendingReplace = 0
    private var carouselCycleQueued = false
    private var vortexHover = 0f
    private val pointers = mutableMapOf<Long, PendingPointer>()
    private val orphanIds = ArrayList<Long>(4)
    private val pendingPromotes = ArrayList<PendingPointer>(2)
    private val protectedOrbUntilMs = HashMap<String, Long>(ORB_LIMIT)
    private var nextRemotePromoteAtMs = Long.MAX_VALUE
    private var watchHandSide: HandSide? = null
    private var watchHandDownX = 0f
    private var watchHandDownY = 0f
    private var watchHandDownZ = 0f
    private var remoteHoldPromoteQueued = false
    private val releaseCooldowns = mutableMapOf<Long, Long>()
    private val world: MicroWorld
    private val effectsLayer: Node
    private val effects: SynthesisEffects
    private val lightningStrike: LightningStrikeEffect
    private val roomWeather: RoomWeatherEffects
    private val emitters = mutableMapOf<Long, String>()
    private val sculptures = ArrayList<CrystalMotion>(BASE_IDS.size)
    private var emitterFlame: LivingFlameRig? = null
    private val permanentOwners = ArrayList<Entity>()
    private var dockNode: Node? = null
    private var finalePanel: Node? = null
    private var lastCaptionFront = Float.NaN
    private val bodies = arrayOfNulls<OrbBody>(ORB_LIMIT)
    private var selection: OrbBody? = null
    private var demoJob: Job? = null
    private var owner: InputOwner = Idle
    private var last: GameSnapshot? = null
    private var unsubscribe: (() -> Unit)? = null
    private var closed = false
    private var time = 0f
    private var suppressTapUntil = 0L
    private var renderedScale = ui.deskScale.coerceIn(MIN_SCALE, MAX_SCALE)
    private var gestureScale = Float.NaN
    private var deskScale = 0f
    private var offsetX = Float.NaN
    private var offsetY = Float.NaN
    private var offsetZ = Float.NaN

    init {
        // HomeStage cannot dispose a controller whose constructor failed. The strike and
        // weather each own a private resource list in addition to the shared registry.
        try {
            world = MicroWorld(root, desk.entity, resources)
            effectsLayer = desk.entity.child("synthesis_layer")
            effects = SynthesisEffects(effectsLayer.entity, resources)
            lightningStrike = LightningStrikeEffect(root, desk.entity)
            roomWeather = try {
                RoomWeatherEffects(root, desk.entity)
            } catch (failure: Throwable) {
                lightningStrike.close()
                throw failure
            }
        } catch (failure: Throwable) {
            releaseScene()
            throw failure
        }
    }

    private fun hasHandTrackingPermission(): Boolean = try {
        appContext.checkSelfPermission(HAND_TRACKING_PERMISSION) == PackageManager.PERMISSION_GRANTED
    } catch (_: Throwable) {
        false
    }

    private fun ensureHandTrackingStarted() {
        if (closed) return
        val granted = hasHandTrackingPermission()
        lastHandPermGranted = granted
        if (!granted) return
        if (!handListenerRegistered) {
            try {
                handProvider.addListener(handListener)
                handListenerRegistered = true
            } catch (failure: Throwable) {
                Log.w("GenesisScene", "Hand tracking listener unavailable", failure)
                return
            }
        }
        val state = try { handProvider.state } catch (_: Throwable) { null }
        if (state != DataProvider.State.STARTED) {
            try {
                handProvider.start()
            } catch (failure: Throwable) {
                Log.w("GenesisScene", "Hand tracking unavailable; using chest fallback", failure)
            }
        }
    }

    private fun slotOrbitPosition(slotIndex: Int): Vector3 {
        val raw = (((carouselAngle / TAU) + slotIndex / 8f) % 1f + 1f) % 1f
        return carouselOrbit[(raw * carouselOrbit.size).toInt() % carouselOrbit.size]
    }

    fun start(dock: Entity?, caption: Entity?) {
        content.addEntity(root)
        dock?.let { dockNode = panel(it, "dock", "实验台快捷操作") }
        caption?.let { finalePanel = panel(it, "finale_caption", "星海终幕") }
        applyDeskPose(0f)
        runCatching {
            hmdProvider.addListener(listener)
            hmdProvider.start()
        }.onFailure { Log.w("GenesisScene", "Using default eye height", it) }
        ensureHandTrackingStarted()
        resources.model(moveHandle.entity, "grip_bar", Geometry.BOX, AQUA, 1f)
            .scale(Vector3(0.22f, 0.014f, 2f * HANDLE_CAP_RADIUS))
        for (i in 0..1) {
            resources.model(moveHandle.entity, "grip_cap_$i", Geometry.BALL, GOLD, HANDLE_CAP_RADIUS,
                Vector3(if (i == 0) -0.11f else 0.11f, 0f, 0f))
        }
        resources.boxHitTarget(moveHandle, Vector3(0.24f, HANDLE_HIT_HEIGHT, HANDLE_HIT_DEPTH),
            "拖动移动实验台", hover = true)
        carouselTrackOuter = resources.model(
            desk.entity, "carousel_orbit_track", Geometry.RING, AQUA, CAROUSEL_RADIUS,
            Vector3(0f, CAROUSEL_TRACK_Y, 0f), translucent = true,
        ).also { it.entity.components.set(OpacityControllerComponent(0.32f)) }
        carouselTrackAccent = resources.model(
            desk.entity, "carousel_orbit_accent", Geometry.RING, GOLD, CAROUSEL_RADIUS - 0.012f,
            Vector3(0f, CAROUSEL_TRACK_Y - 0.004f, 0f), translucent = true,
        ).also { it.entity.components.set(OpacityControllerComponent(0.24f)) }
        resources.model(recycleVortex.entity, "recycle_vortex_rim", Geometry.RING, GOLD, 0.078f)
        val swirl = recycleVortex.entity.child("recycle_vortex_swirl")
        resources.model(swirl.entity, "recycle_vortex_glow", Geometry.HALO_GLOW, VIOLET, 0.062f, translucent = true)
            .also { it.rotate(vortexTilt) }
        resources.model(swirl.entity, "recycle_vortex_inner", Geometry.RING, AQUA, 0.048f, translucent = true)
            .also { it.rotate(EulerAngles(-12f, 0f, 0f)) }
        recycleVortexSwirl = swirl
        recycleVortexCore = resources.model(recycleVortex.entity, "recycle_vortex_core", Geometry.JEWEL, VIOLET, 0.016f)
        recycleVortex.entity.components.set(
            AccessibilityComponent("炼金回收星璇，拖入元素球即可移走", "").apply { isAccessibilityElement = true }
        )
        clickable(world.core, "投入所选元素", permanent = true)
        BASE_IDS.forEachIndexed { i, id ->
            // generate_models.workbench: around(8, pi/8)[:4], radius 301 mm, rim top 39 mm.
            // Reverse iteration on the arc so water, fire, earth and wind read left to right.
            val angle = TAU / 16 + (3 - i) * TAU / 8
            val emitter = desk.entity.child("emitter_$id",
                Vector3(0.301f * cos(angle), 0.086f, 0.301f * sin(angle)))
            // Lift the source above the occupied slot's sightline so it can still be tapped.
            sculptures.add(CrystalMotion(emitter, emitter.position, i * 1.3f, rise = 0.090f))
            val def = store.catalog.elements.getValue(id)
            resources.hitTarget(emitter, 0.048f, "${def.nameZh}发射座")
            emitters[emitter.entity.id] = id
            if (id == "fire") {
                // Fire uses the AAA fluid-simulated 3D LivingFlameRig directly above the emitter pedestal.
                emitterFlame = LivingFlameRig(
                    emitter.entity, "emitter_living_flame", resources.flameResources(),
                    Vector3(0f, -0.042f, 0f), scale = 0.082f, seed = 0.15f,
                )
            } else {
                visual(emitter, def)
            }
            clickable(emitter, "取出${def.nameZh}", permanent = true)
        }
        unsubscribe = store.observeOnMain(::sync)
        if (!store.snapshot.isDemoSession && !store.snapshot.showFinale && store.snapshot.activeOrbs.isEmpty()) {
            store.cycleCarouselOrbs(lockedInstanceIds = emptySet(), targetCount = CAROUSEL_STOCK_TARGET, replaceCount = 0)
        }
        GenesisEcsSystem.attach(this)
        scope.launch { world.load() }
    }

    private fun anchorTo(pose: HMDPose?) {
        val anchor = if (pose == null) FALLBACK_ANCHOR else {
            val q = pose.rotation
            val forward = q.rotateVector(Vector3(0f, 0f, -1f))
            validateAndAnchorHeadPose(pose.position.vec(), q.x, q.y, q.z, q.w,
                received = true, forward = forward.vec())
        }
        rootYawRad = anchor.yawRad
        rootNode.place(anchor.rootPosition.sdk())
        rootNode.rotate(Quat(0f, sin(rootYawRad * 0.5f), 0f, cos(rootYawRad * 0.5f)))
        anchored = pose != null
    }

    fun recenterToHead() {
        if (closed) return
        cancelPointerDrags()
        anchorTo(latestPose)
        ui.setDeskOffsets(0f, 0f, 0f)
        applyDeskPose(0f)
        ui.interaction = ALIGNED
        alignedUntil = time + 1.2f
        audio.play(Cue.SELECT)
    }

    private fun panel(entity: Entity, name: String, label: String): Node {
        val panel = root.child(name, body = entity)
        entity.components.set(AccessibilityComponent(label, "").apply { isAccessibilityElement = true })
        content.setAccessibilityActions(entity, "scene.$name") {}
        permanentOwners.add(entity)
        return panel
    }

    private fun clickable(node: Node, label: String, permanent: Boolean = false) {
        if (permanent) permanentOwners.add(node.entity)
        // The owner carries collision, interaction and accessibility throughout a GLB swap.
        content.setAccessibilityActions(node.entity, "scene.${node.entity.getName()}") {
            onClick(label = label) { tap(node.entity) }
        }
    }

    private fun visual(node: Node, def: ElementDef): Job {
        val rgb = def.primaryColor.removePrefix("#").toInt(16)
        if (def.modelKey.startsWith("orb_")) {
            resources.model(node.entity, "pigment_${def.id}", Geometry.RING, rgb, 0.039f,
                Vector3(0f, -0.039f, 0f))
        }
        val proxy = resources.model(node.entity, "crystal_${def.id}", Geometry.BALL, rgb, 0.036f)
        return scope.launch {
            val model = resources.loadGlbSafe("${def.modelKey}.glb") ?: return@launch
            // The collision/interaction owner survives the visual swap. A cancelled slot can't resurrect.
            if (!isActive || closed || !node.entity.valid || !node.entity.addChild(model)) model.destroy()
            else proxy.entity.destroy()
        }
    }

    private fun spawn(orb: OrbInstance, from: Vector3?) {
        val slot = slotOrbitPosition(orb.slotIndex)
        val node = desk.entity.child(orb.instanceId, from ?: slot)
        val visualNode = node.entity.child("visual_${orb.instanceId}")
        val def = store.catalog.elements.getValue(orb.elementId)
        val body = OrbBody(orb, node, visualNode)
        bodies[orb.slotIndex] = body
        resources.hitTarget(node, 0.046f, "${def.nameZh}，第${orb.slotIndex + 1}槽")
        if (orb.elementId == "fire") {
            body.flame = LivingFlameRig(
                visualNode.entity, "orb_living_flame_${orb.slotIndex}", resources.flameResources(),
                Vector3(0f, -0.042f, 0f), scale = 0.080f, seed = orb.slotIndex * 0.73f + 0.4f,
            )
        } else {
            body.load = visual(visualNode, def)
            body.flame = when (orb.elementId) {
                "lava", "campfire", "volcano" -> LivingFlameRig(
                    visualNode.entity, "orb_living_flame_${orb.slotIndex}", resources.flameResources(),
                    Vector3(0f, 0.008f, 0f), scale = 0.046f, seed = orb.slotIndex * 0.91f + 0.8f,
                )
                else -> null
            }
        }
        node.entity.components[AccessibilityComponent::class.java]?.value =
            if (store.snapshot.isDemoSession) "演示中" else "可选取"
        clickable(node, "选择或合成${def.nameZh}")
        if (from != null) body.returnHome(slot)
    }

    private fun remove(body: OrbBody) {
        body.load?.cancel()
        body.flame?.destroy()
        body.flame = null
        content.clearAccessibilityActions(body.node.entity)
        releaseCooldowns.remove(body.node.entity.id)
        protectedOrbUntilMs.remove(body.orb.instanceId)
        body.node.entity.destroy()
        bodies[body.orb.slotIndex] = null
    }

    private fun playSynthesis(event: GameEvent.CombineSuccess): Vector3 {
        // Sample before removing the ingredients. Both the strike and the identity synthesis
        // layer inherit the desk pose, so the contact point stays in desk-local metres.
        val a = body(event.first.instanceId)?.node?.position ?: slotOrbitPosition(event.first.slotIndex)
        val b = body(event.second.instanceId)?.node?.position ?: slotOrbitPosition(event.second.slotIndex)
        val strikePoint = midpoint(a, b)
        val vfx = SynthesisVfx.forElement(event.result.elementId)
        val first = event.record.isFirstDiscovery
        val def = store.catalog.elements.getValue(event.result.elementId)
        val primaryRgb = def.primaryColor.removePrefix("#").toInt(16)
        val accentRgb = def.accentColor.removePrefix("#").toInt(16)
        effects.combine(strikePoint, first, vfx.tier, primaryRgb, accentRgb)
        vfx.weather?.let { roomWeather.trigger(it) }
        if (vfx.strike) lightningStrike.trigger(strikePoint)
        audio.playSynthesis(event.result.elementId, first, strikePoint.x, strikePoint.z)
        return strikePoint
    }

    private fun sync(state: GameSnapshot) {
        if (closed) return
        val previous = last
        last = state
        val continuing = previous != null && previous.sessionId == state.sessionId
        val event = if (continuing) state.lastEvent else null
        val success = event as? GameEvent.CombineSuccess
        if (!continuing || event is GameEvent.TableCleared) {
            demoJob?.cancel()
            demoJob = null
            audio.stopAll()
            cancelInput()
            effects.reset()
            lightningStrike.reset()
            roomWeather.reset()
            select(null)
            if (event is GameEvent.TableCleared) {
                carouselTimer = -CAROUSEL_CYCLE_SECONDS
            } else if (!continuing) {
                carouselTimer = 0f
            }
            protectedOrbUntilMs.clear()
            for (sculpture in sculptures) {
                sculpture.node.entity.components[AccessibilityComponent::class.java]?.value =
                    if (state.isDemoSession) "演示中" else "可取出"
            }
        }
        if (previous == null || !continuing || state.worldStage != previous.worldStage ||
            state.discoveredIds != previous.discoveredIds) ui.hintRevealLevel = 0
        if (event is GameEvent.WorldEvolved || event is GameEvent.BonusWorldEffectActivated ||
            (event is GameEvent.FinaleTriggered && previous?.worldStage != state.worldStage)) effects.evolve()
        if (event is GameEvent.CombineSuccess || event is GameEvent.WorldEvolved ||
            event is GameEvent.BonusWorldEffectActivated) {
            if (carouselTimer >= 0f) carouselTimer = 0f
        }
        when (event) {
            is GameEvent.OrbSpawned ->
                protectedOrbUntilMs[event.orb.instanceId] = SystemClock.uptimeMillis() + FRESH_ORB_PROTECT_MS
            is GameEvent.CombineSuccess ->
                protectedOrbUntilMs[event.result.instanceId] = SystemClock.uptimeMillis() + FRESH_ORB_PROTECT_MS
            else -> Unit
        }
        roomWeather.setFinale(state.showFinale)
        val point = success?.let { playSynthesis(it) }

        val input = owner
        if (input is MultiGrab) {
            // A window can remove either ingredient while the other hand stays down.
            fun dropMissing(hand: HandGrab?) {
                if (hand != null && !state.contains(hand.body)) {
                    pointers.remove(hand.pointerId)
                    input.hands.release(hand.pointerId)
                }
            }
            dropMissing(input.hands.second)
            dropMissing(input.hands.first)
            if (input.hands.first == null) finishPointerDrag()
        } else if (input is Commit &&
            (!state.contains(input.a) || (input.b != null && !state.contains(input.b)))) {
            cancelInput()
        }
        for (existing in bodies) {
            if (existing != null && !state.contains(existing)) remove(existing)
        }
        for (orb in state.activeOrbs) {
            if (bodies[orb.slotIndex] == null) spawn(orb, if (orb == success?.result) point else null)
        }
        if (ui.selectedOrbInstanceId != null && body(ui.selectedOrbInstanceId) == null) select(null)
        world.sync(state, continuing)
        if (state.showFinale) {
            positionCaption()
        } else if (previous?.showFinale == true) {
            lightningStrike.fitBeforeCaption(Float.POSITIVE_INFINITY)
            effectsLayer.show(true)
            for (body in bodies) body?.node?.show(true)
        }
        dockNode?.show(!state.showFinale)
        finalePanel?.show(state.showFinale)
        recycleVortex.show(!state.showFinale)
        carouselTrackOuter?.show(!state.showFinale)
        carouselTrackAccent?.show(!state.showFinale)
        world.core.entity.components[AccessibilityComponent::class.java]?.value =
            WorldStage.entries[state.worldStage].titleZh
        when (event) {
            is GameEvent.OrbSpawned -> audio.play(Cue.SPAWN, bodies[event.orb.slotIndex]?.node?.position?.x ?: 0f)
            is GameEvent.CombineRejected -> {
                audio.play(Cue.REJECT)
                body(event.instanceA)?.let { it.returnHome(slotOrbitPosition(it.orb.slotIndex), -0.027f) }
                body(event.instanceB)?.let { it.returnHome(slotOrbitPosition(it.orb.slotIndex), 0.027f) }
            }
            is GameEvent.WorldEvolved -> audio.play(Cue.EVOLVE)
            is GameEvent.BonusWorldEffectActivated -> audio.play(Cue.BONUS)
            is GameEvent.FinaleTriggered -> audio.play(Cue.FINALE)
            else -> Unit
        }
        (owner as? MultiGrab)?.let { preview(it) }
        if (!continuing && state.isDemoSession) {
            demoJob = scope.launch {
                // Let the session-change notification drain before spawning the first orb.
                delay(120L)
                try {
                    GenesisRuntime.demo.play(demoScene)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (error: IllegalStateException) {
                    Log.w("GenesisScene", "Demo command did not complete", error)
                    if (store.snapshot.sessionId == state.sessionId) {
                        GenesisRuntime.demo.exit()
                        ui.interaction = "演示已中止，已还原实验台。"
                    }
                }
            }
        }
    }

    private val demoScene = object : DemoDirector.Scene {
        override fun spawn(element: String): OrbInstance? =
            store.spawnOrb(element, fromBaseEmitter = element in BASE_IDS)

        override fun select(orb: OrbInstance): Boolean {
            if (closed || owner !== Idle) return false
            val chosen = body(orb.instanceId) ?: return false
            this@GenesisSceneController.select(chosen)
            val other = bodies.firstOrNull { it != null && it !== chosen }
            ui.interaction = if (other == null) "投入世界 · ${name(chosen)}"
                else "合成 · ${name(chosen)} + ${name(other)}"
            return true
        }

        override suspend fun fly(first: OrbInstance, second: OrbInstance?): Boolean {
            if (closed || owner !== Idle || !store.snapshot.isDemoSession) return false
            val a = body(first.instanceId) ?: return false
            val b = second?.let { body(it.instanceId) ?: return false }
            val completion = CompletableDeferred<Boolean>()
            this@GenesisSceneController.fly(a, b, dragged = false, completion = completion)
            return completion.await()
        }
    }

    private fun GameSnapshot.contains(body: OrbBody) = activeOrbs.any { it.instanceId == body.orb.instanceId }

    private fun body(id: String?): OrbBody? =
        if (id == null) null else bodies.firstOrNull { it?.orb?.instanceId == id }

    private fun hit(entity: Entity?): OrbBody? =
        if (entity == null) null else bodies.firstOrNull { it != null && it.node.entity.id == entity.id }

    fun isWorldCore(entity: Entity) = !closed && !store.snapshot.isDemoSession &&
        (owner === Idle || owner is Scaling) && entity.id == world.core.entity.id

    fun isInteractiveTarget(entity: Entity) = !closed && !store.snapshot.isDemoSession &&
        (entity.id == world.core.entity.id || entity.id == moveHandle.entity.id ||
            entity.id in emitters || hit(entity) != null)

    fun isPointerDraggable(entity: Entity) = !closed && !store.snapshot.isDemoSession &&
        entity.id != world.core.entity.id &&
        (entity.id == moveHandle.entity.id || entity.id in emitters || hit(entity) != null)

    fun isTarget(entity: Entity) = !closed && !store.snapshot.isDemoSession && owner === Idle &&
        (entity.id == world.core.entity.id || entity.id in emitters || hit(entity) != null)

    fun beginScale() {
        if (closed || store.snapshot.isDemoSession || owner !== Idle) return
        pointers.clear()
        owner = Scaling()
    }

    fun scaleBy(factor: Float) {
        val gesture = owner as? Scaling ?: return
        if (!factor.isFinite() || factor <= 0f) return
        // Accumulate raw deltas independently of the smoothed ECS pose. Button changes
        // never enter this path, and dismissing the finale cannot retrigger it mid-pinch.
        val before = ui.deskScale
        val next = (before * factor).coerceIn(MIN_SCALE, MAX_SCALE)
        gestureScale = next
        ui.deskScale = next
        val state = store.snapshot
        if (!gesture.replayed && before <= UNFOLD_SCALE && next > UNFOLD_SCALE &&
            state.worldStage == WorldStage.COSMOS.index && !state.showFinale) {
            gesture.replayed = true
            store.replayFinale()
        }
    }

    fun endScale() {
        if (owner !is Scaling) return
        suppressTapUntil = SystemClock.uptimeMillis() + 80L
        owner = Idle
    }

    private fun select(chosen: OrbBody?) {
        selection = chosen
        if (chosen != null) audio.play(Cue.SELECT, chosen.node.position.x)
        ui.selectedOrbInstanceId = chosen?.orb?.instanceId
        ui.interaction = chosen?.let { "已选${name(it)} · 再选一颗合成，或投入世界" }
        effects.select(chosen?.node?.position)
        for (orb in bodies) {
            if (orb == null) continue
            orb.node.entity.components[AccessibilityComponent::class.java]?.value =
                if (orb === chosen) "已选中" else if (store.snapshot.isDemoSession) "演示中" else "可选取"
        }
    }

    private fun name(body: OrbBody) = store.catalog.elements.getValue(body.orb.elementId).nameZh

    fun tap(entity: Entity?): Boolean {
        if (closed || store.snapshot.isDemoSession || entity == null || owner !== Idle ||
            SystemClock.uptimeMillis() < suppressTapUntil) return false
        emitters[entity.id]?.let { return store.spawnOrb(it, fromBaseEmitter = true) != null }
        if (entity.id == world.core.entity.id) return injectSelected()
        val tapped = hit(entity) ?: return false
        val selected = body(ui.selectedOrbInstanceId)
        when {
            tapped === selected -> select(null)
            selected == null -> {
                tapped.returning = null
                tapped.node.place(slotOrbitPosition(tapped.orb.slotIndex))
                select(tapped)
            }
            else -> fly(selected, tapped, dragged = false)
        }
        return true
    }

    fun injectSelected(): Boolean {
        if (closed || store.snapshot.isDemoSession || owner !== Idle) return false
        val selected = body(ui.selectedOrbInstanceId) ?: return false
        fly(selected, null, dragged = false)
        return true
    }

    private fun viewPixelDeltaToStage(dxPx: Float, dyPx: Float, dzPx: Float): Vec3 {
        if (dxPx == 0f && dyPx == 0f && dzPx == 0f) return ZERO_VEC
        return runCatching {
            val origin = content.convertPosition(
                Vector3.ZERO,
                ViewCoordinateSpace.Local,
                content.localSpatialCoordinateSpace,
            )
            val end = content.convertPosition(
                Vector3(dxPx, dyPx, dzPx),
                ViewCoordinateSpace.Local,
                content.localSpatialCoordinateSpace,
            )
            Vec3(end.x - origin.x, end.y - origin.y, end.z - origin.z)
        }.getOrElse { ZERO_VEC }
    }

    private fun trackingHandToRoot(handPos: Vector3): Vec3? {
        val head = latestRawHeadPos ?: return null
        return trackingHandToRootLocal(handPos.vec(), head.vec(), rootYawRad)
    }

    private fun liveHandRoot(side: HandSide?): Vec3? {
        if (side == null) return null
        val state = latestHands ?: return null
        val handPos = if (side == HandSide.LEFT) state.leftPos else state.rightPos
        if (handPos == null) return null
        val rootPos = trackingHandToRoot(handPos) ?: return null
        return if (isValidTrackedHandRoot(rootPos)) rootPos else null
    }

    private fun targetRootX(entity: Entity): Float {
        hit(entity)?.let { return desk.position.x + it.node.position.x * deskScale }
        if (entity.id in emitters) {
            for (i in sculptures.indices) {
                val n = sculptures[i].node
                if (n.entity.id == entity.id) return desk.position.x + n.position.x * deskScale
            }
        }
        return 0f
    }

    private fun selectHandForGaze(excluded: HandSide?, orbRootX: Float = 0f): Pair<HandSide, Vec3>? {
        val state = latestHands ?: return null
        val leftRoot = if (excluded != HandSide.LEFT && state.leftPinching && state.leftPos != null) {
            trackingHandToRoot(state.leftPos)?.takeIf(::isValidTrackedHandRoot)
        } else null
        val rightRoot = if (excluded != HandSide.RIGHT && state.rightPinching && state.rightPos != null) {
            trackingHandToRoot(state.rightPos)?.takeIf(::isValidTrackedHandRoot)
        } else null
        return when (chooseGazeHandSide(state.leftPinch, leftRoot != null, state.rightPinch, rightRoot != null, orbRootX)) {
            -1 -> HandSide.LEFT to checkNotNull(leftRoot)
            1 -> HandSide.RIGHT to checkNotNull(rightRoot)
            else -> null
        }
    }

    private fun isRemoteHoldEligible(entity: Entity): Boolean =
        entity.id in emitters || hit(entity) != null

    private fun refreshNextRemotePromoteAtMs() {
        var earliest = Long.MAX_VALUE
        var watchSide: HandSide? = null
        var watchX = 0f
        var watchY = 0f
        var watchZ = 0f
        for (p in pointers.values) {
            if (!p.active && p.sawPinch && p.kind.remote && isRemoteHoldEligible(p.target)) {
                val at = p.pinchStartMs + REMOTE_HOLD_PROMOTE_MS
                if (at < earliest) earliest = at
                if (watchSide == null && p.downHandSide != null && p.downHandRoot != null) {
                    watchSide = p.downHandSide
                    watchX = p.downHandRoot!!.x
                    watchY = p.downHandRoot!!.y
                    watchZ = p.downHandRoot!!.z
                }
            }
        }
        nextRemotePromoteAtMs = earliest
        watchHandSide = watchSide
        watchHandDownX = watchX
        watchHandDownY = watchY
        watchHandDownZ = watchZ
    }

    // Zero-allocation primitive check used in frame(dt) while a remote pinch is pending.
    private fun watchHandPulled(): Boolean {
        val side = watchHandSide ?: return false
        val state = latestHands ?: return false
        val hand = (if (side == HandSide.LEFT) state.leftPos else state.rightPos) ?: return false
        val head = latestRawHeadPos ?: return false
        val rx = hand.x - head.x
        val ry = hand.y - head.y
        val rz = hand.z - head.z
        val c = cos(rootYawRad)
        val s = sin(rootYawRad)
        val liveX = c * rx - s * rz
        val liveY = REFERENCE_EYE_Y + ry
        val liveZ = s * rx + c * rz
        val dx = liveX - watchHandDownX
        val dy = liveY - watchHandDownY
        val dz = liveZ - watchHandDownZ
        return dx * dx + dy * dy + dz * dz >= REMOTE_HAND_PULL_SLOP * REMOTE_HAND_PULL_SLOP
    }

    private fun releaseCooldownUntil(entityId: Long): Long = releaseCooldowns[entityId] ?: 0L

    /** Unified pointer stream: Poke guard, Poke<->DirectPinch transitions, tap, instant hand-pull / 160ms Gaze-Hold pull, dual-hand grab, and orphan cleanup. */
    fun onPointerEvent(events: List<SpatialPointerInfo>): Boolean {
        if (closed || store.snapshot.isDemoSession || owner is Scaling || owner is Commit) return false
        val nowMs = SystemClock.uptimeMillis()
        var consumed = false
        var moved = false
        for (p in pointers.values) p.seen = false
        for (event in events) {
            val id = event.pointerId.value
            val existing = pointers[id]
            if (existing != null) existing.seen = true
            if (event.isDownEvent() || (existing == null && event.pressed && !event.isUpEvent())) {
                val target = event.targetedEntity ?: continue
                if (!isInteractiveTarget(target) || id in pointers) continue
                val p = event.position3D
                val down = Vec3(p.x, p.y, p.z)
                if (down.finite()) {
                    val sawPinch = event.kind != InteractionKind.Poke
                    val downHand = if (sawPinch && event.kind.remote) {
                        selectHandForGaze(excluded = null, orbRootX = targetRootX(target))
                    } else null
                    pointers[id] = PendingPointer(
                        id, target, down, event.kind, sawPinch,
                        if (sawPinch) nowMs else 0L,
                        downHand?.first, downHand?.second,
                    )
                }
                if (event.isDownEvent()) continue
            }
            val pointer = pointers[id] ?: continue
            pointer.seen = true
            if (pointer.active) consumed = true
            if (event.isUpEvent() || !event.pressed) continue
            val p = event.position3D
            val pos = Vec3(p.x, p.y, p.z)
            if (!pos.finite()) continue
            if (event.kind == InteractionKind.Poke) {
                if (pointer.active) {
                    // Opening thumb+index inside an orb/handle collider switches DirectPinch -> Poke while pressed:
                    // immediately release the active grab and return to Poke hover state.
                    pointer.active = false
                    pointer.sawPinch = false
                    pointer.kind = InteractionKind.Poke
                    pointer.down = pos
                    pointer.last = pos
                    pointer.pinchStartMs = 0L
                    pointer.downHandSide = null
                    pointer.downHandRoot = null
                    consumed = true
                    releasePointer(pointer.pointerId, cancel = false, nowMs = nowMs)
                } else {
                    if (pointer.sawPinch) {
                        val durationMs = (nowMs - pointer.pinchStartMs).coerceAtLeast(1L)
                        if (owner === Idle &&
                            isTapRelease(active = false, sawPinch = true, durationMs = durationMs, remote = pointer.kind.remote) &&
                            !isInReleaseCooldown(nowMs, suppressTapUntil) &&
                            !isInReleaseCooldown(nowMs, releaseCooldownUntil(pointer.target.id))
                        ) {
                            if (tap(pointer.target)) consumed = true
                        }
                    }
                    pointer.sawPinch = false
                    pointer.kind = InteractionKind.Poke
                    pointer.down = pos
                    pointer.last = pos
                    pointer.pinchStartMs = 0L
                    pointer.downHandSide = null
                    pointer.downHandRoot = null
                }
                continue
            }
            if (!pointer.sawPinch) {
                // Seamless Poke -> DirectPinch transition: start slop and tap timing cleanly from pinch onset.
                pointer.sawPinch = true
                pointer.kind = event.kind
                pointer.down = pos
                pointer.last = pos
                pointer.pinchStartMs = nowMs
                val downHand = if (event.kind.remote) {
                    selectHandForGaze(excluded = null, orbRootX = targetRootX(pointer.target))
                } else null
                pointer.downHandSide = downHand?.first
                pointer.downHandRoot = downHand?.second
                continue
            }
            // world.core is tap-only here so two-hand detectSpatialScaleGesture remains uncontested.
            if (!pointer.active && pointer.target.id == world.core.entity.id) {
                pointer.last = pos
                continue
            }
            if (!pointer.active && isInReleaseCooldown(nowMs, releaseCooldownUntil(pointer.target.id))) {
                pointer.down = pos
                pointer.last = pos
                continue
            }
            // Instant 1.4 cm tracked hand-pull OR 160 ms stationary Gaze-Hold promotion on orbs/emitters.
            if (!pointer.active && pointer.kind.remote && isRemoteHoldEligible(pointer.target)) {
                if (pointer.downHandRoot == null) {
                    val found = selectHandForGaze(excluded = null, orbRootX = targetRootX(pointer.target))
                    if (found != null) {
                        pointer.downHandSide = found.first
                        pointer.downHandRoot = found.second
                    }
                }
                val handPulled = crossesRemoteHandPull(pointer.downHandRoot, liveHandRoot(pointer.downHandSide))
                val holdReady = shouldAutoPromoteRemoteHold(
                    active = false,
                    sawPinch = pointer.sawPinch,
                    remote = true,
                    holdTargetEligible = true,
                    heldMs = nowMs - pointer.pinchStartMs,
                )
                if (handPulled || holdReady) {
                    pointer.last = pos
                    if (!promote(pointer)) {
                        pointers.remove(id)
                    } else {
                        pointer.active = true
                        consumed = true
                    }
                    continue
                }
            }
            // Include the initial displacement on promotion so a short drag immediately responds.
            val from = if (pointer.active) pointer.last else pointer.down
            val stageDelta = viewPixelDeltaToStage(pos.x - from.x, pos.y - from.y, pos.z - from.z)
            pointer.last = pos
            if (!stageDelta.finite() || stageDelta.dot(stageDelta) == 0f) continue
            if (!pointer.active) {
                if (!crossesGrabSlop(stageDelta, pointer.kind.remote)) continue
                if (!promote(pointer)) {
                    pointers.remove(id)
                    continue
                }
                pointer.active = true
                consumed = true
                // Freshly promoted remote grab lets GazePullMotion reel in cleanly without initial ray-miss delta.
                if (pointer.kind.remote) continue
            }
            val rootDelta = rotateInverseYaw(stageDelta, rootYawRad)
            when (val input = owner) {
                is DeskMove -> if (input.pointerId == id) {
                    ui.setDeskOffsets(ui.deskOffsetX + rootDelta.x, ui.deskOffsetY + rootDelta.y,
                        ui.deskOffsetZ + rootDelta.z)
                }
                is MultiGrab -> {
                    val grab = input.hands[id] ?: continue
                    val gaze = grab.gazePull
                    if (gaze != null) {
                        // While reeling/gliding or driven by live HandTrackingProvider, ignore event.position3D
                        // so eye saccades or floor ray-misses behind the moving orb never yank the held orb.
                        if (!gaze.isSettled || gaze.usingTrackedHand) continue
                        val filtered = filterRemotePointerDelta(stageDelta, rootDelta) ?: continue
                        moveOrb(grab, filtered)
                        moved = true
                    } else {
                        moveOrb(grab, rootDelta)
                        moved = true
                    }
                }
                else -> Unit
            }
        }
        if (moved) (owner as? MultiGrab)?.let { preview(it) }
        for (event in events) {
            if (!event.isUpEvent() && event.pressed) continue
            val pointer = pointers.remove(event.pointerId.value) ?: continue
            if (pointer.active) {
                consumed = true
                releasePointer(pointer.pointerId, cancel = !event.isUpEvent(), nowMs = nowMs)
            } else if (event.isUpEvent()) {
                val durationMs = (nowMs - pointer.pinchStartMs).coerceAtLeast(1L)
                if (owner === Idle &&
                    isTapRelease(active = false, sawPinch = pointer.sawPinch, durationMs = durationMs, remote = pointer.kind.remote) &&
                    !isInReleaseCooldown(nowMs, suppressTapUntil) &&
                    !isInReleaseCooldown(nowMs, releaseCooldownUntil(pointer.target.id))
                ) {
                    if (tap(pointer.target)) consumed = true
                }
            }
        }
        // Per-batch reconciliation: release any orphan pointer dropped from events due to tracking loss.
        if (pointers.isNotEmpty()) {
            orphanIds.clear()
            for (p in pointers.values) {
                if (!p.seen) orphanIds.add(p.pointerId)
            }
            for (i in orphanIds.indices) {
                val orphan = pointers.remove(orphanIds[i]) ?: continue
                if (orphan.active) {
                    consumed = true
                    releasePointer(orphan.pointerId, cancel = false, nowMs = nowMs)
                }
            }
        }
        refreshNextRemotePromoteAtMs()
        return consumed
    }

    private fun promote(pointer: PendingPointer): Boolean {
        val target = pointer.target
        if (!target.valid || target.id == world.core.entity.id) return false
        if (target.id == moveHandle.entity.id) {
            if (owner !== Idle) return false
            select(null)
            owner = DeskMove(pointer.pointerId, pointer.kind)
            ui.interaction = "拖动移动实验台 · 松手固定"
            return true
        }
        val input = if (owner === Idle) MultiGrab() else owner as? MultiGrab ?: return false
        val otherHandSide = input.hands.first?.handSide
        val grab = input.hands.acquire(pointer.pointerId) {
            val picked = hit(target) ?: takeFromEmitter(target) ?: return@acquire null
            if (pointer.kind.remote) {
                val startRoot = desk.position.vec() + picked.node.position.vec() * deskScale
                val tracked = selectHandForGaze(otherHandSide, startRoot.x)
                val resolved = resolveGazeHandTarget(tracked?.second, startRoot, desk.position.y)
                HandGrab(
                    pointerId = pointer.pointerId,
                    body = picked,
                    kind = pointer.kind,
                    handSide = if (resolved.fromTrackedHand) tracked?.first else null,
                    gazePull = GazePullMotion(startRoot, resolved, desk.position.y),
                )
            } else {
                HandGrab(pointer.pointerId, picked, pointer.kind, handSide = null, gazePull = null)
            }
        } ?: return false
        grab.body.returning = null
        if (owner === Idle) select(null)
        owner = input
        audio.playGrab(grab.body.node.position.x)
        return true
    }

    private fun takeFromEmitter(target: Entity): OrbBody? {
        val element = emitters[target.id] ?: return null
        val emitter = sculptures.first { it.node.entity.id == target.id }.node
        // Main-thread store notifications create the new body synchronously in sync().
        val spawned = store.spawnOrb(element, fromBaseEmitter = true) ?: return null
        val created = body(spawned.instanceId) ?: return null
        created.node.place(emitter.position)
        return created
    }

    private fun orbRoot(grab: HandGrab) = desk.position.vec() + grab.body.node.position.vec() * deskScale

    private fun moveOrb(grab: HandGrab, delta: Vec3) {
        val node = grab.body.node
        val local = node.position.vec() + delta * (1f / deskScale)
        node.place(clampOrbPosition(local, desk.position.vec(), deskScale).sdk())
    }

    private fun stepGrabs(input: MultiGrab, dt: Float, deskChanged: Boolean) {
        fun advance(grab: HandGrab?, other: HandGrab?): Boolean {
            if (grab == null) return false
            val gaze = grab.gazePull
            val delta = if (gaze != null) {
                var live = liveHandRoot(grab.handSide)
                // Lock handSide once assigned: never switch to the opposite hand mid-grab if camera loses view briefly.
                if (grab.handSide == null) {
                    val found = selectHandForGaze(other?.handSide, orbRoot(grab).x)
                    if (found != null) {
                        grab.handSide = found.first
                        live = found.second
                    }
                }
                gaze.step(orbRoot(grab), live, dt, desk.position.y)
            } else null
            val moved = if (delta != null || deskChanged) {
                moveOrb(grab, delta ?: ZERO_VEC)
                true
            } else false
            val p = grab.body.node.position
            val overMouth = isOverRecycleMouth(p.x, p.y, p.z)
            val gazeSettled = gaze == null || gaze.isSettled
            val wasArmed = isRecycleArmed(grab.recycleDwellSec, overMouth = true, gazeSettled = true)
            if (overMouth && gazeSettled && input.partner == null && !input.world) {
                grab.recycleDwellSec += dt
            } else {
                grab.recycleDwellSec = 0f
            }
            val nowArmed = isRecycleArmed(grab.recycleDwellSec, overMouth, gazeSettled)
            return moved || (wasArmed != nowArmed)
        }
        val movedFirst = advance(input.hands.first, input.hands.second)
        val movedSecond = advance(input.hands.second, input.hands.first)
        if (movedFirst || movedSecond) preview(input)
    }

    private fun preview(input: MultiGrab) {
        val firstGrab = input.hands.first ?: return
        val secondGrab = input.hands.second
        val first = firstGrab.body
        val second = secondGrab?.body
        val p = first.node.position
        var nearest: OrbBody? = null
        var best = MAGNET
        if (second != null) {
            best = distance(p, second.node.position)
            when (pairAction(best, releasing = false)) {
                PairAction.FUSE -> return fly(first, second, dragged = true)
                PairAction.LOCK -> nearest = second
                else -> Unit
            }
        } else {
            for (other in bodies) {
                if (other == null || other === first || other.returning != null) continue
                val d = distance(p, other.node.position)
                if (d < best) {
                    best = d
                    nearest = other
                }
            }
        }
        val strong = nearest != null && best < STRONG
        if (nearest != null && (nearest !== input.partner || (strong && !input.strong))) {
            audio.playMagnet(p.x, strong = strong)
        }
        input.partner = nearest
        input.strong = strong
        // Strict priority: magnet combine -> world injection -> dwell-armed recycle disposal.
        input.world = second == null && nearest == null && distance(p, CORE) < INJECT
        val recycleBody = when {
            nearest != null || input.world -> null
            isRecycleArmed(
                firstGrab.recycleDwellSec,
                isOverRecycleMouth(p.x, p.y, p.z),
                firstGrab.gazePull?.isSettled ?: true,
            ) -> first
            secondGrab != null && second != null && isRecycleArmed(
                secondGrab.recycleDwellSec,
                isOverRecycleMouth(second.node.position.x, second.node.position.y, second.node.position.z),
                secondGrab.gazePull?.isSettled ?: true,
            ) -> second
            else -> null
        }
        input.recycleBody = recycleBody
        effects.preview(p, nearest?.node?.position, input.world, strong)
        ui.interaction = when {
            second != null && nearest != null -> "两手靠近合成 · ${name(first)} + ${name(nearest)}"
            nearest != null -> "松手合成 · ${name(first)} + ${name(nearest)}"
            input.world -> "松手投入微缩世界"
            recycleBody != null -> "松手回收 · ${name(recycleBody)}"
            second != null -> "两手靠近合成"
            else -> "靠近另一颗球合成，或靠近世界核心"
        }
    }

    private fun releasePointer(id: Long, cancel: Boolean, nowMs: Long) {
        val input = owner
        if (input is DeskMove && input.pointerId == id) {
            releaseCooldowns[moveHandle.entity.id] = nowMs + RELEASE_COOLDOWN_MS
            suppressTapUntil = nowMs + RELEASE_COOLDOWN_MS
            finishPointerDrag()
            return
        }
        if (input !is MultiGrab) return
        val releasedGrab = input.hands.release(id) ?: return
        val released = releasedGrab.body
        releaseCooldowns[released.node.entity.id] = nowMs + RELEASE_COOLDOWN_MS
        suppressTapUntil = nowMs + RELEASE_COOLDOWN_MS
        val other = input.hands.first?.body
        // Strict priority: 1) two-hand fuse -> 2) single-hand magnet combine -> 3) world injection -> 4) dwell-confirmed recycle -> 5) return home.
        if (!cancel && other != null) {
            val d = distance(released.node.position, other.node.position)
            if (pairAction(d, releasing = true) == PairAction.FUSE) return fly(released, other, dragged = true)
        } else if (!cancel && input.partner != null) {
            return fly(released, input.partner, dragged = true)
        } else if (!cancel && input.world) {
            return fly(released, null, dragged = true)
        }
        val rp = released.node.position
        if (!cancel && isRecycleArmed(
                dwellSec = releasedGrab.recycleDwellSec,
                overMouth = isOverRecycleMouth(rp.x, rp.y, rp.z),
                gazeSettled = releasedGrab.gazePull?.isSettled ?: true,
            )
        ) {
            effects.combine(RECYCLE_BIN_LOCAL, first = false, tier = BurstTier.SUBTLE, primaryRgb = VIOLET, accentRgb = AQUA)
            audio.play(Cue.SELECT, RECYCLE_BIN_LOCAL.x)
            carouselTimer = -4.5f
            store.removeOrb(released.orb.instanceId)
            if (other == null) finishPointerDrag() else (owner as? MultiGrab)?.let { preview(it) }
            return
        }
        released.returnHome(slotOrbitPosition(released.orb.slotIndex))
        if (other == null) finishPointerDrag() else preview(input)
    }

    private fun finishPointerDrag() {
        effects.clearPreview()
        owner = Idle
        ui.interaction = null
    }

    fun cancelPointerDrags() {
        pointers.clear()
        nextRemotePromoteAtMs = Long.MAX_VALUE
        watchHandSide = null
        if (closed) return
        val input = owner
        if (input is MultiGrab) {
            input.hands.first?.body?.let { it.returnHome(slotOrbitPosition(it.orb.slotIndex)) }
            input.hands.second?.body?.let { it.returnHome(slotOrbitPosition(it.orb.slotIndex)) }
        }
        if (input is MultiGrab || input is DeskMove) finishPointerDrag()
    }

    private fun cancelInput() {
        cancelPointerDrags()
        handler.removeCallbacks(submit)
        handler.removeCallbacks(carouselCycleRunnable)
        handler.removeCallbacks(remoteHoldPromoteRunnable)
        carouselCycleQueued = false
        remoteHoldPromoteQueued = false
        // A concurrent removal may invalidate only one participant.
        val input = owner
        if (input is Scaling) endScale()
        if (input is Commit) {
            if (store.snapshot.contains(input.a)) input.a.returnHome(slotOrbitPosition(input.a.orb.slotIndex))
            if (input.b != null && store.snapshot.contains(input.b)) {
                input.b.returnHome(slotOrbitPosition(input.b.orb.slotIndex))
            }
        }
        owner = Idle
        effects.clearPreview()
        ui.interaction = null
        if (input is Commit) input.completion?.complete(false)
    }

    private fun fly(
        first: OrbBody, second: OrbBody?, dragged: Boolean, completion: CompletableDeferred<Boolean>? = null,
    ) {
        pointers.clear()
        nextRemotePromoteAtMs = Long.MAX_VALUE
        watchHandSide = null
        effects.clearPreview()
        first.returning = null
        second?.returning = null
        select(null)
        owner = Commit(first, second, store.snapshot.sessionId, dragged, completion)
        ui.interaction = if (second == null) "正在投入世界…" else "正在合成…"
    }

    // Notify the store after the ECS traversal. Synchronous observer diffs may create or destroy Entities.
    private val submit = Runnable {
        val command = owner as? Commit ?: return@Runnable
        val state = store.snapshot
        if (closed || !command.queued || command.session != state.sessionId ||
            !state.contains(command.a) || (command.b != null && !state.contains(command.b))) {
            cancelInput()
            return@Runnable
        }
        owner = Idle
        ui.interaction = null
        val accepted = if (command.b == null) {
            val event = store.injectIntoWorld(command.a.orb.instanceId, command.id)
            if (body(command.a.orb.instanceId) === command.a) {
                command.a.returnHome(slotOrbitPosition(command.a.orb.slotIndex))
            }
            event is GameEvent.WorldEvolved || event is GameEvent.FinaleTriggered ||
                event is GameEvent.BonusWorldEffectActivated
        } else {
            store.combine(command.a.orb.instanceId, command.b.orb.instanceId, command.id) != null
        }
        command.completion?.complete(accepted)
    }

    // Run outside ECS traversal so Entity spawns/destroys never happen inside System.onUpdate.
    private val carouselCycleRunnable = Runnable {
        carouselCycleQueued = false
        val state = store.snapshot
        if (closed || owner !== Idle || pointers.isNotEmpty() || state.isDemoSession || state.showFinale) {
            return@Runnable
        }
        val nowMs = SystemClock.uptimeMillis()
        val locked = HashSet<String>(ORB_LIMIT)
        selection?.orb?.instanceId?.let { locked.add(it) }
        for (body in bodies) {
            if (body != null && body.returning != null) locked.add(body.orb.instanceId)
        }
        val protIter = protectedOrbUntilMs.entries.iterator()
        while (protIter.hasNext()) {
            val entry = protIter.next()
            if (entry.value <= nowMs) protIter.remove()
            else locked.add(entry.key)
        }
        store.cycleCarouselOrbs(
            lockedInstanceIds = locked,
            targetCount = CAROUSEL_STOCK_TARGET,
            replaceCount = carouselPendingReplace,
        )
    }

    // Run outside ECS traversal so emitter-spawning auto-promotions never mutate Entities in System.onUpdate.
    private val remoteHoldPromoteRunnable = Runnable {
        remoteHoldPromoteQueued = false
        if (closed || store.snapshot.isDemoSession || (owner !== Idle && owner !is MultiGrab)) return@Runnable
        val nowMs = SystemClock.uptimeMillis()
        pendingPromotes.clear()
        for (p in pointers.values) {
            if (p.active || !p.sawPinch || !p.kind.remote || !isRemoteHoldEligible(p.target)) continue
            if (isInReleaseCooldown(nowMs, releaseCooldownUntil(p.target.id))) continue
            val pulled = crossesRemoteHandPull(p.downHandRoot, liveHandRoot(p.downHandSide))
            val held = shouldAutoPromoteRemoteHold(
                active = false,
                sawPinch = true,
                remote = true,
                holdTargetEligible = true,
                heldMs = nowMs - p.pinchStartMs,
            )
            if (pulled || held) {
                pendingPromotes.add(p)
            }
        }
        for (i in pendingPromotes.indices) {
            val p = pendingPromotes[i]
            if (promote(p)) {
                p.active = true
            } else {
                pointers.remove(p.pointerId)
            }
        }
        pendingPromotes.clear()
        refreshNextRemotePromoteAtMs()
    }

    private fun applyDeskPose(dt: Float): Boolean {
        val target = ui.deskScale.coerceIn(MIN_SCALE, MAX_SCALE)
        val delta = target - renderedScale
        // Only ease the hand-driven pose. Steppers and reset retain their immediate response.
        if (target != gestureScale || abs(delta) < 0.0005f) {
            renderedScale = target
            gestureScale = Float.NaN
        } else {
            renderedScale += delta * (1f - exp(-22f * dt))
        }
        val size = deskSizes[((renderedScale - MIN_SCALE) * 1000f).roundToInt()]
        val scaleChanged = deskScale != size.x
        val targetZ = minOf(ui.deskOffsetZ, maxDeskOffsetZ(size.x))
        val moved = offsetX != ui.deskOffsetX || offsetY != ui.deskOffsetY || offsetZ != targetZ
        if (!scaleChanged && !moved) return false
        if (scaleChanged) {
            deskScale = size.x
            desk.scale(size)
            world.setDeskScale(deskScale)
        }
        if (moved) {
            val follow = if (owner is DeskMove) 1f - exp(-35f * dt) else 1f
            offsetX = followOffset(offsetX, ui.deskOffsetX, follow)
            offsetY = followOffset(offsetY, ui.deskOffsetY, follow)
            offsetZ = followOffset(offsetZ, targetZ, follow).coerceAtMost(maxDeskOffsetZ(size.x))
            desk.place(Vector3(offsetX, BASE_DESK_Y + offsetY, BASE_DESK_Z + offsetZ))
        }
        positionDock()
        lastCaptionFront = Float.NaN
        return true
    }

    private fun followOffset(current: Float, target: Float, follow: Float) =
        if (follow == 1f || abs(target - current) < 0.0001f) target else current + (target - current) * follow

    private fun positionDock() {
        val panel = dockNode ?: return
        val layout = computeDockAndCaptionLayout(desk.position.vec(), deskScale, dockHeightMetres, captionHeightMetres)
        panel.place(layout.dock.sdk())
        panel.scale(uniform(layout.dockScale))
    }

    private fun positionCaption() {
        val panel = finalePanel ?: return
        val limit = (-PANEL_NEAR - CAPTION_GAP - desk.position.z) / deskScale
        var front = maxOf(SLOT_FRONT, effects.frontZ)
        for (body in bodies) {
            if (body == null) continue
            val edge = body.node.position.z + ORB_REACH
            body.node.show(edge <= limit)
            front = maxOf(front, edge)
        }
        effectsLayer.show(front <= limit)
        front = maxOf(front, lightningStrike.fitBeforeCaption(limit))
        val frontZ = maxOf(desk.position.z + front * deskScale, roomWeather.captionFrontZ)
        if (frontZ == lastCaptionFront) return
        lastCaptionFront = frontZ
        val layout = computeDockAndCaptionLayout(desk.position.vec(), deskScale, dockHeightMetres,
            captionHeightMetres, frontZ)
        panel.place(layout.caption.sdk())
        panel.scale(uniform(layout.captionScale))
    }

    fun frame(dt: Float) {
        if (closed) return
        time += dt
        if (latestHands == null) {
            handRetryTimer += dt
            val retryInterval = if (!lastHandPermGranted) 0.5f else 1.5f
            if (handRetryTimer >= retryInterval) {
                handRetryTimer = 0f
                val grantedNow = hasHandTrackingPermission()
                if (grantedNow) {
                    val justGranted = !lastHandPermGranted
                    lastHandPermGranted = true
                    val state = try { handProvider.state } catch (_: Throwable) { null }
                    if (justGranted || state != DataProvider.State.STARTED) {
                        ensureHandTrackingStarted()
                    }
                }
            }
        }
        if (seenRecenter != ui.recenterNonce) {
            seenRecenter = ui.recenterNonce
            recenterToHead()
        } else if (!anchored) {
            firstPose.get()?.let { anchorTo(it) }
        }
        if (alignedUntil > 0f && time >= alignedUntil) {
            alignedUntil = 0f
            if (ui.interaction == ALIGNED) ui.interaction = null
        }
        if (!remoteHoldPromoteQueued && (owner === Idle || owner is MultiGrab) &&
            ((nextRemotePromoteAtMs != Long.MAX_VALUE && SystemClock.uptimeMillis() >= nextRemotePromoteAtMs) ||
                watchHandPulled())
        ) {
            remoteHoldPromoteQueued = true
            handler.post(remoteHoldPromoteRunnable)
        }
        val deskChanged = applyDeskPose(dt)
        (owner as? MultiGrab)?.let { stepGrabs(it, dt, deskChanged) }
        audio.syncMute()
        val bright = time % 1.2f < 0.68f
        if (ui.targetBright != bright) ui.targetBright = bright
        for (i in sculptures.indices) sculptures[i].frame(dt, time, bodies[emitterSlots[i]] != null)
        emitterFlame?.frame(time)

        val command = owner as? Commit
        val grabs = owner as? MultiGrab
        val targetCarouselSpeed = when {
            grabs != null || owner is DeskMove || command != null || pointers.isNotEmpty() -> 0f
            selection != null -> CAROUSEL_SELECTED_SPEED
            else -> CAROUSEL_IDLE_SPEED
        }
        carouselSpeed += (targetCarouselSpeed - carouselSpeed) * (1f - exp(-8f * dt))
        carouselAngle = (carouselAngle + carouselSpeed * dt) % TAU

        val vortexHot = grabs?.recycleBody != null
        val nextVortexHover = (vortexHover + (if (vortexHot) 1f else -1f) * dt * 6f).coerceIn(0f, 1f)
        if (nextVortexHover != vortexHover) {
            vortexHover = nextVortexHover
            recycleVortex.scale(vortexScales.at(vortexHover))
        }
        val swirlIdx = (((time * 0.24f) % 1f) * spin.size).toInt() % spin.size
        val coreIdx = (((1f - (time * 0.36f) % 1f) % 1f) * spin.size).toInt() % spin.size
        recycleVortexSwirl?.rotate(spin[swirlIdx])
        recycleVortexCore?.rotate(spin[coreIdx])

        for (body in bodies) {
            if (body == null) continue
            body.flame?.frame(time)
            if (grabs?.hands?.holds(body) == true || body === command?.a || body === command?.b) continue
            val liveSlot = slotOrbitPosition(body.orb.slotIndex)
            if (body.returning != null) {
                body.frame(dt, liveSlot)
            } else {
                body.node.place(liveSlot)
                body.motion.frame(dt, time, body === selection)
            }
        }
        selection?.let { effects.followSelection(it.node.position) }
        if (command != null && !command.queued) {
            command.age += dt / command.duration
            command.a.node.place(command.pathA.at(command.age))
            if (command.b != null && command.pathB != null) command.b.node.place(command.pathB.at(command.age))
            if (command.age >= 1f) {
                command.queued = true
                handler.post(submit)
            }
        }

        val state = last
        if (state != null && !state.isDemoSession && !state.showFinale) {
            if (carouselTimer < 0f) {
                carouselTimer += dt
            } else if (owner === Idle && pointers.isEmpty() && !carouselCycleQueued) {
                carouselTimer += dt
                val lowStock = state.activeOrbs.size < CAROUSEL_LOW_STOCK
                if (lowStock && carouselTimer >= CAROUSEL_REPLENISH_SECONDS) {
                    carouselTimer = 0f
                    carouselPendingReplace = 0
                    carouselCycleQueued = true
                    handler.post(carouselCycleRunnable)
                } else if (carouselTimer >= CAROUSEL_CYCLE_SECONDS) {
                    carouselTimer = 0f
                    carouselPendingReplace = 2
                    carouselCycleQueued = true
                    handler.post(carouselCycleRunnable)
                }
            }
        }

        world.frame(dt, time)
        effects.frame(dt, time)
        lightningStrike.frame(dt)
        roomWeather.frame(dt, time)
        if (state?.showFinale == true) positionCaption()
    }

    fun close() {
        if (closed) return
        closed = true
        runCatching { hmdProvider.removeListener(listener) }
        runCatching { hmdProvider.stop() }
        if (handListenerRegistered) {
            runCatching { handProvider.removeListener(handListener) }
            handListenerRegistered = false
        }
        runCatching { handProvider.stop() }
        pointers.clear()
        orphanIds.clear()
        pendingPromotes.clear()
        protectedOrbUntilMs.clear()
        nextRemotePromoteAtMs = Long.MAX_VALUE
        watchHandSide = null
        releaseCooldowns.clear()
        unsubscribe?.invoke()
        unsubscribe = null
        handler.removeCallbacks(submit)
        handler.removeCallbacks(carouselCycleRunnable)
        handler.removeCallbacks(remoteHoldPromoteRunnable)
        carouselCycleQueued = false
        remoteHoldPromoteQueued = false
        scope.cancel()
        if (store.snapshot.isDemoSession) GenesisRuntime.demo.exit()
        owner = Idle
        emitterFlame?.destroy()
        emitterFlame = null
        for (body in bodies) {
            body?.flame?.destroy()
            body?.flame = null
        }
        dockNode = null
        finalePanel = null
        recycleVortexSwirl = null
        recycleVortexCore = null
        carouselTrackOuter = null
        carouselTrackAccent = null
        ui.selectedOrbInstanceId = null
        ui.interaction = null
        try {
            GenesisEcsSystem.detach(this)
            for (body in bodies) if (body != null) content.clearAccessibilityActions(body.node.entity)
            for (entity in permanentOwners) content.clearAccessibilityActions(entity)
            permanentOwners.clear()
        } finally {
            lightningStrike.close()
            roomWeather.close()
            releaseScene()
        }
    }

    private fun releaseScene() {
        try {
            root.destroy()
        } finally {
            resources.closeAll()
            audio.release()
        }
    }
}
