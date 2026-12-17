package com.genesislab.spatial.core.persistence

import com.genesislab.spatial.core.json.MiniJson
import com.genesislab.spatial.core.json.boolean
import com.genesislab.spatial.core.json.int
import com.genesislab.spatial.core.json.jsonArray
import com.genesislab.spatial.core.json.jsonObject
import com.genesislab.spatial.core.json.jsonString
import com.genesislab.spatial.core.json.long
import com.genesislab.spatial.core.json.strings
import com.genesislab.spatial.core.model.BASE_IDS
import com.genesislab.spatial.core.model.HISTORY_LIMIT
import com.genesislab.spatial.core.model.SynthesisRecord
import com.genesislab.spatial.core.model.WorldStage
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.util.concurrent.atomic.AtomicLong

data class SavedProgress(
    val schemaVersion: Int = 1,
    val contentVersion: Int = 1,
    val revision: Long = 0,
    val discoveredIds: Set<String> = BASE_IDS,
    val completedMilestones: List<String> = emptyList(),
    val bonusEffects: Set<String> = emptySet(),
    val history: List<SynthesisRecord> = emptyList(),
) {
    init {
        require(schemaVersion == 1 && contentVersion > 0) { "Invalid save version" }
        require(revision in 0 until Long.MAX_VALUE) { "Invalid revision" }
        require(discoveredIds.containsAll(BASE_IDS)) { "Missing base elements" }
        require(completedMilestones == WorldStage.milestones.take(completedMilestones.size)) {
            "Invalid milestone prefix"
        }
        require(discoveredIds.containsAll(completedMilestones)) { "Undiscovered milestone" }
        require(bonusEffects.isEmpty() || completedMilestones.isNotEmpty()) { "Effect before first injection" }
        require(history.size <= HISTORY_LIMIT && history.map { it.id }.distinct().size == history.size) {
            "Invalid synthesis history"
        }
        require(history.all {
            it.firstElementId in discoveredIds && it.secondElementId in discoveredIds &&
                it.resultElementId in discoveredIds
        }) { "Undiscovered element in history" }
    }
}

enum class LoadStatus { NEW, PRIMARY, RECOVERED_BACKUP, CORRUPT }

data class LoadResult(val progress: SavedProgress, val status: LoadStatus)

interface SaveRepository {
    val generation: Long

    /** The caller can also reject structurally valid saves incompatible with its current catalog. */
    fun load(accept: (SavedProgress) -> Boolean = { true }): LoadResult

    /** Capture generation before enqueueing a delayed write. False means it was superseded. */
    fun save(progress: SavedProgress, expectedGeneration: Long = generation): Boolean
    fun reset()
}

/** One repository per save path. All moves stay in the same directory and filesystem. */
class FileSaveRepository(saveFile: File) : SaveRepository {
    private val main = saveFile.absoluteFile
    private val backup = File("${main.path}.bak")
    private val temp = File("${main.path}.tmp")
    private val backupTemp = File("${backup.path}.tmp")
    private val resetGeneration = AtomicLong()
    private val commitLock = Any()
    // Only a version accepted by load() may block older revisions or become the next backup.
    private var baseline: DiskVersion? = null
    private data class DiskVersion(val revision: Long, val bytes: ByteArray?)

    override val generation: Long get() = resetGeneration.get()

    @Synchronized
    override fun load(accept: (SavedProgress) -> Boolean): LoadResult = synchronized(commitLock) {
        val current = read(main)?.takeIf(accept)
        if (current != null) {
            baseline = DiskVersion(current.revision, encode(current))
            return@synchronized LoadResult(current, LoadStatus.PRIMARY)
        }
        val previous = read(backup)?.takeIf(accept)
        if (previous != null) {
            val bytes = encode(previous)
            baseline = DiskVersion(previous.revision, bytes)
            // Leave the known-good backup intact even if the primary cannot be repaired.
            try {
                writeSynced(temp, bytes)
                replace(temp, main)
            } catch (_: IOException) {
                temp.delete()
            }
            return@synchronized LoadResult(previous, LoadStatus.RECOVERED_BACKUP)
        }

        val status = if (main.exists() || backup.exists()) LoadStatus.CORRUPT else LoadStatus.NEW
        baseline = DiskVersion(0, null)
        LoadResult(SavedProgress(), status)
    }

    @Synchronized
    override fun save(progress: SavedProgress, expectedGeneration: Long): Boolean {
        val previous = synchronized(commitLock) {
            if (expectedGeneration != generation) return false
            if (baseline == null) load()
            checkNotNull(baseline)
        }
        if (previous.revision > progress.revision) return false
        Files.createDirectories(main.toPath().parent)
        val bytes = encode(progress)
        try {
            writeSynced(temp, bytes)
            // Stage both files without removing the live primary. A reset may win during fsync.
            writeSynced(backupTemp, previous.bytes ?: bytes)
            return synchronized(commitLock) {
                if (expectedGeneration != generation) return@synchronized false
                replace(backupTemp, backup)
                replace(temp, main)
                baseline = DiskVersion(progress.revision, bytes)
                true
            }
        } finally {
            temp.delete()
            backupTemp.delete()
        }
    }

    override fun reset() {
        synchronized(commitLock) {
            resetGeneration.incrementAndGet()
            Files.deleteIfExists(backup.toPath())
            Files.deleteIfExists(main.toPath())
            baseline = DiskVersion(0, null)
        }
    }

    private fun read(file: File): SavedProgress? {
        if (!file.isFile) return null
        return try {
            decode(file.readBytes().decodeToString(throwOnInvalidSequence = true))
        } catch (_: IOException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: ArithmeticException) {
            null
        }
    }

    private fun writeSynced(file: File, bytes: ByteArray) {
        FileOutputStream(file).use {
            it.write(bytes)
            it.fd.sync()
        }
    }

    private fun replace(from: File, to: File) {
        Files.move(from.toPath(), to.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    }

    private fun encode(progress: SavedProgress): ByteArray = MiniJson.stringify(
        mapOf(
            "schemaVersion" to progress.schemaVersion,
            "contentVersion" to progress.contentVersion,
            "revision" to progress.revision,
            "discoveredIds" to progress.discoveredIds,
            "completedMilestones" to progress.completedMilestones,
            "bonusEffects" to progress.bonusEffects,
            "history" to progress.history.map { record ->
                mapOf(
                    "id" to record.id,
                    "firstElementId" to record.firstElementId,
                    "secondElementId" to record.secondElementId,
                    "resultElementId" to record.resultElementId,
                    "isFirstDiscovery" to record.isFirstDiscovery,
                    "timestampMs" to record.timestampMs,
                )
            },
        ),
    ).toByteArray(Charsets.UTF_8)

    private fun decode(text: String): SavedProgress {
        val root = MiniJson.parse(text).jsonObject("progress")
        return SavedProgress(
            schemaVersion = root.int("schemaVersion"),
            contentVersion = root.int("contentVersion"),
            revision = root.long("revision"),
            discoveredIds = root.strings("discoveredIds").toSet(),
            completedMilestones = root.strings("completedMilestones"),
            bonusEffects = root.strings("bonusEffects").toSet(),
            history = root["history"].jsonArray("history").mapIndexed { index, item ->
                val record = item.jsonObject("history[$index]")
                SynthesisRecord(
                    id = record.long("id"),
                    firstElementId = record["firstElementId"].jsonString("firstElementId"),
                    secondElementId = record["secondElementId"].jsonString("secondElementId"),
                    resultElementId = record["resultElementId"].jsonString("resultElementId"),
                    isFirstDiscovery = record.boolean("isFirstDiscovery"),
                    timestampMs = record.long("timestampMs"),
                )
            },
        )
    }
}
