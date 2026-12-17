package com.genesislab.spatial

import com.genesislab.spatial.core.alchemy.GameStore
import com.genesislab.spatial.core.model.BASE_IDS
import com.genesislab.spatial.core.model.SynthesisRecord
import com.genesislab.spatial.core.persistence.FileSaveRepository
import com.genesislab.spatial.core.persistence.LoadStatus
import com.genesislab.spatial.core.persistence.SaveRepository
import com.genesislab.spatial.core.persistence.SavedProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class SaveRepositoryTest {
    @get:Rule
    val temp = TemporaryFolder()

    private val file get() = File(temp.root, "progress/save.json")
    private val backup get() = File("${file.path}.bak")
    private val progress = SavedProgress(
        revision = 9,
        discoveredIds = BASE_IDS + "star",
        completedMilestones = listOf("water"),
        bonusEffects = setOf("star_orbit"),
        history = listOf(SynthesisRecord(6L, "fire", "fire", "star", true, 1_800_000_000_123L)),
    )

    @Test
    fun fullRoundTripSurvivesReopenAndLeavesNoTempFiles() {
        val repository = FileSaveRepository(file)
        assertEquals(LoadStatus.NEW, repository.load().status)
        assertTrue(repository.save(progress))
        val loaded = FileSaveRepository(file).load()
        assertEquals(LoadStatus.PRIMARY, loaded.status)
        assertEquals(progress, loaded.progress)
        assertFalse(File("${file.path}.tmp").exists())
        assertFalse(File("${backup.path}.tmp").exists())
        assertFalse(repository.save(progress.copy(revision = 8)))
        assertEquals(progress, repository.load().progress)
    }

    @Test
    fun truncatedPrimaryRestoresLastGoodBackupAndRepairsMain() {
        val repository = FileSaveRepository(file)
        repository.save(progress)
        repository.save(progress.copy(revision = 10, discoveredIds = progress.discoveredIds + "mud"))
        file.writeText(file.readText().take(30))
        val recovered = FileSaveRepository(file).load()
        assertEquals(LoadStatus.RECOVERED_BACKUP, recovered.status)
        assertEquals(progress, recovered.progress)
        assertEquals(LoadStatus.PRIMARY, repository.load().status)
        assertEquals(progress, repository.load().progress)
        assertTrue(backup.isFile)
    }

    @Test
    fun invalidSchemaOrMilestoneOrderFallsBackToBackup() {
        val repository = FileSaveRepository(file)
        repository.save(progress)
        repository.save(progress.copy(revision = 10))
        file.writeText(file.readText().replace("\"schemaVersion\":1", "\"schemaVersion\":99"))
        assertEquals(LoadStatus.RECOVERED_BACKUP, repository.load().status)
        file.writeText(file.readText().replace("[\"water\"]", "[\"star\"]"))
        assertEquals(LoadStatus.RECOVERED_BACKUP, repository.load().status)
    }

    @Test
    fun bothFilesDamagedReturnsSafeNewProgressAndDiagnostic() {
        val repository = FileSaveRepository(file)
        repository.save(progress)
        repository.save(progress.copy(revision = 10))
        file.writeText("{")
        backup.writeText("{}")
        val loaded = repository.load()
        assertEquals(LoadStatus.CORRUPT, loaded.status)
        assertEquals(SavedProgress(), loaded.progress)
        val store = GameStore(productionCatalog(), repository)
        assertTrue(store.snapshot.statusMessage.contains("存档"))
        assertEquals(BASE_IDS, store.snapshot.discoveredIds)
        assertEquals(0, store.snapshot.worldStage)
        assertTrue(repository.save(progress))
        assertEquals(progress, repository.load().progress)
    }

    @Test
    fun incompatibleHighRevisionCannotBlockOrContaminateFreshProgress() {
        val catalog = productionCatalog()
        val repository = FileSaveRepository(file)
        val incompatible = progress.copy(revision = 999, discoveredIds = progress.discoveredIds + "unknown")
        assertTrue(repository.save(incompatible))
        val store = GameStore(catalog, repository)
        assertEquals(BASE_IDS, store.snapshot.discoveredIds)
        val water = checkNotNull(store.spawnOrb("water"))
        store.injectIntoWorld(water.instanceId, "fresh_sea")
        store.awaitPendingSaves()
        assertNull(store.lastSaveError)
        val loaded = FileSaveRepository(file).load()
        assertEquals(store.snapshot.revision, loaded.progress.revision)
        assertEquals(listOf("water"), loaded.progress.completedMilestones)
        file.writeText("{")
        val recovered = repository.load()
        assertEquals(LoadStatus.RECOVERED_BACKUP, recovered.status)
        assertEquals(loaded.progress, recovered.progress)
    }

    @Test
    fun resetRejectsDelayedWriteEvenWhenItHasHigherRevisionThanTheNewSave() {
        val repository = FileSaveRepository(file)
        val old = repository.generation
        repository.save(progress)
        repository.reset()
        assertEquals(old + 1, repository.generation)
        assertFalse(file.exists() || backup.exists())
        assertFalse(repository.save(progress, old))
        assertEquals(LoadStatus.NEW, repository.load().status)
        val fresh = SavedProgress(revision = 1)
        assertTrue(repository.save(fresh))
        assertFalse(repository.save(progress, old))
        assertEquals(fresh, repository.load().progress)
    }

    @Test
    fun storeCapturesGenerationBeforeSchedulingAndOldWriterCannotUndoReset() {
        val onDisk = FileSaveRepository(file)
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val delayed = object : SaveRepository by onDisk {
            override fun save(progress: SavedProgress, expectedGeneration: Long): Boolean {
                started.countDown()
                check(release.await(5, TimeUnit.SECONDS))
                return onDisk.save(progress, expectedGeneration)
            }
        }
        val store = GameStore(productionCatalog(), delayed)
        val water = checkNotNull(store.spawnOrb("water"))
        store.injectIntoWorld(water.instanceId, "water")
        try {
            assertTrue(started.await(5, TimeUnit.SECONDS))
            val a = checkNotNull(store.spawnOrb("fire"))
            val b = checkNotNull(store.spawnOrb("fire"))
            store.combine(a.instanceId, b.instanceId, "queued")
            store.resetProgress()
        } finally {
            release.countDown()
        }
        store.awaitPendingSaves()
        assertNull(store.lastSaveError)
        assertEquals(LoadStatus.NEW, onDisk.load().status)
        assertEquals(0, store.snapshot.worldStage)
        assertEquals(BASE_IDS, store.snapshot.discoveredIds)
    }

    @Test
    fun failedWriteKeepsTheGamePlayableAndTheNextSaveIncludesAllChanges() {
        val onDisk = FileSaveRepository(file)
        val flaky = object : SaveRepository by onDisk {
            var failOnce = true
            override fun save(progress: SavedProgress, expectedGeneration: Long): Boolean {
                if (failOnce) {
                    failOnce = false
                    throw IOException("disk full")
                }
                return onDisk.save(progress, expectedGeneration)
            }
        }
        val store = GameStore(productionCatalog(), flaky)
        val water = checkNotNull(store.spawnOrb("water"))
        store.injectIntoWorld(water.instanceId, "sea")
        store.awaitPendingSaves()
        assertTrue(store.lastSaveError is IOException)
        assertEquals(1, store.snapshot.worldStage)
        assertFalse(file.exists())

        val a = checkNotNull(store.spawnOrb("water"))
        val b = checkNotNull(store.spawnOrb("earth"))
        store.combine(a.instanceId, b.instanceId, "mud")
        store.awaitPendingSaves()
        assertNull(store.lastSaveError)
        val saved = onDisk.load().progress
        assertEquals(listOf("water"), saved.completedMilestones)
        assertEquals("mud", saved.history.single().resultElementId)
    }

    @Test
    fun coldRestartRestoresProgressAndEffectsWithoutTransientOrbsOrEvents() {
        val catalog = productionCatalog()
        val repository = FileSaveRepository(file)
        val store = GameStore(catalog, repository)
        val water = checkNotNull(store.spawnOrb("water"))
        store.injectIntoWorld(water.instanceId, "sea")
        val first = checkNotNull(store.spawnOrb("fire"))
        val second = checkNotNull(store.spawnOrb("fire"))
        val star = checkNotNull(store.combine(first.instanceId, second.instanceId, "star"))
        store.injectIntoWorld(star.instanceId, "orbit")
        val durable = store.snapshot
        store.spawnOrb("wind")
        store.awaitPendingSaves()
        assertNull(store.lastSaveError)

        val restored = GameStore(catalog, FileSaveRepository(file)).snapshot
        assertEquals(durable.revision, restored.revision)
        assertEquals(durable.discoveredIds, restored.discoveredIds)
        assertEquals(durable.completedMilestones, restored.completedMilestones)
        assertEquals(1, restored.worldStage)
        assertEquals(setOf("star_orbit"), restored.bonusEffects)
        assertEquals(durable.history, restored.history)
        assertTrue(restored.activeOrbs.isEmpty())
        assertFalse(restored.showFinale)
        assertNull(restored.lastEvent)
    }
}
