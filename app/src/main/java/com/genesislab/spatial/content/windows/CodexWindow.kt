package com.genesislab.spatial.content.windows

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.genesislab.spatial.core.GenesisRuntime
import com.genesislab.spatial.core.model.ElementCategory
import com.genesislab.spatial.core.model.ElementDef
import com.genesislab.spatial.core.model.GameSnapshot
import com.genesislab.spatial.core.model.ORB_LIMIT
import com.genesislab.spatial.core.model.WorldStage
import com.genesislab.spatial.core.rememberGameSnapshot
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect

private val filters = listOf("全部", "基础", "自然", "生态", "生命", "星海")

@Composable
fun CodexWindow() {
    val store = GenesisRuntime.store
    val state = rememberGameSnapshot(store)
    val elements = store.catalog.elements
    var tab by remember(state.sessionId) { mutableIntStateOf(0) }
    var inspected by remember(state.sessionId) { mutableStateOf("water") }
    val category = ElementCategory.entries.getOrNull(tab - 1)
    val group = remember(elements, category) {
        elements.values.filter { category == null || it.category == category }
    }
    val visible = remember(group, state.discoveredIds) { group.filter { it.id in state.discoveredIds } }
    val selectedOrb = state.activeOrbs.firstOrNull { it.instanceId == GenesisRuntime.ui.selectedOrbInstanceId }
    LaunchedEffect(selectedOrb?.instanceId) {
        if (selectedOrb != null) inspected = selectedOrb.elementId
    }
    val focus = visible.firstOrNull { it.id == inspected } ?: visible.firstOrNull()
    Column(
        Modifier.fillMaxSize().cosmicPanelSurface().padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        CodexHeader(state.discoveredIds.size, elements.size)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            filters.forEachIndexed { index, label ->
                Action(label, Modifier.width(46.dp).semantics { selected = tab == index },
                    highlighted = tab == index) { tab = index }
            }
        }
        Row(Modifier.fillMaxWidth().height(20.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            Detail(if (category == null) sceneryCount(state) else "${filters[tab]}  ·  ${visible.size} / ${group.size}")
            val instruction = when {
                state.isDemoSession -> "演示中"
                state.activeOrbs.size >= ORB_LIMIT -> "台面已满 · 请先合成"
                else -> "点选取出  ·  台面 ${state.activeOrbs.size} / $ORB_LIMIT"
            }
            Detail(instruction)
        }
        if (focus == null) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Column(Modifier.fillMaxWidth().glassCard().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("尚未发现${filters[tab]}元素", style = PicoTheme.typography.titleMedium,
                        color = GenesisPalette.Primary)
                    Detail("在右侧「神谕」中寻找下一条合成线索。")
                }
            }
        } else {
            // The 192 dp viewport fits three 58 dp rows, two gaps and 2 dp of rounding room.
            key(tab) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2), state = rememberLazyGridState(),
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(visible, key = { it.id }) { element ->
                        ElementCard(element, state, focused = focus == element) {
                            val now = store.snapshot
                            if (!now.isDemoSession && now.sessionId == state.sessionId) {
                                inspected = element.id
                                store.spawnOrb(element.id)
                            }
                        }
                    }
                }
            }
            ElementDetails(focus, state)
        }
    }
}

@Composable
private fun CodexHeader(discovered: Int, total: Int) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().height(26.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            Text("元素图鉴", modifier = Modifier.weight(1f), style = PicoTheme.typography.titleLarge,
                color = GenesisPalette.Primary, maxLines = 1)
            Detail("已发现")
            Text(discovered.toString(), style = PicoTheme.typography.titleLarge, color = GenesisPalette.Cyan)
            Text("/ $total", style = PicoTheme.typography.titleMedium, color = GenesisPalette.Gold)
        }
        GlowingProgressBar(discovered.toFloat() / total)
    }
}

private enum class Mark(val glyph: String, val label: String, val tint: Color) {
    Milestone("★", "创世", GenesisPalette.Gold),
    Completed("✓", "已创世", GenesisPalette.Cyan),
    Scenery("✦", "风景", GenesisPalette.Cyan),
    Lit("✦", "已点亮", GenesisPalette.Gold),
}

private fun ElementDef.mark(state: GameSnapshot): Mark? = when {
    id in state.completedMilestones -> Mark.Completed
    id in WorldStage.milestones -> Mark.Milestone
    bonusWorldEffect == null -> null
    bonusWorldEffect in state.bonusEffects -> Mark.Lit
    else -> Mark.Scenery
}

@Composable
private fun ElementCard(element: ElementDef, state: GameSnapshot, focused: Boolean, onClick: () -> Unit) {
    val mark = element.mark(state)
    val core = elementColor(element)
    val stripe = remember(core) { Brush.verticalGradient(listOf(GenesisPalette.Primary, core, core.copy(alpha = 0.42f))) }
    val enabled = !state.isDemoSession
    Row(
        Modifier.fillMaxWidth().height(58.dp).glassCard(if (focused) GenesisPalette.Cyan else null)
            .spatialHoverEffect(enabled = enabled)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics {
                selected = focused
                contentDescription = "取出${element.nameZh}，${element.nameEn}" + (mark?.let { "，${it.label}" } ?: "")
            }
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Spacer(Modifier.width(3.dp).height(34.dp).background(stripe, CircleShape))
        ElementGemBadge(element, 26.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(Modifier.fillMaxWidth().height(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(element.nameZh, modifier = Modifier.weight(1f), style = PicoTheme.typography.titleSmall,
                    color = GenesisPalette.Primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (mark != null) {
                    Box(Modifier.size(20.dp).glassPill(mark.tint), contentAlignment = Alignment.Center) {
                        Text(mark.glyph, style = PicoTheme.typography.labelMedium, color = mark.tint, maxLines = 1)
                    }
                }
            }
            Detail(element.nameEn)
        }
    }
}

@Composable
private fun ElementDetails(element: ElementDef, state: GameSnapshot) {
    val mark = element.mark(state)
    val tip = worldTip(element, state)
    Column(
        Modifier.fillMaxWidth().height(92.dp).glassCard(mark?.tint ?: GenesisPalette.Cyan)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            ElementGemBadge(element, 30.dp)
            Text(element.nameZh, style = PicoTheme.typography.titleMedium, color = GenesisPalette.Primary, maxLines = 1)
            Detail(element.nameEn, Modifier.weight(1f))
            if (mark != null) Pill("${mark.glyph} ${mark.label}", mark.tint)
        }
        Text(element.descriptionZh, style = PicoTheme.typography.bodyMedium, color = GenesisPalette.Primary,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(tip ?: "取出后，与另一颗元素球合成", style = PicoTheme.typography.labelMedium,
            color = mark?.tint ?: GenesisPalette.Secondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun worldTip(element: ElementDef, state: GameSnapshot): String? {
    val stage = WorldStage.entries.firstOrNull { it.injectionElementId == element.id }
    if (stage != null) {
        val next = state.nextStage?.injectionElementId
        return when {
            element.id in state.completedMilestones -> "✓ 已开启「${stage.titleZh}」"
            next != null && next != element.id -> "先投入${nameOf(next)}，后续可开启「${stage.titleZh}」"
            else -> "投入世界可触发「${stage.titleZh}」"
        }
    }
    val effect = element.bonusWorldEffect ?: return null
    val scene = sceneryNames[effect] ?: "${element.nameZh}风景"
    return when {
        effect in state.bonusEffects -> "✦ 已点亮「$scene」"
        state.worldStage == WorldStage.EMPTY.index -> "先投入水，再投入${element.nameZh}可点亮「$scene」"
        else -> "投入世界可触发「$scene」"
    }
}

private val sceneryNames = mapOf(
    "ocean_waves" to "潮汐浪花", "volcano_embers" to "火山余烬", "forest_grove" to "海岛密林",
    "rainbow_arch" to "雨后彩虹", "crystal_cluster" to "紫晶簇", "flower_meadow" to "繁花草甸",
    "fish_school" to "环岛鱼群", "creature_companion" to "灵鹿相伴", "sun_halo" to "日晕",
    "moon_reflection" to "月影", "campfire_glow" to "篝火微光", "lighthouse_beam" to "灯塔光束",
    "city_skyline" to "城邦天际线", "star_orbit" to "星辰轨道", "galaxy_orbit" to "星系旋臂",
)
