package com.genesislab.spatial.spatial

import androidx.annotation.MainThread
import com.genesislab.spatial.core.model.GameSnapshot
import com.genesislab.spatial.core.model.WorldStage
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.OpacityControllerComponent
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import kotlin.math.cos
import kotlin.math.sin

internal val CORE = Vector3(0f, 0.092f, 0f)
private const val WATERLINE = 0.029f
private const val LIFT_RANGE = 0.055f
private const val RAIN_LANES = 12
private const val EMBER_ORANGE = 0xFF992E

/** Geometry authored in generate_models.py is already in metres. Only the island pivot is raised. */
@MainThread
internal class MicroWorld(root: Entity, desk: Entity, private val registry: SceneResourceRegistry) {
    private class Layer(val node: Node, val asset: String, val stage: Int, val bonus: String?, val proxy: Node) {
        var active = false
        var age = 1f
    }

    private val islandGroup = desk.child("world_root")
    private val world = islandGroup.entity
    private val shore = world.child("shore", Vector3(0f, WATERLINE, 0f)).entity
    val core = world.child("world_core_collider", CORE)
    private val layers = ArrayList<Layer>()

    private fun layer(
        asset: String, stage: Int = Int.MAX_VALUE, bonus: String? = null, parent: Entity = shore,
        at: Vector3 = ORIGIN, color: Int = AQUA, radius: Float = 0.032f,
        name: String = asset, ring: Boolean = false,
    ): Node {
        val node = parent.child(name, at)
        val proxy = registry.model(node.entity, "fallback_$name", if (ring) Geometry.RING else Geometry.BALL,
            color, radius)
        if (asset == "world_ocean_disc") {
            proxy.scale(Vector3(0.264f, 0.0145f, 0.264f))
            proxy.place(Vector3(0f, 0.0145f, 0f))
        } else if (asset == "world_island") {
            proxy.scale(Vector3(0.20f, 0.055f, 0.20f))
        }
        node.show(false)
        layers.add(Layer(node, asset, stage, bonus, proxy))
        return node
    }

    private val emptyHalo = registry.model(world, "empty_halo", Geometry.RING, AQUA, 0.115f,
        Vector3(0f, 0.024f, 0f))
    private val tide = registry.model(world, "tide", Geometry.RING, ICE, 0.22f,
        Vector3(0f, 0.032f, 0f), translucent = true)
    private val tideOpacity = OpacityControllerComponent(0.5f)
    private val surf = registry.model(world, "surf", Geometry.RING, AQUA, 0.24f,
        Vector3(0f, 0.034f, 0f), translucent = true)
    private val surfOpacity = OpacityControllerComponent(0f)
    private val ocean: Node
    private val campfire: Node
    private val campfireFlame: LivingFlameRig
    private val cinders: Array<Node>
    private val meadow: Node
    private val pollen: Array<Node>
    private val lava: Node
    private val volcanoFlame: LivingFlameRig
    private val embers: Node
    private val crater: Node
    private val sun: Node
    private val moon: Node
    private val cloud: Node
    private val deer: Node
    private val bird: Node
    private val fish: Array<Node>
    private val orbit: Node
    private val glints: Array<Node>
    private val galaxy = registry.model(world, "galaxy_band", Geometry.RING, VIOLET, 0.36f,
        Vector3(0f, 0.142f, 0f))
    private val northStar = registry.model(world, "north_star", Geometry.JEWEL, GOLD, 0.012f)
    private val lamp: Node
    private val beacon: Node
    private val spray: Array<Node>
    private val molten: Array<Node>
    private val vent = Vector3(-0.035f, 0.186f, -0.083f)
    private val grove = shore.child("grove_lights")
    private val fireflies = Array(6) { i ->
        registry.model(grove.entity, "firefly_$i", Geometry.JEWEL, GOLD, 0.0022f,
            Vector3(-0.1f + 0.054f * cos(i * TAU / 6), 0.108f + i * 0.004f, 0.07f + 0.054f * sin(i * TAU / 6)))
    }
    // generate_models.plunge_pool is centred 222 mm along normalized (-1, 0, 4).
    // These positions inherit both the island's emergence and the shore's waterline.
    private val mistPaths = Array(5) { i ->
        samples(144) { t ->
            val angle = TAU * t + 2.4f * i
            Vector3(-0.05384f + (i - 2) * 0.0045f + 0.007f * t * sin(angle),
                0.005f + t * (0.014f + 0.004f * (i % 3)),
                0.21537f + t * (0.009f + 0.004f * cos(angle)))
        }
    }
    private val rain = world.child("rain")
    private val drops = Array(RAIN_LANES * 2) { i ->
        val near = i < RAIN_LANES
        registry.model(rain.entity, "drop_$i", Geometry.RAIN_STREAK,
            if (near) 0xF6FBFF else 0xDCEEFF, 1f, translucent = true).apply {
            scale(if (near) Vector3(0.0038f, 0.036f, 0.0038f) else Vector3(0.0030f, 0.028f, 0.0030f))
            if (i == 0) rotate(EulerAngles(0f, 0f, -16f))
            if (i == RAIN_LANES - 1) rotate(EulerAngles(0f, 0f, 18f))
        }
    }
    // Waterline + sampled island_height at each lane. The two outside lanes land at sea.
    private val landing = floatArrayOf(
        0.033f, 0.086f, 0.088f, 0.086f, 0.062f, 0.065f, 0.074f, 0.072f, 0.079f, 0.077f, 0.084f, 0.033f,
        0.076f, 0.078f, 0.078f, 0.078f, 0.120f, 0.091f, 0.074f, 0.075f, 0.110f, 0.079f, 0.063f, 0.069f,
    )
    private val rainPaths = Array(drops.size) { i ->
        val lane = i % RAIN_LANES
        val x = (lane - 5.5f) * 0.028f + if (i < RAIN_LANES) 0.004f else -0.004f
        val z = (if (i < RAIN_LANES) 0.045f else -0.026f) + (lane % 4) * 0.011f
        val top = if (lane in 4..7) 0.25f else 0.226f
        val endX = when (i) {
            0 -> -0.222f
            RAIN_LANES - 1 -> 0.215f
            else -> x
        }
        samples(96) { t ->
            Vector3(x + (endX - x) * t, top + (landing[i] - top) * t, z)
        }
    }
    private val rippleOpacity = Array(2) { OpacityControllerComponent(0f) }
    private val ripples = Array(2) { i ->
        val impact = rainPaths[i * (RAIN_LANES - 1)].last()
        registry.model(rain.entity, "rain_ripple_$i", Geometry.RING, 0xDCE8F2, 0.002f, impact,
            translucent = true).apply { entity.components.set(rippleOpacity[i]) }
    }
    private val rippleSize = samples(96) { uniform(0.003f + 0.021f * it) }

    private val moteField = world.child("creation_motes")
    private val moteOpacity = OpacityControllerComponent(0.5f)
    private val motes = Array(16) { i ->
        registry.model(moteField.entity, "mote_$i", Geometry.JEWEL,
            if (i % 2 == 0) AQUA else GOLD, 0.002f, translucent = true)
    }
    // Four shared helices. Fade the crystals by shrinking at the vertical wrap.
    private val helices = Array(4) { lane ->
        samples(960) { t ->
            val angle = TAU * (t + lane * 0.16f)
            val r = 0.221f + 0.022f * lane + 0.016f * sin(2f * angle)
            Vector3(r * cos(angle), 0.025f + (0.16f + lane * 0.045f) * t, r * sin(angle))
        }
    }
    private val moteSize = samples(96) { uniform(0.0001f + 0.004f * it) }
    private val expansion = samples(240) { uniform(1f + 0.30f * it) }
    private val pillar = world.child("creation_light", CORE)
    private val pillarOpacity = OpacityControllerComponent(0f)
    private val pillarHeight = samples(240) { Vector3(1f, 0.01f + 0.99f * it, 1f) }
    private val starHalos = Array(2) { i ->
        registry.model(pillar.entity, "star_halo_$i", Geometry.RING, if (i == 0) GOLD else AQUA,
            0.045f, translucent = true)
    }
    private val haloRise = samples(360) { Vector3(0f, 0.015f + 0.46f * it, 0f) }
    private val haloSize = samples(128) { uniform(0.001f + 0.072f * it) }

    private val sky = root.child("sky", Vector3(0f, 1.55f, 0f))
    private val dome = registry.model(sky.entity, "star_dome", Geometry.DOME, 0, 1f)
    private val stars = sky.entity.child("stars")
    private val domeOpacity = OpacityControllerComponent(0f)
    private val starOpacity = OpacityControllerComponent(0f)
    private val skyTurn = Array(7200) { EulerAngles(0f, it * 0.05f, 0f).toQuat() }
    private var skyPhase = 0f
    private var skyReady = false
    private var finale = false
    private var opacity = 0f
    private var bloom = 0f
    private var liftFraction = 0f
    private var daylight = false
    private var moonlight = false
    private var firelit = false
    private var stoked = false
    private var flowering = false
    private var erupting = false
    private var stage = 0
    private var waves = false
    private var school = false
    private var orbiting = false
    private var guidingStar = false
    private var companion = false
    private var lantern = false
    private var woodland = false

    init {
        registry.hitTarget(core, 0.24f, "微缩世界", hover = false)
        tide.entity.components.set(tideOpacity)
        surf.entity.components.set(surfOpacity)
        rain.entity.components.set(OpacityControllerComponent(0.80f))
        moteField.entity.components.set(moteOpacity)
        pillar.entity.components.set(pillarOpacity)
        // A unit jewel extends 1.6 along Y. Both tapered rays start at CORE.
        registry.model(pillar.entity, "creation_ray", Geometry.JEWEL, AQUA, 1f,
            Vector3(0f, 0.96f, 0f), translucent = true).scale(Vector3(0.010f, 0.60f, 0.010f))
        registry.model(pillar.entity, "creation_spire", Geometry.JEWEL, GOLD, 1f,
            Vector3(0f, 0.32f, 0f), translucent = true).scale(Vector3(0.004f, 0.20f, 0.004f))
        pillar.show(false)
        dome.entity.components.set(domeOpacity)
        stars.entity.components.set(starOpacity)
        sky.show(false)
        galaxy.rotate(EulerAngles(12f, 0f, -16f))

        // Keep the trays and the emitter collision owners stationary during the finale.
        layer("workbench_ring", 0, parent = desk, color = GOLD, radius = 0.30f, ring = true)
        ocean = layer("world_ocean_disc", 1, parent = world, color = 0x238BDB, radius = 0.264f)
        val island = layer("world_island", 2, color = 0x49BF79, radius = 0.20f)
        spray = Array(5) { i ->
            registry.model(island.entity, "waterfall_mist_$i", Geometry.BALL,
                if (i % 2 == 0) ICE else 0x83EDFF, 0.001f, mistPaths[i][0], translucent = true)
                .apply { entity.components.set(OpacityControllerComponent(0.58f)) }
        }
        cloud = layer("world_clouds_rain", 3, parent = world, at = Vector3(0f, 0.245f, 0.012f), color = ICE)
        layer("world_forest", 4, "forest_grove", color = 0x49BF79)
        val flowers = layer("world_flowers", 4, "flower_meadow", color = 0xFD729F)
        meadow = flowers.entity.child("meadow_lights")
        val beds = arrayOf(
            Vector3(-0.113f, 0.093f, 0.090f), Vector3(-0.082f, 0.056f, 0.153f),
            Vector3(0.025f, 0.061f, 0.154f), Vector3(0.081f, 0.065f, 0.139f),
            Vector3(-0.078f, 0.088f, 0.038f), Vector3(0.119f, 0.069f, 0.038f),
        )
        pollen = Array(beds.size) { i ->
            registry.model(meadow.entity, "pollen_$i", Geometry.JEWEL, if (i % 2 == 0) 0xFF94C8 else GOLD,
                0.002f, beds[i])
        }
        // At yaw 120 degrees every hoof is on the 59 mm bench of the west grove.
        deer = layer("world_creature_deer", 5, at = Vector3(-0.102f, 0.059f, 0.065f), color = VIOLET)
        deer.rotate(EulerAngles(0f, 120f, 0f))
        layer("world_creature_deer", bonus = "creature_companion",
            at = Vector3(0.008f, 0.0425f, 0.092f), color = VIOLET, name = "young_deer").apply {
            rotate(EulerAngles(0f, 140f, 0f))
        }
        bird = layer("world_bird", 5, parent = world, color = AQUA, radius = 0.016f)
        fish = Array(3) { i ->
            layer("world_fish", bonus = "fish_school", parent = world, name = "fish_$i",
                color = 0x4EC8FF, radius = 0.013f)
        }
        val village = layer("world_village", 6, color = GOLD)
        val lighthouse = layer("world_lighthouse", 6, "lighthouse_beam", color = ICE)
        beacon = lighthouse.entity.child("lantern_sweep", Vector3(0.15f, 0.1275f, 0.071f))
        lamp = registry.model(beacon.entity, "lantern_glint", Geometry.JEWEL, GOLD, 0.008f)
        // Nested open cones let the light fall off in width and distance from the lens.
        for (i in 0..2) {
            val radius = 0.034f - 0.012f * i
            val beam = registry.model(beacon.entity, "lantern_beam_$i", Geometry.BEAM,
                if (i == 2) 0xFFF4BE else GOLD, 1f, translucent = true)
            beam.scale(Vector3(radius, radius, 0.183f - 0.035f * i))
            beam.rotate(EulerAngles(7f, 0f, 0f))
            beam.entity.components.set(OpacityControllerComponent(0.08f + 0.045f * i))
        }
        campfire = layer("world_campfire", 6, "campfire_glow", color = 0xFF9024)
        val hearth = Vector3(0.005f, 0.059f, 0.111f)
        embers = warmGlow(campfire, "ember_light", hearth)
        campfireFlame = LivingFlameRig(
            campfire.entity, "campfire_living_flame", registry.flameResources(),
            Vector3(0.005f, 0.048f, 0.111f), scale = 0.038f, seed = 0.7f,
        )
        cinders = Array(4) { i ->
            // A bonus campfire may precede the village. Its chimneys must stay dark until stage 6.
            val source = if (i < 2) campfire else village
            registry.model(source.entity, "cinder_$i", Geometry.JEWEL, EMBER_ORANGE, 0.002f)
        }
        lava = layer("world_volcano_lava", bonus = "volcano_embers", color = 0xFF6535)
        crater = warmGlow(lava, "crater_light", vent)
        volcanoFlame = LivingFlameRig(
            lava.entity, "volcano_living_flame", registry.flameResources(),
            Vector3(-0.035f, 0.180f, -0.083f), scale = 0.032f, seed = 2.3f,
        )
        molten = Array(6) { i ->
            registry.model(lava.entity, "volcano_ember_$i", Geometry.JEWEL,
                when (i % 3) {
                    0 -> 0xFF5421
                    1 -> EMBER_ORANGE
                    else -> 0xFFE579
                }, 0.001f, vent)
        }
        layer("world_crystals", bonus = "crystal_cluster", color = VIOLET)
        layer("world_city", bonus = "city_skyline", color = GOLD)
        layer("world_rainbow", bonus = "rainbow_arch", at = Vector3(0f, 0f, -0.059f), color = VIOLET)
        sun = layer("world_sun", bonus = "sun_halo", at = Vector3(0.22f, 0.185f, -0.06f), color = GOLD)
        moon = layer("world_moon", bonus = "moon_reflection", at = Vector3(-0.22f, 0.185f, -0.06f), color = ICE)
        orbit = layer("world_star_rings", 7, "star_orbit", parent = world,
            at = Vector3(0f, 0.19f, 0f), color = GOLD, radius = 0.349f, ring = true)
        glints = Array(2) { i ->
            registry.model(orbit.entity, "orbit_glint_$i", Geometry.JEWEL, if (i == 0) ICE else AQUA, 0.005f)
        }
    }

    private fun warmGlow(parent: Node, name: String, position: Vector3) =
        registry.model(parent.entity, name, Geometry.BALL, 0xFFAB43, 0.013f, position, translucent = true)
            .apply { entity.components.set(OpacityControllerComponent(0.28f)) }

    /** Preload in order, keeping interactive orb loads independent of this queue. */
    suspend fun load() {
        for (layer in layers) {
            val model = registry.loadGlbSafe("${layer.asset}.glb") ?: continue
            if (layer.node.entity.addChild(model)) layer.proxy.entity.destroy() else model.destroy()
        }
        val points = registry.loadGlbSafe("stars.glb") ?: return
        skyReady = stars.entity.addChild(points)
        if (!skyReady) points.destroy()
    }

    private val emergence = samples(90) { t ->
        val u = t - 1f
        uniform(0.01f + 0.99f * (1f + 2.4f * u * u * u + 1.4f * u * u))
    }
    private val deerPath = samples(100) { t ->
        val jump = sin(t * TAU / 2)
        Vector3(-0.102f - 0.004f * jump, 0.059f + 0.018f * jump * jump, 0.065f + 0.002f * jump)
    }
    private val clouds = samples(480) {
        Vector3(0.014f * sin(it * TAU), 0.245f + 0.006f * sin(it * TAU * 2f), 0.012f + 0.007f * cos(it * TAU))
    }
    private val cinderSize = samples(96) { uniform(0.0001f + 0.0026f * it) }
    private val cinderPaths = Array(cinders.size) { i ->
        // Shore-relative hearth and chimney caps from generate_models.cottage / village.
        val start = when (i) {
            2 -> Vector3(0.0451f, 0.0805f, 0.0464f)
            3 -> Vector3(0.0972f, 0.0664f, 0.0865f)
            else -> Vector3(0.005f, 0.067f, 0.111f)
        }
        samples(144) { t ->
            val angle = t * TAU + i * 2.4f
            Vector3(start.x + t * (0.015f + 0.008f * sin(angle)),
                start.y + t * (0.068f + 0.008f * i), start.z + 0.009f * t * cos(angle))
        }
    }
    private fun floatPaths(nodes: Array<Node>, radius: Float) = Array(nodes.size) { i ->
        val center = nodes[i].position
        samples(384) { t ->
            val a = TAU * t + i * 2.4f
            Vector3(center.x + radius * sin(a),
                center.y + radius * (0.40f + 0.58f * sin(2f * a + i)),
                center.z + radius * (0.52f * sin(a * 2f) + 0.24f * cos(a)))
        }
    }

    private val fireflyPaths = floatPaths(fireflies, 0.014f)
    private val pollenPaths = floatPaths(pollen, 0.0075f)
    private val emberPaths = Array(molten.size) { i ->
        samples(180) { t ->
            val a = TAU * i / molten.size + 2.8f * t
            val r = t * (0.017f + 0.005f * (i % 3))
            Vector3(vent.x + r * cos(a) + 0.012f * t * t,
                vent.y + (0.048f + 0.009f * (i % 4)) * t * (1.6f - 0.6f * t),
                vent.z + r * sin(a))
        }
    }
    private val spraySize = samples(144) { uniform(0.00005f + 0.0019f * sin(TAU * 0.5f * it)) }
    private val seaPath = samples(720) { t ->
        Vector3(0.237f * cos(t * TAU), WATERLINE + 0.007f + 0.004f * sin(t * TAU * 5), -0.237f * sin(t * TAU))
    }
    private val flightPath = samples(720) { t ->
        Vector3(0.212f * cos(t * TAU), 0.183f + 0.015f * sin(t * TAU * 3), -0.212f * sin(t * TAU))
    }
    private val yaw = Array(720) { EulerAngles(0f, it * 360f / 719f, 0f).toQuat() }
    // A full revolution would cross the graph window handle in the measured default view.
    private val orbitTurn = Array(480) {
        val phase = it * TAU / 480
        EulerAngles(2f * cos(phase), 61f + 7f * sin(phase), 2.5f * sin(phase * 2f)).toQuat()
    }
    // Match the two outer planes in generate_models.py (ring / orbits), in local metres.
    private val tracks = Array(2) { i ->
        val bank = if (i == 0) 0.24f else -0.28f
        val tilt = if (i == 0) 0.32f else -0.47f
        samples(960) {
            val u = 0.349f * cos(it * TAU)
            val v = 0.349f * sin(it * TAU)
            Vector3(u * cos(bank) - v * sin(bank) * sin(tilt),
                u * sin(bank) + v * cos(bank) * sin(tilt), v * cos(tilt))
        }
    }
    private val swell = samples(96) { Vector3(0f, (it - 0.5f) * 0.0028f, 0f) }
    private val drift = Array(180) { EulerAngles(0f, 1.8f * sin(it * TAU / 180), 0f).toQuat() }
    private val heat = samples(96) { uniform(0.996f + it * 0.008f) }
    private val glow = samples(96) { uniform(0.009f + it * 0.009f) }
    private val sunPath = samples(120) { Vector3(0.22f, 0.177f + it * 0.016f, -0.06f) }
    private val moonPath = samples(120) { Vector3(-0.22f, 0.177f + it * 0.016f, -0.06f) }
    private val celestialTurn = Array(720) { EulerAngles(0f, 9f * sin(it * TAU / 720), it * 0.5f).toQuat() }
    private val bloomScale = samples(240) { uniform(1f + 0.12f * it) }
    private val bloomLift = samples(661) { Vector3(0f, LIFT_RANGE * it, 0f) }
    private val starPath = samples(720) {
        Vector3(0.354f * cos(TAU * it), 0.142f + 0.048f * sin(TAU * it), -0.354f * sin(TAU * it))
    }
    private val foam = samples(96) { uniform(0.219f + 0.041f * it) }
    private val shimmer = samples(96) { uniform(0.001f + it * 0.006f) }
    private val breathing = samples(96) { uniform(0.105f + it * 0.018f) }
    private val smallDeer = samples(90) { i -> uniform(emergence.at(i).x * 0.7f) }

    fun setDeskScale(scale: Float) {
        // Keep the rise at 25 mm in stage space even at the largest desk setting.
        liftFraction = 0.025f / (LIFT_RANGE * scale)
        updateBloom()
    }

    private fun updateBloom() {
        val eased = bloom * bloom * (3f - 2f * bloom)
        islandGroup.scale(bloomScale.at(eased))
        islandGroup.place(bloomLift.at(eased * liftFraction))
        moteField.scale(expansion.at(eased))
        moteOpacity.opacity = 0.50f + 0.48f * eased
        pillar.show(bloom > 0f)
        pillar.scale(pillarHeight.at(eased))
        pillarOpacity.opacity = 0.54f * eased
    }

    fun sync(state: GameSnapshot, animate: Boolean) {
        stage = state.worldStage
        val bonus = state.bonusEffects
        waves = "ocean_waves" in bonus
        daylight = "sun_halo" in bonus
        moonlight = "moon_reflection" in bonus
        stoked = "campfire_glow" in bonus
        firelit = stage >= WorldStage.VILLAGE.index || stoked
        flowering = "flower_meadow" in bonus
        erupting = "volcano_embers" in bonus
        school = "fish_school" in bonus
        guidingStar = "star_orbit" in bonus
        orbiting = stage >= 7 || guidingStar || "galaxy_orbit" in bonus
        companion = "creature_companion" in bonus
        lantern = stage >= WorldStage.VILLAGE.index || "lighthouse_beam" in bonus
        woodland = "forest_grove" in bonus
        finale = stage == WorldStage.COSMOS.index && state.showFinale
        emptyHalo.show(stage == 0)
        tide.show(stage >= 1)
        surf.show(stage >= 1)
        rain.show(stage >= 3)
        northStar.show(guidingStar)
        galaxy.show("galaxy_orbit" in bonus)
        beacon.show(lantern)
        grove.show(woodland)
        meadow.show(flowering)
        for (layer in layers) {
            val visible = stage >= layer.stage || (layer.bonus != null && layer.bonus in bonus) ||
                (layer.node === orbit && orbiting)
            if (!animate || layer.active != visible) {
                layer.active = visible
                layer.age = if (visible && animate) 0f else 1f
                layer.node.show(visible)
                if (visible) scaleLayer(layer)
            }
        }
    }

    private fun scaleLayer(layer: Layer) {
        val curve = if (companion && layer.asset == "world_creature_deer" && layer.node !== deer) smallDeer else emergence
        layer.node.scale(curve.at(layer.age))
    }

    fun frame(dt: Float, time: Float) {
        val firePulse = 0.5f + 0.32f * sin(time * 7f) + 0.18f * sin(time * 12.3f)
        val lavaPulse = 0.5f + 0.5f * sin(time * 3.3f)
        for (i in layers.indices) {
            val layer = layers[i]
            if (layer.active && layer.age < 1f) {
                layer.age = (layer.age + dt / 0.72f).coerceAtMost(1f)
                scaleLayer(layer)
            } else if (layer.active) {
                if (layer.node === campfire) campfire.scale(heat.at(firePulse))
                if (layer.node === lava) lava.scale(heat.at(lavaPulse))
            }
        }
        if (firelit) updateFire(time, firePulse)
        if (erupting) {
            crater.scale(glow.at(lavaPulse))
            volcanoFlame.frame(time)
            for (i in molten.indices) {
                val u = (time * (0.56f + 0.055f * (i % 4)) + i * 0.381966f) % 1f
                molten[i].place(emberPaths[i].at(u))
                molten[i].scale(cinderSize.at(sin(u * TAU * 0.5f) * (0.85f + 0.15f * sin(time * 15f + i))))
            }
        }
        if (stage >= WorldStage.ISLAND.index) {
            for (i in spray.indices) {
                val u = (time * (0.78f + 0.064f * i) + i * 0.618034f) % 1f
                spray[i].place(mistPaths[i].at(u))
                spray[i].scale(spraySize.at(u))
            }
        }
        if (daylight) {
            sun.place(sunPath.at(0.5f + 0.5f * sin(time * 1.35f)))
            sun.rotate(celestialTurn[(time / 36f % 1f * celestialTurn.size).toInt()])
        }
        if (moonlight) {
            moon.place(moonPath.at(0.5f + 0.5f * cos(time * 1.17f)))
            moon.rotate(celestialTurn[(time / 52f % 1f * celestialTurn.size).toInt()])
        }
        if (stage == 0) emptyHalo.scale(breathing.at(0.5f + 0.5f * sin(time * 3f)))
        else {
            ocean.place(swell.at(0.5f + 0.5f * sin(time * 1.65f)))
            ocean.rotate(drift[(time / 8f % 1f * drift.size).toInt()])
            val t = time * (if (waves) 0.55f else 0.36f) % 1f
            val trailing = (t + 0.5f) % 1f
            tide.scale(foam.at(t))
            tideOpacity.opacity = 0.65f * sin(t * TAU / 2)
            surf.scale(foam.at(trailing))
            surfOpacity.opacity = (if (waves) 0.85f else 0.45f) * sin(trailing * TAU / 2)
        }
        if (stage >= WorldStage.RAIN.index) updateRain(time)
        if (stage >= 5) {
            val index = ((time / 9f % 1f) * yaw.size).toInt()
            bird.place(flightPath[index])
            bird.rotate(yaw[index])
            deer.place(deerPath.at((time % 3.2f) / 0.65f))
        }
        if (school) {
            for (i in fish.indices) {
                val index = (((time / 13f + i * 0.048f) % 1f) * yaw.size).toInt()
                fish[i].place(seaPath[index])
                fish[i].rotate(yaw[index])
            }
        }
        if (woodland) {
            for (i in fireflies.indices) {
                fireflies[i].place(fireflyPaths[i].at(time / (4.6f + 0.41f * i) % 1f))
                fireflies[i].scale(shimmer.at(0.3f + 0.28f * sin(time * 3f + i)))
            }
        }
        if (flowering) {
            for (i in pollen.indices) {
                pollen[i].place(pollenPaths[i].at(time / (5.2f + 0.34f * i) % 1f))
                pollen[i].scale(shimmer.at(0.31f + 0.31f * sin(time * 3.7f + 2.4f * i)))
            }
        }
        if (lantern) {
            beacon.rotate(yaw[(time / 9.6f % 1f * yaw.size).toInt()])
            lamp.scale(shimmer.at(0.6f + 0.4f * sin(time * 4f)))
        }
        if (guidingStar) northStar.place(starPath.at(time / 15f % 1f))
        if (orbiting) {
            orbit.rotate(orbitTurn[((time / 16f % 1f) * orbitTurn.size).toInt()])
            glints[0].place(tracks[0].at(time / 6f % 1f))
            glints[1].place(tracks[1].at(1f - time / 8f % 1f))
        }
        updateFinale(dt, time)
        updateMotes(time)
    }

    private fun updateFire(time: Float, firePulse: Float) {
        val warmth = if (stoked) 0.35f + 0.65f * firePulse else 0.78f * firePulse
        embers.scale(glow.at(warmth))
        campfireFlame.frame(time)
        for (i in cinders.indices) {
            if (i >= 2 && stage < WorldStage.VILLAGE.index) break
            val t = (time * (0.62f - 0.055f * i) + 0.37f * i) % 1f
            cinders[i].place(cinderPaths[i].at(t))
            cinders[i].scale(cinderSize.at(sin(t * TAU * 0.5f) * (0.82f + 0.18f * sin(13f * time + i))))
        }
    }

    private fun updateRain(time: Float) {
        cloud.place(clouds.at(time / 11f % 1f))
        for (i in drops.indices) {
            val speed = if (i < RAIN_LANES) 1.36f else 0.94f
            val t = (time * speed + i * 0.413f) % 1f
            drops[i].place(rainPaths[i].at(t))
            if (i == 0 || i == RAIN_LANES - 1) {
                // A fresh ring opens exactly when its drop wraps back up to the cloud.
                val index = if (i == 0) 0 else 1
                ripples[index].scale(rippleSize.at(t))
                rippleOpacity[index].opacity = 0.68f * (1f - t) * (1f - t)
            }
        }
    }

    private fun updateMotes(time: Float) {
        for (i in motes.indices) {
            val lane = i % helices.size
            val t = (time / (11f + lane * 1.7f) + i * 0.381966f) % 1f
            val glimmer = 0.65f + 0.25f * sin(time * 2.3f + i) + 0.1f * bloom
            motes[i].place(helices[lane].at(t))
            motes[i].scale(moteSize.at(glimmer * sin(t * TAU * 0.5f)))
        }
    }

    private fun updateFinale(dt: Float, time: Float) {
        if ((finale && bloom < 1f) || (!finale && bloom > 0f)) {
            bloom = (bloom + if (finale) dt / 1.2f else -dt / 0.9f).coerceIn(0f, 1f)
            updateBloom()
        }
        if (bloom > 0f) {
            for (i in starHalos.indices) {
                val t = (time * 0.42f + i * 0.5f) % 1f
                starHalos[i].place(haloRise.at(t))
                starHalos[i].scale(haloSize.at(sin(t * TAU * 0.5f)))
            }
        }
        // Never darken passthrough while loading or when the star asset is missing.
        val target = if (finale && skyReady) 0.92f else 0f
        if (opacity != target) {
            opacity = if (opacity < target) (opacity + dt * 0.85f).coerceAtMost(target)
                else (opacity - dt * 1.2f).coerceAtLeast(0f)
            sky.show(opacity > 0f)
            val fraction = opacity / 0.92f
            val alpha = opacity * fraction * (3f - 2f * fraction)
            starOpacity.opacity = alpha
            domeOpacity.opacity = alpha
        }
        if (opacity > 0f) {
            skyPhase = (skyPhase + dt / 180f) % 1f
            stars.rotate(skyTurn[(skyPhase * skyTurn.size).toInt()])
        }
    }
}
