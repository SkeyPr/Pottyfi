package com.pottyfi.desktop.ui.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Whether the full player's chrome - its close arrow and the window buttons - should
 * be showing. They fade out after [IDLE_MS] without the mouse moving, so a song left
 * playing is just the cover and the visualizer, and come straight back on any move.
 *
 * Shared because the window buttons live in the title bar, outside the player.
 */
object PlayerHud {
    const val IDLE_MS = 2_500L

    /** Bumped by mouse movement; the full player restarts its idle timer on change. */
    var lastActivity by mutableLongStateOf(0L)
        private set

    /** True only while the full player is open and the mouse has been still. */
    var idle by mutableStateOf(false)

    /** Where a click sent it idle; small mouse twitches near here don't wake it. */
    private var anchor: androidx.compose.ui.geometry.Offset? = null
    private var wokeAt = 0L

    /**
     * Idle now, from a click on empty space. Ignored for a moment after waking, so the
     * click that wakes an idle player doesn't also send it straight back.
     */
    fun goIdle(at: androidx.compose.ui.geometry.Offset) {
        if (System.currentTimeMillis() - wokeAt < 600) return
        anchor = at
        idle = true
    }

    /** [at] is the pointer, in the full player's coordinates, when known. */
    fun poke(at: androidx.compose.ui.geometry.Offset? = null) {
        val a = anchor
        if (a != null && at != null && (at - a).getDistance() < 14f) return
        anchor = null
        if (idle) wokeAt = System.currentTimeMillis()
        val now = System.currentTimeMillis()
        // Mouse moves arrive at ~100Hz; the timer only needs to hear about them coarsely.
        if (idle || now - lastActivity > 200) {
            lastActivity = now
            idle = false
        }
    }
}
