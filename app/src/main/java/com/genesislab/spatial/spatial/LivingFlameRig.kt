package com.genesislab.spatial.spatial

import androidx.annotation.MainThread
import com.pico.spatial.core.ecs.DrawOrderGroup
import com.pico.spatial.core.ecs.DrawOrderGroupComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.LookAtComponent
import com.pico.spatial.core.ecs.LookAtForwardDirection
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.OpacityControllerComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.Resource
import com.pico.spatial.core.ecs.resource.TextureColorSpace
import com.pico.spatial.core.ecs.resource.TextureCreateOption
import com.pico.spatial.core.ecs.resource.TextureMipmapMode
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * Shared GPU resources for AAA fluid-simulated 3D fire:
 * - Two 1024x768 seamless 32-frame Navier-Stokes flipbook atlases (TRANSPARENT body + ADD core)
 * - 32 lightweight gently-cupped 3D volumetric ribbon meshes (one per atlas cell, 1.5px UV inset)
 * - Pre-baked zero-allocation breathing, core throb, glow, and rising ember LUTs
 */
@MainThread
internal class FlameSharedResources(own: (Resource) -> Unit) {
    companion object {
        const val FRAME_COUNT = 32
        const val ATLAS_COLS = 8
        const val ATLAS_ROWS = 4
        const val ATLAS_W = 1024f
        const val ATLAS_H = 768f
        const val FPS = 25f
        const val EMBER_COUNT = 10
    }

    val frameMeshes: Array<MeshResource>
    val quadMesh: MeshResource
    val bodyMat: UnlitMaterial
    val coreMat: UnlitMaterial
    val glowMat: UnlitMaterial
    val emberMatGold: UnlitMaterial
    val emberMatOrange: UnlitMaterial

    // Subtle organic breathing LUT (±5% scale) layered on top of fluid flipbook advection.
    val breathScales = Array(128) { n ->
        val a = TAU * n / 128f
        val wave = 0.65f * sin(a) + 0.35f * cos(a * 2f + 0.7f)
        Vector3(1f - 0.035f * wave, 1f + 0.055f * wave, 1f)
    }

    val glowScales = Array(128) { n ->
        val a = TAU * n / 128f
        val s = 0.88f + 0.18f * (0.6f * sin(a) + 0.4f * sin(a * 2.3f + 0.7f))
        Vector3(s, s * 0.86f, s)
    }

    // 10 rising 3D incandescent ember sparks drifting along helical updraft curves.
    val emberPaths = Array(EMBER_COUNT) { i ->
        val startAngle = TAU * i / EMBER_COUNT + 0.25f
        val rBase = 0.12f + 0.09f * (i % 3)
        val height = 1.32f + 0.28f * (i % 4)
        samples(192) { u ->
            val angle = startAngle + TAU * (0.85f + 0.20f * (i % 3)) * u
            val r = rBase * (0.45f + 1.05f * u)
            Vector3(r * cos(angle), 0.30f + height * u, r * sin(angle))
        }
    }

    val emberScales = Array(128) { n ->
        val u = n / 127f
        val s = 0.088f * sin(u * TAU * 0.5f) * (1f - 0.32f * u)
        uniform(s.coerceAtLeast(0.003f))
    }

    val shimmer = FloatArray(192) { n ->
        val a = TAU * n / 192f
        (0.5f + 0.32f * sin(a) + 0.18f * cos(a * 2f + 0.9f)).coerceIn(0f, 1f)
    }

    init {
        // Register all textures BEFORE dependent materials so reverse closeAll() closes materials first.
        val bodyOption = TextureCreateOption().apply {
            name = "fire_body_atlas"
            colorSpace = TextureColorSpace.SRGB
            mipmapMode = TextureMipmapMode.NONE
        }
        val coreOption = TextureCreateOption().apply {
            name = "fire_core_atlas"
            colorSpace = TextureColorSpace.SRGB
            mipmapMode = TextureMipmapMode.NONE
        }
        val bodyAtlasTex = TextureResource.load("textures/fire_body_atlas.png", LoadType.FROM_ASSETS, bodyOption)
            .also(own)
        val coreAtlasTex = TextureResource.load("textures/fire_core_atlas.png", LoadType.FROM_ASSETS, coreOption)
            .also(own)
        val glowTex = WeatherTextures.create("flame_glow_tex", 64, 64, WeatherTextures.bloomPixels(64)).also(own)
        val sparkTex = WeatherTextures.create("flame_spark_tex", 64, 64, WeatherTextures.starPsfPixels(64)).also(own)

        // Build 32 gently-cupped 3D volumetric ribbon meshes (one per atlas cell, 1.5px UV inset).
        frameMeshes = Array(FRAME_COUNT) { k -> cuppedCellMesh(k).also(own) }

        quadMesh = MeshResource.createWithMeshModel(
            MeshModel(
                listOf(
                    Vector3(-0.5f, 0.5f, 0f), Vector3(0.5f, 0.5f, 0f),
                    Vector3(0.5f, -0.5f, 0f), Vector3(-0.5f, -0.5f, 0f),
                ),
                listOf(0, 2, 1, 0, 3, 2),
                uv0 = listOf(Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, 1f), Vector2(0f, 1f)),
            ),
            name = "living_flame_quad_mesh",
        ).also(own)

        // Disable ACES tone mapping on fire materials so vivid orange-gold-white never dulls to mud.
        bodyMat = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(Color4(1f, 1f, 1f, 1f))
            setApplyToneMapping(false)
            setCullingMode(MaterialCullingMode.NONE)
            setDepthWrite(false)
            WeatherTextures.bind(this, bodyAtlasTex)
        }.also(own)

        coreMat = UnlitMaterial.create(BlendingMode.ADD).apply {
            setBaseColor(Color4(1f, 1f, 1f, 1f))
            setApplyToneMapping(false)
            setCullingMode(MaterialCullingMode.NONE)
            setDepthWrite(false)
            WeatherTextures.bind(this, coreAtlasTex)
        }.also(own)

        glowMat = UnlitMaterial.create(BlendingMode.ADD).apply {
            setBaseColor(srgb(0xFF8C18))
            setApplyToneMapping(false)
            setCullingMode(MaterialCullingMode.NONE)
            setDepthWrite(false)
            WeatherTextures.bind(this, glowTex)
        }.also(own)

        emberMatGold = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(srgb(0xFFF280))
            setApplyToneMapping(false)
            setCullingMode(MaterialCullingMode.NONE)
            setDepthWrite(false)
            WeatherTextures.bind(this, sparkTex)
        }.also(own)

        emberMatOrange = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(srgb(0xFF8A18))
            setApplyToneMapping(false)
            setCullingMode(MaterialCullingMode.NONE)
            setDepthWrite(false)
            WeatherTextures.bind(this, sparkTex)
        }.also(own)
    }

    private fun srgb(rgb: Int): Color4 {
        fun ch(shift: Int): Float {
            val c = ((rgb shr shift) and 255) / 255f
            return if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
        }
        return Color4(ch(16), ch(8), ch(0), 1f)
    }

    /** Gently convexly-cupped 4x5 ribbon mesh mapped to atlas cell k with 1.5px UV guard inset. */
    private fun cuppedCellMesh(k: Int): MeshResource {
        val cols = 4
        val rows = 5
        val width = 0.88f
        val height = 1.32f
        val halfPi = TAU * 0.25f
        val pi = TAU * 0.5f

        val cellCol = k % ATLAS_COLS
        val cellRow = k / ATLAS_COLS
        val du = 1.5f / ATLAS_W
        val dv = 1.5f / ATLAS_H
        val u0 = cellCol.toFloat() / ATLAS_COLS + du
        val u1 = (cellCol + 1).toFloat() / ATLAS_COLS - du
        // TextureResource.load uses OpenGL bottom-up V (v = 0 bottom of PNG, v = 1 top of PNG).
        val vBot = (ATLAS_ROWS - 1 - cellRow).toFloat() / ATLAS_ROWS + dv
        val vTop = (ATLAS_ROWS - cellRow).toFloat() / ATLAS_ROWS - dv

        val vertices = ArrayList<Vector3>(cols * rows)
        val uvs = ArrayList<Vector2>(cols * rows)
        val indices = ArrayList<Int>((cols - 1) * (rows - 1) * 6)

        for (iy in 0 until rows) {
            val ty = iy.toFloat() / (rows - 1) // 0 = bottom hearth, 1 = upper flame tip
            val y = ty * height
            val v = vBot + (vTop - vBot) * ty
            val sy = sin(ty * pi)
            for (ix in 0 until cols) {
                val tx = ix.toFloat() / (cols - 1) // 0 = left, 1 = right
                val nx = tx * 2f - 1f
                val x = nx * (width * 0.5f)
                val z = 0.09f * cos(nx * halfPi) * sy
                val u = u0 + (u1 - u0) * tx
                vertices.add(Vector3(x, y, z))
                uvs.add(Vector2(u, v))
            }
        }
        for (iy in 0 until rows - 1) {
            for (ix in 0 until cols - 1) {
                val a = iy * cols + ix
                val b = a + 1
                val c = a + cols
                val d = c + 1
                indices.addAll(listOf(a, b, d, a, d, c))
            }
        }
        return MeshResource.createWithMeshModel(
            MeshModel(vertices, indices, uv0 = uvs),
            name = "fire_flipbook_cell_$k",
        )
    }
}

/**
 * Volumetric 3D fluid-simulated fire rig:
 * - Native Y-axis viewer-facing LookAtComponent billboard root (zero edge-on card collapse)
 * - Deterministic DrawOrderGroup layering:
 *     order 4: baseGlow (ADD)
 *     order 3: backFlame (TRANSPARENT, mirrored X, +16 frame phase offset, z = -0.055)
 *     order 2: mainFlame (TRANSPARENT, z = 0, subtle breathing)
 *     order 1: coreFlame (ADD, z = +0.042, rapid ~11 Hz plasma throb) + 10 rising 3D embers
 * - Zero per-frame allocations; ModelComponent.mesh swaps only when 25fps frame index advances.
 */
@MainThread
internal class LivingFlameRig(
    parent: Entity,
    name: String,
    private val shared: FlameSharedResources,
    offset: Vector3,
    scale: Float,
    private val seed: Float,
) {
    private val root: Node = parent.child(name, offset)
    private val seedOffset = ((seed * FlameSharedResources.FRAME_COUNT).toInt() and 31)
    private val backModel: ModelComponent
    private val mainModel: ModelComponent
    private val mainPose: TransformComponent
    private val coreModel: ModelComponent
    private val coreOpacity: OpacityControllerComponent
    private val glowPose: TransformComponent
    private val glowOpacity: OpacityControllerComponent
    private val emberPoses: Array<TransformComponent>
    private val emberOpacities: Array<OpacityControllerComponent>
    private var lastMainIdx = -1
    private var lastBackIdx = -1
    private var destroyed = false

    init {
        root.scale(uniform(scale))

        val billboard = root.entity.child("${name}_billboard")
        billboard.entity.components.set(
            LookAtComponent().apply {
                setViewerAsTarget()
                alignLocalUpToWorldUp = true
                lookAtForwardDirection = LookAtForwardDirection.POSITIVE_Z
            },
        )
        val group = DrawOrderGroup.create()

        // Order 4 (backmost): pulsing warm radial base firelight bloom.
        val glowEntity = ModelEntity(shared.quadMesh, shared.glowMat).apply {
            setName("${name}_glow")
        }
        glowPose = checkNotNull(glowEntity.components[TransformComponent::class.java])
        glowPose.setPosition(Vector3(0f, 0.24f, -0.02f))
        glowOpacity = OpacityControllerComponent(0.42f)
        glowEntity.components.set(glowOpacity)
        glowEntity.components.set(DrawOrderGroupComponent(group, 4))
        billboard.entity.addChild(glowEntity)

        // Order 3: stereoscopic back flame layer (mirrored X, +16 frame phase offset).
        val backEntity = ModelEntity(shared.frameMeshes[0], shared.bodyMat).apply {
            setName("${name}_back")
        }
        checkNotNull(backEntity.components[TransformComponent::class.java]).apply {
            setPosition(Vector3(0f, 0f, -0.055f))
            setScaleVector(Vector3(-0.90f, 0.94f, 1.0f))
        }
        backEntity.components.set(OpacityControllerComponent(0.70f))
        backEntity.components.set(DrawOrderGroupComponent(group, 3))
        backModel = checkNotNull(backEntity.components[ModelComponent::class.java])
        billboard.entity.addChild(backEntity)

        // Order 2: primary fluid-simulated blackbody fire body.
        val mainEntity = ModelEntity(shared.frameMeshes[0], shared.bodyMat).apply {
            setName("${name}_main")
        }
        mainPose = checkNotNull(mainEntity.components[TransformComponent::class.java])
        mainEntity.components.set(DrawOrderGroupComponent(group, 2))
        mainModel = checkNotNull(mainEntity.components[ModelComponent::class.java])
        billboard.entity.addChild(mainEntity)

        // Order 1 (front): additive incandescent plasma core + bloom.
        val coreEntity = ModelEntity(shared.frameMeshes[0], shared.coreMat).apply {
            setName("${name}_core")
        }
        checkNotNull(coreEntity.components[TransformComponent::class.java]).apply {
            setPosition(Vector3(0f, 0f, 0.042f))
            setScaleVector(Vector3(1.02f, 1.02f, 1.0f))
        }
        coreOpacity = OpacityControllerComponent(0.30f)
        coreEntity.components.set(coreOpacity)
        coreEntity.components.set(DrawOrderGroupComponent(group, 1))
        coreModel = checkNotNull(coreEntity.components[ModelComponent::class.java])
        billboard.entity.addChild(coreEntity)

        // Order 1: 10 rising 3D incandescent ember sparks drifting above the fluid flame.
        val emberList = arrayOfNulls<TransformComponent>(FlameSharedResources.EMBER_COUNT)
        val emberOpList = arrayOfNulls<OpacityControllerComponent>(FlameSharedResources.EMBER_COUNT)
        for (i in 0 until FlameSharedResources.EMBER_COUNT) {
            val mat = if (i % 2 == 0) shared.emberMatGold else shared.emberMatOrange
            val entity = ModelEntity(shared.quadMesh, mat).apply {
                setName("${name}_ember_$i")
            }
            val pose = checkNotNull(entity.components[TransformComponent::class.java])
            val op = OpacityControllerComponent(0.9f)
            entity.components.set(op)
            entity.components.set(DrawOrderGroupComponent(group, 1))
            billboard.entity.addChild(entity)
            emberList[i] = pose
            emberOpList[i] = op
        }
        emberPoses = Array(FlameSharedResources.EMBER_COUNT) { checkNotNull(emberList[it]) }
        emberOpacities = Array(FlameSharedResources.EMBER_COUNT) { checkNotNull(emberOpList[it]) }

        frame(0f)
    }

    private fun lutIndex(turns: Float, count: Int): Int =
        ((turns - kotlin.math.floor(turns)) * count).toInt().coerceIn(0, count - 1)

    fun frame(time: Float) {
        if (destroyed) return
        val frameStep = (time * FlameSharedResources.FPS).toInt()
        val mainIdx = (seedOffset + frameStep) and 31
        val backIdx = (mainIdx + 16) and 31
        if (mainIdx != lastMainIdx) {
            val mesh = shared.frameMeshes[mainIdx]
            mainModel.mesh = mesh
            coreModel.mesh = mesh
            lastMainIdx = mainIdx
        }
        if (backIdx != lastBackIdx) {
            backModel.mesh = shared.frameMeshes[backIdx]
            lastBackIdx = backIdx
        }

        // Subtle organic breathing on primary ribbon + rapid ~11 Hz throb on additive core.
        val breathIdx = lutIndex(seed * 0.47f + time * 1.35f, shared.breathScales.size)
        mainPose.setScaleVector(shared.breathScales[breathIdx])

        val coreThrob = shared.shimmer[lutIndex(seed * 0.83f + time * 3.65f, shared.shimmer.size)]
        coreOpacity.opacity = 0.22f + 0.16f * coreThrob

        val glowIdx = lutIndex(seed + time * 1.75f, shared.glowScales.size)
        glowPose.setScaleVector(shared.glowScales[glowIdx])
        glowOpacity.opacity = 0.34f + 0.22f * shared.shimmer[glowIdx % shared.shimmer.size]

        val paths = shared.emberPaths
        val eScales = shared.emberScales
        for (i in emberPoses.indices) {
            val u = (seed * 0.43f + i * 0.10f + time * (0.70f + 0.09f * (i % 4))) % 1f
            val frac = if (u < 0f) u + 1f else u
            val pIdx = (frac * (paths[i].size - 1)).toInt()
            val sIdx = (frac * (eScales.size - 1)).toInt()
            emberPoses[i].setPosition(paths[i][pIdx])
            emberPoses[i].setScaleVector(eScales[sIdx])
            val twinkle = shared.shimmer[lutIndex(seed + time * 2.9f + i * 0.27f, shared.shimmer.size)]
            emberOpacities[i].opacity = (0.78f + 0.22f * twinkle) * (1f - frac * frac)
        }
    }

    fun destroy() {
        if (destroyed) return
        destroyed = true
        runCatching { if (root.entity.valid) root.entity.destroy() }
    }
}
