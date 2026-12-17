package com.genesislab.spatial

import com.genesislab.spatial.spatial.BurstTier
import com.genesislab.spatial.spatial.RoomPhenomenon
import com.genesislab.spatial.spatial.SynthesisVfx
import org.junit.Assert.assertEquals
import org.junit.Test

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
}
