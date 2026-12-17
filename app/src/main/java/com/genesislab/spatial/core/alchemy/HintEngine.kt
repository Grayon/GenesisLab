package com.genesislab.spatial.core.alchemy

import com.genesislab.spatial.core.model.GameSnapshot
import com.genesislab.spatial.core.model.HintStage
import com.genesislab.spatial.core.model.OracleHint
import com.genesislab.spatial.core.model.RecipeDef

class HintEngine(private val catalog: RecipeCatalog) {
    private val priority = compareBy<RecipeDef>({ !it.isPrimary }, { it.key.a }, { it.key.b }, { it.result })

    fun hint(snapshot: GameSnapshot, revealLevel: Int = 0): OracleHint {
        val known = snapshot.discoveredIds
        val target = catalog.nextMilestoneAfter(snapshot.completedMilestones)
        if (target != null && target in known) {
            return OracleHint(
                HintStage.READY_TO_INJECT,
                "可直接将「${name(target)}」投入微缩世界推进至下一阶段。",
                targetElementId = target,
            )
        }
        if (target == null && known.containsAll(catalog.elements.keys)) {
            return OracleHint(HintStage.ALL_COMPLETE, "万物已集齐，七次创世已完成。")
        }

        // After the finale, use the same ranking across the remaining collection.
        val goals = if (target == null) catalog.elements.keys - known else setOf(target)
        val recipe = nextRecipe(goals, known)
        val goal = target ?: recipe.result
        return when (revealLevel.coerceIn(0, 2)) {
            0 -> OracleHint(HintStage.CLUE, catalog.elements.getValue(recipe.result).hintClueZh, goal)
            1 -> OracleHint(
                HintStage.REVEAL_ONE,
                "试着从「${name(recipe.a)}」开始。",
                goal,
                firstElementId = recipe.a,
            )
            else -> OracleHint(
                HintStage.REVEAL_BOTH,
                "${name(recipe.a)} + ${name(recipe.b)} → ${name(recipe.result)}",
                goal,
                firstElementId = recipe.a,
                secondElementId = recipe.b,
                resultElementId = recipe.result,
            )
        }
    }

    /** Reverse BFS stops at the nearest layer with an immediately craftable, undiscovered result. */
    private fun nextRecipe(goals: Set<String>, known: Set<String>): RecipeDef {
        var frontier = goals
        val visited = goals.toMutableSet()
        while (frontier.isNotEmpty()) {
            val edges = frontier.flatMap(catalog::recipesProducing)
            val best = edges.filter { it.a in known && it.b in known }.minWithOrNull(priority)
            if (best != null) return best
            frontier = edges.flatMap { listOf(it.a, it.b) }
                .filter { it !in known && visited.add(it) }
                .toSet()
        }
        error("No reachable prerequisite for $goals. All four base elements must be discovered.")
    }

    private fun name(id: String): String = catalog.elements.getValue(id).nameZh
}
