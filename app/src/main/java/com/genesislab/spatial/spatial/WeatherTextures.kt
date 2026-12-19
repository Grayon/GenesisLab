package com.genesislab.spatial.spatial

import android.graphics.Bitmap
import androidx.annotation.MainThread
import com.pico.spatial.core.ecs.resource.MaterialTextureParameter
import com.pico.spatial.core.ecs.resource.MaterialTextureSampler
import com.pico.spatial.core.ecs.resource.SamplerMagFilter
import com.pico.spatial.core.ecs.resource.SamplerMinFilter
import com.pico.spatial.core.ecs.resource.SamplerWrapMode
import com.pico.spatial.core.ecs.resource.TextureColorSpace
import com.pico.spatial.core.ecs.resource.TextureCreateOption
import com.pico.spatial.core.ecs.resource.TextureMipmapMode
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Deterministic procedural ARGB_8888 optical textures for photorealistic MR weather.
 * Every texture fades strictly to 0 alpha and 0 RGB on all 4 edges so quad borders never show.
 */
internal object WeatherTextures {
    private fun clamp01(v: Float): Float = v.coerceIn(0f, 1f)

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        val t = clamp01((x - edge0) / (edge1 - edge0))
        return t * t * (3f - 2f * t)
    }

    private fun argb(a: Float, r: Float, g: Float, b: Float): Int {
        val ai = (clamp01(a) * 255f).roundToInt()
        if (ai == 0) return 0
        val ri = (clamp01(r) * 255f).roundToInt()
        val gi = (clamp01(g) * 255f).roundToInt()
        val bi = (clamp01(b) * 255f).roundToInt()
        return (ai shl 24) or (ri shl 16) or (gi shl 8) or bi
    }

    /** For BlendingMode.ADD: scale both RGB and alpha by intensity so edges contribute strictly 0. */
    private fun additive(intensity: Float): Int {
        val v = clamp01(intensity)
        return argb(v, v, v, v)
    }

    /** Two-component physical PSF: bright Gaussian core + soft Mie scatter atmospheric halo. */
    internal fun bloomPixels(size: Int = 128): IntArray {
        val out = IntArray(size * size)
        val inv = 2f / (size - 1)
        for (y in 0 until size) {
            val ny = y * inv - 1f
            for (x in 0 until size) {
                val nx = x * inv - 1f
                val d2 = nx * nx + ny * ny
                val d = sqrt(d2)
                if (d >= 0.98f) continue
                val edge = 1f - smoothstep(0.66f, 0.98f, d)
                val core = 0.62f * exp(-18f * d2)
                val halo = 0.38f * exp(-4.2f * d2)
                out[y * size + x] = additive((core + halo) * edge)
            }
        }
        return out
    }

    /** Astronomical starlight PSF: sharp Airy-disk pinpoint + soft atmospheric diffraction halo. */
    internal fun starPsfPixels(size: Int = 128): IntArray {
        val out = IntArray(size * size)
        val inv = 2f / (size - 1)
        for (y in 0 until size) {
            val ny = y * inv - 1f
            for (x in 0 until size) {
                val nx = x * inv - 1f
                val d2 = nx * nx + ny * ny
                val d = sqrt(d2)
                if (d >= 0.96f) continue
                val edge = 1f - smoothstep(0.60f, 0.96f, d)
                val pinpoint = 0.95f * exp(-36f * d2)
                val halo = 0.36f * exp(-8.0f * d2)
                val glint = 0.09f * (exp(-80f * nx * nx - 9f * ny * ny) +
                    exp(-80f * ny * ny - 9f * nx * nx))
                out[y * size + x] = argb(clamp01((pinpoint + halo + glint) * edge), 1f, 1f, 1f)
            }
        }
        return out
    }

    /** Rich feathered crepuscular Tyndall sunlight shaft with sustained volumetric spine and soft edges. */
    internal fun godRayPixels(width: Int = 128, height: Int = 256): IntArray {
        val out = IntArray(width * height)
        for (y in 0 until height) {
            val v = y.toFloat() / (height - 1)
            val topFade = smoothstep(0.01f, 0.10f, v)
            val sustained = (1f - 0.24f * v) * (1f - smoothstep(0.56f, 0.99f, v))
            val vertical = topFade * sustained
            if (vertical <= 0.0005f) continue
            for (x in 0 until width) {
                val u = x.toFloat() / (width - 1)
                val dx = (u - 0.5f) * 2f
                val adx = abs(dx)
                if (adx >= 0.98f) continue
                val sideEdge = 1f - smoothstep(0.58f, 0.98f, adx)
                val bell = exp(-2.2f * dx * dx) * sideEdge
                // Realistic Tyndall atmospheric striations along the beam spine.
                val filament = 0.78f + 0.14f * cos(dx * 8.5f + 0.5f) + 0.08f * cos(dx * 16.5f - 1.1f)
                out[y * width + x] = argb(clamp01(vertical * bell * filament), 1f, 1f, 1f)
            }
        }
        return out
    }

    /**
     * Solid, high-saturation glowing rainbow arch (u = angle along bow, v = outer red -> inner violet).
     * Pure vivid spectral colors with crisp anti-aliased edge ramp and strictly 0 border.
     */
    internal fun rainbowPixels(width: Int = 256, height: Int = 128): IntArray {
        val out = IntArray(width * height)
        // Vivid high-saturation spectral control stops: #FF1A47, #FF7B00, #FFE600, #00E676, #00B8FF, #5E5CFF, #A038FF
        val stops = floatArrayOf(0.09f, 0.23f, 0.37f, 0.51f, 0.65f, 0.79f, 0.91f)
        val rStop = floatArrayOf(1.00f, 1.00f, 1.00f, 0.00f, 0.00f, 0.37f, 0.63f)
        val gStop = floatArrayOf(0.10f, 0.48f, 0.90f, 0.90f, 0.72f, 0.36f, 0.22f)
        val bStop = floatArrayOf(0.28f, 0.00f, 0.00f, 0.46f, 1.00f, 1.00f, 1.00f)
        for (y in 0 until height) {
            val v = y.toFloat() / (height - 1)
            val radialAlpha = smoothstep(0.02f, 0.09f, v) * (1f - smoothstep(0.91f, 0.98f, v))
            if (radialAlpha <= 0.001f) continue
            var seg = 0
            while (seg < stops.size - 2 && v > stops[seg + 1]) seg++
            val t = smoothstep(stops[seg], stops[seg + 1], v)
            val sr = rStop[seg] + (rStop[seg + 1] - rStop[seg]) * t
            val sg = gStop[seg] + (gStop[seg + 1] - gStop[seg]) * t
            val sb = bStop[seg] + (bStop[seg + 1] - bStop[seg]) * t
            for (x in 0 until width) {
                val u = x.toFloat() / (width - 1)
                val footAlpha = smoothstep(0.01f, 0.06f, u) * (1f - smoothstep(0.94f, 0.99f, u))
                out[y * width + x] = argb(radialAlpha * footAlpha, sr, sg, sb)
            }
        }
        return out
    }

    /** Soft organic snow clump: fuller bright snow-white core with bokeh-feathered edge (zero clip-art). */
    internal fun snowFlakePixels(size: Int = 128): IntArray {
        val out = IntArray(size * size)
        val inv = 2f / (size - 1)
        for (y in 0 until size) {
            val ny = y * inv - 1f
            for (x in 0 until size) {
                val nx = x * inv - 1f
                val d = sqrt(nx * nx + ny * ny)
                if (d >= 0.96f) continue
                val angle = atan2(ny, nx)
                val irregular = 0.84f + 0.07f * cos(6f * angle + 0.4f) +
                    0.05f * sin(3f * angle - 0.7f) + 0.03f * cos(5f * angle + 1.2f)
                val nd = d / irregular
                if (nd >= 1f) continue
                // Solid bright inner snow clump (<= 0.44) tapering smoothly to a soft optical bokeh rim.
                val softEdge = 1f - smoothstep(0.42f, 0.98f, nd)
                val alpha = clamp01(softEdge * (0.72f + 0.38f * exp(-1.6f * nd * nd)))
                out[y * size + x] = argb(alpha, 1f, 1f, 1f)
            }
        }
        return out
    }

    /** Crisp, bright motion-blurred falling raindrop streak readable across bright MR rooms and 1080p video. */
    internal fun rainStreakPixels(width: Int = 64, height: Int = 256): IntArray {
        val out = IntArray(width * height)
        for (y in 0 until height) {
            val v = y.toFloat() / (height - 1)
            // v = 0 top (tail), v = 1 bottom (bright falling droplet body).
            val tail = smoothstep(0.02f, 0.55f, v).pow(1.05f)
            val headCut = 1f - smoothstep(0.86f, 0.98f, v)
            val headBoost = 1f + 0.35f * exp(-65f * (v - 0.80f) * (v - 0.80f))
            val vertical = tail * headCut * headBoost
            if (vertical <= 0.001f) continue
            for (x in 0 until width) {
                val u = x.toFloat() / (width - 1)
                val dx = (u - 0.5f) * 2f
                val adx = abs(dx)
                if (adx >= 0.95f) continue
                val widthProfile = exp(-2.6f * dx * dx) * (1f - smoothstep(0.62f, 0.95f, adx))
                out[y * width + x] = argb(clamp01(vertical * widthProfile), 1f, 1f, 1f)
            }
        }
        return out
    }

    /** Multi-lobe organic atmospheric vapor/mist puff for wind gusts, frost haze, and rain spray. */
    internal fun mistWispPixels(size: Int = 128): IntArray {
        val out = IntArray(size * size)
        val inv = 2f / (size - 1)
        val cx = floatArrayOf(0.00f, -0.26f, 0.28f, -0.14f, 0.19f)
        val cy = floatArrayOf(0.04f, -0.10f, 0.06f, 0.22f, -0.20f)
        val sx = floatArrayOf(0.52f, 0.40f, 0.42f, 0.36f, 0.34f)
        val sy = floatArrayOf(0.42f, 0.36f, 0.34f, 0.32f, 0.30f)
        val wt = floatArrayOf(0.44f, 0.28f, 0.26f, 0.20f, 0.18f)
        for (y in 0 until size) {
            val ny = y * inv - 1f
            for (x in 0 until size) {
                val nx = x * inv - 1f
                val d = sqrt(nx * nx + ny * ny)
                if (d >= 0.96f) continue
                var sum = 0f
                for (k in cx.indices) {
                    val dx = (nx - cx[k]) / sx[k]
                    val dy = (ny - cy[k]) / sy[k]
                    sum += wt[k] * exp(-1.8f * (dx * dx + dy * dy))
                }
                val edge = 1f - smoothstep(0.40f, 0.96f, d)
                val alpha = clamp01(sum * edge)
                out[y * size + x] = argb(alpha, 1f, 1f, 1f)
            }
        }
        return out
    }

    /** Faint organic expanding pressure-mist ring for lightning ground impact. */
    internal fun ringMistPixels(size: Int = 128): IntArray {
        val out = IntArray(size * size)
        val inv = 2f / (size - 1)
        for (y in 0 until size) {
            val ny = y * inv - 1f
            for (x in 0 until size) {
                val nx = x * inv - 1f
                val d = sqrt(nx * nx + ny * ny)
                if (d <= 0.22f || d >= 0.98f) continue
                val angle = atan2(ny, nx)
                val ringCenter = 0.72f + 0.03f * sin(5f * angle)
                val delta = d - ringCenter
                val band = exp(-26f * delta * delta)
                val breakup = 0.70f + 0.18f * cos(4f * angle + 0.5f) + 0.12f * sin(7f * angle - 0.9f)
                val edge = smoothstep(0.24f, 0.52f, d) * (1f - smoothstep(0.84f, 0.98f, d))
                out[y * size + x] = argb(clamp01(band * breakup * edge), 1f, 1f, 1f)
            }
        }
        return out
    }

    /**
     * Full, luminous roaring fire plume for BlendingMode.TRANSPARENT (v = 0 wisp tip, v = 1 coal base).
     * High-saturation luminous gradient (#FF3B00 -> #FF8A00 -> #FFE040) with zero dull brown fringe.
     */
    internal fun flameTonguePixels(width: Int = 128, height: Int = 256): IntArray {
        val out = IntArray(width * height)
        for (y in 0 until height) {
            val v = y.toFloat() / (height - 1)
            val h = 1f - v
            val baseFade = smoothstep(0.02f, 0.14f, h)
            val tipFade = 1f - smoothstep(0.74f, 0.98f, h)
            if (baseFade * tipFade <= 0.001f) continue
            // Organic rising flame convection curve + fuller billowing teardrop plume width.
            val sway = 0.09f * sin(h * 5.4f - 0.3f) * h + 0.035f * cos(h * 10.6f) * h * (1f - h)
            val bulb = sin(clamp01(h * 1.08f) * 2.75f).coerceAtLeast(0f)
            val halfWidth = ((0.22f + 0.62f * bulb) * (1f - 0.62f * h * h)).coerceAtLeast(0.07f)
            for (x in 0 until width) {
                val u = x.toFloat() / (width - 1)
                val nx = (u - 0.5f) * 2f
                val dx = abs(nx - sway) / halfWidth
                if (dx >= 1.10f) continue
                val lick = 0.90f + 0.10f * sin(nx * 8.5f + h * 10.5f) * cos(h * 6.5f - nx * 4f)
                // Solid luminous interior core (dx < 0.52) with crisp feathered silhouette rim.
                val radial = (1f - smoothstep(0.50f, 1.04f, dx)) * lick
                val alpha = clamp01(radial * baseFade * tipFade)
                if (alpha <= 0.002f) continue
                // Luminous blackbody fire: pure red-orange outer -> blazing orange mid -> bright gold heart.
                val heat = clamp01((1f - 0.66f * h) * (1f - 0.55f * dx * dx) + 0.24f * (1f - h))
                val r = 1.0f
                val g = clamp01(0.24f + 0.74f * heat.pow(1.05f))
                val b = clamp01(0.02f + 0.68f * smoothstep(0.54f, 0.94f, heat))
                out[y * width + x] = argb(alpha, r, g, b)
            }
        }
        return out
    }

    /** Lush incandescent white-gold inner flame heart for BlendingMode.ADD dual-layer fire. */
    internal fun flameCorePixels(width: Int = 128, height: Int = 256): IntArray {
        val out = IntArray(width * height)
        for (y in 0 until height) {
            val v = y.toFloat() / (height - 1)
            val h = 1f - v
            val baseFade = smoothstep(0.03f, 0.16f, h)
            val tipFade = 1f - smoothstep(0.56f, 0.95f, h)
            if (baseFade * tipFade <= 0.001f) continue
            val sway = -0.06f * sin(h * 6.0f + 0.7f) * h
            val hw = (0.50f * (1f - 0.66f * h) * (0.50f + 0.50f * smoothstep(0f, 0.22f, h))).coerceAtLeast(0.05f)
            for (x in 0 until width) {
                val u = x.toFloat() / (width - 1)
                val nx = (u - 0.5f) * 2f
                val dx = abs(nx - sway) / hw
                if (dx >= 1.08f) continue
                val intensity = clamp01(exp(-1.7f * dx * dx) * (1f - smoothstep(0.52f, 1.04f, dx)) * baseFade * tipFade)
                out[y * width + x] = additive(intensity)
            }
        }
        return out
    }

    @MainThread
    fun create(name: String, width: Int, height: Int, pixels: IntArray): TextureResource {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        return try {
            bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
            val option = TextureCreateOption().apply {
                this.name = name
                colorSpace = TextureColorSpace.SRGB
                mipmapMode = TextureMipmapMode.NONE
            }
            TextureResource.create(bitmap, option)
        } finally {
            bitmap.recycle()
        }
    }

    @MainThread
    fun bind(material: UnlitMaterial, texture: TextureResource) {
        val sampler = MaterialTextureSampler().apply {
            sWrapMode = SamplerWrapMode.CLAMP_TO_EDGE
            tWrapMode = SamplerWrapMode.CLAMP_TO_EDGE
            magFilter = SamplerMagFilter.LINEAR
            minFilter = SamplerMinFilter.LINEAR
        }
        material.setBaseColorTextureParameter(MaterialTextureParameter(texture, sampler, 0))
    }
}
