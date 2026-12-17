package com.genesislab.spatial

import com.genesislab.spatial.core.alchemy.RecipeCatalog
import com.genesislab.spatial.core.json.MiniJson
import com.genesislab.spatial.core.model.BASE_IDS
import com.genesislab.spatial.core.model.RecipeDef
import com.genesislab.spatial.core.model.RecipeKey
import com.genesislab.spatial.core.model.WorldStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.math.BigDecimal

private val catalogFile: File
    get() = listOf(File("src/main/assets"), File("app/src/main/assets"))
        .map { File(it, RecipeCatalog.ASSET_PATH) }
        .firstOrNull { it.isFile } ?: error("Missing production asset under ${File(".").absolutePath}")

internal fun productionCatalog(): RecipeCatalog = RecipeCatalog.fromStream(catalogFile.inputStream())

class RecipeCatalogTest {
    private val catalog = productionCatalog()

    @Test
    fun productionContentAndAllUnorderedPairs() {
        catalog.validate()
        assertEquals(40, catalog.elements.size)
        assertEquals(listOf(4, 10, 10, 8, 8), (0..4).map { tier -> catalog.elements.values.count { it.tier == tier } })
        assertEquals(36, catalog.primary.size)
        assertEquals(24, catalog.alternate.size)
        assertEquals(60, catalog.recipes.size)
        assertEquals(8, catalog.recipes.count { it.a == it.b })
        assertEquals(15, catalog.elements.values.mapNotNull { it.bonusWorldEffect }.distinct().size)
        assertEquals("Day & Night", catalog.elements.getValue("daynight").nameEn)
        assertEquals("Traveler", catalog.elements.getValue("human").nameEn)
        assertEquals("elem_hourglass", catalog.elements.getValue("time").modelKey)
        assertEquals(RecipeKey("water", "fire"), RecipeKey("fire", "water"))
        assertEquals("fire", RecipeKey("water", "fire").a)

        val ids = catalog.elements.keys.sorted()
        var pairs = 0
        var hits = 0
        for ((i, a) in ids.withIndex()) {
            for (b in ids.drop(i)) {
                pairs++
                val rule = catalog.lookup(a, b)
                assertEquals(rule, catalog.lookup(b, a))
                if (rule != null) {
                    hits++
                    assertTrue(rule in catalog.recipesProducing(rule.result))
                }
            }
        }
        assertEquals(820, pairs)
        assertEquals(60, hits)
    }

    @Test
    fun primaryAndFullGraphReachEveryElementAndNoAlternateIntroducesACycle() {
        fun closure(rules: List<RecipeDef>): Set<String> {
            val known = BASE_IDS.toMutableSet()
            while (known.addAll(rules.filter { it.a in known && it.b in known }.map { it.result })) {
                // Expand one generation at a time, independently of file order.
            }
            return known
        }
        assertEquals(catalog.elements.keys, closure(catalog.primary))
        assertEquals(catalog.elements.keys, closure(catalog.recipes))

        val visiting = mutableSetOf<String>()
        val visited = mutableSetOf<String>()
        fun visit(id: String) {
            if (id in visited) return
            assertTrue("Cycle through $id", visiting.add(id))
            for (rule in catalog.recipesProducing(id)) {
                visit(rule.a)
                visit(rule.b)
            }
            visiting.remove(id)
            visited.add(id)
        }
        catalog.elements.keys.forEach(::visit)
        assertEquals(catalog.elements.keys, visited)
    }

    @Test
    fun orderedSliceUnlocksExactlySixteenElementsAndAllInjections() {
        assertEquals(12, catalog.sliceCount)
        assertEquals(listOf("water", "island", "rain", "plant", "life", "village", "cosmos"), catalog.milestones)
        assertEquals(catalog.milestones, WorldStage.milestones)
        val opened = BASE_IDS.toMutableSet()
        for (rule in catalog.primary.take(catalog.sliceCount)) {
            assertTrue(rule.a in opened && rule.b in opened)
            assertTrue(opened.add(rule.result))
        }
        assertEquals(16, opened.size)
        assertTrue(opened.containsAll(catalog.milestones))
        assertThrows(IllegalArgumentException::class.java) { catalog.nextMilestoneAfter(listOf("island")) }
    }

    @Test
    fun invalidIdsDuplicateDefinitionsReversedPairsAndDanglingReferencesFailWithContext() {
        invalid(""""id": "water"""", """"id": "bad-id"""", "bad-id")
        invalid(""""id": "fire"""", """"id": "water"""", "Duplicate element id")
        invalid("""["mud", "lightning", "life"]""", """["earth", "water", "life"]""", "Duplicate unordered")
        invalid("""["mud", "lightning", "life"]""", """["mud", "ghost", "life"]""", "ghost")
    }

    @Test
    fun rejectsCyclesEvenWhenReachableAndRejectsBrokenPrimaryOrSlice() {
        invalid("""["mud", "lightning", "life"]""", """["human", "water", "life"]""", "Cycle")
        invalid("""["water", "earth", "mud"]""", """["island", "wind", "mud"]""", "Unreachable in primary")
        invalid("""["water", "earth", "mud"]""", """["rock", "fire", "mud"]""", "ordered slice")
        invalid(""""sliceCount": 12""", """"sliceCount": 11""", "sliceCount")
    }

    private fun invalid(original: String, replacement: String, diagnostic: String) {
        val text = catalogFile.readText()
        assertTrue("Missing fixture $original", original in text)
        val error = assertThrows(IllegalArgumentException::class.java) {
            RecipeCatalog.fromJson(text.replaceFirst(original, replacement))
        }
        assertTrue(error.message, error.message.orEmpty().contains(diagnostic))
    }

    @Test
    fun jsonEscapesExactNumbersAndNestedValuesRoundTrip() {
        val input = """{"a":["\u6c34\n\t\"\\\/\b\f\r","\uD83C\uDF0C",true,false,null,-2,0.125,1e+7]}"""
        val parsed = MiniJson.parse(input) as Map<*, *>
        val items = parsed["a"] as List<*>
        assertEquals("水\n\t\"\\/\b\u000c\r", items.first())
        assertEquals("🌌", items[1])
        assertEquals(listOf(true, false, null, -2L, BigDecimal("0.125"), BigDecimal("1e+7")), items.drop(2))
        val encoded = MiniJson.stringify(parsed)
        assertFalse(encoded.contains('\n'))
        assertEquals(parsed, MiniJson.parse(encoded))
        assertEquals(Long.MAX_VALUE, MiniJson.parse(Long.MAX_VALUE.toString()))
    }

    @Test
    fun rejectsMalformedOrAmbiguousJsonWithOffset() {
        val invalid = listOf(
            "", "[", "[1,]", "{\"a\":1,\"a\":2}", "01", "-", "2.", "1e-", "true null",
            "\"unfinished", "\"a\nb\"", "\"\\q\"", "\"\\u0G00\"", "[".repeat(150),
        )
        for (text in invalid) {
            val error = assertThrows(IllegalArgumentException::class.java) { MiniJson.parse(text) }
            assertTrue(text, error.message.orEmpty().contains("offset"))
        }
        assertThrows(IllegalArgumentException::class.java) { MiniJson.stringify(Double.NaN) }
        assertThrows(IllegalArgumentException::class.java) { MiniJson.stringify(mapOf(3 to true)) }
    }
}
