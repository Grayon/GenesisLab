package com.genesislab.spatial

import com.genesislab.spatial.audio.Cue
import com.genesislab.spatial.spatial.BurstTier
import com.genesislab.spatial.spatial.RoomPhenomenon
import com.genesislab.spatial.spatial.SynthesisVfx
import com.genesislab.spatial.spatial.WeatherTextures
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SynthesisVfxTest {
    @Test
    fun everyCatalogElementHasTheIntendedBurstAndRoomEffects() {
        val routes = productionCatalog().elements.keys.associateWith { SynthesisVfx.forElement(it) }
        val weather = mapOf(
            "rain" to RoomPhenomenon.RAIN, "ice" to RoomPhenomenon.SNOW,
            "storm" to RoomPhenomenon.STORM, "rainbow" to RoomPhenomenon.RAINBOW,
            "sun" to RoomPhenomenon.SUNBURST, "daynight" to RoomPhenomenon.SUNBURST,
            "star" to RoomPhenomenon.STAR_TEASE, "galaxy" to RoomPhenomenon.STAR_TEASE,
        )
        val iconic = setOf("lava", "volcano", "campfire", "ocean", "crystal", "plant", "forest",
            "life", "creature", "moon", "cosmos")
        val spectacle = weather.keys + "lightning"
        assertEquals(40, routes.size)
        assertEquals(iconic, routes.filterValues { it.tier == BurstTier.ICONIC }.keys)
        assertEquals(spectacle, routes.filterValues { it.tier == BurstTier.WEATHER_SPECTACLE }.keys)
        assertEquals(routes.keys - iconic - spectacle, routes.filterValues { it.tier == BurstTier.SUBTLE }.keys)
        assertEquals(weather, routes.filterValues { it.weather != null }.mapValues { it.value.weather })
        assertEquals(setOf("lightning", "storm"), routes.filterValues { it.strike }.keys)
    }

    @Test
    fun localBurstBudgetsStayDistinct() {
        assertEquals(1, BurstTier.SUBTLE.ringCount)
        assertEquals(8, BurstTier.SUBTLE.sparkCount)
        assertEquals(0.55f, BurstTier.SUBTLE.seconds, 0.001f)
        assertEquals(4, BurstTier.ICONIC.ringCount)
        assertEquals(28, BurstTier.ICONIC.sparkCount)
        assertEquals(2, BurstTier.WEATHER_SPECTACLE.ringCount)
        assertEquals(14, BurstTier.WEATHER_SPECTACLE.sparkCount)
    }

    @Test
    fun catalogRgbColorsAndAudioCueAssetsStayAligned() {
        val catalog = productionCatalog()
        for ((id, def) in catalog.elements) {
            val primary = def.primaryColor.removePrefix("#").toInt(16)
            val accent = def.accentColor.removePrefix("#").toInt(16)
            assertTrue("$id primaryColor out of range", primary in 0..0xFFFFFF)
            assertTrue("$id accentColor out of range", accent in 0..0xFFFFFF)
        }
        val audioDir = listOf(File("src/main/assets/audio"), File("app/src/main/assets/audio"))
            .firstOrNull { it.isDirectory } ?: error("Missing audio assets directory")
        assertEquals(17, Cue.entries.size)
        val expectedFiles = Cue.entries.map { "sfx_${it.file}.wav" }.toSet()
        val actualFiles = audioDir.listFiles()?.filter { it.extension == "wav" }?.map { it.name }?.toSet().orEmpty()
        assertEquals(expectedFiles, actualFiles)
    }

    @Test
    fun proceduralWeatherTexturesHaveZeroBorderAndSmoothOpticalPeaks() {
        val textures = listOf(
            Triple("bloom", 64 to 64, WeatherTextures.bloomPixels(64)),
            Triple("starPsf", 64 to 64, WeatherTextures.starPsfPixels(64)),
            Triple("godRay", 64 to 128, WeatherTextures.godRayPixels(64, 128)),
            Triple("rainbow", 128 to 64, WeatherTextures.rainbowPixels(128, 64)),
            Triple("snow", 64 to 64, WeatherTextures.snowFlakePixels(64)),
            Triple("rain", 32 to 128, WeatherTextures.rainStreakPixels(32, 128)),
            Triple("mist", 64 to 64, WeatherTextures.mistWispPixels(64)),
            Triple("ringMist", 64 to 64, WeatherTextures.ringMistPixels(64)),
            Triple("flameTongue", 64 to 128, WeatherTextures.flameTonguePixels(64, 128)),
            Triple("flameCore", 64 to 128, WeatherTextures.flameCorePixels(64, 128)),
        )
        for ((name, dims, pixels) in textures) {
            val (w, h) = dims
            assertEquals("$name pixel count", w * h, pixels.size)
            for (x in 0 until w) {
                assertEquals("$name top border ($x)", 0, pixels[x])
                assertEquals("$name bottom border ($x)", 0, pixels[(h - 1) * w + x])
            }
            for (y in 0 until h) {
                assertEquals("$name left border ($y)", 0, pixels[y * w])
                assertEquals("$name right border ($y)", 0, pixels[y * w + w - 1])
            }
            val maxAlpha = pixels.maxOf { (it ushr 24) and 0xFF }
            assertTrue("$name max alpha too low: $maxAlpha", maxAlpha >= 140)
        }
        val texDir = listOf(File("src/main/assets/textures"), File("app/src/main/assets/textures"))
            .firstOrNull { it.isDirectory } ?: error("Missing textures assets directory")
        for (atlas in listOf("fire_body_atlas.png", "fire_core_atlas.png")) {
            val file = File(texDir, atlas)
            assertTrue("Missing $atlas", file.isFile && file.length() > 50_000L)
            val header = file.inputStream().use { s -> ByteArray(8).also { assertEquals(8, s.read(it)) } }
            assertEquals(0x89.toByte(), header[0])
            assertEquals('P'.code.toByte(), header[1])
            assertEquals('N'.code.toByte(), header[2])
            assertEquals('G'.code.toByte(), header[3])
        }
    }
}
