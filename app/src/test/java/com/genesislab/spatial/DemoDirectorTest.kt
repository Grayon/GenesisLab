package com.genesislab.spatial

import com.genesislab.spatial.core.DemoDirector
import com.genesislab.spatial.core.alchemy.GameStore
import com.genesislab.spatial.core.model.BASE_IDS
import com.genesislab.spatial.core.model.OrbInstance
import com.genesislab.spatial.core.persistence.LoadResult
import com.genesislab.spatial.core.persistence.LoadStatus
import com.genesislab.spatial.core.persistence.SaveRepository
import com.genesislab.spatial.core.persistence.SavedProgress
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class DemoDirectorTest {
    private val repository = RecordingRepository()
    private val store = GameStore(productionCatalog(), repository)
    private val director = DemoDirector(store)
    private val injections = mutableListOf<String>()
    private val flights = mutableListOf<String>()
    private var elapsed = 0L
    private var selected: OrbInstance? = null

    // Replace only the clock and the 3D flight. Every command still uses the production store.
    private val scene = object : DemoDirector.Scene {
        override fun spawn(element: String) = store.spawnOrb(element, element in BASE_IDS)
        override fun select(orb: OrbInstance): Boolean {
            selected = orb
            return orb in store.snapshot.activeOrbs
        }
        override suspend fun fly(first: OrbInstance, second: OrbInstance?): Boolean {
            assertEquals(selected, first)
            assertNotEquals(first, second)
            selected = null
            elapsed += 360L
            val commandId = "flight_$elapsed"
            if (second == null) {
                injections.add(first.elementId)
                return store.injectIntoWorld(first.instanceId, commandId) != null
            }
            flights.add("${first.elementId}+${second.elementId}")
            return store.combine(first.instanceId, second.instanceId, commandId) != null
        }
    }

    @Test
    fun allNineteenFlightsReachAndHoldTheFinale() = runBlocking {
        director.start()
        assertEquals(0, store.snapshot.worldStage)
        director.play(scene) { elapsed += it }
        val finale = store.snapshot
        assertEquals(listOf("water+earth", "mud+earth", "water+fire", "steam+wind", "cloud+water",
            "earth+rain", "plant+water", "life+earth", "human+island", "fire+fire", "star+star",
            "galaxy+village"), flights)
        assertEquals(listOf("water", "island", "rain", "plant", "life", "village", "cosmos"), injections)
        assertEquals(injections, finale.completedMilestones)
        assertTrue(elapsed in 28_000L..32_000L)
        assertEquals(7, finale.worldStage)
        assertTrue(finale.isDemoSession && finale.showFinale && finale.activeOrbs.isEmpty())
        assertEquals(12, finale.history.count { it.isFirstDiscovery })
        director.exit()
        assertFalse(store.snapshot.isDemoSession)
    }

    @Test
    fun restoresTheExactLiveTableAndNeverWritesDemoProgress() = runBlocking {
        val water = checkNotNull(store.spawnOrb("water"))
        store.injectIntoWorld(water.instanceId, "before")
        store.spawnOrb("fire")
        store.awaitPendingSaves()
        val original = store.snapshot
        val saves = repository.writes.toList()
        assertEquals(1, saves.size)
        director.start()
        director.play(scene) { elapsed += it }
        director.exit()
        store.awaitPendingSaves()
        assertSame(original, store.snapshot)
        assertEquals(saves, repository.writes)
        assertEquals(0L, repository.generation)
        assertEquals(1, repository.loads)
    }

    @Test
    fun exitDuringAnticipationCannotCommitALateFlight() = runBlocking {
        val original = store.snapshot
        director.start()
        val failure = runCatching {
            director.play(scene) { if (injections.isNotEmpty() && selected != null) director.exit() }
        }.exceptionOrNull()
        assertTrue(failure is IllegalStateException)
        assertEquals(listOf("water"), injections)
        assertTrue(flights.isEmpty())
        assertSame(original, store.snapshot)
        store.awaitPendingSaves()
        assertTrue(repository.writes.isEmpty())
    }

    private class RecordingRepository : SaveRepository {
        val writes = mutableListOf<SavedProgress>()
        var loads = 0
        override var generation = 0L
        override fun load(accept: (SavedProgress) -> Boolean): LoadResult {
            loads++
            return LoadResult(SavedProgress(), LoadStatus.NEW)
        }
        override fun save(progress: SavedProgress, expectedGeneration: Long): Boolean {
            writes.add(progress)
            return true
        }
        override fun reset() { generation++ }
    }
}
