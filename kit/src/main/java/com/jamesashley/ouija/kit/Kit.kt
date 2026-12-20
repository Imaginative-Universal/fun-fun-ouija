package com.jamesashley.ouija.kit

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Shared state for the kit: the log tag (each app sets its own), a frame tick panels read to redraw, settings. */
object Kit {
    var TAG = "FunFunOuija"
    /** Bumped by the frame loop each frame; a composable that reads it redraws with the scene. */
    private val tickState = mutableLongStateOf(0L)
    var tick: Long
        get() = tickState.longValue
        set(v) { tickState.longValue = v }
    /** Bumped by Restart: the whole Stage content is rebuilt. */
    var generation by mutableIntStateOf(0)
    var chinese by mutableStateOf(false)
    /** True while the host's menu is open (the scene is paused): live sound ([audio.Voices]) fades out. */
    @Volatile var paused = false
    /**
     * True while the app is out of the player's sight: the Home menu over it, or the headset off. The host then pauses
     * the scene as its own menu does ([FuiScene.paused]): a playtester heard the story go on behind the Home menu.
     */
    @Volatile var hidden = false
}
