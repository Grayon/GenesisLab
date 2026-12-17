package com.genesislab.spatial.platform

import android.app.Application
import com.genesislab.spatial.core.GenesisRuntime
import com.genesislab.spatial.mainApp
import com.pico.spatial.ui.foundation.dsl.launch

class SpatialApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        GenesisRuntime.initialize(this)
        launch(::mainApp)
    }
}
