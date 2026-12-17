package com.genesislab.spatial.core

import com.genesislab.spatial.core.alchemy.GameStore
import com.genesislab.spatial.core.model.GameEvent
import com.genesislab.spatial.core.model.OrbInstance
import com.genesislab.spatial.core.model.WorldStage
import kotlinx.coroutines.delay

/** The store owns session isolation. No scene or coroutine is retained across stage lifetimes. */
class DemoDirector(private val store: GameStore) {
    interface Scene {
        fun spawn(element: String): OrbInstance?
        fun select(orb: OrbInstance): Boolean

        /** Returns only after the scene's arc has landed and the store has processed the command. */
        suspend fun fly(first: OrbInstance, second: OrbInstance?): Boolean
    }

    fun start() { store.startDemoSession() }
    fun exit() { store.exitDemoSession() }

    /** 19 flights at 360 ms, with 440 ms anticipation and 760 ms for each nonfinal reveal. */
    suspend fun play(scene: Scene, pause: suspend (Long) -> Unit = { delay(it) }) {
        val session = store.snapshot.sessionId
        fun current() = store.snapshot.also {
            check(it.isDemoSession && it.sessionId == session) { "Demo session changed" }
        }
        check(current().worldStage == 0 && current().history.isEmpty() && current().activeOrbs.isEmpty())

        // Keep a recipe output on the table for the next beat. Reissue consumed discoveries
        // through the same spawn command used by the codex. Self-pairs need distinct instances.
        fun ingredient(id: String, except: OrbInstance? = null): OrbInstance {
            current().activeOrbs.firstOrNull { it.elementId == id && it != except }?.let { return it }
            val orb = checkNotNull(scene.spawn(id))
            check(orb.elementId == id && orb != except && orb in current().activeOrbs)
            check((current().lastEvent as? GameEvent.OrbSpawned)?.orb == orb)
            return orb
        }

        suspend fun flight(first: OrbInstance, second: OrbInstance?) {
            check(scene.select(first))
            pause(440L)
            val before = current()
            check(first in before.activeOrbs && (second == null || second in before.activeOrbs))
            check(scene.fly(first, second))
            val after = current()
            check(after.revision == before.revision + 1 && first !in after.activeOrbs)
            if (second != null) check(second !in after.activeOrbs)
        }

        suspend fun inject(id: String) {
            val before = current()
            check(store.catalog.nextMilestoneAfter(before.completedMilestones) == id)
            flight(ingredient(id), null)
            val after = current()
            check(after.worldStage == before.worldStage + 1 && after.completedMilestones.lastOrNull() == id)
            check(after.activeOrbs.isEmpty())
            if (after.worldStage == WorldStage.COSMOS.index) {
                check(after.showFinale && after.lastEvent is GameEvent.FinaleTriggered)
            } else {
                check((after.lastEvent as? GameEvent.WorldEvolved)?.stage?.index == after.worldStage)
                pause(760L)
            }
        }

        inject(store.catalog.milestones.first())
        for (recipe in store.catalog.primary.take(store.catalog.sliceCount)) {
            val stage = current().worldStage
            val a = ingredient(recipe.a)
            val b = ingredient(recipe.b, except = a)
            flight(a, b)
            val state = current()
            val success = checkNotNull(state.lastEvent as? GameEvent.CombineSuccess)
            check(success.first == a && success.second == b && success.record.isFirstDiscovery)
            check(state.worldStage == stage && success.result.elementId == recipe.result)
            check(state.activeOrbs.singleOrNull() == success.result)
            pause(760L)
            if (store.catalog.nextMilestoneAfter(current().completedMilestones) == recipe.result) {
                inject(recipe.result)
            }
        }
        // Leave this exact snapshot on display until an explicit exit or scene teardown.
        check(current().showFinale && current().completedMilestones == store.catalog.milestones)
    }
}
