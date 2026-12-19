package com.genesislab.spatial.spatial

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
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.foundation.content.clearAccessibilityActions
import com.pico.spatial.ui.foundation.content.setAccessibilityActions
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.*
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

internal const val MAGNET = 0.13f
private const val STRONG = 0.085f
private const val INJECT = 0.28f
private const val MIN_SCALE = 0.72f
private const val MAX_SCALE = 1.42f
private const val UNFOLD_SCALE = 1.26f
private const val BASE_SCALE = 1.10f
private val operationSequence = AtomicLong()
private val spin = Array(1440) { EulerAngles(0f, it * 0.25f, 0f) }
// Emitters read left to right. The corresponding front slots fill from the centre out.
private val emitterSlots = intArrayOf(2, 0, 1, 3)
private val deskSizes = samples(701) { uniform(BASE_SCALE * (MIN_SCALE + (MAX_SCALE - MIN_SCALE) * it)) }
// LogWindow steppers use 2 cm vertically and 3 cm in depth. Bake every detent.
private val deskPositions = Array(14) { y ->
    Array(16) { z -> Vector3(0f, 1.285f + (y - 5) * 0.02f, -1.24f + (z - 10) * 0.03f) }
}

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

private const val REFERENCE_EYE_Y = 1.65f
private const val PANEL_NEAR = 0.20f
private const val CAPTION_GAP = 0.012f
private const val ORB_REACH = 0.075f
private val dockAnchor = Vector3(0f, 1.323f, -0.78f)
private val titleAnchor = Vector3(0f, 1.325f, -0.78f)
// Both panels move towards the eye in millimetre steps along their own reference rays.
private fun panelPositions(anchor: Vector3) =
    Array(((-anchor.z - PANEL_NEAR) * 1000f).roundToInt() + 1) { mm ->
        val z = anchor.z + mm * 0.001f
        Vector3(0f, REFERENCE_EYE_Y + (anchor.y - REFERENCE_EYE_Y) * (z / anchor.z), z)
    }
private val dockPositions = panelPositions(dockAnchor)
private val captionPositions = panelPositions(titleAnchor)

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

private fun slotPosition(slot: Int): Vector3 {
    // Alternate from the centre, outside both the 130 mm magnet and the expanded star tracks.
    // Raise the closest slots so their lower halos clear the dock, then curl back at the ends.
    val x = (slot / 2 + 0.5f) * 0.14f * if (slot % 2 == 0) -1f else 1f
    return Vector3(x, 0.132f - 0.10f * x*x, 0.480f - 0.95f * x*x)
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
private class OrbBody(val orb: OrbInstance, val node: Node, val slot: Vector3) {
    val motion = CrystalMotion(node, slot, orb.slotIndex * 1.7f)
    var load: Job? = null
    var flame: LivingFlameRig? = null
    var returning: Array<Vector3>? = null
    var age = 0f

    fun returnHome(shake: Float = 0f) {
        returning = arc(node.position, slot, 0.032f, shake)
        age = 0f
    }

    fun frame(dt: Float) {
        val path = returning ?: return
        age += dt / 0.34f
        if (age >= 1f) {
            node.place(slot)
            returning = null
        } else node.place(path.at(age))
    }
}

private sealed interface InputOwner
private object Idle : InputOwner
private class Scaling : InputOwner {
    var replayed = false
}
private class Dragging(val body: OrbBody) : InputOwner {
    var partner: OrbBody? = null
    var strong = false
    var world = false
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
    assets: AssetManager,
    dockHeightMetres: Float,
    captionHeightMetres: Float,
) {
    private val store = GenesisRuntime.store
    private val ui = GenesisRuntime.ui
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())
    private val resources = SceneResourceRegistry()
    private val audio = GenesisAudioEngine(assets)
    val root = Entity().apply { setName("genesis_root") }
    private val desk = root.child("desk_root")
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
    private val dockSizes = Array(dockPositions.size) { i ->
        val dockZ = dockPositions[i].z
        val dockFit = minOf(1f, -dockZ * 0.066f / dockHeightMetres)
        uniform(dockFit)
    }
    private var dockIndex = -1
    // ±0.030 about the 0.4167 title ray keeps both edges within the reference subtitle band.
    private val captionScale = minOf(1f, -titleAnchor.z * 0.060f / captionHeightMetres)
    private val captionSizes = Array(captionPositions.size) {
        uniform(captionScale * captionPositions[it].z / titleAnchor.z)
    }
    private var captionIndex = -1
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

    fun start(dock: Entity?, caption: Entity?) {
        applyDeskPose(0f)
        content.addEntity(root)
        dock?.let {
            dockNode = panel(it, "dock", "实验台快捷操作", dockAnchor)
            positionDock()
        }
        caption?.let { finalePanel = panel(it, "finale_caption", "星海终幕", captionPositions[0]) }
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
        GenesisEcsSystem.attach(this)
        scope.launch { world.load() }
    }

    private fun panel(entity: Entity, name: String, label: String, position: Vector3): Node {
        val panel = root.child(name, position, entity)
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
        val slot = slotPosition(orb.slotIndex)
        val node = desk.entity.child(orb.instanceId, from ?: slot)
        val def = store.catalog.elements.getValue(orb.elementId)
        val body = OrbBody(orb, node, slot)
        bodies[orb.slotIndex] = body
        resources.hitTarget(node, 0.046f, "${def.nameZh}，第${orb.slotIndex + 1}槽")
        if (orb.elementId == "fire") {
            body.flame = LivingFlameRig(
                node.entity, "orb_living_flame_${orb.slotIndex}", resources.flameResources(),
                Vector3(0f, -0.042f, 0f), scale = 0.080f, seed = orb.slotIndex * 0.73f + 0.4f,
            )
        } else {
            body.load = visual(node, def)
            body.flame = when (orb.elementId) {
                "lava", "campfire", "volcano" -> LivingFlameRig(
                    node.entity, "orb_living_flame_${orb.slotIndex}", resources.flameResources(),
                    Vector3(0f, 0.008f, 0f), scale = 0.046f, seed = orb.slotIndex * 0.91f + 0.8f,
                )
                else -> null
            }
        }
        node.entity.components[AccessibilityComponent::class.java]?.value =
            if (store.snapshot.isDemoSession) "演示中" else "可选取"
        clickable(node, "选择或合成${def.nameZh}")
        if (from != null) body.returnHome()
    }

    private fun remove(body: OrbBody) {
        body.load?.cancel()
        body.flame?.destroy()
        body.flame = null
        content.clearAccessibilityActions(body.node.entity)
        body.node.entity.destroy()
        bodies[body.orb.slotIndex] = null
    }

    private fun playSynthesis(event: GameEvent.CombineSuccess): Vector3 {
        // Sample before removing the ingredients. Both the strike and the identity synthesis
        // layer inherit the desk pose, so the contact point stays in desk-local metres.
        val a = body(event.first.instanceId)?.node?.position ?: slotPosition(event.first.slotIndex)
        val b = body(event.second.instanceId)?.node?.position ?: slotPosition(event.second.slotIndex)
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
            for (sculpture in sculptures) {
                sculpture.node.entity.components[AccessibilityComponent::class.java]?.value =
                    if (state.isDemoSession) "演示中" else "可取出"
            }
        }
        if (previous == null || !continuing || state.worldStage != previous.worldStage ||
            state.discoveredIds != previous.discoveredIds) ui.hintRevealLevel = 0
        if (event is GameEvent.WorldEvolved || event is GameEvent.BonusWorldEffectActivated ||
            (event is GameEvent.FinaleTriggered && previous?.worldStage != state.worldStage)) effects.evolve()
        roomWeather.setFinale(state.showFinale)
        val point = success?.let { playSynthesis(it) }

        val input = owner
        if ((input is Dragging && !state.contains(input.body)) ||
            (input is Commit && (!state.contains(input.a) || (input.b != null && !state.contains(input.b))))) {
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
        world.core.entity.components[AccessibilityComponent::class.java]?.value =
            WorldStage.entries[state.worldStage].titleZh
        when (event) {
            is GameEvent.OrbSpawned -> audio.play(Cue.SPAWN, bodies[event.orb.slotIndex]?.slot?.x ?: 0f)
            is GameEvent.CombineRejected -> {
                audio.play(Cue.REJECT)
                body(event.instanceA)?.returnHome(-0.027f)
                body(event.instanceB)?.returnHome(0.027f)
            }
            is GameEvent.WorldEvolved -> audio.play(Cue.EVOLVE)
            is GameEvent.BonusWorldEffectActivated -> audio.play(Cue.BONUS)
            is GameEvent.FinaleTriggered -> audio.play(Cue.FINALE)
            else -> Unit
        }
        (owner as? Dragging)?.let { preview(it) }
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

    fun isOrb(entity: Entity) = !closed && !store.snapshot.isDemoSession && owner !is Scaling && hit(entity) != null

    fun isTarget(entity: Entity) = !closed && !store.snapshot.isDemoSession && owner === Idle &&
        (entity.id == world.core.entity.id || entity.id in emitters || isOrb(entity))

    fun beginScale() {
        if (closed || store.snapshot.isDemoSession || owner !== Idle) return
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
                tapped.node.place(tapped.slot)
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

    fun begin(entity: Entity?) {
        if (closed || store.snapshot.isDemoSession || owner !== Idle) return
        val picked = hit(entity) ?: return
        picked.returning = null
        select(null)
        audio.playGrab(picked.node.position.x)
        owner = Dragging(picked)
        ui.interaction = "抓住了${name(picked)} · 靠近另一颗球或世界核心"
    }

    fun drag(entity: Entity?, dx: Float, dy: Float, dz: Float) {
        val drag = owner as? Dragging ?: return
        if (entity != null && entity.id != drag.body.node.entity.id) return
        val p = drag.body.node.position
        // Stage metre deltas -> unrotated desk-local metres, removing the outer uniform scale once.
        drag.body.node.place(Vector3(
            (p.x + dx / deskScale).coerceIn(-0.75f, 0.75f),
            (p.y + dy / deskScale).coerceIn(0.042f, 0.70f),
            (p.z + dz / deskScale).coerceIn(-0.46f, 0.72f),
        ))
        preview(drag)
    }

    private fun preview(drag: Dragging) {
        val p = drag.body.node.position
        var nearest: OrbBody? = null
        var best = MAGNET
        for (other in bodies) {
            if (other == null || other === drag.body || other.returning != null) continue
            val d = distance(p, other.node.position)
            if (d < best) {
                best = d
                nearest = other
            }
        }
        val samePartner = nearest != null && nearest === drag.partner
        val strongLock = nearest != null && best < STRONG
        val enteredStrong = strongLock && !drag.strong
        drag.partner = nearest
        drag.strong = strongLock
        drag.world = nearest == null && distance(p, CORE) < INJECT
        effects.preview(p, nearest?.node?.position, drag.world, strongLock)
        if (nearest != null && (!samePartner || enteredStrong)) {
            audio.playMagnet(p.x, strong = strongLock)
        }
        if (samePartner) return
        ui.interaction = when {
            nearest != null -> "松手合成 · ${name(drag.body)} + ${name(nearest)}"
            drag.world -> "松手投入微缩世界"
            else -> "靠近另一颗球合成，或靠近世界核心"
        }
    }

    fun end(cancel: Boolean, entity: Entity? = null) {
        val drag = owner as? Dragging ?: return
        if (entity != null && drag.body.node.entity.id != entity.id) return
        suppressTapUntil = SystemClock.uptimeMillis() + 80L
        effects.clearPreview()
        if (cancel || (!drag.world && drag.partner == null)) {
            drag.body.returnHome()
            owner = Idle
            ui.interaction = null
        } else fly(drag.body, drag.partner, dragged = true)
    }

    private fun cancelInput() {
        handler.removeCallbacks(submit)
        // A concurrent removal may invalidate only one participant.
        val input = owner
        if (input is Scaling) endScale()
        if (input is Commit) {
            if (store.snapshot.contains(input.a)) input.a.returnHome()
            if (input.b != null && store.snapshot.contains(input.b)) input.b.returnHome()
        }
        owner = Idle
        effects.clearPreview()
        ui.interaction = null
        if (input is Commit) input.completion?.complete(false)
    }

    private fun fly(
        first: OrbBody, second: OrbBody?, dragged: Boolean, completion: CompletableDeferred<Boolean>? = null,
    ) {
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
            if (body(command.a.orb.instanceId) === command.a) command.a.returnHome()
            event is GameEvent.WorldEvolved || event is GameEvent.FinaleTriggered ||
                event is GameEvent.BonusWorldEffectActivated
        } else {
            store.combine(command.a.orb.instanceId, command.b.orb.instanceId, command.id) != null
        }
        command.completion?.complete(accepted)
    }

    private fun applyDeskPose(dt: Float) {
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
        val depthChanged = offsetZ != ui.deskOffsetZ
        if (scaleChanged) {
            deskScale = size.x
            desk.scale(size)
            world.setDeskScale(deskScale)
        }
        if (offsetY != ui.deskOffsetY || depthChanged) {
            offsetY = ui.deskOffsetY
            offsetZ = ui.deskOffsetZ
            val row = deskPositions[((offsetY / 0.02f).roundToInt() + 5).coerceIn(0, deskPositions.lastIndex)]
            desk.place(row[((offsetZ / 0.03f).roundToInt() + 10).coerceIn(0, row.lastIndex)])
        }
        if (scaleChanged || depthChanged) positionDock()
    }

    private fun positionDock() {
        val panel = dockNode ?: return
        // Reserve 20 mm in stage space beyond the scaled desk rim, rounding towards the eye.
        val safeZ = desk.position.z + 0.34f * deskScale + 0.02f
        val index = ceil((safeZ - dockAnchor.z) * 1000f).toInt().coerceIn(0, dockPositions.lastIndex)
        if (dockIndex == index) return
        dockIndex = index
        panel.place(dockPositions[index])
        panel.scale(dockSizes[index])
    }

    private fun positionCaption() {
        val panel = finalePanel ?: return
        // All eight resting slots fit even at the nearest, largest setting. A dragged orb
        // or burst can pass the eye. Cull only while it exceeds the caption's near limit.
        val limit = (-PANEL_NEAR - CAPTION_GAP - desk.position.z) / deskScale
        var front = maxOf(0.48f, effects.frontZ) // expanded star tracks, motes and evolution wave
        for (body in bodies) {
            if (body == null) continue
            val edge = body.node.position.z + ORB_REACH
            body.node.show(edge <= limit)
            front = maxOf(front, edge)
        }
        effectsLayer.show(front <= limit)
        front = maxOf(front, lightningStrike.fitBeforeCaption(limit))
        // Weather is already in stage metres. Only desk children inherit the scale and offset.
        val safeZ = maxOf(desk.position.z + front * deskScale, roomWeather.captionFrontZ) + CAPTION_GAP
        val index = ceil((safeZ - titleAnchor.z) * 1000f).toInt().coerceIn(0, captionPositions.lastIndex)
        if (captionIndex == index) return
        captionIndex = index
        panel.place(captionPositions[index])
        panel.scale(captionSizes[index])
    }

    fun frame(dt: Float) {
        if (closed) return
        time += dt
        applyDeskPose(dt)
        audio.syncMute()
        val bright = time % 1.2f < 0.68f
        if (ui.targetBright != bright) ui.targetBright = bright
        for (i in sculptures.indices) sculptures[i].frame(dt, time, bodies[emitterSlots[i]] != null)
        emitterFlame?.frame(time)
        val command = owner as? Commit
        val dragged = (owner as? Dragging)?.body
        for (body in bodies) {
            if (body == null) continue
            body.flame?.frame(time)
            if (body === dragged || body === command?.a || body === command?.b) continue
            if (body.returning != null) body.frame(dt)
            else body.motion.frame(dt, time, body === selection)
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
        world.frame(dt, time)
        effects.frame(dt, time)
        lightningStrike.frame(dt)
        roomWeather.frame(dt, time)
        if (last?.showFinale == true) positionCaption()
    }

    fun close() {
        if (closed) return
        closed = true
        unsubscribe?.invoke()
        unsubscribe = null
        handler.removeCallbacks(submit)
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
