package com.genesislab.spatial.content.windows

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.genesislab.spatial.core.GenesisRuntime
import com.genesislab.spatial.core.model.ElementDef
import com.genesislab.spatial.core.model.GameSnapshot
import com.genesislab.spatial.core.model.SynthesisRecord
import com.genesislab.spatial.core.model.WorldStage
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator

internal object GenesisPalette {
    val Primary = Color(0xFFF4F8FF)
    val Secondary = Color(0xFFA9BDD9)
    val Muted = Color(0xFF7E94B8)
    val Cyan = Color(0xFF6DF7EF)
    val Gold = Color(0xFFF3C46B)
    val Glow = Color(0xFF58F5ED)
    val Brass = Color(0xFFE7AC51)
    val Track = Color(0xFF163445)
    val Glass = Color(0xAA162442)
    val Edge = Color(0x3882B6FF)
    val Selected = Color(0xCC1E355E)
    val ActionFill = Color(0xB8213358)
    val ActionText = Color(0xFFEEF5FF)
    val Cobalt = Color(0xFF2E7CF6)
    val Panel = Brush.verticalGradient(listOf(Color(0xD80B1326), Color(0xE2111D38), Color(0xD8091020)))
    val Rim = Brush.linearGradient(listOf(Glow.copy(alpha = 0.30f), Brass.copy(alpha = 0.38f)))
    val Progress = Brush.horizontalGradient(listOf(Glow, Gold))
}

private val panelShape = RoundedCornerShape(26.dp)
private val cardShape = RoundedCornerShape(16.dp)

// Decorate the content root inside the system glass. Insets belong after this modifier.
internal fun Modifier.cosmicPanelSurface() = background(GenesisPalette.Panel, panelShape)
    .border(1.dp, GenesisPalette.Rim, panelShape)

internal fun Modifier.glassCard(highlight: Color? = null): Modifier {
    val edge = when (highlight) {
        null -> GenesisPalette.Edge
        GenesisPalette.Gold -> GenesisPalette.Brass.copy(alpha = 0.70f)
        else -> GenesisPalette.Glow.copy(alpha = 0.60f)
    }
    return clip(cardShape)
        .background(if (highlight == null) GenesisPalette.Glass else GenesisPalette.Selected)
        .border(if (highlight == null) 1.dp else 1.2.dp, edge, cardShape)
}

internal fun Modifier.glassPill(tint: Color) = background(Color(0xB8091020), CircleShape)
    .background(tint.copy(alpha = 0.09f), CircleShape)
    .border(1.dp, tint.copy(alpha = 0.38f), CircleShape)

internal fun nameOf(id: String) = GenesisRuntime.store.catalog.elements.getValue(id).nameZh

internal fun SynthesisRecord.equation() =
    "${nameOf(firstElementId)} + ${nameOf(secondElementId)} → ${nameOf(resultElementId)}"

internal val GameSnapshot.nextStage: WorldStage?
    get() = WorldStage.entries.getOrNull(worldStage + 1)

@Composable
internal fun sceneryCount(state: GameSnapshot): String {
    val catalog = GenesisRuntime.store.catalog
    val total = remember(catalog) { catalog.elements.values.mapNotNull { it.bonusWorldEffect }.toSet().size }
    return "风景 ${state.bonusEffects.size} / $total"
}

@Composable
internal fun Action(
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    highlighted: Boolean = false,
    large: Boolean = false,
    onClick: () -> Unit,
) {
    val active = enabled && highlighted
    val height = if (large) 46.dp else 36.dp
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(height).border(
            1.dp, if (active) GenesisPalette.Cyan.copy(alpha = 0.38f) else GenesisPalette.Edge, CircleShape,
        ),
        shape = CircleShape,
        size = ButtonDefaults.buttonSize(height = height, minWidth = 36.dp),
        contentPadding = PaddingValues(horizontal = if (large) 8.dp else 4.dp),
        colors = ButtonDefaults.buttonColors(
            // SpatialUI applies its disabled alpha to these colors and owns hover/press feedback.
            containerColor = if (active) GenesisPalette.Cobalt else GenesisPalette.ActionFill,
            contentColor = if (active) Color.White else GenesisPalette.ActionText,
        ),
    ) {
        Text(label, style = if (large) PicoTheme.typography.labelLarge else PicoTheme.typography.labelMedium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun DemoAction(active: Boolean, modifier: Modifier, large: Boolean = false) {
    Action(if (active) "退出演示" else "30s 演示", modifier, highlighted = true, large = large) {
        if (active) GenesisRuntime.demo.exit() else GenesisRuntime.demo.start()
    }
}

@Composable
internal fun SoundAction(modifier: Modifier, large: Boolean = false) {
    val ui = GenesisRuntime.ui
    Action(if (ui.muted) "音效 · 关" else "音效 · 开", modifier, large = large) { ui.muted = !ui.muted }
}

@Composable
internal fun Choices(labels: List<String>, index: Int, select: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        labels.forEachIndexed { i, label ->
            Action(label, Modifier.weight(1f).semantics { selected = i == index }, highlighted = i == index) {
                select(i)
            }
        }
    }
}

@Composable
internal fun Pill(label: String, tint: Color, modifier: Modifier = Modifier) {
    Text(
        label, style = PicoTheme.typography.labelMedium, color = tint,
        maxLines = 1, overflow = TextOverflow.Ellipsis,
        modifier = modifier.glassPill(tint).padding(horizontal = 7.dp, vertical = 3.dp),
    )
}

@Composable
internal fun GlowingProgressBar(progress: Float, modifier: Modifier = Modifier) {
    val fraction = progress.coerceIn(0f, 1f)
    Box(modifier.fillMaxWidth().height(4.dp).progressSemantics(fraction)
        .background(GenesisPalette.Track, CircleShape)) {
        Spacer(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(GenesisPalette.Progress, CircleShape))
    }
}

@Composable
internal fun elementColor(element: ElementDef): Color = remember(element.primaryColor) {
    Color(android.graphics.Color.parseColor(element.primaryColor))
}

@Composable
internal fun ElementGemBadge(element: ElementDef, diameter: Dp = 24.dp) {
    val core = elementColor(element)
    val accent = remember(element.accentColor) { Color(android.graphics.Color.parseColor(element.accentColor)) }
    val halo = remember(accent) {
        Brush.radialGradient(0.55f to accent.copy(alpha = 0.32f), 1f to accent.copy(alpha = 0f))
    }
    val crystal = remember(core, accent) {
        Brush.linearGradient(listOf(accent, core, core, GenesisPalette.Track))
    }
    Canvas(Modifier.size(diameter)) {
        val radius = size.minDimension / 2f
        drawCircle(halo, radius)
        drawCircle(accent.copy(alpha = 0.78f), radius * 0.78f, style = Stroke(1.dp.toPx()))
        drawCircle(crystal, radius * 0.60f)
        drawCircle(Color.White.copy(alpha = 0.72f), radius * 0.12f, center + Offset(-0.21f, -0.23f) * radius)
    }
}

@Composable
internal fun ElementDot(element: ElementDef) = ElementGemBadge(element, 12.dp)

@Composable
internal fun RecipeLine(record: SynthesisRecord, modifier: Modifier = Modifier) {
    RecipeLine(
        record.firstElementId, record.secondElementId, record.resultElementId,
        modifier.clearAndSetSemantics { contentDescription = record.equation() },
    )
}

@Composable
internal fun RecipeLine(firstId: String, secondId: String, resultId: String, modifier: Modifier = Modifier) {
    val elements = GenesisRuntime.store.catalog.elements
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        ElementGemBadge(elements.getValue(firstId), 18.dp)
        Text(nameOf(firstId), style = PicoTheme.typography.bodyMedium, color = GenesisPalette.Primary, maxLines = 1)
        Detail("+")
        ElementGemBadge(elements.getValue(secondId), 18.dp)
        Text(nameOf(secondId), style = PicoTheme.typography.bodyMedium, color = GenesisPalette.Primary, maxLines = 1)
        Detail("→")
        ElementGemBadge(elements.getValue(resultId), 18.dp)
        Text(nameOf(resultId), style = PicoTheme.typography.titleSmall, color = GenesisPalette.Cyan, maxLines = 1)
    }
}

@Composable
internal fun Detail(message: String, modifier: Modifier = Modifier, lines: Int = 1) {
    Text(
        message, modifier = modifier, style = PicoTheme.typography.bodySmall,
        color = GenesisPalette.Secondary,
        maxLines = lines, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
internal fun windowOpener(): () -> Unit {
    val nav = LocalSpatialNavigator.current
    val ui = GenesisRuntime.ui
    return {
        // A newly created hub opens its neighbours only after the placement anchor exists.
        val hasAnchor = ui.graphMounted
        ui.restorePending = !hasAnchor
        nav.openWindowContainer("graph", tag = "main")
        if (hasAnchor) {
            nav.openWindowContainer("codex", tag = "main")
            nav.openWindowContainer("log", tag = "main")
        }
    }
}
