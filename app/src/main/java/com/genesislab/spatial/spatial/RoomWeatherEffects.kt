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

internal enum class RoomPhenomenon {
    RAIN, SNOW, STORM, RAINBOW, SUNBURST, STAR_TEASE,
}

/** Room weather uses stage metres. The optical rainbow and frost haze inherit the desk's pose and scale. */
@MainThread
internal class RoomWeatherEffects(root: Entity, desk: Entity) {
    private companion object {
        const val EYE_Y = 1.55f
        const val CENTER_Z = -1.25f
        const val CIRCLE = 6.2831855f
        const val HANDOVER = 0.18f
        const val TILT = 24f
        const val RAIN_DROPS = 140
        const val STORM_DROPS = 220
        const val STORM_CLOUDS = 10
        const val STORM_WINDS = 16
        const val RAIN_SPLASHES = 20
        const val STORM_SPLASHES = 28
        const val SNOW_NEAR = 28
        const val SNOW_MID = 96
        const val SNOW_FAR = 48
        const val FLAKES = SNOW_NEAR + SNOW_MID + SNOW_FAR
        const val FROST_PUFFS = 8
        const val RAINBOW_MIST = 18
        const val SUN_FOG = 20
        const val SUN_RAYS = 16
        const val SUN_DUST = 40
        const val STARS = 56
        const val METEORS = 3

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

    /** Fade across the wrap seam and optionally soften (never erase!) the eye-level reading band. */
    @MainThread
    private class Flight(
        val part: Part,
        val offset: Float,
        val speed: Float,
        private val path: Array<Vector3>,
        private val activeFraction: Float = 1f,
        eyeBandFade: Boolean = true,
        minEyeLight: Float = 0f,
    ) {
        private val light = FloatArray(path.size) { i ->
            val u = i.toFloat() / path.lastIndex
            val seam = smooth(minOf(u, 1f - u) * 10f)
            if (!eyeBandFade) seam else {
                val p = path[i]
                val clear = smooth((kotlin.math.abs(p.y - EYE_Y) - 0.05f) / 0.28f)
                val side = smooth((kotlin.math.abs(p.x) - 0.46f) / 0.62f)
                seam * maxOf(minEyeLight, maxOf(clear, side))
            }
        }

        fun draw(time: Float, brightness: Float = 1f) {
            val turns = offset + time * speed
            val progress = (turns - kotlin.math.floor(turns)) / activeFraction
            if (progress >= 1f) {
                part.alpha = 0f
                return
            }
            val i = (progress * path.size).toInt().coerceAtMost(path.lastIndex)
            part.pose.setPosition(path[i])
            part.alpha = light[i] * brightness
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
            if (cue === snow) {
                frost.alpha = 0f
                frost.entity.enabled = true
            }
            if (cue === rain || cue === storm) {
                val slanted = cue === storm
                rainDome.entity.enabled = !slanted
                stormDome.entity.enabled = slanted
                stormCloudRoot.enabled = slanted
                windRoot.enabled = slanted
                val rotation = if (slanted) tilted else upright
                val activeDrops = if (slanted) STORM_DROPS else RAIN_DROPS
                val scales = if (slanted) stormDropScales else rainDropScales
                for (i in drops.indices) {
                    val visible = i < activeDrops
                    val part = drops[i].part
                    part.entity.enabled = visible
                    if (visible) {
                        part.pose.setQuaternion(rotation)
                        part.pose.setScaleVector(scales[i])
                    }
                }
                val activeSplashes = if (slanted) STORM_SPLASHES else RAIN_SPLASHES
                for (i in splashes.indices) splashes[i].entity.enabled = i < activeSplashes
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
                    animate(cue, time, age)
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
            animate(cue, time, age)
        }

        fun stop() {
            if (active === snow) frost.entity.enabled = false
            active?.layer?.entity?.enabled = false
            active = null
            pending = null
        }
    }

    private val upright = EulerAngles(0f, 0f, 0f).toQuat()
    private val tilted = EulerAngles(0f, 0f, TILT).toQuat()
    private val tumble = Array(512) { i ->
        val u = i / 512f
        EulerAngles(14f * kotlin.math.cos(CIRCLE * u), 18f * kotlin.math.sin(CIRCLE * u),
            360f * u).toQuat()
    }
    private val orbit = Array(2048) { i -> EulerAngles(0f, -360f * i / 2048, 0f).toQuat() }
    // Keep storm wind-mist sheets clear of the viewer's immediate face plane.
    private val windLight = FloatArray(orbit.size) { i ->
        smooth((kotlin.math.cos(CIRCLE * i / orbit.size) + 0.68f) / 0.56f)
    }
    private val gleam = FloatArray(256) { i ->
        val wave = 0.5f - 0.5f * kotlin.math.cos(CIRCLE * i / 256)
        wave * wave
    }
    // Subtle astronomical scintillation (12% size shimmer, clear optical core in daylight MR).
    private val starSizes = Array(4) { lane ->
        val base = 0.022f + 0.0055f * lane
        Array(gleam.size) { i -> size(base * (0.91f + 0.18f * gleam[i])) }
    }
    private val rainbowSizes = samples(129) { size(0.95f + 0.05f * it) }
    private var rainbowStep = 0
    private val solarSizes = Array(gleam.size) { size(0.97f + 0.06f * gleam[it]) }
    private val raySizes = Array(129) { i ->
        val t = i / 128f
        Vector3(0.75f + 0.25f * t, 0.35f + 0.65f * t, 1f)
    }
    private val splashSizes = Array(gleam.size) { i ->
        val t = i.toFloat() / (gleam.size - 1)
        val w = 0.024f + 0.036f * smooth(t)
        Vector3(w, 0.014f + 0.018f * kotlin.math.sin(t * CIRCLE * 0.5f), w)
    }
    private val rainDropScales = Array(STORM_DROPS) { i ->
        val w = 0.0085f + 0.0014f * (i % 4)
        val h = 0.19f + 0.024f * (i % 6)
        Vector3(w, h, w)
    }
    private val stormDropScales = Array(STORM_DROPS) { i ->
        val w = 0.0105f + 0.0016f * (i % 4)
        val h = 0.28f + 0.034f * (i % 7)
        Vector3(w, h, w)
    }
    private val stormCloudPaths = Array(STORM_CLOUDS) { i ->
        val bx = -1.45f + 2.90f * i / (STORM_CLOUDS - 1f)
        val by = 2.08f + 0.14f * (i % 4)
        val bz = -2.22f + 0.92f * (i * 7 % STORM_CLOUDS) / (STORM_CLOUDS - 1f)
        samples(192) { u ->
            val a = CIRCLE * u + i * 1.1f
            Vector3(bx + 0.18f * kotlin.math.sin(a), by + 0.035f * kotlin.math.cos(a), bz)
        }
    }
    private val frostPaths = Array(FROST_PUFFS) { i ->
        val a0 = CIRCLE * i / FROST_PUFFS
        val r0 = 0.245f + 0.032f * (i % 3)
        val y0 = 0.018f + 0.011f * (i % 4)
        samples(256) { u ->
            val a = a0 + CIRCLE * u * (if (i % 2 == 0) 0.35f else -0.30f)
            val r = r0 + 0.012f * kotlin.math.sin(CIRCLE * u * 2f + i)
            Vector3(r * kotlin.math.cos(a), y0 + 0.010f * kotlin.math.sin(CIRCLE * u + i), r * kotlin.math.sin(a))
        }
    }
    private val sunFogPaths = Array(SUN_FOG) { i ->
        val baseX = -1.28f + 2.56f * (i * 7 % SUN_FOG) / (SUN_FOG - 1f)
        val baseY = 1.40f + 0.96f * (i * 5 % SUN_FOG) / (SUN_FOG - 1f)
        val baseZ = -2.14f + 0.76f * (i * 11 % SUN_FOG) / (SUN_FOG - 1f)
        samples(192) { u ->
            val a = CIRCLE * u + i * 1.3f
            Vector3(
                baseX + 0.14f * kotlin.math.sin(a),
                baseY + 0.055f * kotlin.math.cos(a * 0.8f),
                baseZ + 0.045f * kotlin.math.sin(a * 1.2f),
            )
        }
    }

    private val resources = ArrayList<Resource>(52)
    private val weatherRoot = Part(Entity())
    private val rainbowRoot = desk.child("diorama_rainbow", Vector3(0f, 0.029f, -0.059f))
    private val frost = Part(desk.child("diorama_frost", Vector3(0f, 0.029f, 0f)).entity)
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
    private val rainDome: Part
    private val stormDome: Part
    private val stormCloudRoot: Entity
    private val stormClouds: Array<Part>
    private val splashes: Array<Part>
    private val flakes: Array<Flight>
    private val frostPuffs: Array<Part>
    private val windRoot: Entity
    private val mistSheets: Array<Part>
    private val rainbowMist: Array<Flight>
    private val sunMistDome: Part
    private val sunFog: Array<Part>
    private val solarOrb: Part
    private val rays: Array<Part>
    private val dust: Array<Flight>
    private val points: Array<Part>
    private val meteors: Array<Flight>
    private var closed = false

    // Stage-space +Z at subtitle height. Rain reaches -0.64 m, snow -0.72 m, sun dust -0.88 m.
    val captionFrontZ: Float
        get() = when {
            !precipitation.idle -> -0.62f
            sky.inRoom -> -0.84f
            else -> Float.NEGATIVE_INFINITY
        }

    init {
        try {
            weatherRoot.entity.setName("weather_root")
            weatherRoot.entity.enabled = false
            rainbowRoot.show(false)
            frost.entity.enabled = false

            // Register all procedural textures BEFORE dependent materials so reverse close() is safe.
            val bloomTex = own(WeatherTextures.create("weather_bloom_tex", 128, 128, WeatherTextures.bloomPixels(128)))
            val starPsfTex = own(WeatherTextures.create("weather_star_psf_tex", 128, 128, WeatherTextures.starPsfPixels(128)))
            val godRayTex = own(WeatherTextures.create("weather_god_ray_tex", 128, 256, WeatherTextures.godRayPixels(128, 256)))
            val rainbowTex = own(WeatherTextures.create("weather_rainbow_tex", 256, 128, WeatherTextures.rainbowPixels(256, 128)))
            val snowTex = own(WeatherTextures.create("weather_snow_tex", 128, 128, WeatherTextures.snowFlakePixels(128)))
            val rainTex = own(WeatherTextures.create("weather_rain_tex", 64, 256, WeatherTextures.rainStreakPixels(64, 256)))
            val mistTex = own(WeatherTextures.create("weather_mist_tex", 128, 128, WeatherTextures.mistWispPixels(128)))

            val quadMesh = unitQuad("weather_quad_mesh")
            val rainCrossMesh = crossedStreakQuad("weather_rain_streak_mesh")

            val wet = layer("weather_precipitation")
            rain = Cue(wet, 4.6f, 0.28f, 0.85f, 0.94f)
            storm = Cue(wet, 5.4f, 0.22f, 0.95f, 0.98f)
            snow = Cue(layer("weather_frost"), 4.6f, 0.55f, 1.05f, 0.98f)
            rainbow = Cue(Part(rainbowRoot.entity), 5.4f, 0.55f, 1.05f, 1.0f)
            sun = Cue(layer("weather_dawn"), 6.0f, 0.22f, 0.95f, 0.98f)
            stars = Cue(layer("weather_constellation"), 3.0f, 0.58f, 0.92f, 0.96f)

            val skyDomeMesh = own(MeshResource.createSphere(2.35f))
            // Cool rainy overcast dome + darker brooding thunderstorm dome for clear contrast behind rain.
            val rainDomeMat = own(UnlitMaterial.create(BlendingMode.TRANSPARENT)).apply {
                setBaseColor(Color4(0.048f, 0.088f, 0.140f, 1f))
                setCullingMode(MaterialCullingMode.FRONT)
                setDepthWrite(false)
            }
            rainDome = model(wet, "weather_rain_dome", skyDomeMesh, rainDomeMat).apply {
                pose.setPosition(Vector3(0f, EYE_Y, 0f))
                alpha = 0.36f
            }
            val stormDomeMat = own(UnlitMaterial.create(BlendingMode.TRANSPARENT)).apply {
                setBaseColor(Color4(0.018f, 0.032f, 0.062f, 1f))
                setCullingMode(MaterialCullingMode.FRONT)
                setDepthWrite(false)
            }
            stormDome = model(wet, "weather_storm_dome", skyDomeMesh, stormDomeMat).apply {
                pose.setPosition(Vector3(0f, EYE_Y, 0f))
                alpha = 0.58f
                entity.enabled = false
            }

            stormCloudRoot = attach(wet.entity, "weather_storm_clouds")
            val stormCloudMats = arrayOf(
                texturedMaterial(srgb(0x364A62), mistTex, BlendingMode.TRANSPARENT),
                texturedMaterial(srgb(0x28384E), mistTex, BlendingMode.TRANSPARENT),
            )
            stormClouds = Array(STORM_CLOUDS) { i ->
                val body = ModelEntity(quadMesh, stormCloudMats[i % stormCloudMats.size])
                val part = Part(attach(stormCloudRoot, "weather_storm_cloud_$i", body))
                val w = 1.25f + 0.22f * (i % 4)
                val h = 0.48f + 0.09f * (i % 3)
                part.pose.setScaleVector(Vector3(w, h, 1f))
                part.pose.setPosition(stormCloudPaths[i][0])
                part
            }
            stormCloudRoot.enabled = false

            // Dense, bright, unmistakably visible silver-white rain streaks (140 rain / 220 storm).
            val rainMats = arrayOf(
                texturedMaterial(Color4(1f, 1f, 1f, 1f), rainTex, BlendingMode.TRANSPARENT),
                texturedMaterial(srgb(0xE2F2FF), rainTex, BlendingMode.TRANSPARENT),
                texturedMaterial(srgb(0xCBE6FF), rainTex, BlendingMode.TRANSPARENT),
            )
            drops = Array(STORM_DROPS) { i ->
                val part = model(wet, "weather_rain_$i", rainCrossMesh, rainMats[i % rainMats.size])
                part.pose.setScaleVector(rainDropScales[i])
                rainPath(part, i, false)
            }
            squall = Array(drops.size) { i -> rainPath(drops[i].part, i, true) }

            val sprayMat = texturedMaterial(srgb(0xEEF6FF), mistTex, BlendingMode.TRANSPARENT)
            splashes = Array(STORM_SPLASHES) { i ->
                val part = model(wet, "weather_rain_splash_$i", quadMesh, sprayMat)
                val angle = CIRCLE * i / STORM_SPLASHES + 0.27f
                val r = 0.08f + 0.30f * (i * 5 % STORM_SPLASHES) / (STORM_SPLASHES - 1f)
                part.pose.setPosition(Vector3(r * kotlin.math.cos(angle), 1.312f + 0.022f * (i % 3),
                    CENTER_Z + r * kotlin.math.sin(angle)))
                part.pose.setQuaternion(EulerAngles(0f, -angle * 360f / CIRCLE, 0f).toQuat())
                part
            }

            windRoot = attach(wet.entity, "weather_wind_layer")
            mistSheets = buildStormMist(mistTex)

            // Overcast winter atmosphere backdrop + dense 172-particle multi-depth parallax snowfall.
            val winterDomeMesh = skyDomeMesh
            val winterDomeMat = own(UnlitMaterial.create(BlendingMode.TRANSPARENT)).apply {
                setBaseColor(Color4(0.042f, 0.082f, 0.160f, 1f))
                setCullingMode(MaterialCullingMode.FRONT)
                setDepthWrite(false)
            }
            val snowDome = model(snow.layer, "weather_winter_dome", winterDomeMesh, winterDomeMat)
            snowDome.pose.setPosition(Vector3(0f, EYE_Y, 0f))
            snowDome.alpha = 0.40f

            val snowMats = arrayOf(
                texturedMaterial(Color4(1f, 1f, 1f, 1f), snowTex, BlendingMode.TRANSPARENT),
                texturedMaterial(srgb(0xF2F8FF), snowTex, BlendingMode.TRANSPARENT),
                texturedMaterial(srgb(0xE2F0FC), snowTex, BlendingMode.TRANSPARENT),
                texturedMaterial(srgb(0xD2E6F8), snowTex, BlendingMode.TRANSPARENT),
            )
            flakes = Array(FLAKES) { i ->
                val band = when {
                    i < SNOW_NEAR -> 0
                    i < SNOW_NEAR + SNOW_MID -> 1
                    else -> 2
                }
                val matIdx = when (band) {
                    0 -> i % 2
                    1 -> i % 3
                    else -> 2 + (i % 2)
                }
                val part = model(snow.layer, "weather_snow_$i", quadMesh, snowMats[matIdx])
                val diameter = when (band) {
                    0 -> 0.0165f + 0.0014f * (i % 7) // 16.5–25 mm near soft bokeh flakes
                    1 -> 0.0112f + 0.0011f * (i % 7) // 11.2–17.8 mm mid crisp snow clumps
                    else -> 0.0080f + 0.0008f * (i % 6) // 8.0–12.0 mm far parallax flurries
                }
                part.pose.setScaleVector(size(diameter))
                snowPath(part, i, band)
            }
            frostPuffs = buildFrostMist(quadMesh, mistTex)

            // Real optical atmospheric rainbow (primary + faint secondary inverted bow + fine mist).
            buildRainbow(rainbowTex)
            rainbowMist = buildRainbowMist(quadMesh, mistTex)

            // Two-stage Tyndall sunburst: warm morning-mist veil + billowing fog roll in FIRST, then shafts pierce it.
            val source = Vector3(-0.62f, 2.58f, -1.78f)
            val sunDomeMat = own(UnlitMaterial.create(BlendingMode.TRANSPARENT)).apply {
                setBaseColor(Color4(0.055f, 0.044f, 0.032f, 1f))
                setCullingMode(MaterialCullingMode.FRONT)
                setDepthWrite(false)
            }
            sunMistDome = model(sun.layer, "weather_sun_mist_dome", winterDomeMesh, sunDomeMat)
            sunMistDome.pose.setPosition(Vector3(0f, EYE_Y, 0f))
            sunMistDome.alpha = 0f
            sunFog = buildSunFog(quadMesh, mistTex)
            solarOrb = buildSunGlare(source, quadMesh, bloomTex, snowTex)
            rays = buildGodRays(source, godRayTex)
            val dustMats = arrayOf(
                texturedMaterial(srgb(0xFFE896), starPsfTex, BlendingMode.TRANSPARENT),
                texturedMaterial(srgb(0xFFCA4B), starPsfTex, BlendingMode.TRANSPARENT),
            )
            dust = Array(SUN_DUST) { i ->
                val part = model(sun.layer, "weather_sun_dust_$i", quadMesh, dustMats[i % dustMats.size])
                val d = 0.0095f + 0.0018f * (i % 4)
                part.pose.setScaleVector(size(d))
                dustPath(part, i)
            }

            // Real night-sky astronomical starlight pinpoints + delicate hairline meteors.
            val starMats = arrayOf(
                texturedMaterial(srgb(0xA8CEFF), starPsfTex, BlendingMode.TRANSPARENT),
                texturedMaterial(srgb(0xFFF5DE), starPsfTex, BlendingMode.TRANSPARENT),
                texturedMaterial(srgb(0xFFD594), starPsfTex, BlendingMode.TRANSPARENT),
            )
            points = buildStars(quadMesh, starMats)
            meteors = buildMeteors(quadMesh, starMats, rainTex)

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

    /** ECS seconds. Local age controls visibility, continuous scene time drives pre-baked loops. */
    fun frame(dt: Float, time: Float) {
        if (closed || (precipitation.idle && sky.idle)) return
        if (dt <= 0f || !dt.isFinite() || !time.isFinite()) return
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
        runCatching { if (frost.entity.valid) frost.entity.destroy() }
        runCatching { if (rainbowRoot.entity.valid) rainbowRoot.entity.destroy() }
        runCatching { if (weatherRoot.entity.valid) weatherRoot.entity.destroy() }
        // Reverse order ensures all Materials close before their backing TextureResources.
        for (i in resources.lastIndex downTo 0) {
            val resource = resources[i]
            runCatching { if (resource.valid) resource.close() }
        }
        resources.clear()
    }

    private fun animate(cue: Cue, time: Float, age: Float) {
        when (cue) {
            rain, storm -> {
                val isStorm = cue === storm
                val paths = if (isStorm) squall else drops
                val activeDrops = if (isStorm) STORM_DROPS else RAIN_DROPS
                for (i in 0 until activeDrops) {
                    val shimmer = gleam[index(phase(i) + time * 1.9f, gleam.size)]
                    paths[i].draw(time, if (isStorm) 0.80f + 0.20f * shimmer else 0.72f + 0.28f * shimmer)
                }
                val activeSplashes = if (isStorm) STORM_SPLASHES else RAIN_SPLASHES
                val splashPeak = if (isStorm) 0.68f else 0.50f
                for (i in 0 until activeSplashes) {
                    val t = phase(i) + time * (if (isStorm) 2.5f else 1.75f)
                    val j = index(t, splashSizes.size)
                    splashes[i].pose.setScaleVector(splashSizes[j])
                    val frac = j.toFloat() / splashSizes.lastIndex
                    splashes[i].alpha = splashPeak * (1f - frac) * smooth(frac * 5f)
                }
                if (isStorm) {
                    for (i in stormClouds.indices) {
                        val path = stormCloudPaths[i]
                        val idx = index(phase(i) + time * (0.04f + 0.008f * (i % 3)), path.size)
                        stormClouds[i].pose.setPosition(path[idx])
                        stormClouds[i].alpha = 0.50f + 0.18f * gleam[index(phase(i) + time * 0.3f, gleam.size)]
                    }
                    for (i in mistSheets.indices) {
                        val j = index(i * 0.0625f + time * (0.34f + 0.036f * (i % 5)), orbit.size)
                        mistSheets[i].pose.setQuaternion(orbit[j])
                        mistSheets[i].alpha = windLight[j] * (0.36f + 0.14f * (i % 3) / 2f)
                    }
                }
            }
            snow -> {
                for (i in flakes.indices) {
                    val flake = flakes[i]
                    val bright = when {
                        i < SNOW_NEAR -> 0.80f + 0.20f * gleam[index(flake.offset + time * 0.65f, gleam.size)]
                        i < SNOW_NEAR + SNOW_MID -> 0.86f + 0.14f * gleam[index(flake.offset + time * 0.72f, gleam.size)]
                        else -> 0.68f + 0.24f * gleam[index(flake.offset + time * 0.58f, gleam.size)]
                    }
                    flake.draw(time, bright)
                    val j = index(flake.offset + time * (0.14f + 0.025f * (i % 5)), tumble.size)
                    flake.part.pose.setQuaternion(tumble[j])
                }
                frost.alpha = snow.layer.alpha * weatherRoot.alpha
                for (i in frostPuffs.indices) {
                    val path = frostPaths[i]
                    val idx = index(phase(i) + time * (0.045f + 0.008f * (i % 3)), path.size)
                    frostPuffs[i].pose.setPosition(path[idx])
                    frostPuffs[i].alpha = 0.20f + 0.11f * gleam[index(phase(i) + time * 0.35f, gleam.size)]
                }
            }
            sun -> {
                // Stage A (0.0 -> 0.50s, full lead through 0.95s): Atmospheric veil + billowing volumetric fog FIRST.
                val fogEnv = smooth(age / 0.50f) * smooth((cue.duration - age) / 1.15f)
                sunMistDome.alpha = fogEnv * 0.28f
                for (i in sunFog.indices) {
                    val path = sunFogPaths[i]
                    val idx = index(phase(i) + time * (0.028f + 0.006f * (i % 4)), path.size)
                    sunFog[i].pose.setPosition(path[idx])
                    val billow = 0.80f + 0.20f * gleam[index(phase(i) + time * 0.22f, gleam.size)]
                    sunFog[i].alpha = fogEnv * (0.58f + 0.18f * (i % 3) / 2f) * billow
                }
                // Stage B (0.95 -> 5.25s): Golden Tyndall crepuscular shafts pierce through the rolling fog.
                val rayEnv = smooth((age - 0.95f) / 0.85f) * smooth((5.25f - age) / 0.80f)
                val growth = (rayEnv * raySizes.lastIndex).toInt().coerceIn(0, raySizes.lastIndex)
                solarOrb.pose.setScaleVector(solarSizes[index(time * 0.36f, gleam.size)])
                solarOrb.alpha = rayEnv
                for (i in rays.indices) {
                    val drift = gleam[index(phase(i / 2) + time * 0.28f, gleam.size)]
                    rays[i].pose.setScaleVector(raySizes[growth])
                    val peak = if (i % 2 == 0) 0.58f + 0.16f * drift else 0.72f + 0.16f * drift
                    rays[i].alpha = rayEnv * peak
                }
                for (i in dust.indices) {
                    dust[i].draw(time, rayEnv * (0.58f + 0.38f * gleam[index(phase(i) + time * 0.90f, gleam.size)]))
                }
            }
            stars -> {
                for (i in points.indices) {
                    val j = index(i * 0.381966f + time * (0.42f + 0.07f * (i % 7)), gleam.size)
                    points[i].pose.setScaleVector(starSizes[i % starSizes.size][j])
                    points[i].alpha = 0.65f + 0.35f * gleam[j]
                }
                for (i in meteors.indices) meteors[i].draw(time, 0.94f)
            }
            rainbow -> {
                val step = (rainbow.layer.alpha / rainbow.peak * rainbowSizes.lastIndex).toInt()
                if (step > rainbowStep) {
                    rainbowStep = step
                    rainbowRoot.scale(rainbowSizes[step])
                }
                for (i in rainbowMist.indices) {
                    rainbowMist[i].draw(time, 0.14f + 0.12f * gleam[index(phase(i) + time * 0.45f, gleam.size)])
                }
            }
        }
    }

    private fun rainPath(part: Part, i: Int, slanted: Boolean): Flight {
        val drift = if (slanted) 1.95f * kotlin.math.tan(TILT * CIRCLE / 360f) else 0f
        val x = (2f * (i * 43 % STORM_DROPS) / (STORM_DROPS - 1f) - 1f) * (1.42f - drift * 0.32f)
        val z = -2.14f + 1.50f * (i * 29 % STORM_DROPS) / (STORM_DROPS - 1f)
        val speed = (1.18f + 0.085f * (i % 7)) * (if (slanted) 1.72f else 1f)
        return Flight(part, phase(i), speed, Array(257) { n ->
            val u = n / 256f
            Vector3(x + drift * (u - 0.5f), 2.62f - 1.95f * u, z)
        }, eyeBandFade = true, minEyeLight = if (slanted) 0.72f else 0.64f)
    }

    private fun snowPath(part: Part, i: Int, band: Int): Flight {
        val local = when (band) {
            0 -> i
            1 -> i - SNOW_NEAR
            else -> i - SNOW_NEAR - SNOW_MID
        }
        val count = when (band) {
            0 -> SNOW_NEAR
            1 -> SNOW_MID
            else -> SNOW_FAR
        }
        val fracX = (local * 17 % count).toFloat() / (count - 1).coerceAtLeast(1)
        val fracZ = (local * 13 % count).toFloat() / (count - 1).coerceAtLeast(1)
        val x = when (band) {
            0 -> {
                // Frame left & right edges + upper/lower sweep so bokeh flakes feel immersive without blocking text.
                val side = if (local % 2 == 0) -1f else 1f
                side * (0.28f + 0.74f * fracX)
            }
            1 -> -1.32f + 2.64f * fracX
            else -> -1.48f + 2.96f * fracX
        }
        val z = when (band) {
            0 -> -0.96f + 0.24f * fracZ // -0.96 .. -0.72 m near bokeh
            1 -> -1.86f + 0.90f * fracZ // -1.86 .. -0.96 m mid crisp clumps
            else -> -2.24f + 0.38f * fracZ // -2.24 .. -1.86 m far flurries
        }
        val speed = when (band) {
            0 -> 0.155f + 0.016f * (i % 5)
            1 -> 0.125f + 0.015f * (i % 6)
            else -> 0.082f + 0.010f * (i % 5)
        }
        return Flight(part, phase(i + FLAKES), speed, Array(513) { n ->
            val u = n / 512f
            val a1 = i * 2.4f + CIRCLE * u * (1.15f + 0.24f * (i % 4))
            val a2 = i * 1.1f + CIRCLE * u * 2.35f
            Vector3(
                x + 0.090f * kotlin.math.sin(a1) + 0.030f * kotlin.math.cos(a2),
                2.58f - 1.84f * u,
                z + 0.048f * kotlin.math.cos(a1 * 0.77f),
            )
        }, eyeBandFade = band == 0)
    }

    private fun dustPath(part: Part, i: Int): Flight {
        val x = -1.04f + 2.08f * (i * 9 % SUN_DUST) / (SUN_DUST - 1f)
        val z = -2.02f + 1.14f * (i * 7 % SUN_DUST) / (SUN_DUST - 1f)
        return Flight(part, phase(i), 0.11f + 0.012f * (i % 5), Array(193) { n ->
            val u = n / 192f
            val a = CIRCLE * u + i * 1.8f
            Vector3(x + 0.075f * kotlin.math.sin(a), 1.38f + 0.96f * u,
                z + 0.052f * kotlin.math.cos(a))
        })
    }

    /** Soft low-lying cool vapor puffs drifting around the diorama during snowfall. */
    private fun buildFrostMist(quad: MeshResource, mistTex: TextureResource): Array<Part> {
        val mat = texturedMaterial(srgb(0xD8E8F6), mistTex, BlendingMode.TRANSPARENT)
        return Array(FROST_PUFFS) { i ->
            val part = model(frost, "frost_mist_$i", quad, mat)
            val w = 0.095f + 0.020f * (i % 3)
            val h = 0.042f + 0.010f * (i % 2)
            part.pose.setScaleVector(Vector3(w, h, 1f))
            part.pose.setPosition(frostPaths[i][0])
            part
        }
    }

    /** Desaturated atmospheric wind-driven rain-mist sheets sweeping around the room in a storm. */
    private fun buildStormMist(mistTex: TextureResource): Array<Part> {
        val vertices = ArrayList<Vector3>()
        val uvs = ArrayList<Vector2>()
        val indices = ArrayList<Int>()
        val steps = 20
        for (i in 0..steps) {
            val u = i.toFloat() / steps
            val angle = (u - 0.5f) * 0.92f
            val y = 0.16f * (u - 0.5f)
            val halfH = 0.16f + 0.04f * kotlin.math.sin(CIRCLE * 0.5f * u)
            val x = kotlin.math.sin(angle)
            val z = -kotlin.math.cos(angle)
            val j = vertices.size
            vertices.add(Vector3(x, y - halfH, z))
            vertices.add(Vector3(x, y + halfH, z))
            uvs.add(Vector2(u, 1f))
            uvs.add(Vector2(u, 0f))
            if (i > 0) indices.addAll(listOf(j - 2, j, j + 1, j - 2, j + 1, j - 1))
        }
        val mesh = mesh("weather_storm_mist_mesh", vertices, indices, uv0 = uvs)
        val silver = texturedMaterial(srgb(0xBDD0E2), mistTex, BlendingMode.TRANSPARENT)
        val slate = texturedMaterial(srgb(0x9CB4CA), mistTex, BlendingMode.TRANSPARENT)
        return Array(STORM_WINDS) { i ->
            val body = ModelEntity(mesh, if (i % 2 == 0) silver else slate)
            val part = Part(attach(windRoot, "weather_storm_mist_$i", body))
            val r = 1.38f + 0.52f * (i * 7 % STORM_WINDS) / (STORM_WINDS - 1f)
            val y = EYE_Y - 0.42f + 0.96f * (i % 8) / 7f
            part.pose.setPosition(Vector3(0f, y, CENTER_Z))
            part.pose.setScaleVector(Vector3(r, 0.85f + 0.18f * (i % 4), r))
            part
        }
    }

    /** Smooth UV-mapped optical rainbow ribbon (continuous physical spectrum, feathered on all 4 edges). */
    private fun rainbowArchMesh(
        name: String, outer: Float, inner: Float, zOffset: Float, invertSpectrum: Boolean,
    ): MeshResource {
        val segments = 56
        val vertices = ArrayList<Vector3>((segments + 1) * 2)
        val uvs = ArrayList<Vector2>((segments + 1) * 2)
        val indices = ArrayList<Int>(segments * 6)
        val vOuter = if (invertSpectrum) 1f else 0f
        val vInner = if (invertSpectrum) 0f else 1f
        for (i in 0..segments) {
            val u = i.toFloat() / segments
            val angle = CIRCLE * 0.5f * (1f - u)
            val cx = kotlin.math.cos(angle)
            val sy = if (i == 0 || i == segments) 0f else kotlin.math.sin(angle)
            val bowZ = zOffset + 0.005f * sy
            val base = vertices.size
            vertices.add(Vector3(cx * outer, sy * outer, bowZ))
            vertices.add(Vector3(cx * inner, sy * inner, bowZ))
            uvs.add(Vector2(u, vOuter))
            uvs.add(Vector2(u, vInner))
            if (i > 0) {
                indices.addAll(listOf(base - 2, base, base + 1, base - 2, base + 1, base - 1))
            }
        }
        return mesh(name, vertices, indices, uv0 = uvs)
    }

    private fun buildRainbow(rainbowTex: TextureResource) {
        val group = DrawOrderGroup.create()
        val primaryMat = texturedMaterial(Color4(1f, 1f, 1f, 1f), rainbowTex, BlendingMode.TRANSPARENT)
        val primaryMesh = rainbowArchMesh("weather_rainbow_primary_mesh", 0.292f, 0.214f, 0.006f, false)
        val primary = model(rainbow.layer, "weather_rainbow_primary", primaryMesh, primaryMat)
        primary.alpha = 1.0f
        primary.entity.components.set(DrawOrderGroupComponent(group, 2))

        // Crisp subtle inverted secondary bow framing the solid primary rainbow.
        val secondaryMesh = rainbowArchMesh("weather_rainbow_secondary_mesh", 0.340f, 0.302f, -0.004f, true)
        val secondary = model(rainbow.layer, "weather_rainbow_secondary", secondaryMesh, primaryMat)
        secondary.alpha = 0.34f
        secondary.entity.components.set(DrawOrderGroupComponent(group, 3))
    }

    /** Delicate water-mist micro-droplets drifting around both ocean feet of the rainbow. */
    private fun buildRainbowMist(quad: MeshResource, mistTex: TextureResource): Array<Flight> {
        val mats = arrayOf(
            texturedMaterial(srgb(0xF0F6FA), mistTex, BlendingMode.TRANSPARENT),
            texturedMaterial(srgb(0xFFF7E8), mistTex, BlendingMode.TRANSPARENT),
        )
        return Array(RAINBOW_MIST) { i ->
            val side = if (i % 2 == 0) -1f else 1f
            val part = model(rainbow.layer, "rainbow_mist_$i", quad, mats[i % mats.size])
            val s = 0.012f + 0.004f * (i % 4)
            part.pose.setScaleVector(Vector3(s * 1.4f, s, 1f))
            Flight(part, phase(i), 0.22f + 0.04f * (i % 5), samples(144) { u ->
                val a = CIRCLE * (phase(i) + u * 0.55f)
                val r = 0.228f + 0.014f * (i % 4)
                Vector3(
                    side * (r + 0.016f * kotlin.math.sin(a) - 0.018f * u),
                    0.006f + (0.068f + 0.014f * (i % 5)) * u,
                    0.012f + 0.018f * kotlin.math.cos(a),
                )
            }, eyeBandFade = false)
        }
    }

    /** Billowing warm volumetric morning-fog sheets that roll in BEFORE the Tyndall sunbeams pierce through. */
    private fun buildSunFog(quad: MeshResource, mistTex: TextureResource): Array<Part> {
        val mats = arrayOf(
            texturedMaterial(srgb(0xFFF4E0), mistTex, BlendingMode.TRANSPARENT),
            texturedMaterial(srgb(0xF4DFC0), mistTex, BlendingMode.TRANSPARENT),
            texturedMaterial(srgb(0xE8CAA0), mistTex, BlendingMode.TRANSPARENT),
        )
        return Array(SUN_FOG) { i ->
            val part = model(sun.layer, "weather_sun_fog_$i", quad, mats[i % mats.size])
            val w = 1.06f + 0.22f * (i % 4)
            val h = 0.60f + 0.12f * (i % 3)
            part.pose.setScaleVector(Vector3(w, h, 1f))
            part.pose.setPosition(sunFogPaths[i][0])
            part.alpha = 0f
            part
        }
    }

    /** Layered warm golden atmospheric solar scatter (feathered edges, zero hard disc). */
    private fun buildSunGlare(
        source: Vector3, quad: MeshResource, bloomTex: TextureResource, softRadialTex: TextureResource,
    ): Part {
        val orb = Part(attach(sun.layer.entity, "solar_glare"))
        orb.pose.setPosition(source)
        val outerMat = texturedMaterial(srgb(0xFFB424), softRadialTex, BlendingMode.TRANSPARENT)
        val midMat = texturedMaterial(srgb(0xFFDC78), softRadialTex, BlendingMode.TRANSPARENT)
        val coreMat = texturedMaterial(srgb(0xFFF6D4), bloomTex, BlendingMode.ADD)
        val group = DrawOrderGroup.create()
        val core = model(orb, "solar_glare_core", quad, coreMat)
        core.pose.setScaleVector(Vector3(0.58f, 0.44f, 1f))
        core.alpha = 0.82f
        core.entity.components.set(DrawOrderGroupComponent(group, 1))
        val mid = model(orb, "solar_glare_mid", quad, midMat)
        mid.pose.setScaleVector(Vector3(0.86f, 0.64f, 1f))
        mid.alpha = 0.64f
        mid.entity.components.set(DrawOrderGroupComponent(group, 2))
        val haze = model(orb, "solar_glare_haze", quad, outerMat)
        haze.pose.setScaleVector(Vector3(1.52f, 1.12f, 1f))
        haze.alpha = 0.48f
        haze.entity.components.set(DrawOrderGroupComponent(group, 3))
        return orb
    }

    /** Layered diagonal Tyndall crepuscular shafts fanning from upper-left across the room and diorama. */
    private fun buildGodRays(source: Vector3, godRayTex: TextureResource): Array<Part> {
        fun shaftQuad(name: String, topHalfW: Float, bottomHalfW: Float, length: Float): MeshResource {
            val v = listOf(
                Vector3(-topHalfW, 0f, 0f), Vector3(topHalfW, 0f, 0f),
                Vector3(bottomHalfW, -length, 0f), Vector3(-bottomHalfW, -length, 0f),
            )
            val uv = listOf(Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, 1f), Vector2(0f, 1f))
            return mesh(name, v, listOf(0, 2, 1, 0, 3, 2), uv0 = uv)
        }
        val outerShaft = shaftQuad("weather_god_ray_outer", 0.14f, 0.48f, 2.24f)
        val innerShaft = shaftQuad("weather_god_ray_inner", 0.075f, 0.27f, 2.04f)
        val outerMats = arrayOf(
            texturedMaterial(srgb(0xFFA018), godRayTex, BlendingMode.TRANSPARENT),
            texturedMaterial(srgb(0xFFB82C), godRayTex, BlendingMode.TRANSPARENT),
        )
        val innerMats = arrayOf(
            texturedMaterial(srgb(0xFFD65A), godRayTex, BlendingMode.TRANSPARENT),
            texturedMaterial(srgb(0xFFEEA6), godRayTex, BlendingMode.TRANSPARENT),
        )
        val group = DrawOrderGroup.create()
        val lanes = SUN_RAYS / 2
        return Array(SUN_RAYS) { i ->
            val lane = i / 2
            val inner = i % 2 == 1
            val t = lane.toFloat() / (lanes - 1)
            val meshRes = if (inner) innerShaft else outerShaft
            val mat = if (inner) innerMats[lane % innerMats.size] else outerMats[lane % outerMats.size]
            val ray = model(sun.layer, "weather_sun_ray_$i", meshRes, mat)
            // Fan diagonally down-right (+14°..+60° roll) across both the bright wall and diorama.
            val roll = 14f + 46f * t + (if (inner) 0f else -1.2f)
            val pitch = -5f - 3f * (lane % 3)
            val yaw = -10f + 16f * t
            ray.pose.setPosition(Vector3(
                source.x + t * 0.42f,
                source.y + 0.05f * (lane % 3),
                source.z + (if (inner) 0.02f else -0.02f) - 0.05f * (lane % 3),
            ))
            ray.pose.setQuaternion(EulerAngles(pitch, yaw, roll).toQuat())
            ray.entity.components.set(DrawOrderGroupComponent(group, if (inner) 1 else 2))
            ray
        }
    }

    /** Realistic astronomical star field using optical PSF pinpoints and authentic color temperatures. */
    private fun buildStars(quad: MeshResource, mats: Array<UnlitMaterial>): Array<Part> {
        return Array(STARS) { i ->
            val part = model(stars.layer, "weather_tease_star_$i", quad, mats[i % mats.size])
            val r = 1.65f + 0.65f * (i * 19 % STARS) / (STARS - 1f)
            val azimuth = (i.toFloat() / (STARS - 1f) - 0.5f) * 3.85f
            val h = 0.38f + 0.78f * (i * 17 % STARS) / (STARS - 1f)
            val horizontal = kotlin.math.sqrt(r * r - h * h)
            val x = horizontal * kotlin.math.sin(azimuth)
            val z = CENTER_Z - horizontal * kotlin.math.cos(azimuth)
            part.pose.setPosition(Vector3(x, EYE_Y + h, z))
            val yaw = kotlin.math.atan2(-x, -z)
            val pitch = kotlin.math.atan2(h, kotlin.math.sqrt(x * x + z * z))
            part.pose.setQuaternion(EulerAngles(pitch * 360f / CIRCLE, yaw * 360f / CIRCLE, 0f).toQuat())
            part
        }
    }

    /** Ultra-delicate hairline meteor streaks with soft fading optical trails. */
    private fun buildMeteors(
        quad: MeshResource, starMats: Array<UnlitMaterial>, rainTex: TextureResource,
    ): Array<Flight> {
        // Horizontal tapered optical streak (v=1 head at x=0, v=0 fading tail at x=-length).
        val tailMesh = mesh("weather_meteor_tail_mesh",
            listOf(
                Vector3(-0.38f, 0.0065f, 0f), Vector3(0f, 0.0065f, 0f),
                Vector3(0f, -0.0065f, 0f), Vector3(-0.38f, -0.0065f, 0f),
            ),
            listOf(0, 2, 1, 0, 3, 2),
            uv0 = listOf(Vector2(0f, 0f), Vector2(0f, 1f), Vector2(1f, 1f), Vector2(1f, 0f)),
        )
        val tailMatWhite = texturedMaterial(srgb(0xCFE4FF), rainTex, BlendingMode.TRANSPARENT)
        val tailMatIvory = texturedMaterial(srgb(0xFFE2A8), rainTex, BlendingMode.TRANSPARENT)
        return Array(METEORS) { i ->
            val pivot = Part(attach(stars.layer.entity, "shooting_star_$i"))
            val head = model(pivot, "meteor_head_$i", quad, starMats[(i + 1) % starMats.size])
            head.pose.setScaleVector(size(0.028f))
            val tail = model(pivot, "meteor_tail_$i", tailMesh, if (i % 2 == 0) tailMatWhite else tailMatIvory)
            tail.alpha = 0.85f
            val drop = 0.24f + 0.06f * i
            val travel = 1.48f + 0.18f * i
            pivot.pose.setQuaternion(EulerAngles(0f, 0f, -kotlin.math.atan2(drop, travel) * 360f / CIRCLE).toQuat())
            Flight(pivot, i * 0.33f, 0.40f, samples(192) { u ->
                Vector3(-1.26f + 0.34f * i + travel * u, 2.40f + 0.12f * i - drop * u,
                    -2.42f - 0.16f * i)
            }, activeFraction = 0.34f, eyeBandFade = false)
        }
    }

    private fun unitQuad(name: String): MeshResource {
        val v = listOf(
            Vector3(-0.5f, 0.5f, 0f), Vector3(0.5f, 0.5f, 0f),
            Vector3(0.5f, -0.5f, 0f), Vector3(-0.5f, -0.5f, 0f),
        )
        val uv = listOf(Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, 1f), Vector2(0f, 1f))
        return mesh(name, v, listOf(0, 2, 1, 0, 3, 2), uv0 = uv)
    }

    /** Two orthogonal thin quads sharing the Y axis so rain streaks read cleanly from any viewing angle. */
    private fun crossedStreakQuad(name: String): MeshResource {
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
        return mesh(name, v, listOf(0, 2, 1, 0, 3, 2, 4, 6, 5, 4, 7, 6), uv0 = uv)
    }

    private fun mesh(
        name: String, vertices: List<Vector3>, indices: List<Int>,
        colors: List<Color4>? = null, uv0: List<Vector2>? = null,
    ): MeshResource {
        val data = MeshModel(vertices, indices, uv0 = uv0, colors = colors)
        return own(MeshResource.createWithMeshModel(data, name = name))
    }

    private fun srgb(rgb: Int): Color4 {
        fun channel(shift: Int): Float {
            val c = ((rgb shr shift) and 255) / 255f
            return if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
        }
        return Color4(channel(16), channel(8), channel(0), 1f)
    }

    private fun texturedMaterial(color: Color4, texture: TextureResource, blending: BlendingMode) =
        own(UnlitMaterial.create(blending)).apply {
            setBaseColor(color)
            setCullingMode(MaterialCullingMode.NONE)
            setDepthWrite(false)
            WeatherTextures.bind(this, texture)
        }

    private fun <R : Resource> own(resource: R): R {
        resources.add(resource)
        resource.toGlobal()
        check(resource.valid)
        return resource
    }

    private fun attach(parent: Entity, name: String, entity: Entity = Entity()): Entity {
        if (!parent.addChild(entity)) {
            entity.destroy()
            error("Could not attach $name")
        }
        entity.setName(name)
        return entity
    }

    private fun layer(name: String) = Part(attach(weatherRoot.entity, name)).apply {
        entity.enabled = false
    }

    private fun model(parent: Part, name: String, mesh: MeshResource, material: UnlitMaterial) =
        Part(attach(parent.entity, name, ModelEntity(mesh, material)))
}
