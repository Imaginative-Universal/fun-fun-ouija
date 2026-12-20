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

    // The Home button takes the top at once (the pause comes some seconds later); the headset off stops the activity.
    override fun onTopResumedActivityChanged(isTopResumedActivity: Boolean) {
        super.onTopResumedActivityChanged(isTopResumedActivity)
        setHidden(!isTopResumedActivity)
    }
    override fun onStop() { super.onStop(); setHidden(true) }
    override fun onStart() { super.onStart(); setHidden(false) }
    private fun setHidden(on: Boolean) {
        if (com.jamesashley.ouija.kit.Kit.hidden == on) return
        com.jamesashley.ouija.kit.Kit.hidden = on
        android.util.Log.i(com.jamesashley.ouija.kit.Kit.TAG, if (on) "hidden: the game waits" else "hidden: back")
    }
}
