package com.genesislab.spatial.core.model

import java.util.Collections

const val HISTORY_LIMIT = 20
const val ORB_LIMIT = 8
val BASE_IDS: Set<String> = Collections.unmodifiableSet(linkedSetOf("water", "fire", "earth", "wind"))

enum class ElementCategory { BASE, NATURE, ECOLOGY, LIFE, COSMOS }

data class ElementDef(
    val id: String,
    val nameZh: String,
    val nameEn: String,
    val tier: Int,
    val category: ElementCategory,
    val primaryColor: String,
    val accentColor: String,
    val emissive: Boolean,
    val modelKey: String,
    val descriptionZh: String,
    val hintClueZh: String,
    val bonusWorldEffect: String?,
)

/** Equality is unordered but multiplicity matters, e.g. two different fire orbs. */
class RecipeKey(first: String, second: String) {
    val a: String = minOf(first, second)
    val b: String = maxOf(first, second)

    override fun equals(other: Any?): Boolean = other is RecipeKey && a == other.a && b == other.b
    override fun hashCode(): Int = 31 * a.hashCode() + b.hashCode()
    override fun toString(): String = "$a + $b"
}

data class RecipeDef(val a: String, val b: String, val result: String, val isPrimary: Boolean) {
    val key = RecipeKey(a, b)
}

data class OrbInstance(val instanceId: String, val elementId: String, val slotIndex: Int)

data class SynthesisRecord(
    val id: Long,
    val firstElementId: String,
    val secondElementId: String,
    val resultElementId: String,
    val isFirstDiscovery: Boolean,
    val timestampMs: Long,
)

/** The injection ID is the element required to enter this stage. */
enum class WorldStage(
    val index: Int,
    val titleZh: String,
    val descriptionZh: String,
    val injectionElementId: String?,
) {
    EMPTY(0, "初始空环", "炼金环静静发光，等待第一滴水。", null),
    SEA(1, "沧海初生", "海面铺开，涟漪沿着圆环荡漾。", "water"),
    ISLAND(2, "岛屿升起", "层层岩岸从海面升起。", "island"),
    RAIN(3, "云雨降临", "云朵聚拢，细雨落在岛上。", "rain"),
    GREEN(4, "草木萌发", "新绿覆满岛面，树群拔地而起。", "plant"),
    LIFE(5, "万物苏醒", "灵兽跃过林间，飞鸟绕岛盘旋。", "life"),
    VILLAGE(6, "灯火人间", "木屋亮起暖光，灯塔照向远海。", "village"),
    COSMOS(7, "创世星海", "世界最初一无所有，直到你伸出了手。", "cosmos");

    companion object {
        val milestones: List<String> = Collections.unmodifiableList(entries.mapNotNull { it.injectionElementId })
    }
}

enum class HintStage { READY_TO_INJECT, CLUE, REVEAL_ONE, REVEAL_BOTH, ALL_COMPLETE }

data class OracleHint(
    val stage: HintStage,
    val message: String,
    val targetElementId: String? = null,
    val firstElementId: String? = null,
    val secondElementId: String? = null,
    val resultElementId: String? = null,
)

sealed interface GameEvent {
    val eventId: Long

    data class OrbSpawned(
        override val eventId: Long,
        val orb: OrbInstance,
        val fromBaseEmitter: Boolean,
    ) : GameEvent

    data class CombineSuccess(
        override val eventId: Long,
        val first: OrbInstance,
        val second: OrbInstance,
        val result: OrbInstance,
        val record: SynthesisRecord,
    ) : GameEvent

    data class CombineRejected(
        override val eventId: Long,
        val instanceA: String,
        val instanceB: String,
        val reason: String,
    ) : GameEvent

    data class WorldEvolved(override val eventId: Long, val stage: WorldStage) : GameEvent
    data class BonusWorldEffectActivated(override val eventId: Long, val effect: String) : GameEvent
    data class InjectionNeedsPrerequisite(
        override val eventId: Long,
        val elementId: String,
        val requiredElementId: String,
    ) : GameEvent

    data class FinaleTriggered(override val eventId: Long) : GameEvent
    data class FinaleDismissed(override val eventId: Long) : GameEvent
    data class TableCleared(override val eventId: Long) : GameEvent
    data class ProgressReset(override val eventId: Long) : GameEvent
    data class WorkbenchFull(override val eventId: Long) : GameEvent
}

data class GameSnapshot(
    val revision: Long,
    val sessionId: Long,
    val isDemoSession: Boolean,
    val discoveredIds: Set<String>,
    val activeOrbs: List<OrbInstance>,
    val completedMilestones: List<String>,
    val worldStage: Int,
    val bonusEffects: Set<String>,
    val history: List<SynthesisRecord>,
    val showFinale: Boolean,
    val lastEvent: GameEvent?,
    val statusMessage: String,
)
