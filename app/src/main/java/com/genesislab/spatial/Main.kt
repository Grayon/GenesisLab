package com.genesislab.spatial

import androidx.compose.ui.unit.dp
import com.genesislab.spatial.content.HomeStage
import com.genesislab.spatial.content.windows.CodexWindow
import com.genesislab.spatial.content.windows.GraphWindow
import com.genesislab.spatial.content.windows.LogWindow
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.foundation.dsl.DefaultStage
import com.pico.spatial.ui.foundation.dsl.Form
import com.pico.spatial.ui.foundation.dsl.Placement
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.WindowContainer
import com.pico.spatial.ui.foundation.dsl.WindowContainerSize

fun mainApp(scope: SpatialAppScope) =
    with(scope) {
        DefaultStage { PicoTheme { HomeStage() } }
        WindowContainer(
            id = "graph", form = Form.Planar,
            defaultSize = WindowContainerSize(580.dp, 128.dp),
        ) { PicoTheme { GraphWindow() } }
        WindowContainer(
            id = "codex", form = Form.Planar,
            defaultSize = WindowContainerSize(328.dp, 436.dp),
            placement = {
                containers.firstOrNull { it.id == "graph" && it.tag == "main" }
                    ?.let { Placement.left(it, 44.dp) } ?: Placement.none()
            },
        ) { PicoTheme { CodexWindow() } }
        WindowContainer(
            id = "log", form = Form.Planar,
            defaultSize = WindowContainerSize(328.dp, 436.dp),
            placement = {
                containers.firstOrNull { it.id == "graph" && it.tag == "main" }
                    ?.let { Placement.right(it, 44.dp) } ?: Placement.none()
            },
        ) { PicoTheme { LogWindow() } }
    }

