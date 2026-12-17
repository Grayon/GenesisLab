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
import kotlin.math.pow

internal enum class RoomPhenomenon {
    RAIN, SNOW, STORM, RAINBOW, SUNBURST, STAR_TEASE,
}

/** Room weather uses stage metres. Only the rainbow follows the desk's pose and scale. */
@MainThread
internal class RoomWeatherEffects(root: Entity, desk: Entity) {
    private companion object {
        const val EYE_Y = 1.55f
        const val CENTER_Z = -1.25f
        const val CIRCLE = 6.2831855f
        const val HANDOVER = 0.18f
        const val TILT = 22f
        const val FLAKES = 48
        const val STARS = 42
        const val GLINTS = 16

        fun smooth(t: Float): Float {
            val u = t.coerceIn(0f, 1f)
            return u * u * (3f - 2f * u)
        }

        fun index(turns: Float, count: Int): Int =
            ((turns - kotlin.math.floor(turns)) * count).toInt().coerceIn(0, count - 1)

        fun size(s: Float) = Vector3(s, s, s)
        fun phase(i: Int) = (i * 0.618034f + 0.17f) % 1f
    }

    @MainThread
    private class Part(val entity: Entity) {
        val pose = checkNotNull(entity.components[TransformComponent::class.java])
        private val fade = OpacityControllerComponent(1f)
        var alpha = 1f
            set(value) {
                if (field != value) {
                    fade.opacity = value
                    field = value
                }
            }

        init { entity.components.set(fade) }
    }

    /** Fade across the wrap seam and thin out particles in the standing eye-level reading band. */
    @MainThread
    private class Flight(
        val part: Part,
        val offset: Float,
        val speed: Float,
        private val path: Array<Vector3>,
    ) {
        private val light = FloatArray(path.size) { i ->
            val u = i.toFloat() / path.lastIndex
            val p = path[i]
            val clear = smooth((kotlin.math.abs(p.y - EYE_Y) - 0.06f) / 0.30f)
            val side = smooth((kotlin.math.abs(p.x) - 0.50f) / 0.68f)
            smooth(minOf(u, 1f - u) * 12f) * (0.28f + 0.72f * maxOf(clear, side))
        }

        fun draw(time: Float) {
            val i = index(offset + time * speed, path.size)
            part.pose.setPosition(path[i])
            part.alpha = light[i]
        }
    }

    private class Cue(
        val layer: Part,
        val duration: Float,
        val attack: Float,
        val release: Float,
        val peak: Float,
    )

    /** One visible layer per channel. A newer request may replace a pending handover. */
    @MainThread
    private inner class Channel {
        private var active: Cue? = null
        private var pending: Cue? = null
        private var age = 0f
        private var initial = 0f
        private var remaining = 0f
        private var transition = 0f
        val idle get() = active == null
        val inRoom get() = active != null && active !== rainbow

        fun play(cue: Cue) {
            val old = active
            if (old === cue) {
                // Extend an ongoing effect without snapping its brightness or rewinding motion.
                pending = null
                initial = cue.layer.alpha
                age = 0f
            } else if (old == null || old.layer.alpha == 0f) {
                begin(cue)
            } else {
                if (pending == null) {
                    initial = old.layer.alpha
                    transition = minOf(HANDOVER, old.duration - age)
                    remaining = transition
                }
                pending = cue
            }
        }

        private fun begin(cue: Cue) {
            stop()
            active = cue
            age = 0f
            initial = 0f
            cue.layer.alpha = 0f
            if (cue === rainbow) {
                rainbowStep = 0
                rainbowRoot.scale(rainbowSizes[0])
            }
            if (cue === rain || cue === storm) {
                val slanted = cue === storm
                windRoot.enabled = slanted
                val rotation = if (slanted) tilted else upright
                for (i in drops.indices) drops[i].part.pose.setQuaternion(rotation)
            }
            cue.layer.entity.enabled = true
        }

        fun advance(dt: Float, time: Float) {
            var cue = active ?: return
            var step = dt
            val next = pending
            if (next != null) {
                remaining -= step
                if (remaining > 0f) {
                    cue.layer.alpha = initial * smooth(remaining / transition)
                    animate(cue, time)
                    return
                }
                step = -remaining
                begin(next)
                cue = next
            }
            age += step
            if (age >= cue.duration) {
                stop()
                return
            }
            val rise = smooth(age / cue.attack)
            val fall = smooth((cue.duration - age) / cue.release)
            cue.layer.alpha = (initial + (cue.peak - initial) * rise) * fall
            animate(cue, time)
        }

        fun stop() {
            active?.layer?.entity?.enabled = false
            active = null
            pending = null
        }
    }

    private val upright = EulerAngles(0f, 0f, 0f).toQuat()
    private val tilted = EulerAngles(0f, 0f, TILT).toQuat()
    private val spin = Array(512) { i ->
        val u = i / 512f
        EulerAngles(18f, 360f * u, 24f * kotlin.math.sin(CIRCLE * u)).toQuat()
    }
    private val orbit = Array(2048) { i -> EulerAngles(0f, -360f * i / 2048, 0f).toQuat() }
    // Suppress the near side of the orbit where a ribbon could sweep across the user's eyes.
    private val windLight = FloatArray(orbit.size) { i ->
        smooth((kotlin.math.cos(CIRCLE * i / orbit.size) + 0.72f) / 0.58f)
    }
    private val gleam = FloatArray(256) { i ->
        val wave = 0.5f - 0.5f * kotlin.math.cos(CIRCLE * i / 256)
        wave * wave
    }
    private val starSizes = Array(gleam.size) { i -> size(0.012f + 0.021f * gleam[i]) }
    private val rainbowSizes = samples(129) { size(0.94f + 0.06f * it) }
    private var rainbowStep = 0
    private val glintSizes = Array(gleam.size) { i -> size(0.005f + 0.004f * gleam[i]) }
    private val glintPaths = Array(GLINTS) { i ->
        val angle = CIRCLE * 0.5f * (0.12f + 0.76f * (i + 0.5f) / GLINTS)
        val radius = 0.231f + 0.048f * (i * 7 % GLINTS) / (GLINTS - 1)
        // Only glints beyond the outer edge can sit behind the opaque world_rainbow.
        val depth = 0.007f + 0.015f * phase(i)
        val z = if (radius >= 0.275f) -depth else depth
        Array(128) { n ->
            val t = CIRCLE * n / 128
            val a = angle + 0.014f * kotlin.math.cos(t)
            val r = radius + 0.003f * kotlin.math.sin(t)
            Vector3(r * kotlin.math.cos(a), r * kotlin.math.sin(a), z)
        }
    }
    private val raySizes = Array(129) { i ->
        val t = i / 128f
        Vector3(0.35f + 0.65f * t, 0.12f + 0.88f * t, 1f)
    }

    private val resources = ArrayList<Resource>(28)
    private val weatherRoot = Part(Entity())
    private val rainbowRoot = desk.child("diorama_rainbow", Vector3(0f, 0.029f, -0.059f))
    private var targetAlpha = 1f
    private val precipitation = Channel()
    private val sky = Channel()
    private val rain: Cue
    private val snow: Cue
    private val storm: Cue
    private val rainbow: Cue
    private val sun: Cue
    private val stars: Cue
    private val drops: Array<Flight>
    private val squall: Array<Flight>
    private val flakes: Array<Flight>
    private val windRoot: Entity
    private val ribbons: Array<Part>
    private val glints: Array<Part>
    private val rays: Array<Part>
    private val dust: Array<Flight>
    private val points: Array<Part>
    private var closed = false

    // Stage-space +Z at subtitle height. Drops reach -0.56 m, flakes -0.578 m and
    // sun dust -0.772 m before their mesh radii. The desk already covers the rainbow.
    val captionFrontZ: Float
        get() = when {
            !precipitation.idle -> -0.55f
            sky.inRoom -> -0.76f
            else -> Float.NEGATIVE_INFINITY
        }

    init {
        try {
            weatherRoot.entity.setName("weather_root")
            weatherRoot.entity.enabled = false
            rainbowRoot.show(false)
            val wet = layer("weather_precipitation")
            rain = Cue(wet, 3.6f, 0.35f, 0.8f, 0.48f)
            storm = Cue(wet, 3.8f, 0.27f, 0.86f, 0.62f)
            snow = Cue(layer("weather_frost"), 4.2f, 0.62f, 1.05f, 0.92f)
            rainbow = Cue(Part(rainbowRoot.entity), 4.9f, 0.65f, 1.05f, 0.95f)
            sun = Cue(layer("weather_dawn"), 3.4f, 0.74f, 0.95f, 0.85f)
            stars = Cue(layer("weather_constellation"), 2.6f, 0.55f, 0.85f, 0.95f)

            val streak = own(MeshResource.createBox(Vector3(0.0023f, 0.078f, 0.0023f)))
            val aqua = material(0.40f, 0.89f, 1f)
            val ice = srgb(0xCCF2FF)
            val white = srgb(0xFFFFFF)
            val gold = material(1f, 0.69f, 0.21f)
            val crystal = bipyramid("weather_crystal", Vector3(0f, 1.35f, 0f), Vector3(0f, -1.35f, 0f),
                listOf(Vector3(1f, 0f, 0f), Vector3(0f, 0f, -1f), Vector3(-1f, 0f, 0f), Vector3(0f, 0f, 1f)))

            drops = Array(32) { i ->
                val part = model(wet, "weather_rain_$i", streak, aqua)
                part.pose.setScaleVector(Vector3(1f, 0.76f + 0.09f * (i % 6), 1f))
                rainPath(part, i, false)
            }
            squall = Array(drops.size) { i -> rainPath(drops[i].part, i, true) }
            windRoot = attach(wet.entity, "weather_wind_layer")
            ribbons = buildWind()
            flakes = Array(FLAKES) { i ->
                val part = model(snow.layer, "weather_snow_$i", crystal, if (i % 2 == 0) ice else white)
                part.pose.setScaleVector(size(1.25f * (0.0055f + 0.0011f * (i % 5))))
                snowPath(part, i)
            }
            val starMesh = starMesh()
            glints = buildRainbow(starMesh)
            rays = buildRays()
            dust = Array(16) { i ->
                val part = model(sun.layer, "weather_sun_dust_$i", crystal, gold)
                part.pose.setScaleVector(size(0.0023f + 0.0006f * (i % 5)))
                dustPath(part, i)
            }
            points = buildStars(starMesh)
            check(root.addChild(weatherRoot.entity))
        } catch (failure: Throwable) {
            close()
            throw failure
        }
    }

    fun setFinale(expanded: Boolean) {
        if (closed) return
        targetAlpha = if (expanded) 0.45f else 1f
        if (precipitation.idle && sky.idle) weatherRoot.alpha = targetAlpha
    }

    fun trigger(phenomenon: RoomPhenomenon) {
        if (closed) return
        when (phenomenon) {
            RoomPhenomenon.RAIN -> precipitation.play(rain)
            RoomPhenomenon.SNOW -> precipitation.play(snow)
            RoomPhenomenon.STORM -> precipitation.play(storm)
            RoomPhenomenon.RAINBOW -> sky.play(rainbow)
            RoomPhenomenon.SUNBURST -> sky.play(sun)
            RoomPhenomenon.STAR_TEASE -> sky.play(stars)
        }
        if (phenomenon != RoomPhenomenon.RAINBOW && !weatherRoot.entity.selfEnabled) {
            weatherRoot.entity.enabled = true
        }
    }

    /** ECS seconds. Local age controls visibility, continuous scene time drives the baked loops. */
    fun frame(dt: Float, time: Float) {
        if (closed || (precipitation.idle && sky.idle)) return
        if (dt <= 0f || !dt.isFinite() || !time.isFinite()) return
        // Let both cue envelopes finish naturally under the expanding star field.
        weatherRoot.alpha += (targetAlpha - weatherRoot.alpha).coerceIn(-dt * 1.5f, dt * 1.5f)
        precipitation.advance(dt, time)
        sky.advance(dt, time)
        if (precipitation.idle && sky.idle) weatherRoot.entity.enabled = false
    }

    fun reset() {
        if (closed) return
        precipitation.stop()
        sky.stop()
        weatherRoot.entity.enabled = false
        setFinale(false)
    }

    fun close() {
        if (closed) return
        closed = true
        runCatching { if (rainbowRoot.entity.valid) rainbowRoot.entity.destroy() }
        runCatching { if (weatherRoot.entity.valid) weatherRoot.entity.destroy() }
        for (i in resources.lastIndex downTo 0) {
            val resource = resources[i]
            runCatching { if (resource.valid) resource.close() }
        }
        resources.clear()
    }

    private fun animate(cue: Cue, time: Float) {
        when (cue) {
            rain, storm -> {
                val paths = if (cue === rain) drops else squall
                for (i in paths.indices) paths[i].draw(time)
                if (cue === storm) {
                    for (i in ribbons.indices) {
                        val j = index(i * 0.1f + time * (0.42f + 0.047f * (i % 5)), orbit.size)
                        ribbons[i].pose.setQuaternion(orbit[j])
                        ribbons[i].alpha = windLight[j] * (0.34f + 0.09f * (i % 3))
                    }
                }
            }
            snow -> {
                for (i in flakes.indices) {
                    val flake = flakes[i]
                    flake.draw(time)
                    val j = index(flake.offset + time * (0.18f + 0.032f * (i % 5)), spin.size)
                    flake.part.pose.setQuaternion(spin[j])
                }
            }
            sun -> {
                val growth = (sun.layer.alpha / sun.peak * raySizes.lastIndex).toInt()
                for (i in rays.indices) {
                    val j = index(i * 0.37f + time * 0.32f, gleam.size)
                    rays[i].pose.setScaleVector(raySizes[growth])
                    rays[i].alpha = 0.095f + 0.095f * gleam[j]
                }
                for (i in dust.indices) dust[i].draw(time)
            }
            stars -> {
                for (i in points.indices) {
                    val j = index(i * 0.381966f + time * (0.57f + 0.088f * (i % 7)), gleam.size)
                    points[i].pose.setScaleVector(starSizes[j])
                    points[i].alpha = 0.23f + 0.77f * gleam[j]
                }
            }
            rainbow -> {
                // Grow once about the waterline. Never shrink on release or rewind on retrigger.
                val step = (rainbow.layer.alpha / rainbow.peak * rainbowSizes.lastIndex).toInt()
                if (step > rainbowStep) {
                    rainbowStep = step
                    rainbowRoot.scale(rainbowSizes[step])
                }
                for (i in glints.indices) {
                    val path = glintPaths[i]
                    val offset = phase(i)
                    val j = index(offset + time * (0.72f + 0.09f * (i % 5)), gleam.size)
                    val n = index(offset + time * (0.21f + 0.03f * (i % 4)), path.size)
                    val glint = glints[i]
                    glint.pose.setPosition(path[n])
                    glint.pose.setScaleVector(glintSizes[j])
                    glint.alpha = 0.20f + 0.80f * gleam[j]
                }
            }
        }
    }

    private fun rainPath(part: Part, i: Int, slanted: Boolean): Flight {
        val drift = if (slanted) 1.8f * kotlin.math.tan(TILT * CIRCLE / 360f) else 0f
        val x = (2f * (i * 13 % 32) / 31f - 1f) * (1.29f - drift * 0.5f)
        val z = -2.19f + 1.63f * (i * 7 % 32) / 31f
        val speed = (0.64f + 0.037f * (i % 7)) * (if (slanted) 1.7f else 1f)
        return Flight(part, phase(i), speed, Array(321) { n ->
            val u = n / 320f
            Vector3(x + drift * (u - 0.5f), 2.55f - 1.8f * u, z)
        })
    }

    private fun snowPath(part: Part, i: Int): Flight {
        val x = -1.19f + 2.38f * (i * 11 % FLAKES) / (FLAKES - 1)
        val z = -2.14f + 1.51f * (i * 5 % FLAKES) / (FLAKES - 1)
        return Flight(part, phase(i), 0.135f + 0.012f * (i % 6), Array(513) { n ->
            val u = n / 512f
            val angle = i * 2.4f + CIRCLE * u * (1.35f + 0.22f * (i % 4))
            Vector3(x + 0.098f * kotlin.math.sin(angle), 2.55f - 1.8f * u,
                z + 0.052f * kotlin.math.cos(angle * 0.73f))
        })
    }

    private fun dustPath(part: Part, i: Int): Flight {
        val x = -1.06f + 2.12f * (i * 7 % 16) / 15f
        val z = -1.97f + 1.14f * (i * 3 % 16) / 15f
        return Flight(part, phase(i), 0.16f + 0.013f * (i % 5), Array(193) { n ->
            val u = n / 192f
            val a = CIRCLE * u + i * 1.8f
            Vector3(x + 0.083f * kotlin.math.sin(a), 1.38f + 0.98f * u,
                z + 0.058f * kotlin.math.cos(a))
        })
    }

    /** A swept, twisting strip on a unit cylinder. Spin its pivot around the room's Y axis. */
    private fun buildWind(): Array<Part> {
        val vertices = ArrayList<Vector3>()
        val indices = ArrayList<Int>()
        for (i in 0..24) {
            val u = i / 24f
            val angle = (u - 0.5f) * 0.86f
            val y = 0.084f * (u - 0.5f) + 0.026f * kotlin.math.sin(CIRCLE * u)
            val width = 0.0005f + 0.012f * kotlin.math.sin(CIRCLE * 0.5f * u)
            val x = kotlin.math.sin(angle)
            val z = -kotlin.math.cos(angle)
            val j = vertices.size
            vertices.add(Vector3(x, y - width, z))
            vertices.add(Vector3(x, y + width, z))
            if (i > 0) indices.addAll(listOf(j - 2, j, j + 1, j - 2, j + 1, j - 1))
        }
        val mesh = mesh("weather_wind_mesh", vertices, indices)
        val cyan = material(0.12f, 0.72f, 1f)
        val indigo = material(0.28f, 0.35f, 1f)
        cyan.setCullingMode(MaterialCullingMode.NONE)
        indigo.setCullingMode(MaterialCullingMode.NONE)
        return Array(10) { i ->
            val body = ModelEntity(mesh, if (i % 2 == 0) cyan else indigo)
            val part = Part(attach(windRoot, "weather_wind_$i", body))
            val r = 1.35f + 0.50f * (i * 7 % 10) / 9f
            // Five low and five high lanes leave a gap through the middle of the UI.
            val y = if (i % 2 == 0) EYE_Y - 0.36f - 0.10f * (i / 2)
                else EYE_Y + 0.38f + 0.115f * (i / 2)
            part.pose.setPosition(Vector3(0f, y, CENTER_Z))
            part.pose.setScaleVector(Vector3(r, 0.65f + 0.16f * (i % 4), r))
            part
        }
    }

    /** Desk-local extrusion. Both faces clear world_rainbow.glb's ±2.8 mm even at 94% scale. */
    private fun rainbowBand(name: String, outer: Float, inner: Float): MeshResource {
        val segments = 40
        val halfDepth = 0.004f
        val vertices = ArrayList<Vector3>((segments + 1) * 4)
        val indices = ArrayList<Int>(segments * 24 + 12)
        for (i in 0..segments) {
            val angle = CIRCLE * 0.5f * i / segments
            val x = kotlin.math.cos(angle)
            val y = if (i == 0 || i == segments) 0f else kotlin.math.sin(angle)
            val base = vertices.size
            vertices.add(Vector3(x * outer, y * outer, -halfDepth))
            vertices.add(Vector3(x * outer, y * outer, halfDepth))
            vertices.add(Vector3(x * inner, y * inner, halfDepth))
            vertices.add(Vector3(x * inner, y * inner, -halfDepth))
            if (i == 0) continue
            for (j in 0..3) {
                val a = base + j
                val b = base + (j + 1) % 4
                indices.addAll(listOf(a - 4, a, b, a - 4, b, b - 4))
            }
        }
        val end = segments * 4
        indices.addAll(listOf(0, 1, 2, 0, 2, 3, end, end + 2, end + 1, end, end + 3, end + 2))
        return mesh(name, vertices, indices)
    }

    private fun buildRainbow(starMesh: MeshResource): Array<Part> {
        val colors = intArrayOf(0xFF2B4E, 0xFF8410, 0xFFE824, 0x1FE87A, 0x14C4FF, 0x9A4EFF)
        val group = DrawOrderGroup.create()
        for (i in colors.indices) {
            // Tuck 0.5 mm under the next stripe. Fixed draw order and no depth writes at the seams.
            val outer = 0.272f - i * 0.008f
            val inner = if (i == colors.lastIndex) 0.224f else outer - 0.008f - 0.0005f
            val arch = rainbowBand("weather_arch_mesh_$i", outer, inner)
            val band = attach(rainbow.layer.entity, "weather_rainbow_band_$i", ModelEntity(arch, srgb(colors[i])))
            band.components.set(DrawOrderGroupComponent(group, 2 + colors.lastIndex - i))
        }
        // The glints share the arch envelope but draw over its nearly opaque bands.
        val warmWhite = srgb(0xFFF2BC)
        return Array(GLINTS) { i ->
            val glint = model(rainbow.layer, "weather_rainbow_glint_$i", starMesh, warmWhite)
            glint.entity.components.set(DrawOrderGroupComponent(group, 1))
            glint
        }
    }

    private fun buildRays(): Array<Part> {
        // Origin at the top tip keeps all eight rays pinned to the same source as they unfold.
        val beam = bipyramid("weather_ray_mesh", Vector3(0f, 0f, 0f), Vector3(0f, -0.98f, 0f),
            listOf(Vector3(0.024f, -0.61f, 0f), Vector3(0f, -0.61f, -0.006f),
                Vector3(-0.024f, -0.61f, 0f), Vector3(0f, -0.61f, 0.006f)))
        val honey = material(1f, 0.72f, 0.25f)
        val cream = material(1f, 0.89f, 0.53f)
        val source = Vector3(0f, 2.25f, -1.65f)
        return Array(8) { i ->
            val ray = model(sun.layer, "weather_sun_ray_$i", beam, if (i % 3 == 0) cream else honey)
            val roll = (if (i % 2 == 0) -1f else 1f) * (17f + 18f * (i / 2))
            ray.pose.setPosition(source)
            ray.pose.setQuaternion(EulerAngles(-12f - 6f * (i % 4), 0f, roll).toQuat())
            ray
        }
    }

    private fun starMesh() = bipyramid("weather_star_mesh", Vector3(0f, 0f, 0.22f), Vector3(0f, 0f, -0.22f),
        listOf(Vector3(0.77f, 0f, 0f), Vector3(0.15f, 0.15f, 0f),
            Vector3(0f, 1f, 0f), Vector3(-0.15f, 0.15f, 0f),
            Vector3(-0.77f, 0f, 0f), Vector3(-0.15f, -0.15f, 0f),
            Vector3(0f, -1f, 0f), Vector3(0.15f, -0.15f, 0f)))

    private fun buildStars(starMesh: MeshResource): Array<Part> {
        val gold = srgb(0xFFD84D)
        val aqua = srgb(0x5CF4FF)
        return Array(STARS) { i ->
            val part = model(stars.layer, "weather_tease_star_$i", starMesh, if (i % 2 == 0) gold else aqua)
            val r = 1.6f + 0.6f * (i * 17 % STARS) / (STARS - 1)
            val azimuth = (i.toFloat() / (STARS - 1) - 0.5f) * 3.90f
            val h = 0.44f + 0.70f * (i * 13 % STARS) / (STARS - 1)
            val horizontal = kotlin.math.sqrt(r * r - h * h)
            val x = horizontal * kotlin.math.sin(azimuth)
            val z = CENTER_Z - horizontal * kotlin.math.cos(azimuth)
            part.pose.setPosition(Vector3(x, EYE_Y + h, z))
            // Face the nominal standing eye instead of presenting edge-on stars at the sides.
            val yaw = kotlin.math.atan2(-x, -z)
            val pitch = kotlin.math.atan2(h, kotlin.math.sqrt(x * x + z * z))
            part.pose.setQuaternion(EulerAngles(pitch * 360f / CIRCLE, yaw * 360f / CIRCLE,
                (i % 5 - 2) * 5f).toQuat())
            part
        }
    }

    private fun bipyramid(name: String, front: Vector3, back: Vector3, rim: List<Vector3>): MeshResource {
        val vertices = arrayListOf(front, back)
        vertices.addAll(rim)
        val indices = ArrayList<Int>(rim.size * 6)
        for (i in rim.indices) {
            val a = 2 + i
            val b = 2 + (i + 1) % rim.size
            indices.addAll(listOf(0, a, b, 1, b, a))
        }
        return mesh(name, vertices, indices)
    }

    private fun mesh(name: String, vertices: List<Vector3>, indices: List<Int>) =
        own(MeshResource.createWithMeshModel(MeshModel(vertices, indices), name = name))

    private fun srgb(rgb: Int): UnlitMaterial {
        fun channel(shift: Int): Float {
            val c = ((rgb shr shift) and 255) / 255f
            return if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
        }
        return material(channel(16), channel(8), channel(0))
    }

    private fun material(r: Float, g: Float, b: Float) =
        own(UnlitMaterial.create(BlendingMode.TRANSPARENT)).apply {
            setBaseColor(Color4(r, g, b, 1f))
            setDepthWrite(false)
        }

    private fun <T : Resource> own(resource: T): T {
        resources.add(resource)
        resource.toGlobal()
        check(resource.valid)
        return resource
    }

    private fun layer(name: String): Part {
        val entity = attach(weatherRoot.entity, name)
        entity.enabled = false
        return Part(entity)
    }

    private fun model(layer: Part, name: String, mesh: MeshResource, material: UnlitMaterial) =
        Part(attach(layer.entity, name, ModelEntity(mesh, material)))

    private fun attach(parent: Entity, name: String, child: Entity = Entity()): Entity {
        if (!parent.addChild(child)) {
            child.destroy()
            error("Could not attach $name")
        }
        child.setName(name)
        return child
    }
}
