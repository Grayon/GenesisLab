package com.genesislab.spatial.content

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.genesislab.spatial.content.windows.Action
import com.genesislab.spatial.content.windows.DemoAction
import com.genesislab.spatial.content.windows.SoundAction
import com.genesislab.spatial.content.windows.nameOf
import com.genesislab.spatial.content.windows.windowOpener
import com.genesislab.spatial.core.GenesisRuntime
import com.genesislab.spatial.core.model.BASE_IDS
import com.genesislab.spatial.core.model.ORB_LIMIT
import com.genesislab.spatial.core.model.WorldStage
import com.genesislab.spatial.core.rememberGameSnapshot
import com.genesislab.spatial.spatial.GenesisSceneController
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.content.panelSize
import com.pico.spatial.ui.foundation.gesture.*
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import com.pico.spatial.ui.platform.containers.LocalSpatialNavigator

private val starlight = Color(0xFFF4F8FF)
private val cyan = Color(0xFF6DF7EF)
private val gold = Color(0xFFF3C46B)
private val panelShape = RoundedCornerShape(24.dp)
private val panelGlass = Brush.verticalGradient(listOf(Color(0xDD0B1326), Color(0xE6111D38)))
private val panelRim = Brush.linearGradient(listOf(cyan.copy(alpha = 0.40f), gold.copy(alpha = 0.52f)))

private fun Modifier.stageGlass() = background(panelGlass, panelShape).border(1.dp, panelRim, panelShape)

private class StageOwner {
    var controller: GenesisSceneController? = null
    var closed = false
}

@Composable
fun HomeStage() {
    val nav = LocalSpatialNavigator.current
    val restore = windowOpener()
    val stage = remember { StageOwner() }
    LaunchedEffect(Unit) {
        if (GenesisRuntime.ui.graphOpenedOnce.compareAndSet(false, true)) {
            nav.openWindowContainer("graph", tag = "main")
        }
    }
    DisposableEffect(stage) {
        onDispose {
            stage.closed = true
            stage.controller?.close()
            stage.controller = null
        }
    }
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val converter = LocalPhysicalLengthConverter.current
    fun metres(px: Float) = with(density) { converter.dpToLength(px.toDp(), LengthUnit.Meters) }

    val dockSize = panelSize(720.dp, 104.dp)
    val captionSize = panelSize(700.dp, 84.dp)
    SpatialView(
        modifier = Modifier.fillMaxSize()
            .pointerInput(ctx, stage) {
                detectSpatialTapGesture(ctx, targetedToEntity = TargetEntity.any {
                    stage.controller?.isTarget(it) == true
                }) { stage.controller?.tap(it.targetEntity) }
            }
            .pointerInput(ctx, stage, density, converter) {
                try {
                    detectSpatialDragGesture(
                        ctx, targetedToEntity = TargetEntity.any { stage.controller?.isOrb(it) == true },
                        onDragStart = { _, value -> stage.controller?.begin(value.targetEntity) },
                        onDragEnd = { value -> stage.controller?.end(cancel = false, entity = value.targetEntity) },
                        onDragCancel = { value -> stage.controller?.end(cancel = true, entity = value.targetEntity) },
                    ) { value ->
                        val d = value.dragAmount
                        stage.controller?.drag(value.targetEntity, metres(d.x), -metres(d.y), metres(d.z))
                    }
                } finally {
                    stage.controller?.end(cancel = true)
                }
            }
            .pointerInput(ctx, stage) {
                try {
                    detectSpatialScaleGesture(
                        ctx, targetedToEntity = TargetEntity.any { stage.controller?.isWorldCore(it) == true },
                        onScaleStart = { stage.controller?.beginScale() },
                        onScaleEnd = { stage.controller?.endScale() },
                        onScaleCancel = { stage.controller?.endScale() },
                    ) { stage.controller?.scaleBy(it.scaleValue) }
                } finally {
                    stage.controller?.endScale()
                }
            },
        attachments = {
            AttachmentPanel("dock", size = dockSize) {
                PicoTheme { Dock(restore) { stage.controller?.injectSelected() } }
            }
            AttachmentPanel("finale_caption", size = captionSize) {
                PicoTheme { FinaleCaption() }
            }
        },
        initial = { content, panels ->
            if (!stage.closed && stage.controller == null) {
                val controller = GenesisSceneController(
                    content, ctx.assets,
                    dockHeightMetres = metres(dockSize.height.toFloat()),
                    captionHeightMetres = metres(captionSize.height.toFloat()),
                )
                stage.controller = controller
                controller.start(panels.entity("dock"), panels.entity("finale_caption"))
            }
        },
    )
}

@Composable
private fun FinaleCaption() {
    val store = GenesisRuntime.store
    val state = rememberGameSnapshot(store)
    if (!state.showFinale) return
    Row(Modifier.fillMaxSize().stageGlass().padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
        Text("✦", Modifier.clearAndSetSemantics {}, color = gold, style = PicoTheme.typography.titleMedium)
        Text(WorldStage.COSMOS.descriptionZh, modifier = Modifier.weight(1f, fill = false), maxLines = 2,
            color = starlight, style = PicoTheme.typography.titleLarge)
        Text("✦", Modifier.clearAndSetSemantics {}, color = cyan, style = PicoTheme.typography.titleMedium)
        Action("回到实验台", Modifier.width(144.dp), highlighted = true, large = true) {
            if (state.isDemoSession) GenesisRuntime.demo.exit() else store.dismissFinale()
        }
    }
}

@Composable
private fun Dock(restore: () -> Unit, inject: () -> Unit) {
    val store = GenesisRuntime.store
    val ui = GenesisRuntime.ui
    val state = rememberGameSnapshot(store)
    val chosen = ui.selectedOrbInstanceId != null
    Column(Modifier.fillMaxSize().stageGlass().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth().height(46.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(ui.interaction ?: state.statusMessage, style = PicoTheme.typography.titleMedium,
                color = starlight, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(if (state.isDemoSession) "演示模式" else "台面  ${state.activeOrbs.size} / $ORB_LIMIT",
                style = PicoTheme.typography.labelLarge, color = if (state.isDemoSession) gold else cyan)
            SoundAction(Modifier.width(104.dp), large = true)
            DemoAction(state.isDemoSession, Modifier.width(116.dp), large = true)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (state.isDemoSession) {
                Text("创世演化  ${state.worldStage} / 7   ·   ${WorldStage.entries[state.worldStage].titleZh}",
                    modifier = Modifier.weight(1f), style = PicoTheme.typography.titleLarge,
                    color = cyan)
            } else {
                for (id in BASE_IDS) {
                    Action(nameOf(id), Modifier.weight(1f), large = true) {
                        if (!store.snapshot.isDemoSession) store.spawnOrb(id, fromBaseEmitter = true)
                    }
                }
                Action("投入世界", Modifier.weight(1.9f), enabled = chosen, highlighted = chosen,
                    large = true, onClick = inject)
                Action("清空台面", Modifier.weight(1.9f), enabled = state.activeOrbs.isNotEmpty(), large = true) {
                    if (!store.snapshot.isDemoSession) store.clearTable()
                }
            }
            Action("窗口", Modifier.width(88.dp), large = true, onClick = restore)
        }
    }
}
