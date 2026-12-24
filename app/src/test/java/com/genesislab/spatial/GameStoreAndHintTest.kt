package com.genesislab.spatial

import com.genesislab.spatial.core.alchemy.GameStore
import com.genesislab.spatial.core.alchemy.HintEngine
import com.genesislab.spatial.core.model.BASE_IDS
import com.genesislab.spatial.core.model.GameEvent
import com.genesislab.spatial.core.model.GameSnapshot
import com.genesislab.spatial.core.model.HintStage
import com.genesislab.spatial.core.model.OrbInstance
import com.genesislab.spatial.core.persistence.LoadResult
import com.genesislab.spatial.core.persistence.LoadStatus
import com.genesislab.spatial.core.persistence.SaveRepository
import com.genesislab.spatial.core.persistence.SavedProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Callable
import java.util.concurrent.Executors

class GameStoreAndHintTest {
    private val catalog = productionCatalog()
    private val hints = HintEngine(catalog)
    private var store = GameStore(catalog)
    private var serial = 0
    private fun op() = "op_${++serial}"
    private fun spawn(id: String): OrbInstance = checkNotNull(store.spawnOrb(id))

    private fun craft(a: String, b: String): OrbInstance {
        val first = spawn(a)
        val second = spawn(b)
        assertNotEquals(first.instanceId, second.instanceId)
        val result = checkNotNull(store.combine(first.instanceId, second.instanceId, op()))
        val event = store.snapshot.lastEvent as GameEvent.CombineSuccess
        assertEquals(result, event.result)
        assertEquals(catalog.lookup(a, b)?.result, result.elementId)
        assertFalse(first in store.snapshot.activeOrbs || second in store.snapshot.activeOrbs)
        return result
    }

    private fun inject(orb: OrbInstance) = store.injectIntoWorld(orb.instanceId, op())

    private fun playSlice() {
        assertTrue(inject(spawn("water")) is GameEvent.WorldEvolved)
        for (recipe in catalog.primary.take(12)) {
            val stage = store.snapshot.worldStage
            val orb = craft(recipe.a, recipe.b)
            assertEquals(recipe.result, orb.elementId)
            assertEquals(stage, store.snapshot.worldStage)
            if (orb.elementId == catalog.nextMilestoneAfter(store.snapshot.completedMilestones)) {
                assertEquals(HintStage.READY_TO_INJECT, hints.hint(store.snapshot).stage)
                val event = inject(orb)
                if (orb.elementId == "cosmos") assertTrue(event is GameEvent.FinaleTriggered)
                else assertTrue(event is GameEvent.WorldEvolved)
                assertEquals(stage + 1, store.snapshot.worldStage)
            } else {
                store.removeOrb(orb.instanceId)
            }
            assertTrue(store.snapshot.activeOrbs.isEmpty())
        }
        assertEquals(7, store.snapshot.worldStage)
        assertEquals(catalog.milestones, store.snapshot.completedMilestones)
        assertTrue(store.snapshot.showFinale)
    }

    @Test
    fun coldStartAndBaseEmitterCannotUnlockUnknownElements() {
        val initial = store.snapshot
        assertEquals(0L, initial.revision)
        assertEquals(BASE_IDS, initial.discoveredIds)
        assertEquals(0, initial.worldStage)
        assertTrue(initial.activeOrbs.isEmpty() && initial.history.isEmpty())
        assertFalse(initial.showFinale || initial.isDemoSession)
        assertNull(initial.lastEvent)
        assertEquals("water", hints.hint(initial).targetElementId)
        store.replayFinale()
        assertSame(initial, store.snapshot)
        assertNull(store.spawnOrb("life"))
        assertNull(store.spawnOrb("unknown", fromBaseEmitter = true))
        val water = checkNotNull(store.spawnOrb("water", fromBaseEmitter = true))
        assertEquals("orb_water_0001", water.instanceId)
        assertTrue((store.snapshot.lastEvent as GameEvent.OrbSpawned).fromBaseEmitter)
        assertEquals(listOf(water), store.snapshot.activeOrbs)
        assertTrue(initial.activeOrbs.isEmpty())
        assertEquals(0, store.snapshot.worldStage)
    }

    @Test
    fun twelveStepSliceUsesDistinctSelfPairsAndFinaleIsReversible() {
        playSlice()
        val finished = store.snapshot
        assertEquals(16, finished.discoveredIds.size)
        assertEquals(catalog.primary.take(12).map { it.result }, finished.history.reversed().map { it.resultElementId })
        assertEquals(listOf("galaxy", "star"), finished.history.filter {
            it.firstElementId == it.secondElementId
        }.map { it.resultElementId })
        assertTrue(finished.history.all { it.isFirstDiscovery })
        assertEquals(HintStage.CLUE, hints.hint(finished).stage)
        assertEquals("lightning", hints.hint(finished, 2).resultElementId)
        store.dismissFinale()
        assertEquals(7, store.snapshot.worldStage)
        assertFalse(store.snapshot.showFinale)
        assertTrue(store.snapshot.lastEvent is GameEvent.FinaleDismissed)
        store.replayFinale()
        assertTrue(store.snapshot.showFinale)
        assertTrue(store.snapshot.lastEvent is GameEvent.FinaleTriggered)
        assertEquals(finished.completedMilestones, store.snapshot.completedMilestones)
    }

    @Test
    fun oracleAloneGuidesAllFortyDiscoveriesAndAllSevenInjections() {
        repeat(36 + 7) {
            val state = store.snapshot
            val full = hints.hint(state, 2)
            assertEquals(full, hints.hint(state, 2))
            val next = catalog.nextMilestoneAfter(state.completedMilestones)
            if (next != null && next in state.discoveredIds) {
                assertEquals(HintStage.READY_TO_INJECT, full.stage)
                assertEquals(next, full.targetElementId)
                assertEquals(full, hints.hint(state, 0))
                inject(spawn(next))
            } else {
                val clue = hints.hint(state, 0)
                val one = hints.hint(state, 1)
                assertEquals(HintStage.CLUE, clue.stage)
                assertNull(clue.firstElementId)
                assertNull(clue.secondElementId)
                assertEquals(HintStage.REVEAL_ONE, one.stage)
                assertEquals(full.firstElementId, one.firstElementId)
                assertNull(one.secondElementId)
                assertEquals(HintStage.REVEAL_BOTH, full.stage)
                val a = checkNotNull(full.firstElementId)
                val b = checkNotNull(full.secondElementId)
                assertTrue(a in state.discoveredIds && b in state.discoveredIds)
                assertFalse(checkNotNull(full.resultElementId) in state.discoveredIds)
                assertFalse(clue.message.contains(catalog.elements.getValue(a).nameZh))
                assertFalse(clue.message.contains(catalog.elements.getValue(b).nameZh))
                val result = craft(a, b)
                assertEquals(full.resultElementId, result.elementId)
                store.clearTable()
            }
        }
        assertEquals(catalog.elements.keys, store.snapshot.discoveredIds)
        assertEquals(7, store.snapshot.worldStage)
        assertEquals(HintStage.ALL_COMPLETE, hints.hint(store.snapshot).stage)
        assertEquals(20, store.snapshot.history.size)
    }

    @Test
    fun oracleChoosesNearestMainPrerequisiteThenPrimaryOverAnAvailableAlternative() {
        inject(spawn("water"))
        craft("water", "fire")
        val mud = hints.hint(store.snapshot, 2)
        assertEquals("island", mud.targetElementId)
        assertEquals("mud", mud.resultElementId)
        assertEquals("water", mud.firstElementId)
        assertEquals("earth", mud.secondElementId)
        craft("earth", "steam")
        assertEquals("island", hints.hint(store.snapshot, 2).resultElementId)
        assertEquals(1, store.snapshot.worldStage)
    }

    @Test
    fun allRecipesWorkInReverseOrderAndHistoryKeepsNewestTwenty() {
        val remaining = catalog.primary.toMutableList()
        while (remaining.isNotEmpty()) {
            val available = remaining.filter {
                it.a in store.snapshot.discoveredIds && it.b in store.snapshot.discoveredIds
            }
            assertTrue(available.isNotEmpty())
            for (rule in available) {
                assertEquals(rule.result, craft(rule.b, rule.a).elementId)
                assertTrue(store.snapshot.history.first().isFirstDiscovery)
                store.clearTable()
                remaining.remove(rule)
            }
        }
        assertEquals(catalog.elements.keys, store.snapshot.discoveredIds)
        assertEquals(HintStage.READY_TO_INJECT, hints.hint(store.snapshot).stage)
        for (rule in catalog.alternate) {
            assertEquals(rule.result, craft(rule.b, rule.a).elementId)
            store.clearTable()
        }
        val history = store.snapshot.history
        assertEquals(20, history.size)
        assertEquals(catalog.alternate.takeLast(20).reversed().map { it.result }, history.map { it.resultElementId })
        assertTrue(history.none { it.isFirstDiscovery })
        assertTrue(history.zipWithNext().all { (recent, earlier) -> recent.id > earlier.id })
        assertEquals(0, store.snapshot.worldStage)
    }

    @Test
    fun invalidPairsAndUnavailableInstancesLeaveTableAndHistoryUntouched() {
        val wind = spawn("wind")
        val fire = spawn("fire")
        val before = store.snapshot
        for (second in listOf(wind.instanceId, fire.instanceId, "missing")) {
            assertNull(store.combine(wind.instanceId, second, op()))
            assertTrue(store.snapshot.lastEvent is GameEvent.CombineRejected)
            assertEquals(before.activeOrbs, store.snapshot.activeOrbs)
            assertEquals(before.discoveredIds, store.snapshot.discoveredIds)
            assertTrue(store.snapshot.history.isEmpty())
        }
    }

    @Test
    fun duplicateCommandsAcrossWindowsAreNoOpsEvenWithFreshInstances() {
        val a = spawn("fire")
        val b = spawn("fire")
        val pool = Executors.newFixedThreadPool(4)
        try {
            val results = pool.invokeAll(List(12) {
                Callable { store.combine(a.instanceId, b.instanceId, "shared") }
            })
            assertEquals(1, results.count { it.get() != null })
        } finally {
            pool.shutdownNow()
        }
        assertEquals(1, store.snapshot.history.size)
        val water = spawn("water")
        val earth = spawn("earth")
        val before = store.snapshot
        assertNull(store.combine(water.instanceId, earth.instanceId, "shared"))
        assertNull(store.injectIntoWorld(water.instanceId, "shared"))
        assertSame(before, store.snapshot)
        store.injectIntoWorld(water.instanceId, "inject_once")
        val after = store.snapshot
        store.injectIntoWorld(water.instanceId, "inject_once")
        assertSame(after, store.snapshot)
        assertEquals(1, after.worldStage)
    }

    @Test
    fun ninthOrbIsRejectedAndOnlyFreedSlotsAreReused() {
        val orbs = List(8) { spawn("water") }
        assertEquals((0..7).toList(), orbs.map { it.slotIndex })
        assertEquals(8, orbs.map { it.instanceId }.distinct().size)
        assertNull(store.spawnOrb("fire"))
        assertTrue(store.snapshot.lastEvent is GameEvent.WorkbenchFull)
        assertEquals(orbs, store.snapshot.activeOrbs)
        store.removeOrb(orbs[3].instanceId)
        val replacement = spawn("water")
        assertEquals(3, replacement.slotIndex)
        assertFalse(replacement in orbs)
        store.clearTable()
        assertTrue(store.snapshot.lastEvent is GameEvent.TableCleared)
        assertTrue(store.snapshot.activeOrbs.isEmpty())
    }

    @Test
    fun prematureMilestoneRetainsOrbAndNamesMissingInjection() {
        craft("water", "earth")
        val island = craft("mud", "earth")
        val before = store.snapshot.activeOrbs
        val event = inject(island) as GameEvent.InjectionNeedsPrerequisite
        assertEquals("water", event.requiredElementId)
        assertTrue(store.snapshot.statusMessage.contains("水"))
        assertEquals(before, store.snapshot.activeOrbs)
        assertEquals(0, store.snapshot.worldStage)
        inject(spawn("water"))
        inject(island)
        assertEquals(2, store.snapshot.worldStage)
    }

    @Test
    fun bonusesNeedASeaAreOneShotAndNeverTriggerFinale() {
        val star = craft("fire", "fire")
        assertTrue(inject(star) is GameEvent.InjectionNeedsPrerequisite)
        assertTrue(star in store.snapshot.activeOrbs)
        inject(spawn("water"))
        assertTrue(inject(star) is GameEvent.BonusWorldEffectActivated)
        assertFalse(star in store.snapshot.activeOrbs)
        val duplicate = spawn("star")
        assertNull(inject(duplicate))
        assertTrue(duplicate in store.snapshot.activeOrbs)
        inject(craft("star", "star"))
        assertEquals(setOf("star_orbit", "galaxy_orbit"), store.snapshot.bonusEffects)
        assertEquals(1, store.snapshot.worldStage)
        assertFalse(store.snapshot.showFinale)
    }

    @Test
    fun demoAndDemoResetNeverTouchRepositoryAndRestoreExactSession() {
        val repository = CountingRepository()
        store = GameStore(catalog, repository)
        val water = spawn("water")
        store.injectIntoWorld(water.instanceId, "original")
        val fire = spawn("fire")
        store.awaitPendingSaves()
        val original = store.snapshot
        val calls = repository.calls
        val demo = store.startDemoSession()
        assertTrue(demo.isDemoSession)
        assertNotEquals(original.sessionId, demo.sessionId)
        assertSame(demo, store.startDemoSession())
        assertEquals(0, demo.worldStage)
        assertTrue(demo.activeOrbs.isEmpty())
        playSlice()
        store.resetProgress()
        assertTrue(store.snapshot.isDemoSession)
        assertEquals(BASE_IDS, store.snapshot.discoveredIds)
        store.awaitPendingSaves()
        assertEquals(calls, repository.calls)
        assertSame(original, store.exitDemoSession())
        assertSame(original, store.exitDemoSession())
        assertFalse(store.snapshot.isDemoSession)
        assertEquals(listOf(fire), store.snapshot.activeOrbs)
        store.injectIntoWorld(fire.instanceId, "original")
        assertSame(original, store.snapshot)
        assertEquals(calls, repository.calls)
        store.resetProgress()
        assertEquals(1L, repository.generation)
        assertEquals(0, store.snapshot.worldStage)
        assertTrue(store.snapshot.lastEvent is GameEvent.ProgressReset)
    }

    @Test
    fun listenersSeeOrderedImmutableSnapshotsEvenOnReentrantCommands() {
        val received = mutableListOf<GameSnapshot>()
        val observer: (GameSnapshot) -> Unit = { received.add(it) }
        store.addListener { if (it.revision == 1L) store.spawnOrb("earth") }
        store.addListener(observer)
        spawn("water")
        store.removeListener(observer)
        store.clearTable()
        assertEquals(listOf(1L, 2L), received.map { it.revision })
        assertEquals(listOf(1, 2), received.map { it.activeOrbs.size })
        assertEquals(listOf(1L, 2L), received.map { it.lastEvent?.eventId })
        assertThrows(UnsupportedOperationException::class.java) {
            (received.first().activeOrbs as MutableList<OrbInstance>).clear()
        }
        assertThrows(UnsupportedOperationException::class.java) {
            (received.first().discoveredIds as MutableSet<String>).add("cosmos")
        }
        assertEquals(BASE_IDS, store.snapshot.discoveredIds)
    }

    @Test
    fun carouselAutoStocksSixOfEightWithSelfPairsProtectsLockedAndMilestoneAndSkipsDemo() {
        val repo = CountingRepository()
        store = GameStore(catalog, repo)
        val initialSaves = repo.calls

        // Initial auto-stock fills 6 of 8 slots (leaving 2 free slots for Oracle/Codex/emitters) without disk writes.
        assertTrue(store.cycleCarouselOrbs(targetCount = 6, replaceCount = 0, seed = 42L))
        val stocked = store.snapshot.activeOrbs
        assertEquals(6, stocked.size)
        assertEquals(6, stocked.map { it.slotIndex }.distinct().size)
        assertTrue(stocked.map { it.elementId }.containsAll(BASE_IDS))
        // Must include an A + A duplicate self-pair (e.g. water+water, fire+fire, or earth+earth) ready to craft!
        val counts = stocked.groupingBy { it.elementId }.eachCount()
        assertTrue(
            "Expected at least one craftable A + A self-pair on initial carousel: $counts",
            counts.any { (id, count) -> count >= 2 && catalog.lookup(id, id) != null },
        )
        // Oracle/Codex still have 2 free slots available.
        assertNotEquals(null, store.spawnOrb("water"))
        assertNotEquals(null, store.spawnOrb("fire"))
        assertEquals(8, store.snapshot.activeOrbs.size)
        store.awaitPendingSaves()
        assertEquals(initialSaves, repo.calls)

        // Single-orb removeOrb frees slot cleanly.
        val toRecycle = store.snapshot.activeOrbs.last()
        store.removeOrb(toRecycle.instanceId)
        assertEquals(7, store.snapshot.activeOrbs.size)
        assertFalse(store.snapshot.activeOrbs.any { it.instanceId == toRecycle.instanceId })

        // Locked orbs and next milestone ("island" after injecting water) are never removed during periodic cycling.
        store.clearTable()
        inject(spawn("water")) // worldStage = 1, nextMilestone = "island"
        craft("water", "earth") // mud
        val island = craft("mud", "earth") // island (next milestone!)
        val locked = spawn("fire")
        assertTrue(store.cycleCarouselOrbs(lockedInstanceIds = setOf(locked.instanceId), targetCount = 6, replaceCount = 0, seed = 7L))
        assertEquals(6, store.snapshot.activeOrbs.size)
        repeat(6) { round ->
            store.cycleCarouselOrbs(
                lockedInstanceIds = setOf(locked.instanceId),
                targetCount = 6,
                replaceCount = 2,
                seed = 100L + round,
            )
            val current = store.snapshot.activeOrbs
            assertEquals(6, current.size)
            assertTrue("Locked orb must survive cycling", current.any { it.instanceId == locked.instanceId })
            assertTrue("Next milestone orb must survive cycling", current.any { it.instanceId == island.instanceId })
        }

        // No-op in Demo session.
        store.startDemoSession()
        assertFalse(store.cycleCarouselOrbs(targetCount = 6, replaceCount = 0, seed = 1L))
        assertTrue(store.snapshot.activeOrbs.isEmpty())
        store.exitDemoSession()
    }

    private class CountingRepository : SaveRepository {
        var calls = 0
        override var generation = 0L
        override fun load(accept: (SavedProgress) -> Boolean): LoadResult {
            calls++
            return LoadResult(SavedProgress(), LoadStatus.NEW)
        }
        override fun save(progress: SavedProgress, expectedGeneration: Long): Boolean {
            calls++
            return true
        }
        override fun reset() {
            calls++
            generation++
        }
    }
}
