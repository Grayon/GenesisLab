package com.genesislab.spatial.content.windows

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.genesislab.spatial.core.GenesisRuntime
import com.genesislab.spatial.core.model.GameSnapshot
import com.genesislab.spatial.core.model.WorldStage
import com.genesislab.spatial.core.rememberGameSnapshot
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator

@Composable
fun GraphWindow() {
    val nav = LocalSpatialNavigator.current
    val ui = GenesisRuntime.ui
    DisposableEffect(Unit) {
        ui.graphMounted = true
        onDispose { ui.graphMounted = false }
    }
    LaunchedEffect(Unit) {
        if (ui.windowsOpenedOnce.compareAndSet(false, true) || ui.restorePending) {
            ui.restorePending = false
            nav.openWindowContainer("codex", tag = "main")
            nav.openWindowContainer("log", tag = "main")
        }
    }

    val state = rememberGameSnapshot(GenesisRuntime.store)
    val stage = WorldStage.entries[state.worldStage]
    // 104 dp of content: 26 + 6 + 38 + 6 + 28. Keep the graph's system handle clear.
    Column(
        Modifier.fillMaxSize().cosmicPanelSurface().padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(Modifier.fillMaxWidth().height(26.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("创世演化 · ${stage.titleZh}", style = PicoTheme.typography.titleLarge,
                    color = GenesisPalette.Primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (state.isDemoSession) Pill("演示", GenesisPalette.Gold)
            }
            Pill("阶段 ${stage.index + 1} / ${WorldStage.entries.size}", GenesisPalette.Gold)
            Pill(sceneryCount(state), GenesisPalette.Cyan)
        }
        Timeline(stage)
        Row(Modifier.fillMaxWidth().height(28.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(guidance(state), modifier = Modifier.weight(1f), style = PicoTheme.typography.titleSmall,
                color = GenesisPalette.Primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val latest = state.history.firstOrNull()
            Row(Modifier.widthIn(max = 258.dp).fillMaxHeight()
                .glassPill(if (state.showFinale) GenesisPalette.Gold else GenesisPalette.Muted)
                .padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
                when {
                    state.showFinale -> Text("✦  创世完成 · 星海已展开", style = PicoTheme.typography.titleSmall,
                        color = GenesisPalette.Gold, maxLines = 1)
                    latest != null -> {
                        Detail("最新")
                        RecipeLine(latest)
                    }
                    stage == WorldStage.COSMOS -> Detail("创世完成 · 星海已点亮")
                    else -> Detail("依次点选两颗元素球，或把它们拖到一起")
                }
            }
        }
    }
}

@Composable
private fun Timeline(stage: WorldStage) {
    val ui = GenesisRuntime.ui
    Box(Modifier.fillMaxWidth().height(38.dp)) {
        // The track and the labels share eight equal cells. Leave space around each star.
        Canvas(Modifier.fillMaxWidth().height(20.dp)) {
            val pitch = size.width / WorldStage.entries.size
            val gap = 7.dp.toPx()
            for (i in 1 until WorldStage.entries.size) {
                val start = Offset(pitch * (i - 0.5f) + gap, center.y)
                val end = Offset(pitch * (i + 0.5f) - gap, center.y)
                if (i <= stage.index) {
                    drawLine(GenesisPalette.Glow.copy(alpha = 0.16f), start, end, 5.dp.toPx())
                    drawLine(GenesisPalette.Glow, start, end, 1.5.dp.toPx())
                } else {
                    drawLine(GenesisPalette.Edge, start, end, 1.dp.toPx())
                }
            }
        }
        Row(Modifier.fillMaxWidth()) {
            for (node in WorldStage.entries) {
                val reached = node.index <= stage.index
                val target = node.index == stage.index + 1
                val tint = when {
                    target -> GenesisPalette.Gold
                    reached -> GenesisPalette.Cyan
                    else -> GenesisPalette.Muted
                }
                val status = when {
                    target -> "下一目标"
                    node == stage -> "当前阶段"
                    reached -> "已达成"
                    else -> "未达成"
                }
                Column(Modifier.weight(1f).clearAndSetSemantics { contentDescription = "${node.titleZh}，$status" },
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(20.dp), contentAlignment = Alignment.Center) {
                        if (target) {
                            // The scene supplies the beat. Only the outer ring pulses.
                            Spacer(Modifier.fillMaxSize().graphicsLayer {
                                val bright = ui.targetBright
                                alpha = if (bright) 1f else 0.48f
                                scaleX = if (bright) 1f else 0.78f
                                scaleY = scaleX
                            }.background(tint.copy(alpha = 0.20f), CircleShape).border(1.dp, tint, CircleShape))
                        } else if (reached) {
                            Spacer(Modifier.size(16.dp).background(tint.copy(alpha = 0.16f), CircleShape))
                            if (node == stage) Spacer(Modifier.size(16.dp).border(1.dp, tint, CircleShape))
                        }
                        if (reached || target) {
                            Spacer(Modifier.size(10.dp).background(tint, CircleShape))
                        } else {
                            Spacer(Modifier.size(8.dp).border(1.dp, tint, CircleShape))
                        }
                    }
                    Text(node.shortName, style = PicoTheme.typography.labelLarge, color = tint, maxLines = 1)
                }
            }
        }
    }
}

private val WorldStage.shortName: String
    get() = when (this) {
        WorldStage.EMPTY -> "空"
        WorldStage.SEA -> "海"
        WorldStage.ISLAND -> "岛"
        WorldStage.RAIN -> "雨"
        WorldStage.GREEN -> "林"
        WorldStage.LIFE -> "灵"
        WorldStage.VILLAGE -> "村"
        WorldStage.COSMOS -> "星"
    }

private fun guidance(state: GameSnapshot): String {
    val next = state.nextStage
    if (next != null) {
        val id = checkNotNull(next.injectionElementId)
        val action = if (id in state.discoveredIds) "投入" else "合成并投入"
        return "下一步 · $action${nameOf(id)} → ${next.titleZh}"
    }
    val elements = GenesisRuntime.store.catalog.elements.values
    return when {
        state.showFinale -> "回到实验台，继续探索"
        state.discoveredIds.size < elements.size -> "查看神谕，寻找未发现的元素"
        elements.any { it.bonusWorldEffect != null && it.bonusWorldEffect !in state.bonusEffects } ->
            "投入标有「✦」的元素，点亮风景"
        else -> "图鉴与风景已全部点亮"
    }
}
