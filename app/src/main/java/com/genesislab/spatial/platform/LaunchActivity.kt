package com.genesislab.spatial.platform

import android.content.pm.PackageManager
import android.os.Bundle
import com.pico.spatial.ui.platform.stub.SpatialLaunchActivity

class LaunchActivity : SpatialLaunchActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        runCatching {
            if (checkSelfPermission(HAND_TRACKING_PERMISSION) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(HAND_TRACKING_PERMISSION), HAND_TRACKING_REQUEST_CODE)
            }
        }
    }

    private companion object {
        const val HAND_TRACKING_PERMISSION = "com.picovr.permission.HAND_TRACKING"
        const val HAND_TRACKING_REQUEST_CODE = 1001
    }
}
