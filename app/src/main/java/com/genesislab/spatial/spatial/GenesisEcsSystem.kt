package com.genesislab.spatial.spatial

import androidx.annotation.MainThread
import com.pico.spatial.core.ecs.SceneUpdateContext
import com.pico.spatial.ui.foundation.dsl.registerSystem
import com.pico.spatial.ui.foundation.dsl.unregisterSystem

/** The SDK instantiates a no-arg System in every Scene, including independent windows. */
class GenesisEcsSystem : com.pico.spatial.core.ecs.System() {
    @MainThread
    override fun update(context: SceneUpdateContext) {
        val dt = context.deltaTime.coerceIn(0f, 0.05f)
        for (i in owners.indices) {
            val owner = owners[i]
            if (owner.root.scene === context.scene) owner.frame(dt)
        }
    }

    internal companion object {
        private val owners = ArrayList<GenesisSceneController>(1)

        @MainThread
        fun attach(owner: GenesisSceneController) {
            if (owners.isEmpty()) registerSystem<GenesisEcsSystem>()
            owners.add(owner)
        }

        @MainThread
        fun detach(owner: GenesisSceneController) {
            if (owners.remove(owner) && owners.isEmpty()) unregisterSystem<GenesisEcsSystem>()
        }
    }
}
