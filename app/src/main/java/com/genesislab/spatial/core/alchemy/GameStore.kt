package com.genesislab.spatial.core.alchemy

import com.genesislab.spatial.core.model.BASE_IDS
import com.genesislab.spatial.core.model.GameEvent
import com.genesislab.spatial.core.model.GameSnapshot
import com.genesislab.spatial.core.model.HISTORY_LIMIT
import com.genesislab.spatial.core.model.ORB_LIMIT
import com.genesislab.spatial.core.model.OrbInstance
import com.genesislab.spatial.core.model.SynthesisRecord
import com.genesislab.spatial.core.model.WorldStage
import com.genesislab.spatial.core.persistence.LoadStatus
import com.genesislab.spatial.core.persistence.SaveRepository
import com.genesislab.spatial.core.persistence.SavedProgress
import java.util.ArrayDeque
import java.util.Collections
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * Serializes commands from all windows. Observers run in commit order outside the state lock.
 * The scene owns thread dispatch for Entity mutations. Only durable game changes enqueue I/O.
 */
class GameStore(
    val catalog: RecipeCatalog,
    private val saveRepository: SaveRepository? = null,
) {
    private val lock = Any()
    private val listeners = linkedSetOf<(GameSnapshot) -> Unit>()
    private val notifications = ArrayDeque<Notification>()
    private var notifying = false
    private var eventSequence = 0L
    private var instanceSequence = 0L
    private var operationIds = mutableSetOf<String>()
    private var suspendedSession: SuspendedSession? = null

    @Volatile
    var snapshot: GameSnapshot = restore()
        private set

    @Volatile
    var lastSaveError: Exception? = null
        private set

    fun addListener(listener: (GameSnapshot) -> Unit) {
        synchronized(lock) { listeners.add(listener) }
    }

    fun removeListener(listener: (GameSnapshot) -> Unit) {
        synchronized(lock) { listeners.remove(listener) }
    }

    fun spawnOrb(elementId: String, fromBaseEmitter: Boolean = false): OrbInstance? = command {
        val state = snapshot
        if (elementId !in state.discoveredIds || (fromBaseEmitter && elementId !in BASE_IDS)) {
            publish("这里还不能取出该元素。")
            return@command null
        }
        if (state.activeOrbs.size >= ORB_LIMIT) {
            publish("实验台已满，请先合成或移走元素。", GameEvent.WorkbenchFull(++eventSequence))
            return@command null
        }
        val slot = (0 until ORB_LIMIT).first { index -> state.activeOrbs.none { it.slotIndex == index } }
        val orb = newOrb(elementId, slot)
        publish(
            "已取出${name(elementId)}。",
            GameEvent.OrbSpawned(++eventSequence, orb, fromBaseEmitter),
            state.copy(activeOrbs = state.activeOrbs + orb),
        )
        orb
    }

    fun combine(instanceA: String, instanceB: String, operationId: String): OrbInstance? = command {
        if (!operationIds.add(operationId)) return@command null
        val state = snapshot
        val a = state.findOrb(instanceA)
        val b = state.findOrb(instanceB)
        fun reject(reason: String): OrbInstance? {
            publish(reason, GameEvent.CombineRejected(++eventSequence, instanceA, instanceB, reason))
            return null
        }
        if (instanceA == instanceB) return@command reject("请选取两个不同的元素球。")
        if (a == null || b == null) return@command reject("所选元素球已离开实验台。")
        val recipe = catalog.lookup(a.elementId, b.elementId)
            ?: return@command reject("这两个元素暂时没有发生变化。")

        val result = newOrb(recipe.result, minOf(a.slotIndex, b.slotIndex))
        val firstDiscovery = recipe.result !in state.discoveredIds
        val record = SynthesisRecord(
            id = state.revision + 1,
            firstElementId = a.elementId,
            secondElementId = b.elementId,
            resultElementId = recipe.result,
            isFirstDiscovery = firstDiscovery,
            timestampMs = System.currentTimeMillis(),
        )
        publish(
            if (firstDiscovery) "首次发现${name(recipe.result)}！" else "合成了${name(recipe.result)}。",
            GameEvent.CombineSuccess(++eventSequence, a, b, result, record),
            state.copy(
                discoveredIds = state.discoveredIds + recipe.result,
                activeOrbs = state.activeOrbs - a - b + result,
                history = (listOf(record) + state.history).take(HISTORY_LIMIT),
            ),
            persist = true,
        )
        result
    }

    fun injectIntoWorld(instanceId: String, operationId: String): GameEvent? = command {
        if (!operationIds.add(operationId)) return@command null
        val state = snapshot
        val orb = state.findOrb(instanceId) ?: return@command null
        val id = orb.elementId
        val next = catalog.nextMilestoneAfter(state.completedMilestones)
        val effect = catalog.elements.getValue(id).bonusWorldEffect
        when {
            id == next -> {
                val stage = WorldStage.entries[state.worldStage + 1]
                val finale = stage == WorldStage.COSMOS
                val event = if (finale) {
                    GameEvent.FinaleTriggered(++eventSequence)
                } else {
                    GameEvent.WorldEvolved(++eventSequence, stage)
                }
                publish(
                    stage.descriptionZh,
                    event,
                    state.copy(
                        completedMilestones = state.completedMilestones + id,
                        worldStage = stage.index,
                        activeOrbs = state.activeOrbs - orb,
                        showFinale = finale,
                    ),
                    persist = true,
                )
            }
            next != null && (id in catalog.milestones.drop(state.worldStage) ||
                (effect != null && state.worldStage == 0)) -> {
                publish(
                    "请先将「${name(next)}」投入微缩世界。",
                    GameEvent.InjectionNeedsPrerequisite(++eventSequence, id, next),
                )
            }
            effect != null && effect !in state.bonusEffects -> {
                publish(
                    "${name(id)}为微缩世界增添了新的风景。",
                    GameEvent.BonusWorldEffectActivated(++eventSequence, effect),
                    state.copy(activeOrbs = state.activeOrbs - orb, bonusEffects = state.bonusEffects + effect),
                    persist = true,
                )
            }
            else -> publish("微缩世界暂时不需要${name(id)}。")
        }
        snapshot.lastEvent
    }

    fun removeOrb(instanceId: String) = command {
        val orb = snapshot.findOrb(instanceId) ?: return@command
        publish("已移走${name(orb.elementId)}。", state = snapshot.copy(activeOrbs = snapshot.activeOrbs - orb))
    }

    fun clearTable() = command {
        publish("已清空实验台。", GameEvent.TableCleared(++eventSequence), snapshot.copy(activeOrbs = emptyList()))
    }

    fun dismissFinale() = command {
        if (snapshot.showFinale) {
            publish("已回到实验台。", GameEvent.FinaleDismissed(++eventSequence), snapshot.copy(showFinale = false))
        }
    }

    fun replayFinale() = command {
        if (snapshot.worldStage == WorldStage.COSMOS.index && !snapshot.showFinale) {
            publish(
                WorldStage.COSMOS.descriptionZh,
                GameEvent.FinaleTriggered(++eventSequence),
                snapshot.copy(showFinale = true),
            )
        }
    }

    fun resetProgress() = command {
        if (!snapshot.isDemoSession) {
            try {
                saveRepository?.reset()
                lastSaveError = null
            } catch (error: Exception) {
                lastSaveError = error
                publish("重置存档失败，请重试。")
                return@command
            }
        }
        operationIds = mutableSetOf()
        publish(
            INITIAL_MESSAGE,
            GameEvent.ProgressReset(++eventSequence),
            initialState(demo = snapshot.isDemoSession),
        )
    }

    fun startDemoSession(): GameSnapshot = command {
        if (!snapshot.isDemoSession) {
            suspendedSession = SuspendedSession(snapshot, operationIds)
            operationIds = mutableSetOf()
            snapshot = initialState(demo = true)
        }
        snapshot
    }

    fun exitDemoSession(): GameSnapshot = command {
        suspendedSession?.let {
            operationIds = it.operations
            snapshot = it.state
            suspendedSession = null
        }
        snapshot
    }

    /** Blocking queue barrier for tests or a background lifecycle owner. */
    fun awaitPendingSaves() {
        saveQueue.submit(Runnable {}).get()
    }

    private fun GameSnapshot.findOrb(id: String) = activeOrbs.firstOrNull { it.instanceId == id }

    private fun name(id: String) = catalog.elements.getValue(id).nameZh

    private fun newOrb(elementId: String, slot: Int): OrbInstance {
        val serial = (++instanceSequence).toString().padStart(4, '0')
        return OrbInstance("orb_${elementId}_$serial", elementId, slot)
    }

    private fun restore(): GameSnapshot {
        val loaded = saveRepository?.load { progress ->
            progress.contentVersion == catalog.contentVersion &&
                catalog.elements.keys.containsAll(progress.discoveredIds) &&
                progress.discoveredIds.mapNotNull { catalog.elements[it]?.bonusWorldEffect }
                    .containsAll(progress.bonusEffects) &&
                progress.history.all {
                    it.id in 1L..progress.revision &&
                        catalog.lookup(it.firstElementId, it.secondElementId)?.result == it.resultElementId
                }
        } ?: return initialState()
        val message = when (loaded.status) {
            LoadStatus.NEW -> INITIAL_MESSAGE
            LoadStatus.PRIMARY -> "进度已恢复，已发现的元素可从图鉴取回。"
            LoadStatus.RECOVERED_BACKUP -> "主存档损坏，已从备份恢复进度。"
            LoadStatus.CORRUPT -> "存档与备份均不可用，已开启新实验。"
        }
        return initialState(progress = loaded.progress).copy(statusMessage = message)
    }

    private fun initialState(progress: SavedProgress = SavedProgress(), demo: Boolean = false) =
        GameSnapshot(
            revision = progress.revision,
            sessionId = sessionIds.incrementAndGet(),
            isDemoSession = demo,
            discoveredIds = progress.discoveredIds,
            activeOrbs = emptyList(),
            completedMilestones = progress.completedMilestones,
            worldStage = progress.completedMilestones.size,
            bonusEffects = progress.bonusEffects,
            history = progress.history,
            showFinale = false,
            lastEvent = null,
            statusMessage = INITIAL_MESSAGE,
        ).frozen()

    private fun publish(
        message: String,
        event: GameEvent? = null,
        state: GameSnapshot = snapshot,
        persist: Boolean = false,
    ) {
        val next = state.copy(
            revision = snapshot.revision + 1,
            lastEvent = event,
            statusMessage = message,
        ).frozen()
        snapshot = next
        if (persist && !next.isDemoSession && saveRepository != null) enqueueSave(saveRepository, next)
    }

    private fun enqueueSave(repository: SaveRepository, state: GameSnapshot) {
        val generation = repository.generation
        val progress = SavedProgress(
            contentVersion = catalog.contentVersion,
            revision = state.revision,
            discoveredIds = state.discoveredIds,
            completedMilestones = state.completedMilestones,
            bonusEffects = state.bonusEffects,
            history = state.history,
        )
        saveQueue.execute {
            val failure = try {
                check(repository.save(progress, generation)) { "Save revision ${progress.revision} was rejected" }
                null
            } catch (error: Exception) {
                error
            }
            synchronized(lock) {
                if (generation == repository.generation) lastSaveError = failure
            }
        }
    }

    // Kotlin read-only collections alone can be cast back to mutable collections by an observer.
    private fun GameSnapshot.frozen() = copy(
        discoveredIds = Collections.unmodifiableSet(LinkedHashSet(discoveredIds)),
        activeOrbs = Collections.unmodifiableList(activeOrbs.toList()),
        completedMilestones = Collections.unmodifiableList(completedMilestones.toList()),
        bonusEffects = Collections.unmodifiableSet(LinkedHashSet(bonusEffects)),
        history = Collections.unmodifiableList(history.toList()),
    )

    private fun <T> command(action: () -> T): T {
        var drain = false
        val result = synchronized(lock) {
            val previous = snapshot
            val value = action()
            if (snapshot !== previous && listeners.isNotEmpty()) {
                notifications.addLast(Notification(snapshot, listeners.toList()))
                if (!notifying) {
                    notifying = true
                    drain = true
                }
            }
            value
        }
        if (drain) drainNotifications()
        return result
    }

    private fun drainNotifications() {
        var failure: Exception? = null
        while (true) {
            val notice = synchronized(lock) {
                notifications.pollFirst().also { if (it == null) notifying = false }
            } ?: break
            for (listener in notice.listeners) {
                try {
                    listener(notice.state)
                } catch (error: Exception) {
                    if (failure == null) failure = error
                }
            }
        }
        failure?.let { throw it }
    }

    private data class Notification(val state: GameSnapshot, val listeners: List<(GameSnapshot) -> Unit>)
    private data class SuspendedSession(val state: GameSnapshot, val operations: MutableSet<String>)

    private companion object {
        const val INITIAL_MESSAGE = "将水投入空环，唤醒第一片海。"
        val sessionIds = AtomicLong()
        val saveQueue = Executors.newSingleThreadExecutor { task ->
            Thread(task, "genesis_save").apply { isDaemon = true }
        }
    }
}

/** Process lifetime. The factory is evaluated once and must not retain an Activity or window. */
object GenesisAppSession {
    private var store: GameStore? = null

    @Synchronized
    fun getOrCreate(factory: () -> GameStore): GameStore = store ?: factory().also { store = it }
}
