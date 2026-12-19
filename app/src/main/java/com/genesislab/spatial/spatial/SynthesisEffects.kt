package com.genesislab.spatial.spatial

import androidx.annotation.MainThread
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.OpacityControllerComponent
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

internal inline fun samples(count: Int, f: (Float) -> Vector3) =
    Array(count) { f(it.toFloat() / (count - 1)) }

internal fun Array<Vector3>.at(t: Float) = this[(lastIndex * t.coerceIn(0f, 1f)).toInt()]

private const val COMPRESS_SECONDS = 0.08f
private const val ICONIC_RELEASE_SECONDS = 0.06f
private const val ICONIC_RING_DELAY = 0.018f
private const val ICONIC_PATH_START = 0.06f
private const val FLASH_SNAP_SECONDS = 0.09f
private const val FLASH_END_SECONDS = 0.24f
private const val FLASH_PEAK = 0.62f
private const val FLASH_MAX_RADIUS = 0.048f
private const val EVOLUTION_SECONDS = 1.25f
private const val SPARKS_PER_LAYER = 14
private const val WARM_WHITE = 0xFFF2CC
private const val CYAN = 0x52DAFF
// SceneResourceRegistry's unit torus has a 0.026 section and the jewel tips are at Y = ±1.6.
private const val RING_EDGE = 1.026f
private const val JEWEL_TIP = 1.6f
private const val STAR_SIZE = 0.044f

// Scale the whole local burst, including its clearance envelope, around the contact point.
internal enum class BurstTier(val seconds: Float, val scale: Float, val ringCount: Int, val sparkCount: Int) {
    SUBTLE(0.55f, 0.40f, 1, 8), // 286 mm × 0.40 = 114.4 mm
    ICONIC(1.05f, 1f, 4, 2 * SPARKS_PER_LAYER),
    WEATHER_SPECTACLE(0.75f, 0.64f, 2, SPARKS_PER_LAYER),
}

// Mesh rings and travelling beads sample the same curve. Z is scaled separately to fit the gap.
internal fun filamentOffset(strand: Int, t: Float): Vector3 {
    val arch = sin(TAU * 0.5f * t)
    val twist = TAU * (1.6f * t - 0.125f)
    val r = if (strand == 0) 0.013f * arch else -0.013f * arch
    return Vector3(r * cos(twist), 0.044f * arch + r * sin(twist), 0f)
}

private enum class Palette(val primary: Int, val accent: Int, val highlight: Int, val echo: Int) {
    DEFAULT(AQUA, GOLD, ICE, VIOLET),
    FIRE(0xFF5A1F, 0xFFD24D, 0xFFF0B8, 0xFF843D),
    WATER(0x38D4FF, 0xE8FFFF, 0xF7FFFF, 0x5C9DFF),
    NATURE(0x3DF28B, 0xFFE066, 0xEEFFD1, 0x8FFF73),
    STORM(0x4CE8FF, 0x9D6BFF, 0xF2FCFF, 0x9D6BFF),
    COSMOS(0xB67DFF, 0xFFD859, 0xFFF1FF, 0xEF93FF),
}

private fun distanceRgb(a: Int, b: Int): Int {
    val r = (a shr 16 and 255) - (b shr 16 and 255)
    val g = (a shr 8 and 255) - (b shr 8 and 255)
    val blue = (a and 255) - (b and 255)
    return r * r + g * g + blue * blue
}

private fun paletteFor(primary: Int, accent: Int): Palette {
    // Some catalog swatches deliberately differ from their discharge (e.g. violet lightning).
    val rgb = primary and 0xFFFFFF
    val trim = accent and 0xFFFFFF
    when (rgb) {
        0x9755FF -> if (trim == 0xFFF49A) return Palette.STORM
        0x42438F -> if (trim == 0xA9A0FF) return Palette.STORM
        0xFF9925, 0xFFD541, 0x26349E, 0x353F93, 0xAAB9F7, 0x8850EA -> return Palette.COSMOS
        0x126343, 0x399579, 0xAF742E, 0xED5499, 0xB274E2 -> return Palette.NATURE
        0x075ABC, 0x2762CB, 0x198BEE, 0x1394CF -> return Palette.WATER
    }
    var closest = Palette.DEFAULT
    var best = Int.MAX_VALUE
    for (i in Palette.entries.indices) {
        val palette = Palette.entries[i]
        val d = 2 * distanceRgb(rgb, palette.primary) + distanceRgb(trim, palette.accent)
        if (d < best) {
            best = d
            closest = palette
        }
    }
    return closest
}

private fun easeOut(t: Float) = t * (2f - t)

@MainThread
private fun Node.opacity(initial: Float): OpacityControllerComponent {
    val controller = OpacityControllerComponent(initial)
    entity.components.set(controller)
    return controller
}

/** Desk-local effects. All models, components and immutable transform samples live with the scene. */
@MainThread
internal class SynthesisEffects(desk: Entity, private val registry: SceneResourceRegistry) {
    private val root = desk.child("effects").entity
    private val yaw = Array(1440) { EulerAngles(0f, it * 0.25f, 0f).toQuat() }
    private val pitch = Array(721) { EulerAngles(it * 0.25f - 90f, 0f, 0f).toQuat() }
    private val pulse = FloatArray(yaw.size) { 0.5f + 0.5f * sin(TAU * it / yaw.size) }

    private fun turnIndex(turns: Float): Int =
        (((turns % 1f) * yaw.size).roundToInt() + yaw.size) % yaw.size

    private fun shimmer(turns: Float) = pulse[turnIndex(turns)]

    // Spin the tilted plane about the desk normal. Spinning a flat, uniform torus is invisible.
    @MainThread
    private inner class Halo(parent: Entity, name: String, color: Int, tilt: Float, y: Float = 0f) {
        val pivot = parent.child("${name}_pivot", Vector3(0f, y, 0f))
        val rim = registry.model(pivot.entity, name, Geometry.RING, color, 1f, translucent = true)
        private val fade = pivot.opacity(1f)

        init {
            rim.rotate(EulerAngles(tilt, 0f, 0f))
        }

        fun pose(size: Vector3, turns: Float, alpha: Float) {
            pivot.scale(size)
            pivot.rotate(yaw[turnIndex(turns)])
            fade.opacity = alpha
        }
    }

    private val selection = root.child("selected_halo")
    private val selectedGold = Halo(selection.entity, "selected_gold", GOLD, -4f, -0.033f)
    private val selectedAqua = Halo(selection.entity, "selected_aqua", AQUA, 15f, -0.014f)
    private val runes = Array(4) { i ->
        registry.model(selection.entity, "rune_$i", Geometry.JEWEL, if (i % 2 == 0) AQUA else GOLD, 0.004f)
    }
    private val runeOrbit = samples(721) { t ->
        val a = TAU * t
        Vector3(0.057f * cos(a), 0.006f + 0.021f * sin(a * 2f), 0.057f * sin(a))
    }
    private val glint = samples(96) { uniform(0.0001f + 0.0055f * it) }
    private val haloSize = samples(128) { uniform(0.045f + 0.022f * it) }
    private val selectionLight = registry.model(selection.entity, "selection_light", Geometry.JEWEL,
        AQUA, 1f, Vector3(0f, 0.057f, 0f), translucent = true)
    private val selectionGlow = selectionLight.opacity(0.18f)
    private val lightPulse = samples(96) { Vector3(0.016f, 0.049f + 0.007f * it, 0.016f) }

    private val targetAnchor = root.child("magnet_anchor")
    private val targetOuter = Halo(targetAnchor.entity, "magnet_target", AQUA, 8f, -0.037f)
    private val targetInner = Halo(targetAnchor.entity, "magnet_inner", GOLD, -13f, -0.028f)
    private val outerGlow = registry.model(targetOuter.rim.entity, "lock_aura", Geometry.HALO_GLOW,
        AQUA, 1f, translucent = true).opacity(0f)
    private val innerGlow = registry.model(targetInner.rim.entity, "lock_bloom", Geometry.HALO_GLOW,
        GOLD, 1f, translucent = true).opacity(0f)

    // Anchor at the supplied source and separate yaw, pitch and stretch. No midpoint allocation,
    // no combined XYZ lookup grid, and no axial squash on the six spherical beads.
    private val beam = root.child("magnet_beam")
    private val axis = beam.entity.child("magnet_axis")
    private val threads = axis.entity.child("magnet_threads")
    private val threadGlow = threads.opacity(0.45f)
    private val stretch = samples(521) { Vector3(1f, 1f, it.coerceAtLeast(0.001f)) }
    private val axial = samples(1041) { Vector3(0f, 0f, it * MAGNET) }
    private val helix = Array(2) { strand -> samples(385) { filamentOffset(strand, it) } }
    private val flowSizes = samples(193) { t ->
        val width = 0.88f + 0.18f * t
        Vector3(width, width, 1f)
    }
    private val carriers = Array(6) { axis.entity.child("flow_$it") }
    private val cool = Filaments("cool", CYAN, ICE)
    private val hot = Filaments("hot", GOLD, WARM_WHITE)
    private val coolSize = samples(193) { uniform(0.0001f + 0.0043f * sin(it * TAU * 0.5f)) }
    private val beadSize = samples(193) { uniform(0.0001f + 0.006f * sin(it * TAU * 0.5f)) }

    @MainThread
    private inner class Filaments(name: String, primary: Int, secondary: Int) {
        private val lines = threads.entity.child("${name}_threads")
        val beads = Array(carriers.size) { i ->
            registry.model(carriers[i].entity, "${name}_bead_$i", Geometry.BALL,
                if (i < 3) primary else secondary, 0.004f)
        }

        init {
            registry.model(lines.entity, "${name}_thread_a", Geometry.THREAD_A, primary, 1f, translucent = true)
            registry.model(lines.entity, "${name}_thread_b", Geometry.THREAD_B, secondary, 1f, translucent = true)
        }

        fun show(visible: Boolean) {
            lines.show(visible)
            for (i in beads.indices) beads[i].show(visible)
        }
    }

    private val receiver = root.child("world_receiver")
    private val receiveAqua = Halo(receiver.entity, "receiver_aqua", AQUA, 2.5f, 0.057f)
    private val receiveGold = Halo(receiver.entity, "receiver_gold", GOLD, -5f, 0.071f)
    private val outerBreath = samples(96) { uniform(0.252f + 0.028f * it) }
    private val innerBreath = samples(96) { uniform(0.202f + 0.030f * it) }
    private val guides = Array(6) { i ->
        registry.model(receiver.entity, "guide_$i", Geometry.BALL, if (i % 2 == 0) ICE else GOLD, 0.004f)
    }
    private val guidePaths = Array(guides.size) { i ->
        samples(193) { t ->
            val a = TAU * i / guides.size + 2.1f * t
            val r = 0.268f * (1f - t)
            Vector3(CORE.x + r * cos(a), 0.06f + (CORE.y - 0.06f) * t + 0.065f * sin(t * TAU * 0.5f),
                CORE.z + r * sin(a))
        }
    }

    private val burst = root.child("burst")
    private val burstScales = Array(BurstTier.entries.size) { uniform(BurstTier.entries[it].scale) }
    private val flashSize = samples(192) { uniform(0.001f + (FLASH_MAX_RADIUS - 0.001f) * it) }
    private val release = burst.entity.child("release")

    // Only the active family is enabled. All families share motion tables, meshes and discovery effects.
    @MainThread
    private inner class BurstGroup(palette: Palette) {
        private val key = palette.name.lowercase()
        val node = burst.entity.child("burst_$key")
        val flash = registry.model(node.entity, "convergence_$key", Geometry.BALL,
            palette.highlight, 0.01f, translucent = true)
        val flashGlow = flash.opacity(0f)
        val shocks = arrayOf(
            Halo(node.entity, "shock_${key}_primary", palette.primary, 4f),
            Halo(node.entity, "shock_${key}_accent", palette.accent, -9f),
            Halo(node.entity, "shock_${key}_light", palette.highlight, 13f),
            Halo(node.entity, "shock_${key}_echo", palette.echo, -17f),
        )
        val sparks = Array(2 * SPARKS_PER_LAYER) { i ->
            registry.model(node.entity, "spark_${key}_$i", Geometry.JEWEL, when (i % 4) {
                0 -> palette.highlight
                1 -> palette.primary
                2 -> palette.accent
                else -> if (i < SPARKS_PER_LAYER) palette.primary else palette.echo
            }, 0.006f, translucent = true).apply {
                rotate(EulerAngles(18f, i * 37f, i * 47f))
            }
        }

        init { node.show(false) }
    }

    private val groups = Array(Palette.entries.size) { BurstGroup(Palette.entries[it]) }
    private var group = groups[Palette.DEFAULT.ordinal]
    private val sparks get() = group.sparks
    private val shocks get() = group.shocks
    private val shockRadii = floatArrayOf(0.286f, 0.246f, 0.209f, 0.173f)
    private val shockSizes = Array(shocks.size) { i ->
        samples(241) { t -> uniform(0.014f + (shockRadii[i] - 0.014f) * easeOut(t)) }
    }

    private val inward = Array(sparks.size) { i ->
        val a = TAU * i / sparks.size
        samples(25) { t ->
            val r = 0.078f * (1f - t * t)
            Vector3(r * cos(a), r * 0.42f * sin(3f * a), r * sin(a))
        }
    }
    private val sparkPaths = Array(sparks.size) { i ->
        val dust = i >= SPARKS_PER_LAYER
        val start = TAU * (i % SPARKS_PER_LAYER + if (dust) 0.5f else 0f) / SPARKS_PER_LAYER
        samples(193) { t ->
            val sweep = easeOut(t)
            val a = start + if (dust) (1.6f + 0.18f * (i % 3)) * t else -0.72f * sweep
            val r = if (dust) {
                (0.185f + 0.016f * (i % 4)) * sweep
            } else {
                (0.118f + 0.014f * (i % 4)) * easeOut(sweep)
            }
            val h = if (dust) {
                // Fast lift, then a long gravity-driven fall with a little residual drift.
                (0.32f + 0.042f * (i % 5)) * t * (1f - t) + 0.045f * sin(t * TAU * 0.5f) + 0.008f * t
            } else {
                (0.24f + 0.064f * (i % 4)) * t * (1f - t) + 0.028f * t
            }
            Vector3(r * cos(a), h, r * sin(a))
        }
    }
    private val sparkSize = samples(128) { uniform(0.0001f + 0.008f * it) }
    private val dustTrails = release.entity.child("dust_trails")
    private val tails = Array(SPARKS_PER_LAYER) { i ->
        DustTail(sparkPaths[i + SPARKS_PER_LAYER], i, if (i % 2 == 0) WARM_WHITE else ICE)
    }

    // The two tips of each tapered streak follow the head and a sample about 60 ms behind it.
    @MainThread
    private inner class DustTail(path: Array<Vector3>, index: Int, color: Int) {
        private val node = registry.model(dustTrails.entity, "dust_tail_$index", Geometry.JEWEL,
            color, 1f, translucent = true)
        private val fade = node.opacity(0.32f)
        private val centers = Array(path.size) { i ->
            val a = path[(i - 12).coerceAtLeast(0)]
            val b = path[i]
            Vector3((a.x + b.x) * 0.5f, (a.y + b.y) * 0.5f, (a.z + b.z) * 0.5f)
        }
        private val sizes = Array(path.size) { i ->
            val x = path[i].x - centers[i].x
            val y = path[i].y - centers[i].y
            val z = path[i].z - centers[i].z
            Vector3(0.002f, sqrt(x * x + y * y + z * z).coerceAtLeast(0.0001f) / JEWEL_TIP, 0.002f)
        }
        private val angles = Array(path.size) { i ->
            val x = path[i].x - centers[i].x
            val y = path[i].y - centers[i].y
            val z = path[i].z - centers[i].z
            EulerAngles(atan2(sqrt(x * x + z * z), y) * 360f / TAU, atan2(x, z) * 360f / TAU, 0f).toQuat()
        }

        fun pose(t: Float): Float {
            val i = (centers.lastIndex * t).toInt()
            node.place(centers[i])
            node.scale(sizes[i])
            node.rotate(angles[i])
            fade.opacity = 0.36f * (1f - t * t)
            return centers[i].z + maxOf(sizes[i].x, JEWEL_TIP * sizes[i].y)
        }
    }

    private val discovery = release.entity.child("first_discovery")
    private val crown = discovery.entity.child("crown")
    private val goldA = Halo(crown.entity, "discovery_a", GOLD, 38f)
    private val goldB = Halo(crown.entity, "discovery_b", GOLD, -44f)
    private val crownLift = samples(181) { Vector3(0f, 0.012f + 0.155f * easeOut(it), 0f) }
    private val crownSize = samples(193) { uniform(0.014f + 0.159f * it) }
    private val column = discovery.entity.child("discovery_column")
    private val columnGlow = column.opacity(1f)
    private val columnSize = samples(144) { t ->
        val width = 0.006f + 0.011f * (1f - t)
        Vector3(width, 0.001f + 0.14f * easeOut(t), width)
    }
    private val wisps = Array(4) { i ->
        registry.model(discovery.entity, "gold_wisp_$i", Geometry.JEWEL, GOLD, 0.006f)
    }
    private val wispPaths = Array(wisps.size) { i ->
        samples(193) { t ->
            val angle = TAU * (i * 0.25f + 1.35f * t)
            val r = 0.031f + 0.038f * sin(t * TAU * 0.5f)
            Vector3(r * cos(angle), 0.012f + (0.33f + 0.022f * i) * t, r * sin(angle))
        }
    }

    private val evolution = root.child("evolution")
    private val waves = Array(3) { i ->
        registry.model(evolution.entity, "evolution_wave_$i", Geometry.RING, when (i) {
            0 -> AQUA
            1 -> VIOLET
            else -> GOLD
        }, 0.25f, translucent = true)
    }
    private val waveGlow = Array(waves.size) { waves[it].opacity(0f) }
    // Start just above the 29 mm sea plane and curl back toward the island as the waves rise.
    private val waveRise = samples(241) { Vector3(0f, 0.032f + 0.31f * it, 0f) }
    private val waveSize = samples(241) { t ->
        uniform(0.248f + 0.126f * sin(t * TAU * 0.5f) - 0.156f * t * t)
    }
    private val stardust = Array(16) { i ->
        registry.model(evolution.entity, "island_dust_$i", Geometry.JEWEL, when (i % 4) {
            0 -> AQUA
            1 -> ICE
            2 -> 0x77FFBC
            else -> GOLD
        }, 0.004f)
    }
    private val islandPaths = Array(stardust.size) { i ->
        samples(241) { t ->
            val a = TAU * (i.toFloat() / stardust.size + (0.69f + 0.055f * (i % 3)) * t)
            val r = (0.294f + 0.012f * (i % 3)) * (1f - t * t)
            Vector3(r * cos(a), 0.04f + 0.198f * t + 0.013f * (i % 4) * sin(t * TAU * 0.5f), r * sin(a))
        }
    }

    private var selected = false
    private var merging = false
    private var accepting = false
    private var strong = false
    private var span = 0f
    private var flowPhase = 0f
    private var firstDiscovery = false
    private var tier = BurstTier.ICONIC
    private var burstAge = tier.seconds
    private var waveAge = EVOLUTION_SECONDS
    private var burstReach = 0f
    private var sceneTime = 0f

    // Desk-local +Z. The controller owns caption clearance and culls at its actual near limit.
    // World effects fit its 0.48 m floor, and selection/flow fit the 0.075 m orbit allowance.
    val frontZ: Float
        get() = if (burstAge < tier.seconds) burst.position.z + burstReach * tier.scale else 0f

    init {
        for (i in 0 until 8) {
            val ring = if (i % 2 == 0) goldA else goldB
            val a = TAU * i / 8
            registry.model(ring.rim.entity, "star_$i", Geometry.JEWEL, WARM_WHITE, STAR_SIZE,
                Vector3(cos(a), 0f, sin(a)), translucent = true)
        }
        // Put the lower tip at the origin so the pillar only grows upward.
        registry.model(column.entity, "discovery_flare", Geometry.JEWEL, GOLD, 1f,
            Vector3(0f, JEWEL_TIP, 0f), translucent = true)
        reset()
    }

    fun reset() {
        burstAge = tier.seconds
        waveAge = EVOLUTION_SECONDS
        burst.show(false)
        evolution.show(false)
        select(null)
        clearPreview()
    }

    fun select(p: Vector3?) {
        selected = p != null
        if (p != null) {
            followSelection(p)
            updateSelection(sceneTime)
        }
        selection.show(selected)
    }

    fun followSelection(p: Vector3) = selection.place(p)

    fun clearPreview() {
        merging = false
        accepting = false
        targetAnchor.show(false)
        beam.show(false)
        receiver.show(false)
    }

    fun preview(from: Vector3, to: Vector3?, world: Boolean, intense: Boolean) {
        if (world && !accepting) updateReceiver(sceneTime)
        accepting = world
        receiver.show(world)
        if (to != null && (!merging || strong != intense)) {
            if (!merging) flowPhase = 0f
            cool.show(!intense)
            hot.show(intense)
        }
        merging = to != null
        strong = intense
        targetAnchor.show(merging)
        beam.show(merging)
        if (to == null) return
        targetAnchor.place(to)
        val x = to.x - from.x
        val y = to.y - from.y
        val z = to.z - from.z
        val horizontal = sqrt(x * x + z * z)
        val length = sqrt(x * x + y * y + z * z)
        val step = (length / MAGNET * stretch.lastIndex).roundToInt().coerceIn(1, stretch.lastIndex)
        val tilt = ((0.5f - atan2(y, horizontal) * 2f / TAU) * pitch.lastIndex).roundToInt()
        beam.place(from)
        beam.rotate(yaw[turnIndex(atan2(x, z) / TAU)])
        axis.rotate(pitch[tilt.coerceIn(0, pitch.lastIndex)])
        span = stretch[step].z
        threads.scale(stretch[step])
        updateFlow(0f)
    }

    fun combine(
        point: Vector3, first: Boolean, tier: BurstTier = BurstTier.ICONIC,
        primaryRgb: Int = AQUA, accentRgb: Int = GOLD,
    ) {
        val next = groups[paletteFor(primaryRgb, accentRgb).ordinal]
        if (group !== next) {
            group.node.show(false)
            group = next
        }
        group.node.show(true)
        this.tier = tier
        burst.place(point)
        burst.scale(burstScales[tier.ordinal])
        // A new result can interrupt any phase, including an iconic first discovery.
        for (shock in shocks) shock.pivot.show(false)
        for (i in sparks.indices) sparks[i].show(i < tier.sparkCount)
        dustTrails.show(tier == BurstTier.ICONIC)
        firstDiscovery = first
        discovery.show(first)
        val celebrate = first && tier != BurstTier.SUBTLE
        goldB.pivot.show(celebrate)
        column.show(celebrate)
        for (wisp in wisps) wisp.show(celebrate)
        burstAge = 0f
        updateBurst()
        burst.show(true)
    }

    fun evolve() {
        waveAge = 0f
        updateEvolution()
        evolution.show(true)
    }

    fun frame(dt: Float, time: Float) {
        sceneTime = time
        if (selected) updateSelection(time)
        if (merging) updateFlow(dt)
        if (accepting) updateReceiver(time)
        if (burstAge < tier.seconds) {
            burstAge += dt
            if (burstAge >= tier.seconds) burst.show(false) else updateBurst()
        }
        if (waveAge < EVOLUTION_SECONDS) {
            waveAge += dt
            if (waveAge >= EVOLUTION_SECONDS) evolution.show(false) else updateEvolution()
        }
    }

    private fun updateSelection(time: Float) {
        val t = shimmer(time * 0.64f)
        selectedGold.pose(haloSize.at(0.62f + 0.22f * t), time * 0.11f, 0.83f)
        selectedAqua.pose(haloSize.at(0.38f - 0.22f * t), -time * 0.16f, 0.88f)
        selectionLight.scale(lightPulse.at(t))
        selectionGlow.opacity = 0.14f + 0.11f * t
        for (i in runes.indices) {
            val orbit = (time * 0.17f + i * 0.25f) % 1f
            runes[i].place(runeOrbit.at(orbit))
            runes[i].scale(glint.at(0.61f + 0.39f * shimmer(orbit + time * 0.53f)))
        }
    }

    private fun updateFlow(dt: Float) {
        flowPhase = (flowPhase + dt * (if (strong) 2.15f else 0.9f)) % 1f
        val t = shimmer(flowPhase)
        val swell = shimmer(flowPhase - 0.18f)
        axis.scale(flowSizes.at(swell))
        outerGlow.opacity = (if (strong) 0.24f else 0.13f) + 0.14f * swell
        innerGlow.opacity = (if (strong) 0.26f else 0.15f) + 0.12f * (1f - swell)
        targetOuter.pose(haloSize.at(0.57f + 0.43f * t), flowPhase, 0.53f + 0.42f * t)
        targetInner.pose(haloSize.at(0.39f * (1f - t)), -flowPhase, 0.95f - 0.35f * t)
        threadGlow.opacity = (if (strong) 0.64f else 0.39f) + 0.27f * t
        val beads = if (strong) hot.beads else cool.beads
        val sizes = if (strong) beadSize else coolSize
        for (i in carriers.indices) {
            val phase = (flowPhase + (i % 3) / 3f) % 1f
            val u = if (i < 3) phase else 1f - phase
            carriers[i].place(axial.at(u * span))
            beads[i].place(helix[i / 3].at(u))
            beads[i].scale(sizes.at(u))
        }
    }

    private fun updateReceiver(time: Float) {
        val t = shimmer(time * 1.6f)
        receiveAqua.pose(outerBreath.at(t), time * 0.35f, 0.48f + 0.42f * t)
        receiveGold.pose(innerBreath.at(1f - t), -time * 0.45f, 0.9f - 0.42f * t)
        for (i in guides.indices) {
            val u = (time * 0.98f + (i % 3) / 3f) % 1f
            guides[i].place(guidePaths[i].at(u))
            guides[i].scale(beadSize.at(u))
        }
    }

    // The flash keeps contracting as the first rings leave the contact point.
    private fun updateFlash(): Float {
        val flash = group.flash
        val flashGlow = group.flashGlow
        if (burstAge >= FLASH_END_SECONDS) {
            if (flash.entity.selfEnabled) {
                flashGlow.opacity = 0f
                flash.show(false)
            }
            return 0f
        }
        flash.show(true)
        val snap = (burstAge / FLASH_SNAP_SECONDS).coerceAtMost(1f)
        val fade = ((FLASH_END_SECONDS - burstAge) / (FLASH_END_SECONDS - FLASH_SNAP_SECONDS)).coerceAtMost(1f)
        val size = flashSize.at((1f - 0.75f * easeOut(snap)) * fade)
        flash.scale(size)
        flashGlow.opacity = FLASH_PEAK * (0.2f + 0.8f * snap) * fade * fade
        return size.x
    }

    // Start the iconic rings and both spirals outside the shrinking core, retaining their end times.
    private fun releaseProgress(t: Float) =
        if (tier == BurstTier.ICONIC) ICONIC_PATH_START + (1f - ICONIC_PATH_START) * t else t

    private fun updateBurst() {
        val iconic = tier == BurstTier.ICONIC
        val releaseAt = if (iconic) ICONIC_RELEASE_SECONDS else COMPRESS_SECONDS
        val elapsed = burstAge - releaseAt
        val charging = elapsed < 0f
        release.show(!charging)
        burstReach = updateFlash()
        if (charging) {
            val u = burstAge / releaseAt
            val size = sparkSize.at(0.52f + 0.3f * u)
            for (i in 0 until tier.sparkCount) {
                // Distribute even a partial layer over a full turn.
                sparks[i].place(inward[i * inward.size / tier.sparkCount].at(u))
                sparks[i].scale(size)
                burstReach = maxOf(burstReach, sparks[i].position.z + JEWEL_TIP * size.x)
            }
            return
        }

        val duration = tier.seconds - releaseAt
        val t = elapsed / duration
        val stagger = if (iconic) ICONIC_RING_DELAY / duration else 0.085f
        val peak = if (iconic) 0.92f else 0.78f
        for (i in 0 until tier.ringCount) {
            val age = (t - i * stagger) / (1f - i * stagger)
            // The second weather pulse uses the compact echo rim.
            val index = if (tier == BurstTier.WEATHER_SPECTACLE && i == 1) shocks.lastIndex else i
            val shock = shocks[index]
            shock.pivot.show(age >= 0f)
            if (age < 0f) continue
            val size = shockSizes[index].at(releaseProgress(age))
            val spin = if (i % 2 == 0) 0.58f else -0.68f
            shock.pose(size, 0.17f * i + spin * age, peak * (1f - age) * (1f - age))
            burstReach = maxOf(burstReach, size.x * RING_EDGE)
        }
        updateSparks(t)
        if (firstDiscovery) updateDiscovery(t)
    }

    private fun updateSparks(t: Float) {
        for (i in 0 until tier.sparkCount) {
            val dust = i >= SPARKS_PER_LAYER
            val u = if (dust) t else t / (0.44f + 0.035f * (i % 4))
            if (!dust) sparks[i].show(u < 1f)
            if (u >= 1f) continue
            val brightness = if (dust) {
                (0.48f + 0.37f * shimmer(3f * u + i * 0.31f)) * (1f - u * u * u)
            } else {
                1f - u * u
            }
            val size = sparkSize.at(brightness)
            val path = if (tier == BurstTier.SUBTLE) i * SPARKS_PER_LAYER / tier.sparkCount else i
            val progress = releaseProgress(u)
            val p = sparkPaths[path].at(progress)
            sparks[i].place(p)
            sparks[i].scale(size)
            burstReach = maxOf(burstReach, p.z + JEWEL_TIP * size.x)
            if (dust) burstReach = maxOf(burstReach, tails[i - SPARKS_PER_LAYER].pose(progress))
        }
    }

    private fun updateDiscovery(t: Float) {
        val lift = easeOut(t)
        val outer = crownSize.at(lift)
        val alpha = 0.94f * (1f - t * t * t)
        crown.place(crownLift.at(t))
        burstReach = maxOf(burstReach, outer.x * (1f + JEWEL_TIP * STAR_SIZE))
        if (tier == BurstTier.SUBTLE) {
            // The four even-numbered star motes are already attached to this rim.
            goldA.pose(outer, 0.22f * t, alpha * 0.68f)
            return
        }
        goldA.pose(outer, 0.74f * t, alpha)
        goldB.pose(crownSize.at(0.79f * lift), 0.13f - 0.65f * t, alpha)

        column.show(t < 0.78f)
        if (t < 0.78f) {
            val u = t / 0.78f
            val size = columnSize.at((u * 2.8f).coerceAtMost(1f))
            column.scale(size)
            columnGlow.opacity = 0.92f * (1f - u * u)
            burstReach = maxOf(burstReach, size.x)
        }
        val size = sparkSize.at(1f - t * t)
        for (i in wisps.indices) {
            val p = wispPaths[i].at(t)
            wisps[i].place(p)
            wisps[i].scale(size)
            burstReach = maxOf(burstReach, p.z + size.x)
        }
    }

    private fun updateEvolution() {
        val t = waveAge / EVOLUTION_SECONDS
        for (i in waves.indices) {
            val u = (t - 0.14f * i) / 0.72f
            val visible = u >= 0f && u < 1f
            waves[i].show(visible)
            if (!visible) continue
            waves[i].place(waveRise.at(u))
            waves[i].scale(waveSize.at(u))
            waveGlow[i].opacity = 0.78f * (1f - u * u)
        }
        for (i in stardust.indices) {
            val delay = 0.032f * (i % 4)
            val u = ((t - delay) / (1f - delay)).coerceAtLeast(0f)
            stardust[i].place(islandPaths[i].at(u))
            stardust[i].scale(beadSize.at(u))
        }
    }
}
