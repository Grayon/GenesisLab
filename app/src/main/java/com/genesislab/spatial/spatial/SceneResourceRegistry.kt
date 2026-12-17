package com.genesislab.spatial.spatial

import android.util.Log
import androidx.annotation.MainThread
import com.pico.spatial.core.ecs.AccessibilityComponent
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.HoverEffectComponent
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.Resource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

internal const val AQUA = 0x58F5ED
internal const val GOLD = 0xFFD363
internal const val ICE = 0xE6FFFF
internal const val VIOLET = 0xB4A0FF
internal const val TAU = 6.2831855f
internal val ORIGIN = Vector3(0f, 0f, 0f)
internal fun uniform(n: Float) = Vector3(n, n, n)

internal enum class Geometry { BALL, RING, JEWEL, BOX, DOME }

/** All poses are absolute in the parent's space. Cache the mounted component for the frame loop. */
@MainThread
internal class Node(val entity: Entity) {
    private val transform = checkNotNull(entity.components[TransformComponent::class.java])
    var position = ORIGIN
        private set

    fun place(p: Vector3) {
        position = p
        transform.setPosition(p)
    }

    fun scale(v: Vector3) { transform.setScaleVector(v) }
    fun rotate(angles: EulerAngles) { transform.setEulerAngles(angles) }
    fun show(visible: Boolean) {
        if (entity.selfEnabled != visible) entity.enabled = visible
    }
}

@MainThread
internal fun Entity.child(name: String, position: Vector3 = ORIGIN, body: Entity = Entity()): Node {
    body.setName(name)
    val node = Node(body)
    node.place(position)
    addChild(body)
    return node
}

/** Owns native resources, never imported GLB internals or the SDK's attachment panel resources. */
@MainThread
internal class SceneResourceRegistry {
    private val meshes = mutableMapOf<Geometry, MeshResource>()
    private val materials = mutableMapOf<Int, UnlitMaterial>()
    private val shapes = mutableMapOf<Float, ShapeResource>()
    private val physics = mutableMapOf<Unit, PhysicsMaterialResource>()
    private var generation = 0L
    private var closed = false

    // 6.3.4 promotes in place. Do this before the first component can take local ownership.
    private inline fun <K, R : Resource> MutableMap<K, R>.global(key: K, create: () -> R): R {
        check(!closed)
        this[key]?.let { if (it.valid) return it }
        val resource = create()
        try {
            resource.toGlobal()
            check(resource.valid) { "Invalid scene resource for $key" }
        } catch (error: Exception) {
            release(resource)
            throw error
        }
        this[key] = resource
        return resource
    }

    private fun release(resource: Resource) {
        try {
            if (resource.valid) resource.close()
        } catch (error: Exception) {
            Log.w("GenesisScene", "Resource close failed", error)
        }
    }

    @MainThread
    fun model(
        parent: Entity, name: String, geometry: Geometry, rgb: Int, size: Float,
        position: Vector3 = ORIGIN, translucent: Boolean = false,
    ): Node {
        val mesh = meshes.global(geometry) {
            when (geometry) {
                Geometry.BALL -> MeshResource.createSphere(1f)
                Geometry.RING -> ringMesh()
                Geometry.JEWEL -> jewelMesh()
                Geometry.BOX -> MeshResource.createBox(uniform(1f))
                Geometry.DOME -> MeshResource.createSphere(2.3f)
            }
        }
        val dome = geometry == Geometry.DOME
        val key = rgb or (if (dome) 0x2000000 else if (translucent) 0x1000000 else 0)
        val mat = materials.global(key) {
            UnlitMaterial.create().apply {
                setBaseColor(if (dome) Color4(0.008f, 0.025f, 0.16f, 1f) else linear(rgb))
                if (dome) setCullingMode(MaterialCullingMode.FRONT)
                if (dome || translucent) setBlendingMode(BlendingMode.TRANSPARENT)
            }
        }
        return parent.child(name, position, ModelEntity(mesh, mat)).apply { scale(uniform(size)) }
    }

    @MainThread
    fun hitTarget(node: Node, radius: Float, label: String, hover: Boolean = true) {
        val pm = physics.global(Unit) { PhysicsMaterialResource() }
        val shape = shapes.global(radius) { ShapeResource.createSphere(radius) }
        node.entity.components.apply {
            set(CollisionComponent(collisionShape = listOf(shape), physicsMaterial = pm))
            set(InteractableComponent())
            if (hover) set(HoverEffectComponent())
            set(AccessibilityComponent(label, "").apply { isAccessibilityElement = true })
        }
    }

    /** A null result leaves the caller's already mounted, native fallback in place. */
    @MainThread
    suspend fun loadGlbSafe(assetPath: String): Entity? {
        if (closed) return null
        val ticket = generation
        val model = try {
            Entity.loadSuspend("asset://models/$assetPath")
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Exception) {
            Log.w("GenesisScene", "Keeping native fallback for $assetPath", failure)
            return null
        }
        if (ticket != generation || closed || !currentCoroutineContext().isActive) {
            model.destroy()
            return null
        }
        return model
    }

    @MainThread
    fun closeAll() {
        if (closed) return
        closed = true
        generation++
        materials.values.forEach(::release)
        meshes.values.forEach(::release)
        shapes.values.forEach(::release)
        physics.values.forEach(::release)
        physics.clear()
        materials.clear()
        meshes.clear()
        shapes.clear()
    }

    private fun linear(rgb: Int): Color4 {
        fun channel(shift: Int): Float {
            val c = ((rgb shr shift) and 255) / 255f
            return if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
        }
        return Color4(channel(16), channel(8), channel(0), 1f)
    }

    // Unit XZ torus. Explicit section and axis keep tiny halos and metre-scale waves consistent.
    private fun ringMesh(): MeshResource {
        val steps = 48
        val vertices = ArrayList<Vector3>(steps * 4)
        val indices = ArrayList<Int>(steps * 24)
        for (i in 0 until steps) {
            val a = TAU * i / steps
            for (j in 0..3) {
                val b = TAU * j / 4
                val radius = 1f + 0.026f * cos(b)
                vertices.add(Vector3(radius * cos(a), 0.026f * sin(b), radius * sin(a)))
                val p = i * 4 + j
                val q = i * 4 + (j + 1) % 4
                val r = (q + 4) % (steps * 4)
                val s = (p + 4) % (steps * 4)
                indices.addAll(listOf(p, q, r, p, r, s))
            }
        }
        return MeshResource.createWithMeshModel(MeshModel(vertices, indices), name = "halo_mesh")
    }

    private fun jewelMesh(): MeshResource {
        val vertices = listOf(
            Vector3(0f, 1.6f, 0f), Vector3(0f, -1.6f, 0f),
            Vector3(1f, 0f, 0f), Vector3(0f, 0f, -1f), Vector3(-1f, 0f, 0f), Vector3(0f, 0f, 1f),
        )
        val faces = listOf(0,2,3, 0,3,4, 0,4,5, 0,5,2, 1,3,2, 1,4,3, 1,5,4, 1,2,5)
        return MeshResource.createWithMeshModel(MeshModel(vertices, faces), name = "spark_mesh")
    }
}
