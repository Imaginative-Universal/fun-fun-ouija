package com.jamesashley.ouija.kit.platform

import android.content.pm.PackageManager
import android.os.Bundle
import com.pico.spatial.ui.platform.stub.SpatialLaunchActivity

/**
 * The Stage's stub Activity, shared by every app: asks for spatial data (the room scan), hand tracking and eye
 * tracking; the system shows its own cards. Refused, the scene still plays with gaze and pinch, aimed by the head.
 */
open class FuiLaunchActivity : SpatialLaunchActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val missing = listOf(SPATIAL_PERMISSION, HAND_PERMISSION, EYE_PERMISSION).filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) runCatching { requestPermissions(missing.toTypedArray(), 1) }
    }
}
