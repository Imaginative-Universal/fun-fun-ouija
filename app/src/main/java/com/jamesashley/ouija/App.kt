package com.jamesashley.ouija

import android.app.Application
import com.jamesashley.ouija.kit.fuiApp
import com.jamesashley.ouija.kit.platform.FuiLaunchActivity
import com.pico.spatial.ui.foundation.dsl.SpatialAppScope
import com.pico.spatial.ui.foundation.dsl.launch

fun gameApp(scope: SpatialAppScope) = fuiApp(scope) { Ouija() }

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        launch(::gameApp)
    }
}

class Launch : FuiLaunchActivity()
