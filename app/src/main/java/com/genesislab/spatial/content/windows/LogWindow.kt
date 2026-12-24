package com.genesislab.spatial.content.windows

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.genesislab.spatial.core.GenesisRuntime
import com.genesislab.spatial.core.model.*
import com.genesislab.spatial.core.rememberGameSnapshot
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import kotlin.math.roundToInt

private val tabs = listOf("手记", "神谕", "控制")
private val scalePresets = listOf("紧凑 0.8×" to 0.80f, "桌面 1.0×" to 1.0f, "巨幕 1.3×" to 1.30f)

@Composable
fun LogWindow() {
    val state = rememberGameSnapshot(GenesisRuntime.store)
    var tab by remember { mutableIntStateOf(0) }
    Column(
        Modifier.fillMaxSize().cosmicPanelSurface().padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Choices(tabs, tab) { tab = it }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            when (tab) {
                0 -> History(state)
                1 -> Oracle(state)
                else -> Controls(state)
            }
        }
        // Keep sound and demo exit within reach even when the current page scrolls.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            SoundAction(Modifier.weight(1f))
            DemoAction(state.isDemoSession, Modifier.weight(1.4f))
        }
    }
}

@Composable
private fun History(state: GameSnapshot) {
    val listState = rememberLazyListState()
    LaunchedEffect(state.history.firstOrNull()?.id) {
        if (state.history.isNotEmpty()) listState.scrollToItem(0)
    }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Text("合成手记", color = GenesisPalette.Primary, style = PicoTheme.typography.titleLarge)
            Pill("${state.history.size} / $HISTORY_LIMIT 条", GenesisPalette.Cyan)
        }
        if (state.history.isEmpty()) {
            FirstExperiment()
        } else {
            LazyColumn(Modifier.fillMaxSize(), state = listState, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.history, key = { it.id }) { record ->
                    Row(Modifier.fillMaxWidth().height(50.dp).glassCard().padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        RecipeLine(record, Modifier.weight(1f))
                        if (record.isFirstDiscovery) Pill("首次发现", GenesisPalette.Gold)
                    }
                }
            }
        }
    }
}

@Composable
private fun FirstExperiment() {
    val elements = GenesisRuntime.store.catalog.elements
    Column(Modifier.fillMaxSize().glassCard().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ElementGemBadge(elements.getValue("water"), 48.dp)
            Text("+", style = PicoTheme.typography.titleLarge, color = GenesisPalette.Gold)
            ElementGemBadge(elements.getValue("earth"), 48.dp)
        }
        Text("第一笔实验", style = PicoTheme.typography.titleMedium, color = GenesisPalette.Primary)
        Text("从图鉴取出水和土。\n依次点选两颗球，或把它们拖到一起。", textAlign = TextAlign.Center,
            style = PicoTheme.typography.bodyMediumMultiline, color = GenesisPalette.Secondary)
    }
}

@Composable
private fun Oracle(state: GameSnapshot) {
    val ui = GenesisRuntime.ui
    val store = GenesisRuntime.store
    val hints = GenesisRuntime.hints
    val level = ui.hintRevealLevel
    val hint = remember(state.discoveredIds, state.worldStage, level) { hints.hint(state, level) }
    val ready = hint.stage == HintStage.READY_TO_INJECT
    val complete = hint.stage == HintStage.ALL_COMPLETE
    val slots = if (ready) 1 else 2
    val room = ORB_LIMIT - state.activeOrbs.size >= slots
    var pickup by remember(state.sessionId) { mutableStateOf<List<OrbInstance>>(emptyList()) }
    val lastSpawn = (state.lastEvent as? GameEvent.OrbSpawned)?.orb
    val justPickedUp = lastSpawn != null && lastSpawn == pickup.lastOrNull()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        WorldGoal(state)
        ClueCard(hint, level)
        if (!complete) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!ready && level < 2) {
                    Action("再揭示一点", Modifier.weight(1f)) {
                        ui.hintRevealLevel = level + 1
                    }
                }
                Action(
                    if (ready) "取出${nameOf(checkNotNull(hint.targetElementId))}" else "取出原料",
                    Modifier.weight(1f), enabled = room && !state.isDemoSession, highlighted = true,
                ) {
                    // Recheck the session, goal and space after any change from the other windows.
                    val now = store.snapshot
                    if (now.isDemoSession || now.sessionId != state.sessionId || now.worldStage != state.worldStage ||
                        now.discoveredIds != state.discoveredIds) return@Action
                    val full = hints.hint(now, 2)
                    val ids = if (full.stage == HintStage.READY_TO_INJECT) listOfNotNull(full.targetElementId)
                        else listOfNotNull(full.firstElementId, full.secondElementId)
                    if (ids.size + now.activeOrbs.size <= ORB_LIMIT) {
                        pickup = ids.mapNotNull { store.spawnOrb(it) }
                    }
                }
            }
            when {
                justPickedUp -> Pill(
                    "✓ 已取出 ${pickup.joinToString(" + ") { nameOf(it.elementId) }}" +
                        if (ready) "，选中后投入世界。" else "，点选两球合成。",
                    GenesisPalette.Cyan,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                state.isDemoSession -> Detail("演示中，退出后可取出原料。")
                !room -> Detail("取出需要 $slots 个空位，请先合成或移走元素。", lines = 2)
                else -> Detail(state.statusMessage, lines = 2)
            }
        }
    }
}

@Composable
private fun WorldGoal(state: GameSnapshot) {
    val next = state.nextStage
    Row(Modifier.fillMaxWidth().glassCard(GenesisPalette.Cyan).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (next != null) {
            val target = GenesisRuntime.store.catalog.elements.getValue(checkNotNull(next.injectionElementId))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Detail("下一世界目标  ·  阶段 ${next.index + 1} / ${WorldStage.entries.size}")
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ElementGemBadge(target)
                    Text("投入${target.nameZh} → ${next.titleZh}", color = GenesisPalette.Primary,
                        style = PicoTheme.typography.titleMedium)
                }
            }
            Constellation()
        } else {
            val elements = GenesisRuntime.store.catalog.elements.values
            val remaining = elements.firstOrNull {
                it.bonusWorldEffect != null && it.bonusWorldEffect !in state.bonusEffects
            }
            val message = when {
                state.discoveredIds.size < elements.size -> "继续合成，补全元素图鉴"
                remaining != null -> "取出${remaining.nameZh}，投入世界点亮风景"
                else -> "图鉴与风景已全部点亮"
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Detail("创世星海已开启  ·  ${sceneryCount(state)}")
                Text(message, color = GenesisPalette.Primary, style = PicoTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun Constellation() {
    Canvas(Modifier.size(44.dp)) {
        val stars = listOf(Offset(0.08f, 0.78f), Offset(0.32f, 0.36f), Offset(0.65f, 0.59f),
            Offset(0.91f, 0.31f), Offset(0.54f, 0.12f)).map { it * size.width }
        for (i in 1 until stars.size) {
            drawLine(GenesisPalette.Cyan.copy(alpha = 0.42f), stars[i - 1], stars[i], 1.dp.toPx())
        }
        for (star in stars) {
            drawCircle(GenesisPalette.Glow.copy(alpha = 0.16f), 4.dp.toPx(), star)
            drawCircle(GenesisPalette.Cyan, 1.5.dp.toPx(), star)
        }
        drawCircle(GenesisPalette.Gold, 2.5.dp.toPx(), stars[2])
    }
}

@Composable
private fun ClueCard(hint: OracleHint, level: Int) {
    val title = when (hint.stage) {
        HintStage.CLUE -> "炼金线索"
        HintStage.REVEAL_ONE -> "第一味原料"
        HintStage.REVEAL_BOTH -> "完整配方"
        HintStage.READY_TO_INJECT -> "元素已发现"
        HintStage.ALL_COMPLETE -> "万物齐备"
    }
    val progressive = hint.stage != HintStage.READY_TO_INJECT && hint.stage != HintStage.ALL_COMPLETE
    Column(Modifier.fillMaxWidth().glassCard(GenesisPalette.Gold).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = PicoTheme.typography.titleMedium, color = GenesisPalette.Primary)
            if (progressive) Pill("线索 ${level + 1} / 3", GenesisPalette.Gold)
        }
        if (progressive) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(3) { i ->
                    val tint = if (i <= level) GenesisPalette.Gold else GenesisPalette.Edge
                    Spacer(Modifier.weight(1f).height(4.dp).background(tint, CircleShape))
                }
            }
        }
        if (hint.stage == HintStage.REVEAL_BOTH) {
            RecipeLine(checkNotNull(hint.firstElementId), checkNotNull(hint.secondElementId),
                checkNotNull(hint.resultElementId))
        } else {
            Text(hint.message, style = PicoTheme.typography.bodyMediumMultiline, color = GenesisPalette.Gold)
        }
    }
}

@Composable
private fun ScalePresets() {
    val ui = GenesisRuntime.ui
    val percent = (ui.deskScale * 100).roundToInt()
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically) {
        Text("沙盘尺度预设", style = PicoTheme.typography.titleMedium, color = GenesisPalette.Primary)
        Pill("$percent%", GenesisPalette.Cyan)
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        scalePresets.forEach { (label, scale) ->
            val current = percent == (scale * 100).roundToInt()
            Action(label, Modifier.weight(1f).semantics { selected = current }, highlighted = current) {
                ui.deskScale = scale
            }
        }
    }
}

@Composable
private fun Controls(state: GameSnapshot) {
    val ui = GenesisRuntime.ui
    val store = GenesisRuntime.store
    var confirming by remember(state.sessionId) { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (confirming) {
            Column(Modifier.fillMaxWidth().glassCard().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("重置创世进度？", color = PicoTheme.colorScheme.error, style = PicoTheme.typography.titleLarge)
                Text("将清除已发现的元素、合成手记、世界阶段和全部风景，无法撤销。",
                    color = GenesisPalette.Primary, style = PicoTheme.typography.bodyMediumMultiline)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Action("取消", Modifier.weight(1f), highlighted = true) { confirming = false }
                Action("确认重置", Modifier.weight(1f)) {
                    confirming = false
                    val now = store.snapshot
                    if (!now.isDemoSession && now.sessionId == state.sessionId) store.resetProgress()
                }
            }
            return@Column
        }
        ScalePresets()
        Column(Modifier.fillMaxWidth().glassCard().padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Stepper("台座高度", "${(ui.deskOffsetY * 100).roundToInt()} cm") {
                ui.setDeskOffsets(ui.deskOffsetX, ui.deskOffsetY + it * 0.05f, ui.deskOffsetZ)
            }
            Stepper("台座远近", "${(ui.deskOffsetZ * 100).roundToInt()} cm") {
                ui.setDeskOffsets(ui.deskOffsetX, ui.deskOffsetY, ui.deskOffsetZ + it * 0.05f)
            }
            Stepper("缩放微调", "每次 5%") {
                // Match the pinch bounds in GenesisSceneController, including non-step values.
                ui.deskScale = (ui.deskScale + it * 0.05f).coerceIn(0.72f, 1.42f)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Action("对齐身前", Modifier.weight(1f), highlighted = true, onClick = ui::requestRecenter)
            Action("台座复位", Modifier.weight(1f), onClick = ui::resetDesk)
            Action("重开三窗", Modifier.weight(1f), onClick = windowOpener())
        }
        if (state.isDemoSession) {
            Detail("演示仅保留在内存中，退出后恢复原实验台。", lines = 2)
            return@Column
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Action("清空台面", Modifier.weight(1f), enabled = state.activeOrbs.isNotEmpty()) {
                if (!store.snapshot.isDemoSession) store.clearTable()
            }
            if (state.worldStage == WorldStage.COSMOS.index) {
                Action(if (state.showFinale) "退出星海" else "重播星海", Modifier.weight(1f), highlighted = true) {
                    if (!store.snapshot.isDemoSession) {
                        if (state.showFinale) store.dismissFinale() else store.replayFinale()
                    }
                }
            }
            Action("重置进度", Modifier.weight(1f)) { confirming = true }
        }
        Detail(state.statusMessage, lines = 2)
    }
}

@Composable
private fun Stepper(label: String, value: String, step: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, modifier = Modifier.weight(1f), color = GenesisPalette.Primary,
            style = PicoTheme.typography.bodyMedium)
        Detail(value)
        Action("−", Modifier.width(44.dp).semantics { contentDescription = "减小$label" }) { step(-1) }
        Action("+", Modifier.width(44.dp).semantics { contentDescription = "增大$label" }) { step(1) }
    }
}
