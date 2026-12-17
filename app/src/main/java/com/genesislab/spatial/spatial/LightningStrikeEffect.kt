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
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3

/** One reusable discharge. All distances are metres in the desk's local space. */
@MainThread
internal class LightningStrikeEffect(desk: Entity) {
    private companion object {
        const val HEIGHT = 1.45f
        const val HIT = 0.04f
        const val PRIMARY_END = 0.22f
        const val RESTRIKE = 0.28f
        const val SECONDARY_END = 0.52f
        const val FLICKER = 0.58f
        const val AFTERGLOW = 0.70f
        const val END = 0.95f
        const val CIRCLE = 6.2831855f
        const val SPARKS = 12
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
    private class Bolt(private val core: Part, private val sheath: Part, private val corona: Part) {
        init {
            // Equal origins are ambiguous for distance sorting. Draw the white filament last.
            val group = DrawOrderGroup.create()
            core.entity.components.set(DrawOrderGroupComponent(group, 1))
            sheath.entity.components.set(DrawOrderGroupComponent(group, 2))
            corona.entity.components.set(DrawOrderGroupComponent(group, 3))
        }

        fun light(white: Float, plasma: Float) {
            core.light(white)
            sheath.light(0.78f * plasma)
            corona.light(0.35f * plasma)
        }
    }

    /** The crystal's +Z tip follows the tangent of its low ballistic arc. */
    @MainThread
    private class Spark(private val part: Part, i: Int) {
        private val yaw = (i + 0.16f * kotlin.math.sin(i * 7.3f)) * CIRCLE / SPARKS
        private val reach = 0.235f + 0.027f * (i * 3 % 7)
        private val height = 0.024f + 0.009f * (i * 7 % 5)
        private val duration = 0.34f + 0.045f * (i * 5 % 6)
        private val path = Array(STEPS + 1) { n ->
            val u = n.toFloat() / STEPS
            val r = 0.024f + reach * u
            Vector3(r * kotlin.math.sin(yaw), 0.004f + 4f * height * u * (1f - u), r * kotlin.math.cos(yaw))
        }
        private val rotation = Array(STEPS + 1) { n ->
            val pitch = -kotlin.math.atan2(4f * height * (1f - 2f * n / STEPS), reach)
            EulerAngles(pitch * 360f / CIRCLE, yaw * 360f / CIRCLE, 0f).toQuat()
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
            part.light(fade((t - 0.48f) / 0.52f))
        }
    }

    // Anchor the top end at HEIGHT while the leader grows down towards the origin.
    private val leaderScale = Array(STEPS + 1) { n ->
        val extent = 0.08f + 0.92f * n / STEPS
        Vector3(1f, extent, 1f)
    }
    private val leaderOffset = Array(STEPS + 1) { n ->
        Vector3(0f, HEIGHT * (1f - leaderScale[n].y), 0f)
    }
    private val flashSize = Array(STEPS + 1) { size(0.004f + 0.112f * it / STEPS) }
    private val waveSize = Array(STEPS + 1) { n ->
        val u = n.toFloat() / STEPS
        val r = 0.023f + 0.40f * u * (2f - u)
        Vector3(r, 0.245f - 0.19f * u, r)
    }
    private val sparkSize = Array(STEPS + 1) { n ->
        val s = 1f - 0.94f * n / STEPS
        Vector3(0.0038f * s, 0.0038f * s, 0.040f * s)
    }
    private val strikeSizes = Array(STEPS + 1) { size(it.toFloat() / STEPS) }
    // The largest wave includes the 1.4% torus section and encloses the sparks and cloud.
    // Account for any branch tips beyond it when baking the two channels.
    private var reach = waveSize.last().z * 1.014f
    private var strikeZ = 0f
    private var sizeIndex = STEPS

    private val resources = ArrayList<Resource>(17)
    private val root = Entity()
    private val origin: TransformComponent
    private val channel: TransformComponent
    private val boltA: Bolt
    private val boltB: Bolt
    private val flash: Part
    private val cyanWave: Part
    private val violetWave: Part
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
            // Linear RGB, matching the scene registry's sRGB conversion.
            val ice = material(Color4(0.955973f, 1f, 1f, 1f)) // #FAFFFF
            // Only the far walls contribute glow. Keep the white filament clear through bends.
            val plasma = shellMaterial(Color4(0.042311f, 0.775822f, 1f, 1f)) // #3AE4FF
            val corona = shellMaterial(Color4(0.201556f, 0.074214f, 1f, 1f)) // #7C4DFF
            boltA = bolt(bolts, "a", strikePaths(alternate = false), ice, plasma, corona)
            boltB = bolt(bolts, "b", strikePaths(alternate = true), ice, plasma, corona)

            val white = material(Color4(0.95f, 0.98f, 1f, 1f))
            val cyan = material(Color4(0.16f, 0.94f, 1f, 1f))
            val violet = material(Color4(0.72f, 0.38f, 1f, 1f))
            val sphere = own(MeshResource.createSphere(1f))
            flash = part(root, "lightning_flash", sphere, white)
            val ring = torus()
            cyanWave = part(root, "lightning_wave_cyan", ring, cyan)
            violetWave = part(root, "lightning_wave_violet", ring, violet)
            cyanWave.pose.setPosition(Vector3(0f, 0.007f, 0f))
            violetWave.pose.setPosition(Vector3(0f, 0.012f, 0f))
            val shard = crystal()
            sparks = Array(SPARKS) { i ->
                val color = when (i % 3) {
                    0 -> white
                    1 -> cyan
                    else -> violet
                }
                Spark(part(root, "lightning_spark_$i", shard, color), i)
            }
            // A cyan discharge inside a broader indigo halo at the leader's fixed upper end.
            val blue = Color4(0.039546f, 0.467784f, 1f, 1f) // #38B6FF
            val indigo = Color4(0.155926f, 0.042311f, 1f, 1f) // #6E3AFF
            val skyBlue = material(blue).apply { setDepthWrite(false) }
            val skyIndigo = material(indigo).apply { setDepthWrite(false) }
            skyFlash = Array(4) { i ->
                val shell = part(root, "lightning_cloud_$i", sphere, if (i < 2) skyBlue else skyIndigo)
                val r = 0.105f + 0.095f * i
                shell.pose.setPosition(Vector3(0f, HEIGHT, 0f))
                shell.pose.setScaleVector(Vector3(r, 0.57f * r, r))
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
    }

    fun close() {
        if (closed) return
        closed = true
        runCatching { if (root.valid) root.destroy() }
        for (resource in resources) {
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
        val strength = when {
            t < PRIMARY_END -> 1f
            t < RESTRIKE -> 0.12f
            t < SECONDARY_END -> 1f
            t < FLICKER -> 0.08f
            t < AFTERGLOW -> 0.90f
            else -> 0.60f * fade((t - AFTERGLOW) / (END - AFTERGLOW))
        }
        // The third flash returns to the first path. Only its plasma lingers.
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
        val glow = 0.32f + 0.40f * fade(strokeAge / 0.14f)
        for (i in skyFlash.indices) {
            val light = if (i < 2) core else strength
            skyFlash[i].light(light * glow / (1f + 0.4f * i * i))
        }

        val age = t - HIT
        val pulse = if (t < RESTRIKE) age else strokeAge
        val flare = if (pulse < 0f) 0f else strength *
            (0.24f + 0.76f * unit(pulse / 0.014f)) * fade((pulse - 0.014f) / 0.092f)
        flash.light(flare)
        if (flare > 0f) flash.pose.setScaleVector(flashSize[index(flare)])
        // Keep the original ground wave speeds independent of the longer plasma fade.
        wave(cyanWave, age / 0.74f, 1f)
        wave(violetWave, (age - 0.038f) / 0.702f, 0.56f)
        for (i in sparks.indices) sparks[i].draw(age, sparkSize)
    }

    private fun wave(part: Part, progress: Float, reach: Float) {
        if (progress < 0f || progress >= 1f) {
            part.light(0f)
            return
        }
        part.light(fade((progress - 0.16f) / 0.84f))
        part.pose.setScaleVector(waveSize[index(progress * reach)])
    }

    private fun <R : Resource> own(resource: R): R {
        resources.add(resource)
        resource.toGlobal()
        check(resource.valid)
        return resource
    }

    private fun material(color: Color4) =
        own(UnlitMaterial.create(BlendingMode.TRANSPARENT)).apply { setBaseColor(color) }

    private fun shellMaterial(color: Color4) = material(color).apply {
        setCullingMode(MaterialCullingMode.FRONT)
        setDepthWrite(false)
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

    private fun mesh(name: String, vertices: List<Vector3>, indices: List<Int>) =
        own(MeshResource.createWithMeshModel(MeshModel(vertices, indices), name = name))

    // Two independent 18-segment silhouettes. Uneven vertical steps leave room for
    // short reversals between longer slashes. All three shells use the same joints.
    private fun strikePaths(alternate: Boolean): Array<Array<Vector3>> {
        fun mm(x: Int, y: Int, z: Int) = Vector3(x / 1000f, y / 1000f, z / 1000f)
        val top = Vector3(0f, HEIGHT, 0f)
        val tip = Vector3(0f, 0.02f, 0f)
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

        // Offsets are relative to an actual kink, including the two second-order forks.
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
        return arrayOf(trunk, high, middle, low, upperSpur, lowerSpur)
    }

    private fun bolt(
        parent: Entity, key: String, paths: Array<Array<Vector3>>,
        white: UnlitMaterial, plasma: UnlitMaterial, violet: UnlitMaterial,
    ): Bolt {
        val core = tube("lightning_core_mesh_$key", paths, 0.007f, 0.0045f, 0.0012f)
        val sheath = tube("lightning_sheath_mesh_$key", paths, 0.015f, 0.009f, 0.0035f)
        val corona = tube("lightning_corona_mesh_$key", paths, 0.017f, 0.0105f, 0.0042f)
        return Bolt(part(parent, "lightning_core_$key", core, white),
            part(parent, "lightning_sheath_$key", sheath, plasma),
            part(parent, "lightning_corona_$key", corona, violet))
    }

    // Each bend shares a full XZ hexagon. Strictly descending Y and positive
    // radii keep the two triangles of every side non-degenerate, even at a kink.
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
                else -> top * 0.27f
            }
            val endRadius = if (k == 0) tip else forkTip
            val startY = path.first().y
            val drop = startY - path.last().y
            for (i in path.indices) {
                val p = path[i]
                val u = (startY - p.y) / drop
                val r = startRadius + (endRadius - startRadius) * u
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

    private fun torus(): MeshResource {
        val segments = 96
        val sides = 8
        val count = segments * sides
        val vertices = ArrayList<Vector3>(count)
        val indices = ArrayList<Int>(count * 6)
        for (i in 0 until segments) {
            val a = CIRCLE * i / segments
            for (j in 0 until sides) {
                val b = CIRCLE * j / sides
                val r = 1f + 0.014f * kotlin.math.cos(b)
                vertices.add(Vector3(r * kotlin.math.cos(a), 0.014f * kotlin.math.sin(b), r * kotlin.math.sin(a)))
                val p = i * sides + j
                val q = i * sides + (j + 1) % sides
                val next = (q + sides) % count
                indices.addAll(listOf(p, q, next, p, next, (p + sides) % count))
            }
        }
        return mesh("lightning_torus", vertices, indices)
    }

    private fun crystal() = mesh("lightning_crystal", listOf(
        Vector3(0f, 0f, 1f), Vector3(0f, 0f, -1f),
        Vector3(1f, 0f, 0.22f), Vector3(0f, 1f, 0.22f),
        Vector3(-1f, 0f, 0.22f), Vector3(0f, -1f, 0.22f),
    ), listOf(0, 2, 3, 0, 3, 4, 0, 4, 5, 0, 5, 2, 1, 3, 2, 1, 4, 3, 1, 5, 4, 1, 2, 5))
}
