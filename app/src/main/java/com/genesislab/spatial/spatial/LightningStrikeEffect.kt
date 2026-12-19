package com.genesislab.spatial.spatial

import androidx.annotation.MainThread
import com.pico.spatial.core.ecs.DrawOrderGroup
import com.pico.spatial.core.ecs.DrawOrderGroupComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.OpacityControllerComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.Resource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.pow

/** One reusable cloud-to-ground discharge with stage-space storm blackout dome. */
@MainThread
internal class LightningStrikeEffect(stageRoot: Entity, desk: Entity) {
    private companion object {
        const val HEIGHT = 1.45f
        const val HIT = 0.036f
        const val PRIMARY_END = 0.21f
        const val RESTRIKE = 0.27f
        const val SECONDARY_END = 0.49f
        const val FLICKER = 0.55f
        const val AFTERGLOW = 0.68f
        const val END = 0.96f
        const val CIRCLE = 6.2831855f
        const val SPARKS = 24
        const val STEPS = 96

        fun unit(t: Float) = t.coerceIn(0f, 1f)
        fun fade(t: Float): Float {
            val u = unit(t)
            return 1f - u * u * (3f - 2f * u)
        }
        fun size(r: Float) = Vector3(r, r, r)
        fun index(t: Float) = (unit(t) * STEPS + 0.5f).toInt()
    }

    @MainThread
    private class Part(val entity: Entity) {
        val pose = checkNotNull(entity.components[TransformComponent::class.java])
        private val opacity = OpacityControllerComponent(1f)
        private var alpha = 1f

        init { entity.components.set(opacity) }

        fun light(value: Float) {
            if (value == alpha) return
            if (value > 0f) opacity.opacity = value
            if ((value > 0f) != (alpha > 0f)) entity.enabled = value > 0f
            alpha = value
        }
    }

    @MainThread
    private class Bolt(
        private val core: Part,
        private val sheath: Part,
        private val corona: Part,
        private val scatter: Part,
    ) {
        init {
            // Equal origins are ambiguous for distance sorting. Draw the hot white filament last.
            val group = DrawOrderGroup.create()
            core.entity.components.set(DrawOrderGroupComponent(group, 1))
            sheath.entity.components.set(DrawOrderGroupComponent(group, 2))
            corona.entity.components.set(DrawOrderGroupComponent(group, 3))
            scatter.entity.components.set(DrawOrderGroupComponent(group, 4))
        }

        fun light(white: Float, plasma: Float) {
            core.light(white)
            sheath.light(0.92f * plasma)
            corona.light(0.36f * plasma)
            scatter.light(0.48f * plasma)
        }
    }

    /** Incandescent micro-spark aligned along its ballistic trajectory tangent. */
    @MainThread
    private class Spark(private val part: Part, i: Int) {
        private val yaw = (i + 0.19f * kotlin.math.sin(i * 7.3f)) * CIRCLE / SPARKS
        private val reach = 0.095f + 0.025f * (i * 3 % 7)
        private val height = 0.048f + 0.024f * (i * 7 % 5)
        private val duration = 0.26f + 0.033f * (i * 5 % 6)
        private val path = Array(STEPS + 1) { n ->
            val u = n.toFloat() / STEPS
            val r = 0.015f + reach * u
            Vector3(r * kotlin.math.sin(yaw), 0.004f + 4f * height * u * (1f - u), r * kotlin.math.cos(yaw))
        }
        private val rotation = Array(STEPS + 1) { n ->
            val pitch = -kotlin.math.atan2(4f * height * (1f - 2f * n / STEPS), reach)
            EulerAngles(pitch * 360f / CIRCLE, yaw * 360f / CIRCLE, 0f).toQuat()
        }

        fun front(sizes: Array<Vector3>): Float {
            var z = 0f
            for (n in path.indices) z = maxOf(z, path[n].z + sizes[n].z)
            return z
        }

        fun draw(age: Float, sizes: Array<Vector3>) {
            val t = age / duration
            if (t < 0f || t >= 1f) {
                part.light(0f)
                return
            }
            val n = index(t)
            part.pose.setPosition(path[n])
            part.pose.setQuaternion(rotation[n])
            part.pose.setScaleVector(sizes[n])
            val flicker = 0.88f + 0.12f * kotlin.math.sin(57f * t + yaw * 3f)
            part.light(flicker * fade((t - 0.45f) / 0.55f))
        }
    }

    // Anchor the top end at HEIGHT while the stepped leader races down toward the strike point.
    private val leaderScale = Array(STEPS + 1) { n ->
        val extent = 0.08f + 0.92f * n / STEPS
        Vector3(1f, extent, 1f)
    }
    private val leaderOffset = Array(STEPS + 1) { n ->
        Vector3(0f, HEIGHT * (1f - leaderScale[n].y), 0f)
    }
    // Blinding compact feathered pinpoint + luminous radial glare (zero flat dinner-plate edge).
    private val flashCoreSize = Array(STEPS + 1) { size(0.018f + 0.044f * it / STEPS) }
    private val flashHaloSize = Array(STEPS + 1) { size(0.040f + 0.105f * it / STEPS) }
    private val waveSize = Array(STEPS + 1) { n ->
        val u = n.toFloat() / STEPS
        val r = 0.028f + 0.205f * u * (2f - u)
        Vector3(r, 1f, r)
    }
    private val sparkSize = Array(STEPS + 1) { n ->
        val s = 1f - 0.92f * n / STEPS
        Vector3(0.0014f * s, 0.0014f * s, 0.022f * s)
    }
    private val strikeSizes = Array(STEPS + 1) { size(it.toFloat() / STEPS) }
    private var reach = maxOf(waveSize.last().z, flashHaloSize.last().z)
    private var strikeZ = 0f
    private var sizeIndex = STEPS

    private val resources = ArrayList<Resource>(28)
    private val root = Entity()
    private val stormDome: Part
    private val origin: TransformComponent
    private val channel: TransformComponent
    private val boltA: Bolt
    private val boltB: Bolt
    private val flashCore: Part
    private val flashHalo: Part
    private val pressureWave: Part
    private val sparks: Array<Spark>
    private val skyFlash: Array<Part>
    private var leaderIndex = -1
    private var elapsed = END
    private var closed = false

    init {
        try {
            root.setName("lightning_root")
            root.enabled = false
            origin = checkNotNull(root.components[TransformComponent::class.java])
            val bolts = attach(root, "lightning_channel", Entity())
            channel = checkNotNull(bolts.components[TransformComponent::class.java])

            // Stage-space storm blackout dome (encloses room behind desk so flash drops surroundings dark).
            val domeMesh = own(MeshResource.createSphere(2.4f))
            val domeMat = own(UnlitMaterial.create(BlendingMode.TRANSPARENT)).apply {
                setBaseColor(Color4(0.002f, 0.004f, 0.012f, 1f))
                setCullingMode(MaterialCullingMode.FRONT)
                setDepthWrite(false)
            }
            stormDome = Part(attach(stageRoot, "lightning_storm_dome", ModelEntity(domeMesh, domeMat)))
            stormDome.pose.setPosition(Vector3(0f, 1.55f, 0f))
            stormDome.light(0f)

            // Register textures BEFORE dependent materials so reverse close() releases materials first.
            val bloomTex = own(WeatherTextures.create("lightning_bloom_tex", 128, 128, WeatherTextures.bloomPixels(128)))
            val mistTex = own(WeatherTextures.create("lightning_mist_tex", 128, 128, WeatherTextures.mistWispPixels(128)))
            val ringMistTex = own(WeatherTextures.create("lightning_ring_mist_tex", 128, 128, WeatherTextures.ringMistPixels(128)))

            val quadMesh = unitQuad("lightning_quad")
            val crossedQuadMesh = crossedQuad("lightning_crossed_quad")
            val floorQuadMesh = floorQuad("lightning_floor_quad")

            // Blinding pure-white core + intense electric ice-cyan sheath + luminous blue scatter corona.
            val filamentWhite = material(Color4(1f, 1f, 1f, 1f), BlendingMode.TRANSPARENT)
            val plasmaCyan = shellMaterial(srgb(0x9CF4FF), BlendingMode.TRANSPARENT)
            val coronaBlue = shellMaterial(srgb(0x48A8FF), BlendingMode.ADD)
            val scatterMat = texturedMaterial(srgb(0xAEE8FF), bloomTex, BlendingMode.ADD)

            boltA = bolt(bolts, "a", strikePaths(alternate = false), filamentWhite, plasmaCyan, coronaBlue, scatterMat)
            boltB = bolt(bolts, "b", strikePaths(alternate = true), filamentWhite, plasmaCyan, coronaBlue, scatterMat)

            val flashWhiteMat = texturedMaterial(Color4(1f, 1f, 1f, 1f), bloomTex, BlendingMode.ADD)
            val flashGlareMat = texturedMaterial(srgb(0xB8ECFF), bloomTex, BlendingMode.ADD)
            flashCore = part(root, "lightning_flash_core", crossedQuadMesh, flashWhiteMat)
            flashHalo = part(root, "lightning_flash_halo", quadMesh, flashGlareMat)
            flashCore.pose.setPosition(Vector3(0f, 0.012f, 0f))
            flashHalo.pose.setPosition(Vector3(0f, 0.012f, 0.008f))

            val mistWaveMat = texturedMaterial(srgb(0xDCE8F4), ringMistTex, BlendingMode.TRANSPARENT)
            pressureWave = part(root, "lightning_pressure_mist", floorQuadMesh, mistWaveMat)
            pressureWave.pose.setPosition(Vector3(0f, 0.009f, 0f))

            // Bright incandescent white-to-amber superheated arc sparks.
            val sparkHot = material(Color4(1f, 1f, 1f, 1f), BlendingMode.ADD).apply { setDepthWrite(false) }
            val sparkGold = material(srgb(0xFFEEA8), BlendingMode.ADD).apply { setDepthWrite(false) }
            val sparkAmber = material(srgb(0xFFC058), BlendingMode.ADD).apply { setDepthWrite(false) }
            val shard = sparkMesh()
            sparks = Array(SPARKS) { i ->
                val mat = when (i % 3) {
                    0 -> sparkHot
                    1 -> sparkGold
                    else -> sparkAmber
                }
                Spark(part(root, "lightning_spark_$i", shard, mat), i)
            }
            for (spark in sparks) reach = maxOf(reach, spark.front(sparkSize))

            // Bright upper-cloud sheet-lightning illumination against the darkened storm sky.
            val sheetCoreMat = texturedMaterial(srgb(0xEAF5FF), bloomTex, BlendingMode.ADD)
            val sheetMidMat = texturedMaterial(srgb(0xB8E0FF), mistTex, BlendingMode.ADD)
            val sheetOuterMat = texturedMaterial(srgb(0x74B2F0), mistTex, BlendingMode.ADD)
            val cloudWidths = floatArrayOf(0.42f, 0.64f, 0.84f, 0.72f)
            val cloudHeights = floatArrayOf(0.18f, 0.24f, 0.30f, 0.30f)
            val cloudOffsetsZ = floatArrayOf(-0.01f, -0.04f, -0.07f, 0.02f)
            skyFlash = Array(4) { i ->
                val mat = when (i) {
                    0 -> sheetCoreMat
                    1 -> sheetMidMat
                    else -> sheetOuterMat
                }
                val shell = part(root, "lightning_cloud_$i", quadMesh, mat)
                reach = maxOf(reach, cloudOffsetsZ[i] + 0.04f)
                shell.pose.setPosition(Vector3(if (i == 2) -0.05f else if (i == 3) 0.06f else 0f,
                    HEIGHT + 0.02f * (i - 1), cloudOffsetsZ[i]))
                shell.pose.setScaleVector(Vector3(cloudWidths[i], cloudHeights[i], 1f))
                shell
            }
            check(desk.addChild(root))
        } catch (failure: Throwable) {
            close()
            throw failure
        }
    }

    /** Restart immediately, even when the previous strike is still fading. */
    fun trigger(strikePoint: Vector3) {
        if (closed) return
        origin.setPosition(strikePoint)
        strikeZ = strikePoint.z
        sizeIndex = STEPS
        origin.setScaleVector(strikeSizes[STEPS])
        elapsed = 0f
        draw(0f)
        root.enabled = true
    }

    /** Keep the contact point fixed and return the fitted front edge in desk metres. */
    fun fitBeforeCaption(limitZ: Float): Float {
        if (closed || elapsed >= END) return 0f
        val i = (unit((limitZ - strikeZ) / reach) * STEPS).toInt()
        if (i != sizeIndex) {
            sizeIndex = i
            if (i > 0) origin.setScaleVector(strikeSizes[i])
            root.enabled = i > 0
        }
        return if (i > 0) strikeZ + reach * strikeSizes[i].z else 0f
    }

    /** ECS update in seconds. Only cached components, primitive arithmetic and table reads. */
    fun frame(dt: Float) {
        if (closed || elapsed >= END || !(dt > 0f)) return
        elapsed += dt
        if (elapsed >= END) reset() else draw(elapsed)
    }

    fun reset() {
        if (closed) return
        elapsed = END
        root.enabled = false
        stormDome.light(0f)
    }

    fun close() {
        if (closed) return
        closed = true
        runCatching { if (stormDome.entity.valid) stormDome.entity.destroy() }
        runCatching { if (root.valid) root.destroy() }
        // Close in reverse registration order so Materials release before backing TextureResources.
        for (i in resources.lastIndex downTo 0) {
            val resource = resources[i]
            runCatching { if (resource.valid) resource.close() }
        }
        resources.clear()
    }

    private fun draw(t: Float) {
        val step = index(t / HIT)
        if (leaderIndex != step) {
            channel.setPosition(leaderOffset[step])
            channel.setScaleVector(leaderScale[step])
            leaderIndex = step
        }
        val ripple = 0.94f + 0.04f * kotlin.math.cos(151f * t) + 0.02f * kotlin.math.cos(241f * t)
        val strength = ripple * when {
            t < PRIMARY_END -> 1f
            t < RESTRIKE -> 0.18f
            t < SECONDARY_END -> 1f
            t < FLICKER -> 0.15f
            t < AFTERGLOW -> 0.88f
            else -> 0.72f * fade((t - AFTERGLOW) / (END - AFTERGLOW))
        }
        // Plunge surrounding room into dramatic storm darkness during each flash, then recover.
        val snapIn = unit(t / 0.022f)
        val darkness = snapIn * when {
            t < PRIMARY_END -> 0.82f
            t < RESTRIKE -> 0.50f
            t < SECONDARY_END -> 0.80f
            t < FLICKER -> 0.46f
            t < AFTERGLOW -> 0.72f
            else -> 0.72f * fade((t - AFTERGLOW) / (END - AFTERGLOW))
        }
        stormDome.light(darkness)

        val core = if (t < AFTERGLOW) strength else 0f
        if (t < RESTRIKE || t >= FLICKER) {
            boltA.light(core, strength)
            boltB.light(0f, 0f)
        } else {
            boltA.light(0f, 0f)
            boltB.light(core, strength)
        }
        val strokeAge = when {
            t >= FLICKER -> t - FLICKER
            t >= RESTRIKE -> t - RESTRIKE
            else -> t
        }
        val cloudGlow = 0.36f + 0.46f * fade(strokeAge / 0.15f)
        for (i in skyFlash.indices) {
            val light = if (i < 2) core else strength
            skyFlash[i].light((light * cloudGlow / (1f + 0.24f * i)).coerceAtMost(1f))
        }

        val age = t - HIT
        val pulse = if (t < RESTRIKE) age else strokeAge
        val flare = if (pulse < 0f) 0f else strength *
            (0.35f + 0.65f * unit(pulse / 0.012f)) * fade((pulse - 0.012f) / 0.095f)
        flashCore.light(flare.coerceAtMost(1f))
        flashHalo.light((flare * 0.72f).coerceAtMost(1f))
        if (flare > 0f) {
            val idx = index(flare)
            flashCore.pose.setScaleVector(flashCoreSize[idx])
            flashHalo.pose.setScaleVector(flashHaloSize[idx])
        }
        wave(pressureWave, age / 0.58f)
        for (i in sparks.indices) sparks[i].draw(pulse, sparkSize)
    }

    private fun wave(part: Part, progress: Float) {
        if (progress < 0f || progress >= 1f) {
            part.light(0f)
            return
        }
        val rise = unit(progress / 0.12f)
        part.light(0.32f * rise * fade((progress - 0.12f) / 0.88f))
        part.pose.setScaleVector(waveSize[index(progress)])
    }

    private fun <R : Resource> own(resource: R): R {
        resources.add(resource)
        resource.toGlobal()
        check(resource.valid)
        return resource
    }

    private fun srgb(rgb: Int): Color4 {
        fun channel(shift: Int): Float {
            val c = ((rgb shr shift) and 255) / 255f
            return if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
        }
        return Color4(channel(16), channel(8), channel(0), 1f)
    }

    private fun material(color: Color4, blending: BlendingMode) =
        own(UnlitMaterial.create(blending)).apply { setBaseColor(color) }

    private fun shellMaterial(color: Color4, blending: BlendingMode) = material(color, blending).apply {
        setCullingMode(MaterialCullingMode.FRONT)
        setDepthWrite(false)
    }

    private fun texturedMaterial(color: Color4, texture: TextureResource, blending: BlendingMode) =
        own(UnlitMaterial.create(blending)).apply {
            setBaseColor(color)
            setCullingMode(MaterialCullingMode.NONE)
            setDepthWrite(false)
            WeatherTextures.bind(this, texture)
        }

    private fun attach(parent: Entity, name: String, entity: Entity): Entity {
        if (!parent.addChild(entity)) {
            entity.destroy()
            error("Could not attach $name")
        }
        entity.setName(name)
        return entity
    }

    private fun part(parent: Entity, name: String, mesh: MeshResource, material: UnlitMaterial) =
        Part(attach(parent, name, ModelEntity(mesh, material)))

    private fun mesh(name: String, vertices: List<Vector3>, indices: List<Int>, uv0: List<Vector2>? = null) =
        own(MeshResource.createWithMeshModel(
            if (uv0 == null) MeshModel(vertices, indices) else MeshModel(vertices, indices, uv0 = uv0),
            name = name,
        ))

    private fun unitQuad(name: String): MeshResource {
        val v = listOf(
            Vector3(-0.5f, 0.5f, 0f), Vector3(0.5f, 0.5f, 0f),
            Vector3(0.5f, -0.5f, 0f), Vector3(-0.5f, -0.5f, 0f),
        )
        val uv = listOf(Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, 1f), Vector2(0f, 1f))
        return mesh(name, v, listOf(0, 2, 1, 0, 3, 2), uv)
    }

    private fun crossedQuad(name: String): MeshResource {
        val v = listOf(
            Vector3(-0.5f, 0.5f, 0f), Vector3(0.5f, 0.5f, 0f),
            Vector3(0.5f, -0.5f, 0f), Vector3(-0.5f, -0.5f, 0f),
            Vector3(0f, 0.5f, -0.5f), Vector3(0f, 0.5f, 0.5f),
            Vector3(0f, -0.5f, 0.5f), Vector3(0f, -0.5f, -0.5f),
        )
        val uv = listOf(
            Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, 1f), Vector2(0f, 1f),
            Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, 1f), Vector2(0f, 1f),
        )
        return mesh(name, v, listOf(0, 2, 1, 0, 3, 2, 4, 6, 5, 4, 7, 6), uv)
    }

    private fun floorQuad(name: String): MeshResource {
        val v = listOf(
            Vector3(-1f, 0f, -1f), Vector3(1f, 0f, -1f),
            Vector3(1f, 0f, 1f), Vector3(-1f, 0f, 1f),
        )
        val uv = listOf(Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, 1f), Vector2(0f, 1f))
        return mesh(name, v, listOf(0, 2, 1, 0, 3, 2), uv)
    }

    private fun fracture(path: Array<Vector3>, seed: Float): Array<Vector3> =
        Array(2 * path.size - 1) { i ->
            val a = path[i / 2]
            if (i % 2 == 0) a else {
                val b = path[i / 2 + 1]
                val phase = seed + i * 2.39996f
                val t = 0.5f + 0.17f * kotlin.math.sin(phase)
                val kink = (a.y - b.y) * (0.19f + 0.19f * kotlin.math.abs(kotlin.math.cos(phase)))
                val dx = if (i % 4 == 1) kink else -kink
                Vector3(a.x + (b.x - a.x) * t + dx, a.y + (b.y - a.y) * t,
                    a.z + (b.z - a.z) * t + kink * 0.68f * kotlin.math.sin(phase * 2.3f))
            }
        }

    private fun strikePaths(alternate: Boolean): Array<Array<Vector3>> {
        fun mm(x: Int, y: Int, z: Int) = Vector3(x / 1000f, y / 1000f, z / 1000f)
        val top = Vector3(0f, HEIGHT, 0f)
        val tip = ORIGIN
        val trunk = if (alternate) arrayOf(
            top, mm(39, 1335, 32), mm(5, 1274, 53), mm(79, 1238, 4),
            mm(101, 1150, -37), mm(38, 1112, -9), mm(54, 1048, 45), mm(-82, 931, -13),
            mm(-108, 850, -42), mm(-10, 777, 22), mm(-55, 742, 56), mm(36, 686, 12),
            mm(81, 550, -27), mm(4, 506, 32), mm(24, 442, 18), mm(-61, 350, -27),
            mm(18, 280, -38), mm(-24, 184, 4), tip,
        ) else arrayOf(
            top, mm(-72, 1356, -30), mm(-26, 1316, 12), mm(-49, 1230, 28),
            mm(-122, 1150, -12), mm(-14, 1082, 32), mm(-52, 1018, 9), mm(66, 934, -35),
            mm(112, 850, 23), mm(30, 793, 47), mm(54, 747, 6), mm(-60, 665, -19),
            mm(-97, 550, 19), mm(-20, 490, -13), mm(-44, 453, -29), mm(41, 350, -8),
            mm(-32, 238, 30), mm(32, 174, -4), tip,
        )

        val side = if (alternate) -1f else 1f
        fun fork(start: Vector3, vararg offsets: Vector3) = Array(offsets.size + 1) { i ->
            if (i == 0) start else {
                val d = offsets[i - 1]
                Vector3(start.x + side * d.x, start.y + d.y, start.z + side * d.z)
            }
        }
        val high = fork(trunk[4], mm(-114, -49, 40), mm(-90, -115, -8), mm(-205, -200, 31),
            mm(-185, -300, 71), mm(-276, -418, 92))
        val middle = fork(trunk[8], mm(96, -86, -60), mm(172, -104, -28), mm(154, -164, -54),
            mm(269, -268, -82), mm(305, -407, -56))
        val low = fork(trunk[12], mm(-70, -94, 33), mm(-171, -136, 57), mm(-154, -200, -7),
            mm(-223, -311, 30))
        val upperSpur = fork(high[4], mm(53, -54, -24), mm(31, -76, -44), mm(94, -168, -81))
        val lowerSpur = fork(low[3], mm(-85, -39, -40), mm(-67, -80, -52), mm(-128, -139, -89))
        val midSpur = fork(middle[2], mm(47, -13, 35), mm(37, -44, 21), mm(113, -98, 53))
        return arrayOf(
            fracture(trunk, side), fracture(high, 2f * side), fracture(middle, 3f * side),
            fracture(low, 4f * side), upperSpur, lowerSpur, midSpur,
            fork(trunk[2], mm(38, -27, 13), mm(29, -43, 8), mm(66, -65, 32)),
            fork(trunk[10], mm(49, -20, -8), mm(41, -49, 8), mm(75, -91, 22)),
            fork(trunk[15], mm(38, -56, -11), mm(30, -78, 4), mm(69, -117, 18)),
            fork(high[2], mm(-42, -28, 15), mm(-36, -59, 22), mm(-63, -71, 38)),
            fork(middle[4], mm(-36, -43, 18), mm(-19, -54, 21), mm(-46, -88, 25)),
            fork(lowerSpur[1], mm(12, -19, 16), mm(-5, -45, 23)),
        )
    }

    private fun bolt(
        parent: Entity, key: String, paths: Array<Array<Vector3>>,
        white: UnlitMaterial, plasma: UnlitMaterial, coronaMat: UnlitMaterial, scatterMat: UnlitMaterial,
    ): Bolt {
        // High-luminance discharge dimensions: blinding white core + intense ice-cyan sheath + blue corona.
        val core = tube("lightning_core_mesh_$key", paths, 0.0042f, 0.0020f, 0.00062f)
        val sheath = tube("lightning_sheath_mesh_$key", paths, 0.012f, 0.0058f, 0.0014f)
        val corona = tube("lightning_corona_mesh_$key", paths, 0.032f, 0.015f, 0.0036f)
        val scatterMesh = kinkScatterMesh("lightning_scatter_mesh_$key", paths[0])
        return Bolt(
            part(parent, "lightning_core_$key", core, white),
            part(parent, "lightning_sheath_$key", sheath, plasma),
            part(parent, "lightning_corona_$key", corona, coronaMat),
            part(parent, "lightning_scatter_$key", scatterMesh, scatterMat),
        )
    }

    /** Bright additive scatter quads baked along trunk kinks for high-voltage atmospheric bloom. */
    private fun kinkScatterMesh(name: String, trunk: Array<Vector3>): MeshResource {
        val vertices = ArrayList<Vector3>()
        val uvs = ArrayList<Vector2>()
        val indices = ArrayList<Int>()
        val step = (trunk.size / 10).coerceAtLeast(1)
        var i = step
        while (i < trunk.size - 1) {
            val p = trunk[i]
            val r = 0.075f + 0.040f * (p.y / HEIGHT)
            reach = maxOf(reach, p.z + 0.015f)
            val base = vertices.size
            vertices.add(Vector3(p.x - r, p.y + r, p.z))
            vertices.add(Vector3(p.x + r, p.y + r, p.z))
            vertices.add(Vector3(p.x + r, p.y - r, p.z))
            vertices.add(Vector3(p.x - r, p.y - r, p.z))
            uvs.add(Vector2(0f, 0f))
            uvs.add(Vector2(1f, 0f))
            uvs.add(Vector2(1f, 1f))
            uvs.add(Vector2(0f, 1f))
            indices.addAll(listOf(base, base + 2, base + 1, base, base + 3, base + 2))
            i += step
        }
        return mesh(name, vertices, indices, uvs)
    }

    private fun tube(
        name: String, paths: Array<Array<Vector3>>, top: Float, tip: Float, forkTip: Float,
    ): MeshResource {
        val vertices = ArrayList<Vector3>()
        val indices = ArrayList<Int>()
        val sides = 6
        for (k in paths.indices) {
            val path = paths[k]
            val first = vertices.size
            val startRadius = when (k) {
                0 -> top
                1, 2, 3 -> top * 0.56f
                4, 5, 6 -> top * 0.32f
                else -> top * 0.18f
            }
            val endRadius = if (k == 0) tip else if (k <= 3) forkTip else forkTip * 0.45f
            val startY = path.first().y
            val drop = startY - path.last().y
            for (i in path.indices) {
                val p = path[i]
                val u = (startY - p.y) / drop
                val r = startRadius + (endRadius - startRadius) * (u * (1.35f - 0.35f * u))
                reach = maxOf(reach, p.z + r)
                val base = vertices.size
                for (j in 0 until sides) {
                    val a = CIRCLE * j / sides
                    vertices.add(Vector3(p.x + r * kotlin.math.cos(a), p.y, p.z + r * kotlin.math.sin(a)))
                    if (i == 0) continue
                    val s = base + j
                    val q = base + (j + 1) % sides
                    indices.addAll(listOf(s - sides, q - sides, q, s - sides, q, s))
                }
            }
            val last = vertices.size - sides
            for (j in 1 until sides - 1) {
                indices.addAll(listOf(first, first + j + 1, first + j, last, last + j, last + j + 1))
            }
        }
        return mesh(name, vertices, indices)
    }

    private fun sparkMesh() = mesh("lightning_spark_mesh", listOf(
        Vector3(0f, 0f, 1f), Vector3(0f, 0f, -1f),
        Vector3(1f, 0f, 0.28f), Vector3(0f, 1f, 0.28f),
        Vector3(-1f, 0f, 0.28f), Vector3(0f, -1f, 0.28f),
    ), listOf(0, 2, 3, 0, 3, 4, 0, 4, 5, 0, 5, 2, 1, 3, 2, 1, 4, 3, 1, 5, 4, 1, 2, 5))
}
